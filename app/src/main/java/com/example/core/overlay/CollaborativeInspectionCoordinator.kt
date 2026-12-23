package com.example.core.overlay

import android.content.Context
import android.util.Log
import com.example.core.agent.ScreenSnapshot
import com.example.core.ai.AgentLanguage
import com.example.core.ai.AiNotConfiguredException
import com.example.core.ai.DirectGeminiApiException
import com.example.core.ai.GeminiOperatorClient
import com.example.core.ai.WakeWordStateHolder
import com.example.core.safety.EncryptedRuleCache
import com.example.core.safety.SecretRedactor
import com.example.core.safety.SensitiveAppGuard
import com.example.core.service.AccessibilityBridge
import com.example.core.service.ScreenVisualFrame
import com.example.core.voice.AndroidVoiceManager
import com.example.data.local.HelpMeBroDatabase
import com.example.data.local.HelpMeBroRepository
import com.example.ui.theme.appStringsFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private const val TAG = "CollabInspection"

/**
 * Low-latency collaborative multimodal inspection coordinator:
 * 1. Reads cached user correction rules instantly from EncryptedRuleCache (AES256-GCM).
 * 2. Enforces SensitiveAppGuard before any screenshot/text leaves AccessibilityService.
 * 3. Runs UI visual capture and prompt/cache assembly concurrently in streaming workers.
 * 4. Remains strictly interruptible on user tap or voice barge-in.
 */
object CollaborativeInspectionCoordinator {

    private val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var initialized = false
    private var rulesObserverJob: Job? = null

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var repository: HelpMeBroRepository? = null

    @Volatile
    private var geminiClient: GeminiOperatorClient? = null

    @Volatile
    private var voiceManager: AndroidVoiceManager? = null

    @Volatile
    private var lastFrame: ScreenVisualFrame? = null

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appContext = context.applicationContext
            appContextRef = appContext
            EncryptedRuleCache.init(appContext)
            val db = HelpMeBroDatabase.getInstance(appContext)
            val repo = HelpMeBroRepository(db.dao())
            repository = repo
            geminiClient = GeminiOperatorClient(appContext)
            voiceManager = AndroidVoiceManager(appContext).apply {
                setOnTtsCompletedListener {
                    if (!OverlayAgentHub.isPausedByUser.value &&
                        OverlayAgentHub.agentStatus.value == AgentStatus.SPEAKING
                    ) {
                        OverlayAgentHub.setAgentStatus(AgentStatus.IDLE)
                    }
                }
            }

            OverlayAgentHub.onInterruptSpeechAndVoice = {
                voiceManager?.haltAll()
            }
            OverlayAgentHub.onRequestScreenScan = { extraPrompt ->
                inspectCurrentScreen(extraUserPrompt = extraPrompt)
            }
            OverlayAgentHub.onSubmitCorrectionAndRescan = { correction, pkg ->
                applyCorrectionAndReEvaluate(correction, pkg)
            }
            OverlayAgentHub.onStartVoiceInterruption = {
                triggerVoiceInterruption(appContext)
            }

            rulesObserverJob = observerScope.launch {
                repo.correctionRules.collect { rules ->
                    EncryptedRuleCache.syncFromRoom(appContext, rules)
                    OverlayAgentHub.updateSavedCorrections(rules)
                }
            }
            initialized = true
        }
    }

    fun inspectCurrentScreen(
        extraUserPrompt: String? = null,
        overrideFrame: ScreenVisualFrame? = null
    ) {
        val repo = repository ?: return
        val client = geminiClient ?: return
        val lang = WakeWordStateHolder.uiState.value.selectedLanguage
        val strings = appStringsFor(lang)

        val scope = OverlayAgentHub.ensureActiveScope()
        val job = scope.launch {
            OverlayAgentHub.setAgentStatus(
                AgentStatus.PROCESSING,
                if (lang == AgentLanguage.ENGLISH) "Capturing screen & inspecting..."
                else "স্ক্রিন ক্যাপচার ও AI বিশ্লেষণ চলছে..."
            )
            try {
                // Concurrent worker: capture visual frame while reading encrypted cache rules
                val frameDeferred = async {
                    overrideFrame ?: AccessibilityBridge.captureVisualFrameSuspend()
                }
                val capturedFrame = frameDeferred.await()
                val effectiveFrame = capturedFrame ?: lastFrame ?: ScreenVisualFrame(
                    snapshot = AccessibilityBridge.latestSnapshot.value ?: ScreenSnapshot(
                        packageName = "",
                        visibleTexts = emptyList()
                    ),
                    bitmap = null,
                    captureMethod = "CONTEXT_ONLY"
                )
                ensureActive()

                val pkg = effectiveFrame.snapshot.packageName
                if (SensitiveAppGuard.isSensitivePackage(pkg) ||
                    effectiveFrame.captureMethod == "BLOCKED_SENSITIVE_APP"
                ) {
                    OverlayAgentHub.setSensitiveAppBlocked(true, pkg)
                    val shieldTitle = strings.bankingShieldTitle
                    val shieldBody = strings.bankingShieldBody
                    OverlayAgentHub.publishScreenFinding(
                        ScreenFinding(
                            targetPackage = pkg,
                            headline = shieldTitle,
                            details = shieldBody,
                            spokenAnnouncement = shieldTitle,
                            confidenceLabel = "SHIELD",
                            captureMethod = "BLOCKED_SENSITIVE_APP"
                        )
                    )
                    OverlayAgentHub.setAgentStatus(AgentStatus.PAUSED, shieldBody)
                    return@launch
                }

                OverlayAgentHub.setSensitiveAppBlocked(false, "")
                lastFrame = effectiveFrame

                // Zero-latency lookup from EncryptedRuleCache (backed by Room sync)
                val cachedRules = EncryptedRuleCache.getActiveRulesForPackage(pkg)
                val activeRules = cachedRules.ifEmpty { repo.getActiveCorrectionRulesForPackage(pkg) }

                val semanticSummary = effectiveFrame.semanticScreen
                    ?.let { com.example.core.agent.UniversalUiTraversalEngine.buildAiSummaryLines(it) }
                    .orEmpty()
                val combinedVisibleTexts = (semanticSummary + effectiveFrame.snapshot.visibleTexts)
                    .distinct()
                    .take(70)
                    .map { SecretRedactor.redact(it) }

                val ctx = appContextRef
                val result = if (ctx != null) {
                    val outcome = com.example.core.agent.IntelligentRetryExecutor.executeWithRetry(
                        context = ctx,
                        actionName = if (lang == AgentLanguage.ENGLISH) "Screen Inspection" else "স্ক্রিন বিশ্লেষণ",
                        targetPackage = pkg,
                        maxAttempts = 3,
                        retryDelayMs = 400L,
                        nonRetryablePredicate = { err ->
                            err is AiNotConfiguredException ||
                                (err is DirectGeminiApiException && (err.httpCode == 401 || err.httpCode == 403))
                        },
                        onFallbackBeforeRetry = { _, _ ->
                            AccessibilityBridge.captureSemanticScreen()
                        }
                    ) {
                        client.inspectScreenMultimodal(
                            packageName = pkg,
                            visibleTexts = combinedVisibleTexts,
                            screenshotBitmap = effectiveFrame.bitmap,
                            correctionRules = activeRules.map { SecretRedactor.redact(it.correctionText) },
                            extraUserPrompt = extraUserPrompt?.let { SecretRedactor.redact(it) },
                            language = lang
                        )
                    }
                    when (outcome) {
                        is com.example.core.agent.RetryOutcome.Success -> outcome.value
                        is com.example.core.agent.RetryOutcome.PausedWithAlert -> {
                            OverlayAgentHub.publishScreenFinding(
                                ScreenFinding(
                                    targetPackage = pkg,
                                    headline = outcome.alert.titleBn,
                                    details = "${outcome.alert.messageBn}\n${outcome.alert.recoveryGuideBn}",
                                    spokenAnnouncement = outcome.alert.titleBn,
                                    confidenceLabel = "PAUSED (${outcome.alert.attemptsUsed}/3)"
                                )
                            )
                            return@launch
                        }
                        is com.example.core.agent.RetryOutcome.Blocked -> return@launch
                        com.example.core.agent.RetryOutcome.CancelledByOverride -> return@launch
                    }
                } else {
                    client.inspectScreenMultimodal(
                        packageName = pkg,
                        visibleTexts = combinedVisibleTexts,
                        screenshotBitmap = effectiveFrame.bitmap,
                        correctionRules = activeRules.map { SecretRedactor.redact(it.correctionText) },
                        extraUserPrompt = extraUserPrompt?.let { SecretRedactor.redact(it) },
                        language = lang
                    )
                }

                ensureActive()
                if (OverlayAgentHub.isPausedByUser.value) {
                    return@launch
                }

                val finding = ScreenFinding(
                    targetPackage = pkg,
                    headline = SecretRedactor.redact(result.headline),
                    details = SecretRedactor.redact(result.details),
                    spokenAnnouncement = SecretRedactor.redact(result.spokenAnnouncement),
                    confidenceLabel = SecretRedactor.redact(result.confidenceLabel),
                    captureMethod = effectiveFrame.captureMethod,
                    appliedRulesCount = activeRules.size
                )
                OverlayAgentHub.publishScreenFinding(finding)
                OverlayAgentHub.setAgentStatus(AgentStatus.SPEAKING)
                voiceManager?.speak(finding.spokenAnnouncement, force = true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: AiNotConfiguredException) {
                val msg = strings.aiKeyMissingHelpMessage
                OverlayAgentHub.publishScreenFinding(
                    ScreenFinding(
                        headline = if (lang == AgentLanguage.ENGLISH) "Add Gemini API Key" else "Gemini API Key প্রয়োজন",
                        details = msg,
                        spokenAnnouncement = msg,
                        confidenceLabel = if (lang == AgentLanguage.ENGLISH) "SETUP" else "সেটআপ"
                    )
                )
                OverlayAgentHub.setAgentStatus(AgentStatus.IDLE, msg)
            } catch (e: DirectGeminiApiException) {
                val safeMsg = if (e.httpCode == 401 || e.httpCode == 403) {
                    strings.aiKeyInvalidError
                } else {
                    SecretRedactor.redact(e.message)
                }
                OverlayAgentHub.publishScreenFinding(
                    ScreenFinding(
                        headline = if (lang == AgentLanguage.ENGLISH) "Inspection API Error" else "স্ক্রিন বিশ্লেষণ ত্রুটি",
                        details = safeMsg,
                        spokenAnnouncement = safeMsg,
                        confidenceLabel = "ERROR"
                    )
                )
                OverlayAgentHub.setAgentStatus(AgentStatus.IDLE, safeMsg)
            } catch (e: Exception) {
                Log.e(TAG, "Screen inspection failed", e)
                val safeErr = SecretRedactor.redact(e.localizedMessage ?: "Screen analysis error")
                OverlayAgentHub.setAgentStatus(AgentStatus.IDLE, safeErr)
            } finally {
                val current = coroutineContext[Job]
                if (current != null) {
                    OverlayAgentHub.clearActiveJob(current)
                }
            }
        }
        OverlayAgentHub.registerActiveJob(job)
    }

    fun applyCorrectionAndReEvaluate(rawCorrection: String, targetPackage: String = "") {
        val repo = repository ?: return
        val appCtx = appContextRef
        val cleaned = SecretRedactor.redact(rawCorrection.trim())
        if (cleaned.isBlank()) return

        val lang = WakeWordStateHolder.uiState.value.selectedLanguage
        val activePkg = targetPackage.ifBlank { lastFrame?.snapshot?.packageName.orEmpty() }

        OverlayAgentHub.interruptCurrentWork(
            reason = if (lang == AgentLanguage.ENGLISH) "User correction applied" else "ব্যবহারকারীর সংশোধন",
            keepVoiceInputActive = false
        )

        val scope = OverlayAgentHub.ensureActiveScope()
        scope.launch {
            repo.addCorrectionRule(correctionText = cleaned, targetPackage = activePkg)
            if (appCtx != null) {
                val latest = repo.getActiveCorrectionRulesForPackage(activePkg)
                EncryptedRuleCache.syncFromRoom(appCtx, latest)
            }
            OverlayAgentHub.addThought(
                if (lang == AgentLanguage.ENGLISH) {
                    "Saved correction: $cleaned — re-evaluating screen..."
                } else {
                    "সংশোধন সেভ হয়েছে: $cleaned — স্ক্রিন পুনরায় যাচাই করছে..."
                }
            )
            inspectCurrentScreen(extraUserPrompt = cleaned, overrideFrame = lastFrame)
        }
    }

    fun triggerVoiceInterruption(context: Context) {
        init(context)
        val lang = WakeWordStateHolder.uiState.value.selectedLanguage
        val vm = voiceManager ?: return
        vm.setLanguageTag(if (lang == AgentLanguage.ENGLISH) "en-US" else "bn-BD")

        OverlayAgentHub.interruptCurrentWork(
            reason = if (lang == AgentLanguage.ENGLISH) "Voice barge-in" else "ভয়েস বাধা",
            keepVoiceInputActive = true
        )

        vm.startBargeInListening(
            onSpeechDetected = {
                OverlayAgentHub.interruptCurrentWork(
                    reason = if (lang == AgentLanguage.ENGLISH) "User speaking" else "ব্যবহারকারী কথা বলছেন",
                    keepVoiceInputActive = true
                )
            },
            onCorrectionTranscript = { spokenText ->
                OverlayAgentHub.setListeningForCorrection(false)
                applyCorrectionAndReEvaluate(
                    rawCorrection = spokenText,
                    targetPackage = lastFrame?.snapshot?.packageName.orEmpty()
                )
            }
        )
    }

    fun toggleCorrectionRule(ruleId: Long, enabled: Boolean) {
        val repo = repository ?: return
        observerScope.launch {
            repo.toggleCorrectionRule(ruleId, enabled)
        }
    }

    fun deleteCorrectionRule(ruleId: Long) {
        val repo = repository ?: return
        observerScope.launch {
            repo.deleteCorrectionRule(ruleId)
        }
    }
}

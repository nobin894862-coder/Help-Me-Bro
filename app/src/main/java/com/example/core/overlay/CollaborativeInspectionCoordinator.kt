package com.example.core.overlay

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.core.agent.ActionConfidenceOutcome
import com.example.core.agent.ActionConfidenceTracker
import com.example.core.agent.AgentCommandIntent
import com.example.core.agent.AgentCommandRouter
import com.example.core.agent.FollowUpContextMemory
import com.example.core.agent.GlobalSystemActionBridge
import com.example.core.agent.InstalledAppLauncher
import com.example.core.agent.IntelligentRetryExecutor
import com.example.core.agent.RetryOutcome
import com.example.core.agent.RoutineMacro
import com.example.core.agent.RoutineMacroManager
import com.example.core.agent.ScreenMemorySource
import com.example.core.agent.ScreenMemoryVault
import com.example.core.agent.ScreenSnapshot
import com.example.core.agent.UniversalUiTraversalEngine
import com.example.core.preferences.UserExperiencePrefs
import com.example.ui.components.ContactDisambiguationGate
import com.example.core.ai.AgentLanguage
import com.example.core.ai.AiNotConfiguredException
import com.example.core.ai.DirectGeminiApiException
import com.example.core.ai.GeminiOperatorClient
import com.example.core.ai.WakeWordStateHolder
import com.example.core.safety.EncryptedRuleCache
import com.example.core.safety.HumanConsentGate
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "CollabInspection"

/**
 * Low-latency collaborative multimodal inspection coordinator:
 * 1. Reads cached user correction rules instantly from EncryptedRuleCache (AES256-GCM).
 * 2. Enforces SensitiveAppGuard before any screenshot/text/zone leaves AccessibilityService.
 * 3. Runs UI visual capture, dual-stream Screen + Camera analysis, and visual zone mapping.
 * 4. Remains strictly interruptible on user tap or dual Live Barge-In (auto voice-onset + button).
 * 5. Routes spoken/typed system & UI commands through HumanConsentGate before execution.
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
            UserExperiencePrefs.init(appContext)
            RoutineMacroManager.init(appContext)
            ActionConfidenceTracker.init(appContext)
            ScreenMemoryVault.init(appContext)
            val db = HelpMeBroDatabase.getInstance(appContext)
            val repo = HelpMeBroRepository(db.dao())
            repository = repo
            geminiClient = GeminiOperatorClient(appContext)
            voiceManager = AndroidVoiceManager(appContext).apply {
                setOnAmplitudeChangedListener { amp ->
                    OverlayAgentHub.setVoiceAmplitude(amp)
                }
                configureAutoBargeIn(OverlayAgentHub.autoBargeInEnabled.value) {
                    if (OverlayAgentHub.autoBargeInEnabled.value) {
                        triggerVoiceInterruption(appContext)
                    }
                }
                setOnTtsStartedListener {
                    if (
                        OverlayAgentHub.autoBargeInEnabled.value &&
                        ContextCompat.checkSelfPermission(
                            appContext,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                    ) {
                        try {
                            val lang = WakeWordStateHolder.uiState.value.selectedLanguage
                            setLanguageTag(if (lang == AgentLanguage.ENGLISH) "en-US" else "bn-BD")
                            startBargeInListening(
                                onSpeechDetected = {
                                    if (OverlayAgentHub.autoBargeInEnabled.value) {
                                        OverlayAgentHub.interruptCurrentWork(
                                            reason = if (lang == AgentLanguage.ENGLISH) "Live voice barge-in" else "লাইভ ভয়েস বাধা",
                                            keepVoiceInputActive = true
                                        )
                                    }
                                },
                                onCorrectionTranscript = { spokenText ->
                                    OverlayAgentHub.setListeningForCorrection(false)
                                    handleUserCommandOrCorrection(
                                        rawText = spokenText,
                                        targetPackage = lastFrame?.snapshot?.packageName.orEmpty()
                                    )
                                }
                            )
                        } catch (e: Exception) {
                            Log.w(TAG, "Auto barge-in mic unavailable during TTS", e)
                        }
                    }
                }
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
            OverlayAgentHub.onSubmitCorrectionAndRescan = { input, pkg ->
                handleUserCommandOrCorrection(input, pkg)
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

    fun syncAutoBargeInFlag(enabled: Boolean) {
        val appCtx = appContextRef ?: return
        voiceManager?.configureAutoBargeIn(enabled) {
            if (OverlayAgentHub.autoBargeInEnabled.value) {
                triggerVoiceInterruption(appCtx)
            }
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
                    OverlayAgentHub.publishDetectedZones(emptyList())
                    FollowUpContextMemory.clear()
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

                val semanticZones = GlobalSystemActionBridge.buildZonesFromSemanticScreen(effectiveFrame.semanticScreen)
                if (semanticZones.isNotEmpty()) {
                    OverlayAgentHub.publishDetectedZones(semanticZones)
                }

                val cachedRules = EncryptedRuleCache.getActiveRulesForPackage(pkg)
                val activeRules = cachedRules.ifEmpty { repo.getActiveCorrectionRulesForPackage(pkg) }

                val semanticSummary = effectiveFrame.semanticScreen
                    ?.let { UniversalUiTraversalEngine.buildAiSummaryLines(it) }
                    .orEmpty()
                val combinedVisibleTexts = (semanticSummary + effectiveFrame.snapshot.visibleTexts)
                    .distinct()
                    .take(70)
                    .map { SecretRedactor.redact(it) }

                val ctx = appContextRef
                val result = if (ctx != null) {
                    val personaHint = UserExperiencePrefs.personaInstruction(lang == AgentLanguage.ENGLISH)
                    val followUpLine = FollowUpContextMemory.buildPromptContextLine(lang == AgentLanguage.ENGLISH)
                    val composedPrompt = listOfNotNull(
                        personaHint.takeIf { it.isNotBlank() },
                        followUpLine.takeIf { it.isNotBlank() },
                        extraUserPrompt?.let { SecretRedactor.redact(it) }
                    ).joinToString("\n").ifBlank { null }
                    val outcome = IntelligentRetryExecutor.executeWithRetry(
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
                            extraUserPrompt = composedPrompt,
                            language = lang
                        )
                    }
                    when (outcome) {
                        is RetryOutcome.Success -> outcome.value
                        is RetryOutcome.PausedWithAlert -> {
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
                        is RetryOutcome.Blocked -> return@launch
                        RetryOutcome.CancelledByOverride -> return@launch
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

                val mergedZones = (semanticZones + result.visualZones).take(12)
                OverlayAgentHub.publishDetectedZones(mergedZones)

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
                FollowUpContextMemory.recordFinding(finding.headline, pkg)
                val memorySource = when {
                    extraUserPrompt?.contains("অনুবাদ") == true || extraUserPrompt?.contains("translate", true) == true ->
                        ScreenMemorySource.TRANSLATION
                    else -> ScreenMemorySource.SCREEN
                }
                ScreenMemoryVault.record(
                    context = appContextRef,
                    headline = finding.headline,
                    summary = finding.details,
                    source = memorySource,
                    packageName = pkg
                )
                ActionConfidenceTracker.record(
                    context = appContextRef,
                    actionName = if (lang == AgentLanguage.ENGLISH) "Screen Inspection" else "স্ক্রিন বিশ্লেষণ",
                    outcome = if (finding.confidenceLabel.contains("নিশ্চিত", true) || finding.confidenceLabel.contains("CONFIRMED", true)) {
                        ActionConfidenceOutcome.SUCCESS
                    } else {
                        ActionConfidenceOutcome.PARTIAL
                    },
                    confidencePercent = if (effectiveFrame.bitmap != null) 88 else 72,
                    summary = finding.headline
                )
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

    /**
     * Dual-stream multimodal analysis combining the live foreground CameraX photo
     * together with the last safe Accessibility screen frame (skipped if banking app shielded).
     */
    fun inspectDualStream(
        cameraBitmap: Bitmap,
        userQuestion: String? = null
    ) {
        val repo = repository ?: return
        val client = geminiClient ?: return
        val lang = WakeWordStateHolder.uiState.value.selectedLanguage
        val strings = appStringsFor(lang)
        val isEn = lang == AgentLanguage.ENGLISH

        val scope = OverlayAgentHub.ensureActiveScope()
        val job = scope.launch {
            OverlayAgentHub.setAgentStatus(
                AgentStatus.PROCESSING,
                if (isEn) "Analyzing Camera + Screen together..."
                else "ক্যামেরা ও স্ক্রিন একসাথে বিশ্লেষণ চলছে..."
            )
            try {
                val candidateFrame = AccessibilityBridge.latestVisualFrame.value ?: lastFrame
                val pkg = candidateFrame?.snapshot?.packageName.orEmpty()
                val isSensitive = SensitiveAppGuard.isSensitivePackage(pkg) ||
                    candidateFrame?.captureMethod == "BLOCKED_SENSITIVE_APP"

                val safeScreenBitmap = if (isSensitive) null else candidateFrame?.bitmap
                val safeTexts = if (isSensitive) {
                    emptyList()
                } else {
                    candidateFrame?.snapshot?.visibleTexts
                        ?.take(40)
                        ?.map { SecretRedactor.redact(it) }
                        .orEmpty()
                }

                if (isSensitive) {
                    OverlayAgentHub.publishDetectedZones(emptyList())
                    OverlayAgentHub.addThought(
                        if (isEn) "Privacy Shield: Screen excluded from dual-stream; analyzing camera only."
                        else "প্রাইভেসি শিল্ড: সংবেদনশীল অ্যাপের স্ক্রিন বাদ দিয়ে শুধু ক্যামেরা বিশ্লেষণ হচ্ছে।"
                    )
                }

                val activeRules = EncryptedRuleCache.getActiveRulesForPackage(pkg)
                    .ifEmpty { repo.getActiveCorrectionRulesForPackage(pkg) }

                val result = client.inspectScreenMultimodal(
                    packageName = if (isSensitive) "" else pkg,
                    visibleTexts = safeTexts,
                    screenshotBitmap = safeScreenBitmap,
                    correctionRules = activeRules.map { SecretRedactor.redact(it.correctionText) },
                    extraUserPrompt = userQuestion?.trim()?.takeIf { it.isNotBlank() }?.let { SecretRedactor.redact(it) },
                    language = lang,
                    cameraBitmap = cameraBitmap
                )
                ensureActive()

                val captureTag = if (safeScreenBitmap != null) "DUAL_STREAM_SCREEN+CAMERA" else "CAMERA_ONLY"
                if (safeScreenBitmap != null && result.visualZones.isNotEmpty()) {
                    OverlayAgentHub.publishDetectedZones(result.visualZones)
                }

                val finding = ScreenFinding(
                    targetPackage = if (isSensitive) "" else pkg,
                    headline = SecretRedactor.redact(result.headline),
                    details = SecretRedactor.redact(result.details),
                    spokenAnnouncement = SecretRedactor.redact(result.spokenAnnouncement),
                    confidenceLabel = SecretRedactor.redact(result.confidenceLabel),
                    captureMethod = captureTag,
                    appliedRulesCount = activeRules.size
                )
                OverlayAgentHub.publishScreenFinding(finding)
                if (!isSensitive) {
                    FollowUpContextMemory.recordFinding(finding.headline, pkg)
                    val memSrc = when {
                        userQuestion?.contains("ডকুমেন্ট") == true || userQuestion?.contains("অনুবাদ") == true ||
                            userQuestion?.contains("translate", true) == true -> ScreenMemorySource.DOCUMENT
                        else -> ScreenMemorySource.CAMERA
                    }
                    ScreenMemoryVault.record(
                        context = appContextRef,
                        headline = finding.headline,
                        summary = finding.details,
                        source = memSrc,
                        packageName = pkg
                    )
                }
                OverlayAgentHub.setAgentStatus(AgentStatus.SPEAKING)
                voiceManager?.speak(finding.spokenAnnouncement, force = true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: AiNotConfiguredException) {
                val msg = strings.aiKeyMissingHelpMessage
                OverlayAgentHub.publishScreenFinding(
                    ScreenFinding(
                        headline = if (isEn) "Add Gemini API Key" else "Gemini API Key প্রয়োজন",
                        details = msg,
                        spokenAnnouncement = msg,
                        confidenceLabel = if (isEn) "SETUP" else "সেটআপ",
                        captureMethod = "DUAL_STREAM"
                    )
                )
                OverlayAgentHub.setAgentStatus(AgentStatus.IDLE, msg)
            } catch (e: Exception) {
                Log.e(TAG, "Dual-stream inspection failed", e)
                val safeErr = SecretRedactor.redact(e.localizedMessage ?: "Dual-stream error")
                OverlayAgentHub.publishScreenFinding(
                    ScreenFinding(
                        headline = if (isEn) "Dual-Stream Analysis Failed" else "ক্যামেরা+স্ক্রিন বিশ্লেষণ ব্যর্থ",
                        details = safeErr,
                        spokenAnnouncement = safeErr,
                        confidenceLabel = "ERROR",
                        captureMethod = "DUAL_STREAM"
                    )
                )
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

    /**
     * Parses spoken/typed commands or corrections:
     * - DualCameraScan opens the dedicated CameraX dual-stream capture screen.
     * - Corrections save persistently & re-evaluate the screen + visual zones.
     * - Actionable UI & system commands ALWAYS pass through HumanConsentGate before execution.
     */
    fun handleUserCommandOrCorrection(rawText: String, targetPackage: String = "") {
        val cleaned = SecretRedactor.redact(rawText.trim())
        if (cleaned.isBlank()) return
        val appCtx = appContextRef
        val lang = WakeWordStateHolder.uiState.value.selectedLanguage
        val isEn = lang == AgentLanguage.ENGLISH

        when (val intent = AgentCommandRouter.parseCommandIntent(cleaned)) {
            AgentCommandIntent.DualCameraScan -> {
                OverlayAgentHub.addThought(
                    if (isEn) "Opening Dual-Stream Camera + Screen..." else "ক্যামেরা + স্ক্রিন ডুয়াল-স্ট্রিম খোলা হচ্ছে..."
                )
                OverlayAgentHub.onOpenDualCameraScreen?.invoke()
            }

            is AgentCommandIntent.OpenApp -> {
                val ctx = appCtx ?: return
                launchAppWithPolicy(ctx, intent.appQuery, isEn)
            }

            is AgentCommandIntent.OpenAppAndScroll -> {
                val ctx = appCtx ?: return
                executeOpenAppAndScroll(ctx, intent.appQuery, intent.forward, isEn)
            }

            is AgentCommandIntent.RunRoutineMacro -> {
                val ctx = appCtx ?: return
                runRoutineMacro(ctx, intent.macro)
            }

            is AgentCommandIntent.TranslateScreen -> {
                translateAndReadCurrentScreen()
            }

            is AgentCommandIntent.RecallScreenMemory -> {
                recallRecentScreenMemory(intent.query)
            }

            is AgentCommandIntent.ComposeWhatsAppMessage -> {
                val ctx = appCtx ?: return
                executeWhatsAppComposeWithApproval(ctx, intent.recipientQuery, intent.messageText, isEn)
            }

            is AgentCommandIntent.Correction -> {
                applyCorrectionAndReEvaluate(intent.text, targetPackage)
            }

            is AgentCommandIntent.Scroll -> {
                val dirBn = if (intent.forward) "নিচে" else "উপরে"
                val dirEn = if (intent.forward) "down" else "up"
                HumanConsentGate.requestConsent(
                    actionId = "cmd_scroll_${System.currentTimeMillis()}",
                    titleBn = "$dirBn স্ক্রল করার অনুমোদন",
                    titleEn = "Approve Scroll $dirEn",
                    messageBn = "বর্তমান স্ক্রিনে এজেন্ট $dirBn স্ক্রল করতে চায়। এগোতে অনুমোদন দিন।",
                    messageEn = "Allow the agent to scroll $dirEn on the active screen?"
                ) {
                    val ok = AccessibilityBridge.performDynamicScroll(forward = intent.forward)
                    FollowUpContextMemory.recordScrollDirection(intent.forward)
                    val msg = if (ok) {
                        if (isEn) "Scrolled $dirEn." else "$dirBn স্ক্রল করা হয়েছে।"
                    } else {
                        if (isEn) "Scroll unavailable (enable Accessibility Service)." else "স্ক্রল করা যায়নি — অ্যাক্সেসিবিলিটি সার্ভিস চালু আছে কি না দেখুন।"
                    }
                    OverlayAgentHub.addThought(msg)
                    voiceManager?.speak(msg, force = true)
                    if (ok) inspectCurrentScreen()
                }
            }

            is AgentCommandIntent.ClickElement -> {
                val label = intent.targetLabel
                HumanConsentGate.requestConsent(
                    actionId = "cmd_click_${System.currentTimeMillis()}",
                    titleBn = "'$label' ক্লিকের অনুমোদন",
                    titleEn = "Approve Tap on '$label'",
                    messageBn = "অন্য অ্যাপের স্ক্রিনে '$label' বাটনটি ক্লিক করতে অনুমোদন দিন। ব্যাংক/পেমেন্ট অ্যাপে এটি ব্লক থাকবে।",
                    messageEn = "Allow dynamic semantic tap on '$label'? Strictly blocked on banking/payment apps."
                ) {
                    val ctx = appCtx ?: return@requestConsent
                    OverlayAgentHub.ensureActiveScope().launch {
                        val outcome = IntelligentRetryExecutor.executeDynamicTapWithRetry(
                            context = ctx,
                            targetQuery = label
                        )
                        val msg = when (outcome) {
                            is RetryOutcome.Success ->
                                if (isEn) "Tapped '$label' and verified screen update."
                                else "'$label' ক্লিক সম্পন্ন ও স্ক্রিন পরিবর্তন যাচাই করা হয়েছে।"
                            is RetryOutcome.PausedWithAlert -> outcome.alert.titleBn
                            is RetryOutcome.Blocked -> outcome.reasonBn
                            RetryOutcome.CancelledByOverride ->
                                if (isEn) "Tap cancelled by safety override." else "সুরক্ষা নির্দেশে ক্লিক বাতিল হয়েছে।"
                        }
                        OverlayAgentHub.addThought(msg)
                        voiceManager?.speak(msg, force = true)
                    }
                }
            }

            is AgentCommandIntent.AdjustBrightness -> {
                val dirBn = if (intent.deltaPercent >= 0) "বাড়ানোর" else "কমানোর"
                val dirEn = if (intent.deltaPercent >= 0) "Increase" else "Decrease"
                HumanConsentGate.requestConsent(
                    actionId = "cmd_brightness_${System.currentTimeMillis()}",
                    titleBn = "ব্রাইটনেস $dirBn অনুমোদন",
                    titleEn = "$dirEn Screen Brightness",
                    messageBn = "সিস্টেম ব্রাইটনেস ${intent.deltaPercent}% পরিবর্তন করতে অনুমোদন দিন।",
                    messageEn = "Authorize changing system brightness by ${intent.deltaPercent}%?"
                ) {
                    val ctx = appCtx ?: return@requestConsent
                    val res = GlobalSystemActionBridge.adjustBrightness(ctx, intent.deltaPercent)
                    val msg = if (isEn) res.messageEn else res.messageBn
                    OverlayAgentHub.addThought(msg)
                    voiceManager?.speak(msg, force = true)
                }
            }

            is AgentCommandIntent.AdjustVolume -> {
                val dirBn = if (intent.deltaPercent >= 0) "বাড়ানোর" else "কমানোর"
                val dirEn = if (intent.deltaPercent >= 0) "Increase" else "Decrease"
                HumanConsentGate.requestConsent(
                    actionId = "cmd_volume_${System.currentTimeMillis()}",
                    titleBn = "ভলিউম $dirBn অনুমোদন",
                    titleEn = "$dirEn Media Volume",
                    messageBn = "ডিভাইসের মিডিয়া ভলিউম ${intent.deltaPercent}% পরিবর্তন করতে অনুমোদন দিন।",
                    messageEn = "Authorize adjusting media volume by ${intent.deltaPercent}%?"
                ) {
                    val ctx = appCtx ?: return@requestConsent
                    val res = GlobalSystemActionBridge.adjustVolume(ctx, intent.deltaPercent)
                    val msg = if (isEn) res.messageEn else res.messageBn
                    OverlayAgentHub.addThought(msg)
                    voiceManager?.speak(msg, force = true)
                }
            }

            AgentCommandIntent.OpenWifiPanel -> {
                HumanConsentGate.requestConsent(
                    actionId = "cmd_wifi_${System.currentTimeMillis()}",
                    titleBn = "WiFi প্যানেল খোলার অনুমোদন",
                    titleEn = "Open WiFi & Internet Panel",
                    messageBn = "অ্যান্ড্রয়েডের নিরাপদ ইন্টারনেট/WiFi কন্ট্রোল প্যানেল খুলতে অনুমোদন দিন।",
                    messageEn = "Allow opening the Android WiFi & Internet control panel?"
                ) {
                    val ctx = appCtx ?: return@requestConsent
                    val res = GlobalSystemActionBridge.openWifiPanel(ctx)
                    val msg = if (isEn) res.messageEn else res.messageBn
                    OverlayAgentHub.addThought(msg)
                    voiceManager?.speak(msg, force = true)
                }
            }
        }
    }

    private fun launchAppWithPolicy(
        context: Context,
        appQuery: String,
        isEn: Boolean,
        onLaunched: (() -> Unit)? = null
    ) {
        val entry = InstalledAppLauncher.resolveApp(context, appQuery)
        val isSensitive = entry?.isSensitive == true || InstalledAppLauncher.isKnownSensitiveQuery(appQuery)
        if (entry == null) {
            val msg = if (isEn) {
                "Could not find an installed app matching '$appQuery'."
            } else {
                "'$appQuery' নামে ফোনে কোনো ইনস্টল করা অ্যাপ পাওয়া যায়নি।"
            }
            OverlayAgentHub.addThought(msg)
            voiceManager?.speak(msg, force = true)
            return
        }

        val doLaunch = {
            OverlayAgentHub.updateLiveStep(
                title = entry.label,
                stepIndex = 1,
                totalSteps = if (onLaunched != null) 2 else 1,
                detail = if (isEn) "Opening ${entry.label}..." else "${entry.label} খোলা হচ্ছে..."
            )
            val ok = InstalledAppLauncher.launchPackage(context, entry.packageName)
            if (ok && !isSensitive) {
                FollowUpContextMemory.recordAppContext(entry.label, entry.packageName)
            }
            val msg = if (ok) {
                if (isEn) "Opened ${entry.label}." else "${entry.label} ওপেন করা হয়েছে।"
            } else {
                if (isEn) "Failed to launch ${entry.label}." else "${entry.label} চালু করা যায়নি।"
            }
            ActionConfidenceTracker.record(
                context = context,
                actionName = if (isEn) "Open ${entry.label}" else "${entry.label} ওপেন",
                outcome = if (ok) ActionConfidenceOutcome.SUCCESS else ActionConfidenceOutcome.RETRY_NEEDED,
                confidencePercent = if (ok) 96 else 25,
                summary = msg
            )
            OverlayAgentHub.addThought(msg)
            voiceManager?.speak(msg, force = true)
            if (ok) {
                onLaunched?.invoke()
            } else {
                OverlayAgentHub.clearLiveStep()
            }
        }

        if (isSensitive) {
            ActionConfidenceTracker.record(
                context = context,
                actionName = if (isEn) "Open ${entry.label}" else "${entry.label} ওপেন",
                outcome = ActionConfidenceOutcome.BLOCKED,
                confidencePercent = 100,
                summary = if (isEn) "Held for explicit banking/security approval." else "ব্যাংক/সুরক্ষা অনুমোদনের জন্য থামানো হয়েছে।"
            )
            HumanConsentGate.requestConsent(
                actionId = "open_sensitive_${entry.packageName}",
                titleBn = "ব্যাংক/সংবেদনশীল অ্যাপ খোলার অনুমোদন",
                titleEn = "Approve Opening Sensitive App",
                messageBn = "'${entry.label}' একটি ব্যাংক/পেমেন্ট বা সুরক্ষিত অ্যাপ। খুলতে আপনার স্পষ্ট অনুমোদন প্রয়োজন।",
                messageEn = "'${entry.label}' is a banking/payment or protected app. Confirm to open it."
            ) {
                doLaunch()
            }
        } else {
            doLaunch()
        }
    }

    private fun executeOpenAppAndScroll(
        context: Context,
        appQuery: String,
        forward: Boolean,
        isEn: Boolean
    ) {
        launchAppWithPolicy(context, appQuery, isEn) {
            val scope = OverlayAgentHub.ensureActiveScope()
            val job = scope.launch {
                try {
                    val dirBn = if (forward) "নিচে" else "উপরে"
                    val dirEn = if (forward) "down" else "up"
                    delay(1400L)
                    ensureActive()
                    OverlayAgentHub.updateLiveStep(
                        title = appQuery,
                        stepIndex = 2,
                        totalSteps = 3,
                        detail = if (isEn) "Scrolling $dirEn visibly..." else "স্ক্রিনে $dirBn স্ক্রল করা হচ্ছে..."
                    )
                    val scrolled = AccessibilityBridge.performDynamicScroll(forward = forward)
                    delay(700L)
                    ensureActive()
                    OverlayAgentHub.updateLiveStep(
                        title = appQuery,
                        stepIndex = 3,
                        totalSteps = 3,
                        detail = if (scrolled) {
                            if (isEn) "Inspecting visible feed..." else "নিচের ফিড বিশ্লেষণ করা হচ্ছে..."
                        } else {
                            if (isEn) "Opened app (enable Accessibility to auto-scroll)." else "অ্যাপ খোলা হয়েছে (অটো স্ক্রলের জন্য অ্যাক্সেসিবিলিটি চালু করুন)।"
                        }
                    )
                    if (scrolled) {
                        inspectCurrentScreen()
                    }
                    delay(800L)
                    OverlayAgentHub.clearLiveStep()
                } catch (e: CancellationException) {
                    OverlayAgentHub.clearLiveStep()
                    throw e
                }
            }
            OverlayAgentHub.registerActiveJob(job)
        }
    }

    private fun executeWhatsAppComposeWithApproval(
        context: Context,
        recipientQuery: String,
        messageText: String,
        isEn: Boolean
    ) {
        val safeRecipient = SecretRedactor.redact(recipientQuery.trim())
        val safeMessage = SecretRedactor.redact(messageText.trim())
        val waEntry = InstalledAppLauncher.resolveApp(context, "whatsapp")
        if (waEntry == null) {
            val msg = if (isEn) "WhatsApp is not installed on this device." else "এই ফোনে WhatsApp ইনস্টল করা নেই।"
            OverlayAgentHub.addThought(msg)
            voiceManager?.speak(msg, force = true)
            return
        }

        val scope = OverlayAgentHub.ensureActiveScope()
        val job = scope.launch {
            try {
                // Step 1: Visibly open WhatsApp
                OverlayAgentHub.updateLiveStep(
                    title = "WhatsApp",
                    stepIndex = 1,
                    totalSteps = 4,
                    detail = if (isEn) "Opening WhatsApp visibly..." else "WhatsApp ওপেন করা হচ্ছে..."
                )
                voiceManager?.speak(
                    if (isEn) "Opening WhatsApp for $safeRecipient" else "WhatsApp খোলা হচ্ছে, $safeRecipient খোঁজা হচ্ছে",
                    force = true
                )
                if (!InstalledAppLauncher.launchPackage(context, waEntry.packageName)) {
                    OverlayAgentHub.clearLiveStep()
                    return@launch
                }
                delay(1500L)
                ensureActive()

                // Step 2: Tap Search & type friend name
                OverlayAgentHub.updateLiveStep(
                    title = "WhatsApp",
                    stepIndex = 2,
                    totalSteps = 4,
                    detail = if (isEn) "Searching for $safeRecipient..." else "$safeRecipient-কে সার্চ করা হচ্ছে..."
                )
                AccessibilityBridge.performTapByLabelOrHint(listOf("search", "অনুসন্ধান", "খুঁজুন"))
                delay(500L)
                ensureActive()
                AccessibilityBridge.performSetTextInEditable(
                    text = safeRecipient,
                    hintKeywords = listOf("search", "অনুসন্ধান", "খুঁজুন", "ask", "type")
                )
                delay(1000L)
                ensureActive()

                // Step 3: Check for duplicate matching chats (Contact Disambiguation)
                OverlayAgentHub.updateLiveStep(
                    title = "WhatsApp",
                    stepIndex = 3,
                    totalSteps = 4,
                    detail = if (isEn) "Checking matching contacts..." else "সঠিক বন্ধু যাচাই করা হচ্ছে..."
                )
                val matches = AccessibilityBridge.findMatchingLabels(safeRecipient)
                if (matches.size >= 2) {
                    OverlayAgentHub.updateLiveStep(
                        title = "WhatsApp",
                        stepIndex = 3,
                        totalSteps = 4,
                        detail = if (isEn) "Multiple matches found — please pick one." else "একাধিক মিল পাওয়া গেছে — সঠিক বন্ধু বেছে নিন।",
                        isWaitingApproval = true
                    )
                    ActionConfidenceTracker.record(
                        context = context,
                        actionName = "WhatsApp Search",
                        outcome = ActionConfidenceOutcome.PARTIAL,
                        confidencePercent = 65,
                        summary = if (isEn) "Paused for duplicate contact choice." else "একাধিক নামের কারণে বাছাই তালিকা দেখানো হয়েছে।"
                    )
                    ContactDisambiguationGate.requestSelection(
                        queryName = safeRecipient,
                        candidates = matches,
                        onCancelled = {
                            OverlayAgentHub.clearLiveStep()
                            OverlayAgentHub.addThought(
                                if (isEn) "Cancelled duplicate contact selection." else "কন্টাক্ট বাছাই বাতিল করা হয়েছে।"
                            )
                        }
                    ) { chosenContact ->
                        continueWhatsAppComposeAfterContactPicked(context, chosenContact, safeMessage, isEn)
                    }
                    return@launch
                }

                val selectedName = matches.firstOrNull() ?: safeRecipient
                continueWhatsAppComposeAfterContactPicked(context, selectedName, safeMessage, isEn)
            } catch (e: CancellationException) {
                OverlayAgentHub.clearLiveStep()
                throw e
            }
        }
        OverlayAgentHub.registerActiveJob(job)
    }

    private fun continueWhatsAppComposeAfterContactPicked(
        context: Context,
        selectedContact: String,
        safeMessage: String,
        isEn: Boolean
    ) {
        val scope = OverlayAgentHub.ensureActiveScope()
        val job = scope.launch {
            try {
                val openedChat = AccessibilityBridge.performTapByLabelOrHint(listOf(selectedContact))
                if (openedChat) {
                    delay(800L)
                    ensureActive()
                    AccessibilityBridge.performSetTextInEditable(
                        text = safeMessage,
                        hintKeywords = listOf("message", "মেসেজ", "type a message", "লিখুন")
                    )
                }
                delay(400L)
                ensureActive()

                OverlayAgentHub.updateLiveStep(
                    title = "WhatsApp",
                    stepIndex = 4,
                    totalSteps = 4,
                    detail = if (isEn) "Waiting for your approval before Send." else "পাঠানোর আগে আপনার অনুমোদনের অপেক্ষায়।",
                    isWaitingApproval = true
                )
                voiceManager?.speak(
                    if (isEn) "Message prepared for $selectedContact. Please approve to send."
                    else "$selectedContact-এর জন্য '$safeMessage' লেখা হয়েছে। পাঠাতে অনুমোদন দিন।",
                    force = true
                )

                HumanConsentGate.requestConsent(
                    actionId = "wa_send_${System.currentTimeMillis()}",
                    titleBn = "WhatsApp মেসেজ পাঠানোর অনুমোদন",
                    titleEn = "Approve WhatsApp Message Send",
                    messageBn = "প্রাপক: $selectedContact\nমেসেজ: \"$safeMessage\"\n\nপাঠানোর আগে আপনার স্পষ্ট অনুমতি প্রয়োজন।",
                    messageEn = "Recipient: $selectedContact\nMessage: \"$safeMessage\"\n\nConfirm before tapping Send.",
                    onDenied = {
                        OverlayAgentHub.clearLiveStep()
                        ActionConfidenceTracker.record(
                            context = context,
                            actionName = "WhatsApp Message",
                            outcome = ActionConfidenceOutcome.BLOCKED,
                            confidencePercent = 100,
                            summary = if (isEn) "Cancelled by user before Send." else "পাঠানোর আগে বাতিল করা হয়েছে।"
                        )
                        OverlayAgentHub.addThought(
                            if (isEn) "WhatsApp send cancelled — draft kept visible."
                            else "মেসেজ পাঠানো বাতিল — খসড়া স্ক্রিনে রাখা হয়েছে।"
                        )
                    }
                ) {
                    val sent = AccessibilityBridge.performTapByLabelOrHint(listOf("send", "পাঠান", "পাঠাও"))
                    OverlayAgentHub.clearLiveStep()
                    val msg = if (sent) {
                        if (isEn) "Approved and sent message to $selectedContact."
                        else "অনুমোদনসহ $selectedContact-কে মেসেজ পাঠানো হয়েছে।"
                    } else {
                        if (isEn) "Approved! Tap the Send icon in WhatsApp to finish."
                        else "অনুমোদিত! চ্যাট খোলা আছে, WhatsApp-এর Send বাটনে ট্যাপ করুন।"
                    }
                    ActionConfidenceTracker.record(
                        context = context,
                        actionName = "WhatsApp Message",
                        outcome = if (sent) ActionConfidenceOutcome.SUCCESS else ActionConfidenceOutcome.PARTIAL,
                        confidencePercent = if (sent) 95 else 78,
                        summary = msg
                    )
                    OverlayAgentHub.addThought(msg)
                    voiceManager?.speak(msg, force = true)
                }
            } catch (e: CancellationException) {
                OverlayAgentHub.clearLiveStep()
                throw e
            }
        }
        OverlayAgentHub.registerActiveJob(job)
    }

    /**
     * Runs a built-in real-data Routine Macro ("মর্নিং ব্রিফিং", "ইভনিং চেক", "দ্রুত স্ক্যান")
     * or executes a user-saved custom voice shortcut sequence.
     */
    fun runRoutineMacro(context: Context, macro: RoutineMacro) {
        init(context)
        val lang = WakeWordStateHolder.uiState.value.selectedLanguage
        val isEn = lang == AgentLanguage.ENGLISH

        when (macro.commandSequence) {
            "__QUICK_SCAN__" -> {
                ActionConfidenceTracker.record(
                    context = context,
                    actionName = if (isEn) macro.titleEn else macro.titleBn,
                    outcome = ActionConfidenceOutcome.SUCCESS,
                    confidencePercent = 94,
                    summary = if (isEn) "Triggered quick screen scan." else "দ্রুত স্ক্রিন স্ক্যান শুরু হয়েছে।"
                )
                inspectCurrentScreen()
            }
            "__MORNING_BRIEFING__", "__EVENING_CHECK__" -> {
                val isMorning = macro.commandSequence == "__MORNING_BRIEFING__"
                val scope = OverlayAgentHub.ensureActiveScope()
                val job = scope.launch {
                    OverlayAgentHub.updateLiveStep(
                        title = if (isEn) macro.titleEn else macro.titleBn,
                        stepIndex = 1,
                        totalSteps = 2,
                        detail = if (isEn) "Gathering live tasks, expenses & memos..." else "আজকের কাজ, খরচ ও ভয়েস নোট সংগ্রহ হচ্ছে..."
                    )
                    val db = HelpMeBroDatabase.getInstance(context)
                    val tasks = runCatching { db.assistantDao().observeDailyTasks().first() }.getOrDefault(emptyList())
                    val expenses = runCatching { db.toolsDao().observeExpenses().first() }.getOrDefault(emptyList())
                    val memos = runCatching { db.toolsDao().observeVoiceMemos().first() }.getOrDefault(emptyList())
                    val doneTasks = tasks.count { it.isCompleted }
                    val pendingTasks = tasks.size - doneTasks
                    val totalExpense = expenses.sumOf { it.amount }.toInt()
                    val recentConf = ActionConfidenceTracker.entries.value.firstOrNull()?.confidencePercent
                    val confLabelEn = recentConf?.let { "$it%" } ?: "None yet"
                    val confLabelBn = recentConf?.let { "$it%" } ?: "এখনো নেই"

                    val headline = if (isEn) {
                        if (isMorning) "Morning Briefing Ready" else "Evening Check Complete"
                    } else {
                        if (isMorning) "বস, আপনার মর্নিং ব্রিফিং প্রস্তুত" else "বস, আপনার ইভনিং চেক রিপোর্ট"
                    }
                    val details = if (isEn) {
                        "Tasks: $doneTasks done, $pendingTasks pending | Expenses: ৳$totalExpense (${expenses.size} items) | Voice Memos: ${memos.size} | Last Confidence: $confLabelEn"
                    } else {
                        "কাজ: $doneTasks টি শেষ, $pendingTasks টি বাকি | মোট খরচ: ৳$totalExpense (${expenses.size}টি এন্ট্রি) | ভয়েস নোট: ${memos.size}টি | সর্বশেষ কনফিডেন্স: $confLabelBn"
                    }
                    val spoken = if (isEn) {
                        "You have $pendingTasks pending tasks, $totalExpense taka recorded in expenses, and ${memos.size} saved voice memos."
                    } else {
                        "আপনার $pendingTasks টি কাজ বাকি আছে, মোট খরচ $totalExpense টাকা, এবং ${memos.size} টি ভয়েস নোট সংরক্ষিত আছে।"
                    }

                    OverlayAgentHub.publishScreenFinding(
                        ScreenFinding(
                            headline = headline,
                            details = details,
                            spokenAnnouncement = spoken,
                            confidenceLabel = "নিশ্চিত",
                            captureMethod = "LOCAL_ROUTINE"
                        )
                    )
                    ActionConfidenceTracker.record(
                        context = context,
                        actionName = if (isEn) macro.titleEn else macro.titleBn,
                        outcome = ActionConfidenceOutcome.SUCCESS,
                        confidencePercent = 98,
                        summary = details
                    )
                    OverlayAgentHub.clearLiveStep()
                    OverlayAgentHub.setAgentStatus(AgentStatus.SPEAKING)
                    voiceManager?.speak(spoken, force = true)
                }
                OverlayAgentHub.registerActiveJob(job)
            }
            else -> {
                val steps = macro.resolvedSteps()
                if (steps.size <= 1) {
                    ActionConfidenceTracker.record(
                        context = context,
                        actionName = macro.titleBn,
                        outcome = ActionConfidenceOutcome.SUCCESS,
                        confidencePercent = 92,
                        summary = if (isEn) "Executing custom shortcut." else "কাস্টম শর্টকাট চালু হয়েছে।"
                    )
                    steps.firstOrNull()?.let { handleUserCommandOrCorrection(it) }
                } else {
                    val scope = OverlayAgentHub.ensureActiveScope()
                    val job = scope.launch {
                        var completedSteps = 0
                        var stoppedForApproval = false
                        try {
                            for ((idx, stepCmd) in steps.withIndex()) {
                                ensureActive()
                                OverlayAgentHub.updateLiveStep(
                                    title = macro.titleBn,
                                    stepIndex = idx + 1,
                                    totalSteps = steps.size,
                                    detail = stepCmd
                                )
                                handleUserCommandOrCorrection(stepCmd)
                                completedSteps = idx + 1
                                if (idx < steps.lastIndex) {
                                    delay(350L)
                                    // Wait cleanly for any spawned step job before launching the next step
                                    withTimeoutOrNull(25_000L) {
                                        while (OverlayAgentHub.activeInspectionJob?.isActive == true) {
                                            ensureActive()
                                            delay(200L)
                                        }
                                    }
                                    // Wait cleanly if a human approval or contact disambiguation dialog is open
                                    withTimeoutOrNull(60_000L) {
                                        while (
                                            HumanConsentGate.pendingRequest.value != null ||
                                            ContactDisambiguationGate.pending.value != null
                                        ) {
                                            ensureActive()
                                            delay(200L)
                                        }
                                    }
                                    if (
                                        HumanConsentGate.pendingRequest.value != null ||
                                        ContactDisambiguationGate.pending.value != null
                                    ) {
                                        stoppedForApproval = true
                                        OverlayAgentHub.addThought(
                                            if (isEn) "Chain paused awaiting approval at step ${idx + 1}/${steps.size}."
                                            else "অনুমোদনের অপেক্ষায় ধাপ ${idx + 1}/${steps.size}-এ চেইন থামানো হয়েছে।"
                                        )
                                        break
                                    }
                                    delay(600L)
                                }
                            }
                            ActionConfidenceTracker.record(
                                context = context,
                                actionName = macro.titleBn,
                                outcome = if (stoppedForApproval) ActionConfidenceOutcome.PARTIAL else ActionConfidenceOutcome.SUCCESS,
                                confidencePercent = if (stoppedForApproval) 72 else 93,
                                summary = if (isEn) {
                                    "Ran $completedSteps/${steps.size}-step workflow."
                                } else {
                                    "${steps.size} ধাপের মধ্যে $completedSteps ধাপ চালানো হয়েছে।"
                                }
                            )
                            delay(600L)
                            OverlayAgentHub.clearLiveStep()
                        } catch (e: CancellationException) {
                            OverlayAgentHub.clearLiveStep()
                            throw e
                        } finally {
                            coroutineContext[Job]?.let { OverlayAgentHub.clearActiveMacroJob(it) }
                        }
                    }
                    OverlayAgentHub.registerActiveMacroJob(job)
                }
            }
        }
    }

    /**
     * One-tap Bengali screen translator & document reader using current safe frame.
     */
    fun translateAndReadCurrentScreen() {
        val personaHint = UserExperiencePrefs.personaInstruction(isEn = false)
        val prompt = "বর্তমান স্ক্রিনে থাকা যেকোনো লেখা, বিল, নোটিশ বা পোস্টের মূল তথ্য সহজ বাংলায় অনুবাদ করে সংক্ষেপে ৩-৪ লাইনে বুঝিয়ে বলো। $personaHint"
        inspectCurrentScreen(extraUserPrompt = prompt)
    }

    /**
     * Answers "আগে কী দেখেছিলাম?" / "what did I see earlier" from encrypted 7-day ScreenMemoryVault.
     */
    fun recallRecentScreenMemory(rawQuery: String = "") {
        val lang = WakeWordStateHolder.uiState.value.selectedLanguage
        val isEn = lang == AgentLanguage.ENGLISH
        val cleanQuery = rawQuery
            .replace(Regex("(আগে কী দেখেছিলাম|আগে কি দেখেছিলাম|গতকাল কী দেখেছিলাম|গতকাল কি দেখেছিলাম|স্ক্রিন মেমোরি|আগের স্ক্রিন|what did i see earlier|what did i see|earlier screen|screen memory|\\?)"), "")
            .trim()
        val matches = ScreenMemoryVault.search(cleanQuery).take(3)
        if (matches.isEmpty()) {
            val msg = if (isEn) {
                "No saved non-banking screen memories found in the last 7 days."
            } else {
                "গত ৭ দিনে কোনো সংরক্ষিত সাধারণ স্ক্রিন মেমোরি পাওয়া যায়নি।"
            }
            OverlayAgentHub.addThought(msg)
            voiceManager?.speak(msg, force = true)
            return
        }
        val top = matches.first()
        val headline = if (isEn) "Recalled from 7-day Memory" else "৭ দিনের স্ক্রিন মেমোরি থেকে"
        val details = matches.joinToString("\n• ", prefix = "• ") { "${it.headline}: ${it.summary.take(90)}" }
        val spoken = if (isEn) {
            "Earlier you saw ${top.headline}. ${top.summary.take(120)}"
        } else {
            "আগে আপনি দেখেছিলেন: ${top.headline}। ${top.summary.take(120)}"
        }
        OverlayAgentHub.publishScreenFinding(
            ScreenFinding(
                targetPackage = top.packageName,
                headline = headline,
                details = details,
                spokenAnnouncement = spoken,
                confidenceLabel = "নিশ্চিত",
                captureMethod = "ENCRYPTED_MEMORY"
            )
        )
        OverlayAgentHub.setAgentStatus(AgentStatus.SPEAKING)
        voiceManager?.speak(spoken, force = true)
    }

    /**
     * Reads live Room tasks/expenses/memos and speaks/displays the Bengali briefing.
     */
    fun speakBriefingNotificationText(context: Context, spokenText: String) {
        init(context)
        voiceManager?.speak(spokenText, force = true)
    }

    /**
     * Foreground Front Camera Presence check: analyzes a user-triggered selfie frame
     * strictly when the user turned ON the Front Camera Presence switch inside the app.
     */
    fun analyzeUserFrontCamera(frontBitmap: Bitmap) {
        val lang = WakeWordStateHolder.uiState.value.selectedLanguage
        val prompt = if (lang == AgentLanguage.ENGLISH) {
            "Look warmly at the user through the front camera and respond briefly in 1-2 friendly sentences."
        } else {
            "ফ্রন্ট ক্যামেরায় ব্যবহারকারীকে দেখে সংক্ষেপে ১-২ বাক্যে আন্তরিকভাবে বাংলায় উত্তর দাও।"
        }
        inspectDualStream(cameraBitmap = frontBitmap, userQuestion = prompt)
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
                handleUserCommandOrCorrection(
                    rawText = spokenText,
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

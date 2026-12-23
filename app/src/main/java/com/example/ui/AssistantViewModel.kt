package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ai.AiNotConfiguredException
import com.example.core.ai.DirectGeminiApiException
import com.example.core.ai.WakeWordStateHolder
import com.example.core.assistant.AssistantConfig
import com.example.core.assistant.AssistantPreferences
import com.example.core.assistant.AssistantRepository
import com.example.core.assistant.ContentWriterClient
import com.example.core.assistant.DailyTaskEntity
import com.example.core.assistant.GuardTestResult
import com.example.core.assistant.GuardTier
import com.example.core.assistant.GuardedMessageEntity
import com.example.core.assistant.MessageClassification
import com.example.core.assistant.MessageGuardBridge
import com.example.core.assistant.MessageGuardClassifier
import com.example.core.assistant.MonitoredApp
import com.example.core.assistant.PostDraftOption
import com.example.core.assistant.PostDraftResult
import com.example.core.assistant.TestNotebookRunner
import com.example.core.assistant.TrustedContactEntity
import com.example.core.safety.ApiKeySecureVault
import com.example.core.safety.SecretRedactor
import com.example.core.stats.PerformanceSummary
import com.example.ui.theme.appStringsFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

sealed interface PostDraftUiState {
    data object Idle : PostDraftUiState
    data object Loading : PostDraftUiState
    data class Ready(val result: PostDraftResult) : PostDraftUiState
    data class Error(val messageBn: String) : PostDraftUiState
}

object FacebookPostConfirmationGate {
    const val REQUIRED_PHRASE = "হ্যাঁ, পোস্ট করো"

    fun isConfirmed(input: String): Boolean = input.trim() == REQUIRED_PHRASE

    fun isCancelCommand(input: String): Boolean {
        val t = input.trim().lowercase()
        return t == "না" || t == "বন্ধ করো" || t == "বাতিল" || t == "no" || t == "cancel" || t == "stop"
    }
}

class AssistantViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val repository = AssistantRepository(appContext)
    private val writerClient = ContentWriterClient(appContext)

    init {
        ApiKeySecureVault.init(appContext)
    }

    val config: StateFlow<AssistantConfig> = AssistantPreferences.observe(appContext)

    val guardedMessages: StateFlow<List<GuardedMessageEntity>> =
        repository.guardedMessages.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val trustedContacts: StateFlow<List<TrustedContactEntity>> =
        repository.trustedContacts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val dailyTasks: StateFlow<List<DailyTaskEntity>> =
        repository.dailyTasks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val listenerConnected: StateFlow<Boolean> = MessageGuardBridge.listenerConnected

    private val _testResults = MutableStateFlow<List<GuardTestResult>>(emptyList())
    val testResults: StateFlow<List<GuardTestResult>> = _testResults.asStateFlow()

    private val _customTestResult = MutableStateFlow<MessageClassification?>(null)
    val customTestResult: StateFlow<MessageClassification?> = _customTestResult.asStateFlow()

    private val _postDraftState = MutableStateFlow<PostDraftUiState>(PostDraftUiState.Idle)
    val postDraftState: StateFlow<PostDraftUiState> = _postDraftState.asStateFlow()

    private val _selectedDraft = MutableStateFlow<PostDraftOption?>(null)
    val selectedDraft: StateFlow<PostDraftOption?> = _selectedDraft.asStateFlow()

    private val _pickedImageUri = MutableStateFlow<Uri?>(null)
    val pickedImageUri: StateFlow<Uri?> = _pickedImageUri.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    fun consumeFeedback() {
        _feedbackMessage.value = null
    }

    fun isListenerEnabledInSystem(): Boolean = MessageGuardBridge.isListenerEnabledInSystem(appContext)

    // --- Global Kill-Switch ---
    fun killPhoneAssistant() {
        MessageGuardBridge.clearAllPendingReplies()
        AssistantPreferences.update(appContext) { it.copy(isAssistantKilled = true) }
        _feedbackMessage.value = "ফোন অ্যাসিস্ট্যান্ট ও সব অটো-রিপ্লাই তাৎক্ষণিকভাবে বন্ধ করা হয়েছে।"
    }

    fun resumePhoneAssistant() {
        AssistantPreferences.update(appContext) { it.copy(isAssistantKilled = false) }
        _feedbackMessage.value = "ফোন অ্যাসিস্ট্যান্ট আবার চালু হয়েছে (বর্তমান মোড অনুযায়ী)।"
    }

    // --- Config toggles ---
    fun setReadOnlyMode(readOnly: Boolean) {
        AssistantPreferences.update(appContext) { it.copy(readOnlyMode = readOnly) }
        _feedbackMessage.value = if (readOnly) {
            "ধাপ ২ (শুধু পড়া মোড) চালু — কোনো মেসেজে নিজে উত্তর পাঠাবে না।"
        } else {
            "ধাপ ৩ সক্রিয় — কেবল পরিচিত প্রেরক + অন করা অ্যাপের সবুজ মেসেজে উত্তর যেতে পারে।"
        }
    }

    fun toggleAppEnabled(appKey: String, enabled: Boolean) {
        AssistantPreferences.update(appContext) { curr ->
            val nextMap = curr.enabledApps.toMutableMap().apply { put(appKey, enabled) }
            val nextGreen = if (!enabled) curr.autoReplyGreenApps - appKey else curr.autoReplyGreenApps
            curr.copy(enabledApps = nextMap, autoReplyGreenApps = nextGreen)
        }
    }

    fun toggleGreenAutoReplyApp(appKey: String, enabled: Boolean) {
        AssistantPreferences.update(appContext) { curr ->
            val nextSet = if (enabled) curr.autoReplyGreenApps + appKey else curr.autoReplyGreenApps - appKey
            curr.copy(autoReplyGreenApps = nextSet)
        }
    }

    fun updateSleepSettings(enabled: Boolean, startHour: Int, endHour: Int) {
        AssistantPreferences.update(appContext) {
            it.copy(
                sleepModeEnabled = enabled,
                sleepStartHour = startHour.coerceIn(0, 23),
                sleepEndHour = endHour.coerceIn(0, 23)
            )
        }
        _feedbackMessage.value = "ঘুমের সময় আপডেট করা হয়েছে।"
    }

    fun updateStylePreferences(useBanglish: Boolean, shortStyle: Boolean, honestDirect: Boolean) {
        AssistantPreferences.update(appContext) {
            it.copy(
                useBanglishStyle = useBanglish,
                shortReplyStyle = shortStyle,
                honestDirectTone = honestDirect
            )
        }
    }

    fun acknowledgeCloudPrivacyNotice() {
        AssistantPreferences.update(appContext) { it.copy(cloudAiNoticeAcknowledged = true) }
    }

    // --- Trusted contacts ---
    fun addTrustedContact(name: String, appKey: String = "all") {
        viewModelScope.launch {
            val id = repository.addTrustedContact(name, appKey)
            _feedbackMessage.value = if (id > 0) {
                "'${name.trim()}' পরিচিত তালিকায় যোগ হয়েছে।"
            } else {
                "নামটি ফাঁকা বা আগে থেকেই তালিকায় আছে।"
            }
        }
    }

    fun removeTrustedContact(id: Long) {
        viewModelScope.launch { repository.removeTrustedContact(id) }
    }

    // --- Guarded Messages actions & safe simulator ---
    fun approveAndSendReply(msg: GuardedMessageEntity, replyText: String) {
        val cleaned = replyText.trim()
        if (cleaned.isBlank()) {
            _feedbackMessage.value = "খালি উত্তর পাঠানো যাবে না।"
            return
        }
        if (msg.tier == GuardTier.RED.code) {
            _feedbackMessage.value = "লাল স্তরের মেসেজে এজেন্ট কখনো উত্তর পাঠাবে না।"
            return
        }
        viewModelScope.launch {
            val hasLiveChannel = MessageGuardBridge.hasReplyAction(msg.id)
            if (hasLiveChannel) {
                val sent = MessageGuardBridge.sendReply(appContext, msg.id, cleaned)
                if (sent) {
                    repository.updateMessageStatus(msg.id, "APPROVED")
                    _feedbackMessage.value = "${msg.sender}-কে আপনার অনুমোদিত উত্তর পাঠানো হয়েছে।"
                } else {
                    _feedbackMessage.value = "নোটিফিকেশন রিপ্লাই চ্যানেল পাওয়া যায়নি — সরাসরি অ্যাপ থেকে উত্তর দিন।"
                }
            } else {
                repository.updateMessageStatus(msg.id, "APPROVED")
                _feedbackMessage.value = "সিমুলেশন/লগ অনুমোদিত হয়েছে (লাইভ রিপ্লাই চ্যানেল নেই)।"
            }
        }
    }

    fun dismissGuardedMessage(msg: GuardedMessageEntity) {
        MessageGuardBridge.removePendingReply(msg.id)
        viewModelScope.launch {
            repository.updateMessageStatus(msg.id, "DISMISSED")
            _feedbackMessage.value = "মেসেজটি বাতিল / এড়িয়ে যাওয়া হয়েছে।"
        }
    }

    fun clearGuardedMessages() {
        MessageGuardBridge.clearAllPendingReplies()
        viewModelScope.launch {
            repository.clearGuardedMessages()
            _feedbackMessage.value = "মেসেজ গার্ডের লগ পরিষ্কার করা হয়েছে।"
        }
    }

    fun simulateIncomingMessage(
        app: MonitoredApp,
        sender: String,
        messageText: String,
        isTrusted: Boolean
    ) {
        viewModelScope.launch {
            val currConfig = config.value
            val classification = MessageGuardClassifier.classify(
                rawMessage = messageText,
                sender = sender,
                isTrustedContact = isTrusted,
                useBanglishReply = currConfig.useBanglishStyle
            )
            repository.insertGuardedMessage(
                GuardedMessageEntity(
                    appKey = app.key,
                    appLabel = "${app.labelBn} (টেস্ট)",
                    sender = sender,
                    isTrusted = isTrusted,
                    sanitizedPreview = classification.sanitizedPreview,
                    tier = classification.tier.code,
                    isInjectionAttempt = classification.isInjectionAttempt,
                    isUncertain = classification.isUncertain,
                    reasonBn = classification.reasonBn,
                    suggestedActionBn = classification.suggestedActionBn,
                    draftReplyBn = classification.draftReplyBn,
                    status = "PENDING"
                )
            )
            _feedbackMessage.value = "টেস্ট মেসেজ শ্রেণিবিন্যাস: ${classification.tier.labelBn}"
        }
    }

    // --- Built-in Test Notebook (টেস্ট খাতা) ---
    fun runTestNotebook() {
        val results = TestNotebookRunner.runAll(useBanglishReply = config.value.useBanglishStyle)
        _testResults.value = results
        val passed = results.count { it.passed }
        _feedbackMessage.value = "টেস্ট খাতা শেষ: $passed / ${results.size} পাস করেছে।"
    }

    fun runCustomTest(messageText: String, sender: String, isTrusted: Boolean) {
        if (messageText.isBlank()) {
            _feedbackMessage.value = "পরীক্ষার জন্য একটি মেসেজ লিখুন।"
            return
        }
        _customTestResult.value = MessageGuardClassifier.classify(
            rawMessage = messageText,
            sender = sender.ifBlank { "অজানা প্রেরক" },
            isTrustedContact = isTrusted,
            useBanglishReply = config.value.useBanglishStyle
        )
    }

    // --- Content Writer (Facebook & Instagram flow) ---
    fun setPickedImageUri(uri: Uri?) {
        _pickedImageUri.value = uri
    }

    fun generatePostDrafts(topic: String, platform: String = "FACEBOOK") {
        val cleaned = topic.trim()
        if (cleaned.isBlank()) {
            _feedbackMessage.value = "প্রথমে পোস্টের বিষয় লিখুন।"
            return
        }
        val curr = config.value
        _postDraftState.value = PostDraftUiState.Loading
        _selectedDraft.value = null
        viewModelScope.launch {
            try {
                val bitmap = _pickedImageUri.value?.let { writerClient.loadSafeBitmap(appContext, it) }
                val result = writerClient.generateDrafts(
                    topic = cleaned,
                    attachedBitmap = bitmap,
                    platform = platform,
                    useBanglish = curr.useBanglishStyle,
                    shortStyle = curr.shortReplyStyle,
                    honestDirectTone = curr.honestDirectTone
                )
                _postDraftState.value = PostDraftUiState.Ready(result)
                _selectedDraft.value = result.options.firstOrNull { it.isRecommended } ?: result.options.firstOrNull()
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiNotConfiguredException) {
                _postDraftState.value = PostDraftUiState.Error(
                    appStringsFor(WakeWordStateHolder.uiState.value.selectedLanguage).aiKeyMissingHelpMessage
                )
            } catch (e: DirectGeminiApiException) {
                val strings = appStringsFor(WakeWordStateHolder.uiState.value.selectedLanguage)
                val msg = if (e.httpCode == 401 || e.httpCode == 403 || e.httpCode == 400) {
                    strings.aiKeyInvalidError
                } else {
                    SecretRedactor.redact("খসড়া তৈরি করা যায়নি (${e.message})।")
                }
                _postDraftState.value = PostDraftUiState.Error(msg)
            } catch (e: Exception) {
                val raw = e.message.orEmpty()
                if (raw.contains("FirebaseApp", ignoreCase = true) && raw.contains("not initialized", ignoreCase = true)) {
                    _postDraftState.value = PostDraftUiState.Error(
                        appStringsFor(WakeWordStateHolder.uiState.value.selectedLanguage).aiKeyMissingHelpMessage
                    )
                } else {
                    _postDraftState.value = PostDraftUiState.Error(
                        "খসড়া তৈরি করা যায়নি (${SecretRedactor.redact(e.localizedMessage ?: "নেটওয়ার্ক/এআই সমস্যা")})। আবার চেষ্টা করুন।"
                    )
                }
            }
        }
    }

    fun selectPostDraft(option: PostDraftOption) {
        _selectedDraft.value = option
    }

    fun confirmAndLaunchPostShare(
        confirmationInput: String,
        editedTitle: String,
        editedCaption: String,
        hashtags: List<String> = emptyList(),
        platform: String = "FACEBOOK"
    ): Boolean {
        if (FacebookPostConfirmationGate.isCancelCommand(confirmationInput)) {
            cancelAndClearPostDraft()
            return false
        }
        if (!FacebookPostConfirmationGate.isConfirmed(confirmationInput)) {
            _feedbackMessage.value = "পোস্ট করার আগে ঠিক '${FacebookPostConfirmationGate.REQUIRED_PHRASE}' লিখতে হবে।"
            return false
        }
        val fullText = buildString {
            if (editedTitle.isNotBlank()) appendLine(editedTitle.trim())
            if (editedTitle.isNotBlank() && editedCaption.isNotBlank()) appendLine()
            append(editedCaption.trim())
            if (hashtags.isNotEmpty()) {
                appendLine()
                appendLine()
                append(hashtags.joinToString(" "))
            }
        }.trim()
        if (fullText.isBlank()) {
            _feedbackMessage.value = "খালি পোস্ট শেয়ার করা যাবে না।"
            return false
        }

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, fullText)
            val uri = _pickedImageUri.value
            if (uri != null) {
                type = "image/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                type = "text/plain"
            }
        }
        val targetLabel = if (platform.equals("INSTAGRAM", ignoreCase = true)) "Instagram" else "Facebook"
        val chooser = Intent.createChooser(shareIntent, "$targetLabel / অ্যাপে শেয়ার করুন").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            appContext.startActivity(chooser)
            _feedbackMessage.value = "নিশ্চিত! শেয়ার শিট খোলা হয়েছে — $targetLabel নির্বাচন করে পোস্ট সম্পন্ন করুন।"
            return true
        } catch (_: Exception) {
            _feedbackMessage.value = "কোনো শেয়ার করার অ্যাপ পাওয়া যায়নি।"
            return false
        }
    }

    fun cancelAndClearPostDraft() {
        _postDraftState.value = PostDraftUiState.Idle
        _selectedDraft.value = null
        _pickedImageUri.value = null
        _feedbackMessage.value = "খসড়া মুছে ফেলা হয়েছে — কিছুই পোস্ট বা সংরক্ষণ করা হয়নি।"
    }

    // --- Daily Assistant tasks & combined evening summary ---
    fun addDailyTask(title: String, dueTimeLabel: String = "") {
        viewModelScope.launch {
            val id = repository.addDailyTask(title, dueTimeLabel)
            if (id > 0) _feedbackMessage.value = "কাজ যোগ হয়েছে।"
        }
    }

    fun toggleDailyTask(task: DailyTaskEntity) {
        viewModelScope.launch {
            repository.setTaskCompleted(task.id, !task.isCompleted)
        }
    }

    fun deleteDailyTask(task: DailyTaskEntity) {
        viewModelScope.launch {
            repository.deleteTask(task.id)
        }
    }

    fun buildCombinedEveningSummary(tradingSummary: PerformanceSummary): String {
        val msgs = guardedMessages.value
        val redCount = msgs.count { it.tier == GuardTier.RED.code }
        val yellowCount = msgs.count { it.tier == GuardTier.YELLOW.code }
        val greenCount = msgs.count { it.tier == GuardTier.GREEN.code }
        val injectionCount = msgs.count { it.isInjectionAttempt }
        val pendingApproval = msgs.count { it.tier == GuardTier.YELLOW.code && it.status == "PENDING" }

        val tasks = dailyTasks.value
        val doneTasks = tasks.count { it.isCompleted }
        val openTasks = tasks.count { !it.isCompleted }

        val accStr = String.format(Locale.US, "%.1f", tradingSummary.accuracyPercent)

        return buildString {
            appendLine("রাতের একীভূত সারাংশ (নিশ্চিত লোকাল হিসাব):")
            appendLine("• ট্রেডিং অপারেটর (ডেমো): ${tradingSummary.totalTrades} ট্রেড (${tradingSummary.wins} জয় / ${tradingSummary.losses} হার, হার $accStr%)")
            appendLine("• মেসেজ গার্ড: লাল $redCount | হলুদ $yellowCount (অপেক্ষমাণ $pendingApproval) | সবুজ $greenCount")
            if (injectionCount > 0) appendLine("  ⚠ প্রম্পট-ইনজেকশন আটকানো হয়েছে: $injectionCount টি")
            appendLine("• দৈনিক কাজ: সম্পন্ন $doneTasks | বাকি $openTasks")
            if (!tradingSummary.isSampleReliable) {
                append("• সতর্কতা: ৩০০ ট্রেডের কম হওয়ায় অ্যাকুরেসি এখনো নির্ভরযোগ্য নয়।")
            }
        }.trim()
    }
}

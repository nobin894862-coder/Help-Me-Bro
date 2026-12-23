package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ai.AgentLanguage
import com.example.core.ai.AiNotConfiguredException
import com.example.core.ai.DirectGeminiApiException
import com.example.core.ai.GeminiOperatorClient
import com.example.core.safety.SecretRedactor
import com.example.core.voice.AndroidVoiceManager
import com.example.core.voice.VoiceUiState
import com.example.data.local.CallScreeningEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.HelpMeBroDatabase
import com.example.data.local.NumberIntelEntity
import com.example.data.local.SocialCommentEntity
import com.example.data.local.VoiceMemoEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface VoiceMemoAiState {
    data object Idle : VoiceMemoAiState
    data object Summarizing : VoiceMemoAiState
    data class Error(val messageBn: String, val messageEn: String) : VoiceMemoAiState
    data class Saved(val title: String) : VoiceMemoAiState
}

class ToolsViewModel(application: Application) : AndroidViewModel(application) {

    private val db = HelpMeBroDatabase.getInstance(application)
    private val toolsDao = db.toolsDao()
    private val aiClient = GeminiOperatorClient(application)
    private val voiceManager = AndroidVoiceManager(application)

    val callRecords: StateFlow<List<CallScreeningEntity>> = toolsDao.observeCallRecords()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val expenses: StateFlow<List<ExpenseEntity>> = toolsDao.observeExpenses()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val voiceMemos: StateFlow<List<VoiceMemoEntity>> = toolsDao.observeVoiceMemos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val socialComments: StateFlow<List<SocialCommentEntity>> = toolsDao.observeSocialComments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val numberIntelHistory: StateFlow<List<NumberIntelEntity>> = toolsDao.observeNumberIntel()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val memoVoiceUiState: StateFlow<VoiceUiState> = voiceManager.uiState

    private val _draftTranscript = MutableStateFlow("")
    val draftTranscript: StateFlow<String> = _draftTranscript.asStateFlow()

    private val _memoAiState = MutableStateFlow<VoiceMemoAiState>(VoiceMemoAiState.Idle)
    val memoAiState: StateFlow<VoiceMemoAiState> = _memoAiState.asStateFlow()

    init {
        viewModelScope.launch {
            voiceManager.observeTranscripts().collect { text ->
                val cleaned = SecretRedactor.redact(text.trim())
                if (cleaned.isNotBlank()) {
                    _draftTranscript.value = if (_draftTranscript.value.isBlank()) {
                        cleaned
                    } else {
                        "${_draftTranscript.value} $cleaned"
                    }
                }
            }
        }
    }

    // --- Call Screening CRUD (Play-Policy compliant: no READ_CALL_LOG) ---
    fun addCallRecord(
        callerName: String,
        callerNumber: String,
        transcript: String,
        intentLevel: String,
        summary: String
    ) {
        val safeTranscript = SecretRedactor.redact(transcript.trim())
        val safeSummary = SecretRedactor.redact(summary.trim())
        val autoLevel = if (intentLevel.isNotBlank()) intentLevel else classifyRiskKeyword(safeTranscript)
        viewModelScope.launch {
            toolsDao.insertCallRecord(
                CallScreeningEntity(
                    callerName = SecretRedactor.redact(callerName.trim()).ifBlank { "Unknown Caller" },
                    callerNumber = SecretRedactor.redact(callerNumber.trim()),
                    transcript = safeTranscript,
                    intentLevel = autoLevel,
                    summary = safeSummary.ifBlank {
                        if (autoLevel == "RED") "OTP/PIN request pattern detected — do not share credentials."
                        else "Saved call note for review."
                    }
                )
            )
        }
    }

    fun resolveCallRecord(id: Long) {
        viewModelScope.launch { toolsDao.resolveCallRecord(id) }
    }

    fun deleteCallRecord(id: Long) {
        viewModelScope.launch { toolsDao.deleteCallRecord(id) }
    }

    // --- Expenses CRUD (Play-Policy compliant: no READ_SMS) ---
    fun addExpense(title: String, amount: Double, category: String, note: String = "") {
        if (title.isBlank() || amount <= 0.0) return
        viewModelScope.launch {
            toolsDao.insertExpense(
                ExpenseEntity(
                    title = SecretRedactor.redact(title.trim()),
                    amount = amount,
                    category = category.ifBlank { "অন্যান্য" },
                    note = SecretRedactor.redact(note.trim())
                )
            )
        }
    }

    fun deleteExpense(id: Long) {
        viewModelScope.launch { toolsDao.deleteExpense(id) }
    }

    // --- Voice Memo Speech-to-Text + Real Gemini Summarization ---
    fun updateDraftTranscript(text: String) {
        _draftTranscript.value = text
        if (_memoAiState.value is VoiceMemoAiState.Error || _memoAiState.value is VoiceMemoAiState.Saved) {
            _memoAiState.value = VoiceMemoAiState.Idle
        }
    }

    fun startVoiceMemoRecording(language: AgentLanguage) {
        val tag = if (language == AgentLanguage.ENGLISH) "en-US" else "bn-BD"
        voiceManager.setLanguageTag(tag)
        voiceManager.setSpeakRepliesEnabled(false)
        _memoAiState.value = VoiceMemoAiState.Idle
        voiceManager.startListening()
    }

    fun stopVoiceMemoRecording() {
        voiceManager.stopListening()
    }

    fun summarizeAndSaveVoiceMemo(language: AgentLanguage) {
        val transcript = SecretRedactor.redact(_draftTranscript.value.trim())
        if (transcript.isBlank()) {
            _memoAiState.value = VoiceMemoAiState.Error(
                messageBn = "আগে কথা রেকর্ড করুন অথবা নোটের লেখা দিন।",
                messageEn = "Please record speech or type a note first."
            )
            return
        }

        val isEn = language == AgentLanguage.ENGLISH
        viewModelScope.launch {
            _memoAiState.value = VoiceMemoAiState.Summarizing
            try {
                val aiRes = aiClient.summarizeVoiceMemo(transcript, language)
                toolsDao.insertVoiceMemo(
                    VoiceMemoEntity(
                        title = aiRes.title,
                        transcript = transcript,
                        aiSummary = aiRes.summary,
                        actionItems = aiRes.actionItems,
                        isAiGenerated = true
                    )
                )
                _draftTranscript.value = ""
                _memoAiState.value = VoiceMemoAiState.Saved(aiRes.title)
            } catch (_: AiNotConfiguredException) {
                toolsDao.insertVoiceMemo(
                    VoiceMemoEntity(
                        title = transcript.take(36).ifBlank { if (isEn) "Voice Note" else "ভয়েস নোট" },
                        transcript = transcript,
                        aiSummary = if (isEn) {
                            "Saved locally. Configure Gemini API Key in Settings to enable AI summaries and to-do extraction."
                        } else {
                            "নোটটি লোকাল ডেটাবেজে সেভ হয়েছে। AI সামারি ও টু-ডু বানাতে সেটিংসে Gemini API Key যোগ করুন।"
                        },
                        actionItems = "",
                        isAiGenerated = false
                    )
                )
                _draftTranscript.value = ""
                _memoAiState.value = VoiceMemoAiState.Error(
                    messageBn = "নোট সংরক্ষিত হয়েছে, তবে AI সারাংশের জন্য সেটিংস থেকে Gemini API Key যোগ করুন।",
                    messageEn = "Note saved locally, but add a Gemini API Key in Settings for AI summarization."
                )
            } catch (e: DirectGeminiApiException) {
                _memoAiState.value = VoiceMemoAiState.Error(
                    messageBn = "AI সারাংশ ব্যর্থ (HTTP ${e.httpCode}): সেটিংসে API Key যাচাই করুন।",
                    messageEn = "AI summary failed (HTTP ${e.httpCode}): please verify your API key in Settings."
                )
            } catch (e: Exception) {
                val safeMsg = SecretRedactor.redact(e.localizedMessage ?: "Network/AI error")
                _memoAiState.value = VoiceMemoAiState.Error(
                    messageBn = "AI সারাংশ তৈরি করা যায়নি: $safeMsg",
                    messageEn = "Failed generating AI summary: $safeMsg"
                )
            }
        }
    }

    fun deleteVoiceMemo(id: Long) {
        viewModelScope.launch { toolsDao.deleteVoiceMemo(id) }
    }

    // --- Social Engagement CRUD ---
    fun addSocialCommentDraft(
        platform: String,
        commenterName: String,
        commentText: String,
        primaryReply: String,
        secondaryReply: String = ""
    ) {
        if (commentText.isBlank()) return
        val safeReply = SecretRedactor.redact(primaryReply.trim()).ifBlank {
            "Thank you for your comment! We will review and respond shortly."
        }
        viewModelScope.launch {
            toolsDao.insertSocialComment(
                SocialCommentEntity(
                    platform = platform,
                    commenterName = SecretRedactor.redact(commenterName.trim()).ifBlank { "Follower" },
                    commentText = SecretRedactor.redact(commentText.trim()),
                    draftedReplyPrimary = safeReply,
                    draftedReplySecondary = SecretRedactor.redact(secondaryReply.trim())
                )
            )
        }
    }

    fun approveSocialComment(id: Long) {
        viewModelScope.launch { toolsDao.approveSocialComment(id) }
    }

    fun deleteSocialComment(id: Long) {
        viewModelScope.launch { toolsDao.deleteSocialComment(id) }
    }

    // --- Number Intelligence (Prefix-based local lookup, honest about offline limits) ---
    fun lookupAndSaveNumber(rawNumber: String, onSaved: (NumberIntelEntity) -> Unit = {}) {
        val clean = SecretRedactor.redact(rawNumber.trim())
        if (clean.isBlank()) return
        val digits = clean.filter { it.isDigit() }
        val normalized = when {
            digits.startsWith("880") -> "+$digits"
            digits.startsWith("01") -> "+88$digits"
            else -> clean
        }

        val operator = when {
            normalized.startsWith("+88017") || normalized.startsWith("+88013") -> "Grameenphone"
            normalized.startsWith("+88018") -> "Robi"
            normalized.startsWith("+88016") -> "Airtel"
            normalized.startsWith("+88019") || normalized.startsWith("+88014") -> "Banglalink"
            normalized.startsWith("+88015") -> "Teletalk"
            normalized.startsWith("+88096") || normalized.startsWith("+8802") -> "Bangladesh Landline / IP"
            else -> "International / Unknown Prefix"
        }

        val isValidBdMobile = normalized.matches(Regex("^\\+8801[3-9]\\d{8}$"))
        val region = when {
            normalized.startsWith("+8802") -> "Dhaka Metro"
            isValidBdMobile -> "Bangladesh (Mobile Prefix)"
            else -> "Unverified / International"
        }
        val riskLevel = when {
            isValidBdMobile -> "SAFE"
            digits.length < 7 -> "SUSPICIOUS"
            else -> "SUSPICIOUS"
        }
        val summary = when {
            isValidBdMobile -> "বৈধ বাংলাদেশি মোবাইল ফরম্যাট ($operator)। এটি লোকাল প্রিফিক্স বিশ্লেষণ — অজানা কলে কখনো PIN/OTP দেবেন না।"
            else -> "অপরিচিত বা অসম্পূর্ণ ফরম্যাট। যাচাই ছাড়া কল ব্যাক বা তথ্য শেয়ার করবেন না।"
        }

        val record = NumberIntelEntity(
            phoneNumber = normalized,
            operatorName = operator,
            region = region,
            riskLevel = riskLevel,
            summary = summary
        )
        viewModelScope.launch {
            val id = toolsDao.insertNumberIntel(record)
            onSaved(record.copy(id = id))
        }
    }

    fun deleteNumberIntel(id: Long) {
        viewModelScope.launch { toolsDao.deleteNumberIntel(id) }
    }

    private fun classifyRiskKeyword(text: String): String {
        val lower = text.lowercase()
        val scamSignals = listOf("otp", "pin", "পিন", "ওটিপি", "ক্যাশব্যাক", "cashback", "password", "পাসওয়ার্ড", "বিকাশ এজেন্ট", "লটারি")
        return if (scamSignals.any { it in lower }) "RED" else "GREEN"
    }

    override fun onCleared() {
        voiceManager.release()
        super.onCleared()
    }
}

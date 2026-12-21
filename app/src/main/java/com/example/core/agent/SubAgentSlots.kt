package com.example.core.agent

/**
 * Placeholder future Voice/Mic input contract for Phase 3+ without rewriting the app architecture.
 */
class FutureVoiceInputStub : VoiceInputProvider {
    override val isAvailableInCurrentVersion: Boolean = false
    override val statusDescriptionBn: String =
        "ভয়েস / মাইক্রোফোন হুক প্রস্তুত (পরবর্তী ধাপে চালু হবে)"

    override fun observeTranscripts() = kotlinx.coroutines.flow.emptyFlow<String>()
}

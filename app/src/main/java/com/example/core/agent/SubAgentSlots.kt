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

/**
 * Unified Phone Assistant sub-agents registered beneath the Main Orchestrator.
 */
val phoneAssistantSubAgents: List<SubAgentInfo> = listOf(
    SubAgentInfo(
        id = "message_guard",
        nameBn = "মেসেজ গার্ড (Message Guard)",
        descriptionBn = "৭টি অ্যাপের নোটিফিকেশন লোকালি যাচাই করে — সবুজ/হলুদ/লাল ও প্রম্পট-ইনজেকশন রক্ষা।",
        status = ModuleStatus.ACTIVE,
        isPrimaryPhase1 = false
    ),
    SubAgentInfo(
        id = "content_writer",
        nameBn = "কনটেন্ট রাইটার (Content Writer)",
        descriptionBn = "ছবি দেখে ৩টি সৎ ফেসবুক পোস্ট খসড়া বানায়; 'হ্যাঁ, পোস্ট করো' ছাড়া কিছু পোস্ট করে না।",
        status = ModuleStatus.ACTIVE,
        isPrimaryPhase1 = false
    ),
    SubAgentInfo(
        id = "daily_assistant",
        nameBn = "ডেইলি অ্যাসিস্ট্যান্ট (Daily Assistant)",
        descriptionBn = "কাজ/রিমাইন্ডার সংরক্ষণ, রাতের একীভূত সারাংশ এবং যোগাযোগের ভাষা/ভঙ্গি নিয়ন্ত্রণ।",
        status = ModuleStatus.ACTIVE,
        isPrimaryPhase1 = false
    )
)

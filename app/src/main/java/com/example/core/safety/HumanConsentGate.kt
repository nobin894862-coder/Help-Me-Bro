package com.example.core.safety

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class BlockedAutomatedAction(val labelBn: String, val labelEn: String) {
    AUTOMATED_POSTING("স্বয়ংক্রিয় পোস্ট করা ব্লক", "Automated Posting Blocked"),
    AUTOMATED_MESSAGING("স্বয়ংক্রিয় মেসেজ পাঠানো ব্লক", "Automated Messaging Blocked"),
    FINANCIAL_TRANSACTION("যেকোনো আর্থিক লেনদেন ব্লক", "Financial Transactions Blocked")
}

/**
 * Hard Zero-Trust execution guard: prevents any unattended off-device posting,
 * messaging, or financial transaction regardless of prompt or sub-agent trigger.
 */
object ZeroTrustActionPolicy {

    fun isAutomatedActionBlocked(category: BlockedAutomatedAction): Boolean = true

    fun blockedReason(category: BlockedAutomatedAction, isEn: Boolean): String {
        return if (isEn) {
            "Zero-Trust Policy: ${category.labelEn}. Explicit human confirmation is mandatory."
        } else {
            "জিরো-ট্রাস্ট সুরক্ষা: ${category.labelBn}। আপনার স্পষ্ট অনুমতি ছাড়া কোনো কাজ করা যাবে না।"
        }
    }
}

data class HumanConsentRequest(
    val actionId: String,
    val titleBn: String,
    val titleEn: String,
    val messageBn: String,
    val messageEn: String,
    val isDestructive: Boolean = false,
    val requirePinOrBiometricIfEnabled: Boolean = true,
    val onApproved: () -> Unit,
    val onDenied: () -> Unit = {}
)

/**
 * Adaptive Human-in-the-Loop consent gate:
 * When Master PIN or Biometric Lock is enabled, requires biometric/PIN authorization
 * before sensitive or destructive actions execute; otherwise displays a clear explicit
 * confirmation prompt.
 */
object HumanConsentGate {

    private val _pendingRequest = MutableStateFlow<HumanConsentRequest?>(null)
    val pendingRequest: StateFlow<HumanConsentRequest?> = _pendingRequest.asStateFlow()

    fun requestConsent(
        actionId: String,
        titleBn: String,
        titleEn: String,
        messageBn: String,
        messageEn: String,
        isDestructive: Boolean = false,
        requirePinOrBiometricIfEnabled: Boolean = true,
        onDenied: () -> Unit = {},
        onApproved: () -> Unit
    ) {
        _pendingRequest.value = HumanConsentRequest(
            actionId = actionId,
            titleBn = SecretRedactor.redact(titleBn),
            titleEn = SecretRedactor.redact(titleEn),
            messageBn = SecretRedactor.redact(messageBn),
            messageEn = SecretRedactor.redact(messageEn),
            isDestructive = isDestructive,
            requirePinOrBiometricIfEnabled = requirePinOrBiometricIfEnabled,
            onApproved = onApproved,
            onDenied = onDenied
        )
    }

    fun approvePending() {
        val current = _pendingRequest.value ?: return
        _pendingRequest.value = null
        current.onApproved()
    }

    fun denyPending() {
        val current = _pendingRequest.value ?: return
        _pendingRequest.value = null
        current.onDenied()
    }
}

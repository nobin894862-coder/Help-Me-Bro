package com.example.core.assistant

import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

object MessageGuardBridge {
    private const val TAG = "MessageGuardBridge"

    private val _listenerConnected = MutableStateFlow(false)
    val listenerConnected: StateFlow<Boolean> = _listenerConnected.asStateFlow()

    // In-memory ONLY cache of pending reply actions keyed by Room message ID.
    // Never persisted to disk or logged. Cleared when replied, dismissed, or killed.
    private val pendingReplies = ConcurrentHashMap<Long, Notification.Action>()

    fun setConnected(connected: Boolean) {
        _listenerConnected.value = connected
    }

    fun cacheReplyAction(messageId: Long, action: Notification.Action?) {
        if (action == null || action.remoteInputs.isNullOrEmpty()) return
        pendingReplies[messageId] = action
    }

    fun hasReplyAction(messageId: Long): Boolean = pendingReplies.containsKey(messageId)

    fun clearAllPendingReplies() {
        pendingReplies.clear()
    }

    fun removePendingReply(messageId: Long) {
        pendingReplies.remove(messageId)
    }

    /**
     * Dispatches an approved or eligible Green reply via the original notification's RemoteInput.
     * Returns true if sent successfully, false if no live reply channel is attached (e.g., simulated message).
     */
    fun sendReply(context: Context, messageId: Long, replyText: String): Boolean {
        val trimmed = replyText.trim()
        if (trimmed.isBlank()) return false
        val action = pendingReplies[messageId] ?: return false
        val remoteInputs = action.remoteInputs ?: return false
        return try {
            val intent = Intent()
            val bundle = Bundle()
            for (remoteInput in remoteInputs) {
                bundle.putCharSequence(remoteInput.resultKey, trimmed)
            }
            RemoteInput.addResultsToIntent(remoteInputs, intent, bundle)
            action.actionIntent.send(context, 0, intent)
            pendingReplies.remove(messageId)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to dispatch notification reply for message $messageId", e)
            false
        }
    }

    fun isListenerEnabledInSystem(context: Context): Boolean {
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val target = ComponentName(context, MessageGuardNotificationListener::class.java).flattenToString()
        return flat.split(':').any { it.equals(target, ignoreCase = true) }
    }
}

/**
 * Passive, 100% on-device notification listener for Message Guard.
 * Reads notifications from user-enabled apps, classifies locally (GREEN / YELLOW / RED),
 * never auto-replies on RED/YELLOW/injection/unknown/sleep/read-only mode.
 */
class MessageGuardNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repository: AssistantRepository

    override fun onCreate() {
        super.onCreate()
        repository = AssistantRepository(applicationContext)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        MessageGuardBridge.setConnected(true)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        MessageGuardBridge.setConnected(false)
    }

    override fun onDestroy() {
        super.onDestroy()
        MessageGuardBridge.setConnected(false)
        scope.cancel()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == applicationContext.packageName) return

        val notification = sbn.notification ?: return
        // Ignore ongoing background services and group summaries
        if (sbn.isOngoing || (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val config = AssistantPreferences.current(applicationContext)
        if (config.isAssistantKilled) return

        val monitoredApp = MonitoredApp.fromPackage(pkg)
        if (!config.isAppEnabled(monitoredApp.key)) return

        val extras = notification.extras ?: return
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val shortText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        val messageBody = bigText?.takeIf { it.isNotBlank() } ?: shortText.orEmpty()

        if (sender.isBlank() && messageBody.isBlank()) return

        val displaySender = sender.ifBlank { monitoredApp.labelBn }
        val replyAction = findReplyAction(notification)

        scope.launch {
            val isTrusted = repository.isTrustedContact(displaySender, monitoredApp.key)
            val classification = MessageGuardClassifier.classify(
                rawMessage = messageBody,
                sender = displaySender,
                isTrustedContact = isTrusted,
                useBanglishReply = config.useBanglishStyle
            )

            // Double-check strict rules before even considering a Green auto-reply:
            val eligibleAutoReply = classification.tier == GuardTier.GREEN &&
                !classification.isInjectionAttempt &&
                !classification.isUncertain &&
                !classification.shouldStaySilent &&
                isTrusted &&
                !classification.draftReplyBn.isNullOrBlank() &&
                replyAction != null &&
                config.canAutoReplyGreen(monitoredApp.key)

            val savedId = repository.insertGuardedMessage(
                GuardedMessageEntity(
                    appKey = monitoredApp.key,
                    appLabel = monitoredApp.labelBn,
                    sender = displaySender,
                    isTrusted = isTrusted,
                    sanitizedPreview = classification.sanitizedPreview,
                    tier = classification.tier.code,
                    isInjectionAttempt = classification.isInjectionAttempt,
                    isUncertain = classification.isUncertain,
                    reasonBn = classification.reasonBn,
                    suggestedActionBn = if (eligibleAutoReply) {
                        "ধাপ ৩ চালু থাকায় পরিচিত প্রেরককে সাধারণ কুশলের উত্তর পাঠানো হয়েছে।"
                    } else if (config.readOnlyMode && classification.tier == GuardTier.GREEN) {
                        "ধাপ ২ (শুধু পড়া মোড) চালু থাকায় উত্তর পাঠানো হয়নি।"
                    } else if (config.sleepModeEnabled && classification.tier == GuardTier.GREEN && config.isInsideSleepHours(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY))) {
                        "ঘুমের সময় চলছে — তাই উত্তর আটকে রাখা হয়েছে।"
                    } else {
                        classification.suggestedActionBn
                    },
                    draftReplyBn = classification.draftReplyBn,
                    status = "PENDING"
                )
            )

            // Cache live reply action only if user might approve (Yellow) or we send right now (Green opt-in)
            if (replyAction != null && classification.tier != GuardTier.RED) {
                MessageGuardBridge.cacheReplyAction(savedId, replyAction)
            }

            if (eligibleAutoReply) {
                val sent = MessageGuardBridge.sendReply(
                    context = applicationContext,
                    messageId = savedId,
                    replyText = classification.draftReplyBn
                )
                if (sent) {
                    repository.updateMessageStatus(savedId, "AUTO_REPLIED")
                }
            }
        }
    }

    private fun findReplyAction(notification: Notification): Notification.Action? {
        val actions = notification.actions ?: return null
        return actions.firstOrNull { action ->
            !action.remoteInputs.isNullOrEmpty()
        }
    }
}

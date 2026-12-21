package com.example.core.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * After device restart, politely reminds the user in Bengali to verify Demo Mode
 * and restart Help Me Bro manually. Never silently auto-starts trading/automation.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            AgentForegroundService.sendHeartbeatNotification(
                context = context,
                title = "Help Me Bro — ফোন রিস্টার্ট হয়েছে",
                message = "নিরাপত্তার জন্য এজেন্ট বন্ধ আছে। ডেমো মোড নিশ্চিত করে অ্যাপ খুলে আবার চালু করুন।"
            )
        }
    }
}

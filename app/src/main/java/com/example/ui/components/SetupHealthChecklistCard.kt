package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.ai.AgentLanguage
import com.example.ui.theme.LocalAppStrings

data class SetupCheckItem(
    val id: String,
    val titleBn: String,
    val titleEn: String,
    val isReady: Boolean,
    val actionLabelBn: String,
    val actionLabelEn: String,
    val onAction: () -> Unit
)

@Composable
fun SetupHealthChecklistCard(
    isAccessibilityReady: Boolean,
    isNotificationListenerReady: Boolean,
    isAiReady: Boolean,
    onOpenOverlayTab: () -> Unit,
    onOpenSettingsTab: () -> Unit,
    onOpenGuardTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val isEn = strings.language == AgentLanguage.ENGLISH

    val isOverlayReady = Settings.canDrawOverlays(context)
    val isMicReady = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    val items = listOf(
        SetupCheckItem(
            id = "accessibility",
            titleBn = "অ্যাক্সেসিবিলিটি সার্ভিস (স্ক্রিন ও বাটন রিডার)",
            titleEn = "Accessibility Service (UI reader)",
            isReady = isAccessibilityReady,
            actionLabelBn = "চালু করুন",
            actionLabelEn = "Enable",
            onAction = {
                try {
                    context.startActivity(
                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {
                    onOpenOverlayTab()
                }
            }
        ),
        SetupCheckItem(
            id = "overlay",
            titleBn = "ফ্লোটিং ওভারলে অনুমতি (Command Orb)",
            titleEn = "Overlay Permission (Command Orb)",
            isReady = isOverlayReady,
            actionLabelBn = "অনুমতি দিন",
            actionLabelEn = "Grant",
            onAction = {
                try {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {
                    onOpenOverlayTab()
                }
            }
        ),
        SetupCheckItem(
            id = "notif_listener",
            titleBn = "নোটিফিকেশন লিসেনার (মেসেজ গার্ড)",
            titleEn = "Notification Listener (Message Guard)",
            isReady = isNotificationListenerReady,
            actionLabelBn = "সেটআপ",
            actionLabelEn = "Setup",
            onAction = onOpenGuardTab
        ),
        SetupCheckItem(
            id = "microphone",
            titleBn = "মাইক্রোফোন অনুমতি (ভয়েস নোট ও ওয়েক-ওয়ার্ড)",
            titleEn = "Microphone Permission (Voice & Wake)",
            isReady = isMicReady,
            actionLabelBn = "অনুমতি দিন",
            actionLabelEn = "Allow",
            onAction = onOpenOverlayTab
        ),
        SetupCheckItem(
            id = "ai_engine",
            titleBn = "AI ইঞ্জিন (Firebase / Gemini API Key)",
            titleEn = "AI Engine (Firebase / Gemini API Key)",
            isReady = isAiReady,
            actionLabelBn = "কী দিন",
            actionLabelEn = "Add Key",
            onAction = onOpenSettingsTab
        )
    )

    val readyCount = items.count { it.isReady }
    val allReady = readyCount == items.size

    SectionCard(
        title = if (isEn) "System Readiness Checklist" else "সিস্টেম সেটআপ ও হেলথ চেকলিস্ট",
        icon = Icons.Default.HealthAndSafety,
        trailing = {
            StatusPill(
                text = if (isEn) "$readyCount/${items.size} Ready" else "$readyCount/${items.size} প্রস্তুত",
                color = if (allReady) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                containerColor = if (allReady) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                leadingDot = true
            )
        },
        modifier = modifier.testTag("setup_health_checklist_card")
    ) {
        Text(
            text = if (allReady) {
                if (isEn) "All core components are ready for reliable autonomous assistance."
                else "সব গুরুত্বপূর্ণ সিস্টেম ও অনুমতি প্রস্তুত আছে — এজেন্ট নির্ভুলভাবে কাজ করতে সক্ষম।"
            } else {
                if (isEn) "Complete the highlighted items below for full real-world performance."
                else "সম্পূর্ণ ও নির্ভুল কাজের জন্য নিচের বাকি আইটেমগুলো এক ট্যাপেই চালু করে নিন।"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(4.dp))

        Column {
            items.forEachIndexed { idx, item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (item.isReady) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = if (item.isReady) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (isEn) item.titleEn else item.titleBn,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (item.isReady) FontWeight.Normal else FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (item.isReady) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = if (isEn) "ON" else "চালু",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    } else {
                        TextButton(
                            onClick = item.onAction,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("checklist_fix_${item.id}")
                        ) {
                            Text(
                                text = if (isEn) item.actionLabelEn else item.actionLabelBn,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                if (idx < items.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                }
            }
        }
    }
}

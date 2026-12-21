package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsAccessibility
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.core.ai.HelpMeBroWakeWordDetector
import com.example.data.local.AgentSettingsEntity

/**
 * 3-step polished onboarding setup guide introducing strict Demo-only safety,
 * required Android reliability permissions, and ApexPulse + wake-word configuration.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingWizardDialog(
    initialSettings: AgentSettingsEntity,
    isAccessibilityReady: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onComplete: (AgentSettingsEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var step by remember { mutableIntStateOf(0) }
    var packageName by remember { mutableStateOf(initialSettings.apexPulsePackageName) }
    var salutation by remember { mutableStateOf(initialSettings.wakeWordSalutation) }

    val pm = remember { context.getSystemService(android.content.Context.POWER_SERVICE) as PowerManager }
    val batteryReady = remember { pm.isIgnoringBatteryOptimizations(context.packageName) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header with step indicator dots
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ধাপ ${step + 1} / ৩",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(3) { i ->
                            Box(
                                modifier = Modifier
                                    .width(if (i == step) 24.dp else 8.dp)
                                    .height(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (i <= step) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline
                                    )
                            )
                        }
                    }
                }

                when (step) {
                    0 -> {
                        // Step 1: Brand Welcome & Safety Promise
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Spacer(Modifier.height(12.dp))
                            Image(
                                painter = painterResource(id = R.drawable.ic_help_me_bro_icon),
                                contentDescription = "Help Me Bro আইকন",
                                modifier = Modifier
                                    .size(92.dp)
                                    .clip(CircleShape)
                            )
                            Text(
                                text = "Help Me Bro-তে স্বাগতম",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "আপনার ২৪/৭ ডেমো-অনলি AI অপারেটর এজেন্ট",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        SafetyRuleCard("শুধু ডেমো অ্যাকাউন্ট", "রিয়েল বা লাইভ অ্যাকাউন্টে ট্রেড করার কোনো কোড বা পথ এই অ্যাপে নেই।")
                        SafetyRuleCard("কিল-সুইচ (STOP)", "এক ট্যাপেই ড্যাশবোর্ড বা নোটিফিকেশন থেকে এজেন্ট সাথে সাথে বন্ধ করা যায়।")
                        SafetyRuleCard("গোপনীয়তা রক্ষা", "পাসওয়ার্ড, API কি বা টোকেন কখনো পড়া হয় না বা লগে দেখানো হয় না।")
                        SafetyRuleCard("না বুঝলে প্রশ্ন", "স্ক্রিন অস্পষ্ট হলে অনুমান না করে থেমে আপনাকে ছোট প্রশ্ন করবে।")
                    }

                    1 -> {
                        // Step 2: Reliability Permissions
                        Text(
                            text = "২৪ ঘণ্টা সচল থাকার পারমিশন",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "এগুলো এখন চালু করতে পারেন, অথবা পরে সেটিংস ট্যাব থেকেও চালু করা যাবে।",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        WizardPermissionCard(
                            icon = Icons.Default.SettingsAccessibility,
                            title = "AccessibilityService",
                            desc = "ApexPulse ও Quotex ডেমো স্ক্রিন পড়ার জন্য।",
                            isReady = isAccessibilityReady,
                            onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                        )

                        WizardPermissionCard(
                            icon = Icons.Default.BatteryChargingFull,
                            title = "ব্যাটারি অপটিমাইজেশন বন্ধ",
                            desc = "ব্যাকগ্রাউন্ডে ২৪ ঘণ্টা বন্ধ না হয়ে চলার জন্য।",
                            isReady = batteryReady,
                            onClick = {
                                try {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                    )
                                } catch (_: Exception) {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }
                            }
                        )

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            WizardPermissionCard(
                                icon = Icons.Default.Notifications,
                                title = "নোটিফিকেশন অনুমতি",
                                desc = "ঘণ্টায় 'বেঁচে আছি' ও নিরাপত্তা অ্যালার্ট পাওয়ার জন্য।",
                                isReady = false,
                                actionLabel = "অনুমতি দিন",
                                onClick = onRequestNotificationPermission
                            )
                        }
                    }

                    else -> {
                        // Step 3: ApexPulse Package & Wake-word Salutation
                        Text(
                            text = "শেষ ধাপ: আপনার পছন্দ সেট করুন",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        OutlinedTextField(
                            value = packageName,
                            onValueChange = { packageName = it },
                            label = { Text("ApexPulse প্যাকেজ নেম") },
                            supportingText = { Text("পরে সেটিংস ট্যাবে বদলানো যাবে") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "'Help Me Bro' ডাকলে কী বলে সম্বোধন করবো?",
                            style = MaterialTheme.typography.titleSmall
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HelpMeBroWakeWordDetector.supportedSalutations.forEach { option ->
                                FilterChip(
                                    selected = salutation == option,
                                    onClick = { salutation = option },
                                    label = { Text(option) }
                                )
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "প্রিভিউ: \"$salutation, বলুন, কী আমাকে খুঁজছিলেন?\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (step > 0) {
                        OutlinedButton(
                            onClick = { step -= 1 },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Text("পেছনে")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Text("পরে করবো")
                        }
                    }

                    Button(
                        onClick = {
                            if (step < 2) {
                                step += 1
                            } else {
                                onComplete(
                                    initialSettings.copy(
                                        apexPulsePackageName = packageName.trim().ifBlank { initialSettings.apexPulsePackageName },
                                        wakeWordSalutation = salutation
                                    )
                                )
                            }
                        },
                        modifier = Modifier
                            .weight(1.3f)
                            .height(50.dp)
                            .testTag("onboarding_next_btn")
                    ) {
                        Text(if (step < 2) "পরবর্তী ধাপ" else "শুরু করুন")
                    }
                }
            }
        }
    }
}

@Composable
private fun SafetyRuleCard(title: String, desc: String) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                Icons.Default.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun WizardPermissionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    desc: String,
    isReady: Boolean,
    actionLabel: String = "চালু করুন",
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, if (isReady) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (isReady) Icons.Default.CheckCircle else icon,
                contentDescription = null,
                tint = if (isReady) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(4.dp))
            OutlinedButton(onClick = onClick, modifier = Modifier.height(48.dp)) {
                Text(if (isReady) "চালু ✓" else actionLabel)
            }
        }
    }
}

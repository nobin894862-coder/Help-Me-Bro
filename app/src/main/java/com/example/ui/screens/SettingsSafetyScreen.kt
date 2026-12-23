package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsAccessibility
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.agent.ModuleStatus
import com.example.core.agent.SubAgentInfo
import com.example.core.ai.AgentLanguage
import com.example.core.ai.HelpMeBroWakeWordDetector
import com.example.core.ai.WakeWordStateHolder
import com.example.core.voice.VoiceUiState
import com.example.data.local.AgentSettingsEntity
import com.example.ui.components.AppearanceAndScheduleCard
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.components.WeeklyAnalyticsAndBackupCard
import com.example.ui.theme.LocalAppStrings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsSafetyScreen(
    settings: AgentSettingsEntity,
    voiceUiState: VoiceUiState,
    dailyReminderEnabled: Boolean,
    subAgents: List<SubAgentInfo>,
    isAccessibilityConnected: Boolean,
    isAccessibilityEnabledInSystem: Boolean,
    isNotificationListenerReady: Boolean = false,
    onSaveSettings: (AgentSettingsEntity) -> Unit,
    onStartBreakNow: () -> Unit,
    onSetVoiceLanguage: (String) -> Unit,
    onSetSpeakReplies: (Boolean) -> Unit,
    onSetDailyReminder: (Boolean) -> Unit,
    onOpenOnboarding: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenCallScreening: () -> Unit = {},
    onOpenExpenseTracker: () -> Unit = {},
    onOpenVoiceMemo: () -> Unit = {},
    onOpenSocialEngagement: () -> Unit = {},
    onOpenNumberIntelligence: () -> Unit = {},
    isFirebaseReady: Boolean = false,
    hasConfiguredApiKey: Boolean = false,
    maskedApiKeyPreview: String = "",
    onSaveGeminiApiKey: (String) -> Unit = {},
    onClearGeminiApiKey: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val isEn = strings.language == AgentLanguage.ENGLISH
    val wakeState by WakeWordStateHolder.uiState.collectAsStateWithLifecycle()
    val pm = remember { context.getSystemService(android.content.Context.POWER_SERVICE) as PowerManager }
    val ignoringBattery = remember {
        pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    var apexPackage by remember(settings.apexPulsePackageName) { mutableStateOf(settings.apexPulsePackageName) }
    var quotexUrl by remember(settings.quotexDemoUrl) { mutableStateOf(settings.quotexDemoUrl) }
    var pairsCsv by remember(settings.pairsCsv) { mutableStateOf(settings.pairsCsv) }
    var payoutText by remember(settings.payoutPercent) { mutableStateOf(settings.payoutPercent.toInt().toString()) }
    var maxTradesText by remember(settings.dailyMaxTrades) { mutableStateOf(settings.dailyMaxTrades.toString()) }
    var maxLossesText by remember(settings.maxConsecutiveLosses) { mutableStateOf(settings.maxConsecutiveLosses.toString()) }
    var workHoursText by remember(settings.workHoursBeforeBreak) { mutableStateOf(settings.workHoursBeforeBreak.toString()) }
    var breakMinText by remember(settings.breakDurationMinutes) { mutableStateOf(settings.breakDurationMinutes.toString()) }
    var salutation by remember(settings.wakeWordSalutation) { mutableStateOf(settings.wakeWordSalutation) }
    var simulatorEnabled by remember(settings.simulatorEnabled) { mutableStateOf(settings.simulatorEnabled) }
    var heartbeatEnabled by remember(settings.heartbeatEnabled) { mutableStateOf(settings.heartbeatEnabled) }

    LaunchedEffect(settings) {
        apexPackage = settings.apexPulsePackageName
        quotexUrl = settings.quotexDemoUrl
        pairsCsv = settings.pairsCsv
        payoutText = settings.payoutPercent.toInt().toString()
        maxTradesText = settings.dailyMaxTrades.toString()
        maxLossesText = settings.maxConsecutiveLosses.toString()
        workHoursText = settings.workHoursBeforeBreak.toString()
        breakMinText = settings.breakDurationMinutes.toString()
        salutation = settings.wakeWordSalutation
        simulatorEnabled = settings.simulatorEnabled
        heartbeatEnabled = settings.heartbeatEnabled
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 0. Full App Language Switcher (Bangla / English)
        item {
            SectionCard(
                title = strings.appLanguageTitle,
                icon = Icons.Default.Language
            ) {
                Text(
                    text = strings.appLanguageSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AgentLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = wakeState.selectedLanguage == lang,
                            onClick = {
                                WakeWordStateHolder.setLanguage(context, lang)
                                onSetVoiceLanguage(if (lang == AgentLanguage.ENGLISH) "en-US" else "bn-BD")
                            },
                            label = { Text(lang.displayLabel) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_lang_${lang.code}_chip")
                        )
                    }
                }
            }
        }

        // 0.2 Appearance (Light / Dark AMOLED), Voice Persona, Haptics & Scheduled Briefings
        item {
            AppearanceAndScheduleCard(
                onShowMessage = onShowMessage
            )
        }

        // 0.3 7-Day Analytics Charts & Password-Locked Encrypted Backup
        item {
            WeeklyAnalyticsAndBackupCard(
                onShowMessage = onShowMessage
            )
        }

        // 0.5 Gemini API Key Secure Settings (Direct Fallback when Firebase is unconfigured)
        item {
            var apiKeyDraft by remember { mutableStateOf("") }
            var showApiKey by remember { mutableStateOf(false) }

            val statusLabel = when {
                hasConfiguredApiKey -> strings.aiKeyStatusPersonal
                isFirebaseReady -> strings.aiKeyStatusFirebase
                else -> strings.aiKeyStatusMissing
            }
            val statusColor = when {
                hasConfiguredApiKey || isFirebaseReady -> MaterialTheme.colorScheme.secondary
                else -> MaterialTheme.colorScheme.error
            }
            val statusBg = when {
                hasConfiguredApiKey || isFirebaseReady -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.errorContainer
            }

            SectionCard(
                title = strings.aiKeySectionTitle,
                icon = Icons.Default.Key
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.aiKeySectionSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    StatusPill(
                        text = statusLabel,
                        color = statusColor,
                        containerColor = statusBg,
                        leadingDot = hasConfiguredApiKey || isFirebaseReady
                    )
                }

                if (hasConfiguredApiKey && maskedApiKeyPreview.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isEn) "Saved Key: $maskedApiKeyPreview" else "সংরক্ষিত Key: $maskedApiKeyPreview",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("masked_gemini_api_key_preview")
                        )
                    }
                }

                OutlinedTextField(
                    value = apiKeyDraft,
                    onValueChange = { apiKeyDraft = it },
                    label = { Text(strings.aiKeyInputLabel) },
                    singleLine = true,
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(
                            onClick = { showApiKey = !showApiKey },
                            modifier = Modifier.testTag("toggle_gemini_api_key_visibility")
                        ) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (isEn) "Toggle API key visibility" else "API Key দেখান বা লুকান"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_api_key_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onSaveGeminiApiKey(apiKeyDraft)
                            if (apiKeyDraft.trim().isNotEmpty()) {
                                apiKeyDraft = ""
                                showApiKey = false
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("save_gemini_api_key_btn")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.aiKeySaveBtn)
                    }

                    OutlinedButton(
                        onClick = {
                            onClearGeminiApiKey()
                            apiKeyDraft = ""
                        },
                        enabled = hasConfiguredApiKey || apiKeyDraft.isNotEmpty(),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("clear_gemini_api_key_btn")
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.aiKeyClearBtn)
                    }
                }
            }
        }

        // 1. Reliability & Permissions Setup
        item {
            SectionCard(
                title = if (isEn) "System Permissions & 24h Reliability" else "সিস্টেম পারমিশন ও ২৪ ঘণ্টা নির্ভরযোগ্যতা",
                icon = Icons.Default.SettingsAccessibility
            ) {
                PermissionRow(
                    title = "AccessibilityService",
                    subtitle = "ApexPulse ও Quotex ডেমো স্ক্রিন পড়ার জন্য (পাসওয়ার্ড ছাড়া)।",
                    isOk = isAccessibilityConnected || isAccessibilityEnabledInSystem,
                    okLabel = if (isAccessibilityConnected) "যুক্ত" else "চালু",
                    pendingLabel = "চালু করুন",
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    testTag = "open_accessibility_settings_btn"
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                PermissionRow(
                    title = "Notification Listener (মেসেজ গার্ড)",
                    subtitle = "৭টি নির্ধারিত অ্যাপের নোটিফিকেশন ১০০% লোকালি পড়ে সবুজ/হলুদ/লাল সাজায়।",
                    isOk = isNotificationListenerReady,
                    okLabel = "চালু",
                    pendingLabel = "চালু করুন",
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    },
                    testTag = "open_notification_listener_settings_btn"
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                PermissionRow(
                    title = "অন-স্ক্রিন ফ্লোটিং ওভারলে",
                    subtitle = "কোটেক্স বা এপেক্সপালসের ওপর ফ্লোটিং মিনি HUD ও কুইক কিল-সুইচ দেখানোর জন্য।",
                    isOk = com.example.core.service.FloatingCockpitController.canDrawOverlays(context),
                    okLabel = "অনুমোদিত",
                    pendingLabel = "অনুমতি দিন",
                    onClick = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    },
                    testTag = "overlay_permission_btn"
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                PermissionRow(
                    title = "ব্যাটারি অপটিমাইজেশন বন্ধ",
                    subtitle = "২৪ ঘণ্টা ব্যাকগ্রাউন্ডে সচল থাকার জন্য প্রয়োজন।",
                    isOk = ignoringBattery,
                    okLabel = "সুরক্ষিত",
                    pendingLabel = "বন্ধ করুন",
                    onClick = {
                        val intent = Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}")
                        )
                        try {
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    },
                    testTag = "battery_optimization_btn"
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("নোটিফিকেশন অনুমতি", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "ঘণ্টায় 'বেঁচে আছি' ও কিল-সুইচ অ্যালার্টের জন্য।",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = onRequestNotificationPermission,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("অনুমতি দিন")
                        }
                    }
                }
            }
        }

        // 2. Wake-Word Salutation & Future Voice Hook
        item {
            SectionCard(
                title = "ওয়েক-ওয়ার্ড ও সম্বোধন ('Help Me Bro')",
                icon = Icons.Default.RecordVoiceOver
            ) {
                Text(
                    text = "আপনি 'Help Me Bro' লিখে ডাকলে এজেন্ট নিচের সম্বোধনে উত্তর দেবে: \"$salutation, বলুন, কী আমাকে খুঁজছিলেন?\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                        Column {
                            Text("উত্তর মুখে বলবে (TTS)", style = MaterialTheme.typography.titleSmall)
                            Text("মাইকে প্রশ্ন করলে এজেন্ট বাংলায় উত্তর পড়ে শোনাবে", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(
                        checked = voiceUiState.speakRepliesEnabled,
                        onCheckedChange = onSetSpeakReplies
                    )
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("bn-BD" to "বাংলা (BD)", "bn-IN" to "বাংলা (IN)", "en-US" to "English / Banglish").forEach { (tag, label) ->
                        FilterChip(
                            selected = voiceUiState.selectedLanguageTag == tag,
                            onClick = { onSetVoiceLanguage(tag) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        // 3. App Targets & Safety Limits
        item {
            SectionCard(
                title = "ApexPulse, ডেমো URL ও নিরাপত্তা সীমা",
                icon = Icons.Default.Security
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "কঠোর নিরাপত্তা: শুধু ডেমো URL অনুমোদিত। রিয়েল অ্যাকাউন্টে ট্রেড করার কোনো কোড বা পথ এই অ্যাপে নেই।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                OutlinedTextField(
                    value = apexPackage,
                    onValueChange = { apexPackage = it },
                    label = { Text("ApexPulse প্যাকেজ নেম") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("apexpulse_package_input")
                )

                OutlinedTextField(
                    value = quotexUrl,
                    onValueChange = { quotexUrl = it },
                    label = { Text("Quotex ডেমো URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = pairsCsv,
                    onValueChange = { pairsCsv = it },
                    label = { Text("পেয়ার তালিকা (কমা দিয়ে)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = maxTradesText,
                        onValueChange = { maxTradesText = it.filter(Char::isDigit) },
                        label = { Text("ডেইলি সর্বোচ্চ ট্রেড") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = maxLossesText,
                        onValueChange = { maxLossesText = it.filter(Char::isDigit) },
                        label = { Text("টানা লস সীমা") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = workHoursText,
                        onValueChange = { workHoursText = it.filter(Char::isDigit) },
                        label = { Text("কাজের ঘণ্টা (বিরতির আগে)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = breakMinText,
                        onValueChange = { breakMinText = it.filter(Char::isDigit) },
                        label = { Text("বিরতির মিনিট") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = payoutText,
                    onValueChange = { payoutText = it.filter(Char::isDigit) },
                    label = { Text("পেআউট % (ব্রেক-ইভেন হিসাবের জন্য)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("টেস্ট সিমুলেটর দেখান", style = MaterialTheme.typography.titleSmall)
                        Text("ড্যাশবোর্ডে নিরাপদ টেস্ট বাটন চালু রাখুন", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = simulatorEnabled, onCheckedChange = { simulatorEnabled = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ঘণ্টায় 'বেঁচে আছি' অ্যালার্ট", style = MaterialTheme.typography.titleSmall)
                        Text("প্রতি ঘণ্টায় ছোট সচল থাকার নোটিফিকেশন", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = heartbeatEnabled, onCheckedChange = { heartbeatEnabled = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ডেমো ট্রেডিং রিপোর্ট রিমাইন্ডার (রাত ৯টা)", style = MaterialTheme.typography.titleSmall)
                        Text("প্রতিদিন রাতে আলাদা ডেমো লগ সারাংশের নোটিফিকেশন", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = dailyReminderEnabled, onCheckedChange = onSetDailyReminder)
                }

                OutlinedButton(
                    onClick = onOpenOnboarding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("open_onboarding_guide_btn")
                ) {
                    Text("৩-ধাপের সেটআপ গাইড আবার দেখুন")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val updated = settings.copy(
                                apexPulsePackageName = apexPackage.trim(),
                                quotexDemoUrl = quotexUrl.trim(),
                                pairsCsv = pairsCsv.trim(),
                                payoutPercent = (payoutText.toDoubleOrNull() ?: 85.0).coerceIn(10.0, 120.0),
                                dailyMaxTrades = (maxTradesText.toIntOrNull() ?: 40).coerceIn(1, 500),
                                maxConsecutiveLosses = (maxLossesText.toIntOrNull() ?: 4).coerceIn(1, 50),
                                workHoursBeforeBreak = (workHoursText.toIntOrNull() ?: 12).coerceIn(1, 24),
                                breakDurationMinutes = (breakMinText.toIntOrNull() ?: 45).coerceIn(5, 480),
                                wakeWordSalutation = salutation,
                                simulatorEnabled = simulatorEnabled,
                                heartbeatEnabled = heartbeatEnabled
                            )
                            onSaveSettings(updated)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("save_settings_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.saveLabel)
                    }

                    OutlinedButton(
                        onClick = onStartBreakNow,
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("start_break_button")
                    ) {
                        Icon(Icons.Default.Bedtime, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("বিরতি নিন")
                    }
                }
            }
        }

        // 4. Pluggable Sub-Agent Registry
        item {
            SectionCard(
                title = "সাব-এজেন্ট মডিউল কাঠামো",
                icon = Icons.Default.Extension
            ) {
                Text(
                    text = "মেইন অর্কেস্ট্রেটরের নিচে ট্রেডিং অপারেটর (৩টি) এবং ফোন অ্যাসিস্ট্যান্ট (মেসেজ গার্ড, কনটেন্ট রাইটার ও ডেইলি অ্যাসিস্ট্যান্ট) — সব মডিউল সক্রিয়।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                subAgents.forEach { agent ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = agent.nameBn,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                StatusPill(
                                    text = agent.status.labelBn,
                                    color = if (agent.status == ModuleStatus.ACTIVE) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                    containerColor = if (agent.status == ModuleStatus.ACTIVE) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
                                    leadingDot = agent.status == ModuleStatus.ACTIVE
                                )
                            }
                            Text(
                                text = agent.descriptionBn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // 5. Advanced Sub-Agents Quick Launch
        item {
            SectionCard(
                title = strings.settingsScreenTitle,
                icon = Icons.Default.AutoAwesome
            ) {
                Text(
                    text = "কল স্ক্রিনিং, ফিন্যান্স ট্র্যাকার, ভয়েস নোট এবং সোশ্যাল এনগেজমেন্ট অপারেটর ওপেন করুন:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenCallScreening,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_call_screening_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Icon(Icons.Default.Phone, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("কল গার্ড", fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Button(
                        onClick = onOpenExpenseTracker,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_expense_tracker_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Icon(Icons.Default.AccountBalance, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ফিন্যান্স", fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenVoiceMemo,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_voice_memo_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ভয়েস নোট", fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Button(
                        onClick = onOpenSocialEngagement,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_social_engagement_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("সোশ্যাল", fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenNumberIntelligence,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_number_intelligence_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("নম্বর ট্র্যাকিং ও ইন্টেলিজেন্স", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    isOk: Boolean,
    okLabel: String,
    pendingLabel: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier
                .height(48.dp)
                .testTag(testTag)
        ) {
            Text(if (isOk) okLabel else pendingLabel)
        }
    }
}

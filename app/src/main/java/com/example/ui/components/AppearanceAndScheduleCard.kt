package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AgentLanguage
import com.example.core.preferences.AgentHaptics
import com.example.core.preferences.AgentVoicePersona
import com.example.core.preferences.AppThemeMode
import com.example.core.preferences.UserExperiencePrefs
import com.example.core.service.ScheduledBriefingScheduler
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAppStrings
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceAndScheduleCard(
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isEn = LocalAppStrings.current.language == AgentLanguage.ENGLISH

    LaunchedEffect(Unit) {
        UserExperiencePrefs.init(context)
    }

    val themeMode by UserExperiencePrefs.themeMode.collectAsStateWithLifecycle()
    val voicePersona by UserExperiencePrefs.voicePersona.collectAsStateWithLifecycle()
    val hapticsEnabled by UserExperiencePrefs.hapticsEnabled.collectAsStateWithLifecycle()
    val briefing by UserExperiencePrefs.briefingConfig.collectAsStateWithLifecycle()

    SectionCard(
        title = if (isEn) "Theme, Persona & Schedule" else "থিম, ভয়েস স্টাইল ও সময়সূচি",
        icon = Icons.Default.Palette,
        modifier = modifier.testTag("appearance_schedule_card")
    ) {
        // 1. Light / Dark AMOLED Theme
        Text(
            text = if (isEn) "Appearance Mode" else "অ্যাপ থিম মোড",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = themeMode == mode,
                    onClick = {
                        UserExperiencePrefs.setThemeMode(context, mode)
                        AgentHaptics.tap(context)
                        onShowMessage(
                            if (isEn) "Theme set to ${mode.labelEn}" else "থিম পরিবর্তন হয়েছে: ${mode.labelBn}"
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (mode == AppThemeMode.DARK) Icons.Default.DarkMode else Icons.Default.LightMode,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    label = { Text(if (isEn) mode.labelEn else mode.labelBn, maxLines = 1) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("theme_mode_${mode.name.lowercase(Locale.ROOT)}_chip")
                )
            }
        }

        // 2. Voice Persona
        Text(
            text = if (isEn) "Agent Voice Style" else "এজেন্টের কথা বলার ধরন",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AgentVoicePersona.entries.forEach { persona ->
                FilterChip(
                    selected = voicePersona == persona,
                    onClick = {
                        UserExperiencePrefs.setVoicePersona(context, persona)
                        AgentHaptics.tap(context)
                    },
                    label = { Text(if (isEn) persona.labelEn else persona.labelBn) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("voice_persona_${persona.name.lowercase(Locale.ROOT)}_chip")
                )
            }
        }

        // 3. Tactile Haptics Toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Vibration,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = if (isEn) "Haptic Feedback" else "টাচ ও অ্যালার্ট ভাইব্রেশন",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = if (isEn) "Subtle pulse on taps, approvals & STOP" else "ট্যাপ, অনুমোদন ও STOP-এ হালকা ভাইব্রেশন",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Switch(
                checked = hapticsEnabled,
                onCheckedChange = { enabled ->
                    UserExperiencePrefs.setHapticsEnabled(context, enabled)
                    if (enabled) AgentHaptics.confirm(context)
                },
                modifier = Modifier.testTag("haptics_toggle_switch")
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        // 4. Scheduled Morning Briefing (default 8:00 AM + Voice Alert) & Evening Check
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (isEn) "Automatic Briefing Schedule" else "স্বয়ংক্রিয় ব্রিফিং সময়সূচি",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isEn) "Morning Briefing" else "মর্নিং ব্রিফিং (সকাল)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = String.format(Locale.US, "%02d:%02d", briefing.morningHour, briefing.morningMinute),
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val nextHour = (briefing.morningHour + 23) % 24
                                UserExperiencePrefs.updateBriefingConfig(context, briefing.copy(morningHour = nextHour))
                                ScheduledBriefingScheduler.syncSchedules(context)
                                AgentHaptics.tap(context)
                            },
                            modifier = Modifier.testTag("morning_hour_minus_btn")
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Decrease hour")
                        }
                        IconButton(
                            onClick = {
                                val nextHour = (briefing.morningHour + 1) % 24
                                UserExperiencePrefs.updateBriefingConfig(context, briefing.copy(morningHour = nextHour))
                                ScheduledBriefingScheduler.syncSchedules(context)
                                AgentHaptics.tap(context)
                            },
                            modifier = Modifier.testTag("morning_hour_plus_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Increase hour")
                        }
                        Switch(
                            checked = briefing.morningEnabled,
                            onCheckedChange = { enabled ->
                                UserExperiencePrefs.updateBriefingConfig(context, briefing.copy(morningEnabled = enabled))
                                ScheduledBriefingScheduler.syncSchedules(context)
                                AgentHaptics.tap(context)
                            },
                            modifier = Modifier.testTag("morning_briefing_switch")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isEn) "Morning Voice Alert (TTS)" else "সকালে ভয়েস অ্যালার্ট শোনাবে",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = briefing.morningVoiceAlert,
                        enabled = briefing.morningEnabled,
                        onCheckedChange = { enabled ->
                            UserExperiencePrefs.updateBriefingConfig(context, briefing.copy(morningVoiceAlert = enabled))
                            AgentHaptics.tap(context)
                        },
                        modifier = Modifier.testTag("morning_voice_alert_switch")
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isEn) "Evening Check" else "ইভনিং চেক (রাত)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = String.format(Locale.US, "%02d:%02d", briefing.eveningHour, briefing.eveningMinute),
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val nextHour = (briefing.eveningHour + 23) % 24
                                UserExperiencePrefs.updateBriefingConfig(context, briefing.copy(eveningHour = nextHour))
                                ScheduledBriefingScheduler.syncSchedules(context)
                                AgentHaptics.tap(context)
                            },
                            modifier = Modifier.testTag("evening_hour_minus_btn")
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Decrease hour")
                        }
                        IconButton(
                            onClick = {
                                val nextHour = (briefing.eveningHour + 1) % 24
                                UserExperiencePrefs.updateBriefingConfig(context, briefing.copy(eveningHour = nextHour))
                                ScheduledBriefingScheduler.syncSchedules(context)
                                AgentHaptics.tap(context)
                            },
                            modifier = Modifier.testTag("evening_hour_plus_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Increase hour")
                        }
                        Switch(
                            checked = briefing.eveningEnabled,
                            onCheckedChange = { enabled ->
                                UserExperiencePrefs.updateBriefingConfig(context, briefing.copy(eveningEnabled = enabled))
                                ScheduledBriefingScheduler.syncSchedules(context)
                                AgentHaptics.tap(context)
                            },
                            modifier = Modifier.testTag("evening_check_switch")
                        )
                    }
                }
            }
        }
    }
}

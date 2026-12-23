package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AgentIdentityConfig
import com.example.core.ai.AgentLanguage
import com.example.core.ai.LocalWakeWordEngine
import com.example.core.ai.OfflineAvailabilityResult
import com.example.core.ai.WakeWordListenStatus
import com.example.core.ai.WakeWordStateHolder
import com.example.core.overlay.CollaborativeInspectionCoordinator
import com.example.core.overlay.OverlayAgentHub
import com.example.core.safety.HumanConsentGate
import com.example.core.service.HelpMeBroOverlayService
import com.example.core.service.WakeWordForegroundService
import com.example.ui.components.FrontCameraPresenceCard
import com.example.ui.components.OverlayDashboardCard
import com.example.ui.components.RoutineAndConfidenceCard
import com.example.ui.components.ScreenMemoryAndTranslatorCard
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalAppStrings
import kotlinx.coroutines.launch

@Composable
fun Step1WakeWordScreen(
    onGlobalEmergencyStop: () -> Unit,
    onShowMessage: (String) -> Unit,
    onOpenDualCamera: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val uiState by WakeWordStateHolder.uiState.collectAsStateWithLifecycle()
    val agentStatus by OverlayAgentHub.agentStatus.collectAsStateWithLifecycle()
    val subAgents by OverlayAgentHub.subAgents.collectAsStateWithLifecycle()
    val thoughtLogs by OverlayAgentHub.thoughtLogs.collectAsStateWithLifecycle()
    val isOverlayVisible by OverlayAgentHub.isOverlayVisible.collectAsStateWithLifecycle()
    val latestFinding by OverlayAgentHub.latestFinding.collectAsStateWithLifecycle()
    val isPausedByUser by OverlayAgentHub.isPausedByUser.collectAsStateWithLifecycle()
    val isListeningForCorrection by OverlayAgentHub.isListeningForCorrection.collectAsStateWithLifecycle()
    val isSensitiveAppBlocked by OverlayAgentHub.isSensitiveAppBlocked.collectAsStateWithLifecycle()
    val blockedPackageName by OverlayAgentHub.blockedPackageName.collectAsStateWithLifecycle()
    val savedCorrections by OverlayAgentHub.savedCorrections.collectAsStateWithLifecycle()
    val detectedZones by OverlayAgentHub.detectedZones.collectAsStateWithLifecycle()
    val showZoneMarkers by OverlayAgentHub.showZoneMarkers.collectAsStateWithLifecycle()
    val autoBargeInEnabled by OverlayAgentHub.autoBargeInEnabled.collectAsStateWithLifecycle()

    val strings = LocalAppStrings.current
    val isEn = strings.language == AgentLanguage.ENGLISH

    var resumeTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        WakeWordStateHolder.initLanguage(context)
        CollaborativeInspectionCoordinator.init(context)
    }

    val micGranted = remember(resumeTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }
    val notifGranted = remember(resumeTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
    val overlayGranted = remember(resumeTick) {
        Settings.canDrawOverlays(context)
    }
    val batteryIgnored = remember(resumeTick) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    LaunchedEffect(resumeTick) {
        val check = LocalWakeWordEngine(context).verifyStrictOfflineAvailability()
        WakeWordStateHolder.updateOfflineAvailabilityFlag(check is OfflineAvailabilityResult.Ready)
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        resumeTick++
        onShowMessage(
            if (granted) {
                if (isEn) "Microphone permission granted." else "মাইক্রোফোন অনুমতি দেওয়া হয়েছে।"
            } else {
                if (isEn) "Microphone permission is required for \"${AgentIdentityConfig.WAKE_TRIGGER_PHRASE}\"."
                else "মাইক্রোফোন অনুমতি ছাড়া \"${AgentIdentityConfig.WAKE_TRIGGER_PHRASE}\" শোনা যাবে না।"
            }
        )
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        resumeTick++
        onShowMessage(
            if (granted) {
                if (isEn) "Notification permission granted." else "নোটিফিকেশন অনুমতি চালু হয়েছে।"
            } else {
                if (isEn) "Notification permission needed for foreground listening alert."
                else "নোটিফিকেশন অনুমতি ছাড়া \"${AgentIdentityConfig.NOTIFICATION_LISTENING_TEXT}\" স্ট্যাটাস দেখা যাবে না।"
            }
        )
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        resumeTick++
        if (Settings.canDrawOverlays(context)) {
            onShowMessage(
                if (isEn) "Overlay permission granted." else "ওভারলে অনুমতি চালু হয়েছে।"
            )
        }
    }

    fun requestOverlayPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        overlayPermissionLauncher.launch(intent)
    }

    fun startStrictLocalListening() {
        if (!micGranted) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        scope.launch {
            WakeWordStateHolder.setCheckingOfflinePack()
            val offlineResult = LocalWakeWordEngine(context).verifyStrictOfflineAvailability()
            if (offlineResult is OfflineAvailabilityResult.Unavailable) {
                WakeWordStateHolder.setOfflinePackMissing()
                onShowMessage(AgentIdentityConfig.OFFLINE_PACK_MISSING_TEXT)
            } else {
                WakeWordForegroundService.start(context)
                onShowMessage(
                    if (isEn) "Local wake-word service started." else "লোকাল ওয়েক-ওয়ার্ড সার্ভিস চালু হয়েছে।"
                )
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("step1_wake_word_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Hero Status & Control Card
        item {
            val isListening = uiState.status is WakeWordListenStatus.Listening
            val isWakeHit = uiState.status is WakeWordListenStatus.WakeDetected
            val isOfflineMissing = uiState.status is WakeWordListenStatus.OfflinePackMissing

            val borderColor by animateColorAsState(
                targetValue = when {
                    isOfflineMissing -> MaterialTheme.colorScheme.error
                    isWakeHit -> MaterialTheme.colorScheme.secondary
                    isListening -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.outline
                },
                label = "step1_border"
            )

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.5.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.wakeOverlayTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = strings.wakeOverlaySubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusPill(
                            text = when (uiState.status) {
                                WakeWordListenStatus.Stopped -> if (isEn) "STOPPED" else "বন্ধ"
                                WakeWordListenStatus.CheckingOfflinePack -> if (isEn) "CHECKING..." else "যাচাই..."
                                WakeWordListenStatus.Listening -> AgentIdentityConfig.NOTIFICATION_LISTENING_TEXT
                                is WakeWordListenStatus.WakeDetected -> if (isEn) "TRIGGERED" else "সাড়া দিয়েছে"
                                is WakeWordListenStatus.OfflinePackMissing -> AgentIdentityConfig.OFFLINE_PACK_MISSING_TEXT
                                is WakeWordListenStatus.Error -> if (isEn) "ERROR" else "ত্রুটি"
                            },
                            color = when (uiState.status) {
                                WakeWordListenStatus.Listening -> MaterialTheme.colorScheme.primary
                                is WakeWordListenStatus.WakeDetected -> MaterialTheme.colorScheme.secondary
                                is WakeWordListenStatus.OfflinePackMissing,
                                is WakeWordListenStatus.Error -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            containerColor = when (uiState.status) {
                                WakeWordListenStatus.Listening -> MaterialTheme.colorScheme.primaryContainer
                                is WakeWordListenStatus.WakeDetected -> MaterialTheme.colorScheme.secondaryContainer
                                is WakeWordListenStatus.OfflinePackMissing,
                                is WakeWordListenStatus.Error -> MaterialTheme.colorScheme.errorContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            leadingDot = isListening || isWakeHit
                        )
                    }

                    // Active Status Banner
                    Surface(
                        color = when (uiState.status) {
                            is WakeWordListenStatus.OfflinePackMissing -> MaterialTheme.colorScheme.errorContainer
                            is WakeWordListenStatus.WakeDetected -> MaterialTheme.colorScheme.secondaryContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = when (uiState.status) {
                                    is WakeWordListenStatus.OfflinePackMissing -> Icons.Default.ErrorOutline
                                    is WakeWordListenStatus.WakeDetected -> Icons.Default.CheckCircle
                                    else -> Icons.Default.GraphicEq
                                },
                                contentDescription = null,
                                tint = when (uiState.status) {
                                    is WakeWordListenStatus.OfflinePackMissing -> MaterialTheme.colorScheme.error
                                    is WakeWordListenStatus.WakeDetected -> MaterialTheme.colorScheme.secondary
                                    else -> MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                when (val st = uiState.status) {
                                    is WakeWordListenStatus.WakeDetected -> {
                                        Text(
                                            text = st.responseText,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.testTag("step1_wake_response_text")
                                        )
                                        Text(
                                            text = if (isEn) {
                                                "Short chime played; overlay triggered if permitted."
                                            } else {
                                                "ছোট চাইম বাজানো হয়েছে এবং ওভারলে অনুমতি থাকলে ড্যাশবোর্ড ভেসে উঠবে।"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    is WakeWordListenStatus.OfflinePackMissing -> {
                                        Text(
                                            text = AgentIdentityConfig.OFFLINE_PACK_MISSING_TEXT,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.testTag("step1_offline_missing_text")
                                        )
                                        Text(
                                            text = if (isEn) {
                                                "Never falls back to server recognition. Install en-US offline speech pack in Settings."
                                            } else {
                                                "নিরাপত্তার জন্য সার্ভার রিকগনিশনে যাওয়া হয়নি। নিচের অফলাইন প্যাক সেটিংস থেকে en-US প্যাক নামান।"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    WakeWordListenStatus.Listening -> {
                                        Text(
                                            text = "${strings.overlayNotifListening} — \"${AgentIdentityConfig.WAKE_TRIGGER_PHRASE}\"",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = AgentIdentityConfig.listeningHint(uiState.selectedLanguage),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    is WakeWordListenStatus.Error -> {
                                        Text(
                                            text = st.messageBn,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    WakeWordListenStatus.CheckingOfflinePack -> {
                                        Text(
                                            text = if (isEn) "Verifying on-device offline speech pack..." else "অন-ডিভাইস অফলাইন প্যাক যাচাই করা হচ্ছে...",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                    WakeWordListenStatus.Stopped -> {
                                        Text(
                                            text = if (isEn) "Service Idle — Manual Start Only" else "সার্ভিস বন্ধ আছে — শুধু আপনি চালু করলেই শুরু হবে",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = if (isEn) {
                                                "Wake trigger: \"${AgentIdentityConfig.WAKE_TRIGGER_PHRASE}\". Open Overlay Dashboard manually below or say the wake phrase."
                                            } else {
                                                "ট্রিগার নাম: \"${AgentIdentityConfig.WAKE_TRIGGER_PHRASE}\"। চাইলে নিচ থেকে সরাসরি ওভারলে ড্যাশবোর্ড খুলুন।"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Start Listening + Manual Overlay Trigger Row
                    Button(
                        onClick = { startStrictLocalListening() },
                        enabled = !uiState.isServiceRunning,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("step1_start_listening_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (uiState.isServiceRunning) strings.listeningActiveText else strings.startListeningBtn,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            if (!overlayGranted) {
                                requestOverlayPermission()
                                onShowMessage(
                                    if (isEn) "Please grant Display over other apps first."
                                    else "প্রথমে Display over other apps অনুমতি চালু করুন।"
                                )
                            } else if (isOverlayVisible) {
                                HelpMeBroOverlayService.hideDashboard(context)
                                onShowMessage(if (isEn) "Overlay hidden." else "ওভারলে লুকানো হয়েছে।")
                            } else {
                                HelpMeBroOverlayService.showDashboard(context)
                                onShowMessage(
                                    if (isEn) "Visual Dashboard Overlay opened."
                                    else "ভিজ্যুয়াল ওভারলে ড্যাশবোর্ড চালু হয়েছে।"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("step1_open_overlay_btn")
                    ) {
                        Icon(Icons.Default.PictureInPictureAlt, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isOverlayVisible) strings.hideOverlayDashboard else strings.openOverlayDashboard,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = {
                            WakeWordForegroundService.stop(context)
                            onGlobalEmergencyStop()
                            onShowMessage(strings.overlayNotifStopped)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("step1_giant_stop_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.stopAllButton,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 2. Live Visual Dashboard Preview (MainActivationOrb + SubAgentGraph + ThoughtLogs + Kill-Switch)
        item {
            SectionCard(
                title = strings.liveDashboardPreview,
                icon = Icons.Default.Layers
            ) {
                OverlayDashboardCard(
                    status = agentStatus,
                    subAgents = subAgents,
                    thoughtLogs = thoughtLogs,
                    latestFinding = latestFinding,
                    isPaused = isPausedByUser,
                    isListeningForCorrection = isListeningForCorrection,
                    isSensitiveAppBlocked = isSensitiveAppBlocked,
                    blockedPackageName = blockedPackageName,
                    savedRulesCount = savedCorrections.count { it.isEnabled },
                    zonesCount = detectedZones.size,
                    showZoneMarkers = showZoneMarkers,
                    autoBargeInEnabled = autoBargeInEnabled,
                    onToggleZoneMarkers = { show ->
                        OverlayAgentHub.setShowZoneMarkers(show)
                    },
                    onToggleAutoBargeIn = { enabled ->
                        OverlayAgentHub.setAutoBargeInEnabled(enabled)
                        CollaborativeInspectionCoordinator.syncAutoBargeInFlag(enabled)
                    },
                    onOpenDualCamera = onOpenDualCamera,
                    onInspectNow = {
                        CollaborativeInspectionCoordinator.inspectCurrentScreen()
                    },
                    onPauseWork = {
                        OverlayAgentHub.interruptCurrentWork(
                            if (isEn) "Paused by user" else "ব্যবহারকারীর বিরতি"
                        )
                    },
                    onResumeWork = {
                        OverlayAgentHub.resumeWorkAndScan()
                    },
                    onVoiceInterrupt = {
                        if (!micGranted) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            CollaborativeInspectionCoordinator.triggerVoiceInterruption(context)
                        }
                    },
                    onSubmitCorrection = { correctionText ->
                        CollaborativeInspectionCoordinator.handleUserCommandOrCorrection(
                            rawText = correctionText,
                            targetPackage = latestFinding?.targetPackage.orEmpty()
                        )
                    },
                    onMinimizeOverlay = null,
                    onEmergencyStop = {
                        WakeWordForegroundService.stop(context)
                        onGlobalEmergencyStop()
                        onShowMessage(strings.overlayNotifStopped)
                    }
                )
            }
        }

        // 2.2 Foreground Front Camera Presence Toggle ("এজেন্ট আমাকে দেখবে")
        item {
            FrontCameraPresenceCard(onShowMessage = onShowMessage)
        }

        // 2.3 Voice Routine Shortcuts & Action Confidence Reports
        item {
            RoutineAndConfidenceCard(onShowMessage = onShowMessage)
        }

        // 2.4 Bengali Screen Translator & Encrypted 7-Day Memory
        item {
            ScreenMemoryAndTranslatorCard(onShowMessage = onShowMessage)
        }

        // 2.5 Saved Collaborative Correction Rules (Room-backed)
        item {
            SectionCard(
                title = strings.savedRulesTitle,
                icon = Icons.Default.Rule
            ) {
                if (savedCorrections.isEmpty()) {
                    Text(
                        text = strings.noSavedRulesHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    savedCorrections.forEach { rule ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rule.correctionText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = if (rule.targetPackage.isBlank()) {
                                            if (isEn) "Scope: All apps" else "সকল অ্যাপে প্রযোজ্য"
                                        } else {
                                            rule.targetPackage
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = rule.isEnabled,
                                    onCheckedChange = { enabled ->
                                        CollaborativeInspectionCoordinator.toggleCorrectionRule(rule.id, enabled)
                                    },
                                    modifier = Modifier.testTag("toggle_correction_rule_${rule.id}")
                                )
                                IconButton(
                                    onClick = {
                                        HumanConsentGate.requestConsent(
                                            actionId = "delete_rule_${rule.id}",
                                            titleBn = "সংশোধন নিয়ম মুছবেন?",
                                            titleEn = "Delete Correction Rule?",
                                            messageBn = "\"${rule.correctionText}\" নিয়মটি স্থায়ীভাবে মুছে ফেলতে অনুমোদন দিন।",
                                            messageEn = "Authorize deleting rule: \"${rule.correctionText}\".",
                                            isDestructive = true
                                        ) {
                                            CollaborativeInspectionCoordinator.deleteCorrectionRule(rule.id)
                                        }
                                    },
                                    modifier = Modifier.testTag("delete_correction_rule_${rule.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = strings.aiKeyClearBtn,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Full App Language Selector Card (Bangla & English)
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
                        val selected = uiState.selectedLanguage == lang
                        FilterChip(
                            selected = selected,
                            onClick = {
                                WakeWordStateHolder.setLanguage(context, lang)
                                onShowMessage(
                                    if (lang == AgentLanguage.ENGLISH) "Language set to English"
                                    else "সম্পূর্ণ অ্যাপ বাংলা ভাষায় সেট করা হয়েছে"
                                )
                            },
                            label = { Text(lang.displayLabel) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("step1_lang_${lang.code}_chip")
                        )
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "\"${AgentIdentityConfig.WAKE_TRIGGER_PHRASE}\" -> \"${AgentIdentityConfig.wakeResponse(uiState.selectedLanguage)}\"",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        // 4. Separate Permissions Card (Mic, Notification, Offline Pack, Overlay Window)
        item {
            SectionCard(
                title = if (isEn) "Permissions & Offline Pack Check" else "অনুমতি ও অফলাইন প্যাক যাচাই",
                icon = Icons.Default.Security
            ) {
                Step1PermissionRow(
                    icon = Icons.Default.Mic,
                    title = strings.micPermissionTitle,
                    subtitle = if (isEn) {
                        "Local-only detection for \"${AgentIdentityConfig.WAKE_TRIGGER_PHRASE}\"."
                    } else {
                        "শুধুমাত্র ফোনের ভেতর \"${AgentIdentityConfig.WAKE_TRIGGER_PHRASE}\" শোনার জন্য।"
                    },
                    isGranted = micGranted,
                    actionLabel = if (micGranted) strings.grantedLabel else strings.grantPermission,
                    onClick = {
                        if (!micGranted) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            onShowMessage(if (isEn) "Microphone already granted." else "মাইক্রোফোন অনুমতি ইতোমধ্যে চালু আছে।")
                        }
                    },
                    testTag = "step1_mic_perm_btn"
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                Step1PermissionRow(
                    icon = Icons.Default.NotificationsActive,
                    title = strings.notifPermissionTitle,
                    subtitle = if (isEn) {
                        "Shows \"${strings.overlayNotifListening}\" foreground status & Stop action."
                    } else {
                        "ফোরগ্রাউন্ডে \"${strings.overlayNotifListening}\" ও Stop বাটন দেখাতে।"
                    },
                    isGranted = notifGranted,
                    actionLabel = if (notifGranted) strings.grantedLabel else strings.grantPermission,
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifGranted) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            onShowMessage(if (isEn) "Notifications enabled." else "নোটিফিকেশন অনুমতি চালু আছে।")
                        }
                    },
                    testTag = "step1_notif_perm_btn"
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                val offlineReady = uiState.offlinePackAvailable == true
                Step1PermissionRow(
                    icon = Icons.Default.OfflinePin,
                    title = strings.offlinePackTitle,
                    subtitle = if (offlineReady) {
                        if (isEn) "On-device en-US speech pack ready." else "অন-ডিভাইস ইংরেজি প্যাক প্রস্তুত — সার্ভারে অডিও যাবে না।"
                    } else {
                        "${AgentIdentityConfig.OFFLINE_PACK_MISSING_TEXT} — Download English (US) offline pack in Settings."
                    },
                    isGranted = offlineReady,
                    actionLabel = if (offlineReady) strings.grantedLabel else (if (isEn) "Settings" else "প্যাক সেটিংস"),
                    onClick = {
                        if (!offlineReady) {
                            openOfflineSpeechSettings(context, onShowMessage)
                        } else {
                            scope.launch {
                                val res = LocalWakeWordEngine(context).verifyStrictOfflineAvailability()
                                val ok = res is OfflineAvailabilityResult.Ready
                                WakeWordStateHolder.updateOfflineAvailabilityFlag(ok)
                                onShowMessage(
                                    if (ok) (if (isEn) "Offline pack ready." else "অফলাইন প্যাক ঠিক আছে।")
                                    else AgentIdentityConfig.OFFLINE_PACK_MISSING_TEXT
                                )
                            }
                        }
                    },
                    testTag = "step1_offline_pack_btn"
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                Step1PermissionRow(
                    icon = Icons.Default.PictureInPictureAlt,
                    title = strings.overlayPermissionTitle,
                    subtitle = strings.overlayPermissionSubtitle,
                    isGranted = overlayGranted,
                    actionLabel = if (overlayGranted) strings.grantedLabel else strings.grantPermission,
                    onClick = { requestOverlayPermission() },
                    testTag = "step1_overlay_perm_btn"
                )
            }
        }

        // 5. Battery Optimization & Screen-Off Lock Guide
        item {
            SectionCard(
                title = strings.batteryGuideTitle,
                icon = Icons.Default.BatteryChargingFull
            ) {
                Text(
                    text = if (batteryIgnored) {
                        if (isEn) "Battery optimization is Unrestricted — foreground service stays alive when locked."
                        else "ব্যাটারি অপটিমাইজেশন বন্ধ (Unrestricted) আছে — স্ক্রিন বন্ধ থাকলেও ফোরগ্রাউন্ড সার্ভিস চলতে পারবে।"
                    } else {
                        if (isEn) "Set Battery to Unrestricted so Android does not kill listening when the screen locks."
                        else "স্ক্রিন বন্ধ বা ফোন লক হলে অ্যান্ড্রয়েড সার্ভিস বন্ধ করে দিতে পারে। নিচের বাটন থেকে ব্যাটারি অপটিমাইজেশন বন্ধ রাখুন।"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (batteryIgnored) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
                )

                OutlinedButton(
                    onClick = { openBatteryOptimizationSettings(context) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("step1_battery_opt_btn")
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (batteryIgnored) (if (isEn) "Battery Unrestricted" else "ব্যাটারি সেটিংস দেখুন (Unrestricted)")
                        else (if (isEn) "Disable Battery Optimization" else "ব্যাটারি অপটিমাইজেশন বন্ধ করুন")
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("• Xiaomi / Redmi / Poco: App Info > Battery saver > No restrictions", style = MaterialTheme.typography.bodySmall)
                        Text("• Samsung: Settings > Apps > Help Me Bro > Battery > Unrestricted", style = MaterialTheme.typography.bodySmall)
                        Text("• Oppo / Realme / Vivo: Battery > Allow background activity", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun Step1PermissionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    isGranted: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isGranted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier
                .height(48.dp)
                .testTag(testTag)
        ) {
            Text(actionLabel)
        }
    }
}

private fun openOfflineSpeechSettings(context: Context, onShowMessage: (String) -> Unit) {
    val candidates = listOf(
        Intent("com.android.settings.TTS_SETTINGS"),
        Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
        Intent(Settings.ACTION_LOCALE_SETTINGS),
        Intent(Settings.ACTION_SETTINGS)
    )
    for (intent in candidates) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return
        } catch (_: Exception) {
        }
    }
    onShowMessage("ফোনের Settings > System > Languages থেকে অফলাইন ইংরেজি (en-US) প্যাক ডাউনলোড করুন।")
}

private fun openBatteryOptimizationSettings(context: Context) {
    try {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
    }
}

package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dangerous
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.core.agent.AgentRunState
import com.example.core.agent.DemoTradeOutcome
import com.example.core.agent.OrchestratorState
import com.example.core.agent.PairScanState
import com.example.core.agent.PairScanStatus
import com.example.core.agent.PendingDemoTrade
import com.example.core.agent.SignalDirection
import com.example.core.voice.VoiceStatus
import com.example.core.voice.VoiceUiState
import com.example.data.local.AgentSettingsEntity
import com.example.data.local.ChatMessageEntity
import com.example.ui.ChatSendState
import com.example.ui.components.AnimatedVoiceWaveform
import com.example.ui.components.CertaintyBadge
import com.example.ui.components.MetricBox
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalAppStrings
import com.example.core.ai.AgentLanguage
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    orchState: OrchestratorState,
    settings: AgentSettingsEntity,
    chatMessages: List<ChatMessageEntity>,
    chatSendState: ChatSendState,
    voiceUiState: VoiceUiState,
    isAccessibilityConnected: Boolean,
    onStartAgent: () -> Unit,
    onKillSwitch: () -> Unit,
    onResumeFromBreak: () -> Unit,
    onOpenQuotexDemo: () -> Unit,
    onOpenApexPulse: () -> Unit,
    onVerifyLiveScreen: () -> Unit,
    onCycleNextPair: (Boolean) -> Unit,
    onToggleAutoScan: () -> Unit,
    onSetScanInterval: (Int) -> Unit,
    onScanLiveApexPulse: () -> Unit,
    onSettleOpenTrade: (DemoTradeOutcome, String) -> Unit,
    onAnswerQuestion: (String) -> Unit,
    onSimulateDemoVerified: () -> Unit,
    onSimulateRealMode: () -> Unit,
    onSimulateAmbiguous: () -> Unit,
    onSimulateRecovery: () -> Unit,
    onSimulateNoSignalSkip: () -> Unit,
    onSimulateConflictingSignal: () -> Unit,
    onSimulateSignalEntry: (String) -> Unit,
    onTestHeartbeat: () -> Unit,
    onSendChat: (String, Uri?) -> Unit,
    onClearChat: () -> Unit,
    onOpenFullScreenChat: () -> Unit,
    onStartVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onStopSpeaking: () -> Unit,
    onShowMessage: (String) -> Unit,
    setupChecklist: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    var chatDraft by remember { mutableStateOf("") }
    var attachedImageUri by remember { mutableStateOf<Uri?>(null) }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartVoice()
        else onShowMessage("মাইক্রোফোন অনুমতি ছাড়া ভয়েস চ্যাট চালু হবে না।")
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) attachedImageUri = uri
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Hero Status Banner
        item {
            AgentHeroCard(
                orchState = orchState,
                settings = settings,
                isAccessibilityConnected = isAccessibilityConnected
            )
        }

        // 1a. Live 5-Point System Setup & Health Checklist
        item {
            setupChecklist()
        }

        // 1b. Pro Cockpit Mini HUD Card
        item {
            val isFloatingRunning by com.example.core.service.FloatingCockpitController.isFloatingServiceRunning.collectAsStateWithLifecycle()
            com.example.ui.components.CockpitMiniHudCard(
                currentPair = orchState.currentPair,
                isDemoVerified = orchState.isDemoVerified,
                runStatus = orchState.runState.labelBn,
                isFloatingOverlayRunning = isFloatingRunning,
                onToggleOverlay = {
                    if (isFloatingRunning) {
                        com.example.core.service.FloatingCockpitController.stopOverlay(context)
                        onShowMessage("ফ্লোটিং মিনি HUD বন্ধ করা হয়েছে।")
                    } else {
                        com.example.core.service.FloatingCockpitController.startOverlay(context)
                        onShowMessage("স্ক্রিন ওভারলে চালু করা হয়েছে (অন্য অ্যাপের ওপর ভাসবে)।")
                    }
                },
                onCyclePair = { onCycleNextPair(false) },
                onKillSwitch = onKillSwitch
            )
        }

        // 2. Primary Controls: Start Monitor + GIANT Kill-Switch
        item {
            val strings = LocalAppStrings.current
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onStartAgent,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("start_agent_button"),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (orchState.runState == AgentRunState.RUNNING) strings.runningNow else strings.startNow,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onKillSwitch()
                    },
                    modifier = Modifier
                        .weight(1.2f)
                        .height(54.dp)
                        .testTag("kill_switch_button"),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Icon(Icons.Default.StopCircle, contentDescription = strings.emergencyStopLabel)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = strings.stopAllButton,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 3. Pending Uncertainty Question Banner ("Na Bujhle" rule)
        item {
            AnimatedVisibility(visible = orchState.pendingQuestion != null) {
                orchState.pendingQuestion?.let { q ->
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.HelpOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary
                                )
                                Text(
                                    text = "এজেন্ট থেমে আপনার উত্তর চাইছে",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = q.questionBn,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = q.contextBn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onAnswerQuestion("হ্যাঁ, আমি ডেমো মোড নিশ্চিত করেছি।") },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("question_confirm_demo"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    )
                                ) {
                                    Text("ডেমো নিশ্চিত")
                                }
                                OutlinedButton(
                                    onClick = { onAnswerQuestion("এখন থেমে থাকো, আমি দেখছি।") },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("question_stay_paused")
                                ) {
                                    Text("থেমে থাকো")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3b. Break Timer Banner when 12h cycle break is active
        item {
            AnimatedVisibility(visible = orchState.runState == AgentRunState.ON_BREAK) {
                val endsAt = orchState.breakEndsAtMs ?: 0L
                val remainingMin = ((endsAt - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L)
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text("বিরতি চলছে", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    "বাকি প্রায় $remainingMin মিনিট",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = onResumeFromBreak,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("resume_from_break_btn")
                        ) {
                            Text("এখনই চালু")
                        }
                    }
                }
            }
        }

        // 4. Active Open Demo Entry Card (Trade & Log Module)
        item {
            AnimatedVisibility(visible = orchState.openDemoTrade != null) {
                orchState.openDemoTrade?.let { trade ->
                    OpenDemoTradeCard(
                        trade = trade,
                        onSettle = onSettleOpenTrade
                    )
                }
            }
        }

        // 5. Live Metrics Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricBox(
                    label = "আজকের ট্রেড",
                    value = "${orchState.dailyTradesTaken}/${settings.dailyMaxTrades}",
                    valueColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    label = "স্কিপ পেয়ার",
                    value = "${orchState.totalSkippedSignals}",
                    valueColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    label = "টানা লস",
                    value = "${orchState.consecutiveLosses}/${settings.maxConsecutiveLosses}",
                    valueColor = if (orchState.consecutiveLosses > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    label = "রিকভারি",
                    value = "${orchState.recoveryAttempts}/3",
                    valueColor = if (orchState.recoveryAttempts >= 2) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 6. Analysis Module: Live Auto-Scan Radar & Pair Rotation
        item {
            SectionCard(
                title = "অ্যানালাইসিস ও অটো-স্ক্যান রাডার",
                icon = Icons.Default.Radar,
                trailing = {
                    StatusPill(
                        text = if (orchState.autoScanActive) "স্ক্যান চলছে" else "বিরত",
                        color = if (orchState.autoScanActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        containerColor = if (orchState.autoScanActive) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            ) {
                Text(
                    text = "যে পেয়ারে সিগন্যাল নেই সেখানে অপেক্ষা না করে স্বয়ংক্রিয়ভাবে পরের পেয়ারে ঘুরে স্ক্যান করে।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onToggleAutoScan,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("toggle_auto_scan_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (orchState.autoScanActive) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.background
                        )
                    ) {
                        Icon(
                            if (orchState.autoScanActive) Icons.Default.Pause else Icons.Default.Radar,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (orchState.autoScanActive) "স্ক্যান থামান" else "অটো-স্ক্যান শুরু")
                    }
                    OutlinedButton(
                        onClick = onScanLiveApexPulse,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("scan_live_apexpulse_btn")
                    ) {
                        Text("১ বার স্ক্যান")
                    }
                }

                // Scan interval selector
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "বিরতি:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    listOf(3, 5, 10).forEach { sec ->
                        FilterChip(
                            selected = orchState.scanIntervalSec == sec,
                            onClick = { onSetScanInterval(sec) },
                            label = { Text("$sec সে.") }
                        )
                    }
                }

                // Pair status grid
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    orchState.pairStatuses.forEach { ps ->
                        PairRadarChip(
                            status = ps,
                            isCurrent = ps.pair == orchState.currentPair
                        )
                    }
                }
            }
        }

        // 7. Control Module Quick Actions
        item {
            SectionCard(
                title = "কন্ট্রোল মডিউল (স্ক্রিন ও অ্যাপ)",
                icon = Icons.Default.OpenInBrowser,
                trailing = {
                    StatusPill(
                        text = if (isAccessibilityConnected) "সার্ভিস যুক্ত" else "অপেক্ষমান",
                        color = if (isAccessibilityConnected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                        containerColor = if (isAccessibilityConnected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer
                    )
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onOpenQuotexDemo,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_quotex_demo_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Quotex ডেমো", maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = onOpenApexPulse,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_apexpulse_btn")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ApexPulse", maxLines = 1)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onVerifyLiveScreen,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("verify_screen_btn")
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("স্ক্রিন যাচাই", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onCycleNextPair(false) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("next_pair_btn")
                    ) {
                        Icon(Icons.Default.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("পরের পেয়ার", maxLines = 1)
                    }
                }
            }
        }

        // 8. Safe Test Simulator Deck (Tests ALL 3 Modules end-to-end)
        if (settings.simulatorEnabled) {
            item {
                SectionCard(
                    title = "টেস্ট সিমুলেটর (৩টি মডিউল পরীক্ষা)",
                    icon = Icons.Default.Science,
                    trailing = {
                        StatusPill(
                            text = "SIM",
                            color = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            leadingDot = false
                        )
                    }
                ) {
                    Text(
                        text = "ডাউনলোড করার পর বাস্তব অ্যাপ ছাড়াই পুরো ফ্লো টেস্ট করুন — প্রতিটি এন্ট্রিতে 'SIM' ট্যাগ থাকবে।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SimChip("ডেমো স্ক্রিন ✓", Icons.Default.CheckCircle, MaterialTheme.colorScheme.secondary, onSimulateDemoVerified)
                        SimChip("রিয়েল মোড ব্লক!", Icons.Default.Dangerous, MaterialTheme.colorScheme.error, onSimulateRealMode)
                        SimChip("অস্পষ্ট স্ক্রিন ?", Icons.Default.Warning, MaterialTheme.colorScheme.tertiary, onSimulateAmbiguous)
                        SimChip("নো-সিগন্যাল স্কিপ", Icons.Default.SkipNext, MaterialTheme.colorScheme.primary, onSimulateNoSignalSkip)
                        SimChip("কনফ্লিক্ট UP+DOWN", Icons.Default.Warning, MaterialTheme.colorScheme.tertiary, onSimulateConflictingSignal)
                        SimChip("UP সিগন্যাল এন্ট্রি", Icons.AutoMirrored.Filled.TrendingUp, MaterialTheme.colorScheme.secondary) {
                            onSimulateSignalEntry("UP")
                        }
                        SimChip("DOWN সিগন্যাল এন্ট্রি", Icons.AutoMirrored.Filled.TrendingDown, MaterialTheme.colorScheme.error) {
                            onSimulateSignalEntry("DOWN")
                        }
                        SimChip("রিকভারি (১/৩)", Icons.Default.Refresh, MaterialTheme.colorScheme.primary, onSimulateRecovery)
                        SimChip("বেঁচে আছি অ্যালার্ট", Icons.Default.AutoAwesome, MaterialTheme.colorScheme.primary, onTestHeartbeat)
                    }
                }
            }
        }

        // 9. Embedded Help Me Bro AI Chat
        item {
            SectionCard(
                title = "Help Me Bro AI চ্যাট",
                icon = Icons.Default.AutoAwesome,
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onOpenFullScreenChat,
                            modifier = Modifier.testTag("open_fullscreen_chat_btn")
                        ) {
                            Icon(
                                Icons.Default.OpenInFull,
                                contentDescription = "পুরো স্ক্রিনে চ্যাট খুলুন",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (chatMessages.isNotEmpty()) {
                            IconButton(
                                onClick = onClearChat,
                                modifier = Modifier.testTag("clear_chat_button")
                            ) {
                                Icon(
                                    Icons.Default.DeleteSweep,
                                    contentDescription = "চ্যাট পরিষ্কার করুন",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            ) {
                Text(
                    text = "বাংলা বা ব্যাংলিশে লিখুন, অথবা 'Help Me Bro' লিখে ডাকুন। ছবি বা স্ক্রিনশট পাঠালেও এজেন্ট বুঝবে।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SuggestionChip(
                        onClick = { onSendChat("Help Me Bro", null) },
                        label = { Text("Help Me Bro ডাকুন") },
                        modifier = Modifier.testTag("wake_word_chip")
                    )
                    SuggestionChip(
                        onClick = { onSendChat("এখন এজেন্টের অবস্থা কী? কোনটা নিশ্চিত আর কোনটা অনুমান?", null) },
                        label = { Text("এজেন্ট অবস্থা বলো") }
                    )
                }

                if (chatMessages.isEmpty() && chatSendState is ChatSendState.Idle) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "এখনো কোনো কথোপকথন নেই। শুরু করতে 'Help Me Bro' লিখুন বা একটি চার্ট স্ক্রিনশট পাঠান।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        chatMessages.takeLast(12).forEach { msg ->
                            ChatBubble(message = msg)
                        }
                        when (chatSendState) {
                            is ChatSendState.Loading -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(4.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        "Help Me Bro ভাবছে...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            is ChatSendState.Streaming -> {
                                ChatBubble(
                                    message = ChatMessageEntity(
                                        role = "model",
                                        text = chatSendState.partialText
                                    )
                                )
                            }
                            is ChatSendState.Error -> {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = MaterialTheme.shapes.small,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = chatSendState.messageBn,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                            ChatSendState.Idle -> Unit
                        }
                    }
                }

                attachedImageUri?.let { uri ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AsyncImage(
                                model = uri,
                                contentDescription = "সংযুক্ত স্ক্রিনশট",
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Text(
                                text = "স্ক্রিনশট সংযুক্ত হয়েছে",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { attachedImageUri = null }) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "ছবি সরান",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Live voice status banner
                AnimatedVisibility(
                    visible = voiceUiState.status != VoiceStatus.IDLE || !voiceUiState.errorMessageBn.isNullOrBlank()
                ) {
                    val isListening = voiceUiState.status == VoiceStatus.LISTENING
                    val isSpeaking = voiceUiState.status == VoiceStatus.SPEAKING
                    val bannerColor = when {
                        isListening -> MaterialTheme.colorScheme.primary
                        isSpeaking -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.error
                    }
                    Surface(
                        color = bannerColor.copy(alpha = 0.14f),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isListening || isSpeaking) {
                                AnimatedVoiceWaveform(color = bannerColor, isActive = true)
                            } else {
                                Icon(
                                    imageVector = Icons.Default.MicOff,
                                    contentDescription = null,
                                    tint = bannerColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = when {
                                    isListening && voiceUiState.partialTranscript.isNotBlank() ->
                                        "শুনছি: \"${voiceUiState.partialTranscript}\""
                                    isListening -> "শুনছি... 'Help Me Bro' বা আপনার প্রশ্ন বলুন"
                                    isSpeaking -> "Help Me Bro উত্তর বলছে..."
                                    else -> voiceUiState.errorMessageBn.orEmpty()
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = bannerColor,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSpeaking) {
                                IconButton(onClick = onStopSpeaking) {
                                    Icon(Icons.Default.Close, contentDescription = "চুপ করুন", tint = bannerColor)
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.testTag("attach_image_button")
                    ) {
                        Icon(
                            Icons.Default.AddPhotoAlternate,
                            contentDescription = "স্ক্রিনশট বা ছবি যোগ করুন",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = {
                            if (voiceUiState.status == VoiceStatus.LISTENING) {
                                onStopVoice()
                            } else {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) onStartVoice()
                                else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        modifier = Modifier.testTag("voice_mic_button")
                    ) {
                        Icon(
                            imageVector = if (voiceUiState.status == VoiceStatus.LISTENING) {
                                Icons.Default.StopCircle
                            } else {
                                Icons.Default.Mic
                            },
                            contentDescription = if (voiceUiState.status == VoiceStatus.LISTENING) "শোনা থামান" else "মাইকে কথা বলুন",
                            tint = if (voiceUiState.status == VoiceStatus.LISTENING) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                    OutlinedTextField(
                        value = chatDraft,
                        onValueChange = { chatDraft = it },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_input_field"),
                        placeholder = {
                            Text(
                                "লিখুন বা মাইকে বলুন...",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        maxLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        )
                    )
                    IconButton(
                        onClick = {
                            val toSend = chatDraft
                            val img = attachedImageUri
                            if (toSend.isNotBlank() || img != null) {
                                chatDraft = ""
                                attachedImageUri = null
                                onSendChat(toSend, img)
                            }
                        },
                        enabled = (chatDraft.isNotBlank() || attachedImageUri != null) &&
                            chatSendState !is ChatSendState.Loading &&
                            chatSendState !is ChatSendState.Streaming,
                        modifier = Modifier.testTag("send_chat_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = "মেসেজ পাঠান",
                            tint = if (chatDraft.isNotBlank() || attachedImageUri != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun OpenDemoTradeCard(
    trade: PendingDemoTrade,
    onSettle: (DemoTradeOutcome, String) -> Unit
) {
    var nowMs by remember(trade.id) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(trade.id) {
        while (true) {
            delay(1000L)
            nowMs = System.currentTimeMillis()
        }
    }
    val remainingSec = ((trade.expiresAtMs - nowMs) / 1000L).coerceAtLeast(0L)
    val progress = ((nowMs - trade.openedAtMs).toFloat() / trade.expiryDurationMs.toFloat()).coerceIn(0f, 1f)
    val isUp = trade.direction == SignalDirection.UP
    val accent = if (isUp) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
    val bg = if (isUp) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer

    Surface(
        color = bg,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.5.dp, accent),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        if (isUp) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown,
                        contentDescription = null,
                        tint = accent
                    )
                    Text(
                        text = "চলমান ডেমো এন্ট্রি • ${trade.direction.labelBn}",
                        style = MaterialTheme.typography.titleSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                }
                CertaintyBadge(trade.certainty.code)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${trade.pair} @ ${trade.entryPrice}",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (remainingSec > 0) "${remainingSec}s বাকি" else "ফলাফল দিন",
                    style = MaterialTheme.typography.labelLarge,
                    color = accent
                )
            }

            LinearProgressIndicator(
                progress = { progress },
                color = accent,
                trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
            )

            Text(
                text = trade.reasonBn,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onSettle(DemoTradeOutcome.WIN, if (isUp) "1.08460" else "1.08320") },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("settle_demo_win"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    )
                ) {
                    Text("জয় (WIN)")
                }
                Button(
                    onClick = { onSettle(DemoTradeOutcome.LOSS, if (isUp) "1.08380" else "1.08415") },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("settle_demo_loss"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("হার (LOSS)")
                }
                OutlinedButton(
                    onClick = { onSettle(DemoTradeOutcome.SKIPPED, "") },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("ড্র")
                }
            }
        }
    }
}

@Composable
private fun PairRadarChip(
    status: PairScanStatus,
    isCurrent: Boolean
) {
    val tint = when (status.state) {
        PairScanState.SIGNAL_UP -> MaterialTheme.colorScheme.secondary
        PairScanState.SIGNAL_DOWN, PairScanState.CONFLICT_HALT -> MaterialTheme.colorScheme.error
        PairScanState.SCANNING -> MaterialTheme.colorScheme.primary
        PairScanState.NO_SIGNAL_SKIPPED -> MaterialTheme.colorScheme.tertiary
        PairScanState.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isCurrent) tint.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(if (isCurrent) 1.5.dp else 1.dp, if (isCurrent) tint else MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = status.pair,
                style = MaterialTheme.typography.labelMedium,
                color = if (isCurrent) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
            )
            Text(
                text = "${status.state.labelBn} (${status.scansCount})",
                style = MaterialTheme.typography.labelSmall,
                color = tint
            )
        }
    }
}

@Composable
private fun AgentHeroCard(
    orchState: OrchestratorState,
    settings: AgentSettingsEntity,
    isAccessibilityConnected: Boolean
) {
    val pulseTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "pulseAlpha"
    )

    val stateColor = when (orchState.runState) {
        AgentRunState.RUNNING -> MaterialTheme.colorScheme.secondary
        AgentRunState.ON_BREAK -> MaterialTheme.colorScheme.primary
        AgentRunState.HALTED_SAFETY, AgentRunState.KILLED -> MaterialTheme.colorScheme.error
        AgentRunState.HALTED_UNCERTAIN -> MaterialTheme.colorScheme.tertiary
        AgentRunState.IDLE -> MaterialTheme.colorScheme.primary
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        border = BorderStroke(1.dp, stateColor.copy(alpha = 0.45f)),
        color = MaterialTheme.colorScheme.surface
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            val customBackdrop = com.example.core.safety.AppSecurityManager.securityConfig.value.customCockpitThemePhotoUri
            if (customBackdrop.isNotBlank()) {
                AsyncImage(
                    model = customBackdrop,
                    contentDescription = "কাস্টম ককপিট থিম ফটো",
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(0.65f),
                    contentScale = ContentScale.Crop
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.hero_cockpit_bg),
                    contentDescription = null,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(0.65f),
                    contentScale = ContentScale.Crop
                )
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                                Color.Transparent
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val ownerPhoto = com.example.core.safety.AppSecurityManager.ownerProfile.value.photoUri
                        if (ownerPhoto.isNotBlank()) {
                            AsyncImage(
                                model = ownerPhoto,
                                contentDescription = "মালিক",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        com.example.ui.components.PulsingCockpitBeacon(
                            color = stateColor,
                            active = orchState.runState == AgentRunState.RUNNING,
                            sizeDp = 10
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "HELP ME BRO",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    val strings = LocalAppStrings.current
                    val isEn = strings.language == AgentLanguage.ENGLISH
                    StatusPill(
                        text = if (orchState.isDemoVerified) {
                            if (isEn) "Demo Verified ✓" else "ডেমো নিশ্চিত ✓"
                        } else {
                            if (isEn) "Verify Demo" else "ডেমো যাচাই বাকি"
                        },
                        color = if (orchState.isDemoVerified) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                        containerColor = if (orchState.isDemoVerified) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer
                    )
                }

                val strings = LocalAppStrings.current
                val isEn = strings.language == AgentLanguage.ENGLISH
                Text(
                    text = if (isEn) orchState.runState.name else orchState.runState.labelBn,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Text(
                    text = strings.heroSubtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        text = orchState.currentPair,
                        color = MaterialTheme.colorScheme.primary,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        leadingDot = false
                    )
                    CertaintyBadge(certaintyCode = orchState.lastCertainty.code)
                }

                Text(
                    text = orchState.lastReasonBn,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = if (isEn) {
                        "Salutation: ${settings.wakeWordSalutation} • Accessibility: ${if (isAccessibilityConnected) "ON" else "OFF"} • 3/3 Modules Ready"
                    } else {
                        "সম্বোধন: ${settings.wakeWordSalutation} • অ্যাক্সেসিবিলিটি: ${if (isAccessibilityConnected) "চালু" else "বন্ধ"} • ৩/৩ মডিউল সক্রিয়"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun SimChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = tint.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
        modifier = Modifier.height(48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = tint,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ChatBubble(message: ChatMessageEntity) {
    val isUser = message.role == "user"
    val timeText = remember(message.timestamp) {
        SimpleDateFormat("HH:mm", Locale.US).format(Date(message.timestamp))
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = if (isUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else if (message.isWakeWordReply) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            shape = RoundedCornerShape(
                topStart = 14.dp,
                topEnd = 14.dp,
                bottomStart = if (isUser) 14.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 14.dp
            ),
            border = BorderStroke(
                1.dp,
                if (isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                else MaterialTheme.colorScheme.outline
            )
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!message.imageUri.isNullOrBlank()) {
                    AsyncImage(
                        model = Uri.parse(message.imageUri),
                        contentDescription = "পাঠানো স্ক্রিনশট",
                        modifier = Modifier
                            .size(140.dp)
                            .clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Crop
                    )
                }
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = (if (isUser) "আপনি" else "Help Me Bro") + " • " + timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

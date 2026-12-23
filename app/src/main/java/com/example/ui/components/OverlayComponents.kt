package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.agent.ActionConfidenceOutcome
import com.example.core.agent.ActionConfidenceTracker
import com.example.core.agent.IntelligentRetryExecutor
import com.example.core.ai.AgentIdentityConfig
import com.example.core.ai.AgentLanguage
import com.example.core.overlay.AgentStatus
import com.example.core.overlay.OverlayAgentHub
import com.example.core.overlay.ScreenFinding
import com.example.core.overlay.SubAgentNode
import com.example.core.overlay.ThoughtLog
import com.example.ui.theme.CobaltPrimary
import com.example.ui.theme.DemoSafeGreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.KillSwitchCrimson
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.UncertainAmber

fun statusColorFor(status: AgentStatus): Color = when (status) {
    AgentStatus.IDLE -> CobaltPrimary
    AgentStatus.LISTENING -> CobaltPrimary
    AgentStatus.PROCESSING -> UncertainAmber
    AgentStatus.SPEAKING -> DemoSafeGreen
    AgentStatus.PAUSED -> Color(0xFF475569)
    AgentStatus.CRITICAL -> KillSwitchCrimson
}

@Composable
fun MainActivationOrb(
    status: AgentStatus,
    isShieldActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    val targetColor = if (isShieldActive) DemoSafeGreen else statusColorFor(status)
    val orbColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "orb_color"
    )
    val stateScale by animateFloatAsState(
        targetValue = when (status) {
            AgentStatus.PROCESSING, AgentStatus.SPEAKING -> 1.08f
            AgentStatus.LISTENING -> 1.05f
            else -> 1.0f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "orb_state_scale"
    )
    val infiniteTransition = rememberInfiniteTransition(label = "orb_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.93f,
        targetValue = if (status == AgentStatus.LISTENING || status == AgentStatus.SPEAKING || status == AgentStatus.PROCESSING) 1.15f else 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (status == AgentStatus.CRITICAL) 420 else 950),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_scale"
    )

    Box(
        modifier = modifier
            .size(62.dp)
            .scale(stateScale)
            .testTag("main_activation_orb"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .scale(pulseScale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            orbColor.copy(alpha = 0.48f),
                            orbColor.copy(alpha = 0.10f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(ObsidianSurface.copy(alpha = 0.98f))
                .border(2.dp, orbColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isShieldActive) Icons.Default.Shield else Icons.Default.GraphicEq,
                contentDescription = status.name,
                tint = orbColor,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

/**
 * Compact, high-contrast Floating Command Orb overlay when collapsed over other apps.
 * Stays unobtrusive while displaying live state + instant tap-to-expand and Crimson STOP pill.
 */
@Composable
fun FloatingCommandOrbOverlay(
    status: AgentStatus,
    isSensitiveAppBlocked: Boolean,
    onExpand: () -> Unit,
    onEmergencyStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val rimColor = if (isSensitiveAppBlocked) DemoSafeGreen else statusColorFor(status)

    Surface(
        color = ObsidianSurface.copy(alpha = 0.98f),
        shape = RoundedCornerShape(32.dp),
        border = BorderStroke(1.5.dp, rimColor),
        shadowElevation = 8.dp,
        tonalElevation = 4.dp,
        modifier = modifier
            .padding(6.dp)
            .testTag("floating_command_orb_collapsed")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = strings.orbTapToExpand,
                        onClick = onExpand
                    )
                    .testTag("floating_command_orb_button"),
                contentAlignment = Alignment.Center
            ) {
                MainActivationOrb(status = status, isShieldActive = isSensitiveAppBlocked)
            }

            Column(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onExpand)
                    .padding(end = 4.dp)
            ) {
                Text(
                    text = if (isSensitiveAppBlocked) "SHIELD" else status.name,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 11.sp,
                    color = rimColor
                )
                Text(
                    text = if (strings.language == AgentLanguage.ENGLISH) "Tap Orb" else "ট্যাপ করুন",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    color = TextPrimary
                )
            }

            Button(
                onClick = onEmergencyStop,
                contentPadding = PaddingValues(horizontal = 10.dp),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = KillSwitchCrimson,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("collapsed_orb_emergency_stop_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Stop,
                    contentDescription = strings.emergencyStopLabel,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = "STOP",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 11.sp
                )
            }
        }
    }
}

/**
 * Spring-animated container transitioning smoothly between the compact Floating Command Orb
 * and the expanded Live Interactive Dashboard Card.
 */
@Composable
fun SpringExpandableOverlayContainer(
    isExpanded: Boolean,
    status: AgentStatus,
    isSensitiveAppBlocked: Boolean,
    blockedPackageName: String,
    subAgents: List<SubAgentNode>,
    thoughtLogs: List<ThoughtLog>,
    latestFinding: ScreenFinding?,
    isPaused: Boolean,
    isListeningForCorrection: Boolean,
    savedRulesCount: Int,
    onExpand: () -> Unit,
    onCollapseToOrb: () -> Unit,
    onInspectNow: () -> Unit,
    onPauseWork: () -> Unit,
    onResumeWork: () -> Unit,
    onVoiceInterrupt: () -> Unit,
    onCorrectionFieldFocusChanged: (Boolean) -> Unit,
    onSubmitCorrection: (String) -> Unit,
    onEmergencyStop: () -> Unit,
    zonesCount: Int = 0,
    showZoneMarkers: Boolean = true,
    autoBargeInEnabled: Boolean = true,
    onToggleZoneMarkers: ((Boolean) -> Unit)? = null,
    onToggleAutoBargeIn: ((Boolean) -> Unit)? = null,
    onOpenDualCamera: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = isExpanded,
        transitionSpec = {
            (fadeIn(animationSpec = tween(180)) + scaleIn(
                initialScale = 0.88f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )).togetherWith(
                fadeOut(animationSpec = tween(140)) + scaleOut(targetScale = 0.90f)
            )
        },
        label = "orb_expand_spring",
        modifier = modifier
    ) { expanded ->
        if (!expanded) {
            FloatingCommandOrbOverlay(
                status = status,
                isSensitiveAppBlocked = isSensitiveAppBlocked,
                onExpand = onExpand,
                onEmergencyStop = onEmergencyStop
            )
        } else {
            OverlayDashboardCard(
                status = status,
                subAgents = subAgents,
                thoughtLogs = thoughtLogs,
                latestFinding = latestFinding,
                isPaused = isPaused,
                isListeningForCorrection = isListeningForCorrection,
                isSensitiveAppBlocked = isSensitiveAppBlocked,
                blockedPackageName = blockedPackageName,
                savedRulesCount = savedRulesCount,
                zonesCount = zonesCount,
                showZoneMarkers = showZoneMarkers,
                autoBargeInEnabled = autoBargeInEnabled,
                onToggleZoneMarkers = onToggleZoneMarkers,
                onToggleAutoBargeIn = onToggleAutoBargeIn,
                onOpenDualCamera = onOpenDualCamera,
                onInspectNow = onInspectNow,
                onPauseWork = onPauseWork,
                onResumeWork = onResumeWork,
                onVoiceInterrupt = onVoiceInterrupt,
                onCorrectionFieldFocusChanged = onCorrectionFieldFocusChanged,
                onSubmitCorrection = onSubmitCorrection,
                onMinimizeOverlay = onCollapseToOrb,
                onEmergencyStop = onEmergencyStop
            )
        }
    }
}

@Composable
fun SubAgentGraph(
    nodes: List<SubAgentNode>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sub_agent_graph"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        nodes.forEach { node ->
            val dotColor = statusColorFor(node.status)
            Surface(
                color = ObsidianSurfaceElevated,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = node.name,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = NeonCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = node.activeTask,
                                fontSize = 11.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = node.status.name,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = dotColor
                    )
                }
            }
        }
    }
}

@Composable
fun ThoughtLogList(
    logs: List<ThoughtLog>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("thought_log_list"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        logs.take(6).forEach { log ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = "[${log.formattedTime()}]",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = NeonCyan
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = log.thought,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun EmergencyStopButton(
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("emergency_stop_button"),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = KillSwitchCrimson,
            contentColor = Color.White
        )
    ) {
        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 13.sp
        )
    }
}

@Composable
fun OverlayDashboardCard(
    status: AgentStatus,
    subAgents: List<SubAgentNode>,
    thoughtLogs: List<ThoughtLog>,
    onMinimizeOverlay: (() -> Unit)?,
    onEmergencyStop: () -> Unit,
    latestFinding: ScreenFinding? = null,
    isPaused: Boolean = false,
    isListeningForCorrection: Boolean = false,
    isSensitiveAppBlocked: Boolean = false,
    blockedPackageName: String = "",
    savedRulesCount: Int = 0,
    onInspectNow: (() -> Unit)? = null,
    onPauseWork: (() -> Unit)? = null,
    onResumeWork: (() -> Unit)? = null,
    onVoiceInterrupt: (() -> Unit)? = null,
    onCorrectionFieldFocusChanged: ((Boolean) -> Unit)? = null,
    onSubmitCorrection: ((String) -> Unit)? = null,
    zonesCount: Int = 0,
    showZoneMarkers: Boolean = true,
    autoBargeInEnabled: Boolean = true,
    onToggleZoneMarkers: ((Boolean) -> Unit)? = null,
    onToggleAutoBargeIn: ((Boolean) -> Unit)? = null,
    onOpenDualCamera: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val isEn = strings.language == AgentLanguage.ENGLISH
    var correctionDraft by remember { mutableStateOf("") }
    val retryState by IntelligentRetryExecutor.state.collectAsStateWithLifecycle()
    val liveStep by OverlayAgentHub.liveStepProgress.collectAsStateWithLifecycle()
    val confidenceReports by ActionConfidenceTracker.entries.collectAsStateWithLifecycle()
    val latestConfidence = confidenceReports.firstOrNull()
    val statusText = if (isEn) status.labelEn else status.labelBn

    Surface(
        color = ObsidianSurface.copy(alpha = 0.99f),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.5.dp, if (isSensitiveAppBlocked) DemoSafeGreen else statusColorFor(status)),
        shadowElevation = 10.dp,
        tonalElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("overlay_dashboard_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header with MainActivationOrb + Active App / Rules Count
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    MainActivationOrb(status = status, isShieldActive = isSensitiveAppBlocked)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = AgentIdentityConfig.DISPLAY_NAME_EN,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary
                        )
                        Text(
                            text = statusText,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColorFor(status)
                        )
                        if (savedRulesCount > 0) {
                            Text(
                                text = if (isEn) "$savedRulesCount active rule(s)" else "$savedRulesCount টি সংশোধন সক্রিয়",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NeonCyan
                            )
                        }
                        if (latestConfidence != null) {
                            val badgeColor = when (latestConfidence.outcome) {
                                ActionConfidenceOutcome.SUCCESS -> MaterialTheme.colorScheme.secondary
                                ActionConfidenceOutcome.PARTIAL -> MaterialTheme.colorScheme.tertiary
                                ActionConfidenceOutcome.RETRY_NEEDED -> MaterialTheme.colorScheme.error
                                ActionConfidenceOutcome.BLOCKED -> MaterialTheme.colorScheme.primary
                            }
                            Text(
                                text = if (isEn) {
                                    "Last: ${latestConfidence.outcome.labelEn} • ${latestConfidence.confidencePercent}%"
                                } else {
                                    "সর্বশেষ: ${latestConfidence.outcome.labelBn} • ${latestConfidence.confidencePercent}%"
                                },
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = badgeColor,
                                modifier = Modifier.testTag("overlay_latest_confidence_badge")
                            )
                        }
                    }
                }
                if (onMinimizeOverlay != null) {
                    IconButton(
                        onClick = {
                            onCorrectionFieldFocusChanged?.invoke(false)
                            onMinimizeOverlay()
                        },
                        modifier = Modifier.testTag("minimize_overlay_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = strings.hideOverlayDashboard,
                            tint = TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Banking / Payment App Privacy Shield Banner
            if (isSensitiveAppBlocked) {
                Surface(
                    color = DemoSafeGreen.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DemoSafeGreen),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("overlay_banking_privacy_shield")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = DemoSafeGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.bankingShieldTitle,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = DemoSafeGreen
                            )
                            Text(
                                text = if (blockedPackageName.isNotBlank()) {
                                    "${strings.bankingShieldBody} ($blockedPackageName)"
                                } else strings.bankingShieldBody,
                                fontSize = 11.sp,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }

            // Instant Retry Progress & 3-Attempt Diagnostic Pause Card
            if (retryState.isRunning || retryState.lastDiagnosticAlert != null) {
                val diag = retryState.lastDiagnosticAlert
                Surface(
                    color = if (diag != null) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (diag != null) UncertainAmber else CobaltPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("overlay_retry_diagnostic_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (retryState.isRunning) {
                            Text(
                                text = if (isEn) {
                                    "Retrying ${retryState.actionName}: Attempt ${retryState.currentAttempt}/${retryState.maxAttempts}..."
                                } else {
                                    "${retryState.actionName}: চেষ্টা ${retryState.currentAttempt}/${retryState.maxAttempts} চলছে..."
                                },
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = CobaltPrimary
                            )
                        }
                        if (diag != null) {
                            Text(
                                text = diag.titleBn,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = UncertainAmber
                            )
                            Text(
                                text = diag.messageBn,
                                fontSize = 11.sp,
                                color = TextPrimary
                            )
                            Text(
                                text = diag.recoveryGuideBn,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }

            // Live Multi-Step Execution Banner (visible step-by-step display)
            liveStep?.let { step ->
                val accent = if (step.isWaitingApproval) UncertainAmber else CobaltPrimary
                Surface(
                    color = accent.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("overlay_live_step_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isEn) {
                                    "${step.title} • Step ${step.stepIndex}/${step.totalSteps}"
                                } else {
                                    "${step.title} • ধাপ ${step.stepIndex}/${step.totalSteps}"
                                },
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = accent
                            )
                            Text(
                                text = if (step.isWaitingApproval) {
                                    if (isEn) "APPROVAL" else "অনুমোদন"
                                } else {
                                    if (isEn) "RUNNING" else "চলছে"
                                },
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 10.sp,
                                color = accent
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (step.stepIndex.toFloat() / step.totalSteps.toFloat()).coerceIn(0f, 1f) },
                            color = accent,
                            trackColor = accent.copy(alpha = 0.18f),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = step.detail,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary
                        )
                    }
                }
            }

            // Live Findings Card
            Surface(
                color = ObsidianSurface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (latestFinding != null) statusColorFor(status).copy(alpha = 0.75f) else ObsidianBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("overlay_live_findings_card")
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = NeonCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = strings.liveFindingsTitle,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = NeonCyan
                            )
                        }
                        if (latestFinding != null) {
                            Text(
                                text = latestFinding.confidenceLabel,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = DemoSafeGreen
                            )
                        }
                    }

                    if (latestFinding != null) {
                        Text(
                            text = latestFinding.headline,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = latestFinding.details,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary.copy(alpha = 0.9f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (latestFinding.targetPackage.isNotBlank()) {
                            Text(
                                text = "${latestFinding.targetPackage} • ${latestFinding.captureMethod}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                color = NeonCyan.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Text(
                            text = strings.noFindingsHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Interactive Control Row: Inspect/Resume | PAUSE | Mic Interrupt
            if (onInspectNow != null || onPauseWork != null || onVoiceInterrupt != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (onInspectNow != null || onResumeWork != null) {
                        Button(
                            onClick = {
                                if (isPaused) onResumeWork?.invoke() else onInspectNow?.invoke()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier
                                .weight(1.2f)
                                .height(48.dp)
                                .testTag("overlay_inspect_or_resume_btn")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isPaused) strings.resumeAgentBtn else strings.inspectScreenBtn,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (onPauseWork != null) {
                        OutlinedButton(
                            onClick = onPauseWork,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier
                                .weight(0.85f)
                                .height(48.dp)
                                .testTag("overlay_pause_btn")
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = strings.pauseAgentBtn,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                    }

                    if (onVoiceInterrupt != null) {
                        Button(
                            onClick = onVoiceInterrupt,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isListeningForCorrection) UncertainAmber else ObsidianSurfaceElevated,
                                contentColor = if (isListeningForCorrection) Color.White else NeonCyan
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("overlay_mic_interrupt_btn")
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = strings.micInterruptBtn, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = strings.micInterruptBtn,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Multimodal Controls Row: Zone Markers | Auto Barge-In | Camera + Screen
            if (onToggleZoneMarkers != null || onToggleAutoBargeIn != null || onOpenDualCamera != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onToggleZoneMarkers != null) {
                        FilterChip(
                            selected = showZoneMarkers,
                            onClick = { onToggleZoneMarkers(!showZoneMarkers) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Layers,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = if (isEn) "Zones ($zonesCount)" else "জোন ($zonesCount)",
                                    fontSize = 10.sp,
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("overlay_toggle_zones_chip")
                        )
                    }
                    if (onToggleAutoBargeIn != null) {
                        FilterChip(
                            selected = autoBargeInEnabled,
                            onClick = { onToggleAutoBargeIn(!autoBargeInEnabled) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.GraphicEq,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = if (isEn) "Auto Barge" else "অটো বাধা",
                                    fontSize = 10.sp,
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("overlay_toggle_barge_in_chip")
                        )
                    }
                }
                if (onOpenDualCamera != null) {
                    OutlinedButton(
                        onClick = onOpenDualCamera,
                        border = BorderStroke(1.dp, CobaltPrimary),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("overlay_dual_camera_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = CobaltPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isEn) "Camera + Screen Dual Analysis" else "ক্যামেরা + স্ক্রিন একসাথে বিশ্লেষণ",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = CobaltPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Quick Correction Input Box + Apply & Re-Scan
            if (onSubmitCorrection != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = correctionDraft,
                        onValueChange = { correctionDraft = it },
                        placeholder = { Text(strings.quickCorrectionLabel, fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { focusState ->
                                onCorrectionFieldFocusChanged?.invoke(focusState.isFocused)
                            }
                            .testTag("overlay_quick_correction_input")
                    )
                    Button(
                        onClick = {
                            val text = correctionDraft.trim()
                            if (text.isNotEmpty()) {
                                onSubmitCorrection(text)
                                correctionDraft = ""
                                onCorrectionFieldFocusChanged?.invoke(false)
                            }
                        },
                        enabled = correctionDraft.isNotBlank(),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("overlay_apply_correction_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Send,
                            contentDescription = strings.applyCorrectionBtn,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = ObsidianBorder)

            // SubAgentGraph
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Hub, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = strings.subAgentsGraphTitle,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = NeonCyan
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 120.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(subAgents, key = { it.id }) { node ->
                    val dotColor = statusColorFor(node.status)
                    Surface(
                        color = ObsidianSurface,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ObsidianBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = node.name,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = NeonCyan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = node.activeTask,
                                        fontSize = 11.sp,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Text(
                                text = node.status.name,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = dotColor
                            )
                        }
                    }
                }
            }

            // ThoughtLogs
            Surface(
                color = ObsidianSurface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        text = strings.thoughtLogsTitle,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonCyan
                    )
                    Spacer(Modifier.height(4.dp))
                    ThoughtLogList(logs = thoughtLogs.take(3))
                }
            }

            // Emergency Kill-Switch Button
            EmergencyStopButton(
                onClick = onEmergencyStop,
                label = strings.emergencyStopLabel
            )
        }
    }
}

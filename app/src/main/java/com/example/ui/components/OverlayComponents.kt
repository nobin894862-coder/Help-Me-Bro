package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ai.AgentIdentityConfig
import com.example.core.ai.AgentLanguage
import com.example.core.overlay.AgentStatus
import com.example.core.overlay.ScreenFinding
import com.example.core.overlay.SubAgentNode
import com.example.core.overlay.ThoughtLog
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
    AgentStatus.IDLE -> Color(0xFF4DD0E1)
    AgentStatus.LISTENING -> NeonCyan
    AgentStatus.PROCESSING -> UncertainAmber
    AgentStatus.SPEAKING -> DemoSafeGreen
    AgentStatus.PAUSED -> Color(0xFF90A4AE)
    AgentStatus.CRITICAL -> KillSwitchCrimson
}

@Composable
fun MainActivationOrb(
    status: AgentStatus,
    modifier: Modifier = Modifier
) {
    val orbColor by animateColorAsState(
        targetValue = statusColorFor(status),
        label = "orb_color"
    )
    val infiniteTransition = rememberInfiniteTransition(label = "orb_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = if (status == AgentStatus.LISTENING || status == AgentStatus.SPEAKING) 1.14f else 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (status == AgentStatus.CRITICAL) 450 else 1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_scale"
    )

    Box(
        modifier = modifier
            .size(64.dp)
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
                            orbColor.copy(alpha = 0.45f),
                            orbColor.copy(alpha = 0.08f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(orbColor.copy(alpha = 0.22f))
                .border(2.dp, orbColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.GraphicEq,
                contentDescription = status.name,
                tint = orbColor,
                modifier = Modifier.size(20.dp)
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
            fontWeight = FontWeight.Bold,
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
    savedRulesCount: Int = 0,
    onInspectNow: (() -> Unit)? = null,
    onPauseWork: (() -> Unit)? = null,
    onResumeWork: (() -> Unit)? = null,
    onVoiceInterrupt: (() -> Unit)? = null,
    onCorrectionFieldFocusChanged: ((Boolean) -> Unit)? = null,
    onSubmitCorrection: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val isEn = strings.language == AgentLanguage.ENGLISH
    val statusText = if (isEn) status.labelEn else status.labelBn
    var correctionDraft by remember { mutableStateOf("") }

    Surface(
        color = ObsidianBg.copy(alpha = 0.95f),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.5.dp, statusColorFor(status)),
        tonalElevation = 8.dp,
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
                    MainActivationOrb(status = status)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = AgentIdentityConfig.DISPLAY_NAME_EN,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = statusText,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = statusColorFor(status)
                        )
                        if (savedRulesCount > 0) {
                            Text(
                                text = if (isEn) "$savedRulesCount active rule(s)" else "$savedRulesCount টি সংশোধন সক্রিয়",
                                fontSize = 10.sp,
                                color = NeonCyan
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
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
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
                    if (latestFinding != null) statusColorFor(status).copy(alpha = 0.7f) else ObsidianBorder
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
                                modifier = Modifier.size(15.dp)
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
                                fontWeight = FontWeight.Bold,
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
                            color = TextSecondary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (latestFinding.targetPackage.isNotBlank()) {
                            Text(
                                text = "${latestFinding.targetPackage} • ${latestFinding.captureMethod}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                color = NeonCyan.copy(alpha = 0.8f),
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
                                contentColor = if (isListeningForCorrection) Color.Black else NeonCyan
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
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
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
                    .heightIn(max = 125.dp),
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

package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.agent.ActionConfidenceEntry
import com.example.core.agent.ActionConfidenceOutcome
import com.example.core.agent.ActionConfidenceTracker
import com.example.core.agent.RoutineMacro
import com.example.core.agent.RoutineMacroManager
import com.example.core.ai.AgentLanguage
import com.example.core.overlay.CollaborativeInspectionCoordinator
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAppStrings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoutineAndConfidenceCard(
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isEn = LocalAppStrings.current.language == AgentLanguage.ENGLISH

    LaunchedEffect(Unit) {
        RoutineMacroManager.init(context)
        ActionConfidenceTracker.init(context)
    }

    val macros by RoutineMacroManager.macros.collectAsStateWithLifecycle()
    val reports by ActionConfidenceTracker.entries.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }

    val builtInMacros = remember(macros) { macros.filter { it.isBuiltIn } }
    val customMacros = remember(macros) { macros.filterNot { it.isBuiltIn } }

    SectionCard(
        title = if (isEn) "Voice Shortcuts & Confidence Report" else "ভয়েস শর্টকাট ও নির্ভরযোগ্যতা রিপোর্ট",
        icon = Icons.Default.Bolt,
        modifier = modifier.testTag("routine_and_confidence_card"),
        trailing = {
            TextButton(
                onClick = { showAddDialog = true },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("routine_add_toggle_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = if (isEn) "Add shortcut" else "নতুন শর্টকাট যোগ করুন",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (isEn) "Add" else "যোগ",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    ) {
        Text(
            text = if (isEn) {
                "Tap or say a shortcut phrase (e.g. \"Morning Briefing\"). Briefings pull real live tasks, expenses, and voice memos."
            } else {
                "নিচের বাটনে ট্যাপ করুন বা মুখে বলুন (যেমন: \"মর্নিং ব্রিফিং\")। রিপোর্টগুলো আপনার আসল কাজ, খরচ ও ভয়েস নোট থেকে তৈরি হয়।"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Built-in quick-run shortcut chips/buttons
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            builtInMacros.forEach { macro ->
                OutlinedButton(
                    onClick = {
                        CollaborativeInspectionCoordinator.runRoutineMacro(context, macro)
                        onShowMessage(
                            if (isEn) "Running ${macro.titleEn}..." else "${macro.titleBn} চালু হয়েছে..."
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("routine_run_${macro.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isEn) macro.titleEn else macro.titleBn,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        // User-saved custom shortcuts
        if (customMacros.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (isEn) "My Custom Shortcuts" else "আপনার কাস্টম শর্টকাট",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                customMacros.forEach { macro ->
                    CustomMacroRow(
                        macro = macro,
                        isEn = isEn,
                        onRun = {
                            CollaborativeInspectionCoordinator.runRoutineMacro(context, macro)
                            onShowMessage(
                                if (isEn) "Running ${macro.titleEn}..." else "${macro.titleBn} চালু হয়েছে..."
                            )
                        },
                        onDelete = {
                            RoutineMacroManager.deleteCustomMacro(context, macro.id)
                            onShowMessage(
                                if (isEn) "Shortcut deleted." else "শর্টকাট মুছে ফেলা হয়েছে।"
                            )
                        }
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        // Action Confidence Report section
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
                    imageVector = Icons.Default.VerifiedUser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isEn) "Recent Action Confidence" else "সাম্প্রতিক কাজের নির্ভরযোগ্যতা",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (reports.isNotEmpty()) {
                TextButton(
                    onClick = {
                        ActionConfidenceTracker.clearAll(context)
                        onShowMessage(
                            if (isEn) "Confidence reports cleared." else "রিপোর্ট লগ পরিষ্কার করা হয়েছে।"
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("clear_confidence_reports_btn")
                ) {
                    Text(
                        text = if (isEn) "Clear" else "মুছুন",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        if (reports.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("confidence_reports_empty_state")
            ) {
                Text(
                    text = if (isEn) {
                        "No actions logged yet. Run a shortcut, app launch, or screen inspection to see its confidence report."
                    } else {
                        "এখনো কোনো কাজের রিপোর্ট জমা হয়নি। যেকোনো শর্টকাট, অ্যাপ ওপেন বা স্ক্রিন বিশ্লেষণ চালালে এখানে ফলাফল দেখা যাবে।"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("confidence_reports_list")
            ) {
                reports.take(5).forEach { entry ->
                    ConfidenceReportRow(entry = entry, isEn = isEn)
                }
            }
        }
    }

    if (showAddDialog) {
        AddCustomRoutineDialog(
            isEn = isEn,
            onDismiss = { showAddDialog = false },
            onSave = { title, trigger, steps ->
                val added = RoutineMacroManager.addCustomChainMacro(
                    context = context,
                    title = title,
                    triggerPhrase = trigger,
                    rawSteps = steps
                )
                if (added != null) {
                    showAddDialog = false
                    onShowMessage(
                        if (isEn) {
                            "Saved ${added.resolvedSteps().size}-step shortcut: ${added.titleEn}"
                        } else {
                            "${added.resolvedSteps().size} ধাপের শর্টকাট সেভ হয়েছে: ${added.titleBn}"
                        }
                    )
                } else {
                    onShowMessage(
                        if (isEn) "Please fill in name, trigger & at least 1 step."
                        else "দয়া করে নাম, নির্দেশ শব্দ ও কমপক্ষে ১টি ধাপ পূরণ করুন।"
                    )
                }
            }
        )
    }
}

@Composable
private fun CustomMacroRow(
    macro: RoutineMacro,
    isEn: Boolean,
    onRun: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val stepCount = macro.resolvedSteps().size
                Text(
                    text = if (stepCount > 1) "${macro.titleBn} ($stepCount)" else macro.titleBn,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isEn) {
                        "Say \"${macro.triggerPhrase}\" → ${macro.commandSequence}"
                    } else {
                        "বলুন \"${macro.triggerPhrase}\" → ${macro.commandSequence}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onRun,
                modifier = Modifier.testTag("routine_run_${macro.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = if (isEn) "Run ${macro.titleEn}" else "${macro.titleBn} চালু করুন",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("routine_delete_${macro.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = if (isEn) "Delete ${macro.titleEn}" else "${macro.titleBn} মুছুন",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun ConfidenceReportRow(
    entry: ActionConfidenceEntry,
    isEn: Boolean
) {
    val (accent, container) = when (entry.outcome) {
        ActionConfidenceOutcome.SUCCESS -> MaterialTheme.colorScheme.secondary to MaterialTheme.colorScheme.secondaryContainer
        ActionConfidenceOutcome.PARTIAL -> MaterialTheme.colorScheme.tertiary to MaterialTheme.colorScheme.tertiaryContainer
        ActionConfidenceOutcome.RETRY_NEEDED -> MaterialTheme.colorScheme.error to MaterialTheme.colorScheme.errorContainer
        ActionConfidenceOutcome.BLOCKED -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
    }
    val timeLabel = remember(entry.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(entry.timestampMs))
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    StatusPill(
                        text = if (isEn) entry.outcome.labelEn else entry.outcome.labelBn,
                        color = accent,
                        containerColor = container,
                        leadingDot = false
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = entry.actionName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${entry.confidencePercent}% • $timeLabel",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            }
            LinearProgressIndicator(
                progress = { (entry.confidencePercent / 100f).coerceIn(0f, 1f) },
                color = accent,
                trackColor = accent.copy(alpha = 0.16f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
            )
            if (entry.summary.isNotBlank()) {
                Text(
                    text = entry.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AddCustomRoutineDialog(
    isEn: Boolean,
    onDismiss: () -> Unit,
    onSave: (title: String, trigger: String, steps: List<String>) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var trigger by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf(listOf("")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = if (isEn) "New Chain Voice Shortcut" else "নতুন চেইন ভয়েস শর্টকাট",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isEn) {
                        "Chain 1–5 ordered commands. Saved encrypted on device with secret redaction."
                    } else {
                        "একসাথে ১–৫টি ধাপ জুড়ে দিন। এনক্রিপ্টেড লোকাল স্টোরেজে নিরাপদে থাকবে।"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(if (isEn) "Shortcut Name" else "শর্টকাটের নাম") },
                    placeholder = { Text(if (isEn) "e.g. Morning Flow" else "যেমন: সকালের কাজ") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("routine_title_input")
                )
                OutlinedTextField(
                    value = trigger,
                    onValueChange = { trigger = it },
                    label = { Text(if (isEn) "Voice Trigger Phrase" else "মুখের নির্দেশ শব্দ") },
                    placeholder = { Text(if (isEn) "e.g. start my morning" else "যেমন: ফিড দেখাও") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("routine_trigger_input")
                )
                steps.forEachIndexed { idx, value ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OutlinedTextField(
                            value = value,
                            onValueChange = { next ->
                                steps = steps.toMutableList().also { it[idx] = next }
                            },
                            label = {
                                Text(if (isEn) "Step ${idx + 1}" else "ধাপ ${idx + 1}")
                            },
                            placeholder = {
                                Text(
                                    if (isEn) "e.g. Open Facebook" else "যেমন: ফেসবুক ওপেন করো"
                                )
                            },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("routine_command_input_$idx")
                        )
                        if (steps.size > 1) {
                            IconButton(
                                onClick = {
                                    steps = steps.toMutableList().also { it.removeAt(idx) }
                                },
                                modifier = Modifier.testTag("routine_remove_step_$idx")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = if (isEn) "Remove step" else "ধাপ মুছুন",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
                if (steps.size < 5) {
                    TextButton(
                        onClick = { steps = steps + "" },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("routine_add_step_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isEn) "Add Step (${steps.size}/5)" else "আরও ধাপ যোগ করুন (${steps.size}/5)")
                    }
                }
            }
        },
        confirmButton = {
            val validSteps = steps.map { it.trim() }.filter { it.isNotBlank() }
            Button(
                onClick = { onSave(title, trigger, validSteps) },
                enabled = title.isNotBlank() && trigger.isNotBlank() && validSteps.isNotEmpty(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("routine_save_btn")
            ) {
                Text(if (isEn) "Save" else "সেভ করুন")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("routine_cancel_btn")
            ) {
                Text(if (isEn) "Cancel" else "বাতিল")
            }
        }
    )
}

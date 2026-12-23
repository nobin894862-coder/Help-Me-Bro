package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AgentLanguage
import com.example.core.safety.HumanConsentGate
import com.example.data.local.CallScreeningEntity
import com.example.ui.ToolsViewModel
import com.example.ui.theme.LocalAppStrings

@Composable
fun CallScreeningScreen(
    toolsVm: ToolsViewModel,
    onNavigateBack: () -> Unit = {}
) {
    val calls by toolsVm.callRecords.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    val isEn = strings.language == AgentLanguage.ENGLISH
    var showAddDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_call_record_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = if (isEn) "Log Call Note" else "কল নোট যোগ করুন")
            }
        },
        modifier = Modifier.testTag("call_screening_screen")
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("call_screening_back_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = strings.backLabel,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Column {
                        Text(
                            text = if (isEn) "Voice & Call Guard" else "ভয়েস ও কল গার্ড",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = if (isEn) "Private call review notes (no call-log access)" else "নিরাপদ কল রিভিউ নোট (কল-লগ অনুমতি ছাড়া)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = if (isEn) "SAFE" else "সুরক্ষিত",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.PhoneInTalk,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = if (isEn) "OTP & Scam Keyword Guard Active" else "OTP ও স্ক্যাম কিওয়ার্ড গার্ড সক্রিয়",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isEn) {
                                "Log suspicious call notes here. Sensitive PINs/OTPs are auto-redacted and stored only in your local encrypted app database."
                            } else {
                                "সন্দেহজনক কলের নোট রাখুন — PIN/OTP স্বয়ংক্রিয়ভাবে মাস্ক হয়ে লোকাল ডেটাবেজে নিরাপদে সংরক্ষিত থাকবে।"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = if (isEn) "Saved Call Notes (${calls.size})" else "সংরক্ষিত কল নোট ও স্ক্রিনিং (${calls.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(Modifier.height(10.dp))

            if (calls.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.PhoneInTalk,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (isEn) "No call review notes yet" else "এখনো কোনো কল নোট সংরক্ষিত নেই",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isEn) "Tap + to log and classify a caller note privately." else "নতুন কলের তথ্য ও ঝুঁকি যাচাই করে সেভ করতে + বাটনে চাপুন।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    items(calls, key = { it.id }) { call ->
                        CallRecordCard(
                            call = call,
                            isEn = isEn,
                            onResolve = { toolsVm.resolveCallRecord(call.id) },
                            onDelete = {
                                HumanConsentGate.requestConsent(
                                    actionId = "delete_call_${call.id}",
                                    titleBn = "কল নোট মুছবেন?",
                                    titleEn = "Delete Call Note?",
                                    messageBn = "${call.callerName}-এর সংরক্ষিত নোট স্থায়ীভাবে মুছে ফেলা হবে।",
                                    messageEn = "Delete the saved call note for ${call.callerName}?",
                                    isDestructive = true
                                ) {
                                    toolsVm.deleteCallRecord(call.id)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddCallRecordDialog(
            isEn = isEn,
            onDismiss = { showAddDialog = false },
            onSave = { name, number, transcript, level, summary ->
                toolsVm.addCallRecord(name, number, transcript, level, summary)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun CallRecordCard(
    call: CallScreeningEntity,
    isEn: Boolean,
    onResolve: () -> Unit,
    onDelete: () -> Unit
) {
    val levelColor = when (call.intentLevel) {
        "GREEN" -> MaterialTheme.colorScheme.secondary
        "YELLOW" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, levelColor.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = CircleShape,
                        color = levelColor.copy(alpha = 0.14f),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = when (call.intentLevel) {
                                    "GREEN" -> Icons.Default.CheckCircle
                                    "YELLOW" -> Icons.Default.Warning
                                    else -> Icons.Default.Block
                                },
                                contentDescription = null,
                                tint = levelColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = call.callerName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (call.callerNumber.isNotBlank()) {
                            Text(
                                text = call.callerNumber,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = levelColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = call.intentLevel,
                        color = levelColor,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (call.transcript.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "\"${call.transcript}\"",
                    style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = (if (isEn) "Analysis: " else "বিশ্লেষণ: ") + call.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_call_${call.id}")
                ) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        contentDescription = if (isEn) "Delete" else "মুছুন",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
                if (!call.isResolved) {
                    FilledTonalButton(
                        onClick = onResolve,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("resolve_call_${call.id}")
                    ) {
                        Text(if (isEn) "Mark Reviewed" else "পর্যালোচনা সম্পন্ন")
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isEn) "Reviewed" else "সংরক্ষিত ও যাচাইকৃত",
                            color = MaterialTheme.colorScheme.secondary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddCallRecordDialog(
    isEn: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var transcript by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var selectedLevel by remember { mutableStateOf("AUTO") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEn) "Add Call Review Note" else "নতুন কল নোট যোগ করুন", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isEn) "Caller name" else "কলারের নাম") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("call_name_input")
                )
                OutlinedTextField(
                    value = number,
                    onValueChange = { number = it },
                    label = { Text(if (isEn) "Phone number" else "ফোন নম্বর") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("call_number_input")
                )
                OutlinedTextField(
                    value = transcript,
                    onValueChange = { transcript = it },
                    label = { Text(if (isEn) "What they said (PIN/OTP auto-redacted)" else "কলের বিবরণ (PIN/OTP মাস্ক হবে)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("call_transcript_input")
                )
                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text(if (isEn) "Optional note" else "অতিরিক্ত নোট (ঐচ্ছিক)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("AUTO", "GREEN", "YELLOW", "RED").forEach { lvl ->
                        FilterChip(
                            selected = selectedLevel == lvl,
                            onClick = { selectedLevel = lvl },
                            label = { Text(lvl, maxLines = 1) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val lvl = if (selectedLevel == "AUTO") "" else selectedLevel
                    onSave(name, number, transcript, lvl, summary)
                },
                enabled = name.isNotBlank() || number.isNotBlank() || transcript.isNotBlank(),
                modifier = Modifier.height(48.dp).testTag("save_call_record_btn")
            ) {
                Text(if (isEn) "Save" else "সংরক্ষণ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text(if (isEn) "Cancel" else "বাতিল")
            }
        }
    )
}

package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AgentLanguage
import com.example.core.safety.HumanConsentGate
import com.example.core.voice.VoiceStatus
import com.example.data.local.VoiceMemoEntity
import com.example.ui.ToolsViewModel
import com.example.ui.VoiceMemoAiState
import com.example.ui.theme.LocalAppStrings

@Composable
fun VoiceMemoScreen(
    toolsVm: ToolsViewModel,
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val memos by toolsVm.voiceMemos.collectAsStateWithLifecycle()
    val voiceUi by toolsVm.memoVoiceUiState.collectAsStateWithLifecycle()
    val draftTranscript by toolsVm.draftTranscript.collectAsStateWithLifecycle()
    val aiState by toolsVm.memoAiState.collectAsStateWithLifecycle()

    val strings = LocalAppStrings.current
    val isEn = strings.language == AgentLanguage.ENGLISH
    val isListening = voiceUi.status == VoiceStatus.LISTENING

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            toolsVm.startVoiceMemoRecording(strings.language)
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("voice_memo_screen"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            if (isListening) toolsVm.stopVoiceMemoRecording()
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("voice_memo_back_btn")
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
                            text = if (isEn) "Voice Memos & AI Summary" else "ভয়েস নোট ও AI সামারাইজার",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = if (isEn) "Live speech-to-text & AI to-do extractor" else "লাইভ ভয়েস থেকে AI সারাংশ ও টু-ডু তালিকা",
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
                        text = if (isEn) "AI READY" else "AI প্রস্তুত",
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (isListening) {
                                toolsVm.stopVoiceMemoRecording()
                            } else {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    toolsVm.startVoiceMemoRecording(strings.language)
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        },
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                            .testTag("voice_memo_mic_btn")
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = if (isListening) "Stop Recording" else "Start Recording",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Text(
                        text = when {
                            isListening -> if (isEn) "Listening... speak clearly" else "শুনছি... স্পষ্টভাবে কথা বলুন"
                            voiceUi.status == VoiceStatus.ERROR && !voiceUi.errorMessageBn.isNullOrBlank() -> voiceUi.errorMessageBn!!
                            else -> if (isEn) "Tap mic to record or type below" else "রেকর্ড করতে মাইকে চাপুন অথবা নিচে লিখুন"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (voiceUi.status == VoiceStatus.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )

                    if (voiceUi.partialTranscript.isNotBlank()) {
                        Text(
                            text = voiceUi.partialTranscript,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    OutlinedTextField(
                        value = draftTranscript,
                        onValueChange = toolsVm::updateDraftTranscript,
                        label = { Text(if (isEn) "Transcript / Note text" else "ট্রান্সক্রিপ্ট / নোটের লেখা") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voice_memo_transcript_input")
                    )

                    Button(
                        onClick = { toolsVm.summarizeAndSaveVoiceMemo(strings.language) },
                        enabled = aiState !is VoiceMemoAiState.Summarizing && draftTranscript.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("voice_memo_summarize_btn")
                    ) {
                        if (aiState is VoiceMemoAiState.Summarizing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (isEn) "Generating AI Summary..." else "AI সারাংশ তৈরি হচ্ছে...")
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isEn) "Summarize & Save" else "AI সারাংশ বানিয়ে সংরক্ষণ করুন")
                        }
                    }

                    when (val st = aiState) {
                        is VoiceMemoAiState.Error -> Text(
                            text = if (isEn) st.messageEn else st.messageBn,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        is VoiceMemoAiState.Saved -> Text(
                            text = if (isEn) "Saved: ${st.title}" else "সংরক্ষিত হয়েছে: ${st.title}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.SemiBold
                        )
                        else -> Unit
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = if (isEn) "Saved Memos (${memos.size})" else "সংরক্ষিত ভয়েস নোট ও সারাংশ (${memos.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(Modifier.height(8.dp))

            if (memos.isEmpty()) {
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
                            Icons.Default.Mic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (isEn) "No saved voice memos yet" else "এখনো কোনো ভয়েস নোট নেই",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isEn) "Record or type a note above to generate an AI summary." else "উপরে রেকর্ড করুন বা লিখে AI সারাংশ তৈরি করুন।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(memos, key = { it.id }) { memo ->
                        VoiceMemoCard(
                            memo = memo,
                            isEn = isEn,
                            onDelete = {
                                HumanConsentGate.requestConsent(
                                    actionId = "delete_memo_${memo.id}",
                                    titleBn = "ভয়েস নোট মুছবেন?",
                                    titleEn = "Delete Voice Memo?",
                                    messageBn = "'${memo.title}' স্থায়ীভাবে মুছে ফেলা হবে।",
                                    messageEn = "Permanently delete '${memo.title}'?",
                                    isDestructive = true
                                ) {
                                    toolsVm.deleteVoiceMemo(memo.id)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceMemoCard(
    memo: VoiceMemoEntity,
    isEn: Boolean,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = if (memo.isAiGenerated) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = memo.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_memo_${memo.id}")
                ) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        contentDescription = if (isEn) "Delete" else "মুছুন",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = (if (isEn) "Transcript: " else "ট্রান্সক্রিপ্ট: ") + "\"${memo.transcript}\"",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (isEn) "Summary:" else "সারাংশ:",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = memo.aiSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (memo.actionItems.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (isEn) "Action Items:" else "করণীয় তালিকা:",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = memo.actionItems,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

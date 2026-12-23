package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.example.core.agent.ScreenMemoryEntry
import com.example.core.agent.ScreenMemoryVault
import com.example.core.ai.AgentLanguage
import com.example.core.overlay.CollaborativeInspectionCoordinator
import com.example.core.preferences.AgentHaptics
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAppStrings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScreenMemoryAndTranslatorCard(
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isEn = LocalAppStrings.current.language == AgentLanguage.ENGLISH

    LaunchedEffect(Unit) {
        ScreenMemoryVault.init(context)
    }

    val allMemories by ScreenMemoryVault.entries.collectAsStateWithLifecycle()
    var searchDraft by remember { mutableStateOf("") }
    val filtered = remember(allMemories, searchDraft) {
        val q = searchDraft.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) allMemories else allMemories.filter {
            it.headline.lowercase(Locale.ROOT).contains(q) ||
                it.summary.lowercase(Locale.ROOT).contains(q) ||
                it.packageName.lowercase(Locale.ROOT).contains(q)
        }
    }

    SectionCard(
        title = if (isEn) "Bangla Translator & 7-Day Memory" else "বাংলা অনুবাদক ও ৭ দিনের স্ক্রিন মেমোরি",
        icon = Icons.Default.Translate,
        modifier = modifier.testTag("screen_memory_translator_card")
    ) {
        Text(
            text = if (isEn) {
                "Read any safe screen or notice aloud in Bangla. Banking/password screens are strictly excluded; notes auto-delete after 7 days."
            } else {
                "যেকোনো সাধারণ স্ক্রিন, নোটিশ বা বিল বাংলায় পড়ে শুনুন। ব্যাংক/পাসওয়ার্ড স্ক্রিন কখনোই সেভ হয় না এবং ৭ দিন পর সব নোট স্বয়ংক্রিয়ভাবে মুছে যায়।"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Button(
            onClick = {
                AgentHaptics.tap(context)
                CollaborativeInspectionCoordinator.translateAndReadCurrentScreen()
                onShowMessage(
                    if (isEn) "Translating active screen in Bangla..." else "বর্তমান স্ক্রিন বাংলায় অনুবাদ ও পড়া হচ্ছে..."
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("translate_active_screen_btn")
        ) {
            Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (isEn) "Translate & Read Screen in Bangla" else "স্ক্রিন বাংলায় অনুবাদ ও পড়ে শোনাও",
                fontWeight = FontWeight.Bold
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isEn) "Saved 7-Day Notes (${allMemories.size})" else "৭ দিনের এনক্রিপ্টেড মেমোরি (${allMemories.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            if (allMemories.isNotEmpty()) {
                TextButton(
                    onClick = {
                        ScreenMemoryVault.clearAll(context)
                        AgentHaptics.confirm(context)
                        onShowMessage(if (isEn) "Screen memory wiped." else "স্ক্রিন মেমোরি সম্পূর্ণ মুছে ফেলা হয়েছে।")
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("clear_screen_memory_btn")
                ) {
                    Text(
                        text = if (isEn) "Clear All" else "সব মুছুন",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        if (allMemories.isNotEmpty()) {
            OutlinedTextField(
                value = searchDraft,
                onValueChange = { searchDraft = it },
                placeholder = {
                    Text(if (isEn) "Search earlier screens..." else "আগে দেখা তথ্য খুঁজুন...")
                },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("screen_memory_search_input")
            )
        }

        if (filtered.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("screen_memory_empty_state")
            ) {
                Text(
                    text = if (isEn) {
                        "No saved memories yet. Say \"What did I see earlier?\" after scanning a screen or document."
                    } else {
                        "এখনো কোনো স্ক্রিন মেমোরি নেই। সাধারণ স্ক্রিন বা ডকুমেন্ট বিশ্লেষণ করলে এখানে ৭ দিনের জন্য নিরাপদে থাকবে।"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                filtered.take(5).forEach { entry ->
                    ScreenMemoryItemRow(
                        entry = entry,
                        isEn = isEn,
                        onDelete = {
                            ScreenMemoryVault.deleteEntry(context, entry.id)
                            AgentHaptics.tap(context)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ScreenMemoryItemRow(
    entry: ScreenMemoryEntry,
    isEn: Boolean,
    onDelete: () -> Unit
) {
    val dateLabel = remember(entry.timestampMs) {
        SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date(entry.timestampMs))
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        text = if (isEn) entry.source.labelEn else entry.source.labelBn,
                        color = MaterialTheme.colorScheme.primary,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        leadingDot = false
                    )
                    Text(
                        text = dateLabel,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = entry.headline,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_screen_memory_${entry.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = if (isEn) "Delete memory" else "মুছে ফেলুন",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

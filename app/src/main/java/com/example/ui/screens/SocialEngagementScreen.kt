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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AgentLanguage
import com.example.core.safety.HumanConsentGate
import com.example.data.local.SocialCommentEntity
import com.example.ui.ToolsViewModel
import com.example.ui.theme.LocalAppStrings

@Composable
fun SocialEngagementScreen(
    toolsVm: ToolsViewModel,
    onNavigateBack: () -> Unit = {}
) {
    val comments by toolsVm.socialComments.collectAsStateWithLifecycle()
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
                modifier = Modifier.testTag("add_social_draft_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = if (isEn) "Add Reply Draft" else "খসড়া যোগ করুন")
            }
        },
        modifier = Modifier.testTag("social_engagement_screen")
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
                        modifier = Modifier.testTag("social_back_btn")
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
                            text = if (isEn) "Social Engagement Queue" else "সোশ্যাল এনগেজমেন্ট অপারেটর",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = if (isEn) "Draft replies — explicit approval required" else "কমেন্ট খসড়া ও মানব অনুমোদন কিউ",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = if (isEn) "REVIEW" else "অনুমোদন",
                        color = MaterialTheme.colorScheme.tertiary,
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
                        Icons.Default.Share,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = if (isEn) "Zero-Trust Posting Policy" else "জিরো-ট্রাস্ট পোস্টিং নীতি",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isEn) {
                                "Automated posting is strictly disabled. Draft replies are stored locally and marked approved only after explicit confirmation."
                            } else {
                                "স্বয়ংক্রিয় পোস্ট করা সম্পূর্ণ বন্ধ। খসড়া রিপ্লাইগুলো লোকালি সংরক্ষিত থাকবে এবং আপনার স্পষ্ট অনুমোদনের পরেই অনুমোদিত হিসেবে চিহ্নিত হবে।"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = if (isEn) "Reply Queue (${comments.size})" else "অপেক্ষমাণ কমেন্ট ও খসড়া (${comments.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(Modifier.height(10.dp))

            if (comments.isEmpty()) {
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
                            Icons.Default.Share,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (isEn) "No comment drafts saved" else "এখনো কোনো কমেন্ট খসড়া নেই",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isEn) "Tap + to prepare a Facebook or Instagram reply draft." else "ফেসবুক বা ইনস্টাগ্রাম রিপ্লাই খসড়া রাখতে + বাটনে চাপুন।",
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
                    items(comments, key = { it.id }) { item ->
                        SocialCommentCard(
                            item = item,
                            isEn = isEn,
                            onApprove = {
                                HumanConsentGate.requestConsent(
                                    actionId = "approve_social_${item.id}",
                                    titleBn = "রিপ্লাই খসড়া অনুমোদন",
                                    titleEn = "Approve Reply Draft",
                                    messageBn = "${item.commenterName}-এর কমেন্টের রিপ্লাই খসড়াটি অনুমোদিত হিসেবে সংরক্ষণ করতে চান?",
                                    messageEn = "Mark the drafted reply for ${item.commenterName} as approved?",
                                    isDestructive = false
                                ) {
                                    toolsVm.approveSocialComment(item.id)
                                }
                            },
                            onDelete = {
                                HumanConsentGate.requestConsent(
                                    actionId = "delete_social_${item.id}",
                                    titleBn = "খসড়া মুছবেন?",
                                    titleEn = "Delete Draft?",
                                    messageBn = "${item.commenterName}-এর কমেন্ট খসড়া মুছে ফেলা হবে।",
                                    messageEn = "Delete the draft for ${item.commenterName}?",
                                    isDestructive = true
                                ) {
                                    toolsVm.deleteSocialComment(item.id)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddSocialDraftDialog(
            isEn = isEn,
            onDismiss = { showAddDialog = false },
            onSave = { platform, commenter, comment, reply1, reply2 ->
                toolsVm.addSocialCommentDraft(platform, commenter, comment, reply1, reply2)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun SocialCommentCard(
    item: SocialCommentEntity,
    isEn: Boolean,
    onApprove: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (item.platform == "FACEBOOK") Icons.Default.ThumbUp else Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${item.commenterName} (${item.platform})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "\"${item.commentText}\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = if (isEn) "Drafted Replies:" else "প্রস্তাবিত খসড়া উত্তর:",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(4.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = "1. ${item.draftedReplyPrimary}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(10.dp)
                )
            }
            if (item.draftedReplySecondary.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = "2. ${item.draftedReplySecondary}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_social_${item.id}")) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        contentDescription = if (isEn) "Delete" else "মুছুন",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
                if (!item.isApproved) {
                    Button(
                        onClick = onApprove,
                        modifier = Modifier.height(48.dp).testTag("approve_social_${item.id}")
                    ) {
                        Text(if (isEn) "Approve Draft" else "খসড়া অনুমোদন করুন")
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isEn) "Approved" else "অনুমোদিত",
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
private fun AddSocialDraftDialog(
    isEn: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit
) {
    var platform by remember { mutableStateOf("FACEBOOK") }
    var commenter by remember { mutableStateOf("") }
    var commentText by remember { mutableStateOf("") }
    var reply1 by remember { mutableStateOf("") }
    var reply2 by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEn) "New Reply Draft" else "নতুন রিপ্লাই খসড়া", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("FACEBOOK", "INSTAGRAM").forEach { p ->
                        FilterChip(
                            selected = platform == p,
                            onClick = { platform = p },
                            label = { Text(p) }
                        )
                    }
                }
                OutlinedTextField(
                    value = commenter,
                    onValueChange = { commenter = it },
                    label = { Text(if (isEn) "Commenter name" else "কমেন্টকারীর নাম") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = commentText,
                    onValueChange = { commentText = it },
                    label = { Text(if (isEn) "Comment text" else "কমেন্টের লেখা") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("social_comment_input")
                )
                OutlinedTextField(
                    value = reply1,
                    onValueChange = { reply1 = it },
                    label = { Text(if (isEn) "Draft reply 1" else "খসড়া রিপ্লাই ১") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("social_reply_input")
                )
                OutlinedTextField(
                    value = reply2,
                    onValueChange = { reply2 = it },
                    label = { Text(if (isEn) "Draft reply 2 (optional)" else "খসড়া রিপ্লাই ২ (ঐচ্ছিক)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(platform, commenter, commentText, reply1, reply2) },
                enabled = commentText.isNotBlank(),
                modifier = Modifier.height(48.dp).testTag("save_social_draft_btn")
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

package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.assistant.AssistantConfig
import com.example.core.assistant.DailyTaskEntity
import com.example.core.assistant.PostDraftOption
import com.example.ui.FacebookPostConfirmationGate
import com.example.ui.PostDraftUiState
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalAppStrings
import com.example.core.ai.AgentLanguage

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WriterDayScreen(
    config: AssistantConfig,
    pickedImageUri: Uri?,
    postDraftState: PostDraftUiState,
    selectedDraft: PostDraftOption?,
    dailyTasks: List<DailyTaskEntity>,
    eveningSummaryBn: String,
    onPickImage: (Uri?) -> Unit,
    onGenerateDrafts: (topic: String, platform: String) -> Unit,
    onSelectDraft: (PostDraftOption) -> Unit,
    onConfirmAndShare: (confirmPhrase: String, editedTitle: String, editedCaption: String, hashtags: List<String>, platform: String) -> Boolean,
    onCancelAndClearDraft: () -> Unit,
    onUpdateStylePreferences: (useBanglish: Boolean, shortStyle: Boolean, honestDirect: Boolean) -> Unit,
    onAddTask: (title: String, dueLabel: String) -> Unit,
    onToggleTask: (DailyTaskEntity) -> Unit,
    onDeleteTask: (DailyTaskEntity) -> Unit,
    onRefreshSummary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    var topicInput by remember { mutableStateOf("") }
    var selectedPlatform by remember { mutableStateOf("FACEBOOK") } // "FACEBOOK" or "INSTAGRAM"
    var editedTitle by remember { mutableStateOf("") }
    var editedCaption by remember { mutableStateOf("") }
    var showConfirmDialog by remember { mutableStateOf(false) }

    var newTaskTitle by remember { mutableStateOf("") }
    var newTaskTime by remember { mutableStateOf("") }

    LaunchedEffect(selectedDraft) {
        if (selectedDraft != null) {
            editedTitle = selectedDraft.title
            editedCaption = selectedDraft.caption
            selectedPlatform = selectedDraft.platform
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickImage(uri)
    }

    val strings = LocalAppStrings.current
    val isEn = strings.language == AgentLanguage.ENGLISH

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Privacy Notice (Cloud AI only used when generating drafts)
        item {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isEn) {
                        "Privacy: Only your topic, platform, and selected photo are sent to Gemini via Firebase AI Logic when you tap Generate Drafts. Private chats and OTPs are never sent."
                    } else {
                        "গোপনীয়তা তথ্য: আপনি 'খসড়া তৈরি করুন' চাপলে কেবল পোস্টের বিষয়, প্ল্যাটফর্ম ও আপনার বাছাই করা ছবি Firebase AI Logic-এর মাধ্যমে Gemini-তে পাঠানো হয়। আপনার কোনো ব্যক্তিগত চ্যাট বা OTP এখানে পাঠানো হয় না।"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // 2. Content Writer: Facebook & Instagram Flow
        item {
            SectionCard(
                title = strings.writerScreenTitle,
                icon = Icons.Default.EditNote
            ) {
                Text(
                    text = if (isEn) {
                        "Choose a platform, write a topic, and attach a photo. AI writes 3 honest drafts; nothing posts without '${FacebookPostConfirmationGate.REQUIRED_PHRASE}'."
                    } else {
                        "প্ল্যাটফর্ম বেছে নিন, বিষয় লিখুন ও ছবি যোগ করুন। AI ৩টি ভিন্ন কোণের সৎ খসড়া বানাবে; '${FacebookPostConfirmationGate.REQUIRED_PHRASE}' ছাড়া কিছু পোস্ট হবে না।"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Platform selection chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedPlatform == "FACEBOOK",
                        onClick = { selectedPlatform = "FACEBOOK" },
                        label = { Text("ফেসবুক (Post)") },
                        modifier = Modifier.testTag("platform_facebook_chip")
                    )
                    FilterChip(
                        selected = selectedPlatform == "INSTAGRAM",
                        onClick = { selectedPlatform = "INSTAGRAM" },
                        label = { Text("ইনস্টাগ্রাম (Reels / Feed)") },
                        modifier = Modifier.testTag("platform_instagram_chip")
                    )
                }

                OutlinedTextField(
                    value = topicInput,
                    onValueChange = { topicInput = it },
                    label = { Text(if (selectedPlatform == "INSTAGRAM") "রিলস বা পোস্টের বিষয়" else "ফেসবুক পোস্টের বিষয়") },
                    placeholder = { Text("যেমন: আজকে নতুন ককপিট আর্কিটেকচার সম্পন্ন করলাম") },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("post_topic_input")
                )

                if (pickedImageUri != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AsyncImage(
                                model = pickedImageUri,
                                contentDescription = "বাছাই করা ছবি",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Text(
                                text = "ছবি যুক্ত হয়েছে (জিরো-পারমিশন Photo Picker)।",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onPickImage(null) }) {
                                Icon(Icons.Default.Close, contentDescription = "ছবি সরান")
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("pick_post_image_btn")
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (pickedImageUri == null) "ছবি নিন" else "বদলান")
                    }

                    Button(
                        onClick = { onGenerateDrafts(topicInput, selectedPlatform) },
                        enabled = postDraftState !is PostDraftUiState.Loading,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("generate_post_drafts_btn")
                    ) {
                        if (postDraftState is PostDraftUiState.Loading) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("৩টি খসড়া বানান")
                    }
                }

                when (postDraftState) {
                    is PostDraftUiState.Error -> {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = postDraftState.messageBn,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    is PostDraftUiState.Ready -> {
                        val res = postDraftState.result
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "ছবি যাচাই (${res.platform}): ${res.overallImageCheckBn}",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }

                        res.options.forEach { option ->
                            val isSelected = selectedDraft?.id == option.id
                            Surface(
                                onClick = { onSelectDraft(option) },
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(
                                    if (isSelected) 2.dp else 1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = option.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (option.isRecommended) {
                                            StatusPill(
                                                text = "প্রস্তাবিত",
                                                color = MaterialTheme.colorScheme.secondary,
                                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                leadingDot = false
                                            )
                                        }
                                    }

                                    if (option.reelsHook.isNotBlank()) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.tertiaryContainer,
                                            shape = MaterialTheme.shapes.extraSmall
                                        ) {
                                            Text(
                                                text = "🎬 ৩-সেকেন্ড রিলস হুক: ${option.reelsHook}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.tertiary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    Text(option.caption, style = MaterialTheme.typography.bodySmall)

                                    if (option.hashtags.isNotEmpty()) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            option.hashtags.forEach { tag ->
                                                Text(
                                                    text = tag,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = "ছবির মিল: ${option.imageMatchScorePercent}% — ${option.imageMatchReasonBn}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (option.honestNoteBn.isNotBlank()) {
                                        Text(
                                            text = "সৎ মন্তব্য: ${option.honestNoteBn}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                }
                            }
                        }

                        if (selectedDraft != null) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "চূড়ান্ত খসড়া সম্পাদনা (${selectedDraft.platform})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (selectedDraft.hashtags.isNotEmpty()) {
                                    TextButton(
                                        onClick = {
                                            clipboardManager.setText(AnnotatedString(selectedDraft.hashtags.joinToString(" ")))
                                        }
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("হ্যাশট্যাগ কপি")
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = editedTitle,
                                onValueChange = { editedTitle = it },
                                label = { Text("শিরোনাম / হুক") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = editedCaption,
                                onValueChange = { editedCaption = it },
                                label = { Text("ক্যাপশন") },
                                minLines = 3,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        topicInput = ""
                                        editedTitle = ""
                                        editedCaption = ""
                                        onCancelAndClearDraft()
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("cancel_post_draft_btn")
                                ) {
                                    Text("না / বন্ধ করো")
                                }
                                Button(
                                    onClick = { showConfirmDialog = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("open_post_confirm_btn")
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("পোস্ট করার অনুমতি")
                                }
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }

        // 3. Combined Evening Summary (Trading + Message Guard + Tasks)
        item {
            SectionCard(
                title = "রাতের একীভূত সারাংশ",
                icon = Icons.Default.AutoAwesome,
                trailing = {
                    IconButton(onClick = onRefreshSummary) {
                        Icon(Icons.Default.Refresh, contentDescription = "হালনাগাদ")
                    }
                }
            ) {
                Text(
                    text = eveningSummaryBn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // 4. Daily Assistant Tasks (Room DB v2)
        item {
            SectionCard(
                title = "ডেইলি অ্যাসিস্ট্যান্ট (কাজের তালিকা)",
                icon = Icons.Default.TaskAlt
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newTaskTitle,
                        onValueChange = { newTaskTitle = it },
                        label = { Text("নতুন কাজ") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("daily_task_input")
                    )
                    OutlinedTextField(
                        value = newTaskTime,
                        onValueChange = { newTaskTime = it },
                        label = { Text("সময়") },
                        placeholder = { Text("২১:০০") },
                        singleLine = true,
                        modifier = Modifier.width(96.dp)
                    )
                }
                Button(
                    onClick = {
                        if (newTaskTitle.isNotBlank()) {
                            onAddTask(newTaskTitle, newTaskTime)
                            newTaskTitle = ""
                            newTaskTime = ""
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("add_daily_task_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("কাজ যোগ করুন")
                }

                if (dailyTasks.isEmpty()) {
                    Text(
                        text = "কোনো কাজ যোগ করা হয়নি।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    dailyTasks.forEach { task ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { onToggleTask(task) }) {
                                    Icon(
                                        imageVector = if (task.isCompleted) Icons.Default.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                        contentDescription = if (task.isCompleted) "সম্পন্ন" else "বাকি",
                                        tint = if (task.isCompleted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = task.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (task.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (task.dueTimeLabel.isNotBlank()) {
                                        Text(
                                            text = "সময়: ${task.dueTimeLabel}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                IconButton(onClick = { onDeleteTask(task) }) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "মুছুন",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Personality / Communication Style Profile
        item {
            SectionCard(
                title = "কথার ভাষা ও ভঙ্গি (প্রোফাইল)",
                icon = Icons.Default.Tune
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !config.useBanglishStyle,
                        onClick = { onUpdateStylePreferences(false, config.shortReplyStyle, config.honestDirectTone) },
                        label = { Text("বাংলা") }
                    )
                    FilterChip(
                        selected = config.useBanglishStyle,
                        onClick = { onUpdateStylePreferences(true, config.shortReplyStyle, config.honestDirectTone) },
                        label = { Text("Banglish") }
                    )
                    FilterChip(
                        selected = config.shortReplyStyle,
                        onClick = { onUpdateStylePreferences(config.useBanglishStyle, true, config.honestDirectTone) },
                        label = { Text("ছোট উত্তর") }
                    )
                    FilterChip(
                        selected = !config.shortReplyStyle,
                        onClick = { onUpdateStylePreferences(config.useBanglishStyle, false, config.honestDirectTone) },
                        label = { Text("বিস্তারিত") }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("সৎ ও সোজাসাপটা মতামত", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "অকারণ প্রশংসা না করে ভুল বা দুর্বলতা সরাসরি বলবে।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = config.honestDirectTone,
                        onCheckedChange = { onUpdateStylePreferences(config.useBanglishStyle, config.shortReplyStyle, it) }
                    )
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showConfirmDialog) {
        var confirmPhrase by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = { Text("চূড়ান্ত পোস্ট নিশ্চিতকরণ (${selectedDraft?.platform ?: selectedPlatform})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "পোস্ট করার জন্য নিচের ঘরে ঠিক '${FacebookPostConfirmationGate.REQUIRED_PHRASE}' লিখুন। বাতিল করতে 'না' বা 'বন্ধ করো' লিখুন।",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = confirmPhrase,
                        onValueChange = { confirmPhrase = it },
                        placeholder = { Text(FacebookPostConfirmationGate.REQUIRED_PHRASE) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("facebook_confirm_phrase_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val launched = onConfirmAndShare(
                            confirmPhrase,
                            editedTitle,
                            editedCaption,
                            selectedDraft?.hashtags.orEmpty(),
                            selectedDraft?.platform ?: selectedPlatform
                        )
                        if (launched || FacebookPostConfirmationGate.isCancelCommand(confirmPhrase)) {
                            showConfirmDialog = false
                            if (FacebookPostConfirmationGate.isCancelCommand(confirmPhrase)) {
                                topicInput = ""
                                editedTitle = ""
                                editedCaption = ""
                            }
                        }
                    },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("facebook_confirm_submit_btn")
                ) {
                    Text("নিশ্চিত করুন")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmDialog = false },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("ফিরে যান")
                }
            }
        )
    }
}

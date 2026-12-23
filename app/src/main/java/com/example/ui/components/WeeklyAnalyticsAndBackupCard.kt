package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.agent.ActionConfidenceTracker
import com.example.core.agent.WeeklyAnalyticsEngine
import com.example.core.ai.AgentLanguage
import com.example.core.preferences.AgentHaptics
import com.example.core.safety.EncryptedBackupManager
import com.example.data.local.ExpenseEntity
import com.example.data.local.HelpMeBroDatabase
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeeklyAnalyticsAndBackupCard(
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEn = LocalAppStrings.current.language == AgentLanguage.ENGLISH

    LaunchedEffect(Unit) {
        ActionConfidenceTracker.init(context)
    }

    val reports by ActionConfidenceTracker.entries.collectAsStateWithLifecycle()
    var expenses by remember { mutableStateOf<List<ExpenseEntity>>(emptyList()) }

    LaunchedEffect(reports.size) {
        expenses = withContext(Dispatchers.IO) {
            runCatching {
                HelpMeBroDatabase.getInstance(context).toolsDao().observeExpenses().first()
            }.getOrDefault(emptyList())
        }
    }

    val analytics = remember(reports, expenses) {
        WeeklyAnalyticsEngine.compute(reports, expenses)
    }

    var pendingPasswordMode by remember { mutableStateOf<String?>(null) } // "EXPORT" | "IMPORT"
    var pendingExportPassword by remember { mutableStateOf("") }
    var pendingImportEnvelope by remember { mutableStateOf<String?>(null) }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val pw = pendingExportPassword
        pendingExportPassword = ""
        if (uri == null || pw.length < EncryptedBackupManager.MIN_PASSWORD_LENGTH) return@rememberLauncherForActivityResult
        scope.launch {
            val res = EncryptedBackupManager.buildEncryptedBackup(context, pw)
            res.onSuccess { encryptedText ->
                val written = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { os ->
                            os.write(encryptedText.toByteArray(Charsets.UTF_8))
                        } != null
                    }.getOrDefault(false)
                }
                AgentHaptics.confirm(context)
                onShowMessage(
                    if (written) {
                        if (isEn) "Encrypted backup saved safely." else "পাসওয়ার্ড-লকড এনক্রিপ্টেড ব্যাকআপ সেভ হয়েছে।"
                    } else {
                        if (isEn) "Could not write backup file." else "ব্যাকআপ ফাইল লেখা যায়নি।"
                    }
                )
            }.onFailure {
                onShowMessage(if (isEn) "Backup encryption failed." else "ব্যাকআপ এনক্রিপ্ট করা যায়নি।")
            }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
            }
            if (content.isNullOrBlank()) {
                onShowMessage(if (isEn) "Selected backup file is empty." else "নির্বাচিত ব্যাকআপ ফাইলটি খালি।")
            } else {
                pendingImportEnvelope = content
                pendingPasswordMode = "IMPORT"
            }
        }
    }

    SectionCard(
        title = if (isEn) "7-Day Analytics & Encrypted Backup" else "সাপ্তাহিক চার্ট ও এনক্রিপ্টেড ব্যাকআপ",
        icon = Icons.Default.BarChart,
        modifier = modifier.testTag("weekly_analytics_backup_card")
    ) {
        // KPI Summary Grid (real stored data only)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricBox(
                label = if (isEn) "7d Actions" else "৭ দিনের কাজ",
                value = analytics.totalActions.toString(),
                valueColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            MetricBox(
                label = if (isEn) "Success" else "সাফল্যের হার",
                value = if (analytics.totalActions > 0) "${analytics.successRatePercent}%" else "—",
                valueColor = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f)
            )
            MetricBox(
                label = if (isEn) "7d Expense" else "৭ দিনের খরচ",
                value = "৳${analytics.totalExpenses.toInt()}",
                valueColor = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.weight(1f)
            )
        }

        // Native Compose Canvas 7-Day Activity Bar Chart
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("weekly_activity_bar_chart")
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (isEn) "Daily Actions (Total vs Successful)" else "দৈনিক কাজের গ্রাফ (মোট ও সফল)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val primaryColor = MaterialTheme.colorScheme.primary
                val successColor = MaterialTheme.colorScheme.secondary
                val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                val maxVal = (analytics.buckets.maxOfOrNull { it.totalActions } ?: 0).coerceAtLeast(1)

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(108.dp)
                ) {
                    val count = analytics.buckets.size.coerceAtLeast(1)
                    val slotW = size.width / count
                    val barW = slotW * 0.44f
                    val chartH = size.height - 8.dp.toPx()

                    analytics.buckets.forEachIndexed { idx, bucket ->
                        val cx = slotW * idx + slotW / 2f
                        val x = cx - barW / 2f
                        // Track background bar
                        drawRoundRect(
                            color = trackColor,
                            topLeft = Offset(x, 4.dp.toPx()),
                            size = Size(barW, chartH),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                        )
                        if (bucket.totalActions > 0) {
                            val totalH = (bucket.totalActions.toFloat() / maxVal) * chartH
                            drawRoundRect(
                                color = primaryColor.copy(alpha = 0.45f),
                                topLeft = Offset(x, 4.dp.toPx() + (chartH - totalH)),
                                size = Size(barW, totalH),
                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                            )
                            val okH = (bucket.successActions.toFloat() / maxVal) * chartH
                            if (okH > 0f) {
                                drawRoundRect(
                                    color = successColor,
                                    topLeft = Offset(x, 4.dp.toPx() + (chartH - okH)),
                                    size = Size(barW, okH),
                                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                )
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth()) {
                    analytics.buckets.forEach { bucket ->
                        Text(
                            text = bucket.dayLabel,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Outcome Breakdown Pills
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StatusPill(
                text = if (isEn) "Success: ${analytics.successCount}" else "সফল: ${analytics.successCount}",
                color = MaterialTheme.colorScheme.secondary,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                leadingDot = false
            )
            StatusPill(
                text = if (isEn) "Partial: ${analytics.partialCount}" else "আংশিক: ${analytics.partialCount}",
                color = MaterialTheme.colorScheme.tertiary,
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                leadingDot = false
            )
            StatusPill(
                text = if (isEn) "Retry: ${analytics.retryCount}" else "পুনরায়: ${analytics.retryCount}",
                color = MaterialTheme.colorScheme.error,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                leadingDot = false
            )
            StatusPill(
                text = if (isEn) "Blocked: ${analytics.blockedCount}" else "ব্লকড: ${analytics.blockedCount}",
                color = MaterialTheme.colorScheme.primary,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                leadingDot = false
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        // Password-Locked Encrypted Backup & Restore
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (isEn) "Password-Locked Backup (AES-256-GCM)" else "পাসওয়ার্ড-লকড এনক্রিপ্টেড ব্যাকআপ",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = if (isEn) {
                "Exports shortcuts, correction rules, theme & 7-day notes encrypted with your password. Never includes PIN hashes or API keys."
            } else {
                "আপনার কাস্টম শর্টকাট, সংশোধন নিয়ম, থিম ও ৭ দিনের মেমোরি পাসওয়ার্ড দিয়ে লক করে এক্সপোর্ট করুন। PIN বা API Key কখনোই ফাইলে যায় না।"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    AgentHaptics.tap(context)
                    pendingPasswordMode = "EXPORT"
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("export_encrypted_backup_btn")
            ) {
                Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isEn) "Export" else "ব্যাকআপ নিন", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = {
                    AgentHaptics.tap(context)
                    openBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("import_encrypted_backup_btn")
            ) {
                Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isEn) "Restore" else "রিস্টোর করুন", fontWeight = FontWeight.Bold)
            }
        }
    }

    pendingPasswordMode?.let { mode ->
        BackupPasswordDialog(
            isExport = mode == "EXPORT",
            isEn = isEn,
            onDismiss = {
                pendingPasswordMode = null
                pendingImportEnvelope = null
            },
            onConfirm = { password ->
                pendingPasswordMode = null
                if (mode == "EXPORT") {
                    pendingExportPassword = password
                    createBackupLauncher.launch("help_me_bro_backup.hmb.json")
                } else {
                    val envelope = pendingImportEnvelope.orEmpty()
                    pendingImportEnvelope = null
                    scope.launch {
                        val res = EncryptedBackupManager.restoreFromEncryptedBackup(context, envelope, password)
                        if (res.success) {
                            AgentHaptics.confirm(context)
                            onShowMessage(
                                if (isEn) {
                                    "Restored ${res.macrosImported} shortcuts, ${res.rulesImported} rules, ${res.memoriesImported} notes."
                                } else {
                                    "সফল! ${res.macrosImported}টি শর্টকাট, ${res.rulesImported}টি নিয়ম ও ${res.memoriesImported}টি নোট ফিরে এসেছে।"
                                }
                            )
                        } else {
                            AgentHaptics.alertStop(context)
                            onShowMessage(if (isEn) res.errorEn else res.errorBn)
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun BackupPasswordDialog(
    isExport: Boolean,
    isEn: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var showPw by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = if (isExport) {
                    if (isEn) "Set Backup Password" else "ব্যাকআপ পাসওয়ার্ড সেট করুন"
                } else {
                    if (isEn) "Enter Backup Password" else "ব্যাকআপ পাসওয়ার্ড দিন"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isEn) {
                        "Minimum ${EncryptedBackupManager.MIN_PASSWORD_LENGTH} characters. Protected with PBKDF2 + AES-256-GCM."
                    } else {
                        "কমপক্ষে ${EncryptedBackupManager.MIN_PASSWORD_LENGTH} অক্ষরের পাসওয়ার্ড দিন। ফাইলটি AES-256 এনক্রিপশনে সুরক্ষিত থাকবে।"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(if (isEn) "Password" else "পাসওয়ার্ড") },
                    singleLine = true,
                    visualTransformation = if (showPw) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPw = !showPw }) {
                            Icon(
                                imageVector = if (showPw) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "Toggle password"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_password_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(password) },
                enabled = password.length >= EncryptedBackupManager.MIN_PASSWORD_LENGTH,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("backup_password_confirm_btn")
            ) {
                Text(
                    if (isExport) (if (isEn) "Save Encrypted File" else "ফাইল সেভ করুন")
                    else (if (isEn) "Decrypt & Restore" else "আনলক ও রিস্টোর")
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isEn) "Cancel" else "বাতিল")
            }
        }
    )
}

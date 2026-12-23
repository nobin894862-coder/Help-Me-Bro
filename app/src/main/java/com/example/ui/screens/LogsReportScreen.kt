package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.OutlinedTextField
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.agent.IntelligentRetryExecutor
import com.example.core.stats.PerformanceSummary
import com.example.data.local.AgentLogEntity
import com.example.ui.ReportAiState
import com.example.ui.components.AccuracyTrendChart
import com.example.ui.components.CertaintyBadge
import com.example.ui.components.MetricBox
import com.example.ui.components.PairComparisonBars
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalAppStrings
import com.example.core.ai.AgentLanguage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class LogFilter(val labelBn: String, val labelEn: String) {
    ALL("সব লগ", "All"),
    TRADES("ডেমো ট্রেড", "Trades"),
    HALTS("হল্ট/সতর্কতা", "Halts"),
    RETRIES("রিট্রাই", "Retries"),
    ASSUMPTIONS("অনুমান", "Assumptions")
}

private data class TimelineEntry(
    val key: String,
    val timestamp: Long,
    val title: String,
    val detail: String,
    val module: String,
    val resultTag: String,
    val certainty: String,
    val isSimulated: Boolean,
    val isRetryDiagnostic: Boolean
)

@Composable
fun LogsReportScreen(
    logs: List<AgentLogEntity>,
    summary: PerformanceSummary,
    payoutPercent: Double,
    reportAiState: ReportAiState,
    onGenerateAiSummary: () -> Unit,
    onBuildCsv: () -> String,
    onBuildJson: () -> String,
    onClearLogs: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var activeFilter by remember { mutableStateOf(LogFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    val retryState by IntelligentRetryExecutor.state.collectAsStateWithLifecycle()

    val csvExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            writeTextToUri(context, uri, onBuildCsv(), onShowMessage, "CSV এক্সপোর্ট সম্পন্ন হয়েছে।")
        }
    }

    val jsonExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            writeTextToUri(context, uri, onBuildJson(), onShowMessage, "JSON এক্সপোর্ট সম্পন্ন হয়েছে।")
        }
    }

    val mergedTimeline = remember(logs, retryState.recentDiagnostics) {
        val logEntries = logs.map { log ->
            TimelineEntry(
                key = "log_${log.id}",
                timestamp = log.timestamp,
                title = buildString {
                    append(log.action)
                    if (log.pair.isNotBlank()) append(" • ${log.pair}")
                    if (log.entryPrice.isNotBlank()) append(" @ ${log.entryPrice}")
                },
                detail = log.reason,
                module = log.module,
                resultTag = log.result,
                certainty = log.certainty,
                isSimulated = log.isSimulated,
                isRetryDiagnostic = false
            )
        }
        val retryEntries = retryState.recentDiagnostics.mapIndexed { idx, alert ->
            TimelineEntry(
                key = "diag_${alert.timestampMs}_$idx",
                timestamp = alert.timestampMs,
                title = "${alert.actionName} (${alert.attemptsUsed}x)",
                detail = "${alert.messageBn} — ${alert.recoveryGuideBn}",
                module = alert.targetPackage.ifBlank { "Autonomous Retry" },
                resultTag = "HALTED",
                certainty = "CERTAIN",
                isSimulated = false,
                isRetryDiagnostic = true
            )
        }
        (logEntries + retryEntries).sortedByDescending { it.timestamp }
    }

    val filteredEntries = remember(mergedTimeline, activeFilter, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        mergedTimeline.filter { entry ->
            val matchesFilter = when (activeFilter) {
                LogFilter.ALL -> true
                LogFilter.TRADES -> entry.resultTag == "WIN" || entry.resultTag == "LOSS"
                LogFilter.HALTS -> entry.resultTag == "HALTED" || entry.resultTag == "RECOVERY"
                LogFilter.RETRIES -> entry.isRetryDiagnostic
                LogFilter.ASSUMPTIONS -> entry.certainty == "ASSUMPTION"
            }
            val matchesQuery = q.isEmpty() ||
                entry.title.lowercase(Locale.ROOT).contains(q) ||
                entry.detail.lowercase(Locale.ROOT).contains(q) ||
                entry.module.lowercase(Locale.ROOT).contains(q)
            matchesFilter && matchesQuery
        }
    }

    val strings = LocalAppStrings.current
    val isEn = strings.language == AgentLanguage.ENGLISH

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Daily Summary & Reliability Card
        item {
            SectionCard(
                title = strings.logsScreenTitle,
                icon = Icons.Default.Analytics,
                trailing = {
                    StatusPill(
                        text = if (summary.isSampleReliable) {
                            if (isEn) "300+ Reliable" else "৩০০+ নির্ভরযোগ্য"
                        } else {
                            if (isEn) "Low Sample" else "নমুনা কম"
                        },
                        color = if (summary.isSampleReliable) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                        containerColor = if (summary.isSampleReliable) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer
                    )
                }
            ) {
                // Reliability Warning Banner (< 300 trades)
                if (!summary.isSampleReliable) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "সতর্কতা: ৩০০ ট্রেডের আগে অ্যাকুরেসি ফলাফল পুরোপুরি নির্ভরযোগ্য নয় (আরও ${summary.tradesRemainingForReliability}টি ডেমো ট্রেড বাকি)।",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Hero stat row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricBox(
                        label = "অ্যাকুরেসি",
                        value = "${"%.1f".format(Locale.US, summary.accuracyPercent)}%",
                        valueColor = if (summary.accuracyPercent >= summary.breakEvenPercent && summary.totalTrades > 0) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.weight(1f)
                    )
                    MetricBox(
                        label = "ব্রেক-ইভেন (${"%.0f".format(Locale.US, payoutPercent)}%)",
                        value = "${"%.1f".format(Locale.US, summary.breakEvenPercent)}%",
                        valueColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricBox("সিগন্যাল", "${summary.totalSignals}", modifier = Modifier.weight(1f))
                    MetricBox("জয়", "${summary.wins}", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                    MetricBox("হার", "${summary.losses}", MaterialTheme.colorScheme.error, Modifier.weight(1f))
                    MetricBox("হল্ট", "${summary.haltedEvents}", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                }

                // 95% Wilson Confidence Interval Bar
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "৯৫% কনফিডেন্স ইন্টারভাল (Wilson)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (summary.totalTrades == 0) "ডেটা নেই"
                                else "${"%.1f".format(Locale.US, summary.ciLowPercent)}% – ${"%.1f".format(Locale.US, summary.ciHighPercent)}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        ConfidenceIntervalGauge(
                            lowPercent = summary.ciLowPercent,
                            highPercent = summary.ciHighPercent,
                            pointPercent = summary.accuracyPercent,
                            breakEvenPercent = summary.breakEvenPercent,
                            hasData = summary.totalTrades > 0
                        )
                        Text(
                            text = "হলুদ দাগ = ব্রেক-ইভেন • সায়ান বার = ৯৫% সম্ভাব্য সীমা",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Cumulative accuracy trend line chart
                AccuracyTrendChart(
                    logs = logs,
                    breakEvenPercent = summary.breakEvenPercent
                )

                // Per-pair visual comparison bars
                if (summary.pairBreakdown.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Text(
                        text = "পেয়ার-ভিত্তিক তুলনা (ব্রেক-ইভেন: ${"%.1f".format(Locale.US, summary.breakEvenPercent)}%)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    PairComparisonBars(
                        pairs = summary.pairBreakdown,
                        breakEvenPercent = summary.breakEvenPercent
                    )
                }

                // Export & Share buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { csvExporter.launch("help_me_bro_logs.csv") },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("export_csv_button")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("CSV সেভ", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { jsonExporter.launch("help_me_bro_report.json") },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("export_json_button")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("JSON সেভ", maxLines = 1)
                    }
                }

                OutlinedButton(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Help Me Bro — দৈনিক ডেমো রিপোর্ট (JSON)")
                            putExtra(Intent.EXTRA_TEXT, onBuildJson())
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "রিপোর্ট শেয়ার করুন"))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("share_report_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("রিপোর্ট শেয়ার করুন (JSON)")
                }

                Button(
                    onClick = onGenerateAiSummary,
                    enabled = reportAiState !is ReportAiState.Loading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("generate_ai_report_btn")
                ) {
                    if (reportAiState is ReportAiState.Loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("বাংলা সারাংশ তৈরি হচ্ছে...")
                    } else {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("AI দিয়ে বাংলা সারাংশ বানান")
                    }
                }

                when (reportAiState) {
                    is ReportAiState.Ready -> {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = reportAiState.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    is ReportAiState.Error -> {
                        Text(
                            text = reportAiState.messageBn,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    else -> Unit
                }
            }
        }

        // 2. Transparent Activity Timeline Header + Search + Filter Chips
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isEn) {
                                "Agent Activity Timeline (${filteredEntries.size})"
                            } else {
                                "এজেন্ট অ্যাক্টিভিটি টাইমলাইন (${filteredEntries.size})"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    if (logs.isNotEmpty()) {
                        IconButton(
                            onClick = onClearLogs,
                            modifier = Modifier.testTag("clear_logs_button")
                        ) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = if (isEn) "Clear Logs" else "লগ মুছুন",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            if (isEn) "Search app, decision, or reason..."
                            else "অ্যাপ, সিদ্ধান্ত বা কারণ খুঁজুন..."
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = if (isEn) "Clear" else "মুছুন")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("timeline_search_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LogFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = activeFilter == filter,
                            onClick = { activeFilter = filter },
                            label = { Text(if (isEn) filter.labelEn else filter.labelBn) }
                        )
                    }
                }
            }
        }

        // 3. Timeline Items or Friendly Empty State
        if (filteredEntries.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = if (isEn) "No matching timeline entries" else "কোনো মিলে যাওয়া লগ পাওয়া যায়নি",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isEn) {
                                "Start the agent, inspect a screen, or run a safe test to populate the timeline."
                            } else {
                                "ড্যাশবোর্ড থেকে এজেন্ট চালু করুন অথবা স্ক্রিন বিশ্লেষণ করে টাইমলাইন দেখুন।"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filteredEntries, key = { it.key }) { entry ->
                TimelineEntryCard(entry = entry, isEn = isEn)
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun ConfidenceIntervalGauge(
    lowPercent: Double,
    highPercent: Double,
    pointPercent: Double,
    breakEvenPercent: Double,
    hasData: Boolean
) {
    val trackColor = MaterialTheme.colorScheme.outline
    val ciColor = MaterialTheme.colorScheme.primary
    val pointColor = MaterialTheme.colorScheme.secondary
    val breakEvenColor = MaterialTheme.colorScheme.tertiary

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
    ) {
        val midY = size.height / 2f
        val pad = 8.dp.toPx()
        val usable = size.width - pad * 2f

        // Background track (0..100%)
        drawLine(
            color = trackColor,
            start = Offset(pad, midY),
            end = Offset(size.width - pad, midY),
            strokeWidth = 6.dp.toPx(),
            cap = StrokeCap.Round
        )

        if (hasData) {
            val lowX = pad + usable * (lowPercent.toFloat() / 100f).coerceIn(0f, 1f)
            val highX = pad + usable * (highPercent.toFloat() / 100f).coerceIn(0f, 1f)
            drawLine(
                color = ciColor.copy(alpha = 0.85f),
                start = Offset(lowX, midY),
                end = Offset(highX, midY),
                strokeWidth = 8.dp.toPx(),
                cap = StrokeCap.Round
            )
            val pointX = pad + usable * (pointPercent.toFloat() / 100f).coerceIn(0f, 1f)
            drawCircle(
                color = pointColor,
                radius = 6.dp.toPx(),
                center = Offset(pointX, midY)
            )
        }

        val beX = pad + usable * (breakEvenPercent.toFloat() / 100f).coerceIn(0f, 1f)
        drawLine(
            color = breakEvenColor,
            start = Offset(beX, 2.dp.toPx()),
            end = Offset(beX, size.height - 2.dp.toPx()),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun TimelineEntryCard(entry: TimelineEntry, isEn: Boolean) {
    val timeText = remember(entry.timestamp) {
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(entry.timestamp))
    }
    val resultColor = when (entry.resultTag) {
        "WIN", "VERIFIED" -> MaterialTheme.colorScheme.secondary
        "LOSS", "HALTED" -> MaterialTheme.colorScheme.error
        "RECOVERY" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    val resultBg = when (entry.resultTag) {
        "WIN", "VERIFIED" -> MaterialTheme.colorScheme.secondaryContainer
        "LOSS", "HALTED" -> MaterialTheme.colorScheme.errorContainer
        "RECOVERY" -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, if (entry.isRetryDiagnostic) MaterialTheme.colorScheme.error.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(entry.resultTag, resultColor, resultBg, leadingDot = false)
                    CertaintyBadge(entry.certainty)
                    if (entry.isRetryDiagnostic) {
                        StatusPill(
                            if (isEn) "RETRY" else "রিট্রাই",
                            MaterialTheme.colorScheme.error,
                            MaterialTheme.colorScheme.errorContainer,
                            leadingDot = false
                        )
                    } else if (entry.isSimulated) {
                        StatusPill(
                            "SIM",
                            MaterialTheme.colorScheme.onSurfaceVariant,
                            MaterialTheme.colorScheme.surfaceVariant,
                            leadingDot = false
                        )
                    }
                }
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )

            Text(
                text = entry.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = (if (isEn) "Source: " else "মডিউল/অ্যাপ: ") + entry.module,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
            )
        }
    }
}

private fun writeTextToUri(
    context: Context,
    uri: Uri,
    content: String,
    onShowMessage: (String) -> Unit,
    successMessage: String
) {
    try {
        context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(content.toByteArray(Charsets.UTF_8))
        }
        onShowMessage(successMessage)
    } catch (e: Exception) {
        onShowMessage("এক্সপোর্ট ব্যর্থ: ${e.localizedMessage ?: "ফাইল লেখা যায়নি"}")
    }
}

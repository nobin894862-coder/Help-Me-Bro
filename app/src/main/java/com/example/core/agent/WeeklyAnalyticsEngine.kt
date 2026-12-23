package com.example.core.agent

import com.example.data.local.ExpenseEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DailyAnalyticsBucket(
    val dayKey: String,
    val dayLabel: String,
    val totalActions: Int,
    val successActions: Int,
    val avgConfidence: Int,
    val expenseTotal: Double
)

data class WeeklyAnalyticsSnapshot(
    val buckets: List<DailyAnalyticsBucket>,
    val totalActions: Int,
    val successCount: Int,
    val partialCount: Int,
    val retryCount: Int,
    val blockedCount: Int,
    val successRatePercent: Int,
    val avgConfidencePercent: Int,
    val totalExpenses: Double
)

/**
 * Pure aggregator building real 7-day analytics from ActionConfidenceEntry records
 * and Room ExpenseEntity rows. Never injects mock or placeholder data.
 */
object WeeklyAnalyticsEngine {

    fun compute(
        reports: List<ActionConfidenceEntry>,
        expenses: List<ExpenseEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): WeeklyAnalyticsSnapshot {
        val dayKeyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayLabelFmt = SimpleDateFormat("EEE", Locale.getDefault())

        // Build chronological 7-day keys (oldest -> today)
        val orderedDays = (6 downTo 0).map { offset ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.DAY_OF_YEAR, -offset)
            }
            dayKeyFmt.format(Date(cal.timeInMillis)) to dayLabelFmt.format(Date(cal.timeInMillis)).take(3)
        }
        val validKeys = orderedDays.map { it.first }.toSet()

        val reportsInWindow = reports.filter { dayKeyFmt.format(Date(it.timestampMs)) in validKeys }
        val expensesInWindow = expenses.filter { dayKeyFmt.format(Date(it.timestamp)) in validKeys }

        val reportsByDay = reportsInWindow.groupBy { dayKeyFmt.format(Date(it.timestampMs)) }
        val expensesByDay = expensesInWindow.groupBy { dayKeyFmt.format(Date(it.timestamp)) }

        val buckets = orderedDays.map { (key, label) ->
            val dayReports = reportsByDay[key].orEmpty()
            val dayExpenses = expensesByDay[key].orEmpty()
            val avgConf = if (dayReports.isNotEmpty()) {
                dayReports.map { it.confidencePercent }.average().toInt()
            } else {
                0
            }
            DailyAnalyticsBucket(
                dayKey = key,
                dayLabel = label,
                totalActions = dayReports.size,
                successActions = dayReports.count { it.outcome == ActionConfidenceOutcome.SUCCESS },
                avgConfidence = avgConf,
                expenseTotal = dayExpenses.sumOf { it.amount }
            )
        }

        val successCount = reportsInWindow.count { it.outcome == ActionConfidenceOutcome.SUCCESS }
        val partialCount = reportsInWindow.count { it.outcome == ActionConfidenceOutcome.PARTIAL }
        val retryCount = reportsInWindow.count { it.outcome == ActionConfidenceOutcome.RETRY_NEEDED }
        val blockedCount = reportsInWindow.count { it.outcome == ActionConfidenceOutcome.BLOCKED }
        val total = reportsInWindow.size
        val rate = if (total > 0) ((successCount * 100f) / total).toInt().coerceIn(0, 100) else 0
        val avgConf = if (total > 0) reportsInWindow.map { it.confidencePercent }.average().toInt().coerceIn(0, 100) else 0

        return WeeklyAnalyticsSnapshot(
            buckets = buckets,
            totalActions = total,
            successCount = successCount,
            partialCount = partialCount,
            retryCount = retryCount,
            blockedCount = blockedCount,
            successRatePercent = rate,
            avgConfidencePercent = avgConf,
            totalExpenses = expensesInWindow.sumOf { it.amount }
        )
    }
}

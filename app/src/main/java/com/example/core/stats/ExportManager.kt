package com.example.core.stats

import com.example.core.safety.SecretRedactor
import com.example.data.local.AgentLogEntity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExportManager {

    private val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)

    fun toCsv(logs: List<AgentLogEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("id,timestamp,module,action,pair,signal,entry_price,result,certainty,simulated,reason")
        for (log in logs) {
            sb.append(log.id).append(',')
            sb.append(escapeCsv(isoFormat.format(Date(log.timestamp)))).append(',')
            sb.append(escapeCsv(SecretRedactor.redact(log.module))).append(',')
            sb.append(escapeCsv(SecretRedactor.redact(log.action))).append(',')
            sb.append(escapeCsv(log.pair)).append(',')
            sb.append(escapeCsv(log.signalDirection)).append(',')
            sb.append(escapeCsv(log.entryPrice)).append(',')
            sb.append(escapeCsv(log.result)).append(',')
            sb.append(escapeCsv(log.certainty)).append(',')
            sb.append(log.isSimulated).append(',')
            sb.append(escapeCsv(SecretRedactor.redact(log.reason)))
            sb.appendLine()
        }
        return sb.toString()
    }

    fun toJson(logs: List<AgentLogEntity>, summary: PerformanceSummary): String {
        val root = JSONObject()
        val summaryObj = JSONObject().apply {
            put("totalSignals", summary.totalSignals)
            put("totalTrades", summary.totalTrades)
            put("wins", summary.wins)
            put("losses", summary.losses)
            put("skippedSignals", summary.skippedSignals)
            put("haltedEvents", summary.haltedEvents)
            put("accuracyPercent", summary.accuracyPercent)
            put("breakEvenPercent", summary.breakEvenPercent)
            put("confidenceInterval95Low", summary.ciLowPercent)
            put("confidenceInterval95High", summary.ciHighPercent)
            put("isSampleReliable300", summary.isSampleReliable)
        }
        root.put("summary", summaryObj)

        val logsArray = JSONArray()
        for (log in logs) {
            logsArray.put(
                JSONObject().apply {
                    put("id", log.id)
                    put("timestamp", isoFormat.format(Date(log.timestamp)))
                    put("module", SecretRedactor.redact(log.module))
                    put("action", SecretRedactor.redact(log.action))
                    put("pair", log.pair)
                    put("signalDirection", log.signalDirection)
                    put("entryPrice", log.entryPrice)
                    put("result", log.result)
                    put("certainty", log.certainty)
                    put("isSimulated", log.isSimulated)
                    put("reason", SecretRedactor.redact(log.reason))
                }
            )
        }
        root.put("logs", logsArray)
        return root.toString(2)
    }

    private fun escapeCsv(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}

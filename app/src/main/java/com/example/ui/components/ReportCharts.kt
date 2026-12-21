package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.core.stats.PairPerformance
import com.example.data.local.AgentLogEntity
import java.util.Locale

/**
 * Animated neon voice equalizer waveform displayed while listening or speaking.
 */
@Composable
fun AnimatedVoiceWaveform(
    color: Color,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "voiceWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "wavePhase"
    )
    val bars = 7
    val baseHeights = listOf(0.32f, 0.72f, 0.50f, 0.96f, 0.58f, 0.80f, 0.36f)

    Canvas(
        modifier = modifier
            .width(56.dp)
            .height(22.dp)
    ) {
        val gap = 4.dp.toPx()
        val barWidth = (size.width - gap * (bars - 1)) / bars
        for (i in 0 until bars) {
            val waveOffset = if (i % 2 == 0) phase else 1f - phase
            val ratio = if (isActive) {
                (baseHeights[i] * (0.45f + 0.55f * waveOffset)).coerceIn(0.18f, 1f)
            } else {
                0.2f
            }
            val barHeight = size.height * ratio
            val top = (size.height - barHeight) / 2f
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barWidth + gap), top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

/**
 * Plots cumulative Demo win-rate trend across settled trades with dashed break-even line.
 */
@Composable
fun AccuracyTrendChart(
    logs: List<AgentLogEntity>,
    breakEvenPercent: Double,
    modifier: Modifier = Modifier
) {
    val curvePoints = remember(logs) {
        val trades = logs
            .filter { it.result == "WIN" || it.result == "LOSS" }
            .sortedBy { it.timestamp }
        if (trades.isEmpty()) return@remember emptyList<Float>()
        var wins = 0
        trades.mapIndexed { idx, entry ->
            if (entry.result == "WIN") wins++
            (wins.toFloat() / (idx + 1).toFloat()) * 100f
        }
    }

    val cyan = MaterialTheme.colorScheme.primary
    val green = MaterialTheme.colorScheme.secondary
    val amber = MaterialTheme.colorScheme.tertiary
    val grid = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)

    if (curvePoints.isEmpty()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            shape = MaterialTheme.shapes.medium,
            modifier = modifier.fillMaxWidth()
        ) {
            Text(
                text = "ডেমো ট্রেড জমা হলে এখানে অ্যাকুরেসি ট্রেন্ড লাইন চার্ট দেখা যাবে।",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(14.dp)
            )
        }
        return
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "কিউমুলেটিভ অ্যাকুরেসি ট্রেন্ড (${curvePoints.size} ট্রেড)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "সর্বশেষ: ${"%.1f".format(Locale.US, curvePoints.last())}%",
                style = MaterialTheme.typography.labelMedium,
                color = if (curvePoints.last() >= breakEvenPercent) green else cyan
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(128.dp)
                .clip(RoundedCornerShape(12.dp))
        ) {
            val w = size.width
            val h = size.height
            val padH = 12.dp.toPx()
            val padV = 12.dp.toPx()
            val usableW = w - padH * 2f
            val usableH = h - padV * 2f

            // Subtle horizontal reference grid (25, 50, 75%)
            listOf(25f, 50f, 75f).forEach { pct ->
                val y = padV + usableH * (1f - pct / 100f)
                drawLine(grid, Offset(padH, y), Offset(w - padH, y), strokeWidth = 1.dp.toPx())
            }

            // Dashed break-even line
            val beY = padV + usableH * (1f - (breakEvenPercent.toFloat() / 100f).coerceIn(0f, 1f))
            drawLine(
                color = amber,
                start = Offset(padH, beY),
                end = Offset(w - padH, beY),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
            )

            // Build line & fill paths
            val linePath = Path()
            val fillPath = Path()
            val step = if (curvePoints.size == 1) 0f else usableW / (curvePoints.size - 1).toFloat()

            curvePoints.forEachIndexed { idx, value ->
                val x = if (curvePoints.size == 1) w / 2f else padH + step * idx
                val y = padV + usableH * (1f - (value / 100f).coerceIn(0f, 1f))
                if (idx == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, h - padV)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }

            val lastX = if (curvePoints.size == 1) w / 2f else padH + step * (curvePoints.size - 1)
            fillPath.lineTo(lastX, h - padV)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(cyan.copy(alpha = 0.28f), Color.Transparent)
                )
            )
            drawPath(
                path = linePath,
                color = cyan,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )

            // Endpoint dot
            val lastY = padV + usableH * (1f - (curvePoints.last() / 100f).coerceIn(0f, 1f))
            drawCircle(color = cyan.copy(alpha = 0.35f), radius = 9.dp.toPx(), center = Offset(lastX, lastY))
            drawCircle(
                color = if (curvePoints.last() >= breakEvenPercent) green else cyan,
                radius = 4.5.dp.toPx(),
                center = Offset(lastX, lastY)
            )
        }
    }
}

/**
 * Clean horizontal win-rate bars comparing each scanned pair against break-even.
 */
@Composable
fun PairComparisonBars(
    pairs: List<PairPerformance>,
    breakEvenPercent: Double,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        pairs.forEach { p ->
            val ratio = (p.winRatePercent.toFloat() / 100f).coerceIn(0f, 1f)
            val barColor = when {
                p.trades == 0 -> MaterialTheme.colorScheme.outline
                p.winRatePercent >= breakEvenPercent -> MaterialTheme.colorScheme.secondary
                else -> MaterialTheme.colorScheme.error
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = p.pair,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${p.wins}W / ${p.losses}L • ${"%.1f".format(Locale.US, p.winRatePercent)}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = barColor
                    )
                }
                LinearProgressIndicator(
                    progress = { ratio },
                    color = barColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }
        }
    }
}

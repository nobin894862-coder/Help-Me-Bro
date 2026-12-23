package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.agent.OverlayZoneMarker
import com.example.core.agent.ZoneType
import kotlin.math.roundToInt

private fun zoneColorFor(type: ZoneType): Color = when (type) {
    ZoneType.CHART_SUPPORT -> Color(0xFF047857)     // Emerald Safe
    ZoneType.BUTTON -> Color(0xFF0F52BA)            // Cobalt Primary
    ZoneType.INPUT -> Color(0xFF0284C7)             // Crisp Sky Blue
    ZoneType.SCROLLABLE -> Color(0xFF475569)        // Slate
    ZoneType.MODAL -> Color(0xFFB45309)             // Amber Caution
    ZoneType.CHART_RESISTANCE -> Color(0xFFDC2626)  // Crimson Alert
}

/**
 * Pass-through overlay layer rendering color-coded bounding boxes and concise pill labels
 * directly above detected buttons, inputs, modals, and chart support/resistance zones.
 * Hosted in a FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE window so underlying apps remain fully interactive.
 */
@Composable
fun OverlayZoneMarkersLayer(
    zones: List<OverlayZoneMarker>,
    modifier: Modifier = Modifier
) {
    if (zones.isEmpty()) return
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("overlay_zone_markers_layer")
    ) {
        val screenW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val screenH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        val resolvedBoxes = zones.map { z ->
            val color = zoneColorFor(z.zoneType)
            val l = if (z.isNormalized1000) (z.left / 1000f) * screenW else z.left
            val t = if (z.isNormalized1000) (z.top / 1000f) * screenH else z.top
            val r = if (z.isNormalized1000) (z.right / 1000f) * screenW else z.right
            val b = if (z.isNormalized1000) (z.bottom / 1000f) * screenH else z.bottom
            Triple(z, color, floatArrayOf(
                l.coerceIn(0f, screenW - 8f),
                t.coerceIn(0f, screenH - 8f),
                r.coerceIn(8f, screenW),
                b.coerceIn(8f, screenH)
            ))
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            resolvedBoxes.forEach { (_, color, rect) ->
                val w = (rect[2] - rect[0]).coerceAtLeast(12f)
                val h = (rect[3] - rect[1]).coerceAtLeast(12f)
                drawRoundRect(
                    color = color.copy(alpha = 0.11f),
                    topLeft = Offset(rect[0], rect[1]),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(10f, 10f)
                )
                drawRoundRect(
                    color = color.copy(alpha = 0.92f),
                    topLeft = Offset(rect[0], rect[1]),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(10f, 10f),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        // Concise pill labels positioned at top-left of each detected zone
        resolvedBoxes.forEach { (zone, color, rect) ->
            val tagY = (rect[1] - 26f).coerceAtLeast(4f)
            Box(
                modifier = Modifier
                    .offset { IntOffset(rect[0].roundToInt(), tagY.roundToInt()) }
                    .background(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f), shape = RoundedCornerShape(6.dp))
                    .border(width = 1.dp, color = color, shape = RoundedCornerShape(6.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = zone.label,
                    color = color,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

package com.alexis.btfar.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

val NearColor = Color(0xFF43A047)
val MiddleColor = Color(0xFFFFB300)
val FarColor = Color(0xFFE53935)

private const val STRONGEST = -40f
private const val WEAKEST = -100f

/** 0 = touching the phone (center), 1 = edge of the radar. */
private fun radiusFraction(rssi: Int): Float =
    ((STRONGEST - rssi) / (STRONGEST - WEAKEST)).coerceIn(0.04f, 1f)

/*
 * Proximity radar: the closer the headset, the closer the dot to the center. The three rings are
 * the actual zones of the rules: green above the NEAR threshold, amber between both thresholds,
 * red below the FAR threshold. Without signal the dot disappears.
 */
@Composable
fun Radar(average: Int?, farThreshold: Int, nearThreshold: Int, centerLabel: String, modifier: Modifier = Modifier) {
    val target = average?.let { radiusFraction(it) } ?: 1.15f
    val fraction by animateFloatAsState(target, tween(600), label = "radar")
    val nearR = radiusFraction(nearThreshold)
    val farR = radiusFraction(farThreshold)
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
    val dot = MaterialTheme.colorScheme.primary
    val background = MaterialTheme.colorScheme.surfaceContainerHighest
    val description = if (average == null) "Aucun signal" else "Signal $average dBm, $centerLabel"

    Column(modifier.semantics { contentDescription = description }, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(240.dp)) {
            val r = size.minDimension / 2
            // Each zone is painted over an opaque base so the translucent colors do not mix
            listOf(1f to FarColor, farR to MiddleColor, nearR to NearColor).forEach { (radius, color) ->
                drawCircle(background, r * radius)
                drawCircle(color.copy(alpha = 0.28f), r * radius)
            }
            listOf(0.25f, 0.5f, 0.75f, 1f).forEach { drawCircle(grid, r * it, style = Stroke(1.dp.toPx())) }
            drawLine(grid, Offset(center.x - r, center.y), Offset(center.x + r, center.y), 1.dp.toPx())
            drawLine(grid, Offset(center.x, center.y - r), Offset(center.x, center.y + r), 1.dp.toPx())
            // The phone
            drawCircle(dot.copy(alpha = 0.5f), 5.dp.toPx())
            if (fraction <= 1f) {
                val angle = Math.toRadians(-50.0)
                val p = Offset(center.x + (r * fraction * cos(angle)).toFloat(), center.y + (r * fraction * sin(angle)).toFloat())
                drawCircle(dot.copy(alpha = 0.25f), 16.dp.toPx(), p)
                drawCircle(dot, 9.dp.toPx(), p)
            }
        }
        Text(average?.let { "$it dBm" } ?: "—", fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text(centerLabel, style = MaterialTheme.typography.bodyLarge)
    }
}

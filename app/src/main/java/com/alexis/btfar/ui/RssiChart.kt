package com.alexis.btfar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.alexis.btfar.Device
import com.alexis.btfar.MonitorState

private const val TOP = -40f
private const val BOTTOM = -100f
private const val WINDOW_MS = 60_000f

/*
 * Last 60 seconds: raw measurements as faint dots, the moving average as a line, and both limits
 * of the device as labelled dashed lines, so a trigger can be understood at a glance.
 */
@Composable
fun RssiChart(points: List<MonitorState.Point>, device: Device, format: LevelFormat, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelMedium
    val nearText = measurer.measure("Proche\n${format.of(device, device.nearDbm)}", labelStyle)
    val farText = measurer.measure("Loin\n${format.of(device, device.farDbm)}", labelStyle)
    val values = points.mapNotNull { it.average }
    val description = if (values.isEmpty()) "Graphique des 60 dernières secondes, sans mesure"
    else "Graphique des 60 dernières secondes, de ${format.of(device, values.max())} à ${format.of(device, values.min())}"

    Canvas(modifier.fillMaxWidth().height(180.dp).semantics { contentDescription = description }) {
        // The labels have their own column, so the curve never crosses them
        val left = maxOf(nearText.size.width, farText.size.width) + 12.dp.toPx()
        val w = size.width - left
        fun y(v: Float) = ((TOP - v) / (TOP - BOTTOM)).coerceIn(0f, 1f) * size.height
        val end = points.lastOrNull()?.time ?: 0L
        fun x(t: Long) = left + (1f - (end - t) / WINDOW_MS) * w

        val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()))
        val nearY = y(device.nearDbm.toFloat())
        val farY = y(device.farDbm.toFloat())
        drawLine(scheme.primary, Offset(left, nearY), Offset(size.width, nearY), 1.5.dp.toPx(), pathEffect = dash)
        drawLine(scheme.tertiary, Offset(left, farY), Offset(size.width, farY), 1.5.dp.toPx(), pathEffect = dash)

        points.forEach { p -> p.raw?.let { drawCircle(scheme.onSurface.copy(alpha = 0.25f), 2.dp.toPx(), Offset(x(p.time), y(it.toFloat()))) } }

        val path = Path()
        var drawing = false
        var last: Offset? = null
        points.forEach { p ->
            val avg = p.average
            if (avg == null) {
                drawing = false
            } else {
                val o = Offset(x(p.time), y(avg.toFloat()))
                if (drawing) path.lineTo(o.x, o.y) else path.moveTo(o.x, o.y)
                drawing = true
                last = o
            }
        }
        drawPath(path, scheme.onSurface, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        last?.let { drawCircle(scheme.onSurface, 5.dp.toPx(), it) }

        // One ends at its line and the other starts there: they never meet, even with close limits
        drawText(nearText, scheme.primary, Offset(0f, (nearY - nearText.size.height).coerceAtLeast(0f)))
        drawText(farText, scheme.tertiary, Offset(0f, farY.coerceAtMost(size.height - farText.size.height)))
    }
}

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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alexis.btfar.MonitorState

private const val TOP = -40f
private const val BOTTOM = -100f
private const val WINDOW_MS = 60_000f

/*
 * Last 60 seconds: raw measurements as faint dots, the moving average as a line, and the FAR
 * (red) and NEAR (green) thresholds as dashed lines, so a trigger can be understood at a glance.
 */
@Composable
fun RssiChart(points: List<MonitorState.Point>, farThreshold: Int, nearThreshold: Int, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val onSurface = MaterialTheme.colorScheme.onSurface
    val primary = MaterialTheme.colorScheme.primary
    val labelStyle = TextStyle(fontSize = 10.sp, color = onSurface.copy(alpha = 0.6f))

    Canvas(
        modifier.fillMaxWidth().height(180.dp)
            .semantics { contentDescription = "Graphique du signal sur les 60 dernières secondes" },
    ) {
        val left = 36.dp.toPx()
        val w = size.width - left
        val h = size.height
        fun y(v: Float) = ((TOP - v) / (TOP - BOTTOM)).coerceIn(0f, 1f) * h
        val end = points.lastOrNull()?.time ?: 0L
        fun x(t: Long) = left + (1f - (end - t) / WINDOW_MS) * w

        for (v in -100..-40 step 10) {
            val yy = y(v.toFloat())
            drawLine(onSurface.copy(alpha = 0.08f), Offset(left, yy), Offset(size.width, yy), 1.dp.toPx())
            drawText(measurer, "$v", Offset(0f, (yy - 7.sp.toPx()).coerceIn(0f, h - 14.sp.toPx())), labelStyle)
        }
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        drawLine(FarColor, Offset(left, y(farThreshold.toFloat())), Offset(size.width, y(farThreshold.toFloat())), 2.dp.toPx(), pathEffect = dash)
        drawLine(NearColor, Offset(left, y(nearThreshold.toFloat())), Offset(size.width, y(nearThreshold.toFloat())), 2.dp.toPx(), pathEffect = dash)

        points.forEach { p -> p.raw?.let { drawCircle(primary.copy(alpha = 0.3f), 2.5.dp.toPx(), Offset(x(p.time), y(it.toFloat()))) } }

        val path = Path()
        var drawing = false
        points.forEach { p ->
            val avg = p.average
            if (avg == null) {
                drawing = false
            } else {
                val o = Offset(x(p.time), y(avg.toFloat()))
                if (drawing) path.lineTo(o.x, o.y) else path.moveTo(o.x, o.y)
                drawing = true
            }
        }
        drawPath(path, primary, style = Stroke(3.dp.toPx()))
    }
}

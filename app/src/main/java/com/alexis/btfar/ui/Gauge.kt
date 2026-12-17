package com.alexis.btfar.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.alexis.btfar.Device
import com.alexis.btfar.GaugeFill
import com.alexis.btfar.GaugeMarker
import com.alexis.btfar.GaugePalette
import com.alexis.btfar.GaugeShape
import com.alexis.btfar.GaugeStyle
import com.alexis.btfar.GaugeTexture
import com.alexis.btfar.R
import com.alexis.btfar.RangeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val ZONES = listOf(Zone.NEAR, Zone.MIDDLE, Zone.FAR)

/** Colors of the near, middle and far zones, readable on a surface in both themes. */
private fun GaugePalette.colors(scheme: ColorScheme): List<Color> = when (this) {
    GaugePalette.THEME -> listOf(scheme.primary, scheme.secondary, scheme.tertiary)
    GaugePalette.SINGLE -> List(3) { scheme.primary }
    GaugePalette.TRAFFIC ->
        if (scheme.surface.luminance() < 0.5f) listOf(Color(0xFF7BD88F), Color(0xFFFFB95C), Color(0xFFFF8A80))
        else listOf(Color(0xFF2E7D32), Color(0xFFB26A00), Color(0xFFC62828))
}

/*
 * Where the zones start and end, from 0 (nearest) to 1 (furthest). With bands, each zone gets a
 * whole number of them, so that a limit is always between two bands: 5 make 2 near, 1 middle, 2 far.
 */
internal fun gaugeStops(device: Device, shape: GaugeShape, style: GaugeStyle): List<Float> {
    if (shape.banded) {
        val n = style.bands
        val near = n / 3 + if (n % 3 > 0) 1 else 0
        val far = n / 3 + if (n % 3 > 1) 1 else 0
        return listOf(0f, near / n.toFloat(), (n - far) / n.toFloat(), 1f)
    }
    if (!style.toScale) return listOf(0f, 1 / 3f, 2 / 3f, 1f)
    val range = (Device.MAX_DBM - Device.MIN_DBM).toFloat()
    return listOf(0f, (Device.MAX_DBM - device.nearDbm) / range, (Device.MAX_DBM - device.farDbm) / range, 1f)
}

/** Place of [level] between 0 and 1: always inside its own zone, whatever the [stops]. */
internal fun gaugePosition(device: Device, level: Int, stops: List<Float>): Float {
    val limits = listOf(Device.MAX_DBM, device.nearDbm, device.farDbm, Device.MIN_DBM)
    val i = ZONES.indexOf(device.zoneOf(level))
    val inside = (limits[i] - level).toFloat() / max(1, limits[i] - limits[i + 1])
    return stops[i] + inside.coerceIn(0f, 1f) * (stops[i + 1] - stops[i])
}

/** Sizes in pixels, once everything fits in [width]. */
private class GaugeLayout(val shape: GaugeShape, val style: GaugeStyle, width: Float, density: Density) {
    val marker = with(density) { style.markerSize.dp.toPx() }
    val size: Size
    val center: Offset
    /** Radius of the dial, or of the outermost band. */
    val radius: Float
    val thickness: Float
    val gap: Float
    val start = 270f - style.sweep / 2f

    init {
        var t = with(density) { style.thickness.dp.toPx() }
        var g = with(density) { style.gap.dp.toPx() }
        when (shape) {
            GaugeShape.RINGS, GaugeShape.ARCS -> {
                // Thick, widely spaced bands shrink together rather than cover the phone
                val room = width / 2 - with(density) { PHONE.toPx() }
                val k = min(1f, room / (style.bands * t + (style.bands - 1) * g))
                t *= k
                g *= k
                radius = (width - t) / 2
                center = Offset(width / 2, width / 2)
                // Arcs stop at their ends, or just below the phone if they end above it
                val low = max(radius * sin(radians((style.sweep - 180) / 2f)) + t / 2, with(density) { PHONE.toPx() } / 2)
                size = Size(width, if (shape == GaugeShape.RINGS) width else center.y + low)
            }
            GaugeShape.DIAL -> {
                val margin = max(t, marker) / 2
                radius = width / 2 - margin
                center = Offset(width / 2, margin + radius)
                size = Size(width, center.y + radius * sin(radians((style.sweep - 180) / 2f)).coerceAtLeast(0f) + margin)
            }
            GaugeShape.LINE -> {
                val height = max(t, marker)
                radius = 0f
                center = Offset(width / 2, height / 2)
                size = Size(width, height)
            }
        }
        thickness = t
        gap = g
    }

    fun bandRadius(band: Int) = radius - (style.bands - 1 - band) * (thickness + gap)
    fun angle(position: Float) = start + position * style.sweep

    /** Zone boundaries fall in the middle of the gaps. */
    fun point(position: Float): Offset = when (shape) {
        GaugeShape.RINGS -> polar(bandDistance(position), -45f + if (style.spiral) position * 315f else 0f)
        GaugeShape.ARCS -> polar(bandDistance(position), -90f)
        GaugeShape.DIAL -> polar(radius, angle(position))
        GaugeShape.LINE -> Offset((position * size.width).let { if (size.width > marker) it.coerceIn(marker / 2, size.width - marker / 2) else size.width / 2 }, center.y)
    }

    fun bandDistance(position: Float) = bandRadius(0) + (position * style.bands - 0.5f) * (thickness + gap)
    fun polar(r: Float, degrees: Float) = center + Offset(r * cos(radians(degrees)), r * sin(radians(degrees)))
}

private fun radians(degrees: Float) = (degrees * PI / 180).toFloat()
private fun degrees(length: Float, radius: Float) = (length / radius * 180 / PI).toFloat()

private val PHONE = 24.dp
private val MAX_WIDTH = 340.dp

/*
 * How far a device is, near to far: from the phone outwards (rings and arcs) or from left to right
 * (dial and line). The three zones are those of its own limits. Without a level, only they remain.
 * Bluetooth tells how far, never in which direction: the way the marker goes means nothing more.
 * [inside] is the content of the dial; the other shapes have no room for it.
 */
@Composable
fun Gauge(
    device: Device,
    level: Int?,
    @DrawableRes icon: Int,
    shape: GaugeShape,
    style: GaugeStyle,
    modifier: Modifier = Modifier,
    inside: @Composable () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val colors = style.palette.colors(scheme)
    val current = ZONES.indexOf(device.zoneOf(level))
    val stops = gaugeStops(device, shape, style)
    val animated by animateFloatAsState(
        level?.let { gaugePosition(device, it, stops) } ?: 0f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "position",
    )

    val parts = if (shape.banded) style.bands else 3
    // The zone of each part, from its middle, and the part where the device is
    val zones = List(parts) { i -> if (shape.banded) (0..2).last { stops[it] < (i + 0.5f) / parts } else i }
    val here = when {
        level == null -> -1
        shape.banded -> (gaugePosition(device, level, stops) * parts).toInt().coerceIn(zones.indexOf(current), zones.lastIndexOf(current))
        else -> current
    }
    val strength = List(parts) { i ->
        val lit = if (style.fill == GaugeFill.HERE) i == here else i < here || (i == here && shape.banded)
        key(i) { animateFloatAsState(if (lit) 1f else style.idle / 100f, MaterialTheme.motionScheme.fastEffectsSpec(), label = "part") }
    }

    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val width = (if (shape == GaugeShape.LINE) maxWidth else minOf(maxWidth, MAX_WIDTH)) * (style.size / 100f)
        val layout = GaugeLayout(shape, style, with(density) { width.toPx() }, density)
        val dp = with(density) { layout.size.width.toDp() to layout.size.height.toDp() }

        Box(Modifier.size(dp.first, dp.second)) {
            Canvas(Modifier.fillMaxSize()) {
                // The spring may overshoot
                val position = animated.coerceIn(0f, 1f)
                repeat(parts) { i -> drawPart(layout, stops, i, colors[zones[i]].copy(alpha = strength[i].value.coerceIn(0f, 1f))) }
                if (style.fill == GaugeFill.PROGRESS && level != null && !shape.banded) clipTo(layout, position) { drawPart(layout, stops, current, colors[current]) }
                if (level != null) drawMarker(layout, position, scheme.onSurface, scheme.surfaceBright)
            }
            if (shape.banded) Icon(
                painterResource(R.drawable.ic_smartphone), contentDescription = null, tint = scheme.onSurface,
                modifier = Modifier.offset {
                    val p = layout.center - Offset(PHONE.toPx() / 2, PHONE.toPx() / 2)
                    IntOffset(p.x.roundToInt(), p.y.roundToInt())
                }.size(PHONE),
            )
            if (shape == GaugeShape.DIAL) Box(
                with(density) {
                    val free = layout.radius - max(layout.thickness, layout.marker) / 2
                    // The wider the opening, the lower the middle of the free space
                    val below = (layout.size.height - layout.center.y) * 0.55f
                    Modifier.align(Alignment.BottomCenter).padding(bottom = below.toDp()).width((free * 1.7f).coerceAtLeast(0f).toDp())
                },
                contentAlignment = Alignment.BottomCenter,
            ) { inside() }
            if (level != null && style.marker == GaugeMarker.DEVICE) Box(
                Modifier.offset {
                    val p = layout.point(animated.coerceIn(0f, 1f)) - Offset(layout.marker / 2, layout.marker / 2)
                    IntOffset(p.x.roundToInt(), p.y.roundToInt())
                },
            ) {
                ZoneShape(ZONES[current], turning = true, icon = icon, size = style.markerSize.dp, color = scheme.onSurface, iconColor = scheme.surfaceBright)
            }
        }
    }
}

private fun DrawScope.drawPart(layout: GaugeLayout, stops: List<Float>, part: Int, color: Color) {
    val style = layout.style
    val t = layout.thickness
    val cap = if (style.texture == GaugeTexture.DOTS || style.rounded) StrokeCap.Round else StrokeCap.Butt
    if (layout.shape == GaugeShape.ARCS) {
        val r = layout.bandRadius(part)
        drawArc(
            color, layout.start, style.sweep.toFloat(), useCenter = false, topLeft = layout.center - Offset(r, r), size = Size(2 * r, 2 * r),
            style = Stroke(t, cap = cap, pathEffect = texture(style, t, radians(style.sweep.toFloat()) * r, closed = false)),
        )
        return
    }
    if (layout.shape == GaugeShape.RINGS) {
        val r = layout.bandRadius(part)
        drawCircle(color, r, layout.center, style = Stroke(t, cap = cap, pathEffect = texture(style, t, (2 * PI * r).toFloat(), closed = true)))
        return
    }
    val zone = part
    // Round ends go past the path, by half the thickness
    val end = if (cap == StrokeCap.Round) t / 2 else 0f
    val before = (if (zone > 0) layout.gap / 2 else 0f) + end
    val after = (if (zone < 2) layout.gap / 2 else 0f) + end
    if (layout.shape == GaugeShape.DIAL) {
        val r = layout.radius
        // The outer ends may go past the opening, which keeps the limits where they are
        val from = layout.angle(stops[zone]) + degrees(if (zone > 0) before else 0f, r)
        val sweep = (layout.angle(stops[zone + 1]) - degrees(if (zone < 2) after else 0f, r) - from).coerceAtLeast(0.1f)
        drawArc(
            color, from, sweep, useCenter = false, topLeft = layout.center - Offset(r, r), size = Size(2 * r, 2 * r),
            style = Stroke(t, cap = cap, pathEffect = texture(style, t, radians(sweep) * r, closed = false)),
        )
    } else {
        val x0 = stops[zone] * size.width + before
        val x1 = max(x0 + 0.1f, stops[zone + 1] * size.width - after)
        val y = layout.center.y
        drawLine(color, Offset(x0, y), Offset(x1, y), t, cap, texture(style, t, x1 - x0, closed = false))
    }
}

/** Dashes or dots stretched so that a whole number of them fills [length]. */
private fun texture(style: GaugeStyle, thickness: Float, length: Float, closed: Boolean): PathEffect? {
    val (on, off) = when {
        style.texture == GaugeTexture.SOLID -> return null
        style.texture == GaugeTexture.DOTS -> 0.1f to thickness * 1.5f
        style.rounded -> thickness * 0.8f to thickness * 1.6f
        else -> thickness * 1.1f to thickness * 0.6f
    }
    val room = if (closed) length else length - on - 0.5f
    val count = (room / (on + off)).roundToInt()
    if (count < 1) return null
    return PathEffect.dashPathEffect(floatArrayOf(on, (room / count - on).coerceAtLeast(0.1f)))
}

/** Keeps what is nearer than [position]. A band is never cut: it has no near and far side. */
private fun DrawScope.clipTo(layout: GaugeLayout, position: Float, block: DrawScope.() -> Unit) {
    when (layout.shape) {
        GaugeShape.RINGS, GaugeShape.ARCS -> block()
        GaugeShape.LINE -> clipRect(right = layout.point(position).x, block = block)
        GaugeShape.DIAL -> {
            val r = layout.radius + layout.thickness
            val before = 25f
            clipPath(Path().apply {
                moveTo(layout.center.x, layout.center.y)
                arcTo(Rect(layout.center, r), layout.start - before, before + position * layout.style.sweep, forceMoveTo = false)
                close()
            }, block = block)
        }
    }
}

private fun DrawScope.drawMarker(layout: GaugeLayout, position: Float, color: Color, background: Color) {
    val p = layout.point(position)
    val outline = 3.dp.toPx()
    when (layout.style.marker) {
        GaugeMarker.NONE -> Unit
        // The device itself is drawn on top; this separates it from the zone below
        GaugeMarker.DEVICE -> drawCircle(background, layout.marker / 2 + outline, p)
        GaugeMarker.DOT -> {
            drawCircle(background, layout.marker / 4 + outline, p)
            drawCircle(color, layout.marker / 4, p)
        }
        GaugeMarker.BAR -> {
            val w = 5.dp.toPx()
            if (layout.shape.banded) {
                val r = layout.bandDistance(position)
                val start = if (layout.shape == GaugeShape.RINGS) 0f else layout.start
                val sweep = if (layout.shape == GaugeShape.RINGS) 360f else layout.style.sweep.toFloat()
                for ((c, width) in listOf(background to w + 2 * outline, color to w)) {
                    drawArc(c, start, sweep, useCenter = false, topLeft = layout.center - Offset(r, r), size = Size(2 * r, 2 * r), style = Stroke(width, cap = StrokeCap.Round))
                }
                return
            }
            val half = (layout.thickness + layout.marker / 3) / 2
            val direction = if (layout.shape == GaugeShape.LINE) Offset(0f, 1f) else (p - layout.center) / layout.radius
            drawLine(background, p - direction * half, p + direction * half, w + 2 * outline, StrokeCap.Round)
            drawLine(color, p - direction * half, p + direction * half, w, StrokeCap.Round)
        }
    }
}

/** Name and range of each zone, in its color; the current one stands out. */
@Composable
fun GaugeLegend(device: Device, level: Int?, style: GaugeStyle, format: LevelFormat, modifier: Modifier = Modifier) {
    val colors = style.palette.colors(MaterialTheme.colorScheme)
    val zone = device.zoneOf(level)
    val near = format.of(device, device.nearDbm).removePrefix("≈ ").removePrefix("moins de ")
    val far = format.of(device, device.farDbm).removePrefix("≈ ").removePrefix("moins de ")
    val meters = format.unit == RangeUnit.METERS
    val texts = listOf(
        "Proche" to if (meters) "< $near" else "> $near",
        "Entre-deux" to if (meters) "$near à $far" else "${device.farDbm} à ${device.nearDbm}",
        "Loin" to if (meters) "> $far" else "< $far",
    )
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        texts.forEachIndexed { i, (name, range) ->
            Column(
                Modifier.weight(1f).alpha(if (level == null || ZONES[i] == zone) 1f else 0.7f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(10.dp).background(colors[i], CircleShape))
                    OneLineText(name, if (ZONES[i] == zone) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge)
                }
                OneLineText(range, MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

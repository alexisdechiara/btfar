package com.alexis.btfar.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import com.alexis.btfar.Device
import com.alexis.btfar.R
import kotlin.math.roundToInt

/** Where a device stands with regard to its own limits. */
enum class Zone(val label: String) {
    NEAR("À proximité"),
    MIDDLE("Entre les deux limites"),
    FAR("Trop loin"),
    NONE("Aucun signal"),
}

fun Device.zoneOf(level: Int?): Zone = when {
    level == null -> Zone.NONE
    level > nearDbm -> Zone.NEAR
    level < farDbm -> Zone.FAR
    else -> Zone.MIDDLE
}

/*
 * Everything drawn on a container uses its own content color. Primary, secondary and tertiary do
 * not work there: with some wallpapers they are nearly the same as their containers.
 */
data class ZoneColors(val container: Color, val content: Color, val accent: Color = content, val onAccent: Color = container)

@Composable
fun Zone.colors(): ZoneColors = with(MaterialTheme.colorScheme) {
    when (this@colors) {
        Zone.NEAR -> ZoneColors(primaryContainer, onPrimaryContainer)
        Zone.MIDDLE -> ZoneColors(secondaryContainer, onSecondaryContainer)
        Zone.FAR -> ZoneColors(tertiaryContainer, onTertiaryContainer)
        Zone.NONE -> ZoneColors(surfaceBright, onSurface, surfaceContainerHighest, onSurfaceVariant)
    }
}

private fun Zone.polygon() = when (this) {
    Zone.NEAR -> MaterialShapes.Cookie12Sided
    Zone.MIDDLE -> MaterialShapes.Cookie7Sided
    Zone.FAR -> MaterialShapes.SoftBurst
    Zone.NONE -> MaterialShapes.Circle
}

/** The status shape: it morphs when the zone changes, and turns slowly while measuring. */
@Composable
fun ZoneShape(zone: Zone, turning: Boolean, @DrawableRes icon: Int, modifier: Modifier = Modifier, size: Dp = 128.dp) {
    var from by remember { mutableStateOf(zone.polygon()) }
    var to by remember { mutableStateOf(zone.polygon()) }
    val progress = remember { Animatable(1f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(zone) {
        val next = zone.polygon()
        if (next !== to) {
            from = to
            to = next
            progress.snapTo(0f)
            progress.animateTo(1f, spec)
        }
    }
    val morph = remember(from, to) { Morph(from, to) }
    val path = remember { Path() }
    val colors = zone.colors()
    val color by animateColorAsState(colors.accent, MaterialTheme.motionScheme.slowEffectsSpec(), label = "shape color")
    val angle = if (turning) {
        rememberInfiniteTransition(label = "turn").animateFloat(
            0f, 360f, infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Restart), label = "angle",
        ).value
    } else 0f

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            path.rewind()
            morph.toPath(progress.value.coerceIn(0f, 1.1f), path)
            // Material shapes are defined in a 1 x 1 square
            rotate(angle) { scale(this.size.minDimension, Offset.Zero) { drawPath(path, color) } }
        }
        Icon(painterResource(icon), contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(size * 0.4f))
    }
}

private fun fraction(rssi: Int): Float =
    ((Device.MAX_DBM - rssi).toFloat() / (Device.MAX_DBM - Device.MIN_DBM)).coerceIn(0f, 1f)

/*
 * The phone in the middle, the device around it: the further, the closer to the edge. The rings are
 * the actual zones of the device. Bluetooth tells how far, never in which direction, so the device
 * always moves along the same diagonal. Without a level, only the rings remain.
 */
@Composable
fun DistanceRings(device: Device, level: Int?, @DrawableRes icon: Int, modifier: Modifier = Modifier) {
    val zone = device.zoneOf(level)
    val colors = zone.colors()
    val distance by animateFloatAsState(fraction(level ?: Device.MIN_DBM), MaterialTheme.motionScheme.slowSpatialSpec(), label = "distance")
    // Read where it is drawn, so that each frame redraws without recomposing
    val radius = { f: Float -> RING_CENTER + (RING_EDGE - RING_CENTER) * f.coerceIn(0f, 1f) }

    Box(modifier.size((RING_EDGE + MARKER / 2) * 2), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(RING_EDGE * 2)) {
            val gap = 4.dp.toPx()
            listOf(
                Zone.FAR to 1f,
                Zone.MIDDLE to fraction(device.farDbm),
                Zone.NEAR to fraction(device.nearDbm),
            ).forEach { (z, edge) ->
                val r = radius(edge).toPx()
                // Opaque base first: the translucent zones must not add up, and it draws the gap
                drawCircle(colors.container, r + if (edge < 1f) gap / 2 else 0f)
                drawCircle(colors.content.copy(alpha = if (z == zone) ZONE_ACTIVE else ZONE_IDLE), r - if (edge < 1f) gap / 2 else 0f)
            }
        }
        Box(Modifier.size(40.dp).background(colors.container, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_smartphone), contentDescription = null, tint = colors.content, modifier = Modifier.size(24.dp))
        }
        if (level != null) Box(
            Modifier.offset {
                val d = radius(distance).toPx() * DIAGONAL
                IntOffset(d.roundToInt(), -d.roundToInt())
            }.size(MARKER),
        ) { ZoneShape(zone, turning = true, icon = icon, size = MARKER) }
    }
}

private val RING_EDGE = 116.dp
/** Where the closest possible device sits: next to the phone, not on top of it. */
private val RING_CENTER = 44.dp
private val MARKER = 52.dp
private const val DIAGONAL = 0.7071f
private const val ZONE_ACTIVE = 0.36f
private const val ZONE_IDLE = 0.14f

/*
 * Near to far, left to right. The three segments are the actual zones of the device, the marker is
 * its current level.
 */
@Composable
fun ProximityGauge(device: Device, level: Int?, modifier: Modifier = Modifier) {
    val position by animateFloatAsState(fraction(level ?: Device.MIN_DBM), MaterialTheme.motionScheme.slowSpatialSpec(), label = "marker")
    val zone = device.zoneOf(level)
    val color = zone.colors().content
    Canvas(modifier.fillMaxWidth().height(36.dp)) {
        val gap = 4.dp.toPx()
        val h = 16.dp.toPx()
        val top = (size.height - h) / 2
        val stops = listOf(0f, fraction(device.nearDbm), fraction(device.farDbm), 1f)
        listOf(Zone.NEAR, Zone.MIDDLE, Zone.FAR).forEachIndexed { i, z ->
            val x0 = stops[i] * size.width + if (i == 0) 0f else gap / 2
            val x1 = stops[i + 1] * size.width - if (i == 2) 0f else gap / 2
            if (x1 > x0) drawRoundRect(
                color.copy(alpha = if (z == zone) ZONE_ACTIVE else ZONE_IDLE),
                Offset(x0, top), Size(x1 - x0, h), CornerRadius(minOf(h / 2, (x1 - x0) / 2)),
            )
        }
        if (level != null) {
            val w = 6.dp.toPx()
            val x = (position * size.width).coerceIn(w, size.width - w)
            drawRoundRect(color, Offset(x - w / 2, 0f), Size(w, size.height), CornerRadius(w / 2))
        }
    }
}

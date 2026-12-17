package com.alexis.btfar.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import com.alexis.btfar.Device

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
fun ZoneShape(
    zone: Zone, turning: Boolean, @DrawableRes icon: Int, modifier: Modifier = Modifier, size: Dp = 128.dp,
    color: Color = zone.colors().accent, iconColor: Color = zone.colors().onAccent,
) {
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
    val shown by animateColorAsState(color, MaterialTheme.motionScheme.slowEffectsSpec(), label = "shape color")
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
            rotate(angle) { scale(this.size.minDimension, Offset.Zero) { drawPath(path, shown) } }
        }
        Icon(painterResource(icon), contentDescription = null, tint = iconColor, modifier = Modifier.size(size * 0.4f))
    }
}

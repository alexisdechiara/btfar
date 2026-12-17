package com.alexis.btfar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alexis.btfar.Device
import com.alexis.btfar.GaugeFill
import com.alexis.btfar.GaugeMarker
import com.alexis.btfar.GaugePalette
import com.alexis.btfar.GaugeShape
import com.alexis.btfar.GaugeStyle
import com.alexis.btfar.GaugeTexture
import com.alexis.btfar.R
import com.alexis.btfar.Settings
import kotlinx.coroutines.delay

/** Everything about how the distance is drawn, with a preview that stays in sight. */
@Composable
fun DisplayScreen(onBack: () -> Unit) {
    val shape by Settings.gaugeShape.collectAsStateWithLifecycle()
    val styles by Settings.gaugeStyles.collectAsStateWithLifecycle()
    val style = styles.getValue(shape)
    val change = { f: (GaugeStyle) -> GaugeStyle -> Settings.setGaugeStyle(shape, f(style)) }
    val rings = shape == GaugeShape.RINGS
    val bands = when (shape) { GaugeShape.RINGS -> "cercles"; GaugeShape.ARCS -> "arcs"; else -> "zones" }

    AppScreen("Affichage", onBack, header = { Preview(shape, style) }) {
        item { ItemGroup({ InfoItem(it, "Forme", "Chaque forme garde ses propres réglages.", below = { EnumChoice(GaugeShape.entries, shape, GaugeShape::label, Settings::setGaugeShape) }) }) }

        item { SectionHeader("Dimensions") }
        item {
            ItemGroup(
                { SliderItem(it, "Taille", style.size, "%", GaugeStyle.SIZE) { v -> change { s -> s.copy(size = v) } } },
                if (!shape.banded) null else { { SliderItem(it, if (rings) "Nombre de cercles" else "Nombre d'arcs", style.bands, "", GaugeStyle.BANDS) { v -> change { s -> s.copy(bands = v) } } } },
                { SliderItem(it, "Épaisseur", style.thickness, "", GaugeStyle.THICKNESS) { v -> change { s -> s.copy(thickness = v) } } },
                { SliderItem(it, "Espacement entre les $bands", style.gap, "", GaugeStyle.GAP) { v -> change { s -> s.copy(gap = v) } } },
                if (rings || shape == GaugeShape.LINE) null else { { SliderItem(it, "Ouverture", style.sweep, "°", GaugeStyle.SWEEP, step = 5) { v -> change { s -> s.copy(sweep = v) } } } },
            )
        }

        item { SectionHeader("Tracé") }
        item {
            ItemGroup(
                { InfoItem(it, "Trait", below = { EnumChoice(GaugeTexture.entries, style.texture, GaugeTexture::label) { v -> change { s -> s.copy(texture = v) } } }) },
                // A closed circle has no ends, and dots are always round
                if (style.texture == GaugeTexture.DOTS || (rings && style.texture == GaugeTexture.SOLID)) null else { {
                    InfoItem(it, "Extrémités", below = { ConnectedChoice(listOf(true to "Arrondies", false to "Droites"), style.rounded) { v -> change { s -> s.copy(rounded = v) } } })
                } },
                { InfoItem(it, "Partie colorée", below = { EnumChoice(GaugeFill.entries, style.fill, GaugeFill::label) { v -> change { s -> s.copy(fill = v) } } }) },
                if (shape.banded) null else { {
                    InfoItem(it, "Largeur des zones", below = { ConnectedChoice(listOf(false to "Égales", true to "À l'échelle"), style.toScale) { v -> change { s -> s.copy(toScale = v) } } })
                } },
            )
        }

        item { SectionHeader("Couleurs") }
        item {
            ItemGroup(
                { InfoItem(it, "Couleurs des zones", below = { EnumChoice(GaugePalette.entries, style.palette, GaugePalette::label) { v -> change { s -> s.copy(palette = v) } } }) },
                { SliderItem(it, "Intensité du reste", style.idle, "%", GaugeStyle.IDLE) { v -> change { s -> s.copy(idle = v) } } },
            )
        }

        item { SectionHeader("Repère") }
        item {
            ItemGroup(
                { InfoItem(it, "Forme du repère", below = { EnumChoice(GaugeMarker.entries, style.marker, GaugeMarker::label) { v -> change { s -> s.copy(marker = v) } } }) },
                if (!rings || style.marker == GaugeMarker.NONE || style.marker == GaugeMarker.BAR) null else { {
                    InfoItem(it, "Trajet du repère", "Le Bluetooth donne la distance, jamais la direction.", below = {
                        ConnectedChoice(listOf(false to "Tout droit", true to "En spirale"), style.spiral) { v -> change { s -> s.copy(spiral = v) } }
                    })
                } },
                // On rings and arcs, the bar follows the whole band: it has no size
                if (style.marker == GaugeMarker.NONE || (shape.banded && style.marker == GaugeMarker.BAR)) null else { {
                    SliderItem(it, "Taille du repère", style.markerSize, "", GaugeStyle.MARKER_SIZE) { v -> change { s -> s.copy(markerSize = v) } }
                } },
                { SwitchItem(it, "Légende", "Nom et distance de chaque zone.", checked = style.legend) { v -> change { s -> s.copy(legend = v) } } },
            )
        }
        item {
            ItemGroup({
                ActionItem(it, "Rétablir « ${shape.label} » par défaut", icon = R.drawable.ic_restart_alt, trailing = null) {
                    Settings.setGaugeStyle(shape, GaugeStyle.default(shape))
                }
            })
        }
    }
}

@Composable
private fun <T> EnumChoice(entries: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) =
    ConnectedChoice(entries.map { it to label(it) }, selected, onSelect = onSelect)

private const val PREVIEW_SCALE = 0.62f

/** The real gauge, smaller, with a device that comes and goes. */
@Composable
private fun Preview(shape: GaugeShape, style: GaugeStyle) {
    val devices by Settings.devices.collectAsStateWithLifecycle()
    val device = devices.firstOrNull() ?: remember { Device("", "Casque") }
    val levels = with(device) { listOf((Device.MAX_DBM + nearDbm) / 2, (nearDbm + farDbm) / 2, (farDbm + Device.MIN_DBM) / 2) }
    val format = rememberLevelFormat()
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(2_500); step++ } }
    // Near, middle, far, middle...
    val level = levels[listOf(0, 1, 2, 1)[step % 4]]

    Surface(
        shape = MaterialTheme.shapes.extraLargeIncreased, color = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).clearAndSetSemantics { contentDescription = "Aperçu" },
    ) {
        Box(Modifier.fillMaxWidth().height(if (shape == GaugeShape.LINE) 120.dp else 256.dp).padding(8.dp), contentAlignment = Alignment.Center) {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density * PREVIEW_SCALE, density.fontScale)) {
                Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Gauge(device, level, LocalContext.current.iconOf(device), shape, style) {
                        OneLineText(format.of(device, level), MaterialTheme.typography.displayMediumEmphasized)
                    }
                    if (style.legend) GaugeLegend(device, level, style, format)
                }
            }
        }
    }
}

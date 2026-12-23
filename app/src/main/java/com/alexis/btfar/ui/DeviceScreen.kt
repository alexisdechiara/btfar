package com.alexis.btfar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alexis.btfar.Actions
import com.alexis.btfar.CompanionBridge
import com.alexis.btfar.Device
import com.alexis.btfar.EventLog
import com.alexis.btfar.MonitorState
import com.alexis.btfar.ProximityEngine
import com.alexis.btfar.GaugeMarker
import com.alexis.btfar.GaugeShape
import com.alexis.btfar.GaugeStyle
import com.alexis.btfar.R
import com.alexis.btfar.RangeUnit
import com.alexis.btfar.Settings
import kotlin.math.roundToInt

/** Everything about one device: its two limits, what happens then, and a way to try it. */
@Composable
fun DeviceScreen(device: Device, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val snapshot by MonitorState.snapshot.collectAsStateWithLifecycle()
    val method by Settings.method.collectAsStateWithLifecycle()
    val events by EventLog.entries.collectAsStateWithLifecycle()
    val format = rememberLevelFormat()
    val level = snapshot.of(device).level
    val toAllow = rememberDevicesToAllow(listOf(device))
    var calibrating by remember { mutableStateOf(false) }
    var pairing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var testedAt by remember { mutableStateOf<Long?>(null) }
    fun edit(change: (Device) -> Device) = Settings.updateDevice(device.ble, change)
    fun test(action: ProximityEngine.Action) {
        testedAt = System.currentTimeMillis()
        Actions.fire(ctx, device, action, level, simulated = true)
    }

    if (calibrating) CalibrationSheet(device) { calibrating = false }
    if (pairing) PairedDeviceSheet(onDismiss = { pairing = false }) { address, name ->
        edit { it.copy(audioMac = address, audioName = name) }
        pairing = false
    }
    if (removing) AlertDialog(
        onDismissRequest = { removing = false },
        icon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
        title = { Text("Ne plus surveiller ${device.displayName} ?") },
        text = { Text("Ses limites et son calibrage seront supprimés. Il reste appairé au téléphone.") },
        confirmButton = {
            TextButton(onClick = {
                EventLog.add("${device.displayName} retiré")
                onBack()
                CompanionBridge.forget(ctx, device.target)
                Settings.removeDevice(device.ble)
            }) { Text("Retirer", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { removing = false }) { Text("Annuler") } },
    )

    AppScreen(device.displayName, onBack) {
        item { SectionHeader("Limites") }
        item { LimitsCard(device, level, format) }
        if (device.returnUnlikely) item {
            val near = device.suggestedNearDbm
            ItemGroup({
                if (near != null) ActionItem(
                    it, "Son retour risque de ne pas être vu",
                    "Son meilleur signal est ${device.bestDbm} dBm, sous ta limite de retour. Touche pour la mettre à ${format.of(device, near)}.",
                    R.drawable.ic_warning, trailing = R.drawable.ic_check,
                ) { edit { d -> d.withLimits(d.farDbm, near) } }
                else InfoItem(
                    it, "Son retour risque de ne pas être vu",
                    "À ${device.nearDbm} dBm, il faut presque coller l'appareil au téléphone. Garde-le connecté près de toi un instant : l'app proposera une limite adaptée.",
                    R.drawable.ic_warning,
                )
            })
        }
        item {
            ItemGroup({
                ActionItem(
                    it, "Calibrer",
                    if (device.calibrated) "Distances ajustées pour cet appareil." else "Deux mesures pour des distances plus justes.",
                    R.drawable.ic_straighten,
                ) { calibrating = true }
            })
        }

        item { SectionHeader("Actions") }
        item {
            ItemGroup(
                { s -> SwitchItem(s, "Déconnecter quand il s'éloigne", "Au-delà de ${format.of(device, device.farDbm)}", R.drawable.ic_link_off, device.disconnectWhenFar) { v -> edit { it.copy(disconnectWhenFar = v) } } },
                { s -> SwitchItem(s, "Reconnecter quand il revient", "Sous ${format.of(device, device.nearDbm)}, s'il était parti", R.drawable.ic_link, device.reconnectWhenNear) { v -> edit { it.copy(reconnectWhenNear = v) } } },
            )
        }
        if (method == Settings.METHOD_COMPANION && toAllow.isNotEmpty()) item { CompanionGuide(toAllow) }
        if (method == Settings.METHOD_OFF) item { Footnote("Aucune méthode n'est choisie : ces actions ne feront rien. Choisis-en une dans Appareils.") }
        if (method == Settings.METHOD_MACRODROID) item { Footnote("Avec MacroDroid, ce sont tes macros qui décident, pas ces deux interrupteurs.") }

        item { SectionHeader("Essayer sans bouger") }
        item {
            val result = testedAt?.let { t -> events.firstOrNull { it.time >= t }?.text }
            ItemGroup(
                { ActionItem(it, "Simuler un départ", icon = R.drawable.ic_directions_walk, trailing = null) { test(ProximityEngine.Action.FAR) } },
                { ActionItem(it, "Simuler un retour", icon = R.drawable.ic_near_me, trailing = null) { test(ProximityEngine.Action.NEAR) } },
                if (result == null) null else { { InfoItem(it, "Résultat", result, R.drawable.ic_info) } },
            )
        }

        item { SectionHeader("Appareil") }
        item {
            ItemGroup(
                { s -> SwitchItem(s, "Surveiller cet appareil", icon = R.drawable.ic_sensors, checked = device.enabled) { v -> edit { it.copy(enabled = v) } } },
                {
                    ActionItem(
                        it, "Appareil appairé à commander",
                        if (device.audioMac.isBlank()) "Aucun trouvé. Touche pour le choisir." else "${device.audioName} · ${device.audioMac}",
                        R.drawable.ic_bluetooth_connected,
                    ) { pairing = true }
                },
                { InfoItem(it, "Adresse mesurée", device.ble, R.drawable.ic_bluetooth) },
                { ActionItem(it, "Ne plus surveiller cet appareil", icon = R.drawable.ic_delete, trailing = null) { removing = true } },
            )
        }
    }
}

/*
 * Both limits on one slider, near on the left and far on the right, in the unit of the user.
 * The slider works on -dBm so that moving right always means farther.
 */
@Composable
private fun LimitsCard(device: Device, level: Int?, format: LevelFormat) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceBright) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ConnectedChoice(listOf(RangeUnit.METERS to "Mètres estimés", RangeUnit.DBM to "Signal (dBm)"), format.unit, onSelect = Settings::setUnit)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Limit("Reconnecter sous", format, device, device.nearDbm, Alignment.Start, Modifier.weight(1f))
                Limit("Déconnecter au-delà de", format, device, device.farDbm, Alignment.End, Modifier.weight(1f))
            }
            RangeSlider(
                value = -device.nearDbm.toFloat()..-device.farDbm.toFloat(),
                onValueChange = { r ->
                    val near = -r.start.roundToInt()
                    val far = -r.endInclusive.roundToInt()
                    Settings.updateDevice(device.ble) { d ->
                        // The thumb being dragged stops at the minimum gap, the other one never moves
                        if (near != d.nearDbm) d.withLimits(d.farDbm, maxOf(near, d.farDbm + Device.MIN_GAP_DB))
                        else d.withLimits(minOf(far, d.nearDbm - Device.MIN_GAP_DB), d.nearDbm)
                    }
                },
                valueRange = -Device.MAX_DBM.toFloat()..-Device.MIN_DBM.toFloat(),
                modifier = Modifier.semantics { contentDescription = "Limites de retour et de départ" },
            )
            // To the same scale as the slider right above
            Gauge(device, level, LocalContext.current.iconOf(device), GaugeShape.LINE, scaleStyle)
            Text(
                if (level == null) "Lance la surveillance pour voir sa position actuelle sur cette échelle."
                else "En ce moment : ${format.of(device, level)} (${format.other(device, level)})",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Limit(label: String, format: LevelFormat, device: Device, rssi: Int, align: Alignment.Horizontal, modifier: Modifier) {
    val textAlign = if (align == Alignment.End) TextAlign.End else TextAlign.Start
    Column(modifier, horizontalAlignment = align) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = textAlign)
        Text(format.of(device, rssi), style = MaterialTheme.typography.titleLargeEmphasized)
        Text(format.other(device, rssi), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val scaleStyle = GaugeStyle(thickness = 16, gap = 4, toScale = true, marker = GaugeMarker.BAR, markerSize = 48)

package com.alexis.btfar.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alexis.btfar.BleScanService
import com.alexis.btfar.Device
import com.alexis.btfar.GaugeShape
import com.alexis.btfar.EventLog
import com.alexis.btfar.MonitorState
import com.alexis.btfar.MonitorState.Mode
import com.alexis.btfar.MonitorState.Problem
import com.alexis.btfar.R
import com.alexis.btfar.Settings
import java.text.DateFormat
import java.util.Date

/** What the screens can ask of the app as a whole. */
class AppActions(
    val requestPermissions: () -> Unit = {},
    val setMonitoring: (Boolean) -> Unit = {},
    val addDevice: () -> Unit = {},
    val openDevice: (String) -> Unit = {},
    val openHistory: () -> Unit = {},
    val openAdvanced: () -> Unit = {},
    val openDisplay: () -> Unit = {},
)

/** Live measurements: how far each device is, its signal over time and what happened lately. */
@Composable
fun AnalyseScreen(actions: AppActions) {
    val ctx = LocalContext.current
    rememberResumeTick() // permissions may have changed in the system settings
    val devices by Settings.devices.collectAsStateWithLifecycle()
    val snapshot by MonitorState.snapshot.collectAsStateWithLifecycle()
    val enabled by Settings.enabled.collectAsStateWithLifecycle()
    val events by EventLog.entries.collectAsStateWithLifecycle()
    val format = rememberLevelFormat()
    var selected by rememberSaveable { mutableStateOf("") }
    val device = devices.firstOrNull { it.ble == selected } ?: devices.firstOrNull()
    val allowed = ctx.hasBluetoothPermissions()

    AppScreen("Distance", actions = {
        IconButton(onClick = actions.openDisplay, shapes = IconButtonDefaults.shapes()) {
            Icon(painterResource(R.drawable.ic_tune), contentDescription = "Personnaliser l'affichage")
        }
    }) {
        if (!allowed) item {
            ItemGroup({
                ActionItem(it, "Autoriser le Bluetooth", "Indispensable pour mesurer la distance des appareils.", R.drawable.ic_bluetooth, onClick = actions.requestPermissions)
            })
        }
        if (device == null) {
            item { NoDevice(allowed, actions) }
        } else {
            if (devices.size > 1) item { DeviceTabs(devices, device) { selected = it } }
            item { StatusCard(device, devices.size == 1, snapshot, enabled, allowed, format, actions) }
            item { SectionHeader("60 dernières secondes") }
            item { SignalCard(device, snapshot, format) }
        }
        if (events.isNotEmpty()) {
            item { SectionHeader("Activité récente") }
            item {
                ItemGroup(
                    *events.take(3).toItems { e, shapes -> EventItem(shapes, e) },
                    { ActionItem(it, "Tout l'historique", icon = R.drawable.ic_history, onClick = actions.openHistory) },
                )
            }
        }
    }
}

@Composable
private fun NoDevice(allowed: Boolean, actions: AppActions) {
    Surface(shape = MaterialTheme.shapes.extraLargeIncreased, color = MaterialTheme.colorScheme.surfaceBright) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ZoneShape(Zone.NEAR, turning = false, icon = R.drawable.ic_headphones)
            Text("Aucun appareil surveillé", style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center)
            Text(
                "Ajoute un casque, une montre ou une enceinte : l'app mesure sa distance, puis le déconnecte quand il s'éloigne et le reconnecte quand il revient.",
                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BigButton("Ajouter un appareil", R.drawable.ic_add, enabled = allowed, onClick = actions.addDevice)
        }
    }
}

@Composable
private fun DeviceTabs(devices: List<Device>, current: Device, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        devices.forEach { d ->
            ToggleButton(checked = d.ble == current.ble, onCheckedChange = { onSelect(d.ble) }) { Text(d.displayName, maxLines = 1) }
        }
    }
}

@Composable
private fun StatusCard(
    device: Device,
    showName: Boolean,
    snapshot: MonitorState.Snapshot,
    enabled: Boolean,
    allowed: Boolean,
    format: LevelFormat,
    actions: AppActions,
) {
    val ctx = LocalContext.current
    val live = snapshot.of(device)
    val level = live.level.takeIf { snapshot.mode == Mode.SCANNING && device.enabled }
    val zone = device.zoneOf(level)
    val serviceStarting = enabled && (snapshot.mode == Mode.STOPPED || (snapshot.mode == Mode.ERROR && snapshot.problem == null))
    val waitingFirstSample = snapshot.mode == Mode.SCANNING && live.tracking && live.averageRssi == null && !live.lost
    val starting = allowed && (serviceStarting || waitingFirstSample)

    val (title, detail) = when {
        starting -> "Recherche du signal" to null
        snapshot.mode == Mode.STOPPED -> "Surveillance arrêtée" to "Lance-la pour mesurer la distance."
        snapshot.mode == Mode.PAUSED -> "En pause" to "Reprise automatique à ${time(Settings.pausedUntil.value)}."
        !device.enabled -> "Appareil ignoré" to "Réactive-le dans sa fiche, section Appareils."
        snapshot.mode == Mode.ERROR -> when (snapshot.problem) {
            Problem.BLUETOOTH_OFF -> "Bluetooth désactivé" to "Active-le pour reprendre la mesure."
            Problem.NO_PERMISSION -> "Autorisation manquante" to "Autorise le Bluetooth pour reprendre la mesure."
            Problem.SCAN_FAILED -> "Scan refusé par Android" to "Nouvel essai automatique dans quelques secondes."
            else -> "Aucun appareil actif" to "Réactive un appareil dans la section Appareils."
        }
        !live.tracking -> "Pas connecté" to "La mesure démarre dès qu'il se connecte au téléphone."
        level == null -> "Aucun signal" to "Rien reçu depuis quelques secondes."
        else -> zone.label to null
    }

    val shape by Settings.gaugeShape.collectAsStateWithLifecycle()
    val styles by Settings.gaugeStyles.collectAsStateWithLifecycle()
    val style = styles.getValue(shape)
    val limits = "Retour sous ${format.of(device, device.nearDbm)}, départ au-delà de ${format.of(device, device.farDbm)}"

    Surface(shape = MaterialTheme.shapes.extraLargeIncreased, color = MaterialTheme.colorScheme.surfaceBright) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // With several devices, the selected tab right above already says which one this is
            if (showName) Text(device.displayName, style = MaterialTheme.typography.titleMediumEmphasized)
            val distance = @Composable {
                if (level != null) OneLineText(format.of(device, level), MaterialTheme.typography.displayMediumEmphasized)
            }
            when {
                starting -> LoadingIndicator(Modifier.size(128.dp))
                snapshot.mode == Mode.SCANNING && live.tracking && device.enabled -> Gauge(
                    device, level, ctx.iconOf(device), shape, style,
                    Modifier.semantics { contentDescription = limits }, inside = distance,
                )
                else -> ZoneShape(Zone.NONE, turning = false, icon = ctx.iconOf(device))
            }
            if (shape != GaugeShape.DIAL) distance()
            if (level != null) {
                ZonePill(zone, title)
                // A disconnected headset is still measured, to notice its return: say which it is
                when (live.connected) {
                    true -> if (live.held) "Reconnecté alors qu'il est loin : laissé connecté jusqu'à son retour" else "Connecté au téléphone"
                    false -> "Déconnecté du téléphone, son retour est surveillé"
                    null -> null
                }?.let {
                    Text(it, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                detail?.let { Text(it, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center) }
            }
            if (level != null && style.legend) GaugeLegend(device, level, style, format)
            when {
                snapshot.problem == Problem.BLUETOOTH_OFF && allowed ->
                    BigButton("Activer le Bluetooth", R.drawable.ic_bluetooth) { ctx.requestBluetoothOn() }
                !enabled -> BigButton("Lancer la surveillance", R.drawable.ic_play_arrow_filled, enabled = allowed) { actions.setMonitoring(true) }
                else -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val m = Modifier.weight(1f).heightIn(min = 56.dp)
                    if (snapshot.mode == Mode.PAUSED) Button(onClick = { BleScanService.resume(ctx) }, shapes = ButtonDefaults.shapes(), modifier = m) {
                        ButtonIcon(R.drawable.ic_play_arrow_filled)
                        Text("Reprendre")
                    } else FilledTonalButton(onClick = { BleScanService.pause(ctx) }, shapes = ButtonDefaults.shapes(), modifier = m) {
                        ButtonIcon(R.drawable.ic_pause_filled)
                        Text("Pause 1 h")
                    }
                    OutlinedButton(
                        onClick = { actions.setMonitoring(false) }, shapes = ButtonDefaults.shapes(), modifier = m,
                    ) {
                        ButtonIcon(R.drawable.ic_stop_filled)
                        Text("Arrêter")
                    }
                }
            }
        }
    }
}

/** The zone in words; announced when it changes, unlike each measurement. */
@Composable
private fun ZonePill(zone: Zone, text: String) {
    val colors = zone.colors()
    val container by animateColorAsState(colors.container, MaterialTheme.motionScheme.slowEffectsSpec(), label = "zone")
    Surface(shape = CircleShape, color = container, contentColor = colors.content) {
        Text(
            text, style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun SignalCard(device: Device, snapshot: MonitorState.Snapshot, format: LevelFormat) {
    val live = snapshot.of(device)
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceBright) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RssiChart(live.points, device, format)
            Text(
                live.level?.let { "Lissé : $it dBm · brut : ${live.lastRssi ?: it} dBm" } ?: "Aucune mesure en ce moment.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun BigButton(text: String, icon: Int, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, shapes = ButtonDefaults.shapes(), enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        ButtonIcon(icon)
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

private fun time(millis: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(millis))

package com.alexis.btfar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alexis.btfar.BleScanService
import com.alexis.btfar.Distance
import com.alexis.btfar.EventLog
import com.alexis.btfar.MonitorState
import com.alexis.btfar.MonitorState.Mode
import com.alexis.btfar.ProximityEngine
import com.alexis.btfar.Settings
import java.text.DateFormat
import java.util.Date

@Composable
fun LiveTab(onToggle: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val snap by MonitorState.snapshot.collectAsStateWithLifecycle()
    val enabled by Settings.enabled.collectAsStateWithLifecycle()
    val threshold by Settings.thresholdDbm.collectAsStateWithLifecycle()
    val hysteresis by Settings.hysteresisDb.collectAsStateWithLifecycle()
    val txPower by Settings.txPower1m.collectAsStateWithLifecycle()
    val pausedUntil by Settings.pausedUntil.collectAsStateWithLifecycle()
    val events by EventLog.entries.collectAsStateWithLifecycle()
    val deviceName by Settings.deviceName.collectAsStateWithLifecycle()

    val average = snap.averageRssi.takeIf { snap.mode == Mode.SCANNING && !snap.lost }
    val near = threshold + hysteresis
    val label = when {
        average == null -> "Pas de signal"
        average > near -> "Proche · " + Distance.format(Distance.estimateMeters(average, txPower))
        average < threshold -> "Loin · " + Distance.format(Distance.estimateMeters(average, txPower))
        else -> "Entre-deux · " + Distance.format(Distance.estimateMeters(average, txPower))
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SectionCard(deviceName.ifBlank { "Casque" }) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Surveillance", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Switch(checked = enabled, onCheckedChange = onToggle)
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Radar(average, threshold, near, label)
            }
            Text(
                when (snap.mode) {
                    Mode.STOPPED -> "Surveillance arrêtée"
                    Mode.PAUSED -> "En pause jusqu'à ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(pausedUntil))}"
                    Mode.WAITING_HEADSET -> "En attente de la connexion du casque (scan coupé pour la batterie)"
                    Mode.ERROR -> snap.error ?: "Erreur"
                    Mode.SCANNING -> if (snap.lost) "Casque introuvable : aucun signal" else "Dernière mesure : ${snap.lastRssi ?: "—"} dBm"
                },
            )
            Text(
                "État : " + when (snap.state) {
                    ProximityEngine.State.UNKNOWN -> "en observation"
                    ProximityEngine.State.NEAR -> "NEAR (proche)"
                    ProximityEngine.State.FAR -> "FAR (loin)"
                },
                style = MaterialTheme.typography.bodySmall,
            )
            if (snap.mode == Mode.PAUSED) Button(onClick = { BleScanService.resume(ctx) }) { Text("Reprendre") }
        }

        SectionCard("60 dernières secondes") {
            RssiChart(snap.points, threshold, near)
            Text("Ligne : moyenne · points : mesures · rouge : seuil FAR ($threshold) · vert : seuil NEAR ($near)", style = MaterialTheme.typography.bodySmall)
        }

        events.firstOrNull()?.let {
            SectionCard("Dernier événement") {
                Text("${DateFormat.getTimeInstance(DateFormat.MEDIUM).format(Date(it.time))} · ${it.text}")
            }
        }
    }
}

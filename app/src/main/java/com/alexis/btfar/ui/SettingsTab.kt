package com.alexis.btfar.ui

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alexis.btfar.MonitorTileService
import com.alexis.btfar.Settings
import kotlin.math.roundToInt

@Composable
private fun SettingSlider(label: String, value: Int, range: IntRange, step: Int = 1, onChange: (Int) -> Unit) {
    Column {
        Text(label)
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange((it / step).roundToInt() * step) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first) / step - 1,
        )
    }
}

@Composable
private fun SwitchRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(description, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun SettingsTab(requestPermissions: () -> Unit) {
    val ctx = LocalContext.current
    rememberResumeTick() // re-reads permissions and battery state when coming back
    val threshold by Settings.thresholdDbm.collectAsStateWithLifecycle()
    val hysteresis by Settings.hysteresisDb.collectAsStateWithLifecycle()
    val dwell by Settings.farDwellSec.collectAsStateWithLifecycle()
    val cooldown by Settings.cooldownSec.collectAsStateWithLifecycle()
    val window by Settings.windowSize.collectAsStateWithLifecycle()
    val lost by Settings.lostSec.collectAsStateWithLifecycle()
    val onlyConnected by Settings.onlyWhenConnected.collectAsStateWithLifecycle()
    val onBoot by Settings.startOnBoot.collectAsStateWithLifecycle()
    var calibrating by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    val missing = ctx.missingPermissions()
    val exempt = ctx.batteryExempt()

    if (calibrating) CalibrationDialog(onDismiss = { calibrating = false })

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (missing.isNotEmpty() || !exempt) {
            SectionCard("À autoriser") {
                if (missing.isNotEmpty()) Button(onClick = requestPermissions, Modifier.fillMaxWidth()) { Text("Autoriser Bluetooth et notifications") }
                if (!exempt) OutlinedButton(
                    onClick = { ctx.startActivity(Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))) },
                    Modifier.fillMaxWidth(),
                ) { Text("Exempter de l'optimisation batterie") }
            }
        }

        SectionCard("Seuils") {
            SettingSlider("FAR sous $threshold dBm · NEAR au-dessus de ${threshold + hysteresis} dBm", threshold, Settings.MIN_THRESHOLD_DBM..Settings.MAX_THRESHOLD_DBM) { Settings.setThreshold(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { calibrating = true }) { Text("Calibrer") }
                TextButton(onClick = { Settings.setThreshold(Settings.DEFAULT_THRESHOLD_DBM) }) { Text("Défaut (-85)") }
            }
        }

        SectionCard("Batterie et démarrage") {
            SwitchRow(
                "Scanner seulement si le casque est connecté",
                "Aucun scan quand le casque n'est pas connecté au téléphone (sauf pour le reconnecter après un FAR).",
                onlyConnected,
            ) { Settings.setOnlyWhenConnected(it) }
            SwitchRow("Relancer au démarrage du téléphone", "Si la surveillance était active.", onBoot) { Settings.setStartOnBoot(it) }
        }

        SectionCard("Raccourcis") {
            Text("Une tuile « BT Far » dans les réglages rapides active ou coupe la surveillance. La notification propose aussi « Pause 1 h » et « Arrêter ».", style = MaterialTheme.typography.bodySmall)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                OutlinedButton(onClick = {
                    ctx.getSystemService(StatusBarManager::class.java).requestAddTileService(
                        ComponentName(ctx, MonitorTileService::class.java),
                        "BT Far",
                        Icon.createWithResource(ctx, android.R.drawable.stat_sys_data_bluetooth),
                        ctx.mainExecutor,
                    ) {}
                }) { Text("Ajouter la tuile") }
            } else {
                Text("Ajoute-la en modifiant tes réglages rapides.", style = MaterialTheme.typography.bodySmall)
            }
        }

        SectionCard("Réglages avancés") {
            TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Masquer" else "Afficher") }
            if (advanced) {
                SettingSlider("Délai sous le seuil avant FAR : $dwell s", dwell, 3..60) { Settings.setFarDwellSec(it) }
                SettingSlider("Un FAR au plus toutes les $cooldown s", cooldown, 0..300, step = 10) { Settings.setCooldownSec(it) }
                SettingSlider("Moyenne sur $window mesure(s)", window, 1..15) { Settings.setWindowSize(it) }
                SettingSlider("Écart NEAR : +$hysteresis dB au-dessus du seuil FAR", hysteresis, 3..20) { Settings.setHysteresisDb(it) }
                SettingSlider("Sans signal pendant $lost s = hors de portée", lost, 5..60) { Settings.setLostSec(it) }
                TextButton(onClick = { Settings.resetAdvanced() }) { Text("Valeurs par défaut") }
            }
        }
    }
}

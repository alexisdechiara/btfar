package com.alexis.btfar.ui

import android.Manifest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alexis.btfar.Actions
import com.alexis.btfar.EventLog
import com.alexis.btfar.MonitorState
import com.alexis.btfar.ProximityEngine
import com.alexis.btfar.Settings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeadsetTab(requestPermissions: () -> Unit) {
    val ctx = LocalContext.current
    val mac by Settings.mac.collectAsStateWithLifecycle()
    val name by Settings.deviceName.collectAsStateWithLifecycle()
    val audioMac by Settings.audioMac.collectAsStateWithLifecycle()
    val audioName by Settings.audioName.collectAsStateWithLifecycle()
    val method by Settings.method.collectAsStateWithLifecycle()
    val events by EventLog.entries.collectAsStateWithLifecycle()

    var showBle by remember { mutableStateOf(false) }
    var showBonded by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    var manualMac by remember { mutableStateOf(mac) }
    var manualError by remember { mutableStateOf(false) }
    var autoMatch by remember { mutableStateOf<String?>(null) }

    fun needPermission(permission: String): Boolean {
        if (ctx.hasPermission(permission)) return false
        requestPermissions()
        return true
    }

    if (showBle) BlePickerDialog(onDismiss = { showBle = false }) { d ->
        showBle = false
        Settings.setDevice(d.address, d.name.orEmpty())
        manualMac = d.address
        // The paired (audio) entry usually has the same name: use it for the disconnection
        val match = ctx.bondedDevices().firstOrNull { d.name != null && it.second == d.name }
        if (match != null) Settings.setAudioDevice(match.first, match.second)
        autoMatch = match?.let { "Appareil audio trouvé automatiquement : ${it.second}" }
        EventLog.add("Casque choisi : ${d.name ?: d.address}")
    }
    if (showBonded) BondedPickerDialog(onDismiss = { showBonded = false }) { address, n ->
        showBonded = false
        Settings.setAudioDevice(address, n)
        autoMatch = null
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SectionCard("Casque surveillé") {
            if (mac.isBlank()) Text("Aucun casque choisi.")
            else {
                Text(name.ifBlank { "Casque" }, fontWeight = FontWeight.SemiBold)
                Text(mac, style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = { if (!needPermission(Manifest.permission.BLUETOOTH_SCAN)) showBle = true }) { Text("Choisir mon casque") }
            TextButton(onClick = { manual = !manual }) { Text(if (manual) "Masquer la saisie manuelle" else "Saisir l'adresse à la main") }
            if (manual) {
                OutlinedTextField(
                    value = manualMac,
                    onValueChange = { manualMac = it; manualError = false },
                    label = { Text("Adresse MAC BLE") },
                    placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                    isError = manualError,
                    supportingText = { if (manualError) Text("Format attendu : AA:BB:CC:DD:EE:FF") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = {
                    val n = Settings.normalizeMac(manualMac)
                    if (n == null) manualError = true else { Settings.setDevice(n, name); manualMac = n }
                }) { Text("Enregistrer") }
            }
        }

        SectionCard("Appareil audio à déconnecter") {
            Text(
                "Adresse Bluetooth « classique » du casque, souvent différente de son adresse BLE.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (audioMac.isBlank()) Text("Non choisi : l'adresse BLE sera utilisée.")
            else {
                Text(audioName.ifBlank { "Casque" }, fontWeight = FontWeight.SemiBold)
                Text(audioMac, style = MaterialTheme.typography.bodySmall)
            }
            autoMatch?.let { Text(it, color = NearColor) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { if (!needPermission(Manifest.permission.BLUETOOTH_CONNECT)) showBonded = true }) { Text("Choisir parmi les appairés") }
                if (audioMac.isNotBlank()) TextButton(onClick = { Settings.setAudioDevice("", "") }) { Text("Effacer") }
            }
        }

        SectionCard("Déconnexion au FAR, reconnexion au NEAR") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Settings.METHOD_OFF to "Aucune",
                    Settings.METHOD_SHIZUKU to "Shizuku",
                    Settings.METHOD_ROOT to "Root",
                    Settings.METHOD_MACRODROID to "MacroDroid",
                ).forEach { (value, label) ->
                    FilterChip(selected = method == value, onClick = { Settings.setMethod(value) }, label = { Text(label) })
                }
            }
            Text(
                when (method) {
                    Settings.METHOD_SHIZUKU -> "BT Far déconnecte le casque lui-même grâce à Shizuku (sans root)."
                    Settings.METHOD_ROOT -> "BT Far déconnecte le casque avec les droits root : téléphone rooté requis (Magisk, KernelSU…). Accepte la demande root au premier essai."
                    Settings.METHOD_MACRODROID -> "BT Far envoie seulement les signaux ; MacroDroid fait la déconnexion."
                    else -> "Seuls les signaux FAR / NEAR sont envoyés (pour Tasker, Automate…)."
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }

        when (method) {
            Settings.METHOD_SHIZUKU -> ShizukuGuide()
            Settings.METHOD_MACRODROID -> MacroDroidGuide()
        }

        SectionCard("Tester sans bouger") {
            Text("Envoie FAR ou NEAR tout de suite, avec la déconnexion ou la reconnexion choisie.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { Actions.fire(ctx, ProximityEngine.Action.FAR, MonitorState.snapshot.value.averageRssi, simulated = true) }) { Text("Simuler FAR") }
                OutlinedButton(onClick = { Actions.fire(ctx, ProximityEngine.Action.NEAR, MonitorState.snapshot.value.averageRssi, simulated = true) }) { Text("Simuler NEAR") }
            }
            events.take(3).forEach { Text(it.text, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

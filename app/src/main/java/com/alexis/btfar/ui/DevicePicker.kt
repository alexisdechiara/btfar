package com.alexis.btfar.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

data class FoundDevice(val address: String, val name: String?, val rssi: Int, val seenAt: Long)

/** Paired (classic) devices with their names; empty without BLUETOOTH_CONNECT. */
@SuppressLint("MissingPermission")
fun android.content.Context.bondedDevices(): List<Pair<String, String>> = try {
    (getSystemService(BluetoothManager::class.java).adapter?.bondedDevices ?: emptySet())
        .map { it.address to (it.name ?: it.address) }
        .sortedBy { it.second.lowercase() }
} catch (_: SecurityException) {
    emptyList()
}

/*
 * Live list of the BLE devices around, strongest first, so the headset can be picked without
 * typing its address. Devices not heard for 10 s are dropped. The list refreshes twice a second
 * rather than on every advertisement to keep the dialog readable.
 */
@SuppressLint("MissingPermission")
@Composable
fun BlePickerDialog(onDismiss: () -> Unit, onPick: (FoundDevice) -> Unit) {
    val ctx = LocalContext.current
    val found = remember { mutableStateMapOf<String, FoundDevice>() }
    val buffer = remember { HashMap<String, FoundDevice>() }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    DisposableEffect(Unit) {
        val scanner = ctx.getSystemService(BluetoothManager::class.java).adapter?.bluetoothLeScanner
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: try { result.device.name } catch (_: SecurityException) { null }
                synchronized(buffer) {
                    val previous = buffer[result.device.address]
                    buffer[result.device.address] = FoundDevice(result.device.address, name ?: previous?.name, result.rssi, SystemClock.elapsedRealtime())
                }
            }
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try { scanner?.startScan(null, settings, callback) } catch (_: SecurityException) {}
        onDispose { try { scanner?.stopScan(callback) } catch (_: Exception) {} }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            now = SystemClock.elapsedRealtime()
            synchronized(buffer) {
                buffer.values.removeAll { now - it.seenAt > 10_000 }
                found.clear()
                found.putAll(buffer)
            }
        }
    }

    val sorted = found.values.sortedWith(compareByDescending<FoundDevice> { it.name != null }.thenByDescending { it.rssi })
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
        title = { Text("Choisir le casque") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Approche le casque du téléphone : le tien est celui dont le signal monte. Les appareils nommés sont en haut.")
                LinearProgressIndicator(Modifier.fillMaxWidth())
                if (sorted.isEmpty()) Text("Recherche en cours…", style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(sorted, key = { it.address }) { d ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(d) }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(d.name ?: "Appareil sans nom", fontWeight = FontWeight.SemiBold)
                                Text(d.address, style = MaterialTheme.typography.bodySmall)
                            }
                            Text("${d.rssi} dBm", fontWeight = FontWeight.Bold)
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
    )
}

@Composable
fun BondedPickerDialog(onDismiss: () -> Unit, onPick: (String, String) -> Unit) {
    val ctx = LocalContext.current
    val devices = remember { ctx.bondedDevices() }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
        title = { Text("Appareil audio appairé") },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                if (devices.isEmpty()) item { Text("Aucun appareil appairé (ou autorisation Bluetooth manquante).") }
                items(devices, key = { it.first }) { (address, name) ->
                    Column(Modifier.fillMaxWidth().clickable { onPick(address, name) }.padding(vertical = 10.dp)) {
                        Text(name, fontWeight = FontWeight.SemiBold)
                        Text(address, style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                }
            }
        },
    )
}

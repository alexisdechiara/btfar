package com.alexis.btfar.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alexis.btfar.Device
import com.alexis.btfar.DeviceNames
import com.alexis.btfar.R
import com.alexis.btfar.Settings
import kotlinx.coroutines.delay

@Composable
fun AppSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmallEmphasized, modifier = Modifier.padding(horizontal = 12.dp).semantics { heading() })
            content()
        }
    }
}

data class FoundDevice(val address: String, val name: String?, val rssi: Int, val seenAt: Long, val rotating: Boolean)

/** True for the addresses that a device changes every few minutes: it cannot be recognized later. */
private fun rotates(device: BluetoothDevice): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
        device.addressType == BluetoothDevice.ADDRESS_TYPE_RANDOM &&
        device.address.substring(0, 2).toInt(16) shr 6 != 0b11

/** Scans while on screen. Devices keep the order in which they appeared, so rows never jump under the finger. */
@SuppressLint("MissingPermission")
@Composable
private fun rememberNearbyDevices(): List<FoundDevice> {
    val ctx = LocalContext.current
    var shown by remember { mutableStateOf(emptyList<FoundDevice>()) }
    val buffer = remember { LinkedHashMap<String, FoundDevice>() }
    DisposableEffect(Unit) {
        val scanner = ctx.getSystemService(BluetoothManager::class.java).adapter?.bluetoothLeScanner
        // Callbacks arrive on the main thread, like the composition: no locking needed
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: try { result.device.name } catch (_: SecurityException) { null }
                val address = result.device.address
                buffer[address] = FoundDevice(address, name ?: buffer[address]?.name, result.rssi, SystemClock.elapsedRealtime(), rotates(result.device))
            }
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try { scanner?.startScan(null, settings, callback) } catch (_: SecurityException) {}
        onDispose {
            try { scanner?.stopScan(callback) } catch (_: SecurityException) {} catch (_: IllegalStateException) {}
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            val now = SystemClock.elapsedRealtime()
            buffer.values.removeAll { now - it.seenAt > 15_000 }
            shown = buffer.values.toList()
        }
    }
    return shown
}

/** Picks a nearby device to monitor; those already paired with the phone come first. */
@Composable
fun AddDeviceSheet(onDismiss: () -> Unit, onPick: (Device) -> Unit) {
    val ctx = LocalContext.current
    val found = rememberNearbyDevices()
    val bonded = remember { ctx.bondedDevices() }
    AppSheet("Ajouter un appareil", onDismiss) { AddDeviceContent(found, bonded, onPick) }
}

@Composable
fun AddDeviceContent(found: List<FoundDevice>, bonded: List<Pair<String, String>>, onPick: (Device) -> Unit) {
    var showUnnamed by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    val devices by Settings.devices.collectAsStateWithLifecycle()
    val known = devices.map { it.ble }.toSet()
    fun paired(d: FoundDevice) = bonded.firstOrNull { it.first == d.address } ?: DeviceNames.match(d.name, bonded)
    val (mine, others) = found.filter { it.address !in known }.partition { paired(it) != null }
    val (named, unnamed) = others.partition { !it.name.isNullOrBlank() && !it.rotating }

    Footnote("Allume l'appareil et garde-le près du téléphone. Seuls ceux qui émettent en Bluetooth LE peuvent être mesurés.")
    LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 12.dp))
    if (mine.isNotEmpty()) {
        SectionHeader("Appairés à ce téléphone")
        FoundGroup(mine, ::paired, onPick)
    }
    if (named.isNotEmpty()) {
        SectionHeader("À proximité")
        FoundGroup(named, ::paired, onPick)
    }
    if (unnamed.isNotEmpty()) {
        TextButton(onClick = { showUnnamed = !showUnnamed }, shapes = ButtonDefaults.shapes()) {
            Text(if (showUnnamed) "Masquer les appareils non reconnus" else "Voir les appareils non reconnus (${unnamed.size})")
        }
        if (showUnnamed) FoundGroup(unnamed, ::paired, onPick)
    }
    TextButton(onClick = { manual = !manual }, shapes = ButtonDefaults.shapes()) { Text("Saisir une adresse") }
    if (manual) ManualAddress(onPick)
}

@Composable
private fun FoundGroup(list: List<FoundDevice>, paired: (FoundDevice) -> Pair<String, String>?, onPick: (Device) -> Unit) {
    val ctx = LocalContext.current
    val format = rememberLevelFormat()
    ItemGroup(*list.toItems { d, shapes ->
        val pair = paired(d)
        val device = Device(
            ble = d.address, name = d.name ?: pair?.second.orEmpty(),
            audioMac = pair?.first.orEmpty(), audioName = pair?.second.orEmpty(),
        )
        val where = format.of(device, d.rssi)
        ActionItem(
            shapes,
            if (device.name.isBlank()) "Appareil sans nom" else device.displayName,
            when {
                pair != null -> where
                d.rotating -> "$where · adresse changeante, suivi impossible"
                else -> "$where · non appairé, mesure seulement"
            },
            ctx.iconOf(device),
            enabled = !d.rotating || pair != null,
            trailing = R.drawable.ic_add,
        ) { onPick(device) }
    })
}

@Composable
private fun ManualAddress(onPick: (Device) -> Unit) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it; error = false },
        label = { Text("Adresse Bluetooth LE") },
        placeholder = { Text("AA:BB:CC:DD:EE:FF") },
        isError = error,
        supportingText = { if (error) Text("Il faut six paires de chiffres ou de lettres de A à F, par exemple AA:BB:CC:DD:EE:FF.") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = {
            val mac = Settings.normalizeMac(text)
            if (mac == null) error = true else onPick(Device(ble = mac, name = mac))
        },
        shapes = ButtonDefaults.shapes(),
    ) { Text("Ajouter cette adresse") }
}

/** Chooses, among the paired devices, the one to connect and disconnect. */
@Composable
fun PairedDeviceSheet(onDismiss: () -> Unit, onPick: (String, String) -> Unit) {
    val ctx = LocalContext.current
    val devices = remember { ctx.bondedDevices() }
    AppSheet("Appareil à commander", onDismiss) {
        Footnote("C'est l'entrée visible dans les réglages Bluetooth du téléphone. Son adresse diffère souvent de celle qui est mesurée.")
        if (devices.isEmpty()) Footnote("Aucun appareil appairé, ou autorisation Bluetooth manquante.")
        ItemGroup(*devices.toItems { (address, name), shapes ->
            ActionItem(shapes, name, address, R.drawable.ic_bluetooth, trailing = null) { onPick(address, name) }
        })
    }
}

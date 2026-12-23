package com.alexis.btfar.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alexis.btfar.CompanionBridge
import com.alexis.btfar.Device
import com.alexis.btfar.DeviceNames
import com.alexis.btfar.R
import com.alexis.btfar.RangeUnit
import com.alexis.btfar.Settings
import com.alexis.btfar.ShizukuBridge
import com.alexis.btfar.formatLevel

val requiredPermissions = arrayOf(
    Manifest.permission.BLUETOOTH_SCAN,
    Manifest.permission.BLUETOOTH_CONNECT,
    Manifest.permission.POST_NOTIFICATIONS,
)

fun Context.hasPermission(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

fun Context.missingPermissions() = requiredPermissions.filterNot { hasPermission(it) }

fun Context.hasBluetoothPermissions() =
    hasPermission(Manifest.permission.BLUETOOTH_SCAN) && hasPermission(Manifest.permission.BLUETOOTH_CONNECT)

fun Context.batteryExempt() =
    getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

fun Context.isInstalled(pkg: String) = try {
    packageManager.getPackageInfo(pkg, 0); true
} catch (_: PackageManager.NameNotFoundException) {
    false
}

/** Opens the store page of [pkg], or [fallbackUrl] when no store app is present. */
fun Context.openStore(pkg: String, fallbackUrl: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)))
    }
}

fun Context.openApp(pkg: String) {
    packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
}

/** Starts a system settings screen, falling back to the main settings when it does not exist. */
fun Context.openSettings(action: String) {
    try {
        startActivity(Intent(action))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
    }
}

/** Shows the system dialog that turns Bluetooth on; without permission, its settings. */
fun Context.requestBluetoothOn() {
    try {
        startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
    } catch (_: SecurityException) {
        openSettings(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
    }
}

/** Paired devices as (address, name); empty without BLUETOOTH_CONNECT. */
@SuppressLint("MissingPermission")
fun Context.bondedDevices(): List<Pair<String, String>> = try {
    (getSystemService(BluetoothManager::class.java).adapter?.bondedDevices ?: emptySet())
        .map { it.address to (it.name ?: it.address) }
        .sortedBy { it.second.lowercase() }
} catch (_: SecurityException) {
    emptyList()
}

/** A watch, a headset or plain Bluetooth, from what the paired device says it is. */
@DrawableRes
fun Context.iconOf(device: Device): Int = try {
    val type = getSystemService(BluetoothManager::class.java).adapter?.getRemoteDevice(device.target)?.bluetoothClass?.majorDeviceClass
    when {
        type == BluetoothClass.Device.Major.WEARABLE || "watch" in device.displayName.lowercase() -> R.drawable.ic_watch
        type == BluetoothClass.Device.Major.AUDIO_VIDEO || device.audioMac.isNotBlank() -> R.drawable.ic_headphones
        else -> R.drawable.ic_bluetooth
    }
} catch (_: SecurityException) {
    R.drawable.ic_bluetooth
}

/** Fills the paired entry of devices that have none yet, by name. */
fun Context.matchPairedDevices() {
    val missing = Settings.devices.value.filter { it.audioMac.isBlank() }
    if (missing.isEmpty()) return
    val bonded = bondedDevices()
    missing.forEach { d ->
        DeviceNames.match(d.name, bonded)?.let { (address, name) ->
            Settings.updateDevice(d.ble) { it.copy(audioMac = address, audioName = name) }
        }
    }
}

/** Increments every time the screen comes back to the foreground (after a system dialog...). */
@Composable
fun rememberResumeTick(): Int {
    val owner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return tick
}

/** Shizuku status, kept up to date while on screen: it can change without the app leaving it. */
@Composable
fun rememberShizukuStatus(): ShizukuBridge.Status {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    val change by ShizukuBridge.changes.collectAsStateWithLifecycle()
    return remember(tick, change) { ShizukuBridge.status(ctx) }
}

/** Devices still to be allowed in Android, kept up to date while on screen. */
@Composable
fun rememberDevicesToAllow(devices: List<Device>): List<Device> {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    val change by CompanionBridge.changes.collectAsStateWithLifecycle()
    return remember(tick, change, devices) { CompanionBridge.missing(ctx, devices) }
}

/** How to write a signal level, following the unit and the kind of place chosen by the user. */
class LevelFormat(val unit: RangeUnit, private val exponentX10: Int) {
    fun of(device: Device, rssi: Int): String = device.formatLevel(rssi, unit, exponentX10)
    fun other(device: Device, rssi: Int): String =
        device.formatLevel(rssi, if (unit == RangeUnit.DBM) RangeUnit.METERS else RangeUnit.DBM, exponentX10)
}

@Composable
fun rememberLevelFormat(): LevelFormat {
    val unit by Settings.unit.collectAsStateWithLifecycle()
    val exponent by Settings.exponentX10.collectAsStateWithLifecycle()
    return remember(unit, exponent) {
        LevelFormat(RangeUnit.entries.firstOrNull { it.name == unit } ?: RangeUnit.METERS, exponent)
    }
}

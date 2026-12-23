package com.alexis.btfar

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothStatusCodes
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/*
 * Disconnects and reconnects with Android alone. Since Android 17, BluetoothDevice.connect() and
 * disconnect() are open to an app that the user has associated with the device (companion device).
 * The association is accepted once per device, in a system dialog, and survives reboots.
 */
object CompanionBridge {
    private val main = Handler(Looper.getMainLooper())

    private val _changes = MutableStateFlow(0)
    /** Increments when an association is created or removed, to re-read [isAssociated]. */
    val changes: StateFlow<Int> = _changes

    @ChecksSdkIntAtLeast(api = 37)
    fun supported(context: Context): Boolean = Build.VERSION.SDK_INT >= 37 &&
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)

    fun isAssociated(context: Context, mac: String): Boolean =
        supported(context) && association(context, mac) != null

    /** Devices that the app is meant to act on but is not allowed to yet. */
    fun missing(context: Context, devices: List<Device>): List<Device> =
        devices.filter { it.enabled && (it.disconnectWhenFar || it.reconnectWhenNear) && !isAssociated(context, it.target) }

    @RequiresApi(37)
    private fun association(context: Context, mac: String): AssociationInfo? =
        manager(context).myAssociations.firstOrNull { it.deviceMacAddress?.toString().equals(mac, ignoreCase = true) }

    private fun manager(context: Context) = context.getSystemService(CompanionDeviceManager::class.java)

    /** Asks Android to look for [mac]; [onDialog] receives the consent dialog to show. */
    fun associate(context: Context, mac: String, onDialog: (IntentSender) -> Unit, onError: (String) -> Unit) {
        if (!supported(context)) return onError("Android 17 est nécessaire")
        val request = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothDeviceFilter.Builder().setAddress(mac).build())
            .setSingleDevice(true)
            .build()
        try {
            manager(context).associate(request, context.mainExecutor, object : CompanionDeviceManager.Callback() {
                override fun onAssociationPending(intentSender: IntentSender) = onDialog(intentSender)
                override fun onAssociationCreated(associationInfo: AssociationInfo) = _changes.update { it + 1 }
                override fun onFailure(error: CharSequence?) = onError(error?.toString() ?: "appareil introuvable")
            })
        } catch (e: RuntimeException) {
            onError(e.message ?: e.javaClass.simpleName)
        }
    }

    /** Gives the permission back when the device is no longer monitored. */
    fun forget(context: Context, mac: String) {
        if (!supported(context)) return
        association(context, mac)?.let { manager(context).disassociate(it.id) }
        _changes.update { it + 1 }
    }

    /** Runs [op] on the paired device [mac]; [onResult] is called on the main thread. */
    fun run(context: Context, op: LinkOp, mac: String, onResult: (String) -> Unit) {
        when {
            !supported(context) -> onResult("Android 17 est nécessaire")
            !isAssociated(context, mac) -> onResult("appareil pas encore autorisé (onglet Appareils)")
            else -> Thread {
                val result = call(context, op, mac)
                main.post { onResult(result) }
            }.start()
        }
    }

    // Allowed by the association instead of BLUETOOTH_PRIVILEGED, which lint does not know about
    @SuppressLint("MissingPermission")
    @RequiresApi(37)
    private fun call(context: Context, op: LinkOp, mac: String): String = try {
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter
        val device = adapter?.getRemoteDevice(mac)
        when (val code = if (op == LinkOp.DISCONNECT) device?.disconnect() else device?.connect()) {
            null -> "Bluetooth indisponible"
            BluetoothStatusCodes.SUCCESS -> "OK"
            BluetoothStatusCodes.ERROR_BLUETOOTH_NOT_ENABLED -> "le Bluetooth est désactivé"
            BluetoothStatusCodes.ERROR_DEVICE_NOT_BONDED -> "appareil non appairé"
            else -> "refusé (code $code)"
        }
    } catch (e: RuntimeException) {
        "erreur : ${e.message ?: e.javaClass.simpleName}"
    }
}

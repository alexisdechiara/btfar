package com.alexis.btfar

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.AttributionSource
import android.os.Process
import java.lang.reflect.InvocationTargetException

/*
 * Shared by the Shizuku service and the root entry point: BluetoothDevice.connect()/disconnect() are
 * system APIs (Android 13+) acting on every enabled profile of a bonded device. They need
 * BLUETOOTH_PRIVILEGED, held by the shell (Shizuku) and by root, but not by a normal app.
 */
object HeadsetOps {
    /** [method] is "connect" or "disconnect"; returns "OK" or the reason of the failure. */
    fun call(mac: String, method: String): String = try {
        initBluetooth()
        @Suppress("DEPRECATION")
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return "Bluetooth indisponible"
        val device = adapter.getRemoteDevice(mac)
        identify(device)
        // 0 == BluetoothStatusCodes.SUCCESS
        when (val code = BluetoothDevice::class.java.getMethod(method).invoke(device)) {
            0 -> "OK"
            else -> "refusé (code $code)"
        }
    } catch (e: NoSuchMethodException) {
        "fonction absente de cette version d'Android (${e.message?.substringBefore(" [")?.substringAfterLast('.')})"
    } catch (e: Throwable) {
        "erreur : ${(e.cause ?: e).message ?: e.javaClass.simpleName}"
    }

    /**
     * Android only registers the Bluetooth service manager in processes it starts itself as apps.
     * Here the process comes from app_process: without this, there is no adapter at all.
     */
    @SuppressLint("PrivateApi")
    private fun initBluetooth() {
        val initializer = Class.forName("android.bluetooth.BluetoothFrameworkInitializer")
        if (initializer.getMethod("getBluetoothServiceManager").invoke(null) != null) return
        val manager = Class.forName("android.os.BluetoothServiceManager")
        try {
            initializer.getMethod("setBluetoothServiceManager", manager)
                .invoke(null, manager.getDeclaredConstructor().newInstance())
        } catch (e: InvocationTargetException) {
            // Already set by a command running at the same time
            if (e.cause !is IllegalStateException) throw e
        }
    }

    /**
     * The Bluetooth service checks that the package announced by the caller belongs to its uid. Set on
     * the device rather than on the adapter, whose hidden factory changes between Android versions.
     */
    @SuppressLint("SoonBlockedPrivateApi", "PrivateApi", "DiscouragedPrivateApi")
    private fun identify(device: BluetoothDevice) {
        val root = Process.myUid() == Process.ROOT_UID
        val source = AttributionSource.Builder(if (root) Process.SYSTEM_UID else Process.myUid())
            .setPackageName(if (root) "android" else "com.android.shell")
            .build()
        BluetoothDevice::class.java.getMethod("setAttributionSource", AttributionSource::class.java)
            .invoke(device, source)
    }
}

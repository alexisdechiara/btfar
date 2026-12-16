package com.alexis.btfar

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice

/*
 * Shared by the Shizuku service and the root entry point: BluetoothDevice.connect()/disconnect() are
 * system APIs (Android 13+) acting on every enabled profile of a bonded device. They need
 * BLUETOOTH_PRIVILEGED, held by the shell (Shizuku) and by root, but not by a normal app.
 */
object HeadsetOps {
    /** [method] is "connect" or "disconnect"; returns "OK" or the reason of the failure. */
    fun call(mac: String, method: String): String = try {
        @Suppress("DEPRECATION")
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return "Bluetooth indisponible"
        val device = adapter.getRemoteDevice(mac)
        // 0 == BluetoothStatusCodes.SUCCESS
        when (val code = BluetoothDevice::class.java.getMethod(method).invoke(device)) {
            0 -> "OK"
            else -> "refusé (code $code)"
        }
    } catch (e: NoSuchMethodException) {
        "API Bluetooth absente sur cette version d'Android"
    } catch (e: Throwable) {
        "erreur : ${(e.cause ?: e).message ?: e.javaClass.simpleName}"
    }
}

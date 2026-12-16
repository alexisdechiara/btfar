package com.alexis.btfar

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import kotlin.system.exitProcess

/*
 * Runs inside a process started by Shizuku with the shell identity, which holds
 * BLUETOOTH_PRIVILEGED. BluetoothDevice.connect()/disconnect() are system APIs (Android 13+) that
 * act on every enabled profile of a bonded device; they are only reachable by reflection and only
 * with that privilege, which is why a normal app cannot call them.
 */
class HeadsetControlService : IHeadsetControl.Stub() {
    override fun destroy() {
        exitProcess(0)
    }

    override fun disconnect(mac: String): String = invoke(mac, "disconnect")

    override fun connect(mac: String): String = invoke(mac, "connect")

    private fun invoke(mac: String, method: String): String = try {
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

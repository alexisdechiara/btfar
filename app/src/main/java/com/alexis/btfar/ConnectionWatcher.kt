package com.alexis.btfar

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build

/*
 * Tells whether a device is connected to the phone. Audio devices are looked up through the public
 * profile proxies (A2DP, headset, LE Audio); others (watch, keyboard...) have no such proxy, so the
 * hidden BluetoothDevice.isConnected() is tried instead. Needs BLUETOOTH_CONNECT; answers null when
 * it cannot tell, which the service treats as "unknown" and scans anyway.
 */
class ConnectionWatcher(private val context: Context, private val adapter: BluetoothAdapter) {
    private val proxies = mutableMapOf<Int, BluetoothProfile>()

    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            proxies[profile] = proxy
        }

        override fun onServiceDisconnected(profile: Int) {
            proxies.remove(profile)
        }
    }

    fun start() {
        val profiles = mutableListOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) profiles += BluetoothProfile.LE_AUDIO
        profiles.forEach { adapter.getProfileProxy(context, listener, it) }
    }

    fun isConnected(mac: String): Boolean? = try {
        val device = adapter.getRemoteDevice(mac)
        when {
            proxies.values.any { proxy -> proxy.connectedDevices.any { it.address == mac } } -> true
            device.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO ->
                if (proxies.isEmpty()) null else false
            else -> linkUp(device)
        }
    } catch (_: SecurityException) {
        null
    }

    private fun linkUp(device: BluetoothDevice): Boolean? = try {
        BluetoothDevice::class.java.getMethod("isConnected").invoke(device) as? Boolean
    } catch (_: ReflectiveOperationException) {
        null
    }

    fun stop() {
        proxies.forEach { (profile, proxy) -> adapter.closeProfileProxy(profile, proxy) }
        proxies.clear()
    }
}

package com.alexis.btfar

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build

/*
 * Tells whether the headset is connected to the phone for audio, through the public profile
 * proxies (A2DP, headset, LE Audio). Needs BLUETOOTH_CONNECT; answers null while the proxies are
 * not bound yet or without permission, which the service treats as "unknown".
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

    fun isConnected(mac: String): Boolean? {
        if (proxies.isEmpty()) return null
        return try {
            proxies.values.any { proxy -> proxy.connectedDevices.any { it.address == mac } }
        } catch (_: SecurityException) {
            null
        }
    }

    fun stop() {
        proxies.forEach { (profile, proxy) -> adapter.closeProfileProxy(profile, proxy) }
        proxies.clear()
    }
}

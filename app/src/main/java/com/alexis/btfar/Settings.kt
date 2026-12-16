package com.alexis.btfar

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Persisted user settings, exposed as flows so the UI and the running service react live. */
object Settings {
    const val METHOD_OFF = "off"
    const val METHOD_SHIZUKU = "shizuku"
    const val METHOD_ROOT = "root"
    /** Broadcast only: MacroDroid (or Tasker) performs the disconnection. */
    const val METHOD_MACRODROID = "macrodroid"

    const val DEFAULT_THRESHOLD_DBM = -85
    const val MIN_THRESHOLD_DBM = -100
    const val MAX_THRESHOLD_DBM = -50
    /** Expected RSSI at 1 m, used only for the rough distance shown on the radar. */
    const val DEFAULT_TX_POWER_1M = -59

    private lateinit var prefs: SharedPreferences

    private class Str(val key: String, val default: String) {
        val flow = MutableStateFlow(default)
    }

    private class IntPref(val key: String, val default: Int) {
        val flow = MutableStateFlow(default)
    }

    private class BoolPref(val key: String, val default: Boolean) {
        val flow = MutableStateFlow(default)
    }

    private val _mac = Str("mac", "")
    private val _deviceName = Str("deviceName", "")
    private val _audioMac = Str("audioMac", "")
    private val _audioName = Str("audioName", "")
    private val _method = Str("method", METHOD_OFF)
    private val _threshold = IntPref("threshold", DEFAULT_THRESHOLD_DBM)
    private val _farDwellSec = IntPref("farDwellSec", 10)
    private val _cooldownSec = IntPref("cooldownSec", 60)
    private val _windowSize = IntPref("windowSize", 5)
    private val _hysteresisDb = IntPref("hysteresisDb", 10)
    private val _lostSec = IntPref("lostSec", 10)
    private val _txPower1m = IntPref("txPower1m", DEFAULT_TX_POWER_1M)
    private val _enabled = BoolPref("enabled", false)
    private val _onlyWhenConnected = BoolPref("onlyWhenConnected", true)
    private val _startOnBoot = BoolPref("startOnBoot", true)
    /** True after BT Far disconnected the headset: keep scanning so NEAR can reconnect it. */
    private val _awaitingReconnect = BoolPref("awaitingReconnect", false)
    private val _pausedUntil = MutableStateFlow(0L)

    val mac: StateFlow<String> = _mac.flow
    val deviceName: StateFlow<String> = _deviceName.flow
    /** Classic Bluetooth address to disconnect; empty = same as [mac]. */
    val audioMac: StateFlow<String> = _audioMac.flow
    val audioName: StateFlow<String> = _audioName.flow
    val method: StateFlow<String> = _method.flow
    val thresholdDbm: StateFlow<Int> = _threshold.flow
    val farDwellSec: StateFlow<Int> = _farDwellSec.flow
    val cooldownSec: StateFlow<Int> = _cooldownSec.flow
    val windowSize: StateFlow<Int> = _windowSize.flow
    val hysteresisDb: StateFlow<Int> = _hysteresisDb.flow
    val lostSec: StateFlow<Int> = _lostSec.flow
    val txPower1m: StateFlow<Int> = _txPower1m.flow
    val enabled: StateFlow<Boolean> = _enabled.flow
    val onlyWhenConnected: StateFlow<Boolean> = _onlyWhenConnected.flow
    val startOnBoot: StateFlow<Boolean> = _startOnBoot.flow
    val awaitingReconnect: StateFlow<Boolean> = _awaitingReconnect.flow
    /** Wall-clock time (ms) until which monitoring is paused; 0 = not paused. */
    val pausedUntil: StateFlow<Long> = _pausedUntil

    private val strings = listOf(_mac, _deviceName, _audioMac, _audioName, _method)
    private val ints = listOf(_threshold, _farDwellSec, _cooldownSec, _windowSize, _hysteresisDb, _lostSec, _txPower1m)
    private val bools = listOf(_enabled, _onlyWhenConnected, _startOnBoot, _awaitingReconnect)

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("btfar", Context.MODE_PRIVATE)
        strings.forEach { it.flow.value = prefs.getString(it.key, it.default) ?: it.default }
        ints.forEach { it.flow.value = prefs.getInt(it.key, it.default) }
        bools.forEach { it.flow.value = prefs.getBoolean(it.key, it.default) }
        _pausedUntil.value = prefs.getLong("pausedUntil", 0L)
        // Version 1 stored a boolean for Shizuku
        if (!prefs.contains("method") && prefs.getBoolean("useShizuku", false)) setMethod(METHOD_SHIZUKU)
    }

    private fun put(p: Str, v: String) { p.flow.value = v; prefs.edit().putString(p.key, v).apply() }
    private fun put(p: IntPref, v: Int) { p.flow.value = v; prefs.edit().putInt(p.key, v).apply() }
    private fun put(p: BoolPref, v: Boolean) { p.flow.value = v; prefs.edit().putBoolean(p.key, v).apply() }

    fun setDevice(mac: String, name: String) { put(_mac, mac); put(_deviceName, name) }
    fun setMac(value: String) = put(_mac, value)
    fun setAudioDevice(mac: String, name: String) { put(_audioMac, mac); put(_audioName, name) }
    fun setMethod(value: String) = put(_method, value)
    fun setThreshold(value: Int) = put(_threshold, value.coerceIn(MIN_THRESHOLD_DBM, MAX_THRESHOLD_DBM))
    fun setFarDwellSec(value: Int) = put(_farDwellSec, value)
    fun setCooldownSec(value: Int) = put(_cooldownSec, value)
    fun setWindowSize(value: Int) = put(_windowSize, value)
    fun setHysteresisDb(value: Int) = put(_hysteresisDb, value)
    fun setLostSec(value: Int) = put(_lostSec, value)
    fun setTxPower1m(value: Int) = put(_txPower1m, value)
    fun setEnabled(value: Boolean) = put(_enabled, value)
    fun setOnlyWhenConnected(value: Boolean) = put(_onlyWhenConnected, value)
    fun setStartOnBoot(value: Boolean) = put(_startOnBoot, value)
    fun setAwaitingReconnect(value: Boolean) = put(_awaitingReconnect, value)
    fun setPausedUntil(value: Long) {
        _pausedUntil.value = value
        prefs.edit().putLong("pausedUntil", value).apply()
    }

    fun resetAdvanced() {
        setFarDwellSec(10); setCooldownSec(60); setWindowSize(5); setHysteresisDb(10); setLostSec(10)
    }

    fun engineConfig() = EngineConfig(
        windowSize = windowSize.value,
        farDwellMs = farDwellSec.value * 1000L,
        lostAfterMs = lostSec.value * 1000L,
        farCooldownMs = cooldownSec.value * 1000L,
        nearHysteresisDb = hysteresisDb.value,
    )

    /** Address to disconnect/reconnect: the paired (classic) one if known, else the BLE one. */
    fun targetAudioMac(): String? = normalizeMac(audioMac.value) ?: normalizeMac(mac.value)

    private val macRegex = Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$")

    /** Normalizes "aa-bb-cc-dd-ee-ff" / lowercase to "AA:BB:CC:DD:EE:FF"; null when invalid. */
    fun normalizeMac(input: String): String? {
        val s = input.trim().uppercase().replace('-', ':')
        return s.takeIf { macRegex.matches(it) }
    }
}

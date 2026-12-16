package com.alexis.btfar

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Persisted user settings, exposed as flows so the UI and the running service react live. */
object Settings {
    const val DEFAULT_THRESHOLD_DBM = -85
    const val MIN_THRESHOLD_DBM = -100
    const val MAX_THRESHOLD_DBM = -50

    private lateinit var prefs: SharedPreferences

    private val _mac = MutableStateFlow("")
    private val _threshold = MutableStateFlow(DEFAULT_THRESHOLD_DBM)
    private val _enabled = MutableStateFlow(false)
    private val _audioMac = MutableStateFlow("")
    private val _useShizuku = MutableStateFlow(false)

    val mac: StateFlow<String> = _mac
    val thresholdDbm: StateFlow<Int> = _threshold
    val enabled: StateFlow<Boolean> = _enabled
    /** Classic Bluetooth address to disconnect; empty = same as [mac]. */
    val audioMac: StateFlow<String> = _audioMac
    val useShizuku: StateFlow<Boolean> = _useShizuku

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("btfar", Context.MODE_PRIVATE)
        _mac.value = prefs.getString("mac", "") ?: ""
        _threshold.value = prefs.getInt("threshold", DEFAULT_THRESHOLD_DBM)
        _enabled.value = prefs.getBoolean("enabled", false)
        _audioMac.value = prefs.getString("audioMac", "") ?: ""
        _useShizuku.value = prefs.getBoolean("useShizuku", false)
    }

    fun setMac(value: String) {
        _mac.value = value
        prefs.edit().putString("mac", value).apply()
    }

    fun setThreshold(value: Int) {
        val v = value.coerceIn(MIN_THRESHOLD_DBM, MAX_THRESHOLD_DBM)
        _threshold.value = v
        prefs.edit().putInt("threshold", v).apply()
    }

    fun setEnabled(value: Boolean) {
        _enabled.value = value
        prefs.edit().putBoolean("enabled", value).apply()
    }

    fun setAudioMac(value: String) {
        _audioMac.value = value
        prefs.edit().putString("audioMac", value).apply()
    }

    fun setUseShizuku(value: Boolean) {
        _useShizuku.value = value
        prefs.edit().putBoolean("useShizuku", value).apply()
    }

    private val macRegex = Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$")

    /** Normalizes "aa-bb-cc-dd-ee-ff" / lowercase to "AA:BB:CC:DD:EE:FF"; null when invalid. */
    fun normalizeMac(input: String): String? {
        val s = input.trim().uppercase().replace('-', ':')
        return s.takeIf { macRegex.matches(it) }
    }
}

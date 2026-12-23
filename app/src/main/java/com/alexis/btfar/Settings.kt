package com.alexis.btfar

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Persisted user settings, exposed as flows so the UI and the running service react live. */
object Settings {
    const val METHOD_OFF = "off"
    /** Android 17 and later: the user allows the app once per device, see [CompanionBridge]. */
    const val METHOD_COMPANION = "companion"
    const val METHOD_SHIZUKU = "shizuku"
    const val METHOD_ROOT = "root"
    /** Broadcast only: MacroDroid (or Tasker) performs the disconnection. */
    const val METHOD_MACRODROID = "macrodroid"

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

    /** Stored by name; an unknown name (older or newer version) falls back to the default. */
    private class EnumPref<T : Enum<T>>(val key: String, val default: T, val entries: List<T>) {
        val flow = MutableStateFlow(default)
        fun load(prefs: SharedPreferences) {
            val name = prefs.getString(key, null)
            flow.value = entries.firstOrNull { it.name == name } ?: default
        }
    }

    private val _themeMode = EnumPref("themeMode", ThemeMode.AUTO, ThemeMode.entries)
    private val _gaugeShape = EnumPref("distanceView", GaugeShape.RINGS, GaugeShape.entries)
    private val _gaugeStyles = MutableStateFlow(GaugeStyle.mapFromJson(null))
    private val _smoothing = EnumPref("smoothing", Smoothing.NORMAL, Smoothing.entries)
    private val _method = Str("method", METHOD_OFF)
    private val _unit = Str("unit", RangeUnit.METERS.name)
    private val _exponentX10 = IntPref("exponentX10", Distance.Place.HOME.exponentX10)
    private val _farDwellSec = IntPref("farDwellSec", 10)
    private val _cooldownSec = IntPref("cooldownSec", 60)
    private val _windowSize = IntPref("windowSize", 5)
    private val _lostSec = IntPref("lostSec", 20)
    private val _enabled = BoolPref("enabled", false)
    private val _onlyWhenConnected = BoolPref("onlyWhenConnected", true)
    private val _startOnBoot = BoolPref("startOnBoot", true)
    private val _respectManual = BoolPref("respectManual", true)
    private val _slowScanAway = BoolPref("slowScanAway", true)
    private val _pausedUntil = MutableStateFlow(0L)
    private val _devices = MutableStateFlow<List<Device>>(emptyList())

    val devices: StateFlow<List<Device>> = _devices
    val themeMode: StateFlow<ThemeMode> = _themeMode.flow
    val gaugeShape: StateFlow<GaugeShape> = _gaugeShape.flow
    val gaugeStyles: StateFlow<Map<GaugeShape, GaugeStyle>> = _gaugeStyles
    val smoothing: StateFlow<Smoothing> = _smoothing.flow
    val method: StateFlow<String> = _method.flow
    /** A [RangeUnit] name. */
    val unit: StateFlow<String> = _unit.flow
    val exponentX10: StateFlow<Int> = _exponentX10.flow
    val farDwellSec: StateFlow<Int> = _farDwellSec.flow
    val cooldownSec: StateFlow<Int> = _cooldownSec.flow
    /** Only used without smoothing. */
    val windowSize: StateFlow<Int> = _windowSize.flow
    val lostSec: StateFlow<Int> = _lostSec.flow
    val enabled: StateFlow<Boolean> = _enabled.flow
    val onlyWhenConnected: StateFlow<Boolean> = _onlyWhenConnected.flow
    val startOnBoot: StateFlow<Boolean> = _startOnBoot.flow
    /** Leaves alone a device that the user connected again by hand although it is far. */
    val respectManual: StateFlow<Boolean> = _respectManual.flow
    /** Measures less often while the only thing awaited is a return. */
    val slowScanAway: StateFlow<Boolean> = _slowScanAway.flow
    /** Wall-clock time (ms) until which monitoring is paused; 0 = not paused. */
    val pausedUntil: StateFlow<Long> = _pausedUntil

    private val strings = listOf(_method, _unit)
    private val enums = listOf(_themeMode, _gaugeShape, _smoothing)
    private val ints = listOf(_farDwellSec, _cooldownSec, _windowSize, _lostSec, _exponentX10)
    private val bools = listOf(_enabled, _onlyWhenConnected, _startOnBoot, _respectManual, _slowScanAway)

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("btfar", Context.MODE_PRIVATE)
        strings.forEach { it.flow.value = prefs.getString(it.key, it.default) ?: it.default }
        enums.forEach { it.load(prefs) }
        _gaugeStyles.value = GaugeStyle.mapFromJson(prefs.getString("gaugeStyles", null))
        ints.forEach { it.flow.value = prefs.getInt(it.key, it.default) }
        bools.forEach { it.flow.value = prefs.getBoolean(it.key, it.default) }
        _pausedUntil.value = prefs.getLong("pausedUntil", 0L)
        // Version 1 stored a boolean for Shizuku
        if (!prefs.contains("method") && prefs.getBoolean("useShizuku", false)) setMethod(METHOD_SHIZUKU)
        val chosen = method.value.takeIf { prefs.contains("method") }
        val best = bestMethod(chosen, CompanionBridge.supported(context))
        if (best != method.value) setMethod(best)
        val stored = prefs.getString("devices", null)
        if (stored != null) _devices.value = Device.listFromJson(stored) else migrateSingleHeadset()
    }

    /**
     * Since Android 17 the app needs no helper: it is the default there, and replaces Shizuku, which
     * had to be started again after every reboot. The other choices of the user ([chosen]) are kept.
     */
    fun bestMethod(chosen: String?, companionSupported: Boolean): String = when {
        companionSupported && (chosen == null || chosen == METHOD_SHIZUKU) -> METHOD_COMPANION
        !companionSupported && chosen == METHOD_COMPANION -> METHOD_OFF
        else -> chosen ?: METHOD_OFF
    }

    /** Earlier versions knew a single headset, stored as separate keys. */
    private fun migrateSingleHeadset() {
        val mac = normalizeMac(prefs.getString("mac", "").orEmpty()) ?: return
        val far = prefs.getInt("threshold", Device.DEFAULT_FAR_DBM)
        saveDevices(
            listOf(
                Device(
                    ble = mac,
                    name = prefs.getString("deviceName", "").orEmpty(),
                    audioMac = prefs.getString("audioMac", "").orEmpty(),
                    audioName = prefs.getString("audioName", "").orEmpty(),
                    txPower1m = prefs.getInt("txPower1m", Device.DEFAULT_TX_POWER_1M),
                    awaitingReturn = prefs.getBoolean("awaitingReconnect", false),
                ).withLimits(far, far + prefs.getInt("hysteresisDb", 10)),
            ),
        )
    }

    private fun saveDevices(list: List<Device>) {
        _devices.value = list
        prefs.edit().putString("devices", Device.listToJson(list)).apply()
    }

    fun device(ble: String): Device? = _devices.value.firstOrNull { it.ble == ble }

    /** Adds [device], or keeps the existing entry (and its limits) when already monitored. */
    fun addDevice(device: Device) {
        if (device(device.ble) == null) saveDevices(_devices.value + device)
    }

    fun removeDevice(ble: String) = saveDevices(_devices.value.filterNot { it.ble == ble })

    /** Called from the main thread only (UI and service), so read-modify-write is safe. */
    fun updateDevice(ble: String, change: (Device) -> Device) {
        val current = _devices.value
        val next = current.map { if (it.ble == ble) change(it) else it }
        if (next != current) saveDevices(next)
    }

    private fun put(p: Str, v: String) { p.flow.value = v; prefs.edit().putString(p.key, v).apply() }
    private fun put(p: IntPref, v: Int) { p.flow.value = v; prefs.edit().putInt(p.key, v).apply() }
    private fun put(p: BoolPref, v: Boolean) { p.flow.value = v; prefs.edit().putBoolean(p.key, v).apply() }

    private fun <T : Enum<T>> put(p: EnumPref<T>, v: T) { p.flow.value = v; prefs.edit().putString(p.key, v.name).apply() }

    fun setThemeMode(value: ThemeMode) = put(_themeMode, value)
    fun setGaugeShape(value: GaugeShape) = put(_gaugeShape, value)
    fun setGaugeStyle(shape: GaugeShape, style: GaugeStyle) {
        _gaugeStyles.value += shape to style
        prefs.edit().putString("gaugeStyles", GaugeStyle.mapToJson(_gaugeStyles.value)).apply()
    }
    fun setSmoothing(value: Smoothing) = put(_smoothing, value)
    fun setMethod(value: String) = put(_method, value)
    fun setUnit(value: RangeUnit) = put(_unit, value.name)
    fun setExponentX10(value: Int) = put(_exponentX10, value)
    fun setFarDwellSec(value: Int) = put(_farDwellSec, value)
    fun setCooldownSec(value: Int) = put(_cooldownSec, value)
    fun setWindowSize(value: Int) = put(_windowSize, value)
    fun setLostSec(value: Int) = put(_lostSec, value)
    fun setEnabled(value: Boolean) = put(_enabled, value)
    fun setOnlyWhenConnected(value: Boolean) = put(_onlyWhenConnected, value)
    fun setStartOnBoot(value: Boolean) = put(_startOnBoot, value)
    fun setRespectManual(value: Boolean) = put(_respectManual, value)
    fun setSlowScanAway(value: Boolean) = put(_slowScanAway, value)
    fun setPausedUntil(value: Long) {
        _pausedUntil.value = value
        prefs.edit().putLong("pausedUntil", value).apply()
    }

    fun resetAdvanced() {
        setFarDwellSec(10); setCooldownSec(60); setWindowSize(5); setLostSec(20); setSmoothing(Smoothing.NORMAL)
    }

    /** True when the app itself disconnects and reconnects, rather than nobody or another app. */
    fun appDisconnects(method: String): Boolean =
        method == METHOD_COMPANION || method == METHOD_SHIZUKU || method == METHOD_ROOT

    fun engineConfig(device: Device) = EngineConfig(
        smoothing = smoothing.value,
        windowSize = windowSize.value,
        farDwellMs = farDwellSec.value * 1000L,
        lostAfterMs = lostSec.value * 1000L,
        farCooldownMs = cooldownSec.value * 1000L,
        nearHysteresisDb = device.nearDbm - device.farDbm,
    )

    private val macRegex = Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$")

    /** Normalizes "aa-bb-cc-dd-ee-ff" / lowercase to "AA:BB:CC:DD:EE:FF"; null when invalid. */
    fun normalizeMac(input: String): String? {
        val s = input.trim().uppercase().replace('-', ':')
        return s.takeIf { macRegex.matches(it) }
    }
}

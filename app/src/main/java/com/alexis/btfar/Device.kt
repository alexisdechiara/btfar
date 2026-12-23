package com.alexis.btfar

import org.json.JSONArray
import org.json.JSONObject

/*
 * One monitored device with its own rules. [ble] is the address seen by the BLE scan and also the
 * identity of the entry. [audioMac] is the paired (classic) address to connect or disconnect,
 * which often differs from the BLE one.
 */
data class Device(
    val ble: String,
    val name: String,
    val audioMac: String = "",
    val audioName: String = "",
    /** Considered far below this level, near again above [nearDbm]. Always farDbm < nearDbm. */
    val farDbm: Int = DEFAULT_FAR_DBM,
    val nearDbm: Int = DEFAULT_NEAR_DBM,
    /** Signal measured at 1 m (calibration); drives the distance estimate only. */
    val txPower1m: Int = DEFAULT_TX_POWER_1M,
    val calibrated: Boolean = false,
    val disconnectWhenFar: Boolean = true,
    val reconnectWhenNear: Boolean = true,
    val enabled: Boolean = true,
    /** True once it went away because of us: keep scanning so that its return is noticed. */
    val awaitingReturn: Boolean = false,
    /** Strongest steady level measured while connected; null until known. */
    val bestDbm: Int? = null,
) {
    /** [bestDbm], once it was measured close enough to say something about the return limit. */
    private val knownBest: Int? get() = bestDbm?.takeIf { it - RETURN_MARGIN_DB >= farDbm + MIN_GAP_DB }

    /** True when the return limit asks for a stronger signal than this device usually gives. */
    val returnUnlikely: Boolean
        get() = reconnectWhenNear && (knownBest?.let { nearDbm > it - MIN_GAP_DB } ?: (nearDbm > TOUCHING_DBM))

    /** A return limit that this device does reach, when it was measured. */
    val suggestedNearDbm: Int? get() = if (returnUnlikely) knownBest?.let { it - RETURN_MARGIN_DB } else null

    /** Address to connect or disconnect: the paired one if known, else the BLE one. */
    val target: String get() = audioMac.ifBlank { ble }
    val displayName: String get() = DeviceNames.display(name).ifBlank { "Appareil" }

    /** Moves the limits while keeping them in range and far enough apart not to flip-flop. */
    fun withLimits(far: Int, near: Int): Device {
        val f = far.coerceIn(MIN_DBM, MAX_DBM - MIN_GAP_DB)
        return copy(farDbm = f, nearDbm = near.coerceIn(f + MIN_GAP_DB, MAX_DBM))
    }

    fun toJson(): JSONObject = JSONObject()
        .put("ble", ble).put("name", name)
        .put("audioMac", audioMac).put("audioName", audioName)
        .put("farDbm", farDbm).put("nearDbm", nearDbm)
        .put("txPower1m", txPower1m).put("calibrated", calibrated)
        .put("disconnectWhenFar", disconnectWhenFar).put("reconnectWhenNear", reconnectWhenNear)
        .put("enabled", enabled).put("awaitingReturn", awaitingReturn)
        .put("bestDbm", bestDbm)

    companion object {
        const val DEFAULT_FAR_DBM = -85
        const val DEFAULT_NEAR_DBM = -75
        const val DEFAULT_TX_POWER_1M = -59
        const val MIN_DBM = -100
        /** About what a real headset gives against the phone. */
        const val MAX_DBM = -40
        const val MIN_GAP_DB = 3
        /** Room left under the best level, so that a return does not need the very same spot. */
        const val RETURN_MARGIN_DB = 6
        /** Above this, a headset has to be almost against the phone. */
        const val TOUCHING_DBM = -47

        fun fromJson(o: JSONObject) = Device(
            ble = o.getString("ble"),
            name = o.optString("name"),
            audioMac = o.optString("audioMac"),
            audioName = o.optString("audioName"),
            txPower1m = o.optInt("txPower1m", DEFAULT_TX_POWER_1M),
            calibrated = o.optBoolean("calibrated", false),
            disconnectWhenFar = o.optBoolean("disconnectWhenFar", true),
            reconnectWhenNear = o.optBoolean("reconnectWhenNear", true),
            enabled = o.optBoolean("enabled", true),
            awaitingReturn = o.optBoolean("awaitingReturn", false),
            bestDbm = if (o.has("bestDbm")) o.getInt("bestDbm") else null,
        ).withLimits(o.optInt("farDbm", DEFAULT_FAR_DBM), o.optInt("nearDbm", DEFAULT_NEAR_DBM))

        fun listToJson(devices: List<Device>): String = JSONArray(devices.map { it.toJson() }).toString()

        fun listFromJson(text: String): List<Device> = try {
            val a = JSONArray(text)
            (0 until a.length()).map { fromJson(a.getJSONObject(it)) }
        } catch (_: org.json.JSONException) {
            emptyList()
        }
    }
}

/*
 * The same headset often advertises as "LE_INZONE H9 II" over BLE while its paired audio entry is
 * "INZONE H9 II", so names are compared without that prefix.
 */
object DeviceNames {
    private val lePrefix = Regex("^LE[_-]\\s*", RegexOption.IGNORE_CASE)

    fun display(name: String): String = name.trim().replace(lePrefix, "")

    /** Finds the paired (address, name) entry matching a BLE [name]; an exact match wins. */
    fun match(name: String?, bonded: List<Pair<String, String>>): Pair<String, String>? {
        if (name.isNullOrBlank()) return null
        return bonded.firstOrNull { it.second == name }
            ?: bonded.firstOrNull { display(it.second).equals(display(name), ignoreCase = true) }
    }
}

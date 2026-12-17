package com.alexis.btfar

import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * Log-distance path loss model: d = 10 ^ ((txPower1m - rssi) / (10 * n)).
 * Bluetooth gives no real distance: bodies, walls and the orientation easily shift the signal by
 * 10 dB. Calibrating at 1 m and choosing the kind of place ([Place]) narrows it down, but this
 * stays an order of magnitude, always shown with "≈". The rules themselves only use dBm.
 */
object Distance {
    /** Path loss exponent n, times ten to fit an Int preference. */
    enum class Place(val exponentX10: Int, val label: String) {
        OPEN(20, "Dégagé"),
        HOME(25, "Maison"),
        WALLS(32, "Murs épais"),
    }

    fun estimateMeters(rssi: Int, txPower1m: Int, exponentX10: Int = Place.HOME.exponentX10): Double =
        10.0.pow((txPower1m - rssi) / exponentX10.toDouble())

    fun format(meters: Double): String = when {
        meters < 1 -> "moins de 1 m"
        meters < 3 -> "≈ ${"%.1f".format(java.util.Locale.FRANCE, meters)} m"
        meters < 100 -> "≈ ${meters.roundToInt()} m"
        else -> "plus de 100 m"
    }
}

/** How levels are shown everywhere: as an estimated distance or as the raw signal. */
enum class RangeUnit { METERS, DBM }

/** How the distance of a device is drawn. */
enum class DistanceView { RINGS, LINE }

/** [rssi] as the user wants to read it, for this device. */
fun Device.formatLevel(rssi: Int, unit: RangeUnit, exponentX10: Int): String =
    if (unit == RangeUnit.DBM) "$rssi dBm" else Distance.format(Distance.estimateMeters(rssi, txPower1m, exponentX10))

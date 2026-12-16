package com.alexis.btfar

import kotlin.math.pow

/*
 * Log-distance path loss model: d = 10 ^ ((txPower1m - rssi) / (10 * n)).
 * Bodies, walls and the headset orientation easily shift the RSSI by 10 dB, so this is only an
 * order of magnitude, shown with a "~".
 */
object Distance {
    private const val PATH_LOSS_EXPONENT = 2.5

    fun estimateMeters(rssi: Int, txPower1m: Int): Double =
        10.0.pow((txPower1m - rssi) / (10 * PATH_LOSS_EXPONENT))

    fun format(meters: Double): String = when {
        meters < 1 -> "< 1 m"
        meters < 10 -> "~%.1f m".format(meters)
        else -> "~${meters.toInt()} m"
    }
}

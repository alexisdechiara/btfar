package com.alexis.btfar

import com.alexis.btfar.ui.gaugePosition
import com.alexis.btfar.ui.gaugeStops
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GaugeTest {
    private val device = Device("", "", farDbm = -79, nearDbm = -67)

    /** The marker always agrees with the zone written next to it, and never goes backwards. */
    @Test fun markerStaysInItsZone() {
        val styles = GaugeStyle.BANDS.map { GaugeShape.ARCS to GaugeStyle(1, 1, bands = it) } +
            listOf(false, true).map { GaugeShape.LINE to GaugeStyle(1, 1, toScale = it) }
        for ((shape, style) in styles) {
            val stops = gaugeStops(device, shape, style)
            assertEquals("$style", stops.sorted().distinct(), stops)
            val places = (-30 downTo -110).map { it to gaugePosition(device, it, stops) }
            places.zipWithNext().forEach { (a, b) -> assertTrue("$a $b", b.second >= a.second) }
            places.forEach { (level, p) ->
                val (from, to) = when { level > -67 -> stops[0] to stops[1]; level >= -79 -> stops[1] to stops[2]; else -> stops[2] to stops[3] }
                assertTrue("$level at $p", p in from..to)
            }
        }
    }

    @Test fun limitAtTheVeryEdgeIsFine() {
        val edge = Device("", "", farDbm = -60, nearDbm = Device.MAX_DBM)
        assertTrue(gaugePosition(edge, -30, gaugeStops(edge, GaugeShape.LINE, GaugeStyle(1, 1, toScale = true))).isFinite())
    }

    @Test fun stylesSurviveARestartAndBadValues() {
        val styles = GaugeShape.entries.associateWith { GaugeStyle.default(it) } +
            (GaugeShape.ARCS to GaugeStyle(10, 20, sweep = 240, bands = 7, spiral = true, texture = GaugeTexture.DOTS, rounded = false, palette = GaugePalette.TRAFFIC, legend = false))
        assertEquals(styles, GaugeStyle.mapFromJson(GaugeStyle.mapToJson(styles)))
        assertEquals(GaugeStyle.default(GaugeShape.LINE), GaugeStyle.mapFromJson("not json").getValue(GaugeShape.LINE))
        val odd = GaugeStyle.fromJson(GaugeShape.RINGS, JSONObject("""{"thickness":999,"marker":"SQUARE"}"""))
        assertEquals(GaugeStyle.THICKNESS.last, odd.thickness)
        assertEquals(GaugeMarker.DEVICE, odd.marker)
    }
}

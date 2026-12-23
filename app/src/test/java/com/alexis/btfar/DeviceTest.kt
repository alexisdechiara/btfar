package com.alexis.btfar

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Robolectric only because org.json is an empty stub in plain unit tests. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DeviceTest {
    private val bonded = listOf("11:11:11:11:11:11" to "Pixel Watch 3", "22:22:22:22:22:22" to "INZONE H9 II")

    @Test fun pairedEntryIsFoundDespiteTheLePrefix() {
        assertEquals(bonded[1], DeviceNames.match("LE_INZONE H9 II", bonded))
        assertEquals(bonded[1], DeviceNames.match("INZONE H9 II", bonded))
    }

    @Test fun unknownOrMissingNamesMatchNothing() {
        assertNull(DeviceNames.match("LE_Autre", bonded))
        assertNull(DeviceNames.match(null, bonded))
        assertNull(DeviceNames.match("", bonded))
    }

    @Test fun limitsStayInRangeAndApart() {
        val d = Device("AA:AA:AA:AA:AA:AA", "x")
        val close = d.withLimits(-80, -80)
        assertTrue(close.nearDbm - close.farDbm >= Device.MIN_GAP_DB)
        val wild = d.withLimits(-200, 10)
        assertEquals(Device.MIN_DBM, wild.farDbm)
        assertEquals(Device.MAX_DBM, wild.nearDbm)
    }

    @Test fun devicesSurviveStorage() {
        val list = listOf(
            Device("AA:AA:AA:AA:AA:AA", "LE_Casque", "BB:BB:BB:BB:BB:BB", "Casque", farDbm = -90, nearDbm = -70, txPower1m = -52, calibrated = true),
            Device("CC:CC:CC:CC:CC:CC", "Montre", reconnectWhenNear = false, enabled = false, awaitingReturn = true, bestDbm = -51),
        )
        assertEquals(list, Device.listFromJson(Device.listToJson(list)))
        assertEquals(emptyList<Device>(), Device.listFromJson("pas du json"))
    }

    @Test fun distanceGrowsAsTheSignalFades() {
        val home = Distance.Place.HOME.exponentX10
        assertEquals(1.0, Distance.estimateMeters(-59, -59, home), 0.001)
        assertTrue(Distance.estimateMeters(-80, -59, home) > Distance.estimateMeters(-70, -59, home))
        // Walls eat the signal: the same level means a shorter distance
        assertTrue(Distance.estimateMeters(-80, -59, Distance.Place.WALLS.exponentX10) < Distance.estimateMeters(-80, -59, Distance.Place.OPEN.exponentX10))
    }

    @Test fun unreachableReturnLimitIsReported() {
        val d = Device("AA:AA:AA:AA:AA:AA", "x", farDbm = -60, nearDbm = -40)
        assertTrue(d.returnUnlikely) // nothing measured, but almost touching
        assertNull(d.suggestedNearDbm)
        assertNull(d.copy(bestDbm = -85).suggestedNearDbm) // only ever measured far: says nothing
        assertEquals(-54, d.copy(bestDbm = -48).suggestedNearDbm)
        val fixed = d.copy(bestDbm = -48).withLimits(-60, -54)
        assertEquals(false, fixed.returnUnlikely)
        assertEquals(false, d.copy(bestDbm = -30).returnUnlikely) // this one does reach it
        assertEquals(false, d.copy(reconnectWhenNear = false).returnUnlikely)
        assertEquals(false, Device("BB:BB:BB:BB:BB:BB", "défaut").returnUnlikely)
    }

    @Test fun repeatedFailuresTakeOneLine() {
        var log = listOf(EventLog.Entry(1, "Casque : loin"))
        repeat(12) { log = EventLog.counted(log, EventLog.Entry(10L + it, "Déconnexion : échec")) }
        assertEquals(listOf("Déconnexion : échec · ×12", "Casque : loin"), log.map { it.text })
        assertEquals(21L, log.first().time)
        assertEquals(3, EventLog.counted(log, EventLog.Entry(30, "Déconnexion : OK")).size)
    }

    @Test fun shizukuIsReplacedWhereAndroidIsEnough() {
        assertEquals(Settings.METHOD_COMPANION, Settings.bestMethod(null, true))
        assertEquals(Settings.METHOD_COMPANION, Settings.bestMethod(Settings.METHOD_SHIZUKU, true))
        // The user's other choices stay
        listOf(Settings.METHOD_OFF, Settings.METHOD_ROOT, Settings.METHOD_MACRODROID, Settings.METHOD_COMPANION)
            .forEach { assertEquals(it, Settings.bestMethod(it, true)) }
        // Before Android 17 nothing changes
        assertEquals(Settings.METHOD_SHIZUKU, Settings.bestMethod(Settings.METHOD_SHIZUKU, false))
        assertEquals(Settings.METHOD_OFF, Settings.bestMethod(null, false))
        assertEquals(Settings.METHOD_OFF, Settings.bestMethod(Settings.METHOD_COMPANION, false))
    }

    @Test fun departureIsRememberedSoTheReturnCanFire() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        Settings.init(ctx)
        EventLog.init(ctx)
        val d = Device("DD:DD:DD:DD:DD:DD", "Casque")
        Settings.addDevice(d)
        Settings.setMethod(Settings.METHOD_MACRODROID)
        Actions.fire(ctx, d, ProximityEngine.Action.FAR, -90)
        assertEquals(true, Settings.device(d.ble)?.awaitingReturn)
        Settings.removeDevice(d.ble)
    }
}

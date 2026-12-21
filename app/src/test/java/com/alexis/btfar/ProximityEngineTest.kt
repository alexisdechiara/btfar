package com.alexis.btfar

import com.alexis.btfar.ProximityEngine.Action
import com.alexis.btfar.ProximityEngine.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProximityEngineTest {
    private val threshold = -85
    private val plain = EngineConfig(smoothing = Smoothing.OFF)

    /** Feeds one sample per second at [rssi] from [from] to [to] (seconds) and ticks; returns actions. */
    private fun run(e: ProximityEngine, from: Int, to: Int, rssi: Int): List<Pair<Int, Action>> {
        val out = mutableListOf<Pair<Int, Action>>()
        for (s in from..to) {
            e.onSample(rssi, s * 1000L)
            e.tick(s * 1000L, threshold)?.let { out += s to it }
        }
        return out
    }

    @Test fun averagesLastFiveSamples() {
        val e = ProximityEngine(startedAt = 0, config = plain)
        listOf(-100, -60, -60, -60, -60, -60).forEachIndexed { i, v -> e.onSample(v, i * 100L) }
        assertEquals(-60, e.level())
    }

    @Test fun farFiresOnlyAfterTenSecondsBelowThreshold() {
        val e = ProximityEngine(startedAt = 0, config = plain)
        val actions = run(e, 0, 20, -90)
        assertEquals(listOf(10 to Action.FAR), actions)
        assertEquals(State.FAR, e.state)
    }

    @Test fun smoothedDelayDependsOnHowFarBeyondTheLimit() {
        fun delay(rssi: Int) = run(ProximityEngine(startedAt = 0), 0, 120, rssi).firstOrNull()?.first
        assertEquals(8, delay(-100)) // clearly gone
        assertEquals(10, delay(-91)) // 6 dB beyond: the delay chosen by the user
        assertEquals(30, delay(-87)) // barely beyond
        assertNull(delay(-85))
    }

    @Test fun lateTicksDoNotDecideAlone() {
        val e = ProximityEngine(startedAt = 0)
        run(e, 0, 1, -100)
        e.onSample(-100, 60_000)
        assertNull(e.tick(60_000L, threshold))
    }

    @Test fun briefDipDoesNotFire() {
        val e = ProximityEngine(startedAt = 0)
        assertEquals(emptyList<Any>(), run(e, 0, 8, -90))
        assertEquals(emptyList<Any>(), run(e, 9, 40, -70))
    }

    @Test fun nearNeedsMinus75AndAFarBefore() {
        val e = ProximityEngine(startedAt = 0, config = plain)
        assertEquals(emptyList<Any>(), run(e, 0, 5, -60)) // close from the start: nothing
        run(e, 6, 20, -90) // goes far
        assertEquals(State.FAR, e.state)
        assertEquals(emptyList<Any>(), run(e, 21, 30, -80)) // between -85 and -75: no NEAR
        val near = run(e, 31, 40, -70)
        assertEquals(Action.NEAR, near.first().second)
    }

    /** Samples at [lastRssi] until t=5 s, then nothing; returns when FAR fires, if it does. */
    private fun farAfterSilence(lastRssi: Int?, config: EngineConfig = EngineConfig()): Int? {
        val e = ProximityEngine(startedAt = 0, config = config)
        if (lastRssi != null) run(e, 0, 5, lastRssi)
        return (6..300).firstOrNull { e.tick(it * 1000L, threshold) == Action.FAR }
    }

    @Test fun silenceOfAFadingSignalCountsAsFar() {
        assertEquals(15, farAfterSilence(-82))
        assertEquals(15, farAfterSilence(-82, plain))
    }

    @Test fun silenceOfACloseDeviceIsIgnored() {
        assertNull(farAfterSilence(-47)) // false disconnections seen on a real headset
        assertNull(farAfterSilence(null)) // never measured: nothing is known
    }

    @Test fun walkingAwayAfterASilenceStillFires() {
        val e = ProximityEngine(startedAt = 0, config = plain)
        run(e, 0, 5, -50)
        for (s in 6..40) assertNull(e.tick(s * 1000L, threshold))
        assertEquals(listOf(50 to Action.FAR), run(e, 41, 60, -90))
    }

    @Test fun farIsRateLimitedToOnePerMinute() {
        val e = ProximityEngine(startedAt = 0, config = plain)
        val sent = mutableListOf<Int>()
        // Flaps: far 15s, near 5s, far 15s, near 5s... FAR must not repeat within 60 s
        var t = 0
        repeat(6) {
            for (s in 0 until 15) { e.onSample(-90, t * 1000L); if (e.tick(t * 1000L, threshold) == Action.FAR) sent += t; t++ }
            for (s in 0 until 5) { e.onSample(-50, t * 1000L); e.tick(t * 1000L, threshold); t++ }
        }
        assertEquals(true, sent.zipWithNext().all { (a, b) -> b - a >= 60 })
        assertEquals(true, sent.size >= 2)
    }

    @Test fun noRepeatedFarWhileAlreadyFar() {
        val e = ProximityEngine(startedAt = 0)
        val actions = run(e, 0, 200, -95)
        assertEquals(1, actions.size)
        assertNull(e.tick(201_000L, threshold))
    }

    @Test fun resumingInFarStateCanStillSendNear() {
        // After BT Far disconnected the headset, the restarted engine starts in FAR
        val e = ProximityEngine(startedAt = 0, initialState = State.FAR)
        val near = run(e, 0, 5, -60)
        assertEquals(Action.NEAR, near.first().second)
    }

    @Test fun rearmedEngineFiresFarAgainAfterTheCooldown() {
        // The disconnection failed: the headset is still connected and still far
        val e = ProximityEngine(startedAt = 0, config = plain)
        assertEquals(listOf(10 to Action.FAR), run(e, 0, 25, -90))
        assertEquals(10_000L, e.stateSince)
        e.rearm(25_000)
        assertEquals(State.NEAR, e.state)
        assertEquals(listOf(70 to Action.FAR), run(e, 26, 100, -90))
    }

    @Test fun rearmedAfterARestartFiresWithoutEverComingClose() {
        // Restarted in FAR with thresholds that the signal never climbs back above
        val e = ProximityEngine(startedAt = 0, initialState = State.FAR)
        assertEquals(emptyList<Any>(), run(e, 0, 15, -95))
        e.rearm(15_000)
        assertEquals(Action.FAR, run(e, 16, 40, -95).first().second)
    }

    @Test fun configChangesApplyLive() {
        val e = ProximityEngine(startedAt = 0, config = plain.copy(farDwellMs = 3_000))
        assertEquals(listOf(3 to Action.FAR), run(e, 0, 10, -95))
        e.config = plain.copy(windowSize = 1)
        e.onSample(-50, 11_000)
        assertEquals(-50, e.level())
    }

    @Test fun distanceIsAboutOneMeterAtTxPower() {
        assertEquals(1.0, Distance.estimateMeters(-59, -59), 0.001)
        assertEquals(true, Distance.estimateMeters(-85, -59) > 5)
    }
}

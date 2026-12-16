package com.alexis.btfar

import com.alexis.btfar.ProximityEngine.Action
import com.alexis.btfar.ProximityEngine.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProximityEngineTest {
    private val threshold = -85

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
        val e = ProximityEngine(startedAt = 0)
        listOf(-100, -60, -60, -60, -60, -60).forEachIndexed { i, v -> e.onSample(v, i * 100L) }
        assertEquals(-60, e.average())
    }

    @Test fun farFiresOnlyAfterTenSecondsBelowThreshold() {
        val e = ProximityEngine(startedAt = 0)
        val actions = run(e, 0, 20, -90)
        assertEquals(listOf(10 to Action.FAR), actions)
        assertEquals(State.FAR, e.state)
    }

    @Test fun briefDipDoesNotFire() {
        val e = ProximityEngine(startedAt = 0)
        assertEquals(emptyList<Any>(), run(e, 0, 8, -90))
        assertEquals(emptyList<Any>(), run(e, 9, 20, -70))
    }

    @Test fun nearNeedsMinus75AndAFarBefore() {
        val e = ProximityEngine(startedAt = 0)
        assertEquals(emptyList<Any>(), run(e, 0, 5, -60)) // close from the start: nothing
        run(e, 6, 20, -90) // goes far
        assertEquals(State.FAR, e.state)
        assertEquals(emptyList<Any>(), run(e, 21, 30, -80)) // between -85 and -75: no NEAR
        val near = run(e, 31, 40, -70)
        assertEquals(Action.NEAR, near.first().second)
    }

    @Test fun silenceCountsAsFar() {
        val e = ProximityEngine(startedAt = 0)
        run(e, 0, 5, -60)
        // no more samples after t=5s: lost at 15s
        var fired: Int? = null
        for (s in 6..30) if (e.tick(s * 1000L, threshold) == Action.FAR && fired == null) fired = s
        assertEquals(15, fired)
    }

    @Test fun farIsRateLimitedToOnePerMinute() {
        val e = ProximityEngine(startedAt = 0)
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
}

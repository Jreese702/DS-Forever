package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * b-face-away-grey (build 1587, the user: "when I stand there in combat and turn away it turns gray when I dont input anything"): the
 * whole bar (both top Wings and the band) greyed as a DEAD STREAM after 20 s with no bar state document. In a fight nothing on the bar
 * changes while the player stands facing away (the swings fail, no press), and Core.lua holds its 15 s full heartbeat back in fights,
 * sending only `{"type":"beat"}`. CastStale: the in-fight beat keeps the bar live; a stream with no beat either still greys.
 */
class CastStaleTest {
    private val S = CastStale.STALE_MS
    private val B = CastStale.BEAT_LIVE_MS

    @Test fun thresholds() {
        assertEquals(20_000L, S)
        assertTrue("two 15 s beats and the lab's 30 s beat fit", B > 30_000L)
    }

    @Test fun neverABarDocumentIsNotStale() {
        assertFalse(CastStale.stale(100_000L, 0L, 0L))
        assertFalse(CastStale.stale(100_000L, 0L, 99_000L))
    }

    @Test fun outOfAFightTheBarClockDecidesAsBefore() {
        assertFalse(CastStale.stale(1_000L + S, 1_000L, 0L))
        assertTrue(CastStale.stale(1_001L + S, 1_000L, 0L))
    }

    @Test fun theUsersCaseStillInAFightFacingAway() {
        // the last bar document at 0 (the last swing), then only the fight's beats every 15 s: never grey
        val rx = 1_000L
        for (t in rx..(rx + 120_000L) step 500L) {
            val lastBeat = if (t - rx < 15_000L) 0L else rx + ((t - rx) / 15_000L) * 15_000L
            assertFalse("t=$t", CastStale.stale(t, rx, lastBeat))
        }
    }

    @Test fun aDeadStreamStillGreys() {
        val rx = 1_000L; val beat = 10_000L
        assertFalse(CastStale.stale(beat + B, rx, beat))
        assertTrue(CastStale.stale(beat + B + 1L, rx, beat))
    }

    @Test fun aFreshBarDocumentAloneIsLive() {
        assertFalse(CastStale.stale(50_000L, 45_000L, 1L))
    }
}

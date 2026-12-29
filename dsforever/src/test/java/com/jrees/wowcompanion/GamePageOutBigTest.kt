package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Issue 56 (the user's pick 2026-12-13, "Yes, test build for 12/16 GB"): the game's cold-only passes on the 12 / 16 GB Thors. The
 * owner's lmkd records: a vendor "critical pressure" burst killed every app from adj 985 to 50 within ~2 s, DS Forever with them, at
 * 270 - 700 MB free and 7.4 of 8 GB of zram unused. Their MemAvailable counts gigabytes of file cache, so free-memory marks never
 * fire there: the character select pass runs every game run, and the world gets a STEADY pass on its own slower pace.
 */
class GamePageOutBigTest {
    private val G = GamePageOut
    private val pro = 11265L
    private val max = 15255L
    private val thor8 = 7191L

    @Test fun theBigClass() {
        assertTrue(G.big(pro)); assertTrue(G.big(max)); assertFalse(G.big(thor8)); assertFalse(G.big(0))
        assertTrue("on by default (an unpicked setting)", DeviceTier.pageOutDefault(pro))
    }

    @Test fun characterSelectEveryGameRunOnTheBigClass() {
        val start = 1_000_000L
        fun why(total: Long, availMb: Long) = G.charselectWhy(availMb * 1024, 6_000_000, total, true, start, start + 120_000, false,
            true, 2_000L * 1024, true, false)
        assertEquals("12 / 16 GB: every game run, free 8000 MB", why(pro, 8_000))
        assertEquals("12 / 16 GB: every game run, free 9000 MB", why(max, 9_000))
        assertNull("an 8 GB Thor with room still waits (roomy)", why(thor8, 6_000))
        assertEquals("roomy", G.charselectWait(6_000L * 1024, thor8, start, start + 120_000, true, 2_000L * 1024, true)?.key)
        assertNull("never twice in a run", G.charselectWhy(8_000L * 1024, 6_000_000, pro, true, start, start + 120_000, false, true,
            2_000L * 1024, true, true))
    }

    @Test fun theWorldsSteadyPass() {
        fun why(total: Long, availMb: Long, loading: Boolean = false, world: Boolean = true) =
            G.criticalWhy(availMb * 1024, 6_000_000, total, -1, true, world, loading, false)
        assertEquals("steady (12 / 16 GB), free 4000 MB", why(pro, 4_000))
        assertEquals("a critical reason still wins", "free 500 MB < 762", why(max, 500))
        assertNull("never on a loading screen", why(pro, 4_000, loading = true))
        assertNull("never out of the world", why(pro, 4_000, world = false))
        assertNull("an 8 GB Thor with room: no steady pass", why(thor8, 4_000))
        assertTrue(why(pro, 4_000)!!.startsWith(G.STEADY))
    }

    @Test fun theSteadyPace() {
        val l = PageOut.Limiter(G.STEADY_EVERY_MS, G.STEADY_MAX_EVERY_MS)
        assertTrue(l.due(1_000)); l.done(1_000, 200_000, 0)
        assertFalse("a minute between steady passes", l.due(60_999)); assertTrue(l.due(61_000))
        l.done(61_000, 0, 0); assertEquals("nothing cold: doubles", 120_000L, l.every)
        repeat(5) { l.done(0, 0, 0) }
        assertEquals("at most 8 minutes", G.STEADY_MAX_EVERY_MS, l.every)
        // the device side: a steady reason uses its own limiter, and the pass answers to the one it started under
        val gpo = File(listOf("../companion/app/src/main/java/com/jrees/wowcompanion/GamePageOut.kt",
            "companion/app/src/main/java/com/jrees/wowcompanion/GamePageOut.kt").first { File(it).isFile }).readText()
        assertTrue("val limit = if (why.startsWith(STEADY)) steadyLimit else worldLimit" in gpo)
        assertTrue("passLimit = limit" in gpo)
        assertTrue("if (run.phase == Phase.WORLD) passLimit.done(now, ps.pagedKb, ps.backKb + checkBackKb)" in gpo)
    }

    /** issue 769: the player was in the world before the game's memory had stood still for 10 s, so nothing was cleaned up */
    @Test fun theBigClassGoesAfterThreeSeconds() {
        assertEquals(3_000L, GamePageOut.steadyMs(11_265)); assertEquals(3_000L, GamePageOut.steadyMs(15_255))
        assertEquals("the 8 GB class as it was", 10_000L, GamePageOut.steadyMs(7_400))
        val t = GamePageOut.Trend(GamePageOut.steadyMs(11_265))
        t.add(0, 2_100_000); t.add(2_000, 2_110_000); assertFalse(t.steady(2_000))
        t.add(3_000, 2_110_000); assertTrue(t.steady(3_000))
        t.add(4_000, 2_300_000); assertFalse("a world loading", t.steady(4_000))
        assertTrue("not steady for 3 s" in GamePageOut.charselectWait(5_000_000, 11_265, 1, 60_000, true, 2_000_000, false)!!.words)
        assertTrue("not steady for 10 s" in GamePageOut.charselectWait(1_000_000, 7_400, 1, 60_000, true, 2_000_000, false)!!.words)
    }
}

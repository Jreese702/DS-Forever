package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * fix/duo-kgsl-trigger (the owner, 2026-12-03, after the Retroid Pocket Duo's Ironforge low-memory kill: "we really need to build a
 * fix for that. its a critical stopper" and "in game settings are probably not going to be a long term fix. you need to get creative
 * and pioneer this"): the world pass also starts from the graphics memory's rise (kgsl 1366 -> 2007 MB within 5 s in the Duo's logs,
 * shortly before free memory collapsed) and from the kernel's stall time, sampled every 2 s in the world in a test build on the 8 GB
 * class only - always under 3 x the helpers' trigger, and always through the same limiter as every other reason.
 */
class GamePageOutGpuTriggerTest {
    private val G = GamePageOut
    private val duo = 7398L                                              // floor 739 MB: 3 x = 2217 MB
    private val mb = 1024L

    @Test fun theSampleRunsInTestBuildsOnTheEightGbClassOnly() {
        assertTrue(G.sampleFor(duo, true, true))
        assertFalse("an 8 GB Thor (the int/1564 review: its SELinux denials)", G.sampleFor(7191, true, false))
        assertFalse("a release build", G.sampleFor(duo, false, true))
        assertFalse("a 12 GB Thor", G.sampleFor(11265, true, false)); assertFalse("16 GB", G.sampleFor(15000, true, true))
        assertFalse("unknown", G.sampleFor(0, true, true))
    }

    @Test fun aSampleEveryTwoSecondsOnTheOneSecondTick() {
        assertTrue(G.sampleDue(1_000, 0))
        assertFalse(G.sampleDue(2_000, 1_000))
        assertTrue(G.sampleDue(3_000, 1_000))
        assertTrue("a late tick", G.sampleDue(2_790, 1_000))
        assertFalse("never every tick", G.sampleDue(2_600, 1_000))
        assertTrue("the clock behind", G.sampleDue(500, 1_000))
    }

    @Test fun theRiseWindow() {
        val r = GamePageOut.GpuRise()
        assertNull(r.rise()); r.add(0, 1366 * mb); assertNull("one sample", r.rise())
        r.add(2_000, 1370 * mb); r.add(4_000, 1800 * mb); r.add(6_000, 2007 * mb)
        assertEquals(GamePageOut.GpuRise.Rise(641 * mb, 6_000), r.rise())
        r.add(8_000, 1990 * mb)
        assertEquals("the newest less the lowest earlier", GamePageOut.GpuRise.Rise(624 * mb, 8_000), r.rise())
        r.add(30_000, 1990 * mb)
        assertNull("the old samples left the 20 s window", r.rise())
        val f = GamePageOut.GpuRise(); f.add(0, 2000 * mb); f.add(2_000, 1900 * mb)
        assertNull("a fall is no rise", f.rise())
        // a pass answers the rise: the window starts again from the newest sample
        val a = GamePageOut.GpuRise(); a.add(0, 1366 * mb); a.add(2_000, 2007 * mb)
        a.restart(); assertNull(a.rise()); a.add(4_000, 2050 * mb)
        assertEquals(GamePageOut.GpuRise.Rise(43 * mb, 2_000), a.rise())
        a.add(5_000, -1); assertEquals("an unreadable sample is skipped", GamePageOut.GpuRise.Rise(43 * mb, 2_000), a.rise())
        a.reset(); assertNull(a.rise())
    }

    @Test fun theGpuRiseBranch() {
        fun why(availMb: Long, riseMb: Long, ms: Long, total: Long = duo, loading: Boolean = false, world: Boolean = true) =
            G.criticalWhy(availMb * 1024, 5_000_000, total, -1, true, world, loading, false, gpuRiseKb = riseMb * 1024, gpuRiseMs = ms)
        // Ironforge on 1562 / 1563: ~1.1 - 1.3 GB free, above the early mark (1108 MB): only the rise says it
        assertEquals("gpu rise +641 MB in 5 s, free 1250 MB", why(1250, 641, 5_000))
        assertEquals("gpu rise +150 MB in 20 s, free 2200 MB", why(2200, 150, 20_000))
        assertNull("under 150 MB", why(1250, 149, 5_000))
        assertNull("slower than 20 s", why(1250, 641, 20_001))
        assertNull("no fire above 3 x the floor (2217 MB)", why(2217, 641, 5_000))
        assertEquals("a 12 GB device: not the rise, its steady pass (issue 56)", "steady (12 / 16 GB), free 1250 MB", why(1250, 641, 5_000, total = 11265))
        assertNull("never on a loading screen", why(1250, 641, 5_000, loading = true))
        assertNull("never out of the world", why(1250, 641, 5_000, world = false))
        assertNull("no sample (a release build): -1", G.criticalWhy(1250 * 1024, 5_000_000, duo, -1, true, true, false, false))
        assertEquals("the older reasons keep their words first", "early: free 900 MB < 1108", why(900, 641, 5_000))
    }

    @Test fun theStallWindowAndBranch() {
        val s = GamePageOut.Stall()
        assertEquals(-1.0, s.someMsPerS(), 1e-9)
        s.add(0, 1_000_000, 300_000); s.add(2_000, 1_200_000, 340_000)
        assertEquals("2 s is not the 4 s window", -1.0, s.someMsPerS(), 1e-9)
        s.add(4_000, 1_560_000, 460_000)
        assertEquals(140.0, s.someMsPerS(), 1e-9); assertEquals(40.0, s.fullMsPerS(), 1e-9)
        s.add(6_000, 1_600_000, 470_000)
        assertEquals("the oldest left the window", 100.0, s.someMsPerS(), 1e-9)
        s.add(8_000, 10, 1)
        assertEquals("a counter gone backwards starts again", -1.0, s.someMsPerS(), 1e-9)
        val n = GamePageOut.Stall(); n.add(0, 1_000, -1); n.add(4_000, 401_000, -1)
        assertEquals(100.0, n.someMsPerS(), 1e-9); assertEquals("no full counter", -1.0, n.fullMsPerS(), 1e-9)
        n.reset(); assertEquals(-1.0, n.someMsPerS(), 1e-9)

        fun why(availMb: Long, some: Double, total: Long = duo) =
            G.criticalWhy(availMb * 1024, 5_000_000, total, -1, true, true, false, false, psiSomeMsPerS = some)
        assertEquals("psi some 140 ms/s, free 1500 MB", why(1500, 140.0))
        assertEquals("psi some 100 ms/s, free 2216 MB", why(2216, 100.0))
        assertNull("under 100 ms/s", why(1500, 99.4))
        assertNull("no fire above 3 x the floor", why(2300, 400.0))
        assertEquals("a 12 GB device: not the stall, its steady pass (issue 56)", "steady (12 / 16 GB), free 1500 MB", why(1500, 400.0, total = 11265))
    }

    @Test fun theRateLimitHoldsForTheNewReasons() {
        val l = PageOut.Limiter(G.WORLD_EVERY_MS, G.WORLD_MAX_EVERY_MS)
        val rise = "gpu rise +641 MB in 5 s, free 1250 MB"
        assertTrue(G.worldGo(rise, l, 1_000)); l.done(1_000, 100_000, 0)
        assertFalse("inside the 10 s gap", G.worldGo(rise, l, 5_000))
        assertFalse(G.worldGo("psi some 300 ms/s, free 1200 MB", l, 10_999))
        assertTrue(G.worldGo(rise, l, 11_000))
        l.done(11_000, 0, 0)                                              // nothing cold: backs off to 20 s
        assertFalse(G.worldGo(rise, l, 25_000)); assertTrue(G.worldGo(rise, l, 31_000))
        assertFalse("no reason, no pass", G.worldGo(null, l, 500_000))
        // the device side: the new inputs go into criticalWhy, every reason through worldGo, a started pass restarts the rise window
        val gpo = File(listOf("../companion/app/src/main/java/com/jrees/wowcompanion/GamePageOut.kt",
            "companion/app/src/main/java/com/jrees/wowcompanion/GamePageOut.kt").first { File(it).isFile }).readText()
        assertTrue("rise?.kb ?: -1L, rise?.ms ?: -1L, if (sampling) stall.someMsPerS() else -1.0) ?: return" in gpo)
        assertTrue("if (!worldGo(why, limit, now)) return" in gpo)
        assertTrue("gpuRise.restart()" in gpo.substringAfter("if (!worldGo(why, limit, now)) return").substringBefore("start(Phase.WORLD"))
        assertFalse("the old limiter check is gone, not doubled", "if (!worldLimit.due(now)) return" in gpo)
    }

    @Test fun theLineWordsAndThePressureCounters() {
        assertEquals("stall some 120 full 40 ms/s", G.stallWords(120.4, 39.6))
        assertEquals("stall some 5 full ? ms/s", G.stallWords(5.0, -1.0))
        assertEquals("", G.stallWords(-1.0, 3.0))
        assertEquals("low 1200 MB, jheap 31/512 MB, gpu 2007 MB, stall some 120 full 40 ms/s",
            MemWatch.extras(1200 * 1024, 31L shl 20, 512L shl 20, 2007L shl 20, -1, 0, "", "stall some 120 full 40 ms/s"))
        val psi = "some avg10=12.50 avg60=3.00 avg300=1.00 total=91234567\nfull avg10=4.25 avg60=1.00 avg300=0.50 total=3456789\n"
        assertEquals(91234567L to 3456789L, MemWatch.psiTotals(psi))
        assertEquals(7L to -1L, MemWatch.psiTotals("some avg10=0.00 avg60=0.00 avg300=0.00 total=7\n"))
        assertNull(MemWatch.psiTotals("some avg10=0.00\n")); assertNull(MemWatch.psiTotals("MemTotal: 1 kB\n"))
    }

    @Test fun theReadersAreTheSameOnesWithTheirOneFailureRule() {
        val gWas = MemWatch.gpuRead; val pWas = MemWatch.psiRead
        try {
            var reads = 0
            MemWatch.gpuReset(); MemWatch.gpuRead = { reads++; 2007L shl 20 }
            for (i in 0 until 10) assertEquals(2007L shl 20, MemWatch.gpuBytesNow(i * 2_000L))
            assertEquals("every 2 s sample reads", 10, reads)
            assertEquals("the 60 s reader reuses the fresh value", 2007L shl 20, MemWatch.gpuBytes(20_000L)); assertEquals(10, reads)
            MemWatch.gpuRead = { reads++; null }
            assertNull(MemWatch.gpuBytesNow(30_000L)); assertNull(MemWatch.gpuBytesNow(32_000L)); assertEquals("one failure", 11, reads)
            MemWatch.psiDead = false; reads = 0
            MemWatch.psiRead = { reads++; "some avg10=0.00 avg60=0.00 avg300=0.00 total=5\nfull avg10=0.00 avg60=0.00 avg300=0.00 total=2\n" }
            assertTrue(MemWatch.psiTextNow()!!.startsWith("some"))
            MemWatch.psiRead = { reads++; null }
            assertNull(MemWatch.psiTextNow()); assertNull(MemWatch.psiTextNow()); assertEquals(2, reads)
            assertEquals("psiNow shares the rule", "", MemWatch.psiNow())
        } finally { MemWatch.gpuRead = gWas; MemWatch.gpuReset(); MemWatch.psiRead = pWas; MemWatch.psiDead = false }
    }
}

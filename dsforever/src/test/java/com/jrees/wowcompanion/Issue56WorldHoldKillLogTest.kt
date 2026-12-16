package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Issue 56 (the user's picks 2026-12-16, the 12 GB Thors' low-memory kills): "Wait out the world load (Recommended)" - the steady
 * in-world game pass held until 60 s after the world and the game's memory steady (a 180 s ceiling) - and "More kill logging
 * (Recommended)" - our kill priority, focus, swap size, GPU memory every second and the kernel's reclaim counters.
 */
class Issue56WorldHoldKillLogTest {
    private val G = GamePageOut
    private val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
        .map { File(it) }.first { it.isDirectory }
    private val gpo = File(src, "GamePageOut.kt").readText()
    private val mem = File(src, "MemWatch.kt").readText()

    // ---------------------------------------------------------------- A: the world-load hold

    @Test fun theHoldWaitsAMinuteThenForASteadyGame() {
        assertEquals("early", G.worldHold(0, 0)?.key)
        assertEquals("early", G.worldHold(59_999, 0)?.key)
        assertEquals("0 s since the world < 60", G.worldHold(0, -1)?.words)
        assertEquals("unwatched", G.worldHold(60_000, -1)?.key)
        assertEquals("moving", G.worldHold(60_000, 65L * 1024)?.key)
        assertEquals("the game's memory +300 MB in 20 s", G.worldHold(90_000, 300L * 1024)?.words)
        assertNull("steady at 60 s: the pass may go", G.worldHold(60_000, 64L * 1024))
        assertNull(G.worldHold(75_000, 0))
        assertNull("the ceiling: moving or not", G.worldHold(180_000, 2_000L * 1024))
        assertNull(G.worldHold(180_000, -1))
        assertEquals("moving", G.worldHold(179_999, 2_000L * 1024)?.key)
    }

    @Test fun theWorldTrendSaysTheRiseOverItsWindow() {
        val t = GamePageOut.Trend(G.HOLD_STEADY_MS, G.HOLD_STEADY_KB)
        t.add(0, 2_000_000)
        assertEquals("less than the window watched", -1L, t.riseKb(10_000))
        for (s in 1..20) t.add(s * 1_000L, 2_000_000L + s * 50_000L)      // +50 MB a second: the world loading
        assertEquals(1_000_000L, t.riseKb(20_000))
        assertFalse(t.steady(20_000))
        for (s in 21..45) t.add(s * 1_000L, 3_000_000L + (s % 2) * 10_000L)
        assertTrue("a 10 MB wobble is steady", t.riseKb(45_000) <= G.HOLD_STEADY_KB)
        assertTrue(t.steady(45_000))
        for (s in 46..70) t.add(s * 1_000L, 3_000_000L - s * 1_000L)       // a fall counts as no rise
        assertEquals(0L, t.riseKb(70_000))
        t.reset(); assertEquals(-1L, t.riseKb(70_000))
        // the charselect trend keeps its own 10 s / 64 MB
        val c = GamePageOut.Trend()
        c.add(0, 1_000); c.add(10_000, 1_000)
        assertTrue(c.steady(10_000))
    }

    @Test fun theHoldsLine() {
        assertEquals("pageout (game, world hold): the steady pass held for the world load until 74 s since the world; game +12 MB in 20 s (steady)",
            G.holdLine(74_000, 12L * 1024))
        assertEquals("pageout (game, world hold): the steady pass held for the world load until 180 s since the world; game ? MB in 20 s " +
            "(the 180 s ceiling)", G.holdLine(180_400, -1))
        assertTrue("a report event", MemWatch.isEvent(G.holdLine(60_000, 0)))
    }

    @Test fun theHoldIsWiredToSteadyPassesOnlyBeforeTheLimiter() {
        val tick = gpo.substringAfter("internal fun tick(").substringBefore("private fun noteSkip(")
        val hold = tick.indexOf("if (why.startsWith(STEADY) && !holdOver && worldSince != 0L) {")
        assertTrue(hold > 0)
        assertTrue("before the limiter", hold < tick.indexOf("val limit = if (why.startsWith(STEADY)) steadyLimit else worldLimit"))
        assertTrue("if (worldHold(since, rise) != null) return" in tick)
        // the world's (re-)entry: a loading screen or a logout starts it again; a new game run too
        assertTrue("val settled = started != 0L && GameLife.worldNow && !GameLife.loadingNow && !GameLife.awayNow" in tick)
        assertTrue("if (!settled) worldSince = 0L" in tick)
        assertTrue("else if (worldSince == 0L) { worldSince = SystemClock.uptimeMillis(); holdOver = false; worldTrend.reset() }" in tick)
        assertTrue("worldSince = 0L; holdOver = false; worldTrend.reset()" in tick)
        // the settle check runs before the early returns (a pass running, the game silent), so no loading screen is missed
        assertTrue(tick.indexOf("val settled =") < tick.indexOf("if (silent || pass != null || started == 0L) return"))
        // the charselect pass untouched
        assertTrue("start(Phase.CHARSELECT, why, cap, p, tid, h, dir)" in gpo)
        assertTrue("val steady = trend.steady(now)" in gpo)
    }

    // ---------------------------------------------------------------- B6: a pass's times and the game's change

    @Test fun aPassLineSaysItsTimesAndTheGamesChange() {
        assertEquals("; 45 s in the world, the pass 8 s: game +542 MB (+1053 with the paged)",
            G.timesPart(45, 7_600, 2337L * 1024, 2879L * 1024, 511L * 1024))
        assertEquals("; the pass 9 s: game -240 MB (+0 with the paged)", G.timesPart(-1, 9_000, 1890L * 1024, 1650L * 1024, 240L * 1024))
        assertEquals("; 3 s in the world, the pass 2 s", G.timesPart(3, 2_000, -1, 2879L * 1024, 0))
        assertEquals("no time: as before", "", G.timesPart(45, -1, 1, 1, 1))
        val p = GamePageOut.Pass(GamePageOut.Phase.WORLD)
        val old = G.passLine(1, "steady", p, 2337L * 1024, 2879L * 1024, 100, 200, "done")
        assertFalse(old.contains("in the world"))
        assertTrue(G.passLine(1, "steady", p, 2337L * 1024, 2879L * 1024, 100, 200, "done", false, 3, 8_000)
            .endsWith("; cap 512 MB; 3 s in the world, the pass 8 s: game +542 MB (+542 with the paged)"))
        assertTrue("run.worldS, if (run.startAt > 0L) now - run.startAt else -1L)" in gpo)
    }

    // ---------------------------------------------------------------- B1: who we are to the killer, every second

    @Test fun theFocusLetters() {
        assertEquals("-", WinFocus.letters(false, false, false))
        assertEquals("w", WinFocus.letters(true, false, false))
        assertEquals("wr", WinFocus.letters(true, true, false))
        assertEquals("b", WinFocus.letters(false, false, true))
        assertEquals("wrb", WinFocus.letters(true, true, true))
        assertTrue(WinFocus.letters(false, false, false) === WinFocus.letters(false, false, false))
    }

    @Test fun whoInTheStampAndTheLine() {
        val w = MemWatch.Who(50, 125, 0, 0, 0, "-")
        assertEquals(" a50 i125 c0 f- g880", MemWatch.whoStamp(w, 880))
        assertEquals(" a0 i100 c0 fwr", MemWatch.whoStamp(MemWatch.Who(0, 100, 0, 0, 0, "wr"), -1))
        assertEquals(" fw g10", MemWatch.whoStamp(MemWatch.Who(MemWatch.ADJ_UNKNOWN, -1, -1, -1, -1, "w"), 10))
        assertEquals("", MemWatch.whoStamp(null, -1))
        assertEquals(" g880", MemWatch.whoStamp(null, 880))
        assertEquals("who adj 50 max 200 imp 125 rc 0 lru 0 trim 0 fo -", MemWatch.whoPart(w, 200))
        assertEquals("who adj 50 imp 125 rc 0 lru 0 trim 0 fo -", MemWatch.whoPart(w, 50))
        assertEquals("who adj 50 imp 125 rc 0 lru 0 trim 0 fo -", MemWatch.whoPart(w, MemWatch.ADJ_UNKNOWN))
        assertEquals("who adj ? fo w", MemWatch.whoPart(MemWatch.Who(MemWatch.ADJ_UNKNOWN, -1, -1, -1, -1, "w"), MemWatch.ADJ_UNKNOWN))
        assertEquals("", MemWatch.whoPart(null, 0))
        // into the 5 s line after the killer's numbers
        assertEquals("low 180 MB, jheap 31/512 MB, gpu 880 MB, lmk fr 310 fc 1800 sh 120 sf 3100/8192, who adj 50 imp 125 rc 0 lru 0 trim 0 fo -, " +
            "vm as 0 pd 3 rfa 1 pi 2 po 4 cs 0",
            MemWatch.extras(184320, 31L shl 20, 512L shl 20, 880L shl 20, -1, 0, MemWatch.lmkPart(317440, 1843200, 122880, 3174400, 8L shl 20),
                "", MemWatch.whoPart(w, 50), "vm as 0 pd 3 rfa 1 pi 2 po 4 cs 0"))
    }

    @Test fun theStampKeepsWhoWithinAndroidsLimit() {
        fun lmk(up: Long, w: MemWatch.Who?) = MemWatch.Lmk(up, 2615L * 1024, 310L * 1024, 1800L * 1024, 120L * 1024, 3100L * 1024, 8192L * 1024)
            .also { it.who = w; it.gpuMb = 880 }
        val head = MemWatch.stateSummary(1765900000, 612, 31, 210, 40, 4120, -1, -1, -1, emptyList(), 120)
        val ring = (0 until 10).map { lmk(100L + it, MemWatch.Who(50, 125, 0, 0, 0, "-")) }
        val s = MemWatch.ringStamp(head, 97, ring)
        assertTrue(s, s.startsWith("$head | +12 fr 310 fc 1800 sh 120 sf 3100 a50 i125 c0 f- g880 | av 2615"))
        assertTrue(s.length <= MemWatch.SUMMARY_MAX)
        // an older sample with nothing new: the stamp as before
        val plain = MemWatch.Lmk(100, 2615L * 1024, 310L * 1024, 1800L * 1024, 120L * 1024, 3100L * 1024)
        assertEquals("dsf 1 | +0 fr 310 fc 1800 sh 120 sf 3100 | av 2615", MemWatch.ringStamp("dsf 1", 100, listOf(plain)))
        // wired: each 1 s sample carries who and the GPU's last read; the head leaves the GPU to it
        assertTrue("s.who = w; s.gpuMb = gpuLast?.let { mbB(it) } ?: -1L" in mem)
        assertTrue("gameMb, -1L, -1L, -1L, emptyList(), swp)" in mem)
    }

    @Test fun theSwapsSizeNextToItsFree() {
        val lines = sequenceOf("MemFree: 317440 kB", "MemAvailable: 2677760 kB", "SwapTotal: 8388604 kB", "SwapFree: 3174400 kB")
        val l = MemWatch.lmkOf(lines, 5)!!
        assertEquals(8388604L, l.swapTotalKb)
        assertEquals("lmk fr 310 fc ? sh ? sf 3100/8192", MemWatch.lmkPart(l.freeKb, l.fileKb, l.shmemKb, l.swapFreeKb, l.swapTotalKb))
        assertEquals("lmk fr 310 fc 1800 sh 120 sf 3100", MemWatch.lmkPart(317440, 1843200, 122880, 3174400))
        // the key line keeps the whole "sf free/total"
        val stamped = "12-16 07:20:29 pss 600 MB (java 1) heap 1/1 MB | game 4100 MB (13, rss), free 500 MB, swap 3100/8192 MB | kit 6 | room x | " +
            "low 400 MB, jheap 1/512 MB, lmk fr 310 fc 1800 sh 120 sf 3100/8192, who adj 50 imp 125 rc 0 lru 0 trim 0 fo -"
        assertTrue(MemWatch.shortLine(stamped)!!.contains("lmk fr 310 fc 1800 sh 120 sf 3100/8192"))
        assertTrue("val lmk = lmkPart(frLowKb, fcLowKb, shNowKb, sfLowKb, stNowKb)" in mem)
    }

    @Test fun theGpuEveryFiveSecondsInTheWorld() {
        assertEquals(4_500L, MemWatch.gpuEveryMs(true))
        assertEquals(60_000L, MemWatch.gpuEveryMs(false))
        assertTrue("if (now - gpuAt < gpuEveryMs(runCatching { gameInWorldNow() }.getOrDefault(false))) return gpuLast" in mem)
    }

    @Test fun oneFailedAdjReadAndNeverAgain() {
        assertTrue("if (adj == ADJ_UNKNOWN) { adjDead = true; Log.i(TAG, \"kill logging: /proc/self/oom_score_adj unreadable" in mem)
        assertTrue(".onFailure { impDead = true; Log.i(TAG, \"kill logging: getMyMemoryState failed" in mem)
        assertTrue("vmDead = true" in mem)
    }

    // ---------------------------------------------------------------- B3: the kernel's reclaim counters

    @Test fun theReclaimCounters() {
        val a = MemWatch.vmOf(sequenceOf("nr_free_pages 1000", "allocstall_dma 0", "allocstall_normal 10", "allocstall_movable 5",
            "pgscan_direct 3000", "pgscan_direct_throttle 99", "workingset_refault_anon 100", "workingset_refault_file 900", "pswpin 20",
            "pswpout 300", "compact_stall 1"))!!
        val b = MemWatch.vmOf(sequenceOf("allocstall_dma 0", "allocstall_normal 12", "allocstall_movable 5", "pgscan_direct 6400",
            "pgscan_direct_throttle 100", "workingset_refault_anon 220", "pswpin 50", "pswpout 700", "compact_stall 3"))!!
        assertEquals(15L, a[MemWatch.VM_AS])
        assertEquals("the throttle count is no scan", 3000L, a[MemWatch.VM_PD])
        assertEquals("vm as 2 pd 3400 rfa 120 pi 30 po 400 cs 2", MemWatch.vmPart(a, b))
        assertEquals("no earlier read", "", MemWatch.vmPart(null, b))
        // an older kernel: one allocstall, pgscan_direct per zone, workingset_refault with no anon split
        val o1 = MemWatch.vmOf(sequenceOf("allocstall 4", "pgscan_direct_normal 10", "pgscan_direct_movable 5", "workingset_refault 7"))!!
        val o2 = MemWatch.vmOf(sequenceOf("allocstall 6", "pgscan_direct_normal 20", "pgscan_direct_movable 5", "workingset_refault 9"))!!
        assertEquals("vm as 2 pd 10 rf 2 pi ? po ? cs ?", MemWatch.vmPart(o1, o2))
        assertEquals("gone backwards", "vm as ? pd ? rf ? pi ? po ? cs ?", MemWatch.vmPart(o2, o1))
        assertNull("not that file", MemWatch.vmOf(sequenceOf("some avg10=0.00", "")))
    }

    // ---------------------------------------------------------------- B4: the exit's description in the report's key lines

    @Test fun theExitsDescriptionAndTheKillLineInTheKeyLines() {
        val sample = "12-16 07:20:29 pss 600 MB (java 1) heap 1/1 MB | game 4100 MB | kit 6 | room x | low 400 MB, jheap 1/512 MB, " +
            "lmk fr 310 fc 1800 sh 120 sf 3100/8192, who adj 50 max 200 imp 125 rc 0 lru 0 trim 0 fo -, vm as 0 pd 3400 rfa 120 pi 30 po 400 cs 2, split 5 s old"
        assertEquals("07:20:29 who adj 50 max 200 imp 125 rc 0 lru 0 trim 0 fo -; vm as 0 pd 3400 rfa 120 pi 30 po 400 cs 2", MemWatch.killLine(sample))
        assertNull("an older line", MemWatch.killLine("12-16 07:20:24 pss 600 MB (java 1) | low 400 MB"))
        assertNull("an event", MemWatch.killLine("12-16 07:20:24 relief (world): let go x 1 MB"))
        val record = listOf("DS Forever: how the last run ended", "Description: lmk (low memory killer): min2x adj 50", ReportUpload.MEMORY_MARK,
            "12-16 07:20:24 pss 590 MB (java 1) | low 410 MB, who adj 0 imp 100 rc 0 lru 0 trim 0 fo wr", sample, "", "---------- Trace ----------")
            .joinToString("\n")
        val k = StartupDiag.memKeyLines(record, "dsf 1 pss 600", StartupDiag.exitLine("lmk (low memory killer): min2x adj 50", 125, 921_600))
        assertEquals("Mem stamp: dsf 1 pss 600", k[0])
        assertEquals("Mem exit: lmk (low memory killer): min2x adj 50; importance 125, pss 900 MB", k[1])
        assertEquals("the newest sample's", "Mem kill: 07:20:29 who adj 50 max 200 imp 125 rc 0 lru 0 trim 0 fo -; vm as 0 pd 3400 rfa 120 pi 30 po 400 cs 2", k[2])
        assertTrue(k.drop(3).all { it.startsWith("Mem line: ") })
        // no exit record to hand: the crash record's own Description line
        assertEquals("Mem exit: lmk (low memory killer): min2x adj 50", StartupDiag.memKeyLines(record, null)[0])
        assertTrue("a null description is none", StartupDiag.memKeyLines("Description: null", null).isEmpty())
        assertNull(StartupDiag.exitLine(null, 125, 0)); assertNull(StartupDiag.exitLine("  ", 125, 0))
        assertTrue(k.all { it.length <= 230 })
        assertEquals("Android's exit record: reason 3 (lmk adj 50), importance 125, pss 900 MB", LastRun.exitNote(3, "lmk adj 50", 125, 921_600))
        assertEquals("Android's exit record: reason 3 (-), importance 400, pss 0 MB", LastRun.exitNote(3, null, 400, 0))
    }
}

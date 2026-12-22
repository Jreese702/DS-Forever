package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE 56 (2026-12-21): HOW LONG ANDROID'S TOP WAS LOST BEFORE A CLOSE, from the exit record alone - the exit stamp says since when it is
 * lost (every second, and at the loss itself), the next start puts "the top lost 1.4 s before the close" on the report's "Mem exit" line.
 * And THE RECLAIM COUNTERS OVER A FIXED WINDOW of about 10 s, said in the line: they started again at every one of Android's warnings, so
 * the last ones before a close covered a second or less and read as zeros.
 */
class MemTopLostTest {
    private val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
        .map { File(it) }.first { it.isDirectory }
    private fun file(vararg paths: String) = paths.map { File(it) }.first { it.isFile }.readText()

    // ---------------------------------------------------------------- since when

    @Test fun theLossKeepsItsTimeUntilTheTopIsBack() {
        WinFocus.noteTop(true, 1_000L)
        assertEquals(0L, WinFocus.topLostAt)
        WinFocus.noteTop(false, 5_000L); WinFocus.noteTop(false, 6_000L)                 // Android says it twice (the server, then the pause)
        assertEquals("the first word", 5_000L, WinFocus.topLostAt)
        assertFalse(WinFocus.gameTop)
        WinFocus.noteTop(true, 7_000L)
        assertEquals(0L, WinFocus.topLostAt); assertTrue(WinFocus.gameTop)
    }

    @Test fun theWord() {
        val at = 1_766_322_088_430L                                                      // :28.4 of its minute
        assertEquals("28.4", MemWatch.secondOf(at))
        assertEquals("the second it went", "28.4", MemWatch.lostWord(at + 3_000L, 3_000L))
        assertEquals("28.4", MemWatch.lostWord(at + 59_900L, 59_900L))
        assertEquals("from a minute on: its age", "12m", MemWatch.lostWord(at, 12 * 60_000L + 5_000L))
    }

    // ---------------------------------------------------------------- in the exit stamp, within Android's 128 bytes

    private fun lmk(up: Long, w: MemWatch.Who?, gpu: Long = 1524) = MemWatch.Lmk(up, 3207L * 1024, 234L * 1024, 3075L * 1024, 8L * 1024, 2733L * 1024, 4095L * 1024)
        .also { it.who = w; it.gpuMb = gpu }

    @Test fun theStampSaysSinceWhenRightBesideTheRank() {
        val head = MemWatch.stateSummary(1797889090L, 296, 58, 100, 98, 2756, -1, -1, -1, emptyList(), 6)
        val lost = MemWatch.Who(50, 100, 0, 10, "w", "11.3")
        val s = MemWatch.ringStamp(head, 100, (0..5).map { lmk(97L + it, lost) })
        assertEquals("$head | +2 fr 234 fc 3075 sh 8 sf 2733 a50 l11.3 i100 fw g1524 | av 3207 3207", s)
        assertTrue(s.length <= MemWatch.SUMMARY_MAX)
        // the top held: the stamp of before
        assertEquals(" a0 i100 fwr g1524", MemWatch.whoStamp(MemWatch.Who(0, 100, 0, 0, "wr"), 1524))
        // the longest head and numbers: the GPU and the importance give way, the lost top never
        val long = MemWatch.stateSummary(1765900000, 1390, 131, 1210, 140, 4120, -1, -1, -1, emptyList(), 1500)
        val big = MemWatch.Lmk(109, 1309L * 1024, 1310L * 1024, 4180L * 1024, 1120L * 1024, 3100L * 1024, 8192L * 1024).also { it.who = lost; it.gpuMb = 1880 }
        val t = MemWatch.ringStamp(long, 97, listOf(big))
        assertTrue("$t (${t.length})", t.length <= MemWatch.SUMMARY_MAX && t.contains(" a50 l11.3") && t.contains("| av 1309"))
        // the 5 s line and with it the report's "Mem kill"
        assertEquals("who adj 50 imp 100 rc 0 trim 10 fo w lost 11.3", MemWatch.whoPart(lost, 50))
    }

    @Test fun theNextStartSaysHowLongBeforeTheClose() {
        val head = "dsf 1797889090 pss 296 j 58 n 100 gx 98 sw 6 game 2756 | +2 fr 234 fc 3075 sh 8 sf 2733"
        val epoch = 1797889090_000L                                                      // :10 of its minute
        assertEquals("; the top lost 1.7 s before the close", MemWatch.topBefore("$head a50 l11.3 i100 fw g1524 | av 3207", epoch + 3_040L))
        assertEquals("over the minute", "; the top lost 2.5 s before the close", MemWatch.topBefore("$head a50 l58.9 i100 fw | av 3207", epoch - 10_000L + 1_400L))
        assertEquals("; the top lost 12 min before the close", MemWatch.topBefore("$head a200 l12m i125 f- g1524 | av 3207", epoch + 3_000L))
        assertEquals("the GPU and the importance dropped", "; the top lost 0.0 s before the close", MemWatch.topBefore("$head a50 l13.0 | av 3207", epoch + 3_040L))
        // in front at the last second: the loss, if there was one, is younger than that
        assertEquals("; the top held at the last look, 1 s before the close", MemWatch.topBefore("$head a0 i100 fwr g1524 | av 3207 3300", epoch + 3_900L))
        // no word: an older version's stamp, none at all, a stamp of the 5 s line alone
        for (s in listOf("$head a50 i100 fw g1524 | av 3207", null, "", "dsf 1797889090 pss 296 | scenes 41")) assertEquals("$s", "", MemWatch.topBefore(s, epoch))
        // on the line a glance finds: one of the kill's own three, near the top of the comment
        val exit = StartupDiag.exitLine(null, 100, 222_208, dash = true)!! + MemWatch.topBefore("$head a50 l11.3 i100 fw g1524 | av 3207", epoch + 3_040L)
        assertEquals("Mem exit: -; importance 100, pss 217 MB; the top lost 1.7 s before the close", StartupDiag.memKeyLines(null, "dsf 1", exit)[1])
        assertTrue("the exit's own time, to the ms", "MemWatch.topBefore(stamp, it.timestamp)" in File(src, "StartupDiag.kt").readText())
    }

    @Test fun theLossIsStampedAtOnce() {
        val screen = file("src/main/java/com/jrees/wowcompanion/fork/DsForeverScreen.kt", "dsforever/src/main/java/com/jrees/wowcompanion/fork/DsForeverScreen.kt")
        val watch = screen.substringAfter("private fun rankWatchStart() {").substringBefore("\n    }\n")
        assertTrue("at a lost top and at every rank read anew", watch.contains("val changed = adj != lastAdj || lost != stamped"))
        assertTrue("after the move, never before it", watch.indexOf("toFront(a, a.taskId, ") in 0 until watch.indexOf("if (changed) runCatching { com.jrees.wowcompanion.MemWatch.stampRank(adj) }"))
        val main = file("../app/src/main/java/app/gamenative/MainActivity.kt", "app/src/main/java/app/gamenative/MainActivity.kt")
            .substringAfter("override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {").substringBefore("\n    }")
        assertTrue("noted before the watch wakes", main.indexOf("WinFocus.noteTop(isTopResumedActivity, ") in 0 until main.indexOf("DsForeverScreen.topResumedFor("))
        // the rank four times a second on every Thor: a small read
        assertFalse(File(src, "MemWatch.kt").readText().contains("oom_score_adj\").readText()"))
        assertFalse(screen.contains("oom_score_adj\")"))
    }

    // ---------------------------------------------------------------- the counters' window

    /** the counters at [ms]: kswapd scans 100 pages every 10 ms, all the time */
    private fun read(ms: Long) = ms to LongArray(MemWatch.VM_N) { -1L }.also { it[MemWatch.VM_KS] = ms * 10 }
    /** the lines written at [times] (uptime ms), as MemWatch.vmNow does it */
    private fun lines(vararg times: Long): List<String> {
        val reads = ArrayDeque<Pair<Long, LongArray>>()
        return times.map { t ->
            val from = MemWatch.vmFrom(reads, t)
            MemWatch.vmPart(from?.second, read(t).second, if (from == null) 0L else t - from.first).also { MemWatch.vmKeep(reads, read(t)) }
        }
    }
    private fun ks(l: String) = Regex("^vm (\\d+) s .* ks (\\d+) ").find(l)!!.destructured.let { (s, n) -> s.toInt() to n.toInt() }

    @Test fun aWarningNoLongerRestartsTheCounters() {
        // the 5 s lines, then two of Android's warnings 0.4 s apart, each writing a line: the close comes right after
        val l = lines(5_000, 10_100, 15_200, 20_300, 25_400, 26_000, 26_400)
        assertEquals("the first line: nothing to count from", "", l[0])
        assertEquals(5 to 51_000, ks(l[1]))
        assertEquals("two lines back", 10 to 102_000, ks(l[4]))
        assertEquals("the warning's line: still about 10 s", 11 to 108_000, ks(l[5]))
        assertEquals(11 to 112_000, ks(l[6]))
        // Android warning every 300 ms for 20 s: the window holds, and only a read a second is kept
        val storm = lines(*LongArray(80) { 5_000L + it * 300L })
        for (s in storm.drop(40)) assertTrue(s, ks(s).first in 9..11)
        val reads = ArrayDeque<Pair<Long, LongArray>>()
        for (i in 0 until 2_000) MemWatch.vmKeep(reads, read(5_000L + i * 300L))
        assertTrue("${reads.size}", reads.size <= 13)
        // a long pause (the Thor slept): said as long as it was
        assertEquals(300, ks(lines(5_000, 305_000)[1]).first)
        assertNull(MemWatch.vmFrom(emptyList(), 5_000L))
    }

    @Test fun theKillLineCarriesTheWindow() {
        val s = "12-21 13:38:12 pss 296 MB (java 58) | low 400 MB, who adj 50 imp 100 rc 0 trim 10 fo w lost 11.3, vm 10 s as 0 pd 12 rfa 1431 rff 4651 mj 1452 pi 1437 " +
            "po 5014 cs 0 ks 211584 kt 100147, split 5 s old"
        assertEquals("13:38:12 who adj 50 imp 100 rc 0 trim 10 fo w lost 11.3; vm 10 s as 0 pd 12 rfa 1431 rff 4651 mj 1452 pi 1437 po 5014 cs 0 ks 211584 kt 100147",
            MemWatch.killLine(s))
    }
}

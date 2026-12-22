package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE 56 (2026-12-21): A KILL REPORT ALONE SAYS WHETHER THE KEEP-TOP GUARD HELPED. The report server quotes 18 memory lines at most, the
 * kill's own three among them. The app's part of them ([MemWatch.keyLines]) now holds the last keep-top lines, only the last START's launch
 * lines (the last four spanned two starts), and fewer old trims when there is no room - and a storm of lost tops can't push the memory
 * samples out of the killed run's record ([MemWatch.withEvents]).
 */
class KillReportTopLinesTest {
    private val sample = "pss 390 MB (java 31, native 210, gfx 40, code 19) heap 180/200 MB | game 4120 MB (13, rss), free 216 MB, swap 3100/4096 MB | " +
        "kit 6 | room home, game up | low 180 MB, jheap 31/512 MB, who adj 0 max 50 imp 100 rc 0 trim 0 fo wr"
    private fun start(at: String, budget: Int) = listOf("12-21 $at launch: video memory cap 3072 MB (11265 MB RAM), BCn native (emulation none)",
        "12-21 $at launch: swap at Play: 963 of 4095 MB used (room)",
        "12-21 $at launch: video memory budget cap $budget MB (WRAPPER_VMEM_MAX_SIZE=$budget, VK_EXT_memory_budget hidden; 11265 MB RAM, X; 12 GB class)")
    private val on = "12-21 14:00:02 keep top: rank watch on (every 250 ms)"
    private fun trims(n: Int) = (0 until n).map { "12-21 14:0${it / 6 + 1}:${it % 6}0 trim from Android: running-low: let go safepath $it MB" }
    private fun owners(m: Int) = "12-21 14:$m:30 owners (pss+swap MB): scudo $m, kgsl 140; rest 40; 3400 maps in 30 ms"
    private val samples = listOf("14:20:30", "14:20:35", "14:20:40", "14:20:45").map { "12-21 $it $sample" }
    private val storm = listOf("12-21 14:20:41 keep top: DS Forever's rank 50 -> 0 at 41.2",
        "12-21 14:20:46 keep top: the top went at 46.1 (gameOn 1 running 1 hidden 0)",
        "12-21 14:20:46 keep top: DS Forever's rank 0 -> 50 at 46.1",
        "12-21 14:20:46 keep top: rank 50: the game's task to the front asked from the watch at 46.2 (7 in the last minute)",
        "12-21 14:20:46 keep top: DS Forever's rank 50 -> 0 at 46.3")

    @Test fun theLastKeepTopLinesAndTheLastStartOnly() {
        val lines = start("13:58:10", 3072) + start("14:00:00", 2560) + on + trims(10) + owners(10) + owners(15) + owners(20) + samples + storm
        val k = MemWatch.keyLines(lines)
        assertTrue("never more than the server quotes beside the kill's own three: ${k.size}", k.size <= 15)
        assertEquals("the last four keep-top lines", storm.takeLast(4).map { it.substring(6) }, k.filter { it.substring(9).startsWith("keep top: ") })
        assertEquals("the last start's launch lines, no other's", start("14:00:00", 2560).map { it.substring(6) }, k.filter { MemWatch.isLaunch(it.substring(9)) })
        assertEquals(3, k.count { it.substring(9).startsWith("pss ") })
        assertEquals(2, k.count { MemWatch.isOwners(it.substring(9)) })
        // the older trims gave way, the newest stay
        assertEquals(trims(10).takeLast(3).map { it.substring(6) }, k.filter { it.substring(9).startsWith("trim from Android") })
        assertEquals("in time order", k.map { it.take(8) }.sorted(), k.map { it.take(8) })
        // and in the report's own words, 18 with the kill's three; every line passes the server's pattern
        val record = (listOf("DS Forever: how the last run ended", "", ReportUpload.MEMORY_MARK) + lines + listOf("", "---------- Trace ----------")).joinToString("\n")
        val d = StartupDiag.memKeyLines(record, "dsf 1 pss 390", "-; importance 100, pss 404 MB")
        assertTrue("${d.size}", d.size <= 18)
        assertEquals(listOf("Mem stamp: ", "Mem exit: ", "Mem kill: "), d.take(3).map { it.substring(0, it.indexOf(' ', 4) + 1) })
        assertTrue(d.any { it == "Mem event: 14:20:46 keep top: rank 50: the game's task to the front asked from the watch at 46.2 (7 in the last minute)" })
        assertTrue(d.drop(3).all { Regex("^Mem (line|event|owners): ").containsMatchIn(it) })
    }

    /** the 1690 review (2026-12-22): the run before this one (closed two minutes ago) had a lost top: its lines are not this close's, and the line
     *  that says when the world was reached keeps its place */
    @Test fun theKeepTopLinesOfTheRunBeforeStayOut() {
        val world = "12-21 14:00:58 relief (world): swap 1200 of 4095 MB used, room made"
        val before = storm.map { it.replace("14:20:4", "13:58:4") }
        val k = MemWatch.keyLines(start("13:58:10", 3072) + before + start("14:00:00", 2560) + on + world + trims(5) + owners(10) + owners(15) + samples)
        assertEquals("the watch's own line alone", listOf(on.substring(6)), k.filter { it.substring(9).startsWith("keep top: ") })
        assertTrue("$k", k.contains(world.substring(6)))
        assertEquals(15, k.size)
        // a record that starts in the middle of a run (no launch line): its lines as they are
        assertEquals(4, MemWatch.keyLines(samples + storm).count { it.substring(9).startsWith("keep top: ") })
    }

    /** ... and a player's report (mem.log's newest lines) keeps its memory samples through such a storm */
    @Test fun aStormLeavesAReportsMemoryPart() {
        val lines = (0 until 200).map { "12-21 13:%02d:%02d ".format(it / 12, it % 12 * 5) + sample } + (0 until 40).flatMap { storm }
        val m = ReportUpload.memoryTail(lines.joinToString("\n"))
        assertEquals("72 lines as ever, in the log's order: the newest samples and the newest of the storm",
            lines.filter { " pss " in it }.takeLast(72 - MemWatch.RECORD_TOPS) + lines.takeLast(MemWatch.RECORD_TOPS), m.lines().filter { it.startsWith("12-21 ") })
    }

    @Test fun withoutALostTopTheSixTrimsStay() {
        // an ordinary close: three samples, two owners, the start's three, the watch's own line (it was on), six trims
        val k = MemWatch.keyLines(start("13:58:10", 3072) + start("14:00:00", 2560) + on + trims(10) + owners(10) + owners(15) + samples)
        assertEquals(15, k.size)
        assertTrue("the report shows that the guard ran", k.contains(on.substring(6)))
        assertEquals(6, k.count { it.substring(9).startsWith("trim from Android") })
        // no start in the record any more: its last launch lines as before
        val cut = MemWatch.keyLines(start("13:58:10", 3072).drop(1) + samples)
        assertEquals(2, cut.count { MemWatch.isLaunch(it.substring(9)) })
    }

    @Test fun aStormNeverPushesTheSamplesOutOfTheRecord() {
        val before = (0 until 100).map { "12-21 14:%02d:%02d ".format(10 + it / 12, it % 12 * 5) + sample }           // the last one 14:18:15
        val burst = (0 until 150).map { "12-21 14:18:%02d keep top: DS Forever's rank ${if (it % 2 == 0) "0 -> 50" else "50 -> 0"} at 1.0".format(16 + it / 10) }
        val history = (listOf(on) + before + burst).joinToString("\n") + "\n"
        val end = java.text.SimpleDateFormat("yyyy MM-dd HH:mm:ss", java.util.Locale.US)
            .parse("${java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)} 12-21 14:18:40")!!.time
        val r = MemWatch.withEvents(history, end)
        val top = r.count { it.length > 15 && it.substring(15).startsWith("keep top: ") }
        assertEquals("the last ${MemWatch.BEFORE_LINES} samples all there", MemWatch.BEFORE_LINES, r.count { it.length > 15 && it.substring(15).startsWith("pss ") })
        assertTrue("some of the storm, its end: $top", top in 4..20)
        assertTrue(r.last().contains("rank 50 -> 0"))
        assertTrue("so the kill still has its samples", MemWatch.keyLines(r).count { it.substring(9).startsWith("pss ") } == 3)
        // a quiet run's one line (the watch on) stays however long ago it was
        assertTrue(MemWatch.withEvents((listOf(on) + before).joinToString("\n"), end).first() == on)
    }

    @Test fun theServersOwnNumber() {
        val worker = listOf("../tools/report-worker/src/trackers.js", "tools/report-worker/src/trackers.js").map { File(it) }.first { it.isFile }.readText()
        assertTrue("18 lines, the kill's own three among them: 15 are ours", worker.contains("export const MEM_KEY_LINES = 18;"))
    }
}

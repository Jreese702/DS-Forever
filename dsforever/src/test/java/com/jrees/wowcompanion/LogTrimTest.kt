package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

/**
 * fix/log-trim A (the user's yes 2026-12-05): the plain reader (inside the launcher: no root) trims the game's log as it reads -
 * a punched hole behind its place (the size and every offset kept), truncation only where the punch is refused - and never loses or
 * misreads a document doing it. Off-device: the rules (LogTrim) and a real LogTail on a real file, the game played by a writer that
 * keeps its OWN write offset (WoW does not append with O_APPEND) and writes the add-on's documents between 48 KiB-ish pad flushes.
 */
class LogTrimTest {
    private val MB = 1024L * 1024

    // ------------------------------------------------------------------ the rules

    @Test fun theRules() {
        assertNull("too little read yet", LogTrim.punchRange(0, 2 * MB + 4096))
        assertEquals(0L to 14 * MB, LogTrim.punchRange(0, 16 * MB))
        assertEquals("whole blocks, the last 2 MiB kept", 0L to (((16 * MB + 1000 - 2 * MB) / 4096) * 4096), LogTrim.punchRange(0, 16 * MB + 1000))
        assertEquals(14 * MB to 30 * MB, LogTrim.punchRange(14 * MB, 32 * MB))
        assertNull(LogTrim.punchRange(14 * MB, 16 * MB + 100))
        assertFalse(LogTrim.due(LogTrim.EVERY_BYTES - 1, 0))
        assertTrue(LogTrim.due(LogTrim.EVERY_BYTES, 0))
        assertFalse("a document half-joined: wait", LogTrim.due(LogTrim.EVERY_BYTES, 1))
        assertTrue("a part that never comes holds it back 4 turns at most", LogTrim.due(LogTrim.EVERY_BYTES * LogTrim.HELD_MAX, 1))
        assertTrue(LogTrim.unsupported(LogTrim.EOPNOTSUPP) && LogTrim.unsupported(LogTrim.ENOSYS))
        assertFalse("no write access: nothing works", LogTrim.unsupported(-13))
        assertTrue(LogTrim.truncateNow(100, 100, true))
        assertFalse("not read to the end", LogTrim.truncateNow(90, 100, true))
        assertFalse("mid-line", LogTrim.truncateNow(100, 100, false))
        // after our truncation the emptied file waits; a client restart writes from 0 again
        assertEquals(LogTrim.Shrunk.WAIT, LogTrim.shrunk(0, 20 * MB, 20 * MB))
        assertEquals(LogTrim.Shrunk.RESTART, LogTrim.shrunk(5000, 20 * MB, 20 * MB))
        assertEquals(LogTrim.Shrunk.RESTART, LogTrim.shrunk(0, 20 * MB, -1))
        assertEquals("log trimmed (punched): 14 MB freed below byte 14680064, the log 16 MB", LogTrim.line("punched", 0, 14 * MB, 16 * MB))
    }

    // ------------------------------------------------------------------ a real reader on a real file

    /** the game: its own write position, never O_APPEND (a truncation by someone else leaves it where it was) */
    private class Game(val f: File) {
        val raf = RandomAccessFile(f, "rw")
        var pos = 0L
        var seq = 0
        val sent = ArrayList<Int>()
        fun write(bytes: ByteArray) { raf.seek(pos); raf.write(bytes); pos += bytes.size }
        /** one flush: [docs] documents (one of them in [parts] parts) and padding to ~48 KiB, as Sink.lua does */
        fun flush(docs: Int, parts: Int = 1) {
            val sb = StringBuilder()
            repeat(docs) { i ->
                val id = sent.size
                val json = "{\"type\":\"t\",\"n\":$id,\"x\":\"${"y".repeat(300)}\"}"
                if (parts > 1 && i == 0) {
                    val cut = json.length / parts
                    for (k in 1..parts) {
                        val piece = json.substring((k - 1) * cut, if (k == parts) json.length else k * cut)
                        sb.append("12/5 06:54:10.123  [N][Lua] WCB1|${++seq}|$k/$parts|$piece\n")
                    }
                } else sb.append("12/5 06:54:10.123  [N][Lua] WCB1|${++seq}|1/1|$json\n")
                sent += id
            }
            while (sb.length < 48 * 1024) sb.append("12/5 06:54:10.124  [N][Lua] WCB1|pad|").append("p".repeat(480)).append('\n')
            write(sb.toString().toByteArray())
        }
        fun close() = raf.close()
    }

    /** the trimmer the tests use: a punch writes zeros over the range (what a hole reads as), or is refused; a truncation empties
     *  the file only at the size asked */
    private class FakeTrim(val punchRc: Int = 0) : LogTrim.Trimmer {
        val punches = ArrayList<Pair<Long, Long>>()
        var truncations = 0
        override fun punch(path: String, from: Long, len: Long): Int {
            if (punchRc != 0) return punchRc
            RandomAccessFile(path, "rw").use { r -> r.seek(from); var left = len; val z = ByteArray(65536); while (left > 0) { val k = minOf(left, 65536L).toInt(); r.write(z, 0, k); left -= k } }
            punches += from to from + len
            return 0
        }
        override fun truncateIfSize(path: String, size: Long): Int = RandomAccessFile(path, "rw").use { r ->
            if (r.length() != size) LogTrim.EAGAIN else { r.setLength(0); truncations++; 0 }
        }
    }

    private class Reader(path: String, trim: LogTrim.Trimmer?, keep: File?) {
        val got = ArrayList<Int>()
        val status = ArrayList<String>()
        val tail = LogTail(path, onMessage = { got += it.getInt("n") }, onStatus = { status += it }, follow = listOf(path),
            trim = trim, keepDir = keep, clock = { 0L })
        /** reads until a poll brings nothing new */
        fun drain() { repeat(400) { tail.pollOnce() } }
    }

    private fun tmp(): File = Files.createTempDirectory("logtrim").toFile()

    @Test fun aPunchedLogLosesNothingAndKeepsEveryOffset() {
        val dir = tmp()
        val f = File(dir, "General.log")
        val game = Game(f)
        val trim = FakeTrim()
        val keep = File(dir, "keep")
        val r = Reader(f.path, trim, keep)
        try {
            var lenBefore = 0L
            while (game.pos < 40 * MB) {
                game.flush(docs = 3, parts = if (game.sent.size % 7 == 0) 3 else 1)
                r.tail.pollOnce()
                if (trim.punches.isNotEmpty()) assertEquals("a punch never changes the size", game.pos, f.length())
                lenBefore = f.length()
            }
            r.drain()
            assertEquals("every document, in order", game.sent, r.got)
            assertEquals("no sequence gap", 0, r.tail.gapCount())
            assertTrue("punched at least twice in 40 MiB: ${trim.punches}", trim.punches.size >= 2)
            for ((a, b) in trim.punches) {
                assertTrue(a % 4096 == 0L && b % 4096 == 0L)
                assertTrue("never the last 2 MiB read", b <= lenBefore - LogTrim.KEEP_BEHIND)
            }
            assertEquals("contiguous holes", trim.punches.zipWithNext().all { (x, y) -> x.second == y.first }, true)
            assertTrue(r.status.any { it.startsWith("log trimmed (punched)") })
            assertFalse("never a restart", r.status.contains(LogTail.RESTARTED))
            // the kept copy: the freed part's documents, no padding, no NUL
            val kept = File(keep, "General.prev.log").readText()
            assertTrue("documents kept (${kept.length} chars)", kept.contains("WCB1|"))
            assertFalse("no padding: ${kept.substring(maxOf(0, kept.indexOf("WCB1|pad|") - 200)).take(400)}", kept.contains("WCB1|pad|"))
            assertTrue("no NUL", kept.indexOf('\u0000') < 0)
            assertTrue("the one before kept too", File(keep, "General.prev2.log").isFile)
            // a rebuilt host's reader goes on from the old one's place: the bytes just before it are still there
            val place = r.tail.place()!!
            val there = RandomAccessFile(f, "r").use { raf -> raf.seek(place.offset - place.tail.size); ByteArray(place.tail.size).also { raf.readFully(it) } }
            assertEquals(place.offset, LogTail.resumeOffset(place, f.path, f.length(), there))
        } finally { game.close(); dir.deleteRecursively() }
    }

    @Test fun aDocumentHalfReadHoldsThePunchBack() {
        val dir = tmp()
        val f = File(dir, "General.log")
        val game = Game(f)
        val trim = FakeTrim()
        val r = Reader(f.path, trim, null)
        try {
            while (game.pos < 17 * MB) { game.flush(3); r.tail.pollOnce() }
            r.drain()
            // the punch came at 16 MiB; now a document's first part only, then well over 16 MiB more with that document still open
            val before = trim.punches.size
            game.write("12/5 06:54:10.123  [N][Lua] WCB1|${++game.seq}|1/2|{\"type\":\"t\",\n".toByteArray())
            while (game.pos < 34 * MB) {
                game.seq++                                    // its second part never comes (refused): the seq goes on past it
                game.flush(3)
                r.tail.pollOnce()
            }
            r.drain()
            assertEquals("held back while the document is half-joined", before, trim.punches.size)
            while (game.pos < 17 * MB + LogTrim.EVERY_BYTES * LogTrim.HELD_MAX + 2 * MB) { game.flush(3); r.tail.pollOnce() }
            r.drain()
            assertTrue("then it goes on anyway (a lost part never completes)", trim.punches.size > before)
        } finally { game.close(); dir.deleteRecursively() }
    }

    /**
     * fix/1047-freeze (the 1.0.48 hotfix): where the punch is refused (an SD card's exFAT / FAT, -95) the log is NEVER emptied. The
     * truncation made the game's next write zero-fill up to its own offset on those file systems (no sparse files) - a multi-second
     * freeze of the top screen every ~16 MiB (the 1.0.47 reports: fmax 14146 then 38930 ms in the add-on's flush). Not trimmed at all
     * there, as in 1.0.46, and every document still read.
     */
    @Test fun whereThePunchIsRefusedTheLogIsNeverEmptied() {
        assertFalse("the truncation fallback stays off", LogTrim.TRUNCATE_FALLBACK)
        val dir = tmp()
        val f = File(dir, "General.log")
        val game = Game(f)
        val trim = FakeTrim(punchRc = LogTrim.EOPNOTSUPP)
        val r = Reader(f.path, trim, null)
        try {
            while (game.pos < 50 * MB) {
                game.flush(3)
                r.tail.pollOnce()
                r.tail.pollOnce()
            }
            r.drain()
            assertEquals("never emptied", 0, trim.truncations)
            assertEquals("the log keeps every byte the game wrote", game.pos, f.length())
            assertEquals("every document, in order", game.sent, r.got)
            assertEquals(0, r.tail.gapCount())
            assertFalse(r.status.contains(LogTail.RESTARTED))
            assertFalse(r.status.any { it.startsWith("log trimmed") })
            assertEquals("said once: ${r.status}", 1, r.status.count { it == "log not trimmed: punch ${LogTrim.EOPNOTSUPP}, no truncation" })
            // a real client restart still reads from the start again
            game.raf.setLength(0); game.pos = 0; game.seq = 0
            val n = game.sent.size
            game.flush(2)
            r.drain()
            assertTrue(r.status.contains(LogTail.RESTARTED))
            assertEquals(game.sent.subList(n, game.sent.size), r.got.subList(r.got.size - 2, r.got.size))
            assertEquals("still never emptied after the restart", 0, trim.truncations)
        } finally { game.close(); dir.deleteRecursively() }
    }

    /** the source: the refused punch's branch comes before the truncation's, and the switch is read there */
    @Test fun theRefusedPunchBranchGuardsTheTruncation() {
        val src = listOf(File("../companion/app/src/main/java/com/jrees/wowcompanion/LogTail.kt"),
            File("companion/app/src/main/java/com/jrees/wowcompanion/LogTail.kt")).first { it.isFile }.readText()
        val off = src.indexOf("LogTrim.unsupported(rc) && punchWorks == null && !LogTrim.TRUNCATE_FALLBACK ->")
        val on = src.indexOf("LogTrim.unsupported(rc) && punchWorks == null ->")
        assertTrue("guarded branch present", off > 0)
        assertTrue("before the fallback's branch", on > off)
        assertTrue(src.substring(off, on).contains("trimDead = true") && src.substring(off, on).contains("return"))
    }

    @Test fun aRunOfNulsIsSkipped() {
        val dir = tmp()
        val f = File(dir, "General.log")
        val game = Game(f)
        try {
            game.flush(2)
            game.pos += 3 * MB + 123                         // a hole: a write landed past what was there (a truncation's window)
            game.flush(2)
            val r = Reader(f.path, null, null)
            r.drain()
            assertEquals(game.sent, r.got)
            assertFalse(r.status.contains(LogTail.RESTARTED))
        } finally { game.close(); dir.deleteRecursively() }
    }

    @Test fun theGiveBackReaderNeverTrimsAndTheLibraryKeepsItsNames() {
        val src = listOf(File("../dsforever/src/main/java/com/jrees/wowcompanion/fork/DsForeverScreen.kt"),
            File("dsforever/src/main/java/com/jrees/wowcompanion/fork/DsForeverScreen.kt")).first { it.isFile }.readText()
        assertTrue(src.substringAfter("giveBack = com.jrees.wowcompanion.LogTail(").substringBefore(".also {").contains("trim = null"))
        val c = listOf(File("../dsforever/src/main/jni/dsf/dsf_heap.c"), File("dsforever/src/main/jni/dsf/dsf_heap.c")).first { it.isFile }.readText()
        assertTrue(c.contains("Java_com_jrees_wowcompanion_NativeHeap_punchLog") && c.contains("FALLOC_FL_PUNCH_HOLE | FALLOC_FL_KEEP_SIZE"))
        assertTrue(c.contains("Java_com_jrees_wowcompanion_NativeHeap_truncateLog") && c.contains("if ((jlong) sb.st_size != size) v[0] = -EAGAIN;"))
        assertFalse("never creates the log", c.substringAfter("static int dsf_open_log").substringBefore("JNIEXPORT").contains("O_CREAT"))
        val chk = listOf(File("../companion/tools/interiors_device/apk_jni_check.py"), File("companion/tools/interiors_device/apk_jni_check.py"))
            .first { it.isFile }.readText()
        assertTrue(chk.contains("\"punchLog\", \"(Ljava/lang/String;JJ)[J\"") && chk.contains("\"truncateLog\", \"(Ljava/lang/String;J)[J\""))
        assertTrue(chk.contains("\"punchLog\", \"truncateLog\")"))
        // R8 keeps every native of NativeHeap under its own name (the JNI names the library binds)
        val pro = listOf(File("../app/proguard-rules.pro"), File("app/proguard-rules.pro")).first { it.isFile }.readText()
        assertTrue(pro.contains("-keep class com.jrees.wowcompanion.NativeHeap { native <methods>; }"))
    }
}

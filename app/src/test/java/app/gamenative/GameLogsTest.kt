package app.gamenative

import com.jrees.wowcompanion.GameLife
import com.jrees.wowcompanion.ShaderCache
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** keep crash logs (the user, 2026-12-02: "I landed in stormwind and crashed on my thor"), off-device */
class GameLogsTest {
    private fun flavor(): File = File(Files.createTempDirectory("game").toFile(), "_forever_").apply { File(this, "Logs").mkdirs() }

    @Test fun aBigLogKeepsOnlyItsLastBytes() {
        val dir = Files.createTempDirectory("tail").toFile()
        val src = File(dir, "General.log").apply { writeBytes(ByteArray(1000) { (it % 251).toByte() }) }
        val dst = File(dir, "out.log")
        assertEquals(100L, GameLogs.copyTail(src, dst, 100))
        assertEquals(src.readBytes().takeLast(100), dst.readBytes().toList())
        assertFalse(File(dir, "out.log.part").exists())
        // a small one whole
        assertEquals(1000L, GameLogs.copyTail(src, dst, 5000))
        assertTrue(src.readBytes().contentEquals(dst.readBytes()))
    }

    @Test fun emptyLogsAreSkippedAndThePreviousCopyIsReplaced() {
        val f = flavor()
        val logs = File(f, "Logs")
        File(logs, "gx.log").writeText("gx lines")
        File(logs, "Client.log").writeText("")                      // 0 bytes: skipped
        File(logs, "notes.txt").writeText("not a log")              // not a .log
        val out = File(logs, GameLogs.DIR).apply { mkdirs() }
        File(out, "old.log").writeText("the session before")
        File(out, GameLogs.EXIT_FILE).writeText("an exit line\n")
        val copied = GameLogs.keepLastSession(f)
        assertEquals(listOf("gx.log"), copied.map { it.name })
        assertEquals(setOf("gx.log", GameLogs.EXIT_FILE), out.list()!!.toSet())   // old copy gone, exit lines stay
        assertEquals("gx lines", File(out, "gx.log").readText())
        assertEquals("an exit line\n", File(out, GameLogs.EXIT_FILE).readText())
    }

    @Test fun theMemoryLinesStayLikeTheExitLines() {
        // int/1557 (feat/keep-game-logs + fix/duo-vmem-budget): GameMemLog's mem.txt / mem.prev.txt share Logs/LastSession
        val f = flavor()
        val logs = File(f, "Logs")
        File(logs, "gx.log").writeText("gx lines")
        val out = File(logs, GameLogs.DIR).apply { mkdirs() }
        File(out, "old.log").writeText("the session before")
        for (n in com.jrees.wowcompanion.GameMemLog.KEEP_NAMES) File(out, n).writeText("mem $n")
        GameLogs.keepLastSession(f)
        assertEquals(setOf("gx.log") + com.jrees.wowcompanion.GameMemLog.KEEP_NAMES, out.list()!!.toSet())
        for (n in com.jrees.wowcompanion.GameMemLog.KEEP_NAMES) assertEquals("mem $n", File(out, n).readText())
    }

    @Test fun eachFileAndTheWholeCopyAreCapped() {
        val f = flavor()
        val logs = File(f, "Logs")
        for ((i, n) in listOf("a.log", "b.log", "c.log").withIndex()) {
            File(logs, n).apply { writeBytes(ByteArray(300) { 'x'.code.toByte() }); setLastModified(1_000_000L + i * 1000) }
        }
        val copied = GameLogs.keepLastSession(f, fileCap = 200, totalCap = 500)
        val out = File(logs, GameLogs.DIR)
        // newest first: c and b 200 each, then a gets what is left
        assertEquals(listOf("c.log", "b.log", "a.log"), copied.map { it.name })
        assertEquals(200L, File(out, "c.log").length())
        assertEquals(200L, File(out, "b.log").length())
        assertEquals(100L, File(out, "a.log").length())
    }

    @Test fun theNewestErrorsAreKept() {
        val f = flavor()
        val errors = File(f, "Errors").apply { mkdirs() }
        for (i in 0 until 5) File(errors, "crash$i.txt").apply { writeText("e$i"); setLastModified(1_000_000L + i * 1000) }
        File(errors, "empty.txt").writeText("")
        GameLogs.keepLastSession(f, errorsKeep = 3)
        assertEquals(setOf("crash4.txt", "crash3.txt", "crash2.txt"), File(f, "Logs/${GameLogs.DIR}/Errors").list()!!.toSet())
    }

    @Test fun exitLinesRotateToTheLastOnes() {
        val file = File(Files.createTempDirectory("exit").toFile(), GameLogs.EXIT_FILE)
        for (i in 0 until 25) GameLogs.appendRotated(file, "line $i", GameLogs.EXIT_KEEP)
        val lines = file.readLines()
        assertEquals(20, lines.size)
        assertEquals("line 5", lines.first())
        assertEquals("line 24", lines.last())
    }

    @Test fun theExitLineSaysTheCodeAndHow() {
        assertEquals("139 (signal 11)", GameLogs.code(139))
        assertEquals("-9 (signal 9)", GameLogs.code(-9))
        assertEquals("0", GameLogs.code(0))
        assertEquals("2m5s", GameLogs.ranText(125_000))
        val crash = GameLogs.exitLine(139, null, 125_000, 0)
        assertTrue(crash, crash.endsWith("code=139 (signal 11) ran=2m5s NOT a normal close"))
        assertTrue(GameLogs.exitLine(0, null, 1000, 0).endsWith("normal close"))
        assertTrue(GameLogs.exitLine(137, "Exit game from the menu", 1000, 0).endsWith("closed by DS Forever (Exit game from the menu)"))
    }

    @Test fun aCrashWithStatusZeroIsNotANormalClose() {
        // issue 753: Android's file handle check ended a game process; the guest still said status 0
        val c = ShaderCache.endCrash(listOf("12-23 10:27:55.492 16960 17028 F libc    : fdsan: attempted to close file descriptor 596, " +
            "expected to be unowned, actually owned by FILE* 0x7739d50578"))
        val l = GameLogs.exitLine(0, null, 21_000, 0, c)
        assertTrue(l, l.endsWith("code=0 ran=0m21s NOT a normal close: crashed (Android's file handle check in a game process)"))
        assertTrue(GameLogs.exitLine(137, "Exit game from the menu", 1000, 0, c).endsWith("closed by DS Forever (Exit game from the menu)"))
        // the whole way: GameLife.ended finds the crash and exit.txt says it
        val flavor = Files.createTempDirectory("exit753").toFile()
        File(flavor, "Logs").mkdirs()
        // GameLife.endLog is internal to :dsforever, which this module's tests cannot see: by its field
        val endLog = GameLife::class.java.getDeclaredField("endLog").apply { isAccessible = true }
        val was = endLog.get(GameLife)
        val lines: (Long) -> List<String> = { listOf(c!!.line) }
        try {
            GameLife.started()
            GameLogs.beforeLaunch(flavor)
            endLog.set(GameLife, lines)
            GameLife.ended(0) { closer, crash -> GameLogs.ended(0, closer, crash) }
            val exit = File(flavor, "Logs/${GameLogs.DIR}/${GameLogs.EXIT_FILE}").readText()
            assertTrue(exit, exit.contains("NOT a normal close: crashed (Android's file handle check"))
        } finally { endLog.set(GameLife, was) }
        val xs = listOf("src/main/java/app/gamenative/ui/screen/xserver/XServerScreen.kt",
            "app/src/main/java/app/gamenative/ui/screen/xserver/XServerScreen.kt").map { File(it) }.first { it.isFile }.readText()
        assertTrue(xs.contains("GameLife.ended(status) { closer, crash -> app.gamenative.GameLogs.ended(status, closer, crash) }"))
        assertFalse(xs.contains("GameLogs.ended(status, com.jrees.wowcompanion.GameLife.closer)"))
    }

    @Test fun noLogsFolderMeansNothingToDo() {
        val dir = Files.createTempDirectory("nolog").toFile()
        assertEquals(null, GameLogs.flavorDir(dir))
        assertEquals(emptyList<File>(), GameLogs.beforeLaunch(dir))
        assertEquals(emptyList<File>(), GameLogs.beforeLaunch(null))
    }
}

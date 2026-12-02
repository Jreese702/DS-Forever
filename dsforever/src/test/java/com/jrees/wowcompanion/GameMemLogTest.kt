package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** fix/duo-vmem-budget: the game folder's Logs/LastSession/mem.txt (test builds only), its rotation and its 2 MB cap */
class GameMemLogTest {
    private lateinit var flavor: File
    private var up = true

    @Before fun setUp() {
        flavor = Files.createTempDirectory("memlog").toFile()
        GameMemLog.testBuild = { true }
        GameMemLog.running = { up }
    }

    @After fun tearDown() {
        GameMemLog.newSession(null)
        GameMemLog.testBuild = { ThirdPartyAddons.testBuild() }
        GameMemLog.running = { LauncherHooks.gameUp() || LauncherHooks.launchAtMs > 0L }
        flavor.deleteRecursively()
    }

    private fun dir() = File(flavor, "Logs/LastSession")

    @Test fun aSessionWritesIntoLastSessionAndRotatesTheLastOne() {
        val f = GameMemLog.newSession(flavor)!!
        assertEquals(File(dir(), "mem.txt"), f)
        GameMemLog.line("launch: video memory budget cap 2560 MB")
        GameMemLog.line(GameMemLog.sampleLine(812, 410, 6144, "game 3950 MB (13, rss)", 410, 1880))
        val first = f.readLines()
        assertEquals(3, first.size)
        assertTrue(first[0].endsWith(" session start"))
        assertTrue(first[2].endsWith(" mem avail 812 MB, swap free 410/6144 MB, game 3950 MB (13, rss), dsf pss 410 MB, gpu 1880 MB"))
        // the next launch: mem.txt -> mem.prev.txt, a new mem.txt
        GameMemLog.newSession(flavor)
        assertEquals(first, File(dir(), "mem.prev.txt").readLines())
        assertEquals(1, File(dir(), "mem.txt").readLines().size)
        // and the one after: the older prev goes
        GameMemLog.line("second")
        GameMemLog.newSession(flavor)
        assertTrue(File(dir(), "mem.prev.txt").readText().contains("second"))
        assertFalse(File(dir(), "mem.prev.txt").readText().contains("video memory"))
    }

    @Test fun nothingInAReleaseBuildOrWhileTheGameIsNotRunning() {
        GameMemLog.testBuild = { false }
        assertNull(GameMemLog.newSession(flavor))
        GameMemLog.line("x")
        assertFalse(File(dir(), "mem.txt").exists())
        GameMemLog.testBuild = { true }
        val f = GameMemLog.newSession(flavor)!!
        up = false
        GameMemLog.line("after the game went")
        assertFalse(f.readText().contains("after the game went"))
    }

    @Test fun theFileIsCappedToItsNewestBytesAtALineStart() {
        val f = File(flavor, "big.txt")
        f.writeText((1..1000).joinToString("\n", postfix = "\n") { "line $it ".padEnd(99, 'x') })
        GameMemLog.capTo(f, 10_000)
        val ls = f.readLines()
        assertTrue(f.length() <= 10_000)
        assertTrue("whole lines only", ls.all { it.startsWith("line ") && it.length == 99 })
        assertEquals("line 1000 ".padEnd(99, 'x'), ls.last())
        // the session file cuts itself back past CAP + SLACK
        val s = GameMemLog.newSession(flavor)!!
        s.appendText("y".repeat(99) + "\n")
        s.appendText(("z".repeat(1023) + "\n").repeat(((GameMemLog.CAP_BYTES + GameMemLog.SLACK_BYTES) / 1024).toInt()))
        GameMemLog.line("tail")
        assertTrue(s.length() <= GameMemLog.CAP_BYTES)
        assertTrue(s.readLines().last().endsWith(" tail"))
    }

    @Test fun samplesSayWhatIsNotRead() {
        assertEquals("mem avail ?, swap free ?, game ?, dsf pss ?", GameMemLog.sampleLine(-1, -1, -1, "game ?", -1, -1))
    }

    @Test fun memWatchMirrorsItsKeptLinesAndTheFiveSecondSample() {
        val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
            .map { File(it) }.first { it.isDirectory }
        val mem = File(src, "MemWatch.kt").readText()
        assertTrue(mem.contains("if (!l.startsWith(\"pss \")) runCatching { GameMemLog.line(l) }"))
        assertTrue(mem.contains("runCatching { gameMemSample() }"))
    }

    /**
     * feat/keep-game-logs' GameLogs.keepLastSession replaces Logs/LastSession before every start, keeping exit.txt: once both branches
     * are merged it must keep mem.txt / mem.prev.txt too (skipped while GameLogs.kt is not in this tree)
     */
    @Test fun theLastSessionCopyKeepsTheMemoryFiles() {
        val gameLogs = listOf("../app/src/main/java/app/gamenative/GameLogs.kt", "app/src/main/java/app/gamenative/GameLogs.kt")
            .map { File(it) }.firstOrNull { it.isFile }
        assumeTrue(gameLogs != null)
        assertTrue("GameLogs.keepLastSession must leave GameMemLog.KEEP_NAMES in place",
            gameLogs!!.readText().contains("GameMemLog.KEEP_NAMES"))
    }
}

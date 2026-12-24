package com.jrees.wowcompanion

import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * ISSUE 753 (the game crashed about 2.4 s after it read the saved login, on Android's file handle check, with status 0, and the report hid
 * it): the fdsan line is a fatal line, the report's "Last game end" line, the renamed "Game closed words", the count of early crashes
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LastGameEndTest {
    private val fdsan = "12-23 10:27:55.492 16960 17028 F libc    : fdsan: attempted to close file descriptor 596, expected to be unowned, " +
        "actually owned by FILE* 0x7739d50578"
    private val twice = "12-23 10:15:55.128 12424 12424 F libc    : fdsan: double-close of file descriptor 591 detected"
    private val t0 = 1_000_000_000_000L
    private val ctx get() = RuntimeEnvironment.getApplication()

    @Before fun up() {
        DiagLog.useDir(Files.createTempDirectory("diag").toFile())
        ctx.getSharedPreferences("dsf_last_run", 0).edit().clear().commit()
        GuestOutput.started()
        restartApp()
    }
    @After fun down() {
        GameLife.endLog = { ShaderCache.logcatNearEnd(it) }
        ctx.getSharedPreferences("dsf_last_run", 0).edit().clear().commit()
        restartApp()
        prefsField().set(LastRun, null)
        SetupBridge.publish(null)
    }

    private fun prefsField() = LastRun::class.java.getDeclaredField("prefs").apply { isAccessible = true }
    /** DS Forever's own restart: what LastRun knows comes from its file again */
    private fun restartApp() { prefsField().set(LastRun, null); LastRun.init(ctx) }

    /** one game: started, [world] = the world reached, then its end */
    private fun game(status: Int, lines: List<String> = emptyList(), world: Boolean = false, closer: String? = null): Pair<String?, ShaderCache.Crash?> {
        var heard: Pair<String?, ShaderCache.Crash?>? = null
        GameLife.started(t0)
        if (world) GameLife.inWorld(t0 + 15_000)
        GameLife.closer = closer
        GameLife.endLog = { lines }
        GameLife.ended(status, t0 + 21_000) { c, k -> heard = c to k }
        return heard!!
    }

    @Test fun theFileHandleCheckIsACrash() {
        for (l in listOf(fdsan, twice)) {
            val c = ShaderCache.endCrash(listOf(l), myPid = 16142)
            assertNotNull(l, c)
            assertTrue(c!!.fileCheck); assertFalse(c.shaderCache); assertEquals(0, c.signal)
            assertEquals("crashed (Android's file handle check in a game process)", GameLife.describe(0, crash = c))
        }
        val abort = "12-23 10:27:55.600 16960 17028 F libc    : Fatal signal 6 (SIGABRT), code -1 (SI_QUEUE) in tid 17028, pid 16960"
        assertEquals("crashed (Android's file handle check, signal 6, in a game process)",
            GameLife.describe(0, crash = ShaderCache.endCrash(listOf(fdsan, abort))))
        // DS Forever's own process, or only a warning: no crash
        assertNull(ShaderCache.endCrash(listOf(fdsan), myPid = 16960))
        assertNull(ShaderCache.endCrash(listOf(fdsan.replace(" F libc", " W libc"))))
    }

    @Test fun theCrashIsKnownWhenTheExitIsRecorded() {
        val (closer, crash) = game(0, listOf(fdsan))
        assertNull(closer); assertTrue(crash!!.fileCheck)
        // DS Forever closed it: who, and no crash
        val (us, none) = game(0, listOf(fdsan), closer = "Exit game from the menu")
        assertEquals("Exit game from the menu", us); assertNull(none)
        // recorded before anyone hears of the end; a second end for the same start is recorded too (as before) but tells nobody
        val order = ArrayList<String>()
        val off = GameLife.onLife { order += GameLife.lastEvent }
        try {
            GameLife.started(t0)
            GameLife.ended(0, t0 + 1_000) { _, _ -> order += "record" }
            GameLife.ended(0, t0 + 2_000) { _, _ -> order += "record" }
        } finally { off() }
        assertEquals(listOf("started", "record", "ended", "record"), order)
        // a record that fails never stops the end
        GameLife.started(t0)
        GameLife.ended(0, t0 + 1_000) { _, _ -> error("no disk") }
        assertEquals("ended", GameLife.lastEvent)
    }

    @Test fun theReportsFirstSectionSaysHowTheLastGameEnded() {
        assertTrue(StartupDiag.text(ctx, emptyList()).contains("Last game end: (none recorded); crashes before the world since it was last reached: 0"))
        game(0, listOf(fdsan))
        restartApp()                                                    // the player closed DS Forever before the report
        val app = StartupDiag.text(ctx, emptyList()).substringAfter("=== App ===").substringBefore("\n===")
        val l = app.lines().single { it.startsWith("Last game end: ") }
        assertTrue(l, l.contains(": crashed (Android's file handle check in a game process) (status 0) after 21 s, the world not reached; " +
            "crashes before the world since it was last reached: 1; fatal line: libc: fdsan: attempted to close file descriptor 596, " +
            "expected to be unowned, actually owned by FILE* 0x7739d50578"))
        assertFalse(l, l.contains("16960"))
        game(0, world = true)
        val ok = LastRun.endLine { "T" }
        assertEquals("Last game end: T: closed normally (status 0) after 21 s, the world reached; crashes before the world since it was " +
            "last reached: 0", ok)
    }

    @Test fun nothingPrivateInTheFatalLine() {
        val names = listOf("Jaina")
        val l = GameLife.fatalWords("12-23 10:27:55.492 16960 17028 F DEBUG   : abort for jaina player@example.com Player#12345 at 192.168.1.20", names)
        for (gone in listOf("jaina", "player@example.com", "Player#12345", "192.168.1.20")) assertFalse(l, l.contains(gone))
        assertTrue(l, l.startsWith("DEBUG: abort for <name>"))
        assertEquals("(hidden)", GameLife.fatalWords("12-23 10:27:55.492 16960 17028 F libc    : cannot open login.txt", names))
    }

    @Test fun theGameClosedWordsAreReadable() {
        SetupBridge.publish(SetupFlow.Inputs(path = "/g", folderFound = true))
        assertTrue(StartupDiag.text(ctx, emptyList()).contains("Game closed words: none; saved report: none"))
        val words = GameLife.noteText(0, 21_000, ShaderCache.endCrash(listOf(fdsan)))
        SetupBridge.publish(SetupFlow.Inputs(path = "/g", folderFound = true, gameClosed = words))
        val t = StartupDiag.text(ctx, emptyList())
        assertTrue(t, t.contains("Game closed words: The game crashed (Android's file handle check in a game process) after 21 s."))
        assertEquals("the old label hid them", "Game closed note: <text>; saved report: none", Redact.text("Game closed note: none; saved report: none"))
    }

    @Test fun earlyCrashesAreCountedUntilTheWorldIsReached() {
        assertEquals(0, LastRun.earlyCrashes)
        game(0, listOf(fdsan)); assertEquals(1, LastRun.earlyCrashes)
        game(139); assertEquals("a fault's signal as the status", 2, LastRun.earlyCrashes)
        restartApp(); assertEquals("kept over DS Forever's restart", 2, LastRun.earlyCrashes)
        // not counted, and not a reset either: a normal close, an error status, a kill, an end of ours
        game(0); game(3); game(137); game(0, listOf(fdsan), closer = "Exit game from the menu")
        assertEquals(2, LastRun.earlyCrashes)
        val quick = GameLife.quickExits
        game(0, listOf(fdsan)); assertEquals(3, LastRun.earlyCrashes)
        assertEquals("the starts that fail at once are counted apart", 0, GameLife.quickExits); assertEquals(0, quick)
        // the world reached: afresh, even when that game crashes later
        game(0, listOf(fdsan), world = true); assertEquals(0, LastRun.earlyCrashes)
        restartApp(); assertEquals(0, LastRun.earlyCrashes)
    }
}

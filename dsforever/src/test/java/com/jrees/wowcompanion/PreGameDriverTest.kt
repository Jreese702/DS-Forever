package com.jrees.wowcompanion

import android.app.ApplicationExitInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import com.jrees.wowcompanion.GraphicsDriver.Choice as C

/**
 * fix/duo-city-memory (the owner, 2026-12-02, the Retroid Pocket Duo: "Did we try the new video driver on the duo? I cant turn it on
 * before it crashes", then "The game before I can even get to the settings"): the Graphics driver choice on the chooser's Menu before
 * Play (the same setting and warning as Settings' row), and the chooser's one-line notice after two low-memory kills in a row.
 */
class PreGameDriverTest {

    private fun src(name: String): String =
        listOf("../companion/app/src/main/java/com/jrees/wowcompanion/$name", "companion/app/src/main/java/com/jrees/wowcompanion/$name")
            .map { File(it) }.first { it.isFile }.readText()

    @Test fun theChoosersMenuHasTheDriverRowWhereSettingsHasIt() {
        assertTrue("before Play, where Settings shows the row", StartMenu.driverRow(game = false, rowShown = true))
        assertFalse("not where Settings has no row (every Thor without a test driver)", StartMenu.driverRow(game = false, rowShown = false))
        assertFalse("the waiting screen's Menu (a game running) is unchanged", StartMenu.driverRow(game = true, rowShown = true))
        // a press steps through the offered choices, wrapping, as the row's segments
        val all = listOf(C.RECOMMENDED, C.TEST_MESA, C.DD_TURNIP)
        assertEquals(C.TEST_MESA, StartMenu.nextDriver(C.RECOMMENDED, all))
        assertEquals(C.DD_TURNIP, StartMenu.nextDriver(C.TEST_MESA, all))
        assertEquals(C.RECOMMENDED, StartMenu.nextDriver(C.DD_TURNIP, all))
        assertEquals("a choice no longer offered: the first", C.RECOMMENDED, StartMenu.nextDriver(C.DD_TURNIP, listOf(C.RECOMMENDED, C.TEST_MESA)))
        assertEquals(C.RECOMMENDED, StartMenu.nextDriver(C.RECOMMENDED, emptyList()))
        // the row's warning beside a test driver (the generic Adreno 7xx profile's), none on Recommended or on a Thor
        assertEquals("DD-Turnip 1.1.0 (Test may not start)", StartMenu.driverValue(C.DD_TURNIP, GraphicsDriver.GENERIC_WARNING))
        assertEquals("Recommended", StartMenu.driverValue(C.RECOMMENDED, GraphicsDriver.GENERIC_WARNING))
        assertEquals("DD-Turnip 1.1.0", StartMenu.driverValue(C.DD_TURNIP, null))
        // the same saved setting as Settings' row, and the Duo is offered DD-Turnip (an Adreno 7xx, the generic profile takes tests)
        val menu = src("StartMenu.kt")
        assertTrue("Settings.graphicsDriver = nextDriver(Settings.graphicsDriver, GraphicsDriver.offered())" in menu)
        assertTrue("driverValue(Settings.graphicsDriver, GraphicsDriver.warning())" in menu)
        assertTrue(C.DD_TURNIP in GraphicsDriver.offered(setOf("dd-turnip-1.1.0.zip"), a7xx = true))
        assertTrue(GraphicsDriver.rowShown(takesTests = true, present = setOf("dd-turnip-1.1.0.zip"), a7xx = true))
        // the launcher sets what the row needs at its composition, which the chooser's route composes too (the checks run there)
        assertTrue(StartMode.runsChecks(StartMode.Route.Chooser))
    }

    /**
     * 1561 (the owner, 2026-12-02: "great news, I swapped to the new driver and was able to walk into stormwind without crashing", the
     * pick "Default on the Duo now"): the Duo's default is DD-Turnip, an explicit pick wins, a default that failed to load falls back
     */
    @Test fun theDuosDefaultIsDdTurnipAndAnExplicitPickWins() {
        val dd = setOf("dd-turnip-1.1.0.zip")
        // only the Duo, the generic Adreno 7xx profile, a test build, with DD-Turnip in the APK
        assertTrue(GraphicsDriver.duoDefaultOn(generic = true, a7xx = true, duo = true, testBuild = true, present = dd))
        assertFalse("a release build", GraphicsDriver.duoDefaultOn(true, true, true, testBuild = false, present = dd))
        assertFalse("another Adreno 7xx (generic profile)", GraphicsDriver.duoDefaultOn(true, true, duo = false, testBuild = true, present = dd))
        assertFalse("a Thor (not generic)", GraphicsDriver.duoDefaultOn(false, true, true, true, dd))
        assertFalse("no DD-Turnip in the APK", GraphicsDriver.duoDefaultOn(true, true, true, true, emptySet()))
        // nothing picked: DD-Turnip on the Duo, Recommended elsewhere
        assertEquals(C.DD_TURNIP, GraphicsDriver.resolve(null, duo = true, state = null))
        assertEquals(C.DD_TURNIP, GraphicsDriver.resolve(null, duo = true, state = GraphicsDriver.DEFAULT_OK))
        assertEquals(C.RECOMMENDED, GraphicsDriver.resolve(null, duo = false, state = null))
        // an explicit pick wins, Recommended (the phone's driver) included
        assertEquals(C.RECOMMENDED, GraphicsDriver.resolve("recommended", duo = true, state = null))
        assertEquals(C.TEST_MESA, GraphicsDriver.resolve("test-mesa-26.3.1", duo = true, state = null))
        assertEquals("a pick of DD-Turnip after its default failed", C.DD_TURNIP,
            GraphicsDriver.resolve("dd-turnip-1.1.0", duo = true, state = GraphicsDriver.DEFAULT_FAILED))
        // a default that failed to load: the phone's driver from the next start; an unconfirmed start counts once nothing watches it
        assertEquals(C.RECOMMENDED, GraphicsDriver.resolve(null, duo = true, state = GraphicsDriver.DEFAULT_FAILED))
        assertEquals(C.RECOMMENDED, GraphicsDriver.resolve(null, duo = true, state = GraphicsDriver.DEFAULT_TRYING))
        assertEquals("this run's own start, still watched", C.DD_TURNIP,
            GraphicsDriver.resolve(null, duo = true, state = GraphicsDriver.DEFAULT_TRYING, watching = true))
        // the watch's verdict for a start by default: ok only with DD-Turnip's own folder mapped
        val byDefault = GraphicsDriver.Launch(C.DD_TURNIP, "DD-Turnip-1.1.0-DSF-ICD", "", 0L, byDefault = true)
        assertEquals(GraphicsDriver.DEFAULT_OK, GraphicsDriver.defaultVerdict(byDefault, "DD-Turnip-1.1.0-DSF-ICD"))
        assertEquals(GraphicsDriver.DEFAULT_FAILED, GraphicsDriver.defaultVerdict(byDefault, GraphicsDriver.SYSTEM))
        assertEquals("nothing seen", GraphicsDriver.DEFAULT_FAILED, GraphicsDriver.defaultVerdict(byDefault, null))
        val fellBack = byDefault.copy(requested = GraphicsDriver.SYSTEM_REQUEST, note = "did not unpack")
        assertEquals("the unpack fell back", GraphicsDriver.DEFAULT_FAILED, GraphicsDriver.defaultVerdict(fellBack, GraphicsDriver.SYSTEM))
        assertNull("a pick: no verdict", GraphicsDriver.defaultVerdict(byDefault.copy(byDefault = false), GraphicsDriver.SYSTEM))
        // the row and the chooser show the default, the phone's driver one tap away, and no warning
        assertEquals("DD-Turnip (default)", GraphicsDriver.words(C.DD_TURNIP, duo = true))
        assertEquals("Phone's driver", GraphicsDriver.words(C.RECOMMENDED, duo = true))
        assertEquals("DD-Turnip 1.1.0", GraphicsDriver.words(C.DD_TURNIP, duo = false))
        assertNull(GraphicsDriver.warning(generic = true, duo = true))
        assertEquals(GraphicsDriver.GENERIC_WARNING, GraphicsDriver.warning(generic = true, duo = false))
        assertEquals(C.RECOMMENDED, StartMenu.nextDriver(C.DD_TURNIP, listOf(C.RECOMMENDED, C.TEST_MESA, C.DD_TURNIP)))
        // the wiring: a pick is saved even when it equals the default; the launcher marks a start by default and arms the watch
        val settings = src("Settings.kt")
        assertTrue("if (v != graphicsDriver || !graphicsDriverPicked)" in settings)
        val launcher = listOf("../app/src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt",
            "app/src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt").map { File(it) }.first { it.isFile }.readText()
        assertTrue("G.markLaunched(choice, pick.driver, pick.note, tuDebug = tu, byDefault = byDefault)" in launcher)
        assertTrue("defaultState = { com.jrees.wowcompanion.Settings.graphicsDriverDefaultState = it }" in launcher)
        assertTrue("Settings.graphicsDriverDefaultState = G.DEFAULT_FAILED" in launcher)
    }

    @Test fun twoLowMemoryKillsInARowShowTheNotice() {
        val low = ApplicationExitInfo.REASON_LOW_MEMORY
        assertEquals(1, LastRun.nextLowKills(0, low, gameRunning = true))
        assertEquals(2, LastRun.nextLowKills(1, low, gameRunning = true))
        assertEquals("another end with the game running starts again", 0, LastRun.nextLowKills(2, ApplicationExitInfo.REASON_CRASH, true))
        assertEquals("no game running: no change", 1, LastRun.nextLowKills(1, low, gameRunning = false))
        assertNull(LastRun.noticeWords(1, driverRow = true))
        assertEquals("Low memory closed the game 2 times: try Menu > Graphics driver", LastRun.noticeWords(2, driverRow = true))
        assertEquals("Low memory closed the game 3 times in a row", LastRun.noticeWords(3, driverRow = false))
        val last = src("LastRun.kt")
        assertTrue("a game that ends while DS Forever lives starts the count again", "remove(KEY_LOW_KILLS)" in last)
        val chooser = src("ChooserPanel.kt")
        assertTrue("LastRun.noticeWords(LastRun.lowKills, StartMenu.driverRow(false))" in chooser)
    }
}

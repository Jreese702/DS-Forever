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

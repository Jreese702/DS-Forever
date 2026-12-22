package com.jrees.wowcompanion.fork

import com.jrees.wowcompanion.fork.PadFocus.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TWO SCREENS: THE PAD DRIVES DS FOREVER FROM THE START (the owner, 2026-12-01, first run on the Retroid Pocket Duo: "the game did not
 * gram the retroid duos inputs for the bottom screen I had to touch the local play button"). The Duo's dumpsys: the top focused display
 * was the bottom one (display 2: the Retroid's SecondaryDisplayLauncher focused there, our Presentation NOT_FOCUSABLE over it), the
 * launcher's activity focused on display 0 only. The rule: the launcher's task forward while it is not Android's top resumed activity -
 * before the game only, never on the Thor, never on a one-screen device, never in single screen mode or Swap screens.
 */
class PadFocusTest {
    /** the Duo at the start: display 0 = the top screen (the launcher), display 2 = the bottom (our Presentation), no answer yet */
    private val duo = PadFocus.State(thor = false, single = false, swap = false, gameDisplay = 0, bottomDisplay = 2, presentation = true,
        bottomShown = true, gameOn = false, running = true, hidden = false, finishing = false, topResumed = null, typing = false,
        ownActivityThere = false, keysPaused = false, tries = 0)

    @Test fun theDevicesByName() {
        assertTrue(PadFocus.thor("AYN", "AYN Thor"))                     // the Thor's Build strings (problem reports: "AYN AYN Thor")
        assertTrue(PadFocus.thor("ayn ", "Thor"))
        assertFalse(PadFocus.thor("Moorechip", "Retroid Pocket Duo"))
        assertFalse(PadFocus.thor("Retroid", "Retroid Pocket 5"))
        assertFalse(PadFocus.thor("AYN", "Odin2"))
        assertFalse(PadFocus.thor(null, null))
    }

    @Test fun theDuoLayoutTakesTheKeysForTheBottomScreen() {
        assertEquals("no top-resumed answer after the grace: the launcher's task forward", Step.BRING_FRONT, PadFocus.decide(duo))
        assertEquals("Android said another screen has them", Step.BRING_FRONT, PadFocus.decide(duo.copy(topResumed = false)))
        assertEquals("tries left", Step.BRING_FRONT, PadFocus.decide(duo.copy(tries = PadFocus.MAX_TRIES - 1)))
        // by layout, not by display number or size: any other bottom display id behaves the same
        assertEquals(Step.BRING_FRONT, PadFocus.decide(duo.copy(bottomDisplay = 7)))
    }

    @Test fun theKeysOursAlreadyNothing() {
        assertEquals(Step.NONE, PadFocus.decide(duo.copy(topResumed = true)))
    }

    @Test fun theThorLayoutIsUnchanged() {
        // the Thor: game on display 0, our Presentation on display 4; whatever Android answers, nothing ever moves there
        val thor = duo.copy(thor = true, bottomDisplay = 4)
        for (top in listOf(null, false, true)) for (game in listOf(false, true)) for (tries in 0..PadFocus.MAX_TRIES)
            assertEquals("Thor top=$top game=$game tries=$tries", Step.NONE, PadFocus.decide(thor.copy(topResumed = top, gameOn = game, tries = tries)))
    }

    @Test fun inGameInputIsUnchanged() {
        assertEquals(Step.NONE, PadFocus.decide(duo.copy(gameOn = true)))
        assertEquals(Step.NONE, PadFocus.decide(duo.copy(gameOn = true, topResumed = false)))
    }

    @Test fun aOneScreenDeviceIsUnchanged() {
        assertEquals("no bottom window", Step.NONE, PadFocus.decide(duo.copy(bottomDisplay = null, presentation = false, bottomShown = false)))
        assertEquals("single screen mode (its own keysTop rules)", Step.NONE,
            PadFocus.decide(duo.copy(single = true, bottomDisplay = 0, presentation = false)))
        assertEquals("single screen mode on a two-screen device", Step.NONE, PadFocus.decide(duo.copy(single = true)))
    }

    @Test fun swapScreensAndOddLayoutsAreUnchanged() {
        assertEquals("Swap screens (its own activity rules)", Step.NONE, PadFocus.decide(duo.copy(swap = true)))
        assertEquals("the launcher not on the top screen yet (moveToTop's move)", Step.NONE, PadFocus.decide(duo.copy(gameDisplay = 2)))
        assertEquals("the bottom window on the game's display", Step.NONE, PadFocus.decide(duo.copy(bottomDisplay = 0)))
        assertEquals("not the Presentation", Step.NONE, PadFocus.decide(duo.copy(presentation = false)))
        assertEquals("parked / not up", Step.NONE, PadFocus.decide(duo.copy(bottomShown = false)))
    }

    @Test fun neverOverThePlayersOwnUse() {
        assertEquals("the launcher away (Home)", Step.NONE, PadFocus.decide(duo.copy(hidden = true)))
        assertEquals("stopped", Step.NONE, PadFocus.decide(duo.copy(running = false)))
        assertEquals("finishing", Step.NONE, PadFocus.decide(duo.copy(finishing = true)))
        assertEquals("a field of ours types", Step.NONE, PadFocus.decide(duo.copy(typing = true)))
        assertEquals("a picker of ours on the bottom screen", Step.NONE, PadFocus.decide(duo.copy(ownActivityThere = true)))
        assertEquals("an activity of ours on the other screen", Step.NONE, PadFocus.decide(duo.copy(keysPaused = true)))
        assertEquals("never a loop", Step.NONE, PadFocus.decide(duo.copy(tries = PadFocus.MAX_TRIES)))
        assertEquals(3, PadFocus.MAX_TRIES)
        assertTrue("well after Android's own answer", PadFocus.GRACE_MS >= 1_000L)
    }

    @Test fun theWiringInTheSources() {
        val src = source("DsForeverScreen.kt")
        // the Thor: every entry returns before anything (no look scheduled, no move). Issue 56 (2026-12-21): padNote is no such entry any
        // more - Android's answer feeds the in-game guard there too (KeepTopTest); its start pages' look returns here
        assertTrue(src.contains("private val thorDevice: Boolean = PadFocus.thor(android.os.Build.MANUFACTURER, android.os.Build.MODEL)"))
        assertTrue(src.contains("private val startPadOff: Boolean = thorDevice"))
        for (f in listOf("internal fun padFocusSoon(why: String) {", "internal fun padFocusNow(why: String) {"))
            assertTrue(f, src.substringAfter(f).trimStart().startsWith("if (startPadOff"))
        // the move is the #383 / #384 one (moveTaskToFront through gameToFront), never a startActivity (it pauses the launcher)
        val block = src.substringAfter("// ---- TWO SCREENS: THE PAD'S KEYS AT THE START").substringBefore("// ---- SINGLE SCREEN MODE")
        assertTrue(block.contains("gameToFront(\"two screens: the pad's keys were on display"))
        assertFalse(block.contains("startActivity") || block.contains("moveToFront()") || block.contains("FLAG_NOT_FOCUSABLE"))
        // keysTop's single-screen rules as before, with the answer noted first
        val keys = src.substringAfter("internal fun keysTop(top: Boolean, replay: String? = null) {").substringBefore("\n    }")
        assertTrue(keys.trimStart().startsWith("topNow = top\n        padNote(top)"))
        // the answer is forgotten at each resume; a hide cancels the look; an open / a return asks one
        assertTrue(src.substringAfter("    fun show() {").substringBefore("\n    }").contains("padTop = null; padTries = 0"))
        assertTrue(src.substringAfter("fun hide(park: Boolean = true) {").substringBefore("\n    }").contains("main.removeCallbacks(padLook)"))
        assertTrue(src.contains("verifySoon(); padFocusSoon(\"the bottom window opened\")"))
        val two = src.substringAfter("private fun twoScreens(").substringBefore("\n    }\n")
        assertTrue(two.contains("if (pick != null && shown?.alive == true && shown?.parked != true) padFocusSoon(\"the bottom window up\")"))
        // the bottom window stays NOT focusable (the game keeps the focus in-game)
        val pres = src.substringAfter("private class HostPresentation(")
        assertTrue(pres.substringAfter("override fun onCreate(savedInstanceState: Bundle?) {").substringBefore("\n    }")
            .contains("WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,"))
        assertTrue(pres.contains("override val ownActivityUp: Boolean get() = held"))
    }

    private fun source(name: String): String =
        listOf("src/main/java/com/jrees/wowcompanion/fork/$name", "dsforever/src/main/java/com/jrees/wowcompanion/fork/$name")
            .map { java.io.File(it) }.first { it.canRead() }.readText()
}

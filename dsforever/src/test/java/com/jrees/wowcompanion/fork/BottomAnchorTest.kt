package com.jrees.wowcompanion.fork

import com.jrees.wowcompanion.fork.BottomAnchor.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * THE BOTTOM ANCHOR (fix/duo-bottom-anchor, 2026-12-03): an activity of ours as display 2's top task under the Presentation while the
 * game runs on a two-screen device that is not the Thor, so the device's own bottom launcher is never started again by the low-memory
 * killer's kills (the Duo's adj 50 deaths). Started once at the game's attach, finished with the game, the return of the launcher's
 * away, one screen mode, Swap screens and Streaming; never over our own bottom activities; never in a loop.
 */
class BottomAnchorTest {
    private val play = BottomAnchor.State(thor = false, sdk = 33, single = false, swap = false, stream = false, gameDisplay = 0,
        bottomDisplay = 2, presentation = true, bottomShown = true, gameOn = true, running = true, hidden = false, finishing = false,
        typing = false, ownActivityThere = false, keysPaused = false, off = false, anchorDisplay = null)
    private val up = play.copy(anchorDisplay = 2)

    private fun d(s: BottomAnchor.State, starts: List<Long> = emptyList(), game: Int = 0, now: Long = 100_000L) =
        BottomAnchor.decide(s, starts, game, now)

    @Test fun theGameOnTwoScreensStartsIt() {
        assertNull(BottomAnchor.notWanted(play))
        assertEquals(Step.START, d(play).step)
        assertEquals("display 2", d(play).why)
        assertEquals("one up on the bottom window's display stays", Step.NONE, d(up).step)
        assertFalse(d(up).refusal)
    }

    @Test fun neverWhereItDoesNotBelong() {
        for ((s, why) in listOf(play.copy(thor = true) to "the Thor", play.copy(sdk = 28) to "Android 28", play.copy(stream = true) to "Streaming",
                play.copy(single = true) to "one screen mode", play.copy(swap = true) to "Swap screens", play.copy(gameOn = false) to "no game",
                play.copy(hidden = true) to "the launcher is away", play.copy(running = false) to "the launcher is away",
                play.copy(finishing = true) to "the launcher is away", play.copy(gameDisplay = 2) to "the game on display 2",
                play.copy(bottomDisplay = null) to "no bottom window on another display",
                play.copy(bottomDisplay = 0) to "no bottom window on another display",
                play.copy(presentation = false) to "the bottom window is no Presentation",
                play.copy(bottomShown = false) to "the bottom window is not shown")) {
            assertEquals(why, BottomAnchor.notWanted(s))
            assertEquals("none up: nothing ($why)", BottomAnchor.Verdict(Step.NONE, why), d(s))
            assertEquals("one up: finished ($why)", BottomAnchor.Verdict(Step.FINISH, why), d(s.copy(anchorDisplay = 2)))
        }
    }

    @Test fun anotherDisplayIsFinishedThenStartedAgain() {
        val moved = up.copy(bottomDisplay = 3)
        assertEquals(Step.FINISH, d(moved).step)
        assertEquals(Step.START, d(moved.copy(anchorDisplay = null)).step)
    }

    @Test fun neverOverOurOwnActivitiesButKeptUnderThem() {
        for (s in listOf(play.copy(ownActivityThere = true), play.copy(keysPaused = true), play.copy(typing = true))) {
            assertEquals(Step.NONE, d(s).step); assertTrue(d(s).refusal)
            assertEquals("an anchor already up stays under them", Step.NONE, d(s.copy(anchorDisplay = 2)).step)
        }
    }

    @Test fun neverALoop() {
        val now = 100_000L
        assertEquals(Step.START, d(play, listOf(now - 1_000L, now - 2_000L), now = now).step)
        val full = d(play, listOf(now - 1_000L, now - 2_000L, now - 3_000L), now = now)
        assertEquals(Step.NONE, full.step); assertTrue(full.refusal)
        assertEquals("old starts fall out", Step.START, d(play, listOf(now - 61_000L, now - 62_000L, now - 63_000L), now = now).step)
        assertEquals(Step.NONE, d(play, game = BottomAnchor.GAME_MAX).step)
        assertEquals(Step.START, d(play, game = BottomAnchor.GAME_MAX - 1).step)
        assertEquals("off for this run", Step.NONE, d(play.copy(off = true)).step)
        assertTrue(BottomAnchor.startAllowed(emptyList(), 0L))
    }

    @Test fun theControllerGoesBackToTheGame() {
        assertTrue(BottomAnchor.giveBack(up, resumed = true))
        assertFalse("Home / the screen off", BottomAnchor.giveBack(up, resumed = false))
        assertFalse(BottomAnchor.giveBack(up.copy(typing = true), true))
        assertFalse(BottomAnchor.giveBack(up.copy(ownActivityThere = true), true))
        assertFalse(BottomAnchor.giveBack(up.copy(keysPaused = true), true))
        assertFalse(BottomAnchor.giveBack(up.copy(hidden = true), true))
        assertFalse(BottomAnchor.giveBack(up.copy(gameOn = false), true))
        assertFalse(BottomAnchor.giveBack(up.copy(thor = true), true))
    }

    @Test fun aPauseAtTheStartTurnsItOff() {
        assertTrue(BottomAnchor.pausedByStart(10_000L, 10_400L))
        assertTrue(BottomAnchor.pausedByStart(10_000L, 10_000L + BottomAnchor.PAUSE_AT_START_MS))
        assertFalse(BottomAnchor.pausedByStart(10_000L, 12_000L))
        assertFalse("no start", BottomAnchor.pausedByStart(0L, 400L))
    }

    private fun src(vararg names: String): String = names.map { File(it) }.first { it.exists() }.readText()
    private val screen by lazy { src("src/main/java/com/jrees/wowcompanion/fork/DsForeverScreen.kt", "dsforever/src/main/java/com/jrees/wowcompanion/fork/DsForeverScreen.kt") }

    @Test fun theScreenWiresIt() {
        val t = screen
        assertTrue("at the game's attach", t.substringAfter("fun attachGame(").substringBefore("fun attachStream(").contains("anchorSoon(\"the game screen up\")"))
        assertFalse("never for Streaming's attach", t.substringAfter("fun attachStream(").substringBefore("fun signInBoard(").contains("anchorSoon("))
        assertTrue("finished with the game", t.substringAfter("fun detachGame()").substringBefore("private fun reclaim()").contains("anchorFinish(\"the game screen went\")"))
        assertTrue("finished at stop()", t.substringAfter("    fun stop() {").substringBefore("private val gameUpHook").contains("anchorFinish("))
        assertTrue("finished at the hide", t.substringAfter("fun hide(park: Boolean = true) {").substringBefore("val w = shown ?: return").contains("anchorFinish(\"the launcher went to the background\")"))
        assertTrue("the pause check", t.substringAfter("fun hide(park: Boolean = true) {").contains("BottomAnchor.pausedByStart("))
        assertTrue("finished at the one screen switch", t.substringAfter("internal fun toggleSingle(").substringBefore("private val keysPaused").contains("anchorFinish(\"one screen"))
        assertTrue("finished in one screen mode", Regex("""if \(SingleScreen\.inUse\) \{\s+anchorFinish\("one screen mode"\)""").containsMatchIn(t))
        assertTrue("looked at with the bottom window", t.substringAfter("private fun twoScreens(").substringBefore("if (pick?.activity == true)").contains("anchorSoon("))
        assertTrue("and at a keep-top loss", t.substringAfter("private fun padNote(top: Boolean) {").substringBefore("private fun keepTopState(").contains("anchorSoon(\"keep top: the top went\")"))
        assertTrue("our own activity's close", t.substringAfter("override fun hostHeld(").substringBefore("private fun heldUp()").contains("anchorHeld(on,"))
        assertTrue("the Thor: padOff first", t.substringAfter("private fun anchorSoon(why: String, start: Boolean = true) {").trimStart().startsWith("if (padOff || !gameOn) return"))
        assertTrue("the Thor: padOff first", t.substringAfter("private fun anchorLook(why: String, start: Boolean) {").trimStart().startsWith("if (padOff) return"))
        assertTrue("the decision is the pure one", t.contains("BottomAnchor.decide(st, anchorStarts, anchorGameStarts, now, startLook = start)"))
        assertTrue("the start is on the bottom window's display",
            t.substringAfter("private fun anchorStart(").contains("ActivityOptions.makeBasic().setLaunchDisplayId(display).toBundle())"))
        assertTrue("the controller back right after the start",
            t.substringAfter("private fun anchorStart(").substringBefore("private fun anchorFinish(").contains("main.post { anchorGiveBack(\"right after the start\") }"))
        assertTrue("its own fresh task", t.substringAfter("private fun anchorStart(").contains("Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK"))
        assertTrue("the give-back moves only the game's task", t.substringAfter("private fun anchorGiveBack(").contains("toFront(a, a.taskId, \"bottom anchor\")"))
        assertTrue("one count with keep-top", t.substringAfter("private fun anchorGiveBack(").contains("keepTopClaim(now)"))
        // the keep-top guard stays the backstop
        assertTrue(t.contains("main.postDelayed(gameTopLook, PadFocus.GAME_LOOK_MS)"))
        assertTrue(t.contains("PadFocus.decideRank("))
    }

    @Test fun everyStepIsInMemTxt() {
        val t = screen
        for (line in listOf("bottom anchor: start on display", "bottom anchor: finish on display", "bottom anchor: no start (",
                "bottom anchor: start failed on display", "bottom anchor: never came on display", "bottom anchor: up on display",
                "bottom anchor: one nobody asked for closes", "bottom anchor: closed by Android on display", "bottom anchor: off for this game",
                "bottom anchor: the game's task to the front (", "bottom anchor: the controller left there ("))
            assertTrue(line, t.contains("MemWatch.note(\"$line"))
    }

    @Test fun theActivity() {
        val a = src("src/main/java/com/jrees/wowcompanion/fork/BottomAnchorActivity.kt", "dsforever/src/main/java/com/jrees/wowcompanion/fork/BottomAnchorActivity.kt")
        assertTrue("only the asked one stays", a.contains("s.anchorAdopt(this, here)"))
        assertTrue("never focusable", a.contains("WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE"))
        assertTrue("its top goes back to the game", a.substringAfter("onTopResumedActivityChanged(").contains("screen?.anchorTop(this)"))
        assertTrue(a.contains("screen?.anchorReleased(this)"))
    }

    @Test fun theManifestAddsAnActivityAndNoPermission() {
        val m = src("src/main/AndroidManifest.xml", "dsforever/src/main/AndroidManifest.xml")
        val entry = m.substringAfter("android:name=\"com.jrees.wowcompanion.fork.BottomAnchorActivity\"").substringBefore("/>")
        assertTrue(entry.contains("android:exported=\"false\""))
        assertTrue(entry.contains("android:excludeFromRecents=\"true\""))
        assertTrue("an affinity of its own", entry.contains("android:taskAffinity=\"\""))
        assertTrue(entry.contains("android:resizeableActivity=\"true\""))
        assertFalse("no process of its own (the same process is the point)", entry.contains("android:process"))
        assertEquals("the four permissions as before", listOf("INTERNET", "ACCESS_NETWORK_STATE", "REORDER_TASKS", "WAKE_LOCK"),
            Regex("<uses-permission android:name=\"android.permission.([A-Z_]+)\"").findAll(m).map { it.groupValues[1] }.toList())
    }
    // ---- THE LID AND THE SLEEP (the int/1568 regression: DuoLidLifecycleTest saw the anchor started at the lid's reopen)

    @Test fun neverWithTheScreenOffOrTheBottomDisplayGoneOrOff() {
        for ((s, why) in listOf(play.copy(awake = false) to "the screen is off", play.copy(bottomOn = false) to "the bottom display is off or gone")) {
            assertEquals(why, BottomAnchor.notWanted(s))
            assertEquals("none up: nothing ($why)", BottomAnchor.Verdict(Step.NONE, why), d(s))
            assertEquals("one up: finished ($why)", BottomAnchor.Verdict(Step.FINISH, why), d(s.copy(anchorDisplay = 2)))
        }
        assertEquals("the Thor first, whatever the screens do", "the Thor", BottomAnchor.notWanted(play.copy(thor = true, awake = false, bottomOn = false)))
    }

    @Test fun aDisplayEventsLookNeverStartsIt() {
        val v = BottomAnchor.decide(play, emptyList(), 0, 100_000L, startLook = false)
        assertEquals(Step.NONE, v.step); assertFalse("no refusal logged for a display event", v.refusal)
        assertEquals("one up stays", Step.NONE, BottomAnchor.decide(up, emptyList(), 0, 100_000L, startLook = false).step)
        assertEquals("one up is still finished when the display goes", Step.FINISH,
            BottomAnchor.decide(up.copy(bottomOn = false), emptyList(), 0, 100_000L, startLook = false).step)
        assertEquals("one on another display is still finished", Step.FINISH,
            BottomAnchor.decide(up.copy(bottomDisplay = 3), emptyList(), 0, 100_000L, startLook = false).step)
    }

    @Test fun disarmedAfterTheLidUntilTheGameIsUpAgain() {
        val slept = play.copy(armed = false)
        assertEquals(Step.NONE, d(slept).step); assertTrue(d(slept).refusal)
        assertEquals("an anchor up while disarmed is not finished for it", Step.NONE, d(slept.copy(anchorDisplay = 2)).step)
        assertEquals("armed again, the screen on, the bottom display ON: started", Step.START, d(slept.copy(armed = true)).step)
        assertEquals("armed but the bottom display still off: nothing", Step.NONE, d(play.copy(bottomOn = false)).step)
    }

    @Test fun theScreenWiresTheLidRules() {
        // the display listener's look (twoScreens) never starts; the return starts only after the player's own leave
        assertTrue(screen.contains("anchorSoon(\"the bottom window looked at\", start = false)"))
        assertTrue(screen.contains("if (!wasHidden) anchorArmed = leaveHint && interactive else if (!interactive) anchorArmed = false"))
        assertTrue("armed at the game screen's attach", screen.contains("anchorArmed = true; anchorSoon(\"the game screen up\")"))
        assertTrue("the state reads the screen and the bottom display", screen.contains("awake = awakeNow(), bottomOn = bottomOnNow(w?.displayId), armed = anchorArmed"))
        assertTrue("a hide drops a pending look", screen.contains("main.removeCallbacks(anchorLookRun); anchorLookStart = false"))
        assertTrue("ON only", screen.contains("d.isValid && d.state == Display.STATE_ON"))
    }
}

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
        assertTrue("the Thor: padOff first", t.substringAfter("private fun anchorSoon(why: String, ms: Long = BottomAnchor.LOOK_MS) {").trimStart().startsWith("if (padOff || !gameOn) return"))
        assertTrue("the Thor: padOff first", t.substringAfter("private fun anchorLook(why: String) {").trimStart().startsWith("if (padOff) return"))
        assertTrue("the Thor: padOff first", t.substringAfter("private fun anchorDisarmCheck(why: String) {").trimStart().startsWith("if (padOff || !gameOn || !anchorArmed) return"))
        assertTrue("the decision is the pure one", t.contains("BottomAnchor.decide(st, anchorStarts, anchorGameStarts, now, anchorWantedSince)"))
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

    // ---- ROUND 2 (the review of c87f37206): one decision on every event; only the lid / the sleep disarm; the settle brings it back

    @Test fun everyLookIsTheSameDecision() {
        // no "display event" look any more: a look with everything in place starts it, whoever asked
        assertFalse("no start flag on the look", screen.contains("anchorLookStart"))
        assertFalse(screen.contains("start = false"))
        assertTrue("the look runs the one decision", screen.contains("private val anchorLookRun = Runnable { anchorLook(anchorWhy) }"))
        // and a display gone / OFF can only ever finish it (the hard conditions come first)
        assertEquals(BottomAnchor.Verdict(Step.FINISH, "the bottom display is off or gone"), d(up.copy(bottomOn = false)))
        assertEquals(BottomAnchor.Verdict(Step.NONE, "the bottom display is off or gone"), d(play.copy(bottomOn = false)))
        assertEquals(BottomAnchor.Verdict(Step.NONE, "no bottom window on another display"), d(play.copy(bottomDisplay = null)))
    }

    /** finding 1: single screen mode switched off during a game - the two-screen look starts it again */
    @Test fun oneScreenOffBringsItBack() {
        assertEquals(Step.FINISH, d(up.copy(single = true)).step)
        val twoAgain = play.copy(single = false)
        assertEquals("the look after the switch starts it", Step.START, d(twoAgain).step)
        val sw = screen.substringAfter("internal fun toggleSingle(").substringBefore("private val keysPaused")
        assertTrue("finished at the switch, then the screens looked at", sw.indexOf("anchorFinish(\"one screen") in 0 until sw.indexOf("update()"))
        assertTrue("twoScreens looks (no start flag)", screen.substringAfter("private fun twoScreens(").substringBefore("if (pick?.activity == true)")
            .contains("anchorSoon(\"the bottom window looked at\")"))
    }

    /** finding 2: the Presentation lost mid-game and reopened, or the bottom display back with a new id */
    @Test fun thePresentationLostOrANewDisplayIdBringsItBack() {
        // lost: no bottom window - finished; reopened on the same display - started again (still armed: no lid)
        assertEquals(Step.FINISH, d(up.copy(bottomDisplay = null, bottomShown = false)).step)
        assertEquals(Step.START, d(play).step)
        // reopened before the look: the anchor kept
        assertEquals(Step.NONE, d(up).step)
        // a new id: the old one finished AND a look asked again, which starts it on the new display
        val moved = d(up.copy(bottomDisplay = 5))
        assertEquals(Step.FINISH, moved.step); assertEquals(BottomAnchor.LOOK_MS, moved.lookAgainMs)
        assertEquals(Step.START, d(play.copy(bottomDisplay = 5)).step)
        assertEquals("display 5", d(play.copy(bottomDisplay = 5)).why)
        // the wiring: lost() looks, and a verdict's look-again is posted after the finish
        assertTrue(screen.substringAfter("internal fun lost(").substringBefore("private val cancels").contains("anchorSoon(\"the bottom window lost\")"))
        val look = screen.substringAfter("private fun anchorLook(why: String) {").substringBefore("private fun anchorStart(")
        assertTrue(look.contains("if (v.lookAgainMs > 0L) anchorSoon(why, v.lookAgainMs)"))
        assertTrue("after the finish (which drops a pending look)", look.indexOf("anchorFinish(v.why)") < look.indexOf("v.lookAgainMs > 0L"))
    }

    /** finding 3: only the lid / the sleep disarm - never a pause without a leave hint with the screen on (a call, an alarm, a notification) */
    @Test fun onlyTheLidOrTheSleepDisarms() {
        assertFalse("another app over us, the screen on, the bottom display ON", BottomAnchor.disarms(awake = true, hidden = true, bottomOn = true))
        assertFalse("the Presentation's display gone in play (not away): never disarmed", BottomAnchor.disarms(awake = true, hidden = false, bottomOn = false))
        assertTrue("the screen off", BottomAnchor.disarms(awake = false, hidden = true, bottomOn = true))
        assertTrue("the screen off in play", BottomAnchor.disarms(awake = false, hidden = false, bottomOn = true))
        assertTrue("the bottom display OFF / gone while away (the lid)", BottomAnchor.disarms(awake = true, hidden = true, bottomOn = false))
        // the hide no longer reads the leave hint for it; the display listener checks while away (update() does nothing then)
        val hide = screen.substringAfter("fun hide(park: Boolean = true) {").substringBefore("val w = shown ?: return")
        assertFalse(hide.contains("anchorArmed = leaveHint"))
        assertTrue(hide.contains("anchorDisarmCheck(\"the launcher went to the background\")"))
        val listener = screen.substringAfter("private val listener = object : DisplayManager.DisplayListener {").substringBefore("private val displaySettle")
        assertTrue(listener.substringAfter("onDisplayRemoved(").substringBefore("override fun").contains("anchorDisarmCheck("))
        assertTrue("a state change, once settled", screen.contains("private val displaySettle: Runnable = Runnable { anchorDisarmCheck(\"a display changed\"); update() }"))
        assertTrue("the only other writes: the attach, a top loss with the screen on, a settled start",
            Regex("""(?<!var )anchorArmed = (true|false)""").findAll(screen).count() == 4)
        assertTrue(screen.contains("if (awakeNow()) anchorArmed = true"))
        assertTrue(screen.contains("BottomAnchor.Step.START -> { anchorArmed = true;"))
    }

    /** the lid's reopen (DuoLidLifecycleTest: nothing started through the close and the reopen): back by itself after the settle */
    @Test fun afterTheLidItSettlesThenComesBack() {
        val lid = play.copy(armed = false)
        val t0 = 100_000L
        val first = BottomAnchor.decide(lid, emptyList(), 0, t0, BottomAnchor.wantedSince(0L, true, t0))
        assertEquals(Step.NONE, first.step); assertTrue(first.refusal)
        assertEquals("looks again for the whole settle", BottomAnchor.RETURN_SETTLE_MS, first.lookAgainMs)
        val mid = t0 + 2_000L
        assertEquals(BottomAnchor.RETURN_SETTLE_MS - 2_000L, BottomAnchor.decide(lid, emptyList(), 0, mid, BottomAnchor.wantedSince(t0, true, mid)).lookAgainMs)
        val done = t0 + BottomAnchor.RETURN_SETTLE_MS
        assertEquals(Step.START, BottomAnchor.decide(lid, emptyList(), 0, done, BottomAnchor.wantedSince(t0, true, done)).step)
        // a break in the hard conditions starts the settle over
        assertEquals(0L, BottomAnchor.wantedSince(t0, false, mid))
        assertEquals(mid, BottomAnchor.wantedSince(0L, true, mid))
        assertEquals("never with nothing wanted yet", BottomAnchor.RETURN_SETTLE_MS, BottomAnchor.settleLeft(0L, done))
        // the hard conditions still come first while disarmed
        for (s in listOf(lid.copy(awake = false), lid.copy(bottomOn = false), lid.copy(bottomShown = false), lid.copy(single = true), lid.copy(thor = true)))
            assertEquals(Step.NONE, BottomAnchor.decide(s, emptyList(), 0, done + 60_000L, t0).step)
        assertEquals("an anchor up while disarmed is kept", Step.NONE, d(lid.copy(anchorDisplay = 2)).step)
        assertEquals("armed: at once", Step.START, d(play).step)
        // the settle is longer than the lid test's whole reopen (its asserts come within ~1.5 s of the launcher's resume)
        assertTrue(BottomAnchor.RETURN_SETTLE_MS >= 3 * BottomAnchor.LOOK_MS)
    }

    /** finding 4: no start flag that a later look could inherit (the look has none) */
    @Test fun noStaleStartFlag() {
        val fin = screen.substringAfter("private fun anchorFinish(why: String) {").substringBefore("internal fun anchorAdopt(")
        assertTrue(fin.contains("main.removeCallbacks(anchorLookRun)"))
        assertFalse(screen.contains("anchorLookStart"))
        assertFalse("the pure look has no start flag either", BottomAnchor::class.java.methods.any { m -> m.name == "decide" && m.parameterTypes.any { it == java.lang.Boolean.TYPE } })
    }

    /** finding 5: the give-back respects the screen and the bottom display, and a hide cancels a delayed one */
    @Test fun theGiveBackNeverInTheLidAndAHideCancelsIt() {
        assertFalse("the screen off", BottomAnchor.giveBack(up.copy(awake = false), true))
        assertFalse("the bottom display off / gone", BottomAnchor.giveBack(up.copy(bottomOn = false), true))
        assertTrue(BottomAnchor.giveBack(up, true))
        val hide = screen.substringAfter("fun hide(park: Boolean = true) {").substringBefore("val w = shown ?: return")
        assertTrue(hide.contains("main.removeCallbacks(anchorBackRun); main.removeCallbacks(anchorHeldBackRun); anchorBackLater = false"))
        assertTrue("a hide drops a pending look", hide.contains("main.removeCallbacks(anchorLookRun)"))
        val gb = screen.substringAfter("private fun anchorGiveBack(").substringBefore("// ---- TWO SCREENS")
        assertTrue(gb.contains("main.postDelayed(anchorBackRun, PadFocus.MOVE_GAP_MS)"))
        assertTrue(screen.substringAfter("internal fun anchorHeld(").substringBefore("private fun anchorGiveBack(").contains("main.postDelayed(anchorHeldBackRun, PadFocus.MOVE_GAP_MS)"))
    }

    @Test fun theScreenWiresTheLidRules() {
        assertTrue("armed at the game screen's attach", screen.contains("anchorArmed = true; anchorWantedSince = 0L; anchorSoon(\"the game screen up\")"))
        assertTrue("the state reads the screen and the bottom display", screen.contains("awake = awakeNow(), bottomOn = bottomOnNow(w?.displayId), armed = anchorArmed"))
        assertTrue("ON only", screen.contains("d.isValid && d.state == Display.STATE_ON"))
        assertTrue("the settle counts looks in a row", screen.contains("anchorWantedSince = BottomAnchor.wantedSince(anchorWantedSince, BottomAnchor.notWanted(st) == null, now)"))
        assertTrue("a hide starts the settle over", screen.substringAfter("fun hide(park: Boolean = true) {").substringBefore("val w = shown ?: return").contains("anchorWantedSince = 0L"))
    }
}

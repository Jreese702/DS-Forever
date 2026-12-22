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
        typing = false, ownActivityThere = false, keysPaused = false, anchorDisplay = null)
    private val up = play.copy(anchorDisplay = 2)

    private fun d(s: BottomAnchor.State, starts: List<Long> = emptyList(), closes: List<Long> = emptyList(), now: Long = 100_000L) =
        BottomAnchor.decide(s, starts, closes, now)

    @Test fun theGameOnTwoScreensStartsIt() {
        assertNull(BottomAnchor.notWanted(play))
        assertEquals(Step.START, d(play).step)
        assertEquals("display 2", d(play).why)
        assertEquals("one up on the bottom window's display stays", Step.NONE, d(up).step)
        assertFalse(d(up).refusal)
    }

    /** issue 697: an AYANEO Pocket DS got "no focused window" ANRs every few seconds from the anchor - it is the Duo's fix only */
    @Test fun onlyOnTheDuo() {
        val other = play.copy(duo = false)
        assertEquals("not the Retroid Pocket Duo", BottomAnchor.notWanted(other))
        assertEquals(Step.NONE, d(other).step)
        assertEquals("one already up elsewhere is finished", Step.FINISH, d(up.copy(duo = false)).step)
        assertTrue(com.jrees.wowcompanion.GameVideoMemory.isDuo("Retroid Retroid Pocket Duo"))
        assertFalse(com.jrees.wowcompanion.GameVideoMemory.isDuo("AYANEO Pocket DS"))
        assertFalse(com.jrees.wowcompanion.GameVideoMemory.isDuo("AYN AYN Thor"))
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
        val loop = List(BottomAnchor.LOOP_N) { now - 1_000L * (it + 1) }
        assertEquals("Android's quick closes: the loop guard", Step.NONE, d(play, closes = loop, now = now).step)
        assertEquals(Step.START, d(play, closes = loop.drop(1), now = now).step)
        assertEquals("off for a while", Step.NONE, d(play.copy(offUntil = 200_000L)).step)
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

    @Test fun aPauseAtTheStartIsASample() {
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
        // issue 56 (2026-12-21): the Thor's switch split by purpose - the anchor's own stays off there
        assertTrue(t.contains("private val anchorOff: Boolean = thorDevice") && t.contains("BottomAnchor.State(thor = anchorOff,"))
        for ((f, first) in listOf("private fun anchorSoon(why: String, ms: Long = BottomAnchor.LOOK_MS) {" to "if (anchorOff || !gameOn || hidden) return",
                "private fun anchorLook(why: String) {" to "if (anchorOff) return", "private fun anchorDisarmCheck(why: String) {" to "if (anchorOff || !gameOn) return",
                "private fun anchorSettleBreak() {" to "if (anchorOff || !gameOn) return", "internal fun anchorHeld(on: Boolean, cls: String?) {" to "if (anchorOff || !gameOn) return",
                "private fun anchorTopLossArm(now: Long) {" to "if (anchorOff || anchorArmed) return"))
            assertTrue("the Thor: $f", t.substringAfter(f).trimStart().startsWith(first))
        assertTrue("the decision is the pure one", t.contains("BottomAnchor.decide(st, anchorStarts, anchorAndroidCloses, now, anchorWantedSince)"))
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
                "bottom anchor: one nobody asked for closes", "bottom anchor: closed by Android on display", "bottom anchor: off for ",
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
        assertTrue(screen.contains("if (BottomAnchor.topLossArms(awakeNow(), anchorWantedSince, now)) { anchorArmed = true; return }"))
        assertTrue(screen.contains("BottomAnchor.Step.START -> { anchorArmed = true;"))
    }

    /** the lid's reopen (DuoLidLifecycleTest: nothing started through the close and the reopen): back by itself after the settle */
    @Test fun afterTheLidItSettlesThenComesBack() {
        val lid = play.copy(armed = false)
        val t0 = 100_000L
        val first = BottomAnchor.decide(lid, emptyList(), emptyList(), t0, BottomAnchor.wantedSince(0L, true, t0))
        assertEquals(Step.NONE, first.step); assertTrue(first.refusal)
        assertEquals("looks again for the whole settle", BottomAnchor.RETURN_SETTLE_MS, first.lookAgainMs)
        val mid = t0 + 2_000L
        assertEquals(BottomAnchor.RETURN_SETTLE_MS - 2_000L, BottomAnchor.decide(lid, emptyList(), emptyList(), mid, BottomAnchor.wantedSince(t0, true, mid)).lookAgainMs)
        val done = t0 + BottomAnchor.RETURN_SETTLE_MS
        assertEquals(Step.START, BottomAnchor.decide(lid, emptyList(), emptyList(), done, BottomAnchor.wantedSince(t0, true, done)).step)
        // a break in the hard conditions starts the settle over
        assertEquals(0L, BottomAnchor.wantedSince(t0, false, mid))
        assertEquals(mid, BottomAnchor.wantedSince(0L, true, mid))
        assertEquals("never with nothing wanted yet", BottomAnchor.RETURN_SETTLE_MS, BottomAnchor.settleLeft(0L, done))
        // the hard conditions still come first while disarmed
        for (s in listOf(lid.copy(awake = false), lid.copy(bottomOn = false), lid.copy(bottomShown = false), lid.copy(single = true), lid.copy(thor = true)))
            assertEquals(Step.NONE, BottomAnchor.decide(s, emptyList(), emptyList(), done + 60_000L, t0).step)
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
        assertTrue("the settle counts looks in a row", screen.contains("val no = BottomAnchor.notWanted(st)") &&
            screen.contains("anchorWantedSince = BottomAnchor.wantedSince(anchorWantedSince, no == null, now)"))
        assertTrue("a hide starts the settle over", screen.substringAfter("fun hide(park: Boolean = true) {").substringBefore("val w = shown ?: return").contains("anchorWantedSince = 0L"))
    }

    // ---- ROUND 3 (the review of 72f31f0d5)

    private fun body(from: String, to: String) = screen.substringAfter(from).substringBefore(to)

    /** A: no lifetime budget - our own finishes (one screen on / off, a lost Presentation, the display OFF / ON, a wrong display) never
     *  stop it for the game; only Android's own quick closes count toward the loop guard, and that guard is a window, not the game */
    @Test fun ourOwnFinishesNeverSpendALoopBudget() {
        assertFalse("no game budget left", screen.contains("anchorGameStarts"))
        assertFalse(BottomAnchor::class.java.declaredFields.any { it.name == "GAME_MAX" })
        // a whole evening of our own finishes: one start a minute and a bit for 5 hours, nothing closed by Android - every look starts it
        var now = 100_000L
        val starts = ArrayList<Long>()
        repeat(300) {
            starts.removeAll { now - it >= BottomAnchor.START_GUARD_MS }
            assertEquals("start ${it + 1}", Step.START, d(play, starts, emptyList(), now).step)
            starts.add(now)
            now += 61_000L
        }
        // what counts: Android's close (or a start that never came) - never a finish of ours (round 4: however late)
        assertTrue(BottomAnchor.androidClose(byAndroid = true, startAt = 10_000L))
        assertFalse("ours never", BottomAnchor.androidClose(byAndroid = false, startAt = 10_000L))
        assertFalse("no start", BottomAnchor.androidClose(true, 0L))
        // the loop guard pauses, then frees itself (a window, not the rest of the game)
        val t = 1_000_000L
        val closes = List(BottomAnchor.LOOP_N) { t - 10_000L * (it + 1) }
        val held = d(play, emptyList(), closes, t)
        assertEquals(Step.NONE, held.step); assertTrue(held.refusal)
        assertEquals("looks again when the oldest falls out", BottomAnchor.LOOP_MS - 30_000L, held.lookAgainMs)
        assertEquals(Step.START, d(play, emptyList(), closes, t + held.lookAgainMs).step)
        // the wiring: the quick closes are the only thing added to the guard - at Android's close and at a start that never came
        val released = body("internal fun anchorReleased(", "internal fun anchorHeld(")
        assertTrue(released.contains("if (BottomAnchor.androidClose(byAndroid = true, startAt = ask.at)) anchorAndroidCloses.add(now)"))
        assertEquals("added only there, at the never-came, at a wrong display (round 4) and at a cover in play (the round-4 review)", 4, Regex("""anchorAndroidCloses\.add\(""").findAll(screen).count())
        assertTrue(body("private fun anchorStart(", "private fun anchorFinish(").contains("anchorAndroidCloses.add(android.os.SystemClock.elapsedRealtime())"))
        assertFalse("our finish never counts", body("private fun anchorFinish(", "internal fun anchorAdopt(").contains("anchorAndroidCloses"))
        assertTrue("cleared at the next game", screen.contains("anchorStartCount = 0; anchorAndroidCloses.clear()"))
        // the per-minute cap still holds a flapping display: never more than START_GUARD_N starts a minute
        val flap = listOf(t - 1_000L, t - 2_000L, t - 3_000L)
        assertEquals(Step.NONE, d(play, flap, emptyList(), t).step)
    }

    /** B: a cap refusal looks again by itself the moment its window frees a start */
    @Test fun aCapRefusalLooksAgainWhenTheWindowClears() {
        val now = 100_000L
        val v = d(play, listOf(now - 1_000L, now - 20_000L, now - 50_000L), now = now)
        assertEquals(Step.NONE, v.step); assertTrue(v.refusal)
        assertEquals("the oldest leaves the window in 10 s", 10_000L, v.lookAgainMs)
        assertEquals(Step.START, d(play, listOf(now - 1_000L, now - 20_000L, now - 50_000L), now = now + v.lookAgainMs).step)
        assertEquals(0L, BottomAnchor.windowWaitMs(listOf(now - 1_000L), now, 3, 60_000L))
        assertEquals("four in: two must leave", 20_000L, BottomAnchor.windowWaitMs(listOf(now - 1_000L, now - 20_000L, now - 40_000L, now - 50_000L), now, 3, 60_000L))
        assertEquals("never 0 while full (1 ms at least)", 1L, BottomAnchor.windowWaitMs(listOf(now - 59_999L, now, now), now, 3, 60_000L))
        assertEquals(BottomAnchor.windowWaitMs(emptyList(), now, 3, 60_000L) == 0L, BottomAnchor.startAllowed(emptyList(), now))
        // the look posts the verdict's look-again for a refusal too
        assertTrue(body("private fun anchorLook(why: String) {", "private fun anchorStart(").contains("if (v.lookAgainMs > 0L) anchorSoon(why, v.lookAgainMs)"))
    }

    /** C: the typing's end and Android's close of the anchor look again */
    @Test fun theTypingsEndAndAndroidsCloseLookAgain() {
        assertEquals(Step.NONE, d(play.copy(typing = true)).step)
        assertEquals("typing done: the look starts it", Step.START, d(play).step)
        assertTrue(screen.contains("{ on -> if (!on) DsForeverScreen.current?.let { it.padFocusSoon(\"typing done\"); it.anchorTypingDone() } }"))
        assertTrue(screen.contains("internal fun anchorTypingDone() = anchorSoon(\"typing done\")"))
        assertTrue(body("internal fun anchorReleased(", "internal fun anchorHeld(").contains("anchorSoon(\"the anchor closed by Android\")"))
        assertTrue("a wrong-display close looks again", body("internal fun anchorAdopt(", "internal fun anchorTop(").contains("anchorSoon(\"the anchor came on another display\")"))
    }

    /** D: display 2 removed with the screen on and the anchor moved onto the game's display above the game - the controller back */
    @Test fun theGiveBackRescuesAnAnchorMovedOntoTheGamesDisplay() {
        val moved = up.copy(bottomOn = false, bottomDisplay = null, bottomShown = false, anchorDisplay = 0)
        assertTrue(BottomAnchor.giveBack(moved, resumed = true))
        assertFalse("still never with the screen off", BottomAnchor.giveBack(moved.copy(awake = false), true))
        assertFalse("still on display 2 with display 2 off: never (the lid)", BottomAnchor.giveBack(up.copy(bottomOn = false), true))
        assertEquals("and the next look finishes it", Step.FINISH, d(moved).step)
        assertTrue("the state reads where it really sits", screen.contains("ask.activity?.let { anchorWhere(it) } ?: ask.displayId"))
    }

    /** E: a later event can bring a pending look forward; the settle starts over at a display event when the bottom display is not ON */
    @Test fun theSettleIsReadAtEveryEvent() {
        val soon = body("private fun anchorSoon(why: String, ms: Long = BottomAnchor.LOOK_MS) {", "internal fun anchorTypingDone(")
        assertTrue("only a look due later is replaced", soon.contains("if (main.hasCallbacks(anchorLookRun) && anchorLookDue <= due) return"))
        assertTrue(soon.contains("main.postAtTime(anchorLookRun, due)"))
        assertFalse("no more swallowing", soon.contains("if (!main.hasCallbacks(anchorLookRun)) main.postDelayed"))
        val brk = body("private fun anchorSettleBreak() {", "private fun anchorDisarmCheck(")
        assertTrue(brk.contains("if (!awakeNow() || !bottomOnNow(id)) anchorWantedSince = 0L"))
        assertTrue("checked before the armed early return", body("private fun anchorDisarmCheck(why: String) {", "private fun anchorState(")
            .let { it.indexOf("anchorSettleBreak()") in 0 until it.indexOf("if (!anchorArmed) return") })
        val listener = body("private val listener = object : DisplayManager.DisplayListener {", "private val displaySettle")
        assertTrue("at the change itself, not only once settled", listener.substringAfter("onDisplayChanged(").contains("anchorSettleBreak()"))
        assertTrue("removed: through anchorDisarmCheck", listener.substringAfter("onDisplayRemoved(").substringBefore("override fun").contains("anchorDisarmCheck("))
        // pure: a break anywhere in the settle starts it over
        val t0 = 100_000L
        val lid = play.copy(armed = false)
        val since = BottomAnchor.wantedSince(BottomAnchor.wantedSince(t0, false, t0 + 2_000L), true, t0 + 3_000L)
        assertEquals(t0 + 3_000L, since)
        assertEquals(Step.NONE, BottomAnchor.decide(lid, emptyList(), emptyList(), t0 + BottomAnchor.RETURN_SETTLE_MS, since).step)
    }

    /** F: the not-wanted reason is in mem.txt once a game per reason, with the display's state; the screen check fails open */
    @Test fun theNotWantedReasonIsInMemTxt() {
        val look = body("private fun anchorLook(why: String) {", "private fun anchorStart(")
        assertTrue(look.contains("if (no != null && anchorNotWantedLogged.add(no))"))
        assertTrue(look.contains("MemWatch.note(\"bottom anchor: not wanted (\$no; \$why; \${anchorDisplayWords(st.bottomDisplay)}"))
        assertTrue("once a game", screen.contains("anchorNotWantedLogged.clear()"))
        assertTrue(screen.contains("return \"display \$id state \${d.state}"))
        assertTrue("awakeNow fails open", screen.contains(".isInteractive }.getOrDefault(true)"))
        assertEquals("the reason a Duo panel not exactly ON would give", "the bottom display is off or gone", BottomAnchor.notWanted(play.copy(bottomOn = false)))
    }

    /** G: a look asked while away never fires early after the return: show() drops it, and nothing is asked while hidden */
    @Test fun theReturnsLookIsAFullLookLater() {
        val show = body("    fun show() {", "    fun hide(park: Boolean = true) {")
        assertTrue(show.indexOf("main.removeCallbacks(anchorLookRun)") in 0 until show.indexOf("anchorSoon(\"the launcher came back\")"))
        assertTrue(screen.contains("if (anchorOff || !gameOn || hidden) return          // away: nothing can start; show() looks"))
    }

    // ---- ROUND 4 (the review of 5a2c0c1e5)

    /** 1: a pause in the start's window is a SAMPLE - off only on proof (the anchor on the game's display, or it took the top with the
     *  launcher paused), and then for a while, never the whole game */
    @Test fun aStartPauseTurnsItOffOnlyOnProofAndOnlyForAWhile() {
        // a call / an alarm / a notification in the window: no proof - never off
        assertFalse(BottomAnchor.startPaused(sample = true, landedOnGame = false, anchorTookTop = false))
        assertTrue(BottomAnchor.startPaused(sample = true, landedOnGame = true, anchorTookTop = false))
        assertTrue(BottomAnchor.startPaused(sample = true, landedOnGame = false, anchorTookTop = true))
        assertFalse("never without the sample", BottomAnchor.startPaused(sample = false, landedOnGame = true, anchorTookTop = true))
        // off expires: a while, doubled for proofs in a row, capped; a clean start resets the row
        assertEquals(0L, BottomAnchor.offFor(0))
        assertEquals(BottomAnchor.PAUSE_OFF_MS, BottomAnchor.offFor(1))
        assertEquals(2 * BottomAnchor.PAUSE_OFF_MS, BottomAnchor.offFor(2))
        assertEquals(BottomAnchor.PAUSE_OFF_MAX_MS, BottomAnchor.offFor(50))
        assertTrue("never a whole evening", BottomAnchor.PAUSE_OFF_MAX_MS <= 60 * 60_000L)
        val now = 1_000_000L
        val off = d(play.copy(offUntil = now + 30_000L), now = now)
        assertEquals(Step.NONE, off.step); assertTrue(off.refusal)
        assertEquals("looks again when it expires", 30_000L, off.lookAgainMs)
        assertEquals("expired: started again", Step.START, d(play.copy(offUntil = now), now = now).step)
        // the wiring: the hide takes a sample, the proof is read where it lands / when it takes the top; the probe is bounded
        val hide = body("fun hide(park: Boolean = true) {", "val w = shown ?: return")
        assertTrue(hide.contains("val probe = anchorPauseSample(interactive)"))
        assertFalse("no off for good at the hide", hide.contains("anchorOff = true"))
        assertFalse(screen.contains("var anchorOff = false"))
        assertTrue(hide.contains("main.postDelayed(anchorProbeRun, BottomAnchor.PROBE_MS)"))
        val sample = body("private fun anchorPauseSample(", "private fun anchorPauseProof(")
        assertTrue(sample.contains("interactive && !leaveHint && !ask.closed && BottomAnchor.pausedByStart(anchorStartAt, now)"))
        assertTrue(sample.contains("BottomAnchor.startPaused(sample, landedOnGame = onGame, anchorTookTop = anchorTopAt >= ask.at)"))
        val adopt = body("internal fun anchorAdopt(", "internal fun anchorTop(")
        assertTrue("landed on the game's display = proof", adopt.contains("if (display == gameDisplay()) { anchorOnGameAt = android.os.SystemClock.elapsedRealtime(); anchorPauseProof("))
        val top = body("internal fun anchorTop(", "private fun anchorPauseSample(")
        assertTrue("took the top with the launcher paused = proof", top.contains("if (hidden) anchorPauseProof(\"the game lost its top to the anchor\")"))
        assertTrue("a multi-resume start's top is no proof", top.contains("if ((context as? Activity)?.let { resumedNow(it) } == false) anchorTopAt ="))
        assertTrue("off expires", body("private fun anchorPauseProof(", "private fun anchorProbeEnd(")
            .contains("anchorOffUntil = android.os.SystemClock.elapsedRealtime() + off"))
        assertTrue("the state reads the expiry", screen.contains("offUntil = anchorOffUntil"))
        assertTrue("a clean start resets the row", adopt.contains("anchorPauseProofs = 0"))
        assertTrue("the return ends a probe", body("    fun show() {", "    fun hide(park: Boolean = true) {").contains("anchorProbeEnd(\"the launcher came back\")"))
        assertTrue("every finish ends a probe", body("private fun anchorFinish(why: String) {", "internal fun anchorAdopt(").trimStart().startsWith("anchorProbeEnd(why)"))
        assertTrue(BottomAnchor.PROBE_MS in 1_000L..5_000L)
    }

    /** 2: EVERY Android close counts (no 30 s bound: a slow loop is a loop) - a close each 31 s fills the guard */
    @Test fun aSlowLoopIsStillALoop() {
        assertFalse(BottomAnchor::class.java.declaredFields.any { it.name == "QUICK_CLOSE_MS" })
        assertEquals(3, BottomAnchor.LOOP_N); assertEquals(10 * 60_000L, BottomAnchor.LOOP_MS)
        // a start, Android's close 31 s later, the next start: the third such close stops it for the window
        var now = 100_000L
        val closes = ArrayList<Long>()
        var starts = 0
        repeat(20) {
            if (d(play, emptyList(), closes.filter { now - it < BottomAnchor.LOOP_MS }, now).step == Step.START) {
                starts++
                now += 31_000L
                if (BottomAnchor.androidClose(true, now - 31_000L)) closes.add(now)
            } else now += 1_000L
        }
        assertEquals("bounded by the loop guard", BottomAnchor.LOOP_N, starts)
        val released = body("internal fun anchorReleased(", "internal fun anchorHeld(")
        assertFalse("no time bound", released.contains("QUICK_CLOSE_MS") || released.contains("endAt"))
        assertTrue("the never-came counts", body("private fun anchorStart(", "private fun anchorFinish(").contains("anchorAndroidCloses.add("))
    }

    /** 2: a configuration change never recreates the anchor (a recreate is a destroy: one of Android's closes) */
    @Test fun everyConfigurationChangeIsKept() {
        val m = src("src/main/AndroidManifest.xml", "dsforever/src/main/AndroidManifest.xml")
        val entry = m.substringAfter("android:name=\"com.jrees.wowcompanion.fork.BottomAnchorActivity\"").substringBefore("/>")
        val kept = entry.substringAfter("android:configChanges=\"").substringBefore("\"").split('|').toSet()
        for (c in listOf("colorMode", "touchscreen", "mcc", "mnc", "fontWeightAdjustment", "density", "uiMode", "keyboard", "keyboardHidden",
                "navigation", "screenLayout", "smallestScreenSize", "orientation", "screenSize", "layoutDirection", "locale", "fontScale"))
            assertTrue("configChanges keeps $c", c in kept)
    }

    /** 3: a close on the wrong display (Android chose it) counts toward the loop guard */
    @Test fun aWrongDisplayCloseCounts() {
        val adopt = body("internal fun anchorAdopt(", "internal fun anchorTop(")
        val wrong = adopt.substringAfter("if (display != ask.displayId) {").substringBefore("return false")
        assertTrue(wrong.contains("anchorAndroidCloses.add(now)"))
        assertTrue(wrong.contains("anchorSoon(\"the anchor came on another display\")"))
        // three wrong displays in the window: no fourth start
        val t = 1_000_000L
        assertEquals(Step.NONE, d(play, emptyList(), listOf(t - 1_000L, t - 2_000L, t - 3_000L), t).step)
    }

    /** 4: a top loss inside the settle after the lid never re-arms (the settle finishes, then its own look starts it) */
    @Test fun aTopLossNeverSkipsTheSettle() {
        val t0 = 100_000L
        assertFalse("not wanted yet (the reopen's first look not come)", BottomAnchor.topLossArms(true, 0L, t0))
        assertFalse("inside the settle", BottomAnchor.topLossArms(true, t0, t0 + BottomAnchor.RETURN_SETTLE_MS - 1))
        assertTrue("settled", BottomAnchor.topLossArms(true, t0, t0 + BottomAnchor.RETURN_SETTLE_MS))
        assertFalse("the screen off", BottomAnchor.topLossArms(false, t0, t0 + 60_000L))
        val pad = body("private fun padNote(top: Boolean) {", "private fun anchorTopLossArm(")
        assertTrue(pad.contains("anchorTopLossArm(android.os.SystemClock.elapsedRealtime())"))
        assertFalse("no unconditional arm", pad.contains("anchorArmed = true"))
        val arm = body("private fun anchorTopLossArm(now: Long) {", "private fun keepTopState(")
        assertTrue(arm.contains("MemWatch.note(\"bottom anchor: armed by a top loss - after the settle ("))
        assertTrue("once per settle", arm.contains("anchorTopArmNoted = true") && screen.contains("anchorArmed = false; anchorTopArmNoted = false"))
        // and the settle's own look still starts it disarmed
        assertEquals(Step.START, BottomAnchor.decide(play.copy(armed = false), emptyList(), emptyList(), t0 + BottomAnchor.RETURN_SETTLE_MS, t0).step)
    }

    /** 6: covered in play with the screen on - finished and looked at again (the per-minute cap bounds it); never in the lid / over ours */
    @Test fun aCoverInPlayLooksAgain() {
        assertTrue(BottomAnchor.coverRestarts(up))
        for (s in listOf(up.copy(awake = false), up.copy(bottomOn = false), up.copy(hidden = true), up.copy(gameOn = false),
                up.copy(ownActivityThere = true), up.copy(keysPaused = true), up.copy(typing = true), up.copy(thor = true), up.copy(running = false)))
            assertFalse("$s", BottomAnchor.coverRestarts(s))
        // finished, the next look starts it - three a minute at most
        assertEquals(Step.START, d(play).step)
        val now = 100_000L
        assertEquals(Step.NONE, d(play, listOf(now - 1_000L, now - 21_000L, now - 41_000L), now = now).step)
        val cov = body("internal fun anchorCovered(", "internal fun anchorReleased(")
        assertTrue(cov.contains("BottomAnchor.coverRestarts(anchorState(a))"))
        assertTrue(cov.indexOf("anchorFinish(\"covered in play\")") in 0 until cov.indexOf("anchorSoon(\"the anchor was covered\")"))
        // the round-4 review: a cover restart counts in the loop guard (no 3-a-minute fight for a whole session)
        assertTrue(cov.indexOf("anchorAndroidCloses.add(") in 0 until cov.indexOf("anchorFinish(\"covered in play\")"))
    }
}

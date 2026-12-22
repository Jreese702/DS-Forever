package com.jrees.wowcompanion.fork

import com.jrees.wowcompanion.fork.PadFocus.Step
import com.jrees.wowcompanion.fork.PadFocus.Turn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * KEEP THE GAME IN FRONT DURING PLAY (fix/duo-keep-top, 2026-12-03): the Duo's low-memory kills took DS Forever at oom adj 50 right
 * after Android started the bottom screen's launcher again and made it the top resumed activity. In the game, that loss (the launcher's
 * activity still resumed) brings the game's task back in front; never before the game (PadFocus.decide's job), never after a Home press,
 * never in single screen mode or Swap screens, never more than GAME_MAX_PER_MIN a minute. Since issue 56 (2026-12-21) on the Thor too:
 * 8 of 32 closes there came at the same rank 50 with the game's window still focused. The Thor's own limits: [theThorNeverFightsThePlayer],
 * [theThorsFirstMoveWaitsForTheMainThread], [withTheGameInFrontAnOpenGuardMovesNothingOnTheThor],
 * [aLossThatMovesDontEndIsAskedAboutNowAndThenOnTheThor]; on the real screen: KeepTopThorLifecycleTest.
 */
class KeepTopTest {
    private val play = PadFocus.State(thor = false, single = false, swap = false, gameDisplay = 0, bottomDisplay = 2, presentation = true,
        bottomShown = true, gameOn = true, running = true, hidden = false, finishing = false, topResumed = false, typing = false,
        ownActivityThere = false, keysPaused = false, tries = 0)

    @Test fun theLauncherRestartDuringPlayBringsTheGameBack() {
        assertEquals(Step.BRING_FRONT, PadFocus.decideInGame(play, resumed = true, movesLastMinute = 0))
        assertEquals(Step.BRING_FRONT, PadFocus.decideInGame(play, true, PadFocus.GAME_MAX_PER_MIN - 1))
    }

    @Test fun nothingWhenThePlayerLeftOrItIsNotOurs() {
        assertEquals("a Home press / the screen off: paused", Step.NONE, PadFocus.decideInGame(play, resumed = false, movesLastMinute = 0))
        assertEquals(Step.NONE, PadFocus.decideInGame(play.copy(hidden = true), true, 0))
        assertEquals(Step.NONE, PadFocus.decideInGame(play.copy(running = false), true, 0))
        assertEquals(Step.NONE, PadFocus.decideInGame(play.copy(finishing = true), true, 0))
        assertEquals("the game is the top one", Step.NONE, PadFocus.decideInGame(play.copy(topResumed = true), true, 0))
        assertEquals("no answer yet", Step.NONE, PadFocus.decideInGame(play.copy(topResumed = null), true, 0))
        assertEquals("before the game: decide()", Step.NONE, PadFocus.decideInGame(play.copy(gameOn = false), true, 0))
        assertEquals(Step.NONE, PadFocus.decideInGame(play.copy(typing = true), true, 0))
        assertEquals(Step.NONE, PadFocus.decideInGame(play.copy(ownActivityThere = true), true, 0))
        assertEquals(Step.NONE, PadFocus.decideInGame(play.copy(keysPaused = true), true, 0))
        assertEquals("never a fight", Step.NONE, PadFocus.decideInGame(play, true, PadFocus.GAME_MAX_PER_MIN))
    }

    @Test fun layoutsLeftAsTheyWere() {
        // issue 56 (2026-12-21): the Thor is no such layout any more - the guard runs there
        assertEquals(Step.BRING_FRONT, PadFocus.decideInGame(play.copy(thor = true, bottomDisplay = 4), true, 0))
        assertEquals(Step.NONE, PadFocus.decideInGame(play.copy(single = true), true, 0))
        assertEquals(Step.NONE, PadFocus.decideInGame(play.copy(swap = true), true, 0))
        assertEquals(Step.NONE, PadFocus.decideInGame(play.copy(gameDisplay = 2), true, 0))
        assertEquals(Step.NONE, PadFocus.decideInGame(play.copy(bottomDisplay = null), true, 0))
        assertEquals(Step.NONE, PadFocus.decideInGame(play.copy(presentation = false), true, 0))
        assertEquals(Step.NONE, PadFocus.decideInGame(play.copy(bottomShown = false), true, 0))
    }

    @Test fun beforeTheGameTheOldRuleIsUnchanged() {
        val start = play.copy(gameOn = false, topResumed = null)
        assertEquals(Step.BRING_FRONT, PadFocus.decide(start))
        assertEquals("in the game decide() still does nothing", Step.NONE, PadFocus.decide(play))
    }

    @Test fun theRankWatch() {
        val watch = play.copy(topResumed = true)       // the callback's answer does not matter: the rank is the outcome itself
        assertEquals(Step.BRING_FRONT, PadFocus.decideRank(watch, adj = 50, resumed = true, movesLastMinute = 0))
        assertEquals(Step.BRING_FRONT, PadFocus.decideRank(watch, 100, true, 0))
        assertEquals("in front", Step.NONE, PadFocus.decideRank(watch, 0, true, 0))
        assertEquals("unread", Step.NONE, PadFocus.decideRank(watch, null, true, 0))
        assertEquals("Home / screen off", Step.NONE, PadFocus.decideRank(watch, 50, false, 0))
        assertEquals("the Thor too (issue 56)", Step.BRING_FRONT, PadFocus.decideRank(watch.copy(thor = true), 50, true, 0))
        assertEquals(Step.NONE, PadFocus.decideRank(watch.copy(gameOn = false), 50, true, 0))
        assertEquals(Step.NONE, PadFocus.decideRank(watch, 50, true, PadFocus.GAME_MAX_PER_MIN))
        assertEquals(Step.NONE, PadFocus.decideRank(watch.copy(ownActivityThere = true), 50, true, 0))
    }

    @Test fun theGuard() {
        val until = 10_000L
        assertEquals("inside, the gap over", Step.BRING_FRONT, PadFocus.decideGuard(play.copy(topResumed = true), 7_000L, until, 6_600L, true, 0))
        assertEquals("too soon after the last move", Step.NONE, PadFocus.decideGuard(play, 7_000L, until, 6_800L, true, 0))
        assertEquals("the guard over", Step.NONE, PadFocus.decideGuard(play, 10_000L, until, 0L, true, 0))
        assertEquals("Home", Step.NONE, PadFocus.decideGuard(play, 7_000L, until, 0L, false, 0))
        assertEquals("the Thor too (issue 56)", Step.BRING_FRONT, PadFocus.decideGuard(play.copy(thor = true), 7_000L, until, 0L, true, 0))
        assertEquals(Step.NONE, PadFocus.decideGuard(play, 7_000L, until, 0L, true, PadFocus.GAME_MAX_PER_MIN))
        assertTrue(PadFocus.gapOk(1_000L, 850L)); assertEquals(false, PadFocus.gapOk(1_000L, 900L))
        assertTrue("a guard's moves fit the cap", PadFocus.GUARD_MS / PadFocus.GUARD_EVERY_MS + 1 < PadFocus.GAME_MAX_PER_MIN)
        // test 1566: twelve launcher restarts in 15 s, each opening a guard - all of them fit in a minute's cap
        assertTrue(12 * (PadFocus.GUARD_MS / PadFocus.GUARD_EVERY_MS + 1) <= PadFocus.GAME_MAX_PER_MIN)
    }

    @Test fun theWords() {
        assertEquals("gameOn 1 running 1 hidden 0 finishing 0 resumed 1 top 0 single 0 swap 0 display 0/2 presentation 1 shown 1 " +
            "typing 0 own 0 paused 0", PadFocus.words(play, true))
        assertTrue(PadFocus.words(play.copy(topResumed = null, bottomDisplay = null), false).contains("resumed 0 top ? single 0 swap 0 display 0/-"))
        assertTrue("the Thor's own two", PadFocus.words(thor.copy(gameFocus = false, thirdScreen = true), true).endsWith(" paused 0 focus 0 third 1"))
    }

    // ---------------------------------------------------------------- the Thor (issue 56, 2026-12-21)

    /** the Thor in play: display 4 = its bottom screen, the game's window focused on display 0 whatever the bottom screen does */
    private val thor = play.copy(thor = true, bottomDisplay = 4)

    /** every way the top is rightly somewhere else on a Thor: no route of the guard moves (the callback's look, the rank, the open guard) */
    private fun noMove(why: String, s: PadFocus.State, resumed: Boolean = true) {
        assertEquals("$why: the look", Step.NONE, PadFocus.decideInGame(s, resumed, 0))
        assertEquals("$why: the rank", Step.NONE, PadFocus.decideRank(s, 50, resumed, 0))
        assertEquals("$why: an open guard", Step.NONE, PadFocus.decideGuard(s, 1_000L, 5_000L, 0L, resumed, 0))
    }

    @Test fun theThorNeverFightsThePlayer() {
        // the case it is for: the bottom screen's home app came back and took the top, the game's window kept its own screen's focus
        assertEquals(Step.BRING_FRONT, PadFocus.decideInGame(thor, true, 0))
        noMove("Home, Recents, another app on the top screen, the lid, the sleep: paused", thor, resumed = false)
        noMove("... and hidden", thor.copy(hidden = true))
        noMove("the shade, quick settings, a panel, a floating or split app over the game: its window has no focus", thor.copy(gameFocus = false))
        noMove("a TV or a cast listed: an app there may be the player's", thor.copy(thirdScreen = true))
        noMove("typing on the bottom screen, the browser sign-in page there", thor.copy(typing = true))
        noMove("our file picker or the microphone question on the bottom screen", thor.copy(ownActivityThere = true))
        noMove("our activity on the other screen", thor.copy(keysPaused = true))
        noMove("single screen mode: the bottom screen is Android's", thor.copy(single = true, presentation = false))
        noMove("Swap screens", thor.copy(swap = true, gameDisplay = 4, bottomDisplay = 0, presentation = false))
        noMove("the Thor's own screen swap: the game on the other panel", thor.copy(gameDisplay = 4))
        noMove("the bottom window closed or parked", thor.copy(bottomShown = false))
        noMove("the game closed or crashed", thor.copy(gameOn = false))
        noMove("DS Forever closing", thor.copy(finishing = true))
        assertEquals("the limits stay: the most moves in a minute", Step.NONE, PadFocus.decideInGame(thor, true, PadFocus.GAME_MAX_PER_MIN))
        // elsewhere the focus and a third screen change nothing (the Duo as before)
        assertEquals(Step.BRING_FRONT, PadFocus.decideInGame(play.copy(gameFocus = false, thirdScreen = true), true, 0))
        assertEquals(Step.BRING_FRONT, PadFocus.decideRank(play.copy(gameFocus = false, thirdScreen = true), 50, true, 0))
    }

    @Test fun beforeTheGameNothingRunsOnTheThor() {
        assertEquals("the start pages' pad focus stays off", Step.NONE, PadFocus.decide(thor.copy(gameOn = false, topResumed = false)))
        assertEquals("the bottom anchor stays off", "the Thor", BottomAnchor.notWanted(BottomAnchor.State(thor = true, sdk = 33, single = false, swap = false,
            stream = false, gameDisplay = 0, bottomDisplay = 4, presentation = true, bottomShown = true, gameOn = true, running = true, hidden = false,
            finishing = false, typing = false, ownActivityThere = false, keysPaused = false, anchorDisplay = null)))
    }

    @Test fun theThorsFirstMoveWaitsForTheMainThread() {
        val lost = 10_000L
        // Android takes the top first and pauses us right behind: at the loss nobody can tell Home from the bottom screen's home app
        assertEquals("asked at the loss", Turn.WAIT, PadFocus.thorTurn(lost + 60, guard = false, lostAt = lost, askedAt = lost, saidAt = 0L))
        assertEquals("an older word is not about this loss", Turn.WAIT, PadFocus.thorTurn(lost + 60, false, lost, lost, lost - 1))
        assertEquals("still in front at the look: go", Turn.MOVE, PadFocus.thorTurn(lost + 130, false, lost, lost, lost + PadFocus.GAME_LOOK_MS))
        assertEquals("the guard is open: at once, as on the Duo", Turn.MOVE, PadFocus.thorTurn(lost + 10, true, lost, lost, 0L))
        // the rank rose with no word of a lost top: ask first
        assertEquals(Turn.ASK, PadFocus.thorTurn(lost, false, lost, askedAt = 4_000L, saidAt = 4_100L))
        // the main thread stalled (the pressure itself): Android's own word decides, late enough that a Home press has hidden the game
        assertEquals(Turn.WAIT, PadFocus.thorTurn(lost + PadFocus.SILENT_MS - 1, false, lost, lost, 0L))
        assertEquals(Turn.SILENT, PadFocus.thorTurn(lost + PadFocus.SILENT_MS, false, lost, lost, 0L))
        assertTrue("Android gives a paused app 500 ms before it goes on without it", PadFocus.SILENT_MS >= 1_000L)
        assertTrue("the first move well inside the 0.26 s the killer took on the Duo", PadFocus.GAME_LOOK_MS <= 150L)
    }

    @Test fun withTheGameInFrontAnOpenGuardMovesNothingOnTheThor() {
        val until = 5_000L
        // won back: nothing to win, and a move that met a Home press would undo it
        assertEquals(Step.NONE, PadFocus.decideGuard(thor.copy(topResumed = true), 1_000L, until, 0L, true, 0))
        assertEquals("lost again", Step.BRING_FRONT, PadFocus.decideGuard(thor, 1_000L, until, 0L, true, 0))
        assertEquals("the rank says so before Android's answer is heard", Step.BRING_FRONT, PadFocus.decideRank(thor.copy(topResumed = true), 50, true, 0))
        assertEquals("elsewhere as before", Step.BRING_FRONT, PadFocus.decideGuard(play.copy(topResumed = true), 1_000L, until, 0L, true, 0))
    }

    @Test fun aLossThatMovesDontEndIsAskedAboutNowAndThenOnTheThor() {
        assertTrue(PadFocus.goesOn(0, 0L)); assertTrue(PadFocus.goesOn(PadFocus.LASTING_MOVES - 1, 0L))
        assertFalse(PadFocus.goesOn(PadFocus.LASTING_MOVES, PadFocus.LASTING_EVERY_MS - 1))
        assertTrue("never given up for good", PadFocus.goesOn(PadFocus.LASTING_MOVES, PadFocus.LASTING_EVERY_MS))
        assertTrue("the first move after a quiet game", PadFocus.goesOn(PadFocus.LASTING_MOVES, 10_000L - Long.MIN_VALUE / 2))
        // the Duo's losses were won back within 0.6 s, or DS Forever was gone within 0.3 s: 40 moves are far past both
        assertTrue(PadFocus.LASTING_MOVES * PadFocus.MOVE_GAP_MS >= 6_000L)
    }

    @Test fun theThorsWatchRunsInTwoScreenModeOnly() {
        assertTrue(PadFocus.watches(thor = true, single = false, swap = false, hidden = false))
        assertFalse("single screen mode", PadFocus.watches(true, true, false, false))
        assertFalse("Swap screens", PadFocus.watches(true, false, true, false))
        assertFalse("the launcher away", PadFocus.watches(true, false, false, true))
        // elsewhere always, as before
        for (single in listOf(false, true)) for (swap in listOf(false, true)) for (hidden in listOf(false, true))
            assertTrue(PadFocus.watches(false, single, swap, hidden))
    }

    @Test fun theScreenWiresIt() {
        val f = listOf("src/main/java/com/jrees/wowcompanion/fork/DsForeverScreen.kt", "dsforever/src/main/java/com/jrees/wowcompanion/fork/DsForeverScreen.kt")
            .map { File(it) }.first { it.exists() }
        val t = f.readText()
        assertTrue(t.contains("main.postDelayed(gameTopLook, PadFocus.GAME_LOOK_MS)"))
        assertTrue(t.contains("PadFocus.decideInGame("))
        assertTrue(t.contains("main.removeCallbacks(padLook); main.removeCallbacks(gameTopLook)"))
        assertTrue("the watch starts with the game", t.substringAfter("fun attachGame(").substringBefore("fun attachStream(").contains("rankWatchStart()"))
        assertTrue("and stops with it", t.substringAfter("fun detachGame()").contains("rankWatchStop()"))
        assertTrue(t.contains("PadFocus.decideRank("))
        // issue 56 (2026-12-21): the Thor's one "all of PadFocus off" switch is split by purpose. The guard and the watch run there ...
        assertFalse("no switch for everything", Regex("""\bpadOff\b""").containsMatchIn(t))
        assertTrue(t.contains("PadFocus.State(thor = thorDevice, single = SingleScreen.inUse"))
        val start = t.substringAfter("private fun rankWatchStart() {").substringBefore("\n    }\n")
        assertTrue("... unless switched off by hand, the Thor only, at a game's start", start.contains("keepTopOff = thorDevice && Log.isLoggable(PadFocus.OFF_TAG, Log.DEBUG)"))
        assertTrue(start.contains("if (keepTopOff || rankWatch != null) return"))
        assertTrue("stands by outside two-screen mode", start.contains("if (!keepTopOn()) {"))
        assertTrue("its turn", start.contains("if (thorDevice) PadFocus.thorTurn(now, guard, lostAt, askedAt, saidAt) else PadFocus.Turn.MOVE"))
        assertTrue("no main thread: only while Android shows the game", start.contains("(silent && HeldTasks.taskShown(a, a.taskId) == true)"))
        assertTrue("a rank back in front ends the loss, heard or not", start.contains("if (thorDevice && adj != null && !up && (lastAdj ?: 0) > PadFocus.RANK_TOP) lostAt = 0L"))
        assertTrue("a loss moves don't end, the Thor only", start.contains("if (go && (!thorDevice || PadFocus.goesOn(made, now - keepTopLastMove()))) keepTopClaim(now) else 0"))
        assertTrue(t.substringAfter("private fun gameTopNow() {").trimStart().startsWith("if (keepTopOff) return"))
        // ... never for a stream from a PC, and a leave ends it before anything can move
        assertFalse(t.substringAfter("fun attachStream(").substringBefore("fun signInBoard(").contains("rankWatchStart("))
        assertTrue(t.substringAfter("fun hide(park: Boolean = true) {").substringBefore("\n    }\n").contains("if (thorDevice) { lostAt = 0L; guardUntil = 0L }"))
        // ... while the start pages' pad focus and the bottom anchor stay off (PadFocusTest, BottomAnchorTest pin their first lines)
        assertTrue(t.contains("private val startPadOff: Boolean = thorDevice") && t.contains("private val anchorOff: Boolean = thorDevice"))
    }
}

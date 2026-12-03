package com.jrees.wowcompanion.fork

import com.jrees.wowcompanion.fork.PadFocus.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * KEEP THE GAME IN FRONT DURING PLAY (fix/duo-keep-top, 2026-12-03): the Duo's low-memory kills took DS Forever at oom adj 50 right
 * after Android started the bottom screen's launcher again and made it the top resumed activity. In the game, that loss (the launcher's
 * activity still resumed) brings the game's task back in front; never before the game (PadFocus.decide's job), never on the Thor, never
 * after a Home press, never in single screen mode or Swap screens, never more than GAME_MAX_PER_MIN a minute.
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
        assertEquals(Step.NONE, PadFocus.decideInGame(play.copy(thor = true), true, 0))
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
        assertEquals(Step.NONE, PadFocus.decideRank(watch.copy(thor = true), 50, true, 0))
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
        assertEquals(Step.NONE, PadFocus.decideGuard(play.copy(thor = true), 7_000L, until, 0L, true, 0))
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
        assertTrue("the Thor: padOff first", t.substringAfter("private fun rankWatchStart() {").trimStart().startsWith("if (padOff || rankWatch != null) return"))
        assertTrue(t.contains("PadFocus.decideRank("))
        assertTrue("the Thor: padOff first", t.substringAfter("private fun gameTopNow() {").trimStart().startsWith("if (padOff) return"))
    }
}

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

    @Test fun theScreenWiresIt() {
        val f = listOf("src/main/java/com/jrees/wowcompanion/fork/DsForeverScreen.kt", "dsforever/src/main/java/com/jrees/wowcompanion/fork/DsForeverScreen.kt")
            .map { File(it) }.first { it.exists() }
        val t = f.readText()
        assertTrue(t.contains("main.postDelayed(gameTopLook, PadFocus.GAME_LOOK_MS)"))
        assertTrue(t.contains("PadFocus.decideInGame("))
        assertTrue(t.contains("main.removeCallbacks(padLook); main.removeCallbacks(gameTopLook)"))
        assertTrue("the Thor: padOff first", t.substringAfter("private fun gameTopNow() {").trimStart().startsWith("if (padOff) return"))
    }
}

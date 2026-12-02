package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue 650, the user's ruling 2026-12-02 ("Manual track wins"): when the PLAYER tracks or focuses a quest themselves, Polestar's focus
 * sync stops re-pushing its step (the ~2 s re-push), and stays stopped until the player picks the Polestar row again. Our own pushes
 * never count as the player's choice.
 */
class PolestarManualTrackWinsTest {
    private val none = PolestarFocusSync.Act.None
    private val settle = PolestarFocusSync.SETTLE_MS
    private val pick = PolestarFocusSync.PICK_MS
    private val retry = PolestarFocusSync.RETRY_MS

    /** the 1.0.45 behaviour this replaces: without a pause, the player's quest is pushed over ~2 s later */
    @Test fun withoutAPauseThePlayersQuestIsPushedOver() {
        val s = PolestarFocusSync()
        assertEquals(none, s.tick(true, 7, 7, 0))
        assertEquals(none, s.tick(true, 7, 1033, 10_000))
        assertEquals(PolestarFocusSync.Act.Focus(7), s.tick(true, 7, 1033, 10_000 + settle))
    }

    @Test fun thePlayersTrackInTheAppPausesTheSync() {
        val s = PolestarFocusSync()
        assertEquals(none, s.tick(true, 7, 7, 0))
        s.playerPick()                                                     // the Map room / Quests room / Home: the player's own track
        assertTrue(s.paused)
        assertEquals("the player's quest is never pushed over", none, s.tick(true, 7, 1033, 10_000))
        assertEquals(none, s.tick(true, 7, 1033, 10_000 + settle))
        assertEquals(none, s.tick(true, 7, 1033, 10_000 + retry * 3))
        assertEquals("a new Polestar step does not resume it either", none, s.tick(true, 8, 1033, 10_000 + retry * 4))
        assertEquals(none, s.tick(true, 8, 1033, 10_000 + retry * 4 + settle))
    }

    @Test fun thePlayersPickInTheGamesQuestLogPausesTheSyncOnceItStands() {
        val s = PolestarFocusSync()
        assertEquals(none, s.tick(true, 7, 7, 0))
        assertEquals(none, s.tick(true, 7, 1033, 10_000))                 // the game's focus moves to 1033 ...
        s.gameChoice(1033, 10_300)                                         // ... and the add-on says the player did it (pk)
        assertEquals("nothing pushed over a choice that may be the player's", none, s.tick(true, 7, 1033, 10_000 + settle))
        assertFalse(s.paused)
        assertEquals(none, s.tick(true, 7, 1033, 10_300 + pick))
        assertTrue("it stood: paused", s.paused)
        assertEquals(none, s.tick(true, 7, 1033, 10_300 + pick + retry))
    }

    @Test fun pickingThePolestarRowAgainResumesTheSync() {
        val s = PolestarFocusSync(paused = true)                          // (kept across an app start: Settings.polestarSyncPaused)
        assertEquals(none, s.tick(true, 7, 1033, 0))
        assertEquals(none, s.tick(true, 7, 1033, settle))
        s.picked()                                                         // A on the Polestar row
        assertFalse(s.paused)
        assertEquals(none, s.tick(true, 7, 1033, settle + 1))
        assertEquals("the step is the focus again", PolestarFocusSync.Act.Focus(7), s.tick(true, 7, 1033, settle + 1 + settle))
    }

    @Test fun theSyncsOwnPushDoesNotPauseIt() {
        val s = PolestarFocusSync()
        assertEquals(none, s.tick(true, 7, 5, 0))
        assertEquals(PolestarFocusSync.Act.Focus(7), s.tick(true, 7, 5, settle))
        s.sent(7, true, settle)
        s.gameChoice(7, settle + 300)                                      // the push landing, were it ever reported
        assertEquals(none, s.tick(true, 7, 7, settle + 400))
        assertEquals(none, s.tick(true, 7, 7, settle + 400 + pick))
        assertFalse("our own push is no choice of the player's", s.paused)
        // and the sync still works after it: a later drift is re-asserted
        assertEquals(none, s.tick(true, 7, 9, 100_000))
        assertEquals(PolestarFocusSync.Act.Focus(7), s.tick(true, 7, 9, 100_000 + settle))
    }

    @Test fun aPolestarStepThatCatchesUpOntoTheQuestIsNoChoice() {
        val s = PolestarFocusSync()
        assertEquals(none, s.tick(true, 7, 7, 0))
        // Polestar's own arrow moves to its next step's quest 8 before the app has heard of the new step
        assertEquals(none, s.tick(true, 7, 8, 10_000))
        s.gameChoice(8, 10_300)
        assertEquals("the step catches up within PICK_MS", none, s.tick(true, 8, 8, 11_000))
        assertEquals(none, s.tick(true, 8, 8, 10_300 + pick + 1))
        assertFalse(s.paused)
    }

    @Test fun aChoiceTheGameNoLongerHoldsIsDropped() {
        val s = PolestarFocusSync()
        assertEquals(none, s.tick(true, 7, 7, 0))
        s.gameChoice(1033, 1_000)
        assertEquals("the game's focus is back on the step: no choice to keep", none, s.tick(true, 7, 7, 1_500))
        assertEquals(none, s.tick(true, 7, 7, 1_000 + pick + 1))
        assertFalse(s.paused)
    }
}

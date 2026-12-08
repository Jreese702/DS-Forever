package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * fix/hold-delete-anim (the user on test 1610: "its like freezing and then just abanaoning the quest, if I accpect another quest right
 * away it plays the burning animation of the old one at the strart of that I noticed. on the deleting Items though it like charges the
 * bar and then it looks like nothing happens and then does it deleting after like a second of nothing."): [HoldEnd]'s timeline - the end
 * plays from the hold's end, waits at its end for the game, closes on its word, comes back on a refusal or no word; keyed by what is
 * deleted, never by a list's place.
 */
class HoldEndTest {
    private fun quest() = HoldEnd(QuestBurn.BURN_MS, QuestBurn.CLOSE_MS, 240L, 5_000L)
    private fun item() = HoldEnd(UiKit.ITEM_BREAK_MS, 0L, 240L, 3_000L)

    @Test fun theEndPlaysFromTheHoldsEndNotFromTheGamesWord() {
        val e = quest()
        assertTrue(e.start("12", 1_000L))
        val s0 = e.state("12", 1_000L)!!
        assertEquals(HoldEnd.Phase.PLAY, s0.phase); assertEquals(0L, s0.t)
        // the game has not answered yet: the burn runs anyway, smoothly to its end
        val mid = e.state("12", 1_000L + QuestBurn.BURN_MS / 2)!!
        assertEquals(HoldEnd.Phase.PLAY, mid.phase); assertEquals(0.5f, mid.f, 0.01f)
        // burnt away, still no word: it waits at its end (the gap kept), not frozen at a half-burnt frame
        val w = e.state("12", 1_000L + QuestBurn.BURN_MS + 300L)!!
        assertEquals(HoldEnd.Phase.WAIT, w.phase); assertEquals(1f, w.f, 0f)
        assertTrue(e.pending("12", 1_000L + QuestBurn.BURN_MS + 300L))
    }

    @Test fun aQuickWordClosesTheRowRightAfterTheBurn() {
        val e = quest()
        e.start("12", 0L)
        e.confirm("12", 200L)                                     // the round trip came back mid-burn
        assertEquals(HoldEnd.Phase.PLAY, e.state("12", 400L)!!.phase)        // the burn still plays to its end
        val c = e.state("12", QuestBurn.BURN_MS + QuestBurn.CLOSE_MS / 2)!!
        assertEquals(HoldEnd.Phase.CLOSE, c.phase); assertEquals(0.5f, c.f, 0.02f)
        assertNull("closed", e.state("12", QuestBurn.BURN_MS + QuestBurn.CLOSE_MS))
        assertTrue(e.confirmed("12"))
    }

    @Test fun aLateWordClosesTheRowWhenItComes() {
        val e = quest()
        e.start("12", 0L)
        assertEquals(HoldEnd.Phase.WAIT, e.state("12", 1_500L)!!.phase)
        e.confirm("12", 1_600L)
        assertEquals(HoldEnd.Phase.CLOSE, e.state("12", 1_600L)!!.phase)
        assertNull(e.state("12", 1_600L + QuestBurn.CLOSE_MS))
    }

    @Test fun aRefusalOrNoWordBringsTheRowBack() {
        val e = quest()
        e.start("12", 0L)
        e.refuse("12", 300L)                                      // the add-on said no mid-burn: back at once, fading in
        val b = e.state("12", 300L + 120L)!!
        assertEquals(HoldEnd.Phase.BACK, b.phase); assertEquals(0.5f, b.f, 0.01f)
        assertNull("back in its place", e.state("12", 300L + 240L))
        e.confirm("12", 400L)                                     // a word after the refusal changes nothing
        assertFalse(e.confirmed("12"))
        // no word at all: back at the timeout
        val t = quest()
        t.start("13", 0L)
        assertEquals(HoldEnd.Phase.WAIT, t.state("13", 4_999L)!!.phase)
        assertEquals(HoldEnd.Phase.BACK, t.state("13", 5_000L)!!.phase)
        assertFalse(t.pending("13", 5_000L))
        t.confirm("13", 5_100L)                                   // too late: ignored
        assertFalse(t.confirmed("13"))
        // the same quest may be tried again once it came back
        assertTrue(t.start("13", 6_000L))
        assertEquals(HoldEnd.Phase.PLAY, t.state("13", 6_000L)!!.phase)
    }

    @Test fun startingTwiceIsOneEnd() {
        val e = quest()
        assertTrue(e.start("12", 0L))                             // our tap
        assertFalse("the add-on's wait / answer for the same quest", e.start("12", 150L))
        assertEquals(0L, e.state("12", 0L)!!.t)
        assertEquals(HoldEnd.Phase.PLAY, e.state("12", 150L)!!.phase)
    }

    @Test fun keyedByWhatIsDeletedNeverByAPlace() {
        val e = quest()
        e.start("12", 0L)
        e.confirm("12", 300L)
        // a NEW quest accepted right after (another id, maybe the same list place) has no end of its own
        assertNull(e.state("44", 400L))
        assertNull(e.state("44", 2_000L))
        // the screen closes, a new one opens: everything of the last one is forgotten
        e.clear()
        assertTrue(e.isEmpty())
        assertNull(e.state("12", 400L))
    }

    @Test fun confirmAllAndRefuseAllOnlyTouchTheOnesStillWaiting() {
        val e = quest()
        e.start("11", 0L); e.start("12", 0L); e.start("13", 0L)
        e.refuse("11", 100L)
        e.confirmAll(200L)                                        // the screen closed after the abandon
        assertFalse(e.confirmed("11"))
        assertTrue(e.confirmed("12") && e.confirmed("13"))
        val f = quest()
        f.start("11", 0L); f.confirm("11", 50L); f.start("12", 0L)
        f.refuseAll(100L)                                         // the add-on's "still": the waiting one comes back, the confirmed one stays gone
        assertTrue(f.confirmed("11"))
        assertEquals(HoldEnd.Phase.BACK, f.state("12", 150L)!!.phase)
    }

    @Test fun pruneDropsFinishedOnesButKeepsAConfirmedOneAWhile() {
        val e = quest()
        e.start("12", 0L); e.confirm("12", 100L)
        val end = QuestBurn.BURN_MS + QuestBurn.CLOSE_MS
        assertTrue(e.prune(end - 1L))
        assertFalse("nothing plays", e.prune(end, 2_000L))
        assertTrue("kept: a late list that still names it draws nothing", e.confirmed("12"))
        e.prune(end + 2_000L, 2_000L)
        assertTrue(e.isEmpty())
        val r = quest()
        r.start("13", 0L); r.refuse("13", 10L)
        r.prune(10L + 240L)
        assertTrue(r.isEmpty())
    }

    @Test fun anItemBreaksForItsOwnTimeThenWaitsThenGoesOnTheLanding() {
        val e = item()
        val key = "bag 0 7 2589"
        e.start(key, 0L)
        assertEquals(HoldEnd.Phase.PLAY, e.state(key, UiKit.ITEM_BREAK_MS - 1)!!.phase)
        assertEquals(HoldEnd.Phase.WAIT, e.state(key, UiKit.ITEM_BREAK_MS + 200L)!!.phase)     // the slot stays empty, the spinner on it
        e.confirm(key, UiKit.ITEM_BREAK_MS + 300L)                                              // the landing
        assertNull("no close for a tile: done at once", e.state(key, UiKit.ITEM_BREAK_MS + 300L))
        // a landing that came first: the break still plays to its end
        val f = item()
        f.start(key, 0L); f.confirm(key, 100L)
        assertEquals(HoldEnd.Phase.PLAY, f.state(key, 300L)!!.phase)
        assertNull(f.state(key, UiKit.ITEM_BREAK_MS))
        // the next item in the same slot is another key: nothing of the last one's
        assertNull(f.state("bag 0 7 4306", 200L))
    }

    @Test fun theScreenNamesTheQuestUnderWay() {
        val o = JSONObject().put("list", JSONArray().put(JSONObject().put("id", 12).put("title", "Wolves").put("slot", 5)))
            .put("wait", JSONObject().put("id", 12).put("title", "Wolves"))
        assertEquals(12, QuestFull.parse(o).waitId)
        assertNull(QuestFull.parse(JSONObject().put("list", JSONArray())).waitId)
    }
}

package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * fix/untrack-unfocus, the focus that does not land (the user, 2026-11-30: "For some reason my game is struggling with focusing the
 * quests that I am trying to focus"). Home's one focus path ([HomeQuests.tapDisc] -> qpick + qact 2 -> Quests.lua OPS.track) from
 * every room, replayed: quick successive picks, a pick in a fight, right after an accept, and with the Polestar row holding.
 */
class FocusLandsTest {
    private val pad = JSONObject().put("rows", JSONObject().put("qpick", 5).put("qact", 6))

    private fun doc(focus: Int, vararg quests: Pair<Int, Int>, fight: Boolean = false): JSONObject {
        val list = JSONArray()
        for ((id, slot) in quests) list.put(JSONObject().put("id", id).put("title", "Q$id").put("slot", slot).put("watch", 0)
            .apply { if (id == focus) put("focus", true) })
        return JSONObject().put("pad", pad).put("list", list).put("cb", fight).apply { if (focus != 0) put("focus", focus) }
    }
    private fun ack(ok: Boolean, id: Int?) = JSONObject().put("op", "track").put("ok", ok).apply { if (id != null) put("id", id) }

    @Test fun aPickInAFightIsSent() {
        // Quests.lua q13 / SPEC_COMBAT 4: the focus is an engine call the game allows in a fight; the app refused it ("In combat"),
        // and the default push / the Polestar sync behind it then waited 30 s
        val hq = HomeQuests()
        hq.update(doc(101, 101 to 0, 102 to 1, fight = true), current = true, now = 0L)
        assertEquals(FocusTap.Send(102, 1), hq.tapDisc(102, live = true, now = 100L))
    }

    @Test fun anUnfocusInAFightIsSent() {
        val hq = HomeQuests()
        hq.update(doc(101, 101 to 0, 102 to 1, fight = true), current = true, now = 0L)
        assertEquals(FocusTap.Send(101, 0), hq.tapUnfocus(101, live = true, now = 100L))
    }

    @Test fun pickingTheOldFocusBackBeforeTheGameAnsweredIsSent() {
        // A on quest 102, then (changed mind) A on 101 - still the game's focus in the last document - before 102's answer: the
        // second pick was "already focused" and nothing went, so the game ended on 102
        val hq = HomeQuests()
        hq.update(doc(101, 101 to 0, 102 to 1), current = true, now = 0L)
        assertEquals(FocusTap.Send(102, 1), hq.tapDisc(102, live = true, now = 100L))
        assertEquals(FocusTap.Send(101, 0), hq.tapDisc(101, live = true, now = 250L))
        assertEquals(101, hq.wanted)
    }

    @Test fun theOldFocusWithNothingWaitingIsStillAlready() {
        val hq = HomeQuests()
        hq.update(doc(101, 101 to 0, 102 to 1), current = true, now = 0L)
        assertEquals(FocusTap.Already, hq.tapDisc(101, live = true, now = 100L))
    }

    @Test fun anOlderPicksAnswerIsNotTheNewerPicksFailure() {
        // quick successive picks 102 then 103: 102's own ok answer came while 103 was wanted and counted as "the game focused 102
        // instead (a stale column)" - a refusal, so 103 went again (and its doc could show 102 for a moment); now it is just older
        val hq = HomeQuests()
        hq.update(doc(101, 101 to 0, 102 to 1, 103 to 2), current = true, now = 0L)
        hq.tapDisc(102, live = true, now = 100L)
        hq.tapDisc(103, live = true, now = 200L)
        assertNull("102's ok is the older pick's", hq.ack(ack(true, 102), 400L))
        hq.update(doc(102, 101 to 0, 102 to 1, 103 to 2), current = true, now = 450L)
        assertEquals("no retry while 103's own answer can still come", FocusCheck.Idle, hq.check(500L))
        assertEquals("", hq.ack(ack(true, 103), 700L))
        assertNull(hq.wanted)
    }

    @Test fun threeQuickPicksEndOnTheLast() {
        val hq = HomeQuests()
        hq.update(doc(101, 101 to 0, 102 to 1, 103 to 2), current = true, now = 0L)
        assertEquals(FocusTap.Send(102, 1), hq.tapDisc(102, live = true, now = 100L))
        assertEquals(FocusTap.Send(103, 2), hq.tapDisc(103, live = true, now = 150L))
        assertEquals(FocusTap.Send(101, 0), hq.tapDisc(101, live = true, now = 200L))
        hq.ack(ack(true, 102), 300L); hq.ack(ack(true, 103), 700L)
        hq.update(doc(103, 101 to 0, 102 to 1, 103 to 2), current = true, now = 750L)
        // 101's pair is still on its way (spaced 400 ms behind 103's): the check waits for it, then retries only if it never came
        assertEquals(FocusCheck.Idle, hq.check(800L))
        hq.update(doc(101, 101 to 0, 102 to 1, 103 to 2), current = true, now = 1_100L)
        assertTrue(hq.check(1_150L) is FocusCheck.Took)
    }

    @Test fun aPickRightAfterAnAcceptUsesTheNewQuestsColumn() {
        // the accept's document (0.25 s behind QUEST_ACCEPTED) gives the new quest its column; the pick goes at once
        val hq = HomeQuests()
        hq.update(doc(101, 101 to 0), current = true, now = 0L)
        assertEquals(FocusTap.Refused("Not in your tracker any more"), hq.tapDisc(104, live = true, now = 50L))
        hq.update(doc(101, 101 to 0, 104 to 3), current = true, now = 300L)
        assertEquals(FocusTap.Send(104, 3), hq.tapDisc(104, live = true, now = 320L))
    }

    @Test fun focusCellsOnAPadWithOnlyTheQuestRows() {
        // a small layout drops the late rows (TapPad pad26); qpick / qact are rows 5-6 of every layout, so a focus is two taps there
        val small = JSONObject().put("rows", JSONObject().put("qpick", 5).put("qact", 6)).put("drop", JSONObject().put("gf", 50))
        assertEquals(listOf("qpick" to 7, "qact" to 2), QuestPad.cells(small, QuestPad.Act.FOCUS, 7))
    }

    @Test fun aPickWithThePolestarRowHoldingIsNotPushedBack() {
        // the Polestar row picked: every room's pick lets it go first (MapView.psRelease), so its sync stops asking for the step's
        // quest; the sync then has nothing to send whatever the game's focus is
        val s = PolestarFocusSync()
        s.tick(holds = true, stepQ = 101, game = 101, now = 0L)
        assertEquals(PolestarFocusSync.Act.None, s.tick(holds = false, stepQ = 101, game = 102, now = 5_000L))
        assertEquals(PolestarFocusSync.Act.None, s.tick(holds = false, stepQ = 101, game = 102, now = 60_000L))
    }
}

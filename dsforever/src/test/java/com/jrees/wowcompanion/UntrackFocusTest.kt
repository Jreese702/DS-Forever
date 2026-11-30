package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * fix/untrack-unfocus (the user, 2026-11-30: "When untracking a quest it shiuld not remain focused."): a quest that leaves the tracker
 * while it is the focus is not the focus any more, from every untrack path - Home's tracker X and the Map room's X (MapView's press
 * shows the quest untracked at once), the Quests room's X and the game's own untrack (the next quests document) - and the focus falls
 * back as before (FocusDefault: the nearest tracked quest on the player's map, else the first tracked one in the list's order).
 */
class UntrackFocusTest {
    // ---- the rule itself ([UntrackFocus])

    @Test fun theFocusedQuestLeavingTheTrackerIsNoFocus() {
        val u = UntrackFocus()
        assertEquals(102, u.focus(102, setOf(101, 102, 103)))
        // Home's X / the Map room's X: the press shows it untracked at once, the game's focus not changed yet
        assertEquals(0, u.focus(102, setOf(101, 103)))
        assertEquals(102, u.unfocused)
        // the map document says the same focus again (its own look): still none
        assertEquals(0, u.focus(102, setOf(101, 103)))
        // the add-on cleared it (q72): none, and nothing hidden any more
        assertEquals(0, u.focus(0, setOf(101, 103)))
        assertEquals(0, u.unfocused)
        // the default push focused the next one: that one shows
        assertEquals(101, u.focus(101, setOf(101, 103)))
    }

    @Test fun untrackingAnotherQuestKeepsTheFocus() {
        val u = UntrackFocus()
        u.focus(102, setOf(101, 102, 103))
        assertEquals(102, u.focus(102, setOf(101, 102)))
    }

    @Test fun aFocusOnAQuestTheTrackerNeverHadStays() {
        // A on an untracked quest focuses it (and Polestar may focus a logged quest): never hidden
        val u = UntrackFocus()
        u.focus(0, setOf(101))
        assertEquals(103, u.focus(103, setOf(101)))
        assertEquals(103, u.focus(103, setOf(101)))
    }

    @Test fun theUntrackTheGameRefusedShowsTheFocusAgain() {
        // MapView's press is shown for a few seconds only: a document that still tracks it brings it back, focused
        val u = UntrackFocus()
        u.focus(102, setOf(101, 102))
        assertEquals(0, u.focus(102, setOf(101)))
        assertEquals(102, u.focus(102, setOf(101, 102)))
    }

    @Test fun anExplicitFocusPickOfTheQuestShowsItAgain() {
        // the Quests room's More > Focus on the untracked quest while the game still names it: the player wants it
        val u = UntrackFocus()
        u.focus(102, setOf(101, 102))
        u.focus(102, setOf(101))
        u.picked(102)
        assertEquals(102, u.focus(102, setOf(101)))
    }

    @Test fun aRestartKeepsNoStaleFocus() {
        // a new app (no last look) believes the game: the add-on already cleared it, so nothing stale comes back
        val u = UntrackFocus()
        assertEquals(0, u.focus(0, setOf(101, 103)))
        assertEquals(0, u.unfocused)
    }

    // ---- the store (Home's [HomeQuests]) from a quests document

    private fun doc(focus: Int, tracked: List<Int>, untracked: List<Int> = emptyList()): JSONObject {
        val list = JSONArray()
        var slot = 0
        for (id in tracked + untracked) list.put(JSONObject().put("id", id).put("title", "Q$id").put("slot", slot++)
            .apply { if (id in tracked) put("watch", 0); if (id == focus) put("focus", true) })
        return JSONObject().put("list", list).apply { if (focus != 0) put("focus", focus) }
    }

    @Test fun homeStoreDropsTheFocusOfAQuestTheGameUntracked() {
        // the Quests room's X or the game's own untrack: the next document has the quest untracked, the focus (an older add-on) kept
        val hq = HomeQuests()
        hq.update(doc(102, listOf(101, 102, 103)), current = true, now = 0L)
        assertEquals(102, hq.shown?.id)
        hq.update(doc(102, listOf(101, 103), untracked = listOf(102)), current = true, now = 100L)
        assertEquals("the next tracked quest in the list's order shows", 101, hq.shown?.id)
        // A on the quest is a focus again, not "already focused"
        assertEquals(FocusTap.Refused("That quest is not the focused one"), hq.tapUnfocus(102, live = true, now = 200L))
    }

    @Test fun homeStoreFromTheAddonThatClearedIt() {
        val hq = HomeQuests()
        hq.update(doc(102, listOf(101, 102, 103)), current = true, now = 0L)
        hq.update(doc(0, listOf(101, 103), untracked = listOf(102)), current = true, now = 100L)
        assertEquals(101, hq.shown?.id)
        hq.update(doc(103, listOf(101, 103), untracked = listOf(102)), current = true, now = 200L)
        assertEquals("the default push's focus", 103, hq.shown?.id)
    }

    @Test fun homeStoreUntrackOfTheOnlyTrackedQuestShowsNothing() {
        val hq = HomeQuests()
        hq.update(doc(102, listOf(102)), current = true, now = 0L)
        hq.update(doc(102, emptyList(), untracked = listOf(102)), current = true, now = 100L)
        assertNull(hq.shown)
    }

    // ---- the fallback once the focus is gone (unchanged: FocusDefault)

    @Test fun theFallbackIsTheExistingDefault() {
        // nothing of the tracked quests on the player's map: the first tracked quest in the list's order
        assertEquals(101, FocusDefault.pick(emptyList(), 0, listOf(101, 103)))
        // on the map: the nearest
        assertEquals(103, FocusDefault.pick(listOf(FocusDefault.Cand(101, 300.0), FocusDefault.Cand(103, 40.0)), 0, listOf(101, 103)))
        // nothing tracked: none
        assertEquals(0, FocusDefault.pick(emptyList(), 0, emptyList()))
    }
}

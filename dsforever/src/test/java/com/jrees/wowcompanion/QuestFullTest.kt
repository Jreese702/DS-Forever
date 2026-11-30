package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Interact i175, QUEST LOG FULL (the user, 2026-11-29: "When accepting a quest and my questlog is full, I want to make a new screen that
 * pops up similar to our delete Item screen that basically let's me choose a quest to abandon to make space, sorted by the quests that
 * are low level"): the screen's model off-device - its rows in the add-on's order with the game's difficulty tier, the progress hint,
 * the box's words and its cells, the words after an abandon; the tap rows; the window keys a fight's leave watches.
 */
class QuestFullTest {
    private fun row(id: Int, title: String, lv: Int?, zone: String, slot: Int) = JSONObject().put("id", id).put("title", title)
        .put("zone", zone).put("slot", slot).also { if (lv != null) it.put("lv", lv) }

    private fun doc(): JSONObject = JSONObject()
        .put("quest", JSONObject().put("id", 902).put("title", "The Fargodeep Mine")).put("npc", "Marshal Dughan").put("via", "ours")
        .put("n", 20).put("max", 20).put("plv", 20).put("trivRange", 5).put("open", true).put("k", 3).put("kept", 1)
        .put("list", JSONArray()
            .put(row(11, "Kobold Camp Cleanup", 7, "Elwynn Forest", 4).put("triv", true)
                .put("step", "Kobold Vermin slain: 3/10").put("ob", JSONArray().put(0).put(1)))
            .put(row(16, "Murloc Menace", 17, "Westfall", 5))
            .put(row(14, "Red Linen Goods", 18, "Westfall", 6).put("ready", true))
            .put(row(13, "The Defias Brotherhood", 22, "Westfall", 7).put("ob", JSONArray().put(1).put(2)))
            .put(row(17, "A Very Old Letter", null, "Stormwind City", 8).put("failed", true)))
        .put("act", JSONObject().put("back", 32))

    @Test fun theRowsKeepTheAddOnsOrderWithTheGamesColours() {
        val s = QuestFull.parse(doc())
        assertEquals(listOf(11, 16, 14, 13, 17), s.rows.map { it.id })
        assertEquals(QuestTier.TRIVIAL, s.rows[0].tier)
        assertEquals(QuestTier.STANDARD, s.rows[1].tier)          // 3 below
        assertEquals(QuestTier.DIFFICULT, s.rows[3].tier)         // 2 above
        assertEquals(QuestTier.UNKNOWN, s.rows[4].tier)
        assertEquals("Elwynn Forest", s.rows[0].zone)
        assertEquals(7, s.rows[0].level)
        assertEquals(4, s.rows[0].slot)
        assertEquals(902, s.questId); assertEquals("The Fargodeep Mine", s.questTitle); assertEquals("Marshal Dughan", s.npc)
        assertEquals(1, s.kept)
        assertTrue(s.windowOpen)
    }

    @Test fun theProgressHint() {
        val s = QuestFull.parse(doc())
        assertEquals("Kobold Vermin slain: 3/10", s.rows[0].hint)
        assertEquals("", s.rows[1].hint)
        assertEquals("Ready to turn in", s.rows[2].hint)
        assertEquals("1 of 2 objectives done", s.rows[3].hint)
        assertEquals("Failed", s.rows[4].hint)
    }

    @Test fun theWordsOfTheScreen() {
        val s = QuestFull.parse(doc())
        assertEquals("Quest log full", QuestFull.TITLE)
        assertEquals("20 of 20 quests", QuestFull.countLine(s))
        assertEquals("Choose a quest to abandon to make room", QuestFull.stripLine(s))
        assertNull(s.holdId)
        assertEquals(0, s.hint)
        assertFalse(QuestFull.done(s))
        assertEquals(32, s.back)
    }

    /** i176 (the user's pick: "Confirm like delete-item"): A held 1 s abandons; the add-on says which row the hold is on and counts the
     *  short presses (the hint); the button's words are Make Space's "Hold to delete" made the quest's */
    @Test fun theHoldAndTheHint() {
        val s = QuestFull.parse(doc().put("hold", JSONObject().put("id", "qfdel 16")).put("hint", 3))
        assertEquals(16, s.holdId)
        assertEquals(3, s.hint)
        assertEquals("Hold to abandon", QuestFull.HOLD)
        assertEquals("Hold A to abandon", QuestFull.HINT)
        assertEquals(1000L, QuestFull.HOLD_MS)
        assertEquals("the row's own cell", 5, s.rows.first { it.id == 16 }.slot)
        assertNull(QuestFull.parse(doc().put("hold", JSONObject().put("id", "bag 0 1 2"))).holdId)
    }

    private fun screen(o: JSONObject) = QuestFull.parse(o)

    @Test fun theWordsAfterAnAbandon() {
        val w = QuestFull.parse(doc().put("wait", JSONObject().put("id", 11).put("title", "Kobold Camp Cleanup")))
        assertEquals("Abandoning Kobold Camp Cleanup...", QuestFull.stripLine(w))
        assertTrue(QuestFull.waiting(w))
        val gone = QuestFull.parse(doc().put("open", false).put("said", JSONObject().put("k", "gone").put("title", "Kobold Camp Cleanup")))
        assertEquals("Abandoned Kobold Camp Cleanup. Talk to Marshal Dughan again to accept The Fargodeep Mine", QuestFull.stripLine(gone))
        assertTrue(QuestFull.done(gone))
        assertTrue("20 of 20: full", QuestFull.full(screen(doc())))
        assertFalse("19 of 20 after the abandon: room", QuestFull.full(QuestFull.parse(doc().put("n", 19))))
        val goneNoNames = QuestFull.parse(JSONObject().put("said", JSONObject().put("k", "gone").put("title", "Kobold Camp Cleanup")).put("list", JSONArray()))
        assertEquals("Abandoned Kobold Camp Cleanup. Talk to the quest giver again to accept the quest", QuestFull.stripLine(goneNoNames))
        val still = QuestFull.parse(doc().put("said", JSONObject().put("k", "still").put("title", "Kobold Camp Cleanup")))
        assertEquals("Kobold Camp Cleanup is still in your quest log", QuestFull.stripLine(still))
        assertFalse(QuestFull.done(still))
        val done = QuestFull.parse(doc().put("said", JSONObject().put("k", "done").put("title", "Kobold Camp Cleanup")))
        assertEquals("Abandoned Kobold Camp Cleanup.", QuestFull.stripLine(done))
    }

    @Test fun theCursorsRow() {
        val s = QuestFull.parse(doc())
        assertEquals(2, QuestFull.rowOf(s, "qfdel 14"))
        assertEquals(-1, QuestFull.rowOf(s, "accept 902"))
        assertEquals(-1, QuestFull.rowOf(s, null))
    }

    @Test fun theWordsAreTranslated() {
        val dir = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n")
            .map { java.io.File(it) }.first { it.isDirectory }
        Tr.load("es", java.io.File(dir, "es.json").readText())
        Tr.load("fr", java.io.File(dir, "fr.json").readText())
        val s = QuestFull.parse(doc())
        val gone = QuestFull.parse(doc().put("said", JSONObject().put("k", "gone").put("title", "Kobold Camp Cleanup")))
        for (lang in listOf("es", "fr")) {
            for (w in listOf(QuestFull.TITLE, "To accept", "A new quest", "Your quest log is full", "There is room now", "Lowest level first", "The quest giver's window has closed",
                    "No quest here can be abandoned", "Its progress will be lost.", "Not in a fight: abandon it after the fight",
                    QuestFull.stripLine(QuestFull.parse(doc())), QuestFull.countLine(s), QuestFull.stripLine(gone), QuestFull.HOLD, QuestFull.HINT,
                    "1 can't be abandoned", "1 of 2 objectives done", "Back", "Okay"))
                assertTrue("$lang: \"$w\"", Tr.t(w, lang) != w)
        }
        assertEquals("Mantén A para abandonar", Tr.t(QuestFull.HINT, "es"))
        assertEquals("Journal de quêtes plein", Tr.t(QuestFull.TITLE, "fr"))
    }

    @Test fun theTapRowsAndTheWindowKeys() {
        assertEquals("ipick", InteractRows.of("qfdel 11"))
        assertEquals("iact", InteractRows.of("qfback"))
        assertTrue("an npc hold over the screen alone is not an orphan", "qfull" in FightLeave.WINDOW_KEYS)
    }
}

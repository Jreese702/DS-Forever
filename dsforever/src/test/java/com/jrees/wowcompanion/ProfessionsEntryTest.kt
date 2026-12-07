package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * feat/professions-pass (the user, 2026-12-07: "when opening leatherworking its opening the base professions tab instead of the specific
 * tradeskill window"). The game opened a profession (its spellbook, a key, the Spellbook room): the host shows the Professions room and
 * asks for that profession's page, then the room's entry (posted a frame later) used to put it back on the BOOK, every time, and its
 * 3 s quiet window dropped the page the host had asked for. Every tradeskill the same. Now the entry lands on the page the game has open.
 */
class ProfessionsEntryTest {
    private val M = ProfessionsModel

    private val trades = listOf(
        165 to "Leatherworking", 171 to "Alchemy", 164 to "Blacksmithing", 333 to "Enchanting", 202 to "Engineering",
        773 to "Inscription", 755 to "Jewelcrafting", 197 to "Tailoring", 186 to "Mining", 185 to "Cooking")

    private fun ov(open: Int?, listed: Boolean = true, foreign: Boolean = false): ProfessionsModel.Overview {
        val list = JSONArray()
        for ((k, t) in trades.withIndex())
            list.put(JSONObject().put("pos", k + 1).put("id", t.first).put("name", t.second).put("craft", true).put("main", k < 2))
        // a gathering line with no recipe window (no tab)
        list.put(JSONObject().put("pos", 11).put("id", 182).put("name", "Herbalism").put("craft", false))
        val p = JSONObject().put("list", list).put("ctl", JSONObject().put("enter", 30).put("page", 31).put("book", 32))
            .put("pad", JSONObject().put("rows", JSONObject().put(M.ROW_CTL, 1).put(M.ROW_SEL, 2).put(M.ROW_OPEN, 3)))
        if (open != null) p.put("open", open).put("openListed", listed)
        if (foreign) p.put("foreign", true)
        return M.parseOverview(p)
    }

    @Test fun leatherworkingOpenedInTheGameIsTheEntryPage() {
        assertEquals(165, M.entryPage(ov(165)))
    }

    @Test fun everyTradeskillLandsOnItsOwnPage() {
        for ((id, name) in trades) assertEquals(name, id, M.entryPage(ov(id)))
    }

    @Test fun nothingOpenInTheGameIsTheBook() {
        assertEquals(0, M.entryPage(ov(null)))
        assertEquals(0, M.entryPage(null))
    }

    @Test fun aLineTheRoomCannotShowIsTheBook() {
        assertEquals("not listed (a class line)", 0, M.entryPage(ov(165, listed = false)))
        assertEquals("someone else's list", 0, M.entryPage(ov(165, foreign = true)))
        assertEquals("no recipe window (no tab)", 0, M.entryPage(ov(182)))
    }

    @Test fun aCloseStillOnItsWayIsTheBook() {
        // the room was just left (its close tap in flight) and entered again: the window it closed is not the page
        assertEquals(0, M.entryPage(ov(165), closing = true))
    }

    @Test fun backFromTheDisenchantGridAsksForRoomOnTheCtlRow() {
        // p29: Make Space's Disenchant button -> the Bags grid -> back: ONE ctl `space` tap (never a craft); an older add-on: nothing
        val p = JSONObject().put("list", JSONArray()).put("ctl", JSONObject().put("space", 39))
            .put("pad", JSONObject().put("rows", JSONObject().put(M.ROW_CTL, 1)))
        val t = M.spaceTap(M.parseOverview(p))!!
        assertEquals(M.ROW_CTL, t.row); assertEquals(39, t.col)
        assertEquals(null, M.spaceTap(ov(165)))
        assertEquals(null, M.spaceTap(null))
    }

    @Test fun theEntryTapFollowsThePage() {
        val o = ov(165)
        // a page: the room holds for the page (`page`), never the entry's book (`enter`, which opens the game's book)
        assertEquals(31, M.enterTap(o, book = M.entryPage(o) == 0)!!.col)
        assertEquals(30, M.enterTap(ov(null), book = true)!!.col)
    }
}

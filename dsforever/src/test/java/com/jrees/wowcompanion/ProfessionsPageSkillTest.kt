package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Issue 669 (the player on 1.0.46: "My proffessions are not advancing. its stuck on 194 but its actually above 225"). A profession's
 * page drew its skill bar from the BOOK - the recipe list kept from the last time the game's crafting window was open - even when
 * that book was days old and the overview (the game's GetProfessionInfo, read again on every skill change) already said 230.
 */
class ProfessionsPageSkillTest {
    private val M = ProfessionsModel

    private fun prof(rank: Int, max: Int = 300, mod: Int = 0): ProfessionsModel.Profession {
        val list = JSONArray().put(JSONObject().put("pos", 1).put("id", 165).put("name", "Leatherworking").put("craft", true)
            .put("main", true).put("rank", rank).put("max", max).apply { if (mod != 0) put("mod", mod) })
        return M.parseOverview(JSONObject().put("list", list)).list.single()
    }

    private fun book(rank: Int, max: Int = 225): ProfessionsModel.Book =
        M.parseBook(JSONObject().put("id", 165).put("name", "Leatherworking").put("rank", rank).put("max", max)
            .put("cats", JSONArray()).put("r", JSONArray()))

    @Test fun aKeptBookNeverSetsTheBar() {
        // the window was last open at 194 / 225; the player has since skilled to 230 / 300
        assertEquals(ProfessionsModel.Skill(230, 300, 0), M.pageSkill(prof(230), book(194), live = false))
    }

    @Test fun theLiveBookIsTheGamesOwnBar() {
        assertEquals(ProfessionsModel.Skill(231, 300, 0), M.pageSkill(prof(230), book(231, 300), live = true))
    }

    @Test fun noBookIsTheOverview() {
        assertEquals(ProfessionsModel.Skill(230, 300, 5), M.pageSkill(prof(230, mod = 5), null, live = false))
    }

    @Test fun anOverviewWithNoRankKeepsTheBook() {
        assertEquals(ProfessionsModel.Skill(194, 225, 0), M.pageSkill(prof(0, 0), book(194), live = false))
    }
}

package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Issue 672 ("Unable to select deadmimes in LFG - Only dungeon out of the full list that is unable to select as an option for LFG"). This
 * game's Dungeons category is 32 activities and their group line: more ticks than the Create Listing row has columns, so with the level
 * filter off some ticks had none and a touch did nothing. Add-on g11: a tick with no column of its own carries its number (ix), pressed
 * as the PICK's page then its place. Here: the app reads ix and the PICK's keys, and presses each tick on the right columns.
 */
class GroupFinderPickTest {
    private val M = GroupFinderModel

    private fun keys(): Map<String, Int> {
        val k = HashMap<String, Int>()
        for (p in 0 until 5) k["q$p"] = 10 + p
        for (x in 0 until 10) k["x$x"] = 15 + x
        return k
    }

    @Test fun aTickWithItsOwnColumnIsOneTap() {
        assertEquals(listOf(27), M.tickTaps(27, 3, keys()))
    }

    @Test fun aTickWithNoColumnIsItsPageThenItsPlace() {
        // Deadmines at number 23: page 2, place 3
        assertEquals(listOf(12, 18), M.tickTaps(null, 23, keys()))
        assertEquals(listOf(10, 15), M.tickTaps(null, 0, keys()))
        assertEquals(listOf(14, 24), M.tickTaps(null, 49, keys()))
    }

    @Test fun nothingToPressIsNothing() {
        assertEquals(emptyList<Int>(), M.tickTaps(null, null, keys()))              // an older add-on: no number
        assertEquals(emptyList<Int>(), M.tickTaps(null, 50, keys()))                // past the PICK
        assertEquals(emptyList<Int>(), M.tickTaps(null, 23, keys() - "x3"))         // its place has no column yet
    }

    @Test fun theDraftCarriesTheNumbersAndThePickKeys() {
        val k = JSONObject().put("c2", 0).put("lp", 9)
        for ((name, col) in keys()) k.put(name, col)
        val draft = JSONObject().put("cat", 2).put("acts", JSONArray()).put("keys", k)
            .put("ticks", JSONArray().put(JSONObject().put("id", 796).put("slot", 25).put("ix", 0))
                .put(JSONObject().put("id", 799).put("ix", 23)))
            .put("gticks", JSONArray().put(JSONObject().put("g", 285).put("ix", 32)))
        val st = M.parseState(JSONObject().put("type", "gf").put("g", JSONObject().put("draft", draft)))!!
        val d = st.draft!!
        assertEquals(listOf(GroupFinderModel.Tick(796, 25, 0), GroupFinderModel.Tick(799, null, 23)), d.ticks)
        assertEquals(listOf(GroupFinderModel.GroupTick(285, null, 32)), d.groupTicks)
        assertEquals(12, d.keys["q2"]); assertEquals(18, d.keys["x3"])
        assertEquals(listOf(12, 18), M.tickTaps(d.ticks[1].slot, d.ticks[1].ix, d.keys))
        assertEquals(listOf(13, 17), M.tickTaps(d.groupTicks[0].slot, d.groupTicks[0].ix, d.keys))
    }
}

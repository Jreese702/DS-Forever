package com.jrees.wowcompanion

import com.jrees.wowcompanion.SocialModel.Act
import com.jrees.wowcompanion.SocialModel.Tab
import com.jrees.wowcompanion.SocialModel.Tap
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * THE PICK WINDOW ON A LONG LIST (add-on so17; the user 2026-12-11: "it doesnt even show my full friend or guild list"), off-device:
 * the add-on slots only 40 actable rows of the shown list, from its window base `sb`; a chosen row past them makes the room ask for ONE
 * slide (swdn / swup on columns 34-35, no game action) the right way; a row between slotted ones (cannot be acted on) or on a list that
 * is not the shown one asks nothing; an older add-on (no swdn code) never slides; a `slots` ack voids the pick as a view change does.
 */
class SocialSlideTest {

    private val so17 = JSONObject().put("vfriends", 28).put("vguild", 30).put("swdn", 34).put("swup", 35).put("gremove", 10)

    private fun doc(k: String, s: JSONObject) = JSONObject().put("type", "social").put("k", k).put("v", "so17").put("s", s)

    /** a 71-member guild, the window at [sb]: rows sb..sb+39 slotted */
    private fun model(sb: Int = 0, codes: JSONObject = so17, view: String = "guild"): SocialModel {
        val m = SocialModel()
        m.apply(doc("me", JSONObject().put("view", view).put("rows", true).put("n", "Me").put("codes", codes)), 0L)
        val list = JSONArray()
        for (i in 0 until 71) list.put(JSONObject().put("n", "Member%02d".format(i + 1)).put("on", i < 4).apply {
            if (view == "guild" && i - sb in 0 until 40) put("slot", i - sb) })
        m.apply(doc("guild", JSONObject().put("inGuild", true).put("n", 71).put("on", 4).put("list", list).put("sb", sb).put("sn", 71)), 0L)
        return m
    }

    private fun row(m: SocialModel, i: Int) = m.rows(Tab.GUILD)[i]

    @Test fun aRowPastTheWindowSlidesDown() {
        val m = model()
        assertNull(row(m, 39).let { m.slideToward(it) })
        assertEquals(true, m.slideToward(row(m, 40)))
        assertEquals(true, m.slideToward(row(m, 70)))
        assertEquals(Tap("sact", 34), m.slideTap(true))
        assertEquals(Tap("sact", 35), m.slideTap(false))
        assertEquals(0, m.slotBase(Tab.GUILD))
    }

    @Test fun aRowAboveTheWindowSlidesUp() {
        val m = model(sb = 40)
        assertEquals(40, m.slotBase(Tab.GUILD))
        assertEquals(false, m.slideToward(row(m, 10)))
        assertNull(m.slideToward(row(m, 50)))
        assertEquals(0, row(m, 40).slot)
    }

    @Test fun noSlideOffTheShownListOrOnAnOlderAddOn() {
        assertNull(model(view = "friends").let { m -> m.slideToward(row(m, 60)) })
        val old = model(codes = JSONObject().put("vguild", 30))
        assertFalse(old.canSlide)
        assertNull(old.slideToward(row(old, 60)))
        assertNull(old.slideTap(true))
    }

    @Test fun aSlideVoidsThePick() {
        val m = model()
        val r = row(m, 5)
        m.apply(JSONObject().put("type", "socialack").put("op", "pick").put("ok", true).put("k", "guild").put("n", r.actName).put("col", 5), 1_000L)
        assertTrue(m.pickMatches(r, Act.GUILD_REMOVE, 1_100L))
        m.apply(JSONObject().put("type", "socialack").put("op", "slots").put("ok", true).put("k", "guild").put("sb", 20), 1_200L)
        assertFalse(m.pickMatches(r, Act.GUILD_REMOVE, 1_300L))
    }
}

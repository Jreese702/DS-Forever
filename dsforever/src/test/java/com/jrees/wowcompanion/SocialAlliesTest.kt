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
 * The Social room's RECENT ALLIES (issue 624; 692: "it misses some things like recent allies"), off-device: the add-on's so16 `allies`
 * part as a sub-view of the Friends page (no page tab of its own), shown only when the add-on has the `vallies` code AND the game's
 * system is on (me.sys.recentAllies); Whisper / Invite / Add Friend / Ignore on an ally, each ONE `sact` tap at its own column after
 * that ally's pick; never Accept / Decline.
 */
class SocialAlliesTest {

    private val so16 = JSONObject().put("vfriends", 28).put("vreq", 24).put("vallies", 25).put("accept", 26).put("decline", 31)
        .put("invite", 0).put("addfriend", 5).put("ignore", 7)

    private fun doc(k: String, s: JSONObject) = JSONObject().put("type", "social").put("k", k).put("v", "so16").put("s", s)

    private fun model(codes: JSONObject = so16, sysOn: Boolean = true, ready: Boolean = true, titleFriends: Boolean = true): SocialModel {
        val m = SocialModel()
        m.apply(doc("me", JSONObject().put("view", "allies").put("rows", true).put("n", "Me").put("codes", codes)
            .put("sys", JSONObject().put("recentAllies", sysOn).put("titleFriends", titleFriends).put("legacyFriends", false))), 0L)
        val list = JSONArray()
            .put(JSONObject().put("n", "Brannoc-Stormrage").put("lvl", 60).put("cls", "MAGE").put("on", true).put("zone", "Stormwind City")
                .put("ago", 2).put("pin", true).put("what", "Dungeon: The Deadmines").put("slot", 0))
            .put(JSONObject().put("n", "Elwyn-Stormrage").put("lvl", 42).put("on", false).put("ago", 30).put("slot", 1))
        m.apply(doc("allies", JSONObject().put("on", sysOn).put("ready", ready).apply { if (ready) put("list", list) }), 0L)
        return m
    }

    private fun pick(m: SocialModel, n: String, at: Long = 1_000L) =
        m.apply(JSONObject().put("type", "socialack").put("op", "pick").put("ok", true).put("k", "allies").put("n", n).put("col", 0), at)

    @Test fun parsesRows() {
        val (b, e) = model().rows(Tab.ALLIES)
        assertEquals("Brannoc-Stormrage", b.label); assertEquals("Brannoc-Stormrage", b.actName)
        assertEquals(60, b.level); assertEquals("MAGE", b.cls); assertTrue(b.online); assertEquals("Stormwind City", b.zone)
        assertEquals(2, b.hoursAgo); assertTrue(b.pinned); assertEquals("Dungeon: The Deadmines", b.what); assertEquals(0, b.slot)
        assertFalse(e.online); assertFalse(e.pinned); assertEquals(30, e.hoursAgo)
    }

    @Test fun actionsOnAnAlly() {
        val m = model()
        val (on, off) = m.rows(Tab.ALLIES)
        assertEquals(listOf(Act.WHISPER, Act.INVITE, Act.ADD_FRIEND, Act.IGNORE), m.menu(on))
        assertEquals(listOf(Act.ADD_FRIEND, Act.IGNORE), m.menu(off))
        assertFalse(Act.ACCEPT in m.actions(on)); assertFalse(Act.DECLINE in m.actions(on))
        // a server with no way to add a character friend: no Add Friend (the Friends rule)
        assertFalse(Act.ADD_FRIEND in model(titleFriends = false).actions(on))
    }

    @Test fun theRightColumnPerTap() {
        val m = model()
        val (b, e) = m.rows(Tab.ALLIES)
        assertNull(m.actionTap(b, Act.INVITE, 1_000L))
        pick(m, "Brannoc-Stormrage")
        assertEquals(Tap("sact", 0), m.actionTap(b, Act.INVITE, 2_000L))
        assertEquals(Tap("sact", 5), m.actionTap(b, Act.ADD_FRIEND, 2_000L))
        assertEquals(Tap("sact", 7), m.actionTap(b, Act.IGNORE, 2_000L))
        assertNull("the pick names another ally", m.actionTap(e, Act.IGNORE, 2_000L))
        assertEquals(Tap("spick", 1), m.selectTap(e))
    }

    @Test fun shownOnlyWithTheCodeAndTheSystemOn() {
        assertTrue(model().hasAllies)
        assertFalse(model(sysOn = false).hasAllies)
        val old = JSONObject().put("vfriends", 28).put("invite", 0)
        val m = model(codes = old)
        assertFalse(m.hasAllies)
        assertNull(m.tabTap(Tab.ALLIES))
    }

    @Test fun loadingUntilTheGameIsReady() {
        assertTrue(model(ready = false).alliesLoading)
        assertTrue(model(ready = false).rows(Tab.ALLIES).isEmpty())
        assertFalse(model().alliesLoading)
    }

    /** issue 755: people of a group just left (`met`, `unk`) show even while the game's own list is not ready, and can be invited */
    @Test fun theLastGroupBeforeTheGameIsReady() {
        val m = model(ready = false)
        m.apply(doc("allies", JSONObject().put("on", true).put("ready", false).put("list", JSONArray()
            .put(JSONObject().put("n", "Tamsin").put("on", true).put("unk", true).put("met", true).put("ago", 0).put("slot", 0)))), 0L)
        assertFalse(m.alliesLoading)
        val r = m.rows(Tab.ALLIES).single()
        assertTrue(r.unsure); assertEquals(0, r.hoursAgo)
        assertTrue(Act.WHISPER in m.actions(r)); assertTrue(Act.INVITE in m.actions(r))
        assertFalse(model().rows(Tab.ALLIES).any { it.unsure })
    }

    /** the game's list catches up and the short name becomes "Name-Realm" (`was`): the same line for the room, a fresh pick for the game */
    @Test fun aNameThatGainsItsRealmStaysTheSameLine() {
        val m = model()
        fun show(row: JSONObject): SocialModel.Row {
            m.apply(doc("allies", JSONObject().put("on", true).put("ready", true).put("list", JSONArray().put(row.put("on", true).put("slot", 0)))), 0L)
            return m.rows(Tab.ALLIES).single()
        }
        val before = show(JSONObject().put("n", "Tamsin").put("met", true))
        pick(m, "Tamsin")
        assertEquals(Tap("sact", 0), m.actionTap(before, Act.INVITE, 2_000L))
        val after = show(JSONObject().put("n", "Tamsin-Elsewhere").put("was", "Tamsin"))
        assertEquals(before.id, after.id)
        assertEquals("Tamsin-Elsewhere", after.label); assertEquals("Tamsin-Elsewhere", after.actName)
        assertNull("the old pick names the short name", m.actionTap(after, Act.INVITE, 2_000L))
        pick(m, "Tamsin-Elsewhere")
        assertEquals(Tap("sact", 0), m.actionTap(after, Act.INVITE, 2_000L))
    }

    /** chat takes no "First Last-Realm": Whisper keeps the group's own spelling, Invite and Ignore the full name */
    @Test fun aNameOfTwoWordsKeepsWhisperWhenItGainsItsRealm() {
        val m = model()
        fun show(row: JSONObject): SocialModel.Row {
            m.apply(doc("allies", JSONObject().put("on", true).put("ready", true).put("list", JSONArray().put(row.put("on", true).put("slot", 0)))), 0L)
            return m.rows(Tab.ALLIES).single()
        }
        val r = show(JSONObject().put("n", "Tamsin Vale-Elsewhere").put("was", "Tamsin Vale").put("gn", "Tamsin Vale"))
        assertEquals("Tamsin Vale", r.tell); assertTrue(ChatNames.canWhisper(r.tell!!))
        assertEquals("Tamsin Vale-Elsewhere", r.actName)
        assertEquals("a name chat takes as it is stays the full one", "Oswin-Elsewhere",
            show(JSONObject().put("n", "Oswin-Elsewhere").put("gn", "Oswin")).tell)
        assertFalse("nobody grouped with: as before", ChatNames.canWhisper(show(JSONObject().put("n", "Ada Moor-Elsewhere")).tell!!))
    }

    @Test fun theViewTap() {
        val m = SocialModel()
        m.apply(doc("me", JSONObject().put("view", "friends").put("rows", true).put("codes", so16)
            .put("sys", JSONObject().put("recentAllies", true))), 0L)
        assertEquals(Tap("sact", 25), m.tabTap(Tab.ALLIES))
    }
}

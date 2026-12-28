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
 * The Social room's FRIEND REQUESTS (issue 692, a player's words: "I cannot seem to easily, if at all, accept friend requests"), off-device:
 * the add-on's so16 `requests` part (anonymous rows: the sender's name is protected text the add-on never reads; `rk` = its own row
 * number, the request's id never leaves the game) as a sub-view of the Friends page, Accept / Decline (Decline asked first) only on a row
 * picked from that list, each ONE `sact` tap at the add-on's own column for the code; an older add-on (no `vreq` / `accept` codes) = no
 * buttons; the count for the header's badge.
 */
class SocialRequestsTest {

    private val so16 = JSONObject().put("vfriends", 28).put("vreq", 24).put("vallies", 25).put("accept", 26).put("decline", 31)
        .put("invite", 0).put("addfriend", 5).put("ignore", 7)

    private fun doc(k: String, s: JSONObject) = JSONObject().put("type", "social").put("k", k).put("v", "so16").put("s", s)

    private fun model(codes: JSONObject = so16, view: String = "requests", withRequests: Boolean = true): SocialModel {
        val m = SocialModel()
        m.apply(doc("me", JSONObject().put("view", view).put("rows", true).put("n", "Me").put("codes", codes)), 0L)
        m.apply(doc("friends", JSONObject().put("list", JSONArray()).put("bn", JSONArray()).put("req", 2)), 0L)
        if (withRequests) m.apply(doc("requests", JSONObject().put("n", 2).put("list", JSONArray()
            .put(JSONObject().put("rk", 7).put("days", 3).put("slot", 0))
            .put(JSONObject().put("rk", 8).put("days", 0).put("note", "met you in Deadmines").put("slot", 1)))), 0L)
        return m
    }

    private fun pick(m: SocialModel, rk: Int, k: String = "requests", at: Long = 1_000L) =
        m.apply(JSONObject().put("type", "socialack").put("op", "pick").put("ok", true).put("k", k).put("rk", rk).put("col", 0), at)

    @Test fun parsesAnonymousRows() {
        val rows = model().rows(Tab.REQUESTS)
        assertEquals(2, rows.size)
        assertTrue(rows.all { it.label == "Friend request" && it.actName == null && it.bnTag == null })
        assertEquals(listOf(7, 8), rows.map { it.reqKey })
        assertEquals(listOf(3, 0), rows.map { it.days })
        assertEquals(listOf(null, "met you in Deadmines"), rows.map { it.note })
        // two anonymous rows share a label, never an id (the room keys lines by id)
        assertEquals(2, rows.map { it.id }.toSet().size)
    }

    /** issue 764 (so20): the row says which kind of request it is; the sender's name stays hidden */
    @Test fun aRequestSaysItsKind() {
        val m = SocialModel()
        m.apply(doc("me", JSONObject().put("view", "requests").put("rows", true).put("n", "Me").put("codes", so16)), 0L)
        m.apply(doc("requests", JSONObject().put("n", 3).put("list", JSONArray().put(JSONObject().put("rk", 1).put("kind", "game"))
            .put(JSONObject().put("rk", 2).put("kind", "bnet")).put(JSONObject().put("rk", 3)))), 0L)
        assertEquals(listOf("In-game friend request", "Battle.net friend request", "Friend request"), m.rows(Tab.REQUESTS).map { it.label })
        assertTrue(m.rows(Tab.REQUESTS).all { it.actName == null })
    }

    @Test fun acceptAndDeclineOnARequestDeclineAskedFirst() {
        val m = model()
        val r = m.rows(Tab.REQUESTS)[0]
        assertEquals(listOf(Act.ACCEPT, Act.DECLINE), m.actions(r))
        assertEquals(listOf(Act.ACCEPT, Act.DECLINE), m.menu(r))
        assertEquals(Act.ACCEPT, m.primary(r))
        assertFalse(Act.WHISPER in m.actions(r))
        assertTrue(Act.DECLINE.confirm); assertFalse(Act.ACCEPT.confirm)
    }

    @Test fun theRightColumnPerTapOnlyAfterThatRowsPick() {
        val m = model()
        val (a, b) = m.rows(Tab.REQUESTS)
        assertEquals(Tap("spick", 0), m.selectTap(a))
        assertNull("no pick yet: no act", m.actionTap(a, Act.ACCEPT, 1_000L))
        pick(m, 7)
        assertEquals(Tap("sact", 26), m.actionTap(a, Act.ACCEPT, 2_000L))
        assertEquals(Tap("sact", 31), m.actionTap(a, Act.DECLINE, 2_000L))
        assertNull("the pick names the OTHER request", m.actionTap(b, Act.ACCEPT, 2_000L))
        assertNull("a stale pick", m.actionTap(a, Act.DECLINE, 1_000L + SocialModel.PICK_MS_HARD))
    }

    @Test fun acceptOnlyFromTheRequestsList() {
        val m = model()
        m.apply(doc("allies", JSONObject().put("on", true).put("ready", true).put("list", JSONArray()
            .put(JSONObject().put("n", "Brannoc-Stormrage").put("on", true).put("slot", 0)))), 0L)
        val ally = m.rows(Tab.ALLIES)[0]
        pick(m, 7, k = "allies")
        assertFalse(Act.ACCEPT in m.actions(ally))
        assertNull(m.actionTap(ally, Act.ACCEPT, 2_000L))
        // a pick from the allies list never matches a request row
        assertNull(m.actionTap(m.rows(Tab.REQUESTS)[0], Act.ACCEPT, 2_000L))
    }

    @Test fun theViewTapOpensTheSubView() {
        val m = model(view = "friends")
        assertEquals(Tap("sact", 24), m.tabTap(Tab.REQUESTS))
        assertTrue(m.hasRequests)
    }

    @Test fun anOlderAddonShowsNoButtons() {
        val old = JSONObject().put("vfriends", 28).put("invite", 0)
        val m = model(codes = old, withRequests = false)
        assertFalse(m.hasRequests)
        assertNull(m.tabTap(Tab.REQUESTS))
        // even a stray row without the codes offers nothing
        m.apply(doc("requests", JSONObject().put("n", 1).put("list", JSONArray().put(JSONObject().put("rk", 1).put("slot", 0)))), 0L)
        val r = m.rows(Tab.REQUESTS)[0]
        assertTrue(m.actions(r).isEmpty())
        assertNull(m.actionTap(r, Act.ACCEPT, 1_000L))
    }

    @Test fun badgeCount() {
        assertEquals(2, model().requestCount)
        // before the requests list arrives: the friends document's count (any add-on since so2)
        assertEquals(2, model(withRequests = false).requestCount)
        val m = SocialModel()
        assertEquals(0, m.requestCount)
    }

    @Test fun theWordsHaveEsAndFr() {
        val es = JSONObject(java.io.File(i18nDir(), "es.json").readText()); val fr = JSONObject(java.io.File(i18nDir(), "fr.json").readText())
        for (w in listOf("Recent Allies", "Friend Requests", "Friend request", "In-game friend request", "Battle.net friend request", "No friend requests", "No recent allies",
                "Decline this friend request?", "Today", "1 day ago", "Activity", "Last met", "Pinned", "Accept", "Decline", "Loading")) {
            assertTrue("es: $w", es.getJSONObject("plain").has(w)); assertTrue("fr: $w", fr.getJSONObject("plain").has(w))
        }
        for (t in listOf("Requests (%s)", "%s days ago")) {
            assertTrue("es: $t", es.getJSONObject("templates").has(t)); assertTrue("fr: $t", fr.getJSONObject("templates").has(t))
        }
        for (f in listOf("es.json", "fr.json"))
            assertFalse("CRLF kept: $f", java.io.File(i18nDir(), f).readText().replace("\r\n", "").contains("\n"))
    }

    private fun i18nDir(): java.io.File {
        var d: java.io.File? = java.io.File("").absoluteFile
        while (d != null) {
            val f = java.io.File(d, "companion/app/src/main/assets/companion/i18n")
            if (f.isDirectory) return f
            d = d.parentFile
        }
        error("i18n dir not found")
    }
}

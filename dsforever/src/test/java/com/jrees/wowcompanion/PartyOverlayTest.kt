package com.jrees.wowcompanion

import com.jrees.wowcompanion.SinglePlayLayout.Box
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * THE APP'S PARTY OVERLAY IN SINGLE SCREEN MODE (the user's picks, 2026-12-07: "The overlay draws them", "Show where uncovered"): the
 * pure half - the Hub's "pfgeo" layout word (hub96: rects only, never a value), when the overlay stands, its windows, which rows a pod
 * covers, the pick; and the wiring (Home's party dock gives way, a pod only pauses Party mode on both sides).
 */
class PartyOverlayTest {
    private fun file(rel: String): String = listOf(File(rel), File("../$rel"), File("../../$rel")).first { it.isFile }.readText()
    private fun src(name: String) = file("companion/app/src/main/java/com/jrees/wowcompanion/$name")
    private fun addon(path: String) = file("companion/app/src/main/assets/companion/addons/$path")

    private fun box(x: Int, y: Int, w: Int, h: Int) = JSONObject().put("x", x).put("y", y).put("w", w).put("h", h)
    /** the Hub's rows split round the swirl: party1 left of the middle, party2 right of it (hub85), 64 px apart in rows */
    private fun row(u: String, x: Int, y: Int) = JSONObject().put("u", u).put("f", box(x, y, 300, 47))
        .put("hp", box(x + 76, y + 20, 194, 18)).put("mp", box(x + 76, y + 40, 194, 7))
    private fun doc(on: Boolean = true, tg: String? = "party2") = JSONObject().put("type", "pfgeo").put("v", "hub96").apply {
        if (on) put("on", 1).put("W", 1920).put("H", 1080).put("r", JSONArray().put(row("party1", 596, 950)).put(row("party2", 1024, 950)))
        if (tg != null) put("tg", tg)
    }
    private fun party(on: Boolean, box: Int? = 2, aside: String? = null): PartyModel.Party {
        val m = listOf("player", "party1", "party2").mapIndexed { i, u ->
            PartyModel.Member(u, i, "M$i", "WARRIOR", null, "NONE", false, false, "RAGE", 20, null)
        }
        return PartyModel.Party("m225", 1, on, aside, if (on) box else null, false, true, "bound", m)
    }

    @Test fun theLayoutWord() {
        val g = PartyOverlay.parse(doc())!!
        assertTrue(g.on)
        assertEquals(listOf("party1", "party2"), g.rows.map { it.unit })
        assertEquals(Box(596, 950, 896, 997), g.rows[0].f)
        assertEquals(Box(672, 970, 866, 988), g.rows[0].hp)
        assertEquals(Box(672, 990, 866, 997), g.rows[0].mp)
        assertEquals("party2", g.tg)
        assertEquals(1, g.rows[0].index)
        assertNull("not one", PartyOverlay.parse(JSONObject().put("type", "mirror")))
        val off = PartyOverlay.parse(doc(on = false, tg = null))!!
        assertFalse("the bare word takes the overlay back", off.on)
        assertTrue(off.rows.isEmpty())
        // a row without its bars, or not a party unit: dropped (never a guess)
        val bad = JSONObject(doc().toString()).apply {
            put("r", JSONArray().put(JSONObject().put("u", "party1").put("f", box(1, 1, 10, 10))).put(row("player", 0, 0)))
        }
        assertFalse(PartyOverlay.parse(bad)!!.on)
    }

    @Test fun itStandsOnlyWithPartyModeOn() {
        val g = PartyOverlay.parse(doc())!!
        assertTrue(PartyOverlay.active(g, party(true)))
        assertTrue("paused under a pod (aside): still drawn", PartyOverlay.active(g, party(true, aside = "room")))
        assertFalse(PartyOverlay.active(g, party(false)))
        assertFalse(PartyOverlay.active(g, null))
        assertFalse(PartyOverlay.active(PartyOverlay.parse(doc(on = false)), party(true)))
        assertFalse(PartyOverlay.active(null, party(true)))
    }

    @Test fun thePick() {
        assertEquals("box 2 = the second entry (you first)", "party1", PartyOverlay.pickUnit(party(true, box = 2)))
        assertEquals("party2", PartyOverlay.pickUnit(party(true, box = 3)))
        assertNull("Party mode off: no pick", PartyOverlay.pickUnit(party(false)))
    }

    @Test fun theWindowsOnTheScreen() {
        val g = PartyOverlay.parse(doc())!!
        assertEquals("1080 lines: as sent", g.rows, PartyOverlay.onScreen(g, 1920, 1080))
        val big = PartyOverlay.onScreen(g, 2880, 1620)
        assertEquals("scaled by height", Box(894, 1425, 1344, 1496), big[0].f)
        val r = g.rows[0]
        val w = PartyOverlay.window(r)
        assertTrue("the whole frame in it", w.l <= r.f.l && w.t <= r.f.t && w.r >= r.f.r && w.b >= r.f.b)
        assertTrue("the ring outside the bars in it", w.t <= r.bars.t - PartyOverlay.RING_OUT && w.b >= r.bars.b + PartyOverlay.RING_OUT)
        assertTrue("the chevron's room right of the HP bar", w.r >= r.hp.r + PartyOverlay.CHEV_DX + PartyOverlay.CHEV_W)
        assertTrue("a small window (under 0.02 MP)", w.area < 20_000)
    }

    /** "Show where uncovered": the rows a pod's frame / card or the DS menu's band (the ring of rooms) cover hide, the rest stay */
    @Test fun whatAPodCovers() {
        val rows = PartyOverlay.parse(doc())!!.rows
        fun cov(p: Room?) = rows.map { PartyOverlay.covered(it, p, 1920, 1080) }
        assertEquals("no pod: every row", listOf(false, false), cov(null))
        assertEquals("Quests: the ring of rooms in the band covers both", listOf(true, true), cov(Room.QUESTS))
        assertEquals("the Map: the same", listOf(true, true), cov(Room.MAP))
        // Bags reaches the band (the ring out, the swirl hub alone): the hub covers the right row's glyph slot, the left row stays
        assertTrue(SinglePod.overBand(Room.BAGS))
        assertEquals("Bags: the left row uncovered, the right one under the swirl hub", listOf(false, true), cov(Room.BAGS))
    }

    @Test fun thePodHoldersMatchPadMap() {
        val pm = addon("WowCompanionSpells/PadMap.lua")
        assertTrue(pm.contains("PM.POD_HOLDERS = { [\"pad:quests\"] = true, [\"pad:map\"] = true, map = true, bags = true }"))
        assertEquals(setOf("pad:quests", "pad:map", "map", "bags"), PartyOverlay.POD_HOLDERS)
        assertTrue(pm.contains("local PV = \"m225\""))
    }

    @Test fun theHubSendsLayoutOnly() {
        val hub = addon("WowCompanionHub/Hub.lua")
        assertTrue(hub.contains("local HV = \"hub96\""))
        assertTrue(hub.contains("return { type = \"pfgeo\", v = HV, on = 1, W = math.floor(W + 0.5), H = math.floor(H + 0.5), r = rows, tg = tg }"))
        assertTrue(hub.contains("rows[#rows + 1] = { u = f.unit, f = fr, hp = hp, mp = mp }"))
        val geo = hub.substringAfter("function PF.geoDoc(pm)").substringBefore("function PF.geoKey(d)")
        for (bad in listOf("UnitHealth", "UnitPower", "GetValue", "GetMinMaxValues")) assertFalse("no $bad in the layout word", geo.contains(bad))
        assertTrue("the Hub's own ring / glyph / chevron off while the overlay is on", hub.contains("local own = not PF.ovl"))
    }

    @Test fun theHostWiring() {
        val host = src("CompanionHost.kt")
        assertTrue("Home's party dock gives way", host.contains("val hide = if (pfOn) hide0 + SinglePlayLayout.Piece.PARTY else hide0"))
        assertTrue("a pod only pauses Party mode", host.contains("if (r != Room.HOME && room == Room.HOME) { if (podDocks(r)) partyPauseForPod(r) else partyLeaveHome(\"room \$r\") }"))
        assertTrue("a pod holder never taps off", host.contains("if (podDocks(room) && holder in PartyOverlay.POD_HOLDERS) return"))
        assertTrue(host.contains("\"pfgeo\" -> if (current) { PartyOverlay.Live.onDoc(msg)"))
        assertTrue("a row's tap / hold = Home's plate handlers", host.contains("pf.onTap = { i -> homeView.onPartyCell?.invoke(i) }"))
        assertTrue("current only", DocMemory.SKIP.contains("pfgeo"))
        val ov = src("PartyOverlay.kt")
        assertTrue("the bars never drawn over", ov.contains("c.clipOutRect(r.hp.l.toFloat()") && ov.contains("c.clipOutRect(r.mp.l.toFloat()"))
    }
}

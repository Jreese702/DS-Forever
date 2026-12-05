package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * THE APP DRAWS BOTH HALVES, THE PLAN, THE HAND-OFF AND THE LAB (feat/app-wings). Pure:
 *  - WingsPlan.parse: the add-on's "wingsplan" document (ActionBar nbar45 NB.planSend) - its pieces, the HUD block, k clamped, a broken
 *    piece left out, a document without the diamonds refused; the fallback (no plan yet) on the floor either side of the middle;
 *  - WingsHandoff: the wish (App chosen, Top screen live, two screens, the layer), who draws (the add-on's `aw` word and a sliding plan),
 *    and the sends (once a RESEND_MS gap, TRIES at most, the lease renewed);
 *  - the page-4 cells (code 33 and the value column) and the padmap's `aw`;
 *  - WingsLab's "wings top" part (tools/stutter_report.py's parser reads exactly this).
 */
class WingsPlanTest {
    private val doc = """{"type":"wingsplan","v":"nbar45","W":1920,"H":1080,"sl":1,"k":0.9,"s":1.575,"hud":[960,921,280,62],
        "p":{"dp":[610.4,921,246.8,168],"fa":[1309.6,921,246.8,168],"pl":[430.6,869.3,73.2,58.2],"pr":[1489.4,869.3,73.2,58.2],
        "zl":[430.6,925.7,30.5,30.5],"zr":[1489.4,925.7,30.5,30.5]}}"""

    @Test fun parsesTheDocument() {
        val p = WingsPlan.parse(JSONObject(doc))
        assertNotNull(p); p!!
        assertEquals(1920.0, p.w, 0.0); assertEquals(1080.0, p.h, 0.0)
        assertTrue(p.slide); assertEquals(0.9, p.k, 1e-12); assertEquals(1.575, p.s, 1e-12); assertEquals("nbar45", p.v)
        assertFalse(p.fallback)
        assertEquals(6, p.pieces.size)
        assertEquals(WingsPlan.Box(610.4, 921.0, 246.8, 168.0), p.pieces[WingsPlan.Piece.DPAD])
        assertEquals(WingsPlan.Box(960.0, 921.0, 280.0, 62.0), p.hud)
        // the centre on another top screen size: scaled
        val c = p.centreOn(WingsPlan.Piece.FACE, 960.0, 540.0)!!
        assertEquals(654.8, c[0], 1e-9); assertEquals(460.5, c[1], 1e-9)
    }

    @Test fun refusesAndClamps() {
        assertNull(WingsPlan.parse(null))
        assertNull(WingsPlan.parse(JSONObject(doc).put("type", "padmap")))
        assertNull(WingsPlan.parse(JSONObject(doc).put("W", 50)))
        assertNull(WingsPlan.parse(JSONObject(doc).also { it.getJSONObject("p").remove("fa") }))
        assertNull(WingsPlan.parse(JSONObject(doc).also { it.remove("p") }))
        assertEquals(0.5, WingsPlan.parse(JSONObject(doc).put("k", 0.1))!!.k, 0.0)
        assertEquals(1.0, WingsPlan.parse(JSONObject(doc).put("k", 3))!!.k, 0.0)
        assertEquals(1.0, WingsPlan.parse(JSONObject(doc).put("k", -1))!!.k, 0.0)
        assertFalse("sl 0 = a fade / glide: the add-on's", WingsPlan.parse(JSONObject(doc).put("sl", 0))!!.slide)
        assertTrue("no sl = slide", WingsPlan.parse(JSONObject(doc).also { it.remove("sl") })!!.slide)
        // a broken piece is left out, the rest kept
        val bad = WingsPlan.parse(JSONObject(doc).also { it.getJSONObject("p").put("zl", org.json.JSONArray("[1,2,0,4]")) })!!
        assertNull(bad.pieces[WingsPlan.Piece.CHIP_L]); assertEquals(5, bad.pieces.size)
        assertNull(WingsPlan.parse(JSONObject(doc).also { it.remove("hud") })!!.hud)
    }

    @Test fun sameSpots() {
        val a = WingsPlan.parse(JSONObject(doc))!!
        val b = WingsPlan.parse(JSONObject(doc).put("v", "x"))!!
        assertTrue(a.sameSpots(b))
        val moved = WingsPlan.parse(JSONObject(doc).also { it.getJSONObject("p").put("dp", org.json.JSONArray("[640,921,246.8,168]")) })!!
        assertFalse(a.sameSpots(moved))
        assertFalse(a.sameSpots(null))
        assertFalse(a.sameSpots(WingsPlan.parse(JSONObject(doc).put("k", 0.8))))
    }

    @Test fun theFallback() {
        val f = WingsPlan.fallback()
        assertTrue(f.fallback); assertTrue(f.slide); assertEquals(1.0, f.k, 0.0)
        assertEquals(6, f.pieces.size)
        val dp = f.pieces[WingsPlan.Piece.DPAD]!!; val fa = f.pieces[WingsPlan.Piece.FACE]!!
        assertEquals(960.0 - WingsPlan.FALLBACK_DX, dp.cx, 1e-9); assertEquals(960.0 + WingsPlan.FALLBACK_DX, fa.cx, 1e-9)
        // on the floor: its lowest reach (72 units under the centre) 16 px over the bottom edge
        assertEquals(1080.0 - 16.0 - 72.0 * 1.75, dp.cy, 1e-9)
        assertEquals(141.0 * 1.75, dp.w, 1e-9); assertEquals(96.0 * 1.75, dp.h, 1e-9)
        // ActionBar NB.outerGeo's column: x 102.75, the plate +29.52 up, the chip under it; outward on each side
        val g = WingsPlan.outer()
        assertEquals(102.75, g[0], 1e-9)
        assertEquals(48.0 - 46.5 * 31.0 / 39.0 / 2.0, g[1], 1e-9)
        val pl = f.pieces[WingsPlan.Piece.PLATE_L]!!; val pr = f.pieces[WingsPlan.Piece.PLATE_R]!!
        assertEquals(dp.cx - 102.75 * 1.75, pl.cx, 1e-9); assertEquals(fa.cx + 102.75 * 1.75, pr.cx, 1e-9)
        assertTrue("the plate above the chip", f.pieces[WingsPlan.Piece.CHIP_L]!!.cy > pl.cy)
        // a 720-line top screen: the same shape scaled
        val small = WingsPlan.fallback(1280.0, 720.0)
        assertEquals(640.0 - WingsPlan.FALLBACK_DX * 720.0 / 1080.0, small.pieces[WingsPlan.Piece.DPAD]!!.cx, 1e-9)
    }

    @Test fun theWish() {
        val app = WingsHandoff.By.APP
        assertTrue(WingsHandoff.want(app, live = true, single = false, swap = false, layerOk = true))
        assertFalse("Game add-on chosen", WingsHandoff.want(WingsHandoff.By.ADDON, true, false, false, true))
        assertFalse("not Top screen live", WingsHandoff.want(app, false, false, false, true))
        assertFalse("single screen mode", WingsHandoff.want(app, true, true, false, true))
        assertFalse("Swap screens", WingsHandoff.want(app, true, false, true, true))
        assertFalse("no layer (the fallback: the add-on's Wings)", WingsHandoff.want(app, true, false, false, false))
        assertEquals(listOf("App", "Game add-on"), WingsHandoff.WORDS)
    }

    @Test fun whoDraws() {
        val plan = WingsPlan.parse(JSONObject(doc))!!
        assertTrue(WingsHandoff.draws(true, true, plan))
        assertTrue("no plan yet: the fallback slides", WingsHandoff.draws(true, true, null))
        assertFalse("the add-on has not stepped back", WingsHandoff.draws(true, false, plan))
        assertFalse("an older add-on (no aw)", WingsHandoff.draws(true, null, plan))
        assertFalse("not wanted", WingsHandoff.draws(false, true, plan))
        assertFalse("the add-on fades / glides", WingsHandoff.draws(true, true, WingsPlan.parse(JSONObject(doc).put("sl", 0))))
    }

    @Test fun theSends() {
        val R = WingsHandoff.RESEND_MS
        assertEquals("an add-on without aw: nothing ever sent", WingsHandoff.Act.Wait, WingsHandoff.decide(true, null, null, 0, null))
        assertEquals(WingsHandoff.Act.Send(true), WingsHandoff.decide(true, false, null, 0, null))
        assertEquals(WingsHandoff.Act.Wait, WingsHandoff.decide(true, false, R - 1, 1, null))
        assertEquals(WingsHandoff.Act.Send(true), WingsHandoff.decide(true, false, R, 1, null))
        assertEquals("TRIES at most", WingsHandoff.Act.Wait, WingsHandoff.decide(true, false, R, WingsHandoff.TRIES, null))
        assertEquals(WingsHandoff.Act.Send(false), WingsHandoff.decide(false, true, null, 0, null))
        assertEquals(WingsHandoff.Act.Matched, WingsHandoff.decide(false, false, null, 0, null))
        assertEquals(WingsHandoff.Act.Matched, WingsHandoff.decide(true, true, R, 0, 1_000L))
        assertEquals("the lease renewed", WingsHandoff.Act.Send(true), WingsHandoff.decide(true, true, R, 0, WingsHandoff.RENEW_MS))
        assertEquals("never twice inside RESEND_MS", WingsHandoff.Act.Matched, WingsHandoff.decide(true, true, R - 1, 0, WingsHandoff.RENEW_MS))
        assertTrue("renewed well inside the add-on's 900 s lease", WingsHandoff.RENEW_MS < 900_000L - 60_000L)
    }

    @Test fun theCellsAndTheWord() {
        val on = PadMapModel.appWingsCells(true)
        assertEquals(listOf(39, 38, 0, 33, 1), on.map { it.second })
        assertTrue(on.all { it.first == PadMapModel.ROW_PADTAB })
        assertEquals(listOf(39, 38, 0, 33, 0), PadMapModel.appWingsCells(false).map { it.second })
        assertEquals(33..33, PadMapModel.PAGE4_CODES["app wings"])
        val all = PadMapModel.PAGE4_CODES.values.flatMap { it.toList() }
        assertEquals("page-4 codes apart", all.size, all.toSet().size)
        val d = PadMapModel.parse(JSONObject("""{"type":"padmap","m":{"dpad":{"on":true,"aw":1}}}"""))?.dpad
        assertEquals(true, d!!.aw)
        assertEquals(false, PadMapModel.parse(JSONObject("""{"type":"padmap","m":{"dpad":{"on":true,"aw":0}}}"""))?.dpad?.aw)
        assertNull(PadMapModel.parse(JSONObject("""{"type":"padmap","m":{"dpad":{"on":true}}}"""))?.dpad?.aw)
        assertTrue("a replayed plan counts", DocMemory.keeps(WingsPlan.TYPE))
    }

    @Test fun theLabPart() {
        val l = WingsLab.Lab(frames = 41, drawNs = 12_340_000L, maxNs = 910_000L, upMs = 1840L, shows = 1)
        assertEquals("wings top 41 frames, draw 12.3 ms max 0.91 ms, up 1840 ms, shows 1", WingsLab.part(l))
        // tools/stutter_report.py's pattern
        assertTrue(Regex("""wings top (\d+) frames, draw ([\d.]+) ms max ([\d.]+) ms, up (\d+) ms, shows (\d+)""").matches(WingsLab.part(l)))
    }
}

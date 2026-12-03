package com.jrees.wowcompanion

import com.jrees.wowcompanion.SmartPresets.Device
import com.jrees.wowcompanion.SmartPresets.Place
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * SMART GRAPHICS' MENU, the app's pure half (feat/fsg-presets; the user, 2026-12-02: "I want smart graphics to just have 2 options. Open
 * world / City. under those options I want some presets"): the add-on's "fsg" document read (the place kind, the presets it holds, the
 * place's own render scale), the fourth page's codes 29-32 and their taps (apart from every other page-4 code; the four-digit presets),
 * the tile's lines (hidden without the add-on), the presets sent only when the add-on holds other ones. fix/fsg-six-steps: Measure this
 * spot is gone (no line, no code sent, no file).
 */
class SmartGraphicsMenuTest {
    private val sent = ArrayList<Pair<List<Pair<String, Int>>, String>>()

    // feat/city-cpu: the two-row menu is the Duo's now (the Thor has one row: CityCpuTest), so these run on the Duo's table
    @Before fun wire() {
        SmartGraphicsMenu.device = { Device.DUO }
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(false, 2, 0) }
    }

    @After fun forget() { SmartGraphicsMenu.reset(); SmartPresets.reset() }

    private fun j(s: String) = JSONObject(s)

    @Test fun theDocument() {
        val d = SmartGraphicsMenu.parse(j("""{"type":"fsg","v":"hub91","i":1,"on":1,"t":45,"f":70,"fps":52,"rs":72,"cal":2,"pk":"city",
            "ot":30,"of":45,"ct":23,"cf":60,"prs":100,"a":{"op":"mode","ok":false,"why":"busy","n":4}}"""), 1000L)!!
        assertTrue(d.installed); assertTrue(d.on)
        assertEquals(45, d.target); assertEquals(70, d.floor); assertEquals(52, d.fps); assertEquals(72, d.scale)
        assertEquals(SmartGraphicsMenu.Cal.READY, d.cal); assertEquals("city", d.place)
        assertEquals(30 to 45, d.ow); assertEquals(23 to 60, d.city); assertEquals(100, d.placeScale)
        assertEquals(SmartGraphicsMenu.Ack("mode", false, "busy", 4), d.ack)
        assertNull("another document type", SmartGraphicsMenu.parse(j("""{"type":"mirror"}"""), 0L))
        val absent = SmartGraphicsMenu.parse(j("""{"type":"fsg","i":0,"fps":30}"""), 0L)!!
        assertFalse(absent.installed); assertEquals(30, absent.fps); assertNull(absent.scale); assertNull(absent.ow); assertNull(absent.placeScale)
        val wild = SmartGraphicsMenu.parse(j("""{"type":"fsg","i":1,"t":999,"f":5,"ot":30}"""), 0L)!!
        assertEquals(240, wild.target); assertEquals(33, wild.floor); assertNull("half a pair is none", wild.ow)
    }

    @Test fun theFourthPagesCodes() {
        assertEquals(29..32, PadMapModel.PAGE4_CODES["smart graphics"])
        val all = PadMapModel.PAGE4_CODES.values.flatMap { it.toList() }
        assertEquals("no page-4 code used twice", all.size, all.toSet().size)
        assertTrue(all.all { it in 0..39 })
        val p = PadMapModel.ROW_PADTAB
        assertEquals(PadMapModel.page4(29) + (p to 1), PadMapModel.fsgModeCells(true))
        assertEquals(PadMapModel.page4(30) + listOf(p to 2, p to 16 + 13, p to 3, p to 16 + 12), PadMapModel.fsgPresetCells(30, 45, 60))
        assertEquals(PadMapModel.page4(31) + listOf(p to 1, p to 16 + 14, p to 2, p to 16 + 13), PadMapModel.fsgPresetCells(31, 30, 45))
        assertNull(PadMapModel.fsgPresetCells(29, 45, 60)); assertNull(PadMapModel.fsgPresetCells(30, 256, 60)); assertNull(PadMapModel.fsgPresetCells(31, 45, -1))
        for (t in 20..240) for (f in 33..100) {
            val cols = PadMapModel.fsgPresetCells(30, t, f)!!.map { it.second }
            assertTrue("never one column twice in a row ($t $f)", cols.zipWithNext().none { (a, b) -> a == b })
            // the add-on's reading: four base-16 digits, target * 256 + floor
            val v = cols.drop(4).foldIndexed(0) { i, acc, c -> acc * 16 + c - (if (i % 2 == 0) 0 else 16) }
            assertEquals(t, v / 256); assertEquals(f, v % 256)
        }
        val both = PadMapModel.fsgPresetsCells(60, 33, 45, 33)!!
        assertEquals(PadMapModel.fsgPresetCells(30, 60, 33)!! + PadMapModel.fsgPresetCells(31, 45, 33)!!, both)
        assertTrue("the two halves never put one column twice in a row", both.map { it.second }.zipWithNext().none { (a, b) -> a == b })
        // fix/fsg-six-steps: 32 (Measure this spot) stays reserved - Book b96 still routes it to the Hub - but the app sends none
        assertEquals(32, PadMapModel.P4_FSG_MEASURE)
    }

    @Test fun theTilesLines() {
        val none = PerformanceTileModel.State()
        assertFalse("no add-on: no tile", PerformanceTileModel.slots(none).any { it.id == PerformanceTileModel.SG })
        val d = SmartGraphicsMenu.parse(j("""{"type":"fsg","i":1,"on":1,"t":45,"f":70,"fps":52,"rs":72}"""), 0L)!!
        val f = SmartGraphicsMenu.Frames(false, 2, 0)
        val g = PerformanceTileModel.Sg(d, live = true, frames = f, ow = SmartGraphicsMenu.row(Place.OPEN_WORLD, f, Device.DUO),
            city = SmartGraphicsMenu.row(Place.CITY, f, Device.DUO), owStep = 0, cityStep = 4)
        val rel = PerformanceTileModel.State(sg = g)
        assertEquals(PerformanceTileModel.SG, PerformanceTileModel.slots(rel).last().id)
        val lines = PerformanceTileModel.lines(PerformanceTileModel.SG, rel)
        assertEquals(listOf(PerformanceTileModel.L_SG_MODE, PerformanceTileModel.L_SG_OW, PerformanceTileModel.L_SG_CITY), lines.map { it.key })
        assertEquals(0, lines[0].chosen)
        val ow = lines[1]
        assertEquals(listOf("33 fps\nmin 33%", "28 fps\nmin 50%", "26 fps\nmin 60%", "23 fps\nmin 75%", "22 fps\nmin 90%", "21 fps\nmin 100%"), ow.words)
        assertEquals(0, ow.chosen); assertEquals("Performance", ow.value); assertEquals("Open world", ow.label)
        assertEquals(4, lines[2].chosen); assertEquals("Quality", lines[2].value)
        val native = PerformanceTileModel.lines(PerformanceTileModel.SG, rel.copy(sg = g.copy(cityStep = 5)))
        assertEquals(5, native[2].chosen); assertEquals("Native", native[2].value); assertEquals("20 fps\nmin 100%", native[2].words[5])
        assertEquals("Performance", PerformanceTileModel.value(PerformanceTileModel.SG, rel))
        assertEquals(listOf("Frame generation off", "Now: 52 fps", "render 72 %"), PerformanceTileModel.statusParts(PerformanceTileModel.SG, rel))
        // fix/fsg-six-steps: no Measure line, even in a test build's band (the switch, the two rows only)
        val offDoc = SmartGraphicsMenu.parse(j("""{"type":"fsg","i":1,"on":0}"""), 0L)!!
        val run = rel.copy(sg = g.copy(doc = offDoc, modeOn = offDoc.on))
        assertEquals(listOf(PerformanceTileModel.L_SG_MODE, PerformanceTileModel.L_SG_OW, PerformanceTileModel.L_SG_CITY),
            PerformanceTileModel.lines(PerformanceTileModel.SG, run).map { it.key })
        // frame generation on: its line; a frame limit holding steps down: said
        val fg = SmartGraphicsMenu.Frames(true, 2, 30)
        val gen = rel.copy(sg = g.copy(frames = fg, ow = SmartGraphicsMenu.row(Place.OPEN_WORLD, fg, Device.DUO), limited = true))
        assertEquals(listOf("Frame generation on: the game draws half", "Frame limit 30", "Now: 52 fps", "render 72 %"),
            PerformanceTileModel.statusParts(PerformanceTileModel.SG, gen))
        // no live game: Smart graphics On / Off off; the steps can still be picked (kept, sent later)
        val dead = rel.copy(sg = g.copy(live = false))
        val dl = PerformanceTileModel.lines(PerformanceTileModel.SG, dead)
        assertEquals(setOf(0, 1), dl[0].off); assertTrue(dl[1].off.isEmpty()); assertTrue(dl[2].off.isEmpty()); assertEquals(3, dl.size)
        assertEquals(listOf(PerformanceTileModel.SG_OFFLINE, "Frame generation off"), PerformanceTileModel.statusParts(PerformanceTileModel.SG, dead))
        assertTrue(PerformanceTileModel.dimmed(PerformanceTileModel.SG, run))
    }

    @Test fun theBandFitsItsSteps() {
        val f = SmartGraphicsMenu.Frames(false, 2, 0)
        val s = PerformanceTileModel.State(sg = PerformanceTileModel.Sg(SmartGraphicsMenu.parse(j("""{"type":"fsg","i":1,"on":1}"""), 0L), live = true,
            frames = f))
        val lines = PerformanceTileModel.lines(PerformanceTileModel.SG, s)
        val b = PerformanceTileModel.band(GameUiTiles.MARGIN, 0f, 1240f - 2f * GameUiTiles.MARGIN, lines)
        val ow = b.lines.first { it.key == PerformanceTileModel.L_SG_OW }
        assertEquals(6, ow.buttons.size)
        assertTrue("a step's plate holds \"60 fps / min 33%\" (${ow.buttons[0].w})", ow.buttons.all { it.w >= 160f })
        assertTrue("the rows under the picture", ow.label!!.t >= b.picture.b)
        assertTrue("Smart graphics beside the picture", b.lines.first { it.key == PerformanceTileModel.L_SG_MODE }.label!!.l > b.picture.r)
        assertTrue("the status line at the foot", b.status.t >= b.lines.maxOf { it.buttons.maxOf { x -> x.b } })
    }

    @Test fun thePresetsGoOnlyWhenTheAddOnHoldsOthers() {
        SmartGraphicsMenu.send = { c, w -> sent += c to w; true }
        // the Duo, generation off, Balanced both: Open world 26 / 60 (measured 2026-12-03), City 20 / 50 (the minimum target)
        assertFalse("no document: nothing", SmartGraphicsMenu.sync("test", now = 1000L))
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"on":1}"""), 1000L)
        assertEquals("the add-on holds none: sent at once", PadMapModel.fsgPresetsCells(26, 60, 20, 50), sent.single().first)
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"on":1}"""), 3000L)
        assertEquals("the same pair again within 10 s: not sent", 1, sent.size)
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"on":1}"""), 1000L + SmartGraphicsMenu.RESYNC_MS + 1)
        assertEquals("still not taken 10 s on: sent again", 2, sent.size)
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"on":1,"ot":35,"of":50,"ct":30,"cf":50}"""), 20_000L)
        assertEquals("held: nothing", 2, sent.size)
        // a pick: kept and sent at once
        assertTrue(SmartGraphicsMenu.pick(Place.CITY, 0, 20_100L))
        assertEquals(0, SmartPresets.chosen(Place.CITY))
        assertEquals(PadMapModel.fsgPresetsCells(26, 60, 20, 33), sent.last().first)
        // frame generation on (x2): the targets halve, the floors are the generation-on table's
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(true, 2, 0) }
        assertTrue(SmartGraphicsMenu.sync("frame generation", force = true, now = 20_200L))
        assertEquals(PadMapModel.fsgPresetsCells(34, 60, 20, 50), sent.last().first)
        // not installed: nothing
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":0}"""), 30_000L)
        assertFalse(SmartGraphicsMenu.sync("x", force = true, now = 30_000L))
        // stale: nothing
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1}"""), 40_000L)
        val n = sent.size
        assertFalse(SmartGraphicsMenu.sync("x", force = true, now = 40_000L + SmartGraphicsMenu.STALE_MS + 1))
        assertEquals(n, sent.size)
        // an older Smart Graphics refused a pair ("old"): not again by itself, only on the player's next pick
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"a":{"op":"ow","ok":false,"why":"old","n":9}}"""), 60_000L)
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"a":{"op":"ow","ok":false,"why":"old","n":9}}"""), 80_000L)
        val m = sent.size
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"a":{"op":"ow","ok":false,"why":"old","n":9}}"""), 100_000L)
        assertEquals(m, sent.size)
        assertTrue(SmartGraphicsMenu.pick(Place.OPEN_WORLD, 1, 100_100L))
        SmartGraphicsMenu.send = null
        assertFalse("no host: not sent", SmartGraphicsMenu.setMode(true))
    }

    @Test fun smartModeOnTheFrameLimitCapsNothing() {
        SmartGraphicsMenu.send = { c, w -> sent += c to w; true }
        // smart mode off, a 30 limit: the Duo's Balanced Open world 26, City 20; the band says the limit holds steps down
        val off = SmartGraphicsMenu.Frames(false, 2, 30, smart = false)
        assertEquals(26, SmartGraphicsMenu.row(Place.OPEN_WORLD, off, Device.DUO)[2].shown)
        assertTrue(SmartGraphicsMenu.limited(off, Device.DUO))
        // smart mode on, the same limit: the table's own steps, no "Frame limit" note
        val on = off.copy(smart = true)
        assertEquals(listOf(33, 28, 26, 23, 22, 21), SmartGraphicsMenu.row(Place.OPEN_WORLD, on, Device.DUO).map { it.shown })
        assertEquals(SmartGraphicsMenu.row(Place.CITY, on.copy(limit = 0), Device.DUO), SmartGraphicsMenu.row(Place.CITY, on, Device.DUO))
        assertFalse(SmartGraphicsMenu.limited(on, Device.DUO))
        // the live frames follow the add-on's document: on -> smart, off -> not (no document: not)
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.framesNow() }
        assertFalse(SmartGraphicsMenu.framesNow().smart)
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"on":0}"""), 1000L)
        assertFalse(SmartGraphicsMenu.framesNow().smart)
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"on":1}"""), 2000L)
        assertTrue(SmartGraphicsMenu.framesNow().smart)
        // the pairs sent with a limit in place: smart on = the uncapped table (the Duo's Balanced: 35 / 50 and 30 / 50)
        SmartGraphicsMenu.frames = { on }
        assertTrue(SmartGraphicsMenu.sync("smart", force = true, now = 3000L))
        assertEquals(PadMapModel.fsgPresetsCells(26, 60, 20, 50), sent.last().first)
        SmartGraphicsMenu.frames = { off }
        assertTrue(SmartGraphicsMenu.sync("smart off", force = true, now = 3100L))
        assertEquals(PadMapModel.fsgPresetsCells(26, 60, 20, 50), sent.last().first)
    }

    @Test fun refusalsShowAWhile() {
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"a":{"op":"mode","ok":false,"why":"combat","n":1}}"""), 1000L)
        assertEquals("Not in a fight", SmartGraphicsMenu.refusalNow(2000L))
        assertNull(SmartGraphicsMenu.refusalNow(1000L + SmartGraphicsMenu.ACK_MS + 1))
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"a":{"op":"mode","ok":false,"why":"combat","n":1}}"""), 20_000L)
        assertNull("the same answer again (the heartbeat): not new", SmartGraphicsMenu.refusalNow(20_500L))
        assertTrue(SmartGraphicsMenu.shown(1000L) { true })
    }
}

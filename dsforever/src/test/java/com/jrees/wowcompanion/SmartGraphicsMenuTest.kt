package com.jrees.wowcompanion

import com.jrees.wowcompanion.SmartPresets.Device
import com.jrees.wowcompanion.SmartPresets.Place
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * SMART GRAPHICS' MENU, the app's pure half (feat/fsg-presets; the user, 2026-12-02: "I want smart graphics to just have 2 options. Open
 * world / City. under those options I want some presets"): the add-on's "fsg" document read (the place kind, the presets it holds, the
 * measurement's step), the fourth page's codes 29-32 and their taps (apart from every other page-4 code; the four-digit presets), the
 * tile's lines (hidden without the add-on, Measure this spot only in test builds), the presets sent only when the add-on holds other
 * ones, and Measure this spot's file (numbers only).
 */
class SmartGraphicsMenuTest {
    private val sent = ArrayList<Pair<List<Pair<String, Int>>, String>>()

    // feat/city-cpu: the two-row menu is the Duo's now (the Thor has one row: CityCpuTest), so these run on the Duo's table
    @Before fun wire() {
        SmartGraphicsMenu.device = { Device.DUO }
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(false, 2, 0) }
        SmartGraphicsMenu.testOnly = { true }
    }

    @After fun forget() { SmartGraphicsMenu.reset(); SmartPresets.reset() }

    private fun j(s: String) = JSONObject(s)

    @Test fun theDocument() {
        val d = SmartGraphicsMenu.parse(j("""{"type":"fsg","v":"hub91","i":1,"on":1,"t":45,"f":70,"fps":52,"rs":72,"cal":2,"pk":"city",
            "ot":30,"of":45,"ct":23,"cf":60,"m":3,"mn":7,"a":{"op":"mode","ok":false,"why":"busy","n":4}}"""), 1000L)!!
        assertTrue(d.installed); assertTrue(d.on)
        assertEquals(45, d.target); assertEquals(70, d.floor); assertEquals(52, d.fps); assertEquals(72, d.scale)
        assertEquals(SmartGraphicsMenu.Cal.READY, d.cal); assertEquals("city", d.place)
        assertEquals(30 to 45, d.ow); assertEquals(23 to 60, d.city); assertEquals(3, d.measuring); assertEquals(7, d.measureOf)
        assertEquals(SmartGraphicsMenu.Ack("mode", false, "busy", 4), d.ack)
        assertNull("another document type", SmartGraphicsMenu.parse(j("""{"type":"mirror"}"""), 0L))
        val absent = SmartGraphicsMenu.parse(j("""{"type":"fsg","i":0,"fps":30}"""), 0L)!!
        assertFalse(absent.installed); assertEquals(30, absent.fps); assertNull(absent.scale); assertNull(absent.ow); assertEquals(0, absent.measuring)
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
        assertEquals(PadMapModel.page4(32) + (p to 2), PadMapModel.fsgMeasureCells(2))
        assertEquals(PadMapModel.page4(32) + (p to 0), PadMapModel.fsgMeasureCells(-1))
    }

    @Test fun theTilesLines() {
        val none = PerformanceTileModel.State()
        assertFalse("no add-on: no tile", PerformanceTileModel.slots(none).any { it.id == PerformanceTileModel.SG })
        val d = SmartGraphicsMenu.parse(j("""{"type":"fsg","i":1,"on":1,"t":45,"f":70,"fps":52,"rs":72}"""), 0L)!!
        val f = SmartGraphicsMenu.Frames(false, 2, 0)
        val g = PerformanceTileModel.Sg(d, live = true, test = false, frames = f, ow = SmartGraphicsMenu.row(Place.OPEN_WORLD, f, Device.DUO),
            city = SmartGraphicsMenu.row(Place.CITY, f, Device.DUO), owStep = 0, cityStep = 4)
        val rel = PerformanceTileModel.State(sg = g)
        assertEquals(PerformanceTileModel.SG, PerformanceTileModel.slots(rel).last().id)
        val lines = PerformanceTileModel.lines(PerformanceTileModel.SG, rel)
        assertEquals(listOf(PerformanceTileModel.L_SG_MODE, PerformanceTileModel.L_SG_OW, PerformanceTileModel.L_SG_CITY), lines.map { it.key })
        assertEquals(0, lines[0].chosen)
        val ow = lines[1]
        assertEquals(listOf("33 fps\nmin 33%", "32 fps\nmin 50%", "30 fps\nmin 60%", "28 fps\nmin 75%", "25 fps\nmin 90%", "25 fps\nmin 100%"), ow.words)
        assertEquals(0, ow.chosen); assertEquals("Performance", ow.value); assertEquals("Open world", ow.label)
        assertEquals(4, lines[2].chosen); assertEquals("Quality", lines[2].value)
        val native = PerformanceTileModel.lines(PerformanceTileModel.SG, rel.copy(sg = g.copy(cityStep = 5)))
        assertEquals(5, native[2].chosen); assertEquals("Native", native[2].value); assertEquals("20 fps\nmin 100%", native[2].words[5])
        assertEquals("Performance", PerformanceTileModel.value(PerformanceTileModel.SG, rel))
        assertEquals(listOf("Frame generation off", "Now: 52 fps", "render 72 %"), PerformanceTileModel.statusParts(PerformanceTileModel.SG, rel))
        // test builds: Measure this spot; Stop while it runs, the step in the muted line
        val test = rel.copy(sg = g.copy(test = true))
        assertEquals(PerformanceTileModel.L_SG_MEASURE, PerformanceTileModel.lines(PerformanceTileModel.SG, test).last().key)
        assertEquals(listOf("Measure"), PerformanceTileModel.lines(PerformanceTileModel.SG, test).last().words)
        val running = SmartGraphicsMenu.parse(j("""{"type":"fsg","i":1,"on":0,"m":3,"mn":7}"""), 0L)!!
        val run = test.copy(sg = test.sg!!.copy(doc = running))
        assertEquals(listOf("Stop"), PerformanceTileModel.lines(PerformanceTileModel.SG, run).last().words)
        assertEquals("Measuring 3 / 7: stand still", PerformanceTileModel.statusParts(PerformanceTileModel.SG, run)[0])
        // frame generation on: its line; a frame limit holding steps down: said
        val fg = SmartGraphicsMenu.Frames(true, 2, 30)
        val gen = rel.copy(sg = g.copy(frames = fg, ow = SmartGraphicsMenu.row(Place.OPEN_WORLD, fg, Device.DUO), limited = true))
        assertEquals(listOf("Frame generation on: the game draws half", "Frame limit 30", "Now: 52 fps", "render 72 %"),
            PerformanceTileModel.statusParts(PerformanceTileModel.SG, gen))
        // no live game: Smart graphics On / Off and Measure off; the steps can still be picked (kept, sent later)
        val dead = test.copy(sg = test.sg!!.copy(live = false))
        val dl = PerformanceTileModel.lines(PerformanceTileModel.SG, dead)
        assertEquals(setOf(0, 1), dl[0].off); assertTrue(dl[1].off.isEmpty()); assertTrue(dl[2].off.isEmpty()); assertEquals(setOf(0), dl[3].off)
        assertEquals(listOf(PerformanceTileModel.SG_OFFLINE, "Frame generation off"), PerformanceTileModel.statusParts(PerformanceTileModel.SG, dead))
        assertTrue(PerformanceTileModel.dimmed(PerformanceTileModel.SG, run))
    }

    @Test fun theBandFitsItsSteps() {
        val f = SmartGraphicsMenu.Frames(false, 2, 0)
        val s = PerformanceTileModel.State(sg = PerformanceTileModel.Sg(SmartGraphicsMenu.parse(j("""{"type":"fsg","i":1,"on":1}"""), 0L), live = true,
            test = true, frames = f))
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
        // the Duo, generation off, Balanced both: Open world 30 / 60 (measured 2026-12-03), City 30 / 50
        assertFalse("no document: nothing", SmartGraphicsMenu.sync("test", now = 1000L))
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"on":1}"""), 1000L)
        assertEquals("the add-on holds none: sent at once", PadMapModel.fsgPresetsCells(30, 60, 30, 50), sent.single().first)
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"on":1}"""), 3000L)
        assertEquals("the same pair again within 10 s: not sent", 1, sent.size)
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"on":1}"""), 1000L + SmartGraphicsMenu.RESYNC_MS + 1)
        assertEquals("still not taken 10 s on: sent again", 2, sent.size)
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"on":1,"ot":35,"of":50,"ct":30,"cf":50}"""), 20_000L)
        assertEquals("held: nothing", 2, sent.size)
        // a pick: kept and sent at once
        assertTrue(SmartGraphicsMenu.pick(Place.CITY, 0, 20_100L))
        assertEquals(0, SmartPresets.chosen(Place.CITY))
        assertEquals(PadMapModel.fsgPresetsCells(30, 60, 30, 33), sent.last().first)
        // frame generation on (x2): the targets halve, the floors are the generation-on table's
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(true, 2, 0) }
        assertTrue(SmartGraphicsMenu.sync("frame generation", force = true, now = 20_200L))
        assertEquals(PadMapModel.fsgPresetsCells(34, 60, 23, 33), sent.last().first)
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
        // smart mode off, a 30 limit: the Duo's Balanced Open world 30, City 30; the band says the limit holds steps down
        val off = SmartGraphicsMenu.Frames(false, 2, 30, smart = false)
        assertEquals(30, SmartGraphicsMenu.row(Place.OPEN_WORLD, off, Device.DUO)[2].shown)
        assertTrue(SmartGraphicsMenu.limited(off, Device.DUO))
        // smart mode on, the same limit: the table's own steps, no "Frame limit" note
        val on = off.copy(smart = true)
        assertEquals(listOf(33, 32, 30, 28, 25, 25), SmartGraphicsMenu.row(Place.OPEN_WORLD, on, Device.DUO).map { it.shown })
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
        assertEquals(PadMapModel.fsgPresetsCells(30, 60, 30, 50), sent.last().first)
        SmartGraphicsMenu.frames = { off }
        assertTrue(SmartGraphicsMenu.sync("smart off", force = true, now = 3100L))
        assertEquals(PadMapModel.fsgPresetsCells(30, 60, 30, 50), sent.last().first)
    }

    @Test fun measureIsTestOnlyAndTagged() {
        SmartGraphicsMenu.send = { c, w -> sent += c to w; true }
        SmartGraphicsMenu.testOnly = { false }
        assertFalse(SmartGraphicsMenu.measure(true)); assertTrue(sent.isEmpty())
        SmartGraphicsMenu.testOnly = { true }
        assertTrue(SmartGraphicsMenu.measure(true)); assertEquals(PadMapModel.fsgMeasureCells(1), sent.last().first)
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(true, 2, 30) }
        assertTrue(SmartGraphicsMenu.measure(true)); assertEquals(PadMapModel.fsgMeasureCells(2), sent.last().first)
        assertTrue(SmartGraphicsMenu.measure(false)); assertEquals(PadMapModel.fsgMeasureCells(0), sent.last().first)
    }

    @Test fun theMeasureFile() {
        val dir = File(System.getProperty("java.io.tmpdir"), "fsgm-test-" + System.nanoTime())
        val logs = ArrayList<String>()
        SmartGraphicsMenu.measureDir = { dir }
        SmartGraphicsMenu.log = { logs += it }
        SmartGraphicsMenu.fileDevice = { "thor" }
        SmartGraphicsMenu.model = { "AYN Thor" }
        SmartGraphicsMenu.send = { _, _ -> true }
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(true, 2, 30) }
        SmartGraphicsMenu.measure(true)
        val msg = j("""{"type":"fsgm","v":"hub91","ok":true,"pk":"outdoor","fg":1,"rows":[{"s":100,"rs":100,"med":31.5,"p10":28,"n":20},
            {"s":33,"rs":33,"med":58,"p10":52.4,"n":20}]}""")
        val at = java.util.GregorianCalendar(2026, 11, 2, 21, 5, 9).time
        val file = SmartGraphicsMenu.onMeasure(msg, at)
        assertNotNull(file)
        assertEquals("thor_fg_outdoor_20261202-210509.json", file!!.name)
        assertEquals(File(dir, file.name), file)
        val o = JSONObject(file.readText())
        assertEquals("thor", o.getString("device")); assertTrue(o.getBoolean("frameGeneration")); assertEquals(2, o.getInt("multiplier"))
        assertEquals(30, o.getInt("frameLimit")); assertEquals("outdoor", o.getString("place")); assertTrue(o.getBoolean("complete"))
        assertEquals(2, o.getJSONArray("rows").length())
        assertEquals(58.0, o.getJSONArray("rows").getJSONObject(1).getDouble("median"), 1e-9)
        val keys = o.keys().asSequence().toSet()
        assertEquals("numbers only: no name, realm or character",
            setOf("device", "model", "time", "frameGeneration", "frameGenerationFrom", "multiplier", "frameLimit", "place", "complete", "rows"), keys)
        assertEquals(1, logs.size)
        assertTrue(logs[0], logs[0].startsWith("fsg measure thor fg outdoor complete: 100% 32/28, 33% 58/52 -> "))
        // stopped: its reason, the rows so far
        val stop = SmartGraphicsMenu.onMeasure(j("""{"type":"fsgm","ok":false,"why":"moved","pk":"city","fg":0,"rows":[]}"""), at)!!
        assertEquals("thor_nofg_city_20261202-210509.json", stop.name)
        assertEquals("moved", JSONObject(stop.readText()).getString("stopped"))
        assertNull("another type", SmartGraphicsMenu.onMeasure(j("""{"type":"fsg"}"""), at))
        dir.deleteRecursively()
    }

    @Test fun refusalsShowAWhile() {
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"a":{"op":"measure","ok":false,"why":"moved","n":1}}"""), 1000L)
        assertEquals("Measuring stopped: you moved", SmartGraphicsMenu.refusalNow(2000L))
        assertNull(SmartGraphicsMenu.refusalNow(1000L + SmartGraphicsMenu.ACK_MS + 1))
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"a":{"op":"measure","ok":false,"why":"moved","n":1}}"""), 20_000L)
        assertNull("the same answer again (the heartbeat): not new", SmartGraphicsMenu.refusalNow(20_500L))
        assertTrue(SmartGraphicsMenu.shown(1000L) { true })
    }
}

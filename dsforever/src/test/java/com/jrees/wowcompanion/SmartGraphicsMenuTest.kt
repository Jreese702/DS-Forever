package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SMART GRAPHICS' MENU, the app's pure half (the user, 2026-12-02: "the main one for now is enabling the smart mode, setting a FPS target
 * and render scale minimum"): the add-on's "fsg" document read, the steppers' 5-step clamps, the fourth page's codes 29-33 and their
 * taps (apart from every other page-4 code), the tile's lines (hidden without the add-on, the test-only lines only in test builds), the
 * readout, and the presses' base value while a press waits for the add-on's word.
 */
class SmartGraphicsMenuTest {
    @After fun forget() = SmartGraphicsMenu.reset()

    private fun j(s: String) = JSONObject(s)

    @Test fun theDocument() {
        val d = SmartGraphicsMenu.parse(j("""{"type":"fsg","v":"hub90","i":1,"on":1,"t":45,"f":70,"fps":52,"rs":72,"cal":2,"n":3,"sv":"Stormwind City @84",
            "a":{"op":"mode","ok":false,"why":"busy","n":4}}"""), 1000L)!!
        assertTrue(d.installed); assertTrue(d.on)
        assertEquals(45, d.target); assertEquals(70, d.floor); assertEquals(52, d.fps); assertEquals(72, d.scale)
        assertEquals(SmartGraphicsMenu.Cal.READY, d.cal); assertEquals(3, d.saved); assertEquals("Stormwind City @84", d.savedAt)
        assertEquals(SmartGraphicsMenu.Ack("mode", false, "busy", 4), d.ack)
        assertNull("another document type", SmartGraphicsMenu.parse(j("""{"type":"mirror"}"""), 0L))
        val absent = SmartGraphicsMenu.parse(j("""{"type":"fsg","i":0,"fps":30}"""), 0L)!!
        assertFalse(absent.installed); assertEquals(30, absent.fps); assertNull(absent.scale)
        val wild = SmartGraphicsMenu.parse(j("""{"type":"fsg","i":1,"t":999,"f":5}"""), 0L)!!
        assertEquals(240, wild.target); assertEquals(33, wild.floor)
    }

    @Test fun theSteppersClamp() {
        assertEquals(50, SmartGraphicsMenu.stepTarget(45, 1)); assertEquals(40, SmartGraphicsMenu.stepTarget(45, -1))
        assertEquals(20, SmartGraphicsMenu.stepTarget(20, -1)); assertEquals(240, SmartGraphicsMenu.stepTarget(240, 1))
        assertEquals("off the fives: to the next five", 45, SmartGraphicsMenu.stepTarget(42, 1))
        assertEquals(40, SmartGraphicsMenu.stepTarget(42, -1))
        assertEquals(35, SmartGraphicsMenu.stepFloor(33, 1)); assertEquals(33, SmartGraphicsMenu.stepFloor(35, -1))
        assertEquals(33, SmartGraphicsMenu.stepFloor(33, -1)); assertEquals(100, SmartGraphicsMenu.stepFloor(100, 1))
        assertEquals(75, SmartGraphicsMenu.stepFloor(72, 1)); assertEquals(70, SmartGraphicsMenu.stepFloor(72, -1))
    }

    @Test fun theFourthPagesCodes() {
        assertEquals(29..33, PadMapModel.PAGE4_CODES["smart graphics"])
        val all = PadMapModel.PAGE4_CODES.values.flatMap { it.toList() }
        assertEquals("no page-4 code used twice", all.size, all.toSet().size)
        assertTrue(all.all { it in 0..39 })
        val p = PadMapModel.ROW_PADTAB
        assertEquals(PadMapModel.page4(29) + (p to 1), PadMapModel.fsgModeCells(true))
        assertEquals(PadMapModel.page4(29) + (p to 0), PadMapModel.fsgModeCells(false))
        assertEquals(PadMapModel.page4(30) + listOf(p to 2, p to 16 + 13), PadMapModel.fsgValueCells(30, 45))
        assertEquals(PadMapModel.page4(31) + listOf(p to 4, p to 16 + 6), PadMapModel.fsgValueCells(31, 70))
        assertEquals(PadMapModel.page4(30) + listOf(p to 15, p to 16), PadMapModel.fsgValueCells(30, 240))
        assertNull(PadMapModel.fsgValueCells(29, 45)); assertNull(PadMapModel.fsgValueCells(30, 256))
        for (v in 20..240) {
            val cols = PadMapModel.fsgValueCells(30, v)!!.map { it.second }
            assertTrue("never one column twice in a row ($v)", cols.zipWithNext().none { (a, b) -> a == b })
            assertEquals(v, cols[4] * 16 + (cols[5] - 16))
        }
        assertEquals(PadMapModel.page4(32) + (p to 2), PadMapModel.fsgFindCells(2))
        assertEquals(PadMapModel.page4(33), PadMapModel.fsgSaveCells())
    }

    @Test fun theTilesLines() {
        val none = PerformanceTileModel.State()
        assertFalse("no add-on: no tile", PerformanceTileModel.slots(none).any { it.id == PerformanceTileModel.SG })
        assertTrue(PerformanceTileModel.lines(PerformanceTileModel.SG, none).isEmpty())
        val d = SmartGraphicsMenu.parse(j("""{"type":"fsg","i":1,"on":1,"t":45,"f":70,"fps":52,"rs":72}"""), 0L)!!
        val rel = PerformanceTileModel.State(sg = PerformanceTileModel.Sg(d, live = true, test = false))
        assertEquals(PerformanceTileModel.SG, PerformanceTileModel.slots(rel).last().id)
        assertEquals(listOf(PerformanceTileModel.L_SG_MODE, PerformanceTileModel.L_SG_TARGET, PerformanceTileModel.L_SG_FLOOR),
            PerformanceTileModel.lines(PerformanceTileModel.SG, rel).map { it.key })
        val test = rel.copy(sg = rel.sg!!.copy(test = true))
        assertEquals(listOf(PerformanceTileModel.L_SG_MODE, PerformanceTileModel.L_SG_TARGET, PerformanceTileModel.L_SG_FLOOR,
            PerformanceTileModel.L_SG_FIND, PerformanceTileModel.L_SG_SAVE), PerformanceTileModel.lines(PerformanceTileModel.SG, test).map { it.key })
        val mode = PerformanceTileModel.lines(PerformanceTileModel.SG, rel)[0]
        assertEquals(0, mode.chosen)
        assertEquals("45 fps", PerformanceTileModel.lines(PerformanceTileModel.SG, rel)[1].value)
        assertEquals("70 %", PerformanceTileModel.lines(PerformanceTileModel.SG, rel)[2].value)
        assertEquals(listOf("Now: 52 fps", "render 72 %"), PerformanceTileModel.statusParts(PerformanceTileModel.SG, rel))
        assertEquals("45 fps", PerformanceTileModel.value(PerformanceTileModel.SG, rel))
        assertFalse(PerformanceTileModel.dimmed(PerformanceTileModel.SG, rel))
        // running: Finish (only when ready) / Stop
        val run = SmartGraphicsMenu.parse(j("""{"type":"fsg","i":1,"on":0,"t":45,"f":70,"cal":1}"""), 0L)!!
        val find = PerformanceTileModel.lines(PerformanceTileModel.SG, test.copy(sg = test.sg!!.copy(doc = run))).first { it.key == PerformanceTileModel.L_SG_FIND }
        assertEquals(listOf("Finish", "Stop"), find.words); assertEquals(setOf(0), find.off)
        assertEquals(listOf(PerformanceTileModel.SG_FINDING, "Now: no reading"),
            PerformanceTileModel.statusParts(PerformanceTileModel.SG, test.copy(sg = test.sg!!.copy(doc = run))))
        assertTrue(PerformanceTileModel.dimmed(PerformanceTileModel.SG, test.copy(sg = test.sg!!.copy(doc = run))))
    }

    @Test fun shownAndPresses() {
        assertFalse(SmartGraphicsMenu.shown(1000L) { false })
        assertTrue("no document: the next start's rule", SmartGraphicsMenu.shown(1000L) { true })
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":0}"""), 1000L)
        assertFalse("the game says it is not loaded", SmartGraphicsMenu.shown(2000L) { true })
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"t":45,"f":70}"""), 1000L)
        assertTrue(SmartGraphicsMenu.shown(2000L) { false })
        assertTrue("stale: the next start's rule again", SmartGraphicsMenu.shown(1000L + SmartGraphicsMenu.STALE_MS + 1) { true })
        val sent = ArrayList<List<Pair<String, Int>>>()
        SmartGraphicsMenu.send = { c, _ -> sent += c; true }
        assertTrue(SmartGraphicsMenu.stepTargetBy(1, 1500L))
        assertTrue(SmartGraphicsMenu.stepTargetBy(1, 1600L))
        assertEquals(PadMapModel.fsgValueCells(30, 55), sent.last())
        assertEquals("the wait over: the document's again", 50, SmartGraphicsMenu.stepTarget(SmartGraphicsMenu.baseTarget(1600L + SmartGraphicsMenu.PENDING_MS), 1))
        SmartGraphicsMenu.testOnly = { false }
        assertFalse(SmartGraphicsMenu.find(0)); assertFalse(SmartGraphicsMenu.saveCity())
        SmartGraphicsMenu.testOnly = { true }
        assertTrue(SmartGraphicsMenu.saveCity()); assertEquals(PadMapModel.fsgSaveCells(), sent.last())
        SmartGraphicsMenu.send = null
        assertFalse("no host: not sent", SmartGraphicsMenu.setMode(true))
    }

    @Test fun refusalsShowAWhile() {
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"a":{"op":"mode","ok":false,"why":"busy","n":1}}"""), 1000L)
        assertEquals("Smart mode waits for Find my best settings", SmartGraphicsMenu.refusalNow(2000L))
        assertNull(SmartGraphicsMenu.refusalNow(1000L + SmartGraphicsMenu.ACK_MS + 1))
        SmartGraphicsMenu.onDoc(j("""{"type":"fsg","i":1,"a":{"op":"mode","ok":false,"why":"busy","n":1}}"""), 20_000L)
        assertNull("the same answer again (the heartbeat): not new", SmartGraphicsMenu.refusalNow(20_500L))
    }
}

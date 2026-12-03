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
 * fix/fsg-six-steps (the user, 2026-12-03: "make its on/off switch way more responsive then today, it SUCKS today"; and earlier "when I
 * turn off the render scale doesnt return to normal and pressing any of the buttons doesnt do anything"):
 * - the switch flips ON THE PRESS: shown before the taps go, kept until the add-on's document says it, put back at once when not sent,
 *   on a refusal, or [SmartGraphicsMenu.MODE_WAIT_MS] without it;
 * - press -> sent -> applied each one line for mem.txt (a device test reads the times);
 * - the batch's taps only as far apart as a repeated cell needs (150 ms; 200 ms for Off's second 0), never under TapPad's guard;
 * - a step's press -> "presets applied N ms after the press" when the add-on holds it; smart mode off: "held for when it is on".
 */
class FsgSwitchTest {
    private val notes = ArrayList<String>()
    private val sent = ArrayList<String>()
    private var seen = 0
    private var t = 0L

    @Before fun wire() {
        SmartGraphicsMenu.device = { Device.DUO }
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(false, 2, 0) }
        SmartGraphicsMenu.memNote = { notes += it }
        SmartGraphicsMenu.clock = { t }
        SmartGraphicsMenu.onChange { seen++ }
    }

    @After fun forget() { SmartGraphicsMenu.reset(); SmartPresets.reset() }

    private fun j(s: String) = JSONObject(s)
    private val M = SmartGraphicsMenu
    private fun doc(on: Boolean, now: Long, ack: String = "", extra: String = "") =
        M.onDoc(j("""{"type":"fsg","v":"hub95","i":1,"on":${if (on) 1 else 0},"rs":50,"prs":100,"ot":26,"of":60,"ct":20,"cf":50$ack$extra}"""), now)

    @Test fun theSwitchFlipsOnThePress() {
        doc(on = true, now = 1_000L)
        assertEquals(true, M.modeShown(1_000L))
        var shownAtSend: Boolean? = null
        M.send = { _, w -> sent += w; shownAtSend = M.modeShown(t); true }
        seen = 0; t = 2_000L
        assertTrue(M.setMode(false, 2_000L))
        assertEquals("the look flipped BEFORE the taps went", false, shownAtSend)
        assertTrue("the band was told at once", seen >= 1)
        assertEquals(false, M.modeShown(2_100L))
        // the add-on's heartbeat from before the taps landed still says on: the press stays shown
        doc(on = true, now = 2_500L)
        assertEquals(false, M.modeShown(2_500L))
        // the band's line and the tile's word follow the press
        val g = PerformanceTileModel.Sg(M.doc, live = true, modeOn = M.modeShown(2_500L))
        val st = PerformanceTileModel.State(sg = g)
        assertEquals(1, PerformanceTileModel.lines(PerformanceTileModel.SG, st).first().chosen)
        assertEquals("Off", PerformanceTileModel.value(PerformanceTileModel.SG, st))
        assertTrue(PerformanceTileModel.dimmed(PerformanceTileModel.SG, st))
        // the add-on says it: applied, with the times
        notes.clear()
        doc(on = false, now = 3_400L, ack = ""","a":{"op":"mode","ok":true,"n":7}""")
        assertNull(M.modePress)
        assertEquals(false, M.modeShown(3_400L))
        assertTrue(notes.toString(), notes.contains("smart graphics: smart mode off applied 1400 ms after the press (sent +0 ms, taps ~1000 ms), " +
            "rs 50 %, the place's own 100 %"))
    }

    @Test fun notSentPutsItBackAtOnce() {
        doc(on = true, now = 1_000L)
        M.send = { _, _ -> false }                                      // the game not live: the host says so
        seen = 0
        assertFalse(M.setMode(false, 2_000L))
        assertNull(M.modePress)
        assertEquals(true, M.modeShown(2_000L))
        assertTrue("told twice: flipped, then back", seen >= 2)
        M.send = null
        assertFalse(M.setMode(false, 2_100L))
        assertEquals(true, M.modeShown(2_100L))
        assertEquals("smart graphics: smart mode off not sent (no host)", notes.last())
    }

    @Test fun aRefusalOrNoWordPutsItBack() {
        doc(on = true, now = 1_000L, ack = ""","a":{"op":"mode","ok":true,"n":3}""")
        M.send = { _, _ -> true }
        assertTrue(M.setMode(false, 2_000L))
        notes.clear()
        // the add-on refused (a new answer): back to its own state, one line
        doc(on = true, now = 2_800L, ack = ""","a":{"op":"mode","ok":false,"why":"busy","n":4}""")
        assertNull(M.modePress)
        assertEquals(true, M.modeShown(2_800L))
        assertTrue(notes.toString(), notes.contains("smart graphics: smart mode off refused (busy) 800 ms after the press"))
        // no word within MODE_WAIT_MS: back, one line
        assertTrue(M.setMode(false, 10_000L))
        assertEquals(false, M.modeShown(10_000L + M.MODE_WAIT_MS))
        assertEquals("past the wait: the add-on's own again", true, M.modeShown(10_000L + M.MODE_WAIT_MS + 1))
        notes.clear()
        doc(on = true, now = 10_000L + M.MODE_WAIT_MS + 500)
        assertNull(M.modePress)
        assertTrue(notes.toString(), notes.contains("smart graphics: smart mode off not applied 8500 ms after the press (the add-on says on)"))
        // the old answer seen again (the heartbeat) is not a refusal of a new press
        assertTrue(M.setMode(false, 30_000L))
        doc(on = true, now = 30_500L, ack = ""","a":{"op":"mode","ok":false,"why":"busy","n":4}""")
        assertEquals(false, M.modeShown(30_500L))
    }

    @Test fun theTapsGoOnlyAsFarApartAsTheyMust() {
        val on = PadMapModel.fsgModeCells(true)
        val off = PadMapModel.fsgModeCells(false)
        assertEquals("39 38 0 29 1: no cell twice", 150L, M.gapFor(on))
        assertEquals("39 38 0 29 0: the 0 two taps apart", 200L, M.gapFor(off))
        assertEquals("On's batch: 0.75 s (was 2 s)", 750L, on.size * M.gapFor(on))
        assertEquals("Off's batch: 1 s (was 2 s)", 1000L, off.size * M.gapFor(off))
        // every batch the menu can send: a cell's repeat never inside TapPad's guard plus a slow frame (TapSpacing.MIN_MS)
        val batches = ArrayList<List<Pair<String, Int>>>()
        batches += on; batches += off; batches += PadMapModel.fsgDefaultHereCells()
        for (t in 20..240) for (f in 33..100) PadMapModel.fsgPresetsCells(t, f, t, f)?.let { batches += it }
        for (d in Device.values()) for (fg in listOf(false, true)) for (a in 0 until SmartPresets.STEPS) for (b in 0 until SmartPresets.STEPS) {
            val x = SmartPresets.resolve(d, fg, 2, 0, Place.OPEN_WORLD, a); val y = SmartPresets.resolve(d, fg, 2, 0, Place.CITY, b)
            PadMapModel.fsgPresetsCells(x.target, x.floor, y.target, y.floor)?.let { batches += it }
        }
        for (c in batches) {
            val g = M.gapFor(c)
            assertTrue(g >= M.GAP_MIN_MS && g <= TapSpacing.MIN_MS)
            for (i in c.indices) for (k in i + 1 until c.size) if (c[i] == c[k])
                assertTrue("$c: ${c[i]} at $i and $k, gap $g", (k - i) * g >= TapSpacing.MIN_MS)
        }
    }

    @Test fun aStepsPressSaysWhenItIsHeld() {
        M.send = { _, w -> sent += w; true }
        doc(on = true, now = 1_000L)
        notes.clear()
        assertTrue(M.pick(Place.OPEN_WORLD, SmartPresets.NATIVE, 2_000L))
        assertFalse("smart mode on: no held line", notes.any { it.contains("held for when it is on") })
        // the add-on says the new Open world pair back (the Duo, generation off, Native: 21 / 100)
        notes.clear()
        M.onDoc(j("""{"type":"fsg","i":1,"on":1,"ot":21,"of":100,"ct":20,"cf":50}"""), 3_300L)
        assertEquals(listOf("smart graphics: presets applied 1300 ms after the press (smart mode on)"), notes.filter { it.contains("presets") })
        // never said back: one "not applied" line after PRESETS_WAIT_MS
        assertTrue(M.pick(Place.CITY, 0, 4_000L))
        notes.clear()
        M.onDoc(j("""{"type":"fsg","i":1,"on":1,"ot":21,"of":100,"ct":20,"cf":50}"""), 4_000L + M.PRESETS_WAIT_MS + 1)
        assertTrue(notes.toString(), notes.contains("smart graphics: presets not applied ${M.PRESETS_WAIT_MS + 1} ms after the press"))
        // smart mode off: the pair is held by the add-on for later - said
        doc(on = false, now = 30_000L)
        notes.clear()
        assertTrue(M.pick(Place.CITY, 1, 30_100L))
        assertEquals("smart graphics: smart mode is off: the step is held for when it is on", notes.last())
    }
}

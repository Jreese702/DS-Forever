package com.jrees.wowcompanion

import android.view.View
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/**
 * HOME'S + LANDS IN THE SLOT'S CHOOSER (the user, 2026-12-08, on test 1609: "when adding a skill to it it opens the controller menu but
 * not the bind menu for that button?").
 *
 * The cause: the room's open is ONE batch of taps (the bar's settings, the room, WoW Defaults > Tap to cast, the slot) and it taps the
 * one-shot pick padtab 39 FOUR times. Inside the launcher the taps go ~20 ms apart, and TapPad drops a second press of the same cell
 * inside its 0.25 s repeat guard, so every 39 after the first was lost: 29 then ran raw (a Party mode pick), Tap to cast never opened,
 * the room stayed on Out of combat with the cursor on button 5 - and the chooser waits for the bar's slot, so it never opened. The same
 * guard ate the chooser's own 39 when its batch came right behind the open's. The fix: the padtab row is spaced like the other rows whose
 * cells repeat (TapSpacing.ROWS): no padtab cell twice within [TapSpacing.MIN_MS], in a batch and across batches.
 * The add-on's half (the same batch through the real TapPad cells and their guard): tools/test_plus_chooser_spacing.py.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlusChooserLandsTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun up() {
        HomeSettings.init(app); CastSettings.init(app)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
        CastStripModel.Live.set(CastStripModel.parse(JSONObject("""{"type":"castbar","v":"cb19","n":8,"any":1,"mac":1,"pick":8,
            "pp":[39,19],"fl":1,"e":[{"s":1,"id":403,"i":136048,"c":0}]}"""))!!)
    }

    private class Rig(val v: ControllerView) { val cells = ArrayList<List<Pair<String, Int>>>() }

    private fun rig(): Rig {
        lateinit var r: Rig
        val v = ControllerView(app, { c -> r.cells += c; true })
        r = Rig(v)
        v.update(SpellsModel.parse(JSONObject(ChooserGridShotsTest.BOOK))!!)
        v.onPadMap(PadMapModel.parse(JSONObject(ChooserGridShotsTest.MAP))!!)
        v.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1240, 960)
        return r
    }

    private fun ctl(view: String, pos: Int, note: String): PadMapModel.Ctl {
        val c = JSONObject("""{"on":true,"focus":"buttons","set":1,"shown":1,"pos":$pos,"page":1,"view":"$view",
            "top":"${PadMapModel.topOf(view)}","lay":"swap","tcur":1,"note":"$note"}""")
        return PadMapModel.parseCtl(JSONObject().put("type", "padtabctl").put("v", "p70").put("c", c))!!
    }

    /** the launcher's shortest real spacing: InputSink's rest after each click (20 ms) on top of the batch's own offsets */
    private val restMs = 20L
    /** TapPad's repeat guard: a press of the same cell within this of its last TAKEN press is dropped */
    private val guardMs = 250L

    /** which taps of [cells] TapPad takes when the batch starts at [start] (ms) after the [taken] presses before it (cell -> time) */
    private fun land(cells: List<Pair<String, Int>>, start: Long, taken: MutableMap<Pair<String, Int>, Long>): List<Boolean> {
        val at = TapSpacing.offsets(cells, 0L)
        return cells.mapIndexed { i, cell ->
            val t = start + at[i] + i * restMs
            val last = taken[cell]
            if (last != null && t - last < guardMs) false else { taken[cell] = t; true }
        }
    }

    @Test fun theRoomsOpenBatchLosesNoTap() {
        val r = rig()
        r.v.openOnCastBar("castbar", 5, chooser = true)
        assertTrue(r.v.enterRoom())
        val batch = r.cells.single()
        assertTrue("the batch taps the one-shot pick more than once (the repeat this is about)",
            batch.count { it == (PadMapModel.ROW_PADTAB to 39) } >= 2)
        val took = land(batch, 0L, HashMap())
        val lost = batch.filterIndexed { i, _ -> !took[i] }
        assertEquals("every tap of the room's open lands (none inside TapPad's 0.25 s guard)", emptyList<Pair<String, Int>>(), lost)
        // and the tail is WoW Defaults > Tap to cast, then the slot
        assertEquals(listOf(PadMapModel.ROW_PADTAB to 39, PadMapModel.ROW_PADTAB to 29, PadMapModel.ROW to PadMapModel.colPos(5)), batch.takeLast(3))
    }

    @Test fun theChoosersBatchRightBehindTheOpenStillLands() {
        val r = rig()
        r.v.openOnCastBar("castbar", 5, chooser = true)
        r.v.enterRoom()
        val open = r.cells.single()
        // the open's batch as the shell ran it (from 0), then the add-on's echo at once: the chooser's batch waits its lead
        val clock = TapSpacing.Clock()
        val at = TapSpacing.offsets(open, 0L)
        val end = at.last() + open.size * restMs + TapSpacing.TAIL_MIN_MS
        TapSpacing.ran(clock, end, open, 0L)
        val taken = HashMap<Pair<String, Int>, Long>()
        land(open, 0L, taken)
        r.cells.clear()
        r.v.onPadTabCtl(ctl("castbar", 5, "touch-pos"))                  // the echo: the room on the bar's slot 5
        assertEquals("the + asks the add-on's chooser on that slot", listOf(PadMapModel.chooseCells()), r.cells)
        val choose = r.cells.single()
        val lead = TapSpacing.lead(clock, end, choose, 0L)
        assertTrue("the chooser's taps land: none inside the guard", land(choose, end + lead, taken).all { it })
        assertTrue(r.v.page().chooserOpen())
    }

    @Test fun theRoomAlreadyHeldStillOpensTheSlotsChooser() {
        val r = rig()
        // the room still holds (its B's leave put off, or a stale hold): the host's hand-over taps nothing, so the owed open is sent here
        r.v.onCtl(SpellsModel.parseCtl(JSONObject("""{"type":"spellsctl","ctl":{"on":true,"croom":true,"ctrl":true,"mode":"book"}}"""))!!)
        assertTrue(r.v.held)
        r.v.openOnCastBar("castbar", 3, chooser = true)
        assertTrue("an owed + open is entered anyway", r.v.enterOwed())
        val batch = r.cells.single()
        assertEquals(listOf(PadMapModel.ROW_PADTAB to 39, PadMapModel.ROW_PADTAB to 29, PadMapModel.ROW to PadMapModel.colPos(3)), batch.takeLast(3))
        r.cells.clear()
        assertFalse("nothing owed after it", r.v.enterOwed())
        assertTrue(r.cells.isEmpty())
        r.v.onPadTabCtl(ctl("castbar", 3, "touch-pos"))
        assertEquals(listOf(PadMapModel.chooseCells()), r.cells)
    }

    @Test fun anOpenWithNothingOwedSendsNothingMore() {
        val r = rig()
        r.v.openOnCastBar("castbar", 2, chooser = true)
        r.v.enterRoom()
        r.cells.clear()
        assertFalse(r.v.enterOwed())
        assertTrue(r.cells.isEmpty())
    }

    @Test fun thePadtabRowIsSpaced() {
        assertTrue(PadMapModel.ROW_PADTAB in TapSpacing.ROWS)
        // only a repeat waits: the chooser's own four codes keep the batch's pace
        assertEquals(listOf(0L, 0L, 0L, 0L), TapSpacing.offsets(PadMapModel.chooseCells(), 0L).toList())
    }
}

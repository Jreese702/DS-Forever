package com.jrees.wowcompanion

import android.view.View
import org.json.JSONObject
import org.junit.Assert.assertEquals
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
 * THE CONTROLLER ROOM HOLDS THE PAD FIRST (the user on test 1636: "I taped on the controller menu and pressed right and it opened the
 * home map").
 *
 * The cause: the room's open (ControllerView.enterRoom, every route: a touch on the bar, Edit slots, Home's +) is ONE batch, and the
 * room's own hold - the spells row's croom tap, the add-on's take of the controller - came LAST of the open, behind the bar's three
 * settings (padtab 39 30, 39 2 / 3, 39 38 2 / 3). Since cb23 the padtab row is spaced (TapSpacing.ROWS: no padtab cell twice within
 * 400 ms), so the three 39s put the croom tap ~0.8 s (+ the launcher's ~20 ms a tap) after the touch. All that time nobody held the
 * controller: the router's bare D-pad was still the DS WoW toolbar, Right = Home's map module (Hub hub5 "map", PadMap's ROOMBAR), and
 * the host's "map" word shows Home and opens the map from any room. Hub's same click also takes Home's own guest hold, so the room's late
 * take could find the capture busy. The fix: the croom tap goes FIRST (it needs none of the settings: their codes take effect with no
 * room, Book b60 / b70 / b71), then the settings, then the Tap to cast open's own taps; the room holds as soon as the touch lands.
 * The add-on's half (the real cells, the new order): tools/test_plus_chooser_spacing.py's e.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ControllerHoldFirstTest {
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

    private fun croom(r: Rig): Pair<String, Int> = "spells" to SpellsModel.parse(JSONObject(ChooserGridShotsTest.BOOK))!!.win!!.getValue("croom")

    /** when the croom tap goes out (ms after the touch's batch starts): TapSpacing's offsets plus the launcher's ~20 ms rest a tap */
    private fun holdAt(batch: List<Pair<String, Int>>, hold: Pair<String, Int>): Long {
        val i = batch.indexOf(hold)
        assertTrue("the open takes the controller (the croom tap)", i >= 0)
        return TapSpacing.offsets(batch, 0L)[i] + i * REST_MS
    }

    @Test fun aTouchOpenHoldsTheControllerAtOnce() {
        val r = rig()
        assertTrue(r.v.enterRoom())                                       // a finger on the Controller room's button
        val batch = r.cells.single()
        assertEquals("the room's hold is the open's FIRST tap", croom(r), batch.first())
        assertTrue("the room holds within ${MAX_GAP_MS} ms of the touch (was ~0.9 s: D-pad Right opened Home's map meanwhile)",
            holdAt(batch, croom(r)) <= MAX_GAP_MS)
    }

    @Test fun theSettingsStillGoAndTheTapToCastOpenStaysLast() {
        val r = rig()
        r.v.openOnCastBar("castbar", 5, chooser = true)                  // Home's +: the room on WoW Defaults > Tap to cast, slot 5
        assertTrue(r.v.enterRoom())
        val batch = r.cells.single()
        assertEquals(croom(r), batch.first())
        assertTrue("the hold first here too", holdAt(batch, croom(r)) <= MAX_GAP_MS)
        val pre = CastStripModel.ctlSettingCells(HomeSettings.castBarOnAnyTab) +
            CastStripModel.showCells(CastStripModel.showOf(HomeSettings.castBarCombat)) + CastStripModel.partyShowCells(HomeSettings.castBarPartyShow)
        assertEquals("then the bar's settings, then Tap to cast and the slot",
            listOf(croom(r)) + pre + CastStripModel.ctlTabCells() + (PadMapModel.ROW to PadMapModel.colPos(5)), batch)
    }

    /** entered again after a loot window (RoomBack): the add-on's word first, right behind it the hold, and the page stays on its tab */
    @Test fun aLootWindowKeepsItsPlace() {
        val r = rig()
        val o = JSONObject(ChooserGridShotsTest.BOOK)
        o.getJSONObject("s").getJSONObject("win").put("back", 6)
        r.v.update(SpellsModel.parse(o)!!)
        assertTrue(r.v.enterRoom())
        assertEquals("an ordinary opening says nothing of it", croom(r), r.cells.single().first())
        r.v.onPadTabCtl(PadMapModel.parseCtl(JSONObject("""{"type":"padtabctl","v":"p82","c":{"on":true,"focus":"buttons","view":"combat","set":1,"pos":3}}"""))!!)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        r.v.onPadTabCtl(PadMapModel.parseCtl(JSONObject("""{"type":"padtabctl","v":"p82","c":{"focus":"buttons","view":"combat","set":1,"pos":3}}"""))!!)
        val was = r.v.page().currentView()
        r.cells.clear()
        assertTrue(r.v.enterRoom(again = true))
        val batch = r.cells.single()
        assertEquals(listOf("spells" to 6, croom(r)), batch.take(2))
        assertTrue(holdAt(batch, croom(r)) <= MAX_GAP_MS)
        assertEquals("combat", was); assertEquals("the page on its tab at once", was, r.v.page().currentView())
        // Home's + is still owed: that opening leads
        r.v.openOnCastBar("castbar", 5, chooser = true); r.cells.clear()
        assertTrue(r.v.enterRoom(again = true))
        assertEquals(croom(r), r.cells.single().first())
    }

    companion object {
        /** InputSink's rest after each click */
        const val REST_MS = 20L
        /** the room's hold lands with the touch's first tap (no spaced 39 in front of it) */
        const val MAX_GAP_MS = 50L
    }
}

package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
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
 * MORE BARS IN THE CONTROLLER ROOM AND SETTINGS (issue 653; the user's picks 2026-12-15: "Yes, Y switches bars" in the Controller room,
 * the switch in "Edit Home + Settings"). The room's open on a More bar is page-4 code 15 on that bar's GLOBAL slot then 30 (31 with
 * the chooser: Home's +), behind the More bars count (page-4 code 15 then 25-27) so the add-on's Y walks the bars that are on. An add-on without
 * bars 2 and 3 (no xl in its castbar document) hears neither code - an older add-on reads them as other presses - and the app offers
 * no More bars.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MoreCastBarsRoomTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private fun doc(xl: Boolean) = CastStripModel.parse(JSONObject("""{"type":"castbar","v":"cb24","n":8,"any":1,"mac":1,
        "pp":[39,19],"fl":1,${if (xl) "\"xl\":1," else ""}"e":[{"s":1,"id":403,"i":136048,"c":0}],
        "x":[{"b":2,"e":[{"s":1,"id":331,"i":136052,"c":25}]}]}"""))!!

    @Before fun up() {
        HomeSettings.init(app); CastSettings.init(app)
        HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout().withMoreBars(2))
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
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
    private fun croom(): Pair<String, Int> = "spells" to SpellsModel.parse(JSONObject(ChooserGridShotsTest.BOOK))!!.win!!.getValue("croom")
    private fun pre() = CastStripModel.ctlSettingCells(HomeSettings.castBarOnAnyTab) +
        CastStripModel.showCells(CastStripModel.showOf(HomeSettings.castBarCombat)) + CastStripModel.partyShowCells(HomeSettings.castBarPartyShow)

    @Test fun homesPlusOnBarTwoOpensItsPageWithTheChooser() {
        CastStripModel.Live.set(doc(true))
        val r = rig()
        r.v.openOnCastBar("castbar2", 3, chooser = true)
        assertTrue(r.v.enterRoom())
        assertEquals("the hold, the settings, the count, then code 15 on global slot 11 and 31",
            listOf(croom()) + pre() + CastStripModel.moreBarsCells(2) + CastStripModel.xOpenCells(2, 3, true), r.cells.single())
        assertFalse(r.v.castBarOwed)
    }

    @Test fun editSlotsOnBarThreeOpensItsPage() {
        CastStripModel.Live.set(doc(true))
        val r = rig()
        r.v.openOnCastBar("castbar3")
        assertTrue(r.v.enterRoom())
        assertEquals(CastStripModel.xOpenCells(3, 1, false), r.cells.single().takeLast(6))
        assertEquals(PadMapModel.page4(15) + listOf(CastStripModel.PADTAB to 17, CastStripModel.PADTAB to 30), r.cells.single().takeLast(6))
    }

    @Test fun barOneStaysAsBeforeButTheCountGoesFirst() {
        CastStripModel.Live.set(doc(true))
        val r = rig()
        r.v.openOnCastBar("castbar", 5, chooser = true)
        assertTrue(r.v.enterRoom())
        assertEquals(listOf(croom()) + pre() + CastStripModel.moreBarsCells(2) + CastStripModel.ctlTabCells() +
            (PadMapModel.ROW to PadMapModel.colPos(5)), r.cells.single())
    }

    @Test fun anOlderAddOnHearsNoNewCode() {
        CastStripModel.Live.set(doc(false))
        val r = rig()
        r.v.openOnCastBar("castbar2", 3, chooser = true)                 // (no More bars there: WoW Defaults > Tap to cast)
        assertTrue(r.v.enterRoom())
        assertEquals(listOf(croom()) + pre() + CastStripModel.ctlTabCells() + (PadMapModel.ROW to PadMapModel.colPos(3)), r.cells.single())
        assertTrue("nothing to send", r.v.moreBarsSync(force = true))
        assertEquals(1, r.cells.size)
    }

    @Test fun aBarNotCoveredByMoreBarsOpensBarOne() {
        CastStripModel.Live.set(doc(true))
        HomeLayoutStore.set(HomeLayout().withMoreBars(1))
        val r = rig()
        r.v.openOnCastBar("castbar3", 2)
        assertTrue(r.v.enterRoom())
        assertEquals(CastStripModel.ctlTabCells() + (PadMapModel.ROW to PadMapModel.colPos(2)), r.cells.single().takeLast(3))
        assertTrue(CastStripModel.moreBarsCells(1).all { it in r.cells.single() })
    }

    @Test fun theCountIsSentWhenItChanges() {
        CastStripModel.Live.set(doc(true))
        val r = rig()
        assertTrue(r.v.moreBarsSync())
        assertEquals(CastStripModel.moreBarsCells(2), r.cells.single())
        assertEquals("code 15, then 25 + the count (never page-4 code 9: the Collections room's)",
            PadMapModel.page4(15) + (CastStripModel.PADTAB to 27), r.cells.single())
        assertTrue(r.v.moreBarsSync())
        assertEquals("sent once", 1, r.cells.size)
        HomeSettings.moreBars = 0
        assertEquals(0, HomeSettings.layout.moreBars)
        assertTrue(r.v.moreBarsSync())
        assertEquals(CastStripModel.moreBarsCells(0), r.cells.last())
    }

    private fun ctl(view: String) = PadMapModel.parseCtl(JSONObject("""{"type":"padtabctl","v":"p79","c":{"on":true,
        "focus":"buttons","set":1,"shown":1,"pos":1,"page":1,"view":"$view","top":"${PadMapModel.topOf(view)}","lay":"swap",
        "tcur":${PadMapModel.TABS.indexOf(PadMapModel.topOf(view)) + 1}}}"""))!!
    /** a finger on the right page's action button (bar 1 Off: its "Turn on") */
    private fun Rig.tapAction() {
        val x = (740f + 40f + 1240f - 56f) / 2f; val y = 960f - 85f
        v.draw(Canvas(Bitmap.createBitmap(1240, 960, Bitmap.Config.ARGB_8888)))
        val t = SystemClock.uptimeMillis()
        v.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        v.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0))
    }

    @Test fun barOneOffNeverLocksBarsTwoAndThree() {
        // the review: with bar 1 Off on every tab, bar 2's page showed bar 1's lock and its "Turn on" - a press there switched bar 1
        // on, which the player never asked for. The add-on never locks bars 2 and 3
        CastStripModel.Live.set(doc(true))
        assertFalse("bar 1 Off on every tab", HomeSettings.castBarOnAnyTab)
        val r = rig()
        r.v.onPadTabCtl(ctl("castbar2"))
        r.tapAction()
        assertFalse("no Turn on on bar 2's page", HomeSettings.castBarOnAnyTab)
        val r3 = rig()
        r3.v.onPadTabCtl(ctl("castbar3"))
        r3.tapAction()
        assertFalse("nor on bar 3's", HomeSettings.castBarOnAnyTab)
        val r1 = rig()
        r1.v.onPadTabCtl(ctl("castbar"))
        r1.tapAction()
        assertTrue("bar 1's page: its Turn on, as before", HomeSettings.castBarOnAnyTab)
    }

    @Test fun settingsRowIsTheSameSetter() {
        HomeLayoutStore.set(HomeLayout())
        CastStripModel.Live.set(doc(false))
        val line = BottomTiles.lines(BottomTiles.CASTBAR, BottomTiles.Env(null, null)).last()
        assertEquals(HomeEditModel.K_MORE_BARS, line.key); assertFalse("dimmed for an older add-on", line.enabled)
        BottomTiles.press("", HomeEditModel.K_MORE_BARS, 1, BottomTiles.Env(null, null)) { }
        assertEquals("refused for an older add-on", 0, HomeSettings.moreBars)
        CastStripModel.Live.set(doc(true))
        var heard = -1
        HomeSettings.onMoreBars = { heard = it }
        try {
            assertTrue(BottomTiles.lines(BottomTiles.CASTBAR, BottomTiles.Env(null, null)).last().enabled)
            BottomTiles.press("", HomeEditModel.K_MORE_BARS, 1, BottomTiles.Env(null, null)) { }
            assertEquals(1, HomeSettings.moreBars)
            assertEquals("the add-on hears it", 1, heard)
            assertEquals("bar 2 on the In combat tab", HomeLayout.XDock.WITH, HomeSettings.layout.own(HomeTab.COMBAT).places.cast2)
            assertTrue(HomeWidgetMenus.MORE_BARS_LABEL in SettingsTabs.Block.CAST_BAR.rows)
        } finally { HomeSettings.onMoreBars = null }
    }
}

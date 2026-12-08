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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * p69 A FINGER'S BIND, THE APP'S HALF (the user, 2026-12-07: "when opening controller binds, and selecting bind, the D pad seems to not
 * move over to the side of the window to move around the binds selection, instead moving on the left side basically closing the
 * binding. I noticed when trying to apply a tap to cast bind."): a finger on Bind (and Home's + on an empty tap-to-cast slot) opens the
 * chooser at once AND, while the room holds the controller, the add-on's own chooser on that button (Book b102's page-4 code 2), so
 * the D-pad walks the chooser. The add-on's half (the D-pad inside it, A picks, B backs out): tools/test_bind_touch_chooser.py.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BindChooserTouchTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val w = 1240
    private val h = 960

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->                     // (the art root as the shots tests set it: one JVM shares it)
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        HomeSettings.init(app); CastSettings.init(app)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }

    private class Rig(val v: ControllerView) { val cells = ArrayList<List<Pair<String, Int>>>() }

    private fun rig(): Rig {
        lateinit var r: Rig
        val v = ControllerView(app, { c -> r.cells += c; true })
        r = Rig(v)
        val book = SpellsModel.parse(JSONObject(ChooserGridShotsTest.BOOK))!!
        v.update(book)
        v.onPadMap(PadMapModel.parse(JSONObject(ChooserGridShotsTest.MAP))!!)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        return r
    }

    private fun ctl(on: Boolean = true, chooser: String? = null, note: String = "touch-pos", view: String = "normal", pos: Int = 4): PadMapModel.Ctl {
        val c = JSONObject("""{"on":$on,"focus":"buttons","set":1,"shown":1,"pos":$pos,"page":1,"view":"$view","top":"${PadMapModel.topOf(view)}",
            "lay":"swap","tcur":1,"note":"$note"}""")
        chooser?.let { c.put("chooser", JSONObject().put("list", it).put("row", 1).put("id", "403")) }
        return PadMapModel.parseCtl(JSONObject().put("type", "padtabctl").put("v", "p69").put("c", c))!!
    }

    private fun Rig.draw() { val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)) }
    /** a finger on the right page's Bind (PadTabPage.actRect: SPLIT + 40 .. w - 56, h - 141 .. h - 30) */
    private fun Rig.tapBind() {
        draw()
        val x = (740f + 40f + w - 56f) / 2f; val y = h - 85f
        val t = SystemClock.uptimeMillis()
        v.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        v.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0))
        draw()
    }

    @Test fun aFingersBindOpensTheControllersChooserToo() {
        val r = rig()
        r.v.onPadTabCtl(ctl()); r.draw()
        r.cells.clear()
        r.tapBind()
        assertTrue("the chooser shows at the tap", r.v.page().chooserOpen())
        assertEquals("the add-on's chooser on the same button (page-4 code 2)", listOf(PadMapModel.chooseCells()), r.cells)
        assertEquals(listOf(PadMapModel.ROW_PADTAB to 39, PadMapModel.ROW_PADTAB to 38, PadMapModel.ROW_PADTAB to 0, PadMapModel.ROW_PADTAB to 2),
            PadMapModel.chooseCells())
        // the add-on's echo: ITS chooser, which the D-pad walks (its row moves; the app keeps showing it, never closed by the echo)
        r.v.onPadTabCtl(ctl(chooser = "spells", note = "chooser"))
        assertTrue(r.v.page().chooserOpen())
        r.v.onPadTabCtl(ctl(chooser = "spells", note = "row"))
        assertTrue("a D-pad step in the chooser keeps it open", r.v.page().chooserOpen())
        // B: the add-on closes it, the app with it
        r.v.onPadTabCtl(ctl(note = "chooser-closed"))
        assertFalse(r.v.page().chooserOpen())
    }

    @Test fun anOlderAddOnOrTheRoomNotHeldSendsNothing() {
        val r = rig()
        r.v.onPadTabCtl(ctl(on = false)); r.draw()
        r.cells.clear()
        r.tapBind()
        assertTrue("the finger's chooser still shows", r.v.page().chooserOpen())
        assertFalse("no code while the add-on has the room closed", r.cells.any { it == PadMapModel.chooseCells() })
    }

    @Test fun homesPlusOpensTheControllersChooserOnTheSlot() {
        HomeSettings.init(app)
        val sideWas = HomeSettings.castBarSide
        HomeSettings.castBarSide = CastStripModel.Side.BOTH
        try {
            CastStripModel.Live.set(CastStripModel.parse(JSONObject("""{"type":"castbar","v":"cb19","n":8,"any":1,"mac":1,"pick":8,
                "pp":[39,19],"fl":1,"e":[{"s":1,"id":403,"i":136048,"c":0}]}"""))!!)
            val r = rig()
            r.v.openOnCastBar("castbar", 5, chooser = true)
            r.v.enterRoom()
            r.cells.clear()
            r.v.onPadTabCtl(ctl(view = "castbar", pos = 5))
            assertTrue(r.v.page().chooserOpen())
            assertEquals("the + 's chooser is the add-on's too", listOf(PadMapModel.chooseCells()), r.cells)
        } finally { HomeSettings.castBarSide = sideWas }
    }

    @Test fun page4CodesStayApart() {
        val all = PadMapModel.PAGE4_CODES.values.flatMap { it.toList() }
        assertEquals(all.size, all.toSet().size)
        assertTrue(PadMapModel.P4_CHOOSE !in (CastBarArrange.P4_EDIT..CastBarArrange.P4_EDIT))
    }
}

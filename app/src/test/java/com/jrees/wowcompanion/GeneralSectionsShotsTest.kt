package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
 * PadTabCtl p70 GENERAL, PROFESSIONS AND MOUNTS AS ONE TAB (the user, 2026-12-07: "the binding menu in general is feeling congested, maybe
 * we should combine the general, professions and mounts into one tab similar to the other menu?", then "Yes, build it"), the real
 * Controller room:
 *   - four tabs (Spells, General, Extra, Macros); General lists General's spells, the professions and the mounts under folding headers,
 *     all open at first, in the add-on's order (the controller's row and the finger's agree);
 *   - a finger on a header folds it at once and tells the add-on (Book b103's page-4 code 2 + k); the add-on's `gf` keeps it folded;
 *   - the controller's cursor (the add-on's row) shows its gold box on an entry, in any section;
 *   - an add-on before p70 keeps its six tabs (Professions alone).
 * GENERAL_SECTIONS_SHOTS_DIR: the pictures; CLOCK_ART_ROOT: the art root.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GeneralSectionsShotsTest {
    private val out: File? = System.getenv("GENERAL_SECTIONS_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val w = 1240
    private val h = 960

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        HomeSettings.init(app); CastSettings.init(app)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }
    @After fun down() { Tr.setChoice(app, "auto") }

    /** the grid test's map with three mounts (a real character has a few) */
    private val map = ChooserGridShotsTest.MAP.replace("""[{"id":6,"n":"Brown Horse","i":132261}]""",
        """[{"id":6,"n":"Brown Horse","i":132261},{"id":7,"n":"Chestnut Mare","i":132261},{"id":9,"n":"Swift Gray Wolf","i":132224}]""")
    private val book = SpellsModel.parse(JSONObject(ChooserGridShotsTest.BOOK))!!

    private class Rig(val v: ControllerView) { val cells = ArrayList<List<Pair<String, Int>>>() }

    private fun rig(): Rig {
        lateinit var r: Rig
        val v = ControllerView(app, { c -> r.cells += c; true })
        r = Rig(v)
        v.update(book)
        v.onPadMap(PadMapModel.parse(JSONObject(map))!!)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        return r
    }

    private fun ctl(list: String, id: String?, row: Int = 1, gf: String? = null, v: String = "p70"): PadMapModel.Ctl {
        val ch = JSONObject().put("list", list).put("row", row)
        id?.let { ch.put("id", it) }
        val c = JSONObject("""{"on":true,"focus":"buttons","set":1,"shown":1,"pos":4,"page":1,"view":"normal","top":"normal",
            "lay":"swap","tcur":1}""").put("chooser", ch)
        gf?.let { c.put("gf", it) }
        return PadMapModel.parseCtl(JSONObject().put("type", "padtabctl").put("v", v).put("c", c))!!
    }

    private fun render(v: View): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b)); v.draw(Canvas(b))
        return b
    }
    private fun save(b: Bitmap, name: String) { out?.let { d -> File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    private fun tap(v: View, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        v.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        v.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0))
    }

    private val gen = listOf("6603", "458")
    private val prof = listOf("2550", "3273", "7620")
    private val mounts = listOf("m:6", "m:7", "m:9")

    @Test fun generalHoldsProfessionsAndMountsUnderFoldingHeaders() {
        val r = rig()
        r.v.onPadTabCtl(ctl("general", "6603"))
        assertEquals("General's three sections, all open, in the add-on's order",
            listOf("h:gen") + gen + "h:prof" + prof + "h:mount" + mounts, r.v.page().chooserRowIds(book))
        save(render(r.v), "general_1_all_open")
        // the controller's cursor on a mount (the add-on's row): its gold box there
        r.v.onPadTabCtl(ctl("general", "m:9", row = 11))
        save(render(r.v), "general_3_cursor_on_a_mount")
        // a finger on Professions' header: folded at once, and the add-on told (page-4 code 2 + 2)
        val head = r.v.page().chooserRowRect(book, "h:prof", w.toFloat(), h.toFloat())
        assertNotNull(head)
        r.cells.clear()
        tap(r.v, head!!.centerX(), head.centerY())
        assertEquals(listOf(PadMapModel.genFoldCells(2)), r.cells)
        assertEquals(listOf("h:gen") + gen + "h:prof" + "h:mount" + mounts, r.v.page().chooserRowIds(book))
        // the add-on's echo keeps it folded once the finger's wait is over; the cursor on its header
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        r.v.onPadTabCtl(ctl("general", "h:prof", row = 4, gf = "prof"))
        assertFalse("folded by the add-on's gf", r.v.page().chooserRowIds(book).contains("2550"))
        save(render(r.v), "general_2_professions_folded")
        // and opened again by a finger
        r.cells.clear()
        r.v.page().chooserRowRect(book, "h:prof", w.toFloat(), h.toFloat())!!.let { tap(r.v, it.centerX(), it.centerY()) }
        assertEquals(listOf(PadMapModel.genFoldCells(2)), r.cells)
        assertTrue(r.v.page().chooserRowIds(book).containsAll(prof))
    }

    @Test fun anOlderWordLandsOnGeneral() {
        val r = rig()
        r.v.onPadTabCtl(ctl("professions", "2550"))
        assertEquals(listOf("h:gen") + gen + "h:prof" + prof + "h:mount" + mounts, r.v.page().chooserRowIds(book))
    }

    @Test fun anAddOnBeforeP70KeepsItsSixTabs() {
        val r = rig()
        r.v.onPadTabCtl(ctl("professions", "2550", v = "p69"))
        assertEquals("Professions alone (its own tab)", prof, r.v.page().chooserRowIds(book))
        r.v.onPadTabCtl(ctl("general", "6603", v = "p69"))
        assertEquals("General alone", gen, r.v.page().chooserRowIds(book))
    }
}

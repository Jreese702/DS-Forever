package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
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
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * Issue 695 CAST FROM THE SPELLBOOK: the Spellbook room's Cast button beside Bind, drawn by Robolectric's native graphics from a
 * `spells` document shaped as the add-on sends it (with Book.lua's `win.cast` / `win.tc`). A finger on Cast hands the chosen spell to
 * onCast; without the add-on's cells (an older add-on) or the host's onCast the page is exactly as before. PNGs only when
 * CAST_SHOTS_DIR is set (CAST_ART_ROOT = an art root laid out like the app's).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SpellbookCastShotsTest {
    private val out: File? = System.getenv("CAST_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun setUp() {
        System.getenv("CAST_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
    }

    /** a mage's General line: Teleport: Ironforge and Portal: Ironforge (no ranks), and a passive */
    private fun doc(cells: Boolean, combat: Boolean = false): JSONObject {
        val items = JSONArray()
        listOf(Triple(3562, "Teleport: Ironforge", 135757), Triple(11416, "Portal: Ironforge", 135748), Triple(6117, "Mage Armor", 135991))
            .forEachIndexed { i, (id, n, icon) ->
                val o = JSONObject().put("sl", i + 1).put("t", 1).put("a", id).put("id", id).put("n", n).put("i", icon).put("ln", 1)
                    .put("pv", i).put("ct", 10000)
                items.put(o)
            }
        val win = JSONObject().put("open", 0).put("close", 1)
        for (g in 0 until 13) win.put("vb$g", 14 + g)
        for (k in 0 until 13) win.put("vo$k", 27 + k)
        if (cells) win.put("cast", 6).put("tc", 39)
        return JSONObject().put("type", "spells").put("v", "s17").put("s", JSONObject().put("lvl", 40).put("combat", combat)
            .put("lines", JSONArray().put(JSONObject().put("k", 1).put("n", "General").put("i", 135757)))
            .put("items", items).put("win", win))
    }

    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun shot(v: View): Bitmap {
        val b = Bitmap.createBitmap(1240, 960, Bitmap.Config.ARGB_8888)
        for (pass in 0..1) { val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c); ShadowLooper.idleMainLooper() }
        return b
    }
    private fun save(b: Bitmap, name: String) { val d = out ?: return; File(d, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun same(a: Bitmap, b: Bitmap) =
        IntArray(a.width * a.height).also { a.getPixels(it, 0, a.width, 0, 0, a.width, a.height) }
            .contentEquals(IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) })

    private fun view(d: JSONObject, cast: ((SpellsModel.Entry) -> Unit)?): SpellbookView {
        val v = SpellbookView(app, onBind = { })
        v.onCast = cast
        lay(v, 1240, 960)
        v.update(SpellsModel.parse(d)!!)
        return v
    }
    private fun tap(v: View, x: Float, y: Float) {
        v.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0))
        v.onTouchEvent(MotionEvent.obtain(0, 50, MotionEvent.ACTION_UP, x, y, 0))
    }

    @Test fun castStandsBesideBindAndCastsTheChosenSpell() {
        val before = shot(view(doc(cells = false), null))
        val got = mutableListOf<SpellsModel.Entry>()
        val v = view(doc(cells = true), { got += it })
        val after = shot(v)
        val fight = shot(view(doc(cells = true, combat = true), { got += it }))
        save(before, "spellbook_no_cast.png"); save(after, "spellbook_cast.png"); save(fight, "spellbook_cast_combat.png")
        assertFalse("Cast is drawn", same(before, after))
        // the foot's left half (SPLIT 740 + 40 .. the middle), 85 px above the bottom: Cast
        tap(v, 740f + 40f + 100f, 960f - 85f)
        assertEquals("one tap, the chosen spell", listOf(3562), got.map { it.spellId })
        // a fight: Cast is grey and does nothing
        val vf = view(doc(cells = true, combat = true), { got += it })
        shot(vf)
        tap(vf, 740f + 40f + 100f, 960f - 85f)
        assertEquals(1, got.size)
    }

    @Test fun noCellsOrNoHostMeansThePageAsBefore() {
        val before = shot(view(doc(cells = false), null))
        assertTrue("an older add-on: no Cast", same(before, shot(view(doc(cells = false), { }))))
        assertTrue("no host: no Cast", same(before, shot(view(doc(cells = true), null))))
    }
}

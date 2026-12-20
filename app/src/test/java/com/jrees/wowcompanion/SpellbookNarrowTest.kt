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
 * ISSUE 723 (the owner's pick 12-19 "Quick bugs"): an automatic crash report from a two-screen handheld whose second screen gave the
 * Spellbook 960 px: "IllegalArgumentException: Layout: -34 < 0" at SpellbookView.drawChosen - the chosen spell's name was laid out
 * in w - 994 px. Now:
 *  - at 960 x 720 the room draws with a spell chosen (a long name, the two-line path) without throwing, scaled from the 1240 frame;
 *    a finger on Cast / Bind where they are DRAWN (scaled) still reaches them;
 *  - on the Thor's 1240 the canvas is never scaled (the page exactly as before) and the tap points of SpellbookCastShotsTest still hit;
 *  - the guards alone: a book narrower than the right page needs (the 16:9 layout's [wideRight] makes one unscaled) draws, no throw.
 * PNGs only when NARROW_SHOTS_DIR is set (NARROW_ART_ROOT = an art root laid out like the app's).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SpellbookNarrowTest {
    private val out: File? = System.getenv("NARROW_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun setUp() {
        System.getenv("NARROW_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
    }

    /** a General line whose first spell has a name too long for one line, with Book.lua's Cast cells */
    private fun doc(): JSONObject {
        val items = JSONArray()
        listOf(Triple(3562, "Teleport: The Very Long Name Of A Faraway Capital City", 135757), Triple(11416, "Portal: Ironforge", 135748))
            .forEachIndexed { i, (id, n, icon) ->
                items.put(JSONObject().put("sl", i + 1).put("t", 1).put("a", id).put("id", id).put("n", n).put("i", icon).put("ln", 1)
                    .put("pv", i).put("ct", 10000))
            }
        val win = JSONObject().put("open", 0).put("close", 1).put("cast", 6).put("tc", 39)
        for (g in 0 until 13) win.put("vb$g", 14 + g)
        for (k in 0 until 13) win.put("vo$k", 27 + k)
        return JSONObject().put("type", "spells").put("v", "s17").put("s", JSONObject().put("lvl", 40).put("combat", false)
            .put("lines", JSONArray().put(JSONObject().put("k", 1).put("n", "General").put("i", 135757)))
            .put("items", items).put("win", win))
    }

    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }

    /** a canvas that counts the book's own scale() calls on it (an even shrink; the kit's art may flip or stretch on its own) */
    private class Counting(b: Bitmap) : Canvas(b) {
        var scales = 0
        override fun scale(sx: Float, sy: Float) { if (sx == sy && sx > 0.3f && sx < 0.999f) scales++; super.scale(sx, sy) }
    }

    private fun shot(v: View, w: Int, h: Int, name: String): Int {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        var scales = 0
        for (pass in 0..1) { val c = Counting(b); c.drawColor(Theme.ink); v.draw(c); scales += c.scales; ShadowLooper.idleMainLooper() }
        out?.let { d -> File(d, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return scales
    }

    private fun view(w: Int, h: Int, cast: (SpellsModel.Entry) -> Unit, wideRight: Int = 0): SpellbookView {
        val v = SpellbookView(app, onBind = { })
        v.onCast = cast
        v.wideRight = wideRight
        lay(v, w, h)
        v.update(SpellsModel.parse(doc())!!)
        return v
    }

    private fun tap(v: View, x: Float, y: Float) {
        v.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0))
        v.onTouchEvent(MotionEvent.obtain(0, 50, MotionEvent.ACTION_UP, x, y, 0))
    }

    @Test fun drawsAt960WithASpellChosenAndTouchFollowsTheScale() {
        val got = mutableListOf<SpellsModel.Entry>()
        val v = view(960, 720, { got += it })
        val scales = shot(v, 960, 720, "spellbook_960.png")
        assertTrue("960 wide: the room is drawn scaled from the 1240 frame", scales > 0)
        // Cast where it is drawn: the 1240 frame's point (740 + 40 + 100, its height - 85) at the scale 960 / 1240
        val s = 960f / 1240f
        val frameH = 720f / s
        tap(v, (740f + 40f + 100f) * s, (frameH - 85f) * s)
        assertEquals("one tap on the scaled Cast, the chosen spell", listOf(3562), got.map { it.spellId })
        // the same point unscaled is on the left page, not Cast
        tap(v, 740f + 40f + 100f, 720f - 85f)
        assertEquals(1, got.size)
    }

    @Test fun theThorIsNeverScaled() {
        val got = mutableListOf<SpellsModel.Entry>()
        val v = view(1240, 960, { got += it })
        assertEquals("1240: drawn exactly as before (no scale)", 0, shot(v, 1240, 960, "spellbook_1240.png"))
        tap(v, 740f + 40f + 100f, 960f - 85f)
        assertEquals(listOf(3562), got.map { it.spellId })
        // the 16:9 layout (single screen mode's DS menu) is never scaled either
        assertEquals(0, shot(view(1900, 935, { }, wideRight = 1240), 1900, 935, "spellbook_wide.png"))
    }

    @Test fun theGuardsHoldOnAnUnscaledNarrowBook() {
        // the 16:9 layout with a left column narrower than the right page needs (a book 900 px wide, never scaled): w - 994 < 0
        val v = view(960, 935, { }, wideRight = 900)
        assertEquals(0, shot(v, 960, 935, "spellbook_guard_900.png"))
        // and the Pocket DS's 1024 (the name's width 30: the one-line cut, no two-line layout)
        val p = view(1024, 768, { })
        assertFalse("1024 draws", shot(p, 1024, 768, "spellbook_1024.png") < 0)
    }
}

package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.View
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * THE QUESTS ROOM'S TAB ROW HAS L AND R AT ITS ENDS (the user, 2026-11-30: "After tabs like polestar get added to the quest room then
 * there also needs to be the L and R glyphs at the top like with other rooms"). The room draws its own row (Quests, and Polestar while its
 * tab can show); it kept no room at its ends and drew no glyphs. Now [UiKit.TAB_END_W] is free at each end and the shoulder glyphs stand
 * there (UiKit.tabEnds, the 15 Oct house rule), whenever the row has more than one tab - and the plain header again when Polestar goes.
 * With ADDON_OPEN_SHOTS_DIR set the room is written as a shot; the glyphs need the kit (THEME_ART_ROOT, else the usual runtime art).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QuestsTabEndsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val out: File? = System.getenv("ADDON_OPEN_SHOTS_DIR")?.let { File(it) }
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val artRoot = (System.getenv("THEME_ART_ROOT") ?: "E:/wow-build/runtime-art/r1/files").let { File(it) }

    private fun art(root: File?) {
        val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, root)
        UiKit.root = UiKit.root
        for (n in listOf("castCache", "castMissing")) when (val o = UiKit::class.java.getDeclaredField(n).apply { isAccessible = true }.get(UiKit)) {
            is MutableMap<*, *> -> o.clear(); is MutableSet<*> -> o.clear()
        }
        Icons.refresh()
    }

    @After fun forget() { Settings.polestarGuide = null; art(null) }

    private fun guide() = JSONObject().put("type", "pguide").put("v", "pg2").put("have", true).put("gid", "forever/alliance/1-10/elwynn")
        .put("gs", 444).put("t", "Elwynn Forest").put("z", "Elwynn Forest").put("zm", 1429).put("lo", 1).put("hi", 10).put("n", 10).put("dn", 3)
        .put("tt", 10).put("sk", true).put("u", 1).put("tb", true).put("s", 4).put("l", 4).put("st", "dddluuuuuu")
    private fun steps() = JSONObject().put("type", "pgsteps").put("gs", 444).put("n", 10).put("o", 1)
        .put("t", JSONArray((1..10).map { "Step $it" }))
    private fun quests() = JSONObject().put("type", "quests").put("n", 2).put("max", 25).put("list", JSONArray()
        .put(JSONObject().put("id", 7).put("title", "Kobold Camp Cleanup").put("zone", "Elwynn Forest").put("level", 2))
        .put(JSONObject().put("id", 33).put("title", "Wolves Across the Border").put("zone", "Elwynn Forest").put("level", 2)))

    private fun room(polestar: Boolean): QuestsView {
        HomeSettings.init(app); Settings.init(app)
        Settings.polestarGuide = if (polestar) PolestarGuide.ON else PolestarGuide.OFF
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val content = FrameLayout(act); act.setContentView(content)
        val q = QuestsView(app, { null }, { })
        content.addView(q, FrameLayout.LayoutParams(-1, -1))
        q.update(quests())
        if (polestar) for (d in listOf(guide(), steps())) q.onPolestarDoc(d)
        q.onShown()
        return q
    }

    private fun render(q: QuestsView): Bitmap {
        ShadowLooper.idleMainLooper()
        q.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        q.layout(0, 0, W, H)
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink); q.draw(c)
        return b
    }

    @Suppress("UNCHECKED_CAST")
    private fun tabs(q: QuestsView): List<RectF> =
        (QuestsView::class.java.getDeclaredField("tabHits").apply { isAccessible = true }.get(q) as List<Pair<RectF, Int>>).map { it.first }

    /** pixels in [r] unlike the header's own ground (sampled at its far left) */
    private fun inked(b: Bitmap, r: RectF): Int {
        val ground = b.getPixel(2, 10)
        var n = 0
        for (x in r.left.toInt().coerceAtLeast(0) until r.right.toInt().coerceAtMost(W)) for (y in r.top.toInt() until r.bottom.toInt())
            if (b.getPixel(x, y) != ground) n++
        return n
    }

    @Test fun polestarTabRowHasLAndRAtItsEnds() {
        assumeTrue("the kit's glyphs ($artRoot)", File(artRoot, "ui/kit/pad_gen_lshoulder.png").canRead())
        art(artRoot)
        val q = room(polestar = true)
        assertTrue(q.psShows())
        val b = render(q)
        out?.let { d -> d.mkdirs(); File(d, "quests_tab_row_polestar_lr.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val t = tabs(q)
        assertEquals("Quests and Polestar", 2, t.size)
        // room for the glyphs at each end, as every tabbed room keeps
        assertTrue("TAB_END_W free left of the first tab (${t[0].left})", t[0].left >= UiKit.TAB_END_W)
        val l = RectF(t[0].left - UiKit.TAB_END_W, t[0].top, t[0].left, t[0].bottom)
        val r = RectF(t[1].right, t[1].top, t[1].right + UiKit.TAB_END_W, t[1].bottom)
        assertTrue("L drawn left of Quests", inked(b, l) > 200)
        assertTrue("R drawn right of Polestar", inked(b, r) > 200)
    }

    /** Polestar gone (Quest tracking Vanilla): one tab = the plain header, no row, no glyphs */
    @Test fun oneTabIsThePlainHeader() {
        art(if (File(artRoot, "ui/kit/pad_gen_lshoulder.png").canRead()) artRoot else null)
        val q = room(polestar = false)
        render(q)
        assertTrue("no tab row", tabs(q).isEmpty())
    }
}

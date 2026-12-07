package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import org.json.JSONObject
import org.junit.After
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
 * A MOCKUP ONLY, NOTHING BUILT (the user, 2026-12-07: "the binding menu in general is feeling congested, maybe we should combine the
 * general, professions and mounts into one tab similar to the other menu?"). The "other menu" is this chooser's own Extra tab: ONE tab
 * whose entries sit under folding category headers (Commands / DS Forever / Controller / Items: p58, the AH's folds). The mockup gives
 * General, Professions and Mounts the same treatment: one tab (the class's picture, word "General") with three folding headers, each
 * open over its icon grid. The real room renders the "before" shots and the room around the mockup; only the chooser's tab row and
 * body are painted by this test, from the kit's own pieces (UiKit.menu / smallTab / ahNav, the Bags slot tiles).
 * MERGE_TABS_SHOTS_DIR: the pictures (nothing is written without it).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MergeTabsMockupTest {
    private val out: File? = System.getenv("MERGE_TABS_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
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

    private fun room(): ControllerView {
        val v = ControllerView(app, { true })
        val book = SpellsModel.parse(JSONObject(ChooserGridShotsTest.BOOK))!!
        v.update(book)
        v.onPadMap(PadMapModel.parse(JSONObject(map))!!)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        return v
    }

    private fun ctl(list: String, id: String?, row: Int = 1, xo: String? = null): PadMapModel.Ctl {
        val ch = JSONObject().put("list", list).put("row", row)
        id?.let { ch.put("id", it) }
        val c = JSONObject("""{"on":true,"focus":"buttons","set":1,"shown":1,"pos":4,"page":1,"view":"normal","top":"normal",
            "lay":"swap","tcur":1}""").put("chooser", ch)
        xo?.let { c.put("xo", it) }
        return PadMapModel.parseCtl(JSONObject().put("type", "padtabctl").put("v", "p69").put("c", c))!!
    }

    private fun render(v: View, extra: ((Canvas) -> Unit)? = null): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b)); v.draw(Canvas(b))
        extra?.invoke(Canvas(b))
        return b
    }
    private fun save(b: Bitmap, name: String) { out?.let { d -> File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }

    // ---------------------------------------------------------------- the mockup's painting (the chooser's own geometry, PadTabPage)

    private val box = RectF(740f + 10f, 166f, w - 16f, h - 12f)                 // PadTabPage.chooserBox
    private val gaps = UiKit.TabGaps(vertical = false, gap = 40f, rest = 8f)
    private val tilePaints = BagsView.Paints()
    private val pBmp = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pArrow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private class Sec(val word: String, val icons: List<Int>, val open: Boolean)

    private fun mock(c: Canvas, secs: List<Sec>, headName: String?, cursor: Pair<Int, Int>) {
        c.drawRect(740f + 2f, 158f, w - 8f, h - 4f, Paint().apply { color = if (Theme.classic) Color.rgb(18, 14, 9) else Theme.raised })
        val inner = UiKit.menu(c, box, solid = true)
        // the header line: the highlighted thing's name (gold), the rule under it
        val np = UiKit.bodyPaint(if (headName == null) 28f else 32f, if (headName == null) Theme.dim else Theme.gold)
        c.drawText(Tr.t(headName ?: "General"), inner.left + 22f, box.top + 40f - (np.ascent() + np.descent()) / 2f, np)
        UiKit.divider(c, inner.left + 16f, box.top + 72f, inner.right - 16f, box.top + 72f)
        // FOUR tabs: Spells, General (+ Professions + Mounts), Extra, Macros - the merged one open
        val icons = listOf(UiKit.tex("ricon_spellbook"), Icons.get(136048), UiKit.tex("ricon_controller"), UiKit.tex("ricon_macros") ?: Icons.get(134400))
        val tr = gaps.row(4, inner.left + 8f - UiKit.TAB_END_W + 42f, inner.right - 8f + UiKit.TAB_END_W - 42f, box.top + 78f, 84f, 84f, 1, View(app))
            .map { PadDiamonds.rect(ChooserTabs.square(it.left, it.top, it.right, it.bottom)) }
        for (i in 0 until 4) UiKit.smallTab(c, tr[i], icons[i], i == 1)
        UiKit.tabEnds(c, tr.first(), tr.last(), room = 42f, size = 40f)
        UiKit.moveArrows(c, tr[1], left = true, right = true, alpha = 150, words = false)
        // the body: each section's folding header (Extra's look: the triangle, the word, the count), then its icon grid when open
        val view = RectF(inner.left, box.top + 78f + 98f, inner.right, box.bottom - 112f)
        c.save(); c.clipRect(view)
        var y = view.top + 4f
        val t = ChooserGrid.tile(view.width())
        var focus: RectF? = null
        for ((si, s) in secs.withIndex()) {
            val hr = RectF(view.left + 6f, y, view.right - 6f, y + ChooserGrid.HEAD_H)
            UiKit.ahNav(c, hr, "", selected = false)
            val ax = hr.left + 30f; val ay = hr.centerY()
            val path = Path()
            if (!s.open) { path.moveTo(ax - 7f, ay - 11f); path.lineTo(ax + 8f, ay); path.lineTo(ax - 7f, ay + 11f) }
            else { path.moveTo(ax - 11f, ay - 7f); path.lineTo(ax + 11f, ay - 7f); path.lineTo(ax, ay + 8f) }
            path.close(); pArrow.color = Theme.gold; c.drawPath(path, pArrow)
            val hp = UiKit.bodyPaint(28f, if (s.open) Color.WHITE else Theme.gold)
            c.drawText(Tr.t(s.word), hr.left + 54f, hr.centerY() - (hp.ascent() + hp.descent()) / 2f, hp)
            val cp = UiKit.numberPaint(24f, Theme.dim).apply { textAlign = Paint.Align.RIGHT }
            c.drawText(s.icons.size.toString(), hr.right - 22f, hr.centerY() - (cp.ascent() + cp.descent()) / 2f, cp)
            if (cursor.first == si && cursor.second < 0) focus = hr
            y = hr.bottom + 4f
            if (!s.open) continue
            for ((k, icon) in s.icons.withIndex()) {
                val x = view.left + ChooserGrid.EDGE + (k % ChooserGrid.COLS) * (t + ChooserGrid.GAP)
                val ty = y + ChooserGrid.EDGE * 0.5f + (k / ChooserGrid.COLS) * (t + ChooserGrid.GAP)
                val r = RectF(x, ty, x + t, ty + t)
                BagsView.drawSlot(c, r, null, tilePaints)
                Icons.get(icon)?.let { c.drawBitmap(it, null, RectF(r.left + 5f, r.top + 5f, r.right - 5f, r.bottom - 5f), pBmp) }
                if (cursor.first == si && cursor.second == k) focus = r
            }
            y += ChooserGrid.EDGE + ((s.icons.size + ChooserGrid.COLS - 1) / ChooserGrid.COLS) * (t + ChooserGrid.GAP)
        }
        focus?.let { UiKit.slotFocus(c, it) }
        c.restore()
        UiKit.hints(c, box.right - 28f, box.bottom - 50f, "A" to (if (cursor.second < 0) "Close" else "Choose"), "B" to "Back")
    }

    @Test fun shots() {
        if (out == null) return
        val v = room()
        // BEFORE: the six tabs, General / Professions / Mounts each a tab of its own (Mounts p67)
        v.onPadTabCtl(ctl("general", "6603", 1)); save(render(v), "before_1_general")
        v.onPadTabCtl(ctl("professions", "3273", 2)); save(render(v), "before_2_professions")
        v.onPadTabCtl(ctl("mounts", null, 1)); save(render(v), "before_3_mounts")
        // the "other menu": Extra, one tab with folding categories
        v.onPadTabCtl(ctl("extra", "ASSIST", 3, xo = "cmd")); save(render(v), "reference_extra_tab_folds")
        // AFTER (mockup): one General tab, three folding sections, all open; then Professions folded; then the cursor on a header
        val gen = Sec("General", listOf(135641, 132261), true)
        val prof = listOf(133971, 135966, 136245)
        val mounts = listOf(132261, 132261, 132224)
        save(render(v) { c -> mock(c, listOf(gen, Sec("Professions", prof, true), Sec("Mounts", mounts, true)), "Auto Attack", 0 to 0) },
            "after_1_general_merged")
        save(render(v) { c -> mock(c, listOf(gen, Sec("Professions", prof, false), Sec("Mounts", mounts, true)), "Professions", 1 to -1) },
            "after_2_professions_folded")
        save(render(v) { c -> mock(c, listOf(Sec("General", listOf(135641, 132261), false), Sec("Professions", prof, false),
            Sec("Mounts", mounts, true)), "Swift Gray Wolf", 2 to 2) }, "after_3_mounts_open")
    }
}

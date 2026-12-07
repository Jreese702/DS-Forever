package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * feat/professions-pass (the user, 2026-12-07: "I HATE the collapsible tabs that we use in professions, they need to be better" and "when
 * inventory is full ... prompt the make inventory space screen ... an optional button at the top of it to swap to disenchant"). Renders
 * only, on the bottom screen (1240 x (1080 - Strip.HEIGHT); Make Space on the whole 1240 x 1080 as Interact draws it):
 *
 *  now_*         the Leatherworking page today: its collapsible category headings (all open; some folded, the cursor on a heading)
 *  tabs-options/ THREE MOCKUPS for the list pane, drawn into the real page (its search, detail and foot unchanged) - the user picks one:
 *                A_category_rail, B_filter_chips, C_search_first (nothing in the room changes until the pick)
 *  space_*       Make Space before a craft (Interact i182): the Disenchant button on top (cursor on it, cursor on the grid), and without it
 *
 * PROF_SHOTS_DIR = where the PNGs go (the mockups under its tabs-options/); PROF_ART_ROOT = an art root laid out like the app's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfessionsPassShotsTest {
    private val out: File? = System.getenv("PROF_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val SPLIT = 600f
    private val foot get() = H - RoomTabRow.DY - 158f          // the page's own foot (the page is drawn RoomTabRow.DY lower)

    private fun artRoot() {
        val root = System.getenv("PROF_ART_ROOT") ?: return
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root))
    }

    // ---------------------------------------------------------------- Leatherworking, as the add-on sends it

    private data class R(val id: Int, val name: String, val cat: Int, val diff: Int, val icon: Int, val n: Int = 0)
    private val cats = listOf(1 to "Materials", 2 to "Armor Kits", 3 to "Chest", 4 to "Hands", 5 to "Feet", 6 to "Legs", 7 to "Cloaks", 8 to "Bags")
    private val recipes = listOf(
        R(2881, "Light Leather", 1, 3, 134256, 4), R(3816, "Cured Light Hide", 1, 2, 134257, 2), R(3817, "Cured Medium Hide", 1, 1, 134257),
        R(2152, "Light Armor Kit", 2, 2, 133611, 5), R(2165, "Medium Armor Kit", 2, 0, 133612),
        R(7126, "Handstitched Leather Vest", 3, 3, 132724, 2), R(2160, "Embossed Leather Vest", 3, 1, 132719, 1), R(3762, "Hillman's Leather Vest", 3, 0, 132716),
        R(3756, "Embossed Leather Gloves", 4, 1, 132952, 1), R(3771, "Handstitched Leather Gloves", 4, 3, 132955),
        R(2149, "Handstitched Leather Boots", 5, 3, 132539, 3), R(2161, "Embossed Leather Boots", 5, 2, 132541),
        R(7953, "Handstitched Leather Pants", 6, 3, 134582, 1), R(9068, "Embossed Leather Pants", 6, 1, 134586),
        R(9058, "Handstitched Leather Cloak", 7, 3, 133762, 2), R(2162, "Embossed Leather Cloak", 7, 2, 133763),
        R(5244, "Small Leather Ammo Pouch", 8, 2, 133581, 1), R(2153, "Light Leather Quiver", 8, 2, 134407))

    private fun profDoc(): JSONObject {
        val lw = JSONObject().put("pos", 1).put("id", 165).put("name", "Leatherworking").put("icon", 133611).put("rank", 92).put("max", 150)
            .put("main", true).put("craft", true)
        val skin = JSONObject().put("pos", 2).put("id", 393).put("name", "Skinning").put("icon", 134366).put("rank", 110).put("max", 150).put("main", true)
        val cook = JSONObject().put("pos", 5).put("id", 185).put("name", "Cooking").put("icon", 133971).put("rank", 40).put("max", 75).put("craft", true)
        return JSONObject().put("type", "prof").put("v", "p29").put("list", JSONArray().put(lw).put(skin).put(cook))
            .put("open", 165).put("openListed", true).put("held", true).put("mode", "page").put("tabs", true)
            .put("ctl", JSONObject().put("page", 31).put("make:1", 5).put("space", 39))
            .put("pad", JSONObject().put("rows", JSONObject().put("prof", 1).put("profsel", 2).put("profopen", 3)))
    }

    private fun bookDoc(): JSONObject {
        val ca = JSONArray()
        for ((k, c) in cats.withIndex()) ca.put(JSONObject().put("id", c.first).put("name", c.second).put("ord", k))
        val ra = JSONArray()
        for (r in recipes) {
            val o = JSONObject().put("id", r.id).put("name", r.name).put("cat", r.cat).put("icon", r.icon).put("diff", r.diff).put("ups", 1)
                .put("n", r.n).put("multi", true).put("out", JSONObject().put("item", r.id + 100000).put("name", r.name).put("icon", r.icon)
                    .put("q", 1).put("min", 1).put("max", 1))
            if (r.id == 2152) o.put("reag", JSONArray().put(JSONObject().put("item", 2318).put("need", 1).put("name", "Light Leather").put("icon", 134256).put("cur", 9)))
                .put("tip", JSONArray().put(JSONObject().put("t", "Light Armor Kit")).put(JSONObject().put("t", "Use: Permanently increase the armor value of an item worn on the chest, legs, hands or feet by 8.").put("c", "00ff00")))
            ra.put(o)
        }
        return JSONObject().put("type", "profrec").put("id", 165).put("name", "Leatherworking").put("rank", 92).put("max", 150)
            .put("cats", ca).put("r", ra)
    }

    private fun lay(v: View, w: Int = W, h: Int = H) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }

    private fun field(v: Any, name: String) = ProfessionsView::class.java.getDeclaredField(name).apply { isAccessible = true }

    /** the real room on Leatherworking, Light Armor Kit chosen; [scroll] huge = the list pane left empty for a mockup */
    private fun room(folded: Set<Int> = emptySet(), scroll: Float = 0f): ProfessionsView {
        val now = System.currentTimeMillis()
        ProfessionsStore.onProf(profDoc(), now)
        ProfessionsStore.onBook(bookDoc(), now)
        val v = ProfessionsView(app)
        lay(v); ShadowLooper.idleMainLooper()
        ProfessionsView::class.java.getDeclaredMethod("goTo", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, 165)
        @Suppress("UNCHECKED_CAST")
        (field(v, "chosen").get(v) as HashMap<Int, Int>)[165] = 2152
        @Suppress("UNCHECKED_CAST")
        (field(v, "collapsed").get(v) as HashMap<Int, HashSet<Int>>)[165] = HashSet(folded)
        field(v, "listScroll").setFloat(v, scroll)
        lay(v)
        return v
    }

    private fun save(b: Bitmap, dir: File, name: String) {
        dir.mkdirs()
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun page(v: View, extra: (Canvas) -> Unit = {}): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (pass in 0 until 3) {                    // icons decode off the UI thread
            val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
            c.save(); c.translate(0f, RoomTabRow.DY); extra(c); c.restore()      // a mockup draws in the page's coordinates
            if (pass < 2) { Thread.sleep(150); ShadowLooper.idleMainLooper() }
        }
        return b
    }

    // ---------------------------------------------------------------- the pieces the mockups share (the room's own kit)

    private fun diff(d: Int) = when (d) { 0 -> Color.rgb(255, 128, 64); 1 -> Color.rgb(255, 255, 0); 2 -> Color.rgb(64, 191, 64); else -> Color.rgb(128, 128, 128) }

    /** one recipe line as the room draws it (its plate, icon, colour, [n]); [tag] = a small dim word at the right (the category) */
    private fun line(c: Canvas, box: RectF, r: R, chosen: Boolean, focus: Boolean, tag: String? = null, h: Float = box.height()) {
        UiKit.listLine(c, box, chosen)
        val s = minOf(64f, h - 24f)
        UiKit.slot(c, Icons.get(r.icon), box.left + 14f, box.centerY() - s / 2f, s)
        var right = box.right - 18f
        if (r.n > 0) {
            val pc = UiKit.numberPaint(26f, Color.WHITE).apply { textAlign = Paint.Align.RIGHT }
            c.drawText("[${r.n}]", right, box.centerY() - (pc.ascent() + pc.descent()) / 2f, pc)
            right -= pc.measureText("[${r.n}]") + 12f
        }
        if (tag != null) {
            val pt = UiKit.bodyPaint(19f, Theme.dim).apply { textAlign = Paint.Align.RIGHT }
            c.drawText(tag, right, box.centerY() - (pt.ascent() + pt.descent()) / 2f, pt)
            right -= pt.measureText(tag) + 12f
        }
        val x = box.left + 14f + s + 14f
        var p = UiKit.bodyPaint(25f, diff(r.diff))
        while (p.measureText(r.name) > right - x && p.textSize > 19f) p = UiKit.bodyPaint(p.textSize - 1f, diff(r.diff))
        var name = r.name
        while (p.measureText(name) > right - x && name.length > 4) name = name.dropLast(2) + "…"
        c.drawText(name, x, box.centerY() - (p.ascent() + p.descent()) / 2f, p)
        if (focus) UiKit.focus(c, box)
    }

    /** a controller hint at the pane's foot: glyphs and their word */
    private fun hint(c: Canvas, y: Float, vararg parts: Pair<List<String>, String>) {
        var x = 20f
        val p = UiKit.bodyPaint(21f, Theme.textDim)
        for ((glyphs, word) in parts) {
            for (g in glyphs) { UiKit.pad(c, g, x + 18f, y, 40f); x += 40f }
            c.drawText(word, x + 4f, y - (p.ascent() + p.descent()) / 2f, p)
            x += p.measureText(word) + 30f
        }
    }

    private fun label(c: Canvas, text: String) {
        // the option's name on the shot (not part of the design): a small tag at the top right of the page's header
        val p = UiKit.bodyPaint(22f, Theme.gold).apply { textAlign = Paint.Align.RIGHT }
        c.drawText(text, W - 470f, 40f - RoomTabRow.DY, p)
    }

    // A. CATEGORY RAIL: categories down a narrow rail at the left (the game's spellbook-tab feel); the recipes of the chosen one at the right.
    // D-pad Left / Right moves between rail and list; Up / Down on the rail changes the category at once; nothing ever folds. (LB / RB
    // stay the profession tabs, Y Track, X Create: the list uses the D-pad only.)
    private fun optionRail(c: Canvas) {
        val top = 156f; val bot = foot - 50f
        val railR = 196f
        val chosenCat = 2
        var y = top
        for ((id, name) in cats) {
            val r = RectF(8f, y, railR, y + 58f)
            UiKit.listLine(c, r, id == chosenCat)
            val n = recipes.count { it.cat == id }
            val pn = UiKit.bodyPaint(23f, if (id == chosenCat) Theme.gold else Theme.text)
            c.drawText(name, r.left + 14f, r.centerY() - (pn.ascent() + pn.descent()) / 2f, pn)
            val pc = UiKit.numberPaint(20f, Theme.dim).apply { textAlign = Paint.Align.RIGHT }
            c.drawText("$n", r.right - 12f, r.centerY() - (pc.ascent() + pc.descent()) / 2f, pc)
            y += 64f
        }
        UiKit.paneDivider(c, railR + 8f, top, bot)
        val list = recipes.filter { it.cat == chosenCat } + recipes.filter { it.cat == 1 }.take(0)
        y = top
        for (r in list) { line(c, RectF(railR + 18f, y, SPLIT - 16f, y + 84f), r, r.id == 2152, r.id == 2152); y += 90f }
        hint(c, foot - 22f, listOf("gen_up", "gen_down") to "Category", listOf("gen_left", "gen_right") to "Rail / list")
        label(c, "Option A: category rail")
    }

    // B. FILTER CHIPS: one row of chips over ONE flat list (All first); Up from the top line reaches the chips, Left / Right steps them,
    // the list follows. Each line says its
    // category in small words when All is on; nothing folds.
    private fun optionChips(c: Canvas) {
        val top = 156f
        val chips = listOf("All") + cats.map { it.second }
        var x = 12f; var y = top
        val p = UiKit.bodyPaint(22f)
        for ((k, ch) in chips.withIndex()) {
            val w = p.measureText(ch) + 40f
            if (x + w > SPLIT - 16f) { x = 12f; y += 56f }
            val r = RectF(x, y, x + w, y + 48f)
            UiKit.listLine(c, r, k == 0)
            val pc = UiKit.bodyPaint(22f, if (k == 0) Theme.gold else Theme.textDim).apply { textAlign = Paint.Align.CENTER }
            c.drawText(ch, r.centerX(), r.centerY() - (pc.ascent() + pc.descent()) / 2f, pc)
            x += w + 8f
        }
        y += 62f
        UiKit.paneRule(c, 12f, y - 6f, SPLIT - 16f)
        c.save(); c.clipRect(RectF(0f, y, SPLIT - 8f, foot - 50f))
        for (r in recipes.filter { it.cat <= 3 }) {
            line(c, RectF(12f, y, SPLIT - 20f, y + 80f), r, r.id == 2152, r.id == 2152, tag = cats.first { it.first == r.cat }.second)
            y += 86f
        }
        c.restore()
        hint(c, foot - 22f, listOf("gen_up") to "To the chips", listOf("gen_left", "gen_right") to "Filter")
        label(c, "Option B: filter chips")
    }

    // C. SEARCH FIRST: the cursor starts in the search box (A = keyboard, X = voice); under it the recipes you can make now as a row of
    // icons, then ONE list with thin category lines that never fold (Left / Right on a line jumps to the next / previous category).
    private fun optionSearch(c: Canvas) {
        UiKit.focus(c, RectF(16f, 74f, SPLIT - 134f, 146f))
        var y = 160f
        val ps = UiKit.bodyPaint(21f, Theme.textDim)
        c.drawText("Can make now", 16f, y + 20f, ps)
        y += 32f
        val make = recipes.filter { it.n > 0 }.sortedBy { it.diff }.take(6)
        for ((k, r) in make.withIndex()) {
            UiKit.slot(c, Icons.get(r.icon), 16f + k * 92f, y, 76f, count = r.n)
        }
        y += 92f
        c.save(); c.clipRect(RectF(0f, y, SPLIT - 8f, foot - 50f))
        var last = -1
        for (r in recipes.sortedWith(compareBy({ it.cat }, { it.diff }))) {
            if (r.cat != last) {
                last = r.cat
                val pl = UiKit.bodyPaint(21f, Theme.gold)
                c.drawText(cats.first { it.first == r.cat }.second, 16f, y + 24f, pl)
                UiKit.paneRule(c, 24f + pl.measureText(cats.first { it.first == r.cat }.second), y + 16f, SPLIT - 20f)
                y += 34f
            }
            line(c, RectF(12f, y, SPLIT - 20f, y + 76f), r, r.id == 2152, false)
            y += 80f
        }
        c.restore()
        hint(c, foot - 22f, listOf("rev_a") to "Type", listOf("rev_x") to "Speak", listOf("gen_left", "gen_right") to "Next category")
        label(c, "Option C: search first")
    }

    @Test fun professionsPassShots() {
        assumeTrue(out != null)
        artRoot(); Tr.init(app); Settings.init(app)
        Tr.setChoice(app, "en")
        // today's page: every category open; then folded with the cursor on a heading
        save(page(room()), out!!, "now_all_open")
        save(page(room(folded = setOf(1, 3, 4, 5, 6))), out, "now_some_folded")
        // the three mockups (the list pane only; the room's search, detail and foot are the real ones)
        val opts = File(out, "tabs-options")
        save(page(room(scroll = 1e6f)) { optionRail(it) }, opts, "A_category_rail")
        save(page(room(scroll = 1e6f)) { optionChips(it) }, opts, "B_filter_chips")
        save(page(room(scroll = 1e6f)) { optionSearch(it) }, opts, "C_search_first")
        // Make Space before a craft (Interact i182)
        for ((name, de, cur) in listOf(Triple("space_disenchant_focused", true, "lootde"), Triple("space_disenchant_grid", true, "bag 0 3 4865"),
                                       Triple("space_no_disenchant", false, "bag 0 1 2589"), Triple("space_fr", true, "lootde"))) {
            Tr.setChoice(app, if (name.endsWith("_fr")) "fr" else "en")
            val v = room()
            val iv = InteractView(app); iv.dryRun = true
            iv.update(craftDoc(iv, de, cur), true)
            lay(iv, W, 1080)
            val b = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
            for (pass in 0 until 4) {
                val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c); iv.draw(c)
                if (pass < 3) { Thread.sleep(150); ShadowLooper.idleMainLooper() }
            }
            save(b, out, name)
        }
        Tr.setChoice(app, "auto")
    }

    private fun craftDoc(v: InteractView, de: Boolean, cur: String): JSONObject {
        fun bi(slot: Int, id: Int, icon: Int, q: Int, n: Int = 1, name: String) =
            JSONObject().put("bag", 0).put("slot", slot).put("id", id).put("icon", icon).put("quality", q).put("count", n).put("name", name)
        val bp = JSONArray().put(bi(1, 2589, 132889, 1, 12, "Linen Cloth")).put(bi(2, 2318, 134256, 1, 9, "Light Leather"))
            .put(bi(3, 4865, 133718, 0, 3, "Ruined Pelt")).put(bi(4, 5191, 135274, 3, 1, "Cruel Barb")).put(bi(5, 2934, 134355, 0, 5, "Ruined Leather Scraps"))
            .put(bi(6, 4306, 132903, 1, 4, "Silk Cloth")).put(bi(7, 2672, 133974, 1, 2, "Stringy Wolf Meat")).put(bi(8, 858, 134831, 1, 3, "Lesser Healing Potion"))
            .put(bi(9, 5498, 134096, 2, 1, "Small Lustrous Pearl")).put(bi(10, 3164, 134132, 1, 2, "Discolored Worg Heart"))
        for (s in 11..16) bp.put(bi(s, 7000 + s, 133784 + s, 0, 1, "Junk $s"))
        val sp = JSONObject().put("bags", JSONArray().put(JSONObject().put("bag", 0).put("name", "Backpack").put("slots", 16).put("items", bp)))
            .put("cells", JSONObject().put("0", JSONObject().put("look", 30).put("del", 31).put("rare", 32)))
            .put("act", JSONObject().put("back", 20).put("no", 21).also { if (de) it.put("de", 22) }).put("delete", true)
        val craft = JSONObject().put("space", sp).put("name", "Light Armor Kit").put("icon", 133611).put("q", 1).put("count", 1)
            .put("title", "Light Armor Kit").put("prof", "Leatherworking")
        if (de) craft.put("de", true)
        val gn = InteractView::class.java.getDeclaredMethod("gameNow").apply { isAccessible = true }
        return JSONObject().put("type", "interact").put("iv", "i182").put("mode", true).put("holder", "npc").put("under", "professions")
            .put("craft", craft).put("nav", JSONObject().put("on", true).put("cur", cur).put("n", 1))
            .put("_gt", gn.invoke(v) as Long).put("pad", JSONObject().put("rows", JSONObject().put("ibuy", 15).put("iact", 14).put("ipick", 13)))
    }
}

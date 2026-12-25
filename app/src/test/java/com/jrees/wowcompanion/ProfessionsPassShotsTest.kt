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
 * feat/professions-pass (the user, 2026-12-07: "I HATE the collapsible tabs that we use in professions", then option A of three mockups:
 * "a but also let me mark favorites"; and "when inventory is full ... prompt the make inventory space screen ... an optional button at the
 * top of it to swap to disenchant"). Renders only, on the bottom screen (1240 x (1080 - Strip.HEIGHT); Make Space on the whole
 * 1240 x 1080 as Interact draws it):
 *
 *  rail_*   the Professions page with its CATEGORY RAIL: Armor Kits shown (a favorite's star), the cursor on the rail, Favorites with
 *           two marked recipes, Favorites empty (its hint), French and Spanish
 *  space_*  Make Space before a craft (Interact i182): the Disenchant button on top (cursor on it, cursor on the grid), and without it
 *
 * PROF_SHOTS_DIR = where the PNGs go; PROF_ART_ROOT = an art root laid out like the app's (ui/kit, fonts, icons.pak).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfessionsPassShotsTest {
    private val out: File? = System.getenv("PROF_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private var padN = 0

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
            .put("ctl", JSONObject().put("page", 31).put("make:1", 5).put("space", 38).put("fav", 39))
            .put("pad", JSONObject().put("rows", JSONObject().put("prof", 1).put("profsel", 2).put("profopen", 3)))
    }

    private fun bookDoc(fav: List<Int>): JSONObject {
        val ca = JSONArray()
        for ((k, c) in cats.withIndex()) ca.put(JSONObject().put("id", c.first).put("name", c.second).put("ord", k))
        val ra = JSONArray()
        for ((k, r) in recipes.withIndex()) {
            val o = JSONObject().put("id", r.id).put("name", r.name).put("cat", r.cat).put("icon", r.icon).put("diff", r.diff).put("ups", 1)
                .put("n", r.n).put("multi", true).put("slot", k + 1).put("out", JSONObject().put("item", r.id + 100000).put("name", r.name).put("icon", r.icon)
                    .put("q", 1).put("min", 1).put("max", 1))
            if (r.id == 2152) o.put("reag", JSONArray().put(JSONObject().put("item", 2318).put("need", 1).put("name", "Light Leather").put("icon", 134256).put("cur", 9)))
                .put("tip", JSONArray().put(JSONObject().put("t", "Light Armor Kit")).put(JSONObject().put("t", "Use: Permanently increase the armor value of an item worn on the chest, legs, hands or feet by 8.").put("c", "00ff00")))
            ra.put(o)
        }
        val p = JSONObject().put("type", "profrec").put("id", 165).put("name", "Leatherworking").put("rank", 92).put("max", 150)
            .put("cats", ca).put("r", ra)
        if (fav.isNotEmpty()) p.put("fav", JSONArray(fav))
        return p
    }

    private fun lay(v: View, w: Int = W, h: Int = H) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }

    private fun field(name: String) = ProfessionsView::class.java.getDeclaredField(name).apply { isAccessible = true }

    /** the real room on Leatherworking, Light Armor Kit chosen; [rail] = the rail entry shown (null: the chosen recipe's category) */
    private fun room(fav: List<Int> = listOf(2152, 9058), rail: Int? = null): ProfessionsView {
        val now = System.currentTimeMillis()
        ProfessionsStore.onProf(profDoc(), now)
        ProfessionsStore.onBook(bookDoc(fav), now)
        val v = ProfessionsView(app)
        v.tapSink = { true }                                  // a render: nothing reaches a game
        lay(v); ShadowLooper.idleMainLooper()
        ProfessionsView::class.java.getDeclaredMethod("goTo", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, 165)
        @Suppress("UNCHECKED_CAST")
        (field("chosen").get(v) as HashMap<Int, Int>)[165] = 2152
        @Suppress("UNCHECKED_CAST")
        if (rail != null) (field("railAt").get(v) as HashMap<Int, Int>)[165] = rail
        page(v)
        if (field("level").getInt(v) == 1) { v.onPad(JSONObject().put("type", "profpad").put("k", "PAD1").put("n", ++padN)); ShadowLooper.idleMainLooper() }   // the entry open
        lay(v)
        return v
    }

    private fun press(v: ProfessionsView, k: String) {
        page(v)
        v.onPad(JSONObject().put("type", "profpad").put("k", k).put("n", ++padN))
    }

    private fun save(b: Bitmap, name: String) {
        out!!.mkdirs()
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun page(v: View): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (pass in 0 until 3) {                    // icons decode off the UI thread
            lay(v)
            val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
            if (pass < 2) { Thread.sleep(150); ShadowLooper.idleMainLooper() }
        }
        return b
    }

    @Test fun professionsPassShots() {
        assumeTrue(out != null)
        artRoot(); Tr.init(app); Settings.init(app)
        Tr.setChoice(app, "en")
        // THE CATEGORY RAIL: the chosen recipe's category (Armor Kits), its favorite starred, the cursor on the recipe
        save(page(room()), "rail_armor_kits")
        // the cursor on the rail (Left), then Up: Materials shown at once
        room().also { v -> press(v, "PAD2"); press(v, "PADDUP"); save(page(v), "rail_cursor_on_rail") }
        // Favorites: the two marked recipes (Light Armor Kit, Handstitched Leather Cloak)
        save(page(room(rail = ProfessionsModel.FAVORITES)), "rail_favorites")
        // Favorites with none: the hint, the cursor on the entry
        room(fav = emptyList(), rail = ProfessionsModel.FAVORITES).also { v -> save(page(v), "rail_favorites_empty") }
        for (lang in listOf("fr", "es")) {
            Tr.setChoice(app, lang)
            room(fav = emptyList(), rail = ProfessionsModel.FAVORITES).also { v -> save(page(v), "rail_favorites_empty_$lang") }
        }
        Tr.setChoice(app, "en")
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
                val c = Canvas(b); c.drawColor(Theme.ink); lay(v); v.draw(c); iv.draw(c)
                if (pass < 3) { Thread.sleep(150); ShadowLooper.idleMainLooper() }
            }
            save(b, name)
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

package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * THE COLLECTIONS ROOM, THE OFF-DEVICE RENDER (the user, 2026-12-08: "We need to develope the collection and legacy talent pages."; picks
 * "Own room, all tabs" and "List + details"). The room drawn from a `coll` document in the add-on's own form (tools/test_collections.py
 * makes the same parts); names and icons are this client's own (the study's mock-ups), what is collected is made up for the picture.
 * One shot per tab, the Favorites-only filter, a mount the game refuses here, and the Game window button's refusal. Shots only when
 * COLL_SHOTS_DIR is set (COLL_ART_ROOT = an art root laid out like the app's); the cursor checks run always.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CollectionsShotsTest {
    private val out: File? = System.getenv("COLL_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    private fun art() {
        System.getenv("COLL_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
    }

    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
    }

    private fun settle() { for (i in 0 until 30) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }

    private fun shot(v: View, name: String) {
        val d = out ?: return
        lay(v); settle()
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (pass in 0 until 3) {                    // icons decode on first ask
            v.draw(Canvas(b))
            if (pass < 2) { Thread.sleep(150); settle() }
        }
        d.mkdirs()
        File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // ---------------------------------------------------------------- the document (the add-on's form)

    private fun mount(id: Int, n: String, i: Int, fav: Boolean = false, s: String? = null, d: String? = null) =
        JSONObject().put("id", id).put("n", n).put("i", i).put("sp", 1000 + id).apply { if (fav) put("f", true); s?.let { put("s", it) }; d?.let { put("d", it) } }

    private fun doc(): JSONObject {
        val m = JSONArray()
        listOf(mount(1, "Black Stallion", 132251, fav = true, s = "Vendor: Katie Hunter\nZone: Elwynn Forest", d = "The black stallion is a favorite of Stormwind's riders."),
            mount(2, "Brown Horse", 132261, s = "Vendor: Katie Hunter"), mount(3, "Chestnut Mare", 132261), mount(4, "Emerald Raptor", 132253),
            mount(5, "Gray Ram", 132248), mount(6, "Pinto Horse", 132261, fav = true), mount(7, "Red Mechanostrider", 132247),
            mount(8, "Skeletal Horse", 132264), mount(9, "Striped Frostsaber", 132267, s = "Vendor: Lelanai"), mount(10, "Tiger", 132242),
            mount(11, "Black Wolf", 132224)).sortedBy { it.getString("n") }.forEach { m.put(it) }
        val ms = JSONObject().put("a", 6).put("x", JSONArray().put(JSONArray().put(9).put("You can't mount here.")))
        val p = JSONArray()
            .put(JSONObject().put("g", "BattlePet-0-1").put("n", "Bolt").put("sn", "Mechanical Squirrel").put("i", 132599).put("f", true).put("lv", 1).put("s", "Profession: Engineering"))
            .put(JSONObject().put("g", "BattlePet-0-2").put("n", "Cat").put("i", 132599).put("lv", 1).put("s", "Vendor: Donni Anthania"))
            .put(JSONObject().put("g", "BattlePet-0-3").put("n", "Snowshoe Rabbit").put("i", 132599).put("lv", 1).put("s", "Vendor: Yarlyn Amberstill"))
        val ps = JSONObject().put("a", "BattlePet-0-2").put("ul", true).put("x", JSONArray().put(JSONArray().put("BattlePet-0-3").put("You can't do that right now.")))
        val toyIds = listOf(134334, 134249, 135863, 135850, 133866, 133942, 236362, 441148, 463544, 236409, 135630, 135463, 132129, 134331)
        val toyNames = listOf("Orb of Deception", "Elune's Lantern", "Snowmaster 9000", "Winter Veil Disguise Kit", "World Enlarger",
            "Piccolo of the Flaming Fire")
        val tl = JSONArray()
        for ((k, ic) in toyIds.withIndex()) {
            val o = JSONObject().put("id", 2000 + k).put("n", toyNames.getOrElse(k) { "Toy ${k + 1}" }).put("i", ic)
            if (k < 6) o.put("h", true)
            if (k == 1) o.put("f", true).put("tl", JSONArray().put("Use: Summons a lantern of Elune's light.").put("1 hour cooldown"))
            tl.put(o)
        }
        val t = JSONObject().put("n", 21).put("fl", toyIds.size).put("l", tl)
        val h = JSONObject().put("on", true).put("l", JSONArray()
            .put(JSONObject().put("id", 1).put("n", "Bloodied Arcanite Reaper").put("i", 132395).put("h", true).put("s", "Vendor: Krom Stoutarm"))
            .put(JSONObject().put("id", 2).put("n", "Tattered Dreadmist Mantle").put("i", 135060).put("s", "Vendor: Krom Stoutarm")))
        val slots = listOf("Head" to 3, "Shoulder" to 2, "Back" to 4, "Chest" to 9, "Shirt" to 2, "Tabard" to 1, "Wrist" to 3, "Hands" to 5,
            "Waist" to 4, "Legs" to 6, "Feet" to 5, "Main Hand" to 7)
        val icons = listOf(132724, 132719, 132716, 132629, 132644, 132760, 132633, 132638, 132646)
        val a = JSONArray()
        for ((k, s) in slots.withIndex()) {
            val l = JSONArray()
            for (j in 0 until s.second) l.put(JSONArray().put(100 * k + j).put(icons[(k + j) % icons.size]))
            val o = JSONObject().put("c", k + 1).put("n", s.first).put("k", s.second).put("l", l)
            if (s.first == "Chest") o.put("w", JSONArray().put(100 * k))
            a.put(o)
        }
        val str = JSONObject().put("MOUNTS", "Mounts").put("PETS", "Pets").put("TOY_BOX", "Toy Box").put("HEIRLOOMS", "Heirlooms").put("WARDROBE", "Appearances")
        val c = JSONObject().put("m", m).put("ms", ms).put("p", p).put("ps", ps).put("t", t).put("h", h).put("a", a)
            .put("ctl", JSONObject().put("held", true).put("want", true).put("n", 1)).put("str", str)
            .put("keys", JSONObject().put("row", "coll").put("on", true).put("cols", JSONObject().put("sum", 0).put("fav", 1).put("rnd", 2)
                .put("use", 3).put("km", 4).put("kp", 5).put("kt", 6).put("h0", 7).put("t0", 12).put("o0", 22).put("rp", 32)))
        return JSONObject().put("type", "coll").put("v", "co1").put("c", c)
    }

    private fun room(): CollectionsView = CollectionsView(app).apply { onDoc(doc(), live = false) }

    /** the add-on's echo of a pick (co2), as its `coll` part `sel` */
    private fun echo(v: CollectionsView, k: String, id: Any, armed: Int? = null) =
        v.onDoc(JSONObject().put("type", "coll").put("c", JSONObject().put("sel", JSONObject().put("k", k).put("id", id)
            .apply { armed?.let { put("armed", it) } })), live = false)

    private fun keys(v: CollectionsView, vararg k: String) { for (x in k) v.onKey(x) }

    // ---------------------------------------------------------------- the cursor (always)

    @Test fun theCursorWalksTheRoom() {
        val v = room()
        assertEquals(CollectionsModel.Tab.MOUNTS, v.tab)
        assertTrue("B at the list leads Home", v.bLeadsHome())
        keys(v, "PADDUP")
        assertEquals(CollectionsView.Zone.FILTER, v.zone)
        assertFalse("B at the box only backs out", v.bLeadsHome())
        keys(v, "PAD2")
        assertEquals(CollectionsView.Zone.LIST, v.zone)
        keys(v, "PADDRIGHT")
        assertEquals("right from a list: the buttons", CollectionsView.Zone.BUTTON, v.zone)
        keys(v, "PADRSHOULDER")
        assertEquals(CollectionsModel.Tab.PETS, v.tab)
        assertEquals("a new tab: the list", CollectionsView.Zone.LIST, v.zone)
        keys(v, "PADRSHOULDER", "PADRSHOULDER", "PADRSHOULDER")
        assertEquals(CollectionsModel.Tab.LOOKS, v.tab)
        keys(v, "PADDRIGHT")
        assertEquals("right from the slots: the looks", CollectionsView.Zone.LOOKS, v.zone)
        keys(v, "PADDLEFT")
        assertEquals(CollectionsView.Zone.LIST, v.zone)
        keys(v, "PADRSHOULDER")
        assertEquals("R wraps", CollectionsModel.Tab.MOUNTS, v.tab)
        var left = false
        v.onLeave = { left = true }
        keys(v, "PAD2")
        assertTrue("B at the list leaves", left)
    }

    @Test fun theFaceButtonsTapOnlyAnEchoedPick() {
        val v = room()
        keys(v, "PADDDOWN", "PADDDOWN")                                    // Brown Horse (id 2), not echoed
        v.onAck(JSONObject("""{"type":"collack","op":"sum","ok":false,"id":2,"why":"combat"}"""))
        assertEquals("After the fight", CollectionsModel.ackLine(v.lastAck!!))
        echo(v, "m", 2)
        val b = CollectionsModel.buttons(v.state, v.tab, false, 2, false)
        assertTrue(b.first { it.key == "sum" }.enabled)
    }

    @Test fun theGameWindowButtonSaysARefusal() {
        val v = room()
        var asked = 0
        v.onGameWindow = { asked++; "After the fight" }
        keys(v, "PADDRIGHT", "PADDDOWN", "PADDDOWN", "PAD1")                    // Summon | Favorite, then Random favorite, then Game window
        assertEquals(1, asked)
    }

    @Test fun theSearchBoxTakesTheCursorAndItsKeyboard() {
        val v = room()
        keys(v, "PADDUP", "PADDRIGHT")
        assertEquals("the filter row: Favorites only, then the search box", CollectionsView.Zone.SEARCH, v.zone)
        keys(v, "PAD1")
        assertTrue("A on the box: the keyboard", v.kbOpen)
        assertFalse("B is the keyboard's while it is up", v.bLeadsHome())
        v.onPad(JSONObject().put("type", "collpad").put("k", "PADDDOWN").put("n", 50))
        assertEquals("a relayed press is dropped while the keyboard has the presses", CollectionsView.Zone.SEARCH, v.zone)
        v.setQuery("horse")
        assertEquals("app-side: the list holds what the words find", 3, CollectionsModel.count(v.state, v.tab, false, "horse"))
        assertEquals("3 found", CollectionsModel.note(v.state, v.tab, false, "horse"))
        v.closeKb()
        assertFalse(v.kbOpen)
        assertFalse("the B that closed it is not also a B Home", v.bLeadsHome())
        keys(v, "PADDDOWN")
        assertEquals(CollectionsView.Zone.LIST, v.zone)
        ShadowSystemClock.advanceBy(Duration.ofMillis(CollectionsView.B_AFTER_KB_MS + 50))
        assertTrue(v.bLeadsHome())
        // a tab change keeps each tab's own words; Heirlooms (no Favorites box): up from the list is the search box
        keys(v, "PADRSHOULDER", "PADRSHOULDER", "PADRSHOULDER")
        assertEquals(CollectionsModel.Tab.HEIRLOOMS, v.tab)
        keys(v, "PADDUP")
        assertEquals(CollectionsView.Zone.SEARCH, v.zone)
        keys(v, "PADLSHOULDER", "PADLSHOULDER", "PADLSHOULDER")
        assertEquals(CollectionsModel.Tab.MOUNTS, v.tab)
        assertEquals("the Mounts list still searched", 3, CollectionsModel.count(v.state, v.tab, false, "horse"))
    }

    @Test fun xOnPetsIsTheRandomFavoritePet() {
        val v = room()
        keys(v, "PADRSHOULDER")
        val b = CollectionsModel.buttons(v.state, v.tab, false, 0, false)
        assertEquals(listOf("sum", "fav", "rp", "win"), b.map { it.key })
        assertTrue(b[2].enabled)
    }

    // ---------------------------------------------------------------- the shots (COLL_SHOTS_DIR)

    @Test fun shots() {
        if (out == null) return
        art()
        shot(room(), "coll_1_mounts")
        shot(room().apply { keys(this, *Array(9) { "PADDDOWN" }) }, "coll_1b_mounts_refused_here")
        shot(room().apply { keys(this, "PADDUP", "PAD1", "PADDDOWN", "PADDDOWN") }, "coll_1c_mounts_favorites_only")
        shot(room().apply { keys(this, "PADRSHOULDER") }, "coll_2_pets")
        shot(room().apply { keys(this, "PADRSHOULDER", "PADRSHOULDER", "PADDRIGHT") }, "coll_3_toys")
        shot(room().apply { keys(this, "PADRSHOULDER", "PADRSHOULDER", "PADRSHOULDER") }, "coll_4_heirlooms")
        shot(room().apply { keys(this, "PADLSHOULDER", "PADDDOWN", "PADDDOWN", "PADDDOWN", "PADDRIGHT", "PADDRIGHT") }, "coll_5_appearances")
        shot(room().apply { onGameWindow = { "After the fight" }; keys(this, "PADDRIGHT", "PADDDOWN", "PADDDOWN", "PAD1") }, "coll_6_game_window_refused")
        // co2, THE ACTIONS: the echoed pick's buttons; a summon the game refused (its own words); a toy armed for Use
        shot(room().apply { keys(this, "PADDDOWN", "PADDDOWN"); echo(this, "m", 2) }, "coll_8_mounts_actions")
        shot(room().apply {
            keys(this, *Array(9) { "PADDDOWN" }); echo(this, "m", 9)
            onAck(JSONObject("""{"type":"collack","op":"sum","ok":false,"id":9,"why":"You can't mount here."}"""))
        }, "coll_9_action_summon_refused")
        shot(room().apply { keys(this, "PADRSHOULDER", "PADRSHOULDER", "PADDRIGHT", "PADDRIGHT"); echo(this, "t", 2002, armed = 2002) },
            "coll_10_action_toy_use")
        // the user's picks: "Add random pet" (X on Pets), "Add search" (typed words, and its keyboard)
        shot(room().apply { keys(this, "PADRSHOULDER"); echo(this, "p", "BattlePet-0-1"); keys(this, "PADDRIGHT", "PADDDOWN") }, "coll_11_pets_random_favorite")
        shot(room().apply { keys(this, "PADDUP", "PADDRIGHT"); setQuery("horse") }, "coll_12_search_found")
        shot(room().apply { keys(this, "PADDUP", "PADDRIGHT", "PAD1"); setQuery("ho") }, "coll_13_search_keyboard")
        shot(room().apply { keys(this, "PADRSHOULDER", "PADRSHOULDER", "PADRSHOULDER"); setQuery("mantle") }, "coll_14_heirlooms_search")
        // Heirlooms off (the game shows no tab): four tabs
        shot(CollectionsView(app).apply {
            onDoc(doc().apply { getJSONObject("c").put("h", JSONObject().put("on", false)) }, live = false)
            keys(this, "PADRSHOULDER", "PADRSHOULDER", "PADRSHOULDER")
        }, "coll_7_no_heirlooms_tab")
    }
}

package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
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
 * fix/professions-1610 (the user on test 1609, 2026-12-08): "The track recipe button should track it in our quests tracker" and "We also don't
 * have a way to actually favorite them", then "Oh I see the favorite now. It needs to be more obvious with the star like in the ah".
 *
 *  - the Professions room's Track recipe check box puts the recipe in [TrackedRecipes]; Home's map module lists it under the tracked quests
 *    (its card: the name, the profession's icon, "have/need" reagents, "Can make N"); X on its row untracks it, and the check box again too;
 *  - the favorites as the auction house draws them (UiKit.favStar): a star on every recipe row (gold when marked), Select's glyph on the
 *    cursor's row, the recipe's own star toggle at its header with Select's glyph, the rail's Favorites entry with the AH's star.
 *
 * The checks always run; with PROF_SHOTS_DIR set the pictures go there (PROF_ART_ROOT = an art root laid out like the app's).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ProfessionsTrackFavShotsTest {
    private val out: File? = System.getenv("PROF_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private var padN = 0

    private fun artRoot() {
        System.getenv("PROF_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root))
            UiKit.root = UiKit.root
        }
    }

    // ---------------------------------------------------------------- Leatherworking, as the add-on sends it

    private val WHO = "Hero-Realm"

    private fun profDoc(): JSONObject {
        val lw = JSONObject().put("pos", 1).put("id", 165).put("name", "Leatherworking").put("icon", 133611).put("rank", 92).put("max", 150)
            .put("main", true).put("craft", true)
        return JSONObject().put("type", "prof").put("v", "p30").put("who", WHO).put("list", JSONArray().put(lw))
            .put("open", 165).put("openListed", true).put("held", true).put("mode", "page").put("tabs", true).put("sel", 2152)
            .put("ctl", JSONObject().put("page", 31).put("make:1", 5).put("space", 38).put("fav", 39))
            .put("pad", JSONObject().put("rows", JSONObject().put("prof", 1).put("profsel", 2).put("profopen", 3)))
    }

    private fun bookDoc(fav: List<Int>): JSONObject {
        fun g(item: Int, need: Int, name: String, icon: Int) = JSONObject().put("item", item).put("need", need).put("name", name).put("icon", icon)
        val cats = JSONArray().put(JSONObject().put("id", 1).put("name", "Materials").put("ord", 0))
            .put(JSONObject().put("id", 2).put("name", "Armor Kits").put("ord", 1)).put(JSONObject().put("id", 3).put("name", "Chest").put("ord", 2))
        data class R(val id: Int, val name: String, val cat: Int, val diff: Int, val icon: Int, val reag: JSONArray)
        val rs = listOf(
            R(2881, "Light Leather", 1, 3, 134256, JSONArray().put(g(2934, 3, "Ruined Leather Scraps", 134355))),
            R(2152, "Light Armor Kit", 2, 2, 133611, JSONArray().put(g(2318, 1, "Light Leather", 134256))),
            R(2165, "Medium Armor Kit", 2, 0, 133612, JSONArray().put(g(2319, 4, "Medium Leather", 134257)).put(g(2320, 1, "Coarse Thread", 132912))),
            R(2160, "Embossed Leather Vest", 3, 1, 132719, JSONArray().put(g(2318, 8, "Light Leather", 134256)).put(g(2320, 4, "Coarse Thread", 132912))),
            R(7126, "Handstitched Leather Vest", 3, 3, 132724, JSONArray().put(g(2318, 3, "Light Leather", 134256)).put(g(2320, 1, "Coarse Thread", 132912))))
        val ra = JSONArray()
        for ((k, r) in rs.withIndex()) ra.put(JSONObject().put("id", r.id).put("name", r.name).put("cat", r.cat).put("icon", r.icon).put("diff", r.diff)
            .put("ups", 1).put("multi", true).put("slot", k + 1).put("reag", r.reag)
            .put("out", JSONObject().put("item", r.id + 100000).put("name", r.name).put("icon", r.icon).put("q", 1).put("min", 1).put("max", 1)))
        val p = JSONObject().put("type", "profrec").put("who", WHO).put("id", 165).put("name", "Leatherworking").put("rank", 92).put("max", 150)
            .put("cats", cats).put("r", ra)
        if (fav.isNotEmpty()) p.put("fav", JSONArray(fav))
        return p
    }

    private fun bags() = JSONObject().put("items", JSONArray()
        .put(JSONObject().put("id", 2318).put("count", 5)).put(JSONObject().put("id", 2320).put("count", 4)).put(JSONObject().put("id", 2934).put("count", 7)))

    private fun store(fav: List<Int> = listOf(2152, 2160)) {
        ProfessionsStore.init(app)
        val now = System.currentTimeMillis()
        ProfessionsStore.onProf(profDoc(), now)
        ProfessionsStore.onBook(bookDoc(fav), now)
        ProfessionsStore.onBags(bags())
    }

    private fun lay(v: View, w: Int = W, h: Int = H) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }

    private fun pfield(name: String) = ProfessionsView::class.java.getDeclaredField(name).apply { isAccessible = true }

    /** the real room on Leatherworking, [chosen] the recipe; [rail] = the rail entry shown (null: the chosen recipe's category) */
    private fun room(chosen: Int = 2160, rail: Int? = null): ProfessionsView {
        val v = ProfessionsView(app)
        v.tapSink = { true }                                  // a render: nothing reaches a game
        lay(v); ShadowLooper.idleMainLooper()
        ProfessionsView::class.java.getDeclaredMethod("goTo", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, 165)
        @Suppress("UNCHECKED_CAST")
        (pfield("chosen").get(v) as HashMap<Int, Int>)[165] = chosen
        @Suppress("UNCHECKED_CAST")
        if (rail != null) (pfield("railAt").get(v) as HashMap<Int, Int>)[165] = rail
        v.showRecipe(165, chosen, entering = false)                       // issue 752: the recipe open (level 3)
        when (rail) {                                                    // ... the Guide or Favorites: that entry's list (level 2)
            ProfessionsModel.GUIDE -> v.showGuide(165, entering = false)
            ProfessionsModel.FAVORITES -> { pfield("level").setInt(v, 1); page(v); pfield("focus").set(v, cat(rail)); press(v, "PAD1") }
        }
        lay(v)
        return v
    }

    private fun cat(id: Int): Any = Class.forName("com.jrees.wowcompanion.ProfessionsView\$Fk\$Cat").declaredConstructors
        .first { it.parameterCount == 1 }.apply { isAccessible = true }.newInstance(id)

    private fun press(v: ProfessionsView, k: String) {
        page(v)
        v.onPad(JSONObject().put("type", "profpad").put("k", k).put("n", ++padN))
        ShadowLooper.idleMainLooper()
    }

    private fun save(b: Bitmap, name: String) {
        val d = out ?: return
        d.mkdirs()
        File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun page(v: View): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (pass in 0 until 3) {                    // icons decode off the UI thread
            lay(v)
            val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
            if (pass < 2) { Thread.sleep(120); ShadowLooper.idleMainLooper() }
        }
        return b
    }

    @Suppress("UNCHECKED_CAST")
    private fun hits(v: ProfessionsView): List<Any> {
        val board = pfield("board").get(v)
        return board.javaClass.getDeclaredField("hits").apply { isAccessible = true }.get(board) as List<Any>
    }

    /** a finger tapping (x, y) on the room's board */
    private fun tap(v: ProfessionsView, x: Float, y: Float) {
        val board = pfield("board").get(v) as View
        val t = android.os.SystemClock.uptimeMillis()
        board.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0))
        board.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 40, android.view.MotionEvent.ACTION_UP, x, y, 0))
        ShadowLooper.idleMainLooper()
    }

    @Before fun fresh() { TrackedRecipes.reset(); TrackedTasks.reset(); Tr.init(app); Settings.init(app); Tr.setChoice(app, "en"); artRoot() }
    @After fun done() {
        TrackedRecipes.reset(); TrackedTasks.reset(); Tr.setChoice(app, "auto")
        for (f in listOf("guide", "guideJson")) ProfessionsStore::class.java.getDeclaredField(f).apply { isAccessible = true }.set(ProfessionsStore, null)
    }

    // ---------------------------------------------------------------- Track recipe -> our tracker (the room's half)

    @Test fun theTrackBoxTracksInOurTrackerAndBack() {
        store()
        val v = room()
        page(v)
        assertFalse(TrackedRecipes.isTracked(WHO, 2160))
        // Y on the page = the Track recipe box (its pad press, as before); nothing is sent to the game
        val sent = ArrayList<ProfessionsModel.Tap>()
        v.tapSink = { sent.add(it); true }
        press(v, "PAD4")
        assertTrue("Y: the recipe is in our tracker", TrackedRecipes.isTracked(WHO, 2160))
        assertTrue("no game action (no track tap)", sent.none { t -> ProfessionsStore.overview?.ctl?.let { it["track"] == t.col || it["untrack"] == t.col } == true && t.row == "prof" })
        save(page(v), "track_1_box_checked")
        press(v, "PAD4")
        assertFalse("Y again: untracked (the box's toggle, \"Untrack recipe\")", TrackedRecipes.isTracked(WHO, 2160))
        // per character: an alt's room does not show it tracked
        TrackedRecipes.set(WHO, 165, 2160, "Embossed Leather Vest", 132719, on = true)
        assertFalse(TrackedRecipes.isTracked("Alt-Realm", 2160))
    }

    // ---------------------------------------------------------------- favorites, as the auction house draws them

    @Test fun favoritesLookLikeTheAuctionHouse() {
        store(fav = listOf(2152, 2160))
        // the list: a star on every row (gold on the two marked), the cursor on a recipe shows Select's glyph on its star
        val v = room(chosen = 2160)
        press(v, "PAD2")                                    // B: the list, the cursor on the recipe
        save(page(v), "fav_1_rows_and_header_star")
        // the Favorites entry at the rail's top: the two marked recipes
        save(page(room(chosen = 2152, rail = ProfessionsModel.FAVORITES)), "fav_2_favorites_category")
        // nothing marked: grey stars (outlines), the rail's star grey
        store(fav = emptyList())
        save(page(room(chosen = 7126)), "fav_3_none_marked")
        // the item's star is a touch target that sends the fav tap for the chosen recipe (the room's add-on ctl `fav`)
        store(fav = emptyList())
        val w = room(chosen = 2152, rail = 2)
        page(w)
        val sent = ArrayList<ProfessionsModel.Tap>()
        w.tapSink = { sent.add(it); true }
        val favCol = ProfessionsStore.overview!!.ctl["fav"]!!
        // its line under the item's words (the slim list 300 + 30, the foot's top 158 over the page's end; the page is drawn RoomTabRow.DY lower)
        tap(w, 300f + 30f + 22f, 1080f - Strip.HEIGHT - RoomTabRow.DY - 158f - 122f + 28f + RoomTabRow.DY)
        assertTrue("a touch on the item's star sends ctl fav (${sent.map { "${it.row}:${it.col}" }})", sent.any { it.row == "prof" && it.col == favCol })
        // Select with the cursor on the recipe's side (its Track box) turns the header's star too
        sent.clear()
        val track = Class.forName("com.jrees.wowcompanion.ProfessionsView\$Fk\$Track").getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)
        pfield("focus").set(w, track)
        page(w)
        press(w, "PADBACK")
        assertTrue("Select on Track marks the chosen recipe (${sent.map { "${it.row}:${it.col}" }})", sent.any { it.row == "prof" && it.col == favCol })
        save(page(w), "fav_4_header_star_select_glyph")
    }

    /** the auction house's Buy tab beside them, for the comparison: its star column, its Favorites entry, Select's glyph on the cursor's row */
    @Test fun auctionHouseForComparison() {
        val act = JSONObject().put("browse", 3).put("owned", 4).put("back", 5).put("buy", 6).put("reset", 11).put("search", 12).put("favs", 16).put("fav", 17)
        val results = JSONArray()
        val names = listOf("Copper Ore", "Copper Bar", "Copper Shortsword", "Runed Copper Belt", "Copper Chain Vest")
        for ((k, n) in names.withIndex()) results.put(JSONObject().put("i", k + 1).put("id", 2770 + k).put("name", n).put("price", 85L * (k + 1))
            .put("count", 20 - k).put("q", if (k >= 2) 2 else 1).put("slot", k).put("fav", k == 1 || k == 3))
        val cats = JSONArray()
        for ((k, n) in listOf("Weapons", "Armor", "Containers", "Consumables", "Trade Goods").withIndex())
            cats.put(JSONObject().put("i", "${k + 1}").put("name", n).put("lv", 0).put("slot", 20 + k))
        val au = JSONObject().put("tab", "browse").put("money", 5_000_000L).put("act", act).put("results", results).put("cats", cats).put("qty", 1)
            .put("hasFav", true).put("search", JSONObject().put("text", "").put("min", "").put("max", "").put("groups", JSONArray()))
        val v = InteractView(app).apply { dryRun = true }
        val gn = InteractView::class.java.getDeclaredMethod("gameNow").apply { isAccessible = true }.invoke(v) as Long
        v.update(JSONObject().put("type", "interact").put("iv", "i186").put("auction", au).put("mode", true).put("_gt", gn)
            .put("nav", JSONObject().put("on", true).put("n", 1).put("cur", "ahres 4")).put("pad", JSONObject()), true)
        save(page(v), "fav_0_ah_for_comparison")
    }

    // ---------------------------------------------------------------- Track recipe -> our tracker (Home's map module)

    private val T = -7939.583; private val B = -10254.166; private val L = 1535.4166; private val R = -1935.4166
    private fun wx(y: Double) = T - y * (T - B)
    private fun wy(x: Double) = L - x * (L - R)

    private fun mapArt() {
        val root = File("build/tmp/pin-art").absoluteFile
        val wm = File(root, "worldmap")
        val src = System.getenv("PROF_ART_ROOT")
        if (src != null) {
            for (d in listOf("ui", "fonts")) if (!File(root, d).isDirectory) File(src, d).takeIf { it.isDirectory }?.copyRecursively(File(root, d))
            if (!File(root, "icons.pak").isFile) File(src, "icons.pak").takeIf { it.isFile }?.copyTo(File(root, "icons.pak"))
        }
        val d = File(wm, "1429").apply { mkdirs() }
        if (!File(d, "base.webp").isFile) {
            File(d, "index.json").writeText(JSONObject().put("mapType", 3).put("parent", 1415).put("rect", JSONArray(listOf(0, T, B, L, R)))
                .put("uiMapID", 1429).put("name", "Elwynn Forest").put("w", 1002).put("h", 668).put("overlays", JSONArray()).toString())
            val b = Bitmap.createBitmap(501, 334, Bitmap.Config.ARGB_8888)
            Canvas(b).drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 501f, 334f, Color.rgb(74, 110, 52), Color.rgb(40, 70, 34), Shader.TileMode.CLAMP) })
            File(d, "base.webp").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        if (!File(wm, "manifest.json").isFile) File(wm, "manifest.json").writeText(JSONObject().put("1429", JSONObject().put("name", "Elwynn Forest")
            .put("mapType", 3).put("parent", 1415).put("overlays", 0)).toString())
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, root)
        UiKit.root = UiKit.root
    }

    private fun mapDoc() = JSONObject().put("ok", true).put("mapID", 1429).put("zone", "Elwynn Forest").put("subzone", "Goldshire")
        .put("x", 0.42).put("y", 0.62).put("wx", wx(0.62)).put("wy", wy(0.42)).put("facing", 2.4)
        .put("rect", JSONObject().put("c", 0).put("t", T).put("b", B).put("l", L).put("r", R))
        .put("quests", JSONArray().put(JSONObject().put("questID", 7).put("x", 0.55).put("y", 0.48).put("title", "Kobold Camp Cleanup")))
    private fun questsDoc() = JSONObject().put("plv", 6).put("list", JSONArray()
        .put(JSONObject().put("id", 7).put("title", "Kobold Camp Cleanup").put("lv", 6).put("watch", 1).put("focus", true).put("zone", "Elwynn Forest")
            .put("obj", JSONArray().put(JSONObject().put("t", "Kobold Vermin slain: 4/10")))))

    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }
    private var frameDelayWas: Duration? = null
    private val homes = ArrayList<Pair<HomeView, MapView>>()
    @After fun homesDone() {
        for ((h, m) in homes) { m.worldDone(); h.giveBack() }
        homes.clear()
        ShadowLooper.idleMainLooper()
        org.robolectric.shadows.ShadowChoreographer.setPaused(false)
        frameDelayWas?.let { org.robolectric.shadows.ShadowChoreographer.setFrameDelay(it) }
    }

    private fun home(): Pair<HomeView, MapView> {
        if (frameDelayWas == null) frameDelayWas = org.robolectric.shadows.ShadowChoreographer.getFrameDelay()
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        mapArt()
        HomeSettings.init(app)
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val top = FrameLayout(act)
        act.setContentView(top)
        val holder = FrameLayout(act)
        val map = MapView(act); val cast = CastView(act) { }; val chat = ChatView(act) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        top.addView(holder)
        val home = HomeView(act, map, cast, chat) { }
        top.addView(home, FrameLayout.LayoutParams(W, H))
        home.borrow()
        lay(home, W, H)
        cast.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", JSONArray()))))
        home.onFull(JSONObject().put("type", "full").put("map", JSONObject().put("zone", "Elwynn Forest").put("pvp", "contested"))
            .put("actionbar", JSONObject().put("hud", JSONObject().put("ok", true))), true)
        map.update(mapDoc(), 0)
        val q = questsDoc()
        map.onQuests(q); home.onQuests(q, true)
        home.tick()
        ShadowLooper.idleMainLooper()
        lay(home, W, H)
        HomeView::class.java.getDeclaredMethod("changed").apply { isAccessible = true }.invoke(home)
        settle(); lay(home, W, H)
        assertTrue(home.openMapModule()); settle(); lay(home, W, H)
        homes.add(home to map)
        return home to map
    }

    private fun drawHome(home: HomeView): Bitmap {
        val bm = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(bm); c.drawColor(Theme.ink)
        home.draw(c)
        return bm
    }
    private fun key(home: HomeView, k: String) { home.auraPad(JSONObject().put("k", k).put("n", ++padN)); ShadowLooper.idleMainLooper(); drawHome(home) }
    private fun homeShot(home: HomeView, name: String) {
        for (i in 0 until 40) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper(); drawHome(home) }
        var bm = drawHome(home)
        for (pass in 0..2) { Thread.sleep(120); ShadowLooper.idleMainLooper(); bm = drawHome(home) }
        val strip = Strip(app) { }
        lay(strip, W, Strip.HEIGHT)
        val c = Canvas(bm); c.save(); c.translate(0f, H.toFloat()); strip.draw(c); c.restore()
        save(bm, name)
    }

    @Test fun theTrackedRecipeInHomesTracker() {
        store()
        TrackedRecipes.set(WHO, 165, 2160, "Embossed Leather Vest", 132719, on = true)
        TrackedRecipes.set(WHO, 165, 2152, "Light Armor Kit", 133611, on = true)
        val (home, map) = home()
        drawHome(home); drawHome(home)
        val keys = map.listItemKeys()
        val kit = MapList.recipeKey(2152); val vest = MapList.recipeKey(2160)
        assertTrue("both recipes are rows of the tracker ($keys)", kit in keys && vest in keys)
        assertTrue("under the tracked quest", keys.indexOf(7) < keys.indexOf(kit) && keys.indexOf(7) < keys.indexOf(vest))
        val card = map.recipeCardNow(2160)!!
        assertEquals("Embossed Leather Vest", card.title)
        assertEquals("the reagents, have/need from the bags", listOf("5/8 Light Leather" to false, "4/4 Coarse Thread" to true), card.objectives)
        assertEquals("the profession's icon in the disc's place", 133611, card.icon)
        assertNull("none can be made: no word", card.tag)
        assertEquals("Can make 5", map.recipeCardNow(2152)!!.tag)
        // the cursor onto the vest's row (down the list), its hints: A Open, X Untrack
        var guard = 0
        while (map.listSel() != vest && guard++ < 10) key(home, "PADDDOWN")
        assertEquals(vest, map.listSel())
        homeShot(home, "track_2_home_tracker_recipe")
        // a bag change shows at once
        ProfessionsStore.onBags(JSONObject().put("items", JSONArray().put(JSONObject().put("id", 2318).put("count", 9)).put(JSONObject().put("id", 2320).put("count", 4))))
        drawHome(home)
        assertEquals("9/8 Light Leather" to true, map.recipeCardNow(2160)!!.objectives[0])
        // X untracks it: gone from the tracker and from the room's box
        key(home, "PAD3")
        assertFalse(TrackedRecipes.isTracked(WHO, 2160))
        drawHome(home)
        assertFalse("its row is gone", vest in map.listItemKeys())
        assertTrue("the other one stays", kit in map.listItemKeys())
        assertNotNull(map.recipeCardNow(2152))
    }

    // ---------------------------------------------------------------- the tracked guide and the focused task (feat/levelsmith-hide)
    // the user, 2026-12-10: "I think that it makes sense for us to be able to track things like the guied in professions and that
    // tracking should become the active focused ttask/quest on the home"

    /** LevelSmith's step for Leatherworking, as LevelSmith_DSForever sends it ([n] of 31; [rid] / [name] the step's recipe) */
    private fun lsguide(n: Int = 6, rid: Int = 2152, name: String = "Light Armor Kit", crafts: Int = 8, to: Int = 100, have: Int = 3) {
        val p = JSONObject().put("prof", "Leatherworking").put("skill", 92).put("total", 300).put("done", false).put("n", n).put("of", 31)
            .put("step", JSONObject().put("n", crafts).put("to", to).put("learned", true).put("rid", rid).put("name", name))
            .put("mats", JSONArray().put(JSONObject().put("id", 2318).put("name", "Light Leather").put("need", 8).put("have", have)))
        ProfessionsStore.onGuide(JSONObject().put("type", "lsguide").put("v", "lsds1").put("who", WHO).put("p", p))
    }
    private fun fk(name: String) = Class.forName("com.jrees.wowcompanion.ProfessionsView\$Fk\$$name").getDeclaredField("INSTANCE")
        .apply { isAccessible = true }.get(null)

    @Test fun theTrackGuideBoxOnTheGuideTab() {
        store(); lsguide()
        val v = room(chosen = 2152, rail = ProfessionsModel.GUIDE)
        page(v)
        assertFalse(TrackedTasks.isGuideTracked(WHO, "Leatherworking"))
        val sent = ArrayList<ProfessionsModel.Tap>()
        v.tapSink = { sent.add(it); true }
        pfield("focus").set(v, fk("GuideTrack"))
        press(v, "PAD1")
        assertTrue("A on the box: the guide is tracked", TrackedTasks.isGuideTracked(WHO, "Leatherworking"))
        assertEquals("... and it is the focused task", TrackedTasks.Focus.Guide, TrackedTasks.focus(WHO))
        assertTrue("nothing went to the game (${sent.map { "${it.row}:${it.col}" }})", sent.isEmpty())
        assertEquals("per character", null, TrackedTasks.guide("Alt-Realm"))
        save(page(v), "track_guide_1_tab_on")
        press(v, "PAD1")
        assertFalse("A again: untracked", TrackedTasks.isGuideTracked(WHO, "Leatherworking"))
        assertNull("... its focus with it", TrackedTasks.focus(WHO))
        // the recipe page's Track recipe makes the recipe the focused task (latest wins)
        val w = room(chosen = 2160)
        page(w)
        press(w, "PAD4")
        assertTrue(TrackedRecipes.isTracked(WHO, 2160))
        assertEquals(TrackedTasks.Focus.Recipe(2160), TrackedTasks.focus(WHO))
    }

    @Test fun theTrackedGuideIsHomesFocusedTaskUntilAQuestIsPicked() {
        store(); lsguide()
        TrackedTasks.setGuide(WHO, 165, "Leatherworking", 133611, ProfessionsStore.guideDoc(), on = true)
        val (home, map) = home()
        drawHome(home); drawHome(home)
        assertEquals("the guide holds the focus", TrackedTasks.Focus.Guide, map.taskNow())
        val card = map.focusedCard()!!
        assertEquals("Home's card: the step's recipe", "Light Armor Kit", card.title)
        assertEquals(listOf("Craft 8 more (to skill 100)" to false, "3/8 Light Leather" to false), card.objectives)
        assertEquals("Step 6/31", card.tag)
        assertTrue("the focused gold", card.focused)
        val keys = map.listItemKeys()
        assertTrue("the guide's row in the focused quest's spot, above the quest ($keys)", keys.indexOf(MapList.GUIDE) in 0 until keys.indexOf(7))
        homeShot(home, "track_guide_2_home_guide_focused")
        // LevelSmith moves on: the card follows its current step
        lsguide(n = 7, rid = 2165, name = "Medium Armor Kit", crafts = 5, to = 115, have = 8)
        drawHome(home)
        assertEquals("Medium Armor Kit", map.focusedCard()!!.title)
        assertEquals("8/8 Light Leather" to true, map.focusedCard()!!.objectives[1])
        assertEquals("Step 7/31", map.focusedCard()!!.tag)
        // A on its row opens its Guide tab
        var opened = 0
        map.onGuideOpen = { opened = it }
        var guard = 0
        while (map.listSel() != MapList.GUIDE && guard++ < 12) key(home, if (guard < 6) "PADDUP" else "PADDDOWN")
        assertEquals(MapList.GUIDE, map.listSel())
        key(home, "PAD1")
        assertEquals("A: Leatherworking's Guide tab", 165, opened)
        // latest wins: A on the quest's row focuses it (the game's focus already: nothing sent) and the guide lets go
        guard = 0
        while (map.listSel() != 7 && guard++ < 10) key(home, "PADDDOWN")
        assertEquals(7, map.listSel())
        key(home, "PAD1")
        assertNull("a quest picked later: the task lets go", map.taskNow())
        assertEquals("Home's card is the quest again", "Kobold Camp Cleanup", map.focusedCard()!!.title)
        assertTrue("the guide is still tracked", TrackedTasks.isGuideTracked(WHO, "Leatherworking") && MapList.GUIDE in map.listItemKeys())
        // tracked again: the focus again; X on its row untracks it and the quest is the focus
        TrackedTasks.setGuide(WHO, 165, "Leatherworking", 133611, null, on = true)
        drawHome(home)
        assertEquals("Medium Armor Kit", map.focusedCard()!!.title)
        guard = 0
        while (map.listSel() != MapList.GUIDE && guard++ < 12) key(home, if (guard < 6) "PADDUP" else "PADDDOWN")
        key(home, "PAD3")
        assertFalse(TrackedTasks.isGuideTracked(WHO, "Leatherworking"))
        drawHome(home)
        assertEquals("Kobold Camp Cleanup", map.focusedCard()!!.title)
        assertFalse(MapList.GUIDE in map.listItemKeys())
    }

    @Test fun aTrackedRecipeIsHomesFocusedTaskAndUntrackingGivesItBack() {
        store(); lsguide()
        TrackedTasks.setGuide(WHO, 165, "Leatherworking", 133611, ProfessionsStore.guideDoc(), on = true)
        TrackedRecipes.set(WHO, 165, 2160, "Embossed Leather Vest", 132719, on = true)
        TrackedTasks.focusRecipe(WHO, 2160)                     // as the room's Track recipe does: the recipe tracked last wins
        val (home, map) = home()
        drawHome(home); drawHome(home)
        assertEquals(TrackedTasks.Focus.Recipe(2160), map.taskNow())
        val card = map.focusedCard()!!
        assertEquals("Embossed Leather Vest", card.title)
        assertEquals(listOf("5/8 Light Leather" to false, "4/4 Coarse Thread" to true), card.objectives)
        val keys = map.listItemKeys()
        assertTrue("the recipe's row on top, the guide's under the quest ($keys)",
            keys.indexOf(MapList.recipeKey(2160)) < keys.indexOf(7) && keys.indexOf(7) < keys.indexOf(MapList.GUIDE))
        homeShot(home, "track_guide_3_home_recipe_focused")
        // untracked (the room's box or X on the row): the focus goes back to the game's quest, not to the guide
        TrackedRecipes.set(WHO, 165, 2160, "Embossed Leather Vest", 132719, on = false)
        drawHome(home)
        assertNull(map.taskNow())
        assertEquals("Kobold Camp Cleanup", map.focusedCard()!!.title)
        // the custom pin focused later lets a task go too
        TrackedTasks.setGuide(WHO, 165, "Leatherworking", 133611, null, on = true)
        assertEquals(TrackedTasks.Focus.Guide, TrackedTasks.focus(WHO))
        CustomPin.set(CustomPin.Pin(0, -9000.0, 0.0, 1429, 0.5, 0.5, "Elwynn Forest", 0L))
        assertNull("a pin set later wins", TrackedTasks.focus(WHO))
        CustomPin.clear()
    }
}

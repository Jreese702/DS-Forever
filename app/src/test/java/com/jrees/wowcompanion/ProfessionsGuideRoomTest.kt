package com.jrees.wowcompanion

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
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
import java.io.File

/**
 * feat/levelsmith (PR 668 by tsnider92, rebased by us onto 1.0.49's Professions room): LEVELSMITH'S GUIDE CARD in the real room,
 * attached and drawn, its taps recorded instead of sent:
 *  - the card sits above the recipes of the shown category; Up from the first recipe reaches it;
 *  - A on the card: the guided recipe's category on the rail, the recipe chosen (its select tap) and the cursor on it;
 *  - B on the card goes Home like on any row (BLeadsHome; the room's onLeave), with no tap to the game;
 *  - Down from the card reaches the recipes, Up from the first recipe comes back.
 * feat/levelsmith-hide (the user, 2026-12-10: "Level smith opens a window on the top screen. it should not do that it should be hidden
 * and integrated into a tab on the bottom screen"; the pick "Hide it + a Guide tab"): THE GUIDE TAB, the rail's first entry while the
 * guide is here:
 *  - the page opens on it, the step's recipe chosen beside it (its count box at what the step needs) and the cursor on its recipe;
 *  - A on the recipe chooses it and the tab stays; Down walks the materials and the training, then the foot; Left reaches the rail;
 *  - the rail reaches it from a category (Up past Favorites), and a guide gone takes the entry away.
 * With LS_SHOTS_DIR set, the card and the tab are drawn in English, Spanish and French into that folder (PROF_ART_ROOT = an art root).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ProfessionsGuideRoomTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val M = ProfessionsModel
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val taps = ArrayList<Pair<String, Int>>()
    private var padN = 0
    private var left = 0
    private val out: File? = System.getenv("LS_SHOTS_DIR")?.let { File(it) }

    private val recipes = listOf(
        Triple(2881, "Light Leather", 1), Triple(3816, "Cured Light Hide", 1), Triple(3817, "Cured Medium Hide", 1),
        Triple(2152, "Light Armor Kit", 2), Triple(2165, "Medium Armor Kit", 2),
        Triple(7126, "Handstitched Leather Vest", 3), Triple(2160, "Embossed Leather Vest", 3))
    private fun slotOf(id: Int) = recipes.indexOfFirst { it.first == id } + 1

    @Before fun store() {
        Tr.init(app); Settings.init(app); Tr.setChoice(app, "en")
        System.getenv("PROF_ART_ROOT")?.let { root ->                    // the room's art for the pictures (as ProfessionsTrackFavShotsTest)
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root))
            UiKit.root = UiKit.root
        }
        val now = System.currentTimeMillis()
        val lw = JSONObject().put("pos", 1).put("id", 165).put("name", "Leatherworking").put("rank", 92).put("max", 150).put("main", true).put("craft", true)
        ProfessionsStore.onProf(JSONObject().put("type", "prof").put("v", "p29").put("list", JSONArray().put(lw))
            .put("open", 165).put("openListed", true).put("held", true).put("mode", "page").put("tabs", true)
            .put("ctl", JSONObject().put("page", 31).put("make:1", 5).put("space", 38).put("fav", 39))
            .put("pad", JSONObject().put("rows", JSONObject().put(M.ROW_CTL, 1).put(M.ROW_SEL, 2).put(M.ROW_OPEN, 3))), now)
        val cats = JSONArray()
        for ((k, n) in listOf("Materials", "Armor Kits", "Chest").withIndex()) cats.put(JSONObject().put("id", k + 1).put("name", n).put("ord", k))
        val rs = JSONArray()
        for ((id, name, cat) in recipes) rs.put(JSONObject().put("id", id).put("name", name).put("cat", cat).put("diff", 2).put("slot", slotOf(id)))
        ProfessionsStore.onBook(JSONObject().put("type", "profrec").put("id", 165).put("name", "Leatherworking").put("rank", 92).put("max", 150)
            .put("cats", cats).put("r", rs), now)
        val p = JSONObject().put("prof", "Leatherworking").put("skill", 92).put("total", 300).put("done", false).put("n", 6).put("of", 31)
            .put("step", JSONObject().put("n", 8).put("to", 100).put("learned", true).put("rid", 2152).put("name", "Light Armor Kit"))
            .put("mats", JSONArray().put(JSONObject().put("id", 2318).put("name", "Light Leather").put("need", 8).put("have", 3)))
            .put("train", JSONObject().put("rank", "Journeyman").put("st", "ready").put("who", "Adele Fielder").put("zone", "Elwynn Forest"))
        ProfessionsStore.onGuide(JSONObject().put("type", "lsguide").put("v", "lsds1").put("who", "").put("p", p))
    }

    /** the store is one object for the whole test run: the guide goes, or the rail room's tests would see the card */
    @After fun clean() {
        Tr.setChoice(app, "en")
        for (f in listOf("guide", "guideJson")) ProfessionsStore::class.java.getDeclaredField(f).apply { isAccessible = true }.set(ProfessionsStore, null)
        ProfessionsStore::class.java.getDeclaredField("shop").apply { isAccessible = true }.set(ProfessionsStore, null)
    }

    /** Up until the Guide's card, the first of the first page (issue 752) */
    private fun toCard(v: ProfessionsView) {
        repeat(6) { if (!onCard(v)) press(v, "PADDUP") }
    }
    private fun level(v: ProfessionsView) = field("level").getInt(v)

    /** the room on screen on Leatherworking, Materials shown (not the guided recipe's category); [landing] = nothing picked (the Guide) */
    private fun room(landing: Boolean = false): ProfessionsView {
        val act = Robolectric.buildActivity(Activity::class.java).setup().get()
        val v = ProfessionsView(act)
        v.tapSink = { t -> taps.add(t.row to t.col); true }
        v.onLeave = { left++ }
        @Suppress("UNCHECKED_CAST")
        if (!landing) (field("railAt").get(v) as HashMap<Int, Int>)[165] = 1
        ProfessionsView::class.java.getDeclaredMethod("goTo", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, 165)
        act.setContentView(v)
        ShadowLooper.idleMainLooper()
        draw(v)
        if (landing) { press(v, "PAD1"); assertEquals("the Guide open", 2, level(v)) }      // the cursor starts on its card; A opens it
        taps.clear()
        return v
    }

    private fun field(name: String) = ProfessionsView::class.java.getDeclaredField(name).apply { isAccessible = true }
    private fun focus(v: ProfessionsView) = field("focus").get(v)?.toString() ?: "null"
    private fun onCard(v: ProfessionsView) = if (level(v) == 1) focus(v) == "Cat(id=${M.GUIDE})" else focus(v).contains("Guide")
    @Suppress("UNCHECKED_CAST")
    private fun rail(v: ProfessionsView) = ProfessionsView::class.java.getDeclaredMethod("railOf", ProfessionsModel.Book::class.java, List::class.java)
        .apply { isAccessible = true }.invoke(v, ProfessionsStore.book(165), ProfessionsModel.rail(ProfessionsStore.book(165)!!, ProfessionsStore.counts, true, ProfessionsModel.Filter())) as Int

    private fun draw(v: ProfessionsView, shot: String? = null) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        ShadowLooper.idleMainLooper()
        if (shot != null) out?.let { d -> d.mkdirs(); File(d, "$shot.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    private fun press(v: ProfessionsView, k: String) {
        v.onPad(JSONObject().put("type", "profpad").put("k", k).put("n", ++padN))
        draw(v)
    }

    @Test fun theCardOpensTheGuideAndItsStepOpensTheRecipe() {
        val v = room()
        assertEquals("the first page, though only ${recipes.size} recipes: the Guide is there", 1, level(v))
        assertEquals("Materials under the cursor", "Cat(id=1)", focus(v))
        toCard(v)
        assertTrue("Up reaches the card (${focus(v)})", onCard(v))
        draw(v, "1-card-materials-shown")
        press(v, "PAD1")
        assertEquals("A: the Guide", M.GUIDE, shown(v)); assertEquals(2, level(v))
        assertEquals("the step's recipe is the one Create makes", 2152, chosen(v))
        assertTrue("... and the game's selection follows it ($taps)", taps.contains(M.ROW_SEL to slotOf(2152)))
        press(v, "PAD1")
        assertEquals("A on the step: its recipe open, still in the Guide", 3, level(v)); assertEquals(M.GUIDE, shown(v))
        assertEquals("Rec(id=2152)", focus(v))
        draw(v, "2-after-A")
        press(v, "PAD2")
        assertTrue("B: the Guide again, on its step (${focus(v)})", level(v) == 2 && onCard(v))
        press(v, "PAD2")
        assertTrue("B: the first page, on the card (${focus(v)})", level(v) == 1 && onCard(v))
    }

    @Test fun bOnTheCardGoesHomeLikeAnyEntry() {
        val v = room()
        toCard(v)
        assertTrue(onCard(v))
        taps.clear()
        press(v, "PAD2")
        assertEquals("B on the card: Home (the room's leave), once", 1, left)
        assertTrue("... and no tap to the game ($taps)", taps.isEmpty())
    }

    @Test fun theCardInSpanishAndFrench() {
        for (lang in listOf("es", "fr")) {
            Tr.setChoice(app, lang)
            val v = room()
            toCard(v)
            draw(v, "3-card-$lang")
            assertTrue(onCard(v))
        }
    }

    // ---- the Guide tab (feat/levelsmith-hide)

    /** the rail entry shown, as the room works it out (with the guide: its Guide entry) */
    private fun shown(v: ProfessionsView): Int {
        val b = ProfessionsStore.book(165)!!
        return ProfessionsView::class.java.getDeclaredMethod("railOf", ProfessionsModel.Book::class.java, List::class.java)
            .apply { isAccessible = true }.invoke(v, b, M.rail(b, ProfessionsStore.counts, true, ProfessionsModel.Filter(), ProfessionsStore.guide)) as Int
    }
    @Suppress("UNCHECKED_CAST")
    private fun chosen(v: ProfessionsView) = (field("chosen").get(v) as HashMap<Int, Int>)[165]
    @Suppress("UNCHECKED_CAST")
    private fun count(v: ProfessionsView, rid: Int) = (field("count").get(v) as HashMap<Int, Int>)[rid]

    @Test fun thePageOpensOnTheGuideTab() {
        val v = room(landing = true)
        assertEquals("the Guide shown", M.GUIDE, shown(v))
        assertEquals("the step's recipe chosen beside it", 2152, chosen(v))
        assertEquals("... its count box at what the step needs", 8, count(v, 2152))
        assertTrue("the cursor on the step's recipe (${focus(v)})", focus(v).endsWith("Guide") || focus(v).contains("\$Guide@"))
        draw(v, "4-guide-tab-en")
        press(v, "PAD1")
        assertEquals("A: its recipe open, the Guide stays", M.GUIDE, shown(v)); assertEquals(3, level(v))
        assertEquals("... the recipe chosen", 2152, chosen(v))
        assertEquals("... and the game's selection follows it (its select tap went out on landing; A sends no second one)", 2152,
            field("selSentFor").get(v))
    }

    @Test fun theCursorWalksTheGuideTab() {
        val v = room(landing = true)
        press(v, "PADDDOWN")
        assertTrue("Down: the Track guide box (${focus(v)})", focus(v).contains("GuideTrack"))
        press(v, "PADDDOWN")
        assertTrue("Down: the materials (${focus(v)})", focus(v).contains("GuideMats"))
        press(v, "PADDDOWN")
        assertTrue("Down: the training (${focus(v)})", focus(v).contains("GuideTrain"))
        press(v, "PADDUP"); press(v, "PADDUP"); press(v, "PADDUP")
        assertTrue("Up three times: the recipe again (${focus(v)})", onCard(v) && !focus(v).contains("GuideMats") && !focus(v).contains("GuideTrain")
            && !focus(v).contains("GuideTrack"))
        press(v, "PADDLEFT")
        assertTrue("Left: nothing to go to (${focus(v)})", onCard(v))
        press(v, "PAD2")
        assertEquals("B: the first page, on the Guide's card", "Cat(id=${M.GUIDE})", focus(v))
    }

    @Test fun levelSmithsOwnPickOfTheStepStaysOnTheTab() {
        val v = room(landing = true)
        v.pickFromLevelSmith(2152, "Light Armor Kit", 8)            // /ls open or its key binding (its window is hidden now)
        draw(v)
        assertEquals("the step's recipe: the tab stays", M.GUIDE, shown(v))
        assertEquals(2152, chosen(v))
        v.pickFromLevelSmith(2881, "Light Leather")                 // another recipe: its category, as before
        draw(v)
        assertEquals("another recipe: its own category", 1, shown(v))
        assertEquals(2881, chosen(v))
    }

    @Test fun theGuideGoneTakesTheTabAway() {
        val v = room(landing = true)
        assertEquals(M.GUIDE, shown(v))
        for (f in listOf("guide", "guideJson")) ProfessionsStore::class.java.getDeclaredField(f).apply { isAccessible = true }.set(ProfessionsStore, null)
        draw(v)
        assertEquals("eight recipes and no Guide: the one list", M.ALL, shown(v)); assertEquals(2, level(v))
        assertEquals("... on the recipe it was at", 2152, chosen(v))
    }

    @Test fun theGuideTabInSpanishAndFrenchAndGrey() {
        for (lang in listOf("es", "fr")) {
            Tr.setChoice(app, lang)
            val v = room(landing = true)
            draw(v, "4-guide-tab-$lang")
            assertEquals(M.GUIDE, shown(v))
        }
        Tr.setChoice(app, "en")
        val p = JSONObject().put("prof", "Leatherworking").put("skill", 118).put("total", 300).put("done", false).put("n", 9).put("of", 31)
            .put("step", JSONObject().put("n", 4).put("from", 115).put("to", 125).put("learned", true).put("rid", 2165).put("name", "Medium Armor Kit")
                .put("grey", true).put("alt", "Grey now (no more points). Try Embossed Leather Vest (yellow): 6 crafts"))
            .put("mats", JSONArray().put(JSONObject().put("id", 2319).put("name", "Medium Leather").put("need", 12).put("have", 12))
                .put(JSONObject().put("id", 2321).put("name", "Fine Thread").put("need", 4).put("have", 1)))
            .put("train", JSONObject().put("rank", "Expert").put("st", "level").put("lvl", 20))
        ProfessionsStore.onGuide(JSONObject().put("type", "lsguide").put("v", "lsds1").put("who", "").put("p", p))
        val v = room(landing = true)
        assertEquals(M.GUIDE, shown(v))
        assertEquals("a grey step: chosen, the count left alone", 2165, chosen(v))
        assertEquals(null, count(v, 2165))
        draw(v, "5-guide-tab-grey")
    }

    // ---- the Guide tab's buttons (add-on p32's keys; LevelSmith's choices, its own panel being off the top screen)

    private val keys = listOf("opt:1", "opt:2", "opt:3", "opt:7", "adv:1", "adv:0", "trainer", "picker", "shop:1", "shop:0", "scope:rank", "scope:all")
    private fun colOf(k: String) = 27 + keys.indexOf(k)

    /** the room with an add-on that has the keys ([gkeys]) and a guide with choices; [picked] = the recipe the step uses now */
    private fun withButtons(gkeys: Boolean = true, picked: Int = 2152, spot: Boolean = true, optKeys: List<Int> = listOf(1, 2, 3)) {
        val ov = JSONObject().put("type", "prof").put("v", "p32").put("list", JSONArray().put(JSONObject().put("pos", 1).put("id", 165)
            .put("name", "Leatherworking").put("rank", 92).put("max", 150).put("main", true).put("craft", true)))
            .put("open", 165).put("openListed", true).put("held", true).put("mode", "page").put("tabs", true)
            .put("ctl", JSONObject().put("page", 31).put("make:1", 5))
            .put("pad", JSONObject().put("rows", JSONObject().put(M.ROW_CTL, 1).put(M.ROW_SEL, 2).put(M.ROW_OPEN, 3)))
        if (gkeys) ov.put("gkeys", JSONObject().apply { for (k in keys) put(k, colOf(k)) })
        ProfessionsStore.onProf(ov, System.currentTimeMillis())
        fun opt(i: Int, id: Int, tag: String?) = JSONObject().put("k", optKeys[i]).put("id", id).put("name", recipes.first { it.first == id }.second).put("cur", id == picked)
            .apply { if (tag != null) put("tag", tag) else put("guide", true) }
        val train = JSONObject().put("rank", "Expert").put("st", "ready").put("who", "Telonis").put("zone", "Darnassus").put("more", true)
        if (spot) train.put("pos", JSONObject().put("c", 1).put("wx", 9950.5).put("wy", 2280.25).put("m", 1457).put("x", 0.64).put("y", 0.21))
        val p = JSONObject().put("prof", "Leatherworking").put("skill", 92).put("total", 300).put("done", false).put("n", 6).put("of", 31)
            .put("step", JSONObject().put("n", if (picked == 2152) 8 else 12).put("from", 90).put("to", 100).put("learned", true).put("rid", picked)
                .put("name", recipes.first { it.first == picked }.second))
            .put("mats", JSONArray().put(JSONObject().put("id", 2318).put("name", "Light Leather").put("need", 8).put("have", 3)))
            .put("train", train).put("adv", false)
            .put("opts", JSONArray().put(opt(0, 2152, null)).put(opt(1, 2160, "Guaranteed \u00b7 you can make 3 now")).put(opt(2, 7126, "Yellow \u00b7 usually a point \u00b7 about 3s 20c a craft to buy")))
        ProfessionsStore.onGuide(JSONObject().put("type", "lsguide").put("v", "lsds1").put("who", "").put("p", p))
    }
    private fun shop(rows: Int, off: Boolean = false, scope: String = "all") {
        val names = listOf("Light Leather", "Coarse Thread", "Medium Leather", "Fine Thread", "Cured Medium Hide", "Heavy Leather", "Silken Thread", "Gray Dye", "Thick Leather")
        val a = JSONArray()
        for (i in 0 until rows) a.put(JSONObject().put("id", 100 + i).put("name", names[i % names.size]).put("n", 12 * (i + 1)).put("vendor", names[i % names.size].contains("Thread")).put("cost", 1250))
        val p = if (off) JSONObject().put("off", true) else JSONObject().put("prof", "Leatherworking").put("scope", scope).put("until", if (scope == "rank") 150 else 300)
            .put("cost", 123456).put("unp", 2).put("rows", a)
        ProfessionsStore.onShop(JSONObject().put("type", "lsshop").put("v", "lsds1").put("who", "").put("p", p), android.os.SystemClock.uptimeMillis())
    }
    /** Down until the cursor is on [k] */
    private fun walkTo(v: ProfessionsView, k: String) {
        repeat(30) { if (focus(v) != "GuideKey(k=$k)") press(v, "PADDDOWN") }
        assertEquals("GuideKey(k=$k)", focus(v))
    }
    private fun answered(v: ProfessionsView, key: String, ok: Boolean = true) {
        v.onAck(JSONObject().put("type", "profack").put("op", "guide").put("key", key).put("ok", ok).apply { if (!ok) put("why", "that recipe is gone") })
        draw(v)
    }

    @Test fun anOlderAddonShowsOnlyThePin() {
        withButtons(gkeys = false)
        val v = room(landing = true)
        walkTo(v, "pin")
        press(v, "PADDDOWN")
        assertTrue("nothing under it but the foot (${focus(v)})", !focus(v).contains("GuideKey"))
    }

    @Test fun thePinGoesToTheMapAndNothingToTheGame() {
        withButtons()
        val v = room(landing = true)
        var got: Pair<ProfessionsModel.GuideSpot, String>? = null
        v.onGuidePin = { s, w -> got = s to w }
        walkTo(v, "pin"); taps.clear()
        draw(v, "6-guide-buttons")
        press(v, "PAD1")
        assertEquals("Telonis, Darnassus", got?.second); assertEquals(1, got?.first?.cont); assertEquals(9950.5, got!!.first.wx, 0.0)
        assertEquals(2280.25, got!!.first.wy, 0.0); assertEquals(1457, got!!.first.map)
        assertTrue("no tap ($taps)", taps.isEmpty())
    }

    /** the list can change between LevelSmith's sending it and the press: a recipe is named by its own key, not by its place here */
    @Test fun aRecipeIsPressedByItsOwnKey() {
        withButtons(optKeys = listOf(1, 7, 2))
        val v = room(landing = true)
        walkTo(v, "opt:7"); taps.clear()
        press(v, "PAD1")
        assertEquals(listOf(M.ROW_OPEN to colOf("opt:7")), taps.filter { it.first == M.ROW_OPEN })
        assertEquals(2160, chosen(v))
        for (l in listOf("es", "fr")) for (w in listOf("that recipe is gone", "needs a newer LevelSmith", "the add-on refused"))
            assertTrue("$l: $w", Tr.t(w, l) != w)
    }

    @Test fun chooseAProfessionOpensLevelSmithsPicker() {
        withButtons()
        val v = room(landing = true)
        walkTo(v, "picker"); draw(v, "11-guide-picker"); taps.clear()
        press(v, "PAD1")
        assertEquals(listOf(M.ROW_OPEN to colOf("picker")), taps.filter { it.first == M.ROW_OPEN })
        assertEquals("the tab stays", M.GUIDE, shown(v))
    }

    @Test fun anotherRecipeIsOneTapAndTheRoomChoosesItToo() {
        withButtons()
        val v = room(landing = true)
        walkTo(v, "opt:2"); draw(v, "7-guide-recipes"); taps.clear()
        press(v, "PAD1")
        assertEquals("LevelSmith's key, once", 1, taps.count { it == M.ROW_OPEN to colOf("opt:2") })
        assertEquals("the tab stays", M.GUIDE, shown(v)); assertEquals("its recipe chosen for Create", 2160, chosen(v))
        press(v, "PAD1")
        assertEquals("a second press waits for the answer", 1, taps.count { it.first == M.ROW_OPEN })
        withButtons(picked = 2160)
        answered(v, "opt:2")
        assertEquals("the count box at what the step needs of it", 12, count(v, 2160))
        taps.clear(); press(v, "PAD1")
        assertTrue("already the step's: nothing sent ($taps)", taps.none { it.first == M.ROW_OPEN })
    }

    @Test fun aRefusalIsSaidAtTheFoot() {
        withButtons()
        val v = room(landing = true)
        walkTo(v, "trainer"); taps.clear(); press(v, "PAD1")
        assertEquals(listOf(M.ROW_OPEN to colOf("trainer")), taps.toList())
        answered(v, "trainer", ok = false)
        assertEquals("that recipe is gone", field("message").get(v))
    }

    @Test fun theChecksSayWhatTheyWant() {
        withButtons()
        val v = room(landing = true)
        walkTo(v, "box:adv:1"); taps.clear(); press(v, "PAD1")
        assertEquals("off: on is asked for", listOf(M.ROW_OPEN to colOf("adv:1")), taps.toList())
        answered(v, "adv:1")
        shop(3, scope = "rank")
        draw(v)
        walkTo(v, "box:scope:rank"); taps.clear(); press(v, "PAD1")
        assertEquals("on: off is asked for", listOf(M.ROW_OPEN to colOf("scope:all")), taps.toList())
    }

    @Test fun theShoppingListOpensAndCloses() {
        withButtons()
        val v = room(landing = true)
        walkTo(v, "shop:1"); taps.clear(); press(v, "PAD1")
        assertEquals(listOf(M.ROW_OPEN to colOf("shop:1")), taps.toList())
        shop(9); answered(v, "shop:1")
        walkTo(v, "row:0"); draw(v, "8-guide-shopping")
        taps.clear(); press(v, "PAD1")
        assertTrue("a row is only a stop ($taps)", taps.isEmpty())
        walkTo(v, "shop:0"); draw(v, "9-guide-shopping-end"); press(v, "PAD1")
        assertEquals(listOf(M.ROW_OPEN to colOf("shop:0")), taps.toList())
        shop(0, off = true); answered(v, "shop:0")
        assertEquals("closed", null, ProfessionsStore.guideShop(android.os.SystemClock.uptimeMillis()))
    }

    /** the list opens and closes under the cursor: it stays at that place (it jumped to the page's top), and the next press works from there */
    @Test fun theCursorStaysAtTheListWhenItOpensAndCloses() {
        withButtons()
        val v = room(landing = true)
        walkTo(v, "shop:1"); press(v, "PAD1")
        shop(9); answered(v, "shop:1")
        assertEquals("opened: the list's first stop", "GuideKey(k=box:scope:rank)", focus(v))
        val top = field("listScroll").get(v) as Float
        assertTrue("... in view, not the page's top ($top)", top > 0f)
        press(v, "PADDDOWN")
        assertEquals("GuideKey(k=row:0)", focus(v))
        press(v, "PADDDOWN")
        assertEquals("GuideKey(k=row:1)", focus(v))
        shop(3); draw(v)
        assertEquals("rows bought away: the last one left", "GuideKey(k=row:0)", focus(v))
        shop(0); draw(v)
        assertEquals("none left: the button under them", "GuideKey(k=shop:0)", focus(v))
        press(v, "PAD1")
        shop(0, off = true); answered(v, "shop:0")
        assertEquals("closed: the button that opens it again", "GuideKey(k=shop:1)", focus(v))
        taps.clear(); press(v, "PAD1")
        assertEquals(listOf(M.ROW_OPEN to colOf("shop:1")), taps.toList())
    }

    private fun shuts() = taps.count { it == M.ROW_OPEN to colOf("shop:0") }
    private fun later(ms: Long) { ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS) }

    /** the Guide tab left with the list open: LevelSmith is told once, and asked again only when the list is still coming */
    @Test fun anotherTabClosesTheList() {
        withButtons()
        val v = room(landing = true)
        shop(3); v.refresh(); draw(v)
        assertEquals("on the tab it stays open ($taps)", 0, shuts())
        press(v, "PAD2")
        assertEquals("back on the first page: closed, once ($taps)", 1, shuts())
        v.refresh()
        assertEquals("its answer is waited for", 1, shuts())
        later(2_100); shop(3); v.refresh()
        assertEquals("still coming: once more", 2, shuts())
        shop(0, off = true); later(2_100); v.refresh()
        assertEquals("closed: nothing more", 2, shuts())
    }

    @Test fun leavingTheRoomClosesTheList() {
        withButtons()
        val v = room(landing = true)
        shop(3); v.refresh(); draw(v); taps.clear()
        v.leave()
        assertEquals("the room left ($taps)", 1, shuts())
        assertEquals("... before anything else it sends", M.ROW_OPEN to colOf("shop:0"), taps.first())
    }

    /** the list was asked for and the room left before it came: LevelSmith's answer finds nobody */
    @Test fun aListThatOpensAfterTheRoomWasLeftIsClosed() {
        withButtons()
        val v = room(landing = true)
        walkTo(v, "shop:1"); press(v, "PAD1")
        v.leave(); v.visibility = View.GONE; taps.clear()
        assertEquals(0, shuts())
        shop(3); v.refresh()
        assertEquals("($taps)", 1, shuts())
    }

    /** a window that is only hidden (a minimize, the lid) is no room left: the list is there again on the way back */
    @Test fun aHiddenWindowKeepsTheList() {
        withButtons()
        val v = room(landing = true)
        shop(3); v.refresh(); draw(v); taps.clear()
        (v.parent as View).visibility = View.INVISIBLE
        assertTrue(!v.isShown)
        shop(4); v.refresh()
        assertEquals("($taps)", 0, shuts())
    }

    @Test fun aFightClosesNothing() {
        withButtons()
        val v = room(landing = true)
        shop(3); v.refresh(); draw(v)
        val o = JSONObject((ProfessionsStore::class.java.getDeclaredField("overviewJson").apply { isAccessible = true }.get(ProfessionsStore)).toString())
        ProfessionsStore.onProf(o.put("cb", true), System.currentTimeMillis())
        taps.clear()
        v.leave(); v.visibility = View.GONE; v.refresh()
        assertTrue("nothing in a fight ($taps)", taps.isEmpty())
        ProfessionsStore.onProf(JSONObject(o.toString()).put("cb", false), System.currentTimeMillis())
        v.refresh()
        assertEquals("after it, the list left open is closed ($taps)", 1, shuts())
    }

    @Test fun aListNotHeardAnyMoreIsClosed() {
        shop(3)
        val now = android.os.SystemClock.uptimeMillis()
        assertTrue(ProfessionsStore.guideShop(now + 60_000L) != null)
        assertEquals(null, ProfessionsStore.guideShop(now + ProfessionsStore.SHOP_MS))
    }

    @Test fun theButtonsInSpanishAndFrench() {
        withButtons(); shop(5)
        for (lang in listOf("es", "fr")) {
            Tr.setChoice(app, lang)
            val v = room(landing = true)
            walkTo(v, "opt:3"); draw(v, "10-guide-buttons-$lang")
        }
        // LevelSmith's note, phrase by phrase (never "you can make 3 maintenant")
        assertEquals("%s réalisables maintenant".replace("%s", "3"), Tr.t("you can make 3 now", "fr"))
        assertEquals("~3s 20c de compra", Tr.t("about 3s 20c a craft to buy", "es"))
    }
}

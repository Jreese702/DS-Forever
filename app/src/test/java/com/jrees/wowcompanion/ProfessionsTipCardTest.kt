package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.View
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
 * Add-on p31 (a player's report on 1.0.60, "profession tooltips dont appear"; the user's pick 2026-12-19 "732 profession tooltips"): the
 * Professions room's reagent rows and the made item's header are touch targets and stops of the cursor; the tapped (or the cursor's) one
 * shows the game's tooltip in the shared card ([TipStack], as Bags), B or a tap elsewhere closes it.
 *
 *  - the book's `rtip` (item id -> lines) and `tipw` are read; the room logs one WCPROF line per book ([ProfessionsModel.tipLog]);
 *  - a finger on a reagent row: its card (the reagent's lines), the add-on told `kbd` (B the room's while it is up); B (the relayed
 *    PAD2) closes it, `nokbd`, and does NOT leave the room; B again leaves (Home), as before;
 *  - a tap elsewhere (a recipe in the list) closes it AND picks that recipe (one tap, as before);
 *  - the cursor: Up from Track walks the reagents then the made item's header, each showing its card; B on it: not Home (bLeadsHome);
 *  - in a fight nothing is asked of the add-on (the card shows, B leaves as before).
 * The checks always run; with PROF_SHOTS_DIR set the pictures go there (PROF_ART_ROOT = an art root laid out like the app's).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ProfessionsTipCardTest {
    private val out: File? = System.getenv("PROF_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private var padN = 0
    private val WHO = "Hero-Realm"
    private val KBD = 36
    private val NOKBD = 37

    private fun artRoot() {
        System.getenv("PROF_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root))
            UiKit.root = UiKit.root
        }
    }

    private fun profDoc(fight: Boolean = false): JSONObject {
        val lw = JSONObject().put("pos", 1).put("id", 165).put("name", "Leatherworking").put("icon", 133611).put("rank", 92).put("max", 150)
            .put("main", true).put("craft", true)
        return JSONObject().put("type", "prof").put("v", "p31").put("who", WHO).put("list", JSONArray().put(lw))
            .put("open", 165).put("openListed", true).put("held", true).put("mode", "page").put("tabs", true).put("sel", 2160).put("cb", fight)
            .put("ctl", JSONObject().put("page", 31).put("make:1", 5).put("free", 32).put("kbd", KBD).put("nokbd", NOKBD).put("space", 38).put("fav", 39))
            .put("pad", JSONObject().put("rows", JSONObject().put("prof", 1).put("profsel", 2).put("profopen", 3)))
    }

    private fun line(t: String, c: String? = null, r: String? = null, rc: String? = null) =
        JSONObject().put("t", t).apply { c?.let { put("c", it) }; r?.let { put("r", it) }; rc?.let { put("rc", it) } }

    private fun bookDoc(): JSONObject {
        fun g(item: Int, need: Int, name: String, icon: Int) = JSONObject().put("item", item).put("need", need).put("name", name).put("icon", icon)
        val cats = JSONArray().put(JSONObject().put("id", 2).put("name", "Armor Kits").put("ord", 1)).put(JSONObject().put("id", 3).put("name", "Chest").put("ord", 2))
        val vest = JSONObject().put("id", 2160).put("name", "Embossed Leather Vest").put("cat", 3).put("icon", 132719).put("diff", 1).put("slot", 1)
            .put("reag", JSONArray().put(g(2318, 8, "Light Leather", 134256)).put(g(2320, 4, "Coarse Thread", 132912)))
            .put("out", JSONObject().put("item", 2300).put("name", "Embossed Leather Vest").put("icon", 132719).put("q", 1).put("min", 1).put("max", 1))
            .put("tip", JSONArray().put(line("Embossed Leather Vest")).put(line("Chest", "ffffff", "Leather", "ffffff")).put(line("75 Armor")))
        val kit = JSONObject().put("id", 2152).put("name", "Light Armor Kit").put("cat", 2).put("icon", 133611).put("diff", 2).put("slot", 2)
            .put("reag", JSONArray().put(g(2318, 1, "Light Leather", 134256)))
            .put("out", JSONObject().put("item", 15564).put("name", "Light Armor Kit").put("icon", 133611).put("q", 1).put("min", 1).put("max", 1))
        val rtip = JSONObject()
            .put("2318", JSONArray().put(line("Light Leather", "ffffff")).put(line("Crafting Reagent", "66baff")).put(line("Max Stack: 200")))
            .put("2320", JSONArray().put(line("Coarse Thread", "ffffff")).put(line("Crafting Reagent", "66baff")))
        return JSONObject().put("type", "profrec").put("who", WHO).put("id", 165).put("name", "Leatherworking").put("rank", 92).put("max", 150)
            .put("cats", cats).put("r", JSONArray().put(vest).put(kit)).put("rtip", rtip).put("tipw", 1)
    }

    private fun store(fight: Boolean = false) {
        ProfessionsStore.init(app)
        val now = System.currentTimeMillis()
        ProfessionsStore.onProf(profDoc(fight), now)
        ProfessionsStore.onBook(bookDoc(), now)
        ProfessionsStore.onBags(JSONObject().put("items", JSONArray().put(JSONObject().put("id", 2318).put("count", 5))))
    }

    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
    }

    private fun pfield(name: String) = ProfessionsView::class.java.getDeclaredField(name).apply { isAccessible = true }
    private fun board(v: ProfessionsView) = pfield("board").get(v) as View
    private fun bfield(v: ProfessionsView, name: String) = board(v).javaClass.getDeclaredField(name).apply { isAccessible = true }

    private val sent = ArrayList<ProfessionsModel.Tap>()
    private var left = 0

    private fun room(): ProfessionsView {
        val v = ProfessionsView(app)
        // the add-on answers nokbd: B is the game's again from there on
        v.tapSink = { t -> sent.add(t); if (t.row == "prof" && t.col == NOKBD) v.onAck(JSONObject().put("type", "profack").put("op", "nokbd").put("ok", true)); true }
        v.onLeave = { left++ }
        lay(v); ShadowLooper.idleMainLooper()
        ProfessionsView::class.java.getDeclaredMethod("goTo", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, 165)
        @Suppress("UNCHECKED_CAST")
        (pfield("chosen").get(v) as HashMap<Int, Int>)[165] = 2160
        @Suppress("UNCHECKED_CAST")
        (pfield("railAt").get(v) as HashMap<Int, Int>)[165] = 3
        v.showRecipe(165, 2160, entering = false)                        // issue 752: the recipe open (level 3)
        lay(v)
        page(v)
        return v
    }

    private fun page(v: View): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (pass in 0 until 3) {
            lay(v)
            val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
            // icons decode off the UI thread; the card's quarter-second wait and fade-in (UiKit.TipFade) on the shadowed clock
            if (pass < 2) { Thread.sleep(60); ShadowSystemClock.advanceBy(Duration.ofMillis(250)); ShadowLooper.idleMainLooper() }
        }
        return b
    }

    private fun save(b: Bitmap, name: String) {
        val d = out ?: return
        d.mkdirs()
        File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun press(v: ProfessionsView, k: String) {
        page(v)
        v.onPad(JSONObject().put("type", "profpad").put("k", k).put("n", ++padN))
        ShadowLooper.idleMainLooper()
        page(v)
    }

    /** the board's touch targets this frame: (box, key's class name, key) */
    private fun hits(v: ProfessionsView): List<Triple<RectF, String, Any?>> {
        @Suppress("UNCHECKED_CAST")
        val list = bfield(v, "hits").get(board(v)) as List<Any>
        return list.map { h ->
            val r = h.javaClass.getDeclaredField("r").apply { isAccessible = true }.get(h) as RectF
            val k = h.javaClass.getDeclaredField("key").apply { isAccessible = true }.get(h)
            Triple(r, k?.javaClass?.simpleName ?: "", k)
        }
    }

    /** a finger tapping (x, y) in the page's coordinates (the page is drawn RoomTabRow.DY lower) */
    private fun tap(v: ProfessionsView, x: Float, y: Float) {
        val b = board(v)
        val t = android.os.SystemClock.uptimeMillis()
        b.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y + RoomTabRow.DY, 0))
        b.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 40, android.view.MotionEvent.ACTION_UP, x, y + RoomTabRow.DY, 0))
        ShadowLooper.idleMainLooper()
        page(v)
    }

    private fun tapKey(v: ProfessionsView, cls: String, nth: Int = 0) {
        val h = hits(v).filter { it.second == cls }.getOrNull(nth) ?: error("no $cls hit (${hits(v).map { it.second }})")
        tap(v, h.first.centerX(), h.first.centerY())
    }

    private fun shown(v: ProfessionsView): Any? = ProfessionsView::class.java.getDeclaredMethod("tipKey").apply { isAccessible = true }.invoke(v)
    private fun cardDrawn(v: ProfessionsView): RectF? = bfield(v, "tipDrawn").get(board(v)) as RectF?
    private fun kbdSent() = sent.count { it.row == "prof" && it.col == KBD }
    private fun nokbdSent() = sent.count { it.row == "prof" && it.col == NOKBD }

    @Before fun fresh() { TrackedRecipes.reset(); TrackedTasks.reset(); Tr.init(app); Settings.init(app); Tr.setChoice(app, "en"); artRoot(); sent.clear(); left = 0 }
    @After fun done() { TrackedRecipes.reset(); TrackedTasks.reset(); Tr.setChoice(app, "auto") }

    @Test fun theBookCarriesTheReagentTipsAndItsLogLine() {
        val b = ProfessionsModel.parseBook(bookDoc())
        assertEquals(setOf(2318, 2320), b.itemTips.keys)
        assertEquals("Crafting Reagent", b.itemTips[2320]!![1].t)
        assertEquals("66baff", b.itemTips[2320]!![1].c)
        assertEquals(1, b.tipWait)
        assertEquals("Max Stack: 200", ProfessionsModel.reagentTip(b, b.recipe(2160)!!.reag[0])[2].t)
        assertEquals("book 165: 2 recipes, 1 with tip, 2 reagent tips, 1 waiting", ProfessionsModel.tipLog(b))
        // an older add-on (no rtip, no tipw): none, nothing waiting
        val old = ProfessionsModel.parseBook(bookDoc().apply { remove("rtip"); remove("tipw") })
        assertTrue(old.itemTips.isEmpty()); assertEquals(0, old.tipWait)
        assertTrue(ProfessionsModel.reagentTip(old, old.recipe(2160)!!.reag[0]).isEmpty())
    }

    @Test fun aTapOnAReagentShowsItsCardAndBClosesIt() {
        store()
        val v = room()
        assertNull("no card at first", shown(v))
        assertEquals("two reagent rows and the made item's header are touch targets", 2, hits(v).count { it.second == "Reag" })
        assertEquals(1, hits(v).count { it.second == "Made" })
        tapKey(v, "Reag", 1)                                             // Coarse Thread
        assertEquals("the tapped reagent's card", "Reag(i=1)", shown(v).toString())
        assertNotNull("the card is drawn (the shared TipStack)", cardDrawn(v))
        assertEquals("B the room's already for the open recipe: kbd told once in all", 1, kbdSent())
        assertFalse("B now closes the card, not Home", v.bLeadsHome())
        save(page(v), "tip_1_reagent_card")
        // B (the relayed PAD2, B the room's): the card goes, the room stays, B the game's again
        press(v, "PAD2")
        assertNull("B closed the card", shown(v))
        assertNull("no card drawn", cardDrawn(v))
        assertEquals("the room was not left", 0, left)
        assertEquals("B is still the room's: the recipe is open", 0, nokbdSent())
        press(v, "PAD2")
        assertEquals("B again: the list (two recipes: the room's first page)", 2, pfield("level").getInt(v)); assertEquals(0, left)
        assertEquals("nokbd: B back to the game's", 1, nokbdSent())
        assertTrue("B leads Home again", v.bLeadsHome())
        press(v, "PAD2")
        assertEquals("B again: Home, as before", 1, left)
    }

    @Test fun aTapElsewhereClosesItAndStillPicksTheRecipe() {
        store()
        val v = room()
        tapKey(v, "Reag", 0)
        assertEquals("Reag(i=0)", shown(v).toString())
        // the card itself takes a finger without closing
        cardDrawn(v)!!.let { r -> tap(v, r.centerX(), r.top + 20f) }
        assertEquals("a tap on the card keeps it", "Reag(i=0)", shown(v).toString())
        // a tap elsewhere closes it and does what it always does: on the slim list, one level back
        tap(v, 100f, 400f)
        assertNull("a tap elsewhere closed the card", shown(v))
        assertEquals("and the same tap went back to the list", 2, pfield("level").getInt(v))
        assertEquals("nokbd after the kbd", 1, nokbdSent())
        tapKey(v, "Rec", 2)                                              // (a row and its star each) the other recipe: Light Armor Kit
        @Suppress("UNCHECKED_CAST")
        assertEquals("one tap opens the recipe", 2152, (pfield("chosen").get(v) as HashMap<Int, Int>)[165])
        assertEquals(3, pfield("level").getInt(v))
        // the made item's header: its card (the made item's own lines)
        tapKey(v, "Made")
        assertEquals("Made", shown(v).toString().substringAfterLast('$').substringBefore('@'))
        save(page(v), "tip_2_made_item_card")
    }

    @Test fun theCursorWalksTheReagentsAndShowsEachCard() {
        store()
        val v = room()
        val track = Class.forName("com.jrees.wowcompanion.ProfessionsView\$Fk\$Track").getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)
        pfield("focus").set(v, track)
        page(v)
        press(v, "PADDUP")
        assertEquals("Up from Track: the last reagent, its card", "Reag(i=1)", shown(v).toString())
        assertNotNull(cardDrawn(v))
        assertFalse(v.bLeadsHome())
        save(page(v), "tip_3_cursor_on_reagent")
        press(v, "PADDUP")
        assertEquals("Reag(i=0)", shown(v).toString())
        press(v, "PADDUP")
        assertTrue("then the made item's header", shown(v).toString().contains("Made"))
        // B closes; A opens it again; Down moves on and shows the next one
        press(v, "PAD2")
        assertNull(shown(v)); assertEquals(0, left)
        press(v, "PAD1")
        assertTrue("A: the card again", shown(v).toString().contains("Made"))
        press(v, "PADDDOWN"); press(v, "PADDDOWN"); press(v, "PADDDOWN")
        assertNull("Down past the reagents: Track, no card", shown(v))
        assertEquals("Track", pfield("focus").get(v)!!.javaClass.simpleName)
        assertFalse("B goes back to the list, not Home", v.bLeadsHome())
    }

    @Test fun inAFightNothingIsAskedOfTheAddOn() {
        store(fight = true)
        val v = room()
        tapKey(v, "Reag", 0)
        assertEquals("the card shows", "Reag(i=0)", shown(v).toString())
        assertEquals("no kbd in a fight (the take cannot change)", 0, kbdSent())
        assertTrue("B is still the game's in a fight: it leads Home on the press, as before", v.bLeadsHome())
    }

    @Test fun aStopThatVanishesGivesBBack() {
        store()
        val v = room()
        tapKey(v, "Reag", 1)                                             // the vest's second reagent
        assertEquals(1, kbdSent())
        // another recipe with ONE reagent comes up with no tap of the room's (the add-on's selection): the stop is gone in the draw
        @Suppress("UNCHECKED_CAST")
        (pfield("chosen").get(v) as HashMap<Int, Int>)[165] = 2152
        page(v); ShadowLooper.idleMainLooper(); page(v)
        assertNull("no card", shown(v))
        assertEquals("the recipe is still open: B stays the room's, nothing told", 0, nokbdSent())
        assertFalse(v.bLeadsHome())
        press(v, "PAD2")
        assertEquals("back on the list: nokbd, once", 1, nokbdSent())
        assertTrue(v.bLeadsHome())
    }
}

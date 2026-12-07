package com.jrees.wowcompanion

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper

/**
 * feat/professions-pass: THE CATEGORY RAIL AND FAVORITES, driven like the player does (the user's pick, 2026-12-07: option A, "a but also
 * let me mark favorites"; the coordinator: "the D-pad and touch both have to work"). The real ProfessionsView, attached and drawn, its
 * taps recorded instead of sent:
 *  - D-pad: Left from the chosen recipe reaches its category on the rail; Up / Down on the rail SHOWS the entry at once; Right goes into
 *    its recipes; Up from a category reaches Favorites first on the rail;
 *  - Select on a recipe: its select tap, then ctl `fav` (the add-on marks its selected recipe); Select on the rail: nothing;
 *  - touch: a tap on a rail entry shows it; a finger HELD on a recipe marks it (the select, then `fav`), and its release does nothing
 *    more; a plain tap on a recipe never marks it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@LooperMode(LooperMode.Mode.PAUSED)
class ProfessionsRailRoomTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val M = ProfessionsModel
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val taps = ArrayList<Pair<String, Int>>()
    private var padN = 0

    // Materials 1 (3 recipes), Armor Kits 2 (2), Chest 3 (3); Light Armor Kit (2152) a favorite
    private val recipes = listOf(
        Triple(2881, "Light Leather", 1), Triple(3816, "Cured Light Hide", 1), Triple(3817, "Cured Medium Hide", 1),
        Triple(2152, "Light Armor Kit", 2), Triple(2165, "Medium Armor Kit", 2),
        Triple(7126, "Handstitched Leather Vest", 3), Triple(2160, "Embossed Leather Vest", 3), Triple(3762, "Hillman's Leather Vest", 3))
    private fun slotOf(id: Int) = recipes.indexOfFirst { it.first == id } + 1

    @Before fun store() {
        Tr.init(app); Settings.init(app)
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
            .put("cats", cats).put("r", rs).put("fav", JSONArray().put(2152)), now)
    }

    /** [shown]: the rail entry the room shows (null: the chosen recipe's category) */
    private fun room(shown: Int? = null): ProfessionsView {
        val act = Robolectric.buildActivity(Activity::class.java).setup().get()
        val v = ProfessionsView(act)
        v.tapSink = { t -> taps.add(t.row to t.col); true }
        // the chosen recipe first (the game's selection), then the room on screen on Leatherworking
        @Suppress("UNCHECKED_CAST")
        (field("chosen").get(v) as HashMap<Int, Int>)[165] = 2152
        @Suppress("UNCHECKED_CAST")
        if (shown != null) (field("railAt").get(v) as HashMap<Int, Int>)[165] = shown
        ProfessionsView::class.java.getDeclaredMethod("goTo", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, 165)
        act.setContentView(v)
        ShadowLooper.idleMainLooper()
        draw(v)
        taps.clear()
        return v
    }

    private fun field(name: String) = ProfessionsView::class.java.getDeclaredField(name).apply { isAccessible = true }
    private fun focus(v: ProfessionsView) = field("focus").get(v)?.toString()
    @Suppress("UNCHECKED_CAST")
    private fun rail(v: ProfessionsView) = ProfessionsView::class.java.getDeclaredMethod("railOf", ProfessionsModel.Book::class.java, List::class.java)
        .apply { isAccessible = true }.invoke(v, ProfessionsStore.book(165), ProfessionsModel.rail(ProfessionsStore.book(165)!!, ProfessionsStore.counts, true, ProfessionsModel.Filter())) as Int
    private fun board(v: ProfessionsView) = field("board").get(v) as View

    private fun draw(v: ProfessionsView) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        ShadowLooper.idleMainLooper()
    }

    private fun press(v: ProfessionsView, k: String) {
        v.onPad(JSONObject().put("type", "profpad").put("k", k).put("n", ++padN))
        draw(v)
    }

    /** a finger at the page's ([x], [y]) (the page is drawn RoomTabRow.DY lower); [holdMs] before it lifts */
    private fun finger(v: ProfessionsView, x: Float, y: Float, holdMs: Long) {
        val bd = board(v)
        val t0 = SystemClock.uptimeMillis()
        bd.dispatchTouchEvent(MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, x, y + RoomTabRow.DY, 0))
        if (holdMs > 0) ShadowLooper.idleMainLooper(holdMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        val t1 = SystemClock.uptimeMillis()
        bd.dispatchTouchEvent(MotionEvent.obtain(t0, t1, MotionEvent.ACTION_UP, x, y + RoomTabRow.DY, 0))
        draw(v)
    }

    private val favTap = M.ROW_CTL to 39

    @Test fun theDpadWalksTheRailAndItsRecipes() {
        val v = room()
        assertEquals("the chosen recipe's category shows", 2, rail(v))
        press(v, "PADDLEFT")
        assertEquals("Left from the recipe: its category on the rail", "Cat(id=2)", focus(v))
        press(v, "PADDUP")
        assertEquals("Up on the rail: Materials", "Cat(id=1)", focus(v))
        assertEquals("... shown at once", 1, rail(v))
        press(v, "PADDRIGHT")
        assertTrue("Right: into Materials' recipes (${focus(v)})", focus(v)!!.startsWith("Rec(id=") &&
            recipes.first { "Rec(id=${it.first})" == focus(v) }.third == 1)
        press(v, "PADDLEFT"); press(v, "PADDUP")
        assertEquals("Up from Materials: Favorites, first on the rail", "Cat(id=${M.FAVORITES})", focus(v))
        assertEquals(M.FAVORITES, rail(v))
        press(v, "PADDRIGHT")
        assertEquals("Favorites lists the marked recipe", "Rec(id=2152)", focus(v))
        press(v, "PADDDOWN"); press(v, "PADDLEFT")
        assertTrue("no game action from walking (${taps})", taps.none { it == favTap })
    }

    @Test fun selectMarksTheRecipeUnderTheCursor() {
        val v = room()
        press(v, "PADDLEFT"); press(v, "PADDUP"); press(v, "PADDRIGHT")          // Materials' first recipe
        val id = Regex("""Rec\(id=(\d+)\)""").find(focus(v)!!)!!.groupValues[1].toInt()
        taps.clear()
        press(v, "PADBACK")
        assertEquals("Select: the recipe selected first, then ctl fav", listOf(M.ROW_SEL to slotOf(id), favTap), taps)
        taps.clear()
        press(v, "PADDLEFT"); press(v, "PADBACK")
        assertTrue("Select on the rail: nothing ($taps)", taps.isEmpty())
    }

    @Test fun anEmptyFavoritesStartsTheCursorOnItsEntryNeverTheTabs() {
        val cats = JSONArray().put(JSONObject().put("id", 2).put("name", "Armor Kits").put("ord", 0))
        ProfessionsStore.onBook(JSONObject().put("type", "profrec").put("id", 165).put("name", "Leatherworking").put("rank", 92).put("max", 150)
            .put("cats", cats).put("r", JSONArray().put(JSONObject().put("id", 2152).put("name", "Light Armor Kit").put("cat", 2).put("diff", 2)
                .put("slot", 1))), System.currentTimeMillis())
        val v = room(shown = M.FAVORITES)
        assertEquals("Favorites shown, none marked", M.FAVORITES, rail(v))
        assertEquals("the cursor on the Favorites entry (its recipe is not on screen)", "Cat(id=${M.FAVORITES})", focus(v))
        press(v, "PADDLEFT")
        assertEquals("Left there stays in the room (no tab opened)", "Cat(id=${M.FAVORITES})", focus(v))
        assertEquals(M.FAVORITES, rail(v))
        press(v, "PADDDOWN"); press(v, "PADDRIGHT")
        assertEquals("Down, Right: Armor Kits' recipe", "Rec(id=2152)", focus(v))
    }

    @Test fun touchPicksARailEntryAndAHeldFingerMarksARecipe() {
        val v = room()
        val railY = { k: Int -> ProfessionsView.LIST_TOP + k * ProfessionsView.RAIL_ROW + 29f }
        val recY = { k: Int -> ProfessionsView.LIST_TOP + k * ProfessionsView.REC_ROW + 42f }
        finger(v, 100f, railY(3), 0)                                              // Favorites, Materials, Armor Kits, CHEST
        assertEquals("a tap on Chest shows it", 3, rail(v))
        taps.clear()
        finger(v, 400f, recY(0), 0)
        assertTrue("a plain tap on a recipe never marks it ($taps)", taps.none { it == favTap })
        taps.clear()
        finger(v, 400f, recY(1), 700)
        assertEquals("a finger held on a recipe: marked once (select, then fav), the release adds nothing ($taps)", 1, taps.count { it == favTap })
        assertTrue(taps.first().first == M.ROW_SEL)
    }
}

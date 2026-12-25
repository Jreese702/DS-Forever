package com.jrees.wowcompanion

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.io.File
import java.util.concurrent.TimeUnit
import com.jrees.wowcompanion.ProfessionsModel as M

/**
 * Issue 752, the owner's "a menu that like, starts larger and shifts smaller to the left as each level is open": the Professions page in three
 * levels (the entries, the open entry's recipes, one recipe). The add-on is played by [game]: it answers the select and kbd / nokbd taps.
 *  - B goes 3 -> 2 -> 1 -> Home, the add-on told once per change, never in a fight; while a craft runs B is its cancel at every level;
 *  - X makes the recipe under the cursor and no other;
 *  - a book of up to 20 recipes has no first page, except with LevelSmith's Guide; By type / By skill is remembered;
 *  - the list shrinking under the cursor, the search, the filter and every other way into the room land on a sensible level.
 * With PROF_SHOTS_DIR set the pictures of the levels go there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ProfessionsLevelsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val out = System.getenv("PROF_SHOTS_DIR")?.let { File(it) }
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val KBD = 36; private val NOKBD = 37; private val MAKE = 5
    private val sent = ArrayList<M.Tap>()
    private var left = 0
    private var padN = 0
    // ---- what the game says
    private var addon = "p33"; private var sel = 0; private var kbd = false; private var fight = false
    private var busy: JSONObject? = null; private var open = 165; private var rank = 92; private var max = 150
    /** the game answers the select taps (false: they are on their way) */
    private var answers = true

    private fun skill(pos: Int, id: Int, name: String, main: Boolean) = JSONObject().put("pos", pos).put("id", id).put("name", name)
        .put("rank", rank).put("max", max).put("main", main).put("craft", true)
    private fun game() {
        ProfessionsStore.onProf(JSONObject().put("type", "prof").put("v", addon).put("who", "Hero-Realm")
            .put("list", JSONArray().put(skill(1, 165, "Leatherworking", true)).put(skill(2, 197, "Tailoring", true)))
            .put("open", open).put("openListed", true).put("held", true).put("mode", "page").put("tabs", true).put("sel", sel).put("cb", fight)
            .put("kbd", kbd).apply { busy?.let { put("busy", it) } }
            .put("ctl", JSONObject().put("page", 31).put("make:1", MAKE).put("free", 32).put("kbd", KBD).put("nokbd", NOKBD).put("space", 38).put("fav", 39))
            .put("pad", JSONObject().put("rows", JSONObject().put(M.ROW_CTL, 1).put(M.ROW_SEL, 2).put(M.ROW_OPEN, 3))), System.currentTimeMillis())
    }

    /** [n] recipes in three categories; difficulties 0..3 in turn, every ninth not said; the recipe 1000 + i */
    private fun book(n: Int, skip: Set<Int> = emptySet(), id: Int = 165) {
        val cats = JSONArray(); for ((k, c) in listOf("Materials", "Chest", "Cloaks").withIndex()) cats.put(JSONObject().put("id", k + 1).put("name", c).put("ord", k))
        val rs = JSONArray()
        for (i in 0 until n) if (i !in skip) rs.put(JSONObject().put("id", 1000 + i).put("name", "Recipe %02d".format(i)).put("cat", i % 3 + 1)
            .apply { if (i % 9 != 8) put("diff", i % 4) }.put("triv", 100 + i).put("slot", i + 1)
            .put("reag", JSONArray().put(JSONObject().put("item", 2318).put("need", 1).put("name", "Light Leather"))
                .put(JSONObject().put("item", 2320).put("need", 1).put("name", "Coarse Thread")))
            .put("out", JSONObject().put("item", 5000 + i).put("name", "Recipe %02d".format(i)).put("q", 1).put("min", 1).put("max", 1)))
        ProfessionsStore.onBook(JSONObject().put("type", "profrec").put("who", "Hero-Realm").put("id", id).put("name", if (id == 165) "Leatherworking" else "Tailoring")
            .put("rank", rank).put("max", max).put("cats", cats).put("r", rs), System.currentTimeMillis())
    }
    private fun bags(leather: Int = 40) {
        ProfessionsStore.onBags(JSONObject().put("items", JSONArray().put(JSONObject().put("id", 2318).put("count", leather))
            .put(JSONObject().put("id", 2320).put("count", 40))))
    }
    private fun guide() = ProfessionsStore.onGuide(JSONObject().put("type", "lsguide").put("v", "lsds1").put("who", "").put("p",
        JSONObject().put("prof", "Leatherworking").put("skill", 92).put("total", 300).put("done", false).put("n", 1).put("of", 9)
            .put("step", JSONObject().put("n", 8).put("from", 90).put("to", 100).put("learned", true).put("rid", 1004).put("name", "Recipe 04"))))

    @Before fun fresh() {
        Tr.init(app); Settings.init(app); Tr.setChoice(app, "en"); ProfessionsStore.init(app)
        for (f in listOf("guide", "guideJson")) ProfessionsStore::class.java.getDeclaredField(f).apply { isAccessible = true }.set(ProfessionsStore, null)
        app.getSharedPreferences("professions_room", 0).edit().clear().commit()
        TrackedRecipes.reset(); TrackedTasks.reset()
        answers = true
        game(); book(30); bags()
    }
    @After fun done() { Tr.setChoice(app, "auto"); TrackedRecipes.reset(); TrackedTasks.reset() }

    private fun room(): ProfessionsView {
        val act = Robolectric.buildActivity(Activity::class.java).setup().get()
        val v = ProfessionsView(act)
        v.tapSink = { t ->
            sent.add(t)
            when {
                t.row == M.ROW_SEL && answers -> { sel = 999 + t.col; game() }
                t.row == M.ROW_CTL && t.col == KBD -> { kbd = true; game() }
                t.row == M.ROW_CTL && t.col == NOKBD -> { kbd = false; game() }
            }
            true
        }
        v.onLeave = { left++ }
        ProfessionsView::class.java.getDeclaredMethod("goTo", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, 165)
        act.setContentView(v)
        settle(v); sent.clear()
        return v
    }

    private fun f(name: String) = ProfessionsView::class.java.getDeclaredField(name).apply { isAccessible = true }
    private fun call(v: ProfessionsView, name: String) = ProfessionsView::class.java.getDeclaredMethod(name).apply { isAccessible = true }.invoke(v)
    private fun level(v: ProfessionsView) = f("level").getInt(v)
    private fun focus(v: ProfessionsView) = f("focus").get(v)?.toString()?.replace(Regex(".*\\$|@.*"), "") ?: "null"
    @Suppress("UNCHECKED_CAST") private fun chosen(v: ProfessionsView) = (f("chosen").get(v) as HashMap<Int, Int>)[165]
    private fun entry(v: ProfessionsView) = ProfessionsView::class.java.declaredMethods.first { it.name == "railOf" && it.parameterCount == 2 }
        .apply { isAccessible = true }.invoke(v, ProfessionsStore.book(165), M.rail(ProfessionsStore.book(165)!!, ProfessionsStore.counts, true, M.Filter())) as Int
    private fun search(v: ProfessionsView) = f("search").get(v) as android.widget.EditText

    private fun draw(v: ProfessionsView, shot: String? = null) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        ShadowLooper.idleMainLooper()
        if (shot != null) out?.let { d -> d.mkdirs(); File(d, "levels_$shot.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
    private fun later(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
    /** the cursor has rested, everything asked was answered */
    private fun settle(v: ProfessionsView) { draw(v); later(250); v.refresh(); draw(v); draw(v) }
    private fun raw(v: ProfessionsView, k: String) = v.onPad(JSONObject().put("type", "profpad").put("k", k).put("n", ++padN))
    private fun press(v: ProfessionsView, vararg ks: String) { for (k in ks) { raw(v, k); settle(v) } }
    /** what the game says changed */
    private fun says(v: ProfessionsView, set: () -> Unit) { set(); game(); v.refresh(); settle(v) }
    private fun kbds() = sent.count { it.row == M.ROW_CTL && it.col == KBD }
    private fun nokbds() = sent.count { it.row == M.ROW_CTL && it.col == NOKBD }
    private fun makes() = sent.count { it.row == M.ROW_CTL && it.col == MAKE }

    // ---- B

    @Test fun bGoesOneLevelBackEachTimeThenHome() {
        val v = room()
        draw(v, "1")
        assertEquals(1, level(v)); assertTrue(v.bLeadsHome())
        press(v, "PADDDOWN"); val cat = focus(v)
        press(v, "PAD1", "PADDDOWN", "PADDDOWN"); val rec = focus(v)
        draw(v, "2")
        assertEquals(2, level(v)); assertEquals("the add-on told once, at the opening", 1, kbds()); assertFalse(v.bLeadsHome())
        press(v, "PAD1")
        draw(v, "3")
        assertEquals(3, level(v)); assertEquals("nothing more told", 1, kbds() + nokbds())
        assertEquals("the cursor on the open recipe in the slim list", rec, focus(v))
        press(v, "PAD2")
        assertEquals(2, level(v)); assertEquals("to the same recipe", rec, focus(v)); assertEquals(0, nokbds())
        press(v, "PAD2")
        assertEquals(1, level(v)); assertEquals("to the same category", cat, focus(v))
        assertEquals("B the game's again: told once", 1, nokbds()); assertEquals(1, kbds()); assertTrue(v.bLeadsHome())
        assertEquals("the room was never left on the way", 0, left)
        press(v, "PAD2")
        assertEquals("B on the first page: Home", 1, left)
    }

    @Test fun quickPressesWaitForTheNewLevelAndBNeedsNone() {
        val v = room()
        raw(v, "PAD1"); raw(v, "PADDDOWN"); raw(v, "PAD1")                 // no drawing between them
        settle(v)
        assertEquals("open the category, down one, open that recipe", 3, level(v)); assertEquals("Rec(id=1024)", focus(v))
        raw(v, "PAD2"); raw(v, "PAD2"); settle(v)
        assertEquals("two B: two levels", 1, level(v)); assertEquals(0, left)
    }

    @Test fun inAFightNothingIsToldAndBKeepsWhatItDid() {
        val v = room()
        says(v) { fight = true }
        press(v, "PAD1")
        assertEquals("the level opens", 2, level(v))
        assertEquals("nothing told", 0, kbds() + nokbds()); assertTrue("B is the game's", v.bLeadsHome())
        says(v) { fight = false }
        assertEquals("told once the fight is over", 1, kbds()); assertFalse(v.bLeadsHome())
        says(v) { fight = true }
        assertFalse("given before a fight, it stays the room's", v.bLeadsHome())
        press(v, "PAD2")
        assertEquals(1, level(v)); assertEquals("not given back in the fight", 0, nokbds())
        says(v) { fight = false }
        assertEquals("... but after it", 1, nokbds()); assertTrue(v.bLeadsHome())
    }

    private val craft get() = JSONObject().put("id", 1027).put("n", 3).put("made", 0).put("castMs", 3000)

    @Test fun aCraftAtLevelsTwoAndThreeTellsTheNewAddonNothing() {
        for (lv in 2..3) {
            sent.clear(); kbd = false; busy = null; game()
            val v = room()
            repeat(lv - 1) { press(v, "PAD1") }
            assertEquals(lv, level(v)); assertEquals(1, kbds())
            says(v) { busy = craft }; draw(v, "${lv}_craft")
            assertEquals("level $lv, the craft began: the add-on makes B its cancel by itself", 1, kbds() + nokbds())
            says(v) { busy = null }
            assertEquals("level $lv, the craft ended: B is the room's as it was", 1, kbds() + nokbds())
            press(v, "PAD2")
            assertEquals("the next B goes back", lv - 1, level(v)); assertEquals(0, left)
        }
    }

    @Test fun anOlderAddonGetsBBackForTheCraft() {
        addon = "p32"; game()
        val v = room()
        press(v, "PAD1", "PAD1")
        assertEquals(1, kbds())
        says(v) { busy = craft }
        assertEquals("the craft began: its cancel needs nokbd there", 1, nokbds())
        assertEquals(3, level(v))
        says(v) { busy = null }
        assertEquals("it ended: B the room's again", 2, kbds()); assertEquals(1, nokbds())
    }

    @Test fun theSearchKeyboardClosedOnAnOpenCategoryKeepsB() {
        val v = room()
        press(v, "PAD1"); assertEquals(1, kbds())
        ProfessionsView::class.java.getDeclaredMethod("openKb", Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, false)
        draw(v)
        assertTrue(f("kbOpen").getBoolean(v))
        call(v, "closeKb"); settle(v)
        assertEquals("open and closed: nothing told, B was and stays the room's", 1, kbds() + nokbds())
        assertFalse(v.bLeadsHome())
        press(v, "PAD2")
        assertEquals(1, level(v)); assertEquals(1, nokbds())
        // from the first page: asked at the opening, given back at the closing
        sent.clear()
        ProfessionsView::class.java.getDeclaredMethod("openKb", Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, false)
        draw(v); call(v, "closeKb"); settle(v)
        assertEquals(1, kbds()); assertEquals(1, nokbds())
    }

    @Test fun leavingGivesBBackOnce() {
        val v = room()
        press(v, "PAD1", "PAD1")
        v.leave(); v.visibility = View.GONE
        assertTrue("at most one nokbd ($sent)", nokbds() <= 1)
        assertFalse("nothing asks for B after it", f("bOurs").getBoolean(v))
        assertEquals(1, kbds())
    }

    // ---- X

    @Test fun xMakesOnlyTheRecipeUnderTheCursor() {
        val v = room()
        press(v, "PAD1")
        assertEquals("Rec(id=1027)", focus(v)); assertEquals("chosen, its answer here", 1027, sel)
        sent.clear()
        raw(v, "PADDDOWN"); draw(v)
        raw(v, "PAD3"); draw(v)
        assertEquals("right after a step: nothing", 0, makes())
        settle(v)
        assertEquals("rested: the game's choice follows", 1024, sel); assertEquals(1024, chosen(v))
        press(v, "PAD3")
        assertEquals("X from the list makes it", 1, makes())
    }

    @Test fun xWaitsForTheGamesAnswer() {
        val v = room()
        press(v, "PAD1")
        answers = false; sent.clear()
        raw(v, "PADDDOWN"); draw(v); later(210); draw(v)
        assertEquals("the choice is on its way", 1, sent.count { it.row == M.ROW_SEL })
        raw(v, "PAD3"); draw(v)
        assertEquals("not answered: X does nothing", 0, makes())
        // back up before the answer: the game still says the first recipe, whose tap is about to be overtaken
        raw(v, "PADDUP"); draw(v); later(210); draw(v)
        assertEquals("the first recipe is asked for again", 2, sent.count { it.row == M.ROW_SEL })
        raw(v, "PAD3"); draw(v)
        assertEquals(0, makes())
        v.onAck(JSONObject().put("type", "profack").put("op", "select").put("id", 1027).put("ok", true)); settle(v)
        press(v, "PAD3")
        assertEquals("answered: X makes the recipe under the cursor", 1, makes()); assertEquals("Rec(id=1027)", focus(v))
    }

    // ---- the first page

    @Test fun upToTwentyRecipesAreOneList() {
        book(20)
        var v = room()
        assertEquals("20: the list at once", 2, level(v)); assertEquals(M.ALL, entry(v)); assertTrue(v.bLeadsHome())
        assertEquals("the one that turns grey last is at the top", "Rec(id=1019)", focus(v))
        draw(v, "short")
        press(v, "PAD1"); assertEquals(3, level(v)); press(v, "PAD2"); assertEquals(2, level(v))
        assertEquals(0, left); press(v, "PAD2"); assertEquals("B leaves from the list", 1, left)
        book(21); v = room()
        assertEquals("21: the first page", 1, level(v))
        book(3); guide(); v = room()
        assertEquals("with LevelSmith's Guide it always stays", 1, level(v))
        assertEquals(M.GUIDE, M.rail(ProfessionsStore.book(165)!!, emptyMap(), true, M.Filter(), ProfessionsStore.guide).first().id)
    }

    @Test fun byTypeOrBySkillIsRemembered() {
        var v = room()
        press(v, "PAD4")
        assertTrue(f("bySkill").getBoolean(v)); assertTrue(focus(v), focus(v).startsWith("Cat(id=-1"))
        draw(v, "1_skill")
        press(v, "PADDDOWN")
        assertTrue("one column of groups (${focus(v)})", focus(v).startsWith("Cat(id=-1"))
        v = room()
        assertTrue("a new start of the app: as it was left", f("bySkill").getBoolean(v))
        press(v, "PAD4")
        assertFalse(f("bySkill").getBoolean(room()))
        press(v, "PAD1", "PAD4")
        assertFalse("Y inside a category turns nothing", f("bySkill").getBoolean(v))
        assertTrue("... and tells the game nothing", sent.none { it.row == M.ROW_OPEN })
    }

    @Test fun theSkillGroupsLoseNoRecipe() {
        val b = ProfessionsStore.book(165)!!
        val rail = M.skillRail(b, emptyMap(), true, M.Filter())
        assertEquals(listOf(-10, -11, -12, -13, -14), rail.map { it.id })
        assertEquals("every recipe in one group", b.recipes.size, rail.sumOf { it.count })
        assertEquals("the unknown ones have their own", b.recipes.count { it.diff !in 0..3 }, rail.last().count)
        val first = M.railItems(b, M.SKILL, emptyMap(), true, M.Filter()).map { it.recipe.triv }
        assertEquals("turning grey last first", first.sortedDescending(), first)
        book(8)
        assertEquals("none unknown: no such group, the four always", listOf(-10, -11, -12, -13),
            M.skillRail(ProfessionsStore.book(165)!!, emptyMap(), true, M.Filter()).map { it.id })
    }

    @Test fun theTrainerIsNamedOnlyWhenTheLimitIsKnown() {
        fun s(r: Int, m: Int) = M.Skill(r, m, 0)
        assertTrue(M.needsTrainer(s(150, 150)))
        assertFalse(M.needsTrainer(s(149, 150)))
        assertFalse("nothing above 300", M.needsTrainer(s(300, 300)))
        assertFalse("not known", M.needsTrainer(s(0, 0)))
        rank = 150; max = 150; game(); book(30)
        val v = room(); press(v, "PAD4"); draw(v, "1_skill_cap")
    }

    // ---- a list that changes under the cursor

    @Test fun aRecipeThatLeavesTheListStaysWhileItIsTheChosenOne() {
        val v = room()
        for (i in listOf("onlyMakeable")) f(i).setBoolean(v, true)
        press(v, "PAD1", "PADDDOWN")
        val at = focus(v)
        assertEquals("Rec(id=1024)", at)
        bags(leather = 0); v.refresh(); settle(v)
        assertEquals("its materials used up: still under the cursor", at, focus(v)); assertEquals(1024, chosen(v))
        press(v, "PAD1")
        assertEquals(3, level(v)); assertEquals(1024, chosen(v))
        // the game forgets the recipe (unlearned): no crash, a place that exists
        book(30, skip = setOf(24)); v.refresh(); settle(v)
        assertTrue(focus(v), focus(v) != "Rec(id=1024)")
        assertEquals("its list, not an empty page", 2, level(v)); assertEquals(View.VISIBLE, search(v).visibility)
        press(v, "PAD2"); assertEquals(1, level(v))
    }

    @Test fun theSearchFindsInEveryCategoryAndGoesBackWhereItBegan() {
        val v = room()
        press(v, "PADDDOWN"); val from = level(v)
        search(v).setText("Recipe 1"); settle(v)
        assertEquals(2, level(v)); assertEquals(M.SEARCH, entry(v))
        press(v, "PADDDOWN")
        assertEquals("the hits of all three categories", 10, M.railItems(ProfessionsStore.book(165)!!, M.SEARCH, emptyMap(), true, M.Filter("Recipe 1")).size)
        draw(v, "2_search")
        search(v).setText("zzz"); settle(v)
        press(v, "PAD3"); assertEquals("nothing found: X makes nothing", 0, makes())
        search(v).setText(""); settle(v)
        assertEquals("the words gone: where it began", from, level(v))
        search(v).setText("Recipe 1"); settle(v)
        press(v, "PAD2")
        assertEquals("B ends the search", 1, level(v)); assertEquals("", search(v).text.toString()); assertEquals(0, left)
    }

    @Test fun theFilterIsAStopOfTheCursorOnEveryLevel() {
        val v = room()
        for (lv in 1..3) {
            assertEquals(lv, level(v))
            repeat(12) { if (focus(v) != "Search") press(v, "PADDUP") }
            assertEquals("Search", focus(v))
            press(v, if (lv < 3) "PADDRIGHT" else "PADDLEFT")
            assertEquals("level $lv", "Filter", focus(v))
            press(v, "PAD1")
            assertTrue(f("filterOpen").getBoolean(v)); assertEquals("FilterRow(i=0)", focus(v))
            draw(v, "${lv}_filter")
            press(v, "PADDDOWN", "PAD1")
            assertTrue("Have Materials", f("onlyMakeable").getBoolean(v))
            press(v, "PAD1"); assertFalse(f("onlyMakeable").getBoolean(v))
            press(v, "PAD2")
            assertFalse("B closes the menu", f("filterOpen").getBoolean(v)); assertEquals("... only it", lv, level(v)); assertEquals("Filter", focus(v))
            press(v, "PADDDOWN")
            if (lv < 3) press(v, "PAD1")
        }
        assertEquals("the add-on told as often as B changed hands", kbds(), nokbds() + 1)
    }

    // ---- the open recipe

    @Test fun theCursorOnAnOpenRecipe() {
        val v = room()
        press(v, "PAD1", "PAD1")
        assertEquals("Rec(id=1027)", focus(v))
        press(v, "PADDDOWN")
        assertEquals("Down steps to the next recipe", "Rec(id=1024)", focus(v)); assertEquals("... which is the open one now", 1024, chosen(v)); assertEquals(3, level(v))
        press(v, "PADDRIGHT"); assertEquals("Made", focus(v))
        press(v, "PADDRIGHT"); assertEquals("Reag(i=0)", focus(v))
        press(v, "PADDDOWN"); assertEquals("Reag(i=1)", focus(v))
        press(v, "PADDDOWN"); assertEquals("Track", focus(v))
        press(v, "PADDDOWN"); assertEquals("All", focus(v))
        press(v, "PADDRIGHT"); assertEquals("Count", focus(v))
        press(v, "PADDUP"); assertEquals("Rec(id=1024)", focus(v))
        assertEquals("every tap told the game only choices and B", 0, makes())
    }

    // ---- the other ways into the room

    @Test fun everyOtherWayInLandsOnASensibleLevel() {
        val v = room()
        v.showRecipe(165, 1010, entering = false); settle(v)
        assertEquals("a tracked recipe: open", 3, level(v)); assertEquals("Rec(id=1010)", focus(v)); assertEquals(1010, chosen(v))
        press(v, "PAD2")
        assertEquals("B: its category, on it", 2, level(v)); assertEquals(2, entry(v)); assertEquals("Rec(id=1010)", focus(v))
        f("onlySkillUp").setBoolean(v, true)
        v.pickFromLevelSmith(1003, "Recipe 03"); settle(v)                  // a grey one, which that filter hides
        assertEquals("LevelSmith's pick: open", 3, level(v)); assertEquals(1003, chosen(v)); assertFalse(f("onlySkillUp").getBoolean(v))
        // another profession: its own first level; one never seen: its page, no level to go back from
        open = 197; game(); v.shoulder(true); settle(v)
        assertEquals(197, f("viewed").getInt(v)); assertEquals(1, level(v))
        press(v, "PAD2"); assertEquals(1, left)
    }

    /** Make Space's end and the way back from an enchant's item pick: the open recipe, Create under the cursor / the page as it was left */
    @Test fun makeSpaceAndTheItemPickComeBackToTheOpenRecipe() {
        val v = room()
        press(v, "PAD1", "PAD1")
        v.onAck(JSONObject().put("type", "profack").put("op", "space").put("ok", false).put("res", "room")); settle(v)
        assertEquals(3, level(v)); assertEquals("Create", focus(v))
        press(v, "PAD1"); assertEquals("A there makes the open recipe", 1, makes()); assertEquals(1027, sel)
        // the enchant asks for its item: the Bags room, then back
        var picks = 0; v.onPickItem = { picks++; true }
        v.onAck(JSONObject().put("type", "profack").put("op", "ench").put("ok", true).put("pick", true))
        assertEquals(1, picks)
        v.leave(); assertTrue(v.picking)
        kbd = false; game(); sent.clear()                                  // (the leave's `free` gave B back in the add-on)
        v.enter(); settle(v)
        assertEquals("the page it left", 3, level(v)); assertEquals(1027, chosen(v)); assertEquals("B the room's again", 1, kbds())
    }

    /** a rebuilt screen (the bottom grid's return): the open recipe, its category and B as they were */
    @Test fun aRebuiltScreenOpensTheSameRecipe() {
        val v = room()
        press(v, "PADDDOWN", "PAD1", "PADDDOWN", "PAD1")
        val id = chosen(v); val cat = entry(v)
        val kept = v.keepUi()
        val again = room()
        assertEquals(1, level(again))
        again.restoreUi(kept); settle(again)
        assertEquals(3, level(again)); assertEquals(id, chosen(again)); assertEquals(cat, entry(again)); assertEquals("Rec(id=$id)", focus(again))
        assertEquals("the add-on kept B for it all along: nothing told", 0, kbds() + nokbds())
        press(again, "PAD2"); assertEquals(2, level(again))
    }

    /** words longer than their place: a stop of the cursor, Up / Down go through all of them */
    @Test fun longWordsAreReachedByScrolling() {
        val tip = JSONArray(); for (i in 0 until 40) tip.put(JSONObject().put("t", "A line of the item's own words, number $i"))
        val o = JSONObject().put("type", "profrec").put("who", "Hero-Realm").put("id", 165).put("name", "Leatherworking").put("rank", 92).put("max", 150)
            .put("cats", JSONArray().put(JSONObject().put("id", 1).put("name", "Materials").put("ord", 0)))
            .put("r", JSONArray().put(JSONObject().put("id", 1000).put("name", "Long one").put("cat", 1).put("diff", 1).put("slot", 1).put("tip", tip)
                .put("reag", JSONArray().put(JSONObject().put("item", 2318).put("need", 1).put("name", "Light Leather")))))
        ProfessionsStore.onBook(o, System.currentTimeMillis())
        val v = room()
        press(v, "PAD1", "PADDRIGHT"); assertEquals("Made", focus(v))
        press(v, "PADDDOWN"); assertEquals("Text", focus(v))
        draw(v, "3_long")
        var steps = 0
        while (focus(v) == "Text" && steps < 40) { press(v, "PADDDOWN"); steps++ }
        assertTrue("it took some scrolling ($steps)", steps > 3)
        val b = f("board").get(v); fun n(name: String) = b.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(b)
        assertEquals("to the very end", (n("detailHeight") as Float) - (n("textBox") as android.graphics.RectF).height(), f("detailScroll").getFloat(v), 1f)
        assertEquals("then on to the next stop", "Reag(i=0)", focus(v))
    }

    @Test fun theRoomEnteredAgainStartsOnTheFirstPage() {
        val v = room()
        press(v, "PAD1", "PAD1")
        v.leave(); v.enter(); settle(v)
        assertEquals(1, level(v)); assertNull(f("tipShut").get(v))
    }

    /** stutter is the owner's top priority: a page nothing happens on is not drawn again, on any level */
    @Test fun anIdlePageIsNotRedrawn() {
        val v = room()
        var n = 0
        v.viewTreeObserver.addOnDrawListener { n++ }
        for (lv in 1..3) {
            assertEquals(lv, level(v))
            later(500); n = 0; later(3000)
            assertEquals("level $lv, three quiet seconds", 0, n)
            press(v, "PAD1")
        }
    }

    @Test fun theScreensInSpanishAndFrench() {
        for (l in listOf("es", "fr")) {
            Tr.setChoice(app, l)
            val v = room(); draw(v, "1_$l"); press(v, "PAD1"); draw(v, "2_$l"); press(v, "PAD1"); draw(v, "3_$l")
            assertEquals(3, level(v))
        }
    }
}

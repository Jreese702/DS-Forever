package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import com.jrees.wowcompanion.GroupFinderModel.Slot
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

/**
 * THE GROUP FINDER ROOM by finger and by controller (issue 752): long menus scroll under a finger, a list is never scrolled past its end,
 * headings and activity groups fold with Left / Right, the two columns of activities are walked line by line, a category button is one
 * search, and a free place names a role only when the game's counts add up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class GroupFinderRoomTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val M = GroupFinderModel
    private val page = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
    private var padN = 0

    // every batch of taps the room sends, as Desktop would get it (TapsGoingOutTest's way): none ever reaches a game
    private val batches = CopyOnWriteArrayList<JSONObject>()
    private val sinkWas = InputSink.sink
    private val sizeWas = InputSink.displayW to InputSink.displayH
    private fun bridge(name: String) = TapBridge::class.java.getDeclaredField(name).apply { isAccessible = true }
    private fun logOff(off: Boolean) {
        val log = bridge("tapLog").get(null)
        (BgAppend::class.java.getDeclaredField("queue").apply { isAccessible = true }.get(log) as MutableCollection<*>).clear()
        (BgAppend::class.java.getDeclaredField("scheduled").apply { isAccessible = true }.get(log) as java.util.concurrent.atomic.AtomicBoolean).set(off)
    }

    @Before fun up() {
        Tr.init(app); Settings.init(app); Tr.setChoice(app, "en"); Theme.use("classic")
        RootPolicy.allowed = false
        InputSink.sink = object : TapSink {
            override val route = "stream"
            override fun key(xKeycode: Int, down: Boolean) {}
            override fun tap(fx: Float, fy: Float) {}
        }
        bridge("lastChangeAt").set(null, 0L); bridge("heldNow").set(null, false)
        (bridge("spacing").get(null) as TapSpacing.Clock).lastAt.clear()
        logOff(true)
        DeskClicks.link = DeskClicks.Link { batches += JSONObject(it); true }
    }
    @After fun down() {
        DeskClicks.reset(); InputSink.sink = sinkWas; InputSink.displayW = sizeWas.first; InputSink.displayH = sizeWas.second
        bridge("display0").set(null, null); logOff(false); RootPolicy.allowed = true
        Tr.setChoice(app, "auto")
    }

    // ---------------------------------------------------------------- sample data

    private fun obj(vararg kv: Pair<String, Any?>) = JSONObject().also { o -> kv.forEach { (k, v) -> if (v != null) o.put(k, v) } }
    private fun act(id: Int, n: String, lo: Int, hi: Int, g: Int? = null) = obj("id" to id, "n" to n, "smin" to lo, "smax" to hi, "max" to 5, "dt" to 1, "g" to g)

    /** Dungeons in two groups of four and three; the others one activity each */
    private fun catalogue(extra: Int = 0): JSONObject {
        val acts = JSONArray()
        for (i in 0 until 4) acts.put(act(10 + i, "Wing $i", 28, 40 - i, 1))
        for (i in 0 until 3) acts.put(act(20 + i, "Hall $i", 27, 38 - i, 2))
        for (i in 0 until extra) acts.put(act(40 + i, "Deep $i", 25, 35))
        fun cat(id: Int, n: String, slot: Int) = obj("id" to id, "n" to n, "slot" to slot, "acts" to JSONArray().put(act(id * 10, "$n one", 1, 60)))
        return obj("type" to "gfcat", "c" to obj("v" to "gf11", "lvl" to 30, "cats" to JSONArray()
            .put(obj("id" to 2, "n" to "Dungeons", "slot" to 1, "acts" to acts,
                "grp" to JSONArray().put(obj("id" to 1, "n" to "Wings", "o" to 1)).put(obj("id" to 2, "n" to "Halls", "o" to 2))))
            .put(cat(114, "Raids", 2)).put(cat(116, "Quests", 3)).put(cat(118, "PvP", 4)).put(cat(120, "Custom", 5))))
    }

    private fun group(id: Int, have: JSONObject? = obj("t" to 1, "h" to 0, "d" to 1), need: JSONObject? = obj("t" to 0, "h" to 1, "d" to 2)) =
        obj("id" to id, "leader" to "Group$id", "n" to 2, "acts" to JSONArray().put(10), "cls" to "MAGE", "cn" to "Mage", "lvl" to 30, "have" to have, "need" to need,
            "mem" to JSONArray().put(obj("n" to "Group$id", "lvl" to 30, "cls" to "MAGE", "cn" to "Mage", "role" to "DAMAGER", "lead" to true))
                .put(obj("n" to "Second$id", "lvl" to 30, "cls" to "WARRIOR", "cn" to "Warrior", "role" to "TANK")))
    private fun solo(id: Int) = obj("id" to id, "leader" to "Player$id", "n" to 1, "acts" to JSONArray().put(10), "cls" to "ROGUE", "cn" to "Rogue", "lvl" to 30,
        "r" to obj("d" to true))

    private fun state(draftCat: Int? = null, search: JSONObject = obj("st" to "idle"), listed: Boolean = false) = obj("type" to "gf", "g" to obj(
        "v" to "gf11", "on" to true, "can" to true, "ctl" to obj("held" to true, "cap" to true, "tn" to 1),
        "keys" to obj("d" to 20, "sm" to 21), "me" to if (listed) obj("on" to true, "lead" to true, "acts" to JSONArray().put(10)) else null,
        "pad" to JSONObject("""{"x":0,"y":100,"cw":10,"ch":2,"cols":40,"pw":1920,"ph":1080,"rows":{"gf":0,"gfl":1,"gfw":2,"gfclose":3}}"""),
        "draft" to obj("cat" to draftCat, "acts" to JSONArray(), "keys" to obj("c2" to 1, "rt" to 6, "rh" to 7, "rd" to 8, "ln" to 9, "lp" to 10),
            "ticks" to JSONArray().put(obj("id" to 10, "slot" to 11)), "gticks" to JSONArray()),
        "search" to search))
    private fun found(vararg r: JSONObject) = obj("st" to "done", "cat" to 2, "total" to r.size, "res" to JSONArray(r.toList()))

    // ---------------------------------------------------------------- the room

    private fun f(name: String) = GroupFinderView::class.java.getDeclaredField(name).apply { isAccessible = true }
    private fun num(v: GroupFinderView, name: String) = f(name).getFloat(v)
    private fun focus(v: GroupFinderView) = f("focus").get(v)?.toString()
    private fun fk(name: String, vararg arg: Any): Any {
        val k = Class.forName("com.jrees.wowcompanion.GroupFinderView\$Fk\$$name")
        return if (arg.isEmpty()) k.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)!!
        else k.declaredConstructors.first { it.parameterCount == 1 }.apply { isAccessible = true }.newInstance(arg[0])
    }
    private fun cursor(v: GroupFinderView, at: Any) { f("pendingFocus").set(v, null); f("focus").set(v, at); draw(v) }
    private fun draw(v: GroupFinderView) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        v.draw(Canvas(page))
    }
    private fun room(tab: Int, st: JSONObject, cat: JSONObject = catalogue()): GroupFinderView {
        val v = GroupFinderView(app)
        v.onDoc(cat); v.onDoc(st)
        GroupFinderView::class.java.getDeclaredMethod("showTab", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, tab)
        draw(v); draw(v)
        val now = System.currentTimeMillis()
        GameInput.gate.note(now - 11_000L); GameInput.gate.note(now)
        return v
    }
    private fun pad(v: GroupFinderView, k: String) { v.onPad(obj("n" to ++padN, "k" to k)); draw(v) }
    private fun touch(v: GroupFinderView, what: Int, x: Float, y: Float) {
        val e = MotionEvent.obtain(0L, SystemClock.uptimeMillis(), what, x, y + RoomTabRow.DY, 0)
        v.onTouchEvent(e); e.recycle(); draw(v)
    }
    /** a finger from [y0] to [y1], in the page's coordinates */
    private fun drag(v: GroupFinderView, x: Float, y0: Float, y1: Float) {
        touch(v, MotionEvent.ACTION_DOWN, x, y0)
        for (i in 1..5) touch(v, MotionEvent.ACTION_MOVE, x, y0 + (y1 - y0) * i / 5f)
        touch(v, MotionEvent.ACTION_UP, x, y1)
    }
    private fun tap(v: GroupFinderView, x: Float, y: Float) { touch(v, MotionEvent.ACTION_DOWN, x, y); touch(v, MotionEvent.ACTION_UP, x, y) }
    /** where a target is on the page now */
    private fun place(v: GroupFinderView, key: Any): RectF? = (f("nav").get(v) as List<*>).firstOrNull { n ->
        n!!.javaClass.getDeclaredField("key").apply { isAccessible = true }.get(n) == key
    }?.let { n -> n.javaClass.getDeclaredField("r").apply { isAccessible = true }.get(n) as RectF }

    private fun sent(n: Int) {
        val until = System.currentTimeMillis() + 10_000L; var last = System.currentTimeMillis()
        while (batches.size < n && last < until) {
            Thread.sleep(5); val now = System.currentTimeMillis(); ShadowSystemClock.advanceBy(Duration.ofMillis(maxOf(0L, now - last))); last = now
        }
        assertEquals(n, batches.size)
    }

    // ---------------------------------------------------------------- the tests

    @Test fun aFingerScrollsALongMenuAndItStaysThere() {
        val v = room(1, state(search = found(group(1))), catalogue(extra = 14))
        cursor(v, fk("Activity")); pad(v, "PAD1")
        assertEquals("activity", f("open").get(v))
        drag(v, 1000f, 600f, 250f)
        val at = num(v, "menuScroll")
        assertTrue("scrolled $at", at > 200f)
        draw(v); assertEquals("no spring back", at, num(v, "menuScroll"), 0.5f)
        // the controller's next step brings its row back into view
        pad(v, "PADDDOWN")
        assertEquals("MenuRow(i=1)", focus(v)); assertEquals(96f, num(v, "menuScroll"), 0.5f)
        // and dragged past its end it stops there
        drag(v, 1000f, 700f, -4000f)
        assertEquals(num(v, "menuContent") - num(v, "menuView"), num(v, "menuScroll"), 0.5f)
    }

    @Test fun sixCategoriesFitOverTheHints() {
        val v = room(1, state(search = found(group(1)), listed = true))
        cursor(v, fk("Category")); pad(v, "PAD1")
        val last = place(v, fk("MenuRow", 5))!!
        assertTrue("the last row ends at ${last.bottom}", last.bottom <= H - RoomTabRow.DY - 8f - 80f + 0.5f)
        assertTrue(last.height() >= 90f)
    }

    @Test fun aListIsNeverScrolledPastItsEnd() {
        val v = room(1, state(search = found(*Array(2) { group(it + 1) }, *Array(12) { solo(it + 10) })))
        drag(v, 300f, 700f, -3000f)
        val far = num(v, "listScroll")
        assertTrue(far > 600f)
        // folded from there: what is left fits, so it stands at its top
        cursor(v, fk("Heading", true)); pad(v, "PADDLEFT")
        assertEquals(0f, num(v, "listScroll"), 0.5f)
        assertTrue(place(v, fk("Heading", true))!!.top > 170f)
        // a shorter answer of the game does the same
        pad(v, "PADDRIGHT"); f("listScroll").setFloat(v, far)
        v.onDoc(state(search = found(group(1)))); draw(v)
        assertEquals(0f, num(v, "listScroll"), 0.5f)
    }

    @Test fun leftAndRightFoldTheBrowsersHeadings() {
        val v = room(1, state(search = found(group(1), group(2), solo(3))))
        cursor(v, fk("Heading", false))
        pad(v, "PADDLEFT")
        assertEquals(setOf(false), f("folded").get(v)); assertEquals("Heading(solo=false)", focus(v))
        assertEquals(null, place(v, fk("Line", "Group1")))
        pad(v, "PADDLEFT"); assertEquals("folded stays folded", setOf(false), f("folded").get(v))
        pad(v, "PADDRIGHT"); assertEquals(emptySet<Boolean>(), f("folded").get(v))
        // open already: Right goes on, the heading stays as it is
        pad(v, "PADDRIGHT"); assertEquals(emptySet<Boolean>(), f("folded").get(v)); assertEquals("nothing chosen", "Heading(solo=false)", focus(v))
        // with a group chosen, to its buttons, never up to the filter; from a line the same
        f("chosen").set(v, "Group1"); draw(v)
        for (from in listOf(fk("Heading", false), fk("Line", "Group1"))) {
            cursor(v, from); pad(v, "PADDRIGHT"); assertEquals("Button(i=0)", focus(v))
        }
        cursor(v, fk("Heading", false))
        // A still folds it, as before
        pad(v, "PAD1"); assertEquals(setOf(false), f("folded").get(v))
    }

    @Test fun leftAndRightFoldAGroupOfActivitiesAndSendNothing() {
        val v = room(0, state(2))
        cursor(v, fk("Act", "g1"))
        pad(v, "PADDLEFT")
        assertEquals(setOf(1), f("foldedGroups").get(v)); assertEquals("Act(key=g1)", focus(v))
        assertEquals(null, place(v, fk("Act", "a10")))
        pad(v, "PADDRIGHT")
        assertEquals(emptySet<Int>(), f("foldedGroups").get(v))
        assertTrue(batches.isEmpty())
    }

    /** a press is answered for the list as it is, though the page was not drawn since the press before */
    @Test fun twoPressesBetweenTwoDrawsDoNotUndoEachOther() {
        val v = room(0, state(2))
        cursor(v, fk("Act", "g1"))
        for ((k, folds) in listOf("PADDLEFT" to setOf(1), "PADDRIGHT" to emptySet())) {
            repeat(2) { v.onPad(obj("n" to ++padN, "k" to k)) }
            assertEquals(k, folds, f("foldedGroups").get(v)); draw(v)
        }
    }

    /** lines of a long list lie, unseen, at the height of the foot's buttons and of the roles: Left / Right never lands on one */
    @Test fun alongTheFootNoHiddenLineIsMet() {
        val v = room(0, state(2), catalogue(extra = 30))
        for (scroll in 0..256 step 8) {
            f("actScroll").setFloat(v, scroll.toFloat())
            cursor(v, fk("Button", 1)); pad(v, "PADDRIGHT"); assertEquals("from Back at $scroll", "Button(i=0)", focus(v))
            pad(v, "PADDLEFT"); assertEquals("from Post at $scroll", "Button(i=1)", focus(v))
            cursor(v, fk("Role", 0)); pad(v, "PADDRIGHT"); assertEquals("from the roles at $scroll", "Role(i=1)", focus(v))
        }
    }

    /** ten members and everything else a listing can say: all of it stands in the pane */
    @Test fun aGroupOfTenSaysAllOfItInThePane() {
        val mem = JSONArray()
        for (i in 1..10) mem.put(obj("n" to "Member$i", "lvl" to 60, "cls" to "MAGE", "cn" to "Mage", "role" to "DAMAGER", "lead" to (i == 1)))
        val g = group(1).put("leader", "Member1").put("n", 10).put("mem", mem).put("acts", JSONArray(listOf(10, 11, 20))).put("npf", true).put("note", true)
        val v = room(1, state(search = found(g)))
        f("chosen").set(v, "Member1"); draw(v)
        val at = HashMap<String, Float>()
        v.draw(object : Canvas(page) {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) { at[text] = y; super.drawText(text, x, y, paint) }
        })
        val last = at["The game shows it on the top screen"]
        assertTrue("said: ${at.keys}", last != null && "New Players Welcome" in at.keys)
        assertTrue("its base line $last", last!! + 6f <= place(v, fk("Button", 0))!!.top - 14f)
    }

    @Test fun theTwoColumnsAreWalkedLineByLine() {
        val v = room(0, state(2))
        cursor(v, fk("Role", 0))
        val seen = ArrayList<String>()
        fun go(k: String) { pad(v, k); seen += focus(v)!! }
        // Tank, the first heading, its first activity, the one beside it, the line under it, the next heading (never jumped over)
        for (k in listOf("PADDDOWN", "PADDDOWN", "PADDRIGHT", "PADDRIGHT", "PADDDOWN", "PADDLEFT", "PADDDOWN", "PADDDOWN")) go(k)
        assertEquals(listOf("Act(key=g1)", "Act(key=a10)", "Act(key=a11)", "Act(key=a11)", "Act(key=a13)", "Act(key=a12)", "Act(key=g2)", "Act(key=a20)"), seen)
        // the last line, then the foot; Up from the foot is the last line again
        seen.clear()
        for (k in listOf("PADDDOWN", "PADDDOWN", "PADDUP")) go(k)
        assertEquals("Act(key=a22)", seen[0]); assertEquals("Button(i=1)", seen[1]); assertEquals("Act(key=a22)", seen[2])
        // and the last line is in view
        val box = f("actBox").get(v) as RectF
        assertTrue(place(v, fk("Act", "a22"))!!.bottom <= box.bottom + 0.5f)
        // all the way up: the roles, then the open tab
        for (i in 0 until 8) pad(v, "PADDUP")
        assertEquals("Tab(i=0)", focus(v))
    }

    @Test fun fromTheRolesDownTheCategoriesComeBeforeBack() {
        val v = room(0, state())
        cursor(v, fk("Role", 0)); pad(v, "PADDDOWN")
        assertEquals("Cat(id=2)", focus(v))
    }

    @Test fun aCategoryButtonIsOneSearch() {
        val v = room(1, state())
        val r = place(v, fk("Cat", 114))!!
        tap(v, r.centerX(), r.centerY())
        sent(1)
        assertEquals("one tap, on the category's own column", 1, batches[0].getJSONArray("taps").length())
        assertEquals("Category", focus(v)!!.substringAfterLast('$').substringBefore('@'))
        Thread.sleep(50); assertEquals(1, batches.size)
    }

    @Test fun nothingFoundLeadsToCreateListingWithoutTouchingTheGame() {
        val v = room(1, state(search = found()))
        val r = place(v, fk("Start"))!!
        tap(v, r.centerX(), r.centerY())
        assertEquals(0, f("tab").getInt(v)); assertTrue(batches.isEmpty())
    }

    @Test fun aFreePlaceNamesARoleOnlyWhenTheCountsAddUp() {
        val cat = M.parseCatalogue(catalogue())!!
        fun places(g: JSONObject) = M.neededPlaces(cat, M.parseState(state(search = found(g)))!!.search.results[0])
        assertEquals(listOf(Slot.DPS, Slot.DPS, Slot.HEALER), places(group(1)))
        assertEquals("no counts", emptyList<Slot>(), places(group(1, need = null)))
        assertEquals("all nothing", emptyList<Slot>(), places(group(1, need = JSONObject())))
        assertEquals("too many", emptyList<Slot>(), places(group(1, need = obj("t" to 1, "h" to 1, "d" to 3))))
        assertEquals("less than none", emptyList<Slot>(), places(group(1, need = obj("t" to -1, "h" to 1, "d" to 3))))
        assertEquals("a member without a role", emptyList<Slot>(), places(group(1, have = obj("t" to 1, "x" to 1))))
        assertEquals("delisted", emptyList<Slot>(), places(group(1).put("del", true)))
        // the room then says "Free place", never a role
        for ((need, word) in listOf(obj("t" to 0, "h" to 1, "d" to 2) to "Still needed", null to "Free place")) {
            val v = room(1, state(search = found(group(1, need = need))))
            f("chosen").set(v, "Group1")
            val said = said(v)
            assertTrue("$word in $said", word in said)
            assertEquals(need == null, "Still needed" !in said)
        }
    }

    /** a canvas that remembers the words and where they were drawn */
    private inner class Listener : Canvas(page) {
        val at = ArrayList<Pair<String, Float>>()
        /** where the last words end */
        var end = 0f
        override fun drawText(text: String, x: Float, y: Float, paint: Paint) { at += text to x; end = x + paint.measureText(text); super.drawText(text, x, y, paint) }
    }
    private fun said(v: GroupFinderView): List<String> = Listener().also { v.draw(it) }.at.map { it.first }

    @Test fun theHeadersNoteStandsAfterTheTranslatedTitle() {
        for (lang in listOf("en", "es", "fr")) {
            Tr.setChoice(app, lang)
            val c = Listener()
            UiKit.header(c, W.toFloat(), "Looking For Group", "Level 30")
            val title = Tr.t("Looking For Group")
            assertEquals(title, c.at[0].first)
            assertEquals(lang, 24f + UiKit.titlePaint(62f * 0.8f).measureText(title) + 22f, c.at[1].second, 0.5f)
        }
    }

    @Test fun aDropDownsTranslatedWordsStayClearOfItsArrow() {
        for (lang in listOf("en", "es", "fr")) {
            Tr.setChoice(app, lang)
            val c = Listener()
            UiKit.dropDown(c, RectF(0f, 0f, 300f, 92f), "Filter by activity")
            assertTrue("$lang: ${c.at} ends at ${c.end}", c.end <= 300f - 64f)
        }
    }

    @Test fun theWhoListIsNeverScrolledPastItsEnd() {
        fun who(n: Int) = state().also { it.getJSONObject("g").put("who", obj("at" to n, "n" to n, "list" to JSONArray((1..n).map { i ->
            obj("n" to "Seen$i", "lvl" to 30, "cls" to "MAGE", "cn" to "Mage") }))) }
        val v = room(2, who(20))
        drag(v, 300f, 700f, -4000f)
        assertTrue(num(v, "whoScroll") > 600f)
        v.onDoc(who(2)); draw(v)
        assertEquals(0f, num(v, "whoScroll"), 0.5f)
    }

    @Test fun everyPageDrawsInEveryLanguage() {
        for (lang in listOf("en", "es", "fr")) {
            Tr.setChoice(app, lang)
            for (tab in 0..2) for (st in listOf(state(), state(2), state(2, found(group(1), solo(2)), listed = true), state(search = obj("st" to "failed", "why" to "busy"))))
                room(tab, st)
            val locked = state(2, listed = true).also { it.getJSONObject("g").put("grp", true) }
            assertFalse(said(room(0, locked)).isEmpty())
        }
    }
}

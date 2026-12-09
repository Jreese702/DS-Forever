package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * HOME'S BAGS WIDGET, the model (a player, relayed by the user 2026-12-08: "user has requested a new home screen widget that acts as
 * bags"; the user's design: "2 rows for the bags widget. one row for each bag and the secont roll being a item bar that you can scroll
 * for each bag that is open on the top row. touching in the item row places the cursor there with Glyph options"). Pinned: the Bags
 * room's document read into bags and strips, A's rules (one secure cell per use; refused where the right-click would do something
 * else), the strip's scroll and hit test, the cursor's keys, the record (one size, two docks) and Edit Home ("+" adds it, off by
 * default, the trash takes it, Left / Right carry it, its menu's Place).
 */
class HomeBagsTest {
    private fun item(bag: Int, slot: Int, id: Int, q: Int = 1, count: Int = 1, extra: (JSONObject) -> Unit = {}) =
        JSONObject().put("bag", bag).put("slot", slot).put("id", id).put("icon", 134000 + id % 100).put("count", count).put("quality", q)
            .put("name", "Item $id").apply(extra)
    private fun doc(items: List<JSONObject>, ctx: String? = null, rows: List<Int> = listOf(0, 1, 2), combat: Boolean = false): JSONObject {
        val r = JSONObject(); for (b in rows) r.put("bag$b", 10 + b)
        return JSONObject()
            .put("bags", JSONArray().put(JSONObject().put("bag", 0).put("slots", 16).put("free", 4))
                .put(JSONObject().put("bag", 1).put("slots", 10).put("free", 10).put("icon", 133633))
                .put(JSONObject().put("bag", 2).put("slots", 12).put("free", 2).put("icon", 133634)))
            .put("items", JSONArray().apply { items.forEach { put(it) } })
            .put("pad", JSONObject().put("rows", r))
            .put("combat", combat)
            .apply { if (ctx != null) put("ctx", ctx) }
    }
    private val potion = item(0, 3, 929, count = 5) { it.put("use", true) }
    private val sword = item(0, 1, 2489, q = 2) { it.put("equip", "INVTYPE_2HWEAPON") }
    private val ring = item(0, 2, 1076, q = 2) { it.put("equip", "INVTYPE_FINGER") }
    private val junk = item(0, 5, 4865, q = 0)
    private val bagItem = item(2, 1, 4496) { it.put("equip", "INVTYPE_BAG") }
    private val box = item(2, 4, 4632) { it.put("lockedBox", true) }
    private fun d(vararg extra: JSONObject, ctx: String? = null, rows: List<Int> = listOf(0, 1, 2)) =
        HomeBags.parse(doc(listOf(potion, sword, ring, junk, bagItem, box) + extra, ctx, rows))!!

    // ---------------------------------------------------------------- the document

    @Test fun theBagsRoomsDocumentReadsIntoBagsAndSlotOrderedStrips() {
        val x = d()
        assertEquals(listOf(0, 1, 2), x.bags.map { it.id })
        assertEquals(12, x.bags[0].used); assertEquals(4, x.bags[0].free)
        assertEquals(0, x.bags[1].used)
        assertEquals("slot order, junk kept (the Bags room shows it)", listOf(1, 2, 3, 5), x.itemsOf(0).map { it.slot })
        assertTrue(x.itemsOf(1).isEmpty())
        assertEquals(listOf(1, 4), x.itemsOf(2).map { it.slot })
        assertNull(HomeBags.parse(JSONObject()))
        // an add-on older than the per-bag list: one block
        val old = HomeBags.parse(JSONObject().put("total", 16).put("free", 3).put("items", JSONArray().put(potion)))!!
        assertEquals(1, old.bags.size); assertEquals(13, old.bags[0].used)
    }

    // ---------------------------------------------------------------- A

    @Test fun aIsOneTapOnTheItemsOwnSecureCell() {
        val x = d()
        val p = x.itemsOf(0).first { it.id == 929 }
        assertEquals(HomeBags.Use("Use", true), HomeBags.use(p, x))
        assertEquals("bag0" to 2, HomeBags.cell(p))
        assertEquals(HomeBags.Use("Equip", true), HomeBags.use(x.itemsOf(0).first { it.id == 2489 }, x))
    }

    @Test fun aIsRefusedWhereTheRightClickWouldDoSomethingElse() {
        val x = d()
        fun u(id: Int, dd: HomeBags.Doc = x) = HomeBags.use(dd.items.values.flatten().first { it.id == id }, dd)
        assertEquals(HomeBags.NOTE_NONE, u(4865).why)                         // junk: nothing to use
        assertEquals(HomeBags.NOTE_SLOT, u(1076).why)                         // a ring: two places (the Bags room asks which)
        assertEquals(HomeBags.NOTE_BAG, u(4496).why)                          // a bag: the Bags room equips it its own way
        assertEquals(HomeBags.NOTE_LOCKED, u(4632).why)
        // a vendor (or the bank, mail ...) open: the right-click would sell / deposit - never from Home
        val v = d(ctx = "merchant")
        assertEquals(HomeBags.NOTE_WINDOW, u(929, v).why); assertFalse(u(929, v).ok)
        // no live cell for the bag yet
        val n = d(rows = listOf(1))
        assertEquals(HomeBags.NOTE_NOT_READY, u(929, n).why)
        // in a fight a ring has one place (the game's own click; the game refuses what it refuses)
        val f = HomeBags.parse(doc(listOf(ring), combat = true))!!
        assertTrue(HomeBags.use(f.itemsOf(0)[0], f).ok)
    }

    // ---------------------------------------------------------------- the strip

    @Test fun theStripScrollsKeepsTheCursorInViewAndHitTests() {
        val sw = 4 * HomeBags.STEP - HomeBags.ITEM_GAP                         // four whole items show
        assertEquals(0f, HomeBags.maxScroll(4, sw), 0.01f)
        assertEquals(6 * HomeBags.STEP, HomeBags.maxScroll(10, sw), 0.01f)
        assertEquals(0f, HomeBags.clampScroll(-50f, 10, sw), 0.01f)
        assertEquals(HomeBags.maxScroll(10, sw), HomeBags.clampScroll(9999f, 10, sw), 0.01f)
        // item 6 brought in from the right: its right edge at the strip's
        val s6 = HomeBags.keepInView(6, 0f, 10, sw)
        assertEquals(6 * HomeBags.STEP + HomeBags.ITEM - sw, s6, 0.01f)
        assertEquals("already in view: unchanged", s6, HomeBags.keepInView(4, s6, 10, sw), 0.01f)
        assertEquals("back to the left", 1 * HomeBags.STEP, HomeBags.keepInView(1, s6, 10, sw), 0.01f)
        assertEquals(3..6, HomeBags.visible(s6, 10, sw))
        assertEquals(0, HomeBags.itemAt(10f, 0f, 10))
        assertEquals(-1, HomeBags.itemAt(HomeBags.ITEM + 2f, 0f, 10))         // the gap
        assertEquals(2, HomeBags.itemAt(10f, 2 * HomeBags.STEP, 10))
        assertEquals(-1, HomeBags.itemAt(10f, 0f, 0))
    }

    // ---------------------------------------------------------------- the cursor (ONE row: the user's redesign after 1611)

    @Test fun oneRowClosedFirstABagOpensAloneAndClosesAgain() {
        val x = d(); val st = HomeBags.State(); val sw = 300f
        assertFalse("closed at first: every bag shows", st.isOpen); assertNull(st.current(x))
        // a bag tapped with no cursor: it opens, nothing else (no cursor, no glyphs)
        st.touchBag(2, x, sw)
        assertEquals(2, st.open); assertFalse(st.on); assertTrue(st.glyphs(x).isEmpty())
        // the open bag tapped again: it closes, every bag back
        st.touchBag(2, x, sw)
        assertFalse(st.isOpen); assertEquals(-1, st.open)
        // the geometry: closed, the bags along the row; open, the bag at the left edge and its items to its right
        assertEquals(HomeBags.rowLeft(), HomeBags.bagX(0), 0.01f)
        assertEquals(HomeBags.rowLeft() + 2 * (HomeBags.BAG_CELL + HomeBags.BAG_GAP), HomeBags.bagX(2), 0.01f)
        assertEquals(HomeBags.rowLeft() + HomeBags.BAG_CELL + HomeBags.SEP, HomeBags.stripLeft(), 0.01f)
        assertTrue("one row: the widget is an item, its glyph strip and its edge tall", HomeBags.H < 2 * HomeBags.ITEM)
        assertEquals("the strip keeps the row's whole width right of the bag", 800f - HomeBags.stripLeft() - HomeBags.IN - 8f, HomeBags.stripW(800f), 0.01f)
        // the glyphs' thin strip: under the row, inside the widget, smaller than the row
        val rowBottom = HomeBags.rowTop() + HomeBags.ITEM
        assertTrue(HomeBags.hintsY() - HomeBags.HINT_H / 2f >= rowBottom - 0.5f)
        assertTrue(HomeBags.hintsY() + HomeBags.HINT_H / 2f <= HomeBags.H)
        assertTrue(HomeBags.HINT_H < HomeBags.ITEM / 2f)
    }

    /** the user after test 1614: "The bags widgets buttons are way too small. Remove the numbers under them and make them full sized
     *  buttons" - a bag's button is the row's whole height, square, an item slot's size; its icon nearly fills it; it still fits over
     *  the glyphs' strip in the widget's one height */
    @Test fun theBagButtonsAreFullSized() {
        assertEquals("square, the row's whole height", HomeBags.ITEM, HomeBags.BAG_CELL, 0.01f)
        assertTrue("the icon an item's icon's size or more (an item's is its slot less 4 px a side)",
            HomeBags.BAG_ICON >= HomeBags.ITEM - 8f)
        assertTrue("the icon nearly the whole button", HomeBags.BAG_ICON >= HomeBags.BAG_CELL - 8f)
        assertTrue("the row over the glyphs' strip", HomeBags.rowTop() + HomeBags.BAG_CELL <= HomeBags.hintsY() - HomeBags.HINT_H / 2f + 0.5f)
    }

    /** the user after test 1615: "These bags still looking small as fuck. It needs to be FULL SIZE PLEASE", the pick "Bag buttons =
     *  action-bar size": a bag's button and an item slot are EXACTLY the side Home's bars band draws its face buttons at rest (the
     *  band's DIAMONDS: CastBarPlace.slot over the band's rest height), and the widget grows to hold the row and the glyphs' strip */
    @Test fun theBagButtonsAreTheActionBarsSize() {
        val out = FloatArray(3)
        val rest = HomeView.REST_DIAMONDS_BARS
        for (face in 4..7) {
            CastBarPlace.slot(face, true, 1f, rest / CastBarPlace.TAKE_H, 0f, 0f, CastBarPlace.FRAME_W, out)
            assertEquals("face slot $face", out[2], HomeBags.ACTION_BUTTON, 0.01f)
        }
        assertEquals(156f * 200f / 354f, HomeBags.ACTION_BUTTON, 0.01f)
        assertEquals(HomeBags.ACTION_BUTTON, HomeBags.BAG_CELL, 0.001f)
        assertEquals(HomeBags.ACTION_BUTTON, HomeBags.ITEM, 0.001f)
        assertTrue("bigger than 1615's 66 px", HomeBags.BAG_CELL > 80f)
        // the widget's height: the row, the glyphs' strip under it and the edge, whole px; the row and the strip never overlap
        val rowBottom = HomeBags.rowTop() + HomeBags.ITEM
        val stripTop = HomeBags.hintsY() - HomeBags.HINT_H / 2f
        val stripBottom = HomeBags.hintsY() + HomeBags.HINT_H / 2f
        assertTrue("strip under the row: $rowBottom / $stripTop", stripTop >= rowBottom)
        assertTrue("strip inside the edge: $stripBottom / ${HomeBags.H}", stripBottom <= HomeBags.H - HomeBags.IN / 2f)
        assertEquals("whole px", kotlin.math.ceil(HomeBags.H), HomeBags.H, 0f)
        assertEquals(143f, HomeBags.H, 0.01f)
    }

    /** "bags shouldn't be a default widget. People can add that shit if they want it": no default record, tab or reset has it; "+"
     *  offers it; a record that has it (a player added it) keeps it through the JSON */
    @Test fun noDefaultLayoutHasTheBagsWidgetAndPlusOffersIt() {
        val fresh = HomeLayout()
        val seen = listOf(fresh, HomeLayoutJson.parse(null), HomeLayoutJson.parse("{}"), fresh.classic(),
            fresh.withMod(HomeLayout.ModId.BAGS, HomeLayout.Mod(HomeLayout.ModId.BAGS, HomeLayout.ModDock.FOOT_CHAT)).classic())
        for (l in seen) {
            assertNull("$l", l.mod(HomeLayout.ModId.BAGS))
            for (t in HomeTab.values()) {
                assertNull("$t", l.forTab(t).mod(HomeLayout.ModId.BAGS))
                assertFalse("$t", HomeModules.onHome(EditStop.BAGS, l.forTab(t)))
                assertNull("$t", HomeLayoutSolver.places(l.forTab(t), HomeLayoutSolver.State()).boxes[HomePart.BAGS])
            }
        }
        assertTrue("\"+\" offers it", HomeModules.picker(true, fresh).any { it.stop == EditStop.BAGS })
        assertTrue(HomeModules.picker(false, fresh).any { it.stop == EditStop.BAGS })
        val added = fresh.withMod(HomeLayout.ModId.BAGS, HomeLayout.Mod(HomeLayout.ModId.BAGS, HomeLayout.ModDock.FOOT_MAP))
        assertEquals("a player's own pick is kept", added, HomeLayoutJson.parse(HomeLayoutJson.json(added)))
        val laid = HomeLayoutSolver.places(added, HomeLayoutSolver.State()).boxes[HomePart.BAGS]
        assertEquals("laid whole at its grown height", HomeBags.H, laid!!.h, 0.5f)
    }

    @Test fun aFingerPlacesTheCursorAndNeverUses() {
        val x = d(); val st = HomeBags.State(); val sw = 300f
        st.touchItem(2, x, sw)
        assertFalse("closed: no item to touch", st.on)
        st.touchBag(0, x, sw); st.touchItem(2, x, sw)
        assertTrue(st.on); assertEquals(HomeBags.Row.ITEMS, st.row); assertEquals(2, st.item)
        assertEquals(listOf(HomeBags.GLYPH_A to "Use", HomeBags.GLYPH_Y to HomeBags.TIP_WORD, HomeBags.GLYPH_B to HomeBags.BACK_WORD), st.glyphs(x))
        // the open bag tapped with the cursor in: it closes, the cursor on its cell
        st.touchBag(0, x, sw)
        assertFalse(st.isOpen); assertEquals(HomeBags.Row.BAGS, st.row); assertEquals(0, st.bag)
        assertEquals(listOf(HomeBags.GLYPH_A to HomeBags.OPEN_WORD, HomeBags.GLYPH_B to HomeBags.BACK_WORD), st.glyphs(x))
        st.touchBag(1, x, sw)
        assertEquals(listOf(HomeBags.GLYPH_A to HomeBags.CLOSE_WORD, HomeBags.GLYPH_B to HomeBags.BACK_WORD), st.glyphs(x))
    }

    @Test fun theControllersKeysWalkTheRow() {
        val x = d(); val st = HomeBags.State(); val sw = 2 * HomeBags.STEP - HomeBags.ITEM_GAP
        assertEquals(HomeBags.Act.NONE, st.key("PADDRIGHT", x, sw))          // not in the widget: nothing
        st.enter(x, sw)
        assertEquals("closed: on the bags", HomeBags.Row.BAGS, st.row); assertEquals(0, st.bag)
        // closed: Left / Right bag to bag, LB / RB nothing, A opens
        assertEquals(HomeBags.Act.MOVED, st.key("PADDRIGHT", x, sw)); assertEquals(1, st.bag)
        assertEquals(HomeBags.Act.MOVED, st.key("PADDRIGHT", x, sw)); assertEquals(2, st.bag)
        assertEquals("the last bag", HomeBags.Act.NONE, st.key("PADDRIGHT", x, sw))
        assertEquals(HomeBags.Act.NONE, st.key("PADRSHOULDER", x, sw))
        assertEquals(HomeBags.Act.NONE, st.key("PAD4", x, sw))
        assertEquals(HomeBags.Act.MOVED, st.key("PADDLEFT", x, sw)); assertEquals(HomeBags.Act.MOVED, st.key("PADDLEFT", x, sw))
        assertEquals(HomeBags.Act.MOVED, st.key("PAD1", x, sw)); assertEquals(0, st.open); assertEquals(HomeBags.Row.BAGS, st.row)
        // open: Right onto the items, along them (kept in view), the end; Left back to the bag's cell
        assertEquals(HomeBags.Act.MOVED, st.key("PADDRIGHT", x, sw)); assertEquals(HomeBags.Row.ITEMS, st.row); assertEquals(0, st.item)
        st.key("PADDRIGHT", x, sw); st.key("PADDRIGHT", x, sw)
        assertEquals(2, st.item); assertTrue("kept in view", st.scroll > 0f)
        st.key("PADDRIGHT", x, sw)
        assertEquals("the strip's end", HomeBags.Act.NONE, st.key("PADDRIGHT", x, sw)); assertEquals(3, st.item)
        assertEquals(HomeBags.Act.USE, st.key("PAD1", x, sw))
        assertEquals(HomeBags.Act.TIP, st.key("PAD4", x, sw)); assertTrue(st.tip)
        // LB / RB: the next bag's items in its place (empty: the cursor on its cell); no wrap
        assertEquals(HomeBags.Act.MOVED, st.key("PADRSHOULDER", x, sw)); assertEquals(1, st.open); assertFalse(st.tip)
        assertEquals("an empty bag: on its cell", HomeBags.Row.BAGS, st.row)
        assertEquals(HomeBags.Act.MOVED, st.key("PADRSHOULDER", x, sw)); assertEquals(2, st.open)
        assertEquals(HomeBags.Row.ITEMS, st.row); assertEquals(0, st.item)
        assertEquals(HomeBags.Act.NONE, st.key("PADRSHOULDER", x, sw))
        assertEquals(HomeBags.Act.MOVED, st.key("PADLSHOULDER", x, sw)); assertEquals(1, st.open)
        st.key("PADRSHOULDER", x, sw)
        // B: the tooltip first, then the open bag, then the cursor leaves
        st.key("PAD4", x, sw); assertTrue(st.tip)
        assertEquals("B shuts the tooltip first", HomeBags.Act.TIP, st.key("PAD2", x, sw)); assertFalse(st.tip); assertTrue(st.isOpen)
        assertEquals("then the bag", HomeBags.Act.MOVED, st.key("PAD2", x, sw)); assertFalse(st.isOpen); assertTrue(st.on)
        assertEquals("on the bag that was open", 2, st.bag)
        assertEquals(HomeBags.Act.LEAVE, st.key("PAD2", x, sw)); assertFalse(st.on)
        // A on the open bag's cell closes it
        st.enter(x, sw); st.key("PAD1", x, sw); assertTrue(st.isOpen)
        assertEquals(HomeBags.Act.MOVED, st.key("PAD1", x, sw)); assertFalse(st.isOpen)
    }

    @Test fun aNewDocumentKeepsTheCursorWhereItStillIs() {
        val st = HomeBags.State(); val x = d()
        st.touchBag(0, x, 300f); st.touchItem(3, x, 300f)
        st.sync(HomeBags.parse(doc(listOf(potion, sword))), 300f)          // two items left in the backpack
        assertEquals(1, st.item); assertTrue(st.on); assertTrue(st.isOpen)
        st.sync(HomeBags.parse(doc(emptyList())), 300f)
        assertEquals(HomeBags.Row.BAGS, st.row)
        st.sync(null, 300f)
        assertFalse(st.on); assertFalse(st.isOpen)
        assertNull(st.current(x))
    }

    // ---------------------------------------------------------------- the record and Edit Home

    @Test fun theRecordHasOneSizeAndTwoDocks() {
        val m = HomeLayout.Mod(HomeLayout.ModId.BAGS, HomeLayout.ModDock.FOOT_MAP)
        assertEquals("BAGS.FOOT_MAP.M", m.key)
        assertEquals(m, HomeLayout.Mod.parse("BAGS.FOOT_MAP.M"))
        assertNull("one size", HomeLayout.Mod.parse("BAGS.FOOT_MAP.L"))
        assertNull("its own module only", HomeLayout.Mod.parse("BAGS.IN_CHAT.M"))
        val l = HomeLayout().withMod(HomeLayout.ModId.BAGS, m)
        assertEquals(l, HomeLayoutJson.parse(HomeLayoutJson.json(l)))
    }

    // ---------------------------------------------------------------- Y's full tooltip (the user's pick: "Yes, full tooltip")

    private fun full(id: Int, bag: Int = 0, slot: Int = 3, loading: Boolean = false) = JSONObject().put("bag", bag).put("slot", slot).put("id", id)
        .put("tip", JSONObject().put("key", "bag $bag $slot $id").put("lines", JSONArray()
            .put(JSONObject().put("t", "Item $id").put("c", "ffffff"))
            .put(JSONObject().put("t", if (loading) "Retrieving item information" else "Use: Restores 70 health over 18 sec.").put("c", "00ff00")))
            .apply { if (loading) put("loading", true) })

    @Test fun yAsksTheAddOnOnceThroughBagsOwnPlainRowsNeverASecureCell() {
        val pad = JSONObject().put("rows", JSONObject().put("bmvq", 1).put("bmv", 2).put("bagsort", 3).put("bag0", 4))
            .put("sizes", JSONObject().put("bagsort", 40).put("bmv", 40).put("bmvq", 40))
        val it = d().itemsOf(0).first { it.id == 929 }
        assertEquals("the shut prefix, the ask, the slot's bag name, the slot (Bags.lua bags-htip1)",
            listOf("bmvq" to 27, "bmvq" to 14, "bagsort" to 10, "bmv" to 2), HomeBags.tipAsk(pad, it))
        assertTrue("never the item's own secure cell (that is A's use)", HomeBags.tipAsk(pad, it)!!.none { c -> c.first == "bag0" })
        assertNull("an add-on without the shared row cannot ask", HomeBags.tipAsk(JSONObject().put("rows", JSONObject().put("bmvq", 1).put("bmv0", 2)), it))
        assertNull("no pad, no ask", HomeBags.tipAsk(null, it))
    }

    @Test fun theDocsAnswerIsShownForThatVeryItemOnly() {
        val withTip = HomeBags.parse(doc(listOf(potion, sword)).put("htip", full(929)))!!
        val h = withTip.htip!!
        assertEquals(Triple(0, 3, 929), Triple(h.bag, h.slot, h.id)); assertFalse(h.loading)
        val pot = withTip.itemsOf(0).first { it.id == 929 }
        val swd = withTip.itemsOf(0).first { it.id == 2489 }
        assertFalse("answered: no ask", HomeBags.wantsAsk(h, pot))
        assertTrue("another item: ask", HomeBags.wantsAsk(h, swd))
        val t = HomeBags.tipFor(pot, h, null)
        assertEquals("the full lines", "Use: Restores 70 health over 18 sec.", t.getJSONArray("lines").getJSONObject(1).getString("t"))
        assertEquals("one key for the item whatever the source (no second fade)", "hbag 0 3 929", t.getString("key"))
        assertFalse(t.has("basic"))
        // the same slot holding another item now: never the old item's tooltip
        val moved = HomeBags.parse(doc(listOf(item(0, 3, 118))).put("htip", full(929)))!!
        val other = moved.itemsOf(0).first()
        assertTrue(HomeBags.wantsAsk(moved.htip, other))
        assertTrue(HomeBags.tipFor(other, moved.htip, null).has("basic"))
    }

    @Test fun beforeTheAnswerTheKeptOneThenTheBasicLines() {
        val x = d()
        val pot = x.itemsOf(0).first { it.id == 929 }
        val kept = JSONObject().put("key", "bag 0 3 929").put("lines", JSONArray().put(JSONObject().put("t", "Item 929")).put(JSONObject().put("t", "Kept line")))
        assertEquals("the Bags room's kept tooltip", "Kept line", HomeBags.tipFor(pot, null, kept).getJSONArray("lines").getJSONObject(1).getString("t"))
        val basic = HomeBags.tipFor(pot, null, null)
        assertTrue(basic.optBoolean("basic"))
        assertEquals("the stack, as the Bags room's fallback", "Stack of 5", basic.getJSONArray("lines").getJSONObject(0).getString("t"))
        // a loading answer: the kept / basic one stays, and no new ask (the add-on reads it again itself)
        val loading = HomeBags.parse(doc(listOf(potion)).put("htip", full(929, loading = true)))!!
        assertTrue(loading.htip!!.loading)
        assertFalse(HomeBags.wantsAsk(loading.htip, pot))
        assertEquals("Kept line", HomeBags.tipFor(pot, loading.htip, kept).getJSONArray("lines").getJSONObject(1).getString("t"))
        // an empty slot's answer (none): no tooltip in it
        val none = HomeBags.htip(JSONObject().put("htip", JSONObject().put("bag", 0).put("slot", 3).put("none", true)))!!
        assertNull(none.tip)
        assertNull(HomeBags.htip(JSONObject()))
    }

    // ---------------------------------------------------------------- the compare, always under it (the user's pick 2026-12-08)

    private fun stat(k: String, n: String, v: Int) = JSONObject().put("k", k).put("n", n).put("v", v)
    private fun texts(t: JSONObject) = t.getJSONArray("lines").let { a -> (0 until a.length()).map { a.getJSONObject(it).optString("t") } }
    private fun colours(t: JSONObject) = t.getJSONArray("lines").let { a -> (0 until a.length()).map { a.getJSONObject(it).optString("c") } }

    @Test fun theGamesStatChangesGoUnderTheTooltipInTheBagsRoomsStyle() {
        val chest = item(0, 6, 6125, q = 2) { it.put("equip", "INVTYPE_CHEST").put("stats", JSONArray().put(stat("ITEM_MOD_STAMINA_SHORT", "Stamina", 9))) }
        val game = JSONObject().put("slot", 5).put("dn", 2).put("lines", JSONArray()
            .put(JSONObject().put("t", "Old Tunic")).put(JSONObject().put("t", " "))
            .put(JSONObject().put("t", "If you replace this item, the following stat changes will occur:").put("c", "ffd100"))
            .put(JSONObject().put("t", "+9 Stamina").put("c", "00ff00")).put(JSONObject().put("t", "-40 Armor").put("c", "ff2020")))
        val b = doc(listOf(chest)).put("equipped", JSONObject().put("slots", JSONArray()
            .put(JSONObject().put("slot", 5).put("id", 900).put("name", "Old Tunic"))))
            .put("htip", JSONObject().put("bag", 0).put("slot", 6).put("id", 6125).put("tip", JSONObject().put("key", "bag 0 6 6125")
                .put("lines", JSONArray().put(JSONObject().put("t", "Item 6125")).put(JSONObject().put("t", "Chest")))
                .put("cmp", JSONArray().put(game))))
        val x = HomeBags.parse(b)!!
        assertEquals(setOf(5), x.worn.keys)
        val it = x.itemsOf(0).first()
        val t = HomeBags.tipFor(it, x.htip, null, x.worn, x.dualWield)
        assertEquals("the item's own lines, then the changes at its foot (one tooltip: capped and scrolled together)",
            listOf("Item 6125", "Chest", " ", "If you replace this item, the following stat changes will occur:", "+9 Stamina", "-40 Armor"), texts(t))
        assertEquals("gains green, losses red, the game's gold header", listOf("ffd100", "00ff00", "ff2020"), colours(t).takeLast(3))
        assertEquals(4, t.getInt("changes"))
        assertFalse("no worn card beside it, so no Compare plate", t.has("cmp"))
    }

    @Test fun withoutTheGamesAnswerTheAppCountsAsTheBagsRoomDoes() {
        val helm = item(0, 7, 7413, q = 2) { it.put("equip", "INVTYPE_HEAD").put("stats", JSONArray()
            .put(stat("ITEM_MOD_STAMINA_SHORT", "Stamina", 6)).put(stat("ITEM_MOD_STRENGTH_SHORT", "Strength", 1))) }
        val b = doc(listOf(helm)).put("equipped", JSONObject().put("slots", JSONArray().put(JSONObject().put("slot", 1).put("id", 801)
            .put("name", "Cap").put("stats", JSONArray().put(stat("ITEM_MOD_STAMINA_SHORT", "Stamina", 2)).put(stat("ITEM_MOD_STRENGTH_SHORT", "Strength", 3))))))
        val x = HomeBags.parse(b)!!
        val t = HomeBags.tipFor(x.itemsOf(0).first(), null, null, x.worn, false, BagsCompare.Words(changes = "Stat changes"))
        assertTrue("the basic lines until the answer", t.optBoolean("basic"))
        assertEquals(listOf(" ", "Stat changes", "+4 Stamina", "-2 Strength"), texts(t).takeLast(4))
        assertEquals(listOf("00ff00", "ff2020"), colours(t).takeLast(2))
        // not gear: nothing added
        val pot = d().itemsOf(0).first { it.id == 929 }
        assertFalse(HomeBags.tipFor(pot, null, null).has("changes"))
    }
}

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

    // ---------------------------------------------------------------- the cursor

    @Test fun aFingerPlacesTheCursorAndNeverUses() {
        val x = d(); val st = HomeBags.State(); val sw = 300f
        st.touchItem(2, x, sw)
        assertTrue(st.on); assertEquals(HomeBags.Row.ITEMS, st.row); assertEquals(2, st.item)
        assertEquals(listOf(HomeBags.GLYPH_A to "Use", HomeBags.GLYPH_Y to HomeBags.TIP_WORD, HomeBags.GLYPH_B to HomeBags.BACK_WORD), st.glyphs(x))
        st.touchBag(2, x, sw)
        assertEquals(2, st.open); assertEquals(HomeBags.Row.BAGS, st.row)
        assertEquals(listOf(HomeBags.GLYPH_A to HomeBags.ITEMS_WORD, HomeBags.GLYPH_B to HomeBags.BACK_WORD), st.glyphs(x))
        // a bag tapped with no cursor: it only opens
        val q = HomeBags.State(); q.touchBag(1, x, sw)
        assertEquals(1, q.open); assertFalse(q.on); assertTrue(q.glyphs(x).isEmpty())
    }

    @Test fun theControllersKeysWalkBothRows() {
        val x = d(); val st = HomeBags.State(); val sw = 2 * HomeBags.STEP - HomeBags.ITEM_GAP
        assertEquals(HomeBags.Act.NONE, st.key("PADDRIGHT", x, sw))          // not in the widget: nothing
        st.enter(x, sw)
        assertEquals(HomeBags.Row.ITEMS, st.row)
        assertEquals(HomeBags.Act.MOVED, st.key("PADDRIGHT", x, sw)); assertEquals(1, st.item)
        assertEquals(HomeBags.Act.MOVED, st.key("PADDRIGHT", x, sw)); assertEquals(2, st.item)
        assertTrue("kept in view", st.scroll > 0f)
        st.key("PADDRIGHT", x, sw)
        assertEquals("the strip's end", HomeBags.Act.NONE, st.key("PADDRIGHT", x, sw)); assertEquals(3, st.item)
        assertEquals(HomeBags.Act.USE, st.key("PAD1", x, sw))
        assertEquals(HomeBags.Act.TIP, st.key("PAD4", x, sw)); assertTrue(st.tip)
        assertEquals("B shuts the tooltip first", HomeBags.Act.TIP, st.key("PAD2", x, sw)); assertFalse(st.tip); assertTrue(st.on)
        // Up: the bags' row; Right there opens the next bag (empty: the cursor stays on the bags' row), Down refused into nothing
        assertEquals(HomeBags.Act.MOVED, st.key("PADDUP", x, sw)); assertEquals(HomeBags.Row.BAGS, st.row)
        assertEquals(HomeBags.Act.MOVED, st.key("PADDRIGHT", x, sw)); assertEquals(1, st.open); assertEquals(0f, st.scroll, 0.01f)
        assertEquals(HomeBags.Act.NONE, st.key("PADDDOWN", x, sw))
        assertEquals(HomeBags.Act.NONE, st.key("PAD1", x, sw))
        // RB from either row; A on the bags' row goes down onto the items
        assertEquals(HomeBags.Act.MOVED, st.key("PADRSHOULDER", x, sw)); assertEquals(2, st.open)
        assertEquals(HomeBags.Act.NONE, st.key("PADRSHOULDER", x, sw))     // the last bag: no wrap
        assertEquals(HomeBags.Act.MOVED, st.key("PAD1", x, sw)); assertEquals(HomeBags.Row.ITEMS, st.row); assertEquals(0, st.item)
        assertEquals(HomeBags.Act.MOVED, st.key("PADLSHOULDER", x, sw)); assertEquals(1, st.open)
        assertEquals("an empty bag: the cursor goes up", HomeBags.Row.BAGS, st.row)
        assertEquals(HomeBags.Act.LEAVE, st.key("PAD2", x, sw)); assertFalse(st.on)
    }

    @Test fun aNewDocumentKeepsTheCursorWhereItStillIs() {
        val st = HomeBags.State(); val x = d()
        st.touchItem(3, x, 300f)
        st.sync(HomeBags.parse(doc(listOf(potion, sword))), 300f)          // two items left in the backpack
        assertEquals(1, st.item); assertTrue(st.on)
        st.sync(HomeBags.parse(doc(emptyList())), 300f)
        assertEquals(HomeBags.Row.BAGS, st.row)
        st.sync(null, 300f)
        assertFalse(st.on)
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
}

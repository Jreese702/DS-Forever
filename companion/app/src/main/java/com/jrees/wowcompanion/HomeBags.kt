package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * HOME'S BAGS WIDGET, the model (pure: the tests). A player, relayed by the user 2026-12-08: "user has requested a new home screen
 * widget that acts as bags"; the user's design the same day: "I am envisioning 2 rows for the bags widget. one row for each bag and the
 * secont roll being a item bar that you can scroll for each bag that is open on the top row. touching in the item row places the cursor
 * there with Glyph options."
 *
 *   row 1 (BAGS)   one icon per bag (the backpack, then each worn bag) with its free and used count; the open bag lit. A tap on a bag,
 *                  LB / RB anywhere, or Left / Right on this row opens it
 *   row 2 (ITEMS)  the open bag's items in one strip that scrolls sideways (a finger's swipe, or the cursor kept in view); counts,
 *                  quality borders, cooldowns; an item Home cannot use greyed
 *
 * A finger on an item places the cursor there and shows the glyphs (A Use / Equip ..., Y Tooltip, B Back) - it never uses the item.
 * The controller's A uses it: ONE tap on the Bags add-on's own secure cell for that slot (row "bag<id>", column slot - 1: the game's
 * right-click, as the Bags room's Use), so one hardware press per use; nothing new in the add-on. The data is the Bags room's document
 * (the `bags` object of the `full` document); the cooldowns are ItemCd's.
 */
object HomeBags {
    data class Bag(val id: Int, val slots: Int, val free: Int, val icon: Int?) {
        val used: Int get() = (slots - free).coerceAtLeast(0)
    }
    data class Item(val bag: Int, val slot: Int, val id: Int, val count: Int, val quality: Int, val name: String, val row: JSONObject)

    /** the document as the widget reads it: the bags in the game's order, each bag's items in slot order */
    class Doc(val bags: List<Bag>, val items: Map<Int, List<Item>>, val pad: JSONObject?, val ctx: String?, val combat: Boolean,
              val dualWield: Boolean, val htip: Htip? = null, val worn: Map<Int, JSONObject> = emptyMap()) {
        fun itemsOf(bagIndex: Int): List<Item> = bags.getOrNull(bagIndex)?.let { items[it.id] }.orEmpty()
    }

    private fun real(s: String?) = !s.isNullOrEmpty() && s[0].code > 3

    /** the Bags room's document ([BagsView.State.set]'s fields) as the widget's [Doc]; null = no bags in it */
    fun parse(b: JSONObject): Doc? {
        val bags = ArrayList<Bag>()
        val arr = b.optJSONArray("bags")
        if (arr != null) for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val slots = o.optInt("slots")
            if (slots <= 0) continue
            bags += Bag(o.optInt("bag"), slots, o.optInt("free", 0).coerceIn(0, slots), if (o.has("icon")) o.optInt("icon") else null)
        }
        val by = HashMap<Int, ArrayList<Item>>()
        val its = b.optJSONArray("items")
        if (its != null) for (i in 0 until its.length()) {
            val o = its.optJSONObject(i) ?: continue
            val id = o.optInt("id", 0)
            if (id <= 0) continue
            by.getOrPut(o.optInt("bag")) { ArrayList() } += Item(o.optInt("bag"), o.optInt("slot"), id, o.optInt("count", 1).coerceAtLeast(1),
                o.optInt("quality", 1), o.optString("name").takeIf { real(it) } ?: "", o)
        }
        // an add-on older than the per-bag list: one block (the Bags room's own fallback)
        if (bags.isEmpty() && by.isNotEmpty()) {
            val total = b.optInt("total", 16)
            bags += Bag(0, total, b.optInt("free", 0).coerceIn(0, total), null)
        }
        if (bags.isEmpty()) return null
        for (l in by.values) l.sortBy { it.slot }
        return Doc(bags, by, b.optJSONObject("pad"), b.optString("ctx").takeIf { real(it) }, b.optBoolean("combat", false),
            b.optJSONObject("equipped")?.optBoolean("dw") == true, htip(b), worn(b))
    }

    // ---------------------------------------------------------------- Y's full tooltip (the user's pick 2026-12-08: "Yes, full tooltip")

    /**
     * The add-on's answer to Home's ask (Bags.lua bags-htip1: the bags doc's `htip`): the slot's full game tooltip, read the Bags room's
     * way (Interact's WC.tipOf: the lines and the stat changes). [tip] null = the slot was empty; [loading] = the game is still loading
     * the item (the add-on reads it again itself).
     */
    data class Htip(val bag: Int, val slot: Int, val id: Int, val tip: JSONObject?, val loading: Boolean)

    fun htip(b: JSONObject): Htip? {
        val h = b.optJSONObject("htip") ?: return null
        val tip = h.optJSONObject("tip")?.takeIf { (it.optJSONArray("lines")?.length() ?: 0) > 0 }
        return Htip(h.optInt("bag", -99), h.optInt("slot", -1), h.optInt("id", 0), tip, tip?.optBoolean("loading") == true)
    }

    /** Home's ask is Bags' own plain row: its "shut" prefix (27), then [TIP_ASK_COL], then the slot's tap (its bag's name + the shared row) */
    const val TIP_ROW = "bmvq"
    const val TIP_PREFIX_COL = 27
    const val TIP_ASK_COL = 14

    /** the cells of ONE ask for [it]'s tooltip (no game action: read-only in the add-on), or null when this pad cannot ask (an older add-on) */
    fun tipAsk(pad: JSONObject?, it: Item): List<Pair<String, Int>>? {
        if (pad?.optJSONObject("rows")?.has(TIP_ROW) != true) return null
        val slot = BagsMoveRoute.cells(pad, it.bag, it.slot) ?: return null
        if (slot.size != 2) return null                 // the shared row only: an older add-on's per-bag rows never knew the ask
        return listOf(TIP_ROW to TIP_PREFIX_COL, TIP_ROW to TIP_ASK_COL) + slot
    }

    /** whether [h] answers [it] (the same bag, slot and item) */
    fun answers(h: Htip?, it: Item): Boolean = h != null && h.bag == it.bag && h.slot == it.slot && h.id == it.id

    /** Y's ask is still wanted for [it]: nothing answers it yet (a loading answer is the add-on's to finish) */
    fun wantsAsk(h: Htip?, it: Item): Boolean = !answers(h, it)

    /** the tooltip's key for [it] (the shared tooltip's fade: the kept / basic one and the full one are the same tooltip) */
    fun tipKey(it: Item): String = "hbag ${it.bag} ${it.slot} ${it.id}"

    /**
     * The tooltip Y shows for [it], in the shared tooltip's form ({key, lines, cmp?}): the add-on's full answer for this very item
     * (complete), else the one the Bags room kept ([kept]), else its name, type and stack (the Bags room's own fallback) until the
     * answer comes.
     */
    fun tipFor(it: Item, h: Htip?, kept: JSONObject?, worn: Map<Int, JSONObject> = emptyMap(), dualWield: Boolean = false,
               words: BagsCompare.Words = BagsCompare.Words()): JSONObject {
        val full = if (h != null && answers(h, it) && !h.loading) h.tip else null
        val src = full ?: kept?.takeIf { (it.optJSONArray("lines")?.length() ?: 0) > 0 }
        val out = if (src != null) JSONObject(src.toString()).put("key", tipKey(it)) else {
            val lines = org.json.JSONArray()
            val sub = listOf(it.row.optString("itype"), it.row.optString("isub")).filter { s -> real(s) }.joinToString(" · ")
            if (sub.isNotEmpty()) lines.put(JSONObject().put("t", sub).put("c", "ffffff"))
            if (it.count > 1) lines.put(JSONObject().put("t", "Stack of ${it.count}").put("c", "ffffff"))
            JSONObject().put("key", tipKey(it)).put("lines", lines).put("basic", true)
        }
        // COMPARE, ALWAYS UNDER IT (the user's pick 2026-12-08: "Always shown under it"): what equipping it would change, at the foot of
        // its own tooltip, as the Bags room's hover card shows it (BagsCompare: the game's stat changes the answer carries in `cmp`, else
        // the app's own count from the item's and the worn piece's stats; gains green, losses red). Part of the one tooltip: capped and
        // scrolled with it. No worn card beside it, so no "Compare" plate either (`cmp` is not passed on).
        val changes = BagsCompare.hover(BagsCompare.cards(src, it.row, worn, dualWield, words))
        if (changes.isNotEmpty()) {
            val lines = out.optJSONArray("lines") ?: org.json.JSONArray().also { a -> out.put("lines", a) }
            for (l in changes) lines.put(l)
            out.put("changes", changes.size)
        }
        out.remove("cmp")
        return out
    }

    /** the worn pieces (bags.equipped.slots: slot 1..19 -> its row, with its stats), for the compare (BagsView's State.equipped) */
    fun worn(b: JSONObject): Map<Int, JSONObject> {
        val out = HashMap<Int, JSONObject>()
        b.optJSONObject("equipped")?.optJSONArray("slots")?.let { s ->
            for (i in 0 until s.length()) s.optJSONObject(i)?.let { out[it.optInt("slot")] = it }
        }
        return out
    }

    // ---------------------------------------------------------------- what A does on an item

    /** A's answer for an item: [word] its glyph's word, [ok] = one tap on its cell now; else [why] (a short note) and greyed */
    data class Use(val word: String, val ok: Boolean, val why: String? = null)

    const val NOTE_WINDOW = "Close the game window first"
    const val NOTE_SLOT = "Pick its slot in Bags"
    const val NOTE_BAG = "Equip bags in Bags"
    const val NOTE_NONE = "Nothing to use"
    const val NOTE_LOCKED = "Locked"
    const val NOTE_NOT_READY = "Bags not ready"

    /**
     * What A does on [it]: the Bags room's own word ([BagsView.actionOf] out of a game window: Start Quest / Read / Open / Equip / Use).
     * Home only ever taps the item's right-click cell, so it refuses what that click would do differently from the word:
     *  - a game window open ([Doc.ctx]: a vendor, the bank, mail, trade, the auction house): the click would sell / deposit / attach;
     *  - a bag or quiver (the click only fills a free bag slot; the Bags room equips it its own way);
     *  - gear with two places to go out of a fight (a ring, a trinket, a dual wielder's one-hander: the Bags room asks which);
     *  - a locked box, nothing to use, or no live cell for the bag yet.
     * In a fight the cell is still the game's own secure click: the game itself refuses what it refuses (armour in combat).
     */
    fun use(it: Item, d: Doc): Use {
        val act = BagsView.actionOf(it.row, null) ?: return Use("Use", false, NOTE_NONE)
        val (word, allowed) = act
        if (!allowed) return Use(word, false, NOTE_LOCKED)
        if (d.ctx != null) return Use(word, false, NOTE_WINDOW)
        if (BagsView.isBag(it.row)) return Use(word, false, NOTE_BAG)
        if (SlideOut.opens(it.row, d.dualWield, d.combat, null)) return Use(word, false, NOTE_SLOT)
        if (d.pad?.optJSONObject("rows")?.has("bag${it.bag}") != true) return Use(word, false, NOTE_NOT_READY)
        return Use(word, true)
    }
    /** the one secure cell A taps for [it]: the Bags add-on's row for its bag, its slot's column (BagsView's Use) */
    fun cell(it: Item): Pair<String, Int> = "bag${it.bag}" to it.slot - 1

    // ---------------------------------------------------------------- the widget's geometry (its own px)

    /** the widget's height: its two rows inside the kit's module edge (no sizes: always these two rows) */
    const val H = 168f
    const val IN = 10f
    /** a bag's cell: its icon (its free count on it, the game's backpack button's way) and "used/slots" under it */
    const val BAG_ICON = 46f
    const val BAG_WORDS_H = 16f
    const val BAG_GAP = 10f
    const val ITEM = 74f
    const val ITEM_GAP = 6f
    const val ROW_GAP = 8f
    val STEP: Float get() = ITEM + ITEM_GAP

    fun bagRowTop(): Float = IN + 2f
    fun itemRowTop(): Float = bagRowTop() + BAG_ICON + BAG_WORDS_H + ROW_GAP
    /** the item strip's left and the width it shows in a widget [w] wide */
    fun stripLeft(): Float = IN + 8f
    fun stripW(w: Float): Float = (w - 2f * (IN + 8f)).coerceAtLeast(ITEM)
    /** the strip's whole length for [n] items */
    fun stripLen(n: Int): Float = if (n <= 0) 0f else n * STEP - ITEM_GAP
    /** the furthest the strip scrolls with [n] items in a strip [sw] wide */
    fun maxScroll(n: Int, sw: Float): Float = (stripLen(n) - sw).coerceAtLeast(0f)
    /** [scroll] clamped to the strip */
    fun clampScroll(scroll: Float, n: Int, sw: Float): Float = scroll.coerceIn(0f, maxScroll(n, sw))
    /** the scroll that shows item [i] whole (unchanged when it already shows) */
    fun keepInView(i: Int, scroll: Float, n: Int, sw: Float): Float {
        if (i < 0 || n <= 0) return clampScroll(scroll, n, sw)
        val l = i * STEP; val r = l + ITEM
        val s = when {
            l < scroll -> l
            r > scroll + sw -> r - sw
            else -> scroll
        }
        return clampScroll(s, n, sw)
    }
    /** the item under strip x [x] (the strip's own px, before the scroll) with scroll [scroll]; -1 = none */
    fun itemAt(x: Float, scroll: Float, n: Int): Int {
        val sx = x + scroll
        if (sx < 0f) return -1
        val i = (sx / STEP).toInt()
        if (i >= n) return -1
        return if (sx - i * STEP <= ITEM) i else -1
    }
    /** the items whole or partly in view: first .. last ([n] items, a strip [sw] wide) */
    fun visible(scroll: Float, n: Int, sw: Float): IntRange {
        if (n <= 0) return IntRange.EMPTY
        val a = (scroll / STEP).toInt().coerceIn(0, n - 1)
        val b = ((scroll + sw) / STEP).toInt().coerceIn(0, n - 1)
        return a..b
    }

    // ---------------------------------------------------------------- the cursor

    enum class Row { BAGS, ITEMS }

    /** what a press asks of the view */
    enum class Act { NONE, MOVED, USE, TIP, LEAVE }

    /**
     * The widget's state: the open bag ([open], an index in [Doc.bags]), the strip's [scroll], the controller's cursor ([on]: in the
     * widget at all; [row] and the item [item] in the open bag), and the tooltip ([tip]: Y's, over the item under the cursor).
     */
    class State {
        var open = 0
        var scroll = 0f
        var on = false
        var row = Row.ITEMS
        var item = 0
        var tip = false

        /** the document changed: the open bag and the cursor kept where they still exist */
        fun sync(d: Doc?, sw: Float) {
            if (d == null || d.bags.isEmpty()) { open = 0; scroll = 0f; leave(); return }
            open = open.coerceIn(0, d.bags.size - 1)
            val n = d.itemsOf(open).size
            if (n == 0) { item = 0; if (row == Row.ITEMS) { row = Row.BAGS; tip = false } } else item = item.coerceIn(0, n - 1)
            scroll = clampScroll(scroll, n, sw)
        }

        /** the bag [i] opened: its strip from the start, the item cursor on its first */
        fun openBag(i: Int, d: Doc, sw: Float): Boolean {
            if (i !in d.bags.indices || i == open) return false
            open = i; item = 0; scroll = 0f; tip = false
            if (row == Row.ITEMS && d.itemsOf(i).isEmpty()) row = Row.BAGS
            scroll = clampScroll(scroll, d.itemsOf(i).size, sw)
            return true
        }

        /** a finger on item [i]: the cursor there (the glyphs show), never a use */
        fun touchItem(i: Int, d: Doc, sw: Float) {
            val n = d.itemsOf(open).size
            if (i !in 0 until n) return
            on = true; row = Row.ITEMS; item = i; tip = false
            scroll = keepInView(i, scroll, n, sw)
        }
        /** a finger on bag [i]: it opens; the cursor (when it is on) stays on the bags' row */
        fun touchBag(i: Int, d: Doc, sw: Float) {
            openBag(i, d, sw)
            if (on) { row = Row.BAGS; tip = false }
        }
        /** the cursor comes in (the item row's first item, the bags' row when the open bag is empty) */
        fun enter(d: Doc?, sw: Float) {
            on = true; tip = false
            row = if (d != null && d.itemsOf(open).isNotEmpty()) Row.ITEMS else Row.BAGS
            if (d != null) scroll = keepInView(item, scroll, d.itemsOf(open).size, sw)
        }
        fun leave() { on = false; tip = false; row = Row.ITEMS }

        /** the item under the cursor now (null on the bags' row or with none) */
        fun current(d: Doc?): Item? = if (!on || row != Row.ITEMS || d == null) null else d.itemsOf(open).getOrNull(item)

        /**
         * One controller press [k] (the guest's key names) while the cursor is in the widget ([sw]: the strip's width):
         *   Left / Right   the bags' row: the bag before / after (it opens); the item row: the item before / after (kept in view)
         *   LB / RB        the bag before / after from either row
         *   Up / Down      between the rows (Down only onto items)
         *   A              the bags' row: down onto the items; the item row: USE (the view checks [use] and taps once)
         *   Y              the item's tooltip on / off
         *   B              the tooltip closes first, then the cursor leaves
         */
        fun key(k: String, d: Doc?, sw: Float): Act {
            if (!on) return Act.NONE
            if (d == null || d.bags.isEmpty()) { leave(); return Act.LEAVE }
            val n = d.itemsOf(open).size
            fun bagStep(by: Int): Act = if (openBag(open + by, d, sw)) Act.MOVED else Act.NONE
            return when (k) {
                "PADLSHOULDER" -> bagStep(-1)
                "PADRSHOULDER" -> bagStep(1)
                "PADDLEFT" -> if (row == Row.BAGS) bagStep(-1)
                    else if (item > 0) { item--; tip = false; scroll = keepInView(item, scroll, n, sw); Act.MOVED } else Act.NONE
                "PADDRIGHT" -> if (row == Row.BAGS) bagStep(1)
                    else if (item < n - 1) { item++; tip = false; scroll = keepInView(item, scroll, n, sw); Act.MOVED } else Act.NONE
                "PADDUP" -> if (row == Row.ITEMS) { row = Row.BAGS; tip = false; Act.MOVED } else Act.NONE
                "PADDDOWN" -> if (row == Row.BAGS && n > 0) { row = Row.ITEMS; item = item.coerceIn(0, n - 1)
                    scroll = keepInView(item, scroll, n, sw); Act.MOVED } else Act.NONE
                "PAD1" -> if (row == Row.BAGS) { if (n > 0) { row = Row.ITEMS; item = item.coerceIn(0, n - 1)
                    scroll = keepInView(item, scroll, n, sw); Act.MOVED } else Act.NONE } else if (n > 0) Act.USE else Act.NONE
                "PAD4" -> if (row == Row.ITEMS && n > 0) { tip = !tip; Act.TIP } else Act.NONE
                "PAD2" -> if (tip) { tip = false; Act.TIP } else { leave(); Act.LEAVE }
                else -> Act.NONE
            }
        }

        /** the glyphs the widget shows now: (glyph, word) - A's word the item's own ([use]) on the item row */
        fun glyphs(d: Doc?): List<Pair<String, String>> {
            if (!on) return emptyList()
            val it = current(d)
            return if (row == Row.ITEMS && it != null && d != null) listOf(GLYPH_A to use(it, d).word, GLYPH_Y to TIP_WORD, GLYPH_B to BACK_WORD)
                else listOf(GLYPH_A to ITEMS_WORD, GLYPH_B to BACK_WORD)
        }
    }

    /** the glyphs (the chosen button set's: UiKit.pad translates them) and the controller's key each chip presses */
    const val GLYPH_A = "rev_a"
    const val GLYPH_Y = "rev_y"
    const val GLYPH_B = "rev_b"
    val KEY_OF: Map<String, String> = mapOf(GLYPH_A to "PAD1", GLYPH_Y to "PAD4", GLYPH_B to "PAD2")
    const val TIP_WORD = "Tooltip"
    const val BACK_WORD = "Back"
    const val ITEMS_WORD = "Items"
}

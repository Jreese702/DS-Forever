package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * HOME'S BAGS WIDGET, the model (pure: the tests). A player, relayed by the user 2026-12-08: "user has requested a new home screen
 * widget that acts as bags". The user's redesign after test 1611: "I imagined bags slightly different. I dont want both rows to always
 * show, I think I actually want it to all just be one row, when selecting a bag it opens everything in it to its right and hides the
 * other bags. clicking it again closes the bag".
 *
 *   closed   one row of bag buttons (the backpack, then each worn bag), full sized (the row's height), each with its free count on it
 *   open     the open bag alone at the row's left edge (lit), its items to its right in one strip that scrolls sideways (a finger's
 *            swipe, or the cursor kept in view); counts, quality borders, cooldowns; an item Home cannot use greyed. A tap on the
 *            open bag closes it and every bag comes back (the view slides between the two)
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

    /**
     * ACTION-BAR SIZE (the user after test 1615: "These bags still looking small as fuck. It needs to be FULL SIZE PLEASE"; asked what
     * full size means, the pick "Bag buttons = action-bar size": keep the strip, the bag buttons as big as the action buttons Home draws,
     * the strip growing to fit). Exactly the side Home's bars band draws its face buttons at rest: the band's DIAMONDS (CastView /
     * [CastBarPlace.slot]) scale the TAKEOVER table's face slot (156 frame px) to the band's rest height ([HomeView.REST_DIAMONDS_BARS],
     * 200 of [CastBarPlace.TAKE_H] 354): 88.1 px. A bag's button and an open bag's item slot are both this size
     */
    val ACTION_BUTTON: Float = CastBarPlace.TAKE_SLOT[FACE_SLOT * 3 + 2] * HomeView.REST_DIAMONDS_BARS / CastBarPlace.TAKE_H
    /** the band's first face slot (face left; the four face slots are one size) */
    const val FACE_SLOT = 4

    const val HINT_H = 28f
    const val IN = 10f
    /** the room between the row's foot and the glyphs' strip, and under the strip */
    const val ROW_GAP = 5f
    const val FOOT = 2f
    /** a bag's button: FULL SIZED, the row's whole height, square, an item slot's size - the action-bar size ([ACTION_BUTTON]); no
     *  "used/slots" under it (the user after test 1614: "Remove the numbers under them and make them full sized buttons"); its icon
     *  fills it but for [BAG_PAD] (the open bag's lit ground shows round it), its free count on it (the game's backpack button's way).
     *  A finger's cell is the whole button */
    val BAG_CELL: Float = ACTION_BUTTON
    const val BAG_PAD = 3f
    val BAG_ICON: Float get() = BAG_CELL - 2 * BAG_PAD
    const val BAG_GAP = 8f
    /** the open bag's cell and its items: this much apart */
    const val SEP = 12f
    /** an open bag's item slot: the action-bar size too ([ACTION_BUTTON]) */
    val ITEM: Float = ACTION_BUTTON
    const val ITEM_GAP = 6f
    /** the widget's height: ONE row inside the kit's module edge (the user, 2026-12-08: "I think I actually want it to all just be one
     *  row") and under it the glyphs' thin strip ([HINT_H]; the user: "the Glyph lables can be at the bottom of the menu and be a bit
     *  smaller, they dont need to take spacein the middle"), grown to fit the action-bar-sized row (whole px). The strip's room is kept
     *  always, so Home never moves when the cursor comes in or leaves (the glyphs show in it only while the cursor is in) */
    val H: Float = kotlin.math.ceil(IN + 4f + ITEM + ROW_GAP + HINT_H + FOOT + IN / 2f)
    val STEP: Float get() = ITEM + ITEM_GAP

    /** the row's top (an item's; a bag's cell is as tall) */
    fun rowTop(): Float = IN + 4f
    /** the glyphs' strip along the widget's bottom edge: its centre line */
    fun hintsY(): Float = H - IN / 2f - HINT_H / 2f - FOOT
    /** the row's left: the first bag's cell (the open bag's, while one is open) */
    fun rowLeft(): Float = IN + 8f
    /** bag [i]'s cell's left while the bags are closed (all of them in the row) */
    fun bagX(i: Int): Float = rowLeft() + i * (BAG_CELL + BAG_GAP)
    /** the open bag's items start here, right of its cell */
    fun stripLeft(): Float = rowLeft() + BAG_CELL + SEP
    /** the strip's width in a widget [w] wide: the row's whole width right of the bag (never shrunk for the glyphs: they are under it) */
    fun stripW(w: Float): Float = (w - stripLeft() - IN - 8f).coerceAtLeast(ITEM)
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
        val a = ((scroll + 0.01f) / STEP).toInt().coerceIn(0, n - 1)        // (a hair: the action-bar size's step is no whole px)
        val b = ((scroll + sw) / STEP).toInt().coerceIn(0, n - 1)
        return a..b
    }

    // ---------------------------------------------------------------- the cursor

    /** where the cursor is: on a bag's cell ([State.bag]; while one is open, the open bag's) or on an item of the open bag */
    enum class Row { BAGS, ITEMS }

    /** what a press asks of the view */
    enum class Act { NONE, MOVED, USE, TIP, LEAVE }

    /**
     * The widget's state (ONE row, the user's redesign 2026-12-08: "when selecting a bag it opens everything in it to its right and hides
     * the other bags. clicking it again closes the bag"): [open] the open bag (an index in [Doc.bags]; -1 = closed, every bag shows), the
     * strip's [scroll], the controller's cursor ([on]: in the widget at all; [row]: on a bag's cell, [bag] which one while closed, or on
     * the open bag's item [item]) and the tooltip ([tip]: Y's, over the item under the cursor).
     */
    class State {
        var open = -1
        var scroll = 0f
        var on = false
        var row = Row.BAGS
        var bag = 0
        var item = 0
        var tip = false

        val isOpen: Boolean get() = open >= 0

        /** the document changed: the open bag and the cursor kept where they still exist */
        fun sync(d: Doc?, sw: Float) {
            if (d == null || d.bags.isEmpty()) { open = -1; bag = 0; scroll = 0f; leave(); return }
            if (open >= d.bags.size) open = -1
            bag = bag.coerceIn(0, d.bags.size - 1)
            if (open < 0) { scroll = 0f; if (row == Row.ITEMS) { row = Row.BAGS; tip = false }; return }
            val n = d.itemsOf(open).size
            if (n == 0) { item = 0; if (row == Row.ITEMS) { row = Row.BAGS; tip = false } } else item = item.coerceIn(0, n - 1)
            scroll = clampScroll(scroll, n, sw)
        }

        /** bag [i] opened (the others hide): its strip from the start, the cursor on its cell */
        fun openBag(i: Int, d: Doc, sw: Float): Boolean {
            if (i !in d.bags.indices || i == open) return false
            open = i; bag = i; item = 0; scroll = 0f; tip = false
            scroll = clampScroll(scroll, d.itemsOf(i).size, sw)
            return true
        }
        /** the open bag closed: every bag back, the cursor on the bag that was open */
        fun closeBag(): Boolean {
            if (open < 0) return false
            bag = open; open = -1; scroll = 0f; tip = false; row = Row.BAGS; item = 0
            return true
        }

        /** a finger on item [i] of the open bag: the cursor there (the glyphs show), never a use */
        fun touchItem(i: Int, d: Doc, sw: Float) {
            if (open < 0) return
            val n = d.itemsOf(open).size
            if (i !in 0 until n) return
            on = true; row = Row.ITEMS; item = i; tip = false
            scroll = keepInView(i, scroll, n, sw)
        }
        /** a finger on bag [i]: closed, it opens; the open one, it closes. The cursor (when it is on) goes to that bag's cell */
        fun touchBag(i: Int, d: Doc, sw: Float) {
            if (i == open) closeBag() else openBag(i, d, sw)
            if (on) { row = Row.BAGS; bag = i; tip = false }
        }
        /** the cursor comes in (an open bag's first item, else the bag's cell) */
        fun enter(d: Doc?, sw: Float) {
            on = true; tip = false
            row = if (d != null && open >= 0 && d.itemsOf(open).isNotEmpty()) Row.ITEMS else Row.BAGS
            if (d != null && open >= 0) scroll = keepInView(item, scroll, d.itemsOf(open).size, sw)
        }
        fun leave() { on = false; tip = false; row = Row.BAGS }

        /** the item under the cursor now (null on a bag's cell or with none) */
        fun current(d: Doc?): Item? = if (!on || row != Row.ITEMS || d == null || open < 0) null else d.itemsOf(open).getOrNull(item)

        /**
         * One controller press [k] (the guest's key names) while the cursor is in the widget ([sw]: the strip's width), the row's way:
         *   Left / Right   along the row: closed, bag to bag; open, the open bag's cell and its items (kept in view)
         *   A              a bag's cell: it opens / closes; an item: USE (the view checks [use] and taps once)
         *   Y              an item's tooltip on / off
         *   LB / RB        while a bag is open: the bag before / after opens in its place (the cursor on its first item)
         *   B              the tooltip closes first, then the open bag, then the cursor leaves
         */
        fun key(k: String, d: Doc?, sw: Float): Act {
            if (!on) return Act.NONE
            if (d == null || d.bags.isEmpty()) { leave(); return Act.LEAVE }
            val n = if (open >= 0) d.itemsOf(open).size else 0
            fun toItem(i: Int): Act { row = Row.ITEMS; item = i; tip = false; scroll = keepInView(i, scroll, n, sw); return Act.MOVED }
            return when (k) {
                "PADDLEFT" -> when {
                    open < 0 -> if (bag > 0) { bag--; Act.MOVED } else Act.NONE
                    row == Row.ITEMS && item > 0 -> toItem(item - 1)
                    row == Row.ITEMS -> { row = Row.BAGS; tip = false; scroll = 0f; Act.MOVED }
                    else -> Act.NONE
                }
                "PADDRIGHT" -> when {
                    open < 0 -> if (bag < d.bags.size - 1) { bag++; Act.MOVED } else Act.NONE
                    row == Row.BAGS -> if (n > 0) toItem(0) else Act.NONE
                    item < n - 1 -> toItem(item + 1)
                    else -> Act.NONE
                }
                "PADLSHOULDER", "PADRSHOULDER" -> {
                    if (open < 0) return Act.NONE
                    val to = open + if (k == "PADLSHOULDER") -1 else 1
                    if (!openBag(to, d, sw)) return Act.NONE
                    if (d.itemsOf(to).isNotEmpty()) { row = Row.ITEMS; item = 0 } else row = Row.BAGS
                    Act.MOVED
                }
                "PAD1" -> when {
                    row == Row.ITEMS && n > 0 -> Act.USE
                    open >= 0 -> { closeBag(); Act.MOVED }
                    else -> if (openBag(bag, d, sw)) Act.MOVED else Act.NONE
                }
                "PAD4" -> if (row == Row.ITEMS && n > 0) { tip = !tip; Act.TIP } else Act.NONE
                "PAD2" -> when {
                    tip -> { tip = false; Act.TIP }
                    open >= 0 -> { closeBag(); Act.MOVED }
                    else -> { leave(); Act.LEAVE }
                }
                else -> Act.NONE
            }
        }

        /** the glyphs the widget shows now: (glyph, word) - on an item A's word is the item's own ([use]); on a bag Open / Close */
        fun glyphs(d: Doc?): List<Pair<String, String>> {
            if (!on) return emptyList()
            val it = current(d)
            return if (it != null && d != null) listOf(GLYPH_A to use(it, d).word, GLYPH_Y to TIP_WORD, GLYPH_B to BACK_WORD)
                else listOf(GLYPH_A to (if (open >= 0) CLOSE_WORD else OPEN_WORD), GLYPH_B to BACK_WORD)
        }
    }

    /** the glyphs (the chosen button set's: UiKit.pad translates them) and the controller's key each chip presses */
    const val GLYPH_A = "rev_a"
    const val GLYPH_Y = "rev_y"
    const val GLYPH_B = "rev_b"
    val KEY_OF: Map<String, String> = mapOf(GLYPH_A to "PAD1", GLYPH_Y to "PAD4", GLYPH_B to "PAD2")
    const val TIP_WORD = "Tooltip"
    const val BACK_WORD = "Back"
    const val OPEN_WORD = "Open"
    const val CLOSE_WORD = "Close"
}

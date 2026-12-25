package com.jrees.wowcompanion

import android.content.Context
import android.graphics.*
import android.text.Editable
import android.text.InputType
import android.text.TextPaint
import android.text.TextUtils
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private fun lp(w: Int, h: Int, weight: Float = 0f) =
    LinearLayout.LayoutParams(w, h).apply { if (weight > 0f) this.weight = weight }

/** sentinels are control characters \1 \2 \3 */
private fun real(s: String?) = !s.isNullOrEmpty() && s[0].code > 3

private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)


/**
 * The BAGS room: the bags exactly as the game draws them.
 *
 * USER RULINGS (2026-09-27):
 *  - a GRID, one tile per STACK, in BAG ORDER, empty slots included. Sorting and a merged
 *    "clean" view may come later as toggles.
 *  - the game's own art everywhere: item icons from [Icons], and the slot well, quality frame,
 *    selected glow, quest border, coins, bag bar and search magnifier are the game's textures
 *    (Icons.ui). A missing texture falls back to a plain stand-in, never to an error.
 *  - v2 layout: a BAG BAR across the top (the backpack + each bag's own icon, a free-slot badge,
 *    tap to open / close that bag, all open by default); the grid on the left with a LINE between
 *    bags instead of a label; the ITEM PANEL on the right. For gear the panel shows what is worn
 *    in that slot underneath, with full stat differences.
 *  - v4, USER 2026-09-30 (the final word, SHEET_bags_v4 "proceed with recommended"): NO right panel. The grid takes the
 *    room's width (10 to a row); the highlighted item shows the game's own tooltip on the other half ([TipStack], the NPC
 *    windows' piece), its actions under it as glyph + word ([UiKit.tooltipActions], each a finger's button): A Move,
 *    X Use / Equip, Y More. GEAR ALWAYS COMPARES ("instead of having to hold a button"): the item and "Currently Equipped"
 *    side by side under the grid, or stacked on the half away from the cursor when the bags fill the room ("cover as
 *    little of the grid as possible"). With an item in the hand the tooltip's place shows it with Put Down / Cancel; More
 *    opens there too, unclipped.
 *  - the ONE action says what a right-click will actually do: Use / Equip / Read, or Sell / Deposit / Attach / Trade /
 *    Auction while that window is open in the game (the game's case, UI Art 09-30).
 *  - search DIMS what does not match, the way the game's own bag search does; a slot never moves.
 *
 * Pixel sizes are physical px on the 1240 x 1080 bottom screen, like every other room.
 */
class BagsView(c: Context) : FrameLayout(c), BLeadsHome, RoomKeep {

    /**
     * BottomSync round 3 (RoomKeep; the review, 2026-11-26: "Bags' view ... comes back without its state" on the bottom-grid return, a
     * rebuild): the clean view's toggle, the search's words and the grid's scroll, for a host made again (the add-on's documents draw
     * the bags themselves). No game action
     */
    override fun keepUi(): Map<String, String> = buildMap {
        if (state.clean) put("clean", "1")
        (search.text?.toString() ?: "").takeIf { it.isNotEmpty() }?.let { put("search", it) }
        if (gridScroll.scrollY > 0) put("scroll", gridScroll.scrollY.toString())
    }
    override fun restoreUi(k: Map<String, String>) {
        post {
            if ((k["clean"] == "1") != state.clean) state.toggleClean()
            k["search"]?.let { t -> search.setText(t); search.setSelection(t.length) }
            k["scroll"]?.toIntOrNull()?.let { y -> gridScroll.post { gridScroll.scrollTo(0, y) } }
        }
    }

    private val column = LinearLayout(c)
    private val head = Header(c)
    private val headRule = rule(Theme.bronze, c)
    private val search = EditText(c).apply {
        hint = "Search"
        ThemeLive.hint(this, Tok.DIM)
        ThemeLive.fg(this, Tok.TEXT)
        textSize = 15f
        setSingleLine()
        inputType = InputType.TYPE_CLASS_TEXT
        ThemeLive.bg(this, Tok.RAISED)
        setPadding(20, 14, 16, 14)
        UiKit.asBody(this)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        UiKit.asBody(search)             // the game's type (UI Art's fonts step)
        padSearch()
    }

    /** the search's words stop before the glyphs drawn on its right while the strip's cursor is on it (A, and X's microphone) */
    private fun padSearch() {
        search.setPadding(20, 14, 16 + VoiceUi.glyphsWidth(SEARCH_GLYPH, VoiceUi.micShown(context)).toInt() + 12, 14)
    }
    private val state = State()
    /** the bags' armor kits / stones / enchants (Bags.lua's `kit` flag): (bag, slot, row), for the Character room's Apply */
    /** char-more: every bag item, (bag, slot, row) in the bags' order (the Character room's Replace list) */
    fun bagItems(): List<Triple<Int, Int, JSONObject>> = state.items.entries
        .map { Triple((it.key shr 16).toInt(), (it.key and 0xFFFF).toInt(), it.value) }
        .sortedWith(compareBy({ it.first }, { it.second }))
    /** bags-gear1 (D4a): the game's full tooltip this room kept for the piece in [bag] / [slot] (null = none this session) */
    fun keptTip(bag: Int, slot: Int): JSONObject? {
        val it = state.items[state.key(bag, slot)] ?: return null
        return state.tips.kept("bag $bag $slot ${it.optInt("id")}", it.optInt("count", 1))
    }

    fun kitItems(): List<Triple<Int, Int, JSONObject>> = state.items.entries
        .filter { it.value.optBoolean("kit") }
        .map { Triple((it.key shr 16).toInt(), (it.key and 0xFFFF).toInt(), it.value) }
        .sortedWith(compareBy({ it.first }, { it.second }))
    private val bar = BagBar(c, state)
    private val grid = Grid(c, state)
    private val gridScroll = ScrollView(c).apply { addView(grid); isFillViewport = true }
    private val dragLayer = DragLayer(c, state)
    /** THE COMPANION'S CONTROLLER KEYBOARD (Chat's, reused as it is) for the search box: A on the strip's Search (Bags.lua BAR) */
    // no "(X) Quick chat" key (Chat's swap = false: Space takes its width); its Send key says Search (Chat's chat-s3 87fb90b4)
    // its VOICE page too (the user's pick 2026-11-16: X on the strip's Search, Bags.lua bags-voice1): the words replace the search, and the
    // grid dims as they come
    private val kb = ChatKeyboard(c, swap = false, voice = true).apply { visibility = View.GONE; sendWord = "Search" }
    private val ctlLayer = CtlLayer(c, state, grid, gridScroll, bar, { wideLeft.toFloat() }) { search }

    /**
     * THE 16:9 LAYOUT (single screen mode's DS menu, the 1536 pass 1: SingleMenu.WIDE; the user: "I want it to be its own experience
     * that feels like it was made for the top screen"): laid across the top screen's stage, the room keeps its bottom-screen page on the
     * LEFT ([wideLeft] px wide: the bag bar, the search, the grid of 10 - the add-on's D-pad walks the same 10) and the RIGHT is the
     * tooltip's own column: the item, its actions and its compare stand there, level with the cursor's row, never over the grid.
     * 0 = the bottom screen's page (the grid the room's whole width, the tooltip beside the cursor)
     */
    var wideLeft: Int = 0
        set(v) {
            if (field == v) return
            field = v
            if (podPage <= 0) column.layoutParams = FrameLayout.LayoutParams(if (v > 0) v else ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            requestLayout(); invalidate(); ctlLayer.invalidate()
        }

    /**
     * THE BAGS POD (single screen mode, rollout step 3; the user's R4 "A": "a grid pod bottom right, with the tooltip beside it"): the
     * room laid in its pod's content box ([SinglePod.content]: the tooltip's column on the LEFT, the page [podPage] px wide on the RIGHT
     * - the bag bar and search made small, the grid of 10 (the add-on's D-pad walks the same 10) - no ink, no ground and no header of
     * its own (the pod's frame draws the glass, the title and the hint line). 0 = the room as ever (two screens never set it)
     */
    var podPage: Int = 0
        set(v) {
            if (field == v) return
            field = v
            state.podPage = v.toFloat()
            column.layoutParams = FrameLayout.LayoutParams(if (v > 0) v else if (wideLeft > 0) wideLeft else ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, if (v > 0) android.view.Gravity.END else android.view.Gravity.START)
            head.visibility = if (v > 0) View.GONE else View.VISIBLE
            headRule.visibility = head.visibility
            (bar.parent as? View)?.let { top ->
                top.setPadding(0, if (v > 0) 4 else 8, if (v > 0) 8 else 24, if (v > 0) 4 else 8)
                bar.layoutParams = lp(ViewGroup.LayoutParams.WRAP_CONTENT, if (v > 0) POD_BAR_H else 112)
                search.layoutParams = lp(0, if (v > 0) POD_SEARCH_H else 80, 1f)
            }
            background?.alpha = if (v > 0) 0 else 255
            requestLayout(); invalidate(); layoutAll()
        }
    /** the pod's head changed (the slots' count): the frame draws it again */
    var onPodHead: (() -> Unit)? = null
    private var podHeadNow: SinglePod.Head? = null
    /** the pod frame's title row: Bags and the slots in use of all (no tab chips: the room has no tabs) */
    fun podHead(): SinglePod.Head {
        val total = state.bags.sumOf { it.slots }
        val free = state.bags.sumOf { it.free ?: 0 }
        return SinglePod.Head("Bags", if (total > 0) "${total - free} / $total" else null)
    }

    // the room's ground (beautify 8.4, the user 2026-11-17: "I do really like having the background image there"): the kit's rock
    private val groundBox = RectF()
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (podPage > 0) {
            // the pod: nothing of its own under the page (the frame's glass), the tooltip's column the game's own
            val hd = podHead(); if (hd != podHeadNow) { podHeadNow = hd; onPodHead?.invoke() }
            return
        }
        groundBox.set(0f, 0f, width.toFloat(), height.toFloat()); RoomGround.bags(c, groundBox)
        // the 16:9 layout: the tooltip's column a pane of its own, a rule between it and the page
        if (wideLeft > 0) {
            groundBox.set(wideLeft + 14f, 14f, width - 14f, height - 14f)
            UiKit.pane(c, groundBox, right = true, light = 0.55f)
        }
    }

    init {
        ThemeLive.bg(this, Tok.INK)
        setWillNotDraw(false)
        state.predict.log = { android.util.Log.i("WCBAGS", it) }     // bags-cur1: one line per cursor mismatch (guess against game)
        column.orientation = LinearLayout.VERTICAL
        super.addView(column, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // over the room: what the controller shows (menu, dialogs, the bind sheet, the button hints)
        super.addView(ctlLayer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // the search keyboard, along the room's bottom (it measures itself)
        super.addView(kb, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM))
        // on top of everything: the item under the finger while it is dragged
        super.addView(dragLayer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        kb.text = { search.text?.toString() ?: "" }
        kb.onText = { t -> search.setText(t); search.setSelection(t.length) }
        kb.onSend = { closeKeyboard(true) }
        kb.onClose = { closeKeyboard(true) }
        // feat/text-input: a finger on the box places the caret; the strip's best picks are the bags' own item names
        kb.bindEdit(search)
        kb.phrases = { state.items.values.map { it.optString("name") }.filter { it.isNotBlank() }.distinct() }
        kb.spaceAfterPick = false
        addView(head, lp(ViewGroup.LayoutParams.MATCH_PARENT, 92))
        addView(headRule, lp(ViewGroup.LayoutParams.MATCH_PARENT, 1))

        // the game's own magnifier, inside the box (an overlay View sized MATCH_PARENT in a
        // wrap-content row stretched the row and squeezed the grid to zero height -- measured)
        Icons.ui("ui-searchbox-icon")?.let { b ->
            val d = android.graphics.drawable.BitmapDrawable(resources, b).apply { setBounds(0, 0, 36, 36) }
            search.setCompoundDrawables(d, null, null, null)
            search.compoundDrawablePadding = 16
        }
        val top = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, 8, 24, 8)
        }
        top.addView(bar, lp(ViewGroup.LayoutParams.WRAP_CONTENT, 112))
        top.addView(search, lp(0, 80, 1f))
        addView(top, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(rule(Theme.bronzeDim, c), lp(ViewGroup.LayoutParams.MATCH_PARENT, 1))

        // v3 (the user 2026-09-30): no right panel, the grid takes the room's width; the tooltip and its actions ride over
        // the room in the CtlLayer, and move with a scrolled slot
        gridScroll.setOnScrollChangeListener { _, _, _, _, _ -> ctlLayer.invalidate() }
        addView(gridScroll, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { state.query = s.toString().trim().lowercase(); grid.invalidate() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
        })
        state.onChange = { layoutAll() }
        state.onSlotTap = { bag, slot -> touchSlot(bag, slot) }
        state.onCard = { col -> cardPress(col) }
        state.onEquipSlot = { id -> equipTap(id) }
        state.onShutTap = { id -> GameInput.tap(context, state.pad, "bmvq", 27) && GameInput.tap(context, state.pad, "bmvq", id) }
        // bags-de1: a finger on the strip's Disenchant icon: bmvq 27, then its column (Bags.lua DE.TAP_COL): the grid opens, no game action
        state.onDeTap = { GameInput.tap(context, state.pad, "bmvq", 27) &&
            GameInput.tap(context, state.pad, "bmvq", state.de?.optInt("col", DE_TAP_COL) ?: DE_TAP_COL) }
        // bags-trash1: a finger on the strip's trash can: bmvq 27, then BAR.TRASH_COL (destroy mode on / off; no game action)
        state.onTrashTap = { GameInput.tap(context, state.pad, "bmvq", 27) && GameInput.tap(context, state.pad, "bmvq", TRASH_COL) }
        state.onDragMove = { x, y -> dragMove(x, y) }
        state.onDragEnd = { x, y -> dragEnd(x, y) }
    }

    /** everything built in init goes into the column; only the drag layer sits on top of it */
    private fun addView(v: View, p: LinearLayout.LayoutParams) = column.addView(v, p)

    // ------------------------------------------------------------------ drag & drop
    // USER RULINGS 2026-09-28: bag slot -> bag slot (the worn-slot drags went with the character page, 2026-09-30).
    // A long press lifts the item; letting go over a target sends the addon ONE no-action "pick"
    // tap and then the action tap (the lock, amended for drags). The addon moves the item in one
    // handler on the second tap, so nothing is left on the game's cursor if a tap goes astray.

    private fun dragMove(rx: Float, ry: Float) {
        val d = state.drag ?: return
        d.x = rx; d.y = ry
        val (hb, hs) = grid.hitRaw(rx, ry) ?: (-1 to -1)
        state.hoverBag = hb; state.hoverSlot = hs
        // bags-trash1: over the strip's trash can (the add-on has it): the can opens, the item shrinks into it (DragLayer)
        val can = trashRaw()
        state.trashAt = can
        val over = can != null && BagsTrash.over(can, rx, ry)
        if (over != (state.overTrashAt >= 0L)) {
            state.overTrashAt = if (over) android.os.SystemClock.uptimeMillis() else -1L
            bar.invalidate()
        }
        dragLayer.invalidate(); grid.invalidate()
    }

    /** bags-trash1: the strip's trash can on the screen (drags speak screen coordinates); null = an add-on without it */
    private fun trashRaw(): RectF? {
        if (!state.trashKnown) return null
        val r = bar.trashRect().takeIf { !it.isEmpty } ?: return null
        val at = IntArray(2); bar.getLocationOnScreen(at)
        return RectF(r.left + at[0], r.top + at[1], r.right + at[0], r.bottom + at[1])
    }

    /**
     * bags-trash1: an item let go over the trash can: the cursor onto its slot (36 + its bmv cell: no game action), then bmvq 27 +
     * BAR.TRASH_ITEM_COL = the add-on's confirm for the cursor's item (the game's dialog: Yes = the one delete). A lost cursor move is
     * refused there.
     */
    private fun trashDrop(bag: Int, slot: Int) {
        val cells = BagsMoveRoute.cells(state.pad, bag, slot) ?: return
        GameInput.taps(context, state.pad, listOf("bmvq" to 36) + cells + listOf("bmvq" to 27, "bmvq" to TRASH_ITEM_COL))
    }

    private fun dragEnd(rx: Float, ry: Float) {
        val d = state.drag ?: return
        dragMove(rx, ry)
        if (state.overTrashAt >= 0L) {
            trashDrop(d.fromBag, d.fromSlot)
            state.endDrag()
            dragLayer.invalidate(); layoutAll()
            return
        }
        val pad = state.pad
        // bags-onerow1: the pick and the drop, each with its bag's name tap, in ONE spaced batch (all or nothing)
        if (state.hoverBag >= 0 && state.canDropBag(state.hoverBag, state.hoverSlot))
            BagsMoveRoute.drag(pad, d.fromBag, d.fromSlot, state.hoverBag, state.hoverSlot)
                ?.let { GameInput.taps(context, pad, it, BagsMoveRoute.GAP_MS) }
        state.endDrag()
        dragLayer.invalidate(); layoutAll()
    }

    /** the lifted item, drawn under the finger */
    private class DragLayer(c: Context, private val st: State) : View(c) {
        private val p = Paints()
        private val at = IntArray(2)
        override fun onDraw(cv: Canvas) {
            val d = st.drag ?: return
            UiKit.asNumber(p.count, shadow = false)          // the count has its own black edge
            getLocationOnScreen(at)
            val s0 = 116f
            val x = d.x - at[0]; val y = d.y - at[1]
            // above the finger, so the finger does not hide what is being carried
            var cx = x; var cy = y - s0 / 2 - 30f
            // bags-trash1 (the binds' can, feat/binds-castbar: "shrink the held icon over the trash can"): over the can the item
            // shrinks and settles into its open mouth, the can whole under it
            val over = if (st.overTrashAt >= 0L) android.os.SystemClock.uptimeMillis() - st.overTrashAt else null
            val s = s0 * BagsTrash.liftScale(over)
            val can = st.trashAt
            if (over != null && can != null) {
                val local = RectF(can.left - at[0], can.top - at[1], can.right - at[0], can.bottom - at[1])
                val (mx, my) = BagsTrash.mouth(local, s)
                val k = BagsTrash.settle(over)
                cx += (mx - cx) * k; cy += (my - cy) * k
                if (k < 1f) postInvalidateOnAnimation()
            }
            drawSlot(cv, RectF(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2), d.item, p)
        }
    }

    // ------------------------------------------------------------------ what the controller shows
    // UI Art's BUILD SPEC part 2 (wow-companion-design/dialogs/SPEC.md), from the user's picks of
    // 2026-09-28 17:05: the Y menu by the slot, destroy and split as the game's dialog, the bind
    // sheet sliding down from the top, and the controller's words along the bottom. All of it is
    // drawn from bags.ctl; the addon holds the controller, so nothing here sends anything.

    private class CtlLayer(c: Context, private val st: State, private val grid: Grid, private val scroll: View,
                           private val bar: BagBar, private val wideLeft: () -> Float, private val searchBox: () -> View) : View(c) {
        private val at = IntArray(2); private val gat = IntArray(2); private val sat = IntArray(2)
        private val warm = BagsCursor.WarmFade()           // the quarter second before the FIRST tooltip only (d)

        companion object {
            fun word(s: String) = s.lowercase().replaceFirstChar { it.uppercase() }
            const val USE = -1           // a finger's Use / Equip: the slot's own secure cell (the game's right-click)
            const val MOVE = -2          // a finger's Move: the cursor to the shown slot, then A
            const val MORE = -3          // a finger's More: the cursor to the shown slot, then Y
            const val EQUIP = -4         // a finger's Equip on a BAG: the cursor to the shown slot, then bmvq 22 (= X: into the hand)
            const val EQUIP_OFF = -5     // the same cell, faint (a fight): nothing
            const val OFF = -8           // bags-open1: an action the game would refuse (a Locked box): its word, faint, nothing
            /** a cell drawn faint, with no touch and no press */
            fun faintKind(w: Int) = w == EQUIP_OFF || w == OFF
            const val KIT_CANCEL = -6    // "Choose an item": Cancel (binv 19: the game's /stopspelltarget)
            const val KIT_STOP_COL = 19
            const val KIT_ROW = -100     // "Choose an item": row i = KIT_ROW - i (its item's secure cell)
            const val COMPARE_TAP = -7   // bags-act1: the menu's Compare row: bmvq 27, then column 8 (Bags.lua ACT.COMPARE_COL)
            const val COMPARE_COL = 8
            const val LINK_TAP = -9      // issue 712: the menu's Link in Chat row: bmvq 27, then column 13 (Bags.lua ACT.LINK_COL)
            const val LINK_COL = 13
            const val COMPARE_STEP = 120f // bags-act1: one D-pad press on the compare sheet (about four lines)
            const val DPICK_ROW = -1000  // bags-act1: the Destroy picker's row i = DPICK_ROW - i (36 + its bmv cell; again = A)
            const val GEAR_PICK = -5000  // bags-gear1: the target row's worn slot n = GEAR_PICK - n (bmvq 26, then column n - 1)
            const val DE_TILE = -3000    // bags-de1: the Disenchant grid's tile i = DE_TILE - i (the cursor's tile again = A)
            // bags-de3 (the user, 2026-12-07: "I think I liked the disenchanting thing to be its old size"): the full-screen grid again,
            // as wide as Bags' own (Grid.COLS), 10 to a row (Bags.lua DE.COLS walks the same)
            const val DE_COLS = 10
            const val DE_GAP = 10f
            const val WIDE_TIP_MAX = 680f  // the 16:9 layout: the tooltip's width at most in its own column
            const val WIDE_TIP_MIN = 260f  // the 16:9 layout: a column narrower than this puts the tooltip beside the cursor instead
            /** the Y menu's rows: the add-on's names -> their words, and a finger's tap (bmvq 19 / 20 / 21; Compare by its prefix) */
            val MENU_WORDS = linkedMapOf("split" to "Split Stack", "bind" to "Bind to a Button", "compare" to "Compare",
                "link" to "Link in Chat", "destroy" to "Destroy")
            val MENU_TAP = mapOf("split" to 19, "bind" to 20, "compare" to COMPARE_TAP, "link" to LINK_TAP, "destroy" to 21)
            const val PRESS_MIN_MS = 160L                       // a press stays visibly in at least this long (Interact's recipe)
            const val HOLD_REDRAW_MS = 50L                      // bags-tip1: a held card draws again this often until its hold ends
            val PRESS_KEYS = setOf("PAD1", "PAD2", "PAD3", "PAD4")
        }

        // bags-de2: the grid waiting behind the loot pop-up (full bags: Bags.lua's lootwait) draws as "bulk" too (inert: [bulk]'s live)
        private fun mode(): String? = if (st.ctlOn) st.ctl?.optString("mode") else if (st.deWaiting()) "bulk" else null
        private fun curItem(): JSONObject? = st.ctlCur()?.let { st.items[st.key(it.first, it.second)] }
        /** the slot the tooltip is about: the controller's cursor, or by touch alone the selected slot */
        private fun shownSlot(): Pair<Int, Int>? = st.ctlCur() ?: if (st.selBag >= 0) st.selBag to st.selSlot else null
        private fun iconOf(it: JSONObject?) = Icons.getOrUnknown(it?.let { o -> if (o.has("icon")) o.optInt("icon") else null })
        private fun colourOf(it: JSONObject?) = it?.let { o -> if (o.has("quality")) Theme.quality(o.optInt("quality")) else null } ?: Color.WHITE

        // what a finger can press here, as drawn last: (rect, what). what = a bmvq col (31 A, 33 B, 34 / 35 left / right,
        // 19-21 the menu's rows, 39 drop what is held) or USE / MOVE / MORE (the tooltip's cells)
        private val hits = ArrayList<Pair<RectF, Int>>()
        // where this layer takes a finger (the action plates, the menu); elsewhere the room below gets it
        private val zones = ArrayList<RectF>()
        private var useAt: Pair<Int, Int>? = null           // the slot the drawn Use cell is about

        // ---- PRESS FEEDBACK (the user after b100: "Popups working, all other context buttons should have similar feedback";
        // Interact's recipe): a touched button stays pushed in (the kit's press) at least PRESS_MIN_MS; the controller's A / B / X / Y push
        // in the button drawn for that key AT ONCE (padKey, from Home's reader), while Bags holds the controller
        private val held = HashSet<String>()
        private val downUntil = HashMap<String, Long>()
        private fun clock() = android.os.SystemClock.uptimeMillis()
        fun padKey(k: String, down: Boolean) {
            if (k !in PRESS_KEYS) return
            if (down) {
                // the controller is Bags' (or about to be: the hold was asked a moment ago and its document is on its way, b116)
                if (!st.ctlOn && !st.holdAsked()) return
                held += k; downUntil[k] = clock() + PRESS_MIN_MS
            } else if (!held.remove(k)) return
            invalidate(); postInvalidateDelayed(PRESS_MIN_MS + 10L)
        }
        private fun linger(k: String?) {
            if (k == null) return
            downUntil[k] = clock() + PRESS_MIN_MS
            invalidate(); postInvalidateDelayed(PRESS_MIN_MS + 10L)
        }
        private fun isDown(k: String?) = k != null && (k in held || (downUntil[k] ?: 0L) > clock())
        /** a press is showing now (the tooltip's fade-in must not hide it: the plate goes to full at once) */
        private fun anyDown() = pressX >= 0f || held.isNotEmpty() || downUntil.values.any { it > clock() }
        /** the controller key a drawn button stands for (its glyph) */
        private fun keyOf(what: Int): String? = when (what) {
            MOVE, 31 -> "PAD1"; USE, EQUIP -> "PAD3"; MORE, 32 -> "PAD4"; 33, 39 -> "PAD2"; else -> null
        }
        /** which cell is down: the one under the finger, else the one whose key is pressed / still lingering */
        private fun downIn(cells: List<RectF>, keys: List<String?>): Int {
            val f = pressedIn(cells)
            return if (f >= 0) f else keys.indexOfFirst { k -> isDown(k) }
        }
        private val pPlate = Paint().apply { color = Color.argb(250, 6, 6, 10) }
        /** the plate's cell [i] pushed in (UiKit.pressed over the kit's own down cell, inside that cell only: tooltipActions does not push) */
        private fun pushCell(c: Canvas, box: RectF, acts: List<Pair<String?, String>>, cells: List<RectF>, i: Int) {
            if (i !in cells.indices) return
            val r = cells[i]
            c.save(); c.clipRect(r)
            c.drawRect(r, pPlate)
            UiKit.pressed(c, r, true) { UiKit.tooltipActions(c, box, acts, 255, i) }
            c.restore()
        }
        /** one of the game's red buttons, DOWN while touched / pressed (the kit pushes a DOWN button in itself) */
        private fun button(c: Canvas, r: RectF, label: String, glyph: String, key: String) {
            val down = pressedIn(listOf(r)) == 0 || isDown(key)
            UiKit.button(c, r, label, glyph, if (down) UiKit.Button.DOWN else UiKit.Button.UP)
        }
        private var owning = false
        private var pressX = -1f; private var pressY = -1f
        private var tapAt = 0L

        /** a dialog's cover takes every touch; the plates and the menu take those inside them; their cells answer */
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val m = mode()
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                // bags-bindbox1: "bindbox" = the Spellbook's Bind box over everything (SpellsOverlay takes the touches)
                // bags-de1: the Disenchant grid ("bulk") covers the room: it takes every touch
                val blocking = m == "destroy" || m == "split" || m == "target" || m == "dpick" || m == "compare" || m == "bulk"
                owning = blocking || zones.any { it.contains(e.x, e.y) }
                if (owning) { pressX = e.x; pressY = e.y; invalidate() }
            }
            if (!owning) return false
            // bags-de1: a finger dragged up / down over the Disenchant grid scrolls its rows (no game action; the add-on's cursor stays)
            if (m == "bulk" && deScroll(e)) return true
            val inCut = cut?.contains(pressX, pressY) == true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (inCut) dragY = e.y
                MotionEvent.ACTION_MOVE -> if (dragY >= 0f) {
                    scrolled = (scrolled + dragY - e.y).coerceIn(0f, cutMax); dragY = e.y; invalidate()
                }
                MotionEvent.ACTION_UP -> {
                    if (dragY >= 0f) { dragY = -1f; owning = false; pressX = -1f; pressY = -1f; invalidate(); return true }
                    val now = android.os.SystemClock.uptimeMillis()
                    val hit = hits.firstOrNull { it.first.contains(e.x, e.y) && it.first.contains(pressX, pressY) }
                    if (hit != null && now - tapAt > 400) { tapAt = now; act(hit.second) }
                    owning = false; pressX = -1f; pressY = -1f; invalidate()
                }
                MotionEvent.ACTION_CANCEL -> { dragY = -1f; owning = false; pressX = -1f; pressY = -1f; invalidate() }
            }
            return true
        }

        /** one touch = one press for the addon (Move / More on the slot the tooltip shows), or Use = the game's right-click */
        private fun act(what: Int) {
            linger(keyOf(what))
            when (what) {
                USE -> useAt?.let { (bag, slot) -> GameInput.tap(context, st.pad, "bag$bag", slot - 1) }
                MOVE -> st.onCard(31)                        // the cursor goes to the shown slot first (BagsView.cardPress)
                MORE -> st.onCard(32)
                EQUIP -> st.onCard(22)
                EQUIP_OFF, OFF -> {}
                KIT_CANCEL -> GameInput.tap(context, st.pad, "binv", KIT_STOP_COL)
                // bags-act1: the menu's Compare row (bmvq 27, then column 8: Bags.lua's prefix, no game action)
                COMPARE_TAP -> if (GameInput.tap(context, st.pad, "bmvq", 27)) GameInput.tap(context, st.pad, "bmvq", COMPARE_COL)
                // issue 712: the menu's Link in Chat row (bmvq 27, then column 13: Bags.lua's prefix, no game action)
                LINK_TAP -> if (GameInput.tap(context, st.pad, "bmvq", 27)) GameInput.tap(context, st.pad, "bmvq", LINK_COL)
                // bags-gear1: a finger on another worn slot of the target row: that slot highlighted (bmvq 26, then its column)
                else -> if (what <= GEAR_PICK) {
                    val inv = GEAR_PICK - what
                    if (inv in 1..19 && GameInput.tap(context, st.pad, "bmvq", 26)) GameInput.tap(context, st.pad, "bmvq", inv - 1)
                } else if (what <= DE_TILE) {
                    // bags-de1: a tile of the Disenchant grid: the cursor's own tile = A; another = the cursor there (36 + its bmv cell)
                    val b = st.ctl?.optJSONObject("bulk") ?: return
                    val i = DE_TILE - what
                    val e = b.optJSONArray("list")?.optJSONObject(i) ?: return
                    if (b.optInt("sel", 0) - 1 == i) GameInput.tap(context, st.pad, "bmvq", 31)
                    else BagsMoveRoute.cells(st.pad, e.optInt("b", -1), e.optInt("s", 0))
                        ?.let { cells -> GameInput.taps(context, st.pad, listOf("bmvq" to 36) + cells) }
                } else if (what <= DPICK_ROW) {
                    // bags-act1: a Destroy picker row: the gold row there (36 + its bmv cell, no game action); the gold row again = A
                    val i = DPICK_ROW - what
                    val pick = st.ctl?.optJSONObject("dpick") ?: return
                    val e = pick.optJSONArray("list")?.optJSONObject(i) ?: return
                    if (pick.optInt("sel", 1) - 1 == i) GameInput.tap(context, st.pad, "bmvq", 31)
                    else {
                        val bag = e.optInt("bag", -1); val slot = e.optInt("slot", 0)
                        val cells = if (bag >= 0 && slot >= 1) BagsMoveRoute.cells(st.pad, bag, slot) else null    // bags-onerow1
                        if (cells != null) GameInput.taps(context, st.pad, listOf("bmvq" to 36) + cells)
                    }
                } else if (what <= KIT_ROW) {
                    // a finger on a row of "Choose an item": that item, at once (its secure cell: the pick's target)
                    val e = st.ctl?.optJSONObject("target")?.optJSONArray("list")?.optJSONObject(KIT_ROW - what) ?: return
                    if (!e.optBoolean("ok")) return
                    // (issue #126, 2026-11-11) bag gear through its own /use cell (binv 20..39), never the bag cell that equips it
                    KitTarget.ofRow(e)?.let { (row, col) -> GameInput.tap(context, st.pad, row, col) }
                } else GameInput.tap(context, st.pad, "bmvq", what)
            }
        }

        /** the index of the cell under the finger while it is down (the plate's pressed look) */
        private fun pressedIn(cells: List<RectF>) = if (pressX < 0f) -1 else cells.indexOfFirst { it.contains(pressX, pressY) }

        override fun onDraw(c: Canvas) {
            hits.clear(); zones.clear(); useAt = null
            deGeom.win.setEmpty(); deGeom.loot.setEmpty(); deGeom.cur.setEmpty(); deGeom.tip.setEmpty(); deGeom.cards = 0; deGeom.cmp.setEmpty()
            deGeom.aLabel = ""; deGeom.live = false
            val m = mode()
            // bags-open1: the loot window's tooltip is the one shown. bags-de2 (the user, 2026-12-06: full bags: "The grid stays put behind the
            // Make Space pop-up, with no swap to the normal Bags grid"): the Disenchant grid still draws under it, inert
            if (st.lootOver && m != "bulk") { cut = null; stickWanted(false); return }
            val now = android.os.SystemClock.uptimeMillis()
            getLocationOnScreen(at); grid.getLocationOnScreen(gat); scroll.getLocationOnScreen(sat)
            val gx = (gat[0] - at[0]).toFloat(); val gy = (gat[1] - at[1]).toFloat()
            // the tooltip's room: the grid's visible part
            val top = (sat[1] - at[1]).toFloat() + 8f
            val bottom = (sat[1] - at[1] + scroll.height).toFloat() - 8f
            val screen = RectF(0f, 0f, width.toFloat(), height.toFloat())
            when (m) {
                null, "grid" -> {
                    if (st.trashOn) trashBanner(c, screen)
                    if (st.onBar) barCursor(c)
                    else if (st.ctlPick() != null) hand(c, gx, gy, top, bottom) else tooltip(c, gx, gy, top, bottom)
                    carried(c, gx, gy)
                }
                "menu" -> menu(c, gx, gy, top, bottom)
                // bags-gear1: a piece of gear's target row (Bags.lua EQ's gear kind); a bag's is the bag bar's
                "equip", "equipping", "bindask" -> if (st.ctlEq()?.optBoolean("gear") == true) gearRow(c, m ?: "", gx, gy, top, bottom)
                    else equip(c, m ?: "")
                "barmenu" -> barMenu(c)
                "destroy" -> destroy(c, screen)
                "dpick" -> dpick(c, screen)
                "compare" -> compare(c, screen)
                "split" -> split(c, screen)
                "target" -> target(c, screen)
                "bulk" -> bulk(c, screen)                          // bags-de1: the Disenchant grid
                // bags-bindbox1: "bindbox" draws nothing here: the Spellbook's Bind box (SpellsOverlay) lies over the room
            }
        }

        /**
         * bags-trash1: DESTROY MODE's band along the room's foot: the lit can, "Destroy mode", A Destroy and B Done (a finger on Done =
         * B: out of the mode, not out of the room). The cursor's item shows A Destroy in its own tooltip too.
         */
        private val pBand = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(235, 70, 12, 8) }
        private fun trashBanner(c: Canvas, screen: RectF) {
            val h = 88f
            val r = RectF(24f, screen.bottom - h - 16f, (if (wideLeft() > 0f) wideLeft() else screen.right) - 24f, screen.bottom - 16f)
            c.drawRoundRect(r, 18f, 18f, pBand)
            UiKit.module(c, r)
            BagsTrash.draw(c, RectF(r.left + 10f, r.top + 8f, r.left + 10f + (h - 16f), r.bottom - 8f), hot = true)
            val tp = UiKit.bodyPaint(32f, Color.WHITE)
            c.drawText(Tr.t("Destroy mode"), r.left + h + 14f, r.centerY() + 11f, tp)
            // bags-trash2: Y = the Suggested list; the add-on's "dpick-none" (nothing to suggest) said beside the title
            if (st.ctl?.optString("note") == "dpick-none") {
                val np = UiKit.bodyPaint(26f, Theme.textDim)
                c.drawText(Tr.t("Nothing suggested"), r.left + h + 14f + tp.measureText(Tr.t("Destroy mode")) + 24f, r.centerY() + 9f, np)
            }
            val xb = UiKit.hints(c, r.right - 16f, r.centerY(), UiKit.backGlyph() to "Done")
            val xy = UiKit.hints(c, xb - 24f, r.centerY(), "rev_y" to "Suggested")
            UiKit.hints(c, xy - 24f, r.centerY(), "rev_a" to "Destroy")
            zones.add(RectF(r))
            hits.add(RectF(xb - 12f, r.top, r.right, r.bottom) to 33)               // Done = B: out of the mode
            hits.add(RectF(xy - 12f, r.top, xb - 12f, r.bottom) to 32)               // Suggested = Y: the list
        }

        /** the slot's square in this layer's coordinates (null = scrolled out of sight) */
        private fun slotBox(bag: Int, slot: Int, gx: Float, gy: Float): RectF? =
            grid.tileRect(bag, slot)?.let { t -> RectF(t.left + gx, t.top + gy, t.right + gx, t.bottom + gy) }

        /**
         * WHERE THE TOOLTIP GOES: BY THE CURSOR (the user, 2026-10-09: "tooltip should stay by the cursor when looking at items in the
         * bag"; it was on the other half of the room, SHEET_bags_v3): beside the cursor's tile, on the side with room (right first;
         * feat/disenchant-rework: down and right of it by TipPlace's offset, the neighbours left clear),
         * two thirds of a half wide, level with the cursor's row; the compare ("Currently Equipped") beyond it on the same side when it
         * fits, else on the cursor's other side. The compare is [cmpScale] of the item's width (the game's smaller compare
         * tooltip, [UiKit.COMPARE_SCALE]). Returns (x, width, compare x).
         */
        private fun place(cur: RectF, cmpScale: Float = 1f, tip: Boolean = true): Triple<Float, Float, Float> {
            // the 16:9 layout: the tooltip's own column right of the grid's page, the compare beside it there
            // (the 1549 crash: a column too narrow for its own tooltip column gave a negative width: then beside the cursor instead)
            // THE BAGS POD (R4 "A"): the tooltip in its own column LEFT of the page, against it; the compare further left
            if (st.pod) {
                val right = width - st.podPage - SinglePod.GAP
                val tw = maxOf(1f, minOf(WIDE_TIP_MAX, (right - 8f) / (1f + cmpScale)))
                val x = maxOf(0f, right - tw)
                return Triple(x, tw, maxOf(0f, x - 8f - tw * cmpScale))
            }
            val wl = wideLeft()
            if (wl > 0f) {
                val x0 = wl + 30f
                val room = width - 24f - x0
                val tw = minOf(WIDE_TIP_MAX, (room - 12f) / (1f + cmpScale))
                if (tw >= WIDE_TIP_MIN) return Triple(x0, tw, x0 + tw + 12f)
            }
            val half = width / 2f
            val tw = maxOf(1f, (half - 30f) * 0.9f)
            val cw = tw * cmpScale
            val gap = 18f
            // feat/disenchant-rework (the user, 2026-12-06: "in general the tooltips should be offset like this so they aren't covering the
            // super nearby stuff"): a TOOLTIP stands down and right of its tile (TipPlace); the Y menu and the hand ([tip] false) as before
            val onRight: Boolean; val x: Float
            if (tip) {
                val p = TipPlace.x(cur, tw, 16f, width - 16f, gap); x = p.first; onRight = p.second
            } else {
                val right = cur.right + gap; val left = cur.left - gap - tw
                onRight = right + tw <= width - 16f || left < 16f
                x = (if (onRight) right else left).coerceIn(16f, maxOf(16f, width - tw - 16f))
            }
            val cmpX = if (onRight) { if (x + tw + 6f + cw <= width - 16f) x + tw + 6f else cur.left - gap - cw }
                       else { if (x - 6f - cw >= 16f) x - 6f - cw else cur.right + gap }
            return Triple(x, tw, cmpX.coerceIn(16f, maxOf(16f, width - cw - 16f)))
        }

        /**
         * bags-act1: WHAT THE ITEM WOULD REPLACE, as cards (BagsCompare.cards: the game's compare, the app's own count where the game gave
         * none, an empty slot's all gains, a two-hander against both hands). Kept while the same tooltip, item and worn gear are drawn.
         */
        private var cardsKey: Triple<Any?, Any?, Any?>? = null
        private var cardsVal = JSONArray()
        private var hoverVal: List<UiKit.TipLine> = emptyList()
        private fun cardsOf(tip: JSONObject?, row: JSONObject?): JSONArray {
            val k = Triple(tip, row, st.equippedDoc)
            if (k == cardsKey) return cardsVal
            cardsKey = k
            cardsVal = BagsCompare.cards(tip, row, st.equipped, st.equippedDoc?.optBoolean("dw") == true,
                BagsCompare.Words(empty = Tr.t("Empty"), changes = Tr.t("Stat changes")))
            hoverVal = TipStack.lines(JSONArray(BagsCompare.hover(cardsVal)), false)
            return cardsVal
        }
        /** bags-nocmp1: the hover card's stat changes (BagsCompare.hover), the lines that go at the foot of the item's own tooltip */
        private fun changesOf(tip: JSONObject?, row: JSONObject?): List<UiKit.TipLine> { cardsOf(tip, row); return hoverVal }
        /** one card as the kit draws it: its first line the name; "Currently Equipped" over a worn piece, nothing over an empty slot */
        private data class Eq(val name: String, val colour: Int, val lines: List<UiKit.TipLine>, val head: String?)
        private fun eqCards(cmp: JSONArray?): List<Eq> = if (cmp == null) emptyList() else (0 until cmp.length()).mapNotNull { n ->
            val e = cmp.optJSONObject(n) ?: return@mapNotNull null
            val el = e.optJSONArray("lines") ?: return@mapNotNull null
            val head = el.optJSONObject(0) ?: return@mapNotNull null
            Eq(TipStack.strip(head.optString("t")), TipStack.colour(head.optString("c").takeIf { s -> s.isNotEmpty() }, Color.WHITE),
                TipStack.lines(el, true), if (e.optBoolean("empty")) null else "Currently Equipped")
        }

        /** an addon without Interact's WC.tipOf: the item's own name and type, so the tooltip is never empty */
        private fun fallbackTip(key: String, it: JSONObject): JSONObject {
            val lines = JSONArray().put(JSONObject().put("t", it.optString("name")))
            val sub = listOf(it.optString("itype"), it.optString("isub")).filter { s -> real(s) }.joinToString(" · ")
            if (sub.isNotEmpty()) lines.put(JSONObject().put("t", sub))
            val n = it.optInt("count", 1)
            if (n > 1) lines.put(JSONObject().put("t", "Stack of $n"))
            return JSONObject().put("key", key).put("lines", lines)
        }

        /** the cells under a tooltip: A Move, X the item's action (Use / Equip / ...), Y More; glyphs while Bags holds the pad */
        private fun actions(it: JSONObject, bag: Int, slot: Int): Pair<List<Pair<String?, String>>, List<Int>> {
            val glyphs = st.ctlOn
            val acts = ArrayList<Pair<String?, String>>(); val what = ArrayList<Int>()
            // bags-trash1: destroy mode: A Destroy (the cursor to the shown slot, then A: its confirm); bags-trash2: Y Suggested
            if (st.trashOn) {
                acts.add((if (glyphs) "rev_a" else null) to "Destroy"); what.add(MOVE)
                acts.add((if (glyphs) "rev_y" else null) to "Suggested"); what.add(MORE)      // bags-trash2: Y = the Suggested list
                return acts to what
            }
            val rows = st.pad?.optJSONObject("rows")
            val moves = rows?.has("bmvq") == true
            if (moves) { acts.add((if (glyphs) "rev_a" else null) to "Move"); what.add(MOVE) }
            actionOf(it, st.ctx)?.also { (word, allowed) ->
                if (st.ctx == null && isBag(it) && moves) {
                    // a BAG: Equip puts it in the hand and the cursor goes up to the bag bar (Bags.lua EQ, the user 2026-10-06), not
                    // the game's right-click (that fills only a free bag slot); faint in a fight (the game changes no equipment then)
                    acts.add((if (glyphs) "rev_x" else null) to word); what.add(if (st.combat) EQUIP_OFF else EQUIP)
                } else if (moves && SlideOut.opens(it, st.dualWield, st.combat, st.ctx)) {
                    // bags-gear1 (the user, 2026-11-16: "Choose which ring or weapon slot to replace"): gear with two places to go: the
                    // add-on's own X (bmvq 22) opens its target row; one this character can't wear (nouse): faint, nothing opens
                    acts.add((if (glyphs) "rev_x" else null) to word); what.add(if (it.optBoolean("nouse")) EQUIP_OFF else EQUIP)
                } else if (allowed && rows?.has("bag$bag") == true) {
                    acts.add((if (glyphs) "rev_x" else null) to word); what.add(USE); useAt = bag to slot
                } else if (!allowed && word == LOCKED) {
                    // bags-open1: the game says the box is Locked: its word, faint, no glyph; X is refused by the add-on, never tried
                    acts.add(null to word); what.add(OFF)
                }
            }
            if (moves) { acts.add((if (glyphs) "rev_y" else null) to "More"); what.add(MORE) }
            return acts to what
        }

        /** draw the cells under [box] at [alpha] and make them the finger's buttons */
        private fun plate(c: Canvas, box: RectF, acts: List<Pair<String?, String>>, what: List<Int>, alpha: Int): List<RectF> {
            if (acts.isEmpty()) return emptyList()
            val probe = UiKit.tooltipActions(c, box, acts, alpha = 0)           // the cells, to know which one is pressed
            val dn = downIn(probe, what.map { w -> if (faintKind(w)) null else keyOf(w) })
            // b116 ("the button push is delayed a moment"): a press during the tooltip's fade-in showed nothing until the room
            // changed; a pressed plate is at full strength at once
            val a = if (dn >= 0) 255 else alpha
            val cells = UiKit.tooltipActions(c, box, acts, a)
            if (a >= 255) pushCell(c, box, acts, cells, dn)
            if (a > 0) {
                for ((i, r) in cells.withIndex()) if (faintKind(what[i])) faint(c, r) else hits.add(r to what[i])
                zones.add(RectF(cells.first().left, cells.first().top, cells.last().right, cells.last().bottom))
            }
            return cells
        }

        /** the highlighted item's tooltip and its actions under it; gear also shows its stat changes at the tooltip's foot, always (bags-nocmp1) */
        private fun tooltip(c: Canvas, gx: Float, gy: Float, top: Float, bottom: Float) {
            // THE HOVER WAIT ONCE (d, tracking 2026-10-22): the game's quarter second before the first tooltip only; moving on shows
            // each next item at once (BagsCursor.WarmFade)
            if (!tooltipShown(c, gx, gy, top, bottom)) { warm.alpha(null, clock()); cut = null }
            stickWanted(cut != null)
        }

        // THE RIGHT STICK over a cut tooltip (the user, 2026-10-22: "Right stick"): read (PadInput), only while a cut tooltip shows; it
        // scrolls that tooltip and nothing else (never the Bags cursor); the camera held meanwhile (feat/tooltip-scroll, TipHold)
        private var stickY = 0f
        private var stickAt = 0L
        private var stickReader: PadInput? = null
        private fun stickWanted(on: Boolean) {
            // feat/tooltip-scroll (the user's pick: "contextual, hold the camera if the tooltip calls for it"): while it reads the stick for
            // a cut tooltip the camera is held (TipHold: the add-on's stick catch keeps the right stick only)
            if (on && stickReader == null) {
                stickReader = PadInput(onPad = { _, _, _, _ -> }, onStatus = { _, _ -> },
                    onStickVector = { st, _, y -> if (st == 1) { stickY = y; stickAt = clock(); invalidate() } }).also { it.start() }
                TipHold.want(this, true)
            } else if (!on && stickReader != null) { val r = stickReader; stickReader = null; r?.stop(); stickY = 0f; TipHold.want(this, false) }
        }
        override fun onVisibilityAggregated(isVisible: Boolean) {
            super.onVisibilityAggregated(isVisible)
            if (!isVisible) stickWanted(false)
        }
        override fun onDetachedFromWindow() { stickWanted(false); super.onDetachedFromWindow() }
        private fun tooltipShown(c: Canvas, gx: Float, gy: Float, top: Float, bottom: Float): Boolean {
            val (bag, slot) = shownSlot() ?: return false
            val it = st.items[st.key(bag, slot)] ?: return false
            if (st.viewClean) return false                    // the merged view: a tile is many slots, no one tooltip
            val cur = slotBox(bag, slot, gx, gy) ?: return false
            val name = it.optString("name").takeIf { s -> real(s) } ?: "Loading…"
            val q = if (it.has("quality")) it.optInt("quality") else 1
            val key = "bag $bag $slot ${it.optInt("id")}"
            // (c) the game's full tooltip when ITS key is this slot's (a late one for a slot the cursor has left is dropped).
            // bags-tip1: else this item's last full one (kept per item: a refresh never drops it), else the card shown a moment ago
            // (held, warm), and the stand-in (the item's own name and type) only when nothing ever came for it (BagsCursor.TipMemory)
            val live = st.ctl?.optJSONObject("tip")?.takeIf { st.ctlOn }
            val shown = st.tips.pick(key, it.optInt("count", 1), live, name, q, clock()) { fallbackTip(key, it) }
            if (shown.held) redrawIn(HOLD_REDRAW_MS)       // the hold ends by itself: draw again
            val (acts, what) = actions(it, bag, slot)
            // bags-trash1: a quest item's quests at the foot, each in its difficulty colour (Bags.lua qs)
            val lines = changesOf(shown.tip, it) + BagsTrash.questLines(it, st.plv, st.qtr)    // bags-trash1: a quest item's quests
            card(c, cur, shown.name, shown.quality, shown.tip, lines, acts, what, top, bottom)
            return true
        }

        /** the tooltip box cut at the room's foot this frame (its row pinned under it), and how far it scrolls: a finger drags it */
        private var cut: RectF? = null
        private var cutMax = 0f
        private var cutKey: String? = null
        private var scrolled = 0f
        private var dragY = -1f

        /**
         * THE ITEM BY THE CURSOR (the user, 2026-10-09: "tooltip should stay by the cursor"), its cells under it. GEAR: what equipping it
         * would change, at the FOOT of its own tooltip (bags-nocmp1, the user 2026-11-13: "the bag items are still showing currently
         * equipped, I dont want to see that, but I do want to see the stat changes at the bottom of that weapon if I equip it"): no
         * "Currently Equipped" card beside it any more, only the changes ([changes], BagsCompare.hover: the game's lines, the app's own
         * count where the game gave none, an empty slot's gains, a two-hander against both hands). The Compare sheet keeps the cards.
         *
         * THE ROW OF GLYPHS ALWAYS SHOWS (the user, 2026-10-22: "the tooltip on some of the gear in my bag is too big, so I can't see
         * the button glyph options"): [BagsCursor.fit] keeps the tooltip and its row inside the room. A tall one shrinks; one still too
         * tall is cut at the room's foot with its row pinned there under it, never over it, and a finger scrolls it in its box.
         */
        private fun card(c: Canvas, cur: RectF, name: String, q: Int, tip: JSONObject, changes: List<UiKit.TipLine>,
                         acts: List<Pair<String?, String>>, what: List<Int>, top: Float, bottom: Float,
                         xw: Pair<Float, Float>? = null, rowAt: Float? = null, hint: Pair<String, String>? = null): RectF? {
            val key = tip.optString("key")
            val fade = warm.alpha(key, clock())
            if (warm.animating) postInvalidateOnAnimation()
            val lines = tip.optJSONArray("lines")
            val first = lines?.optJSONObject(0)
            val body = TipStack.lines(lines, first != null && first.optString("t") == name) + changes
            // bags-de3: [hint] = UI Art's hint plate under the tooltip (the Disenchant grid's "X Compare"), no cell, room kept for it
            val plateH = if (acts.isNotEmpty()) 62f else if (hint != null) 58f else 0f
            // bags-gear2: the gear menu places the tooltip itself (SlideOut.pop: clear of the menu), else beside the cursor
            val (x, tw) = xw ?: place(cur).let { p -> p.first to p.second }
            val colour = Theme.quality(q)
            fun itemH(s: Float) = UiKit.tooltip(c, 0f, -9999f, tw, name, colour, body, alpha = 0, scale = s).height()
            // up over the bag bar only if it must; the item and its row decide
            // feat/disenchant-rework: beside the cursor its top is half a tile down (TipPlace.y); the 16:9 tooltip column and the gear
            // menu's own place ([xw]) stay level with the row; [rowAt] = the caller's own (the Disenchant grid)
            val inColumn = wideLeft() > 0f && x >= wideLeft()
            val roomTop = top - 90f; val rowY = maxOf(top, rowAt ?: if (xw == null && !inColumn) TipPlace.y(cur) else cur.top)
            val f = BagsCursor.fit(roomTop, bottom, rowY, plateH, TipCap.MAX_H) { s -> itemH(s) }   // feat/tooltip-scroll: the cap
            val s = f.scale
            // the scroll belongs to one item; a new item starts at its top
            if (key != cutKey) { cutKey = key; scrolled = 0f }
            scrolled = scrolled.coerceIn(0f, maxOf(0f, f.scrollMax))
            if (f.scrollMax > 0f && kotlin.math.abs(stickY) > BagsCursor.STICK_DEADZONE) {
                val now = clock()
                scrolled = BagsCursor.stickScroll(scrolled, f.scrollMax, stickY, (now - stickAt).coerceIn(0L, 50L))
                stickAt = now
                postInvalidateOnAnimation()                     // the stick held still sends nothing: each frame steps on
            }
            // a press on the item's OWN cells shows it at once (b116); the first tooltip waits out the game's quarter second
            val boxNow = RectF(x, f.y, x + tw, f.y + (if (f.scrollMax > 0f) f.h else itemH(s)))
            val pressed = acts.isNotEmpty() &&
                downIn(UiKit.tooltipActions(c, boxNow, acts, alpha = 0), what.map { w -> if (faintKind(w)) null else keyOf(w) }) >= 0
            val a = if (pressed) 255 else fade
            if (a <= 0) { cut = null; return null }          // the first quarter second: measured, nothing shown yet
            if (f.scrollMax > 0f) {
                c.save(); c.clipRect(x - 4f, f.y, x + tw + 4f, f.y + f.h)
                UiKit.tooltip(c, x, f.y - scrolled, tw, name, colour, body, alpha = a, scale = s)
                c.restore()
                cut = RectF(boxNow); cutMax = f.scrollMax
                zones.add(RectF(boxNow))
            } else {
                UiKit.tooltip(c, x, f.y, tw, name, colour, body, alpha = a, scale = s)
                cut = null
            }
            val cells = plate(c, boxNow, acts, what, a)
            val hinted = if (acts.isEmpty() && hint != null) UiKit.tooltipHint(c, boxNow, hint.first, hint.second, alpha = a) else null
            // feat/tooltip-scroll: the shared cut edge (the ground fading in, the right stick's glyph and the thumb) over the clipped card
            if (f.scrollMax > 0f) {
                c.save(); c.clipRect(x - 4f, f.y, x + tw + 4f, f.y + f.h)
                TipCap.marks(c, x, f.y, x + tw, f.y + f.h, scrolled, f.scrollMax, a)
                c.restore()
            }
            return RectF(boxNow).also { b ->
                cells.lastOrNull()?.let { l -> b.bottom = maxOf(b.bottom, l.bottom) }
                hinted?.let { h -> b.bottom = maxOf(b.bottom, h.bottom) }
            }
        }

        /** a cut tooltip: a small gold chevron at the edge that has more (up at the top, down over its row; bags-gear1: the kit's) */
        private fun moreMark(c: Canvas, box: RectF, up: Boolean, down: Boolean, alpha: Int) {
            val cx = box.right - 34f
            if (up) UiKit.chevron(c, cx, box.top + 18f, UiKit.Chevron.UP, alpha)
            if (down) UiKit.chevron(c, cx, box.bottom - 22f, UiKit.Chevron.DOWN, alpha)
        }

        private val bat = IntArray(2)
        private val pFaint = Paint().apply { color = Color.argb(160, 6, 6, 10) }
        /** a cell that cannot be pressed now: dimmed over the kit's plate */
        private fun faint(c: Canvas, r: RectF) = c.drawRect(r.left + 4f, r.top + 4f, r.right - 4f, r.bottom - 4f, pFaint)

        /**
         * EQUIP A BAG ON THE BAG BAR (the user's pick 2026-10-06, EQUIP_A_bagbar): the bag in the hand rides on the chosen bag slot
         * (the kit's slotFocus + carried), the game-style tooltip under the bar says what that slot would do, and its plate is
         * A Equip Here (faint where the game would refuse) / B Cancel. All of it from bags.ctl.eq (Bags.lua EQ); "equipping" = the
         * game is working, "bindask" = the game's own "bind it to you?" has A / B (Bags passes them to the game).
         */
        private fun equip(c: Canvas, m: String) {
            val eq = st.ctlEq() ?: return
            val item = st.items[st.key(eq.optInt("bag", -1), eq.optInt("slot", -1))]
            val move = eq.optBoolean("move")                  // a worn bag to another slot (its strip More): it is not in the grid
            val newName = if (move) (st.bags.firstOrNull { b -> b.id == eq.optInt("from", -1) }?.name ?: "bag")
                          else item?.optString("name")?.takeIf { s -> real(s) } ?: "bag"
            val tg = eq.optJSONArray("targets")?.optJSONObject(eq.optInt("at", 1) - 1)
            val slotId = if (m == "equip") (tg?.optInt("bag", -1) ?: -1) else eq.optInt("to", -1)
            bar.getLocationOnScreen(bat)
            val dx = (bat[0] - at[0]).toFloat(); val dy = (bat[1] - at[1]).toFloat()
            val r = bar.slotRect(slotId)?.let { b -> RectF(b.left + dx, b.top + dy, b.right + dx, b.bottom + dy) }
            val inHand = if (move) Icons.getOrUnknown(if (eq.has("icon")) eq.optInt("icon") else null) else iconOf(item)
            if (r != null) { UiKit.slotFocus(c, r); UiKit.carried(c, inHand, r) }
            val w = 540f
            val x = ((r?.left ?: 48f) - 10f).coerceIn(16f, maxOf(16f, width - w - 16f))
            val y = (r?.bottom ?: (dy + bar.height)) + 22f
            val lines = ArrayList<UiKit.TipLine>()
            var title = newName; var titleColour = colourOf(item)
            var acts: List<Pair<String?, String>> = emptyList(); var ok = false
            when {
                m == "equipping" -> lines.add(UiKit.TipLine("Equipping\u2026", Theme.dim))
                m == "bindask" -> {
                    lines.add(UiKit.TipLine("The game asks: bind it to you?"))
                    lines.add(UiKit.TipLine(Glyphs.say("%s yes, %s no (the game's own question)", "a", "b"), Theme.dim))
                }
                tg != null -> {
                    // SHORT (the user after b84: "listing the items currently in the bags is too much, remove that"): the slot as
                    // the title, then only what the player must know: a SPECIAL new bag's kind (a profession bag or quiver takes
                    // only its own kind of item), or why the game would refuse
                    ok = tg.optBoolean("ok")
                    val old = tg.optString("name").takeIf { s -> real(s) }
                    title = if (move) (if (tg.has("id")) "Swap with " + (old ?: "this bag") else "Move here")
                            else if (tg.has("id")) "Replace " + (old ?: "this bag") else "Empty bag slot"
                    titleColour = Color.WHITE
                    val kind = eq.optString("kind").takeIf { s -> real(s) }
                    if (!move && eq.optInt("fam") != 0 && kind != null) lines.add(UiKit.TipLine("$kind: holds only its own kind of items", Theme.dim))
                    when (tg.optString("why")) {
                        "too-small" -> lines.add(UiKit.TipLine("Too small for what's inside: empty it first", Theme.unusable))
                        "wrong-type" -> lines.add(UiKit.TipLine("What's inside can't go in a ${kind ?: "bag like this"}: empty it first",
                            Theme.unusable))
                        "no-room" -> lines.add(UiKit.TipLine("No room to take the $newName out of it", Theme.unusable))
                        "combat" -> lines.add(UiKit.TipLine("Not in a fight", Theme.unusable))
                        "no-slot" -> lines.add(UiKit.TipLine("This bag slot can't be used", Theme.unusable))
                    }
                    val glyphs = st.ctlOn
                    acts = listOf((if (glyphs) "rev_a" else null) to (if (move) "Move Here" else "Equip Here"),
                        (if (glyphs) UiKit.backGlyph() else null) to "Cancel")
                }
            }
            val box = UiKit.tooltip(c, x, y, w, title, titleColour, lines)
            zones.add(RectF(box))
            if (acts.isNotEmpty()) {
                val probe = UiKit.tooltipActions(c, box, acts, alpha = 0)
                val cells = UiKit.tooltipActions(c, box, acts, 255)
                pushCell(c, box, acts, cells, downIn(probe, listOf(if (ok) "PAD1" else null, "PAD2")).takeIf { i -> ok || i != 0 } ?: -1)
                if (ok) hits.add(cells[0] to 31) else faint(c, cells[0])          // A: Equip Here
                hits.add(cells[1] to 33)                                          // B: Cancel
                zones.add(RectF(cells[0].left, cells[0].top, cells[1].right, cells[1].bottom))
            }
        }

        /**
         * bags-gear1 THE TARGET ROW OF A PIECE OF GEAR (the user, 2026-11-16: "Choose which ring or weapon slot to replace"; "X opens a
         * slide-out of ARMOR (item icons) next to the item"): beside the piece's tile, its worn slots as the doll draws them (the piece
         * worn there, or the game's empty-slot art), the highlighted one carrying the piece on its corner (UiKit.carried, as the bag bar
         * does). The tooltip beside them is the piece's own with its stat changes counted against THAT slot only (SlideOut.changesFor),
         * A Equip (faint where the game refuses now) / B Back; a finger on another slot highlights it, on the highlighted one = A.
         * "equipping" = the game working; "bindask" = the game's own "bind it to you?" (Bags passes it A / B). All of it from bags.ctl.eq.
         */
        private fun gearRow(c: Canvas, m: String, gx: Float, gy: Float, top: Float, bottom: Float) {
            val eq = st.ctlEq() ?: return
            val bag = eq.optInt("bag", -1); val slot = eq.optInt("slot", -1)
            val item = st.items[st.key(bag, slot)] ?: return
            val tile = slotBox(bag, slot, gx, gy) ?: return
            val choosing = m == "equip"
            val list = ArrayList<JSONObject>()
            if (choosing) eq.optJSONArray("targets")?.let { t -> for (i in 0 until t.length()) t.optJSONObject(i)?.let { list.add(it) } }
            else eq.optInt("to", -1).takeIf { it in 1..19 }?.let { inv ->
                list.add(JSONObject(st.equipped[inv]?.toString() ?: "{}").put("inv", inv).put("ok", true))
            }
            if (list.isEmpty()) return
            val at = if (choosing) (eq.optInt("at", 1) - 1).coerceIn(0, list.size - 1) else 0
            UiKit.checkedGlow(c, tile, orHilite = true)                 // the piece the menu is for
            // bags-gear2 (the user, 2026-11-16: "The equip a one hand from a bag is really confusing because the tool tip is in front of
            // the options"; "I think it just needs its own menu pop out for an easy clear fix"): the worn slots as a small menu of their
            // own beside the piece (the room's menu look, as the bag bar's More): each row the slot's name and what is worn there (its
            // icon and name, or Empty); the tooltip beside it, never over it (SlideOut.pop). D-pad up / down (or left / right) moves,
            // A on the highlighted row equips, a finger on another row highlights it, on the highlighted one = A; B back
            val rowH = 96f
            val menuW = 440f; val menuH = 20f + list.size * rowH
            val tipW = place(tile).second
            val pop = SlideOut.pop(tile.left, tile.right, menuW, tipW, width.toFloat())
            val my = tile.top.coerceIn(top - 90f, maxOf(top - 90f, bottom - menuH))
            val menuBox = RectF(pop.menuLeft, my, pop.menuLeft + menuW, my + menuH)
            val inner = UiKit.menu(c, menuBox, solid = true)
            val rows = list.indices.map { i -> RectF(inner.left, inner.top + i * rowH, inner.right, inner.top + i * rowH + rowH - 4f) }
            val down = pressedIn(rows)
            for ((i, t) in list.withIndex()) {
                val inv = t.optInt("inv", -1)
                val rr = rows[i]
                val ok = t.optBoolean("ok", true)
                UiKit.pressed(c, rr, choosing && down == i) {
                    UiKit.menuRow(c, rr, "", i == at, enabled = ok)
                    val icon = RectF(rr.left + 14f, rr.centerY() - 34f, rr.left + 82f, rr.centerY() + 34f)
                    Doll.draw(c, Doll.Layout(mapOf(inv to icon), icon.bottom), if (t.optInt("id", 0) > 0) mapOf(inv to t) else emptyMap())
                    if (!ok) faint(c, icon)
                    val tx = icon.right + 18f; val room = rr.right - 16f - tx
                    val (word, n) = SlideOut.slotName(inv)
                    val slotP = UiKit.bodyPaint(30f, if (!ok) Theme.dim else if (i == at) Theme.gold else Theme.text)
                    val label = Tr.t(word) + (n?.let { " $it" } ?: "")
                    c.drawText(TextUtils.ellipsize(label, TextPaint(slotP), room, TextUtils.TruncateAt.END).toString(), tx, rr.centerY() - 6f, slotP)
                    val wornName = t.optString("name").takeIf { s -> t.optInt("id", 0) > 0 && real(s) }
                    val wornP = UiKit.bodyPaint(24f, if (wornName == null) Theme.dim else colourOf(t))
                    val sub = wornName ?: Tr.t("Empty")                                  // the piece's name is the game's: never translated
                    c.drawText(TextUtils.ellipsize(sub, TextPaint(wornP), room, TextUtils.TruncateAt.END).toString(), tx, rr.centerY() + 28f, wornP)
                }
                if (choosing) hits.add(RectF(rr) to (if (i == at) 31 else GEAR_PICK - inv))
            }
            zones.add(RectF(menuBox))
            val boxes = rows
            val target = list[at]
            val inv = target.optInt("inv", -1)
            val name = item.optString("name").takeIf { s -> real(s) } ?: "Loading…"
            val q = if (item.has("quality")) item.optInt("quality") else 1
            val key = "bag $bag $slot ${item.optInt("id")}"
            val live = st.ctl?.optJSONObject("tip")?.takeIf { st.ctlOn }
            val shown = st.tips.pick(key, item.optInt("count", 1), live, name, q, clock()) { fallbackTip(key, item) }
            if (shown.held) redrawIn(HOLD_REDRAW_MS)
            val extra: List<UiKit.TipLine> = when (m) {
                "equipping" -> listOf(UiKit.TipLine("Equipping\u2026", Theme.dim))
                "bindask" -> listOf(UiKit.TipLine("The game asks: bind it to you?"), UiKit.TipLine(Glyphs.say("%s yes, %s no (the game's own question)", "a", "b"), Theme.dim))
                else -> {
                    val cards = BagsCompare.cards(shown.tip, item, st.equipped, st.dualWield,
                        BagsCompare.Words(empty = Tr.t("Empty"), changes = Tr.t("Stat changes")))
                    val changes = TipStack.lines(JSONArray(SlideOut.changesFor(cards, inv, item.optString("equip"), st.dualWield)), false)
                    // review: a target the game refuses now (a fight began while the row was open) says why under the changes
                    if (target.optBoolean("ok", true)) changes
                    else changes + UiKit.TipLine(Tr.t(if (target.optString("why") == "combat") "In combat" else "Unavailable"), Theme.unusable)
                }
            }
            val glyphs = st.ctlOn
            val acts = if (choosing) listOf((if (glyphs) "rev_a" else null) to "Equip", (if (glyphs) UiKit.backGlyph() else null) to "Back")
                       else emptyList()
            val what = if (choosing) listOf(if (target.optBoolean("ok", true)) 31 else EQUIP_OFF, 33) else emptyList()
            gearShown = card(c, tile, shown.name, shown.quality, shown.tip, extra, acts, what, top, bottom, pop.tipLeft to pop.tipW) to
                (boxes.map { RectF(it) } + RectF(menuBox) + RectF(tile))
        }

        /** the gear row's card (its tooltip and plate) and its options as last drawn: the off-device checks read them */
        var gearShown: Pair<RectF?, List<RectF>>? = null

        private val sat2 = IntArray(2)
        /**
         * THE CURSOR ON THE ROOM'S TOP STRIP (the user, 2026-10-09: "I am not able to move my cursor up to the actual bags to open or
         * close them, same with the cleanup button and search bar"; Bags.lua BAR): the gold box on the bag slot / Clean Up / the search
         * box under it (bags.ctl.bar), and a small tooltip under the strip saying what A does there (its one cell also a finger's A).
         */
        private fun barCursor(c: Canvas) {
            val it = st.ctl?.optJSONObject("bar") ?: return
            bar.getLocationOnScreen(bat)
            val dx = (bat[0] - at[0]).toFloat(); val dy = (bat[1] - at[1]).toFloat()
            fun inLayer(b: RectF) = RectF(b.left + dx, b.top + dy, b.right + dx, b.bottom + dy)
            val r: RectF
            val title: String; val word: String
            when (it.optString("k")) {
                "bag" -> {
                    val id = it.optInt("id", -1)
                    r = bar.slotRect(id)?.let { b -> inLayer(b) } ?: return
                    UiKit.slotFocus(c, r)
                    title = st.bags.firstOrNull { b -> b.id == id }?.name ?: if (id == 0) "Backpack" else "Bag"
                    word = if (st.shut(id)) "Open" else "Close"
                }
                "sort" -> {
                    r = inLayer(bar.sortRect())
                    UiKit.slotFocus(c, r)
                    title = "Clean Up Bags"; word = "Clean Up"
                }
                "trash" -> {
                    // bags-trash1: the trash can: A = destroy mode on (the cursor goes down onto the grid) / off
                    r = inLayer(bar.trashRect())
                    UiKit.slotFocus(c, r)
                    title = if (st.trashOn) "Destroy mode" else "Trash"; word = if (st.trashOn) "Done" else "Destroy"
                }
                "de" -> {
                    // bags-de1: the strip's Disenchant icon: A opens the grid (the spell's own name is the game's: never translated)
                    val d = bar.deRect().takeIf { b -> !b.isEmpty } ?: return
                    r = inLayer(d)
                    UiKit.slotFocus(c, r)
                    title = st.de?.optString("n")?.takeIf { s -> s.isNotEmpty() } ?: "…"; word = "Open"
                }
                "search" -> {
                    val v = searchBox(); v.getLocationOnScreen(sat2)
                    r = RectF((sat2[0] - at[0]).toFloat(), (sat2[1] - at[1]).toFloat(),
                        (sat2[0] - at[0] + v.width).toFloat(), (sat2[1] - at[1] + v.height).toFloat())
                    UiKit.focus(c, r)
                    title = "Search"; word = "Search"
                    // the box's glyphs (the voice design): A with the keyboard, X with the microphone; a finger on it = the strip's X
                    if (st.ctlOn) VoiceUi.boxGlyphs(c, r.right - 14f, r.centerY(), SEARCH_GLYPH, VoiceUi.micShown(context)).mic
                        ?.let { m -> hits.add(m to 22) }
                }
                else -> return
            }
            val w = 360f
            val x = r.left.coerceIn(16f, maxOf(16f, width - w - 16f))
            val box = UiKit.tooltip(c, x, r.bottom + 22f, w, title, Color.WHITE, emptyList())
            zones.add(RectF(box))
            // a worn bag (not the backpack) has its own More (Bags.lua BAR: Move to Another Slot / Unequip; the user, 2026-10-09)
            val worn = it.optString("k") == "bag" && it.optInt("id", 0) != 0
            val acts = listOf((if (st.ctlOn) "rev_a" else null) to word) +
                (if (worn) listOf((if (st.ctlOn) "rev_y" else null) to "More") else emptyList())
            val probe = UiKit.tooltipActions(c, box, acts, alpha = 0)
            val cells = UiKit.tooltipActions(c, box, acts, 255)
            pushCell(c, box, acts, cells, downIn(probe, if (worn) listOf("PAD1", "PAD4") else listOf("PAD1")))
            hits.add(cells[0] to 31)
            if (worn) hits.add(cells[1] to 32)
            zones.add(RectF(cells.first().left, cells.first().top, cells.last().right, cells.last().bottom))
        }

        /** a worn bag's own More (bags.ctl.barmenu): Move to Another Slot / Unequip under its slot, a row the game would refuse says why */
        private fun barMenu(c: Canvas) {
            val bm = st.ctl?.optJSONObject("barmenu") ?: return
            val id = bm.optInt("bag", -1)
            bar.getLocationOnScreen(bat)
            val dx = (bat[0] - at[0]).toFloat(); val dy = (bat[1] - at[1]).toFloat()
            val r = bar.slotRect(id)?.let { b -> RectF(b.left + dx, b.top + dy, b.right + dx, b.bottom + dy) } ?: return
            UiKit.slotFocus(c, r)
            val ok = bm.optJSONArray("ok"); val why = bm.optJSONArray("why")
            fun reason(i: Int) = when (why?.optString(i)) {
                "not-empty" -> " (empty it first)"; "no-room" -> " (no room in your bags)"; "combat" -> " (not in a fight)"
                "no-slot" -> " (no other slot)"; else -> ""
            }
            val labels = listOf("Move to Another Slot", "Unequip")
            val w = 460f; val h = 56f + labels.size * 96f + 24f
            val x = (r.left - 10f).coerceIn(16f, maxOf(16f, width - w - 16f))
            val box = RectF(x, r.bottom + 22f, x + w, r.bottom + 22f + h)
            val inner = UiKit.menu(c, box, solid = true)
            val name = st.bags.firstOrNull { b -> b.id == id }?.name ?: "Bag"
            c.drawText(Tr.t(name), inner.left + 16f, inner.top + 34f, UiKit.bodyPaint(26f, Color.WHITE))
            val sel = bm.optInt("at", 1)
            for ((i, label) in labels.withIndex()) {
                val rr = RectF(inner.left, inner.top + 56f + i * 96f, inner.right, inner.top + 56f + i * 96f + 92f)
                val on = ok?.optBoolean(i, false) == true
                UiKit.pressed(c, rr, on && pressedIn(listOf(rr)) == 0) {
                    UiKit.menuRow(c, rr, label + (if (on) "" else reason(i)), sel == i + 1, enabled = on, size = 28f)
                }
                if (on) hits.add(RectF(rr) to (19 + i))
            }
            zones.add(RectF(box))
            val hy = box.bottom + 40f
            val hs = UiKit.hints(c, box.right - 16f, hy, "rev_a" to "Choose", UiKit.backGlyph() to "Back")
            val back = RectF((hs + box.right) / 2f, hy - 36f, box.right, hy + 36f)
            hits.add(back to 33); zones.add(back)
        }

        /** an item in the hand (A, Move): in the tooltip's place, what it is ("Moving 7") with Put Down (A) / Cancel (B) */
        private fun hand(c: Canvas, gx: Float, gy: Float, top: Float, bottom: Float) {
            val pk = st.ctlPick() ?: return
            val cur = st.ctlCur()?.let { slotBox(it.first, it.second, gx, gy) } ?: return
            val it = st.items[st.key(pk.first, pk.second)] ?: return
            val (tx, tw, _) = place(cur, tip = false)
            val name = it.optString("name").takeIf { s -> real(s) } ?: "…"
            val lines = listOf(UiKit.TipLine("Moving ${it.optInt("count", 1)}"))
            val h = UiKit.tooltip(c, tx, 0f, tw, name, colourOf(it), lines, alpha = 0).height()
            val box = UiKit.tooltip(c, tx, minOf(maxOf(top, cur.top), bottom - h - 64f), tw, name, colourOf(it), lines)
            val acts = listOf("rev_a" to "Put Down", UiKit.backGlyph() to "Cancel")
            val probe = UiKit.tooltipActions(c, box, acts, alpha = 0)
            val cells = UiKit.tooltipActions(c, box, acts, 255)
            pushCell(c, box, acts, cells, downIn(probe, listOf("PAD1", "PAD2")))
            // Cancel = col 39 (drop what is held, ONLY that): B with nothing held would leave the room, a late tap must not
            hits.add(cells[0] to 31); hits.add(cells[1] to 39)
            zones.add(RectF(cells[0].left, cells[0].top, cells[1].right, cells[1].bottom))
        }

        /** the item in the hand, on the focused slot's lower right corner, drawn last (UiKit.carried) */
        private fun carried(c: Canvas, gx: Float, gy: Float) {
            val pk = st.ctlPick() ?: return
            val cur = st.ctlCur() ?: return
            val held = st.items[st.key(pk.first, pk.second)] ?: return
            val t = slotBox(cur.first, cur.second, gx, gy) ?: return
            UiKit.carried(c, iconOf(held), t, held.optInt("count", 1))
        }

        /**
         * Y: the item's menu IN THE TOOLTIP'S PLACE (SHEET_bags_v3 / v4; the user 2026-09-28: "not as a tooltip that clips off
         * the screen": it is lifted to fit), the cursor's glow stays on the slot. Split Stack / Bind to a Button / Destroy,
         * A Choose / B Back under it.
         */
        private fun menu(c: Canvas, gx: Float, gy: Float, top: Float, bottom: Float) {
            val (bag, slot) = st.ctlCur() ?: return
            val cur = slotBox(bag, slot, gx, gy) ?: return
            val (tx, tw, _) = place(cur, tip = false)
            // bags-act1: the add-on's rows by name (ctl.menus; Compare before Destroy), an older add-on's three without it
            val names = st.ctl?.optJSONArray("menus")?.let { a -> (0 until a.length()).map { i -> a.optString(i) } }
                ?: listOf("split", "bind", "destroy")
            val rows = names.mapNotNull { n -> MENU_WORDS[n]?.let { w -> n to w } }
            val h = 56f + rows.size * 96f + 24f
            val y0 = minOf(maxOf(top, cur.top), bottom - h - 64f)
            val box = RectF(tx, y0, tx + tw, y0 + h)
            val inner = UiKit.menu(c, box, solid = true)
            val it = curItem()
            val np = UiKit.bodyPaint(26f, colourOf(it))
            val shown = android.text.TextUtils.ellipsize(Tr.t(it?.optString("name") ?: ""), android.text.TextPaint(np), inner.width() - 32f,
                android.text.TextUtils.TruncateAt.END).toString()
            c.drawText(Tr.t(shown), inner.left + 16f, inner.top + 34f, np)
            val usable = st.ctl?.optJSONArray("usable")
            val sel = st.ctl?.optString("menu")
            for ((i, row) in rows.withIndex()) {
                val r = RectF(inner.left, inner.top + 56f + i * 96f, inner.right, inner.top + 56f + i * 96f + 92f)
                val on = usable?.optBoolean(i, true) ?: true
                if (on) hits.add(RectF(r) to MENU_TAP.getValue(row.first))
                UiKit.pressed(c, r, on && pressedIn(listOf(r)) == 0) {
                    UiKit.menuRow(c, r, row.second, sel == row.first, if (row.first == "destroy") Theme.unusable else Theme.text,
                        enabled = on, size = 28f)
                }
            }
            zones.add(RectF(box))
            val hy = box.bottom + 40f
            val hs = UiKit.hints(c, box.right - 16f, hy, "rev_a" to "Choose", UiKit.backGlyph() to "Back")
            // the "Back" words: the right half of the hint row
            val back = RectF((hs + box.right) / 2f, hy - 36f, box.right, hy + 36f)
            hits.add(back to 33); zones.add(back)
        }

        /**
         * "CHOOSE AN ITEM" (Bags.lua's target mode: an armor kit / stone / enchant was used and the game asks what it goes on; the user's
         * pick, the game-style list): what you wear first, then your bags' gear; the add-on's cursor (up / down) is the gold row; A uses
         * it, B stops the pick. A row the game says cannot take it (enchanting) is grey. A finger: a row = that item, Cancel = B.
         */
        private fun target(c: Canvas, screen: RectF) {
            val t = st.ctl?.optJSONObject("target") ?: return
            val list = t.optJSONArray("list") ?: org.json.JSONArray()
            val sel = t.optInt("sel", 1) - 1
            val w = minOf(820f, screen.width() - 80f)
            val box = RectF(screen.centerX() - w / 2f, 40f, screen.centerX() + w / 2f, screen.height() - 110f)
            val inner = UiKit.menu(c, box, solid = true)
            val kit = t.optJSONObject("kit")
            val hp = UiKit.bodyPaint(30f, Theme.gold)
            c.drawText(Tr.t("Choose an item"), inner.left + 16f, inner.top + 40f, hp)
            kit?.optString("name")?.takeIf { it.isNotEmpty() }?.let { n ->
                val kp = UiKit.bodyPaint(24f, Theme.dim).apply { textAlign = Paint.Align.RIGHT }
                c.drawText(android.text.TextUtils.ellipsize(n, android.text.TextPaint(kp), inner.width() / 2f, android.text.TextUtils.TruncateAt.END).toString(),
                    inner.right - 16f, inner.top + 40f, kp)
            }
            // the rows with their headings (Equipped, In your bags), a window that keeps the gold row in sight
            data class Line(val head: String?, val i: Int)
            val lines = ArrayList<Line>()
            var lastSrc = ""
            for (i in 0 until list.length()) {
                val src = list.optJSONObject(i)?.optString("src") ?: continue
                // bags-t7 (issue 713): the partner's "Will not be traded" slot in a trade comes first, under its own heading
                if (src != lastSrc) {
                    lines += Line(when (src) { "inv" -> "Equipped"; "trade" -> "Their item in the trade"; else -> "In your bags" }, -1)
                    lastSrc = src
                }
                lines += Line(null, i)
            }
            val rowH = 84f; val headH = 42f
            val top0 = inner.top + 64f; val bottom0 = inner.bottom - 8f
            val heights = lines.map { if (it.head != null) headH else rowH }
            val selLine = lines.indexOfFirst { it.i == sel }.coerceAtLeast(0)
            var first = 0
            fun spanFrom(a: Int, b: Int) = (a..b).sumOf { heights[it].toDouble() }.toFloat()
            while (first < selLine && spanFrom(first, selLine) > bottom0 - top0) first++
            var y = top0
            for (k in first until lines.size) {
                val l = lines[k]
                val h = heights[k]
                if (y + h > bottom0) break
                if (l.head != null) {
                    c.drawText(Tr.t(l.head), inner.left + 16f, y + 30f, UiKit.bodyPaint(23f, Theme.dim))
                } else {
                    val o = list.optJSONObject(l.i)
                    val r = RectF(inner.left + 8f, y, inner.right - 8f, y + rowH - 6f)
                    val ok = o.optBoolean("ok")
                    val icon = Icons.getOrUnknown(if (o.has("icon")) o.optInt("icon") else null)
                    UiKit.itemPlate(c, r, icon, o.optString("name", "?"), if (ok) Theme.quality(o.optInt("q", 1)) else Theme.dim, 0)
                    if (l.i == sel) UiKit.focus(c, r)
                    if (ok) hits.add(RectF(r) to (KIT_ROW - l.i))
                }
                y += h
            }
            if (list.length() == 0) c.drawText(Tr.t("Nothing here can take it"), inner.left + 16f, top0 + 40f, UiKit.bodyPaint(26f, Theme.dim))
            zones.add(RectF(box))
            val hy = box.bottom + 46f
            val hs = UiKit.hints(c, box.right - 16f, hy, "rev_a" to "Apply", UiKit.backGlyph() to "Cancel")
            val back = RectF((hs + box.right) / 2f, hy - 36f, box.right, hy + 36f)
            hits.add(back to KIT_CANCEL); zones.add(back)
        }

        // ------------------------------------------------------------------ bags-de1: THE DISENCHANT GRID (Bags.lua DE, mode "bulk")
        /**
         * THE DISENCHANT GRID (the user's list, 2026-11-16: "A custom grid of bag items that can be disenchanted. Hover shows the full
         * tooltip, as in Bags. It stays open after each one; B closes it. The disenchant cast bar is visible."; their picks the same day,
         * design_disenchant.md: blue / purple ask once, the game's own loot way with a strip of what came, bag order, an icon on the strip,
         * a small green arrow on an upgrade). The game's window: the spell's own icon in the ring, its own name and how many in the title;
         * Bags' own tiles 10 across (drawSlot); the Bags tooltip card beside the cursor (card, the same place and fit); Home's own cast bar
         * in the foot ([castBar] = CastView.drawCastInto); A <spell> and B Close (B Stop while its own cast runs) as the window's buttons. A tile
         * casting: the dark sweep; done: it flashes and sparkles away (LootFx, Make Space's burst); refused: it shakes, red. A finger: a tile
         * = the cursor there, the cursor's tile again = A; a drag scrolls the rows. Everything acts through the add-on (bmvq 31 / 33 / 36).
         */
        var castBar: ((Canvas, RectF, Long) -> Long)? = null
        val deGeom = DeGeom()
        private val deP = Paints()
        private var deFirst = 0
        private var deSelSeen = -1
        private var deRowsFit = 1
        private var deRows = 0
        private var deStep = 1f
        private var deGrid = RectF()
        private var deDragY = -1f
        private var deDragFirst = 0
        private var deDragging = false
        /** (bag, slot) -> its tile as last drawn: where its sparkle or its shake plays */
        private val deRect = HashMap<Long, RectF>()
        private var deDoneSeen = -1
        private var deFailSeen = -1
        private class DeFx(val rect: RectF, val icon: Int?, val at: Long, val seed: Int)
        private val deVanish = ArrayList<DeFx>()
        private val deShakes = HashMap<Long, Long>()
        private var deCastKey: String? = null
        private var deCastAt = 0L
        private val pDeArrow = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pDeRed = Paint()
        private val pDeIcon = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val pDeAdd = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }

        private fun bulk(c: Canvas, screen: RectF) {
            val b = st.ctl?.optJSONObject("bulk") ?: return
            val now = clock()
            deEffects(b, now)
            val list = b.optJSONArray("list") ?: JSONArray()
            val n = list.length()
            val sel = b.optInt("sel", 0) - 1
            val fight = b.optBoolean("fight"); val busy = b.optBoolean("busy"); val loot = b.optBoolean("loot")
            val asking = b.has("ask") && !b.isNull("ask")
            val spell = b.optString("n").takeIf { it.isNotEmpty() } ?: "…"
            // bags-de3 (the user, 2026-12-07: "I think I liked the disenchanting thing to be its old size, but I just want the loot to pop up
            // over it instead of how it used to go back to the bags"): the grid's window over the whole screen again (bags-de1's size); OUR
            // loot is the normal pop-up laid over it (deLoot), the grid kept under it
            val r = RectF(screen)
            deGeom.win.set(r); deGeom.loot.setEmpty(); deGeom.tip.setEmpty(); deGeom.cur.setEmpty(); deGeom.cards = 0
            deGeom.cmp.setEmpty(); deGeom.comparable = false; deGeom.held = false
            // bags-de2: behind the loot pop-up (full bags: the lootwait, or Interact's pop-up over the room) the grid stays drawn, inert
            val live = st.ctlOn && !st.lootOver
            deGeom.live = live
            val still = asking || !live                         // no finger's press, no pressed look, no tooltip
            val lw = b.optJSONObject("lw")
            val lootN = lw?.optJSONArray("items")?.length() ?: 0
            val ourLoot = lootN > 0
            val inner = UiKit.windowGround(c, r)
            val strip = UiKit.strip(c, inner)
            // the grid: Bags' own tiles, 10 across, under the ring; its rows follow the cursor (a finger's scroll stays until it moves)
            val gx = inner.left + 24f
            val t = (inner.width() - 48f - (DE_COLS - 1) * DE_GAP) / DE_COLS
            deStep = t + DE_GAP
            val gy = r.top + UiKit.WINDOW_UNDER_RING + 10f
            deGrid = RectF(gx - 12f, gy - 12f, gx + DE_COLS * deStep - DE_GAP + 12f, strip.top - 10f)
            deRowsFit = maxOf(1, ((deGrid.bottom - gy + DE_GAP) / deStep).toInt())
            deRows = (n + DE_COLS - 1) / DE_COLS
            if (sel >= 0 && sel != deSelSeen) {
                val row = sel / DE_COLS
                if (row < deFirst) deFirst = row
                if (row > deFirst + deRowsFit - 1) deFirst = row - deRowsFit + 1
                deSelSeen = sel
            }
            deFirst = deFirst.coerceIn(0, maxOf(0, deRows - deRowsFit))
            deRect.clear()
            val cast = b.optJSONObject("cast")
            val castKey = cast?.let { "${it.optInt("b")}:${it.optInt("s")}:${it.optInt("id")}" }
            if (castKey != deCastKey) { deCastKey = castKey; deCastAt = now }
            var cur: RectF? = null
            c.save(); c.clipRect(deGrid)
            for (i in 0 until n) {
                val e = list.optJSONObject(i) ?: continue
                val row = i / DE_COLS - deFirst
                if (row < 0 || row >= deRowsFit) continue
                val x = gx + (i % DE_COLS) * deStep; val y = gy + row * deStep
                val bag = e.optInt("b", -1); val slot = e.optInt("s", -1)
                val k = st.key(bag, slot)
                val shakeAt = deShakes[k]
                val dx = if (shakeAt != null) LootFx.shake(now - shakeAt) else 0f
                val box = RectF(x + dx, y, x + dx + t, y + t)
                // the bags document's own row (its icon, quality, count, cooldown), the grid's word for what it lacks
                val row0 = st.items[k]?.takeIf { o -> o.optInt("id") == e.optInt("id") }
                    ?: JSONObject().put("id", e.optInt("id")).put("quality", e.optInt("q", 2))
                val shown = if (e.optBoolean("lk")) JSONObject(row0.toString()).put("locked", true) else row0
                drawSlot(c, box, shown, deP, dimmed = fight)
                val inset = RectF(box.left + 4f, box.top + 4f, box.right - 4f, box.bottom - 4f)
                // its cast: the dark sweep over the tile, from the cast's start for the spell's cast time
                if (cast != null && cast.optInt("b") == bag && cast.optInt("s") == slot) {
                    val ct = b.optInt("ct", 0)
                    val left = (ct - (now - deCastAt)) / 1000f
                    if (ct > 0 && left > 0f) { UiKit.radialCd(c, inset, left, ct / 1000f, 255, inset.width() / 100f); postInvalidateOnAnimation() }
                    else UiKit.radialCdDim(c, inset, 255)
                }
                if (e.optBoolean("up") && !fight) deArrow(c, box)
                if (shakeAt != null) {
                    val tint = LootFx.shakeTint(now - shakeAt)
                    if (tint > 0) { pDeRed.color = Color.argb(tint, 200, 20, 10); c.drawRect(box, pDeRed); postInvalidateOnAnimation() }
                    else deShakes.remove(k)
                }
                val home = RectF(x, y, x + t, y + t)
                deRect[k] = home
                if (!still && !ourLoot) hits.add(RectF(home) to (DE_TILE - i))     // bags-de3: under our loot's pop-up the tiles rest
                if (i == sel) cur = home
            }
            cur?.let { UiKit.slotFocus(c, it); deGeom.cur.set(it) }
            c.restore()
            if (deRows > deRowsFit)
                UiKit.scrollBar(c, RectF(inner.right - 12f, gy, inner.right, gy + deRowsFit * deStep - DE_GAP),
                    deFirst / deRows.toFloat(), (deFirst + deRowsFit) / deRows.toFloat())
            if (n == 0) c.drawText(Tr.t("Nothing to disenchant"), gx, gy + 50f, UiKit.bodyPaint(28f, Theme.dim))
            deVanishDraw(c, now)
            // the frame: the spell's own icon in the ring; the title is the spell's own name (the game's words: never translated) and how many
            UiKit.windowFrame(c, r, "", Icons.getOrUnknown(if (b.has("i")) b.optInt("i") else null), close = false)
            val band = r.top - 16f + 57f * UiKit.FRAME
            val tp = UiKit.bodyPaint(32f, Color.WHITE)
            val cp = UiKit.numberPaint(28f, Theme.dim)
            val count = n.toString()
            val total = tp.measureText(spell) + 16f + cp.measureText(count)
            val tx = (r.left + 170f + r.right - 40f) / 2f - total / 2f
            c.drawText(spell, tx, band - (tp.ascent() + tp.descent()) / 2f, tp)
            c.drawText(Tr.t(count), tx + tp.measureText(spell) + 16f, band - (cp.ascent() + cp.descent()) / 2f, cp)
            // the foot (bags-de1's again): Home's cast bar on the left, A <spell> and B Close / Stop on the right
            val bt = strip.top + 13f
            val bR = RectF(inner.right - 8f - 300f, bt, inner.right - 8f, bt + 111f)
            val aR = RectF(bR.left - 24f - 380f, bt, bR.left - 24f, bt + 111f)
            val barR = RectF(inner.left + 16f, bt + 111f / 2f - 15f, aR.left - 28f, bt + 111f / 2f + 15f)
            val curE = if (sel >= 0) list.optJSONObject(sel) else null
            // bags-de4 (the user, 2026-12-07: "I think you should have the loot button seperate from the disenchanted button. Just gray it
            // out when the loot window pops up."): the foot's button is the spell alone, greyed while ANY loot window is open; the loot
            // window's own Loot All (A, or a finger on it) takes the loot (Bags.lua DE.takeAll, no disenchant behind it)
            val aOk = curE != null && !fight && !busy && !loot && !ourLoot && !curE.optBoolean("lk")
            // fix/de-nothing (the user, 2026-12-08, on 1.0.49: "More then half the time when I disenchanted its not working still again"):
            // a press the add-on HOLDS for the loot window's close (Bags.lua bags-de7 DE.hold: the doc's nxt) says so on the button - made
            // at the close, one cast; never a press that seems to do nothing
            val aLabel = if (b.optBoolean("nxt")) Tr.t("Getting ready") else spell
            deGeom.aLabel = aLabel; deGeom.aOn = aOk
            spellButton(c, aR, aLabel, "rev_a", when {
                !aOk -> UiKit.Button.DISABLED
                !still && (pressedIn(listOf(aR)) == 0 || isDown("PAD1")) -> UiKit.Button.DOWN
                else -> UiKit.Button.UP })
            // B = Stop only while OUR cast runs (Bags.lua DE.ourCast: never another spell's cast, never in a fight), else Close
            UiKit.button(c, bR, if (b.optBoolean("stop")) "Stop" else "Close", UiKit.backGlyph(),
                if (!still && (pressedIn(listOf(bR)) == 0 || isDown("PAD2"))) UiKit.Button.DOWN else UiKit.Button.UP)
            if (!still) { if (aOk) hits.add(RectF(aR) to 31); hits.add(RectF(bR) to 33) }
            castBar?.let { p ->
                val next = p(c, barR, android.os.SystemClock.elapsedRealtime())
                if (next == 0L) postInvalidateOnAnimation() else if (next < Long.MAX_VALUE) redrawIn(next)
            }
            // OUR loot: the normal pop-up laid OVER the grid while the window is open (the grid above the foot dimmed under it, as the
            // ordinary pop-up dims the room; A / B in the foot stay lit: A = Loot + <spell>)
            if (ourLoot) UiKit.cover(c, RectF(inner.left, r.top, inner.right, strip.top), 0.45f)
            deLoot(c, r, lw, still)
            // the cursor's item: the short tooltip down and right of it (TipPlace), hold X to compare; never while our loot shows
            if (cur != null && curE != null && !still && !ourLoot)
                deTooltip(c, cur, curE.optInt("b", -1), curE.optInt("s", -1), inner.top + 8f, strip.top - 8f, b)
            else { cut = null; stickWanted(false) }
            if (asking) deAsk(c, screen, b, spell)
            zones.add(RectF(screen))
        }

        /** the add-on's done / fail (each .n once; the first document seen is only a baseline): the tile sparkles away, or shakes red */
        private fun deEffects(b: JSONObject, now: Long) {
            val done = b.optJSONObject("done"); val fail = b.optJSONObject("fail")
            val dn = done?.optInt("n", 0) ?: 0; val fn = fail?.optInt("n", 0) ?: 0
            if (deDoneSeen < 0) { deDoneSeen = dn; deFailSeen = fn }
            if (done != null && dn > deDoneSeen) {
                deDoneSeen = dn
                val k = st.key(done.optInt("b", -1), done.optInt("s", -1))
                val icon = st.items[k]?.let { o -> if (o.has("icon")) o.optInt("icon") else null }
                deRect[k]?.let { rr -> deVanish.add(DeFx(RectF(rr), icon, now, dn)) }
            }
            if (fail != null && fn > deFailSeen) {
                deFailSeen = fn
                if (fail.optString("why") != "stop") {
                    val bag = fail.optInt("b", -1); val slot = fail.optInt("s", -1)
                    val at = if (bag >= 0 && slot >= 1) bag to slot
                        else b.optJSONArray("list")?.optJSONObject(b.optInt("sel", 0) - 1)?.let { e -> e.optInt("b") to e.optInt("s") }
                    if (at != null) deShakes[st.key(at.first, at.second)] = now
                }
            }
        }

        /** a done tile: its icon bright, shrinking and fading, Make Space's burst over it and the cast bar's flakes rising (LootFx) */
        private fun deVanishDraw(c: Canvas, now: Long) {
            if (deVanish.isEmpty()) return
            deVanish.removeAll { now - it.at >= LootFx.VANISH_MS }
            for (v in deVanish) {
                val t = now - v.at
                val ca = LootFx.cardAlpha(t)
                if (ca > 0f) Icons.getOrUnknown(v.icon)?.let { bmp ->
                    val sc = LootFx.cardScale(t)
                    c.save(); c.scale(sc, sc, v.rect.centerX(), v.rect.centerY())
                    pDeIcon.alpha = (255 * ca).toInt()
                    c.drawBitmap(bmp, null, RectF(v.rect.left + 4f, v.rect.top + 4f, v.rect.right - 4f, v.rect.bottom - 4f), pDeIcon)
                    c.restore()
                }
                val bk = t.toFloat() / LootFx.BURST_MS
                if (bk < 1f) UiKit.deleteBurst(c, RectF(v.rect.left - 14f, v.rect.top - 14f, v.rect.right + 14f, v.rect.bottom + 14f), bk)
                for (k in 0 until LootFx.N) {
                    val pt = LootFx.piece(k, v.seed, t) ?: continue
                    val bmp = UiKit.castArt(LootFx.PIECES[k % LootFx.PIECES.size]) ?: continue
                    val cx = v.rect.centerX() + pt.dx; val cy = v.rect.centerY() + pt.dy
                    pDeAdd.alpha = pt.alpha
                    c.save(); c.rotate(pt.turn, cx, cy)
                    val hh = pt.size * bmp.height / bmp.width.coerceAtLeast(1)
                    c.drawBitmap(bmp, null, RectF(cx - pt.size, cy - hh, cx + pt.size, cy + hh), pDeAdd)
                    c.restore()
                    pDeAdd.alpha = 255
                }
            }
            postInvalidateOnAnimation()
        }

        /** the small green arrow (the user's pick 6a: "a small green arrow on tiles whose stat changes are all gains"), top left */
        private fun deArrow(c: Canvas, box: RectF) {
            val s = box.width() * 0.32f
            val l = box.left + 5f; val tp = box.top + 5f
            val path = Path().apply {
                moveTo(l + s / 2f, tp); lineTo(l + s, tp + s * 0.55f); lineTo(l + s * 0.68f, tp + s * 0.55f); lineTo(l + s * 0.68f, tp + s)
                lineTo(l + s * 0.32f, tp + s); lineTo(l + s * 0.32f, tp + s * 0.55f); lineTo(l, tp + s * 0.55f); close()
            }
            pDeArrow.style = Paint.Style.FILL; pDeArrow.color = Color.rgb(30, 255, 0); c.drawPath(path, pDeArrow)
            pDeArrow.style = Paint.Style.STROKE; pDeArrow.strokeWidth = 2.5f; pDeArrow.color = Color.BLACK; c.drawPath(path, pDeArrow)
        }

        /**
         * bags-de2: OUR loot window (Bags.lua DE.lootDoc, bulk.lw: the grid kept the pad through it; the user, 2026-12-06 on de2_label_loot.png: "The loot window being full screen is weird just have it pop up like
         * normal on the right"): the normal loot pop-up (InteractView.compactLoot: 600 wide, the marble floating ground, up to five cards,
         * the frame "Items"). bags-de3 (the user, 2026-12-07: "I just want the loot to pop up over it instead of how it used to go back to
         * the bags"): centred at the top of [lr] = the full-size grid's window, laid OVER the grid (the grid stays under it; no swap to the
         * Bags room). No loot open: nothing. A finger on it = A (take it all).
         */
        private fun deLoot(c: Canvas, lr: RectF, lw: JSONObject?, asking: Boolean) {
            val items = lw?.optJSONArray("items") ?: return
            val n = items.length()
            if (n == 0) return
            val ch = 84f; val gap = 10f; val cardsTop = 150f
            val shownN = minOf(5, n)
            val ww = minOf(600f, lr.width())
            val wl = lr.left + (lr.width() - ww) / 2f
            val r = RectF(wl, lr.top + 30f, wl + ww, lr.top + 30f + cardsTop + shownN * (ch + gap) + 64f + 22f)
            deGeom.loot.set(r)
            val inner = UiKit.windowGround(c, r, marble = true, floating = true)
            for (i in 0 until shownN) {
                val o = items.optJSONObject(i) ?: continue
                val top = r.top + cardsTop + i * (ch + gap)
                val card = RectF(inner.left + 6f, top, inner.right - 6f, top + ch)
                UiKit.lootCard(c, card, Icons.getOrUnknown(if (o.has("i")) o.optInt("i") else null), o.optString("n", ""), o.optInt("q", 1),
                    maxOf(1, o.optInt("c", 1)), 0, false, o.optBoolean("lk"))
                deGeom.cards++
            }
            val fy = inner.bottom - 40f
            UiKit.divider(c, inner.left + 10f, fy - 30f, inner.right - 10f, fy - 30f)
            UiKit.hints(c, inner.right - 10f, fy, "rev_a" to "Loot All")
            UiKit.windowFrame(c, r, "Items", Icons.get(133639), Color.WHITE, close = false)
            if (!asking) hits.add(RectF(r) to 31)
        }

        /**
         * the cursor's item: the Bags tooltip card beside its tile (the same card and fit as the grid's; no buttons under it).
         * bags-de3 (the user, 2026-12-07: "the item when disenchanting should have the hold x to compare thing instead of showing all it
         * does right now"; the HOLD X TO COMPARE ruling, 2026-09-30: "if the Item is comparable, it should show a button under the tooltip
         * saying X to compare and then expand the tooltip when held, and then scroll up and down with the dpad or control stick and then
         * it goes back to normal when not holding X"): the item's OWN tooltip only (no stat changes at its foot any more) and, for a
         * comparable item, UI Art's "X Compare" plate under it. While X is HELD (Bags.lua DE: bulk.xh) the plate gives way to the worn
         * piece(s) - "Currently Equipped", the stat changes at each one's foot (BagsCompare.cards, the Compare sheet's own cards) - beside
         * the tooltip, the same top; the D-pad (bulk.xs) scrolls them. Let go of X: back to the short one.
         */
        private fun deTooltip(c: Canvas, cur: RectF, bag: Int, slot: Int, top: Float, bottom: Float, b: JSONObject) {
            val it = st.items[st.key(bag, slot)] ?: run { cut = null; stickWanted(false); return }
            val name = it.optString("name").takeIf { s -> real(s) } ?: "Loading…"
            val q = if (it.has("quality")) it.optInt("quality") else 1
            val key = "bag $bag $slot ${it.optInt("id")}"
            val live = st.ctl?.optJSONObject("tip")?.takeIf { st.ctlOn }
            val shown = st.tips.pick(key, it.optInt("count", 1), live, name, q, clock()) { fallbackTip(key, it) }
            if (shown.held) redrawIn(HOLD_REDRAW_MS)
            val eq = eqCards(cardsOf(shown.tip, it))
            val comparable = eq.isNotEmpty()
            val held = comparable && b.optBoolean("xh")
            deGeom.comparable = comparable; deGeom.held = held
            // bags-de2 (the user, 2026-12-06: "the tooltip offset needs to move down a bit and to the right, its covering the other items too
            // much"): TipPlace's offset from the tile; the Bags tooltip's width
            val tw = maxOf(1f, (width / 2f - 30f) * 0.9f)
            val (x, onRight) = TipPlace.x(cur, tw, 16f, width - 16f)
            val box = card(c, cur, shown.name, shown.quality, shown.tip, emptyList(), emptyList(), emptyList(), top, bottom,
                xw = x to tw, rowAt = TipPlace.y(cur), hint = if (comparable && !held) "rev_x" to "Compare" else null)
            if (box != null) {
                deGeom.tip.set(box)
                if (held) deCompare(c, cur, box, onRight, eq, top, bottom, b.optInt("xs", 0))
            }
            stickWanted(cut != null)
        }

        /** bags-de3: X held: the worn piece(s) beside the item's tooltip ([box]), on its side of the cursor when they fit, else the other */
        private fun deCompare(c: Canvas, cur: RectF, box: RectF, onRight: Boolean, eq: List<Eq>, top: Float, bottom: Float, steps: Int) {
            val cw = box.width() * UiKit.COMPARE_SCALE
            val gap = 6f
            val cx = (if (onRight) { if (box.right + gap + cw <= width - 16f) box.right + gap else cur.left - TipPlace.GAP - cw }
                      else { if (box.left - gap - cw >= 16f) box.left - gap - cw else cur.right + TipPlace.GAP }).coerceIn(16f, maxOf(16f, width - cw - 16f))
            val heights = eq.map { e -> UiKit.tooltip(c, 0f, -9999f, cw, e.name, e.colour, e.lines, header = e.head, alpha = 0).height() }
            val total = heights.sum() + 10f * (eq.size - 1)
            val room = bottom - top
            val over = maxOf(0f, total - room + 4f)
            val lift = minOf(over, maxOf(0, steps) * TipStack.STEP)
            val y0 = if (over > 0f) top - lift else maxOf(top, minOf(box.top, bottom - total - 4f))
            c.save(); c.clipRect(cx - 4f, top, cx + cw + 4f, bottom)
            var y = y0
            for (e in eq) y = UiKit.tooltip(c, cx, y, cw, e.name, e.colour, e.lines, header = e.head).bottom + 10f
            c.restore()
            if (over > 0f) moreMark(c, RectF(cx, top, cx + cw, bottom), lift > 0f, lift < over, 255)
            deGeom.cmp.set(cx, maxOf(top, y0), cx + cw, minOf(bottom, y - 10f))
            zones.add(RectF(deGeom.cmp))
        }

        /** the window's A button with the spell's own name on it (the game's words: never through Tr.t), its glyph at the left */
        private fun spellButton(c: Canvas, r: RectF, label: String, glyph: String, state: UiKit.Button) {
            UiKit.button(c, r, "", glyph, state)
            val g = minOf(70f, r.height() * 0.64f)
            val x0 = r.left + 22f + g + 8f; val x1 = r.right - 26f
            val p = UiKit.bodyPaint(r.height() * 0.34f, if (state == UiKit.Button.DISABLED) Theme.dim else Theme.btnLabel)
            p.textAlign = Paint.Align.CENTER
            val w = p.measureText(label)
            if (w > x1 - x0 && w > 0f) p.textSize = maxOf(r.height() * 0.2f, p.textSize * (x1 - x0) / w)
            c.save()
            if (state == UiKit.Button.DOWN) c.scale(UiKit.PRESS_SCALE, UiKit.PRESS_SCALE, r.centerX(), r.centerY())
            c.drawText(label, (x0 + x1) / 2f, r.centerY() - (p.ascent() + p.descent()) / 2f, p)
            c.restore()
        }

        /** the blue / purple ask (the user's pick 2a: "Disenchant?" A Yes / B No, the same ask Destroy uses) */
        private fun deAsk(c: Canvas, screen: RectF, b: JSONObject, spell: String) {
            val a = b.optJSONObject("ask") ?: return
            UiKit.cover(c, screen)
            val it = st.items[st.key(a.optInt("b", -1), a.optInt("s", -1))]
            val cx = screen.width() / 2f
            val bh = 440f
            val r = RectF(cx - 520f, (screen.height() - bh) / 2f, cx + 520f, (screen.height() + bh) / 2f)
            UiKit.dialog(c, r)
            val text = UiKit.bodyPaint(42f, Color.WHITE).apply { textAlign = Paint.Align.CENTER }
            c.drawText("$spell?", cx, r.top + 104f, text)                        // the spell's own name: the game's words
            UiKit.itemPlate(c, RectF(cx - 280f, r.top + 134f, cx + 280f, r.top + 242f), iconOf(it), it?.optString("name") ?: "",
                colourOf(it))
            val by = r.bottom - 60f - 111f
            val yes = RectF(cx - 14f - 380f, by, cx - 14f, by + 111f); val no = RectF(cx + 14f, by, cx + 14f + 380f, by + 111f)
            button(c, yes, "Yes", "rev_a", "PAD1"); button(c, no, "No", "rev_b", "PAD2")
            hits.add(yes to 31); hits.add(no to 33)
        }

        /** a finger dragged up / down over the grid scrolls its rows; true = this touch is the scroll's */
        private fun deScroll(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { deDragging = false; deDragY = if (deGrid.contains(e.x, e.y)) e.y else -1f; deDragFirst = deFirst }
                MotionEvent.ACTION_MOVE -> {
                    if (deDragY < 0f) return false
                    if (!deDragging && abs(e.y - deDragY) > 24f) deDragging = true
                    if (deDragging) {
                        deFirst = (deDragFirst - ((e.y - deDragY) / deStep).roundToInt()).coerceIn(0, maxOf(0, deRows - deRowsFit))
                        pressX = -1f; pressY = -1f
                        invalidate()
                        return true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val was = deDragging
                    deDragging = false; deDragY = -1f
                    if (was) { owning = false; pressX = -1f; pressY = -1f; invalidate(); return true }
                }
            }
            return false
        }

        /**
         * bags-act1: THE COMPARE SHEET (the user's pick 2026-11-13: "SIDE BY SIDE: bag item left, worn item(s) right (both rings /
         * trinkets / one-handers), the game's GetItemComparisonDelta lines under each, scrolls, B back one step"). The game's own
         * shopping-tooltip layout at full size: the bag item's tooltip left, every piece it would replace right (BagsCompare.cards:
         * the game's changes under each, the app's count where the game gave none, an empty slot's gains). The taller side
         * scrolls, one that fits stands still (issue 759): the D-pad up / down ([comparePad]), the right stick, a finger. B = Back (the add-on's). Nothing happens in the game.
         */
        private fun compare(c: Canvas, screen: RectF) {
            UiKit.cover(c, screen)
            val (bag, slot) = st.ctlCur() ?: return
            val it = st.items[st.key(bag, slot)] ?: return
            val key = "bag $bag $slot ${it.optInt("id")}"
            val name = it.optString("name").takeIf { s -> real(s) } ?: "Loading…"
            val q = if (it.has("quality")) it.optInt("quality") else 1
            val live = st.ctl?.optJSONObject("tip")?.takeIf { st.ctlOn }
            val shown = st.tips.pick(key, it.optInt("count", 1), live, name, q, clock()) { fallbackTip(key, it) }
            if (shown.held) redrawIn(HOLD_REDRAW_MS)
            val lines = shown.tip.optJSONArray("lines")
            val first = lines?.optJSONObject(0)
            val body = TipStack.lines(lines, first != null && first.optString("t") == shown.name)
            val eq = eqCards(cardsOf(shown.tip, it))
            val box = RectF(40f, 30f, screen.right - 40f, screen.bottom - 110f)
            val inner = UiKit.menu(c, box, solid = true)
            c.drawText(Tr.t("Compare"), inner.left + 16f, inner.top + 40f, UiKit.bodyPaint(30f, Theme.gold))
            val view = RectF(inner.left + 12f, inner.top + 60f, inner.right - 12f, inner.bottom - 8f)
            val gap = 18f
            val colW = (view.width() - gap) / 2f
            val leftX = view.left; val rightX = view.left + colW + gap
            val colour = Theme.quality(shown.quality)
            val leftH = UiKit.tooltip(c, 0f, -9999f, colW, shown.name, colour, body, alpha = 0).height()
            val rightH = eq.sumOf { e -> UiKit.tooltip(c, 0f, -9999f, colW, e.name, e.colour, e.lines, header = e.head, alpha = 0).height().toDouble() + 10.0 }.toFloat()
            val max = maxOf(0f, maxOf(leftH, rightH) - view.height())
            // the scroll belongs to this item's sheet; a new one starts at its top
            if ("cmp $key" != cutKey) { cutKey = "cmp $key"; scrolled = 0f }
            if (max > 0f && kotlin.math.abs(stickY) > BagsCursor.STICK_DEADZONE) {
                val now = clock()
                scrolled = BagsCursor.stickScroll(scrolled, max, stickY, (now - stickAt).coerceIn(0L, 50L))
                stickAt = now
                postInvalidateOnAnimation()
            }
            scrolled = scrolled.coerceIn(0f, max)
            c.save(); c.clipRect(view)
            UiKit.tooltip(c, leftX, view.top - TipCap.lift(scrolled, leftH - view.height()), colW, shown.name, colour, body)
            var y = view.top - TipCap.lift(scrolled, rightH - view.height())
            for (e in eq) y = UiKit.tooltip(c, rightX, y, colW, e.name, e.colour, e.lines, header = e.head).bottom + 10f
            if (eq.isEmpty()) c.drawText(Tr.t("Nothing to compare"), rightX + 16f, view.top + 40f, UiKit.bodyPaint(26f, Theme.dim))
            c.restore()
            if (max > 0f) moreMark(c, view, scrolled > 0f, scrolled < max, 255)
            cut = RectF(view); cutMax = max
            stickWanted(max > 0f)
            zones.add(RectF(box))
            val hy = box.bottom + 46f
            val hs = UiKit.hints(c, box.right - 16f, hy, UiKit.backGlyph() to "Back")
            val back = RectF(hs - 20f, hy - 36f, box.right, hy + 36f)
            hits.add(back to 33); zones.add(back)
        }

        /** bags-act1: the D-pad's up / down on the compare sheet (Home's reader; the add-on ignores them there): one step of the scroll */
        fun comparePad(k: String, down: Boolean): Boolean {
            if (mode() != "compare") return false
            if (k != "PADDUP" && k != "PADDDOWN") return false
            if (down) { scrolled = (scrolled + if (k == "PADDUP") -COMPARE_STEP else COMPARE_STEP).coerceIn(0f, maxOf(0f, cutMax)); invalidate() }
            return true
        }

        /**
         * bags-act1: THE DESTROY PICKER (the user's pick 2026-11-13: "'Suggested' section at the top of the Destroy picker, RANKED MIX";
         * "select then A -> the same single confirm"): the add-on's ranked list (ctl.dpick: grey / no-value first, then worse or unusable
         * gear, then the cheapest whites) under "Suggested", the cursor's own item under "This item"; each row its stack's sell value.
         * The add-on's cursor is the gold row; A = that item's confirm, B = Back. A finger: a row = the gold row there, again = A.
         */
        private fun dpick(c: Canvas, screen: RectF) {
            val p = st.ctl?.optJSONObject("dpick") ?: return
            val list = p.optJSONArray("list") ?: JSONArray()
            val sel = p.optInt("sel", 1) - 1
            val w = minOf(820f, screen.width() - 80f)
            val box = RectF(screen.centerX() - w / 2f, 40f, screen.centerX() + w / 2f, screen.height() - 110f)
            val inner = UiKit.menu(c, box, solid = true)
            c.drawText(Tr.t("Destroy"), inner.left + 16f, inner.top + 40f, UiKit.bodyPaint(30f, Theme.gold))
            data class Line(val head: String?, val i: Int)
            val lines = ArrayList<Line>()
            var lastSec = ""
            for (i in 0 until list.length()) {
                val sec = list.optJSONObject(i)?.optString("sec") ?: continue
                if (sec != lastSec) { lines += Line(if (sec == "i") "This item" else "Suggested", -1); lastSec = sec }
                lines += Line(null, i)
            }
            val rowH = 104f; val headH = 42f
            val top0 = inner.top + 64f; val bottom0 = inner.bottom - 8f
            val heights = lines.map { if (it.head != null) headH else rowH }
            val selLine = lines.indexOfFirst { it.i == sel }.coerceAtLeast(0)
            var first = 0
            fun spanFrom(a: Int, b: Int) = (a..b).sumOf { heights[it].toDouble() }.toFloat()
            while (first < selLine && spanFrom(first, selLine) > bottom0 - top0) first++
            // a heading stays with its first row
            if (first > 0 && lines[first].head == null && lines[first - 1].head != null) first--
            var y = top0
            for (k in first until lines.size) {
                val l = lines[k]
                val h = heights[k]
                if (y + h > bottom0) break
                if (l.head != null) {
                    c.drawText(Tr.t(l.head), inner.left + 16f, y + 30f, UiKit.bodyPaint(23f, Theme.dim))
                } else {
                    val o = list.optJSONObject(l.i)
                    val item = st.items[st.key(o.optInt("bag", -1), o.optInt("slot", -1))]
                    val r = RectF(inner.left + 8f, y, inner.right - 8f, y + rowH - 6f)
                    UiKit.itemPlate(c, r, iconOf(item), item?.optString("name")?.takeIf { s -> real(s) } ?: "…", colourOf(item),
                        count = item?.optInt("count", 1) ?: 0, price = if (o.has("v")) o.optLong("v") else -1L)
                    if (l.i == sel) UiKit.focus(c, r)
                    hits.add(RectF(r) to (DPICK_ROW - l.i))
                }
                y += h
            }
            zones.add(RectF(box))
            val hy = box.bottom + 46f
            val hs = UiKit.hints(c, box.right - 16f, hy, "rev_a" to "Destroy", UiKit.backGlyph() to "Back")
            val back = RectF((hs + box.right) / 2f, hy - 36f, box.right, hy + 36f)
            hits.add(back to 33); zones.add(back)
        }

        /** the item a confirm is about: the picker's choice (ctl.dest), else the cursor's */
        private fun destItem(): JSONObject? = st.ctl?.optJSONObject("dest")?.let { d -> st.items[st.key(d.optInt("bag", -1), d.optInt("slot", -1))] }
            ?: curItem()

        /** THE game dialog: Yes (A) left, No (B) right, as the game has it; for rare and better, why not, and Okay */
        private fun destroy(c: Canvas, screen: RectF) {
            UiKit.cover(c, screen)
            val w = screen.width(); val cx = w / 2f
            val it = destItem()
            val rare = st.ctl?.optBoolean("rare") == true
            val bh = if (rare) 500f else 440f
            val r = RectF(cx - 520f, (screen.height() - bh) / 2f, cx + 520f, (screen.height() + bh) / 2f)
            UiKit.dialog(c, r)
            UiKit.tex("alert")?.let { c.drawBitmap(it, null, RectF(r.left + 66f, r.top + 60f, r.left + 186f, r.top + 180f), null) }
            val text = UiKit.bodyPaint(if (rare) 36f else 42f, Color.WHITE).apply { textAlign = Paint.Align.CENTER }
            if (rare) {
                // bags-act1 (the user's pick 2026-11-13: rare and better stay refused, "the box says delete it in the game")
                c.drawText(Tr.t("This item cannot be destroyed"), cx + 70f, r.top + 104f, text)
                c.drawText(Tr.t("here. Delete it in the game."), cx + 70f, r.top + 152f, text)
            } else c.drawText(Tr.t("Do you want to destroy"), cx + 70f, r.top + 118f, text)
            val py = r.top + if (rare) 184f else 150f
            UiKit.itemPlate(c, RectF(cx - 200f, py, cx + 340f, py + 108f),
                iconOf(it), it?.optString("name") ?: "", colourOf(it), count = it?.optInt("count", 1) ?: 0)
            val by = r.bottom - 60f - 111f
            if (rare) {
                val ok = RectF(cx - 220f, by, cx + 220f, by + 111f)
                button(c, ok, "Okay", "rev_a", "PAD1"); hits.add(ok to 31)
            } else {
                // USER RULING 2026-09-28 17:50 (relayed): where the game has them, Yes (A) left, No (B) right
                val yes = RectF(cx - 14f - 380f, by, cx - 14f, by + 111f); val no = RectF(cx + 14f, by, cx + 14f + 380f, by + 111f)
                button(c, yes, "Yes", "rev_a", "PAD1"); button(c, no, "No", "rev_b", "PAD2")
                hits.add(yes to 31); hits.add(no to 33)
            }
        }

        /** Split Stack: the D-pad sets the amount (the addon keeps it), A = Okay, B = Cancel */
        private fun split(c: Canvas, screen: RectF) {
            UiKit.cover(c, screen)
            val w = screen.width(); val cx = w / 2f
            val it = curItem()
            val n = it?.optInt("count", 1) ?: 1
            val amount = st.ctl?.optInt("amount", 1) ?: 1
            val r = RectF(cx - 410f, (screen.height() - 600f) / 2f, cx + 410f, (screen.height() + 600f) / 2f)
            UiKit.dialog(c, r)
            UiKit.dialogHeader(c, cx, r.top - 34f, "Split Stack")
            UiKit.slot(c, iconOf(it), cx - 190f, r.top + 76f, 84f)
            c.drawText(Tr.t(it?.optString("name") ?: ""), cx - 86f, r.top + 130f, UiKit.bodyPaint(36f, colourOf(it)))
            c.drawText(Tr.t("a stack of $n"), cx - 86f, r.top + 170f, UiKit.bodyPaint(26f, Theme.dim))
            val ny = r.top + 262f
            val field = RectF(cx - 128f, ny - 66f, cx + 128f, ny + 66f)
            c.drawRect(field.left + 8f, field.top + 8f, field.right - 8f, field.bottom - 8f, Paint().apply { color = Color.BLACK })
            UiKit.border(c, field, "border_tooltip", 20f, Theme.bronzeDim)
            val num = UiKit.numberPaint(96f, Color.WHITE).apply { textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(amount.toString()), cx, ny - (num.ascent() + num.descent()) / 2f, num)
            UiKit.arrow(c, "left", cx - 208f, ny, 116f, if (amount <= 1) UiKit.Button.DISABLED else UiKit.Button.UP)
            UiKit.arrow(c, "right", cx + 208f, ny, 116f, if (amount >= n - 1) UiKit.Button.DISABLED else UiKit.Button.UP)
            // a tap on an arrow is -1 / +1 (the SPEC); its touch box is its 116 px square
            if (amount > 1) hits.add(RectF(cx - 266f, ny - 58f, cx - 150f, ny + 58f) to 34)
            if (amount < n - 1) hits.add(RectF(cx + 150f, ny - 58f, cx + 266f, ny + 58f) to 35)
            if (st.ctl?.optString("note") == "no-space") {
                // in the D-pad row's place: no amount helps, and the SPEC's y 440 falls on the buttons
                val p = UiKit.bodyPaint(30f, Theme.unusable).apply { textAlign = Paint.Align.CENTER }
                c.drawText(Tr.t("There is no empty slot for the new stack"), cx, ny + 104f - (p.ascent() + p.descent()) / 2f, p)
            } else {
                var x = cx - 250f
                val hint = UiKit.numberPaint(32f, Theme.dim)
                for ((glyph, wd) in listOf("gen_left" to "-1", "gen_right" to "+1", "gen_down" to "-10", "gen_up" to "+10")) {
                    UiKit.pad(c, glyph, x + 26f, ny + 104f, 52f)
                    c.drawText(Tr.t(wd), x + 60f, ny + 104f - (hint.ascent() + hint.descent()) / 2f, hint)
                    x += 130f
                }
            }
            val by = r.bottom - 70f - 111f
            // USER RULING 2026-09-28 17:50 (relayed): where the game has them, Okay (A) left, Cancel (B) right
            val okay = RectF(cx - 350f, by, cx - 14f, by + 111f); val cancel = RectF(cx + 14f, by, cx + 350f, by + 111f)
            button(c, okay, "Okay", "rev_a", "PAD1"); button(c, cancel, "Cancel", "rev_b", "PAD2")
            hits.add(okay to 31); hits.add(cancel to 33)
        }
    }

    /**
     * [current] = the document is live (GameInput's gate), not the log replayed at app start. An OLD document says
     * nothing about the controller NOW (Home's finding, AGENT_LOG 9596d1a): it neither switches the room nor counts
     * toward a tap, and the cursor is not drawn from it. The "tap once per use request" baseline is taken on the first
     * CURRENT document, so a request served before an app restart is never tapped again.
     */
    /** r20: an `itemcd` document came (ItemCd): the slots' cooldowns redraw */
    fun cooldowns() { grid.invalidate() }

    /**
     * bags-de1 (the user's list 2026-11-16: "The disenchant cast bar is visible"): the host's painter of Home's own cast bar
     * (CastView.drawCastInto: the same state, art and code, into a box of this room) for the Disenchant grid's foot
     */
    var castBar: ((Canvas, RectF, Long) -> Long)?
        get() = ctlLayer.castBar
        set(v) { ctlLayer.castBar = v }
    /** bags-de2: the Disenchant grid's places as last drawn (the off-device checks): its window, the loot panel, the cursor's tile, the
     *  cursor's tooltip (empty = none drawn), the loot cards drawn */
    /** bags-de2: where the grid drew last (the tests): its halves, the cursor's tile, its tooltip, the loot's cards; A's words; [live] = a
     *  finger's press counts (false while it waits behind the loot pop-up, full bags) */
    /** bags-de3: [cmp] = the worn pieces drawn beside the tooltip while X is held (empty = none); [comparable] = the "X Compare" plate's
     *  item; [held] = X held on it */
    class DeGeom { val win = RectF(); val loot = RectF(); val cur = RectF(); val tip = RectF(); var cards = 0; var aLabel = ""; var aOn = false; var live = false
                   val cmp = RectF(); var comparable = false; var held = false }
    val deGeom: DeGeom get() = ctlLayer.deGeom
    /**
     * bags-de2 (the user, 2026-12-06: "the disenchant cast bar already is there, using the XP bar for disenchanting as well is reduntant and
     * looks like shit"): the Disenchant grid shows, with Home's own cast bar in its foot - the rooms' bar (Strip's cast band in the XP bar's
     * place) then draws no second one (CompanionHost's castBand)
     */
    fun drawsOwnCastBar(): Boolean = state.ctlOn && !state.lootOver && state.ctl?.optString("mode") == "bulk"
    /** bags-de1: the grid's A was taken (its use request carries the cast time): the bar starts at the press (CastView.predictFrom) */
    var castPredict: ((Int) -> Unit)? = null
    /** bags-de1: an actionbar document came (a cast started / ended): the grid's foot draws again */
    fun castTick() { if (state.ctlOn && state.ctl?.optString("mode") == "bulk") ctlLayer.invalidate() }

    fun update(bags: JSONObject, current: Boolean = true) {
        head.set(bags.optInt("free", 0), bags.optInt("total", 0),
            if (bags.has("money")) bags.optLong("money") else null)
        // a bags section WITHOUT ctl (an older addon's heartbeat) says nothing about the controller:
        // keep the last state rather than read it as "off" (that flipped the room every 15 s)
        val c = if (current && bags.has("ctl")) bags.optJSONObject("ctl") else state.ctl
        state.ctl = c
        val changed = state.set(bags)
        if (current) state.noteTip(bags)
        if (current) state.feed(android.os.SystemClock.uptimeMillis())
        if (state.ctlOn) state.follow()          // the item panel shows what the cursor is on
        if (changed) layoutAll()
        if (current) onCtl(c)
    }

    /**
     * (a) THE LIGHT DOCUMENT (tracking 2026-10-22, the bags lag): a press that moves only the cursor / menu sends just bags.ctl
     * ({type: "bagsctl", ctl}); the bags themselves come only when they change. Old documents say nothing about the controller now.
     */
    fun updateCtl(c: JSONObject, current: Boolean) {
        if (!current) return
        state.ctl = c
        state.noteTip(null)
        state.feed(android.os.SystemClock.uptimeMillis())
        if (state.ctlOn) state.follow()
        layoutAll()
        onCtl(c)
    }

    // ------------------------------------------------------------------ controller mode
    // USER RULINGS 2026-09-28: the game's bag button hands the controller to this room. The addon
    // holds it (interact's shared capture), moves the cursor and acts inside the button press, and
    // reports bags.ctl. X = use: the game's use call is protected, so the addon ASKS and this taps
    // the slot's secure cell, once per request, keyed on (sid, use.seq). The first ctl seen after the
    // app starts is only a baseline, so an old request is never replayed.

    // ------------------------------------------------------------------ touch drives the controller's cursor
    // USER 2026-09-29 10:03: "always show" (Move and More, by touch too). So the addon must act on the slot the finger
    // chose: a tap on a slot moves the controller's cursor there (bmvq col 36, then that slot's bmv cell: no game action),
    // and with an item in the hand the tap puts it down there (then A: the one move). The clean view stays touch-only.
    private fun rowsHave(vararg names: String): Boolean {
        val rows = state.pad?.optJSONObject("rows") ?: return false
        return names.all { rows.has(it) }
    }

    private fun cursorTo(bag: Int, slot: Int): Boolean {
        if (state.ctlCur() == (bag to slot)) return true
        if (!rowsHave("bmvq")) return false
        val cells = BagsMoveRoute.cells(state.pad, bag, slot) ?: return false      // bags-onerow1: the bag's name, then the shared row
        return GameInput.taps(context, state.pad, listOf("bmvq" to 36) + cells)
    }

    private fun touchSlot(bag: Int, slot: Int) {
        if (state.viewClean) return
        // bags-trash1: destroy mode: a finger on an item = its confirm (the cursor there, then A: Bags.lua ACT.trashPick); one press each
        if (state.trashOn) { if (cursorTo(bag, slot)) GameInput.tap(context, state.pad, "bmvq", 31); return }
        val carrying = state.ctlPick() != null
        if (!cursorTo(bag, slot)) return
        if (carrying) GameInput.tap(context, state.pad, "bmvq", 31)       // put it down here: A
    }

    private fun cardPress(col: Int) {
        val bag = state.selBag; val slot = state.selSlot
        if (bag >= 0 && slot >= 1 && !cursorTo(bag, slot)) return          // act on the slot the card shows
        GameInput.tap(context, state.pad, "bmvq", col)
    }

    /**
     * A finger on bag slot [id] of the bar while a bag is in the hand (Bags.lua EQ): the slot chosen already = Equip Here (A,
     * bmvq 31); another = that slot chosen (bmvq 26, then its column = the bag id). One touch = one press of the controller's.
     */
    private fun equipTap(id: Int) {
        if (state.ctl?.optString("mode") != "equip") return
        val eq = state.ctlEq() ?: return
        val targets = eq.optJSONArray("targets") ?: return
        val i = (0 until targets.length()).firstOrNull { targets.optJSONObject(it)?.optInt("bag", -1) == id } ?: return
        if (i + 1 == eq.optInt("at", 1)) GameInput.tap(context, state.pad, "bmvq", 31)
        else if (GameInput.tap(context, state.pad, "bmvq", 26)) GameInput.tap(context, state.pad, "bmvq", id)
    }

    /**
     * PRESS FEEDBACK from Home's controller reader (DirectPad's presses no room claims, routed here while this room shows): the drawn
     * button of [k] (PAD1 A, PAD2 B, PAD3 X, PAD4 Y) pushes in AT ONCE, before the game's answer. Display only: the addon still acts
     * on the game's own press.
     */
    fun onPadKey(k: String, down: Boolean) {
        if (kbOpen) { keyboardKey(k, down); return }
        if (state.lootOver) return                 // bags-open1: these presses are the loot window's over the room
        // (b) THE CURSOR AT ONCE (tracking's yes 2026-10-22: PadInput read only, reconciled by seq with the game's cursor, the game
        // still gets every press): the D-pad moves the app's copy by the add-on's own rules (BagsCursor), in the order pressed
        if (down && state.drag == null) {
            if (state.predict.press(k, android.os.SystemClock.uptimeMillis())) { state.follow(); grid.invalidate(); ctlLayer.invalidate() }
            if (k in BagsCursor.DPAD) armStale()        // bags-cur1: a press not guessed waits for its answer too
        }
        if (ctlLayer.comparePad(k, down)) return          // bags-act1: the compare sheet's D-pad scrolls it (the add-on ignores it there)
        ctlLayer.padKey(k, down)
    }
    /** no answer from the game: its own cursor shows again */
    private val staleTick = Runnable {
        if (state.predict.expire(android.os.SystemClock.uptimeMillis())) { state.follow(); grid.invalidate(); ctlLayer.invalidate() }
        else armStale()                     // bags-cur1: an answer moved the wait on; checked again when it runs out
    }
    /** bags-cur1: the stale check at the predictor's own time (its wait follows the measured answer delay) */
    private fun armStale() {
        removeCallbacks(staleTick)
        val ms = state.predict.staleIn(android.os.SystemClock.uptimeMillis())
        if (ms >= 0) postDelayed(staleTick, ms + 20L)
    }

    // ------------------------------------------------------------------ the search keyboard
    // The user, 2026-10-09: "Yes, controller keyboard": A on the strip's Search opens Chat's controller keyboard (ChatKeyboard, its keys
    // and look as Chat has them), typing into the search box (the filter dims what does not match, as by touch). The add-on stands
    // still meanwhile (mode "search") and holds Start from the game; the presses come from Home's reader (onPadKey), the D-pad repeating
    // as DirectPad's rooms do. B / the Search key close it (the words stay); the add-on is told (bmvq 27, then col 17).
    private var kbOpen = false
    /**
     * Start is the pause wheel's from every room (the user's ruling 2026-10-09) EXCEPT while the Search keyboard shows: it is that
     * keyboard's Search key then. Home's Start route asks this and gives Start to [onPadKey] only while it is true.
     */
    fun ownsStart(): Boolean = kbOpen
    private var kbRepeat: String? = null
    private val kbTick = object : Runnable {
        override fun run() { val k = kbRepeat ?: return; kb.press(k); postDelayed(this, KB_REPEAT_MS) }
    }
    private fun keyboardKey(k: String, down: Boolean) {
        val dpad = k == "PADDUP" || k == "PADDDOWN" || k == "PADDLEFT" || k == "PADDRIGHT"
        if (!down) { if (kbRepeat == k) { kbRepeat = null; removeCallbacks(kbTick) }; return }
        kb.press(k)
        if (dpad && kbOpen) { kbRepeat = k; removeCallbacks(kbTick); postDelayed(kbTick, KB_REPEAT_FIRST_MS) }
    }
    private fun openKeyboard() {
        if (kbOpen) return
        kbOpen = true
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
            ?.hideSoftInputFromWindow(search.windowToken, 0)
        kb.open(selectAll = true); kb.visibility = View.VISIBLE       // feat/text-input: opened again, its words selected
    }
    /** [tell] = the player closed it here: the add-on goes back to its own presses (else it already has, or the room was left) */
    private fun closeKeyboard(tell: Boolean) {
        if (!kbOpen) return
        kbOpen = false; kbRepeat = null; removeCallbacks(kbTick)
        kb.visibility = View.GONE
        if (tell && GameInput.tap(context, state.pad, "bmvq", 27)) GameInput.tap(context, state.pad, "bmvq", 17)
    }

    /** the hub shows this room while the addon holds the controller, and goes back after */
    var onController: ((Boolean, String?) -> Unit)? = null      // (on, why it went off: "B", "room", "closed", ...)
    var onLinkPicked: ((String) -> Unit)? = null               // issue 712: the Y menu's Link in Chat (the item's game name)
    /** the 712 follow-up: the Chat room's Link picker: the bags' item names, then worn gear's (the game's own); null before a bags document */
    fun linkNames(): List<String>? =
        if (state.bags.isEmpty() && state.items.isEmpty()) null
        else ChatLinkPick.bagNames(state.items.entries.sortedBy { it.key }.map { it.value }, state.equipped.entries.sortedBy { it.key }.map { it.value })

    /**
     * bags-open1: THE LOOT WINDOW OVER THIS ROOM (Home sets it from each current interact document, BagsLoot.over: capture v21, Bags
     * suspended under the loot window one of its bag items opened). Interact's own loot window is drawn over the room (its dim, its
     * cards, A / X / B as on Home); the room behind shows no tooltip, takes no touch and reads no press, and comes back as it was - the
     * same mode, the same slot - when the loot window closes.
     */
    /**
     * bags-de3 (feat/professions-pass): the Disenchant grid for the Professions room's Make Space (its Disenchant button; the host,
     * after showing this room): its B goes back to Professions (Bags.lua leave("prof")), never Home. No game action
     */
    fun openDeForProf(): Boolean = GameInput.tap(context, state.pad, "bmvq", 27) && GameInput.tap(context, state.pad, "bmvq", DE_PROF_COL)

    var lootOver: Boolean
        get() = state.lootOver
        set(v) {
            if (state.lootOver == v) return
            state.lootOver = v
            android.util.Log.i("WCBAGS", "loot window ${if (v) "over the room (Bags suspended under it)" else "gone: the room is back"}")
            layoutAll()
        }
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = state.lootOver || super.onInterceptTouchEvent(e)
    override fun onTouchEvent(e: MotionEvent): Boolean = state.lootOver || super.onTouchEvent(e)

    /**
     * The room entered / left from the app (touch, the bar; Home calls these on EVERY route into and out of Bags).
     * The user 2026-10-01 (via Home): every room opens the GAME'S OWN WINDOW behind it, "act the EXACT same for all rooms".
     * So, while the addon says its doors are live (bags.gameDoors: built, and not in a fight), ONE tap on the backpack's
     * secure row: col 39 = the game's own open of its bags (whose OnShow then hands the controller over, exactly as the
     * bag key does), col 38 = the game's own close (whose OnHide hands it back, as a non-B leave). Each door is a no-op
     * when it would toggle the wrong way. Otherwise (a fight, an older addon) the old columns: bmvq 29 takes the
     * controller without a window, 30 hands it back.
     */
    fun touchedIn() {
        state.holdAskedAt = android.os.SystemClock.uptimeMillis()
        removeCallbacks(takeCheck)
        if (!take.enter(state.ctlOn)) return
        // the game's bags already open (Bags let go, e.g. freed): the OPEN door would do nothing, so take with col 29
        val open = state.ctl?.optBoolean("open") == true
        if (state.gameDoors && !open) GameInput.tap(context, state.pad, "bag0", 39)
        else GameInput.tap(context, state.pad, "bmvq", 29)
        postDelayed(takeCheck, TAKE_CHECK_MS)
    }

    /**
     * THE TAKE IS CHECKED (Home's consistency pass, 2026-10-06; the user: a room holds the controller the WHOLE time it shows).
     * b74 measured a D-pad Down in this room reaching Home's bar through Spells' router, which steps aside only while the capture
     * has a holder: the room was on screen and nobody held. So when no bags.ctl says on (taken, queued or pending all say on)
     * [TAKE_CHECK_MS] after the take, ONE more take on bmvq 29: Bags' tryTake returns at once when it already holds, and it never
     * opens a game window. Never the bag0 door twice: the door is a toggle, so a late first click plus a second would close it.
     */
    private val take = BagsTake()
    private val takeCheck = Runnable {
        if (!take.check(state.ctlOn)) return@Runnable
        val sent = GameInput.tap(context, state.pad, "bmvq", 29)
        android.util.Log.i("WCBAGS", "touchedIn: no ctl.on after ${TAKE_CHECK_MS} ms (note=${state.ctl?.optString("note")}): " +
            "one more take, bmvq col 29 sent=$sent")
    }

    override fun onDetachedFromWindow() { removeCallbacks(takeCheck); removeCallbacks(staleTick); super.onDetachedFromWindow() }

    /**
     * RC3 (Bags session's condition): B leaves for Home only in mode "grid" with nothing in the hand, no touch drag, no keyboard,
     * while Bags holds the controller; every other mode is a step back (an older add-on without `mode`: false, the old echo route)
     */
    override fun bLeadsHome(): Boolean =
        state.ctlOn && !kbOpen && !state.lootOver && state.drag == null && state.ctl?.optString("mode") == "grid" && state.ctlPick() == null
            && !state.trashOn                                 // bags-trash1: B in destroy mode leaves the mode, not the room

    /** bags-bindbox1: a finger's A ("a") / B ("b") for the Spellbook's Bind box this room hosts (SpellsOverlay): Bags' own touch
     *  A / B (bmvq 31 / 33), which Bags hands to the box. Only while the room holds and the box is up (mode "bindbox") */
    fun boxKey(k: String) {
        if (!state.ctlOn || state.ctl?.optString("mode") != "bindbox") return
        GameInput.tap(context, state.pad, "bmvq", if (k == "a") 31 else 33)
    }

    /**
     * THE ROOM IS LEFT: no more takes for it, AT ONCE, whatever the route does with the close cells below (Home's show(), on every
     * route; RoomHandOver.stops). The user, 2026-11-16: "after opening the bags from the Dpad select, and then pressing be to close has a
     * weird behavior where it reopens again. this is not new". On the B route [touchedOut] waits B_LEAVE_MS (the game's B must not race
     * the bag0 toggle), and the [takeCheck] still armed from the open fired inside that wait: 1476, B 1.08 s after the open, the game's B
     * let go, the check saw no hold at 1.5 s and took again (bmvq 29); its ctl.on brought the room back
     */
    fun stopAsking() {
        removeCallbacks(takeCheck)
        take.stop()
    }

    fun touchedOut() {
        state.holdAskedAt = 0L
        stopAsking()
        // bags-de1: the Disenchant grid waits to take the pad back after a loot pop-up (ctl.resume): the room left now = it never does
        if (!state.ctlOn) { if (state.ctl?.optBoolean("resume") == true) GameInput.tap(context, state.pad, "bmvq", 30); return }
        if (state.gameDoors && state.ctl?.optBoolean("open") == true) GameInput.tap(context, state.pad, "bag0", 38)
        else GameInput.tap(context, state.pad, "bmvq", 30)
    }

    /**
     * Home's generic rule (2026-09-30, tracking's yes under the user's delegation): a CURRENT interact doc names "bags" as
     * the shared capture's holder while this room is not on screen, so Home calls this (at most once per 2 s). ONE tap on
     * Bags' row "bmvq" col 28: the addon lets go of the capture with NO game action -- it never closes the game's bags and
     * never presses anything in the game -- whatever this view's own flags say. True when the tap went out.
     */
    fun freeAgain(): Boolean {
        val sent = GameInput.tap(context, state.pad, "bmvq", 28)
        android.util.Log.i("WCBAGS", "freeAgain: bmvq col 28 (let go, no game action) sent=$sent")
        return sent
    }
    private var ctlOn = false
    private var ctlBaseline = false
    private var useSeen: String? = null
    private var actSeen: String? = null

    private var deNoteSeen = -1
    private var deWhySeen = -1                      // fix/de-stuck: the last `why` logged (WCDE)
    private fun onCtl(c: JSONObject?) {
        val on = c?.optBoolean("on") == true
        // bags-de1: the Disenchant grid's own words, one log line each (the device checks: the pick's sct / scti, the cell's use)
        val dn = c?.optString("note") ?: ""
        if (dn.startsWith("de-") && c != null && c.optInt("seq") != deNoteSeen) {
            deNoteSeen = c.optInt("seq")
            val bk = c.optJSONObject("bulk")
            android.util.Log.i("WCBAGS", "de: $dn n=${bk?.optJSONArray("list")?.length()} sel=${bk?.optInt("sel")} busy=${bk?.optBoolean("busy")} " +
                "pick=${bk?.optBoolean("pick")} cx=${bk?.optJSONObject("cx")} use=${c.optJSONObject("use")}")
        }
        // fix/de-stuck: a Disenchant press refused or sent elsewhere, and why (the add-on's flag names), one WCDE line each
        c?.optJSONObject("bulk")?.optJSONObject("why")?.let { w ->
            DeWhy.line(w, deWhySeen)?.let { android.util.Log.i(DeWhy.TAG, it) }
            deWhySeen = w.optInt("n", deWhySeen)
        }
        if (on != ctlOn) {
            ctlOn = on
            // the addon says why it handed back ("left-B" = the player left with B: the user's ruling, B goes Home)
            val why = c?.optString("note")?.takeIf { it.startsWith("left-") }?.removePrefix("left-")
            onController?.invoke(on, why)
        }
        val u = c?.optJSONObject("use")
        val key = if (c != null && u != null) "${c.optLong("sid")}:${u.optInt("seq")}" else null
        val a = c?.optJSONObject("act")
        val akey = if (c != null && a != null) "${c.optLong("sid")}:${a.optInt("seq")}" else null
        if (!ctlBaseline) {
            ctlBaseline = true; useSeen = key; actSeen = akey
            // fix/de-nothing: the first live document is only a baseline (never a replayed tap); a grid press in it is not tapped - said
            if (c?.optString("mode") == "bulk" && u != null)
                android.util.Log.i(DeWhy.TAG, "de: the first live document's use is only a baseline (not tapped: an earlier press, or one as the app started)")
            return
        }
        if (on && a != null && akey != actSeen) {
            actSeen = akey
            if (a.optString("k") == "search") openKeyboard()
            // bags-voice1: X on Search = the keyboard's voice page (Voice typing off: the keyboard, as A)
            if (a.optString("k") == "voice") { openKeyboard(); kb.startVoice(fromKeys = false) }
            // issue 712: Link in Chat: the item's game name to the Chat composer (the add-on kept its link for Send)
            if (a.optString("k") == "link") a.optString("name").takeIf { it.isNotBlank() }?.let { n -> onLinkPicked?.invoke(n) }
        }
        // the add-on stopped typing (the room left, its 5-minute end): the keyboard goes too
        if (kbOpen && (!on || c?.optString("mode") != "search")) closeKeyboard(false)
        if (!on || u == null || key == useSeen) return
        useSeen = key
        // "Choose an item" (an armor kit / stone / enchant picking its target): worn gear is the secure row binv (the game's /use <slot>)
        // B in "Choose an item": the game's own cancel (binv 19 = /stopspelltarget; SpellStopTargeting is forbidden to add-ons); a bag
        // gear target its own /use cell, binv 20..39 (issue #126, 2026-11-11: the bag cell equipped it instead of disenchanting)
        KitTarget.ofUse(u)?.let { (row, col) ->
            val sent = GameInput.tap(context, state.pad, row, col)
            // fix/de-nothing: a Disenchant press whose tap did not go out says so (WCDE), for the next report
            if (c?.optString("mode") == "bulk") DeWhy.tapLine(row, col, sent)?.let { android.util.Log.i(DeWhy.TAG, it) }
            // bags-de1: the Disenchant grid's A: the cast bar starts from the press (the request's cast time), the game's start takes over
            if (c?.optString("mode") == "bulk" && u.has("ct")) castPredict?.invoke(u.optInt("ct"))
            return
        }
        val bag = u.optInt("bag", -1); val slot = u.optInt("slot", 0)
        if (bag >= 0 && slot >= 1) GameInput.tap(context, state.pad, "bag$bag", slot - 1)
    }

    private fun layoutAll() {
        bar.requestLayout(); bar.invalidate()
        grid.requestLayout(); grid.invalidate()
        ctlLayer.invalidate()
    }

    companion object {
        private fun rule(colour: Int, c: Context) = View(c).apply { setBackgroundColor(colour) }
        const val TAKE_CHECK_MS = 1500L          // touchedIn's take, checked against bags.ctl this long after
        /** the Bags pod: its bag bar's and search box's heights (the bar's buttons [State.POD_B]) */
        const val POD_BAR_H = 64
        const val POD_SEARCH_H = 56
        const val DE_TAP_COL = 9                 // bags-de1: bmvq 27 then this column = the strip's Disenchant icon (Bags.lua DE.TAP_COL)
        const val DE_PROF_COL = 10               // bags-de3: bmvq 27 then this column = the grid for Professions' Make Space (DE.PROF_COL)
        const val TRASH_COL = 11                 // bags-trash1: bmvq 27 then this column = destroy mode on / off (Bags.lua BAR.TRASH_COL)
        const val TRASH_ITEM_COL = 12            // bags-trash1: bmvq 27 then this column = the cursor's item's confirm (BAR.TRASH_ITEM_COL)
        /** the search box's glyphs (A keyboard, X microphone), px */
        const val SEARCH_GLYPH = 40f
        const val KB_REPEAT_FIRST_MS = 280L      // the search keyboard's D-pad repeat, as DirectPad's rooms (DirectPadKeys)
        const val KB_REPEAT_MS = 70L
        const val HOLD_GRACE_MS = 2000L          // a press this soon after touchedIn shows pushed before ctl.on arrives

        /** issue #252: the action word for an item that begins a quest (Bags.lua bags-qstart1 `qstart`) */
        const val START_QUEST = "Start Quest"
        /** bags-open1: the action word for a box, lockbox or clam that opens (Bags.lua `opens`: the game's hasLoot / its open line) */
        const val OPEN = "Open"
        /** bags-open1: a box the game says is Locked (Bags.lua `lockedBox`): shown faint, never tried */
        const val LOCKED = "Locked"

        /**
         * What a right-click on this item does in the game right now -- the ONE action the panel
         * offers. null = no right-click action, so the panel shows no button at all.
         * Pair.second = false when the game would refuse (a vendor will not buy a no-value item).
         */
        fun actionOf(it: JSONObject, ctx: String?): Pair<String, Boolean>? = when (ctx) {
            "merchant" -> if (it.optBoolean("noValue")) "No Sale" to false else "Sell" to true
            "bank", "guildbank" -> "Deposit" to true
            "mail" -> "Attach" to true
            "trade" -> "Trade" to true
            "auction" -> "Auction" to true
            else -> when {
                // issue #252 (bags-qstart1): an item that begins a quest not taken yet - its right-click opens the game's quest page
                it.optBoolean("qstart") -> START_QUEST to true
                it.optBoolean("readable") -> "Read" to true
                // bags-open1: the game's own order for its controller bag (Read, Open, Use); a Locked box is never tried
                it.optBoolean("lockedBox") -> LOCKED to false
                it.optBoolean("opens") -> OPEN to true
                // bags-gear1 (C9): gear before Use: the secure action equips any unworn piece (an on-use trinket too), so X says Equip.
                // An addon older than 46b0d1c sends "INVTYPE_NON_EQUIP_IGNORE" for food and quest items (measured): that is not a slot
                real(it.optString("equip")) && it.optString("equip") != "INVTYPE_NON_EQUIP_IGNORE" -> "Equip" to true
                it.optBoolean("use") -> "Use" to true
                else -> null
            }
        }

        /** a bag (or quiver) item: X equips it on the bag bar (Bags.lua EQ) */
        /** (c) the game's tooltip [t] when it is about [key] (bag slot item), else null: a late one for a slot already left is dropped */
        fun tipOfSlot(t: JSONObject?, key: String): JSONObject? = t?.takeIf { it.optString("key") == key }

        fun isBag(it: JSONObject) = it.optString("equip").let { e -> e == "INVTYPE_BAG" || e == "INVTYPE_QUIVER" }

        /** the game-art slot tile, shared by the grid, the bag bar and the panel */
        fun drawSlot(cv: Canvas, box: RectF, it: JSONObject?, p: Paints,
                     selected: Boolean = false, dimmed: Boolean = false, iconOverride: Int? = null,
                     emptyTexture: String = "ui-backpack-emptyslot") {
            if (it == null && iconOverride == null) {
                val well = Icons.ui(emptyTexture)
                if (well != null) cv.drawBitmap(well, null, box, bmpPaint)
                else cv.drawRoundRect(box, 6f, 6f, p.empty)
                return
            }
            val inset = RectF(box.left + 4f, box.top + 4f, box.right - 4f, box.bottom - 4f)
            val fid = iconOverride ?: it?.let { o -> if (o.has("icon")) o.optInt("icon") else null }
            val icon = Icons.getOrUnknown(fid)
            val iconPaint = when {
                dimmed -> p.dim
                it?.optBoolean("locked") == true -> p.locked   // the game greys an item being moved
                else -> bmpPaint
            }
            if (icon != null) cv.drawBitmap(icon, null, inset, iconPaint)
            else cv.drawRoundRect(inset, 6f, 6f, p.empty)
            if (!dimmed && it != null) {
                val q = if (it.has("quality")) it.optInt("quality", -1) else -1
                if (q >= 2) Icons.ui("whiteiconframe")?.let { b ->       // the game borders uncommon+
                    p.tint.colorFilter = PorterDuffColorFilter(Theme.quality(q), PorterDuff.Mode.MULTIPLY)
                    cv.drawBitmap(b, null, box, p.tint)
                }
                if (it.optString("itype") == "Quest") Icons.ui("ui-icon-questborder")?.let { b ->
                    cv.drawBitmap(b, null, box, bmpPaint)
                }
            }
            // r20 (the user 2026-11-13: "cooldowns on radial slices AND bag slots: dark pie sweep + seconds ... bags always on"): the item's
            // cooldown from the `itemcd` document (ItemCd), the radial's own look clipped to the square slot; held / length unknown = dim
            if (!dimmed && it != null && iconOverride == null) {
                val id = it.optInt("id", 0)
                val left = if (id > 0) ItemCd.left(id) else 0.0
                if (left > 0.0) UiKit.radialCd(cv, inset, left.toFloat(), ItemCd.len(id).toFloat(), 255, inset.width() / 100f)
                else if (id > 0 && ItemCd.dim(id)) UiKit.radialCdDim(cv, inset, 255)
            }
            // bags-qitem2 (the user's pick: "Yes, small marker"): a quest item no quest of the log uses: a small grey dot, top right
            if (!dimmed && iconOverride == null && BagsTrash.questMarked(it)) BagsTrash.questDot(cv, box)
            if (selected) drawGlow(cv, box, p)
            val n = it?.optInt("count", 1) ?: 1
            if (n > 1) drawCount(cv, box, n, p)
            else if (!dimmed && it != null && icon != null) Doll.durability(cv, icon, inset, it)   // a worn-down piece in the bags: its colour
        }

        fun drawGlow(cv: Canvas, box: RectF, p: Paints) {
            // the game's yellow hilite in the theme's focus colour (Classic: as it is; themes, 2026-11-12)
            Icons.ui("checkbuttonhilight")?.let { b -> p.add.colorFilter = UiKit.hiliteFilter(); cv.drawBitmap(b, null, box, p.add); p.add.colorFilter = null }
                ?: run { p.selRim.color = Theme.focusA(255); cv.drawRect(box, p.selRim) }
        }

        /** the game's outlined stack count, bottom right */
        fun drawCount(cv: Canvas, box: RectF, n: Int, p: Paints) {
            p.count.textSize = box.width() * 0.28f
            val tx = box.right - 7f; val ty = box.bottom - 9f
            p.count.style = Paint.Style.STROKE; p.count.strokeWidth = 6f; p.count.color = Color.BLACK
            cv.drawText(Tr.t(n.toString()), tx, ty, p.count)
            p.count.style = Paint.Style.FILL; p.count.color = Color.WHITE
            cv.drawText(Tr.t(n.toString()), tx, ty, p.count)
        }
    }

    /** the paints every drawing piece shares */
    class Paints {
        val empty = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.raised }
        val dim = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = 60 }
        val locked = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) }
        val tint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val add = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
        val selRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Theme.gold; style = Paint.Style.STROKE; strokeWidth = 5f }
        val count = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.RIGHT }
    }

    // ------------------------------------------------------------------ shared state

    class State {
        /** the Bags pod's page width (BagsView.podPage), 0 = the room as ever */
        var podPage = 0f
        val pod: Boolean get() = podPage > 0f
        data class Bag(val id: Int, val slots: Int, val free: Int?, val icon: Int?, val name: String? = null)
        var bags = listOf<Bag>(); var items = HashMap<Long, JSONObject>()
        var equipped = HashMap<Int, JSONObject>()     // worn slot 1..19 -> row
        var equippedDoc: JSONObject? = null           // the whole bags.equipped (ammo + the class flags)
        /** the class can wear a one-hander in the off hand (bags.equipped.dw): a one-hander has two places to go (bags-gear1) */
        val dualWield get() = equippedDoc?.optBoolean("dw") == true
        var ctx: String? = null
        var pad: JSONObject? = null                   // the shared tap pad, as the addon published it
        var combat = false                            // Clean Up is refused in combat
        var gameDoors = false                         // the game's own open / close of the bags can be tapped (bag0 39 / 38)
        var clean = false                             // the "clean view": merged + grouped (off by default)
        /** bags-de1: the strip's Disenchant icon (bags.de: the spell's name, icon, cast time and the finger's column), null = not known */
        var de: JSONObject? = null
        /** bags-de1: a finger on the strip's Disenchant icon (BagsView: bmvq 27, then its column); false = not sent */
        var onDeTap: () -> Boolean = { false }

        /** one tile of the clean view: an item with every stack of it merged */
        data class Merged(val first: JSONObject, val total: Int, val stacks: Int)
        /** clean view groups, in the order they are drawn; junk (poor quality) always last */
        val GROUPS = listOf("Consumables", "Quest", "Trade Goods", "Reagents", "Gear",
                            "Recipes", "Containers", "Other", "Junk")

        fun groupOf(it: JSONObject): String {
            if (it.has("quality") && it.optInt("quality", 1) == 0) return "Junk"
            return when (it.optString("itype")) {
                "Consumable" -> "Consumables"
                "Quest" -> "Quest"
                "Trade Goods", "Tradeskill" -> "Trade Goods"
                "Reagent" -> "Reagents"
                "Armor", "Weapon" -> "Gear"
                "Recipe" -> "Recipes"
                "Container", "Quiver" -> "Containers"
                else -> "Other"
            }
        }

        /** the clean view, from the OPEN bags, each group in bag order of an item's first stack */
        fun merged(): List<Pair<String, List<Merged>>> {
            val byId = LinkedHashMap<Int, Merged>()
            for (b in bags) {
                if (shut(b.id)) continue
                for (s in 1..b.slots) {
                    val it = items[key(b.id, s)] ?: continue
                    val id = it.optInt("id")
                    val n = it.optInt("count", 1).coerceAtLeast(1)
                    val m = byId[id]
                    byId[id] = if (m == null) Merged(it, n, 1) else m.copy(total = m.total + n, stacks = m.stacks + 1)
                }
            }
            val grouped = byId.values.groupBy { groupOf(it.first) }
            return GROUPS.mapNotNull { g -> grouped[g]?.let { g to it } }
        }

        fun mergedOf(id: Int): Merged? {
            var total = 0; var stacks = 0; var first: JSONObject? = null
            for (b in bags) {
                if (shut(b.id)) continue
                for (s in 1..b.slots) {
                    val it = items[key(b.id, s)] ?: continue
                    if (it.optInt("id") != id) continue
                    if (first == null) first = it
                    total += it.optInt("count", 1).coerceAtLeast(1); stacks++
                }
            }
            return first?.let { Merged(it, total, stacks) }
        }

        fun toggleClean() { clean = !clean; onChange() }

        // ---- drag & drop
        /** what is being carried: a bag stack */
        class Drag(val fromBag: Int, val fromSlot: Int, val item: JSONObject, var x: Float, var y: Float)
        var drag: Drag? = null
        var hoverBag = -1; var hoverSlot = -1
        var onDragMove: (Float, Float) -> Unit = { _, _ -> }
        var onDragEnd: (Float, Float) -> Unit = { _, _ -> }

        private fun hasRow(name: String) = pad?.optJSONObject("rows")?.has(name) == true

        /** a drag can only start when the addon has published the rows it needs */
        fun canDragBag(bag: Int) = !clean && BagsMoveRoute.reaches(pad, bag) && hasRow("bmvq")

        fun canDropBag(bag: Int, slot: Int): Boolean {
            val d = drag ?: return false
            if (!BagsMoveRoute.reaches(pad, bag)) return false
            return !(d.fromBag == bag && d.fromSlot == slot)
        }

        fun beginDrag(d: Drag) { drag = d; hoverBag = -1; hoverSlot = -1; overTrashAt = -1L }
        fun endDrag() { drag = null; hoverBag = -1; hoverSlot = -1; overTrashAt = -1L }
        /** bags-trash1: when the dragged item came over the trash can (uptimeMillis; -1 = not over it), and the can on the screen then */
        var overTrashAt = -1L
        var trashAt: RectF? = null
        /** bags-trash1: destroy mode (Bags.lua ctl.trash: the trash can's A / a finger on it) */
        val trashOn get() = ctlOn && ctl?.optBoolean("trash") == true
        /** bags-trash1: the add-on has the trash can (bags.ctl.trash, on or off) and Bags' touch row */
        val trashKnown get() = ctl?.has("trash") == true && hasRow("bmvq")
        /** bags-trash1: a finger on the trash can (BagsView: bmvq 27, then its column); false = not sent */
        var onTrashTap: () -> Boolean = { false }
        /** bags-trash1: the player's level and the game's trivial range (bags.plv / qtr) for a quest item's quest colours */
        var plv: Int? = null
        var qtr = 5

        var query = ""
        val closed = HashSet<Int>()                   // bag ids the player closed; all open by default

        /** the addon's controller state (bags.ctl); off = touch only */
        var ctl: JSONObject? = null
        /**
         * bags-open1 (the user, 2026-11-16: "it should just open the loot menu inside of the bags and then keep the player inside of the bag
         * room"): the loot window a bag item of this room opened holds OVER the room (capture v21: Bags suspended under it, Interact's
         * window drawn over this room, its controls the loot window's). The room shows behind it dimmed: no tooltip, no touch, no press.
         */
        var lootOver = false
        val ctlOn get() = ctl?.optBoolean("on") == true
        /**
         * While the controller holds the bags, the grid shows them as the game has them: every bag,
         * in bag order, one tile per stack -- the order the addon's D-pad walks. The player's own
         * clean view and closed bags come back when the controller is handed back.
         */
        val viewClean get() = clean && !ctlOn
        /**
         * A bag closed in the room. Since 2026-10-09 the ADD-ON keeps the set (bags.ctl.shut, Bags.lua BAR) for every route, the
         * controller's A on the strip and a finger on the bar alike; an older add-on without it: the app's own set, touch only.
         */
        fun shut(id: Int): Boolean {
            val a = ctl?.optJSONArray("shut") ?: return !ctlOn && closed.contains(id)
            for (i in 0 until a.length()) if (a.optInt(i, -1) == id) return true
            return false
        }
        /** the cursor is on the room's top strip (bags.ctl.bar): no grid cursor then */
        val onBar get() = ctlOn && ctl?.optJSONObject("bar") != null
        /** a finger on bag slot (id): the add-on's set (BagsView: bmvq 27, then the bag's column); false = not sent */
        var onShutTap: (Int) -> Boolean = { false }
        private fun at(o: JSONObject?) = o?.let { it.optInt("bag", -1) to it.optInt("slot", -1) }
        /** a bag is being equipped (Bags.lua EQ): choosing its slot, the game working, or the game's bind question */
        val equipping get() = ctlOn && ctl?.optString("mode").let { m -> m == "equip" || m == "equipping" || m == "bindask" }
        fun ctlEq(): JSONObject? = if (equipping) ctl?.optJSONObject("eq") else null
        /** the grid's cursor; none while equipping (it is on the bag bar then) */
        fun ctlCur(): Pair<Int, Int>? = if (ctlOn && !equipping && !onBar) predict.shown ?: at(ctl?.optJSONObject("cur")) else null
        /** (b) the app's copy of the cursor, ahead of the game's documents (BagsCursor) */
        val predict = BagsCursor.Predictor()
        /** bags-tip1: each item's last full tooltip, so no document ever drops a card back to its stand-in (BagsCursor.TipMemory) */
        val tips = BagsCursor.TipMemory()
        /**
         * A document arrived: what is worn ([bags].equipped, when it is a full one) and the game's tooltip in ctl to the memory, while
         * its item is still in its slot (the key's id against the bags here).
         */
        fun noteTip(bags: JSONObject?) {
            bags?.optJSONObject("equipped")?.optJSONArray("slots")?.let { a ->
                tips.worn((0 until a.length()).joinToString(",") { i -> a.optJSONObject(i)?.optInt("id", 0)?.toString() ?: "0" })
            }
            val t = ctl?.optJSONObject("tip") ?: return
            val k = t.optString("key")
            val p = k.split(" ")
            if (p.size != 4 || p[0] != "bag") return
            val b = p[1].toIntOrNull() ?: return; val s = p[2].toIntOrNull() ?: return
            val it = items[key(b, s)] ?: return
            if (it.optInt("id") != p[3].toIntOrNull()) return
            tips.offer(t, k, it.optInt("count", 1))
        }
        /**
         * the game's bags.ctl to the copy: its MOVE counter mv (bags-cur1: +1 only on a D-pad move; an add-on before bags-cur1 has
         * none and its seq stands in), its cursor, the open bags in order, something in the hand
         */
        fun feed(now: Long) {
            val c = ctl
            val grid = ctlOn && c?.optString("mode") == "grid" && !onBar && !equipping
            predict.game(grid, c?.let { it.optInt("mv", it.optInt("seq", -1)) } ?: -1, at(c?.optJSONObject("cur")),
                bags.filter { !shut(it.id) }.map { BagsCursor.Bag(it.id, it.slots) }, c?.has("pick") == true && !c.isNull("pick"), now)
        }
        fun ctlPick(): Pair<Int, Int>? = if (ctlOn) at(ctl?.optJSONObject("pick")) else null
        /** bags-de2: the Disenchant grid let go to the loot pop-up (full bags) and takes the pad back when it closes (Bags.lua lootwait) */
        fun deWaiting(): Boolean = !ctlOn && ctl?.optBoolean("resume") == true && ctl?.optJSONObject("bulk") != null
        /** select whatever the controller's cursor is on (an empty slot = nothing selected) */
        fun follow() {
            val (b, s) = ctlCur() ?: return
            val it = items[key(b, s)]
            if (it == null) { selBag = -1; selSlot = -1; selId = -1 } else { selBag = b; selSlot = s; selId = it.optInt("id") }
        }
        var selBag = -1; var selSlot = -1; var selId = -1
        var onChange: () -> Unit = {}
        /** a TAP on a bag slot (not a drag): the controller's cursor follows the finger (BagsView sends it) */
        var onSlotTap: (Int, Int) -> Unit = { _, _ -> }
        /** the panel's buttons by touch: [col] on Bags' row "bmvq" (31 A, 32 Y, 39 drop what is held) */
        var onCard: (Int) -> Unit = {}
        /** a TAP on bag slot (id) of the bar while a bag is in the hand (BagsView.equipTap) */
        var onEquipSlot: (Int) -> Unit = {}
        /** when the room asked for the controller (touchedIn); a press within HOLD_GRACE_MS shows before the hold's document */
        var holdAskedAt = 0L
        fun holdAsked() = holdAskedAt > 0L && android.os.SystemClock.uptimeMillis() - holdAskedAt < HOLD_GRACE_MS
        private var lastJson = ""

        fun key(bag: Int, slot: Int) = (bag.toLong() shl 16) or slot.toLong()
        fun selected(): JSONObject? = items[key(selBag, selSlot)]

        /** true when anything changed (the 15 s heartbeat re-sends identical bags) */
        fun set(b: JSONObject): Boolean {
            val json = b.toString()
            if (json == lastJson) return false
            lastJson = json
            val list = ArrayList<Bag>()
            val arr = b.optJSONArray("bags") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(Bag(o.optInt("bag"), o.optInt("slots"),
                    if (o.has("free")) o.optInt("free") else null,
                    if (o.has("icon")) o.optInt("icon") else null,
                    o.optString("name").takeIf { n -> real(n) }))
            }
            val map = HashMap<Long, JSONObject>()
            val its = b.optJSONArray("items") ?: JSONArray()
            for (i in 0 until its.length()) {
                val o = its.optJSONObject(i) ?: continue
                map[key(o.optInt("bag"), o.optInt("slot"))] = o
            }
            // an addon older than the per-bag list: one block, sized to what we know
            if (list.isEmpty() && map.isNotEmpty()) list.add(Bag(0, b.optInt("total", 16), null, null))
            val eq = HashMap<Int, JSONObject>()
            b.optJSONObject("equipped")?.optJSONArray("slots")?.let { s ->
                for (i in 0 until s.length()) s.optJSONObject(i)?.let { eq[it.optInt("slot")] = it }
            }
            bags = list; items = map; equipped = eq; equippedDoc = b.optJSONObject("equipped")
            ctx = b.optString("ctx").takeIf { real(it) }
            pad = b.optJSONObject("pad")
            combat = b.optBoolean("combat", false)
            gameDoors = b.optBoolean("gameDoors", false)
            de = b.optJSONObject("de")
            plv = if (b.has("plv")) b.optInt("plv") else null
            qtr = b.optInt("qtr", 5)
            val sel = selected()
            if (sel == null || sel.optInt("id") != selId) { selBag = -1; selSlot = -1; selId = -1 }
            return true
        }

        fun select(bag: Int, slot: Int) {
            val it = items[key(bag, slot)]
            if (it == null || (bag == selBag && slot == selSlot)) { selBag = -1; selSlot = -1; selId = -1 }
            else { selBag = bag; selSlot = slot; selId = it.optInt("id") }
            onChange()
        }

        fun toggle(bag: Int) {
            // the add-on keeps the closed bags (every route the same): the tap goes there, its document redraws the room
            if (ctl?.has("shut") == true && hasRow("bmvq") && onShutTap(bag)) return
            if (!closed.remove(bag)) closed.add(bag)
            if (selBag == bag && closed.contains(bag)) { selBag = -1; selSlot = -1; selId = -1 }
            onChange()
        }
    }

    // ------------------------------------------------------------------ header

    private class Header(c: Context) : View(c) {
        private var free = 0; private var total = 0; private var money: Long? = null
        private val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Theme.gold; textSize = 48f; typeface = Typeface.DEFAULT_BOLD }
        private val pSub by themed { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.textDim; textSize = 34f } }
        private val pMoney = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Theme.text; textSize = 36f; textAlign = Paint.Align.RIGHT }

        fun set(free: Int, total: Int, money: Long?) {
            if (free == this.free && total == this.total && money == this.money) return
            this.free = free; this.total = total; this.money = money; invalidate()
        }

        private fun fonts() {
            UiKit.asTitle(pTitle); UiKit.asBody(pSub); UiKit.asNumber(pMoney)
        }

        override fun onDraw(cv: Canvas) {
            fonts()
            cv.drawColor(Theme.panel)
            val mid = height / 2f
            cv.drawText(Tr.t("Bags"), 22f, mid + 17f, pTitle)
            cv.drawText(Tr.t("$free free of $total"), 22f + pTitle.measureText("Bags") + 36f, mid + 12f, pSub)
            // money the way the game writes it: 2 [silver] 6 [copper], with the game's coins
            val m = money ?: return
            val parts = ArrayList<Pair<Long, String>>()
            val g = m / 10000; val s = (m / 100) % 100; val cp = m % 100
            if (g > 0) parts.add(g to "ui-goldicon")
            if (g > 0 || s > 0) parts.add(s to "ui-silvericon")
            parts.add(cp to "ui-coppericon")
            var x = width - 24f
            for ((amt, coin) in parts.asReversed()) {
                val bmp = Icons.ui(coin)
                if (bmp != null) {
                    x -= 34f; cv.drawBitmap(bmp, null, RectF(x, mid - 17f, x + 34f, mid + 17f), bmpPaint)
                    x -= 8f
                } else {
                    pMoney.color = Theme.dim; cv.drawText(Tr.t(coin.substring(3, 4)), x, mid + 12f, pMoney)
                    x -= 24f; pMoney.color = Theme.text
                }
                cv.drawText(Tr.t(amt.toString()), x, mid + 13f, pMoney)
                x -= pMoney.measureText(amt.toString()) + 18f
            }
        }
    }

    // ------------------------------------------------------------------ bag bar

    /** the game's bag bar: the backpack + 4 bag slots. Tap an equipped bag to open / close it. */
    private class BagBar(c: Context, private val st: State) : View(c) {
        private val p = Paints()
        private val boxes = ArrayList<Pair<RectF, Int>>()
        private val slotIds = listOf(0, 1, 2, 3, 4)
        // the Bags pod: the strip made small ([State.pod]: 56 px buttons, its own margins), else the bottom screen's 96
        private val B: Float get() = if (st.pod) 56f else 96f
        private val G: Float get() = if (st.pod) 6f else 12f
        private val M: Float get() = if (st.pod) 8f else 48f
        private val CTRL_GAP: Float get() = if (st.pod) 12f else 24f
        private val q: Float get() = B / 96f
        private var sortBox = RectF(); private var viewBox = RectF()
        private var sortedAt = 0L
        private val pGlyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 5f; strokeCap = Paint.Cap.ROUND }

        private val slots = HashMap<Int, RectF>()                   // every bag slot drawn, empty ones too (the equip cursor)
        // + the reagent bag; + a slot a bag in the hand could go in (the reagent slot shows while a reagent bag is equipped)
        private fun ids() = (slotIds + st.bags.map { it.id }.filter { it > 4 } + eqIds()).distinct()
        private fun eqIds(): List<Int> {
            val t = st.ctlEq()?.optJSONArray("targets") ?: return emptyList()
            return (0 until t.length()).mapNotNull { t.optJSONObject(it)?.optInt("bag", -1)?.takeIf { b -> b >= 0 } }
        }
        /** a bag slot's square in this view's coordinates, as last drawn */
        fun slotRect(id: Int): RectF? = slots[id]
        /** Clean Up's square, as last drawn */
        fun sortRect(): RectF = RectF(sortBox)
        /** bags-trash1: the trash can's square, as last drawn (bags-trash2: the view toggle's old box, right of Clean Up) */
        fun trashRect(): RectF = RectF(viewBox)
        /** bags-de1: the Disenchant icon's square, as last drawn (empty = not drawn: the spell not known) */
        fun deRect(): RectF = RectF(deBox)
        private var deBox = RectF()

        // a finger on a slot / button pushes it in at once (the kit's press), and it stays in 160 ms after the lift (b116)
        private var pressedId = NONE
        private fun idAt(x: Float, y: Float): Int = when {
            st.equipping -> slots.entries.firstOrNull { it.value.contains(x, y) && it.key in eqIds() }?.key ?: NONE
            sortBox.contains(x, y) -> if (sortLive()) SORT else NONE
            viewBox.contains(x, y) -> if (st.trashKnown) VIEW else NONE         // bags-trash2: VIEW = the trash can
            st.de != null && deBox.contains(x, y) -> DE
            else -> boxes.firstOrNull { it.first.contains(x, y) }?.second ?: NONE
        }
        private companion object { const val NONE = Int.MIN_VALUE; const val SORT = -100; const val VIEW = -101; const val DE = -102 }
        private fun sortLive() = st.pad?.optJSONObject("rows")?.has("bagsort") == true && !st.combat &&
            android.os.SystemClock.uptimeMillis() - sortedAt > 1500

        override fun onMeasure(wSpec: Int, hSpec: Int) {
            val w = M + ids().size * (B + G) + CTRL_GAP + (if (st.de != null) 3 else 2) * (B + G) + G
            setMeasuredDimension(w.toInt(), MeasureSpec.getSize(hSpec))
        }

        override fun onDraw(cv: Canvas) {
            UiKit.asNumber(p.count, shadow = false)          // pGlyph stays: it stands in for button art
            boxes.clear(); slots.clear()
            val y = (height - B) / 2f
            var x = M
            for (id in ids()) {
                val box = RectF(x, y, x + B, y + B); x += B + G
                slots[id] = box
                val bag = st.bags.firstOrNull { it.id == id }
                UiKit.pressed(cv, box, pressedId == id) {
                    if (bag == null) drawSlot(cv, box, null, p, emptyTexture = "ui-paperdoll-slot-bag")   // the game's empty bag slot
                    else {
                        val open = !st.shut(id)
                        // the backpack button is the game's own texture; a bag shows its item's icon
                        val backpack = if (id == 0 && bag.icon == null) Icons.ui("button-backpack-up") else null
                        if (backpack != null) cv.drawBitmap(backpack, null, box, if (open) bmpPaint else p.dim)
                        else Icons.getOrUnknown(bag.icon ?: 133633)?.let { b ->
                            cv.drawBitmap(b, null, RectF(box.left + 4f, box.top + 4f, box.right - 4f, box.bottom - 4f),
                                if (open) bmpPaint else p.dim)
                        }
                        if (open) drawGlow(cv, box, p)
                        bag.free?.let { drawCount(cv, box, it, p) }     // free slots, like the game's backpack button
                    }
                }
                if (bag != null) boxes.add(box to id)
            }
            x += CTRL_GAP - G

            // the game's own CLEAN UP button: runs the game's sort, so the real bags reorder
            sortBox = RectF(x, y, x + B, y + B); x += B + G
            val live = sortLive()
            val art = Icons.ui(if (live) "bags-button-autosort-up" else "bags-button-autosort-down")
            UiKit.pressed(cv, sortBox, pressedId == SORT) {
                if (art != null) cv.drawBitmap(art, null, sortBox, if (live) bmpPaint else p.dim)
                else drawSlot(cv, sortBox, null, p, emptyTexture = "ui-emptyslot")
            }

            // bags-trash1 / bags-trash2 (the user, 2026-12-07: "I still want the sort brush I meant to remove what ever that button to
            // the right of the trash icon is"): the Controller binds' trash can in the old view toggle's box, right of Clean Up; lit in
            // destroy mode or with an item held over it; faint with an add-on that has none. The clean view's toggle is gone
            viewBox = RectF(x, y, x + B, y + B)
            UiKit.pressed(cv, viewBox, pressedId == VIEW) {
                BagsTrash.draw(cv, viewBox, hot = st.trashOn || st.overTrashAt >= 0L, dim = !st.trashKnown)
            }
            // bags-de1 (the user's pick 5a: "A Disenchant icon on the Bags room's top strip"): the spell's own icon in a slot, only while
            // the spell is known; faint in a fight (the grid refuses there); a tap opens the Disenchant grid (no game action)
            val de = st.de
            if (de != null) {
                x += B + G
                deBox = RectF(x, y, x + B, y + B)
                UiKit.pressed(cv, deBox, pressedId == DE) {
                    drawSlot(cv, deBox, null, p, emptyTexture = "ui-emptyslot")
                    Icons.getOrUnknown(if (de.has("i")) de.optInt("i") else null)?.let { b ->
                        cv.drawBitmap(b, null, RectF(deBox.left + 6f, deBox.top + 6f, deBox.right - 6f, deBox.bottom - 6f),
                            if (st.combat) p.dim else bmpPaint)
                    }
                }
            } else deBox = RectF()
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { pressedId = idAt(e.x, e.y); invalidate(); return true }
                MotionEvent.ACTION_MOVE -> { if (pressedId != NONE && idAt(e.x, e.y) != pressedId) { pressedId = NONE; invalidate() }; return true }
                MotionEvent.ACTION_CANCEL -> { pressedId = NONE; invalidate(); return true }
            }
            if (e.actionMasked != MotionEvent.ACTION_UP) return true
            val was = pressedId
            if (was != NONE) postDelayed({ if (pressedId == was) { pressedId = NONE; invalidate() } }, 160L)
            if (st.equipping) {                              // a bag in the hand: a bag slot is its target (BagsView.equipTap)
                slots.entries.firstOrNull { it.value.contains(e.x, e.y) }?.let { st.onEquipSlot(it.key) }
                return true
            }
            when {
                sortBox.contains(e.x, e.y) -> {
                    val row = st.pad?.optJSONObject("rows")?.has("bagsort") == true
                    val live = sortLive()
                    val sent = live && GameInput.tap(context, st.pad, "bagsort", 0)
                    if (sent) {
                        sortedAt = android.os.SystemClock.uptimeMillis()   // 1.5 s: one tap, one sort
                        invalidate(); postDelayed({ invalidate() }, 1550)
                    }
                }
                viewBox.contains(e.x, e.y) -> if (st.trashKnown) st.onTrashTap()     // bags-trash1: destroy mode on / off
                st.de != null && deBox.contains(e.x, e.y) -> st.onDeTap()        // bags-de1: the Disenchant grid
                else -> for ((box, id) in boxes) if (box.contains(e.x, e.y)) { st.toggle(id); break }
            }
            return true
        }
    }

    // ------------------------------------------------------------------ grid

    private class Grid(c: Context, private val st: State) : View(c) {
        private val p = Paints()
        private val tiles = ArrayList<Triple<RectF, Int, Int>>()     // hit box, bag, slot
        private val pRule by themed { Paint().apply { color = Theme.bronzeDim; strokeWidth = 2f } }
        private val pDimOverlay = Paint().apply { color = Color.argb(150, 14, 11, 8) }
        private val pLabel by themed { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.textDim; textSize = 30f } }

        companion object {
            const val COLS = 10          // v3: the room's full width (the addon's D-pad walks the same 10)
            const val GAP = 10f
            const val RULE_H = 22f
            const val GROUP_H = 48f
        }
        private val pGroup = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Theme.textDim; textSize = 26f; typeface = Typeface.DEFAULT_BOLD; letterSpacing = 0.04f }

        /** left: clear of the 41 px back-gesture edge (measured); the Bags pod: its own 12 (no edge there) */
        private val M: Float get() = if (st.pod) 12f else 48f
        private val MR: Float get() = if (st.pod) 12f else 20f
        private fun tileSize(w: Int) = (w - M - MR - (COLS - 1) * GAP) / COLS
        private fun rowsOf(b: State.Bag) = ceil(b.slots / COLS.toDouble()).toInt()
        private fun openBags() = st.bags.filter { !st.shut(it.id) }

        override fun onMeasure(wSpec: Int, hSpec: Int) {
            val w = MeasureSpec.getSize(wSpec)
            val t = tileSize(w)
            var h = 12f
            if (st.viewClean) {
                for ((_, list) in st.merged())
                    h += GROUP_H + ceil(list.size / COLS.toDouble()).toInt() * (t + GAP)
            } else {
                for ((i, b) in openBags().withIndex()) {
                    if (i > 0) h += RULE_H
                    h += rowsOf(b) * (t + GAP)
                }
            }
            setMeasuredDimension(w, maxOf(h.toInt() + 24, MeasureSpec.getSize(hSpec)))
        }

        /**
         * The CLEAN VIEW (user ruling 2026-09-27): one tile per item with every stack merged into
         * the count, no empty slots, grouped with junk last. A tile acts on the item's FIRST stack
         * in bag order -- the game still does everything one stack at a time.
         */
        private fun drawClean(cv: Canvas, t: Float) {
            var y = 12f
            var selBox: RectF? = null
            val groups = st.merged()
            if (groups.isEmpty()) { cv.drawText(Tr.t("nothing in the open bags"), M, y + 50f, pLabel); return }
            for ((name, list) in groups) {
                // a group needs a word: without one the grouping is invisible
                cv.drawText(Tr.t(name), M, y + 30f, pGroup)
                val lx = M + pGroup.measureText(name) + 16f
                cv.drawLine(lx, y + 21f, width - MR, y + 21f, pRule)
                y += GROUP_H
                for ((k, m) in list.withIndex()) {
                    val x = M + (k % COLS) * (t + GAP)
                    val yy = y + (k / COLS) * (t + GAP)
                    val box = RectF(x, yy, x + t, yy + t)
                    val shown = JSONObject(m.first.toString()).put("count", m.total)
                    val miss = st.query.isNotEmpty() && !m.first.optString("name").lowercase().contains(st.query)
                    drawSlot(cv, box, shown, p, dimmed = miss)
                    if (m.first.optInt("id") == st.selId && st.selBag >= 0) selBox = box
                    tiles.add(Triple(box, m.first.optInt("bag"), m.first.optInt("slot")))
                }
                y += ceil(list.size / COLS.toDouble()).toInt() * (t + GAP)
            }
            selBox?.let { UiKit.slotFocus(cv, it) }
        }

        private var focusSeen: Pair<Int, Int>? = null

        private fun fonts() {
            UiKit.asBody(pLabel); UiKit.asBody(pGroup); UiKit.asNumber(p.count, shadow = false)
        }

        override fun onDraw(cv: Canvas) {
            fonts()
            tiles.clear()
            // r20: a cooldown counting on a slot: the seconds move (a redraw a few times a second while any runs; nothing ticks otherwise)
            if (ItemCd.anyRunning()) redrawIn(250L)
            val cur = st.ctlCur(); val pick = st.ctlPick()
            val inHand = st.ctlEq()?.let { it.optInt("bag", -1) to it.optInt("slot", -1) }     // a bag being equipped
            var curBox: RectF? = null
            val t = tileSize(width)
            var y = 12f
            if (st.bags.isEmpty()) { cv.drawText(Tr.t("waiting for your bags"), M, y + 50f, pLabel); return }
            if (st.viewClean) { drawClean(cv, t); return }
            val open = openBags()
            if (open.isEmpty()) { cv.drawText(Tr.t("all bags closed"), M, y + 50f, pLabel); return }
            for ((i, b) in open.withIndex()) {
                if (i > 0) {                                    // a line between bags, not a label
                    cv.drawLine(M, y + RULE_H / 2 - GAP / 2, width - MR, y + RULE_H / 2 - GAP / 2, pRule)
                    y += RULE_H
                }
                for (s in 1..b.slots) {
                    val k = s - 1
                    val x = M + (k % COLS) * (t + GAP)
                    val yy = y + (k / COLS) * (t + GAP)
                    val box = RectF(x, yy, x + t, yy + t)
                    val it = st.items[st.key(b.id, s)]
                    val miss = st.query.isNotEmpty() &&
                        (it == null || !it.optString("name").lowercase().contains(st.query))
                    val d = st.drag
                    val lifted = d != null && d.fromBag == b.id && d.fromSlot == s
                    val picked = (pick != null && pick.first == b.id && pick.second == s) || inHand == (b.id to s)
                    // the slot an item was picked from: the game's locked look (grey), as the SPEC says
                    val shown = if (picked && it != null) JSONObject(it.toString()).put("locked", true) else it
                    // ONE highlight (LATER 19): a touch selection is the controller's gold focus too; with the controller
                    // the cursor is the one frame
                    drawSlot(cv, box, shown, p, dimmed = (miss && it != null) || lifted)
                    if (b.id == st.selBag && s == st.selSlot && d == null && cur == null && inHand == null) curBox = box
                    if (cur != null && cur.first == b.id && cur.second == s) {
                        curBox = box
                        if (cur != focusSeen) {
                            focusSeen = cur
                            val r = android.graphics.Rect(box.left.toInt(), (box.top - GAP).toInt(), box.right.toInt(), (box.bottom + GAP).toInt())
                            post { requestRectangleOnScreen(r, false) }     // the ScrollView brings it into view
                        }
                    }
                    if (miss && it == null) cv.drawRect(box, pDimOverlay)
                    // while dragging: the slot under the finger glows if the item can go there
                    if (d != null && st.hoverBag == b.id && st.hoverSlot == s && st.canDropBag(b.id, s))
                        drawGlow(cv, box, p)
                    tiles.add(Triple(box, b.id, s))
                }
                y += rowsOf(b) * (t + GAP)
            }
            if (cur == null) focusSeen = null
            // UI Art's SPEC: the glow lies outside the slot, so it goes on AFTER the slots round it,
            // and the item in the hand rides on the focused slot's lower right corner, drawn last
            // (the item in the hand is the layer over the room's: on the rightmost column it leaves this view)
            curBox?.let { fb -> UiKit.slotFocus(cv, fb) }
        }

        /** where the drawn slots end, in this view's coordinates (gear's compare goes under it when there is room) */
        fun contentBottom(): Float = tiles.maxOfOrNull { it.first.bottom } ?: 0f

        /** a slot's own square in this view's coordinates, as last drawn (null = not on screen) */
        fun tileRect(bag: Int, slot: Int): RectF? = tiles.firstOrNull { it.second == bag && it.third == slot }?.first

        /** the bag slot under a SCREEN point (drags cross views, so they speak screen coordinates) */
        fun hitRaw(rx: Float, ry: Float): Pair<Int, Int>? {
            if (st.viewClean) return null
            val at = IntArray(2); getLocationOnScreen(at)
            val lx = rx - at[0]; val ly = ry - at[1]
            if (lx < 0 || ly < 0 || lx > width || ly > height) return null
            return tiles.firstOrNull { it.first.contains(lx, ly) }?.let { it.second to it.third }
        }

        // a TAP selects; a swipe scrolls (the ScrollView takes it); a LONG PRESS lifts the item
        private var downX = 0f; private var downY = 0f
        private var rawX = 0f; private var rawY = 0f
        private val slop = ViewConfiguration.get(c).scaledTouchSlop
        private var pressed: Triple<RectF, Int, Int>? = null
        private val lift = Runnable {
            val hit = pressed ?: return@Runnable
            val it = st.items[st.key(hit.second, hit.third)] ?: return@Runnable
            if (!st.canDragBag(hit.second)) {
                return@Runnable
            }
            st.beginDrag(State.Drag(hit.second, hit.third, it, rawX, rawY))
            parent?.requestDisallowInterceptTouchEvent(true)     // the ScrollView must not take it now
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            st.onDragMove(rawX, rawY)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            rawX = e.rawX; rawY = e.rawY
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.x; downY = e.y
                    pressed = tiles.firstOrNull { it.first.contains(e.x, e.y) }
                    if (pressed != null && !st.viewClean) postDelayed(lift, 380)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (st.drag != null) st.onDragMove(e.rawX, e.rawY)
                    else if (abs(e.x - downX) > slop || abs(e.y - downY) > slop) {
                        removeCallbacks(lift)
                        // a SIDEWAYS move off an item lifts it at once (the grid only scrolls
                        // vertically); an up/down move still scrolls
                        val dx = abs(e.x - downX); val dy = abs(e.y - downY)
                        if (pressed != null && !st.viewClean && dx > dy * 1.5f) lift.run()
                        else pressed = null
                    }
                }
                MotionEvent.ACTION_UP -> {
                    removeCallbacks(lift)
                    if (st.drag != null) { st.onDragEnd(e.rawX, e.rawY); return true }
                    if (abs(e.x - downX) <= slop && abs(e.y - downY) <= slop) {
                        val hit = tiles.firstOrNull { it.first.contains(e.x, e.y) }
                        if (hit != null) { st.select(hit.second, hit.third); st.onSlotTap(hit.second, hit.third) }
                        else if (st.selBag >= 0) st.select(st.selBag, st.selSlot)   // tap off a tile: close
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    removeCallbacks(lift)
                    if (st.drag != null) { st.endDrag(); st.onChange() }
                }
            }
            return true
        }
    }
}

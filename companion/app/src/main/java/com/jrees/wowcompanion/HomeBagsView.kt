package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import org.json.JSONObject

/**
 * HOME'S BAGS WIDGET, its view ([HomeBags] is the model; the user's design 2026-12-08: "2 rows for the bags widget. one row for each bag
 * and the secont roll being a item bar that you can scroll for each bag that is open on the top row. touching in the item row places the
 * cursor there with Glyph options"). A module at the foot of the chat's or the map's column (the kit's module edge, [HomeBags.H] tall):
 *  - the bags' row: each bag's icon (the backpack the game's own button) with its free count on it and "used/slots" beside it; the open
 *    bag lit; the glyphs at the row's right end while the cursor is in the widget;
 *  - the item strip: the open bag's items ([BagsView.drawSlot]: quality border, count, ItemCd's cooldown), greyed where A cannot use
 *    the item ([HomeBags.use]); a finger's swipe scrolls it, the cursor keeps itself in view; fades at a cut edge.
 * A tap on a bag opens it; a tap on an item puts the cursor there (never a use: [onEnter] asks the host for the controller); a tap on
 * a glyph chip is that button's press (A: the one use, [onUse]). Y's tooltip is drawn over the page by Home ([drawTip]).
 */
class HomeBagsView(context: Context) : View(context) {
    val state = HomeBags.State()
    var doc: HomeBags.Doc? = null
        set(v) { field = v; state.sync(v, stripW()); invalidate() }
    /** the game's tooltip the Bags room kept for (bag, slot) (CompanionHost: BagsView.keptTip), null = none this session */
    var keptTip: ((Int, Int) -> JSONObject?)? = null
    /** Edit Home is open: an empty widget says its name (so it can be found and placed) */
    var editing = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /** a finger put the cursor in the widget (the host asks for the controller) */
    var onEnter: (() -> Unit)? = null
    /** a glyph chip's press, as the controller's key name ("PAD1" A, "PAD4" Y, "PAD2" B) */
    var onChip: ((String) -> Unit)? = null
    /** the cursor or the open bag moved by a finger (the host redraws the tooltip layer) */
    var onMoved: (() -> Unit)? = null

    private val p = BagsView.Paints()
    private val pBmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pDim = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = 110 }
    private val pGrey = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }); alpha = 150 }
    private val pFade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bagBoxes = ArrayList<RectF>()
    private val chipBoxes = ArrayList<Pair<RectF, String>>()
    /** the item box under the cursor (this view's px), for the tooltip's place; empty = none */
    val cursorBox = RectF()

    fun stripW(): Float = HomeBags.stripW(width.toFloat().takeIf { it > 0f } ?: 600f)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        UiKit.module(c, RectF(0f, 0f, w, h))
        bagBoxes.clear(); chipBoxes.clear(); cursorBox.setEmpty()
        val d = doc
        if (d == null) {
            val t = UiKit.bodyPaint(24f, Theme.textDim).apply { textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(WORD), w / 2f, h / 2f - (t.ascent() + t.descent()) / 2f, t)
            return
        }
        // ---- the bags' row: each bag's icon, its free count on it (the game's backpack button), "used/slots" under it
        var x = HomeBags.stripLeft()
        val top = HomeBags.bagRowTop()
        val wp = UiKit.numberPaint(17f, Theme.textDim).apply { textAlign = Paint.Align.CENTER }
        for ((i, b) in d.bags.withIndex()) {
            val box = RectF(x, top, x + HomeBags.BAG_ICON, top + HomeBags.BAG_ICON)
            val open = i == state.open
            val cell = RectF(box.left - 4f, box.top - 4f, box.right + 4f, box.bottom + HomeBags.BAG_WORDS_H + 2f)
            val backpack = if (b.id == 0 && b.icon == null) Icons.ui("button-backpack-up") else null
            val icon = backpack ?: Icons.getOrUnknown(b.icon)
            if (open) UiKit.selectedRow(c, cell)
            if (icon != null) c.drawBitmap(icon, null, box, if (open) pBmp else pDim) else c.drawRoundRect(box, 6f, 6f, p.empty)
            BagsView.drawCount(c, box, b.free, p)
            wp.color = if (open) Theme.gold else Theme.textDim
            c.drawText(Tr.t("${b.used}/${b.slots}"), box.centerX(), box.bottom + HomeBags.BAG_WORDS_H - 2f, wp)
            if (state.on && state.row == HomeBags.Row.BAGS && open) UiKit.slotFocus(c, box)
            bagBoxes += cell
            x += HomeBags.BAG_ICON + HomeBags.BAG_GAP
        }
        // the glyphs at the row's right end (words shed from the last while they would reach the bags: A's word stays longest)
        val glyphs = state.glyphs(d)
        if (glyphs.isNotEmpty()) {
            val right = w - HomeBags.IN - 10f
            val room = right - (x - HomeBags.BAG_GAP + 12f)
            var words = glyphs.size
            while (words > 0 && hintsWidth(glyphs, words) > room) words--
            drawHints(c, right, top + (HomeBags.BAG_ICON + HomeBags.BAG_WORDS_H) / 2f, glyphs, words)
        }
        // ---- the item strip
        val items = d.itemsOf(state.open)
        val sl = HomeBags.stripLeft(); val sw = stripW()
        val it0 = HomeBags.itemRowTop()
        state.scroll = HomeBags.clampScroll(state.scroll, items.size, sw)
        if (items.isEmpty()) {
            val t = UiKit.bodyPaint(22f, Theme.textDim)
            c.drawText(Tr.t(EMPTY_WORD), sl + 4f, it0 + HomeBags.ITEM / 2f - (t.ascent() + t.descent()) / 2f, t)
        }
        val save = c.save()
        c.clipRect(sl - 2f, it0 - 4f, sl + sw + 2f, it0 + HomeBags.ITEM + 4f)
        var counting = false
        for (i in HomeBags.visible(state.scroll, items.size, sw)) {
            val item = items[i]
            val ix = sl + i * HomeBags.STEP - state.scroll
            val box = RectF(ix, it0, ix + HomeBags.ITEM, it0 + HomeBags.ITEM)
            val ok = HomeBags.use(item, d).ok
            if (!ok) c.saveLayer(RectF(box.left - 2f, box.top - 2f, box.right + 2f, box.bottom + 2f), pGrey)
            BagsView.drawSlot(c, box, item.row, p)
            if (!ok) c.restore()
            if (ItemCd.left(item.id) > 0.0) counting = true
            if (state.on && state.row == HomeBags.Row.ITEMS && i == state.item) { UiKit.slotFocus(c, box); cursorBox.set(box) }
        }
        c.restoreToCount(save)
        // the cut edges: a soft fade into the module's ground where items lie past them
        val max = HomeBags.maxScroll(items.size, sw)
        if (state.scroll > 0.5f) fade(c, sl - 2f, it0, sl + 26f, true)
        if (state.scroll < max - 0.5f) fade(c, sl + sw - 26f, it0, sl + sw + 2f, false)
        if (counting) redrawIn(250L)
    }

    private fun fade(c: Canvas, l: Float, t: Float, r: Float, left: Boolean) {
        val g = Theme.panel
        pFade.shader = android.graphics.LinearGradient(l, 0f, r, 0f,
            if (left) g else Color.argb(0, Color.red(g), Color.green(g), Color.blue(g)),
            if (left) Color.argb(0, Color.red(g), Color.green(g), Color.blue(g)) else g, android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(l, t - 4f, r, t + HomeBags.ITEM + 4f, pFade)
        pFade.shader = null
    }

    private val hintP get() = UiKit.bodyPaint(23f, Theme.text)
    /** the glyphs' width with the first [words] of them worded (the rest a glyph alone) */
    private fun hintsWidth(g: List<Pair<String, String>>, words: Int = g.size): Float {
        val tp = hintP
        return g.withIndex().sumOf { (k, it) -> ((if (k < words) tp.measureText(Tr.t(it.second)) + 8f else 0f) + GLYPH + CHIP_GAP).toDouble() }.toFloat()
    }
    /** the glyphs, right-aligned at [right], the first [words] with their word; each pair a finger's chip ([chipBoxes]); A dimmed
     *  when Home cannot use the item under the cursor */
    private fun drawHints(c: Canvas, right: Float, cy: Float, g: List<Pair<String, String>>, words: Int) {
        val tp = hintP
        val d = doc
        val aOk = d?.let { dd -> state.current(dd)?.let { HomeBags.use(it, dd).ok } } ?: true
        var x = right
        for ((k, pair) in g.withIndex().reversed()) {
            val (glyph, word) = pair
            val dim = glyph == HomeBags.GLYPH_A && !aOk
            val chipR = x
            if (k < words) {
                val t = Tr.t(word)
                tp.color = if (dim) Theme.textDim else Theme.text
                x -= tp.measureText(t)
                c.drawText(t, x, cy - (tp.ascent() + tp.descent()) / 2f, tp)
                x -= 8f
            }
            x -= GLYPH / 2f
            UiKit.pad(c, glyph, x, cy, GLYPH, if (dim) 120 else 255)
            val l = x - GLYPH / 2f
            chipBoxes += RectF(l - 4f, cy - 30f, chipR + 4f, cy + 30f) to HomeBags.KEY_OF.getValue(glyph)
            x = l - CHIP_GAP
        }
    }

    // ---------------------------------------------------------------- Y's tooltip (drawn by Home over the page)

    /** the tooltip Y shows for [it] ({key, lines, cmp?}): the add-on's full answer, else the Bags room's kept one, else the basic lines */
    fun tipOf(it: HomeBags.Item): JSONObject {
        val kept = keptTip?.invoke(it.bag, it.slot)
        val k = listOf(it, doc, kept?.toString())                 // a frame's redraw builds nothing again (the compare is counted once)
        tipMemo?.let { (mk, v) -> if (mk == k) return v }
        val v = HomeBags.tipFor(it, doc?.htip, kept, doc?.worn.orEmpty(), doc?.dualWield == true,
            BagsCompare.Words(empty = Tr.t("Empty"), changes = Tr.t("Stat changes")))
        tipMemo = k to v
        return v
    }
    private var tipMemo: Pair<List<Any?>, JSONObject>? = null

    /**
     * The open tooltip over Home's page, drawn by the SHARED item tooltip ([tips]: TipStack, the Bags room's own; owned by Home, whose
     * page redraws its fade): [ox] / [oy] this view's place on the page, [pageW] / [pageH] the page. It stands over the widget (under it
     * when the widget is in the page's top half), its left at the cursor's item, inside the page. Nothing while it is shut.
     */
    fun drawTip(c: Canvas, tips: TipStack, ox: Float, oy: Float, pageW: Float, pageH: Float): TipStack.Drawn? {
        val it = if (state.tip) doc?.let { d -> state.current(d) } else null
        if (it == null || cursorBox.isEmpty) { tips.forget(); return null }
        val tw = TIP_W.coerceAtMost(pageW - 32f)
        val left = (ox + cursorBox.left).coerceIn(16f, pageW - tw - 16f)
        val above = oy > pageH / 2f
        val top = if (above) 8f else oy + height + 8f
        val bottom = if (above) oy - 8f else pageH - 8f
        val drawn = tips.draw(c, left, if (above) bottom else top, tw, it.name.ifEmpty { "?" }, it.quality, tipOf(it), top, bottom,
            left, compareHeld = false, hint = false)
        return drawn
    }

    // ---------------------------------------------------------------- the finger

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var dragging = false
    private var inStrip = false

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val d = doc
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastX = e.x; dragging = false
                inStrip = e.y >= HomeBags.itemRowTop() - 6f && e.y < HomeBags.itemRowTop() + HomeBags.ITEM + 6f
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (d != null && inStrip && (dragging || kotlin.math.abs(e.x - downX) > SLOP)) {
                    if (!dragging) { dragging = true; parent?.requestDisallowInterceptTouchEvent(true) }
                    val n = d.itemsOf(state.open).size
                    state.scroll = HomeBags.clampScroll(state.scroll - (e.x - lastX), n, stripW())
                    lastX = e.x
                    invalidate(); onMoved?.invoke()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!dragging && d != null && kotlin.math.abs(e.x - downX) < SLOP && kotlin.math.abs(e.y - downY) < SLOP) tap(d, e.x, e.y)
                dragging = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> { dragging = false; return true }
        }
        return true
    }

    private fun tap(d: HomeBags.Doc, x: Float, y: Float) {
        chipBoxes.firstOrNull { it.first.contains(x, y) }?.let { onChip?.invoke(it.second); return }
        val bi = bagBoxes.indexOfFirst { it.contains(x, y) }
        if (bi >= 0) { state.touchBag(bi, d, stripW()); invalidate(); onMoved?.invoke(); return }
        if (y >= HomeBags.itemRowTop() - 6f && y < HomeBags.itemRowTop() + HomeBags.ITEM + 6f) {
            val i = HomeBags.itemAt(x - HomeBags.stripLeft(), state.scroll, d.itemsOf(state.open).size)
            if (i >= 0) {
                val was = state.on
                state.touchItem(i, d, stripW())
                invalidate(); onMoved?.invoke()
                if (!was) onEnter?.invoke()
            }
        }
    }

    /** the off-device tests: the bags' cells, the glyph chips (this view's px) */
    fun bagCells(): List<RectF> = bagBoxes.map { RectF(it) }
    fun chips(): List<Pair<RectF, String>> = chipBoxes.map { RectF(it.first) to it.second }

    companion object {
        const val WORD = "Bags"
        const val EMPTY_WORD = "Empty"
        const val GLYPH = 38f
        const val CHIP_GAP = 12f
        const val SLOP = 24f
        const val TIP_W = 440f
    }
}

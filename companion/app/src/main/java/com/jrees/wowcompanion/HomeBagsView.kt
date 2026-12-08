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
 * HOME'S BAGS WIDGET, its view ([HomeBags] is the model). ONE row (the user's redesign after test 1611: "I dont want both rows to always
 * show, I think I actually want it to all just be one row, when selecting a bag it opens everything in it to its right and hides the
 * other bags. clicking it again closes the bag"), a module at the foot of the chat's or the map's column ([HomeBags.H] tall):
 *  - closed: the bags' icons along the row (the backpack the game's own button), each with its free count on it and "used/slots" under;
 *  - open: the open bag slides to the row's left edge, lit, the other bags fade and slide away, and its items slide in to its right
 *    ([BagsView.drawSlot]: quality border, count, ItemCd's cooldown; greyed where A cannot use the item, [HomeBags.use]) as a strip a
 *    finger's swipe scrolls; a tap on the open bag closes it and the other bags slide back. Fades at the strip's cut edges.
 *  - the glyphs at the row's right end while the cursor is in the widget (the strip makes room for them).
 * A tap on an item puts the cursor there (never a use: [onEnter] asks the host for the controller); a tap on a glyph chip is that
 * button's press (A: the one use). Y's tooltip is drawn over the page by Home ([drawTip]).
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
    private val pGrey = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }); alpha = 150 }
    private val pFade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pSep = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 2f }
    /** the bags' cells a finger can press now (the closed row's every bag, or the open bag alone), with their bag index */
    private val bagHits = ArrayList<Pair<RectF, Int>>()
    private val chipBoxes = ArrayList<Pair<RectF, String>>()
    /** the item box under the cursor (this view's px), for the tooltip's place; empty = none */
    val cursorBox = RectF()

    // ---------------------------------------------------------------- the slides (smooth, nothing jarring: the user's ask)

    /** how open the row looks, 0 (every bag) .. 1 (one bag and its items), eased toward the state's */
    private var openA = 0f
    private var aFrom = 0f
    private var aTo = 0f
    private var aAt = 0L
    /** the bag shown open (kept while the row slides closed) and when its items came in (a bag switched by LB / RB slides them in) */
    private var shownBag = -1
    private var itemsAt = 0L
    private fun now() = android.os.SystemClock.uptimeMillis()
    private fun ease(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)
    /** steps the slides to [t]; true while one still runs (the next frame is asked for) */
    private fun stepSlides(t: Long): Boolean {
        val want = if (state.isOpen) 1f else 0f
        if (want != aTo) { aFrom = openA; aTo = want; aAt = t }
        if (state.isOpen && state.open != shownBag) { if (shownBag >= 0 && openA > 0.99f) itemsAt = t else itemsAt = 0L; shownBag = state.open }
        val k = ((t - aAt).toFloat() / SLIDE_MS).coerceIn(0f, 1f)
        openA = aFrom + (aTo - aFrom) * ease(k)
        if (!state.isOpen && openA <= 0.001f) shownBag = -1
        return k < 1f || (itemsAt > 0L && t - itemsAt < SLIDE_MS)
    }
    private fun itemsIn(t: Long): Float = if (itemsAt == 0L) 1f else ease(((t - itemsAt).toFloat() / SLIDE_MS).coerceIn(0f, 1f))

    /** the glyphs' room at the row's right end now (0 while the cursor is out) */
    private fun hintsReserve(): Float {
        val g = state.glyphs(doc)
        if (g.isEmpty()) return 0f
        return hintsWidth(g, wordsFor(g)) + 6f
    }
    /** how many of [g]'s words fit: the strip keeps two items' room (closed: the bags' row its own) */
    private fun wordsFor(g: List<Pair<String, String>>): Int {
        val w = width.toFloat().takeIf { it > 0f } ?: 600f
        val right = w - HomeBags.IN - 10f
        val d = doc
        val leftEdge = if (state.isOpen || d == null) HomeBags.stripLeft() + 2f * HomeBags.STEP
            else HomeBags.bagX(d.bags.size) - HomeBags.BAG_GAP + 12f
        var words = g.size
        while (words > 0 && hintsWidth(g, words) > right - leftEdge) words--
        return words
    }

    fun stripW(): Float = HomeBags.stripW(width.toFloat().takeIf { it > 0f } ?: 600f, hintsReserve())

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        UiKit.module(c, RectF(0f, 0f, w, h))
        bagHits.clear(); chipBoxes.clear(); cursorBox.setEmpty()
        val d = doc
        if (d == null) {
            val t = UiKit.bodyPaint(24f, Theme.textDim).apply { textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(WORD), w / 2f, h / 2f - (t.ascent() + t.descent()) / 2f, t)
            return
        }
        val t = now()
        val running = stepSlides(t)
        val a = openA
        val top = HomeBags.rowTop()
        val left = HomeBags.rowLeft()
        // ---- the bags: the open one slides to the left edge, the others fade and slide away to the right
        val wp = UiKit.numberPaint(17f, Theme.textDim).apply { textAlign = Paint.Align.CENTER }
        for ((i, b) in d.bags.withIndex()) {
            val closedX = HomeBags.bagX(i)
            val mine = i == shownBag
            val x = if (mine) closedX + (left - closedX) * a else closedX + a * SLIDE_AWAY
            val alpha = if (mine) 255 else ((1f - a) * 255f).toInt()
            if (alpha <= 2) continue
            val cell = RectF(x, top, x + HomeBags.BAG_CELL, top + HomeBags.ITEM)
            val il = x + (HomeBags.BAG_CELL - HomeBags.BAG_ICON) / 2f
            val box = RectF(il, top + 2f, il + HomeBags.BAG_ICON, top + 2f + HomeBags.BAG_ICON)
            val layer = if (alpha < 255) c.saveLayerAlpha(RectF(cell.left - 6f, cell.top - 6f, cell.right + 6f, cell.bottom + 6f), alpha) else -1
            val lit = state.isOpen && i == state.open
            if (lit) UiKit.selectedRow(c, RectF(cell.left - 2f, cell.top - 2f, cell.right + 2f, cell.bottom + 2f))
            val backpack = if (b.id == 0 && b.icon == null) Icons.ui("button-backpack-up") else null
            val icon = backpack ?: Icons.getOrUnknown(b.icon)
            if (icon != null) c.drawBitmap(icon, null, box, pBmp) else c.drawRoundRect(box, 6f, 6f, p.empty)
            BagsView.drawCount(c, box, b.free, p)
            wp.color = if (lit) Theme.gold else Theme.textDim
            c.drawText(Tr.t("${b.used}/${b.slots}"), box.centerX(), box.bottom + HomeBags.BAG_WORDS_H - 1f, wp)
            if (state.on && state.row == HomeBags.Row.BAGS && i == (if (state.isOpen) state.open else state.bag)) UiKit.slotFocus(c, box)
            if (layer >= 0) c.restoreToCount(layer)
        }
        // what a finger presses: the state's row, not the slide's (a tap mid-slide means what the row is becoming)
        if (state.isOpen) bagHits += RectF(left, top, left + HomeBags.BAG_CELL, top + HomeBags.ITEM) to state.open
        else for (i in d.bags.indices) { val x = HomeBags.bagX(i); bagHits += RectF(x, top, x + HomeBags.BAG_CELL, top + HomeBags.ITEM) to i }
        // ---- the glyphs at the row's right end (words shed from the last while they would crowd the row: A's word stays longest)
        val glyphs = state.glyphs(d)
        if (glyphs.isNotEmpty()) drawHints(c, w - HomeBags.IN - 10f, top + HomeBags.ITEM / 2f, glyphs, wordsFor(glyphs))
        // ---- the open bag's items, sliding in to its right
        if (shownBag >= 0 && a > 0.01f) {
            val items = d.itemsOf(shownBag)
            val sl = HomeBags.stripLeft(); val sw = stripW()
            val e = minOf(a, itemsIn(t))
            val dx = -(1f - e) * ITEMS_SLIDE
            val ia = (e * 255f).toInt()
            pSep.color = Theme.gold; pSep.alpha = (a * 90f).toInt()
            c.drawLine(sl - HomeBags.SEP / 2f, top + 8f, sl - HomeBags.SEP / 2f, top + HomeBags.ITEM - 8f, pSep)
            if (state.isOpen) state.scroll = HomeBags.clampScroll(state.scroll, items.size, sw)
            // the glyphs came in and took the strip's right end: the cursor's item kept whole in what is left
            if (state.isOpen && state.on && state.row == HomeBags.Row.ITEMS && !dragging)
                state.scroll = HomeBags.keepInView(state.item, state.scroll, items.size, sw)
            val save = c.save()
            c.clipRect(sl - 2f, top - 4f, sl + sw + 2f, top + HomeBags.ITEM + 4f)
            val layer = if (ia < 255) c.saveLayerAlpha(RectF(sl - 2f, top - 4f, sl + sw + 2f, top + HomeBags.ITEM + 4f), ia) else -1
            if (items.isEmpty()) {
                val tp = UiKit.bodyPaint(22f, Theme.textDim)
                c.drawText(Tr.t(EMPTY_WORD), sl + 8f + dx, top + HomeBags.ITEM / 2f - (tp.ascent() + tp.descent()) / 2f, tp)
            }
            var counting = false
            for (i in HomeBags.visible(state.scroll, items.size, sw)) {
                val item = items[i]
                val ix = sl + i * HomeBags.STEP - state.scroll + dx
                val box = RectF(ix, top, ix + HomeBags.ITEM, top + HomeBags.ITEM)
                val ok = HomeBags.use(item, d).ok
                if (!ok) c.saveLayer(RectF(box.left - 2f, box.top - 2f, box.right + 2f, box.bottom + 2f), pGrey)
                BagsView.drawSlot(c, box, item.row, p)
                if (!ok) c.restore()
                if (ItemCd.left(item.id) > 0.0) counting = true
                if (state.on && state.row == HomeBags.Row.ITEMS && state.isOpen && i == state.item) { UiKit.slotFocus(c, box); cursorBox.set(box) }
            }
            if (layer >= 0) c.restoreToCount(layer)
            c.restoreToCount(save)
            // the cut edges: a soft fade into the module's ground where items lie past them
            val max = HomeBags.maxScroll(items.size, sw)
            if (state.scroll > 0.5f) fade(c, sl - 2f, top, sl + 26f, true)
            if (state.scroll < max - 0.5f) fade(c, sl + sw - 26f, top, sl + sw + 2f, false)
            if (counting) redrawIn(250L)
        }
        if (running) postInvalidateOnAnimation()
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
                inStrip = state.isOpen && e.x >= HomeBags.stripLeft() - 4f && e.y >= HomeBags.rowTop() - 8f &&
                    e.y < HomeBags.rowTop() + HomeBags.ITEM + 8f
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (d != null && inStrip && state.isOpen && (dragging || kotlin.math.abs(e.x - downX) > SLOP)) {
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
        bagHits.firstOrNull { it.first.contains(x, y) }?.let { (_, i) ->
            state.touchBag(i, d, stripW()); invalidate(); onMoved?.invoke(); return
        }
        if (state.isOpen && x >= HomeBags.stripLeft() - 4f && y >= HomeBags.rowTop() - 8f && y < HomeBags.rowTop() + HomeBags.ITEM + 8f) {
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
    /** the bags' cells a finger can press now, in bag order (closed: every bag; open: the open one alone) */
    fun bagCells(): List<RectF> = bagHits.map { RectF(it.first) }
    /** the bag index each of [bagCells] presses */
    fun bagCellIds(): List<Int> = bagHits.map { it.second }
    /** the slides are at rest (the tests' shots) */
    val sliding: Boolean get() = kotlin.math.abs(openA - aTo) > 0.001f || (itemsAt > 0L && now() - itemsAt < SLIDE_MS)
    fun chips(): List<Pair<RectF, String>> = chipBoxes.map { RectF(it.first) to it.second }

    companion object {
        const val WORD = "Bags"
        const val EMPTY_WORD = "Empty"
        const val GLYPH = 38f
        const val CHIP_GAP = 12f
        const val SLOP = 24f
        const val TIP_W = 440f
        /** the slides: how long, how far the hidden bags slide away, how far the items slide in from */
        const val SLIDE_MS = 220L
        const val SLIDE_AWAY = 28f
        const val ITEMS_SLIDE = 48f
    }
}

package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import android.text.TextUtils

/**
 * "CHOOSE YOUR LOOK", over the Character room: what this race, sex and class may choose on the left, its choices in the middle (small
 * pictures made while the game was closed, the game's colours, or its names), the figure as last drawn on the right. Nothing is drawn or
 * read from the game here, so the figure itself follows after the game has closed, and the page says so. A choice is kept at once.
 * The D-pad and A, L / R for the next part, or a finger; B closes. Holds no View; UI thread.
 */
class FigurePick(options: List<FigureRules.Option>, chosen: List<Int>, private val sheet: Bitmap?, sheetOf: List<Int>,
                 private val keep: (List<Int>) -> Unit) {
    /** what can be chosen: one allowed choice is none */
    val options = options.filter { it.choices.size > 1 }
    private val all = options
    private val heads = sheetOf.withIndex().associate { it.value to it.index }
    /** one choice per option of the game, also those with only one */
    var face = FigureFace.full(options, chosen); private set

    enum class Zone { PARTS, GRID, BUTTONS }
    var zone = Zone.PARTS; private set
    /** the part shown, the cell and the button the cursor is on */
    var part = 0; private set
    var cell = 0; private set
    private var button = 0

    private enum class Kind { HEADS, COLOURS, NAMES }
    private fun kind(o: FigureRules.Option): Kind = when {
        o.choices.any { it in heads } -> Kind.HEADS
        o.choices.indices.all { FigureFace.colour(o, it) != null } -> Kind.COLOURS
        else -> Kind.NAMES
    }
    private fun across(o: FigureRules.Option) = if (kind(o) == Kind.NAMES) 2 else 4
    private fun picked(o: FigureRules.Option) = o.choices.indexOfFirst { it in face }

    // ---------------------------------------------------------------- the pad

    /** true = the page is done: the room closes it */
    fun key(k: String): Boolean {
        val o = options.getOrNull(part) ?: return true
        val n = o.choices.size; val w = across(o)
        when (k) {
            "PAD2" -> return true
            "PAD1" -> when (zone) { Zone.PARTS -> enter(); Zone.GRID -> pick(cell); Zone.BUTTONS -> return press(button) }
            "PADDUP" -> when (zone) { Zone.PARTS -> show(part - 1); Zone.GRID -> if (cell >= w) land(cell - w); Zone.BUTTONS -> button = 0 }
            "PADDDOWN" -> when (zone) {
                Zone.PARTS -> show(part + 1)
                Zone.GRID -> if (cell / w < (n - 1) / w) land(minOf(cell + w, n - 1))
                Zone.BUTTONS -> button = 1
            }
            "PADDLEFT" -> when (zone) { Zone.PARTS -> {}; Zone.GRID -> if (cell % w == 0) zone = Zone.PARTS else land(cell - 1); Zone.BUTTONS -> enter() }
            "PADDRIGHT" -> when (zone) {
                Zone.PARTS -> enter()
                Zone.GRID -> if (cell % w == w - 1 || cell == n - 1) { zone = Zone.BUTTONS; button = 0 } else land(cell + 1)
                Zone.BUTTONS -> {}
            }
        }
        return false
    }
    /** L / R: the part before / after, from wherever the cursor is */
    fun step(right: Boolean) { show(part + if (right) 1 else -1) }

    private fun enter() { zone = Zone.GRID; land(picked(options[part]).coerceAtLeast(0)) }
    private fun land(i: Int) { cell = i; follow = true }
    private fun show(i: Int) {
        if (i !in options.indices || i == part) return
        part = i; scroll = 0f; land(picked(options[i]).coerceAtLeast(0))
    }
    private fun pick(i: Int) {
        val o = options[part]; val c = o.choices.getOrNull(i) ?: return
        val at = all.indexOf(o)
        if (face[at] == c) return
        face = face.toMutableList().also { it[at] = c }
        keep(face)
    }
    /** Done keeps the face also when nothing was changed: it is the player's then. Reset = never chosen */
    private fun press(i: Int): Boolean {
        if (i == 0) { keep(face); return true }
        face = FigureFace.full(all, emptyList()); keep(emptyList()); land(picked(options[part]).coerceAtLeast(0))
        return false
    }

    // ---------------------------------------------------------------- a finger (the room's page coordinates)

    private val hits = ArrayList<Pair<RectF, () -> Boolean>>()
    private var lastY = 0f; private var downY = 0f; private var drag = false
    fun down(x: Float, y: Float) { downY = y; lastY = y; drag = false; inGrid = grid.contains(x, y) }
    private var inGrid = false
    fun move(y: Float) {
        if (!drag && Math.abs(y - downY) > SLOP) drag = true
        if (drag && inGrid) scroll = (scroll - (y - lastY)).coerceIn(0f, over)
        lastY = y
    }
    /** true = the page is done */
    fun up(x: Float, y: Float): Boolean = !drag && hits.lastOrNull { it.first.contains(x, y) }?.second?.invoke() == true

    // ---------------------------------------------------------------- drawing

    private val grid = RectF()
    private var scroll = 0f
    private var over = 0f
    private var follow = true                       // the cursor's cell is brought into view once

    /** over the room's page ([w] x [h], the view's top is [above] px higher); [figure] as last drawn; [waits] = it is not this face yet */
    fun draw(c: Canvas, w: Float, h: Float, above: Float, figure: Bitmap?, waits: Boolean, cursor: Boolean) {
        hits.clear()
        val o = options.getOrNull(part) ?: return
        UiKit.cover(c, RectF(0f, -above, w, h), 0.8f)
        val inner = UiKit.menu(c, RectF(14f, 8f - above, w - 14f, h - 66f), solid = true)
        c.drawText(Tr.t(FigurePane.CHOOSE), inner.left + 16f, inner.top + 44f, UiKit.titlePaint(34f, Theme.gold))
        val top = inner.top + 66f
        val a = RectF(inner.left + 6f, top, inner.left + 326f, inner.bottom - 6f)
        val f = RectF(inner.right - 316f, top, inner.right - 8f, inner.bottom - 6f)
        grid.set(a.right + 18f, top, f.left - 18f, inner.bottom - 6f)
        parts(c, a, cursor)
        cells(c, o, cursor)
        right(c, f, figure, waits, cursor)
        UiKit.hints(c, w - 30f, h - 33f, UiKit.okGlyph() to "Choose", UiKit.backGlyph() to "Back")
        hits.add(RectF(w - 170f, h - 66f, w, h) to { true })
    }

    private fun parts(c: Canvas, r: RectF, cursor: Boolean) {
        val fit = (r.height() / MIN_ROW).toInt().coerceAtLeast(1)
        val rowH = minOf(66f, r.height() / minOf(options.size, fit))
        val first = (part - fit + 2).coerceIn(0, maxOf(0, options.size - fit))
        for (i in first until minOf(first + fit, options.size)) {
            val o = options[i]; val y = r.top + (i - first) * rowH
            val row = RectF(r.left, y + 2f, r.right, y + rowH - 2f)
            if (i == part) { pFill.shader = null; pFill.color = Color.argb(70, 200, 160, 70); c.drawRect(row, pFill) }
            if (cursor && zone == Zone.PARTS && i == part) UiKit.focus(c, row)
            val at = picked(o)
            val two = FigureFace.colour(o, at)
            val end = row.right - 12f
            if (two != null) RectF(end - 40f, row.centerY() - 14f, end, row.centerY() + 14f).let { swatch(c, it, two); pLine.color = Theme.dim; pLine.strokeWidth = 1.5f; c.drawRect(it, pLine) }
            else word(c, "${at + 1}", end - 20f, row.centerY(), 40f, 24f, Theme.dim)
            val p = UiKit.bodyPaint(26f, if (i == part) Theme.gold else Theme.text)
            c.drawText(TextUtils.ellipsize(o.name.ifEmpty { "${i + 1}" }, TextPaint(p), end - 54f - row.left - 14f, TextUtils.TruncateAt.END).toString(),
                row.left + 14f, row.centerY() - (p.ascent() + p.descent()) / 2f, p)
            hits.add(row to { show(i); zone = Zone.PARTS; false })
        }
    }

    private fun cells(c: Canvas, o: FigureRules.Option, cursor: Boolean) {
        val k = kind(o); val n = across(o)
        val cw = grid.width() / n
        val ch = when (k) { Kind.HEADS -> minOf(cw, 150f) + 34f; Kind.COLOURS -> 104f; Kind.NAMES -> 78f }
        // faces without their pictures yet (the player closed the app before they were made): numbers, and why
        val note = k == Kind.NAMES && sheet == null && FigureFace.pictured(o)
        val area = RectF(grid.left, grid.top, grid.right, grid.bottom - if (note) 44f else 0f)
        val rows = (o.choices.size + n - 1) / n
        over = maxOf(0f, rows * ch - area.height())
        if (follow) {
            follow = false
            val y = cell / n * ch
            if (y < scroll) scroll = y else if (y + ch > scroll + area.height()) scroll = y + ch - area.height()
        }
        scroll = scroll.coerceIn(0f, over)
        val at = picked(o)
        c.save(); c.clipRect(area.left - 6f, area.top, area.right + 6f, area.bottom)
        for ((i, id) in o.choices.withIndex()) {
            val r = RectF(area.left + i % n * cw + 4f, area.top + i / n * ch - scroll + 4f, area.left + (i % n + 1) * cw - 4f, area.top + (i / n + 1) * ch - scroll - 4f)
            if (r.bottom < area.top || r.top > area.bottom) continue
            val own = o.names.getOrElse(i) { "" }
            val label = if (k == Kind.COLOURS || own.isEmpty()) "${i + 1}" else own
            val colour = if (i == at) Theme.gold else Theme.text
            val here = cursor && zone == Zone.GRID && i == cell             // drawn first: its gold must not colour what is looked at
            when (k) {
                Kind.HEADS -> {
                    val pic = RectF(r.left, r.top, r.right, r.bottom - 30f)
                    ground(c, pic); if (here) UiKit.focus(c, r)
                    val s = minOf(pic.width(), pic.height()) / 2f
                    val h = heads[id]
                    if (h != null && sheet != null) {
                        from.set(h % FigureFace.ACROSS * FigureFace.PX, h / FigureFace.ACROSS * FigureFace.PX, (h % FigureFace.ACROSS + 1) * FigureFace.PX, (h / FigureFace.ACROSS + 1) * FigureFace.PX)
                        c.drawBitmap(sheet, from, RectF(pic.centerX() - s, pic.bottom - 2 * s, pic.centerX() + s, pic.bottom), pBmp)
                    }
                    frame(c, pic, i == at)
                    word(c, label, r.centerX(), r.bottom - 13f, r.width() - 4f, 22f, colour)
                }
                Kind.COLOURS -> {
                    val pic = RectF(r.left, r.top, r.right, r.bottom - 30f)
                    if (here) UiKit.focus(c, r)
                    FigureFace.colour(o, i)?.let { swatch(c, pic, it) }
                    frame(c, pic, i == at)
                    word(c, label, r.centerX(), r.bottom - 13f, r.width() - 4f, 22f, colour)
                }
                Kind.NAMES -> { ground(c, r); if (here) UiKit.focus(c, r); frame(c, r, i == at); word(c, label, r.centerX(), r.centerY(), r.width() - 24f, 26f, colour) }
            }
            val box = RectF(r)
            if (box.intersect(area)) hits.add(box to { zone = Zone.GRID; cell = i; pick(i); false })
        }
        c.restore()
        if (over > 0f) UiKit.scrollBar(c, RectF(area.right + 4f, area.top, area.right + 16f, area.bottom), scroll / (rows * ch), (scroll + area.height()) / (rows * ch))
        if (note) word(c, Tr.t(LATER), grid.centerX(), grid.bottom - 20f, grid.width(), 24f, Theme.dim)
    }

    private fun right(c: Canvas, r: RectF, figure: Bitmap?, waits: Boolean, cursor: Boolean) {
        val done = RectF(r.left, r.bottom - 152f, r.right, r.bottom - 80f)
        val reset = RectF(r.left, r.bottom - 72f, r.right, r.bottom)
        val box = RectF(r.left, r.top, r.right, done.top - 58f)
        ground(c, box)
        if (figure != null) {
            val k = minOf((box.width() - 12f) / figure.width, (box.height() - 12f) / figure.height)
            val w = figure.width * k / 2f; val h = figure.height * k / 2f
            c.drawBitmap(figure, null, RectF(box.centerX() - w, box.centerY() - h, box.centerX() + w, box.centerY() + h), pBmp)
        }
        frame(c, box, false)
        // with no picture at all the reason, not a promise
        if (waits || figure == null) word(c, Tr.t(if (waits) FigurePane.UPDATES else FigureSays.line ?: FigurePane.UPDATES), r.centerX(), box.bottom + 28f, r.width(), 24f, Theme.gold)
        UiKit.button(c, done, "Done"); UiKit.button(c, reset, "Reset")
        if (cursor && zone == Zone.BUTTONS) UiKit.focus(c, if (button == 0) done else reset)
        hits.add(done to { press(0) }); hits.add(reset to { press(1) })
    }

    /** centred words, smaller before they are cut */
    private fun word(c: Canvas, t: String, x: Float, y: Float, room: Float, size: Float, colour: Int) {
        val p = UiKit.bodyPaint(size, colour)
        val w = p.measureText(t)
        if (w > room) p.textSize = maxOf(size * room / w, 15f)
        val s = TextUtils.ellipsize(t, TextPaint(p), room, TextUtils.TruncateAt.END).toString()
        p.textAlign = Paint.Align.CENTER
        c.drawText(s, x, y - (p.ascent() + p.descent()) / 2f, p)
    }

    private fun swatch(c: Canvas, r: RectF, two: Pair<Int, Int>) {
        pFill.shader = null
        pFill.color = two.first; c.drawRect(r, pFill)
        if (two.second != two.first) { pFill.color = two.second; c.drawRect(r.centerX(), r.top, r.right, r.bottom, pFill) }
    }
    /** light enough for black fur, dark enough for white hair */
    private fun ground(c: Canvas, r: RectF) {
        pFill.color = Color.BLACK
        pFill.shader = LinearGradient(0f, r.top, 0f, r.bottom, 0xFF6E6251.toInt(), 0xFF3B3329.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(r, pFill)
        pFill.shader = null
    }
    private fun frame(c: Canvas, r: RectF, on: Boolean) {
        pLine.color = if (on) Theme.gold else Color.rgb(60, 48, 26); pLine.strokeWidth = if (on) 4f else 1.5f
        c.drawRect(r, pLine)
        if (on) UiKit.tex("icon_check")?.let { c.drawBitmap(it, null, RectF(r.right - 34f, r.top + 4f, r.right - 4f, r.top + 34f), pBmp) }
    }

    private val from = Rect()
    private val pFill = Paint()
    private val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val pBmp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    companion object {
        const val LATER = "Pictures come the next time you start the game"
        private const val SLOP = 14f
        private const val MIN_ROW = 50f
    }
}

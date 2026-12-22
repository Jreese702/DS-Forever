package com.jrees.wowcompanion

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * THE QUESTIE TAB, DRAWN ([QuestieTab] is its model and controller; QuestsView owns the room). Under the room's tab row: the view row
 * (Quest chains, Completed n, Available here n, Zone progress) as the game's tabs, the cursor's gold arrows on it while it stands there;
 * under it the Quests room's two panes - the list on the left (57 %), the selection's details on the right with the A button pinned at
 * the bottom. Quest and zone names are drawn as the game (or QuestieDB) gives them, never through Tr.t; ours go through Tr.t.
 */
class QuestiePane {
    /** what a touch reaches: rows ([rowHits]: a row key, a chain step "s:<i>"), the view chips ([subHits]) and the buttons ([btnHits]:
     *  the key they press, PAD1 / PAD2) */
    val rowHits = ArrayList<Pair<RectF, String>>()
    val subHits = ArrayList<Pair<RectF, QuestieTab.View>>()
    val btnHits = ArrayList<Pair<RectF, String>>()
    /** glyph -> key of the enabled button drawn with it (the press feedback) */
    val glyphHits = HashMap<String, String>()
    private val scroll = HashMap<QuestieTab.View, Float>()
    private var stepScroll = 0f
    private var followSel: String? = null
    private var followView: QuestieTab.View? = null
    private var dragged = false

    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; strokeJoin = Paint.Join.ROUND }
    private fun body(size: Float, colour: Int) = TextPaint(UiKit.bodyPaint(size, colour))
    private fun title(size: Float, colour: Int) = TextPaint(UiKit.titlePaint(size, colour))

    /** the game's words: ellipsized, never Tr.t */
    private fun theirs(c: Canvas, s: String, x: Float, y: Float, p: TextPaint, w: Float) {
        c.drawText(TextUtils.ellipsize(s, p, max(10f, w), TextUtils.TruncateAt.END).toString(), x, y, p)
    }
    /** our words: Tr.t, ellipsized */
    private fun ours(c: Canvas, s: String, x: Float, y: Float, p: TextPaint, w: Float = 2000f) {
        c.drawText(TextUtils.ellipsize(Tr.t(s), p, max(10f, w), TextUtils.TruncateAt.END).toString(), x, y, p)
    }

    /**
     * one frame: [glyphs] the controller's glyphs show (the room holds it, the cursor is not on the room's tab row); [quiet] the cursor is
     * on the room's tab row; [plv] the player's level (difficulty colours); [dist] yards and bearing to a point of a map (null: not here)
     */
    class Frame(val book: QuestieTab.Book, val cur: QuestieTab.Cursor, val glyphs: Boolean, val pressed: String, val quiet: Boolean,
                val plv: Int, val dist: (map: Int, x: Double, y: Double) -> Pair<Double, Double?>?)

    fun scrollBy(dy: Float, view: QuestieTab.View, inSteps: Boolean) {
        if (inSteps) stepScroll += dy else { scroll[view] = (scroll[view] ?: 0f) + dy; dragged = true }
    }

    fun draw(c: Canvas, w: Float, h: Float, top: Float, f: Frame) {
        rowHits.clear(); subHits.clear(); btnHits.clear(); glyphHits.clear()
        val split = kotlin.math.floor(w * 0.57f)
        UiKit.pane(c, RectF(0f, top, split, h)); UiKit.pane(c, RectF(split, top, w, h), right = true)
        drawViews(c, w, top, f)
        val y0 = top + SUB_H
        pFill.color = Theme.bronzeDim; c.drawRect(0f, y0 - 1f, w, y0, pFill)
        val b = f.book
        if (b.reading || b.set < 0) {
            ours(c, if (b.reading) QuestieTab.READING else QuestieTab.WAITING, 22f, y0 + 48f, body(22f, Theme.dim))
            return
        }
        val rows = b.rows(f.cur.view)
        if (rows.isEmpty()) {
            val words = when (f.cur.view) {
                QuestieTab.View.CHAINS -> QuestieTab.NO_CHAINS
                QuestieTab.View.DONE -> QuestieTab.NONE_DONE
                QuestieTab.View.HERE -> QuestieTab.NONE_HERE
                QuestieTab.View.ZONES -> QuestieTab.NO_ZONES
            }
            ours(c, words, 22f, y0 + 48f, body(22f, Theme.dim), split - 44f)
            drawBar(c, split + 1f, h - ACTIONS_H, w, h, f, null)
            return
        }
        drawList(c, 0f, y0, split, h, rows, f)
        pFill.color = Theme.bronzeDim; c.drawRect(split, y0, split + 1f, h, pFill)
        val sel = rows.firstOrNull { it.key == f.cur.sel(f.cur.view) }
        drawDetail(c, split + 1f, y0, w, h, sel, f)
    }

    // ---------------------------------------------------------------- the view row
    private fun drawViews(c: Canvas, w: Float, top: Float, f: Frame) {
        val views = QuestieTab.View.values()
        var x = 16f
        val tp = body(24f, Color.WHITE)
        for (v in views) {
            val n = QuestieTab.count(f.book, v)
            val label = Tr.t(v.word)
            val tw = tp.measureText(label) + (if (n != null) tp.measureText(" $n") + 8f else 0f) + 48f
            val r = RectF(x, top + 6f, min(x + tw, w - 16f), top + SUB_H - 6f)
            val active = v == f.cur.view
            UiKit.tab(c, r, label, active, count = n ?: 0, cursor = f.cur.onSub && active && !f.quiet, textSize = 24f)
            if (f.cur.onSub && active && f.glyphs) UiKit.moveArrows(c, r, left = v.ordinal > 0, right = v.ordinal < views.size - 1, words = false)
            subHits.add(r to v)
            x = r.right + 40f
        }
    }

    // ---------------------------------------------------------------- the list
    private fun rowH(r: QuestieTab.Row): Float = if (r is QuestieTab.Row.Head) HEAD_H else ROW_H

    private fun drawList(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, rows: List<QuestieTab.Row>, f: Frame) {
        val v = f.cur.view
        val sel = f.cur.sel(v)
        val follow = sel != followSel || v != followView || !dragged
        if (sel != followSel || v != followView) { followSel = sel; followView = v; dragged = false }
        var s = scroll[v] ?: 0f
        var y = 0f
        var content = 0f
        for (r in rows) {
            val hh = rowH(r) + (if (r.key == sel) 2 * SEL_GAP else 0f)
            if (follow && r.key == sel) {
                if (y < s) s = y
                if (y + hh > s + (y1 - y0)) s = y + hh - (y1 - y0)
            }
            y += hh
        }
        content = y + 12f
        s = s.coerceIn(0f, max(0f, content - (y1 - y0)))
        scroll[v] = s
        c.save(); c.clipRect(x0, y0, x1, y1)
        y = y0 - s
        val stops = rows.count { it.stop }
        var stopAt = 0
        for (r in rows) {
            val isSel = r.key == sel
            if (isSel) y += SEL_GAP
            val box = RectF(x0 + 8f, y + 3f, x1 - 8f, y + rowH(r) - 3f)
            if (box.bottom > y0 - SEL_GAP && box.top < y1 + SEL_GAP) {
                if (isSel && r.stop) {
                    if (f.quiet || f.cur.onSub || f.cur.inSteps) UiKit.selectedRow(c, box) else UiKit.focus(c, box)
                    if (f.glyphs && !f.cur.onSub && !f.cur.inSteps)
                        UiKit.moveArrowsUpDown(c, box, up = true, down = stopAt < stops - 1, size = 22f, width = 34f, around = true, gap = SEL_GAP)
                }
                drawRow(c, r, box, f)
                if (r.stop) rowHits.add(RectF(box.left, max(box.top, y0), box.right, min(box.bottom, y1)) to r.key)
            }
            if (r.stop) stopAt++
            y += rowH(r)
            if (isSel) y += SEL_GAP
        }
        c.restore()
        if (content - s > (y1 - y0) + 1f) UiKit.moveArrowsUpDown(c, RectF(x0, y0, x1, y1 - 12f), up = false, down = true, size = 18f, width = 26f, around = true)
    }

    private fun diff(lv: Int, plv: Int): Int {
        if (lv <= 0 || plv <= 0) return Theme.gameGold
        val d = lv - plv
        return when {
            d >= 5 -> QuestsView.RED
            d >= 3 -> QuestsView.ORANGE
            d >= -2 -> QuestsView.YELLOW
            -d <= 5 -> QuestsView.GREEN
            else -> QuestsView.GREY
        }
    }

    private fun drawRow(c: Canvas, r: QuestieTab.Row, box: RectF, f: Frame) {
        val tx = box.left + 58f
        when (r) {
            is QuestieTab.Row.Head -> {
                val p = body(21f, Theme.textDim)
                val words = if (r.ours) Tr.t(r.words) else r.words
                theirs(c, words, box.left + 14f, box.top + 28f, p, box.width() - 90f)
                val np = UiKit.numberPaint(20f, Theme.dim)
                val n = r.count.toString()
                c.drawText(n, box.right - 14f - np.measureText(n), box.top + 28f, np)
            }
            is QuestieTab.Row.ChainRow -> {
                val s = r.steps
                when (r.group) {
                    4 -> tick(c, box.left + 30f, box.top + 34f, TICK)
                    1 -> diamond(c, box.left + 30f, box.top + 34f, 11f, fill = true, colour = Theme.gold)
                    else -> diamond(c, box.left + 30f, box.top + 34f, 10f, fill = false, colour = Theme.gold)
                }
                theirs(c, r.title, tx, box.top + 38f, body(25f, if (r.group == 4) Theme.textDim else Theme.text), box.right - 14f - tx)
                ours(c, QuestieTab.fill(QuestieTab.STEP_OF, r.at, s.size), tx, box.top + 68f, body(20f, Theme.textDim))
                progress(c, tx + 150f, box.right - 14f, box.top + 61f, s.count { it.st == 2 }.toFloat() / s.size, r.group == 4)
            }
            is QuestieTab.Row.DoneRow -> {
                tick(c, box.left + 30f, box.centerY(), TICK)
                theirs(c, r.q.name, tx, box.top + 38f, body(25f, Theme.text), box.right - 14f - tx)
                val sub = buildList {
                    if (r.q.lv > 0) add(Tr.t(QuestieTab.fill(QuestieTab.LEVEL_N, r.q.lv)))
                    f.book.chain(r.q.chain)?.let { ch -> add(Tr.t(QuestieTab.fill(QuestieTab.STEP_OF, ch.indexOfFirst { it.id == r.q.id } + 1, ch.size))) }
                }.joinToString("  ·  ")
                theirs(c, sub, tx, box.top + 68f, body(20f, Theme.textDim), box.right - 14f - tx)
            }
            is QuestieTab.Row.HereRow -> {
                bang(c, box.left + 30f, box.centerY() - 4f, r.q.flags and 1 != 0)
                theirs(c, r.q.name, tx, box.top + 38f, body(25f, if (r.q.flags and 1 != 0) QuestsView.GREY else diff(r.q.lv, f.plv)), box.right - 14f - tx)
                val sub = buildList {
                    if (r.q.lv > 0) add(Tr.t(QuestieTab.fill(QuestieTab.LEVEL_N, r.q.lv)))
                    flagWords(r.q.flags).forEach { add(Tr.t(it)) }
                    r.q.giver?.let { add(Tr.t(QuestieTab.fill(QuestieTab.FROM, it))) }
                }.joinToString("  ·  ")
                theirs(c, sub, tx, box.top + 68f, body(20f, Theme.textDim), box.right - 14f - tx)
            }
            is QuestieTab.Row.ZoneRow -> {
                if (r.here) diamond(c, box.left + 30f, box.top + 34f, 10f, fill = true, colour = Theme.gold)
                val z = r.z
                val np = UiKit.numberPaint(21f, Theme.textDim)
                val n = "${z.done} / ${z.total}"
                val nw = np.measureText(n)
                theirs(c, r.name, tx, box.top + 38f, body(25f, if (z.total > 0 && z.done >= z.total) Theme.ok else Theme.text), box.right - 28f - nw - tx)
                c.drawText(n, box.right - 14f - nw, box.top + 38f, np)
                if (z.lv > 0) ours(c, QuestieTab.fill(QuestieTab.LEVEL_N, z.lv), tx, box.top + 68f, body(20f, Theme.textDim))
                progress(c, tx + 150f, box.right - 14f, box.top + 61f, if (z.total > 0) z.done.toFloat() / z.total else 0f, z.done >= z.total)
            }
        }
    }

    private fun flagWords(fl: Int): List<String> = buildList {
        if (fl and 4 != 0) add(QuestieTab.SOON)
        if (fl and 1 != 0) add(QuestieTab.LOW)
        if (fl and 2 != 0) add(QuestieTab.REPEATABLE)
    }

    private fun progress(c: Canvas, x0: Float, x1: Float, y: Float, frac: Float, done: Boolean) {
        pFill.color = Theme.bronzeDim; c.drawRect(x0, y, x1, y + 4f, pFill)
        pFill.color = if (done) Theme.ok else Theme.gold
        c.drawRect(x0, y, x0 + (x1 - x0) * frac.coerceIn(0f, 1f), y + 4f, pFill)
    }

    // ---------------------------------------------------------------- the marks
    private fun diamond(c: Canvas, cx: Float, cy: Float, r: Float, fill: Boolean, colour: Int) {
        val p = Path().apply { moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close() }
        if (fill) { pFill.color = colour; c.drawPath(p, pFill); pStroke.color = Color.argb(200, 0, 0, 0); pStroke.strokeWidth = 1.6f; c.drawPath(p, pStroke) }
        else { pStroke.color = colour; pStroke.strokeWidth = 2.6f; c.drawPath(p, pStroke) }
    }
    private fun tick(c: Canvas, cx: Float, cy: Float, colour: Int) {
        pStroke.color = colour; pStroke.strokeWidth = 3.2f
        c.drawPath(Path().apply { moveTo(cx - 9f, cy); lineTo(cx - 3f, cy + 7f); lineTo(cx + 10f, cy - 8f) }, pStroke)
    }
    /** the quest giver's "!" (the game's yellow; grey for a low-level quest), drawn: no game art in the APK */
    private fun bang(c: Canvas, cx: Float, cy: Float, low: Boolean) {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (low) QuestsView.GREY else Color.rgb(255, 209, 0); isFakeBoldText = true; textAlign = Paint.Align.CENTER
            textSize = 34f; setShadowLayer(3f, 0f, 1f, Color.BLACK)
        }
        c.drawText("!", cx, cy - (p.ascent() + p.descent()) / 2f, p)
    }

    // ---------------------------------------------------------------- the details
    private fun drawDetail(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, row: QuestieTab.Row?, f: Frame) {
        val pad = 22f
        val tw = x1 - x0 - pad * 2
        val actTop = y1 - ACTIONS_H
        c.save(); c.clipRect(x0, y0, x1, actTop)
        var y = y0 + 16f
        when (row) {
            is QuestieTab.Row.ChainRow -> drawChain(c, x0, y, x1, actTop, row, f)
            is QuestieTab.Row.DoneRow -> {
                val q = row.q
                y = heading(c, q.name, x0 + pad, y, tw, Theme.gold)
                val meta = buildList {
                    if (q.lv > 0) add(Tr.t(QuestieTab.fill(QuestieTab.LEVEL_N, q.lv)))
                    add(if (q.zone > 0) f.book.zoneName(q.zone) ?: Tr.t(QuestieTab.OTHER) else Tr.t(QuestieTab.OTHER))
                }.joinToString("  ·  ")
                theirs(c, meta, x0 + pad, y + 22f, body(22f, Theme.textDim), tw); y += 40f
                y = chainBrief(c, x0 + pad, y, tw, f.book.chain(q.chain), q.id)
            }
            is QuestieTab.Row.HereRow -> {
                val q = row.q
                y = heading(c, q.name, x0 + pad, y, tw, diff(q.lv, f.plv))
                val meta = buildList {
                    if (q.lv > 0) add(Tr.t(QuestieTab.fill(QuestieTab.LEVEL_N, q.lv)))
                    flagWords(q.flags).forEach { add(Tr.t(it)) }
                }.joinToString("  ·  ")
                if (meta.isNotEmpty()) { theirs(c, meta, x0 + pad, y + 22f, body(22f, Theme.textDim), tw); y += 38f }
                q.giver?.let { g ->
                    var tx = x0 + pad
                    val d = if (q.x.isNaN() || q.y.isNaN()) null else f.dist(q.map, q.x, q.y)
                    d?.second?.let { rel -> arrow(c, tx + 11f, y + 16f, rel); tx += 32f }
                    val words = Tr.t(QuestieTab.fill(QuestieTab.FROM, g)) + (d?.let { "  ·  ${it.first.roundToInt()} yd" } ?: "")
                    theirs(c, words, tx, y + 24f, body(22f, Theme.text), x1 - pad - tx); y += 40f
                }
                f.book.hereName?.let { theirs(c, it, x0 + pad, y + 22f, body(20f, Theme.dim), tw); y += 36f }
                y = chainBrief(c, x0 + pad, y, tw, f.book.chain(row.chain), q.id)
            }
            is QuestieTab.Row.ZoneRow -> {
                val z = row.z
                y = heading(c, row.name, x0 + pad, y, tw, Theme.gold)
                if (row.here) { ours(c, QuestieTab.YOU_ARE_HERE, x0 + pad, y + 22f, body(21f, Theme.gold)); y += 36f }
                if (z.lv > 0) { ours(c, QuestieTab.fill(QuestieTab.LEVEL_N, z.lv), x0 + pad, y + 22f, body(22f, Theme.textDim)); y += 38f }
                ours(c, QuestieTab.fill(QuestieTab.DONE_OF, z.done, z.total), x0 + pad, y + 30f, body(28f, Theme.text)); y += 50f
                progress(c, x0 + pad, x1 - pad, y, if (z.total > 0) z.done.toFloat() / z.total else 0f, z.done >= z.total)
                val pct = if (z.total > 0) (100f * z.done / z.total).roundToInt() else 0
                val np = UiKit.numberPaint(22f, Theme.textDim)
                c.drawText("$pct %", x1 - pad - np.measureText("$pct %"), y + 34f, np)
            }
            else -> {}
        }
        c.restore()
        drawBar(c, x0, actTop, x1, y1, f, row)
    }

    private fun heading(c: Canvas, s: String, x: Float, y: Float, tw: Float, colour: Int): Float {
        val p = title(32f, colour)
        theirs(c, s, x, y + 32f, p, tw)
        return y + 50f
    }

    /** the quest's chain in a few lines: its place, the steps around it (the details of a completed / available quest) */
    private fun chainBrief(c: Canvas, x: Float, y0: Float, tw: Float, ch: List<QuestieTab.Step>?, id: Int): Float {
        var y = y0 + 8f
        if (ch == null) { ours(c, QuestieTab.NO_CHAIN, x, y + 24f, body(21f, Theme.dim)); return y + 40f }
        val i = ch.indexOfFirst { it.id == id }
        ours(c, QuestieTab.fill(QuestieTab.STEP_OF, i + 1, ch.size), x, y + 24f, title(26f, Theme.gold)); y += 42f
        val from = (i - 2).coerceAtLeast(0); val to = (i + 3).coerceAtMost(ch.size)
        for (j in from until to) {
            val s = ch[j]
            mark(c, x + 14f, y + 16f, s, j == i)
            theirs(c, s.name, x + 40f, y + 24f, body(22f, if (j == i) Theme.text else if (s.st == 2) Theme.dim else Theme.textDim), tw - 40f)
            y += 36f
        }
        return y
    }

    private fun mark(c: Canvas, cx: Float, cy: Float, s: QuestieTab.Step, lit: Boolean) {
        when {
            s.st == 2 -> tick(c, cx, cy, TICK)
            s.st == 1 -> diamond(c, cx, cy, 10f, fill = true, colour = Theme.gold)
            lit -> diamond(c, cx, cy, 9f, fill = false, colour = Theme.gold)
            else -> { pFill.color = Theme.bronzeDim; c.drawCircle(cx, cy, 5f, pFill) }
        }
    }

    /** the chain's whole run: done ticked, the current lit, the next ones after it (the cursor on a step while it walks them) */
    private fun drawChain(c: Canvas, x0: Float, top: Float, x1: Float, bottom: Float, r: QuestieTab.Row.ChainRow, f: Frame) {
        val pad = 22f
        var y = top
        theirs(c, r.steps.first().name, x0 + pad, y + 30f, title(28f, Theme.gold), x1 - x0 - pad * 2)
        y += 42f
        val done = r.steps.count { it.st == 2 }
        ours(c, QuestieTab.fill(QuestieTab.DONE_OF, done, r.steps.size), x0 + pad, y + 22f, body(21f, Theme.textDim)); y += 36f
        val listTop = y
        val steps = r.steps
        val cur = steps.indexOfFirst { it.st == 1 }
        val next = if (cur >= 0) cur + 1 else steps.indexOfFirst { it.st != 2 }
        val at = if (f.cur.inSteps) f.cur.step else -1
        // the cursor's step (else the current one) kept in view
        val focus = if (at >= 0) at else if (cur >= 0) cur else max(0, next)
        val viewH = bottom - listTop - 8f
        val want = focus * STEP_H
        if (f.cur.inSteps || !dragged) {
            if (want < stepScroll) stepScroll = want
            if (want + STEP_H > stepScroll + viewH) stepScroll = want + STEP_H - viewH
        }
        stepScroll = stepScroll.coerceIn(0f, max(0f, steps.size * STEP_H - viewH))
        c.save(); c.clipRect(x0, listTop, x1, bottom)
        y = listTop - stepScroll
        for ((i, s) in steps.withIndex()) {
            val box = RectF(x0 + pad - 8f, y + 2f, x1 - pad + 8f, y + STEP_H - 2f)
            if (box.bottom > listTop && box.top < bottom) {
                if (i == at) UiKit.focus(c, box) else if (i == cur) UiKit.selectedRow(c, box)
                // the line joining the steps
                pFill.color = Theme.bronzeDim
                if (i > 0) c.drawRect(box.left + 25f, box.top - 2f, box.left + 27f, box.centerY() - 10f, pFill)
                if (i < steps.size - 1) c.drawRect(box.left + 25f, box.centerY() + 10f, box.left + 27f, box.bottom + 2f, pFill)
                mark(c, box.left + 26f, box.centerY(), s, i == next)
                val tag = when { i == cur -> QuestieTab.CURRENT; i == next -> QuestieTab.NEXT; else -> null }
                val tagW = tag?.let { body(19f, Theme.gold).measureText(Tr.t(it)) + 16f } ?: 0f
                val colour = when { s.st == 2 -> Theme.dim; i == cur -> Theme.gold; else -> Theme.text }
                theirs(c, s.name, box.left + 52f, box.top + 30f, body(23f, colour), box.width() - 66f - tagW)
                if (s.lv > 0) ours(c, QuestieTab.fill(QuestieTab.LEVEL_N, s.lv), box.left + 52f, box.top + 54f, body(18f, Theme.dim))
                tag?.let { ours(c, it, box.right - tagW, box.top + 30f, body(19f, Theme.gold)) }
                rowHits.add(RectF(box.left, max(box.top, listTop), box.right, min(box.bottom, bottom)) to "s:$i")
            }
            y += STEP_H
        }
        c.restore()
    }

    private fun arrow(c: Canvas, cx: Float, cy: Float, rel: Double) {
        c.save()
        c.rotate(Math.toDegrees(-rel).toFloat(), cx, cy)
        val p = Path().apply { moveTo(cx, cy - 11f); lineTo(cx + 8f, cy + 9f); lineTo(cx, cy + 4f); lineTo(cx - 8f, cy + 9f); close() }
        pFill.color = Theme.gold; c.drawPath(p, pFill)
        c.restore()
    }

    // ---------------------------------------------------------------- the button bar
    private fun drawBar(c: Canvas, x0: Float, actTop: Float, x1: Float, y1: Float, f: Frame, row: QuestieTab.Row?) {
        pFill.color = Theme.panel; c.drawRect(x0, actTop, x1, y1, pFill)
        pFill.color = Theme.bronzeDim; c.drawRect(x0, actTop, x1, actTop + 1f, pFill)
        val pad = 22f; val gap = 10f
        val bTop = actTop + 12f; val bBot = y1 - 12f
        val a = if (row != null) QuestieTab.aWord(f.book, f.cur) else null
        val back = f.cur.inSteps
        if (a == null && !back) return
        val bw = if (a != null && back) ((x1 - x0) - pad * 2 - gap) / 2f else (x1 - x0) - pad * 2
        var bx = x0 + pad
        if (back) {
            button(c, RectF(bx, bTop, bx + bw, bBot), QuestieTab.BACK, "PAD2", true, if (f.glyphs) UiKit.backGlyph() else null, f)
            bx += bw + gap
        }
        if (a != null) button(c, RectF(bx, bTop, bx + bw, bBot), a.first, "PAD1", a.second, if (f.glyphs && !f.cur.onSub) "rev_a" else null, f)
    }

    private fun button(c: Canvas, r: RectF, label: String, key: String, enabled: Boolean, glyph: String?, f: Frame) {
        val state = when { !enabled -> UiKit.Button.DISABLED; f.pressed == key -> UiKit.Button.DOWN; else -> UiKit.Button.UP }
        if (glyph != null) UiKit.button(c, r, label, glyph, state) else UiKit.button(c, r, label, state)
        if (glyph != null && enabled) glyphHits[Glyphs.key(glyph)] = key
        btnHits.add(r to key)
    }

    companion object {
        const val SUB_H = 62f
        const val HEAD_H = 44f
        const val ROW_H = 84f
        const val STEP_H = 64f
        const val SEL_GAP = 28f
        const val ACTIONS_H = 112f
        val TICK = Color.argb(200, 143, 196, 122)
    }
}

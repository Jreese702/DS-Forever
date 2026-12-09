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

/**
 * THE DUNGEON JOURNAL TAB, DRAWN ([DjTab] is its model and controller; QuestsView owns the room; laid out as [QuestiePane]). Under the
 * room's tab row: the view row - on the dungeon list our "Dungeons", inside a dungeon a "Dungeons" crumb then the journal's own pages
 * (its words, its order) as the game's tabs; under it the room's two panes - the list on the left (57 %), the selection on the right
 * (a dungeon's levels / place / counts, a boss's drops, a quest's objective, state, rewards and start spot), the A / B buttons pinned at
 * the bottom. Dungeon, boss, item and quest names and the journal's words are drawn as given, never through Tr.t; ours go through Tr.t.
 * The item under the cursor (a drop / a reward walked with Right) hands its box to [Frame.tip]: the room draws its game tooltip there.
 */
class DjPane {
    /** what a touch reaches: rows ([rowHits]: a row key, an item "i:<n>"), the view chips ([subHits]: a page key, "list" the crumb) and
     *  the buttons ([btnHits]: the key they press) */
    val rowHits = ArrayList<Pair<RectF, String>>()
    val subHits = ArrayList<Pair<RectF, String>>()
    val btnHits = ArrayList<Pair<RectF, String>>()
    /** glyph -> key of the enabled button drawn with it (the press feedback) */
    val glyphHits = HashMap<String, String>()
    private val scroll = HashMap<String, Float>()
    private var followSel: String? = null
    private var followAt: String? = null
    private var dragged = false

    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; strokeJoin = Paint.Join.ROUND }
    private fun body(size: Float, colour: Int) = TextPaint(UiKit.bodyPaint(size, colour))
    private fun title(size: Float, colour: Int) = TextPaint(UiKit.titlePaint(size, colour))

    private fun theirs(c: Canvas, s: String, x: Float, y: Float, p: TextPaint, w: Float) {
        c.drawText(TextUtils.ellipsize(s, p, max(10f, w), TextUtils.TruncateAt.END).toString(), x, y, p)
    }
    private fun ours(c: Canvas, s: String, x: Float, y: Float, p: TextPaint, w: Float = 2000f) {
        c.drawText(TextUtils.ellipsize(Tr.t(s), p, max(10f, w), TextUtils.TruncateAt.END).toString(), x, y, p)
    }

    /** one frame: [glyphs] the controller's glyphs show; [quiet] the cursor is on the room's tab row; [tip] draws the game tooltip of an
     *  item beside its box (the room's TipStack), called with null when no item is under the cursor */
    class Frame(val book: DjTab.Book, val cur: DjTab.Cursor, val glyphs: Boolean, val pressed: String, val quiet: Boolean,
                val tip: (item: DjTab.Item?, box: RectF?) -> Unit)

    fun scrollBy(dy: Float, cur: DjTab.Cursor) { val k = at(cur); scroll[k] = (scroll[k] ?: 0f) + dy; dragged = true }
    private fun at(cur: DjTab.Cursor) = "${cur.dg}:${cur.page}"

    fun draw(c: Canvas, w: Float, h: Float, top: Float, f: Frame) {
        rowHits.clear(); subHits.clear(); btnHits.clear(); glyphHits.clear()
        val split = kotlin.math.floor(w * 0.57f)
        UiKit.pane(c, RectF(0f, top, split, h)); UiKit.pane(c, RectF(split, top, w, h), right = true)
        drawViews(c, w, top, f)
        val y0 = top + SUB_H
        pFill.color = Theme.bronzeDim; c.drawRect(0f, y0 - 1f, w, y0, pFill)
        val b = f.book
        if (b.set < 0 || b.dungeons.isEmpty()) {
            ours(c, DjTab.WAITING, 22f, y0 + 48f, body(22f, Theme.dim)); f.tip(null, null); return
        }
        val cur = f.cur
        val rows = if (cur.dg == 0) b.listRows() else b.pageRows(cur.dg, cur.page)
        if (rows.isEmpty()) {
            val words = if (b.detail(cur.dg) == null) DjTab.WAITING else if (cur.page == "bosses") DjTab.NO_DROPS else DjTab.NO_QUESTS
            ours(c, words, 22f, y0 + 48f, body(22f, Theme.dim), split - 44f)
            drawBar(c, split + 1f, h - ACTIONS_H, w, h, f)
            f.tip(null, null)
            return
        }
        drawList(c, 0f, y0, split, h, rows, f)
        pFill.color = Theme.bronzeDim; c.drawRect(split, y0, split + 1f, h, pFill)
        drawDetail(c, split + 1f, y0, w, h, cur.row(b), f)
    }

    // ---------------------------------------------------------------- the view row
    private fun drawViews(c: Canvas, w: Float, top: Float, f: Frame) {
        val cur = f.cur
        var x = 16f
        val tp = body(24f, Color.WHITE)
        fun chip(label: String, key: String, active: Boolean, left: Boolean, right: Boolean) {
            val r = RectF(x, top + 6f, min(x + tp.measureText(label) + 48f, w - 16f), top + SUB_H - 6f)
            UiKit.tab(c, r, label, active, cursor = cur.onSub && active && !f.quiet, textSize = 24f)
            if (cur.onSub && active && f.glyphs) UiKit.moveArrows(c, r, left = left, right = right, words = false)
            subHits.add(r to key)
            x = r.right + 40f
        }
        chip(Tr.t(DjTab.DUNGEONS), "list", cur.dg == 0, false, false)
        if (cur.dg == 0) return
        val pages = f.book.pages
        for ((i, p) in pages.withIndex()) {
            val label = p.words.ifEmpty { Tr.t(if (p.key == "bosses") DjTab.BOSSES else DjTab.QUESTS) }
            chip(label, p.key, p.key == cur.page, i > 0, i < pages.size - 1)
        }
    }

    // ---------------------------------------------------------------- the list
    private fun rowH(r: DjTab.Row): Float = if (r is DjTab.Row.Head) HEAD_H else ROW_H

    private fun drawList(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, rows: List<DjTab.Row>, f: Frame) {
        val cur = f.cur
        val k = at(cur)
        val sel = cur.sel()
        val follow = sel != followSel || k != followAt || !dragged
        if (sel != followSel || k != followAt) { followSel = sel; followAt = k; dragged = false }
        var s = scroll[k] ?: 0f
        var y = 0f
        for (r in rows) {
            val hh = rowH(r) + (if (r.key == sel) 2 * SEL_GAP else 0f)
            if (follow && r.key == sel) {
                if (y < s) s = y
                if (y + hh > s + (y1 - y0)) s = y + hh - (y1 - y0)
            }
            y += hh
        }
        val content = y + 12f
        s = s.coerceIn(0f, max(0f, content - (y1 - y0)))
        scroll[k] = s
        c.save(); c.clipRect(x0, y0, x1, y1)
        y = y0 - s
        val stops = rows.count { it.stop }
        var stopAt = 0
        val walking = cur.item >= 0
        for (r in rows) {
            val isSel = r.key == sel
            if (isSel) y += SEL_GAP
            val box = RectF(x0 + 8f, y + 3f, x1 - 8f, y + rowH(r) - 3f)
            if (box.bottom > y0 - SEL_GAP && box.top < y1 + SEL_GAP) {
                if (isSel && r.stop) {
                    if (f.quiet || cur.onSub || walking) UiKit.selectedRow(c, box) else UiKit.focus(c, box)
                    if (f.glyphs && !cur.onSub && !walking)
                        UiKit.moveArrowsUpDown(c, box, up = true, down = stopAt < stops - 1, size = 22f, width = 34f, around = true, gap = SEL_GAP)
                }
                drawRow(c, r, box)
                if (r.stop) rowHits.add(RectF(box.left, max(box.top, y0), box.right, min(box.bottom, y1)) to r.key)
            }
            if (r.stop) stopAt++
            y += rowH(r)
            if (isSel) y += SEL_GAP
        }
        c.restore()
        if (content - s > (y1 - y0) + 1f) UiKit.moveArrowsUpDown(c, RectF(x0, y0, x1, y1 - 12f), up = false, down = true, size = 18f, width = 26f, around = true)
    }

    private fun drawRow(c: Canvas, r: DjTab.Row, box: RectF) {
        val tx = box.left + 58f
        when (r) {
            is DjTab.Row.Head -> {
                ours(c, r.words, box.left + 14f, box.top + 28f, body(21f, Theme.textDim), box.width() - 90f)
                val np = UiKit.numberPaint(20f, Theme.dim)
                val n = r.count.toString()
                c.drawText(n, box.right - 14f - np.measureText(n), box.top + 28f, np)
            }
            is DjTab.Row.DgRow -> {
                val d = r.d
                diamond(c, box.left + 30f, box.top + 34f, 10f, fill = false, colour = Theme.gold)
                theirs(c, d.name, tx, box.top + 38f, body(25f, Theme.text), box.right - 14f - tx)
                val sub = buildList {
                    if (d.lo > 0) add(Tr.t(DjTab.fill(DjTab.LEVELS, d.lo, d.hi)))
                    add(Tr.t(DjTab.fill(DjTab.BOSSES_N, d.bosses)))
                    add(Tr.t(DjTab.fill(DjTab.QUESTS_N, d.quests)))
                }.joinToString("  ·  ")
                theirs(c, sub, tx, box.top + 68f, body(20f, Theme.textDim), box.right - 14f - tx)
            }
            is DjTab.Row.BossRow -> {
                skull(c, box.left + 30f, box.centerY())
                theirs(c, r.b.name, tx, box.top + 38f, body(25f, Theme.text), box.right - 14f - tx)
                val sub = buildList {
                    if (r.b.lv > 0) add(Tr.t(DjTab.fill(DjTab.LEVEL_N, r.b.lv)))
                    add(Tr.t(DjTab.fill(DjTab.DROPS_N, r.b.drops.size)))
                }.joinToString("  ·  ")
                theirs(c, sub, tx, box.top + 68f, body(20f, Theme.textDim), box.right - 14f - tx)
            }
            is DjTab.Row.QuestRow -> {
                val q = r.q
                when (q.st) {
                    2 -> tick(c, box.left + 30f, box.centerY(), TICK)
                    1 -> diamond(c, box.left + 30f, box.centerY(), 11f, fill = true, colour = Theme.gold)
                    else -> bang(c, box.left + 30f, box.centerY() - 4f)
                }
                theirs(c, q.name, tx, box.top + 38f, body(25f, if (q.st == 2) Theme.textDim else Theme.text), box.right - 14f - tx)
                val sub = buildList {
                    if (q.lv > 0) add(Tr.t(DjTab.fill(DjTab.LEVEL_N, q.lv)))
                    add(Tr.t(stWord(q.st)))
                }.joinToString("  ·  ")
                theirs(c, sub, tx, box.top + 68f, body(20f, Theme.textDim), box.right - 14f - tx)
            }
        }
    }

    private fun stWord(st: Int) = when (st) { 2 -> DjTab.DONE; 1 -> DjTab.IN_LOG; else -> DjTab.NOT_YET }

    // ---------------------------------------------------------------- the details
    private fun drawDetail(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, row: DjTab.Row?, f: Frame) {
        val pad = 22f
        val tw = x1 - x0 - pad * 2
        val actTop = y1 - ACTIONS_H
        var tipItem: DjTab.Item? = null
        var tipBox: RectF? = null
        c.save(); c.clipRect(x0, y0, x1, actTop)
        var y = y0 + 16f
        when (row) {
            is DjTab.Row.DgRow -> {
                val d = row.d
                y = heading(c, d.name, x0 + pad, y, tw)
                if (f.book.why == "here" && f.book.cur == d.k) { ours(c, DjTab.HERE, x0 + pad, y + 22f, body(21f, Theme.gold)); y += 36f }
                if (d.lo > 0) { ours(c, DjTab.fill(DjTab.LEVELS, d.lo, d.hi), x0 + pad, y + 22f, body(22f, Theme.textDim)); y += 38f }
                if (d.place.isNotEmpty()) { theirs(c, d.place, x0 + pad, y + 22f, body(22f, Theme.text), tw); y += 38f }
                ours(c, DjTab.fill(DjTab.BOSSES_N, d.bosses), x0 + pad, y + 22f, body(22f, Theme.textDim)); y += 34f
                ours(c, DjTab.fill(DjTab.QUESTS_N, d.quests), x0 + pad, y + 22f, body(22f, Theme.textDim))
            }
            is DjTab.Row.BossRow -> {
                y = heading(c, row.b.name, x0 + pad, y, tw)
                if (row.b.lv > 0) { ours(c, DjTab.fill(DjTab.LEVEL_N, row.b.lv), x0 + pad, y + 22f, body(22f, Theme.textDim)); y += 38f }
                ours(c, DjTab.DROPS, x0 + pad, y + 24f, title(24f, Theme.gold)); y += 38f
                if (row.b.drops.isEmpty()) ours(c, DjTab.NO_DROPS, x0 + pad, y + 22f, body(21f, Theme.dim))
                else items(c, x0 + pad, y, x1 - pad, actTop, row.b.drops, f) { it, box -> tipItem = it; tipBox = box }
            }
            is DjTab.Row.QuestRow -> {
                val q = row.q
                y = heading(c, q.name, x0 + pad, y, tw)
                val meta = buildList {
                    if (q.lv > 0) add(Tr.t(DjTab.fill(DjTab.LEVEL_N, q.lv)))
                    add(Tr.t(stWord(q.st)))
                    if (q.faction.isNotEmpty()) add(q.faction)
                }.joinToString("  ·  ")
                theirs(c, meta, x0 + pad, y + 22f, body(22f, Theme.textDim), tw); y += 38f
                if (q.objective.isNotEmpty()) y = wrap(c, q.objective, x0 + pad, y, tw, body(21f, Theme.text), 3)
                q.spot?.words?.let { theirs(c, it, x0 + pad, y + 22f, body(20f, Theme.dim), tw); y += 34f }
                if (q.rewards.isNotEmpty() || q.rewardWords.isNotEmpty()) {
                    ours(c, DjTab.REWARDS, x0 + pad, y + 24f, title(24f, Theme.gold)); y += 34f
                    if (q.rewardWords.isNotEmpty()) { theirs(c, q.rewardWords, x0 + pad, y + 20f, body(19f, Theme.textDim), tw); y += 30f }
                    items(c, x0 + pad, y, x1 - pad, actTop, q.rewards, f) { it, box -> tipItem = it; tipBox = box }
                }
            }
            else -> {}
        }
        c.restore()
        drawBar(c, x0, actTop, x1, y1, f)
        f.tip(tipItem, tipBox)
    }

    /** the items (drops / rewards): quality-coloured names, the cursor's item focused; returns the focused one to [focused] */
    private fun items(c: Canvas, x0: Float, top: Float, x1: Float, bottom: Float, list: List<DjTab.Item>, f: Frame,
                      focused: (DjTab.Item, RectF) -> Unit) {
        val at = f.cur.item
        val viewH = bottom - top - 8f
        var s = if (at >= 0) max(0f, (at + 1) * ITEM_H - viewH) else 0f
        s = s.coerceIn(0f, max(0f, list.size * ITEM_H - viewH))
        c.save(); c.clipRect(x0 - 8f, top, x1 + 8f, bottom)
        var y = top - s
        for ((i, it) in list.withIndex()) {
            val box = RectF(x0 - 8f, y + 2f, x1 + 8f, y + ITEM_H - 2f)
            if (box.bottom > top && box.top < bottom) {
                if (i == at) { UiKit.focus(c, box); focused(it, box) }
                pFill.color = quality(it.quality); c.drawRect(box.left + 8f, box.top + 10f, box.left + 14f, box.bottom - 10f, pFill)
                val slotW = if (it.slot.isNotEmpty()) min(body(18f, Theme.dim).measureText(it.slot) + 12f, box.width() * 0.4f) else 0f
                theirs(c, it.name, box.left + 26f, box.top + 31f, body(22f, quality(it.quality)), box.width() - 40f - slotW)
                if (slotW > 0f) theirs(c, it.slot, box.right - slotW, box.top + 31f, body(18f, Theme.dim), slotW - 8f)
                rowHits.add(RectF(box.left, max(box.top, top), box.right, min(box.bottom, bottom)) to "i:$i")
            }
            y += ITEM_H
        }
        c.restore()
    }

    private fun quality(q: Int): Int = when (q) {
        0 -> Color.rgb(157, 157, 157); 1 -> Color.WHITE; 2 -> Color.rgb(30, 255, 0); 3 -> Color.rgb(0, 112, 221)
        4 -> Color.rgb(163, 53, 238); 5 -> Color.rgb(255, 128, 0); else -> Theme.text
    }

    private fun heading(c: Canvas, s: String, x: Float, y: Float, tw: Float): Float {
        theirs(c, s, x, y + 32f, title(32f, Theme.gold), tw)
        return y + 50f
    }

    /** the journal's words over at most [lines] lines */
    private fun wrap(c: Canvas, s: String, x: Float, y0: Float, tw: Float, p: TextPaint, lines: Int): Float {
        var y = y0
        var rest = s.trim()
        var n = 0
        while (rest.isNotEmpty() && n < lines) {
            var cut = p.breakText(rest, true, tw, null)
            if (cut < rest.length) { val sp = rest.lastIndexOf(' ', cut); if (sp > 0) cut = sp }
            val line = if (n == lines - 1 && cut < rest.length) TextUtils.ellipsize(rest, p, tw, TextUtils.TruncateAt.END).toString() else rest.substring(0, cut)
            c.drawText(line, x, y + 24f, p)
            rest = rest.substring(min(cut, rest.length)).trim(); n++; y += 30f
        }
        return y + 10f
    }

    // ---------------------------------------------------------------- the marks (drawn: no game art in the APK)
    private fun diamond(c: Canvas, cx: Float, cy: Float, r: Float, fill: Boolean, colour: Int) {
        val p = Path().apply { moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close() }
        if (fill) { pFill.color = colour; c.drawPath(p, pFill); pStroke.color = Color.argb(200, 0, 0, 0); pStroke.strokeWidth = 1.6f; c.drawPath(p, pStroke) }
        else { pStroke.color = colour; pStroke.strokeWidth = 2.6f; c.drawPath(p, pStroke) }
    }
    private fun tick(c: Canvas, cx: Float, cy: Float, colour: Int) {
        pStroke.color = colour; pStroke.strokeWidth = 3.2f
        c.drawPath(Path().apply { moveTo(cx - 9f, cy); lineTo(cx - 3f, cy + 7f); lineTo(cx + 10f, cy - 8f) }, pStroke)
    }
    private fun bang(c: Canvas, cx: Float, cy: Float) {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 209, 0); isFakeBoldText = true; textAlign = Paint.Align.CENTER; textSize = 34f; setShadowLayer(3f, 0f, 1f, Color.BLACK)
        }
        c.drawText("!", cx, cy - (p.ascent() + p.descent()) / 2f, p)
    }
    /** a boss: a small crowned shield */
    private fun skull(c: Canvas, cx: Float, cy: Float) {
        val p = Path().apply { moveTo(cx - 11f, cy - 10f); lineTo(cx + 11f, cy - 10f); lineTo(cx + 11f, cy + 2f); lineTo(cx, cy + 13f); lineTo(cx - 11f, cy + 2f); close() }
        pFill.color = Color.rgb(150, 30, 20); c.drawPath(p, pFill)
        pStroke.color = Theme.gold; pStroke.strokeWidth = 2.2f; c.drawPath(p, pStroke)
    }

    // ---------------------------------------------------------------- the button bar
    private fun drawBar(c: Canvas, x0: Float, actTop: Float, x1: Float, y1: Float, f: Frame) {
        pFill.color = Theme.panel; c.drawRect(x0, actTop, x1, y1, pFill)
        pFill.color = Theme.bronzeDim; c.drawRect(x0, actTop, x1, actTop + 1f, pFill)
        val pad = 22f; val gap = 10f
        val bTop = actTop + 12f; val bBot = y1 - 12f
        val a = DjTab.aWord(f.book, f.cur)
        val back = f.cur.dg != 0 || f.cur.item >= 0
        if (a == null && !back) return
        val bw = if (a != null && back) ((x1 - x0) - pad * 2 - gap) / 2f else (x1 - x0) - pad * 2
        var bx = x0 + pad
        if (back) {
            button(c, RectF(bx, bTop, bx + bw, bBot), DjTab.BACK, "PAD2", true, if (f.glyphs) UiKit.backGlyph() else null, f)
            bx += bw + gap
        }
        if (a != null) button(c, RectF(bx, bTop, bx + bw, bBot), a.first, "PAD1", a.second, if (f.glyphs && !f.cur.onSub) "rev_a" else null, f)
    }

    private fun button(c: Canvas, r: RectF, label: String, key: String, enabled: Boolean, glyph: String?, f: Frame) {
        val state = when { !enabled -> UiKit.Button.DISABLED; f.pressed == key -> UiKit.Button.DOWN; else -> UiKit.Button.UP }
        if (glyph != null) UiKit.button(c, r, label, glyph, state) else UiKit.button(c, r, label, state)
        if (glyph != null && enabled) glyphHits[glyph] = key
        btnHits.add(r to key)
    }

    companion object {
        const val SUB_H = 62f
        const val HEAD_H = 44f
        const val ROW_H = 84f
        const val ITEM_H = 46f
        const val SEL_GAP = 28f
        const val ACTIONS_H = 112f
        val TICK = Color.argb(200, 143, 196, 122)
    }
}

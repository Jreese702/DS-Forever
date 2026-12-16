package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * SINGLE SCREEN MODE, ROUND 2, PROPOSED (the user on test 1552, 2026-12-01; docs/SINGLE_SCREEN_ROUND2.md): the new pieces' drawing in
 * the vision's tokens (SingleVision: the glass, the ink edge, the type scale - no auto-fit), drawn by SingleRound2ShotsTest for the
 * mockups; nothing wires them into the host until the user approves.
 *
 *  - [pageTab]: the cast cluster's page tab over it (two dots, the page's slots "1-4" / "5-8", a swap arrow each side): a tap or a
 *    sideways swipe on the cluster swaps the 4 shown
 *  - [chatHead] / [chatFoot]: the chat sheet's (D-pad Left) channel chips and its controls line
 *  - [mapSide]: the map sheet's (D-pad Right) right column - the buffs and debuffs, the mail and the Calendar stops, as Home's open
 *    map shows them, on the glass
 */
object SingleRound2 {
    /**
     * the chat sheet's chips (L / R step them): their words and the [ChatTabs] kind each shows (issue 693: the chat tabs' own filters;
     * the old sets named kinds Chat.lua never sends, such as "whisper_inform" and "instance_chat"); All = every line the checklist shows.
     * Party covers the raid too (the sheet has no Raid chip); Trade = the joined channel named Trade
     */
    val CHIPS: List<Pair<String, ChatTabs.Kind>> = listOf("All" to ChatTabs.Kind.ALL, "Guild" to ChatTabs.Kind.GUILD,
        "Party" to ChatTabs.Kind.PARTY, "Whisper" to ChatTabs.Kind.WHISPER, "Say" to ChatTabs.Kind.SAY, "Trade" to ChatTabs.Kind.CHANNEL)

    /** chip [i] shows a line of type [ch] in channel [chan] */
    fun chipShows(i: Int, ch: String, chan: String): Boolean {
        val (name, kind) = CHIPS.getOrNull(i) ?: return true
        return when (kind) {
            ChatTabs.Kind.CHANNEL -> ChatTabs.kindShows(kind, ch, chan, channel = name)
            ChatTabs.Kind.PARTY -> ChatTabs.kindShows(kind, ch, chan) || ChatTabs.kindShows(ChatTabs.Kind.RAID, ch, chan)
            else -> ChatTabs.kindShows(kind, ch, chan)
        }
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    /**
     * MORE BARS (issue 653; the user's pick 2026-12-15, single screen mode "via the page tab"): the page tab's words - the half shown
     * ("1-4" / "5-8") and, while More bars are on ([bars] > 1), the bar it belongs to ("Bar 2 · 5-8"), so stepping through the bars'
     * halves always says which bar is in the corner. With bar 1 alone the words are exactly the old ones. [tr] translates "Bar %d"
     */
    fun pageWords(page: Int, bar: Int = 1, bars: Int = 1, tr: (String) -> String = { it }): String {
        val half = if (page == 2) "5-8" else "1-4"
        if (bars <= 1) return half
        return String.format(tr(BAR_WORD), bar.coerceIn(1, bars)) + " · " + half
    }
    /** the bar's name on the page tab ("Bar 2") */
    const val BAR_WORD = "Bar %d"

    /** the cluster's page tab in [r] (screen px): page [page] of 2 lit; [bar] of [bars] the bar shown (MORE BARS: named only when
     *  [bars] > 1 - then the words name the bar and the half, and the two half dots give way to them) */
    fun pageTab(c: Canvas, r: RectF, page: Int, bar: Int = 1, bars: Int = 1) {
        if (bars > 1) { pageTabBars(c, r, page, bar, bars); return }
        UiKit.glass(c, r, SingleVision.Surface.SHEET)
        val cy = r.centerY()
        // the two dots, the lit one gold
        for (i in 0..1) {
            p.style = Paint.Style.FILL
            p.color = if (i + 1 == page) Theme.gold else Color.argb(150, 230, 220, 200)
            c.drawCircle(r.centerX() - 12f + i * 24f, cy, if (i + 1 == page) 7f else 5f, p)
        }
        // the swap arrows at the ends
        for (left in listOf(true, false)) {
            val x = if (left) r.left + 22f else r.right - 22f
            path.reset()
            if (left) { path.moveTo(x + 7f, cy - 9f); path.lineTo(x - 7f, cy); path.lineTo(x + 7f, cy + 9f) }
            else { path.moveTo(x - 7f, cy - 9f); path.lineTo(x + 7f, cy); path.lineTo(x - 7f, cy + 9f) }
            path.close()
            p.color = Theme.gold; c.drawPath(path, p)
        }
        val tp = UiKit.bodyPaint(SingleType.SMALL, Theme.text).apply { textAlign = Paint.Align.LEFT }
        val words = if (page == 2) "5-8" else "1-4"
        c.drawText(words, r.left + 44f, cy - (tp.ascent() + tp.descent()) / 2f, tp)
    }
    /** MORE BARS: the tab with More bars on - the swap arrows, and the bar's name with the half between them (the type steps down to
     *  fit a narrow cluster; never under 16 px) */
    private fun pageTabBars(c: Canvas, r: RectF, page: Int, bar: Int, bars: Int) {
        UiKit.glass(c, r, SingleVision.Surface.SHEET)
        val cy = r.centerY()
        for (left in listOf(true, false)) {
            val x = if (left) r.left + 22f else r.right - 22f
            path.reset()
            if (left) { path.moveTo(x + 7f, cy - 9f); path.lineTo(x - 7f, cy); path.lineTo(x + 7f, cy + 9f) }
            else { path.moveTo(x - 7f, cy - 9f); path.lineTo(x + 7f, cy); path.lineTo(x - 7f, cy + 9f) }
            path.close()
            p.style = Paint.Style.FILL; p.color = Theme.gold; c.drawPath(path, p)
        }
        val tp = UiKit.bodyPaint(SingleType.SMALL, Theme.text).apply { textAlign = Paint.Align.CENTER }
        val words = pageWords(page, bar, bars) { Tr.t(it) }
        val room = r.width() - 88f
        while (tp.textSize > 16f && tp.measureText(words) > room) tp.textSize -= 1f
        c.drawText(words, r.centerX(), cy - (tp.ascent() + tp.descent()) / 2f, tp)
    }

    /** Q3 "A": the chat sheet's Type button's width (its A glyph and the word, SMALL) */
    const val TYPE_GLYPH = 32f

    /** the Type button's box in a head [r] [typeW] wide: at the right end, left of the L / R glyphs (as round 2 drew them: the shoulders keep the last 120 px) */
    fun typeBox(r: RectF, typeW: Float): RectF {
        val right = r.right - 120f
        return RectF(right - typeW, r.top + 14f, right, r.top + 54f)
    }

    /** how many chips fit left of [limit] from [x] with [widths] (8 px between); the lit chip is kept by dropping chips before it */
    fun chipsShown(widths: List<Float>, x0: Float, limit: Float, lit: Int): IntRange {
        var first = 0
        fun endOf(a: Int, b: Int): Float = x0 + (a..b).sumOf { widths[it].toDouble() }.toFloat() + 8f * (b - a)
        var last = widths.size - 1
        while (last >= first && endOf(first, last) > limit) {
            if (last > lit) last-- else first++
        }
        return first..last
    }

    /**
     * the chat sheet's channel chips along [r]'s top (the lit one gold), the L / R glyphs at its right end and Q3 "A"'s Type button
     * (A, "Type") left of them; returns the Type button's box (a touch there types). Chips that would run under Type are left out
     * (never shrunk: the type scale), the lit one always shown
     */
    fun chatHead(c: Canvas, r: RectF, chans: List<String>, lit: Int): RectF {
        val y = r.top + 14f
        val words = chans.map { ch -> ch to UiKit.bodyPaint(SingleType.SMALL, Theme.text).measureText(ch) + 28f }
        val tw = UiKit.bodyPaint(SingleType.SMALL, Color.BLACK).let { tp -> TYPE_GLYPH + 12f + tp.measureText(Tr.t("Type")) + 28f }
        val type = typeBox(r, tw)
        val shown = chipsShown(words.map { it.second }, r.left + 16f, type.left - 12f, lit)
        var x = r.left + 16f
        for (i in shown) {
            val (ch, w) = words[i]
            val tp = UiKit.bodyPaint(SingleType.SMALL, if (i == lit) Color.BLACK else Theme.text, shadow = i != lit)
            val chip = RectF(x, y, x + w, y + 40f)
            if (i == lit) { p.style = Paint.Style.FILL; p.color = Theme.gold; c.drawRoundRect(chip, SingleType.R, SingleType.R, p) }
            else UiKit.glass(c, chip, SingleVision.Surface.PLATE)
            tp.textAlign = Paint.Align.CENTER
            c.drawText(ch, chip.centerX(), chip.centerY() - (tp.ascent() + tp.descent()) / 2f, tp)
            x += w + 8f
        }
        // Type: a SHEET plate with the A glyph and the word
        UiKit.glass(c, type, SingleVision.Surface.SHEET)
        UiKit.pad(c, aGlyph(), type.left + 14f + TYPE_GLYPH / 2f, type.centerY(), TYPE_GLYPH)
        val tp = UiKit.bodyPaint(SingleType.SMALL, Theme.gold).apply { textAlign = Paint.Align.LEFT }
        c.drawText(Tr.t("Type"), type.left + 14f + TYPE_GLYPH + 10f, type.centerY() - (tp.ascent() + tp.descent()) / 2f, tp)
        UiKit.pad(c, UiKit.shoulderGlyph(false), r.right - 92f, y + 20f, 40f)
        UiKit.pad(c, UiKit.shoulderGlyph(true), r.right - 40f, y + 20f, 40f)
        return type
    }

    /** a controls line at [r]'s foot, right-aligned (the type scale's small size) */
    fun foot(c: Canvas, r: RectF, vararg pairs: Pair<String, String>) {
        UiKit.hints(c, r.right - 16f, r.bottom - 28f, *pairs)
    }

    /** the map sheet's aura icons: their size and the gap between them, the column's inside margin (px at the 1080-line scale) */
    const val SIDE_ICON = 64f
    const val SIDE_GAP = 10f
    const val SIDE_PAD = 20f

    /** the icons a line of the map sheet's column [w] px wide holds - the grid [mapSide] draws, and the one the D-pad walks ([sideStep]) */
    fun sideCols(w: Float): Int = ((w - 2 * SIDE_PAD + SIDE_GAP) / (SIDE_ICON + SIDE_GAP)).toInt().coerceAtLeast(1)

    /**
     * A STOP IN THE MAP SHEET'S COLUMN: an aura ([debuff] or a buff, its [i] in its shown list), the Mail or the Calendar chip; [MAP] = off
     * the column, back on the map (the cursor leaves it)
     */
    data class Stop(val kind: Kind, val i: Int = 0) {
        enum class Kind { BUFF, DEBUFF, MAIL, CAL, MAP }
        companion object { val MAP = Stop(Kind.MAP) }
    }

    /**
     * THE D-PAD IN THE MAP SHEET'S COLUMN, as the column is drawn (the int/1602 audit: the walk was the bottom screen's - 8 a line with the
     * first aura on the RIGHT, Left = the next aura - while the sheet draws [cols] a line with the first aura on the LEFT, so Left moved
     * the cursor right and Up / Down jumped by 8). On the sheet: the buffs' lines, the debuffs' lines under them, the Mail and Calendar
     * chips under those (Mail left); the map lies LEFT of the column, so Left off a line's first icon (or off Mail) goes back to it.
     * [k] the pad key ("PADDLEFT" / "PADDRIGHT" / "PADDUP" / "PADDDOWN"); anything else leaves [at] where it is.
     */
    fun sideStep(at: Stop, k: String, nb: Int, nd: Int, cols: Int, mail: Boolean, cal: Boolean): Stop {
        val per = cols.coerceAtLeast(1)
        fun lastLine(n: Int) = (n - 1) / per
        // the first stop under the auras: Mail, else the Calendar (null = none)
        val chipDown = when { mail -> Stop(Stop.Kind.MAIL); cal -> Stop(Stop.Kind.CAL); else -> null }
        return when (at.kind) {
            Stop.Kind.MAP -> at
            Stop.Kind.BUFF, Stop.Kind.DEBUFF -> {
                val deb = at.kind == Stop.Kind.DEBUFF
                val n = if (deb) nd else nb
                val i = at.i.coerceIn(0, maxOf(0, n - 1))
                val col = i % per; val line = i / per
                when (k) {
                    "PADDLEFT" -> if (col > 0) at.copy(i = i - 1) else Stop.MAP
                    "PADDRIGHT" -> if (col + 1 < per && i + 1 < n) at.copy(i = i + 1) else at
                    "PADDDOWN" -> when {
                        i + per < n -> at.copy(i = i + per)
                        line < lastLine(n) -> at.copy(i = n - 1)                         // a short last line: its last icon
                        !deb && nd > 0 -> Stop(Stop.Kind.DEBUFF, minOf(col, nd - 1))
                        else -> chipDown ?: at
                    }
                    "PADDUP" -> when {
                        line > 0 -> at.copy(i = i - per)
                        deb && nb > 0 -> Stop(Stop.Kind.BUFF, minOf(lastLine(nb) * per + col, nb - 1))
                        else -> at
                    }
                    else -> at
                }
            }
            Stop.Kind.MAIL, Stop.Kind.CAL -> {
                val isMail = at.kind == Stop.Kind.MAIL
                when (k) {
                    "PADDLEFT" -> if (!isMail && mail) Stop(Stop.Kind.MAIL) else Stop.MAP
                    "PADDRIGHT" -> if (isMail && cal) Stop(Stop.Kind.CAL) else at
                    "PADDUP" -> {
                        // onto the last line of auras above: Mail its first icon, the Calendar its last
                        val deb = nd > 0
                        val n = if (deb) nd else nb
                        if (n == 0) at
                        else Stop(if (deb) Stop.Kind.DEBUFF else Stop.Kind.BUFF, if (isMail) lastLine(n) * per else n - 1)
                    }
                    else -> at
                }
            }
        }
    }

    /** Right from the map onto the column: its first buff, else its first debuff, else Mail, else the Calendar (none: stays on the map) */
    fun sideEnter(nb: Int, nd: Int, mail: Boolean, cal: Boolean): Stop = when {
        nb > 0 -> Stop(Stop.Kind.BUFF, 0)
        nd > 0 -> Stop(Stop.Kind.DEBUFF, 0)
        mail -> Stop(Stop.Kind.MAIL)
        cal -> Stop(Stop.Kind.CAL)
        else -> Stop.MAP
    }

    /**
     * THE COLUMN'S DETAILS (the user's pick on the int/1602 questions, Q2 "A": "A on an aura (or Mail) in the map sheet shows its details
     * in the side column"; never Home's own aura sheet or mail card, which single screen mode does not draw): what the column shows in
     * place of its grid. [Aura]: the chosen aura's card ([kind] and [time] already the sheet's words, [tip] the game's tooltip lines,
     * [removable] = A removes it); [Mail]: the unread mail's heading and its senders as the game names them (the bottom card's words)
     */
    sealed class SideDetail {
        data class Aura(val icon: Int?, val name: String, val kind: String, val time: String, val tip: List<String>, val debuff: Boolean,
                        val removable: Boolean) : SideDetail()
        data class Mail(val heading: String, val from: List<String>) : SideDetail()
    }

    /** what A / B do on the map sheet's column ([open] = its details show, [at] the cursor's stop) */
    enum class DetailAct { OPEN, CLOSE, REMOVE, PASS }

    /**
     * A and B on the column: A on an aura opens its details, A again Removes it (the bottom sheet's A); A on Mail opens / shuts its
     * details; B shuts the details first (B again: the bottom screen's own B, off the column). The Calendar's A and every other key
     * pass on (the Calendar room, the walk)
     */
    fun detailKey(open: Boolean, at: Stop, k: String): DetailAct = when (k) {
        "PAD1" -> when (at.kind) {
            Stop.Kind.BUFF, Stop.Kind.DEBUFF -> if (open) DetailAct.REMOVE else DetailAct.OPEN
            Stop.Kind.MAIL -> if (open) DetailAct.CLOSE else DetailAct.OPEN
            else -> DetailAct.PASS
        }
        "PAD2" -> if (open) DetailAct.CLOSE else DetailAct.PASS
        else -> DetailAct.PASS
    }

    /** the details stay open across a D-pad step only from an aura onto an aura (Left / Right step the auras with their card up) */
    fun detailAfterWalk(open: Boolean, from: Stop, to: Stop): Boolean {
        val aura = setOf(Stop.Kind.BUFF, Stop.Kind.DEBUFF)
        return open && from.kind in aura && to.kind in aura
    }

    /** [text] in lines no wider than [maxW] by [measure] (words kept whole; a word longer than a line is cut with an ellipsis) */
    fun wrap(text: String, maxW: Float, measure: (String) -> Float): List<String> {
        val out = ArrayList<String>()
        for (para in text.split('\n')) {
            var line = ""
            for (w0 in para.split(' ').filter { it.isNotEmpty() }) {
                val w = if (measure(w0) > maxW) CastFx.fit(w0, maxW) { measure(it) } else w0
                val next = if (line.isEmpty()) w else "$line $w"
                if (measure(next) <= maxW) line = next else { if (line.isNotEmpty()) out += line; line = w }
            }
            out += line
        }
        return out
    }

    /** the map sheet's right column in [r]: the auras' grid (buffs, then debuffs), the mail and Calendar stops, the zone line */
    fun mapSide(c: Canvas, r: RectF, zone: String, sub: String, buffs: List<Bitmap?>, debuffs: List<Bitmap?>, cursor: Int,
                mail: Boolean = true, cal: Boolean = true, mailLit: Boolean = false, calLit: Boolean = false,
                detail: SideDetail? = null, detailIcon: Bitmap? = null, note: String? = null) {
        UiKit.glass(c, r)
        val tt = UiKit.titlePaint(SingleType.TITLE, Theme.gold)
        c.drawText(zone, r.left + 20f, r.top + 44f, tt)
        if (detail != null) { drawDetail(c, r, buffs, debuffs, cursor, detail, detailIcon, note, mail, cal, mailLit, calLit); return }
        val st = UiKit.bodyPaint(SingleType.SMALL, Theme.text)
        c.drawText(sub, r.left + 20f, r.top + 76f, st)
        val sz = SIDE_ICON; val gap = SIDE_GAP
        fun grid(list: List<Bitmap?>, top: Float, label: String, base: Int): Float {
            val lp = UiKit.bodyPaint(SingleType.SMALL, Theme.dim)
            c.drawText(label, r.left + 20f, top + 22f, lp)
            val per = sideCols(r.width())                        // the walk's own count (sideStep)
            var y = top + 36f
            for ((i, b) in list.withIndex()) {
                val x = r.left + 20f + (i % per) * (sz + gap)
                if (i > 0 && i % per == 0) y += sz + gap
                val box = RectF(x, y, x + sz, y + sz)
                p.style = Paint.Style.FILL; p.color = Color.argb(230, 10, 8, 6); c.drawRoundRect(box, 6f, 6f, p)
                if (b != null) c.drawBitmap(b, null, RectF(box).apply { inset(3f, 3f) }, Paint(Paint.FILTER_BITMAP_FLAG))
                p.style = Paint.Style.STROKE; p.strokeWidth = if (base + i == cursor) 4f else 2f
                p.color = if (base + i == cursor) Theme.gold else Theme.bronze
                c.drawRoundRect(box, 6f, 6f, p)
            }
            return y + sz + 18f
        }
        var y = grid(buffs, r.top + 100f, Tr.t("Buffs"), 0)
        y = grid(debuffs, y, Tr.t("Debuffs"), buffs.size)
        // the stops of Home's open map: the mail, the Calendar
        val w = (r.width() - 40f - 12f) / 2f
        for ((i, t) in listOf(Tr.t("Mail") to (mail to mailLit), Tr.t("Calendar") to (cal to calLit)).withIndex()) {
            val (shown, lit) = t.second
            if (!shown) continue
            val chip = RectF(r.left + 20f + i * (w + 12f), y + 8f, r.left + 20f + i * (w + 12f) + w, y + 64f)
            if (lit) { p.style = Paint.Style.FILL; p.color = Theme.gold; c.drawRoundRect(chip, SingleType.R, SingleType.R, p) }
            else UiKit.glass(c, chip, SingleVision.Surface.PLATE)
            val bp = UiKit.bodyPaint(SingleType.BODY, if (lit) android.graphics.Color.BLACK else Theme.text, shadow = !lit).apply { textAlign = Paint.Align.CENTER }
            c.drawText(t.first, chip.centerX(), chip.centerY() - (bp.ascent() + bp.descent()) / 2f, bp)
        }
    }

    /** the Mail and Calendar chips in one line from [top] (the lit one gold) */
    private fun chips(c: Canvas, r: RectF, top: Float, mail: Boolean, cal: Boolean, mailLit: Boolean, calLit: Boolean) {
        val w = (r.width() - 40f - 12f) / 2f
        for ((i, t) in listOf(Tr.t("Mail") to (mail to mailLit), Tr.t("Calendar") to (cal to calLit)).withIndex()) {
            val (shown, lit) = t.second
            if (!shown) continue
            val chip = RectF(r.left + 20f + i * (w + 12f), top, r.left + 20f + i * (w + 12f) + w, top + 56f)
            if (lit) { p.style = Paint.Style.FILL; p.color = Theme.gold; c.drawRoundRect(chip, SingleType.R, SingleType.R, p) }
            else UiKit.glass(c, chip, SingleVision.Surface.PLATE)
            val bp = UiKit.bodyPaint(SingleType.BODY, if (lit) Color.BLACK else Theme.text, shadow = !lit).apply { textAlign = Paint.Align.CENTER }
            c.drawText(t.first, chip.centerX(), chip.centerY() - (bp.ascent() + bp.descent()) / 2f, bp)
        }
    }

    /**
     * Q2 "A": the column with an aura's or the mail's details - for an aura its line of icons on top (the cursor's neighbours: Left /
     * Right still step them), the card under it (the icon, the name TITLE, the kind and time SMALL, the tooltip BODY wrapped, cut at the
     * column's foot with an ellipsis); for the mail its heading and the senders; the chips at the foot; a note (a refused Remove) and the
     * controls line over them. The type scale only, no auto-fit
     */
    private fun drawDetail(c: Canvas, r: RectF, buffs: List<Bitmap?>, debuffs: List<Bitmap?>, cursor: Int, d: SideDetail, icon: Bitmap?,
                           note: String?, mail: Boolean, cal: Boolean, mailLit: Boolean, calLit: Boolean) {
        val x0 = r.left + SIDE_PAD
        val textW = r.width() - 2 * SIDE_PAD
        val chipTop = r.bottom - 20f - 56f
        val hintY = chipTop - 30f
        var y = r.top + 72f
        if (d is SideDetail.Aura) {
            // the cursor's line of its list
            val per = sideCols(r.width())
            val deb = cursor >= buffs.size
            val list = if (deb) debuffs else buffs
            val i = if (deb) cursor - buffs.size else cursor
            val start = (i / per) * per
            for (j in start until minOf(list.size, start + per)) {
                val bx = x0 + (j - start) * (SIDE_ICON + SIDE_GAP)
                val box = RectF(bx, y, bx + SIDE_ICON, y + SIDE_ICON)
                p.style = Paint.Style.FILL; p.color = Color.argb(230, 10, 8, 6); c.drawRoundRect(box, 6f, 6f, p)
                list[j]?.let { b -> c.drawBitmap(b, null, RectF(box).apply { inset(3f, 3f) }, Paint(Paint.FILTER_BITMAP_FLAG)) }
                p.style = Paint.Style.STROKE; p.strokeWidth = if (j == i) 4f else 2f
                p.color = if (j == i) Theme.gold else Theme.bronze
                c.drawRoundRect(box, 6f, 6f, p)
            }
            y += SIDE_ICON + 24f
            val nameP = UiKit.titlePaint(SingleType.TITLE, if (d.debuff) Color.rgb(240, 110, 100) else Theme.gold)
            c.drawText(CastFx.fit(d.name, textW) { nameP.measureText(it) }, x0, y + 30f, nameP)
            y += 46f
            val sp = UiKit.bodyPaint(SingleType.SMALL, Theme.dim)
            val sub = listOf(Tr.t(d.kind), d.time.takeIf { it.isNotEmpty() }?.let { Tr.t(it) }).filterNotNull().joinToString("  \u00b7  ")
            c.drawText(CastFx.fit(sub, textW) { sp.measureText(it) }, x0, y + 22f, sp)
            y += 44f
            val bp = UiKit.bodyPaint(SingleType.BODY, Theme.text)
            val lines = wrap(d.tip.joinToString("\n"), textW) { bp.measureText(it) }
            val lh = SingleType.BODY + 8f
            val room = ((hintY - 40f - y) / lh).toInt().coerceAtLeast(0)
            for ((k, l) in lines.take(room).withIndex()) {
                val last = k == room - 1 && lines.size > room
                c.drawText(if (last) CastFx.fit(l + "\u2026", textW) { bp.measureText(it) } else l, x0, y + SingleType.BODY + k * lh, bp)
            }
            hints(c, r.right - 16f, hintY, if (d.removable) listOf(aGlyph() to "Remove", UiKit.backGlyph() to "Back") else listOf(UiKit.backGlyph() to "Back"))
        } else if (d is SideDetail.Mail) {
            c.drawText(Tr.t(d.heading), x0, y + 30f, UiKit.titlePaint(SingleType.TITLE, Theme.gold))
            y += 56f
            val bp = UiKit.bodyPaint(SingleType.BODY, Theme.text)
            for ((k, n) in d.from.withIndex()) c.drawText(CastFx.fit(n, textW) { bp.measureText(it) }, x0, y + SingleType.BODY + k * (SingleType.BODY + 10f), bp)
            hints(c, r.right - 16f, hintY, listOf(UiKit.backGlyph() to "Back"))
        }
        if (!note.isNullOrEmpty()) {
            val np = UiKit.bodyPaint(SingleType.SMALL, Color.rgb(255, 200, 90))
            c.drawText(CastFx.fit(Tr.t(note), textW) { np.measureText(it) }, x0, hintY - 40f, np)
        }
        chips(c, r, chipTop, mail, cal, mailLit, calLit)
    }

    /** the A glyph in the Settings' button layout (as the aura sheet draws it) */
    private fun aGlyph(): String = when (CastSettings.buttonLayout) {
        CastSettings.ButtonLayout.XBOX -> "ltr_a"
        CastSettings.ButtonLayout.PLAYSTATION -> "shp_cross"
        else -> "rev_a"
    }

    /** a controls line at the type scale's SMALL, right-aligned at [right] (glyph, word pairs), its middle at [cy] */
    private fun hints(c: Canvas, right: Float, cy: Float, pairs: List<Pair<String, String>>) {
        val tp = UiKit.bodyPaint(SingleType.SMALL, Theme.text)
        var x = right
        for ((glyph, word) in pairs.reversed()) {
            val t = Tr.t(word)
            x -= tp.measureText(t)
            c.drawText(t, x, cy - (tp.ascent() + tp.descent()) / 2f, tp)
            x -= 24f
            UiKit.pad(c, glyph, x, cy, 36f)
            x -= 18f + 24f
        }
    }
}

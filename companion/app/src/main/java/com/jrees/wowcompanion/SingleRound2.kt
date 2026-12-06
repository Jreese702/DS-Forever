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
    /** the chat sheet's chips (L / R step them): their words and the chat types each shows (null = every line the checklist shows) */
    val CHIPS: List<Pair<String, Set<String>?>> = listOf("All" to null, "Guild" to setOf("guild", "officer"),
        "Party" to setOf("party", "party_leader", "raid", "raid_leader", "raid_warning", "instance_chat", "instance_chat_leader"),
        "Whisper" to setOf("whisper", "whisper_inform", "bn_whisper", "bn_whisper_inform"),
        "Say" to setOf("say", "yell", "emote", "text_emote"), "Trade" to emptySet())

    /** chip [i] shows a line of type [ch] in channel [chan] (Trade: the numbered channel named Trade) */
    fun chipShows(i: Int, ch: String, chan: String): Boolean {
        val c = CHIPS.getOrNull(i) ?: return true
        val set = c.second ?: return true
        if (c.first == "Trade") return ch == "channel" && chan.contains("Trade")
        return ch in set
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    /** the cluster's page tab in [r] (screen px): page [page] of 2 lit */
    fun pageTab(c: Canvas, r: RectF, page: Int) {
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

    /** the chat sheet's channel chips along [r]'s top (the lit one gold) */
    fun chatHead(c: Canvas, r: RectF, chans: List<String>, lit: Int) {
        var x = r.left + 16f
        val y = r.top + 14f
        for ((i, ch) in chans.withIndex()) {
            val tp = UiKit.bodyPaint(SingleType.SMALL, if (i == lit) Color.BLACK else Theme.text, shadow = i != lit)
            val w = tp.measureText(ch) + 28f
            val chip = RectF(x, y, x + w, y + 40f)
            if (i == lit) { p.style = Paint.Style.FILL; p.color = Theme.gold; c.drawRoundRect(chip, SingleType.R, SingleType.R, p) }
            else UiKit.glass(c, chip, SingleVision.Surface.PLATE)
            tp.textAlign = Paint.Align.CENTER
            c.drawText(ch, chip.centerX(), chip.centerY() - (tp.ascent() + tp.descent()) / 2f, tp)
            x += w + 8f
        }
        UiKit.pad(c, UiKit.shoulderGlyph(false), r.right - 92f, y + 20f, 40f)
        UiKit.pad(c, UiKit.shoulderGlyph(true), r.right - 40f, y + 20f, 40f)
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

    /** the map sheet's right column in [r]: the auras' grid (buffs, then debuffs), the mail and Calendar stops, the zone line */
    fun mapSide(c: Canvas, r: RectF, zone: String, sub: String, buffs: List<Bitmap?>, debuffs: List<Bitmap?>, cursor: Int,
                mail: Boolean = true, cal: Boolean = true, mailLit: Boolean = false, calLit: Boolean = false) {
        UiKit.glass(c, r)
        val tt = UiKit.titlePaint(SingleType.TITLE, Theme.gold)
        c.drawText(zone, r.left + 20f, r.top + 44f, tt)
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
}

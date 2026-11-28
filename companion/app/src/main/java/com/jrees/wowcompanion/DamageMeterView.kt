package com.jrees.wowcompanion

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * HOME'S DAMAGE METER MODULE (a player, 2026-11-08; the data is [DamageMeter], the Character add-on's `dmeter` document). A Home widget:
 * a well at the FOOT of the chat's or the map's column (HomeLayout.meter, Edit Home moves it; HomeLayoutSolver lays it), sized by
 * [DamageMeter.height] and cut to what the column can spare:
 *  - IN A FIGHT one line: "In a fight", its length, and your place in the group's list ("2nd of 5"; none solo). The game hides every
 *    amount from add-ons in a fight, yours too (the Thor, 2026-11-28), so the numbers come when it ends;
 *  - AFTER IT the group's list: one row per member (pets as the game lists them), a bar in the class colour as long as the row's
 *    total against the top one, the place, the name, per second, total and share. Your row's name in gold.
 *  - IN EDIT HOME before the game's meter has a fight in it: its one line with the module's name, so it can be placed.
 * A TAP steps the list (the focused quest card's way, "Tap it to fold it"): Damage -> Healing (when someone healed) -> folded (the
 * head line with your own numbers) -> Damage. Only the app's view changes: nothing is sent to the game.
 */
@SuppressLint("ViewConstructor")
class DamageMeterView(context: Context, private val live: DamageMeterLive) : View(context) {
    /** Home's: a tap on the module */
    var onTap: (() -> Unit)? = null
    /** Home's: the fold (HomeSettings.meterMin), read at draw time */
    var folded: () -> Boolean = { false }

    private val pTitle by themed { UiKit.titlePaint(28f) }
    private val pBody by themed { UiKit.bodyPaint(25f, Color.WHITE) }
    private val pNum by themed { UiKit.numberPaint(25f, Color.WHITE) }
    private val pDim by themed { UiKit.numberPaint(23f, Theme.textDim) }
    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val well = RectF()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        UiKit.asTitle(pTitle); UiKit.asBody(pBody); UiKit.asNumber(pNum); UiKit.asNumber(pDim)
        well.set(0f, 0f, w, h)
        UiKit.module(c, well)
        val pad = DamageMeter.PAD
        val left = pad + 8f; val right = w - pad - 8f
        val cy = pad + DamageMeter.LINE / 2f
        val doc = live.doc
        if (doc?.state == DamageMeter.State.FIGHT) { fightLine(c, doc, left, right, cy); return }
        if (doc?.state != DamageMeter.State.DONE) {
            // Edit Home's stand-in (Home lays no module for it otherwise): the module's name, and that no fight is in the meter yet
            pTitle.textAlign = Paint.Align.LEFT
            val t = Tr.t("Damage meter")
            c.drawText(fit(pTitle, t, right - left), left, baseline(pTitle, cy), pTitle)
            val note = Tr.t("No fight yet")
            val from = left + pTitle.measureText(t) + 16f
            if (right - from > 40f) { pDim.textAlign = Paint.Align.RIGHT; c.drawText(fit(pDim, note, right - from), right, baseline(pDim, cy), pDim) }
            return
        }
        val page = DamageMeter.pageOf(doc, live.page)
        val fold = folded()
        // the head: the list's name and the fight's length; folded, your own numbers on the right
        val title = Tr.t(if (page == DamageMeter.Page.HEALING) "Healing" else "Damage")
        pTitle.textAlign = Paint.Align.LEFT
        c.drawText(title, left, baseline(pTitle, cy), pTitle)
        var x = left + pTitle.measureText(title) + 14f
        // never a clock past 6 h (the first Thor run: a stale session said 49 days; the feed's d2 drops it too)
        doc.seconds?.takeIf { it in 1 until 6 * 3600 }?.let { s ->
            pDim.textAlign = Paint.Align.LEFT
            val clock = DamageMeter.clock(s)
            c.drawText(clock, x, baseline(pDim, cy), pDim); x += pDim.measureText(clock) + 14f
        }
        val rightWords = when {
            fold -> summary(doc)
            doc.hidden > 0 -> Tr.t("${doc.hidden} hidden")
            else -> ""
        }
        if (rightWords.isNotEmpty()) {
            pDim.textAlign = Paint.Align.RIGHT
            c.drawText(fit(pDim, rightWords, right - x), right, baseline(pDim, cy), pDim)
        }
        if (fold) return
        val rows = DamageMeter.shown(DamageMeter.list(doc, page)).take(DamageMeter.rowsFit(h))
        val top = rows.maxOfOrNull { it.total }?.takeIf { it > 0 } ?: 1L
        var y = pad + DamageMeter.LINE
        for (r in rows) {
            row(c, r, top, pad, y, w - pad, y + DamageMeter.ROW)
            y += DamageMeter.ROW
        }
    }

    /** your own words on the right: DPS where the add-on could read it, your place ("2nd of 5", none solo), HPS */
    private fun ownWords(me: DamageMeter.Me?): String = DamageMeter.ownWords(me, Tr.lang(), Tr.t("DPS"), Tr.t("HPS"))

    /** the fight's line: "In a fight" and its length on the left, your place on the right (the after-fight head's layout). On the
     *  Thor the game hides your numbers in a fight (d5), so there is no DPS to draw until it ends */
    private fun fightLine(c: Canvas, doc: DamageMeter.Doc, left: Float, right: Float, cy: Float) {
        pTitle.textAlign = Paint.Align.LEFT
        val title = Tr.t("In a fight")
        c.drawText(fit(pTitle, title, right - left), left, baseline(pTitle, cy), pTitle)
        var x = left + pTitle.measureText(title) + 14f
        doc.seconds?.takeIf { it in 1 until 6 * 3600 }?.let { s ->
            pDim.textAlign = Paint.Align.LEFT
            val clock = DamageMeter.clock(s)
            c.drawText(clock, x, baseline(pDim, cy), pDim); x += pDim.measureText(clock) + 14f
        }
        val words = ownWords(doc.me)
        if (words.isNotEmpty() && right - x > 40f) {
            pDim.textAlign = Paint.Align.RIGHT
            c.drawText(fit(pDim, words, right - x), right, baseline(pDim, cy), pDim)
        }
    }

    /** folded: your own line ("310 DPS · 2nd of 5"; a healer's HPS too) */
    private fun summary(doc: DamageMeter.Doc): String = doc.me?.let { ownWords(it) } ?: ""

    /** one member's row: the class-coloured bar (its total against the top one), place + name, per second, total, share */
    private fun row(c: Canvas, r: DamageMeter.Row, top: Long, l: Float, t: Float, rr: Float, b: Float) {
        box.set(l, t + 3f, rr, b - 3f)
        pFill.style = Paint.Style.FILL
        pFill.color = Theme.field
        c.drawRoundRect(box, 6f, 6f, pFill)
        val k = (r.total.toFloat() / top).coerceIn(0f, 1f)
        if (k > 0f) {
            val colour = if (r.cls != null) Theme.classColourOf(r.cls) else Theme.dim
            pFill.color = Color.argb(150, Color.red(colour), Color.green(colour), Color.blue(colour))
            c.drawRoundRect(box.left, box.top, box.left + box.width() * k, box.bottom, 6f, 6f, pFill)
        }
        val cy = box.centerY()
        // the numbers first (right-aligned), so the name is cut to what is left
        val nums = DamageMeter.short(r.perSec) + "  " + DamageMeter.short(r.total) + (r.share?.let { "  $it%" } ?: "")
        pNum.textAlign = Paint.Align.RIGHT; pNum.color = Color.WHITE
        c.drawText(nums, box.right - 10f, baseline(pNum, cy), pNum)
        val nameRight = box.right - 10f - pNum.measureText(nums) - 16f
        pBody.textAlign = Paint.Align.LEFT
        pBody.color = if (r.me) Theme.gold else Color.WHITE
        c.drawText(fit(pBody, "${r.place}. ${r.name}", nameRight - (box.left + 10f)), box.left + 10f, baseline(pBody, cy), pBody)
    }

    private fun baseline(p: Paint, cy: Float) = cy - (p.ascent() + p.descent()) / 2f

    /** [s] cut to [maxW] px with an ellipsis, or unchanged when it fits (SettingsView's rule) */
    private fun fit(p: Paint, s: String, maxW: Float): String {
        if (maxW <= 0f) return ""
        if (p.measureText(s) <= maxW) return s
        val n = p.breakText(s, true, (maxW - p.measureText("…")).coerceAtLeast(0f), null)
        return s.substring(0, n).trimEnd() + "…"
    }

    // ------------------------------------------------------------------------------------------------ touch

    private var downX = 0f
    private var downY = 0f

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (live.doc == null) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y }
            MotionEvent.ACTION_UP -> if (abs(e.x - downX) <= SLOP && abs(e.y - downY) <= SLOP) onTap?.invoke()
        }
        return true
    }

    private companion object {
        const val SLOP = 24f
    }
}

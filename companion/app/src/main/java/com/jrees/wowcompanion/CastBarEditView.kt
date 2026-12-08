package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/**
 * cb22 THE TAP-TO-CAST BAR'S EDIT, IN PLACE (the user, 2026-12-07: "no I dont want a whole new page, just make sure that when editing it,
 * the bare slides over to be full sized if its only showing half, I dont want a whole new screen"; the earlier asks it keeps: "hold it
 * whereever on the screen and drop it into a slot. (and add a trashcan somewhere that is clear that I can drop the skill there to remove
 * it) if a skill gets dropped on top of another one then swap them"; the logic is [CastBarArrange]'s cb21 / cb22 part).
 *
 * No page and no dimming: Home lays this view over its page only so a held skill can be carried anywhere on it. It draws the bar
 * itself at its FULL size in place - from the bar's 0.5 s hold ([open]) the bar's plate SLIDES out from where it lies (a LEFT / RIGHT
 * half, a Split's halves) to the whole width on its own row ([CastBarArrange.EditLay]), the hidden slots sliding in from under its edge,
 * a trash can and Done by it; the held skill stays under the finger (the bar hands its finger over: [fingerMove] / [fingerUp]).
 *  - a set slot held (0.5 s, or dragged at once) lifts; it follows the finger ANYWHERE and drops into a slot (empty: it moves there; set:
 *    the two swap), onto the trash can (off the bar; the can opens its lid and glows red, the skill shrinks over it so the can stays
 *    seen) or anywhere else (nothing changes) - each drop is ONE edit, sent whole ([onAct]: Home sends Book b100's codes, as before);
 *  - an empty slot is blank: the first tap shows its +, the second opens the Controller room's chooser on it ([CastBarArrange.Act.Add];
 *    the edit ends at once); a set slot's tap does nothing here (no cast while editing);
 *  - Done, or a tap anywhere off the bar, the can and Done, slides the bar back to its own size ([close]).
 * A FIGHT ([fightClose]: Home's, or the add-on's lockdown in the bar's document) ends it at once: a lifted skill is dropped with nothing
 * sent. Its frames are its own (postInvalidateOnAnimation while it moves): never paced. Touch only: the controller keeps the Controller
 * room's Tap to cast page (Bind, X Move) as its way to edit the bar.
 */
class CastBarEditView(context: Context) : View(context) {

    /** a drop / a + 's second tap: Home sends it (Move / Remove as Book b100's codes, Add as the room's chooser) */
    var onAct: ((CastBarArrange.Act) -> Unit)? = null
    /** the edit is over (after its slide back, or at once): Home shows its own bar again */
    var onClosed: (() -> Unit)? = null

    private var bar: CastStripModel.Bar? = null
    /** where the bar and each slot lay on Home when the edit began (this view's px; a slot scrolled out of view lies past the bar's edge) */
    private var fromBar = RectF()
    private var fromSlots: List<RectF?> = emptyList()
    /** cb23: the full bar's box when not the bar's own row (the corner's edit), null = EditLay's own */
    private var toWide: RectF? = null
    /** the slide: opening (true) or closing, its start (uptimeMillis); [shown] = the edit takes touches (open, not on its way back) */
    private var opening = false
    private var slideAt = 0L
    var shown = false
        private set
    /** the wide bar is on screen at all (opening, open or sliding back) */
    val isOpen: Boolean get() = visibility == VISIBLE

    /** the lifted skill (its own slot, -1 none) and the finger (this view's px) */
    var lifted = -1
        private set
    private var fx = 0f
    private var fy = 0f
    /** a finger down on a slot of the wide bar that has not lifted yet: its slot, where it went down */
    private var pressSlot = -1
    private var downX = 0f
    private var downY = 0f
    private var downDone = false
    /** when the held skill came over the trash (uptimeMillis; -1 = not over it): it shrinks there */
    private var overTrashAt = -1L
    /** the held skill's side as last drawn (px; tests) */
    var liftedSide = 0f
        private set
    /** the bar's held finger has moved off where it was held (a release in place is no drop: the slots widened under it) */
    private var travelled = false
    private var heldX = 0f
    private var heldY = 0f
    /** the blank slot whose + shows (the first tap; -1 none) */
    var armed = -1
        private set
    /** an edit shown at its drop until the add-on's document has it ([CastBarArrange.ECHO_MS]) */
    private var pendingAct: CastBarArrange.Act? = null
    private var pendingBar: CastStripModel.Bar? = null
    private var pendingUntil = 0L
    private val holdRun = Runnable { holdNow() }
    private val holdAt = android.os.Handler(android.os.Looper.getMainLooper())

    init { visibility = GONE }

    fun update(b: CastStripModel.Bar) {
        if (pendingAct != null && b != pendingBar) pendingAct = null
        bar = b
        if (shown && b.fight) fightClose()                                  // the add-on's lockdown: no edit
        invalidate()
    }

    /**
     * Home's bar was held 0.5 s on slot [held] (a set slot): the bar slides out to its full size from [barBox] (the bar's box; a Split's
     * two halves together) and [slots] (each slot's box where it lies, null = unknown: from the bar's middle), all in this view's px;
     * the finger at [x], [y] keeps the skill lifted. [held] -1 = begun with nothing lifted. cb23: [wide] = where the full bar lies when
     * that is not the bar's own row (single screen mode's corner cluster: CastBarArrange.cornerWide); null = Home's own rule.
     */
    fun open(barBox: RectF, slots: List<RectF?>, held: Int, x: Float, y: Float, wide: RectF? = null) {
        fromBar = RectF(barBox); fromSlots = slots; toWide = wide?.let { RectF(it) }
        opening = true; slideAt = SystemClock.uptimeMillis(); shown = true
        lifted = held; fx = x; fy = y; pressSlot = -1; armed = -1; overTrashAt = -1L
        heldX = x; heldY = y; travelled = false
        visibility = VISIBLE
        invalidate()
    }

    /** Done, a tap off the bar, Home leaving: the bar slides back to its own size ([animate] false: at once); a lifted skill goes back */
    fun close(animate: Boolean = true) {
        if (!isOpen) return
        holdAt.removeCallbacks(holdRun)
        lifted = -1; pressSlot = -1; armed = -1
        if (!animate || !shown) { gone(); return }
        shown = false; opening = false
        val now = SystemClock.uptimeMillis()
        // back from where the slide is now (a close in the middle of the opening runs back from there)
        val k = progress(now)
        slideAt = now - ((1f - k) * CastBarArrange.SLIDE_MS).toLong()
        invalidate()
    }

    /** a fight began (Home's, or the add-on's lockdown): shut at once; a lifted skill is dropped with nothing sent */
    fun fightClose() { if (isOpen) { holdAt.removeCallbacks(holdRun); lifted = -1; pressSlot = -1; gone() } }

    private fun gone() {
        shown = false; opening = false; lifted = -1; pressSlot = -1; armed = -1
        visibility = GONE
        onClosed?.invoke()
    }

    // ---------------------------------------------------------------- the bar's finger, handed over at the hold

    fun fingerMove(x: Float, y: Float) {
        if (lifted < 0) return
        fx = x; fy = y
        if (kotlin.math.hypot(x - heldX, y - heldY) > CastBarArrange.EDIT_LIFT_SLOP) travelled = true
        overTrash()
        invalidate()
    }

    /** the held skill came over the trash now (its shrink starts) or left it */
    private fun overTrash() {
        val on = lifted >= 0 && lay().target(fx, fy) == CastBarArrange.TRASH
        if (!on) overTrashAt = -1L else if (overTrashAt < 0L) overTrashAt = SystemClock.uptimeMillis()
    }
    fun fingerUp(x: Float, y: Float) { fx = x; fy = y; drop() }
    fun fingerCancel() { lifted = -1; overTrashAt = -1L; invalidate() }

    /** the layout now: the page's size and the bar's own box */
    fun lay() = CastBarArrange.EditLay(width.toFloat(), height.toFloat(), box(fromBar), toWide?.let { box(it) })

    /** the lifted skill let go at the finger: ONE edit (or nothing) */
    private fun drop() {
        val from = lifted
        lifted = -1; overTrashAt = -1L
        if (from < 0) { invalidate(); return }
        if (!travelled) { invalidate(); return }                           // let go where it was held: nothing (the bar stays wide)
        val a = CastBarArrange.editDrop(from, lay().target(fx, fy))
        if (a != CastBarArrange.Act.None) {
            bar?.let { b -> pendingAct = a; pendingBar = b; pendingUntil = SystemClock.uptimeMillis() + CastBarArrange.ECHO_MS }
            postDelayed({ invalidate() }, CastBarArrange.ECHO_MS + 20L)
            onAct?.invoke(a)
        }
        invalidate()
    }

    private fun shownBar(): CastStripModel.Bar? {
        val b = bar ?: return null
        val a = pendingAct ?: return b
        if (SystemClock.uptimeMillis() >= pendingUntil) { pendingAct = null; return b }
        return CastBarArrange.preview(b, a)
    }
    private fun pendingOn() = pendingAct != null && SystemClock.uptimeMillis() < pendingUntil

    private fun holdNow() {
        val i = pressSlot
        if (i < 0 || !shown || !CastBarArrange.liftable(bar, i) || pendingOn()) return
        lift(i)
    }
    private fun lift(i: Int) {
        holdAt.removeCallbacks(holdRun)
        pressSlot = -1; lifted = i; armed = -1; travelled = true
        parent?.requestDisallowInterceptTouchEvent(true)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    // ---------------------------------------------------------------- the page's own touches

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!isOpen) return false
        if (!shown) return true                                             // sliding back: nothing under it takes the touch either
        val lay = lay()
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                holdAt.removeCallbacks(holdRun)
                downX = ev.x; downY = ev.y; fx = ev.x; fy = ev.y
                downDone = lay.done.let { ev.x >= it.l && ev.x <= it.r && ev.y >= it.t && ev.y <= it.b }
                val t = lay.target(ev.x, ev.y)
                pressSlot = if (t >= 0 && progress(SystemClock.uptimeMillis()) >= 1f) t else -1
                if (pressSlot >= 0 && CastBarArrange.liftable(bar, pressSlot) && !pendingOn()) holdAt.postDelayed(holdRun, CastBarArrange.HOLD_MS)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                fx = ev.x; fy = ev.y
                overTrash()
                if (lifted < 0 && pressSlot >= 0 && kotlin.math.hypot(ev.x - downX, ev.y - downY) > CastBarArrange.EDIT_LIFT_SLOP) {
                    if (CastBarArrange.liftable(bar, pressSlot) && !pendingOn()) lift(pressSlot) else { holdAt.removeCallbacks(holdRun); pressSlot = -1 }
                }
                if (lifted >= 0) invalidate()
            }
            MotionEvent.ACTION_UP -> {
                holdAt.removeCallbacks(holdRun)
                fx = ev.x; fy = ev.y
                if (lifted >= 0) { parent?.requestDisallowInterceptTouchEvent(false); drop(); return true }
                val was = pressSlot; pressSlot = -1
                if (downDone && lay.done.let { ev.x >= it.l && ev.x <= it.r && ev.y >= it.t && ev.y <= it.b }) {
                    close(); return true
                }
                // a tap off the bar, the can and Done: the edit is over (the bar slides back)
                if (!lay.onEdit(downX, downY) && !lay.onEdit(ev.x, ev.y)) { close(); return true }
                val t = lay.target(ev.x, ev.y)
                if (was >= 0 && t == was && !pendingOn()) {
                    // a set slot: nothing here (no cast while editing); a blank one: + first, then the chooser
                    val a = if (CastBarArrange.plus(bar, was)) (if (armed == was) CastBarArrange.Act.Add(was) else CastBarArrange.Act.Arm(was))
                        else CastBarArrange.Act.None
                    armed = CastBarArrange.armedAfter(a)
                    if (a is CastBarArrange.Act.Add) { onAct?.invoke(a); gone(); return true }
                } else armed = -1                                           // a tap anywhere else on the bar takes the + away
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                holdAt.removeCallbacks(holdRun)
                if (lifted >= 0) parent?.requestDisallowInterceptTouchEvent(false)
                lifted = -1; pressSlot = -1; invalidate()
            }
        }
        return true
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (changedView !== this && isOpen && !isShown) gone()              // Home went (a room, the game): no wide bar left behind
    }

    // ---------------------------------------------------------------- drawing

    private fun progress(now: Long): Float = CastBarArrange.slide(now - slideAt, true).let { if (opening || shown) it else 1f - it }

    private val pWell = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pIcon = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val r0 = RectF()
    private val iconBox = RectF()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val now = SystemClock.uptimeMillis()
        val k = progress(now)
        val moving = (now - slideAt) < CastBarArrange.SLIDE_MS
        if (!shown && !moving) { if (isOpen) gone(); return }               // the slide back has ended (once: onClosed once)
        val lay = lay()
        // the bar's own plate, from its own box out to the whole width on its row (no page, nothing dimmed)
        val plate = rect(CastBarArrange.lerp(box(fromBar), lay.wide, k))
        UiKit.module(c, plate)
        val chrome = ((k - 0.4f) / 0.6f).coerceIn(0f, 1f)                   // the can, Done and the hint come in as it widens
        val target = if (lifted >= 0) lay.target(fx, fy) else CastBarArrange.NOWHERE
        if (chrome > 0f) drawChrome(c, lay, chrome, hot = target == CastBarArrange.TRASH)
        val b = shownBar()
        val (wl, wr) = CastStripModel.window(plate.width())
        val sv = c.save()
        c.clipRect(plate.left + wl, plate.top, plate.left + wr, plate.bottom)   // the slots slide in from under the bar's edge
        for (i in 0 until CastStripModel.SLOTS) {
            val to = lay.slot(i)
            val from = fromSlots.getOrNull(i)?.let { box(it) } ?: CastStripModel.Box(fromBar.centerX(), fromBar.centerY(), fromBar.centerX(), fromBar.centerY())
            val r = rect(CastBarArrange.lerp(from, to, k))
            val s = if (i == lifted) null else CastStripModel.radialFaced(b?.slots?.getOrNull(i))
            drawSlot(c, r, s, lit = i == pressSlot)
            if (i == armed && s?.filled != true) plus(c, r)
            if (i == target && i != lifted) outline(c, r, CastStripView.CAST_GOLD)
        }
        c.restoreToCount(sv)
        if (lifted >= 0) drawLifted(c, lay, target, now)
        if (moving || lifted >= 0) postInvalidateOnAnimation()
    }

    private fun drawChrome(c: Canvas, lay: CastBarArrange.EditLay, a: Float, hot: Boolean) {
        val al = (255 * a).toInt()
        UiKit.button(c, rect(lay.done), "Done", if (downDone && pressSlot < 0 && lifted < 0) UiKit.Button.DOWN else UiKit.Button.UP)
        val hp = UiKit.bodyPaint(24f, Theme.text).apply { alpha = al; setShadowLayer(4f, 0f, 1f, Color.BLACK) }
        val hint = Tr.t(CastBarArrange.EDIT_HINT)
        if (lay.hintX + hp.measureText(hint) + 24f < lay.trash.l)
            c.drawText(hint, lay.hintX, lay.hintY - (hp.ascent() + hp.descent()) / 2f, hp)
        drawTrash(c, rect(lay.trash), hot = hot, alpha = al)
    }

    /** the trash can (Home edit mode's bin, bigger): bronze at rest; under a lifted skill its lid opens and it all glows red */
    private fun drawTrash(c: Canvas, r: RectF, hot: Boolean, alpha: Int) {
        pFill.style = Paint.Style.FILL; pFill.color = if (hot) Color.rgb(90, 14, 10) else Theme.ink; pFill.alpha = alpha                       // opaque: Home under it never shows through
        c.drawRoundRect(r, 22f, 22f, pFill)
        UiKit.module(c, r, alpha = alpha)
        val cx = r.centerX(); val cy = r.centerY() - 12f; val k = 1.0f
        val body = Path().apply {
            moveTo(cx - 26f * k, cy - 14f * k); lineTo(cx + 26f * k, cy - 14f * k); lineTo(cx + 20f * k, cy + 28f * k); lineTo(cx - 20f * k, cy + 28f * k); close()
        }
        pFill.color = if (hot) Color.rgb(220, 60, 40) else Theme.bronze; pFill.alpha = alpha
        c.drawPath(body, pFill)
        pLine.strokeWidth = 4f * k; pLine.color = Theme.ink; pLine.alpha = alpha
        for (dx in floatArrayOf(-10f, 0f, 10f)) c.drawLine(cx + dx * k, cy - 6f * k, cx + dx * 0.85f * k, cy + 22f * k, pLine)
        val sv = c.save()
        if (hot) c.rotate(-28f, cx - 28f * k, cy - 20f * k)
        pFill.color = if (hot) Color.rgb(240, 90, 60) else Theme.gold; pFill.alpha = alpha
        c.drawRoundRect(RectF(cx - 32f * k, cy - 26f * k, cx + 32f * k, cy - 18f * k), 3f, 3f, pFill)
        c.drawRoundRect(RectF(cx - 8f * k, cy - 34f * k, cx + 8f * k, cy - 26f * k), 3f, 3f, pFill)
        c.restoreToCount(sv)
        val p = UiKit.bodyPaint(24f, if (hot) Color.WHITE else Theme.text).apply { textAlign = Paint.Align.CENTER; this.alpha = alpha }
        c.drawText(Tr.t(if (hot) "Remove" else "Trash"), cx, r.bottom - 12f, p)
        if (hot) { pGlow.color = Color.argb(200, 230, 50, 30); pGlow.strokeWidth = 16f; c.drawRoundRect(RectF(r).apply { inset(-4f, -4f) }, 26f, 26f, pGlow) }
    }

    /** one slot: the dark well, the thing's icon, the bar's ring; an empty one stays blank (its + only after the first tap) */
    private fun drawSlot(c: Canvas, r: RectF, s: CastStripModel.Slot?, lit: Boolean, alpha: Int = 255) {
        pWell.color = Theme.ink; pWell.alpha = 230 * alpha / 255
        c.drawRoundRect(r, 4f, 4f, pWell)
        if (s?.filled == true) iconOf(s)?.let { bm ->
            val inset = r.width() * 0.07f
            iconBox.set(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset)
            pIcon.alpha = alpha; c.drawBitmap(bm, null, iconBox, pIcon); pIcon.alpha = 255
        }
        if (!UiKit.ringBox(c, r, CastStripView.RING_SCALE, lit = lit, alpha = alpha)) {
            val path = Path().apply { addRoundRect(r, 4f, 4f, Path.Direction.CW) }
            UiKit.ringEdge(c, path, UiKit.RING_W, lit = lit, alpha = alpha)
        }
    }

    private fun iconOf(s: CastStripModel.Slot) =
        if (s.kind == CastStripModel.Kind.COMMAND && PadMapModel.kitArt(s.key) != null) UiKit.tex(PadMapModel.kitArt(s.key)!!)
        else (s.icon ?: CastStripView.MACRO_QMARK.takeIf { s.kind == CastStripModel.Kind.MACRO })?.let { Icons.get(it) ?: UiKit.icon(it) }

    /** the lifted skill at the finger, a little bigger with a shadow; over the trash it shrinks ([CastBarArrange.liftScale]) so the can
     *  stays seen; faded where a drop changes nothing */
    private fun drawLifted(c: Canvas, lay: CastBarArrange.EditLay, target: Int, now: Long) {
        val s = CastStripModel.radialFaced(bar?.slots?.getOrNull(lifted)) ?: return
        val over = if (overTrashAt >= 0L) now - overTrashAt else null
        val side = lay.side * CastBarArrange.liftScale(over)
        liftedSide = side
        // over the can it also settles into the can's open mouth (above its body, under the lifted lid), the can whole under it
        val k = over?.let { (it.toFloat() / CastBarArrange.TRASH_SHRINK_MS).coerceIn(0f, 1f) } ?: 0f
        val t = lay.trash
        val mx = (t.l + t.r) / 2f; val my = (t.t + t.b) / 2f - 12f - 14f - side / 2f - 4f
        val x = fx + (mx - fx) * k; val y = fy + (my - fy) * k
        r0.set(x - side / 2f, y - side / 2f, x + side / 2f, y + side / 2f)
        val none = target == CastBarArrange.NOWHERE
        pFill.style = Paint.Style.FILL; pFill.color = Color.BLACK; pFill.alpha = 110
        c.drawRoundRect(r0.left + 6f, r0.top + 9f, r0.right + 6f, r0.bottom + 9f, 8f, 8f, pFill)
        drawSlot(c, r0, s, lit = true, alpha = if (none) 170 else 255)
    }

    private fun plus(c: Canvas, r: RectF) {
        val arm = minOf(r.width(), r.height()) * 0.2f
        val cx = r.centerX(); val cy = r.centerY()
        pLine.strokeWidth = arm * 0.5f; pLine.color = Color.BLACK; pLine.alpha = 150
        c.drawLine(cx - arm, cy, cx + arm, cy, pLine); c.drawLine(cx, cy - arm, cx, cy + arm, pLine)
        pLine.strokeWidth = arm * 0.3f; pLine.color = Theme.gold; pLine.alpha = 240
        c.drawLine(cx - arm, cy, cx + arm, cy, pLine); c.drawLine(cx, cy - arm, cx, cy + arm, pLine)
    }

    private fun outline(c: Canvas, r: RectF, colour: Int) {
        val sw = r.width() * CastStripView.OUTLINE_W
        pGlow.color = colour; pGlow.alpha = 255; pGlow.strokeWidth = sw
        c.drawRoundRect(r, 4f + sw / 2f, 4f + sw / 2f, pGlow)
    }

    private fun box(r: RectF) = CastStripModel.Box(r.left, r.top, r.right, r.bottom)
    private fun rect(b: CastStripModel.Box) = RectF(b.l, b.t, b.r, b.b)

    /** off-device renders: the slide at its end now (the clock as the tests run it) */
    fun settleForTest() { slideAt = SystemClock.uptimeMillis() - CastBarArrange.SLIDE_MS; invalidate() }
}

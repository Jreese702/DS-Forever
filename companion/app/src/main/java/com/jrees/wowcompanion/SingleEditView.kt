package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.jrees.wowcompanion.SingleLayout.Part
import com.jrees.wowcompanion.SingleLayout.Tab
import com.jrees.wowcompanion.SinglePlayLayout.Box
import kotlin.math.hypot

/**
 * SINGLE SCREEN MODE'S LAYOUT EDITOR OVER THE GAME (SingleEditModel's chrome; the host's full-screen top window "sedit"): every piece's
 * box - the one picked in Edit Home's gold with its four corner handles, the others dashed with their names; a piece not on the screen
 * now (no Party mode, no focused quest, the bar shut, the breath bar, the DS menu's stage, the Wings) drawn as a see-through stand-in
 * with a sample of its text at its size - and the editor's own panel: the two tabs ("Home layout" / "Combat layout", L / R), the picked
 * piece's numbers (x / y / w / h, its text px), the last word, the buttons' row and the controls' line. The panel stands in the middle of
 * the screen, above or below the picked piece's middle. Touch: a tap picks, a drag moves, a corner resizes, two fingers pinch.
 * All in 1920 x 1080 px (the view's own size scaled: [k]).
 */
class SingleEditView(ctx: Context) : View(ctx) {
    var model: SingleEditModel? = null
        set(v) { field = v; invalidate() }
    /** the real piece shows on the screen now (no stand-in drawn under its frame) */
    var live: (Part) -> Boolean = { false }
    /** the model's effects (a touch's) */
    var onFx: (List<SingleEditModel.Fx>) -> Unit = {}
    /** the vision (SingleVision, proposed; mockups only): pieces the editor will reach once built that are not [Part]s yet (the right cast
     *  cluster), drawn as dashed frames with their names */
    var extra: List<Pair<String, Box>> = emptyList()
    private val vision: Boolean get() = SingleVision.on
    private val panelH: Float get() = if (vision) PANEL_H + STEPS_H else PANEL_H

    private val k: Float get() = if (height > 0) height / SingleLayout.BASE_H.toFloat() else 1f
    private val kx: Float get() = if (width > 0) width / SingleLayout.BASE_W.toFloat() else 1f

    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dash = DashPathEffect(floatArrayOf(10f, 7f), 0f)
    private val rf = RectF()

    init { isClickable = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    // ---------------------------------------------------------------- the geometry (1920 x 1080)

    /** the panel's box: the middle of the screen, above the picked piece's middle when that is low, else below */
    fun panel(): RectF {
        val m = model
        val b = m?.let { box(it.sel) }
        val low = b == null || (b.t + b.b) / 2 > SingleLayout.BASE_H / 2
        val top = if (low) PANEL_TOP_HI else PANEL_TOP_LO
        return RectF(PANEL_L, top, SingleLayout.BASE_W - PANEL_L, top + panelH)
    }
    private fun tabBox(t: Tab, p: RectF): RectF {
        val w = 300f; val gap = 16f
        val l0 = p.centerX() - w - gap / 2f
        val l = if (t == Tab.HOME) l0 else l0 + w + gap
        return RectF(l, p.top + 14f, l + w, p.top + 62f)
    }
    /** the buttons' row (the vision: no Text - / Text +, the text steps above stand for them) */
    private val btns: List<SingleEditModel.Btn> get() = model?.btns ?: SingleEditModel.Btn.values().toList()
    private fun btnBox(i: Int, p: RectF): RectF {
        val n = btns.size
        val gap = 10f
        val w = (p.width() - 32f - gap * (n - 1)) / n
        val l = p.left + 16f + i * (w + gap)
        return RectF(l, p.bottom - 118f, l + w, p.bottom - 70f)
    }

    /** [p]'s box in this tab (1920 x 1080): its own / the rule's; the Wings: their two halves' union */
    fun box(p: Part): Box? {
        val m = model ?: return null
        if (p == Part.WINGS) { val (a, b) = SingleLayout.wingsPreview(m.tab, m.wings()); return a.union(b) }
        return m.boxOf(p)
    }

    // ---------------------------------------------------------------- drawing

    override fun onDraw(c: Canvas) {
        val m = model ?: return
        c.save(); c.scale(kx, k)
        for (p in m.parts) if (p != m.sel && !(vision && visionLabel(p) == null)) drawPiece(c, m, p, false)
        for ((name, b) in extra) drawExtra(c, name, b)
        drawPiece(c, m, m.sel, true)
        drawPanel(c, m)
        c.restore()
    }

    private fun rect(b: Box) = RectF(b.l.toFloat(), b.t.toFloat(), b.r.toFloat(), b.b.toFloat())

    private fun drawPiece(c: Canvas, m: SingleEditModel, p: Part, on: Boolean) {
        val boxes = if (p == Part.WINGS) SingleLayout.wingsPreview(m.tab, m.wings()).toList() else listOfNotNull(m.boxOf(p))
        if (boxes.isEmpty()) return
        val hidden = m.hidden(p)
        for (b in boxes) {
            val r = rect(b)
            val stand = p == Part.WINGS || !live(p) || hidden
            if (stand) {
                pFill.style = Paint.Style.FILL
                pFill.color = if (hidden) Color.argb(70, 120, 20, 20) else Color.argb(if (on) 110 else 70, 30, 26, 22)
                c.drawRoundRect(r, SingleType.R, SingleType.R, pFill)
                // a sample of its text at its size (the stand-in's), never on a hidden piece
                val px = m.textPx(p)
                if (!hidden && px != null && r.height() > px) {
                    val tp = UiKit.bodyPaint(px.toFloat(), Color.argb(220, 255, 255, 255))
                    c.save(); c.clipRect(r)
                    c.drawText(SAMPLE[p] ?: Tr.t(p.label), r.left + 14f, r.top + 14f + px, tp)
                    c.restore()
                }
            }
            pLine.pathEffect = if (on) null else dash
            pLine.strokeWidth = if (on) 5f else 2f
            pLine.color = when { on -> Theme.gold; hidden -> Color.rgb(220, 80, 70); else -> Color.argb(200, 235, 225, 205) }
            c.drawRoundRect(r, SingleType.R, SingleType.R, pLine)
            if (on) {
                pLine.strokeWidth = 12f; pLine.color = Color.argb(70, Color.red(Theme.gold), Color.green(Theme.gold), Color.blue(Theme.gold))
                c.drawRoundRect(RectF(r).apply { inset(-6f, -6f) }, SingleType.R + 6f, SingleType.R + 6f, pLine)
            }
        }
        // its name tag at the first box's top-left (inside when it would leave the screen)
        val b0 = boxes.first()
        val tag = Tr.t(if (vision) visionLabel(p) ?: p.label else p.label) + if (hidden) " - " + Tr.t("hidden") else ""
        val tp = UiKit.bodyPaint(SingleType.SMALL, if (on) Color.BLACK else Color.WHITE)
        val tw = tp.measureText(tag) + 16f
        val ty = if (b0.t >= 34) b0.t - 32f else b0.t + 4f
        val tx = minOf(b0.l.toFloat(), SingleLayout.BASE_W - tw - 4f).coerceAtLeast(4f)       // the tag whole on the screen
        pFill.style = Paint.Style.FILL; pFill.color = if (on) Theme.gold else Color.argb(190, 20, 18, 16)
        c.drawRoundRect(RectF(tx, ty, tx + tw, ty + 28f), 8f, 8f, pFill)
        c.drawText(tag, tx + 8f, ty + 21f, tp)
        if (on && p.boxed) for (h in handles(b0)) {
            pFill.color = Theme.gold; c.drawCircle(h.first, h.second, HANDLE_R, pFill)
            pLine.pathEffect = null; pLine.strokeWidth = 3f; pLine.color = Color.BLACK; c.drawCircle(h.first, h.second, HANDLE_R, pLine)
        }
    }

    /** the vision's names for the pieces it reshapes (null = gone in the vision: the cast button, the home row) */
    private fun visionLabel(p: Part): String? = when (p) {
        Part.CAST -> "Cast cluster (left)"
        Part.BTN_R -> "Swirl hub"
        Part.BTN_L, Part.ROW -> null
        else -> p.label
    }

    private fun drawExtra(c: Canvas, name: String, b: Box) {
        val r = rect(b)
        pLine.pathEffect = dash; pLine.strokeWidth = 2f; pLine.color = Color.argb(200, 235, 225, 205)
        c.drawRoundRect(r, SingleType.R, SingleType.R, pLine)
        val tp = UiKit.bodyPaint(SingleType.SMALL, Color.WHITE)
        val tw = tp.measureText(name) + 16f
        val ty = if (b.t >= 34) b.t - 32f else b.t + 4f
        val tx = minOf(b.l.toFloat(), SingleLayout.BASE_W - tw - 4f).coerceAtLeast(4f)
        pFill.style = Paint.Style.FILL; pFill.color = Color.argb(190, 20, 18, 16)
        c.drawRoundRect(RectF(tx, ty, tx + tw, ty + 28f), 8f, 8f, pFill)
        c.drawText(name, tx + 8f, ty + 21f, tp)
    }

    /** the vision's text control: "Text" and the three steps (SingleVision.TextStep), the picked piece's step lit; none for a piece
     *  with no text of its own */
    private fun drawSteps(c: Canvas, m: SingleEditModel, p: RectF) {
        val y = p.top + 160f
        val px = m.textPx(m.sel)
        val lp = UiKit.bodyPaint(SingleType.BODY, if (px == null) Theme.dim else Theme.text).apply { textAlign = Paint.Align.RIGHT }
        val steps = SingleVision.TextStep.values()
        val l0 = stepBox(0, p).left
        c.drawText(Tr.t("Text size"), l0 - 24f, y + 24f - (lp.ascent() + lp.descent()) / 2f, lp)
        val cur = px?.let { SingleVision.step(it.toFloat()) }
        for ((i, st) in steps.withIndex()) {
            val r = stepBox(i, p)
            val on = st == cur
            pFill.style = Paint.Style.FILL
            pFill.color = if (on) Theme.gold else Color.argb(SingleVision.Surface.PLATE.alpha, 60, 52, 40)
            c.drawRoundRect(r, SingleType.R, SingleType.R, pFill)
            if (!on) UiKit.glass(c, r, SingleVision.Surface.PLATE, edgeOnly = true)
            // each step's name written AT its own size: the step shows what it gives
            val tp = UiKit.bodyPaint(st.px, if (on) Color.BLACK else if (px == null) Theme.dim else Theme.text, shadow = !on)
                .apply { textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(st.label), r.centerX(), r.centerY() - (tp.ascent() + tp.descent()) / 2f, tp)
        }
        if (cur != null) {
            val sp = UiKit.bodyPaint(SingleType.SMALL, Theme.dim).apply { textAlign = Paint.Align.LEFT }
            c.drawText("L3 / R3", stepBox(steps.size - 1, p).right + 20f, y + 24f - (sp.ascent() + sp.descent()) / 2f, sp)
        }
    }

    /** the text step [i]'s chip in the panel [p] */
    private fun stepBox(i: Int, p: RectF): RectF {
        val n = SingleVision.TextStep.values().size
        val w = 180f; val gap = 12f
        val l0 = p.centerX() - (n * w + (n - 1) * gap) / 2f + 60f
        val y = p.top + 160f
        return RectF(l0 + i * (w + gap), y, l0 + i * (w + gap) + w, y + 48f)
    }

    private fun handles(b: Box) = listOf(b.l.toFloat() to b.t.toFloat(), b.r.toFloat() to b.t.toFloat(), b.r.toFloat() to b.b.toFloat(),
        b.l.toFloat() to b.b.toFloat())

    private fun drawPanel(c: Canvas, m: SingleEditModel) {
        val p = panel()
        if (vision) UiKit.glass(c, p, SingleVision.Surface.SHEET)          // the vision: the sheet level, the ink edge
        else {
            pFill.style = Paint.Style.FILL; pFill.color = Color.argb(225, 14, 12, 10)
            c.drawRoundRect(p, SingleType.R, SingleType.R, pFill)
            pLine.pathEffect = null; pLine.strokeWidth = 3f; pLine.color = Theme.bronze
            c.drawRoundRect(RectF(p).apply { inset(1.5f, 1.5f) }, SingleType.R, SingleType.R, pLine)
        }
        pLine.pathEffect = null
        if (vision) drawSteps(c, m, p)
        // the tabs, L / R either side
        for (t in Tab.values()) {
            val r = tabBox(t, p)
            val on = t == m.tab
            pFill.color = if (on) Theme.gold else Color.argb(160, 60, 52, 40)
            c.drawRoundRect(r, 10f, 10f, pFill)
            val tp = UiKit.titlePaint(SingleType.BODY, if (on) Color.BLACK else Theme.text, shadow = !on).apply { textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(t.label), r.centerX(), r.centerY() - (tp.ascent() + tp.descent()) / 2f, tp)
        }
        val left = tabBox(Tab.HOME, p); val right = tabBox(Tab.COMBAT, p)
        UiKit.pad(c, UiKit.shoulderGlyph(false), left.left - 34f, left.centerY(), 46f)
        UiKit.pad(c, UiKit.shoulderGlyph(true), right.right + 34f, right.centerY(), 46f)
        // the picked piece's numbers, the last word
        val ip = UiKit.bodyPaint(SingleType.BODY, Theme.text).apply { textAlign = Paint.Align.CENTER }
        c.drawText(m.info { Tr.t(it) }, p.centerX(), p.top + 104f, ip)
        val word = m.note ?: (if (m.lifted) "Lifted: the D-pad nudges it" else null)
        val wp = UiKit.bodyPaint(SingleType.SMALL, Theme.gold).apply { textAlign = Paint.Align.CENTER }
        val snapWord = Tr.t(if (m.snap) "Snap on" else "Snap off") + (if (m.changed) "   " + Tr.t("Not saved") else "")
        c.drawText(word?.let { Tr.t(it) + "   " } .orEmpty() + snapWord, p.centerX(), p.top + 140f, wp)
        // the buttons' row
        for ((i, b) in btns.withIndex()) {
            val r = btnBox(i, p)
            val cur = m.bar == i
            pFill.color = if (cur) Theme.gold else Color.argb(200, 46, 40, 32)
            c.drawRoundRect(r, 8f, 8f, pFill)
            pLine.strokeWidth = 2f; pLine.color = Theme.bronze; c.drawRoundRect(r, 8f, 8f, pLine)
            val bp = UiKit.bodyPaint(SingleType.SMALL, if (cur) Color.BLACK else Theme.text, shadow = !cur).apply { textAlign = Paint.Align.CENTER }
            val label = Tr.t(b.label)
            c.drawText(CastFx.fit(label, r.width() - 10f) { bp.measureText(it) }, r.centerX(), r.centerY() - (bp.ascent() + bp.descent()) / 2f, bp)
        }
        // the controls
        // the controls on two lines (split at the gap nearest the middle), each fitted to the panel
        val hp = UiKit.bodyPaint(if (vision) SingleType.SMALL else 17f, Theme.dim).apply { textAlign = Paint.Align.CENTER }
        val words = Tr.t(if (vision) CONTROLS_VISION else CONTROLS)
        val gaps = Regex("   ").findAll(words).map { it.range.first }.toList()
        val at = gaps.minByOrNull { kotlin.math.abs(it - words.length / 2) }
        val lines = if (at == null) listOf(words) else listOf(words.substring(0, at), words.substring(at).trim())
        for ((i, l) in lines.withIndex()) {
            if (vision) {        // the vision: one size, never shrunk to fit - a long line is cut
                c.drawText(CastFx.fit(l, p.width() - 32f) { hp.measureText(it) }, p.centerX(), p.bottom - 40f + i * 28f, hp)
                continue
            }
            hp.textSize = 17f
            while (hp.measureText(l) > p.width() - 32f && hp.textSize > 11f) hp.textSize -= 0.5f
            c.drawText(l, p.centerX(), p.bottom - 38f + i * 24f, hp)
        }
    }

    // ---------------------------------------------------------------- touch

    private enum class Drag { NONE, MOVE, CORNER, PINCH, PANEL }
    private var drag = Drag.NONE
    private var corner = 0
    private var lastX = 0f
    private var lastY = 0f
    private var accX = 0f
    private var accY = 0f
    private var pinchD = 0f
    private var downPanel: Any? = null

    private fun bx(e: MotionEvent, i: Int = 0) = e.getX(i) / kx
    private fun by(e: MotionEvent, i: Int = 0) = e.getY(i) / k

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val m = model ?: return true
        val x = bx(e); val y = by(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                accX = 0f; accY = 0f; lastX = x; lastY = y
                val p = panel()
                if (p.contains(x, y)) { drag = Drag.PANEL; downPanel = panelHit(p, x, y); return true }
                val sb = box(m.sel)
                val h = if (sb != null && m.sel.boxed) handles(sb).indexOfFirst { hypot(it.first - x, it.second - y) <= HANDLE_HIT } else -1
                if (h >= 0) { drag = Drag.CORNER; corner = h; return true }
                val hit = pick(m, x, y)
                if (hit != null) { if (hit != m.sel) { m.select(hit); onFx(listOf(SingleEditModel.Fx.Changed)) }; drag = Drag.MOVE }
                else drag = Drag.NONE
                invalidate()
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (e.pointerCount == 2 && drag != Drag.PANEL) {
                drag = Drag.PINCH; pinchD = hypot(bx(e, 0) - bx(e, 1), by(e, 0) - by(e, 1))
            }
            MotionEvent.ACTION_MOVE -> {
                when (drag) {
                    Drag.MOVE, Drag.CORNER -> {
                        accX += x - lastX; accY += y - lastY; lastX = x; lastY = y
                        val dx = accX.toInt(); val dy = accY.toInt()
                        if (dx != 0 || dy != 0) {
                            accX -= dx; accY -= dy
                            onFx(if (drag == Drag.MOVE) m.moveBy(dx, dy) else m.corner(corner, dx, dy))
                            invalidate()
                        }
                    }
                    Drag.PINCH -> if (e.pointerCount >= 2) {
                        val d = hypot(bx(e, 0) - bx(e, 1), by(e, 0) - by(e, 1))
                        if (pinchD > 1f && d > 1f && kotlin.math.abs(d / pinchD - 1f) > 0.01f) { onFx(m.scaleBy(d / pinchD)); pinchD = d; invalidate() }
                    }
                    else -> {}
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val up = e.actionMasked == MotionEvent.ACTION_UP
                when (drag) {
                    Drag.MOVE -> onFx(m.moveBy(0, 0, end = true))
                    Drag.CORNER -> onFx(m.corner(corner, 0, 0, end = true))
                    Drag.PINCH -> onFx(m.scaleBy(1f, end = true))
                    Drag.PANEL -> if (up) { val hit = panelHit(panel(), x, y); if (hit != null && hit == downPanel) onFx(panelPress(m, hit)) }
                    else -> {}
                }
                drag = Drag.NONE; downPanel = null
                invalidate()
            }
        }
        return true
    }

    /** the piece under ([x], [y]): the picked one first, else the smallest box there */
    private fun pick(m: SingleEditModel, x: Float, y: Float): Part? {
        fun inside(p: Part) = box(p)?.let { x >= it.l && x <= it.r && y >= it.t && y <= it.b } == true
        if (inside(m.sel)) return m.sel
        return m.parts.filter { inside(it) }.minByOrNull { box(it)?.area ?: Long.MAX_VALUE }
    }

    private fun panelHit(p: RectF, x: Float, y: Float): Any? {
        if (vision) for ((i, st) in SingleVision.TextStep.values().withIndex()) if (stepBox(i, p).contains(x, y)) return st
        for (t in Tab.values()) if (tabBox(t, p).contains(x, y)) return t
        for ((i, b) in btns.withIndex()) if (btnBox(i, p).contains(x, y)) return b
        return null
    }

    private fun panelPress(m: SingleEditModel, hit: Any): List<SingleEditModel.Fx> = when (hit) {
        is Tab -> m.tabTo(hit)
        is SingleEditModel.Btn -> m.press(hit)
        is SingleVision.TextStep -> m.textTo(hit)
        else -> emptyList()
    }

    companion object {
        const val PANEL_L = 440f
        const val PANEL_H = 300f
        const val PANEL_TOP_HI = 250f
        const val PANEL_TOP_LO = 560f
        /** the vision's text-steps row (the panel grows by it) */
        const val STEPS_H = 64f
        const val HANDLE_R = 12f
        const val HANDLE_HIT = 34f
        val CONTROLS: String get() = Glyphs.say("D-pad: pick   %s: lift   Left stick: move   Right stick: width / height   %s / %s: size   L3 / R3: text   %s: hide   %s: snap   %s: buttons   Start: save   %s: cancel", "a", "ltrigger", "rtrigger", "x", "y", "select", "b")
        /** the vision's controls (L3 / R3 step the text; no free size) */
        val CONTROLS_VISION: String get() = Glyphs.say("D-pad: pick   %s: lift   Left stick: move   Right stick: size   L3 / R3: text step   %s: hide   %s: snap   %s: buttons   Start: save   %s: cancel", "a", "x", "y", "select", "b")
        /** a stand-in's sample words (a piece not on the screen now) */
        val SAMPLE = mapOf(Part.CHAT to "[Guild] Mirelle: grats on 12!", Part.PARTY to "Brannoc 21", Part.QUEST to "Wax Candles: 3/8",
            Part.HINT to "Tap the game for the controller", Part.BREATH to "Breath  0:42", Part.MENU to "Spellbook")
    }
}

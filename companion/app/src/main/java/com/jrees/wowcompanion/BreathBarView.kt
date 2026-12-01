package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.View

/**
 * THE BREATH BAR (Hub hub81, [MirrorTimers]; the user on test 1545: "It should show below the cast and swing bar"): the game's mirror
 * timers - breath, fatigue, feign death - as bars right under the line they hang from, in the cast bar's own look ([CastView.drawMirrorBar]:
 * the same groove, fill art tinted blue / yellow-orange / grey, spark, pill and rim), the game's label on the left and the time left on the
 * right. Shown only while a timer runs; it slides in from behind its line and back out ([MirrorTimers.Slide]).
 *  - Home (the bottom screen): one full-page layer of Home's; [anchor] gives the cast and swing line's box as laid now (the fight strip
 *    across the top in a Top-screen fight, else the band's foot) - the bar a [GAP] under it.
 *  - single screen mode: the host's top-screen window "breath" right under our top cast bar ([singleBox]); its anchor is the window's top.
 * Draw only: no touch, nothing sent.
 */
class BreathBarView(context: Context, private val painter: CastView?) : View(context) {
    /** the line the bar hangs from, in this view's px (false = none laid: nothing drawn) */
    var anchor: (RectF) -> Boolean = { false }
    /**
     * fix/breath-bar (the user, 2026-12-01: "the breath bar clips out of combat instead of going where the cast bar should go"): true =
     * the box [anchor] gave IS the first bar's own place (Home's band at rest: the cast bar's line under the buttons), not a line to hang
     * under - the bar laid in it and faded in / out there (no slide from behind a line); more bars stack under it. Read after [anchor].
     */
    var inLine: () -> Boolean = { false }
    var clock: () -> Long = { SystemClock.uptimeMillis() }
    /** what to draw (the last current document) */
    var source: () -> MirrorTimers.State = { MirrorTimers.Live.state }
    /** px per frame px: Home's width / 1240 (the band's frame), a top-screen window's screen height / 1080 */
    var unit: () -> Float = { width / CastBarPlace.FRAME_W }
    /** the label's and the time's size x this (single screen mode: SingleLayout's breath bar text; 1 = the bar's own 0.66 x its height) */
    var textK: () -> Float = { 1f }
    /** false = never drawn here (Home in single screen mode: the top screen's window has it) */
    var enabledHere = true
        set(v) { if (field != v) { field = v; again(-1L) } }
    /** the view that paints this one (Home draws it itself over its own overlay): every redraw is asked of it; null = this view */
    var host: View? = null
    val slide = MirrorTimers.Slide()
    /** the timers last shown (kept through the slide out) */
    private var last: List<MirrorTimers.Timer> = emptyList()
    private val line = RectF()
    private val watcher: () -> Unit = { again(-1L) }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); MirrorTimers.Live.watch(watcher) }
    override fun onDetachedFromWindow() { MirrorTimers.Live.unwatch(watcher); super.onDetachedFromWindow() }

    /** a redraw asked of the painting view ([host], else this): -1 now, 0 the next frame, else in [ms] */
    private fun again(ms: Long) {
        val v = host ?: this
        when { ms < 0L -> v.invalidate(); ms == 0L -> v.postInvalidateOnAnimation(); else -> v.postInvalidateDelayed(ms) }
    }

    /** the timers to draw at [now] (none while switched off) */
    fun timersNow(now: Long): List<MirrorTimers.Timer> = if (!enabledHere) emptyList() else MirrorTimers.shown(source(), now)

    /** the bars as laid at the last frame (this view's px; empty = none drawn) */
    fun laid(): List<RectF> {
        val r = RectF()
        if (last.isEmpty() || slide.k <= 0f || !anchor(r)) return emptyList()
        return if (inLine()) stackIn(r, last.size, unit()) else stack(r, last.size, unit(), slide.k)
    }

    private val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val pFlat = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        if (width <= 0 || height <= 0) return
        val now = clock()
        val ts = timersNow(now)
        if (ts.isNotEmpty()) last = ts
        val moving = slide.step(ts.isNotEmpty(), now)
        val k = slide.k
        if (k <= 0f) { last = emptyList(); return }
        if (!anchor(line)) { if (moving) again(0L); return }
        val s = unit()
        val inside = inLine()
        val boxes = if (inside) stackIn(line, last.size, s) else stack(line, last.size, s, k)
        val a = MirrorTimers.ease(k)
        val save = c.save()
        // the slide comes out from behind the line: nothing of it above the line's foot (fix/breath-bar: laid IN the line, it fades there)
        if (!inside) c.clipRect(line.left - 4f * s, line.bottom, line.right + 4f * s, height.toFloat())
        for ((i, t) in last.withIndex()) {
            val r = boxes[i]
            val frac = MirrorTimers.frac(t, now)
            val warn = MirrorTimers.low(t, now)
            val label = MirrorTimers.label(t)
            val time = MirrorTimers.timeText(t, now)
            val tint = MirrorTimers.color(t.kind)
            val tk = textK() * (if (inside) LINE_TEXT_K else 1f)
            if (painter != null) painter.drawMirrorBar(c, r, frac, tint, label, time, a, warn, tk)
            else drawPlain(c, r, frac, tint, label, time, a, warn, tk)
        }
        c.restoreToCount(save)
        // the slide every frame; then the fill and the time ~5 a second
        if (moving) again(0L) else if (ts.isNotEmpty()) again(FRAME_MS) else if (k > 0f) again(0L)
    }

    /** no Cast view to paint with (tests, a view on its own): the same layout, flat colours */
    private fun drawPlain(c: Canvas, r: RectF, frac: Float, tint: Int, label: String, time: String, a: Float, warn: Boolean, tk: Float) {
        val ai = (a * 255f).toInt().coerceIn(0, 255)
        val rad = r.height() / 2f
        pFlat.color = Color.rgb(24, 20, 16); pFlat.alpha = (230 * a).toInt()
        c.drawRoundRect(r, rad, rad, pFlat)
        if (frac > 0f) {
            c.save(); c.clipRect(r.left, r.top, r.left + r.width() * frac, r.bottom)
            pFlat.color = tint; pFlat.alpha = ai
            c.drawRoundRect(r.left, r.top + 1f, r.right, r.bottom - 1f, rad, rad, pFlat)
            c.restore()
        }
        mirrorWords(c, r, label, time, ai, warn, pText, tk)
    }

    companion object {
        /** frame px (Home: of the band's 1240 frame; the top screen: of its 1080 lines): the gap under the line, a bar, between two */
        const val GAP = 6f
        const val BAR_H = 26f
        const val SEP = 4f
        /** single screen mode without our top cast bar's box: the bar's width and its top (1080-line px) */
        const val SINGLE_W = 300f
        const val SINGLE_Y = 760f
        const val FRAME_MS = 200L
        /** fix/breath-bar: laid in the band's cast line (a slimmer bar than its own 26) the words fill more of it: 0.86 of its height */
        const val LINE_TEXT_K = 1.3f

        /** [n] bars under [line] ([s] px a frame px), slid in to [k] (0 tucked behind the line .. 1 in place) */
        fun stack(line: RectF, n: Int, s: Float, k: Float): List<RectF> {
            val h = BAR_H * s
            val all = n * h + (n - 1).coerceAtLeast(0) * SEP * s + GAP * s
            val dy = -(1f - MirrorTimers.ease(k)) * all
            val top0 = line.bottom + GAP * s + dy
            return List(n) { i -> val t = top0 + i * (h + SEP * s); RectF(line.left, t, line.right, t + h) }
        }

        /** fix/breath-bar: [n] bars laid IN [line] (the first takes the line's own box, the rest stack under it) */
        fun stackIn(line: RectF, n: Int, s: Float): List<RectF> {
            val h = line.height()
            return List(n) { i -> val t = line.top + i * (h + SEP * s); RectF(line.left, t, line.right, t + h) }
        }

        /** the least margin kept from the screen's edges (1080-line px; SingleType.EDGE's own) */
        const val EDGE = 16f

        /**
         * single screen mode: the top-screen window's bounds (px of a [sw] x [sh] screen) for [n] bars right under our top cast bar - its
         * own left, right and width, in a fight and out of one alike (the document's `cb` is the bar's one spot). fix/breath-bar (the
         * user, 2026-12-01: "the breath bar clips out of combat"): never past the screen's edges - no room under the bar (it stands low)
         * puts the bars right over it instead, and the box is kept [EDGE] inside the screen's sides
         */
        fun singleBox(cb: MirrorTimers.Cb?, sw: Int, sh: Int, n: Int): Rect {
            val u = sh / 1080f
            val h = (n * BAR_H + (n - 1).coerceAtLeast(0) * SEP) * u
            val e = EDGE * u
            if (cb == null) {
                val w = SINGLE_W * u
                val l = (sw - w) / 2f; val t = SINGLE_Y * u
                return Rect(l.toInt(), t.toInt(), (l + w).toInt(), (t + h).toInt())
            }
            val kx = sw.toFloat() / cb.sw; val ky = sh.toFloat() / cb.sh
            var l = cb.x * kx; var r = (cb.x + cb.w) * kx
            val w = (r - l).coerceAtMost(sw - 2f * e)
            if (l < e) { l = e; r = l + w }
            if (r > sw - e) { r = sw - e; l = r - w }
            var t = (cb.y + cb.h) * ky + GAP * u
            if (t + h > sh - e) t = cb.y * ky - GAP * u - h                 // no room under it: right over it
            t = t.coerceIn(e, (sh - e - h).coerceAtLeast(e))
            return Rect(l.toInt(), t.toInt(), r.toInt(), (t + h).toInt())
        }

        /** the label on the left, the time on the right (white, the game's shadow; the time light red under 25 %) */
        fun mirrorWords(c: Canvas, r: RectF, label: String, time: String, alpha: Int, warn: Boolean, p: Paint, textK: Float = 1f) {
            val h = r.height()
            p.typeface = UiKit.bodyPaint(20f, Color.WHITE).typeface
            p.textSize = h * 0.66f * textK
            p.setShadowLayer(h * 0.08f, h * 0.05f, h * 0.05f, Color.BLACK)
            val pad = h * 0.6f
            val cy = r.centerY() - (p.ascent() + p.descent()) / 2f
            p.textAlign = Paint.Align.RIGHT
            p.color = if (warn) Color.rgb(255, 150, 140) else Color.WHITE; p.alpha = alpha
            val tw = p.measureText(time)
            c.drawText(time, r.right - pad, cy, p)
            p.textAlign = Paint.Align.LEFT
            p.color = Color.WHITE; p.alpha = alpha
            val room = r.width() - 3f * pad - tw
            val text = if (room <= 0f) "" else CastFx.fit(label, room) { p.measureText(it) }
            if (text.isNotEmpty()) c.drawText(text, r.left + pad, cy, p)
        }
    }
}

/**
 * THE 25 % FLASH (Hub hub81; the user on test 1545: "flash the bottom screen red when below 25%"): while breath or fatigue is under
 * [MirrorTimers.LOW] the screen's four edges pulse red - single screen mode's DS menu's own in-fight flash ([SingleMenuView.paintEdges],
 * [SingleMenu.edgeAlpha]'s beat) - until the value is back over 25 % or the timer ends. The bottom screen: one full-size layer over the
 * rooms and the bar; single screen mode: the host's full-screen top window "breathEdge". Draw only, no touch.
 */
class BreathEdgeView(context: Context) : View(context) {
    var clock: () -> Long = { SystemClock.uptimeMillis() }
    /** the pulse's clock (the shots hold it at the beat's height) */
    var pulse: () -> Long = { SystemClock.uptimeMillis() }
    var source: () -> MirrorTimers.State = { MirrorTimers.Live.state }
    /** false = never drawn here (the bottom screen's layer in single screen mode) */
    var enabledHere = true
        set(v) { if (field != v) { field = v; invalidate() } }
    private val pEdge = Paint()
    private val watcher: () -> Unit = { invalidate() }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); MirrorTimers.Live.watch(watcher) }
    override fun onDetachedFromWindow() { MirrorTimers.Live.unwatch(watcher); super.onDetachedFromWindow() }

    /** the edges flash at [now]: a timer shown, breath or fatigue under 25 % */
    fun flashing(now: Long): Boolean {
        if (!enabledHere) return false
        val s = source()
        if (MirrorTimers.shown(s, now).isEmpty()) return false
        return MirrorTimers.anyLow(s, now)
    }

    override fun onDraw(c: Canvas) {
        if (width <= 0 || height <= 0) return
        val now = clock()
        if (flashing(now)) {
            SingleMenuView.paintEdges(c, width.toFloat(), height.toFloat(), SingleMenu.edgeAlpha(pulse()), pEdge)
            postInvalidateDelayed(33L)
        } else if (enabledHere && MirrorTimers.shown(source(), now).isNotEmpty()) {
            postInvalidateDelayed(250L)                                  // a timer runs: looked at again (the value crosses 25 % by itself)
        }
    }
}

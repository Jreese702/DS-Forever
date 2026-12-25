package com.jrees.wowcompanion

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * THE ITEM TOOLTIP'S HEIGHT CAP (feat/tooltip-scroll; the user, 2026-12-08: "I think that there should be a limit on Item tooltip size,
 * where the right stick needs to take over to scroll the whole thing"). One cap for every item tooltip on the bottom screen ([MAX_H]):
 * a taller tooltip shows [MAX_H] of itself, clipped, with the tooltip's ground fading in at the cut edge(s) and the right stick's
 * up / down glyph and a thin scroll thumb at its right edge ([marks]); the right stick scrolls it smoothly, the speed by how far the
 * stick is pushed ([stick]); a finger drag on it scrolls it too; a new item starts at its top ([TipScroll]).
 *
 * WHY 600 px: the bottom screen's rooms are 1240 x 1007; under the window's head (about 112 px) and over its strip (about 100 px) a
 * list has about 790 px. 600 px leaves at least a quarter of that band (two rows of 96 px tiles, or three vendor rows) uncovered
 * beside / under the tooltip, and still holds about 16 of the game's tooltip lines, so every ordinary weapon or armour tooltip (8-14
 * lines) shows whole; only the long ones (set pieces with their set list and bonuses, items with a long "Use:" text, recipes with the
 * made item's tooltip inside) scroll. Pure: no Canvas or View except [marks].
 */
object TipCap {
    /** the most of an item tooltip shown at once, px (the bottom screen's own px) */
    const val MAX_H = 600f
    /** the ground fading in over this much at a cut edge */
    const val FADE_H = 56f
    /** the right stick: dead-zone, and px a second at full deflection (BagsCursor's, 2026-10-22, now shared) */
    const val DEADZONE = 0.25f
    const val SPEED = 1200f

    /** the window an item tooltip [contentH] tall gets in a room [room] tall: itself when it fits, else the cap (or the room, if less) */
    fun window(contentH: Float, room: Float): Float = min(contentH, min(MAX_H, max(0f, room)))

    /**
     * Two columns side by side (an item and the worn pieces) share one scroll [px]: a column that scrolls [own] px by itself is lifted
     * only that far, so one that fits stands still beside the other (issue 759: "scrolling should not move quest item out of view of
     * comparison").
     */
    fun lift(px: Float, own: Float): Float = min(max(0f, px), max(0f, own))

    /** how far a tooltip [contentH] tall scrolls in a room [room] tall (0 = it fits whole) */
    fun over(contentH: Float, room: Float): Float = max(0f, contentH - window(contentH, room))

    /** the top of a [winH] window that wants to stand at [rowY], kept inside [top]..[bottom] */
    fun top(rowY: Float, winH: Float, top: Float, bottom: Float): Float = max(top, min(rowY, bottom - winH))

    /**
     * THE RIGHT STICK SCROLLS IT: past [DEADZONE] the vertical deflection [y] (down +, evdev's) moves [px] smoothly, in proportion,
     * [SPEED] px a second at full; [dtMs] since the last step; clamped to 0..[max]. A tooltip that fits ([max] 0) never scrolls.
     */
    fun stick(px: Float, max: Float, y: Float, dtMs: Long): Float {
        if (max <= 0f) return 0f
        val a = abs(y)
        if (a <= DEADZONE) return px.coerceIn(0f, max)
        val k = (min(1f, a) - DEADZONE) / (1f - DEADZONE) * sign(y)
        return (px + k * SPEED * dtMs / 1000f).coerceIn(0f, max)
    }

    /** a finger dragged from [downY] to [y], the scroll was [from] when it came down: dragging up reads further down */
    fun drag(from: Float, downY: Float, y: Float, max: Float): Float = (from + (downY - y)).coerceIn(0f, max(0f, max))

    /** the scroll thumb's top and bottom on a track [trackTop]..[trackBottom], for a window [winH] over [winH] + [max] at [px] */
    fun thumb(trackTop: Float, trackBottom: Float, winH: Float, max: Float, px: Float): Pair<Float, Float> {
        val track = trackBottom - trackTop
        if (max <= 0f || winH <= 0f || track <= 0f) return trackTop to trackBottom
        val len = (track * winH / (winH + max)).coerceIn(min(track, 28f), track)
        val t = trackTop + (track - len) * (px / max).coerceIn(0f, 1f)
        return t to t + len
    }

    private val pFade = Paint()
    private val pThumb = Paint(Paint.ANTI_ALIAS_FLAG)

    /**
     * THE CUT EDGES of a tooltip column [left]..[right] whose window is [top]..[bottom], scrolled [px] of [max]: [fades], then the
     * [indicator] at its right edge. Draw it over the clipped tooltip, inside the same clip.
     */
    fun marks(c: Canvas, left: Float, top: Float, right: Float, bottom: Float, px: Float, max: Float, alpha: Int) {
        fades(c, left, top, right, bottom, px, max, alpha)
        indicator(c, right, top, bottom, px, max, alpha)
    }

    /** the tooltip's own ground fading in over [FADE_H] at the foot while there is more below, and at the top once scrolled */
    fun fades(c: Canvas, left: Float, top: Float, right: Float, bottom: Float, px: Float, max: Float, alpha: Int) {
        if (alpha <= 0 || max <= 0f) return
        val solid = Color.argb(alpha * 250 / 255, 6, 6, 10)
        val clear = Color.argb(0, 6, 6, 10)
        val l = left + 4f; val r = right - 4f
        if (px > 0.5f) {
            pFade.shader = LinearGradient(0f, top, 0f, top + FADE_H, solid, clear, Shader.TileMode.CLAMP)
            c.drawRect(l, top, r, top + FADE_H, pFade)
        }
        if (px < max - 0.5f) {
            pFade.shader = LinearGradient(0f, bottom - FADE_H, 0f, bottom, clear, solid, Shader.TileMode.CLAMP)
            c.drawRect(l, bottom - FADE_H, r, bottom, pFade)
        }
        pFade.shader = null
    }

    /**
     * the right stick's up / down glyph by the window's right edge [right], on the faded edge that has more (the foot; the top once
     * the end is reached), and a thin gold thumb down that edge (where in the whole tooltip the window is)
     */
    fun indicator(c: Canvas, right: Float, top: Float, bottom: Float, px: Float, max: Float, alpha: Int, glyph: String = GLYPH) {
        if (alpha <= 0 || max <= 0f) return
        val r = right                                   // the thumb inside the border, clear of a two-sided line's right words
        val atFoot = px < max - 0.5f
        val t0 = if (atFoot) top + 14f else top + 62f
        val t1 = if (atFoot) bottom - 62f else bottom - 14f
        val (h0, h1) = thumb(t0, t1, bottom - top, max, px)
        pThumb.style = Paint.Style.FILL
        pThumb.color = Color.argb(alpha * 70 / 255, 200, 200, 200)
        c.drawRoundRect(r - 8.5f, t0, r - 5.5f, t1, 1.5f, 1.5f, pThumb)
        pThumb.color = Color.argb(alpha * 220 / 255, 255, 209, 0)
        c.drawRoundRect(r - 9.5f, h0, r - 4.5f, h1, 2.5f, 2.5f, pThumb)
        UiKit.pad(c, glyph, r - 32f, if (atFoot) bottom - 28f else top + 28f, 44f, alpha)
    }

    /** the right stick pushed up or down (the game's two glyphs drawn as one, as the Map room's zoom) */
    const val GLYPH = "gen_rstickupdown"
    /** the left one: X is held to compare, by the thumb the right stick needs (issue 759) */
    const val GLYPH_LEFT = "gen_lstickupdown"
}

/**
 * ONE VIEW'S TOOLTIP SCROLL ([TipCap]): how far the tooltip shown now is scrolled, in px. [frame] each frame the tooltip is drawn
 * (its key, how far it can scroll, its window on the screen): a new key starts at the top; while it overflows the right stick is
 * READ (PadInput, the one shared reader: read only, nothing is sent to the game) and scrolls it smoothly by its deflection, and a
 * finger that lands on its window drags it ([down] / [move] / [up]: the window's touch, nothing under it is pressed). The stick
 * is read only while an overflowing tooltip was drawn in the last [IDLE_MS]; a frame with nothing to scroll lets it go.
 * [hold] = while it reads the stick, the camera is held ([TipHold]: a room's tooltip; an NPC window's own add-on holds it already).
 * [view] null = no stick (the tests); [clock] = uptime ms.
 */
class TipScroll(private val view: View?, private val hold: Boolean = true, private val clock: () -> Long = { SystemClock.uptimeMillis() }) {
    /** the scroll now, px from the tooltip's top */
    var px = 0f
        private set
    /** how far the tooltip shown now can scroll (0 = it fits) */
    var max = 0f
        private set
    private var key: Any? = null
    // the window a finger may take this frame (wOn false = none); plain floats, so the touch logic is testable off-device
    private var wOn = false
    private var wl = 0f; private var wt = 0f; private var wr = 0f; private var wb = 0f
    private var downY = 0f
    private var from = 0f
    /** a finger is on the tooltip (from its down to its up) */
    var held = false
        private set

    // the right stick (evdev's y: down +), read only while it matters
    private var stickY = 0f
    private var stickAt = 0L
    private var reader: PadInput? = null
    private var seenAt = 0L
    private val idle = Runnable { checkIdle() }

    /** the left stick scrolls too: X is held to compare (the add-on keeps the character standing meanwhile, Interact i208) */
    var leftToo = false
        set(on) { if (field && !on) leftY = 0f; field = on }
    private var leftY = 0f
    private fun pushed(): Float = if (leftToo && abs(leftY) > abs(stickY)) leftY else stickY

    /** the left stick's deflection (kept only while [leftToo]) */
    fun leftInput(y: Float) { if (leftToo) { leftY = y; stickAt = clock() } }

    /** the D-pad's steps while X is held: [by] px at once, never past an end */
    fun nudge(by: Float) { px = (px + by).coerceIn(0f, max) }

    /** the stick's deflection, for a host that reads the stick itself (tests; Bags keeps its own reader) */
    fun stickInput(y: Float) { stickY = y; stickAt = clock() }

    /**
     * This frame tooltip [k] is drawn able to scroll [over] px, in [window] (null: not on screen this frame). [touch] = its window
     * takes a finger even when it fits (Interact's vendor, issue 233). Returns the px to draw it scrolled by.
     */
    fun frame(k: Any?, over: Float, window: RectF?, touch: Boolean = false): Float =
        if (window == null) frame(k, over, 0f, 0f, 0f, 0f, touch, shown = false)
        else frame(k, over, window.left, window.top, window.right, window.bottom, touch)

    /** [frame] with the window as [left]..[right] x [top]..[bottom]; [shown] false = not on screen this frame */
    fun frame(k: Any?, over: Float, left: Float, top: Float, right: Float, bottom: Float, touch: Boolean = false,
              shown: Boolean = true): Float {
        if (k != key) { key = k; px = 0f; held = false }
        max = max(0f, over)
        px = px.coerceIn(0f, max)
        wOn = shown && (max > 0f || touch) && right > left && bottom > top
        wl = left; wt = top; wr = right; wb = bottom
        if (max > 0f) {
            seenAt = clock()
            stickOn(true)
            val y = pushed()
            if (abs(y) > TipCap.DEADZONE) {
                val now = clock()
                px = TipCap.stick(px, max, y, (now - stickAt).coerceIn(0L, 50L))
                stickAt = now
                view?.postInvalidateOnAnimation()           // a stick held still sends nothing: each frame steps on
            }
        }
        return px
    }

    /** a new frame: no window takes a touch until a tooltip is drawn again (the stick stays until [IDLE_MS] without one) */
    fun clear() { wOn = false }

    /** nothing shown this frame: no window takes a touch; the stick is let go */
    fun none() { wOn = false; max = 0f; held = false; stickOn(false) }

    /** a finger came down at ([x], [y]): true = on the tooltip's window (the tooltip's touch) */
    fun down(x: Float, y: Float): Boolean {
        held = wOn && x >= wl && x <= wr && y >= wt && y <= wb
        if (held) { downY = y; from = px }
        return held
    }

    /** the finger moved to [y]: true while it is the tooltip's */
    fun move(y: Float): Boolean {
        if (!held) return false
        px = TipCap.drag(from, downY, y, max)
        return true
    }

    /** the finger left: true when it was the tooltip's */
    fun up(): Boolean { val h = held; held = false; return h }

    /** a host's touch, first: true = the tooltip's (the host redraws and takes nothing else from it) */
    fun touch(e: android.view.MotionEvent): Boolean = when (e.actionMasked) {
        android.view.MotionEvent.ACTION_DOWN -> down(e.x, e.y)
        android.view.MotionEvent.ACTION_MOVE -> move(e.y)
        android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> up()
        else -> held
    }

    private fun stickOn(on: Boolean) {
        val v = view ?: return
        if (on && reader == null) {
            reader = PadInput(onPad = { _, _, _, _ -> }, onStatus = { _, _ -> },
                onStickVector = { st, _, y ->
                    if (st == 1) { stickY = y; stickAt = clock(); v.invalidate() } else if (st == 0 && leftToo) { leftInput(y); v.invalidate() } }).also { it.start() }
            v.removeCallbacks(idle); v.postDelayed(idle, IDLE_MS)
            if (hold) TipHold.want(this, true)
        } else if (!on && reader != null) {
            val r = reader; reader = null; r?.stop(); stickY = 0f; leftY = 0f
            v.removeCallbacks(idle)
            if (hold) TipHold.want(this, false)
        }
    }

    private fun checkIdle() {
        val v = view ?: return
        if (reader == null) return
        if (!v.isAttachedToWindow || clock() - seenAt >= IDLE_MS) stickOn(false)
        else v.postDelayed(idle, IDLE_MS)
    }

    init {
        view?.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) { stickOn(false) }
        })
    }

    companion object {
        /** the stick is let go this long after the last overflowing frame */
        const val IDLE_MS = 400L
    }
}

/**
 * THE CAMERA HELD WHILE A TOOLTIP SCROLLS (feat/tooltip-scroll; the user's pick, 2026-12-08: "contextual, hold the camera if the tooltip
 * calls for it"). In the rooms (Bags, Character, Chat, Quests, the pin picker, the loot rolls) the right stick is the game's camera; while
 * one of them shows a tooltip cut at the cap, the stick scrolls it and the camera must not turn. Each such reader says so here ([want],
 * by its own owner); the host tells the add-on (Book b107's fourth-page code 39, then 1 / 0: Interact i190's stick catch keeps only the
 * right stick, as an NPC window does) when the first asks and the last lets go, and renews the "1" every [RENEW_MS] (the add-on lets go
 * by itself 10 s after the last one). Main thread.
 */
object TipHold {
    private val owners = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
    private val listeners = ArrayList<() -> Unit>()
    /** some reader holds the camera now */
    val wanted: Boolean get() = owners.isNotEmpty()

    fun want(owner: Any, on: Boolean) {
        val was = wanted
        if (on) owners.add(owner) else owners.remove(owner)
        if (wanted != was) for (l in listeners.toList()) l()
    }

    /** [l] runs when [wanted] changes; returns its removal (HostEnds) */
    fun onChange(l: () -> Unit): () -> Unit { listeners.add(l); return { listeners.remove(l) } }

    /** the add-on's lease is 10 s: said again this often while held */
    const val RENEW_MS = 4_000L
    /** a send the guard refused (another batch just went): tried again this soon */
    const val RETRY_MS = 300L
}

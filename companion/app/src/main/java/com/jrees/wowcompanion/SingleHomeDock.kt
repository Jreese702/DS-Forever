package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.jrees.wowcompanion.SinglePlayLayout.Box

/**
 * THE HOME ROW'S TOP-SCREEN REPLACEMENT, PROPOSED (docs/SINGLE_SCREEN_VISION.md; the user, 2026-11-30: "the home row bar, it just doesn't
 * make sense nor look good in single screen mode"): the bottom screen's Strip (an opaque 1240 px panel band with its XP track, drawn at
 * 0.7) gives way to a piece born from the swirl corner button. Three [Style]s for the user to pick from, each with the same ROUND room
 * pictures (the bar's own ricon art on a glass disc with the ink edge - no squares) and the XP track as a ring round the swirl:
 *
 *  - [Style.HUB]  the swirl alone, its XP ring; the DS menu's row rises out of it on a tap / Down (no resting row at all)
 *  - [Style.DOCK] a slim glass dock growing left out of the swirl along the bottom edge, out of fights
 *  - [Style.ARC]  the rooms on a quarter arc round the swirl, out of fights
 *
 * Mockups only (SingleVisionShotsTest): drawn at screen px on a full-screen layer; nothing wires it into the host yet. [places] is pure.
 */
class SingleHomeDock(ctx: Context) : View(ctx) {
    enum class Style { HUB, DOCK, ARC }

    var style = Style.HUB
        set(v) { field = v; invalidate() }
    /** the swirl button's box (screen px) */
    var swirl = Box(1816, 976, 1904, 1064)
    var rooms: List<Room> = emptyList()
    /** the XP track's fill (0..1) */
    var xp = 0.62f
    /** the room under the cursor (lit), null = none */
    var lit: Room? = null
    /** the open fraction (0 = folded into the swirl, 1 = out): a dock / an arc grows out of the swirl on it */
    var open = 1f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    var drawRoom: ((Canvas, Room, Float, Float, Float) -> Unit)? = null
    var drawSwirl: ((Canvas, Float, Float, Float) -> Boolean)? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onDraw(c: Canvas) {
        val ps = places(style, swirl, rooms.size)
        if (style == Style.DOCK && rooms.isNotEmpty() && open > 0f) {
            val all = ps.fold(swirl) { a, b -> a.union(b) }
            val pad = SingleType.GAP
            val l = swirl.l + ((all.l - pad) - swirl.l) * open
            r.set(l, swirl.t.toFloat(), swirl.r.toFloat(), swirl.b.toFloat())
            UiKit.glass(c, r)
            // the XP track: a hairline along the dock's top inside edge
            p.style = Paint.Style.FILL
            p.color = Color.argb(120, 0, 0, 0)
            val y = r.top + 6f
            c.drawRoundRect(RectF(r.left + 14f, y, r.right - 14f - swirl.w, y + 4f), 2f, 2f, p)
            p.color = Theme.gold
            c.drawRoundRect(RectF(r.left + 14f, y, r.left + 14f + (r.width() - 28f - swirl.w) * xp, y + 4f), 2f, 2f, p)
        }
        val ox = (swirl.l + swirl.r) / 2f; val oy = (swirl.t + swirl.b) / 2f
        for ((i, b) in ps.withIndex()) {
            // each grows out of the swirl, a stagger apart (the open's own curve on each)
            val k = ((open * (ps.size + 2) - i) / 3f).coerceIn(0f, 1f)
            if (k <= 0f) continue
            val cx = ox + ((b.l + b.r) / 2f - ox) * k
            val cy = oy + ((b.t + b.b) / 2f - oy) * k
            val d = b.w * (0.6f + 0.4f * k)
            disc(c, rooms[i], cx, cy, d, k, rooms[i] == lit)
        }
        swirlAt(c, ox, oy, swirl.w.toFloat())
    }

    private fun disc(c: Canvas, room: Room, cx: Float, cy: Float, d: Float, a: Float, on: Boolean) {
        val save = c.saveLayerAlpha(cx - d, cy - d, cx + d, cy + d, (255 * a).toInt())
        r.set(cx - d / 2f, cy - d / 2f, cx + d / 2f, cy + d / 2f)
        p.style = Paint.Style.FILL
        p.color = Color.argb(SingleVision.Surface.PLATE.alpha + 40, SingleVision.TINT_R, SingleVision.TINT_G, SingleVision.TINT_B)
        c.drawOval(r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = SingleVision.INK_W; p.color = Color.argb(SingleVision.INK_ALPHA, 0, 0, 0)
        c.drawOval(r, p)
        p.strokeWidth = if (on) 3f else SingleVision.LINE_W
        p.color = Theme.gold; p.alpha = if (on) 255 else SingleVision.LINE_ALPHA + 40
        c.drawCircle(cx, cy, d / 2f - SingleVision.INK_W - 1f, p)
        drawRoom?.invoke(c, room, cx, cy, d * 0.66f)
        c.restoreToCount(save)
    }

    private fun swirlAt(c: Canvas, cx: Float, cy: Float, d: Float) {
        // the XP ring round the swirl: a dark track, the gold fill from the top clockwise
        val rr = d / 2f + 5f
        r.set(cx - rr, cy - rr, cx + rr, cy + rr)
        p.style = Paint.Style.STROKE; p.strokeWidth = 6f; p.strokeCap = Paint.Cap.ROUND
        p.color = Color.argb(150, 0, 0, 0); c.drawArc(r, 0f, 360f, false, p)
        if (style != Style.DOCK) { p.color = Theme.gold; c.drawArc(r, -90f, 360f * xp, false, p) }
        p.strokeCap = Paint.Cap.BUTT
        if (drawSwirl?.invoke(c, cx, cy, d) != true) {
            p.style = Paint.Style.FILL; p.color = Color.argb(230, 10, 8, 6); c.drawCircle(cx, cy, d * 0.42f, p)
        }
    }

    companion object {
        /** a room disc's size and the step between neighbours in the dock (px at the 1080-line scale) */
        const val ICON = 64
        const val PITCH = 76
        /** the arc's radius round the swirl's middle */
        const val ARC_R = 460

        /** where each of [n] rooms stands for [style] round the swirl [s] (screen px; HUB: none) */
        fun places(style: Style, s: Box, n: Int): List<Box> {
            val cx = (s.l + s.r) / 2; val cy = (s.t + s.b) / 2
            fun at(x: Int, y: Int) = Box(x - ICON / 2, y - ICON / 2, x + ICON / 2, y + ICON / 2)
            return when (style) {
                Style.HUB -> emptyList()
                // right to left out of the swirl, the nearest first
                Style.DOCK -> (0 until n).map { i -> at(s.l - SingleType.GAP - ICON / 2 - i * PITCH, cy) }
                // a quarter round the swirl from its left (180 deg) to straight up (270 deg)
                Style.ARC -> (0 until n).map { i ->
                    val a = Math.toRadians(180.0 + 90.0 * (if (n > 1) i / (n - 1.0) else 0.5))
                    at(cx + Math.round(ARC_R * Math.cos(a)).toInt(), cy + Math.round(ARC_R * Math.sin(a)).toInt())
                }
            }
        }
    }
}

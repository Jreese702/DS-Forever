package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.jrees.wowcompanion.SinglePlayLayout.Box

/**
 * THE SWIRL HUB, THE HOME ROW'S TOP-SCREEN REPLACEMENT (docs/SINGLE_SCREEN_VISION.md; the user, 2026-11-30: "the home row bar, it just
 * doesn't make sense nor look good in single screen mode"; his pick 2026-12-01: the swirl hub, at the BOTTOM CENTRE): the bottom screen's
 * Strip (an opaque 1240 px panel band with its XP track) gives way to one round button - the bar's own swirl ([drawSwirl]: Strip's disc,
 * its red with B in a fight's menu) on a dark ground, the XP track as a thin gold ring round it. A tap or D-pad Down opens the ring of the
 * home shortcuts: the DS menu's row rising out of this button (SingleMenu.riseFrom, the button's box as the dock). The slim dock and the
 * corner arc (the first sheet's options 2 and 3) are dropped.
 *
 * The live button is SingleDocks.CornerButton (drawn by [draw]); this view draws it on a full-screen layer for the shots.
 */
class SingleHomeDock(ctx: Context) : View(ctx) {
    /** the swirl button's box (screen px) */
    var swirl = SingleVision.SWIRL_BOX
        set(v) { field = v; invalidate() }
    /** the XP track's fill (0..1) */
    var xp = 0.62f
    /** the button's alpha (it never fades behind the menu: it becomes the menu's hub; the mockups' frames only) */
    var a = 1f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    var drawSwirl: ((Canvas, Float, Float, Float) -> Boolean)? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onDraw(c: Canvas) {
        val save = if (a < 1f) c.saveLayerAlpha(null, (255 * a).toInt()) else -1
        draw(c, p, r, (swirl.l + swirl.r) / 2f, (swirl.t + swirl.b) / 2f, swirl.w.toFloat(), xp, drawSwirl)
        if (save >= 0) c.restoreToCount(save)
    }

    companion object {
    /** the hub at ([cx], [cy]), [d] across: its SHEET ground, the XP ring ([xp] 0..1), the ink edge, the swirl ([art]: Strip's disc - red
     *  with B while the DS menu shows in a fight, SingleMenu.swirlRed). SingleDocks.CornerButton draws the live one with this */
    fun draw(c: Canvas, p: Paint, r: RectF, cx: Float, cy: Float, d: Float, xp: Float, art: ((Canvas, Float, Float, Float) -> Boolean)?) {
        // the ground: a dark disc with the ink edge (the glass's own tint at the sheet level), the XP ring on its rim
        p.style = Paint.Style.FILL
        p.color = Color.argb(SingleVision.Surface.SHEET.alpha, SingleVision.TINT_R, SingleVision.TINT_G, SingleVision.TINT_B)
        c.drawCircle(cx, cy, d / 2f, p)
        val rr = d / 2f - 4f
        r.set(cx - rr, cy - rr, cx + rr, cy + rr)
        p.style = Paint.Style.STROKE; p.strokeWidth = 6f; p.strokeCap = Paint.Cap.ROUND
        p.color = Color.argb(150, 0, 0, 0); c.drawArc(r, 0f, 360f, false, p)
        p.color = Theme.gold; c.drawArc(r, -90f, 360f * xp.coerceIn(0f, 1f), false, p)
        p.strokeCap = Paint.Cap.BUTT
        p.strokeWidth = SingleVision.INK_W; p.color = Color.argb(SingleVision.INK_ALPHA, 0, 0, 0)
        c.drawCircle(cx, cy, d / 2f - SingleVision.INK_W / 2f, p)
        if (art?.invoke(c, cx, cy, d - 16f) != true) {
            p.style = Paint.Style.FILL; p.color = Color.argb(230, 10, 8, 6); c.drawCircle(cx, cy, d * 0.40f, p)
        }
    }
    }
}

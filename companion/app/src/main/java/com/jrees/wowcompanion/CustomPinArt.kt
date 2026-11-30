package com.jrees.wowcompanion

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * THE CUSTOM PIN'S PICTURE ([CustomPin]): a gold map pin, drawn (no kit art: the game's own waypoint pin, map_waypoint, stays the
 * game's, so the app's pin never reads as one the game holds). A round head over a point, gold with a darker gold lower edge, a dark
 * outline, a dark eye; its point stands on the spot. Home's small and full map, the Map room and the tracker card draw it.
 */
object CustomPinArt {
    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val oval = RectF()

    /** the pin [h] px tall with its point at ([x], [y]); [glow] = the focus's soft gold light under it */
    fun draw(c: Canvas, x: Float, y: Float, h: Float, glow: Boolean = false, alpha: Int = 255) {
        val r = h * 0.34f
        val cy = y - h + r
        val d = y - cy
        if (glow) {
            pFill.shader = RadialGradient(x, cy, r * 2.4f, intArrayOf(Color.argb(alpha * 150 / 255, 255, 209, 0), Color.argb(0, 255, 190, 0)),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(x, cy, r * 2.4f, pFill)
            pFill.shader = null
        }
        // its shadow on the ground
        pFill.color = Color.argb(alpha * 110 / 255, 0, 0, 0)
        oval.set(x - r * 0.62f, y - r * 0.18f, x + r * 0.62f, y + r * 0.18f)
        c.drawOval(oval, pFill)
        // the outline: the point's two tangents to the head, then the head's arc over the top
        val phi = asin((r / d).coerceIn(0f, 0.99f))
        val l = sqrt(d * d - r * r)
        val p2x = x + l * sin(phi); val p2y = y - l * cos(phi)
        val a2 = Math.toDegrees(atan2((p2y - cy).toDouble(), (p2x - x).toDouble())).toFloat()
        val a1 = 180f - a2
        path.reset()
        path.moveTo(x, y)
        path.lineTo(p2x, p2y)
        oval.set(x - r, cy - r, x + r, cy + r)
        path.arcTo(oval, a2, -(360f - (a1 - a2)))
        path.close()
        pFill.shader = LinearGradient(x, cy - r, x, y, intArrayOf(Color.rgb(255, 236, 140), Color.rgb(255, 196, 0), Color.rgb(176, 112, 0)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        pFill.alpha = alpha
        c.drawPath(path, pFill)
        pFill.shader = null
        pLine.strokeWidth = (h * 0.06f).coerceAtLeast(1.6f)
        pLine.color = Color.argb(alpha * 235 / 255, 40, 24, 4)
        c.drawPath(path, pLine)
        // the eye
        pFill.color = Color.argb(alpha, 58, 34, 6)
        c.drawCircle(x, cy, r * 0.40f, pFill)
        pFill.color = Color.argb(alpha * 200 / 255, 255, 244, 200)
        c.drawCircle(x - r * 0.12f, cy - r * 0.12f, r * 0.13f, pFill)
    }
}

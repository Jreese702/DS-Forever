package com.jrees.wowcompanion

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** The character picture's own marks, in vectors: the kit has no art for them. UI thread. */
object FigureMarks {
    private val INK = Color.argb(220, 20, 6, 4)             // the kit's marks' outline
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }
    private val bust = Path()

    /** YOUR LOOK over [r] (a square button): head and shoulders in [colour], a pencil across the lower right. The lower left stays
     *  free enough for a controller glyph on the corner */
    fun look(c: Canvas, r: RectF, colour: Int) {
        val d = minOf(r.width(), r.height())
        fun x(k: Float) = r.left + d * k
        fun y(k: Float) = r.top + d * k
        bust.rewind()
        bust.addCircle(x(0.45f), y(0.30f), d * 0.135f, Path.Direction.CW)
        bust.moveTo(x(0.21f), y(0.74f))
        bust.cubicTo(x(0.21f), y(0.55f), x(0.31f), y(0.48f), x(0.45f), y(0.48f))
        bust.cubicTo(x(0.59f), y(0.48f), x(0.69f), y(0.55f), x(0.69f), y(0.74f))
        bust.close()
        p.style = Paint.Style.STROKE; p.strokeWidth = d * 0.06f; p.color = INK
        c.drawPath(bust, p)
        p.style = Paint.Style.FILL; p.color = colour
        c.drawPath(bust, p)
        UiKit.pencilMark(c, RectF(x(0.34f), y(0.32f), x(1.06f), y(1.04f)), Color.WHITE)
    }
}

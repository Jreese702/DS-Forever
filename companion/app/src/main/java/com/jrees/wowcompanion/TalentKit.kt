package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface

/**
 * THE TALENTS ROOM'S OWN DRAWING (issue 752, the look the user approved 2026-12-24): the school's ground, a talent with its ranks and lock,
 * the way from one to the next, the ranks as cells, a requirement's line, the Undo button. Everything a second room could use is [UiKit]'s
 * (the Legacy room keeps the kit's own [UiKit.talentNode]). Nothing here is made anew on a draw.
 */
object TalentKit {

    private val pic = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val flat = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val cut = Rect()
    private val head = Path()

    /** a picture's colour down to [sat], its light to [bright] */
    private fun toned(sat: Float, bright: Float) = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(sat); postConcat(ColorMatrix().apply { setScale(bright, bright, bright, 1f) }) })
    }
    /** a talent that takes no point: grey, but its picture can still be read */
    private val locked = toned(0.12f, 0.72f)
    private val grey = toned(0f, 1f).apply { alpha = 120 }
    private val lockLit = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(1.75f, 1.68f, 1.5f, 1f) })
    }
    /** the pictures' fighter stands bright behind the upper talents: a soft shade there */
    private val shade = Paint().apply { shader = LinearGradient(0f, 150f, 0f, 620f, Color.argb(105, 0, 0, 0), 0, Shader.TileMode.CLAMP) }

    private val GAIN = Color.rgb(255, 226, 60)
    private val OFF = Color.rgb(170, 166, 158)

    /** the ranks' paint, kept while the number font stays the same (it may come with the harvest, after the first draw) */
    private var ranksFace: Typeface? = null
    private var ranksPaint = Paint()
    private fun ranksPaint(colour: Int): Paint {
        val face = UiKit.number
        if (face !== ranksFace) { ranksFace = face; ranksPaint = UiKit.numberPaint(24f).apply { textAlign = Paint.Align.CENTER } }
        return ranksPaint.apply { color = colour }
    }

    private fun place(cx: Float, cy: Float, side: Float, dy: Float = 0f): RectF {
        box.set(cx - side / 2f, cy - side / 2f + dy, cx + side / 2f, cy + side / 2f + dy)
        return box
    }

    /** a line of colour (a hairline, a plate) */
    fun fill(c: Canvas, l: Float, t: Float, r: Float, b: Float, colour: Int) {
        flat.style = Paint.Style.FILL; flat.color = colour
        c.drawRect(l, t, r, b, flat)
    }

    /** the talents' ground over [r]: the right part of the school's picture (its fighter stands there), dark enough for the talents; the
     *  kit's pane until the class is known */
    fun ground(c: Canvas, r: RectF, cls: String, school: String) {
        val b = UiKit.tex("talentbg_${cls.lowercase()}_${school.lowercase()}")
        if (b == null) { UiKit.pane(c, r); return }
        val k = r.height() / b.height
        val w = minOf(b.width, (r.width() / k).toInt())
        cut.set(b.width - w, 0, b.width, b.height)
        box.set(r.left, r.top, r.left + w * k, r.bottom)
        c.drawBitmap(b, cut, box, pic)
        c.drawRect(r, shade)
        fill(c, r.left, r.top, r.right, r.bottom, Color.argb(107, 0, 0, 0))
    }

    /** a school's tab before the game has said what the schools are: the plate alone, no "0 points" */
    fun emptyTab(c: Canvas, r: RectF) { UiKit.tex("talent_tab")?.let { c.drawBitmap(it, null, r, pic) } }

    /** the line from a talent down to the one it opens, centre to centre; none where the two stand so close that the head alone shows the way */
    fun way(c: Canvas, x: Float, y0: Float, y1: Float, size: Float, lit: Boolean) {
        if (y1 - y0 - size < 30f) return
        val a = y0 + size / 2f + 2f
        val b = y1 - size / 2f - 16f
        val mid = (a + b) / 2f; val half = (b - a) / 2f
        val line = UiKit.tex(if (lit) "talent_line_lit" else "talent_line")   // it lies across: turned
        if (line == null) { fill(c, x - 3f, a, x + 3f, b, if (lit) Color.rgb(230, 190, 20) else Color.rgb(70, 70, 70)); return }
        c.save(); c.rotate(90f, x, mid)
        box.set(x - half, mid - 8f, x + half, mid + 8f)
        c.drawBitmap(line, null, box, pic)
        c.restore()
    }

    /** its head, drawn OVER the talents and the cursor: gold with a dark edge, the point just inside the lower talent's top edge [y] */
    fun wayHead(c: Canvas, x: Float, y: Float, lit: Boolean) {
        head.rewind(); head.moveTo(x - 13f, y - 19f); head.lineTo(x + 13f, y - 19f); head.lineTo(x, y + 1f); head.close()
        flat.style = Paint.Style.STROKE; flat.strokeWidth = 5f; flat.strokeJoin = Paint.Join.ROUND; flat.color = Color.rgb(16, 11, 4)
        c.drawPath(head, flat)
        flat.strokeJoin = Paint.Join.MITER
        flat.style = Paint.Style.FILL; flat.color = if (lit) Color.rgb(255, 214, 40) else Color.rgb(150, 146, 138)
        c.drawPath(head, flat)
    }

    /**
     * ONE TALENT, [size] px square round ([cx], [cy]): its [icon] in the game's frame for its [state], its [ranks] ("3/5") on a plate edged
     * in the state's colour. A LOCKED one keeps a readable grey icon and has a small lock; [removed] = a point taken out and not applied
     * yet (the game's own window can do that): red, with a minus. [chosen] = the kit's one cursor round it, nothing over the icon.
     */
    fun talent(c: Canvas, cx: Float, cy: Float, size: Float, icon: Bitmap?, ranks: String, state: UiKit.Talent, chosen: Boolean, removed: Boolean) {
        val off = state == UiKit.Talent.LOCKED || state == UiKit.Talent.GREY
        if (state == UiKit.Talent.STAGED) UiKit.tex("talent_glow")?.let { c.drawBitmap(it, null, place(cx, cy, size * 1.7f), pic) }
        if (chosen) UiKit.focus(c, place(cx, cy, size + 12f))
        UiKit.tex("talent_shadow")?.let { c.drawBitmap(it, null, place(cx, cy, size * 1.05f, size * 0.03f), pic) }
        flat.style = Paint.Style.FILL; flat.color = Color.rgb(8, 7, 6)
        c.drawRect(place(cx, cy, size * 0.8f), flat)
        if (icon != null) c.drawBitmap(icon, null, place(cx, cy, size * 0.76f), if (off) locked else pic)
        val frame = UiKit.tex(when (state) {
            UiKit.Talent.FULL, UiKit.Talent.PART -> "talent_full"
            UiKit.Talent.LOCKED, UiKit.Talent.GREY -> "talent_gray"
            else -> "talent_open"
        })
        if (frame != null) {
            if (state == UiKit.Talent.LOCKED) pic.alpha = 165
            c.drawBitmap(frame, null, place(cx, cy, size), pic)
            pic.alpha = 255
        } else { flat.style = Paint.Style.STROKE; flat.strokeWidth = 3f; flat.color = Theme.bronze; c.drawRect(place(cx, cy, size * 0.9f), flat) }
        val tone = when {
            removed -> Theme.unusable
            state == UiKit.Talent.FULL || state == UiKit.Talent.PART -> GAIN
            off -> OFF
            else -> Theme.buffed
        }
        val r = cx + size / 2f + 3f; val b = cy + size / 2f + 2f
        box.set(r - 47f, b - 28f, r, b)
        flat.style = Paint.Style.FILL; flat.color = Color.argb(245, 12, 10, 8)
        c.drawRoundRect(box, 5f, 5f, flat)
        flat.style = Paint.Style.STROKE; flat.strokeWidth = 2f; flat.color = tone; flat.alpha = if (off) 90 else 190
        c.drawRoundRect(box, 5f, 5f, flat)
        val p = ranksPaint(tone)
        c.drawText(ranks, r - 23.5f, b - 14f - (p.ascent() + p.descent()) / 2f, p)
        // the lock, or the minus, on a small round plate just outside the upper left corner
        val lock = if (state == UiKit.Talent.LOCKED && !removed) UiKit.tex("talent_lock") else null
        if (lock == null && !removed) return
        val bx = cx - size / 2f + 3f; val by = cy - size / 2f + 4f
        flat.style = Paint.Style.FILL; flat.color = Color.rgb(14, 12, 10)
        c.drawCircle(bx, by, 17f, flat)
        flat.style = Paint.Style.STROKE; flat.strokeWidth = 2f; flat.color = if (removed) Theme.unusable else Color.rgb(132, 126, 114)
        c.drawCircle(bx, by, 17f, flat)
        if (lock == null) { flat.strokeWidth = 4f; c.drawLine(bx - 8f, by, bx + 8f, by, flat) }
        else { box.set(bx - 8.5f, by - 12.5f, bx + 8.5f, by + 11.5f); c.drawBitmap(lock, null, box, lockLit) }
    }

    /** THE RANKS AS CELLS from [x], centred on [cy], narrower when [max] of them do not fit [room]: [active] of them in force = gold, put on
     *  and not applied yet = green, taken out and not applied yet = red, free = a quiet outline. Returns the row's right end. */
    fun rankCells(c: Canvas, x: Float, cy: Float, rank: Int, active: Int, max: Int, room: Float): Float {
        if (max <= 0) return x
        val gap = 5f
        val w = minOf(34f, (room - gap * (max - 1)) / max).coerceAtLeast(2f)
        for (i in 0 until max) {
            val l = x + i * (w + gap)
            box.set(l, cy - 6.5f, l + w, cy + 6.5f)
            flat.style = Paint.Style.FILL
            flat.color = when {
                i < rank && i < active -> Theme.gold
                i < rank -> Theme.buffed
                i < active -> Color.argb(80, 255, 32, 32)
                else -> Color.argb(150, 10, 8, 6)
            }
            c.drawRoundRect(box, 3f, 3f, flat)
            flat.style = Paint.Style.STROKE; flat.strokeWidth = 2f
            flat.color = when { i < rank -> Color.argb(170, 0, 0, 0); i < active -> Theme.unusable; else -> Theme.bronzeDim }
            c.drawRoundRect(box, 3f, 3f, flat)
        }
        return x + max * (w + gap) - gap
    }

    /** from one requirement to the next */
    const val NEED_ROW = 52f

    /** one requirement from ([x0], [y]) to [x1]: its picture (0 = none), the game's words, a tick when [met], else red with a lock */
    fun need(c: Canvas, icon: Int, text: String, met: Boolean, x0: Float, y: Float, x1: Float) {
        val cy = y + NEED_ROW / 2f
        box.set(x0, y + 2f, x1, y + NEED_ROW - 2f)
        flat.style = Paint.Style.FILL; flat.color = Color.argb(95, 0, 0, 0)
        c.drawRoundRect(box, 5f, 5f, flat)
        val s = NEED_ROW - 6f
        if (icon != 0) UiKit.framed(c, Icons.get(icon), x0 + 2f, cy - s / 2f, s)
        val tx = if (icon != 0) x0 + s + 14f else x0 + 14f
        UiKit.fitted(text, 22f, 20f, x1 - 44f - tx, two = true).draw(c, tx, cy, if (met) Theme.text else Theme.unusable, pitch = 22f)
        val mx = x1 - 22f
        val mark = UiKit.tex(if (met) "talent_check" else "talent_lock") ?: return
        if (met) box.set(mx - 16f, cy - 12f, mx + 16f, cy + 12f) else box.set(mx - 10f, cy - 14f, mx + 10f, cy + 14f)
        c.drawBitmap(mark, null, box, pic)
    }

    /** Undo over [r]: the red button with the game's own undo picture where the others have their pad button (it has none), [words] = the
     *  word's size, the same as its neighbour's */
    fun undo(c: Canvas, r: RectF, state: UiKit.Button, words: Float) {
        UiKit.button(c, r, "Undo", "", state, words = words)
        val b = UiKit.tex("talent_undo") ?: return
        val k = if (state == UiKit.Button.DOWN) UiKit.PRESS_SCALE else 1f      // pushed in with the button
        c.drawBitmap(b, null, place(r.centerX() + (r.left + 54f - r.centerX()) * k, r.centerY() - 1f, 54f * k),
            if (state == UiKit.Button.DISABLED) grey else pic)
    }
}

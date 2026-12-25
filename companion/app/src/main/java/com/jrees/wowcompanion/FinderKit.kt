package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/**
 * THE GROUP FINDER'S OWN DRAWING (issue 752, the look the user approved 2026-12-24): a listing as a card, the chosen group's banner and
 * its places, the listing's role chips, category buttons and activities. Everything a second room could use is [UiKit]'s; this is what only
 * [GroupFinderView] draws. Words go through [UiKit.fitted], so a draw measures nothing it has measured before.
 */
object FinderKit {

    private val plain = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val flat = Paint(Paint.ANTI_ALIAS_FLAG)
    /** delisted, filtered out or not to be had: grey and dark, as the kit greys a picture */
    private val grey = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0.15f); postConcat(ColorMatrix().apply { setScale(0.5f, 0.5f, 0.5f, 1f) }) })
    }
    private val box = RectF()
    private val cut = Rect()

    private const val LINE = 0xFF62543A.toInt()          // an empty place's rim
    /** wider than any level or count, so those words are never cut */
    private const val ANY = 400f

    private fun picture(c: Canvas, b: Bitmap?, left: Float, top: Float, right: Float, bottom: Float, p: Paint = plain) {
        if (b == null) return
        box.set(left, top, right, bottom); c.drawBitmap(b, null, box, p)
    }

    private fun isCut(t: UiKit.TextFit) = t.lines.last().endsWith("…")

    // ---------------------------------------------------------------- a listing

    /** what a listing's card says; the room makes it once per answer of the game */
    class Card(
        val name: String, val classFile: String, val level: Int,
        val activity: String,           // its first activity
        val tail: String,               // "+2": how many more
        val places: List<String>,       // "tank" "heal" "dps", "class_mage", "empty", "need_tank" = a free place that wants that role
        val counts: IntArray?,          // tank, healer, damage
        val word: String?,
        val crown: Boolean, val friendly: Boolean,
    )

    /**
     * ONE LISTING over [r] (100 px high, the whole line is the touch target): the leader's class picture in its frame (the crown on its
     * corner for a group), the name with its level and the newcomer mark, the activity under it in [tone]; at the right the places (a gap
     * parts the free ones from the taken), or a count per role, or a word. [off] = delisted or filtered out: grey.
     */
    fun card(c: Canvas, r: RectF, k: Card, colour: Int, tone: Int, chosen: Boolean, off: Boolean) {
        UiKit.listLine(c, r, chosen)
        val pic = 60f; val cy = r.centerY()
        val px = r.left + 25f; val py = cy - pic / 2f
        val paint = if (off) grey else plain
        UiKit.framedFit(c, UiKit.classIcon(k.classFile), px, py, pic, dim = off)
        if (k.crown) picture(c, UiKit.tex("finder_leader"), px - 9f, py - 11f, px + 25f, py + 16f, paint)
        val quiet = if (off) Theme.finderOff else if (chosen) Theme.text else Theme.textDim
        var right = r.right - 26f
        val counts = k.counts
        if (k.places.isNotEmpty()) {
            val s = 46f
            var taken = false
            for (i in k.places.indices.reversed()) {
                val what = k.places[i]
                val need = what.startsWith("need_"); val free = need || what == "empty"
                if (free && taken) { right -= 10f; taken = false }
                if (free) socket(c, right - s / 2f, cy, s, if (need) what.substring(5) else null, off)
                else { taken = true; picture(c, UiKit.role(what), right - s, cy - s / 2f, right, cy + s / 2f, paint) }
                right -= s + 2f
            }
            right -= 9f
        } else if (counts != null && counts.size >= 3) {
            right -= 8f
            for (i in 2 downTo 0) {
                right -= number(c, counts[i], right, cy, 28f, if (off) Theme.finderOff else Color.WHITE, Paint.Align.RIGHT) + 6f
                picture(c, UiKit.role(ROLES[i]), right - 44f, cy - 22f, right, cy + 22f, paint)
                right -= 60f
            }
        } else if (k.word != null) {
            val w = UiKit.fitted(k.word, 23f, 20f, 230f, two = true)
            w.draw(c, right, cy, quiet, Paint.Align.RIGHT)
            right -= w.width + 18f
        }
        val x = px + pic + 14f
        // the activity: grey in the game's own list; here its words are readable, the game's blue and green marks are kept
        val more = if (k.tail.isEmpty()) null else UiKit.fitted(k.tail, 24f, 24f, ANY)
        val act = UiKit.fitted(k.activity, 24f, 22f, right - x - (if (more != null) more.width + 12f else 0f))
        val ac = if (off) Theme.finderOff else if (tone != Theme.finderPlain) tone else quiet
        act.draw(c, x, cy + 19f, ac)
        more?.draw(c, x + act.width + 12f, cy + 19f, ac)
        // on the gold ground a class colour is hard to read
        name(c, x, cy - 17f, right, k, if (off) Theme.finderOff else if (chosen) Color.WHITE else colour, quiet, paint)
    }

    /** the name, "Lvl N" and the newcomer mark on one line: the name is set smaller first, then the level goes, then the name is cut */
    private fun name(c: Canvas, x: Float, cy: Float, right: Float, k: Card, colour: Int, quiet: Int, paint: Paint) {
        val room = right - x - (if (k.friendly) 44f else 0f)
        val lvl = if (k.level > 0) UiKit.fitted("Lvl ${k.level}", 22f, 22f, ANY) else null
        var n = UiKit.fitted(k.name, 29f, 23f, room - (if (lvl != null) lvl.width + 12f else 0f))
        val withLevel = lvl != null && !isCut(n)
        if (lvl != null && !withLevel) n = UiKit.fitted(k.name, 29f, 23f, room)
        n.draw(c, x, cy, colour)
        var end = x + n.width
        if (lvl != null && withLevel) { lvl.draw(c, end + 12f, cy + 2f, quiet); end += lvl.width + 12f }
        if (k.friendly) picture(c, UiKit.tex("finder_newcomer"), end + 8f, cy - 18f, end + 44f, cy + 18f, paint)
    }

    val ROLES = arrayOf("tank", "heal", "dps")

    private var numbers: Paint? = null

    /** how many of a role, in the game's number type, centred on [cy]; returns its width */
    fun number(c: Canvas, n: Int, x: Float, cy: Float, size: Float, colour: Int, align: Paint.Align = Paint.Align.LEFT): Float {
        val p = numbers?.takeIf { it.typeface === UiKit.number } ?: UiKit.numberPaint(size).also { numbers = it }
        p.textSize = size; p.color = colour; p.textAlign = align
        val s = n.toString()
        c.drawText(s, x, cy - (p.ascent() + p.descent()) / 2f, p)
        return p.measureText(s)
    }

    /** A FREE PLACE of a group, [s] px, centred: an empty socket, and in it small the sign of the role it [want]s (null = not known) */
    private fun socket(c: Canvas, cx: Float, cy: Float, s: Float, want: String?, off: Boolean = false) {
        val rad = s * 0.42f
        flat.style = Paint.Style.FILL; flat.color = Color.rgb(9, 8, 7); c.drawCircle(cx, cy, rad, flat)
        flat.style = Paint.Style.STROKE; flat.strokeWidth = 2f; flat.color = LINE; c.drawCircle(cx, cy, rad, flat)
        if (want == null) return
        val p = if (off) grey else plain; val h = s * 0.33f
        p.alpha = 160
        picture(c, UiKit.role(want, small = true), cx - h, cy - h, cx + h, cy + h, p)
        p.alpha = 255
    }

    // ---------------------------------------------------------------- the chosen group

    private val art = HashMap<String, Paint>()
    /** a category's picture under the game's dark cover, as much lighter as it needs to be seen (the dungeons' is nearly black) */
    private fun artPaint(name: String): Paint = art.getOrPut(name) {
        val k = when (name) { "finder_cat_dungeons" -> 2.5f; "finder_cat_raids" -> 1.7f; "finder_cat_questing" -> 1.35f; else -> 1f }
        Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { if (k > 1f) colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(k, k, k, 1f) }) }
    }

    /** the chosen listing's BANNER over [r]: its category's picture under the game's cover, [title] in white, [second] under it */
    fun banner(c: Canvas, r: RectF, picture: String, title: String, second: String, secondColour: Int, off: Boolean) {
        UiKit.tex(picture)?.let {
            // at its own proportions, its middle (where its motif is) at the right, beside the words
            val w = minOf(it.width.toFloat(), it.height * (r.width() - 18f) / (r.height() - 16f))
            val l = (it.width / 2f - w * 0.76f).coerceIn(0f, it.width - w)
            cut.set(l.toInt(), 0, (l + w).toInt(), it.height)
            box.set(r.left + 9f, r.top + 8f, r.right - 9f, r.bottom - 8f)
            c.drawBitmap(it, cut, box, if (off) grey else artPaint(picture))
        }
        UiKit.tex("finder_cat_cover")?.let { c.drawBitmap(it, null, r, plain) }
        val room = r.width() - 52f; val x = r.left + 26f
        UiKit.fitted(title, 31f, 23f, room).draw(c, x, r.centerY() - (if (second.isNotEmpty()) 13f else 0f), Color.WHITE)
        if (second.isNotEmpty()) UiKit.fitted(second, 22f, 20f, room).draw(c, x, r.centerY() + 20f, secondColour)
    }

    /**
     * ONE PLACE OF THE CHOSEN GROUP over [r]: a member (class picture, name, [second], [role] at the right, the crown for the [leader]), or
     * with [classFile] null a free one: an empty frame, and at the right the [role] it wants, faint (null = not known: a plain socket).
     * Under 56 px high: one line, [second] at the right; it gives way before the name is cut (the class shows in the picture).
     */
    fun seat(c: Canvas, r: RectF, classFile: String?, name: String, colour: Int, second: String, secondColour: Int, role: String?,
             leader: Boolean, band: Boolean) {
        if (band) UiKit.tex("section_band")?.let { c.drawBitmap(it, null, r, plain) }
        val cy = r.centerY(); val two = r.height() >= 56f
        val s = if (two) 46f else 36f
        val px = r.left + 8f; val py = cy - s / 2f
        if (classFile == null) {
            box.set(px + 2f, py + 2f, px + s - 2f, py + s - 2f)
            flat.style = Paint.Style.FILL; flat.color = Color.argb(130, 0, 0, 0); c.drawRect(box, flat)
            flat.style = Paint.Style.STROKE; flat.strokeWidth = 2f; flat.color = LINE; c.drawRoundRect(box, 5f, 5f, flat)
        } else if (two) UiKit.framedFit(c, UiKit.classIcon(classFile), px, py, s)
        else picture(c, UiKit.role("class_$classFile"), px - 1f, py - 1f, px + s + 1f, py + s + 1f)
        val crown = if (leader) UiKit.tex("finder_leader") else null
        if (two) picture(c, crown, px - 9f, py - 9f, px + 21f, py + 15f)
        var right = r.right - 10f
        val rs = if (two) 46f else 34f
        if (classFile == null) { socket(c, right - rs / 2f, cy, rs, role); right -= rs + 12f }
        else if (role != null) { picture(c, UiKit.role(role), right - rs, cy - rs / 2f, right, cy + rs / 2f); right -= rs + 12f }
        val x = px + s + 14f
        if (two) {
            UiKit.fitted(name, 26f, 22f, right - x).draw(c, x, cy - (if (second.isNotEmpty()) 14f else 0f), colour)
            if (second.isNotEmpty()) UiKit.fitted(second, 22f, 20f, right - x).draw(c, x, cy + 15f, secondColour)
            return
        }
        if (crown != null) right -= 32f                                  // one line: the crown stands after the name
        val under = if (second.isEmpty()) null else UiKit.fitted(second, 22f, 22f, ANY)
        var n = UiKit.fitted(name, 24f, 22f, right - x - (if (under != null) under.width + 12f else 0f))
        val both = under != null && !isCut(n)
        if (under != null && !both) n = UiKit.fitted(name, 24f, 21f, right - x)
        if (under != null && both) under.draw(c, right + (if (crown != null) 32f else 0f), cy, secondColour, Paint.Align.RIGHT)
        n.draw(c, x, cy, colour)
        (x + n.width + 8f).let { picture(c, crown, it, cy - 11f, it + 26f, cy + 9.5f) }
    }

    /** "New Players Welcome" with the game's mark, in its green, centred on [cy] */
    fun welcome(c: Canvas, left: Float, right: Float, cy: Float) {
        picture(c, UiKit.tex("finder_newcomer"), left + 6f, cy - 18f, left + 42f, cy + 18f)
        UiKit.fitted("New Players Welcome", 25f, 20f, right - left - 50f).draw(c, left + 50f, cy, Theme.welcome)
    }

    // ---------------------------------------------------------------- Create Listing

    /**
     * A CATEGORY BUTTON over [r], as the game's: the category's [picture] (cut to [r]'s shape from its middle) under the game's cover, the
     * [name] in it. [off] = it cannot be listed from the room: grey, with the [reason] under the name.
     */
    fun categoryButton(c: Canvas, r: RectF, picture: String, name: String, off: Boolean = false, reason: String? = null) {
        UiKit.tex(picture)?.let {
            val w = minOf(it.width.toFloat(), it.height * r.width() / r.height())
            cut.set(((it.width - w) / 2f).toInt(), 0, ((it.width + w) / 2f).toInt(), it.height)
            box.set(r.left + 13f, r.top + 11f, r.right - 13f, r.bottom - 11f)      // inside the cover's border
            c.drawBitmap(it, cut, box, if (off) grey else artPaint(picture))
        }
        UiKit.tex("finder_cat_cover")?.let { c.drawBitmap(it, null, r, plain) }
        val two = off && reason != null
        UiKit.fitted(name, 30f, 24f, r.width() - 56f).draw(c, r.left + 28f, r.centerY() - (if (two) 12f else 0f), if (off) Theme.dim else Theme.gold)
        if (off && reason != null) UiKit.fitted(reason, 20f, 18f, r.width() - 56f).draw(c, r.left + 28f, r.centerY() + 22f, Theme.dim)
    }

    /** a CHOICE OF THE ROLES BAND over [r]: its [picture] at the left ([boxed] = in the square frame), its check box on the corner, the [label] beside it */
    fun chip(c: Canvas, r: RectF, picture: Bitmap?, label: String, on: Boolean, enabled: Boolean = true, boxed: Boolean = false) {
        UiKit.listLine(c, r, false)
        flat.style = Paint.Style.STROKE; flat.strokeWidth = 2f; flat.color = if (on && enabled) Theme.bronze else Theme.bronzeDim
        box.set(r.left + 5f, r.top + 5f, r.right - 5f, r.bottom - 5f)
        c.drawRoundRect(box, 7f, 7f, flat)
        val s = 70f; val px = r.left + 26f; val py = r.centerY() - s / 2f
        if (boxed) {
            flat.style = Paint.Style.FILL; flat.color = Color.rgb(30, 24, 16)
            c.drawRect(px + 4f, py + 4f, px + s - 4f, py + s - 4f, flat)
            UiKit.framedFit(c, picture, px + 3f, py + 3f, s - 6f)
        } else {
            plain.alpha = if (enabled) 255 else 90                     // not ticked is not forbidden: the picture keeps its colour
            picture(c, picture, px, py, px + s, py + s)
            plain.alpha = 255
        }
        UiKit.check(c, px + 4f, r.centerY() + 24f, 42f, on, enabled)
        val x = px + s + 14f
        UiKit.fitted(label, 26f, 22f, r.right - 20f - x, two = true)
            .draw(c, x, r.centerY(), if (!enabled) Theme.dim else if (on) Theme.gold else Theme.text)
    }

    /**
     * ONE ACTIVITY OF THE LISTING over [r] (64 px high): its tick, its name (the game's warning mark and "Saved" behind it while the
     * character is [saved] to it), its [levels] at the right, white when they [suit] the character. [on] = ticked.
     */
    fun activity(c: Canvas, r: RectF, name: String, levels: String?, suit: Boolean, on: Boolean, saved: Boolean) {
        UiKit.listLine(c, r, false)
        if (on) UiKit.tex("list_line_on")?.let {                        // the chosen ground, quieter than the cursor's
            plain.alpha = 175
            picture(c, it, r.left + 4f, r.top + 4f, r.right - 4f, r.bottom - 4f)
            plain.alpha = 255
        }
        val cy = r.centerY()
        UiKit.check(c, r.left + 46f, cy, 46f, on)
        var right = r.right - 30f
        if (levels != null) {
            val l = UiKit.fitted(levels, 23f, 23f, ANY)
            l.draw(c, right, cy, if (on) Theme.gold else if (suit) Theme.text else Theme.dim, Paint.Align.RIGHT)
            right -= l.width + 16f
        }
        val x = r.left + 80f
        val n = UiKit.fitted(name, 27f, 23f, right - x - (if (saved) 32f else 0f))
        n.draw(c, x, cy, if (on) Color.WHITE else Theme.text)
        if (!saved) return
        val sx = x + n.width + 10f
        picture(c, UiKit.tex("finder_saved"), sx, cy - 11f, sx + 22f, cy + 11f)
        val w = UiKit.fitted("Saved", 21f, 21f, ANY)
        if (sx + 30f + w.width <= right) w.draw(c, sx + 30f, cy, SAVED)
    }

    private val SAVED = Color.rgb(255, 150, 40)
}

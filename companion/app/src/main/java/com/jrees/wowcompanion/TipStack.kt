package com.jrees.wowcompanion

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/**
 * THE ITEM TOOLTIP, shared by every window that shows one (Context Menus' NPC windows, the Quests room's rewards, the Bags pin picker,
 * the group loot rolls; owner: Context Menus). One instance per view.
 *
 * What it draws, from the addon's tip document ({key, lines, cmp?}; WC.tipOf / N.tipOf): UI Art's kit tooltip
 * ([UiKit.tooltip]) after the 250 ms wait and fade-in ([UiKit.TipFade]); for a comparable item, the "Compare" hint under
 * it ([UiKit.tooltipHint]) or, while X is held ([compareHeld]), each worn item beside it in the column at [cmpX]
 * ("Currently Equipped", the stat-change lines last). It starts level with the highlighted row ([yRow]), lifted only as
 * far as it must to fit between [top] and [bottom].
 *
 * THE CAP (feat/tooltip-scroll; the user, 2026-12-08: "I think that there should be a limit on Item tooltip size, where the right
 * stick needs to take over to scroll the whole thing"): a stack taller than [TipCap.MAX_H] (or the room, if less) shows that much,
 * level with the row, clipped, with [TipCap.marks] at the cut edge; [scroll] scrolls it (the right stick, read smoothly by its
 * deflection, and a finger drag on it), from its top for each new item. [capped] = false keeps the old room-high stack scrolled by
 * the add-on's [steps] (no window passes it now: Trade is capped too, its right stick the tooltip's while it is cut).
 *
 * The game's own colour codes never reach the page: a line coloured inside ("|cff00ff00+129|r Armor") takes that colour.
 * Issue #233: a line with "m" (the game's sell price, Interact i160) shows that copper as the game's coins after its words.
 */
class TipStack(private val view: View, hold: Boolean = true) {

    private val fade = UiKit.TipFade()

    /** the shown tooltip's scroll: the right stick and a finger (the host routes its touches to [TipScroll.down] / move / up) */
    val scroll = TipScroll(view, hold)

    /** nothing shown this frame: the next tooltip waits out the quarter second again (even the same one coming back) */
    fun forget() { fade.alpha(null); scroll.none() }

    /** what was drawn: the main tooltip's box, the foot under its Compare hint (else the box's), this frame's fade alpha, how many
     *  [STEP]s of scrolling reach the stack's end (0 = it fits: nothing to scroll), how far it scrolls in px, and its window on the
     *  screen (the clip it was drawn in) */
    class Drawn(val box: RectF, val bottom: Float, val alpha: Int, val maxSteps: Int = 0, val over: Float = 0f, val window: RectF? = null)

    /**
     * Draws the stack; returns what it drew, so a caller can put its own piece under it (Bags: UI Art's action plate) at
     * [Drawn.bottom] with [Drawn.alpha]. [hint] = false leaves the "Compare" hint out (the caller says it its own way).
     * [touch] = its window takes a finger even when it fits (the vendor's list, issue 233).
     */
    fun draw(c: Canvas, x: Float, yRow: Float, w: Float, name: String, quality: Int, tip: JSONObject,
             top: Float, bottom: Float, cmpX: Float, compareHeld: Boolean, steps: Int = 0, hint: Boolean = true,
             capped: Boolean = true, touch: Boolean = false): Drawn {
        val key = tip.optString("key")
        val a = fade.alpha(key)
        if (fade.animating) view.postInvalidateOnAnimation()
        val lines = tip.optJSONArray("lines")
        val first = lines?.optJSONObject(0)
        val body = lines(lines, first != null && str(first, "t") == name)
        val cmp = tip.optJSONArray("cmp")
        val comparable = cmp != null && cmp.length() > 0
        val held = comparable && compareHeld
        // measure first (alpha 0 draws nothing), then place
        val h1 = UiKit.tooltip(c, x, 0f, w, name, Theme.quality(quality), body, alpha = 0).height()
        data class Eq(val name: String, val colour: Int, val lines: List<UiKit.TipLine>)
        val eq = ArrayList<Eq>()
        if (held) for (n in 0 until cmp!!.length()) {
            val el = cmp.optJSONObject(n)?.optJSONArray("lines") ?: continue
            val head = el.optJSONObject(0) ?: continue
            eq.add(Eq(str(head, "t") ?: "", colour(str(head, "c"), Color.WHITE), lines(el, true)))
        }
        var hc = 0f
        for ((n, e) in eq.withIndex()) {
            hc += UiKit.tooltip(c, cmpX, 0f, w, e.name, e.colour, e.lines, header = "Currently Equipped", alpha = 0).height()
            if (n > 0) hc += 2f
        }
        val withHint = comparable && !held && hint
        val mainH = h1 + (if (withHint) 64f else 0f)
        val tallest = if (held) max(h1, hc) else mainH
        val room = bottom - top
        val left = min(x, cmpX) - 4f
        val right = max(x, cmpX) + w + 4f
        val over: Float
        val winTop: Float
        val winBottom: Float
        // the main tooltip's top and the worn pieces' (issue 759: each column is lifted only as far as it scrolls itself)
        val y: Float
        val yCmp: Float
        if (capped) {
            // THE CAP: at most TipCap.MAX_H of it at once, level with the row; the rest scrolls (stick, finger), from its top
            val winH = TipCap.window(tallest + 4f, room)
            over = TipCap.over(tallest + 4f, room)
            winTop = if (over > 0f) TipCap.top(yRow, winH, top, bottom) else top
            winBottom = if (over > 0f) winTop + winH else bottom
            val fitY = max(top, min(yRow, bottom - tallest - 4f))
            val shownAt = if (over > 0f) RectF(left, winTop, right, winBottom) else RectF(left, fitY, right, min(bottom, fitY + tallest))
            val px = scroll.frame(key, over, if (a > 0) shownAt else null, touch)
            y = if (over > 0f) winTop - TipCap.lift(px, mainH + 4f - winH) else fitY
            yCmp = if (over > 0f) winTop - TipCap.lift(px, hc + 4f - winH) else fitY
        } else {
            // the old stack: too tall for the room, it scrolls by the add-on's steps, from its top, never past its end
            over = max(0f, tallest - room + 4f)
            val lift = min(over, max(0, steps) * STEP)
            y = if (over > 0f) top - lift else max(top, min(yRow, bottom - tallest - 4f))
            yCmp = y
            winTop = top; winBottom = bottom
            scroll.none()
        }
        c.save(); c.clipRect(left, winTop, right, winBottom)
        val box = UiKit.tooltip(c, x, y, w, name, Theme.quality(quality), body, alpha = a)
        val foot = if (withHint) UiKit.tooltipHint(c, box, "rev_x", "Compare", alpha = a).bottom else box.bottom
        var by = yCmp
        for (e in eq) {
            val b = UiKit.tooltip(c, cmpX, by, w, e.name, e.colour, e.lines, header = "Currently Equipped", alpha = a)
            by = b.bottom + 2f
        }
        if (capped && over > 0f) {
            val px = scroll.px
            // each column fades where IT is cut; the stick's glyph and the thumb on the main tooltip
            val mainOver = max(0f, mainH + 4f - (winBottom - winTop))
            TipCap.fades(c, x, winTop, x + w, winBottom, min(px, mainOver), mainOver, a)
            if (eq.isNotEmpty()) {
                val cmpOver = max(0f, hc + 4f - (winBottom - winTop))
                TipCap.fades(c, cmpX, winTop, cmpX + w, winBottom, min(px, cmpOver), cmpOver, a)
            }
            TipCap.indicator(c, x + w, winTop, winBottom, px, over, a, if (scroll.leftToo) TipCap.GLYPH_LEFT else TipCap.GLYPH)
        }
        c.restore()
        return Drawn(RectF(box), foot, a, kotlin.math.ceil(over / STEP).toInt(), over,
            if (capped && over > 0f) RectF(left, winTop, right, winBottom) else null)
    }

    companion object {
        const val STEP = 60f                     // one step of the stick: about two lines
        private val CODES = Regex("""\|c[0-9a-fA-F]{8}|\|r""")
        private val CODE_COLOUR = Regex("""\|c[0-9a-fA-F]{2}([0-9a-fA-F]{6})""")

        private fun str(o: JSONObject, key: String): String? = if (o.has(key) && !o.isNull(key)) o.optString(key) else null

        fun colour(hex: String?, def: Int): Int =
            if (hex != null && hex.length == 6) runCatching { Color.parseColor("#$hex") }.getOrDefault(def) else def

        private val PLURAL_N = Regex("""(\d+)(\s*)\|4([^:;]*):([^;]*);""")
        private val PLURAL = Regex("""\|4[^:;]*:([^;]*);""")

        /** the game's codes out: colour codes, and its plural escape "|4one:many;" resolved by the number before it */
        fun strip(s: String) = s.replace(CODES, "")
            .replace(PLURAL_N) { m -> m.groupValues[1] + m.groupValues[2] + (if (m.groupValues[1] == "1") m.groupValues[3] else m.groupValues[4]) }
            .replace(PLURAL) { m -> m.groupValues[1] }

        /** a tooltip's lines as the kit draws them; the first (the name) left out when the box shows the name itself */
        fun lines(a: JSONArray?, skipFirst: Boolean): List<UiKit.TipLine> {
            val out = ArrayList<UiKit.TipLine>()
            if (a == null) return out
            for (n in (if (skipFirst) 1 else 0) until a.length()) {
                val l = a.optJSONObject(n) ?: continue
                val raw = str(l, "t") ?: continue
                val inner = CODE_COLOUR.find(raw)?.groupValues?.get(1)
                val c = str(l, "c")?.takeUnless { inner != null && it.equals("ffffff", true) } ?: inner
                val r = str(l, "r")?.let { strip(it) }
                // issue #233 (Interact i160): the game's sell price line carries its copper in "m", drawn as coins after the words
                val m = if (l.has("m")) l.optLong("m", -1L) else -1L
                out.add(UiKit.TipLine(strip(raw), colour(c, Color.WHITE), r, colour(str(l, "rc"), Color.WHITE), money = m))
            }
            return out
        }
    }
}

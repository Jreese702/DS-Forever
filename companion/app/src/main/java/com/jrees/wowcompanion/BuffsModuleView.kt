package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * HOME MODULES: THE PLAYER'S BUFFS AND DEBUFFS DRAWN AS ONE ROW SET (the owner, test build 1550: "change the buffs to be movable kind of
 * like the quests bar, and make it so that I can move it to be embedded in the party bar, or the chat bar, or even have it as its own
 * standalone module"). The same auras, icons and times the small map drew (HomeAuras: the Character add-on's `auras` document):
 * buffs from the LEFT (weapon enchants first, as the game lists them), debuffs from the RIGHT past a divider (the top screen's rule:
 * buffs left, debuffs right), each icon with its time under it (yellow, white in the last minute), a stack count, the enchant's purple
 * frame, a debuff's dispel-colour edge, a hidden aura as "?"; greyed under an aura lock. In a fight nothing shows (HomeAuras.fightHidden:
 * the owner's pick "Hidden, keep the space" - the room stays, empty).
 *
 * [strip] lays and draws [z] (the module's inside, a party line or the chat's line); [at] finds the aura under a finger.
 */
object BuffDraw {
    /** what was drawn: the buffs' strip and the debuffs' (their cells, for the touch), the divider's x */
    class Laid(val buffs: PartyLayout.Strip?, val debuffs: PartyLayout.Strip?)

    private val pBmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f }
    private val pGrey = Paint().apply {
        colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) })
        alpha = 170
    }

    /** the debuffs' share of the width (at least [DEBUFF_MIN_W] while there are some) */
    const val DEBUFF_SHARE = 0.32f
    const val DEBUFF_MIN_W = 110f
    const val DIVIDER_GAP = 14f

    /** the buffs' and the debuffs' zones in [z] (the debuffs' empty while there are none) */
    fun zones(z: RectF, nd: Int): Pair<RectF, RectF> {
        if (nd <= 0) return RectF(z) to RectF(z.right, z.top, z.right, z.bottom)
        val dw = maxOf(DEBUFF_MIN_W, z.width() * DEBUFF_SHARE).coerceAtMost(z.width() / 2f)
        return RectF(z.left, z.top, z.right - dw - DIVIDER_GAP, z.bottom) to RectF(z.right - dw, z.top, z.right, z.bottom)
    }

    /** lay and draw the auras in [z] with at most [lines] lines; [plate] = the map's see-through plate under them */
    fun strip(c: Canvas, z: RectF, a: HomeAuras, lines: Int, plate: Boolean = false): Laid {
        val now = System.currentTimeMillis()
        if (!a.live(now)) return Laid(null, null)
        val b = a.shownBuffs; val d = a.shownDebuffs
        if (b.isEmpty() && d.isEmpty()) return Laid(null, null)
        val (bz, dz) = zones(z, d.size)
        val bs = if (b.isEmpty()) null else PartyLayout.buffStrip(box(bz), b.size, lines, align = -1)
        val ds = if (d.isEmpty()) null else PartyLayout.buffStrip(box(dz), d.size, lines, align = 1)
        if (plate) {
            for (st in listOfNotNull(bs, ds)) if (st.cells.isNotEmpty()) {
                val l0 = st.cells.minOf { it.l }; val r0 = st.cells.maxOf { it.r }
                val t0 = st.cells.minOf { it.t }; val b0 = st.cells.maxOf { it.b } + st.time
                UiKit.seeThroughPlate(c, RectF(l0 - 4f, t0 - 3f, r0 + 4f, b0 + 2f), UiKit.CARD_OVER_MAP_ALPHA)
            }
        }
        var counting = false
        bs?.let { counting = draw(c, it, b, false, a, now) || counting }
        ds?.let { counting = draw(c, it, d, true, a, now) || counting }
        if (d.isNotEmpty() && b.isNotEmpty()) {
            pEdge.color = Theme.bronzeDim; pEdge.strokeWidth = 2f
            val x = dz.left - DIVIDER_GAP / 2f
            c.drawLine(x, z.top + 6f, x, z.bottom - 6f, pEdge)
        }
        return Laid(bs, ds).also { lastCounting = counting }
    }
    /** a time is counting down on the last drawn strip (the view redraws each second) */
    var lastCounting = false
        private set

    private fun box(r: RectF) = PartyLayout.Box(r.left, r.top, r.right, r.bottom)

    private fun draw(c: Canvas, st: PartyLayout.Strip, list: List<HomeAura>, debuff: Boolean, a: HomeAuras, now: Long): Boolean {
        var counting = false
        val greyed = a.greyed
        for ((k, cell) in st.cells.withIndex()) {
            val rr = RectF(cell.l, cell.t, cell.r, cell.b)
            if (st.more > 0 && k == st.cells.size - 1) {
                val pm = UiKit.numberPaint(st.icon * 0.5f, Theme.text).apply { textAlign = Paint.Align.CENTER }
                c.drawText(Tr.t("+${st.more}"), rr.centerX(), rr.centerY() - (pm.ascent() + pm.descent()) / 2f, pm)
                continue
            }
            val au = list.getOrNull(k) ?: continue
            if (greyed) c.saveLayer(RectF(rr.left - 3f, rr.top - 3f, rr.right + 3f, rr.bottom + st.time), pGrey)
            val icon = Icons.get(if (au.hidden) Icons.QUESTION_MARK else au.icon)
            if (icon != null) c.drawBitmap(icon, null, rr, pBmp)
            else { pEdge.color = Theme.bronzeDim; pEdge.strokeWidth = 2f; c.drawRect(rr, pEdge) }
            if (au.enchant) { pEdge.color = HomeView.ENCHANT_PURPLE; pEdge.strokeWidth = 2f; c.drawRect(rr, pEdge) }
            if (debuff) { pEdge.color = UiKit.debuffColour(au.dispel); pEdge.strokeWidth = 3f; c.drawRect(rr, pEdge) }
            if (au.stacks > 1) {
                val ps = UiKit.numberPaint(st.icon * 0.42f, Color.WHITE).apply { textAlign = Paint.Align.RIGHT }
                c.drawText(Tr.t(au.stacks.toString()), rr.right - 2f, rr.bottom - 3f, ps)
            }
            a.leftAt(au, now)?.toInt()?.let { left ->
                counting = true
                val pt = UiKit.numberPaint(st.time * 0.95f, if (left < 60) Color.WHITE else Theme.gold).apply { textAlign = Paint.Align.CENTER }
                c.drawText(Tr.t(PartyLayout.buffTime(left)), rr.centerX(), rr.bottom + st.time - 2f, pt)
            }
            if (greyed) c.restore()
        }
        return counting
    }

    /** the aura under ([x], [y]) on [laid]: (debuff, its index in the shown list) - the "+N" cell is the first it counts; null = none */
    fun at(laid: Laid?, x: Float, y: Float): Pair<Boolean, Int>? {
        laid ?: return null
        for ((debuff, st) in listOf(false to laid.buffs, true to laid.debuffs)) {
            st ?: continue
            val k = st.cells.indexOfFirst { x >= it.l - PartyLayout.BUFF_GAP / 2f && x < it.r + PartyLayout.BUFF_GAP / 2f && y >= it.t - 4f && y < it.b + st.time + 4f }
            if (k >= 0) return debuff to (if (st.more > 0 && k == st.cells.size - 1) k else k)
        }
        return null
    }
}

/**
 * HOME MODULES: the Buffs module's own view - a module at a column's foot (the kit's module edge, [HomeModules.buffsH] by its size) or
 * the line across the chat's top ([inChat]: no edge of its own, the chat's ink under it and a rule at its foot). A tap opens the small
 * map's buff (or debuff) list on that aura, today's list (Remove, out of combat); a tap on an empty spot opens the buff list.
 */
class BuffsModuleView(context: Context) : View(context) {
    var auras: HomeAuras? = null
    /** the lines of icons (S 1, M 2, L 3: the record's size) */
    var lines = 2
        set(v) { if (field != v) { field = v; invalidate() } }
    /** the line across the chat's top (no module edge) */
    var inChat = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /** a tap: (debuff, the aura's index in the shown list) */
    var onTap: ((Boolean, Int) -> Unit)? = null
    private var laid: BuffDraw.Laid? = null
    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = RectF(0f, 0f, w, h)
        // (in the chat too: a slim module of its own over the chat's top - the chat's lines start a gap under it)
        UiKit.module(c, r)
        val inset = HomeModules.BUFFS_IN
        val z = RectF(inset + 6f, inset - 2f, w - inset - 6f, h - inset + 2f)
        val a = auras
        laid = if (a == null) null else BuffDraw.strip(c, z, a, lines)
        if (laid?.buffs == null && laid?.debuffs == null) {
            // nothing to show (none, a fight - "Hidden, keep the space" - or no document yet): one quiet word in Edit Home only
            if (editing) {
                val p = UiKit.bodyPaint(24f, Theme.textDim).apply { textAlign = Paint.Align.CENTER }
                c.drawText(Tr.t("Buffs"), w / 2f, h / 2f - (p.ascent() + p.descent()) / 2f, p)
            }
        }
        if (BuffDraw.lastCounting) postInvalidateDelayed(1000L)
    }
    /** Edit Home is open: an empty module says its name (so it can be found and placed) */
    var editing = false
        set(v) { if (field != v) { field = v; invalidate() } }

    private var downX = 0f
    private var downY = 0f
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; return true }
            MotionEvent.ACTION_UP -> {
                if (kotlin.math.abs(e.x - downX) < 24f && kotlin.math.abs(e.y - downY) < 24f) {
                    val hit = BuffDraw.at(laid, e.x, e.y)
                    onTap?.invoke(hit?.first ?: false, hit?.second ?: 0)
                }
                return true
            }
        }
        return true
    }
}

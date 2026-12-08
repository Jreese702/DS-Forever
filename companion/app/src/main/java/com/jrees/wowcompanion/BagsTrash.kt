package com.jrees.wowcompanion

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import org.json.JSONObject

/**
 * bags-trash1 (feat/bags-trash; the user, 2026-12-07: "the quest Items in my bags are taking up a TON of space. when looking at a quest
 * Item I want to be able to see what quest that its for (and that quest needs to be color coded so I know if its a low level quest. ... I
 * want to remove the sort button in the bags room in favor of a trash can that enters a destroy mode or lets me drag garbage up to it."):
 *  - the Bags room's TRASH CAN, the Controller binds' can (feat/binds-castbar's CastBarEditView, 15cf00a37) drawn into the strip's square
 *    slot: bronze at rest; lit (its lid open, red) in destroy mode or with an item held over it; the held item shrinks into its mouth
 *    ([liftScale], [mouth]: CastBarArrange's TRASH_SCALE over TRASH_SHRINK_MS, so the can stays seen);
 *  - a QUEST ITEM's quests for its tooltip ([questLines]): the add-on's `qs` (Bags.lua bags-trash1, Quests q77), each title in the game's
 *    difficulty colour against the player's level (HomeQuests.tier, the Quests room's rule: grey / green / yellow / orange / red); bags-qitem1:
 *    then where the item stands (begins a quest, quests out of the log, or "No quest in your log uses this"), so never a blank. Drawing and
 *    words only: nothing here sends anything.
 */
object BagsTrash {
    /** the held item's size over the can, as a share of its size off it (CastBarArrange's own shrink) */
    fun liftScale(overMs: Long?): Float = CastBarArrange.liftScale(overMs) / CastBarArrange.liftScale(null)

    /** how far the held item has settled into the can's mouth, 0..1 */
    fun settle(overMs: Long?): Float = overMs?.let { (it.toFloat() / CastBarArrange.TRASH_SHRINK_MS).coerceIn(0f, 1f) } ?: 0f

    /** the centre of the can's open mouth in [r] (above its body, under the lifted lid) for an item of [side] px */
    fun mouth(r: RectF, side: Float): Pair<Float, Float> {
        val k = r.height() / CAN_H
        return r.centerX() to (r.centerY() - 12f * k - 14f * k - side / 2f - 4f * k)
    }

    /** a finger (in the same coordinates as [r]) over the can, with the binds' 16 px of slack round it */
    fun over(r: RectF, x: Float, y: Float): Boolean =
        !r.isEmpty && x >= r.left - SLACK && x <= r.right + SLACK && y >= r.top - SLACK && y <= r.bottom + SLACK

    private const val CAN_H = 120f      // CastBarArrange.EditLay.TRASH_H: the binds' can, scaled to the box it is drawn in
    private const val SLACK = 16f
    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val pGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /**
     * THE CAN in [r]: the binds' bin (CastBarEditView.drawTrash), scaled to [r]'s height; [hot] = lid open and red (destroy mode on, or an
     * item over it); [dim] = an add-on without the can (nothing to press). [label] under the can only when the box has room for it.
     */
    fun draw(c: Canvas, r: RectF, hot: Boolean, dim: Boolean = false, label: String? = null) {
        val alpha = if (dim) 110 else 255
        pFill.style = Paint.Style.FILL; pFill.color = if (hot) Color.rgb(90, 14, 10) else Theme.ink; pFill.alpha = alpha
        val k = r.height() / CAN_H
        c.drawRoundRect(r, 22f * k, 22f * k, pFill)
        UiKit.module(c, r, alpha = alpha)
        val cx = r.centerX(); val cy = r.centerY() - (if (label != null) 12f else 4f) * k
        val body = Path().apply {
            moveTo(cx - 26f * k, cy - 14f * k); lineTo(cx + 26f * k, cy - 14f * k)
            lineTo(cx + 20f * k, cy + 28f * k); lineTo(cx - 20f * k, cy + 28f * k); close()
        }
        pFill.color = if (hot) Color.rgb(220, 60, 40) else Theme.bronze; pFill.alpha = alpha
        c.drawPath(body, pFill)
        pLine.strokeWidth = 4f * k; pLine.color = Theme.ink; pLine.alpha = alpha
        for (dx in floatArrayOf(-10f, 0f, 10f)) c.drawLine(cx + dx * k, cy - 6f * k, cx + dx * 0.85f * k, cy + 22f * k, pLine)
        val sv = c.save()
        if (hot) c.rotate(-28f, cx - 28f * k, cy - 20f * k)
        pFill.color = if (hot) Color.rgb(240, 90, 60) else Theme.gold; pFill.alpha = alpha
        c.drawRoundRect(RectF(cx - 32f * k, cy - 26f * k, cx + 32f * k, cy - 18f * k), 3f, 3f, pFill)
        c.drawRoundRect(RectF(cx - 8f * k, cy - 34f * k, cx + 8f * k, cy - 26f * k), 3f, 3f, pFill)
        c.restoreToCount(sv)
        if (label != null) {
            val p = UiKit.bodyPaint(24f * k, if (hot) Color.WHITE else Theme.text)
                .apply { textAlign = Paint.Align.CENTER; this.alpha = alpha }
            c.drawText(Tr.t(label), cx, r.bottom - 12f * k, p)
        }
        if (hot) {
            pGlow.color = Color.argb(200, 230, 50, 30); pGlow.strokeWidth = 16f * k
            c.drawRoundRect(RectF(r).apply { inset(-4f * k, -4f * k) }, 26f * k, 26f * k, pGlow)
        }
    }

    /** a quest's colour: the game's difficulty colour of its level against the player's (unknown level = the tooltip's gold) */
    fun questColour(lv: Int?, plv: Int?, trivRange: Int, trivial: Boolean): Int = when (HomeQuests.tier(lv, plv, trivRange, trivial)) {
        QuestTier.TRIVIAL -> Theme.questGrey
        QuestTier.STANDARD -> Theme.questGreen
        QuestTier.DIFFICULT -> Theme.questYellow
        QuestTier.VERY_DIFFICULT -> Theme.questOrange
        QuestTier.IMPOSSIBLE -> Theme.questRed
        QuestTier.UNKNOWN -> Theme.gameGold
    }

    /**
     * the tooltip's foot for a quest item: "Quest" / "Quests" (the game's gold), then each quest of the log it is for, its title in its
     * difficulty colour. [plv] = bags.plv, [trivRange] = bags.qtr (the game's UnitQuestTrivialLevelRange; 5 when the add-on gave none, as
     * the Quests room).
     * bags-qitem1 (the user, 2026-12-08, on test 1609: "I have a bunch of quest Items that don't have a quest name listed. Does that mean
     * there's no quest active for it? Can we make that more clear somehow?"): then the item's status lines (Quests q79, Bags `qst`) -
     *  - the quest it begins (`st`): "Starts a quest: <title>", " (in your log)" (`ws` log) / " (already done)" (`ws` done, grey);
     *  - QuestieDB's quests out of the log (`nl`): "For <title> — not in your log" / "For <title> — quest done" (`dn`), grey;
     *  - nothing known (`qst` none): "No quest in your log uses this", grey. An add-on without `qst` draws as before.
     */
    fun questLines(item: JSONObject?, plv: Int?, trivRange: Int): List<UiKit.TipLine> {
        item ?: return emptyList()
        val qs = item.optJSONArray("qs")
        val log = ArrayList<UiKit.TipLine>()
        val more = ArrayList<UiKit.TipLine>()
        for (i in 0 until (qs?.length() ?: 0)) {
            val q = qs!!.optJSONObject(i) ?: continue
            val t = q.optString("t").takeIf { it.isNotEmpty() && it[0].code > 3 }
            val lv = if (q.has("lv")) q.optInt("lv") else null
            when {
                q.optBoolean("st") -> {
                    val ws = q.optString("ws")
                    val head = if (t != null) "Starts a quest: $t" else "Starts a quest"
                    val tail = when (ws) { "log" -> " (in your log)"; "done" -> " (already done)"; else -> "" }
                    val c = if (ws == "done") Theme.questGrey else questColour(lv, plv, trivRange, q.optBoolean("tv"))
                    more += UiKit.TipLine(Tr.t(head + tail), c)
                }
                q.optBoolean("nl") -> {
                    val what = if (t != null) "For $t" else "For a quest"
                    val tail = if (q.optBoolean("dn")) "quest done" else "not in your log"
                    more += UiKit.TipLine(Tr.t("$what — $tail"), Theme.questGrey)
                }
                t != null -> log += UiKit.TipLine(t, questColour(lv, plv, trivRange, q.optBoolean("tv")))
            }
        }
        val out = ArrayList<UiKit.TipLine>()
        if (log.isNotEmpty()) out += UiKit.TipLine(Tr.t(if (log.size > 1) "Quests" else "Quest"), Theme.gameGold)
        out += log
        out += more
        if (out.isEmpty() && item.optString("qst") == "none") out += UiKit.TipLine(Tr.t("No quest in your log uses this"), Theme.questGrey)
        return out
    }

    /**
     * bags-qitem2 (the user's pick on bags-qitem1's offer: "Yes, small marker"): a quest item no quest of the log uses gets a small grey
     * dot on its tile - `qst` "done" / "notlog" / "none", or "start" when every quest it begins is already done. A quest of the log ("log")
     * or a quest to begin ("start" not done) stays unmarked; no `qst` (an older add-on, or a fight's unknown) = no dot.
     */
    fun questMarked(item: JSONObject?): Boolean {
        item ?: return false
        return when (item.optString("qst")) {
            "done", "notlog", "none" -> true
            "start" -> {
                val qs = item.optJSONArray("qs")
                var any = false; var allDone = true
                for (i in 0 until (qs?.length() ?: 0)) {
                    val q = qs!!.optJSONObject(i) ?: continue
                    if (!q.optBoolean("st")) continue
                    any = true
                    if (q.optString("ws") != "done") allDone = false
                }
                any && allDone
            }
            else -> false
        }
    }

    private val pDot = Paint(Paint.ANTI_ALIAS_FLAG)

    /**
     * the dot itself, in [box]'s TOP RIGHT corner (the count is bottom right, the disenchant grid's green arrow top left, a cooldown's
     * sweep and a durability tint cover the icon, not a corner badge): mid grey on a black ring with a thin light rim, so it reads on
     * dark and light icon art alike
     */
    fun questDot(c: Canvas, box: RectF) {
        val r = box.width() * 0.085f
        val cx = box.right - 6f - r; val cy = box.top + 6f + r
        pDot.style = Paint.Style.FILL
        pDot.color = Color.BLACK; c.drawCircle(cx, cy, r + 3f, pDot)
        pDot.color = Theme.questGrey; c.drawCircle(cx, cy, r, pDot)
        pDot.style = Paint.Style.STROKE; pDot.strokeWidth = 1.5f
        pDot.color = Color.argb(200, 230, 230, 230); c.drawCircle(cx, cy, r + 3f, pDot)
    }
}

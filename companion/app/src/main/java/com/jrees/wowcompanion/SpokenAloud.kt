package com.jrees.wowcompanion

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import org.json.JSONObject

/**
 * READ ALOUD (the owner, 2026-12-23, after a player asked for "a button to read out quests from the quest log"): "A speaker button on
 * quests in the Quests room (X) and at the NPC (Y). It appears only when the quest has a recording, and turns into Stop while reading."
 * The add-ons say it per quest (`spk`: 1 = Spoken has a recording, 2 = it is speaking now; absent = no button): Quests.lua q87 for the
 * log, Interact i207 for the NPC's page. One press = one tap; Spoken does the rest. A picture and no word: there is room for no word
 * beside a quest's title, and none to translate.
 */
object SpokenAloud {
    /** Quests' row and column that read the picked quest (Quests.lua WC.pmenu.SPK.read), and the ack's op */
    const val ROW = "pfocus"
    const val COL = 33
    const val OP = "read"
    /** the NPC page's command (Interact ACT.spkpage; its cell is on [ROW] too: q.act.spkpage) */
    const val PAGE = "spkpage"

    enum class State { NONE, READY, READING }

    /** the button of a quest [q] of the quests document, or of the NPC's page (doc.quest) */
    fun state(q: JSONObject?): State = when (q?.optInt("spk", 0)) { 1 -> State.READY; 2 -> State.READING; else -> State.NONE }

    /** the pair to tap for the quest at qpick column [slot]; null: this pad has no such cell (an add-on before q87) */
    fun cells(pad: JSONObject?, slot: Int): List<Pair<String, Int>>? {
        if (slot < 0) return null
        val rows = pad?.optJSONObject("rows") ?: return null
        if (!rows.has("qpick") || !rows.has(ROW)) return null
        if ((pad.optJSONObject("sizes")?.optInt(ROW, 0) ?: 0) <= COL) return null
        return listOf("qpick" to slot, ROW to COL)
    }

    /** the taps' way out (a test replaces it, as [QuestItemTap.send]) */
    internal val REAL: (android.content.Context, JSONObject?, List<Pair<String, Int>>, (String) -> Unit) -> Boolean =
        { ctx, pad, cells, fail -> TapBridge.taps(ctx, pad, cells, fail) }
    internal var send = REAL

    /** a refusal's words: the add-on's reason stands alone (it is a whole sentence), the rest as every refused action */
    fun refused(why: String): String = if (why.startsWith("Spoken") || why == "No recording") why else "Refused: $why"

    private val p by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND } }
    private val path by lazy { Path() }

    /** the red button over [r]: the speaker, or the stop square while it reads; [glyph] = the controller button at its left (null: none) */
    fun button(c: Canvas, r: RectF, reading: Boolean, state: UiKit.Button, glyph: String? = null, waiting: Boolean = false) {
        UiKit.iconButton(c, r, state) {
            val g = if (glyph == null) 0f else minOf(70f, r.height() * 0.64f)
            if (glyph != null) UiKit.pad(c, glyph, r.left + 18f + g / 2f, r.centerY() - 1f, g, if (state == UiKit.Button.DISABLED) 90 else 255)
            mark(c, if (glyph == null) r.centerX() else (r.left + 18f + g + r.right - 14f) / 2f, r.centerY() - 1f, r.height() * 0.5f, reading,
                if (state == UiKit.Button.DISABLED) Theme.dim else Theme.gold)
        }
        if (waiting) UiKit.waitOverlay(c, r)
    }

    /** the picture alone, [s] high, centred on ([cx], [cy]) */
    fun mark(c: Canvas, cx: Float, cy: Float, s: Float, reading: Boolean, colour: Int) {
        // a dark copy under it, as the kit's words have their shadow
        for ((d, col) in listOf(2f to Color.argb(200, 0, 0, 0), 0f to colour)) {
            p.color = col; p.style = Paint.Style.FILL
            if (reading) { val h = s * 0.4f; c.drawRoundRect(RectF(cx - h + d, cy - h + d, cx + h + d, cy + h + d), 4f, 4f, p); continue }
            val x = cx - s * 0.5f + d; val y = cy + d
            path.reset()
            path.moveTo(x, y - s * 0.17f); path.lineTo(x + s * 0.2f, y - s * 0.17f); path.lineTo(x + s * 0.48f, y - s * 0.42f)
            path.lineTo(x + s * 0.48f, y + s * 0.42f); path.lineTo(x + s * 0.2f, y + s * 0.17f); path.lineTo(x, y + s * 0.17f); path.close()
            c.drawPath(path, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.09f
            for (k in 1..2) { val w = s * 0.21f * k; val ox = x + s * 0.5f; c.drawArc(RectF(ox - w, y - w, ox + w, y + w), -48f, 96f, false, p) }
            p.style = Paint.Style.FILL
        }
    }
}

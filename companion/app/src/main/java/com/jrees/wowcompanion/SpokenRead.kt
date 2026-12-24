package com.jrees.wowcompanion

import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

/**
 * SPOKEN'S OWN "READ AUTOMATICALLY" ON ITS CARD (Settings > Add-ons, the line Read quests; the owner, 2026-12-23, after a player whose
 * voice packs were in and whose quests stayed silent). SPOKEN OWNS THE VALUE: the add-on says what Spoken has (doc.spoken.read, Interact
 * i207: its quests part on AND Read Automatically on), a press asks the add-on to set it once, the next document is the answer. Nothing
 * is saved here and nothing is ever pressed again by itself (unlike the two stop options, which are ours: InteractView.spokenSync), so
 * a change made inside Spoken stands. Not known (no game, no character in the world, Spoken's quests not loaded, an older add-on):
 * said so, with no buttons.
 */
object SpokenRead {
    /** the pad row of its two cells (doc.spoken.readCells) */
    const val ROW = "isell"
    /** the add-on speaks every 15 s, in a fight by its beat alone ([beat]): an older word is not the game's any more (InteractView.STALE_MS) */
    const val FRESH_MS = 40_000L
    /** a press waits this long for its answer, then "No answer" stands until [SAY_MS] after the press */
    const val ASK_MS = 4_000L
    const val SAY_MS = 15_000L

    /** the line's words under its label while the value is known and no press is out ("Read quests" / "automatically") */
    const val PLAIN = "automatically"

    /** what the card shows: [on] = Spoken's value (null = not known), [value] = the words under the label */
    data class View(val on: Boolean?, val value: String)
    val NO_GAME = View(null, "Needs the game")
    val NO_ANSWER = View(null, "No answer")

    private class Word(val read: Boolean?, val cells: JSONObject?, val pad: JSONObject?, @Volatile var at: Long)
    @Volatile private var word: Word? = null
    @Volatile private var asked: Boolean? = null
    @Volatile private var askedAt = 0L

    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    fun onChange(l: () -> Unit): () -> Unit { listeners.add(l); return { listeners.remove(l) } }
    private fun changed() { for (l in listeners) l() }

    /** a live "interact" document (never a replayed one); [now] = SystemClock.elapsedRealtime */
    fun onDoc(msg: JSONObject, now: Long) {
        val sp = msg.optJSONObject("spoken")
        val read = if (sp != null && sp.has("read")) sp.optBoolean("read") else null
        val was = word
        word = Word(read, sp?.optJSONObject("readCells"), msg.optJSONObject("pad"), now)
        val answered = asked != null && read == asked
        if (answered) asked = null
        if (answered || was == null || was.read != read || now - was.at > FRESH_MS) changed()
    }

    /** the add-on's in-fight heartbeat (Core.lua core2: no "interact" document in a fight unless something in it changed): the last word
     *  still stands, as a change inside Spoken is told at once (Interact N.spk.watch) */
    fun beat(now: Long) {
        val w = word ?: return
        val was = w.at
        w.at = now
        if (now - was > FRESH_MS) changed()
    }

    /** a logout, a new login (or reload), the game ended: the last word was that game's, and no beat brings it back */
    fun gone() {
        if (word == null && asked == null) return
        forget(); changed()
    }

    fun view(gameUp: Boolean, now: Long): View {
        val w = word
        if (!gameUp || w == null || now - w.at > FRESH_MS) return NO_GAME
        val read = w.read ?: return NO_ANSWER
        val t = now - askedAt
        return View(read, when {
            asked == null || t >= SAY_MS -> PLAIN
            t < ASK_MS -> "Waiting"
            else -> NO_ANSWER.value
        })
    }

    /** the player's press: ONE tap on Spoken's cell for [on] by [tap] (pad, column, called when it could not go); nothing when Spoken
     *  already has it, its value is not known, or the last press still waits */
    fun press(on: Boolean, gameUp: Boolean, now: Long, tap: (JSONObject?, Int, () -> Unit) -> Boolean) {
        val w = word ?: return
        val has = view(gameUp, now).on ?: return
        if (has == on || (asked != null && now - askedAt < ASK_MS)) return
        asked = on; askedAt = now
        val no = { askedAt = now - ASK_MS; changed() }
        val col = w.cells?.optInt(if (on) "on" else "off", -1) ?: -1
        if (col < 0 || !tap(w.pad, col, no)) no()
    }

    /** as at the app's start (the tests; [gone]) */
    internal fun forget() { word = null; asked = null; askedAt = 0L }
}

package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * ISSUE 713 (the owner's pick 12-17: "713 enchant the other player's slot"; Interact i199): the trade window's diagnostic lines (the
 * add-on's cap probe "trade": the window shown / closed, who accepted, each trade action, a spell waiting for its target, what happened
 * after a click on the partner's "Will not be traded" slot). Logged under WCINT, which problem reports carry.
 *
 * ONLY WHITELISTED KEYS are written, and only plain numbers, flags and short words: the add-on already leaves names out, and this list
 * makes sure a partner's or an item's name can never reach the log even if a later add-on sends one.
 *
 * Interact i200 (issue 713, receiver-side logging): "ask" = a game dialog shown while the trade is open (its constant name, never its
 * text), "game" = the game's TRADE_POTENTIAL_BIND_ENCHANT / _REMOVE_TRANSMOG / TRADE_REPLACE_ENCHANT (c = bind / xmog / replace),
 * "act c=tradepick k=7" = the receiver opened the slot-7 list, "collect ms=.. len=.." = how long that list took to build and its size.
 */
object TradeDiag {
    const val TAG = "WCINT"
    private val KEYS = listOf("c", "a", "via", "ok", "why", "p", "t", "acc", "tacc", "mine", "theirs", "on", "t7", "armed",
        "still", "ask", "enc", "click", "tgt", "e7", "n",
        // Interact i200 (issue 713, the receiver's side): tradepick's slot (k), the slot-7 list's build time in ms and its size, first line
        "k", "ms", "len", "first")
    private const val WORD_MAX = 40

    /** the line for one add-on message, or null when it is not the trade probe */
    fun line(msg: JSONObject): String? {
        if (msg.optString("type") != "cap" || msg.optString("probe") != "trade") return null
        val t = msg.optJSONObject("t") ?: return null
        val ev = t.optString("ev").takeIf { it.matches(Regex("[a-z0-9]{1,16}")) } ?: "?"
        val sb = StringBuilder("trade ").append(ev)
        for (k in KEYS) {
            if (!t.has(k)) continue
            val v = when (val o = t.opt(k)) {
                is Boolean -> o.toString()
                is Number -> o.toString()
                is String -> o.takeIf { it.length <= WORD_MAX }?.replace(Regex("\\s+"), "_")
                else -> null
            } ?: continue
            sb.append(' ').append(k).append('=').append(v)
        }
        msg.optString("v").takeIf { it.matches(Regex("i\\d{1,4}")) }?.let { sb.append(" v=").append(it) }
        return sb.toString()
    }
}

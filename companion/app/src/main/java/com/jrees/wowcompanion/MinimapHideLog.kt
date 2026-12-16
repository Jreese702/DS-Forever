package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * Map.lua mh1's diagnostics (a player, 2026-12-15: "I have the mini map disabled on the top screen but it still shows the layout of the
 * quest area on my top screen"; the user's pick: fix + log it). While the top-screen minimap is hidden, the map document carries mmk /
 * mmi (the mask / icon scale taken), mmg (the ring pictures taken, 0..3) and mmpb: how many times the add-on's post-hooks had to put
 * the transparent picture back after someone else set it, by setter (k = the mask, q / t / a = the quest / bonus-objective /
 * dig-site ring), out of a fight and in one (the "c" keys). [line] is one WCMAP log line for it; [Watch] says it only when it changes,
 * so the next report says which layer came back, and whether in a fight. No names, no positions.
 */
object MinimapHideLog {
    private val SETTERS = listOf("k" to "mask", "q" to "quest ring", "t" to "bonus ring", "a" to "dig ring")

    /** the line for map document [m]; "shown" while the minimap is not hidden by us (no mmk) */
    fun line(m: JSONObject): String {
        if (!m.has("mmk")) return "minimap hide: shown"
        val pb = m.optJSONObject("mmpb")
        val backs = if (pb == null) "put-backs unknown" else SETTERS.joinToString(", ", prefix = "put-backs ") { (k, name) ->
            "$name ${pb.optInt(k, 0)}/${pb.optInt(k + "c", 0)}"
        } + " (out/in fight)"
        return "minimap hide ${m.optString("mmv", "?").take(8)}: mask ${m.optInt("mmk", 0)} icons ${m.optInt("mmi", 0)} " +
            "rings ${m.optInt("mmg", 0)}/3, $backs"
    }

    /** says each changed [line] once */
    class Watch {
        private var said: String? = null

        /** the line when it differs from the last one said, else null */
        fun next(m: JSONObject): String? = line(m).takeIf { it != said }?.also { said = it }
    }
}

package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * fix/de-stuck (the user, 2026-12-08, on test 1611: "my disenchant button is suddenlyn not working most of the time, take a look"; their
 * pick: "Casts, then stuck"): ONE LOG READ SAYS WHY. The Disenchant grid's document carries `why` (Bags.lua bags-de6, DE.say): the last
 * press that was refused or went elsewhere - what happened (`k`: "refused-busy", "refused-loot", "loot-take", "wait-close", ...) and the
 * flags that decided it, by NAME only (`f`: "lootOpen lootMine owned empty", no item, no character). Each new one (`n`) is one WCDE line.
 */
object DeWhy {
    const val TAG = "WCDE"

    /** the WCDE line for the document's [why] when it is new against [seen] (its `n`), else null */
    fun line(why: JSONObject?, seen: Int): String? {
        if (why == null) return null
        val n = why.optInt("n", -1)
        if (n < 0 || n == seen) return null
        val k = why.optString("k").takeIf { it.isNotEmpty() } ?: "?"
        val f = why.optString("f").trim()
        val what = when {
            k == "loot-take" -> "press routed to loot (Loot All)"
            k == "wait-close" -> "press waits for the loot window to close (its disenchant then)"
            k == "loot-none" -> "press routed to loot, nothing to take"
            k == "loot-stale" -> "loot window never closed: no longer gates"
            k.startsWith("refused-") -> "press refused: ${k.removePrefix("refused-")}"
            else -> k
        }
        return "de $n: $what; flags: ${f.ifEmpty { "none" }}"
    }
}

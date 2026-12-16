package com.jrees.wowcompanion

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * THE LOOT TEST'S COUNT (feat/multi-radial-v2, 2026-11-13: the several spell radials come back without the cooldown sweep, and the user
 * loots 10+ times with spells on radials). Every "has been blocked" the game raised against a DS Forever add-on reaches the app as the
 * core's `cap` document's `hudBlocked` (ActionBar onBlocked: { ev = "blocked" | "forbidden", fn, who, n }, at most 20 a game session);
 * this keeps the run's totals for the problem report's settings: "Blocked actions this run: forbidden 0, blocked 0" or, with any,
 * "... forbidden 2, blocked 0 (last: WowCompanionSpells forbidden SetPreferredGamepadInteractTarget())". Pure enough for the tests.
 *
 * Issue 708: with any, the line also says when and in which room the first and the last came, and the top 3 functions by count
 * ("; first 10:33:01 in CHAT, last 10:40:12 in HOME; most: GetMOTD() 3, X() 1").
 */
object BlockTally {
    /** the add-on stops reporting after this many in one game session (a storm must not become a flush storm) */
    const val ADDON_CAP = 20

    @Volatile var forbidden = 0; private set
    @Volatile var blocked = 0; private set
    @Volatile private var last: String? = null
    @Volatile private var capped = false
    private var first: Pair<Long, String>? = null
    private var lastAt: Pair<Long, String>? = null
    private val byFn = LinkedHashMap<String, Int>()

    /** one `hudBlocked` object */
    @Synchronized fun note(o: JSONObject, room: String = "", atMs: Long = System.currentTimeMillis()) {
        val ev = o.optString("ev")
        when (ev) {
            "forbidden" -> forbidden++
            "blocked" -> blocked++
            else -> return
        }
        if (o.optInt("n", 0) >= ADDON_CAP) capped = true
        val who = o.optString("who").take(40)
        val fn = o.optString("fn").take(80)
        last = listOf(who, ev, fn).filter { it.isNotEmpty() }.joinToString(" ")
        val where = room.take(20).ifEmpty { "?" }
        if (first == null) first = atMs to where
        lastAt = atMs to where
        val key = fn.ifEmpty { "?" }
        if (byFn.size < 50 || key in byFn) byFn[key] = (byFn[key] ?: 0) + 1
    }

    @Synchronized fun reset() { forbidden = 0; blocked = 0; last = null; capped = false; first = null; lastAt = null; byFn.clear() }

    /** the report's line */
    @Synchronized fun line(): String {
        val more = if (capped) " (the add-on stops counting at $ADDON_CAP a session: maybe more)" else ""
        val tail = last?.let { " (last: $it)" } ?: ""
        return "Blocked actions this run: forbidden $forbidden, blocked $blocked$tail$more" + whenWhere()
    }

    /** issue 708: "; first <time> in <room>, last <time> in <room>; most: <fn> <n>, ..." (top 3), or "" with none */
    private fun whenWhere(): String {
        val f = first ?: return ""
        val l = lastAt ?: f
        val clock = SimpleDateFormat("HH:mm:ss", Locale.US)
        val top = byFn.entries.sortedByDescending { it.value }.take(3).joinToString(", ") { "${it.key} ${it.value}" }
        return "; first ${clock.format(Date(f.first))} in ${f.second}, last ${clock.format(Date(l.first))} in ${l.second}; most: $top"
    }
}

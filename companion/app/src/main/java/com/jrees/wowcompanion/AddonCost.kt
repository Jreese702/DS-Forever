package com.jrees.wowcompanion

import org.json.JSONObject
import java.util.Locale

/**
 * WHAT OUR ADD-ONS COST THE GAME'S MAIN THREAD, TEST BUILDS ONLY (feat/city-cpu; the owner, 2026-12-02: the Thor runs Stormwind at about
 * 20 fps, the game's main thread at 86 % of the prime core and the processor about 56 % busy; "Are we able to move our addons off the
 * main core?" - no, the game runs every add-on's Lua on that thread - then "Sure" to a readout of our add-ons' cost).
 *
 * The Hub's "acost" document (Hub hub93, every 10 s: the game's own read-only add-on profiler, RecentAverageTime, in microseconds per
 * frame) is kept here, and every [WINDOW_MS] ONE line goes into the game folder's Logs/LastSession/mem.txt beside the perf lines
 * ([MemWatch.note]: mem.txt through GameMemLog, mem.log and WCMEM's logcat too):
 *   "addon cost 30 s: total 2.41 ms/frame of 48.7 ms; WowCompanionHub 0.62, WowCompanion 0.55, Polestar 0.40, ..., others 0.69 (3 reads)"
 * - the window's documents averaged; ours (WowCompanion*) first by cost, then Polestar, QuestieDB, Spoken, Manners, then "others";
 * - the game without the profiler (an older client; "na"): ONE line per game run, "addon cost: the game has no add-on profiler".
 * A release build: nothing kept, nothing written. Pure but for the sink ([note]) and the flag ([testBuild]).
 */
object AddonCost {
    const val WINDOW_MS = 30_000L
    /** a document older than this at the window's end is not counted (the game paused, a loading screen) */
    const val STALE_MS = 45_000L
    /** the families shown by name after ours (the Hub sums each family's folders) */
    val FAMILIES = listOf("Polestar", "QuestieDB", "Spoken", "Manners")

    /** the test-build flag (the off-device tests set their own) */
    @Volatile var testBuild: () -> Boolean = { ThirdPartyAddons.testBuild() }
    /** the sink: MemWatch.note - WCMEM's logcat, mem.log (the problem report) and mem.txt (GameMemLog), written on WCMEM's own thread */
    internal var note: (String) -> Unit = { MemWatch.note(it) }

    /** one document: µs per frame */
    data class Read(val atMs: Long, val total: Long, val frame: Long?, val each: Map<String, Long>, val others: Long)

    private val reads = ArrayList<Read>()
    @Volatile private var windowStart = -1L
    @Volatile private var naSaid = false
    /** the last line written (the tests; a band readout could show it) */
    @Volatile var last: String = ""
        private set

    /** a new game run: nothing kept */
    @Synchronized fun reset() { reads.clear(); windowStart = -1L; naSaid = false; last = "" }

    /** the document [msg] parsed, null = not one ("na" or no total) */
    fun parse(msg: JSONObject, nowMs: Long): Read? {
        if (msg.optInt("na", 0) == 1 || !msg.has("tot")) return null
        val each = HashMap<String, Long>()
        msg.optJSONObject("a")?.let { a -> for (k in a.keys()) { val v = a.optLong(k, -1L); if (v >= 0) each[k] = v } }
        val fr = msg.optLong("fr", -1L).takeIf { it > 0 }
        return Read(nowMs, msg.optLong("tot", 0L).coerceAtLeast(0L), fr, each, msg.optLong("oth", 0L).coerceAtLeast(0L))
    }

    /** the Hub's "acost" document (the reader's thread): kept; a line when the window is full */
    @Synchronized fun onDoc(msg: JSONObject, nowMs: Long = System.currentTimeMillis()) {
        if (!runCatching { testBuild() }.getOrDefault(false)) return
        if (msg.optInt("na", 0) == 1) {
            if (!naSaid) { naSaid = true; say("addon cost: the game has no add-on profiler (C_AddOnProfiler)") }
            return
        }
        val r = parse(msg, nowMs) ?: return
        if (windowStart < 0) windowStart = nowMs
        reads += r
        if (nowMs - windowStart < WINDOW_MS) return
        val fresh = reads.filter { nowMs - it.atMs <= STALE_MS }
        reads.clear()
        windowStart = nowMs
        line(fresh, WINDOW_MS)?.let { say(it) }
    }

    private fun say(l: String) { last = l; runCatching { note(l) } }

    /** THE LINE, pure: [rs] averaged; null = none */
    fun line(rs: List<Read>, windowMs: Long): String? {
        if (rs.isEmpty()) return null
        val n = rs.size
        fun avg(v: Long) = v.toDouble() / n / 1000.0
        val total = avg(rs.sumOf { it.total })
        val frames = rs.mapNotNull { it.frame }
        val names = rs.flatMap { it.each.keys }.toSet()
        val each = names.associateWith { k -> avg(rs.sumOf { it.each[k] ?: 0L }) }
        val ours = each.filterKeys { it.startsWith("WowCompanion") }.entries.sortedByDescending { it.value }
        val fams = FAMILIES.mapNotNull { f -> each[f]?.let { f to it } }
        val rest = each.filterKeys { !it.startsWith("WowCompanion") && it !in FAMILIES }.values.sum()
        val others = avg(rs.sumOf { it.others }) + rest
        val parts = ours.map { "${it.key} ${ms(it.value)}" } + fams.map { "${it.first} ${ms(it.second)}" } + "others ${ms(others)}"
        val of = if (frames.isEmpty()) "" else " of ${"%.1f".format(Locale.US, frames.sum().toDouble() / frames.size / 1000.0)} ms"
        return "addon cost ${windowMs / 1000} s: total ${ms(total)} ms/frame$of; ${parts.joinToString(", ")} ($n reads)"
    }

    private fun ms(v: Double) = "%.2f".format(Locale.US, v)
}

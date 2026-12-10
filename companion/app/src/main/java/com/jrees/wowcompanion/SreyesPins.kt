package com.jrees.wowcompanion

import android.content.SharedPreferences

/**
 * BOSS PINS ON SANTIAGO REYES'S MAPS (feat/forever-dungeon-art). His maps ([SreyesMaps]) carry no world box, so each boss stands on a
 * DEFAULT spot read off his picture ([DEFAULTS]). Placing pins by hand (the 2026-12-09 edit mode) is GONE (feat/dungeon-journal; the
 * user, 2026-12-10: "in the maps why can we still place bosses?"; their pick: remove it - the Place bosses button and Y go away, pins
 * sit on the default spots, spots a player already moved are kept): [Store] only READS the spots a player placed before, kept per
 * dungeon as FRACTIONS of his picture (0..1 across, 0..1 down) in the app's own private preferences (file [PREFS]); nothing writes
 * them any more.
 *
 * No pin sits on his watermark or credits: every spot is clamped ([clamp]) inside the picture's painted frame and out of the boxes
 * that hold his watermark text ([marks]), with a pin's radius to spare. The credit line under his map is ours and outside the picture.
 */
object SreyesPins {
    const val PREFS = "sreyes_pins"
    /** a box of fractions of his picture: [l, r) across, [t, b) down */
    data class Box(val l: Double, val t: Double, val r: Double, val b: Double) {
        fun has(x: Double, y: Double) = x >= l && x < r && y >= t && y < b
        fun grow(m: Double) = Box(l - m, t - m, r + m, b + m)
    }
    /** inside his painted frame (the carved border and the torn edge): a pin never sits on it */
    val FRAME = Box(0.035, 0.055, 0.965, 0.945)
    /** a pin's radius, as a fraction (the page draws his 3000 x 2000 picture about 1000 px wide: a 9 px disc) */
    const val PIN_R = 0.012
    /** his watermark: "<map> - World of Warcraft Forever / Recreation created by Santiago Reyes - 2026 - Atlas de Azeroth: Forever"
     *  with his round mark, at the bottom right of every map (read off each picture, 2026-12-09) */
    val MARK_BOTTOM_RIGHT = Box(0.60, 0.875, 1.0, 1.0)
    /** the Wetlands map carries the watermark a second time at the top left */
    val MARK_TOP_LEFT = Box(0.0, 0.0, 0.37, 0.10)
    /** the watermark boxes of dungeon [id]'s map */
    fun marks(id: String): List<Box> = if (id == "wetdig") listOf(MARK_BOTTOM_RIGHT, MARK_TOP_LEFT) else listOf(MARK_BOTTOM_RIGHT)

    /** pure: the nearest spot to ([x], [y]) inside [FRAME] and off every watermark of [id], a pin's radius clear */
    fun clamp(id: String, x: Double, y: Double): Pair<Double, Double> {
        var px = x.coerceIn(FRAME.l + PIN_R, FRAME.r - PIN_R)
        var py = y.coerceIn(FRAME.t + PIN_R, FRAME.b - PIN_R)
        for (m0 in marks(id)) {
            val m = m0.grow(PIN_R)
            if (!m.has(px, py)) continue
            // out by the shortest way that stays inside the frame
            val outs = listOf(m.l - 1e-6 to py, m.r to py, px to m.t - 1e-6, px to m.b)
                .filter { (ox, oy) -> ox in (FRAME.l + PIN_R)..(FRAME.r - PIN_R) && oy in (FRAME.t + PIN_R)..(FRAME.b - PIN_R) }
            val best = outs.minByOrNull { (ox, oy) -> (ox - px) * (ox - px) + (oy - py) * (oy - py) } ?: continue
            px = best.first; py = best.second
        }
        return px to py
    }

    /**
     * DEFAULT SPOTS (the user, 2026-12-09: "can you just pin the bosses for me based on dungeon journal?"): where each boss stands on
     * his picture, as fractions of it; a spot the player placed by hand before (the edit mode is gone) overrides a boss's.
     * Boss spots checked against the community DungeonJournal add-on.
     * City of Dalaran: his map is the city above; Atrexis the Grave Knight and Lyn the Ignored are in the Underbelly below it, which
     * his map does not show, so they have no default (no pin).
     */
    val DEFAULTS: Map<String, Map<String, Pair<Double, Double>>> = mapOf(
        "lordaeron" to mapOf(
            "Witherfang" to (0.7048 to 0.3690), "The Baron" to (0.6157 to 0.6504), "Viktor the Vile" to (0.3768 to 0.6652),
            "The Abandoned" to (0.4194 to 0.5248), "Bjork" to (0.3458 to 0.2202), "Rath'mael" to (0.4604 to 0.6215),
            "Lordaeron Captain" to (0.5006 to 0.3006)),
        "thanes" to mapOf(
            "Faldrim Anvilmar" to (0.5099 to 0.6682), "Magmatus" to (0.7482 to 0.4781), "Plunder" to (0.5109 to 0.5154),
            "Durgen Dirgehammer" to (0.5093 to 0.1703)),
        "dalaran" to mapOf(
            "Mana Devourer" to (0.4163 to 0.7309), "Fel Ancient" to (0.5140 to 0.5493), "Unstable Sentinel" to (0.6148 to 0.4131),
            "Arcanic Enigma" to (0.6693 to 0.5036), "Arcane Anomaly" to (0.5274 to 0.8438), "Shade of the Archmage" to (0.5201 to 0.2404)),
        "wetdig" to mapOf(
            "Saltspine" to (0.5503 to 0.3616), "Shadetooth" to (0.2989 to 0.4942), "Relic Guardian" to (0.3245 to 0.6875),
            "Highland Horror" to (0.0824 to 0.4059)),
    )
    /** the way in, where his map shows it (Dalaran's is in the Underbelly: none) */
    val ENTRANCES: Map<String, Pair<Double, Double>> = mapOf(
        "lordaeron" to (0.6124 to 0.2144), "thanes" to (0.5110 to 0.9442), "wetdig" to (0.8888 to 0.2583))
    /** [id]'s default spots, clamped as every spot is */
    fun defaultsOf(id: String): Map<String, Pair<Double, Double>> = DEFAULTS[id].orEmpty().mapValues { (_, p) -> clamp(id, p.first, p.second) }
    /** [id]'s entrance, clamped (null: none on his map) */
    fun entrance(id: String): Pair<Double, Double>? = ENTRANCES[id]?.let { clamp(id, it.first, it.second) }

    /** the bosses of [names] with no spot in [placed] */
    fun unplaced(names: List<String>, placed: Map<String, Pair<Double, Double>>): Int = names.count { it !in placed }

    /** where the spots placed before live: the app's own key-value store (the device's private preferences; a map in the tests) */
    interface Kv { fun get(k: String): String? }
    class PrefsKv(private val p: SharedPreferences) : Kv {
        override fun get(k: String) = p.getString(k, null)
    }

    /** the spots, per dungeon: boss name -> (x, y) fractions of his picture: the [defaults], each overridden by one the player placed
     *  before the edit mode went (read only) */
    class Store(private val kv: Kv, private val defaults: (String) -> Map<String, Pair<Double, Double>> = ::defaultsOf) {
        private val cache = HashMap<String, Map<String, Pair<Double, Double>>>()
        /** the player's own (placed before) spots only, clamped as every spot is */
        fun own(id: String): Map<String, Pair<Double, Double>> = cache.getOrPut(id) {
            decode(kv.get(key(id))).mapValues { (_, p) -> clamp(id, p.first, p.second) }
        }
        /** every spot shown: the defaults, the player's own over them */
        fun of(id: String): Map<String, Pair<Double, Double>> = defaults(id) + own(id)
        private fun key(id: String) = "pins.$id"
        companion object {
            private const val SEP = '\u001F'
            /** the stored form (the edit mode's; kept for the tests that stand in for a player's old spots) */
            fun encode(m: Map<String, Pair<Double, Double>>) = m.entries.joinToString("\n") { (n, p) -> "$n$SEP${p.first}$SEP${p.second}" }
            fun decode(s: String?): Map<String, Pair<Double, Double>> = s.orEmpty().lines().mapNotNull { l ->
                val f = l.split(SEP)
                if (f.size != 3) null else {
                    val x = f[1].toDoubleOrNull(); val y = f[2].toDoubleOrNull()
                    if (x == null || y == null || x !in 0.0..1.0 || y !in 0.0..1.0) null else f[0] to (x to y)
                }
            }.toMap()
        }
    }
}

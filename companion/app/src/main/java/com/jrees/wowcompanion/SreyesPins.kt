package com.jrees.wowcompanion

import android.content.SharedPreferences

/**
 * BOSS PINS ON SANTIAGO REYES'S MAPS, PLACED BY HAND (feat/forever-dungeon-art; the user's pick, 2026-12-09: "I place them by hand").
 * His maps ([SreyesMaps]) carry no world box, so the app cannot place a boss on them; the player does: the page's edit mode ([Editor])
 * picks a boss from the list and drops it on the map, by touch (drag) or controller (A picks, the D-pad / left stick moves, A drops,
 * B cancels; X resets the dungeon, after a yes).
 *
 * Each spot is kept per dungeon as FRACTIONS of his picture (0..1 across, 0..1 down), so it stays put at any size the page draws it,
 * in the app's own private preferences ([Store], file [PREFS]): no game file, no add-on file is written.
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
     * his picture, as fractions of it; the player's own hand-placed spot overrides a boss's, and Reset returns to these.
     * Boss spots checked against the community DungeonJournal add-on.
     * City of Dalaran: his map is the city above; Atrexis the Grave Knight and Lyn the Ignored are in the Underbelly below it, which
     * his map does not show, so they have no default (the player may still place them).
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

    /** where the spots live: the app's own key-value store (the device's private preferences; a map in the tests) */
    interface Kv { fun get(k: String): String?; fun put(k: String, v: String); fun remove(k: String) }
    class PrefsKv(private val p: SharedPreferences) : Kv {
        override fun get(k: String) = p.getString(k, null)
        override fun put(k: String, v: String) { p.edit().putString(k, v).apply() }
        override fun remove(k: String) { p.edit().remove(k).apply() }
    }

    /** the spots, per dungeon: boss name -> (x, y) fractions of his picture: the [defaults], each overridden by the player's own */
    class Store(private val kv: Kv, private val defaults: (String) -> Map<String, Pair<Double, Double>> = ::defaultsOf) {
        private val cache = HashMap<String, Map<String, Pair<Double, Double>>>()
        /** the player's own (hand-placed) spots only */
        fun own(id: String): Map<String, Pair<Double, Double>> = cache.getOrPut(id) { decode(kv.get(key(id))) }
        /** every spot shown: the defaults, the player's own over them */
        fun of(id: String): Map<String, Pair<Double, Double>> = defaults(id) + own(id)
        fun put(id: String, boss: String, x: Double, y: Double) {
            val (cx, cy) = clamp(id, x, y)
            val m = own(id) + (boss to (cx to cy))
            cache[id] = m; kv.put(key(id), encode(m))
        }
        /** the player's spots of the dungeon gone: back to the defaults (its own reset; the other dungeons keep theirs) */
        fun reset(id: String) { cache[id] = emptyMap(); kv.remove(key(id)) }
        private fun key(id: String) = "pins.$id"
        companion object {
            private const val SEP = '\u001F'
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

    /**
     * THE EDIT MODE (pure: the pane draws it and feeds it presses, touches and the stick). Off: the page as before. On: the boss list
     * is the picker ([sel]); A picks ([carrying], the pin starts at its spot or the middle), the D-pad / stick / finger moves it, A (or
     * lifting the finger over the map) drops it and the next boss still to place is selected; B cancels a carried pin, else leaves
     * the edit mode. X asks to reset the dungeon ([confirmReset]); A yes, B no.
     */
    class Editor {
        var on = false; private set
        var id: String? = null; private set
        var sel = 0
        var carrying = false; private set
        var confirmReset = false; private set
        var x = 0.5; private set
        var y = 0.5; private set
        /** the carried pin follows a finger (not yet on the map: not drawn until it is) */
        var finger = false; private set
        var fingerOnMap = false; private set

        fun open(id: String, names: List<String>, store: Store) {
            on = true; this.id = id; carrying = false; confirmReset = false; finger = false
            sel = names.indexOfFirst { it !in store.of(id) }.coerceAtLeast(0)
        }
        fun close() { on = false; carrying = false; confirmReset = false; finger = false; fingerOnMap = false }

        /** one press; true = it was the edit mode's */
        fun key(k: String, names: List<String>, store: Store): Boolean {
            if (!on) return false
            val id = id ?: return false
            if (confirmReset) {
                when (k) { "PAD1" -> { store.reset(id); confirmReset = false; sel = 0 }; "PAD2" -> confirmReset = false }
                return true
            }
            if (carrying) {
                when (k) {
                    "PADDLEFT" -> move(-STEP, 0.0); "PADDRIGHT" -> move(STEP, 0.0)
                    "PADDUP" -> move(0.0, -STEP * ASPECT); "PADDDOWN" -> move(0.0, STEP * ASPECT)
                    "PAD1" -> drop(names, store)
                    "PAD2" -> { carrying = false; finger = false }
                }
                return true
            }
            when (k) {
                "PADDUP" -> if (names.isNotEmpty()) sel = (sel - 1).coerceAtLeast(0)
                "PADDDOWN" -> if (names.isNotEmpty()) sel = (sel + 1).coerceAtMost(names.size - 1)
                "PAD1" -> names.getOrNull(sel)?.let { pick(sel, it, store) }
                "PAD3" -> if (store.own(id).isNotEmpty()) confirmReset = true
                "PAD2", "PAD4" -> close()
            }
            return true
        }
        private fun pick(i: Int, name: String, store: Store) {
            val d = id ?: return
            sel = i; carrying = true; finger = false
            val at = store.of(d)[name] ?: clamp(d, 0.5, 0.5)
            x = at.first; y = at.second
        }
        private fun move(dx: Double, dy: Double) { val (cx, cy) = clamp(id ?: return, x + dx, y + dy); x = cx; y = cy }
        private fun drop(names: List<String>, store: Store) {
            val id = id ?: return
            names.getOrNull(sel)?.let { store.put(id, it, x, y) }
            carrying = false; finger = false; fingerOnMap = false
            // the next boss still to place (else the one after), ready for the next A
            val placed = store.of(id)
            sel = (names.indices.firstOrNull { it > sel && names[it] !in placed } ?: names.indices.firstOrNull { names[it] !in placed }
                ?: (sel + 1).coerceAtMost(names.size - 1)).coerceAtLeast(0)
        }
        /** the stick: a move of ([dx], [dy]) fractions (the pane turns its pixels into the picture's) */
        fun nudge(dx: Double, dy: Double) { if (on && carrying && !finger) move(dx, dy) }

        // touch: a finger down on a boss row (or on a placed pin) picks it; the pin follows the finger over the map; lifted over the
        // map it drops there, lifted off it the pick is cancelled
        fun touchPick(i: Int, names: List<String>, store: Store) {
            if (!on || confirmReset) return
            names.getOrNull(i)?.let { pick(i, it, store) }; finger = true; fingerOnMap = false
        }
        /** the finger at ([fx], [fy]) fractions of his picture, or off it (null) */
        fun touchMove(fx: Double?, fy: Double?) {
            if (!on || !carrying || !finger) return
            if (fx == null || fy == null) { fingerOnMap = false; return }
            val (cx, cy) = clamp(id ?: return, fx, fy); x = cx; y = cy; fingerOnMap = true
        }
        fun touchUp(names: List<String>, store: Store) {
            if (!on || !carrying || !finger) return
            if (fingerOnMap) drop(names, store) else { carrying = false; finger = false }
        }

        companion object {
            /** one D-pad press: 1 % of his picture across (the stick moves smoothly) */
            const val STEP = 0.01
            /** his pictures are 3 : 2: a step down covers the same distance on screen as a step across */
            const val ASPECT = 1.5
        }
    }
}

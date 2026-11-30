package com.jrees.wowcompanion

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * cpin1, THE CUSTOM PIN ON THE TOP-SCREEN COMPASS ([CustomPin]; the user, 2026-11-30: "Yes, add it"): while the pin is the focus, the
 * add-on's compass (Trail.lua C.targets) leads to it - its arrow and distance, the add-on's own frames only (no user waypoint, no
 * super-track, no CVar). The app says it on Map.lua's pad row "pnav", after Polestar's 38 (Map.lua WC.cpin):
 *   38, 13, m1, m2, m3, x1, x2, x3, y1, y2, y3   the pin: its uiMapID ([PolestarNav.mapDigits]) and its spot on that map, three base-36
 *                                                 digits each, n / 46655 * 3 - 1 (-1..2: a spot past the map's edge too)
 *   38, 15                                       keep (every [KEEP_EVERY_MS]; Map.lua forgets it after 60 s with no word)
 *   38, 14                                       none: cleared, reached or unfocused (said once)
 * Pure: [tick] answers the taps; the host sends them as Polestar's (spaced, never inside another batch).
 */
class CustomPinTell {
    /** what the compass should show: the pin's map and spot */
    data class Want(val map: Int, val x: Double, val y: Double)

    private var sent: Want? = null
    private var keepAt = 0L

    /** the taps for [want] (null: no focused pin) at [nowMs], empty = nothing to say */
    fun tick(want: Want?, nowMs: Long): List<Int> {
        val s = sent
        if (want == null) {
            if (s == null) return emptyList()
            sent = null
            return listOf(SAY, NONE)
        }
        if (s == null || s.map != want.map || abs(s.x - want.x) > SAME || abs(s.y - want.y) > SAME) {
            sent = want; keepAt = nowMs
            return listOf(SAY, SET) + PolestarNav.mapDigits(want.map) + digits3(want.x) + digits3(want.y)
        }
        if (nowMs - keepAt >= KEEP_EVERY_MS) { keepAt = nowMs; return listOf(SAY, KEEP) }
        return emptyList()
    }

    /** a send failed: the pin is said whole again next time */
    fun lost() { sent = null }

    companion object {
        const val SAY = PolestarNav.PS_SAY
        const val SET = 13
        const val NONE = 14
        const val KEEP = 15
        const val KEEP_EVERY_MS = PolestarNav.KEEP_EVERY_MS
        /** a spot this close to the one said is the same (1 / 46655 of the -1..2 range is 6.4e-5) */
        private const val SAME = 1e-5

        /** [v] in -1..2 as three base-36 digits (Map.lua: ((d1 * 36 + d2) * 36 + d3) / 46655 * 3 - 1) */
        fun digits3(v: Double): List<Int> {
            val n = (((v.coerceIn(-1.0, 2.0) + 1.0) / 3.0) * 46655.0).roundToInt().coerceIn(0, 46655)
            return listOf(n / 1296, n / 36 % 36, n % 36)
        }

        /** the compass's want for [pin]: only while it is the focus and has a map and a spot */
        fun want(pin: CustomPin.Pin?, focused: Boolean): Want? {
            val p = pin ?: return null
            if (!focused || p.map <= 0 || p.x.isNaN() || p.y.isNaN()) return null
            return Want(p.map, p.x, p.y)
        }
    }
}

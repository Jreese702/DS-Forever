package com.jrees.wowcompanion

import kotlin.math.max

internal object IndoorFloorBlend {
    /**
     * The floor picked by hand, as room [here] of [count] floors may use it (issue 741, 2026-12-21: a floor picked in one room was still
     * drawn in the next, and a room with fewer floors crashed the map): [level] only in the room it was picked in ([pinnedIn]) and only
     * while that room has it, else -1 = none. Never clamped: that would draw a floor nobody picked.
     */
    fun pinned(level: Int, pinnedIn: String, here: String, count: Int): Int =
        if (pinnedIn == here && level in 0 until count) level else -1

    inline fun atHeight(z: Float, count: Int, zlo: (Int) -> Float, zhi: (Int) -> Float): FloatArray {
        if (!z.isFinite() || count == 0) return floatArrayOf(-1f, -1f, 0f)
        // Check the complete stair gap before choosing the nearest floor band.
        for (i in 0 until count - 1) {
            val lower = zhi(i)
            val upper = zlo(i + 1)
            if (upper > lower && z > lower && z < upper) {
                val t = (((z - lower) / (upper - lower) - 0.35f) / 0.4f).coerceIn(0f, 1f)
                return floatArrayOf(i.toFloat(), (i + 1).toFloat(), t * t * (3f - 2f * t))
            }
        }
        var best = 0
        var distance = Float.MAX_VALUE
        for (i in 0 until count) {
            val d = max(max(zlo(i) - z, z - zhi(i)), 0f)
            if (d < distance) { distance = d; best = i }
        }
        return floatArrayOf(best.toFloat(), best.toFloat(), 0f)
    }
}

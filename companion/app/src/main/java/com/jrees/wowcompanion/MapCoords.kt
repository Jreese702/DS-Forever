package com.jrees.wowcompanion

/** MAP COORDINATES (issue 761): the usual "52.2, 32.0", 0 to 100 across and down the zone's map; Home's full map says the character's */
object MapCoords {
    /** null = no place on this map (not said, or off its edge) */
    fun words(x: Float, y: Float): String? =
        if (x.isNaN() || y.isNaN() || x !in 0f..1f || y !in 0f..1f || (x == 0f && y == 0f)) null
        else String.format(java.util.Locale.US, "%.1f, %.1f", x * 100f, y * 100f)
}

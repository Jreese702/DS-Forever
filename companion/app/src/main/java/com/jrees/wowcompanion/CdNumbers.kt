package com.jrees.wowcompanion

import kotlin.math.ceil

/**
 * COOLDOWN NUMBERS (the user, 2026-12-05: "We need to add a setting to show cooldown numbers on both the tap to cast bar and action bar.
 * My preference is that it hides but others may want it"): Settings > Controller > Buttons "Cooldown numbers" ([CastSettings.cdNumbers],
 * OFF by default). While it is on, a button that is cooling down wears the time left in the middle of its icon - on the bottom screen's
 * tap-to-cast bar ([CastStripView]) and the controller bar's band ([CastView]: Home, the Controller room, single screen mode's bars); the
 * add-on draws the same on its top-screen bar and Wings (ActionBar nbar42, told by PadMap m221's fourth-page codes 35 / 36).
 *
 * THE WORDS (the add-on's NB.cdnValue / NB.cdnText are the same rule): whole seconds rounded up; from 60 s the minutes rounded up ("1m",
 * "2m"); nothing for the GCD (a cooldown of [GCD_S] or less in all) or when nothing is left. The strings are made once each and kept, so a
 * redraw allocates nothing; the number rides the sweep's own redraws (no frame is added for it), so it changes at most once a second.
 */
object CdNumbers {
    /** a cooldown this long or shorter in all is the GCD's: no number */
    const val GCD_S = 1.5
    /** the most minutes written (a longer cooldown says this many) */
    const val MAX_MIN = 999

    /** the value shown for [leftS] seconds left of a [totalS] second cooldown: 0 = none, n > 0 = n seconds, n < 0 = -n minutes */
    fun value(leftS: Double, totalS: Double): Int {
        if (!(leftS > 0.0) || !(totalS > GCD_S)) return 0
        val s = ceil(leftS)
        if (s >= 60.0) return -minOf(MAX_MIN, ceil(leftS / 60.0).toInt())
        return s.toInt()
    }

    private val secs = arrayOfNulls<String>(60)
    private var mins: Array<String?>? = null

    /** [value]'s words ("12", "2m"), each made once; null for 0 */
    fun text(v: Int): String? = when {
        v == 0 -> null
        v > 0 -> { val i = minOf(v, 59); secs[i] ?: i.toString().also { secs[i] = it } }
        else -> {
            val m = minOf(-v, MAX_MIN)
            val a = mins ?: arrayOfNulls<String>(MAX_MIN + 1).also { mins = it }
            a[m] ?: "${m}m".also { a[m] = it }
        }
    }

    /** the words for [leftS] of [totalS] seconds, or null ([value] then [text]) */
    fun words(leftS: Double, totalS: Double): String? = text(value(leftS, totalS))
}

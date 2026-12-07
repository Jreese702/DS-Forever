package com.jrees.wowcompanion

import org.json.JSONObject
import java.util.Locale

/**
 * BUTTON MODES, THE ROOM'S VALUES (feat/button-modes: PadMap m226, Book b101; the user, 2026-12-06: "I want to set eat main button to
 * trigger on tap or release like with the jump, I want an option to change hold to cast to be double tap to cast and then a option to
 * set the hold or double tap gap time. Each of these settings should be on the button menu on the right in the controller menu for each
 * button"). Pure. A place's hold entry carries its own settings ([Mode]: the padmap's `h` / `hc` fm / dt / hn / dw); the Controller
 * room's three chips step them and send one value with Book's fourth-page code 37 ([PadMapModel.holdModeCells]):
 *  - 1 / 2 the main action On release / On press (none = as before: the Jump on the press, every other kept press on its release)
 *  - 3 / 4 the second action Hold / Double tap
 *  - 5-9 the hold's own looks 2-6 (0.2 - 1.0 s; none = Settings' hold time)
 *  - 10-19 the double tap's window, [WINDOWS] (none = 300 ms)
 */
object ButtonModes {
    const val V_RELEASE = 1
    const val V_PRESS = 2
    const val V_HOLD = 3
    const val V_DOUBLE = 4
    /** the hold's looks 2..6 = values 5..9 */
    const val V_LOOKS_0 = 5
    const val LOOKS_MIN = 2
    const val LOOKS_MAX = 6
    /** the double tap's windows (ms) = values 10..19 */
    const val V_WINDOW_0 = 10
    val WINDOWS = intArrayOf(150, 200, 250, 300, 350, 400, 500, 600, 800, 1000)
    const val WINDOW_DEFAULT = 300

    /** [fm] "p" On press / "r" On release / null as before; [dt] the second action on a double tap; [hn] the hold's own looks; [dw]
     *  the double tap's window (ms) */
    data class Mode(val fm: String? = null, val dt: Boolean = false, val hn: Int? = null, val dw: Int? = null)

    /** a hold entry's settings from its padmap object, null = none */
    fun parse(o: JSONObject?): Mode? {
        if (o == null) return null
        val fm = o.optString("fm", "").takeIf { it == "p" || it == "r" }
        val dt = o.optInt("dt", 0) == 1 || o.optBoolean("dt", false)
        val hn = o.optInt("hn", 0).takeIf { it in LOOKS_MIN..LOOKS_MAX }
        val dw = o.optInt("dw", 0).takeIf { it in WINDOWS }
        if (fm == null && !dt && hn == null && dw == null) return null
        return Mode(fm, dt, hn, dw)
    }

    /** the main fires on the press (the Jump's as before is the press: [jump] = the place is the game's own Jump button) */
    fun onPress(m: Mode?, jump: Boolean): Boolean = when (m?.fm) { "p" -> true; "r" -> false; else -> jump }
    fun window(m: Mode?): Int = m?.dw ?: WINDOW_DEFAULT
    fun looks(m: Mode?, settingsLooks: Int): Int = m?.hn ?: settingsLooks.coerceIn(LOOKS_MIN, LOOKS_MAX)

    /** the main chip's next value */
    fun mainNext(m: Mode?, jump: Boolean): Int = if (onPress(m, jump)) V_RELEASE else V_PRESS
    /** the second chip's next value */
    fun secondNext(m: Mode?): Int = if (m?.dt == true) V_HOLD else V_DOUBLE
    /** the time chip's next value: the double tap's next window, else the hold's next look count (round to the first) */
    fun timeNext(m: Mode?, settingsLooks: Int): Int {
        if (m?.dt == true) {
            val i = WINDOWS.indexOf(window(m))
            return V_WINDOW_0 + (if (i < 0) WINDOWS.indexOf(WINDOW_DEFAULT) else (i + 1) % WINDOWS.size)
        }
        val n = looks(m, settingsLooks) + 1
        return V_LOOKS_0 + ((if (n > LOOKS_MAX) LOOKS_MIN else n) - LOOKS_MIN)
    }
    /** the time chip's word: the hold's time ((looks - 1) x 0.2 s: the clock's first look may come at once) or the window */
    fun timeWord(m: Mode?, settingsLooks: Int): String {
        if (m?.dt == true) {
            val ms = window(m)
            return String.format(Locale.US, if (ms % 100 == 0) "%.1f s" else "%.2f s", ms / 1000.0)
        }
        return String.format(Locale.US, "%.1f s", (looks(m, settingsLooks) - 1) * 0.2)
    }

    /** value [v] on [m] (the room's echo until the add-on's padmap says it) */
    fun apply(m: Mode?, v: Int): Mode? {
        val b = m ?: Mode()
        val out = when (v) {
            V_RELEASE -> b.copy(fm = "r")
            V_PRESS -> b.copy(fm = "p")
            V_HOLD -> b.copy(dt = false)
            V_DOUBLE -> b.copy(dt = true)
            in V_LOOKS_0..(V_LOOKS_0 + LOOKS_MAX - LOOKS_MIN) -> b.copy(hn = v - V_LOOKS_0 + LOOKS_MIN)
            in V_WINDOW_0 until (V_WINDOW_0 + WINDOWS.size) -> b.copy(dw = WINDOWS[v - V_WINDOW_0])
            else -> return m
        }
        return out.takeIf { it != Mode() }
    }
}

package com.jrees.wowcompanion

import android.content.Context
import android.content.SharedPreferences
import kotlin.math.roundToInt

/**
 * SMART GRAPHICS' PRESETS (the user, 2026-12-02: "the smart mode settings are too complicated for me. I need you to simplify it majorly. I
 * want smart graphics to just have 2 options. Open world / City. under those options I want some presets where you help me detirmine the
 * best settings (targetfps and render scale minimum) for various FPS milestones that give it that Performance Vs Quality Scale ... if
 * you decide to put concrete numbers in place then that also needs to be affected by the current frame generation settings. we need to
 * do this for both the Thor and the Retroid duo"; the picks: 5 steps, the numbers MEASURED on both devices, the old detailed controls
 * gone from the menu - /fsg in the game still reaches everything).
 *
 * ONE TABLE: device (Thor / Duo) x frame generation (off / on) x place (Open world / City) x 5 steps -> (the fps the player SEES, the
 * lowest render scale %). PLACEHOLDER NUMBERS until the measure mode's files (SmartGraphicsMenu.measure, test builds) replace them.
 *
 * WHAT GOES TO THE GAME ([resolve]): Forever Smart Graphics' target is the GAME's frame rate. With frame generation on the game draws one
 * frame in [multiplier] of those shown (x2: half), so the target is shown / multiplier (never under its 20). With smart mode OFF the
 * launcher's frame limit caps the GAME's frames (FrameGen: "with frame generation on, the lsfg-vk layer takes it as its base fps ... 40 x2
 * = 80 shown"), so the target never passes the limit, and the shown fps never passes limit x multiplier (the step then shows what it can
 * really reach). WHILE SMART MODE IS ON the frame limit is ignored entirely (the user's pick, 2026-12-02: "Ignore the limit"): the steps
 * are the table's own.
 *
 * The device: an AYN that is not the Thor Lite = the Thor's table; everything else (the Retroid Pocket Duo, any unknown device, the Thor
 * Lite's weaker Adreno 650) = the Duo's table, the safer one. Each row's step is kept in the app's "fsgpresets" prefs; Balanced the default.
 */
object SmartPresets {
    enum class Device(val key: String) { THOR("thor"), DUO("duo") }
    enum class Place(val key: String, val label: String) { OPEN_WORLD("ow", "Open world"), CITY("city", "City") }

    /** one step: the fps the player sees and the lowest render scale % */
    data class Step(val shownFps: Int, val floor: Int)

    /** what one row sends: [shown] the fps on its button, [target] Smart Graphics' target (the game's fps), [floor] its lowest render % */
    data class Sent(val shown: Int, val target: Int, val floor: Int)

    const val STEPS = 5
    /** Balanced */
    const val DEFAULT_STEP = 2
    /** Performance (max low settings) .. Quality (closest to off) */
    val NAMES = listOf("Performance", "Smooth", "Balanced", "Sharp", "Quality")
    /** Forever Smart Graphics' own bounds (Smart.SetTarget 20-240, SetFloor 0.33-1.0) */
    const val TARGET_MIN = 20
    const val TARGET_MAX = 240
    const val FLOOR_MIN = 33
    const val FLOOR_MAX = 100

    private fun row(vararg p: Int): List<Step> = p.toList().chunked(2).map { Step(it[0], it[1]) }

    /** PLACEHOLDERS (2026-12-02), to be replaced by measurements: shown fps / lowest render %, Performance first */
    private val TABLE: Map<Triple<Device, Boolean, Place>, List<Step>> = mapOf(
        Triple(Device.THOR, false, Place.OPEN_WORLD) to row(60, 33, 50, 45, 45, 60, 40, 75, 30, 90),
        Triple(Device.THOR, false, Place.CITY) to row(45, 33, 40, 40, 35, 50, 30, 65, 30, 80),
        Triple(Device.THOR, true, Place.OPEN_WORLD) to row(60, 45, 60, 60, 50, 75, 45, 90, 40, 100),
        Triple(Device.THOR, true, Place.CITY) to row(60, 33, 50, 45, 45, 60, 40, 75, 30, 90),
        Triple(Device.DUO, false, Place.OPEN_WORLD) to row(45, 33, 40, 40, 35, 50, 30, 65, 30, 80),
        Triple(Device.DUO, false, Place.CITY) to row(30, 33, 30, 40, 30, 50, 25, 60, 20, 75),
        Triple(Device.DUO, true, Place.OPEN_WORLD) to row(60, 33, 50, 45, 45, 60, 40, 75, 30, 90),
        Triple(Device.DUO, true, Place.CITY) to row(45, 33, 40, 40, 35, 50, 30, 65, 30, 80),
    )

    /** the table's row for [device], frame generation [fg], [place]: five steps */
    fun steps(device: Device, fg: Boolean, place: Place): List<Step> = TABLE.getValue(Triple(device, fg, place))

    /** step [i] (clamped to 0..4) */
    fun step(device: Device, fg: Boolean, place: Place, i: Int): Step = steps(device, fg, place)[i.coerceIn(0, STEPS - 1)]

    /**
     * WHAT A STEP SENDS, pure: [fg] frame generation on with [multiplier] (2-4), [limit] the launcher's frame limit on the game's frames
     * (0 = Off), [smart] Smart Graphics' smart mode on. Smart mode on: the limit is ignored entirely (the user's pick, 2026-12-02: "Ignore
     * the limit"). Smart mode off: the shown fps is capped at what the limit lets through (limit x multiplier with generation on). The
     * target is the game's fps (shown / multiplier with generation on), never above a counted limit and never under Smart Graphics' 20
     */
    fun resolve(device: Device, fg: Boolean, multiplier: Int, limit: Int, place: Place, i: Int, smart: Boolean = false): Sent {
        val s = step(device, fg, place, i)
        val m = if (fg) multiplier.coerceIn(2, 4) else 1
        val limit = if (smart) 0 else limit
        val cap = if (limit > 0) limit * m else Int.MAX_VALUE
        val shown = minOf(s.shownFps, cap)
        var target = (shown.toFloat() / m).roundToInt()
        if (limit > 0) target = minOf(target, limit)
        target = target.coerceIn(TARGET_MIN, TARGET_MAX)
        return Sent(shown, target, s.floor.coerceIn(FLOOR_MIN, FLOOR_MAX))
    }

    /** the device's table: an AYN that is not the Thor Lite = the Thor; everything else (the Duo, unknown, the Lite) = the Duo's */
    fun device(manufacturer: String?, lite: Boolean): Device =
        if (manufacturer.orEmpty().trim().equals("AYN", ignoreCase = true) && !lite) Device.THOR else Device.DUO

    /** this device's table */
    fun deviceNow(): Device = device(android.os.Build.MANUFACTURER, runCatching { DeviceTier.isLite() }.getOrDefault(false))

    /** the measure files' device word: thor / duo (a Retroid) / other (the Duo's table, its own files) */
    fun fileDevice(manufacturer: String?, brand: String?, lite: Boolean): String = when {
        device(manufacturer, lite) == Device.THOR -> "thor"
        listOf(manufacturer, brand).any { it.orEmpty().contains("retroid", ignoreCase = true) } -> "duo"
        else -> "other"
    }

    // ---------------------------------------------------------------- the rows' steps (prefs)

    private var prefs: SharedPreferences? = null
    /** the tests' own steps (no prefs) */
    private val mem = HashMap<Place, Int>()
    private val watchers = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    fun init(c: Context) {
        if (prefs == null) prefs = c.applicationContext.getSharedPreferences("fsgpresets", Context.MODE_PRIVATE)
    }

    /** [place]'s step now (Balanced until picked) */
    fun chosen(place: Place): Int =
        (prefs?.getInt("step_" + place.key, DEFAULT_STEP) ?: mem[place] ?: DEFAULT_STEP).coerceIn(0, STEPS - 1)

    /** the player's pick: kept, then every watcher (SmartGraphicsMenu sends it) */
    fun choose(place: Place, i: Int) {
        val v = i.coerceIn(0, STEPS - 1)
        val p = prefs
        if (p != null) p.edit().putInt("step_" + place.key, v).apply() else mem[place] = v
        for (w in watchers) runCatching { w() }
    }

    /** [f] on every pick; the returned function removes it */
    fun onChange(f: () -> Unit): () -> Unit { watchers += f; return { watchers -= f } }

    /** the tests: forget the steps (a test's prefs-less run) */
    fun reset() { mem.clear(); prefs = null; watchers.clear() }
}

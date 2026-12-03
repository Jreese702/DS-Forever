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
 * ONE TABLE: device (Thor / Duo) x frame generation (off / on) x place (Open world / City) x 6 steps -> (the fps the player SEES, the
 * lowest render scale %). The numbers came from test builds' Measure this spot (gone since fix/fsg-six-steps; the Duo's City rows are
 * still placeholders).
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
 *
 * THE THOR HAS NO CITY ROW (feat/city-cpu; the owner, 2026-12-02: "having a city distinction doesn't have any noticable improvement. We
 * can remove those options and add a comment to the code for thor"): ONE row of six steps that applies everywhere ([rows]); the City
 * lookups give the same row ([steps]) and the menu sends the same pair for both ([chosenFor]), so the add-on applies it in cities too.
 * The Duo keeps both rows (its city numbers are not measured yet). The Thor's measured frame rates (Measure this spot, test build, the
 * game's own GetFramerate, median) at render scale 100 / 90 / 75 / 60 / 50 / 40 / 33 %:
 *   Stormwind,  frame generation off: 18.9, 17.3, 20.9, 22.2, 20.9, 20.9, 21.0
 *   Stormwind,  frame generation on:  17.0, 19.2, 20.2, 21.2, 19.7, 18.7, 19.0  (the game's main thread at 86 % of the prime core)
 *   open world, frame generation off: 50.3, 50.3, 60.7, 63.2, 63.2, 64.3, 64.3
 *   open world, frame generation on:  47.5, 51.6, 56.3, 60.5, 64.7, 64.9, 68.0
 * Stormwind is CPU-bound: the render scale changes nothing there (~20 fps from 100 % to 33 %), so a city row could only lose picture.
 * In the open world the gain stops at 50-60 %: under that the CPU is the limit again (63-64 fps), so no Thor step goes under 50 %.
 * The frame limit still caps every step while smart mode is off ([resolve]).
 */
object SmartPresets {
    enum class Device(val key: String) { THOR("thor"), DUO("duo") }
    enum class Place(val key: String, val label: String) { OPEN_WORLD("ow", "Open world"), CITY("city", "City") }

    /** one step: the fps the player sees and the lowest render scale % */
    data class Step(val shownFps: Int, val floor: Int)

    /** what one row sends: [shown] the fps on its button, [target] Smart Graphics' target (the game's fps), [floor] its lowest render % */
    data class Sent(val shown: Int, val target: Int, val floor: Int)

    const val STEPS = 6
    /** Balanced */
    const val DEFAULT_STEP = 2
    /** the sixth, right-most step: the lowest render scale 100 % */
    const val NATIVE = 5
    /**
     * Performance (max low settings) .. Native (render scale never under 100 %: the game drawn at the screen's own, native size - the
     * word says what the step does, where "Full" would leave "full what?")
     */
    val NAMES = listOf("Performance", "Smooth", "Balanced", "Sharp", "Quality", "Native")
    /** Forever Smart Graphics' own bounds (Smart.SetTarget 20-240, SetFloor 0.33-1.0) */
    const val TARGET_MIN = 20
    const val TARGET_MAX = 240
    const val FLOOR_MIN = 33
    const val FLOOR_MAX = 100

    private fun row(vararg p: Int): List<Step> = p.toList().chunked(2).map { Step(it[0], it[1]) }

    /**
     * shown fps / lowest render %, Performance first. THE THOR'S (one row, everywhere; the measurements above): each step's fps is one
     * the open world held at its lowest render scale - frame generation off: 60 at 50-60 % (63.2 measured), 55 at 75 % (60.7), 50 at
     * 90 %, 95 % and 100 % (50.3 at both 90 and 100); on (the fps SHOWN, twice the game's): 120 at 60 % (60.5), 110 at 75 % (56.3), 100
     * at 90 % (51.6), 95 at 90 %, 95 % and 100 % (47.5 at 100). The Duo's open world rows: measured 2026-12-03 (below); its City rows:
     * PLACEHOLDERS until measured.
     *
     * SIX STEPS (fix/fsg-six-steps; the user, 2026-12-03: "for all of them I want a 6th right most option where renderscale minimum is at
     * 100%"): the sixth, [NATIVE], is every row's lowest render scale 100 % with the fps the device holds THERE (the measured 100 % value;
     * the Duo's City a conservative placeholder). Each row's six (shown fps, floor) are distinct and ordered: the fps never rises and the
     * floor never falls from Performance to Native. Where the old fifth already sat at 100 % (the Thor: 45 / 100 and 90 / 100; the Duo's
     * open world: 25 / 100 and 50 / 100) it moved under the new sixth: the Thor's Quality to 95 % at the 100 % fps (both neighbours
     * measured it: 50.3 at 90 and 100 % with frame generation off, 47.5-51.6 with it on), its Sharp on to 95 / 90 (game 47.5 against
     * 51.6 measured); the Duo's Quality to 90 % (25.6 off, 27.9 x2 = 55 on). Steps 0-4 keep their names, so a step kept by a
     * five-step build ("fsgpresets" 0-4) still names the same place on the scale.
     */
    private val TABLE: Map<Triple<Device, Boolean, Place>, List<Step>> = mapOf(
        Triple(Device.THOR, false, Place.OPEN_WORLD) to row(60, 50, 60, 60, 55, 75, 50, 90, 50, 95, 50, 100),
        Triple(Device.THOR, true, Place.OPEN_WORLD) to row(120, 60, 110, 75, 100, 90, 95, 90, 95, 95, 95, 100),
        // the Duo's open world MEASURED 2026-12-03 (test build 1561, Measure this spot, the game's fps by render scale): frame generation
        // off at map 1424: 100 % 25.1, 90 25.6, 75 28.3, 60 29.8, 50 32.8, 40 32.0, 33 33.8 (processor-bound below ~50 %); on (x2) at map
        // 1439: 100 % 25.8, 90 27.9, 75 30.8, 60 34.1, 50 36.3, 40 40.4 (the 33 % step cut by a place change) - shown = twice those
        // frame generation off measured again 2026-12-03 08:37 (test build 1570, Elwynn, map 1429): 100 % 21.4, 90 22.2, 75 23.0,
        // 60 26.7, 50 28.5, 40 30.3, 33 33.2 - the lower of the two runs sets the row
        Triple(Device.DUO, false, Place.OPEN_WORLD) to row(33, 33, 28, 50, 26, 60, 23, 75, 22, 90, 21, 100),
        // the Duo's City with frame generation off MEASURED 2026-12-03 08:35 (test build 1570, Stormwind, map 1453): the game's fps by
        // render scale 100 % 11.8, 90 12.0, 75 12.2, 60 12.7, 50 13.5, 40 13.8, 33 14.2 - processor-bound: every step sits under Smart
        // Graphics' own minimum target 20, so the row says 20 and in the city only the step's lowest render scale differs
        Triple(Device.DUO, false, Place.CITY) to row(20, 33, 20, 40, 20, 50, 20, 60, 20, 75, 20, 100),
        Triple(Device.DUO, true, Place.OPEN_WORLD) to row(80, 40, 72, 50, 68, 60, 60, 75, 55, 90, 50, 100),
        // the Duo's City with frame generation on MEASURED 2026-12-03 08:33 (test build 1570, Stormwind, map 1453, x2): the game's fps by
        // render scale 100 % 11.0, 90 11.4, 75 11.9, 60 12.8, 50 13.4, 40 13.1, 33 12.9 - processor-bound: under 50 % nothing is gained,
        // so no step goes under 50 %; shown = twice those (Smart Graphics' own minimum target 20 lifts the game's target there)
        Triple(Device.DUO, true, Place.CITY) to row(26, 50, 25, 60, 23, 75, 22, 90, 22, 95, 22, 100),
    )

    /** the rows the menu shows on [device]: the Thor ONE (everywhere: no city row), the Duo both */
    fun rows(device: Device): List<Place> = if (device == Device.THOR) listOf(Place.OPEN_WORLD) else Place.values().toList()

    /** the place whose row and step [place] uses on [device]: on the Thor the one row for every place */
    fun rowFor(device: Device, place: Place): Place = if (place in rows(device)) place else Place.OPEN_WORLD

    /** the table's row for [device], frame generation [fg], [place]: six steps (the Thor's City = its one row) */
    fun steps(device: Device, fg: Boolean, place: Place): List<Step> = TABLE.getValue(Triple(device, fg, rowFor(device, place)))

    /** step [i] (clamped to 0..[STEPS] - 1: a five-step build's 0-4 stay where they were) */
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

    /** the step [place] uses on [device]: the Thor's City takes its one row's step (a City pick kept from before is not used) */
    fun chosenFor(device: Device, place: Place): Int = chosen(rowFor(device, place))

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

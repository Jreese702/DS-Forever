package com.jrees.wowcompanion

import java.util.Locale

/**
 * WHAT A GAME START CHOSE AND HOW THE FRAMES WENT, on the generic Adreno 7xx profile (the owner, 2026-12-01, on the Retroid Pocket
 * Duo's Adreno 722: "its running on the retroid pocket duo technically but its not great. anything we can do to help performance?";
 * the picked symptoms: low fps all the time, stutters, slow loading). The first read of the Duo could not say which profile, BCn mode,
 * render size, frame limit or lighter-mode state the game ran with, nor how the frames went. Now:
 *
 * - at each game start, ONE line per choice ([startLines]) into WCMEM (logcat) and mem.log (the problem report carries it: the Duo's
 *   logcat is small and kept little of ours), never repeated within the start;
 * - every [WINDOW_MS] while frames come, ONE frame line ([summary]: average fps, the 1% low, the worst frame, hitches over
 *   [HITCH_MS]) from the launcher's own frame counter (FrameRating's frame-time histogram, already kept for every frame: the line
 *   only subtracts two copies of it), the same sinks;
 * - the problem report's "GPU and container" section shows this start's lines, the last frame line and the run's lowest one.
 *
 * [enabled] is set by the launcher's GPU profile pick: the generic Adreno 7xx profile only, so every Thor's logs and work are as before.
 * Pure but for the sinks ([note]).
 */
object PerfDiag {
    /** on the generic Adreno 7xx profile (WoWForeverScreen's GPU profile pick); false on every Thor: nothing here runs there */
    @Volatile var enabled = false

    /** a frame line per this much frame time */
    const val WINDOW_MS = 30_000L
    /** a window longer than this (the game paused, the screen off) is dropped, not summarised: its average would mislead */
    const val STALE_MS = 90_000L
    /** a frame this long or longer is a hitch (a visible stutter at any rate the game runs at) */
    const val HITCH_MS = 50

    /** the sinks: WCMEM's logcat and mem.log (the off-device tests swap it) */
    internal var note: (String) -> Unit = { MemWatch.note(it) }

    /** this start's lines ([startLines]), the last frame line, the run's lowest-average frame line (the report) */
    @Volatile var started: List<String> = emptyList()
        private set
    @Volatile var lastFrames: String = ""
        private set
    @Volatile var lowestFrames: String = ""
        private set
    @Volatile private var lowestAvg = Double.MAX_VALUE

    /** the run's frame lines forgotten (a new game start; the tests) */
    fun resetFrames() { lastFrames = ""; lowestFrames = ""; lowestAvg = Double.MAX_VALUE }

    /**
     * the start's lines, one per choice: the profile and its driver; whether the phone's driver samples BC textures; the BCn mode the
     * container asks the Wrapper for; the render size; the frame limit; the lighter-mode state. [bcHint] = what the launcher could learn
     * about BC on the phone's driver (null = nothing).
     */
    fun startLines(profile: String, driver: String, bcHint: String?, bcn: String, renderLines: Int, renderPicked: Boolean, screen: String,
                   fpsLimit: Int, light8: Boolean, lowMemGraphics: Boolean, lighterSetting: Boolean, pageOut: Boolean,
                   totalMb: Long): List<String> = listOf(
        "perf start: profile $profile; driver $driver",
        "perf start: textureCompressionBC " + (bcHint ?: "not readable by the launcher (the Wrapper decides per format inside the game)"),
        "perf start: BCn " + bcnWords(bcn),
        "perf start: render size ${renderLines}p (${if (renderPicked) "the player's pick" else "the default"}), container screen $screen",
        "perf start: frame limit " + (if (fpsLimit <= 0) "Off" else "$fpsLimit fps"),
        "perf start: light8 ${onOff(light8)} (RAM $totalMb MB), low-memory graphics ${onOff(lowMemGraphics)}, " +
            "lighter mode setting ${onOff(lighterSetting)}, compress idle memory ${onOff(pageOut)}",
    )

    /** the container's bcnEmulation value in words */
    fun bcnWords(bcn: String): String = when (bcn) {
        "none" -> "native (emulation none: the driver samples BC1-BC7)"
        "auto" -> "emulation auto (WRAPPER_EMULATE_BCN 3: formats the driver cannot sample are transcoded on the CPU)"
        "full" -> "emulation full (every BC format transcoded)"
        else -> "emulation $bcn"
    }

    private fun onOff(b: Boolean) = if (b) "on" else "off"

    /** this start's lines: kept for the report and noted once each (nothing when not [enabled]) */
    fun start(lines: List<String>) {
        if (!enabled) return
        started = lines
        resetFrames()
        for (l in lines) runCatching { note(l) }
    }

    /**
     * THE FRAME LINE, pure: [prev] and [cur] are copies of FrameRating's frame-time histogram (index = ms between two frames, the last
     * index = that or longer) at the window's two ends, [windowMs] the frame time between them. Null = no frame in the window.
     * "perf frames 30 s: avg 27.4 fps, 1% low 14 fps (71 ms), worst 200+ ms, 6 hitches over 50 ms (822 frames)"
     */
    fun summary(prev: IntArray, cur: IntArray, windowMs: Long): String? {
        val n = minOf(prev.size, cur.size)
        if (n == 0 || windowMs <= 0) return null
        val d = IntArray(n) { (cur[it] - prev[it]).coerceAtLeast(0) }
        val frames = d.sum().toLong()
        if (frames == 0L) return null
        val avg = frames * 1000.0 / windowMs
        val p99 = percentileMs(d, frames, 0.99)
        val worst = d.indices.last { d[it] > 0 }
        val hitches = (HITCH_MS.coerceAtMost(n - 1) until n).sumOf { d[it] }
        val cap = n - 1
        fun ms(v: Int) = if (v >= cap) "$cap+ ms" else "$v ms"
        val low = if (p99 <= 0) "1% low - (under 1 ms)" else "1% low ${(1000 / p99)} fps (${ms(p99)})"
        return "perf frames ${windowMs / 1000} s: avg ${"%.1f".format(Locale.US, avg)} fps, $low, worst ${ms(worst)}, " +
            "$hitches hitches over $HITCH_MS ms ($frames frames)"
    }

    /** the frame time (ms) at [p] of [frames] in the histogram [d] */
    fun percentileMs(d: IntArray, frames: Long, p: Double): Int {
        val target = kotlin.math.ceil(p * (frames - 1)).toLong()
        var counted = 0L
        for (ms in d.indices) { counted += d[ms]; if (counted > target) return ms }
        return d.size - 1
    }

    /** the average fps a frame line says (the lowest one is kept for the report); null = not a frame line */
    fun avgOf(line: String): Double? = Regex("""avg ([0-9.]+) fps""").find(line)?.groupValues?.get(1)?.toDoubleOrNull()

    /**
     * one window's end (FrameRating, on the thread that counts frames, every [WINDOW_MS] at most): the line, noted and kept. A window
     * over [STALE_MS] is dropped. Cheap: two small arrays subtracted; the note's file write runs on WCMEM's own thread.
     */
    fun frames(prev: IntArray, cur: IntArray, windowMs: Long) {
        if (!enabled || windowMs > STALE_MS) return
        val l = summary(prev, cur, windowMs) ?: return
        lastFrames = l
        avgOf(l)?.let { a -> if (a < lowestAvg) { lowestAvg = a; lowestFrames = l } }
        runCatching { note(l) }
    }

    /** the report's lines (the "GPU and container" section): empty when not [enabled] */
    fun reportLines(): List<String> = if (!enabled) emptyList() else
        started + listOfNotNull(lastFrames.takeIf { it.isNotEmpty() }?.let { "last: $it" },
            lowestFrames.takeIf { it.isNotEmpty() }?.let { "lowest this run: $it" })
}

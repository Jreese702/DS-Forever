package com.jrees.wowcompanion

import android.graphics.Color
import android.os.SystemClock
import org.json.JSONObject

/**
 * THE BREATH BAR (Hub hub81; the user on test 1545: "The breath bar when underwater is showing on the top screen. It should show below
 * the cast and swing bar and flash the bottom screen red when below 25%"). The game's mirror timers - BREATH, EXHAUSTION (fatigue) and
 * FEIGNDEATH - as the add-on's "mirror" document carries them: per timer its value and max (ms), its scale (the value's change per ms:
 * -1 draining, positive refilling), paused, and the game's own label ("Breath"). The game's own frames leave the top screen while the app
 * drives; [BreathBarView] draws the bar right under the cast and swing bars (Home on the bottom screen; single screen mode: under our top
 * cast bar, the document's `cb`), and [BreathEdgeView] pulses the screen's edges red while breath or fatigue is under [LOW] (25 %).
 *
 * Pure: the parse, the value moved on by the scale between documents, the colours, the time's words, the low test, the slide's ease.
 * [Live] holds what the last current document said (main thread) and tells its watchers.
 */
object MirrorTimers {
    enum class Kind { BREATH, EXHAUSTION, FEIGNDEATH, OTHER }

    /** one timer as the document said it at [at] (uptime ms): [value] / [max] ms, [scale] per ms, [paused], [label] (the game's) */
    data class Timer(val name: String, val kind: Kind, val value: Long, val max: Long, val scale: Float, val paused: Boolean,
                     val label: String?, val at: Long)

    /** single screen mode: our top cast bar's box on the top screen (1080-line px of a [sw] x [sh] screen) */
    data class Cb(val x: Int, val y: Int, val w: Int, val h: Int, val sw: Int, val sh: Int)

    /** what one document said: the timers (breath first) and the top cast bar's box (single screen mode), the game's frames hidden */
    data class State(val timers: List<Timer>, val cb: Cb?, val hid: Boolean, val at: Long) {
        companion object { val NONE = State(emptyList(), null, false, 0L) }
    }

    /** under this share of its max, breath and fatigue flash the screen's edges */
    const val LOW = 0.25f
    /** the slide in / out (ms) */
    const val SLIDE_MS = 240L
    /** a document this old with a timer still running is stale (the add-on resyncs every 5 s): the bar goes */
    const val STALE_MS = 16_000L

    fun kindOf(name: String): Kind = when (name) {
        "BREATH" -> Kind.BREATH
        "EXHAUSTION" -> Kind.EXHAUSTION
        "FEIGNDEATH" -> Kind.FEIGNDEATH
        else -> Kind.OTHER
    }

    /** the add-on's "mirror" document at [now] (uptime ms); null = not one */
    fun parse(msg: JSONObject, now: Long): State? {
        if (msg.optString("type") != "mirror") return null
        val out = ArrayList<Timer>()
        val k = msg.optJSONArray("k")
        if (k != null) for (i in 0 until k.length()) {
            val o = k.optJSONObject(i) ?: continue
            val name = o.optString("t").takeIf { it.isNotEmpty() } ?: continue
            val max = o.optLong("m", 0L)
            if (max <= 0L) continue
            val v = o.optLong("v", 0L).coerceIn(0L, max)
            val s = o.optDouble("s", -1.0).let { if (it.isNaN() || it.isInfinite()) -1.0 else it }.toFloat()
            val label = o.optString("l").takeIf { it.isNotBlank() }
            out += Timer(name, kindOf(name), v, max, s, o.optInt("p", 0) == 1, label, now)
        }
        out.sortBy { it.kind.ordinal }
        val cb = msg.optJSONObject("cb")?.let { c ->
            val w = c.optInt("w", 0); val h = c.optInt("h", 0)
            if (w <= 0 || h <= 0) null
            else Cb(c.optInt("x", 0), c.optInt("y", 0), w, h, c.optInt("W", 1920).coerceAtLeast(1), c.optInt("H", 1080).coerceAtLeast(1))
        }
        return State(out, cb, msg.optInt("hid", 0) == 1, now)
    }

    /** [t]'s value at [now] (ms): moved on by its scale unless paused, kept inside 0 .. max */
    fun valueAt(t: Timer, now: Long): Long {
        if (t.paused) return t.value
        val dt = (now - t.at).coerceAtLeast(0L)
        return (t.value + t.scale * dt).toLong().coerceIn(0L, t.max)
    }

    /** its share of the max at [now], 0..1 */
    fun frac(t: Timer, now: Long): Float = (valueAt(t, now).toFloat() / t.max).coerceIn(0f, 1f)

    /** breath and fatigue under [LOW] flash the edges (feign death never does) */
    fun low(t: Timer, now: Long): Boolean = (t.kind == Kind.BREATH || t.kind == Kind.EXHAUSTION) && frac(t, now) < LOW
    fun anyLow(s: State, now: Long): Boolean = s.timers.any { low(it, now) }

    /**
     * fix/breath-bar (the user, 2026-12-01: "When going under water it flashes at 0 seconds for a bit before starting its normal timer"):
     * [next] as it may be shown after [prev] - a timer that comes in at 0 (an older add-on's first read on MIRROR_TIMER_START's own frame,
     * a secret or unknown value read as 0) is left out until a document says it has time left; one already shown with time left keeps its
     * 0 (drowning). Nothing of a timer that never had a real value is ever drawn: no "0:00" first, no red edges for it.
     */
    fun settle(prev: State, next: State): State {
        if (next.timers.none { it.value <= 0L }) return next
        val known = prev.timers.filter { it.value > 0L }.map { it.name }.toSet()
        val keep = next.timers.filter { it.value > 0L || it.name in known }
        return if (keep.size == next.timers.size) next else next.copy(timers = keep)
    }

    /** the timers still to draw at [now] (none once the document is stale) */
    fun shown(s: State, now: Long): List<Timer> = if (s.timers.isEmpty() || now - s.at > STALE_MS) emptyList() else s.timers

    /** the time left as the game counts it: m:ss of the value at a drain of one second a second (a refill: the breath held) */
    fun timeText(t: Timer, now: Long): String {
        val secs = ((valueAt(t, now) + 999L) / 1000L).toInt()
        return "%d:%02d".format(secs / 60, secs % 60)
    }

    /** the game's label, else our own word for the kind */
    fun label(t: Timer): String = t.label ?: when (t.kind) {
        Kind.BREATH -> Tr.t("Breath")
        Kind.EXHAUSTION -> Tr.t("Fatigue")
        Kind.FEIGNDEATH -> Tr.t("Feign Death")
        Kind.OTHER -> t.name
    }

    /** the fill's tint: blue for breath, yellow-orange for fatigue, grey for feign death (the game's own MirrorTimerColors) */
    fun color(k: Kind): Int = when (k) {
        Kind.BREATH -> Color.rgb(0, 128, 255)
        Kind.EXHAUSTION -> Color.rgb(255, 178, 0)
        Kind.FEIGNDEATH -> Color.rgb(160, 160, 160)
        Kind.OTHER -> Color.rgb(160, 160, 160)
    }

    /** the slide's ease (0 gone .. 1 in) */
    fun ease(k: Float): Float { val t = k.coerceIn(0f, 1f); return 1f - (1f - t) * (1f - t) * (1f - t) }

    /** the slide's state: [k] eases toward 1 while something shows, toward 0 after (its own clock) */
    class Slide {
        var k = 0f; private set
        private var lastAt = -1L
        /** one frame at [now]: true while it still moves */
        fun step(on: Boolean, now: Long): Boolean {
            val dt = if (lastAt < 0L) 0L else (now - lastAt).coerceIn(0L, 100L)
            lastAt = now
            val d = dt.toFloat() / SLIDE_MS
            k = if (on) (k + d).coerceAtMost(1f) else (k - d).coerceAtLeast(0f)
            return if (on) k < 1f else k > 0f
        }
        fun set(v: Float) { k = v.coerceIn(0f, 1f) }
    }

    /** what the last current document said (main thread); the views watch it */
    object Live {
        var state: State = State.NONE; private set
        private val watchers = ArrayList<() -> Unit>()
        fun watch(f: () -> Unit) { if (f !in watchers) watchers += f }
        fun unwatch(f: () -> Unit) { watchers -= f }
        /** the add-on's document; false when it was not one */
        fun onDoc(msg: JSONObject, now: Long = SystemClock.uptimeMillis()): Boolean {
            val s = parse(msg, now) ?: return false
            set(settle(state, s))                                        // fix/breath-bar: no 0 before the first real value
            return true
        }
        fun set(s: State) {
            state = s
            for (w in watchers.toList()) w()
        }
        fun clear() = set(State.NONE)
    }
}

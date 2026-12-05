package com.jrees.wowcompanion

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * THE APP DRAWS BOTH HALVES: THE SEAM'S PATH (feat/app-wings; the user, 2026-12-05: "The transition effect is still jank. Sometimes it
 * looks smoother but half the time the top slides up then the bottom ... I want the icons to literally look like they shift from the exact
 * spots and size of the bottom screen to the top. Part of this problem is the icons used for the bottom and top are still different?"; the
 * pick "App draws both"). The two screens as ONE physical surface: millimetres, x right from the line both screens are centred on, y UP
 * from the top screen's bottom edge; the bottom screen hangs under it past the hinge ([Screens.hinge], LoadingMath.HINGE's 140 top px).
 *
 * ONE PIECE'S WAY UP ([Path]): it leaves its exact spot on the band (the bottom screen's pixels, the band's own size in mm) riding the
 * band - straight up, the band's own curve ([TopSlide.UP] over [Motion.TOP_SLIDE_UP], mm for mm: [bandPx]) - until the band's last pixel
 * has left the bottom screen ([handMs], TopSlide.BAND_EXIT_MS), then goes on along a curve with a vertical start (no corner) and a vertical
 * arrival (the Wings rise into place) to its spot on the top screen (the add-on's plan: [WingsPlan]), parametrised by ARC LENGTH, so the
 * speed along it is the motion's own: the band's at the hand, then a cubic ease ([restS]) that starts at exactly that speed (the 11-23
 * ruling "EVEN the slide speed at the seam": no kink anywhere, the hinge crossed at the seam's speed) and lands with no speed. The size
 * stays the band's in mm the whole way (both screens' pixel pitch counted: [Screens.pb] / [Screens.pt]) and eases to the spot's size only
 * once its centre is on the top screen ([sTop]): the L / R plates and the ZL / ZR chips to [TRIG_K] (0.75, ActionBar nbar18), a solve
 * under k 1 to its k. The way down is the same path backwards on the same clock ([TopWings]: one sigma, ms on the way up's time axis).
 *
 * Pure (no Android types): the plain JVM tests pin the continuity, the even speed, the sizes in mm and the triggers' easing.
 */
object WingsSeam {
    /** the bottom panel's mm a px (the Thor's 3.92" 1240 x 1080: TopSlide.BAND_TOP_PX's 0.06055) */
    const val PB = 0.06055
    /** the top panel's mm a px (the Thor's 6" 1920 x 1080: 0.06918) */
    const val PT = 0.06918
    /** the hinge between the two panels' lit areas: LoadingMath.HINGE (140 top px, the boot swirl's one canvas behind both screens) */
    const val HINGE_MM = 140.0 * PT
    /** the L / R plates and the ZL / ZR chips on the top screen (ActionBar NB.TOP.TRIG_K, nbar18: "About a quarter smaller") */
    const val TRIG_K = 0.75
    /** the curve's control arm, a share of the straight line from the hand to the spot (both ends vertical) */
    const val ARM = 0.42
    /** samples of the curve's arc-length table */
    const val SAMPLES = 64
    /** the rest's time after the hand: an even brake from the seam's speed (2 x the rest's length over that speed), never over
     *  [REST_MAX_MS] (never a half-second slide: a longer way speeds up past the seam first, then brakes - [restS]) */
    const val REST_MAX_MS = 160.0

    /** the two panels: their sizes (px), their pitches (mm a px) and the hinge (mm) */
    class Screens(val bw: Double, val bh: Double, val tw: Double, val th: Double,
                  val pb: Double = PB, val pt: Double = PT, val hinge: Double = HINGE_MM)

    /** a bottom-screen point (px) in mm */
    fun bottomMm(s: Screens, x: Double, y: Double): DoubleArray = doubleArrayOf((x - s.bw / 2.0) * s.pb, -s.hinge - y * s.pb)
    /** a top-screen point (px) in mm */
    fun topMm(s: Screens, x: Double, y: Double): DoubleArray = doubleArrayOf((x - s.tw / 2.0) * s.pt, (s.th - y) * s.pt)
    /** a point in mm on the top screen's pixels */
    fun mmTop(s: Screens, x: Double, y: Double): DoubleArray = doubleArrayOf(x / s.pt + s.tw / 2.0, s.th - y / s.pt)

    // ---------------------------------------------------------------- the band's law (HomeView's own: TopSlide.kAt band, up)

    /** when the band's last pixel leaves the bottom screen (ms into its slide, ~230): the hand */
    val handMs: Double get() = TopSlide.BAND_EXIT_MS
    /** the band's rise (bottom px) [ms] into its up-slide of [travel] px */
    fun bandPx(ms: Double, travel: Double): Double = travel * TopSlide.cubicD(ms / Motion.TOP_SLIDE_UP, TopSlide.UP)
    /** the band's speed (bottom px a ms) [ms] in, a 1 ms difference (as the add-on works it) */
    fun bandV(ms: Double, travel: Double): Double = bandPx(ms + 0.5, travel) - bandPx(ms - 0.5, travel)
    /** the ms into the up-slide at which the band has risen [px] (0 .. [Motion.TOP_SLIDE_UP]) */
    fun bandMs(px: Double, travel: Double): Double {
        if (px <= 0.0 || travel <= 0.0) return 0.0
        if (px >= travel) return Motion.TOP_SLIDE_UP.toDouble()
        var lo = 0.0; var hi = Motion.TOP_SLIDE_UP.toDouble()
        repeat(50) { val m = (lo + hi) / 2; if (bandPx(m, travel) < px) lo = m else hi = m }
        return (lo + hi) / 2
    }

    // ---------------------------------------------------------------- one piece's path

    /**
     * one piece's way: from [start] (l, t, r, b in bottom px: its box on the band at rest) to its spot centred on ([endX], [endY]) in top
     * px, [endW] x [endH] mm there; [travel] = the band's whole rise (bottom px: its rest top less its away top)
     */
    class Path(val scr: Screens, start: FloatArray, endX: Double, endY: Double, val endW: Double, val endH: Double, val travel: Double) {
        /** its size on the band (mm) */
        val w0: Double = (start[2] - start[0]) * scr.pb
        val h0: Double = (start[3] - start[1]) * scr.pb
        private val c0 = bottomMm(scr, (start[0] + start[2]) / 2.0, (start[1] + start[3]) / 2.0)
        /** the hand: how far the band has carried it when its last pixel leaves the bottom screen (mm) */
        val sHand: Double = bandPx(handMs, travel) * scr.pb
        private val q0x = c0[0]
        private val q0y = c0[1] + sHand
        private val e = topMm(scr, endX, endY)
        private val arm = max(1.0, hypot(e[0] - q0x, e[1] - q0y) * ARM)
        // the curve: q0, (q0x, q0y + arm), (ex, ey - arm), e - a vertical start and a vertical arrival
        private val tbl = DoubleArray(SAMPLES + 1)
        private val bez: Double
        init {
            var len = 0.0
            var px = q0x; var py = q0y
            for (i in 1..SAMPLES) {
                val u = i.toDouble() / SAMPLES
                val x = bx(u); val y = by(u)
                len += hypot(x - px, y - py); tbl[i] = len
                px = x; py = y
            }
            bez = len
        }
        private fun bx(u: Double): Double { val m = 1 - u; return m * m * m * q0x + 3 * m * m * u * q0x + 3 * m * u * u * e[0] + u * u * u * e[0] }
        private fun by(u: Double): Double { val m = 1 - u; return m * m * m * q0y + 3 * m * m * u * (q0y + arm) + 3 * m * u * u * (e[1] - arm) + u * u * u * e[1] }
        /** the whole way (mm) */
        val length: Double = sHand + bez
        /** the seam's speed (mm a ms): the band's at the hand */
        val vHand: Double = bandV(handMs, travel) * scr.pb
        /** the way after the hand (mm) and its time (ms): an even brake's, never over REST_MAX_MS */
        val rest: Double = max(0.0, bez)
        val restMs: Double = if (rest <= 1e-9 || vHand <= 1e-9) 0.0 else min(2.0 * rest / vHand, REST_MAX_MS)
        /** its whole way up (ms) */
        val totalMs: Double = handMs + restMs
        /** the arc length at which its centre reaches the top screen's bottom edge (its size eases from there) */
        val sTop: Double = run {
            if (q0y >= 0.0) sHand
            else {
                var lo = 0.0; var hi = 1.0
                if (e[1] <= 0.0) length
                else {
                    repeat(40) { val m = (lo + hi) / 2; if (by(m) < 0.0) lo = m else hi = m }
                    sHand + arcAt((lo + hi) / 2)
                }
            }
        }
        private fun arcAt(u: Double): Double {
            val f = (u * SAMPLES).coerceIn(0.0, SAMPLES.toDouble())
            val i = f.toInt().coerceAtMost(SAMPLES - 1)
            return tbl[i] + (tbl[i + 1] - tbl[i]) * (f - i)
        }
        /** the curve's parameter at arc length [a] after the hand */
        private fun uAt(a: Double): Double {
            if (a <= 0.0) return 0.0
            if (a >= bez) return 1.0
            var lo = 0; var hi = SAMPLES
            while (hi - lo > 1) { val m = (lo + hi) / 2; if (tbl[m] < a) lo = m else hi = m }
            val seg = tbl[hi] - tbl[lo]
            return (lo + if (seg > 1e-12) (a - tbl[lo]) / seg else 0.0) / SAMPLES
        }

        /** how far along (mm) it is [ms] into the way up: the band's law to the hand, then the cubic ease from the seam's speed */
        fun sAt(ms: Double): Double {
            if (ms <= 0.0) return 0.0
            if (ms <= handMs) return min(bandPx(ms, travel) * scr.pb, length)
            if (restMs <= 0.0) return length
            val u = ((ms - handMs) / restMs).coerceIn(0.0, 1.0)
            return sHand + restS(u, rest, vHand * restMs)
        }

        /** its centre (mm) at arc length [s] */
        fun centreAt(s: Double, out: DoubleArray) {
            if (s <= sHand) { out[0] = q0x; out[1] = c0[1] + max(0.0, s); return }
            val u = uAt(s - sHand)
            out[0] = bx(u); out[1] = by(u)
        }

        /** its size (mm) at arc length [s]: the band's until its centre is on the top screen, then eased to the spot's */
        fun sizeAt(s: Double, out: DoubleArray) {
            val f = if (s <= sTop || length - sTop <= 1e-9) 0.0 else ((s - sTop) / (length - sTop)).coerceIn(0.0, 1.0)
            val k = f * f * (3 - 2 * f)
            out[0] = w0 + (endW - w0) * k; out[1] = h0 + (endH - h0) * k
        }

        private val cBuf = DoubleArray(2)
        private val zBuf = DoubleArray(2)
        /**
         * its box on the top screen (l, t, r, b in top px) [ms] into the way up into [out]; false = no pixel of it on the top screen then
         * (still on the band, or in the hinge)
         */
        fun topBox(ms: Double, out: FloatArray): Boolean {
            val s = sAt(ms)
            centreAt(s, cBuf); sizeAt(s, zBuf)
            if (cBuf[1] + zBuf[1] / 2.0 <= 0.0) return false
            val c = mmTop(scr, cBuf[0], cBuf[1])
            val hw = zBuf[0] / scr.pt / 2.0; val hh = zBuf[1] / scr.pt / 2.0
            out[0] = (c[0] - hw).toFloat(); out[1] = (c[1] - hh).toFloat(); out[2] = (c[0] + hw).toFloat(); out[3] = (c[1] + hh).toFloat()
            return true
        }
    }

    /**
     * the way after the hand: [rest] mm in a time whose start speed times that time is [m0] (= the seam's speed x the rest's ms) - a cubic
     * Hermite from (0, speed) to ([rest], 0) at [u] (0..1). m0 = 2 x rest is the even brake; under it the piece speeds up past the seam
     * first, then brakes (never backwards while m0 <= 3 x rest: the ease's time is chosen so)
     */
    fun restS(u: Double, rest: Double, m0: Double): Double {
        val m = min(m0, 3.0 * rest)
        val u2 = u * u; val u3 = u2 * u
        return (u3 - 2 * u2 + u) * m + (-2 * u3 + 3 * u2) * rest
    }

    /** the latest end of the given paths' ways up (ms): the motion's whole length */
    fun totalMs(paths: Collection<Path>): Double = paths.maxOfOrNull { it.totalMs } ?: handMs

    /**
     * THE WAY DOWN'S HOLD (HomeView, the app's Wings): the band waits above the page until the motion's clock ([sigma], ms on the way up's
     * axis, running back) reaches the band's own end of the up-slide ([Motion.TOP_SLIDE_UP]) - then it comes down on the up curve
     * reversed ([TopSlide.kAt] app), so the band takes each piece over at the seam at the seam's speed
     */
    fun downHoldMs(sigma: Double): Long = max(0.0, sigma - Motion.TOP_SLIDE_UP).let { Math.round(it) }

    /** a difference under this (px) is no move (the tests' and the plan's tolerance) */
    fun near(a: Double, b: Double, eps: Double = 0.5): Boolean = abs(a - b) <= eps
}

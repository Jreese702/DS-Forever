package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * THE APP DRAWS BOTH HALVES, THE SEAM (feat/app-wings; the user's pick 2026-12-05 "App draws both": "I want the icons to literally look
 * like they shift from the exact spots and size of the bottom screen to the top"). Pure: WingsSeam's one path per piece on the two panels
 * as one surface in mm.
 *  - the band's law and its inverse (the clock HomeView's frames give TopWings);
 *  - one path: continuous (no jump anywhere), the band's own way to the hand, then the SAME speed past the seam (no kink), braking into
 *    its spot; never longer than the hand + REST_MAX_MS;
 *  - the size: the band's mm until its centre is on the top screen, then eased to the spot's (the triggers to TRIG_K 0.75); its last box
 *    exactly the plan's spot;
 *  - restS: the Hermite's ends, its start speed and never going back;
 *  - the way down: the hold until the clock is back at the band's end, and TopSlide.appDownK (the up curve backwards).
 */
class WingsSeamTest {
    private val scr = WingsSeam.Screens(1240.0, 1080.0, 1920.0, 1080.0)
    // the D-pad's diamond on the band at rest (bottom px) and the band's whole rise (its rest top 900 to its away top -180)
    private val dpad = floatArrayOf(100f, 920f, 350f, 1060f)
    private val travel = 1080.0
    private fun path(start: FloatArray = dpad, ex: Double = 610.0, ey: Double = 921.0, k: Double = 1.0, trig: Boolean = false): WingsSeam.Path {
        val w0 = (start[2] - start[0]) * WingsSeam.PB; val h0 = (start[3] - start[1]) * WingsSeam.PB
        val f = k * if (trig) WingsSeam.TRIG_K else 1.0
        return WingsSeam.Path(scr, start, ex, ey, w0 * f, h0 * f, travel)
    }

    @Test fun theBandsLawAndItsInverse() {
        assertEquals(0.0, WingsSeam.bandPx(0.0, travel), 1e-9)
        assertEquals(travel, WingsSeam.bandPx(Motion.TOP_SLIDE_UP.toDouble(), travel), 1e-6)
        for (ms in listOf(10.0, 60.0, 120.0, 200.0, 235.0)) {
            val px = WingsSeam.bandPx(ms, travel)
            assertEquals("bandMs inverts bandPx at $ms", ms, WingsSeam.bandMs(px, travel), 0.05)
        }
        assertEquals(0.0, WingsSeam.bandMs(-5.0, travel), 0.0)
        assertEquals(Motion.TOP_SLIDE_UP.toDouble(), WingsSeam.bandMs(travel + 3, travel), 0.0)
        assertEquals("the hand is the band's exit", TopSlide.BAND_EXIT_MS, WingsSeam.handMs, 0.0)
    }

    @Test fun mmOnBothPanels() {
        // the middles line up (the screens centred), the top's bottom edge is y 0, the bottom's top edge the hinge under it
        val t = WingsSeam.topMm(scr, 960.0, 1080.0)
        assertEquals(0.0, t[0], 1e-9); assertEquals(0.0, t[1], 1e-9)
        val b = WingsSeam.bottomMm(scr, 620.0, 0.0)
        assertEquals(0.0, b[0], 1e-9); assertEquals(-WingsSeam.HINGE_MM, b[1], 1e-9)
        val back = WingsSeam.mmTop(scr, 12.3, 45.6)
        val again = WingsSeam.topMm(scr, back[0], back[1])
        assertEquals(12.3, again[0], 1e-9); assertEquals(45.6, again[1], 1e-9)
    }

    @Test fun onePathIsContinuousAndEvenAtTheSeam() {
        val p = path()
        assertTrue("the way is longer than the ride with the band", p.length > p.sHand)
        assertTrue("never a half-second slide", p.totalMs <= WingsSeam.handMs + WingsSeam.REST_MAX_MS + 1e-9)
        // monotone along the way, no jump between two 0.5 ms samples beyond the fastest speed the way has
        var last = 0.0
        val c = DoubleArray(2); val cPrev = DoubleArray(2)
        p.centreAt(0.0, cPrev)
        var ms = 0.5
        var vMax = 0.0
        while (ms <= p.totalMs + 1.0) {
            val s = p.sAt(ms)
            assertTrue("never back at $ms", s >= last - 1e-9)
            vMax = maxOf(vMax, (s - last) / 0.5)
            p.centreAt(s, c)
            val step = Math.hypot(c[0] - cPrev[0], c[1] - cPrev[1])
            assertTrue("no jump at $ms ($step mm)", step <= (s - last) + 1e-6 + 0.02)
            cPrev[0] = c[0]; cPrev[1] = c[1]
            last = s; ms += 0.5
        }
        assertEquals("lands at its whole length", p.length, p.sAt(p.totalMs), 1e-6)
        // the seam: the speed just before the hand (the band's) equals the speed just after it (the rest's start)
        val h = WingsSeam.handMs
        val vIn = (p.sAt(h) - p.sAt(h - 0.25)) / 0.25
        val vOut = (p.sAt(h + 0.25) - p.sAt(h)) / 0.25
        assertEquals("even at the seam (${"%.4f".format(vIn)} / ${"%.4f".format(vOut)} mm a ms)", vIn, vOut, vIn * 0.03)
        assertEquals("the seam's speed is the band's", p.vHand, vIn, p.vHand * 0.03)
        // to the hand it rides the band: straight up, mm for mm
        p.centreAt(p.sAt(100.0), c)
        val c0 = DoubleArray(2); p.centreAt(0.0, c0)
        assertEquals(c0[0], c[0], 1e-9)
        assertEquals(WingsSeam.bandPx(100.0, travel) * WingsSeam.PB, c[1] - c0[1], 1e-9)
    }

    @Test fun theSizeStaysTheBandsThenEasesToTheSpot() {
        val p = path()
        val z = DoubleArray(2)
        // on the band and through the hinge: the band's mm exactly
        p.sizeAt(p.sTop * 0.999, z)
        assertEquals(p.w0, z[0], 1e-12); assertEquals(p.h0, z[1], 1e-12)
        p.sizeAt(0.0, z)
        assertEquals(p.w0, z[0], 1e-12)
        // the last box: the spot (centre, k 1 = the band's mm on the top panel's pixels)
        val box = FloatArray(4)
        assertTrue(p.topBox(p.totalMs, box))
        assertEquals(610.0, (box[0] + box[2]) / 2.0, 0.01); assertEquals(921.0, (box[1] + box[3]) / 2.0, 0.01)
        assertEquals(p.w0 / WingsSeam.PT, (box[2] - box[0]).toDouble(), 0.01)
        // its first frames: still on the band (no pixel on the top screen)
        assertFalse(p.topBox(0.0, box))
        assertFalse(p.topBox(20.0, box))
    }

    @Test fun theTriggersEaseToThreeQuarters() {
        val chip = floatArrayOf(40f, 940f, 96f, 996f)
        val p = path(chip, 430.0, 960.0, trig = true)
        val box = FloatArray(4)
        assertTrue(p.topBox(p.totalMs, box))
        val w0px = (chip[2] - chip[0]) * WingsSeam.PB / WingsSeam.PT
        assertEquals("0.75 of the band's mm", w0px * 0.75, (box[2] - box[0]).toDouble(), 0.01)
        // the solve's shrink too (k 0.8: 0.8 x 0.75)
        val q = path(chip, 430.0, 960.0, k = 0.8, trig = true)
        assertTrue(q.topBox(q.totalMs, box))
        assertEquals(w0px * 0.6, (box[2] - box[0]).toDouble(), 0.01)
        // the ease is smooth: the width never jumps between two samples
        var prev = -1.0
        var ms = 0.0
        while (ms <= p.totalMs) {
            if (p.topBox(ms, box)) {
                val w = (box[2] - box[0]).toDouble()
                if (prev >= 0) assertTrue("width step at $ms", abs(w - prev) < 2.0)
                prev = w
            }
            ms += 1.0
        }
    }

    @Test fun restSEnds() {
        assertEquals(0.0, WingsSeam.restS(0.0, 10.0, 20.0), 1e-12)
        assertEquals(10.0, WingsSeam.restS(1.0, 10.0, 20.0), 1e-12)
        // its start speed is m0 (a 1e-6 step), its end speed 0
        val d0 = (WingsSeam.restS(1e-6, 10.0, 12.0) - 0.0) / 1e-6
        assertEquals(12.0, d0, 1e-3)
        val d1 = (10.0 - WingsSeam.restS(1 - 1e-6, 10.0, 12.0)) / 1e-6
        assertEquals(0.0, d1, 1e-3)
        // never back for any m0 (capped at 3 x rest)
        for (m0 in listOf(0.0, 5.0, 20.0, 30.0, 80.0)) {
            var last = 0.0
            for (i in 1..100) { val s = WingsSeam.restS(i / 100.0, 10.0, m0); assertTrue("m0 $m0 at $i", s >= last - 1e-12); last = s }
        }
    }

    @Test fun theWayDown() {
        assertEquals(0L, WingsSeam.downHoldMs(100.0))
        assertEquals(0L, WingsSeam.downHoldMs(240.0))
        assertEquals(60L, WingsSeam.downHoldMs(300.0))
        // the band's way down with the app's Wings: the up curve backwards, 0 away .. 1 at rest, never back
        assertEquals(0f, TopSlide.appDownK(0f), 1e-6f)
        assertEquals(1f, TopSlide.appDownK(Motion.TOP_SLIDE_DOWN.toFloat()), 1e-6f)
        var last = 0f
        for (ms in 1..240) { val k = TopSlide.appDownK(ms.toFloat()); assertTrue(k >= last - 1e-6f); last = k }
        // the same as the up curve read backwards (the band at the seam's speed on entry)
        for (ms in listOf(30f, 120f, 200f)) {
            assertEquals(1f - TopSlide.cubic(1f - ms / 240f, TopSlide.UP), TopSlide.appDownK(ms), 1e-6f)
        }
        // kAt / partK with app on: every part on it on the way down; the way up unchanged
        assertEquals(TopSlide.appDownK(100f), TopSlide.kAt(100f, up = false, band = false, app = true), 1e-6f)
        assertEquals(TopSlide.kAt(100f, up = true, band = true), TopSlide.kAt(100f, up = true, band = true, app = true), 0f)
        assertEquals(TopSlide.kAt(100f, up = false, band = true), TopSlide.kAt(100f, up = false, band = true, app = false), 0f)
    }

    @Test fun theMotionsLengthIsTheLongestPath() {
        val a = path(); val b = path(floatArrayOf(900f, 920f, 1140f, 1060f), 1310.0, 921.0)
        assertEquals(maxOf(a.totalMs, b.totalMs), WingsSeam.totalMs(listOf(a, b)), 0.0)
        assertEquals(WingsSeam.handMs, WingsSeam.totalMs(emptyList()), 0.0)
    }
}

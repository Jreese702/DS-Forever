package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * cpin1, THE CUSTOM PIN ON THE TOP-SCREEN COMPASS (the user, 2026-11-30: "Yes, add it"): what the app taps on Map.lua's pad row "pnav"
 * so the add-on's compass leads to the focused pin - 38, 13 then the pin's map and spot in nine base-36 digits; 38, 15 every 20 s
 * while it stays; 38, 14 once when it is cleared, reached or unfocused. Map.lua's side: tools/test_custom_pin_compass.py.
 */
class CustomPinTellTest {
    private fun pin(map: Int = 1429, x: Double = 0.42, y: Double = 0.62) = CustomPin.Pin(0, -9374.6, 77.7, map, x, y, "Elwynn Forest", 1L)

    /** Map.lua's decoding: (d1 * 36 + d2) * 36 + d3, then n / 46655 * 3 - 1 */
    private fun decode(d: List<Int>): Double = ((d[0] * 36 + d[1]) * 36 + d[2]) / 46655.0 * 3.0 - 1.0

    @Test fun theFocusedPinIsSaidThenKeptThenNoneOnce() {
        val t = CustomPinTell()
        val w = CustomPinTell.want(pin(), focused = true)!!
        val first = t.tick(w, 1_000L)
        assertEquals(listOf(38, 13) + PolestarNav.mapDigits(1429), first.take(5))
        assertEquals(11, first.size)
        assertEquals(0.42, decode(first.subList(5, 8)), 1e-4)
        assertEquals(0.62, decode(first.subList(8, 11)), 1e-4)
        assertEquals("the same pin: nothing until the keep", emptyList<Int>(), t.tick(w, 5_000L))
        assertEquals(listOf(38, 15), t.tick(w, 1_000L + CustomPinTell.KEEP_EVERY_MS))
        assertTrue("well inside Map.lua's 60 s", CustomPinTell.KEEP_EVERY_MS < 60_000L)
        // a new pin: said again at once
        val moved = t.tick(CustomPinTell.want(pin(x = 0.5), true), 22_000L)
        assertEquals(listOf(38, 13), moved.take(2))
        // unfocused (or cleared, or reached): none, once
        assertEquals(listOf(38, 14), t.tick(CustomPinTell.want(pin(), focused = false), 23_000L))
        assertEquals(emptyList<Int>(), t.tick(null, 24_000L))
    }

    @Test fun aSpotPastTheMapsEdgeAndNoMap() {
        val d = CustomPinTell.digits3(-0.25) + CustomPinTell.digits3(1.6)
        assertEquals(-0.25, decode(d.subList(0, 3)), 1e-4)
        assertEquals(1.6, decode(d.subList(3, 6)), 1e-4)
        assertEquals("clamped to the -1..2 the digits hold", 2.0, decode(CustomPinTell.digits3(9.0)), 1e-9)
        assertTrue(d.all { it in 0..35 })
        assertNull("no map: nothing the compass can place", CustomPinTell.want(pin(map = 0), true))
        assertNull(CustomPinTell.want(pin(x = Double.NaN), true))
        assertNull(CustomPinTell.want(null, true))
    }

    @Test fun aLostTapSaysThePinAgain() {
        val t = CustomPinTell()
        val w = CustomPinTell.want(pin(), true)!!
        t.tick(w, 0L)
        t.lost()
        assertEquals(listOf(38, 13), t.tick(w, 100L).take(2))
    }
}

package app.gamenative

import com.jrees.wowcompanion.HoldCast
import com.jrees.wowcompanion.HoldRelease
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * fix/double-tap-code: THE LAUNCHER'S CODES REACH THE GAME WHOLE. The memory file's triggers (WinHandler.sendMemoryFileState /
 * sendVirtualGamepadState, through PadOut.trigAxis) put the player's pull on the square-root curve; the codes HoldCast writes on a free
 * trigger (3 armed, 6 + the control: a fire at the fill or a double tap's second press) went through that curve too and never landed on
 * a whole 255th, so PadMap's exact read (|x - c| < 0.35, x = the axis x 255) never matched: every device log said mk=0 and a double tap
 * never ran its second action. The add-on's read is modelled over the three ways the axis can come back as 0..1 (the 16-bit span,
 * SDL's -32768 base, a byte by truncation).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TriggerCodeAxisTest {
    private val trigAxis = Class.forName("com.winlator.winhandler.PadOut")
        .getDeclaredMethod("trigAxis", java.lang.Float.TYPE, java.lang.Boolean.TYPE).apply { isAccessible = true }
    private fun axis(v: Float, coded: Boolean = true): Short = trigAxis.invoke(null, v, coded) as Short

    /** PadMap's read of [s] (as one of the downstream conversions gives it): the code, or null when not exact */
    private fun read(x: Double): Int? { val c = floor(x + 0.5).toInt(); return if (abs(x - c) < 0.35) c else null }
    private fun reads(s: Short): List<Int?> = listOf(
        read((s + 32767) / 65534.0 * 255.0),
        read((s + 32768) / 65535.0 * 255.0),
        read(((s + 32768) shr 8).toDouble()))

    @Test fun everyCodeReadsBackWholeEveryWay() {
        val codes = listOf(HoldRelease.MARK_ARMED) + (0 until HoldRelease.CTLS).map { HoldRelease.markOf(it) }
        for (c in codes) {
            val s = axis(HoldCast.markValue(c))
            assertEquals("code $c", listOf<Int?>(c, c, c), reads(s))
        }
    }

    // ---- fix/trig-code-mid: THE DEVICE'S ROAD (1636: "Button lights, nothing casts", mk=0 on every fire). The memory file goes to
    // evshim's SDL virtual "Xbox 360 Controller"; SDL maps the trigger axis (-32768..32767) to 0..32767 with an (int) cast of a float;
    // Wine's HID trigger (0..32767) then reaches the game as a byte (xinput's MulDiv rounding, or a floor by division / shift) or as a
    // float. Every way must read the code whole.
    /** SDL2 SDL_gamecontroller.c: a full-range axis bound to a trigger (float normalised, (int) truncation) */
    private fun sdlTrigger(s: Short): Int {
        val norm = (s - (-32768)).toFloat() / (32767 - (-32768))
        return (norm * 32767).toInt()
    }
    private fun mulDiv(a: Long, b: Long, c: Long): Long = (a * b * 2 + c) / (2 * c)
    /** the router's reads of the trigger [t] (0..32767) as each road gives it to the game */
    private fun deviceReads(t: Int): List<Int?> = listOf(
        read(mulDiv(t.toLong(), 255, 32767).toDouble()),      // Wine xinput: MulDiv to a byte, the game's byte / 255
        read((t * 255 / 32767).toDouble()),                   // a byte by integer division (floor)
        read((t shr 7).toDouble()),                           // 15 bits to 8 by a shift (floor)
        read(t / 32767.0 * 255.0),                            // a float straight from the HID value
        read((mulDiv(t.toLong(), 65535, 32767) shr 8).toDouble()))   // dinput's 0..65535 range, then the high byte
    private val allCodes = listOf(HoldRelease.MARK_ARMED) + (0 until HoldRelease.CTLS).map { HoldRelease.markOf(it) }

    @Test fun everyCodeReadsBackWholeOnTheDevicesRoad() {
        for (c in allCodes) {
            val t = sdlTrigger(axis(HoldCast.markValue(c)))
            assertEquals("code $c (SDL trigger $t)", List<Int?>(5) { c }, deviceReads(t))
        }
    }

    @Test fun theCodeExactlyOnItsWholeValueLostOddCodesToSdlsTruncation() {
        // 4c55a20d0's placement (code / 255 exactly): SDL's (int) leaves an odd code a hair under its whole value - a floor on the
        // road then reads the armed 3 as 2 (never armed: mk=0) and X's 7 as 6, the A's own code
        fun exact(c: Int): Short = (Math.round(c / 255f * 65534f) - 32767).toShort()
        val t3 = sdlTrigger(exact(HoldRelease.MARK_ARMED))
        assertEquals(2, deviceReads(t3)[1])
        val t7 = sdlTrigger(exact(HoldRelease.markOf(HoldRelease.X)))
        assertEquals(HoldRelease.markOf(HoldRelease.A), deviceReads(t7)[1])
    }

    @Test fun noCodeIsTheTriggerAtRest() {
        assertEquals(-32767, axis(0f).toInt())
        assertEquals("a free trigger with no code (0) is at rest", -32767, axis(0.5f / 255f).toInt())
        assertEquals(0, sdlTrigger(axis(0f)))
    }

    @Test fun theOldCurveNeverReadTheCodes() {
        // the bug, kept as a check: through the curve the A's double tap code 6 reads ~40.7 - no match, or a wrong one
        val v = HoldCast.markValue(HoldRelease.markOf(HoldRelease.A))
        val curved = (Math.round(sqrt(v.toDouble()).toFloat() * 65534f) - 32767).toShort()
        assertFalse(reads(curved).any { it == HoldRelease.markOf(HoldRelease.A) })
    }

    @Test fun pullsKeepTheCurve() {
        assertEquals(-32767, axis(0f).toInt())
        assertEquals(32767, axis(1f).toInt())
        assertEquals(Math.round(sqrt(0.5f) * 65534f) - 32767, axis(0.5f).toInt())
        assertEquals("over 1 clamped", 32767, axis(1.02f).toInt())
        // TRIG_FREE and up: a pull (never a code)
        assertEquals(Math.round(sqrt(HoldCast.TRIG_FREE) * 65534f) - 32767, axis(HoldCast.TRIG_FREE).toInt())
    }

    @Test fun anotherPlayersSmallPullStaysOnTheCurve() {
        val v = 0.05f
        assertEquals(Math.round(sqrt(v) * 65534f) - 32767, axis(v, coded = false).toInt())
        assertTrue(axis(v, coded = true) < axis(v, coded = false))
    }
}

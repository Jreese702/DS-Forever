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

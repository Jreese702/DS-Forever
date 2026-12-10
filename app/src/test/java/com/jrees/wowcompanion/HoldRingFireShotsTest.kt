package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/**
 * fix/ring-full-at-fire (the user on 1636: "When doing a hold to cast the highlight doesnt go around the full circle it stops just short
 * at lik 90% visually"). With the game's pace (m206: the add-on says its clock's looks) the charge ring is held at HoldCast.GAME_HOLD
 * (0.94) until the need-th look's word, which comes over the log AFTER the launcher's fire - and the fire hid the ring at once: it never
 * got past ~94 %. Now the fire draws it full round (charged) for HoldCast.FIRE_FLASH_MS, then the takeover has it.
 * HOLD_RING_SHOTS_DIR: the renders (the ring just before the fire, and at the fire).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HoldRingFireShotsTest {
    private val out: File? = System.getenv("HOLD_RING_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }

    /** the game-paced ring of the 1636 log (n = 3 looks, ft = 50 ms): early fire on, the game's looks said */
    private fun gameWatch() = HoldCast.Watch({ 3 }, { 50 }, { 0L }, { true }, { false }, { true }).apply { map = setOf(HoldCast.key(0, 8)) }

    private fun render(frac: Float, charged: Boolean, name: String): Bitmap {
        val r = 60f
        val s = (r * 4).toInt()
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink)
        HoldArt.chargeRing(c, s / 2f, s / 2f, r, frac, charged)
        out?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
        return b
    }
    /** the ring's stroke is gold at [deg] degrees clockwise from the top */
    private fun goldAt(b: Bitmap, deg: Double): Boolean {
        val r = 60f
        val rm = r + r * HoldArt.RING_W * 0.5f
        val a = Math.toRadians(-90.0 + deg)
        val px = b.getPixel((b.width / 2f + rm * cos(a)).toInt(), (b.height / 2f + rm * sin(a)).toInt())
        return Color.red(px) > 200 && Color.green(px) > 170 && Color.blue(px) < 170
    }

    @Test fun theRingIsFullRoundAtTheFire() {
        val w = gameWatch()
        w.press(8, 0, 1_000)
        val f = w.fullMs(8)
        // the 1636 picture: just before the fire the game's pace holds the ring short of full
        val before = w.charge(8, 1_000 + f - 1)
        assertTrue("held short before the fire ($before)", before in 0f..HoldCast.GAME_HOLD)
        val pre = render(before, w.charged(8, 1_000 + f - 1), "ring_1_just_before_fire")
        assertFalse("the 1636 ring: no gold at 355 degrees", goldAt(pre, 355.0))
        // the fire: full round (360 degrees), charged, for the flash
        w.fired(8, 1_000 + f)
        val at = w.charge(8, 1_000 + f)
        assertEquals("the sweep reaches 360 degrees at the fire", 360f, 360f * at, 0f)
        assertTrue(w.charged(8, 1_000 + f))
        assertEquals("the picture still draws it (its layer)", 0, w.layerOf(8))
        val fire = render(at, true, "ring_2_at_fire")
        for (d in 0 until 360 step 15) assertTrue("gold all round at the fire: $d degrees", goldAt(fire, d.toDouble()))
        assertEquals("full to the flash's end", 1f, w.charge(8, 1_000 + f + HoldCast.FIRE_FLASH_MS - 1), 0f)
        // then the takeover has it
        assertEquals(-1f, w.charge(8, 1_000 + f + HoldCast.FIRE_FLASH_MS), 0f)
        w.release(8, 1_000 + f + HoldCast.FIRE_FLASH_MS + 50)
        assertEquals("nothing held for the picture", -1, w.layerOf(8))
    }

    @Test fun aHoldLetGoPastItsPointIsFullRoundAtItsFireToo() {
        // no early fire (an old add-on / a gate): the release past F is the fire - the ring was 1 only in the fire's own frame before
        val w = HoldCast.Watch({ 3 }, { 17 }, { 0L }, { false }, { false }, { false }).apply { map = setOf(HoldCast.key(0, 8)) }
        w.press(8, 0, 1_000)
        val f = w.fullMs(8)
        assertTrue(w.release(8, 1_000 + f + 20))
        assertEquals("full round after the release's fire", 1f, w.charge(8, 1_000 + f + 40), 0f)
        assertEquals(0, w.layerOf(8))
        assertEquals(-1f, w.charge(8, 1_000 + f + 20 + HoldCast.FIRE_FLASH_MS), 0f)
        assertEquals(-1, w.layerOf(8))
    }

    @Test fun aNewPressIsItsOwnRing() {
        val w = gameWatch()
        w.press(8, 0, 1_000)
        val f = w.fullMs(8)
        w.fired(8, 1_000 + f)
        w.press(8, 0, 1_000 + f + 30)                                     // pressed again inside the flash
        assertEquals("a fresh press shows nothing before 0.1 s", -1f, w.charge(8, 1_000 + f + 60), 0f)
        assertFalse(w.flashing(8, 1_000 + f + 60))
    }
}

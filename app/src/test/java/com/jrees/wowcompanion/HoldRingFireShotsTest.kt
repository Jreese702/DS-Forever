package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * fix/hold-ring-full (test 1668; the user on 1667: "the charging effect does not go 100% around the icon, it stops short"; on 1636: "When
 * doing a hold to cast the highlight doesnt go around the full circle it stops just short at lik 90% visually"). 1637's
 * fix/ring-full-at-fire drew the ring full for 150 ms from the fire on the moving, fading morph circle - the eye caught the m206 ring
 * held at 94 % until the fire, then a badge flying off. Now the game-paced ring has no cap: it fills steadily to the moment the hold is
 * sure (F, the launcher's fire, where it was: the 1668 review) where it fires, and the COMPLETE ring then stays still round the badge's
 * corner (the badge's picture in it) for HoldCast.FIRE_HOLD_MS before it fades - the morph running from the fire as ever.
 * HOLD_RING_SHOTS_DIR: the renders (home_ring_*: Home's A through a Normal hold, up to and past the fire).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HoldRingFireShotsTest {
    private val out: File? = System.getenv("HOLD_RING_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        HomeSettings.init(app); CastSettings.init(app)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }
    @After fun down() {
        HoldCast.watch.reset(); HoldCast.watch.map = emptySet(); HoldCast.takeover.clear()
        HoldCast.padReset(true); HoldCast.release.cn = null; HoldCast.release.ft = null; HoldCast.release.looksSaid = false
    }

    /** the game-paced ring of the 1636 log (n = 3 looks, ft = 50 ms): early fire on, the game's looks said */
    private fun gameWatch() = HoldCast.Watch({ 3 }, { 50 }, { 0L }, { true }, { false }, { true }, { 0L }).apply { map = setOf(HoldCast.key(0, 8)) }

    private fun save(b: Bitmap, name: String) { out?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }
    private fun render(frac: Float, charged: Boolean, name: String): Bitmap {
        val r = 60f
        val s = (r * 4).toInt()
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink)
        HoldArt.chargeRing(c, s / 2f, s / 2f, r, frac, charged)
        save(b, name)
        return b
    }
    /** the ring's stroke is gold at [deg] degrees clockwise from the top */
    private fun goldAt(b: Bitmap, deg: Double): Boolean {
        val r = 60f
        val rm = r + r * HoldArt.RING_W * 0.5f
        val a = Math.toRadians(-90.0 + deg)
        val px = b.getPixel((b.width / 2f + rm * kotlin.math.cos(a)).toInt(), (b.height / 2f + rm * kotlin.math.sin(a)).toInt())
        return Color.red(px) > 200 && Color.green(px) > 170 && Color.blue(px) < 170
    }

    @Test fun theRingFillsAllTheWayToTheFireThenStaysStill() {
        val w = gameWatch()
        w.press(8, 0, 1_000)
        val f = w.fullMs(8)
        // the 1636 / 1667 picture was a ring held at 94 % from the expected look to the fire: now it keeps filling, every ms
        var last = -1f
        for (t in (1_000 + HoldCast.RING_DELAY_MS)..(1_000 + f - 1)) {
            val c = w.charge(8, t)
            assertTrue("filling at +${t - 1_000} ($last -> $c)", c > last)
            assertTrue("never full before the hold is sure (+${t - 1_000})", c < 1f)
            last = c
        }
        assertTrue("just before the fire: past 99 % ($last)", last > 0.99f)
        assertTrue("... the 1636 ring's last 6 % filled", goldAt(render(last, false, "ring_1_just_before_fire"), 350.0))
        // the fire: full round (360 degrees), charged, still for FIRE_HOLD_MS, fading to FIRE_FLASH_MS
        w.fired(8, 1_000 + f)
        assertEquals("the sweep reaches 360 degrees at the fire", 360f, 360f * w.charge(8, 1_000 + f), 0f)
        assertTrue(w.charged(8, 1_000 + f))
        assertEquals("the picture still draws it (its layer)", 0, w.layerOf(8))
        val fire = render(1f, true, "ring_2_at_fire")
        for (d in 0 until 360 step 15) assertTrue("gold all round at the fire: $d degrees", goldAt(fire, d.toDouble()))
        assertEquals("still, in full, to FIRE_HOLD_MS", 1f, w.flashAlpha(8, 1_000 + f + HoldCast.FIRE_HOLD_MS - 1), 0f)
        val mid = w.flashAlpha(8, 1_000 + f + HoldCast.FIRE_HOLD_MS + HoldCast.FIRE_FADE_MS / 2)
        assertTrue("then fading ($mid)", mid in 0.3f..0.7f)
        assertEquals("full to the flash's end", 1f, w.charge(8, 1_000 + f + HoldCast.FIRE_FLASH_MS - 1), 0f)
        assertEquals(-1f, w.charge(8, 1_000 + f + HoldCast.FIRE_FLASH_MS), 0f)
        assertEquals(0f, w.flashAlpha(8, 1_000 + f + HoldCast.FIRE_FLASH_MS), 0f)
        w.release(8, 1_000 + f + HoldCast.FIRE_FLASH_MS + 50)
        assertEquals("nothing held for the picture", -1, w.layerOf(8))
    }

    @Test fun theFirstLookRePacesFromWhereItIs() {
        // a look word's pace of 620 ms at +200 (F = 810; [HoldRelease.look] gives F itself now - the watch takes any pace): on from
        // where it is, full there
        val w = gameWatch()
        w.press(8, 0, 1_000)
        val before = w.charge(8, 1_200)
        w.look(8, 620, 1_200)
        assertEquals("no jump at the word", before, w.charge(8, 1_200), 1e-4f)
        assertTrue("faster now, still short of full just before S", w.charge(8, 1_619) in 0.99f..0.9999f)
        assertEquals("full at its pace", 1f, w.charge(8, 1_620), 0f)
        assertTrue(w.charged(8, 1_620))
        // a word that comes after S: full at once
        val l = gameWatch(); l.press(8, 0, 1_000)
        l.look(8, 620, 1_700)
        assertEquals(1f, l.charge(8, 1_700), 0f)
    }

    @Test fun aHoldLetGoPastItsPointIsFullRoundAtItsFireToo() {
        // no early fire (an old add-on / a gate): the release past F is the fire - the complete ring stays still there too
        val w = HoldCast.Watch({ 3 }, { 17 }, { 0L }, { false }, { false }, { false }, { 0L }).apply { map = setOf(HoldCast.key(0, 8)) }
        w.press(8, 0, 1_000)
        val f = w.fullMs(8)
        assertTrue(w.release(8, 1_000 + f + 20))
        assertEquals("full round after the release's fire", 1f, w.charge(8, 1_000 + f + 40), 0f)
        assertEquals(1f, w.flashAlpha(8, 1_000 + f + 40), 0f)
        assertEquals(0, w.layerOf(8))
        assertEquals(-1f, w.charge(8, 1_000 + f + 20 + HoldCast.FIRE_FLASH_MS), 0f)
        assertEquals(-1, w.layerOf(8))
    }

    @Test fun aNewPressIsItsOwnRing() {
        val w = gameWatch()
        w.press(8, 0, 1_000)
        val f = w.fullMs(8)
        w.fired(8, 1_000 + f)
        w.press(8, 0, 1_000 + f + 30)                                     // pressed again inside the beat
        assertEquals("a fresh press shows nothing before 0.1 s", -1f, w.charge(8, 1_000 + f + 60), 0f)
        assertFalse(w.flashing(8, 1_000 + f + 60))
    }

    // ------------------------------------------------------------------------------------------------ Home's band, the real renders

    private fun padmap(): JSONObject {
        val sets = JSONArray()
        for (set in 1..4) {
            val a = JSONArray()
            for (p in 1..8) a.put(JSONObject().put("pos", p).put("kind", if (set == 1 && p >= 5) "fixed" else "none").put("s", (set - 1) * 12 + p))
            if (set == 1) a.put(7, JSONObject().put("pos", 8).put("kind", "fixed").put("n", "Jump")
                .put("h", JSONObject().put("n", "Lightning Shield").put("id", 324).put("i", 136051)))
            sets.put(JSONObject().put("set", set).put("slots", a))
        }
        val m = JSONObject().put("page", 1).put("pages", 3).put("sets", sets).put("face", JSONObject().put("cc", true))
            .put("hold", JSONObject().put("on", true))
        return JSONObject().put("type", "padmap").put("v", "m206").put("m", m)
    }

    /** the gold pixels [b] drew over [base] round ([cx], [cy]) between [r0] and [r1]: how many of 24 sectors have some */
    private fun sectors(base: Bitmap, b: Bitmap, cx: Double, cy: Double, r0: Double, r1: Double): Int {
        val hit = BooleanArray(24)
        val x0 = (cx - r1).toInt().coerceAtLeast(0); val x1 = (cx + r1).toInt().coerceAtMost(b.width - 1)
        val y0 = (cy - r1).toInt().coerceAtLeast(0); val y1 = (cy + r1).toInt().coerceAtMost(b.height - 1)
        for (y in y0..y1) for (x in x0..x1) {
            val d = hypot(x - cx, y - cy)
            if (d < r0 || d > r1) continue
            val q = b.getPixel(x, y)
            if (q == base.getPixel(x, y) || !isGold(q)) continue
            val a = (Math.toDegrees(atan2(x - cx, -(y - cy))) + 360.0) % 360.0
            hit[(a / 15.0).toInt().coerceIn(0, 23)] = true
        }
        return hit.count { it }
    }
    private fun isGold(c: Int) = Color.red(c) > 170 && Color.green(c) > 130 && Color.blue(c) < 170 && Color.red(c) > Color.blue(c) + 50
    private fun diffBox(a: Bitmap, b: Bitmap): android.graphics.Rect? {
        var l = Int.MAX_VALUE; var t = Int.MAX_VALUE; var r = -1; var bt = -1
        for (y in 0 until a.height) for (x in 0 until a.width) if (a.getPixel(x, y) != b.getPixel(x, y)) {
            if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > bt) bt = y }
        return if (r < 0) null else android.graphics.Rect(l, t, r + 1, bt + 1)
    }
    private fun crop(b: Bitmap, r: android.graphics.Rect): Bitmap = Bitmap.createBitmap(b, r.left.coerceAtLeast(0), r.top.coerceAtLeast(0),
        r.width().coerceAtMost(b.width - r.left.coerceAtLeast(0)), r.height().coerceAtMost(b.height - r.top.coerceAtLeast(0)))

    /**
     * Home's A (the bare Jump, its hold Lightning Shield) through a NORMAL hold at 60 fps with the m206 add-on's words: the keep, the
     * first look 60 ms after it (F 678: the 1668 review, the fire stays there) - the ring at 0 / 25 / 50 / 75 / 99 % of the way, the
     * fire at F (the launcher's, the takeover's morph from it), the complete ring still round the badge's corner through FIRE_HOLD_MS, fading,
     * gone. Each frame's gold is counted round the ring by 15-degree sectors.
     */
    @Test fun homeNormalHoldFrames() {
        Tr.setChoice(app, "auto")
        val cast = CastView(app) { }
        cast.layout = CastView.Layout.DIAMONDS
        val ww = 1240; val hh = 354
        cast.measure(View.MeasureSpec.makeMeasureSpec(ww, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY))
        cast.layout(0, 0, ww, hh)
        val icons = listOf(136048, 136026, 135990, 136052, 135813, 136015, 135824, 136075)
        fun layer() = JSONArray().apply { for (p in 1..8) put(JSONObject().put("p", p).put("k", "spell").put("id", 400 + p).put("i", icons[p - 1])) }
        val hud = JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1).put("pages", JSONArray().put(true).put(true).put(true))
            .put("L", JSONObject().put("n", layer()).put("lt", layer()).put("rt", layer()).put("lr", layer())))
        cast.update(hud)
        for (i in 0 until 20) { Thread.sleep(25); ShadowLooper.idleMainLooper() }
        cast.update(hud)
        cast.holdRefs = PadMapModel.holdRefs(PadMapModel.parse(padmap())!!)
        CastView::class.java.getDeclaredMethod("onPad", Boolean::class.java, Boolean::class.java, Boolean::class.java, Boolean::class.java)
            .apply { isAccessible = true }.invoke(cast, false, false, false, false)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        HoldCast.watch.reset(); HoldCast.watch.map = setOf(HoldCast.key(0, 8))
        HoldCast.takeover.clear()
        HoldCast.release.cn = 3; HoldCast.release.ft = 17; HoldCast.release.looksSaid = true
        HoldCast.schedule = { }; HoldCast.later = { _, _ -> }; HoldCast.gates = { true }
        val buttons = CastView::class.java.getDeclaredMethod("onButtons", Int::class.java).apply { isAccessible = true }
        fun draw(): Bitmap { val b = Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Theme.ink); cast.draw(c); return b }
        fun adv(ms: Long) { if (ms > 0) ShadowSystemClock.advanceBy(Duration.ofMillis(ms)) }
        val ready = draw()
        // A down (the band's reading and the launcher's write), the keep word 25 ms on, the first look's word (dt 60 ms) 102 ms on
        val t0 = SystemClock.uptimeMillis()
        fun to(ms: Long) = adv(t0 + ms - SystemClock.uptimeMillis())
        buttons.invoke(cast, 1 shl PadInput.SLOT_FACE_BOTTOM)
        HoldCast.padIn(1, false, false, false, false, t0)
        to(25)
        val held0 = draw()                                              // held, under RING_DELAY_MS: the pressed A, no ring yet
        HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", 8).put("hk", "keep").put("kind", "holdkeep")
            .put("lay", "bare").put("key", "PAD1").put("need", 3))
        to(102)
        HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", 8).put("hk", "look").put("key", "PAD1").put("dt", 0.06))
        val s = HoldRelease.fireMs(3, 17)
        assertEquals("the launcher's fire stays at F (the 1668 review)", t0 + s, HoldCast.release.fireAtOf(HoldRelease.A))
        // the fill: 0 / 25 / 50 / 75 / 99 % of the way from the ring's start to F
        val d0 = HoldCast.RING_DELAY_MS
        val fills = listOf(0, 25, 50, 75, 99).map { pc ->
            to(if (pc == 0) d0 + 1 else maxOf(103L, d0 + (s - d0) * pc / 100)); val c = HoldCast.watch.charge(8, SystemClock.uptimeMillis()); pc to (c to draw()) }
        // the fire at F (the launcher's timer), then the beat
        to(s); HoldCast.fireNow(SystemClock.uptimeMillis())
        assertEquals("the fire started the takeover", 8, HoldCast.takeover.pos)
        val after = listOf(0L, 60L, 150L, HoldCast.FIRE_HOLD_MS - 5, HoldCast.FIRE_HOLD_MS + HoldCast.FIRE_FADE_MS / 4, HoldCast.FIRE_FLASH_MS + 20)
            .map { d -> to(s + d); d to draw() }
        to(s + 700); val take = draw()                                  // the takeover alone (its face, its checked ring), the beat long over
        buttons.invoke(cast, 0); HoldCast.padIn(0, false, false, false, false, SystemClock.uptimeMillis())

        // the ring's centre and size: the fire's own frame (the morph at 0: the full ring and the badge at the corner, nothing else moved)
        val fb = diffBox(ready, after[0].second)!!
        val cx = fb.exactCenterX().toDouble(); val cy = fb.exactCenterY().toDouble(); val rr = maxOf(fb.width(), fb.height()) / 2.0
        // the badge's radius (drawHold's cr: 0.486 of the circle's icon half, 16 units) - the ring's stroke lies just beyond it
        val kk = CastView::class.java.getDeclaredField("k").apply { isAccessible = true }.getFloat(cast).toDouble()
        val cr = 0.486 * 16.0 * kk
        val pad = android.graphics.Rect((cx - 3 * rr).toInt(), (cy - 3 * rr).toInt(), (cx + 3 * rr).toInt(), (cy + 3 * rr).toInt())
        for ((pc, v) in fills) save(crop(v.second, pad), "home_ring_fill_%03d".format(pc))
        for ((d, b) in after) save(crop(b, pad), "home_ring_fire_plus_%03dms".format(d))
        save(crop(ready, pad), "home_ring_ready")
        fun sec(base: Bitmap, b: Bitmap) = sectors(base, b, cx, cy, cr * 1.03, cr * (1.0 + HoldArt.RING_W))
        val fs = fills.map { (pc, v) -> Triple(pc, v.first, sec(held0, v.second)) }
        val beat = after.map { (d, b) -> d to sec(ready, b) }
        save(crop(take, pad), "home_ring_takeover")
        println("fill (%, charge, gold sectors of 24): $fs; after the fire (ms, sectors): $beat")
        val (_, c99, s99) = fs[4]
        assertTrue("99 % of the way: the ring past 97 % ($c99)", c99 > 0.97f)
        assertTrue("... gold nearly all round ($s99 of 24 sectors)", s99 >= 22)
        assertTrue("the fill grows (25 -> 50 -> 75 %: ${fs.map { it.third }})", fs[1].third < fs[2].third && fs[2].third < fs[3].third)
        for ((d, n) in beat.filter { it.first < HoldCast.FIRE_HOLD_MS }) assertEquals("the complete ring, still, +$d ms after the fire", 24, n)
        assertTrue("then it fades (+${beat[4].first} ms)", beat[4].second > 0)
        assertEquals("then it is gone: the takeover's picture alone (+${beat[5].first} ms)", null, diffBox(crop(take, pad), crop(after[5].second, pad)))
    }
}

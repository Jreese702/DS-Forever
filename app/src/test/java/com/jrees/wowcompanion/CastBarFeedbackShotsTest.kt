package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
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
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * cb18 THE TAP-TO-CAST BAR'S CAST FEEDBACK (the 1545 hunter: "After using rapid fire from my in combat tap to cast it did not show the
 * cooldown, and it was not even obvious that the spell had been cast. For others there's no like low mana indicator or casting
 * indicator"): the real [CastStripView] (Home's bar; single screen mode lends the same view) with every slot in one state, each
 * measured against the same slot drawn plain:
 *   - a cooldown: the main bar's darkness (its SWEEP, the whole square covered) and its seconds; the GCD as dark, no seconds;
 *   - being cast: a gold ring round the slot;
 *   - not enough power: the game's blue; out of range: red; not usable: no colour, half bright (the Home hold badge's one shade; issue
 *     720: under a cooldown too - CooldownLookShotsTest);
 *   - refused by the game after a tap: a red flash; gone off after a tap: a gold pulse; neither without a tap.
 * CASTBAR_SHOTS_DIR: the renders (feedback_states.png, feedback_rapid_fire_<n>.png); CLOCK_ART_ROOT: the art root (the real icons).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CastBarFeedbackShotsTest {
    private val out: File? = System.getenv("CASTBAR_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        CastStripModel.States.put(emptyMap())
        CastSettings.init(app); CastSettings.cdNumbers = true              // (the seconds: a setting since 12-05, off by default)
    }

    @After fun down() { CastStripModel.States.put(emptyMap()); CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null; CastSettings.cdNumbers = false }

    // Rapid Fire, Aimed Shot, Lightning Bolt, Healing Wave, Lightning Shield, Rockbiter, Frost Shock, Bite
    private val doc = JSONObject("""{"type":"castbar","v":"cb18","n":8,"any":1,"mac":1,"pick":8,"pp":[39,19],"e":[
        {"s":1,"id":257044,"i":132208,"c":0},{"s":2,"id":19434,"i":135130,"c":1},{"s":3,"id":403,"i":136048,"c":2},
        {"s":4,"id":331,"i":136052,"c":3},{"s":5,"id":324,"i":136051,"c":4},{"s":6,"id":8017,"i":136086,"c":5},
        {"s":7,"id":8056,"i":135864,"c":6},{"s":8,"id":17253,"i":132278,"c":7}]}""")

    private fun strip(): CastStripView {
        val v = CastStripView(app) { }
        v.side = CastStripModel.Side.BOTH
        v.update(CastStripModel.parse(doc)!!)
        val pl = CastStripModel.place(CastStripModel.Side.BOTH, 1240f, 1080f - Strip.HEIGHT, UiKit.MODULE_GAP)!!
        v.measure(View.MeasureSpec.makeMeasureSpec(pl.w.toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(pl.h.toInt(), View.MeasureSpec.EXACTLY))
        v.layout(0, 0, pl.w.toInt(), pl.h.toInt())
        return v
    }

    private fun draw(v: CastStripView): Bitmap {
        for (i in 0 until 4) { ShadowLooper.idleMainLooper() }
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        return b
    }

    private fun save(b: Bitmap, name: String) { out?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }

    private fun tap(v: CastStripView, i: Int) {
        val r = v.slotRect(i); val t0 = SystemClock.uptimeMillis()
        val d = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY(), 0)
        v.onTouchEvent(d); d.recycle()
        ShadowSystemClock.advanceBy(Duration.ofMillis(40))
        val u = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, r.centerX(), r.centerY(), 0)
        v.onTouchEvent(u); u.recycle()
        ShadowSystemClock.advanceBy(Duration.ofMillis(CastStripView.PRESS_MS + 10))     // past the press's own lit ring
    }

    private fun ev(json: String) = CastStripModel.parseCastEv(JSONObject(json))!!

    private fun cds(json: String) = CastStripModel.parseCd(JSONObject(json))!!

    // ---------------------------------------------------------------- the measures
    private class Px(val r: Double, val g: Double, val b: Double) { val lum get() = r + g + b }

    /** the mean colour of [box] (fractions of the slot's rect [s]: l, t, r, b) */
    private fun mean(bm: Bitmap, s: RectF, box: FloatArray): Px {
        var r = 0.0; var g = 0.0; var b = 0.0; var n = 0
        val x0 = (s.left + s.width() * box[0]).toInt(); val x1 = (s.left + s.width() * box[2]).toInt()
        val y0 = (s.top + s.height() * box[1]).toInt(); val y1 = (s.top + s.height() * box[3]).toInt()
        for (x in x0 until x1) for (y in y0 until y1) {
            val c = bm.getPixel(x, y); r += Color.red(c); g += Color.green(c); b += Color.blue(c); n++
        }
        return Px(r / n, g / n, b / n)
    }

    /** pixels in [s] grown by [grow] px for which [f] holds */
    private fun count(bm: Bitmap, s: RectF, grow: Float, f: (Int) -> Boolean): Int {
        var n = 0
        for (x in (s.left - grow).toInt() until (s.right + grow).toInt()) for (y in (s.top - grow).toInt() until (s.bottom + grow).toInt())
            if (x in 0 until bm.width && y in 0 until bm.height && f(bm.getPixel(x, y))) n++
        return n
    }

    private val ICON = floatArrayOf(0.2f, 0.2f, 0.8f, 0.8f)
    private val CORNER = floatArrayOf(0.1f, 0.1f, 0.24f, 0.24f)
    private val gold: (Int) -> Boolean = { c -> Color.red(c) > 200 && Color.green(c) > 160 && Color.blue(c) < 140 }
    private val red: (Int) -> Boolean = { c -> Color.red(c) > 150 && Color.green(c) < 90 && Color.blue(c) < 90 }

    /** every slot in its state at once, beside the same bar plain */
    private fun states(v: CastStripView) {
        val S = CastStripModel.State(1, 0, 1)
        CastStripModel.States.put(mapOf(257044 to S, 19434 to S, 403 to S, 331 to CastStripModel.State(1, 1, 1),
            324 to CastStripModel.State(1, 0, 0), 8017 to CastStripModel.State(0, 0, -1), 8056 to S, 17253 to S))
        v.onCd(cds("""{"type":"castcd","v":"cb18","k":{"1":{"d":20,"l":14,"e":true},"2":{"d":1.5,"l":1,"g":true}}}"""))
        v.onCastEv(ev("""{"type":"castev","v":"cb18","e":"start","s":[3],"c":[3],"d":2.5,"l":1.5}"""))
        tap(v, 6)
        v.onCastEv(ev("""{"type":"castev","v":"cb18","e":"fail","s":[7],"c":[3],"d":2.5,"l":1.4}"""))
        tap(v, 7)
        v.onCastEv(ev("""{"type":"castev","v":"cb18","e":"ok","s":[8],"c":[3],"d":2.5,"l":1.3}"""))
    }

    @Test fun everyStateReadsOnItsSlot() {
        val plain = draw(strip())
        val v = strip()
        states(v)
        val st = draw(v)
        save(plain, "feedback_plain"); save(st, "feedback_states")
        fun r(i: Int) = v.slotRect(i)
        val bad = ArrayList<String>()
        fun chk(what: String, ok: Boolean) { if (!ok) bad.add(what) }
        // cooldown: the main bar's darkness over the whole square, and its seconds
        val c0 = mean(st, r(0), CORNER).lum; val p0 = mean(plain, r(0), CORNER).lum
        chk("Rapid Fire's 20 s cooldown darkens its square's corner as the main bar's sweep ($c0 vs plain $p0)", c0 <= p0 * 0.36 + 6)
        val digits = count(st, RectF(r(0).centerX() - r(0).width() * 0.25f, r(0).centerY() - r(0).height() * 0.25f,
            r(0).centerX() + r(0).width() * 0.25f, r(0).centerY() + r(0).height() * 0.25f), 0f) { c -> Color.red(c) > 225 && Color.green(c) > 225 && Color.blue(c) > 225 }
        chk("its seconds are written on it (white figures: $digits px)", digits > 40)
        val c1 = mean(st, r(1), CORNER).lum; val p1 = mean(plain, r(1), CORNER).lum
        chk("the GCD as dark as the main bar's ($c1 vs plain $p1)", c1 <= p1 * 0.36 + 6)
        val gcdDigits = count(st, RectF(r(1).centerX() - r(1).width() * 0.25f, r(1).centerY() - r(1).height() * 0.25f,
            r(1).centerX() + r(1).width() * 0.25f, r(1).centerY() + r(1).height() * 0.25f), 0f) { c -> Color.red(c) > 225 && Color.green(c) > 225 && Color.blue(c) > 225 }
        chk("the GCD has no seconds ($gcdDigits px)", gcdDigits < 15)
        // being cast: a gold ring round the slot
        val g2 = count(st, r(2), 8f, gold) - count(plain, r(2), 8f, gold)
        chk("Lightning Bolt being cast: a gold ring round its slot (+$g2 gold px)", g2 > 250)
        // not enough power: the game's blue
        val m3 = mean(st, r(3), ICON); val q3 = mean(plain, r(3), ICON)
        chk("not enough mana: the icon's red and green halved, its blue kept (${m3.r}/${m3.b} vs ${q3.r}/${q3.b})",
            m3.r < q3.r * 0.62 && m3.g < q3.g * 0.62 && m3.b > q3.b * 0.85)
        // out of range: red
        val m4 = mean(st, r(4), ICON); val q4 = mean(plain, r(4), ICON)
        chk("out of range: the icon red (green ${m4.g} vs ${q4.g}, red ${m4.r} vs ${q4.r})", m4.g < q4.g * 0.45 && m4.r > q4.r * 0.85)
        // not usable: no colour, half bright (issue 720's look A: the icon's own light at 50 %)
        val m5 = mean(st, r(5), ICON); val q5 = mean(plain, r(5), ICON)
        val g5 = 0.5 * (0.213 * q5.r + 0.715 * q5.g + 0.072 * q5.b)
        chk("not usable: the icon without colour, half bright (${m5.r}/${m5.g}/${m5.b}, wanted $g5 of ${q5.r}/${q5.g}/${q5.b})",
            listOf(m5.r, m5.g, m5.b).all { Math.abs(it - g5) < 4.0 })
        // refused after a tap: a red flash; gone off after a tap: a gold pulse
        val f6 = count(st, r(6), 4f, red) - count(plain, r(6), 4f, red)
        chk("refused after the tap: a red flash (+$f6 red px)", f6 > 300)
        val o7 = count(st, r(7), 8f, gold) - count(plain, r(7), 8f, gold)
        chk("gone off after the tap (an instant): its gold outline (+$o7 gold px)", o7 > 250)
        assertTrue("${bad.size} of 10 states unread:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun theFlashesFadeAndNeedATap() {
        val v = strip()
        val plain = draw(strip())
        // no tap: the game's refusal of a spell cast from elsewhere does not flash the bar
        v.onCastEv(ev("""{"type":"castev","v":"cb18","e":"fail","s":[7]}"""))
        val f = count(draw(v), v.slotRect(6), 4f, red) - count(plain, v.slotRect(6), 4f, red)
        assertTrue("no tap, no red flash (+$f)", f < 60)
        tap(v, 6)
        v.onCastEv(ev("""{"type":"castev","v":"cb18","e":"fail","s":[7]}"""))
        ShadowSystemClock.advanceBy(Duration.ofMillis(CastStripModel.FAIL_MS + 50))
        val g = count(draw(v), v.slotRect(6), 4f, red) - count(plain, v.slotRect(6), 4f, red)
        assertTrue("the red flash is gone after its time (+$g)", g < 60)
        // the model: a cast the tap started pulses when it lands, however long it took; the ring ends with the cast
        val fb = CastStripModel.Feedback()
        fb.tapped(0, 1000L)
        fb.note(ev("""{"type":"castev","e":"start","s":[1],"c":[1],"d":3,"l":3}"""), 1100L)
        assertTrue(fb.look(0, 2500L).casting)
        assertEquals(0.5f, fb.look(0, 2600L).castFrac, 0.02f)
        fb.note(ev("""{"type":"castev","e":"ok","s":[1]}"""), 4100L)
        // fix/cast-glow (the user: "I didn't expect it to do a burst of gold when it casts"): the outline goes with the cast, no burst
        val l = fb.look(0, 4100L)
        assertFalse(l.casting); assertFalse(l.blink); assertTrue(l.idle)
        fb.tapped(0, 5000L)
        fb.note(ev("""{"type":"castev","e":"ok","s":[1]}"""), 5050L)
        assertTrue("an instant: its moment's outline", fb.look(0, 5060L).blink)
        assertFalse(fb.look(0, 5050L + CastStripModel.INSTANT_MS).blink)
        fb.note(ev("""{"type":"castev","e":"ok","s":[1]}"""), 9000L)
        assertFalse("a later cast from elsewhere: nothing", fb.look(0, 9000L).blink)
    }

    @Test fun castIdsAndShades() {
        val bar = CastStripModel.parse(JSONObject("""{"type":"castbar","v":"cb18","e":[{"s":1,"k":"macro","n":"Boom","ms":8042,"c":0},
            {"s":2,"k":"mount","id":7,"sid":458,"c":1},{"s":3,"k":"item","id":6948,"c":2}]}"""))!!
        assertEquals(8042, bar.slots[0].stateId); assertEquals(458, bar.slots[1].stateId); assertEquals(null, bar.slots[2].stateId)
        CastStripModel.States.put(mapOf(8042 to CastStripModel.State(1, 1, 1)))
        assertEquals(HoldCast.Shade.MANA, CastStripModel.shadeOf(bar.slots[0]))
        assertEquals(HoldCast.Shade.NONE, CastStripModel.shadeOf(bar.slots[2], nomana = true))
    }

    /** the 1545 hunter's Rapid Fire, tapped in a fight: the press pulse, the channel's ring, then its 20 s cooldown counting down */
    @Test fun rapidFireShots() {
        if (out == null) return
        val v = strip()
        CastStripModel.States.put(emptyMap())
        tap(v, 0)
        v.onCastEv(ev("""{"type":"castev","v":"cb18","e":"start","s":[1],"c":[1],"d":2,"l":2,"h":1}"""))
        v.onCastEv(ev("""{"type":"castev","v":"cb18","e":"ok","s":[1],"c":[1],"d":2,"l":2,"h":1}"""))
        v.onCd(cds("""{"type":"castcd","v":"cb18","k":{"1":{"d":1.5,"l":1.5,"g":true,"e":true}}}"""))
        ShadowSystemClock.advanceBy(Duration.ofMillis(120))
        save(draw(v), "feedback_rapid_fire_1_tap")
        v.onCd(cds("""{"type":"castcd","v":"cb18","k":{"1":{"d":20,"l":19,"e":true}}}"""))
        ShadowSystemClock.advanceBy(Duration.ofMillis(700))
        save(draw(v), "feedback_rapid_fire_2_channel")
        v.onCastEv(ev("""{"type":"castev","v":"cb18","e":"stop","s":[1]}"""))
        v.onCd(cds("""{"type":"castcd","v":"cb18","k":{"1":{"d":20,"l":14,"e":true}}}"""))
        save(draw(v), "feedback_rapid_fire_3_cooldown")
        v.onCd(cds("""{"type":"castcd","v":"cb18","k":{"1":{"d":20,"l":3.2,"e":true}}}"""))
        save(draw(v), "feedback_rapid_fire_4_cooldown_late")
    }
}

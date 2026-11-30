package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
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
 * fix/cast-glow (the user on the Thor, 1.0.44): "On the touch to cast I didn't expect it to do a burst of gold when it casts i was more of
 * expecting the golden outline until it was cast. Similarly on the not hold to cast buttons they don't glow at all when casting either and
 * I want them to. Could we make the smaller hold to cast ring slightly thinner? It looks chunky."
 *   - THE TAP-TO-CAST BAR ([CastStripView]): a slot being cast wears a steady gold OUTLINE hugging its edge - no gold over the icon, no
 *     ring growing out of it, the same look a moment later; gone the moment the cast lands (no burst at its end); an instant spell's
 *     outline for [CastStripModel.INSTANT_MS] only; the refused red flash kept;
 *   - HOME'S NORMAL BUTTONS ([CastView]): the button whose spell is the cast (hudS.cs `id`, else its icon `i`) wears the hold-to-cast
 *     casting gold (the checked ring) while it runs; none for a cast of a spell not on the buttons;
 *   - THE SMALL HOLD BADGE'S CHARGE RING ([HoldArt.chargeRing]): its stroke 60-70 % of the old 0.26 r, its glow touching it (no gap).
 * CAST_GLOW_SHOTS_DIR: the renders; CLOCK_ART_ROOT: the art root (the real icons and ring art).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CastGlowShotsTest {
    private val out: File? = System.getenv("CAST_GLOW_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        CastStripModel.States.put(emptyMap())
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }

    @After fun down() { CastStripModel.States.put(emptyMap()); CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null }

    private fun save(b: Bitmap, name: String) { out?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }

    // ---------------------------------------------------------------- the tap-to-cast bar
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

    private fun draw(v: View): Bitmap {
        for (i in 0 until 4) { ShadowLooper.idleMainLooper() }
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        return b
    }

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
    private fun adv(ms: Long) = ShadowSystemClock.advanceBy(Duration.ofMillis(ms))

    private val gold: (Int) -> Boolean = { c -> Color.red(c) > 200 && Color.green(c) > 160 && Color.blue(c) < 140 }
    private val red: (Int) -> Boolean = { c -> Color.red(c) > 150 && Color.green(c) < 90 && Color.blue(c) < 90 }

    /** pixels in [s] grown by [grow] (shrunk when negative) for which [f] holds */
    private fun count(bm: Bitmap, s: RectF, grow: Float, f: (Int) -> Boolean): Int {
        var n = 0
        for (x in (s.left - grow).toInt() until (s.right + grow).toInt()) for (y in (s.top - grow).toInt() until (s.bottom + grow).toInt())
            if (x in 0 until bm.width && y in 0 until bm.height && f(bm.getPixel(x, y))) n++
        return n
    }
    /** pixels in the band between [s] grown by [g0] and by [g1] for which [f] holds */
    private fun band(bm: Bitmap, s: RectF, g0: Float, g1: Float, f: (Int) -> Boolean) = count(bm, s, g1, f) - count(bm, s, g0, f)
    private fun lum(bm: Bitmap, s: RectF): Double {
        var t = 0.0; var n = 0
        val x0 = (s.left + s.width() * 0.25f).toInt(); val x1 = (s.left + s.width() * 0.75f).toInt()
        val y0 = (s.top + s.height() * 0.25f).toInt(); val y1 = (s.top + s.height() * 0.75f).toInt()
        for (x in x0 until x1) for (y in y0 until y1) { val c = bm.getPixel(x, y); t += Color.red(c) + Color.green(c) + Color.blue(c); n++ }
        return t / n
    }

    /** the outline's reading on slot [i] of [b] against the plain bar [p]: gold on the cell's edge, gold far out, the icon's brightness */
    private class Read(val edge: Int, val far: Int, val iconUp: Double)
    private fun read(b: Bitmap, p: Bitmap, r: RectF): Read {
        val w = r.width()
        return Read(band(b, r, -w * 0.1f, w * 0.1f, gold) - band(p, r, -w * 0.1f, w * 0.1f, gold),
            band(b, r, w * 0.16f, w * 0.3f, gold) - band(p, r, w * 0.16f, w * 0.3f, gold),
            lum(b, r) - lum(p, r))
    }

    @Test fun theTapToCastBarOutlinesTheCastNoBurst() {
        val plain = draw(strip())
        val v = strip()
        val bad = ArrayList<String>()
        fun chk(what: String, ok: Boolean) { if (!ok) bad.add(what) }
        // being cast (Lightning Bolt, slot 3, tapped): a steady outline on the cell's edge
        tap(v, 2)
        v.onCastEv(ev("""{"type":"castev","v":"cb18","e":"start","s":[3],"c":[3],"d":2.5,"l":2.5}"""))
        adv(300)
        val c1 = draw(v); save(c1, "strip_casting_a")
        adv(180)
        val c2 = draw(v); save(c2, "strip_casting_b")
        val a = read(c1, plain, v.slotRect(2)); val b = read(c2, plain, v.slotRect(2))
        chk("casting: a gold outline on the cell's edge (+${a.edge} px)", a.edge > 250)
        chk("casting: nothing gold far out of the cell (+${a.far} px)", a.far < 40)
        chk("casting: the icon not washed gold (${a.iconUp})", a.iconUp < 12.0)
        chk("casting: steady - the same outline 180 ms later (${a.edge} vs ${b.edge} px)",
            kotlin.math.abs(a.edge - b.edge) <= maxOf(12, a.edge / 12))
        // the cast lands: gone at once, no burst
        v.onCastEv(ev("""{"type":"castev","v":"cb18","e":"ok","s":[3]}"""))
        adv(60)
        val d = draw(v); save(d, "strip_cast_landed")
        val l = read(d, plain, v.slotRect(2))
        chk("the cast landed: no outline, no burst (edge +${l.edge}, far +${l.far}, icon ${l.iconUp})", l.edge < 40 && l.far < 40 && l.iconUp < 12.0)
        // an instant (Healing Wave, slot 4) tapped: a brief outline, no burst, gone after INSTANT_MS
        tap(v, 3)
        v.onCastEv(ev("""{"type":"castev","v":"cb18","e":"ok","s":[4]}"""))
        adv(60)
        val i1 = draw(v); save(i1, "strip_instant_60ms")
        val ir = read(i1, plain, v.slotRect(3))
        chk("an instant: a brief gold outline (+${ir.edge} px)", ir.edge > 250)
        chk("an instant: no burst (far +${ir.far}, icon ${ir.iconUp})", ir.far < 40 && ir.iconUp < 12.0)
        adv(200)
        val i2 = draw(v); save(i2, "strip_instant_260ms")
        val ir2 = read(i2, plain, v.slotRect(3))
        chk("an instant: gone by 260 ms (+${ir2.edge} px)", ir2.edge < 40)
        // refused after a tap: the red flash kept
        tap(v, 6)
        v.onCastEv(ev("""{"type":"castev","v":"cb18","e":"fail","s":[7]}"""))
        val f = draw(v); save(f, "strip_refused")
        val fr = count(f, v.slotRect(6), 4f, red) - count(plain, v.slotRect(6), 4f, red)
        chk("refused: the red flash kept (+$fr px)", fr > 300)
        assertTrue("${bad.size} unread:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun theModelsOutlineClock() {
        val fb = CastStripModel.Feedback()
        fb.tapped(0, 1000L)
        fb.note(ev("""{"type":"castev","e":"start","s":[1],"c":[1],"d":3,"l":3}"""), 1100L)
        assertTrue("being cast: outlined", fb.look(0, 2500L).let { it.casting && !it.idle })
        fb.note(ev("""{"type":"castev","e":"ok","s":[1]}"""), 4100L)
        assertTrue("landed after its cast: nothing (no burst)", fb.look(0, 4110L).idle)
        fb.tapped(1, 5000L)
        fb.note(ev("""{"type":"castev","e":"ok","s":[2]}"""), 5050L)
        assertTrue("an instant: outlined at once", !fb.look(1, 5060L).idle)
        assertTrue("... for about 180 ms", !fb.look(1, 5050L + 150L).idle && fb.look(1, 5050L + 230L).idle)
        fb.note(ev("""{"type":"castev","e":"ok","s":[2]}"""), 9000L)
        assertTrue("a later cast from elsewhere: nothing", fb.look(1, 9010L).idle)
    }

    // ---------------------------------------------------------------- Home's normal buttons
    private val icons = listOf(136048, 136026, 135990, 136052, 135813, 136015, 135824, 136075)

    private fun band(cs: JSONObject?): Pair<CastView, Bitmap> {
        HomeSettings.init(app); CastSettings.init(app)
        val cast = CastView(app) { }
        cast.layout = CastView.Layout.DIAMONDS
        val ww = 1240; val hh = 354
        cast.measure(View.MeasureSpec.makeMeasureSpec(ww, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY))
        cast.layout(0, 0, ww, hh)
        fun layer() = JSONArray().apply { for (p in 1..8) put(JSONObject().put("p", p).put("k", "spell").put("id", 400 + p).put("i", icons[p - 1])) }
        val hud = JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1).put("pages", JSONArray().put(true).put(true).put(true))
            .put("L", JSONObject().put("n", layer()).put("lt", layer()).put("rt", layer()).put("lr", layer())))
        cast.update(hud)
        for (i in 0 until 20) { Thread.sleep(25); ShadowLooper.idleMainLooper() }
        cast.update(hud)
        val hs = JSONObject().put("g", 500.0)
        if (cs != null) hs.put("cs", cs)
        cast.update(JSONObject().put("hudS", hs))
        adv(400)
        return cast to draw(cast)
    }

    private fun goldIn(b: Bitmap, r: RectF, grow: Float) = count(b, r, grow) { c -> Color.red(c) > 200 && Color.green(c) > 150 && Color.blue(c) < 170 && Color.red(c) > Color.blue(c) + 60 }

    @Test fun homesNormalButtonGlowsWhileItsSpellIsCast() {
        val (v0, plain) = band(null)
        save(plain, "home_plain")
        // Lightning Bolt-like cast of the face top's spell (position 6 = id 406), 2.5 s, 0.4 s of it gone
        val (v1, casting) = band(JSONObject().put("k", "c").put("s", 499.6).put("e", 502.1).put("nm", "Spell").put("id", 406).put("i", icons[5]))
        save(casting, "home_casting_face")
        val bad = ArrayList<String>()
        /** the drawn positions (0..3 the D-pad, 4..7 the faces) whose box wears the casting gold */
        fun lit(v: CastView, b: Bitmap): List<Int> = (0 until 8).filter { p ->
            val q = RectF(); v.slotRect(p, q)
            goldIn(b, q, q.width() * 0.2f) - goldIn(plain, q, q.width() * 0.2f) > 250
        }
        // (the faces' places follow the ABXY layout: position 6's spell is drawn on one face, whichever)
        val l1 = lit(v1, casting)
        if (l1.size != 1 || l1[0] !in 4..7) bad.add("one face button wears the casting gold: lit $l1")
        // a D-pad button by its icon alone (a macro / an add-on with no id): the D-pad's up
        val (v2, byIcon) = band(JSONObject().put("k", "h").put("s", 499.6).put("e", 503.0).put("nm", "Spell").put("i", icons[1]))
        save(byIcon, "home_casting_dpad_by_icon")
        val l2 = lit(v2, byIcon)
        if (l2 != listOf(1)) bad.add("a channel matched by its icon lights the D-pad's up only: lit $l2")
        // a spell on no button: nothing
        val (_, none) = band(JSONObject().put("k", "c").put("s", 499.6).put("e", 502.1).put("nm", "Other").put("id", 999).put("i", 134400))
        val all = RectF(0f, 0f, none.width.toFloat(), none.height.toFloat())
        val n = goldIn(none, all, 0f) - goldIn(plain, all, 0f)
        if (n > 80) bad.add("a cast of a spell on no button lights nothing (+$n px)")
        assertTrue("${bad.size} unread:\n" + bad.joinToString("\n"), bad.isEmpty())
        v0.hashCode()
    }

    // ---------------------------------------------------------------- the small hold badge's charge ring
    /** the ring's stroke (px) on the ray right of the centre, and the glow's gap after it: the CHARGED ring at radius [r] */
    private fun ringRead(r: Float): Pair<Int, Int> {
        val s = (r * 4).toInt()
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink)
        HoldArt.chargeRing(c, s / 2f, s / 2f, r, 1f, true)
        save(b, "hold_ring_r${r.toInt()}")
        val y = s / 2
        val ink = Theme.ink
        fun isRing(px: Int) = Color.red(px) > 235 && Color.green(px) > 215 && Color.blue(px) > 90
        var stroke = 0; var x = (s / 2 + r * 0.8f).toInt(); var end = -1
        while (x < s) { if (isRing(b.getPixel(x, y))) { stroke++; end = x } else if (stroke > 0) break; x++ }
        // the glow straight after it: the first px past the stroke brighter than the ink (no dark band between)
        var gap = 0
        var gx = end + 1
        while (gx < s && gap < 20) {
            val p = b.getPixel(gx, y)
            if (Color.red(p) - Color.red(ink) > 40) break
            gap++; gx++
        }
        return stroke to gap
    }

    @Test fun theSmallChargeRingIsThinner() {
        val r = 40f
        val (stroke, gap) = ringRead(r)
        val old = r * 0.26f
        assertTrue("the ring's stroke $stroke px: 60-70 % of the old ${old} px (with a px of anti-aliasing)",
            stroke >= old * 0.6f - 1f && stroke <= old * 0.7f + 1f)
        assertTrue("the glow hugs the ring: $gap px of dark between", gap <= 1)
        ringRead(14f)
    }
}

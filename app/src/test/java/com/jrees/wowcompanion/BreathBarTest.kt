package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * THE BREATH BAR, THE APP'S HALF (Hub hub81; the user on test 1545: "The breath bar when underwater is showing on the top screen. It should
 * show below the cast and swing bar and flash the bottom screen red when below 25%"). Pinned: the "mirror" document's parse (breath first,
 * the game's label, the scale, paused, single screen mode's `cb`), the value moved on by the scale, the 25 % flash (breath and fatigue,
 * never feign death; back above 25 % or the timer gone = no flash), the colours (blue / yellow-orange / grey), the time's words, the slide
 * in and out, the bar's place right under the line it hangs from (and single screen mode's window under our top cast bar), the edge view's
 * red pulse (the single-mode DS menu's own painter, reused), and the host's wiring (the document, the bottom screen's edges, the top
 * screen's two windows in single screen mode).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BreathBarTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @After fun down() { MirrorTimers.Live.clear() }

    private fun t(name: String, v: Long, m: Long, s: Double = -1.0, p: Boolean = false, l: String? = null) =
        JSONObject().put("t", name).put("v", v).put("m", m).put("s", s).apply { if (p) put("p", 1); if (l != null) put("l", l) }
    private fun doc(vararg k: JSONObject, cb: JSONObject? = null, hid: Boolean = true) = JSONObject().put("type", "mirror").put("v", "hub82")
        .put("k", JSONArray().apply { for (x in k) put(x) }).apply { if (cb != null) put("cb", cb); if (hid) put("hid", 1) }

    @Test fun theDocumentParsesBreathFirstWithTheGamesLabel() {
        val s = MirrorTimers.parse(doc(t("EXHAUSTION", 30_000, 60_000, l = "Fatigue"), t("BREATH", 90_000, 180_000, l = "Breath")), 1000L)!!
        assertEquals(listOf(MirrorTimers.Kind.BREATH, MirrorTimers.Kind.EXHAUSTION), s.timers.map { it.kind })
        val b = s.timers[0]
        assertEquals(90_000L, b.value); assertEquals(180_000L, b.max); assertEquals(-1f, b.scale, 0f); assertFalse(b.paused)
        assertEquals("Breath", MirrorTimers.label(b))
        assertTrue(s.hid); assertNull(s.cb)
        assertNull("another document is not one", MirrorTimers.parse(JSONObject().put("type", "hub"), 0L))
        val bad = MirrorTimers.parse(doc(t("BREATH", 10, 0)), 0L)!!
        assertTrue("a timer with no max is dropped", bad.timers.isEmpty())
        val none = MirrorTimers.parse(JSONObject().put("type", "mirror").put("k", JSONArray()), 0L)!!
        assertTrue(none.timers.isEmpty())
        val cb = MirrorTimers.parse(doc(t("BREATH", 1, 2), cb = JSONObject().put("x", 852).put("y", 700).put("w", 216).put("h", 44)
            .put("W", 1920).put("H", 1080)), 0L)!!.cb
        assertEquals(MirrorTimers.Cb(852, 700, 216, 44, 1920, 1080), cb)
        // no label: our own words (es / fr in the i18n files)
        assertEquals("Breath", MirrorTimers.label(MirrorTimers.parse(doc(t("BREATH", 1, 2)), 0L)!!.timers[0]))
    }

    @Test fun theValueMovesOnByTheScaleAndThe25PercentFlash() {
        val s = MirrorTimers.parse(doc(t("BREATH", 60_000, 180_000)), 0L)!!
        val b = s.timers[0]
        assertEquals(50_000L, MirrorTimers.valueAt(b, 10_000L))
        assertFalse("33 %: no flash", MirrorTimers.low(b, 0L))
        assertTrue("at 24 %: the flash", MirrorTimers.low(b, 16_800L))
        assertTrue(MirrorTimers.anyLow(s, 20_000L))
        assertEquals(0L, MirrorTimers.valueAt(b, 120_000L))
        assertEquals("0:42", MirrorTimers.timeText(MirrorTimers.parse(doc(t("BREATH", 42_000, 180_000)), 0L)!!.timers[0], 0L))
        assertEquals("2:05", MirrorTimers.timeText(MirrorTimers.parse(doc(t("BREATH", 125_000, 180_000)), 0L)!!.timers[0], 0L))
        // paused: it holds
        val p = MirrorTimers.parse(doc(t("BREATH", 40_000, 180_000, p = true)), 0L)!!.timers[0]
        assertTrue(p.paused); assertEquals(40_000L, MirrorTimers.valueAt(p, 60_000L))
        // a refill (surfacing) climbs back over 25 %: the flash stops
        val r = MirrorTimers.parse(doc(t("BREATH", 20_000, 180_000, s = 10.0)), 0L)!!.timers[0]
        assertTrue(MirrorTimers.low(r, 0L)); assertFalse("back above 25 %", MirrorTimers.low(r, 3_000L))
        // fatigue flashes too, feign death never
        assertTrue(MirrorTimers.low(MirrorTimers.parse(doc(t("EXHAUSTION", 10_000, 60_000)), 0L)!!.timers[0], 0L))
        assertFalse(MirrorTimers.low(MirrorTimers.parse(doc(t("FEIGNDEATH", 10_000, 360_000)), 0L)!!.timers[0], 0L))
        // the timer gone (an empty document) or a stale one: nothing shown, no flash
        val gone = MirrorTimers.parse(JSONObject().put("type", "mirror").put("k", JSONArray()), 0L)!!
        assertFalse(MirrorTimers.anyLow(gone, 0L))
        assertTrue(MirrorTimers.shown(s, MirrorTimers.STALE_MS + 1L).isEmpty())
        assertEquals(1, MirrorTimers.shown(s, 5_000L).size)
    }

    @Test fun theColoursBlueYellowOrangeGrey() {
        val b = MirrorTimers.color(MirrorTimers.Kind.BREATH)
        assertTrue("breath blue", Color.blue(b) > 200 && Color.red(b) < 60)
        val f = MirrorTimers.color(MirrorTimers.Kind.EXHAUSTION)
        assertTrue("fatigue yellow-orange", Color.red(f) > 220 && Color.green(f) in 120..210 && Color.blue(f) < 60)
        val g = MirrorTimers.color(MirrorTimers.Kind.FEIGNDEATH)
        assertTrue("feign death grey", Color.red(g) == Color.green(g) && Color.green(g) == Color.blue(g))
    }

    @Test fun theSlideEasesInAndOut() {
        val sl = MirrorTimers.Slide()
        sl.step(true, 0L)
        assertEquals(0f, sl.k, 0f)
        assertTrue(sl.step(true, 100L)); assertTrue(sl.k > 0.3f && sl.k < 0.6f)
        sl.step(true, 200L); sl.step(true, 300L)
        assertEquals(1f, sl.k, 0f)
        assertFalse(sl.step(true, 316L))
        sl.step(false, 400L); assertTrue(sl.k < 1f && sl.k > 0f)
        sl.step(false, 500L); sl.step(false, 600L); sl.step(false, 700L)
        assertEquals(0f, sl.k, 0f)
        assertEquals(1f, MirrorTimers.ease(1f), 0f); assertTrue(MirrorTimers.ease(0.5f) > 0.5f)
    }

    @Test fun theBarHangsRightUnderItsLine() {
        val line = RectF(8f, 8f, 1232f, 36f)
        val s = 1f
        val one = BreathBarView.stack(line, 1, s, 1f)
        assertEquals(1, one.size)
        assertEquals(line.bottom + BreathBarView.GAP * s, one[0].top, 0.01f)
        assertEquals(BreathBarView.BAR_H * s, one[0].height(), 0.01f)
        assertEquals(line.left, one[0].left, 0.01f); assertEquals(line.right, one[0].right, 0.01f)
        val two = BreathBarView.stack(line, 2, s, 1f)
        assertEquals(two[0].bottom + BreathBarView.SEP * s, two[1].top, 0.01f)
        // sliding in: from behind the line (above its own place), never below it
        val half = BreathBarView.stack(line, 1, s, 0.5f)
        assertTrue(half[0].top < one[0].top)
        val gone = BreathBarView.stack(line, 1, s, 0f)
        assertTrue("at 0 it is tucked under the line", gone[0].bottom <= line.bottom + 0.01f)
        // single screen mode: the window right under our top cast bar (1080-line px scaled to the screen)
        val w = BreathBarView.singleBox(MirrorTimers.Cb(852, 700, 216, 44, 1920, 1080), 1920, 1080, 1)
        assertEquals(852, w.left); assertEquals(852 + 216, w.right)
        assertEquals(744 + BreathBarView.GAP.toInt(), w.top)
        assertEquals(BreathBarView.BAR_H.toInt(), w.height())
        val w2 = BreathBarView.singleBox(MirrorTimers.Cb(852, 700, 216, 44, 1920, 1080), 1920, 1080, 2)
        assertEquals((2 * BreathBarView.BAR_H + BreathBarView.SEP).toInt(), w2.height())
        val none = BreathBarView.singleBox(null, 1920, 1080, 1)
        assertEquals("no cb: centred", 960, (none.left + none.right) / 2)
    }

    /** fix/breath-bar (the user, 2026-12-01: "When going under water it flashes at 0 seconds for a bit before starting its normal timer") */
    @Test fun aTimerThatStartsAt0ShowsNothingUntilItsRealValue() {
        // the first document says 0 (the game's first read): nothing drawn, no "0:00", no red edges
        MirrorTimers.Live.onDoc(doc(t("BREATH", 0, 180_000, l = "Breath")), 1_000L)
        assertTrue("0 first: nothing shown", MirrorTimers.shown(MirrorTimers.Live.state, 1_000L).isEmpty())
        assertFalse("... and no flash", MirrorTimers.anyLow(MirrorTimers.Live.state, 1_000L))
        // then the real value: shown, counting down from it
        MirrorTimers.Live.onDoc(doc(t("BREATH", 179_000, 180_000, l = "Breath")), 2_000L)
        val shown = MirrorTimers.shown(MirrorTimers.Live.state, 2_000L)
        assertEquals(1, shown.size)
        assertEquals("2:59", MirrorTimers.timeText(shown[0], 2_000L))
        assertEquals("2:49", MirrorTimers.timeText(shown[0], 12_000L))
        // paused: held, no flicker to 0
        MirrorTimers.Live.onDoc(doc(t("BREATH", 150_000, 180_000, p = true)), 30_000L)
        assertEquals("2:30", MirrorTimers.timeText(MirrorTimers.shown(MirrorTimers.Live.state, 40_000L)[0], 40_000L))
        // drowning: a timer already shown with time left keeps its 0 (and the red edges)
        MirrorTimers.Live.onDoc(doc(t("BREATH", 0, 180_000)), 200_000L)
        assertEquals("a real 0 stays", 1, MirrorTimers.shown(MirrorTimers.Live.state, 200_000L).size)
        assertTrue(MirrorTimers.anyLow(MirrorTimers.Live.state, 200_000L))
        // stop: an empty document, gone
        MirrorTimers.Live.onDoc(JSONObject().put("type", "mirror").put("k", JSONArray()), 201_000L)
        assertTrue(MirrorTimers.shown(MirrorTimers.Live.state, 201_000L).isEmpty())
        // a new dive after the stop that starts at 0 again: hidden again (no 0 flash on the second dive either); fatigue at its real
        // value beside it still shows
        MirrorTimers.Live.onDoc(doc(t("BREATH", 0, 180_000), t("EXHAUSTION", 50_000, 60_000)), 300_000L)
        assertEquals(listOf(MirrorTimers.Kind.EXHAUSTION), MirrorTimers.shown(MirrorTimers.Live.state, 300_000L).map { it.kind })
        // pure: settle keeps a document with no 0 as it is
        val plain = MirrorTimers.parse(doc(t("BREATH", 5, 10)), 0L)!!
        assertTrue(MirrorTimers.settle(MirrorTimers.State.NONE, plain) === plain)
    }

    /** fix/breath-bar (the user, 2026-12-01: "the breath bar clips out of combat instead of going where the cast bar should go") */
    @Test fun inTheLineTheBarTakesTheLinesOwnBoxAndSingleModeNeverPassesTheEdges() {
        val line = RectF(8f, 262f, 1232f, 288f)
        val one = BreathBarView.stackIn(line, 1, 1f)
        assertEquals(line, one[0])
        val two = BreathBarView.stackIn(line, 2, 1f)
        assertEquals(line.bottom + BreathBarView.SEP, two[1].top, 0.01f); assertEquals(line.height(), two[1].height(), 0.01f)
        // single screen mode: a cast bar low on the screen - the bar right over it; at the right edge - kept EDGE inside, its width kept
        val low = BreathBarView.singleBox(MirrorTimers.Cb(852, 1040, 216, 40, 1920, 1080), 1920, 1080, 1)
        assertEquals(1040 - BreathBarView.GAP.toInt() - BreathBarView.BAR_H.toInt(), low.top)
        assertTrue(low.bottom <= 1080 - BreathBarView.EDGE.toInt())
        val right = BreathBarView.singleBox(MirrorTimers.Cb(1800, 600, 216, 44, 1920, 1080), 1920, 1080, 1)
        assertEquals(1920 - BreathBarView.EDGE.toInt(), right.right); assertEquals(216, right.width())
        val left = BreathBarView.singleBox(MirrorTimers.Cb(-40, 600, 216, 44, 1920, 1080), 1920, 1080, 1)
        assertEquals(BreathBarView.EDGE.toInt(), left.left); assertEquals(216, left.width())
        // the same box in a fight and out of one: the document's cb is the cast bar's one spot (a 2400 x 1080 screen: scaled)
        val a = BreathBarView.singleBox(MirrorTimers.Cb(852, 700, 216, 44, 1920, 1080), 2400, 1080, 1)
        assertEquals((852 * 2400f / 1920f).toInt(), a.left)
    }

    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun red(px: Int) = Color.red(px) > 120 && Color.red(px) > 2 * Color.green(px) && Color.red(px) > 2 * Color.blue(px)

    @Test fun theEdgesPulseRedUnder25PercentOnly() {
        Tr.init(app)
        val e = BreathEdgeView(app)
        var now = 0L
        e.clock = { now }; e.pulse = { SingleMenu.PULSE_MS / 2 }
        lay(e, 1240, 1080)
        fun shot(): Bitmap { val b = Bitmap.createBitmap(1240, 1080, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.BLACK); e.draw(c); return b }
        MirrorTimers.Live.onDoc(doc(t("BREATH", 90_000, 180_000)), 0L)
        assertFalse(e.flashing(0L)); assertFalse(red(shot().getPixel(3, 540)))
        MirrorTimers.Live.onDoc(doc(t("BREATH", 36_000, 180_000)), 0L)
        assertTrue("20 %: flashing", e.flashing(0L))
        val b = shot()
        for ((x, y) in listOf(3 to 540, 1236 to 540, 620 to 3, 620 to 1076)) assertTrue("the edge at $x,$y red", red(b.getPixel(x, y)))
        assertFalse("the middle untouched", red(b.getPixel(620, 540)))
        // the pulse: the single-mode DS menu's own beat
        e.pulse = { 0L }
        val lowA = Color.red(shot().getPixel(3, 540))
        e.pulse = { SingleMenu.PULSE_MS / 2 }
        assertTrue("the beat's height is brighter", Color.red(shot().getPixel(3, 540)) > lowA)
        // back above 25 % (a refill), the timer gone, feign death, switched off: no flash
        MirrorTimers.Live.onDoc(doc(t("BREATH", 36_000, 180_000, s = 10.0)), 0L)
        now = 2_000L
        assertFalse(e.flashing(now))
        MirrorTimers.Live.onDoc(JSONObject().put("type", "mirror").put("k", JSONArray()), now)
        assertFalse(e.flashing(now))
        MirrorTimers.Live.onDoc(doc(t("FEIGNDEATH", 10_000, 360_000)), now)
        assertFalse(e.flashing(now))
        MirrorTimers.Live.onDoc(doc(t("EXHAUSTION", 6_000, 60_000)), now)
        assertTrue("fatigue under 25 %", e.flashing(now))
        e.enabledHere = false
        assertFalse(e.flashing(now))
    }

    @Test fun theBarDrawsOnlyWhileATimerRunsAndSlides() {
        Tr.init(app)
        val v = BreathBarView(app, null)
        var now = 0L
        v.clock = { now }
        v.anchor = { out -> out.set(8f, 8f, 1232f, 36f); true }
        lay(v, 1240, 600)
        fun ink(): Int { val b = Bitmap.createBitmap(1240, 600, Bitmap.Config.ARGB_8888); val c = Canvas(b); v.draw(c)
            var n = 0; for (y in 36 until 90) for (x in 8 until 1232 step 4) if (Color.alpha(b.getPixel(x, y)) > 0) n++; return n }
        assertEquals("nothing running: nothing", 0, ink())
        /** frames every 50 ms up to [to] (the slide's own clock moves at most 100 ms a frame) */
        fun run(to: Long): Int { var n = 0; while (now < to) { now = minOf(to, now + 50L); n = ink() }; return n }
        MirrorTimers.Live.onDoc(doc(t("BREATH", 90_000, 180_000, l = "Breath")), 0L)
        ink()                                                           // (the slide's first frame)
        val mid = run(40L)
        val full = run(400L)
        assertTrue("sliding in from behind the line ($mid < $full)", mid in 1 until full)
        assertEquals(1f, v.slide.k, 0f)
        MirrorTimers.Live.onDoc(JSONObject().put("type", "mirror").put("k", JSONArray()), now)
        val out = run(600L)
        assertTrue("sliding out ($out)", out in 1 until full)
        run(900L)
        assertEquals(0, ink())
        v.enabledHere = false
        MirrorTimers.Live.onDoc(doc(t("BREATH", 90_000, 180_000)), now)
        run(1500L); assertEquals("switched off (single screen mode's Home)", 0, ink())
    }

    @Test fun theHostAndHomeAreWired() {
        fun f(rel: String) = listOf(File("../$rel"), File(rel)).first { it.canRead() }
        val src = "companion/app/src/main/java/com/jrees/wowcompanion"
        val host = f("$src/CompanionHost.kt").readText()
        assertTrue("the host reads the add-on's document", Regex("\"mirror\" -> .*MirrorTimers\\.Live\\.onDoc").containsMatchIn(host))
        assertTrue("the bottom screen's edges", host.contains("BreathEdgeView(this)"))
        assertTrue("single screen mode: the top screen's windows", host.contains("sub(\"breath\")") && host.contains("sub(\"breathEdge\")"))
        val home = f("$src/HomeView.kt").readText()
        assertTrue("Home lays the bar under its cast line", home.contains("BreathBarView(context, castView)") && home.contains("breathAnchor"))
        val menu = f("$src/SingleMenuView.kt").readText()
        assertTrue("the DS menu's red edges are the shared painter", menu.contains("paintEdges(c, W, H, a, pEdge)"))
        for (lang in listOf("es", "fr")) {
            val tr = f("companion/app/src/main/assets/companion/i18n/$lang.json").readText()
            for (w in listOf("Breath", "Fatigue", "Feign Death")) assertTrue("$lang has \"$w\"", tr.contains("\"$w\":"))
        }
        assertNotNull(BreathEdgeView::class.java)
    }
}

package com.jrees.wowcompanion

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/**
 * A FIGHT THAT STARTS IN A ROOM, In fights = Top screen (the user on test 1705, 2026-12-28: "the animation swoops into place very weirdly and
 * the icons do not look right"; "Blurry or wrong size"): back Home the top screen's pieces have the very places, sizes and ways of a
 * fight that starts on Home, although the page itself is still sliding in. And (test 1706: "it like uses just blatantly different icons
 * without the glyphs"; "it also just appeared when pressiing b, it didnt animate up") they rise from the band once the page has landed, and
 * look the same whatever game window is still open behind the room
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1240dp-h1080dp-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WingsRoomFightTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    private class FakeLayer : TopWings.Layer {
        override val topW = 1920
        override val topH = 1080
        var places = 0
        override fun place(left: IntArray?, right: IntArray?) { if (left != null || right != null) places++ }
        override fun redraw() {}
        override fun redrawIn(ms: Long) {}
        override fun close() {}
    }

    @After fun down() {
        TopWings.wanted = false; TopWings.painter = null; TopWings.maker = null; TopWings.aw = null
        TopWings.snap(false)
        // one object for the whole app: nothing of the last page may answer for the next one
        for ((n, v) in listOf("originOk" to false, "originX" to 0f, "originY" to 0f, "bandW" to 0, "bandH" to 0, "travel" to 242.0, "dirtyPaths" to true))
            TopWings::class.java.getDeclaredField(n).apply { isAccessible = true }.set(TopWings, v)
        HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
    }

    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
    }
    private fun settle(n: Int = 60) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }
    private fun fight(home: HomeView, on: Boolean) {
        home.onFull(JSONObject().put("type", "full").put("actionbar", JSONObject().put("hud", JSONObject().put("ok", true))
            .put("hudS", JSONObject().put("c", on))), true)
        home.tick()
    }

    private class Page(val home: HomeView, val cast: CastView, val room: FrameLayout)

    private fun page(): Page {
        app.getSharedPreferences("home", 0).edit().clear().commit()
        HomeSettings.init(app); Settings.init(app); Tr.init(app)
        HomeLayoutStore.character(null)
        HomeLayoutStore.set(HomeLayout().copy(fight = HomeLayout.FightBand.TOP))
        val act = Robolectric.buildActivity(Activity::class.java).setup().get()
        val content = FrameLayout(act); act.setContentView(content, ViewGroup.LayoutParams(W, H))
        val room = FrameLayout(act); content.addView(room, FrameLayout.LayoutParams(W, H))
        val map = MapView(act); val cast = CastView(act) { }; val chat = ChatView(act) { }
        room.addView(map); room.addView(cast); room.addView(chat)
        val home = HomeView(act, map, cast, chat) { }
        content.addView(home, FrameLayout.LayoutParams(W, H))
        home.forceLive = true
        home.borrow()
        home.onPadMap(PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m188","m":{"page":1,"sets":[],"dpad":{"on":true,"want":true,"ct":1,"cc":1,"pv":0,"gsw":1}}}"""))!!)
        TopWings.maker = { FakeLayer() }
        TopWings.painter = cast; TopWings.aw = true; TopWings.wanted = true
        lay(home)
        cast.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", JSONArray()))))
        fight(home, false)
        ShadowLooper.idleMainLooper(); lay(home); settle(); lay(home)
        return Page(home, cast, room)
    }

    /** every piece's box on the top screen: at its spot, and part of the way there */
    @Suppress("UNCHECKED_CAST")
    private fun ways(): Map<String, List<Float>> {
        val f = TopWings::class.java.getDeclaredField("paths").apply { isAccessible = true }.get(TopWings) as Map<WingsPlan.Piece, WingsSeam.Path>
        return f.entries.sortedBy { it.key.name }.associate { (k, p) ->
            val out = ArrayList<Float>()
            for (ms in listOf(p.totalMs, 300.0, 380.0)) { val b = FloatArray(4); p.topBox(ms, b); out += b.toList() }
            k.name to out
        }
    }
    /** where the ways start: the band's spot, size and rise as the app read them */
    private fun start(h: HomeView): String {
        fun t(n: String) = TopWings::class.java.getDeclaredField(n).apply { isAccessible = true }.get(TopWings)
        fun v(n: String) = HomeView::class.java.getDeclaredField(n).apply { isAccessible = true }.get(h)
        return "origin ${t("originX")},${t("originY")} of ${t("bw")}x${t("bh")}, band ${t("bandW")}x${t("bandH")}, travel ${t("travel")}, rest ${v("wingsRestTop")} away ${v("wingsAwayTop")}"
    }
    /** the band as it stands: its box, its look, and where the L chip's way starts (mm) */
    private fun band(p: Page): String {
        fun c(n: String) = CastView::class.java.getDeclaredField(n).apply { isAccessible = true }.get(p.cast)
        val b = android.graphics.RectF(); p.cast.wingSrc(WingsPlan.Piece.CHIP_L, b)
        val paths = TopWings::class.java.getDeclaredField("paths").apply { isAccessible = true }.get(TopWings) as Map<*, *>
        val way = paths[WingsPlan.Piece.CHIP_L]?.let { w -> (WingsSeam.Path::class.java.getDeclaredField("c0").apply { isAccessible = true }.get(w) as DoubleArray).toList() }
        val loc = IntArray(2); p.cast.getLocationOnScreen(loc)
        return "at ${loc.toList()} ${p.cast.width}x${p.cast.height} ${p.cast.layout} castTop ${c("castTop")} line ${c("bottomLine")} chip $b way $way; ${start(p.home)}"
    }
    private val notes = ArrayList<String>()
    private fun rise(): List<Double> = List(60) { settle(1); sigma() }
    private fun sigma(): Double = TopWings.sigmaAt(android.view.animation.AnimationUtils.currentAnimationTimeMillis())

    @Test fun aFightFromARoomLooksLikeOneFromHome() {
        val a = page()
        assertTrue(a.home.isShown)
        notes += "A rest: " + band(a)
        fight(a.home, true)
        notes += "A fight: " + band(a)
        val riseHome = rise()
        settle()
        assertTrue(a.home.fightShown())
        val normal = ways()
        val startA = start(a.home)
        assertTrue("the pieces have their ways: $normal", normal.size >= 4)
        down()

        val b = page()
        // the room opens: Home gives the band back, the room draws it over its whole page
        b.home.giveBack(); b.home.visibility = View.GONE
        lay(b.room); lay(b.cast)
        fight(b.home, true); settle(10)
        // B: Home shows, and its page starts above the screen (CompanionHost.roomMotionStart)
        b.home.visibility = View.VISIBLE
        b.home.borrow()
        notes += "B borrowed: " + band(b)
        b.home.land()
        b.home.translationY = -H.toFloat()
        var moving = true
        b.home.arriving = { moving }
        ShadowLooper.idleMainLooper(); lay(b.home)
        settle(10)
        assertEquals("the band waits at its rest while the page comes in", 0.0, sigma(), 0.5)
        b.home.translationY = 0f; moving = false
        b.home.fightRise()                                                    // CompanionHost.roomMotionEnd
        assertTrue("it starts at the band, not at its spot", sigma() < 40.0)
        val seen = rise()
        val total = TopWings::class.java.getDeclaredField("totalMs").apply { isAccessible = true }.getDouble(TopWings)
        // (Robolectric runs the band's animator in one step; the pieces' own clock past the seam runs by frames in both)
        for (n in seen.indices) assertEquals("frame $n: the very motion of a fight on Home\n$riseHome\n$seen", riseHome[n], seen[n], 17.0)
        assertTrue("on its way for some frames: $seen", seen.count { it > 1.0 && it < total - 1.0 } >= 3)
        assertEquals("and stands at its spot", total, sigma(), 0.5)
        lay(b.home)
        val fromRoom = ways()
        notes += "B landed: " + band(b)
        assertEquals("the same start\n" + notes.joinToString("\n"), startA, start(b.home))
        assertEquals(normal.keys, fromRoom.keys)
        for ((k, want) in normal) for (i in want.indices) assertEquals("$k value $i: $want / ${fromRoom[k]}\n${notes.joinToString("\n")}", want[i], fromRoom[k]!![i], 1.5f)
    }

    /** the pieces as the top screen draws them, the game's window open behind the room ([usable] false) or not */
    private fun picture(p: Page, usable: Boolean): android.graphics.Bitmap {
        p.cast.update(JSONObject().put("hudS", JSONObject().put("g", 500.0).put("c", true).put("bu", if (usable) 1 else 0)))
        settle(80)
        val out = android.graphics.Bitmap.createBitmap(900, 900, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        for ((n, pc) in WingsPlan.Piece.values().withIndex()) {
            val src = android.graphics.RectF(); if (!p.cast.wingSrc(pc, src)) continue
            val x = (n % 3) * 300f; val y = (n / 3) * 300f; val k = minOf(290f / src.width(), 290f / src.height())
            p.cast.drawWing(c, pc, android.graphics.RectF(x, y, x + src.width() * k, y + src.height() * k), 1_000_000L)
        }
        return out
    }

    @Test fun theSameButtonsWithAGameWindowStillOpen() {
        val p = page()
        val out = picture(p, usable = false)
        fight(p.home, true); settle()
        val open = picture(p, usable = false); val shut = picture(p, usable = true)
        assertTrue("the same picture", open.sameAs(shut))
        assertTrue("out of a fight the game's own collapsed look stays", !out.sameAs(shut))
    }

    @Test fun bRightAfterTheRoomNeverLeavesItAtRest() {
        val p = page()
        p.home.giveBack(); p.home.visibility = View.GONE
        lay(p.room); lay(p.cast); fight(p.home, true); settle(10)
        p.home.visibility = View.VISIBLE
        p.home.arriving = { true }                                            // a motion whose end never comes
        p.home.borrow(); p.home.land(); lay(p.home)
        ShadowLooper.idleMainLooper(700, java.util.concurrent.TimeUnit.MILLISECONDS); settle()
        assertTrue(p.home.fightShown())
        assertTrue("the fight's page all the same", sigma() > 100.0)
        // another room opened before the page landed: nothing plays there
        p.home.giveBack(); p.home.visibility = View.GONE; lay(p.room); lay(p.cast)
        p.home.visibility = View.VISIBLE; p.home.borrow(); p.home.giveBack(); p.home.visibility = View.GONE
        settle(); p.home.fightRise()
    }
}

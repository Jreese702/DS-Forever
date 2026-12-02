package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
 * THE BREATH BAR ON THE REAL [HomeView] + [CastView] (Hub hub81; the user on test 1545: "The breath bar when underwater is showing on the
 * top screen. It should show below the cast and swing bar and flash the bottom screen red when below 25%"). Pinned: the bar right under the
 * band's cast and swing line at rest, right under the fight strip in a Top-screen fight (with a cast running), in the cast bar's look -
 * blue breath, yellow-orange fatigue -; the bottom screen's edges red at 20 % and not at 50 %; single screen mode's top-screen windows (the
 * bar under our top cast bar's box, the red edges). With BREATH_SHOTS set: full breath, about 50 % in a fight, 20 % with the red edge,
 * fatigue, single screen mode, and sheet.png of them all (half size: small files).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class BreathShotsTest {
    private val out: File? = System.getenv("BREATH_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val G = 5000.0
    /** CastBarPlace's (internal to the companion module): the cast line's gap under it and its height at rest, frame px */
    private val LINE_GAP = 2f
    private val LINE_BAR = 14f

    @After fun down() { MirrorTimers.Live.clear(); HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout()) }

    private fun lay(v: View, w: Int = W, h: Int = H) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }
    private fun field(o: Any, name: String): Any? = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o)
    private fun setField(o: Any, name: String, v: Any?) { o.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(o, v) }

    private class Page(val home: HomeView, val cast: CastView)

    private fun art() { System.getenv("HOME_LAYOUT_ART")?.let { root ->
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) } }

    private val chatLines = listOf("general" to "[General] Thornbrook: anyone near the lake?", "say" to "Oswin says: the murlocs are under the pier",
        "loot" to "You receive loot: Murloc Fin.", "party" to "[Party] Iselle: swimming down now", "system" to "Quest accepted: The Sunken Chest")

    /** FightCastStripShotsTest's page: Home for [layout], the add-on's fight word [fight], the hud state [hudS] */
    private fun page(layout: HomeLayout, fight: Boolean, hudS: JSONObject? = null): Page {
        art()
        for ((o, name) in listOf(HomeSettings to "home", Settings to "settings", CastSettings to "cast")) {
            val sp = app.getSharedPreferences(name, 0).apply { edit().clear().commit() }
            o.javaClass.getDeclaredField("prefs").apply { isAccessible = true }.set(null, sp)
        }
        HomeSettings.init(app); Settings.init(app); Tr.init(app)
        HomeLayoutStore.character(null)
        HomeLayoutStore.set(layout)
        CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null
        setField(PartyModel.live, "party", null)
        val holder = FrameLayout(app)
        val map = MapView(app); val cast = CastView(app) { }; val chat = ChatView(app) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        val home = HomeView(app, map, cast, chat) { }
        home.pageZoomOn = false
        home.borrow()
        home.onPadMap(PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m188","m":{"page":1,"sets":[],"dpad":{"on":true,"want":true,"ct":1,"cc":0}}}"""))!!)
        lay(home)
        cast.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", JSONArray()))))
        val st = (hudS ?: JSONObject()).put("c", fight).put("g", G)
        val ab = JSONObject().put("hud", JSONObject().put("ok", true)).put("hudS", st)
        home.onFull(JSONObject().put("type", "full").put("map", JSONObject().put("zone", "Elwynn Forest").put("pvp", "contested"))
            .put("actionbar", ab), true)
        cast.update(ab)
        val lines = JSONArray()
        for ((i, l) in chatLines.withIndex()) lines.put(JSONObject().put("i", i + 1).put("ch", l.first).put("text", l.second))
        home.onChat(JSONObject().put("v", "chat40").put("s", 1).put("n", chatLines.size).put("lines", lines))
        home.tick()
        ShadowLooper.idleMainLooper()
        lay(home)
        HomeView::class.java.getDeclaredMethod("changed").apply { isAccessible = true }.invoke(home)
        settle()
        lay(home)
        return Page(home, cast)
    }

    @Suppress("UNCHECKED_CAST")
    private fun boxes(home: HomeView): Map<String, RectF> = (field(home, "now") as Map<Any, RectF>).entries.associate { it.key.toString() to RectF(it.value) }
    private fun bar(home: HomeView) = field(home, "breathBar") as BreathBarView

    private fun t(name: String, v: Long, m: Long, l: String) = JSONObject().put("t", name).put("v", v).put("m", m).put("s", -1).put("l", l)
    private fun mirror(vararg k: JSONObject, cb: JSONObject? = null) {
        MirrorTimers.Live.onDoc(JSONObject().put("type", "mirror").put("v", "hub82").put("hid", 1)
            .put("k", JSONArray().apply { for (x in k) put(x) }).apply { if (cb != null) put("cb", cb) }, SystemClock.uptimeMillis())
    }
    private fun casting(name: String) = JSONObject().put("k", "c").put("s", G - 0.9).put("e", G + 1.1).put("nm", name)

    /** the bottom screen: Home, the room bar under it, the red edges over both (as the host lays them) */
    private fun render(p: Page, name: String?): Bitmap {
        val b = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        bar(p.home).slide.set(1f)                                        // (the slide in: pinned in BreathBarTest)
        val edge = BreathEdgeView(app).apply { pulse = { SingleMenu.PULSE_MS / 2 } }
        lay(edge, W, 1080)
        for (pass in 0..1) {
            setField(p.home, "clockText", "9:51 AM"); setField(p.home, "batteryPct", 98)
            lay(p.home)
            val c = Canvas(b); c.drawColor(Theme.ink); p.home.draw(c)
            val st = Strip(app) { }
            st.active = Room.HOME
            st.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(Strip.HEIGHT, View.MeasureSpec.EXACTLY))
            st.layout(0, 0, W, Strip.HEIGHT)
            c.save(); c.translate(0f, H.toFloat()); st.draw(c); c.restore()
            edge.draw(c)
            if (pass == 0) { Thread.sleep(150); ShadowLooper.idleMainLooper() }
        }
        if (name != null) shots[name] = b
        save(b, name)
        return b
    }
    private val shots = LinkedHashMap<String, Bitmap>()
    private fun save(b: Bitmap, name: String?) {
        val d = out ?: return
        if (name == null) return
        File(d, "$name.png").outputStream().use { Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun red(px: Int) = Color.red(px) > 120 && Color.red(px) > 2 * Color.green(px) && Color.red(px) > 2 * Color.blue(px)
    private fun blue(px: Int) = Color.blue(px) > 120 && Color.blue(px) > Color.red(px) + 60
    private fun orange(px: Int) = Color.red(px) > 150 && Color.green(px) > 70 && Color.blue(px) < Color.green(px) - 30
    /** the bar's fill sampled across its middle row (away from the words): how many px pass [ok] */
    private fun fill(b: Bitmap, r: RectF, upTo: Float, ok: (Int) -> Boolean): Int {
        var n = 0
        val y = r.centerY().toInt()
        var x = r.left + r.width() * 0.25f
        while (x < r.left + r.width() * upTo) { if (ok(b.getPixel(x.toInt(), y))) n++; x += 4f }
        return n
    }

    @Test fun theBarHangsUnderTheCastLineAndTheEdgesFlashUnder25Percent() {
        val s = W / 1240f                                             // (the band's frame width)
        // full breath at rest (out of combat): fix/breath-bar (the user, 2026-12-01: "the breath bar clips out of combat instead of going
        // where the cast bar should go") - IN the band's cast line, the cast bar's own place: its foot the line's, inside the band, under
        // every button, never over the chat's or the map's tops
        mirror(t("BREATH", 180_000, 180_000, "Breath"))
        val rest = page(HomeLayout(), fight = false)
        val full = render(rest, "breath_full_out_of_combat")
        val bars = boxes(rest.home).getValue("BARS")
        val laid = bar(rest.home).laid()
        assertEquals(1, laid.size)
        assertEquals("on the band's cast line: its foot the line's", bars.bottom - LINE_GAP * s, laid[0].bottom, 0.6f)
        assertTrue("inside the band (${laid[0]} in $bars)", laid[0].top >= bars.top && laid[0].bottom <= bars.bottom)
        val cv = rest.cast; val sr = RectF(); var foot = 0f
        for (pos in 0 until 8) { cv.slotRect(pos, sr); foot = maxOf(foot, bars.top + sr.bottom) }
        assertTrue("under every button (${laid[0].top} >= $foot)", laid[0].top >= foot)
        assertTrue("at least the cast line's height (${laid[0].height()})", laid[0].height() >= LINE_BAR * s - 0.5f)
        for ((k, r) in boxes(rest.home)) if (k != "BARS" && k != "FIGHT_CAST" && r.width() > 0f && r.height() > 0f && r.top >= bars.bottom - 0.5f)
            assertTrue("over no part under the band ($k $r)", r.top >= laid[0].bottom - 0.5f)
        assertTrue("blue for breath (${fill(full, laid[0], 0.9f, ::blue)})", fill(full, laid[0], 0.9f, ::blue) > 150)

        // out of combat with a cast on the line: the cast keeps the line, the bar hangs under it until it ends
        val rc = page(HomeLayout(), fight = false, hudS = JSONObject().put("cs", casting("Hearthstone")))
        render(rc, "breath_rest_casting")
        val rl = bar(rc.home).laid()
        assertEquals("a cast on the line: right under the band", boxes(rc.home).getValue("BARS").bottom + BreathBarView.GAP * s, rl[0].top, 0.6f)
        assertFalse("100 %: no red edge", red(full.getPixel(3, 540)))

        // about 50 % in a Top-screen fight, a cast running: right under the fight strip across the top
        mirror(t("BREATH", 90_000, 180_000, "Breath"))
        val l = HomeLayout(cast = HomeLayout.CastDock.UNDER_CHAT, fight = HomeLayout.FightBand.TOP)
        val f = page(l, fight = true, hudS = JSONObject().put("aa", true).put("sw", JSONObject().put("k", 0).put("s", G - 1.2).put("d", 2.6))
            .put("cs", casting("Frostbolt")))
        val half = render(f, "breath_half_in_combat")
        val strip = boxes(f.home).getValue("FIGHT_CAST")
        val fl = bar(f.home).laid()
        assertEquals("right under the fight strip", strip.bottom + BreathBarView.GAP * s, fl[0].top, 0.6f)
        assertTrue("half full: blue to the middle", fill(half, fl[0], 0.45f, ::blue) > 60)
        assertEquals("... and not past it", 0, fill(half, RectF(fl[0].left + fl[0].width() * 0.4f, fl[0].top, fl[0].right, fl[0].bottom), 0.9f, ::blue))
        assertFalse("50 %: no red edge", red(half.getPixel(3, 540)))

        // 20 %: the edges pulse red
        mirror(t("BREATH", 36_000, 180_000, "Breath"))
        val low = page(HomeLayout(), fight = false)
        val lb = render(low, "breath_20_red_edges")
        for ((x, y) in listOf(3 to 540, W - 4 to 540, W / 2 to 3, W / 2 to 1076)) assertTrue("the edge at $x,$y red", red(lb.getPixel(x, y)))

        // fatigue: yellow-orange, the game's label (in the cast line out of combat too)
        mirror(t("EXHAUSTION", 40_000, 60_000, "Fatigue"))
        val fat = page(HomeLayout(), fight = false)
        val fb = render(fat, "fatigue")
        val fz = bar(fat.home).laid()
        assertEquals("fatigue in the cast line too", boxes(fat.home).getValue("BARS").bottom - LINE_GAP * s, fz[0].bottom, 0.6f)
        assertTrue("yellow-orange for fatigue (${fill(fb, fz[0], 0.6f, ::orange)})", fill(fb, fz[0], 0.6f, ::orange) > 60)
        assertFalse("67 %: no red edge", red(fb.getPixel(3, 540)))

        single()
        sheet()
    }

    /** single screen mode: the top screen (1920 x 1080) with our top cast bar's box (a stand-in), the "breath" window under it, the red
     *  edges' window over everything (20 %) - laid as CompanionHost.singleBreathSync lays them */
    private fun single() {
        val sw = 1920; val sh = 1080
        val cb = MirrorTimers.Cb(852, 700, 216, 44, 1920, 1080)
        mirror(t("BREATH", 36_000, 180_000, "Breath"), cb = JSONObject().put("x", cb.x).put("y", cb.y).put("w", cb.w).put("h", cb.h).put("W", 1920).put("H", 1080))
        val b = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(46, 62, 74))                               // (the game behind: under water)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.rgb(32, 46, 58); c.drawRect(0f, sh * 0.62f, sw.toFloat(), sh.toFloat(), p)
        // our top cast bar's stand-in (the add-on draws it in the game): its box, a cast part way
        val castV = CastView(app) { }
        p.color = Color.argb(200, 0, 0, 0); c.drawRoundRect(RectF(cb.x.toFloat(), cb.y + 14f, (cb.x + cb.w).toFloat(), cb.y + 28f), 7f, 7f, p)
        p.color = Color.rgb(255, 178, 0); c.drawRoundRect(RectF(cb.x + 2f, cb.y + 16f, cb.x + cb.w * 0.6f, cb.y + 26f), 5f, 5f, p)
        val win = BreathBarView.singleBox(MirrorTimers.Live.state.cb, sw, sh, 1)
        assertEquals("under our top cast bar", cb.y + cb.h + BreathBarView.GAP.toInt(), win.top)
        val u = sh / 1080f
        val v = BreathBarView(app, castV).apply {
            unit = { u }
            anchor = { o -> o.set(0f, -BreathBarView.GAP * u, width.toFloat(), -BreathBarView.GAP * u); true }
        }
        lay(v, win.width(), win.height())
        v.slide.set(1f)
        c.save(); c.translate(win.left.toFloat(), win.top.toFloat()); v.draw(c); c.restore()
        val e = BreathEdgeView(app).apply { pulse = { SingleMenu.PULSE_MS / 2 } }
        lay(e, sw, sh)
        assertTrue("20 %: the top screen's edges flash", e.flashing(SystemClock.uptimeMillis()))
        e.draw(c)
        // 20 %: the blue fill over the window's left fifth (its middle row; the label stands over part of it)
        val cy = win.centerY()
        val blueN = (win.left + 3 until win.left + win.width() / 5).count { blue(b.getPixel(it, cy)) }
        assertTrue("the bar is drawn in its window, blue to 20 % ($blueN)", blueN > 4)
        assertFalse("... and not past it", blue(b.getPixel(win.left + win.width() * 2 / 3, cy)))
        assertTrue("the top screen's edge red", red(b.getPixel(3, 540)))
        shots["single_screen"] = b
        save(b, "single_screen")
        singleLow()
    }

    /** fix/breath-bar: single screen mode with our top cast bar standing low (no room left above the HUD: the add-on's cbGeo puts it
     *  under the block) - the bar right OVER it, never past the screen's foot; the same width as the cast bar */
    private fun singleLow() {
        val sw = 1920; val sh = 1080
        val cb = MirrorTimers.Cb(1700, 1036, 216, 44, 1920, 1080)
        mirror(t("BREATH", 120_000, 180_000, "Breath"), cb = JSONObject().put("x", cb.x).put("y", cb.y).put("w", cb.w).put("h", cb.h).put("W", 1920).put("H", 1080))
        val b = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(46, 62, 74))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.argb(200, 0, 0, 0); c.drawRoundRect(RectF(cb.x.toFloat(), cb.y + 14f, (cb.x + cb.w).toFloat(), cb.y + 28f), 7f, 7f, p)
        val win = BreathBarView.singleBox(MirrorTimers.Live.state.cb, sw, sh, 1)
        assertTrue("inside the screen ($win)", win.left >= 0 && win.right <= sw && win.top >= 0 && win.bottom <= sh)
        assertEquals("right over the cast bar", cb.y - BreathBarView.GAP.toInt() - BreathBarView.BAR_H.toInt(), win.top)
        assertEquals("the cast bar's width", minOf(cb.w, sw - 2 * BreathBarView.EDGE.toInt()), win.width())
        assertTrue("kept off the right edge", win.right <= sw - BreathBarView.EDGE.toInt())
        val u = sh / 1080f
        val v = BreathBarView(app, CastView(app) { }).apply {
            unit = { u }
            anchor = { o -> o.set(0f, -BreathBarView.GAP * u, width.toFloat(), -BreathBarView.GAP * u); true }
        }
        lay(v, win.width(), win.height())
        v.slide.set(1f)
        c.save(); c.translate(win.left.toFloat(), win.top.toFloat()); v.draw(c); c.restore()
        assertTrue("drawn in its window", (win.left + 3 until win.left + win.width() / 3).count { blue(b.getPixel(it, win.centerY())) } > 4)
        shots["single_screen_low_cast_bar"] = b
        save(b, "single_screen_low_cast_bar")
    }

    private fun sheet() {
        val d = out ?: return
        val tw = 620; val th = 540
        val cols = 2; val rows = (shots.size + cols - 1) / cols
        val sheet = Bitmap.createBitmap(cols * tw, rows * (th + 28), Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet); c.drawColor(Color.rgb(16, 16, 20))
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 18f }
        for ((i, e) in shots.entries.withIndex()) {
            val x = (i % cols) * tw; val y = (i / cols) * (th + 28)
            val src = e.value
            val k = minOf(tw.toFloat() / src.width, th.toFloat() / src.height)
            val dw = src.width * k; val dh = src.height * k
            c.drawBitmap(src, null, RectF(x + (tw - dw) / 2f, y + 28f, x + (tw + dw) / 2f, y + 28f + dh), Paint(Paint.FILTER_BITMAP_FLAG))
            c.drawText(e.key, x + 8f, y + 20f, tp)
        }
        File(d, "sheet.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

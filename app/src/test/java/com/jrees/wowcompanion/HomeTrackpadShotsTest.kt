package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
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
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * HOME'S TRACK PAD WIDGET ON THE REAL [HomeView] (issue 552, a player: "i want an option to swap the chat or map into a trackpad"; the
 * user 2026-12-13: "The track pad should be a new home widget"): off Home by default; at the chat's foot and the map's, S / M / L; a
 * finger's drag in its well moves the game's pointer, a quick tap left-clicks, its buttons click; the launcher's arrow on from a touch
 * and off after; Edit Home open: no touch reaches the game. With TRACKPAD_WIDGET_SHOTS set (and HOME_LAYOUT_ART = an art root) the
 * pictures are written there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeTrackpadShotsTest {
    private val out: File? = System.getenv("TRACKPAD_WIDGET_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val homes = ArrayList<HomeView>()

    @After fun down() {
        for (h in homes) runCatching { h.editCancel() }
        HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
    }

    private fun lay(v: View, w: Int = W, h: Int = H) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }
    private fun setField(o: Any, name: String, v: Any?) { o.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(o, v) }
    private fun field(o: Any, name: String): Any? = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o)

    private val PAD = JSONObject().put("v", "pad22").put("x", 0).put("y", 12).put("cw", 6).put("ch", 2).put("cols", 40).put("pw", 1920).put("ph", 1080)
        .put("rows", JSONObject().put("qpick", 3).put("qact", 4).put("pfocus", 9))
        .put("sizes", JSONObject().put("qpick", 40).put("qact", 40).put("pfocus", 31))
    private fun quests(): JSONObject {
        val focused = JSONObject().put("id", 60).put("title", "Kobold Candles").put("zone", "Elwynn Forest").put("lv", 7).put("slot", 1)
            .put("watch", 1).put("focus", true)
            .put("obj", JSONArray().put(JSONObject().put("t", "Wax Candles: 3/8").put("have", 3).put("need", 8)))
        return JSONObject().put("plv", 7).put("focus", 60).put("rwMode", "id").put("list", JSONArray().put(focused)).put("pad", PAD).put("cb", false)
    }
    private val chatLines = listOf("general" to "[General] Thornbrook: LF2M Deadmines", "guild" to "[Guild] Mirelle: grats on 12!",
        "say" to "Oswin says: anyone near Goldshire?", "loot" to "You receive loot: Broken Boar Tusk.", "party" to "[Party] Brannoc: pulling next pack")

    // the bags: the backpack and three worn bags; the backpack's strip longer than the widget
    private fun it(bag: Int, slot: Int, id: Int, icon: Int, name: String, q: Int = 1, count: Int = 1, extra: (JSONObject) -> Unit = {}) =
        JSONObject().put("bag", bag).put("slot", slot).put("id", id).put("icon", icon).put("count", count).put("quality", q).put("name", name)
            .put("itype", "Consumable").apply(extra)
    private fun bagsDoc(): JSONObject {
        val items = JSONArray()
        val icons = listOf(134873, 136000, 135987, 132161, 136076, 132208, 135130, 132266, 136078, 135898, 135908, 132329)
        for (s in 1..12) items.put(it(0, s, 1000 + s, icons[s - 1], "Thing $s", q = if (s % 4 == 0) 2 else if (s == 7) 0 else 1,
            count = if (s % 3 == 0) 5 else 1) { o -> if (s != 7) o.put("use", true) })
        items.put(it(0, 13, 2489, 135130, "Two-Handed Sword", q = 3) { o -> o.put("equip", "INVTYPE_2HWEAPON").put("itype", "Weapon") })
        items.put(it(0, 14, 1076, 136078, "Band of Thorns", q = 2) { o -> o.put("equip", "INVTYPE_FINGER").put("itype", "Armor") })
        items.put(it(1, 1, 4865, 132266, "Ruined Pelt", q = 0, count = 3))
        items.put(it(2, 2, 929, 134873, "Healing Potion", count = 4) { o -> o.put("use", true) })
        items.put(it(2, 5, 2287, 136000, "Haunch of Meat", count = 12) { o -> o.put("use", true) })
        val rows = JSONObject(); for (b in 0..3) rows.put("bag$b", 20 + b)
        return JSONObject().put("money", 123456).put("free", 30).put("total", 58)
            .put("bags", JSONArray().put(JSONObject().put("bag", 0).put("slots", 16).put("free", 2))
                .put(JSONObject().put("bag", 1).put("slots", 14).put("free", 13).put("icon", 133633))
                .put(JSONObject().put("bag", 2).put("slots", 14).put("free", 12).put("icon", 133634))
                .put(JSONObject().put("bag", 3).put("slots", 14).put("free", 14).put("icon", 133635)))
            .put("items", items).put("pad", JSONObject(PAD.toString()).put("rows", rows))
    }

    private class Page(val home: HomeView, val strip: Strip, val cast: CastView)

    private fun art() { System.getenv("HOME_LAYOUT_ART")?.let { root ->
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) } }

    private fun page(layout: HomeLayout): Page {
        art()
        app.getSharedPreferences("home", 0).edit().clear().commit()
        HomeSettings.init(app); Settings.init(app); Tr.init(app)
        HomeLayoutStore.character(null)
        HomeLayoutStore.set(layout)
        CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null
        val holder = FrameLayout(app)
        val map = MapView(app); val cast = CastView(app) { }; val chat = ChatView(app) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        val home = HomeView(app, map, cast, chat) { }
        homes += home
        home.forceLive = true
        home.borrow()
        home.onPadMap(PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m188","m":{"page":1,"sets":[],"dpad":{"on":true,"want":true,"ct":1,"cc":0,"gsw":1}}}"""))!!)
        lay(home)
        cast.roomBarOn = true
        cast.roomBar = HoldTalk.DEFAULT_DIRS
        cast.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", JSONArray()))))
        val ab = JSONObject().put("hud", JSONObject().put("ok", true)).put("hudS", JSONObject().put("c", false).put("g", 5000.0))
        home.onFull(JSONObject().put("type", "full").put("map", JSONObject().put("zone", "Elwynn Forest").put("pvp", "contested"))
            .put("actionbar", ab).put("bags", bagsDoc()), true)
        cast.update(ab)
        val q = quests()
        QuestItem.Cd.onQuests(q, true); map.onQuests(q); home.onQuests(q, true)
        val lines = JSONArray()
        for ((i, l) in chatLines.withIndex()) lines.put(JSONObject().put("i", i + 1).put("ch", l.first).put("text", l.second))
        home.onChat(JSONObject().put("v", "chat40").put("s", 1).put("n", chatLines.size).put("lines", lines))
        home.tick()
        ShadowLooper.idleMainLooper()
        lay(home)
        HomeView::class.java.getDeclaredMethod("changed").apply { isAccessible = true }.invoke(home)
        settle()
        lay(home)
        val strip = Strip(app) { }
        strip.active = Room.HOME
        home.onEditChrome = { v ->
            strip.editRibbon = v?.let { ev -> { c: Canvas, w: Float, top: Float, g0: Float, g1: Float -> ev.drawRibbon(c, w, top, g0, g1) } }
            strip.editTick = v != null
            strip.editBar = v?.let { ev -> { c: Canvas, layer: Int -> ev.drawBar(c, layer) } }
            strip.editPose = v?.let { ev -> { r: Room, o: FloatArray -> ev.roomPose(r, o) } }
            strip.editApps = v?.apps()
        }
        home.roomBar = strip
        strip.showOrder(RoomBar.shown(HomeSettings.layout), 0L)
        return Page(home, strip, cast)
    }

    /** draws the page twice, the shared tooltip's fade waited out between (the tooltip's window is known after it) */
    private fun paint(p: Page) {
        val b = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        for (pass in 0..1) { lay(p.home); p.home.draw(Canvas(b)); if (pass == 0) settle(30) }
        b.recycle()
    }

    private fun shot(p: Page, name: String) {
        val o = out ?: return
        val b = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        for (pass in 0..1) {
            setField(p.home, "clockText", "10:07 AM"); setField(p.home, "batteryPct", 85)
            lay(p.home)
            val c = Canvas(b); c.drawColor(Theme.ink)
            p.home.draw(c)
            p.strip.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(Strip.HEIGHT, View.MeasureSpec.EXACTLY))
            p.strip.layout(0, 0, W, Strip.HEIGHT)
            c.save(); c.translate(0f, H.toFloat()); p.strip.draw(c); c.restore()
            if (pass == 0) settle(30)                                        // the shared tooltip's quarter second and fade
        }
        File(o, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    @Suppress("UNCHECKED_CAST")
    private fun boxes(home: HomeView): Map<String, RectF> = (field(home, "now") as Map<Any, RectF>).entries.associate { it.key.toString() to RectF(it.value) }
    private fun padAt(d: HomeLayout.ModDock, z: HomeLayout.ModSize = HomeLayout.ModSize.M) =
        HomeLayout(cast = HomeLayout.CastDock.ACROSS).withMod(HomeLayout.ModId.TRACKPAD, HomeLayout.Mod(HomeLayout.ModId.TRACKPAD, d, z))
    /** a finger's quick tap at Home's ([x], [y]) */
    private fun tap(home: HomeView, x: Float, y: Float) {
        val t0 = SystemClock.uptimeMillis()
        val d = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, x, y, 0); home.dispatchTouchEvent(d); d.recycle()
        settle(3)
        val u = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0); home.dispatchTouchEvent(u); u.recycle()
        settle(3)
    }

    /** what reached the game (InputSink's worker thread) */
    private class Rec : InputSink.Sink {
        val ops = java.util.Collections.synchronizedList(ArrayList<String>())
        override fun key(xKeycode: Int, down: Boolean) { ops += "key $xKeycode $down" }
        override fun tap(fx: Float, fy: Float) { ops += "tap" }
        override fun moveBy(dx: Int, dy: Int) { ops += "move $dx $dy" }
        override fun button(right: Boolean, down: Boolean) { ops += "button ${if (right) "R" else "L"} ${if (down) "down" else "up"}" }
        override fun showPointer(on: Boolean) { ops += "pointer $on" }
    }
    private fun waitFor(r: Rec, what: (List<String>) -> Boolean): List<String> {
        val until = System.currentTimeMillis() + 3_000L
        while (System.currentTimeMillis() < until) { val s = synchronized(r.ops) { r.ops.toList() }; if (what(s)) return s; Thread.sleep(10) }
        return synchronized(r.ops) { r.ops.toList() }
    }
    private fun touch(home: HomeView, a: Int, x: Float, y: Float, t0: Long) {
        val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), a, x, y, 0); home.dispatchTouchEvent(e); e.recycle()
    }
    private var sinkWas: InputSink.Sink? = null
    @org.junit.Before fun sinkIn() { sinkWas = InputSink.sink }
    @After fun sinkOut() { InputSink.sink = sinkWas; InputSink.trackpadOn = false }

    @Test fun offHomeByDefault() {
        val p = page(HomeLayout(cast = HomeLayout.CastDock.ACROSS))
        assertNull(boxes(p.home)["TRACKPAD"])
    }

    @Test fun atTheChatsFootAndTheMapsBySize() {
        val p = page(padAt(HomeLayout.ModDock.FOOT_CHAT))
        val b = boxes(p.home).getValue("TRACKPAD"); val chat = boxes(p.home).getValue("CHAT")
        assertEquals("size M", HomeModules.trackpadH(HomeLayout.ModSize.M), b.height(), 0.5f)
        assertTrue("under the chat: $b / $chat", chat.bottom <= b.top + 0.5f && kotlin.math.abs(chat.left - b.left) < 0.5f)
        shot(p, "01_chat_foot_M")
        val q = page(padAt(HomeLayout.ModDock.FOOT_MAP, HomeLayout.ModSize.L))
        val bm = boxes(q.home).getValue("TRACKPAD"); val map = boxes(q.home).getValue("MAP")
        assertTrue(map.bottom <= bm.top + 0.5f)
        assertTrue("L, or what the map spares over its minimum (at least S)", bm.height() >= HomeModules.trackpadH(HomeLayout.ModSize.S) - 0.5f)
        shot(q, "02_map_foot_L")
        val s = page(padAt(HomeLayout.ModDock.FOOT_CHAT, HomeLayout.ModSize.S))
        assertEquals(HomeModules.trackpadH(HomeLayout.ModSize.S), boxes(s.home).getValue("TRACKPAD").height(), 0.5f)
        shot(s, "03_chat_foot_S")
    }

    @Test fun aDragMovesThePointerATapClicksTheButtonsClickAndTheArrowComesAndGoes() {
        val r = Rec(); InputSink.sink = r
        val p = page(padAt(HomeLayout.ModDock.FOOT_CHAT))
        val b = boxes(p.home).getValue("TRACKPAD")
        // a drag in the well: moves, the arrow on first
        val x0 = b.centerX(); val y0 = b.top + 60f
        val t0 = SystemClock.uptimeMillis()
        touch(p.home, MotionEvent.ACTION_DOWN, x0, y0, t0)
        for (i in 1..10) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); touch(p.home, MotionEvent.ACTION_MOVE, x0 + i * 10f, y0 + i * 4f, t0) }
        touch(p.home, MotionEvent.ACTION_UP, x0 + 100f, y0 + 40f, t0)
        var ops = waitFor(r) { o -> o.count { it.startsWith("move") } >= 5 }
        assertEquals("the arrow on at the touch", "pointer true", ops.first())
        val dx = ops.filter { it.startsWith("move") }.sumOf { it.split(' ')[1].toInt() }
        val dy = ops.filter { it.startsWith("move") }.sumOf { it.split(' ')[2].toInt() }
        assertEquals("1.6x the finger's way", 160.0, dx.toDouble(), 2.0); assertEquals(64.0, dy.toDouble(), 2.0)
        assertFalse("a drag is no click", ops.any { it.startsWith("button") })
        assertTrue(p.home.trackpadWidget().arrowOn())
        // a quick tap: a left click
        r.ops.clear()
        tap(p.home, x0, y0)
        ops = waitFor(r) { o -> o.contains("button L up") }
        assertEquals(listOf("button L down", "button L up"), ops.filter { it.startsWith("button") })
        // the right button (the second of the two under the well)
        r.ops.clear()
        tap(p.home, b.left + b.width() * 0.75f, b.bottom - 44f)
        ops = waitFor(r) { o -> o.contains("button R up") }
        assertEquals(listOf("button R down", "button R up"), ops.filter { it.startsWith("button") })
        shot(p, "04_after_a_drag")
        // the arrow goes ARROW_MS after the last touch
        r.ops.clear()
        ShadowSystemClock.advanceBy(Duration.ofMillis(HomeTrackpadView.ARROW_MS + 100)); ShadowLooper.idleMainLooper()
        ops = waitFor(r) { o -> o.contains("pointer false") }
        assertTrue(ops.contains("pointer false")); assertFalse(p.home.trackpadWidget().arrowOn())
    }

    @Test fun editHomeOpenNoTouchReachesTheGame() {
        val r = Rec(); InputSink.sink = r
        val p = page(padAt(HomeLayout.ModDock.FOOT_CHAT))
        val b = boxes(p.home).getValue("TRACKPAD")
        assertTrue(p.home.editOpen(EditStop.CHAT)); settle(40)
        assertTrue(p.home.trackpadWidget().editing)
        val t0 = SystemClock.uptimeMillis()
        touch(p.home, MotionEvent.ACTION_DOWN, b.centerX(), b.top + 60f, t0)
        for (i in 1..5) touch(p.home, MotionEvent.ACTION_MOVE, b.centerX() + i * 10f, b.top + 60f, t0)
        touch(p.home, MotionEvent.ACTION_UP, b.centerX() + 50f, b.top + 60f, t0)
        Thread.sleep(200)
        assertTrue("nothing: ${r.ops}", r.ops.none { it.startsWith("move") || it.startsWith("button") || it == "pointer true" })
        shot(p, "05_edit_home")
    }
}

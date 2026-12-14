package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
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
import org.junit.Before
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
import java.io.File
import java.time.Duration

/**
 * THE CUSTOM PIN ON BOTH MAPS (the user, 2026-11-30: "On both maps I want to be able to press A in an empty space to set and focus a
 * custom pin. I want it to add it to my tracker list kind of like the polestar objective and be able to clear it if needed. It should
 * also auto clear itself when I get close to it"), off the device: Home's map module (its controls page cursor, its long press, its
 * list row, Home's card, the small map's arrow and way) and the Map room (its cursor, its long press, its list row). The checks run
 * always (on a made-up Elwynn Forest unless PIN_ART_ROOT names an art root: its ui / fonts and worldmap 947 / 1415 / 1429 are copied
 * once under build/); with PIN_SHOTS_DIR set the pictures are written there.
 *   PIN_SHOTS_DIR=<dir> PIN_ART_ROOT=<root> gradlew :app:testModernDebugUnitTest --tests "*CustomPinShotsTest*"
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CustomPinShotsTest {
    private val out: File? = System.getenv("PIN_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    // Elwynn Forest's world rect (continent 0): top, bottom, left, right
    private val T = -7939.583; private val B = -10254.166; private val L = 1535.4166; private val R = -1935.4166
    private fun wx(y: Double) = T - y * (T - B)
    private fun wy(x: Double) = L - x * (L - R)
    private val PX = 0.42; private val PY = 0.62                 // the player

    private fun art() {
        val root = File("build/tmp/pin-art").absoluteFile
        val wm = File(root, "worldmap")
        val src = System.getenv("PIN_ART_ROOT")
        if (src != null) {
            for (d in listOf("ui", "fonts")) if (!File(root, d).isDirectory) File(src, d).takeIf { it.isDirectory }?.copyRecursively(File(root, d))
            for (id in listOf("947", "1415", "1429")) if (!File(wm, id).isDirectory) File(src, "worldmap/$id").takeIf { it.isDirectory }?.copyRecursively(File(wm, id))
        }
        val maps = listOf(
            Triple(947, "Azeroth", JSONObject().put("mapType", 1).put("parent", 0).put("rect", JSONArray(listOf(1, 14824.5254, -19900.1797, 8723.958, -12087.4941)))),
            Triple(1415, "Eastern Kingdoms", JSONObject().put("mapType", 2).put("parent", 947).put("rect", JSONArray(listOf(0, 7466.6001, -16000, 16000, -19199.9004)))),
            Triple(1429, "Elwynn Forest", JSONObject().put("mapType", 3).put("parent", 1415).put("rect", JSONArray(listOf(0, T, B, L, R)))))
        val man = JSONObject()
        for ((id, name, o) in maps) {
            man.put("$id", JSONObject().put("name", name).put("mapType", o.getInt("mapType")).put("parent", o.getInt("parent")).put("overlays", 0))
            val d = File(wm, "$id").apply { mkdirs() }
            if (File(d, "index.json").isFile && File(d, "base.webp").isFile) continue
            File(d, "index.json").writeText(o.put("uiMapID", id).put("name", name).put("w", 1002).put("h", 668).put("overlays", JSONArray()).toString())
            val b = Bitmap.createBitmap(501, 334, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val (a, z) = when (id) { 947 -> Color.rgb(40, 70, 110) to Color.rgb(30, 50, 90); 1415 -> Color.rgb(150, 130, 90) to Color.rgb(110, 96, 64)
                else -> Color.rgb(74, 110, 52) to Color.rgb(40, 70, 34) }
            c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 501f, 334f, a, z, Shader.TileMode.CLAMP) })
            val road = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(150, 124, 84); strokeWidth = 9f; style = Paint.Style.STROKE }
            c.drawLine(40f, 300f, 460f, 60f, road)
            File(d, "base.webp").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        if (!File(wm, "manifest.json").isFile || src == null) File(wm, "manifest.json").writeText(man.toString())
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, root)
    }

    private fun lang(l: String) {
        if (l != "en") listOf(File("../companion/app/src/main/assets/companion/i18n/$l.json"), File("companion/app/src/main/assets/companion/i18n/$l.json"))
            .firstOrNull { it.canRead() }?.let { Tr.load(l, it.readText()) }
        Tr.setChoice(app, l)
    }

    private fun mapDoc(x: Double = PX, y: Double = PY) = JSONObject().put("ok", true).put("mapID", 1429).put("zone", "Elwynn Forest")
        .put("subzone", "Goldshire").put("x", x).put("y", y).put("wx", wx(y)).put("wy", wy(x)).put("facing", 2.4)
        .put("rect", JSONObject().put("c", 0).put("t", T).put("b", B).put("l", L).put("r", R))
        .put("quests", JSONArray().put(JSONObject().put("questID", 7).put("x", 0.55).put("y", 0.48).put("title", "Kobold Camp Cleanup"))
            .put(JSONObject().put("questID", 33).put("x", 0.30).put("y", 0.80).put("title", "Wolves Across the Border")))
    private fun questsDoc() = JSONObject().put("plv", 6).put("list", JSONArray()
        .put(JSONObject().put("id", 7).put("title", "Kobold Camp Cleanup").put("lv", 6).put("watch", 1).put("focus", true).put("zone", "Elwynn Forest")
            .put("obj", JSONArray().put(JSONObject().put("t", "Kobold Vermin slain: 4/10"))))
        .put(JSONObject().put("id", 33).put("title", "Wolves Across the Border").put("lv", 6).put("watch", 1).put("zone", "Elwynn Forest")
            .put("obj", JSONArray().put(JSONObject().put("t", "Tough Wolf Meat: 2/8")))))

    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }

    @Before fun fresh() { CustomPin.reset(); lang("en") }
    private var frameDelayWas: Duration? = null
    private val homes = ArrayList<Pair<HomeView, MapView>>()
    @After fun done() {
        for ((h, m) in homes) { m.worldDone(); h.giveBack() }
        homes.clear()
        ShadowLooper.idleMainLooper()
        org.robolectric.shadows.ShadowChoreographer.setPaused(false)
        frameDelayWas?.let { org.robolectric.shadows.ShadowChoreographer.setFrameDelay(it) }
        CustomPin.reset()
        lang("en")
    }

    // ---------------------------------------------------------------- Home's map module

    private class Rig(val home: HomeView, val map: MapView)

    /** Home with its map module open on Elwynn Forest, the quest list's page (HomeMapControlsShotsTest's rig, without the buffs) */
    private fun home(open: Boolean = true): Rig {
        if (frameDelayWas == null) frameDelayWas = org.robolectric.shadows.ShadowChoreographer.getFrameDelay()
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        art()
        HomeSettings.init(app)
        Settings.init(app)
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val top = FrameLayout(act)
        act.setContentView(top)
        val holder = FrameLayout(act)
        val map = MapView(act); val cast = CastView(act) { }; val chat = ChatView(act) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        top.addView(holder)
        val home = HomeView(act, map, cast, chat) { }
        top.addView(home, FrameLayout.LayoutParams(W, H))
        home.borrow()
        lay(home, W, H)
        cast.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", JSONArray()))))
        home.onFull(JSONObject().put("type", "full").put("map", JSONObject().put("zone", "Elwynn Forest").put("pvp", "contested"))
            .put("actionbar", JSONObject().put("hud", JSONObject().put("ok", true))), true)
        map.update(mapDoc(), 0)
        val q = questsDoc()
        map.onQuests(q); home.onQuests(q, true)
        home.tick()
        ShadowLooper.idleMainLooper()
        lay(home, W, H)
        HomeView::class.java.getDeclaredMethod("changed").apply { isAccessible = true }.invoke(home)
        settle(); lay(home, W, H)
        if (open) { assertTrue(home.openMapModule()); settle(); lay(home, W, H) }
        homes.add(home to map)
        return Rig(home, map)
    }

    private var padN = 0
    private fun key(r: Rig, k: String) { r.home.auraPad(JSONObject().put("k", k).put("n", ++padN)); ShadowLooper.idleMainLooper(); draw(r.home) }

    private fun draw(home: HomeView): Bitmap {
        val bm = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(bm); c.drawColor(Theme.ink)
        home.draw(c)
        return bm
    }
    private fun shot(r: Rig, name: String) {
        val d = out ?: return
        d.mkdirs()
        val bm = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        val strip = Strip(app) { }
        for (i in 0 until 40) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper(); draw(r.home) }   // the rows settle
        for (pass in 0..2) {
            val c = Canvas(bm); c.drawColor(Theme.ink)
            r.home.draw(c)
            lay(strip, W, Strip.HEIGHT)
            c.save(); c.translate(0f, H.toFloat()); strip.draw(c); c.restore()
            ShadowLooper.idleMainLooper(); Thread.sleep(120); ShadowLooper.idleMainLooper()
        }
        File(d, "$name.png").outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** the map's cursor on the controls page, put on ([u], [v]) of the zone (the sticks' end result) */
    private fun cursorAt(r: Rig, u: Float, v: Float) {
        for ((f, x) in listOf("curU" to u, "curV" to v)) MapView::class.java.getDeclaredField(f).apply { isAccessible = true }.setFloat(r.map, x)
        r.map.invalidate(); draw(r.home); draw(r.home)
    }

    @Test fun homeControlsAOnAnEmptySpotSetsAndFocusesThePinAOnItClearsIt() {
        val r = home()
        key(r, "PADDRIGHT")
        assertEquals(HomeMapPages.Page.CONTROLS, r.home.mapPageNow())
        cursorAt(r, 0.50f, 0.58f)
        assertEquals("the cursor over an empty spot says A Set pin", CustomPin.SET_WORD, r.map.pinHint())
        key(r, "PAD1")
        val p = CustomPin.pin
        assertNotNull("A on an empty spot: the pin", p)
        assertTrue("... focused", CustomPin.focused)
        assertEquals(0, p!!.cont); assertEquals(1429, p.map); assertEquals("Elwynn Forest", p.zone)
        assertEquals("its world yards from the zone's rect", wx(0.58), p.wx, 0.5)
        assertEquals(wy(0.50), p.wy, 0.5)
        draw(r.home)
        assertFalse("drawn on the map", r.map.pinDrawn()[0].isNaN())
        assertEquals("Home's card is the pin's", CustomPin.WORD, r.map.focusedCard()?.title)
        assertTrue("the rim arrow's target", r.map.pinArrowOn())
        assertEquals("over the pin: A Clear pin", CustomPin.CLEAR_WORD, r.map.pinHint())
        shot(r, "01_home_controls_pin_set")
        key(r, "PAD1")
        assertNull("A on the pin clears it", CustomPin.pin)
        assertEquals(CustomPin.SET_WORD, r.map.pinHint())
        key(r, "PAD1")
        assertNotNull("A again: a pin again", CustomPin.pin)
        // a new pin elsewhere replaces it
        cursorAt(r, 0.62f, 0.40f)
        key(r, "PAD1")
        assertEquals("one pin: the new one", wy(0.62), CustomPin.pin!!.wy, 0.5)
    }

    @Test fun homeLongPressOnAnEmptySpotSetsItOnAQuestDiscDoesNot() {
        val r = home()
        draw(r.home); draw(r.home)
        // the open map's numbered discs this frame (their screen spots)
        val n = MapView::class.java.getDeclaredField("bubbleN").apply { isAccessible = true }.getInt(r.map)
        val xy = MapView::class.java.getDeclaredField("bubbleXY").apply { isAccessible = true }.get(r.map) as FloatArray
        assertTrue("the quests' discs are drawn ($n)", n > 0)
        r.map.pinLong(xy[0], xy[1])
        assertNull("a long press on a quest's disc: no pin (its tap still focuses it)", CustomPin.pin)
        // an empty spot right of the list, half way down
        val ex = r.map.width * 0.72f; val ey = r.map.height * 0.30f
        r.map.pinLong(ex, ey)
        assertNotNull("a long press on an empty spot: the pin", CustomPin.pin)
        draw(r.home)
        val at = r.map.pinDrawn()
        assertEquals("its point where the finger was", ex, at[0], 2f)
        assertEquals(ey, at[1], 2f)
        r.map.pinLong(at[0], at[1] - 20f)
        assertNull("a long press on the pin clears it", CustomPin.pin)
    }

    @Test fun theTrackerRowFocusesUnfocusesAndClears() {
        val r = home()
        CustomPin.set(CustomPin.Pin(0, wx(0.30), wy(0.66), 1429, 0.66, 0.30, "Elwynn Forest", 1L))
        draw(r.home); draw(r.home)
        assertTrue("the list holds the pin's row", MapList.PIN in r.map.listItemKeys())
        val keys = r.map.listItemKeys()
        assertEquals("above the tracked quests (under the portrait and Polestar's row when they are there)", keys.indexOfFirst { it > 0 } - 1,
            keys.indexOf(MapList.PIN))
        val card = r.map.pinCardNow()!!
        assertEquals(CustomPin.WORD, card.title)
        assertEquals("the zone, then the distance", "Elwynn Forest", card.objectives[0].first)
        val d = Math.hypot(wx(0.30) - wx(PY), wy(0.66) - wy(PX))
        assertEquals("${Math.round(d)} yd", card.objectives[1].first)
        // the list's cursor onto the row
        repeat(6) { if (r.map.listSel() != MapList.PIN) key(r, "PADDUP") }
        assertEquals(MapList.PIN, r.map.listSel())
        shot(r, "02_home_list_pin_row")
        key(r, "PAD1")
        assertFalse("A on the row: unfocused", CustomPin.focused)
        assertEquals("Home's card back on the quest", "Kobold Camp Cleanup", r.map.focusedCard()?.title)
        assertFalse(r.map.pinArrowOn())
        key(r, "PAD1")
        assertTrue("A again: focused", CustomPin.focused)
        // a quest picked from the list: the pin lets the focus go (it stays)
        key(r, "PADDDOWN")
        key(r, "PAD1")
        assertFalse("a quest's focus pick takes the focus from the pin", CustomPin.focused)
        assertNotNull(CustomPin.pin)
        repeat(3) { if (r.map.listSel() != MapList.PIN) key(r, "PADDUP") }
        key(r, "PAD3")
        assertNull("X on the row clears it", CustomPin.pin)
        assertFalse(MapList.PIN in r.map.listItemKeys())
        assertTrue("the cursor stays in the list", r.map.listSel() != 0)
    }

    @Test fun reachedWithinTenYardsItClearsItselfAndSaysSo() {
        val r = home()
        val pwx = wx(PY); val pwy = wy(PX)
        CustomPin.set(CustomPin.Pin(0, pwx + 40.0, pwy, 1429, PX, PY - 40.0 / (T - B), "Elwynn Forest", 1L))
        r.map.updatePos(JSONObject().put("x", PX).put("y", PY).put("wx", pwx).put("wy", pwy))
        assertEquals(40.0, CustomPin.distance()!!, 0.01)
        r.map.updatePos(JSONObject().put("x", PX).put("y", PY).put("wx", pwx + 29.0).put("wy", pwy))
        assertNotNull("11 yd: not yet", CustomPin.pin)
        r.map.updatePos(JSONObject().put("x", PX).put("y", PY).put("wx", pwx + 30.5).put("wy", pwy))
        assertNull("9.5 yd: reached, gone", CustomPin.pin)
        val f = MapView::class.java.getDeclaredField("noteText").apply { isAccessible = true }
        assertEquals(CustomPin.REACHED_LINE, f.get(r.map))
        // on another continent the pin stays, with no distance
        CustomPin.set(CustomPin.Pin(1, 100.0, 100.0, 1438, 0.5, 0.5, "Teldrassil", 2L))
        r.map.updatePos(JSONObject().put("x", PX).put("y", PY).put("wx", pwx).put("wy", pwy))
        assertNotNull(CustomPin.pin)
        assertEquals(CustomPin.OTHER_ZONE, r.map.pinCardNow()!!.objectives.last().first)
        assertFalse("no arrow to another continent", r.map.pinArrowOn())
    }

    @Test fun homesSmallMapShowsThePinItsWayAndHomesCard() {
        val r = home(open = false)
        // 32 yd north-east of the player: on the small map's field (80 yd across)
        CustomPin.set(CustomPin.Pin(0, wx(PY) + 25.0, wy(PX) - 20.0, 1429, 0.0, 0.0, "Elwynn Forest", 1L))
        r.map.updatePos(JSONObject().put("x", PX).put("y", PY).put("wx", wx(PY)).put("wy", wy(PX)))
        settle(); lay(r.home, W, H); draw(r.home); draw(r.home)
        assertFalse("the pin on the small map", r.map.pinDrawn()[0].isNaN())
        assertTrue("its way: the route's dots and arrows", r.map.pinWayShown())
        assertEquals(CustomPin.WORD, r.map.focusedCard()?.title)
        shot(r, "03_home_small_map_pin")
        // far off (another zone of the continent): the rim arrow points at it
        CustomPin.set(CustomPin.Pin(0, wx(PY) + 1500.0, wy(PX) - 900.0, 1429, 0.0, 0.0, "Stormwind City", 3L))
        draw(r.home); draw(r.home)
        assertTrue(r.map.pinArrowOn())
        shot(r, "04_home_small_map_pin_far")
    }

    @Test fun homeListInSpanish() {
        lang("es")
        val r = home()
        CustomPin.set(CustomPin.Pin(1, 100.0, 100.0, 1438, 0.5, 0.5, "Teldrassil", 2L))
        draw(r.home); draw(r.home)
        assertEquals("Otra zona", Tr.t(CustomPin.OTHER_ZONE))
        assertEquals("Marcador personal", Tr.t(CustomPin.WORD))
        shot(r, "05_home_list_pin_es")
    }

    // ---------------------------------------------------------------- the Map room

    private fun frames(v: View, n: Int = 4): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (i in 0 until n) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16))
            ShadowLooper.idleMainLooper()
            val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        }
        return b
    }
    private fun roomShot(v: View, name: String) {
        val d = out ?: return
        val b = frames(v)
        d.mkdirs()
        File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun <T> field(v: WorldMapRoomView, name: String): T {
        val f = WorldMapRoomView::class.java.getDeclaredField(name); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") return f.get(v) as T
    }
    private var n = 0
    private fun rkey(v: WorldMapRoomView, k: String) { v.onMapPad(JSONObject().put("n", ++n).put("k", k)); frames(v, 2) }

    private fun room(): WorldMapRoomView {
        art()
        Settings.init(app)
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = WorldMapRoomView(act)
        act.setContentView(v)
        v.loadArt()
        val until = System.currentTimeMillis() + 10_000L
        while (!field<Boolean>(v, "artReady") && System.currentTimeMillis() < until) { ShadowLooper.idleMainLooper(); Thread.sleep(10) }
        assertTrue("the art read", field<Boolean>(v, "artReady"))
        v.update(mapDoc())
        val log = JSONArray()
        for ((slot, q) in listOf(7 to "Kobold Camp Cleanup", 33 to "Wolves Across the Border").withIndex())
            log.put(JSONObject().put("id", q.first).put("title", q.second).put("zone", "Elwynn Forest").put("lv", 6).put("slot", slot + 1).put("watch", 1)
                .put("obj", JSONArray().put(JSONObject().put("t", "Kobold Vermin slain: 4/10"))))
        v.onQuests(JSONObject().put("list", log).put("plv", 6).put("maxQ", 25))
        lay(v, W, H)
        v.onShown()
        frames(v)
        val pic = System.currentTimeMillis() + 5_000L
        while (v.pictureBytes == 0L && System.currentTimeMillis() < pic) { ShadowLooper.idleMainLooper(); Thread.sleep(10); frames(v, 1) }
        return v
    }

    /** the user's pick 2026-12-13 ("Party rows in the Map room"): Home's party rows (1655) in the room's list too */
    @Test fun mapRoomListsThePartyAndAOnAMemberPinsThem() {
        val v = room()
        fun mem(n: String, x: Double, y: Double, cls: String, col: String) =
            JSONObject().put("n", n).put("c", cls).put("col", col).put("wx", wx(y)).put("wy", wy(x)).put("cont", 0)
        fun pos(vararg g: JSONObject) {
            val a = JSONArray(); for (m in g) a.put(m)
            v.updatePos(JSONObject().put("x", PX).put("y", PY).put("mapID", 1429).put("grp", a).put("grpN", g.size)); frames(v, 2)
        }
        val anna = mem("Anna", 0.50, 0.55, "PRIEST", "ffffffff"); val bert = mem("Bert", 0.30, 0.70, "WARRIOR", "ffc69b6d")
        pos(anna, bert)
        assertEquals(listOf("Anna", "Bert"), v.listMembers())
        rkey(v, "PADDRIGHT")
        repeat(6) { if (field<Int>(v, "listIndex") != 0) rkey(v, "PADDUP") }
        assertEquals("no pin, no Polestar: Anna heads the list", 0, field<Int>(v, "listIndex"))
        pos(anna, bert)
        roomShot(v, "08_map_room_party_rows")
        rkey(v, "PAD1")
        val p = CustomPin.pin
        assertNotNull("A on Anna's row: the pin on her", p)
        assertEquals("Anna", p!!.who); assertTrue(CustomPin.focused)
        assertEquals(1429, p.map); assertEquals(0.50, p.x, 1e-3); assertEquals(0.55, p.y, 1e-3)
        assertEquals(wx(0.55), p.wx, 0.5); assertEquals(wy(0.50), p.wy, 0.5)
        assertEquals("the cursor stays on her row (the pin's row came above it)", 1, field<Int>(v, "listIndex"))
        pos(anna, bert)
        roomShot(v, "09_map_room_pin_on_anna")
        rkey(v, "PAD1")
        assertNull("A again clears it", CustomPin.pin)
        assertEquals(0, field<Int>(v, "listIndex"))
        // another continent: no pin, a line instead
        pos(mem("Anna", 0.5, 0.5, "PRIEST", "ffffffff").put("cont", 1))
        rkey(v, "PAD1")
        assertNull("in another zone: no pin", CustomPin.pin)
        // a raid's many: no rows; the party gone: none
        pos(*Array(5) { mem("R$it", 0.5, 0.5, "MAGE", "ff3fc7eb") })
        assertTrue(v.listMembers().isEmpty())
        pos()
        assertTrue("the party went: its rows go", v.listMembers().isEmpty())
    }

    @Test fun mapRoomAOnAnEmptySpotSetsThePinOnItClearsItAndItsRowFocusesAndClears() {
        val v = room()
        val c0 = v.cursorNow()
        rkey(v, "PAD1")
        val p = CustomPin.pin
        assertNotNull("A on an empty spot (the cursor starts on the player): the pin", p)
        assertTrue(CustomPin.focused)
        assertEquals(1429, p!!.map); assertEquals(0, p.cont); assertEquals("Elwynn Forest", p.zone)
        assertEquals("its world yards through the zone's rect", wx(PY), p.wx, 3.0)
        assertEquals(wy(PX), p.wy, 3.0)
        assertNotNull("drawn on the room's map", v.pinDrawn())
        roomShot(v, "06_map_room_pin_set")
        rkey(v, "PAD1")
        assertNull("A on the pin clears it", CustomPin.pin)
        assertEquals("the cursor did not move", c0[0], v.cursorNow()[0], 0.0001f)
        rkey(v, "PAD1")
        assertNotNull(CustomPin.pin)
        // the list: Right, up onto the pin's row (the first row: no Polestar step here)
        rkey(v, "PADDRIGHT")
        repeat(6) { if (field<Int>(v, "listIndex") != 0) rkey(v, "PADDUP") }
        assertEquals("the pin's row heads the list", 0, field<Int>(v, "listIndex"))
        roomShot(v, "07_map_room_list_pin_row")
        rkey(v, "PAD1")
        assertFalse("A on the row: unfocused", CustomPin.focused)
        rkey(v, "PAD1")
        assertTrue("A again: focused", CustomPin.focused)
        rkey(v, "PAD3")
        assertNull("X on the row clears it", CustomPin.pin)
    }

    @Test fun mapRoomAPinSetOnHomeShowsInTheRoomAndTheRoomsKeepsTodaysAOnAQuest() {
        val v = room()
        CustomPin.set(CustomPin.Pin(0, wx(0.40), wy(0.70), 1429, 0.70, 0.40, "Elwynn Forest", 1L))
        frames(v, 2)
        val at = v.pinDrawn()
        assertNotNull("Home's pin on the room's map", at)
        // a quest's disc under the cursor: A opens its quest, as before (no pin)
        CustomPin.clear()
        frames(v, 2)
        val marks = WorldMapRoomView::class.java.getDeclaredMethod("questMarks").apply { isAccessible = true }.invoke(v) as List<*>
        val q = marks.firstOrNull() as Triple<*, *, *>?
        if (q != null) {
            WorldMapRoomView::class.java.getDeclaredMethod("select", Int::class.javaObjectType).apply { isAccessible = true }.invoke(v, q.first as Int)
            frames(v, 2)
            rkey(v, "PAD1")
            assertNull("A on a quest's disc: its quest, no pin", CustomPin.pin)
        }
    }
}

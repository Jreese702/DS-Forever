package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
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
import java.io.File
import java.time.Duration

/**
 * r1556, OFF THE DEVICE (the user, 2026-12-02: "I HATE that I cant minimioze the quests like I used to, give me a 3rd option to make it be
 * able to only show the quest name. the quest path should appear under the minimapp stuff like the quest and map name instead of just
 * hitting a dead end on the frame"). The real HomeView and MapView, a focused quest with two objectives and Polestar's walk north:
 *  - the card's tap cycles the name -> one line -> all details and keeps a picked L (fix/card-three-looks, 2026-12-06), the box easing;
 *  - the route's dots run on UNDER the zone band and the card (the small map's top), with the card over the map at each size and with
 *    the card above the chat (the zone band alone over the map) - they stopped at the band's / card's lower edge before.
 * The checks run always; the pictures only when QS_SHOTS_DIR is set (QS_ART_ROOT = an art root laid out like the app's).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeQuestSizesShotsTest {
    private val out: File? = System.getenv("QS_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val ELWYNN = doubleArrayOf(-7939.583, -10254.166, 1535.4166, -1935.4166)      // t, b, l, r (continent 0)

    private fun art() {
        val root = File("build/tmp/qs-art").absoluteFile
        System.getenv("QS_ART_ROOT")?.let { src ->
            for (d in listOf("ui", "fonts", "minimap", "worldmap", "seamless"))
                if (!File(root, d).isDirectory) File(src, d).takeIf { it.isDirectory }?.copyRecursively(File(root, d))
            if (!File(root, "icons.pak").isFile) File(src, "icons.pak").takeIf { it.isFile }?.copyTo(File(root, "icons.pak"))
        }
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, root)
    }
    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
    }
    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }
    private fun save(b: Bitmap, name: String) {
        val d = out ?: return
        d.mkdirs()
        File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun mapDoc() = JSONObject().put("ok", true).put("mapID", 1429).put("zone", "Elwynn Forest").put("subzone", "Goldshire")
        .put("x", 0.42).put("y", 0.62).put("facing", 0.3)
        .put("rect", JSONObject().put("c", 0).put("t", ELWYNN[0]).put("b", ELWYNN[1]).put("l", ELWYNN[2]).put("r", ELWYNN[3]))
    /** world (x, y) of a 0..1 place on Elwynn (PoiStore.Rect's swap: nx from world y, ny from world x) */
    private fun world(nx: Double, ny: Double) = doubleArrayOf(ELWYNN[0] - ny * (ELWYNN[0] - ELWYNN[1]), ELWYNN[2] - nx * (ELWYNN[2] - ELWYNN[3]))

    private val PAD = JSONObject().put("v", "pad22").put("x", 0).put("y", 12).put("cw", 6).put("ch", 2).put("cols", 40).put("pw", 1920).put("ph", 1080)
        .put("rows", JSONObject().put("qpick", 3).put("qact", 4).put("pfocus", 9))
        .put("sizes", JSONObject().put("qpick", 40).put("qact", 40).put("pfocus", 31))
    /** the focused quest: two objectives, the first done (the one line size keeps the second) */
    private fun questsDoc(): JSONObject {
        val focused = JSONObject().put("id", 33).put("title", "Wolves Across the Border").put("zone", "Elwynn Forest").put("lv", 6).put("slot", 1)
            .put("watch", 1).put("focus", true)
            .put("obj", JSONArray().put(JSONObject().put("t", "Torch taken: 1/1").put("have", 1).put("need", 1).put("f", true))
                .put(JSONObject().put("t", "Den burned: 0/1").put("have", 0).put("need", 1)))
        return JSONObject().put("plv", 7).put("focus", 33).put("list", JSONArray().put(focused)).put("pad", PAD).put("cb", false)
    }

    private class Page(val home: HomeView, val map: MapView)

    private fun page(overMap: Boolean): Page {
        art()
        app.getSharedPreferences("home", 0).edit().clear().commit()
        HomeSettings.init(app); Settings.init(app)
        HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())          // an old record: no card size chosen
        HomeSettings.questSize = QuestCardSize.FULL
        HomeSettings.questOverMap = overMap
        Settings.polestarGuide = PolestarGuide.ON
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val top = FrameLayout(act)
        act.setContentView(top)
        val map = MapView(act); val cast = CastView(act) { }; val chat = ChatView(act) { }
        val holder = FrameLayout(act); holder.addView(map); holder.addView(cast); holder.addView(chat); top.addView(holder)
        val room = WorldMapRoomView(act).apply { visibility = View.GONE }
        top.addView(room)
        room.loadArt()
        for (i in 0 until 200) { Thread.sleep(10); ShadowLooper.idleMainLooper(); if (room.backdropRoot(1429) != null) break }
        map.worldArt = room.homeArt
        map.worldFull = { true }
        val home = HomeView(act, map, cast, chat) { }
        top.addView(home, FrameLayout.LayoutParams(W, H))
        home.borrow(); lay(home)
        cast.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", JSONArray()))))
        // the zone band over the small map's top (Home's own paint: the game's minimap text)
        home.onFull(JSONObject().put("type", "full").put("map", JSONObject().put("zone", "Elwynn Forest").put("subzone", "Goldshire")
            .put("pvp", "contested")).put("actionbar", JSONObject().put("hud", JSONObject().put("ok", true))), true)
        map.update(mapDoc(), 0); room.update(mapDoc())
        val doc = questsDoc()
        map.onQuests(doc); home.onQuests(doc, true)
        home.tick(); settle(); lay(home)
        changed(home); settle(); lay(home)
        return Page(home, map)
    }
    private fun changed(home: HomeView) =
        HomeView::class.java.getDeclaredMethod("changed").apply { isAccessible = true }.invoke(home)

    /** Polestar guiding, its walk from the player north, up through the small map's top (under the band and the card) and beyond */
    private fun route(p: Page) {
        p.map.polestar.tick(null, android.os.SystemClock.elapsedRealtime(), ps = true)
        val p0 = world(0.42, 0.62); val p1 = world(0.43, 0.50); val p2 = world(0.44, 0.20)
        p.map.polestar.onRoute(JSONObject().put("type", "pnavroute").put("legs", JSONArray().put(JSONObject().put("k", "walk").put("c", 0)
            .put("p", JSONArray(listOf(p0[0], p0[1], p1[0], p1[1], p2[0], p2[1]))))), android.os.SystemClock.elapsedRealtime())
        settle(4)
    }

    private fun draw(home: HomeView): Bitmap {
        val bm = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (pass in 0..2) {
            lay(home)
            val c = Canvas(bm); c.drawColor(Theme.ink); home.draw(c)
            ShadowLooper.idleMainLooper(); Thread.sleep(60); ShadowLooper.idleMainLooper()
        }
        return bm
    }

    private fun boxOf(home: HomeView, v: View): Rect {
        var x = v.left; var y = v.top
        var par = v.parent
        while (par is View && par !== home) { x += par.left; y += par.top; par = par.parent }
        return Rect(x, y, x + v.width, y + v.height)
    }
    private fun pane(p: Page): View = HomeView::class.java.getDeclaredField("questPane").apply { isAccessible = true }.get(p.home) as View
    private fun mapBox(p: Page): Rect = boxOf(p.home, p.map)

    /** pixels that differ between [a] and [b] inside [r] */
    private fun diff(a: Bitmap, b: Bitmap, r: Rect): Int {
        var n = 0
        for (y in r.top until r.bottom) for (x in r.left until r.right) if (a.getPixel(x, y) != b.getPixel(x, y)) n++
        return n
    }

    /** a tap on the card's middle (clear of its item: there is none) */
    private fun tapCard(p: Page) {
        val v = pane(p)
        val t = android.os.SystemClock.uptimeMillis()
        val x = v.width * 0.4f; val y = v.height / 2f
        v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0))
        v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 40, android.view.MotionEvent.ACTION_UP, x, y, 0))
        settle(40); lay(p.home); settle(10)
    }

    @After fun forget() {
        Settings.polestarGuide = null
        HomeSettings.questSize = QuestCardSize.FULL
        HomeSettings.questOverMap = true
    }

    /** the active record with the card's size [z] (Edit Home's write) */
    private fun size(p: Page, z: HomeLayout.ModSize) {
        HomeSettings.saveLayout(HomeSettings.layout.copy(cardSize = z)); changed(p.home); settle(40); lay(p.home); settle(10)
    }

    @Test fun theCardsTapCyclesThreeLooksAndKeepsL() {
        // fix/card-three-looks (the user, 2026-12-06: "it should have the 3 settings the no line single line or all details on taps"):
        // an old record (no size chosen) on the full fold shows all details; the tap cycles the name -> one line -> all details, written to
        // the record (the size in step: the name and the one line S, all details M); a picked L stays L
        val p = page(overMap = true)
        val heights = ArrayList<Int>()
        val looks = ArrayList<QuestCardSize>()
        val shots = ArrayList<Bitmap>()
        fun look() { val b = draw(p.home); heights.add(pane(p).height); looks.add(QuestCardSize.homeLook(HomeSettings.layout, HomeSettings.questSize)); shots.add(b) }
        look(); tapCard(p); look(); tapCard(p); look(); tapCard(p); look()
        assertEquals(listOf(QuestCardSize.FULL, QuestCardSize.NAME, QuestCardSize.LINE, QuestCardSize.FULL), looks)
        assertEquals("the tap writes the record", QuestCardSize.FULL, HomeSettings.layout.cardLook)
        assertEquals("the size in step", HomeLayout.ModSize.M, HomeSettings.layout.cardSize)
        assertEquals("the old fold is left as it was", QuestCardSize.FULL, HomeSettings.questSize)
        size(p, HomeLayout.ModSize.L); look(); tapCard(p); look()
        assertEquals(QuestCardSize.FULL, looks[4]); assertEquals("a tap at L keeps L", HomeLayout.ModSize.L, HomeSettings.layout.cardSize)
        assertTrue("the box: name < one line < all details < L, and back ($heights)", heights[1] < heights[2] && heights[2] < heights[0]
            && heights[3] == heights[0] && heights[0] < heights[4] && heights[5] == heights[4])
        val q = p.map.focusedCard()
        val s = UiKit.CARD_HOME_SCALE
        assertEquals("the name: the title row", UiKit.questCardHeight(q, s, collapsed = true, keepLine = false), heights[1].toFloat(), 1.5f)
        assertEquals("one line: the name and its next step", UiKit.questCardHeight(q, s, collapsed = true, keepLine = true), heights[2].toFloat(), 1.5f)
        assertEquals("all details: every objective", UiKit.questCardHeight(q, s), heights[0].toFloat(), 1.5f)
        assertEquals("L every objective, the bigger type", UiKit.questCardHeight(q, QuestCardSize.scale(HomeLayout.ModSize.L)), heights[4].toFloat(), 1.5f)
        // each look's own pixels: the name draws no objective line, the one line no second one
        val m = mapBox(p)
        assertTrue("the name and the one line differ", diff(shots[1], shots[2], m) > 200)
        save(shots[1], "1_card_name")
        save(shots[2], "2_card_one_line")
        save(shots[3], "3_card_all_details")
        save(shots[4], "4_card_L")
        // the looks side by side, cropped to the map's column (the card over it)
        val strip = Bitmap.createBitmap(m.width() * 4 + 60, m.height() / 2, Bitmap.Config.ARGB_8888)
        val sc = Canvas(strip); sc.drawColor(Theme.ink)
        for ((i, k) in listOf(1, 2, 3, 4).withIndex()) sc.drawBitmap(Bitmap.createBitmap(shots[k], m.left, m.top, m.width(), m.height() / 2), (i * (m.width() + 20)).toFloat(), 0f, null)
        save(strip, "5_card_looks_side_by_side")
    }

    /** the route's pixels between the map's top and [below] px down it (what the band / card cover): the route drawn vs not */
    private fun underCount(with: Bitmap, without: Bitmap, m: Rect, below: Int): Int =
        diff(with, without, Rect(m.left, m.top, m.right, m.top + below))

    @Test fun theRouteRunsOnUnderTheBandAndTheCard() {
        for (overMap in listOf(true, false)) {
            val p = page(overMap)
            val sizes = if (overMap) HomeLayout.ModSize.values().toList() else listOf(HomeLayout.ModSize.M)
            for (z in sizes) {
                size(p, z)
                // the same page without the route, then with it: only the route differs
                Settings.polestarGuide = PolestarGuide.ON
                val m = mapBox(p)
                p.map.polestar.onRoute(JSONObject().put("type", "pnavroute").put("legs", JSONArray()), android.os.SystemClock.elapsedRealtime())
                settle(4)
                val without = draw(p.home)
                route(p)
                val with = draw(p.home)
                val cover = kotlin.math.max(p.map.compactRimTop, p.map.compactCover).toInt()
                val n = underCount(with, without, m, cover)
                val tag = if (overMap) "card_on_map_${z.name.lowercase()}" else "card_above_chat"
                save(with, "6_route_under_$tag")
                save(Bitmap.createBitmap(with, m.left, m.top, m.width(), m.height()), "7_route_under_${tag}_map")
                assertTrue("$tag: the route's dots show under the band / card, the top $cover px of the map ($n px)", n > 40)
            }
        }
    }
}

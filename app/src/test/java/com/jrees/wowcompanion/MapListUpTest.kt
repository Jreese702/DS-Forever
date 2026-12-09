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
 * fix/maplist-up, THE MAP ROOM'S QUEST LIST AND D-PAD UP OFF THE DEVICE (the user on 1.0.49: "Pressing up on the dpad in my map home
 * menu is not letting me scroll up on the quests like it should?"; the side bar's list, entered with D-pad Right). The real room, driven
 * by the presses as the host hands them over: the app's own reader's ([WorldMapRoomView.onPad], DirectPad's "guestpad" documents) and
 * Map.lua's relayed ones ([WorldMapRoomView.onMapPad]) - never MapRoomKeys.press alone. Up from the bottom of a long list (three zones,
 * every group opened), Up after a group collapsed, the cursor's row always drawn inside the list's box, and the quest panel left open
 * the last time the room was left (the cause: it came back with the room and took the D-pad).
 * The checks run always; the pictures only when MAPUP_SHOTS_DIR is set (MAPUP_ART_ROOT = an art root whose ui/ and fonts/ are copied
 * once under MAPUP_WORK, default build/tmp/mapup-art).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MapListUpTest {
    private val out: File? = System.getenv("MAPUP_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val zones = listOf("Elwynn Forest", "Westfall", "Redridge Mountains")

    @After fun noPin() { CustomPin.clear() }

    /** an art root: one made-up zone, Elwynn Forest (1429); the kit's ui / fonts when MAPUP_ART_ROOT is set */
    private fun art() {
        val root = File(System.getenv("MAPUP_WORK") ?: "build/tmp/mapup-art").absoluteFile
        System.getenv("MAPUP_ART_ROOT")?.takeIf { out != null }?.let { src ->
            for (d in listOf("ui", "fonts")) if (!File(root, d).isDirectory) File(src, d).takeIf { it.isDirectory }?.copyRecursively(File(root, d))
        }
        val wm = File(root, "worldmap/1429").apply { mkdirs() }
        File(root, "worldmap/manifest.json").writeText(JSONObject().put("1429", JSONObject()).toString())
        File(wm, "index.json").writeText(JSONObject().put("uiMapID", 1429).put("name", "Elwynn Forest").put("mapType", 3).put("parent", 0)
            .put("w", 1002).put("h", 668).toString())
        val pic = File(wm, "base.webp")
        if (!pic.isFile) {
            val b = Bitmap.createBitmap(1002, 668, Bitmap.Config.ARGB_8888)
            Canvas(b).drawColor(Color.rgb(60, 82, 50))
            pic.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, root)
    }

    /** eight quests in each of three zones (ids 101..124), each with two objective lines (tall rows: the list scrolls) */
    private val longDesc = (1..14).joinToString(" ") { "The kobolds have been seen near the old mine again, and the marshal wants them gone before nightfall." }
    private fun questsDoc(): JSONObject {
        val a = JSONArray()
        var id = 100
        for ((zi, z) in zones.withIndex()) for (i in 0 until 8) {
            a.put(JSONObject().put("id", ++id).put("title", "Quest ${zi + 1}-${i + 1}").put("zone", z).put("lv", 8).put("slot", a.length() + 1)
                .put("watch", 1).put("obj", JSONArray().put(JSONObject().put("t", "Kobold Vermin slain: 4/10").put("have", 4).put("need", 10))
                    .put(JSONObject().put("t", "Candles: 1/8").put("have", 1).put("need", 8)))
                .also { if (id == 103) it.put("desc", longDesc) })      // a panel longer than its box: the right stick scrolls it
        }
        return JSONObject().put("list", a).put("plv", 9).put("maxQ", 25)
    }

    private fun frames(v: View, n: Int = 2): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (i in 0 until n) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16))
            ShadowLooper.idleMainLooper()
            val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        }
        return b
    }
    private fun shot(v: View, name: String) {
        val d = out ?: return
        val b = frames(v)
        d.mkdirs()
        File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun <T> field(v: Any, name: String): T {
        val f = v.javaClass.getDeclaredField(name); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") return f.get(v) as T
    }
    private fun idx(v: WorldMapRoomView): Int = field(v, "listIndex")
    private fun region(v: WorldMapRoomView): String = field<Any>(v, "region").toString()
    @Suppress("UNCHECKED_CAST")
    private fun rows(v: WorldMapRoomView): List<MapQuestBook.Row> =
        WorldMapRoomView::class.java.getDeclaredMethod("listRows").apply { isAccessible = true }.invoke(v) as List<MapQuestBook.Row>

    /** the two routes a press takes into the room: the app's own reader (DirectPad's synthesised "guestpad", n counting down as
     *  CompanionHost's directN) and Map.lua's relayed "mappad" (n counting up) */
    private enum class Route { DIRECT, RELAYED }
    private var dn = -100
    private var rn = 0
    private fun press(v: WorldMapRoomView, route: Route, k: String) {
        when (route) {
            Route.DIRECT -> v.onPad(JSONObject().put("type", "guestpad").put("id", "map").put("k", k).put("n", --dn))
            Route.RELAYED -> v.onMapPad(JSONObject().put("type", "mappad").put("k", k).put("n", ++rn))
        }
        frames(v)
    }

    /** the list cursor's row is drawn this frame, wholly inside the list's box (the scroll keeps it in view) */
    private fun assertCursorShown(v: WorldMapRoomView, what: String) {
        frames(v, 1)
        val i = idx(v)
        val hit = field<ArrayList<Pair<RectF, Int>>>(v, "rowHits").firstOrNull { it.second == i }
        assertNotNull("$what: row $i is drawn", hit)
        val p = field<RectF>(v, "panelR")
        assertTrue("$what: row $i (${hit!!.first}) inside the list ($p)", hit.first.top >= p.top + 84f - 1f && hit.first.bottom <= p.bottom - 8f + 1f)
    }

    private fun room(): WorldMapRoomView {
        art()
        Settings.init(app)
        CustomPin.clear()
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = WorldMapRoomView(act)
        act.setContentView(v)
        v.loadArt()
        val until = System.currentTimeMillis() + 10_000L
        while (!field<Boolean>(v, "artReady") && System.currentTimeMillis() < until) { ShadowLooper.idleMainLooper(); Thread.sleep(10) }
        assertTrue("the made-up art read", field(v, "artReady"))
        v.onQuests(questsDoc())
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        v.onShown()
        frames(v, 4)
        return v
    }

    /** into the list (Right), every group opened (A on each closed header) */
    private fun openAll(v: WorldMapRoomView, r: Route) {
        press(v, r, "PADDRIGHT")
        assertEquals("Right: the side bar's list", "LIST", region(v))
        var guard = 0
        while (guard++ < 80) {
            val closed = rows(v).withIndex().firstOrNull { (_, row) -> row is MapQuestBook.Row.Header && !row.open } ?: break
            while (idx(v) < closed.index) press(v, r, "PADDDOWN")
            press(v, r, "PAD1")
        }
        assertEquals("three headers and 24 quests", 27, rows(v).size)
        assertTrue("every group open", rows(v).none { it is MapQuestBook.Row.Header && !it.open })
    }

    private fun upFromTheBottom(r: Route) {
        val v = room()
        openAll(v, r)
        val last = rows(v).size - 1
        while (idx(v) < last) press(v, r, "PADDDOWN")
        assertEquals("Down: the last row", last, idx(v))
        assertCursorShown(v, "$r bottom")
        if (r == Route.DIRECT) shot(v, "01_list_bottom")
        for (want in last - 1 downTo 0) {
            press(v, r, "PADDUP")
            assertEquals("$r: Up from ${want + 1}", want, idx(v))
            assertEquals("still the list", "LIST", region(v))
            assertCursorShown(v, "$r Up to $want")
            if (r == Route.DIRECT && want == last - 6) shot(v, "02_list_up_six")
        }
        press(v, r, "PADDUP")
        assertEquals("$r: Up on the first row stays (no wrap)", 0, idx(v))
        if (r == Route.DIRECT) shot(v, "03_list_top")
    }

    @Test fun upWalksTheWholeListFromTheBottomDirect() = upFromTheBottom(Route.DIRECT)
    @Test fun upWalksTheWholeListFromTheBottomRelayed() = upFromTheBottom(Route.RELAYED)

    @Test fun upAfterCollapsingAGroup() {
        for (r in Route.values()) {
            val v = room()
            openAll(v, r)
            val last = rows(v).size - 1
            while (idx(v) < last) press(v, r, "PADDDOWN")
            // up onto the last group's header, A closes it: the cursor stays on the header, the rows under it gone
            val head = rows(v).indexOfLast { it is MapQuestBook.Row.Header }
            while (idx(v) > head) press(v, r, "PADDUP")
            press(v, r, "PAD1")
            assertEquals("$r: closed, on its header", head, idx(v))
            assertEquals("$r: its eight rows gone", 19, rows(v).size)
            for (want in head - 1 downTo head - 4) {
                press(v, r, "PADDUP")
                assertEquals("$r: Up after the collapse", want, idx(v))
                assertCursorShown(v, "$r collapse Up to $want")
            }
            // a group closed ABOVE the cursor behind its back (the first header's group): the cursor's index may now be past the end;
            // Up still lands inside the list, drawn
            press(v, r, "PADDDOWN"); press(v, r, "PADDDOWN")
            val first = rows(v).indexOfFirst { it is MapQuestBook.Row.Header }
            field<MapQuestBook>(v, "book").toggle((rows(v)[first] as MapQuestBook.Row.Header).zone)
            frames(v)
            press(v, r, "PADDUP")
            assertTrue("$r: Up after a stale index lands inside the list", idx(v) in 0 until rows(v).size)
            assertCursorShown(v, "$r stale index")
            if (r == Route.DIRECT) shot(v, "04_after_collapse")
        }
    }

    /** the legend's words this frame */
    private fun legend(v: WorldMapRoomView): List<String> {
        val ps = WorldMapRoomView::class.java.getDeclaredMethod("legendPrompts").apply { isAccessible = true }.invoke(v) as List<*>
        return ps.map { p -> p!!.javaClass.getDeclaredField("text").apply { isAccessible = true }.get(p) as String }
    }
    /** A on quest 103's marker (under the opening cursor): its panel */
    private fun openPanel(v: WorldMapRoomView, r: Route): QuestPanel {
        v.onMapQuests(JSONObject().put("maps", JSONObject().put("1429", JSONArray().put(JSONObject().put("q", 103).put("x", 0.5).put("y", 0.5)))))
        frames(v, 20)
        val qp = field<QuestPanel>(v, "qp")
        if (field<Int?>(v, "hoverQuest") == 103) press(v, r, "PAD1")
        else { qp.open(103); frames(v) }                                    // (the same open, should the made-up map put no marker there)
        assertTrue("the quest panel is open", qp.isOpen)
        assertEquals(103, qp.id)
        return qp
    }

    /**
     * THE CAUSE: with a quest panel open (A on a quest marker), D-pad Right was the panel's "Into the quest", not the side bar's list:
     * Up / Down then scrolled its text - Up at the top: nothing - while its quest's row in the list stayed lit. And a panel left open
     * when the room was last left (any way but B) came back with the room. The user's pick, "Always to the list": Right is the list
     * with the panel open, Up / Down move the list, the panel follows the list's quest (a header leaves it), its text scrolls on the
     * right stick; the room opens without an old panel.
     */
    @Test fun rightWithAQuestPanelOpenIsTheListAndUpMovesIt() {
        for (r in Route.values()) {
            val v = room()
            val qp = openPanel(v, r)
            assertFalse("$r: no Into the quest", legend(v).contains("Into the quest"))
            assertTrue("$r: D-pad right Quests and B Close on the map with the panel open (${legend(v)})",
                legend(v).containsAll(listOf("Quests", "Close")))
            if (r == Route.DIRECT) shot(v, "05_quest_panel_open")
            press(v, r, "PADDRIGHT")
            assertEquals("$r: Right with the panel open: the list", "LIST", region(v))
            val on = rows(v)[idx(v)]
            assertTrue("$r: onto the panel's quest's row ($on)", on is MapQuestBook.Row.Quest && on.id == 103)
            assertEquals("$r: the panel stays open", 103, qp.id)
            assertTrue("$r: never inside the panel", qp.focus < 0)
            val at = idx(v)
            press(v, r, "PADDUP")
            assertEquals("$r: Up moves the list", at - 1, idx(v))
            assertEquals("$r: the panel follows the list's quest", 102, qp.id)
            if (r == Route.DIRECT) shot(v, "06_panel_follows_up")
            press(v, r, "PADDUP"); press(v, r, "PADDUP")
            assertTrue("$r: on the group's header", rows(v)[idx(v)] is MapQuestBook.Row.Header)
            assertEquals("$r: a header leaves the panel as it is", 101, qp.id)
            press(v, r, "PADDDOWN"); press(v, r, "PADDDOWN"); press(v, r, "PADDDOWN")
            assertEquals("$r: down again, the panel follows", 103, qp.id)
            assertTrue("$r: list prompts with the panel's Scroll and Close (${legend(v)})",
                legend(v).containsAll(listOf("Options", "Scroll", "Close", "World Map")))
            if (r == Route.DIRECT) shot(v, "07_list_with_long_panel")
            // its long text: the right stick scrolls it (the map's zoom stays put), down then up
            val sticks = field<Any>(v, "sticks")
            val host = field<MapStickDriver.Host>(sticks, "host")
            val zoom = field<Float>(v, "zoom")
            repeat(20) { host.zoomBy(MapRoomKeys.stickZoom(1f, 1f / 60f), 1f / 60f) }        // the stick held down
            frames(v)
            val down = qp.scroll
            assertTrue("$r: the right stick down scrolls the panel ($down)", down > 50f)
            assertEquals("$r: the map did not zoom", zoom, field<Float>(v, "zoom"), 0.0001f)
            repeat(5) { host.zoomBy(MapRoomKeys.stickZoom(-1f, 1f / 60f), 1f / 60f) }       // up
            assertTrue("$r: the right stick up scrolls it back", qp.scroll < down)
            if (r == Route.DIRECT) shot(v, "08_panel_scrolled_by_right_stick")
            // B: the panel closes, the cursor stays in the list; Up still moves it
            press(v, r, "PAD2")
            assertFalse("$r: B closes the panel", qp.isOpen)
            assertEquals("LIST", region(v))
            val at2 = idx(v)
            press(v, r, "PADDUP")
            assertEquals("$r: Up after the panel closed", at2 - 1, idx(v))
        }
    }

    @Test fun aQuestPanelLeftOpenDoesNotComeBackWithTheRoom() {
        val r = Route.DIRECT
        val v = room()
        val qp = openPanel(v, r)
        // out without B (the room bar / Start / M), and back in
        v.onHidden()
        v.onShown()
        frames(v, 4)
        assertFalse("the room opens without the old panel", qp.isOpen)
        press(v, r, "PADDRIGHT")
        assertEquals("Right: the side bar's list", "LIST", region(v))
        repeat(3) { press(v, r, "PADDDOWN") }
        val at = idx(v)
        press(v, r, "PADDUP")
        assertEquals("Up moves the list's cursor", at - 1, idx(v))
        shot(v, "09_back_in_list_up")
    }
}

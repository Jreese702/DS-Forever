package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.jrees.wowcompanion.SingleMenu.Move
import com.jrees.wowcompanion.SingleMenu.Phase
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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

/**
 * SINGLE SCREEN MODE, THE POD FRAME FOR ROOMS (SinglePod rollout step 2; the user's answers 2026-12-06: G1 0.12, R1 / R2 "A"): the
 * Quests room in its pod on the left - the frame's glass, its title row (Quests, the count, the tab chips), the list on the glass and the
 * quest's card beside it on a SHEET card, the hint line - and the Map room in its corner pod, both laid at TRUE SIZE over the game (the
 * column's own ink gone). The checks run always; the pictures only when SINGLE_POD_SHOTS is set.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SinglePodShotsTest {
    private val out: File? = System.getenv("SINGLE_POD_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun up() { SingleLayout.reset(); SingleVision.on = true; SingleVision.round2 = true }
    @After fun down() { SingleVision.on = false; SingleVision.round2 = false; SingleLayout.reset() }

    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }

    private fun questsDoc(): JSONObject {
        val a = JSONArray()
        val log = listOf(Triple(7, "Wolves on the North Road", "Tough Wolf Meat: 3/8"), Triple(33, "The Miller's Lost Ledger", null),
            Triple(46, "Trouble at the Old Weir", "Waterlogged Crate: 5/7"), Triple(60, "A Lantern for the Chapel", "Tallow Candle: 0/4"),
            Triple(62, "Smoke over Brackwell", "Report: 0/1"))
        for ((i, q) in log.withIndex()) {
            val e = JSONObject().put("id", q.first).put("title", q.second).put("zone", "Elwynn Forest").put("lv", 7 + i).put("slot", i + 1)
            if (q.third == null) e.put("ready", true) else e.put("obj", JSONArray().put(JSONObject().put("t", q.third)))
            a.put(e)
        }
        return JSONObject().put("type", "quests").put("list", a).put("maxQ", 25)
    }

    /** the host's top window as single screen mode lays it: the menu's frame under the rooms column (its ink), the row over it */
    private inner class Top {
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val root = FrameLayout(act)
        val column = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; ThemeLive.bg(this, Tok.INK) }
        val content = FrameLayout(act)
        val menu = SingleMenuView(act)
        val quests = QuestsView(app, { null }) { }
        val map = WorldMapRoomView(app)
        val bags = BagsView(app)
        var place: SingleMenu.Place? = null

        init {
            for (v in listOf<View>(quests, map, bags)) { content.addView(v, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = Strip.TRACKS }); v.visibility = View.GONE }
            column.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            column.addView(View(act), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Strip.HEIGHT).apply { topMargin = -Strip.RISE - Strip.TRACKS })
            root.addView(menu.back, FrameLayout.LayoutParams(-1, -1))
            root.addView(column, FrameLayout.LayoutParams(-1, -1))
            root.addView(menu.front, FrameLayout.LayoutParams(-1, -1))
            act.setContentView(root)
            menu.order = SingleMenu.order(RoomBar.rooms(RoomBar.DEFAULT))
            menu.onPage = { box, a -> page(box, a) }
            menu.podHead = { r -> when (r) { Room.QUESTS -> quests.podHead(); Room.BAGS -> bags.podHead(); else -> null } }
            bags.onPodHead = { menu.podSync() }
            quests.onPodHead = { menu.podSync() }
            quests.update(questsDoc())
            lay(root, 1920, 1080)
        }

        /** CompanionHost.menuColumn / menuPod: the column at its place, cut at the pod's foot, its ink gone, Quests' list width */
        fun show(r: Room) {
            quests.visibility = if (r == Room.QUESTS) View.VISIBLE else View.GONE
            map.visibility = if (r == Room.MAP) View.VISIBLE else View.GONE
            bags.visibility = if (r == Room.BAGS) View.VISIBLE else View.GONE
            bags.podPage = if (r == Room.BAGS) SinglePod.pageW(Room.BAGS) else 0
            val p = SingleMenu.place(r)
            place = p
            column.layoutParams = FrameLayout.LayoutParams(p.colW, p.colH)
            column.clipBounds = Rect(0, 0, p.colW, p.cut)
            column.background?.alpha = 0
            quests.podList = if (r == Room.QUESTS) SinglePod.listW(Room.QUESTS).toFloat() else 0f
            menu.play(Move.UNFOLD, Phase.ROOM, r)
            menu.seek(SingleMenu.UNFOLD_MS)
            lay(root, 1920, 1080)
        }

        fun page(box: SingleMenu.Box?, a: Float) {
            val p = place ?: return
            if (box == null) return
            val k = box.w / p.colW
            column.pivotX = 0f; column.pivotY = 0f; column.scaleX = k; column.scaleY = k
            column.translationX = box.l; column.translationY = box.t; column.alpha = a
        }

        /** the frame over a bright stand-in for the game, dimmed 0.12 as the look does */
        fun shot(): Bitmap {
            for (i in 0 until 3) { root.draw(Canvas(Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888))); ShadowLooper.idleMainLooper() }
            val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            c.drawColor(Color.rgb(96, 128, 72))
            c.drawColor(Color.argb((255 * SinglePod.DIM).toInt(), 0, 0, 0))
            root.draw(c)
            return b
        }
    }

    private fun png(b: Bitmap, name: String) {
        out?.let { d -> File(d, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
    }

    @Test fun questsInItsPod() {
        val t = Top()
        t.show(Room.QUESTS)
        // the room at true size in its content box, its page cut at the hint line
        assertEquals(1016, t.quests.width); assertEquals(SinglePod.content(Room.QUESTS).h, t.quests.height)
        assertEquals(1f, t.column.scaleX, 0.001f)
        assertEquals(16f, t.column.translationX, 0.5f); assertEquals(76f, t.column.translationY, 0.5f)
        // the frame's head: Quests, its count; no tabs while Polestar is off
        val h = t.quests.podHead()
        assertEquals("Quests", h.title); assertEquals("5 / 25", h.count); assertTrue(h.tabs.isEmpty())
        val b = t.shot()
        png(b, "pod_quests")
        // the game reads round the pod: right of the card and under the frame the stand-in shows (dimmed, not covered)
        val game = b.getPixel(1500, 500)
        assertEquals("the game beside the pod", 112f, Color.green(game).toFloat(), 3f)
        // over the list: the frame's glass (darker than the game, not the column's solid ink)
        val list = b.getPixel(300, 400)
        assertTrue("the list on the glass (${Integer.toHexString(list)})", Color.green(list) < Color.green(game))
        assertNotEquals("not the column's ink", Color.rgb(Color.red(Theme.ink), Color.green(Theme.ink), Color.blue(Theme.ink)), list)
        // two screens / the stage again: the page as ever
        t.quests.podList = 0f
        assertEquals(0f, t.quests.podList, 0f)
    }

    @Test fun mapInItsCornerPod() {
        val t = Top()
        t.show(Room.MAP)
        assertEquals(864, t.map.width); assertEquals(SinglePod.content(Room.MAP).h, t.map.height)
        assertEquals(1040f, t.column.translationX, 0.5f); assertEquals(76f, t.column.translationY, 0.5f)
        val b = t.shot()
        png(b, "pod_map")
        // the left two thirds are the game's
        assertEquals("the game beside the pod", 112f, Color.green(b.getPixel(500, 500)).toFloat(), 3f)
    }
    /** two bags (16 + 16), a long-tooltip chestguard under the cursor (BagsNarrowStageTooltipTest's) */
    private fun bagsDoc(): JSONObject {
        fun l(t: String, c: String = "ffffff") = JSONObject().put("t", t).put("c", c)
        val items = JSONArray()
        for (s in listOf(1, 2, 3, 5, 8, 9, 13)) items.put(JSONObject().put("bag", 0).put("slot", s).put("id", 2000 + s).put("icon", 132000 + s)
            .put("count", 1).put("quality", 1).put("name", "Item $s"))
        items.put(JSONObject().put("bag", 0).put("slot", 6).put("id", 2005).put("icon", 132005).put("count", 1).put("quality", 2)
            .put("name", "Stonemason Chestguard").put("equip", "INVTYPE_CHEST").put("stats", JSONArray()))
        val lines = JSONArray().put(l("Stonemason Chestguard", "1eff00")).put(l("Binds when equipped")).put(l("Chest"))
            .put(l("58 Armor")).put(l("+3 Strength")).put(l("+4 Stamina")).put(l("Requires Level 14"))
        val ctl = JSONObject().put("on", true).put("mode", "grid").put("seq", 1).put("sid", 1)
            .put("cur", JSONObject().put("bag", 0).put("slot", 6)).put("tip", JSONObject().put("key", "bag 0 6 2005").put("lines", lines))
        return JSONObject().put("free", 24).put("total", 32).put("money", 102345)
            .put("bags", JSONArray().put(JSONObject().put("bag", 0).put("slots", 16).put("free", 8))
                .put(JSONObject().put("bag", 1).put("slots", 16).put("free", 16)))
            .put("items", items).put("ctl", ctl)
            .put("pad", JSONObject().put("rows", JSONObject().put("bmvq", 27).put("bag0", 30).put("bag1", 31)))
    }

    @Test fun bagsInItsCornerGrid() {
        Tr.init(app)
        val t = Top()
        val d = bagsDoc()
        t.bags.update(JSONObject(d.toString()).put("ctl", JSONObject().put("on", false)), true)
        t.bags.update(d, true)
        t.show(Room.BAGS)
        // R4 "A": the content box spans the tooltip's column (left) and the page (right, the frame's width), at true size
        assertEquals(SinglePod.content(Room.BAGS), SinglePlayLayout.Box(760, 480, 1904, 906))
        assertEquals(1144, t.bags.width); assertEquals(426, t.bags.height)
        assertEquals(760f, t.column.translationX, 0.5f); assertEquals(480f, t.column.translationY, 0.5f)
        assertTrue("a band pod: the ring of rooms out over it", SinglePod.overBand(Room.BAGS))
        assertTrue("Bags opens in a fight (G3)", SinglePod.opensInFight(Room.BAGS, fight = true))
        val h = t.bags.podHead()
        assertEquals("Bags", h.title); assertEquals("8 / 32", h.count); assertTrue(h.tabs.isEmpty())
        var b = t.shot()
        for (i in 0 until 3) { ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(400)); ShadowLooper.idleMainLooper(); Thread.sleep(100); b = t.shot() }
        png(b, "pod_bags")
        // the game round the pod: the top and the left are the game's
        assertEquals("the game top left", 112f, Color.green(b.getPixel(400, 300)).toFloat(), 3f)
        assertEquals("the game above the pod", 112f, Color.green(b.getPixel(1600, 200)).toFloat(), 3f)
        // the page on the frame's glass (darker than the game), the tooltip in its own column left of it
        assertTrue("the grid on the glass", Color.green(b.getPixel(1880, 700)) < 112)
        val tipDrawn = (800 until 1250 step 10).any { x -> (500 until 900 step 10).any { y -> Color.green(b.getPixel(x, y)) < 100 } }
        assertTrue("the tooltip stands in its column left of the page", tipDrawn)
        // off the pod: the room as ever
        t.bags.podPage = 0
        assertEquals(0, t.bags.podPage)
    }
}

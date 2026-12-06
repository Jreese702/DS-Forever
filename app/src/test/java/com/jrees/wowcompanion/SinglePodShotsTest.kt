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
        var place: SingleMenu.Place? = null

        init {
            for (v in listOf<View>(quests, map)) { content.addView(v, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = Strip.TRACKS }); v.visibility = View.GONE }
            column.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            column.addView(View(act), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Strip.HEIGHT).apply { topMargin = -Strip.RISE - Strip.TRACKS })
            root.addView(menu.back, FrameLayout.LayoutParams(-1, -1))
            root.addView(column, FrameLayout.LayoutParams(-1, -1))
            root.addView(menu.front, FrameLayout.LayoutParams(-1, -1))
            act.setContentView(root)
            menu.order = SingleMenu.order(RoomBar.rooms(RoomBar.DEFAULT))
            menu.onPage = { box, a -> page(box, a) }
            menu.podHead = { r -> if (r == Room.QUESTS) quests.podHead() else null }
            quests.onPodHead = { menu.podSync() }
            quests.update(questsDoc())
            lay(root, 1920, 1080)
        }

        /** CompanionHost.menuColumn / menuPod: the column at its place, cut at the pod's foot, its ink gone, Quests' list width */
        fun show(r: Room) {
            quests.visibility = if (r == Room.QUESTS) View.VISIBLE else View.GONE
            map.visibility = if (r == Room.MAP) View.VISIBLE else View.GONE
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
}

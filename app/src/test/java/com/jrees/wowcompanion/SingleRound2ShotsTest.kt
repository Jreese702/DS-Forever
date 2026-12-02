package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.jrees.wowcompanion.SingleLayout.Part
import com.jrees.wowcompanion.SingleLayout.Tab
import com.jrees.wowcompanion.SingleMenu.Move
import com.jrees.wowcompanion.SingleMenu.Phase
import com.jrees.wowcompanion.SinglePlayLayout.Arr
import com.jrees.wowcompanion.SinglePlayLayout.Box
import com.jrees.wowcompanion.SinglePlayLayout.Piece
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File

/**
 * SINGLE SCREEN MODE, ROUND 2, THE MOCKUPS (the user on test 1552, 2026-12-01; docs/SINGLE_SCREEN_ROUND2.md;
 * tools/render_single_round2.py lays them over the game with the add-on's real Wings): the REAL views with SingleVision.on and the
 * proposed round 2 (SingleVision.round2, docs/single_round2_layout.json) - the one square cast cluster bottom right on either page, the
 * chat bottom left, the DS menu's bigger room buttons, the chat sheet (D-pad Left) and the map sheet (D-pad Right) as the docked chat
 * and map grown on the glass, the frames of the row opening and closing over the docks. SINGLE_R2_SHOTS = the layers' folder.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SingleRound2ShotsTest {
    private val out: File? = System.getenv("SINGLE_R2_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val boxes = JSONObject()

    @Before fun up() { SingleLayout.reset(); SingleVision.on = false; SingleVision.round2 = false }
    @After fun down() {
        SingleLayout.reset(); SingleVision.on = false; SingleVision.round2 = false
        PartyModel.live.javaClass.getDeclaredField("party").apply { isAccessible = true }.set(PartyModel.live, null)
        HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
        CastSettings.buttonLayout = CastSettings.ButtonLayout.NINTENDO
        CastStripModel.States.put(emptyMap())
    }

    private fun docFile(name: String): File = listOf(File(name), File("../$name"), File("../../$name")).firstOrNull { it.isFile } ?: File(name)
    private fun round2(): SingleLayout.Doc = SingleLayout.parse(docFile("docs/single_round2_layout.json").readText())!!

    private fun png(b: Bitmap, name: String) {
        out?.let { d -> File(d, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
    }
    private fun arr(b: Box?) = b?.let { JSONArray().put(it.l).put(it.t).put(it.r).put(it.b) }
    private fun rf(b: Box) = RectF(b.l.toFloat(), b.t.toFloat(), b.r.toFloat(), b.b.toFloat())

    private fun docks(s: SinglePlayStage, name: String, tab: Int? = 1): Bitmap {
        for (n in 0 until 10) { s.draw().recycle(); Thread.sleep(30); s.settle(2) }
        val b = s.draw()
        if (tab != null && s.docks.boxNow(Piece.CAST) != null) SingleRound2.pageTab(Canvas(b), rf(SingleVision.R2_PAGE_TAB), tab)
        val j = JSONObject()
        for (k in Piece.values()) j.put(k.name.lowercase(), arr(s.docks.boxNow(k)))
        boxes.put(name, j)
        png(b, name)
        return b
    }

    private fun room(mt: SingleMenuShotsTest, ms: SingleMenuShotsTest.Stage, v: View?, p: SingleMenu.Place?) {
        for (i in 0 until ms.content.childCount) ms.content.getChildAt(i).visibility = View.GONE
        if (v != null && v.parent !== ms.content) {
            (v.parent as? ViewGroup)?.removeView(v)
            ms.content.addView(v, FrameLayout.LayoutParams(-1, -1))
        }
        v?.visibility = View.VISIBLE
        ms.column.visibility = if (p == null) View.GONE else View.VISIBLE
        ms.place = p
        if (p != null) {
            ms.column.layoutParams = FrameLayout.LayoutParams(p.colW, p.colH)
            ms.column.clipBounds = Rect(0, 0, p.colW, SingleMenu.ROOM_H)
            ms.page(p.drawn, 1f)
        }
        mt.lay(ms.root, 1920, 1080)
    }

    private fun menuLayer(mt: SingleMenuShotsTest, ms: SingleMenuShotsTest.Stage): Bitmap {
        mt.lay(ms.root, 1920, 1080)
        val warm = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        for (i in 0 until 3) { ms.root.draw(Canvas(warm)); mt.idle(120) }
        mt.lay(ms.root, 1920, 1080)
        val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        ms.root.draw(Canvas(b))
        return b
    }

    private fun feedback(v: CastStripView): CastStripModel.Feedback =
        CastStripView::class.java.getDeclaredField("feedback").apply { isAccessible = true }.get(v) as CastStripModel.Feedback

    /** the round's layout keeps the grid, the edges and 8 px apart; the cluster and the chat where the user asked */
    @Test fun theRound2LayoutIsTidy() {
        val d = round2()
        for (t in Tab.values()) {
            val l = d.of(t)
            val shown = Part.values().filter { it.boxed && !l.item(it).hidden && l.item(it).box != null }.associateWith { l.item(it).box!! }
            for ((p, b) in shown) {
                for (v in listOf(b.l, b.t, b.r, b.b)) assertEquals("$t $p on the grid: $b", 0, v % SingleType.GAP)
                assertTrue("$t $p in from the edges: $b", b.l >= 16 && b.t >= 16 && b.r <= 1904 && b.b <= 1064)
            }
            val docks = shown.filterKeys { it != Part.MENU && it != Part.HINT }
            for ((a, ba) in docks) for ((c, bc) in docks) if (a.ordinal < c.ordinal)
                assertTrue("$t: $a $ba and $c $bc keep 8 px apart", !ba.hits(bc, SingleType.GAP - 1))
            assertEquals("$t the cluster bottom right", SingleVision.R2_CLUSTER_BOX, l.item(Part.CAST).box)
            assertTrue("$t one cluster", l.item(Part.CAST_R).hidden)
            val chat = l.item(Part.CHAT).box!!
            assertEquals("$t the chat on the left edge", 16, chat.l)
            assertTrue("$t the chat wider than 1.0's 376", chat.w > 376)
            SingleLayout.live = d
            assertEquals("$t the chat one step down: Small", SingleType.SMALL, SingleLayout.textPx(Part.CHAT, t), 0.6f)
            SingleLayout.live = SingleLayout.Doc()
        }
        assertEquals("Home: the chat's foot on the bottom edge", 1064, d.home.item(Part.CHAT).box!!.b)
    }

    @Test fun theRound2Mockups() {
        SingleVision.on = true; SingleVision.round2 = true
        val d = round2()
        SingleLayout.baked = d; SingleLayout.live = d
        val s = SinglePlayStage(app, partyOn = true, castBar = true)

        // ---- 1. playing: the one square cluster bottom right (page 1), the chat bottom left
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)
        assertEquals(SingleVision.R2_CLUSTER_BOX, s.docks.boxNow(Piece.CAST))
        assertNull(s.docks.boxNow(Piece.CAST_R))
        val cl = s.docks.castBar.getChildAt(0) as CastStripView
        assertTrue("square slots", !cl.roundSlots && cl.grid && cl.splitHalf == 1)
        docks(s, "explore")
        assertEquals("the slot (cluster ${cl.width} x ${cl.height}, window ${s.docks.windowNow(Piece.CAST)})", SingleVision.R2_SLOT.toFloat(), cl.slotRect(0).width(), 0.5f)
        // page 2
        s.home.dockCastPage(2); s.settle(4)
        assertEquals(2, cl.splitHalf)
        docks(s, "explore_p2", tab = 2)
        s.home.dockCastPage(1); s.settle(4)

        // ---- 2. in combat
        s.fight(true)
        s.home.onCastCd(mapOf(1 to PadMapModel.FaceCd(30.0, 18.0, false, false)))
        s.home.onCastEv(CastStripModel.CastEv("start", listOf(0), listOf(0), 2.5, 1.4, false))
        s.play(Arr.IN, castOpen = false, rowAsk = null); s.settle(30)
        docks(s, "combat")
        s.home.onCastCd(emptyMap())
        s.home.onCastEv(CastStripModel.CastEv("stop", emptyList(), emptyList(), Double.NaN, Double.NaN, false))
        s.fight(false); s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)

        // ---- the cluster close up, both pages (3x): the cast outline, a cooldown, the shades, the refused flash
        CastStripModel.States.put(mapOf(324 to CastStripModel.State(1, 0, 0), 2484 to CastStripModel.State(1, 1, 1)))
        s.home.onCastCd(mapOf(1 to PadMapModel.FaceCd(30.0, 18.0, false, false), 4 to PadMapModel.FaceCd(1.5, 0.6, true, false)))
        s.home.onCastEv(CastStripModel.CastEv("start", listOf(0), listOf(0), 2.5, 1.4, false))
        for (page in 1..2) {
            s.home.dockCastPage(page); s.settle(2)
            if (page == 2) { feedback(cl).tapped(6, android.os.SystemClock.elapsedRealtime())
                cl.onCastEv(CastStripModel.CastEv("fail", listOf(6), listOf(0), Double.NaN, Double.NaN, false)) }
            val k = 3
            val tab = SingleVision.R2_PAGE_TAB; val box = SingleVision.R2_CLUSTER_BOX
            val b = Bitmap.createBitmap(box.w * k, (box.b - tab.t) * k, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); c.scale(k.toFloat(), k.toFloat())
            c.save(); c.translate(0f, (box.t - tab.t).toFloat()); s.lay(cl, box.w, box.h); cl.draw(c); c.restore()
            SingleRound2.pageTab(c, RectF(0f, 0f, tab.w.toFloat(), tab.h.toFloat()), page)
            png(b, "cluster_p${page}_3x")
        }
        s.home.dockCastPage(1)
        CastStripModel.States.put(emptyMap())
        s.home.onCastCd(emptyMap())
        s.home.onCastEv(CastStripModel.CastEv("stop", emptyList(), emptyList(), Double.NaN, Double.NaN, false))
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)

        // ---- the docks behind the menu (the cluster stepped back) and alone (the transition's layers)
        s.docks.stepBack(SingleVision.controllerAlpha(SingleVision.State.HOME_MENU)); s.docks.backSettle(); s.settle(4)
        docks(s, "back_menu", tab = null)
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.docks.backSettle(); s.settle(30)

        // ---- 4. Left: the chat sheet (the docked chat grown, the rest stepped back); Right: the map sheet
        val sheetChat = Box(16, 216, 808, 1064)
        fun only(keep: Part, box: Box): SingleLayout.Doc {
            var l = d.home
            for (p in listOf(Part.MAP, Part.QUEST, Part.CHAT, Part.PARTY, Part.CAST, Part.BTN_R)) l = l.with(p, l.item(p).copy(hidden = p != keep))
            return d.with(Tab.HOME, l.with(keep, l.item(keep).copy(box = box, hidden = false)))
        }
        SingleLayout.live = only(Part.CHAT, sheetChat)
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)
        val ch = docks(s, "sheet_chat", tab = null)
        Canvas(ch).let { c ->
            val r = rf(sheetChat)
            SingleRound2.chatHead(c, RectF(r.left, r.top - 64f, r.right, r.top), listOf("All", "Guild", "Party", "Whisper", "Say", "Trade"), 0)
            SingleRound2.foot(c, RectF(r.left, r.top, r.right, r.top - 8f), UiKit.backGlyph() to "Back")
        }
        png(ch, "sheet_chat")
        val sheetMap = Box(16, 136, 1416, 928)
        SingleLayout.live = only(Part.MAP, sheetMap)
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)
        for (n in 0 until 8) { s.draw().recycle(); Thread.sleep(40); s.settle(2) }
        val mp = docks(s, "sheet_map", tab = null)
        Canvas(mp).let { c ->
            val icons = listOf(136048, 136026, 136052, 136051, 136086, 136102).map { Icons.get(it) }
            SingleRound2.mapSide(c, RectF(1432f, 136f, 1904f, 928f), "Elwynn Forest", "Goldshire", icons.take(5), icons.drop(5), 0)
        }
        png(mp, "sheet_map")
        SingleLayout.live = d
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)

        // ---- 3 + 5. the DS menu with the bigger room buttons; the row rising out of the swirl and dropping back into it
        val mt = SingleMenuShotsTest().also { it.up() }
        val ms = mt.Stage()
        ms.menu.order = SingleMenu.order(ms.strip.order)
        room(mt, ms, null, null)
        ms.cursor = Room.BAGS; ms.swirl(false, Phase.ROW)
        assertEquals("no B on the row's swirl out of a fight", false, ms.strip.menuRed)
        val sb = SingleVision.SWIRL_BOX
        val from = SingleMenu.Box(sb.l.toFloat(), sb.t.toFloat(), sb.r.toFloat(), sb.b.toFloat())
        ms.menu.play(Move.RISE, Phase.ROW, null, dockBox = from)
        for (f in listOf(0L, 100L)) { ms.menu.seek(f); png(menuLayer(mt, ms), "open_%03d".format(f)) }
        ms.menu.seek(SingleMenu.RISE_MS)
        png(menuLayer(mt, ms), "menu_row")
        ms.menu.play(Move.DROP, Phase.CLOSED, null, dockBox = from)
        for (f in listOf(60L, 120L)) { ms.menu.seek(f); png(menuLayer(mt, ms), "close_%03d".format(f)) }
        // the discs: inside the screen, apart, every name under its disc
        val ds = SingleMenu.discs(ms.menu.order, Room.BAGS)
        for (x in ds) assertTrue("${x.room} inside the screen", x.box.l >= 0f && x.box.r <= 1920f)
        for (i in 1 until ds.size) assertTrue("${ds[i].room} apart from ${ds[i - 1].room}", ds[i].box.l >= ds[i - 1].box.r)

        s.docks.close()
        out?.let { dir -> File(dir, "boxes.json").writeText(boxes.toString(1)) }
    }
}

package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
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
 * SINGLE SCREEN MODE, ROUND 2, BUILT (the user on test 1552, 2026-12-01, every recommended option; docs/SINGLE_SCREEN_ROUND2.md;
 * tools/render_single_round2.py lays these layers over the game with the add-on's real Wings): the REAL pipeline with SingleVision.on
 * and .round2 as CompanionHost sets them - the baked default (assets/companion/single_layout_default.json), the docks through
 * SinglePlayStage: the one square cast cluster bottom right (its page tab inside it, a tap or a swipe swaps the page), the chat bottom
 * left, the chat sheet (D-pad Left) and the map sheet (Home's map module open: D-pad Right) laid by the docks; the DS menu's bigger room
 * buttons, its row rising out of the swirl and dropping back. SINGLE_R2_SHOTS = the layers' folder (none: only the checks).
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
    private fun baked(): SingleLayout.Doc = SingleLayout.parse(docFile("companion/app/src/main/assets/companion/single_layout_default.json").readText())!!

    private fun png(b: Bitmap, name: String) {
        out?.let { d -> File(d, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
    }
    private fun arr(b: Box?) = b?.let { JSONArray().put(it.l).put(it.t).put(it.r).put(it.b) }

    private fun docks(s: SinglePlayStage, name: String): Bitmap {
        for (n in 0 until 10) { s.draw().recycle(); Thread.sleep(30); s.settle(2) }
        val b = s.draw()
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

    private fun touch(v: View, action: Int, x: Float, y: Float, t0: Long) {
        val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), action, x, y, 0)
        v.dispatchTouchEvent(e); e.recycle()
    }

    /** the baked default is round 2's layout: on the grid, 8 px apart, the cluster and the chat where the user asked */
    @Test fun theBakedDefaultIsRound2AndTidy() {
        val d = baked()
        assertEquals("the baked default is round 2's layout", SingleLayout.toJson(round2()).toString(), SingleLayout.toJson(d).toString())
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
            assertEquals("$t the cluster bottom right, its tab in it", SingleVision.R2_CLUSTER_BOX, l.item(Part.CAST).box)
            assertTrue("$t one cluster", l.item(Part.CAST_R).hidden)
            val chat = l.item(Part.CHAT).box!!
            assertEquals("$t the chat on the left edge", 16, chat.l)
            assertEquals("$t the chat 456 wide", 456, chat.w)
            SingleLayout.live = d
            assertEquals("$t the chat one step down: Small", SingleType.SMALL, SingleLayout.textPx(Part.CHAT, t), 0.6f)
            SingleLayout.live = SingleLayout.Doc()
        }
        assertEquals("Home: the chat's foot on the bottom edge", 1064, d.home.item(Part.CHAT).box!!.b)
        assertEquals("Combat's Wings pulled in 48 px (16 px off the cluster)", -48, d.combat.wings.spread)
    }

    @Test fun round2Built() {
        SingleVision.on = true; SingleVision.round2 = true
        val d = baked()
        SingleLayout.baked = d; SingleLayout.live = d
        val s = SinglePlayStage(app, partyOn = true, castBar = true)

        // ---- playing: the one square cluster bottom right (page 1, its tab), the chat bottom left
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)
        assertEquals(SingleVision.R2_CLUSTER_BOX, s.docks.boxNow(Piece.CAST))
        assertNull(s.docks.boxNow(Piece.CAST_R))
        val cl = s.docks.castBar.getChildAt(0) as CastStripView
        docks(s, "explore")
        assertTrue("square slots, a grid, its tab", !cl.roundSlots && cl.grid && cl.splitHalf == 1 && cl.pageTab == SingleVision.R2_TAB.toFloat())
        assertEquals(SingleVision.R2_SLOT.toFloat(), cl.slotRect(0).width(), 0.5f)
        assertTrue("the slots under the tab", cl.slotRect(0).top >= SingleVision.R2_TAB)
        // a tap on the tab: page 2; a sideways swipe on the cluster: page 1 again (touch only, no pad button)
        val t0 = SystemClock.uptimeMillis()
        touch(cl, MotionEvent.ACTION_DOWN, 100f, 12f, t0); touch(cl, MotionEvent.ACTION_UP, 100f, 12f, t0)
        assertEquals("a tap on the tab: page 2", 2, cl.splitHalf)
        assertEquals(2, s.home.dockCastPage)
        docks(s, "explore_p2")
        val t1 = SystemClock.uptimeMillis()
        touch(cl, MotionEvent.ACTION_DOWN, 160f, 150f, t1); touch(cl, MotionEvent.ACTION_MOVE, 120f, 152f, t1)
        touch(cl, MotionEvent.ACTION_MOVE, 80f, 154f, t1); touch(cl, MotionEvent.ACTION_UP, 80f, 154f, t1)
        assertEquals("a swipe: page 1", 1, cl.splitHalf)

        // ---- in combat
        s.fight(true)
        s.home.onCastCd(mapOf(1 to PadMapModel.FaceCd(30.0, 18.0, false, false)))
        s.home.onCastEv(CastStripModel.CastEv("start", listOf(0), listOf(0), 2.5, 1.4, false))
        s.play(Arr.IN, castOpen = false, rowAsk = null); s.settle(30)
        docks(s, "combat")
        s.home.onCastCd(emptyMap())
        s.home.onCastEv(CastStripModel.CastEv("stop", emptyList(), emptyList(), Double.NaN, Double.NaN, false))
        s.fight(false); s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)

        // ---- the cluster close up, both pages (3x)
        CastStripModel.States.put(mapOf(324 to CastStripModel.State(1, 0, 0), 2484 to CastStripModel.State(1, 1, 1)))
        s.home.onCastCd(mapOf(1 to PadMapModel.FaceCd(30.0, 18.0, false, false), 4 to PadMapModel.FaceCd(1.5, 0.6, true, false)))
        s.home.onCastEv(CastStripModel.CastEv("start", listOf(0), listOf(0), 2.5, 1.4, false))
        val box = SingleVision.R2_CLUSTER_BOX
        for (page in 1..2) {
            s.home.dockCastPage(page); s.settle(2)
            if (page == 2) { feedback(cl).tapped(6, SystemClock.elapsedRealtime())
                cl.onCastEv(CastStripModel.CastEv("fail", listOf(6), listOf(0), Double.NaN, Double.NaN, false)) }
            val k = 3
            val b = Bitmap.createBitmap(box.w * k, box.h * k, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); c.scale(k.toFloat(), k.toFloat()); s.lay(cl, box.w, box.h); cl.draw(c)
            png(b, "cluster_p${page}_3x")
        }
        s.home.dockCastPage(1)
        CastStripModel.States.put(emptyMap())
        s.home.onCastCd(emptyMap())
        s.home.onCastEv(CastStripModel.CastEv("stop", emptyList(), emptyList(), Double.NaN, Double.NaN, false))
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)

        // ---- the docks behind the menu (the cluster stepped back)
        s.docks.stepBack(SingleVision.controllerAlpha(SingleVision.State.HOME_MENU)); s.docks.backSettle(); s.settle(4)
        docks(s, "back_menu")
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.docks.backSettle(); s.settle(30)

        // ---- D-pad Left: the chat sheet (the docks lay it; its chips, L / R step them: Guild here)
        assertEquals("the sheet look", "chat", SingleLook.of(SingleLook.In(sheet = "chat", homeSub = true), vision = true).sheet)
        assertEquals("the pod frame's light dim (G1)", SinglePod.DIM, SingleLook.of(SingleLook.In(sheet = "chat"), vision = true).dim, 0f)
        assertNull("not over the pause wheel", SingleLook.of(SingleLook.In(sheet = "chat", pause = true), vision = true).sheet)
        s.home.sheetChip = 1
        s.play(Arr.OUT, castOpen = false, rowAsk = null, sheet = "chat"); s.settle(30)
        assertEquals(SingleVision.R2_CHAT_SHEET, s.docks.boxNow(Piece.CHAT))
        assertEquals(SingleVision.R2_CHAT_HEAD, s.docks.boxNow(Piece.SHEET))
        // the pod frame (G4): only the docks the chat pod covers step back; the minimap and the cluster stay live
        assertNotNull("the map stays live beside the chat pod", s.docks.boxNow(Piece.MAP))
        assertNotNull("the cluster stays live beside the chat pod", s.docks.boxNow(Piece.CAST))
        assertFalse(Piece.MAP in s.docks.podStep); assertFalse(Piece.CAST in s.docks.podStep)
        for (k in s.docks.podStep) assertTrue("$k is under the pod", s.docks.boxNow(k)!!.let { b ->
            b.hits(SingleVision.R2_CHAT_SHEET) || b.hits(SingleVision.R2_CHAT_HEAD) })
        docks(s, "sheet_chat")
        s.home.sheetChip = 0
        // ---- D-pad Right: Home's map module open = the map sheet
        assertTrue("the map module opens", s.home.openMapModule())
        s.settle(30)
        assertEquals(HomeModule.MAP, s.home.fullModuleNow())
        s.play(Arr.OUT, castOpen = false, rowAsk = null, sheet = "map"); s.settle(30)
        for (n in 0 until 8) { s.draw().recycle(); Thread.sleep(40); s.settle(2) }
        assertEquals(SingleVision.R2_MAP_SHEET, s.docks.boxNow(Piece.MAP))
        assertEquals(SingleVision.R2_MAP_SIDE, s.docks.boxNow(Piece.SHEET))
        docks(s, "sheet_map")
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)
        assertNull("the sheet gone back to play", s.docks.boxNow(Piece.SHEET))
        assertNotNull(s.docks.boxNow(Piece.CAST))

        // ---- the DS menu: the bigger room buttons; the row rising out of the swirl and dropping back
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
        assertEquals(200L, SingleMenu.RISE_MS); assertEquals(180L, SingleMenu.DROP_MS)
        val ds = SingleMenu.discs(ms.menu.order, Room.BAGS)
        for (x in ds) assertTrue("${x.room} inside the screen", x.box.l >= 0f && x.box.r <= 1920f)
        for (i in 1 until ds.size) assertTrue("${ds[i].room} apart from ${ds[i - 1].room}", ds[i].box.l >= ds[i - 1].box.r)
        assertTrue("the discs bigger", ds.filter { it.room != Room.HOME && it.room != Room.BAGS }.all { it.d == SingleMenu.R2_DISC_D })

        s.docks.close()
        out?.let { dir -> File(dir, "boxes.json").writeText(boxes.toString(1)) }
    }
}

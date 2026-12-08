package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
 * SINGLE SCREEN MODE'S VISION, BUILT (docs/SINGLE_SCREEN_VISION.md; the user approved the second sheet with his picks, 2026-12-01;
 * tools/render_single_vision.py lays these layers over the game with the add-ons' real Wings, their nbar40 fade included): the REAL
 * pipeline with SingleVision.on - the baked default (assets/companion/single_layout_default.json), Home's views lent to the REAL
 * SingleDocks through SinglePlayStage (CompanionHost's PLAY wiring): the map, the quest card, the chat, the party list, Home's own two
 * split tap-to-cast halves as the 2 x 2 corner clusters, the swirl hub at the bottom centre (the docks' CornerButton); the clusters
 * stepping back behind the DS menu (SingleDocks.stepBack); the REAL DS menu (SingleMenuShotsTest's Stage) rising out of the swirl, in a
 * fight, a 16:9 room on the full-width stage; the clusters close up; the REAL layout editor with its three text steps. Each is a
 * transparent 1920 x 1080 layer (the game, its dim and the Wings are the renderer's). SINGLE_VISION_SHOTS = the layers' folder (none:
 * only the checks).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SingleVisionShotsTest {
    private val out: File? = System.getenv("SINGLE_VISION_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val boxes = JSONObject()
    private val DIR = "v3"

    @Before fun up() { SingleLayout.reset(); SingleVision.on = false }
    @After fun down() {
        SingleLayout.reset(); SingleVision.on = false
        PartyModel.live.javaClass.getDeclaredField("party").apply { isAccessible = true }.set(PartyModel.live, null)
        HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
        CastSettings.buttonLayout = CastSettings.ButtonLayout.NINTENDO
        CastStripModel.States.put(emptyMap())
        HomeSettings.castBarCombat = CastStripModel.Combat.HIDE
    }

    private fun docFile(name: String): File = listOf(File(name), File("../$name"), File("../../$name")).firstOrNull { it.isFile } ?: File(name)

    /** the approved layout (docs/single_vision_layout.json) and the baked default (the APK's asset): one and the same */
    private fun vision(): SingleLayout.Doc = SingleLayout.parse(docFile("docs/single_vision_layout.json").readText())!!
    /** round 1's approved layout (the baked default up to round 2: SingleRound2ShotsTest checks the asset now) */
    private fun baked(): SingleLayout.Doc = SingleLayout.parse(docFile("docs/single_vision_layout.json").readText())!!

    private fun png(b: Bitmap, name: String) {
        out?.let { d -> File(d, DIR).apply { mkdirs() }.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }
    }
    private fun arr(b: Box?) = b?.let { JSONArray().put(it.l).put(it.t).put(it.r).put(it.b) }

    // ---------------------------------------------------------------- the checks on the baked default

    /** every box of the baked default on the grid, inside the edges, apart from each other and from the game's HUD; the user's picks */
    @Test fun theBakedDefaultIsTidy() {
        val d = baked()
        assertEquals("round 1's layout file", SingleLayout.toJson(vision()).toString(), SingleLayout.toJson(d).toString())
        for (t in Tab.values()) {
            val l = d.of(t)
            val shown = Part.values().filter { it.boxed && !l.item(it).hidden && l.item(it).box != null }.associateWith { l.item(it).box!! }
            for ((p, b) in shown) {
                for (v in listOf(b.l, b.t, b.r, b.b)) assertEquals("$t $p on the 8 px grid: $b", 0, v % SingleType.GAP)
                assertTrue("$t $p 16 px in from the edges: $b", b.l >= 16 && b.t >= 16 && b.r <= 1904 && b.b <= 1064)
            }
            val docks = shown.filterKeys { it != Part.MENU && it != Part.HINT }
            for ((a, ba) in docks) for ((c, bc) in docks) if (a.ordinal < c.ordinal)
                assertTrue("$t: $a $ba and $c $bc keep 8 px apart", !ba.hits(bc, SingleType.GAP - 1))
            for ((p, b) in docks) for (k in listOf(SinglePlayLayout.K1, SinglePlayLayout.K5))
                if (p != Part.PARTY) assertTrue("$t $p clear of the HUD $k", !b.hits(k))
            SingleLayout.live = d
            for (p in Part.values()) if (p.hasText && p != Part.BREATH && !l.item(p).hidden)
                assertTrue("$t $p text ${SingleLayout.textPx(p, t)} on the scale", SingleVision.SIZES.any { kotlin.math.abs(it - SingleLayout.textPx(p, t)) < 0.6f })
            SingleLayout.live = SingleLayout.Doc()
            assertEquals("$t left cluster", SingleVision.CLUSTER_L, l.item(Part.CAST).box)
            assertEquals("$t right cluster", SingleVision.CLUSTER_R, l.item(Part.CAST_R).box)
            assertEquals("$t swirl", SingleVision.SWIRL_BOX, l.item(Part.BTN_R).box)
            assertTrue("$t no cast button", l.item(Part.BTN_L).hidden)
            assertTrue("$t no home row", l.item(Part.ROW).hidden)
            assertTrue("$t the chat 16 px over the cluster", l.item(Part.CHAT).box!!.b + 16 <= SingleVision.CLUSTER_L.t)
            val m = l.item(Part.MAP).box!!; val q = l.item(Part.QUEST).box!!
            assertEquals("$t map and quest one column", m.l to m.r, q.l to q.r)
        }
        val h = d.home; val c = d.combat
        for (p in listOf(Part.MAP, Part.QUEST)) assertEquals("$p keeps the right edge", h.item(p).box!!.r, c.item(p).box!!.r)
        for (p in listOf(Part.CHAT, Part.PARTY, Part.CAST)) assertEquals("$p keeps the left edge", h.item(p).box!!.l, c.item(p).box!!.l)
        assertEquals("the stage one place in both", h.item(Part.MENU).box, c.item(Part.MENU).box)
        assertEquals("Combat's Wings pulled in 32 px", -32, c.wings.spread)
    }

    /** a 16:9 room's stage is the full width (the layout's top and foot) and its 16:9 layout fits there; a page room keeps the 960 box */
    @Test fun aWideRoomStandsOnTheFullWidthStage() {
        SingleLayout.live = baked()
        SingleVision.on = true
        for (r in SingleMenu.WIDE - SinglePod.ROOM_PODS) {                  // (Bags stands in its pod since step 3)
            assertEquals("$r's stage", SingleMenu.Box(16f, 40f, 1904f, 760f), SingleMenu.stage(r = r))
            assertTrue("$r laid in its 16:9 layout", SingleMenu.place(r).wideRoom)
        }
        assertEquals("a page room: the layout's box", SingleMenu.Box(480f, 40f, 1440f, 760f), SingleMenu.stage(r = Room.SETTINGS))
        assertFalse(SingleMenu.place(Room.SETTINGS).wide)
        assertEquals("a pod room (SinglePod, step 2): its pod", SingleMenu.Box(16f, 16f, 576f, 760f), SingleMenu.stage(r = Room.QUESTS))
        assertEquals("Bags (step 3): its corner pod", SingleMenu.Box(1272f, 420f, 1904f, 960f), SingleMenu.stage(r = Room.BAGS))
        SingleVision.on = false
        assertEquals("two screens / no vision: the layout's box for every room", SingleMenu.Box(480f, 40f, 1440f, 760f), SingleMenu.stage(r = Room.BAGS))
    }

    // ---------------------------------------------------------------- the real build's pictures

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

    private fun strip(s: SinglePlayStage, p: Piece): CastStripView =
        ((if (p == Piece.CAST) s.docks.castBar else s.docks.castBarR).getChildAt(0) as CastStripView)

    private fun feedback(v: CastStripView): CastStripModel.Feedback =
        CastStripView::class.java.getDeclaredField("feedback").apply { isAccessible = true }.get(v) as CastStripModel.Feedback

    @Test fun theVisionBuilt() {
        SingleVision.on = true
        SingleLayout.baked = baked(); SingleLayout.live = SingleLayout.baked
        val s = SinglePlayStage(app, partyOn = true, castBar = true)

        // ---- playing, out of combat: the docks on the baked default, the clusters and the swirl hub; no row, no cast button
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)
        val explore = docks(s, "explore")
        assertEquals(SingleVision.CLUSTER_L, s.docks.boxNow(Piece.CAST))
        assertEquals(SingleVision.CLUSTER_R, s.docks.boxNow(Piece.CAST_R))
        assertEquals(SingleVision.SWIRL_BOX, s.docks.boxNow(Piece.BTN_R))
        assertNull("no home row", s.docks.boxNow(Piece.ROW))
        assertNull("no cast button", s.docks.boxNow(Piece.BTN_L))
        val l = strip(s, Piece.CAST); val r = strip(s, Piece.CAST_R)
        assertTrue("the left cluster: Home's first half as a 2 x 2 on the glass", l.grid && l.glass && l.splitHalf == 1)
        assertTrue("the right cluster: Home's second half", r.grid && r.glass && r.splitHalf == 2)
        assertEquals(SingleVision.CLUSTER_SLOT.toFloat(), l.slotRect(0).width(), 0.5f)
        // the corners' pixels: something of ours drawn in each cluster and on the hub, nothing in the old row's middle band
        for (b in listOf(SingleVision.CLUSTER_L, SingleVision.CLUSTER_R, SingleVision.SWIRL_BOX))
            assertTrue("$b drawn", android.graphics.Color.alpha(explore.getPixel((b.l + b.r) / 2, (b.t + b.b) / 2)) > 0)
        assertEquals("nothing where the home row stood", 0, android.graphics.Color.alpha(explore.getPixel(600, 1040)))

        // ---- in combat: the docks shrink in place; a cast and a cooldown on the clusters (Home's own castev / castcd feed)
        s.fight(true)
        s.home.onCastCd(mapOf(1 to PadMapModel.FaceCd(30.0, 18.0, false, false)))
        s.home.onCastEv(CastStripModel.CastEv("start", listOf(0), listOf(0), 2.5, 1.4, false))
        s.play(Arr.IN, castOpen = false, rowAsk = null); s.settle(30)
        docks(s, "combat")
        assertEquals("the clusters stay in a fight (In combat: Stay)", SingleVision.CLUSTER_L, s.docks.boxNow(Piece.CAST))
        // In combat: Hide - the clusters go (the setting followed; Bar in Party mode off, else Party mode keeps them as it keeps the bar)
        assertTrue("a fight shown", s.home.fightShown())
        val partyShow = HomeSettings.castBarPartyShow
        HomeSettings.castBarPartyShow = false
        HomeSettings.castBarCombat = CastStripModel.Combat.HIDE
        s.fight(false); s.fight(true)
        s.play(Arr.IN, castOpen = false, rowAsk = null); s.settle(30)
        assertTrue("In combat: Hide - the clusters gone in a fight", s.home.dockCastHidden())
        assertNull(s.docks.boxNow(Piece.CAST)); assertNull(s.docks.boxNow(Piece.CAST_R))
        HomeSettings.castBarCombat = CastStripModel.Combat.STAY
        HomeSettings.castBarPartyShow = partyShow
        s.fight(false); s.fight(true)
        s.play(Arr.IN, castOpen = false, rowAsk = null); s.settle(30)
        assertEquals("Stay again: back", SingleVision.CLUSTER_L, s.docks.boxNow(Piece.CAST))
        s.home.onCastCd(emptyMap())
        s.home.onCastEv(CastStripModel.CastEv("stop", emptyList(), emptyList(), Double.NaN, Double.NaN, false))
        s.fight(false)
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)

        // ---- the clusters close up (3x): the cast outline, a cooldown with seconds, out of range, the GCD, not enough mana, refused
        CastStripModel.States.put(mapOf(324 to CastStripModel.State(1, 0, 0), 2484 to CastStripModel.State(1, 1, 1)))
        s.home.onCastCd(mapOf(1 to PadMapModel.FaceCd(30.0, 18.0, false, false), 4 to PadMapModel.FaceCd(1.5, 0.6, true, false)))
        s.home.onCastEv(CastStripModel.CastEv("start", listOf(0), listOf(0), 2.5, 1.4, false))
        feedback(r).tapped(6, android.os.SystemClock.elapsedRealtime())
        r.onCastEv(CastStripModel.CastEv("fail", listOf(6), listOf(0), Double.NaN, Double.NaN, false))
        for ((name, v) in listOf("cluster_l" to l, "cluster_r" to r)) {
            val k = 3
            val b = Bitmap.createBitmap(SingleVision.CLUSTER * k, SingleVision.CLUSTER * k, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); c.scale(k.toFloat(), k.toFloat()); v.draw(c)
            png(b, name + "_3x")
        }
        CastStripModel.States.put(emptyMap())
        s.home.onCastCd(emptyMap())
        s.home.onCastEv(CastStripModel.CastEv("stop", emptyList(), emptyList(), Double.NaN, Double.NaN, false))

        // ---- a menu over the game: every dock goes but the clusters, which step back (30 % behind the row, 18 % behind a room)
        s.docks.stepBack(SingleVision.controllerAlpha(SingleVision.State.HOME_MENU)); s.docks.backSettle(); s.settle(4)
        assertEquals(0.30f, s.docks.backA, 0.001f)
        assertNull("the chat gone behind the menu", s.docks.windowNow(Piece.CHAT))
        assertNotNull("the left cluster stays", s.docks.windowNow(Piece.CAST))
        assertEquals(SingleVision.BACK_SCALE, l.scaleX, 0.001f)
        docks(s, "clusters_menu")
        s.docks.stepBack(SingleVision.controllerAlpha(SingleVision.State.ROOM)); s.docks.backSettle(); s.settle(4)
        assertEquals(0.18f, s.docks.backA, 0.001f)
        docks(s, "clusters_room")
        // back to play: the clusters whole, the docks laid again
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.docks.backSettle(); s.settle(30)
        assertEquals(1f, s.docks.backA, 0.001f)
        assertEquals(SingleVision.CLUSTER_L, s.docks.boxNow(Piece.CAST))
        assertNotNull("the chat back", s.docks.windowNow(Piece.CHAT))

        // ---- the DS menu: the ring rising out of the swirl hub (the Home menu), its dims
        assertEquals(SingleVision.DIM_MENU, SingleLook.of(SingleLook.In(menuRow = true), vision = true).dim, 0f)
        assertEquals(SingleVision.DIM_ROOM, SingleLook.of(SingleLook.In(room = "CHARACTER"), vision = true).dim, 0f)
        assertEquals(SingleLook.DIM_PANEL, SingleLook.of(SingleLook.In(room = "CHARACTER")).dim, 0f)
        val mt = SingleMenuShotsTest().also { it.up() }
        val ms = mt.Stage()
        ms.menu.order = SingleMenu.order(ms.strip.order)
        room(mt, ms, null, null)
        ms.cursor = Room.HOME; ms.swirl(false, Phase.ROW)
        val sb = SingleVision.SWIRL_BOX
        val from = SingleMenu.Box(sb.l.toFloat(), sb.t.toFloat(), sb.r.toFloat(), sb.b.toFloat())
        ms.menu.play(Move.RISE, Phase.ROW, null, dockBox = from)
        for (f in listOf(0L, 60L, 120L)) { ms.menu.seek(f); png(menuLayer(mt, ms), "ring_%03d".format(f)) }
        ms.menu.seek(SingleMenu.RISE_MS)
        png(menuLayer(mt, ms), "menu_home")
        ms.cursor = Room.BAGS; ms.swirl(false, Phase.ROW); ms.menu.seek(SingleMenu.RISE_MS)
        png(menuLayer(mt, ms), "ring_bags")

        // ---- a room: Character on the full-width stage (the vision's 16:9 rule, no override; Bags is a pod since step 3)
        ms.cursor = Room.HOME
        ms.show(Room.CHARACTER)
        assertTrue("Character in its 16:9 layout", SingleMenu.place(Room.CHARACTER).wideRoom)
        ms.menu.play(Move.UNFOLD, Phase.ROOM, Room.CHARACTER); ms.swirl(false, Phase.ROOM); ms.menu.seek(SingleMenu.UNFOLD_MS)
        png(menuLayer(mt, ms), "room_character")
        ms.show(null); room(mt, ms, null, null)

        // ---- in a fight, Home pressed: the ring, the swirl red with B (SingleMenu.swirlRed), the edges flash red
        ms.fight = true; ms.cursor = Room.HOME
        ms.menu.play(Move.RISE, Phase.ROW, null, dockBox = from); ms.swirl(true, Phase.ROW); ms.menu.seek(SingleMenu.RISE_MS)
        assertEquals(true, ms.strip.menuRed)
        png(menuLayer(mt, ms), "fight_ring")
        ms.fight = false

        // ---- the layout editor over the docks, the chat picked: the three text steps; L3 one step down, R3 back up
        val m = SingleEditModel(SingleLayout.live, { t -> SingleLayout.live.of(t).items.mapNotNull { (p, i) -> i.box?.let { p to it } }.toMap() })
        assertFalse("no cast button in the editor", Part.BTN_L in m.parts)
        assertFalse("no Text - / Text + buttons", SingleEditModel.Btn.TEXT_UP in m.btns)
        repeat(Part.values().size) { if (m.sel != Part.CHAT) m.key("PADDRIGHT") }
        assertEquals(Part.CHAT, m.sel)
        assertEquals(26, m.textPx(Part.CHAT))
        m.key("PADLSTICK"); assertEquals("L3: Small", 22, m.textPx(Part.CHAT))
        m.key("PADLSTICK"); assertEquals("held at Small", 22, m.textPx(Part.CHAT))
        m.key("PADRSTICK"); m.key("PADRSTICK"); assertEquals("R3 twice: Large", 30, m.textPx(Part.CHAT))
        m.key("PADLSTICK"); assertEquals("back to Medium", 26, m.textPx(Part.CHAT))
        val ed = SingleEditView(app)
        ed.model = m
        ed.live = { p -> p.dock?.let { s.docks.windowNow(it) != null } ?: false }
        val eb = docks(s, "editor_under")
        s.lay(ed, 1920, 1080); ed.draw(Canvas(eb))
        png(eb, "editor")

        s.docks.close()
        out?.let { d -> File(d, DIR).apply { mkdirs() }.let { File(it, "boxes.json").writeText(boxes.toString(1)) } }
        assertNotNull(boxes.optJSONObject("explore"))
    }
}

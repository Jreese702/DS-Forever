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
 * THE TOP-SCREEN VISION'S MOCKUPS, SECOND SHEET (docs/SINGLE_SCREEN_VISION.md; the user's picks 2026-12-01; tools/render_single_vision.py
 * lays them over the game with the add-ons' real Wings): the REAL views with SingleVision.on - Home's docks lent to the REAL SingleDocks
 * (SinglePlayStage) on the proposed layout (docs/single_vision_layout.json), the bar's 8 slots as the two REAL CastStripViews of its split
 * halves laid as 2 x 2 clusters in the bottom corners, the swirl hub (SingleHomeDock, Strip's own disc) at the bottom centre, the REAL DS
 * menu round a rooms column (SingleMenuShotsTest's Stage) rising out of the swirl, in a fight (the red swirl with B, the red edges), a
 * room, the clusters close up (a cooldown, the cast outline, the shades, the refused flash) and the REAL layout editor with its three text
 * steps. Each is a transparent 1920 x 1080 layer plus its boxes (boxes.json); the game, the Wings, the dim and the controller's fade are
 * the renderer's. SINGLE_VISION_SHOTS = the layers' folder (none: only the checks).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SingleVisionShotsTest {
    private val out: File? = System.getenv("SINGLE_VISION_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val boxes = JSONObject()
    private val DIR = "v2"

    @Before fun up() { SingleLayout.reset(); SingleVision.on = false }
    @After fun down() {
        SingleLayout.reset(); SingleVision.on = false
        PartyModel.live.javaClass.getDeclaredField("party").apply { isAccessible = true }.set(PartyModel.live, null)
        HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
        CastSettings.buttonLayout = CastSettings.ButtonLayout.NINTENDO
        CastStripModel.States.put(emptyMap())
    }

    private fun docFile(name: String): File = listOf(File(name), File("../$name"), File("../../$name")).firstOrNull { it.isFile } ?: File(name)
    private fun visionJson(): JSONObject = JSONObject(docFile("docs/single_vision_layout.json").readText())

    /** the proposed layout (docs/single_vision_layout.json) */
    private fun vision(): SingleLayout.Doc = SingleLayout.parse(visionJson().toString())!!

    /** the right cast cluster's box in [t] (the vision's own key: not a [Part] until the build) */
    private fun castR(t: Tab): Box {
        val a = visionJson().getJSONObject(if (t == Tab.HOME) "home" else "combat").getJSONObject("cast_r").getJSONArray("box")
        return Box(a.getInt(0), a.getInt(1), a.getInt(0) + a.getInt(2), a.getInt(1) + a.getInt(3))
    }

    private fun png(b: Bitmap, name: String) {
        out?.let { d -> File(d, DIR).apply { mkdirs() }.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }
    }
    private fun arr(b: Box?) = b?.let { JSONArray().put(it.l).put(it.t).put(it.r).put(it.b) }

    // ---------------------------------------------------------------- the checks on the proposed layout

    /** every box of the proposed layout on the grid, inside the edges, apart from each other and from the game's HUD; the clusters and
     *  the swirl where the user put them */
    @Test fun theProposedLayoutIsTidy() {
        val d = vision()
        for (t in Tab.values()) {
            val l = d.of(t)
            val shown = Part.values().filter { it.boxed && !l.item(it).hidden && l.item(it).box != null }.associateWith { l.item(it).box!! }
            val all = shown.mapKeys { it.key.name } + ("CAST_R" to castR(t))
            for ((p, b) in all) {
                for (v in listOf(b.l, b.t, b.r, b.b)) assertEquals("$t $p on the 8 px grid: $b", 0, v % SingleType.GAP)
                assertTrue("$t $p 16 px in from the edges: $b", b.l >= 16 && b.t >= 16 && b.r <= 1904 && b.b <= 1064)
            }
            // the docks and the controls (never the DS menu's stage: it takes over the screen) 8 px apart
            val docks = all.filterKeys { it != Part.MENU.name && it != Part.HINT.name }
            for ((a, ba) in docks) for ((c, bc) in docks) if (a < c)
                assertTrue("$t: $a $ba and $c $bc keep 8 px apart", !ba.hits(bc, SingleType.GAP - 1))
            for ((p, b) in docks) for (k in listOf(SinglePlayLayout.K1, SinglePlayLayout.K5))
                if (p != Part.PARTY.name) assertTrue("$t $p clear of the HUD $k", !b.hits(k))
            // one type scale
            SingleLayout.live = d
            for (p in Part.values()) if (p.hasText && p != Part.BREATH && !l.item(p).hidden)
                assertTrue("$t $p text ${SingleLayout.textPx(p, t)} on the scale", SingleVision.SIZES.any { kotlin.math.abs(it - SingleLayout.textPx(p, t)) < 0.6f })
            SingleLayout.live = SingleLayout.Doc()
            // the user's picks: the clusters in the corners, the swirl at the bottom centre, no cast button, no home row
            assertEquals("$t left cluster", SingleVision.CLUSTER_L, l.item(Part.CAST).box)
            assertEquals("$t right cluster", SingleVision.CLUSTER_R, castR(t))
            assertEquals("$t swirl", SingleVision.SWIRL_BOX, l.item(Part.BTN_R).box)
            assertTrue("$t no cast button", l.item(Part.BTN_L).hidden)
            assertTrue("$t no home row", l.item(Part.ROW).hidden)
            // the chat keeps 16 px over the left cluster (they never crowd)
            assertTrue("$t the chat 16 px over the cluster", l.item(Part.CHAT).box!!.b + 16 <= SingleVision.CLUSTER_L.t)
            val m = l.item(Part.MAP).box!!; val q = l.item(Part.QUEST).box!!
            assertEquals("$t map and quest one column", m.l to m.r, q.l to q.r)
        }
        val h = d.home; val c = d.combat
        for (p in listOf(Part.MAP, Part.QUEST)) assertEquals("$p keeps the right edge", h.item(p).box!!.r, c.item(p).box!!.r)
        for (p in listOf(Part.CHAT, Part.PARTY, Part.CAST)) assertEquals("$p keeps the left edge", h.item(p).box!!.l, c.item(p).box!!.l)
        assertEquals("the stage one place in both", h.item(Part.MENU).box, c.item(Part.MENU).box)
    }

    // ---------------------------------------------------------------- the pieces drawn by hand (not docks until the build)

    private val bar by lazy { CastStripModel.parse(JSONObject(SinglePlayStage.CAST_DOC))!! }

    /** one cast cluster: the REAL CastStripView, its split [half] laid as the 2 x 2 grid on the glass */
    private fun cluster(half: Int): CastStripView = CastStripView(app) { }.apply {
        splitHalf = half; grid = true; glass = true
        side = if (half == 1) CastStripModel.Side.LEFT else CastStripModel.Side.RIGHT
        update(bar)
    }

    private fun feedback(v: CastStripView): CastStripModel.Feedback =
        CastStripView::class.java.getDeclaredField("feedback").apply { isAccessible = true }.get(v) as CastStripModel.Feedback

    /** the clusters (and [swirl]: the hub) over [b] at their boxes */
    private fun controls(s: SinglePlayStage, b: Bitmap, l: CastStripView, r: CastStripView, swirl: SingleHomeDock?, k: Float = 1f) {
        val c = Canvas(b)
        for ((v, box) in listOf(l to SingleVision.CLUSTER_L, r to SingleVision.CLUSTER_R)) {
            s.lay(v, box.w, box.h)
            c.save(); c.translate(box.l.toFloat(), box.t.toFloat())
            if (k < 1f) c.saveLayerAlpha(0f, 0f, box.w.toFloat(), box.h.toFloat(), (255 * k).toInt())
            v.draw(c); c.restore()
        }
        if (swirl != null) { s.lay(swirl, 1920, 1080); swirl.draw(c) }
    }

    private fun docks(s: SinglePlayStage, name: String): Bitmap {
        for (n in 0 until 10) { s.draw().recycle(); Thread.sleep(30); s.settle(2) }
        val b = s.draw()
        val j = JSONObject()
        for (k in listOf(Piece.MAP, Piece.PARTY, Piece.CHAT, Piece.QUEST)) j.put(k.name.lowercase(), arr(s.docks.boxNow(k)))
        j.put("cast_l", arr(SingleVision.CLUSTER_L)).put("cast_r", arr(SingleVision.CLUSTER_R)).put("swirl", arr(SingleVision.SWIRL_BOX))
        boxes.put(name, j)
        return b
    }

    /** the DS menu's Stage with any view as its room */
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

    /** the menu's window over a transparent screen (the game, its dim and the faded controller are the renderer's) */
    private fun menuLayer(mt: SingleMenuShotsTest, ms: SingleMenuShotsTest.Stage): Bitmap {
        mt.lay(ms.root, 1920, 1080)
        val warm = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        for (i in 0 until 3) { ms.root.draw(Canvas(warm)); mt.idle(120) }
        mt.lay(ms.root, 1920, 1080)
        val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        ms.root.draw(Canvas(b))
        return b
    }

    /** the vision's stage for a 16:9 room: the page stage's top and foot, the screen's width less the edges */
    private val WIDE_STAGE = Box(16, 40, 1904, 760)

    /** the editor's rule boxes (the arrangement's own places) for a piece with none of its own */
    private fun rule(s: SinglePlayStage, t: Tab): Map<Part, Box> {
        val arr = SingleLayout.arrOf(t)
        val p = SinglePlayLayout.plan(arr, true, SinglePlayLayout.Hud(), 1920, 1080, s.home.dockPartyH(),
            questH = s.home.dockQuestH(fold = arr == Arr.IN) ?: 180, castH = s.home.dockCastH() ?: SinglePlayLayout.CAST_H_DEF, rowAsk = true)
        val m = HashMap<Part, Box>()
        for (part in Part.values()) part.dock?.let { d -> p.box(d)?.let { m[part] = it } }
        m[Part.HINT] = SingleLayout.hintRule()
        m[Part.BREATH] = SingleLayout.breathRule()
        val st = SingleMenu.STAGE
        m[Part.MENU] = Box(st.l.toInt(), st.t.toInt(), st.r.toInt(), st.b.toInt())
        return m
    }

    // ---------------------------------------------------------------- the pictures

    @Test fun theVisionSecondSheet() {
        SingleVision.on = true
        val doc = vision()
        // the docks lay the map, quest card, chat and party list; the clusters and the swirl are drawn here (not docks until the build)
        fun handDrawn(l: SingleLayout.Layout) = l.with(Part.CAST, l.item(Part.CAST).copy(hidden = true))
            .with(Part.BTN_R, l.item(Part.BTN_R).copy(hidden = true))
        val dockDoc = doc.with(Tab.HOME, handDrawn(doc.home)).with(Tab.COMBAT, handDrawn(doc.combat))
        SingleLayout.live = dockDoc
        val s = SinglePlayStage(app, partyOn = true, castBar = true)
        val left = cluster(1); val right = cluster(2)
        val hub = SingleHomeDock(app).apply { drawSwirl = { c, cx, cy, dd -> s.strip.drawDiscAt(c, cx, cy, dd) } }
        assertEquals(SingleVision.SWIRL_BOX, hub.swirl)

        // ---- playing, out of combat
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)
        assertNull("no home row", s.docks.boxNow(Piece.ROW))
        assertNull("no cast button", s.docks.boxNow(Piece.BTN_L))
        val explore = docks(s, "explore")
        controls(s, explore, left, right, hub)
        png(explore, "explore")
        // the clusters alone (the renderer fades them behind a menu: 30 % / 18 %)
        val cl = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        controls(s, cl, left, right, null)
        png(cl, "clusters")
        val sw = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        s.lay(hub, 1920, 1080); hub.draw(Canvas(sw))
        png(sw, "swirl")

        // ---- playing, in combat: the docks shrink in place; a cooldown runs on slot 2, slot 1 is being cast
        s.fight(true)
        s.play(Arr.IN, castOpen = false, rowAsk = null); s.settle(30)
        left.onCd(mapOf(1 to PadMapModel.FaceCd(30.0, 18.0, false, false)))
        right.onCd(mapOf(4 to PadMapModel.FaceCd(1.5, 0.9, true, false), 5 to PadMapModel.FaceCd(1.5, 0.9, true, false),
            6 to PadMapModel.FaceCd(1.5, 0.9, true, false), 7 to PadMapModel.FaceCd(1.5, 0.9, true, false)))
        left.onCastEv(CastStripModel.CastEv("start", listOf(0), listOf(0), 2.5, 1.4, false))
        val combat = docks(s, "combat")
        controls(s, combat, left, right, hub)
        png(combat, "combat")
        left.onCd(emptyMap()); right.onCd(emptyMap())
        left.onCastEv(CastStripModel.CastEv("stop", emptyList(), emptyList(), Double.NaN, Double.NaN, false))
        s.fight(false)

        // ---- the clusters close up (2x): every state the bar draws, in its round slot
        CastStripModel.States.put(mapOf(324 to CastStripModel.State(1, 0, 0), 2484 to CastStripModel.State(1, 1, 1)))
        left.onCd(mapOf(1 to PadMapModel.FaceCd(30.0, 18.0, false, false)))
        left.onCastEv(CastStripModel.CastEv("start", listOf(0), listOf(0), 2.5, 1.4, false))
        right.onCd(mapOf(4 to PadMapModel.FaceCd(1.5, 0.6, true, false)))
        val now = android.os.SystemClock.elapsedRealtime()
        feedback(right).tapped(6, now)
        right.onCastEv(CastStripModel.CastEv("fail", listOf(6), emptyList(), Double.NaN, Double.NaN, false))
        for ((name, v) in listOf("cluster_l" to left, "cluster_r" to right)) {
            val k = 3
            val b = Bitmap.createBitmap(SingleVision.CLUSTER * k, SingleVision.CLUSTER * k, Bitmap.Config.ARGB_8888)
            s.lay(v, SingleVision.CLUSTER, SingleVision.CLUSTER)
            val c = Canvas(b); c.scale(k.toFloat(), k.toFloat()); v.draw(c)
            png(b, name + "_3x")
        }
        CastStripModel.States.put(emptyMap())
        left.onCd(emptyMap()); right.onCd(emptyMap())
        left.onCastEv(CastStripModel.CastEv("stop", emptyList(), emptyList(), Double.NaN, Double.NaN, false))

        // ---- the swirl ring: the DS menu's row rising out of the swirl at the bottom centre (the Home menu)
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
        // the cursor on a room (its name under it)
        ms.cursor = Room.BAGS; ms.swirl(false, Phase.ROW); ms.menu.seek(SingleMenu.RISE_MS)
        png(menuLayer(mt, ms), "ring_bags")

        // ---- a room: Bags on the stage (a 16:9 room: the full-width stage, the page stage's top and foot)
        ms.cursor = Room.HOME
        SingleLayout.live = dockDoc.with(Tab.HOME, dockDoc.home.with(Part.MENU, dockDoc.home.item(Part.MENU).copy(box = WIDE_STAGE)))
        ms.show(Room.BAGS)
        ms.menu.play(Move.UNFOLD, Phase.ROOM, Room.BAGS); ms.swirl(false, Phase.ROOM); ms.menu.seek(SingleMenu.UNFOLD_MS)
        png(menuLayer(mt, ms), "room_bags")
        SingleLayout.live = dockDoc
        ms.show(null); room(mt, ms, null, null)

        // ---- in a fight, Home pressed: the ring with the swirl red with B, the edges flash red
        ms.fight = true; ms.cursor = Room.HOME
        ms.menu.play(Move.RISE, Phase.ROW, null, dockBox = from); ms.swirl(true, Phase.ROW); ms.menu.seek(SingleMenu.RISE_MS)
        png(menuLayer(mt, ms), "fight_ring")
        ms.fight = false

        // ---- the layout editor over the docks, the chat picked: its three text steps
        s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)
        val m = SingleEditModel(doc, { t -> rule(s, t) })
        repeat(Part.values().size) { if (m.sel != Part.CHAT) m.key("PADDRIGHT") }
        assertEquals(Part.CHAT, m.sel)
        assertEquals(SingleVision.TextStep.MEDIUM, SingleVision.step(m.textPx(Part.CHAT)!!.toFloat()))
        val ed = SingleEditView(app)
        ed.model = m
        ed.live = { p -> p.dock?.let { s.docks.windowNow(it) != null } ?: false }
        ed.extra = listOf("Cast cluster (right)" to SingleVision.CLUSTER_R)
        val eb = docks(s, "editor")
        controls(s, eb, left, right, hub)
        s.lay(ed, 1920, 1080); ed.draw(Canvas(eb))
        png(eb, "editor")

        s.docks.close()
        out?.let { d -> File(d, DIR).apply { mkdirs() }.let { File(it, "boxes.json").writeText(boxes.toString(1)) } }
        assertNotNull(boxes.optJSONObject("explore"))
    }
}

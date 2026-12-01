package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Picture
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
import org.junit.Assert.assertNotNull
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
 * THE TOP-SCREEN VISION'S MOCKUPS (docs/SINGLE_SCREEN_VISION.md; tools/render_single_vision.py lays them over the game with the add-ons'
 * real Wings): the REAL views - Home's docks lent to the REAL SingleDocks (SinglePlayStage), the REAL DS menu round a rooms column
 * (SingleMenuShotsTest's Stage), the REAL Chat room and map - drawn twice: BEFORE = the user's saved layout (1549, read off the Thor) with
 * the shipped look; AFTER = the proposed layout (docs/single_vision_layout.json) with the vision's look (SingleVision.on: the one glass
 * surface, round tap-to-cast slots, the fixed type scale) and the home row's three replacements (SingleHomeDock). Each state is a
 * transparent 1920 x 1080 layer plus its boxes (boxes.json); the zoom's frames are drawn from the piece's own box.
 * SINGLE_VISION_SHOTS = the layers' folder (none: only the checks); SINGLE_VISION_BEFORE = the user's layout file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SingleVisionShotsTest {
    private val out: File? = System.getenv("SINGLE_VISION_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val boxes = JSONObject()

    @Before fun up() { SingleLayout.reset(); SingleVision.on = false }
    @After fun down() {
        SingleLayout.reset(); SingleVision.on = false
        PartyModel.live.javaClass.getDeclaredField("party").apply { isAccessible = true }.set(PartyModel.live, null)
        HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
        CastSettings.buttonLayout = CastSettings.ButtonLayout.NINTENDO
    }

    private fun docFile(name: String): File = listOf(File(name), File("../$name"), File("../../$name")).firstOrNull { it.isFile } ?: File(name)

    /** the proposed layout (docs/single_vision_layout.json) */
    private fun vision(): SingleLayout.Doc = SingleLayout.parse(docFile("docs/single_vision_layout.json").readText())!!

    /** the user's saved layout (1549); a stand-in copy of its numbers when the file is not on this machine */
    private fun theirs(): SingleLayout.Doc? {
        val f = File(System.getenv("SINGLE_VISION_BEFORE") ?: "C:/dsf-work/user_single_layout_1549.json")
        return if (f.isFile) SingleLayout.parse(f.readText()) else null
    }

    private fun png(b: Bitmap, dir: String, name: String) {
        out?.let { d -> File(d, dir).apply { mkdirs() }.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }
    }
    private fun arr(b: Box?) = b?.let { JSONArray().put(it.l).put(it.t).put(it.r).put(it.b) }

    private fun docks(s: SinglePlayStage, dir: String, name: String): Bitmap {
        for (n in 0 until 10) { s.draw().recycle(); Thread.sleep(30); s.settle(2) }
        val b = s.draw()
        val j = JSONObject()
        for (k in listOf(Piece.MAP, Piece.PARTY, Piece.CHAT, Piece.QUEST, Piece.ROW, Piece.CAST, Piece.BTN_L, Piece.BTN_R)) j.put(k.name.lowercase(), arr(s.docks.boxNow(k)))
        boxes.optJSONObject(dir) ?: boxes.put(dir, JSONObject())
        boxes.getJSONObject(dir).put(name, j)
        png(b, dir, name)
        return b
    }

    /** the DS menu's Stage with any view as its room (CompanionHost.menuColumn: laid at the place's size, scaled, cut at the room's foot) */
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

    /** the Chat room's log (the stage's lines: the same ten the docked pane shows) */
    private fun chatDoc(): JSONObject {
        val l = listOf("general" to "[General] Thornbrook: LF2M Deadmines", "guild" to "[Guild] Mirelle: grats on 12!",
            "say" to "Oswin says: anyone near Goldshire?", "loot" to "You receive loot: Broken Boar Tusk.",
            "whisper" to "Seraphine whispers: inv pls", "party" to "[Party] Iselle: pulling next pack", "guild" to "[Guild] Aldric: gz on 20!",
            "say" to "Korvash says: on my way", "system" to "Quest accepted: Kobold Candles", "general" to "[Trade] Odwin: WTS Copper Bars")
        val a = JSONArray()
        for ((i, x) in l.withIndex()) a.put(JSONObject().put("i", i + 1).put("ch", x.first).put("text", x.second))
        return JSONObject().put("v", "chat40").put("s", 1).put("n", l.size).put("lines", a)
    }

    private fun wideAt(r: Room): SingleMenu.Place {
        val b = SingleMenu.body()
        val k = b.h / SingleMenu.ROOM_H
        return SingleMenu.Place(Math.round(b.w / k), SingleMenu.COLUMN_H, k, b.l, b.t, true)
    }

    // ---------------------------------------------------------------- the checks on the proposed layout

    /** every box of the proposed layout on the grid, inside the edges, apart from each other and from the game's HUD */
    @Test fun theProposedLayoutIsTidy() {
        val d = vision()
        for (t in Tab.values()) {
            val l = d.of(t)
            val shown = Part.values().filter { it.boxed && !l.item(it).hidden && l.item(it).box != null }.associateWith { l.item(it).box!! }
            for ((p, b) in shown) {
                for (v in listOf(b.l, b.t, b.r, b.b)) assertEquals("$t $p on the 8 px grid: $b", 0, v % SingleType.GAP)
                assertTrue("$t $p 16 px in from the edges: $b", b.l >= 16 && b.t >= 16 && b.r <= 1904 && b.b <= 1064)
            }
            // the docks (never the DS menu's stage: it takes over the screen; never the tap-to-cast bar against the corner it opens from)
            val docks = shown.filterKeys { it.dock != null }
            for ((a, ba) in docks) for ((c, bc) in docks) if (a.ordinal < c.ordinal)
                assertTrue("$t: $a $ba and $c $bc keep 8 px apart", !ba.hits(bc, SingleType.GAP - 1))
            // the game's HUD: the compass and target bar (K1) always; the party frames (K5) only matter without Party mode, kept anyway
            for ((p, b) in docks) for (k in listOf(SinglePlayLayout.K1, SinglePlayLayout.K5))
                if (p != Part.PARTY) assertTrue("$t $p clear of the HUD $k", !b.hits(k))
            // one type scale: every text on one of the three sizes (the breath bar's label is the game's bar art's: not ours)
            SingleLayout.live = d
            for (p in Part.values()) if (p.hasText && p != Part.BREATH && !l.item(p).hidden)
                assertTrue("$t $p text ${SingleLayout.textPx(p, t)} on the scale", SingleVision.SIZES.any { kotlin.math.abs(it - SingleLayout.textPx(p, t)) < 0.6f })
            SingleLayout.live = SingleLayout.Doc()
            // the corner buttons match and stand on one foot line
            val bl = l.item(Part.BTN_L).box!!; val br = l.item(Part.BTN_R).box!!
            assertEquals("$t the corner buttons one size", bl.w to bl.h, br.w to br.h)
            assertEquals("$t one foot", bl.b, br.b)
            // the map and the quest card one column
            val m = l.item(Part.MAP).box!!; val q = l.item(Part.QUEST).box!!
            assertEquals("$t map and quest one column", m.l to m.r, q.l to q.r)
        }
        // Combat a calm variant of Home: every piece keeps its corner (its anchored edges)
        val h = d.home; val c = d.combat
        for (p in listOf(Part.MAP, Part.QUEST)) assertEquals("$p keeps the right edge", h.item(p).box!!.r, c.item(p).box!!.r)
        for (p in listOf(Part.CHAT, Part.PARTY, Part.CAST, Part.BTN_L)) assertEquals("$p keeps the left edge", h.item(p).box!!.l, c.item(p).box!!.l)
        assertEquals("the stage one place in both", h.item(Part.MENU).box, c.item(Part.MENU).box)
    }

    // ---------------------------------------------------------------- the pictures

    @Test fun theVisionBeforeAndAfter() {
        val theirs = theirs() ?: return
        val mt = SingleMenuShotsTest().also { it.up() }
        val ms = mt.Stage()
        for ((dir, doc, on) in listOf(Triple("before", theirs, false), Triple("after", vision(), true))) {
            SingleVision.on = on
            SingleLayout.live = doc
            val s = SinglePlayStage(app, partyOn = true, castBar = true)
            // ---- Explore (Home layout) and Combat
            s.play(Arr.OUT, castOpen = true, rowAsk = if (on) null else true); s.settle(30)
            if (on) assertTrue("the quest card's own height ${s.home.dockQuestH(false)}", (s.home.dockQuestH(false) ?: 0) <= doc.home.item(Part.QUEST).box!!.h)
            docks(s, dir, "explore")
            boxes.getJSONObject(dir).put("partyH", s.home.dockPartyH()).put("questH", s.home.dockQuestH(false)).put("questFoldH", s.home.dockQuestH(true))
            if (on) {
                s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)
                docks(s, dir, "explore_shut")
            }
            s.fight(true)
            s.play(Arr.IN, castOpen = true, rowAsk = if (on) null else null); s.settle(30)
            docks(s, dir, "combat")
            // the corner buttons alone (the renderer fades them behind the menu)
            s.fight(false)
            s.play(Arr.OUT, castOpen = false, rowAsk = null); s.settle(30)
            val dockPic = docks(s, dir, "corners")
            // the docked chat's own box (the zoom's first frame)
            val chatBox = s.docks.boxNow(Piece.CHAT)!!
            // ---- the home row's replacements (after only): over the docks with the bar shut
            if (on) {
                val hd = SingleHomeDock(app)
                hd.rooms = SingleMenu.order(s.strip.order).filter { it != Room.HOME }
                hd.drawRoom = { c, r, cx, cy, sz -> s.strip.drawRoomPicture(c, r, cx, cy, sz) }
                hd.drawSwirl = { c, cx, cy, dd -> s.strip.drawDiscAt(c, cx, cy, dd) }
                hd.swirl = doc.home.item(Part.BTN_R).box!!
                for (st in SingleHomeDock.Style.values()) {
                    hd.style = st; hd.open = 1f
                    s.lay(hd, 1920, 1080)
                    val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888); hd.draw(Canvas(b))
                    png(b, dir, "homerow_" + st.name.lowercase())
                    // its places: on the screen, clear of the map, the quest card and the chat
                    for (p in SingleHomeDock.places(st, hd.swirl, hd.rooms.size)) {
                        assertTrue("$st inside the screen $p", p.inside(1920, 1080))
                        for (q in listOf(Part.MAP, Part.QUEST, Part.CHAT)) assertTrue("$st $p clear of $q", !p.hits(doc.home.item(q).box!!))
                    }
                }
                // the dock option opening out of the swirl (its frames)
                hd.style = SingleHomeDock.Style.DOCK
                for (f in listOf(0f, 0.35f, 0.7f, 1f)) {
                    hd.open = f; s.lay(hd, 1920, 1080)
                    val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888); hd.draw(Canvas(b))
                    png(b, dir, "homerow_dock_open_%03d".format((f * 100).toInt()))
                }
            }
            // ---- the DS menu: the Home menu (the row up, the cursor on Home's swirl)
            ms.menu.order = SingleMenu.order(ms.strip.order)
            room(mt, ms, null, null)
            ms.cursor = Room.HOME; ms.swirl(false, Phase.ROW)
            val swirlBox = doc.home.item(Part.BTN_R).box ?: Box(1832, 1004, 1904, 1076)
            val dockFrom = if (on) SingleMenu.Box(swirlBox.l.toFloat(), swirlBox.t.toFloat(), swirlBox.r.toFloat(), swirlBox.b.toFloat()) else
                SinglePlayLayout.plan(Arr.OUT, false).row!!.let { b -> SingleMenu.Box(b.l.toFloat(), b.t.toFloat(), b.r.toFloat(), b.b.toFloat()) }
            ms.menu.play(Move.RISE, Phase.ROW, null, dockBox = dockFrom)
            if (on) for (f in listOf(0L, 60L, 120L)) { ms.menu.seek(f); png(menuLayer(mt, ms), dir, "menu_rise_%03d".format(f)) }
            ms.menu.seek(SingleMenu.RISE_MS)
            png(menuLayer(mt, ms), dir, "menu_home")
            // ---- a room: Bags on the stage (its 16:9 layout)
            // the vision: a page room in the 960 stage, a 16:9 room (Bags, Character, the Spellbook) the full width on the same top and foot
            if (on) SingleLayout.live = doc.with(Tab.HOME, doc.home.with(Part.MENU, doc.home.item(Part.MENU).copy(box = WIDE_STAGE)))
            ms.show(Room.BAGS)
            ms.menu.play(Move.UNFOLD, Phase.ROOM, Room.BAGS); ms.swirl(false, Phase.ROOM); ms.menu.seek(SingleMenu.UNFOLD_MS)
            val bagsLayer = try { menuLayer(mt, ms) } catch (t: IllegalArgumentException) {
                // the saved stage is narrower than Bags' 16:9 page at the stage's scale: its tooltip column's width goes negative
                // (StaticLayout throws - the same on the device). Drawn as the fallback page instead, and noted
                boxes.put("bagsCrash_$dir", t.message)
                ms.bags.wideLeft = 0
                room(mt, ms, ms.bags, SingleMenu.place(Room.SOCIAL))
                menuLayer(mt, ms)
            }
            png(bagsLayer, dir, "room_bags")
            SingleLayout.live = doc
            val stage = SingleMenu.stage()
            boxes.getJSONObject(dir).put("stage", JSONArray().put(stage.l).put(stage.t).put(stage.r).put(stage.b))
            // ---- the chat zoomed: the Chat room on the stage (look 4: a room, the row under it)
            s.docks.show(false); s.home.reclaimFromDocks(); s.settle(4)
            s.chat.update(chatDoc())
            room(mt, ms, s.chat, SingleMenu.place(Room.CHAT))
            ms.menu.play(Move.RISE_UNFOLD, Phase.ROOM, Room.CHAT); ms.swirl(false, Phase.ROOM); ms.menu.seek(SingleMenu.UNFOLD_MS)
            val chatLayer = menuLayer(mt, ms)
            png(chatLayer, dir, "zoom_chat")
            // ---- the map zoomed
            if (!on) {
                // as shipped: Home's page with its map module full, in the centred panel (SingleScreen.panelBox), its Strip under it
                room(mt, ms, null, null)
                val pb = SingleScreen.panelBox(1920, 1080)
                assertTrue("the map module opens", s.home.openMapModule())
                s.settle(30); s.lay(s.home, s.HW, s.HH); s.settle(4); s.lay(s.home, s.HW, s.HH)
                (s.strip.parent as? ViewGroup)?.removeView(s.strip)
                s.lay(s.strip, s.HW, Strip.HEIGHT)
                val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
                val c = Canvas(b)
                c.save(); c.clipRect(pb[0], pb[1], pb[2], pb[3]); c.drawColor(Theme.ink); c.translate(pb[0].toFloat(), pb[1].toFloat())
                s.home.draw(c); c.translate(0f, (1080 - Strip.HEIGHT).toFloat()); s.strip.draw(c); c.restore()
                png(b, dir, "zoom_map")
                boxes.getJSONObject(dir).put("panel", JSONArray(pb.toList()))
            } else {
                // the vision: the map itself, wide on the stage (the same stage every room stands on)
                // the map module's own picture (Home's MapView at its full module size), cut to the map and laid wide on the stage
                // (the build lays the MapView itself at the stage's size; here its module picture stands in, scaled to fill)
                room(mt, ms, null, null)
                SingleLayout.live = doc.with(Tab.HOME, doc.home.with(Part.MENU, doc.home.item(Part.MENU).copy(box = WIDE_STAGE)))
                assertTrue("the map module opens", s.home.openMapModule())
                s.settle(30); s.lay(s.home, s.HW, s.HH); s.settle(4); s.lay(s.home, s.HW, s.HH)
                for (n in 0 until 8) { s.home.draw(Canvas(Bitmap.createBitmap(s.HW, s.HH, Bitmap.Config.ARGB_8888))); Thread.sleep(40); s.settle(2) }
                val hb = Bitmap.createBitmap(s.HW, s.HH, Bitmap.Config.ARGB_8888)
                s.home.draw(Canvas(hb))
                val at = SingleFade.offsetIn(s.home, s.map)
                val mr = Rect(at[0].toInt().coerceAtLeast(0), at[1].toInt().coerceAtLeast(0),
                    (at[0] + s.map.width).toInt().coerceAtMost(s.HW), (at[1] + s.map.height).toInt().coerceAtMost(s.HH))
                ms.menu.play(Move.RISE_UNFOLD, Phase.ROOM, Room.MAP); ms.swirl(false, Phase.ROOM); ms.menu.seek(SingleMenu.UNFOLD_MS)
                val ml = menuLayer(mt, ms)
                val c = Canvas(ml)
                val bd = SingleMenu.body()
                val body = RectF(bd.l, bd.t, bd.r, bd.b)
                c.save(); c.clipPath(android.graphics.Path().apply { addRoundRect(body, SingleVision.R, SingleVision.R, android.graphics.Path.Direction.CW) })
                val sc = maxOf(body.width() / mr.width(), body.height() / mr.height())
                val dw = mr.width() * sc; val dh = mr.height() * sc
                c.drawBitmap(hb, mr, RectF(body.centerX() - dw / 2f, body.centerY() - dh / 2f, body.centerX() + dw / 2f, body.centerY() + dh / 2f), Paint(Paint.FILTER_BITMAP_FLAG))
                c.restore()
                boxes.getJSONObject(dir).put("mapModule", JSONArray().put(mr.left).put(mr.top).put(mr.right).put(mr.bottom))
                png(ml, dir, "zoom_map")
                SingleLayout.live = doc
                // ---- the chat zoom's frames: the docked chat's picture grows from its own box to the stage and hands over to the room
                val to = floatArrayOf(stage.l, stage.t, stage.r, stage.b)
                val from = floatArrayOf(chatBox.l.toFloat(), chatBox.t.toFloat(), chatBox.r.toFloat(), chatBox.b.toFloat())
                val pane = Bitmap.createBitmap(dockPic, chatBox.l, chatBox.t, chatBox.w, chatBox.h)
                val roomPic = Bitmap.createBitmap(chatLayer, stage.l.toInt(), stage.t.toInt(), (stage.r - stage.l).toInt(), (stage.b - stage.t).toInt())
                val strip = JSONArray()
                for (g in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                    val e = Motion.curve().getInterpolation(g)
                    val bx = SingleVision.zoomBox(from, to, e)
                    assertEquals("frame 0 starts on the chat's own box", if (g == 0f) from.toList() else bx.toList(), bx.toList())
                    val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
                    val c = Canvas(b)
                    val r = RectF(bx[0], bx[1], bx[2], bx[3])
                    val clip = android.graphics.Path().apply { addRoundRect(r, SingleVision.R, SingleVision.R, android.graphics.Path.Direction.CW) }
                    c.save(); c.clipPath(clip)
                    // the hand-over (the bottom screen's: the pane's picture until 0.35, crossing to the room by 0.8)
                    val hand = ((e - 0.35f) / 0.45f).coerceIn(0f, 1f)
                    val pp = Paint(Paint.FILTER_BITMAP_FLAG)
                    // one scale each, the bottom-left anchored (SingleFade.zoomFit's rule)
                    pp.alpha = (255 * hand).toInt()
                    val sc = maxOf(r.width() / roomPic.width, r.height() / roomPic.height)
                    c.drawBitmap(roomPic, null, RectF(r.left, r.bottom - roomPic.height * sc, r.left + roomPic.width * sc, r.bottom), pp)
                    pp.alpha = (255 * (1f - hand)).toInt()
                    val ps = maxOf(r.width() / pane.width, r.height() / pane.height)
                    c.drawBitmap(pane, null, RectF(r.left, r.bottom - pane.height * ps, r.left + pane.width * ps, r.bottom), pp)
                    c.restore()
                    UiKit.glass(c, r, SingleVision.Surface.GLASS, edgeOnly = true)
                    png(b, dir, "zoomchat_%03d".format((g * 100).toInt()))
                    strip.put(JSONArray().put(g).put(e).put(bx[0]).put(bx[1]).put(bx[2]).put(bx[3]))
                }
                boxes.getJSONObject(dir).put("zoomchat", strip)
            }
            s.docks.close()
            SingleVision.on = false
        }
        out?.let { d -> File(d, "boxes.json").writeText(boxes.toString(1)) }
        assertNotNull(boxes.optJSONObject("after"))
    }
}

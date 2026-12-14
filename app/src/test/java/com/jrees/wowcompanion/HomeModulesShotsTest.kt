package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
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
import org.junit.Test
import org.junit.runner.RunWith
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
 * HOME MODULES ON THE REAL [HomeView] (phase 1; docs/HOME_MODULES_DESIGN.md; the owner on test build 1550, 2026-12-01: "maybe to the
 * right and left of the combat bar we add a + button and a garbage can to drage modules up into if I dont want to use them"; the picks:
 * the top band's empty corners, "All except the map", Buffs in Party "Full line under my row", Buffs in a fight "Hidden, keep the
 * space", new modules "Off Home, added from +"). Pinned on the laid page: "+" and the trash in edit mode's band corners (clear of the
 * D-pad and the face buttons), the picker, a finger carrying the chat onto the trash (the map then the whole width) and "+" bringing it
 * back, the pad carrying the Buffs module onto the trash, the Buffs module in its three homes (the party line under your row, the
 * chat's top line, a column's foot) with the small map's aura rows gone meanwhile, a fight keeping the module's space with no icons, the
 * single screen dock laying no line. With MODULES_BUILD_SHOTS set (and HOME_LAYOUT_ART = an art root) the pictures.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeModulesShotsTest {
    private val out: File? = System.getenv("MODULES_BUILD_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val homes = ArrayList<HomeView>()

    @After fun down() {
        for (h in homes) runCatching { h.editCancel() }
        setField(PartyModel.live, "party", null); HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
    }

    private fun lay(v: View, w: Int = W, h: Int = H) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }
    private fun setField(o: Any, name: String, v: Any?) { o.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(o, v) }
    private fun field(o: Any, name: String): Any? = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o)

    private val castDoc = JSONObject("""{"type":"castbar","v":"cb6","n":8,"pick":8,"pp":[39,19],"e":[
        {"s":1,"id":13165,"i":136076,"c":0},{"s":2,"id":883,"i":132161,"c":1},{"s":3,"id":1978,"i":132204,"c":2},
        {"s":4,"id":3044,"i":132218,"c":3},{"s":5,"id":136,"i":132179,"c":4},{"s":6,"id":5384,"i":132293,"c":5},
        {"s":7,"id":781,"i":132294,"c":6},{"s":8,"id":19434,"i":135130,"c":7}]}""")
    private val PAD = JSONObject().put("v", "pad22").put("x", 0).put("y", 12).put("cw", 6).put("ch", 2).put("cols", 40).put("pw", 1920).put("ph", 1080)
        .put("rows", JSONObject().put("qpick", 3).put("qact", 4).put("pfocus", 9))
        .put("sizes", JSONObject().put("qpick", 40).put("qact", 40).put("pfocus", 31))
    private fun quests(objs: Int = 1): JSONObject {
        val o = JSONArray().put(JSONObject().put("t", "Wax Candles: 3/8").put("have", 3).put("need", 8))
        if (objs > 1) o.put(JSONObject().put("t", "Kobold Tunnelers slain: 2/6").put("have", 2).put("need", 6))
        if (objs > 2) o.put(JSONObject().put("t", "Gold Dust: 0/4").put("have", 0).put("need", 4))
        val focused = JSONObject().put("id", 60).put("title", "Kobold Candles").put("zone", "Elwynn Forest").put("lv", 7).put("slot", 1)
            .put("watch", 1).put("focus", true)
            .put("obj", o)
        return JSONObject().put("plv", 7).put("focus", 60).put("rwMode", "id").put("list", JSONArray().put(focused)).put("pad", PAD).put("cb", false)
    }
    private val chatLines = listOf("general" to "[General] Thornbrook: LF2M Deadmines", "guild" to "[Guild] Mirelle: grats on 12!",
        "say" to "Oswin says: anyone near Goldshire?", "loot" to "You receive loot: Broken Boar Tusk.",
        "whisper" to "Seraphine whispers: inv pls", "party" to "[Party] Brannoc: pulling next pack", "guild" to "[Guild] Aldric: gz on 20!",
        "say" to "Korvash says: on my way", "system" to "Quest accepted: Kobold Candles", "general" to "[Trade] Odwin: WTS Copper Bars")
    private val roster = listOf(
        """{"u":"player","i":0,"n":"Varrok","c":"HUNTER","role":"DAMAGER","pt":"MANA","lv":31,"dead":false,"off":false,"col":"ffaad372"}""",
        """{"u":"pet","i":5,"n":"Grimfang","role":"NONE","pt":"FOCUS","lv":31,"dead":false,"off":false,"ic":132266}""",
        """{"u":"party1","i":1,"n":"Brannoc","c":"WARRIOR","role":"TANK","pt":"RAGE","lv":31,"dead":false,"off":false,"col":"ffc69b6d"}""",
        """{"u":"party2","i":2,"n":"Seraphine","c":"PRIEST","role":"HEALER","pt":"MANA","lv":30,"dead":false,"off":false,"col":"ffffffff"}""")
    private fun partyDoc(group: Boolean): JSONObject {
        val m = JSONArray(); for (r in (if (group) roster else roster.take(2))) m.put(JSONObject(r))
        return JSONObject().put("type", "party").put("v", "m77").put("rs", 1)
            .put("p", JSONObject().put("on", false).put("box", 1).put("fight", false).put("grp", group).put("sel", "bound").put("m", m))
    }
    private val BUFFS = listOf(Triple("Aspect of the Hawk", 136076, null), Triple("Trueshot Aura", 132329, null),
        Triple("Power Word: Fortitude", 135987, 1700.0), Triple("Mark of the Wild", 136078, 1400.0), Triple("Well Fed", 136000, 800.0),
        Triple("Rapid Fire", 132208, 12.0), Triple("Elixir of Agility", 134873, 3000.0), Triple("Divine Spirit", 135898, 1600.0),
        Triple("Blessing of Might", 135908, 420.0))
    private fun auraDoc(fight: Boolean = false): JSONObject {
        if (fight) return JSONObject().put("type", "auras").put("v", "a9").put("b", JSONArray()).put("d", JSONArray()).put("e", JSONArray())
            .put("hide", true).put("combat", true).put("now", 100.0)
        val b = JSONArray()
        for ((k, a) in BUFFS.withIndex()) {
            val o = JSONObject().put("id", k + 1).put("n", a.first).put("i", a.second)
            a.third?.let { o.put("exp", 100.0 + it) }
            b.put(o)
        }
        val d = JSONArray().put(JSONObject().put("id", 90).put("n", "Weakened Soul").put("i", 135871).put("exp", 112.0).put("t", "Magic"))
            .put(JSONObject().put("id", 91).put("n", "Rend").put("i", 132155).put("exp", 109.0))
        return JSONObject().put("type", "auras").put("now", 100.0).put("e", JSONArray()).put("b", b).put("d", d)
    }

    private class Page(val home: HomeView, val strip: Strip)

    private fun art() { System.getenv("HOME_LAYOUT_ART")?.let { root ->
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) } }

    private fun page(layout: HomeLayout, group: Boolean = true, objs: Int = 1): Page {
        art()
        app.getSharedPreferences("home", 0).edit().clear().commit()
        HomeSettings.init(app); Settings.init(app); Tr.init(app)
        HomeLayoutStore.character(null)
        HomeLayoutStore.set(layout)
        CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null
        setField(PartyModel.live, "party", null)
        PartyModel.live.onParty(PartyModel.parseParty(partyDoc(group))!!, true, System.currentTimeMillis())
        val holder = FrameLayout(app)
        val map = MapView(app); val cast = CastView(app) { }; val chat = ChatView(app) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        val home = HomeView(app, map, cast, chat) { }
        homes += home
        home.forceLive = true
        home.borrow()
        home.onPadMap(PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m188","m":{"page":1,"sets":[],"dpad":{"on":true,"want":true,"ct":1,"cc":0,"gsw":1}}}"""))!!)
        lay(home)
        cast.roomBarOn = true
        cast.roomBar = HoldTalk.DEFAULT_DIRS
        cast.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", JSONArray()))))
        val bar = CastStripModel.parse(castDoc)!!
        CastStripModel.Live.set(bar); home.onCastBar(bar)
        val ab = JSONObject().put("hud", JSONObject().put("ok", true)).put("hudS", JSONObject().put("c", false).put("g", 5000.0))
        home.onFull(JSONObject().put("type", "full").put("map", JSONObject().put("zone", "Elwynn Forest").put("pvp", "contested"))
            .put("actionbar", ab), true)
        cast.update(ab)
        val q = quests(objs)
        QuestItem.Cd.onQuests(q, true); map.onQuests(q); home.onQuests(q, true)
        val lines = JSONArray()
        for ((i, l) in chatLines.withIndex()) lines.put(JSONObject().put("i", i + 1).put("ch", l.first).put("text", l.second))
        home.onChat(JSONObject().put("v", "chat40").put("s", 1).put("n", chatLines.size).put("lines", lines))
        home.onAuras(auraDoc(), true)
        home.partyChanged()
        home.tick()
        ShadowLooper.idleMainLooper()
        lay(home)
        HomeView::class.java.getDeclaredMethod("changed").apply { isAccessible = true }.invoke(home)
        settle()
        lay(home)
        val strip = Strip(app) { }
        strip.active = Room.HOME
        home.onEditChrome = { v ->
            strip.editRibbon = v?.let { ev -> { c: Canvas, w: Float, top: Float, g0: Float, g1: Float -> ev.drawRibbon(c, w, top, g0, g1) } }
            strip.editTick = v != null
            strip.editBar = v?.let { ev -> { c: Canvas, layer: Int -> ev.drawBar(c, layer) } }
            strip.editPose = v?.let { ev -> { r: Room, o: FloatArray -> ev.roomPose(r, o) } }
            strip.editApps = v?.apps()
        }
        home.roomBar = strip
        strip.showOrder(RoomBar.shown(HomeSettings.layout), 0L)
        return Page(home, strip)
    }

    /** the screen as the Thor shows it (Home over the room bar's strip); saved as [name] with MODULES_BUILD_SHOTS */
    private fun shot(p: Page, name: String) {
        val o = out ?: return
        val b = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        for (pass in 0..1) {
            setField(p.home, "clockText", "10:07 AM"); setField(p.home, "batteryPct", 85)
            lay(p.home)
            val c = Canvas(b); c.drawColor(Theme.ink)
            p.home.draw(c)
            p.strip.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(Strip.HEIGHT, View.MeasureSpec.EXACTLY))
            p.strip.layout(0, 0, W, Strip.HEIGHT)
            c.save(); c.translate(0f, H.toFloat()); p.strip.draw(c); c.restore()
            if (pass == 0) settle(10)
        }
        File(o, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    @Suppress("UNCHECKED_CAST")
    private fun boxes(home: HomeView): Map<String, RectF> = (field(home, "now") as Map<Any, RectF>).entries.associate { it.key.toString() to RectF(it.value) }
    @Suppress("UNCHECKED_CAST")
    private fun views(home: HomeView): Map<String, View> = (field(home, "views") as Map<Any, View>).entries.associate { it.key.toString() to it.value }
    private fun pv(home: HomeView) = views(home).getValue("PARTY") as PartyModuleView
    private fun mapRows(home: HomeView): Pair<RectF, RectF> { val a = views(home).getValue("AURAS"); return (field(a, "buffBox") as RectF) to (field(a, "debuffBox") as RectF) }
    private fun buffsLayout(d: HomeLayout.ModDock, z: HomeLayout.ModSize = if (d.own) HomeLayout.ModSize.M else HomeLayout.ModSize.S) =
        HomeLayout(cast = HomeLayout.CastDock.ACROSS).withMod(HomeLayout.ModId.BUFFS, HomeLayout.Mod(HomeLayout.ModId.BUFFS, d, z))
    private fun touch(home: HomeView, action: Int, x: Float, y: Float, down: Long) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
        home.editChrome.touch(e); e.recycle()
    }

    // ---------------------------------------------------------------- edit mode: "+" and the trash

    @Test fun plusAndTheTrashStandInTheBandsCorners() {
        val p = page(HomeLayout(cast = HomeLayout.CastDock.ACROSS))
        assertTrue(p.home.editOpen(EditStop.CHAT)); settle(40)
        val ev = p.home.editChrome
        val plus = ev.plusBox(); val trash = ev.trashBox()
        assertNotNull(plus); assertNotNull(trash)
        val stops = ev.stops()
        assertTrue(EditStop.PLUS in stops && EditStop.TRASH in stops)
        val band = boxes(p.home).getValue("BARS")
        val pad = stops.getValue(EditStop.PAD_PEN); val face = stops.getValue(EditStop.FACE_PEN)
        assertTrue("\"+\" left of the D-pad: $plus / $pad", plus!!.right <= pad.l + 0.5f && plus.left >= band.left)
        assertTrue("the trash right of the face buttons: $trash / $face", trash!!.left >= face.r - 0.5f && trash.right <= band.right + 0.5f)
        assertTrue("both on the band's height", plus.top >= band.top - 0.5f && trash.bottom <= band.bottom + 40f)
        shot(p, "01_edit_plus_trash")
        // the picker: A on "+"
        p.home.editAct { it.openPicker() }; settle(20)
        assertEquals(HomeEditModel.Sheet.ADD, p.home.editModel()?.sheet)
        // (HOME DOCKS, 2026-12-03: Buffs is on the map, so "+" does not list it)
        assertEquals(listOf(EditStop.PARTY, EditStop.CHAT, EditStop.QUEST, EditStop.CAST, EditStop.METER, EditStop.BAGS, EditStop.TRACKPAD),
            p.home.editModel()!!.picker.map { it.stop })
        shot(p, "02_picker")
    }

    @Test fun aFingerCarriesTheChatOntoTheTrashAndPlusBringsItBack() {
        val p = page(HomeLayout(cast = HomeLayout.CastDock.ACROSS))
        assertTrue(p.home.editOpen(EditStop.CHAT)); settle(40)
        val chat = boxes(p.home).getValue("CHAT")
        val trash = p.home.editChrome.trashBox()!!
        val t0 = SystemClock.uptimeMillis()
        touch(p.home, MotionEvent.ACTION_DOWN, chat.centerX(), chat.centerY(), t0); settle(2)
        val steps = 8
        for (i in 1..steps) {
            val x = chat.centerX() + (trash.centerX() - chat.centerX()) * i / steps
            val y = chat.centerY() + (trash.centerY() - chat.centerY()) * i / steps
            touch(p.home, MotionEvent.ACTION_MOVE, x, y, t0); settle(3)
        }
        assertTrue("over the trash: the bin opens", p.home.editModel()!!.overTrash)
        shot(p, "03_drag_chat_onto_trash")
        touch(p.home, MotionEvent.ACTION_UP, trash.centerX(), trash.centerY(), t0); settle(30)
        assertTrue(p.home.editModel()!!.draft.chatOff)
        assertEquals("the side it crossed on the way is put back", HomeLayout.Side.LEFT, p.home.editModel()!!.draft.chatSide)
        val b = boxes(p.home)
        assertNull("the chat off Home", b["CHAT"])
        assertEquals(View.GONE, views(p.home).getValue("CHAT").visibility)
        val map = b.getValue("MAP")
        assertTrue("the map the whole width: $map", map.left <= 8.5f && map.right >= W - 8.5f)
        shot(p, "04_chat_off_map_wide")
        // "+" brings it back (lifted), A drops it where it was
        p.home.editAct { it.openPicker() }; settle(10)
        p.home.editAct { m -> m.trayPick(m.picker.indexOfFirst { it.stop == EditStop.CHAT }); m.pick(EditStop.CHAT) }; settle(30)
        assertFalse(p.home.editModel()!!.draft.chatOff)
        assertEquals(EditStop.CHAT, p.home.editModel()!!.lifted)
        p.home.editAct { it.drop() }; settle(30)
        assertNotNull(boxes(p.home)["CHAT"])
    }

    @Test fun thePadCarriesTheBuffsModuleOntoTheTrash() {
        val p = page(buffsLayout(HomeLayout.ModDock.FOOT_MAP))
        assertTrue(p.home.editOpen(EditStop.BUFFS)); settle(40)
        assertNotNull(p.home.editChrome.widgetBoxes()[EditStop.BUFFS])
        p.home.editKey("PAD1"); settle(10)
        assertEquals(EditStop.BUFFS, p.home.editModel()!!.lifted)
        // Up its ladder: the chat's top line, the party line, then the trash
        p.home.editKey("PADDUP"); settle(20)
        assertEquals(HomeLayout.ModDock.IN_CHAT, p.home.editModel()!!.draft.mod(HomeLayout.ModId.BUFFS)?.dock)
        p.home.editKey("PADDUP"); settle(20)
        assertEquals(HomeLayout.ModDock.IN_PARTY, p.home.editModel()!!.draft.mod(HomeLayout.ModId.BUFFS)?.dock)
        p.home.editKey("PADDUP"); settle(20)
        assertTrue(p.home.editModel()!!.overTrash)
        shot(p, "05_pad_buffs_over_trash")
        p.home.editKey("PAD1"); settle(30)
        assertNull(p.home.editModel()!!.draft.mod(HomeLayout.ModId.BUFFS))
        assertNull(boxes(p.home)["BUFFS"])
        assertEquals("no line in the list either", 0f, pv(p.home).buffLine)
    }

    // ---------------------------------------------------------------- the Buffs module's three homes

    @Test fun buffsInThePartyListAreALineUnderYourRow() {
        val p = page(buffsLayout(HomeLayout.ModDock.IN_PARTY))
        val v = pv(p.home)
        assertEquals(PartyLayout.LINE, v.buffLine)
        val m = v.module()
        val line = m.buffs!!
        assertTrue("under your row", line.t >= m.cells[0].b && line.b <= m.cells[2].t)
        assertTrue("the small map draws no aura row meanwhile", p.home.buffsElsewhere())
        val (b, d) = mapRows(p.home)
        assertTrue(b.isEmpty && d.isEmpty)
        shot(p, "06_buffs_in_party")
        // solo: your row and the line
        val solo = page(buffsLayout(HomeLayout.ModDock.IN_PARTY), group = false)
        assertNotNull(pv(solo.home).module().buffs)
        shot(solo, "07_buffs_in_party_solo")
        // single screen mode's dock: no line (the modules stay off the top screen for now)
        v.dockGround = true
        assertNull(v.module().buffs)
        v.dockGround = false
    }

    @Test fun buffsAcrossTheChatsTop() {
        val p = page(buffsLayout(HomeLayout.ModDock.IN_CHAT))
        val b = boxes(p.home)
        val bx = b.getValue("BUFFS"); val chat = b.getValue("CHAT")
        assertEquals(HomeModules.CHAT_LINE, bx.height(), 0.5f)
        assertEquals(bx.bottom + UiKit.MODULE_GAP, chat.top, 0.5f)
        assertEquals(View.VISIBLE, views(p.home).getValue("BUFFS").visibility)
        assertTrue(mapRows(p.home).first.isEmpty)
        shot(p, "08_buffs_in_chat")
    }

    @Test fun buffsAsTheirOwnModuleKeepTheirSpaceInAFight() {
        val p = page(buffsLayout(HomeLayout.ModDock.FOOT_MAP, HomeLayout.ModSize.M))
        val bx = boxes(p.home).getValue("BUFFS"); val map = boxes(p.home).getValue("MAP")
        assertEquals(HomeModules.buffsH(HomeLayout.ModSize.M), bx.height(), 0.5f)
        assertEquals(map.left, bx.left, 0.5f); assertEquals(bx.top - UiKit.MODULE_GAP, map.bottom, 0.5f)
        shot(p, "09_buffs_own_module_M")
        // a fight: the add-on's hide - no icons, the module's space kept (the owner's pick "Hidden, keep the space")
        p.home.onAuras(auraDoc(fight = true), true); settle(10)
        assertEquals(bx, boxes(p.home).getValue("BUFFS"))
        shot(p, "10_buffs_own_module_in_a_fight")
        // its sizes: S one line, L three
        for (z in listOf(HomeLayout.ModSize.S, HomeLayout.ModSize.L)) {
            val q = page(buffsLayout(HomeLayout.ModDock.FOOT_MAP, z).copy(card = HomeLayout.CardDock.ABOVE_CHAT))
            assertEquals(HomeModules.buffsH(z), boxes(q.home).getValue("BUFFS").height(), 0.5f)
            shot(q, "11_buffs_own_module_$z")
        }
    }

    @Test fun theDamageMeterAddedFromPlus() {
        val p = page(HomeLayout(cast = HomeLayout.CastDock.ACROSS))
        assertTrue(p.home.editOpen(EditStop.CHAT)); settle(40)
        p.home.editAct { it.openPicker() }; settle(10)
        p.home.editAct { m -> m.trayPick(m.picker.indexOfFirst { it.stop == EditStop.METER }); m.pick(EditStop.METER) }; settle(30)
        assertEquals(EditStop.METER, p.home.editModel()!!.lifted)
        assertNotNull("Edit Home's stand-in line", boxes(p.home)["METER"])
        shot(p, "12_meter_added_lifted")
        p.home.editAct { it.drop() }; p.home.editAct { it.done() }; settle(30)
        assertEquals(HomeLayout.Mod(HomeLayout.ModId.METER, HomeLayout.ModDock.FOOT_CHAT, HomeLayout.ModSize.M), HomeSettings.layout.mod(HomeLayout.ModId.METER))
    }

    // ---------------------------------------------------------------- HOME DOCKS (the user, 2026-12-03)

    /** "I want it to be movable out of the map card, similar to the quest tracker" ("Yes, one Buffs piece"): the map's rows are the Buffs
     *  stop in Edit Home; a finger carries them out to the chat's foot (the map then draws no row) and back onto the map */
    @Test fun buffsAreGrabbedOnTheMapAndDraggedOut() {
        val p = page(HomeLayout(cast = HomeLayout.CastDock.ACROSS))
        assertTrue(p.home.editOpen(EditStop.BUFFS)); settle(40)
        val map = boxes(p.home).getValue("MAP")
        val bx = p.home.editChrome.widgetBoxes()[EditStop.BUFFS]
        assertNotNull("the map's rows are a stop", bx)
        assertTrue("on the map card: $bx / $map", map.contains(bx!!.centerX(), bx.centerY()))
        assertFalse(p.home.buffsElsewhere())
        shot(p, "13_buffs_on_map_edit")
        val chat = boxes(p.home).getValue("CHAT")
        val t0 = SystemClock.uptimeMillis()
        touch(p.home, MotionEvent.ACTION_DOWN, bx.centerX(), bx.centerY(), t0); settle(2)
        val tx = chat.centerX(); val ty = chat.bottom - 60f
        for (i in 1..8) { touch(p.home, MotionEvent.ACTION_MOVE, bx.centerX() + (tx - bx.centerX()) * i / 8, bx.centerY() + (ty - bx.centerY()) * i / 8, t0); settle(3) }
        settle(10)
        shot(p, "14_buffs_dragging_out")
        touch(p.home, MotionEvent.ACTION_UP, tx, ty, t0); settle(30)
        assertEquals(HomeLayout.ModDock.FOOT_CHAT, p.home.editModel()!!.draft.buffsDock)
        assertNotNull(boxes(p.home)["BUFFS"])
        assertTrue("the map draws no row now", p.home.buffsElsewhere())
        shot(p, "15_buffs_dragged_out_chat_foot")
        // the pad takes it back: A, Down the ladder to the map
        p.home.editKey("PAD1"); settle(5); p.home.editKey("PADDDOWN"); settle(20); p.home.editKey("PAD1"); settle(30)
        assertEquals(HomeLayout.ModDock.ON_MAP, p.home.editModel()!!.draft.buffsDock)
        assertNull(boxes(p.home)["BUFFS"])
        // the trash: off Home, the map with no rows, "+" lists it
        p.home.editAct { it.remove(EditStop.BUFFS) }; settle(30)
        assertTrue(p.home.buffsElsewhere())
        assertTrue(p.home.editModel()!!.picker.any { it.stop == EditStop.BUFFS })
        shot(p, "16_buffs_in_trash")
    }

    /** "I also want the quest tracker to have more flexibility to be able to move anywhere in the home widgets": the card at a column's
     *  foot, above the map, inside the party column, and S / L */
    @Test fun theQuestCardsNewPlacesAndSizes() {
        fun card(p: Page) = boxes(p.home).getValue("QUESTS")
        val foot = page(HomeLayout(card = HomeLayout.CardDock.FOOT_CHAT), objs = 3)
        val c = boxes(foot.home).getValue("CHAT")
        assertEquals(c.bottom + UiKit.MODULE_GAP, card(foot).top, 0.5f)
        shot(foot, "17_card_chat_foot")
        val fm = page(HomeLayout(card = HomeLayout.CardDock.FOOT_MAP), objs = 3)
        assertEquals(boxes(fm.home).getValue("MAP").bottom + UiKit.MODULE_GAP, card(fm).top, 0.5f)
        shot(fm, "18_card_map_foot")
        val above = page(HomeLayout(card = HomeLayout.CardDock.ABOVE_MAP), objs = 3)
        assertEquals(card(above).bottom + UiKit.MODULE_GAP, boxes(above.home).getValue("MAP").top, 0.5f)
        shot(above, "19_card_above_map")
        // inside the party column: under the list at the chat's top, over the list at the map's top
        val under = page(HomeLayout(card = HomeLayout.CardDock.UNDER_PARTY, party = HomeLayout.PartyDock.ABOVE_CHAT), objs = 3)
        assertTrue(card(under).top >= boxes(under.home).getValue("PARTY").bottom)
        shot(under, "20_card_under_party")
        val over = page(HomeLayout(card = HomeLayout.CardDock.ABOVE_PARTY, party = HomeLayout.PartyDock.ABOVE_MAP), objs = 3)
        assertTrue(card(over).bottom <= boxes(over.home).getValue("PARTY").top)
        shot(over, "21_card_over_party_map")
        // ONE S / M / L SETTING (the user's pick 2026-12-03): S = the name and its next step, M = every objective, L = every objective in
        // a bigger type (the old fold says one line here: a chosen size is never its business)
        HomeSettings.questSize = QuestCardSize.LINE
        val changed = HomeView::class.java.getDeclaredMethod("changed").apply { isAccessible = true }
        val h = HomeLayout.ModSize.values().associateWith { z ->
            val q = page(HomeLayout(card = HomeLayout.CardDock.FOOT_CHAT, cardSize = z), objs = 3)
            HomeSettings.questSize = QuestCardSize.LINE; changed.invoke(q.home)
            settle(30)
            shot(q, "22_card_size_$z")
            card(q).height()
        }
        assertTrue("S < M: every objective at M ($h)", h.getValue(HomeLayout.ModSize.M) > h.getValue(HomeLayout.ModSize.S) + 50f)
        assertTrue("M < L: the bigger type ($h)", h.getValue(HomeLayout.ModSize.L) > h.getValue(HomeLayout.ModSize.M) + 20f)
        // an old record (no size chosen) reads the old fold: one line = S, full = M
        for ((fold, z) in listOf(QuestCardSize.LINE to HomeLayout.ModSize.S, QuestCardSize.FULL to HomeLayout.ModSize.M)) {
            val q = page(HomeLayout(card = HomeLayout.CardDock.FOOT_CHAT), objs = 3)
            HomeSettings.questSize = fold; changed.invoke(q.home)
            settle(30)
            assertEquals("old fold $fold reads as $z", h.getValue(z), card(q).height(), 0.5f)
        }
        HomeSettings.questSize = QuestCardSize.FULL
    }

    /** the pad walks the card to a new place and the drop well shows where (Edit Home) */
    /** the Bottom screen Settings card's Focused quest picture follows the card's place (the coordinator's Q7, 2026-12-03): the top or
     *  the foot of the chat or the map */
    @Test fun theSettingsPictureShowsTheCardsPlace() {
        art()
        app.getSharedPreferences("home", 0).edit().clear().commit()
        HomeSettings.init(app); Settings.init(app); Tr.init(app)
        HomeLayoutStore.character(null)
        val look = BottomPictures.Look(BottomTiles.Env(null, null))
        val r = RectF(0f, 0f, 432f, 216f)
        val pics = listOf(HomeLayout.CardDock.ON_MAP, HomeLayout.CardDock.FOOT_MAP, HomeLayout.CardDock.ABOVE_CHAT, HomeLayout.CardDock.FOOT_CHAT)
            .associateWith { d ->
                HomeLayoutStore.set(HomeLayout(card = d))
                val b = Bitmap.createBitmap(432, 216, Bitmap.Config.ARGB_8888)
                val c = Canvas(b); c.drawColor(Theme.ink)
                BottomPictures.draw(c, app, BottomTiles.QUEST, r, look, null, 0)
                out?.let { o -> File(o, "24_settings_picture_${d.name.lowercase()}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                b
            }
        val shown = pics.values.toList()
        for (i in shown.indices) for (j in i + 1 until shown.size) assertFalse("pictures $i and $j differ", shown[i].sameAs(shown[j]))
        HomeLayoutStore.set(HomeLayout())
    }

    @Test fun thePadCarriesTheCardToTheMapsFoot() {
        val p = page(HomeLayout(cast = HomeLayout.CastDock.ACROSS))
        assertTrue(p.home.editOpen(EditStop.QUEST)); settle(40)
        p.home.editKey("PAD1"); settle(5)
        p.home.editKey("PADDDOWN"); settle(20)
        assertEquals(HomeLayout.CardDock.FOOT_MAP, p.home.editModel()!!.draft.card)
        shot(p, "23_pad_card_map_foot_lifted")
        p.home.editKey("PAD1"); settle(30)
        assertEquals(boxes(p.home).getValue("MAP").bottom + UiKit.MODULE_GAP, boxes(p.home).getValue("QUESTS").top, 0.5f)
    }
}

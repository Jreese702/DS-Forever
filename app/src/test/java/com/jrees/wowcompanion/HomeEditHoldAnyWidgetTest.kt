package com.jrees.wowcompanion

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
import org.junit.Assert.assertNotEquals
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
import java.time.Duration

/**
 * HOLD TO EDIT HOME ON ANY WIDGET (the user, 2026-12-06: "What about the long hold for moving any widget?"; 2026-11-20: "long holding on
 * the map or chat"; later the same day: "the only widet that cant hold to edit would be the party mode and I think thats fine"), on the
 * real [HomeView]: a finger held [HomeEditModel.HOLD_MS] on the quest card, the tap-to-cast bar (an empty slot's + or its frame), the
 * Buffs piece (its own module, the map card's rows, its line in the party list), the damage meter, the party list out of Party mode,
 * the chat and the map (its zone band too) opens Edit Home with THAT widget lifted; the top bar's plate opens it on the D-pad's pencil
 * (the band never moves). A short tap keeps each widget's own tap; a set slot's hold still lifts the slot; a member plate's hold and
 * the whole list in Party mode keep their own; nothing is armed in a fight.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeEditHoldAnyWidgetTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val homes = ArrayList<HomeView>()

    @After fun down() {
        for (h in homes) runCatching { h.editCancel() }
        HomeView::class.java.getDeclaredField("liveDraft").apply { isAccessible = true }.set(null, null)
        setField(PartyModel.live, "party", null); HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
        CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null
    }

    private fun lay(v: View, w: Int = W, h: Int = H) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }
    private fun setField(o: Any, name: String, v: Any?) { o.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(o, v) }
    private fun field(o: Any, name: String): Any? = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o)

    // 1 Lightning Bolt, 2 Healing Wave, 3 -, 4 a potion stack, 5 -, 6 Lightning Shield, 7 -, 8 - (an add-on that takes edits: the +)
    private val castDoc = JSONObject("""{"type":"castbar","v":"cb19","n":8,"any":1,"mac":1,"pick":8,"pp":[39,19],"fl":1,"e":[
        {"s":1,"id":403,"i":136048,"c":0},{"s":2,"id":331,"i":136052,"c":1},
        {"s":4,"k":"item","id":118,"n":"Minor Healing Potion","i":134829,"ct":7,"cons":1,"c":3},{"s":6,"id":324,"i":136051,"c":5}]}""")
    private val PAD = JSONObject().put("v", "pad22").put("x", 0).put("y", 12).put("cw", 6).put("ch", 2).put("cols", 40).put("pw", 1920).put("ph", 1080)
        .put("rows", JSONObject().put("qpick", 3).put("qact", 4).put("pfocus", 9))
        .put("sizes", JSONObject().put("qpick", 40).put("qact", 40).put("pfocus", 31))
    private fun quests(fight: Boolean): JSONObject {
        val o = JSONArray().put(JSONObject().put("t", "Wax Candles: 3/8").put("have", 3).put("need", 8))
            .put(JSONObject().put("t", "Kobold Tunnelers slain: 2/6").put("have", 2).put("need", 6))
        val focused = JSONObject().put("id", 60).put("title", "Kobold Candles").put("zone", "Elwynn Forest").put("lv", 7).put("slot", 1)
            .put("watch", 1).put("focus", true).put("obj", o)
        return JSONObject().put("plv", 7).put("focus", 60).put("rwMode", "id").put("list", JSONArray().put(focused)).put("pad", PAD).put("cb", fight)
    }
    private val chatLines = listOf("general" to "[General] Thornbrook: LF2M Deadmines", "guild" to "[Guild] Mirelle: grats on 12!",
        "say" to "Oswin says: anyone near Goldshire?", "loot" to "You receive loot: Broken Boar Tusk.",
        "whisper" to "Seraphine whispers: inv pls", "party" to "[Party] Brannoc: pulling next pack")
    private val roster = listOf(
        """{"u":"player","i":0,"n":"Korvash","c":"SHAMAN","role":"HEALER","pt":"MANA","lv":20,"dead":false,"off":false,"col":"ff0070dd"}""",
        """{"u":"party1","i":1,"n":"Brannoc","c":"WARRIOR","role":"TANK","pt":"RAGE","lv":21,"dead":false,"off":false,"col":"ffc69b6d"}""",
        """{"u":"party2","i":2,"n":"Seraphine","c":"MAGE","role":"DAMAGER","pt":"MANA","lv":20,"dead":false,"off":false,"col":"ff3fc7eb"}""")
    private fun partyDoc(on: Boolean): JSONObject {
        val m = JSONArray(); for (r in roster) m.put(JSONObject(r))
        return JSONObject().put("type", "party").put("v", "m77").put("rs", 1)
            .put("p", JSONObject().put("on", on).put("box", 1).put("fight", false).put("grp", true).put("sel", "bound").put("m", m))
    }
    private fun auraDoc(): JSONObject {
        val b = JSONArray()
        for ((k, a) in listOf("Lightning Shield" to 136051, "Power Word: Fortitude" to 135987, "Mark of the Wild" to 136078).withIndex())
            b.put(JSONObject().put("id", k + 1).put("n", a.first).put("i", a.second).put("exp", 1900.0))
        val d = JSONArray().put(JSONObject().put("id", 90).put("n", "Weakened Soul").put("i", 135871).put("exp", 112.0).put("t", "Magic"))
        return JSONObject().put("type", "auras").put("now", 100.0).put("e", JSONArray()).put("b", b).put("d", d)
    }
    private val meterDoc = JSONObject("""{"dur":42,"g":[{"c":"WARRIOR","d":714,"n":"Grimtusk","r":1,"s":54,"t":30000},""" +
        """{"c":"SHAMAN","d":310,"me":true,"n":"Korvash","r":2,"s":27,"t":15000}],"h":[{"c":"PRIEST","d":524,"n":"Mender","r":1,"s":94,"t":22000}],""" +
        """"me":{"d":310,"hd":38,"ht":1500,"n":5,"r":2,"t":15000},"st":"done","type":"dmeter","v":"d5"}""")

    private class Page(val home: HomeView, val rooms: ArrayList<Room>, val adds: ArrayList<Int>, val tags: ArrayList<Boolean>)

    private fun page(layout: HomeLayout, fight: Boolean = false, partyOn: Boolean = false): Page {
        app.getSharedPreferences("home", 0).edit().clear().commit()
        HomeSettings.init(app); Settings.init(app); Tr.init(app)
        HomeLayoutStore.character(null)
        HomeLayoutStore.set(layout)
        CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null
        CastStripModel.States.put(emptyMap())
        setField(PartyModel.live, "party", null)
        PartyModel.live.onParty(PartyModel.parseParty(partyDoc(partyOn))!!, true, System.currentTimeMillis())
        val holder = FrameLayout(app)
        val map = MapView(app); val cast = CastView(app) { }; val chat = ChatView(app) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        val rooms = ArrayList<Room>(); val adds = ArrayList<Int>(); val tags = ArrayList<Boolean>()
        val home = HomeView(app, map, cast, chat) { r -> rooms += r }
        home.pageZoomOn = false
        home.onCastAdd = { adds += it }
        home.onPartyTag = { tags += it }
        homes += home
        home.forceLive = true
        home.borrow()
        lay(home)
        cast.roomBarOn = true
        cast.roomBar = HoldTalk.DEFAULT_DIRS
        cast.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", JSONArray()))))
        val bar = CastStripModel.parse(castDoc)!!
        CastStripModel.Live.set(bar); home.onCastBar(bar)
        val ab = JSONObject().put("hud", JSONObject().put("ok", true).put("hudS", JSONObject().put("c", fight)))
        home.onFull(JSONObject().put("type", "full").put("map", JSONObject().put("zone", "Elwynn Forest").put("pvp", "contested"))
            .put("actionbar", ab), true)
        val q = quests(fight)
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
        home.onDamageMeter(meterDoc, true); settle(); lay(home)
        // one frame drawn: the map card's rows lay their boxes in the pane's paint
        val bm = android.graphics.Bitmap.createBitmap(W, H, android.graphics.Bitmap.Config.ARGB_8888)
        home.draw(android.graphics.Canvas(bm)); bm.recycle(); settle(2)
        return Page(home, rooms, adds, tags)
    }

    @Suppress("UNCHECKED_CAST")
    private fun boxes(home: HomeView): Map<String, RectF> = (field(home, "now") as Map<Any, RectF>).entries.associate { it.key.toString() to RectF(it.value) }
    @Suppress("UNCHECKED_CAST")
    private fun views(home: HomeView): Map<String, View> = (field(home, "views") as Map<Any, View>).entries.associate { it.key.toString() to it.value }
    private fun holdAt(home: HomeView, x: Float, y: Float): EditStop? =
        HomeView::class.java.getDeclaredMethod("holdBodyAt", Float::class.java, Float::class.java).apply { isAccessible = true }.invoke(home, x, y) as EditStop?

    private var t0 = 0L
    private fun touch(p: Page, action: Int, x: Float, y: Float) {
        val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), action, x, y, 0)
        p.home.dispatchTouchEvent(e); e.recycle()
    }
    /** a finger held at ([x], [y]) past the hold; returns what was lifted at the fire (before the release) */
    private fun hold(p: Page, x: Float, y: Float): EditStop? {
        t0 = SystemClock.uptimeMillis()
        touch(p, MotionEvent.ACTION_DOWN, x, y)
        settle(18)                                                         // ~290 ms: not yet
        assertFalse("no edit mode before 450 ms", p.home.editing)
        settle(14)                                                         // past 450 ms
        val lifted = p.home.editModel()?.lifted
        touch(p, MotionEvent.ACTION_UP, x, y)
        settle()
        return lifted
    }
    private fun tap(p: Page, x: Float, y: Float) {
        t0 = SystemClock.uptimeMillis()
        touch(p, MotionEvent.ACTION_DOWN, x, y); settle(5); touch(p, MotionEvent.ACTION_UP, x, y); settle()
    }
    private fun assertHoldLifts(p: Page, s: EditStop, x: Float, y: Float) {
        assertEquals("the hold's widget at ($x, $y)", s, holdAt(p.home, x, y))
        val lifted = hold(p, x, y)
        assertTrue("$s: the hold opened Edit Home", p.home.editing)
        assertEquals("$s: lifted at the fire", s, lifted)
        assertEquals("$s: the cursor on it", s, p.home.editModel()?.cursor)
        assertTrue("no room opened", p.rooms.isEmpty())
        p.home.editCancel(); settle()
        assertFalse(p.home.editing)
    }

    private fun strip(p: Page) = views(p.home).getValue("STRIP") as CastStripView
    /** slot [i]'s centre in Home's px */
    private fun slotAt(p: Page, i: Int): Pair<Float, Float> {
        val v = strip(p); val r = v.slotRect(i)
        return (v.left + v.translationX + r.centerX()) to (v.top + v.translationY + r.centerY())
    }
    private fun pv(p: Page) = views(p.home).getValue("PARTY") as PartyModuleView
    private fun inParty(p: Page, b: PartyLayout.Box): Pair<Float, Float> {
        val v = pv(p)
        return (v.left + v.translationX + (b.l + b.r) / 2f) to (v.top + v.translationY + (b.t + b.b) / 2f)
    }

    private val all = HomeLayout(cast = HomeLayout.CastDock.ACROSS)
        .withMod(HomeLayout.ModId.METER, HomeLayout.Mod(HomeLayout.ModId.METER, HomeLayout.ModDock.FOOT_CHAT))
        .withMod(HomeLayout.ModId.BUFFS, HomeLayout.Mod(HomeLayout.ModId.BUFFS, HomeLayout.ModDock.FOOT_MAP))

    // ---------------------------------------------------------------- a hold on each widget lifts it

    @Test fun aHoldOnEachWidgetOpensEditHomeWithItLifted() {
        val p = page(all)
        val b = boxes(p.home)
        for (k in listOf("QUESTS", "STRIP", "BUFFS", "METER", "PARTY", "CHAT", "MAP", "BARS")) assertNotNull("$k laid: ${b.keys}", b[k])
        b.getValue("QUESTS").let { assertHoldLifts(p, EditStop.QUEST, it.centerX(), it.centerY()) }
        slotAt(p, 2).let { (x, y) -> assertHoldLifts(p, EditStop.CAST, x, y) }                           // an empty slot's +
        b.getValue("STRIP").let { assertHoldLifts(p, EditStop.CAST, it.left + 2f, it.centerY()) }        // the bar's frame
        b.getValue("BUFFS").let { assertHoldLifts(p, EditStop.BUFFS, it.centerX(), it.centerY()) }
        b.getValue("METER").let { assertHoldLifts(p, EditStop.METER, it.centerX(), it.centerY()) }
        inParty(p, pv(p).module().tag).let { (x, y) -> assertHoldLifts(p, EditStop.PARTY, x, y) }       // the list's tab
        b.getValue("CHAT").let { assertHoldLifts(p, EditStop.CHAT, it.centerX(), it.centerY()) }
        b.getValue("MAP").let { assertHoldLifts(p, EditStop.MAP, it.centerX(), it.bottom - 60f) }
        b.getValue("MAP").let { assertHoldLifts(p, EditStop.MAP, it.left + 40f, it.top + HomeView.ZONE_BAND_BOTTOM / 2f) }   // its zone band
    }

    @Test fun theMapCardsBuffRowsAreTheBuffsPiece() {
        val p = page(HomeLayout(cast = HomeLayout.CastDock.ACROSS))
        val a = views(p.home).getValue("AURAS")
        val rows = field(a, "buffBox") as RectF
        assertFalse("the map shows its buff row", rows.isEmpty)
        assertHoldLifts(p, EditStop.BUFFS, a.left + rows.centerX(), a.top + rows.centerY())
    }

    @Test fun theBuffsLineInThePartyListIsTheBuffsPiece() {
        val p = page(HomeLayout(cast = HomeLayout.CastDock.ACROSS)
            .withMod(HomeLayout.ModId.BUFFS, HomeLayout.Mod(HomeLayout.ModId.BUFFS, HomeLayout.ModDock.IN_PARTY, HomeLayout.ModSize.S)))
        val line = pv(p).module().buffs
        assertNotNull(line)
        inParty(p, line!!).let { (x, y) -> assertHoldLifts(p, EditStop.BUFFS, x, y) }
    }

    @Test fun theTopBarsPlateOpensOnTheDpadsPencil() {
        val p = page(all)
        val band = boxes(p.home).getValue("BARS")
        var at: Pair<Float, Float>? = null; var button: Pair<Float, Float>? = null
        var y = band.top + 6f
        while (y < band.bottom && (at == null || button == null)) {
            var x = band.left + 6f
            while (x < band.right) {
                val s = holdAt(p.home, x, y)
                if (s == EditStop.PAD_PEN && at == null) at = x to y
                if (s == null && button == null && !boxes(p.home).filterKeys { it != "BARS" }.values.any { it.contains(x, y) }) button = x to y
                x += 12f
            }
            y += 12f
        }
        assertNotNull("the plate has room off its buttons", at)
        hold(p, at!!.first, at.second)
        assertTrue(p.home.editing)
        assertEquals("the band never moves: its D-pad's pencil, nothing lifted", EditStop.PAD_PEN, p.home.editModel()?.cursor)
        assertNull(p.home.editModel()?.lifted)
        p.home.editCancel(); settle()
        // a band button keeps its touch-cast: never Home's hold
        assertNotNull("a band button found", button)
        hold(p, button!!.first, button.second)
        assertFalse(p.home.editing)
    }

    // ---------------------------------------------------------------- a short tap keeps each widget's tap

    @Test fun aShortTapKeepsEachWidgetsOwnTap() {
        val p = page(all)
        val b = boxes(p.home)
        // the quest card: its look cycles
        val rec0 = HomeSettings.layout
        b.getValue("QUESTS").let { tap(p, it.centerX(), it.centerY()) }
        assertFalse(p.home.editing)
        assertNotEquals("the card's tap cycled its look", rec0, HomeSettings.layout)
        // an empty slot (cb21: blank): the first tap shows its +, the second opens the chooser on that slot
        slotAt(p, 2).let { (x, y) -> tap(p, x, y) }
        assertEquals("the first tap only shows the +", emptyList<Int>(), p.adds)
        slotAt(p, 2).let { (x, y) -> tap(p, x, y) }
        assertEquals(listOf(2), p.adds)
        // the Buffs module: its list opens
        b.getValue("BUFFS").let { tap(p, it.centerX(), it.centerY()) }
        assertNotNull("the aura list opened", field(views(p.home).getValue("AURAS"), "open"))
        p.home.editOpen(EditStop.CHAT); p.home.editCancel(); settle()           // (closes the list)
        // the meter: its page steps
        val page0 = (field(p.home, "meter") as DamageMeterLive).page; val min0 = HomeSettings.meterMin
        boxes(p.home).getValue("METER").let { tap(p, it.centerX(), it.centerY()) }
        assertTrue("the meter's tap", (field(p.home, "meter") as DamageMeterLive).page != page0 || HomeSettings.meterMin != min0)
        // the party list's tab: Party mode's switch
        inParty(p, pv(p).module().tag).let { (x, y) -> tap(p, x, y) }
        assertEquals(1, p.tags.size)
        // the chat: the Chat room
        boxes(p.home).getValue("CHAT").let { tap(p, it.centerX(), it.centerY()) }
        assertEquals(listOf(Room.CHAT), p.rooms)
        assertFalse(p.home.editing)
    }

    // ---------------------------------------------------------------- the widgets' own holds

    @Test fun aSetSlotsHoldStillMovesTheSlot() {
        val p = page(all)
        val (x, y) = slotAt(p, 0)
        assertNull("a set slot's hold is the bar's", holdAt(p.home, x, y))
        t0 = SystemClock.uptimeMillis()
        touch(p, MotionEvent.ACTION_DOWN, x, y)
        settle(36)                                                         // past the bar's 500 ms
        assertFalse(p.home.editing)
        assertEquals("slot 1 lifted by the bar", 0, strip(p).liftedSlot)
        touch(p, MotionEvent.ACTION_CANCEL, x, y); settle()
    }

    @Test fun aMemberPlatesHoldKeepsItsWheel() {
        val p = page(all)
        val (x, y) = inParty(p, pv(p).module().cells[1])
        assertNull(holdAt(p.home, x, y))
        t0 = SystemClock.uptimeMillis()
        touch(p, MotionEvent.ACTION_DOWN, x, y); settle(20)
        assertTrue("the plate's own hold fills", pv(p).fillAt() > 0f)
        settle(14)
        assertFalse(p.home.editing)
        touch(p, MotionEvent.ACTION_UP, x, y); settle()
    }

    @Test fun inPartyModeTheListKeepsItsOwnHolds() {
        val p = page(all, partyOn = true)
        val m = pv(p).module()
        for (bx in listOf(m.tag, m.cells[0], m.well)) inParty(p, bx).let { (x, y) ->
            assertNull("Party mode: never Home's hold", holdAt(p.home, x, y))
            hold(p, x, y)
            assertFalse(p.home.editing)
        }
        // the other widgets still do
        boxes(p.home).getValue("CHAT").let { assertHoldLifts(p, EditStop.CHAT, it.centerX(), it.centerY()) }
    }

    // ---------------------------------------------------------------- refused in a fight

    @Test fun nothingIsArmedInAFight() {
        val p = page(all, fight = true)
        assertTrue(p.home.fightShown())
        val b = boxes(p.home)
        for ((k, r) in b) {
            if (k == "FIGHT_CAST" || k == "CHAT_FULL") continue
            assertNull("$k: never armed in a fight", holdAt(p.home, r.centerX(), r.centerY()))
            hold(p, r.centerX(), r.centerY())
            assertFalse("$k: no Edit Home in a fight", p.home.editing)
            assertNull(field(p.home, "holdStop"))
        }
    }

    /** a fight that starts during the hold: refused at the fire (the red edge on the held widget), the gesture swallowed */
    @Test fun aFightStartingMidHoldRefuses() {
        val p = page(all)
        val q = boxes(p.home).getValue("METER")
        t0 = SystemClock.uptimeMillis()
        touch(p, MotionEvent.ACTION_DOWN, q.centerX(), q.centerY()); settle(10)
        assertEquals(EditStop.METER, field(p.home, "holdStop"))
        p.home.onFull(JSONObject().put("type", "full").put("map", JSONObject().put("zone", "Elwynn Forest"))
            .put("actionbar", JSONObject().put("hud", JSONObject().put("ok", true).put("hudS", JSONObject().put("c", true)))), true)
        p.home.onQuests(quests(true), true)
        assertTrue("the fight shows", p.home.fightShown())
        settle(20)
        assertFalse(p.home.editing)
        @Suppress("UNCHECKED_CAST")
        assertEquals(EditStop.METER, (field(p.home, "editFlash") as Pair<EditStop, Long>?)?.first)
        touch(p, MotionEvent.ACTION_UP, q.centerX(), q.centerY()); settle()
    }
}

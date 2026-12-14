package com.jrees.wowcompanion

import android.widget.FrameLayout
import android.view.View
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/**
 * THE CUSTOM PIN AND POLESTAR, AND THE PARTY IN THE MAP MODULE'S LIST (the user, 2026-12-12: "My custom pin isnt following polestar
 * pathing. Also can we add party members to my list of things below myself in my map module. I want to be able to select them as a
 * custom pin"):
 *   - the focused custom pin is Polestar's goal (MapView.polestarGoal), ahead of the focused quest; unfocused, the quest's again
 *   - a goal far from the one sent drops the old route at once (PolestarNav.FAR), a goal that crept on keeps it
 *   - the party's rows under the portrait (MapList.Item.Member), none in a raid; A puts the pin on a member, it follows them
 *     (CustomPin.shouldFollow: 20 yd, 8 s), A again clears it
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PartyPinTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    // Elwynn Forest's world rect (continent 0): top, bottom, left, right (CustomPinShotsTest's)
    private val T = -7939.583; private val B = -10254.166; private val L = 1535.4166; private val R = -1935.4166
    private fun wx(y: Double) = T - y * (T - B)
    private fun wy(x: Double) = L - x * (L - R)
    private val PX = 0.42; private val PY = 0.62

    // ---------------------------------------------------------------- pure

    @Test fun theListPutsThePartyUnderThePortrait() {
        val items = MapList.items(true, listOf(7, 33), emptyList(), pin = true, members = listOf("Anna", "Bert", "Anna")) { false }
        val keys = items.map { it.key }
        assertEquals(MapList.ME, keys[0])
        assertEquals("each member once, under the portrait, in order", listOf(MapList.memberKey("Anna"), MapList.memberKey("Bert")), keys.subList(1, 3))
        assertEquals("then the pin, then the quests", MapList.PIN, keys[3])
        for (k in keys.subList(1, 3)) {
            assertTrue(MapList.isMember(k))
            assertFalse("a member's key is never a tab's", MapList.isGroup(k))
            assertFalse(MapList.isRecipe(k))
        }
        assertFalse(MapList.isMember(MapList.PIN)); assertFalse(MapList.isMember(MapList.POLESTAR)); assertFalse(MapList.isMember(MapList.recipeKey(5)))
        assertFalse(MapList.isMember(MapList.groupKey("Elwynn Forest")))
        assertEquals("cursor stops", keys, MapList.stops(items))
    }

    @Test fun aOnAMembersRowIsThePinOnThem() {
        val c = MapCursor()
        val k = MapList.memberKey("Anna")
        val ids = listOf(MapList.ME, k, 7)
        c.key("PADDDOWN", ids, 7, false)                 // shown, on the focus
        c.key("PADDUP", ids, 7, false)
        assertEquals(k, c.sel)
        assertEquals(MapCursor.Do.MemberPin(k), c.key("PAD1", ids, 7, false))
        assertEquals("X: nothing", MapCursor.Do.Nothing, c.key("PAD3", ids, 7, false))
        assertEquals("Y: nothing", MapCursor.Do.Nothing, c.key("PAD4", ids, 7, false))
    }

    @Test fun thePinFollowsItsMemberBy20YardsEvery8Seconds() {
        val p = CustomPin.Pin(0, 100.0, 100.0, 1429, 0.5, 0.5, "Elwynn Forest", 1L, who = "Anna")
        assertFalse("too soon", CustomPin.shouldFollow(p, 0, 150.0, 100.0, 7_999L))
        assertFalse("too near", CustomPin.shouldFollow(p, 0, 119.0, 100.0, 9_000L))
        assertTrue(CustomPin.shouldFollow(p, 0, 120.0, 100.0, 8_000L))
        assertFalse("another continent: it stays", CustomPin.shouldFollow(p, 1, 150.0, 100.0, 9_000L))
        assertFalse("not known", CustomPin.shouldFollow(p, null, 150.0, 100.0, 9_000L))
        assertFalse("a spot's pin never moves", CustomPin.shouldFollow(CustomPin.Pin(0, 100.0, 100.0, 1429, 0.5, 0.5, "", 1L), 0, 150.0, 100.0, 9_000L))
        // kept per character with its member
        val back = CustomPin.Pin.parse(p.json())!!
        assertEquals("Anna", back.who)
        assertNull("an older kept pin: no member", CustomPin.Pin.parse(CustomPin.Pin(0, 1.0, 2.0, 1429, 0.1, 0.2, "", 1L).json())!!.who)
        assertEquals("Following Anna", CustomPin.followLine("Anna"))
    }

    @Test fun aMovedPinKeepsItsFocusAndArming() {
        val store = object : CustomPin.Store {
            val m = HashMap<String, String>()
            override fun get(k: String) = m[k]
            override fun put(k: String, v: String?) { if (v == null) m.remove(k) else m[k] = v }
        }
        CustomPin.reset(store); CustomPin.character("A-R")
        CustomPin.set(CustomPin.Pin(0, 100.0, 100.0, 1429, 0.5, 0.5, "", 1L, who = "Anna"))
        assertFalse("12 yd off: armed, not reached", CustomPin.onPlayer(0, 112.0, 100.0))
        CustomPin.move(CustomPin.Pin(0, 140.0, 100.0, 1429, 0.52, 0.5, "", 1L, who = "Anna"))
        assertTrue(CustomPin.focused)
        assertTrue("still armed: reaching them clears it", CustomPin.onPlayer(0, 135.0, 100.0))
        assertNull(CustomPin.pin)
        CustomPin.move(CustomPin.Pin(0, 1.0, 1.0, 1429, 0.5, 0.5, "", 1L))
        assertNull("no pin: a move makes none", CustomPin.pin)
        CustomPin.reset()
    }

    @Test fun aFarGoalDropsTheOldRouteACreepingOneKeepsIt() {
        val n = PolestarNav()
        var t = 0L
        n.tick(doubleArrayOf(1429.0, 0.50, 0.50), t)
        n.onAnswer("go", true, null, true, t)
        val route = JSONObject().put("legs", JSONArray().put(JSONObject().put("k", "walk").put("c", 0).put("p", JSONArray(listOf(1.0, 2.0, 3.0, 4.0)))))
        n.onRoute(route, t)
        assertEquals(1, n.route.size)
        t += 3_000
        n.tick(doubleArrayOf(1429.0, 0.51, 0.50), t)        // crept on (a quest's goal re-picked nearby, a member walking)
        assertEquals("kept until the new plan comes", 1, n.route.size)
        t += 3_000
        n.tick(doubleArrayOf(1429.0, 0.70, 0.40), t)        // another goal: the custom pin's for the quest's
        assertTrue("the old route goes at once", n.route.isEmpty())
    }

    // ---------------------------------------------------------------- Home's map module

    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }

    private fun mapDoc() = JSONObject().put("ok", true).put("mapID", 1429).put("zone", "Elwynn Forest")
        .put("subzone", "Goldshire").put("x", PX).put("y", PY).put("wx", wx(PY)).put("wy", wy(PX)).put("facing", 2.4)
        .put("rect", JSONObject().put("c", 0).put("t", T).put("b", B).put("l", L).put("r", R))
        .put("quests", JSONArray().put(JSONObject().put("questID", 7).put("x", 0.55).put("y", 0.48).put("title", "Kobold Camp Cleanup")))
    private fun questsDoc() = JSONObject().put("plv", 6).put("list", JSONArray()
        .put(JSONObject().put("id", 7).put("title", "Kobold Camp Cleanup").put("lv", 6).put("watch", 1).put("focus", true).put("zone", "Elwynn Forest")
            .put("obj", JSONArray().put(JSONObject().put("t", "Kobold Vermin slain: 4/10")))))

    private fun member(n: String, x: Double, y: Double, cont: Int = 0) = JSONObject().put("n", n).put("c", "PRIEST").put("col", "ffffffff")
        .put("wx", wx(y)).put("wy", wy(x)).put("cont", cont)
    /** one position tick: the player where they stand, and the group */
    private fun pos(map: MapView, vararg grp: JSONObject) {
        val a = JSONArray(); for (g in grp) a.put(g)
        map.updatePos(JSONObject().put("x", PX).put("y", PY).put("wx", wx(PY)).put("wy", wy(PX)).put("grp", a).put("grpN", grp.size))
        ShadowLooper.idleMainLooper()
    }

    private class Rig(val home: HomeView, val map: MapView)
    private val homes = ArrayList<Pair<HomeView, MapView>>()
    private var trackingWas = "vanilla"

    /** pictures only when PARTY_SHOTS_DIR is set (PARTY_ART_ROOT = an art root laid out like the app's) */
    private val out: java.io.File? = System.getenv("PARTY_SHOTS_DIR")?.let { java.io.File(it).also { d -> d.mkdirs() } }
    private fun shot(r: Rig, name: String) {
        val d = out ?: return
        settle(); lay(r.home, W, H)
        val bm = android.graphics.Bitmap.createBitmap(W, H, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bm); c.drawColor(Theme.ink); r.home.draw(c)
        java.io.File(d, "$name.png").outputStream().use { bm.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Before fun fresh() {
        CustomPin.reset()
        System.getenv("PARTY_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, java.io.File(root)) }
    }
    @After fun done() {
        for ((h, m) in homes) { m.worldDone(); h.giveBack() }
        homes.clear()
        ShadowLooper.idleMainLooper()
        Settings.questTracking = trackingWas
        CustomPin.reset()
    }

    private fun home(): Rig {
        HomeSettings.init(app)
        Settings.init(app)
        trackingWas = Settings.questTracking
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val top = FrameLayout(act)
        act.setContentView(top)
        val holder = FrameLayout(act)
        val map = MapView(act); val cast = CastView(act) { }; val chat = ChatView(act) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        top.addView(holder)
        val home = HomeView(act, map, cast, chat) { }
        top.addView(home, FrameLayout.LayoutParams(W, H))
        home.borrow()
        lay(home, W, H)
        map.update(mapDoc(), 0)
        val q = questsDoc()
        map.onQuests(q); home.onQuests(q, true)
        home.tick()
        ShadowLooper.idleMainLooper()
        settle(); lay(home, W, H)
        assertTrue(home.openMapModule()); settle(); lay(home, W, H)
        homes.add(home to map)
        return Rig(home, map)
    }

    private var padN = 0
    private fun key(r: Rig, k: String) {
        r.home.auraPad(JSONObject().put("k", k).put("n", ++padN)); ShadowLooper.idleMainLooper()
        val bm = android.graphics.Bitmap.createBitmap(W, 1080, android.graphics.Bitmap.Config.ARGB_8888)
        r.home.draw(android.graphics.Canvas(bm))
    }

    @Test fun theFocusedPinIsPolestarsGoal() {
        val r = home()
        Settings.questTracking = "polestar"
        val quest = r.map.polestarGoal()
        assertNotNull("the focused quest's goal first", quest)
        assertEquals(0.55, quest!![1], 1e-6)
        CustomPin.set(CustomPin.Pin(0, wx(0.30), wy(0.66), 1429, 0.66, 0.30, "Elwynn Forest", 1L))
        val g = r.map.polestarGoal()!!
        assertEquals("the pin: its map and spot", 1429.0, g[0], 0.0)
        assertEquals(0.66, g[1], 1e-6); assertEquals(0.30, g[2], 1e-6)
        assertFalse("the light blue row's word stands down while the pin leads", r.map.polestarHolds())
        // a pin set past its map's edge: the map shown carries it when it falls inside it
        CustomPin.set(CustomPin.Pin(0, wx(0.40), wy(0.20), 1415, 1.4, -0.2, "", 2L))
        val g2 = r.map.polestarGoal()!!
        assertEquals(1429.0, g2[0], 0.0); assertEquals(0.20, g2[1], 1e-3); assertEquals(0.40, g2[2], 1e-3)
        // another continent: no goal (the quest's neither: the pin leads)
        CustomPin.set(CustomPin.Pin(1, 100.0, 100.0, 1438, 2.0, 2.0, "Teldrassil", 3L))
        assertNull(r.map.polestarGoal())
        // unfocused: the quest's goal again
        CustomPin.focus(false)
        assertEquals(0.55, r.map.polestarGoal()!![1], 1e-6)
        Settings.questTracking = "vanilla"
        CustomPin.focus(true)
        assertNull("not Polestar tracking: no goal", r.map.polestarGoal())
    }

    @Test fun thePartysRowsSetAPinThatFollowsThem() {
        val r = home()
        pos(r.map, member("Anna", 0.50, 0.55), member("Bert", 0.30, 0.70))
        val keys = r.map.listItemKeys()
        val ka = MapList.memberKey("Anna"); val kb = MapList.memberKey("Bert")
        assertTrue("both members listed", ka in keys && kb in keys)
        assertTrue("under the portrait, over the quests", keys.indexOf(ka) < keys.indexOf(7) && keys.indexOf(kb) < keys.indexOf(7))
        // the list's cursor onto Anna's row, A
        repeat(8) { if (r.map.listSel() != ka) key(r, "PADDUP") }
        if (r.map.listSel() != ka) repeat(8) { if (r.map.listSel() != ka) key(r, "PADDDOWN") }
        assertEquals(ka, r.map.listSel())
        shot(r, "01_home_party_rows")
        key(r, "PAD1")
        shot(r, "02_home_pin_on_anna")
        val p = CustomPin.pin
        assertNotNull("A on Anna: the pin", p)
        assertEquals("Anna", p!!.who)
        assertTrue(CustomPin.focused)
        assertEquals(wx(0.55), p.wx, 0.5); assertEquals(wy(0.50), p.wy, 0.5)
        assertEquals(1429, p.map); assertEquals(0.50, p.x, 1e-3); assertEquals(0.55, p.y, 1e-3)
        assertEquals("the card says whom it follows", "Following Anna", r.map.pinCardNow()!!.objectives[0].first)
        assertTrue("the pin's row too", MapList.PIN in r.map.listItemKeys())
        // Anna walks 40 yd: not before 8 s
        val far = 0.55 + 40.0 / (T - B)
        pos(r.map, member("Anna", 0.50, far), member("Bert", 0.30, 0.70))
        assertEquals("too soon", wx(0.55), CustomPin.pin!!.wx, 0.5)
        ShadowSystemClock.advanceBy(Duration.ofMillis(8_100))
        pos(r.map, member("Anna", 0.50, far), member("Bert", 0.30, 0.70))
        assertEquals("the pin went with her", wx(far), CustomPin.pin!!.wx, 0.5)
        assertEquals("still on her", "Anna", CustomPin.pin!!.who)
        assertTrue(CustomPin.focused)
        // A again on her row: cleared
        repeat(8) { if (r.map.listSel() != ka) key(r, "PADDUP") }
        assertEquals(ka, r.map.listSel())
        key(r, "PAD1")
        assertNull("A again clears it", CustomPin.pin)
        // a raid's many: no rows; the group gone: none
        pos(r.map, member("A1", 0.5, 0.5), member("A2", 0.5, 0.5), member("A3", 0.5, 0.5), member("A4", 0.5, 0.5), member("A5", 0.5, 0.5))
        assertFalse(r.map.listItemKeys().any { MapList.isMember(it) })
        pos(r.map, member("Anna", 0.50, 0.55))
        assertTrue(ka in r.map.listItemKeys())
        pos(r.map)
        assertFalse("the party went: its rows go", r.map.listItemKeys().any { MapList.isMember(it) })
    }

    @Test fun aMemberInAnotherZoneGetsNoPin() {
        val r = home()
        pos(r.map, member("Anna", 0.50, 0.55, cont = 1))
        val ka = MapList.memberKey("Anna")
        repeat(8) { if (r.map.listSel() != ka) key(r, "PADDUP") }
        assertEquals(ka, r.map.listSel())
        key(r, "PAD1")
        assertNull(CustomPin.pin)
    }
}

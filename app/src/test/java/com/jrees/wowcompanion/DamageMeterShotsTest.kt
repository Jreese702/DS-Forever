package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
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
 * HOME'S DAMAGE METER ON THE LIVE HomeView (a player, 2026-11-08; the data DamageMeterTest's, the placing HomeMeterTest's): off by
 * default (a `dmeter` document lays nothing); switched on, the group's list after a fight at the chat's foot, one line in a fight, the
 * map's foot when Edit Home moved it; Edit Home's stand-in (one line) while the game's meter has nothing yet, the widget lifted and
 * carried to the map's column, its menu on the screen and under the band, its Off row taking it away. PNGs with DAMAGE_METER_SHOTS=<dir>.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DamageMeterShotsTest {
    private val out: File? = System.getenv("DAMAGE_METER_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    @After fun down() {
        app.getSharedPreferences("home", 0).edit().clear().commit()
        HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
    }

    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
    }
    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }
    private fun field(o: Any, name: String): Any? = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o)
    @Suppress("UNCHECKED_CAST")
    private fun boxes(home: HomeView): Map<String, RectF> = (field(home, "now") as Map<Any, RectF>).entries.associate { it.key.toString() to RectF(it.value) }
    @Suppress("UNCHECKED_CAST")
    private fun views(home: HomeView): Map<String, View> = (field(home, "views") as Map<Any, View>).entries.associate { it.key.toString() to it.value }

    private val done = JSONObject("""{"dur":42,"g":[{"c":"WARRIOR","d":714,"n":"Grimtusk","r":1,"s":54,"t":30000},""" +
        """{"c":"SHAMAN","d":310,"me":true,"n":"Korvash","r":2,"s":27,"t":15000},{"c":"MAGE","d":214,"n":"Ellie-Stormrage","r":3,"s":16,"t":9000},""" +
        """{"d":29,"n":"Wolf","r":4,"s":2,"t":1200}],"h":[{"c":"PRIEST","d":524,"n":"Mender","r":1,"s":94,"t":22000},""" +
        """{"c":"SHAMAN","d":38,"me":true,"n":"Korvash","r":2,"s":6,"t":1500}],""" +
        """"me":{"d":310,"hd":38,"ht":1500,"n":5,"r":2,"t":15000},"st":"done","type":"dmeter","v":"d5"}""")
    // the Thor's fight line (d5): your place and the fight's length; the game hides your numbers until it ends
    private val fight = JSONObject("""{"dur":12,"me":{"n":5,"r":2},"st":"fight","type":"dmeter","v":"d5"}""")
    private val chatLines = listOf("general" to "[General] Thornbrook: LF2M Deadmines", "guild" to "[Guild] Mirelle: grats on 12!",
        "say" to "Oswin says: anyone near Goldshire?", "party" to "[Party] Iselle: pulling next pack")

    private fun home(layout: HomeLayout = HomeLayout(), on: Boolean = true): HomeView {
        app.getSharedPreferences("home", 0).edit().clear().commit()
        HomeSettings.init(app); Settings.init(app)
        HomeSettings.damageMeter = on
        HomeLayoutStore.character(null)
        HomeLayoutStore.set(layout)
        val holder = FrameLayout(app)
        val map = MapView(app); val cast = CastView(app) { }; val chat = ChatView(app) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        val home = HomeView(app, map, cast, chat) { }
        home.pageZoomOn = false
        home.borrow()
        lay(home)
        cast.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", JSONArray()))))
        home.onFull(JSONObject().put("type", "full").put("map", JSONObject().put("zone", "Elwynn Forest").put("pvp", "contested"))
            .put("actionbar", JSONObject().put("hud", JSONObject().put("ok", true).put("hudS", JSONObject().put("c", false)))), true)
        val lines = JSONArray()
        for ((i, l) in chatLines.withIndex()) lines.put(JSONObject().put("i", i + 1).put("ch", l.first).put("text", l.second))
        home.onChat(JSONObject().put("v", "chat40").put("s", 1).put("n", chatLines.size).put("lines", lines))
        home.tick()
        ShadowLooper.idleMainLooper()
        lay(home)
        HomeView::class.java.getDeclaredMethod("changed").apply { isAccessible = true }.invoke(home)
        settle()
        lay(home)
        return home
    }

    /** HomeSettings' listener posts to the view: Home here is never attached to a window, so that post would wait for an attach - run
     *  it as it would run */
    private fun settingsHeard(home: HomeView) {
        HomeView::class.java.getDeclaredMethod("homeSettingsChanged").apply { isAccessible = true }.invoke(home)
        settle()
    }

    private fun shot(home: HomeView, name: String) {
        val d = out ?: return
        lay(home)
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink); home.draw(c)
        File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun offByDefaultADocumentLaysNothing() {
        val home = home(on = false)
        assertFalse(HomeSettings.damageMeter)
        home.onDamageMeter(done, current = true); settle()
        assertNull(boxes(home)["METER"])
        assertEquals(View.GONE, views(home).getValue("METER").visibility)
    }

    @Test fun afterAFightTheGroupAtTheChatsFoot() {
        val home = home()
        assertNull("nothing in the game's meter yet: no module", boxes(home)["METER"])
        home.onDamageMeter(done, current = true); settle()
        val b = boxes(home)
        val m = b.getValue("METER")
        val want = DamageMeter.ONE + 4 * DamageMeter.ROW
        assertEquals(want, m.height(), 0.5f)
        val chat = b.getValue("CHAT")
        assertEquals(chat.left, m.left, 0.5f); assertEquals(chat.right, m.right, 0.5f)
        assertEquals(m.top - UiKit.MODULE_GAP, chat.bottom, 0.5f)
        assertTrue(chat.height() >= HomeLayoutRules.CHAT_MIN - 0.5f)
        assertEquals(View.VISIBLE, views(home).getValue("METER").visibility)
        shot(home, "meter_after_fight")
        // folded (a tap): its head line only
        HomeSettings.meterMin = true; settingsHeard(home)
        assertEquals(DamageMeter.ONE, boxes(home).getValue("METER").height(), 0.5f)
        shot(home, "meter_folded")
        HomeSettings.meterMin = false; settingsHeard(home)
        // switched off in Settings: gone, the chat whole again
        HomeSettings.damageMeter = false; settingsHeard(home)
        assertNull(boxes(home)["METER"])
        assertEquals("the chat whole again", m.bottom, boxes(home).getValue("CHAT").bottom, 0.5f)
    }

    @Test fun inAFightOneLine() {
        val home = home()
        home.onDamageMeter(fight, current = true); settle()
        assertEquals(DamageMeter.ONE, boxes(home).getValue("METER").height(), 0.5f)
        shot(home, "meter_fight")
        // a replayed fight line (the log read again at the app's start) is never taken
        val again = home(); again.onDamageMeter(fight, current = false); settle()
        assertNull(boxes(again)["METER"])
    }

    @Test fun underTheMapWhenEditHomeMovedIt() {
        val home = home(HomeLayout(meter = HomeLayout.MeterDock.UNDER_MAP))
        home.onDamageMeter(done, current = true); settle()
        val b = boxes(home)
        val m = b.getValue("METER"); val map = b.getValue("MAP")
        assertEquals(map.left, m.left, 0.5f); assertEquals(map.right, m.right, 0.5f)
        assertEquals(m.top - UiKit.MODULE_GAP, map.bottom, 0.5f)
        assertTrue(map.height() >= HomeLayoutRules.MAP_MIN - 0.5f)
        shot(home, "meter_under_map")
    }

    @Test fun editHomeStandInLiftMenuAndOff() {
        val home = home()
        assertNull(boxes(home)["METER"])
        assertTrue(home.editOpen(EditStop.CHAT)); settle()
        // the stand-in: one line at the chat's foot, a widget of edit mode
        assertEquals(DamageMeter.ONE, boxes(home).getValue("METER").height(), 0.5f)
        assertNotNull(home.editChrome.widgetBoxes()[EditStop.METER])
        shot(home, "meter_edit_standin")
        // Down from the chat reaches it; A lifts it, Right carries it to the map's column, A drops it
        home.editAct { it.key("PADDDOWN", home.editChrome.stops()) }
        assertEquals(EditStop.METER, home.editModel()?.cursor)
        home.editAct { it.key("PAD1", home.editChrome.stops()) + it.key("PADDRIGHT", home.editChrome.stops()) + it.key("PAD1", home.editChrome.stops()) }
        settle()
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, home.editModel()?.draft?.meter)
        val map = boxes(home).getValue("MAP"); val m = boxes(home).getValue("METER")
        assertEquals(map.left, m.left, 0.5f); assertEquals(m.top - UiKit.MODULE_GAP, map.bottom, 0.5f)
        // its menu: on the screen, under the band, over the other column
        home.editAct { it.openMenu(EditStop.METER) }; settle()
        val box = home.editChrome.menuBox(EditStop.METER)
        val band = boxes(home).getValue("BARS")
        assertTrue("menu $box", box.left >= -0.5f && box.right <= W + 0.5f && box.top >= band.bottom - 0.5f && box.bottom <= H + 0.5f)
        assertTrue("over the chat's column, not on the meter", box.right <= m.left + 0.5f)
        shot(home, "meter_edit_menu")
        // its Off row: Settings' switch off - the widget goes, the cursor on the chat
        val rows = HomeWidgetMenus.rows(EditStop.METER, home.editModel()!!.page, HomeWidgetMenus.Values(meter = true))
        val off = rows.indexOfFirst { it.key == BottomTiles.METER }
        home.editAct { it.menuTouch(off, 1, rows) }; settingsHeard(home)
        assertFalse(HomeSettings.damageMeter)
        assertNull(boxes(home)["METER"])
        assertEquals(EditStop.CHAT, home.editModel()?.cursor)
        home.editAct { it.done() }; settle()
        // saved as it went (1518): the record has it under the map
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, HomeSettings.layout.meter)
    }

    @Test fun editHomeEndsTheStandIn() {
        val home = home()
        assertTrue(home.editOpen(EditStop.CHAT)); settle()
        assertNotNull(boxes(home)["METER"])
        home.editAct { it.done() }; settle()
        assertNull("no fight in the meter: the stand-in goes with edit mode", boxes(home)["METER"])
    }
}

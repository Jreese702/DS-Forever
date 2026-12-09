package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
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
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * B BOUND, THE REAL RENDERS (PadMap m232, PadTabCtl p72; the user, 2026-12-09: "I want to add an option to bind B in combat and Party
 * mode, and when something gets bound to it, back becomes the hold button, and it cannot be changed"). The Controller room's In combat
 * tab: B takes a binding like X / Y / A, its gear's page shows the locked Hold: Back row and then the skill alert; Out of combat B stays
 * the game's (locked). Home in a fight: B's binding on the B button with "Hold B Back" under it; given back (no live layer): the red
 * Back. Party mode: B's own binding on its diamond and on the strip. SKILL_GEAR_SHOTS: the renders are saved in its bindb/ folder.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BindBShotsTest {
    private val out: File? = System.getenv("SKILL_GEAR_SHOTS")?.let { File(it, "bindb").also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val w = 1240
    private val h = 960

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        HomeSettings.init(app); CastSettings.init(app)
        SkillAlert.reset()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }
    @After fun down() { Tr.setChoice(app, "auto"); SkillAlert.reset() }

    private val book = """{"type":"spells","v":"s9","s":{"lines":[{"k":1,"n":"General","i":136048},{"k":2,"n":"Restoration","i":136052}],
        "items":[{"n":"Healing Wave","t":1,"id":331,"a":331,"sl":1,"ln":2,"i":136052},{"n":"Lightning Bolt","t":1,"id":403,"a":403,"sl":2,"ln":2,"i":136048}],
        "win":{"croom":5,"open":0,"close":1,"bfon":12,"bfoff":13}}}"""

    /** the base set's B with Earth Shock as its In combat binding ([bound]; [al] its alert), X / Y / A the game's; [fight] the router's
     *  switch (nothing given back) */
    private fun padmap(bound: Boolean, fight: Boolean = false, al: JSONObject? = null): JSONObject {
        val sets = JSONArray()
        for (set in 1..4) {
            val a = JSONArray()
            for (p in 1..8) a.put(JSONObject().put("pos", p).put("kind", if (set == 1 && p >= 5) "fixed" else "none").put("s", (set - 1) * 12 + p))
            if (set == 1) {
                val b = JSONObject().put("pos", 7).put("kind", "fixed").put("n", "Back")
                if (bound) b.put("cf", JSONObject().put("n", "Earth Shock").put("id", 8042).put("i", 136026))
                if (al != null) b.put("al", al)
                a.put(6, b)
            }
            sets.put(JSONObject().put("set", set).put("slots", a))
        }
        val m = JSONObject().put("page", 1).put("pages", 3).put("sets", sets).put("face", JSONObject().put("cc", true))
            .put("hold", JSONObject().put("on", true)).put("combat", fight).put("fight", fight)
        return JSONObject().put("type", "padmap").put("v", "m232").put("m", m)
    }

    private fun ctl(view: String, set: Int, pos: Int, focus: String = "buttons", mrow: Int = 0, sheet: Int = 0, srow: Int = 0): PadMapModel.Ctl {
        val top = PadMapModel.topOf(view)
        val c = JSONObject().put("on", true).put("view", view).put("top", top).put("focus", focus).put("pos", pos).put("mrow", mrow)
            .put("tcur", PadMapModel.TABS.indexOf(top) + 1).put("set", set).put("shown", set).put("lay", "swap").put("cbpn", 0).put("cbps", 1)
        if (sheet > 0) c.put("sheet", sheet).put("srow", srow)
        return PadMapModel.parseCtl(JSONObject().put("type", "padtabctl").put("v", "p72").put("c", c))!!
    }

    private val cells = ArrayList<List<Pair<String, Int>>>()
    private fun room(bound: Boolean, al: JSONObject? = null): ControllerView {
        val v = ControllerView(app, { c -> cells += c; true })
        v.update(SpellsModel.parse(JSONObject(book))!!)
        v.onPadMap(PadMapModel.parse(padmap(bound, al = al))!!)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        return v
    }

    private fun save(b: Bitmap, name: String) { out?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }
    private fun shot(v: View, name: String, ww: Int = w, hh: Int = h): Bitmap {
        val b = Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink)
        v.draw(c); c.drawColor(Theme.ink); v.draw(c)
        save(b, name)
        return b
    }
    private fun lang(l: String) {
        if (l == "en") { Tr.setChoice(app, "auto"); return }
        listOf(File("../companion/app/src/main/assets/companion/i18n/$l.json"), File("companion/app/src/main/assets/companion/i18n/$l.json"))
            .firstOrNull { it.canRead() }?.let { Tr.load(l, it.readText()) }
        Tr.setChoice(app, l)
    }
    private var t0 = 0L
    private fun ev(v: View, a: Int, x: Float, y: Float) { val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), a, x, y, 0); v.onTouchEvent(e); e.recycle() }
    private fun pause(ms: Long) { ShadowSystemClock.advanceBy(Duration.ofMillis(ms)); ShadowLooper.idleMainLooper() }
    private fun touch(v: View, x: Float, y: Float) {
        t0 = SystemClock.uptimeMillis(); ev(v, MotionEvent.ACTION_DOWN, x, y); pause(40); ev(v, MotionEvent.ACTION_UP, x, y); pause(60)
    }
    private fun differ(a: Bitmap, b: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Int {
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) if (a.getPixel(x, y) != b.getPixel(x, y)) n++
        return n
    }
    private val gearX = 1155f
    private val pressGearY = 335f
    private val chipX = 1089f
    private val backX = 982f
    private val backY = 875f

    @Test fun theModel() {
        val m = PadMapModel.parse(padmap(bound = true, fight = true))!!
        val b = PadMapModel.slot(m, 1, 7)!!
        assertTrue("B is a face on the In combat tab", PadMapModel.isFace(b))
        assertEquals("its binding", 8042, PadMapModel.fightRef(b)?.id)
        assertTrue("never the 'no key' warning (B is the router's)", !PadMapModel.faceUnbound(m, b))
        assertEquals("Home: B's picture in a fight", 136026, HomeFightFace.icons(m)[7])
        assertEquals("its state by id", 8042, HomeFightFace.ids(m)[7])
        assertTrue(HomeFightFace.on(m))
        assertNull("given back (no live layer): the red Back", HomeFightFace.icons(PadMapModel.parse(padmap(bound = true, fight = false))!!)[7])
        assertNull("not bound: the red Back", HomeFightFace.icons(PadMapModel.parse(padmap(bound = false, fight = true))!!)[7])
        assertEquals(listOf(PadTabPage.ROW_BHOLD) + SkillAlert.ROWS, PadTabPage.sheetRows(1, hold = false, fight = true, b = true))
        assertEquals(emptyList<String>(), PadTabPage.sheetRows(2, hold = false, fight = true, b = true))
        assertEquals(emptyList<String>(), PadTabPage.sheetRows(1, hold = false, fight = false, b = true))
    }

    @Test fun theRoom() {
        for (l in listOf("en", "es", "fr")) {
            lang(l)
            val sfx = if (l == "en") "" else "_$l"
            val v = room(bound = true, al = JSONObject().put("m", JSONObject().put("st", 2).put("c", 3).put("i", 2).put("sp", 2)))
            v.onPadTabCtl(ctl("combat", 1, 7)); shot(v, "bb1_in_combat_b_bound$sfx")
            touch(v, gearX, pressGearY); shot(v, "bb2_b_gear_page_hold_back_locked$sfx")
            if (l == "en") {
                val n0 = cells.size
                touch(v, chipX, 364f + 23f)                               // the locked Hold: Back row
                assertEquals("the locked row sends nothing", n0, cells.size)
                shot(v, "bb3_locked_row_tapped")
                touch(v, chipX, 364f + 23f + 46f + 40f)                   // the alert's On row (its press side, 20)
                assertEquals(PadMapModel.alertCells(false, 0), cells.last())
            }
            touch(v, backX, backY)
            val n = room(bound = false); n.onPadTabCtl(ctl("combat", 1, 7)); shot(n, "bb4_in_combat_b_not_bound$sfx")
            val o = room(bound = true); o.onPadTabCtl(ctl("normal", 1, 7)); shot(o, "bb5_out_of_combat_b_locked$sfx")
        }
    }

    /** Home's band in a fight (HomeView's wiring), B bound or not */
    private fun band(map: PadMapModel.Map, name: String): Bitmap {
        val ww = 620; val hh = 240
        val cast = CastView(app) { }
        cast.layout = CastView.Layout.DIAMONDS
        cast.measure(View.MeasureSpec.makeMeasureSpec(ww, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY))
        cast.layout(0, 0, ww, hh)
        fun empty() = JSONArray().apply { for (p in 1..8) put(JSONObject().put("p", p).put("k", "")) }
        val bare = JSONArray().apply {
            for (p in 1..4) put(JSONObject().put("p", p).put("k", ""))
            put(JSONObject().put("p", 5).put("k", "fixed").put("fx", "interact"))
            put(JSONObject().put("p", 6).put("k", "fixed").put("fx", "inspect"))
            put(JSONObject().put("p", 7).put("k", "fixed").put("fx", "back"))
            put(JSONObject().put("p", 8).put("k", "fixed").put("fx", "jump"))
        }
        val hud = JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1).put("pages", JSONArray().put(true).put(true).put(true))
            .put("L", JSONObject().put("n", bare).put("lt", empty()).put("rt", empty()).put("lr", empty())))
        cast.update(hud)
        for (i in 0 until 20) { Thread.sleep(25); ShadowLooper.idleMainLooper() }
        cast.update(hud)
        cast.update(JSONObject().put("hudS", JSONObject().put("g", 500.0).put("c", true)))
        cast.fightFace = HomeFightFace.icons(map)
        cast.fightFaceOn = HomeFightFace.on(map)
        cast.fightIds = HomeFightFace.ids(map, map.fight)
        ShadowSystemClock.advanceBy(Duration.ofMillis(600))
        cast.draw(Canvas(Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888)))
        for (i in 0 until 20) { Thread.sleep(25); ShadowLooper.idleMainLooper() }
        val b = Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink)
        cast.draw(c)
        save(b, name)
        return b
    }

    @Test fun homeInAFight() {
        val bound = band(PadMapModel.parse(padmap(bound = true, fight = true))!!, "bb6_home_fight_b_bound_hold_b_back")
        val back = band(PadMapModel.parse(padmap(bound = true, fight = false))!!, "bb7_home_given_back_red_back")
        assertTrue("B's binding and its cue differ from the red Back", differ(bound, back, 0, 0, 620, 240) > 400)
        lang("es"); band(PadMapModel.parse(padmap(bound = true, fight = true))!!, "bb6_home_fight_b_bound_hold_b_back_es")
        lang("fr"); band(PadMapModel.parse(padmap(bound = true, fight = true))!!, "bb6_home_fight_b_bound_hold_b_back_fr")
    }

    private val cfgJson = """{"type":"partycfg","v":"m232","c":{
      "slots":{"a":{"id":331,"n":"Healing Wave","i":136052,"k":true,"d":true},
               "x":{"id":8004,"n":"Lesser Healing Wave","i":136043,"k":true,"d":true},
               "zla":null,"zlx":null,"zly":null,"zra":null,"zrx":null,"zry":null},
      "yc":null,"touch":null,"b":{"id":1064,"n":"Chain Heal","i":136042,"k":true},
      "spells":[{"id":331,"n":"Healing Wave","i":136052},{"id":8004,"n":"Lesser Healing Wave","i":136043},{"id":1064,"n":"Chain Heal","i":136042}],
      "sy":{"on":false,"list":[],"known":[],"pick":{}},
      "pad":{"row":"party","pick":0,"on":10,"off":11,"focus":12,"menu":17,"resend":22,"pbsel":23,
             "pbops":{"remove":31,"up":32,"down":33,"add":34},"mdone":35,"ptab":{"row":"padtab","tab":26,"slot0":27,"none":37}}}}"""

    @Test fun partyMode() {
        val cfg = PartyModel.parseCfg(JSONObject(cfgJson))!!
        assertEquals("partycfg's b", 1064, cfg.b?.id)
        assertEquals(1064, cfg.slot("b")?.id)
        val live = PartyModel.live
        live.onCfg(cfg, true)
        live.onParty(PartyModel.parseParty(JSONObject("""{"type":"party","v":"m232","rs":1,"p":{"on":true,"box":1,"fight":false,"grp":false,
            "sel":"bound","m":[{"u":"player","i":0,"n":"You","c":"SHAMAN","role":"HEALER","pt":"MANA","lv":20,"dead":false,"off":false}]}}"""))!!, true, 0L)
        try {
            GameUi.init(app); GameUi.setSwitch(GameUi.SW_PMODE, true)
            val v = ControllerView(app, onPadCells = { true })
            v.onPadTabCtl(PadMapModel.parseCtl(JSONObject("""{"type":"padtabctl","c":{"on":true,"view":"party","focus":"buttons","tcur":5,
                "ppos":7,"pfocus":"diam","pright":0,"pset":1}}"""))!!)
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(935, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, w, 935)
            shot(v, "bb8_party_tab_b_bound", w, 935)
            assertNotNull(PartyStrip.face("b", PartyStrip.Layer.BASE, cfg, null, 1, false).spell)
        } finally {
            for ((name, v) in listOf("party" to null, "cfg" to null, "lastBox" to null, "currentParty" to false, "currentCfg" to false, "box" to 1)) {
                PartyModel.State::class.java.getDeclaredField(name).apply { isAccessible = true }.set(live, v)
            }
        }
    }
}

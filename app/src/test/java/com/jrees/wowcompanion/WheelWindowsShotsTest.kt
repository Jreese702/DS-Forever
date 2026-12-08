package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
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
 * feat/wheel-game-windows, DRAWN (the owner's ruling 2026-12-02, issue 651): the pause wheel's Collections / Minimap Settings (page 1)
 * and Clock (page 3) no longer greyed "Coming later", a fight's "After the fight" on Collections, and the Controller room's chooser with
 * its own MOUNTS tab ("Also mounds should be options in controller bindings"). The REAL [HomeView], [Strip], [HomePauseView] and
 * [ControllerView]. With WHEEL_SHOTS_DIR set the PNGs land there (POWER_ART_ROOT / CLOCK_ART_ROOT = an art root for the kit's pictures).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1240dp-h1080dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class WheelWindowsShotsTest {
    private val out: File? = System.getenv("WHEEL_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080
    private val HOME_H = H - Strip.HEIGHT

    @Before fun up() {
        (System.getenv("POWER_ART_ROOT") ?: System.getenv("CLOCK_ART_ROOT"))?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root))
        }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
        GameWindows.reset()
    }
    @After fun down() {
        UiKit.pauseRoomy = false; UiKit.pauseBarsBottom = 0f; UiKit.pauseStripTop = 0f
        GameWindows.reset()
    }

    private fun lay(v: View, l: Int, t: Int, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(l, t, l + w, t + h)
    }

    private class Stage(val root: FrameLayout, val pause: HomePauseView, val did: ArrayList<String>)

    private fun stage(fight: Boolean = false): Stage {
        val act = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        HomeSettings.init(app)
        CastSettings.init(app)
        val holder = FrameLayout(act)
        val map = MapView(act); val cast = CastView(act) { }; val chat = ChatView(act) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        val home = HomeView(act, map, cast, chat) { }
        home.borrow()
        val strip = Strip(act) { }
        val did = ArrayList<String>()
        val pause = HomePauseView(act, strip, { null }) { true }
        pause.inFight = { fight }
        val root = FrameLayout(act)
        root.addView(home); root.addView(strip); root.addView(pause)
        act.setContentView(root)
        lay(root, 0, 0, W, H); lay(home, 0, 0, W, HOME_H); lay(strip, 0, HOME_H, W, Strip.HEIGHT); lay(pause, 0, 0, W, H)
        cast.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", JSONArray()))))
        home.tick()
        ShadowLooper.idleMainLooper()
        lay(home, 0, 0, W, HOME_H)
        pause.barsBottom = { home.barsBottom() }
        pause.onSlide = { t -> home.pauseSlide(t, barsUp = true) }
        pause.onClose = { _ -> home.pauseSlide(0f, barsUp = true) }
        pause.onPick = { s -> did += "pick:${s.key}" }
        return Stage(root, pause, did)
    }

    private fun settle(ms: Long = 900) { var t = 0L; while (t < ms) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper(); t += 16 } }
    private fun shot(root: View, w: Int = W, h: Int = H): Bitmap {
        ShadowLooper.idleMainLooper()
        root.draw(Canvas(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)))
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.rgb(12, 12, 16)); root.draw(c)
        return b
    }
    private fun save(b: Bitmap, name: String) {
        val d = out ?: return
        d.mkdirs()
        File(d, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun doc(fight: Boolean = false) = JSONObject("""{"type":"gwin","v":"w1","why":"login","row":"radial",
        "cols":{"collections":24,"time":25},"x":{"time":27},"has":{"collections":true,"time":true,"tracking":true},"shown":{},
        "trk":{"x":900,"y":80,"w":20,"h":20},"fight":$fight}""")

    private fun flow(p: HomePauseView): HomePauseModel.Flow =
        HomePauseView::class.java.getDeclaredField("flow").apply { isAccessible = true }.get(p) as HomePauseModel.Flow
    private fun act(p: HomePauseView, a: HomePauseModel.Act) =
        HomePauseView::class.java.getDeclaredMethod("act", HomePauseModel.Act::class.java).apply { isAccessible = true }.invoke(p, a)
    private fun line(p: HomePauseView): String? = HomePauseView::class.java.getDeclaredField("line").apply { isAccessible = true }.get(p) as String?

    @Test fun theWheelsGameWindowsLitGreyInAFightAndPicked() {
        // no document yet (an older add-on): greyed with the update line
        val s0 = stage()
        s0.pause.open(byStart = false); settle()
        s0.pause.preview({ turn(-1) })
        s0.root.invalidate(); shot(s0.root)
        // the 1610 merge: Collections is OUR room since feat/collections-room (lit with or without the document); the game's windows on
        // page 1 are the Shop (feat/shop-slice) and Minimap Settings, so their checks stand in for the old Collections window's
        assertTrue("Collections is our room: lit", flow(s0.pause).slices()[HomePauseModel.fromGame(7)]!!.enabled)
        assertFalse("no gwin yet: the Shop greyed", flow(s0.pause).slices()[HomePauseModel.fromGame(2)]!!.enabled)
        save(shot(s0.root), "w0_page1_older_addon.png")

        // the document: lit
        val s = stage()
        s.pause.onGameWinDoc(shopDoc())
        s.pause.open(byStart = false); settle()
        s.pause.preview({ turn(-1) })
        shot(s.root)
        val f = flow(s.pause)
        assertTrue("the Shop lit", f.slices()[HomePauseModel.fromGame(2)]!!.enabled)
        assertTrue("Minimap Settings lit", f.slices()[HomePauseModel.fromGame(6)]!!.enabled)
        save(shot(s.root), "w1_page1_collections_minimap.png")
        s.pause.preview({ turn(2) })                                     // page 3 (RIGHT)
        shot(s.root)
        assertTrue("Clock lit", flow(s.pause).slices()[HomePauseModel.fromGame(0)]!!.enabled)
        save(shot(s.root), "w2_page3_clock.png")
        // a pick with no pad here: the tap cannot go, the wheel stays and says so
        s.pause.preview({ turn(-2) })
        act(s.pause, flow(s.pause).touch(HomePauseModel.fromGame(2)))
        assertTrue(s.pause.isOpen)
        assertEquals(GameWindows.NO_ADDON_LINE, line(s.pause))

        // a fight: the Shop says "After the fight", the wheel stays; the Clock stays lit
        val sf = stage(fight = true)
        sf.pause.onGameWinDoc(shopDoc(fight = true))
        sf.pause.open(byStart = false); settle()
        sf.pause.preview({ turn(-1) })
        shot(sf.root)
        act(sf.pause, flow(sf.pause).touch(HomePauseModel.fromGame(2)))
        assertTrue("the wheel stays", sf.pause.isOpen)
        assertEquals("After the fight", line(sf.pause))
        assertTrue(sf.did.isEmpty())
        save(shot(sf.root), "w3_page1_fight_after_the_fight.png")
        sf.pause.preview({ turn(2) })
        shot(sf.root)
        assertTrue("the Clock opens in fights", flow(sf.pause).slices()[HomePauseModel.fromGame(0)]!!.enabled)
    }

    // ---------------------------------------------------------------- feat/shop-slice (the user, 2026-12-08: "make the shop button link
    // to the shop menu on the top screen"): page 1's Shop lit (Radial.lua r33's gwin w2), greyed with the game's reason, and in a fight

    private fun shopDoc(fight: Boolean = false, has: Boolean = true, off: String = "") = JSONObject("""{"type":"gwin","v":"w2","why":"login",
        "row":"radial","cols":{"collections":24,"time":25,"store":28},"x":{"time":27},
        "has":{"collections":true,"time":true,"tracking":true${if (has) ""","store":true""" else ""}},"shown":{},$off
        "trk":{"x":900,"y":80,"w":20,"h":20},"fight":$fight}""")

    @Test fun theWheelsShopLitGreyedAndInAFight() {
        val at = HomePauseModel.fromGame(2)                              // the game's slice 3 (N) on page 1
        val s = stage()
        s.pause.onGameWinDoc(shopDoc())
        s.pause.open(byStart = false); settle()
        s.pause.preview({ turn(-1) })
        shot(s.root)
        val f = flow(s.pause)
        assertEquals("store", f.slices()[at]?.key)
        assertTrue("Shop lit", f.slices()[at]!!.enabled)
        // the stick on the Shop: lit and pointed, as the player sees it before letting go
        s.pause.preview({ vector(0.0, 1.0, 0L) })
        shot(s.root)
        save(shot(s.root), "s1_page1_shop_lit.png")
        // a pick with no pad here: the tap cannot go, the wheel stays and says so
        act(s.pause, f.touch(at))
        assertTrue(s.pause.isOpen)
        assertEquals(GameWindows.NO_ADDON_LINE, line(s.pause))

        // the game says the Shop is unavailable (its own words on the line)
        val so = stage()
        so.pause.onGameWinDoc(shopDoc(has = false, off = """"off":{"store":"unavailable"},"offt":{"store":"The Shop is currently unavailable."},"""))
        so.pause.open(byStart = false); settle()
        so.pause.preview({ turn(-1) })
        shot(so.root)
        assertFalse(flow(so.pause).slices()[at]!!.enabled)
        act(so.pause, flow(so.pause).touch(at))
        assertEquals("The Shop is currently unavailable.", line(so.pause))
        assertTrue(so.did.isEmpty())
        save(shot(so.root), "s2_page1_shop_unavailable.png")

        // a fight: "After the fight", the wheel stays
        val sf = stage(fight = true)
        sf.pause.onGameWinDoc(shopDoc(fight = true))
        sf.pause.open(byStart = false); settle()
        sf.pause.preview({ turn(-1) })
        shot(sf.root)
        act(sf.pause, flow(sf.pause).touch(at))
        assertTrue(sf.pause.isOpen)
        assertEquals("After the fight", line(sf.pause))
        save(shot(sf.root), "s3_page1_shop_fight.png")
    }

    // ---------------------------------------------------------------- the chooser's Mounts tab

    private val map = """{"type":"padmap","v":"m217","m":{"page":1,"pages":3,
        "sets":[{"set":1,"slots":[{"pos":1,"s":1,"kind":"spell","id":403,"i":136048,"n":"Lightning Bolt"},{"pos":4,"s":4,"kind":"none"}]}],
        "commands":[{"key":"TARGETNEARESTENEMY","n":"Target Nearest Enemy","i":132212,"made":true,"b":"/targetenemy"}],
        "binds":[{"key":"JUMP","n":"Jump","i":135992}],
        "mounts":[{"id":6,"n":"Brown Horse","i":132261},{"id":7,"n":"Swift Gryphon","i":132265},{"id":9,"n":"Black Stallion","i":132264}],
        "items":[{"id":6948,"n":"Hearthstone","i":134414}],
        "macs":[{"n":"Bravo","i":134400}]}}"""

    private fun ctl(list: String, id: String?, row: Int = 1, tabs: Boolean = false, v: String = "p67", xo: String = ""): PadMapModel.Ctl {
        val ch = JSONObject().put("list", list).put("row", row).put("tabs", tabs)
        id?.let { ch.put("id", it) }
        val c = JSONObject("""{"on":true,"focus":"buttons","set":1,"shown":1,"pos":4,"page":1,"view":"normal","top":"normal","lay":"swap",
            "tcur":1}""").put("chooser", ch).put("xo", xo)
        return PadMapModel.parseCtl(JSONObject().put("type", "padtabctl").put("v", v).put("c", c))!!
    }

    @Test fun theChooserHasItsOwnMountsTab() {
        val w = 1240; val h = 960
        val v = ControllerView(app, { true })
        v.update(SpellsModel.parse(JSONObject(ChooserGridShotsTest.BOOK))!!)
        v.onPadMap(PadMapModel.parse(JSONObject(map))!!)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        v.onPadTabCtl(ctl("mounts", "m:7", 2))
        save(shot(v, w, h), "c1_chooser_mounts_tab.png")
        assertEquals("mounts", v.page().chooserTab())
        val gaps = PadTabPage::class.java.getDeclaredField("cGaps").apply { isAccessible = true }.get(v.page()) as UiKit.TabGaps
        assertEquals("six tabs (p67)", 6, gaps.rects.size)
        v.onPadTabCtl(ctl("mounts", null, 1, tabs = true))
        save(shot(v, w, h), "c2_chooser_mounts_on_tabs.png")
        v.onPadTabCtl(ctl("extra", "h:cmd", 1, xo = "cmd,bind,item"))
        save(shot(v, w, h), "c3_chooser_extra_no_mounts.png")
        // an older add-on (p66): five tabs, Mounts still Extra's category
        v.onPadTabCtl(ctl("extra", "h:cmd", 1, v = "p66", xo = "mount"))
        shot(v, w, h)
        val gaps2 = PadTabPage::class.java.getDeclaredField("cGaps").apply { isAccessible = true }.get(v.page()) as UiKit.TabGaps
        assertEquals("an older add-on: five tabs", 5, gaps2.rects.size)
        save(shot(v, w, h), "c4_older_addon_extra_mounts.png")
    }
}

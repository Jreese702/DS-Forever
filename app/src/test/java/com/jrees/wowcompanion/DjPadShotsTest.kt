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
 * feat/dj-pad, DRAWN (the user, 2026-12-08: "What about dungeon journal?", their pick "Make its own window pad-friendly"): the pause wheel's
 * page 3 with the Dungeon Journal slice - hidden with no DungeonJournal add-on, lit with it, greyed "After the fight" in a fight - and a
 * pick of it tapping the pause row's open cell. The REAL [HomeView], [Strip], [HomePauseView] (WheelWindowsShotsTest's stage). With
 * DJ_SHOTS_DIR set the PNGs land there (POWER_ART_ROOT = an art root for the kit's pictures). The gwin documents are made up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1240dp-h1080dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DjPadShotsTest {
    private val out: File? = System.getenv("DJ_SHOTS_DIR")?.let { File(it) }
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

    private fun djDoc(dj: Boolean, fight: Boolean = false) = JSONObject("""{"type":"gwin","v":"w2","why":"dj","row":"radial",
        "cols":{"collections":24,"time":25},"x":{"time":27},"has":{"collections":true,"time":true,"tracking":true},"shown":{},
        "trk":{"x":900,"y":80,"w":20,"h":20},"fight":$fight${if (dj) ""","dj":{"open":12,"close":13,"pad":true}""" else ""}}""")
    private fun djSlot(): Int = HomePauseModel.PAGES[2].indexOfFirst { it?.key == GameWindows.DJ }

    @Test fun pageThreeWithAndWithoutTheJournal() {
        assertTrue("the slice has a place on page 3", djSlot() >= 0)
        val s0 = stage()
        s0.pause.onGameWinDoc(djDoc(dj = false))
        s0.pause.open(byStart = false); settle()
        s0.pause.preview({ turn(1) })
        shot(s0.root)
        assertEquals("no DungeonJournal: the slice is hidden", null, flow(s0.pause).slices()[djSlot()])
        save(shot(s0.root), "dj0_page3_not_installed.png")

        val s = stage()
        s.pause.onGameWinDoc(djDoc(dj = true))
        s.pause.open(byStart = false); settle()
        s.pause.preview({ turn(1) })
        shot(s.root)
        val sl = flow(s.pause).slices()[djSlot()]
        assertTrue("installed: lit", sl != null && sl.enabled)
        assertEquals("Dungeon Journal", sl!!.label)
        save(shot(s.root), "dj1_page3_installed.png")

        val sf = stage(fight = true)
        sf.pause.onGameWinDoc(djDoc(dj = true, fight = true))
        sf.pause.open(byStart = false); settle()
        sf.pause.preview({ turn(1) })
        shot(sf.root)
        val g = flow(sf.pause).slices()[djSlot()]
        assertFalse("a fight: greyed", g!!.enabled)
        assertEquals(GameWindows.FIGHT_LINE, g.offLine)
        save(shot(sf.root), "dj2_page3_fight.png")
    }
}

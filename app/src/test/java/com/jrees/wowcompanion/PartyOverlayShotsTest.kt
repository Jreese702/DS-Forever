package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import android.view.MotionEvent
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
 * THE APP'S PARTY OVERLAY ON THE TOP SCREEN (PartyOverlay; the user's picks 2026-12-07: "The overlay draws them", "Show where
 * uncovered"). A stand-in for the game's top screen - the add-on's own party rows under the HUD, split round the swirl, each with its
 * name, level and its HP / mana bars - and over it the overlay's REAL windows (SinglePartyFrames in SinglePlayStage's fake shell): the
 * gold ring round the pick, the LB glyphs, the chevron by your target, the bars untouched (the game's show through). Then a Bags pod over
 * the game (Party mode paused): the row it covers fades out, the uncovered ones stay and still take touch; a Quests pod covers them all.
 * The checks run always; the pictures only when PARTY_OVERLAY_SHOTS is set.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PartyOverlayShotsTest {
    private val out: File? = System.getenv("PARTY_OVERLAY_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()

    private val HP_GREEN = Color.rgb(30, 220, 30)
    private val MP_BLUE = Color.rgb(40, 90, 230)

    @Before fun up() {
        System.getenv("HOME_LAYOUT_ART")?.let { root -> ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
        Settings.init(app); Tr.init(app)
        PartyOverlay.Live.clear()
    }
    @After fun down() { PartyOverlay.Live.clear(); PartyModel.live.javaClass.getDeclaredField("party").apply { isAccessible = true }.set(PartyModel.live, null) }

    private fun box(x: Int, y: Int, w: Int, h: Int) = JSONObject().put("x", x).put("y", y).put("w", w).put("h", h)
    private fun row(u: String, x: Int, y: Int) = JSONObject().put("u", u).put("f", box(x, y, 300, 47))
        .put("hp", box(x + 76, y + 20, 194, 18)).put("mp", box(x + 76, y + 40, 194, 7))
    /** three members under the HUD as the Hub lays them in single screen mode: party1 alone on the first row (left of the swirl), then
     *  party2 left / party3 right */
    private fun geoDoc() = JSONObject().put("type", "pfgeo").put("v", "hub96").put("on", 1).put("W", 1920).put("H", 1080)
        .put("r", JSONArray().put(row("party1", 596, 950)).put(row("party2", 596, 1014)).put(row("party3", 1024, 1014))).put("tg", "party2")

    private val roster = listOf(
        """{"u":"player","i":0,"n":"Korvash","c":"SHAMAN","role":"HEALER","pt":"MANA","lv":20,"dead":false,"off":false,"col":"ff0070dd"}""",
        """{"u":"party1","i":1,"n":"Brannoc","c":"WARRIOR","role":"TANK","pt":"RAGE","lv":21,"dead":false,"off":false,"col":"ffc69b6d"}""",
        """{"u":"party2","i":2,"n":"Seraphine","c":"MAGE","role":"DAMAGER","pt":"MANA","lv":20,"dead":false,"off":false,"col":"ff3fc7eb"}""",
        """{"u":"party3","i":3,"n":"Tamsin","c":"ROGUE","role":"DAMAGER","pt":"ENERGY","lv":20,"dead":false,"off":false,"col":"fffff468"}""")
    private fun partyDoc(aside: String? = null): JSONObject {
        val m = JSONArray(); for (r in roster) m.put(JSONObject(r))
        val p = JSONObject().put("on", true).put("box", 2).put("fight", false).put("grp", true).put("sel", "bound").put("m", m)
        if (aside != null) p.put("aside", aside)
        return JSONObject().put("type", "party").put("v", "m225").put("rs", 1).put("p", p)
    }

    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }

    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }

    /** the game's top screen as a stand-in: a dusk field, the HUD's bars, the add-on's own party rows (name, level, HP / mana bars) */
    private fun game(c: Canvas, g: PartyOverlay.Geo, names: Map<String, String>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, 1080f, Color.rgb(64, 84, 104), Color.rgb(46, 58, 38), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 1920f, 1080f, p); p.shader = null
        // the HUD's own bars over the rows (Trail's)
        p.color = Color.argb(220, 20, 16, 12); c.drawRect(820f, 890f, 1100f, 930f, p)
        p.color = HP_GREEN; c.drawRect(824f, 894f, 1060f, 912f, p)
        p.color = MP_BLUE; c.drawRect(824f, 916f, 1040f, 926f, p)
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15f; color = Color.WHITE; setShadowLayer(2f, 1f, 1f, Color.BLACK) }
        for (r in g.rows) {
            p.color = Color.argb(235, 16, 14, 12); c.drawRect(r.hp.l - 3f, r.hp.t - 3f, r.hp.r + 3f, r.mp.b + 3f, p)
            p.color = HP_GREEN; c.drawRect(r.hp.l.toFloat(), r.hp.t.toFloat(), r.hp.l + r.hp.w * 0.72f, r.hp.b.toFloat(), p)
            p.color = Color.rgb(40, 34, 28); c.drawRect(r.hp.l + r.hp.w * 0.72f, r.hp.t.toFloat(), r.hp.r.toFloat(), r.hp.b.toFloat(), p)
            p.color = MP_BLUE; c.drawRect(r.mp.l.toFloat(), r.mp.t.toFloat(), r.mp.l + r.mp.w * 0.55f, r.mp.b.toFloat(), p)
            p.color = Color.argb(240, 15, 13, 12); c.drawRect(r.hp.l - 32f, r.hp.t.toFloat(), r.hp.l - 6f, r.hp.b.toFloat(), p)
            c.drawText("20", r.hp.l - 27f, r.hp.b - 3f, t)
            c.drawText(names[r.unit] ?: r.unit, r.hp.l + 2f, r.hp.t - 4f, t)
        }
    }

    private fun shot(name: String, screen: FrameLayout, g: PartyOverlay.Geo, extra: (Canvas) -> Unit = {}): Bitmap {
        val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        game(c, g, mapOf("party1" to "Brannoc", "party2" to "Seraphine", "party3" to "Tamsin"))
        extra(c)
        lay(screen, 1920, 1080)
        screen.draw(c)
        out?.let { d -> File(d, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
        return b
    }

    private fun near(a: Int, b: Int, tol: Int = 12) = Math.abs(Color.red(a) - Color.red(b)) <= tol && Math.abs(Color.green(a) - Color.green(b)) <= tol &&
        Math.abs(Color.blue(a) - Color.blue(b)) <= tol

    @Test fun theOverlayOverTheGamesRows() {
        val screen = FrameLayout(app)
        val shell = SinglePlayStage.FakeShell(app, screen, 1920, 1080)
        val pf = SinglePartyFrames(app, shell)
        val taps = ArrayList<Int>()
        pf.onTap = { taps.add(it) }
        PartyModel.live.onParty(PartyModel.parseParty(partyDoc())!!, true, System.currentTimeMillis())
        PartyOverlay.Live.onDoc(geoDoc())
        val g = PartyOverlay.Live.geo!!
        pf.sync(true, g, PartyModel.live.party, null, 0L)
        settle()
        assertTrue(pf.up)
        assertEquals("a window a row, nothing else", setOf("pf1", "pf2", "pf3"), shell.subs.keys)
        for (i in 0..2) assertTrue("row ${i + 1} shown and touchable", pf.shown(i) && shell.subs.getValue("pf${i + 1}").on && shell.subs.getValue("pf${i + 1}").touch)
        assertEquals(PartyOverlay.window(g.rows[0]).let { intArrayOf(it.l, it.t, it.r, it.b).toList() }, shell.subs.getValue("pf1").bounds.toList())
        assertTrue("the pick ring on party1 only", pf.views[0].pick && !pf.views[1].pick && !pf.views[2].pick)
        assertTrue("the chevron by your target (party2)", pf.views[1].target && !pf.views[0].target)
        assertTrue("LB glyphs from the game's binding (party1 = D-pad Up)", pf.views[0].glyph == "gen_up")
        val b = shot("party_overlay_play", screen, g)
        val r1 = g.rows[0]
        // the game's own bars show through: every pixel inside them is the game's
        for (x in listOf(r1.hp.l + 4, r1.hp.l + 60, r1.hp.l + 120)) assertTrue("HP bar pixel at $x is the game's", near(b.getPixel(x, r1.hp.t + 9), HP_GREEN))
        assertTrue("the power bar too", near(b.getPixel(r1.mp.l + 20, r1.mp.t + 3), MP_BLUE))
        // the gold ring round party1's bars
        val ringY = r1.bars.t - PartyOverlay.RING_OUT.toInt()
        val gold = b.getPixel(r1.hp.l + 100, ringY)
        assertTrue("the gold ring above party1's bars ($ringY): ${Integer.toHexString(gold)}", Color.red(gold) > 200 && Color.green(gold) > 160 && Color.blue(gold) < 90)
        // the white chevron right of party2's HP bar
        val r2 = g.rows[1]
        val cv = b.getPixel(r2.hp.r + PartyOverlay.CHEV_DX.toInt() + 7, (r2.hp.t + r2.hp.b) / 2)
        assertTrue("the chevron by party2: ${Integer.toHexString(cv)}", Color.red(cv) > 200 && Color.green(cv) > 200 && Color.blue(cv) > 200)
        // a tap on party3's row = its pick cell (3)
        val v = pf.views[2]
        val now = SystemClock.uptimeMillis()
        v.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 40f, 30f, 0))
        v.dispatchTouchEvent(MotionEvent.obtain(now, now + 60, MotionEvent.ACTION_UP, 40f, 30f, 0))
        assertEquals(listOf(3), taps)
    }

    @Test fun aPodPausesAndCoversOnlyWhatItCovers() {
        val screen = FrameLayout(app)
        val shell = SinglePlayStage.FakeShell(app, screen, 1920, 1080)
        val pf = SinglePartyFrames(app, shell)
        PartyModel.live.onParty(PartyModel.parseParty(partyDoc())!!, true, System.currentTimeMillis())
        PartyOverlay.Live.onDoc(geoDoc())
        val g = PartyOverlay.Live.geo!!
        pf.sync(true, g, PartyModel.live.party, null, 0L)
        settle()
        // Bags opens: Party mode paused (the router aside for the pod), the overlay stays where the pod does not reach
        PartyModel.live.onParty(PartyModel.parseParty(partyDoc(aside = "room"))!!, true, System.currentTimeMillis())
        pf.sync(true, g, PartyModel.live.party, Room.BAGS, SinglePod.fadeMs(null, Room.BAGS, null, out = true))
        settle(40)
        assertTrue("paused, still up", pf.up && PartyModel.live.party?.onLive == false)
        assertTrue("party1 and party2 (left of the swirl) stay, touchable", pf.shown(0) && pf.shown(1) && shell.subs.getValue("pf1").touch)
        assertFalse("party3 (its glyph slot under the swirl hub the Bags pod keeps in the band) faded out and gone", pf.shown(2) || shell.subs.getValue("pf3").on)
        assertFalse("the paused ring drawn softer", pf.views[0].live)
        shot("party_overlay_bags_pod", screen, g) { c ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(205, 18, 22, 30) }
            for (s in PartyOverlay.podCover(Room.BAGS, 1920, 1080)) c.drawRoundRect(s.l.toFloat(), s.t.toFloat(), s.r.toFloat(), s.b.toFloat(), 14f, 14f, p)
        }
        // Quests: the ring of rooms in the band covers every row
        pf.sync(true, g, PartyModel.live.party, Room.QUESTS, SinglePod.fadeMs(Room.BAGS, Room.QUESTS, null, out = true))
        settle(40)
        assertFalse("Quests: every row under the band's ring", (0..2).any { pf.shown(it) })
        // the pod closes: all back
        PartyModel.live.onParty(PartyModel.parseParty(partyDoc())!!, true, System.currentTimeMillis())
        pf.sync(true, g, PartyModel.live.party, null, SinglePod.fadeMs(Room.QUESTS, null, null, out = false))
        settle(40)
        assertTrue("the pod gone: every row back", (0..2).all { pf.shown(it) } && pf.views.all { it.alpha == 1f })
        // the docks go (a menu, a panel): the overlay with them
        pf.sync(false, g, PartyModel.live.party, null, 0L)
        assertFalse(pf.up || shell.subs.values.any { it.on })
        // two screens / Party mode off: none
        PartyOverlay.Live.onDoc(JSONObject().put("type", "pfgeo").put("v", "hub96"))
        pf.sync(true, PartyOverlay.Live.geo, PartyModel.live.party, null, 0L)
        assertFalse(pf.up)
    }
}

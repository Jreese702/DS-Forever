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
 * BUTTON MODES, THE REAL RENDERS (feat/button-modes: PadMap m226, Book b101; the user, 2026-12-06: "Each of these settings should be on
 * the button menu on the right in the controller menu for each button"): the Controller room's three chips under the Hold row - the main
 * action On press / On release, the second action Hold / Double tap, the time (the hold's, or the double tap's window) - for a place
 * with a hold spell; none without one; greyed in a fight. A finger on a chip sends Book's fourth-page code 37 and the next value, and
 * the room shows it at once. HOLD_SHOTS_DIR: the renders are saved there (bm*.png).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ButtonModesShotsTest {
    private val out: File? = System.getenv("HOLD_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val w = 1240
    private val h = 960

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        HomeSettings.init(app); CastSettings.init(app)
        CastSettings.holdTime = CastSettings.HoldTime.NORMAL
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }
    @After fun down() { Tr.setChoice(app, "auto") }

    private val book = """{"type":"spells","v":"s9","s":{"lines":[{"k":1,"n":"General","i":136048},{"k":2,"n":"Restoration","i":136052}],
        "items":[{"n":"Healing Wave","t":1,"id":331,"a":331,"sl":1,"ln":2,"i":136052},{"n":"Lightning Bolt","t":1,"id":403,"a":403,"sl":2,"ln":2,"i":136048},
        {"n":"Chain Heal","t":1,"id":1064,"a":1064,"sl":3,"ln":2,"i":136042},{"n":"Chain Lightning","t":1,"id":421,"a":421,"sl":4,"ln":2,"i":136015}],
        "win":{"croom":5,"open":0,"close":1,"bfon":12,"bfoff":13}}}"""

    /** the bare A (the game's Jump) hold Lightning Shield; LT + A Lightning Bolt, hold Chain Lightning ([ltA]'s settings); LT + Y
     *  Healing Wave, hold Chain Heal, its own hold time 5 looks (0.8 s); LT + X Lesser Healing Wave, no hold */
    private fun padmap(ltA: JSONObject? = null, combat: Boolean = false): JSONObject {
        fun h(n: String, id: Int, i: Int) = JSONObject().put("n", n).put("id", id).put("i", i)
        val sets = JSONArray()
        for (set in 1..4) {
            val a = JSONArray()
            for (p in 1..8) a.put(JSONObject().put("pos", p).put("kind", if (set == 1 && p >= 5) "fixed" else "none").put("s", (set - 1) * 12 + p))
            when (set) {
                1 -> a.put(7, JSONObject().put("pos", 8).put("kind", "fixed").put("n", "Jump").put("h", h("Lightning Shield", 324, 136051)))
                2 -> {
                    a.put(4, JSONObject().put("pos", 5).put("s", 17).put("kind", "spell").put("n", "Lesser Healing Wave").put("id", 8004).put("i", 136043))
                    a.put(5, JSONObject().put("pos", 6).put("s", 18).put("kind", "spell").put("n", "Healing Wave").put("id", 331).put("i", 136052)
                        .put("h", h("Chain Heal", 1064, 136042).put("hn", 5)))
                    val hb = h("Chain Lightning", 421, 136015)
                    ltA?.keys()?.forEach { k -> hb.put(k, ltA.get(k)) }
                    a.put(7, JSONObject().put("pos", 8).put("s", 20).put("kind", "spell").put("n", "Lightning Bolt").put("id", 403).put("i", 136048).put("h", hb))
                }
            }
            sets.put(JSONObject().put("set", set).put("slots", a))
        }
        val m = JSONObject().put("page", 1).put("pages", 3).put("sets", sets).put("face", JSONObject().put("cc", true))
            .put("hold", JSONObject().put("on", true)).put("combat", combat)
        return JSONObject().put("type", "padmap").put("v", "m226").put("m", m)
    }

    private fun ctl(view: String, set: Int, pos: Int): PadMapModel.Ctl {
        val top = PadMapModel.topOf(view)
        val c = JSONObject().put("on", true).put("view", view).put("top", top).put("focus", "buttons").put("pos", pos)
            .put("tcur", PadMapModel.TABS.indexOf(top) + 1).put("set", set).put("shown", set).put("lay", "swap").put("cbpn", 0).put("cbps", 1)
        return PadMapModel.parseCtl(JSONObject().put("type", "padtabctl").put("v", "p68").put("c", c))!!
    }

    private val cells = ArrayList<List<Pair<String, Int>>>()
    private fun room(ltA: JSONObject? = null, combat: Boolean = false): ControllerView {
        val v = ControllerView(app, { c -> cells += c; true })
        v.update(SpellsModel.parse(JSONObject(book))!!)
        v.onPadMap(PadMapModel.parse(padmap(ltA, combat))!!)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        return v
    }

    private fun save(b: Bitmap, name: String) { out?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }
    private fun shot(v: View, name: String): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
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
    // the chips' row at 1240 x 960: x 780 .. 1184 (main 780-919, second 927-1066, time 1074-1184), y 514 .. 560
    private val chipY = 537f
    private val mainX = 849f
    private val secondX = 996f
    private val timeX = 1129f

    @Test fun theChips() {
        for (l in listOf("en", "es", "fr")) {
            lang(l)
            val sfx = if (l == "en") "" else "_$l"
            val plain = room(); plain.onPadTabCtl(ctl("normal", 2, 8)); shot(plain, "bm1_lt_a_release_hold_settings_time$sfx")
            val dbl = room(JSONObject().put("fm", "p").put("dt", 1).put("dw", 250))
            dbl.onPadTabCtl(ctl("normal", 2, 8)); shot(dbl, "bm2_lt_a_press_double_tap_250ms$sfx")
            if (l != "en") continue
            val v = room()
            v.onPadTabCtl(ctl("normal", 1, 8)); shot(v, "bm3_bare_a_jump_on_press")
            v.onPadTabCtl(ctl("normal", 2, 6)); shot(v, "bm4_lt_y_own_hold_time_0_8s")
            v.onPadTabCtl(ctl("normal", 2, 5)); shot(v, "bm5_lt_x_no_hold_no_chips")
            v.onPadTabCtl(ctl("combat", 2, 8)); shot(v, "bm6_lt_a_in_combat_tab_no_hold_entry")
            val fight = room(combat = true); fight.onPadTabCtl(ctl("normal", 2, 8)); shot(fight, "bm7_lt_a_in_a_fight_greyed")
        }
        lang("en")
    }

    @Test fun aFingerOnAChipSendsCode37AndTheNextValue() {
        val v = room(); v.onPadTabCtl(ctl("normal", 2, 8))
        val before = shot(v, "bm8_before_taps")
        touch(v, mainX, chipY)
        assertEquals("On release -> On press", listOf(PadMapModel.holdModeCells(ButtonModes.V_PRESS)), cells)
        touch(v, secondX, chipY)
        assertEquals("Hold -> Double tap", PadMapModel.holdModeCells(ButtonModes.V_DOUBLE), cells.last())
        touch(v, timeX, chipY)
        assertEquals("the double tap's window 0.3 s -> 0.35 s", PadMapModel.holdModeCells(ButtonModes.V_WINDOW_0 + 4), cells.last())
        val after = shot(v, "bm9_after_taps_echo_press_double_035")
        var diff = 0
        for (y in 512 until 562) for (x in 780 until 1184) if (before.getPixel(x, y) != after.getPixel(x, y)) diff++
        assertTrue("the chips show the new values at once ($diff px)", diff > 200)
        // the bare A's main is on the press as before: its chip steps to On release
        cells.clear()
        v.onPadTabCtl(ctl("normal", 1, 8)); shot(v, "bm10_bare_a")
        touch(v, mainX, chipY)
        assertEquals(listOf(PadMapModel.holdModeCells(ButtonModes.V_RELEASE)), cells)
        // a place with its own hold time steps from it (5 looks -> 6)
        cells.clear()
        v.onPadTabCtl(ctl("normal", 2, 6)); touch(v, timeX, chipY)
        assertEquals(listOf(PadMapModel.holdModeCells(ButtonModes.V_LOOKS_0 + 4)), cells)
        // no hold spell: no chips (nothing sent)
        cells.clear()
        v.onPadTabCtl(ctl("normal", 2, 5)); touch(v, timeX, chipY)
        assertTrue(cells.isEmpty())
    }

    @Test fun inAFightNothingIsSent() {
        val v = room(combat = true); v.onPadTabCtl(ctl("normal", 2, 8))
        touch(v, mainX, chipY); touch(v, timeX, chipY)
        assertTrue("not while in combat", cells.isEmpty())
    }
}

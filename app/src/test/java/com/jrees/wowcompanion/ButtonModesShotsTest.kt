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
 * BUTTON MODES, THE REAL RENDERS (feat/button-modes: PadMap m226, Book b101): a double tap's place says double tap wherever its hold is
 * named. feat/ctl-skill-gear moved the chips into each skill's own page (SkillGearShotsTest covers them there). HOLD_SHOTS_DIR: the
 * renders are saved there (bm*.png).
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
                4 -> a.put(7, JSONObject().put("pos", 8).put("s", 44).put("kind", "spell").put("n", "Lightning Bolt").put("id", 403).put("i", 136048)
                    .put("h", h("Chain Lightning", 421, 136015)))
            }
            sets.put(JSONObject().put("set", set).put("slots", a))
        }
        val m = JSONObject().put("page", 1).put("pages", 3).put("sets", sets).put("face", JSONObject().put("cc", true))
            .put("hold", JSONObject().put("on", true)).put("combat", combat)
        return JSONObject().put("type", "padmap").put("v", "m226").put("m", m)
    }

    private fun ctl(view: String, set: Int, pos: Int, focus: String = "buttons", mrow: Int = 0, holdChooser: Boolean = false): PadMapModel.Ctl {
        val top = PadMapModel.topOf(view)
        val c = JSONObject().put("on", true).put("view", view).put("top", top).put("focus", focus).put("pos", pos).put("mrow", mrow)
            .put("tcur", PadMapModel.TABS.indexOf(top) + 1).put("set", set).put("shown", set).put("lay", "swap").put("cbpn", 0).put("cbps", 1)
        if (holdChooser) c.put("focus", "chooser").put("chooser", JSONObject().put("list", "spells").put("row", 1).put("tabs", true).put("hold", true))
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
    /** the user, 2026-12-07: "If it set to tap then the button saying "bind hold" don't make sense. Make it consistent" - a place whose
     *  second action is Double tap says double tap wherever its hold is named: Y's button, the hold chooser's Clear (en / es / fr);
     *  Hold mode's words stay */
    @Test fun doubleTapPlacesSayDoubleTap() {
        fun differ(a: Bitmap, b: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Int {
            var n = 0
            for (y in y0 until y1) for (x in x0 until x1) if (a.getPixel(x, y) != b.getPixel(x, y)) n++
            return n
        }
        for (l in listOf("en", "es", "fr")) {
            lang(l)
            val sfx = if (l == "en") "" else "_$l"
            val hold = room(); hold.onPadTabCtl(ctl("normal", 2, 8)); val hb = shot(hold, "bm14_hold_bind_hold$sfx")
            val dbl = room(JSONObject().put("dt", 1)); dbl.onPadTabCtl(ctl("normal", 2, 8)); val db = shot(dbl, "bm15_double_tap_bind_double_tap$sfx")
            // Y's button (x 790 .. 1176, y 714 .. 794): its words
            assertTrue("$l: Y's button says double tap", differ(hb, db, 880, 720, 1170, 790) > 150)
            hold.onPadTabCtl(ctl("normal", 2, 8, holdChooser = true)); val hc = shot(hold, "bm16_hold_chooser_clear_hold$sfx")
            dbl.onPadTabCtl(ctl("normal", 2, 8, holdChooser = true)); val dc = shot(dbl, "bm17_double_tap_chooser_clear_double_tap$sfx")
            assertTrue("$l: the chooser's Clear says double tap", differ(hc, dc, 0, 160, w, h) > 150)
        }
        lang("en")
    }
}

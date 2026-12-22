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
import org.junit.Assert.assertFalse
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
 * B'S BACK ON A DOUBLE TAP, THE REAL RENDERS (PadMap m242, PadTabCtl p78; the user, 2026-12-14, on test 1667: "I want to be able to change
 * the B buttons back from hold to double tap as an option"; their picks "Cast B's spell at once" and "Fights and Party mode"). The
 * Controller room's In combat tab: B's gear page leads with its Back row - Hold | Double tap side by side, the window under it on a double
 * tap (the same look and windows as every other place's) - a finger sends Book b101's code 37 and the value; the pane's Hold row names
 * the gesture; Home's B binding wears the "2x" cue under the red swirl on a double tap (the holdmap's md bare:7); Party mode's page shows
 * B's Back read only (partycfg's bd); the launcher's half: HoldCast.parseModes / onMap take the bare B's double tap (no ring for B, Party
 * mode too). SKILL_GEAR_SHOTS: the renders are saved in its bdt/ folder.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BBackDtShotsTest {
    private val out: File? = System.getenv("SKILL_GEAR_SHOTS")?.let { File(it, "bdt").also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val w = 1240
    private val h = 960

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        HomeSettings.init(app); CastSettings.init(app)
        SkillAlert.reset()
        HoldCast.modes = emptyMap()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }
    @After fun down() { Tr.setChoice(app, "auto"); SkillAlert.reset(); HoldCast.modes = emptyMap() }

    private val book = """{"type":"spells","v":"s9","s":{"lines":[{"k":1,"n":"General","i":136048},{"k":2,"n":"Restoration","i":136052}],
        "items":[{"n":"Healing Wave","t":1,"id":331,"a":331,"sl":1,"ln":2,"i":136052},{"n":"Lightning Bolt","t":1,"id":403,"a":403,"sl":2,"ln":2,"i":136048}],
        "win":{"croom":5,"open":0,"close":1,"bfon":12,"bfoff":13}}}"""

    /** the base set's B with Earth Shock as its In combat binding, X / Y / A the game's; [bd] B's Back (the padmap's m242 `bd`) */
    private fun padmap(bd: JSONObject? = null, fight: Boolean = false): JSONObject {
        val sets = JSONArray()
        for (set in 1..4) {
            val a = JSONArray()
            for (p in 1..8) a.put(JSONObject().put("pos", p).put("kind", if (set == 1 && p >= 5) "fixed" else "none").put("s", (set - 1) * 12 + p))
            if (set == 1) {
                val b = JSONObject().put("pos", 7).put("kind", "fixed").put("n", "Back").put("bk", true)
                b.put("cf", JSONObject().put("n", "Earth Shock").put("id", 8042).put("i", 136026))
                if (bd != null) b.put("bd", bd)
                a.put(6, b)
            }
            sets.put(JSONObject().put("set", set).put("slots", a))
        }
        val m = JSONObject().put("page", 1).put("pages", 3).put("sets", sets).put("face", JSONObject().put("cc", true))
            .put("hold", JSONObject().put("on", true)).put("combat", fight).put("fight", fight)
        if (bd != null) m.put("bd", bd)
        return JSONObject().put("type", "padmap").put("v", "m242").put("m", m)
    }
    private val dt300 get() = JSONObject().put("dt", 1)

    private fun ctl(view: String, set: Int, pos: Int, v: String = "p78"): PadMapModel.Ctl {
        val top = PadMapModel.topOf(view)
        val c = JSONObject().put("on", true).put("view", view).put("top", top).put("focus", "buttons").put("pos", pos).put("mrow", 0)
            .put("tcur", PadMapModel.TABS.indexOf(top) + 1).put("set", set).put("shown", set).put("lay", "swap").put("cbpn", 0).put("cbps", 1)
        return PadMapModel.parseCtl(JSONObject().put("type", "padtabctl").put("v", v).put("c", c))!!
    }

    private val cells = ArrayList<List<Pair<String, Int>>>()
    private fun room(bd: JSONObject? = null): ControllerView {
        val v = ControllerView(app, { c -> cells += c; true })
        v.update(SpellsModel.parse(JSONObject(book))!!)
        v.onPadMap(PadMapModel.parse(padmap(bd))!!)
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
    // B's gear: the Press row's right end on the pane; the page's rows on the left page (the strip 250 .. 700): the Back row's choices at
    // y 250 .. 304 (its help line under), the window's from 328 (as SkillGearShotsTest's rows)
    private val gearX = 1155f
    private val pressGearY = 335f
    private fun segX(j: Int, n: Int): Float { val w = (450f - 6f * (n - 1)) / n; return 250f + j * (w + 6f) + w / 2f }
    private val row0Y = 277f
    private val row1Y = 250f + 78f + 27f
    private val backX = 982f
    private val backY = 875f

    @Test fun theModel() {
        val m = PadMapModel.parse(padmap(JSONObject().put("dt", 1).put("dw", 400)))!!
        assertTrue("the padmap's bd: B's Back on a double tap", m.bBackDt)
        assertEquals(400, ButtonModes.window(m.bBack))
        assertFalse("none: a Hold (as test 1667)", PadMapModel.parse(padmap())!!.bBackDt)
        assertFalse("a window kept on Hold: still a Hold", PadMapModel.parse(padmap(JSONObject().put("dw", 500)))!!.bBackDt)
        assertEquals(listOf(PadTabPage.ROW_BHOLD) + SkillAlert.ROWS, PadTabPage.sheetRows(1, hold = false, fight = true, b = true))
        assertEquals("p78: the window under the Back row on a double tap", listOf(PadTabPage.ROW_BHOLD, PadTabPage.ROW_BTIME) + SkillAlert.ROWS,
            PadTabPage.sheetRows(1, hold = false, fight = true, b = true, bDt = true))
        assertEquals(emptyList<String>(), PadTabPage.sheetRows(1, hold = false, fight = false, b = true, bDt = true))
        // the launcher: the bare B's md parsed (Home's ring off for it), never on a layer
        val md = HoldCast.parseModes(JSONObject("""{"type":"holdmap","on":true,"why":"on","b":"bare:7","md":{"bare:7":{"p":1,"d":1,"w":300}}}"""))
        assertEquals(HoldRelease.PlaceMode(true, true, 300L, null), md[HoldCast.key(0, 7)])
        assertNull(HoldCast.parseModes(JSONObject("""{"type":"holdmap","on":true,"md":{"rt:7":{"p":1,"d":1}}}"""))[HoldCast.key(2, 7)])
        // Party mode's page: partycfg's bd
        val cfg = PartyModel.parseCfg(JSONObject(cfgJson(true)))!!
        assertTrue(cfg.bDt)
        assertFalse(PartyModel.parseCfg(JSONObject(cfgJson(false)))!!.bDt)
    }

    @Test fun theLauncherKeepsBsDoubleTapInPartyMode() {
        // PadMap m242: in Party mode the holdmap says why "party" - its md (the bare B's alone) is read too, so no ring is drawn for B
        HoldCast.onMap(JSONObject("""{"type":"holdmap","v":"m242","on":true,"b":"bare:7","why":"party","cn":3,"ft":17,"md":{"bare:7":{"p":1,"d":1,"w":300}}}"""))
        assertTrue("Party mode: B's double tap known", HoldCast.modes[HoldCast.key(0, 7)]?.dbl == true)
        HoldCast.onMap(JSONObject("""{"type":"holdmap","v":"m242","on":true,"b":"bare:7","why":"on","cn":3,"ft":17,"md":{"bare:7":{"p":1,"d":1,"w":300}}}"""))
        assertTrue("a fight: known", HoldCast.modes[HoldCast.key(0, 7)]?.dbl == true)
        HoldCast.onMap(JSONObject("""{"type":"holdmap","v":"m242","on":true,"b":"bare:7","why":"on","cn":3,"ft":17}"""))
        assertTrue("Hold: none (B's ring as before)", HoldCast.modes.isEmpty())
        HoldCast.onMap(JSONObject("""{"type":"holdmap","v":"m242","why":"none"}"""))
    }

    /** the review of 1668: the pane's line under B's "Back to Home" keeps its end in es / fr (shrunk to fit, not cut) */
    @Test fun theGearLineFitsEveryLanguage() {
        val pd = UiKit.inkPaint(24f)
        for (l in listOf("en", "es", "fr")) {
            lang(l)
            val t = Tr.t(PadTabPage.B_BACK_GEAR)
            if (l != "en") assertFalse("$l: translated", t == PadTabPage.B_BACK_GEAR)
            val hint = PadTabPage.bGearHint(t, pd, w.toFloat())
            assertEquals("$l: the whole line (where to change it)", t, hint.text)
            assertTrue("$l: no smaller than the hints' least", hint.size >= PadTabPage.HOLD_HINT_MIN_PX)
        }
        val src = listOf(File("../companion/app/src/main/java/com/jrees/wowcompanion/PadTabPage.kt"),
            File("companion/app/src/main/java/com/jrees/wowcompanion/PadTabPage.kt")).first { it.canRead() }.readText()
        assertTrue("the pane draws it through bGearHint", src.contains("val bg = bGearHint(Tr.t(B_BACK_GEAR), pd, w)"))
        assertFalse("no plain cut of it left", src.contains("UiKit.fitEnd(Tr.t(B_BACK_GEAR)"))
        // the old locked row's words are gone (the app's and the es / fr files')
        assertFalse(src.contains("B_CANT_CHANGE"))
        for (l in listOf("es", "fr")) {
            val j = listOf(File("../companion/app/src/main/assets/companion/i18n/$l.json"), File("companion/app/src/main/assets/companion/i18n/$l.json"))
                .first { it.canRead() }.readText()
            assertFalse("$l: the old lock's words", j.contains("\"B's hold is always Back\"") || j.contains("\"Can't be changed\""))
            Tr.load(l, j); assertTrue("$l: the old add-ons' word", Tr.t(PadTabPage.B_DT_OLD, l) != PadTabPage.B_DT_OLD)
        }
    }

    /** the review of 1668: an add-on older than p78 refuses B's holdMode - B's Double tap is dim there and sends nothing (no pick that
     *  snaps back with no word); Hold stays as it is */
    @Test fun anOldAddOnKeepsBsDoubleTapDim() {
        for (l in listOf("en", "es", "fr")) {
            lang(l)
            val sfx = if (l == "en") "" else "_$l"
            cells.clear()
            // p78: no note over Back (the picture the old add-on's page is held against)
            val n = room()
            n.onPadTabCtl(ctl("combat", 1, 7))
            touch(n, gearX, pressGearY)
            val fresh = shot(n, "bdt12_b_page_new_addon$sfx")
            val v = room()
            v.onPadTabCtl(ctl("combat", 1, 7, v = "p77"))
            touch(v, gearX, pressGearY)
            val page = shot(v, "bdt10_b_page_old_addon$sfx")
            // the 1668 recheck (R3): the dim Double tap's reason stands over Back (as ZL + ZR's MODE_LTRT), not only after a finger
            assertTrue("$l: the standing note over Back", differ(fresh, page, 780, 730, 1184, 815) > 200)
            touch(v, segX(1, 2), row0Y)
            assertTrue("$l: p77: Double tap sends nothing", cells.isEmpty())
            // (R2) the finger's word is the old add-ons' one (not ZL + ZR's)
            assertEquals("$l: what it says", PadTabPage.B_DT_OLD, said(v))
            val shown = shot(v, "bdt11_b_page_old_addon_said$sfx")
            assertTrue("$l: it says why (in red)", differ(page, shown, 780, 730, 1184, 815) > 200)
            // (R1) the note stays on its own page: nothing over the spine / the left page or past the right page's edge
            for (b in listOf(page, shown)) {
                assertEquals("$l: the left page and the spine untouched", 0, differ(fresh, b, 0, 700, 775, 820))
                assertEquals("$l: past the right page", 0, differ(fresh, b, 1190, 700, w, 820))
            }
            if (l == "en") {
                // p78: the same finger sends code 37 then 4
                touch(n, segX(1, 2), row0Y)
                assertEquals(PadMapModel.holdModeCells(ButtonModes.V_DOUBLE), cells.last())
            }
        }
    }

    /** the 1668 recheck (R1): every note over the gear page's Back fits Back's width (404 px here) whole in en / es / fr - smaller or on
     *  two lines, never cut, "/reload" kept - and the page draws it through sheetNote at Back's width */
    @Test fun theNoteOverBackFitsItsPage() {
        val maxW = (w - 56f) - (740f + 40f)
        for (l in listOf("en", "es", "fr")) {
            lang(l)
            for (k in listOf(PadTabPage.B_DT_OLD, PadTabPage.MODE_LTRT, PadTabPage.SHEET_COMBAT_TAB, "Not while in combat")) {
                val t = Tr.t(k)
                if (l != "en" && k == PadTabPage.B_DT_OLD) assertFalse("$l: translated", t == k)
                val base = UiKit.inkPaint(22f)
                val nf = PadTabPage.sheetNote(t, base, maxW)
                val p = android.graphics.Paint(base).apply { textSize = nf.size }
                assertTrue("$l '$k': one or two lines", nf.lines.size in 1..2)
                for (line in nf.lines) assertTrue("$l '$line' fits ${p.measureText(line)} <= $maxW", p.measureText(line) <= maxW)
                assertEquals("$l '$k': whole, not cut", t, nf.lines.joinToString(" "))
                assertTrue("$l '$k': no smaller than the least", nf.size >= PadTabPage.SHEET_NOTE_MIN_PX)
                if (k == PadTabPage.B_DT_OLD) assertTrue("$l: /reload kept", nf.lines.last().contains("/reload"))
            }
        }
        val src = listOf(File("../companion/app/src/main/java/com/jrees/wowcompanion/PadTabPage.kt"),
            File("companion/app/src/main/java/com/jrees/wowcompanion/PadTabPage.kt")).first { it.canRead() }.readText()
        assertTrue("the page draws it at Back's width", src.contains("val nf = sheetNote(Tr.t(it), pw, act.width())"))
    }

    /** the page's last word (PadTabPage's flash) */
    private fun said(v: ControllerView): String? {
        val pg = ControllerView::class.java.getDeclaredField("page").apply { isAccessible = true }.get(v)
        return PadTabPage::class.java.getDeclaredField("flash").apply { isAccessible = true }.get(pg) as String?
    }

    @Test fun theRoom() {
        for (l in listOf("en", "es", "fr")) {
            lang(l)
            val sfx = if (l == "en") "" else "_$l"
            cells.clear()
            val v = room()
            v.onPadTabCtl(ctl("combat", 1, 7)); val pane = shot(v, "bdt1_pane_b_hold$sfx")
            touch(v, gearX, pressGearY)
            val hold = shot(v, "bdt2_b_page_back_hold$sfx")
            assertTrue("the gear opens B's page", differ(pane, hold, 60, 240, 700, 700) > 2000)
            if (l == "en") {
                touch(v, segX(0, 2), row0Y)
                assertTrue("Hold on Hold: nothing sent", cells.isEmpty())
                touch(v, segX(1, 2), row0Y)
                assertEquals("a finger on Double tap: code 37 then 4", PadMapModel.holdModeCells(ButtonModes.V_DOUBLE), cells.last())
                val dt = shot(v, "bdt3_b_page_double_tap_tapped")
                assertTrue("the page shows it at once (the echo: the lit choice, the window row)", differ(hold, dt, 60, 240, 700, 420) > 1500)
                touch(v, segX(4, 6), row1Y)
                assertEquals("the window 0.3 s -> 0.4 s", PadMapModel.holdModeCells(ButtonModes.V_WINDOW_0 + 5), cells.last())
                touch(v, backX, backY)
            }
            // the add-on says Double tap (its padmap's bd)
            val d = room(dt300)
            d.onPadTabCtl(ctl("combat", 1, 7)); val dpane = shot(d, "bdt4_pane_b_double_tap$sfx")
            assertTrue("the pane's Hold row names the double tap", differ(pane, dpane, 780, 400, 1184, 560) > 200)
            touch(d, gearX, pressGearY)
            val dpage = shot(d, "bdt5_b_page_back_double_tap$sfx")
            assertTrue("B's page: Double tap lit, its window row", differ(hold, dpage, 60, 240, 700, 420) > 1500)
            if (l == "en") {
                val n0 = cells.size
                touch(d, segX(0, 2), row0Y)
                assertEquals("Hold: code 37 then 3", n0 + 1, cells.size)
                assertEquals(PadMapModel.holdModeCells(ButtonModes.V_HOLD), cells.last())
            }
        }
    }

    /** Home's band in a fight (HomeView's wiring), B bound; [dt] the holdmap said B's Back is a double tap */
    private fun band(dt: Boolean, name: String): Bitmap {
        HoldCast.modes = if (dt) mapOf(HoldCast.key(0, 7) to HoldRelease.PlaceMode(true, true, 300L, null)) else emptyMap()
        val map = PadMapModel.parse(padmap(if (dt) dt300 else null, fight = true))!!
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

    @Test fun homeCue() {
        val hold = band(false, "bdt6_home_fight_b_back_hold")
        val dt = band(true, "bdt7_home_fight_b_back_double_tap_2x")
        assertTrue("the double tap's cue (2x beside the red swirl) differs from the Hold's", differ(hold, dt, 0, 0, 620, 240) > 40)
        val again = band(false, "bdt6b_home_fight_b_back_hold_again")
        assertEquals("Hold again: the Hold's picture (no cue)", 0, differ(hold, again, 0, 0, 620, 240))
    }

    private fun cfgJson(dt: Boolean) = """{"type":"partycfg","v":"m242","c":{
      "slots":{"a":{"id":331,"n":"Healing Wave","i":136052,"k":true,"d":true},
               "x":{"id":8004,"n":"Lesser Healing Wave","i":136043,"k":true,"d":true},
               "zla":null,"zlx":null,"zly":null,"zra":null,"zrx":null,"zry":null},
      "yc":null,"touch":null,"b":{"id":1064,"n":"Chain Heal","i":136042,"k":true},${if (dt) "\"bd\":{\"dt\":1}," else ""}
      "spells":[{"id":331,"n":"Healing Wave","i":136052},{"id":8004,"n":"Lesser Healing Wave","i":136043},{"id":1064,"n":"Chain Heal","i":136042}],
      "sy":{"on":false,"list":[],"known":[],"pick":{}},
      "pad":{"row":"party","pick":0,"on":10,"off":11,"focus":12,"menu":17,"resend":22,"pbsel":23,
             "pbops":{"remove":31,"up":32,"down":33,"add":34},"mdone":35,"ptab":{"row":"padtab","tab":26,"slot0":27,"none":37}}}}"""

    private fun partyShot(dt: Boolean, name: String): Bitmap {
        val cfg = PartyModel.parseCfg(JSONObject(cfgJson(dt)))!!
        val live = PartyModel.live
        live.onCfg(cfg, true)
        live.onParty(PartyModel.parseParty(JSONObject("""{"type":"party","v":"m242","rs":1,"p":{"on":true,"box":1,"fight":false,"grp":false,
            "sel":"bound","m":[{"u":"player","i":0,"n":"You","c":"SHAMAN","role":"HEALER","pt":"MANA","lv":20,"dead":false,"off":false}]}}"""))!!, true, 0L)
        try {
            GameUi.init(app); GameUi.setSwitch(GameUi.SW_PMODE, true)
            val v = ControllerView(app, onPadCells = { true })
            v.onPadTabCtl(PadMapModel.parseCtl(JSONObject("""{"type":"padtabctl","c":{"on":true,"view":"party","focus":"buttons","tcur":5,
                "ppos":7,"pfocus":"diam","pright":0,"pset":1}}"""))!!)
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(935, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, w, 935)
            return shot(v, name, w, 935)
        } finally {
            for ((n, x) in listOf("party" to null, "cfg" to null, "lastBox" to null, "currentParty" to false, "currentCfg" to false, "box" to 1)) {
                PartyModel.State::class.java.getDeclaredField(n).apply { isAccessible = true }.set(live, x)
            }
        }
    }

    @Test fun partyModeShowsIt() {
        val hold = partyShot(false, "bdt8_party_b_back_hold")
        val dt = partyShot(true, "bdt9_party_b_back_double_tap")
        assertTrue("Party mode's page names B's Back (read only): Hold / Double tap", differ(hold, dt, 780, 500, 1184, 700) > 200)
    }
}

package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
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
 * THE SKILL GEAR AND THE SKILL ALERT, THE REAL RENDERS (feat/ctl-skill-gear: PadTabCtl p71, PadMap m230, Book b108; the user,
 * 2026-12-09: "in the controller room I want to add a little settings gear next to each skill so that we can have more space for the
 * individual settings on both the main skill as well as the alternate (hold or double click) skills" and "in the combat version of
 * those skill settings, I want to add a skill alert"). The Press row and the Hold row each wear a gear; a gear opens that skill's page
 * (feat/button-modes' chips moved there; on the In combat tab the alert's six rows). A finger on a row sends Book's code 37 and the
 * value (the alert: 20 / 21 then the op); the controller's cursor is the add-on's (Ctl focus "modes" / "sheet"). SKILL_GEAR_SHOTS: the
 * renders are saved there (sg*.png; the alert's looks sa*.png).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SkillGearShotsTest {
    private val out: File? = System.getenv("SKILL_GEAR_SHOTS")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val w = 1240
    private val h = 960

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        HomeSettings.init(app); CastSettings.init(app)
        CastSettings.holdTime = CastSettings.HoldTime.NORMAL
        SkillAlert.reset()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }
    @After fun down() { Tr.setChoice(app, "auto"); SkillAlert.reset() }

    private val book = """{"type":"spells","v":"s9","s":{"lines":[{"k":1,"n":"General","i":136048},{"k":2,"n":"Restoration","i":136052}],
        "items":[{"n":"Healing Wave","t":1,"id":331,"a":331,"sl":1,"ln":2,"i":136052},{"n":"Lightning Bolt","t":1,"id":403,"a":403,"sl":2,"ln":2,"i":136048},
        {"n":"Chain Heal","t":1,"id":1064,"a":1064,"sl":3,"ln":2,"i":136042},{"n":"Chain Lightning","t":1,"id":421,"a":421,"sl":4,"ln":2,"i":136015}],
        "win":{"croom":5,"open":0,"close":1,"bfon":12,"bfoff":13}}}"""

    /** LT + A Lightning Bolt, hold Chain Lightning on both tabs ([ltA]'s settings on the Out of combat one; [al] its In-combat alerts);
     *  LT + X Lesser Healing Wave, no hold; LT + RT + A Lightning Bolt, hold Chain Lightning */
    private fun padmap(ltA: JSONObject? = null, combat: Boolean = false, al: JSONObject? = null, bBound: Boolean = false): JSONObject {
        fun h(n: String, id: Int, i: Int) = JSONObject().put("n", n).put("id", id).put("i", i)
        val sets = JSONArray()
        for (set in 1..4) {
            val a = JSONArray()
            for (p in 1..8) a.put(JSONObject().put("pos", p).put("kind", if (set == 1 && p >= 5) "fixed" else "none").put("s", (set - 1) * 12 + p))
            when (set) {
                1 -> a.put(7, JSONObject().put("pos", 8).put("kind", "fixed").put("n", "Jump").put("h", h("Lightning Shield", 324, 136051)))
                2 -> {
                    a.put(4, JSONObject().put("pos", 5).put("s", 17).put("kind", "spell").put("n", "Lesser Healing Wave").put("id", 8004).put("i", 136043))
                    val hb = h("Chain Lightning", 421, 136015)
                    ltA?.keys()?.forEach { k -> hb.put(k, ltA.get(k)) }
                    val o = JSONObject().put("pos", 8).put("s", 20).put("kind", "spell").put("n", "Lightning Bolt").put("id", 403).put("i", 136048)
                        .put("h", hb).put("hc", h("Lightning Shield", 324, 136051))
                    if (al != null) o.put("al", al)
                    a.put(7, o)
                }
                4 -> a.put(7, JSONObject().put("pos", 8).put("s", 44).put("kind", "spell").put("n", "Lightning Bolt").put("id", 403).put("i", 136048)
                    .put("h", h("Chain Lightning", 421, 136015)))
            }
            if (set == 1 && bBound) a.put(6, JSONObject().put("pos", 7).put("kind", "fixed").put("n", "Back").put("cf", h("Earth Shock", 8042, 136026)))
            sets.put(JSONObject().put("set", set).put("slots", a))
        }
        val m = JSONObject().put("page", 1).put("pages", 3).put("sets", sets).put("face", JSONObject().put("cc", true))
            .put("hold", JSONObject().put("on", true)).put("combat", combat)
        return JSONObject().put("type", "padmap").put("v", "m230").put("m", m)
    }

    private fun ctl(view: String, set: Int, pos: Int, focus: String = "buttons", mrow: Int = 0, sheet: Int = 0, srow: Int = 0, krow: Int = 0): PadMapModel.Ctl {
        val top = PadMapModel.topOf(view)
        val c = JSONObject().put("on", true).put("view", view).put("top", top).put("focus", focus).put("pos", pos).put("mrow", mrow)
            .put("tcur", PadMapModel.TABS.indexOf(top) + 1).put("set", set).put("shown", set).put("lay", "swap").put("cbpn", 0).put("cbps", 1)
        if (sheet > 0) c.put("sheet", sheet).put("srow", srow)
        if (krow > 0) c.put("krow", krow)
        return PadMapModel.parseCtl(JSONObject().put("type", "padtabctl").put("v", "p71").put("c", c))!!
    }

    private val cells = ArrayList<List<Pair<String, Int>>>()
    private fun room(ltA: JSONObject? = null, combat: Boolean = false, al: JSONObject? = null, bBound: Boolean = false): ControllerView {
        val v = ControllerView(app, { c -> cells += c; true })
        v.update(SpellsModel.parse(JSONObject(book))!!)
        v.onPadMap(PadMapModel.parse(padmap(ltA, combat, al, bBound))!!)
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
    private fun differ(a: Bitmap, b: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Int {
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) if (a.getPixel(x, y) != b.getPixel(x, y)) n++
        return n
    }

    // at 1240 x 960 (the pane x 780 .. 1184): the gears at the rows' right end (x 1126 .. 1184): the Press row's y 306 .. 364, the Hold
    // row's y 422 .. 480. The page's rows from y 364, 46 each (a 40 header before the alert's first); their chip x 994 .. 1184; Back y 819 .. 930
    private val gearX = 1155f
    private val pressGearY = 335f
    private val holdGearY = 451f
    /** feat/ctl-sheet-choices: choice [j] of [n] side by side on the left page (the strip 250 .. 700, 6 apart) */
    private fun segX(j: Int, n: Int): Float { val w = (450f - 6f * (n - 1)) / n; return 250f + j * (w + 6f) + w / 2f }
    /** row [i]'s choices' middle: from 250, a help line's rows (the button's, the alert's When) 78 high, the others 54, the alert's
     *  header 50 above its first row ([alertFrom]) */
    private fun rowY(i: Int, alertFrom: Int = Int.MAX_VALUE): Float {
        var y = 250f
        for (k in 0..i) {
            if (k == alertFrom) y += 50f
            if (k < i) y += if (k < alertFrom || k == alertFrom + 5) 78f else 54f
        }
        return y + 27f
    }
    /** the fourth colour swatch's middle (the strip 250 .. 700) */
    private val blueX = 250f + 3 * ((450f - 25f) / 6f + 5f) + (450f - 25f) / 12f
    private val backX = 982f
    private val backY = 875f

    @Test fun sheetRowsMatchTheAddOnsOrder() {
        assertEquals(listOf("main"), PadTabPage.sheetRows(1, hold = true, fight = false))
        assertEquals(listOf("second", "time"), PadTabPage.sheetRows(2, hold = true, fight = false))
        assertEquals(emptyList<String>(), PadTabPage.sheetRows(1, hold = false, fight = false))
        assertEquals(listOf("main") + SkillAlert.ROWS, PadTabPage.sheetRows(1, hold = true, fight = true))
        assertEquals(listOf("second", "time") + SkillAlert.ROWS, PadTabPage.sheetRows(2, hold = true, fight = true))
        assertEquals(SkillAlert.ROWS, PadTabPage.sheetRows(1, hold = false, fight = true))
        assertEquals(listOf("aon", "ast", "acol", "aint", "aspd", "atrig"), SkillAlert.ROWS)
    }

    @Test fun theGearsAndThePages() {
        for (l in listOf("en", "es", "fr")) {
            lang(l)
            val sfx = if (l == "en") "" else "_$l"
            val v = room(); v.onPadTabCtl(ctl("normal", 2, 8)); shot(v, "sg1_lt_a_gears$sfx")
            touch(v, gearX, pressGearY); shot(v, "sg2_press_page_out_of_combat$sfx")
            touch(v, backX, backY)
            touch(v, gearX, holdGearY); shot(v, "sg3_hold_page_out_of_combat$sfx")
            val c = room(al = JSONObject().put("m", JSONObject().put("st", 2).put("c", 2).put("i", 3).put("sp", 2))
                .put("a", JSONObject().put("st", 3).put("c", 4).put("i", 2).put("sp", 3).put("b", 1)))
            c.onPadTabCtl(ctl("combat", 2, 8)); shot(c, "sg4_in_combat_gears$sfx")
            touch(c, gearX, pressGearY); shot(c, "sg5_in_combat_press_page_alert_pulse_red$sfx")
            touch(c, backX, backY)
            touch(c, gearX, holdGearY); shot(c, "sg6_in_combat_hold_page_alert_buff_flash_blue$sfx")
        }
        lang("en")
        val v = room(); v.onPadTabCtl(ctl("normal", 2, 5)); shot(v, "sg7_lt_x_no_hold_no_gear")
        v.onPadTabCtl(ctl("combat", 2, 5)); shot(v, "sg8_lt_x_in_combat_press_gear_only")
    }

    @Test fun aFingerOnTheRowsSendsCode37() {
        val v = room(); v.onPadTabCtl(ctl("normal", 2, 8))
        val pane = shot(v, "sg9_before")
        touch(v, gearX, pressGearY)
        val page = shot(v, "sg10_press_page_open")
        assertTrue("the gear opens the page", differ(pane, page, 780, 260, 1184, 800) > 2000)
        assertTrue("a gear alone sends nothing", cells.isEmpty())
        touch(v, segX(0, 2), rowY(0))
        assertEquals("On release -> On press", listOf(PadMapModel.holdModeCells(ButtonModes.V_PRESS)), cells)
        touch(v, backX, backY)
        touch(v, gearX, holdGearY)
        touch(v, segX(1, 2), rowY(0))
        assertEquals("Hold -> Double tap", PadMapModel.holdModeCells(ButtonModes.V_DOUBLE), cells.last())
        touch(v, segX(3, 6), rowY(1))
        assertEquals("the double tap's window 0.3 s -> 0.35 s", PadMapModel.holdModeCells(ButtonModes.V_WINDOW_0 + 4), cells.last())
        shot(v, "sg11_hold_page_after_taps_double_035")
        touch(v, backX, backY)
        val back = shot(v, "sg12_back_to_the_pane")
        assertTrue("Back: the pane again", differ(pane, back, 780, 260, 1184, 400) < 2000)
    }

    /** feat/ctl-sheet-front (the user on test 1637, 2026-12-10: "The button settings menu stays open when returning to the controller
     *  menu on that button. It should close thay menu when you leave it" / "let's have it sit in front of the main controller buttons
     *  area"): the page covers the controller's picture, a tap there does nothing, and leaving the button closes it */
    @Test fun thePageCoversTheControllerAndClosesWhenLeft() {
        val v = room(); v.onPadTabCtl(ctl("normal", 2, 8))
        val pane = shot(v, "sg24_pane_before")
        touch(v, gearX, pressGearY)
        val page = shot(v, "sg25_page_over_the_controller")
        assertTrue("the controller's picture is covered (the left page changed)", differ(pane, page, 60, 300, 700, 700) > 2000)
        touch(v, 200f, 520f)                                                     // the left page under the rows, where the D-pad was
        assertTrue("a tap on the covered controller (between the rows) sends nothing", cells.isEmpty())
        assertTrue("and the page stays", differ(page, shot(v, "sg_tmp"), 60, 260, 1184, 800) < 200)
        v.onPadTabCtl(ctl("normal", 2, 5))                                       // the cursor leaves for LT + X ...
        v.onPadTabCtl(ctl("normal", 2, 8))                                       // ... and comes back to LT + A
        val again = shot(v, "sg26_back_on_the_button_page_closed")
        assertTrue("the page closed when its button was left", differ(pane, again, 60, 260, 1184, 800) < 2000)
    }

    @Test fun theAlertByTouch() {
        val v = room(); v.onPadTabCtl(ctl("combat", 2, 8))
        touch(v, gearX, pressGearY)
        val off = shot(v, "sg13_alert_off")
        touch(v, segX(1, 2), rowY(1, 1))                                     // the alert's On row
        assertEquals("On: 20 then 1", listOf(PadMapModel.alertCells(false, 1)), cells)
        val on = shot(v, "sg14_alert_on_glow_gold")
        assertTrue("shown at once", differ(off, on, 780, 260, 1184, 800) > 300)
        touch(v, segX(2, 4), rowY(2, 1))                                 // the look: Flash
        assertEquals(PadMapModel.alertCells(false, 4), cells.last())
        val swY = rowY(3, 1)
        touch(v, blueX, swY)                           // the fourth swatch: blue
        assertEquals(PadMapModel.alertCells(false, 9), cells.last())
        touch(v, segX(2, 3), rowY(4, 1))                                     // intensity medium -> high
        assertEquals(PadMapModel.alertCells(false, 14), cells.last())
        touch(v, segX(2, 3), rowY(5, 1))                                     // speed normal -> fast
        assertEquals(PadMapModel.alertCells(false, 17), cells.last())
        touch(v, segX(1, 2), rowY(6, 1))                                     // Ready -> Buff missing
        assertEquals(PadMapModel.alertCells(false, 19), cells.last())
        shot(v, "sg15_alert_pulse_blue_high_fast_buff")
        touch(v, backX, backY)
        touch(v, gearX, holdGearY)
        touch(v, segX(1, 2), rowY(2, 2))                                     // the Hold page: its alert's On row (21)
        assertEquals(PadMapModel.alertCells(true, 1), cells.last())
        touch(v, segX(0, 2), rowY(2, 2))
        assertEquals("Off: 21 then 0", PadMapModel.alertCells(true, 0), cells.last())
        assertEquals(listOf(ROW_P4, ROW_P4, ROW_P4, ROW_P4, ROW_P4, ROW_P4), PadMapModel.alertCells(true, 0).map { it.first })
        assertEquals(listOf(39, 38, 0, 37, 21, 0), PadMapModel.alertCells(true, 0).map { it.second })
    }
    private val ROW_P4 = PadMapModel.ROW_PADTAB

    @Test fun theControllersCursor() {
        val v = room()
        v.onPadTabCtl(ctl("combat", 2, 8)); val none = shot(v, "sg16_cursor_on_the_grid")
        v.onPadTabCtl(ctl("combat", 2, 8, "modes", 1)); val g1 = shot(v, "sg17_cursor_on_the_press_gear")
        v.onPadTabCtl(ctl("combat", 2, 8, "modes", 2)); val g2 = shot(v, "sg18_cursor_on_the_hold_gear")
        assertTrue("mrow 1: the box round the Press gear", differ(none, g1, 1110, 296, 1196, 374) > 200 && differ(none, g1, 1110, 412, 1196, 490) == 0)
        assertTrue("mrow 2: round the Hold gear", differ(none, g2, 1110, 412, 1196, 490) > 200 && differ(none, g2, 1110, 296, 1196, 374) == 0)
        v.onPadTabCtl(ctl("combat", 2, 8, "sheet", sheet = 2, srow = 1)); val s1 = shot(v, "sg19_cursor_hold_page_row1")
        v.onPadTabCtl(ctl("combat", 2, 8, "sheet", sheet = 2, srow = 5)); val s5 = shot(v, "sg20_cursor_hold_page_row5_colour")
        assertTrue("the controller's page is shown", differ(none, s1, 780, 260, 1184, 800) > 2000)
        assertTrue("srow 5: the box moves (the rows on the left page)", differ(s1, s5, 60, 250, 700, 800) > 300)
        // B (the add-on's) closes it: the controller's focus back on the gear = the pane
        v.onPadTabCtl(ctl("combat", 2, 8, "modes", 2)); val back = shot(v, "sg21_b_back_to_the_gear")
        assertTrue(differ(g2, back, 60, 260, 1184, 800) == 0)
    }

    /** p74 THE SKILLS (the user on test 1642): A on a button puts the cursor on its skills - the gold bar on the row, "(A) Bind (Y) Move"
     *  at its right; B bound on the In combat tab: its Hold row is Back to Home, locked */
    @Test fun theCursorOnTheSkills() {
        val v = room()
        v.onPadTabCtl(ctl("combat", 2, 8)); val none = shot(v, "sk1_cursor_on_the_grid")
        v.onPadTabCtl(ctl("combat", 2, 8, "skills", krow = 1)); val k1 = shot(v, "sk2_cursor_on_the_press_skill")
        v.onPadTabCtl(ctl("combat", 2, 8, "skills", krow = 2)); val k2 = shot(v, "sk3_cursor_on_the_hold_skill")
        assertTrue("krow 1: the Press row lit", differ(none, k1, 780, 300, 1090, 380) > 500)
        assertTrue("krow 2: the Hold row lit, the Press row not", differ(none, k2, 780, 420, 1090, 500) > 500 && differ(none, k2, 780, 300, 1090, 380) == 0)
        assertTrue("the gears untouched", differ(none, k1, 1110, 296, 1196, 374) == 0)
        // p74b (the user on test 1643): the pad leads - back on the buttons one "Select" (A), on a gear no buttons
        v.onPadTabCtl(ctl("combat", 2, 8)); val sel = shot(v, "sk6_pad_on_the_grid_select")
        v.onPadTabCtl(ctl("combat", 2, 8, "modes", 1)); val gear = shot(v, "sk7_pad_on_the_gear_no_buttons")
        assertTrue("Select differs from the skill's Bind / Move", differ(k1, sel, 780, 600, 1184, 930) > 500)
        assertTrue("on a gear: no buttons", differ(sel, gear, 780, 820, 1184, 930) > 500)
        val b = room(bBound = true)
        b.onPadTabCtl(ctl("combat", 1, 7)); val bb = shot(b, "sk4_b_bound_back_to_home")
        val nb = room()
        nb.onPadTabCtl(ctl("combat", 1, 7)); val bn = shot(nb, "sk5_b_not_bound")
        assertTrue("B bound: its Hold row drawn (Back to Home, locked)", differ(bn, bb, 780, 410, 1180, 540) > 2000)
    }

    @Test fun inAFightNothingIsSent() {
        val v = room(combat = true); v.onPadTabCtl(ctl("combat", 2, 8))
        touch(v, gearX, pressGearY); shot(v, "sg22_in_a_fight_greyed")
        touch(v, segX(0, 2), rowY(0)); touch(v, segX(1, 2), rowY(1, 1))
        assertTrue("not while in combat", cells.isEmpty())
    }

    @Test fun ltRtGreysDoubleTap() {
        val v = room(); v.onPadTabCtl(ctl("normal", 4, 8))
        touch(v, gearX, holdGearY); shot(v, "sg23_ltrt_hold_page_no_double_tap")
        touch(v, segX(1, 2), rowY(0))
        assertTrue("the greyed row sends nothing", cells.isEmpty())
    }

    /** THE ALERT'S PREVIEW (the user on test 1636: "the alerts are hard to know what it looks like in the the settings without an
     *  example"): the In combat page shows the button as Home draws it wearing the alert as set - the big face on the Press page, the
     *  small hold circle on the Hold page - changed at once by a tap, and nothing of the real band's state touched (alerts2/ap*.png) */
    @Test fun theAlertPreview() {
        val dir = System.getenv("SKILL_GEAR_SHOTS")?.let { File(it, "alerts2").also { d -> d.mkdirs() } }
        fun keep(b: Bitmap, n: String) { dir?.let { File(it, "$n.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }
        // the preview's box (feat/ctl-sheet-front): big, under the skill on the RIGHT page (x 832 .. 1132, y 380 .. 680 at 1240 wide)
        val bx0 = 832; val by0 = 380; val bx1 = 1132; val by1 = 680
        fun count(b: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int, f: (Int, Int, Int) -> Boolean): Int {
            var n = 0
            for (y in y0 until y1) for (x in x0 until x1) { val p = b.getPixel(x, y); if (f((p shr 16) and 255, (p shr 8) and 255, p and 255)) n++ }
            return n
        }
        val red = { r: Int, g: Int, b: Int -> r > 150 && g < 90 && b < 90 }
        val blue = { r: Int, g: Int, b: Int -> b > 150 && r < 110 && g in 80..200 && b > g + 30 }
        val green = { r: Int, g: Int, b: Int -> g > 140 && r < 120 && b < 140 && g > r + 50 }
        val v = room(al = JSONObject().put("m", JSONObject().put("st", 1).put("c", 2).put("i", 3).put("sp", 2))
            .put("a", JSONObject().put("st", 1).put("c", 3).put("i", 3).put("sp", 2)))
        v.onPadTabCtl(ctl("combat", 2, 8))
        touch(v, gearX, pressGearY)
        val p1 = shot(v, "sg_ap_tmp"); keep(p1, "ap1_press_page_preview_main_glow_red")
        assertTrue("the Press page's preview: the big face in red", count(p1, bx0, by0, bx1, by1, red) > 40)
        touch(v, blueX, rowY(3, 1))                           // the fourth swatch: blue
        assertEquals(PadMapModel.alertCells(false, 9), cells.last())
        val p2 = shot(v, "sg_ap_tmp"); keep(p2, "ap2_press_page_preview_after_blue_tap")
        assertTrue("a tap changes the preview at once (blue, no red)", count(p2, bx0, by0, bx1, by1, blue) > 40 && count(p2, bx0, by0, bx1, by1, red) == 0)
        touch(v, segX(1, 4), rowY(2, 1))                                         // the look: Pulse
        val p3 = shot(v, "sg_ap_tmp"); keep(p3, "ap3_press_page_preview_pulse_blue")
        touch(v, backX, backY)
        touch(v, gearX, holdGearY)
        val h1 = shot(v, "sg_ap_tmp"); keep(h1, "ap4_hold_page_preview_small_circle_glow_green")
        // A (position 8) is the diamond's bottom: its small circle on the lower left (HoldArt.outer(7))
        val mx = (bx0 + bx1) / 2; val my = by0 + (300 - 24) / 2 + 4
        assertTrue("the Hold page's preview: green round the small circle (lower left)", count(h1, bx0, my, mx, by1, green) > 25)
        assertEquals("and not round the big face's far side (upper right)", 0, count(h1, mx + 10, by0, bx1, my - 10, green))
        // its own alert off: the preview plain
        val o = room(al = JSONObject().put("m", JSONObject().put("st", 1).put("c", 2).put("i", 3).put("sp", 2)))
        o.onPadTabCtl(ctl("combat", 2, 8))
        touch(o, gearX, holdGearY)
        val h2 = shot(o, "sg_ap_tmp"); keep(h2, "ap5_hold_page_preview_off")
        assertEquals("off: no colour in the preview", 0, count(h2, bx0, by0, bx1, by1 - 20) { r, g, b -> green(r, g, b) || red(r, g, b) })      // (the spells' own icons are blue)
        // ES / FR: the preview's word
        for (l in listOf("es", "fr")) {
            lang(l)
            val t = room(al = JSONObject().put("a", JSONObject().put("st", 4).put("c", 5).put("i", 3).put("sp", 2)))
            t.onPadTabCtl(ctl("combat", 2, 8)); touch(t, gearX, holdGearY)
            keep(shot(t, "sg_ap_tmp"), "ap6_hold_page_preview_outline_purple_$l")
        }
        lang("en")
        assertTrue("the real band is not lit by the preview (no fight, no places)", !SkillAlert.fight && SkillAlert.places.isEmpty() && SkillAlert.looks.isEmpty())
        out?.let { File(it, "sg_ap_tmp.png").delete() }
    }

    /** the add-on's `salert` document: the looks by spell id, the missing buffs, the fight; ready = usable and not cooling (not the
     *  GCD); a buff's check only while missing; nothing out of a fight */
    @Test fun theAlertDocument() {
        val d = JSONObject().put("type", "salert").put("v", "m230").put("f", true)
            .put("a", JSONArray().put(JSONObject().put("id", 403).put("st", 2).put("c", 3).put("i", 1).put("sp", 3))
                .put(JSONObject().put("id", 324).put("st", 3).put("c", 1).put("i", 2).put("sp", 2).put("b", 1)))
            .put("ms", JSONArray().put(324))
        assertTrue(SkillAlert.onDoc(d))
        assertEquals(SkillAlert.Look(2, 3, 1, 3, false), SkillAlert.now(403, usable = true, cooling = false))
        assertNull("cooling: none", SkillAlert.now(403, usable = true, cooling = true))
        assertNull("not usable: none", SkillAlert.now(403, usable = false, cooling = false))
        assertEquals("the missing buff", true, SkillAlert.now(324, usable = false, cooling = true)?.buff)
        SkillAlert.onDoc(JSONObject(d.toString()).put("ms", JSONArray()))
        assertNull("the buff cast: none", SkillAlert.now(324, usable = true, cooling = false))
        SkillAlert.onDoc(JSONObject(d.toString()).put("f", false))
        assertNull("out of a fight: none", SkillAlert.now(403, usable = true, cooling = false))
        // m231 EACH BUTTON ITS OWN: Lightning Bolt on ZL + A (red pulse) and on ZR + A (green glow): each place its own look; the hold's
        // side by its own spell; a place with no alert: none (never the by-spell list)
        val pl = JSONArray().put(JSONObject().put("s", 2).put("p", 8).put("id", 403).put("ida", 324)
                .put("m", JSONObject().put("st", 2).put("c", 2)).put("a", JSONObject().put("st", 3).put("c", 4).put("b", 1)))
            .put(JSONObject().put("s", 3).put("p", 8).put("id", 403).put("m", JSONObject().put("st", 1).put("c", 3)))
        SkillAlert.onDoc(JSONObject(d.toString()).put("f", true).put("ms", JSONArray()).put("pl", pl))
        assertEquals(2, SkillAlert.forPlace(2, 8, false, 403, usable = true, cooling = false)?.c)
        assertEquals(3, SkillAlert.forPlace(3, 8, false, 403, usable = true, cooling = false)?.c)
        assertNull("a place with no alert", SkillAlert.forPlace(2, 5, false, 403, usable = true, cooling = false))
        assertNull("not ready", SkillAlert.forPlace(3, 8, false, 403, usable = true, cooling = true))
        SkillAlert.onDoc(JSONObject(d.toString()).put("f", true).put("ms", JSONArray().put(324)).put("pl", pl))
        // the 1636 fix (button, side): the hold's buff check lights the hold's small circle only, never the big face
        assertEquals("the hold's buff check, missing: its look on its own small circle", 4, SkillAlert.forPlace(2, 8, true, 324, usable = false, cooling = true)?.c)
        assertEquals("the big face keeps the press's own look (ready)", 2, SkillAlert.forPlace(2, 8, false, 403, usable = true, cooling = false)?.c)
        assertNull("the big face never wears the hold's look", SkillAlert.forPlace(2, 8, false, 403, usable = false, cooling = true))
        assertNull("not on the other place", SkillAlert.forPlace(3, 8, true, 324, usable = false, cooling = true))
        // the ops (PadMap OV.alert.apply's)
        assertEquals("a new alert pulses (m235)", 2, SkillAlert.Look().st)
        val lk = SkillAlert.Look(st = 1)
        assertEquals(3, lk.opFor(SkillAlert.ROW_STYLE)); assertEquals(2, lk.copy(st = 4).opFor(SkillAlert.ROW_STYLE)); assertEquals(4, lk.copy(st = 4).opFor(SkillAlert.ROW_STYLE, -1))
        assertEquals(7, lk.opFor(SkillAlert.ROW_COLOUR)); assertEquals(6, lk.copy(c = 6).opFor(SkillAlert.ROW_COLOUR))
        assertEquals(19, lk.opFor(SkillAlert.ROW_TRIGGER)); assertEquals(18, lk.copy(buff = true).opFor(SkillAlert.ROW_TRIGGER))
        assertEquals(lk.copy(i = 3), lk.apply(14)); assertNull(lk.apply(0))
    }

    /** THE ALERT'S LOOKS (sa*.png): the four styles x the six colours on a button (square and round), the three intensities, a flash's
     *  on / off phases and the buff's flash; drawn by the very painter Home's band and the tap-to-cast bar use */
    @Test fun theLooks() {
        val cw = 1240; val ch = 760
        val b = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink)
        val well = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2A2016.toInt() }
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.bronze; style = Paint.Style.STROKE; strokeWidth = 3f }
        val txt = UiKit.bodyPaint(20f, Theme.parchment)
        fun btn(cx: Float, cy: Float, round: Boolean, lk: SkillAlert.Look, t: Long) {
            SkillAlert.draw(c, cx, cy, 34f, round, lk, t)
            if (round) { c.drawCircle(cx, cy, 34f, well); c.drawCircle(cx, cy, 34f, edge) }
            else { val r = RectF(cx - 34f, cy - 34f, cx + 34f, cy + 34f); c.drawRoundRect(r, 6f, 6f, well); c.drawRoundRect(r, 6f, 6f, edge) }
            if (lk.st == 4) SkillAlert.draw(c, cx, cy, 34f, round, lk, t)
        }
        for ((si, sw) in SkillAlert.STYLE_WORDS.withIndex()) {
            c.drawText(sw, 16f, 90f + si * 130f, txt)
            for (ci in 0 until 6) btn(200f + ci * 170f, 80f + si * 130f, ci % 2 == 1, SkillAlert.Look(st = si + 1, c = ci + 1, i = 3), 0L)
        }
        c.drawText("Low / Medium / High", 16f, 620f, txt)
        for (ii in 0 until 3) btn(300f + ii * 120f, 610f, false, SkillAlert.Look(st = 1, c = 1, i = ii + 1), 0L)
        c.drawText("Flash on / off; buff missing on / off", 680f, 690f, txt)
        btn(760f, 610f, false, SkillAlert.Look(st = 3, c = 2, i = 3), 100L)
        btn(860f, 610f, false, SkillAlert.Look(st = 3, c = 2, i = 3), 700L)
        btn(1000f, 610f, true, SkillAlert.Look(st = 1, c = 4, i = 3, buff = true), 100L)
        btn(1100f, 610f, true, SkillAlert.Look(st = 1, c = 4, i = 3, buff = true), 700L)
        out?.let { File(it, "sa1_alert_looks.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
        assertTrue("flash: on and off differ", b.getPixel(760 - 40, 610) != b.getPixel(860 - 40, 610))
    }
}

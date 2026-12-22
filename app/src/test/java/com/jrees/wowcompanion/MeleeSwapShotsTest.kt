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
 * THE IN MELEE ROW IN THE CONTROLLER ROOM AND SETTINGS, THE REAL RENDERS (PadMap m240, PadTabCtl p76, Book b110; the user, 2026-12-13:
 * "I want you to really think about how to integrate this for all classes and build it into our settings and controller menus in an
 * intuitive way", then "No wrong this needs to be in combat ONLY" and "The three buttons except we still need a settings button on the
 * melee one and then move the move button out of that menu and above the select button before pressing A and put it on x"). On the In
 * combat tab a button's third skill row, under Press and Hold - "In melee", the spell it casts while the target is in melee range in a
 * fight; its gear (once it has a spell) opens that spell's skill alert (sheet 3: Book's code 37 then 27); a finger on the row opens the
 * add-on's swap chooser (code 37 then 22); the pad's pane on the buttons: Move (X) over Select (A). Settings > Controller's "In melee
 * spells" tile: On / Off (code 37 then 23 / 26). Home's band wears the In melee spell's own alert while its face shows it.
 * MELEE_SWAP_SHOTS: the renders are saved there (ms*.png).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MeleeSwapShotsTest {
    private val out: File? = System.getenv("MELEE_SWAP_SHOTS")?.let { File(it).also { d -> d.mkdirs() } }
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

    // a Hunter's book (icons.pak file ids)
    private val book = """{"type":"spells","v":"s9","s":{"lines":[{"k":1,"n":"General","i":136048},{"k":2,"n":"Marksmanship","i":132222}],
        "items":[{"n":"Arcane Shot","t":1,"id":3044,"a":3044,"sl":1,"ln":2,"i":132218},{"n":"Raptor Strike","t":1,"id":2973,"a":2973,"sl":2,"ln":2,"i":132223},
        {"n":"Concussive Shot","t":1,"id":5116,"a":5116,"sl":3,"ln":2,"i":135860},{"n":"Wing Clip","t":1,"id":2974,"a":2974,"sl":4,"ln":2,"i":132309},
        {"n":"Serpent Sting","t":1,"id":1978,"a":1978,"sl":5,"ln":2,"i":132204},{"n":"Mongoose Bite","t":1,"id":1495,"a":1495,"sl":6,"ln":2,"i":132215}],
        "win":{"croom":5,"open":0,"close":1,"bfon":12,"bfoff":13}}}"""

    private fun r(n: String, id: Int, i: Int) = JSONObject().put("n", n).put("id", id).put("i", i)
    private fun look(st: Int, c: Int) = JSONObject().put("st", st).put("c", c).put("i", 3).put("sp", 2)

    /** LT + X Arcane Shot (hold Concussive Shot; in melee Mongoose Bite, its alert [xm] - a red pulse - and the press's a gold glow);
     *  LT + Y Serpent Sting (no hold; in melee Wing Clip); LT + Up empty; the bare A Jump (in melee Raptor Strike). In combat only: the
     *  padmap carries `xc` (In combat's), never `x`. [forms]: a form ([CAT]) whose own In combat entries are Claw on LT + X and Rake on
     *  the empty LT + Up (none on LT + Y) */
    private fun padmap(way: String? = "near", combat: Boolean = false, swaps: Boolean = true, xm: Boolean = true, forms: Boolean = false): JSONObject {
        val sets = JSONArray()
        for (set in 1..4) {
            val a = JSONArray()
            for (p in 1..8) a.put(JSONObject().put("pos", p).put("kind", if (set == 1 && p >= 5) "fixed" else "none").put("s", (set - 1) * 12 + p))
            when (set) {
                1 -> a.put(7, JSONObject().put("pos", 8).put("kind", "fixed").put("n", "Jump").apply { if (swaps) put("xc", r("Raptor Strike", 2973, 132223)) })
                2 -> {
                    a.put(4, JSONObject().put("pos", 5).put("s", 17).put("kind", "spell").put("n", "Arcane Shot").put("id", 3044).put("i", 132218)
                        .put("h", r("Concussive Shot", 5116, 135860)).put("hc", r("Concussive Shot", 5116, 135860))
                        .put("al", JSONObject().put("m", look(1, 1)).apply { if (xm && swaps) put("xm", look(2, 2)) })
                        .apply { if (swaps) put("xc", r("Mongoose Bite", 1495, 132215)) })
                    a.put(5, JSONObject().put("pos", 6).put("s", 18).put("kind", "spell").put("n", "Serpent Sting").put("id", 1978).put("i", 132204)
                        .apply { if (swaps) put("xc", r("Wing Clip", 2974, 132309)) })
                }
            }
            sets.put(JSONObject().put("set", set).put("slots", a))
        }
        val m = JSONObject().put("page", 1).put("pages", 3).put("sets", sets).put("face", JSONObject().put("cc", true))
            .put("hold", JSONObject().put("on", true)).put("combat", combat)
        if (way != null) m.put("xw", way).put("xcw", "near")
        if (forms) {
            m.put("forms", JSONArray().put(JSONObject().put("x", 1).put("id", CAT).put("n", "Cat Form").put("i", 132115)))
            m.put("ff", JSONArray().put(JSONObject().put("f", CAT).put("p", 5).put("b", 2).put("n", "Claw").put("id", 1082).put("i", 132140))
                .put(JSONObject().put("f", CAT).put("p", 2).put("b", 2).put("n", "Rake").put("id", 1822).put("i", 132122)))
        }
        return JSONObject().put("type", "padmap").put("v", "m240").put("m", m)
    }
    private val CAT = 768

    /** the add-on's padtabctl (p76; [ver] another's): `xr` on the In combat tab only (PTX.meleeThere), `mg` the gear's own row while the
     *  focus is "modes"; [form] the In combat tab's chosen form (0 = Caster) */
    private fun ctl(view: String, set: Int, pos: Int, focus: String = "buttons", krow: Int = 0, mrow: Int = 0, mg: Int = 0, sheet: Int = 0,
                    srow: Int = 0, note: String? = null, chooser: JSONObject? = null, form: Int = 0, ver: String = "p76",
                    on: Boolean = true): PadMapModel.Ctl {
        val top = PadMapModel.topOf(view)
        val c = JSONObject().put("on", on).put("view", view).put("top", top).put("focus", focus).put("pos", pos)
            .put("tcur", PadMapModel.TABS.indexOf(top) + 1).put("set", set).put("shown", set).put("lay", "swap").put("cbpn", 0).put("cbps", 1)
        if (krow > 0) c.put("krow", krow)
        if (mrow > 0) c.put("mrow", mrow)
        if (mg > 0) c.put("mg", mg)
        if (sheet > 0) c.put("sheet", sheet).put("srow", srow)
        if (note != null) c.put("note", note)
        if (chooser != null) c.put("chooser", chooser)
        if (form > 0) c.put("form", form)
        if (view == "combat" && !(set == 1 && pos == 7)) c.put("xr", 1)
        return PadMapModel.parseCtl(JSONObject().put("type", "padtabctl").put("v", ver).put("c", c))!!
    }

    private val cells = ArrayList<List<Pair<String, Int>>>()
    private fun room(way: String? = "near", combat: Boolean = false, swaps: Boolean = true, xm: Boolean = true, forms: Boolean = false): ControllerView {
        val v = ControllerView(app, { c -> cells += c; true })
        v.update(SpellsModel.parse(JSONObject(book))!!)
        v.onPadMap(PadMapModel.parse(padmap(way, combat, swaps, xm, forms))!!)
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

    // at 1240 x 960 (the pane x 780 .. 1184): the In melee row under Press and Hold at 188 + 104 + 2 * 116 = 524, 36 lower (560) while
    // the Hold hint takes its own line (LT + X's Concussive Shot, its gear beside it); with no Hold row (an empty button) at 408. Its
    // gear at the row's right end (x 1126 .. 1184, the row's top + 14 .. + 72); the row itself (a finger: the swap chooser) x 780 .. 1112
    private val rowX = 940f
    private fun rowY(top: Float) = top + 50f
    private val gearX = 1155f
    private fun gearY(top: Float) = top + 43f
    /** the page's choices (the left page's strip 250 .. 700, 6 apart): choice [j] of [n] */
    private fun segX(j: Int, n: Int): Float { val w = (450f - 6f * (n - 1)) / n; return 250f + j * (w + 6f) + w / 2f }
    /** the In melee page's row [i]: the alert's rows alone, from 250 after its 50 header, 54 each */
    private fun pageY(i: Int): Float = 250f + 50f + 54f * i + 27f
    private val backX = 982f
    private val backY = 875f

    @Test fun parsesTheInMeleeRow() {
        val m = PadMapModel.parse(padmap())!!
        assertEquals("near", m.swapWay); assertTrue(m.swapOn)
        val ltx = PadMapModel.slot(m, 2, 5)!!
        assertEquals("Mongoose Bite", ltx.swapOf(true)?.name)
        assertNull("In combat only: no Out of combat spell", ltx.swapOf(false))
        assertEquals(SkillAlert.Look(2, 2, 3, 2), ltx.alertOfSide(3))
        assertEquals(SkillAlert.Look(1, 1, 3, 2), ltx.alertOfSide(1))
        assertNull(ltx.alertOfSide(2))
        assertEquals("Raptor Strike", PadMapModel.slot(m, 1, 8)?.swapOf(true)?.name)
        assertFalse(PadMapModel.parse(padmap(way = "off"))!!.swapOn)
        assertNull("an add-on before m240: no word", PadMapModel.parse(padmap(way = null))!!.swapWay)
        // the gear's own row and the third page
        val g = ctl("combat", 2, 5, focus = "modes", mrow = 3, mg = 3)
        assertEquals(3, g.mg); assertEquals(3, g.mrow); assertTrue(g.xr)
        assertEquals(3, ctl("combat", 2, 5, focus = "sheet", sheet = 3, srow = 2).sheet)
        assertFalse("Out of combat: no In melee row", ctl("normal", 2, 5).xr)
        val c = ctl("combat", 2, 5, focus = "skills", krow = 3, chooser = JSONObject().put("list", "spells").put("row", 1).put("swap", true))
        assertEquals(3, c.krow); assertTrue(c.chooser!!.swap); assertFalse(c.chooser!!.hold)
        // the cells: code 37 then 22 (the chooser), 23 / 26 (On / Off), 27 then op (the In melee spell's alert)
        val p4 = listOf(PadMapModel.ROW_PADTAB to 39, PadMapModel.ROW_PADTAB to 38, PadMapModel.ROW_PADTAB to 0, PadMapModel.ROW_PADTAB to 37)
        assertEquals(p4 + (PadMapModel.ROW_PADTAB to 22), PadMapModel.swapOpenCells())
        assertEquals(p4 + (PadMapModel.ROW_PADTAB to 23), PadMapModel.swapWayCells("near"))
        assertEquals("an older app's At range is On", p4 + (PadMapModel.ROW_PADTAB to 23), PadMapModel.swapWayCells("far"))
        assertEquals(p4 + (PadMapModel.ROW_PADTAB to 26), PadMapModel.swapWayCells("off"))
        assertEquals(p4 + (PadMapModel.ROW_PADTAB to 23), PadMapModel.swapWayCells(null))
        assertEquals(p4 + (PadMapModel.ROW_PADTAB to 27) + (PadMapModel.ROW_PADTAB to 1), PadMapModel.alertSideCells(3, 1))
        assertEquals(PadMapModel.alertCells(false, 5), PadMapModel.alertSideCells(1, 5))
        assertEquals(PadMapModel.alertCells(true, 0), PadMapModel.alertSideCells(2, 0))
        // the page's rows: the alert's alone, in a fight's tab only
        assertEquals(SkillAlert.ROWS, PadTabPage.sheetRows(3, hold = false, fight = true))
        assertEquals(SkillAlert.ROWS, PadTabPage.sheetRows(3, hold = true, fight = true))
        assertEquals(emptyList<String>(), PadTabPage.sheetRows(3, hold = true, fight = false))
    }

    @Test fun theRowItsGearAndItsPage() {
        for (l in listOf("en", "es", "fr")) {
            lang(l)
            val sfx = if (l == "en") "" else "_$l"
            val v = room()
            v.onPadTabCtl(ctl("combat", 2, 5)); val three = shot(v, "ms1_in_combat_lt_x_three_rows_three_gears$sfx")
            v.onPadTabCtl(ctl("combat", 2, 6)); shot(v, "ms2_in_combat_lt_y_no_hold_in_melee_gear$sfx")
            v.onPadTabCtl(ctl("normal", 2, 5)); val normal = shot(v, "ms3_out_of_combat_no_in_melee_row$sfx")
            assertTrue("$l: the In melee row is the In combat tab's", differ(three, normal, 780, 560, 1184, 660) > 3000)
            v.onPadTabCtl(ctl("combat", 2, 5)); val none = shot(v, "ms_tmp")
            v.onPadTabCtl(ctl("combat", 2, 5, "modes", mrow = 3, mg = 3)); val g3 = shot(v, "ms4_cursor_on_the_in_melee_gear$sfx")
            assertTrue("$l: the box round the In melee gear", differ(none, g3, 1110, 566, 1196, 644) > 200)
            assertTrue("$l: not round the Press gear", differ(none, g3, 1110, 296, 1196, 374) == 0)
            v.onPadTabCtl(ctl("combat", 2, 5, "sheet", sheet = 3, srow = 1)); val page = shot(v, "ms5_in_melee_page_its_alert_red_pulse$sfx")
            assertTrue("$l: the In melee spell's page", differ(none, page, 60, 260, 1184, 800) > 2000)
            // the pad leads (its "move" note): on the button Move (X) over Select (A) - Out of combat, LT + X its own spell
            v.onPadTabCtl(ctl("normal", 2, 5, note = "move")); shot(v, "ms6_pad_on_the_button_move_x_over_select_a$sfx")
            v.onPadTabCtl(ctl("combat", 2, 5, "skills", krow = 3)); shot(v, "ms7_pad_on_the_in_melee_row_bind_a$sfx")
        }
        lang("en")
        val v = room()
        v.onPadTabCtl(ctl("combat", 2, 2)); shot(v, "ms8_empty_button_same_as_press_no_gear")
        v.onPadTabCtl(ctl("combat", 1, 8)); shot(v, "ms9_bare_a_jump_in_melee_raptor")
        v.onPadTabCtl(ctl("combat", 1, 7)); shot(v, "ms10_b_no_row")
        val off = room(way = "off"); off.onPadTabCtl(ctl("combat", 2, 5)); shot(off, "ms11_off_no_row")
        val none = room(swaps = false); none.onPadTabCtl(ctl("combat", 2, 5)); shot(none, "ms12_no_in_melee_spell_no_third_gear")
        // the swap chooser (the add-on's), its pinned Clear
        v.onPadTabCtl(ctl("combat", 2, 5, chooser = JSONObject().put("list", "spells").put("row", 2).put("id", "1495").put("swap", true)))
        shot(v, "ms13_swap_chooser_clear_pinned")
        val c = room(combat = true); c.onPadTabCtl(ctl("combat", 2, 5)); shot(c, "ms14_in_a_fight")
    }

    @Test fun aFingerOnTheRowAndItsGear() {
        val v = room(xm = false); v.onPadTabCtl(ctl("combat", 2, 5))
        val pane = shot(v, "ms15_before")
        touch(v, rowX, rowY(560f))
        assertEquals("the row: Book's code 37 then 22", listOf(PadMapModel.swapOpenCells()), cells)
        cells.clear()
        touch(v, gearX, gearY(560f))
        val page = shot(v, "ms16_in_melee_page_by_touch_alert_off")
        assertTrue("the gear opens the page", differ(pane, page, 780, 260, 1184, 800) > 2000)
        assertTrue("a gear alone sends nothing", cells.isEmpty())
        touch(v, segX(1, 2), pageY(0))                                       // the alert's On
        assertEquals("On: 27 then 1", listOf(PadMapModel.alertSideCells(3, 1)), cells)
        touch(v, segX(2, 4), pageY(1))                                       // the look: Flash
        assertEquals(PadMapModel.alertSideCells(3, 4), cells.last())
        shot(v, "ms17_in_melee_page_alert_on_flash")
        touch(v, backX, backY)
        val back = shot(v, "ms18_back_to_the_pane")
        assertTrue("Back: the pane again", differ(pane, back, 780, 260, 1184, 520) < 2000)
        // LT + Y (its Hold row empty, the hint inline): the row at 524; LT + Up (empty, no Hold row): at 408, no gear (no spell yet)
        cells.clear()
        v.onPadTabCtl(ctl("combat", 2, 6)); touch(v, rowX, rowY(524f))
        v.onPadTabCtl(ctl("combat", 2, 2)); touch(v, rowX, rowY(408f))
        assertEquals(listOf(PadMapModel.swapOpenCells(), PadMapModel.swapOpenCells()), cells)
        // B: no row; the Out of combat tab: no row
        cells.clear()
        v.onPadTabCtl(ctl("combat", 1, 7)); touch(v, rowX, rowY(408f)); touch(v, rowX, rowY(524f))
        v.onPadTabCtl(ctl("normal", 2, 5)); touch(v, rowX, rowY(560f))
        assertTrue("no row, no chooser: $cells", cells.none { it == PadMapModel.swapOpenCells() })
        // a fight: nothing sent
        val c = room(combat = true); c.onPadTabCtl(ctl("combat", 2, 5))
        cells.clear(); touch(c, rowX, rowY(560f))
        assertTrue(cells.isEmpty())
    }

    /** the user's pick on test 1666 ("Yes, all three rows": "Tap any row to bind it; the Bind buttons stay as well"): a finger on the
     *  Press row does what Bind does (the add-on's chooser: page 4's Choose), on the Hold row what Bind hold does (page 3's hold
     *  chooser); the gears keep their pages; B's locked Hold, a fight: nothing */
    @Test fun aFingerOnEachRowBindsIt() {
        fun fresh(view: String, set: Int, pos: Int, combat: Boolean = false) =
            room(combat = combat).also { it.onPadTabCtl(ctl(view, set, pos)); cells.clear() }
        val pressY = rowY(292f); val holdY = rowY(408f)
        var v = fresh("combat", 2, 5)
        val pane = shot(v, "ms22_before_a_row_tap")
        touch(v, rowX, pressY)
        assertEquals("the Press row: Bind's chooser", listOf(PadMapModel.chooseCells()), cells)
        v = fresh("combat", 2, 5); touch(v, rowX, holdY)
        assertEquals("the Hold row: Bind hold's chooser", listOf(PadMapModel.holdCells()), cells)
        v = fresh("combat", 2, 5); touch(v, rowX, rowY(560f))
        assertEquals("the In melee row: its own chooser", listOf(PadMapModel.swapOpenCells()), cells)
        v = fresh("normal", 2, 5); touch(v, rowX, pressY)
        assertEquals("the Out of combat tab's Press row", listOf(PadMapModel.chooseCells()), cells)
        v = fresh("normal", 2, 5); touch(v, rowX, holdY)
        assertEquals("the Out of combat tab's Hold row", listOf(PadMapModel.holdCells()), cells)
        // the Press row's gear still opens its page (no chooser)
        v = fresh("combat", 2, 5); touch(v, gearX, gearY(292f))
        assertTrue("a gear: no chooser", cells.isEmpty())
        assertTrue("a gear: its page", differ(pane, shot(v, "ms23_press_gear_page"), 780, 260, 1184, 800) > 2000)
        // B on the In combat tab: its Press row binds as its Bind combat spell does; its locked Hold row (Back to Home) answers nothing
        v = fresh("combat", 1, 7); touch(v, rowX, holdY)
        assertTrue("B's locked Hold: nothing", cells.isEmpty())
        v = fresh("combat", 1, 7); touch(v, rowX, pressY)
        assertEquals("B's Press row", listOf(PadMapModel.chooseCells()), cells)
        // a fight: nothing sent
        v = fresh("combat", 2, 5, combat = true); touch(v, rowX, pressY); touch(v, rowX, holdY)
        assertTrue("a fight: $cells", cells.isEmpty())
    }

    /** Home's band (CastView): while the add-on's `swap` word says on, a button with an In melee spell wears it - its picture and the
     *  reach mark (the press casts it then); before the word, or after it says off, the game's own pictures, unchanged to the pixel */
    @Test fun homeWearsTheSwapWhileItIsOn() {
        lang("en")
        val cast = CastView(app) { }
        cast.layout = CastView.Layout.DIAMONDS
        val ww = 1240; val hh = 354
        cast.measure(View.MeasureSpec.makeMeasureSpec(ww, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY))
        cast.layout(0, 0, ww, hh)
        val icons = listOf(136048, 136026, 135990, 136052, 135813, 136015, 135824, 136075)
        fun layer() = JSONArray().apply { for (p in 1..8) put(JSONObject().put("p", p).put("k", "spell").put("id", 400 + p).put("i", icons[p - 1])) }
        val hud = JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1).put("pages", JSONArray().put(true).put(true).put(true))
            .put("L", JSONObject().put("n", layer()).put("lt", layer()).put("rt", layer()).put("lr", layer())))
        cast.update(hud)
        for (i in 0 until 20) { Thread.sleep(25); ShadowLooper.idleMainLooper() }
        cast.update(hud)
        fun draw(): Bitmap { val b = Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Theme.ink); cast.draw(c); return b }
        val own = draw()
        val m = PadMapModel.parse(padmap())!!
        assertTrue("In combat only: nothing for the Out of combat tab", PadMapModel.swapRefs(m).isEmpty())
        cast.swapRefs = PadMapModel.swapRefs(m, combat = true)
        assertEquals("the bare A, LT + X and LT + Y carry In melee spells (layer * 8 + position - 1; never B)", setOf(7, 12, 13), cast.swapRefs!!.keys)
        assertEquals("Mongoose Bite", cast.swapRefs!![12]?.name)
        assertEquals("not on yet: the game's own pictures", 0, differ(own, draw(), 0, 0, ww, hh))
        cast.swapLive = true
        val worn = draw()
        save(own, "ms19_home_swap_off"); save(worn, "ms20_home_swap_on")
        assertTrue("on: the pictures changed", differ(own, worn, 0, 0, ww, hh) > 0)
        cast.swapLive = false
        assertEquals("off again: the game's own pictures", 0, differ(own, draw(), 0, 0, ww, hh))
        cast.swapLive = true; cast.swapRefs = null
        assertEquals("Off (no refs): nothing worn", 0, differ(own, draw(), 0, 0, ww, hh))
    }

    /** p76: the face showing the In melee spell wears that spell's own look (the place's `xm`), never the press's; the press's face
     *  its own */
    @Test fun homeWearsTheInMeleeSpellsOwnAlert() {
        val m = JSONObject().put("st", 1).put("c", 1); val xm = JSONObject().put("st", 2).put("c", 2)
        val doc = JSONObject().put("type", "salert").put("v", "m240").put("f", true)
            .put("pl", JSONArray().put(JSONObject().put("s", 2).put("p", 5).put("id", 3044).put("m", m).put("idx", 1495).put("xm", xm)))
        assertTrue(SkillAlert.onDoc(doc))
        assertEquals("the press's face: its own look", SkillAlert.Look(1, 1), SkillAlert.forPlace(2, 5, alt = false, id = 3044, usable = true, cooling = false))
        assertEquals("the In melee spell's face: its look", SkillAlert.Look(2, 2), SkillAlert.forPlace(2, 5, alt = false, id = 1495, usable = true, cooling = false))
        assertNull("cooling: none", SkillAlert.forPlace(2, 5, alt = false, id = 1495, usable = true, cooling = true))
        assertNull("another spell on the face: none", SkillAlert.forPlace(2, 5, alt = false, id = 2973, usable = true, cooling = false))
        assertNull("the hold's circle: never the In melee look", SkillAlert.forPlace(2, 5, alt = true, id = 1495, usable = true, cooling = false))
        // no In melee look: the In melee spell's face wears nothing (never the press's)
        val bare = JSONObject().put("type", "salert").put("v", "m240").put("f", true)
            .put("pl", JSONArray().put(JSONObject().put("s", 2).put("p", 5).put("id", 3044).put("m", m).put("idx", 1495)))
        SkillAlert.onDoc(bare)
        assertNull(SkillAlert.forPlace(2, 5, alt = false, id = 1495, usable = true, cooling = false))
        assertEquals(SkillAlert.Look(1, 1), SkillAlert.forPlace(2, 5, alt = false, id = 3044, usable = true, cooling = false))
    }

    @Test fun theSettingsTile() {
        Settings.init(app); SettingsTabs.init(app); GameUi.init(app)
        var doc: PadMapModel.SwapDoc? = null
        val sent = ArrayList<List<Pair<String, Int>>>()
        val sv = SettingsView(app) { }
        sv.swapDoc = { doc }
        sv.padTabTaps = { t -> sent.add(t); true }
        val p = ControllerTiles(app, SettingsTabs.Group.BUTTONS, sv)
        assertTrue(ControllerPictures.MELEE_SWAP in p.tileIds())
        assertEquals("In melee spells", ControllerTiles.NAMES[ControllerPictures.MELEE_SWAP])
        assertTrue("waiting for the game", p.waiting(ControllerPictures.MELEE_SWAP))
        assertEquals("Waiting for the game", p.status(ControllerPictures.MELEE_SWAP))
        doc = PadMapModel.SwapDoc("near", "near", false)
        assertEquals("On", p.value(ControllerPictures.MELEE_SWAP))
        assertEquals(listOf("On", "Off"), p.lines(ControllerPictures.MELEE_SWAP).single().words)
        assertEquals(0, p.lines(ControllerPictures.MELEE_SWAP).single().chosen)
        assertEquals(ControllerTiles.SWAP_LINE, p.status(ControllerPictures.MELEE_SWAP))
        assertEquals(GameUiTiles.Badge.ON, p.badge(ControllerPictures.MELEE_SWAP))
        p.press(ControllerPictures.MELEE_SWAP, ControllerPictures.MELEE_SWAP, 1)
        assertEquals(listOf(PadMapModel.swapWayCells("off")), sent)
        assertEquals("the echo until the padmap says it", "Off", p.value(ControllerPictures.MELEE_SWAP))
        assertTrue(p.dimmed(ControllerPictures.MELEE_SWAP))
        doc = PadMapModel.SwapDoc("off", "near", false)
        assertEquals(GameUiTiles.Badge.OFF, p.badge(ControllerPictures.MELEE_SWAP))
        assertEquals(1, p.lines(ControllerPictures.MELEE_SWAP).single().chosen)
        p.press(ControllerPictures.MELEE_SWAP, ControllerPictures.MELEE_SWAP, 0)
        assertEquals(PadMapModel.swapWayCells("near"), sent.last())
        // an older add-on's "far" (At range) is On
        doc = PadMapModel.SwapDoc("far", "far", false)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        assertEquals("On", p.value(ControllerPictures.MELEE_SWAP))
        assertEquals(0, p.lines(ControllerPictures.MELEE_SWAP).single().chosen)
        // a fight: refused here, nothing sent
        doc = PadMapModel.SwapDoc("near", "near", true)
        sent.clear()
        p.press(ControllerPictures.MELEE_SWAP, ControllerPictures.MELEE_SWAP, 1)
        assertTrue(sent.isEmpty())
        assertEquals("Not in a fight", p.status(ControllerPictures.MELEE_SWAP))
        // the pictures: the tile's still frame and the band's moving one (in reach / out of reach), on and off
        val bm = Bitmap.createBitmap(900, 360, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bm); cv.drawColor(Theme.ink)
        assertTrue(ControllerPictures.draw(cv, app, ControllerPictures.MELEE_SWAP, android.graphics.RectF(10f, 10f, 226f, 118f), ControllerPictures.Look(on = true)))
        ControllerPictures.draw(cv, app, ControllerPictures.MELEE_SWAP, android.graphics.RectF(236f, 10f, 452f, 118f), ControllerPictures.Look(on = true, t = 0.5f))
        ControllerPictures.draw(cv, app, ControllerPictures.MELEE_SWAP, android.graphics.RectF(462f, 10f, 678f, 118f), ControllerPictures.Look(on = false))
        ControllerPictures.draw(cv, app, ControllerPictures.MELEE_SWAP, android.graphics.RectF(10f, 128f, 448f, 348f), ControllerPictures.Look(on = true, t = 2.4f))
        save(bm, "ms21_tile_pictures")
        assertNotNull(bm)
    }

    /** the 1667 review: a FORM chosen on the In combat tab - its Press is the form's own entry, but the add-on keeps the In melee spell,
     *  the holds (and their settings) and the skill alerts by PLACE (OV.hold.key, whatever the form): the In melee row, the Hold row,
     *  their gears and pages and the choosers' pinned Clear are the place's, as without the form */
    @Test fun aFormKeepsThePlacesOwnRows() {
        val v = room(forms = true)
        val pg = v.page()
        v.onPadTabCtl(ctl("combat", 2, 5)); val caster = shot(v, "ms24_caster_lt_x")
        val casterGears = pg.gearsShown()
        v.onPadTabCtl(ctl("combat", 2, 5, form = CAT)); val cat = shot(v, "ms25_cat_form_lt_x_claw_the_places_rows")
        assertEquals("the Press, Hold and In melee gears", listOf(1, 2, 3), pg.gearsShown())
        assertEquals(casterGears, pg.gearsShown())
        assertTrue("the Hold row", pg.holdRowShown())
        assertTrue("the Press row: the form's own Claw", differ(caster, cat, 780, 292, 1100, 392) > 200)
        assertEquals("the Hold row and the In melee row (Mongoose Bite, its gear): the place's, to the pixel", 0,
            differ(caster, cat, 780, 400, 1184, 664))
        assertEquals("the Press page's alert: the place's", SkillAlert.Look(1, 1, 3, 2), pg.alertShown(1))
        assertEquals("the In melee spell's alert", SkillAlert.Look(2, 2, 3, 2), pg.alertShown(3))
        // the gears' pages: the In melee spell's (sheet 3, as the caster's) and the Hold's (sheet 2)
        v.onPadTabCtl(ctl("combat", 2, 5, "sheet", sheet = 3, srow = 1)); val casterPage = shot(v, "ms_tmp")
        v.onPadTabCtl(ctl("combat", 2, 5, "sheet", sheet = 3, srow = 1, form = CAT)); val catPage = shot(v, "ms26_cat_form_in_melee_page")
        assertEquals(3, pg.sheetShown())
        assertTrue("the page is open", differ(cat, catPage, 60, 260, 1184, 800) > 2000)
        assertEquals("the In melee spell's page: the place's", 0, differ(casterPage, catPage, 0, 160, w, h))
        v.onPadTabCtl(ctl("combat", 2, 5, "sheet", sheet = 2, srow = 1, form = CAT))
        assertEquals("the Hold's page", 2, pg.sheetShown())
        // the choosers' pinned Clear: the place's In melee spell, the place's hold
        v.onPadTabCtl(ctl("combat", 2, 5, form = CAT, chooser = JSONObject().put("list", "spells").put("row", 1).put("swap", true)))
        assertEquals("unswap", pg.pinnedShown())
        shot(v, "ms27_cat_form_swap_chooser_clear_pinned")
        v.onPadTabCtl(ctl("combat", 2, 5, form = CAT, chooser = JSONObject().put("list", "spells").put("row", 1).put("hold", true)))
        assertEquals("unhold", pg.pinnedShown())
        v.onPadTabCtl(ctl("combat", 2, 5, form = CAT, chooser = JSONObject().put("list", "spells").put("row", 1)))
        assertEquals("the Press chooser: the form's own entry's Clear", "uncombat", pg.pinnedShown())
        // LT + Y, no entry of the form's: the place may take a hold (Serpent Sting is there) - its Hold row, no hold yet; its In melee
        // spell Wing Clip and that gear
        v.onPadTabCtl(ctl("combat", 2, 6, form = CAT)); shot(v, "ms28_cat_form_lt_y_no_entry")
        assertTrue(pg.holdRowShown())
        assertEquals(listOf(1, 3), pg.gearsShown())
        // LT + Up: the form's own Rake on an EMPTY place - the add-on's holdOk reads the place: no Hold row; no In melee spell, no gear
        v.onPadTabCtl(ctl("combat", 2, 2, form = CAT)); shot(v, "ms29_cat_form_lt_up_rake_empty_place")
        assertFalse(pg.holdRowShown())
        assertEquals(listOf(1), pg.gearsShown())
        // a finger on LT + X's In melee row (where the place's row stands): the swap chooser
        v.onPadTabCtl(ctl("combat", 2, 5, form = CAT)); cells.clear()
        touch(v, rowX, rowY(560f))
        assertEquals(listOf(PadMapModel.swapOpenCells()), cells)
    }

    /** the 1667 review: Home's face wearing the In melee spell is that spell's - its state (usable / mana / range shades) by its own id
     *  (hudS.fs), never its Press's cooldown (facecd), its own where a document says one (an item's: itemcd) - and its alert follows */
    @Test fun homesInMeleeFaceIsTheSpellsOwn() {
        lang("en")
        val cast = homeBand()
        cast.swapRefs = PadMapModel.swapRefs(PadMapModel.parse(padmap())!!, combat = true)
        cast.swapLive = true                                                // the bare A wears Raptor Strike (2973)
        fun fs(vararg st: Pair<Int, Int>) = cast.update(JSONObject().put("hudS", JSONObject().put("fs",
            JSONArray().apply { for ((id, u) in st) put(JSONObject().put("i", id).put("u", u)) })))
        fs(2973 to 1); val ready = bandShot(cast)
        // the bare A's own fight face cooling (facecd, position 8): never on the In melee spell's face
        cast.fightCooldown(8, SystemClock.elapsedRealtime(), 30_000L)
        assertEquals("no Press cooldown", 0, differ(ready, bandShot(cast), 0, 0, bandW, bandH))
        cast.fightCooldown(8, 0L, 0L)
        // Raptor Strike not usable: its face shaded; the Press's spell (408) not usable: nothing
        fs(2973 to 0); val shaded = bandShot(cast); save(shaded, "ms30_home_in_melee_face_not_usable")
        assertTrue("Raptor Strike's own state", differ(ready, shaded, 0, 0, bandW, bandH) > 100)
        fs(2973 to 1, 408 to 0)
        assertEquals("never the Press's state", 0, differ(ready, bandShot(cast), 0, 0, bandW, bandH))
        // its alert (the place's In melee look, a steady glow) while usable only
        SkillAlert.onDoc(JSONObject().put("type", "salert").put("v", "m240").put("f", true).put("pl", JSONArray()
            .put(JSONObject().put("s", 1).put("p", 8).put("idx", 2973).put("xm", JSONObject().put("st", 1).put("c", 1)))))
        val lit = bandShot(cast); save(lit, "ms31_home_in_melee_face_its_alert")
        assertTrue("usable: its alert", differ(ready, lit, 0, 0, bandW, bandH) > 100)
        fs(2973 to 0)
        assertEquals("not usable: no alert", 0, differ(shaded, bandShot(cast), 0, 0, bandW, bandH))
        SkillAlert.reset()
        // an item In melee spell: its own cooldown (the itemcd document), as a bag item's hold has
        try {
            cast.swapRefs = mapOf(7 to PadMapModel.Ref(null, "Thorium Grenade", 133713, layer = "item", key = "i:15993"))
            val item = bandShot(cast)
            assertTrue(ItemCd.onDoc(JSONObject().put("type", "itemcd").put("t", JSONObject().put("15993", JSONObject().put("d", 60).put("l", 30)))))
            val cooling = bandShot(cast); save(cooling, "ms32_home_in_melee_item_its_cooldown")
            assertTrue("the item's own cooldown", differ(item, cooling, 0, 0, bandW, bandH) > 100)
        } finally { ItemCd.reset() }
    }

    /** the 1667 review: a chosen form's own In combat entry (no bar slot) - the touch Move is lit and carries it (the add-on's carryStart
     *  does, p65). Test 1669 (the user, 2026-12-14: "finish those other things and include them too"; the plan's "On touch, a chosen
     *  form's own In combat entry cannot be bound (its Bind is off); the pad's A can"): its Bind and its Press row bind it by touch as
     *  the pad's A does - Book's page-4 code 2 (PadTabCtl's chooseOpen: bindMain on the form's place) - and the app's chooser opens; a
     *  form's place with no entry yet the same; never in a fight, never while the room does not hold the controller; the caster's own
     *  entry and the place's other rows unchanged */
    @Test fun aFormsOwnEntryByTouch() {
        val v = room(forms = true)
        val pg = v.page()
        v.onPadTabCtl(ctl("combat", 2, 5)); shot(v, "ms35_caster_lt_x_touch")
        assertTrue("the caster's bar spell there: its Move as before", pg.touchMoveLit())
        v.onPadTabCtl(ctl("combat", 2, 5, form = CAT)); cells.clear()
        val before = shot(v, "ms36_cat_form_claw_touch_move_lit")
        assertTrue("the form's own Claw: the touch Move lit", pg.touchMoveLit())
        assertTrue("test 1669: the form's own Claw: its Bind lit", pg.touchBindLit())
        ev(v, MotionEvent.ACTION_DOWN, rowX, rowY(292f)); pause(40)
        val tint = shot(v, "ms_tmp2")
        assertTrue("test 1669: a finger on the form's own Press row tints it", differ(before, tint, 780, 292, 1100, 392) > 200)
        ev(v, MotionEvent.ACTION_UP, rowX, rowY(292f)); pause(60)
        assertEquals("test 1669: the form's own Press row = A's Bind (page-4 code 2)", listOf(PadMapModel.chooseCells()), cells)
        shot(v, "ms37_cat_form_claw_press_row_bind_by_touch_chooser")
        // the Bind button itself (a fresh room: the chooser above is open)
        val b = room(forms = true); b.onPadTabCtl(ctl("combat", 2, 5, form = CAT)); cells.clear()
        shot(b, "ms38_cat_form_claw_bind_lit")
        touch(b, 1000f, 875f)
        assertEquals("test 1669: the Bind button = A's Bind", listOf(PadMapModel.chooseCells()), cells)
        // LT + Y: no entry of the form's yet - bound the same way (the pad's A opens the chooser there too)
        val e = room(forms = true); e.onPadTabCtl(ctl("combat", 2, 6, form = CAT)); cells.clear()
        assertTrue("test 1669: the form's empty place: its Bind lit", e.page().touchBindLit())
        touch(e, 1000f, 875f)
        assertEquals(listOf(PadMapModel.chooseCells()), cells)
        // the touch Move carries it
        val mv = room(forms = true); mv.onPadTabCtl(ctl("combat", 2, 5, form = CAT)); cells.clear()
        touch(mv, 878f, 754f)
        assertEquals("the touch Move carries it", listOf(listOf(PadMapModel.ROW_PADTAB to PadMapModel.COL_CARRY)), cells)
        // the place's own Hold row still binds its hold
        val r = room(forms = true); r.onPadTabCtl(ctl("combat", 2, 5, form = CAT)); cells.clear()
        touch(r, rowX, rowY(408f))
        assertEquals(listOf(PadMapModel.holdCells()), cells)
        // a fight: the Move and the Bind off, a finger on the Press row sends nothing
        val f = room(combat = true, forms = true); f.onPadTabCtl(ctl("combat", 2, 5, form = CAT)); cells.clear()
        assertFalse(f.page().touchMoveLit())
        assertFalse("a fight: no Bind", f.page().touchBindLit())
        touch(f, rowX, rowY(292f)); touch(f, 1000f, 875f)
        assertTrue("a fight: nothing ($cells)", cells.isEmpty())
        // the room not holding the controller (its sync only): the form's place stays unbound by touch (chooseOpen needs the room on)
        val off = room(forms = true); off.onPadTabCtl(ctl("combat", 2, 5, form = CAT, on = false)); cells.clear()
        assertFalse(off.page().touchBindLit())
        touch(off, rowX, rowY(292f))
        assertTrue("not held: nothing ($cells)", cells.none { it == PadMapModel.chooseCells() })
    }

    /** test 1669 (PadMap m243; the plan's "a spell In melee spell has no cooldown sweep (no document carries its cooldown)"): the
     *  `holdcd` document's `x` carries each place's In melee spell's own cooldown; Home's face wearing it sweeps by it - never the
     *  Press's (facecd), nor the place's hold's (`k`) */
    @Test fun homesInMeleeFaceSweepsByItsOwnCooldown() {
        lang("en")
        val doc = JSONObject().put("type", "holdcd").put("v", "m243")
            .put("k", JSONObject().put("bare:8", JSONObject().put("d", 20).put("l", 10)))
            .put("x", JSONObject().put("bare:8", JSONObject().put("d", 30).put("l", 15)).put("lt:5", JSONObject().put("d", 10).put("l", 5)))
        assertEquals("x: the bare A (7) and LT + X (12)", setOf(7, 12), PadMapModel.parseSwapCd(doc)!!.keys)
        assertEquals(30.0, PadMapModel.parseSwapCd(doc)!![7]!!.dur, 0.001)
        assertEquals("k stays the holds'", setOf(7), PadMapModel.parseHoldCd(doc)!!.keys)
        assertEquals("an add-on before m243: none", emptyMap<Int, PadMapModel.FaceCd>(),
            PadMapModel.parseSwapCd(JSONObject().put("type", "holdcd").put("v", "m242")))
        assertNull(PadMapModel.parseSwapCd(JSONObject().put("type", "facecd")))
        val cast = homeBand()
        cast.swapRefs = PadMapModel.swapRefs(PadMapModel.parse(padmap())!!, combat = true)
        cast.swapLive = true                                                // the bare A wears Raptor Strike, LT + X Mongoose Bite
        val ready = bandShot(cast); save(ready, "ms39_home_in_melee_faces_ready")
        // the holds' cooldowns alone (k): never on the swapped big face
        cast.holdCooldowns(PadMapModel.parseHoldCd(doc)!!, SystemClock.elapsedRealtime())
        val holdOnly = bandShot(cast)
        cast.holdCooldowns(emptyMap(), SystemClock.elapsedRealtime())
        cast.swapCooldowns(PadMapModel.parseSwapCd(doc)!!, SystemClock.elapsedRealtime())
        val sweep = bandShot(cast); save(sweep, "ms40_home_in_melee_face_its_own_cooldown_sweep")
        assertTrue("the In melee spell's own sweep", differ(ready, sweep, 0, 0, bandW, bandH) > 400)
        assertTrue("not the hold's picture", differ(holdOnly, sweep, 0, 0, bandW, bandH) > 400)
        // the swap off: the game's own face, no sweep of the In melee spell's
        cast.swapLive = false
        val own = bandShot(cast)
        cast.swapCooldowns(emptyMap(), SystemClock.elapsedRealtime())
        assertEquals("the swap off: the In melee cooldown never drawn", 0, differ(own, bandShot(cast), 0, 0, bandW, bandH))
        // run out: none
        cast.swapLive = true
        cast.swapCooldowns(PadMapModel.parseSwapCd(doc)!!, SystemClock.elapsedRealtime() - 40_000L)
        assertEquals("run out: ready again", 0, differ(ready, bandShot(cast), 0, 0, bandW, bandH))
        // issue 720: not usable while its own cooldown runs - its grey stays under the sweep (1.0.60 drew it as a ready one cooling)
        fun fs(u: Int) = cast.update(JSONObject().put("hudS", JSONObject().put("fs", JSONArray().put(JSONObject().put("i", 2973).put("u", u)))))
        fs(0); val off = bandShot(cast)
        cast.swapCooldowns(PadMapModel.parseSwapCd(doc)!!, SystemClock.elapsedRealtime())
        fs(0); val offCooling = bandShot(cast); save(offCooling, "ms41_home_in_melee_face_not_usable_cooling")
        fs(1); val onCooling = bandShot(cast)
        assertTrue("the sweep on the grey", differ(off, offCooling, 0, 0, bandW, bandH) > 400)
        assertTrue("not the usable one's picture", differ(onCooling, offCooling, 0, 0, bandW, bandH) > 400)
    }

    /** the 1667 review (PadTabCtl p76 carryStart): X on a chosen form's own In combat entry moves it - the pane's Move (X) and X's press
     *  at once, as the add-on carries it (p65's carry, the form named); where carryStart refuses, nothing */
    @Test fun xMovesAFormsOwnEntry() {
        val v = room(forms = true)
        val pg = v.page()
        v.onPadTabCtl(ctl("combat", 2, 5, note = "move", form = CAT)); val claw = shot(v, "ms33_cat_form_claw_move_x_over_select_a")
        assertTrue("Cat Form's own Claw: X moves it", pg.padPredicts("PAD3"))
        v.onPadTabCtl(ctl("combat", 2, 6, note = "move", form = CAT)); val none = shot(v, "ms34_cat_form_no_entry_select_alone")
        assertFalse("no entry of the form's there: nothing to move", pg.padPredicts("PAD3"))
        assertTrue("the pane's Move (X)", differ(claw, none, 780, 704, 1184, 804) > 500)
        assertTrue("Select (A) either way", pg.padPredicts("PAD1"))
        // the caster's LT + X on the In combat tab: the bar's Arcane Shot, no In combat entry (p65); Out of combat it moves
        v.onPadTabCtl(ctl("combat", 2, 5, note = "move")); assertFalse(pg.padPredicts("PAD3"))
        v.onPadTabCtl(ctl("normal", 2, 5, note = "move")); assertTrue(pg.padPredicts("PAD3"))
        // with the form: the bare B (the game's Back) and the bare A (no entry of the form's): nothing
        v.onPadTabCtl(ctl("combat", 1, 7, note = "move", form = CAT)); assertFalse(pg.padPredicts("PAD3"))
        v.onPadTabCtl(ctl("combat", 1, 8, note = "move", form = CAT)); assertFalse(pg.padPredicts("PAD3"))
        // a fight: nothing
        val c = room(combat = true, forms = true); c.onPadTabCtl(ctl("combat", 2, 5, note = "move", form = CAT))
        assertFalse(c.page().padPredicts("PAD3"))
    }

    /** the 1667 review: X = Move on the buttons is PadTabCtl p76's; an older add-on's pane keeps Select (A) alone and its X predicts
     *  nothing (its X there does nothing: p74 dropped the buttons' X / Y); the next (p77) keeps it */
    @Test fun xIsMoveFromP76On() {
        val v = room()
        val pg = v.page()
        v.onPadTabCtl(ctl("normal", 2, 5, note = "move")); val p76 = shot(v, "ms35_p76_move_x_over_select_a")
        assertTrue(pg.padPredicts("PAD3"))
        for (old in listOf("p75", "p74")) {
            v.onPadTabCtl(ctl("normal", 2, 5, note = "move", ver = old)); val o = shot(v, "ms36_${old}_select_alone")
            assertFalse("$old: X predicts nothing", pg.padPredicts("PAD3"))
            assertTrue("$old: Select (A)", pg.padPredicts("PAD1"))
            assertTrue("$old: no Move (X)", differ(p76, o, 780, 704, 1184, 804) > 500)
            assertEquals("$old: Select (A) as before", 0, differ(p76, o, 780, 815, 1184, 935))
        }
        v.onPadTabCtl(ctl("normal", 2, 5, note = "move", ver = "p77"))
        assertTrue("p77: X moves", pg.padPredicts("PAD3"))
        assertEquals(0, differ(p76, shot(v, "ms_tmp"), 0, 0, w, h))
    }

    /** the 1667 review: the tile's "Not in a fight" is said while the padmap says the fight; it goes when the fight ends (it stayed until
     *  the next press) */
    @Test fun theTilesFightNoteEndsWithTheFight() {
        Settings.init(app); SettingsTabs.init(app); GameUi.init(app)
        var doc: PadMapModel.SwapDoc? = PadMapModel.SwapDoc("near", "near", true)
        val sent = ArrayList<List<Pair<String, Int>>>()
        val sv = SettingsView(app) { }
        sv.swapDoc = { doc }
        sv.padTabTaps = { t -> sent.add(t); true }
        val p = ControllerTiles(app, SettingsTabs.Group.BUTTONS, sv)
        p.press(ControllerPictures.MELEE_SWAP, ControllerPictures.MELEE_SWAP, 1)
        assertTrue("a fight: nothing sent", sent.isEmpty())
        assertEquals(ControllerTiles.SWAP_FIGHT, p.status(ControllerPictures.MELEE_SWAP))
        assertEquals("the fight on: still said", ControllerTiles.SWAP_FIGHT, p.status(ControllerPictures.MELEE_SWAP))
        doc = PadMapModel.SwapDoc("near", "near", false)
        assertEquals("the fight over: the line again", ControllerTiles.SWAP_LINE, p.status(ControllerPictures.MELEE_SWAP))
        doc = PadMapModel.SwapDoc("near", "near", true)
        assertEquals("the next fight: nothing refused yet", ControllerTiles.SWAP_LINE, p.status(ControllerPictures.MELEE_SWAP))
        doc = PadMapModel.SwapDoc("near", "near", false)
        p.press(ControllerPictures.MELEE_SWAP, ControllerPictures.MELEE_SWAP, 1)
        assertEquals("out of a fight it goes", listOf(PadMapModel.swapWayCells("off")), sent)
    }

    /** the 1667 review: the In combat tab's Replace / Clear boxes' first line - "<spell> is <button>'s combat spell." and "<spell> is
     *  this button's combat spell." - has its es / fr words (the more specific "this button" one first) */
    @Test fun theCombatSpellLinesSpeakEsAndFr() {
        lang("es")
        assertEquals("Garra es el hechizo de combate de este botón.", Tr.t("Garra is this button's combat spell.", "es"))
        assertEquals("Golpe de raptor es el hechizo de combate de A.", Tr.t("Golpe de raptor is A's combat spell.", "es"))
        lang("fr")
        assertEquals("Griffe est le sort de combat de ce bouton.", Tr.t("Griffe is this button's combat spell.", "fr"))
        assertEquals("Attaque du raptor est le sort de combat de A.", Tr.t("Attaque du raptor is A's combat spell.", "fr"))
        lang("en")
    }

    private val bandW = 1240
    private val bandH = 354
    /** Home's band (CastView, the diamonds) on four layers of spells (ids 401-408), as [homeWearsTheSwapWhileItIsOn] has it */
    private fun homeBand(): CastView {
        val cast = CastView(app) { }
        cast.layout = CastView.Layout.DIAMONDS
        cast.measure(View.MeasureSpec.makeMeasureSpec(bandW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(bandH, View.MeasureSpec.EXACTLY))
        cast.layout(0, 0, bandW, bandH)
        val icons = listOf(136048, 136026, 135990, 136052, 135813, 136015, 135824, 136075)
        fun layer() = JSONArray().apply { for (p in 1..8) put(JSONObject().put("p", p).put("k", "spell").put("id", 400 + p).put("i", icons[p - 1])) }
        val hud = JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1).put("pages", JSONArray().put(true).put(true).put(true))
            .put("L", JSONObject().put("n", layer()).put("lt", layer()).put("rt", layer()).put("lr", layer())))
        cast.update(hud)
        for (i in 0 until 20) { Thread.sleep(25); ShadowLooper.idleMainLooper() }
        cast.update(hud)
        return cast
    }
    private fun bandShot(cast: CastView): Bitmap {
        val b = Bitmap.createBitmap(bandW, bandH, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Theme.ink); cast.draw(c); return b
    }
}

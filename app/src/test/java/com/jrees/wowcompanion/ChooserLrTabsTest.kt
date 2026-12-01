package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * PadTabCtl p66, THE APP'S HALF (the user on test 1550, 2026-12-01: "when binding a spell L and R should shift to the new bottom tabs
 * until a spell is selected, after leaving that menu then it can return to the top tabs"): while the controller's chooser is open the
 * L / R glyphs leave the situations' row and stand at the ends of the chooser's tab row; a pick (the chooser closed, note "put"), B
 * ("chooser-closed") or a box over the chooser gives them back to the situations; Party mode's one-list chooser keeps them on top.
 * (The routing itself, LB / RB / the app's LB tap -> the chooser's tabs, is the add-on's: tools/test_controller_situations.py section i.)
 * Pictures with LRTABS_SHOTS_DIR (CLOCK_ART_ROOT = an art root laid out like the app's).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChooserLrTabsTest {
    private val out: File? = System.getenv("LRTABS_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val w = 1240
    private val h = 960

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        HomeSettings.init(app); CastSettings.init(app)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }
    @After fun down() { Tr.setChoice(app, "auto") }

    private fun room(): ControllerView {
        val v = ControllerView(app, { true })
        val book = SpellsModel.parse(JSONObject(ChooserGridShotsTest.BOOK))!!
        SpellRanks.update(book)
        v.update(book)
        v.onPadMap(PadMapModel.parse(JSONObject(ChooserGridShotsTest.MAP))!!)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        return v
    }

    /** the add-on's padtabctl document: [chooser] (list, id, tabs) or none, a [box] kind, the [view] / [note] */
    private fun ctl(chooser: Triple<String, String?, Boolean>?, box: String? = null, view: String = "normal", note: String = "chooser",
                    on: Boolean = true): PadMapModel.Ctl {
        val c = JSONObject("""{"on":$on,"focus":"buttons","set":1,"shown":1,"pos":4,"page":1,"view":"$view","top":"${PadMapModel.topOf(view)}",
            "lay":"swap","tcur":1,"note":"$note"}""")
        chooser?.let { (list, id, tabs) ->
            val ch = JSONObject().put("list", list).put("row", 1)
            if (tabs) ch.put("tabs", true)
            id?.let { ch.put("id", it) }
            c.put("chooser", ch)
        }
        box?.let { c.put("box", JSONObject().put("kind", it)) }
        return PadMapModel.parseCtl(JSONObject().put("type", "padtabctl").put("v", "p66").put("c", c))!!
    }

    private fun draw(v: View): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b)); ShadowSystemClock.advanceBy(Duration.ofSeconds(2)); v.draw(Canvas(b))   // twice: the tab gaps settle (the echo ends)
        return b
    }
    private fun shot(v: View, name: String): Bitmap = draw(v).also { b ->
        out?.let { d -> File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
    /** how many pixels of [b] in the box differ from [a]'s */
    private fun diff(a: Bitmap, b: Bitmap, l: Int, t: Int, r: Int, btm: Int): Int {
        var n = 0
        for (y in t until btm) for (x in l until r) if (a.getPixel(x, y) != b.getPixel(x, y)) n++
        return n
    }

    @Test fun theGlyphsFollowWhatLAndRDrive() {
        val v = room()
        // the room's page, no chooser: L / R are the situations'
        v.onPadTabCtl(ctl(null, note = "touch-pos"))
        assertFalse("no chooser: L / R are the room's", v.lrOnChooser())
        val page = shot(v, "lr0_room_page")
        // the controller's chooser open (A on a button): L / R are its tabs
        v.onPadTabCtl(ctl(Triple("spells", "8042", false)))
        assertTrue("the chooser open: L / R step its tabs", v.lrOnChooser())
        val open = shot(v, "lr1_binding_spells")
        // the situations' row ends (L at the far left, R at the far right of the row at y 100..140): the glyphs are gone from there
        assertTrue("the top L glyph left the situations' row", diff(page, open, 8, 90, 84, 150) > 200)
        assertTrue("the top R glyph left the situations' row", diff(page, open, w - 84, 90, w - 8, 150) > 200)
        // on the cursor's tab row too, and another tab (as LB / RB step it)
        v.onPadTabCtl(ctl(Triple("general", null, true), note = "list"))
        assertTrue(v.lrOnChooser())
        shot(v, "lr2_binding_general_on_tabs")
        v.onPadTabCtl(ctl(Triple("macros", "mc:Totems", false), note = "list"))
        shot(v, "lr3_binding_macros")
        // a box over the chooser (Replace / Make / "full"): the add-on takes no L / R there, so neither row claims them
        v.onPadTabCtl(ctl(Triple("spells", "8042", false), box = "replace", note = "box-replace"))
        assertFalse("a box up: not the chooser's", v.lrOnChooser())
        // a spell selected: the chooser closed, L / R the situations' again (the top row as before the chooser)
        v.onPadTabCtl(ctl(null, note = "put"))
        assertFalse("after the pick: the room's", v.lrOnChooser())
        val after = shot(v, "lr4_after_pick")
        assertTrue("the top glyphs are back", diff(page, after, 8, 90, 84, 150) == 0 && diff(page, after, w - 84, 90, w - 8, 150) == 0)
        // B: the same
        v.onPadTabCtl(ctl(Triple("spells", "8042", false)))
        assertTrue(v.lrOnChooser())
        v.onPadTabCtl(ctl(null, note = "chooser-closed"))
        assertFalse("after B: the room's", v.lrOnChooser())
        // the room not holding the controller: nothing is the chooser's
        v.onPadTabCtl(ctl(Triple("spells", "8042", false), on = false))
        assertFalse("the room does not hold the controller", v.lrOnChooser())
    }

    @Test fun partyModesOneListChooserKeepsTheRoomsLAndR() {
        val v = room()
        v.onPadTabCtl(ctl(Triple("party", "331", false), view = "party"))
        assertFalse("Party mode's chooser (one list, no tabs): L / R stay the situations'", v.lrOnChooser())
        // its bar's chooser IS a tabbed one (spells / general / ...): the chooser's
        v.onPadTabCtl(ctl(Triple("spells", "331", false), view = "pbar"))
        assertTrue("Party mode's bar slot chooser has tabs: the chooser's", v.lrOnChooser())
    }

    @Test fun theChoosersRowWearsTheGlyphsInEveryLayout() {
        val was = CastSettings.buttonLayout
        try {
            for (lay in CastSettings.ButtonLayout.values()) {
                CastSettings.buttonLayout = lay
                val v = room()
                v.onPadTabCtl(ctl(Triple("spells", "8042", false)))
                assertTrue(v.lrOnChooser())
                shot(v, "lr5_layout_${lay.name.lowercase()}")
            }
        } finally { CastSettings.buttonLayout = was }
    }
}

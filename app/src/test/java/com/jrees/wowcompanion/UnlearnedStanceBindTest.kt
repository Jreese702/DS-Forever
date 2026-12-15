package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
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
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * Issue 705's follow-up (the 12-14 review: "on the Out of combat tab, a stance whose bar was never learned stays grey with only the small
 * 'Shift into X once' note"): a Warrior with three stances - Battle and Defensive learned (the player has been in them: PadMap m57 knows
 * their bars), Berserker never. On the Out of combat tab with Berserker chosen, the set its stance bar lies over has no bar slot, so Bind
 * stays off, and now the red line over Bind says why ("Switch to Berserker Stance once first") on the touch set and
 * in the pad's pane alike. The 1670 review: that line fits the pane whole (en / es / fr), never over the page fold or off the view. A learned stance and the In combat tab (test 1669's formBindable: a chosen form's own place binds) are as before.
 * UNLEARNED_STANCE_SHOTS: the renders are saved there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UnlearnedStanceBindTest {
    private val out: File? = System.getenv("UNLEARNED_STANCE_SHOTS")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val w = 1240
    private val h = 960

    @Before fun up() {
        HomeSettings.init(app); CastSettings.init(app)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }
    @After fun down() { Tr.setChoice(app, "auto") }

    private val book = """{"type":"spells","v":"s9","s":{"lines":[{"k":1,"n":"General","i":136048},{"k":2,"n":"Arms","i":132355}],
        "items":[{"n":"Heroic Strike","t":1,"id":78,"a":78,"sl":1,"ln":2,"i":132282},{"n":"Rend","t":1,"id":772,"a":772,"sl":2,"ln":2,"i":132155}],
        "win":{"croom":5,"open":0,"close":1,"bfon":12,"bfoff":13}}}"""

    private val BATTLE = 2457
    private val DEFENSIVE = 71
    private val BERSERKER = 2458

    /** the padmap with [form] chosen in the room (OV.fe): the stance bar lies over page 1's bare set; its D-pad places are that stance's
     *  own bar slots when the stance is learned, none (no `s`: PadMap's storage() is nil) when it is not */
    private fun padmap(form: Int, combat: Boolean = false): JSONObject {
        val learned = form != BERSERKER
        val sets = JSONArray()
        for (set in 1..4) {
            val a = JSONArray()
            for (p in 1..8) {
                val o = JSONObject().put("pos", p).put("kind", if (set == 1 && p >= 5) "fixed" else "none")
                if (!(set == 1 && p <= 4 && !learned) && !(set == 1 && p >= 5)) o.put("s", if (set == 1) 72 + p else (set - 1) * 12 + p)
                a.put(o)
            }
            sets.put(JSONObject().put("set", set).put("slots", a))
        }
        val m = JSONObject().put("page", 1).put("pages", 3).put("sets", sets).put("face", JSONObject().put("cc", true))
            .put("hold", JSONObject().put("on", true)).put("combat", combat)
        m.put("forms", JSONArray()
            .put(JSONObject().put("x", 1).put("id", BATTLE).put("n", "Battle Stance").put("i", 132349).put("bar", true).put("on", true))
            .put(JSONObject().put("x", 2).put("id", DEFENSIVE).put("n", "Defensive Stance").put("i", 132341).put("bar", true))
            .put(JSONObject().put("x", 3).put("id", BERSERKER).put("n", "Berserker Stance").put("i", 132275).put("bar", false)))
        m.put("stance", JSONObject().put("pg", 1).put("b", 1))
        return JSONObject().put("type", "padmap").put("v", "m243").put("m", m)
    }

    private fun ctl(view: String, set: Int, pos: Int, form: Int, focus: String = "buttons", krow: Int = 0): PadMapModel.Ctl {
        val top = PadMapModel.topOf(view)
        val c = JSONObject().put("on", true).put("view", view).put("top", top).put("focus", focus).put("pos", pos)
            .put("tcur", PadMapModel.TABS.indexOf(top) + 1).put("set", set).put("shown", set).put("lay", "swap").put("cbpn", 0).put("cbps", 1)
        if (krow > 0) c.put("krow", krow)
        if (form > 0) c.put("form", form)
        return PadMapModel.parseCtl(JSONObject().put("type", "padtabctl").put("v", "p78").put("c", c))!!
    }

    private fun room(form: Int, combat: Boolean = false): ControllerView {
        val v = ControllerView(app, { true })
        v.update(SpellsModel.parse(JSONObject(book))!!)
        v.onPadMap(PadMapModel.parse(padmap(form, combat))!!)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        return v
    }

    private fun shot(v: View, name: String): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        out?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
        return b
    }

    /** the note's red ink (PadTabPage's red line: rgb 150, 30, 20, antialiased) in the right pane over the buttons */
    private fun redInk(b: Bitmap): Int {
        var n = 0
        for (y in 560 until 820) for (x in 760 until w) {
            val c = b.getPixel(x, y)
            val r = (c shr 16) and 255; val g = (c shr 8) and 255; val bl = c and 255
            if (r in 110..190 && g < 70 && bl < 60 && r - g > 80) n++
        }
        return n
    }

    /** the companion's own es / fr words file, loaded (as MeleeSwapShotsTest's), then chosen */
    private fun lang(l: String) {
        listOf(File("../companion/app/src/main/assets/companion/i18n/$l.json"), File("companion/app/src/main/assets/companion/i18n/$l.json"))
            .first { it.canRead() }.let { Tr.load(l, it.readText()) }
        Tr.setChoice(app, l)
    }

    private val WHY = "Switch to Berserker Stance once first"

    /** the 1670 review: red ink where the line over Bind must never be - left of the pane (over the page fold; x0 = SPLIT + 40 = 780)
     *  or right of it (x1 = w - 56), on the note's band */
    private fun redSpill(b: Bitmap): Int {
        var n = 0
        for (y in 740 until 815) for (x in (600 until 776) + (w - 50 until w)) {
            val c = b.getPixel(x, y)
            val r = (c shr 16) and 255; val g = (c shr 8) and 255; val bl = c and 255
            if (r in 110..190 && g < 70 && bl < 60 && r - g > 80) n++
        }
        return n
    }

    @Test fun anUnlearnedStanceSaysWhyBindIsOff() {
        val v = room(BERSERKER)
        v.onPadTabCtl(ctl("normal", 1, 1, BERSERKER))
        val b = shot(v, "us1_berserker_unlearned_touch")
        val pg = v.page()
        assertFalse("no bar slot yet: Bind stays off", pg.touchBindLit())
        assertEquals(WHY, pg.unlearnedBindNote())
        // a learned stance on the same place: Bind lit, no reason
        val d = room(DEFENSIVE)
        d.onPadTabCtl(ctl("normal", 1, 1, DEFENSIVE))
        val db = shot(d, "us2_defensive_learned_touch")
        assertTrue("a learned stance: Bind lit", d.page().touchBindLit())
        assertNull(d.page().unlearnedBindNote())
        assertTrue("the reason is drawn over Bind (red ink ${redInk(b)} vs ${redInk(db)})", redInk(b) > redInk(db) + 150)
        assertEquals("the 1670 review: the reason stays inside the pane", 0, redSpill(b))
    }

    @Test fun thePadsPaneSaysItToo() {
        val v = room(BERSERKER)
        v.onPadTabCtl(ctl("normal", 1, 1, BERSERKER))
        v.onPadTabCtl(ctl("normal", 1, 1, BERSERKER, focus = "skills", krow = 1))       // the pad leads: its pane's Bind (A)
        val b = shot(v, "us3_berserker_unlearned_pad_pane")
        assertEquals(WHY, v.page().unlearnedBindNote())
        val d = room(BATTLE)
        d.onPadTabCtl(ctl("normal", 1, 1, BATTLE))
        d.onPadTabCtl(ctl("normal", 1, 1, BATTLE, focus = "skills", krow = 1))
        val db = shot(d, "us4_battle_learned_pad_pane")
        assertNull(d.page().unlearnedBindNote())
        assertTrue("the pad's pane: the reason over its Bind (red ink ${redInk(b)} vs ${redInk(db)})", redInk(b) > redInk(db) + 150)
        assertEquals("the 1670 review: the pad's pane's reason stays inside the pane", 0, redSpill(b))
    }

    /** the 1670 review: the line over Bind is the pane's width (x1 - x0 = w - 56 - 780 = 404 px at w 1240); the reason fits there whole
     *  at a readable size in en, es and fr (measured with the red line's own paint), for the warrior's and the druid's long names */
    @Test fun theReasonFitsOverBindWhole() {
        val maxW = w - 56f - 780f
        for (l in listOf("en", "es", "fr")) {
            if (l == "en") Tr.setChoice(app, "auto") else lang(l)
            for (name in listOf("Berserker Stance", "Defensive Stance", "Dire Bear Form", "Moonkin Form")) {
                val t = Tr.t(PadTabPage.UNLEARNED_BIND.replace("%s", name))
                val rn = PadTabPage.redNote(t, UiKit.inkPaint(24f), w.toFloat())
                assertEquals("$l: '$t' is not cut", t, rn.text)
                assertTrue("$l: '$t' at ${rn.size} px is readable", rn.size >= PadTabPage.RED_NOTE_MIN_PX)
                val px = android.graphics.Paint(UiKit.inkPaint(24f)).apply { textSize = rn.size }.measureText(rn.text)
                assertTrue("$l: '$t' is $px px, the pane $maxW", px <= maxW)
            }
        }
    }

    @Test fun onlyTheStanceBarsSetAndOnlyOutOfCombatTab() {
        // another set (LT): the caster's own bar slots there, Bind lit, nothing said
        val lt = room(BERSERKER); lt.onPadTabCtl(ctl("normal", 2, 1, BERSERKER))
        assertTrue(lt.page().touchBindLit()); assertNull(lt.page().unlearnedBindNote())
        // the caster chosen: nothing said
        val cs = room(BERSERKER); cs.onPadTabCtl(ctl("normal", 1, 1, 0))
        assertNull(cs.page().unlearnedBindNote())
        // a base face (fixed): never
        val face = room(BERSERKER); face.onPadTabCtl(ctl("normal", 1, 5, BERSERKER))
        assertNull(face.page().unlearnedBindNote())
    }

    @Test fun theInCombatTabStillBindsTheStancesOwnPlace() {
        // test 1669 (formBindable): on the In combat tab a chosen stance's own place binds by touch, learned or not, and says nothing
        val v = room(BERSERKER); v.onPadTabCtl(ctl("combat", 1, 1, BERSERKER))
        assertTrue("test 1669: In combat, Berserker's own place: Bind lit", v.page().touchBindLit())
        assertNull(v.page().unlearnedBindNote())
        val f = room(BERSERKER, combat = true); f.onPadTabCtl(ctl("combat", 1, 1, BERSERKER))
        assertFalse("a fight: no Bind", f.page().touchBindLit())
    }

    @Test fun theReasonSpeaksEsAndFr() {
        lang("es")
        assertEquals("Cambia a Berserker Stance una vez primero", Tr.t(WHY))
        lang("fr")
        assertEquals("Passez en Berserker Stance une fois d'abord", Tr.t(WHY))
    }

    /** the 1670 review: es / fr drawn - the red line stays inside the pane (fitted, not spilt over the fold or off the view) */
    @Test fun theReasonStaysInThePaneInEsAndFr() {
        for (l in listOf("es", "fr")) {
            lang(l)
            val v = room(BERSERKER)
            v.onPadTabCtl(ctl("normal", 1, 1, BERSERKER))
            val b = shot(v, "us5_berserker_unlearned_touch_$l")
            assertTrue("$l: the reason is drawn (red ink ${redInk(b)})", redInk(b) > 150)
            assertEquals("$l: the reason stays inside the pane", 0, redSpill(b))
        }
    }
}

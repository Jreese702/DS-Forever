package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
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
 * cb20 THE BAR'S OWN EDITS ON HOME (the user, 2026-12-06: "The tap + add skill and hold to move a skill"; [CastBarArrange]), the
 * real [CastStripView] and the Controller room it opens:
 *   - an empty slot draws a gold +; a tap on it asks for the chooser on that slot (no cast);
 *   - a finger held 0.5 s on a set slot lifts it; dragged onto another slot and let go = a swap there (shown at once); off the bar =
 *     removed; dropped on itself = nothing; a quick drag before the hold is the strip's own (nothing lifts);
 *   - in a fight a tap still casts, a + tap and a held drag ask only for the hint, nothing lifts;
 *   - the + 's room open lands on WoW Defaults > Tap to cast, that slot, and its chooser opens at the room's echo.
 * CASTBAR_EDIT_SHOTS_DIR: the renders (edit_plus.png the + slots, edit_lifted.png a lifted slot mid-drag over slot 6,
 * edit_lifted_off.png the same off the bar, edit_fight_plus.png the + dimmed in a fight); CLOCK_ART_ROOT: the art root (real icons).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CastBarEditShotsTest {
    private val out: File? = System.getenv("CASTBAR_EDIT_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        CastStripModel.States.put(emptyMap())
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }

    @After fun down() { CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null }

    // 1 Lightning Bolt, 2 Healing Wave, 3 -, 4 a potion stack, 5 -, 6 Lightning Shield, 7 -, 8 -
    private val doc = JSONObject("""{"type":"castbar","v":"cb19","n":8,"any":1,"mac":1,"pick":8,"pp":[39,19],"fl":1,"e":[
        {"s":1,"id":403,"i":136048,"c":0},{"s":2,"id":331,"i":136052,"c":1},
        {"s":4,"k":"item","id":118,"n":"Minor Healing Potion","i":134829,"ct":7,"cons":1,"c":3},{"s":6,"id":324,"i":136051,"c":5}]}""")

    private class Rig(val v: CastStripView) {
        val taps = ArrayList<Int>()
        val edits = ArrayList<CastBarArrange.Act>()
    }

    private fun rig(): Rig {
        lateinit var r: Rig
        val v = CastStripView(app) { i -> r.taps += i }
        r = Rig(v)
        v.onEdit = { a -> r.edits += a }
        v.side = CastStripModel.Side.BOTH
        v.update(CastStripModel.parse(doc)!!)
        val pl = CastStripModel.place(CastStripModel.Side.BOTH, 1240f, 1080f - Strip.HEIGHT, UiKit.MODULE_GAP)!!
        v.measure(View.MeasureSpec.makeMeasureSpec(pl.w.toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(pl.h.toInt(), View.MeasureSpec.EXACTLY))
        v.layout(0, 0, pl.w.toInt(), pl.h.toInt())
        return r
    }

    private fun draw(v: CastStripView): Bitmap {
        repeat(2) { ShadowLooper.idleMainLooper() }
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        return b
    }

    private fun save(b: Bitmap, name: String) { out?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }

    private var t0 = 0L
    private fun ev(v: View, a: Int, x: Float, y: Float) {
        val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), a, x, y, 0); v.onTouchEvent(e); e.recycle()
    }
    private fun down(v: View, x: Float, y: Float) { t0 = SystemClock.uptimeMillis(); ev(v, MotionEvent.ACTION_DOWN, x, y) }
    private fun pause(ms: Long) { ShadowSystemClock.advanceBy(Duration.ofMillis(ms)); ShadowLooper.idleMainLooper() }
    private fun tap(r: Rig, i: Int) {
        val s = r.v.slotRect(i)
        down(r.v, s.centerX(), s.centerY()); pause(40); ev(r.v, MotionEvent.ACTION_UP, s.centerX(), s.centerY()); pause(CastStripView.PRESS_MS + 10)
    }
    /** a finger held on slot [i] past the hold, then moved to [x], [y] in steps (left on the view, not let go) */
    private fun liftTo(r: Rig, i: Int, x: Float, y: Float) {
        val s = r.v.slotRect(i)
        down(r.v, s.centerX(), s.centerY())
        pause(CastBarArrange.HOLD_MS + 20)
        for (k in 1..6) { ev(r.v, MotionEvent.ACTION_MOVE, s.centerX() + (x - s.centerX()) * k / 6f, s.centerY() + (y - s.centerY()) * k / 6f); pause(16) }
    }
    private fun up(r: Rig, x: Float, y: Float) { ev(r.v, MotionEvent.ACTION_UP, x, y); pause(20) }

    private fun golds(bm: Bitmap, s: RectF): Int {
        var n = 0
        for (x in (s.left + s.width() * 0.3f).toInt() until (s.right - s.width() * 0.3f).toInt())
            for (y in (s.top + s.height() * 0.3f).toInt() until (s.bottom - s.height() * 0.3f).toInt()) {
                val c = bm.getPixel(x, y); if (Color.red(c) > 170 && Color.green(c) > 120 && Color.blue(c) < 110) n++
            }
        return n
    }

    @Test fun theEmptySlotsWearAPlusAndATapOpensThePicker() {
        val r = rig()
        // the same bar from an add-on that takes no edit (cb8: no every-kind chooser): no + anywhere
        val plain = rig().v.also { it.update(CastStripModel.parse(JSONObject(doc.toString().replace("\"any\":1,", "")))!!) }
        val pb = draw(plain)
        // cb21 (the user, 2026-12-07: "I want the buttons to be blank and the + to appear after the first press"): blank at rest
        val rest = draw(r.v)
        save(rest, "edit_blank")
        for (i in listOf(2, 4, 6, 7)) assertEquals("slot ${i + 1}: blank at rest", golds(pb, r.v.slotRect(i)), golds(rest, r.v.slotRect(i)))
        tap(r, 2)
        assertTrue("the first tap: no chooser yet", r.edits.isEmpty())
        assertEquals(2, r.v.armed)
        val bm = draw(r.v)
        save(bm, "edit_plus")
        val g = golds(bm, r.v.slotRect(2)); val g0 = golds(pb, r.v.slotRect(2))
        assertTrue("slot 3: its gold + after the first tap ($g vs $g0 without)", g > g0 + 30)
        for (i in listOf(4, 6, 7)) assertEquals("slot ${i + 1}: still blank", golds(pb, r.v.slotRect(i)), golds(bm, r.v.slotRect(i)))
        for (i in listOf(0, 1, 3, 5)) assertEquals("slot ${i + 1}: no + over its icon", golds(pb, r.v.slotRect(i)), golds(bm, r.v.slotRect(i)))
        // another slot's tap takes the + away; the + 's slot again: + first, then the chooser
        tap(r, 4)
        assertEquals("the + moved to the slot tapped", 4, r.v.armed)
        r.v.disarm()
        assertEquals("Home's touch off the bar: no + left", -1, r.v.armed)
        tap(r, 2); tap(r, 2)
        assertEquals(listOf<CastBarArrange.Act>(CastBarArrange.Act.Add(2)), r.edits)
        assertEquals(-1, r.v.armed)
        assertTrue("no cast", r.taps.isEmpty())
        tap(r, 0)
        assertEquals("a set slot still casts", listOf(0), r.taps)
        assertEquals(1, r.edits.size)
    }

    @Test fun holdLiftsAndASwapLandsWhereItIsDropped() {
        val r = rig()
        val to = r.v.slotRect(5)
        liftTo(r, 0, to.centerX(), to.centerY())
        assertEquals("held 0.5 s: slot 1 lifted", 0, r.v.liftedSlot)
        ev(r.v, MotionEvent.ACTION_MOVE, to.centerX() - to.width() * 0.45f, to.centerY() - 12f)     // mid-drag: the finger short of slot 6
        save(draw(r.v), "edit_lifted")
        ev(r.v, MotionEvent.ACTION_MOVE, to.centerX(), to.centerY())
        up(r, to.centerX(), to.centerY())
        assertEquals(listOf<CastBarArrange.Act>(CastBarArrange.Act.Move(0, 5)), r.edits)
        assertTrue("no cast on the drop", r.taps.isEmpty())
        assertEquals(-1, r.v.liftedSlot)
        // shown at once: slot 6 wears Lightning Bolt's icon (its middle as slot 1's was), slot 1 Lightning Shield's
        val after = draw(r.v)
        val before = draw(rig().v)
        fun mean(bm: Bitmap, s: RectF): IntArray {
            val m = IntArray(3); var n = 0
            for (x in (s.left + s.width() * 0.25f).toInt() until (s.right - s.width() * 0.25f).toInt())
                for (y in (s.top + s.height() * 0.25f).toInt() until (s.bottom - s.height() * 0.25f).toInt()) {
                    val c = bm.getPixel(x, y); m[0] += Color.red(c); m[1] += Color.green(c); m[2] += Color.blue(c); n++
                }
            return IntArray(3) { m[it] / n }
        }
        val was1 = mean(before, r.v.slotRect(0)); val now6 = mean(after, r.v.slotRect(5)); val was6 = mean(before, r.v.slotRect(5))
        assertTrue("slot 6 wears slot 1's icon, lit (${was1.toList()} / ${now6.toList()})", (0..2).all { kotlin.math.abs(was1[it] - now6[it]) <= 4 })
        assertTrue("... not its own any more (${was6.toList()})", (0..2).any { kotlin.math.abs(was6[it] - now6[it]) > 8 })
        // a tap meanwhile casts nothing (the cells are the old ones until the add-on's document)
        tap(r, 5)
        assertTrue(r.taps.isEmpty())
        // the document comes: taps again
        r.v.update(CastStripModel.parse(JSONObject(doc.toString().replace("\"s\":1,", "\"s\":9,")))!!)
        r.v.update(CastStripModel.parse(doc)!!)
        tap(r, 0)
        assertEquals(listOf(0), r.taps)
    }

    @Test fun offTheBarRemovesAndOnItselfDoesNothing() {
        val r = rig()
        val s = r.v.slotRect(1)
        liftTo(r, 1, s.centerX(), -120f)
        save(draw(r.v), "edit_lifted_off")
        up(r, s.centerX(), -120f)
        assertEquals(listOf<CastBarArrange.Act>(CastBarArrange.Act.Remove(1)), r.edits)
        val r2 = rig()
        val s3 = r2.v.slotRect(3)
        liftTo(r2, 3, s3.centerX() + 6f, s3.centerY())
        up(r2, s3.centerX() + 6f, s3.centerY())
        assertTrue("dropped on itself: nothing sent, nothing cast", r2.edits.isEmpty() && r2.taps.isEmpty())
        // a quick drag before the hold: no lift (the strip's own finger)
        val r3 = rig()
        val a = r3.v.slotRect(0)
        down(r3.v, a.centerX(), a.centerY()); pause(30)
        ev(r3.v, MotionEvent.ACTION_MOVE, a.centerX() + 80f, a.centerY()); pause(CastBarArrange.HOLD_MS + 50)
        assertEquals(-1, r3.v.liftedSlot)
        up(r3, a.centerX() + 80f, a.centerY())
        assertTrue(r3.edits.isEmpty() && r3.taps.isEmpty())
        // an empty slot does not lift (its hold is the + tap at the release)
        val r4 = rig()
        val e = r4.v.slotRect(2)
        down(r4.v, e.centerX(), e.centerY()); pause(CastBarArrange.HOLD_MS + 50)
        assertEquals(-1, r4.v.liftedSlot)
        up(r4, e.centerX(), e.centerY())
        assertTrue("cb21: its release is the first tap (the + shows)", r4.edits.isEmpty())
        assertEquals(2, r4.v.armed)
    }

    @Test fun inAFightATapStillCastsAndEditsAreRefused() {
        val r = rig()
        r.v.fight(CastStripModel.Combat.STAY, fighting = true)
        save(draw(r.v), "edit_fight_plus")
        tap(r, 0)
        assertEquals("a tap still casts", listOf(0), r.taps)
        tap(r, 2)
        assertEquals("a + tap: the hint only", listOf<CastBarArrange.Act>(CastBarArrange.Act.Fight), r.edits)
        assertEquals("no + in a fight", -1, r.v.armed)
        val s = r.v.slotRect(1); val to = r.v.slotRect(5)
        liftTo(r, 1, to.centerX(), to.centerY())
        assertEquals("nothing lifts in a fight", -1, r.v.liftedSlot)
        up(r, to.centerX(), to.centerY())
        assertEquals("held and dragged: the hint again, no move", listOf<CastBarArrange.Act>(CastBarArrange.Act.Fight, CastBarArrange.Act.Fight), r.edits)
        assertEquals(listOf(0), r.taps)
        // held in a fight and let go where it was: it casts
        down(r.v, s.centerX(), s.centerY()); pause(CastBarArrange.HOLD_MS + 50); up(r, s.centerX(), s.centerY())
        assertEquals(listOf(0, 1), r.taps)
        // the add-on's lockdown alone counts as a fight
        val r2 = rig()
        r2.v.update(CastStripModel.parse(JSONObject(doc.toString().replace("\"n\":8,", "\"n\":8,\"fight\":true,")))!!)
        liftTo(r2, 0, to.centerX(), to.centerY())
        assertEquals(-1, r2.v.liftedSlot)
        // a fight that starts under a lifted slot drops it (nothing sent)
        val r3 = rig()
        liftTo(r3, 0, to.centerX(), to.centerY())
        assertEquals(0, r3.v.liftedSlot)
        r3.v.fight(CastStripModel.Combat.STAY, fighting = true)
        assertEquals(-1, r3.v.liftedSlot)
        up(r3, to.centerX(), to.centerY())
        assertTrue(r3.edits.isEmpty())
    }

    // ---------------------------------------------------------------- the + 's room: WoW Defaults > Tap to cast, that slot, its chooser

    private fun book() = SpellsModel.parse(JSONObject("""{"type":"spells","v":"s9","s":{"lines":[{"k":1,"n":"General"},{"k":2,"n":"Elemental"}],
        "items":[{"n":"Lightning Bolt","t":1,"id":403,"a":403,"sl":1,"ln":2,"i":136048},{"n":"Healing Wave","t":1,"id":331,"a":331,"sl":2,"ln":2,"i":136052}],
        "win":{"croom":5,"open":0,"close":1}}}"""))!!
    private fun map() = PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m159","m":{"page":1,"pages":3,
        "sets":[{"set":1,"slots":[{"pos":4,"s":4,"kind":"none"}]}],"commands":[],"binds":[],"mounts":[],"items":[]}}"""))!!
    private fun ctl(pos: Int, view: String = "castbar", note: String = "touch-pos") =
        PadMapModel.parseCtl(JSONObject("""{"type":"padtabctl","v":"p67","c":{"on":true,"focus":"buttons","set":1,"shown":1,"pos":$pos,
        "page":1,"view":"$view","top":"normal","lay":"swap","tcur":1,"note":"$note"}}"""))!!

    @Test fun thePlusOpensTheRoomsChooserOnThatSlot() {
        HomeSettings.init(app)
        val sideWas = HomeSettings.castBarSide
        HomeSettings.castBarSide = CastStripModel.Side.BOTH
        try {
            CastStripModel.Live.set(CastStripModel.parse(doc)!!)
            val cells = ArrayList<List<Pair<String, Int>>>()
            val v = ControllerView(app, { c -> cells += c; true })
            v.update(book()); v.onPadMap(map())
            v.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, 1240, 960)
            v.openOnCastBar("castbar", 5, chooser = true)
            assertTrue(v.enterRoom())
            val open = cells.first { it.contains("spells" to 5) }
            val tail = CastStripModel.ctlTabCells() + (PadMapModel.ROW to PadMapModel.colPos(5))
            assertEquals("the room's own open (its hold first), then WoW Defaults > Tap to cast and slot 5",
                "spells" to 5, open.first())
            assertEquals(tail, open.takeLast(tail.size))
            assertEquals("castbar", v.page().currentView())
            assertFalse("not before the room says so", v.page().chooserOpen())
            v.onPadTabCtl(ctl(1, note = "tab"))
            assertFalse("the tab's echo on another slot: not yet", v.page().chooserOpen())
            v.onPadTabCtl(ctl(5))
            assertTrue("the echo on slot 5: the chooser is open", v.page().chooserOpen())
            assertEquals("spells", v.page().chooserTab())
            // the next open is the usual one (slot 1, no chooser)
            v.onPadTabCtl(ctl(5, note = "leave"))
            v.openOnCastBar()
            cells.clear(); v.enterRoom()
            val o2 = cells.first { it.contains("spells" to 5) }
            assertEquals(PadMapModel.ROW to PadMapModel.colPos(1), o2.last())
            v.onPadTabCtl(ctl(1))
            assertFalse("no chooser for the usual open", v.page().chooserOpen())
        } finally { HomeSettings.castBarSide = sideWas }
    }
}

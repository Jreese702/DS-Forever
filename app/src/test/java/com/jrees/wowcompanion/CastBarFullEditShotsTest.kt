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
 * cb21 THE BAR'S FULL-SCREEN EDIT (the user, 2026-12-07: "I think we should have the whole bar slide to full screen mode so that all of
 * the slots can be seen. rather than sliding the skill around I want to be able to hold it whereever on the screen and drop it into a
 * slot. (and add a trashcan somewhere that is clear that I can drop the skill there to remove it) if a skill gets dropped on top of
 * another one then swap them. on the touch to add, I want the buttons to be blank and the + to appear after the first press and then
 * the second press add the skill."), the real [CastStripView] handing its held finger to the real [CastBarEditView] the way Home does
 * (HomeView.castEditHand; here the page is Home's whole page and the bar lies at its foot):
 *   - the 0.5 s hold on a set slot opens the page (it slides out from the bar), the skill still under the finger;
 *   - dropped on a set slot = the swap, on an empty one = the move, on the trash = removed, anywhere else = nothing;
 *   - on the page a set slot is lifted again by dragging it; a blank slot's first tap shows its +, the second asks for the chooser
 *     (the page shuts); a tap elsewhere takes the + away; Done slides it back;
 *   - a fight shuts it at once with the lifted skill dropped, nothing sent.
 * CASTBAR_FULL_SHOTS_DIR: the pictures (full_0 .. full_7); CLOCK_ART_ROOT: the art root.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CastBarFullEditShotsTest {
    private val out: File? = System.getenv("CASTBAR_FULL_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val w = 1240
    private val h = 960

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

    private class Rig(val strip: CastStripView, val page: CastBarEditView, val sx: Float, val sy: Float) {
        val taps = ArrayList<Int>()
        val edits = ArrayList<CastBarArrange.Act>()
        var closed = 0
    }

    private fun rig(): Rig {
        lateinit var r: Rig
        val strip = CastStripView(app) { i -> r.taps += i }
        val page = CastBarEditView(app)
        strip.side = CastStripModel.Side.BOTH
        val b = CastStripModel.parse(doc)!!
        strip.update(b); page.update(b)
        val pl = CastStripModel.place(CastStripModel.Side.BOTH, w.toFloat(), h.toFloat(), UiKit.MODULE_GAP)!!
        strip.measure(View.MeasureSpec.makeMeasureSpec(pl.w.toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(pl.h.toInt(), View.MeasureSpec.EXACTLY))
        val sx = (w - pl.w) / 2f; val sy = h - pl.h - UiKit.MODULE_GAP
        strip.layout(sx.toInt(), sy.toInt(), (sx + pl.w).toInt(), (sy + pl.h).toInt())
        page.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        page.layout(0, 0, w, h)
        r = Rig(strip, page, strip.left.toFloat(), strip.top.toFloat())
        strip.onEdit = { a -> r.edits += a }
        page.onAct = { a -> r.edits += a }
        page.onClosed = { r.closed++ }
        // Home's hand (HomeView.castEditHand), the page at 0, 0: the bar's box and its slots in the page's px
        strip.editHand = object : CastStripView.EditHand {
            override fun start(from: CastStripView, slot: Int, rawX: Float, rawY: Float): Boolean {
                val boxes = (0 until CastStripModel.SLOTS).map { i -> if (i in from.slotsInView()) from.slotRect(i).apply { offset(r.sx, r.sy) } else null }
                page.open(RectF(r.sx, r.sy, r.sx + from.width, r.sy + from.height), boxes, slot, rawX, rawY)
                return true
            }
            override fun move(rawX: Float, rawY: Float) = page.fingerMove(rawX, rawY)
            override fun up(rawX: Float, rawY: Float) = page.fingerUp(rawX, rawY)
            override fun cancel() = page.fingerCancel()
        }
        return r
    }

    /** Home's page: the ground, the bar at its foot, the edit page over it all */
    private fun draw(r: Rig): Bitmap {
        repeat(2) { ShadowLooper.idleMainLooper() }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink)
        c.save(); c.translate(r.sx, r.sy); r.strip.draw(c); c.restore()
        if (r.page.isOpen) r.page.draw(c)
        return b
    }
    private fun save(b: Bitmap, name: String) { out?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }

    private var t0 = 0L
    /** a finger event at page px [x], [y] to the bar (its own px, the screen's raw = the page's) */
    private fun barEv(r: Rig, a: Int, x: Float, y: Float) {
        val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), a, x, y, 0); e.offsetLocation(-r.sx, -r.sy); r.strip.onTouchEvent(e); e.recycle()
    }
    private fun pageEv(r: Rig, a: Int, x: Float, y: Float) {
        val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), a, x, y, 0); r.page.onTouchEvent(e); e.recycle()
    }
    private fun pause(ms: Long) { ShadowSystemClock.advanceBy(Duration.ofMillis(ms)); ShadowLooper.idleMainLooper() }
    private fun barSlot(r: Rig, i: Int) = r.strip.slotRect(i).apply { offset(r.sx, r.sy) }
    private fun pageSlot(i: Int) = CastBarArrange.EditLay.slot(i, w.toFloat(), h.toFloat()).let { RectF(it.l, it.t, it.r, it.b) }
    private fun trash() = CastBarArrange.EditLay.trash(w.toFloat(), h.toFloat()).let { RectF(it.l, it.t, it.r, it.b) }
    private fun tapPage(r: Rig, x: Float, y: Float) { t0 = SystemClock.uptimeMillis(); pageEv(r, MotionEvent.ACTION_DOWN, x, y); pause(40); pageEv(r, MotionEvent.ACTION_UP, x, y); pause(20) }
    /** a finger on the page dragged from [a] to [b] in steps (left down) */
    private fun dragPage(r: Rig, a: RectF, bx: Float, by: Float) {
        t0 = SystemClock.uptimeMillis()
        pageEv(r, MotionEvent.ACTION_DOWN, a.centerX(), a.centerY()); pause(30)
        for (k in 1..8) { pageEv(r, MotionEvent.ACTION_MOVE, a.centerX() + (bx - a.centerX()) * k / 8f, a.centerY() + (by - a.centerY()) * k / 8f); pause(16) }
    }
    /** the bar's slot [i] held past the hold (the page opens) */
    private fun holdBar(r: Rig, i: Int) {
        val s = barSlot(r, i)
        t0 = SystemClock.uptimeMillis()
        barEv(r, MotionEvent.ACTION_DOWN, s.centerX(), s.centerY())
        pause(CastBarArrange.HOLD_MS + 20)
    }
    private fun settle() = pause(CastBarArrange.SLIDE_MS + 20)

    private fun reds(bm: Bitmap, s: RectF): Int {
        var n = 0
        for (x in s.left.toInt() until s.right.toInt() step 2) for (y in s.top.toInt() until s.bottom.toInt() step 2) {
            val c = bm.getPixel(x, y); if (Color.red(c) > 180 && Color.green(c) < 90 && Color.blue(c) < 80) n++
        }
        return n
    }
    private fun golds(bm: Bitmap, s: RectF): Int {
        var n = 0
        for (x in (s.left + s.width() * 0.3f).toInt() until (s.right - s.width() * 0.3f).toInt())
            for (y in (s.top + s.height() * 0.3f).toInt() until (s.bottom - s.height() * 0.3f).toInt()) {
                val c = bm.getPixel(x, y); if (Color.red(c) > 170 && Color.green(c) > 120 && Color.blue(c) < 110) n++
            }
        return n
    }

    @Test fun theHoldSlidesTheBarOutAndADropOnASetSlotSwaps() {
        val r = rig()
        save(draw(r), "full_0_bar_at_rest")
        holdBar(r, 0)
        assertTrue("held 0.5 s: the page opens", r.page.isOpen)
        assertEquals("slot 1 lifted on the page (not in the bar)", 0, r.page.lifted)
        assertEquals(-1, r.strip.liftedSlot)
        // mid-slide: the bar's well and slots on their way out
        ShadowSystemClock.advanceBy(Duration.ofMillis(CastBarArrange.SLIDE_MS / 2))
        save(draw(r), "full_1_sliding_out")
        settle()
        // the finger (still the bar's) carries the skill across the page onto slot 2 (Healing Wave): mid-way, then over it
        val s0 = barSlot(r, 0); val to = pageSlot(1)
        for (k in 1..10) { barEv(r, MotionEvent.ACTION_MOVE, s0.centerX() + (to.centerX() - s0.centerX()) * k / 10f, s0.centerY() + (to.centerY() - s0.centerY()) * k / 10f); pause(16) }
        save(draw(r), "full_2_dragging_onto_a_set_slot")
        barEv(r, MotionEvent.ACTION_UP, to.centerX(), to.centerY()); pause(20)
        assertEquals("dropped on a set slot: the two swap (the add-on's CB.move)", listOf<CastBarArrange.Act>(CastBarArrange.Act.Move(0, 1)), r.edits)
        assertTrue("no cast", r.taps.isEmpty())
        assertTrue("the page stays open for more", r.page.isOpen && r.page.shown)
        save(draw(r), "full_3_swapped_shown_at_once")
    }

    @Test fun theTrashRemovesAndNowhereChangesNothing() {
        val r = rig()
        holdBar(r, 0)
        barEv(r, MotionEvent.ACTION_UP, barSlot(r, 0).centerX(), barSlot(r, 0).centerY()); pause(20)
        settle()
        assertTrue("let go where it was: nothing sent, the page open", r.edits.isEmpty() && r.page.isOpen)
        val bm0 = draw(r)
        save(bm0, "full_4_page_open")
        // drag set slot 4 (the potion) onto the trash: the can glows red under it
        dragPage(r, pageSlot(3), trash().centerX(), trash().centerY())
        assertEquals(3, r.page.lifted)
        val bm = draw(r)
        save(bm, "full_5_over_the_trash")
        assertTrue("the trash glows red under the skill (${reds(bm, trash())} vs ${reds(bm0, trash())})", reds(bm, trash()) > reds(bm0, trash()) + 200)
        pageEv(r, MotionEvent.ACTION_UP, trash().centerX(), trash().centerY()); pause(20)
        assertEquals(listOf<CastBarArrange.Act>(CastBarArrange.Act.Remove(3)), r.edits)
        pause(CastBarArrange.ECHO_MS + 50)                                 // (no add-on here: the shown edit's wait runs out)
        // onto an empty slot: the move
        dragPage(r, pageSlot(5), pageSlot(6).centerX(), pageSlot(6).centerY())
        pageEv(r, MotionEvent.ACTION_UP, pageSlot(6).centerX(), pageSlot(6).centerY()); pause(20)
        assertEquals(CastBarArrange.Act.Move(5, 6), r.edits.last())
        pause(CastBarArrange.ECHO_MS + 50)
        // anywhere else (the title row, a gap at the page's edge): nothing
        val n = r.edits.size
        dragPage(r, pageSlot(1), w / 2f, 50f); pageEv(r, MotionEvent.ACTION_UP, w / 2f, 50f); pause(20)
        dragPage(r, pageSlot(1), 30f, h - 30f); pageEv(r, MotionEvent.ACTION_UP, 30f, h - 30f); pause(20)
        assertEquals("dropped where no slot is: nothing changes", n, r.edits.size)
        // a set slot's tap on the page casts nothing
        tapPage(r, pageSlot(1).centerX(), pageSlot(1).centerY())
        assertTrue(r.taps.isEmpty())
        assertEquals(n, r.edits.size)
    }

    @Test fun aBlankSlotsFirstTapShowsThePlusTheSecondAdds() {
        val r = rig()
        holdBar(r, 0)
        barEv(r, MotionEvent.ACTION_UP, barSlot(r, 0).centerX(), barSlot(r, 0).centerY()); settle()
        val before = draw(r)
        assertEquals("blank at first", golds(before, pageSlot(6)), golds(before, pageSlot(7)))
        tapPage(r, pageSlot(2).centerX(), pageSlot(2).centerY())
        assertEquals(2, r.page.armed)
        assertTrue("the first tap: no chooser", r.edits.isEmpty())
        val bm = draw(r)
        save(bm, "full_6_plus_after_the_first_tap")
        assertTrue("slot 3 wears its + (${golds(bm, pageSlot(2))} vs ${golds(bm, pageSlot(4))})", golds(bm, pageSlot(2)) > golds(bm, pageSlot(4)) + 30)
        // a tap elsewhere takes it away; again on slot 3: + then the chooser (the page shuts)
        tapPage(r, w / 2f, 50f)
        assertEquals(-1, r.page.armed)
        tapPage(r, pageSlot(2).centerX(), pageSlot(2).centerY())
        tapPage(r, pageSlot(2).centerX(), pageSlot(2).centerY())
        assertEquals(listOf<CastBarArrange.Act>(CastBarArrange.Act.Add(2)), r.edits)
        assertFalse("the chooser's room opens: the page is shut", r.page.isOpen)
        assertEquals(1, r.closed)
    }

    @Test fun doneSlidesItBackAndAFightShutsItWithNothingSent() {
        val r = rig()
        holdBar(r, 0)
        barEv(r, MotionEvent.ACTION_UP, barSlot(r, 0).centerX(), barSlot(r, 0).centerY()); settle()
        val d = CastBarArrange.EditLay.done(w.toFloat(), h.toFloat())
        tapPage(r, (d.l + d.r) / 2f, (d.t + d.b) / 2f)
        assertTrue("Done: sliding back", r.page.isOpen && !r.page.shown)
        ShadowSystemClock.advanceBy(Duration.ofMillis(CastBarArrange.SLIDE_MS / 2))
        save(draw(r), "full_7_sliding_back")
        settle(); draw(r)
        assertFalse("back in the bar", r.page.isOpen)
        assertTrue(r.edits.isEmpty())
        // a fight while a skill is held on the page: shut at once, the skill dropped, nothing sent
        holdBar(r, 1); settle()
        val to = pageSlot(6)
        barEv(r, MotionEvent.ACTION_MOVE, to.centerX(), to.centerY())
        assertEquals(1, r.page.lifted)
        r.page.fightClose()
        r.strip.fight(CastStripModel.Combat.STAY, fighting = true)
        assertFalse(r.page.isOpen)
        barEv(r, MotionEvent.ACTION_UP, to.centerX(), to.centerY()); pause(20)
        assertTrue("nothing half sent", r.edits.isEmpty())
        // in a fight the hold opens nothing (the hint only)
        holdBar(r, 0)
        assertFalse(r.page.isOpen)
        barEv(r, MotionEvent.ACTION_MOVE, barSlot(r, 5).centerX(), barSlot(r, 5).centerY())
        barEv(r, MotionEvent.ACTION_UP, barSlot(r, 5).centerX(), barSlot(r, 5).centerY())
        assertEquals(listOf<CastBarArrange.Act>(CastBarArrange.Act.Fight), r.edits)
        // the add-on's lockdown in the bar's document shuts an open page too
        val r2 = rig()
        holdBar(r2, 0); settle()
        r2.page.update(CastStripModel.parse(JSONObject(doc.toString().replace("\"n\":8,", "\"n\":8,\"fight\":true,")))!!)
        assertFalse(r2.page.isOpen)
    }
}

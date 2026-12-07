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
 * cb22 THE BAR'S EDIT IN PLACE (the user, 2026-12-07: "no I dont want a whole new page, just make sure that when editing it, the bare
 * slides over to be full sized if its only showing half, I dont want a whole new screen"; kept from the earlier ask: hold a skill and
 * drop it anywhere into a slot, a clear trash can, a drop on a skill swaps, blank slots with the + after the first tap), the real
 * [CastStripView] (a LEFT half: four of eight in view) handing its held finger to the real [CastBarEditView] the way Home does
 * (HomeView.castEditHand; here the view spans Home's page and the bar lies at its foot, the minimap's column beside it):
 *   - the 0.5 s hold on a set slot slides the bar out to the whole width on its own row (nothing dimmed, no page), the skill still under
 *     the finger; the bar's own view draws nothing meanwhile;
 *   - dropped on a set slot = the swap, on an empty one = the move, on the trash = removed (the skill shrinks over the can), anywhere
 *     else = nothing; let go where it was held = nothing;
 *   - a blank slot's first tap shows its +, the second asks for the chooser (the edit ends); Done or a tap off the bar slides it back;
 *   - a fight ends it at once with the lifted skill dropped, nothing sent.
 * CASTBAR_WIDE_SHOTS_DIR: the pictures (wide_0 .. wide_7); CLOCK_ART_ROOT: the art root.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CastBarWideEditShotsTest {
    private val out: File? = System.getenv("CASTBAR_WIDE_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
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
        strip.side = CastStripModel.Side.LEFT
        val b = CastStripModel.parse(doc)!!
        strip.update(b); page.update(b)
        val pl = CastStripModel.place(CastStripModel.Side.LEFT, w.toFloat(), h.toFloat(), UiKit.MODULE_GAP)!!
        strip.measure(View.MeasureSpec.makeMeasureSpec(pl.w.toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(pl.h.toInt(), View.MeasureSpec.EXACTLY))
        val sx = pl.l; val sy = pl.t
        strip.layout(sx.toInt(), sy.toInt(), (sx + pl.w).toInt(), (sy + pl.h).toInt())
        page.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        page.layout(0, 0, w, h)
        r = Rig(strip, page, strip.left.toFloat(), strip.top.toFloat())
        strip.onEdit = { a -> r.edits += a }
        page.onAct = { a -> r.edits += a }
        page.onClosed = { r.closed++; strip.underEdit = false }
        // Home's hand (HomeView.castEditHand), the view at 0, 0: the bar's box and all its slots (out of view: past its edge) in its px
        strip.editHand = object : CastStripView.EditHand {
            override fun start(from: CastStripView, slot: Int, rawX: Float, rawY: Float): Boolean {
                val boxes = (0 until CastStripModel.SLOTS).map { i -> from.slotRect(i).apply { offset(r.sx, r.sy) } }
                page.open(RectF(r.sx, r.sy, r.sx + from.width, r.sy + from.height), boxes, slot, rawX, rawY)
                from.underEdit = true
                return true
            }
            override fun move(rawX: Float, rawY: Float) = page.fingerMove(rawX, rawY)
            override fun up(rawX: Float, rawY: Float) = page.fingerUp(rawX, rawY)
            override fun cancel() = page.fingerCancel()
        }
        cur = r
        return r
    }

    /** Home's page: the ground, the chat column over the bar, the minimap's column beside it, the bar at its foot, the wide edit over it */
    private fun draw(r: Rig): Bitmap {
        repeat(2) { ShadowLooper.idleMainLooper() }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink)
        val g = UiKit.MODULE_GAP
        UiKit.module(c, RectF(g, g, w / 2f - 4f, r.sy - g))                 // (the chat's column)
        UiKit.module(c, RectF(w / 2f + 4f, g, w - g, h - g))                // (the minimap's column, down to the foot)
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
    private lateinit var cur: Rig
    private fun pageSlot(i: Int) = cur.page.lay().slot(i).let { RectF(it.l, it.t, it.r, it.b) }
    private fun trash() = cur.page.lay().trash.let { RectF(it.l, it.t, it.r, it.b) }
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
        save(draw(r), "wide_0_half_bar_at_rest")
        holdBar(r, 0)
        assertTrue("held 0.5 s: the bar widens", r.page.isOpen)
        assertTrue("the bar's own view hands its drawing over", r.strip.underEdit)
        assertEquals("slot 1 lifted (not in the bar's own view)", 0, r.page.lifted)
        assertEquals(-1, r.strip.liftedSlot)
        // mid-slide: the bar's plate and slots on their way out
        ShadowSystemClock.advanceBy(Duration.ofMillis(CastBarArrange.SLIDE_MS / 2))
        save(draw(r), "wide_1_sliding_out")
        settle()
        val lay = r.page.lay()
        assertEquals("in place: the bar's own row", r.sy, lay.wide.t, 0.5f)
        assertEquals("the whole width (the bar's own margin both sides)", w - r.sx, lay.wide.r, 0.5f)
        // the finger (still the bar's) carries the skill across the page onto slot 2 (Healing Wave): mid-way, then over it
        val s0 = barSlot(r, 0); val to = pageSlot(1)
        for (k in 1..10) { barEv(r, MotionEvent.ACTION_MOVE, s0.centerX() + (to.centerX() - s0.centerX()) * k / 10f, s0.centerY() + (to.centerY() - s0.centerY()) * k / 10f); pause(16) }
        save(draw(r), "wide_2_dragging_onto_a_set_slot")
        barEv(r, MotionEvent.ACTION_UP, to.centerX(), to.centerY()); pause(20)
        assertEquals("dropped on a set slot: the two swap (the add-on's CB.move)", listOf<CastBarArrange.Act>(CastBarArrange.Act.Move(0, 1)), r.edits)
        assertTrue("no cast", r.taps.isEmpty())
        assertTrue("the bar stays wide for more", r.page.isOpen && r.page.shown)
        save(draw(r), "wide_3_swapped_shown_at_once")
    }

    @Test fun theTrashRemovesAndNowhereChangesNothing() {
        val r = rig()
        holdBar(r, 0)
        barEv(r, MotionEvent.ACTION_UP, barSlot(r, 0).centerX(), barSlot(r, 0).centerY()); pause(20)
        settle()
        assertTrue("let go where it was: nothing sent, the bar still wide", r.edits.isEmpty() && r.page.isOpen)
        val bm0 = draw(r)
        save(bm0, "wide_4_open")
        // drag set slot 4 (the potion) onto the trash: the can glows red under it
        dragPage(r, pageSlot(3), trash().centerX(), trash().centerY())
        assertEquals(3, r.page.lifted)
        pause(CastBarArrange.TRASH_SHRINK_MS + 30)                        // (the shrink over the can runs its course)
        val bm = draw(r)
        save(bm, "wide_5_over_the_trash")
        assertTrue("the trash glows red under the skill (${reds(bm, trash())} vs ${reds(bm0, trash())})", reds(bm, trash()) > reds(bm0, trash()) + 200)
        // the skill shrank over the can (so the can stays seen round it)
        assertTrue("the held icon small over the can (${r.page.liftedSide} vs a slot's ${r.page.lay().side})",
            r.page.liftedSide < r.page.lay().side * 0.5f && r.page.liftedSide < trash().height() * 0.5f)
        pageEv(r, MotionEvent.ACTION_UP, trash().centerX(), trash().centerY()); pause(20)
        assertEquals(listOf<CastBarArrange.Act>(CastBarArrange.Act.Remove(3)), r.edits)
        pause(CastBarArrange.ECHO_MS + 50)                                 // (no add-on here: the shown edit's wait runs out)
        // onto an empty slot: the move
        dragPage(r, pageSlot(5), pageSlot(6).centerX(), pageSlot(6).centerY())
        pageEv(r, MotionEvent.ACTION_UP, pageSlot(6).centerX(), pageSlot(6).centerY()); pause(20)
        assertEquals(CastBarArrange.Act.Move(5, 6), r.edits.last())
        pause(CastBarArrange.ECHO_MS + 50)
        // anywhere else (high on the page, beside the can): nothing
        val n = r.edits.size
        dragPage(r, pageSlot(1), w / 2f, 50f); pageEv(r, MotionEvent.ACTION_UP, w / 2f, 50f); pause(20)
        dragPage(r, pageSlot(1), trash().left - 120f, trash().centerY()); pageEv(r, MotionEvent.ACTION_UP, trash().left - 120f, trash().centerY()); pause(20)
        assertEquals("dropped where no slot is: nothing changes", n, r.edits.size)
        assertTrue("still wide", r.page.isOpen && r.page.shown)
        // a set slot's tap in edit casts nothing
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
        save(bm, "wide_6_plus_after_the_first_tap")
        assertTrue("slot 3 wears its + (${golds(bm, pageSlot(2))} vs ${golds(bm, pageSlot(4))})", golds(bm, pageSlot(2)) > golds(bm, pageSlot(4)) + 30)
        // a tap elsewhere on the bar (its rim above the slots) takes it away; again on slot 3: + then the chooser (the edit ends)
        val wide = r.page.lay().wide
        tapPage(r, (pageSlot(2).left + pageSlot(3).right) / 2f, wide.t + 3f)
        assertEquals(-1, r.page.armed)
        assertTrue(r.page.shown)
        tapPage(r, pageSlot(2).centerX(), pageSlot(2).centerY())
        tapPage(r, pageSlot(2).centerX(), pageSlot(2).centerY())
        assertEquals(listOf<CastBarArrange.Act>(CastBarArrange.Act.Add(2)), r.edits)
        assertFalse("the chooser's room opens: the edit is over", r.page.isOpen)
        assertFalse(r.strip.underEdit)
        assertEquals(1, r.closed)
    }

    @Test fun doneSlidesItBackAndAFightShutsItWithNothingSent() {
        val r = rig()
        holdBar(r, 0)
        barEv(r, MotionEvent.ACTION_UP, barSlot(r, 0).centerX(), barSlot(r, 0).centerY()); settle()
        val d = r.page.lay().done
        tapPage(r, (d.l + d.r) / 2f, (d.t + d.b) / 2f)
        assertTrue("Done: sliding back", r.page.isOpen && !r.page.shown)
        ShadowSystemClock.advanceBy(Duration.ofMillis(CastBarArrange.SLIDE_MS / 2))
        save(draw(r), "wide_7_sliding_back")
        settle(); draw(r)
        assertFalse("back to its own size", r.page.isOpen)
        assertFalse("the bar's own view draws again", r.strip.underEdit)
        assertTrue(r.edits.isEmpty())
        // a tap off the bar (high on the page) ends the edit too
        holdBar(r, 0); barEv(r, MotionEvent.ACTION_UP, barSlot(r, 0).centerX(), barSlot(r, 0).centerY()); settle()
        tapPage(r, w / 2f, 50f)
        assertTrue("a tap off the bar: sliding back", !r.page.shown)
        settle(); draw(r)
        assertFalse(r.page.isOpen)
        assertTrue(r.edits.isEmpty())
        // a fight while a skill is held: ended at once, the skill dropped, nothing sent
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
        // the add-on's lockdown in the bar's document ends an open edit too
        val r2 = rig()
        holdBar(r2, 0); settle()
        r2.page.update(CastStripModel.parse(JSONObject(doc.toString().replace("\"n\":8,", "\"n\":8,\"fight\":true,")))!!)
        assertFalse(r2.page.isOpen)
    }
}

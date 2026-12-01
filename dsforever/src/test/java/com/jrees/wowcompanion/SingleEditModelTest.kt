package com.jrees.wowcompanion

import com.jrees.wowcompanion.SingleEditModel.Btn
import com.jrees.wowcompanion.SingleEditModel.Fx
import com.jrees.wowcompanion.SingleLayout.Doc
import com.jrees.wowcompanion.SingleLayout.Item
import com.jrees.wowcompanion.SingleLayout.Layout
import com.jrees.wowcompanion.SingleLayout.Part
import com.jrees.wowcompanion.SingleLayout.Tab
import com.jrees.wowcompanion.SinglePlayLayout.Box
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * SINGLE SCREEN MODE'S LAYOUT EDITOR, THE CONTROLS (SingleEditModel): the tabs on L / R, the cursor's walk, lift + nudge, the sticks, the
 * triggers, the text on L3 / R3, show / hide, the snap and its toggle, the buttons' row, Reset asked twice, Save / Cancel / Export, and
 * the touch's drag / corner / pinch. Pure.
 */
class SingleEditModelTest {
    @Before fun up() = SingleLayout.reset()
    @After fun down() = SingleLayout.reset()

    private val rule = mapOf(Part.MAP to Box(1584, 16, 1904, 336), Part.CHAT to Box(16, 220, 456, 752), Part.HINT to Box(640, 216, 1280, 288),
        Part.ROW to Box(526, 974, 1394, 1076))
    private val ruleIn = mapOf(Part.MAP to Box(1664, 16, 1904, 256), Part.CHAT to Box(16, 88, 456, 542))
    private var t = 1_000L
    private fun model(start: Doc = Doc()) = SingleEditModel(start, { if (it == Tab.HOME) rule else ruleIn }) { t }

    @Test fun lAndRSwitchTheTabsAndEachTabHasItsOwnBoxes() {
        val m = model()
        assertEquals(Tab.HOME, m.tab)
        assertEquals(listOf(Fx.Changed), m.key("PADRSHOULDER"))
        assertEquals(Tab.COMBAT, m.tab)
        assertEquals(ruleIn[Part.MAP], m.boxOf(Part.MAP))
        m.key("PADLSHOULDER")
        assertEquals(Tab.HOME, m.tab)
        assertEquals(rule[Part.MAP], m.boxOf(Part.MAP))
    }

    @Test fun theDpadWalksEveryPieceAndWraps() {
        val m = model()
        val seen = LinkedHashSet<Part>()
        repeat(Part.values().size) { seen += m.sel; m.key("PADDRIGHT") }
        assertEquals(Part.values().toSet(), seen)
        assertEquals(Part.MAP, m.sel)
        m.key("PADDLEFT")
        assertEquals(Part.WINGS, m.sel)
        m.key("PADDDOWN")
        assertEquals(Part.MAP, m.sel)
    }

    @Test fun aLiftsAndTheDpadNudgesOneGridStepThenOnePxWithTheSnapOff() {
        val m = model()
        m.key("PAD1")
        assertTrue(m.lifted)
        m.key("PADDLEFT")
        assertEquals(Box(1576, 16, 1896, 336), m.boxOf(Part.MAP))
        assertTrue("pinned now", m.pinned(Part.MAP))
        m.key("PADDDOWN")
        assertEquals(24, m.boxOf(Part.MAP)!!.t)
        m.key("PAD4")                                                    // Y: the snap off
        assertFalse(m.snap)
        m.key("PADDRIGHT")
        assertEquals(1577, m.boxOf(Part.MAP)!!.l)
        m.key("PAD2")                                                    // B: down (not a cancel while lifted)
        assertFalse(m.lifted)
        assertEquals(Part.MAP, m.sel)
    }

    @Test fun theLeftStickMovesTheRightStickSizesWidthAndHeightApartAndLettingGoSnaps() {
        val m = model()
        val b0 = m.boxOf(Part.CHAT)!!
        m.select(Part.CHAT)
        for (i in 0 until 20) m.sticks(1f, 0f, 0f, 0f, 16)
        val moved = m.boxOf(Part.CHAT)!!
        assertTrue(moved.l > b0.l)
        assertEquals(b0.w, moved.w); assertEquals(b0.t, moved.t)
        m.sticks(0f, 0f, 0f, 0f, 16)                                       // let go: on the grid
        assertEquals(0, m.boxOf(Part.CHAT)!!.l % 8)
        val b1 = m.boxOf(Part.CHAT)!!
        for (i in 0 until 20) m.sticks(0f, 0f, 1f, 0f, 16)
        val wide = m.boxOf(Part.CHAT)!!
        assertTrue("wider", wide.w > b1.w)
        assertEquals("the height kept", b1.h, wide.h)
        for (i in 0 until 20) m.sticks(0f, 0f, 0f, -1f, 16)                // up: taller
        assertTrue(m.boxOf(Part.CHAT)!!.h > b1.h)
        m.sticks(0f, 0f, 0f, 0f, 16)
        val s = m.boxOf(Part.CHAT)!!
        assertEquals(0, s.r % 8); assertEquals(0, s.b % 8)
        // inside the dead zone nothing moves
        assertTrue(m.sticks(0.1f, 0.1f, 0.1f, 0.1f, 16).isEmpty())
    }

    @Test fun theTriggersSizeAboutTheMiddle() {
        val m = model()
        m.select(Part.CHAT)
        val b = m.boxOf(Part.CHAT)!!
        m.key(DirectPadKeys.RT)
        val g = m.boxOf(Part.CHAT)!!
        assertTrue(g.w > b.w && g.h > b.h)
        assertTrue(kotlin.math.abs((g.l + g.r) / 2 - (b.l + b.r) / 2) <= 8)
        m.key(DirectPadKeys.LT); m.key(DirectPadKeys.LT)
        assertTrue(m.boxOf(Part.CHAT)!!.w < b.w)
    }

    @Test fun l3AndR3StepTheTextOnePxAndAPieceWithoutTextSaysSo() {
        val m = model()
        m.select(Part.CHAT)
        assertEquals(26, m.textPx(Part.CHAT))
        m.key("PADRSTICK"); m.key("PADRSTICK")
        assertEquals(28, m.textPx(Part.CHAT))
        m.key("PADLSTICK")
        assertEquals(27, m.textPx(Part.CHAT))
        assertTrue(m.info().contains("text 27 px"))
        m.select(Part.MAP)
        assertTrue(m.key("PADRSTICK").isEmpty())
        assertNull(m.textPx(Part.MAP))
        assertEquals("No text on this piece", m.note)
        // the floor and the ceiling
        m.select(Part.HINT)
        repeat(60) { m.textStep(-1) }
        assertEquals(Math.round(SingleType.BODY * SingleLayout.TEXT_MIN), m.textPx(Part.HINT))
        repeat(80) { m.textStep(1) }
        assertEquals(Math.round(SingleType.BODY * SingleLayout.TEXT_MAX), m.textPx(Part.HINT))
    }

    @Test fun xHidesAndShowsThePieceInThisLayoutOnly() {
        val m = model()
        m.select(Part.ROW)
        m.key("PAD3")
        assertTrue(m.hidden(Part.ROW))
        assertFalse(m.hidden(Part.ROW, Tab.COMBAT))
        assertTrue(m.info().contains("hidden"))
        m.key("PAD3")
        assertFalse(m.hidden(Part.ROW))
        assertFalse("back to plain: nothing changed", m.changed)
    }

    @Test fun theWingsMoveBySpreadAndLiftAndSizeByTheirScale() {
        val m = model()
        m.select(Part.WINGS)
        m.key("PAD1"); m.key("PADDRIGHT"); m.key("PADDUP")
        assertEquals(SingleLayout.SPREAD_STEP, m.wings().spread)
        assertEquals(SingleLayout.LIFT_STEP, m.wings().lift)
        m.key(DirectPadKeys.RT)
        assertEquals(1f + SingleLayout.SCALE_STEP, m.wings().scale, 0.0001f)
        assertTrue(m.info().contains("spread +16"))
        assertEquals(1f, m.wings(Tab.COMBAT).scale, 0f)
        assertEquals(listOf(21, 21, 21, 20, 20, 20), SingleLayout.wingsWire(m.draft).toList())
    }

    @Test fun selectOpensTheButtonsRowAndAPressesThem() {
        val m = model()
        m.key("PADBACK")
        assertEquals(0, m.bar)
        m.key("PADDRIGHT")                                               // Text +
        m.select(Part.CHAT)
        assertEquals(listOf(Fx.Changed), m.key("PAD1"))
        assertEquals(27, m.textPx(Part.CHAT))
        repeat(10) { m.key("PADDRIGHT") }
        assertEquals(Btn.values().size - 1, m.bar)
        assertEquals(listOf(Fx.Save), m.key("PAD1"))
        m.key("PADDLEFT")
        assertEquals(listOf(Fx.Cancel), m.key("PAD1"))
        m.key("PADDLEFT")
        assertEquals(listOf(Fx.Export), m.key("PAD1"))
        m.key("PAD2")
        assertNull(m.bar)
    }

    @Test fun startSavesAndBCancels() {
        val m = model()
        assertEquals(listOf(Fx.Save), m.key("PADFORWARD"))
        assertEquals(listOf(Fx.Cancel), m.key("PAD2"))
    }

    @Test fun resetAsksTwiceAndPutsOnlyThisTabBackToTheShippedDefault() {
        val baked = Doc(home = Layout(mapOf(Part.MAP to Item(Box(16, 16, 216, 216)))))
        SingleLayout.baked = baked
        val start = Doc(home = Layout(mapOf(Part.CHAT to Item(Box(0, 0, 300, 300)))), combat = Layout(mapOf(Part.CHAT to Item(text = 1.5f))))
        val m = model(start)
        assertTrue(m.press(Btn.RESET).isEmpty())
        assertTrue(m.note!!.contains("again"))
        t += 1000
        assertEquals(listOf(Fx.Changed), m.press(Btn.RESET))
        assertEquals(baked.home, m.draft.home)
        assertEquals("Combat layout untouched", start.combat, m.draft.combat)
        // too slow: asked again
        m.tabTo(Tab.COMBAT)
        m.press(Btn.RESET); t += SingleEditModel.RESET_ASK_MS + 1
        assertTrue(m.press(Btn.RESET).isEmpty())
        assertEquals(start.combat, m.draft.combat)
    }

    @Test fun touchDragsMoveCornersResizeAndAPinchScales() {
        val m = model()
        m.select(Part.CHAT)
        m.moveBy(13, -7)
        assertEquals(Box(29, 213, 469, 745), m.boxOf(Part.CHAT))
        m.moveBy(0, 0, end = true)
        assertEquals(Box(32, 216, 472, 748), m.boxOf(Part.CHAT))       // on the grid at the finger's lift, the size kept
        m.corner(2, 40, 20, end = true)                                  // the bottom-right handle: width and height apart
        val c = m.boxOf(Part.CHAT)!!
        assertEquals(32, c.l); assertEquals(216, c.t)
        assertEquals(512, c.r); assertEquals(768, c.b)
        m.corner(0, -16, 0, end = true)                                  // the top-left handle: only its own edges
        assertEquals(16, m.boxOf(Part.CHAT)!!.l); assertEquals(512, m.boxOf(Part.CHAT)!!.r)
        val before = m.boxOf(Part.CHAT)!!
        m.scaleBy(0.5f, end = true)
        assertTrue(m.boxOf(Part.CHAT)!!.w < before.w)
        // never smaller than the least, never off the screen
        repeat(10) { m.scaleBy(0.3f) }
        val s = m.boxOf(Part.CHAT)!!
        assertTrue(s.w >= SingleLayout.MIN_W && s.h >= SingleLayout.MIN_H)
        m.moveBy(-5000, -5000)
        assertEquals(0, m.boxOf(Part.CHAT)!!.l); assertEquals(0, m.boxOf(Part.CHAT)!!.t)
    }

    @Test fun theDraftChangesNothingSavedUntilTheHostSaves() {
        val start = Doc()
        val m = model(start)
        m.select(Part.CHAT); m.key("PADRSTICK")
        assertTrue(m.changed)
        assertEquals(start, m.orig)
        assertNotEquals(start, m.draft)
        assertEquals(Doc(), SingleLayout.live)
    }
}

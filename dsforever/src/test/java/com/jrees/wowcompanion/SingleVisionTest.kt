package com.jrees.wowcompanion

import com.jrees.wowcompanion.SingleVision.State
import com.jrees.wowcompanion.SingleVision.Surface
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** the top-screen vision's tokens (SingleVision, proposed; docs/SINGLE_SCREEN_VISION.md): one scale of each, the bottom screen's motion */
class SingleVisionTest {
    @Test fun oneTypeScaleOfThreeSizesNothingBetween() {
        assertArrayEquals(floatArrayOf(SingleType.TITLE, SingleType.BODY, SingleType.SMALL), SingleVision.SIZES, 0f)
        assertEquals(SingleType.BODY, SingleVision.nearest(24f), 0f)       // the user's 24 px chat lands on the body size
        assertEquals(SingleType.SMALL, SingleVision.nearest(21f), 0f)
        assertEquals(SingleType.TITLE, SingleVision.nearest(40f), 0f)
    }

    @Test fun theSurfacesStepUpAndOnlyATakeoverIsNearlySolid() {
        val a = Surface.values().map { it.alpha }
        assertEquals("ordered glass < plate < sheet < solid", a.sorted(), a)
        assertTrue("a dock lets the game through", Surface.GLASS.alpha < 128)
        assertEquals(SingleType.R, SingleVision.R, 0f)
    }

    @Test fun theControllerStepsBackBehindEveryMenuAndTheDocksGo() {
        for (s in State.values()) {
            val menu = s != State.EXPLORE && s != State.COMBAT
            assertEquals(s.name, !menu, SingleVision.docksShown(s))
            assertEquals(s.name, menu, SingleVision.controllerAlpha(s) < 1f)
            assertEquals(s.name, menu, SingleVision.dim(s) > 0f)
            assertTrue("$s dims less than the shipped 0.55", SingleVision.dim(s) < SingleLook.DIM_PANEL)
        }
        assertTrue("a room steps the controller further back than the menu", SingleVision.controllerAlpha(State.ROOM) < SingleVision.controllerAlpha(State.HOME_MENU))
    }

    @Test fun oneMotionTheBottomScreensAndEveryZoomStartsOnItsPiece() {
        assertEquals(Motion.MODULE_OPEN, SingleVision.OPEN_MS)
        assertEquals(Motion.MODULE_CLOSE, SingleVision.CLOSE_MS)
        assertEquals(SinglePlayLayout.GROW_MS, SingleVision.GLIDE_IN_MS)
        val from = floatArrayOf(16f, 704f, 392f, 968f); val to = floatArrayOf(480f, 40f, 1440f, 760f)
        assertArrayEquals(from, SingleVision.zoomBox(from, to, 0f), 0f)
        assertArrayEquals(to, SingleVision.zoomBox(from, to, 1f), 0f)
        assertArrayEquals(floatArrayOf(248f, 372f, 916f, 864f), SingleVision.zoomBox(from, to, 0.5f), 0.01f)
    }

    @Test fun theWingsFadeOutBehindEveryMenuOnAFreeCode() {
        for (s in State.values()) assertEquals(s.name, if (SingleVision.docksShown(s)) 1f else 0f, SingleVision.wingsAlpha(s), 0f)
        assertEquals(listOf(2, 3, 4, 5, 6, 7, 8, 9, 10, 15, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37), SingleVision.WINGS_FADE_FREE)
    }

    @Test fun twoClustersOfFourAreTheBarsEightSlotsInTheCorners() {
        assertEquals(listOf(0, 1, 2, 3), CastStripModel.gridSlots(1))
        assertEquals(listOf(4, 5, 6, 7), CastStripModel.gridSlots(2))
        assertEquals(CastStripModel.SLOTS, (CastStripModel.gridSlots(1) + CastStripModel.gridSlots(2)).toSet().size)
        val c = SingleVision.CLUSTER.toFloat()
        val b = (0..3).map { CastStripModel.gridBox(1, it, c, c) }
        for (x in b) assertEquals("square slots of ${SingleVision.CLUSTER_SLOT}", SingleVision.CLUSTER_SLOT.toFloat(), x.w, 0.01f)
        assertEquals("1 and 2 on top", b[0].t, b[1].t, 0f); assertTrue(b[0].l < b[1].l)
        assertEquals("3 under 1", b[0].l, b[2].l, 0f); assertTrue(b[2].t > b[0].t)
        assertEquals("a gap apart", CastStripModel.GAP, b[1].l - b[0].r, 0.01f)
        // a finger on a slot's middle finds it; one in the middle gap finds none past the slack
        for (i in 4..7) { val x = CastStripModel.gridBox(2, i, c, c); assertEquals(i, CastStripModel.gridAt(2, (x.l + x.r) / 2f, (x.t + x.b) / 2f, c, c)) }
        assertEquals(-1, CastStripModel.gridAt(1, 2f, 2f, c, c))
        // the corners: on the 16 px edges, on the grid, apart from the swirl at the bottom centre
        for (k in listOf(SingleVision.CLUSTER_L, SingleVision.CLUSTER_R, SingleVision.SWIRL_BOX)) {
            assertEquals(1064, k.b)
            for (v in listOf(k.l, k.t, k.r, k.b)) assertEquals("$k on the grid", 0, v % SingleType.GAP)
        }
        assertEquals(16, SingleVision.CLUSTER_L.l); assertEquals(1904, SingleVision.CLUSTER_R.r)
        assertEquals(960, (SingleVision.SWIRL_BOX.l + SingleVision.SWIRL_BOX.r) / 2)
    }

    @Test fun theEditorsTextIsThreeStepsOnTheScale() {
        val st = SingleVision.TextStep.values()
        assertEquals(listOf(SingleType.SMALL, SingleType.BODY, SingleType.TITLE), st.map { it.px })
        assertEquals(SingleVision.TextStep.MEDIUM, SingleVision.step(24f))
        assertEquals(SingleVision.TextStep.SMALL, SingleVision.step(17f))
        assertEquals(SingleVision.TextStep.LARGE, SingleVision.step(52f))
        assertEquals(SingleVision.TextStep.LARGE, SingleVision.stepBy(SingleVision.TextStep.LARGE, 1))
        assertEquals(SingleVision.TextStep.SMALL, SingleVision.stepBy(SingleVision.TextStep.MEDIUM, -1))
    }
}

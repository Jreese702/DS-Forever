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
}

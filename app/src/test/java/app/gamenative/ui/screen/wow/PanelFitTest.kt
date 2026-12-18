package app.gamenative.ui.screen.wow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** PR #256: a 16:9 profile is kept on a 16:9 panel (every Thor), refit on a 4:3 or 16:10 one, and junk passes through */
class PanelFitTest {
    @Test fun thorKeepsItsProfile() {
        assertEquals("1920x1080", PanelFit.fit("1920x1080", "1920x1080"))     // a Thor: getDefaultScreenSize's 16:9
        assertEquals("1280x720", PanelFit.fit("1280x720", "1920x1080"))       // the Lite / Adreno 8xx size, still 16:9
    }

    @Test fun otherShapesTakeThePanel() {
        assertEquals("1280x960", PanelFit.fit("1920x1080", "1280x960"))       // the Retroid Pocket Nova, 4:3
        assertEquals("1280x800", PanelFit.fit("1280x720", "1280x800"))        // 16:10
    }

    @Test fun junkPassesThrough() {
        assertEquals("1280x720", PanelFit.fit("1280x720", null))
        assertEquals("1280x720", PanelFit.fit("1280x720", "garbage"))
        assertEquals("1280x720", PanelFit.fit("1280x720", "0x960"))
        assertEquals("auto", PanelFit.fit("auto", "1280x960"))
    }

    @Test fun ratioIsLandscape() {
        assertEquals(16f / 9f, PanelFit.ratio("720X1280")!!, 1e-4f)
        assertNull(PanelFit.ratio("1280x720x2"))
        assertNull(PanelFit.ratio(" x 720"))
    }

    /** issue 717: a near-square display 0 (a Fold, unfolded) defaults to 16:9, letterboxed; every other shape as before */
    @Test fun aNearSquarePanelTakes16by9() {
        assertEquals("1280x720", PanelFit.defaultFor(2160, 1856))
        assertEquals("1280x720", PanelFit.defaultFor(1856, 2160))
        assertEquals("1280x720", PanelFit.defaultFor(1000, 1000))
        // the Render size keeps its 16:9 there (it was refit to 1280x960 before); a 1080 pick stays 1080
        assertEquals("1280x720", PanelFit.fit("1280x720", PanelFit.defaultFor(2160, 1856)))
        assertEquals("1920x1080", PanelFit.fit("1920x1080", PanelFit.defaultFor(1856, 2160)))
        // a Fold's tall cover screen (folded) is 16:9 too: the shape does not change on unfolding
        assertEquals("1280x720", PanelFit.defaultFor(2376, 968))
    }

    @Test fun theThorTheDuoAndTheNovaAreUnchanged() {
        assertEquals("1280x720", PanelFit.defaultFor(1920, 1080))     // the Thor's top screen
        assertEquals("1280x720", PanelFit.defaultFor(1080, 1920))
        assertEquals("1280x960", PanelFit.defaultFor(1280, 960))       // the Duo's / the Nova's 4:3
        assertEquals("1280x960", PanelFit.defaultFor(960, 1280))
        assertEquals("1280x800", PanelFit.defaultFor(1280, 800))       // 16:10
        assertEquals("1280x960", PanelFit.defaultFor(1250, 1000))      // 1.25 and up: 4:3 as before
        assertEquals("1280x720", PanelFit.defaultFor(1240, 1000))     // just under: near-square
        assertNull(PanelFit.defaultFor(0, 1080))
        assertEquals(com.jrees.wowcompanion.TapShape.NEAR_SQUARE.toFloat(), PanelFit.NEAR_SQUARE, 0f)
    }
}

package app.gamenative.ui.screen.wow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Issue 595 (a Retroid Pocket Nova: panel 1280x960, the Dual Screen Add-on 1920x1080, Swap screens On): the container's shape follows
 * the display the game is on, not display 0's. The Thors and the game on display 0: exactly as before.
 */
class PanelFitSwapTest {
    @Test fun defaultSizePerShape() {
        assertEquals("1280x720", PanelFit.defaultFor(1920, 1080))
        assertEquals("1280x720", PanelFit.defaultFor(1080, 1920))
        assertEquals("1280x960", PanelFit.defaultFor(1280, 960))
        assertEquals("1280x800", PanelFit.defaultFor(2560, 1600))
        assertNull(PanelFit.defaultFor(0, 1080))
    }

    @Test fun theNovaSwappedTakesTheAddOnsShape() {
        val panel = PanelFit.containerPanel("1280x960", PanelFit.defaultFor(1920, 1080), thor = false)
        assertEquals("1280x720", panel)
        // the profile's 16:9 size now fits as it is, and the render size too
        assertEquals("1280x720", PanelFit.fit("1280x720", panel))
        assertEquals("1920x1080", PanelFit.fit("1920x1080", panel))
    }

    @Test fun unswappedOrThorIsAsBefore() {
        assertEquals("1280x960", PanelFit.containerPanel("1280x960", null, thor = false))
        assertEquals("1280x720", PanelFit.containerPanel("1280x720", "1280x960", thor = true))
        assertNull(PanelFit.containerPanel(null, null, thor = false))
    }

    @Test fun aNearSquareSwappedPanelKeepsTheOld43() {
        // issue 717 review: a dual-screen device that is not a Thor (a Duo, an AYANEO Pocket DS) with Swap screens on a near-square
        // second panel (the Thor-like 1240x1080, 1.148): the container stays 4:3, exactly as before issue 717
        for ((w, h) in listOf(1240 to 1080, 1080 to 1240, 2160 to 1856, 1080 to 1080)) {
            assertEquals("${w}x$h swapped", "1280x960", PanelFit.swappedDefaultFor(w, h))
            assertEquals("${w}x$h swapped", "1280x960", PanelFit.containerPanel("1280x720", PanelFit.swappedDefaultFor(w, h), thor = false))
        }
        // every other shape: the same answer as display 0's rule
        for ((w, h) in listOf(1920 to 1080, 1280 to 960, 2560 to 1600, 1080 to 1920, 0 to 1080))
            assertEquals("${w}x$h", PanelFit.defaultFor(w, h), PanelFit.swappedDefaultFor(w, h))
        // the Thor: display 0's answer whatever the swapped read is
        assertEquals("1280x720", PanelFit.containerPanel("1280x720", PanelFit.swappedDefaultFor(1240, 1080), thor = true))
    }

    @Test fun bothContainerReadsGoThroughTheGamesDisplay() {
        val src = File("src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt").readText()
        assertEquals("detect and the render size read the same panel", 2, src.split("val panel = containerPanel(context)").size - 1)
        assertTrue(src.contains("PanelFit.containerPanel(d0, swapped, thor)"))
        // issue 717 review: the swapped read takes the pre-717 rule (no near-square 16:9), never display 0's new one
        assertTrue(src.contains("PanelFit.swappedDefaultFor(it.physicalWidth, it.physicalHeight)"))
        assertTrue(!src.contains("PanelFit.defaultFor(it.physicalWidth, it.physicalHeight)"))
    }
}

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

    @Test fun bothContainerReadsGoThroughTheGamesDisplay() {
        val src = File("src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt").readText()
        assertEquals("detect and the render size read the same panel", 2, src.split("val panel = containerPanel(context)").size - 1)
        assertTrue(src.contains("PanelFit.containerPanel(d0, swapped, thor)"))
    }
}

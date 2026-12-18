package app.gamenative.ui.screen.xserver

import app.gamenative.ui.screen.wow.PanelFit
import com.jrees.wowcompanion.SplitScreen
import com.winlator.renderer.ViewTransformation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE 717 SPLIT SCREEN, the game's side: the game's 16:9 box in the top half is the renderer's and the touch pad's own letterbox
 * (ViewTransformation) to the pixel, so a touch in the top half lands where the game drew it and the fixed-size surface (PR 615) is
 * shown whole; the container's size is the one a near-square panel takes today (no new size for the split); and the launcher's game
 * screen changes only while split (its code pinned: the view and the orientation lock need a device).
 */
class SplitGameViewTest {
    private val xScreens = listOf(1280 to 720, 1600 to 900, 1920 to 1080)

    @Test fun theGameBoxIsTheRenderersLetterbox() {
        for ((w, h) in listOf(2160 to 1856, 2161 to 1857, 1856 to 2160, 2176 to 1812, 1920 to 1080)) {
            val p = SplitScreen.plan(w, h)!!
            for ((xw, xh) in xScreens) {
                val v = ViewTransformation().apply { update(w, p.splitY, xw, xh) }
                val b = SplitScreen.gameBox(w, p.splitY, xw, xh)
                val at = "$w x $h, X $xw x $xh"
                assertEquals(at, v.viewOffsetX, b[0])
                assertEquals(at, v.viewOffsetY, b[1])
                assertEquals(at, v.viewWidth.coerceAtMost(w), b[2] - b[0])
                assertEquals(at, v.viewHeight.coerceAtMost(p.splitY), b[3] - b[1])
            }
        }
    }

    /** the touch pad (TouchpadView.updateXform: the top half's view, not fullscreen) against SplitScreen's fraction of the picture */
    @Test fun aTouchInTheTopHalfMapsToTheSameGamePixel() {
        val p = SplitScreen.plan(2160, 1856)!!
        for ((xw, xh) in xScreens) {
            val v = ViewTransformation().apply { update(p.w, p.splitY, xw, xh) }
            var y = 0f
            while (y < p.splitY) {
                var x = p.game[0].toFloat()
                while (x < p.game[2]) {
                    val pad = ((x - v.viewOffsetX) / v.aspect) to ((y - v.viewOffsetY) / v.aspect)
                    val f = SplitScreen.gameFraction(x, y, p)!!
                    assertEquals("x at $x,$y ($xw)", pad.first, f.first * xw, 1.0f)
                    assertEquals("y at $x,$y ($xw)", pad.second, f.second * xh, 1.0f)
                    x += 37f
                }
                y += 29f
            }
            assertNull("the bottom half: no game pixel", SplitScreen.gameFraction(1080f, p.splitY.toFloat(), p))
            assertNotNull(SplitScreen.gameFraction(1080f, p.splitY - 1f, p))
        }
    }

    @Test fun theContainerIsTodaysOnANearSquarePanel() {
        // the Fold, unfolded either way: 16:9 (issue 717's 38e400029), and Render size keeps its 16:9 size - the split adds no size
        assertEquals("1280x720", PanelFit.defaultFor(2160, 1856))
        assertEquals("1280x720", PanelFit.defaultFor(1856, 2160))
        assertEquals("1280x720", PanelFit.renderScreen(720, PanelFit.defaultFor(2160, 1856)))
        assertEquals("1920x1080", PanelFit.renderScreen(1080, PanelFit.defaultFor(2160, 1856)))
        // the top half's game box is that same shape
        val g = SplitScreen.plan(2160, 1856)!!.game
        assertEquals(16.0 / 9.0, (g[2] - g[0]).toDouble() / (g[3] - g[1]), 0.002)
    }

    // ---- the launcher's game screen: changed only while split (pinned)

    private val screen: String get() = listOf("src/main/java/app/gamenative/ui/screen/xserver/XServerScreen.kt",
        "app/src/main/java/app/gamenative/ui/screen/xserver/XServerScreen.kt").map { File(it) }.first { it.isFile }.readText()

    @Test fun pinnedTheOrientationLockIsOnlyWhileSplit() {
        val s = screen
        assertTrue(s.contains("""if (container.isPortraitMode) EnumSet.of(Orientation.PORTRAIT)
            // issue 717: landscape-locked while split (the halves are a landscape layout; no rotation flips the window's size)
            else if (splitOn) EnumSet.of(Orientation.LANDSCAPE, Orientation.REVERSE_LANDSCAPE)
            else PrefManager.allowedOrientation,"""))
        assertTrue("decided once per game screen", s.contains("remember(container.id) { splitStart(context, container.isPortraitMode) }"))
    }

    @Test fun pinnedTheGamesViewIsTheTopHalfOnlyWhileSplit() {
        val s = screen
        // the review: narrowed only while the halves are laid (the bottom half's window wanted), never over an empty half
        assertTrue(s.contains(".splitTop(splitHalves && !isPortrait)\n            .fillMaxSize()"))
        assertTrue(s.contains("var splitHalves by remember { mutableStateOf(com.jrees.wowcompanion.SplitScreen.halves()) }"))
        assertTrue("single screen mode's coming narrows it", s.contains("com.jrees.wowcompanion.SingleScreen.onChange(look)"))
        val mod = s.substringAfter("private fun Modifier.splitTop(on: Boolean): Modifier = ").substringBefore("\n}\n")
        assertTrue("off: the modifier as it was", mod.startsWith("if (!on) this else"))
        assertTrue("the same line as DS Forever's window", mod.contains("SplitScreen.plan(c.maxWidth, c.maxHeight)?.splitY"))
        assertTrue("black under the bottom half, only while split",
            s.contains("if (splitHalves) Box(modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black))"))
        // the game host: the split's box only while split; otherwise untouched unless a split had set it (width is always MATCH_PARENT)
        val host = s.substringAfter("private fun updatePortraitGameHostHeight(").substringBefore("\n}\n")
        assertTrue(host.contains("if (!isPortrait && host != null && com.jrees.wowcompanion.SplitScreen.halves()) {"))
        assertTrue(host.contains("if (params.width != ViewGroup.LayoutParams.MATCH_PARENT || (params as? FrameLayout.LayoutParams)?.gravity == Gravity.CENTER) {"))
        // the key on the view is still only the portrait mode: the split never makes the X server's view again
        assertTrue(s.contains("key(isPortrait) {\n        AndroidView("))
    }

    /** the review: the game's screen gone for good ends the split even before the game attached to DS Forever */
    @Test fun pinnedTheGameScreensDisposalEndsTheSplit() {
        assertTrue(screen.contains("com.jrees.wowcompanion.SplitScreen.gameScreenGone(activity?.isChangingConfigurations == true)"))
    }
}

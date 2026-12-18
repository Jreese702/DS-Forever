package app.gamenative.ui.screen.wow

import java.util.Locale
import kotlin.math.abs

/**
 * PR #256 (KillgoreAlpha): the container's screen size against the panel's shape, pulled out of GpuProfile.detect so a JVM test
 * covers it (the PR review). Pure.
 */
internal object PanelFit {
    /** TapBridge.gamePoint's own tolerance: a container within it of the panel's shape maps taps 1:1 */
    const val TOLERANCE = 0.02f

    /** issue 717: under this landscape ratio a panel is near-square (TapShape.NEAR_SQUARE's): no 4:3, 16:10 or 16:9 panel is */
    const val NEAR_SQUARE = 1.25f

    /** "1280x720" -> 1.78, landscape whichever way round it is written; null when it is not a size */
    fun ratio(size: String?): Float? {
        val parts = size?.lowercase(Locale.ROOT)?.split("x") ?: return null
        if (parts.size != 2) return null
        val a = parts[0].trim().toFloatOrNull() ?: return null
        val b = parts[1].trim().toFloatOrNull() ?: return null
        if (a <= 0f || b <= 0f) return null
        return maxOf(a, b) / minOf(a, b)
    }

    /** [size] if it is the [panel]'s shape (or either is not a size), else the panel's own size */
    fun fit(size: String, panel: String?): String {
        val want = ratio(size) ?: return size
        val have = ratio(panel) ?: return size
        return if (abs(want - have) <= TOLERANCE) size else panel!!
    }

    /**
     * Render size (Settings > Performance, based on a pull request by RenaeTheRaven): the container screen for [lines] (1080 / 900 /
     * 720, com.jrees.wowcompanion.RenderSize), fitted to the [panel]'s shape as every profile's size is ([fit])
     */
    fun renderScreen(lines: Int, panel: String?): String = fit(com.jrees.wowcompanion.RenderSize.size(lines), panel)

    /**
     * Issue 595 (a Retroid Pocket Nova: built-in panel 1280x960, the Dual Screen Add-on 1920x1080, Swap screens On): the container's
     * shape followed display 0's 4:3 while the game was on the 16:9 add-on, so it rendered 4:3 into a 16:9 screen. The default
     * container size for a panel of [w] x [h] (either orientation), PluviaApp.getDefaultScreenSize's own rule: under 1.5 the 4:3 size,
     * under 1.7 the 16:10 one, else 16:9. Null = not a size.
     * Issue 717 (a Galaxy Fold, unfolded: 2160x1856 = 1.16): a near-square panel (under [NEAR_SQUARE]) takes 16:9, letterboxed,
     * not a forced 4:3 - the game's own shape, and the one a split layout's top half will want. 4:3 (1.33) and wider are as before.
     */
    fun defaultFor(w: Int, h: Int): String? = defaultFor(w, h, letterboxNearSquare = true)

    /**
     * Issue 717 review: the default size for a display Swap screens moved the game to (containerPanel's swapped read) - the rule as
     * it was before issue 717 (a near-square panel 4:3), so a dual-screen device that is not a Thor (a Duo, an AYANEO Pocket DS)
     * swapped onto a near-square second panel keeps exactly today's container. Only display 0 (a Fold, unfolded) takes the new rule.
     */
    fun swappedDefaultFor(w: Int, h: Int): String? = defaultFor(w, h, letterboxNearSquare = false)

    private fun defaultFor(w: Int, h: Int, letterboxNearSquare: Boolean): String? {
        if (w <= 0 || h <= 0) return null
        val r = maxOf(w, h).toFloat() / minOf(w, h)
        return when {
            letterboxNearSquare && r < NEAR_SQUARE -> com.winlator.container.Container.DEFAULT_SCREEN_SIZE_16_9
            r < 1.5f -> com.winlator.container.Container.DEFAULT_SCREEN_SIZE_4_3
            r < 1.7f -> com.winlator.container.Container.DEFAULT_SCREEN_SIZE_16_10
            else -> com.winlator.container.Container.DEFAULT_SCREEN_SIZE_16_9
        }
    }

    /**
     * Issue 595: the panel the container's SHAPE follows. Display 0's ([display0]) as before, except with Swap screens moving the game
     * to another display ([swapped]: that display's [swappedDefaultFor], null when the game is on display 0 or it can not be read) on a device
     * that is not a Thor ([thor]): there the game's own screen. Taps are unaffected (TapBridge's display-0 pixels are a fraction of the
     * game's screen either way: InputSink divides by display 0's size again). The Thors keep today's container exactly.
     */
    fun containerPanel(display0: String?, swapped: String?, thor: Boolean): String? = if (!thor && swapped != null) swapped else display0
}

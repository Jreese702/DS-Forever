package com.jrees.wowcompanion

/**
 * TAPS REFUSED FOR THE GAME'S SHAPE (GitHub #305, 1.0.32: "controls not working on bottom screen"). Every bottom-screen room reaches the
 * game through taps on the add-on's pad, and [TapBridge] refuses them all when the game's screen (the pad's pw x ph, the game's own
 * GetPhysicalScreenSize) is not the top screen's shape: there a tap would land on the world instead of its cell. The report showed
 * pw=1542 ph=1080 against a 1920x1080 top screen, every hold "NOT sent", and nothing saying why. This counts the refusals and keeps the
 * two sizes for the report's line; [refuse] says when a pair is new, so the log names it once. Pure.
 */
object TapShape {
    private var refused = 0
    private var game = ""
    private var top = ""

    /** one refused tap: the game's [gw] x [gh] against the top screen's [dw] x [dh]; true = a pair not seen just before (log it) */
    @Synchronized fun refuse(gw: Int, gh: Int, dw: Int, dh: Int): Boolean {
        refused++
        val g = "${gw}x$gh"; val t = "${dw}x$dh"
        val fresh = g != game || t != top
        game = g; top = t
        return fresh
    }

    /** the report's line, null when nothing was refused for the shape this run */
    @Synchronized fun line(): String? = if (refused == 0) null else
        "Taps into the game refused for the screen's shape: $refused (the game's screen $game, the top screen $top)"

    /**
     * PR #256 (KillgoreAlpha, measured on a Retroid Pocket Nova with the Dual Screen Add-on): why display 0's physical mode, landscape
     * [w] x [h], is NOT to be trusted as the top screen, or null when it is. The 2026-09-28 bug was display 0 reading back the COMPANION
     * screen's size, so that is what is refused: the [companion] screen's own panel when its display is known, else (PR review) the
     * panel of any [others] screen. The old rule ("display 0 must be the largest panel") refused every tap on a handheld whose second
     * screen is the larger one. Known limit, as with the PR's rule: two panels of exactly the same size are refused (none such today:
     * every Thor is 1920x1080 over 1240x1080). Pure.
     */
    fun panelRefusal(w: Int, h: Int, companion: Pair<Int, Int>?, others: List<Pair<Int, Int>>): String? = when {
        w <= 0 || h <= 0 -> "display 0's mode is ${w}x$h"
        companion != null -> if (companion == (w to h)) "display 0 read back the companion screen's ${w}x$h" else null
        (w to h) in others -> "display 0 read ${w}x$h, another screen's size, while the companion screen is not known"
        else -> null
    }

    /**
     * Issue 595: may a [pw] x [ph] game screen take taps through a [dw] x [dh] display 0? Its own shape within 0.02 as before, or, with
     * Swap screens moving the game to another display, that display's shape ([swapped], landscape ratio; null = not swapped). The tap
     * itself is exact either way (display 0's pixels are a fraction of the game's screen: InputSink divides by display 0's size again);
     * the wrong read this guard catches (display 0 answering with the companion screen's size) is [panelRefusal]'s. Pure.
     */
    fun shapeOk(dw: Int, dh: Int, pw: Double, ph: Double, swapped: Double?): Boolean {
        if (dw <= 0 || dh <= 0 || pw <= 0 || ph <= 0) return false
        val game = pw / ph
        return kotlin.math.abs(dw.toDouble() / dh - game) <= 0.02 || (swapped != null && kotlin.math.abs(swapped - game) <= 0.02)
    }

    /**
     * Issue 717 (a Galaxy Fold, unfolded: display 0 is near-square, 2160x1856 = 1.16): under this landscape ratio a panel is
     * "near-square". No 4:3 (1.33), 16:10 or 16:9 panel is: the Thor's top screen (1.78) and the Duo's panels never are.
     */
    const val NEAR_SQUARE = 1.25

    /** is a [w] x [h] panel (either orientation) near-square ([NEAR_SQUARE])? false when it is not a size. Pure */
    fun nearSquare(w: Int, h: Int): Boolean = w > 0 && h > 0 && maxOf(w, h).toDouble() / minOf(w, h) < NEAR_SQUARE

    /**
     * Issue 717 review: on display 0 changing ([TapBridge.displayChanged]), should TapBridge's cached display 0 ([cached], landscape)
     * be forgotten for a [fresh] read of its physical mode (landscape; null = unreadable)? Only when a Fold folds or unfolds: the
     * fresh read differs, one of the two is near-square ([nearSquare]), and the fresh read is not itself a refused one ([refusal]:
     * [panelRefusal]'s answer for it, e.g. display 0 reading back the companion screen). The Thor's display 0 (1920x1080) and the
     * Duo's never change shape and are never near-square, and a wrong near-square read on the Thor (its bottom screen's 1240x1080) is
     * [panelRefusal]'s: the cache is never dropped there. Pure.
     */
    fun forgetOnChange(cached: Pair<Int, Int>?, fresh: Pair<Int, Int>?, refusal: String?): Boolean {
        if (cached == null || fresh == null || refusal != null || fresh == cached) return false
        if (fresh.first <= 0 || fresh.second <= 0) return false
        return nearSquare(cached.first, cached.second) || nearSquare(fresh.first, fresh.second)
    }

    /**
     * Issue 717: the tap for game px ([gx], [gy]) of a [pw] x [ph] game screen when [shapeOk] said no, or null (refuse, as before).
     * Only on a near-square display 0 ([d0w] x [d0h], TapBridge's read) with the taps going to the launcher's X server: there a tap
     * line's display px become a fraction of the game's own X screen again (InputSink.play divides by its [tapW] x [tapH]), so the
     * game being letterboxed on the panel never enters and the shapes need not match. What must match is the pad against the X
     * screen the fraction lands on ([screen], landscape; null = unknown: refused). The point is made in InputSink's own space, so
     * the fraction is exact even when the two reads of display 0 differ (a Fold folded at one, unfolded at the other). Pure.
     */
    fun sinkPoint(gx: Double, gy: Double, pw: Double, ph: Double, d0w: Int, d0h: Int, tapW: Int, tapH: Int,
                  screen: Pair<Int, Int>?): Pair<Float, Float>? {
        if (!nearSquare(d0w, d0h) || screen == null || tapW <= 0 || tapH <= 0 || pw <= 0 || ph <= 0) return null
        val (sw, sh) = screen
        if (sw <= 0 || sh <= 0 || kotlin.math.abs(sw.toDouble() / sh - pw / ph) > 0.02) return null
        return displayOf(gx, gy, pw, ph, tapW, tapH)
    }

    /** tests */
    @Synchronized internal fun reset() { refused = 0; game = ""; top = "" }

    /**
     * game px ([gx], [gy]) of a [pw] x [ph] game screen on a [dw] x [dh] display of the same shape, display px (not rounded). Pure: the
     * render size test (2026-11-27: the game at 1280x720 or 1600x900 on the 1920x1080 top screen) walks every pad cell through it
     */
    fun displayOf(gx: Double, gy: Double, pw: Double, ph: Double, dw: Int, dh: Int): Pair<Float, Float> =
        (gx * dw / pw).toFloat() to (gy * dh / ph).toFloat()

    /** one tap's shell line for display px ([x], [y]): 2 decimals (1.0.21), InputSink makes a fraction of it. Pure */
    fun tapLine(x: Float, y: Float): String =
        "input -d 0 tap ${"%.2f".format(java.util.Locale.ROOT, x)} ${"%.2f".format(java.util.Locale.ROOT, y)}"
}

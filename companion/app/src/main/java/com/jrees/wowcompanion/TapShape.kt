package com.jrees.wowcompanion

/**
 * TAPS REFUSED FOR THE GAME'S SHAPE (GitHub #305, 1.0.32: "controls not working on bottom screen"). Every bottom-screen room reaches the
 * game through taps on the add-on's pad, and [TapBridge] refuses them all when the game's screen (the pad's pw x ph, the game's own
 * GetPhysicalScreenSize) is not the top screen's shape: there a tap would land on the world instead of its cell. The report showed
 * pw=1542 ph=1080 against a 1920x1080 top screen, every hold "NOT sent", and nothing saying why. This counts the refusals and keeps the
 * two sizes for the report's line; [refuse] says when a pair is new, so the log names it once. Pure.
 *
 * Issue 740 (2026-12-21; a Retroid Pocket 6 with the Dual Screen Add-on, both 1920x1080): two screens of one size were refused as well,
 * and neither the report nor the player was told. The refusals are counted by reason beside the screens' sizes ([sizesLine]), [note] is
 * what the player reads, and a tap that needs no display size is aimed without one ([sinkPoint]).
 */
object TapShape {
    private var refused = 0
    private var game = ""
    private var top = ""
    /** issue 740: taps refused because display 0's size was another screen's ([panelRefusal]) / could not be read; taps [sinkPoint] aimed */
    private var sameSize = 0
    private var noSize = 0
    private var byGame = 0
    private var sizeWhy: String? = null

    /** issue 740: why the last tap could not be aimed, in the player's words (GameUi's rows and the rooms' notes; es / fr in
     *  companion/i18n); null = it could (TapBridge clears it before each batch). Never "this screen": with two screens it is read on
     *  the other one */
    @Volatile var note: String? = null
    const val NOTE_SHAPE = "Can't tap the game: its picture doesn't fill the screen"
    const val NOTE_SIZE = "Can't tap the game: the screen size isn't known"

    /** one refused tap: the game's [gw] x [gh] against the top screen's [dw] x [dh]; true = a pair not seen just before (log it) */
    @Synchronized fun refuse(gw: Int, gh: Int, dw: Int, dh: Int): Boolean {
        refused++
        note = NOTE_SHAPE
        val g = "${gw}x$gh"; val t = "${dw}x$dh"
        val fresh = g != game || t != top
        game = g; top = t
        return fresh
    }

    /** the report's line, null when nothing was refused for the shape this run */
    @Synchronized fun line(): String? = if (refused == 0) null else
        "Taps into the game refused for the screen's shape: $refused (the game's screen $game, the top screen $top)"

    /** issue 740: one tap refused for display 0's size, [why] = the log's words; [read] false = it could not be read at all. true = a
     *  reason not seen just before (log it) */
    @Synchronized fun refuseSize(read: Boolean, why: String): Boolean {
        if (read) sameSize++ else noSize++
        note = NOTE_SIZE
        val fresh = why != sizeWhy
        sizeWhy = why
        return fresh
    }

    /** issue 740: one tap aimed by [sinkPoint]; true = the first of this run (log it) */
    @Synchronized fun aimedByGame(): Boolean = ++byGame == 1

    /**
     * issue 740: the report's line on the screens (landscape sizes: [display0], null = unreadable, and the [others]) and on the taps:
     * refused by reason, and aimed by the game's own screen instead of display 0's size. Sizes and counts only
     */
    @Synchronized fun sizesLine(display0: Pair<Int, Int>?, others: List<Pair<Int, Int>>): String {
        fun size(p: Pair<Int, Int>?) = if (p == null) "?" else "${p.first}x${p.second}"
        return "Screen sizes: ${size(display0)} (display 0)${others.joinToString("") { ", ${size(it)}" }}; taps refused: same size $sameSize, " +
            "shape $refused, no size $noSize; aimed by the game's own screen: $byGame"
    }

    /**
     * PR #256 (KillgoreAlpha, measured on a Retroid Pocket Nova with the Dual Screen Add-on): why display 0's physical mode, landscape
     * [w] x [h], is NOT to be trusted as the top screen, or null when it is. The 2026-09-28 bug was display 0 reading back the COMPANION
     * screen's size, so that is what is refused: the [companion] screen's own panel when its display is known, else (PR review) the
     * panel of any [others] screen. The old rule ("display 0 must be the largest panel") refused every tap on a handheld whose second
     * screen is the larger one. Two panels of exactly the same size are refused here too: the read may be right, but nothing in it says
     * so. Such pairs exist (issue 740: a Retroid Pocket 5 or 6 with the Dual Screen Add-on, both 1920x1080; a 1080p handheld with a
     * 1080p TV), so a refusal here is not the last word: TapBridge then aims without the read ([sinkPoint], [sameSizeScreen]). Pure.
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
     * Issues 717, 740 and 723: the tap for game px ([gx], [gy]) of a [pw] x [ph] game screen when display 0's size or shape said no
     * ([panelRefusal], [shapeOk]), or null (refuse). Inside the launcher a tap line's display px become a fraction of the game's own
     * picture again (InputSink.play divides by its [tapW] x [tapH]), so display 0's size never enters, nor does the game being
     * letterboxed on the panel. What must match is the pad against the [screen] the fraction lands on (landscape): the game's own X
     * screen, or [sameSizeScreen]'s while streaming; null = unknown: refused, and so is a pad of another shape (issue 305's 1542x1080 in
     * a 1920x1080 screen). The point is made in InputSink's own space, so the fraction is exact whatever display 0 was read as. Until
     * 2026-12-21 only a near-square display 0 (a Fold, unfolded) came here. Pure.
     */
    fun sinkPoint(gx: Double, gy: Double, pw: Double, ph: Double, tapW: Int, tapH: Int, screen: Pair<Int, Int>?): Pair<Float, Float>? {
        if (screen == null || tapW <= 0 || tapH <= 0 || pw <= 0 || ph <= 0) return null
        val (sw, sh) = screen
        if (sw <= 0 || sh <= 0 || kotlin.math.abs(sw.toDouble() / sh - pw / ph) > 0.02) return null
        return displayOf(gx, gy, pw, ph, tapW, tapH)
    }

    /**
     * Issue 740, STREAMING BY TOUCH (there is no X screen to ask): the screen [sinkPoint] may check the pad against when [panelRefusal]
     * refused display 0's [read] - the read itself, but only when it is the very size InputSink divides a tap by ([tapW] x [tapH]). On two
     * screens of one size it is, whichever of them answered, and an equal size cancels out: the tap is the pad's own fraction. The wrong
     * read the guard is for (2026-09-28, a Thor's display 0 answering with its bottom screen's 1240x1080) is not InputSink's 1920x1080;
     * and had InputSink read it wrong as well, the size would still cancel and [sinkPoint] refuse it for its shape (1.15, the game 1.78).
     * Pure.
     */
    fun sameSizeScreen(read: Pair<Int, Int>?, tapW: Int, tapH: Int): Pair<Int, Int>? = read?.takeIf { it == (tapW to tapH) }

    /** tests */
    @Synchronized internal fun reset() {
        refused = 0; game = ""; top = ""
        sameSize = 0; noSize = 0; byGame = 0; sizeWhy = null; note = null
    }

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

package com.jrees.wowcompanion

/**
 * SPLIT SCREEN (issue 717, a Galaxy Fold unfolded: display 0 is near-square, 2160 x 1856). The user's picks (12-18): the split line
 * "50/50 at the hinge" - the game in the top half (about 1650 x 928, small side bars), DS Forever in the bottom half at about 86% of
 * the Thor's size, as holding the Fold half-open like a DS; turned on by "Setting, offered on Folds" - Settings > General > Look >
 * Split screen, shown only on a near-square screen with no other screen, Off by default (today's floating panel stays the default).
 *
 * It applies at a game's start only ([begin]: XServerScreen, before the game's view is made): the container's size is the 16:9 one a
 * near-square panel already takes (PanelFit.defaultFor), so only the game's VIEW is laid in the top half (its 16:9 box, [gameBox]) and
 * single screen mode's window ([SingleScreen], fork/TopWindow) in the bottom half, its rooms in [SingleScreen.panelBox] of that half.
 * Nothing dims the game; a touch in the bottom half is the window's (or nobody's), never the game's. A second screen that comes, or
 * display 0 no longer near-square (the Fold folded), ends it ([fallBack], one log line): today's layout. The owner's decision (12-18
 * review): that is NOT for the rest of the run - the next activity relaunch of the same game ([begin], fresh false: the unfold, the
 * screen removed) asks the screen again and the split comes back when it qualifies; the report keeps the fall-backs ([line]).
 *
 * The halves are LAID only when [halves]: the split in use AND single screen mode on by the device (its window is the bottom half,
 * fork/TopWindow). Single screen mode comes up to SingleScreen.ONE_GRACE_MS after the start, so the game starts whole and narrows
 * once when the bottom half's window is wanted (a layout change of the game's Android view only, never its X surface); single screen
 * mode refused for this run = a fall-back ([SINGLE_OFF], DsForeverScreen), never the game over an empty half.
 *
 * Pure (no android.*): the tests run it. ONE writer of [inUse]: [begin] / [fallBack] / [end]; the launcher's views and windows read it
 * and hear [onChange].
 */
object SplitScreen {
    /** the saved choice's key in Settings' preferences (Settings.splitScreen) */
    const val PREF = "splitScreen"
    /** the row's name (Tr'd by the drawer) */
    const val ROW_ID = "Split screen"
    /** the words beside the row while the saved choice is not the running game's */
    const val NEXT_START = "From the next game start"

    /** the row shows: display 0 near-square and no other screen (DsForeverScreen.update, [offeredFor]); false outside the launcher */
    @Volatile var offered = false

    /** the row's rule (pure): display 0's [d0w] x [d0h] near-square (TapShape.nearSquare, PanelFit's 1.25 line) and no [otherScreen] */
    fun offeredFor(d0w: Int, d0h: Int, otherScreen: Boolean): Boolean = !otherScreen && TapShape.nearSquare(d0w, d0h)

    // ---- the layout (pure)

    /**
     * the split of a [w] x [h] window, px: the top half [0, splitY) the game's, the bottom [splitY, h) DS Forever's ([bottomH] tall).
     * [game] = the game's 16:9 box in the top half (l, t, r, b), [box] = the rooms' centred panel inside the bottom half, in the bottom
     * window's own coordinates (SingleScreen.panelBox). The split is at half the height, rounded down: an odd height gives the bottom
     * the extra line.
     */
    class Plan(val w: Int, val h: Int, val splitY: Int, val game: IntArray, val box: IntArray) {
        val bottomH: Int get() = h - splitY
        override fun toString() = "${w}x$h split at $splitY: game ${game.joinToString(",")}, panel ${box.joinToString(",")}"
    }

    /** the game's shape for the plan (every container size a near-square panel takes is 16:9: PanelFit.defaultFor) */
    const val GAME_W = 16
    const val GAME_H = 9

    /** the plan for a [w] x [h] window (as it is: the activity is landscape-locked while split), null = not a size */
    fun plan(w: Int, h: Int): Plan? {
        if (w <= 0 || h <= 0) return null
        val split = h / 2
        if (split <= 0) return null
        return Plan(w, h, split, gameBox(w, split, GAME_W, GAME_H), SingleScreen.panelBox(w, h - split))
    }

    /**
     * a [xw] x [xh] X screen fitted in a [w] x [h] box, (l, t, r, b): the renderer's own rule (com.winlator.renderer.ViewTransformation:
     * the smaller scale, the size rounded up, the offset truncated), so the game's view and the touch pad's mapping agree to the pixel
     */
    fun gameBox(w: Int, h: Int, xw: Int, xh: Int): IntArray {
        if (w <= 0 || h <= 0 || xw <= 0 || xh <= 0) return intArrayOf(0, 0, maxOf(w, 0), maxOf(h, 0))
        val aspect = minOf(w.toFloat() / xw, h.toFloat() / xh)
        val vw = kotlin.math.ceil(xw * aspect).toInt().coerceAtMost(w)
        val vh = kotlin.math.ceil(xh * aspect).toInt().coerceAtMost(h)
        val l = ((w - xw * aspect) * 0.5f).toInt()
        val t = ((h - xh * aspect) * 0.5f).toInt()
        return intArrayOf(l, t, l + vw, t + vh)
    }

    /** which half a touch at window y [y] is in, for a plan: true = the game's (top) */
    fun gameHalf(y: Float, p: Plan): Boolean = y < p.splitY

    /**
     * a touch at window px ([x], [y]) as a fraction of the game's picture (0..1 each), null = not on it (the bottom half, or the side
     * bars). The touch pad maps the same way (its view is the top half: ViewTransformation's letterbox)
     */
    fun gameFraction(x: Float, y: Float, p: Plan): Pair<Float, Float>? {
        if (!gameHalf(y, p)) return null
        val g = p.game
        if (x < g[0] || x >= g[2] || y < g[1] || y >= g[3]) return null
        return (x - g[0]) / (g[2] - g[0]) to (y - g[1]) / (g[3] - g[1])
    }

    /**
     * the bottom window was made at [made] (w, h) and the activity's window is [live] now: is it to be made again? Not split = any
     * change (as before). Split (the activity landscape-locked): only a LANDSCAPE size that differs - a portrait read is a moment of the
     * rotation (issue 682's Z Fold 6 flipped 2160x1856 <-> 1856x2160 every 1-3 s, each one a new window), never a rebuild
     */
    fun sizeStale(made: IntArray, live: IntArray, split: Boolean): Boolean {
        if (live.contentEquals(made)) return false
        if (!split) return true
        return live.size == 2 && live[0] >= live[1]
    }

    // ---- this run's state

    /** the split is in use now (decided at the game's start; [fallBack] ends it until a relaunch finds the screen qualifies again) */
    @Volatile var inUse: Boolean = false; private set
    /** the saved choice this game started with (null = no game since the last [end]) */
    @Volatile var latched: Boolean? = null; private set
    /** why the split is not in use with the setting On (the start's refusal, or the fall-back), null = none */
    @Volatile var notUsed: String? = null; private set
    /** this game's fall-backs ([fallBack]: a fold, a second screen, single screen mode refused) and the last one's reason; a fresh start
     *  clears them, a relaunch keeps them (the report says a split that came back was resumed) */
    @Volatile var fallBacks: Int = 0; private set
    @Volatile var lastFallBack: String? = null; private set

    /**
     * the halves are laid NOW: the split in use and single screen mode on by the device (its window the bottom half: TopWindow). The
     * game's view narrows to the top half only then (XServerScreen): before single screen mode comes (its start's grace) the game is
     * whole, as on every device
     */
    fun halves(): Boolean = inUse && SingleScreen.inUse && SingleScreen.why == SingleScreen.Why.DEVICE

    const val NOT_NEAR_SQUARE = "display 0 is not near-square"
    const val OTHER_SCREEN = "a second screen is connected"
    const val SWAP_ON = "Swap screens is on"
    const val PORTRAIT_GAME = "the game's container is in portrait mode"
    const val NO_DISPLAY = "display 0 could not be read"
    const val SINGLE_OFF = "single screen mode is not on (the bottom half has no window)"

    /** why a split can not start (pure), null = it may: in this order */
    fun refusal(d0w: Int, d0h: Int, otherScreen: Boolean, swap: Boolean, portrait: Boolean): String? = when {
        d0w <= 0 || d0h <= 0 -> NO_DISPLAY
        swap -> SWAP_ON
        otherScreen -> OTHER_SCREEN
        portrait -> PORTRAIT_GAME
        !TapShape.nearSquare(d0w, d0h) -> "$NOT_NEAR_SQUARE (${d0w}x$d0h)"
        else -> null
    }

    /**
     * the game's start (XServerScreen, before its view): [saved] = the setting; [fresh] false = the SAME game's screen made again (a
     * configuration relaunch: the choice it started with stays, a change waits for the next start; a split that fell back comes back
     * when the screen qualifies again - the owner's decision). Returns the one line to log when the setting is On and the split does
     * not start (else null)
     */
    @Synchronized fun begin(saved: Boolean, fresh: Boolean, d0w: Int, d0h: Int, otherScreen: Boolean, swap: Boolean, portrait: Boolean): String? {
        val want = if (fresh) saved else latched ?: saved
        if (fresh) { fallBacks = 0; lastFallBack = null }
        val why = if (want) refusal(d0w, d0h, otherScreen, swap, portrait) else null
        latched = want
        notUsed = why
        set(want && why == null)
        return why?.let { "Split screen not used: $it" }
    }

    /** something ended the split in the middle of the run ([why]); true = it was in use (the caller logs it once). Not for the rest
     *  of the run: the next relaunch that finds the screen qualifies again resumes it ([begin]) */
    @Synchronized fun fallBack(why: String): Boolean {
        if (!inUse) return false
        notUsed = why
        fallBacks++
        lastFallBack = why
        set(false)
        return true
    }

    /** the game ended (never a configuration relaunch): no split until the next start */
    @Synchronized fun end() { latched = null; set(false) }

    /**
     * the game's screen went ([relaunch] false = for good: the game ended, or its screen was torn down before the game attached - an
     * early exit): the split ends, so the launcher's next single screen window is the whole screen again. A configuration relaunch keeps
     * it (the same game goes on). DsForeverScreen.detachGame and XServerScreen's own disposal both call it; a second call is nothing
     */
    fun gameScreenGone(relaunch: Boolean) { if (!relaunch) end() }

    /** the row's note: the saved choice is not the one the running game started with */
    fun pending(saved: Boolean, gameRunning: Boolean): Boolean = gameRunning && latched != null && saved != latched

    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    private fun set(on: Boolean) {
        if (on == inUse) return
        inUse = on
        for (l in listeners) runCatching { l() }
    }
    /** hears each change of [inUse]; returns its removal */
    fun onChange(l: () -> Unit): () -> Unit { if (l !in listeners) listeners.add(l); return { listeners.remove(l) } }

    /** the problem report's line */
    fun line(saved: Boolean): String = "Split screen: saved ${if (saved) "on" else "off"}, in use ${if (inUse) "yes" else "no"}, row " +
        (if (offered) "offered" else "hidden") + (notUsed?.let { "; not used: $it" } ?: "") +
        (if (fallBacks > 0) "; fell back $fallBacks x this game, the last: $lastFallBack" + (if (inUse) " (resumed)" else "") else "")

    /** tests */
    internal fun reset() { offered = false; inUse = false; latched = null; notUsed = null; fallBacks = 0; lastFallBack = null; listeners.clear() }
}

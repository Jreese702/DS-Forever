package com.jrees.wowcompanion

/**
 * SINGLE SCREEN MODE'S TOP-SCREEN DESIGN SYSTEM, PROPOSED (docs/SINGLE_SCREEN_VISION.md; the user, 2026-11-30, on 1549: "Right now my main
 * issue with the single screen mode is when you reuse things that were specifically meant to fit in the bottom screen without adjusting
 * on the top screen. Things like the background opacity, or dynamic sizing of text. Or like the home row bar, it just doesn't make sense
 * nor look good in single screen mode. And then when you hit the home menu it looks good but the controller needs to fade out in the
 * background. It needs a complete full vision that works together like the ds mode does").
 *
 * ONE set of tokens for every piece of ours over the live game: the surfaces ([Surface]: one tint, three see-through levels and the solid
 * takeover, one corner, one ink edge), the type ([SingleType]'s three sizes, never auto-fit), the game's dim per state, the controller's
 * fade behind a menu, and the motion (one curve, Motion's times). [on] = the vision's look is drawn (the mockups: SingleVisionShotsTest);
 * off (the default) = the shipped look, unchanged. Nothing here is wired into the host until the user approves the vision.
 *
 * Pure (no android.*): SingleVisionTest.
 */
object SingleVision {
    /** the vision's look drawn (mockups only until approved) */
    @Volatile var on = false

    /** THE SURFACES: [alpha] of the one tint ([TINT_R], [TINT_G], [TINT_B]) over the game */
    enum class Surface(val alpha: Int) {
        /** a play dock over the live game (chat, party list, quest card, tap-to-cast bar): the game reads through it */
        GLASS(84),
        /** a plate inside a dock (a party member's row, a chat notice): one step over the glass */
        PLATE(120),
        /** a short-lived sheet over the game (the hint plate, hold to talk's pop-up, a zoom's first frames) */
        SHEET(200),
        /** a takeover (the DS menu's stage with a room on it): the game is behind a dim, the room reads as a page */
        SOLID(242),
    }
    const val TINT_R = 12
    const val TINT_G = 10
    const val TINT_B = 8
    /** one corner for every plate, well, stage and zoom (SingleType.R, the kit's MODULE_R) */
    const val R = SingleType.R
    /** THE INK EDGE (the comic-ink line of our top HUD: a dark outline with a warm hairline inside it), px at the 1080-line scale */
    const val INK_W = 2f
    const val INK_ALPHA = 170
    const val LINE_W = 1f
    const val LINE_ALPHA = 80
    /** the words over glass keep a soft dark shadow (radius, dy) */
    const val SHADOW_R = 4f
    const val SHADOW_DY = 1.5f

    /** THE TYPE: SingleType's three sizes and nothing between (no shrink-to-fit on the top screen: a long line is cut, a long list scrolls) */
    val SIZES = floatArrayOf(SingleType.TITLE, SingleType.BODY, SingleType.SMALL)
    /** the size of the scale nearest [px] (the editor's text control steps between these) */
    fun nearest(px: Float): Float = SIZES.minByOrNull { kotlin.math.abs(it - px) }!!

    /** THE STATES (SingleLook's looks, as the vision draws them) */
    enum class State { EXPLORE, COMBAT, HOME_MENU, ROOM, CHAT_ZOOM, MAP_ZOOM }

    /** the game's dim in [s] (0 = the game as it is) */
    fun dim(s: State): Float = when (s) {
        State.EXPLORE, State.COMBAT -> 0f
        State.HOME_MENU -> 0.30f
        State.ROOM, State.CHAT_ZOOM, State.MAP_ZOOM -> 0.40f
    }

    /** the controller (the add-on's Wings and our two corner buttons): its alpha in [s], and its scale (a soft step back) */
    fun controllerAlpha(s: State): Float = when (s) {
        State.EXPLORE, State.COMBAT -> 1f
        State.HOME_MENU -> 0.30f
        State.ROOM, State.CHAT_ZOOM, State.MAP_ZOOM -> 0.18f
    }
    fun controllerScale(s: State): Float = if (controllerAlpha(s) < 1f) 0.96f else 1f

    /** the docks (map, quest card, chat, party list) in [s]: shown, or faded out (a menu, a room or a zoom stands over them) */
    fun docksShown(s: State): Boolean = s == State.EXPLORE || s == State.COMBAT

    /** THE MOTION: one curve (Motion.curve, 0.4 0 0.2 1) and these times, ms */
    const val OPEN_MS = Motion.MODULE_OPEN          // a zoom, a room unfolding, a slide-out: 240
    const val CLOSE_MS = Motion.MODULE_CLOSE        // its way back: 200
    const val FADE_IN_MS = 160L                     // a piece fading in where it stands
    const val FADE_OUT_MS = 140L
    const val DIM_MS = 180L                         // the game's dim and the controller's fade, both ways, with the menu
    const val GLIDE_IN_MS = SinglePlayLayout.GROW_MS     // Explore -> Combat
    const val GLIDE_OUT_MS = SinglePlayLayout.SHRINK_MS  // Combat -> Explore
    const val STAGGER_MS = 12L                      // between neighbours (a row's discs, a dock's icons)

    /** the zoom's box at [g] (0 = the piece's own [from] box, 1 = the stage [to]); l, t, r, b - every zoom starts at its piece */
    fun zoomBox(from: FloatArray, to: FloatArray, g: Float): FloatArray {
        val k = g.coerceIn(0f, 1f)
        return FloatArray(4) { from[it] + (to[it] - from[it]) * k }
    }
}

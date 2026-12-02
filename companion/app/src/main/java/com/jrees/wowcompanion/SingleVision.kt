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
 * fade behind a menu, and the motion (one curve, Motion's times). [on] = single screen mode runs with the vision (the user approved the
 * second sheet, 2026-12-01: CompanionHost.singlePlayWire turns it on for a single-screen host, off at its end); off = two screens, every
 * piece exactly as before (the DS-mode pixel tests).
 *
 * Pure (no android.*): SingleVisionTest.
 */
object SingleVision {
    /** single screen mode with the vision (CompanionHost: a single-screen host); off = two screens, nothing of it */
    @Volatile var on = false
    /** ROUND 2 (the user on test 1552, 2026-12-01, approved with every recommended option; docs/SINGLE_SCREEN_ROUND2.md): one square
     *  cast cluster bottom right with a touch page swap, the chat bottom left, bigger room buttons on the DS menu's row, D-pad Left / Right
     *  open the chat sheet / the map sheet, the row and the game one motion each way. On with [on] for a single-screen host */
    @Volatile var round2 = false

    /** round 2: the cast cluster - its page tab on top ([R2_TAB] px) and 4 square slots ([R2_SLOT], one page of the bar's 8) under it,
     *  one window bottom right ([R2_CLUSTER_BOX]); [R2_PAGE_TAB] the tab's place on the screen */
    const val R2_CLUSTER = 216
    const val R2_TAB = 40
    const val R2_SLOT = 96
    val R2_CLUSTER_BOX = SinglePlayLayout.Box(1904 - R2_CLUSTER, 1064 - R2_CLUSTER - R2_TAB, 1904, 1064)
    val R2_PAGE_TAB = SinglePlayLayout.Box(1904 - R2_CLUSTER, 1064 - R2_CLUSTER - R2_TAB, 1904, 1064 - R2_CLUSTER - 8)
    /** a sideways swipe this long on the cluster swaps its page (px) */
    const val R2_SWIPE = 48f
    /** round 2's sheets (D-pad Left / Right): the chat sheet (its chips' row over it), the map sheet and its side column */
    val R2_CHAT_SHEET = SinglePlayLayout.Box(16, 216, 808, 1064)
    val R2_CHAT_HEAD = SinglePlayLayout.Box(16, 152, 808, 208)
    val R2_MAP_SHEET = SinglePlayLayout.Box(16, 136, 1416, 928)
    val R2_MAP_SIDE = SinglePlayLayout.Box(1432, 136, 1904, 928)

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
        State.HOME_MENU -> DIM_MENU
        State.ROOM, State.CHAT_ZOOM, State.MAP_ZOOM -> DIM_ROOM
    }

    /** OUR controller pieces (the two cast clusters; the user's picks 2026-12-01): their alpha in [s], and their scale (a soft step back).
     *  The swirl is not among them: it becomes the menu's hub */
    fun controllerAlpha(s: State): Float = when (s) {
        State.EXPLORE, State.COMBAT -> 1f
        State.HOME_MENU -> 0.30f
        State.ROOM, State.CHAT_ZOOM, State.MAP_ZOOM -> 0.18f
    }
    fun controllerScale(s: State): Float = if (controllerAlpha(s) < 1f) BACK_SCALE else 1f
    const val BACK_SCALE = 0.96f
    /** the clusters' size at alpha [a] on their way back (1 whole .. [BACK_SCALE] at the menu's 0.30 and under) */
    fun backScale(a: Float): Float {
        val m = controllerAlpha(State.HOME_MENU)
        return 1f - (1f - BACK_SCALE) * ((1f - a) / (1f - m)).coerceIn(0f, 1f)
    }

    /** the dim behind the DS menu's row (the ring) and behind a room or Home's stage: the user's 0.30 / 0.40, no blur */
    const val DIM_MENU = 0.30f
    const val DIM_ROOM = 0.40f

    /** the code the app sends for the Wings' fade (PadMapModel.P4_WINGS_FADE, PadMap m215): 28, then 0 = shown / 1 = faded out */

    /** THE WINGS (the add-on's top action bar; the user's pick 2026-12-01: they FADE OUT when a menu opens, not lift): 1 in play, 0 under
     *  any menu, room or zoom, over [DIM_MS] both ways. The build sends it as one new app -> add-on page-4 code ("a menu is up"), picked
     *  then from the free ones ([WINGS_FADE_FREE]); the add-on fades NB.top's alpha on it (its own NB.TOP.DIP path, to 0) */
    fun wingsAlpha(s: State): Float = if (s == State.EXPLORE || s == State.COMBAT) 1f else 0f
    /** the page-4 codes that were free on 1550 (the Wings' fade took 28: PadMapModel.P4_WINGS_FADE) */
    val WINGS_FADE_FREE = (2..10).toList() + 15 + (28..37).toList()

    /** THE CORNER CLUSTERS (the user's pick 2026-12-01, replacing the two corner buttons and the tap-to-cast bar's row): the bar's 8
     *  slots as two 2 x 2 grids, slots 1-4 bottom left, 5-8 bottom right (CastStripModel.gridBox: Movable Home P2's split halves);
     *  [CLUSTER] px square, [CLUSTER_SLOT] px round slots; on the 16 px edge, on the 8 px grid */
    const val CLUSTER = 176
    const val CLUSTER_SLOT = 76
    val CLUSTER_L = SinglePlayLayout.Box(16, 1064 - CLUSTER, 16 + CLUSTER, 1064)
    val CLUSTER_R = SinglePlayLayout.Box(1904 - CLUSTER, 1064 - CLUSTER, 1904, 1064)
    /** THE SWIRL HUB (the user's pick: the home row gives way to one round button at the BOTTOM CENTRE that opens the ring of the home
     *  shortcuts - the DS menu's row rising out of it); its gold XP ring round it */
    const val SWIRL = 96
    val SWIRL_BOX = SinglePlayLayout.Box(960 - SWIRL / 2, 1064 - SWIRL, 960 + SWIRL / 2, 1064)

    /** THE EDITOR'S TEXT CONTROL (the user's pick: three steps tied to the type scale, no free multiplier) */
    enum class TextStep(val label: String, val px: Float) { SMALL("Small", SingleType.SMALL), MEDIUM("Medium", SingleType.BODY), LARGE("Large", SingleType.TITLE) }
    /** the step nearest [px] (a saved free size lands on its nearest step; halfway goes to the larger) */
    fun step(px: Float): TextStep = TextStep.values().minWithOrNull(compareBy<TextStep>({ kotlin.math.abs(it.px - px) }, { -it.px }))!!   // a tie goes up (24 -> Medium)
    /** L3 / R3 (or a tap on the next step): one step down / up, held at the ends */
    fun stepBy(s: TextStep, d: Int): TextStep = TextStep.values()[(s.ordinal + d).coerceIn(0, TextStep.values().size - 1)]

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

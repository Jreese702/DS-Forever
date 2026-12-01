package com.jrees.wowcompanion

/**
 * UNTRACKING THE FOCUSED QUEST UNFOCUSES IT (the user, 2026-11-30: "When untracking a quest it shiuld not remain focused.").
 *
 * The add-on clears the game's focus when the focused quest leaves the tracker (Quests.lua q72: the app's unwatch, the game's own
 * untrack), and the documents then say so. This is the app's side of the same rule, so it never shows a stale focus in between (the
 * Map list's X shows the quest untracked at once, the map document's superTracked comes a moment after the quests document) or with
 * an add-on that left it: the game's focus [focus] on a quest that WAS tracked at the last look and is not now (still the same focus)
 * is no focus here, until the game names another, the quest is tracked again, or the player picks it ([picked]). A focus on a quest
 * the tracker never had (A on an untracked quest, a Polestar step) is left alone. No state survives a restart: a new app believes
 * the game, which the add-on already cleared.
 *
 * Where the focus goes then is the existing fallback, unchanged: the Polestar row's step while it holds, else the default focus
 * ([FocusDefault]: the nearest tracked quest on the player's map, else the first tracked quest in the list's order, else none),
 * which the app makes the game's focus ([DefaultFocusPush]) unless Quest tracking is Vanilla. The app's custom pin is not a quest
 * focus and is never touched by this.
 */
class UntrackFocus {
    private var hidden = 0
    private var lastFocus = 0
    private var lastTracked: Set<Int> = emptySet()

    /** the quest whose focus is not shown (0: none) */
    val unfocused: Int get() = hidden

    /** [game] the game's focus now (0 none), [tracked] the tracker's quests now: the focus to use (0 none) */
    fun focus(game: Int, tracked: Set<Int>): Int {
        if (game > 0 && game == lastFocus && game in lastTracked && game !in tracked) hidden = game
        if (hidden != 0 && (game != hidden || hidden in tracked)) hidden = 0
        lastFocus = game
        lastTracked = tracked.toSet()
        return if (hidden != 0 && game == hidden) 0 else game
    }

    /** the player picked quest [id] as the focus (More > Focus, A on it): shown again even while the game's focus did not move */
    fun picked(id: Int) { if (id == hidden) hidden = 0 }
}

package com.jrees.wowcompanion.fork

/**
 * SINGLE SCREEN MODE ON THE RETROID POCKET DUO: A SHORT WARNING (the user's ruling, 2026-12-03: "Keep the launcher, warn").
 *
 * In single screen mode the bottom screen stays Android's launcher (the 11-25 ruling "bottom = back to the launcher"), and the player
 * may open apps there on purpose. On the Duo that can cost the game: on 12-03 Chrome opened on the bottom screen while flying into a city
 * became the top resumed app, DS Forever dropped to oom adj 50 and the low-memory killer took it 0.36 s later. So when the player turns
 * single screen mode ON during a game on the Duo, the top window's hint plate says so ([TEXT], [MS]) - once per game run, never on the
 * Thor (it has the memory) nor on a one-screen device (the mode is automatic there, the button hidden). Nothing is refused: the toggle's
 * own rules (never in a fight, ...) ran before this is asked. Pure: [DuoSingleWarnTest] drives it.
 */
object DuoSingleWarn {
    /** the plate's words (terse; es / fr in the companion's i18n tables, the hint plate translates) */
    const val TEXT = "Bottom screen is Android's now. Apps opened there can get the game closed in cities."
    /** how long the plate shows it (longer than a one-word hint: a sentence to read) */
    const val MS = 6_000L
    /** after the switch, so the new top window is up to show it */
    const val DELAY_MS = 700L

    /**
     * show the warning now? [duo] the Retroid Pocket Duo by name, [offered] the wheel's button shows (a second screen exists), [on] the
     * switch went INTO single screen mode, [gameOn] a game is up, [game] this game run's stamp (LauncherHooks.gameStartSec), [warnedFor]
     * the run it was last shown in (0 = never)
     */
    fun show(duo: Boolean, offered: Boolean, on: Boolean, gameOn: Boolean, game: Long, warnedFor: Long): Boolean =
        duo && offered && on && gameOn && game > 0L && game != warnedFor
}

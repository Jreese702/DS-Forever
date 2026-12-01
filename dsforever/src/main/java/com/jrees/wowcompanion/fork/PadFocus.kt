package com.jrees.wowcompanion.fork

/**
 * TWO SCREENS: THE PAD DRIVES DS FOREVER FROM THE START (the owner, 2026-12-01, first run on the Retroid Pocket Duo with test 1550: "the
 * game did not gram the retroid duos inputs for the bottom screen I had to touch the local play button").
 *
 * What the Duo showed (dumpsys input): Android's top focused display was the BOTTOM one (display 2), whose focused window was the
 * Retroid's own SecondaryDisplayLauncher - the app was opened from there. Our bottom window ("DSF bottom", the Presentation) is never
 * focusable (the game keeps the focus), and the launcher's activity (MainActivity, its start pages' keys: StartKeys) was focused on
 * display 0 only. A controller with no display of its own sends its keys to the top focused display, so every press went to the Retroid's
 * launcher behind our window until a touch. The Thor never shows this (its launcher's activity is Android's top resumed one at the start).
 *
 * The capability looked at: is the launcher's activity Android's TOP RESUMED one (MainActivity.onTopResumedActivityChanged, delivered
 * after onResume whenever it is - [State.topResumed] null = no answer yet since the resume / start)? A two-screen layout (the game's
 * display is display 0, our Presentation up on another one, no Swap screens, no single screen mode) whose launcher activity is not the top
 * resumed one [GRACE_MS] after the bottom window came has the pad on another app's screen: the launcher's task is brought to the front
 * (DsForeverScreen.gameToFront: ActivityManager.moveTaskToFront, the #383 / #384 move - REORDER_TASKS was declared already, no new
 * permission), which makes display 0 the top focused display again, so the keys reach the start pages as on the Thor. At most [MAX_TRIES]
 * moves per start or return. Only before the game runs (the start pages, Local play, the launcher's menus): in-game input is unchanged.
 *
 * The AYN Thor is left exactly as it was ([thor]: no look is ever scheduled there); a single-screen device never has a bottom
 * Presentation, so nothing runs there either. Pure: [PadFocusTest] drives it.
 */
object PadFocus {
    enum class Step { NONE, BRING_FRONT }

    /** a moment after the bottom window came (Android's top-resumed answer comes right after the resume: well inside this) */
    const val GRACE_MS = 1_500L
    /** a look again after a move (did Android's answer come?) */
    const val RECHECK_MS = 1_500L
    /** moves per start / return of the launcher (never a loop if Android insists) */
    const val MAX_TRIES = 3

    /** DS Forever's main device, kept exactly as before (Build.MANUFACTURER "AYN", Build.MODEL "AYN Thor") */
    fun thor(manufacturer: String?, model: String?): Boolean =
        manufacturer.orEmpty().trim().equals("AYN", ignoreCase = true) && model.orEmpty().contains("Thor", ignoreCase = true)

    data class State(
        /** [thor]: never anything */
        val thor: Boolean,
        val single: Boolean,
        val swap: Boolean,
        /** the launcher activity's display (the game's) */
        val gameDisplay: Int,
        /** our bottom window's display; null = none up */
        val bottomDisplay: Int?,
        /** the bottom window is the Presentation (not Swap screens' activity, not single screen mode's top window) */
        val presentation: Boolean,
        /** up and drawn: alive, not parked */
        val bottomShown: Boolean,
        val gameOn: Boolean,
        val running: Boolean,
        val hidden: Boolean,
        val finishing: Boolean,
        /** the launcher activity's last top-resumed answer since its start / resume; null = none came */
        val topResumed: Boolean?,
        /** a text field of ours types (our window holds the keys on purpose) */
        val typing: Boolean,
        /** an activity of ours is up on the bottom screen (CompanionHost.openOnBottom: a picker, the voice question) */
        val ownActivityThere: Boolean,
        val keysPaused: Boolean,
        /** moves made since the start / return */
        val tries: Int,
    )

    fun decide(s: State): Step = when {
        s.thor -> Step.NONE
        s.single || s.swap -> Step.NONE                                       // their own rules (keysTop, the Swap screens activity)
        s.gameDisplay != DEFAULT_DISPLAY -> Step.NONE                         // the launcher is not on the top screen (moveToTop's move)
        s.bottomDisplay == null || s.bottomDisplay == s.gameDisplay -> Step.NONE
        !s.presentation || !s.bottomShown -> Step.NONE
        s.gameOn -> Step.NONE                                                 // in-game input: unchanged
        !s.running || s.hidden || s.finishing -> Step.NONE                    // the launcher is away: the other screen is the player's
        s.topResumed == true -> Step.NONE                                     // the keys are ours already
        s.typing || s.ownActivityThere || s.keysPaused -> Step.NONE
        s.tries >= MAX_TRIES -> Step.NONE
        else -> Step.BRING_FRONT
    }

    /** android.view.Display.DEFAULT_DISPLAY (kept here so the rule stays a plain JVM function) */
    const val DEFAULT_DISPLAY = 0
}

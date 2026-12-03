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

    /**
     * KEEP THE GAME IN FRONT DURING PLAY (fix/duo-keep-top, 2026-12-03; the owner after the Duo's Ironforge and Stormwind kills: "we
     * really need to build a fix for that. its a critical stopper" and "you need to get creative and pioneer this").
     *
     * What the Duo's logs showed at every one of its low-memory kills (the owner's own at 00:15, 00:17 and 00:21, and Stormwind on test
     * 1563 at 01:08 and 01:19): Android's low-memory killer first took the small apps (the keyboard, android.ext.services, the
     * Retroid's SecondaryDisplayLauncher on the bottom screen, all at oom adj 100), then DS Forever at oom adj 50 - never at 0. The
     * events log of the 01:19 kill gives the step between: Android started the bottom screen's launcher again at once (it is that
     * display's home), it became the TOP RESUMED activity ("wm_on_top_resumed_gained_called ... SecondaryDisplayLauncher" at
     * 01:19:43.500), DS Forever stopped being the top app and was ranked 50 ("recently in front"), and the killer, already at that
     * level, took it 0.34 s later with the game in it. Watched every second the same run: oom adj 0 the whole load, 50 only in the
     * last second.
     *
     * So while the game runs, a top-resumed loss that leaves the launcher's activity resumed (another app's activity came forward on
     * the other screen: not a Home press, not the screen off - those pause it) brings the game's task straight back to the front
     * ([GAME_LOOK_MS] later, DsForeverScreen.gameToFront: the moveTaskToFront single screen mode already uses in the game): Android
     * ranks DS Forever as the app in front again, and the controller's keys stay with the game too. At most [GAME_MAX_PER_MIN] moves
     * a minute. Same layout rules as [decide]; the Thor is left as it was.
     */
    const val GAME_LOOK_MS = 120L
    /** test 1565 (Stormwind 01:51): one move at the loss was not enough - the killed launcher's restart took the top AGAIN half a
     *  second later (its resume), and the killer took DS Forever 0.26 s after that. So a loss opens a [GUARD_MS] guard: a move every
     *  [GUARD_EVERY_MS] while the activity is still resumed (a move with the game's task already in front changes nothing), the rank
     *  read every [RANK_FAST_MS]. Moves at least [MOVE_GAP_MS] apart, at most [GAME_MAX_PER_MIN] a minute */
    /** test 1566 (Stormwind 02:06:50 - 02:07:05): the killer took the bottom screen's launcher TWELVE times, each restart took the top,
     *  each was won back - until the 40-a-minute cap stopped the moves and DS Forever was killed 1 s later. A loss while the activity
     *  stays resumed is never the player's doing (Home and the screen off pause it), so the cap is only a runaway guard now: the
     *  [MOVE_GAP_MS] gap keeps it to a few moves a second at most */
    const val GAME_MAX_PER_MIN = 300
    const val GAME_WINDOW_MS = 60_000L
    const val GUARD_MS = 4_000L
    const val GUARD_EVERY_MS = 300L
    const val RANK_FAST_MS = 50L
    const val MOVE_GAP_MS = 150L

    /** the in-game move is due now ([movesLastMinute] = moves in the last [GAME_WINDOW_MS]; [resumed] = the launcher's activity is
     *  still resumed: a Home press or the screen going off pauses it, and then nothing moves) */
    fun decideInGame(s: State, resumed: Boolean, movesLastMinute: Int): Step = when {
        s.thor -> Step.NONE
        s.single || s.swap -> Step.NONE                                       // single screen mode: keysTop's own rule
        s.gameDisplay != DEFAULT_DISPLAY -> Step.NONE
        s.bottomDisplay == null || s.bottomDisplay == s.gameDisplay -> Step.NONE
        !s.presentation || !s.bottomShown -> Step.NONE
        !s.gameOn -> Step.NONE                                                // before the game: [decide]
        !s.running || s.hidden || s.finishing || !resumed -> Step.NONE        // the player left: the other app is theirs
        s.topResumed != false -> Step.NONE                                    // the game is the top one
        s.typing || s.ownActivityThere || s.keysPaused -> Step.NONE           // ours on the other screen on purpose
        movesLastMinute >= GAME_MAX_PER_MIN -> Step.NONE                      // never a fight with Android
        else -> Step.BRING_FRONT
    }

    /**
     * THE RANK WATCH (fix/duo-keep-top, test 1564 on the Duo, Stormwind 01:35): the top-resumed loss reached the activity
     * (wm_on_top_resumed_lost_called at 01:35:36.963) but no move followed and the killer took DS Forever at adj 50 2.7 s later. So
     * the outcome itself is watched too: while the game runs, a thread of its own reads DS Forever's own oom_score_adj
     * (/proc/self/oom_score_adj) every [RANK_EVERY_MS]; above [RANK_TOP] (Android's foreground rank) with the launcher's activity
     * still resumed, the game's task goes to the front from that thread (the main thread can be stalled by the memory pressure that
     * is the reason for the watch). The same layout rules and the same per-minute cap as [decideInGame].
     */
    const val RANK_EVERY_MS = 250L
    const val RANK_TOP = 0

    /** the rank watch's move is due ([adj] = /proc/self/oom_score_adj, null = unread) (pure) */
    fun decideRank(s: State, adj: Int?, resumed: Boolean, movesLastMinute: Int): Step =
        if (adj == null || adj <= RANK_TOP) Step.NONE else decideInGame(s.copy(topResumed = false), resumed, movesLastMinute)

    /** inside a guard ([guardUntil], elapsed ms) a move is due every [GUARD_EVERY_MS] whatever the rank reads (the rank changes only
     *  once the other app's activity is resumed - too late under pressure) (pure) */
    fun decideGuard(s: State, nowMs: Long, guardUntil: Long, lastMoveAt: Long, resumed: Boolean, movesLastMinute: Int): Step =
        if (nowMs >= guardUntil || nowMs - lastMoveAt < GUARD_EVERY_MS) Step.NONE
        else decideInGame(s.copy(topResumed = false), resumed, movesLastMinute)

    /** two moves at least [MOVE_GAP_MS] apart (pure) */
    fun gapOk(nowMs: Long, lastMoveAt: Long): Boolean = nowMs - lastMoveAt >= MOVE_GAP_MS

    /** "gameOn 1 running 1 hidden 0 finishing 0 resumed 1 top 0 single 0 swap 0 display 0/2 presentation 1 shown 1 typing 0 own 0
     *  paused 0" - the inputs of a decision, for mem.txt (pure) */
    fun words(s: State, resumed: Boolean): String {
        fun b(v: Boolean) = if (v) "1" else "0"
        return "gameOn ${b(s.gameOn)} running ${b(s.running)} hidden ${b(s.hidden)} finishing ${b(s.finishing)} resumed ${b(resumed)} " +
            "top ${when (s.topResumed) { true -> "1"; false -> "0"; null -> "?" }} single ${b(s.single)} swap ${b(s.swap)} " +
            "display ${s.gameDisplay}/${s.bottomDisplay ?: "-"} presentation ${b(s.presentation)} shown ${b(s.bottomShown)} " +
            "typing ${b(s.typing)} own ${b(s.ownActivityThere)} paused ${b(s.keysPaused)}"
    }

    /** android.view.Display.DEFAULT_DISPLAY (kept here so the rule stays a plain JVM function) */
    const val DEFAULT_DISPLAY = 0
}

package com.jrees.wowcompanion.fork

/**
 * THE BOTTOM ANCHOR (fix/duo-bottom-anchor, 2026-12-03; the owner after the Duo's Ironforge kill: "we really need to build a fix for that.
 * its a critical stopper" and "in game settings are probably not going to be a long term fix. you need to get creative and pioneer this").
 *
 * What the Duo showed on tests 1563 - 1566: every low-memory kill took DS Forever at oom adj 50, never 0. The killer first took the
 * Retroid's own launcher on the bottom screen (com.android.launcher3/.secondarydisplay.SecondaryDisplayLauncher, adj 100), which sits on
 * display 2 BEHIND our bottom window (the Presentation "DSF bottom", never focusable). Android starts that launcher again at once - it
 * is display 2's top, visible activity - and its resume makes it the TOP RESUMED activity; the launcher's MainActivity on display 0
 * loses that, Android ranks DS Forever 50, and the killer takes it. The keep-top guard (PadFocus.decideInGame / decideGuard /
 * decideRank) wins each loss back, but on 1566 the launcher was killed and started again twelve times in 15 s.
 *
 * The structural fix: while the game runs in the two-screen layout an activity of OURS ([BottomAnchorActivity]: black, empty, not
 * focusable, its own task, out of Recents) is display 2's top task, under the Presentation (a presentation window is above every
 * activity of its display). The Retroid's launcher is then stopped and invisible there: when the killer takes it, nothing starts it
 * again. And if Android ever makes display 2 the top focused display, the top resumed activity is still ours - the same process as the
 * game, so DS Forever stays ranked as the app in front (adj 0).
 *
 * WHEN (the safer moment): at the game screen's attach ([LOOK_MS] later, the bottom window up), not at the first top loss. A loss comes
 * under the very memory pressure that kills - the activity start would race the killer (on 1563 it took DS Forever 0.34 s after the
 * loss). At the attach memory is calm, and the anchor is in place before the world load. A top loss in the game looks again too (an
 * anchor that Android closed is started again there, under the start guard), and so do the return ([DsForeverScreen.show] ->
 * update) and our own bottom activities' close.
 *
 * WITH PADFOCUS (the controller): the start makes display 2 the top focused display a moment (any activity start does), so the
 * launcher's activity loses top resumed. Right after the start the game's task is brought back to the front (DsForeverScreen.toFront:
 * moveTaskToFront of the game's task only - the anchor has an affinity of its own, so it never moves with it), and again whenever the
 * anchor itself becomes the top resumed one ([giveBack]). The loss also reaches DsForeverScreen.padNote as any loss does: in the game
 * the keep-top guard runs ([PadFocus.GUARD_MS] of moves of the task already in front: nothing changes) - it stays the backstop. The
 * anchor is never PadFocus's "own activity there" (that flag means a picker holds the keys on purpose); PadFocus.decide (before the
 * game) never meets it, as the anchor runs only while the game does. The anchor's window is FLAG_NOT_FOCUSABLE, so a key never stops
 * on it: while display 2 is the top one for a moment, the key waits for the move back and then goes to display 0's game.
 *
 * NEVER: the AYN Thor ([PadFocus.thor]: its behaviour stays exactly as before), single screen mode (the bottom screen is Android's
 * launcher there by the owner's pick), Swap screens (the game is on the second screen), Streaming, no bottom Presentation on another
 * display, the launcher away (Home, the screen off: the bottom screen is the player's - finished at [DsForeverScreen.hide]). A new
 * start waits while our own activity is on the bottom screen (a picker, the voice question: a start would put the anchor OVER it) or a
 * field of ours types; an anchor already up stays under them (they are started later, so above it). At most [START_GUARD_N] starts in
 * [START_GUARD_MS], [GAME_MAX] a game: then none again until the next game. A device whose launcher pauses at the anchor's start (no
 * multi-resume: [pausedByStart]) never gets one again this run. Pure: [BottomAnchorTest] drives it.
 *
 * THE LID AND THE SLEEP (the int/1568 regression, DuoLidLifecycleTest): the launcher's return after the lid / the screen off went
 * show -> update -> twoScreens -> a look that STARTED the anchor - an activity start at the lid's reopen. Now: never while the screen
 * is off ([State.awake]) or the bottom window's display is gone or not ON ([State.bottomOn]); a look from a display event (removed /
 * added / changed: twoScreens) only keeps or finishes ([decide]'s startLook false); and a hide that was not the player's own leave
 * (no leave hint: the lid, the sleep, another app over us) disarms it ([State.armed]) until the game is up again - the game screen's
 * attach, or a top loss while the game runs and shows (Android taking the top from the game: the danger the anchor is for).
 */
object BottomAnchor {
    enum class Step { NONE, START, FINISH }

    /** a decision and its reason (mem.txt); [refusal] = wanted but not started now */
    data class Verdict(val step: Step, val why: String, val refusal: Boolean = false)

    /** the look after the game screen's attach (and every other look: coalesced) */
    const val LOOK_MS = 750L
    /** starts in a window (never a loop if Android keeps closing it) */
    const val START_GUARD_N = 3
    const val START_GUARD_MS = 60_000L
    /** starts a game (one at the attach, the rest for Android's own closes) */
    const val GAME_MAX = 6
    /** the asked activity has this long to come */
    const val ADOPT_MS = 5_000L
    /** the launcher paused this soon after a start = the start paused it (no multi-resume): never again this run */
    const val PAUSE_AT_START_MS = 1_000L
    /** onTopResumedActivityChanged (Android 10, API 29): without it the anchor's top could never be given back */
    const val MIN_SDK = 29

    data class State(
        val thor: Boolean,
        val sdk: Int,
        val single: Boolean,
        val swap: Boolean,
        val stream: Boolean,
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
        /** a text field of ours types (our window holds the keys on purpose) */
        val typing: Boolean,
        /** an activity of ours is up on the bottom screen (CompanionHost.openOnBottom: a picker, the voice question) */
        val ownActivityThere: Boolean,
        val keysPaused: Boolean,
        /** no anchor again this run ([pausedByStart], or an earlier give-up) */
        val off: Boolean,
        /** the anchor's display, asked or up; null = none */
        val anchorDisplay: Int?,
        /** the screen is on (PowerManager.isInteractive): never an anchor with the screen asleep / the lid shut */
        val awake: Boolean = true,
        /** the bottom window's display is listed and its state ON (not removed, not OFF by the lid / the sleep) */
        val bottomOn: Boolean = true,
        /** a start may come: false after a hide that was not the player's leave, until the game is up again (attach / a top loss in play) */
        val armed: Boolean = true,
    )

    /** null = the anchor belongs on the bottom screen now; else why not (pure) */
    fun notWanted(s: State): String? = when {
        s.thor -> "the Thor"
        s.sdk < MIN_SDK -> "Android ${s.sdk}"
        s.stream -> "Streaming"
        s.single -> "one screen mode"
        s.swap -> "Swap screens"
        !s.gameOn -> "no game"
        !s.awake -> "the screen is off"
        !s.running || s.hidden || s.finishing -> "the launcher is away"
        s.gameDisplay != PadFocus.DEFAULT_DISPLAY -> "the game on display ${s.gameDisplay}"
        s.bottomDisplay == null || s.bottomDisplay == s.gameDisplay -> "no bottom window on another display"
        !s.presentation -> "the bottom window is no Presentation"
        !s.bottomShown -> "the bottom window is not shown"
        !s.bottomOn -> "the bottom display is off or gone"
        else -> null
    }

    /**
     * the look: FINISH an anchor that is not wanted (or sits on another display than the bottom window: the next look starts it on the
     * right one); START one that is wanted and missing, unless our own activity / typing is on the bottom screen now (a new task goes on
     * top: it would cover them), the run gave up, or the start guard is full ([recentStarts] elapsed ms, [gameStarts] this game).
     * Never a START from a look that may not start ([startLook] false: a display event's) or while disarmed ([State.armed]) (pure)
     */
    fun decide(s: State, recentStarts: List<Long>, gameStarts: Int, now: Long, startLook: Boolean = true): Verdict {
        val no = notWanted(s)
        if (no != null) return if (s.anchorDisplay != null) Verdict(Step.FINISH, no) else Verdict(Step.NONE, no)
        if (s.anchorDisplay != null) return if (s.anchorDisplay == s.bottomDisplay) Verdict(Step.NONE, "up on display ${s.anchorDisplay}")
            else Verdict(Step.FINISH, "on display ${s.anchorDisplay}, the bottom window on ${s.bottomDisplay}")
        return when {
            !startLook -> Verdict(Step.NONE, "a display event never starts it")
            !s.armed -> Verdict(Step.NONE, "waits for the game after the sleep / the lid", refusal = true)
            s.off -> Verdict(Step.NONE, "off for this run", refusal = true)
            s.ownActivityThere || s.keysPaused -> Verdict(Step.NONE, "our activity is on the bottom screen", refusal = true)
            s.typing -> Verdict(Step.NONE, "a field of ours types", refusal = true)
            gameStarts >= GAME_MAX -> Verdict(Step.NONE, "$gameStarts starts this game", refusal = true)
            !startAllowed(recentStarts, now) -> Verdict(Step.NONE, "$START_GUARD_N starts in ${START_GUARD_MS / 1000} s", refusal = true)
            else -> Verdict(Step.START, "display ${s.bottomDisplay}")
        }
    }

    /** at most [START_GUARD_N] starts in [START_GUARD_MS] (pure) */
    fun startAllowed(recent: List<Long>, now: Long): Boolean = recent.count { now - it < START_GUARD_MS } < START_GUARD_N

    /** the controller back to the game (the anchor became the top resumed one, or right after its start): while the game runs and shows,
     *  the launcher's activity still resumed, and nothing of ours holds the keys on purpose (pure) */
    fun giveBack(s: State, resumed: Boolean): Boolean =
        !s.thor && s.gameOn && s.running && !s.hidden && !s.finishing && resumed && !s.typing && !s.ownActivityThere && !s.keysPaused

    /** the launcher's pause / stop came [PAUSE_AT_START_MS] or sooner after an anchor start ([startAt] elapsed ms, 0 = none) (pure) */
    fun pausedByStart(startAt: Long, hideAt: Long): Boolean = startAt > 0L && hideAt >= startAt && hideAt - startAt <= PAUSE_AT_START_MS
}

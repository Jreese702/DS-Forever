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
 * field of ours types; an anchor already up stays under them (they are started later, so above it). A device whose launcher pauses at
 * the anchor's start (no multi-resume) gets none for a while ([startPaused] / [offFor]) - round 4: only on proof, never for good.
 * Pure: [BottomAnchorTest] drives it.
 *
 * NEVER A LOOP (round 3, the review of 72f31f0d5: the old [GAME_MAX]-a-game budget was spent by OUR OWN finishes - one screen on / off,
 * a lost Presentation reopened, the bottom display OFF / ON, a wrong-display close - and after ~5 of them the anchor was refused for the
 * rest of the game, hours, with the Duo's kills back). Two guards now, neither spent for good by our own finishes:
 *  - the per-minute cap: at most [START_GUARD_N] starts in [START_GUARD_MS], whatever ended them (a flapping display never starts it more
 *    than that a minute); a refusal looks again by itself the moment the window frees a start ([windowWaitMs]);
 *  - the loop guard: only ANDROID'S OWN closes count ([androidClose]: EVERY close by Android, however long after the start - round 4:
 *    the old 30 s bound let a slow loop run for ever -, a start that never came, and one Android put on another display than asked)
 *    - at most [LOOP_N] in [LOOP_MS], then a pause until the oldest falls out, and a look by itself then. A finish of ours is never
 *    counted there. LOOP_N 3 in LOOP_MS 10 min kept: a healthy anchor lives for the whole game (no close at all), so three of
 *    Android's closes in ten minutes is a fight, never normal use; and the pause ends by itself.
 *
 * NEVER A FALSE "OFF" (round 4, the review of 5a2c0c1e5): the launcher pausing within [PAUSE_AT_START_MS] of a start with no leave hint
 * is only a SAMPLE (an incoming call, an alarm, a notification activity can come in that window). It turns the anchor off only on
 * PROOF ([startPaused]): the anchor landed on the game's display, or the game lost its top to OUR anchor (it became the top resumed
 * activity with the launcher paused). And even then for a while ([offFor]: [PAUSE_OFF_MS], doubled at each proof in a row, at most
 * [PAUSE_OFF_MAX_MS]) - a clean start (up on the bottom display, the launcher still in front [PAUSE_AT_START_MS] later) resets it.
 *
 * COVERED IN PLAY (round 4): another app's activity over the anchor on display 2 with the game up and the screen on ([coverRestarts]:
 * the Retroid's launcher started again over it) - finished and looked at again (a new start puts it back on top), bounded by the
 * per-minute cap; never over our own bottom activities, never in the lid / the sleep.
 *
 * ONE DECISION, EVERY EVENT (round 2 of the int/1568 regression, the review of c87f37206): the anchor's whole rule is [decide], looked at
 * ([DsForeverScreen].anchorSoon, coalesced [LOOK_MS]) on every event that can change it - the game screen's attach, the return, every
 * bottom-window look (twoScreens: display added / removed / changed, the single screen switch, the watchdog's reopen), the bottom window
 * lost, a top loss in play, our own bottom activity's close - and again by itself when a verdict asks for it ([Verdict.lookAgainMs]: a
 * finish on the wrong display, the settle below). A START needs every hard condition of [notWanted] - never the Thor, never single
 * screen mode, never the screen off ([State.awake]), never a bottom display that is gone or not ON ([State.bottomOn]), never without
 * the bottom Presentation shown - so a display removed / turned off can only ever FINISH it. Whatever took it down (one screen off,
 * the Presentation lost and reopened, a new display id, Home / Recents, a call / a notification / an alarm over us), the next look
 * with the game up brings it back.
 *
 * THE LID AND THE SLEEP (DuoLidLifecycleTest: no activity started at all through the lid's close AND its reopen): the only arm flag
 * ([State.armed]). It is cleared ([disarms]) when the screen goes off (PowerManager.isInteractive false) or, while the launcher is away,
 * when the bottom window's display goes OFF or is removed - the lid / the sleep, never the player's leave or another app over us. A
 * disarmed anchor comes back by itself once the hard conditions have held [RETURN_SETTLE_MS] in a row (the panels settled after the
 * lid: [settleLeft], the look asks again for the rest), or at once at a top loss in play with the screen on (Android taking the top
 * from the game: the danger the anchor is for) or the next game screen's attach. The give-back ([giveBack]) needs the screen on and the
 * bottom display ON too, and a hide cancels a delayed one.
 */
object BottomAnchor {
    enum class Step { NONE, START, FINISH }

    /** a decision and its reason (mem.txt); [refusal] = wanted but not started now */
    data class Verdict(val step: Step, val why: String, val refusal: Boolean = false, val lookAgainMs: Long = 0L)

    /** the look after the game screen's attach (and every other look: coalesced) */
    const val LOOK_MS = 750L
    /** starts in a window (never a loop if Android keeps closing it) */
    const val START_GUARD_N = 3
    const val START_GUARD_MS = 60_000L
    /** at most [LOOP_N] of Android's closes ([androidClose]) in [LOOP_MS]: then no start until the oldest falls out */
    const val LOOP_N = 3
    const val LOOP_MS = 10 * 60_000L
    /** the asked activity has this long to come */
    const val ADOPT_MS = 5_000L
    /** the launcher paused this soon after a start = a SAMPLE that the start paused it (no multi-resume); off only on proof ([startPaused]) */
    const val PAUSE_AT_START_MS = 1_000L
    /** an anchor on its way at such a pause is kept this long after the hide to see where it lands / whether it takes the top */
    const val PROBE_MS = 2_000L
    /** off after a proven start pause: this long, doubled at each proof in a row ([offFor]) */
    const val PAUSE_OFF_MS = 10 * 60_000L
    const val PAUSE_OFF_MAX_MS = 60 * 60_000L
    /** onTopResumedActivityChanged (Android 10, API 29): without it the anchor's top could never be given back */
    const val MIN_SDK = 29
    /** disarmed (the lid / the sleep): the screens and the bottom Presentation hold this long in a row before the anchor comes back by
     *  itself (DuoLidLifecycleTest: nothing started at the reopen itself) */
    const val RETURN_SETTLE_MS = 5_000L

    data class State(
        val thor: Boolean,
        val sdk: Int,
        /** the Retroid Pocket Duo by name (DsForeverScreen.duoDevice): the anchor is the Duo's fix and runs nowhere else. Issue 697 (an
         *  AYANEO Pocket DS, 1.0.51): there the anchor took the top at every bottom-screen touch, the moves never gave the keys back, and
         *  display 2 held only windows that can't take keys - "Input dispatching timed out (no focused window)" every few seconds */
        val duo: Boolean = true,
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
        /** no anchor until then (elapsed ms; 0 = never off): a proven start pause ([startPaused] / [offFor]) - never for a whole game */
        val offUntil: Long = 0L,
        /** the anchor's display: where its activity really sits once up (Android may move it), else the one asked; null = none */
        val anchorDisplay: Int?,
        /** the screen is on (PowerManager.isInteractive): never an anchor with the screen asleep / the lid shut. FAILS OPEN: unreadable =
         *  true (the lid is then caught by [bottomOn] and the hide's finish alone) */
        val awake: Boolean = true,
        /** the bottom window's display is listed, valid and its state exactly Display.STATE_ON (not removed, not OFF by the lid / the
         *  sleep). FAILS CLOSED: never run on the Duo before round 3 - a panel that reports another state never gets the anchor, so the
         *  reason is in mem.txt ("bottom anchor: not wanted (the bottom display is off or gone ...") */
        val bottomOn: Boolean = true,
        /** false after the lid / the sleep ([disarms]) until the settle ([RETURN_SETTLE_MS]), a top loss in play or the next attach */
        val armed: Boolean = true,
    )

    /** null = the anchor belongs on the bottom screen now; else why not (pure) */
    fun notWanted(s: State): String? = when {
        s.thor -> "the Thor"
        !s.duo -> "not the Retroid Pocket Duo"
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
     * the look: FINISH an anchor that is not wanted (or sits on another display than the bottom window: looked at again [LOOK_MS] later,
     * which starts it on the right one); START one that is wanted and missing, unless our own activity / typing is on the bottom screen now
     * (a new task goes on top: it would cover them), the run gave up, the loop guard is full ([quickCloses]: Android's own quick closes,
     * elapsed ms) or the per-minute cap is ([recentStarts] elapsed ms) - those two look again by themselves when their window frees a
     * start ([Verdict.lookAgainMs]). Disarmed ([State.armed] false: after the lid / the sleep) it starts only once the hard conditions have held
     * [RETURN_SETTLE_MS] since [wantedSince] (elapsed ms, 0 = not yet: [wantedSince]); before that it asks to look again (pure)
     */
    fun decide(s: State, recentStarts: List<Long>, quickCloses: List<Long>, now: Long, wantedSince: Long = 0L): Verdict {
        val no = notWanted(s)
        if (no != null) return if (s.anchorDisplay != null) Verdict(Step.FINISH, no) else Verdict(Step.NONE, no)
        if (s.anchorDisplay != null) return if (s.anchorDisplay == s.bottomDisplay) Verdict(Step.NONE, "up on display ${s.anchorDisplay}")
            else Verdict(Step.FINISH, "on display ${s.anchorDisplay}, the bottom window on ${s.bottomDisplay}", lookAgainMs = LOOK_MS)
        return when {
            now < s.offUntil -> Verdict(Step.NONE, "the launcher paused at its start: off ${(s.offUntil - now + 999) / 1000} s more", refusal = true,
                lookAgainMs = s.offUntil - now)
            s.ownActivityThere || s.keysPaused -> Verdict(Step.NONE, "our activity is on the bottom screen", refusal = true)
            s.typing -> Verdict(Step.NONE, "a field of ours types", refusal = true)
            windowWaitMs(quickCloses, now, LOOP_N, LOOP_MS) > 0L -> Verdict(Step.NONE,
                "Android closed it $LOOP_N times right after its start in ${LOOP_MS / 60_000} min", refusal = true,
                lookAgainMs = windowWaitMs(quickCloses, now, LOOP_N, LOOP_MS))
            !startAllowed(recentStarts, now) -> Verdict(Step.NONE, "$START_GUARD_N starts in ${START_GUARD_MS / 1000} s", refusal = true,
                lookAgainMs = windowWaitMs(recentStarts, now, START_GUARD_N, START_GUARD_MS))
            !s.armed && settleLeft(wantedSince, now) > 0L ->
                Verdict(Step.NONE, "the screens settle after the lid / the sleep", refusal = true, lookAgainMs = settleLeft(wantedSince, now))
            !s.armed -> Verdict(Step.START, "display ${s.bottomDisplay}, settled after the lid / the sleep")
            else -> Verdict(Step.START, "display ${s.bottomDisplay}")
        }
    }

    /** since when the anchor is wanted ([notWanted] null) at every look in a row: [prev] kept, set [now] at the first, 0 when not (pure) */
    fun wantedSince(prev: Long, wanted: Boolean, now: Long): Long = if (!wanted) 0L else if (prev > 0L) prev else now

    /** the settle still to wait after the lid / the sleep ([since] 0 = not wanted yet: all of it) (pure) */
    fun settleLeft(since: Long, now: Long): Long = if (since <= 0L) RETURN_SETTLE_MS else maxOf(0L, RETURN_SETTLE_MS - (now - since))

    /** the lid / the sleep: the screen off ([awake] false) at any time, or the bottom window's display OFF / gone while the launcher is
     *  away ([hidden]) - never the player's own leave, never another app over us (pure) */
    fun disarms(awake: Boolean, hidden: Boolean, bottomOn: Boolean): Boolean = !awake || (hidden && !bottomOn)

    /** at most [START_GUARD_N] starts in [START_GUARD_MS] (pure) */
    fun startAllowed(recent: List<Long>, now: Long): Boolean = windowWaitMs(recent, now, START_GUARD_N, START_GUARD_MS) == 0L

    /** how long until fewer than [n] of [times] (elapsed ms) lie in the last [windowMs]: 0 = already (pure) */
    fun windowWaitMs(times: List<Long>, now: Long, n: Int, windowMs: Long): Long {
        val inWindow = times.filter { now - it < windowMs }.sorted()
        if (inWindow.size < n) return 0L
        // the (size - n + 1) oldest must fall out: the last of them leaves at its time + the window
        return maxOf(1L, inWindow[inWindow.size - n] + windowMs - now)
    }

    /** an end of the anchor that counts toward the loop guard: ANDROID's (never ours), however long after its start (round 4: no time
     *  bound - a close 31 s after each start was an unbounded slow loop); [startAt] 0 = no start of ours (pure) */
    fun androidClose(byAndroid: Boolean, startAt: Long): Boolean = byAndroid && startAt > 0L

    /** the controller back to the game (the anchor became the top resumed one, or right after its start): while the game runs and shows,
     *  the launcher's activity still resumed, the screen on and the bottom display ON (never a move in the lid / the sleep), and nothing
     *  of ours holds the keys on purpose. Round 3 (D): the bottom display removed with the screen on and Android moving the anchor's task
     *  onto the game's display ABOVE the game ([State.anchorDisplay] is where it really sits) - given back too, the bottom display gone
     *  or not: the next look finishes it (pure) */
    fun giveBack(s: State, resumed: Boolean): Boolean =
        !s.thor && s.gameOn && s.running && !s.hidden && !s.finishing && resumed && s.awake &&
            (s.bottomOn || (s.anchorDisplay != null && s.anchorDisplay == s.gameDisplay)) && !s.typing && !s.ownActivityThere && !s.keysPaused

    /** the launcher's pause / stop came [PAUSE_AT_START_MS] or sooner after an anchor start ([startAt] elapsed ms, 0 = none): a SAMPLE
     *  only - a call / an alarm / a notification activity can come in that window too ([startPaused] decides) (pure) */
    fun pausedByStart(startAt: Long, hideAt: Long): Boolean = startAt > 0L && hideAt >= startAt && hideAt - startAt <= PAUSE_AT_START_MS

    /** round 4: the start's OWN pause - a sample ([sample]: [pausedByStart], no leave hint, the screen on) AND proof: the anchor landed on
     *  the game's display ([landedOnGame]) or the game lost its top to OUR anchor ([anchorTookTop]: it became the top resumed activity
     *  with the launcher paused). Never the sample alone (pure) */
    fun startPaused(sample: Boolean, landedOnGame: Boolean, anchorTookTop: Boolean): Boolean = sample && (landedOnGame || anchorTookTop)

    /** how long the anchor is off after the [proofs]-th proven start pause in a row (1 = the first): [PAUSE_OFF_MS] doubled each time, at
     *  most [PAUSE_OFF_MAX_MS]; a clean start resets the row (pure) */
    fun offFor(proofs: Int): Long {
        if (proofs <= 0) return 0L
        var ms = PAUSE_OFF_MS
        repeat(minOf(proofs - 1, 8)) { ms *= 2 }
        return minOf(ms, PAUSE_OFF_MAX_MS)
    }

    /** round 4: another app's activity covered the anchor - finished and looked at again ([true]) only in play (the game up, the launcher in
     *  front, the screen on, the bottom display ON) and never over our own bottom activities (they come over it on purpose); else left as
     *  it is (pure) */
    fun coverRestarts(s: State): Boolean = !s.thor && s.gameOn && s.running && !s.hidden && !s.finishing && s.awake && s.bottomOn &&
        !s.ownActivityThere && !s.keysPaused && !s.typing

    /** round 4: a top loss in play re-arms a disarmed anchor only once the settle after the lid / the sleep is over ([settleLeft] 0) -
     *  else the settle finishes first (its own look starts it) (pure) */
    fun topLossArms(awake: Boolean, wantedSince: Long, now: Long): Boolean = awake && settleLeft(wantedSince, now) == 0L
}

package com.jrees.wowcompanion.fork

import com.jrees.wowcompanion.SingleScreen

/**
 * SINGLE SCREEN MODE: WHEN "Tap the game for the controller" MAY SHOW (the owner, 2026-12-01, test build 1552: the stuck keys prompt
 * "isnt even correct half the time"; "yes look into why the stuck keys prompt is wrong").
 *
 * Up to 1552 the plate came on a timer alone: Android's top-resumed answer said the launcher's activity was no more the top one (or the
 * LAST answer was replayed at a switch, a return, our activity on the other screen closing), the game's task was moved forward, and
 * [SingleScreen.KEYS_BACK_MS] + [SingleScreen.KEYS_STUCK_MS] later the plate went up unless a NEW answer had come - nothing ever looked
 * at whether the game was in fact getting the controller, and nothing at the plate's time looked again at what the start had looked at
 * (a field of ours typing, our own activity on the other screen, the game gone). A move that changes nothing (the game's task WAS on top:
 * a replayed answer older than the truth) sends no new answer either, so the plate went up over a game that had the pad all along.
 *
 * Now [decide] is asked at the plate's time and every rule must hold, in this order (the first that fails says why, for the log):
 * single screen mode, the game up, the launcher showing (running, not hidden, not finishing), the top window up, no field of ours typing,
 * none of our activities holding the keys on the other screen, the keys still away by our count and by Android's last answer - and NO
 * controller press reached the game's own handler since a moment after the keys went away ([PadAtGame]: the launcher is the only way a pad
 * press reaches the game, so a press there is the proof). A slow key path (the a11y key filter's ~500 ms, WCKEY keylag) pushes the
 * plate's time back by the last press's lag, so a press already on its way is not overtaken. The plate also goes the moment such a
 * press arrives (DsForeverScreen's PadAtGame listener, [proof]). A replayed answer (a switch, a return, our activity's close) older than
 * such a press starts nothing. Pure: [KeysPlateTest] drives it.
 */
object KeysPlate {
    /** a press that reaches the game within this long after the keys went away may have left before they did (the answer and the key
     *  come on different paths): no proof either way */
    const val PROOF_AFTER_MS = 250L
    /** the most the plate waits on for a slow key path */
    const val LAG_MAX_MS = 1_500L
    /** the plate's normal time after the keys went away (the move at KEYS_BACK_MS, then KEYS_STUCK_MS for Android's answer) */
    val DUE_MS: Long get() = SingleScreen.KEYS_BACK_MS + SingleScreen.KEYS_STUCK_MS

    data class Look(
        val single: Boolean,
        val gameOn: Boolean,
        val running: Boolean,
        val hidden: Boolean,
        val finishing: Boolean,
        /** the top window is up (alive, not parked) */
        val topUp: Boolean,
        val typing: Boolean,
        /** one of our activities is up on the other screen (it holds the keys on purpose) */
        val keysPaused: Boolean,
        /** our count: the keys went away and nothing brought them back */
        val away: Boolean,
        /** Android's last top-resumed answer: the launcher's activity is the top one */
        val top: Boolean,
        /** uptime the keys went away */
        val awayAt: Long,
        /** uptime of the last pad press at the game's handler (PadAtGame.lastAt) */
        val padAt: Long,
        /** the last press's lag, ms (PadAtGame.lastLagMs) */
        val lagMs: Long,
        val now: Long,
    )

    sealed class Verdict {
        abstract val why: String
        /** the plate goes up */
        data class Show(override val why: String) : Verdict()
        /** not yet: looked at again in [ms] */
        data class Wait(val ms: Long, override val why: String) : Verdict()
        /** no plate, and the away ends (nothing to wait for: the keys are the game's, or the plate has no place now) */
        data class No(override val why: String) : Verdict()
    }

    /** a press reached the game after the keys went away (proof the game has the pad) */
    fun proof(awayAt: Long, padAt: Long): Boolean = padAt >= awayAt + PROOF_AFTER_MS

    /** the wait added for a slow key path: the last press's lag when it was slow, at most [LAG_MAX_MS] */
    fun lagSlack(lagMs: Long): Long = if (lagMs >= SLOW_MS) lagMs.coerceAtMost(LAG_MAX_MS) else 0L
    private const val SLOW_MS = 100L

    fun decide(l: Look): Verdict = when {
        !l.single -> Verdict.No("two screens")
        !l.gameOn -> Verdict.No("the game is not up")
        !l.running || l.hidden || l.finishing -> Verdict.No("the launcher is away")
        !l.topUp -> Verdict.No("the top window is not up")
        l.typing -> Verdict.No("a field of ours types (it holds the keys on purpose)")
        l.keysPaused -> Verdict.No("our activity on the other screen holds the keys")
        !l.away -> Verdict.No("the keys are not away")
        l.top -> Verdict.No("Android's answer: the game's activity is the top one")
        proof(l.awayAt, l.padAt) -> Verdict.No("a controller press reached the game ${l.now - l.padAt} ms ago")
        l.now < l.awayAt + DUE_MS + lagSlack(l.lagMs) -> Verdict.Wait(l.awayAt + DUE_MS + lagSlack(l.lagMs) - l.now,
            "not yet (key lag ${l.lagMs} ms)")
        else -> Verdict.Show("Android's answer: another screen has the keys, the game's task moved forward, and no controller press " +
            "reached the game in ${l.now - l.awayAt} ms")
    }
}

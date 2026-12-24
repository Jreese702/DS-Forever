package com.jrees.wowcompanion

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.SharedPreferences

/**
 * DID THE LAST SESSION END BADLY? (the user, 2026-11-08: "We need to give players a way to report crashes from the main app, so like if
 * their last run crashed, then it submits a log of any of the details that we could possibly use"; pick "Ask: one-tap Send").
 *
 * Two witnesses, both kept across the app's own death:
 *  - a "the game is running" mark in our prefs, set at the game's start and cleared at its end (GameLife): still there at the next
 *    start = DS Forever died while the game ran;
 *  - Android's own record of how this app's last process ended (ApplicationExitInfo, API 30): a crash, a native crash, a freeze (ANR),
 *    Android's low-memory kill or a signal (#37: "LOW_MEMORY ... pss 1256 MB").
 * A swipe-away, a force stop by the player or our own clean exit is no crash (our own process kill too: [ownExit], issue #355). The
 * start screen then asks "Your last session ended unexpectedly" with Send report / Not now; Send builds the ordinary problem report (it already carries the exit records, the game's
 * crash files, the DXVK log and the last logs, through the privacy pass).
 */
object LastRun {
    private var prefs: SharedPreferences? = null
    /** the start screen's question, or null: what ended the last session, in words */
    @Volatile var pending: String? = null
        private set

    fun init(ctx: Context) {
        if (prefs != null) return
        prefs = ctx.applicationContext.getSharedPreferences("dsf_last_run", Context.MODE_PRIVATE)
        runCatching { loadEnd() }
        runCatching { check(ctx.applicationContext) }.onFailure { android.util.Log.w("WCLASTRUN", "check: ${it.message}") }
    }

    // ---------------------------------------------------------------- the game's mark (GameLife)
    fun gameStarted(now: Long = System.currentTimeMillis()) { prefs?.edit()?.putLong("running", now)?.putBoolean("world", false)?.apply() }
    fun gameInWorld() { prefs?.edit()?.putBoolean("world", true)?.remove(KEY_EARLY_CRASHES)?.apply(); earlyCrashes = 0 }
    fun gameEnded() { prefs?.edit()?.remove("running")?.remove("world")?.remove(KEY_LOW_KILLS)?.apply(); lowKills = 0 }

    // ---------------------------------------------------------------- issue 753: how the last game ended, for the report
    /**
     * HOW THE LAST GAME ENDED (issue 753: the game crashed a few seconds after it read the login, every time, with status 0; the report
     * said nothing of it: the line that did was hidden by the privacy pass and DS Forever's own log was cut at the report's limit). Kept
     * across DS Forever's own restarts, for the report's first section ([endLine]). The words and the fatal line are GameLife's, the
     * fatal line already through the privacy pass.
     */
    @Volatile private var endWords: String? = null
    @Volatile private var endFatal: String? = null
    @Volatile private var endAt = 0L
    /** the crashes before the world was reached that DS Forever did not cause (GameLife.earlyCrash), since the world was last reached;
     *  apart from GameLife.quickExits (a start that fails at once). Kept across restarts; the report's only, the start screen says nothing */
    @Volatile var earlyCrashes = 0
        private set
    const val KEY_EARLY_CRASHES = "crashesBeforeTheWorld"
    private const val KEY_END = "lastGameEnd"
    private const val KEY_END_FATAL = "lastGameEndFatal"
    private const val KEY_END_AT = "lastGameEndAt"

    /** the game ended ([words]: GameLife.endWords; [fatal]: its fatal line, null = none seen; [early]: count it in [earlyCrashes]) */
    fun gameEndedAs(words: String, fatal: String?, early: Boolean, now: Long = System.currentTimeMillis()) {
        endWords = words; endFatal = fatal; endAt = now
        if (early) earlyCrashes++
        prefs?.edit()?.putString(KEY_END, words)?.putString(KEY_END_FATAL, fatal)?.putLong(KEY_END_AT, now)
            ?.putInt(KEY_EARLY_CRASHES, earlyCrashes)?.apply()
    }

    private fun loadEnd() {
        val p = prefs ?: return
        endWords = p.getString(KEY_END, null); endFatal = p.getString(KEY_END_FATAL, null); endAt = p.getLong(KEY_END_AT, 0L)
        earlyCrashes = p.getInt(KEY_EARLY_CRASHES, 0)
    }

    /** the report's "Last game end: ..." line; [stamp] = the report's own way to write a time */
    fun endLine(stamp: (Long) -> String): String = endLine(endWords, endFatal, endAt, earlyCrashes, stamp)

    /** (pure) */
    fun endLine(words: String?, fatal: String?, at: Long, early: Int, stamp: (Long) -> String): String =
        "Last game end: " + (words?.let { "${stamp(at)}: $it" } ?: "(none recorded)") +
            "; crashes before the world since it was last reached: $early" + (fatal?.let { "; fatal line: $it" } ?: "")

    // ---------------------------------------------------------------- fix/duo-city-memory: low-memory kills in a row
    /**
     * THE SAFETY NET (the owner, 2026-12-02, the Retroid Pocket Duo: "Did we try the new video driver on the duo? I cant turn it on
     * before it crashes", then "The game before I can even get to the settings"): Android's LOW_MEMORY kills of DS Forever while the
     * local game ran, in a row. A game that ends while DS Forever lives ([gameEnded]) starts the count again. At [NOTICE_AT] the
     * pre-game screen (the chooser) shows one line ([noticeWords]) pointing at the Menu's Graphics driver button.
     */
    @Volatile var lowKills = 0
        private set
    const val KEY_LOW_KILLS = "lowMemoryKillsInARow"
    const val NOTICE_AT = 2

    /** the count after Android's new exit record ([reason]; [gameRunning] = the game's mark was still set) (pure) */
    fun nextLowKills(prev: Int, reason: Int, gameRunning: Boolean): Int =
        if (gameRunning && reason == ApplicationExitInfo.REASON_LOW_MEMORY) prev + 1 else if (gameRunning) 0 else prev

    /** the chooser's one line for [kills] in a row, null = none; [driverRow] = the Menu has the Graphics driver button (pure) */
    fun noticeWords(kills: Int, driverRow: Boolean): String? = when {
        kills < NOTICE_AT -> null
        driverRow -> "Low memory closed the game $kills times: try Menu > Graphics driver"
        else -> "Low memory closed the game $kills times in a row"
    }

    fun dismiss() { pending = null }

    // ---------------------------------------------------------------- our own exit (issue #355)
    /**
     * DS FOREVER CLOSING ITSELF (issue #355, 2026-11-15: "Automatic crash report: DS Forever was stopped by a signal."; its log: the
     * launcher went to the background, 7 s later the game "was killed (signal 9 ...)", then the app's own process ended 1.5 s later):
     * when the launcher's window closes for good, MainActivity ends the game and then its own process with Process.killProcess (the
     * 2026-10-30 CocoonShell fix: no idle process left behind). Android records that as REASON_SIGNALED, status 9 - the same as a kill
     * from outside - so the next start asked "Your last session ended unexpectedly". The kill now leaves this mark first (written at
     * once: the process ends a moment later), and a signal 9 that comes right after it is our own clean exit, never a crash.
     */
    fun ownExit(ctx: Context, now: Long = System.currentTimeMillis()) {
        runCatching {
            ctx.applicationContext.getSharedPreferences("dsf_last_run", Context.MODE_PRIVATE).edit().putLong(KEY_OWN_EXIT, now).commit()
        }
    }

    /** a signal 9 recorded within [OWN_EXIT_MS] after our own exit's mark ([ownAt]; 0 = none) is that exit (pure: the tests) */
    fun ownKill(reason: Int, status: Int, exitAt: Long, ownAt: Long): Boolean =
        reason == ApplicationExitInfo.REASON_SIGNALED && status == 9 && ownAt > 0L && exitAt >= ownAt - 1_000L && exitAt - ownAt <= OWN_EXIT_MS

    const val KEY_OWN_EXIT = "ownExitAt"
    /** MainActivity's kill comes 1.5 s after the window closes; Android's record of it, within a moment */
    const val OWN_EXIT_MS = 15_000L

    /** the reasons that are a crash, in words (null = not one) */
    fun badReason(reason: Int): String? = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "DS Forever crashed"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "DS Forever crashed (native code)"
        ApplicationExitInfo.REASON_ANR -> "DS Forever stopped responding"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Android closed DS Forever because the device ran low on memory"
        ApplicationExitInfo.REASON_SIGNALED -> "DS Forever was stopped by a signal"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "DS Forever failed to start"
        else -> null
    }

    /** below this a process holds next to nothing (an empty cached process: #106 pss 13 MB, #111 pss 0 / 11 MB) */
    const val TINY_PSS_KB = 50L * 1024
    /** ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED: Android's "in the background, kept only in case it is wanted" */
    const val IMPORTANCE_CACHED = 400

    /**
     * IS THIS EXIT WORTH A REPORT? (issue triage 2026-11-11, cluster "not a bug": #111, #106 and others were "Automatic crash report:
     * Android closed DS Forever because the device ran low on memory" from a CACHED process (importance 400, pss 0-13 MB) with no game
     * running: Android tidying the background, which every app gets and no report can fix.) A low-memory kill is offered only when it
     * hit DS Forever in front (importance below cached) or holding real memory while the game ran; a cached AND tiny process is skipped
     * even under a "game running" mark (#106's mark was 2638 min old: a stale one). Every other bad reason is always offered.
     * [pssKb] = ApplicationExitInfo.pss (KB); [gameRunning] = the "running" mark was still set.
     */
    fun offer(reason: Int, importance: Int, pssKb: Long, gameRunning: Boolean): Boolean {
        if (badReason(reason) == null) return false
        if (reason != ApplicationExitInfo.REASON_LOW_MEMORY) return true
        val cached = importance >= IMPORTANCE_CACHED
        val tiny = pssKb < TINY_PSS_KB
        if (cached && tiny) return false
        if (!gameRunning && (cached || tiny)) return false
        return true
    }

    /** the question's words from the witnesses ([exit] = Android's reason in words, null = a normal end; [wasRunning] = the mark) */
    fun words(exit: String?, wasRunning: Boolean, inWorld: Boolean, ranMs: Long): String? {
        if (exit == null && !wasRunning) return null
        val game = if (wasRunning) "The game was running" + (if (inWorld) " (in the world" else " (still loading") +
            ", ${GameLife.minutes(ranMs)} in)" else ""
        return when {
            exit != null && wasRunning -> "$exit. $game."
            exit != null -> "$exit."
            else -> null          // the mark alone: a force stop by the player looks the same (no Android crash record): no question
        }
    }

    private fun check(ctx: Context) {
        val p = prefs ?: return
        val runningAt = p.getLong("running", 0L)
        val world = p.getBoolean("world", false)
        p.edit().remove("running").remove("world").apply()
        var exit: String? = null
        var exitAt = 0L
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val seen = p.getLong("exitSeen", 0L)
            val last = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 10)
                .filter { it.processName == ctx.packageName }.maxByOrNull { it.timestamp }
            val ownAt = p.getLong(KEY_OWN_EXIT, 0L)
            if (last != null && last.timestamp > seen) {
                p.edit().putLong("exitSeen", last.timestamp).apply()
                exitAt = last.timestamp
                val ours = ownKill(last.reason, last.status, last.timestamp, ownAt)
                val worth = !ours && offer(last.reason, last.importance, last.pss, runningAt > 0L)
                exit = if (worth) badReason(last.reason) else null
                // fix/duo-city-memory: the low-memory kills in a row (the chooser's notice)
                val n = nextLowKills(p.getInt(KEY_LOW_KILLS, 0), last.reason, runningAt > 0L && !ours)
                p.edit().putInt(KEY_LOW_KILLS, n).apply()
                android.util.Log.i("WCLASTRUN", "last exit: reason ${last.reason} (${last.description ?: "-"}), status ${last.status}, " +
                    "importance ${last.importance}, pss ${last.pss / 1024} MB; game running $runningAt" +
                    (if (ours) "; no report (DS Forever closed itself)" else if (worth) "" else "; no report (a background clean-up)"))
                // issue 56 (12-16): the exit's description (lmkd's words) into the report's own log too, not only logcat
                runCatching { DiagLog.event("last exit", exitNote(last.reason, last.description, last.importance, last.pss)) }
            }
            if (ownAt > 0L) p.edit().remove(KEY_OWN_EXIT).apply()
        }
        lowKills = p.getInt(KEY_LOW_KILLS, 0)
        pending = words(exit, runningAt > 0L, world, ranMs(runningAt, exitAt, System.currentTimeMillis()))
        pending?.let { DiagLog.event("last run", it) }
    }

    /**
     * HOW LONG THE GAME HAD RUN WHEN THE LAST RUN ENDED (verification of the low-memory cluster triage, 2026-11-14; the user, 2026-11-13:
     * "yes on the triage things"): to Android's exit record when it is the game's ([exitAt] at or after [runningAt]), else to [now]; 0 = no
     * game mark. It was always to now, the next start: #258's "385 min in" was about 17 min (DS Forever opened again 6 h after the kill),
     * #273's "284 min" about 219, #238's "37 min" under 1. Pure (the tests).
     */
    fun ranMs(runningAt: Long, exitAt: Long, now: Long): Long = when {
        runningAt <= 0L -> 0L
        exitAt >= runningAt -> exitAt - runningAt
        else -> (now - runningAt).coerceAtLeast(0L)
    }

    /** "Android's exit record: reason 3: lmk ...; importance 125, pss 900 MB" (pure; issue 56, 12-16): the report's own formatter
     *  ([StartupDiag.exitLine]) after the reason, "-" for no description */
    fun exitNote(reason: Int, description: String?, importance: Int, pssKb: Long): String =
        "Android's exit record: reason $reason: " + StartupDiag.exitLine(description, importance, pssKb, dash = true)

    const val TITLE = "Your last session ended unexpectedly"
    fun text(why: String) = "$why Send a report so we can find out why? It includes the device details and recent logs (no logins or chat)."
}

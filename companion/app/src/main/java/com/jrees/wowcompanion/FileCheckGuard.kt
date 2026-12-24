package com.jrees.wowcompanion

import android.content.Context
import android.content.SharedPreferences
import android.os.Build

/**
 * THE WORKAROUND FOR ANDROID'S FILE HANDLE CHECK (issue 753: the game died a few seconds after it read the saved login, at every start, on
 * bionic's fdsan: "attempted to close file descriptor ..."; the owner's pick, 2026-12-23: "Only after it crashes (Recommended)": "The
 * workaround turns itself on only on a device where the game crashed this way twice in a row before reaching the world. Everyone else is
 * untouched."). It HIDES the fault, it does not repair it: the handle is still closed wrongly, Android only no longer ends the game for it.
 *
 *  - [NEED] game ends in a row that carry the check's fatal line, before the world, not closed by DS Forever ([GameLife.earlyCrash]): the
 *    next game starts carry [ENV] = "1", and the preloaded gamenative_dns_v4mapped.c turns the check off in each of the game's processes.
 *    DS Forever's own process keeps it. Any other end between, or the world reached, starts the count again.
 *  - Once on it STAYS on (reaching the world is what it is for; off again, the game would crash twice every time), over DS Forever's
 *    restarts and updates, until Android's build changes ([Build.FINGERPRINT]): a repaired system is tried clean.
 *  - Off = [launchEnv] is null and nothing is added to the game's start.
 * The report's first section says which ([reportLine]); the start screen says nothing.
 */
object FileCheckGuard {
    /** read by app/src/main/cpp/gamenative_dns_v4mapped.c's constructor; only "1" counts */
    const val ENV = "DSF_FDSAN_OFF"
    const val NEED = 2
    const val PREFS = "dsf_file_check"

    /** what is kept: the system [build] it is about, the crashes in a [row], [onSince] (epoch ms, 0 = off), the last counted fatal [line]
     *  (one line is one crash) and the crashes of this kind in games that ran WITH the workaround ([still]) */
    data class State(val build: String = "", val row: Int = 0, val onSince: Long = 0L, val line: String = "", val still: Int = 0) {
        val on: Boolean get() = onSince > 0L
    }

    // ---------------------------------------------------------------- the rule (pure)

    /** another system build: nothing of the old one counts */
    fun onBuild(s: State, build: String): State = if (s.build == build) s else State(build)

    /** a game ended: [line] = the check's fatal line when it crashed on the check before the world and DS Forever did not close it, null =
     *  any other end; [with] = that game ran with the workaround */
    fun ended(s: State, line: String?, with: Boolean, now: Long): State {
        val mine = line != null && line != s.line
        if (s.on) return if (mine && with) s.copy(still = s.still + 1, line = line!!) else s
        if (!mine) return s.copy(row = 0)
        val n = s.row + 1
        return s.copy(row = n, line = line!!, onSince = if (n >= NEED) now else 0L)
    }

    /** the game reached the world: the crashes before it are not "in a row" with later ones; a workaround that is on stays on */
    fun world(s: State): State = if (s.on) s else s.copy(row = 0)

    /** the report's line (pure); [with] = the last game started in this run of DS Forever had it, null = none started */
    fun words(s: State, with: Boolean?, stamp: (Long) -> String): String = "Android's file handle check in the game: " +
        (if (s.on) "OFF (workaround) since ${stamp(s.onSince)}, because the game crashed on it $NEED times in a row before the world on this " +
            "system build; crashes on it since, with the workaround: ${s.still}"
        else "on, as Android sets it (no workaround; crashes on it in a row before the world: ${s.row} of $NEED)") +
        "; the last game started ${when (with) { null -> "(none in this run)"; true -> "with the workaround"; else -> "without it" }}"

    // ---------------------------------------------------------------- kept (GameLife, the launcher and the report call these)

    private var prefs: SharedPreferences? = null
    private var state = State()
    private var ranWith: Boolean? = null
    internal var fingerprint: () -> String = { Build.FINGERPRINT ?: "unknown" }

    @Synchronized fun init(ctx: Context) {
        if (prefs == null) {
            val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            state = State(p.getString("build", "") ?: "", p.getInt("row", 0), p.getLong("onSince", 0L), p.getString("line", "") ?: "", p.getInt("still", 0))
            prefs = p
        }
        val was = state
        set(onBuild(was, fingerprint()))
        if (was.on && !state.on) DiagLog.event("game", "file handle check: a new system build, the workaround is off again")
    }

    private fun set(s: State) {
        if (s == state) return
        state = s
        prefs?.edit()?.putString("build", s.build)?.putInt("row", s.row)?.putLong("onSince", s.onSince)?.putString("line", s.line)
            ?.putInt("still", s.still)?.apply()
    }

    /** the launcher's game start (BionicProgramLauncherComponent): [ENV]'s value, null = add nothing */
    @JvmStatic @Synchronized fun launchEnv(ctx: Context): String? {
        ranWith = false
        init(ctx)
        if (!state.on) return null
        ranWith = true
        DiagLog.event("game", "file handle check: off for this start (workaround)")
        return "1"
    }

    /** GameLife.ended: [line] as in the pure [ended] */
    @Synchronized fun gameEnded(line: String?, now: Long = System.currentTimeMillis()) {
        val was = state
        set(ended(was, line, ranWith == true, now))
        if (state.on && !was.on) DiagLog.event("game", "file handle check: $NEED crashes in a row before the world; off from the next game start (workaround)")
    }

    /** GameLife.inWorld */
    @Synchronized fun gameInWorld() = set(world(state))

    @Synchronized fun reportLine(ctx: Context, stamp: (Long) -> String): String { init(ctx); return words(state, ranWith, stamp) }
}

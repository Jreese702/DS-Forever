package com.jrees.wowcompanion

/**
 * SLEEP: WHAT DS FOREVER DOES WHILE THE THOR'S LID IS CLOSED (the user's ruling, 2026-12-05; default STANDARD). Settings > Performance
 * > Sleep picks a level:
 *
 * | Level    | Lid closes | Rested area (IsResting)       | Elsewhere                 |
 * | Off      | nothing    | -                             | -                         |
 * | Gentle   | cool down  | clean logout after 5 min      | safe close after 30 min   |
 * | Standard | cool down  | clean logout after 1 min      | safe close after 10 min   |
 * | Strict   | cool down  | clean logout at once          | safe close after 2 min    |
 * | Custom   | cool down  | the player's minutes          | the player's minutes      |
 *
 *  - LID CLOSED = the screens off (ACTION_SCREEN_OFF; the Thor's lid turns both panels off). Lid opened (ACTION_SCREEN_ON): every
 *    pending timer is called off at once and the game gets its full speed back.
 *  - COOL DOWN at once: the bottom screen stops drawing (its park, the launcher's own) and the game's window gives up Wine's foreground,
 *    so the game runs at its OWN background frame cap (no CVar is written); the lid open gives it back.
 *  - NEVER IN A FIGHT: a timer that runs out in a fight waits until the add-on says the fight is over, then acts.
 *  - HEAT GUARD (every level but Off): with the lid closed and the hottest sensor past [HEAT_C], close as soon as out of a fight,
 *    whatever the timer says.
 *  - Before it acts, the companion's reader is woken ([Act.Wake]: a parked bottom screen stops reading the game's documents), so the
 *    fight and the rested flag it acts on are the game's state NOW, not the state at the lid's close.
 *
 * Pure (no android.*): the timers and the state machine; [LidSleepRun] is the Android side (the screen broadcasts, the ticks, the alarm,
 * the hooks into the game). Every time is SystemClock.elapsedRealtime (it counts deep sleep).
 */
object LidSleep {
    const val TAG = "WCSLEEP"

    enum class Level(val label: String) { OFF("Off"), GENTLE("Gentle"), STANDARD("Standard"), STRICT("Strict"), CUSTOM("Custom") }

    /** the user's default (2026-12-05) */
    val DEFAULT = Level.STANDARD

    /** [restMs] the rested area's wait before the logout (0 = at once), [elseMs] elsewhere's wait before the safe close */
    data class Timers(val restMs: Long, val elseMs: Long)

    const val MIN = 60_000L
    /** Custom's steps (minutes): the rested area's (0 = at once) and elsewhere's */
    val REST_STEPS = listOf(0, 1, 2, 5, 10, 15, 30)
    val ELSE_STEPS = listOf(2, 5, 10, 15, 20, 30, 45, 60)
    const val CUSTOM_REST_DEFAULT = 1
    const val CUSTOM_ELSE_DEFAULT = 10

    /** the level's timers (Custom: the player's minutes, kept within the steps); null = Off (nothing happens) */
    fun timers(level: Level, customRestMin: Int = CUSTOM_REST_DEFAULT, customElseMin: Int = CUSTOM_ELSE_DEFAULT): Timers? = when (level) {
        Level.OFF -> null
        Level.GENTLE -> Timers(5 * MIN, 30 * MIN)
        Level.STANDARD -> Timers(1 * MIN, 10 * MIN)
        Level.STRICT -> Timers(0L, 2 * MIN)
        Level.CUSTOM -> Timers(snap(customRestMin, REST_STEPS) * MIN, snap(customElseMin, ELSE_STEPS) * MIN)
    }

    /** [v] as the nearest step of [steps] */
    fun snap(v: Int, steps: List<Int>): Int = steps.minByOrNull { kotlin.math.abs(it - v) } ?: v

    /** one step up or down from [v] within [steps] ([dir] -1 / +1) */
    fun step(v: Int, steps: List<Int>, dir: Int): Int {
        val i = steps.indexOf(snap(v, steps)).coerceAtLeast(0)
        return steps[(i + dir).coerceIn(0, steps.size - 1)]
    }

    /** a saved level's name as a level (nothing saved or unknown = the default) */
    fun fromSaved(name: String?): Level = Level.values().firstOrNull { it.name == name } ?: DEFAULT

    /** the heat guard's line: the hottest sensor past this (°C) with the lid closed */
    const val HEAT_C = 90.0
    /** how long a woken reader may take to prove the game live (a heartbeat is 15 s) before Sleep acts on what it has */
    const val WAKE_WAIT_MS = 30_000L
    /** the runner's tick while the lid is closed */
    const val TICK_MS = 5_000L

    /** why Sleep acted: the rested area's logout, elsewhere's timer, the heat guard */
    enum class Why { REST, TIME, HEAT }

    /** what the runner must do now */
    sealed class Act {
        object None : Act()
        /** the lid closed: cool the game down (its window gives up the foreground) */
        object Cool : Act()
        /** the lid opened: full speed back (the foreground back to the game); [cancelCount] = a safe close was under way: call it off */
        data class Restore(val cancelCount: Boolean) : Act()
        /** a timer ran out (or the heat guard): wake the companion's reader so the next ticks see the game's state now */
        object Wake : Act()
        /** the game's own Log Out (the rested area): [why] REST */
        data class Logout(val why: Why) : Act()
        /** the safe close (the game's own Exit Game, the old close when it cannot) */
        data class Close(val why: Why) : Act()
    }

    /** the game as the runner reads it at a tick */
    data class Look(
        /** the game screen is up (a local game) */
        val gameUp: Boolean,
        /** the character is in the world (past the character screen, no logout under way) */
        val inWorld: Boolean,
        /** the add-on's IsResting() (CharacterBars' xp.resting) */
        val resting: Boolean,
        /** the add-on's fight state */
        val fight: Boolean,
        /** a document the game wrote moments ago came (GameInput.live): what this look says is the game's state now */
        val live: Boolean,
        /** the hottest sensor (°C); null = none could be read */
        val tempC: Double? = null,
    )

    enum class Phase { OPEN, CLOSED, ACTING, LOGGED_OUT, DONE }

    /**
     * THE STATE MACHINE (main thread only). [lidClosed] / [lidOpened] at the screen broadcasts, [tick] every [TICK_MS] while the lid is
     * closed (and at the alarm), [acted] when an act finished. Each returns the one act the runner must do; [log] gets a line per change.
     */
    class Machine(private val log: (String) -> Unit = {}) {
        var phase = Phase.OPEN
            private set
        var closedAt = 0L
            private set
        var timers: Timers? = null
            private set
        /** the reader was woken this close ([woke]) at [wokeAt] */
        var woke = false
            private set
        var wokeAt = 0L
            private set
        /** the act under way or done ([Phase.ACTING] / [Phase.LOGGED_OUT] / [Phase.DONE]) and why */
        var why: Why? = null
            private set
        /** the act under way is the safe close (a lid open calls its countdown off) */
        var closing = false
            private set
        /** the hottest reading that set the heat guard off (for the note) */
        var heatC: Double? = null
            private set
        private var fightSaid = false

        /** the lid closed at [now] with [t] (null = Off: nothing); the game up or not */
        fun lidClosed(now: Long, t: Timers?, gameUp: Boolean): Act {
            if (t == null) { log("lid closed: Sleep is Off, nothing done"); return Act.None }
            if (!gameUp) { log("lid closed: no game running, nothing to do"); return Act.None }
            if (phase != Phase.OPEN) { log("lid closed again (${phase.name.lowercase()}): kept as it is"); return Act.None }
            phase = Phase.CLOSED; closedAt = now; timers = t; woke = false; wokeAt = 0L; why = null; closing = false; heatC = null; fightSaid = false
            log("lid closed: cool down; rested area: logout ${mins(t.restMs)}, elsewhere: safe close ${mins(t.elseMs)}")
            return Act.Cool
        }

        /** the lid opened: every pending timer called off, full speed back */
        fun lidOpened(now: Long): Act {
            val was = phase
            if (was == Phase.OPEN) return Act.None
            val cancel = was == Phase.ACTING && closing
            phase = Phase.OPEN; woke = false; wokeAt = 0L; fightSaid = false
            log("lid opened after ${(now - closedAt) / 1000} s (${was.name.lowercase()}): timers off, full speed back" +
                if (cancel) "; the safe close under way is called off" else "")
            return if (was == Phase.DONE) Act.None else Act.Restore(cancel)
        }

        /** the timer that applies to [l] now (the rested area's only while in the world and resting) */
        fun dueAt(l: Look): Long? {
            val t = timers ?: return null
            return closedAt + if (l.inWorld && l.resting) t.restMs else t.elseMs
        }

        fun tick(now: Long, l: Look): Act {
            when (phase) {
                Phase.OPEN, Phase.ACTING, Phase.DONE -> return Act.None
                Phase.LOGGED_OUT -> {
                    // logged out in the rested area: only the heat guard is left (the game sits at its character screen)
                    if (!l.gameUp) { phase = Phase.DONE; log("the game closed while logged out"); return Act.None }
                    if (hot(l)) { heatC = l.tempC; why = Why.HEAT; closing = true; phase = Phase.ACTING
                        log("heat guard: ${f1(l.tempC)} C at the character screen: safe close"); return Act.Close(Why.HEAT) }
                    return Act.None
                }
                Phase.CLOSED -> Unit
            }
            if (!l.gameUp) { phase = Phase.DONE; why = null; log("the game closed by itself while the lid was closed"); return Act.None }
            val heat = hot(l)
            val due = dueAt(l) ?: return Act.None
            if (!heat && now < due) return Act.None
            // due: the reader woken first, then a look that is the game's state now (or the wait for it ran out)
            if (!woke) {
                woke = true; wokeAt = now
                log((if (heat) "heat guard: ${f1(l.tempC)} C" else "timer ran out after ${(now - closedAt) / 1000} s") +
                    ": waking the reader to read the game's state now")
                return Act.Wake
            }
            if (!l.live && now - wokeAt < WAKE_WAIT_MS) return Act.None
            if (l.fight) {
                if (!fightSaid) { fightSaid = true; log("in a fight: waiting until it is over") }
                return Act.None
            }
            // the look is current: the rested area's timer may differ from the one that woke the reader
            if (!heat && now < (dueAt(l) ?: due)) return Act.None
            val w = when { heat -> Why.HEAT; l.inWorld && l.resting -> Why.REST; else -> Why.TIME }
            why = w; phase = Phase.ACTING
            if (heat) heatC = l.tempC
            if (!l.live) log("the game never proved live after ${(now - wokeAt) / 1000} s: acting on what is known")
            return if (w == Why.REST) { closing = false; log("rested area: clean logout"); Act.Logout(w) }
                else { closing = true; log((if (heat) "heat guard" else "elsewhere") + ": safe close"); Act.Close(w) }
        }

        /** the act finished: [ok] = done as asked; a logout that failed falls back to the safe close (a clean close in the rested area
         *  still counts: the character leaves in the inn) */
        fun acted(ok: Boolean, detail: String = ""): Act {
            if (phase != Phase.ACTING) { log("act ended after the lid opened: ${if (ok) "done" else "not done"} ($detail)"); return Act.None }
            if (!closing) {
                if (ok) { phase = Phase.LOGGED_OUT; log("logged out in the rested area ($detail)"); return Act.None }
                closing = true; log("the logout did not happen ($detail): safe close instead")
                return Act.Close(why ?: Why.REST)
            }
            phase = Phase.DONE
            log("safe close ${if (ok) "done" else "ended"} ($detail)")
            return Act.None
        }

        private fun hot(l: Look): Boolean = l.tempC != null && l.tempC > HEAT_C
    }

    /** the bottom screen's note after Sleep closed / logged out the game ([why], [closedMs] how long the lid had been closed) */
    fun note(why: Why, loggedOut: Boolean, closedMs: Long, heatC: Double?): String = when {
        why == Why.HEAT -> "Closed: the Thor reached ${heatC?.let { kotlin.math.round(it).toInt() } ?: HEAT_C.toInt()} C"
        why == Why.REST && loggedOut -> "Logged out in a rested area"
        why == Why.REST -> "Closed in a rested area"
        else -> "Closed to cool down after ${(closedMs / MIN).coerceAtLeast(1)} min"
    }

    fun mins(ms: Long): String = if (ms <= 0L) "at once" else "after ${ms / MIN} min"
    private fun f1(v: Double?): String = if (v == null) "-" else String.format(java.util.Locale.ROOT, "%.1f", v)
}

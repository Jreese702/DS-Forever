package com.jrees.wowcompanion

/**
 * EXIT GAME CLOSES DS FOREVER AT ONCE (feat/exit-now; the user, 2026-11-24: "I want our built in close game button to completly close
 * the app immidiatly"; then the pick "Pause wheel power button": its Close after its one "Close DS Forever?" runs this too, in a fight
 * as well). The waiting screen's Menu > Exit game used to run the game's own Exit Game first (its 20 s countdown, the safe
 * close up to ~65 s) and then only ended the game's environment: DS Forever stayed open on its launcher screen. Now the whole app goes,
 * Local or Streaming, in under 2 s:
 *  1. [Steps.mark]: "Exit game from the menu" (or the power button's [POWER_CLOSER]) as the game's closer (GameLife: the next report never calls it a crash), our own exit's
 *     mark for the next start (LastRun: Android's signal-9 record of it is no "ended unexpectedly"), the indoor maps' kill marker gone
 *     (not a failed bake), a written login.txt deleted, Swap screens' start count taken back;
 *  2. [Steps.flush]: DS Forever's pending writes on disk (every SharedPreferences apply(), the background logs), at most [FLUSH_MS].
 *     SvKeep's copy of our add-on's settings is written as each word arrives: nothing of it waits;
 *  3. [Steps.endStream] while a stream runs: "end_session" to Desktop (it closes the PC's WoW and puts the PC back on its own), the
 *     stream and the bridge stopped; no wait for Desktop's word beyond [STREAM_MS];
 *  4. [Steps.killGame]: every Wine process (the game, wineserver) killed, then the environment's own teardown - no Exit Game, no wait;
 *  5. [Steps.stopServices]: the game-running and indoor-maps foreground services, our notifications;
 *  6. [Steps.finishUi]: DS Forever on both screens closed and every task of ours finished and out of recents; once they are gone (at
 *     most [UI_MS], then [SETTLE_MS] for their stops' own writes) [Steps.endProcess] ends the process: the next start is a cold one.
 * [Steps.watchdog] ends the process [HARD_MS] after the press whatever a step does (a wedged main thread).
 *
 * NOT SAVED by an exit this fast: the game writes its own settings (Config.wtf, bindings, its chat / UI layout) and every OTHER add-on's
 * SavedVariables only on its own clean exit, so what changed in them this session can be lost. DS Forever's own add-on settings are
 * SvKeep's (written back before the next start), and the quest watch list comes back by itself (QuestWatchKeep: no "bye" was seen).
 *
 * THE GAME'S OWN SAVE FIRST (issue 644, the owner's ruling 2026-12-01, "Both": Polestar's guide progress - the steps marked done - was
 * lost at every such exit): out of a fight, Local, [SaveFirst] runs BEFORE the [Sequence]: the game's own Exit Game (the existing
 * [CleanExit] route, LauncherHooks.cleanExit: one tap on Spells' secure "gamemenu" row, no key, never the game's "Exit now") so the game
 * writes every add-on's SavedVariables as it exits - at once in a rested area, else after its own 20 s count. The exit then goes on as
 * above once the game went by itself, or at once when the route says no (a fight, the login screen, no Exit cell: today's exit), or on
 * "Close now" (a second Exit game press, the power prompt's Close now), or after [SAVE_MS] whatever the game does: Exit never hangs.
 * Streaming keeps its own clean close (Desktop's end_session closes the PC's WoW cleanly). The player CANCELLING the game's countdown
 * (its Cancel, a move, a fight: LOGOUT_CANCEL, Radial's "gamemenu" ended = cancelled) calls the exit off - the owner's pick 2026-12-01,
 * "Cancel the exit": "Cancelling the countdown means you changed your mind: stay in the game" ([Saved.CANCELLED]: no exit step runs,
 * the power prompt and the wheel go, the next press starts afresh).
 *
 * Pure: the steps are passed in (the launcher's ExitNowHost; the tests' fakes). [Sequence.run] and [SaveFirst.run] block: never on
 * the main thread.
 */
object ExitNow {
    /** the Menu's press ([LauncherHooks.exitNow]'s why) */
    const val MENU = "menu"
    /** the pause wheel's power button, its "Close DS Forever?" answered Close (the user's pick 2026-11-24: "Keep the confirm, allow in
     *  fights"): the same exit */
    const val POWER = "power"
    /** the game's closer (GameLife.closer): ours, not Android's */
    const val CLOSER = "Exit game from the menu"
    const val POWER_CLOSER = "Close DS Forever from the pause menu"
    /** the closer for who asked ([MENU], [POWER]) */
    fun closer(why: String): String = if (why == POWER) POWER_CLOSER else CLOSER
    /** DS Forever's pending writes, at most */
    const val FLUSH_MS = 300L
    /** the stream's end: the send to Desktop, at most */
    const val STREAM_MS = 400L
    /** the game's kill: the environment's teardown on the main thread, waited for at most */
    const val KILL_MS = 400L
    /** a step that runs on the main thread (the services, the screens), waited for at most */
    const val MAIN_MS = 150L
    /** the activities' going, waited for at most */
    const val UI_MS = 400L
    /** after the last activity went: its stop's own writes */
    const val SETTLE_MS = 100L
    const val POLL_MS = 25L
    /** the process ends this long after the press, whatever */
    const val HARD_MS = 1_800L

    /** an exit runs (a second press does nothing; the indoor maps start nothing meanwhile) */
    @Volatile var underWay = false
        private set

    /** tests: a new process */
    internal fun reset() { synchronized(this) { underWay = false; pressed = false; saving = false; skip = false; cancels = 0 } }

    // ---------------------------------------------------------------- issue 644: the game's own save first

    /** the game's own Exit Game, waited for at most (its count outside a rested area is 20 s): then today's exit whatever it does */
    const val SAVE_MS = 30_000L
    /** the clean exit's route said nothing this long after it was asked (the bottom screen's thread busy, no host): today's exit */
    const val ROUTE_MS = 3_000L
    const val SAVE_POLL_MS = 200L
    /** the power prompt's line while the game saves, and its button that skips the wait */
    const val SAVING_LINE = "Saving your game first"
    const val CLOSE_NOW = "Close now"

    /** a press runs (the save, then the exit): a second press is never a second exit */
    private var pressed = false
    /** the game's own save is being waited for ([SaveFirst]): the power prompt offers Close now, the indoor maps start nothing */
    @Volatile var saving = false
        private set
    @Volatile private var skip = false
    /** issue 644: how many exits the player called off by cancelling the game's countdown (the power prompt goes when it changes) */
    @Volatile var cancels = 0
        private set

    /**
     * A press of Exit game (the Menu) or of the power prompt's Close: true = this press runs the exit; false = one already runs - and
     * while the game's save is waited for, this press is CLOSE NOW (the owner's ruling's "Close now to skip").
     */
    fun press(): Boolean = synchronized(this) {
        if (pressed) { if (saving) skip = true; false } else { pressed = true; true }
    }

    /** the power prompt's Close now: the save's wait ends, the exit goes on at once; false = no save is being waited for */
    fun closeNow(): Boolean = synchronized(this) { if (saving) { skip = true; true } else false }

    class SaveSteps(
        /** a stream runs: its own clean close (end_session), no save step here */
        val streaming: () -> Boolean,
        /** the local game runs */
        val gameUp: () -> Boolean,
        /** LauncherHooks.cleanExit (null = no companion host: today's exit) */
        val cleanExit: () -> ((String, (Boolean) -> Unit) -> Unit)?,
        /** the clean exit's route has said its first line (LauncherHooks.lastCleanExit): the host ran it */
        val routed: () -> Boolean,
        /** forget the last route line before asking (so [routed] reads this ask's), and the last call-off */
        val clearRoute: () -> Unit,
        /** issue 644: the player cancelled the game's countdown (LauncherHooks.cleanExitCancelled): the exit is called off */
        val cancelled: () -> Boolean = { false },
        val log: (String) -> Unit,
        val clock: () -> Long = System::currentTimeMillis,
        val sleep: (Long) -> Unit = { Thread.sleep(it) },
    )

    /** how the save step ended (the log's word, the tests') */
    enum class Saved { STREAMING, NO_GAME, NO_ROUTE, SAVED, REFUSED, CLOSE_NOW, NO_ANSWER, TIMED_OUT, CANCELLED }

    /**
     * issue 644 (the owner's pick 2026-12-01, "Cancel the exit": "Cancelling the countdown means you changed your mind: stay in the
     * game"): the exit is called off - the next press starts afresh, the power prompt goes ([cancels] changed). No exit step ran.
     */
    private fun calledOff() = synchronized(this) { pressed = false; skip = false; saving = false; cancels++ }

    class SaveFirst(private val s: SaveSteps) {
        /** blocks until the game went by itself, the route said no, Close now, or a bound ran out; never throws */
        fun run(why: String): Saved {
            if (runCatching { s.streaming() }.getOrDefault(false)) return Saved.STREAMING
            if (!runCatching { s.gameUp() }.getOrDefault(false)) return Saved.NO_GAME
            val ce = runCatching { s.cleanExit() }.getOrNull()
            if (ce == null) { s.log("exit save: no clean exit route (no companion): the exit at once"); return Saved.NO_ROUTE }
            val answer = java.util.concurrent.atomic.AtomicReference<Boolean?>(null)
            synchronized(ExitNow) { skip = false; saving = true }
            try {
                runCatching { s.clearRoute() }
                val t0 = s.clock()
                s.log("exit save: the game's own Exit Game first, out of a fight (its save written as it exits; at most ${SAVE_MS / 1000} s)")
                try { ce(why) { force -> answer.compareAndSet(null, force) } }
                catch (t: Throwable) { s.log("exit save: the clean exit failed (${t.javaClass.simpleName}): the exit at once"); return Saved.NO_ROUTE }
                while (true) {
                    val el = s.clock() - t0
                    val a = answer.get()
                    val out = when {
                        a == false -> Saved.SAVED
                        // (the call-off is set before the host's done: read it with the answer)
                        runCatching { s.cancelled() }.getOrDefault(false) -> Saved.CANCELLED
                        a == true -> Saved.REFUSED
                        !runCatching { s.gameUp() }.getOrDefault(true) -> Saved.SAVED
                        skip -> Saved.CLOSE_NOW
                        el >= ROUTE_MS && !runCatching { s.routed() }.getOrDefault(false) -> Saved.NO_ANSWER
                        el >= SAVE_MS -> Saved.TIMED_OUT
                        else -> null
                    }
                    if (out != null) {
                        s.log("exit save: " + when (out) {
                            Saved.SAVED -> "the game exited by itself, its save written"
                            Saved.REFUSED -> "no Exit Game now (a fight, the login screen, no Exit cell, or the game did not go): the exit at once"
                            Saved.CLOSE_NOW -> "Close now: the exit at once"
                            Saved.CANCELLED -> "the player cancelled the game's countdown: the exit is called off, the game stays"
                            Saved.NO_ANSWER -> "the clean exit never answered within ${ROUTE_MS} ms: the exit at once"
                            else -> "the game still up after ${SAVE_MS / 1000} s: the exit at once"
                        } + " (${el} ms)")
                        if (out == Saved.CANCELLED) calledOff()
                        return out
                    }
                    s.sleep(SAVE_POLL_MS)
                }
            } finally {
                synchronized(ExitNow) { saving = false; skip = false }
            }
        }
    }

    private fun claim(): Boolean = synchronized(this) { if (underWay) false else { underWay = true; true } }

    class Steps(
        val watchdog: (ms: Long) -> Unit,
        val mark: () -> Unit,
        val flush: (boundMs: Long) -> Unit,
        val streaming: () -> Boolean,
        val endStream: (boundMs: Long) -> Unit,
        val killGame: (boundMs: Long) -> Unit,
        val stopServices: () -> Unit,
        val finishUi: () -> Unit,
        val uiGone: () -> Boolean,
        val endProcess: () -> Unit,
        val log: (String) -> Unit,
        val clock: () -> Long = System::currentTimeMillis,
        val sleep: (Long) -> Unit = { Thread.sleep(it) },
    )

    class Sequence(private val s: Steps) {
        fun run() {
            if (!claim()) { s.log("exit now: already under way"); return }
            val t0 = s.clock()
            fun step(name: String, f: () -> Unit) {
                try { f() } catch (t: Throwable) { s.log("exit now: $name failed (${t.javaClass.simpleName}: ${t.message}); going on") }
            }
            step("watchdog") { s.watchdog(HARD_MS) }
            s.log("exit now: DS Forever closes at once (no Exit Game, no countdown)")
            step("mark") { s.mark() }
            step("flush") { s.flush(FLUSH_MS) }
            val streaming = try { s.streaming() } catch (_: Throwable) { false }
            if (streaming) step("stream") { s.endStream(STREAM_MS) }
            step("game") { s.killGame(KILL_MS) }
            step("services") { s.stopServices() }
            step("ui") { s.finishUi() }
            val until = s.clock() + UI_MS
            var gone = false
            while (true) {
                gone = try { s.uiGone() } catch (_: Throwable) { false }
                if (gone || s.clock() >= until) break
                s.sleep(POLL_MS)
            }
            s.sleep(SETTLE_MS)
            s.log("exit now: ${if (gone) "every screen gone" else "screens still closing after ${UI_MS} ms"} (${s.clock() - t0} ms): the process ends")
            step("end") { s.endProcess() }
        }
    }
}

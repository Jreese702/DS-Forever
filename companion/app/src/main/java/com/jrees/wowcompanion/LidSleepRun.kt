package com.jrees.wowcompanion

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log

/**
 * SLEEP'S ANDROID SIDE ([LidSleep] holds the rules and the state machine). Process-wide, started once by the launcher's DS Forever
 * (DsForeverScreen.start); everything on the main thread.
 *
 *  - THE LID: ACTION_SCREEN_OFF / ACTION_SCREEN_ON (registered here at run time: no permission). The Thor's lid turns both panels off,
 *    which Android reports as the screen off (PowerManager.isInteractive false); every display's state is logged beside it, so a field
 *    log shows what the Thor reported. A power-button sleep is the same event and is treated the same.
 *  - THE TIMER while the screen is off: a main-thread tick every [LidSleep.TICK_MS] (the process is kept running by the game's own
 *    foreground service, GameSessionService), and as a backstop an AlarmManager.setAndAllowWhileIdle alarm at the next deadline (no
 *    permission needed: not an exact alarm). Deadlines are elapsedRealtime, so a deep sleep in between still counts: the first tick or
 *    alarm after it acts at once. DS Forever holds no wake lock (no new permission): if Android suspends the CPU in Doze, the action
 *    comes at the alarm, which Doze may defer (Android batches allow-while-idle alarms, up to about 9 minutes apart in deep Doze).
 *  - THE HOOKS: the companion's host sets [fight], [wake], [logout], [cancelCount]; the launcher sets LauncherHooks.gameFocus (Wine's
 *    foreground through the WinHandler) and LauncherHooks.forceCloseGame (the old close of the game, the app kept).
 *  - THE NOTE ([note]): what Sleep did, for the bottom screen's start page on wake (SetupFlow's "sleep" prompt with Play).
 *
 * Log tag [LidSleep.TAG] (WCSLEEP) for every step; DiagLog's event for the report.
 */
object LidSleepRun {
    const val ALARM = "app.dsforever.SLEEP_TICK"
    /** the clean exit's [why] for Sleep's safe close (CleanExit.cancelEndsExit: a lid open calls the countdown off) */
    const val WHY = "sleep"

    /** the add-on's fight state (the host's: Home's fight or the book's combat flag); null = no companion */
    @Volatile var fight: (() -> Boolean)? = null
    @Volatile private var lastFight = false
    /** the parked host's reader woken (the documents read again, taps allowed) */
    @Volatile var wake: ((why: String) -> Unit)? = null
    /** the game's own Log Out (Spells' secure gamemenu row); [done] (ok, detail) on the main thread */
    @Volatile var logout: ((done: (Boolean, String) -> Unit) -> Unit)? = null
    /** the game's own logout / quit countdown cancelled (the gamemenu row's Cancel cell) */
    @Volatile var cancelCount: (() -> Unit)? = null

    /** what Sleep did while the lid was closed, for the start page; null = nothing */
    @Volatile var note: String? = null
        private set
    /** the note came from a logout (the game still runs at its character screen) */
    @Volatile var noteLoggedOut = false
        private set
    /** the game is in the world again: a logout's note is old news (a close's note stays until OK / Play on the start page) */
    fun worldBack() { if (noteLoggedOut) dismissNote() }
    fun dismissNote() { if (note != null) { note = null; noteLoggedOut = false; runCatching { SetupBridge.poke() } } }

    private val main by lazy { Handler(Looper.getMainLooper()) }          // int/1587: lazy (a JVM test reading [note] never needs the looper)
    private var app: Context? = null
    private val machine = LidSleep.Machine { say(it) }
    private var lastTempLog = 0L

    fun start(ctx: Context) {
        if (app != null) return
        val c = ctx.applicationContext
        app = c
        Settings.init(c)
        val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(ALARM) }
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 33) c.registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED)
            else c.registerReceiver(receiver, f)
        }.onFailure { Log.w(LidSleep.TAG, "the screen broadcasts could not be registered: Sleep is off this run", it) }
        Log.i(LidSleep.TAG, "ready (level ${Settings.sleepLevel.label})")
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> main.post { lidClosed() }
                Intent.ACTION_SCREEN_ON -> main.post { lidOpened() }
                ALARM -> main.post { say("alarm"); tick() }
            }
        }
    }

    private fun now() = SystemClock.elapsedRealtime()

    private fun say(line: String) {
        Log.i(LidSleep.TAG, line)
        runCatching { DiagLog.event("sleep", line) }
    }

    /** every display's state, as the Thor reports it at the lid's change ("0 off, 2 off") */
    private fun displays(): String = runCatching {
        app?.getSystemService(DisplayManager::class.java)?.displays?.joinToString(", ") { d ->
            "${d.displayId} " + when (d.state) {
                android.view.Display.STATE_OFF -> "off"; android.view.Display.STATE_ON -> "on"; android.view.Display.STATE_DOZE -> "doze"
                android.view.Display.STATE_DOZE_SUSPEND -> "doze suspend"; else -> "state ${d.state}"
            }
        }
    }.getOrNull() ?: "-"

    /** a local game is up (Streaming plays on the PC: nothing of Sleep applies) */
    private fun localGame(): Boolean = LauncherHooks.gameUp() && PlayModes.current == PlayMode.LOCAL

    private fun look(): LidSleep.Look = LidSleep.Look(
        gameUp = localGame(),
        inWorld = GameLife.worldNow && !GameLife.awayNow,
        resting = CharacterBars.xp?.resting == true,
        fight = runCatching { fight?.invoke() }.getOrNull()?.also { lastFight = it } ?: lastFight,   // rel/1575-plus: no GameLife fight word here: the host's last answer
        live = GameInput.live(),
        tempC = LidHeat.hottest(),
    )

    private fun lidClosed() {
        val l = look()
        say("screen off (displays ${displays()}; temp ${l.tempC?.let { "%.1f".format(java.util.Locale.ROOT, it) } ?: "-"} C, " +
            "in the world ${l.inWorld}, resting ${l.resting}, fight ${l.fight})")
        when (machine.lidClosed(now(), Settings.sleepTimers(), l.gameUp)) {
            LidSleep.Act.Cool -> {
                dismissNote()
                say("cool down: the bottom screen parks with the launcher; " + focus(false))
                schedule()
            }
            else -> Unit
        }
    }

    private fun lidOpened() {
        say("screen on (displays ${displays()})")
        main.removeCallbacks(tickRun)
        cancelAlarm()
        when (val a = machine.lidOpened(now())) {
            is LidSleep.Act.Restore -> {
                if (a.cancelCount) runCatching { cancelCount?.invoke() }.onFailure { say("countdown cancel failed: ${it.message}") }
                if (localGame()) say("full speed: " + focus(true))
            }
            else -> Unit
        }
    }

    private val tickRun = Runnable { tick() }

    private fun tick() {
        main.removeCallbacks(tickRun)
        val p = machine.phase
        if (p == LidSleep.Phase.OPEN || p == LidSleep.Phase.DONE) { cancelAlarm(); return }
        val l = look()
        val t = now()
        if (t - lastTempLog >= 60_000L) { lastTempLog = t; say("lid closed ${(t - machine.closedAt) / 1000} s: temp ${l.tempC?.let { "%.1f".format(java.util.Locale.ROOT, it) } ?: "-"} C, " +
            "resting ${l.resting}, fight ${l.fight}, live ${l.live}") }
        act(machine.tick(t, l))
        schedule()
    }

    private fun schedule() {
        val p = machine.phase
        if (p == LidSleep.Phase.OPEN || p == LidSleep.Phase.DONE) { cancelAlarm(); return }
        main.postDelayed(tickRun, LidSleep.TICK_MS)
        // the alarm: the next deadline still ahead, else a minute from now (a fight to wait out, the heat guard)
        val t = now(); val tm = machine.timers
        val ahead = listOfNotNull(tm?.let { machine.closedAt + it.restMs }, tm?.let { machine.closedAt + it.elseMs }).filter { it > t }.minOrNull()
        setAlarm(ahead ?: (t + 60_000L))
    }

    private fun alarmIntent(c: Context): PendingIntent = PendingIntent.getBroadcast(c, 7, Intent(ALARM).setPackage(c.packageName),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun setAlarm(atElapsed: Long) {
        val c = app ?: return
        runCatching { c.getSystemService(AlarmManager::class.java)?.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, atElapsed, alarmIntent(c)) }
            .onFailure { Log.w(LidSleep.TAG, "alarm not set: ${it.message}") }
    }

    private fun cancelAlarm() {
        val c = app ?: return
        runCatching { c.getSystemService(AlarmManager::class.java)?.cancel(alarmIntent(c)) }
    }

    private fun act(a: LidSleep.Act) {
        when (a) {
            LidSleep.Act.Wake -> {
                val w = wake
                if (w == null) say("no companion to wake: acting on what is known") else runCatching { w("sleep: a timer ran out") }
                    .onFailure { say("wake failed: ${it.message}") }
                // the next look after a short moment (the reader's first documents)
                main.removeCallbacks(tickRun); main.postDelayed(tickRun, 1_000L)
            }
            is LidSleep.Act.Logout -> logoutNow()
            is LidSleep.Act.Close -> closeNow(a.why)
            else -> Unit
        }
    }

    private fun logoutNow() {
        say("logout: the game's foreground back first: " + focus(true))
        val lo = logout
        if (lo == null) { act(machine.acted(false, "no companion for the Log Out tap")); return }
        lo { ok, detail ->
            main.post {
                val next = machine.acted(ok, detail)
                if (ok && machine.phase == LidSleep.Phase.LOGGED_OUT) {
                    setNote(LidSleep.note(LidSleep.Why.REST, true, now() - machine.closedAt, null), loggedOut = true)
                    say("logged out: cool down again: " + focus(false))
                }
                act(next)
            }
        }
    }

    private fun closeNow(why: LidSleep.Why) {
        say("safe close (${why.name.lowercase()}): the game's foreground back first: " + focus(true))
        val closedMs = now() - machine.closedAt
        val heat = machine.heatC
        fun finish(ok: Boolean, detail: String, closed: Boolean) {
            if (closed) setNote(LidSleep.note(why, false, closedMs, heat), loggedOut = false)
            act(machine.acted(ok, detail))
        }
        val ce = LauncherHooks.cleanExit
        if (ce == null) {
            // no companion host: no clean route, the old close at once (CleanExit's Force)
            if (oldClose()) finish(true, "no companion: the old close", true) else finish(false, "no companion and no launcher close", false)
            return
        }
        LauncherHooks.cleanExitCancelled = false
        ce(WHY) { force ->
            main.post {
                when {
                    LauncherHooks.cleanExitCancelled -> finish(false, "the countdown was called off (the lid opened)", false)
                    machine.phase != LidSleep.Phase.ACTING -> finish(false, "the lid opened: no old close", false)
                    !force -> finish(true, "the game exited by itself, its state saved", true)
                    oldClose() -> finish(true, "the game did not exit by itself: the old close", true)
                    else -> finish(false, "the game did not exit and no launcher close is there", false)
                }
            }
        }
    }

    /** the launcher's old close of the game (the app stays on its start page); false = no launcher */
    private fun oldClose(): Boolean {
        val f = LauncherHooks.forceCloseGame ?: return false
        if (!localGame()) return true
        runCatching { f("Sleep (the lid was closed)") }.onFailure { say("old close failed: ${it.message}"); return false }
        return true
    }

    /** the game's window gives up (false) / takes back (true) Wine's foreground; the hook's own words for the log */
    private fun focus(on: Boolean): String =
        runCatching { LauncherHooks.gameFocus?.invoke(on) }.getOrElse { "focus failed: ${it.message}" } ?: "no focus hook (not the launcher)"

    private fun setNote(text: String, loggedOut: Boolean) {
        note = text; noteLoggedOut = loggedOut
        say("note for the wake: $text")
        runCatching { SetupBridge.poke() }
    }

    // ---- the tests' look into the machine
    internal val phaseNow: LidSleep.Phase get() = machine.phase
}

/**
 * rel/1575-plus (the user, 2026-12-05: "Go back to the last published version and add all of the major features"): the heat guard's
 * reading without the stutter lab - the hottest CPU / GPU / skin thermal zone in degrees C, the zones found once; null = none readable.
 */
internal object LidHeat {
    private var zones: List<String>? = null
    private fun read(p: String): String? = runCatching { java.io.File(p).readText() }.getOrNull()
    private fun pick(): List<String> {
        val want = Regex("cpu|gpu|skin|soc|batt|xo|quiet|ddr|apc", RegexOption.IGNORE_CASE)
        return java.io.File("/sys/class/thermal").listFiles().orEmpty().filter { it.name.startsWith("thermal_zone") }.mapNotNull { z ->
            val type = read("${z.path}/type")?.trim() ?: return@mapNotNull null
            if (!want.containsMatchIn(type)) return@mapNotNull null
            if (read("${z.path}/temp")?.trim()?.toLongOrNull() == null) null else "${z.path}/temp"
        }.take(16)
    }
    fun hottest(): Double? = runCatching {
        val zs = zones ?: pick().also { zones = it }
        zs.mapNotNull { p -> read(p)?.trim()?.toLongOrNull()?.let { if (it > 1000) it / 1000.0 else it.toDouble() } }.maxOrNull()
    }.getOrNull()
}

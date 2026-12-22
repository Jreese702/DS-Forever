package com.jrees.wowcompanion.stream

import com.jrees.wowcompanion.Glyphs
import com.jrees.wowcompanion.SetupFlow

/**
 * THE CURTAIN OVER THE STREAM (the user, 2026-10-28: "when it starts sometimes I see my desktop, and I don't want to see any of that,
 * just the game when it loads"). While Streaming starts, the top screen keeps the loading reveal and its centred box over the picture
 * until Desktop says WoW's window is open (its login screen or later); then the stream shows. An older Desktop that does not say the
 * screen: WoW running.
 *
 * The one exception (the user's ruling "Show its sign-in on the Thor"): while the PC's Battle.net is signed out, or Desktop's one retry
 * is spent and the sign-in needs the player, the curtain lifts so the player can sign in on the PC through the stream (the stream's
 * keyboard; DS Forever never sees, logs or stores what is typed), with one small gold line; then the curtain comes back until WoW is in.
 *
 * WoW can stop before character select and wait for the player (the user, 2026-10-30, its gameplay rules after an update: "I should see
 * wow on my game now"), so WoW in front and still at its login steps after [LOGIN_SHOW_MS] shows ([atLoginLong]).
 *
 * Once shown it stays ([seen], the user, 2026-10-30: "When something else takes the screen focus it hides wow completely"): losing the
 * front never brings the curtain back; WoW closing, a crash or Battle.net needing the player still do.
 */
object StreamCurtain {

    sealed class Shows {
        /** the curtain: the box's rows and its gold status line */
        data class Curtain(val rows: List<SetupFlow.Check>, val line: String,
                           /** Desktop stopped and waits for the player's Retry (A, or a tap): [BridgeProtocol.wowRetry] */
                           val retry: Boolean = false,
                           /** the rows' bars, row by row (0..1, [SetupFlow.BAR_MOVING], null = none): the PC game's update */
                           val bars: List<Float?> = emptyList(),
                           /** Desktop's update of the PC game runs: B is its Cancel ([BridgeProtocol.patchCancel]) */
                           val cancel: Boolean = false) : Shows()
        /** ONLY Battle.net's window out of the stream ([show]: x, y, w, h as shares of the PC's screen), black round it, with [line] small
         *  at the top (the user, 2026-10-30: "I kind of expected a simple sign in window for bnet to appear on the top screen. I dont
         *  really want to see my desktop screen for any reason until the game is launched and logging in") */
        data class SignIn(val line: String, val show: List<Float>) : Shows()
        /** the stream itself */
        object Stream : Shows()
    }

    const val SIGN_IN = "Sign in to Battle.net"
    const val SIGNING_IN = "Signing in to Battle.net"
    const val LOOKING = "Looking for your PC"
    /** Desktop's one retry is spent: Battle.net's window is shown alone, so Play is pressed through the stream. Never "on the PC" (the
     *  user, 2026-11-17: "signing in on the PC wont always be an option") */
    const val NEEDS_YOU = "Press Play in Battle.net"
    /** WoW crashed on the PC because its files are older than the game's data (the user's PC 2026-10-29: a black stream behind it) */
    const val UPDATE = "Update WoW in Battle.net"
    const val CRASHED = "WoW crashed on your PC"
    const val LOGIN_SHOW_MS = 10_000L
    /** Desktop's word on Sunshine's ports hasn't come yet ([StreamPorts]: never the stock ports by guess) */
    const val WAITING = "Waiting for the PC"
    /** Desktop 0.2.30 and older: another host on the stock ports. A false alarm while ours ran on its own ports (a player's Apollo,
     *  2026-11-16), so no longer shown ([reason] gives ""); kept for the translations */
    const val BUSY_SUNSHINE = "PC busy: another Sunshine is running"
    const val BUSY_PROGRAM = "PC busy: another program has the streaming ports"
    /** Desktop 0.2.31: another program holds OUR ports */
    const val BUSY_PORTS = "PC busy: its streaming ports are taken"
    /** Desktop 0.2.31+: no screen is on at the PC and it can't make a virtual one (no driver, SudoVDA turned off, or the make
     *  failed). QUIET BY DEFAULT (the user's ruling 2026-11-18): the Thor's ONE terse line for every headless case; never asks for
     *  anything that can't be done from the Thor - the setup is in Desktop's window. A PC with a monitor on gets no line at all */
    const val NEEDS_SCREEN = "PC needs a virtual screen: set it up in Desktop"
    const val BUSY_LISTENING = "PC busy: its streaming host isn't listening"
    const val BUSY_STOPPED = "PC busy: its streaming host stopped"
    /** Desktop 0.2.32's self-healing: restarting its host, or its tries spent ([HostHeal]'s words) */
    const val HOST_RESTARTING = HostHeal.RESTARTING
    const val HOST_DOWN = HostHeal.DOWN
    /** Desktop 0.2.32's word before a stream starts (the welcome's / "sunshine"'s wait): the start waits, up to [PC_WAIT_MS] */
    const val PC_SCREEN = "PC making its stream screen"
    const val PC_STARTING = "PC streaming host starting"
    /** the longest a start waits for Desktop's word (its screen: up to two host restarts of about 26 s each) */
    const val PC_WAIT_MS = 90_000L

    /** the curtain's line for Desktop's wait word ("" = none) */
    fun waitLine(wait: String): String = when (wait) {
        "screen" -> PC_SCREEN
        "starting" -> PC_STARTING
        "" -> ""
        else -> PC_STARTING
    }

    /** the stream's start holds: Desktop said to wait and the wait is not over */
    fun holds(wait: String, waitedMs: Long): Boolean = wait.isNotEmpty() && waitedMs < PC_WAIT_MS
    /** a 309 at WoW's sign-in ([PcWow.connectFailed]): one neutral line, never "Region refused" (the user, 2026-11-17: "saying that
     *  its a region error when its not"); the player picks a region again on WoW's own screen */
    const val CONNECT_FAILED = "WoW can't reach its servers"
    /** WoW's code with it (Desktop 0.2.34): "WoW can't reach its servers (309)" */
    const val CONNECT_FAILED_CODE = "WoW can't reach its servers (%s)"
    /** Desktop 0.2.34: the PC's game is older than Blizzard's, so WoW is not started (the user's ruling 2026-11-18: Desktop patches it
     *  itself; until then Retry checks again). Never "on the PC" */
    const val PC_GAME_OUTDATED = "PC game needs an update"
    const val PC_GAME_OUTDATED_FROM_TO = "PC game needs an update (%s -> %s)"
    /** Desktop 0.2.35: the PC's game has lost its install record (.build.info's row; the Agent dropped it 2026-11-18), so WoW is not
     *  started. Never "on the PC" */
    const val PC_GAME_REPAIR = "PC game needs a repair"
    /** the line under a stop: the player's one action */
    val RETRY: String get() = Glyphs.say("Retry (%s)", "a")
    /** the line under Desktop's update of the PC game (Desktop 0.2.36): the player's one action */
    val CANCEL: String get() = Glyphs.say("Cancel (%s)", "b")

    /** DESKTOP 0.2.36 UPDATES THE PC GAME ITSELF (the user's ruling 2026-11-18): its rows. Never "on the PC" */
    const val PATCH = "Updating the game"
    const val PATCH_FROM_TO = "Updating the game %s -> %s"
    const val PATCH_MB = "%s / %s MB"
    const val PATCH_CHECKING = "Checking..."
    const val PATCH_WAITING = "Blizzard's updater is busy, waiting..."
    const val PATCH_INSTALLING = "Installing..."
    const val PATCH_LOADING = "Loading new game data..."
    const val PATCH_CANCELLED = "Update cancelled"
    const val PATCH_FAILED = "Update failed"
    const val PATCH_NO_ANSWER = "Update failed: no answer"
    const val PATCH_MISSING = "Update failed: file missing"
    const val PATCH_CHECKSUM = "Update failed: bad file"
    const val PATCH_BUSY = "Update failed: game busy"
    const val PATCH_AGENT_BUSY = "Blizzard's updater is busy"
    const val PATCH_NO_WRITE = "Update failed: folder read-only"
    const val PATCH_NEW_FAILED = "New game didn't start"
    const val PATCH_SPACE = "Not enough space"
    const val PATCH_SPACE_MB = "Not enough space (%s MB)"

    /** a failed update's red row, by Desktop's code */
    fun patchFailure(p: PcPatch): String = if (p.state == "cancelled") PATCH_CANCELLED else when (p.code) {
        "no_answer" -> PATCH_NO_ANSWER
        "missing" -> PATCH_MISSING
        "checksum" -> PATCH_CHECKSUM
        "busy" -> PATCH_BUSY
        "agent_busy" -> PATCH_AGENT_BUSY
        "no_write" -> PATCH_NO_WRITE
        "new_failed" -> PATCH_NEW_FAILED
        "space" -> if (p.needMb > 0) PATCH_SPACE_MB.replace("%s", p.needMb.toString()) else PATCH_SPACE
        else -> PATCH_FAILED
    }

    /** "Updating the game 70938 -> 70959" (or without the builds while they are not known) */
    fun patchTitle(p: PcPatch): String =
        if (p.from.isNotEmpty() && p.to.isNotEmpty() && p.from != p.to) PATCH_FROM_TO.replaceFirst("%s", p.from).replaceFirst("%s", p.to) else PATCH

    /** "64 / 127 MB" */
    fun patchMb(p: PcPatch): String = PATCH_MB.replaceFirst("%s", (p.done / 1_000_000).toString()).replaceFirst("%s", (p.total / 1_000_000).toString())

    /**
     * The curtain for Desktop's update of the PC game; null = no update to show. Under way: the title with its bar, the MB so far,
     * and "Cancel (B)" (none once installing: it is short and can't stop half way); done: the new client loading its data; stopped:
     * the reason in red and "Retry (A)" (one more attempt per press).
     */
    fun patchShows(found: SetupFlow.Check, p: PcPatch?): Shows.Curtain? {
        if (p == null) return null
        val wait = SetupFlow.Mark.WAIT
        return when {
            p.stopped -> Shows.Curtain(listOf(found, SetupFlow.Check(patchFailure(p), SetupFlow.Mark.BAD)), RETRY, retry = true)
            p.state == "loading" -> Shows.Curtain(listOf(found, SetupFlow.Check(patchTitle(p), SetupFlow.Mark.OK)), PATCH_LOADING,
                bars = listOf(null, SetupFlow.BAR_MOVING))
            p.state == "installing" -> Shows.Curtain(listOf(found, SetupFlow.Check(patchTitle(p), wait)), PATCH_INSTALLING,
                bars = listOf(null, SetupFlow.BAR_MOVING))
            p.state == "waiting" -> Shows.Curtain(listOf(found, SetupFlow.Check(PATCH_WAITING, wait)), CANCEL,
                bars = listOf(null, SetupFlow.BAR_MOVING), cancel = true)
            p.state == "downloading" && p.total > 0 -> Shows.Curtain(listOf(found, SetupFlow.Check(patchTitle(p), wait), SetupFlow.Check(patchMb(p), wait)),
                CANCEL, bars = listOf(null, (p.done.toFloat() / p.total).coerceIn(0f, 1f), null), cancel = true)
            p.running -> Shows.Curtain(listOf(found, SetupFlow.Check(patchTitle(p), wait), SetupFlow.Check(PATCH_CHECKING, wait)), CANCEL,
                bars = listOf(null, SetupFlow.BAR_MOVING, null), cancel = true)
            else -> null
        }
    }

    /** a version's build number ("1.60.1.70938" -> "70938"); the whole of it when it has none */
    fun build(v: String): String = v.trim().substringAfterLast('.').takeIf { b -> b.isNotEmpty() && b.all { it.isDigit() } } ?: v.trim()

    /**
     * Desktop 0.2.34 stopped (the user's ruling 2026-11-18, "Stop and show it"; 0.2.33 restarted WoW every ~20 s while Blizzard said
     * "no servers available"): what it stopped for, as the curtain's red row; null = not stopped (or signed in after all, or an older
     * Desktop that restarts by itself)
     */
    fun stopLine(pc: PcWow?): String? {
        if (pc == null || !pc.stopped || pc.signedIn) return null
        if (pc.pcGame == "repair") return PC_GAME_REPAIR
        if (pc.pcGame == "outdated") {
            val have = build(pc.gameInstalled); val need = build(pc.gameCurrent)
            return if (have.isNotEmpty() && need.isNotEmpty()) PC_GAME_OUTDATED_FROM_TO.replaceFirst("%s", have).replaceFirst("%s", need)
                else PC_GAME_OUTDATED
        }
        if (pc.connectFailed) {
            val code = pc.connectCode.ifEmpty { pc.loginError }
            return if (code.isNotEmpty()) CONNECT_FAILED_CODE.replace("%s", code) else CONNECT_FAILED
        }
        return null
    }

    /**
     * Desktop 0.2.27's reason streaming can't work (the welcome's sunshine.problem / sunshine.why: the user's PC 2026-11-13, another
     * Sunshine on the stock ports) as the curtain's terse line; "" = none. Its known problems are fixed lines (translated); any
     * other why as Desktop said it.
     */
    fun reason(problem: String, why: String): String = when (problem) {
        // the coexistence rule (2026-11-17): another host beside ours is fine; an older Desktop's word for it is not shown
        "other_sunshine", "other_app" -> ""
        "ports_taken" -> BUSY_PORTS
        "not_listening" -> BUSY_LISTENING
        "exited" -> BUSY_STOPPED
        "restarting" -> HOST_RESTARTING
        "not_responding" -> HOST_DOWN
        // Desktop 0.2.37 sends only "needs_screen"; 0.2.31-0.2.36's other two headless words read the same one line
        "needs_screen", "no_screen", "screen_disabled" -> NEEDS_SCREEN
        else -> why.trim().let { w -> when {
            w.isEmpty() -> ""
            w.startsWith("pc busy: another Sunshine", ignoreCase = true) -> ""
            w.startsWith("pc busy: another program", ignoreCase = true) -> ""
            w.startsWith("pc busy:", ignoreCase = true) -> "PC busy:" + w.substring(8)
            else -> w.replaceFirstChar { it.uppercase() }
        } }
    }

    /** WoW is up and between its login screen and character select */
    fun atLogin(pc: PcWow?) = pc != null && (pc.screen == "login" || pc.screen == "signing_in")

    /** the line over the stream while WoW's own screens wait for the player ("" = none): a 309, until a region is taken */
    fun streamLine(pc: PcWow?): String = if (pc != null && atLogin(pc) && pc.connectFailed) CONNECT_FAILED else ""

    /**
     * [connected] = the stream is up (Moonlight's picture arrived); [bridged] = this PC has DS Forever Desktop's bridge (Sunshine
     * alone says nothing about WoW: the stream shows as before); [pc] = Desktop's last word, null = none yet; [dots] = 0..3 for
     * "Loading" while nothing more precise is known.
     */
    fun decide(connected: Boolean, bridged: Boolean, pc: PcWow?, dots: Int = 3, route: String = "", problem: String? = null,
               signingIn: Boolean = false, atLoginLong: Boolean = false, seen: Boolean = false,
               /** [reason]'s line for the PC's problem ("" = none) */ pcWhy: String = "",
               /** the connect waits for Desktop's Sunshine ports ([StreamPorts.Pick.Wait]) */ waiting: Boolean = false): Shows {
        // "PC found" only once the PC ANSWERED (the bridge's welcome: [pc] set; Sunshine alone: the stream up), with the way it was
        // reached ([route]: "home Wi-Fi" / "Tailscale"); before that "Looking for your PC" (party3 said "PC found" while the PC never
        // got a connection: the Thor's Tailscale was off); [problem] = why no address answered (Route.unreachable)
        val found = if (route.isEmpty()) "PC found" else "PC found ($route)"
        if (!bridged) return if (connected) Shows.Stream
            else curtain(listOf(row(LOOKING, false)), problem ?: "Connecting to your PC")
        if (pc == null) return if (connected) curtain(listOf(row(found, true)), loading(dots))      // the stream answered, Desktop not yet
            else curtain(listOf(row(LOOKING, false)), problem ?: if (waiting) WAITING else "Connecting to your PC")
        // the PC answered but can't stream (another Sunshine holds the streaming ports, ...): its reason, not "PC found" for ever (the
        // user, 2026-11-13); and while its Sunshine ports aren't known yet, the wait says so
        if (!connected && pcWhy.isNotEmpty()) return curtain(listOf(row(found, true)), pcWhy)
        if (!connected && waiting) return curtain(listOf(row(found, true)), WAITING)
        // Desktop 0.2.36 updates the PC game: its bar and Cancel (B), or why it stopped and Retry (A), stream or not
        if (!pc.signedIn) patchShows(row(found, true), pc.patch)?.let { return it }
        // Desktop stopped (a server error, an outdated PC game): the reason in red and the player's Retry, stream or not
        stopLine(pc)?.let { return Shows.Curtain(listOf(row(found, true), SetupFlow.Check(it, SetupFlow.Mark.BAD)), RETRY, retry = true) }
        // WoW itself is up and refused the sign-in: the whole of WoW, its own message and its buttons (the user, 2026-10-30: "why doesn't
        // it show the full wow window when it shows this login error?"), not Battle.net's window
        if (connected && atLogin(pc) && pc.loginError.isNotEmpty() && pc.needsYou && pc.crash.isEmpty() && pc.bnet != "signin_needed")
            return Shows.Stream
        // the player must use Battle.net (its sign-in; an update after a crash; a sign-in that needs them): its window alone, zoomed, once
        // Desktop says where it is; until then the curtain with the same line (never the desktop)
        val bnetLine = when {
            pc.crash == "update" -> UPDATE
            pc.crash.isNotEmpty() -> CRASHED
            pc.bnet == "signin_needed" -> SIGN_IN
            pc.needsYou -> NEEDS_YOU
            else -> null
        }
        // the saved login is going in ([StreamSignIn]): nothing to see or do
        if (bnetLine != null && signingIn) return curtain(listOf(row(found, true), row("Battle.net", false)), SIGNING_IN)
        if (bnetLine != null) return if (connected && pc.show.size == 4) Shows.SignIn(bnetLine, pc.show)
            else curtain(listOf(row(found, true), row("Battle.net", false)), bnetLine)
        val known = pc.screen.isNotEmpty()
        // WoW's window is open: it shows, its login too (the user 2026-11-01: "we shouldn't hide the wow screen once its open")
        val open = if (known) pc.signedIn || atLogin(pc) else pc.state == "running"
        if (connected && open) return Shows.Stream
        val bnetOk = pc.bnet.isEmpty() || pc.bnet == "signed_in" || pc.bnet == "unknown"
        val running = pc.state == "running"
        val rows = buildList {
            add(row(found, true))
            if (pc.bnet.isNotEmpty() && pc.bnet != "unknown") add(row("Battle.net", bnetOk))
            add(row("WoW starting", running))
            if (known) add(SetupFlow.Check("Signing in", when {
                pc.signedIn -> SetupFlow.Mark.OK
                pc.loginError.isNotEmpty() -> SetupFlow.Mark.BAD
                else -> SetupFlow.Mark.WAIT
            }))
        }
        val line = when {
            !connected -> "Connecting to your PC"
            pc.bnet == "not_running" || pc.bnet == "starting" -> "Starting Battle.net on your PC"
            pc.state == "start_failed" -> "WoW didn't start on your PC"
            !running || pc.screen == "starting" || pc.screen == "none" -> "Starting WoW on your PC"
            pc.screen == "login" || pc.screen == "signing_in" -> "Signing in"
            pc.signedIn || (!known && running) -> "Bringing WoW to the front"
            else -> loading(dots)
        }
        return curtain(rows, line)
    }

    private fun row(label: String, ok: Boolean) = SetupFlow.Check(label, if (ok) SetupFlow.Mark.OK else SetupFlow.Mark.WAIT)
    private fun curtain(rows: List<SetupFlow.Check>, line: String) = Shows.Curtain(rows, line)
    private fun loading(dots: Int) = "Loading" + ".".repeat(dots.coerceIn(0, 3))
}

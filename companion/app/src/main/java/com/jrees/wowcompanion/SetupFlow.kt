package com.jrees.wowcompanion

/**
 * THE SETUP SCREEN, SPLIT ACROSS THE TWO SCREENS (the user's fresh-install test, 2026-10-12; Track C). Pure: what the launcher knows
 * ([Inputs]) in, what the two screens show out.
 *
 * - TOP = [checks]: the checks only, one line each (game folder, Battle.net login, game art, the maps, add-ons, indoor maps when that
 *   step is registered, the client build).
 * - BOTTOM = [screen]: Play, plus ONE pop-up at a time ([Prompt]), the most blocking first. Controller first (D-pad + A, the gold box),
 *   touch too ([SetupPanel]).
 * - The art builds BY ITSELF once the game folder is found (the user's pick "Automatic, no button"): there is no harvest button;
 *   "Try again" exists only on a failure.
 */
object SetupFlow {
    enum class Art { IDLE, RUNNING, READY, FAILED }
    /**
     * The game at its login screen (M3; the user: the buttons stay "until I get past the login screen"): SIGNING = it read the saved
     * login; FAILED = refused; RESTARTING = the game restarts with the updated login; RESTART = that restart did not happen; TYPING = the user types it on the
     * game screen (or no login is saved). NONE = not at the login screen.
     */
    enum class SignIn { NONE, SIGNING, FAILED, RESTARTING, RESTART, TYPING, AUTH, CHECK }

    data class Inputs(
        val path: String,
        val folderFound: Boolean,
        val wrongGame: Boolean = false,
        val product: String = "",
        val storage: Boolean = true,
        val loginSaved: Boolean = false,
        /** "Play without" was picked on the login pop-up (this launcher run) */
        val loginSkipped: Boolean = false,
        val art: Art = Art.IDLE,
        /** issue #571: the game folder has never run (DataStaleness.firstRun, read from the folder): Play leads to its first run and the
         *  art is built after it, so the art never holds Play here */
        val firstRun: Boolean = false,
        val artPercent: Int = 0,
        /** the art is being built again for a new game version (after an update): its row says so */
        val artRebuild: Boolean = false,
        /** a direct install's step under way: the bottom screen's one card ([Progress]); null = none */
        val progress: Progress? = null,
        /** the install's own bar on the Game folder row, 0..1; null = none */
        val installBar: Float? = null,
        val artWhat: String = "",
        val artWhy: String = "",
        /** #577: the art failed on damaged game files (GameFiles.damagedErr): its pop-up offers Repair */
        val repairable: Boolean = false,
        /** #577: what the last Repair did, in words (GameRepair.summary), until OK; null = none */
        val repairNote: String? = null,
        /** our bundled add-ons are in the game's AddOns folder */
        val addonsInstalled: Boolean = false,
        /** the add-on install's problem in terse words (LauncherSetup.problem: a failed install, or the set removed again and again;
         *  the user relaying a player 2026-11-13, "it keeps reinstalling"); null = fine */
        val addonsProblem: String? = null,
        /** the dependency add-ons' line (QuestieDB ...), null = not checked yet */
        val dependencies: String? = null,
        /** a third-party add-on still on its way (ThirdPartyAddons.getting: Polestar, Spoken and its packs, Manners); null = all in */
        val addonsGet: AddonsGet? = null,
        /** the optional interiors step's line, null = no such step registered (the release ships without it) */
        val indoor: String? = null,
        /** D1 (2026-11-23): the interiors step is finished (every building built or turned down by its rule): the row turns green */
        val indoorDone: Boolean = false,
        /** the client build line, null = not checked yet */
        val client: String? = null,
        /** the newer client build when the local one is out of date */
        val gameOutdated: String? = null,
        /** the check for a game update could not be made (no answer from Blizzard's patch server, or one the app cannot read): said
         *  so, never taken for "up to date" (Tarnn's fork d1bbfb04: a game a build behind finds "No realms available") */
        val updateCheckFailed: Boolean = false,
        /** a newer app version, until "Later" */
        val appUpdate: String? = null,
        /** the app's own update line (AppUpdate.line: "DS Forever <ver>: up to date / update <ver> available / ... skipped (...)") */
        val appLine: String? = null,
        /** the all-icons step's line (AllIcons.line): before Play since 2026-11-04 (the art's READY covers it) */
        val iconsLine: String? = null,
        /** the world map and Home's map (ArtHarvest.mapsReady): true = built for this game build, false = still to build, null = not
         *  known (no game build found): no row */
        val maps: Boolean? = null,
        /** the game ended abnormally (GameLife.note): the touch-only "The game closed" note; null = none */
        val gameClosed: String? = null,
        /** SLEEP (2026-12-05, LidSleepRun.note): what Sleep did while the lid was closed ("Closed to cool down after 10 min"); null = none */
        val sleepNote: String? = null,
        /** the game folder's Data is older than its build (DataStaleness), null = fine or not known; its plain message */
        val staleData: String? = null,
        /** a direct install short of room ([lowSpaceLine]); null = fine */
        val lowSpace: String? = null,
        /** a problem report saved by itself and not opened yet (ReportFlow.noteTitle), null = none */
        val reportSaved: String? = null,
        /** DS Forever runs from the SD card / adopted storage (InstallCheck): the container can't be made there */
        val installedExternal: Boolean = false,
        /** launching / updating / downloading: what is happening (Play waits) */
        val busy: String? = null,
        /** the game's own update is running ([busy] is its step's line) */
        val updating: Boolean = false,
        /** the running update came from a region switch (the user, 2026-11-17): that region's name; the page offers Stop. Null = none */
        val regionSwitch: String? = null,
        /** Stop was pressed: the update ends at the next file */
        val stopping: Boolean = false,
        val signIn: SignIn = SignIn.NONE,
        /** "Restart the game to sign in" applied in this sign-in: its button stays until past the login screen */
        val restartOffered: Boolean = false,
        /** the game screen is up: only the sign-in pop-ups remain */
        val gameRunning: Boolean = false,
        /** a "Restart the game to sign in" is between the close and the new game (no Play meanwhile: one launch path only) */
        val restarting: Boolean = false,
        /** the background-art notice is up (Play was pressed with background art left; every model since 2026-11-11, PlayGate) */
        val artNotice: Boolean = false,
        /** the last session ended badly (LastRun.pending): what ended it, in words; null = it did not */
        val lastCrash: String? = null,
        /** the Polestar quest guide has not been answered yet (PolestarGuide.ask; the user, 2026-11-12): its one question */
        val polestarAsk: Boolean = false,
        /** Light 8 (the 8 GB Thors, DeviceTier.light8; the user's answer Q5 2026-11-21): the one-line tip before Play ([PLAY_TIP_8GB]) */
        val light8Tip: Boolean = false,
        /** the device has been on [UPTIME_WARN_MS] or longer ([longUptimeDays]): its whole days, for [uptimeLine]; null = fine */
        val uptimeDays: Long? = null,
    )

    enum class Action {
        CHOOSE_FOLDER, INSTALL_GAME, GRANT_STORAGE, ENTER_LOGIN, SKIP_LOGIN, RETRY_ART, UPDATE_GAME, UPDATE_APP, LATER_APP,
        UPDATE_LOGIN, ENTER_ON_GAME, RESTART_GAME, PLAY,
        /** the 8 / 12 GB notice: Play now (the art finishes while the game is closed) / wait here */
        ART_NOTICE_PLAY, ART_NOTICE_WAIT,
        /** 1.0.17: the last session ended badly (LastRun): send the report now / not now */
        CRASH_SEND, CRASH_DISMISS,
        /** Android's App info page for DS Forever (Storage > Change: move it to internal storage) */
        OPEN_APP_SETTINGS,
        /** the restart's own Play (never a button): it launches the same way and says so in the log */
        RELAUNCH,
        /** "Report a problem" (board f-problem-report): the report screen, before Play too */
        REPORT,
        /** the "The game closed" note: OK */
        GAME_CLOSED_OK,
        /** Sleep's note on wake: OK (its Play is [PLAY]) */
        SLEEP_OK,
        /** the low storage pop-up: OK (this run) */
        SPACE_OK,
        /** the out-of-date folder's pop-up: OK (this run) */
        STALE_OK,
        /** the saved report's note: open its GitHub issue, or dismiss it */
        REPORT_OPEN, REPORT_DISMISS,
        /** 2026-11-12 (the user: "give a prompt asking players if they want to use the new polestar quest guide integration"): Yes / No */
        POLESTAR_YES, POLESTAR_NO,
        /** the region's download (the user, 2026-11-17: "downloading a new build" after a region picked by mistake): stop it, the old
         *  install kept and the region before it put back */
        STOP_UPDATE,
        /** #577: Repair game files (the damaged-files pop-up), and its result's OK */
        REPAIR_GAME, REPAIR_OK,
        /** the update check failed ([Inputs.updateCheckFailed]): check again (its other button is Play, "Play anyway") */
        CHECK_UPDATE_AGAIN
    }
    data class Button(val label: String, val action: Action, val enabled: Boolean = true)
    data class Prompt(val id: String, val title: String, val text: String, val buttons: List<Button>)
    /** [play] null = no Play (the game runs); [line] = one status line under it; [report] = the small "Report a problem" with Play */
    data class Screen(val prompt: Prompt?, val play: Button?, val line: String, val report: Button? = null)

    enum class Mark { OK, WAIT, BAD, OPTIONAL }

    /**
     * A THIRD-PARTY ADD-ON ON ITS WAY, for the Add-ons row (the user on test 1545, 2026-11-29: "Why does the screen show addons complete
     * while downloading addons? It should show a progress bar there"): [kind] most pressing first, [name] with its version ("Polestar
     * 0.4.3.1"), a running download's real [got] / [total] bytes, [more] = the other packages still to come.
     */
    data class AddonsGet(val kind: Kind, val name: String, val got: Long = -1, val total: Long = -1, val more: Int = 0) {
        enum class Kind { DOWNLOADING, QUEUED, WIFI, SPACE, FAILED, NEXT_START }
        /** the name the row shows: "+2" for the others (no words to translate) */
        val shown: String get() = if (more > 0) "$name +$more" else name
    }

    /** "42 of 95 MB" / "0.6 of 1.5 GB": a download's bytes so far and its size, in the size's own unit */
    internal fun ofSize(got: Long, total: Long): String {
        val g = got.coerceIn(0, total.coerceAtLeast(0)); val t = total.coerceAtLeast(0)
        return if (t >= 1_000_000_000L) "%.1f of %.1f GB".format(java.util.Locale.ROOT, g / 1e9, t / 1e9)
        else "${(g + 500_000) / 1_000_000} of ${(t + 500_000) / 1_000_000} MB"
    }

    /**
     * The Add-ons row while a third-party add-on is on its way: never "installed" with a tick then. [playOpen] = Play can start now (the
     * downloads never hold it): the row says it is STILL downloading, so a player who presses Play knows it goes on behind the game.
     */
    fun addonsGetRow(g: AddonsGet, playOpen: Boolean): String = when (g.kind) {
        AddonsGet.Kind.DOWNLOADING ->
            "Add-ons: ${if (playOpen) "still downloading" else "downloading"} ${g.shown}: ${ofSize(g.got, g.total)}"
        AddonsGet.Kind.QUEUED -> "Add-ons: ${if (playOpen) "still to download" else "waiting to download"} ${g.shown}"
        AddonsGet.Kind.WIFI -> "Add-ons: ${g.shown} waits for Wi-Fi"
        AddonsGet.Kind.SPACE -> "Add-ons: ${g.shown} needs more free space"
        AddonsGet.Kind.FAILED -> "Add-ons: ${g.shown} stopped (see Settings > Add-ons)"
        AddonsGet.Kind.NEXT_START -> "Add-ons: ${g.shown} goes in with Play"
    }
    /** [full] = the top box shows all its words, never only its name ([terse]) */
    data class Check(val label: String, val mark: Mark, val full: Boolean = false)

    /**
     * THE MAPS' ROW (the user's pick, 2026-11-16, #284: the player played under "Game art: ready", which is only the art Play needs,
     * and found the maps empty): its own row under the game art, all its words in the top box. The maps are background art (they never
     * hold Play), built while the game is closed (on the Thor Max the world map also beside the game: PlayGate.besideNow).
     */
    const val MAPS_WAIT = "Maps: build while the game is closed"
    const val MAPS_READY = "Maps: ready"

    /**
     * D1 (the user's pick, 2026-11-23: "Done when all mappable built"): the finished row, from the step's "Finished: 1,632 maps, 221
     * places can't be mapped" - "Indoor maps finished: 1,632 maps, 221 places can't be mapped" (its terse name "Indoor maps finished")
     */
    fun indoorDoneRow(line: String): String = "$INDOOR_DONE: " + line.removePrefix("Finished: ").removePrefix("Finished")
        .trimStart(':', ' ').ifEmpty { "ready" }
    const val INDOOR_DONE = "Indoor maps finished"
    /** the indoor maps' row while they build or wait (terse: these words alone; es / fr in the app's i18n). Issue 649 (the owner's
     *  ruling, 2026-12-02: "Keep the grey, add 'plays fine without it'"): a grey row beside "Ready" read as blocked */
    const val INDOOR_ROW = "Indoor maps (optional, plays fine without it)"

    /** the "DS Forever vX is out" pop-up holds Play until Update or Later (board b-update-blocks-play) */
    /**
     * The bottom screen's setup takes the pad (the gold box, the A glyph, D-pad / A) only before Play. In the game, at its login screen,
     * the pop-ups are touch only (b-login-a-input, the user 15 Oct: pressing A must never open "Update login" by accident).
     */
    fun padDriven(s: Screen): Boolean = s.play != null

    /**
     * A button the controller's cursor may land on. "Report a problem" never (b-setup-report-cursor, the user: "I keep accidentally
     * clicking the Send a problem at launch because its on the cursor. that should only be a touchable option"): touch only.
     */
    fun padTarget(b: Button): Boolean = b.enabled && b.action != Action.REPORT && b.action != Action.GAME_CLOSED_OK

    /**
     * THE START-UP CHOOSER WAITS FOR THE CHECKS (the user, 2026-10-28: "the App loading all needs to still be completed for the Streaming
     * option, so it almost doesn't make sense having that screen before the dependency checks"; "If a check fails ... the chooser waits
     * until every check passes"): a red row, the art not ready, something busy or an out-of-date game hold it. The Battle.net login
     * (asked at Play), our add-ons (installed with the first Play) and the optional rows (indoor maps, the app's own update, all icons)
     * never do. [i] = the inputs as the bottom screen sees them (an OK'd out-of-date folder no longer holds it: [SetupBridge.checksPass]).
     */
    fun checksPass(i: Inputs): Boolean =
        !i.installedExternal && i.folderFound && !i.wrongGame && i.storage && i.staleData == null && i.lowSpace == null && i.art == Art.READY &&
            i.busy == null && i.gameOutdated == null

    /**
     * WHAT A PRESS OF UPDATE (the game's) DOES NOW (the user on the Thor, 2026-10-28: "my update button is not working when I press A" -
     * the press reached the launcher, which returned without a word while a background art step ran). Never silent: [GO] starts it,
     * the WAIT_ ones queue it (it starts by itself when the step ends; the status line says so), the rest are refusals said plainly.
     */
    /** STOP_ART (2026-11-04, was WAIT_ART): an art run is stopped and the update goes at once (the art is built again after it) */
    /** WAIT_REPAIR (#577 review): Repair game files writes the same folder: the update waits in the queue for its end */
    enum class UpdateGate { GO, STOP_ART, WAIT_LAUNCH, BUSY, NO_STORAGE, NO_VERSION, WAIT_REPAIR }

    /**
     * THE REGION SWITCH'S STOP (the user, 2026-11-17; verifier: a Stop during the art run's stop was wiped, a queued switch had none).
     * NOW = nothing is running (the switch waits in the queue): stopped at once, the region put back. FLAG = something runs (the art
     * run's stop or the download): the stop flag is set and every next step reads it, the start of the download too. NONE = no Stop.
     */
    enum class StopRoute { NONE, NOW, FLAG }
    fun stopRoute(regionSwitch: Boolean, updating: Boolean, queued: Boolean, stopping: Boolean): StopRoute = when {
        !regionSwitch || stopping -> StopRoute.NONE
        updating -> StopRoute.FLAG
        queued -> StopRoute.NOW
        else -> StopRoute.NONE
    }

    fun updateGate(hasVersion: Boolean, updating: Boolean, launching: Boolean, harvesting: Boolean, storage: Boolean,
                   repairing: Boolean = false): UpdateGate = when {
        updating -> UpdateGate.BUSY
        !hasVersion -> UpdateGate.NO_VERSION
        !storage -> UpdateGate.NO_STORAGE
        repairing -> UpdateGate.WAIT_REPAIR
        launching -> UpdateGate.WAIT_LAUNCH
        harvesting -> UpdateGate.STOP_ART
        else -> UpdateGate.GO
    }

    /** the status line / log words for a gate ([artPercent] = the running art step's %, < 0 = unknown) */
    fun updateGateLine(g: UpdateGate, artPercent: Int): String = when (g) {
        UpdateGate.GO -> "Updating the game"
        UpdateGate.STOP_ART -> "Getting ready to update"
        UpdateGate.WAIT_LAUNCH -> "Update starts when the launch is done"
        UpdateGate.WAIT_REPAIR -> "Update starts when the repair is done"
        UpdateGate.BUSY -> "Already updating"
        UpdateGate.NO_STORAGE -> "Update needs access to the game folder"
        UpdateGate.NO_VERSION -> "Checking the game's version - press Update again in a moment"
    }

    /**
     * THE STATUS LINE THAT IS ALWAYS THERE (the user, 2026-10-28: "there must always be a visible status line so it's clear it isn't
     * stuck"): the step under way ([line]: the setup's busy / art line), else "Ready" once the checks have passed ([pass]), else
     * "Loading" with dots that cycle . .. ... every half second ([t] = the scene's clock, s).
     */
    fun status(line: String?, pass: Boolean, t: Float): String = when {
        !line.isNullOrEmpty() -> line
        pass -> "Ready"
        else -> "Loading" + ".".repeat(((t / 0.5f).toInt() % 3 + 3) % 3 + 1)
    }

    /**
     * The checks as the top screen's box shows them (2026-10-28, terse: "verbiage ... too much"): an OK, waiting or optional row is its
     * name, the words before the first ':' ("Game folder", "Client build"); a red row keeps all its words (what is wrong).
     */
    /** a bar that moves without a known amount (the game's update before its files are counted) */
    const val BAR_MOVING = -1f

    /**
     * THE TOP BOX'S PROGRESS BARS (the user, 2026-10-28: "I still want the progress bars by the things on the top"): the bar of the check
     * [c] (the full, not terse, row), 0..1, [BAR_MOVING], or null = no bar. Only a step under way has one: the game art, the game's
     * update, the app's download, the background icons, the indoor maps.
     */
    fun bar(c: Check, i: Inputs): Float? {
        val l = c.label
        return when {
            l == "Game folder" -> i.installBar
            // 1545: the Add-ons row's bar while a third-party package downloads (its real bytes) or waits its turn, and while a package
            // unpacks in the background step ("Installing add-ons: Spoken Quests 42%...")
            l.startsWith("Add-ons:") && c.mark == Mark.WAIT && i.addonsGet != null -> i.addonsGet.let { g ->
                when (g.kind) {
                    AddonsGet.Kind.DOWNLOADING -> if (g.total > 0) (g.got.toFloat() / g.total).coerceIn(0f, 1f) else BAR_MOVING
                    AddonsGet.Kind.QUEUED -> BAR_MOVING
                    else -> null
                }
            }
            addonsMoving(l) -> fraction(l) ?: BAR_MOVING
            l.startsWith("Game art:") -> if (i.art == Art.RUNNING) (i.artPercent / 100f).coerceIn(0f, 1f) else null
            l.startsWith("Client build:") -> if (i.updating) fraction(i.busy) ?: BAR_MOVING else null
            l.startsWith("DS Forever") -> i.busy?.takeIf { it.startsWith("Downloading the update") }?.let { fraction(it) }
            l.startsWith("Icons:") -> if (c.mark == Mark.OK || l.contains("all icons ready")) null else fraction(l.substringAfter(':'))
            // 2026-11-24 ("show the bar ... on the first screen"): its count while it builds or waits; while it lists the buildings (no
            // count yet) or builds with none, a moving bar
            l.startsWith("Indoor maps") -> if (c.mark == Mark.OK) null else fraction(l.substringAfter(':'))
                ?: l.substringAfter(':').trim().let { if (it.startsWith("Building") || it.startsWith("Listing")) BAR_MOVING else null }
            else -> null
        }
    }

    /** a third-party package going in: "Installing add-ons..." or (issue 648: an older version in) "Updating add-ons..." */
    fun addonsMoving(l: String): Boolean = l.startsWith("Installing add-ons") || l.startsWith("Updating add-ons")

    /** "42%" -> 0.42, "(3/10)" or "300 / 1000" -> its share; null = no amount in [s] */
    fun fraction(s: String?): Float? {
        if (s == null) return null
        Regex("""(\d+)\s*%""").find(s)?.let { return (it.groupValues[1].toFloat() / 100f).coerceIn(0f, 1f) }
        Regex("""(\d+)\s*/\s*(\d+)""").find(s)?.let {
            val d = it.groupValues[2].toFloat()
            return if (d > 0f) (it.groupValues[1].toFloat() / d).coerceIn(0f, 1f) else null
        }
        return null
    }

    fun terse(checks: List<Check>): List<Check> =
        checks.map { if (it.mark == Mark.BAD || it.full) it else it.copy(label = it.label.substringBefore(':').trim()) }

    /** LIGHT 8'S ONE-LINE TIP before Play (the 8 GB Thors only; the user's answer Q5 2026-11-21): in place of "Ready", Spanish and French in
     *  the app's i18n */
    const val PLAY_TIP_8GB = "Ready. Close other apps for smoother play"

    /**
     * UPTIME (upstream WoW Forever a2114e6, ported 2026-12-05): Wine's tick count follows the device's uptime, and once it passes
     * 2^32 ms (about 49.7 days) the game's frame time stops: the login screen never fades in and nothing loads. A restart fixes it,
     * so the start screen's line says so ahead of the limit. The device's whole days on, or null below [UPTIME_WARN_MS]
     */
    fun longUptimeDays(uptimeMs: Long): Long? = if (uptimeMs >= UPTIME_WARN_MS) uptimeMs / DAY_MS else null

    private const val DAY_MS = 86_400_000L
    /** a little under 2^32 ms, so the line shows before the clock stops rather than after */
    const val UPTIME_WARN_MS = 48L * DAY_MS

    /** the start screen's line for [longUptimeDays] (a template in the app's i18n: "%s" is the days) */
    fun uptimeLine(days: Long): String = "On for $days days: restart the device before playing"

    /** issue #571: the status line of a game folder that has never run (Play starts its first run) */
    const val FIRST_RUN_LINE = "Play runs the game once first"

    fun canPlay(i: Inputs): Boolean =
        i.folderFound && !i.wrongGame && i.storage && (i.art == Art.READY || (i.firstRun && i.art != Art.RUNNING)) &&
            i.busy == null && !i.gameRunning && i.appUpdate == null

    /** A DIRECT INSTALL'S STEPS, their times as measured on the Thor on home Wi-Fi (2026-11-01, 1.60.1.70707) */
    enum class Step(val typicalS: Int) { INSTALL(525), PREPARE(80), ART(1280) }

    private fun aboutWords(s: Double) = if (s < 60) "under a minute" else "about ${kotlin.math.ceil(s / 60).toInt()} min"

    /** the card of a direct install's step, top to bottom (the user 2026-11-01: what it does, this step's time, the total) */
    data class Progress(val title: String, val doing: String, val thisStep: String, val total: String) {
        val text: String get() = "$doing\n$thisStep\n$total"
    }

    /** the two times as one line, for the one-line panel of the waiting screen */
    fun timesLine(step: Step): String = times(step, 0.0).let { "${it.first}   ${it.second}" }

    /** an install has no count of its own: its share of the usual time, never quite full */
    fun timeBar(step: Step, elapsedS: Double): Float = (elapsedS / step.typicalS).toFloat().coerceIn(0f, 0.95f)

    /** what is left of [step] and of the whole setup: from its own progress once [fraction] says enough, else its usual time */
    fun times(step: Step, elapsedS: Double, fraction: Float? = null): Pair<String, String> {
        val left = if (fraction != null && fraction >= 0.05f) elapsedS * (1f - fraction) / fraction
            else (step.typicalS - elapsedS).coerceAtLeast(30.0)
        val total = left + Step.values().filter { it.ordinal > step.ordinal }.sumOf { it.typicalS }
        return "This step: ${aboutWords(left)}" to "Total: ${aboutWords(total)}"
    }

    /** below this a direct install is warned: it keeps what the game streams, and a full device stops the game */
    const val LOW_SPACE_BYTES = 5_000_000_000L

    /** the low storage pop-up's words; null = room enough */
    fun lowSpaceLine(freeBytes: Long, limit: Long = LOW_SPACE_BYTES): String? =
        if (freeBytes >= limit) null
        else "Only ${String.format(java.util.Locale.US, "%.1f", freeBytes / 1_000_000_000.0)} GB free. WoW needs more room as you play. Free up some storage soon."

    /** a direct install grows to about 50 GB */
    const val INSTALL_FREE_BYTES = 60_000_000_000L

    /** why a direct install can't start; null = it can */
    /** the start screen's words when the check for a game update failed ([Inputs.updateCheckFailed]) */
    const val UPDATE_CHECK_FAILED = "Update check failed"

    fun installRefusal(freeBytes: Long, metered: Boolean): String? = when {
        freeBytes < INSTALL_FREE_BYTES -> "Installing needs 60 GB free"
        metered -> "Installing needs Wi-Fi"
        else -> null
    }

    /** Sleep's note ([Inputs.sleepNote]): its words, then Play (the launcher's own, null while the game runs) and OK */
    fun sleepPrompt(note: String, play: Button?): Prompt = Prompt("sleep", note, "", listOfNotNull(play, Button("OK", Action.SLEEP_OK)))

    fun screen(i: Inputs): Screen {
        // Sleep's logout in a rested area (2026-12-05): the game waits at its character screen; the note until OK
        if (i.gameRunning) return Screen(signInPrompt(i) ?: i.sleepNote?.let { sleepPrompt(it, null) }, null, "")
        // TEST8 13:24:46: during a restart the bottom's Play came back with the launcher and a launch started before the restart's own
        // (that one was refused as a duplicate). Between the close and the new game: the restart's line only, nothing to press
        if (i.restarting) return Screen(Prompt("signin", "Restarting the game to sign in…", "", emptyList()), null, "")
        val prompt = when {
            // first: nothing else works from the SD card (p-sd-card-install); Play stays, a device may still cope
            i.installedExternal -> Prompt("install", InstallCheck.TITLE, InstallCheck.TEXT,
                listOf(Button("Open app settings", Action.OPEN_APP_SETTINGS)))
            // 1.0.17 (the user: "some kind of notice for Lower model Thors that the art will not build in the background if they proceed")
            i.artNotice -> Prompt("artnotice", DeviceTier.ART_NOTICE_TITLE, DeviceTier.ART_NOTICE_TEXT,
                listOf(Button("Play now", Action.ART_NOTICE_PLAY), Button("Wait for the art", Action.ART_NOTICE_WAIT)))
            // 1.0.17 (the user: "if their last run crashed, then it submits a log"; pick "Ask: one-tap Send")
            i.lastCrash != null -> Prompt("lastcrash", LastRun.TITLE, LastRun.text(i.lastCrash),
                listOf(Button("Send report", Action.CRASH_SEND), Button("Not now", Action.CRASH_DISMISS)))
            // SLEEP (the user's ruling 2026-12-05): what Sleep did while the lid was closed, with a one-press Play (the launcher's)
            i.sleepNote != null -> sleepPrompt(i.sleepNote, Button("Play", Action.PLAY, canPlay(i)))
            i.progress != null -> Prompt("progress", i.progress.title, i.progress.text, emptyList())
            // a region's build downloading or queued (the Menu's Switch): what it is, and the one way out (the old install is kept)
            i.regionSwitch != null && (i.updating || i.busy != null) -> Prompt("region", "Switching to ${i.regionSwitch}", "",
                listOf(Button(if (i.stopping) "Stopping..." else "Stop", Action.STOP_UPDATE, !i.stopping)))
            !i.folderFound || i.wrongGame -> Prompt("folder", "Where is WoW Forever?",
                if (i.wrongGame) "The folder ${i.path} holds ${i.product.ifEmpty { "another game" }}, not WoW Forever. Choose the WoW Forever folder: the one with .build.info and Data."
                else "Install it (250 MB now, up to 50 GB as you play), or choose the folder with .build.info and Data.",
                if (i.wrongGame) listOf(Button("Choose folder", Action.CHOOSE_FOLDER))
                else listOf(Button("Install directly", Action.INSTALL_GAME), Button("Choose folder", Action.CHOOSE_FOLDER)))
            // issues #8 / #9 (the user's pick): an out-of-date Data folder, said plainly; Play stays (it may still start)
            i.staleData != null && i.folderFound && !i.wrongGame && i.storage -> Prompt("stale", "Your game folder is out of date",
                i.staleData, listOf(Button("OK", Action.STALE_OK)))
            i.lowSpace != null && i.folderFound && !i.wrongGame && i.storage -> Prompt("space", "Storage is low", i.lowSpace,
                listOf(Button("OK", Action.SPACE_OK)))
            !i.storage -> Prompt("storage", "Allow file access",
                "Android needs \"All files access\" so the game and DS Forever can read the game folder.",
                listOf(Button("Open settings", Action.GRANT_STORAGE)))
            // #577: what the last Repair did, until OK (its own pop-up: the damaged-files one may come back under it)
            i.repairNote != null && i.busy == null -> Prompt("repair", "Repair game files", i.repairNote, listOf(Button("OK", Action.REPAIR_OK)))
            // #577: damaged game files: Repair first (it checks them and downloads the damaged ones again), Try again beside it
            i.art == Art.FAILED -> Prompt("art", "The game art couldn't be built",
                i.artWhy.ifEmpty { "The game files could not be read." },
                // #577 review: Try again waits too while Repair runs (an art run then would read the files the repair writes)
                if (i.repairable) listOf(Button("Repair files", Action.REPAIR_GAME, i.busy == null), Button("Try again", Action.RETRY_ART, i.busy == null))
                else listOf(Button("Try again", Action.RETRY_ART)))
            // before the client's pop-up: its "Play anyway" waits for this choice (canPlay)
            i.appUpdate != null -> Prompt("app", "DS Forever ${i.appUpdate} is out", "Update now, or later from this screen.",
                listOf(Button("Update", Action.UPDATE_APP, i.busy == null), Button("Later", Action.LATER_APP)))
            // 2026-11-07 (the user: "why are we even asking them if they want to update? they cant play without it just start the
            // update and remove the prompt"): the launcher starts it by itself (WoWForeverScreen); this only shows if it stopped
            i.gameOutdated != null -> Prompt("client", "Updating the game to ${i.gameOutdated}", "",
                listOf(Button("Try again", Action.UPDATE_GAME, i.busy == null)))
            // Tarnn's fork d1bbfb04 (2026-12-01): a failed check is never "up to date" (a build behind finds "No realms available"):
            // said, with Try again and Play anyway (the launch goes on with the build on disk)
            i.updateCheckFailed -> Prompt("checkfail", UPDATE_CHECK_FAILED, "",
                listOf(Button("Try again", Action.CHECK_UPDATE_AGAIN, i.busy == null), Button("Play anyway", Action.PLAY, canPlay(i))))
            i.reportSaved != null && (i.loginSaved || i.loginSkipped) -> Prompt("report", i.reportSaved,
                if ("was sent" in i.reportSaved) "Open the issue to see it." else "It is in Documents/DS Forever/reports. Open the GitHub issue to post it.",
                listOf(Button("Open GitHub issue", Action.REPORT_OPEN), Button("Dismiss", Action.REPORT_DISMISS)))
            !i.loginSaved && !i.loginSkipped -> Prompt("login", "Your Battle.net login",
                "Save it once and the game signs you in by itself. It stays encrypted on this device.",
                listOf(Button("Enter login", Action.ENTER_LOGIN), Button("Play without", Action.SKIP_LOGIN)))
            // the user, 2026-11-12: the Polestar quest guide, asked once (a title and two buttons: the terse rule); never holds Play.
            // Not answered: Polestar stays as it is (fetched ahead, not moved in) and the question comes back at the next start
            i.polestarAsk -> Prompt("polestar", PolestarGuide.TITLE, "",
                listOf(Button("Yes", Action.POLESTAR_YES), Button("No", Action.POLESTAR_NO)))
            else -> null
        }
        // the client prompt carries its own Play ("Play anyway"); everything else blocking hides behind a disabled Play
        val play = Button("Play", Action.PLAY, canPlay(i))
        val line = i.busy ?: when (i.art) {
            Art.RUNNING -> if (i.artWhat.startsWith(TablesProgress.PREFIX)) i.artWhat else "Preparing the game art: ${i.artPercent}%"
            Art.IDLE -> if (i.firstRun && i.folderFound) FIRST_RUN_LINE else if (i.folderFound) "Checking the game art" else ""
            else -> ""
        }.let { l ->
            when {
                l.isNotEmpty() || prompt != null -> l
                // UPTIME: before the 8 GB tip (a game that never gets past its login screen outweighs a smoother one)
                i.uptimeDays != null -> uptimeLine(i.uptimeDays)
                i.light8Tip && canPlay(i) -> PLAY_TIP_8GB
                else -> l
            }
        }
        return Screen(prompt, play, if (i.progress != null) "" else line, Button("Report a problem", Action.REPORT))
    }

    /**
     * M3: the game's login screen. The SAME buttons the whole time, until past the login screen (the user's ruling); only the headline
     * follows the sign-in. DS Forever never types the password (the user's standing rule): "Keyboard" toggles the
     * keyboard on the top screen for the user.
     */
    private fun signInPrompt(i: Inputs): Prompt? {
        // the headline only (the user after test6: "the context text in that window is unnecessary"); one short line on a refusal
        val (title, text) = when (i.signIn) {
            SignIn.NONE -> return null
            // the user after test10: "I only really want to see those buttons if the login fails" - nothing while it signs in
            SignIn.SIGNING -> return null
            // never "wrong password": test8 (2026-10-12 13:56) was a Battle.net security check (a captcha after many test sign-ins) with
            // the same traffic as test3's bad password, and nothing in the logs tells them apart yet
            SignIn.FAILED -> "Sign-in didn't work" to ""
            // a moment only: the game closes and starts again by itself; no buttons to press meanwhile
            SignIn.RESTARTING -> return Prompt("signin", "Restarting the game to sign in…", "", emptyList())
            SignIn.RESTART -> "The game didn't restart" to ""
            SignIn.TYPING -> "Type it on the game screen" to ""
            // the game asks for the Battle.net Authenticator code (its log's authenticatorRequired="true"; a player's report 2026-10-13:
            // the keyboard did not open): the keyboard opens by itself, and "Keyboard" brings it back if it is closed
            SignIn.AUTH -> return Prompt("signin", "Enter your authenticator code", SignInKeyboard.HINT, listOf(Button("Keyboard", Action.ENTER_ON_GAME)))
            // p-auth-keyboard: the traffic says "not signed in" before the log says why (a code box, or a refusal): neutral until it does
            SignIn.CHECK -> return Prompt("signin", "Type your authenticator code (or password) on the game screen", SignInKeyboard.HINT,
                listOf(Button("Keyboard", Action.ENTER_ON_GAME),
                Button(if (i.loginSaved) "Update login" else "Save login", Action.UPDATE_LOGIN)))
        }
        val buttons = buildList {
            if (i.signIn == SignIn.RESTART || i.restartOffered) add(Button("Restart the game to sign in", Action.RESTART_GAME))
            add(Button(if (i.loginSaved) "Update login" else "Save login", Action.UPDATE_LOGIN))
            // the user after test9: "I feel like it should just be 'Keyboard'" - it toggles the top screen's keyboard
            add(Button("Keyboard", Action.ENTER_ON_GAME))
        }
        return Prompt("signin", title, text, buttons)
    }

    fun checks(i: Inputs): List<Check> = buildList {
        if (i.installedExternal) add(Check("DS Forever: on the SD card - move it to internal storage", Mark.BAD))
        add(when {
            !i.folderFound -> Check("Game folder", Mark.WAIT)            // not an error: the setup asks, or is installing it (the user 2026-11-01)
            i.wrongGame -> Check("Game folder: ${i.product.ifEmpty { "another game" }}, not WoW Forever", Mark.BAD)
            !i.storage -> Check("Game folder: ${i.path} (needs file access)", Mark.BAD)
            else -> Check("Game folder: ${i.path}", Mark.OK)
        })
        if (i.staleData != null) add(Check("Game folder: its Data is out of date - copy it again from your PC", Mark.BAD))
        add(if (i.loginSaved) Check("Battle.net login: saved", Mark.OK) else Check("Battle.net login: not saved", Mark.WAIT))
        add(when (i.art) {
            Art.IDLE -> Check(if (i.firstRun && i.folderFound) "Game art: after the game's first run"
                else if (i.folderFound) "Game art: checking" else "Game art: waits for the game folder", Mark.WAIT)
            Art.RUNNING -> Check(if (i.artRebuild) "Game art: updating for the new game version: ${i.artPercent}%"
                else if (i.artWhat.startsWith(TablesProgress.PREFIX)) "Game art: ${i.artWhat}"
                else "Game art: ${i.artPercent}%${if (i.artWhat.isBlank()) "" else " (${i.artWhat})"}", Mark.WAIT)
            Art.READY -> Check("Game art: ready", Mark.OK)
            Art.FAILED -> Check("Game art: failed - ${i.artWhy.ifEmpty { "unknown reason" }}", Mark.BAD)
        })
        // the user's pick, 2026-11-16: the maps' own row right under the game art (it never holds Play: optional while they build)
        i.maps?.let { add(if (it) Check(MAPS_READY, Mark.OK, full = true) else Check(MAPS_WAIT, Mark.OPTIONAL, full = true)) }
        // 1545 (the user: "Why does the screen show addons complete while downloading addons?"): a package unpacking in the background
        // step, or a third-party add-on still on its way, is the row (all its words, its bar under it, never the tick); "installed"
        // only once every add-on wanted is in. The downloads never hold Play (canPlay / checksPass do not read them)
        val installing = i.dependencies?.takeIf { addonsMoving(it) }
        add(i.addonsProblem?.let { Check(it + (i.dependencies?.let { d -> "; $d" } ?: ""), Mark.BAD) }
            ?: installing?.let { Check(it, Mark.WAIT, full = true) }
            ?: i.addonsGet?.let { Check(addonsGetRow(it, canPlay(i)), Mark.WAIT, full = true) }
            ?: Check("Add-ons: ${if (i.addonsInstalled) "installed" else "installed with the first Play"}" +
                (i.dependencies?.let { "; $it" } ?: ""), if (i.addonsInstalled) Mark.OK else Mark.WAIT))
        // 2026-11-24 (the user: "show the bar and build on the first screen if people wait there"): it builds here now, so the row no
        // longer says it waits for the game to close
        i.indoor?.let { add(if (i.indoorDone) Check(indoorDoneRow(it), Mark.OK) else Check("$INDOOR_ROW: $it", Mark.OPTIONAL)) }
        i.client?.let { add(Check("Client build: $it", if (i.gameOutdated == null) Mark.OK else Mark.BAD)) }
            ?: run { if (i.updateCheckFailed) add(Check("Client build: update check failed", Mark.BAD)) }
        // the app's own update: optional, never a warning (an update waits for the player's press on the bottom screen)
        i.appLine?.let { add(Check(it, if (it.endsWith("up to date")) Mark.OK else Mark.OPTIONAL)) }
        // 2026-11-04: the icons are part of the art Play waits for (AllIconsStep before Play): their row waits, never "optional"
        i.iconsLine?.let { add(Check(it, if (it.endsWith("all icons ready")) Mark.OK else Mark.WAIT)) }
    }
}

package com.jrees.wowcompanion

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.json.JSONObject

/**
 * The bottom-screen companion.
 *
 *   adb shell am start --display 4 -n com.jrees.wowcompanion/.MainActivity
 *
 * ROOM WIRING lives here: the views, show() and handleMessage(). Room sessions add to those.
 *
 * INPUT does not: everything sent to the game goes through [GameInput] (hub session), and which
 * of the game's own UI elements are hidden from the top screen is [GameUi]'s business. The old
 * minimap contract (hidden at start, restored at stop, typed into chat) became the minimap's
 * Dynamic mode there: hidden while the Map room shows, by one tap, and only once the game is
 * provably in the world.
 */
/**
 * THE FEW ACTIVITY CALLS THE HOST NEEDS (the rooms refactor, S1, 2026-10-08; AGENT_LOG "the rooms refactor plan"). The app's MainActivity
 * implements it; the private launcher's bottom-screen Presentation implements it too (S2).
 */
interface HostShell {
    fun setHostContent(v: View)
    fun hostGone(): Boolean
    fun recreateHost()
    fun hostWindow(): android.view.Window?
    fun hostIntent(): Intent?
    fun startHostActivity(i: Intent)
    /** single screen mode's top window (fork/TopWindow: SingleShell), null = two screens (the bottom Presentation, the app's own
     *  MainActivity, Swap screens' activity: unchanged) */
    fun hostSingle(): SingleShell? = null
    /** THE BOTTOM SCREEN COMES STRAIGHT BACK (BottomSync, 2026-11-25): the launcher's bottom windows hand a host made again after a
     *  real rebuild the old host's snapshot (fresh, this game run), null = none (the app's own MainActivity, Swap screens: unchanged) */
    fun hostRestore(): BottomSync.Snapshot? = null
    /** one of our activities is over this window's display ([on]; CompanionHost.openOnBottom): the window hidden until it closes, by the
     *  window itself (the bottom Presentation: never shown while parked); false = not handled (the host sets its decor as before).
     *  [cls] the activity (round 2: the window stays hidden at a return only while that activity is still up) */
    fun hostHeld(on: Boolean, cls: Class<*>? = null): Boolean = false
}

/**
 * DS FOREVER'S WHOLE BOTTOM SCREEN (the rooms refactor, S1, 2026-10-08; the user: "(c) Rooms refactor", "(a) Short freeze"): every room,
 * Home, the wheels, the pause menu, the sign-in watcher and the document routes - MainActivity's former body, moved here UNCHANGED so
 * the app and the private launcher ("DS Forever Launcher") build the same thing. A Context itself (ContextWrapper over the Activity or the
 * Presentation's context), so every call it made as an Activity still works; the Activity-only ones go through [shell].
 * EVERY EDIT THAT USED TO GO TO MainActivity.kt GOES HERE (shared file: list it in AGENT_LOG first).
 */
class CompanionHost(base: Context, private val shell: HostShell) : ContextWrapper(base) {
    /**
     * WHAT THIS HOST AND ITS VIEWS LEFT IN THE PROCESS (HostEnds; HostsReleasedTest): the settings' and stores' listeners, the hooks on
     * the process-wide objects, the memory sources, the controller registrations, the sweep receiver - all taken off at [onDestroy], a
     * hook only while it is still this host's (a newer host's own is never touched)
     */
    internal val ends = HostEnds()

    /** SINGLE SCREEN MODE (SingleScreen, 2026-11-25): this host's top window over the game, null = two screens (every single-mode
     *  branch below is `single != null`: two screens run exactly as before) */
    private val single: SingleShell? = shell.hostSingle()

    private lateinit var content: FrameLayout
    /** THEMES (the user, 2026-11-12): a theme picked in Settings repaints the whole bottom screen at once (ThemeLive) */
    private var themeRoot: View? = null
    private val themeChanged: () -> Unit = {
        ui.post { themeRoot?.let { r -> ThemeLive.repaint((r.parent as? View) ?: r, Theme.prev, Theme.cur) } }
    }
    private lateinit var strip: Strip
    /** the status text lives in the Settings room now (user, 2026-09-28); every `status.text = ...` is unchanged */
    private val status = StatusLine

    private lateinit var mapView: MapView
    // the Map room, like the game's own world map (the user, 2026-10-07); Home keeps mapView as its module
    private lateinit var worldMapRoom: WorldMapRoomView
    private lateinit var questsView: QuestsView
    private lateinit var castView: CastView
    private lateinit var bagsView: BagsView
    private lateinit var chatView: ChatView
    /** the Character room (character session) */
    private lateinit var characterView: CharacterView
    private lateinit var settingsView: SettingsView
    /** the interrupt layer: an open NPC window takes the whole screen, over the rooms AND the strip */
    private lateinit var interactView: InteractView
    private lateinit var interactKb: ChatKeyboard
    /** the room's red combat cue (Home's): over the rooms only, while a room keeps the controller through a fight */
    private lateinit var roomCue: RoomCombatCue
    private lateinit var dialogView: DialogView
    private lateinit var settingsRoom: View
    /** the Settings room with its controller cursor (home session, LATER item 5; the guest "settings" of Quests.lua q6) */
    private lateinit var settings: SettingsRoom
    /** the pad as the quests documents publish it (the `qact` row carries the generic controller guests) */
    private var questsPad: org.json.JSONObject? = null
    /** capture v9: while a room holds through a fight, every leave the app starts goes through ONE secure leave cell (Home's) */
    private val fightLeave = FightLeave()
    /** combat_nav Step 3 (the user, 2026-11-11: "If I am in combat and press B I should be able to fully navigate everything like normal"):
     *  in a fight the pad follows what the bottom screen wants - ENTER when something of ours is up and the mode is "game", LEAVE at Home
     *  when it is "room" (Interact's doc.fightMode); it replaces SPEC_COMBAT 9 / 10's per-room enter tap and show()'s inline leave */
    private val padOwner = PadOwnerSync()
    private val padOwnerTick = object : Runnable {
        override fun run() { if (shell.hostGone()) return; padOwnerStep(); if (padOwner.mode != null) ui.postDelayed(this, PAD_OWNER_TICK_MS) }
    }
    private lateinit var gameMenuLock: GameMenuLock
    /** the capture ids of the room the app last left by its own show(), and when (uptime ms): HomeBack.isOwnLeave */
    private var leftIds: Set<String> = emptySet()
    private var leftAt = 0L
    /** the page the bottom screen rests on (home session); it borrows mapView and castView while it shows */
    private lateinit var homeView: HomeView
    /** the start screen (UI Art): over the rooms and the bar until the game has answered */
    private lateinit var startView: StartView
    /** the consumables radial (D-pad UP, Home): over the rooms and the bar, under the NPC windows and the dialogs */
    private lateinit var radialView: HomeRadialView
    /** the radial pause menu (the user 2026-10-08: Start on Home; HomePauseView) */
    private lateinit var pauseView: HomePauseView
    /** the TARGET radial (Y out of a fight with a target; PadMap m101 / Quests q51) */
    private lateinit var targetRadial: TargetRadialView
    private lateinit var targetRadialKb: ChatKeyboard
    /** 1.0.18: LB held on Home pictures the game's party targeting (LbPartyView) */
    private lateinit var lbView: LbPartyView
    private fun tradOpen() = ::targetRadial.isInitialized && targetRadial.isOpen
    /** Bags' pin picker (the radial's "+"), hung over the room; Home's radial drives it */
    private lateinit var pinPicker: BagsPinPicker
    // our own Battle.net sign-in (LATER 29): the prompt, the login screen's watcher, and the line the start screen showed before it
    private lateinit var loginPrompt: HomeLoginPrompt
    /** the launcher's setup on the bottom screen (Track C): Play + one pop-up at a time ([SetupBridge]) */
    private lateinit var setupPanel: SetupPanel
    /** the start-up chooser (Local / Streaming, S1 of the streaming phase) and Streaming's placeholder page: over the setup */
    private lateinit var chooserPanel: ChooserPanel
    private lateinit var loginWatch: HomeLoginWatch
    private var lineBeforeLogin: String? = null
    private var loginPadHeld = 0
    // the self-setup (Home, 2026-10-02): its screen over everything, its root runner, and whether the user said Not now this run
    private lateinit var setupView: SetupView
    private lateinit var setupRunner: SetupRunner
    private var setupDeclined = false
    private var setupBusy = false
    /** the Social room (social session): party / raid, friends, ignore, guild, Who */
    private lateinit var socialView: SocialView
    /** the addon's count of the game's own social windows opened; -1 until the first document (no room jumps at start) */
    private var socialOpenN = -1
    private var questWinN = 0          // Quests.lua q25's questwin n (it grows across game reloads: seeded from the server's second)
    /** the Group Finder room (groupfinder session): the game's Looking For Group board */
    private lateinit var groupFinderView: GroupFinderView
    /** the game's own LFG window was open at the last `gf` document; null until the first (no room jump at start) */
    private var gfWin: Boolean? = null
    /** the Spellbook room (spells session), and what it brings over the whole screen (the Bind box) */
    private lateinit var spellbookView: SpellbookView
    // the CONTROLLER ROOM (spells session's view; Home hosts it in Chat's old spot on the bar, 2026-10-05)
    private lateinit var controllerView: ControllerView
    private lateinit var spellsOverlay: SpellsOverlay
    private var spellsPad: JSONObject? = null
    // the user's "Both" ruling after test20: the In-combat backup and the clean exit
    private lateinit var combatKeep: CombatKeepHost
    private var lastBook: SpellsModel.Book? = null
    /** the key's source last logged (KeyPick.diagLine: "character key: <source>, realm ..., hint ..., ..."; words and counts only,
     *  never a name, a realm or a GUID) */
    private var realmSourceTold: String? = null
    /** the character keys whose app preferences were folded this app life (RealmFix.foldPrefs: once each) */
    private val prefsFolded = HashSet<String>()

    /**
     * the k6 review (item 8): the app's own per-character choices a realm-less session left under "Name-" fold into [ck] once per app
     * life, before the stores below read them (the real key wins; a choice it lacks takes the orphan's; what goes is kept first in
     * realm_fix_bak). Counts only in the log.
     */
    private fun foldPrefOrphans(ck: String) {
        if (!prefsFolded.add(ck)) return
        // the k6 review round 2 (item A): nothing to fold = no census asked; then only when the WHOLE device holds the name under ck's
        // realm alone (RealmFix.Census): a same-name character on another realm never takes the hunter's orphans of a file
        val files = RealmFix.PREF_FILES.associateWith { getSharedPreferences(it, MODE_PRIVATE) }
        if (files.values.all { p -> runCatching { RealmFix.prefPlan(p.all, ck).empty }.getOrDefault(true) }) return
        val c = RealmFix.censusOf(ck)
        if (!RealmFix.foldOk(ck, c)) { Log.i("WCSETUP", "app preferences: orphan keys left as they are (this name is not known under this realm alone)"); return }
        val bak = getSharedPreferences(RealmFix.PREF_BAK, MODE_PRIVATE)
        var a = 0; var d = 0
        for ((f, p) in files) runCatching {
            val (x, y) = RealmFix.foldPrefs(p, f, ck, bak, System.currentTimeMillis(), c)
            a += x; d += y
        }
        if (a + d > 0) Log.i("WCSETUP", "app preferences: orphan keys folded ($a into the real key, $d dropped)")
    }

    /**
     * the k6 review round 2 (items A-C): what this device holds of [real]'s name (RealmFix.Census): our saved tables (both kept copies
     * and both game files, realmOf with them), every per-character preference file (and the radials' kept owner), the three JSON
     * stores, the In-combat backup files' names, the keys seen live this app life. Read only; never logged.
     */
    private fun realmCensus(real: String): RealmFix.Census {
        val kd = svKeptDir()
        val prefKeys = RealmFix.PREF_FILES.map { getSharedPreferences(it, MODE_PRIVATE).all.keys } +
            listOf(listOfNotNull(getSharedPreferences("wc_radial", MODE_PRIVATE).getString("who", null)))
        val jsons = RealmFix.JSON_STORES.map { f ->
            runCatching { org.json.JSONObject(getSharedPreferences(f, MODE_PRIVATE).getString("all", null) ?: "{}") }.getOrDefault(org.json.JSONObject())
        }
        val combat = java.io.File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "DS Forever/combat")
            .listFiles()?.filter { it.isFile }?.map { it.name }.orEmpty()
        // the k6 review round 3 (item 2): the class playing now, when the current padmap is [real]'s (never logged)
        val playing = lastPadMap?.dpad?.takeIf { d -> CharKey.of(d.name, d.realm) == real }?.cls
        return RealmFix.censusFrom(real, SvKeep.tables(kd), prefKeys, jsons, combat, playing)
    }
    /** m62: the latest padmap (Settings' Smart Y section reads its Smart buffs) */
    private var lastPadMap: PadMapModel.Map? = null

    /** General > Reset: the character playing now, else the one the radials' kept lists last belonged to (the game not up yet) */
    private fun resetWho(): String? = GameUi.character?.takeIf { ResetPlan.isCharKey(it) }
        ?: getSharedPreferences("wc_radial", MODE_PRIVATE).getString("who", null)?.takeIf { ResetPlan.isCharKey(it) }

    private val resetRun by lazy {
        ResetRun({ getSharedPreferences(it, MODE_PRIVATE) }, svKeptDir(),
            java.io.File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "DS Forever/combat")) { Log.i("WCSETUP", it) }
    }
    private val resetFlow by lazy {
        ResetFlow(
            live = { LauncherHooks.gameUp() && GameInput.live() },
            gameUp = { LauncherHooks.gameUp() },
            tap = { col -> TapBridge.tap(this, questsPad, HomePauseModel.ROW, col) { why -> Log.i("WCSETUP", "settings reset: tap refused ($why)") } },
            apply = { b, all -> resetApply(b, all) },
            reload = { if (GameInput.reload()) reloadStarted() },
            clock = { SystemClock.elapsedRealtime() },
            log = { Log.i("WCSETUP", it) })
    }

    /** the app's half of a reset, then every room reads its values again */
    private fun resetApply(b: ResetPlan.Button, all: Boolean): ResetRun.Result {
        val who = resetWho()
        // the Thor's own game runs only in Local (streaming, the PC's does: the Thor's Config.wtf can be written now)
        val localGame = LauncherHooks.gameUp() && PlayModes.current != PlayMode.STREAM
        val kinds = b.kinds
        // movable Home fix round 1: a Layouts reset ends edit mode - open or parked by the Settings room - with nothing more written, so
        // no write of its puts the pre-reset record back. Fix round 2: BEFORE the reset touches the prefs
        if (ResetPlan.Kind.LAYOUTS in kinds && ::homeView.isInitialized) homeView.editCancel()
        val r = resetRun.run(b, who, all, localGame)
        if (ResetPlan.Kind.SETTINGS in kinds) { Theme.use("classic"); Tr.setChoice(this, "auto"); Settings.resetDone(); FrameGen.resetDone(); CastSettings.resetDone() }
        HomeSettings.resetDone(ResetPlan.Kind.LAYOUTS in kinds); GameUi.resetDone()
        if (ResetPlan.Kind.SKILLS in kinds) { RadialMeta.reload(); if (::combatKeep.isInitialized) combatKeep.resetDone(if (all) null else who) }
        if (ResetPlan.Kind.LAYOUTS in kinds && ::settings.isInitialized) settings.homeSection.dpadChanged()
        return r
    }
    private var lastGameMenu: JSONObject? = null
    private var lastAddonAt = 0L
    private var gmAckAt = 0L          // the game menu row's last answer (Radial.lua r12 "gmack") and its cell
    private var gmAckCol = -1
    private var cleanExitWaiting = false   // a clean exit waits for the game: its answers are copied to WCSETUP
    private var lastCountLogged = ""
    private var gmCancelAt = 0L       // issue 644: the game's own logout / quit countdown cancelled (Radial "gamemenu" ended = cancelled)
    private var gmRefused: String? = null  // the game's own refusal of the Exit tap (Radial gm2), during a clean exit's wait
    // SvKeep (the user's pick after test22): our tables confirmed this run (a non-empty first word, or the player changed a setting)
    private val svArmed = HashSet<String>()
    private val svSeen = HashSet<String>()                              // the run's FIRST word per table decides (a partial restore later must not)
    private var svRun = Long.MIN_VALUE
    private val SV_PLAYER_OPS = setOf("combat", "cface", "uncombat", "uncface", "clear", "command", "spell", "move", "bind", "rspell", "rankup")
    private fun svKeptDir() = java.io.File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "DS Forever/settings")
    /** the Professions room (professions session): the book of cards and a crafting page per profession */
    private lateinit var professionsView: ProfessionsView
    /** the Calendar room (calendar session): the game's month calendar, look and answer */
    private lateinit var calendarView: CalendarView
    /** the Macros room (Spells s10; the user, 2026-11-13: "start building a macro room ... Use the room slot for macros") */
    private lateinit var macrosView: MacrosView
    /** the Collections room (feat/collections-room; the user, 2026-12-08: "We need to develope the collection and legacy talent pages.") */
    private lateinit var collectionsView: CollectionsView
    /** the game's own calendar window was open at the last `calendar` document; null until the first (no room jump at start) */
    private var calWin: Boolean? = null
    /** the game's own macro window open at the last macros document (D2: its OPENING brings the Macros room up) */
    private var macWin: Boolean? = null
    /** the Talents room (spells session): its OWN room on the bar (the user 2026-09-30: "replace it with a button for the talents") */
    private lateinit var talentsView: TalentsView
    /** feat/legacy-room: the Legacy room (the Spells guest's Legacy page, Book b104) and the add-on's last `legacy` document */
    private lateinit var legacyView: LegacyView
    private var lastLegacy: LegacyModel.Room? = null
    /** the test build's first-run probe went out this run (LegacyModel.probeDue) */
    private var legacyProbeAsked = false
    /** the bar selector (home session, LATER item 7): Select puts a controller cursor on the bar */
    private lateinit var barSelect: HomeBarSelect

    private var tail: LogSource? = null
    /** WoW Forever as GameLocator found it on this device (the log, the setup's folders); set once at start */
    @Volatile private var game: GameLocator.Found? = null
        set(v) { field = v; if (::setupRunner.isInitialized) setupRunner.wowForever = v }
    private val ui = Handler(Looper.getMainLooper())
    /** issues #243 #262 #263 #264: a world map built while this host is up is read by the Map room then (it read the art at start) */
    private val mapArtDone: (String) -> Unit = { id ->
        if (id == "worldmap") ui.post { if (::worldMapRoom.isInitialized) worldMapRoom.reloadArtIfMissing() }
        // the 1613 runtime split: the dungeons' names read from the player's game files: the Map room's atlas joins them now
        if (id == DungeonAtlasStep.ID) ui.post { if (::worldMapRoom.isInitialized) worldMapRoom.reloadAtlas() }
        // 1616: the game's own dungeon maps were made: the Dungeons page draws them now
        if (id == DungeonMapStep.ID) ui.post { if (::worldMapRoom.isInitialized) worldMapRoom.reloadAtlas() }
    }
    /** the art step's state in DiagLog (named: the review - an anonymous one was never let go, and held every host made again) */
    private val artStateLog: (ArtHarvest.State) -> Unit = { s ->
        val kind = s.javaClass.simpleName + ((s as? ArtHarvest.State.Failed)?.let { ": ${it.why}" } ?: "")
        if (kind != lastArtKind) { lastArtKind = kind; DiagLog.event("art", kind) }
    }
    private val iconArtState: (ArtHarvest.State) -> Unit = { state ->
        ui.post {
            if (state is ArtHarvest.State.Ready) {
                fun redraw(view: View) {
                    view.invalidate()
                    if (view is ViewGroup) for (i in 0 until view.childCount) redraw(view.getChildAt(i))
                }
                shell.hostWindow()?.decorView?.let { redraw(it) }
            } else if (state is ArtHarvest.State.Failed && ::startView.isInitialized) {
                // p-build-tables-blocks-keyboard (a player, 2026-10-14: an art table error on the bottom screen at the login screen and
                // no keyboard "by any method"): with the game up, the art's failure NEVER takes the bottom screen, its start view or
                // its line; the sign-in and its Keyboard always stay reachable. It shows in Settings' status line and is retried at
                // the next start. Before Play (no game) the start screen says it, as before.
                if (LauncherHooks.gameUp()) {
                    status.text = "Game art: ${state.why}".take(110)
                    Log.w("WCHARVEST", "art failed with the game up (not shown over the sign-in): ${state.why}")
                } else {
                    startView.line = state.why
                    startView.visibility = View.VISIBLE
                    startView.invalidate()
                }
            }
        }
    }
    private var lastMapAt = 0L
    private var lastMap: JSONObject? = null
    private var room = Room.HOME
    private var enterProfessions = false
    /** the last `prof` document was CURRENT (not replayed from the backlog); the room follows the game only between two of these */
    private var profCurrent = false

    /** this instance only shows [unpackFirst]: nothing of the normal start exists, so onStart / onStop leave it all alone
     *  (2026-10-03, the share test on the Thor: onStart's barSelect crashed every fresh install before the unpack screen) */
    private var unpacking = false

    /**
     * Settings > Frame generation > Choose: FrameGenPickActivity on THIS context's display (the bottom screen), so the game's window on
     * the top screen is never covered. A Presentation is a system window and stands OVER the activities of its display: while the
     * picker is up, this window is hidden (GONE: no touches, the picker shows), and it comes back when the picker closes
     * (FrameGen.onPickerClosed). If the bottom display refuses the launch, the picker opens where Android puts it and nothing is hidden.
     */
    private fun openDllPicker() { openOnBottom(FrameGenPickActivity::class.java, "FrameGen") { FrameGen.onPickerClosed = it } }

    /**
     * Settings / the setup screen > "Send a problem report" (board f-problem-report): the report PAGE inside the bottom screen (the
     * user: "part of the bottom app UI instead of tabbing out"), typing with Chat's keyboard. [sendNow] = Settings' "Send report" while
     * recording. In the game the page opens over the Settings room, which holds the controller (its guest pad passes each press).
     */
    private lateinit var reportPage: ReportPage
    private lateinit var pathReview: SafePathReview
    /** the top-screen layout editor's page (stage 1; the user, 2026-11-16: "we need to make a way to basically edit the UI locations on
     *  the top screen from our UI menu"): over the Settings room (the bar below it), opened by Top screen > Layout > Edit layout */
    private lateinit var layoutPage: LayoutView

    /**
     * The Stream settings band opened where the room cannot hold the pad through the game (the waiting screen covers the rooms: the PC's
     * WoW is not in the world yet, or no stream runs): the waiting screen steps aside while the band is open, the stream's top screen
     * hands every press to the room ([SetupBridge.streamPadHolds]; nothing reaches the PC) and the room taps nothing in the game
     * ([SettingsPad.direct]). The band closed (B, a tap, the tab, another room): the waiting screen and the room shown before come back.
     */
    private var streamLift = false
    private var streamLiftFrom: Room? = null
    private var streamLiftCover = false

    private fun openStreamSettings() {
        if (SetupBridge.streamSettings == null) return
        val covered = ::startView.isInitialized && startView.visibility == View.VISIBLE
        if (!streamLift && (covered || !LauncherHooks.gameUp())) {
            streamLift = true; streamLiftFrom = room; streamLiftCover = covered
            settings.pad.direct = true                    // before the room's entry: its hold tap never reaches the game
            if (covered) { startView.menuOpen = false; startView.visibility = View.GONE }
            DiagLog.event("stream", "settings over the waiting screen")
        }
        if (room != Room.SETTINGS) show(Room.SETTINGS)
        if (!settings.openStreamSettings()) streamLiftEnd()
    }

    private fun streamLiftEnd() {
        if (!streamLift) return
        streamLift = false
        val from = streamLiftFrom
        streamLiftFrom = null
        if (room == Room.SETTINGS && from != null && from != Room.SETTINGS) show(from)
        settings.pad.direct = false
        // the waiting screen again, unless the game reached the world meanwhile (its first current document cleared [streamLiftCover])
        if (streamLiftCover && ::startView.isInitialized) startView.visibility = View.VISIBLE
        streamLiftCover = false
    }

    private fun openReport(sendNow: Boolean = false) {
        if (!::reportPage.isInitialized) return
        DiagLog.event("report", if (sendNow) "send now (from Settings, recording)" else "report page opened")
        // issue #215 (diagnostics only): what the bottom screen showed when the player chose to report, before Settings covers it
        StartupDiag.bottomAtReport = System.currentTimeMillis() to runCatching { bottomState(atReport = true) }.getOrElse { "(could not be read: ${it.javaClass.simpleName})" }
        if (LauncherHooks.gameUp() && room != Room.SETTINGS) show(Room.SETTINGS)
        reportPage.open(sendNow)
    }

    /** GitHub's pre-filled issue in the browser, on the TOP screen (a browser on the bottom one would sit under this window; #232: the
     *  game's screen, the second one with Swap screens in use) */
    private fun openUrlOnTop(url: String): Boolean = runCatching {
        startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            android.app.ActivityOptions.makeBasic().setLaunchDisplayId(ScreenSwap.gameDisplay).toBundle())
    }.onFailure { android.util.Log.w("WCREPORT", "browser: ${it.message}") }.isSuccess

    /**
     * SEND REPORT (the user after batch16: Send was "stuck" on Making the report; now it "should close this menu and take the player
     * back home with a notice"): Home, the notice "Compiling your report…", the report built and saved OFF the main thread, then
     * "Report ready" (Open issue / OK) or "Couldn't save the report: <why>" (OK). A watchdog ends a build that takes longer than
     * [REPORT_TIMEOUT_MS]. The saved report also leaves Settings' note until its issue is opened or the note dismissed.
     */
    private lateinit var reportNotice: ReportNotice
    private var reportGen = 0
    private val REPORT_TIMEOUT_MS = 45_000L

    private fun sendReport(words: String) {
        if (!::reportNotice.isInitialized) { if (ReportFlow.description.isBlank()) ReportFlow.description = words; return }   // (issue 605: kept)
        val gen = ++reportGen
        if (LauncherHooks.gameUp() && room != Room.HOME) show(Room.HOME)
        noticeShow(ReportNotice.State.Compiling)
        DiagLog.event("report", "send: compiling")
        val app = applicationContext
        val upload = ReportUpload.enabled
        Thread({
            // always saved first (a failed send keeps it); then, with a receiver in this build, sent (the user's in-game upload)
            val res = runCatching {
                val r = ProblemReport.collect(app, words)
                val f = ProblemReport.saveOrWhy(app, r).getOrThrow()
                Triple(r, f, ProblemReport.issueUrl(r, words, ProblemReport.facts(app), f.path, Redact.names()))
            }
            val sent = res.getOrNull()?.takeIf { upload }?.let { (r, _, _) ->
                ui.post { if (gen == reportGen) noticeShow(ReportNotice.State.Sending) }
                ReportUpload.send(ReportUpload.request(r, words, ProblemReport.facts(app), DiagLog.lines(ProblemReport.WINDOW_MS)
                    .any { it.contains("report: recording started") }))
            }
            ui.post {
                if (gen != reportGen || shell.hostGone()) return@post
                res.onSuccess { (_, f, url) ->
                    ReportFlow.description = ""
                    when {
                        sent == null -> {
                            ReportFlow.markSaved(f.path, System.currentTimeMillis(), url)
                            noticeShow(ReportNotice.State.Ready(f.path, url)); DiagLog.event("report", "send: saved")
                        }
                        sent.isSuccess -> sent.getOrThrow().let { s ->
                            ReportFlow.clearPending()
                            noticeShow(ReportNotice.State.Sent(s.number, s.url)); DiagLog.event("report", "send: sent as issue #${s.number}")
                        }
                        else -> {
                            val why = sent.exceptionOrNull()?.message ?: "unknown reason"
                            ReportFlow.markSaved(f.path, System.currentTimeMillis(), url)
                            noticeShow(ReportNotice.State.SendFailed(why, f.path, url)); DiagLog.event("report", "send: not sent ($why), saved")
                        }
                    }
                }.onFailure { e ->
                    // issue 605: nothing was saved, so the words go back as the draft (unless the player has written a new one since)
                    if (ReportFlow.description.isBlank()) ReportFlow.description = words
                    noticeShow(ReportNotice.State.Failed(e.message ?: e.javaClass.simpleName))
                    DiagLog.event("report", "send: failed (${e.message})")
                }
            }
        }, "report-send").start()
        ui.postDelayed({
            if (gen == reportGen && (reportNotice.state == ReportNotice.State.Compiling || reportNotice.state == ReportNotice.State.Sending)) {
                reportGen++
                if (ReportFlow.description.isBlank()) ReportFlow.description = words      // issue 605: the words kept for a new try
                noticeShow(ReportNotice.State.Failed("it took more than ${REPORT_TIMEOUT_MS / 1000} s; try again, or send the files in Documents/DS Forever/logs"))
                DiagLog.event("report", "send: timed out")
            }
        }, if (ReportUpload.enabled) REPORT_TIMEOUT_MS * 2 else REPORT_TIMEOUT_MS)
    }

    /** the launcher's restart from Settings (and its Restart anyway, #576): Home first, the start screen's notice, the restart */
    private var restartFromSettings: () -> Unit = {}
    /** issue 585: what the downloading card's Restart anyway restarts for ([restartAskFirst]: a saved login's restart, the Browser
     *  login offer's); null = Settings' own ([restartFromSettings]) */
    private var restartAskThen: (() -> Unit)? = null

    /** PadLayerNote's per-character memory: prefs `padnote`, "bars.<character key>" = the two values last seen ("st=3;ps=1") */
    private val padNoteStore: PadLayerNote.Store by lazy {
        val p = getSharedPreferences("padnote", MODE_PRIVATE)
        object : PadLayerNote.Store {
            override fun get(who: String): String? = p.getString("bars.$who", null)
            override fun put(who: String, memo: String) { p.edit().putString("bars.$who", memo).apply() }
        }
    }

    /** a current hud document's `bars` (ActionBar's read-only Stance / Possess Bar values): a change onto LT / RT is Home's note, once */
    private fun padLayerNote(bars: JSONObject, docName: String?) {
        val who = PadLayerNote.whoFor(GameUi.character, docName)            // the review: only the document's own character
        val notes = runCatching { PadLayerNote.onBars(padNoteStore, who, bars) }.getOrDefault(emptyList())
        for (w in notes) {
            val l = PadLayerNote.logLine(w)
            Log.i("WCSETUP", l); DiagLog.event("pad", l)
            ui.post { if (!singleNote(w)) homeView.padNote(w) }
        }
    }

    private fun noticeShow(s: ReportNotice.State) {
        reportNotice.show(s)
        SetupBridge.noticeAsking = reportNotice.asking
    }

    /** Home's pad copy to the notice while it asks (A / B / left / right); true = taken */
    private fun noticePad(down: Int): Boolean {
        if (!::reportNotice.isInitialized || !reportNotice.asking) return false
        val k = when {
            PadInput.isHeld(down, PadInput.SLOT_FACE_BOTTOM) -> "PAD1"
            PadInput.isHeld(down, PadInput.SLOT_FACE_RIGHT) -> "PAD2"
            PadInput.isHeld(down, PadInput.SLOT_DPAD_LEFT) -> "PADDLEFT"
            PadInput.isHeld(down, PadInput.SLOT_DPAD_RIGHT) -> "PADDRIGHT"
            else -> return false
        }
        return reportNotice.padKey(k)
    }

    /** the note of a report saved by itself > Open GitHub issue: the browser, then the note goes */
    private fun openSavedReport() {
        val saved = ReportFlow.pending ?: return
        if (openUrlOnTop(saved.url)) { ReportFlow.clearPending(); DiagLog.event("report", "saved report's issue opened") }
    }

    /**
     * One of our activities on THIS context's display (the bottom screen), so the game's window on the top screen is never covered. A
     * Presentation is a system window over its display's activities: while the activity is up, this window is hidden (GONE), and it
     * comes back when the activity closes ([setClosed]'s hook). Refused on the bottom display: where Android puts it, nothing hidden.
     * True = it is up on the bottom screen and this window hidden until it closes (voice: its buttons are the activity's meanwhile).
     */
    private fun openOnBottom(cls: Class<*>, tag: String, setClosed: ((() -> Unit)?) -> Unit): Boolean {
        singleOpenOnBottom(cls, tag, setClosed)?.let { return it }
        val i = android.content.Intent(this, cls).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val displayId = runCatching {
            (getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.displayId
        }.getOrNull()
        val decor = shell.hostWindow()?.decorView
        // the review: through the window when it can (the bottom Presentation: a PARKED one stays hidden whatever the activity does, and
        // its return keeps it hidden while the activity is still over it); else this window's decor as before
        fun hide(on: Boolean) { if (!shell.hostHeld(on, cls)) decor?.visibility = if (on) View.GONE else View.VISIBLE }
        setClosed { ui.post { hide(false); setClosed(null) } }
        val onBottom = displayId != null && runCatching {
            startActivity(i, android.app.ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle())
        }.onFailure { android.util.Log.w(tag, "${cls.simpleName} on display $displayId: ${it.message}") }.isSuccess
        if (onBottom) {
            hide(true)
            android.util.Log.i(tag, "${cls.simpleName} on display $displayId; the bottom window hidden until it closes")
        } else {
            setClosed(null)
            runCatching { shell.startHostActivity(i) }.onFailure { android.util.Log.w(tag, "${cls.simpleName}: ${it.message}") }
        }
        return onBottom && decor != null
    }

    /** "● REC 3:12 · Stop" over every room while Record 5 minutes runs (board f-problem-report); a tap stops it */
    private lateinit var recIndicator: android.widget.TextView
    private var lastArtKind = ""
    private val recTick = object : Runnable {
        override fun run() {
            if (shell.hostGone() || !::recIndicator.isInitialized) return
            val on = DiagLog.recording()
            if (on) {
                val left = DiagLog.recordLeftMs() / 1000
                recIndicator.text = "\u25CF REC %d:%02d  \u00B7  Stop".format(left / 60, left % 60)
                if (!hitchOn) { hitchOn = true; lastFrameNs = 0L; android.view.Choreographer.getInstance().postFrameCallback(hitch) }
            } else DiagLog.checkEnd()
            recIndicator.visibility = if (on) View.VISIBLE else View.GONE
            if (::settingsView.isInitialized) settingsView.invalidate()
            if (++newSpellTick % 5 == 0) newSpellAsk()                    // f-new-spell-prompt: a fight ended, a window closed
            ui.postDelayed(this, 1000)
        }
    }

    /** while recording: a bottom-screen frame later than [HITCH_MS] is logged with its time (cheap: one callback per frame, 5 minutes) */
    private var hitchOn = false
    private var lastFrameNs = 0L
    private val hitch = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(t: Long) {
            if (!DiagLog.recording()) { hitchOn = false; return }
            if (lastFrameNs != 0L) {
                val ms = (t - lastFrameNs) / 1_000_000
                if (ms >= HITCH_MS) DiagLog.event("hitch", "bottom screen frame $ms ms (room ${room.name.lowercase()}, game up ${LauncherHooks.gameUp()})")
            }
            lastFrameNs = t
            android.view.Choreographer.getInstance().postFrameCallback(this)
        }
    }
    private val HITCH_MS = 100L

    fun onCreate(savedInstanceState: Bundle?) {
        live++
        // the problem report's own log (board f-problem-report): DS Forever's events, never a login, names only to hide them
        DiagLog.init(this)
        Tr.init(this)                              // 2026-11-07: Spanish / French (the Thor's language, or Settings > System > Language)
        DataStaleness.init(this)                   // issues #8 / #9: is the game folder's Data the build's?
        DesktopAddons.init(this)                   // issue 453: the bundled add-ons' tags (PadMap, ActionBar), to know older PC add-ons
        if (LauncherHooks.pkg != null && !LauncherHooks.gameUp()) GameLife.launcherBack()     // issue #12
        DiagLog.event("app", "bottom screen up (inside the launcher: ${LauncherHooks.pkg != null})")
        // BottomSync: a host that comes never finds the taps held by a parked one (GameInput.away); the reader's latest documents are
        // kept inside the launcher only (DocMemory: memory only, capped), and a host made again takes the old one's snapshot
        GameInput.away = false
        DocMemory.on = LauncherHooks.pkg != null && PlayModes.current != PlayMode.STREAM
        DocMemory.shared.capBytes = if (runCatching { DeviceTier.light8() }.getOrDefault(false)) DocMemory.CAP_LIGHT8 else DocMemory.CAP_BYTES
        MemWatch.source8("docmemory") { DocMemory.shared.bytes }           // the review: on Light 8's memory line (D5 sees it)
        // (round 2: a launcher host made after a comeback path closed the window is a rebuild in the report, with or without a snapshot -
        // never the single screen switch, Streaming's host or Swap screens' return: BottomSync.expectRebuild)
        restored = shell.hostRestore(); if (LauncherHooks.pkg != null) rebuildMark = BottomSync.hostMade(restored)
        ArtHarvest.onState(artStateLog)
        ArtHarvest.init(this)                     // the harvested art folder, before any view reads a picture (the art harvest, phase 1)
        ArtHarvest.onState(iconArtState)
        // interiors (Track C): the optional background bake starts with the companion (if it is not running already: it outlives this
        // host, #568); it waits out the game's own start
        IndoorSchedulerStep.factory = IndoorGenerator.Factory { game ->
            game.loadClientKeys()
            NativeIndoorGenerator.factory.open(game)
        }
        IndoorSchedulerStep.companionUp(this)
        // the native sign-in's crash backstop: a login.txt left by an EARLIER process goes; never this run's (the launcher may auto-start
        // the game before this host exists, and the host is rebuilt on every resume)
        if (LauncherHooks.pkg != null && !NativeLogin.active) NativeLogin.clear(this)
        // THE PRIVATE SHARE'S PICTURES (RuntimeArt): copied out once, BEFORE anything loads a picture - the readers remember a miss
        if (RuntimeArt.needed(this)) { unpacking = true; unpackFirst(); return }
        Settings.init(this)
        // the k6 review (item 8): what a fold of the app's own per-character stores takes out is kept first (realm_fix_bak, 2 per store)
        RealmFix.keepRemoved = { file, real, removed ->
            runCatching { RealmFix.keepIn(getSharedPreferences(RealmFix.PREF_BAK, MODE_PRIVATE), file, real, removed, System.currentTimeMillis()) }
                .getOrDefault(false)
        }
        ends.own(RealmFix::keepRemoved, null)
        // the k6 review round 2 (items A-C): every fold asks the whole device whether the name is under one realm only
        RealmFix.census = { real -> realmCensus(real) }
        ends.own(RealmFix::census, null)
        Theme.init(this)                     // the saved theme (Settings > System > Theme), before any view copies a colour
        GameUi.init(this)
        PolestarQol.init(this)
        GameInput.onStatus = { s -> ui.post { status.text = s.take(110) } }
        ends.own(GameInput::onStatus, {})
        // NOTE: do NOT set FLAG_NOT_FOCUSABLE. It leaves display 4 with no focused window, so
        // the first touch waits 5 s for a focus target and the system ANRs us at 0% CPU. This
        // device has per-display focus, so holding focus here does not take it from the game.
        shell.hostWindow()?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            ThemeLive.bg(this, Tok.INK)
        }
        themeRoot = root
        roomsRoot = root                                         // single screen mode: the rooms column shows only with a room / Home's glance
        Theme.onChange(themeChanged)
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        strip = Strip(this) { pick -> if (pick == Room.HOME) swirlTouched() else pickRoom(pick) }
        // the bar is Strip.BAR high; Home stands Strip.RISE over the room above it, so the strip overlaps the room by that much.
        // MOVABLE HOME P4 (SPEC section 8, "Hide gives Home 34 px (Home only; every other room keeps 935 by ruling)"): the bar also lies
        // over the content's bottom TRACKS px - the XP track's place. Every room keeps its 935 (a bottom margin of TRACKS, below); Home's
        // view reaches under the track and lays its frame above it (HomeView.trackInset) unless the record hides the track on Home
        root.addView(strip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Strip.HEIGHT)
            .apply { topMargin = -Strip.RISE - Strip.TRACKS })
        // the tracking bar in the bottom bar (UI Art's glue, listed in AGENT_LOG e8f3d1c): the numbers stay in the Character room
        ends.add(CharacterBars.listen {
            strip.xp = CharacterBars.xp?.takeIf { it.show }?.let { Strip.Track(if (it.rested) "rested" else "xp", it.fill, if (it.rest > 0) it.restReach else 0f) }
            strip.reputation = CharacterBars.watch?.let { Strip.Track(when (it.colour) { "1", "2" -> "red"; "3" -> "orange"; "4" -> "yellow"; "blue" -> "blue"; else -> "green" }, it.fill) }
        })

        mapView = MapView(this)
        worldMapRoom = WorldMapRoomView(this).apply { loadArt() }
        ArtHarvest.onStepDone(mapArtDone)
        questsView = QuestsView(this,
            where = { lastMap },
            // TODO(map session): centre the map on the quest once MapView has a focusOn(x, y)
            onShowOnMap = { _ -> show(Room.MAP) })
        val seedReady: () -> Unit = { refreshServices() }
        PoiHarvest.init(this, seedReady); ends.add { PoiHarvest.seedReadyOff(seedReady) }
        castView = CastView(this) { key -> GameInput.key(key) }
        // feat/app-wings: the top screen's Wings are this band's pieces (TopWings: the same art and state); a layer lost works the wish out
        // again (the add-on's Wings come back)
        TopWings.painter = castView
        TopWings.onLayerLost = { ui.post { if (!shell.hostGone()) lastDpad?.let { appWingsCheck(it) } } }
        ends.add { if (TopWings.painter === castView) { TopWings.painter = null; TopWings.onLayerLost = null; TopWings.wanted = false } }
        // the Settings stage's DS toolbar is this host's live bar (its pictures, and whether they show): set once here and taken off at
        // this host's end (the leak fix's review: set again at every full document and never taken off, it kept the last host that got
        // one - a host let go for memory, the launcher's end - reachable, and the Settings pictures asked a dead CastView meanwhile)
        PreviewStage.roomBar = { castView.roomBar }; ends.own(PreviewStage::roomBar, { null })
        PreviewStage.roomBarOn = { castView.roomBarOn }; ends.own(PreviewStage::roomBarOn, { false })
        // feat/wk-itemcast (the user, 2026-11-16: "the cast bar for using Items from my bag or applying enchants is not visible"): while
        // Home's own cast bar is not on screen (any room; a Home module over the band), the rooms' bar draws the player's cast in its
        // tracking band - Bags' Use, Character's Enchant / kit pick / Feed Pet, the Spellbook, Macros, every room the same
        strip.castBand = object : Strip.CastBand {
            // the 1535 polish: single screen mode's top cast bar (ActionBar nbar25) has every cast - the row never draws a second one
            // bags-de2 (the user, 2026-12-06: "the disenchant cast bar already is there, using the XP bar for disenchanting as well is
            // reduntant"): the Bags room's Disenchant grid paints Home's bar in its own foot - the rooms' bar draws none then
            override fun state(): Int = if (castView.ownCastBarShown() || single != null || bagsOwnCast()) RoomCast.NONE else castView.roomCastState()
            override fun draw(c: android.graphics.Canvas, bar: android.graphics.RectF, nameL: Float, nameR: Float): Long =
                castView.drawRoomCast(c, bar, nameL, nameR)
        }
        castView.onCastState = { strip.castChanged() }
        ItemCd.init(this)                                   // r20: the Hearthstone's kept end time (per character)
        CastSettings.init(this)                             // hold to cast (PadMap m190 / m194): the hold time
        // m194: Settings' Hold time to the add-on (Book b82's codes 29-31); the host held weakly (a replaced host is never kept by it)
        run { val me = java.lang.ref.WeakReference(this); HoldCast.onTicksWanted = { me.get()?.let { h -> h.ui.post { h.lastPadMap?.let { m -> h.holdTicksCheck(m) } } } } }
        run { val me = java.lang.ref.WeakReference(this); HoldCast.onBumpWanted = { me.get()?.let { h -> h.ui.post { h.lastPadMap?.let { m -> h.holdBumpCheck(m) } } } } }
        // int/1534 (HostEnds over test 1533's code): both hooks back to none at this host's end while still its own, and every one of its
        // senders to the add-on off the main looper then - in a fight each waits it out every TopCombatBar.RESEND_MS for ever, so a host
        // that went stayed queued whole and went on tapping its page-3 / page-4 codes for nobody (HostsReleasedTest's fight test)
        ends.own(HoldCast::onTicksWanted, null)
        ends.own(HoldCast::onBumpWanted, null)
        ends.add { for (r in sendRetries()) ui.removeCallbacks(r) }
        // feat/fsg-menu (the user, 2026-12-02: Smart Graphics' menu): Settings > Performance's Smart Graphics presses go to the add-on as
        // the fourth page's codes 29-33 (Book b94, Hub hub90); the sender back to none at this host's end
        run { val me = java.lang.ref.WeakReference(this); SmartGraphicsMenu.send = { cells, what -> me.get()?.fsgSend(cells, what) ?: false } }
        ends.own(SmartGraphicsMenu::send, null)
        // feat/fsg-presets (the user, 2026-12-02: Open world / City presets that follow frame generation): a frame generation or frame
        // limit change sends the presets again (SmartGraphicsMenu.sync: only when the add-on holds other ones)
        SmartPresets.init(this)
        ends.add(FrameGen.onChange { ui.post { runCatching { SmartGraphicsMenu.sync("frame generation / frame limit", force = true) } } })
        bagsView = BagsView(this)
        // bags controller mode (bags session, AGENT_LOG 2026-09-28): the Bags room while the addon holds the controller
        bagsView.onController = { on, why -> onBagsController(on, why) }
        // issue 712: Y > Link in Chat: the Chat room opens with "[Item Name]" in the composer (the add-on links it at Send)
        bagsView.onLinkPicked = { n -> ui.post { showChatRoom(); chatView.insertLink(n) } }
        // bags-de1 (the user's list 2026-11-16: "The disenchant cast bar is visible"): the Disenchant grid's foot is Home's own cast bar,
        // painted by CastView from the same actionbar document; the grid's A starts it at the press
        bagsView.castBar = { c, r, now -> castView.drawCastInto(c, r, now) }
        bagsView.castPredict = { ct -> castView.predictFrom(ct) }
        chatView = ChatView(this) { cmd -> GameInput.chat(cmd) }
        // Chat's rework (AGENT_LOG 2026-10-07): typed and quick chat go out through the add-on's chat rows, in ordered batches
        chatView.tapper = { cells, gap -> TapBridge.tapsSpaced(this, questsPad, cells, gap) }
        // issue 747: an older add-on's row has no such cell; a tap there would be a click into the game
        chatView.tipAsker = {
            val n = questsPad?.optJSONObject("sizes")?.optInt(ChatLinks.ASK.first, 0) ?: 0
            if (n > ChatLinks.ASK.second) TapBridge.taps(this, questsPad, listOf(ChatLinks.ASK))
        }
        // hold to talk (HoldTalk): the toolbar's microphone follows its switch and the last used chat's colour
        chatView.onTalkChannel = { if (talkPanelUp()) talkTabs.refresh(chatView.talkTabs()); talkDraw() }
        // the 712 follow-up: the Chat room's own Link picker offers the quest log's titles and the bags' items (documents the app has)
        chatView.linkQuests = { questsView.linkTitles() }
        chatView.linkItems = { bagsView.linkNames() }
        // the 1528 audit: the host's own static listeners hold it WEAKLY ([weakly]; HomeViewsReleasedTest): a host made again (the bottom
        // screen's DsForeverScreen) is never kept - with its whole Home - by the old one's, and the ones that send the add-on taps send
        // nothing once its screen is gone
        ends.add(HomeSettings.onChange(weakly(this) { h -> h.ui.post { h.talkDraw() } }))
        // issue 649: the game's end (or its screen gone, or a new game) ends the D-pad prompt's wait on it at once (GameLife: any thread)
        ends.add(GameLife.onLife(weakly(this) { h -> h.ui.post { if (!h.ends.ended) h.setupGameGone("the game ${GameLife.lastEvent}") } }))
        // movable Home: a new layout (a preset, the swap, another character's) tells the add-on its DS toolbar sides (out of combat)
        ends.add(HomeLayoutStore.onChange(weakly(this) { h -> h.ui.post { if (!h.shell.hostGone()) h.lastDpad?.let { h.mirrorCheck(it); h.topCheck(it); h.castCheck(it); h.swingCheck(it); h.appWingsCheck(it) } } }))
        // feat/top-castbar: the Swing timer setting goes to the add-on's top bar too (PadMap m190), on its change as on the layout's
        ends.add(HomeSettings.onChange(weakly(this) { h -> h.ui.post { if (!h.shell.hostGone()) h.lastDpad?.let { h.swingCheck(it) } } }))
        // feat/tooltip-scroll: a room's cut tooltip holds the camera while its stick scrolls it (TipHold -> Book b107's code 39)
        ends.add(TipHold.onChange(weakly(this) { h -> h.ui.post { h.tipHoldSend("a tooltip ${if (TipHold.wanted) "cut" else "gone"}") } }))
        // Cooldown numbers (12-05): the setting goes to the add-on's top-screen bar too (PadMap m221), at its change
        ends.add(CastSettings.onChange(weakly(this) { h -> h.ui.post { if (!h.shell.hostGone()) h.lastDpad?.let { h.cdNumbersCheck(it); h.glyphCheck(it); h.posCheck(it) } } }))
        // feat/app-wings: "Top bar drawn by" / In fights / the layout changed - the app's wish for its own top Wings worked out again
        ends.add(HomeSettings.onChange(weakly(this) { h -> h.ui.post { if (!h.shell.hostGone()) h.lastDpad?.let { h.appWingsCheck(it) } } }))
        characterView = CharacterView(this)
        // B leaves the cursor -> Home (user ruling, every room)
        characterView.onLeave = { roomLeft(Room.CHARACTER) }
        characterView.kits = { if (::bagsView.isInitialized) bagsView.kitItems() else emptyList() }
        characterView.bagItems = { if (::bagsView.isInitialized) bagsView.bagItems() else emptyList() }     // char-more: Replace
        // bags-gear1 (D4a): the slide-out's card is the game's full tooltip when a Bags visit kept one for that bag piece
        characterView.bagTip = { bag, slot -> if (::bagsView.isInitialized) bagsView.keptTip(bag, slot) else null }
        // tab 4 (PvP): the PVP session's page inside the room's frame (its PvpRankTab, UI Art's SPEC 6)
        characterView.pvpDrawer = PvpRankTab::draw
        PvpRankTab.onChange = { characterView.invalidate() }
        ends.own(PvpRankTab::onChange, null)
        // LATER item 11 (the user: "when reloading from the settings, the bottom screen should enter its loading menu and return
        // to home"): the key sent, the start screen covers the bottom screen until the game's new hello, then Home
        val reload = { if (GameInput.reload()) reloadStarted() }
        // SettingsView (map session): its own rows, drawn by the room's tab (board f-settings-tabs; SettingsTabs says which tab)
        settingsView = SettingsView(this, reload)
        val settingsRest = settingsView
        // Frame generation (board f-frame-gen): the player's own Lossless.dll through Android's picker. The Settings room is open only
        // with the game up (v1.0.4), so the picker opens HERE, on the bottom screen's display: the game's window on the top screen is never
        // covered (the picker's task sits over this Presentation until it closes). The copy applies at the next game start
        settingsRest.gameRunning = { LauncherHooks.gameUp() }
        // test51: Add-ons > "QuestTrail settings": Settings closes (its room left as B does), the game opens QuestTrail's own pages and
        // the bottom screen mirrors them (InteractView's QuestTrail window)
        settingsRest.onAddonSettings = { a ->
            if (room != Room.HOME) show(Room.HOME)
            val sent = interactView.openAddonSettings(a.id)
            Log.i("WCINTERACT", "add-on settings ${a.id}: ${if (sent) "asked" else "not asked (no cell yet)"}")
        }
        // Add-ons > a card's Open (AddonOpen, 2026-11-30: "for polestar we need an open button that takes it to the polestar tab in
        // quests"): the line shows while the tab can show; Open leaves Settings the way every room change does (show) for that room on its tab
        settingsRest.addonCanOpen = { d -> AddonOpen.canShow(d, questsView) }
        settingsRest.onAddonOpen = { d ->
            val went = AddonOpen.go(d, questsView) { r -> if (room != r) show(r) }
            Log.i("WCSETUP", "add-on open ${d.room} / ${d.tab}: ${if (went) "opened" else "no opener"}")
        }
        settingsRest.onChooseDll = { openDllPicker() }
        // Settings > Add-ons > Import (ImportedAddons): Android's picker for add-on zips, on this (bottom) screen as the DLL's
        settingsRest.onImportAddons = { openOnBottom(AddonImportActivity::class.java, "AddonImport") { ImportedAddons.onPickerClosed = it } }
        // "Restart the game" when a frame-gen setting differs from the running game's start: the sign-in's restart (close, wait, Play)
        // b-addons-restart (test40, the user: "The restart button after installing addons breaks our addon because it behaves like it's
        // on home but visually appears like it's still in settings"): the restart went out with the Settings room still up and holding
        // the controller in the OLD game; the new game starts with nothing held, so presses drove Home under a Settings picture. Now the
        // room is left first, the same way as B (its hand-over and guest released while the old game still hears them), then the restart
        // test45 ("The restart game buttons don't work"): the restart did go out, but the game's own Exit Game counts ~20 s outside a
        // rested area with nothing shown meanwhile. Now the restart goes out AT ONCE after the room leave (the launcher's clean exit taps
        // through TapBridge's one worker, queued after the leave's own taps anyway), Home shows the notice until the new run attaches,
        // and every step is logged under WCSETUP
        settingsRest.onRestart = {
            // #576 (1.0.37: restarted from Settings 5 times in 15 min while the game was downloading at its connect screen, each one
            // interrupting it): while the game downloads, the restart asks first (Restart anyway / Wait), on Home
            if (ReportNotice.restartAsks(NativeLogin.downloadingNow, LauncherHooks.gameUp())) {
                Log.i("WCSETUP", "restart from Settings: pressed in $room while the game downloads; asked first")
                SetupBridge.log?.invoke("restart: asked first (the game is downloading)")
                if (room != Room.HOME) show(Room.HOME)
                restartAskThen = null
                noticeShow(ReportNotice.State.RestartDownloading)
            } else restartFromSettings()
        }
        restartFromSettings = {
            val restart = SetupBridge.restartGame
            Log.i("WCSETUP", "restart from Settings: pressed in $room; launcher hook ${if (restart != null) "present" else "MISSING"}" +
                "; restarting already ${SetupBridge.restarting}")
            // review of feat/windows-id-switch: General > Account > Windows ID's restart row comes here too (the sign-in trail says so)
            SetupBridge.log?.invoke("restart: from Settings (frame generation / add-ons / Windows ID)")
            if (room != Room.HOME) show(Room.HOME)
            if (restart == null) Log.w("WCSETUP", "restart from Settings: no launcher hook, nothing restarts")
            else {
                restartNotice()
                restart()
                Log.i("WCSETUP", "restart from Settings: the launcher's restart called (the game's own Exit Game first)")
            }
        }
        settings = SettingsRoom(this, settingsView, { questsPad })
        settings.pad.onLeave = { show(Room.HOME) }
        // feat/beautify: General's Theme tile opens themes' Theme maker (its premade gallery a step inside it)
        GeneralTiles.onOpenTheme = { settings.openThemeMaker() }
        ends.own(GeneralTiles::onOpenTheme, null)
        // the maker's live mini Home in the DRAFT theme (the beautify pass, 2026-11-17): the Settings stage's real Home (PreviewStage, the
        // Bottom screen tiles' renderer) at the player's own look; before the game's first document the drawn mini room stands in
        ThemeMakerPage.homeRender = { spec, b -> PreviewStage.render(this, PreviewStage.playerLook(), false, null, b, spec) != null }
        ends.own(ThemeMakerPage.Companion::homeRender, null)
        settingsRoom = settings
        // the DS WoW toolbar's switch lives in Home's Settings section since 2026-10-06 (renamed from "D-pad room bar")
        // issue #136 (2026-11-11): the row shows the player's pending choice at once (it showed the add-on's old word, "On", while the
        // game was closed or had not taken the tap yet)
        settings.homeSection.dpadState = { lastDpad?.let { d -> dpadShown(d) } }
        settings.homeSection.onDpad = { on -> dpadSet(on) }
        homeView = HomeView(this, mapView, castView, chatView) { r -> show(r) }
        homeView.breathOn = single == null                                 // hub81: single screen mode's breath bar is the top screen's window
        // LATER item 10 (map session): a tap on a numbered quest bubble, or on a quest in the full map's list, focuses it through
        // Home's ONE focus path (its checks and WCHOME logging); a refusal shows on the map
        mapView.onFocusQuest = { id -> homeView.focusQuest(id) { mapView.note(it) } }
        mapView.onPushFocus = { id -> homeView.focusQuest(id) { Log.i("WCMAP", "default focus $id: $it") } }
        // ps3 (the user, 2026-11-11): the Polestar row clears the game's focus for a step with no quest in the log (logged only: a
        // refusal such as "In combat" draws no note), and stops a focus check still retrying the step it moved on from
        mapView.onPushUnfocus = { id -> homeView.unfocusQuest(id) { Log.i("WCMAP", "polestar unfocus $id: $it") } }
        // pk1 (the user, 2026-11-12: "we need to make a way to skip a polestar objective"): Skip / Previous on Map.lua's "pnav" row
        mapView.onPolestarSkip = { prev -> polestarSkipTap(prev) }
        mapView.onCancelFocus = { id -> homeView.cancelFocusWant(id) }
        // the Map room's X on its list (map session, the user's quest-list feedback): untrack through Home's one quest-action path
        mapView.onUntrackQuest = { id -> homeView.untrackQuest(id) { mapView.note(it) } }
        // fix/professions-1610: A on a tracked recipe's row opens it in the Professions room
        mapView.onRecipeOpen = { prof, id ->
            val entering = room != Room.PROFESSIONS
            if (entering) show(Room.PROFESSIONS)
            professionsView.showRecipe(prof, id, entering)
        }
        // feat/levelsmith-hide: A on the tracked guide's row (or Home's focused task) opens that profession's Guide tab
        mapView.onGuideOpen = { prof ->
            val entering = room != Room.PROFESSIONS
            if (entering) show(Room.PROFESSIONS)
            professionsView.showGuide(prof, entering)
        }
        // A on the focused quest clears the focus (Quests q9, qact 39)
        mapView.onUnfocusQuest = { id -> homeView.unfocusQuest(id) { mapView.note(it) } }
        // the map module's Untracked tabs and its portrait (the user, 2026-10-16): A tracks an untracked quest, A on the portrait opens
        // the game's player menu (Quests q38)
        mapView.onTrackQuest = { id -> homeView.watchQuest(id) { mapView.note(it) } }
        // the Untracked rows (the user, 2026-10-16): A tracks and focuses; Y's panel shares and abandons (Abandon asks first)
        mapView.onTrackFocusQuest = { id -> mapView.psRelease(); mapView.pinRelease(); homeView.trackAndFocus(id) { mapView.note(it) } }   // ps3: a pick
        mapView.onShareQuest = { id -> homeView.shareQuest(id) { mapView.note(it) } }
        mapView.onAbandonArm = { id -> homeView.armAbandon(id) { mapView.note(it) } }
        // (its note callback carries the send's refusals only: the burn forgets the quest - QuestBurn)
        mapView.onAbandonConfirm = { id -> homeView.confirmAbandon(id) { mapView.abandonRefused(id); mapView.note(it) } }
        mapView.onPlayerMenu = { homeView.playerMenu { mapView.note(it) } }
        mapView.onPlayerMenuRun = { id -> homeView.playerMenuRun(id) { mapView.note(it) } }
        mapView.onPlayerMenuSecure = { col -> homeView.playerMenuSecure(col) { mapView.note(it) } }
        // LATER item 5, the generic controller guests (Quests.lua q6): B with nothing nearer to do leaves with B -> Home
        questsView.onLeave = { show(Room.HOME) }
        // B leaves the chat for Home: the disc's press (UI Art's push + gold flash; the user's Home-button feedback 2026-10-01)
        chatView.onLeave = { guestTap(GuestPad.leaveB(questsPad)); strip.homePressed(); show(Room.HOME) }
        // a message that was still going out when its room was left is not sent: Home says so (the 1690 review)
        chatView.onUnsent = { w -> if (!singleNote(w)) homeView.padNote(w) }
        // only while a chat guest shows (the Chat room, or Home's chat module): the ChatView's scene also changes when it is given
        // back, and a bnext then reached the addon after the free ("no guest holds", batch 12's touch test)
        // 2026-11-04 (the cursor: each is a click): sent only when the answer CHANGES (the scene changes far more often than B's place)
        chatView.onBackChanged = { home ->
            if ((room == Room.CHAT || (room == Room.HOME && homeView.chatModuleOn)) && home != chatBSaid && guestTap(GuestPad.bnext(questsPad, home)))
                chatBSaid = home
        }
        mapView.onLeave = { show(Room.HOME) }
        mapView.offMapSpots = { qid -> worldMapRoom.questWorldSpots(qid) }      // Map: the arrow to a quest in another zone
        mapView.worldArt = worldMapRoom.homeArt          // 2026-11-17: Home's map zoomed out past its zone = the Map room's art, one cache
        mapView.zoneSpots = { qid -> worldMapRoom.questZoneSpots(qid) }         // Polestar's goal on its own zone map
        // the cursor line's ways out of a map (b-route-city-exits): the maps' world rectangles and names, the game's own
        mapView.worldOf = { id -> worldMapRoom.model.world(id) }
        mapView.mapName = { id -> worldMapRoom.model.name(id) }
        mapView.mapType = { id -> worldMapRoom.model.maps[id]?.type }                  // test42: ways only between zone / city maps
        mapView.zoneAt = { c, wx, wy -> worldMapRoom.model.zoneAt(c, wx, wy)?.name }       // a ride's far dock: "Ride to <zone>"
        mapView.zonesAt = { c, wx, wy -> worldMapRoom.model.zonesAt(c, wx, wy) }          // the multi-hop route's "a walk from here"
        mapView.zonesIn = { c, x0, x1, y0, y1 -> worldMapRoom.model.zonesIn(c, x0, x1, y0, y1) }   // the cross-zone plan's zones
        mapView.zoneIdAt = { c, wx, wy -> worldMapRoom.model.zoneAt(c, wx, wy)?.id }      // a dock's / flight master's map (b-travel-layer)
        worldMapRoom.travelScene = { mapView.travelScene() }                              // the travel layer in the room (b-travel-layer)
        // off-thread loads (test56's ANRs): the views drawn again once a zone file or a picture has arrived
        TravelPaint.onArt = { mapView.postInvalidate(); worldMapRoom.postInvalidate() }
        ends.own(TravelPaint::onArt, null)
        ends.add(Terrain.files.onLoaded { mapView.postInvalidate() })
        ends.add(Terrain.buildings.onLoaded { mapView.postInvalidate() })
        ends.add(Roads.files.onLoaded { mapView.postInvalidate() })
        mapView.onProbeOptions = { bits -> worldMapRoom.sendProbeOptions(bits) }   // Map: Sparkles to the add-on (Map.lua mp3)
        worldMapRoom.onLeave = { show(Room.HOME) }
        // feat/dungeon-atlas (the user's pick, 2026-12-07): into a dungeon the Map room comes up on its page by itself; out of it the room
        // before comes back unless the player moved meanwhile; never in a fight or over a text entry / confirm / pop-up (it waits)
        worldMapRoom.onDungeonEdge = { into -> if (into) dungeonAuto.entered(room) else dungeonAuto.left(); dungeonAutoStep() }
        ends.add { ui.removeCallbacks(dungeonAutoRetry) }
        worldMapRoom.onTrackPicked = { id -> mapView.playerTracked(id) }   // issue 650: the player's own track
        worldMapRoom.onFocusQuest = { id -> mapView.psRelease(); mapView.pinRelease(); homeView.focusQuest(id) { } }
        worldMapRoom.onUntrackQuest = { id -> homeView.untrackQuest(id) { } }
        worldMapRoom.onUnfocusQuest = { id -> mapView.psRelease(); mapView.focusCleared(id); homeView.unfocusQuest(id) { } }
        // ps3 (the user, 2026-11-11): the World map's and the Quests room's own Focus / Remove Focus (QuestPad, sent by the rooms
        // themselves) are the player's picks too: the Polestar row lets go (on Remove Focus as well, or the sync would re-focus the
        // step quest), a cleared focus is not pushed back as the default
        worldMapRoom.onFocusPicked = { id, on -> mapView.psRelease(); if (on) { mapView.pinRelease(); mapView.focusPicked(id) } else mapView.focusCleared(id) }
        // the custom pin set / cleared / (un)focused in the Map room: Home's map and card take it in
        worldMapRoom.onPinChanged = { mapView.postInvalidate() }
        // pk1: the Map room's Polestar row (its X Skip, Y Previous) shows and presses the Map's own Polestar step
        worldMapRoom.polestar = { mapView.polestarTitle()?.let { WorldMapRoomView.Ps(it, mapView.polestarWords(), mapView.polestarCanSkip(), mapView.polestarCanPrev(),
            choose = mapView.polestarChoose()) } }
        worldMapRoom.polestarHead = { if (mapView.polestarHeadShown()) mapView.polestarHead() else null }      // pg1 / D6
        worldMapRoom.onPolestarSkip = { prev -> mapView.polestarSkip(prev) }
        // pm1 (the user, 2026-11-16: "x to open the polestar menu"): the Map room's X opens the Quests room's own Polestar menu (one
        // instance: one open state, one frame in flight)
        worldMapRoom.psMenu = questsView.psMenu
        questsView.psMenu.onPress = { psHandoff.playerPressed() }          // fix/desk-click-switch: the player's press ends the hand-off
        questsView.onFocusPicked = { id, on -> mapView.psRelease(); if (on) { mapView.pinRelease(); mapView.focusPicked(id) } else mapView.focusCleared(id) }
        questsView.onTrackPicked = { id -> mapView.playerTracked(id) }     // issue 650: the player's own track
        // issue 712: More > Link in Chat: the Chat room opens with "[Quest Title]" in the composer (the add-on links it at Send)
        questsView.onLinkPicked = { n -> ui.post { showChatRoom(); chatView.insertLink(n) } }
        // pg1: the Polestar tab's X / Y (the one pnav Skip / Previous tap), its fight state, and Home's / the Map room's "Choose your
        // path" row (D4): the Quests room straight on the choice
        questsView.onPolestarSkip = { prev -> polestarSkipTap(prev) }
        // feat/dj-pad part two (the user, 2026-12-08: "I want to add the dungeon journal page as a tab to the quest room"): A on a
        // journal quest pins its start spot (our custom pin, focused) and opens the Map room; a dungeon opened asks for its items' tooltips
        questsView.onJournalMap = { sp ->
            val cont = sp.cont
            if (cont != null && !sp.wx.isNaN() && !sp.wy.isNaN()) {
                CustomPin.set(CustomPin.Pin(cont, sp.wx, sp.wy, sp.map, sp.x, sp.y, sp.words ?: "", System.currentTimeMillis()))
                Log.i("WCMAP", "journal: quest start pinned on map ${sp.map}")
                show(Room.MAP)
            }
        }
        questsView.onJournalTips = { k -> journalTipsTap(k) }
        // feat/dungeon-journal (the user's pick "One Dungeon Journal"): ONE view for both rooms - the Map room's Dungeons mode is the
        // Quests room's Dungeon Journal tab (the same instance: the same dungeon, page and cursor in both)
        questsView.useJournal(worldMapRoom.dungeons)
        worldMapRoom.onJournalTips = { k -> journalTipsTap(k) }
        questsView.fight = { homeView.inFight() }
        mapView.onPolestarChoose = { questsView.openPolestar(path = true); show(Room.QUESTS) }
        worldMapRoom.onPolestarChoose = { questsView.openPolestar(path = true); show(Room.QUESTS) }
        // pm3 (the user's pick, 2026-11-16: "Yes, match the Map room"): Home's light blue row X = the Polestar menu (the Quests room's
        // Polestar tab, on the path choice when one waits), Y = the Next / Previous step choice through the same menu
        mapView.psMenu = questsView.psMenu
        mapView.onPolestarMenu = { path -> questsView.openPolestar(path = path); show(Room.QUESTS) }
        // LATER item 7: Select opens a cursor on the bar; A on a room is what a touch on its picture does
        // the swirl (Home) picked on the bar with A = the pause wheel, on Home and in rooms (the user 2026-10-09: "if I select the spiral I
        // want that to open the pause menu"; "Wheel everywhere"); a room slice switches rooms. B on the swirl is no pick (BarB, the user
        // 2026-11-16: "it should just be closing the dpad select"): from a room it goes Home (2026-10-01: "Yes, B on the Home disc goes
        // Home"), on Home the cursor only closes and nothing comes here
        // the 1536 DS menu (single screen mode): A on the row's swirl opens the Home stage (Home's page on the stage), not the wheel
        barSelect = HomeBarSelect(this, strip, { questsPad }) { r, go ->
            if (go == BarB.Go.PAUSE) { if (menu != null) menuHomeStage("A on the row's swirl") else openPause("the bar's swirl", byStart = false) }
            else pickRoom(r)
        }
        // LATER item 23a (the user: "the buttons at the top still show their presses, and that's confusing"): quiet while the cursor is up
        // p35: while the bar holds the controller its D-pad Left / Right move it: Cast shows the bar's arrows there
        barSelect.onOpenChanged = { open ->
            castView.quietPresses = open; castView.barArrows = open; if (!open) homeView.overlayClosed()
            // ROUND 2 (the user on 1552: "going back and forthe between the down menu and the home screen feels a bit clumsy"): the Wings'
            // code goes FIRST, so their fade starts with the row; the cursor comes up on the last room picked, not on Home
            if (open && single != null && SingleVision.round2) {
                wingsFadeSet(true)
                menuLastRoom?.let { r -> if (barSelect.cursor == Room.HOME && r in SingleMenu.order(strip.order)) barSelect.openMenuAt(r, 0L) }
            }
            singleSync("the bar cursor")
        }
        // b-cast-predict-menus (the user: "the predictive cast is triggering when I am navigating menus"): the predicted bar starts only
        // for a press that goes to the game's bars - the router's own holder (the add-on's capture), Home's guests, the menus on screen
        castView.pressesReachGame = {
            CastPredict.reaches(capHolder, room == Room.HOME, homeView.homeGuestWanted(), pauseView.isOpen, barSelect.open,
                interactView.visibility == View.VISIBLE || dialogView.padTakes() ||      // review: the game's focused bind confirm too
                    spellsOverlay.visibility == View.VISIBLE || startView.visibility == View.VISIBLE,
                barsUsable = true, radialOpen = false)
        }
        // the D-pad layout (the user's design 2026-10-05; Hub hub5, Spells' router): right = Home's map module, left = the Chat room
        // ("The full Chat room": one way into chat), up = the consumables radial (batch b; nothing yet). Down is the bar's own
        barSelect.onEditHome = { editHome("Y on the Home disc") }        // P2 (D4): Y on the disc = Edit Home
        barSelect.onDpad = dpad@{ k ->
            // P2: Home's edit mode holds the controller: no toolbar / router word opens anything meanwhile (Start is its Done)
            if (room == Room.HOME && homeView.editing) return@dpad
            // while the radial shows, its own reader moves round the ring; the router's map / chat / home words wait
            if (::radialView.isInitialized && radialView.isOpen && k != "radial" && !k.startsWith("sradial") && k != "smartor") return@dpad
            // the pause menu reads its own controller while it shows: only another Start ("pause") reaches it
            if (::pauseView.isInitialized && pauseView.isOpen && k != "pause") return@dpad
            if (tradOpen()) return@dpad                               // the target radial reads its own controller
            // ROUND 2 (the user's pick: "Left: chat grows into a wide see-through sheet with channel chips"): on the top screen the chat
            // sheet over the game, never the bottom screen's Chat room (hold to talk's own word first: a hold is swallowed as ever)
            if (k == "chat" && single != null && SingleVision.round2 && room == Room.HOME) {
                if (holdTalk.word(SystemClock.uptimeMillis())) chatSheetSet(!chatSheet, "D-pad Left")
                return@dpad
            }
            when (k) {
                // Spells' router: Start with nothing holding the controller (the user's Q1: a module that holds Start keeps it)
                // the router's word comes ~0.1-0.2 s after the app's own Start read (startPressed) already acted: dropped then
                "pause" -> if (SystemClock.uptimeMillis() - startReadAt > START_DEDUPE_MS && room == Room.HOME &&
                    !(::radialView.isInitialized && radialView.isOpen)) pauseView.toggle()
                "map" -> { if (room != Room.HOME) show(Room.HOME); homeView.post { homeView.openMapModule() } }
                // hold to talk: a hold's word is swallowed, a tap's waits for the release (HoldTalk.word)
                "chat" -> if (holdTalk.word(SystemClock.uptimeMillis()) && room != Room.CHAT) show(Room.CHAT)
                "radial" -> radialView.toggle()
                // Spells' spell radials (Hub's WowCompanionPadSpellRadial / ...<n>; hub26: "sradial:<n>", Radial.lua q2)
                "sradial" -> radialView.toggle("sradial", 1)
                "smartor" -> radialView.toggle("smartor")     // m62: Smart buffs' OR row (Y with none of its buffs up; Hub's WowCompanionPadSmartyOr)
                // hub57 / PadMap m169 (the user, 2026-11-16: "The polestar previous or next options should be able to be bound to keys in
                // the controller bindings menus"): Polestar's Next / Previous step where the player is (no room opens)
                BarCommands.PS_NEXT, BarCommands.PS_PREV -> polestarStepCommand(k == BarCommands.PS_NEXT)
                // hub58 / PadMap m170 (the user's picks, 2026-11-17): "Push to talk (hold)" on any button, "Polestar menu" from anywhere
                BarCommands.TALK -> talkCommand()
                BarCommands.PS_MENU -> polestarMenuCommand()
                else -> if (k.startsWith("sradial:")) radialView.toggle("sradial", k.substringAfter(':').toIntOrNull() ?: 1)
            }
        }
        barSelect.roomNow = { room }        // Select's cursor starts on the room on screen (never on Home: the user's skip-Home rule)
        // the Home button's B follows Home's own state at once (a module full screen shows B; user 15:08)
            homeView.onStateChanged = { discB("Home's state"); petBTell("Home's state"); if (::dialogView.isInitialized) dialogView.fightCheck(); trackSync(); singleSync("Home's state") }     // B: pet follow follows Home's own state; loot-pop: a fight's end grows the rolls
        homeView.onBHome = { strip.homePressed() }
        homeView.onFightMotionEnd = { ui.post { unparkFull() } }        // issue 657: the map document held through the fight motion
        // feat/wheel-game-windows: B on Home closes the game window the pause wheel opened (the cell that clicks its own close button)
        homeView.onBGameWindow = { gameWindowB() }
        homeView.capHolderNow = { capHolder }                             // #584: the module asks again after a "taken" loss only once nobody holds
        partyWire()
        MemWatch.testBuild = runCatching { packageManager.getPackageInfo(packageName, 0).versionName?.contains("-test") == true }.getOrDefault(false)
        MemWatch.fightNow = { homeView.inFight() || lastBook?.combat == true }   // #56: the timed relief waits out a fight (UI thread)
        ends.own(MemWatch::fightNow, { false })
        // 1529 PERFORMANCE MODE (FramePace, the user's pick 2026-11-24): Home's animations at ~30 Hz while the player moves or fights on
        // Home (no room open); full rate at rest, in the rooms and for a moment after a touch (the root's dispatchTouchEvent)
        FramePace.probe = { room == Room.HOME && homeView.isShown && (homeView.inFight() || lastBook?.combat == true || mapView.movingNow()) }
        ends.own(FramePace::probe, null)
        // #24 (11-23): the game's exact memory walk only while the add-ons are silent (their silence check reads it); else counters
        MemWatch.gameWalkWanted = { silence.silent }
        MemWatch.start(this)                                              // WCMEM: where the memory goes (the 1.0.17 low-memory kills); 1.0.28: Android's trims
        // the spell radials' own names / icons (RadialMeta): the bars and the Controller room show a change at once
        RadialMeta.init(this)
        ends.add(RadialMeta.onChange(weakly(this) { h ->
            h.lastPadMap?.let { m -> h.homeView.onPadMap(m); h.controllerView.onPadMap(m); h.spellbookView.onPadMap(m) }
            h.radialIconCheck()                                           // q10: a new chosen icon goes to the add-on (the top bar)
        }))
        // the user's pick 2026-11-13: Start over game windows - a change is told to the add-on at once (the next padmap confirms it)
        var pauseOverSeen = HomeSettings.pauseOverGame
        ends.add(HomeSettings.onChange(weakly(this) { h -> h.ui.post {
            if (!h.shell.hostGone() && HomeSettings.pauseOverGame != pauseOverSeen) {
                pauseOverSeen = HomeSettings.pauseOverGame; h.pauseOverSentAt = 0L; h.pauseOverTell(h.lastPadMap, "the setting")
            }
            if (!h.shell.hostGone()) h.petBTell("the setting")                     // B: pet follow, this character's choice
        } }))
        homeView.onPartyLeaveRest = { partyLeaveHome("a Home module full screen") }
        // Home's controller reader passes each held mask to Interact's pop-up while it shows: its Make Space ring follows the real A
        // press (display only; one getevent). In a room no reader of Home's runs: the ring falls back to Interact's document
        homeView.onPadHeldAny = { m ->
            // our own sign-in's row on the start screen takes the pad while it shows (LATER 29); then Interact's loot ring
            // (the edge is taken on EVERY mask, whatever the route, so a press held through a route change is not swallowed later)
            val down = m and loginPadHeld.inv(); loginPadHeld = m
            // PadLayerNote: B lets Home's game-setting note go (seen only: B still does what it does below / in the game)
            if (PadInput.isHeld(down, PadInput.SLOT_FACE_RIGHT)) ui.post { homeView.padNoteB() }
            // loot-pop review: the rolls read the presses while they cover the screen, or while the fight's small panel shows a roll's bind
            // confirm with the GAME's focus (its A / B are the game's pop-up's: never also the loot window's under it); every other mask is
            // only SEEN, so the first press after the panel grows / opens is a real edge (DialogView.padSeen)
            val dlgTakes = ::dialogView.isInitialized && dialogView.padTakes()
            if (::dialogView.isInitialized && !dlgTakes) dialogView.padSeen(m)
            // the report page has the controller through the Settings room's guest pad (or the launcher's keys before Play)
            if (::reportPage.isInitialized && reportPage.isOpen) Unit
            else if (noticePad(down)) Unit                                  // the report's notice on Home (Open issue / OK)
            // B closes the game keyboard the sign-in opened (the game gets the same B: nothing else here takes it then)
            else if (SetupBridge.keyboardOpen && PadInput.isHeld(down, PadInput.SLOT_FACE_RIGHT)) {
                NativeLogin.logEvent("sign-in: keyboard closed (B)"); SetupBridge.keyboard(false)
            }
            // B: one step back out of the region list / card (no change), else the menu shuts
            else if (startView.menuOpen && PadInput.isHeld(down, PadInput.SLOT_FACE_RIGHT)) { if (StartMenu.back()) startView.invalidate() else startView.menuOpen = false }
            else if (::setupPanel.isInitialized && !loginPrompt.isOpen && setupPanel.pad(down)) Unit      // the setup's pop-up (Track C)
            // b-login-a-input: not in the game (its login screen): A goes to the game, never to our login row / form
            else if (startView.visibility == View.VISIBLE && startView.login != StartView.Login.NONE && !loginPrompt.isOpen && !startView.menuOpen &&
                setupView.visibility != View.VISIBLE && !LauncherHooks.gameUp()) loginPad(down)
            // loot-pop: the fight's small roll panel takes no press (the loot window under it keeps its own) - but its row's bind confirm
            // while the game's pop-up has the focus (review)
            else if (dlgTakes) dialogView.onPadHeld(m)   // Interact: the dialog's press look
            else if (::interactView.isInitialized && interactView.visibility == View.VISIBLE) interactView.onPadHeld(m)
        }
        // the Social room (social session). B that leaves it goes HOME (user ruling 2026-09-28 23:12: "Pressing be to leave the
        // cursor should take me back to the home by default for everything"). Whisper opens the Chat room with the name ready
        // (chat's whisperTo)
        socialView = SocialView(this).apply {
            onLeave = { roomLeft(Room.SOCIAL) }
            onWhisper = { name -> showChatRoom(); chatView.whisperTo(name) }
            canWhisper = { ChatNames.canWhisper(it) }
        }
        // the Group Finder room (groupfinder session). B that leaves it goes HOME (user ruling 2026-09-28 23:12); Send Message
        // opens the Chat room with the name ready (chat's whisperTo). Who is the room's own tab 3 (user 2026-09-30: "Only in Group
        // Finder, like the game"), so there is no door to another room
        groupFinderView = GroupFinderView(this).apply {
            onLeave = { roomLeft(Room.GROUPFINDER) }
            onWhisper = { name -> showChatRoom(); chatView.whisperTo(name) }
            canWhisper = { ChatNames.canWhisper(it) }
        }
        // NO DOORS between the Spellbook and Talents (the user 2026-09-30: "remove the buttons for the spells and talents in those rooms"):
        // each is reached from the bar
        spellbookView = SpellbookView(this, onBind = { e -> spellsCells(e) },
            // the Controller tab (spells session): its cells on spells' own pad rows; it reads ZL / ZR only while no other reader runs
            onPadTab = { cells -> padTabTap(cells) }, otherReader = { castView.isShown })
        spellbookView.onCast = { e -> spellsCast(e) }
        // the Controller room: the same "spells" guest on its own page (b17 croom), the same wiring as the Spellbook's tab
        controllerView = ControllerView(this, onPadCells = { cells -> padTabTap(cells) }, onBind = { e -> spellsCells(e) },
            otherReader = { castView.isShown })
        controllerView.onDpadPick = { on, sent -> lastDpad?.let { d -> dpadChoose(d, on, "the Controller room", tap = false) }
            ?: Log.w(HomeView.TAG, "dpad: the Controller room's switch to $on (tap ${if (sent) "sent" else "not sent"}) not kept: no toolbar word yet") }
        talentsView = TalentsView(this, onTap = { row, col -> talentsTap(row, col) })
        // feat/legacy-room: the Legacy room; the Talents room's door to it (the user's pick: "a door in the Talents room")
        legacyView = LegacyView(this, onTap = { row, col -> talentsTap(row, col) }, onOpen = { legacyOpen("a touch before the hold") })
        talentsView.onLegacy = { if (room != Room.LEGACY) show(Room.LEGACY) }
        ProfessionsStore.init(this)
        // fix/professions-1610: the recipes the Professions room tracks in DS Forever's own tracker, kept per character in the app's files
        // (the 1610 merge: a store that holds only its files, never the host: TrackedRecipes is a static, HostsReleasedTest)
        TrackedRecipes.init(TrackedRecipes.FileStore(java.io.File(filesDir, TrackedRecipes.FILE)))
        // feat/levelsmith-hide: the tracked LevelSmith guide and the focused task (the recipe / guide tracked last), per character, app-side
        TrackedTasks.init(TrackedRecipes.FileStore(java.io.File(filesDir, TrackedTasks.FILE)))
        // B that leaves the Professions room goes HOME (user ruling 2026-09-28 23:12: "Pressing be to leave the cursor should take
        // me back to the home by default for everything")
        professionsView = ProfessionsView(this).apply { onLeave = { roomLeft(Room.PROFESSIONS) }; lastHandOverAt = { capHolderAt }
            onPickItem = { enchantPick() }; onDisenchant = { disenchantForSpace() } }
        // the Guide tab's "Pin on the map": LevelSmith's trainer as our custom pin, focused, and the Map room on it (as a journal quest's)
        professionsView.onGuidePin = { sp, words ->
            CustomPin.set(CustomPin.Pin(sp.cont, sp.wx, sp.wy, sp.map, sp.x, sp.y, words, System.currentTimeMillis()))
            Log.i("WCMAP", "guide: trainer pinned on map ${sp.map}")
            show(Room.MAP)
        }
        // the Calendar room (calendar session). B that leaves it goes HOME (user ruling)
        calendarView = CalendarView(this).apply {
            onLeave = { roomLeft(Room.CALENDAR) }
            // TapPad pad21: its row is shared with the Macros room's; asked back on the spells / quests documents' grid (Book b65)
            padSource = { listOf(talentsPad, spellsPad, questsPad).firstOrNull { it?.optJSONObject("rows")?.has("padtab") == true } ?: spellsPad ?: questsPad }
            // the cross-branch review: while the Macros room's row is this row's guest (its document's `sh`), asked back on every showing
            rowShared = { ::macrosView.isInitialized && macrosView.state?.shared == true ||
                // hub55: the layout editor's row "lay" is this row's guest too (leased while the Settings room holds): asked back as well
                LayoutModel.Live.doc?.row != null ||
                // feat/collections-room co2: the Collections room's row "coll" is this row's guest too (leased while that room shows)
                (::collectionsView.isInitialized && collectionsView.state?.keys?.cols?.isNotEmpty() == true) }
        }
        // the Macros room (Spells s10): B at its grid goes HOME (the add-on's macpad BACK); its lazy row is asked on the spells / quests
        // documents' shared grid (Book b63's padtab pick)
        macrosView = MacrosView(this).apply {
            onLeave = { roomLeft(Room.MACROS) }
            padSource = { listOf(talentsPad, spellsPad, questsPad).firstOrNull { it?.optJSONObject("rows")?.has("padtab") == true } ?: spellsPad ?: questsPad }
            // Spells s14: the Spell / Item pop-out's tooltip is the Spellbook's own description of that spell (the spells document)
            spellTip = { id -> lastBook?.let { b -> (b.items + b.petItems).firstOrNull { it.spellId == id }?.desc } }
            // Spells s15 (the look pass, "Full match"): the Spell / Item pop-out's icon tabs take the class's and the pet's pictures
            book = { lastBook }
        }
        // THE CALENDAR BUTTON (the user, 2026-11-13: "The calender can be moved up to a button on the right side of the map name make it
        // small"): the small button at the right end of Home's map-name band opens the Calendar room, on the first touch in a fight too
        homeView.onCalendar = { if (room != Room.CALENDAR) show(Room.CALENDAR) }
        // HOME'S BAGS WIDGET (2026-12-08): Y's tooltip is the game's own the Bags room kept for that slot (else the item's name and type)
        homeView.bagsTip = { b, s -> bagsView.keptTip(b, s) }
        // THE COLLECTIONS ROOM (the user's pick "Own room, all tabs"; opened from the pause wheel's Collections slice): B at its list goes
        // HOME; its "Game window" button opens the GAME'S own Collections window the wheel's way (GameWindows), then Home, where B closes it
        collectionsView = CollectionsView(this).apply {
            onLeave = { roomLeft(Room.COLLECTIONS) }
            onGameWindow = { collectionsGameWindow() }
            inFight = { homeView.inFight() }
        }
        for (v in listOf<View>(homeView, mapView, worldMapRoom, questsView, castView, spellbookView, controllerView, talentsView, legacyView, professionsView, groupFinderView, characterView, bagsView, chatView, socialView, calendarView, macrosView, collectionsView, settingsRoom)) {
            // P4: every room ends at the XP track's top (935, the ruling); Home reaches under it (its frame: HomeView.trackInset)
            content.addView(v, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply { if (v !== homeView) bottomMargin = Strip.TRACKS })
            v.visibility = View.GONE
        }
        homeView.trackInset(Strip.TRACKS, animate = false)
        // P4: the room bar's order is the layout record's (per character, D5); edit mode drives it from its draft (HomeView.roomBar)
        homeView.roomBar = strip
        strip.showOrder(RoomBar.shown(HomeSettings.layout), 0L)
        ends.add(HomeSettings.onChange(weakly(this) { h -> h.ui.post { if (!h.shell.hostGone()) h.roomBarSync() } }))
        // THE ROOM'S COMBAT CUE (Home; the user: "I want the room that I am in to flash red"): over every room, under the bar and every
        // overlay; it takes no touch
        roomCue = RoomCombatCue(this)
        homeView.arriving = { roomAnim != null || chatGlideAnim != null }
        content.addView(roomCue, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            .apply { bottomMargin = Strip.TRACKS })                          // P4: the room's frame (Home's reaches lower with the track hidden: trackSync)
        // the user's decision 1 (2026-11-11): the game menu open at the pull keeps the game's pad, the bottom screen locked until it closes
        gameMenuLock = GameMenuLock(this)
        content.addView(gameMenuLock, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            .apply { bottomMargin = Strip.TRACKS })

        interactView = InteractView(this)
        // voice on its word boxes (Send Mail's Subject and letter, the auction house's search): InteractView says which per field
        interactKb = ChatKeyboard(this, swap = false, voice = true).apply { visibility = View.GONE; accents = true }     // issue 606: held letters offer accents (the field carries UTF-8)
        interactView.keyboard = interactKb
        interactView.padSource = { questsPad }
        dialogView = DialogView(this)
        dialogView.appOwnsPad = { padOwner.roomMode() }          // combat_nav: a pop-up / a roll answered with the pad in a fight
        dialogView.rollsOwnPad = { padOwner.holder == null || padOwner.holder == "app" }   // review 2026-11-11: never with a room's press
        // loot-pop (the user, 2026-11-16: "there should be a smaller version that pops up over the minimap and gets bigger when transitioning
        // out of combat"): in a fight the rolls are a small panel over Home's minimap module (else at the right), the fight's presses kept
        dialogView.fightNow = { homeView.inFight() }
        dialogView.mapBox = {
            if (room == Room.HOME && homeView.isShown) homeView.previewMapRect()?.let { m ->
                val a = IntArray(2); val b = IntArray(2)
                homeView.getLocationOnScreen(a); dialogView.getLocationOnScreen(b)
                android.graphics.RectF(m).apply { offset((a[0] - b[0]).toFloat(), (a[1] - b[1]).toFloat()) }
            } else null
        }
        startView = StartView(this)
        // INSIDE THE ONE APP (the native login.txt sign-in; the user: "injecting the keys is not the way to go"): the row never types -
        // its button saves / updates the login, which the game uses by itself at its next start (NativeLogin)
        StartMenu.onReport = { openReport() }
        ends.own(StartMenu::onReport, null)
        // 1.0.17: did the last session end badly? (LastRun; the start screen asks, Send = the ordinary report, no typing)
        LastRun.init(this)
        SetupBridge.sendCrash = { why -> ui.post { sendReport("Automatic crash report: $why") } }
        ends.own(SetupBridge::sendCrash, null)
        StartMenu.autoLogin = { HomeLoginStore.autoLogin(this) }
        ends.own(StartMenu::autoLogin, { true })
        // the sign-in triage's verify pass (2026-11-16, #399: a login saved at 18:02, gone by the next start, nothing in the log said
        // how): the Menu's Auto login, Forget login and the form's save go in the sign-in log (states only)
        StartMenu.onAutoLogin = { on -> HomeLoginStore.setAutoLogin(this, on); NativeLogin.logEvent("sign-in: Auto login ${if (on) "on" else "off"} (the Menu)"); if (!on) NativeLogin.clear() }
        ends.own(StartMenu::onAutoLogin, null)
        StartMenu.onChangeLogin = { restartOnSave = LauncherHooks.gameUp() && HomeLoginStore.autoLogin(this); loginPrompt.open() }
        ends.own(StartMenu::onChangeLogin, null)
        StartMenu.canExit = { SetupBridge.exitStream != null || LauncherHooks.gameUp() }
        // feat/exit-now (the user, 2026-11-24: "I want our built in close game button to completly close the app immidiatly"): Exit game
        // closes DS Forever at once, Local or Streaming (ExitNow); without the launcher (the companion app alone) the old routes
        StartMenu.onExit = { LauncherHooks.exitNow?.invoke(ExitNow.MENU) ?: (SetupBridge.endStream ?: SetupBridge.exitStream ?: SetupBridge.exitGame)?.invoke() }
        StartMenu.canForget = { HomeLoginStore.has(this) }
        ends.own(StartMenu::canForget, { false })
        // 2026-12-05 (upstream 52e95c3): with Blizzard's page chosen, forgetting the login also signs out of the page, so the next
        // sign-in can be another account (only the page's own cookies and storage: BattleNetPageSignOut). Not with the saved login:
        // the page is not used then, and its sign-out would load the WebView for nothing
        StartMenu.onForgetLogin = { HomeLoginStore.clear(this); Settings.forgetGameAccountPick(); NativeLogin.logEvent("sign-in: the saved login forgotten (the Menu)"); NativeLogin.clear()
            if (Settings.browserLogin) BattleNetPageSignOut.run() }
        ends.own(StartMenu::onForgetLogin, null)
        StartMenu.canRestart = { LauncherHooks.gameUp() }
        StartMenu.onRestart = { settingsRest.onRestart() }
        ends.own(StartMenu::onRestart, null)
        StartMenu.canSwitch = { SetupBridge.exitStream != null || ModeBridge.canGoBack() }
        StartMenu.onSwitch = { if (SetupBridge.exitStream != null) SetupBridge.exitStream?.invoke() else ModeBridge.back("the Menu") }
        // the Menu's Region: read once (Config.wtf on disk), then the choice; GameConfigWtf.ensure writes it as the portal at the next start
        var regionNow: String? = null
        StartMenu.region = { GameRegion.chosen(this) ?: regionNow ?: runCatching { GameRegion.current(this, GameFiles.gameRoot(this)) }.getOrDefault("us").also { regionNow = it } }
        ends.own(StartMenu::region, { "us" })
        // (the choice is read first by StartMenu.region: regionNow stays the folder's own, for a Stop that forgets the choice again)
        StartMenu.onRegion = { code -> GameRegion.choose(this, code, GameRegion.BY_MENU) }
        ends.own(StartMenu::onRegion, null)
        // the Menu's Battle.net sign-in (the user, 2026-11-24): Settings.browserLogin itself, saved by the Menu; the sign-in log says so
        // (states only) and the start screen's lines follow at once (the advice goes, or the Restart game line comes)
        StartMenu.onSignIn = { on ->
            NativeLogin.logEvent("sign-in: Battle.net sign-in set to ${BrowserLogin.words(on)} (the Menu), from the next game start")
            if (::loginWatch.isInitialized) loginShow()
        }
        ends.own(StartMenu::onSignIn, null)
        // the region card's second line (the user, 2026-11-17): the launcher compares that region's build with the install's
        StartMenu.regionPreview = { code, answer ->
            val check = SetupBridge.regionCheck
            if (check == null) answer(RegionPicker.Preview.UNKNOWN)
            else Thread({
                val r = runCatching { check(code) }.getOrNull()
                ui.post { answer(when (r) { true -> RegionPicker.Preview.DOWNLOAD; false -> RegionPicker.Preview.INSTALL; null -> RegionPicker.Preview.UNKNOWN }) }
            }, "region-card").apply { isDaemon = true }.start()
        }
        ends.own(StartMenu::regionPreview, null)
        startView.onLoginButton = { gear -> if (gear || LauncherHooks.pkg != null) loginPrompt.open() else signIn() }
        // single screen mode's waiting row at the top (the user's ruling 2026-11-25, "Top of the screen"): its strip as high as the row
        // (int/1534: the row's height is asked for after its draw, posted - a host that went meanwhile never places a strip window for its
        // dead top window: a window over the top of the game nobody would close, holding the whole host; HostsReleasedTest)
        startView.onBareNeed = { if (!ends.ended && !shell.hostGone() && stripKind == SingleNpc.START) stripPlace() }
        ends.add { startView.onBareNeed = null }
        // the BLZ51914400 offer (the user, 2026-11-18): Browser login on, then the launcher's restart (the game's own Exit Game first)
        startView.onBrowserLogin = {
            Settings.browserLogin = true
            val s = if (::loginWatch.isInitialized) loginWatch.state else null
            val why = if (s != null && BrowserLogin.offerLine(s.reason, s.captcha) == BrowserLogin.CAPTCHA_LINE) "captcha timeout (325)" else "BLZ51914400"
            startView.login = StartView.Login.NONE
            val go: () -> Unit = {
                NativeLogin.logEvent("sign-in: Browser login turned on from the $why offer; restarting the game")
                val restart = SetupBridge.restartGame
                if (restart == null) Log.w("WCSETUP", "browser login offer: no launcher hook, nothing restarts")
                else { restartNotice(); restart() }
            }
            // issue 237 shows the offer during a download too: its restart asks first there, as every restart does (#576); Wait
            // keeps Browser login on for the next start
            if (restartAskFirst(go)) NativeLogin.logEvent("sign-in: Browser login turned on from the $why offer; the game is downloading, asked first")
            else go()
        }
        loginPrompt = HomeLoginPrompt(this) { login ->
            settingsView.invalidate()
            NativeLogin.logEvent("sign-in: login saved (the login form)")
            // the game never re-reads login.txt in place (test4): it restarts at once and the next start signs in with the new login -
            // after Update login / Change login (restartOnSave), and (issue 585, the user's ruling 2026-11-23) after a save from the
            // start screen's form while this run's game waits at its own login screen ([HomeLogin.saveRestarts])
            val updating = restartOnSave && LauncherHooks.gameUp()
            val waiting = !updating && LauncherHooks.pkg != null && loginSaveRestarts()
            restartOnSave = false                  // the hold ends here: RESTARTING shows at once
            val restartNow = updating || waiting
            // a download asks first (#576's card): the note says the login waits for the next start until Restart anyway
            val asks = restartNow && ReportNotice.restartAsks(NativeLogin.downloadingNow, LauncherHooks.gameUp())
            if (LauncherHooks.pkg != null) {
                loginNote = if (restartNow && !asks) null else "Saved. The game signs in by itself the next time it starts."
                loginShow()
            }
            else signIn(login, explicit = true)
            SetupBridge.loginSaved()
            if (restartNow) loginRestartOrAsk(if (updating) "login updated" else "login saved while the game waits at its login screen")
        }
        setupPanel = SetupPanel(this)
        chooserPanel = ChooserPanel(this)
        SetupBridge.openReport = { ui.post { if (!shell.hostGone()) openReport() } }
        ends.own(SetupBridge::openReport, null)
        // the stream's settings on THIS screen (the user, 2026-11-18: they showed on the top screen and the pad went "all wacky"): every
        // route opens Settings > Performance with the Stream settings band; over the waiting screen the stream's top hands the presses
        SetupBridge.openStreamSettings = { ui.post { if (!shell.hostGone()) openStreamSettings() } }
        ends.own(SetupBridge::openStreamSettings, null)
        SetupBridge.streamPadHolds = { streamLift && room == Room.SETTINGS && settings.perf.openTile == PerformanceTileModel.STREAM }
        ends.own(SetupBridge::streamPadHolds, { false })
        SetupBridge.streamPad = { k -> ui.post { if (streamLift && !shell.hostGone()) settings.pad.directKey(k) } }
        ends.own(SetupBridge::streamPad, null)
        settings.perf.onStreamBand = { open -> if (!open) ui.post { streamLiftEnd() } }
        SetupBridge.openSavedReport = { ui.post { if (!shell.hostGone()) openSavedReport() } }
        ends.own(SetupBridge::openSavedReport, null)
        SetupBridge.reportKey = { code, down ->
            (::reportPage.isInitialized && reportPage.key(code, down)) ||
                (::reportNotice.isInitialized && reportNotice.asking && (!down || ReportPage.Model.keyName(code)?.let { reportNotice.padKey(it) } == true))
        }
        ends.own(SetupBridge::reportKey, null)
        // the 5 minutes ran out: the report is saved by itself (no browser mid-game) and its note waits in Settings / the setup screen
        ReportFlow.init(this)
        // (the leak fix's review: process-wide and host-free - it needs only the application - so it stays when this host goes: a
        // recording that runs out while no host exists, a memory release or a refused reopen, still saves its report)
        DiagLog.onEndedByItself = reportAutoSave(applicationContext)
        ends.add(DiagLog.onChange(weakly(this) { h -> h.ui.post { h.ui.removeCallbacks(h.recTick); h.recTick.run() } }))
        SetupBridge.openLoginForm = { loginPrompt.open() }
        ends.own(SetupBridge::openLoginForm, null)
        // a refused saved login (M3): "Update login" = the same form, then the game restarts by itself with it (test4 ruling)
        SetupBridge.updateLogin = { restartOnSave = true; loginPrompt.open() }
        ends.own(SetupBridge::updateLogin, null)
        // "Enter it on the game screen": the headline says so, the buttons stay; the keyboard opens on the TOP screen for the user
        SetupBridge.enterOnGame = { signInCheck.type(); SetupBridge.keyboard(true); signInStep() }
        ends.own(SetupBridge::enterOnGame, null)
        // one WCLOGIN line per sign-in button (bug 2 of test3: one log read must time it); never anything of the login itself
        SetupBridge.log = { NativeLogin.logEvent(it) }
        combatKeep = CombatKeepHost(ui,
            tap = { cells -> TapBridge.tapsSpaced(this, talentsPad ?: spellsPad, cells, 300L) },
            column = { id -> lastBook?.let { b -> SpellsModel.tabSpells(b).firstOrNull { (it.spellId ?: it.actionId) == id }?.let { SpellsModel.bindCells(b, it) } } },
            bookReady = { lastBook != null },
            fighting = { homeView.inFight() })
        LauncherHooks.cleanExit = { why, done -> ui.post { cleanExit(why, done) } }
        ends.own(LauncherHooks::cleanExit, null)
        // SLEEP (the user's ruling 2026-12-05, LidSleep): the fight it waits out, the parked reader woken before it acts, the game's own
        // Log Out (the rested area) and the countdown's Cancel (the lid opened during a safe close)
        LidSleepRun.fight = { homeView.inFight() || lastBook?.combat == true }
        ends.own(LidSleepRun::fight, null)
        LidSleepRun.wake = { why -> ui.post { sleepWake(why) } }
        ends.own(LidSleepRun::wake, null)
        LidSleepRun.logout = { done -> ui.post { sleepLogout(done) } }
        ends.own(LidSleepRun::logout, null)
        LidSleepRun.cancelCount = { ui.post { sleepCancelCount() } }
        ends.own(LidSleepRun::cancelCount, null)
        QuestWatchKeep.init(this)
        // the custom pin (CustomPin), kept per character across restarts
        getSharedPreferences("custompin", MODE_PRIVATE).let { prefs ->
            CustomPin.init(object : CustomPin.Store {
                override fun get(k: String): String? = prefs.getString(k, null)
                override fun put(k: String, v: String?) { prefs.edit().apply { if (v == null) remove(k) else putString(k, v) }.apply() }
            })
        }
        TaxiNet.init(this)                                // which known flight points connect, per character (b-route-unknown-taxi)                         // the watch list kept per character (the user's "Restore silently")
        AllIcons.busy = { homeView.inFight() }                            // the background icons wait while the player fights
        ends.own(AllIcons::busy, { false })
        if (LauncherHooks.pkg != null) {
            NativeLogin.onTrafficSample = { rx, tx -> signInCheck.traffic(NativeLogin.firstReadAt, rx, tx) }
            ui.post(signInTick)
        }
        ui.postDelayed(guardTick, 3000L)                                 // the exit guard: no room ever without a working B
        // #147: the add-ons' silence; the triage (2026-11-14): a clock per game run, re-checked every minute (AddonSilence.Watch)
        hostUpAt = SystemClock.elapsedRealtime(); ui.postDelayed(silenceTick, 1_000L)
        startView.onHow = { startHow = true; startAddonsStep() }
        // the user relaying a player (2026-11-13, "it keeps reinstalling ... 'waiting for game'"): an add-on install that failed at this
        // Play (LauncherSetup) is said on Home at once, with the reason; the add-ons' own documents hide nothing here (none will come)
        // (a failed UPDATE keeps the old set in place, which still runs: only the silence check speaks then)
        ui.postDelayed({
            val l = LauncherSetup.last
            if (!shell.hostGone() && l != null && !l.ok && l.action == "install" && !docFlowSeen) addonsNotice("the add-on install failed")
        }, 4000L)
        // the saved login is changed in Settings (the user 2026-10-08: "Change saved login" moves there)
        settingsView.loginSaved = { HomeLoginStore.has(this) }
        settingsView.onLogin = { loginPrompt.open() }
        settingsView.loginRow = true
        settingsView.onReport = { openReport() }
        // m62 Smart buffs: the Settings section reads the latest padmap, edits by taps, names a spell by the book's two taps
        settingsView.smartDoc = { lastPadMap?.smartBuffs }
        settingsView.petB = { petBNow }                                     // B: pet follow's row (a pet class only)
        settingsView.swapDoc = { PadMapModel.swapDoc(lastPadMap) }          // m240: the melee / range swap's tile
        settingsView.startDoc = { PadMapModel.startDoc(lastPadMap) }        // m252: Combat bars start's tile
        settingsView.padTabTaps = { cells -> padTabTap(cells) }
        settingsView.smartNow = { lastPadMap?.smartY?.kind }                // m127: the row Y would act on now
        settingsView.smartTaps = { cells -> TapBridge.tapsSpaced(this, spellsPad ?: questsPad, cells, 120L) }   // the user 11-11: Pick added nothing - a repeated cell inside 0.25 s was swallowed (as Polestar's digits)
        settingsView.smartSpellCells = { name ->
            lastBook?.let { b -> SpellsModel.tabSpells(b).firstOrNull { it.name == name }?.let { SpellsModel.bindCells(b, it) } }
        }
        settingsView.onReportSendNow = { DiagLog.stopRecording(); sendReport(ReportFlow.description.ifBlank { "(sent from Settings while recording)" }) }
        settingsView.onReportOpenSaved = { openSavedReport() }
        // General > Support the Project (the user, 2026-11-19): the Ko-fi page, opened as the report's issue opens (openUrlOnTop)
        settingsView.onOpenUrl = { url -> openUrlOnTop(url).also { DiagLog.event("app", "support link opened: $it") } }
        // General > Reset (the user, 2026-11-19: "reset to defaults buttons, split into four"; ResetPlan / ResetRun / ResetFlow): the
        // pop-up's Yes runs it - the add-on's half first while the game takes taps (the pause row's 20-27), then the app's, then Reload
        settingsView.onReset = { b, all -> resetFlow.start(b, all); settingsView.invalidate() }
        settingsView.resetWho = { resetWho() }
        settingsView.resetWord = { b -> resetFlow.word(b) }
        settingsView.resetBusy = { resetFlow.busy }
        settings.pad.padOverride = { k ->
            (::reportPage.isInitialized && reportPage.isOpen && run { reportPage.padKey(k); true }) ||
                (::pathReview.isInitialized && pathReview.isOpen && run { pathReview.padKey(k); true }) ||
                (::layoutPage.isInitialized && layoutPage.isOpen && run { layoutPage.padKey(k); true })
        }
        // the layout editor's page takes B itself (one step back, then out): the capture's B never leads Home while it shows
        settings.pad.overlayOpen = { ::layoutPage.isInitialized && layoutPage.isOpen }
        settingsView.onEditLayout = { if (::layoutPage.isInitialized && LauncherHooks.gameUp()) { layoutPage.open(); settings.pad.resyncB() } }
        if (LauncherHooks.pkg != null) {
            startView.firstLabel = "Save your Battle.net login"; startView.firstW = 680f      // the longer words
            sweepTrigger()
            NativeLogin.onChange = { if (!shell.hostGone()) { loginShow(); downloadLine() } }
            ends.own(NativeLogin::onChange, null)
            NativeLogin.bottomState = { bottomState() }
            ends.own(NativeLogin::bottomState, null)
        }
        loginWatch = HomeLoginWatch(
            // the games whose login screen can be up: GameNative's and WoW Forever's logs, each with the package that writes it
            // (the private share: WoW Forever only, at the log GameLocator found on the device)
            // INSIDE THE ONE APP (the launcher, whatever its package is called): its own game only (S5 bug 2026-10-08: the row
            // waited forever because the list had the launcher's OLD package name)
            // the game's log from the ONE chosen game root (test11: the hard-coded old default missed Documents/WoW Forever)
            logs = { LauncherHooks.pkg?.let { own -> listOf(gameLog() to own) }
                ?: if (BuildConfig.SHARE) listOf(gameLog() to "app.wowforever")
                     else listOf(LogTail.DEFAULT_PATH to "app.gamenative", gameLog() to "app.wowforever",
                         gameLog() to GameLocator.DSLAUNCHER) },
            onChange = { s ->
                loginNote = null; loginShow(); awayShow()
                // the game's log, when its buffer has it: a refused sign-in at once (M3)
                if (s.phase == HomeLogin.Phase.FAILED) signInCheck.fatal(System.currentTimeMillis())
            },
            memo = HomeLoginStore.legalMemo(this))
        setupRunner = SetupRunner(this)
        setupView = SetupView(this).apply {
            visibility = View.GONE
            onSetUp = { setupGo() }
            onNotNow = { setupDeclined = true; close() }
            onDismiss = { close() }
        }
        // the user 2026-11-12: the "New spell" card is scrapped (Home's one-at-a-time prompt asks about each learned spell)
        spellsOverlay = SpellsOverlay(this,
            // ONE controller reader at a time (home's finding): the Bind box reads the triggers only while the Cast view's is off
            otherReader = { castView.isShown },
            // the Bind box's controller picture, drawn by the Cast room as it draws its own sets (false = no layout yet: stand-ins)
            drawSet = { c, set, dpad, face, lit, icon, fight, hold, holdLit -> castView.drawSet(c, set, dpad, face, lit, icon, fight, hold, holdLit) },
            onTap = { col -> spellsTap(col) },                    // b37: the Bind box's Normal / In combat
            onCastBarTaps = { cells -> castBarTaps(cells) },        // GitHub #43 cb3: the box's Cast bar tab and its slots
            // Book b59 / bags-bindbox1: a finger's Keep / Undo / Back in the box the Bags room hosts (a bag item's): Bags' own A / B
            // bags-gear1 (Character c19): the Character room hosts one for a worn piece: its own boxa / boxb cells
            onHostKey = { k -> if (room == Room.MACROS && ::macrosView.isInitialized) macrosView.boxKey(k)
                else if (room == Room.CHARACTER && ::characterView.isInitialized) characterView.boxKey(k)
                else if (::bagsView.isInitialized) bagsView.boxKey(k) })
        spellsOverlay.visibility = View.GONE
        radialView = HomeRadialView(this, strip, { questsPad }) { cells -> guestTap(cells) }
        pinPicker = BagsPinPicker(this)
        radialView.picker = pinPicker
        PreviewStage.wheelItems = { spell -> radialView.previewItems(spell) }        // f-settings-previews: the wheels' pictures
        ends.own(PreviewStage::wheelItems, { emptyList() })
        // f-radial-middle: on Home the item / spell wheel takes Home's middle slot (the columns part), mapped into the wheel's view
        radialView.homeSlot = { open ->
            if (!open) { homeView.wheelSlot(false); null }
            else if (room != Room.HOME) null
            else homeView.wheelSlot(true)?.also { r ->
                val a = IntArray(2); val b = IntArray(2)
                homeView.getLocationOnScreen(a); radialView.getLocationOnScreen(b)
                r.offset((a[0] - b[0]).toFloat(), (a[1] - b[1]).toFloat())
            }
        }
        // f-radial-behind: the wheel drawn by Home, under its columns, in the wheel view's coordinates moved onto Home's
        radialView.under = { on ->
            homeView.wheelPainter = if (!on) null else { c ->
                val a = IntArray(2); val b = IntArray(2)
                homeView.getLocationOnScreen(a); radialView.getLocationOnScreen(b)
                val save = c.save()
                c.translate((b[0] - a[0]).toFloat(), (b[1] - a[1]).toFloat())
                radialView.drawUnder(c)
                c.restoreToCount(save)
            }
        }
        radialView.underRedraw = { homeView.wheelRedraw() }
        // fix/radials-clip-castbar: Home re-fitted the open wheel (its page laid again under it: a fight began or ended), mapped as above
        homeView.onWheelSlot = { r ->
            val a = IntArray(2); val b = IntArray(2)
            homeView.getLocationOnScreen(a); radialView.getLocationOnScreen(b)
            r.offset((a[0] - b[0]).toFloat(), (a[1] - b[1]).toFloat())
            radialView.reslot(r)
        }

        // test26 (the user: "Same thing with the top radial button exactly"): the item / spell wheel shares the pause's guest ("radial"),
        // so its close is made final the same way: B dropped, the guest's late "home" muted, the disc blue before it shows again
        radialView.onClosed = {
            homeView.overlayClosed()                                       // #540: its B is the wheel's, not Home's shrink
            homeView.dropB("pad:radial", HomeBGlyph.WHEEL_MUTE_MS)
            discB("the wheel closed")
            strip.snapRed()
        }
        // b-radial-exclusive (1.0.9, the user: "while another overlay is open, a player should not be able to acutally open the class
        // radials"): one overlay at a time
        // b-class-takeover: the class wheel holds the controller (the guest "class") and casts through the "classr" row
        castView.onClassHold = { hold ->
            classFreeTry++
            val sent = guestTap(GuestPad.cells(questsPad, "class", hold))
            Log.i("WCLOG", "class radial: ${if (hold) "hold" else "free"} ${if (sent) "sent" else "not sent (no qact row)"}")
            if (!hold) { val mine = classFreeTry; ui.postDelayed({ classFreeCheck(mine, 1) }, CLASS_FREE_CHECK_MS) }
            // b-game-wheel-shut (the user: "do what we need to do so that it works how I want"): the same chord opened the GAME's own wheel
            // (a toggle that keeps the right stick until pressed again): its secure cell hides it, at our open and again at our close
            castView.gameWheelShutCol()?.let { col ->
                val shut = TapBridge.tap(this, questsPad, "classr", col) { why -> Log.i("WCLOG", "class radial: game wheel shut refused ($why)") }
                Log.i("WCLOG", "class radial: game wheel shut ${if (shut) "sent" else "not sent"} (${if (hold) "open" else "close"})")
            }
        }
        castView.onClassPick = { col -> TapBridge.tap(this, questsPad, "classr", col) { why -> Log.i("WCLOG", "class radial: cast refused ($why)") } }
        castView.onClassChordLog = { what ->
            Log.i("WCLOG", "class radial: $what capHolder=${capHolder.ifEmpty { "-" }} room=${room.name} pause=${pauseView.isOpen} " +
                "wheel=${radialView.isOpen} tool=${homeView.toolWanted()} barCursor=${barSelect.open}")
        }
        castView.overlayOpen = { overlayUp() }
        // #540: Home's B watch leaves a B alone while one of these overlays has it (and just after it closed one: overlayClosed)
        homeView.overlayOpen = { radialView.isOpen || (::pauseView.isInitialized && pauseView.isOpen) || tradOpen() || barSelect.open }
        // MOVABLE HOME P2, EDIT MODE: its ribbon in the room bar's XP track and the disc's gold tick (a touch on it is Done), the DS
        // toolbar's switch at Done (the Settings row's own route), the behaviour rows through BottomTiles.press with this host's env, the
        // bar's slots (the Controller room's Tap-to-cast tab) and the chat's filters (the Chat room's checklist)
        homeView.onEditChrome = { v ->
            strip.editRibbon = v?.let { ev -> { c: android.graphics.Canvas, w: Float, top: Float, g0: Float, g1: Float -> ev.drawRibbon(c, w, top, g0, g1) } }
            strip.editTick = v != null
            // the iPhone-style edit mode: the ribbon slides over the XP track, the rooms shrink and wiggle
            strip.editRibbonK = v?.let { ev -> { ev.ribbonK() } }
            strip.editTouch = v?.let { ev -> { x: Float, y: Float, action: Int -> ev.ribbonTouch(x, y, action) } }
            // P4: the room bar's rooms in edit mode (1518 build 2: each one an app, the bar no widget): the cursor's box, the touches
            strip.editBar = v?.let { ev -> { c: android.graphics.Canvas, layer: Int -> ev.drawBar(c, layer) } }
            strip.editBarTouch = v?.let { ev -> { e: MotionEvent -> ev.barTouch(e) } }
            strip.editPose = v?.let { ev -> { r: Room, out: FloatArray -> ev.roomPose(r, out) } }
            // 1518 build 2: each room an app - its "-" badge, the "+" spot at the bar's end while a room is hidden
            strip.editApps = v?.apps()
        }
        homeView.editRibbonRedraw = { strip.invalidate() }
        homeView.onEditPress = { key, k -> BottomTiles.press("", key, k, BottomTiles.Env(lastDpad, GameUi.character)) { on -> dpadSet(on) } }
        // (edit tabs, the review: each tab's Edit slots opens that situation's bar - In combat's, Party mode's, else WoW Defaults')
        homeView.onEditSlots = { t -> controllerView.openOnCastBar(t.bar); pickRoom(Room.CONTROLLER) }
        // cb20 (the user, 2026-12-06: "Tap an empty slot's +"): the Controller room's chooser on that slot (WoW Defaults > Tap to cast);
        // the room's put lands there and Home comes back once the add-on says so ([castAddSlot], the castbarack)
        homeView.onCastAdd = { i ->
            if (homeView.inFight()) homeView.castHint(null, CastBarArrange.FIGHT_HINT)
            else { castAddSlot = i + 1; castAddBar = 1; controllerView.openOnCastBar("castbar", i + 1, chooser = true); pickRoom(Room.CONTROLLER) }
        }
        // MORE BARS (issue 653): a More bar's + - the room on that bar's page with its chooser open on the slot (page-4 code 15, 31: the
        // add-on opens it, so no second pick follows); its Edit slots - the same page, no chooser (15, 30)
        homeView.onCastAddBar = { b, i ->
            if (homeView.inFight()) homeView.castHint(null, CastBarArrange.FIGHT_HINT)
            else { castAddSlot = i + 1; castAddBar = b; controllerView.openOnCastBar(CastStripModel.xView(b), i + 1, chooser = true); pickRoom(Room.CONTROLLER) }
        }
        homeView.onEditSlotsBar = { b -> controllerView.openOnCastBar(CastStripModel.xView(b)); pickRoom(Room.CONTROLLER) }
        // the More bars count from Edit Home or Settings: the add-on hears it at once (Y in the room steps the bars that are on)
        HomeSettings.onMoreBars = { _ -> ui.post { controllerView.moreBarsSync(); homeView.dockCastTabSync() } }
        HomeSettings.xNoRoom = { homeView.xNoRoomNow() }                // (Settings' More bars line: a placed bar with no room on Home)
        // both are process-wide hooks that hold this host: owned, so its end takes them off (HostsReleasedTest, 12-17: every host that
        // went stayed reachable through them, a host let go for memory too)
        ends.own(HomeSettings::onMoreBars, null); ends.own(HomeSettings::xNoRoom, null)
        homeView.onEditFilters = { showChatRoom(); chatView.post { chatView.openFilters() } }
        // 1518 (the autosave): the add-on hears the record's D-pad sides and fight bar only once edit mode is not live (Done, Discard,
        // a fight, another room); while it is, the pictures preview the draft
        homeView.onEditLive = { on ->
            // EditPreview: the top screen's preview on (edit mode live) or off (Done, Discard, a fight, another room) first
            ui.post { lastDpad?.let { previewCheck(it) } }
            if (!on) ui.post { lastDpad?.let { mirrorCheck(it); topCheck(it); castCheck(it); swingCheck(it) } }
        }
        homeView.onEditPreview = { ui.post { lastDpad?.let { previewCheck(it) } } }
        homeView.onEditChanged = { on ->
            lbEval(); trackSync(); strip.invalidate()
            // the 1515 merge: a key question that waited for edit mode is looked at again once edit mode has ended
            if (!on && keyAskDpad != null) { ui.removeCallbacks(keyAskTick); ui.postDelayed(keyAskTick, 500L) }
        }
        // the 1515 merge: edit mode never opens while the key question is up (shown, or waiting for the controller)
        homeView.editBlocked = { !KeyPick.editMayOpen(keyAskOpen) }
        BottomTiles.editHome = { editHome("Settings' Edit Home tile") }
        ends.own(BottomTiles::editHome, null)
        pauseView = HomePauseView(this, strip, { questsPad }) { cells -> guestTap(cells) }
        pauseView.onSlide = { t -> slideBarsUp = true; pauseSlideAll(t) }          // feat/pause-power: Home's controller goes up
        // the open's REVERSE after the wheel has gone (the user 2026-10-09: "it needs to have a reverse animation for when the B button
        // gets pressed"): the same quick time; input is already the room's / Home's (the wheel is gone in the B frame)
        pauseView.onClose = { from ->
            homeView.overlayClosed()                                       // #540: the pause / context radial's B is not Home's shrink
            // test26 (the user: "Now it changes blue and still goes back to red with the b button at the bottom before transitioning back
            // to blue"): the pause's own guest made B lead Home, so the bar's disc (hidden under the hub) still wore its red B look and
            // played it out after the hub landed. The close is final: that B is dropped now, the guest's late "home" says nothing for
            // WHEEL_MUTE_MS, and the disc is plain blue before it shows again (no red-to-blue flow); only Start brings the pause back
            homeView.dropB("pad:radial", HomeBGlyph.WHEEL_MUTE_MS)
            discB("the pause closed")
            strip.snapRed()
            // test40 (the user: "slide the rooms down out of view"): the rooms' bar comes back up with the hub's glide onto it
            stripBack?.cancel()
            if (strip.translationY > 0f) stripBack = android.animation.ValueAnimator.ofFloat(strip.translationY, 0f).apply {
                duration = HomePauseView.GLIDE_MS.toLong()
                interpolator = stripIn
                addUpdateListener { a -> strip.translationY = a.animatedValue as Float }
                start()
            }
            Log.i("WCLOG", "pause: rooms bar back up (${HomePauseView.GLIDE_MS.toInt()} ms)")
            pauseBack?.cancel()
            if (from <= 0f) pauseSlideAll(0f)
            else pauseBack = android.animation.ValueAnimator.ofFloat(from, 0f).apply {
                duration = (UiKit.PAUSE_OPEN_MS / HomePauseView.SPEED * (from / UiKit.PAUSE_OPEN_MS)).toLong().coerceAtLeast(16L)
                addUpdateListener { a -> slideT = a.animatedValue as Float; pauseSlideAll(slideT) }
                start()
            }
            singleSync("the pause closed")
        }
        pauseView.onPick = { s -> pausePick(s) }
        // single screen mode (the user's pick "Icon on Y"): the button below Edit's refusal and the wheel's top-screen look
        pauseView.single = single != null
        pauseView.screensRefusal = { SingleScreen.refusal(singleAsk()) }
        // the review (2026-11-25): Edit (X) in a fight while Home's page is not drawn - the wheel's red line says it (two screens: Edit
        // Home's own pencils flash, as before)
        if (single != null) pauseView.editRefusal = { if (homeView.fightShown()) SingleScreen.NOT_FIGHT else null }
        // feat/pause-power: THE POWER BUTTON (the user, 2026-11-18): its prompt's line, and Close. feat/exit-now (the user's pick
        // 2026-11-24, "Keep the confirm, allow in fights"): Close = DS Forever closes at once (ExitNow, as the Menu's Exit game), in a
        // fight too (no refusal any more); the old sequence ([PausePower.Sequence]) only without the launcher
        pauseView.streaming = { SetupBridge.endSession != null }
        pauseView.onPower = { LauncherHooks.exitNow?.invoke(ExitNow.POWER) ?: powerOff.run() }
        pauseView.polestar = { mapView.polestarCanSkip() to mapView.polestarCanPrev() }      // pk1: its Skip / Previous step slices
        pauseView.legacyOff = { LegacyModel.wheelOff(lastLegacy) }                           // feat/legacy-room: greyed until unlocked
        // THE TARGET RADIAL: the pause wheel's slide, close and place; a pick runs as the party menu's entries do
        targetRadial = TargetRadialView(this, strip, { questsPad }) { cells -> guestTap(cells) }
        // Quests q69: the pet's Rename types on its own keyboard (Chat's borrowed field, as the Macros room's), over the wheel
        targetRadialKb = targetRadial.makeKeyboard()
        targetRadial.tapSpaced = { cells, gap -> TapBridge.tapsSpaced(this, questsPad, cells, gap) { w -> Log.i("WCHOME", "context radial: rename taps: $w") } }
        // 1.0.18 (the user: "When holding LB i want the bottom screen to shift around like when opening a radial ... the players bar with
        // the A button glyph ... a cross layout of the other 4 party members with the dpad glyphs ... We are just visualizing it"): on
        // Home, LB alone held (CastView's reader) slides Home's panels aside - Party mode's view with them - and shows the targeting
        lbView = LbPartyView(this)
        // 1.0.19: Home's sides move only far enough for the picture (LbPartyView.SIDE_PX)
        lbView.onSlide = { t -> if (room == Room.HOME && !pauseView.isOpen && !tradOpen()) homeView.pauseSlide(t, LbPartyView.SIDE_PX) }
        // fix/menus-fit: the picture stands on Home's page as laid (HomeView.lbPlace: the band now, the line between the columns),
        // moved into the picture's own coordinates
        lbView.place = {
            if (room != Room.HOME || !homeView.isShown || homeView.width == 0) null else {
                val a = IntArray(2); val b = IntArray(2)
                homeView.getLocationOnScreen(a); lbView.getLocationOnScreen(b)
                val p = homeView.lbPlace()
                // (Classic at rest: 1516's top, already in the picture's own coordinates; under a grown band: fitted, as every layout)
                p.copy(cx = p.cx + (a[0] - b[0]), top = p.top + if (p.classic) 0 else a[1] - b[1])
            }
        }
        // issue 768 (the user, 2026-12-31): LB held and a finger on a member = Party mode's Touch action on that member
        lbView.canTap = { i -> PartyTaps.now(PartyModel.live.cfg, i) != null }
        lbView.onTap = { i ->
            val cells = PartyTaps.now(PartyModel.live.cfg, i)
            if (cells == null || !PartyModel.live.tapsAllowed(SystemClock.uptimeMillis())) Log.i("WCHOME", "LB: tap on $i refused (the roster just changed, or no cell)")
            else {
                val sent = TapBridge.taps(this, questsPad, cells) { why -> Log.i("WCHOME", "LB: tap on $i not sent: $why") }
                Log.i("WCHOME", "LB: tap on $i ${if (sent) "sent" else "not sent"} (alone: ${LbMap.tap}, quick tap: ${LbMap.tapWindow ?: "not said"})")
            }
        }
        // fix/lbrb-wheels: the FRIENDLY bumper alone (RB while the game swaps its target bumpers), and again when the swap changes
        castView.onShoulders = { lb, rb -> shLb = lb; shRb = rb; lbAloneNow = LbPartyView.friendlyAlone(lb, rb, castView.swapTargets()); lbEval() }
        castView.onSwapTargets = { sw -> lbAloneNow = LbPartyView.friendlyAlone(shLb, shRb, sw); lbEval() }
        // hold to talk's pop-up: a finger on a chat tab picks it (as LB / RB do)
        castView.onTalkTab = { key -> if (talkPanelUp() && talkTabs.pick(key)) {
            holdTalk.tabTouched(SystemClock.uptimeMillis()); Log.i("WCHOME", "hold to talk: chat $key (touch)"); talkDraw() } }
        // 1.0.20: the class wheel's close done (its column back over it): the LB picture's turn
        homeView.onClassIdle = { lbEval() }
        castView.onButtonsAlso = { m -> lbView.buttons(m) }
        // 1.0.19: a touch on a controller button presses the game's own action (ActionBar.lua's "tcast" row)
        castView.onTouchCast = { cell -> TapBridge.tap(this, questsPad, "tcast", cell) { why -> Log.i("WCLOG", "touch cast refused ($why)") } }
        // the context menus' icons (the raid markers too) asked for early, so the phone's icon harvest has them before a wheel opens
        ui.postDelayed({ runCatching { MenuIcons.prefetch() } }, 8_000L)
        targetRadial.onSlide = { t -> slideBarsUp = false; pauseSlideAll(t) }      // the controller stays (f-pause-bars)
        targetRadial.onClose = { from -> pauseView.onClose(from) }
        targetRadial.barsBottom = { pauseView.barsBottom?.invoke() ?: 0f }
        targetRadial.onDo = { d, name -> targetDo(d, name) }
        // Home's portrait menu: the context radial (the user: "no more drop down menus in any of those places"); the map module holds the
        // controller, so the wheel reads it (READ) and the map ignores its keys meanwhile
        mapView.radialOpen = { tradOpen() && targetRadial.opener == "portrait" }
        mapView.onPortraitRadial = { name ->
            targetRadial.open("portrait", TargetRadialView.Input.READ, name, { d, _ ->
                when (d) {
                    is PlayerMenu.Do.Run -> mapView.onPlayerMenuRun?.invoke(d.id)
                    is PlayerMenu.Do.Secure -> mapView.onPlayerMenuSecure?.invoke(d.col)
                    is PlayerMenu.Do.Refused -> mapView.note(d.why)
                    else -> {}
                }
            }, {})
        }
        pauseView.inFight = { homeView.inFight() }
        // VOICE TO TEXT (the user's picks 2026-11-16): the microphone question never in a fight; Android's question on THIS screen (the
        // game's never covered: this window hides until it closes); the on-device recognizer's name hints (never logged)
        Voice.inFight = { homeView.inFight() }
        ends.own(Voice::inFight, { false })
        Voice.askMic = { openOnBottom(VoiceAskActivity::class.java, "Voice") { VoiceMic.onClosed = it } }
        ends.own(Voice::askMic, null)
        Voice.hints = {
            (chatView.voiceNames() + bagsView.bagItems().map { it.third.optString("name") })
                .map { it.trim() }.filter { it.length in 2..40 && !it.startsWith("Loading") }.distinct().take(Voice.MAX_HINTS)
        }
        ends.own(Voice::hints, { emptyList() })
        // feat/text-input: the keyboard's suggestion strip knows the same game words (on the device only); the chat's names are never corrected
        TypingWords.game = Voice.hints
        ends.own(TypingWords::game, { emptyList() })
        TypingWords.names = { chatView.voiceNames() }
        ends.own(TypingWords::names, { emptyList() })
        pauseView.barsBottom = {
            if (room != Room.HOME || !homeView.isShown || homeView.barsBottom() <= 0f) 0f else {
                val a = IntArray(2); val b = IntArray(2)
                homeView.getLocationOnScreen(a); pauseView.getLocationOnScreen(b)
                homeView.barsBottom() + (a[1] - b[1])
            }
        }
        shell.setHostContent(boxAll(object : FrameLayout(this) {
            // b-release-spirit (test16: a bottom-screen dialog press reached nothing, not even the dialog's own view): while a dialog
            // shows, a finger's DOWN says which view on top took it, so one log read tells "covered" from "pressed"
            override fun dispatchTouchEvent(e: MotionEvent): Boolean {
                FramePace.touched(android.os.SystemClock.uptimeMillis())          // 1529: a touch = full rate for a moment
                val r = super.dispatchTouchEvent(e)
                if (e.actionMasked == MotionEvent.ACTION_DOWN && ::dialogView.isInitialized && dialogView.visibility == View.VISIBLE) {
                    val above = (indexOfChild(dialogView) + 1 until childCount).map { getChildAt(it) }
                        .filter { it.visibility == View.VISIBLE }.map { it.javaClass.simpleName.ifEmpty { "view" } }
                    android.util.Log.i("WCDLG", "finger down at ${e.x.toInt()},${e.y.toInt()} with a dialog up; visible above it: " +
                        (above.joinToString().ifEmpty { "none" }) + (if (r) "" else "; nobody took it"))
                }
                return r
            }
        }.apply {
            singleHostRoot = this
            addView(root, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // hub81: breath or fatigue under 25 %: the bottom screen's edges pulse red, over the rooms and the bar (single screen mode: the top
            // screen's own window, singleBreathSync)
            addView(breathEdge.also { it.enabledHere = single == null }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // the bar selector's cursor and hint plate: over the rooms and the bar (it takes no touch)
            addView(barSelect, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // the Spellbook's Bind box and card: over the rooms and the bar, under the NPC windows and the dialogs
            addView(spellsOverlay, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(radialView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(pauseView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(targetRadial, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(targetRadialKb, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM))
            addView(lbView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // the radial's pin picker: over the room only (the bar stays below it)
            addView(pinPicker, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply { bottomMargin = Strip.HEIGHT })
            addView(interactView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // 1.0.8: the Chat keyboard for the NPC windows' fields (Send Mail, the auction-house search), along the bottom over them
            addView(interactKb, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM))
            // the game's dialogs lie over everything, an NPC window included
            addView(dialogView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // the start screen lies over all of it, and goes with the game's first current word
            addView(startView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // the launcher's setup (Track C): over the start screen before Play, its sign-in pop-ups over the rooms in the game
            addView(setupPanel, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // the start-up chooser (Local / Streaming): over the setup; only before a mode is entered (or Streaming's page)
            addView(chooserPanel, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // our own Battle.net sign-in's prompt (LATER 29): over the start screen, whose gear / first button opens it
            addView(loginPrompt, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // the self-setup's prompt and progress: over the start screen too
            addView(setupView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // Record 5 minutes' indicator (board f-problem-report): over everything, top right; a tap stops the recording
            // the report page (board f-problem-report): over the rooms and the setup, under the REC badge
            reportPage = ReportPage(this@CompanionHost).apply {
                openUrl = { url -> openUrlOnTop(url) }
                onClosed = { DiagLog.event("report", "report page closed") }
            }
            addView(reportPage, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // SafePath's review (b-safepath-review): over Settings as the report page is, opened by Route data's "Review paths"
            pathReview = SafePathReview(this@CompanionHost).apply { onClosed = { DiagLog.event("safepath", "review closed") } }
            addView(pathReview, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // the layout editor's page: over the Settings room only (the bar stays below it, a touch there leaves the room and closes it);
            // B out of it puts Settings' cursor on its tab row, so the next B goes Home
            layoutPage = LayoutView(this@CompanionHost).apply {
                onClosed = { toTabs -> DiagLog.event("layout", "editor closed"); if (toTabs) settings.pad.backToTabs() else settings.pad.resyncB() }
            }
            addView(layoutPage, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                .apply { bottomMargin = Strip.HEIGHT })
            reportPage.onSend = { words -> sendReport(words) }
            // Send report's notice on Home (compiling, then ready / failed)
            reportNotice = ReportNotice(this@CompanionHost).apply {
                onOpen = { s -> if (openUrlOnTop(s.url)) ReportFlow.clearPending() }
                // #576: Restart anyway on the downloading card
                onRestartAnyway = {
                    SetupBridge.log?.invoke("restart: anyway (the game was downloading)")
                    // issue 585: the card asked for a saved login's (or the Browser login offer's) restart, or for Settings' own; a
                    // game gone meanwhile restarts nothing (its next start uses the new login / Browser login anyway)
                    val then = restartAskThen
                    restartAskThen = null
                    when {
                        then == null -> restartFromSettings()
                        LauncherHooks.gameUp() -> then()
                        else -> SetupBridge.log?.invoke("restart: the game is gone already, nothing restarts")
                    }
                }
                onDismiss = { SetupBridge.noticeAsking = false }
                onOpenUrl = { url -> if (openUrlOnTop(url)) ReportFlow.clearPending() }
            }
            addView(reportNotice, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            recIndicator = android.widget.TextView(this@CompanionHost).apply {
                textSize = 16f; setTextColor(android.graphics.Color.WHITE); setPadding(22, 10, 22, 10)
                setBackgroundColor(android.graphics.Color.argb(220, 150, 20, 20)); visibility = View.GONE
                setOnClickListener { DiagLog.stopRecording(); visibility = View.GONE }
            }
            addView(recIndicator, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.TOP or android.view.Gravity.END).apply { topMargin = 8; rightMargin = 8 })
        }))
        singleReady = true
        show(Room.HOME)
        ui.postDelayed(castAskTick, 1_000L)                                  // the one-time tap-to-cast bar question (CastBarAsk)

        if (!hasAllFiles()) {
            status.text =
                "needs all-files access: appops set com.jrees.wowcompanion MANAGE_EXTERNAL_STORAGE allow"
            startView.line = "The companion may not read files yet"
        }

        // a new start mark for the input gate before the log is replayed: nothing written before THIS start is current, even
        // when the Activity is recreated in the same process (quests' InputGate, the app-start rule)
        GameInput.gate.restart()
        // THE BOTTOM SCREEN COMES STRAIGHT BACK (BottomSync, 2026-11-25): a host made again (the display truly gone and back, Android's
        // own close, a memory release) opens caught up - the reader's latest state documents replayed now (old: the gate's new start
        // makes them non-current, they draw and never act), then the reader goes on from the old one's place (startTail), no whole-log
        // replay; no waiting screen while the game is in the world; the room adopted at the first current interact document (Q3)
        restored?.let { r ->
            val t0 = SystemClock.uptimeMillis()
            var n = 0
            // round 2 (the review: "DocMemory replay can count the newest documents as current and run current-only actions a second
            // time"): the replay is the OLD host's documents - every one drawn, none current ([replaying]), no tap on any route meanwhile
            // (GameInput.away), and the gate's rule starts again after it, so the resumed reader's first document starts it
            replaying = true; GameInput.away = true
            try { for (m in DocMemory.replay()) handleMessage(m).also { n++ } } finally { replaying = false; GameInput.away = false }
            GameInput.gate.restart()
            resumeAt = r.place
            // (round 2: a relaunch under way is the same game up - the last activity's game screen comes a moment later; the time asleep,
            // never the time away, shows the waiting screen)
            if (BottomSync.waitingGone(r, LauncherHooks.gameUp() || BottomSync.relaunchPending(SystemClock.elapsedRealtime()),
                    SystemClock.elapsedRealtime(), SystemClock.uptimeMillis())) startView.visibility = View.GONE
            restoreRoom = r.room.takeIf { it != Room.HOME.name }
            restoreUi = r.ui.room
            catchUpFrom = SystemClock.uptimeMillis(); catchUpWhat = "the rebuild"; catchUpByte = r.place?.offset ?: -1L
            // round 2: Home's open layer and Edit Home's session at once (Home is where a rebuild lands); the room's own state with the
            // room, at the adopt
            uiRestore(r.ui)
            DiagLog.event("app", "bottom screen rebuilt (${r.why}): $n documents replayed in ${SystemClock.uptimeMillis() - t0} ms, the log " +
                (r.place?.let { "read on from byte ${it.offset}" } ?: "read from the start") + ", room ${r.room.lowercase()}" +
                (if (restoreRoom != null) " if the game still has its window open" else "") +
                (r.ui.homeLayer?.let { ", Home's $it" } ?: "") + (if (r.ui.edit != null) ", Edit Home" else ""))
        }
        // WHERE THE GAME IS (GameLocator, one root read off the main thread): our builds follow GameNative + WoW Forever; the PRIVATE
        // share follows only the WoW Forever log the device itself names (no hard-coded paths there)
        Thread {
            // the private fork first when it is set up (the user 2026-10-08), else WoW Forever: both use the same game folder
            val wf = (if (BuildConfig.SHARE) null else GameLocator.locate(GameLocator.DSLAUNCHER)) ?: GameLocator.locate()
            game = wf
            ui.post { if (!shell.hostGone()) startTail() }
        }.start()
        // the chosen game folder changes (the launcher's Choose folder): the log follow moves with it, no restart (test11)
        getSharedPreferences(GameFiles.PREFS, MODE_PRIVATE).registerOnSharedPreferenceChangeListener(gameRootChanged)
        // the start screen's region line (the user's pick 2026-11-13): now, and at every region choice
        GameRegion.listeners.add(regionChanged); regionCheck("app start")
        // the self-setup's first look, once the start has settled
        ui.postDelayed({ setupCheck() }, 5_000L)
        loginWatch.start()
        HomeRoot.shellAlive = { RootShell.alive() }
        ui.post(rootCheck)
        directPads()
        // a look at the sign-in row with no game (the emulator has neither root nor the game; adb only):
        //   am start -n com.jrees.wowcompanion/.MainActivity --es login_preview first|saved|failed|queue|prompt
        //   the one app's rows (UI Art's look, 2026-10-08): --es login_preview native_save|native_signing|native_late|native_auth
        shell.hostIntent()?.getStringExtra("login_preview")?.let { p -> ui.postDelayed({ loginPreview(p) }, 1_500L) }

        singleCoreWire()
        singlePlayWire()
        singleNpcWire()
        singleMenuWire()
        singleBreathWire()
        ui.post(secondTick)
    }

    /** the host's once-a-second loop (named: a park stops it, the return starts it again; [repeatingTicks]) */
    private val secondTick = object : Runnable {
        override fun run() {
            if (shell.hostGone()) return  // the review: a host that went is never kept alive (and ticking) by its own loop
            // Home holds the same map (compact), so it is fed there too
            if (room == Room.MAP || room == Room.HOME || podDocks(room)) mapView.update(lastMap,
                if (lastMapAt == 0L) 0 else System.currentTimeMillis() - lastMapAt)
            GameUi.tick()
            homeView.tick()
            roomCue.tick()
            discB("no fresh word")      // on Home a B with no fresh word goes back to the house
            petBTell("tick")            // B: pet follow - a state change nothing else reported (the report's notice), a lost tell
            ui.postDelayed(this, 1000)
        }
    }

    fun onStart() {
        menuAway = false; menuTriggersSync()      // int/1536: back - a room still on the menu's stage owns ZL / ZR again
        DirectPad.start()
        if (room == Room.HOME) ui.post { partyAsk(PartyModel.Ask.HOME_SHOWN); homeView.partyHomeOpened() }     // back from the background: Party mode's documents
        TapBridge.watchPad()        // the quiet pad's clock from the start (Quests, step 0): the first tap already knows the last press
        if (unpacking) return
        // single screen mode's switch: the new window's GameUi taps wait a moment, so ONE reconcile follows the switch
        if (SingleScreen.switchedLately(SystemClock.uptimeMillis(), SingleScreen.SWITCH_HOLD_MAX_MS))
            GameUi.holdTaps(System.currentTimeMillis() + SingleScreen.SWITCH_HOLD_MS)
        GameUi.onVisible(true)
        barSelect.appBack()
    }

    /** [gameHidden]: a park (the launcher away or the screen off: nobody sees the game) - the game's own UI is left as it is.
     *  [giveBack] (round 3): a PARKED host torn down with no host sure to follow on its display (Android's close with the display gone):
     *  the park's hold goes FIRST, so the game's own UI is given back now, while the input gate may still be live (as base did at the
     *  sleep itself) - a later return may find no window and no reader to make the gate live again */
    fun onStop(gameHidden: Boolean = false, giveBack: Boolean = false) {
        if (giveBack && !gameHidden) unholdPark()
        // ROUND 2 (the review, 2026-11-26: "A parked host torn down while the user is away now taps the game's UI open, and the new host
        // taps it shut at the return"): a PARKED host torn down for good (a memory release, Android's close while away, a move or close,
        // the relaunch a reopen from Cocoon's bottom grid brings) runs its stop UNDER the park's hold - GameUi records "not in view" and
        // taps nothing (nobody sees the game then) - and the hold goes after. The next host's start finds the game's UI as it was; a
        // return that finds no bottom window to show gives it back (fork/DsForeverScreen.gameUiBack)
        try { stopBody(gameHidden) } finally { if (!gameHidden) unholdPark() }
    }

    private fun stopBody(gameHidden: Boolean) {
        Voice.stopAll()             // no recognizer keeps the microphone while the app is away (a page waiting on Android's question stays)
        menuAway = true; menuTriggersSync()       // int/1536: away (a park too) - ZL / ZR the game's again at once, as Select below
        if (unpacking) return
        // the sign-in prompt never stays open behind the app's back (its fields are cleared; the review)
        if (::loginPrompt.isInitialized && loginPrompt.isOpen) loginPrompt.close()
        // the radial never stays open (its reader, its hold) while the app is away
        if (::radialView.isInitialized) radialView.shut()
        if (::pauseView.isInitialized) { pauseView.shut(); pauseView.clearHint() }
        if (::targetRadial.isInitialized) targetRadial.shut()
        talkReset("the app went away")                                      // hold to talk: its reader goes, nothing sent
        DirectPad.shutdown()
        // nothing of the game's UI stays hidden without its replacement in view (not on a park: the game is not in view either, and a
        // park must not tap the game's UI open and shut again - BottomSync)
        if (!gameHidden) GameUi.onVisible(false)
        // Select is the game's again while the app is away (the bar selector asks for it back when it returns)
        barSelect.appAway()
    }

    // ---------------------------------------------------------------- THE BOTTOM SCREEN KEPT WHILE AWAY (BottomSync, 2026-11-25)
    // the user: "Coming back after a drop: When the bottom screen goes blank or restarts, DS Forever should come straight back on it, in
    // the same room, already caught up with the game, with no app restart"; "Like most of the time the drops happen from minimizing the
    // game or closing my thor to sleep". The launcher's bottom window is PARKED then (fork/DsForeverScreen.hide): this same host away
    // and back, every view, room, tab, scroll, NPC window and edit mode kept; only the wheels and the sign-in prompt close (Q1)

    /** uptime / wall / elapsedRealtime ms of the park (0 = not parked; round 2: elapsedRealtime - uptime = the time asleep since) */
    private var parkedAt = 0L
    private var parkedWall = 0L
    private var parkedElapsed = 0L
    /** round 2: the old host's documents are being replayed ([onCreate]: never current, they draw and never act) */
    private var replaying = false
    /** round 2: a reader asked for while parked (startTail): it starts at the return, never while away */
    private var tailWanted = false
    /** round 2: the restored room's own state (RoomKeep), laid on it when it comes back by the adopt rule */
    private var restoreUi: Map<String, String> = emptyMap()
    /** round 2: the comeback path this host was made after (BottomSync.hostMade), given back by a failed open ([abandon]) */
    private var rebuildMark: String? = null
    /** the repeating ticks that ran at the park (started again at the return) */
    private var parkTicks: List<Runnable> = emptyList()
    /** GameUi's tap hold before the park (given back at the return) */
    private var tapHoldBefore = 0L
    /** since when (uptime) the first current document is waited for, after a return / a rebuild ([catchUpWhat]): its line, once */
    private var catchUpFrom = 0L
    private var catchUpWhat = ""
    /** the reader's byte place then (the bytes it read to catch up: the line), -1 = unknown */
    private var catchUpByte = -1L
    /** a rebuilt host's snapshot (BottomSync), its room waiting for the first current interact document, the reader's place */
    private var restored: BottomSync.Snapshot? = null
    private var restoreRoom: String? = null
    private var resumeAt: LogTail.Place? = null
    val parked: Boolean get() = parkedAt != 0L

    /** every repeating ui runnable this host owns (a park stops the ones that run, the return starts them again) */
    private fun repeatingTicks(): List<Runnable> =
        listOf(secondTick, guardTick, silenceTick, padOwnerTick, leftLook, backLook, castAskTick, castTabTick, keyAskTick, signInTick, rootCheck, recTick,
            psStepTick, talkTick, playTick, singlePoll)

    /** int/1534: this host's senders to the add-on, each tried again on the main looper until the add-on says the wish (a fight: waited
     *  out every TopCombatBar.RESEND_MS). All off at the host's end (HostEnds); hold to cast's two ([holdSends]) off at a park too.
     *  The int/1534 review: taking them off once is not enough - a document the reader had posted before the end still runs here after
     *  it (LogTail.stop never waits for a poll under way), and it ran every check again: a retry posted for good (the dead host kept
     *  whole, its taps beside the next host's). So every check of them ([singleTopCheck], [mirrorCheck], [topCheck], [castCheck],
     *  [swingCheck], [previewCheck], [holdTicksCheck], [holdBumpCheck]; int/1549: [wingsCheck]) and the key question's ([keyAsk])
     *  stops first for a host that went ([sendsGone]); the process-wide part of such a late document (GameInput, HoldCast, SingleUi)
     *  still runs - the next reader goes on after it, so this host is the only one that ever reads it */
    private fun sendRetries(): List<Runnable> =
        // int/1549: the layout editor's Wings sender (wpAgain) and fix/radial-icons' (riconAgain) end with their host as well
        // the vision's Wings' fade (muAgain) too
        // Cooldown numbers' sender (cnAgain, 12-05) too; feat/app-wings' top Wings wish (awAgain)
        // the tooltip's stick hold (thAgain, feat/tooltip-scroll) and the button glyphs (gsAgain, issue 699): left queued before (12-15),
        // their host kept until they ran once more (each one's first line stops it for a host that went)
        listOf(mirrorAgain, mirrorGiveUp, topAgain, castAgain, swingAgain, pvAgain, ssAgain, wpAgain, riconAgain, muAgain, cnAgain, awAgain,
            thAgain, gsAgain, plAgain) + holdSends()
    /** hold to cast's senders (the hold time, m194; test 1533's bump, m202): every current padmap runs both checks again, so a park
     *  stops them and the return needs no restart of its own (the int/1534 review: and neither check runs while parked - a document
     *  posted before the park would start them again) */
    private fun holdSends(): List<Runnable> = listOf(holdAgain, bumpAgain)
    /** the int/1534 review: this host went (its end ran) - none of its senders taps or posts again */
    private fun sendsGone(): Boolean = ends.ended

    /**
     * AWAY (the launcher's minimize, Recents, another app over it, the screen off): onStop's body without the game's UI (the wheels and the
     * sign-in prompt close, voice off, the pad's reader shut, Select the game's), the reader paused (its place kept), every repeating
     * tick stopped, every tap held (GameInput.away, GameUi's hold), the indoor maps free to build (#568 / #573). The window itself is
     * hidden by its owner (no surface, no touch, no focus, no keep-screen-on). Main thread
     */
    fun park(why: String) {
        if (parkedAt != 0L) return
        parkedAt = SystemClock.uptimeMillis(); parkedWall = System.currentTimeMillis(); parkedElapsed = SystemClock.elapsedRealtime()
        onStop(gameHidden = true)
        tail?.pause()
        parkTicks = repeatingTicks().filter { ui.hasCallbacks(it) }
        for (r in parkTicks) ui.removeCallbacks(r)
        // int/1534: hold to cast's senders too (in a fight they waited it out every 5 s for the whole park; out of one each burned its
        // tries on taps the park refuses); the first current padmap after the return runs both again
        for (r in holdSends()) ui.removeCallbacks(r)
        guardOff()
        tapHoldBefore = GameUi.tapHold(); GameUi.holdTaps(Long.MAX_VALUE)
        GameInput.away = true
        IndoorSchedulerStep.companionGone()
        if (::chatView.isInitialized) chatView.pauseWatch()               // the review: Chat's twice-a-second watch stops too
        catchUpFrom = 0L
        BottomSync.parked()
        DiagLog.event("app", "bottom screen kept while away (room ${room.name.lowercase()}, ${parkTicks.size} ticks stopped; $why)")
    }

    /**
     * BACK, exactly as it was: the taps free again, the indoor maps' companion up, the reader on from its place (only what the add-on
     * wrote while away), the ticks that ran started again, onStart's body (GameUi.onVisible(true) is a no-op then: it never went). The
     * first current document after it is logged with its time ([catchUpFrom]). Main thread
     */
    fun unpark(why: String) {
        if (parkedAt == 0L) return
        val t0 = SystemClock.uptimeMillis()
        val awayMs = (System.currentTimeMillis() - parkedWall).coerceAtLeast(t0 - parkedAt)
        parkedAt = 0L
        GameInput.away = false
        GameUi.holdTaps(tapHoldBefore)
        IndoorSchedulerStep.companionUp(this)
        silence.resumed(awayMs)
        // round 2: a reader asked for while away (the locate thread's start, a game folder or source change) starts now, else the paused
        // one reads on from its place
        if (tailWanted) { tailWanted = false; startTail() }
        tail?.resume()
        for (r in parkTicks) { ui.removeCallbacks(r); ui.post(r) }
        parkTicks = emptyList()
        if (::chatView.isInitialized) chatView.resumeWatch()
        onStart()
        catchUpFrom = SystemClock.uptimeMillis(); catchUpWhat = "the return"; catchUpByte = tail?.place()?.offset ?: -1L
        val work = SystemClock.uptimeMillis() - t0
        BottomSync.back(awayMs, work)
        DiagLog.event("app", "bottom screen shown again after ${awayMs / 1000} s away, $work ms (room ${room.name.lowercase()}; $why)")
    }

    /**
     * SLEEP (2026-12-05, [LidSleep]): a timer ran out with the lid closed - a PARKED host reads the game's documents again (its reader
     * on from its place) and may tap again (Sleep's Log Out / Exit Game), so the fight and the rested flag Sleep acts on are the game's
     * state now. Nothing is drawn (the window stays hidden; the ticks stay stopped); the lid's open runs the full [unpark] as ever.
     * Not parked: nothing to do. Main thread
     */
    private fun sleepWake(why: String) {
        if (parkedAt == 0L) { Log.i(LidSleep.TAG, "wake: the bottom screen is not parked (the reader runs)"); return }
        GameInput.away = false
        GameUi.holdTaps(tapHoldBefore)
        if (tailWanted) { tailWanted = false; startTail() }
        tail?.resume()
        Log.i(LidSleep.TAG, "wake: the parked reader reads again, taps allowed ($why)")
    }

    /** SLEEP: the game's own Log Out - one tap on Spells' secure "gamemenu" row, its Log Out cell (the game's own /logout; in a rested
     *  area it logs out at once). [done] (ok, words): ok once the add-ons said goodbye ("bye": GameLife.awayNow) or the game went */
    private fun sleepLogout(done: (Boolean, String) -> Unit) {
        val col = GameMenuModel.items(lastGameMenu).firstOrNull { it.key == "logout" }?.takeIf { it.on }?.col?.takeIf { it >= 0 }
        if (col == null) { done(false, "no Log Out cell"); return }
        if (homeView.inFight() || lastBook?.combat == true) { done(false, "a fight"); return }
        var why: String? = null
        val sent = TapBridge.tap(this, questsPad, GameMenuModel.ROW, col) { r -> why = r }
        if (!sent) { done(false, "the Log Out tap was not sent (${why ?: "refused"})"); return }
        Log.i(LidSleep.TAG, "logout: the game's own Log Out asked")
        val t0 = SystemClock.elapsedRealtime()
        val poll = object : Runnable {
            override fun run() {
                val s = (SystemClock.elapsedRealtime() - t0) / 1000
                when {
                    !LauncherHooks.gameUp() -> done(true, "the game went after $s s")
                    GameLife.awayNow -> done(true, "the add-ons said goodbye after $s s")
                    s >= SLEEP_LOGOUT_S -> done(false, "still in the world after $s s")
                    else -> ui.postDelayed(this, 500L)
                }
            }
        }
        ui.postDelayed(poll, 500L)
    }

    /** SLEEP: the lid opened during Sleep's safe close - the game's own countdown's Cancel (Spells' gm_cancel: CancelLogout) */
    private fun sleepCancelCount() {
        val sent = TapBridge.tap(this, questsPad, GameMenuModel.ROW, GameMenuModel.COL_CANCEL) { r -> Log.i(LidSleep.TAG, "countdown cancel refused ($r)") }
        Log.i(LidSleep.TAG, "countdown cancel: ${if (sent) "sent" else "not sent"}")
    }

    /** the park's hold and away let go (the return's own way is [unpark]; this is a parked host's teardown: [onStop], [onDestroy]) */
    private fun unholdPark() {
        if (parkedAt == 0L) return
        parkedAt = 0L
        GameUi.holdTaps(tapHoldBefore)
        GameInput.away = false
    }

    /**
     * what a host made again after this one needs (BottomSync; fields only, inside the launcher only). The review: elapsedRealtime (a
     * long sleep counts against the restore's age), and a restored host that has not settled yet (no current document since it came)
     * carries its restore forward ([BottomSync.snapshotOf]: the room waiting for the adopt rule, in the world, the reader's place)
     */
    fun snapshot(why: String): BottomSync.Snapshot? {
        if (LauncherHooks.pkg == null || unpacking) return null
        // round 2 (the review: "A snapshot taken while parked marks the game out of the world after 2 min away"): a PARKED host says
        // whether the game was in the world at the PARK (its reader paused then, no document could come since), and hands on the deep
        // sleep it has been through meanwhile - the new host shows the waiting screen after a long sleep only, never after a minimize
        val now = SystemClock.elapsedRealtime(); val nowUp = SystemClock.uptimeMillis()
        val slept = if (parkedAt != 0L) BottomSync.asleep(parkedElapsed, parkedAt, now, nowUp) else 0L
        return BottomSync.snapshotOf(restored, docLiveAt > 0L, room.name, restoreRoom,
            BottomSync.inWorld(docLiveAt, if (parkedAt != 0L) parkedWall else System.currentTimeMillis()),
            tail?.place(), now, LauncherHooks.gameStartSec, why, nowUp = nowUp, sleptNow = slept, ui = uiKeep())
    }

    /**
     * ROUND 2 (the review, 2026-11-26: "Returning from Cocoon's bottom grid always rebuilds the host ... Home's open layer, every room's
     * tab and scroll, and the Edit Home draft are lost"): what this host shows beyond its room, for a host made again - Home's open layer
     * (on Home), the shown room's own state (RoomKeep), Edit Home's live session. Fields only
     */
    private fun uiKeep(): BottomSync.HostUi = runCatching {
        if (!::homeView.isInitialized) return@runCatching BottomSync.HostUi()
        BottomSync.HostUi(homeLayer = if (room == Room.HOME) homeView.layerKeep() else null,
            room = roomKeeper(room)?.keepUi().orEmpty(), edit = homeView.editKeep())
    }.getOrDefault(BottomSync.HostUi())

    /** the rooms that keep a small state of their own across a rebuild (their tab, page, scroll); the others come back as they land.
     *  Round 3 (the review, 2026-11-26): Chat (what is written, the type, the board), Professions (the search, its filters and keyboard),
     *  the Spellbook and the Controller room (their tabs and PadTabPage's own), Bags (the clean view, the search, the scroll) too */
    private fun roomKeeper(r: Room): RoomKeep? = when (r) {
        Room.QUESTS -> if (::questsView.isInitialized) questsView else null
        Room.SOCIAL -> if (::socialView.isInitialized) socialView else null
        Room.GROUPFINDER -> if (::groupFinderView.isInitialized) groupFinderView else null
        Room.CALENDAR -> if (::calendarView.isInitialized) calendarView else null
        Room.TALENTS -> if (::talentsView.isInitialized) talentsView else null
        Room.CHAT -> if (::chatView.isInitialized) chatView else null
        Room.PROFESSIONS -> if (::professionsView.isInitialized) professionsView else null
        Room.SPELLBOOK -> if (::spellbookView.isInitialized) spellbookView else null
        Room.CONTROLLER -> if (::controllerView.isInitialized) controllerView else null
        Room.BAGS -> if (::bagsView.isInitialized) bagsView else null
        else -> null
    }

    /**
     * round 2: what a rebuilt host lays back at once - Edit Home's session (it closes a module itself), else Home's open layer - by
     * the routes a finger takes (HomeView.editRestore / layerRestore); posted, so Home is laid first. Only while Home shows
     */
    private fun uiRestore(u: BottomSync.HostUi) {
        if (u.edit == null && u.homeLayer == null) return
        ui.post {
            if (shell.hostGone() || room != Room.HOME) return@post
            val edited = u.edit?.let { homeView.editRestore(it) } == true
            if (!edited) u.homeLayer?.let { homeView.layerRestore(it) }
        }
    }

    /**
     * a host whose window never came up (TopWindow's abandon: the window manager refused the display after its onCreate; the bottom
     * Presentation makes its host only once it is shown: HostPresentation.begin). The review: the snapshot it took and its rebuild mark
     * go back for the watchdog's next try (never used up by a failed open), uncounted; then the old teardown. Its gate restarted at its
     * onCreate and no document reached it, so its stop taps nothing on the top screen
     */
    fun abandon() {
        if (LauncherHooks.pkg != null) BottomSync.hostAbandoned(restored, rebuildMark)
        restored = null; rebuildMark = null
        // (the leak fix's review: a stop that throws - a host whose start failed part way - never skips the teardown)
        try { onStop() } finally { onDestroy() }
    }

    /** a start that threw part way ([made]): the abandon's teardown, and whatever it registered taken off even if that teardown throws */
    private fun failedStart(t: Throwable) {
        Log.w("WCLOG", "host: its start failed (${t.javaClass.simpleName}: ${t.message}): taken down again", t)
        runCatching { abandon() }.onFailure { Log.w("WCLOG", "host: the failed start's teardown: ${it.message}", it) }
        ends.end()
    }

    /** the Chat room itself, never its pod (a whisper, Edit filters: they type into the room's own box) */
    private var chatKeepRoom = false
    private fun showChatRoom() { chatKeepRoom = true; try { show(Room.CHAT) } finally { chatKeepRoom = false } }

    /** [adopt] (BottomSync's rebuild, Q3): the game still holds the controller for [r] with its window open - shown with no entry tap */
    private fun show(r: Room, byB: Boolean = false, motion0: Boolean = true, adopt: Boolean = false) {
        // THE POD FRAME (SinglePod, rollout step 1): in single screen mode the Chat room IS the chat sheet - Home under it, the sheet up.
        // A whisper and Edit filters ([showChatRoom]) still open the room (the game's chat box cannot be typed into with a "/")
        if (r == Room.CHAT && room != Room.CHAT && SinglePod.chatToSheet(single != null, SingleVision.round2, chatKeepRoom)) {
            if (room != Room.HOME) show(Room.HOME, motion0 = motion0)
            Log.i("WCHOME", "one screen: the Chat room -> the chat sheet (its pod)")
            chatSheetSet(true, "the Chat room")
            return
        }
        MemWatch.room = r.name.lowercase()                                // WCMEM: what is on show
        if (!dungeonAutoShowing) dungeonAuto.moved(r)                     // feat/dungeon-atlas: the player's own pick ends the put-back
        if (r != Room.CONTROLLER) castAddSlot = 0                         // cb20: the + 's room left: its put no longer brings Home back
        if (!adopt) restoreRoom = null                                    // BottomSync: a pick meanwhile wins over the restore
        // the 1536 DS menu: a room on the stage is pictured as it leaves (it folds into its disc / slides out); the rooms' own open /
        // close motion is the menu's there
        if (r != room) menuRecord()
        val motion = motion0 && !(menu != null && single != null)
        if (r != Room.HOME) glanceHub = false                             // single screen mode: a room ends Home's glance (B -> the game)
        if (r != Room.HOME) talkReset("room $r", toChat = r == Room.CHAT)  // hold to talk: a room change ends a hold, nothing sent
        flushBLeave(entering = r)
        // PARTY MODE (1.1, 4.2): Home shown again re-asks the add-on's documents; leaving Home turns Party mode off only by the switch
        if (r == Room.HOME && room != Room.HOME) { partyAsk(PartyModel.Ask.HOME_SHOWN); homeView.partyHomeOpened() }
        // m225 (the user's pick 2026-12-07, "Show where uncovered"): a pod room over the game only PAUSES Party mode (no `off`; PadMap
        // steps its router aside while the pod holds and binds it again after)
        if (r != Room.HOME && room == Room.HOME) { if (podDocks(r)) partyPauseForPod(r) else partyLeaveHome("room $r") }
        if (r == Room.HOME) ui.postDelayed({ newSpellAsk() }, 800L)          // f-new-spell-prompt: back Home, the next one
        // the pause menu never stays over a room change (a whisper's jump, a game window); its own picks run after it has folded
        if (::pauseView.isInitialized && pauseView.isOpen) pauseView.shut()
        if (::pauseView.isInitialized && r != room) pauseView.clearHint()
        if (tradOpen() && r != Room.HOME) targetRadial.shut()
        // SafePath's review belongs to Settings: it closes when another room comes up
        if (r != Room.SETTINGS && ::pathReview.isInitialized && pathReview.isOpen) pathReview.close()
        // so does the layout editor (its unsaved draft goes with it, as the add-on's own close drops it)
        if (r != Room.SETTINGS && ::layoutPage.isInitialized && layoutPage.isOpen) layoutPage.close(toTabs = false)
        // any room change ends the bar selector first. NO GAP (the user 2026-10-06): into another room the bar's hold is KEPT for that
        // room's own take to pre-empt (capture v7 / v12; HomeBarSelect.closeFor, RoomHandOver.Bar); Home or the same room: freed now
        barSelect.closeFor(r, room)
        // and the room's combat cue: a room shown anew is cued only once a document says it holds through the fight
        if (::roomCue.isInitialized && r != room) roomCue.off()
        // MID-FIGHT (combat_nav Step 3, 2026-11-11): the router in room mode lets go ONLY through the capture's secure leave cell, and
        // PadOwnerSync taps it once nothing on the bottom screen wants the pad (Home); room to room is the add-on's in-place swap, so the
        // new room's take goes out as usual. The old room's own release taps are skipped (refused in a fight anyway)
        val fightLeft = r != room && padOwner.roomMode()
        // EVERY ROUTE THE SAME (the user 2026-10-01: "it should act the EXACT same for all rooms"; picked "Every room opens the game's own
        // window behind it, as Professions does"): the rooms whose hand-over lived on the touch path only (Settings, Bags, the Spellbook and
        // its Talents, Character) let go HERE, before the new room takes, for every route that leaves them - a touch, the bar cursor, a game
        // window's jump, a whisper, the map pin, the Spells overlay. Each tap is guarded on the room still holding (no bounce). Skipped when
        // the fight leave went out above: in an armed fight only that secure cell can let go
        val leaving = room
        // A ROOM LEFT STOPS ASKING AT ONCE, on every route (the user 2026-11-16: "after opening the bags from the Dpad select, and then
        // pressing be to close has a weird behavior where it reopens again"): Bags' take check, Character's hold re-ask and window to
        // open, Settings' hold re-ask end NOW; only the close cells below wait (B) or are skipped (a fight). RoomHandOver.stops
        roomStops(leaving, r)
        if (!fightLeft) { if (byB) { bLeave = { touchRoomsLeave(leaving, r) }; bLeaveFor = leaving } else touchRoomsLeave(room, r) }
        // the Professions room holds the controller while it shows (a guest of the shared capture): `hold` on entering. Leaving it
        // closes the profession as the game would (user ruling 2026-09-30, "Copy the game"): the room's secure close cell clicks the
        // game's own close button and hands the controller back; B already did both (professions session)
        if (room == Room.PROFESSIONS && r != Room.PROFESSIONS) {
            if (byB) { bLeave = bLeave.let { f -> { f?.invoke(); professionsView.leave() } }; bLeaveFor = leaving } else professionsView.leave()
        }
        if (byB && bLeave != null) ui.postDelayed(bLeaveRun, B_LEAVE_MS)
        if (r == Room.PROFESSIONS && room != Room.PROFESSIONS) enterProfessions = true
        // the Calendar room holds the controller while it shows (a guest of the shared capture): `f` on leaving, `h` on entering
        val calIn = r == Room.CALENDAR && room != Room.CALENDAR
        if (room == Room.CALENDAR && r != Room.CALENDAR) calendarView.onHidden()
        // the Macros room holds the controller while it shows (its own guest "macros"): `f` / `fb` on leaving, `h` on entering
        val macIn = r == Room.MACROS && room != Room.MACROS
        if (room == Room.MACROS && r != Room.MACROS) macrosView.onHidden()
        // the Collections room holds the controller while it shows (its own guest "collections"): `cclose` on leaving, `copen` on entering
        val collIn = r == Room.COLLECTIONS && room != Room.COLLECTIONS
        if (room == Room.COLLECTIONS && r != Room.COLLECTIONS) collectionsView.onHidden()
        // THE CHAT ROOM'S GLIDE (b-chat-slide): a glide still running lands at once; Home's picture is taken BEFORE it gives the map
        // and the bars back (after that its slots are empty)
        chatGlideEnd()
        val chatOpening = room == Room.HOME && r == Room.CHAT && homeView.isShown
        val chatClosing = room == Room.CHAT && r == Room.HOME && chatView.isShown
        val openPane = if (chatOpening) homeView.chatPaneBox() else null
        val homePicture = if (openPane != null) homeShot() else null
        // THE ROOMS' OPEN / CLOSE MOTION (f-room-animations): every other room change moves too. The room being left, as it looks
        // now, is pictured BEFORE anything is taken from it (Home gives its map and bars back right below)
        roomMotionEnd()
        val outgoing = shownView
        val roomMotion = motion && r != room && !chatOpening && !chatClosing && outgoing != null && outgoing.isShown &&
            !(::pauseView.isInitialized && pauseView.isOpen) && !tradOpen()
        // Home is pictured as it leaves (its map and bars go back to their rooms right below); a room keeps drawing itself
        val outPicture = if (roomMotion && outgoing === homeView) viewShot(homeView) else null
        val fromRoom = room
        // Home gives the map and the bars back BEFORE the loop below walks the rooms, and takes
        // them AFTER it: never re-parent a view while `content`'s children are being walked
        if (r != Room.HOME) { homeView.closeAuras(); homeView.giveBack(keepMap = podDocks(r)) }     // an open buff list hands the controller back
        val again = r == room
        // the Social room holds the controller while it shows (a guest of the shared capture): `free` on leaving, `hold` on entering
        val socialIn = r == Room.SOCIAL && room != Room.SOCIAL
        if (room == Room.SOCIAL && r != Room.SOCIAL) { socialAsk.hidden(); socialTry++ }
        if (room == Room.SOCIAL && r != Room.SOCIAL) socialView.model.freeTap()?.let { TapBridge.tap(this, socialView.model.pad, it.row, it.col) }
        // the Group Finder room holds the controller while it shows (a guest of the shared capture): `f` on leaving, `h` on entering
        val gfIn = r == Room.GROUPFINDER && room != Room.GROUPFINDER
        if (room == Room.GROUPFINDER && r != Room.GROUPFINDER) { groupFinderView.onHidden(); gfReleaseCheck() }
        // the Quests and Chat rooms hold the controller while they show (the generic guests "quests" / "chat", LATER item 5): free on
        // leaving, hold on entering. No document ever opens either room by itself, so every show() here is a touch's
        val questsIn = r == Room.QUESTS && room != Room.QUESTS
        if (room == Room.QUESTS && r != Room.QUESTS) questsView.onHidden()
        val chatIn = r == Room.CHAT && room != Room.CHAT
        if (room == Room.CHAT && r != Room.CHAT) {
            chatView.leaveSending()          // (a long message still being typed stood in front of the free: seconds without the controller)
            chatHoldTry++; chatAsk.hidden(); guestTap(GuestPad.cells(questsPad, "chat", hold = false))
        }
        // the Map room the same (the guest "map", map session's MapView); Home's own full-screen map does not hold it
        val mapIn = r == Room.MAP && room != Room.MAP
        if (room == Room.MAP && r != Room.MAP) worldMapRoom.onHidden()
        val was = room
        // which room the app itself left, and when: a "B" release echoing this leave is not the player's B (HomeBack.isOwnLeave)
        if (r != was) { leftIds = HomeBack.leftOf(was.name, r.name); leftAt = SystemClock.uptimeMillis() }
        room = r
        // fix/lb-home-only: a room opening while LB is held drops the LB picture at once
        if (r != was && ::lbView.isInitialized && lbView.isShown2) lbEval()
        // Chat's cursor only where presses reach it: the Chat room, not Home's borrowed full-screen chat (chat session's switch)
        chatView.cursorOnShow = r == Room.CHAT
        if (enterProfessions && !adopt) { enterProfessions = false; professionsView.post { professionsView.enter() } } else if (adopt) enterProfessions = false
        if (questsIn) questsView.onShown()
        if (mapIn) worldMapRoom.onShown()
        if (chatIn) { homeView.padNoteGone(ChatStream.LEFT_EARLY); chatHold(0); chatView.post { chatView.onBackChanged(chatView.bLeadsHome()) } }
        strip.active = r
        trackSync()                                                       // P4: the XP track's place (hidden on Home only)
        // ONE EXIT FEEDBACK for every room (the user 2026-10-09: "the B return animation is inconsistent across the rooms"): any room -> Home
        // plays the disc's press (the yellow flash) in the same frame, whichever route left (B, a room's own leave, the bar, a touch);
        // half the rooms' onLeave went Home without it
        // (RC3: `was`, not `room` - room is already r here, so RC2's check never fired) and the B glyph goes in the same frame
        if (r == Room.HOME && was != Room.HOME) { strip.homePressed(); homeView.dropB(capHolder) }
        discB("room ${r.name}")       // the disc follows the room at once (red B in every room)
        val v: View = when (r) {
            Room.HOME -> homeView
            Room.MAP -> worldMapRoom; Room.QUESTS -> questsView
            Room.SPELLBOOK -> spellbookView
            Room.TALENTS -> talentsView
            Room.LEGACY -> legacyView
            Room.PROFESSIONS -> professionsView
            Room.GROUPFINDER -> groupFinderView
            Room.CHARACTER -> characterView; Room.BAGS -> bagsView; Room.CHAT -> chatView
            Room.CONTROLLER -> controllerView
            Room.SOCIAL -> socialView
            Room.CALENDAR -> calendarView
            Room.MACROS -> macrosView
            Room.COLLECTIONS -> collectionsView
            Room.SETTINGS -> settingsRoom
        }
        shownView?.takeIf { it !== v }?.let { it.alpha = 1f; it.scaleX = 1f; it.scaleY = 1f }
        shownView = v
        for (i in 0 until content.childCount) content.getChildAt(i).visibility = View.GONE
        v.visibility = View.VISIBLE
        // the disc pressed ON Home goes back from a full-screen module; arriving from a room lands
        if (r == Room.HOME) { homeView.borrow(); if (again) homeView.homeDisc() else homeView.land() }
        if (r == Room.CHAT) chatView.focusInput()
        if (openPane != null && homePicture != null) chatGlideStart(true, openPane, homePicture)
        else if (chatClosing) homeView.chatPaneBox()?.let { chatGlideStart(false, it, null) }
        else if (roomMotion && outgoing != null && outgoing !== v) roomMotionStart(v, outgoing, fromRoom, r, outPicture)
        if (socialIn) {
            socialHold(0)
            socialView.onShown()
        }
        if (gfIn) groupFinderView.onShown()
        if (calIn) calendarView.onShown()
        if (macIn) macrosView.onShown()
        if (collIn) collectionsView.onShown()
        // ... and the same rooms take the controller here, for every route that brings them up (each tap guarded on the room not
        // holding already: a room the GAME opened holds before its jump lands here, so nothing is tapped then - the trainer lend too)
        if (!adopt) touchRoomsEnter(was, r)
        // cb23 (the user, 2026-12-08: "it opens the controller menu but not the bind menu for that button?"): Home's + (or another bar
        // open) still owed because the room held already and nothing was tapped above: the room's open goes out now, its slot's chooser
        if (!adopt && r == Room.CONTROLLER && was != r && controllerView.enterOwed()) Log.i(HomeView.TAG, "cast bar: the room held already - its owed open sent")
        // in a fight the pad follows the room shown now (PadOwnerSync)
        padOwnerStep()
        GameUi.onRoom(r)
        if (r == Room.HOME && was != Room.HOME) menuFoldBack(was)
        singleSync("room ${r.name}")
    }

    /**
     * Social's hold, CONFIRMED (b82, the user: "The social test is working now like half the time"; measured 21:39:13: the hold tap
     * went out ~120 ms after the bar let the controller go and landed on the freelook park point - padstray n 15 - so Social never
     * held and its B could not work). Not held by Social [HoldAsk.EVERY_MS] later while the room still shows = sent again (b112: HoldAsk, 4 asks),
     * twice at most (the take is idempotent: "already held" when it did land).
     */
    private fun socialHold(attempt: Int) {
        // b112 (Social's note): Map's HoldAsk - every 0.7 s while not held, 4 asks at most; a show BEFORE Social's first "me" doc (no
        // pad codes yet: nothing could be asked) asks once on that first doc ([socialAsk].padArrived, from the "social" route)
        if (attempt == 0) { socialAsk.shown(); socialTry++ }
        if (room != Room.SOCIAL || capHolder == "social") { socialAsk.answered(); return }
        if (!socialAsk.due()) return
        val t = socialView.model.holdTap()
        val sent = t != null && TapBridge.tap(this, socialView.model.pad, t.row, t.col)
        if (attempt > 0) Log.i("WCHOME", "social: hold again ($attempt) ${if (sent) "sent" else "not sent${if (t == null) " (no pad codes yet)" else ""}"}")
        val mine = socialTry
        if (socialAsk.asked(sent)) ui.postDelayed({ if (mine == socialTry) socialHold(attempt + 1) }, HoldAsk.EVERY_MS)
    }
    private val socialAsk = HoldAsk()
    private var socialTry = 0

    /**
     * combat_nav Step 3 (PadOwnerSync): does the bottom screen want the pad now - a room, a Home module (map, chat, an aura list, the
     * tool), the bar cursor, a radial, the pause or target radial, InteractView or DialogView. Never while the game menu has it.
     */
    private fun bottomWantsPad(): Boolean = bottomWantsPadBesidesDialogs() || dialogWantsPad()

    /** everything but DialogView (Interact i152: a dead player's DEATH pop-up alone never asks for an ENTER) */
    private fun bottomWantsPadBesidesDialogs(): Boolean =
        room != Room.HOME || homeView.homeGuestWanted() || tradOpen() || radialView.isOpen || barSelect.open ||
            (::pauseView.isInitialized && pauseView.isOpen) || spellsOverlay.visibility == View.VISIBLE ||
            // a loot / NPC window left with B in this fight wants the pad no more (its LEAVE went out; Step 4)
            (::interactView.isInitialized && interactView.visibility == View.VISIBLE && !padOwner.npcLeft)

    // a pop-up as the box, or the rolls open - never the folded rolls pill (DialogView.wantsPad; the review of 2026-11-11)
    private fun dialogWantsPad(): Boolean = ::dialogView.isInitialized && dialogView.wantsPad()

    /** one look of the reconciler: from every current interact document, show(), and a tick while a fight lasts */
    private fun padOwnerStep() {
        val now = SystemClock.uptimeMillis()
        // combat_nav Step 4: B at a held window's top level (doc.fightBack stepped): the app's LEAVE, once
        padOwner.backAsked()?.let { (row, col) ->
            leftIds = setOfNotNull(padOwner.holder); leftAt = now
            val sent = TapBridge.tap(this, questsPad, row, col) { }
            Log.i("WCHOME", "pad owner: B at the window's top level -> LEAVE $row $col ${if (sent) "sent" else "not sent"}")
            return
        }
        // B GOES HOME FROM EVERY ROOM IN A FIGHT (the user, 2026-11-12: "ALL ROOMS SHOULD ALWAYS GO HOME WITH B EVEN IN COMBAT"; 1429: B in
        // Bags did nothing after the pull): the room's own B at its top level let go through the capture, which in a fight only asks
        // (Interact i151's doc.fightHome) - Home now, and show() runs this again: nothing wants the pad there, so the LEAVE goes out
        padOwner.homeAsked()?.let { who ->
            if (PadOwnerSync.fightHomeGoes(who, room.name)) {
                Log.i("WCHOME", "pad owner: B in ${room.name} let $who go in the fight -> Home (the LEAVE follows)")
                homeView.leftRoomInFight()                                  // issue 765: B's pause after a room
                show(Room.HOME)
                return
            }
            Log.i("WCHOME", "pad owner: B let $who go in the fight, not the room on screen (${room.name}): stays")
        }
        val others = bottomWantsPadBesidesDialogs()
        val dlg = dialogWantsPad()
        val deathOnly = !others && dlg && dialogView.wantsPadForDeathOnly()
        val outOfFight = padOwner.mode == null
        val st = padOwner.step(others || dlg, now, deathOnly)
        if (outOfFight && st.act == PadOwnerSync.Act.LEAVE) {
            // Interact i152 (the user, 2026-11-12: "I died and then my jump input just stopped working"): the router stuck in room mode
            // out of a fight with nobody holding - every routed press went to the add-on's empty sink; its own LEAVE flips it back
            st.cell?.let { (row, col) ->
                val sent = TapBridge.tap(this, questsPad, row, col) { }
                Log.i("WCHOME", "pad owner: OUT-OF-FIGHT room mode -> LEAVE ${if (sent) "sent" else "not sent"} ($row $col)")
            }
            return
        }
        when (st.act) {
            PadOwnerSync.Act.NONE -> {}
            PadOwnerSync.Act.ENTER, PadOwnerSync.Act.LEAVE -> st.cell?.let { (row, col) ->
                // the LEAVE's release by "B" is the app's own (it must never pull a room Home): HomeBack.isOwnLeave
                if (st.act == PadOwnerSync.Act.LEAVE) { leftIds = setOfNotNull(padOwner.holder); leftAt = now }
                val sent = TapBridge.tap(this, questsPad, row, col) { }
                Log.i("WCHOME", "pad owner: ${st.act} $row $col ${if (sent) "sent" else "not sent"} (room $room, mode ${padOwner.mode})")
            }
            PadOwnerSync.Act.STUCK -> {
                Log.w("WCLOG", "pad owner: STUCK - ${PadOwnerSync.TRIES} taps and the mode is still ${padOwner.mode ?: "room (out of a fight)"} (room $room, " +
                    "holder ${padOwner.holder ?: "-"})")
                if (::roomCue.isInitialized) roomCue.stuck()
            }
        }
    }

    /** the let-go half of the hand-overs that lived in pickRoom (touch only) until 2026-10-01: decided by RoomHandOver for every route */
    private fun touchRoomsLeave(was: Room, r: Room) = handOver(RoomHandOver.leave(handKind(was), handKind(r), was == r, handHeld()))

    /** the take half (opened through the game's own window, Bags / Character / Spells hold already and nothing is tapped) */
    private fun touchRoomsEnter(was: Room, r: Room) = handOver(RoomHandOver.enter(handKind(was), handKind(r), was == r, handHeld()))

    private fun handKind(r: Room) = when (r) {
        Room.SETTINGS -> RoomHandOver.Kind.SETTINGS
        Room.BAGS -> RoomHandOver.Kind.BAGS
        Room.SPELLBOOK -> RoomHandOver.Kind.SPELLBOOK
        Room.TALENTS -> RoomHandOver.Kind.TALENTS
        Room.LEGACY -> RoomHandOver.Kind.LEGACY
        Room.CONTROLLER -> RoomHandOver.Kind.CONTROLLER
        Room.CHARACTER -> RoomHandOver.Kind.CHARACTER
        Room.MAP -> RoomHandOver.Kind.MAP
        else -> RoomHandOver.Kind.OTHER
    }

    private fun handHeld() = RoomHandOver.Held(spellbookView.held, talentsView.held, croom = controllerView.held, legacyPage = legacyView.held,
        asked = spellsAsk.asked(SystemClock.uptimeMillis()))
    private val spellsAsk = SpellsAsk()

    /** each room's own cells (the owners': Bags' game doors, the Spellbook's secure open / topen / close, Character's secure grid) */
    private fun handOver(taps: List<RoomHandOver.Tap>, again: Boolean = false) {      // [again]: RoomBack, the room keeps its place
        for (t in taps) if (t == RoomHandOver.Tap.SPELLS_OPEN || t == RoomHandOver.Tap.TALENTS_OPEN || t == RoomHandOver.Tap.CONTROLLER_OPEN ||
            t == RoomHandOver.Tap.LEGACY_OPEN) spellsAsk.opened(SystemClock.uptimeMillis())
        for (t in taps) when (t) {
            RoomHandOver.Tap.SETTINGS_LEAVE -> settings.pad.leave()
            RoomHandOver.Tap.BAGS_LEAVE -> bagsView.touchedOut()
            RoomHandOver.Tap.SPELLS_CLOSE, RoomHandOver.Tap.TALENTS_CLOSE -> spellbookView.leaveRoom()
            RoomHandOver.Tap.CONTROLLER_CLOSE -> controllerView.leaveRoom()
            RoomHandOver.Tap.CHARACTER_CLOSE -> characterView.touchedOut()
            RoomHandOver.Tap.MAP_LEAVE -> worldMapRoom.touchedOut()
            RoomHandOver.Tap.SETTINGS_ENTER -> settings.pad.enter()
            RoomHandOver.Tap.BAGS_ENTER -> bagsView.touchedIn()
            RoomHandOver.Tap.SPELLS_OPEN -> spellbookView.enterRoom(talents = false, again = again)
            RoomHandOver.Tap.TALENTS_OPEN -> spellbookView.enterRoom(talents = true, again = again)
            RoomHandOver.Tap.CONTROLLER_OPEN -> controllerView.enterRoom(again)
            RoomHandOver.Tap.CHARACTER_OPEN -> characterView.touchedIn()
            RoomHandOver.Tap.MAP_ENTER -> worldMapRoom.touchedIn()
            // feat/legacy-room: the Legacy page by Book's page-4 code 6 (no game window); its leave is the Spells room's close
            RoomHandOver.Tap.LEGACY_OPEN -> legacyOpen("the room shown")
            RoomHandOver.Tap.LEGACY_CLOSE -> { spellbookView.leaveRoom(); legacyView.reset() }
        }
    }

    // ================================================================ PARTY MODE (PARTY_BUILD.md 1.1, 2.4, 4.2, 4.6, 4.7)

    /** the module's touches and the player menu's outcomes: every tap from `partycfg.pad` (PartyTaps), on the pad the app holds */
    private fun partyWire() {
        val live = PartyModel.live
        // m129 (party_design.md C, Touch): a plate's tap is its pick cell; the add-on's snippet decides (off = Target; another member
        // = the pick moves; the picked one = the Touch action). The module draws a pick at once (the partybox corrects it)
        homeView.onPartyCell = { i ->
            val cells = PartyTaps.choose(live.cfg, i)
            when {
                !live.tapsAllowed(SystemClock.uptimeMillis()) -> Log.i("WCHOME", "party: tap on $i refused (the roster just changed)")
                cells == null -> Log.i("WCHOME", "party: tap on $i: no cell (no partycfg / column)")
                TapBridge.taps(this, questsPad, cells) { why -> Log.i("WCHOME", "party: tap on $i not sent: $why") } ->
                    if (live.choose(i) != null) partyRedraw()
                else -> {}
            }
        }
        // m157 (the user on 1462: "pressing B in a player inspect radial opened from party mode does not close the radial"; "holding on
        // the pet bar does not open the pet inspect"): the hold's batch is MENU HOLD + the menu read (PartyTaps.hold; the pet: its own
        // menu cell). With Party mode on the pad then hands the wheel every press (B = its back / close, never Party mode off); with it
        // off nothing of ours holds the pad, so the wheel reads the presses itself
        homeView.onPartyLong = { i ->
            // a wheel of the party's still open closes FIRST (its MENU DONE before this hold's MENU HOLD, never after it)
            if (partyWheelOpen()) targetRadial.close("another hold")
            val h = PartyTaps.hold(live.cfg, i)
            if (h != null && live.tapsAllowed(SystemClock.uptimeMillis()) && TapBridge.taps(this, questsPad, h.first) { }) {
                partyWheel(i, byPad = false, padKeys = h.second && live.party?.onLive == true, menuHeld = h.second)
            } else Log.i("WCHOME", "party: hold on $i: the menu was not asked")
        }
        // party_design.md E: the Select tab turns Party mode on (off / not bound) or off (on); the look follows the document only
        homeView.onPartyTag = { wantOn ->
            val cells = if (wantOn) PartyTaps.on(live.cfg) else PartyTaps.off(live.cfg)
            val sent = cells?.let { TapBridge.taps(this, questsPad, it) { } } == true
            Log.i("WCHOME", "party: the Select tab: ${if (wantOn) "on" else "off"} ${if (sent) "tapped" else "not sent"}")
        }
        homeView.partyMenu.onDo = { d, byPad ->
            val menu = homeView.partyMenu
            when (d) {
                is PlayerMenu.Do.Run -> {
                    menuRun(d)
                    // q49 ap = "whisper": the Chat room, replying to the member (as Social's Whisper opens it)
                    if (d.app == "whisper" && menu.tell.isNotEmpty()) { val n = menu.tell; ui.post { showChatRoom(); chatView.whisperTo(n) } }
                }
                is PlayerMenu.Do.Secure -> {
                    runText = d.text; runAt = SystemClock.uptimeMillis()  // Quests q77: a leader cell's refusal names its entry
                    TapBridge.taps(this, questsPad, listOf((if (d.row == "party") PartyModel.live.cfg?.pad?.row ?: "party" else d.row) to d.col)) { }
                }
                is PlayerMenu.Do.Refused -> Log.i("WCHOME", "party menu: ${d.why}")
                PlayerMenu.Do.Close, PlayerMenu.Do.None -> {}
            }
            // the PartyPad's menu sub-state ends with the menu (only when its Y opened it)
            if (byPad && !menu.isOpen) PartyTaps.menuDone(live.cfg)?.let { TapBridge.taps(this, questsPad, it) { } }
        }
    }

    /** the last wheel / party-menu run sent: its label and when, so its refusal can name it (fix/abandon-runs) */
    private var runText: String? = null
    private var runAt = 0L

    /** a wheel's / Party mode menu's run: its two digit taps (a repeated digit spaced by TapBridge: TapSpacing.ROWS), remembered so
     *  the add-on's refusal ("menu run: refused") is SHOWN, never silent (the user on test 1505: Abandon Pet "Nothing after Yes") */
    private fun menuRun(d: PlayerMenu.Do.Run) {
        if (d.id < 0) return
        val cells = GuestPad.playerMenuRun(questsPad, d.id)
        if (cells == null) { Log.i("WCHOME", "menu run ${d.id}: no qact row"); ui.post { if (::pauseView.isInitialized) pauseView.note("Couldn't reach the game") }; return }
        runText = d.text; runAt = SystemClock.uptimeMillis()
        Log.i("WCHOME", "menu run ${d.id} (${d.text}): ${cells.joinToString(" ") { "${it.first}:${it.second}" }}")
        TapBridge.taps(this, questsPad, cells) { w ->
            Log.i("WCHOME", "menu run not sent: $w")
            ui.post { if (::pauseView.isInitialized) pauseView.note("Couldn't reach the game") }
        }
    }

    /** the target radial's / its list's pick: the portrait menu's routes (digit taps; a secure cell: Inspect, Set Focus; Whisper = Chat) */
    private fun targetDo(d: PlayerMenu.Do, name: String) {
        when (d) {
            is PlayerMenu.Do.Run -> {
                menuRun(d)
                if (d.app == "whisper" && name.isNotEmpty()) ui.post { showChatRoom(); chatView.whisperTo(name) }
            }
            is PlayerMenu.Do.Secure -> {
                runText = d.text; runAt = SystemClock.uptimeMillis()      // Quests q77: a leader cell's refusal names its entry
                TapBridge.taps(this, questsPad, listOf(d.row to d.col)) { w -> Log.i("WCHOME", "target radial: cell not sent: $w") }
            }
            is PlayerMenu.Do.Refused -> Log.i("WCHOME", "target radial: ${d.why}")
            PlayerMenu.Do.Close, PlayerMenu.Do.None -> {}
        }
    }

    /** Party mode's member menu as the context radial (the user: "no more drop down menus"): the PartyPad's presses drive it ([byPad]:
     *  its Y opened it; [padKeys]: m157, a hold with Party mode on put the pad in its menu sub-state; either way the wheel's close taps
     *  MENU DONE), else (a hold with Party mode off) the wheel's own controller reader (B closes it, as the portrait's wheel).
     *  [menuHeld]: the hold's MENU HOLD went out, so the close taps MENU DONE whatever drove it (a sub-state never stranded) */
    private fun partyWheel(i: Int, byPad: Boolean, padKeys: Boolean = false, menuHeld: Boolean = false) {
        val live = PartyModel.live
        val name = live.party?.m?.firstOrNull { it.i == i }?.n ?: ""
        val viaPad = byPad || padKeys
        targetRadial.open("party", if (viaPad) TargetRadialView.Input.KEYS else TargetRadialView.Input.READ, name, { d, who ->
            when (d) {
                is PlayerMenu.Do.Run -> {
                    menuRun(d)
                    if (d.app == "whisper" && who.isNotEmpty()) ui.post { showChatRoom(); chatView.whisperTo(who) }
                }
                is PlayerMenu.Do.Secure -> {
                    runText = d.text; runAt = SystemClock.uptimeMillis()  // Quests q77: a leader cell's refusal names its entry
                    TapBridge.taps(this, questsPad, listOf((if (d.row == "party") PartyModel.live.cfg?.pad?.row ?: "party" else d.row) to d.col)) { }
                }
                is PlayerMenu.Do.Refused -> Log.i("WCHOME", "party wheel: ${d.why}")
                else -> {}
            }
        }, {
            if (viaPad || menuHeld) PartyTaps.menuDone(live.cfg)?.let { TapBridge.taps(this, questsPad, it) { } }
        })
    }
    private fun partyWheelOpen() = tradOpen() && targetRadial.opener == "party"

    /** 1.1's re-ask (party row col 22): only with a known column, live, at most once per 10 s */
    private fun partyAsk(why: PartyModel.Ask) {
        val cells = PartyTaps.resend(PartyModel.live.cfg) ?: return
        if (!PartyModel.live.shouldAsk(why, GameInput.live(), SystemClock.uptimeMillis())) return
        val sent = TapBridge.taps(this, questsPad, cells) { }
        Log.i("WCHOME", "party: resend ($why) ${if (sent) "tapped" else "not sent"}")
    }

    private fun partyRedraw() {
        homeView.partyChanged()
        partyFramesNow()                                                  // the overlay's pick ring / paused look at once
        // EDIT TABS: Party mode on / off changes which tab the next fight lays - the add-on's Top screen / Cast bar flags follow it - and
        // the page Home lays out of fights: the D-pad's sides follow it ("Follow the layout on screen"; out of fights only: mirrorCheck)
        val ft = homeView.fightTab()
        if (ft != lastFightTab) { lastFightTab = ft; lastDpad?.let { fightFlagsCheck(it) } }
        val dt = homeView.dpadTab()
        if (dt != lastDpadTab) { lastDpadTab = dt; lastDpad?.let { mirrorCheck(it) } }
        castView.partyChanged()
        controllerView.partyChanged()
        settingsView.partyChanged()
    }

    private fun partyDoc(p: PartyModel.Party, current: Boolean) {
        // 2026-11-04 (the user: logged in on another character, "it showed my hunter as myself in the party"): a party document from the
        // log's history may be another character's; only a CURRENT one is shown (the add-on sends its own within seconds of a login)
        if (!current) return
        GameUi.partySeen(p)                                                 // Smart Res: this character's class (shown / hidden)
        val live = PartyModel.live
        val wasOn = live.party?.on == true
        if (live.onParty(p, current, SystemClock.uptimeMillis())) partyRedraw()
        if (current && p.on && !wasOn) partyAsk(PartyModel.Ask.PARTY_ON)
        // the menu's member left the group: it closes
        val menu = homeView.partyMenu
        if (menu.isOpen && p.m.none { it.i == menu.unit }) menu.close()
    }

    private fun partyBox(b: PartyModel.Box) {
        val live = PartyModel.live
        if (!live.onBox(b, true)) return
        val menu = homeView.partyMenu
        when (b.k) {
            // Y opened the player menu for b.u: the PartyPad's next presses are the menu's
            "menu" -> PartyModel.unitIndex(b.u)?.let { i -> partyWheel(i, byPad = true) }
            "key" -> if (partyWheelOpen()) b.key?.let { targetRadial.key(it) } else if (menu.isOpen && menu.byPad) b.key?.let { menu.key(it) }
            "off" -> { if (partyWheelOpen()) targetRadial.close("Party mode off"); if (menu.isOpen && menu.byPad) menu.close() }
            // m150 SMART RES: a tap on a dead member in a fight with no res a fight allows (only Rebirth / Revive Pet do)
            "nores" -> { Log.i("WCHOME", "party: Smart Res refused in a fight"); homeView.partyNote("Not in combat") }
            "res" -> Log.i("WCHOME", "party: Smart Res cast")
        }
        // the pad's menu sub-state with no menu of ours driving it (a lost k=menu, an app restart): MENU DONE frees the presses
        if (PartyModel.strandedMenu(b, partyWheelOpen() || (menu.isOpen && menu.byPad))) {
            val sent = PartyTaps.menuDone(live.cfg)?.let { TapBridge.taps(this, questsPad, it) { } } == true
            Log.i("WCHOME", "party: the pad's menu sub-state with no menu here: menu done ${if (sent) "tapped" else "not sent"}")
        }
        partyRedraw()
    }

    private fun partyAck(a: PartyModel.Ack) {
        Log.i("WCHOME", "party: ack ${a.op} ${if (a.ok) "ok" else "refused ${a.why ?: ""}"}")
        // only a settings answer reaches the pages (op resend / cell / a stale touch tap are logged, never said)
        if (!PartyModel.forSettings(a)) return
        controllerView.onPartyAck(a)
        settingsView.onPartyAck(a)
    }

    /**
     * Leaving Home's rest page (a room opens, or a Home module goes full screen: [why]): THE USER'S RULING, Party mode turns OFF
     * (PartyModel.OFF_ON_LEAVE). The party menu closes (MENU DONE when the pad's Y opened it), then party `off` (absolute, in fights
     * too) so the router releases the pad; Home shown again finds it off (the add-on's party / partybox say so; the resend re-asks).
     */
    /** the capture's holder (a current interact document): a taker while Party mode is on -> off (PartyModel.State.takerSeen) */
    private fun partyTaker(holder: String) {
        // m225: a pod room's holder in single screen mode only pauses Party mode (PadMap's PM.POD_HOLDERS): never the off tap
        if (podDocks(room) && holder in PartyOverlay.POD_HOLDERS) return
        // m132: in a fight a holder only suspends Party mode (never the off tap: the user, a healer, "usable in combat")
        if (!PartyModel.live.takerSeen(holder, SystemClock.uptimeMillis(), homeView.fightShown())) return
        if (homeView.partyMenu.isOpen) homeView.partyMenu.close()
        if (partyWheelOpen()) targetRadial.close("Party mode left")
        val sent = PartyTaps.off(PartyModel.live.cfg)?.let { TapBridge.taps(this, questsPad, it) { w -> Log.i("WCHOME", "party: off not sent: $w") } } == true
        Log.i("WCHOME", "party: $holder took the controller: off ${if (sent) "tapped" else "not sent"}")
    }

    /** a pod room opened from Home (single screen mode): Home's party menu and wheel close, Party mode itself stays on (paused) */
    private fun partyPauseForPod(r: Room) {
        if (homeView.partyMenu.isOpen) homeView.partyMenu.close()
        if (partyWheelOpen()) targetRadial.close("Party mode paused")
        if (PartyModel.live.party?.on == true) Log.i("WCHOME", "party: paused under the $r pod (no off)")
    }

    private fun partyLeaveHome(why: String) {
        if (homeView.partyMenu.isOpen) homeView.partyMenu.close()
        if (partyWheelOpen()) targetRadial.close("Party mode left")
        if (!PartyModel.offOnLeave(PartyModel.live.party, homeView.fightShown())) return     // m132: never in a fight
        val sent = PartyTaps.off(PartyModel.live.cfg)?.let { TapBridge.taps(this, questsPad, it) { w -> Log.i("WCHOME", "party: off not sent: $w") } } == true
        Log.i("WCHOME", "party: left Home ($why): off ${if (sent) "tapped" else "not sent"}")
    }

    /**
     * A TOUCH ON THE SWIRL = THE BAR CURSOR'S PICK OF IT (the user on RC4: "tapping on the swirl should do the same thing as picking it
     * with the controller"): the pause wheel on Home's plain disc; where the disc shows B (test51) it is B: Home. What the cursor can never reach keeps the disc's B: a game window
     * whose B goes Home closes with its own close (the 2026-10-01 ruling) and Home shows; on Home, a full-screen module or the buff list
     * steps back (the B the disc shows there, the user 15:08).
     */
    /**
     * MOVABLE HOME P2 (the user's D4): edit mode from Settings > Bottom screen's first tile (A) or Y on the Home disc from the bar cursor.
     * From a room, Home first with the room slide, then edit mode with the cursor on Chat; on Home at once. Refused in a fight (Home
     * flashes the widget's edge red).
     */
    private fun editHome(why: String) {
        if (shell.hostGone()) return
        // SINGLE SCREEN MODE: the top screen's own layout editor instead (SingleEdit; the user, 2026-11-30: "give me a home layout and
        // combat layout to configure by hand")
        if (single != null && singleEdit != null) { singleEditOpen(why); return }
        Log.i("WCHOME", "home edit: asked ($why)")
        if (room != Room.HOME) {
            show(Room.HOME)
            ui.postDelayed({ if (room == Room.HOME) homeView.editOpen(EditStop.CHAT) }, EDIT_AFTER_SLIDE_MS)
        } else homeView.editOpen(EditStop.CHAT)
    }

    private fun swirlTouched() {
        // MOVABLE HOME P2: the disc's gold tick while editing: Done (every change is saved already)
        if (room == Room.HOME && homeView.editing) { homeView.editDone(); return }
        // PARTY MODE (4.2): on Home the disc shows red with B while Party mode is on; a touch on it is B: Party mode OFF
        if (room == Room.HOME && homeView.partyOnRest()) {
            val sent = PartyTaps.off(PartyModel.live.cfg)?.let { TapBridge.taps(this, questsPad, it) { } } == true
            Log.i("WCHOME", "home disc: touched in Party mode: off ${if (sent) "tapped" else "not sent"}")
            return
        }
        if (strip.bGoesHome && ::interactView.isInitialized && interactView.closeByTouch()) {
            // bags-open1: the loot window over the Bags room closes as its own B does, and the player stays in Bags (BagsLoot)
            if (::bagsView.isInitialized && BagsLoot.discStaysInBags(room == Room.BAGS, bagsView.lootOver)) {
                Log.i("WCHOME", "swirl touched while it shows B: the loot window over Bags closes (its own close); Bags stays")
                return
            }
            Log.i("WCHOME", "swirl touched while it shows B: the game window closes (its own close)")
            pickRoom(Room.HOME); return
        }
        // bags-open1: a step inside the loot window over Bags (Make Space: its B steps back there first) - the disc never pulls the
        // player out of the Bags room under it
        if (::bagsView.isInitialized && BagsLoot.discStaysInBags(room == Room.BAGS, bagsView.lootOver)) {
            Log.i("WCHOME", "swirl touched while the loot window over Bags is a step in (Make Space): nothing, Bags stays")
            return
        }
        // test51 (the user: "When I'm in a room and I touch the B spiral button to go home, the pause menu opens instead of going home"):
        // while the disc wears its B look (every room; on Home, a step back to take) a touch is B: Home, the room stepping back as B
        // does it. Only the plain blue disc on Home opens the pause wheel
        // b-fix (rooms the same on every route): the Character room's More menu / its lists / the save question step back one, as its B
        if (room == Room.CHARACTER && characterView.stepBackByTouch()) {
            Log.i("WCLOG", "home disc: touched with the B look in CHARACTER: one step back (a menu of the room's closed)")
            return
        }
        // the layout editor's page over Settings: the disc is its B too (drop the piece, ask Save / Discard / Cancel with unsaved
        // changes, then out to Settings' tab row; the next touch goes Home), never a straight Home that drops the draft unasked
        if (room == Room.SETTINGS && ::layoutPage.isInitialized && layoutPage.isOpen) {
            layoutPage.backByTouch()
            Log.i("WCLOG", "home disc: touched with the layout editor open: its B")
            return
        }
        if (room != Room.HOME || strip.bGoesHome || homeView.bGoesHome()) {
            Log.i("WCLOG", "home disc: touched with the B look in ${room.name}: Home")
            pickRoom(Room.HOME); return
        }
        openPause("a touch on the swirl", byStart = false)
    }

    /**
     * A room picked by touch or the bar cursor. Since 2026-10-01 (the user: "it should act the EXACT same for all rooms") it is plain
     * show(): every room's hand-over runs there, for this route and every other (touchRoomsLeave / touchRoomsEnter). The rooms' cells:
     * Settings the guest "settings"; Bags `bmvq` 29 / 30; the Spellbook `spells` 0 / 1 and its Talents `talents` open / close (one guest,
     * two pages); Character the two fixed cells of its `aurapick` row (its `grid` part).
     */
    private fun pickRoom(r: Room) {
        // THE POD FRAME (SinglePod, G3): in a fight only Bags, the Spellbook and Character open; the rest are refused with a hint
        if (podFightNo(r)) { single?.hint(SinglePod.FIGHT_NO, 2500L); Log.i("WCHOME", "one screen: ${r.name} refused (a fight)"); return }
        if (single != null && r != Room.HOME) menuLastRoom = r
        show(r)
    }

    /** G3: single screen mode's vision, a fight, and [r] is not a fight room */
    private fun podFightNo(r: Room): Boolean =
        single != null && SingleVision.on && !SinglePod.opensInFight(r, homeView.inFight() || lastBook?.combat == true)

    // ===== SINGLE: CORE =====
    // SINGLE SCREEN MODE (the user, 2026-11-25: "a single screen mode where the game shifts to the top screen when a button is pushed. We
    // need to rebuild all of our menus and features to work on the top screen"; SingleScreen): this host in the top window over the game
    // ([single]); the rooms 1:1 in the centred panel ([boxed]); what shows decided by SingleLook from what is open ([singleSync]);
    // Home's page a glance from the wheel's hub ([glanceHub]); B in a room = straight to the game (show(Room.HOME) = the PLAY look).

    /** the rooms column (rooms + the bar): GONE while the look shows no room and no Home page (the PLAY state) */
    private var roomsRoot: View? = null
    /** the views exist: the look may be read (Home's state changes come during onCreate already) */
    private var singleReady = false
    /** single screen mode: Home's page is up as a glance (the wheel's hub; sticky until B, a tap on the dim or a room) */
    private var glanceHub = false
    /** the look applied last (SingleLook), null = none yet */
    private var singleLookNow: SingleLook.Look? = null
    /** the heal ran (the first current interact document of this host) */
    private var healDone = false

    /** a child of the content in the centred panel (single screen mode); two screens: [lp] as it is */
    private fun boxed(lp: FrameLayout.LayoutParams): FrameLayout.LayoutParams {
        val s = single ?: return lp
        val m = SingleScreen.boxMargins(intArrayOf(lp.leftMargin, lp.topMargin, lp.rightMargin, lp.bottomMargin), s.box, s.screenW, s.screenH)
        lp.setMargins(m[0], m[1], m[2], m[3])
        return lp
    }

    /** every child of the host's content in the centred panel, but the pause wheel (its corners at the screen's corners: the mockup the
     *  user picked from); two screens: nothing changes */
    private fun boxAll(f: FrameLayout): FrameLayout {
        if (single == null) return f
        for (i in 0 until f.childCount) {
            val v = f.getChildAt(i)
            if (v === pauseView) continue
            (v.layoutParams as? FrameLayout.LayoutParams)?.let { v.layoutParams = boxed(it) }
        }
        return f
    }

    /** Home's sub-states that show Home's page in the panel and end with what opened them (a module full screen, the buff list, the tool,
     *  the mail card, the bar cursor, edit mode, Party mode's menus) */
    private fun singleHomeSub(): Boolean = homeView.bClosesSomething() || (barSelect.open && menu == null) || homeView.editing ||
        homeView.partyMenu.visibility == View.VISIBLE || homeView.targetMenu.visibility == View.VISIBLE

    /**
     * the review (2026-11-25, "Single mode puts DS Forever's opaque waiting page over the game's login and character select"): with the
     * game screen up the start page is the WAITING page (a logout, a disconnect, a reload, "Loading your character", the sign-in row): on
     * two screens it sits beside the game; here it is only its row over the game (SingleLook row 2b, the strip "start"; at the screen's
     * TOP, the user's ruling 2026-11-25: "Top of the screen (Recommended): Keeps character select's Enter World and the bottom of the
     * login screen free for touch.") and the game's own login screen / character select stay seen and touched. Its Menu opened = the
     * page in the panel again (the Menu needs it)
     */
    private fun singleWaiting(): Boolean = startView.visibility == View.VISIBLE && LauncherHooks.gameUp() && !startView.menuOpen

    /** what is open now, for SingleLook (the NPC builder adds its inputs: [singleNpcIn]) */
    private fun singleIn(): SingleLook.In = singleNpcIn(SingleLook.In(
        room = room.name,
        launchCover = LaunchLoad.covers(),
        startPages = (startView.visibility == View.VISIBLE && !singleWaiting()) || setupView.visibility == View.VISIBLE ||
            (::chooserPanel.isInitialized && chooserPanel.visibility == View.VISIBLE) || loginPrompt.isOpen,
        report = (::reportPage.isInitialized && reportPage.isOpen) || (::pathReview.isInitialized && pathReview.isOpen) ||
            (::reportNotice.isInitialized && reportNotice.asking),
        npc = ::interactView.isInitialized && interactView.visibility == View.VISIBLE,
        loot = ::interactView.isInitialized && interactView.visibility == View.VISIBLE && interactView.looting(),
        dialog = ::dialogView.isInitialized && dialogView.covers(),
        spells = spellsOverlay.visibility == View.VISIBLE,
        pause = ::pauseView.isInitialized && pauseView.isOpen,
        glanceHub = glanceHub,
        homeSub = singleHomeSub(),
        quick = (::radialView.isInitialized && radialView.isOpen) || tradOpen(),
        classWheel = homeView.classBusy(),
        lb = ::lbView.isInitialized && lbView.isShown2,
        tool = if (homeView.toolWanted()) 0 else -1,
        waiting = singleWaiting(),
        menuRow = menuState().let { it == MenuRow.UP || it == MenuRow.HELD },
        menuHome = glanceMenu,
        menuDrop = menuRowNow == MenuRow.DROP,
        sheet = singleSheet(),
    ))

    /** the look now applied to the top window (single screen mode; two screens: nothing). The rooms column shows only for a room or Home's
     *  page; Home's rest is the player's screen though not drawn (HomeView.restElsewhere); PLAY's hook runs first (its docks give Home's
     *  views back before Home's page shows), NPC's after */
    private fun singleSync(why: String) {
        val s = single ?: return
        if (!singleReady || shell.hostGone()) return
        // issue 717: the split's bottom half shows Home's page while the player plays (SingleLook.forSplit); else as [SingleLook.of]
        val look = SingleLook.forSplit(SingleLook.of(singleIn(), SingleVision.on), s.bottomHalf)
        homeView.restElsewhere = look.root == SingleLook.Root.GONE && room == Room.HOME
        if (!look.menu) menuStripHide(false)                              // the bar back before the docks lend it (the 1536 DS menu)
        // the 1535 polish (SingleFade): while the window shows, what it shows is noted (every sync and the 100 ms poll) - its picture is
        // what fades out when it closes (the views are already the next state's by then: a room left, Home's views lent to the docks)
        if (look.frame == SingleLook.Frame.FULL) singleGhostNote()
        if (look == singleLookNow) { singleMenuLook(look); return }
        if (singleLookNow?.frame == SingleLook.Frame.FULL && look.frame == SingleLook.Frame.HIDDEN) s.ghost(singleGhost())
        val was = singleLookNow
        // the tidy pass (the dock zoom): a dock's full view opening from the play docks grows out of that dock's box (taken before the
        // docks go); back to play, it shrinks into the same dock's box (the docks laid again first)
        val zoomOpen = if (was?.docks == true && was.frame == SingleLook.Frame.HIDDEN && look.frame == SingleLook.Frame.FULL)
            singleZoomPiece()?.let { p -> docks?.boxNow(p)?.let { p to it } } else null
        singleLookNow = look
        singlePlayLook(look)
        if (zoomOpen != null) {
            zoomFrom = zoomOpen.first
            val b = zoomOpen.second
            s.zoom(intArrayOf(b.l, b.t, b.r, b.b))
            Log.i("WCHOME", "one screen: ${zoomOpen.first.name.lowercase()} zooms out of its dock")
        } else if (was?.frame == SingleLook.Frame.FULL && look.frame == SingleLook.Frame.HIDDEN && look.docks) {
            val b = zoomFrom?.let { p -> docks?.boxNow(p) }
            if (b != null) {
                s.zoom(intArrayOf(b.l, b.t, b.r, b.b))
                Log.i("WCHOME", "one screen: ${zoomFrom!!.name.lowercase()} zooms back into its dock")
            }
            zoomFrom = null
        } else if (look.frame == SingleLook.Frame.HIDDEN) zoomFrom = null
        roomsRoot?.let { r -> val v = if (look.root == SingleLook.Root.GONE) View.GONE else View.VISIBLE; if (r.visibility != v) r.visibility = v }
        s.look(look)
        singleNpcLook(look)
        singleMenuLook(look)
        Log.i("WCHOME", "one screen: ${look.frame.name.lowercase()}" + (if (look.frame == SingleLook.Frame.FULL) " dim ${look.dim}" else "") +
            ", ${look.root.name.lowercase()}" + (if (look.docks) ", docks" else "") + (look.strip?.let { ", strip $it" } ?: "") + " ($why)")
    }

    /** the dock the open full view grew out of (the tidy pass's zoom): it shrinks back there */
    private var zoomFrom: SinglePlayLayout.Piece? = null

    /** the dock whose full view is opening now: the Chat room = the chat's, Home's map module = the map's, the Quests room = the quest
     *  card's, a party plate's menu = the party list's; anything else = none (the plain fade) */
    private fun singleZoomPiece(): SinglePlayLayout.Piece? = when {
        room == Room.CHAT -> SinglePlayLayout.Piece.CHAT
        room == Room.QUESTS -> SinglePlayLayout.Piece.QUEST
        room == Room.HOME && homeView.fullModuleNow() == HomeModule.MAP -> SinglePlayLayout.Piece.MAP
        room == Room.HOME && homeView.fullModuleNow() == HomeModule.CHAT -> SinglePlayLayout.Piece.CHAT
        room == Room.HOME && homeView.partyMenu.visibility == View.VISIBLE -> SinglePlayLayout.Piece.PARTY
        else -> null
    }

    /** the host's content root (the top window's) */
    private var singleHostRoot: FrameLayout? = null
    /** what the top window showed at its last FULL look: the content's shown children (the rooms column as its ground, its bar and the
     *  room then shown) */
    private var ghostViews: List<View> = emptyList()
    private var ghostGround: View? = null

    private fun singleGhostNote() {
        val r = singleHostRoot ?: return
        val out = ArrayList<View>(8)
        var ground: View? = null
        for (i in 0 until r.childCount) {
            val v = r.getChildAt(i)
            if (v.visibility != View.VISIBLE) continue
            val rr = v as? ViewGroup
            if (v === roomsRoot && rr != null) {
                ground = v
                for (j in 0 until rr.childCount) {
                    val c = rr.getChildAt(j)
                    if (c.visibility != View.VISIBLE) continue
                    if (c === content) shownView?.let { out += it } else out += c
                }
            } else out += v
        }
        ghostViews = out; ghostGround = ground
    }

    /** the picture of what the window showed (null: nothing noted) */
    private fun singleGhost(): android.graphics.Picture? {
        val r = singleHostRoot ?: return null
        val p = SingleFade.record(r, ghostViews, ghostGround)
        ghostViews = emptyList(); ghostGround = null
        return p
    }

    /** the look's safety poll while single screen mode is on: a pure call, applied only on a change ([SingleScreen.LOOK_POLL_MS]) */
    private val singlePoll = object : Runnable {
        override fun run() {
            if (single == null || shell.hostGone()) return
            singleSync("poll")
            ui.postDelayed(this, SingleScreen.LOOK_POLL_MS)
        }
    }

    /** a fight now, for DsForeverScreen's one-screen start rule (held weakly: a replaced host is never kept by it) */
    private val singleFight: () -> Boolean = run {
        val me = java.lang.ref.WeakReference(this)
        val f: () -> Boolean = { me.get()?.let { h -> h.homeView.inFight() || h.lastBook?.combat == true } ?: false }
        f
    }

    private fun singleCoreWire() {
        SingleScreen.fightNow = singleFight
        if (single != null) { ui.removeCallbacks(singlePoll); ui.post(singlePoll) }
    }

    /** what the switch would meet now (the wheel's refusal reads the same) */
    private fun singleAsk(): SingleScreen.Ask {
        val now = System.currentTimeMillis()
        return SingleScreen.Ask(
            swapInUse = ScreenSwap.inUse(this),
            streaming = PlayModes.current == PlayMode.STREAM,
            loading = GameInput.load.loading(now) || LaunchLoad.covers(),
            inWorld = GameLife.worldNow || GameInput.live(now),
            fight = homeView.inFight() || lastBook?.combat == true,
            bottomBusy = single != null && SingleScreen.keysPaused,
        )
    }

    /**
     * THE SWITCH (the wheel's button, after its fold): refused = the line where the wheel's red line stands; Home first (the room on screen
     * lets go by its own routes); the pause wheel's controller free is waited for (at most [SingleScreen.SWITCH_FREE_WAIT_MS]) so the new
     * host never finds the wheel's guest still holding; then DsForeverScreen tears this host down and builds the other window's
     */
    private fun singleSwitch(on: Boolean, why: String) {
        SingleScreen.refusal(singleAsk())?.let { no -> pauseView.note(no); Log.i("WCHOME", "one screen: refused ($no)"); return }
        if (room != Room.HOME) show(Room.HOME)
        val until = SystemClock.uptimeMillis() + SingleScreen.SWITCH_FREE_WAIT_MS
        fun go() {
            if (shell.hostGone()) return
            if (pauseView.freePending() && SystemClock.uptimeMillis() < until) { ui.postDelayed({ go() }, 50L); return }
            // the review (2026-11-25): a fight can begin inside the wait - read again, the wheel's line says it (never a teardown in a fight)
            SingleScreen.refusal(singleAsk())?.let { no -> pauseView.note(no); Log.i("WCHOME", "one screen: refused after the wait ($no)"); return }
            val asked = SingleScreen.request?.invoke(on, why) == true
            Log.i("WCHOME", "one screen ${if (on) "on" else "off"}: ${if (asked) "asked" else "not here (no launcher screen to ask)"} ($why)")
        }
        go()
    }

    /** Home's page as a glance over the game (the wheel's hub; [on] false = back to the game: B, a tap on the dim) */
    private fun singleGlance(on: Boolean, why: String) {
        if (single == null) return
        if (!on && glanceHub && glanceMenu) {
            menuRecord()                                                  // Home's stage folds into the swirl
            glanceMenu = false
            glanceHub = false
            if (!menuNoFold && !singleFight()) barSelect.openMenuAt(Room.HOME, SingleMenu.FOLD_HOLD_MS)
        }
        if (!on) glanceMenu = false
        glanceHub = on
        Log.i("WCHOME", "one screen: Home's glance ${if (on) "on" else "off"} ($why)")
        if (on && room != Room.HOME) show(Room.HOME) else singleSync("Home's glance ($why)")
    }

    /**
     * a touch on the dim beside the panel (TopWindow): a room = the bar's own route Home (= the game; never the disc's touch route, which
     * turns Party mode off on Home); Home's glance = off; the pause wheel reads its own; NPC windows, dialogs, start pages, the quick
     * wheels: NPC's ([singleNpcDim]), else nothing
     */
    fun singleDimTap() {
        if (single == null || shell.hostGone() || !singleReady) return
        if (singleNpcDim()) return
        val i = singleIn()
        if (i.startPages || i.report || i.npc || i.dialog || i.spells || i.pause || i.quick || i.classWheel || i.waiting) return
        menuNoFold = true
        try {
            when {
                room != Room.HOME -> { Log.i("WCHOME", "one screen: a tap on the dim: ${room.name} -> the game"); pickRoom(Room.HOME) }
                glanceHub -> singleGlance(false, "a tap on the dim")
                menu != null && barSelect.open -> { Log.i("WCHOME", "one screen: a tap on the dim: the menu's row drops"); barSelect.close() }
            }
        } finally { menuNoFold = false }
    }

    /**
     * the defensive heal: on this host's first current interact document after a switch, a guest of ours it has nothing open for (the
     * old window's wheel, bar cursor, Home module, tool, class wheel) is freed at once, once - not after the usual grace
     */
    private fun singleHeal(holder: String) {
        if (healDone) return
        healDone = true
        if (!SingleScreen.switchedLately(SystemClock.uptimeMillis())) return
        val id = holder.removePrefix("pad:")
        if (id !in HEAL_IDS) return
        val open = if (id == "class") castView.classRadialOpen() else guestShown(id)
        if (open) return
        val sent = guestTap(GuestPad.cells(questsPad, id, hold = false))
        Log.i("WCHOME", "one screen: the old window's guest $id ${if (sent) "freed" else "not freed (no pad)"}")
        if (sent) DiagLog.event("app", "screens: freed a guest left by the old window ($id)")
    }
    private val HEAL_IDS = setOf("radial", "bar", "home", "tool", "class")

    // ===== SINGLE: PLAY (builder play edits only here) =====
    // SINGLE SCREEN MODE WHILE PLAYING (the user's pick 2026-11-25 for "While playing": "1, 2, and also the chat on the left thr ds toolbar
    // should have the same functionality in single screen mode. We can shift those panels ine and out of combat to all fit better"): the
    // game's own HUD and our Nintendo bar (GameUi's preset, SingleUi), in fights the Wings and our top cast bar, our top cast bar for every
    // cast out of fights too (the add-on told the mode: SingleTop, PadMap m199 / ActionBar nbar25), and over the game Home's own map,
    // Party mode's list and chat in small windows (SingleDocks, SinglePlayLayout: out of combat / in combat, clear of the add-ons' HUD),
    // hold to talk's pop-up over them. The DS toolbar is the router's as ever (Left the Chat room, Up the consumables wheel, Right Home's
    // map module, Down the bar): each opens its panel over the game, and the docks give Home's views back first.

    private var docks: SingleDocks? = null
    /** the party overlay's row windows (PartyOverlay): over the add-on's own party rows while Party mode is on */
    private var partyFrames: SinglePartyFrames? = null
    /** the pod the overlay was last laid under (its fade's timing: SinglePod.fadeMs) */
    private var partyFramesPod: Room? = null
    /** the look applied last (the docks follow it) */
    private var playLook: SingleLook.Look? = null
    private val PLAY_TICK_MS = 100L
    /** while the docks are up: Home's fight word (the shift), Party mode, the live HUD and hold to talk followed (pure reads) */
    private val playTick = object : Runnable {
        override fun run() {
            ui.removeCallbacks(this)
            val d = docks ?: return
            if (!d.up || shell.hostGone()) return
            playStep(animate = true)
            ui.postDelayed(this, PLAY_TICK_MS)
        }
    }

    /** 1529's performance mode on the top screen (held weakly: a replaced host is never kept by it) */
    private val playProbe: () -> Boolean = run {
        val me = java.lang.ref.WeakReference(this)
        val f: () -> Boolean = {
            me.get()?.let { h -> SinglePlayLayout.paced(h.room == Room.HOME, h.homeView.isShown, h.homeView.restElsewhere,
                h.homeView.inFight() || h.lastBook?.combat == true, h.mapView.movingNow()) } ?: false
        }
        f
    }

    /** PLAY: the play docks, the add-on's single flag, the frame pace (end of onCreate) */
    private fun singlePlayWire() {
        val s = single ?: return
        // THE VISION (SingleVision; the user approved the second sheet, 2026-12-01): single screen mode's one look over the game - the
        // glass surfaces, the type scale, the swirl hub, the corner clusters, the controller stepping back behind a menu, the Wings' fade
        SingleVision.on = true
        SingleVision.round2 = true                                       // round 2 (the user's picks on 1552, 2026-12-01)
        SingleLayoutStore.init(this)                                     // the device's single layout and the baked default
        singleEdit = SingleEdit(this, s, singleEditEnv)
        docks = SingleDocks(this, s, castView).also { d ->
            // the 1535 polish's corner buttons (the user: "In the bottom left it should slide open our touch to cast menu and then the bottom
            // right we could have our spiral button and slide open the home menu bar when touched"): touch only, each a toggle
            d.btnL.onTap = { cornerCast() }
            d.btnR.onTap = { cornerRow() }
            d.btnR.art = { c, cx, cy, dd -> strip.drawDiscAt(c, cx, cy, dd) }
            d.btnR.xp = { strip.xp?.fill ?: 0f }
            d.sheetView.paint = { c, kind, w, h -> sheetPaint(c, kind, w, h) }
            // Q3 "A": the chat sheet's Type button by touch
            d.sheetView.onTap = { kind, x, y -> if (kind == "chat" && chatTypeBox.contains(x, y)) { chatType("the Type button"); true } else false }
        }
        // THE PARTY OVERLAY (PartyOverlay; the user's picks 2026-12-07): a row's tap / hold = Home's own party plate handlers
        partyFrames = SinglePartyFrames(this, s).also { pf ->
            pf.onTap = { i -> homeView.onPartyCell?.invoke(i) }
            pf.onLong = { i -> homeView.onPartyLong?.invoke(i) }
        }
        // cb23 THE CORNER'S EDIT (the user's pick 2026-12-08, "Same edit there too"): Home's own edit view for the corner bar in a
        // full-screen window of the top screen, shown only while the edit is on (a held skill carried anywhere; a tap off ends it)
        val castEditWin = s.sub("dockE").also { w ->
            w.put(homeView.dockEditView()); w.place(0, 0, s.screenW, s.screenH); w.touchable(true); w.shown(false)
        }
        homeView.dockEditSize(s.screenW, s.screenH)
        homeView.onDockEdit = { on -> castEditWin.shown(on) }
        // cb23 (the user's pick, "One-time hint"): the corner's one-time "Hold a skill to edit" on the top screen's hint plate
        homeView.onDockHint = { text, ms -> s.hint(text, ms) }
        // B shuts the corner's bar (its press through Home's guest "home" while it holds, else Home's own B watch)
        homeView.onDockCastClose = {
            if (chatSheet) chatSheetSet(false, "B")
            else if (castOpen) { castSet(false, "B"); playStep(animate = true) }
        }
        // round 2: the chat sheet's L / R step its chips
        // Q3 "A" (the user's pick, int/1602): a tap on the docked chat opens the chat sheet (never the bottom screen's Chat room on the stage)
        // the docks pass: the minimap docked beside a pod room (Quests) - a tap opens the Map room's pod (Home is not shown under a room)
        homeView.onDockMapTap = { if (room != Room.HOME && podDocks(room)) { if (room != Room.MAP) pickRoom(Room.MAP); true } else false }
        homeView.onDockChatTap = {
            if (SingleVision.round2 && room == Room.HOME) { if (!chatSheet) chatSheetSet(true, "a tap on the docked chat"); true } else false
        }
        homeView.onDockKey = { k ->
            if (!chatSheet) false else when (k) {
                "PAD1" -> { chatType("A"); true }                         // Q3 "A": A types
                "PADLSHOULDER" -> { homeView.sheetChip = (homeView.sheetChip - 1).coerceAtLeast(0); docks?.sheetView?.invalidate(); true }
                "PADRSHOULDER" -> { homeView.sheetChip = (homeView.sheetChip + 1).coerceAtMost(SingleRound2.CHIPS.size - 1); docks?.sheetView?.invalidate(); true }
                else -> k != "PAD2"
            }
        }
        SingleUi.docks = true                                            // the game's minimap and chat give way to Home's
        // the top panel runs up to 120 Hz: Home's frames (the docked map's trail above all) paced while moving / fighting with Home's rest
        // being the game, not only while Home's page shows (the two-screen probe above stays as it was)
        FramePace.probe = playProbe
        ends.own(FramePace::probe, null)
        // the host's first look (onCreate's show(Room.HOME), before this wiring: no docks yet) given to the docks now - else they would
        // wait for the look's next change (a fresh host after the switch starts on PLAY and stays there)
        singleLookNow?.let { singlePlayLook(it) }
    }

    /** PLAY: the look applied (before the rooms column shows): the docks up with Home's views lent in the PLAY state, else gone and the
     *  views given back before Home's page / a panel shows; the band's controller reader kept running while Home's rest is the game */
    private fun singlePlayLook(l: SingleLook.Look) {
        val d = docks ?: return
        playLook = l
        // THE DOCKS BEHIND ROOM PODS (the user, 2026-12-06: "When a pod room opens, only the docks the pod covers fade, and the rest stay
        // live. That includes Quests A's corner minimap"): a pod room's look keeps the play docks up (SingleLook: docks), laid as PLAY with
        // the pod's covered ones stepped back (playStep)
        val pod = l.docks && l.root == SingleLook.Root.ROOM && podDocks(room)
        val play = l.docks && (room == Room.HOME || pod)
        // the band's controller reader runs whenever Home is the room, as with two screens (Home's page is under every overlay there):
        // never stopped at a look's edge on Home - the class wheel opened from the game (NPC's Home layers), Home's glance, a quick
        // wheel - since a stop lets every held button and stick go at once (PadInput.stop), which would end the class wheel's chord
        castView.readAway = room == Room.HOME
        // THE VISION: a menu over the game - the Wings fade out (the add-on's, PadMap m215), our clusters step back (30 % behind the row,
        // 18 % behind a room or Home's stage), every other dock goes; the ring rises out of the swirl hub
        wingsFadeSet(SingleVision.on && (l.menu || l.sheet != null))
        // round 2's map sheet: Home's open map walks the sheet's column as the sheet draws it (its icons a line), and the column redraws
        // when that cursor moves (it is drawn in the docks' window, not Home's); 0 = the bottom screen's own walk
        homeView.mapSheetCols = if (l.sheet == "map") single?.let { s -> d.plan?.let { p -> SinglePlayLayout.sheet(p, "map", s.screenW, s.screenH).sheet?.w } }
            ?.let { SingleRound2.sideCols(it.toFloat()) } ?: SingleRound2.sideCols(SingleVision.R2_MAP_SIDE.w.toFloat()) else 0
        homeView.onAuraCursor = if (l.sheet == "map") { { d.sheetView.invalidate() } } else null
        // round 2: the chat sheet goes with the play look (a menu, a room, a window over the game)
        if ((!play || pod) && chatSheet) { chatSheet = false; homeView.sheetChip = 0; homeView.dockCast(false) }
        if (!play && SingleVision.on && l.menu && d.up) {
            ui.removeCallbacks(playTick)
            d.plan?.btnR?.let { b -> menuRiseDock = SingleMenu.Box(b.l.toFloat(), b.t.toFloat(), b.r.toFloat(), b.b.toFloat()) }
            d.stepBack(SingleVision.controllerAlpha(if (l.root == SingleLook.Root.GONE) SingleVision.State.HOME_MENU else SingleVision.State.ROOM))
            castSet(false, "the play docks stepped back"); rowAsk = null
            rowReclaim()
            homeView.reclaimFromDocks(keepCast = true)
            partyFramesSync(false, null)
            return
        }
        if (!play) {
            ui.removeCallbacks(playTick)
            d.plan?.row?.let { b -> menuRiseDock = SingleMenu.Box(b.l.toFloat(), b.t.toFloat(), b.r.toFloat(), b.b.toFloat()) }
            if (SingleVision.on) d.plan?.btnR?.let { b -> menuRiseDock = SingleMenu.Box(b.l.toFloat(), b.t.toFloat(), b.r.toFloat(), b.b.toFloat()) }
            d.show(false)
            castSet(false, "the play docks went"); rowAsk = null         // the corner buttons' asks end with the play docks
            rowReclaim()
            homeView.reclaimFromDocks()
            partyFramesSync(false, null)
            return
        }
        // a fresh host starts here with Home never laid (its rooms column GONE from the first look): laid once at the panel's place
        val b = single?.box
        if (b != null && roomsRoot != null && SingleDocks.layHomeOnce(homeView, roomsRoot!!, b[0], b[1], b[2], b[3]))
            Log.i("WCHOME", "one screen: Home laid once for the docks (${homeView.width} x ${homeView.height})")
        // a pod room opened after a room that took the minimap back (a stage room): lent again, so its dock holds it round the pod
        if (pod) homeView.keepMapForPod()
        homeView.lendToDocks(d.chat, d.party, d.map, d.quest, d.castBar, if (SingleVision.on) d.castBarR else null)
        if (!SingleVision.on) rowLend(d.row)                              // the vision: no home row (the ring is the DS menu's row)
        val was = d.up
        d.show(true)
        d.unstep()
        playStep(animate = was)
        ui.removeCallbacks(playTick); ui.postDelayed(playTick, PLAY_TICK_MS)
    }

    /** the party overlay again as it stands (a party / LB word, the add-on's layout): the docks' own state, no re-lay of the docks */
    private fun partyFramesNow() {
        val d = docks ?: return
        if (partyFrames == null) return
        partyFramesSync(d.up && playLook?.docks == true, partyFramesPod)
    }

    /** the party overlay laid: [docksUp] = the play docks stand, [pod] = the pod room over them (its covered rows fade with its timing) */
    private fun partyFramesSync(docksUp: Boolean, pod: Room?) {
        val pf = partyFrames ?: return
        val ms = SinglePod.fadeMs(partyFramesPod, pod, null, out = pod != null)
        partyFramesPod = if (docksUp) pod else null
        pf.sync(docksUp, PartyOverlay.Live.geo, PartyModel.live.party, pod, ms)
    }

    /** a room that keeps the play docks round its pod (single screen mode's vision only; two screens never: [single] null) */
    private fun podDocks(r: Room): Boolean = single != null && SinglePod.roomPod(r, SingleVision.on)

    /** Quests' pod (the user: "Quests A's corner minimap, which stays and shows the quest's area"): the docked minimap draws the area
     *  of the quest picked in the list; 0 (the map's own focus) with any other look */
    private fun podQuestSync(pod: Room?) {
        mapView.roomQuest = if (pod == Room.QUESTS) questsView.podQuestId() else 0
    }

    /** the docks laid for now: the arrangement (Home's fight word), what Home lays (its chat, Party mode's list, its map), the live HUD;
     *  the fight's rolls stand at the map's place (NPC's strip), LB's party picture over the party list; hold to talk's pop-up */
    private fun playStep(animate: Boolean) {
        val d = docks ?: return
        val s = single ?: return
        if (!d.up || shell.hostGone()) return
        val laid = homeView.dockLaid()
        val hud = SinglePlayLayout.Hud(GameUi.hudHeight() ?: SinglePlayLayout.Y_DEF, GameUi.hudWidth() ?: SinglePlayLayout.W_DEF,
            GameUi.hudScale() ?: SinglePlayLayout.S_DEF)
        // the layout editor's tab while it is open (its Combat layout shown with no fight: SingleLayout.preview), else Home's fight word
        val arr = SingleLayout.preview?.let { SingleLayout.arrOf(it) } ?: SinglePlayLayout.arr(homeView.fightShown())
        // the swirl button's ask lasts until the next fight edge (the rule takes the row back then)
        if (d.plan?.arr != null && d.plan?.arr != arr) rowAsk = null
        if (!laid.cast) castSet(false, "no tap-to-cast bar set up")
        val p = SinglePlayLayout.plan(arr, laid.party, hud, s.screenW, s.screenH, homeView.dockPartyH(),
            questH = homeView.dockQuestH(fold = arr == SinglePlayLayout.Arr.IN),
            castH = if (castOpen) (homeView.dockCastH() ?: SinglePlayLayout.CAST_H_DEF) else null, rowAsk = rowAsk, castBtn = laid.cast,
            vision = SingleVision.on, castHidden = SingleVision.on && homeView.dockCastHidden())
        d.btnL.lit = castOpen
        d.btnR.lit = rowAsk == true
        (if (SingleVision.on) p.btnR else p.row)?.let { b -> menuLastRow = SingleMenu.Box(b.l.toFloat(), b.t.toFloat(), b.r.toFloat(), b.b.toFloat()) }
        // the fight's rolls in the map's place, LB's party picture over the party list (NPC's strip, SingleLook rows 9 / 10)
        val l = playLook
        // a pod's sheet (the chat sheet, the map sheet) and a pod room are FULL for their dim only: the docks they do not cover stay live
        // (SinglePod, G4)
        val pod = if (l?.root == SingleLook.Root.ROOM && podDocks(room)) room else null
        val hide0 = SinglePlayLayout.hidden(l?.strip, l?.frame == SingleLook.Frame.FULL && !SinglePod.sheetIsPod(l?.sheet) && pod == null,
            laid.chat, laid.map, laid.quest)
        // THE PARTY OVERLAY (PartyOverlay): while it stands over the add-on's own rows, Home's party dock gives way
        val pfOn = PartyOverlay.active(PartyOverlay.Live.geo, PartyModel.live.party)
        val hide = if (pfOn) hide0 + SinglePlayLayout.Piece.PARTY else hide0
        val before = d.plan?.arr
        d.arrange(p, animate && before != null, hide, sheet = l?.sheet, pod = pod)
        partyFramesSync(true, pod)
        podQuestSync(pod)
        if (before != null && before != p.arr) Log.i("WCHOME", "one screen: the docks ${if (p.arr == SinglePlayLayout.Arr.IN) "into the fight" else "out of the fight"} " +
            "(chat ${p.chatLines} lines${if (p.party != null) ", the party list" else ""})")
        d.talkSync()
    }

    /**
     * THE CORNER BUTTONS (the 1535 polish; the user, 2026-11-26: "I was thinking maybe we could add some touch buttons in the bottome left
     * and right. In the bottom left it should slide open our touch to cast menu and then the bottom right we could have our spiral button
     * and slide open the home menu bar when touched"). Touch only, toggles, in and out of fights alike:
     *  - LEFT: Home's tap-to-cast bar slides in from the left edge over the button (its slots cast on a tap, as on Home; its own fight
     *    rule), a second tap slides it out; it stays open across fight edges and goes with the docks (a panel, a room);
     *  - RIGHT (Home's swirl): the room row slides up on demand - in a fight and in Party mode too - or down when it is up; the ask lasts
     *    until the next fight edge, when the rule (up out of fights) takes it back.
     */
    private var castOpen = false
    private var rowAsk: Boolean? = null

    private fun cornerCast() {
        castSet(!castOpen, "the corner button")
        playStep(animate = true)
    }

    /** the bar open / shut, and B with it (the user's pick: "Yes, B closes it"): Home holds the guest "home" exactly while it is open
     *  (HomeView.dockCast) - every way it shuts frees it at once */
    private fun castSet(open: Boolean, why: String) {
        if (castOpen != open) Log.i("WCHOME", "one screen: the tap-to-cast bar ${if (open) "open" else "shut"} ($why)")
        castOpen = open
        if (::homeView.isInitialized && !(chatSheet && !open)) homeView.dockCast(open)      // (round 2: the chat sheet keeps the hold)
    }

    // ===== SINGLE: ROUND 2's SHEETS (the user on 1552: "pressing right or left still opens a weird top screen version of the bottom DS
    // screen and these need to be revised and fitted for the top screen"; his picks: "Left: chat grows into a wide see-through sheet with
    // channel chips. Right: map grows to a 16:9 pane with buffs, mail, calendar beside it")
    /** the chat sheet is up (D-pad Left): the docked chat grown, its chips; B closes it, L / R step the chips (Home's dock hold) */
    private var chatSheet = false
    /** the room last picked from the row (the cursor comes up there next time) */
    private var menuLastRoom: Room? = null

    private fun chatSheetSet(on: Boolean, why: String) {
        if (chatSheet == on) return
        chatSheet = on
        Log.i("WCHOME", "one screen: the chat sheet ${if (on) "up" else "down"} ($why)")
        if (!on) homeView.sheetChip = 0
        homeView.dockCast(on)
        singleSync("the chat sheet")
    }

    /** Q3 "A": the chat sheet's Type button's box (the sheet view's px), as last drawn */
    private val chatTypeBox = android.graphics.RectF()

    /**
     * Q3 "A": TYPE from the chat sheet - the game's own chat box opened (Enter, as a keyboard's Enter opens it) and the Keyboard tool over
     * the game (Home's type tool, its Keyboard tab: single screen mode's strip "tool"); the chat sheet gives way to it
     */
    private fun chatType(why: String) {
        Log.i("WCHOME", "one screen: the chat sheet types ($why)")
        chatSheetSet(false, "Type")
        InputSink.gameEnter()
        homeView.openTypeTool(1)
        singleSync("Type")
    }

    /** the sheet the look shows: the chat sheet, or Home's map module open (D-pad Right: the map sheet), else none */
    private fun singleSheet(): String? {
        if (single == null || !SingleVision.round2 || room != Room.HOME) return null
        if (chatSheet) return "chat"
        return if (homeView.fullModuleNow() == HomeModule.MAP) "map" else null
    }

    /** a sheet's own pieces, drawn in the docks' sheet window: the chat's chips, the map's side column (Home's own auras and stops) */
    private fun sheetPaint(c: android.graphics.Canvas, kind: String, w: Float, h: Float) {
        val r = android.graphics.RectF(0f, 0f, w, h)
        if (kind == "chat") { chatTypeBox.set(SingleRound2.chatHead(c, r, SingleRound2.CHIPS.map { Tr.t(it.first) }, homeView.sheetChip)); return }
        val s = homeView.sheetSide()
        val det = s.detail
        SingleRound2.mapSide(c, r, s.zone, "", s.buffs.map { id -> id?.let { Icons.get(it) } }, s.debuffs.map { id -> id?.let { Icons.get(it) } },
            s.cursor, s.mail, s.cal, s.mailLit, s.calLit, det, (det as? SingleRound2.SideDetail.Aura)?.icon?.let { Icons.get(it) }, s.note)
        // Q2 "A": an aura's card counts its time down, a refused Remove's note goes: the column draws again each second while either shows
        if ((det is SingleRound2.SideDetail.Aura && det.time.isNotEmpty()) || s.note != null) docks?.sheetView?.postInvalidateDelayed(1000L)
    }

    private fun cornerRow() {
        // the 1536 DS menu (the task: "Down, or the swirl button, lifts the row into the fan"): the row rises with the cursor on the swirl,
        // asking for the controller as Down's command does; a second touch (the row up) drops it
        if (menu != null) {
            if (barSelect.open) { Log.i("WCHOME", "one screen: the swirl button drops the menu's row"); barSelect.close(); return }
            Log.i("WCHOME", "one screen: the swirl button lifts the menu's row")
            barSelect.openOnHome(room, blocked = (::interactView.isInitialized && interactView.visibility == View.VISIBLE) || dialogView.covers())
            return
        }
        val up = docks?.plan?.row != null
        rowAsk = !up
        Log.i("WCHOME", "one screen: the room row ${if (!up) "up" else "down"} (the swirl button)")
        playStep(animate = true)
    }

    /**
     * THE ROOM ROW OVER THE GAME (the 1535 polish; the user on test 1533, 2026-11-26: "We need to hide the top screen xp bar so that we
     * can recreate our home screen row buttons. These hide in combat and out of combat it just ... slides up the home row from the
     * bottom"): while playing, the rooms column's own bar (the Strip: its rooms, Home's disc, our XP track, its touches) is LENT to the
     * docks' row window - one bar, never a copy, exactly as Home lends its map and chat - and given back before any panel shows.
     */
    private class RowLoan(val parent: ViewGroup, val index: Int, val lp: ViewGroup.LayoutParams?, val ty: Float, val vis: Int)
    private var rowLoan: RowLoan? = null

    private fun rowLend(into: ViewGroup) {
        if (strip.parent === into) return
        val parent = strip.parent as? ViewGroup ?: return
        if (rowLoan == null) rowLoan = RowLoan(parent, parent.indexOfChild(strip), strip.layoutParams, strip.translationY, strip.visibility)
        stripBack?.cancel()
        parent.removeView(strip)
        into.addView(strip, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        strip.translationY = 0f
        strip.visibility = View.VISIBLE
    }

    private fun rowReclaim() {
        val l = rowLoan ?: return
        rowLoan = null
        (strip.parent as? ViewGroup)?.removeView(strip)
        strip.scaleX = 1f; strip.scaleY = 1f; strip.pivotX = 0f; strip.pivotY = 0f
        if (l.lp != null) l.parent.addView(strip, minOf(l.index, l.parent.childCount), l.lp) else l.parent.addView(strip, minOf(l.index, l.parent.childCount))
        strip.translationY = l.ty
        strip.visibility = l.vis
    }

    /** the host goes (onDestroy): nothing of the docks left running or held */
    private fun singlePlayEnd() {
        ui.removeCallbacks(playTick); ui.removeCallbacks(ssAgain); ui.removeCallbacks(wpAgain)
        singleEdit?.close(save = false); singleEdit = null
        if (menu != null) SetupBridge.roomTriggers = false                 // the host goes: ZL / ZR the game's again (the 1536 DS menu)
        if (castOpen) castSet(false, "the host goes")
        rowReclaim()
        docks?.close(); docks = null
        if (single != null) {
            SingleVision.on = false; SingleVision.round2 = false
            chatSheet = false
            homeView.mapSheetCols = 0; homeView.onAuraCursor = null
            ui.removeCallbacks(muAgain)
            SingleUi.docks = false
            if (::castView.isInitialized) castView.readAway = false
        }
        if (FramePace.probe === playProbe) FramePace.probe = null
    }

    // ===== SINGLE: THE LAYOUT EDITOR (SingleEdit, SingleLayout) =====
    // The user, 2026-11-30: "I am really unhappy with the homescreen for single screen so I need you to make me edit tools so that I can
    // size everything (including fonts) to get it arranged in a way that makes sense for the default layout. In those edit tools give me
    // a home layout and combat layout to configure by hand". The pause wheel's Edit (and Settings' Edit Home tile) opens it in single
    // screen mode (editHome); its keys come first from DirectPad ("sedit", directPads); the docks stand in its tab (playStep).
    private var singleEdit: SingleEdit? = null

    private val singleEditEnv = object : SingleEdit.Env {
        override fun rule(t: SingleLayout.Tab): Map<SingleLayout.Part, SinglePlayLayout.Box> = singleEditRule(t)
        override fun live(p: SingleLayout.Part): Boolean = p.dock?.let { docks?.windowNow(it) != null } ?: false
        override fun relay() { playStep(animate = true); singleBreathSync() }
        override fun hold(on: Boolean): Boolean = guestTap(GuestPad.cells(questsPad, "home", hold = on))
        override fun ended(saved: Boolean) { if (saved) lastDpad?.let { wingsCheck(it) } }
    }

    /** the editor over the game: Home first (a room shows: its slide, then the editor), refused in a fight (Edit Home's rule) */
    private fun singleEditOpen(why: String) {
        val s = single ?: return
        val e = singleEdit ?: return
        if (homeView.inFight() || lastBook?.combat == true) { s.hint(SINGLE_EDIT_FIGHT, 2500L); Log.i("WCHOME", "single layout editor: refused (a fight; $why)"); return }
        if (room != Room.HOME) {
            show(Room.HOME)
            ui.postDelayed({ if (room == Room.HOME && !shell.hostGone()) e.open(why) }, EDIT_AFTER_SLIDE_MS)
        } else e.open(why)
    }
    private val SINGLE_EDIT_FIGHT = "Edit the layout out of a fight"

    /** the rule's places for [t] (1920 x 1080), every piece given one for the editor's stand-ins: the docks as playStep lays them (the
     *  party list as Party mode would, the quest card, the tap-to-cast bar open, the row up), the hint plate, the breath bar, the stage */
    private fun singleEditRule(t: SingleLayout.Tab): Map<SingleLayout.Part, SinglePlayLayout.Box> {
        val s = single ?: return emptyMap()
        val laid = homeView.dockLaid()
        val hud = SinglePlayLayout.Hud(GameUi.hudHeight() ?: SinglePlayLayout.Y_DEF, GameUi.hudWidth() ?: SinglePlayLayout.W_DEF,
            GameUi.hudScale() ?: SinglePlayLayout.S_DEF)
        val arr = SingleLayout.arrOf(t)
        fun plan(party: Boolean) = SinglePlayLayout.plan(arr, party, hud, s.screenW, s.screenH, homeView.dockPartyH(),
            questH = homeView.dockQuestH(fold = arr == SinglePlayLayout.Arr.IN) ?: 180,
            castH = homeView.dockCastH() ?: SinglePlayLayout.CAST_H_DEF, rowAsk = true, castBtn = true)
        val p = plan(laid.party)
        val pp = if (laid.party) p else plan(true)
        val out = HashMap<SingleLayout.Part, SinglePlayLayout.Box>()
        for (part in SingleLayout.Part.values()) {
            val piece = part.dock ?: continue
            val b = (if (piece == SinglePlayLayout.Piece.PARTY) pp else p).box(piece) ?: continue
            out[part] = SingleLayout.toBase(b, s.screenW, s.screenH)
        }
        out[SingleLayout.Part.HINT] = SingleLayout.hintRule()
        val cb = BreathBarView.singleBox(MirrorTimers.Live.state.cb, SingleLayout.BASE_W, SingleLayout.BASE_H, 1)
        out[SingleLayout.Part.BREATH] = SinglePlayLayout.Box(cb.left, cb.top, cb.right, cb.bottom)
        val st = SingleMenu.STAGE
        out[SingleLayout.Part.MENU] = SinglePlayLayout.Box(st.l.toInt(), st.t.toInt(), st.r.toInt(), st.b.toInt())
        return out
    }

    // ---- the Wings' place for single screen mode (Book b91's fourth page, PadMap m210's `wp`): sent out of combat, one value a batch,
    // after a Save (never while the editor is open: the add-on gets the saved layout only); the add-on keeps it in memory, so a /reload's
    // `wp` of all 20 is answered again here
    private var wpSentAt: Long? = null
    private val wpAgain = Runnable { lastDpad?.let { wingsCheck(it) } }

    private fun wingsCheck(d: PadMapModel.Dpad) {
        if (sendsGone()) return                                          // int/1549: first, as every sender's check (HostEndsTest)
        ui.removeCallbacks(wpAgain)
        if (single == null || !SingleScreen.inUse || singleEdit?.open == true) return
        val want = SingleLayout.wingsWire(SingleLayout.live)
        val field = SingleLayout.wingsNext(want, d.wp) ?: return
        val now = SystemClock.elapsedRealtime()
        if (homeView.inFight() || lastBook?.combat == true || page3Busy(now, "wp") || (wpSentAt?.let { now - it < WP_GAP_MS } == true)) {
            ui.postDelayed(wpAgain, WP_GAP_MS); return
        }
        if (!GameInput.live(System.currentTimeMillis())) { ui.postDelayed(wpAgain, WP_GAP_MS); return }
        val sent = TapBridge.tapsSpaced(this, talentsPad ?: spellsPad, SingleLayout.wingsCells(field, want[field]), SingleTop.GAP_MS)
        Log.i(HomeView.TAG, "one screen: the Wings' place, value ${field + 1} of 6 = ${want[field]} ${if (sent) "sent" else "not sent"}")
        if (sent) wpSentAt = now + 4 * SingleTop.GAP_MS
        ui.postDelayed(wpAgain, WP_GAP_MS)
    }
    private val WP_GAP_MS = 2500L

    // ---- THE WINGS' FADE (SingleVision; the user's pick 2026-12-01: "When a menu opens the Wings fade out, not lift"): Book b93's
    // fourth-page code 28 and its value (PadMapModel.wingsFadeCells), PadMap m215's `mu` said back. Sent at once on a change (in fights
    // too: display only, nothing protected), then checked against `mu` and re-sent until it holds; an add-on without `mu` gets the one send
    private var muWant = false
    private var muSentAt: Long? = null
    private var muSentWant: Boolean? = null
    private val muAgain = Runnable { wingsFadeSend("again") }

    private fun wingsFadeSet(faded: Boolean) {
        if (single == null) return
        if (faded == muWant && muSentWant == faded) return
        muWant = faded
        wingsFadeSend(if (faded) "a menu up" else "the menu gone")
    }

    private fun wingsFadeCheck(d: PadMapModel.Dpad) {
        val have = d.mu ?: return
        if (single == null || have == muWant) { ui.removeCallbacks(muAgain); return }
        val now = SystemClock.elapsedRealtime()
        if (muSentAt?.let { now - it < MU_GAP_MS } != true) wingsFadeSend("mu says ${if (have) 1 else 0}")
    }

    private fun wingsFadeSend(why: String) {
        if (sendsGone()) return
        ui.removeCallbacks(muAgain)
        if (single == null) return
        val now = SystemClock.elapsedRealtime()
        if (page3Busy(now, "mu") || !GameInput.live(System.currentTimeMillis())) { ui.postDelayed(muAgain, MU_RETRY_MS); return }
        val want = muWant
        val sent = TapBridge.tapsSpaced(this, talentsPad ?: spellsPad, PadMapModel.wingsFadeCells(want), SingleTop.GAP_MS)
        Log.i(HomeView.TAG, "one screen: the Wings ${if (want) "fade out" else "come back"} ($why) ${if (sent) "sent" else "not sent"}")
        if (sent) { muSentAt = now + 4 * SingleTop.GAP_MS; muSentWant = want }
        else ui.postDelayed(muAgain, MU_RETRY_MS)
    }
    private val MU_GAP_MS = 2500L

    // ---- feat/app-wings THE TOP SCREEN'S WINGS DRAWN BY THE APP (TopWings, WingsHandoff; the user's pick 2026-12-05 "App draws both"): the
    // wish (Home edit's "Top bar drawn by" App, In fights = Top screen live, two screens, the layer able to show) told to the add-on by
    // Book b99's fourth-page code 33 and its value, PadMap m224's `aw` said back - in fights too (display only, nothing protected: the
    // add-on's Wings frames are plain display frames, EnableMouse(false)); the "on" a lease the app renews (WingsHandoff.RENEW_MS); checked
    // at every current padmap, a setting change and a lost layer; an add-on without `aw` gets nothing (its Wings as before)
    private var awSentAt: Long? = null
    private var awSentWant: Boolean? = null
    private var awTries = 0
    private var awRenewAt: Long? = null
    private val awAgain = Runnable { lastDpad?.let { appWingsCheck(it) } }

    private fun appWingsCheck(d: PadMapModel.Dpad) {
        if (sendsGone()) return
        ui.removeCallbacks(awAgain)
        val by = HomeSettings.wingsBy
        TopWings.by = by
        val live = TopCombatBar.live(HomeSettings.layout.forTab(homeView.fightTab()), d.ct)
        // the layer is made with the wish (out of the fight: GONE, no surface, until a slide); none can be made = no wish
        val want = WingsHandoff.want(by, live, single != null, false, TopWings.layerOk()) && TopWings.prepare()
        TopWings.wanted = want
        TopWings.aw = d.aw
        val now = SystemClock.elapsedRealtime()
        if (awSentWant != want) { awSentWant = want; awTries = 0 }
        when (val act = WingsHandoff.decide(want, d.aw, awSentAt?.let { now - it }, awTries, awRenewAt?.let { now - it })) {
            is WingsHandoff.Act.Send -> {
                if (page3Busy(now, "aw") || !GameInput.live(System.currentTimeMillis())) { ui.postDelayed(awAgain, WingsHandoff.RESEND_MS); return }
                val sent = TapBridge.tapsSpaced(this, talentsPad ?: spellsPad, PadMapModel.appWingsCells(act.on), SingleTop.GAP_MS)
                Log.i(HomeView.TAG, "top Wings by ${if (act.on) "the app" else "the add-on"} (aw says ${d.aw}) ${if (sent) "sent" else "not sent"}")
                if (sent) { awSentAt = now + 4 * SingleTop.GAP_MS; awTries++; if (act.on) awRenewAt = now }
                ui.postDelayed(awAgain, WingsHandoff.RESEND_MS)
            }
            WingsHandoff.Act.Wait -> if (d.aw != null && d.aw != want) ui.postDelayed(awAgain, WingsHandoff.RESEND_MS)
            WingsHandoff.Act.Matched -> {
                awTries = 0
                // on and held (a lease another host may have sent): renewed within RENEW_MS from now at the latest
                if (want) { if (awRenewAt == null) awRenewAt = now; ui.postDelayed(awAgain, WingsHandoff.RENEW_MS) }
            }
        }
    }

    // ---- THE BUTTON GLYPHS FOR THE ADD-ON (issue 699, 1.0.51: one screen mode drew Nintendo faces with Xbox chosen - the add-on's glyphs
    // followed the ABXY location, sent only on a touch-open): the Button glyphs setting told after Book b99's code 33 (, then 10 + the set),
    // dpadState's `gs` said back; checked at every current padmap and a setting change; at most GS_TRIES sends per wish; an add-on
    // without `gs` gets nothing. Display only (nothing protected), in fights too as the Wings' lease
    private var gsSentAt: Long? = null
    private var gsWant = -1
    private var gsTries = 0
    private val gsAgain = Runnable { lastDpad?.let { glyphCheck(it) } }
    private val GS_RESEND_MS = 4_000L
    private val GS_TRIES = 3

    private fun glyphCheck(d: PadMapModel.Dpad) {
        if (sendsGone()) return
        ui.removeCallbacks(gsAgain)
        val have = d.gs ?: return
        val want = PadMapModel.glyphCode(CastSettings.buttonLayout)
        if (want != gsWant) { gsWant = want; gsTries = 0 }
        if (have == want) { gsTries = 0; return }
        if (gsTries >= GS_TRIES) return
        val now = SystemClock.elapsedRealtime()
        if (gsSentAt?.let { now - it < GS_RESEND_MS } == true || page3Busy(now, "gs") || !GameInput.live(System.currentTimeMillis())) {
            ui.postDelayed(gsAgain, GS_RESEND_MS); return
        }
        val sent = TapBridge.tapsSpaced(this, talentsPad ?: spellsPad, PadMapModel.glyphCells(want), SingleTop.GAP_MS)
        Log.i(HomeView.TAG, "button glyphs $want for the add-on (gs says $have) ${if (sent) "sent" else "not sent"}")
        if (sent) { gsSentAt = now + 4 * SingleTop.GAP_MS; gsTries++ }
        ui.postDelayed(gsAgain, GS_RESEND_MS)
    }

    // ---- WHERE THE FACES SIT, FOR THE ADD-ON (a player on 1.0.62: "the orientation of the bars gets twisted b/a get swapped"): the ABXY
    // location went only on a touch-open of the Controller / Spellbook room; now as the glyphs above - code 33, then 13 + the location,
    // dpadState's `pl` said back, the same spacing, tries and "game input live" rules. Display and the cursor's walk only
    private var plSentAt: Long? = null
    private var plWant = -1
    private var plTries = 0
    private val plAgain = Runnable { lastDpad?.let { posCheck(it) } }

    private fun posCheck(d: PadMapModel.Dpad) {
        if (sendsGone()) return
        ui.removeCallbacks(plAgain)
        val want = PadMapModel.posCode(CastSettings.abxyLocation)
        if (want != plWant || d.pl == want) { plWant = want; plTries = 0 }
        val now = SystemClock.elapsedRealtime()
        when (PadMapModel.tell(d.pl, want, plTries, GS_TRIES, plSentAt?.let { now - it }, GS_RESEND_MS,
            page3Busy(now, "pl") || !GameInput.live(System.currentTimeMillis()))) {
            PadMapModel.Tell.NONE -> return
            PadMapModel.Tell.WAIT -> {}
            PadMapModel.Tell.SEND -> {
                val sent = TapBridge.tapsSpaced(this, talentsPad ?: spellsPad, PadMapModel.posCells(want), SingleTop.GAP_MS)
                Log.i(HomeView.TAG, "button positions $want for the add-on (pl says ${d.pl}) ${if (sent) "sent" else "not sent"}")
                if (sent) { plSentAt = now + 4 * SingleTop.GAP_MS; plTries++ }
            }
        }
        ui.postDelayed(plAgain, GS_RESEND_MS)
    }

    // ---- THE TOOLTIP'S STICK HOLD (feat/tooltip-scroll; the user's pick 2026-12-08: "contextual, hold the camera if the tooltip calls for
    // it"): while a room's tooltip is cut at the cap and its right stick scrolls it ([TipHold]), Book b107's fourth-page code 39 then 1 -
    // Interact i190's stick catch keeps the right stick from the camera (the left still walks) - renewed every TipHold.RENEW_MS (the
    // add-on's lease is 10 s); 0 the moment the last one lets go. In fights too (Show / Hide only there). Nothing when nothing was held
    private var thSentAt: Long? = null
    private var thHeld = false
    private val thAgain = Runnable { tipHoldSend("again") }

    private fun tipHoldSend(why: String) {
        if (sendsGone()) return
        ui.removeCallbacks(thAgain)
        val want = TipHold.wanted
        if (!want && !thHeld) return
        val now = SystemClock.elapsedRealtime()
        if (page3Busy(now, "th") || !GameInput.live(System.currentTimeMillis())) { ui.postDelayed(thAgain, TipHold.RETRY_MS); return }
        val sent = TapBridge.tapsSpaced(this, talentsPad ?: spellsPad, PadMapModel.tipHoldCells(want), SingleTop.GAP_MS)
        Log.i(HomeView.TAG, "tooltip stick ${if (want) "held" else "let go"} ($why) ${if (sent) "sent" else "not sent"}")
        if (sent) { thSentAt = now + 4 * SingleTop.GAP_MS; thHeld = want }
        if (want) ui.postDelayed(thAgain, if (sent) TipHold.RENEW_MS else TipHold.RETRY_MS)
        else if (!sent) ui.postDelayed(thAgain, TipHold.RETRY_MS)
    }

    // ---- COOLDOWN NUMBERS (CastSettings.cdNumbers; the user, 2026-12-05: "We need to add a setting to show cooldown numbers on both the
    // tap to cast bar and action bar. My preference is that it hides but others may want it"): Book b98's fourth-page code 35 (off) / 36
    // (on), PadMap m221's `cn` said back. Sent when the setting and `cn` differ (a change here, a /reload there: the add-on keeps it in
    // memory only), in fights too (display only, nothing protected); checked again at every current padmap and re-sent at most every
    // CN_GAP_MS, CN_TRIES times a wish. Off by default on both sides: nothing is ever sent for a player who keeps it off; an add-on
    // without `cn` gets nothing
    private var cnSentAt: Long? = null
    private var cnSentWant: Boolean? = null
    private var cnTries = 0
    private val cnAgain = Runnable { lastDpad?.let { cdNumbersCheck(it) } }

    private fun cdNumbersCheck(d: PadMapModel.Dpad) {
        if (sendsGone()) return
        ui.removeCallbacks(cnAgain)
        val have = d.cn ?: return
        val want = CastSettings.cdNumbers
        if (have == want) { cnTries = 0; cnSentWant = null; return }
        if (cnSentWant != want) { cnSentWant = want; cnTries = 0; cnSentAt = null }
        if (cnTries >= CN_TRIES) return
        val now = SystemClock.elapsedRealtime()
        if ((cnSentAt?.let { now - it < CN_GAP_MS } == true) || page3Busy(now, "cn") || !GameInput.live(System.currentTimeMillis())) {
            ui.postDelayed(cnAgain, CN_GAP_MS); return
        }
        val sent = TapBridge.tapsSpaced(this, talentsPad ?: spellsPad, PadMapModel.cdNumbersCells(want), SingleTop.GAP_MS)
        Log.i(HomeView.TAG, "cooldown numbers ${if (want) "on" else "off"} (cn says ${if (have) 1 else 0}) ${if (sent) "sent" else "not sent"}")
        if (sent) { cnSentAt = now + 4 * SingleTop.GAP_MS; cnTries++ }
        ui.postDelayed(cnAgain, CN_GAP_MS)
    }
    private val CN_GAP_MS = 2500L
    private val CN_TRIES = 5

    // ---- SMART GRAPHICS' MENU (feat/fsg-menu; SmartGraphicsMenu, Book b94's fourth-page codes 29-33): one press = one batch, never
    // beside another page-3 / page-4 batch (one wait and one more try), only while the game is live; in fights too (no game action:
    // Smart Graphics holds its own writes in a fight). The add-on's "fsg" document says the result back (the band shows only that).
    // fix/fsg-six-steps: the taps spaced only as much as the batch needs (SmartGraphicsMenu.gapFor: 150-200 ms, was 400 ms each)
    private var fsgSentAt: Long? = null
    // fix/fsg-press-log (1562): every outcome is ONE line in logcat (WCHOME) and in mem.txt (SmartGraphicsMenu.note: MemWatch.note)
    private fun fsgSend(cells: List<Pair<String, Int>>, what: String, again: Boolean = true): Boolean {
        fun say(out: SmartGraphicsMenu.Sent, why: String? = null) {
            val l = SmartGraphicsMenu.sendLine(what, out, why)
            Log.i(HomeView.TAG, l)
            SmartGraphicsMenu.note(l)
        }
        if (sendsGone()) { say(SmartGraphicsMenu.Sent.GONE); return false }
        val now = SystemClock.elapsedRealtime()
        if (!GameInput.live(System.currentTimeMillis())) { say(SmartGraphicsMenu.Sent.NOT_LIVE); return false }
        if (page3Busy(now, "fsg")) {
            if (!again) { say(SmartGraphicsMenu.Sent.BUSY); return false }
            say(SmartGraphicsMenu.Sent.BUSY_QUEUED)
            val me = java.lang.ref.WeakReference(this)
            ui.postDelayed({ me.get()?.fsgSend(cells, what, again = false) }, CAST_AFTER_TOP_MS)
            return true
        }
        var failWhy: String? = null
        val back = java.util.concurrent.atomic.AtomicBoolean(false)
        // a failure TapBridge reports after the batch was taken (the tap worker) is its own line: "<what> failed after sending (<why>)"
        val gap = SmartGraphicsMenu.gapFor(cells)
        val sent = TapBridge.tapsSpaced(this, talentsPad ?: spellsPad, cells, gap) { w ->
            if (!back.get()) { if (failWhy == null) failWhy = w }
            else { val l = "smart graphics: $what failed after sending (${w.take(80)})"; Log.i(HomeView.TAG, l); SmartGraphicsMenu.note(l) }
        }
        back.set(true)
        say(if (sent) SmartGraphicsMenu.Sent.SENT else SmartGraphicsMenu.Sent.FAILED, failWhy)
        if (sent) fsgSentAt = now + cells.size * gap
        return sent
    }
    private val MU_RETRY_MS = 400L

    // ---- the add-on told the mode (SingleTop: Book b86's fourth page, PadMap m200's `ss`)
    private var ssSentAt: Long? = null
    private var ssSentWant: Boolean? = null
    private var ssTries = 0
    private val ssAgain = Runnable { lastDpad?.let { singleTopCheck(it, fresh = false) } }

    /**
     * [SingleTop]: SingleScreen.inUse vs the add-on's `ss` on every current dpad state, EVERY host (two screens: OFF while the add-on still
     * has it); out of combat, re-sent until `ss` says it, renewed inside the add-on's lease, never beside another page-3 batch.
     * The review (2026-11-25): a lease this host did not send is renewed at once (a new host after a switch or a launcher resume: the
     * old host's lease may lapse before 600 s from here); before the host's first current word the REPLAYED state is acted on for ON only
     * (idempotent: it renews the lease or turns it on, so the first fight after a switch has the Wings), OFF waits for a current word; a
     * batch TapBridge did not send (the game not live: a loading screen) is neither stamped nor counted, and a [fresh] word starts the
     * tries over (no hard stop for the host's life)
     */
    private fun singleTopCheck(d: PadMapModel.Dpad, fresh: Boolean = true) {
        SingleUi.addonSingle = d.ss == 1                                   // (process-wide: the game's cast bar, a late document's too)
        if (sendsGone()) return                                            // the int/1534 review: a host that went sends nothing
        val want = SingleScreen.inUse
        if (!mirrorCurrent && !want) return
        if (ssSentWant != want) { ssSentAt = null; ssTries = 0 }
        if (fresh) ssTries = 0
        val now = SystemClock.elapsedRealtime()
        ui.removeCallbacks(ssAgain)
        if (d.ss == null) return
        if (page3Busy(now, "ss")) { ui.postDelayed(ssAgain, CAST_AFTER_TOP_MS); return }
        val fight = homeView.inFight() || lastBook?.combat == true
        when (val a = SingleTop.decide(want, d.ss, fight, ssSentAt?.let { now - it })) {
            SingleTop.Act.Matched -> {
                ssTries = 0
                if (want) { ssSentWant = want; ui.postDelayed(ssAgain, SingleTop.renewDelay(now, ssSentAt)) } else ssSentWant = null
            }
            SingleTop.Act.Wait -> ui.postDelayed(ssAgain, SingleTop.RESEND_MS)      // a fight: looked at again after it
            is SingleTop.Act.Send -> {
                if (ssTries >= SingleTop.TRIES) return
                ssSentWant = want
                if (!GameInput.live(System.currentTimeMillis())) { ui.postDelayed(ssAgain, SingleTop.RESEND_MS); return }
                // spaced: code 0 taps the cell the prefix's 0 just tapped (TapPad's repeat guard)
                val sent = TapBridge.tapsSpaced(this, talentsPad ?: spellsPad, SingleTop.cells(a.on), SingleTop.GAP_MS)
                Log.i(HomeView.TAG, "one screen: the add-on's single mode ${if (a.on) "on" else "off"} ${if (sent) "sent" else "not sent"}")
                if (sent) { ssSentAt = now + SingleTop.BATCH_MS; ssTries++ }
                if (ssTries < SingleTop.TRIES) ui.postDelayed(ssAgain, if (sent) SingleTop.BATCH_MS + SingleTop.RESEND_MS + 200L else SingleTop.RESEND_MS)
            }
        }
    }

    // ===== q10: A SPELL RADIAL'S CHOSEN ICON, TOLD TO THE ADD-ON =====
    // The user: "My spell radials show books instead of the picked spell icon on the action bars and tap to cast" - the icon chosen for
    // the radial in the Controller room. The top bar is the add-on's own, so each choice the add-on does not hold yet (the `sradial`
    // list's `ic`, RadialMeta.iconsToTell) is tapped in: padtab page 4, code 15 + the radial, six digits (PadMapModel.radialIconCells,
    // Book b91), spaced as single screen mode's. Out of combat only, one radial at a time, at most RICON_TRIES per value; the next list
    // confirms it (display only on the add-on's side: our saved table).
    private var riconSentAt: Long? = null
    private val riconTold = HashMap<Pair<Int, Int>, Int>()           // (slot, icon) -> tries
    private var riconLastAt = 0L
    private val riconAgain = Runnable { radialIconCheck() }
    private fun radialIconCheck() {
        if (sendsGone()) return
        ui.removeCallbacks(riconAgain)
        val want = RadialMeta.iconsToTell().firstOrNull { (riconTold[it] ?: 0) < RICON_TRIES } ?: return
        val now = SystemClock.elapsedRealtime()
        if (page3Busy(now, "ricon")) { ui.postDelayed(riconAgain, CAST_AFTER_TOP_MS); return }
        if (now - riconLastAt < RICON_GAP_MS) { ui.postDelayed(riconAgain, RICON_GAP_MS - (now - riconLastAt)); return }
        if (homeView.inFight() || lastBook?.combat == true || !GameInput.live(System.currentTimeMillis())) {
            ui.postDelayed(riconAgain, SingleTop.RESEND_MS); return
        }
        val cells = PadMapModel.radialIconCells(want.first, want.second) ?: run { riconTold[want] = RICON_TRIES; return }
        val sent = TapBridge.tapsSpaced(this, talentsPad ?: spellsPad, cells, SingleTop.GAP_MS)
        Log.i(HomeView.TAG, "spell radial ${want.first}: its chosen icon ${want.second} ${if (sent) "sent" else "not sent"}")
        riconLastAt = now
        if (sent) { riconSentAt = now + cells.size * SingleTop.GAP_MS; riconTold[want] = (riconTold[want] ?: 0) + 1 }
        ui.postDelayed(riconAgain, cells.size * SingleTop.GAP_MS + RICON_GAP_MS)
    }
    private val RICON_TRIES = 3
    private val RICON_GAP_MS = 2_500L

    // ===== hub81: THE BREATH BAR =====
    // The user on test 1545: "The breath bar when underwater is showing on the top screen. It should show below the cast and swing bar and
    // flash the bottom screen red when below 25%". The add-on's "mirror" document (MirrorTimers.Live) drives three pictures: Home's layer
    // under the cast and swing line (HomeView.breathBar), the bottom screen's red edges ([breathEdge]) and, in single screen mode, two
    // never-focused top-screen windows instead - "breath" right under our top cast bar (the document's `cb`) and "breathEdge" over the whole
    // screen while breath or fatigue is under 25 %. Draw only: nothing touchable, nothing sent.
    private val breathEdge by lazy { BreathEdgeView(this) }
    private var singleBreathBar: BreathBarView? = null
    private var singleBreathEdge: BreathEdgeView? = null
    /** the breath bar's unit (px a frame px): the screen's scale, or the layout editor's box (SingleLayout.breathBox) */
    private var breathUnit = 1f
    private val singleBreathTick = Runnable { singleBreathSync() }
    private val breathWatch: () -> Unit = { singleBreathSync() }

    /** single screen mode only (end of onCreate): the two top-screen windows' views, the document watched */
    private fun singleBreathWire() {
        val s = single ?: return
        val u = s.screenH / 1080f
        breathUnit = u
        singleBreathBar = BreathBarView(this, castView).apply {
            unit = { breathUnit }
            textK = { SingleLayout.text(SingleLayout.Part.BREATH) }
            // the window's top is the line's foot a gap down: the bar starts at the window's top
            anchor = { out -> out.set(0f, -BreathBarView.GAP * breathUnit, width.toFloat(), -BreathBarView.GAP * breathUnit); true }
        }
        singleBreathEdge = BreathEdgeView(this)
        MirrorTimers.Live.watch(breathWatch)
        singleBreathSync()
    }

    /** the top screen's two windows as the document says now: placed / shown while a timer runs (its slide out first), the edges while
     *  flashing; looked at again 4 times a second while anything shows (the value crosses 25 % by itself) */
    private fun singleBreathSync() {
        val s = single ?: return
        val bar = singleBreathBar ?: return
        val edge = singleBreathEdge ?: return
        if (shell.hostGone()) return
        val now = android.os.SystemClock.uptimeMillis()
        val st = MirrorTimers.Live.state
        val ts = MirrorTimers.shown(st, now)
        val wb = s.sub("breath")
        // the single layout editor (SingleLayout's breath bar): its box (the bars' height its own) and its label's size, or hidden
        val r0 = BreathBarView.singleBox(st.cb, s.screenW, s.screenH, maxOf(1, ts.size))
        val laid = SingleLayout.breathBox(SinglePlayLayout.Box(r0.left, r0.top, r0.right, r0.bottom), maxOf(1, ts.size), s.screenW, s.screenH)
        if (ts.isNotEmpty() && laid != null) {
            val (r, u) = laid
            breathUnit = u
            wb.put(bar); wb.place(r.l, r.t, r.r, r.b); wb.touchable(false); wb.shown(true)
            bar.invalidate()
        } else if (bar.slide.k <= 0f || laid == null) wb.shown(false)
        val we = s.sub("breathEdge")
        if (edge.flashing(now)) {
            we.put(edge); we.place(0, 0, s.screenW, s.screenH); we.touchable(false); we.shown(true)
        } else we.shown(false)
        ui.removeCallbacks(singleBreathTick)
        if (ts.isNotEmpty() || bar.slide.k > 0f) ui.postDelayed(singleBreathTick, 250L)
    }

    // ===== SINGLE: MENU (the 1536 DS menu, pass 1) =====
    // THE DS MENU MADE FOR THE TOP SCREEN (SingleMenu; the user on test 1533, 2026-11-26: "When pressing down to open the ds menu in full
    // screen its like opening the ds menu bottom screen on the top screen ... I want it to be its own experience that feels like it was
    // made for the top screen"; the picks: direction C "the row rises", the cursor on the swirl, ship in passes, fights as on two screens
    // with the red swirl and B and the red edges). The input is the bar cursor's, unchanged: D-pad Down from the game (the app's own
    // reader opens it at once, the add-on's "home" command confirms it and the guest "bar" holds the controller - b98 / hub7), the
    // bottom-right swirl button (a touch: the same hold), a fold after a room's B. The row is SingleMenuView's (round icons round Home's
    // swirl); A on a room unfolds it onto the stage (the rooms column laid there: SingleMenu.place); B folds it back into its disc and
    // the cursor comes up on it; B again drops the row. ZL / ZR step room to room from the app's own reader (never in the Controller
    // room). Every key of ours goes back the moment the menu closes: the bar's free (HomeBarSelect.close), the rooms' own leaves.

    private var menu: SingleMenuView? = null
    /** int/1536: the app is away (onStop, a park's too) until onStart (the return's too): no room holds ZL / ZR meanwhile */
    private var menuAway = false
    private val menuMachine = SingleMenu.Machine()
    /** Home's glance came from the row's swirl: Home's page on the stage, B folds it back into the swirl */
    private var glanceMenu = false
    /** a route straight to the game (a tap on the dim): nothing folds back into the row */
    private var menuNoFold = false
    /** the row drops after its last B until then (uptime ms; the look's row 5c) */
    private var menuDropUntil = 0L
    /** the room just left as it looked (the fold's / the slide's ghost), in the column's own px */
    private var menuPic: android.graphics.Picture? = null
    private var menuPicSrc: SingleMenu.Box? = null
    /** the rooms column's place on the stage (null = the centred panel, as before) */
    private var menuPlace: SingleMenu.Place? = null
    /** the docked row's place as the docks went (the fan rises from it), and its last place (a drop out of a fight lands there) */
    private var menuRiseDock: SingleMenu.Box? = null
    private var menuLastRow: SingleMenu.Box? = null
    /** the bar (the rooms column's Strip) hidden under the menu: the row is the menu's */
    private var menuHidStrip = false

    /** MENU: its wiring (end of onCreate, single screen mode only): the two layers round the rooms column, the bar cursor as its row */
    private fun singleMenuWire() {
        val s = single ?: return
        val r = singleHostRoot ?: return
        val m = SingleMenuView(this)
        m.w = s.screenW; m.h = s.screenH
        m.order = SingleMenu.order(strip.order)
        m.cursorOf = { if (barSelect.open) barSelect.cursor else null }
        m.fightNow = singleFight
        m.triggersOn = { SingleMenu.triggersStep(room, true, room == Room.SPELLBOOK && !spellbookView.shouldersFree()) }
        m.drawRoom = { c, rm, cx, cy, size -> strip.drawRoomPicture(c, rm, cx, cy, size) }
        m.drawSwirl = { c, cx, cy, d -> strip.drawDiscAt(c, cx, cy, d) }
        m.onDisc = { rm -> menuDisc(rm) }
        m.onPage = { box, a -> menuPage(box, a) }
        // THE POD FRAME (SinglePod, rollout step 2): the pod rooms' title rows (Quests: its count, its tab chips, its note) and a finger
        // on a chip; the Map pod's frame names the room alone (its own crumbs say where)
        m.podHead = { rm -> when (rm) { Room.QUESTS -> questsView.podHead(); Room.BAGS -> bagsView.podHead(); else -> null } }
        m.onPodTab = { rm, i -> if (rm == Room.QUESTS) questsView.podTab(i) }
        questsView.onPodHead = { menu?.podSync() }
        bagsView.onPodHead = { menu?.podSync() }
        val fill = { FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }
        m.back.visibility = View.GONE; m.front.visibility = View.GONE
        r.addView(m.back, 0, fill())                                       // under the rooms column: the stage's frame
        r.addView(m.front, r.indexOfChild(barSelect) + 1, fill())          // over it: the row, the ghost, the red edges
        menu = m
        barSelect.menuOrder = { SingleMenu.order(strip.order) }
        barSelect.sticky = { menu != null }
        barSelect.drawn = { menu == null }
        // the row comes / goes in the next frame's look (posted: a pick closes the cursor a moment before its room shows)
        barSelect.onShown = { _ -> ui.post { if (!shell.hostGone()) singleSync("the menu's row") } }
        barSelect.onMoved = { menu?.front?.invalidate() }
        singleLookNow?.let { singleMenuLook(it) }
    }

    /** MENU: the look applied (after the rest of single screen mode's): the machine's motion, the column on the stage, the swirl's look */
    private fun singleMenuLook(look: SingleLook.Look) {
        val m = menu ?: return
        val s = single ?: return
        try { singleMenuLookNow(m, s, look) } finally { menuTriggersSync() }
    }

    private fun singleMenuLookNow(m: SingleMenuView, s: SingleShell, look: SingleLook.Look) {
        m.order = SingleMenu.order(strip.order)
        val shown: Room? = if (!look.menu) null else when (look.root) {
            SingleLook.Root.ROOM -> room
            SingleLook.Root.HOME -> Room.HOME
            else -> null
        }
        // a pick / a fold closes the cursor a moment before what follows shows: that frame changes nothing ([menuState]'s HELD)
        if (look.menu && menuRowNow == MenuRow.HELD) return
        val rowUp = look.menu && (shown != null || menuRowNow == MenuRow.UP)
        val from = menuMachine.phase
        val mv = menuMachine.sync(rowUp, shown)
        val phase = menuMachine.phase
        if (phase != SingleMenu.Phase.CLOSED) { menuDropUntil = 0L; menuGoneAt = 0L; menuGoneLooked = false }
        // the play docks' swirl hub (the same Strip disc) never wears B either: B is the game's there (the user on 1552)
        strip.menuRed = if (look.menu) SingleMenu.swirlRed(singleFight(), phase) else if (SingleVision.on) false else null
        if (look.menu) menuStripHide(true)
        menuColumn(shown?.let { SingleMenu.place(it, s.screenW, s.screenH) })
        val vis = if (look.menu) View.VISIBLE else View.GONE
        if (m.back.visibility != vis) m.back.visibility = vis
        if (m.front.visibility != vis) m.front.visibility = vis
        if (mv == SingleMenu.Move.NONE && m.phase == phase && m.room == shown) return
        val dock = when (mv) {
            SingleMenu.Move.RISE, SingleMenu.Move.RISE_UNFOLD -> menuRiseDock
            SingleMenu.Move.DROP, SingleMenu.Move.FOLD_DROP -> if (homeView.fightShown()) null else menuLastRow
            else -> null
        }
        menuRiseDock = null
        m.play(mv, phase, shown, menuPic, menuPicSrc, dock)
        menuPic = null; menuPicSrc = null
        if (mv != SingleMenu.Move.NONE) Log.i("WCHOME", "one screen: the DS menu ${from.name.lowercase()} -> ${phase.name.lowercase()}" +
            (shown?.let { " (${it.name})" } ?: "") + ": ${mv.name.lowercase()} ${SingleMenu.ms(mv)} ms")
    }

    /** the row for the look: none, up (the bar cursor), HELD (the menu with nothing of it open, for one frame: a pick closes the cursor a
     *  moment before its room shows, a room's leave goes Home a moment before the fold reopens the row), DROP (its drop's time: row 5c) */
    private enum class MenuRow { NONE, UP, HELD, DROP }
    private var menuRowNow = MenuRow.NONE
    /** the menu was first seen with nothing of it open (uptime ms, 0 = not), and the next frame has looked again */
    private var menuGoneAt = 0L
    private var menuGoneLooked = false

    /** MENU: the row's state now (read by every look); a drop starts only when the next frame still has nothing of the menu open */
    private fun menuState(): MenuRow {
        menuRowNow = menuStateNow()
        return menuRowNow
    }

    private fun menuStateNow(): MenuRow {
        if (menu == null) return MenuRow.NONE
        val now = SystemClock.uptimeMillis()
        if (barSelect.open) { menuGoneAt = 0L; menuGoneLooked = false; return MenuRow.UP }
        val closing = menuMachine.phase != SingleMenu.Phase.CLOSED && room == Room.HOME && !glanceHub
        if (!closing) { menuGoneAt = 0L; menuGoneLooked = false; return if (now < menuDropUntil) MenuRow.DROP else MenuRow.NONE }
        if (menuDropUntil != 0L) return if (now < menuDropUntil) MenuRow.DROP else MenuRow.NONE
        if (!menuGoneLooked) {
            if (menuGoneAt == 0L) {
                menuGoneAt = now
                ui.post { if (!shell.hostGone()) { menuGoneLooked = true; singleSync("the menu: nothing of it open") } }
            }
            return MenuRow.HELD
        }
        val ms = SingleMenu.ms(if (menuMachine.phase == SingleMenu.Phase.ROOM) SingleMenu.Move.FOLD_DROP else SingleMenu.Move.DROP)
        menuDropUntil = now + ms
        ui.postDelayed({ if (!shell.hostGone()) singleSync("the menu's row dropped") }, ms + 16L)
        return MenuRow.DROP
    }

    /** MENU: the room on the stage pictured as it is now (before a room change takes its views): the fold's / the slide's ghost */
    private fun menuRecord() {
        if (menu == null || menuMachine.phase != SingleMenu.Phase.ROOM) return
        val col = roomsRoot ?: return
        val p = menuPlace ?: return
        if (col.width <= 0 || col.visibility != View.VISIBLE) return
        menuPic = try {
            android.graphics.Picture().also { pic ->
                val c = pic.beginRecording(p.colW, p.cut)
                c.clipRect(0, 0, p.colW, p.cut)
                col.draw(c)
                pic.endRecording()
            }
        } catch (t: Throwable) { null }
        menuPicSrc = SingleMenu.Box(0f, 0f, p.colW.toFloat(), p.cut.toFloat())
    }

    /** MENU: a room on the stage was left for Home (B, its own leave, the swirl): out of a fight it folds into its disc, the row's cursor
     *  up on it (SingleMenu.back); in a fight, or a room not on the row, straight to the game (the row drops) */
    private fun menuFoldBack(was: Room) {
        if (single == null || menu == null || menuNoFold) return
        if (menuMachine.phase != SingleMenu.Phase.ROOM) return
        if (SingleMenu.back(singleFight(), was, SingleMenu.order(strip.order)) != SingleMenu.Back.ROW) return
        barSelect.openMenuAt(was, SingleMenu.FOLD_HOLD_MS)
    }

    /** MENU: Home's stage (A on the row's swirl): Home's page as a glance on the stage; B folds it back into the swirl */
    private fun menuHomeStage(why: String) {
        if (single == null) return
        // ROUND 2 (the user's pick: "One smooth motion ... drops back in 180 ms"): Home IS the game with its docks - A on the swirl drops
        // the row, everything back at once (no second page, no fold, no hold)
        if (SingleVision.round2) { Log.i("WCHOME", "one screen: A on the swirl: the row drops ($why)"); barSelect.close(); return }
        if (barSelect.open) barSelect.close()
        glanceMenu = true
        singleGlance(true, why)
    }

    /** MENU: a finger on a disc of the row: the row's A (the swirl: Home's stage); with a room on the stage another room is a room change,
     *  the swirl B's own route (a fold out of a fight, the game in one) */
    private fun menuDisc(r: Room) {
        if (single == null || shell.hostGone()) return
        when (menuMachine.phase) {
            SingleMenu.Phase.ROW -> if (r == Room.HOME) menuHomeStage("a touch on the row's swirl") else pickRoom(r)
            SingleMenu.Phase.ROOM -> when {
                r != Room.HOME -> if (r != room) pickRoom(r)
                room == Room.HOME -> singleGlance(false, "a touch on the swirl")
                else -> {
                    val toGame = SingleMenu.back(singleFight(), room, SingleMenu.order(strip.order)) == SingleMenu.Back.GAME
                    menuNoFold = toGame
                    try { pickRoom(Room.HOME) } finally { menuNoFold = false }
                }
            }
            SingleMenu.Phase.CLOSED -> {}
        }
    }

    /** MENU: ZL / ZR in a room on the stage: the room before / after it on the row (SingleMenu.triggersStep: not in the Controller room,
     *  not while a Spellbook page holds the shoulders, only while the controller is ours; nothing of ours over the room) */
    private fun menuTrigger(right: Boolean) {
        if (menu == null || single == null || menuMachine.phase != SingleMenu.Phase.ROOM || room == Room.HOME) return
        // the ONE decision (SetupBridge.roomTriggers): the launcher held this press back from the game exactly while it is set
        menuTriggersSync()
        if (!SetupBridge.roomTriggers) return
        // G3: in a fight the step skips the rooms that do not open then (SinglePod.step)
        val fight = SingleVision.on && (homeView.inFight() || lastBook?.combat == true)
        val next = SinglePod.step(SingleMenu.order(strip.order), room, if (right) 1 else -1, fight) ?: return
        Log.i("WCHOME", "one screen: ${if (right) "ZR" else "ZL"} in ${room.name} -> ${next.name}")
        pickRoom(next)
    }

    /**
     * MENU: ZL / ZR HELD BACK FROM THE GAME while a room on the stage owns them (the user's pick, pass 2: "HOLD THEM BACK from the game while
     * a room is open, so they only switch rooms, the way L / R only switch tabs ... Give them back the moment the room closes"):
     * SingleMenu.triggersHeld - not in the Controller room, not while a Spellbook page holds the shoulders, only while the controller is
     * ours, nothing of ours over the room. Set at every look (the poll too, every 100 ms) and the moment the room closes
     */
    private fun menuTriggersSync() {
        val live = menu != null && single != null && !menuAway && !shell.hostGone() && room != Room.HOME && SingleMenu.triggersHeld(menuMachine.phase, room,
            held = capHolder.isNotEmpty() || padOwner.roomMode(),
            bookHoldsTriggers = room == Room.SPELLBOOK && !spellbookView.shouldersFree(),
            covered = (::interactView.isInitialized && interactView.visibility == View.VISIBLE) || dialogView.covers() || radialView.isOpen ||
                (::pauseView.isInitialized && pauseView.isOpen) || tradOpen() || spellsOverlay.visibility == View.VISIBLE || barSelect.open)
        if (SetupBridge.roomTriggers == live) return
        SetupBridge.roomTriggers = live
        Log.i("WCHOME", "one screen: ZL / ZR ${if (live) "held back from the game for ${room.name}" else "the game's again"}")
    }

    /** MENU: the room's page now ([box] on the screen, its [alpha]): the rooms column drawn there (one transform, no layout) */
    private fun menuPage(box: SingleMenu.Box?, alpha: Float) {
        val col = roomsRoot ?: return
        val p = menuPlace ?: return
        if (box == null) return
        val k = box.w / p.colW
        col.pivotX = 0f; col.pivotY = 0f
        col.scaleX = k; col.scaleY = k
        col.translationX = box.l - col.left; col.translationY = box.t - col.top
        col.alpha = alpha
    }

    /** MENU: the rooms column on the stage ([place]: laid at its size, cut at the room's foot - the bar's place is the row's) or back in
     *  the centred panel (null: exactly as boxAll laid it); Bags' 16:9 layout with it */
    private fun menuColumn(place: SingleMenu.Place?) {
        val col = roomsRoot ?: return
        val s = single ?: return
        if (place == null) {
            if (menuPlace == null) return
            menuPlace = null
            val mg = SingleScreen.boxMargins(intArrayOf(0, 0, 0, 0), s.box, s.screenW, s.screenH)
            col.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                .apply { setMargins(mg[0], mg[1], mg[2], mg[3]) }
            col.scaleX = 1f; col.scaleY = 1f; col.translationX = 0f; col.translationY = 0f; col.alpha = 1f; col.clipBounds = null
            menuWide(null)
            menuPod(null)
            return
        }
        if (place != menuPlace) {
            menuPlace = place
            col.layoutParams = FrameLayout.LayoutParams(place.colW, place.colH)
            col.clipBounds = android.graphics.Rect(0, 0, place.colW, place.cut)
            menuPage(place.drawn, col.alpha)
        }
        menuWide(if (place.wideRoom) room else null)
        menuPod(if (SinglePod.roomPod(room, SingleVision.on)) room else null)
    }

    /** MENU: the pod room on show ([r], null = none) draws its pod form (Quests: its list on the frame's glass, its card beside it) */
    private fun menuPod(r: Room?) {
        if (::questsView.isInitialized) questsView.podList = if (r == Room.QUESTS) SinglePod.listW(Room.QUESTS).toFloat() else 0f
        // step 3: Bags' page right of its tooltip's column, as wide as its frame
        if (::bagsView.isInitialized) bagsView.podPage = if (r == Room.BAGS) SinglePod.pageW(Room.BAGS) else 0
        // the column's own ink goes under a pod (the frame's glass and the game show through round the room's own drawing)
        roomsRoot?.background?.alpha = if (r != null || homeView.singleLayersOnly) 0 else 255
    }

    /** MENU: the rooms with a 16:9 layout of their own laid wide ([r] the one on the stage, null = none): each keeps the bottom screen's
     *  page on the left (SingleMenu.PANEL_W) and uses the rest */
    private fun menuWide(r: Room?) {
        val w = SingleMenu.PANEL_W
        if (::bagsView.isInitialized) bagsView.wideLeft = if (r == Room.BAGS) w else 0
        if (::characterView.isInitialized) characterView.wideRight = if (r == Room.CHARACTER) w else 0
        if (::spellbookView.isInitialized) spellbookView.wideRight = if (r == Room.SPELLBOOK) w else 0
    }

    /** MENU: the rooms column's bar hidden while the menu shows (its row is the menu's), shown again after (Home's layers keep it hidden) */
    private fun menuStripHide(on: Boolean) {
        if (on) {
            if (strip.parent === roomsRoot && strip.visibility == View.VISIBLE) { strip.visibility = View.INVISIBLE; menuHidStrip = true }
        } else if (menuHidStrip) {
            menuHidStrip = false
            strip.visibility = if (homeView.singleLayersOnly) View.INVISIBLE else View.VISIBLE
        }
    }

    // ===== SINGLE: NPC (builder npc edits only here) =====
    // SINGLE SCREEN MODE, THE NPC PART (SingleNpc; the user's picks 2026-11-25 "Ours over the game", "Centred panel"): our NPC windows,
    // the game's pop-ups and every room are the panel over the dim (SingleLook rows 2 / 4: nothing to do here but the inputs); the quick
    // wheels draw whole over a light dim (Home's page is not drawn: the wheel never goes into Home's slot then) and close at a tap on
    // the dim; the class wheel is Home's layer alone (HomeView.singleLayersOnly: no page, no ground, no bar); the type tool, the
    // fight's small rolls and LB's picture go into ONE strip window over the game with the rest of the screen the game's; our own
    // activities open on the other screen; Home's notes are the hint plate while Home's page is not drawn. Two screens: nothing here
    // runs (every entry is `single`'s).

    /** the strip window's kind now (SingleLook.Look.strip: SingleNpc.TOOL / ROLLS / LB) and the view it hosts */
    private var stripKind: String? = null
    private var stripView: View? = null
    /** where the lent view came from (the host's content: its place in the z-order and its boxed params), to go back exactly there */
    private var stripFrom: ViewGroup? = null
    private var stripIndex = -1
    private var stripLp: ViewGroup.LayoutParams? = null
    /** LB's picture's plate in the strip (over the left dock's party list: the picture on a solid ground) */
    private val lbHolder: FrameLayout by lazy {
        object : FrameLayout(this@CompanionHost) {
            private val r = android.graphics.RectF()
            init { setWillNotDraw(false) }
            override fun onDraw(c: android.graphics.Canvas) { r.set(0f, 0f, width.toFloat(), height.toFloat()); UiKit.menu(c, r, solid = true) }
        }
    }

    /** Home's page is not drawn now (the rooms column GONE: the PLAY state, a quick wheel, the strip) */
    private fun singleHomeHidden(): Boolean = single != null && roomsRoot?.visibility != View.VISIBLE

    /** NPC: its wiring (end of onCreate) */
    private fun singleNpcWire() {
        single ?: return
        radialView.single = true
        targetRadial.single = true
        // the consumables / spell wheel takes Home's middle slot only while Home's page is drawn (its glance); over the game it draws whole
        val slot0 = radialView.homeSlot
        radialView.homeSlot = { open -> if (open && singleHomeHidden()) null else slot0?.invoke(open) }
        // the fight's small roll panel in the strip: the strip's whole window is its "minimap"
        val box0 = dialogView.mapBox
        dialogView.mapBox = {
            if (stripView === dialogView) android.graphics.RectF(0f, 0f, dialogView.width.toFloat(), dialogView.height.toFloat()) else box0()
        }
        // LB's picture in the strip: centred in its plate, scaled to the left dock's columns
        val place0 = lbView.place
        lbView.place = {
            if (stripView === lbHolder && lbView.width > 0) single?.let { s ->
                val f = SingleNpc.lbFit(lbView.width, s.screenH)
                LbFit.Place(f[0], f[1], f[2], 0f, 0f)
            } else place0?.invoke()
        }
        // LB held / let go: the look at once (not at the next safety poll)
        val shoulders0 = castView.onShoulders
        castView.onShoulders = { lb, rb -> shoulders0?.invoke(lb, rb); singleSync("the shoulders") }
    }

    /** NPC: the inputs it adds to the look: the fight's small rolls, the tool's tab (the tool alone is no Home sub-state: it is the
     *  strip), the layout editor */
    private fun singleNpcIn(i: SingleLook.In): SingleLook.In {
        if (single == null) return i
        val m = if (::dialogView.isInitialized) dialogView.rollMode() else DialogView.RollMode.NONE
        val rolls = ::dialogView.isInitialized && SingleNpc.rollsSmall(dialogView.showing(), dialogView.covers(),
            m == DialogView.RollMode.COMPACT, m == DialogView.RollMode.PILL)
        val tab = homeView.toolTab()
        var o = i.copy(fightRolls = rolls, tool = tab, layoutEdit = ::layoutPage.isInitialized && layoutPage.visibility == View.VISIBLE)
        if (tab >= 0) o = o.copy(homeSub = homeView.subBesidesTool() || (barSelect.open && menu == null) || homeView.editing ||
            homeView.partyMenu.visibility == View.VISIBLE || homeView.targetMenu.visibility == View.VISIBLE)
        return o
    }

    /** NPC: the look applied (after the top window has it): the class wheel's layers alone, the strip */
    private fun singleNpcLook(l: SingleLook.Look) {
        single ?: return
        val layers = l.root == SingleLook.Root.HOME_LAYERS
        if (homeView.singleLayersOnly != layers) {
            homeView.singleLayersOnly = layers
            // the rooms column's own ground and the room bar go with Home's page: the class wheel alone over the game
            roomsRoot?.background?.alpha = if (layers) 0 else 255
            strip.visibility = if (layers) View.INVISIBLE else View.VISIBLE
            Log.i("WCHOME", "one screen: the class wheel ${if (layers) "alone over the game" else "back on Home's page"}")
        }
        stripSync(l.strip)
    }

    /** the strip window hosts [kind]'s view (null = nothing: the view back where it came from, the window gone) */
    private fun stripSync(kind: String?) {
        val s = single ?: return
        if (kind == stripKind && stripView != null) { stripPlace(); return }
        stripBack()
        val v: View = when (kind) {
            SingleNpc.TOOL -> homeView.singleToolLend(SingleNpc.boxScale(s.screenW, s.screenH))?.also { t ->
                t.onTab = { _ -> if (stripView === t) stripPlace() }
            }
            SingleNpc.ROLLS -> dialogView.takeIf { it.parent != null }
            SingleNpc.LB -> lbView.takeIf { it.parent != null }
            SingleNpc.START -> startView.takeIf { it.parent != null }        // the waiting page's row over the game (row 2b)
            else -> null
        } ?: run { if (kind != null) Log.i("WCHOME", "one screen: the strip's $kind has nothing to show"); return }
        stripKind = kind
        if (kind != SingleNpc.TOOL) {                         // (the tool: Home's own, lent by HomeView.singleToolLend)
            val from = v.parent as ViewGroup
            stripFrom = from; stripIndex = from.indexOfChild(v); stripLp = v.layoutParams
            from.removeView(v)
        }
        if (kind == SingleNpc.LB) {
            lbHolder.removeAllViews()
            val pad = Math.round(SingleNpc.LB_PAD * s.screenH / 1080f)
            lbHolder.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply { setMargins(pad, 0, pad, 0) })
            stripView = lbHolder
        } else stripView = v
        if (kind == SingleNpc.START) startView.bare = true                    // its row alone: the game shows behind it
        s.sub(SingleNpc.STRIP).put(stripView)
        stripPlace()
        Log.i("WCHOME", "one screen: the strip shows $kind")
    }

    /** the strip window's place for what it hosts now (the tool's tab, the fight for LB's picture) */
    private fun stripPlace() {
        val s = single ?: return
        val kind = stripKind ?: return
        val w = s.screenW; val h = s.screenH
        val r = when (kind) {
            SingleNpc.TOOL -> SingleNpc.toolRect(homeView.toolTab(), w, h, ChatKeyboard.fullHeight(SingleNpc.boxScale(w, h)))
            SingleNpc.ROLLS -> SingleNpc.rollsRect(w, h)
            SingleNpc.START -> SingleNpc.startRect(w, h, startView.bareNeed())
            else -> SingleNpc.lbRect(w, h, homeView.inFight())
        }
        val sub = s.sub(SingleNpc.STRIP)
        sub.place(r[0], r[1], r[2], r[3])
        sub.touchable(kind != SingleNpc.LB)                     // LB's picture: display only (the game keeps every touch)
        sub.shown(true)
    }

    /** the strip's view back where it came from (the host's content at its own place in the z-order; the tool on Home's page) */
    private fun stripBack() {
        val v = stripView ?: run { stripKind = null; return }
        val s = single
        s?.sub(SingleNpc.STRIP)?.let { it.put(null); it.shown(false) }
        val lent = if (v === lbHolder) lbView.also { lbHolder.removeView(it) } else v
        if (stripKind == SingleNpc.START) startView.bare = false              // the whole page again (its Menu, a start page)
        if (stripKind == SingleNpc.TOOL) homeView.singleToolBack()
        else stripFrom?.let { f ->
            (lent.parent as? ViewGroup)?.removeView(lent)
            f.addView(lent, stripIndex.coerceIn(0, f.childCount), stripLp ?: FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        Log.i("WCHOME", "one screen: the strip's $stripKind back")
        stripView = null; stripKind = null; stripFrom = null; stripIndex = -1; stripLp = null
    }

    /** NPC: a tap on the dim; true = handled (a quick wheel closes; an NPC window, a dialog, the class wheel keep it) */
    private fun singleNpcDim(): Boolean {
        if (single == null || !singleReady) return false
        return when (SingleNpc.dimTap(singleIn())) {
            SingleNpc.Dim.CORE -> false
            SingleNpc.Dim.KEEP -> true
            SingleNpc.Dim.CLOSE_QUICK -> {
                Log.i("WCHOME", "one screen: a tap on the dim closes the wheel")
                if (radialView.isOpen) radialView.close()
                if (tradOpen()) targetRadial.close("a tap on the dim")
                true
            }
        }
    }

    /** Home's pad-layer note while Home's page is not drawn (single screen mode): the plate over the game for the note's time; false =
     *  Home's own note (two screens, Home's glance) */
    private fun singleNote(words: String): Boolean {
        val s = single ?: return false
        if (!singleHomeHidden()) return false
        s.hint(words, PadLayerNote.SHOW_MS)
        return true
    }

    /**
     * our own activities in single screen mode (spec 8.4): null = two screens (openOnBottom's own lines). A two-screen device: on the
     * other screen (Android's launcher is the bottom screen now), the top window never hidden for it, the controller's keys left alone
     * while it is up (SingleScreen.keysPaused) and looked at again at its close hook, the plate "On the bottom screen". A one-screen
     * device: on this screen (the launcher pauses: the top window goes and comes back with its resume)
     */
    private fun singleOpenOnBottom(cls: Class<*>, tag: String, setClosed: ((() -> Unit)?) -> Unit): Boolean? {
        val s = single ?: return null
        val i = android.content.Intent(this, cls).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val other = s.otherDisplay
        if (SingleNpc.bottomRoute(true, s.otherDisplay) != SingleNpc.Bottom.OTHER || other == null) {
            setClosed(null)
            runCatching { shell.startHostActivity(i) }.onFailure { android.util.Log.w(tag, "${cls.simpleName}: ${it.message}") }
            android.util.Log.i(tag, "${cls.simpleName} on this screen (one screen: the launcher pauses meanwhile)")
            return false
        }
        SingleScreen.keysPaused = true
        setClosed { ui.post { SingleScreen.keysPaused = false; SingleScreen.keysAgain?.invoke(); setClosed(null) } }
        val ok = runCatching {
            startActivity(i, android.app.ActivityOptions.makeBasic().setLaunchDisplayId(other).toBundle())
        }.onFailure { android.util.Log.w(tag, "${cls.simpleName} on display $other: ${it.message}") }.isSuccess
        if (!ok) {
            SingleScreen.keysPaused = false
            setClosed(null)
            runCatching { shell.startHostActivity(i) }.onFailure { android.util.Log.w(tag, "${cls.simpleName}: ${it.message}") }
            return false
        }
        s.hint(SingleNpc.ON_BOTTOM, SingleNpc.ON_BOTTOM_MS)
        android.util.Log.i(tag, "${cls.simpleName} on the other screen ($other); the top window stays")
        return true
    }

    /** a pause-menu pick, once the wheel has folded: a ROOM opens as the bar opens it; View Buffs = Home's buff list */
    private fun pausePick(s: HomePauseModel.Slice) {
        when (s.kind) {
            HomePauseModel.Kind.ROOM -> s.room?.let { name -> runCatching { Room.valueOf(name) }.getOrNull() }?.let { r -> pickRoom(r) }
            HomePauseModel.Kind.HOME -> when (s.key) {
                "buffs" -> homeView.openAuras(debuff = false)
                // the corner's Edit (the user, 2026-11-24: X "puts them into the home edit mode"): Edit Home's own entry (Home first from
                // a room; a fight: Edit Home's refusal, its pencils flash)
                HomePauseModel.EDIT.key -> editHome("the pause wheel's Edit")
                // single screen mode (the user's pick "Icon on Y"): One screen / Two screens; the hub's Home glance ("Straight to the game")
                HomePauseModel.SCREENS.key -> singleSwitch(single == null, "the pause wheel")
                HomePauseModel.HOME_GLANCE.key -> singleGlance(true, "the pause wheel's hub")
                // f-trackpad-keyboard: the pause wheel's D-pad Left; on Home (from a room: Home first)
                // the pause wheel's D-pad Left / Right (the user, 2026-10-16): the Track Pad / the Keyboard, the same tool on its tab
                "trackpad", "typetool" -> { if (room != Room.HOME) show(Room.HOME); homeView.post { homeView.openTypeTool(0) } }
                "keyboard" -> { if (room != Room.HOME) show(Room.HOME); homeView.post { homeView.openTypeTool(1) } }
                // feat/wheel-game-windows: a game window opened from the wheel - Home, where B closes it again (GameWindows.closeFor)
                HomePauseModel.WINDOW_HOME.key -> if (room != Room.HOME) show(Room.HOME)
                // pk1: Polestar's Skip step / Previous step, where the player is (no room opens); pk3: a refusal (now, or the add-on's
                // answer) says why on the wheel's own line, in whatever room the wheel was opened
                PolestarSkip.KEY_SKIP, PolestarSkip.KEY_PREV -> {
                    psWheelAt = SystemClock.uptimeMillis()
                    mapView.polestarPress(prev = s.key == PolestarSkip.KEY_PREV)?.let { pauseView.note(it) }
                }
            }
            else -> {}
        }
    }

    /**
     * the Collections room's "Game window" button (the user's pick: keep it): the game's own Collections window through the pause wheel's
     * GameWindows route (Radial r31's secure cell, one tap = the player's press), then Home, where B closes it. A refusal's line back
     */
    private fun collectionsGameWindow(): String? {
        val now = SystemClock.uptimeMillis()
        return when (val o = GameWindows.open(GameWindows.COLLECTIONS, GameWindows.doc, homeView.inFight())) {
            is GameWindows.Open.Refuse -> o.line
            GameWindows.Open.Shown -> { show(Room.HOME); null }
            is GameWindows.Open.Cell -> {
                val sent = TapBridge.tap(this, questsPad, o.row, o.col) { why -> Log.i("WCHOME", "collections: game window tap refused ($why)") }
                Log.i("WCHOME", "collections: game window ${if (sent) "sent" else "NOT sent"} (${o.row} ${o.col})")
                if (!sent) GameWindows.NO_ADDON_LINE else { GameWindows.markOpened(GameWindows.COLLECTIONS, now); show(Room.HOME); null }
            }
            GameWindows.Open.Info -> GameWindows.NOT_HERE_LINE
        }
    }

    /** feat/wheel-game-windows: B on Home with a game window the wheel opened still shown: one tap on its close cell (true = done) */
    private fun gameWindowB(): Boolean {
        if (room != Room.HOME) return false
        val doc = GameWindows.doc
        val cell = GameWindows.closeFor(doc, GameWindows.opened) ?: return false
        val key = GameWindows.opened.lastOrNull { doc?.close?.get(it) == cell.col }
        val sent = TapBridge.tap(this, questsPad, cell.row, cell.col) { why -> Log.i("WCHOME", "game window: close tap refused ($why)") }
        Log.i("WCHOME", "game window: B closes ${key ?: "?"} (${cell.row} ${cell.col}) ${if (sent) "sent" else "NOT sent"}")
        if (key != null) GameWindows.markClosed(key)
        return sent
    }

    /** the Home disc shows B in every room (HomeDisc: no blue flash on a room-to-room switch); on Home it follows Home's own state */
    private fun discShowsB(): Boolean = HomeDisc.showsB(room != Room.HOME, homeView.bGoesHome())
    /** the bar disc's red B look follows [discShowsB]; each CHANGE is logged with its cause (test26: tracking reads the event order) */
    private fun discB(why: String) {
        val v = discShowsB()
        if (v != strip.bGoesHome) Log.i("WCLOG", "home disc: B look ${if (v) "ON" else "off"} ($why)")
        strip.bGoesHome = v
    }

    /**
     * A GUEST NEVER KEEPS THE CONTROLLER FOR A ROOM THAT IS NOT ON SCREEN (2026-09-30 20:11: a release tap that never reached the game
     * left the hidden Map room holding it, and the user's B did nothing). A press or a "hold ok" for such a guest sends its free again:
     * a release with no game action (tracking's yes), at most once every 2 s per guest, logged.
     */
    private val refreeAt = HashMap<String, Long>()
    /**
     * THE CHAT ROOM'S HOLD, CONFIRMED (b50, 2026-10-06 09:26:46: opened from the D-pad, its hold never reached the game - Spells' read of
     * the log shows no "chat" hold at all - so nobody held the controller and the router kept the D-pad: up / down did Home's commands).
     * The hold goes out, and the capture's "chat" guestack confirms it; no answer = sent again every [HoldAsk.EVERY_MS], [HoldAsk.MAX]
     * asks at most (b112). A hold the capture already has is taken "again" (harmless). Leaving the room ends the checks ([chatHoldTry]).
     */
    private fun chatHold(attempt: Int) {
        if (room != Room.CHAT) return
        // b112 (Chat's pick (a)): Map's HoldAsk, asked again every 0.7 s while unanswered, 4 asks at most (was 2 s, twice);
        // any answer (the hold's ack either way, the first press) stops it, and leaving the room ends it
        if (attempt == 0) chatAsk.shown()
        if (!chatAsk.due()) return
        val sent = guestTap(GuestPad.cells(questsPad, "chat", hold = true))
        chatBSaid = null                                             // a new hold: B's place said again once
        Log.i("WCHOME", "chat room: hold${if (attempt > 0) " again ($attempt)" else ""} ${if (sent) "sent" else "NOT sent (no pad, or the game is not live)"}")
        val mine = ++chatHoldTry
        if (chatAsk.asked(sent)) ui.postDelayed({ if (mine == chatHoldTry && room == Room.CHAT) chatHold(attempt + 1) }, HoldAsk.EVERY_MS)
    }
    private val chatAsk = HoldAsk()
    private var chatHoldTry = 0

    // ---------------------------------------------------------------- HOLD TO TALK (the DS toolbar's Chat held: HoldTalk)
    // The user, 2026-11-16: "Add an option to the text chat ds toolbar option for a quick chat option for holding that button for quick
    // voice to text to last used text channel (usage and chat indicated by a mic symbol on the toolbar and the color of the chat is the
    // mic". Off by default (Settings > Bottom screen > Home, per character). A tap keeps today's Chat room; a hold records (offline
    // Whisper), the release works the words out; they go to the last used chat through ChatView's own send path, on the player's press.
    private val holdTalk = HoldTalk()
    /** the pop-up's chat tabs (the user, 2026-11-17: "pop up tabs to press L or R to change what chat that its for"; TalkTabs) */
    private val talkTabs = TalkTabs()
    /** the pop-up is up: from the hold's start until the words went or were dropped */
    private fun talkPanelUp(): Boolean = holdTalk.st == HoldTalk.St.HELD || holdTalk.st == HoldTalk.St.WORKING ||
        holdTalk.st == HoldTalk.St.LINE || holdTalk.st == HoldTalk.St.SENDING
    private val talkEngine by lazy { WhisperEngine(this, held = true) }
    private var talkLevel = 0f
    /** the hold's microphone could not listen (no model / the microphone off): the slot's microphone shows dimmed with the note */
    private var talkNoVoice = false
    private var talkSendTry = 0
    /** ptt-speed: the waiting line's words are typed into the add-on's buffer already (ChatView.talkPrefill; nothing sent) */
    private var talkPrefilled = false
    /** ptt-speed timing (uptime ms; 0 = not yet): the release, the words back, the send asked (A, or the release), for ONE DiagLog line
     *  when the send's answer comes (the timing only, never the words) */
    private var talkReleasedAt = 0L
    private var talkWordsAt = 0L
    private var talkSendAt = 0L
    private val talkTick = object : Runnable {
        override fun run() {
            ui.removeCallbacks(this)
            // the reader stopped mid-press: Left's release would never come
            if (!DirectPad.healthy && (holdTalk.st == HoldTalk.St.PENDING || holdTalk.st == HoldTalk.St.HELD)) { talkReset("reader down"); return }
            talkAct(holdTalk.tick(SystemClock.uptimeMillis()), "tick")
            // the chat guest came after the line showed: the words go into the buffer now
            if (holdTalk.st == HoldTalk.St.LINE && !talkPrefilled) talkPrefill()
            if (holdTalk.st != HoldTalk.St.IDLE) ui.postDelayed(this, TALK_TICK_MS)
        }
    }
    private val TALK_TICK_MS = 100L

    /** hold to talk is on for this character and D-pad Left is the toolbar's Chat right now (the router's rule) */
    private fun talkOn(): Boolean = HomeSettings.holdTalk(GameUi.character) && talkKey() != null
    /** movable Home: the bare D-pad key that is the toolbar's Chat now (Left, or Right after a swap; HoldTalk.chatKey) */
    private fun talkKey(): String? =
        HoldTalk.chatKey(lastPadMap, lastDpad?.want == true && castView.roomBarOn, lastDpad?.dirs, homeView.dpadFight())

    /** the toolbar's Chat key down on the app's own reader: a hold may start (the gate is the early bar's, b98 / p35) */
    private fun talkDown(key: String = HoldTalk.LEFT_KEY): Boolean {
        if (!talkOn() || room != Room.HOME || capHolder.isNotEmpty() || DirectPad.sideHeld()) return false
        if (talkCovered()) return false
        if (!holdTalk.down(SystemClock.uptimeMillis(), HomeSettings.talkSendNow(GameUi.character), key = key)) return false
        talkNoVoice = false
        ui.postDelayed(talkTick, HoldTalk.HOLD_MS)
        talkDraw()
        return true
    }

    /** something on Home owns the controller or the screen: no hold starts (the toolbar's Left and push to talk alike) */
    private fun talkCovered(): Boolean =
        interactView.visibility == View.VISIBLE || dialogView.covers() || spellsOverlay.visibility == View.VISIBLE ||
            startView.visibility == View.VISIBLE || homeView.partyHoldsDpad() || barSelect.open ||
            (::radialView.isInitialized && radialView.isOpen) || (::pauseView.isInitialized && pauseView.isOpen) || tradOpen()

    /**
     * hub58 / PadMap m170 PUSH TO TALK (HOLD) ON ANY BUTTON (the user's pick, 2026-11-17; [HoldTalk.ptt]): the router ran the command on
     * the press (the fight switch's In-combat rules are the router's, as for every command) and the Hub held the chat guest in that click,
     * so the game hears none of the hold's presses. The button is the one the app's own reader saw go down last ([HoldTalk.pttSource]);
     * the hold counts from ITS press. Not tied to the toolbar's switch (binding it is the opt-in); "On release" is the same setting. Up
     * already (a tap), off Home, or something holding Home: nothing, and the chat guest goes back.
     */
    private fun talkCommand() {
        val now = SystemClock.uptimeMillis()
        val src = if (DirectPad.healthy) HoldTalk.pttSource(DirectPad.heldSince(), now) else null
        val why = when {
            src == null -> if (DirectPad.healthy) "a tap" else "the reader is down"
            room != Room.HOME -> "not on Home"
            capHolder.isNotEmpty() && capHolder != "pad:chat" -> "$capHolder holds the controller"
            talkCovered() -> "Home is covered"
            else -> null
        }
        if (why != null || src == null) { Log.i("WCHOME", "push to talk: nothing ($why)"); talkFree(); return }
        if (!holdTalk.down(src.second, HomeSettings.talkSendNow(GameUi.character), src.first, isPtt = true)) {
            Log.i("WCHOME", "push to talk: a hold already runs (${holdTalk.st})"); return
        }
        Log.i("WCHOME", "push to talk: ${src.first} held, ${now - src.second} ms after its press")
        // ptt-speed: the bound button is a hold's (a tap does nothing), so the model starts loading now, under the hold's first 350 ms
        talkEngine.preload()
        talkNoVoice = false
        ui.removeCallbacks(talkTick)
        ui.postDelayed(talkTick, (src.second + HoldTalk.HOLD_MS - now).coerceAtLeast(0L))
        talkDraw()
    }

    private fun talkUp() { talkAct(holdTalk.up(SystemClock.uptimeMillis()), "release") }

    /** what an answer of the hold's says to do */
    private fun talkAct(o: HoldTalk.Out, why: String) {
        when (o) {
            HoldTalk.Out.NONE -> {}
            HoldTalk.Out.OPEN_CHAT -> {
                // D1: the router's word came while Left was down; the room waited for the release (how long, in the log)
                Log.i("WCHOME", "hold to talk: a tap ($why): the Chat room, ${SystemClock.uptimeMillis() - holdTalk.downAt} ms after the press")
                if (room == Room.HOME) show(Room.CHAT)
            }
            HoldTalk.Out.LISTEN -> talkListen()
            HoldTalk.Out.STOP -> {
                Log.i("WCHOME", "hold to talk: released, working the words out")
                talkReleasedAt = SystemClock.uptimeMillis(); talkWordsAt = 0L; talkSendAt = 0L
                talkEngine.stop()
            }
            HoldTalk.Out.CANCEL -> { Log.i("WCHOME", "hold to talk: given up ($why)"); talkEngine.cancel(); talkFree() }
            HoldTalk.Out.SHOW -> {
                Log.i("WCHOME", "hold to talk: the words shown, A sends")
                talkWordsAt = SystemClock.uptimeMillis()
                talkPrefilled = false
                talkPrefill()
            }
            HoldTalk.Out.SEND -> {
                val now = SystemClock.uptimeMillis()
                if (talkWordsAt == 0L) talkWordsAt = now               // "Send straight away": the words and the send are one moment
                talkSendAt = now
                talkSendTry = 0; talkSend()
            }
            HoldTalk.Out.DROP -> { Log.i("WCHOME", "hold to talk: the line went ($why), nothing sent"); talkFree() }
            HoldTalk.Out.GIVE_UP -> { Log.i("WCHOME", "hold to talk: given up while it was going out ($why)"); chatView.talkGiveUp(); talkFree() }
            HoldTalk.Out.NOTE -> {
                Log.i("WCHOME", "hold to talk: ${if (holdTalk.noteSent) "sent" else "note: ${holdTalk.note}"}")
                if (talkSendAt != 0L) talkTiming(holdTalk.noteSent)
                talkFree()
            }
            // LB / RB, D-pad Up / Down: the pop-up's previous / next chat, round past the ends (the user, 2026-11-17: "Wrap around")
            HoldTalk.Out.TAB_L, HoldTalk.Out.TAB_R -> if (talkTabs.step(if (o == HoldTalk.Out.TAB_L) -1 else 1)) {
                Log.i("WCHOME", "hold to talk: chat ${talkTabs.now()?.key}")
                // a pre-filled line follows its tab (the type, a whisper's person: only what differs is tapped)
                if (holdTalk.st == HoldTalk.St.LINE && talkPrefilled) talkPrefill()
            }
            // push to talk's tap (hub58): nothing happens; the chat guest the Hub held in the click goes back
            HoldTalk.Out.FREE -> { Log.i("WCHOME", "push to talk: a tap ($why), nothing"); talkFree() }
        }
        // the line's fade and its time-outs run on the tick (PENDING's own check was posted at the press)
        if (holdTalk.st != HoldTalk.St.IDLE && holdTalk.st != HoldTalk.St.PENDING) { ui.removeCallbacks(talkTick); ui.postDelayed(talkTick, TALK_TICK_MS) }
        talkDraw()
        // the LB party picture never stands over the pop-up (LB is its tab key while the hold has the pad)
        if (::lbView.isInitialized && ::pauseView.isInitialized) lbEval()
    }

    /** memory work #56 (D4): the words wait for the voice model's load (it was let go at a loading screen or the world's entry) */
    private var talkLoading = false
    /** the line while the words are worked out: "…", or "Loading voice…" while the model loads again */
    private fun talkWait(): String = if (talkLoading) Tr.t("Loading voice") + "…" else "…"

    /** the hold passed HOLD_MS: the microphone listens (offline Whisper only: a hold must answer at once, never a sheet) */
    private fun talkListen() {
        val now = SystemClock.uptimeMillis()
        // the pop-up's tabs: the chats usable now, on the last used one
        talkTabs.seed(chatView.talkTabs(), chatView.talkStart())
        // the Hub held the chat guest in the router's click (hub7); asked again here if it is not ours yet
        if (capHolder != "pad:chat") guestTap(GuestPad.cells(questsPad, "chat", hold = true))
        if (Voice.whisperModel(Tr.lang(), WhisperEngine.on(), Settings.voiceLanguage) == null) { talkNoVoice = true; talkAct(holdTalk.noVoice(now, HoldTalk.NO_VOICE), "no voice model"); return }
        if (!VoiceMic.granted(this)) { talkNoVoice = true; talkAct(holdTalk.noVoice(now, HoldTalk.MIC_OFF), "no microphone"); return }
        talkLevel = 0f
        talkLoading = false
        Log.i("WCHOME", "hold to talk: listening (${talkTabs.now()?.key})")
        val started = talkEngine.start(false, Tr.lang(), chatView.voiceNames(), object : VoiceEngine.Sink {
            override fun rms(db: Float) { talkLevel = HoldTalk.level(db); if (holdTalk.listening) talkDraw() }
            override fun partial(text: String) {}
            override fun final(text: String) = talkAct(holdTalk.heard(SystemClock.uptimeMillis(), text), "words")
            override fun error(code: Int) = talkAct(holdTalk.failed(SystemClock.uptimeMillis(), HoldTalk.problem(code)), "voice error $code")
            // memory work #56 (D4): the model was let go at a loading screen or the world's entry; the words wait for its load
            override fun loading() { talkLoading = true; talkDraw() }
        })
        if (!started) { talkNoVoice = true; talkAct(holdTalk.noVoice(now, HoldTalk.NO_VOICE), "no voice model") }
    }

    /**
     * the words to the last used chat (the release with "Send straight away", or A on the line): ChatView's send path, the add-on's
     * rules. Chat.lua takes the chat's taps only while "pad:chat" holds: a hold not confirmed yet is waited for (asked again) a moment
     */
    private fun talkSend() {
        if (holdTalk.st != HoldTalk.St.SENDING) return
        if (capHolder != "pad:chat" && talkSendTry < TALK_SEND_TRIES) {
            if (talkSendTry == 0) guestTap(GuestPad.cells(questsPad, "chat", hold = true))
            talkSendTry++
            ui.postDelayed({ talkSend() }, 150L)
            return
        }
        chatView.talkSend(holdTalk.words, talkTabs.now()?.let { it.key to it.whisper }) { ok, why ->
            talkAct(holdTalk.sent(SystemClock.uptimeMillis(), ok, if (ok) "" else Tr.t("Not sent: ") + Tr.t(why)), if (ok) "sent" else "refused ($why)")
        }
        talkDraw()
    }
    private val TALK_SEND_TRIES = 10

    /**
     * ptt-speed (the user, 2026-11-18: "I see the message on screen and push A and there's a solid 5-6 seconds before it shows up in
     * chat"): the waiting line's words go into the add-on's buffer while the player reads them, one tap a letter as before, so A has
     * only the check and the ONE send tap left. Nothing is sent before A (the add-on sends only on its Send cell, which only A's
     * [talkSend] taps); "On release" off still needs A. Only while the chat guest is ours (Chat.lua takes the letters only then);
     * else the tick tries again.
     */
    private fun talkPrefill() {
        if (holdTalk.st != HoldTalk.St.LINE || capHolder != "pad:chat") return
        talkPrefilled = chatView.talkPrefill(holdTalk.words, talkTabs.now()?.let { it.key to it.whisper })
    }

    /** ONE DiagLog line per hold-to-talk send: where the time went (ms; never the words) */
    private fun talkTiming(ok: Boolean) {
        val now = SystemClock.uptimeMillis()
        fun gap(a: Long, b: Long) = if (a == 0L || b == 0L) -1L else b - a
        DiagLog.event("voice", "ptt timing ${if (ok) "sent" else "refused"} mode=${if (holdTalk.sendNow) "release" else "line"} " +
            "chars=${holdTalk.words.length} prefilled=$talkPrefilled release_to_words=${gap(talkReleasedAt, talkWordsAt)} " +
            "words_to_send=${gap(talkWordsAt, talkSendAt)} send_to_sent=${gap(talkSendAt, now)} guest_waits=$talkSendTry " +
            "${chatView.talkTimes()} total=${gap(talkReleasedAt, now)}")
        talkReleasedAt = 0L; talkWordsAt = 0L; talkSendAt = 0L
    }

    /** the hold is over: the chat guest goes back (the Chat room keeps its own when it is on screen) */
    private fun talkFree() {
        // a pre-filled line that was not sent: the composer's own draft and type back in the add-on's buffer
        if (talkPrefilled) { talkPrefilled = false; chatView.talkUnfill() }
        if (room == Room.CHAT) return
        guestTap(GuestPad.cells(questsPad, "chat", hold = false))
    }

    /** the room changes, the game goes: the hold ends, nothing sent. [toChat]: the Chat room opened to see whether the line went - it holds the same
     *  guest again right behind the free, so a line that is going out goes on (the chat's own send: no other can start meanwhile) */
    private fun talkReset(why: String, toChat: Boolean = false) {
        val o = holdTalk.reset()
        if (o == HoldTalk.Out.CANCEL) {
            talkEngine.cancel(); if (!toChat) chatView.talkGiveUp()
            Log.i("WCHOME", "hold to talk: ended ($why)"); talkFree()
        }
        talkDraw()
    }

    /** the toolbar's microphone and the line, as the hold's state says */
    private fun talkDraw() {
        if (!::castView.isInitialized || !::chatView.isInitialized) return
        val st = holdTalk.st
        val up = talkPanelUp() && talkTabs.now() != null
        // while the pop-up is up the chosen tab's chat colours the microphones and heads the words; else the last used chat
        val (_, prefix, colour) = talkTabs.now()?.takeIf { up }?.let { chatView.talkChannel(it.key, it.whisper) } ?: chatView.talkChannel()
        // push to talk (hub58) is another button's: the toolbar's Chat keeps its ready microphone (or none) meanwhile
        val toolbarHold = st != HoldTalk.St.IDLE && !holdTalk.ptt
        castView.talk = if (!talkOn() && !toolbarHold) null else CastView.TalkFace(when {
            !toolbarHold -> CastView.TalkFace.Mode.READY
            st == HoldTalk.St.HELD -> CastView.TalkFace.Mode.LISTEN
            st == HoldTalk.St.WORKING -> CastView.TalkFace.Mode.WORK
            st == HoldTalk.St.NOTE && talkNoVoice -> CastView.TalkFace.Mode.NO_VOICE
            else -> CastView.TalkFace.Mode.READY
        }, colour, talkLevel)
        val now = SystemClock.uptimeMillis()
        fun fade(total: Long): Int { val left = total - (now - holdTalk.shownAt); return if (left >= 500L) 255 else (255 * left / 500L).toInt().coerceIn(0, 255) }
        castView.talkPanel = if (!up) null else CastView.TalkPanel(talkTabs.tabs, talkTabs.sel,
            CastView.TalkFace(if (st == HoldTalk.St.HELD) CastView.TalkFace.Mode.LISTEN else CastView.TalkFace.Mode.WORK, colour, talkLevel),
            prefix, when (st) { HoldTalk.St.HELD -> ""; HoldTalk.St.WORKING -> talkWait(); else -> holdTalk.words },
            ask = st == HoldTalk.St.LINE, stop = holdTalk.canGiveUp(now), alpha = if (st == HoldTalk.St.LINE) fade(HoldTalk.LINE_MS) else 255)
        if (!up && st != HoldTalk.St.NOTE) talkTabs.clear()
        castView.talkLine = if (up) null else when (st) {
            HoldTalk.St.HELD, HoldTalk.St.WORKING -> CastView.TalkLine(prefix, colour, if (st == HoldTalk.St.WORKING) talkWait() else "")
            HoldTalk.St.LINE -> CastView.TalkLine(prefix, colour, holdTalk.words, ask = true, alpha = fade(HoldTalk.LINE_MS))
            HoldTalk.St.SENDING -> CastView.TalkLine(prefix, colour, holdTalk.words)
            HoldTalk.St.NOTE -> if (holdTalk.noteSent) CastView.TalkLine(prefix, colour, holdTalk.note, alpha = fade(HoldTalk.NOTE_MS))
                else CastView.TalkLine("", colour, holdTalk.note, note = true, alpha = fade(HoldTalk.NOTE_MS))
            else -> null
        }
    }
    /** the login screen's sign-in prompts and their keyboard (off since 2026-11-05, the user's ruling) */
    private val SIGN_IN_PROMPTS = false
    /** pad15: the one reload for add-ons switched back on (this app run) */
    private var addonsReloaded = false
    /** #358 review: the add-on kernel's self-test line last written (a replayed log's copy is not written again) */
    private var kernelLineLast: String? = null
    /** the chat guest's B place last sent (null = not since its hold): repeats are not clicked again */
    private var chatBSaid: Boolean? = null

    /** the shared capture's holder as last known (the interact document's `holder`, or a guest's own hold / free answer) */
    /** b-class-free-gap: the class wheel's free is checked [CLASS_FREE_CHECK_MS] later and sent again (up to [CLASS_FREE_TRIES]) while the
     *  capture still names "pad:class" and no class wheel holds: a lost click left the right stick caught until the next open + close.
     *  A spare free is harmless (Quests' freeGuest answers ok when nothing is held) */
    private var classFreeTry = 0
    private fun classFreeCheck(mine: Int, n: Int) {
        if (mine != classFreeTry || castView.classHolding() || capHolder != "pad:class") return
        val sent = guestTap(GuestPad.cells(questsPad, "class", false))
        Log.i("WCLOG", "class radial: free once more ($n, the capture still names pad:class) ${if (sent) "sent" else "not sent"}")
        if (n < CLASS_FREE_TRIES) ui.postDelayed({ classFreeCheck(mine, n + 1) }, CLASS_FREE_CHECK_MS)
    }
    private val CLASS_FREE_CHECK_MS = 700L
    private val CLASS_FREE_TRIES = 3
    /** #306: the game's own wheel outlived our class wheel's let-go (ActionBar gws2): its shut cell tapped once more ([GameWheelAgain]) */
    private var gameWheelAgainAt: Long? = null
    private fun gameWheelAgain(msg: JSONObject) {
        val now = SystemClock.elapsedRealtime()
        val docCol = if (msg.has("col")) msg.optInt("col", -1) else null
        val (col, why) = GameWheelAgain.decide(docCol, castView.classHolding(), now, gameWheelAgainAt)
        var sent = false
        if (col != null) {
            gameWheelAgainAt = now
            sent = TapBridge.tap(this, questsPad, "classr", col) { w -> Log.i("WCLOG", "class radial: game wheel shut again refused ($w)") }
        }
        Log.i("WCLOG", "class radial: the game's ${GameWheelAgain.name(msg.optInt("w"))} still up after the let-go " +
            "(${msg.optString("v")}${if (msg.optBoolean("fight")) ", fight" else ""}): drawn again, shut again " +
            if (sent) "sent" else "not sent (${if (col != null) "tap refused" else why})")
    }
    private var capHolder = ""
    /** b97: when the interact doc's holder last changed (uptime ms): Professions' book tap waits for the hand-over to settle */
    private var capHolderAt = 0L
    private var directN = 0

    /**
     * DIRECTPAD FOR THE GENERIC GUESTS (the latency study, the user's "All of it"; Quests' spec): while a guest's room is shown and the
     * capture holds "pad:<id>", its presses come from the app's reader (~20 ms) in the capture's own names; the relayed copy is dropped.
     * Quests takes them through its own onDirect (with its repeat); the other rooms get the SAME document their onPad already reads
     * (a unique negative n), so nothing changes for them but the speed.
     */
    private fun directPads() {
        fun synth(id: String, handle: (org.json.JSONObject) -> Unit): (String, Boolean, Boolean) -> Unit = { k, down, _ ->
            if (down) handle(org.json.JSONObject().put("type", "guestpad").put("id", id).put("k", k).put("n", --directN))
        }
        // combat_nav Step 3: in a fight's room mode the shown surface is live too (the in-place swap / the stray ENTER's "app" holder)
        fun live(id: String): () -> Boolean = { PadOwnerSync.directLive(guestShown(id), capHolder == "pad:$id", padOwner.roomMode()) }
        // THE SINGLE LAYOUT EDITOR (SingleEdit): FIRST while it is open - every button of the controller, the D-pad and the triggers
        // repeating; DirectPad hands a key to the first live registration, so nothing else of ours acts on them meanwhile
        ends.add(DirectPad.register(DirectPad.Reg(SingleEdit.SUB, SingleEdit.KEYS, repeat = SingleEdit.REPEAT, active = { singleEdit?.open == true }) { k, down, _ ->
            if (down) singleEdit?.key(k) }))
        val lr = setOf(DirectPadKeys.LB, DirectPadKeys.RB)
        // HOLD TO TALK (HoldTalk): FIRST, while a hold lasts (Left's release, A / B on its line); the chat guest the Hub held in the
        // router's click keeps the game from every press meanwhile, and the Chat room's own registration (same keys) never gets them
        // push to talk (hub58): the held button may be any of them, the sticks too; its release ends the hold, as Left's does
        ends.add(DirectPad.register(DirectPad.Reg("talk", DirectPadKeys.EIGHT + lr + setOf(DirectPadKeys.LT, DirectPadKeys.RT, "PADBACK", "PADFORWARD",
            "PADLSTICK", "PADRSTICK"), wantsRelease = true, active = { holdTalk.takesPad }) { k, down, _ ->
            when {
                k == holdTalk.src && !down -> talkUp()
                !down -> {}
                // still deciding tap or hold: every other press is what it was (Home's B, Start ...)
                holdTalk.st == HoldTalk.St.PENDING -> padUnclaimed(k, true)
                else -> talkAct(holdTalk.key(SystemClock.uptimeMillis(), k), "press $k")
            }
        }))
        // pg1: + LB / RB (the Polestar tab's switch, from anywhere in the room; the direct route only)
        ends.add(DirectPad.register(DirectPad.Reg("quests", DirectPadKeys.EIGHT + lr, repeat = setOf("PADDUP", "PADDDOWN"), active = live("quests")) { k, down, rp ->
            if (down) questsView.onDirect(k, rp) }))
        ends.add(DirectPad.register(DirectPad.Reg("settings", DirectPadKeys.EIGHT + lr, active = live("settings"), onKey = synth("settings") { settings.pad.onPad(it) })))
        // issue 606's feature: the chat's direct presses say they come with their release ("rel"), and A's release reaches the keyboard
        // (a held letter's accent picker); the add-on's relayed presses have no release, and type at once as before
        val chatSynth = synth("chat") { chatView.onPad(it.put("rel", true)) }
        ends.add(DirectPad.register(DirectPad.Reg("chat", DirectPadKeys.EIGHT + lr + setOf(DirectPadKeys.LT, DirectPadKeys.RT, "PADBACK"), wantsRelease = true,
            active = live("chat"), onKey = { k, down, rp -> if (down) chatSynth(k, true, rp) else chatView.onPadUp(k) })))
        // the Map room: + L3 (the game's map pin) and Start (Show:), the user's context controls (Map.lua mr3 holds them too)
        ends.add(DirectPad.register(DirectPad.Reg("map", DirectPadKeys.EIGHT + lr + setOf("PADLSTICK", "PADBACK"),
            active = { live("map")() || (guestShown("map") && capHolder == "map") }, onKey = synth("map") { worldMapRoom.onPad(it) })))
        // b98: the bar opened early on the app's own D-pad Down (the game's hub took its hold in that click) is live at once
        ends.add(DirectPad.register(DirectPad.Reg("bar", DirectPadKeys.EIGHT + lr + setOf(DirectPadKeys.LT, DirectPadKeys.RT, "PADBACK"),
            active = { live("bar")() || (barSelect.open && barSelect.early) }, onKey = synth("bar") { barSelect.onPad(it) })))
        // b98: D-pad Down that no room takes, on Home with nobody holding: the bar comes up at once (the game's command confirms it)
        DirectPad.unclaimed = { k, down -> padUnclaimed(k, down) }
        ends.own(DirectPad::unclaimed, null)
        // 1518: edit mode's B on this feed is read press AND release (held = Discard, HomeView.editB); every other key as before
        val homeKey = synth("home") { if (setupPad) setupView.padKey(it.optString("k")) else homeView.auraPad(it) }
        ends.add(DirectPad.register(DirectPad.Reg("home", DirectPadKeys.EIGHT + lr + setOf("PADBACK"), wantsRelease = true, active = live("home")) { k, down, rep ->
            if (k == "PAD2" && !setupPad && room == Room.HOME && homeView.editing) homeView.editB(down) else homeKey(k, down, rep)
        }))
        // the Track Pad & Keyboard: LB / RB the tabs, ZL / ZR the clicks (the user, 2026-10-16)
        ends.add(DirectPad.register(DirectPad.Reg("tool", DirectPadKeys.EIGHT + lr + setOf(DirectPadKeys.LT, DirectPadKeys.RT), active = live("tool"),
            onKey = synth("tool") { homeView.toolPad(it) })))
        // THE ROOMS' TABS ON TOP (the user, 2026-11-25: "On all of the rooms that have the tabs on the right side we need to move the test
        // to the top and make them so that L and R shift the tabs left and right"): in Character, Group Finder, Professions and Social
        // L / R come from the app's own reader and step the room's tab row (RoomTabRow); the same in the rooms whose tabs were on top
        // already with no L / R (the Spellbook's book, Talents, the Macros grid: RoomTabsPad.idOf). While this is live the launcher holds both
        // bumpers back from the game (SetupBridge.roomShoulderPress -> PopupHold.holdsKey): LB is the game's emulated Ctrl and RB its
        // target / bar paging, so a bumper meant for the room never also targets or pages in the game. Each press is decided ONCE, there
        // (RoomTabsPad.decide): the reader acts on it only when it was held for the room (RoomTabsPad.take); a press the game got reaches
        // the room only as its relayed copy (Group Finder's / Social's / Professions' capture extras: gfpad / socialpad / profpad), as before
        ends.add(DirectPad.register(DirectPad.Reg(RoomTabsPad.ID, lr,
            active = { roomTabsLive() || RoomTabsPad.heldWaiting(SystemClock.uptimeMillis()) }) { k, down, _ ->
            if (down && RoomTabsPad.take(k, roomTabsLive(), SystemClock.uptimeMillis())) roomTabsShoulder(k == DirectPadKeys.RB)
        }))
        // feat/dj-pad (the user, 2026-12-08: "What about dungeon journal?", their pick "Make its own window pad-friendly"): while the
        // DungeonJournal add-on's window holds the controller (the capture's guest "dj", Radial r34), LB / LT - the game's emulated Ctrl /
        // Shift, which no frame of the add-on ever hears - go to it from the app's reader as one tap on the pause row's cell 14 / 15 (its
        // tab step / its scroll up); every other key reaches the add-on's grab frame directly, as for every holder
        ends.add(DirectPad.register(DirectPad.Reg(GameWindows.DJ_HOLDER, setOf(DirectPadKeys.LB, DirectPadKeys.LT),
            active = { capHolder == GameWindows.DJ_HOLDER && !(::pauseView.isInitialized && pauseView.isOpen) }) { k, down, _ ->
            val col = GameWindows.djShoulderCol(capHolder, k)
            if (down && col >= 0) {
                val sent = TapBridge.tap(this, questsPad, HomePauseModel.ROW, col) { w -> Log.i("WCHOME", "dungeon journal: $k tap refused ($w)") }
                Log.i("WCHOME", "dungeon journal: $k -> pause $col ${if (sent) "sent" else "NOT sent"}")
            }
        }))
        // the launcher's key callback asks (main thread); the host only weakly (a static never keeps it: Weakly.kt)
        val me = java.lang.ref.WeakReference(this)
        SetupBridge.roomShoulders = { me.get()?.let { h -> !h.shell.hostGone() && DirectPad.healthy && h.roomTabsLive() } == true }
        SetupBridge.roomKeys = { e -> me.get()?.let { h -> !h.shell.hostGone() && h.chatRoomKey(e) } == true }
    }

    /** issue 766: a connected keyboard's key: the Chat room's while it shows with nothing of ours over it, else the game's */
    private fun chatRoomKey(e: KeyEvent): Boolean {
        if (!::chatView.isInitialized) return false
        val open = room == Room.CHAT && chatView.isShown &&
            !(::interactView.isInitialized && interactView.visibility == View.VISIBLE) &&
            !(::dialogView.isInitialized && dialogView.covers()) && !(::pauseView.isInitialized && pauseView.isOpen) &&
            !(::radialView.isInitialized && radialView.isOpen)
        return chatView.hardKey(e, open)
    }

    /** the guest id of the room whose tab row L / R step now, or null ([RoomTabsPad.idOf]: the room shown) */
    private fun roomTabsGuest(): String? = RoomTabsPad.idOf(room.name)

    /**
     * L / R are the shown room's now: one of the tabbed rooms shows and holds the controller (its capture's holder, or a fight's
     * room mode: [PadOwnerSync.directLive], DirectPad's own rule for the generic guests), with nothing of ours over it that reads the pad
     * itself (an NPC window, a dialog, a wheel, the pause or target radial, the Bind box, the bar cursor)
     */
    private fun roomTabsLive(): Boolean {
        val id = roomTabsGuest() ?: return false
        if (!::interactView.isInitialized || !::radialView.isInitialized || !::spellsOverlay.isInitialized || !::barSelect.isInitialized) return false
        return RoomTabsPad.live(
            shown = true, holder = capHolder == id, roomMode = padOwner.roomMode(),
            covered = (::interactView.isInitialized && interactView.visibility == View.VISIBLE) ||
                (::dialogView.isInitialized && dialogView.covers()) || radialView.isOpen ||
                (::pauseView.isInitialized && pauseView.isOpen) || tradOpen() || spellsOverlay.visibility == View.VISIBLE || barSelect.open,
            free = when (room) {
                Room.SPELLBOOK -> spellbookView.shouldersFree()
                Room.TALENTS -> talentsView.held && talentsView.shouldersFree()
                Room.LEGACY -> legacyView.held && legacyView.shouldersFree()
                Room.MACROS -> macrosView.shouldersFree()
                else -> true
            })
    }

    /** a relayed LB / RB (a room capture's extra: the game got that press) that the reader already acted on without the key path's
     *  decision (RoomTabsPad.relayDropped: the same press, later); never a "lost" */
    private fun relayedShoulderDropped(msg: JSONObject): Boolean =
        !msg.has("lost") && msg.optString("k").let { (it == DirectPadKeys.LB || it == DirectPadKeys.RB) && RoomTabsPad.relayDropped(it, SystemClock.uptimeMillis()) }

    /** L / R ([right]) to the shown tabbed room's own step (each room keeps its own gates: a menu open, its keyboard ...) */
    private fun roomTabsShoulder(right: Boolean) {
        when (room) {
            Room.CHARACTER -> characterView.shoulder(right)
            Room.GROUPFINDER -> groupFinderView.shoulder(right)
            Room.PROFESSIONS -> professionsView.shoulder(right)
            Room.SOCIAL -> socialView.shoulder(right)
            Room.SPELLBOOK -> spellbookView.shoulder(right)
            Room.TALENTS -> talentsView.shoulder(right)
            Room.LEGACY -> legacyView.shoulder(right)
            Room.MACROS -> macrosView.shoulder(right)
            Room.COLLECTIONS -> collectionsView.shoulder(right)
            else -> {}
        }
    }

    /** b98: a press NO registered room takes (DirectPad.unclaimed); the hold to talk's pending press passes its other keys here too */
    private fun padUnclaimed(k: String, down: Boolean) {
        // hold to talk: D-pad Left on Home where it is the toolbar's Chat (a hold's note keeps the release too)
        if (down && (k == HoldTalk.LEFT_KEY || k == HoldTalk.RIGHT_KEY) && k == talkKey()) talkDown(k)
        if (!down && k == holdTalk.src) talkUp()                            // Left's, or push to talk's own button (hub58)
        // Bags' press feedback (the user: "all other context buttons should have similar feedback"): A / B / X / Y push in the
        // drawn button at once; display only (Bags ignores other keys, and keys while it does not hold the controller)
        if (room == Room.BAGS) bagsView.onPadKey(k, down)
        if (::interactView.isInitialized) interactView.onPadKey(k, down)     // 1.0.8: its keyboard, only while it is up
        if (room == Room.MACROS) macrosView.onPadKey(k, down)               // the Macros room's keyboard, only while it is up
        if (room == Room.PROFESSIONS) professionsView.onPadKey(k, down)     // voice (11-16): the search's keyboard, only while it is up
        if (room == Room.COLLECTIONS) collectionsView.onPadKey(k, down)     // the Collections search's keyboard, only while it is up
        if (k == "PADFORWARD" && down) startPressed()
        if (k == "PAD2" && down) bPressed()
        if (down && (k == DirectPadKeys.LT || k == DirectPadKeys.RT)) menuTrigger(k == DirectPadKeys.RT)
        // p35 (the user 2026-11-10: "When pressing down on the Dpad without the DS toolbar enabled the home button is lighting up for
        // a half second"): only while the bare Down IS the Home bar - the toolbar on, or the Home Bar command put on it
        if (down && k == "PADDDOWN" && room == Room.HOME && capHolder.isEmpty() && !DirectPad.sideHeld() && downIsHomeBar()
            && interactView.visibility != View.VISIBLE && !dialogView.covers()
            && spellsOverlay.visibility != View.VISIBLE && startView.visibility != View.VISIBLE
            && !homeView.partyHoldsDpad()) barSelect.openEarly(room)       // Party mode's D-pad: no early bar either (2026-11-04)
    }

    private fun guestShown(id: String): Boolean = when (id) {
        "settings" -> room == Room.SETTINGS
        "quests" -> room == Room.QUESTS
        // hold to talk: the Hub's same-click chat hold is the hold's own while it lasts (its presses, the send's taps)
        "chat" -> room == Room.CHAT || holdTalk.wantsGuest
        "map" -> room == Room.MAP
        // during the no-gap hand-over the bar still holds ON PURPOSE: its presses are dropped (HomeBarSelect.onPad, closed), never
        // re-freed here (a free then would open the very gap the hand-over avoids); the hand-over frees it itself when it must
        "bar" -> barSelect.open || barSelect.handingOver
        "home" -> room == Room.HOME && (homeView.homeOwnGuestWanted() || setupPad || singleEdit?.open == true)
        "tool" -> room == Room.HOME && homeView.toolWanted()
        // the consumables radial holds only while its wheel shows (b57, 13:29: the close's free went out before the capture had taken
        // the hold, so "radial" kept the controller with no wheel; a late "hold ok", a press or the holder report now frees it again)
        "radial" -> (::radialView.isInitialized && radialView.isOpen) || (::pauseView.isInitialized && pauseView.isOpen) || tradOpen()
        else -> true
    }
    /** [why] names the trigger in the log line (a press, a hold ok, a holder in an interact document), so every re-free has a visible cause */
    private fun refree(id: String, why: String) {
        val now = SystemClock.uptimeMillis()
        if (now - (refreeAt[id] ?: 0L) < 2000L) return
        refreeAt[id] = now
        if (guestTap(GuestPad.cells(questsPad, id, hold = false))) Log.i(HomeView.TAG, "guest $id: free again (its room is not on screen; $why)")
    }

    /**
     * ONE RULE FOR EVERY ROOM (tracking's yes, 2026-09-30, after the Calendar room kept the controller from 22:49:14 while the user was
     * elsewhere): an ADDON guest (its own capture id, not Quests' "pad:" ones) that still holds for a room not on screen is freed by
     * that room's own no-game-action release, its view's freeAgain(). Holder id -> (its room is on screen, its freeAgain).
     * Owners join as they expose freeAgain(). Since Interact i78 (2026-10-01) the interact document's generic `leave` cell does it for
     * every room alike when the document carries one (freeHidden): the room's own game window closes with it, as any leave closes it.
     */
    private val addonGuests: Map<String, Pair<() -> Boolean, () -> Boolean>> by lazy {
        mapOf(
            "character" to Pair({ room == Room.CHARACTER }, { characterView.freeAgain() }),
            "calendar" to Pair({ room == Room.CALENDAR }, { calendarView.freeAgain() }),
            "macros" to Pair({ room == Room.MACROS }, { macrosView.freeAgain() }),
            "collections" to Pair({ room == Room.COLLECTIONS }, { collectionsView.freeAgain() }),
            "professions" to Pair({ room == Room.PROFESSIONS }, { professionsView.freeAgain() }),
            "groupfinder" to Pair({ room == Room.GROUPFINDER }, { groupFinderView.freeAgain() }),
            "social" to Pair({ room == Room.SOCIAL }, { socialView.freeAgain() }),
            // the Map room's own hold (Map.lua mr1): the game's map closed with it when it shows
            "map" to Pair({ room == Room.MAP }, { worldMapRoom.freeAgain() }),
            "bags" to Pair({ room == Room.BAGS }, { bagsView.freeAgain() }),
            // one guest for the Spellbook, its Talents room and the Controller tab (spells: the trainer lend shows the Spellbook room)
            "spells" to Pair({ room == Room.SPELLBOOK || room == Room.TALENTS || room == Room.CONTROLLER || room == Room.LEGACY },
                { if (room == Room.CONTROLLER) controllerView.freeAgain() else spellbookView.freeAgain() }),
            // Interact's own hold for an NPC window: "on screen" while its pop-up or a dialog shows; after a refusal (the game's window
            // still open, a finger having dismissed the pop-up) no new try for NPC_BACKOFF
            "npc" to Pair({ interactView.visibility == View.VISIBLE || dialogView.visibility == View.VISIBLE ||
                SystemClock.uptimeMillis() - npcRefusedAt < NPC_BACKOFF }, { interactView.freeAgain() }),
        )
    }
    /**
     * b90 (22:54:20 / 22:54:35, Home as integrator): the leave's `fb` sometimes never reaches the addon (no padstray, the doc still
     * held), and the self-heal above waits for the NEXT interact doc - 7 s and 26 s that day, with the red B on Home. So 1 s after the
     * room is left, a holder still "groupfinder" is let go at once (Interact's generic leave), once (refreeAt keeps it to one per 2 s)
     */
    private fun gfReleaseCheck() {
        (shell.hostWindow()?.decorView ?: View(this)).postDelayed({
            if (room != Room.GROUPFINDER && capHolder == "groupfinder") {
                Log.i(HomeView.TAG, "guest groupfinder: still holds 1 s after the room was left: let go")
                freeHidden("groupfinder", press = true)
            }
        }, GF_RELEASE_CHECK_MS)
    }

    /** Interact i203 (the user, 2026-12-22: "did you fix the top menus opening when touching the bottom buttons bug?"): the add-on keeps a
     *  game window dark that its room left open, and names it; its own close cell is tapped here while that room is not on screen.
     *  Professions leaves its window open on purpose while an item is picked in Bags (an enchant), and comes back to it */
    private val leftWindows = LeftWindows()
    private val leftLook = Runnable { leftStep() }
    private fun leftStep() {
        ui.removeCallbacks(leftLook)
        if (ends.ended || parked || !leftWindows.any) return         // (parked: the next document after the return looks again)
        for (t in leftWindows.due(room.name, SystemClock.uptimeMillis()) { it == "ProfessionsFrame" && professionsView.picking }) {
            val sent = TapBridge.tap(this, questsPad, t.row, t.col) { why -> Log.i(HomeView.TAG, "the game's ${t.win}: its close not sent: $why") }
            if (!sent) leftWindows.notSent(t)
            Log.i(HomeView.TAG, "the game's ${t.win} was left open by its room (now $room): closed, try ${t.n}${if (sent) "" else ": not sent"}")
        }
        ui.postDelayed(leftLook, LeftWindows.GAP_MS)
    }

    /** ... and the room on screen that lost the controller to a loot or NPC window is entered again once that has gone (RoomBack) */
    private val roomBack = RoomBack()
    private val backLook = Runnable { backStep() }
    private fun backStep() {
        ui.removeCallbacks(backLook)
        if (ends.ended || parked || !roomBack.waiting) return
        if (roomBack.due(room.name, busy = padOwner.mode != null, now = SystemClock.uptimeMillis())) {
            Log.i("WCHOME", "nobody holds the controller for $room after a loot or NPC window: entered again")
            handOver(RoomHandOver.enter(RoomHandOver.Kind.OTHER, handKind(room), same = false, h = handHeld()), again = true)
        }
        if (roomBack.waiting) ui.postDelayed(backLook, RoomBack.LOOK_MS)
    }

    /** when each holder was first seen with its room NOT on screen (cleared once it shows): the grace below */
    private val hiddenSince = HashMap<String, Long>()
    /** when Interact last refused "release npc" (a game window open, or a room holding): see "npc" above */
    private var npcRefusedAt = -NPC_BACKOFF
    /**
     * [press] = a press that reached a hidden room (proof it still holds): at once. From the holder field alone, only after the holder
     * has been seen with its room hidden for HIDDEN_GRACE: a room the GAME opens (Bags with the bag button) takes the controller a
     * moment BEFORE the app switches to it, and must not be freed in that moment.
     */
    private fun freeHidden(holder: String, press: Boolean = false) {
        val (shown, free) = addonGuests[holder] ?: return
        val now = SystemClock.uptimeMillis()
        if (shown()) { hiddenSince.remove(holder); return }
        val since = hiddenSince.getOrPut(holder) { now }
        if (!press && now - since < HIDDEN_GRACE) return
        if (now - (refreeAt[holder] ?: 0L) < 2000L) return
        refreeAt[holder] = now
        // Interact i78's generic leave for every ROOM (not its own "npc" hold): the holder's own close + its release, one secure click,
        // refused by the addon for 2 s after a take (a room that just took is never closed by a late tap)
        val leave = roomLeaveCell?.takeIf { holder != "npc" }
        if (leave != null) {
            val sent = TapBridge.tap(this, questsPad, leave.first, leave.second) { }
            Log.i(HomeView.TAG, "guest $holder: left (generic leave ${leave.first} ${leave.second}; holder, room not shown)${if (sent) "" else ": not sent"}")
        } else Log.i(HomeView.TAG, "guest $holder: free again (holder, room not shown)${if (free()) "" else ": not sent"}")
    }
    /** Interact i78's generic room leave (interact doc `leave` {row, col}, while a room holds; in an armed fight the fight leave's cell) */
    private var roomLeaveCell: Pair<String, Int>? = null

    /**
     * The document being handled is CURRENT (not replayed from the log's backlog at start). Every AUTOMATIC room jump checks it:
     * an old document must never open a room, because a room's entry taps the game (Professions did at 14:55:53, 2026-09-30).
     */
    private var docCurrent = false
    /** the first CURRENT document since start was logged (Home's restart check proves documents arrive; batch 24, 2026-10-01) */
    private var docFlowSeen = false
    /** memory relief 2: the add-on's first loading-screen word was logged (its version, once a run) */
    private var loadSeen = false
    /** #147 (1.0.24, "cant get the bottom screen to work"): no add-on document at all while the bottom screen was up, said once */
    private var hostUpAt = 0L
    /**
     * THE ADD-ONS' SILENCE, PER GAME RUN (the add-ons-silent triage of the user's relays, 2026-11-13: "the buttons and map show 'waiting
     * for game' and are blank"; #278): up to 1.0.32 one check 2 minutes after the bottom screen came up - before Play, so it never saw a
     * game. Now [AddonSilence.Watch] keeps a clock per game run (the game's start, past its login screen, a bye with no hello in 30 s:
     * the "has been blocked" pop-up's Disable + ReloadUI) and is asked every second; it says the silence once per clock and re-checks
     * every minute until a current document comes. The start screen's line follows it ([startAddonsStep]).
     */
    private val silence = AddonSilence.Watch(System.currentTimeMillis())
    /** issues 558 / 476 (11-23): the last aura-container word logged (AuraProbe.wordLine) */
    private var aboxLast: String? = null
    private val worldMem = AddonSilence.WorldByMemory()
    /** the clock [worldMem] was started for, and the uptime it started (a memory sample from before it does not count) */
    private var silenceFrom = 0L
    private var silenceFromUp = 0L
    /** the cause the silence last put on Home by itself (a re-check shows only a new one: an OK'd card does not come back each minute) */
    private var silenceCause: String? = null
    /** the start screen's add-ons card: its How pressed (the steps on show); its cause, read when it comes and at each re-check (the
     *  cause reads files - General.log's size on shared storage: never every second on the main thread) */
    private var startHow = false
    private var startCause: String? = null
    /** the start screen's "Waiting for the world." was this step's (past the sign-in), not a logout's */
    private var worldLineOurs = false
    private val silenceTick: Runnable = object : Runnable {
        override fun run() {
            if (shell.hostGone()) return
            runCatching { silenceStep() }.onFailure { Log.w("WCSETUP", "silence step: ${it.javaClass.simpleName}: ${it.message}") }
            ui.postDelayed(this, 1_000L)
        }
    }
    private fun silenceStep() {
        val now = System.currentTimeMillis()
        val up = DependencyAddons.gameUpNow(LauncherHooks.gameUp(), LauncherHooks.gameStartSec, GameLife.endedAt)
        val act = silence.tick(now, up, LauncherHooks.gameStartSec * 1000, if (NativeLogin.pastLogin) NativeLogin.pastLoginAt else 0L)
        if (silence.from != silenceFrom) { silenceFrom = silence.from; silenceFromUp = SystemClock.uptimeMillis(); worldMem.reset(); silenceCause = null; startHow = false }
        MemWatch.gameSample?.let { (mb, at) -> if (at >= silenceFromUp) worldMem.sample(mb, at) }
        if (act != AddonSilence.Watch.Act.NONE) {
            val gameMs = if (LauncherHooks.gameStartSec > 0) now - LauncherHooks.gameStartSec * 1000 else 0L
            val cause = addonsCause()
            startCause = cause
            if (act == AddonSilence.Watch.Act.SAY) {
                // issue #231 ("ui iz on top screen": no document in 2 runs, the game at in-world memory): the reader and the shadow's Logs
                val l = AddonSilence.lineFor(silence.silentMs(now), silence.clock, gameMs, readerDetail())
                Log.w("WCSETUP", l); DiagLog.event("addons", l)
            } else if (cause != null && cause != silenceCause) {
                val l = "add-ons still silent ${GameLife.minutes(silence.silentMs(now))} after ${silence.clock.words}: $cause"
                Log.w("WCSETUP", l); DiagLog.event("addons", l)
            }
            // 2026-11-13: a known cause (a failed install, the log or the add-ons gone private) is said on Home; none known = the
            // notice waits for a Start press (the player may still be at character select) or the start screen's line says it
            if (cause != null && cause != silenceCause) { silenceCause = cause; addonsNotice("the add-ons' silence") }
        }
        startAddonsStep()
    }

    /**
     * THE START SCREEN STILL UP AFTER THE SIGN-IN (the triage: Home's add-ons card never shows over it): past the login screen the plain
     * waiting line is the existing "Waiting for the world."; once the game's memory says it is in the world (>= ~2.5 GB for 30 s and
     * steady, issue 711) with no word from the add-ons for the SAY line's wait this clock, the line's panel says what the card would -
     * its text, with How (AddonSilence.startMode). The add-ons' first current document takes the start screen away as always. Main
     * thread.
     */
    private fun startAddonsStep() {
        if (!::startView.isInitialized) return
        val up = DependencyAddons.gameUpNow(LauncherHooks.gameUp(), LauncherHooks.gameStartSec, GameLife.endedAt)
        // the game gone: a "Waiting for the world." this step wrote goes back to the plain waiting line (a last run's past-login is no sign-in)
        if (!up && worldLineOurs) { worldLineOurs = false
            if (startView.line == AddonSilence.WORLD_LINE || startView.line == AddonSilence.LOADING_LINE ||
                AddonSilence.isDownloadAfterLine(startView.line)) startView.line = PreLoginTraffic.WAITING_LINE }
        val free = up && startView.visibility == View.VISIBLE && reloadAt == 0L && !setupLoading && restartNoticeAt == 0L &&
            !(::setupView.isInitialized && setupView.visibility == View.VISIBLE)
        val signedIn = NativeLogin.pastLogin || (::loginWatch.isInitialized && loginWatch.state.realm)
        // the review: the game's traffic quiet (character select after a normal logout, its memory still high) holds a new word back
        // issue 711: a NEW word wants the memory steady too (a slow world load still climbing is not the world) and the silence as long
        // as the SAY line's wait (2 minutes past the login screen); one already on show stays on the memory's height alone (no flicker
        // when a busy world rises for one sample)
        val shown = startView.addons != null
        val mode = if (!free) AddonSilence.StartMode.KEEP else AddonSilence.startMode(startView.line, startView.login != StartView.Login.NONE,
            signedIn, NativeLogin.downloading, silence.silent, if (shown) worldMem.high else worldMem.inWorld, NativeLogin.trafficQuiet,
            shown = shown, downloadingAfter = NativeLogin.downloadingAfter,
            outOfWorld = NativeLogin.outOfWorldHold,   // issue 560: a disconnect's re-login (until the world is back)
            due = silence.due(System.currentTimeMillis()),
            loading = worldMem.loading)                // issue 711: the memory climbing past the sign-in = "Loading the world..."
        when (mode) {
            AddonSilence.StartMode.ADDONS -> {
                if (startView.addons == null) startCause = addonsCause()
                val card = ReportNotice.card(ReportNotice.State.AddonsOff(startCause, startHow))
                if (startView.addons == null) {
                    val l = "start screen: the add-ons aren't running (the game's memory says the world; no word " +
                        "${GameLife.minutes(silence.silentMs(System.currentTimeMillis()))} after ${silence.clock.words}): ${card.text}"
                    Log.w("WCSETUP", l); DiagLog.event("addons", l)
                    // one place for it: the card over the start screen goes, the line says the same
                    if (::reportNotice.isInitialized && reportNotice.state is ReportNotice.State.AddonsOff) { reportNotice.hide(); SetupBridge.noticeAsking = false }
                }
                startView.addons = card
            }
            AddonSilence.StartMode.WORLD_LINE -> { startView.addons = null; startView.line = AddonSilence.WORLD_LINE; worldLineOurs = true }
            // issue 711 (the leftover): a slow Enter World load says so, instead of a bare "Waiting for the world." for minutes
            AddonSilence.StartMode.LOADING_LINE -> {
                startView.addons = null
                if (startView.line != AddonSilence.LOADING_LINE) {
                    startView.line = AddonSilence.LOADING_LINE; startView.invalidate()
                    DiagLog.event("addons", "start screen: loading the world (the game's memory climbing past the sign-in)")
                }
                worldLineOurs = true
            }
            // #579: the game downloads past its login screen: the line says so, with its rate (a minute's), until it ends
            AddonSilence.StartMode.DOWNLOAD_LINE -> {
                startView.addons = null
                val l = AddonSilence.downloadAfterLine(NativeLogin.afterLoginMb)
                if (startView.line != l) { startView.line = l; startView.invalidate() }
                worldLineOurs = true
            }
            AddonSilence.StartMode.KEEP -> if (startView.addons != null) {
                startView.addons = null
                if (startView.visibility != View.VISIBLE || !silence.silent) startHow = false
            }
        }
    }
    /** the add-ons' likely cause in terse words (AddonSilence.cause), null = none known */
    private fun addonsCause(): String? = runCatching {
        AddonSilence.cause(LauncherSetup.problem(this), NativeLogin.shadowLogsLine(), NativeLogin.shadowIfaceLine(), tail?.diag(), oursOff)
    }.getOrNull()
    /** issue #278: the last login probe's add-ons the game did NOT load ("<folder>:<reason>"); empty = all loaded / not told */
    private var oursOff: List<String> = emptyList()
    /** Home's add-ons notice (ReportNotice.State.AddonsOff), never over another of the notice's cards */
    private fun addonsNotice(why: String) {
        if (!::reportNotice.isInitialized || shell.hostGone()) return
        if (reportNotice.state != null && reportNotice.state !is ReportNotice.State.AddonsOff) return
        // the triage (2026-11-14): the start screen's line says it already (startAddonsStep): never the same words twice
        if (::startView.isInitialized && startView.visibility == View.VISIBLE && startView.addonsShown) return
        val cause = addonsCause()
        Log.i("WCSETUP", "add-ons notice ($why): ${cause ?: "the default (enable them in AddOns)"}")
        DiagLog.event("addons", "notice shown ($why): ${cause ?: "default"}")
        noticeShow(ReportNotice.State.AddonsOff(cause))
    }
    /** issue #231: the log reader's and the shadow's Logs state in one line (main thread) */
    private fun readerDetail(): String? = runCatching { listOfNotNull(tail?.diag(), NativeLogin.shadowLogsLine(), NativeLogin.shadowIfaceLine()).joinToString("; ") }.getOrNull()
    /** bags-de2: the Bags room on screen shows the Disenchant grid, its own cast bar in its foot (the rooms' bar draws none) */
    private fun bagsOwnCast(): Boolean = room == Room.BAGS && ::bagsView.isInitialized && bagsView.drawsOwnCastBar()

    /**
     * The game's bag button handed the controller to Bags: show that room. Bags letting go while its room shows ends it as every room
     * ends: HOME (USER RULING 2026-09-28 23:12, B goes Home everywhere; 2026-10-01 "the EXACT same for all rooms" - no more going back
     * to the room before Bags). Not for "room" / "free" (the app left it already) or "character" (the game's Character window took the
     * controller, user ruling 2026-09-30: its room's own route shows it). The B route's own show(HOME) finds Home shown: no second one.
     */
    private fun onBagsController(on: Boolean, why: String? = null) {
        if (on) {
            if (room != Room.BAGS && docCurrent) show(Room.BAGS)
        // bags-de1: "lootwait" = the Disenchant grid lost the pad to the loot pop-up and takes it back itself: the room stays under it
        // bags-de3: the Disenchant grid opened for the Professions room's Make Space let go with its B: back to Professions
        } else if (deForProf && why == "prof") {
            deForProf = false
            if (room == Room.BAGS && docCurrent) show(Room.PROFESSIONS)
        } else if (room == Room.BAGS && docCurrent && why != "room" && why != "free" && why != "character" && why != "lootwait") {
            // ... any other way out (Home): the game's window left open for it is closed as the enchant pick's is
            if (deForProf) { deForProf = false; professionsView.pickEndedAway() }
            show(Room.HOME)
        } else if (deForProf && !on && why == "room" && room != Room.PROFESSIONS) { deForProf = false; professionsView.pickEndedAway() }
    }

    /**
     * p29 / bags-de3 (feat/professions-pass; the user, 2026-12-07: "I want to make an optional button at the top of it to swap to
     * disenchant if its available on the charactor to disenchant for space"): Make Space before a craft ended with its Disenchant
     * button. The Bags room's Disenchant grid (no game action to open it); its B comes back to Professions, which asks for room again
     */
    private var deForProf = false
    private fun disenchantForSpace(): Boolean {
        if (room != Room.PROFESSIONS || !docCurrent || !::bagsView.isInitialized) return false
        deForProf = true
        Log.i("WCKIT", "professions: Make Space's Disenchant button: the Bags room's Disenchant grid")
        show(Room.BAGS)
        ui.post { if (deForProf && room == Room.BAGS) bagsView.openDeForProf() }
        return true
    }

    /**
     * ENCHANT, THEN PICK THE ITEM (#541, "cant enchant"): the Professions room cast an enchant and the game asks for its item: the Bags
     * room, whose "Choose an item" lists what the enchant can go on (worn first; Bags.lua's pick, the game's Replace question there),
     * and back to Professions once the pick ends (the enchant put on, or B's /stopspelltarget)
     */
    private var enchPickBack = false
    private fun enchantPick(): Boolean {
        if (room != Room.PROFESSIONS || !docCurrent) return false
        enchPickBack = true
        Log.i("WCKIT", "professions: the enchant asks for its item: the Bags room's pick")
        show(Room.BAGS)
        return true
    }

    /** when the Settings' reload key went out (0 = no reload pending): the start screen waits for the game's new hello */
    private var reloadAt = 0L

    private fun reloadStarted() {
        reloadAt = System.currentTimeMillis()
        if (::loginWatch.isInitialized) loginShow()      // the sign-in row goes during a reload (before the line is written)
        startView.line = "Reloading the game's interface"
        startView.visibility = View.VISIBLE
        // a safety: no hello in 90 s and the screen goes anyway (a touch still sends it away at once, as always)
        val at = reloadAt
        ui.postDelayed({ if (reloadAt == at) { reloadAt = 0L; startView.visibility = View.GONE; loginShow() } }, 90_000L)
    }

    private fun reloadDone() {
        reloadAt = 0L
        startView.visibility = View.GONE
        loginShow()
        show(Room.HOME)
    }

    // ---------------------------------------------------------------- the self-setup (Home, 2026-10-02; CompanionSetup, SetupRunner)

    /** the game the prompt on screen is about */
    private var setupGame: CompanionSetup.Game? = null

    /** both games' state through the script (read-only), then at most ONE prompt */
    private fun setupCheck() {
        if (setupDeclined || setupBusy || setupView.visibility == View.VISIBLE) return
        setupBusy = true
        // the private share sets up the WoW Forever app only (the user: "this release to be for the wow forever app specifically")
        val games = if (BuildConfig.SHARE) listOf(CompanionSetup.Game.WOWFOREVER) else CompanionSetup.Game.values().toList()
        setupRunner.wowForever = game
        val found = LinkedHashMap<CompanionSetup.Game, Pair<CompanionSetup.Check, CompanionSetup.Need>>()
        fun next(i: Int) {
            if (i >= games.size) { ui.post { setupBusy = false; setupAsk(found) }; return }
            setupRunner.run("check", games[i]) { lines ->
                CompanionSetup.parse(lines)?.let { found[games[i]] = it to CompanionSetup.need(it, setupRunner.appSet) }
                next(i + 1)
            }
        }
        next(0)
    }

    private fun setupAsk(found: Map<CompanionSetup.Game, Pair<CompanionSetup.Check, CompanionSetup.Need>>) {
        if (setupDeclined) return
        val g = CompanionSetup.first(found) ?: return
        // never over a fight: look again in 30 s
        if (homeView.inFight()) { ui.postDelayed({ setupCheck() }, 30_000L); return }
        val (chk, need) = found.getValue(g)
        setupGame = g
        Log.i(SetupRunner.TAG, "ask: ${g.id} $need (missing ${chk.missing}, stamp ${chk.stamp}, diff ${chk.diff}, " +
            "config ${chk.configMissing}, touch ${chk.touchMissing}, defaults ${chk.defaultsMissing}, running ${chk.running}, app set ${setupRunner.appSet})")
        val p = CompanionSetup.prompt(g, need, chk)
        setupView.prompt(p)
    }

    /** Set up: close the game (only if it runs; never in a fight) -> install (the script restores on any failure) -> start it again */
    private fun setupGo() {
        val g = setupGame ?: run { setupView.close(); return }
        if (homeView.inFight()) { setupView.refuse(CompanionSetup.IN_FIGHT); return }
        setupBusy = true
        setupView.work(CompanionSetup.CLOSING)
        setupRunner.run("close", g) { cl ->
            val wasRunning = cl.any { it.trim() == "CLOSED" }
            cl.firstOrNull { it.startsWith("FAIL") }?.let { f ->
                ui.post { setupBusy = false; setupView.failed(CompanionSetup.failLine(f, false)) }
                return@run
            }
            ui.post { setupView.work(CompanionSetup.INSTALLING) }
            setupRunner.run("install", g) { il ->
                val fail = il.firstOrNull { it.startsWith("FAIL") }
                if (fail != null || il.none { it.startsWith("INSTALLED") }) {
                    val restored = il.any { it.startsWith("RESTORED") }
                    ui.post { setupBusy = false; setupView.failed(CompanionSetup.failLine(fail ?: "FAIL install no answer", restored)) }
                    return@run
                }
                if (!wasRunning) {
                    ui.post { setupView.work(CompanionSetup.DONE_IDLE) }
                    ui.postDelayed({ setupBusy = false; setupView.close() }, 3_000L)
                    return@run
                }
                ui.post { setupView.work(CompanionSetup.STARTING) }
                setupRunner.run("start", g) { _ ->
                    // the start screen waits for the game's first current word, as at every start
                    ui.postDelayed({
                        setupBusy = false; setupView.close()
                        startView.line = if (SetupBridge.seeding) SetupFlow.timesLine(SetupFlow.Step.PREPARE) else PreLoginTraffic.waitingLine(PreLoginTraffic.WAITING_LINE, NativeLogin.downloading); startView.visibility = View.VISIBLE
                    }, 4_000L)
                }
            }
        }
    }

    /** LIVE AGGRO: one aggro record into the live store (the learned radii read from the app's files first), the map drawn */
    private var aggroOff: String? = null
    private fun onAggro(r: AggroDoc.Record) {
        AggroFit.init(java.io.File(filesDir, "aggro_pulls.json"))
        LiveMobs.shared.onRecord(r)
        val off = (r as? AggroDoc.Off)?.why
        if (off != aggroOff && (off != null || r is AggroDoc.Full)) { aggroOff = off; Log.i("WCMAP", if (off != null) "aggro: off ($off): cleared" else "aggro: on") }
        mapView.onAggro()
    }

    /** ps9: the last "polestar step:" line logged (PolestarStep.diag), so only a change is logged */
    private var psDiagSaid: String? = null

    private fun handleMessage(msg: JSONObject) {
        // the problem report's log: the document summarized (types and flags, never its words; names only to hide them)
        runCatching { DiagLog.doc(msg) }
        // first, for every document: is the game live, and is a text box open over there (BottomSync round 2: a replayed document of the
        // old host's is never current - it was handled there; it draws here and acts on nothing)
        val current = GameInput.note(msg) && !replaying
        docCurrent = current
        if (current) lastAddonAt = SystemClock.elapsedRealtime()           // the clean exit's "past the login screen"
        if (current) docLiveAt = System.currentTimeMillis()                // StartRoute: the add-ons speak in this game run
        if (current) silence.word(docLiveAt, msg.optString("type") == "hello")   // the add-ons' silence clock (AddonSilence.Watch)
        // b-face-away-grey (1588): the in-fight beat keeps the bars live (CastView.beat: a still fight sends no bar document for 20 s+)
        if (current && msg.optString("type") == "beat" && ::castView.isInitialized) castView.beat()
        if (current && msg.optString("type") == "beat") SpokenRead.beat(SystemClock.elapsedRealtime())     // Spoken's card, the same way
        // the re-login: the world is back, so a waiting login.txt goes (NativeLogin.rearm wrote it when the world closed)
        if (current && LauncherHooks.pkg != null) NativeLogin.worldSeen(msg.optString("type"))
        // smoothness A: an answer document's arrival, for the latency chain (inside the launcher only)
        if (LatLog.on) msg.optString("type").let { t -> if (t.endsWith("ack") || t.endsWith("use")) LatLog.mark("doc", "$t gt=${msg.optLong("_gt", -1L)}") }
        // BottomSync: the first current document after a return / a rebuild - caught up (the problem report reads the time)
        if (current && catchUpFrom != 0L) {
            val ms = SystemClock.uptimeMillis() - catchUpFrom
            catchUpFrom = 0L
            BottomSync.caughtUp(ms)
            val read = tail?.place()?.offset?.let { at -> if (catchUpByte >= 0L && at >= catchUpByte) ", ${at - catchUpByte} bytes read" else "" } ?: ""
            DiagLog.event("app", "bottom screen caught up $ms ms after $catchUpWhat (${msg.optString("type")}$read)")
        }
        if (current && !docFlowSeen) {
            docFlowSeen = true; Log.i("WCHOME", "docs: first current document (${msg.optString("type")})")
            // the add-ons speak after all: their notice goes
            if (::reportNotice.isInitialized && reportNotice.state is ReportNotice.State.AddonsOff) { reportNotice.hide(); SetupBridge.noticeAsking = false }
        }
        if (current) partyAsk(PartyModel.Ask.FIRST_DOC)
        if (current) GameLife.inWorld()                      // issue #12: the first current document = the game is in the world
        // memory relief 2 (the user's picks, 2026-11-14: "RELIEF AT ZONE CHANGES"): the add-on's loading-screen word (Core.lua core1);
        // a loading screen in the world lets go and collects at once (GameLife.loadingScreen); a replayed one is the past: nothing
        if (current && msg.optString("type") == "load") {
            if (!loadSeen) { loadSeen = true; Log.i("WCMEM", "loading screens: reported by the add-on (${msg.optString("v", "?")})") }
            GameLife.loadingScreen(msg.optBoolean("on", false))
            // no top-screen taps under a loading screen (LoadGate: the login's restore tap was lost under its loading screen)
            GameUi.loadReported()
            System.currentTimeMillis().let { t -> if (msg.optBoolean("on", false)) GameInput.load.start(t) else GameInput.load.end(t) }
        }
        // the interiors bake (Track C): its word on a fight or a loading / setup screen (2026-11-24: Build now in game builds only while
        // the player is idle - the fight its own word, "Paused: in a fight")
        if (current) homeView.inFight().let { fight -> IndoorSchedulerStep.noteAlive(fight || setupLoading || startView.visibility == View.VISIBLE, fight = fight); LiveFigure.fight = fight }
        // a reload from the Settings keeps it up until the new hello (the game writes on for a moment before it reloads)
        // (an art failure kept it up before Play only: with the game live it never holds the bottom screen; p-build-tables-blocks-keyboard)
        if (current) streamLiftCover = false          // in the world: the waiting screen does not come back after Stream settings
        if (current && startView.visibility == View.VISIBLE && reloadAt == 0L && !setupLoading && restartNoticeAt == 0L &&
            (ArtHarvest.state !is ArtHarvest.State.Failed || LauncherHooks.gameUp())) startView.visibility = View.GONE
        // where the character stands chooses the scene behind every waiting screen (UI Art's Scene)
        msg.optJSONObject("map")?.let { if (it.has("inst")) Scene.note(it.optInt("inst", -1)) }
        // the game's "has been blocked from an action" pop-up names no function: the add-on's report does (ActionBar onBlocked)
        msg.optJSONObject("hudBlocked")?.let {
            val blockHead = "${it.optString("who")} ${it.optString("ev")}: ${it.optString("fn")}"
            Log.w("WCBLOCK", "$blockHead (#${it.optInt("n")})")
            if (current) BlockTally.note(it, room.name)      // the loot test's report line (counts; issue 708: when, which room, top 3)
            // issue 709: also in the rolling diag file and kept for the whole run (the report's logcat had rolled past the moment);
            // there the count reads "(n=3)": a hash and a number in a report or a diag file reads as an issue link
            val blockLine = "$blockHead (n=${it.optInt("n")})"
            if (current) { runCatching { DiagLog.event("block", blockLine) }; RunErrors.block(blockLine) }
        }
        // issue 709: a Lua error the add-on's error-frame hook saw (Chat.lua chat45: anyone's, the first 200 bytes, at most 10 a load)
        msg.optJSONObject("luaErr")?.let {
            // the message can quote a player's or a character's name: the known names are redacted before any log or the report
            if (current) RunErrors.luaErr(it, redact = { m -> Redact.text(m, Redact.names()) })
                .let { l -> Log.w("WCLUAERR", l); runCatching { DiagLog.event("luaerr", l) } }
        }
        // issue 709: one short line per loot-roll event (Dialogs d38 / Interact i195: roll ids and our own words, never a name)
        if (msg.optString("probe") == "roll" && current) msg.optJSONObject("roll")?.let {
            RunErrors.roll(it).let { l -> Log.i("WCROLL", l); runCatching { DiagLog.event("roll", l) } }
        }
        // m85: Party mode's own errors (a member it could not read, or the whole document), once each
        // pad15: DS Forever add-ons the game had switched off (the "blocked" pop-up's Disable) were switched back on: one reload loads them
        if (msg.optString("probe") == "addonsoff" && current) {
            Log.w("WCSETUP", "add-ons the game had switched off, on again: ${msg.optJSONArray("list")}${if (addonsReloaded) " (reloaded once already)" else ": reloading"}")
            if (!addonsReloaded) { addonsReloaded = true; if (GameInput.reload()) reloadStarted() }
        }
        // chat33 (#183, "Not able to send messages"): each DS Forever add-on the game did not load (the game's reason), the shared
        // capture's version (0 = Interact never ran: no room can hold the controller) and the first Lua errors from our files; one a login
        if (msg.optString("probe") == "ours") oursProbeLine(msg)?.let { (warn, line) ->
            if (warn) Log.w("WCSETUP", line) else Log.i("WCSETUP", line)
            DiagLog.event("addons", line)                    // #84 / #147: also in the rolling file (logcat's lines go within minutes)
            // issue #278 ("says waitin on wow controller. i press start and the wheel only pops up on top screen"; the probe: "NOT loaded:
            // WowCompanionSpells:DISABLED"): the app knew and said nothing on screen. Now Home names the add-on that is off - unless the
            // switch-back-on (TapPad pad20's "addonsoff") has the reload under way: the probe after it decides
            if (current) {
                oursOff = msg.optJSONArray("off")?.let { a -> List(a.length()) { a.optString(it) }.filter { it.isNotEmpty() } } ?: emptyList()
                if (oursOff.isNotEmpty() && reloadAt == 0L) addonsNotice("the login probe: ${oursOff.joinToString()}")
                // all loaded now (after the switch-back-on's reload): a card from an earlier probe goes
                if (oursOff.isEmpty() && ::reportNotice.isInitialized && reportNotice.state is ReportNotice.State.AddonsOff) {
                    reportNotice.hide(); SetupBridge.noticeAsking = false
                }
            }
        }
        // #358 review: the kernel's self-test (Safety.lua k5: cc / utf8 / sink) as a line of its own; DiagLog's summary of "cap" lost it
        kernelProbeLine(msg)?.let { line ->
            if (line != kernelLineLast) { kernelLineLast = line; Log.i("WCSETUP", line); DiagLog.event("addons", line) }
        }
        // the character picture's first step (Character.lua c22): which of the game's calls answered, once a login
        figureProbeLine(msg)?.let { line -> Log.i("WCSETUP", line); DiagLog.event("addons", line) }
        // hub21: the frames standing where the bottom-left bar is (one probe per login)
        if (msg.optString("probe") == "barprobe") Log.i("WCHUB", "bar probe (${msg.optInt("scanned")} frames): ${msg.optJSONArray("frames")}")
        // pad14: WoW's hardware cursor setting before / after DS Forever's one switch to the software cursor
        if (msg.optString("probe") == "cursorsoft") Log.i("WCCURSOR", "gxCursor before ${msg.optString("before")} set ${msg.optString("set")} after ${msg.optString("after")}")
        if (msg.optString("probe") == "partyerr") Log.w("WCPARTY", "party error (${msg.optString("u")}): ${msg.optString("err")}")
        // fix/res-popup (Dialogs d36): what the game did when the corpse came in range (its event, its show / hide calls for
        // RECOVER_CORPSE, the pop-ups shown by their dialog names, ours offered): numbers and the game's dialog names only
        if (msg.optString("probe") == "corpse") Log.i("WCDLG", "corpse probe: ${msg.optJSONObject("corpse")}")
        // issue 713 (Interact i199): the trade window's lines (shown / closed, accepts, each action, the partner's seventh slot as a spell's
        // target), whitelisted keys only (TradeDiag): never a name
        TradeDiag.line(msg)?.let { l -> Log.i(TradeDiag.TAG, l); if (current) runCatching { DiagLog.event("trade", l) } }
        // 1595 (the user, 2026-12-05: "We are still missing the path on the quest"): Map.lua pn5's route diag (every 10 s while Polestar
        // guides for us) logged as it came - why Polestar's route did or did not come back (gw, gm). Log only.
        if (msg.optString("probe") == "pnavt") Log.i("WCMAP", "polestar route diag: $msg")
        // prd16 / uf16 (issue #181): what a fight's aura reads gave the top screen's HUD row / target bar, once per kind (WCLOG: the report
        // carries it)
        if (msg.optString("probe") == "aurasec") Log.i("WCLOG", AuraProbe.line(msg))
        // issues 558 / 476 (11-23): whether the game made the fight-aura containers on the top screen (Trail's ab1 probe, once per piece and
        // outcome a login); logging only
        if (msg.optString("probe") == "aurabox") AuraProbe.boxLine(msg).let { l -> Log.i("WCLOG", l); DiagLog.event("addons", l) }
        // chat29: what the game says its chat style is, and what the switch did (the chat bar on the top screen, 2026-11-04)
        if (msg.optString("probe") == "chatstyle") Log.i("WCCHAT", "chat style: now ${msg.optString("now")} default ${msg.optString("default")} " +
            "set ${msg.optString("set")} after ${msg.optString("now2")} ${msg.optString("why")}")
        when (msg.optString("type")) {
            "full" -> if (!parkFull(msg, current)) handleFull(msg, current)
            // (a) the Bags room's light document: a press that moved only the cursor (Bags.lua sendCtlSoon)
            "bagsctl" -> msg.optJSONObject("ctl")?.let { bagsView.updateCtl(it, current) }
            "pos" -> msg.optJSONObject("map")?.let {
                if (fullParked.isNotEmpty()) { posAfterPark = it; posAfterParkGt = msg.optLong("_gt", -1L) }   // issue 657: re-said after them
                mapView.updatePos(it, msg.optLong("_gt", -1L)); worldMapRoom.updatePos(it)
                if (current) AggroDoc.fromPos(it)?.let { r -> onAggro(r) }      // LIVE AGGRO: the record riding the pos doc (map.ag)
                if (current) mapView.learnNow()                     // the last place on a map before a crossing is the tick's, not a stale doc's
                if (current) routePinTick()
                // the background minimap step builds the player's own zone first (Map's nearest-first hook)
                if (it.has("mapID") && it.has("wx")) MapHarvestSteps.noteNear(this, Triple(it.optInt("mapID"), it.optDouble("wx"), it.optDouble("wy")))
                // ... and the interiors bake its building first
                IndoorSchedulerStep.notePosition(it)
                lastMapAt = System.currentTimeMillis()
                lastMap?.let { cur ->
                    for (k in listOf("x", "y", "wx", "wy", "facing", "zone", "subzone", "mapID"))
                        if (it.has(k)) cur.put(k, it.get(k))
                }
            }
            // LIVE AGGRO (AGGRO_DOC_CONTRACT_v1, Interact's Trail.lua): the record alone while still, the coverage, the acks
            "aggro" -> if (current) AggroDoc.record(msg)?.let { onAggro(it) }
            "aggrocov" -> if (current) AggroDoc.coverage(msg)?.let { c -> LiveMobs.shared.onCoverage(c)
                Log.i("WCMAP", "aggro: coverage: plates ${c.maxd?.toInt() ?: "?"} yd, offscreen ${c.offscreen}, enemies ${c.enemies}, ${c.sp.size} spells, ${c.it.size} items") }
            "aggroack" -> if (current) AggroDoc.ack(msg)?.let { a -> Log.i("WCMAP", "aggro: ack ${a.op} k ${a.k} s ${a.s} ${if (a.ok) "ok" else "refused ${a.why ?: ""}"}") }
            // the LT / RT probe's lines (PadMap, test builds only): logged so one logcat read finds "WCPROBE LTRT"
            "wcprobe" -> if (LtRtProbe.testBuild()) Log.i("WCPROBE", msg.optString("w").take(400))
            // QuestieDB's pins and spawn spots for one map (Quests' q21 pair; Map draws them)
            "qdbpins" -> { mapView.onQdbPins(msg); worldMapRoom.onQdbPins(msg) }
            "qdbnodes" -> { mapView.onQdbNodes(msg); worldMapRoom.onQdbNodes(msg) }
            "qdbavail" -> { mapView.onQdbAvail(msg); questsView.onQuestieDoc(msg) }   // Map: QuestieDB's available quests, Home's "!" layer (Quests' add-on); the Questie tab's Available here
            // feat/questie-tab: the Quests room's Questie tab (Quests q83: zone progress, the completed quests' and the chains' pages)
            "qie", "qiedone", "qiechain" -> questsView.onQuestieDoc(msg)
            // feat/dj-pad part two, feat/dungeon-journal: the one Dungeon Journal's book (Quests.lua q85), drawn by either room
            "djt", "djtd" -> { questsView.onJournalDoc(msg); if (worldMapRoom.dungeons.on) worldMapRoom.postInvalidate() }
            "qdbareas" -> mapView.onQdbAreas(msg)            // Map: QuestieDB's objective spawns, Home's quest areas (Quests' add-on)
            "padkeytest" -> TapBridge.onKeyTest(msg, current)  // Quests: L1's handshake + sweep trace (TapPad pad10c)
            // the Map room's painted world map: what this character has explored (Map.lua mapexpl)
            "mapexpl" -> worldMapRoom.onMapExpl(msg)
            // the zone highlights' boxes for the Map room's continent view (Map.lua maphl)
            "maphl" -> worldMapRoom.onMapHl(msg)
            // every zone's quest markers for the Map room (Map.lua mq1; the user after b101: "I cant see the quests on the map")
            "mapquests" -> worldMapRoom.onMapQuests(msg)
            // feat/dungeon-atlas: where the player is in a dungeon and this run's kills (Map.lua dg1); QuestieDB's dungeon quests (Quests q77)
            "dungeon" -> worldMapRoom.onDungeon(msg, current)
            "qdbdq" -> worldMapRoom.onDungeonQuests(msg)
            // Hub hub6's logout word: the world closed (character select, or the game quitting): the waiting screen at once
            // a flight master's map (Map.lua taxinet): which known nodes connect (b-route-unknown-taxi); replays too (they stay true)
            // the game's player menu, read for the map module's bottom-screen copy (Quests q41): only a current one is the game's now
            // ... and Party mode's menu for a party member (q49 src = "party"): its own view over Home's left column
            // Bags.lua: the game's "pick an item" (an armor kit / stone / enchant) started or ended: a kit used from the Character room
            "itarget" -> if (current) {
                // bags-kit3: the pick's type and what the game said of it (cx), for a later device check of kits / stones
                if (msg.optBoolean("on")) Log.i("WCKIT", "itarget: ctx=${msg.optString("ctx")} wornOk=${msg.optString("wornOk")} cx=${msg.optJSONObject("cx")}")
                characterView.onItarget(msg.optBoolean("on"), msg)
                // #541: the Professions room's enchant was put on its item (or its pick stopped): back to Professions from the Bags
                // room; ended in another room (the Character room's worn-slot pick, Home), the game's window left open for the pick
                // is closed there (ProfessionsView.pickEndedAway: one close tap, the leave's), never left shown and held by nobody
                if (!msg.optBoolean("on") && enchPickBack) {
                    enchPickBack = false
                    if (room == Room.BAGS) show(Room.PROFESSIONS) else if (room != Room.PROFESSIONS) professionsView.pickEndedAway()
                }
            }
            // PadMap m104: which LB button targets whom, from the game's own bindings (the LB picture)
            "lbmap" -> { LbMap.update(msg); ui.post { partyFramesNow() } }
            "pmenu" -> if (current) {
                when (msg.optString("src")) {
                    "party" -> if (partyWheelOpen()) targetRadial.fill(msg) else homeView.partyMenu.onDoc(msg)
                    // q51: the target radial (a bare Y out of a fight with a target): opens it, or refreshes it / its list
                    // q54: a re-read after a run (again = 1) only refreshes an open wheel; it never opens one (the user: Trade "doesn't work":
                    // the wheel came back by itself and the next B closed it)
                    "radial" -> if (msg.optInt("again") == 1) { if (tradOpen() && targetRadial.opener == "target") targetRadial.fill(msg) }
                        else if (!(::pauseView.isInitialized && pauseView.isOpen) && !(::radialView.isInitialized && radialView.isOpen) &&
                        !(tradOpen() && targetRadial.opener != "target")) targetRadial.onDoc(msg)
                    else -> if (tradOpen() && targetRadial.opener == "portrait") targetRadial.fill(msg) else mapView.onPlayerMenuDoc(msg)
                }
            }
            // Quests q62 (the user, 2026-11-16: "hunters need to be able to visually see when their pets abilities are active like growl,
            // and a way to turn it off from those radials"): the pet's autocast, live; an open wheel follows it (only a current one: a
            // replay may be another character's pet)
            "petauto" -> if (current) {
                PetAuto.onDoc(msg, SystemClock.uptimeMillis())
                if (tradOpen()) targetRadial.invalidate()
            }
            // PARTY MODE (PARTY_BUILD.md 1, 4.7): the roster and the settings may be SHOWN from a replay; a box press and an answer only
            // count when current; nothing is ever tapped because of a replayed document
            "party" -> PartyModel.parseParty(msg)?.let { partyDoc(it, current) }
            "partycfg" -> PartyModel.parseCfg(msg)?.let { if (PartyModel.live.onCfg(it, current)) partyRedraw() }
            "partybox" -> if (current) PartyModel.parseBox(msg)?.let { partyBox(it) }
            "partyack" -> if (current) PartyModel.parseAck(msg)?.let { partyAck(it) }
            // the route's pin's answer (Map.lua b-route-waypoint): a refused one is not tried again for a while
            // Polestar's answer and its route (Map.lua b-route-polestar)
            "pnav" -> if (current) {
                mapView.polestar.onAnswer(msg.optString("op"), msg.optBoolean("ok"), msg.optString("why", ""), msg.optBoolean("have"),
                    SystemClock.elapsedRealtime())
                Log.i("WCMAP", "polestar: ${msg.optString("op")} ${if (msg.optBoolean("ok")) "ok" else "refused"} ${msg.optString("why", "")}" +
                    " (Polestar ${if (msg.optBoolean("have")) "there" else "missing"})")
                mapView.invalidate()
            }
            "pnavroute" -> if (current) { mapView.polestar.onRoute(msg, SystemClock.elapsedRealtime()); mapView.invalidate() }
            // cd1 (Map.lua): Polestar's death advice - the corpse run's end and why (CorpsePath.note)
            "pdeath" -> if (current) {
                val d = CorpsePath.Advice.parse(msg, SystemClock.elapsedRealtime())
                if (d?.choice != mapView.polestar.death?.choice) Log.i("WCMAP", "polestar death advice: ${d?.choice ?: "none"}")
                mapView.polestar.death = d
                mapView.invalidate()
            }
            "pqol" -> if (current) { PolestarQol.onDoc(msg); if (::settingsView.isInitialized) settingsView.postInvalidate() }     // pq1: Polestar's automation
            "pstep" -> if (current) {
                // ps9: each change of what the step doc says (built or none, and why), one WCMAP line, no names
                PolestarStep.diag(msg).let { if (it != psDiagSaid) { psDiagSaid = it; Log.i("WCMAP", "polestar step: $it") } }
                mapView.onPolestarStep(msg); if (room == Room.MAP) worldMapRoom.postInvalidate()   // ps1: the light blue row
            }
            // pg1: the Polestar tab (Map.lua WC.pg); pguide also heads Home's list and the Map room's ("Polestar · <zone>", D6)
            "pguide", "pgsteps", "pglist", "pgstep", "pgroute", "pgop" -> if (current) {
                questsView.onPolestarDoc(msg)
                if (msg.optString("type") == "pguide") { mapView.onPolestarGuide(msg); polestarHandoff(msg) }
                if (room == Room.MAP) worldMapRoom.postInvalidate()            // pm1: the Map room's Polestar menu draws them too
                if (msg.optString("type") == "pgop" && !msg.optBoolean("ok")) Log.i("WCMAP", "polestar tab: op ${msg.optInt("op")} refused ${msg.optString("why", "")}")
            }
            // pgk1 (issue 644): Polestar's progress keeper's login look - what it put back after an end without a log out (counts only)
            "pkeep" -> if (current) Log.i("WCMAP", "polestar keep: " + (if (msg.optBoolean("r")) "put back" +
                (if (msg.optBoolean("g")) " the guide," else "") + " ${msg.optInt("t")} ticks, ${msg.optInt("k")} skips" else "nothing put back") +
                " (${msg.optString("why", "")})")
            "pskip" -> if (current) {                                   // pk1: a Skip / Previous answered
                val ok = msg.optBoolean("ok")
                Log.i("WCMAP", "polestar ${msg.optString("op")}: ${if (ok) "ok, step ${msg.optInt("i")}" else "refused ${msg.optString("why", "")}"}" +
                    (if (msg.has("u")) ", undo ${msg.optInt("u")}" else ""))
                // pk3: the undo count at once (Previous right after a Skip); a refusal's line where the press came from
                val line = PolestarSkip.refusedLine(msg.optString("why", "").takeUnless { ok })
                val where = PolestarSkip.noteWhere(ok, line, SystemClock.uptimeMillis(), psWheelAt, room == Room.MAP)
                psWheelAt = 0L                                          // (one answer per press)
                mapView.onPolestarSkipAnswer(msg, note = where == PolestarSkip.Where.HOME_MAP)
                if (where != PolestarSkip.Where.NONE && where != PolestarSkip.Where.WHEEL && room == Room.QUESTS && questsView.psTabShown())
                    line?.let { questsView.psNote(it) }                // pg1: pressed on the Polestar tab: its line there
                else when (where) {
                    PolestarSkip.Where.WHEEL -> if (::pauseView.isInitialized) line?.let { pauseView.note(it) }
                    PolestarSkip.Where.MAP_ROOM -> line?.let { worldMapRoom.sayLine(it) }
                    else -> {}
                }
                if (room == Room.MAP) worldMapRoom.postInvalidate()
            }
            "routewp" -> if (current) {
                routeWp.onAnswer(msg.optString("op"), msg.optBoolean("ok"), SystemClock.elapsedRealtime())
                Log.i("WCMAP", "route pin: ${msg.optString("op")} ${if (msg.optBoolean("ok")) "ok" else "refused"} ${msg.optString("why", "")}")
            }
            "taxinet" -> {
                val reach = msg.optJSONArray("reach")?.let { r -> List(r.length()) { r.optInt(it) }.filter { it != 0 } } ?: emptyList()
                val cur = msg.optInt("cur", 0)
                if (cur != 0) { TaxiNet.onTaxiNet(cur, reach); Log.i("WCMAP", "taxinet: at $cur, ${reach.size} reachable") }
            }
            "bye" -> {
                // issue 622: a logout clears the chat (the next login starts empty); the app's own reload keeps it
                if (reloadAt == 0L) { chatView.loggedOut(); homeView.chatLoggedOut() } else chatView.addonGone()
                if (current) {
                    leftWindows.clear(); roomBack.end()
                    QuestWatchKeep.cleanEnd(); byeShow(); PartyModel.live.newSession()      // a logout: the game writes its state (the watch list)
                    GameLife.worldLeft()                        // the world closed: no calm until the next hello (the world map beside the game)
                    // the triage (2026-11-14): no hello within 30 s with the game still running = silence (the game's Disable + ReloadUI)
                    silence.bye(System.currentTimeMillis())
                    SpokenRead.gone()                           // Spoken's value was that character's
                }
            }
            "chat" -> msg.optJSONObject("chat")?.let { chatView.update(it); homeView.onChat(it); PreviewStage.feedChat(it) }
            // the game's world notice (Chat chat21: the shard transfer's countdown) over Home's chat: current only (a replayed one is old)
            "notice" -> if (current) homeView.onNotice(msg)
            "chatt", "chatq", "chatlink" -> if (msg.optString("type") == "chatt" && msg.optString("op") == "bounce") {
                if (current) homeView.onBounce()          // issue 716: the player's own whisper went to nobody online (Chat.lua's own whisper's answer)
            } else {
                chatView.onDoc(msg)      // Chat's rework: typed / quick chat answers, link tooltips
                if (current && ::interactView.isInitialized) interactView.onChatAnswer(msg)     // 1.0.8: an NPC window's field (chat22)
                if (current && ::macrosView.isInitialized) macrosView.onChatAnswer(msg)           // the Macros room's field (chat22)
                if (current && tradOpen()) targetRadial.onChatAnswer(msg)                          // q69: the pet's rename field (chat22)
            }
            "quests" -> msg.optJSONObject("q")?.let {
                it.optJSONObject("pad")?.let { p -> questsPad = p }
                QuestItem.Cd.onQuests(it, current)          // q64: the quest items' cooldowns, before the views draw them
                questsView.update(it); homeView.onQuests(it, current); mapView.onQuests(it); worldMapRoom.onQuests(it)
                if (current) PreviewStage.feedQuests(it)
                // fix/focus-latency (test50): the focus a tap just changed rides THIS document; the game's pin follows it now, not at the next
                // pos / full document (standing still that was the 15 s heartbeat)
                if (current) routePinTick()
                if (current) {
                    val back = QuestWatchKeep.onQuests(QuestWatchKeep.parse(it), canAct = questsPad != null && GameInput.live() && !homeView.inFight())
                    if (back.isNotEmpty()) restoreWatches(back)
                }
            }
            // Quests q63: a reward item's tooltip lines (kept by item id; a replayed one too - it is only words to show)
            "qrtip" -> questsView.onRewardTip(msg)
            // the generic controller guests (Quests.lua q6, LATER item 5): each room's presses (CURRENT only, the room shown) and answers
            "guestpad" -> if (current) {
                val id = msg.optString("id")
                // DIRECTPAD: while the room gets its presses straight from the app's reader, the game's copy of the same press is dropped
                // (it would act twice); "lost" is a control signal, never dropped
                if (!msg.has("lost") && DirectPad.active(id)) return
                // hold to talk holds the chat guest off the Chat room: its presses are the hold's (the app's reader); a relayed one here
                // means the reader is down - the hold ends, nothing sent (the composer never takes them)
                if (id == "chat" && holdTalk.wantsGuest && room != Room.CHAT) { if (!msg.has("lost") && !DirectPad.healthy) talkReset("relayed press, reader down"); return }
                // a press for a guest whose room is not on screen: it should not hold the controller at all (b7b)
                if (!msg.has("lost") && !guestShown(id)) refree(id, "press ${msg.optString("k")} n ${msg.optInt("n", -1)}")
                else when (id) {
                    "settings" -> settings.pad.onPad(msg)
                    "quests" -> questsView.onPad(msg)
                    "chat" -> { chatAsk.answered(); chatView.onPad(msg) }
                    "map" -> worldMapRoom.onPad(msg)
                    "bar" -> barSelect.onPad(msg)
                    "home" -> if (singleEdit?.open == true) { if (!msg.has("lost") && !DirectPad.active(SingleEdit.SUB)) singleEdit?.key(msg.optString("k")) }
                        else if (setupPad) { if (!msg.has("lost")) setupView.padKey(msg.optString("k")) } else homeView.auraPad(msg)
                    "tool" -> homeView.toolPad(msg)
                }
            }
            // THE MAP ROOM's own hold (Map.lua mr1, the user's v2): its state, its presses, its answers. The GAME opening its map
            // (M, the radial) brings the room up, as Social's openN does; only on a CURRENT document (a replay never jumps rooms)
            // q25 (Quests): the GAME opened its quest log (the quest-log key, the radial): the Quests room comes up (the user's answer
            // 2026-10-07, "The Quests room"); Quests.lua took the controller already. M stays the Map room's (mapwin below)
            "questwin" -> {
                questsView.onQuestWin(msg)
                val n = msg.optInt("n", 0)
                if (QuestsWin.gameOpened(questWinN, n, msg.optBoolean("own"), current) && room != Room.QUESTS) show(Room.QUESTS)
                if (n > questWinN) questWinN = n
            }
            "mapwin" -> {
                questsView.onMapWin(MapRoomPad.Win.from(msg))
                homeView.onMapStick(msg.optBoolean("stick", false))      // #584: the game's stick catch (Home's map controls' answer)
                val opened = worldMapRoom.onMapWin(msg)
                if (current && opened && room != Room.MAP) show(Room.MAP)
            }
            "mappad" -> if (current) {
                // DirectPad already gave the room this press (the app's reader): the game's copy is dropped; lost / BACK never are
                if (!msg.has("lost") && msg.optString("k") != "BACK" && DirectPad.active("map")) return
                if (!msg.has("lost") && msg.optString("k") != "BACK" && room != Room.MAP) worldMapRoom.freeAgain()
                else worldMapRoom.onMapPad(msg)
            }
            "mapack" -> if (current) worldMapRoom.onMapAck(msg)
            // an answer replayed from the log at start belongs to the OLD app instance's taps: only CURRENT answers act (batch 8)
            // the consumables radial (Spells' Radial.lua): its items (the latest, replays too) and the game's word that a use landed
            // q10: a spell radial list also gives each radial's spells and the icon the add-on holds (RadialMeta: the bars follow;
            // a chosen icon the add-on lacks is told to it, from a current list only)
            "radial", "sradial", "smartor" -> {
                RadialMeta.onSpellRadials(msg); radialView.onDoc(msg)
                if (current && msg.optString("type") == "sradial") radialIconCheck()
            }
            "radialuse", "sradialuse" -> if (current) radialView.onUse(msg)
            // q1b: one cast's cooldown for the spell radial (no sweep in the add-on: the app counts it down); a replayed one is stale
            "sradialcd" -> if (current) radialView.onCast(msg)
            // r20 (feat/item-cooldowns): the item cooldowns (Spells' Radial.lua `itemcd`): the item wheel, the bags, Home's clock extras.
            // Only a live one counts (ItemCd ignores a replay: an old life's countdowns)
            "itemcd" -> if (ItemCd.onDoc(msg, current) && current) {
                radialView.invalidate(); radialView.underRedraw?.invoke(); bagsView.cooldowns(); homeView.invalidate()
            }
            // m230 THE SKILL ALERT (feat/ctl-skill-gear): the In-combat alerts by spell id, the buffs missing at the fight's start, the fight
            "salert" -> if (current && SkillAlert.onDoc(msg)) { castView.invalidate(); homeView.invalidate() }
            // m71: the spells out of mana now (Spells' PadMap): the app's spell pictures wear the game's blue
            "nomana" -> if (current && NoMana.onDoc(msg)) {
                spellbookView.invalidate(); radialView.invalidate(); castView.invalidate(); homeView.wheelRedraw(); settingsView.invalidate()
            }
            // Spells' stick catch (Radial r15): shown / hidden, for whom, and what it caught (the user on test20: "The control sticks are not
            // locking on the dpad up radial"): ok = the catch can take sticks at all; n = stick events kept from the game while it showed,
            // pass = the left stick's events let through (the class wheel)
            "radialstick" -> if (current) Log.i("WCLOG", "radial: stick catch ${if (msg.optBoolean("on")) "ON" else "off"} " +
                "(holder=${msg.optString("holder", "-")} mode=${msg.optString("mode", "both")} ok=${msg.optBoolean("ok", false)} " +
                "fight=${msg.optBoolean("fight", false)} arm=${msg.optBoolean("arm", false)}" +
                (if (msg.has("n")) " caught=${msg.optInt("n")}" else "") + (if (msg.has("pass")) " passed=${msg.optInt("pass")}" else "") + ", ${msg.optString("v")})")
            // #306 (the user's pick 2026-11-16): the game's own wheel still up 0.5 s after our class wheel let go, no room holding: the
            // add-on drew it again (ActionBar gws2) and asks for the shut tap once more (GameWheelAgain); a replayed one is the past
            "gamewheel" -> if (current) gameWheelAgain(msg)
            "pauseack" -> if (current && ::pauseView.isInitialized) pauseView.onAck(msg)
            // feat/wheel-game-windows (Spells Radial r31): the game windows' cells, what the game has and shows, the tracking box
            "gwin" -> if (current) { if (::pauseView.isInitialized) pauseView.onGameWinDoc(msg) else GameWindows.onDoc(msg, SystemClock.uptimeMillis()) }
            // the Game Menu on the bottom screen (Spells r12): the game's list + its countdown, and the cells' answers
            "gamemenu" -> {
                if (current) lastGameMenu = msg
                // issue 644: the player cancelled the game's countdown (LOGOUT_CANCEL: its Cancel, our Cancel cell, a move, a fight)
                if (current && msg.optString("ended") == "cancelled") gmCancelAt = SystemClock.elapsedRealtime()
                // during a clean exit's wait, the game's own countdown goes into the app's log too (General.log starts afresh at the
                // next launch, so after an install only logcat still has it): each change of it, and its end
                if (current && cleanExitWaiting) {
                    if (msg.optString("why") == "refused") gmRefused = msg.optString("err", "").ifEmpty { "no reason given" }
                    val c = if (msg.has("count")) "count ${msg.optString("count")} left ${msg.optInt("left", -1)}"
                            else if (msg.has("ended")) "countdown ended (${msg.optString("ended")})"
                            else if (msg.optString("why") == "refused") "refused: ${msg.optString("err")}"
                            else if (msg.optString("why") == "event") "event ${msg.optString("ev")}"
                            else "a game menu document (${msg.optString("why")})"
                    if (c.isNotEmpty() && c != lastCountLogged) { lastCountLogged = c; Log.i("WCSETUP", "clean exit: the game says: $c") }
                }
                if (current && ::pauseView.isInitialized) pauseView.onGameMenuDoc(msg)
            }
            "gmack" -> {
                if (current) { gmAckAt = SystemClock.elapsedRealtime(); gmAckCol = msg.optInt("col", -1) }    // the clean exit's wait reads it
                if (current && cleanExitWaiting) Log.i("WCSETUP", "clean exit: the game's menu row answered: col ${msg.optInt("col", -1)} " +
                    "${msg.optString("cmd")} ok ${msg.optBoolean("ok")}${msg.optString("why", "").let { if (it.isEmpty()) "" else " ($it)" }}")
                if (current && ::pauseView.isInitialized) pauseView.onGameMenuAck(msg)
            }
            "radialpinack" -> if (current) radialView.onPinAck(msg)
            "guestack" -> if (current) {
                val gid = msg.optString("id")
                // the capture's own word, sooner than its next holder report: a hold that HOLDS (not "pending") starts direct presses
                val op = msg.optString("op")
                if (op == "hold" && msg.optBoolean("ok") && msg.optString("why") != "pending") {
                    capHolder = "pad:$gid"
                    if (gid == "chat" && room == Room.CHAT) chatView.held()
                }
                // a REFUSED free / leave (Quests q37: "close first" while the game's map shows) keeps the guest holding: capHolder stays
                if ((op == "free" || op == "leave") && msg.optBoolean("ok", true) && capHolder == "pad:$gid") capHolder = ""
                // the facility took a guest "again" (it was still wanted) after its room left the screen: let it go (b7b)
                // b74: the game now takes a room's hold IN THE SAME CLICK as its command (Hub hub7), so this answer can come before the room
                // counts as shown (the map module: freed at 18:29:17 / 18:29:47, then re-held by the app). Look again after a short grace
                if (current && msg.optString("op") == "hold" && msg.optBoolean("ok") && !guestShown(gid))
                    strip.postDelayed({ if (!guestShown(gid)) refree(gid, "hold ok") }, 400L)
                if (op == "pmenurun") {
                    // every menu run's answer in the log (the user: Trade "doesn't work" - its answer was nowhere to be read)
                    // q66: whom a run named (Invite / Uninvite / Add Friend: the full Name-Realm the game was given), so a lost invite is readable
                    val to = msg.optString("to", "").let { if (it.isEmpty()) "" else " ($it)" }
                    Log.i("WCHOME", "menu run: ${if (msg.optBoolean("ok")) "done$to" else "refused (${msg.optString("why")})"}")
                    // fix/abandon-runs: a refusal is shown - on the Map's menu when that is up, else the wheel's line where the game's red
                    // line stands (pauseView.note: any room), naming the entry ("Release: In combat")
                    if (!mapView.onPlayerMenuRan(msg) && !msg.optBoolean("ok") && ::pauseView.isInitialized) {
                        val line = PlayerMenu.refusalLine(runText, runAt, SystemClock.uptimeMillis(), msg.optString("why", ""))
                        ui.post { pauseView.note(line) }
                    }
                }
                when (gid) {
                    "settings" -> settings.pad.onGuestAck(msg)
                    "quests" -> questsView.onGuestAck(msg)
                    "map" -> worldMapRoom.onGuestAck(msg)
                    // the Chat room's hold confirmed: no more re-sends, and the Home button's B follows the chat's chain from now
                    "chat" -> if (msg.optString("op") == "hold" && room == Room.CHAT) {
                        chatAsk.answered()
                        if (msg.optBoolean("ok")) { chatView.post { chatView.onBackChanged(chatView.bLeadsHome()) } }
                        else Log.i("WCHOME", "chat room: hold refused (${msg.optString("why")})")
                    }
                    "bar" -> barSelect.onGuestAck(msg)
                    "radial" -> if (::targetRadial.isInitialized && targetRadial.owning) targetRadial.onGuestAck(msg)
                        // #306: the pause's own free goes out after the wheel has gone: its answer is still the pause's
                        else if (::pauseView.isInitialized && PauseAckRoute.toPause(pauseView.isOpen, op, pauseView.awaitsFree()))
                            pauseView.onGuestAck(msg)
                        else if (::radialView.isInitialized) radialView.onGuestAck(msg)
                    "home" -> { setupHoldAck(msg); homeView.auraGuestAck(msg) }
                    "tool" -> homeView.toolGuestAck(msg)
                }
            }
            // both may be waiting: each takes only the answers to what it sent
            "questack" -> { questsView.ack(msg); homeView.ack(msg); if (current) { worldMapRoom.onQuestAck(msg); mapView.onQuestAck(msg) } }
            // character's aura documents: Home's buff / debuff buttons and their list (listed in AGENT_LOG first)
            "auras" -> homeView.onAuras(msg, current)
            "auraack" -> homeView.auraAck(msg)
            // Home's damage meter (a player, 2026-11-08; the block at the end of Character's Auras.lua): a replayed fight line is not
            // taken (DamageMeterLive), a replayed result is
            "dmeter" -> homeView.onDamageMeter(msg, current)
            "interact" -> {
                interactView.update(msg, current)
                // Interact i203: a room's game window left open without its room is closed (LeftWindows)
                if (current) {
                    ui.removeCallbacks(leftLook)
                    if (leftWindows.note(msg, SystemClock.uptimeMillis()) && !parked) ui.postDelayed(leftLook, LeftWindows.SETTLE_MS)
                }
                // bags-open1 (capture v21): the loot window a bag item opened holds over the Bags room, which waits behind it (BagsLoot)
                if (current && ::bagsView.isInitialized) bagsView.lootOver = BagsLoot.over(msg)
                // PARTY MODE (the user's ruling): anything that takes the controller ends it - in fights too (the app's tap is the route)
                if (current) partyTaker(msg.optString("holder", ""))
                // Home > Settings' loot window row (r-loot-on-top): the add-on's word; a replayed document only draws
                if (current) HomeLootSwitch.note(msg)
                // Settings > Top screen's compass bar row: the add-on's word (Trail.lua's WC.compass, through Interact's proof.compc)
                if (current) CompassSwitch.note(msg)
                if (current) TipsSwitch.note(msg)
                if (current) RingsSwitch.note(msg)
                // a room keeping the controller through a fight (capture v8's `fight`): the room flashes red (Home's cue)
                if (current) roomCue.note(msg, room != Room.HOME)
                // ... and leaving it in the fight goes through the capture's secure leave cell (v9's `fightLeave`)
                if (current) fightLeave.note(msg)
                // ... and an NPC window that closed by itself in the fight (loot taken) lets the controller go at once (RC5)
                // (settled 300 ms: a gossip -> quest hand-over reads windowless for a moment; Interact). Its rel by "B" for "npc" is the
                // app's own leave (leftIds), so it never pulls a room Home
                if (current && fightLeave.orphanSeen()) ui.postDelayed({
                    fightLeave.orphanSettled()?.let { (row, col) ->
                        leftIds = setOf(FightLeave.NPC); leftAt = SystemClock.uptimeMillis()
                        val sent = TapBridge.tap(this, questsPad, row, col) { }
                        Log.i("WCHOME", "fight leave: the npc window is gone in the fight -> $row $col ${if (sent) "sent" else "not sent"}")
                        ui.postDelayed({
                            fightLeave.retryNow()?.let { (rr, cc) ->
                                leftAt = SystemClock.uptimeMillis()
                                val again = TapBridge.tap(this, questsPad, rr, cc) { }
                                Log.i("WCHOME", "fight leave: once more $rr $cc (npc still holds) ${if (again) "sent" else "not sent"}")
                            }
                        }, FightLeave.RETRY_MS)
                    }
                }, FightLeave.SETTLE_MS)
                // ... and in a fight the pad follows the bottom screen (PadOwnerSync: ENTER / LEAVE on Interact's fightMode), the game menu
                // open at the pull locking the bottom screen until it closes (the user's decision 1, 2026-11-11)
                if (current) {
                    val wasFight = padOwner.mode != null
                    padOwner.note(msg, current)
                    if (::gameMenuLock.isInitialized) gameMenuLock.locked = padOwner.gmLock
                    padOwnerStep()
                    if (!wasFight && padOwner.mode != null) { ui.removeCallbacks(padOwnerTick); ui.postDelayed(padOwnerTick, PAD_OWNER_TICK_MS) }
                }
                // B handed the controller back (interact's shared capture, rel.n / rel.by): Home, as the user ruled
                // ... and the disc that showed B gets its press (the user: "Pushing B should have the button push effect and do the
                // yellow flash"), on Home too (a window closed over Home)
                if (homeView.backToHome(msg, current)) {
                    // a "B" release naming the room THE APP just left (within 1 s) is that leave's echo, not the player's B: it must not
                    // pull the screen Home from the room the player picked (Social's touch check 2026-10-02 09:28:48)
                    val who = homeView.bReleasedBy()
                    if (HomeBack.isOwnLeave(who, leftIds, leftAt, SystemClock.uptimeMillis()))
                        Log.i("WCHOME", "release by B from $who: the app's own leave, not the player's B (stays on $room)")
                    else if (HomeBack.wheelB(who))
                        Log.i("WCHOME", "release by B from $who: a wheel's own B (its close is the animation; no bar press)")
                    else { strip.homePressed(); if (room != Room.HOME) show(Room.HOME) }
                }
                // A FIGHT LET GO OF THE ROOM ON SCREEN (rel by "combat": the user 2026-10-01, "I get stuck in there ... Controller inputs
                // still do my default keybinds but I can't see any of it"): Home, whose combat view takes over - going Home "engages the
                // combat transition" (the user's ruling). Only for the room the release names; a hidden holder let go changes nothing
                else homeView.combatReleased()?.let { who ->
                    if (room != Room.HOME && room.name in HomeBack.roomsOf(who)) {
                        Log.i("WCHOME", "fight let go of $who: the room on screen ($room) goes Home")
                        show(Room.HOME)
                    }
                }
                // the Home button shows B while B would return Home (user 09:23; interact's bnext, UI Art's Strip)
                homeView.noteB(msg, current)
                discB("doc holder=${msg.optString("holder", "-")} bnext=${msg.optString("bnext", "-")}")
                // LATER item 7: capture v5's Select listener stays wanted while the app runs (Home's bar selector)
                if (current) barSelect.onInteract(msg)
                // a generic guest still holding for a room that is not on screen (interact i41's holder; a lost release, an app killed
                // mid-hold): let it go at once instead of on the user's next press (batch 8). Only Quests' "pad:" guests
                // ONE grace for both kinds, keyed by the full holder string: a holder that let go (or changed) starts it afresh
                val holderNow = if (current) msg.optString("holder") else ""
                if (current) {
                    if (holderNow != capHolder) capHolderAt = SystemClock.uptimeMillis()
                    val newly = holderNow != capHolder
                    capHolder = holderNow
                    if (newly && holderNow == "pad:chat" && room == Room.CHAT) chatView.held()      // (a fight's ENTER landed)
                }
                if (current) singleHeal(holderNow)                    // single screen mode: a guest the old window left holding
                // BottomSync (the user's pick Q3): a rebuilt host's room, decided ONCE at its first current interact document - the same
                // room only while the game still holds the controller for it (its window open: adopted, no entry tap), else Home
                if (current) restoreRoom?.let { want ->
                    restoreRoom = null
                    val got = BottomSync.roomAfter(want, holderNow, HomeBack::roomsOf)
                    DiagLog.event("app", "bottom screen restored: " + (got?.let { "room ${it.lowercase()} (its game window is still open)" }
                        ?: "Home (the ${want.lowercase()} window is not open in the game)"))
                    // (round 2: and that room's own state - its tab, page, scroll - laid on it: the game's window is still on that tab)
                    got?.let { if (room == Room.HOME) { show(Room.valueOf(it), adopt = true); roomKeeper(Room.valueOf(it))?.restoreUi(restoreUi) } }
                    // (round 3: Professions' search keyboard was up in the old host and its room is not laid back - the add-on still
                    // keeps B the room's for it: told "nokbd" once; issue 752: an open category or recipe there the same)
                    if (got == null && want == Room.PROFESSIONS.name && (restoreUi["kb"] == "1" || restoreUi["bkept"] == "1")) ProfessionsView.kbdOff(this)
                    restoreUi = emptyMap()
                }
                if (current) hiddenSince.keys.retainAll { it == holderNow }
                // after HIDDEN_GRACE only (batch 19's log: a holder doc written just before a guest's own free landed was read after
                // its room closed, and freed it a second time)
                holderNow.takeIf { it.startsWith("pad:") }?.removePrefix("pad:")?.let { id ->
                    if (id in GuestPad.IDS && !guestShown(id)) {
                        val now = SystemClock.uptimeMillis()
                        if (now - hiddenSince.getOrPut(holderNow) { now } >= HIDDEN_GRACE) refree(id, "holder in an interact doc, room $room")
                    } else hiddenSince.remove(holderNow)
                    Unit
                }
                // and every ADDON guest the same way (the one rule for every room), through Interact's generic leave when the doc has one
                if (current) roomLeaveCell = msg.optJSONObject("leave")?.let { l ->
                    val row = l.optString("row", ""); val col = l.optInt("col", -1)
                    if (row.isNotEmpty() && col >= 0) row to col else null
                }
                holderNow.takeIf { it.isNotEmpty() && !it.startsWith("pad:") }?.let { freeHidden(it) }
                // the room on screen after a loot or NPC window (RoomBack): after every room change this document made
                if (current) {
                    ui.removeCallbacks(backLook)
                    if (roomBack.note(holderNow, room.name, leftWindows.ofRoom(room.name), SystemClock.uptimeMillis()) && !parked)
                        ui.postDelayed(backLook, RoomBack.LOOK_MS)
                }
            }
            // Select with nobody holding the controller (interact's capture v5): the bar selector (LATER item 7), never over a window
            "cappad" -> if (current && msg.optString("room") == "bar") barSelect.onSelect(msg, blocked = interactView.visibility == View.VISIBLE ||
                    dialogView.covers() || spellsOverlay.visibility == View.VISIBLE || startView.visibility == View.VISIBLE)
            // the bar commands (Hub.lua hub4; Spells' macros "DS Bar Left / Right / Open"): the bar cursor without holding the controller
            "barcmd" -> if (current) barSelect.onCommand(msg, room, blocked = interactView.visibility == View.VISIBLE ||
                    dialogView.covers() || spellsOverlay.visibility == View.VISIBLE || startView.visibility == View.VISIBLE ||
                    (room == Room.HOME && homeView.partyHoldsDpad()))
            "interactack" -> {
                if (msg.optString("cmd") == "release npc" && !msg.optBoolean("ok", true)) {
                    val now = SystemClock.uptimeMillis()
                    if (now - npcRefusedAt >= NPC_BACKOFF) Log.i(HomeView.TAG, "guest npc: free refused (${msg.optString("why")}), next try in 30 s")
                    npcRefusedAt = now
                }
                if (msg.optString("cmd") == SpokenRead.BOOK) {
                    // Spoken's compendium is up on the top screen: the room lets go of the controller for it (Home holds nothing). One
                    // screen: straight to the game, as a tap on the dim - the DS menu's row would take the controller over the window
                    if (current && SpokenRead.bookAck(msg.optBoolean("ok"), msg.optString("why"), SystemClock.elapsedRealtime()) &&
                        room == Room.SETTINGS) {
                        menuNoFold = true
                        try { show(Room.HOME) } finally { menuNoFold = false }
                    }
                } else interactView.ack(msg)
            }
            "dialogs" -> dialogView.update(msg, current)
            "fsg" -> if (current && SmartGraphicsMenu.onDoc(msg)) {          // hub90: Smart Graphics' state (Settings > Performance)
                SmartGraphicsMenu.doc?.let { d ->
                    val live = GameInput.live(System.currentTimeMillis())
                    val fighting = !::homeView.isInitialized || homeView.fightShown()
                    // fix/fsg-release-limits (2026-12-03): the pre-game Menu's smart mode, sent once at the first fresh document (never
                    // in a fight: kept for the next one)
                    runCatching { SmartGraphics.pendingOnDoc(d, live, fighting) }
                    // feat/fsg-smart-default (test builds only): smart mode on once, out of a fight, while the game is live
                    SmartGraphicsDefault.onDoc(d, live, fighting, SystemClock.elapsedRealtime())
                }
            }
            // hub93 (feat/city-cpu, test builds): the game's own add-on profiler every 10 s -> one "addon cost" line in mem.txt per 30 s
            "acost" -> if (current) runCatching { AddonCost.onDoc(msg) }
            "mirror" -> if (current) MirrorTimers.Live.onDoc(msg)          // hub81: the breath bar (Home's layer, the edges, single mode's windows)
            // hub96: the party rows' layout under the HUD (single screen mode's party overlay; layout only, never a value)
            "pfgeo" -> if (current) { PartyOverlay.Live.onDoc(msg); ui.post { partyFramesNow(); if (docks?.up == true) playStep(animate = true) } }
            "dialogack" -> dialogView.ack(msg, current)
            // b-release-spirit: the dialogs' tap row could not be had (the tap pad has no row left): every dialog button would tap nothing
            "dialogpad" -> if (current) android.util.Log.w("WCDLG", "the dialogs have NO tap row: ${msg.optString("why")} (rows ${msg.optInt("rows", -1)})")
            "pvp" -> PvpModel.update(msg)   // the PvP rank (Character room tab 4) + the battleground queues (pvp session)
            "hub" -> {
                GameUi.onHub(msg, current)
                // issues 558 / 476 (11-23): the aura containers' word (hub71's abox) once each time it changes; and the game's own latency
                // for the network stall lines (hub75's net, read-only GetNetStats)
                if (current) msg.optJSONObject("hub")?.let { h ->
                    AuraProbe.wordLine(h.optJSONObject("abox"))?.let { l -> if (l != aboxLast) { aboxLast = l; Log.i("WCLOG", l); DiagLog.event("addons", l) } }
                    h.optJSONObject("net")?.let { n -> NetStall.latency(n.optInt("h", -1), n.optInt("w", -1), System.currentTimeMillis()) }
                }
            }
            "padrx" -> GameUi.onPadRx(msg, current)           // fix/desk-click-switch: Hub hub70, a press's word at once
            "drive" -> GameUi.onDrive(msg, current)          // Safety dr1 / TapPad pad29: the add-ons idle until the hello, or on
            // the layout editor (Hub hub55): its document, CURRENT or replayed (a replay only shows; the page taps only while it is open)
            "lay" -> LayoutModel.Live.note(msg)
            // hub22: a new hostile target with Start attack on: the secure /startattack cell (a live document only, never a replay)
            "atkgo" -> if (current) GameUi.startAttack(msg.optString("row", "party"), msg.optInt("col", 36))
            "poi" -> msg.optJSONObject("poi")?.let { if (PoiHarvest.ingest(it)) refreshServices() }
            "qg" -> if (PoiHarvest.ingestQg(msg)) refreshServices()
            "character" -> {   // the bars + the Character room (character session)
                val byWindowBefore = characterView.heldByWindow
                CharacterBars.update(msg); characterView.update(msg, current)
                // the addon took the controller because the GAME's Character window opened: show the room, once, on the change,
                // and only from a CURRENT document (a replayed one must never open a room)
                if (current && !byWindowBefore && characterView.heldByWindow && room != Room.CHARACTER) show(Room.CHARACTER)
            }
            "hello" -> {
                status.text = "addon ${msg.optString("v", "?")} connected"
                // a login or a reload just happened: the game's UI hide waits out the loading screen (GameUiPolicy.SETTLE_MS)
                if (current) GameUi.onHello()
                if (current) SpokenRead.gone()                  // before this login's first interact document
                if (current) QuestWatchKeep.newSession()        // a login or reload: its first quests document is checked
                if (current) GameLife.worldBack()               // the world back after a logout word: its calm counts from here
                if (current) LidSleepRun.worldBack()            // Sleep's "Logged out in a rested area" note goes with the next world
                if (current && reloadAt != 0L) reloadDone()
            }
            // the Social room (social session): its lists and the answers to its taps; the controller's presses while it shows.
            // When the GAME opens its own Friends / Guild / Who window, the room comes up at that page (the end-goal ruling)
            "social" -> {
                socialView.onDoc(msg)
                if (msg.optString("k") == "me") {
                    // b112: the first "me" doc since Social showed, still not held: ask now (its pad codes may only just have come)
                    if (current && room == Room.SOCIAL && capHolder != "social" && socialAsk.padArrived()) socialHold(1)
                    val m = socialView.model
                    val n = m.gameOpenedN
                    val opened = m.gameOpened
                    if (current && socialOpenN >= 0 && n > socialOpenN && opened != null) {
                        if (room != Room.SOCIAL) show(Room.SOCIAL)
                        socialView.openPage(opened)
                    }
                    socialOpenN = n
                }
            }
            "socialack" -> socialView.onDoc(msg)
            // the rooms' tabs on top: a relayed L / R (the game got that press) acts, unless the reader acted on it already (RoomTabsPad)
            "socialpad" -> if (room == Room.SOCIAL && !relayedShoulderDropped(msg)) socialView.onPad(msg)
            // the Group Finder room (groupfinder session): its catalogue, its state and the answers to its taps; the controller's
            // presses while it shows. When the GAME opens its own Looking For Group window, the room comes up (the end-goal ruling), only on
            // a CURRENT document (Home's rule, AGENT_LOG 9596d1a: a replayed one is history)
            "gf" -> {
                groupFinderView.onDoc(msg)
                val win = groupFinderView.state?.windowOpen == true
                if (current && gfWin == false && win && room != Room.GROUPFINDER) show(Room.GROUPFINDER)
                gfWin = win
            }
            "gfcat", "gfack" -> groupFinderView.onDoc(msg)
            // b90: a press that reached the room while it is NOT on screen = proof it still holds (a lost release): let go at once
            "gfpad" -> if (current && room == Room.GROUPFINDER) { if (!relayedShoulderDropped(msg)) groupFinderView.onPad(msg) }
                else if (current && !msg.has("lost")) freeHidden("groupfinder", press = true)
            // the Spellbook (spells session): the book, who holds the controller, the answer to a Bind press. Leaving it with B goes
            // Home through the capture's release ("B") and the home session's route, as for Bags
            "spells" -> SpellsModel.parse(msg)?.let { lastBook = it; SpellRanks.update(it); spellsPad = it.pad; spellbookView.update(it); controllerView.update(it); spellsOverlay.onBook(it)
                if (current) newSpellsFrom(it) }
            // CONTROL documents act only when CURRENT: one replayed from the backlog at app start tells who held the controller THEN, and
            // must not open the room or a page, bring up the Bind box or a Talents box, or leave a stale "held" behind (a later room change
            // would tap close). Home's finding, AGENT_LOG 9596d1a. The book, the tree and the chosen talent replay: the last known state shows.
            "spellsctl" -> if (current) SpellsModel.parseCtl(msg)?.let { c ->
                spellbookView.onCtl(c); controllerView.onCtl(c); spellsOverlay.onCtl(c)
                if (!c.hosted) newSpellBindCtl(c)   // f-new-spell-prompt: the Bind box closed, kept or undid (SpellsModel.bindStepCtl); b59: not a bag item's
                // the page the controller drives (Book.lua b3 `pg`) picks the room: the game's own Talents / Spellbook buttons bring theirs
                // up; between the two rooms the page follows the bar (no taps here: see pickRoom)
                // (the Talents page flag BEFORE the jump: show()'s hand-over reads it, so a page the game moved is not moved again)
                talentsView.held = c.on && c.talentsPage
                legacyView.held = c.on && c.legacyPage                  // feat/legacy-room: Book b104's Legacy page
                val late = spellsAsk.late(c.on, room == Room.SPELLBOOK || room == Room.TALENTS || room == Room.CONTROLLER || room == Room.LEGACY,
                    SystemClock.uptimeMillis())
                if (late) Log.i("WCHOME", "spellsctl: the answer to a room already left (now ${room.name}, via ${c.via}): it stays")
                if (c.on && !late) {
                    // the page picks the room: the Controller room's own page (b17 croom), Talents, Legacy, or the book
                    val want = if (c.croom) Room.CONTROLLER else if (c.talentsPage) Room.TALENTS else if (c.legacyPage) Room.LEGACY else Room.SPELLBOOK
                    // via "trainer": Context Menus' trainer lent the controller on Y (the user: "Y opens the Spellbook room; B comes back")
                    // 1.0.8-test7 (the user: "the controller room seems to open and swipe right instantly"): a page the BOOK moves inside its
                    // own rooms (Spellbook / Talents / Controller, the same add-on page following the game) is not a room change the player
                    // made, so it does not push: the old instant swap. Coming in from another room (the game's button) still pushes
                    val inBook = room == Room.SPELLBOOK || room == Room.TALENTS || room == Room.CONTROLLER || room == Room.LEGACY
                    if (room != want && (c.via == "button" || c.via == "trainer" || inBook)) {
                        Log.i("WCHOME", "spellsctl: the book's page picks ${want.name} (from ${room.name}, via ${c.via}, croom=${c.croom})")
                        show(want, motion0 = !inBook)
                    }
                }
            }
            "spellsack" -> if (current) {
                // issues #18 / #20 / #31: every bind answer in the report's log (the add-on's trigger read beside the app's own)
                if (msg.optString("op") == "bind") {
                    Log.i("WCHOME", SpellsModel.bindLogLine(msg, spellsOverlay.triggerRead()))
                }
                // review of #31's fix: a refusal the box keeps waiting after (dpad bar, reserved, unsure, form-unknown) must not end the
                // new-spell flow, or the player is sent Home before pressing again; the box's close (bind-cancel / result-closed) and the
                // 120 s timeout still end it
                // the user 2026-11-12 ("Wait for keep/undo"): a bind that TOOK does not end it either: the box asks keep / undo first
                // Book b59: a bag item's box (hosted by Bags) is never the new-spell flow's
                SpellsModel.parseBind(msg)?.let { spellsOverlay.onBind(it); spellbookView.invalidate(); if (!it.item) newSpellBindStep(SpellsModel.bindStepAck(it)) }
            }
            // the Professions room (professions session): the professions, the open one's recipes, the answers to its taps
            "prof" -> msg.optJSONObject("p")?.let { p ->
                val was = ProfessionsStore.overview?.open
                ProfessionsStore.onProf(p, System.currentTimeMillis())
                val ov = ProfessionsStore.overview
                // the game opened a profession: its window appears on the bottom screen (the end-goal ruling); a line the game does
                // not list (a hunter's Beast Training, if it opens here) is the Character room's, and someone else's list is not shown.
                // ONLY a live change (ProfessionsModel.follows): a replayed backlog document once made the restarted app enter the
                // room and tap with no touch (Home, 2026-09-30)
                val follow = ProfessionsModel.follows(was, ov, current, profCurrent)
                profCurrent = current
                if (follow && ov?.open != null) {
                    if (room != Room.PROFESSIONS) show(Room.PROFESSIONS)
                    professionsView.showProfession(ov.open)
                }
                professionsView.refresh()
            }
            "profrec" -> msg.optJSONObject("p")?.let { if (ProfessionsStore.onBook(it, System.currentTimeMillis())) professionsView.refresh() }
            "profack" -> { ProfessionsStore.onAck(msg); professionsView.onAck(msg, live = current) }
            "profmade" -> { ProfessionsStore.onMade(msg); professionsView.refresh() }
            // LevelSmith's guide (add-on LevelSmith_DSForever): the card at the top of that profession's recipe list
            "lsguide" -> if (ProfessionsStore.onGuide(msg)) professionsView.refresh()
            // its shopping list, while it is open on the Guide tab (current only: the bridge repeats it)
            "lsshop" -> if (current) { ProfessionsStore.onShop(msg, SystemClock.uptimeMillis()); professionsView.refresh() }
            // a recipe the player picked in LevelSmith on the top screen: chosen in the room too (a press: live ones only)
            "lspick" -> if (current) professionsView.pickFromLevelSmith(msg.optInt("rid"),
                msg.optString("name").takeIf { it.isNotEmpty() && it[0].code > 3 }, msg.optInt("need", 0).takeIf { it > 0 })
            // never an old, replayed press; a live press while the room is not shown (the addon still holds the controller for it,
            // e.g. after the app was killed) hands the controller back: the player's own press, one no-action tap
            "profpad" -> if (current) { if (room == Room.PROFESSIONS) { if (!relayedShoulderDropped(msg)) professionsView.onPad(msg) } else professionsView.orphanPress() }
            // the Calendar room (calendar session): its document, the answers to its taps, the controller's presses while it
            // shows; the bar's mark while an invitation waits (SPEC 6). When the GAME opens its own calendar window, the room
            // comes up (the end-goal ruling); the game's window itself is never touched
            "calendar" -> {
                calendarView.onDoc(msg, current)
                val s = calendarView.state
                strip.mark(Room.CALENDAR.label, (s?.pending ?: 0) > 0)
                homeView.calPending = (s?.pending ?: 0) > 0              // the invite mark now rides Home's Calendar button
                // THE MAIL ENVELOPE (Calendar c15; the user, 2026-11-16: "we need to add an icon somewhere to the home menu for when the
                // player has mail"): the document's `mail` beside Home's Calendar button; a document without it (an older add-on, not
                // read yet, the game's rule off) shows none
                homeView.mail = HomeMail.parse(msg)
                val win = s?.shown == true
                // only on a CURRENT document: a change inside the backlog LogTail replays at start is history, and the jump
                // would send the room's `hold` tap into a game that may not be live (Home's finding, AGENT_LOG 9596d1a)
                if (current && calWin == false && win && room != Room.CALENDAR) show(Room.CALENDAR)
                calWin = win
            }
            "calack" -> calendarView.onDoc(msg, current)
            // the Macros room (Spells s10): its document and answers; the controller's BACK while it shows. D2 (the user's pick): the
            // GAME'S own macro window opening brings the room up (only on a CURRENT document); the room then closes it once
            "macros" -> {
                macrosView.onDoc(msg, current)
                val win = macrosView.state?.win == true
                if (current && macWin == false && win && room != Room.MACROS) show(Room.MACROS)
                macWin = win
            }
            "macack" -> macrosView.onDoc(msg, current)
            "macpad" -> if (current) { if (room == Room.MACROS) macrosView.onPad(msg) else if (!msg.has("lost")) freeHidden("macros", press = true) }
            // the Collections room (Character.lua's COLLECTIONS ROOM block): its lists; the controller's presses while it shows (a press
            // while it is hidden: the guest still holds, freed by the one rule for every room)
            "coll" -> collectionsView.onDoc(msg, current)
            "collack" -> if (current) collectionsView.onAck(msg)
            "collpad" -> if (current) { if (room == Room.COLLECTIONS) { if (!relayedShoulderDropped(msg)) collectionsView.onPad(msg) }
                else if (!msg.has("lost")) freeHidden("collections", press = true) }
            // a press while the room is hidden means Calendar still holds: free it (the one rule for every room)
            "calpad" -> if (current) { if (room == Room.CALENDAR) calendarView.onPad(msg) else if (!msg.has("lost")) freeHidden("calendar", press = true) }
            // the Talents page (spells session): the tree, the chosen talent, the controller's place, the answers
            "talents" -> TalentsModel.parse(msg)?.let { talentsPad = it.pad ?: talentsPad; talentsView.update(it) }
            "talentsel" -> TalentsModel.parseSel(msg)?.let { talentsView.onDetail(it) }
            "talentsctl" -> if (current) TalentsModel.parseCtl(msg)?.let { talentsView.onCtl(it) }
            "talentsack" -> if (current) TalentsModel.parseAck(msg)?.let { talentsView.onAck(it) }
            // feat/legacy-room: the Legacy room's documents (Talents.lua's Legacy block, TalentsCtl.lua's Legacy controller half)
            "legacy" -> LegacyModel.parse(msg)?.let { lastLegacy = it; legacyView.update(it) }
            "legacysel" -> LegacyModel.parseSel(msg)?.let { legacyView.onDetail(it) }
            "legacyctl" -> if (current) LegacyModel.parseCtl(msg)?.let { legacyView.onCtl(it) }
            "legacyack" -> if (current) LegacyModel.parseAck(msg)?.let { legacyView.onAck(it) }
            // the Spellbook's Controller tab (spells session): what is on every button (replays: the last known buttons show), where the
            // controller is and the answers (control documents: current only)
            // every padmap also to Home: Cast's fight faces (armed buttons only) and B's give-back cell (HomeView.onPadMap)
            "padmap" -> PadMapModel.parse(msg)?.let {
                // 2026-11-13 (StartRoute): Start's state only from a padmap OF THIS GAME RUN: current, or replayed from this run's own
                // backlog (its `_gt` stamp after the game's start: a host that came up mid-game); an older run's says nothing about now
                if (current || padmapOfThisRun(msg.optLong("_gt", -1L))) { padmapRunAt = System.currentTimeMillis(); runStart = it.start }
                if (current) pauseOverTell(it, "padmap")                // the user's pick: Start over game windows, told when it differs
                if (current) { lastPadMapV = it.version; desktopOlderCheck() }   // issue 453: older add-ons on the PC (streaming)
                // B: pet recall (PadMap m165 / m174), told when it differs - for THIS padmap's character (the review: GameUi.character is
                // set further down, so a first padmap after a start / a character switch read the default or the last character's setting)
                if (current) { petBNow = it.petB; petBWho = PetRecall.who(it.dpad?.name, it.dpad?.realm); petBTell("padmap") }
                lastPadMap = it; if (::settingsView.isInitialized) { settingsView.requestLayout(); settingsView.invalidate() }
                // m194: the hold time the add-on counts (Book b82's codes); the 1531 audit: posted, so it runs after this padmap's D-pad
                // checks below (their page-3 batches go first, this one waits them out: TapPad's 0.25 s repeat guard)
                if (current) ui.post { lastPadMap?.let { m -> if (m === it) { holdTicksCheck(m); holdBumpCheck(m) } } }
                // the k6 review round 2: a realm seen in a current padmap counts against every other realm of its name (before any fold)
                if (current) RealmFix.saw(CharKey.of(it.dpad?.name, it.dpad?.realm))
                if (::combatKeep.isInitialized) combatKeep.onMap(it, current)     // the In-combat backup (the user's "Both" ruling)
                // PadMap m160: the Smart Range clean-up's counts (the problem report's line), one log line when they change
                if (current && SmartRangeGone.note(it.srGone)) Log.i("WCSETUP", SmartRangeGone.line() ?: "")
                spellbookView.onPadMap(it); controllerView.onPadMap(it); homeView.onPadMap(it); spellsOverlay.onPadMap(it)
                if (current) mapView.qitemArmed = it.qitem?.id ?: 0          // ps4: the light blue row's Y glyph (PadMap m132)
                // the k6 review (item 2): a character named with no realm (a switch, the realm not known) = no character: never the previous one's
                if (current) { newSpellMap = it; CharKey.of(it.dpad?.name, it.dpad?.realm).let { k -> if (k != null || !it.dpad?.name.isNullOrEmpty()) newSpellWho = k } }
                // the key's source (Safety k10 / PadMap m180: "guid" / "guid-id" / "sticky" / "live" / "hint" / "picked" / "new", "ask"
                // = the bottom screen's question, "none" = not known: no per-character key) and its diagnostics (whether the game reported
                // a realm and its hint, how many realms the name holds, whether the GUID matched its record), one line when it changes:
                // words and counts only (KeyPick.diagLine), never a name, a realm or a GUID
                if (current) KeyPick.diagLine(it.dpad)?.let { line ->
                    if (line != realmSourceTold) { realmSourceTold = line; Log.i("WCSETUP", line) }
                }
                // the D-pad room bar (Spells' m24): the Settings row's state, and the once-per-character prompt
                it.dpad?.let { d ->
                    // the 11-20 hunter (CharKey): every per-character store below only under the WHOLE key; no realm yet = none touched
                    val ck = CharKey.of(d.name, d.realm)
                    // the k6 review (item 2): a character NAMED with no realm (rs "none": a switch to a character whose realm is not known)
                    // is no character: every store below lets the previous one go (set to null), so nothing of the new one is saved under
                    // the old key, and nothing of the old one shows on the new
                    val named = ck != null || !d.name.isNullOrEmpty()
                    if (current && ck != null) foldPrefOrphans(ck)                     // the k6 review (item 8): before the stores read them
                    // the character now: the wheels' kept lists of another character go (the per-character ruling)
                    if (current && named && ::radialView.isInitialized) radialView.character(ck)
                    // r20: the Hearthstone's kept end time is the character's (per name-realm)
                    if (current && named) ItemCd.character(ck)
                    if (current && named) RadialMeta.who = ck     // the spell radials' own settings
                    if (current && named) QuestWatchKeep.character(ck)
                    if (current && named) { CustomPin.character(ck); mapView.postInvalidate() }     // the character's own custom pin
                    if (ck != null || (current && named)) TaxiNet.character(ck)
                    val other = current && named && GameUi.character != ck
                    if (current && named) GameUi.character = ck     // hub13: HUD mode per character
                    if (other) ui.post { if (::characterView.isInitialized) characterView.figureWho() }
                    // issue 622: a switch to another character clears the chat (a missed bye); the new login's first lines stay
                    // (every padmap in its order, a replayed one too: the chat documents around it are that character's)
                    if (named) { chatView.character(ck); homeView.chatCharacter(ck) }
                    // the chat's message-type checklist, per character (the user, 2026-11-16: "mix and match my preferences"); hold to talk's last used chat too (TalkKeep)
                    if (current && named) ui.post { ChatFilter.character(ck); TalkKeep.character(ck); ChatTabKeep.character(ck) }      // issue 693: the chat tab too
                    lastDpad = d; settings.homeSection.dpadChanged()
                    // MOVABLE HOME (SPEC section 9, D5): the character's own layout; the DS toolbar's sides follow it (ToolbarMirror)
                    // the 1514 merge (CharKey): the WHOLE key only; named with no realm = pending (no record read or written, the
                    // previous character's key let go; an edit meanwhile is laid on the real record once the key comes)
                    if (current && named) HomeLayoutStore.character(ck, d.name)
                    if (current) { mirrorCurrent = true; mirrorCheck(d); topCheck(d); castCheck(d); swingCheck(d); previewCheck(d); singleTopCheck(d); wingsCheck(d); wingsFadeCheck(d); cdNumbersCheck(d); appWingsCheck(d); glyphCheck(d); posCheck(d) }
                    // single screen mode, a new host (a switch, a launcher resume): the replayed state already sends ON (SingleTop; the review)
                    else if (!mirrorCurrent && SingleScreen.inUse) singleTopCheck(d, fresh = false)
                    // Quests q35: the rooms' guests keep Start from the game while the toolbar is on (our wheel), and let it through while
                    // it is off (the game's own wheel); told at the first current word and at every change of the toolbar's state
                    // issue 588 (the user's ruling 2026-11-23): with PadMap m186+ Start is our wheel with the toolbar off too: always 36
                    if (current) startToRooms(d.want, it.version).let { rooms -> if (rooms != startToldWant) startTell(rooms) }
                    // Cast's toolbar group: while the router holds the bare D-pad, AND while it only stepped aside for a room's or the
                    // bar's hold (b51, the user: "my dpad shows my normal spells" - the router says on=false whenever a guest holds, and
                    // the app kept the last one replayed at its start, with no padmap after it for 12 minutes). A GAME WINDOW (aside =
                    // its name) gives the D-pad back to the game, so its slots show then
                    castView.roomBarOn = d.on || (d.want == true && d.aside == "room")
                    // fix/loot-dpad-bar (the user on test 1603: "When looting the dpad shows the default buttons under the toolbar"): the
                    // toolbar's want too - while a window owns the pad (a loot window: aside = it) the band keeps the toolbar's pictures
                    castView.roomBarWant = d.want == true
                    castView.roomBar = homeView.roomBarFor(d.dirs.ifEmpty { null }); castView.invalidate()   // P2: edit mode previews its draft
                    talkDraw()                                                  // hold to talk's microphone follows the toolbar
                    if (current) dpadAsk(d)
                    if (current) keyAsk(d)                                       // Safety k10: the sticky realm's one-time question
                }
            }
            // GitHub #43 THE TAP-TO-CAST BAR (ActionBar cb1): the slots (a state: a replayed one counts, the last one wins); its cooldowns
            // current only (as facecd); the edit's answer only logged (the next castbar document shows it)
            "castbar" -> CastStripModel.parse(msg)?.let { CastStripModel.Live.set(it); homeView.onCastBar(it); if (current) desktopOlderCheck() }
            "castcd" -> if (current) {
                CastStripModel.parseCd(msg)?.let { homeView.onCastCd(it) }
                CastStripModel.parseCdAll(msg)?.let { homeView.onCastCdAll(it) }        // MORE BARS: the global slots 9-24 (bars 2 and 3)
            }
            // cb18: the game's word on a cast of a bar slot's thing (a replayed one is the past: never flashed)
            "castev" -> if (current) {
                CastStripModel.parseCastEv(msg)?.let { homeView.onCastEv(it) }
                CastStripModel.parseCastEvAll(msg)?.let { homeView.onCastEvAll(it) }    // MORE BARS: the global slots
            }
            // TapPad pad28: the game aims a placement (or stopped): the cast bar's same slot then places it (TapAim); current only
            "padaim" -> if (current) TapAim.onDoc(msg, System.currentTimeMillis())?.let { l -> Log.i(HomeView.TAG, "cast bar: $l") }
            "castbarack" -> if (current) {
                Log.i(HomeView.TAG, "cast bar: ${msg.optString("op")} ok=${msg.optBoolean("ok")} bar=${msg.optInt("b", 1)} slot=${msg.optInt("s")} " +
                    "queued=${msg.optInt("q") == 1} ${msg.optString("why")}")
                // cb20: the + 's pick is on its slot (the out-of-combat bar): back Home, where it shows
                if (CastBarArrange.addDone(castAddSlot, msg.optString("op"), msg.optBoolean("ok"), msg.optInt("s"),
                        msg.optInt("f") == 1 || msg.optInt("p") == 1, bar = castAddBar, ackBar = msg.optInt("b", 1))) {
                    castAddSlot = 0; castAddBar = 1
                    if (room == Room.CONTROLLER) show(Room.HOME)
                }
            }
            // the fight faces' cooldowns (Spells' m12): current only - a replayed one would start a sweep that already ran out
            "facecd" -> if (current) PadMapModel.parseCd(msg)?.let { homeView.onFaceCd(it) }
            // ActionBar tcd1 (issues 602 / 630): the ZL / ZR / ZL+ZR places' cooldowns and GCD (tcd2, issue 720: the bare layer's own slots
            // too), current only (as facecd)
            "trigcd" -> if (current) PadMapModel.parseTrigCd(msg)?.let { homeView.onTrigCd(it) }
            // the fight flag also from Spells' facewatch (Tracking after test18): Home's D-pad picture follows the newest word
            "facewatch" -> if (current) homeView.onFightWord(msg.optBoolean("fight", false))
            // issues 580 / 539 (11-23): where each press went (the last 30 for the report; one WCLOG line for a press that did nothing),
            // and whether the fight buttons are ours (one line when it changes); logging only (WCPAD: off the start-up log's 200 lines)
            // (m194: and a kept press's release that ran its hold: the flash on Home's band, HoldCast.onFacecast)
            "facecast" -> if (current) PressLog.press(msg, System.currentTimeMillis())?.let { l -> Log.i("WCPAD", l); DiagLog.event("pad", l) }
                .also { HoldCast.onFacecast(msg) }
            // HOLD TO CAST (PadMap m190 / m194): the places whose press the router keeps for a hold now (the gold arc's; display only)
            "holdmap" -> if (current) HoldCast.onMap(msg)
            // feat/app-wings (ActionBar nbar45): the add-on's solved places for the Wings - the app's top layer draws there (a state: a
            // replayed one counts, the last one wins)
            "wingsplan" -> WingsPlan.parse(msg)?.let { TopWings.plan(it) }
            "holdcast" -> if (current) HoldCast.onHoldCast(msg)             // m195: the fired hold's own cast (the takeover's end)
            "holdcd" -> if (current) {
                PadMapModel.parseHoldCd(msg)?.let { homeView.onHoldCd(it) }
                PadMapModel.parseSwapCd(msg)?.let { homeView.onSwapCd(it) }          // PadMap m243: the In melee spells' own (`x`)
            }
            // p75 THE MELEE / RANGE SWAP (PadMap m240): the swap on / off now - Home's buttons wear their swaps while it is on
            "swap" -> if (current) homeView.onSwapWord(msg.optBoolean("on", false))
            "faceswap" -> if (current) PressLog.swap(msg)?.let { l -> Log.i("WCPAD", l); DiagLog.event("pad", l) }
            // m127: Smart Y's list edits answered (a refusal said on its Add row; the user, 2026-11-11: it was never read)
            "smartyack" -> if (current && ::settingsView.isInitialized) settingsView.onSmartAck(msg.optString("op"), msg.optBoolean("ok", false), msg.optString("why").ifEmpty { null })
            "padack" -> if (current) PadMapModel.parseAck(msg)?.let {
                spellbookView.onPadAck(it); controllerView.onPadAck(it)
                if (it.op == "rankup") newSpellRankAck(it)                      // PadMap m143: the rank-up prompt's A answered
                // issue #136 (2026-11-11): the toolbar switch refused by the game (a fight, no character) is logged; DpadChoice re-sends it
                if (!it.ok && (it.op == "dpad-on" || it.op == "dpad-off")) Log.w(HomeView.TAG, "dpad: the game refused ${it.op} (${it.why ?: "no reason"}); kept, sent again")
                // issue 580 (11-23): every other refusal too, one WCLOG line each (the report's log); kept for its Controller section
                else if (!it.ok) PressLog.refused(it.op, it.why, it.storage, it.idx, it.kind, System.currentTimeMillis())?.let { l -> Log.w("WCLOG", l); DiagLog.event("pad", l) }
                // the player changed an In-combat setting: the backup follows the store from now on (test22 P0)
                if (msg.optBoolean("ok") && msg.optString("op") in setOf("combat", "cface", "uncombat", "uncface", "clear", "rankup") &&
                    ::combatKeep.isInitialized) combatKeep.onPlayerChange()
                // the PLAYER's own change (not the app's default switches, not a restore's puts): the store is the truth from now on
                if (msg.optBoolean("ok") && msg.optString("op") in SV_PLAYER_OPS && !(::combatKeep.isInitialized && combatKeep.restoringNow()))
                    svArmed += SvKeep.FILES.keys
            }
            // Spells' m41 S1: the clean-up's plan for this character (the Controller room's DS tab; AGENT_LOG 2026-10-09); a state, so a
            // replayed one counts too (the last one wins)
            // the add-on's own saved tables (PadMap m51): kept in Documents/DS Forever for the write before the next game start
            // Streaming (settings follow, 2026-11-18): the PC's table is MERGED per entry into the Thor's kept copy (SvSync.fromPc), never
            // stored whole: it replaced the Thor's table before, and a PC without the Thor's characters would have dropped them
            "svkeep" -> if (current && (msg.optString(SRC_KEY) == SRC_PC || PlayModes.current == PlayMode.STREAM)) SvKeep.parse(msg, System.currentTimeMillis())?.let { d ->
                runCatching { SvSync.fromPc(svKeptDir(), d) { Log.i("WCSETUP", it) } }.onFailure { Log.w("WCSETUP", "settings sync: ${d.variable} NOT merged (${it.message})") }
            } else if (current) SvKeep.parse(msg, System.currentTimeMillis())?.let { d ->
                if (LauncherHooks.gameStartSec != svRun) { svRun = LauncherHooks.gameStartSec; svArmed.clear(); svSeen.clear() }
                if (svSeen.add(d.variable) && d.n > 0) svArmed += d.variable
                val line = runCatching { SvKeep.store(svKeptDir(), d, d.variable in svArmed) }.getOrElse { "settings backup: NOT kept (${it.message})" }
                if (line.isNotEmpty()) Log.i("WCSETUP", line)
            }
            // PadMap m175: the add-on's half of a Settings > General reset answered (ResetFlow: then the app's half and Reload)
            "dsfreset" -> if (current) ui.post { resetFlow.onAck(msg.optInt("col", -1), msg.optBoolean("ok", false), msg.optString("why").ifEmpty { null })
                if (::settingsView.isInitialized) settingsView.invalidate() }
            "padclean" -> {
                // m45: PadMap's automatic removal of our own old DS macros (no UI): one line per character
                if (msg.optString("why") == "auto") Log.i("WCSETUP", "padclean: removed ${msg.optInt("removed")} old DS macros (auto; " +
                    "${msg.optInt("char")} character, ${msg.optInt("shared")} shared)")
                PadMapModel.parseClean(msg)?.let { controllerView.onClean(it) }
            }
            "padtabctl" -> if (current) PadMapModel.parseCtl(msg)?.let { spellbookView.onPadTabCtl(it); controllerView.onPadTabCtl(it) }
        }
    }

    /** a "full" document (the Core snapshot, a Bags or ActionBar part): the map, the bars, the bags, Home (issue 657: out of handleMessage
     *  so a held one is handed over at the fight motion's end, [parkFull]) */
    private val mmHideLog = MinimapHideLog.Watch()
    private fun handleFull(msg: JSONObject, current: Boolean) {
        msg.optJSONObject("map")?.let {
            // the addon's session list heals a lost "poi" line; then the stored list
            // (every session, in MapView's shape) replaces it
            PoiHarvest.ingestAll(it.optJSONArray("svc")); PoiHarvest.attach(it)
            lastMap = it; lastMapAt = System.currentTimeMillis(); mapView.update(it, 0); worldMapRoom.update(it)
            if (current) mapView.learnExit(it)          // the ways out of a map, learned from live play only (CityExits.Learner)
            if (current) routePinTick()
            if (current) GameUi.onTracking(it.optJSONObject("track"))     // LATER 25: the "While tracking" minimap
            if (current) mmHideLog.next(it)?.let { l -> Log.i("WCMAP", l) }   // Map.lua mh1: the hidden minimap's put-backs, on change
        }
        msg.optJSONObject("actionbar")?.let { castView.update(it); bagsView.castTick() }      // bags-de1: the grid's bar too
        // PadMap m187's report: a WoW Stance / Possess Bar setting moved onto LT / RT for this character: Home's note, once
        if (current) msg.optJSONObject("actionbar")?.optJSONObject("hud")?.optJSONObject("bars")?.let {
            padLayerNote(it, msg.optJSONObject("player")?.optString("name", "")?.takeIf { n -> n.isNotEmpty() })
        }
        homeView.onFull(msg, current)
        if (castAskOpen && homeView.inFight()) castBarAsk()          // a fight: the cast bar question goes at once (back after)
        if (keyAskOpen && homeView.inFight()) keyAskTick.run()       // Safety k10: the key question too (asked again after it)
        if (current) PreviewStage.feedFull(msg)                     // f-settings-previews: the Settings panel's live miniatures
        msg.optJSONObject("bags")?.let { bagsView.update(it, current); pinPicker.update(it); characterView.updateBags(it)
            if (::interactView.isInitialized) interactView.updateBags(it)      // feat/vendor-bag-slots: the vendor's free bag / ammo slots
            it.optJSONObject("equipped")?.let { eq -> homeView.durability(eq.optJSONObject("durw")) }; if (ProfessionsStore.onBags(it)) professionsView.refresh() }   // old = no room switch, no tap (bags)
        status.text = "gaps ${tail?.gapCount() ?: 0}   v${msg.optString("v", "?")}"
    }

    /**
     * issue 657 (the fight-edge stutter: "when the hotkeys display goes from small to big and visa versa there's frame stuttering"): while
     * Home's fight motion runs (the takeover's grow / shrink, a Top-screen slide: HomeView.fightMotion) a HEAVY "full" document - the Core
     * snapshot, the one with the map (and the bar, the bags, the player) - is held and handed over when the motion ends (in order, a moment
     * later), so the map's rebuild never lands inside the 200-240 ms motion. The light ones (ActionBar's state: hudS, which says the fight;
     * Bags' own bag document) go at once. A pos that came meanwhile is said again after them (the held map's place is older). Never held past
     * [PARK_MAX_MS]; at most [PARK_MAX] kept (the oldest goes first, as it came)
     */
    private val fullParked = ArrayDeque<Pair<JSONObject, Boolean>>()
    private var posAfterPark: JSONObject? = null
    private var posAfterParkGt = -1L
    private var parkSince = 0L
    private val PARK_MAX = 6
    private val PARK_MAX_MS = 900L
    private fun parkFull(msg: JSONObject, current: Boolean): Boolean {
        if (replaying || !::homeView.isInitialized || !homeView.fightMotion()) return false
        if (!msg.has("map")) return false
        if (fullParked.isEmpty()) {
            parkSince = SystemClock.uptimeMillis()
            ui.postDelayed(parkWatch, PARK_MAX_MS)
        }
        if (fullParked.size >= PARK_MAX) fullParked.removeFirst().let { (m, c) -> handleFull(m, c) }
        fullParked.addLast(msg to current)
        return true
    }
    private val parkWatch = Runnable { unparkFull(force = true) }
    private fun unparkFull(force: Boolean = false) {
        if (fullParked.isEmpty()) return
        if (!force && homeView.fightMotion() && SystemClock.uptimeMillis() - parkSince < PARK_MAX_MS) return   // a new fight motion: wait
        ui.removeCallbacks(parkWatch)
        while (fullParked.isNotEmpty()) fullParked.removeFirst().let { (m, c) -> handleFull(m, c) }
        posAfterPark?.let { p ->
            mapView.updatePos(p, posAfterParkGt); worldMapRoom.updatePos(p)
            lastMap?.let { cur -> for (k in listOf("x", "y", "wx", "wy", "facing", "zone", "subzone", "mapID")) if (p.has(k)) cur.put(k, p.get(k)) }
        }
        posAfterPark = null; posAfterParkGt = -1L
    }

    /** a harvested service landed (or the seed index finished): redraw the map's service layer */
    private fun refreshServices() {
        val m = lastMap ?: return
        PoiHarvest.attach(m)
        mapView.update(m, if (lastMapAt == 0L) 0 else System.currentTimeMillis() - lastMapAt)
    }

    private fun hasAllFiles(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    /**
     * A share build's first start (RuntimeArt): a plain screen - no game art, which is what is being put in place - says what happens,
     * copies the pictures out with a percentage, then recreate()s into the normal start. Without All files access it asks for it
     * (Android's own page) and starts once it is given.
     */
    private fun unpackFirst() {
        val text = android.widget.TextView(this).apply {
            setTextColor(android.graphics.Color.rgb(235, 225, 200)); textSize = 22f
            gravity = android.view.Gravity.CENTER; setPadding(60, 60, 60, 60)
        }
        shell.setHostContent(FrameLayout(this).apply { setBackgroundColor(android.graphics.Color.rgb(12, 14, 20)); addView(text) })
        if (!hasAllFiles()) {
            text.text = "DS Forever needs All files access to put its pictures in place.\n\nAllow it on the page that opens, then come back."
            try {
                shell.startHostActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    android.net.Uri.parse("package:$packageName")))
            } catch (_: Throwable) {}
            ui.postDelayed(object : Runnable {
                override fun run() { if (hasAllFiles()) shell.recreateHost() else ui.postDelayed(this, 1_000L) }
            }, 1_000L)
            return
        }
        text.text = "Unpacking the companion's pictures… 0%"
        Thread {
            val why = RuntimeArt.unpack(this) { pct -> ui.post { text.text = "Unpacking the companion's pictures… $pct%" } }
            ui.post {
                if (why == null) shell.recreateHost()
                else text.text = "The pictures could not be put in place:\n$why\n\nClose DS Forever and start it again to retry."
            }
        }.start()
    }

    /** M3 (Track C): the refused-login check, once a second while the launcher's game runs */
    private val signInCheck = SignInCheck()
    private var restartOnSave = false
    private var signInRun = 0L
    private val signInTick: Runnable = object : Runnable {
        override fun run() {
            if (shell.hostGone()) return
            signInStep()
            ui.postDelayed(this, 1000L)
        }
    }

    /** one step of the sign-in check: the bottom's pop-up follows it, the keyboard closes past the login screen, each change is logged */
    private fun signInStep() {
        val now = System.currentTimeMillis()
        // TEST6: while the Update login form is open the state HOLDS (no SIGNING -> FAILED -> NONE flapping under the form); the save
        // restarts the game, a close without saving lets it move again
        if (restartOnSave && !loginPrompt.isOpen) restartOnSave = false
        val st0 = if (restartOnSave) SetupBridge.signIn else if (LauncherHooks.gameUp()) {
            // a new client run starts clean
            if (LauncherHooks.gameStartSec != signInRun) {
                // a new client run (any restart route): nothing of a room's hold survives it, so the bottom screen is Home again
                if (signInRun != 0L && room != Room.HOME) { Log.i("WCHOME", "new game run: $room -> HOME"); show(Room.HOME, motion0 = false) }
                // the restart notice ends with the new run (the new game's first current word takes the start view away)
                if (restartNoticeAt != 0L) { restartNoticeAt = 0L; Log.i("WCSETUP", "restart from Settings: the new game run attached") }
                // the sign-in triage (2026-11-16: #289 #399 #424 #423 sat at the login screen under the restart's line, #312 / #313 under
                // the last run's "Waiting for the world."): a new run's line is the plain waiting one, on the screen and in the line a
                // sign-in row gives back when it goes
                if (::startView.isInitialized) {
                    val l = PreLoginTraffic.lineAtNewRun(startView.line, NativeLogin.downloading)
                    if (l != startView.line) { startView.line = l; startView.invalidate(); worldLineOurs = false }
                    lineBeforeLogin = lineBeforeLogin?.let { PreLoginTraffic.lineAtNewRun(it, NativeLogin.downloading) }
                }
                signInRun = LauncherHooks.gameStartSec; signInCheck.reset()
                regionCheck("a new game run")                // Play wrote the portal (GameConfigWtf.ensure): the region line again
                if (SetupBridge.restarting) { SetupBridge.restarting = false; NativeLogin.logEvent("restart: game attached (a new client run)") }
            }
            // no saved login: the game's own login screen, once the client has had time to show it
            // test12: "no file" = NO SAVED LOGIN - not a file deleted unread at its cap (a slow first boot), which is nothing to call
            // refused; that one is written again when the game's window appears (NativeLogin.gameWindowUp)
            val noFile = !HomeLoginStore.has(this) && NativeLogin.firstReadAt == 0L &&
                now / 1000 - LauncherHooks.gameStartSec >= NO_FILE_LOGIN_S
            // the keepalives say it got through (no burst needed): past the login screen for everything that watches it
            // the authenticator code box (the log's authenticatorRequired="true"): no traffic verdict until the log moves on
            signInCheck.authenticator(loginWatch.state.phase == HomeLogin.Phase.AUTH)
            // the login triage (2026-11-13): not when the game was downloading as it read (a download is two-way every second)
            if (signInCheck.signedIn && !NativeLogin.pastLogin && !NativeLogin.downloadAtRead) NativeLogin.markPastLogin("two-way keepalives after the sign-in")
            signInCheck.tick(now, NativeLogin.firstReadAt, NativeLogin.pastLogin, noFile)
        } else SetupFlow.SignIn.NONE
        // p-auth-keyboard: a traffic-only FAILED in the first 25 s is "Check the game screen"; the log's AUTH / failure replaces it
        val logFailed = loginWatch.state.phase == HomeLogin.Phase.FAILED
        var st = SignInKeyboard.shown(st0, NativeLogin.firstReadAt, now, logFailed)
        // the simulation (adb only: a file in the app's own external folder): the authenticator's state with the game at its login
        // screen, through the same pop-up and the same keyboard path (no write into the game's log)
        if (LauncherHooks.gameUp() && simulateAuth()) st = SetupFlow.SignIn.AUTH
        // 2026-11-05 (the user: the checks "are actually making things harder if someone just isnt paying attention on an account
        // select. now that we added the menu and keyboard functions to the loading screen ... we can remove those"; picked "All the
        // sign-in prompts"): no verdict, no pop-up, no keyboard opened by itself; the waiting screen's Menu and Keyboard are the way.
        // The check still runs (its "signed in" feeds NativeLogin's pastLogin); a keyboard the player opened is never closed from here.
        if (!SIGN_IN_PROMPTS) {
            if (SetupBridge.signIn != SetupFlow.SignIn.NONE) SetupBridge.signIn(SetupFlow.SignIn.NONE, false)
            return
        }
        val restart = st != SetupFlow.SignIn.NONE && signInCheck.restartOffered
        if (st != SetupBridge.signIn || restart != SetupBridge.restartOffered) {
            NativeLogin.logEvent("sign-in: $st${if (restart) " (restart offered)" else ""}" +
                if (NativeLogin.firstReadAt > 0) ", ${(now - NativeLogin.firstReadAt) / 1000} s after the read" else "")
        }
        // the code box: the top screen's keyboard opens by itself, once as the game asks ("Keyboard" toggles it after that)
        // the keyboard opens by itself at the traffic's moment (CHECK, +13 s on the Thor) and again, harmlessly (show only), at the log's
        // AUTH (+38-45 s): the player can type the code as soon as the game shows its box (p-auth-keyboard, the user's "SUPER late")
        if (SignInKeyboard.autoOpen(SetupBridge.signIn, st)) {
            NativeLogin.logEvent("sign-in: ${if (st == SetupFlow.SignIn.AUTH) "authenticator code asked" else "code or password asked (traffic)"}, keyboard opened")
            SetupBridge.keyboard(true)
        }
        SetupBridge.loginFormOpen = loginPrompt.isOpen
        SetupBridge.signIn(st, restart)
        if (st == SetupFlow.SignIn.NONE && SetupBridge.keyboardOpen) { NativeLogin.logEvent("sign-in: keyboard closed (past the login screen)"); SetupBridge.keyboard(false) }
    }
    private val NO_FILE_LOGIN_S = 30L

    /**
     * RESTARTING, SAID (test45: a restart from Settings showed nothing for the ~20 s of the game's own Exit Game countdown, so it looked
     * like the button did nothing): the start view's line over the bottom screen until the new client run attaches (the start view goes
     * by itself with the game's first current word), at most RESTART_NOTICE_MS.
     */
    private fun restartNotice() {
        if (!::startView.isInitialized) return
        startView.line = PreLoginTraffic.RESTART_LINE
        startView.visibility = View.VISIBLE
        startView.invalidate()
        val at = SystemClock.elapsedRealtime()
        restartNoticeAt = at
        // held over the old game's documents (they keep coming through its exit countdown) until the new run attaches; at most this long
        ui.postDelayed({ if (restartNoticeAt == at) { restartNoticeAt = 0L; if (LauncherHooks.gameUp()) startView.visibility = View.GONE } }, RESTART_NOTICE_MS)
    }
    private var restartNoticeAt = 0L
    private val RESTART_NOTICE_MS = 120_000L

    /**
     * THE AUTHENTICATOR, SIMULATED (p-auth-keyboard, for a Thor without one): while
     * /sdcard/Android/data/<package>/files/simulate_auth exists (adb shell touch / rm; no exported entry point), the sign-in reads AUTH
     * with the game up. Checked at most once a second (one stat).
     */
    private var simChecked = 0L
    private var simOn = false
    private fun simulateAuth(): Boolean {
        val t = SystemClock.elapsedRealtime()
        if (t - simChecked >= 1000L) {
            simChecked = t
            val on = runCatching { java.io.File(getExternalFilesDir(null), SignInKeyboard.SIMULATE_AUTH_FILE).exists() }.getOrDefault(false)
            if (on != simOn) { simOn = on; NativeLogin.logEvent("sign-in: authenticator simulation ${if (on) "on" else "off"}") }
        }
        return simOn
    }
    /** "Restarting the game to sign in…" stays readable this long before the game closes */
    private val RESTART_DELAY_MS = 1_500L

    /** issue 585: the login just saved from the start screen's form restarts this run's game ([HomeLogin.saveRestarts]) */
    private fun loginSaveRestarts(): Boolean {
        if (!::loginWatch.isInitialized) return false
        val s = loginWatch.state
        return HomeLogin.saveRestarts(gameUp = LauncherHooks.gameUp(), restarting = SetupBridge.restarting,
            autoLogin = HomeLoginStore.autoLogin(this), browser = Settings.browserLogin || NativeLogin.browserMode, realm = s.realm,
            signingIn = s.signingIn, refused = s.phase == HomeLogin.Phase.FAILED, read = NativeLogin.firstReadAt > 0L,
            pastLogin = NativeLogin.pastLogin || s.pastLogin, windowUp = NativeLogin.windowSeen)
    }

    /**
     * A SAVED LOGIN'S RESTART (Update login, Change login, issue 585's start-screen save): while the game downloads it asks first, as
     * Settings' restart does (#576: Wait / Restart anyway, on Home); else [loginRestart] at once
     */
    private fun loginRestartOrAsk(why: String) {
        if (restartAskFirst { loginRestart(why) }) NativeLogin.logEvent("sign-in: $why; the game is downloading, asked first")
        else loginRestart(why)
    }

    /**
     * #576's card for a restart other than Settings' own: while the game downloads, Home and Wait / Restart anyway, whose Restart
     * anyway runs [then]. false = no download (or no card yet): the caller restarts at once
     */
    private fun restartAskFirst(then: () -> Unit): Boolean {
        if (!::reportNotice.isInitialized || !ReportNotice.restartAsks(NativeLogin.downloadingNow, LauncherHooks.gameUp())) return false
        if (room != Room.HOME) show(Room.HOME)
        restartAskThen = then
        noticeShow(ReportNotice.State.RestartDownloading)
        return true
    }

    /** the saved login's restart: RESTARTING for the sign-in check, the start screen's restart line, then the launcher's restart */
    private fun loginRestart(why: String) {
        // Home first, as Settings' restart (b-addons-restart): the form can be saved from Settings' Account row
        if (room != Room.HOME) show(Room.HOME)
        signInCheck.restarting(System.currentTimeMillis())
        NativeLogin.logEvent("sign-in: $why, restarting the game")
        signInStep()
        // the note ("Saved. ... next time") goes first, so the restart's own line is the one on show
        if (loginNote != null) { loginNote = null; loginShow() }
        restartNotice()
        ui.postDelayed({
            val restart = SetupBridge.restartGame
            if (restart == null) NativeLogin.logEvent("sign-in: restart failed (no launcher hook)") else restart()
        }, RESTART_DELAY_MS)
    }

    /** the game's General.log: inside the launcher from its chosen root; in the app the located game first; the old default last */
    private fun gameLog(): String = GamePaths.follow(LauncherHooks.pkg != null, GameFiles.gameRoot(this).path, game?.log)

    private val gameRootChanged = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == GameFiles.KEY_GAME_PATH) ui.post { if (!shell.hostGone()) { startTail(); regionCheck("game folder changed") } }
    }

    /**
     * THE START SCREEN'S REGION LINE (the user's pick 2026-11-13, "Show region when it differs"; #248): "Region: EU (this install is US)"
     * while the region the game signs in at is not the install's own ([GameRegion.note]). Inside the one app only (its local game folder),
     * read off the main thread at the app's start, a new game run, a region choice or another game folder; not in Streaming and not once
     * this run has reached the world (its sign-in worked). No question asked.
     */
    private var regionNote: GameRegion.Note? = null
    private val regionChanged: (String) -> Unit = { _ -> ui.post { if (!shell.hostGone()) regionCheck("region chosen") } }
    private fun regionCheck(why: String) {
        if (LauncherHooks.pkg == null) return
        val app = applicationContext
        Thread({
            val n = runCatching { GameRegion.note(app, GameFiles.gameRoot(app)) }.getOrNull()
            ui.post {
                if (shell.hostGone()) return@post
                if (n != regionNote) { regionNote = n; NativeLogin.logEvent("region line: ${n?.line() ?: "none"} ($why)") }
                regionShow()
            }
        }, "region-line").start()
    }
    private fun regionShow() {
        if (!::startView.isInitialized) return
        startView.region = regionNote?.takeIf { PlayModes.current != PlayMode.STREAM && !NativeLogin.inWorldThisRun }
    }

    /** (re)starts following the game's log at [gameLog] when it is a new path (a new chosen root stops the old follow first) */
    private var tailLog: String? = null
    private fun startTail() {
        // BottomSync (round 2: "A park before the host's reader starts leaves an unpaused LogTail reading while away"): never a reader
        // started while parked (the locate thread's start, a game folder or a source change) - it starts at the return ([unpark])
        if (parkedAt != 0L) { tailWanted = true; return }
        // Streaming (S2): the PC's log through the Desktop bridge (PlayModes.pick); Local: the game's own log, as before
        val streaming = PlayModes.current == PlayMode.STREAM && PlayModes.bridgeLog != null
        val log = if (streaming) "bridge:${PlayModes.bridgeKey}" else gameLog()
        if (log == tailLog && tail != null) return          // the launcher saves the same folder on every check: no restart then
        tailLog = log
        tail?.stop()
        // inside the launcher there is only its own game: no GameNative log ahead of it
        // the user relaying a player (2026-11-13, "the buttons and map show 'waiting for game'"; issue #231's "shadow Logs: REAL dir"):
        // inside the launcher the shadow's own Logs/General.log is a second candidate. While it is a link it IS the shared file (the same
        // time: no switch, LogFollow); when the client made it a REAL private folder, it is the one written now and the reader follows
        // it, so the add-ons' documents still arrive
        val shadowLog = if (LauncherHooks.pkg != null && !streaming) runCatching {
            java.io.File(NativeLogin.shadowRoot(this), "${WowProduct.of(GameFiles.gameRoot(this)).flavorDir}/Logs/General.log").path
        }.getOrNull() else null
        val follow = if (BuildConfig.SHARE || LauncherHooks.pkg != null) listOfNotNull(log, shadowLog) else listOf(LogTail.DEFAULT_PATH, log)
        Log.i("WCLOG", "game log: $log (located ${game?.root ?: "none"}, share ${BuildConfig.SHARE}, mode ${PlayModes.current})")
        // each message carries WHERE it came from (the settings fix 2026-11-18): a PC document handled after a switch back to Local
        // must never be taken for the Thor's own (before 1489 the PC's svkeep replaced the Thor's kept copy whole)
        // BottomSync: inside the launcher the latest state documents are kept on this reader thread, before the hand-off (DocMemory)
        // (the review: only with the game up - the start screens read the last session's log from byte 0, another character's even;
        // round 2: a relaunch under way is the same game up - what the resumed reader reads before the last activity's game screen counts)
        val onMessage: (org.json.JSONObject) -> Unit = { msg -> if (streaming) runCatching { msg.put(SRC_KEY, SRC_PC) } else if (LauncherHooks.gameUp() || BottomSync.relaunchPending(android.os.SystemClock.elapsedRealtime())) DocMemory.note(msg); ui.post { handleMessage(msg) } }
        // (DocMemory: a truncated log - the client restarted - keeps nothing of the old client's documents; the reader thread, first)
        val onStatus: (String) -> Unit = { s -> if (!streaming) DocMemory.readerSaid(s); ui.post {
            status.text = s.take(110)
            if (s == LogTail.RESTARTED) { chatView.loggedOut(); homeView.chatLoggedOut() }   // issue 622: a new client, an empty chat
            // the other game started: is IT set up for the companion?
            // (not inside the launcher: there the second candidate is the same game's private log, never another game)
            if (s.startsWith("following the game's log") && LauncherHooks.pkg == null) ui.postDelayed({ setupCheck() }, 3_000L)
        } }
        tail = PlayModes.pick(PlayModes.current, PlayModes.bridgeLog, onMessage, onStatus) {
            // issue 612: with the game closed a fresh reader reads only the old log's last part (the start screen replayed it all)
            LogTail(follow.first(), onMessage = onMessage, onStatus = onStatus, follow = follow, resume = resumeAt.also { resumeAt = null },
                capBacklog = { !(LauncherHooks.gameUp() || BottomSync.relaunchPending(android.os.SystemClock.elapsedRealtime())) })
        }.also { it.start() }
        // m129: the combat log is no longer read (no health on the bottom); the files our older add-ons made still go
        if (!streaming) java.io.File(log).parentFile?.let { dir ->
            // 1.0.19 (the user's pick "Delete ours older than a day"): the combat log files (Party mode's, PadMap m92 / m95-97) piled up in
            // the game's Logs folder (264 MB on the Thor in two days); only WoWCombatLog-*.txt older than 24 h, nothing else there
            Thread {
                val cut = System.currentTimeMillis() - 24 * 3600_000L
                var n = 0; var bytes = 0L
                dir.listFiles { f -> f.isFile && f.name.startsWith("WoWCombatLog") && f.name.endsWith(".txt") && f.lastModified() < cut }?.forEach { f ->
                    val len = f.length()
                    if (runCatching { f.delete() }.getOrDefault(false)) { n++; bytes += len }
                }
                if (n > 0) Log.i("WCLOG", "old combat logs deleted: $n files, ${bytes / (1024 * 1024)} MB")
            }.apply { isDaemon = true; name = "clog-clean" }.start()
        }
        PlayModes.onChanged = sourceChanged
    }

    /** Streaming (S2): the mode or the bridge's PC changed (paired, or another PC): follow the new source */
    private val sourceChanged: () -> Unit = { ui.post { if (!shell.hostGone()) { tailLog = null; startTail(); regionShow() } } }

    // ---------------------------------------------------------------- EXIT GUARD: no room ever without a working B (ExitGuard)
    private var guardUnheldSince = 0L
    /** fix/polestar-b-home: since when the capture names nobody while Home's open map believes it holds (0 = it does not) */
    private var mapHolderOffSince = 0L
    private var guardReader: PadInput? = null
    private var guardHeld = 0
    private var guardAskAt = 0L
    private val guardTick = object : Runnable {
        override fun run() { try { guardStep() } catch (t: Throwable) { Log.w("WCLOG", "exit guard: ${t.message}") }; ui.postDelayed(this, 500L) }
    }
    private fun guardStep() {
        val wheel = (::radialView.isInitialized && radialView.isOpen) || (::pauseView.isInitialized && pauseView.isOpen) || tradOpen()
        val needs = ExitGuard.needs(room == Room.HOME, homeView.homeGuestWanted(), wheel, homeView.mapGuarding())
        val now = SystemClock.uptimeMillis()
        // fix/polestar-b-home (the user, 2026-11-17: "pressing B again doesnt do anything to return it home"): the open map module believes
        // it holds, but the capture has named nobody for the grace: its B would be swallowed. Home's reader takes B (MapExitGuard)
        val homeMapHolds = room == Room.HOME && homeView.mapHolds()
        if (!homeMapHolds || capHolder.isNotEmpty()) mapHolderOffSince = 0L
        else if (mapHolderOffSince == 0L) mapHolderOffSince = now
        if (MapExitGuard.holdGone(homeMapHolds, homeMapHolds, capHolder, if (mapHolderOffSince == 0L) 0L else now - mapHolderOffSince)) {
            mapHolderOffSince = 0L; homeView.mapHoldGone()
        }
        if (!needs || capHolder.isNotEmpty()) { guardUnheldSince = 0L; guardOff(); return }
        if (guardUnheldSince == 0L) guardUnheldSince = now
        if (!ExitGuard.on(needs, capHolder, now - guardUnheldSince)) return
        guardOn()
        if (room == Room.HOME && ExitGuard.retry(true, homeView.inFight(), now - guardAskAt)) { guardAskAt = now; homeView.guardReask() }
        // #584: the Map room with nobody holding asks for its hold again too (its cursor waits meanwhile: MapHoldClaim)
        if (room == Room.MAP && ExitGuard.retry(true, homeView.inFight(), now - guardAskAt)) { guardAskAt = now; worldMapRoom.guardReask() }
        // issue 694: the Professions room shown with nobody holding asks for its hold again too (only its hold's tap, no game action)
        if (room == Room.PROFESSIONS && ExitGuard.retry(true, homeView.inFight(), now - guardAskAt)) { guardAskAt = now; professionsView.guardReask() }
    }
    private fun guardOn() {
        if (guardReader != null) return
        Log.i("WCLOG", "exit guard: ${if (room == Room.HOME) "Home's module / list / tool" else room.name} has no controller hold: B goes back")
        guardHeld = 0; guardAskAt = SystemClock.uptimeMillis()
        guardReader = PadInput(onPad = { _, _, _, _ -> }, onStatus = { _, _ -> }, onButtons = { h ->
            ui.post {
                val was = guardHeld; guardHeld = h
                if (guardReader != null && MapExitGuard.bPressed(was, h)) {
                    if (room != Room.HOME) { Log.i("WCLOG", "exit guard: B read by Home: ${room.name} -> Home"); show(Room.HOME) }
                    else if (homeView.guardBack()) Log.i("WCLOG", "exit guard: B read by Home: Home's layer closed")
                }
            }
        }).also { it.start() }
    }
    private fun guardOff() {
        val r = guardReader ?: return
        guardReader = null; guardHeld = 0
        r.stop()
        Log.i("WCLOG", "exit guard: off (the controller is held, or nothing needs it)")
    }

    fun onDestroy() {
        // (the leak fix's review: a step that throws on the way - a host whose start failed part way - never skips the last one)
        try {
            live--
            // BottomSync: a parked host that goes (a memory release, Android's close while away) never leaves the taps held
            unholdPark()
            GameInput.away = false
            // round 3: an Edit Home session handed to a host made again (snapshot) is the new Home's alone from now on
            if (::homeView.isInitialized) homeView.editLetGo()
            // the review: every repeating tick off the main looper (the once-a-second loop reposted itself for ever: each host made again kept
            // the old one - its rooms, its map - alive and ticking)
            for (r in repeatingTicks()) ui.removeCallbacks(r)
            Voice.stopAll()
            ui.removeCallbacks(singlePoll)
            ui.removeCallbacks(singleBreathTick); MirrorTimers.Live.unwatch(breathWatch)      // hub81
            singlePlayEnd()
            if (SingleScreen.fightNow === singleFight) SingleScreen.fightNow = { false }
            Theme.removeListener(themeChanged)
            ui.removeCallbacks(guardTick); guardReader?.stop(); guardReader = null
            ui.removeCallbacks(silenceTick)
            ArtHarvest.offState(iconArtState)
            ArtHarvest.offState(artStateLog)
            ArtHarvest.offStepDone(mapArtDone)
            // #568 / #573: NOT a stop - this host goes whenever the launcher goes to the background or the screen turns off, the only
            // times the indoor maps may build after a game; the step lets go by itself when the game starts (IndoorSchedulerStep.on)
            IndoorSchedulerStep.companionGone()
            ui.removeCallbacks(signInTick)
            NativeLogin.onTrafficSample = null
            // fix/app-contention: no host = nobody reads the walk's number (the silence check is the host's): the counters only
            MemWatch.gameWalkWanted = { false }
            SetupBridge.keyboard(false)
            ui.removeCallbacks(rootCheck)
            if (PlayModes.onChanged === sourceChanged) PlayModes.onChanged = null
            tail?.stop()
            // BottomSync: the reader's place joins this host's snapshot (if one was kept for a rebuild): the next reader goes on from there
            if (LauncherHooks.pkg != null) BottomSync.place(tail?.place(), LauncherHooks.gameStartSec)
            getSharedPreferences(GameFiles.PREFS, MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(gameRootChanged)
            GameRegion.listeners.remove(regionChanged)
            if (::loginWatch.isInitialized) loginWatch.stop()
            // HostEnds (HostsReleasedTest): the bottom-screen hitch watch's frame callback re-posted itself for ever while recording, and
            // everything this host and its views registered process-wide goes now (a replaced host was kept whole by them before)
            android.view.Choreographer.getInstance().removeFrameCallback(hitch); hitchOn = false
        } finally {
            ends.end()
        }
    }

    /**
     * OUR OWN BATTLE.NET SIGN-IN (LATER 29) on the start screen: the row (the first time one "Battle.net login" button, then
     * [gear][Login]) shows while [HomeLogin.State.showRow]: for WoW Forever from its client's start until the world (its login screen
     * writes nothing; the user's pick "Show it until you're in the world"), for GameNative only on a login screen its log proves; never
     * during a reload. Login is greyed whenever it may not type ([HomeLogin.State.canType]); the line says where a sign-in is, and the
     * row's end gives the line back unless someone else has written a newer one.
     */
    private fun loginShow() {
        if (nativePreview) return
        regionShow()                                         // the region line goes once this run reaches the world
        val s = loginWatch.state
        signInHint(s)
        // INSIDE THE ONE APP: the row only while it has something to say ([nativeRow]); a just-saved note shows once
        val native = if (LauncherHooks.pkg == null) null else nativeRow(s)
        val oneApp = LauncherHooks.pkg != null
        if (oneApp && s.realm) NativeLogin.clear(this)       // the native sign-in done: login.txt goes now at the latest (backstop)
        // the watcher's inWorld stays set for the run without root (its "back at login" needs root): out of the world = NativeLogin's
        if (if (oneApp) (native == null && loginNote == null) || !s.clientUp || (s.inWorld && !NativeLogin.outOfWorld) || reloadAt != 0L
            else !s.showRow || reloadAt != 0L) {
            startView.login = StartView.Login.NONE
            startView.loginBusy = false
            // the line back, but never over a newer one (the review: "Reloading the game's interface" must not be overwritten)
            lineBeforeLogin?.let { if (startView.line == lineWritten) startView.line = it }
            lineBeforeLogin = null; lineWritten = null
            downloadLine()
            // a start screen brought back only for the row goes with it (never during a reload, which owns the screen then)
            if (loginRevealed) { loginRevealed = false; if (reloadAt == 0L) startView.visibility = View.GONE }
            return
        }
        // the row lives on the start screen, which can be gone from an earlier client run (the review): a new run brings it back - but
        // never while the game is provably in the world (its documents are current), whatever a late log read still says
        if (startView.visibility != View.VISIBLE && !GameInput.live()) { startView.visibility = View.VISIBLE; loginRevealed = true }
        if (lineBeforeLogin == null) lineBeforeLogin = startView.line
        if (oneApp) {
            startView.login = if (loginNote != null) StartView.Login.NONE else native?.first ?: StartView.Login.NONE
            startView.loginBusy = false
            val shown = loginNote ?: native?.second ?: startView.line
            startView.line = shown; lineWritten = shown
            return
        }
        val saved = HomeLoginStore.has(this)
        startView.login = if (saved) StartView.Login.SAVED else StartView.Login.FIRST
        // greyed whenever Login may not type (a run, a queue, the authenticator, no answer yet, or the log says the game is past its
        // login screen), so a press can never type into character select or a dialog; the gear stays free
        startView.loginBusy = HomeLoginRunner.busy || !s.canType
        val line = loginNote ?: when (s.phase) {
            HomeLogin.Phase.IDLE -> when {
                s.realm || s.signingIn || (s.screen != null && !s.atLogin) -> "Signed in. Waiting for the world."
                s.atLogin -> if (saved) "The game's login screen." else "Sign in with your Battle.net login."
                saved -> "On the game's login screen? Tap Login."
                else -> "On the game's login screen? Sign in from here."
            }
            HomeLogin.Phase.RUNNING -> "Signing in."
            HomeLogin.Phase.QUEUE -> "In the login queue: ${s.queue}" + (if (s.queueAt.isNotEmpty()) " at ${s.queueAt}." else ".")
            HomeLogin.Phase.AUTH -> "Type the authenticator code on the top screen."
            HomeLogin.Phase.FAILED -> "Sign-in failed: ${s.reason}"
            HomeLogin.Phase.UNSURE -> "No answer from the game yet. Check the top screen."
        }
        startView.line = line; lineWritten = line
        // a failure shows the reason and does not retry by itself (the user's pick; the gold box itself is gone, 2026-10-05)
    }
    private var lineWritten: String? = null

    /**
     * THE LINE UNDER THE START SCREEN'S LINE (the user, 2026-11-24; BrowserLogin.startHint), inside the one app only: the Menu's Restart
     * game while the running game started the other way, else the advice to try Blizzard's page after a refusal it could fix (the same
     * test as [nativeRow]'s error line). Never during a reload, never a button, never a switch.
     */
    private fun signInHint(s: HomeLogin.State) {
        // 2026-12-13 (issue 696): Blizzard's updated agreement asked - how to accept it, under nativeRow's line; issue 704: an earlier
        // run's ask too (legalAsked), from this run's start until a run reaches its realm or the world
        if (LauncherHooks.pkg != null && reloadAt == 0L && s.legalAsked) { startView.hint = HomeLogin.LEGAL_HINT; return }
        startView.hint = if (LauncherHooks.pkg == null || reloadAt != 0L || s.realm) null else BrowserLogin.startHint(
            failed = s.clientUp && s.phase == HomeLogin.Phase.FAILED, reason = s.reason, captcha = s.captcha,
            browserOn = Settings.browserLogin || NativeLogin.browserMode, restarting = SetupBridge.restarting,
            saved = HomeLoginStore.has(this), gameUp = LauncherHooks.gameUp(), launched = BrowserLogin.launched,
            chosen = Settings.browserLogin)
    }

    /**
     * B ON THE PRESS FRAME (the user 2026-10-09, "Now, before release": the flash and the B glyph's removal came only after the screen
     * was already Home; "this can all happen at the same time, there doesnt need to be a sequence to it"). In a room whose B goes
     * through the game, the app's own reader sees the press as the game does: when the room says its B leads Home ([BLeadsHome]), the
     * disc's flash, the glyph and the room's exit all start in this frame (show: strip.homePressed) and Home takes the screen at once.
     * The game's own B still closes its window and lets the controller go; that release (rel by B) is this leave's echo (isOwnLeave).
     * Not in a fight (the capture's secure leave then, the old route) nor under any overlay (the wheels, a dialog, the bar cursor).
     */
    private fun bPressed() {
        // single screen mode: B on Home's glance (nothing of Home's own open that B closes) = straight back to the game
        if (single != null && room == Room.HOME && glanceHub && !singleHomeSub() && !shell.hostGone()) { singleGlance(false, "B"); return }
        if (room == Room.HOME || shell.hostGone()) return
        val v = shownView as? BLeadsHome ?: return
        if (fightLeave.cell != null || barSelect.open || startView.visibility == View.VISIBLE || setupView.visibility == View.VISIBLE ||
            loginPrompt.isOpen || (::pauseView.isInitialized && pauseView.isOpen) || (::radialView.isInitialized && radialView.isOpen) ||
            tradOpen() || (::dialogView.isInitialized && dialogView.visibility == View.VISIBLE) ||
            (::interactView.isInitialized && interactView.visibility == View.VISIBLE) || spellsOverlay.visibility == View.VISIBLE) return
        if (!v.bLeadsHome()) return
        LatLog.mark("b", "B -> Home on the press (${room.name})")
        Log.i("WCHOME", "B pressed in ${room.name}: its B leads Home, Home now (the game's own B closes the room behind)")
        show(Room.HOME, byB = true)
    }

    /**
     * A ROOM LEFT BY THE GAME'S OWN B, ITS LEAVE TAPS WAIT ([bPressed]): the game's B is closing the window and letting the controller
     * go right now, so the room's own close cells (one of them a toggle: Bags' bag0) must not race it. They run [B_LEAVE_MS] later or
     * at the next show(), when the rooms' own guards see the release (nothing tapped then: exactly the old echo route) - and if B did
     * not leave after all, they do the leave as any route would.
     */
    private var bLeave: (() -> Unit)? = null
    /** the room [bLeave] was made for (the room B left) */
    private var bLeaveFor: Room? = null
    private val bLeaveRun = Runnable { flushBLeave() }
    /** [entering] = show()'s room: that very room shown again inside the wait = its put-off close cells are dropped, never run against
     *  the hold it has again (RoomHandOver.dropPutOff; the user 2026-11-16, "it reopens again": 1476's bmvq 30 freed Bags' new hold) */
    private fun flushBLeave(entering: Room? = null) {
        ui.removeCallbacks(bLeaveRun)
        val f = bLeave ?: return
        val made = bLeaveFor
        bLeave = null; bLeaveFor = null
        if (made != null && entering != null && RoomHandOver.dropPutOff(handKind(made), same = made == entering)) {
            Log.i("WCHOME", "B leave of ${made.name}: dropped (the room is shown again; its close must not free its hold)")
            return
        }
        f()
    }

    /** the room [was] left for [r]: its own pending asks end now (RoomHandOver.stops), whatever the route does with its close cells */
    private fun roomStops(was: Room, r: Room) {
        for (s in RoomHandOver.stops(handKind(was), same = was == r)) when (s) {
            RoomHandOver.Stop.BAGS_TAKE -> bagsView.stopAsking()
            RoomHandOver.Stop.CHARACTER_HOLD -> characterView.stopAsking()
            RoomHandOver.Stop.SETTINGS_HOLD -> settings.pad.stopAsking()
        }
    }

    /** a room's own leave (its B, the addon's "back"): Home from that room only; after [bPressed] already went Home it is the echo */
    private fun roomLeft(r: Room) {
        if (room == r) show(Room.HOME) else flushBLeave()
    }

    /**
     * START OPENS THE PAUSE WHEEL FROM EVERY ROOM (the user 2026-10-09: "Wheel everywhere"; issue 588, 2026-11-23: the DS WoW toolbar on OR off; was: off, Start stays the
     * game's own wheel), read by the app itself (DirectPad: Start is no room's registered key any more), ONE route everywhere. An open
     * keyboard keeps Start (Chat's Send, Bags' Search key: their ownsStart); an open wheel reads Start itself (it closes); the start
     * screen / setup take it. The router's own "pause" word that follows is dropped ([START_DEDUPE_MS]).
     */
    private fun startPressed() {
        if (shell.hostGone()) return
        // MOVABLE HOME P2: Start in edit mode = Done
        if (room == Room.HOME && homeView.editing) { startReadAt = SystemClock.uptimeMillis(); homeView.editKey("PADFORWARD"); return }
        // the chat's board (the keyboard's Send, quick chat's Send; its voice page: Start is their Send): the Chat room, and Home's own chat module (the same ChatView lent)
        if ((room == Room.CHAT || (room == Room.HOME && homeView.chatModuleOn)) && chatView.ownsStart()) {
            chatView.onPad(JSONObject().put("type", "guestpad").put("id", "chat").put("k", "PADFORWARD").put("n", --directN)); return
        }
        if (room == Room.BAGS && bagsView.ownsStart()) return          // bagsView.onPadKey already had it (the unclaimed route)
        if (tradOpen() && targetRadial.ownsStart()) return              // the context wheel's pop-up (rename's Done): its own reader had it
        if (::interactView.isInitialized && interactView.ownsStart()) return   // an NPC window's keyboard: its Done (onPadKey had it)
        if (room == Room.MACROS && macrosView.ownsStart()) return      // the Macros room's keyboard: its Done (onPadKey had it)
        if (room == Room.PROFESSIONS && professionsView.ownsStart()) return   // the search's keyboard: its Search (onPadKey had it)
        if (room == Room.COLLECTIONS && collectionsView.ownsStart()) return   // the Collections search's keyboard: its Search (onPadKey had it)
        // the user relaying a player (2026-11-13: "the pause radial is appearing on the top and bottom ..."): the wheel only while a
        // CURRENT padmap of this game run says Start is ours (or a guest's); else the press is the game's alone (its own radial), and
        // with the add-ons silent Home says so (StartRoute)
        val gameStart = LauncherHooks.gameStartSec * 1000
        // the triage (2026-11-14): a bye with no hello after it is silence too (the game's Disable + ReloadUI: an older padmap says "ours")
        val docsLive = docLiveAt > 0 && docLiveAt >= gameStart && !silence.silentByBye
        val runPadmap = padmapRunAt > 0 && padmapRunAt >= gameStart
        val gameUpMs = if (gameStart > 0) System.currentTimeMillis() - gameStart else SystemClock.elapsedRealtime() - hostUpAt
        val r = StartRoute.decide(lastDpad?.want, docsLive, runPadmap, if (runPadmap) runStart else null, capHolder, gameUpMs,
            spellsOff = oursOff.any { it.startsWith("WowCompanionSpells:") })
        lastStartRoute = "${r.kind.name.lowercase()}: ${r.why}"
        if (r.kind != StartRoute.Kind.WHEEL) {
            Log.i("WCHOME", "Start: not Home's wheel (${r.why})")
            // (never over the start screen / setup / the login prompt: character select and the login are theirs)
            if (r.kind == StartRoute.Kind.NOTICE && startView.visibility != View.VISIBLE && setupView.visibility != View.VISIBLE &&
                !loginPrompt.isOpen) addonsNotice("Start with the add-ons silent")
            return
        }
        startReadAt = SystemClock.uptimeMillis()
        openPause("Start", byStart = true)
    }
    /** the user's pick 2026-11-13 ("Make it a setting toggle defaulted to our wheel"): the add-on told the app's Start-over-windows value
     *  whenever a current padmap says another (PauseOver), and at once on a change (HomeSettings' listener) */
    private var pauseOverSentAt = 0L
    /**
     * B: PET RECALL (the user, 2026-11-18: "I like the pet recall but I think we need to remove the pet smart attack, its obnoxious";
     * PetRecall, PadMap m174 / Book b68; was 2026-11-17's Smart pet, its attack half gone): the add-on holds the app's word - this
     * character's setting, and whether Home has nothing of its own open that B closes (a module full screen, the buff list, the tool, the
     * report's notice: only the fight's give-back B then) - told by padtab 39 then 36 / 37 / 0 whenever the last CURRENT padmap disagrees ([petBNow]: its
     * `pf`; null = an add-on without it, never told). Rooms, wheels, pop-ups and game windows hold the controller themselves (the router
     * stands aside in the add-on): no tell for them, so no taps on a room change
     */
    private var petBNow: PadMapModel.PetB? = null
    /** the character of the padmap [petBNow] came in (its `dpad.who`: "Name-Realm", GameUi.character's form); null = not known: no tell */
    private var petBWho: String? = null
    private var petBSent: Int? = null
    private var petBSentAt = 0L
    private fun petBTell(why: String) {
        val pf = petBNow ?: return
        val who = petBWho ?: return
        val homeFree = !homeView.bClosesSomething() && !(::reportNotice.isInitialized && reportNotice.asking)
        val want = PetRecall.want(HomeSettings.petRecall(who), pf, homeFree)
        val now = SystemClock.elapsedRealtime()
        if (!PetRecall.needsTell(want, pf, petBSent, petBSentAt, now, GameInput.live())) return
        val sent = padTabTap(PetRecall.cells(want))
        if (sent) { petBSent = want; petBSentAt = now }
        val w = when (want) { PetRecall.ON -> "on"; PetRecall.BUSY -> "on (Home busy: the fight's give-back B only)"; else -> "off" }
        Log.i("WCHOME", "pet recall: $w told ($why)${if (sent) "" else ": not sent"}")
    }
    private fun pauseOverTell(m: PadMapModel.Map?, why: String) {
        val game = HomeSettings.pauseOverGame
        if (m == null || !PauseOver.needsTell(game, m.start, PauseOver.knows(m.version), pauseOverSentAt, SystemClock.elapsedRealtime())) return
        val sent = padTabTap(PauseOver.cells(game))
        if (sent) pauseOverSentAt = SystemClock.elapsedRealtime()
        Log.i("WCHOME", "start over game windows: ${if (game) "game's wheel" else "our wheel"} told ($why)${if (sent) "" else ": not sent"}")
    }
    /** issue 453: the last current padmap's tag, and whether the PC's add-ons were last seen older (one WCSETUP line per change) */
    private var lastPadMapV: String? = null
    private var desktopOlderSaid: Boolean? = null
    private fun desktopOlderCheck() {
        val older = DesktopAddons.older(PlayGate.streamingNow(), lastPadMapV, CastStripModel.Live.bar?.version)
        if (older == desktopOlderSaid) return
        desktopOlderSaid = older
        if (older) Log.i("WCSETUP", DesktopAddons.line(lastPadMapV, CastStripModel.Live.bar?.version))
        else if (PlayGate.streamingNow()) Log.i("WCSETUP", "streaming: the PC's add-ons are not older than the Thor's")
        if (::spellsOverlay.isInitialized) spellsOverlay.invalidate()
    }
    /** StartRoute: the last current document's wall time; the last padmap of this game run's wall time and its Start state (0 = none) */
    private var docLiveAt = 0L
    private var padmapRunAt = 0L
    private var runStart: PadMapModel.StartState? = null
    /** a replayed document stamped [gt] (`_gt`, ms into the year) was written after this game run started */
    private fun padmapOfThisRun(gt: Long): Boolean {
        if (gt < 0) return false
        val start = LauncherHooks.gameStartSec * 1000
        val sinceStart = if (start > 0) System.currentTimeMillis() - start else SystemClock.elapsedRealtime() - hostUpAt
        val age = GameInput.wallYearMs() - gt
        return age in 0..(sinceStart + 5_000L)
    }
    /** the last Start press's route, for the problem report */
    private var lastStartRoute = "no Start press yet"

    /** the pause wheel over the room on show (Start, or the bar's swirl): one route */
    private fun openPause(why: String, byStart: Boolean) {
        if (::radialView.isInitialized && radialView.isOpen) return
        if (::pauseView.isInitialized && pauseView.isOpen) return       // its own reader closes it
        if (tradOpen()) return
        if (startView.visibility == View.VISIBLE || setupView.visibility == View.VISIBLE || loginPrompt.isOpen) return
        Log.i("WCHOME", "pause: the wheel over ${room.name} ($why)")
        if (room == Room.HOME) partyLeaveHome("the pause wheel")          // the user's ruling: the wheel takes the controller: Party mode off
        roomMotionEnd()                                              // a room still moving lands first: the wheel moves it itself
        // a reverse still playing: stopped, and the open goes on from where the panels are (no jump)
        val from = if (pauseBack?.isRunning == true) slideT else 0f
        pauseBack?.cancel(); pauseBack = null
        pauseView.open(from, byStart)
        singleSync("the pause wheel")
    }
    /** the reverse running (a Start meanwhile cancels it and the open goes on from [slideT]) */
    private var pauseBack: android.animation.ValueAnimator? = null
    private var slideT = 0f

    /** Home's panels, the bar and the room on show, at [t] of the pause wheel's open (0 = at rest) */
    /** LB alone held now (CastView's reader); fix/lbrb-wheels: the friendly bumper alone (RB while the game swaps its target bumpers) */
    private var lbAloneNow = false
    /** fix/lbrb-wheels: the bumpers as CastView last said (each alone of the triggers), for a swap that changes while one is held */
    private var shLb = false
    private var shRb = false
    /** the LB picture shows while LB alone is held and nothing else has the screen: only in the world (1.0.19: never over the start-up
     *  screens), and only once the class wheel is closed and covered (1.0.20: they take turns, HomeView.classBusy).
     *  fix/lb-home-only (the user 2026-11-19: "Pressing LB in menus like the auction house shows the party selected. That should only
     *  appear on the home menu"): Home must be in front - the class wheel's own gate ([overlayUp]: an Interact window (AH, vendor, mail,
     *  bank, trainer, loot), a dialog, the spells pop-up, a wheel, the keyboard tool, the bar cursor, Home's full-screen chat / map).
     *  A room or one of those coming up while LB is held drops the picture at once (no fade); what the room does with LB is its own */
    private fun lbEval() {
        val free = room == Room.HOME && !holdTalk.takesPad && !overlayUp() && !tradOpen() &&
            // 1.0.21 (the user, streaming: "when I press L it didnt show the party member targetor"): GameLife only knows the Thor's own
            // game; a live add-on stream (Local or Streaming) counts too
            (GameLife.worldNow || GameInput.live(System.currentTimeMillis())) && (!::chooserPanel.isInitialized || chooserPanel.visibility != View.VISIBLE) && !homeView.classBusy()
        if (lbView.isShown2 && LbPartyView.dropNow(room == Room.HOME, overlayUp() || tradOpen())) {
            lbView.drop()
            // Home's sides back at once, unless the pause wheel / target radial now owns that slide
            if (!pauseView.isOpen && !tradOpen()) homeView.pauseSlide(0f, LbPartyView.SIDE_PX)
            return
        }
        lbView.lb(lbAloneNow && free)
        ui.removeCallbacks(lbWatch)
        if (lbView.isShown2) ui.postDelayed(lbWatch, LB_WATCH_MS)
    }
    /** while the picture is up, Home's cover is looked at again (a room / window opening while LB is held has no shoulder change) */
    private val lbWatch = Runnable { if (!shell.hostGone() && ::lbView.isInitialized) lbEval() }
    private val LB_WATCH_MS = 100L
    /** P2: edit mode opens after the room's slide to Home has landed (the room motion's own time and a frame) */
    private val EDIT_AFTER_SLIDE_MS = Motion.MODULE_OPEN + 60L

    /** b-radial-exclusive: another overlay is up over Home (the class wheel's gate, CastView.overlayOpen; the LB picture's too) */
    private fun overlayUp(): Boolean =
        radialView.isOpen || (::pauseView.isInitialized && pauseView.isOpen) || homeView.toolWanted() || (room == Room.HOME && homeView.editing) ||
            setupView.visibility == View.VISIBLE || loginPrompt.isOpen || barSelect.open ||
            (::dialogView.isInitialized && dialogView.covers()) ||
            (::interactView.isInitialized && interactView.visibility == View.VISIBLE) || spellsOverlay.visibility == View.VISIBLE ||
            (room == Room.HOME && homeView.flow.screen.full.let { it == HomeModule.CHAT || it == HomeModule.MAP })

    /** feat/pause-power: the pause menu pushes Home's controller up (set at its open); the target radial keeps it (set at its open) */
    private var slideBarsUp = false
    private fun pauseSlideAll(t: Float) {
        homeView.pauseSlide(t, barsUp = slideBarsUp)
        // THE ROOM STEPS BACK (the user 2026-10-09: "the Pause screen needs to be pushing the other menus off screen"; UI Art's motion:
        // a full-screen room does not slide - alpha 1 -> 0 and scale 1 -> 0.96 about its centre over the first half of the open,
        // FastOutLinearIn; t = 0 puts it back at once). Home keeps its own slide-off (separate panels)
        shownView?.takeIf { it !== homeView }?.let { v ->
            val p = (t / (UiKit.PAUSE_OPEN_MS / 2f)).coerceIn(0f, 1f)
            val e = roomExit.getInterpolation(p)
            v.alpha = 1f - e; v.scaleX = 1f - 0.04f * e; v.scaleY = 1f - 0.04f * e
        }
        // test40 (the user: "Cycling on the pause wheel still has the problem from before where the rooms flash through the background.
        // Maybe to fix this we should slide the rooms down out of view"): the rooms' bar slides DOWN off the screen over the open (the
        // room's own exit curve) and stays down while the pause is up, the D-pad bar rising over where it was; on the close it comes back
        // up with the hub's glide ([stripBack], set by the close), so nothing of it is left behind the wheel to show through
        if (pauseView.isOpen || tradOpen()) {
            stripBack?.cancel()
            strip.translationY = (strip.height + 4f) * roomExit.getInterpolation((t / UiKit.PAUSE_OPEN_MS).coerceIn(0f, 1f))
        } else if (stripBack?.isRunning != true) strip.translationY = 0f
    }

    /** the rooms' bar's way back up on a pause close (the hub's glide), and its curve (the room's enter: LinearOutSlowIn) */
    private var stripBack: android.animation.ValueAnimator? = null
    private val stripIn = android.view.animation.PathInterpolator(0f, 0f, 0.2f, 1f)

    // ---------------------------------------------------------------- THE CHAT ROOM'S GLIDE (b-chat-slide)
    // The user's pick: chat going full screen from Home and back should move like the map's morph. Home's chat pane opens the Chat
    // ROOM (HomeView.ChatPane's tap), a room switch that used to swap at once. Now the room's view (laid out once, full size, as it
    // always is) is DRAWN scaled down into the pane's box and grows with the box to the frame (a view transform, no layout), cut to
    // a rounded window, on the map's time and curve
    // (Motion.MODULE_OPEN / MODULE_CLOSE, Motion.curve), over a picture of Home taken as it leaves (its map and bars go back to
    // their rooms then); back Home it shrinks onto the pane while Home comes in under it. No layout during the glide: an outline
    // and alphas only (a requestLayout per frame was what made the combat switch lag the game).
    private var chatGlideAnim: android.animation.ValueAnimator? = null
    private val chatGlideBox = android.graphics.RectF()
    private var chatGlidePic: android.widget.ImageView? = null
    private var chatGlideBmp: android.graphics.Bitmap? = null
    /** Home's chat pane, the picture that GROWS (Thor batch5), over the room until the hand-over */
    private var chatGlidePane: android.widget.ImageView? = null
    private val chatGlidePaneBox = android.graphics.RectF()
    /** a rounded window [box] in the view's own px (the corner as round on screen at every scale of the glide); empty = all of it */
    private class GlideClip(val box: android.graphics.RectF) : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, o: android.graphics.Outline) {
            val b = box
            if (b.isEmpty) o.setRect(0, 0, v.width, v.height)
            else o.setRoundRect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt(), UiKit.MODULE_R / v.scaleX.coerceAtLeast(0.05f))
        }
    }
    private val chatGlideOutline = GlideClip(chatGlideBox)
    private val chatGlidePaneOutline = GlideClip(chatGlidePaneBox)

    /**
     * [v] ([w] x [h] of its own px, laid out at its host's 0,0 + [ox], [oy]) drawn into the box [bl]..[bb] (host px): ONE scale (text
     * keeps its shape) just big enough to fill the box, its bottom-left on the box's; [clip] gets the box mapped back into [v]'s px
     */
    private fun glideInto(v: View, clip: android.graphics.RectF, w: Float, h: Float, ox: Float, oy: Float,
                          bl: Float, bt: Float, br: Float, bb: Float) {
        val sc = maxOf((br - bl) / w, (bb - bt) / h).coerceAtLeast(0.05f)
        val tx = bl; val ty = bb - h * sc
        v.scaleX = sc; v.scaleY = sc
        v.translationX = tx - ox; v.translationY = ty - oy
        clip.set((bl - tx) / sc, (bt - ty) / sc, (br - tx) / sc, (bb - ty) / sc)
        v.invalidateOutline()
    }

    /** Home as it looks now, drawn into one kept bitmap (null when it cannot be) */
    private fun homeShot(): android.graphics.Bitmap? = viewShot(homeView)

    /** [v] as it looks now, drawn into the one kept bitmap (the chat glide and the rooms' motion never run at once) */
    private fun viewShot(v: View): android.graphics.Bitmap? = try {
        val w = v.width; val h = v.height
        if (w <= 0 || h <= 0) null else {
            val b = chatGlideBmp?.takeIf { it.width == w && it.height == h && !it.isRecycled }
                ?: android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also { chatGlideBmp = it }
            b.eraseColor(Theme.ink)
            v.draw(android.graphics.Canvas(b))
            b
        }
    } catch (t: Throwable) { Log.i("WCHOME", "room motion: no picture of the room left (${t.message})"); null }

    // ---------------------------------------------------------------- THE ROOMS' OPEN / CLOSE MOTION (f-room-animations)
    // The user after the Thor test (15 Oct): "I want it to slide up from the bottom, and then when pressing B, the home slides back
    // in from the top. if a room is currently selected, a new room should slide in from the side (directionally compared to where the
    // current room is in) the sliding in/out should not slide over top the rooms but rather push them off the screen (same with the
    // home)". So every room change is a PUSH: the two pages move together as one strip, edge to edge, no overlap, no fade:
    //  - Home -> a room: the room rises from the bottom edge and pushes Home up off the top (Motion.MODULE_OPEN);
    //  - a room -> Home (B, the disc): Home comes down from the top and pushes the room down off the bottom (MODULE_CLOSE);
    //  - a room -> another: sideways, by their places on the bottom bar ([barOrder]): one to the RIGHT comes in from the right and
    //    pushes the current one off to the left, and the other way round.
    // One curve (Motion.curve). Home leaving is a picture of Home (its map and bars go back to their rooms the moment it is left);
    // a room leaving draws itself. Translation only on hardware layers: no layout per frame. The chat's glide and the map's morph
    // keep their own motion; a room change or the pause wheel lands a motion still running.
    private var roomAnim: android.animation.ValueAnimator? = null
    private var roomAnimPic: android.widget.ImageView? = null
    private var roomAnimViews: List<View> = emptyList()
    /** fix round 2: the Home page clipped to its frame for the push (the picture or the incoming Home view; null = none) */
    private var roomAnimClipped: View? = null

    /** a room's place on the bottom bar, left to right (the bar's ORDER since movable Home P4, the layout record's: RoomBar; Home's disc
     *  in the middle). Chat has no place on the bar: it counts right after the bar room it follows in Room's order (Controller); a room
     *  hidden from the bar (1518 build 2) right after the visible room it follows. The record's whole order and hidden rooms: edit mode
     *  saves as it goes, so they are what the bar shows (the Strip's own list holds only the rooms drawn) */
    private fun barOrder(r: Room): Int = RoomBar.position(r, HomeSettings.layout.rooms, HomeSettings.layout.hidden)

    /**
     * MOVABLE HOME P4: the room bar follows the active record (another character's, Save, a reset) - its order glides (MODULE_OPEN); edit
     * mode drives it from its draft meanwhile (HomeView.roomBar) - and the XP track's place ([trackSync]).
     */
    private fun roomBarSync() {
        if (!homeView.editing) strip.showOrder(RoomBar.shown(HomeSettings.layout), Motion.MODULE_OPEN)
        trackSync()
    }

    /**
     * THE XP TRACK ON HOME (the record's XP bar; SPEC section 8): hidden only on Home, only while edit mode is not live (its ribbon is the
     * track's place). Home's frame takes the 34 px and the track slides away under the rooms' row on the same motion; leaving Home it
     * comes back with the room's push (MODULE_OPEN), coming Home it goes with it (MODULE_CLOSE).
     */
    private fun trackSync() {
        if (!::strip.isInitialized || !::homeView.isInitialized) return
        val hide = room == Room.HOME && !HomeSettings.layout.xpBar && !homeView.editing
        val ms = if (room == Room.HOME) Motion.MODULE_CLOSE else Motion.MODULE_OPEN
        strip.trackShown(!hide, ms)
        homeView.trackInset(if (hide) 0 else Strip.TRACKS, animate = room == Room.HOME, ms = ms)
        // the room's combat cue and the game-menu lock cover the frame shown: Home's, lower with the track hidden
        val m = if (hide) 0 else Strip.TRACKS
        for (v in listOf<View?>(if (::roomCue.isInitialized) roomCue else null, if (::gameMenuLock.isInitialized) gameMenuLock else null)) {
            val lp = v?.layoutParams as? FrameLayout.LayoutParams ?: continue
            if (lp.bottomMargin != m) { lp.bottomMargin = m; v.layoutParams = lp }
        }
    }

    private fun roomMotionStart(incoming: View, outgoing: View, from: Room, to: Room, outPicture: android.graphics.Bitmap?) {
        val leavingHome = from == Room.HOME
        if (leavingHome && outPicture == null) return              // no picture of Home: the old swap
        val w = content.width.toFloat(); val h = content.height.toFloat()
        if (w <= 0f || h <= 0f) return
        // movable Home fix round 2 (P4): Home is the content's height (it reaches under the XP track), its FRAME ends at the track's top
        // (trackInsetNow = Strip.TRACKS while the track shows). A push to / from Home moves by that frame and Home's moving page is
        // clipped to it, so Home's foot meets the room's top edge to edge as in 1514 (never 34 px of Home's ink between them)
        val homeFrame = ((homeView.height.takeIf { it > 0 } ?: content.height) - homeView.trackInsetNow).coerceAtLeast(1)
        val vh = if (leavingHome || to == Room.HOME) homeFrame.toFloat() else h
        // where the incoming page starts (the outgoing one ends the opposite way: they move as one strip)
        val (sx, sy) = when {
            leavingHome -> 0f to vh                                 // up from the bottom edge
            to == Room.HOME -> 0f to -vh                            // down from the top edge
            barOrder(to) > barOrder(from) -> w to 0f                // a room to the right: in from the right
            else -> -w to 0f
        }
        val pic = if (leavingHome) android.widget.ImageView(this).apply {
            setImageBitmap(outPicture); scaleType = android.widget.ImageView.ScaleType.MATRIX
        }.also { content.addView(it, content.indexOfChild(incoming), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) }
        else null
        roomAnimPic = pic
        val homeMoving: View? = if (leavingHome) pic else if (to == Room.HOME) incoming else null
        if (homeView.trackInsetNow > 0) homeMoving?.clipBounds = android.graphics.Rect(0, 0, content.width, homeFrame)
        roomAnimClipped = homeMoving
        val leaving: View = pic ?: outgoing.also { it.visibility = View.VISIBLE }     // a room leaving draws itself until it is off
        roomAnimViews = listOfNotNull(incoming, if (pic == null) outgoing else null)
        val baseX = if (pic != null) outgoing.left.toFloat() else 0f
        val baseY = if (pic != null) outgoing.top.toFloat() else 0f
        for (v in listOf(incoming, leaving)) v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        fun at(k: Float) {
            incoming.translationX = sx * (1f - k); incoming.translationY = sy * (1f - k)
            leaving.translationX = baseX - sx * k; leaving.translationY = baseY - sy * k
        }
        at(0f)
        roomAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (to == Room.HOME) Motion.MODULE_CLOSE else Motion.MODULE_OPEN
            interpolator = Motion.curve()
            addUpdateListener { a -> at(a.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { if (roomAnim === a) roomMotionEnd() }
            })
            start()
        }
    }

    /** the motion over (or cut short): the picture goes, every view moved is whole again, and only the room on show stays up */
    private fun roomMotionEnd() {
        val a = roomAnim ?: return
        roomAnim = null
        a.cancel()
        roomAnimPic?.let { content.removeView(it) }
        roomAnimPic = null
        roomAnimClipped?.clipBounds = null                                // fix round 2: Home whole again (its frame's clip was the push's)
        roomAnimClipped = null
        for (v in roomAnimViews) {
            v.translationX = 0f; v.translationY = 0f
            v.setLayerType(View.LAYER_TYPE_NONE, null)
            if (v !== shownView) v.visibility = View.GONE
        }
        roomAnimViews = emptyList()
        if (room == Room.HOME) homeView.fightRise()                       // landed in a fight: its motion now, as on Home
    }

    /** [opening]: from the pane's box ([pane], Home's px) to the frame over Home's [picture]; else from the frame onto the pane */
    private fun chatGlideStart(opening: Boolean, pane: android.graphics.RectF, picture: android.graphics.Bitmap?) {
        // the room's full size: its own, or (never laid out yet: the first open) the content's it fills less its margins (P4: every room
        // ends at the XP track's top, bottomMargin = Strip.TRACKS: the content is that much taller than the room)
        val lp = chatView.layoutParams as? ViewGroup.MarginLayoutParams
        val fw = (chatView.width.takeIf { it > 0 } ?: (content.width - (lp?.let { it.leftMargin + it.rightMargin } ?: 0))).toFloat()
        val fh = (chatView.height.takeIf { it > 0 } ?: (content.height - (lp?.let { it.topMargin + it.bottomMargin } ?: 0))).toFloat()
        if (fw <= 0f || fh <= 0f) return
        val cx = chatView.left.toFloat(); val cy = chatView.top.toFloat()
        // everything below in CONTENT px: the pane's box, and the frame the room fills
        val p = android.graphics.RectF(pane).apply { offset(homeView.left.toFloat(), homeView.top.toFloat()) }
        val pw = pane.width().toInt(); val ph = pane.height().toInt()
        val paneBmp = homeView.chatPanePicture(pw, ph)
        val pic = picture?.let { bmp ->
            android.widget.ImageView(this).apply {
                setImageBitmap(bmp); scaleType = android.widget.ImageView.ScaleType.MATRIX
                translationX = homeView.left.toFloat(); translationY = homeView.top.toFloat()
            }.also { content.addView(it, content.indexOfChild(chatView), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) }
        }
        chatGlidePic = pic
        // THE PANE ITSELF GROWS (Thor batch5, the user: "it looks like a new window is popping up and then growing instead of that chat
        // window growing"): Home's chat pane as it looks, over the room, in the same gliding box; the room is under it from the
        // first frame and shows only as the pane hands over, between HAND_FROM and HAND_TO of the way (back Home: the reverse)
        val paneV = paneBmp?.let { bmp ->
            android.widget.ImageView(this).apply {
                setImageBitmap(bmp); scaleType = android.widget.ImageView.ScaleType.MATRIX
                pivotX = 0f; pivotY = 0f
                outlineProvider = chatGlidePaneOutline; clipToOutline = true
            }.also { content.addView(it, content.indexOfChild(chatView) + 1, FrameLayout.LayoutParams(bmp.width, bmp.height)) }
        }
        chatGlidePane = paneV
        chatView.visibility = View.VISIBLE                         // back Home the room's view stays up, over Home, until it lands
        chatView.outlineProvider = chatGlideOutline
        chatView.clipToOutline = true
        val ms = if (opening) Motion.MODULE_OPEN else Motion.MODULE_CLOSE
        val fade = HomeView.FADE_MS
        chatView.pivotX = 0f; chatView.pivotY = 0f
        fun at(k: Float, t: Float) {
            val g = if (opening) k else 1f - k
            // the box at g, content px: the pane's box at 0, the room's frame at 1
            val bl = p.left + (cx - p.left) * g; val bt = p.top + (cy - p.top) * g
            val br = p.right + (cx + fw - p.right) * g; val bb = p.bottom + (cy + fh - p.bottom) * g
            // THE CONTENTS GROW WITH THE BOX (Thor batch4): the room and the pane each drawn into the box at one scale, bottom-left
            // on the box's (the type bar and the newest lines), cut to the box: a view transform, no layout
            glideInto(chatView, chatGlideBox, fw, fh, cx, cy, bl, bt, br, bb)
            if (paneV != null) glideInto(paneV, chatGlidePaneBox, pw.toFloat(), ph.toFloat(), 0f, 0f, bl, bt, br, bb)
            // the hand-over: the pane's picture leaves as the box nears the frame (and comes back as it nears the pane)
            val hand = ((g - HAND_FROM) / (HAND_TO - HAND_FROM)).coerceIn(0f, 1f)
            paneV?.alpha = 1f - hand * hand * (3f - 2f * hand)
            // the room's message bar (the pane has none) slides up into place over the glide's last part, the log's lines riding up
            // with it; back Home it slides down out of the box first, so the room's lines meet the pane's where they stand (Thor batch7)
            val bar = ((g - BAR_FROM) / (1f - BAR_FROM)).coerceIn(0f, 1f)
            chatView.glideBar(bar * bar * (3f - 2f * bar))
            if (opening) {
                // Home's other parts (its picture) fade over the first FADE ms, as Home's own do; without the pane's picture the
                // room comes in inside its box meanwhile (the old way)
                chatView.alpha = if (paneV != null) 1f else (t / fade).coerceIn(0f, 1f)
                pic?.alpha = 1f - (t / fade).coerceIn(0f, 1f)
            } else {
                // the box lands on the pane (its picture whole by then): Home comes in under it over the last FADE ms
                val inK = ((t - (ms - fade)) / fade).coerceIn(0f, 1f)
                chatView.alpha = 1f - inK
                homeView.alpha = inK
            }
        }
        at(0f, 0f)
        chatGlideAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = Motion.curve()
            addUpdateListener { a -> at(a.animatedValue as Float, a.animatedFraction * ms) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { if (chatGlideAnim === a) chatGlideEnd() }
            })
            start()
        }
    }

    /** the glide over: the picture goes, the room's view whole again (shown only while the Chat room is) */
    private fun chatGlideEnd() {
        val a = chatGlideAnim ?: return
        chatGlideAnim = null
        a.cancel()
        chatGlidePic?.let { content.removeView(it) }
        chatGlidePic = null
        chatGlidePane?.let { content.removeView(it) }
        chatGlidePane = null
        chatGlidePaneBox.setEmpty()
        chatGlideBox.setEmpty()
        chatView.clipToOutline = false
        chatView.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        chatView.alpha = 1f
        chatView.glideBar(1f)
        chatView.scaleX = 1f; chatView.scaleY = 1f
        chatView.translationX = 0f; chatView.translationY = 0f
        homeView.alpha = 1f
        chatView.visibility = if (room == Room.CHAT) View.VISIBLE else View.GONE
        if (room == Room.HOME) homeView.fightRise()
    }

    /** the pane's picture hands over to the room between these two points of the glide's way (0 = the pane's box, 1 = the frame) */
    private val HAND_FROM = 0.35f
    private val HAND_TO = 0.8f
    /** the room's message bar rises into place from this point of the way to the frame (Thor batch7) */
    private val BAR_FROM = 0.45f

    private var startReadAt = 0L
    /** the room's view on show (the pause wheel makes it step back) */
    private var shownView: View? = null
    private val roomExit = android.view.animation.PathInterpolator(0.4f, 0f, 1f, 1f)      // FastOutLinearIn (UI Art)
    private var startToldWant: Boolean? = null
    /** qact 36 = Start to the rooms (our wheel), 35 = Start to the game (Quests q35); answered by guestack {op "start"} */
    private fun startTell(rooms: Boolean) {
        val sent = TapBridge.tap(this, questsPad, "qact", if (rooms) 36 else 35) { why -> Log.i("WCHOME", "start: told refused ($why)") }
        Log.i("WCHOME", "start: rooms' Start -> ${if (rooms) "our wheel" else "the game"} ${if (sent) "told" else "NOT told (no q35 yet)"}")
        if (sent) startToldWant = rooms
    }

    /**
     * THE KEY SWEEP'S TRIGGER (Quests' pad10c probe; the user: "the sweep only on your word"): ONE broadcast from the PC, sent only when
     * tracking relays the user's "sweep" - `adb shell am broadcast -a app.dsforever.companion.KEYSWEEP -p app.dsforever.companion`.
     * The sweep presses only Quests' test keys (CTRL-SHIFT row keys alone, the keytest row's columns), which do nothing in the game;
     * live keys stay off (TapBridge.KEYS_ON). Inside the launcher only. HostEnds (feat/bottom-sync): once per HOST, taken off at its end -
     * it was once per app life, so the first host's receiver held that host for good and, the host gone, answered nobody's sweep
     */
    private fun sweepTrigger() {
        if (sweepMine) return
        sweepMine = true
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: android.content.Intent) {
                if (i.action != SWEEP_ACTION || shell.hostGone()) return
                Log.i("WCHOME", "keys: sweep asked (the user's word)")
                TapBridge.keySweep(this@CompanionHost, questsPad, 300L) { res -> Log.i("WCHOME", "keys: sweep $res") }
            }
        }
        val f = android.content.IntentFilter(SWEEP_ACTION)
        if (android.os.Build.VERSION.SDK_INT >= 33) applicationContext.registerReceiver(r, f, Context.RECEIVER_EXPORTED)
        else applicationContext.registerReceiver(r, f)
        // HostEnds: the application's receiver list held this host (and through it every room) for good
        ends.add { runCatching { applicationContext.unregisterReceiver(r) } }
    }
    private var sweepMine = false

    /**
     * THE ROW INSIDE THE ONE APP, ONLY WHEN NEEDED (the user 2026-10-08: "It still shows battle.net login on the bottom screen. How can
     * we make that make more sense contextually when its needed"; the pick "Only when needed"). The game signs in by itself from the
     * private login.txt (NativeLogin); nothing is ever typed. null = no row (character select, the world, after a sign-in, or a saved
     * login whose game has not reached its login screen yet). The saved login is changed in Settings.
     */
    /** issue 710: Blizzard's page's row after a refusal other than BLZ51914400 (BrowserLogin.pageFailedLine), or null */
    private fun pageFailedRow(s: HomeLogin.State): String? =
        BrowserLogin.pageFailedLine(s.phase == HomeLogin.Phase.FAILED, s.reason, SetupBridge.restarting)

    // issue 710's row (pageFailedRow) worked out once per call
    private fun nativeRow(s: HomeLogin.State): Pair<StartView.Login, String>? = pageFailedRow(s).let { pageFailed -> when {
        s.realm -> null
        // 2026-12-13 (issue 696, a Reddit report): the agreement Blizzard asks for - its page loads blank in the game - is accepted
        // in the Battle.net app or at battle.net (confirmed by the player); said here, the hint under it says how
        // issue 704: kept between client runs (the game's log says it late, and a restart used to drop it)
        s.legalAsked -> StartView.Login.NONE to HomeLogin.LEGAL_LINE
        // the user, 2026-11-18: a BLZ51914400 refusal offers Browser login (one button: it turns it on and restarts the game); issue 569:
        // a captcha that ran out of time (325) too. Issue 237: asked BEFORE NativeLogin.pastLogin - a download's traffic can set that
        // with the game still at its login screen (1.0.37 / 1.0.38), and the game's refusal itself says it is back there
        BrowserLogin.offer(s.phase == HomeLogin.Phase.FAILED, s.reason, Settings.browserLogin || NativeLogin.browserMode, SetupBridge.restarting,
            s.captcha) -> StartView.Login.BROWSER to BrowserLogin.offerLine(s.reason, s.captcha)
        // the user, 2026-11-24: any OTHER refusal Blizzard's page could fix shows the error, and the advice under it (signInHint) - no
        // button, nothing switched; asked before NativeLogin.pastLogin for the same reason as the offer
        BrowserLogin.advise(s.phase == HomeLogin.Phase.FAILED, s.reason, Settings.browserLogin || NativeLogin.browserMode,
            SetupBridge.restarting, s.captcha, HomeLoginStore.has(this)) -> StartView.Login.NONE to BrowserLogin.failedLine(s.reason)
        // issue 707: Blizzard's game server turned a good sign-in away (309): no sign-in way helps, so no advice - try again later
        // (signInHint); asked before NativeLogin.pastLogin for the same reason as the offer
        BrowserLogin.serverRefusal(s.phase == HomeLogin.Phase.FAILED, s.reason, SetupBridge.restarting) ->
            StartView.Login.NONE to BrowserLogin.serverLine(s.reason)
        // issue 710: Blizzard's page was used and the game still said BLZ51914400 - the start screen sat on "Waiting for the game";
        // now the refusal and "try again later" (signInHint). Asked before NativeLogin.pastLogin for the same reason as the offer
        BrowserLogin.pageRefusal(s.phase == HomeLogin.Phase.FAILED, s.reason, Settings.browserLogin || NativeLogin.browserMode,
            SetupBridge.restarting) -> StartView.Login.NONE to BrowserLogin.PAGE_14400_LINE
        // issue 710: on Blizzard's page any other refusal shows the game's own reason instead of nothing; asked before
        // NativeLogin.pastLogin for the same reason as the BLZ51914400 row above
        NativeLogin.browserMode && pageFailed != null -> StartView.Login.NONE to pageFailed
        NativeLogin.pastLogin -> null
        // browser login: no saved-login row (the sign-in is Blizzard's page on this screen, BattleNetBrowserLogin)
        NativeLogin.browserMode -> null
        // 2026-11-07 (the user: "the sign in prompts are still appearing ... if I dont push anything fast enough"): no authenticator,
        // failure or "not signed in yet" lines either - account select read as "not signed in"; the Menu and Keyboard are the way
        !HomeLoginStore.has(this) -> StartView.Login.FIRST to "Save it once and the game signs in by itself."
        HomeLogin.signingIn(NativeLogin.firstReadAt > 0L, NativeLogin.active, s.phase) -> StartView.Login.NONE to "Signing in…"
        else -> null
    } }
    private var loginRevealed = false

    /**
     * issue #215 (diagnostics only, 1.0.27: the bottom screen "just a background graphic" while the game downloaded past its login
     * screen): what is on show, for NativeLogin's busy-minute line and the report's "Bottom screen when the report page opened" line - the start screen and its line (the app's own words), or the room
     * behind it and whether any current document came. Main thread.
     */
    private fun bottomState(atReport: Boolean = false): String {
        if (!::startView.isInitialized) return "not up yet"
        fun shown(v: View?) = v != null && v.visibility == View.VISIBLE
        val start = if (shown(startView)) "start screen '${startView.line}' (row ${startView.login.name.lowercase()}${if (loginRevealed) ", for the row" else ""}" +
            "${if (startView.addonsShown) ", the add-ons' word shown${if (startHow) " with How" else ""}" else ""}" +
            "${startView.hint?.let { ", under it '$it'" } ?: ""})"
            else "no start screen${if (reloadAt != 0L) " (reload)" else ""}"
        val over = buildList {
            if (::setupView.isInitialized && shown(setupView)) add("setup")
            if (::setupPanel.isInitialized && shown(setupPanel)) add("setup pop-up")
            if (::chooserPanel.isInitialized && shown(chooserPanel)) add("chooser")
            if (::loginPrompt.isInitialized && loginPrompt.isOpen) add("login prompt")
        }
        // issue #231 (review): at report time, with no document yet, the reader's state NOW (the silence line's is from 2 min in)
        val docs = AddonSilence.atReport(docFlowSeen, if (atReport && !docFlowSeen) readerDetail() else null)
        val setup = if (atReport) "; ${runCatching { LauncherSetup.reportLine(this) }.getOrDefault("add-on setup: ?")}; Start $lastStartRoute" else ""
        // the triage (2026-11-14): this game run's silence (documents "seen" may be an earlier run's)
        val now = System.currentTimeMillis()
        val quiet = if (silence.silent) "; add-ons silent ${GameLife.minutes(silence.silentMs(now))} (since ${silence.clock.words}" +
            "${if (worldMem.inWorld) ", the game's memory says the world" else ""}${if (NativeLogin.trafficQuiet) ", its traffic quiet" else ""}${if (NativeLogin.outOfWorld) ", out of the world since a logout or a disconnect${if (NativeLogin.outOfWorldHold) "" else " (its traffic back)"}" else ""})" else ""
        return "$start; room ${room.name.lowercase()}; documents ${if (docFlowSeen) "seen" else "none yet"}$docs$quiet" +
            (if (over.isEmpty()) "" else "; over it: ${over.joinToString()}") + setup
    }

    /** issue #132 (the user's pick 2026-11-12): the plain waiting line says "Game downloading" while the game fetches its files */
    private fun downloadLine() {
        if (!::startView.isInitialized) return
        val l = PreLoginTraffic.waitingLine(startView.line, NativeLogin.downloading)
        if (l != startView.line) { startView.line = l; startView.invalidate() }
    }

    /**
     * OUT OF THE WORLD, STILL SIGNED IN ([HomeLogin.State.away]: character select after a logout, measured 2026-10-06 - the bottom
     * screen kept the world it left): the start screen instead, the user's pick ("show a waiting screen there"). The next current
     * document hides it ([handleMessage]'s rule); never during a reload or the setup, never while the game's documents are current.
     */
    /**
     * THE LOGOUT WORD (Hub hub6, the user 2026-10-06: "I tested logging out and the bottom screen still looks like its in game"): the
     * add-on's "bye" at PLAYER_LOGOUT, flushed at once, so the start screen comes ~1 s after the world closes instead of after
     * [awayShow]'s 30 s of silence (which stays for disconnects). Not during the app's own reload (a /reload fires PLAYER_LOGOUT too)
     * or the setup; the next current document hides it again ([handleMessage]'s rule).
     */
    /**
     * ROOT REFUSED OR ASKED, SAID ON THE START SCREEN (the share's fresh test 2026-10-06; the user: "Both: SETUP line + app message"):
     * while the start screen waits for a game that is not live, [HomeRoot] is asked every 5 s (every 30 s once root is ours); a saved
     * Deny or a waiting Magisk prompt replaces the plain waiting line, and root granted gives it back. Never over another line (the
     * sign-in row's, a reload's, the waiting-for-the-world line).
     */
    private val rootCheck = object : Runnable {
        override fun run() {
            if (shell.hostGone()) return
            if (startView.visibility == View.VISIBLE && !GameInput.live()) HomeRoot.check { st ->
                ui.post {
                    // root came back after a refusal or a waiting prompt: the setup check that ran without it runs again (the share's
                    // fresh test: the Magisk switch turned on, "root: OK", and no Set up prompt - it is checked once, at the start)
                    if (st == HomeRoot.State.OK && rootWasMissing) { rootWasMissing = false; ui.postDelayed({ setupCheck() }, 1_000L) }
                    if (st != HomeRoot.State.OK) rootWasMissing = true
                    rootOk = st == HomeRoot.State.OK
                    HomeRoot.line(st, startView.line)?.let { if (it != startView.line) { Log.i("WCHOME", "root: $st"); startView.line = it } }
                }
            }
            ui.postDelayed(this, if (rootOk) 30_000L else 5_000L)
        }
    }
    private var rootOk = false
    private var rootWasMissing = false

    private fun byeShow() {
        if (reloadAt != 0L || setupView.visibility == View.VISIBLE) return
        Log.i("WCHOME", "bye: the world closed (logout); the waiting screen")
        if (LauncherHooks.pkg != null) NativeLogin.rearm("the add-on's logout word")
        startView.line = "Waiting for the world."; startView.visibility = View.VISIBLE
    }

    private fun awayShow() {
        if (!loginWatch.state.away || reloadAt != 0L || GameInput.live()) return
        if (startView.visibility == View.VISIBLE || setupView.visibility == View.VISIBLE) return
        startView.line = "Waiting for the world."; startView.visibility = View.VISIBLE
    }
    /** a one-off line over the state's own (e.g. "Saved. ..."); cleared by the next change of the state */
    private var loginNote: String? = null

    /**
     * Login by TOUCH, or the prompt's "Save and log in" ([explicit]: the user asked for a run themselves, so an earlier run's unknown
     * end does not hold it back). Types the saved login once; no saved login opens the prompt. Every check and change of the state
     * runs on the watcher's thread (the review: it was changed from two threads).
     */
    private fun signIn(login: HomeLoginStore.Login? = HomeLoginStore.load(this), explicit: Boolean = false) {
        if (loginPreviewing) return                       // the preview's state is made up: it never types
        if (login == null) { loginPrompt.open(); return }
        if (reloadAt != 0L || HomeLoginRunner.busy) return
        loginWatch.change { s ->
            if (explicit) s.rearm()
            if (!s.canType) {
                if (explicit) ui.post { loginNote = "Saved. Tap Login on the game's login screen."; loginShow() }
                return@change
            }
            s.running()
            ui.post { loginNote = null; startRun(login) }
        }
    }

    private fun startRun(login: HomeLoginStore.Login) {
        val run = ++loginRun
        HomeLoginRunner.run(this, login) { why ->
            loginWatch.change { s -> if (why != null) s.fail(why) }
            // typed, and the game has written nothing yet: say so, and keep Login shut until the log, a client restart or the gear
            ui.postDelayed({ if (run == loginRun) loginWatch.change { it.noAnswer() } }, HomeLogin.NO_ANSWER_MS)
        }
        loginShow()
    }
    private var loginRun = 0
    private var loginPreviewing = false
    private var nativePreview = false

    /** [onCreate]'s login_preview: the row as the login screen would show it, from made-up lines. It never types ([signIn] refuses) */
    private fun loginPreview(p: String) {
        loginPreviewing = true
        if (p.startsWith("native_")) {
            // the one app's rows, drawn as nativeRow gives them (the watcher's own changes no longer touch the row: loginShow returns)
            nativePreview = true
            startView.firstLabel = "Save your Battle.net login"; startView.firstW = 680f
            val (login, line) = when (p) {
                "native_save" -> StartView.Login.FIRST to "Save it once and the game signs in by itself."
                "native_signing" -> StartView.Login.NONE to "Signing in…"
                "native_auth" -> StartView.Login.NONE to "Enter the authenticator code on the game screen."
                else -> StartView.Login.NONE to "Not signed in yet? Enter it on the game screen."
            }
            startView.login = login; startView.line = line; startView.visibility = View.VISIBLE
            return
        }
        loginWatch.change { s ->
            s.client(true, true, 0L)
            s.note(HomeLogin.Event.Screen(HomeLogin.LOGIN_SCREEN))
            when (p) {
                "failed" -> s.note(HomeLogin.Event.Failed("Status has no name (14400)"))
                "queue" -> s.note(HomeLogin.Event.Queue(2036, "17:47"))
            }
        }
        ui.postDelayed({
            if (p == "first") startView.login = StartView.Login.FIRST
            if (p == "prompt") loginPrompt.open()
        }, 300L)
    }

    /**
     * The pad on the row (read-only: the game gets the same presses): only A, on Login (no box, no D-pad: the user, 2026-10-05).
     * A on Login signs in only where it is safe (signIn -> canType, on the watcher's thread): the game ignores A on its login screen
     * (measured), and past it (a realm connection, a sign-in begun) the typing is refused and the A stays the game's own.
     */
    private fun loginPad(down: Int) {
        if (PadInput.isHeld(down, PadInput.SLOT_FACE_BOTTOM)) startView.padA()
    }

    /** one tap on the Spellbook's pad row (open 0, close 1, a spell's Bind 2..39); nothing when the pad is not known yet */
    private var talentsPad: JSONObject? = null

    /** one tap on a Talents pad row (`talents`: actions, `talentn`: a no-action pick of a cell) */
    /** one tap on a generic controller guest's cell (Quests.lua q6's `qact` columns); false when the pad has no such row */
    private fun guestTap(cells: List<Pair<String, Int>>?): Boolean =
        cells != null && TapBridge.taps(this, questsPad, cells) { }

    private fun talentsTap(row: String, col: Int) {
        TapBridge.tap(this, talentsPad ?: spellsPad, row, col)
    }

    /**
     * feat/legacy-room: the Legacy room's way in (every route: the wheel's slice, the Talents room's door, a touch before the hold): Book's
     * page-4 code 6, op 0 - the Spells guest takes the controller by touch onto its Legacy page (no game window). In a TEST build the
     * read-only first-run probe goes with it, once a run (op 14; never in a release: LegacyModel.probeDue)
     */
    private fun legacyOpen(why: String) {
        val probe = LegacyModel.probeDue(runCatching { ThirdPartyAddons.testBuild() }.getOrDefault(false), legacyProbeAsked)
        val cells = LegacyModel.opCells(LegacyModel.OP_OPEN) + if (probe) LegacyModel.opCells(LegacyModel.OP_PROBE) else emptyList()
        val sent = TapBridge.tapsSpaced(this, talentsPad ?: spellsPad, cells, SingleTop.GAP_MS)
        if (sent && probe) legacyProbeAsked = true
        Log.i("WCHOME", "legacy: open ($why) ${if (sent) "tapped" else "not sent"}${if (probe && sent) " + the first-run probe" else ""}")
    }

    private fun spellsTap(col: Int?) {
        if (col == null) return
        TapBridge.tap(this, spellsPad, "spells", col)
    }

    /** GitHub #43 cb3: the Bind box's Cast bar tab (its tab, a slot: padtab 39 then 26 / 20-25, Book b56), through the freshest pad
     *  that has the row */
    private fun castBarTaps(cells: List<Pair<String, Int>>) {
        val need = cells.map { it.first }.toSet()
        val pad = listOf(spellsPad, questsPad, talentsPad).firstOrNull { p -> p?.optJSONObject("rows")?.let { r -> need.all { r.has(it) } } == true } ?: spellsPad
        val sent = TapBridge.taps(this, pad, cells) { why -> Log.i(HomeView.TAG, "cast bar: refused ($why)") }
        Log.i(HomeView.TAG, "cast bar: ${cells.joinToString(" ") { "${it.first} ${it.second}" }} ${if (sent) "tapped" else "not sent"}")
    }

    /** b-druid-forms-bind: a spell's Bind by touch, its taps from the book on show (Book b38's two, or an older add-on's one) in ONE batch */
    private fun spellsCells(e: SpellsModel.Entry) {
        val cells = lastBook?.let { SpellsModel.bindCells(it, e) } ?: return
        TapBridge.taps(this, spellsPad, cells)
    }

    /** issue 695: the Spellbook's Cast: the pick, the spell's taps (they arm the add-on's cast cell), then that cell, in one batch */
    private fun spellsCast(e: SpellsModel.Entry) {
        val cells = lastBook?.let { SpellsModel.castCells(it, e) } ?: return
        val pad = listOf(spellsPad, questsPad).firstOrNull { it?.optJSONObject("rows")?.has("tcast") == true } ?: spellsPad
        TapBridge.taps(this, pad, cells) { why -> Log.i("WCLOG", "spellbook cast refused ($why)") }
    }

    // ---------------------------------------------------------------- the D-pad room bar (Home, 2026-10-02; Spells' padmap m25)
    // The user: "I want this to work just like the in combat bar, and have its own group page that is on the default layer out of
    // combat" (left / right only) + "as long as it can be toggle off". Spells' router holds the BARE D-pad left / right out of combat
    // (`dpad.on`), the game's own D-pad in fights; Cast draws it as its own "Room bar" group while it is on.

    /** Spells' last word on the D-pad room bar (null = an older add-on) */
    private var lastDpad: PadMapModel.Dpad? = null
    /** p35: the bare D-pad Down opens Home's room bar: the DS WoW toolbar is on, or the Home Bar command (DSHOME) is on that button;
     *  wk-dpad (the user 2026-11-16: "using the down ability in combat on the D-pad is flashing the home button again"): never while the
     *  fight switch gives Down its In-combat entry (HomeFightFace.downIsHomeBar, the router's own m44 rule) */
    private fun downIsHomeBar(): Boolean = HomeFightFace.downIsHomeBar(lastPadMap, lastDpad?.want == true, homeView.dpadFight(), lastDpad?.aside)

    // ---------------------------------------------------------------- f-new-spell-prompt: learned spells, one prompt at a time on Home
    /** the user (1.0.9): "After learning new spells when I return home they should have a prompt 1 at a time a to bind or b to dismiss" */
    private val newSpells by lazy { NewSpells.Store(getSharedPreferences("newspells", MODE_PRIVATE)) }
    private var newSpellWho: String? = null           // the character now (the padmap's name-realm)
    private var newSpellMap: PadMapModel.Map? = null  // what is on the buttons (a spell already there is not news)
    private var newSpellAsking = 0                    // the spell the open (or waiting) prompt is about
    private var newSpellBinding = 0                   // the spell whose Bind box A opened (Home again when it closes)
    private var newSpellWaitId = 0
    private var newSpellTick = 0

    /** a `spells` document: the add-on's news joins this character's queue; then maybe ask */
    private fun newSpellsFrom(book: SpellsModel.Book) {
        val who = newSpellWho ?: return
        val onPad = NewSpells.onPad(newSpellMap)
        val q = NewSpells.enqueue(newSpells.queue(who), newSpells.handled(who), book.news.sortedBy { it.nid }.map { it.spellId }) {
            NewSpells.askKind(book, it, onPad) != null                        // rank up (2026-11-12): a new rank of a bound spell too
        }
        if (q != newSpells.queue(who)) { newSpells.add(who, q); Log.i(HomeView.TAG, "new spells: queue $q") }
        newSpellAsk()
    }

    /** the next prompt, when the player is on Home with nothing else up: no room, no module of Home's, no game window, no fight */
    private fun newSpellAsk() {
        val who = newSpellWho ?: return
        val book = lastBook ?: return
        if (newSpellBinding != 0) { if (room == Room.HOME) { newSpellBinding = 0; newSpellConfirm = 0 } else return }   // back Home: that bind is over
        if (newSpellAsking != 0) return
        if (room != Room.HOME || homeView.homeGuestWanted() || capHolder.isNotEmpty() || homeView.inFight() || book.combat) return
        if (setupView.visibility == View.VISIBLE || setupWaiting != null || startView.visibility == View.VISIBLE) return
        if (interactView.visibility == View.VISIBLE || dialogView.visibility == View.VISIBLE || spellsOverlay.visibility == View.VISIBLE) return
        val onPad = NewSpells.onPad(newSpellMap)
        val q = NewSpells.stillWanted(newSpells.queue(who)) { NewSpells.askKind(book, it, onPad) != null }
        if (q != newSpells.queue(who)) newSpells.setQueue(who, q)            // bound / upgraded meanwhile: dropped unasked
        val id = q.firstOrNull() ?: return
        val e = NewSpells.entryOf(book, id) ?: return
        val kind = NewSpells.askKind(book, id, onPad) ?: return
        newSpellAsking = id
        val title = "New spell: ${e.name}" + (e.rank?.let { " ($it)" } ?: "")
        val show = if (kind == NewSpells.Ask.RANK_UP) {
            // rank up (the user 2026-11-12, "Prompt, A upgrades all"): A = every lower copy at once, B = never this rank again
            val n = NewSpells.rankUpOf(book, id)?.count ?: 0
            ({
                setupView.ask(CompanionSetup.Prompt(Tr.t(NewSpells.rankUpTitle(e)), emptyList(), Tr.t(NewSpells.rankUpCount(n))), "Upgrade", "Skip",
                    onYes = { newSpellRankUp(who, id) }, onNo = { newSpellAnswer(who, id, bind = false) }, icon = e.icon)
            })
        } else ({
            setupView.ask(CompanionSetup.Prompt(title, emptyList(), "Put it on a controller button now, or dismiss it."), "Bind", "Dismiss",
                onYes = { newSpellAnswer(who, id, bind = true) }, onNo = { newSpellAnswer(who, id, bind = false) }, icon = e.icon)
        })
        // only once the game hands Home the controller: a press never also reaches the game (setupHoldAck runs [setupWaiting])
        setupWaiting = show
        val wait = ++newSpellWaitId
        if (!setupPadOn()) { setupWaiting = null; newSpellAsking = 0; return }
        Log.i(HomeView.TAG, "new spells: ask $id (${e.name}, ${kind.name.lowercase()}), waits for the controller")
        ui.postDelayed({ if (wait == newSpellWaitId && newSpellAsking == id && setupView.visibility != View.VISIBLE) newSpellRetry("no hold") }, 6_000L)
    }

    /** the controller never came (or was refused): nothing shows; asked again later */
    private fun newSpellRetry(why: String) {
        Log.i(HomeView.TAG, "new spells: not asked now ($why)")
        setupWaiting = null; setupPadOff(); newSpellAsking = 0
        ui.postDelayed({ newSpellAsk() }, 5_000L)
    }

    /** A = Bind: the Spellbook's own Bind box for that spell (the game's controller press puts it on); B = Dismiss. Never asked again. */
    private fun newSpellAnswer(who: String, id: Int, bind: Boolean) {
        newSpells.done(who, id)
        newSpellAsking = 0
        setupView.close(); setupPadOff()
        val e = if (bind) lastBook?.let { NewSpells.bindEntry(it, id) } else null
        if (e == null) { ui.postDelayed({ newSpellAsk() }, 400L); return }
        Log.i(HomeView.TAG, "new spells: bind $id")
        newSpellBinding = id; newSpellConfirm = 0
        show(Room.SPELLBOOK); spellbookView.openAt(id)
        ui.postDelayed({ spellsCells(e) }, 400L)
        ui.postDelayed({ if (newSpellBinding == id && room != Room.SPELLBOOK) newSpellBindDone() }, 120_000L)
    }

    /** RANK UP's A (the user 2026-11-12, "Done at once"): Book b51's pick and the new rank's two taps; the add-on upgrades every lower
     *  copy at once and answers padack op "rankup" (its count), which the prompt shows in one line ("Upgraded on 3 buttons") before it
     *  closes. In combat it is refused and asked again later (the prompt's own gates hold it until the fight is over) */
    private var newSpellRankWait = 0                  // the spell whose A was sent, waiting for the add-on's answer
    private fun newSpellRankUp(who: String, id: Int) {
        if (newSpellRankWait != 0) return
        val cells = lastBook?.let { NewSpells.rankUpCells(it, id) }
        if (cells == null || !TapBridge.tapsSpaced(this, spellsPad, cells, 120L)) {
            Log.w(HomeView.TAG, "new spells: rank up $id not sent (no touch way)")
            newSpellRankDone(who, id, "That did not work", done = true); return
        }
        newSpellRankWait = id
        Log.i(HomeView.TAG, "new spells: rank up $id sent")
        ui.postDelayed({ if (newSpellRankWait == id) { Log.w(HomeView.TAG, "new spells: rank up $id, no answer"); newSpellRankDone(who, id, "That did not work", done = true) } }, 5_000L)
    }
    private fun newSpellRankAck(a: PadMapModel.Ack) {
        val id = newSpellRankWait
        if (id == 0 || a.what != id.toString()) return
        val who = newSpellWho ?: return
        Log.i(HomeView.TAG, "new spells: rank up $id ${if (a.ok) "upgraded ${a.idx ?: 0}" else "refused (${a.why})"}")
        when {
            a.ok -> newSpellRankDone(who, id, NewSpells.rankUpLine(a.idx ?: 0), done = true)
            a.why == "combat" -> newSpellRankDone(who, id, "Not while in combat", done = false)   // deferred: asked again after the fight
            else -> newSpellRankDone(who, id, "That did not work", done = true)
        }
    }
    /** the answer's line on the prompt for a moment, then the next one; [done] = never asked again (this rank) */
    private fun newSpellRankDone(who: String, id: Int, line: String, done: Boolean) {
        newSpellRankWait = 0
        if (done) newSpells.done(who, id)
        setupView.answer(Tr.t(line))
        ui.postDelayed({
            if (newSpellAsking == id) { newSpellAsking = 0; setupView.close(); setupPadOff(); ui.postDelayed({ newSpellAsk() }, 400L) }
        }, 1_500L)
    }

    /** the user 2026-11-12 ("Wait for keep/undo"): a bind that took waits for the box's keep / undo (or its close) before Home. Not
     *  stuck: no word within [NEW_SPELL_CONFIRM_MS] ends it as before; leaving the room is the 120 s timer / Home's newSpellAsk as before */
    private var newSpellConfirm = 0                   // >0: the generation of the armed keep / undo wait; 0 = not waiting
    private var newSpellConfirmGen = 0
    private val NEW_SPELL_CONFIRM_MS = 90_000L

    private fun newSpellBindStep(step: SpellsModel.BindStep) {
        if (newSpellBinding == 0) return
        when (step) {
            SpellsModel.BindStep.DONE -> newSpellBindDone()
            SpellsModel.BindStep.WAIT -> newSpellConfirm = 0
            SpellsModel.BindStep.CONFIRM -> {
                val gen = ++newSpellConfirmGen
                newSpellConfirm = gen
                val id = newSpellBinding
                Log.i(HomeView.TAG, "new spells: bound $id, waits for keep / undo")
                ui.postDelayed({ if (newSpellConfirm == gen && newSpellBinding == id) { Log.i(HomeView.TAG, "new spells: no keep / undo word, Home"); newSpellBindDone() } }, NEW_SPELL_CONFIRM_MS)
            }
        }
    }

    private fun newSpellBindCtl(c: SpellsModel.Ctl) {
        if (newSpellBinding == 0) return
        SpellsModel.bindStepCtl(c, newSpellConfirm != 0)?.let { newSpellBindStep(it) }
    }

    // ---------------------------------------------------------------- THE ONE-TIME "TRY THE NEW TAP-TO-CAST BAR?" QUESTION
    /** the user, 2026-11-13: "For this new install, I want it to have a one time pop up asking people if they want to try the new touch
     *  input bar. if they select yes then assign it as both with the default, and hide in combat as the default." and "show a little
     *  picture with the pop up showing how it looks with it animating away in combat". Rules in [CastBarAsk]; the prompt look of the
     *  D-pad / new spell questions ([SetupView.ask]) with the bar's picture; A / B once the game hands Home the controller, the D-pad
     *  moving the gold box. A fight (or leaving Home) puts it away unanswered; it comes back once Home has stood quiet again */
    private var castAskOpen = false          // the question shows, or waits for the controller
    private var castAskReadySince = 0L       // when Home last became ready to ask (0 = not ready)
    private var castAskWaitId = 0
    private var castAskFrames: PreviewStage.AskFrames? = null   // the picture's frames while it shows (dropped when it closes)

    private fun castBarAsk() {
        if (!::setupView.isInitialized || !::startView.isInitialized) return
        val fight = homeView.inFight()
        // merge review (1.0.30 code 1464): the question's own hold ("pad:home", setupPadOn) is not "Home left": it put itself away
        val onHome = room == Room.HOME && !homeView.homeGuestWanted() && CastBarAsk.capFree(capHolder, castAskOpen && setupPad)
        if (castAskOpen) {
            if (CastBarAsk.hideNow(true, fight, onHome)) {
                Log.i(HomeView.TAG, "cast bar ask: put away (${if (fight) "a fight" else "Home left"}), asked again later")
                castAskOpen = false; castAskReadySince = 0L; castAskWaitId++
                setupView.close(); setupPadOff(); castAskFrames?.drop(); castAskFrames = null
            }
            return
        }
        val busy = setupView.visibility == View.VISIBLE || setupWaiting != null || setupBusy || setupLoading ||
            startView.visibility == View.VISIBLE || reloadAt != 0L || loginPrompt.isOpen || newSpellAsking != 0 || newSpellBinding != 0 ||
            interactView.visibility == View.VISIBLE || dialogView.visibility == View.VISIBLE || spellsOverlay.visibility == View.VISIBLE ||
            !PreviewStage.ready                                               // the picture is the real Home: the game's documents first
        val inWorld = docCurrent && (GameLife.worldNow || LauncherHooks.pkg == null)
        val now = SystemClock.uptimeMillis()
        if (!CastBarAsk.ready(inWorld, onHome, busy, fight)) castAskReadySince = 0L
        else if (castAskReadySince == 0L) castAskReadySince = now
        val act = CastBarAsk.decide(HomeSettings.castBarAsked, HomeSettings.castBarChosen, HomeSettings.castBarSide,
            if (castAskReadySince == 0L) 0L else now - castAskReadySince)
        when (act) {
            CastBarAsk.Act.NONE, CastBarAsk.Act.WAIT -> return
            CastBarAsk.Act.MARK -> { HomeSettings.castBarAsked = true; Log.i(HomeView.TAG, "cast bar ask: the player set the bar already, never asked"); return }
            CastBarAsk.Act.ASK -> {}
        }
        castAskOpen = true
        val show = {
            // the user, 2026-11-13: "make sure that this pop up uses realistic visuals instead of the renders": the real Home in
            // miniature (PreviewStage's own, fed the game's documents), the bar on Both with the player's spells
            val known = lastBook?.let { b -> SpellsModel.tabSpells(b).filter { !it.passive && it.icon > 0 }.map { (it.spellId ?: it.actionId) to it.icon } }
                ?: emptyList()
            val frames = PreviewStage.AskFrames(this, CastBarAsk.pictureBar(CastStripModel.Live.bar, known, { Icons.get(it) != null }),
                CAST_ASK_PIC_H / 1080f)
            castAskFrames = frames
            setupView.ask(CompanionSetup.Prompt(Tr.t(CastBarAsk.TITLE), emptyList(), ""), "Yes", "No",
                onYes = { castBarAnswer(true) }, onNo = { castBarAnswer(false) },
                picture = SetupView.Picture(CAST_ASK_PIC_H, animated = true) { c, r, t -> frames.draw(c, r, t) },
                cursor = true)
        }
        // as the new spell question: it shows once the game hands Home the controller (setupHoldAck runs [setupWaiting]), so an A
        // never also reaches the game; no hold in time = shown anyway, touch first (A / B once the hold lands)
        setupWaiting = show
        val wait = ++castAskWaitId
        if (!setupPadOn()) { setupWaiting = null; castAskOpen = false; return }
        Log.i(HomeView.TAG, "cast bar ask: waits for the controller")
        ui.postDelayed({ if (wait == castAskWaitId && castAskOpen && setupWaiting === show) setupShowAnyway("cast bar ask: no hold") }, 6_000L)
    }
    /** MORE BARS: the bar (1-3) that + is on (the castbarack names its bar: `b`) */
    private var castAddBar = 1

    /** Yes = the bar under both columns, Hide in combat; No = it stays Off. Never asked again either way */
    private fun castBarAnswer(yes: Boolean) {
        if (!castAskOpen) return
        castAskOpen = false; castAskWaitId++
        CastBarAsk.answer(yes)
        Log.i(HomeView.TAG, "cast bar ask: ${if (yes) "Yes - the bar on Both, Hide in combat" else "No - the bar stays Off"}")
        setupView.close(); setupPadOff(); castAskFrames?.drop(); castAskFrames = null
        // the user, 2026-11-13: "if they press yes on the prompt to try the tap to cast bar, we should open them to the spell bind room
        // that you are making so they can add spells to it": the Controller room on its Cast bar tab, slot 1 (once Home is free)
        if (yes) { castTabOwed = true; controllerView.openOnCastBar(); ui.removeCallbacks(castTabTick); ui.postDelayed(castTabTick, 600L) }
    }

    /** cb20: the slot (1-8) Home's + opened the room's chooser for, until its put lands (0 = none) */
    private var castAddSlot = 0

    /** the Yes's Controller room open, still owed (CastBarAsk.openTabNow) */
    private var castTabOwed = false
    private val castTabTick = object : Runnable {
        override fun run() {
            if (shell.hostGone() || !castTabOwed) return
            val busy = setupView.visibility == View.VISIBLE || setupWaiting != null || startView.visibility == View.VISIBLE ||
                loginPrompt.isOpen || newSpellAsking != 0 || newSpellBinding != 0 || interactView.visibility == View.VISIBLE ||
                dialogView.visibility == View.VISIBLE || spellsOverlay.visibility == View.VISIBLE
            if (CastBarAsk.openTabNow(castTabOwed, room == Room.HOME && !homeView.homeGuestWanted(), homeView.inFight(),
                    CastBarAsk.capFree(capHolder, false), busy)) {
                castTabOwed = false
                Log.i(HomeView.TAG, "cast bar ask: Yes - the Controller room on its Cast bar tab")
                controllerView.openOnCastBar()
                pickRoom(Room.CONTROLLER)
            } else ui.postDelayed(this, 1_000L)
        }
    }

    private val CAST_ASK_PIC_H = 400f

    /** once a second until the question has been answered (or was never owed); then it stops for good */
    private val castAskTick = object : Runnable {
        override fun run() {
            if (shell.hostGone()) return
            HomeSettings.init(this@CompanionHost)
            if (HomeSettings.castBarAsked && !castAskOpen) return
            runCatching { castBarAsk() }.onFailure { Log.w(HomeView.TAG, "cast bar ask failed", it) }
            ui.postDelayed(this, 1_000L)
        }
    }

    /** the Bind box closed (kept, cancelled, refused): back Home, where the next prompt follows */
    private fun newSpellBindDone() {
        if (newSpellBinding == 0) return
        newSpellBinding = 0
        newSpellConfirm = 0
        ui.postDelayed({ if (room == Room.SPELLBOOK) show(Room.HOME); ui.postDelayed({ newSpellAsk() }, 700L) }, 900L)
    }
    /** issue #136 (2026-11-11): the game run ([LauncherHooks.gameStartSec]) whose first word each character's kept choice was checked
     *  against ([DpadChoice]: once a run the app's choice wins over a different add-on word), and when its choice was last sent */
    private val dpadRun = HashMap<String, Long>()
    private val dpadSentAt = HashMap<String, Long>()

    /** this character's choice in the app (both games share it: each game's add-on keeps its own) */
    private fun dpadKey(d: PadMapModel.Dpad): String? = CharKey.of(d.name, d.realm)?.let { "choice_$it" }     // CharKey: no realm, no ask

    /**
     * ONCE PER CHARACTER, after the first login (the user's pick): "Use DS Forever D-pad controls?". A game whose add-on already has the
     * answer is followed (and the app remembers it); a game whose add-on has none gets the app's remembered choice, silently, once a
     * run (the user answered in the other game); only a character never asked anywhere sees the prompt. Never over a fight, the
     * setup's prompt or the start screen.
     */
    // ---------------------------------------------------------------- movable Home: the DS toolbar's sides follow the layout

    /** a current padmap came this run (a replayed one never sends) */
    private var mirrorCurrent = false
    /** the bit the add-on last confirmed (null = none yet this run: no toast for the first word) */
    private var mirrorSeen: Int? = null
    private var mirrorSentAt: Long? = null
    private var mirrorSentWant: Int? = null
    /** sends of the current wish without an answer: the timer tries [MIRROR_TRIES] times, then only a new padmap tries again */
    private var mirrorTries = 0
    private val MIRROR_TRIES = 3
    private val mirrorAgain = Runnable { lastDpad?.let { mirrorCheck(it) } }
    /** the last send of a wish went unanswered: Home's Save hold on the D-pad pictures ends (a cross-fade back to the add-on's `d`) */
    private val mirrorGiveUp = Runnable {
        val d = lastDpad
        if (d == null || ToolbarMirror.bitOf(d.dirs) != homeView.mirrorWant()) homeView.roomBarHoldEnd()
    }

    /** SPEC section 6 "SYNC": the layout's mirror bit vs the add-on's `d`; out of combat a pending wish is tapped (padtab 39, 38, 37 then 20 /
     *  21, Book b76) and tried again every ToolbarMirror.RESEND_MS until `d` says it; a fight waits. A new `d` shows the D-pad toast on Home */
    private fun mirrorCheck(d: PadMapModel.Dpad) {
        if (sendsGone()) return                                            // the int/1534 review: a host that went sends nothing
        val bit = ToolbarMirror.bitOf(d.dirs)
        if (ToolbarMirror.toastFor(mirrorSeen, bit)) homeView.toolbarToast(d.dirs)
        if (bit != null) mirrorSeen = bit
        if (!mirrorCurrent) return
        // the 1514 merge (CharKey): no key = the layout is not this character's (Home shows the default) and the add-on refuses the
        // bit ("no character"): nothing is sent until the key comes (PadMap m181 sends the padmap again then)
        if (CharKey.of(d.name, d.realm) == null) { ui.removeCallbacks(mirrorAgain); ui.removeCallbacks(mirrorGiveUp); homeView.roomBarHoldEnd(); return }
        // 1518 (edit mode saves as it goes): nothing is sent while edit mode is live - the D-pad pictures preview the draft - and the
        // record's sides go to the add-on once it is not (onEditLive: Done, Discard, a fight, another room)
        if (homeView.editing) { ui.removeCallbacks(mirrorAgain); ui.removeCallbacks(mirrorGiveUp); return }
        val want = homeView.mirrorWant()                                // (edit tabs: the page Home lays out of a fight - HomeTab.dpad)
        if (mirrorSentWant != want) { mirrorSentAt = null; mirrorTries = 0 }
        val now = SystemClock.elapsedRealtime()
        ui.removeCallbacks(mirrorAgain); ui.removeCallbacks(mirrorGiveUp)
        // another page-3 batch just went (TapPad's 0.25 s repeat guard would swallow this batch's first 39)
        if (page3Busy(now, "mirror")) { ui.postDelayed(mirrorAgain, CAST_AFTER_TOP_MS); return }
        when (val a = ToolbarMirror.decide(want, d.dirs, homeView.inFight(), mirrorSentAt?.let { now - it })) {
            ToolbarMirror.Act.Matched -> { mirrorSentAt = null; mirrorSentWant = null; mirrorTries = 0 }
            ToolbarMirror.Act.Wait -> if (!d.dirs.isNullOrEmpty()) ui.postDelayed(mirrorAgain, ToolbarMirror.RESEND_MS)
            is ToolbarMirror.Act.Send -> {
                mirrorSentAt = now; mirrorSentWant = want
                val sent = padTabTap(ToolbarMirror.cells(a.on))
                Log.i(HomeView.TAG, "toolbar mirror: ${if (a.on) "on (Left = map)" else "off (Left = chat)"} ${if (sent) "sent" else "not sent"}")
                if (++mirrorTries < MIRROR_TRIES) ui.postDelayed(mirrorAgain, ToolbarMirror.RESEND_MS + 200L)
                else ui.postDelayed(mirrorGiveUp, ToolbarMirror.RESEND_MS + 200L)      // fix round 3: Save's held pictures go back to `d`
            }
        }
    }

    // ---------------------------------------------------------------- movable Home phase 3: the top-screen combat bar's flag
    /** EDIT TABS (2026-11-24): the fight tab the flags were last checked for (Party mode's or In combat's: HomeView.fightTab) */
    private var lastFightTab: HomeTab? = null
    /** EDIT TABS: the page the NEXT fight lays - Party mode's tab while Party mode is on, else In combat's. The add-on keeps ONE Top
     *  screen flag (`ct`) and ONE Cast bar flag (`cc`) per character and switches by itself in a fight; the app sets them out of combat
     *  only, so they follow the tab the next fight will use (a Party mode toggled mid-fight waits for the fight's end, as any change) */
    private fun fightPage(): HomeLayout = HomeSettings.layout.forTab(homeView.fightTab())
    /** EDIT TABS: the D-pad's tab the mirror bit was last checked for (HomeView.dpadTab) */
    private var lastDpadTab: HomeTab? = null
    /** EDIT TABS: every add-on flag that follows the NEXT fight's tab, checked again (Party mode on / off). The 1529 integration:
     *  feat/top-castbar's swing flag too ([swingCheck] reads TopCombatBar.swingWanted(fightPage(), ...): the next fight's own Cast bar) */
    private fun fightFlagsCheck(d: PadMapModel.Dpad) { topCheck(d); castCheck(d); swingCheck(d) }
    private var topSentAt: Long? = null
    private var topSentWant: Boolean? = null
    private var topTries = 0
    private val topAgain = Runnable { lastDpad?.let { topCheck(it) } }

    /** SPEC section 11 "CHANNEL" (TopCombatBar): the layout's In fights = Top screen vs the add-on's `ct`; out of combat a pending wish is
     *  tapped (padtab 39, 38, 37 then 22 / 23, Book b76) and tried again every TopCombatBar.RESEND_MS until `ct` says it; a fight waits (the add-on
     *  switches by itself in fights: nothing is sent then). Checked at every current padmap, so each login re-asserts it */
    private fun topCheck(d: PadMapModel.Dpad) {
        if (sendsGone() || !mirrorCurrent) return
        if (CharKey.of(d.name, d.realm) == null) { ui.removeCallbacks(topAgain); return }      // the 1514 merge: as mirrorCheck
        if (homeView.editing) { ui.removeCallbacks(topAgain); return }                       // 1518: as mirrorCheck (edit mode live)
        val want = TopCombatBar.wanted(fightPage())
        if (topSentWant != want) { topSentAt = null; topTries = 0 }
        val now = SystemClock.elapsedRealtime()
        ui.removeCallbacks(topAgain)
        if (page3Busy(now, "top")) { ui.postDelayed(topAgain, CAST_AFTER_TOP_MS); return }
        when (val a = TopCombatBar.decide(want, d.ct, homeView.inFight(), topSentAt?.let { now - it })) {
            TopCombatBar.Act.Matched -> { topSentAt = null; topSentWant = null; topTries = 0 }
            TopCombatBar.Act.Wait -> if (d.ct != null) ui.postDelayed(topAgain, TopCombatBar.RESEND_MS)
            is TopCombatBar.Act.Send -> {
                topSentAt = now; topSentWant = want
                val sent = padTabTap(TopCombatBar.cells(a.on))
                Log.i(HomeView.TAG, "top combat bar: ${if (a.on) "on" else "off"} ${if (sent) "sent" else "not sent"}")
                if (++topTries < MIRROR_TRIES) ui.postDelayed(topAgain, TopCombatBar.RESEND_MS + 200L)
            }
        }
    }

    // ---------------------------------------------------------------- the cast bar in a Top-screen fight (PadMap m187, Book b77)
    private var castSentAt: Long? = null
    private var castSentWant: Boolean? = null
    private var castTries = 0
    private val castAgain = Runnable { lastDpad?.let { castCheck(it) } }
    private val CAST_AFTER_TOP_MS = 1_000L

    /** THE 1532 AUDIT: another page-3 batch than [mine]'s ("mirror", "top", "cast", "swing", "pv", "hold") went less than CAST_AFTER_TOP_MS
     *  ago - they all start with the same prefix cells, and TapPad's 0.25 s repeat guard would swallow this batch's first 39. Every page-3
     *  sender reads this one guard (1531: the mirror / top / cast / swing checks never waited for the hold time's batch) */
    private fun page3Busy(now: Long, mine: String): Boolean =
        listOf("mirror" to mirrorSentAt, "top" to topSentAt, "cast" to castSentAt, "swing" to swingSentAt, "pv" to pvSentAt, "hold" to holdSentAt,
            "ss" to ssSentAt, "bump" to bumpSentAt, "ricon" to riconSentAt, "wp" to wpSentAt, "mu" to muSentAt, "fsg" to fsgSentAt, "cn" to cnSentAt,
            "aw" to awSentAt, "th" to thSentAt, "gs" to gsSentAt, "pl" to plSentAt)
            .any { (k, t) -> k != mine && t != null && now - t < CAST_AFTER_TOP_MS }

    /** TopCombatBar.castWanted ("Cast bar in fights: Top screen" with In fights = Top screen) vs the add-on's `cc`: [topCheck]'s rules
     *  (out of combat, re-sent every TopCombatBar.RESEND_MS until `cc` says it, nothing while edit mode is live or with no key; an older
     *  add-on without `cc`: nothing to send - the bottom screen's strip carries the bar, TopCombatBar.honoured) */
    private fun castCheck(d: PadMapModel.Dpad) {
        if (sendsGone() || !mirrorCurrent) return
        if (CharKey.of(d.name, d.realm) == null) { ui.removeCallbacks(castAgain); return }
        if (homeView.editing) { ui.removeCallbacks(castAgain); return }
        val want = TopCombatBar.castWanted(fightPage())
        if (castSentWant != want) { castSentAt = null; castTries = 0 }
        val now = SystemClock.elapsedRealtime()
        ui.removeCallbacks(castAgain)
        // the top flag's own taps just went (the same page-3 cells: TapPad's 0.25 s repeat guard would swallow this batch's first 39)
        if (page3Busy(now, "cast")) { ui.postDelayed(castAgain, CAST_AFTER_TOP_MS); return }
        when (val a = TopCombatBar.decide(want, d.cc, homeView.inFight(), castSentAt?.let { now - it })) {
            TopCombatBar.Act.Matched -> { castSentAt = null; castSentWant = null; castTries = 0 }
            TopCombatBar.Act.Wait -> if (d.cc != null) ui.postDelayed(castAgain, TopCombatBar.RESEND_MS)
            is TopCombatBar.Act.Send -> {
                castSentAt = now; castSentWant = want
                val sent = padTabTap(TopCombatBar.castCells(a.on))
                Log.i(HomeView.TAG, "fight cast bar: ${if (a.on) "top screen" else "bottom screen"} ${if (sent) "sent" else "not sent"}")
                if (++castTries < MIRROR_TRIES) ui.postDelayed(castAgain, TopCombatBar.RESEND_MS + 200L)
            }
        }
    }

    // ---------------------------------------------------------------- feat/top-castbar: the swing with our top cast bar (PadMap m190, Book b78)
    private var swingSentAt: Long? = null
    private var swingSentWant: Boolean? = null
    private var swingTries = 0
    private val swingAgain = Runnable { lastDpad?.let { swingCheck(it) } }

    /** TopCombatBar.swingWanted (Settings > Home "Swing timer", only while "Cast bar in fights: Top screen" is wanted: the add-on draws
     *  the swing over our top bar then) vs the add-on's `cs`: [castCheck]'s rules (out of combat, re-sent every TopCombatBar.RESEND_MS
     *  until `cs` says it, nothing while edit mode is live or with no key, an older add-on without `cs`: nothing to send), after the cast
     *  bar's own taps (the same page-3 cells: TapPad's 0.25 s repeat guard) */
    private fun swingCheck(d: PadMapModel.Dpad) {
        if (sendsGone() || !mirrorCurrent) return
        if (CharKey.of(d.name, d.realm) == null) { ui.removeCallbacks(swingAgain); return }
        if (homeView.editing) { ui.removeCallbacks(swingAgain); return }
        // the 1529 integration: the NEXT fight's page (edit tabs: In combat's or Party mode's own Cast bar), as topCheck / castCheck read
        val want = TopCombatBar.swingWanted(fightPage(), HomeSettings.swingTimer)
        ui.removeCallbacks(swingAgain)
        if (want == null) { swingSentAt = null; swingSentWant = null; swingTries = 0; return }
        if (swingSentWant != want) { swingSentAt = null; swingTries = 0 }
        val now = SystemClock.elapsedRealtime()
        if (page3Busy(now, "swing")) { ui.postDelayed(swingAgain, CAST_AFTER_TOP_MS); return }
        when (val a = TopCombatBar.decide(want, d.cs, homeView.inFight(), swingSentAt?.let { now - it })) {
            TopCombatBar.Act.Matched -> { swingSentAt = null; swingSentWant = null; swingTries = 0 }
            TopCombatBar.Act.Wait -> if (d.cs != null) ui.postDelayed(swingAgain, TopCombatBar.RESEND_MS)
            is TopCombatBar.Act.Send -> {
                swingSentAt = now; swingSentWant = want
                val sent = padTabTap(TopCombatBar.swingCells(a.on))
                Log.i(HomeView.TAG, "top cast bar swing: ${if (a.on) "on" else "off"} ${if (sent) "sent" else "not sent"}")
                if (++swingTries < MIRROR_TRIES) ui.postDelayed(swingAgain, TopCombatBar.RESEND_MS + 200L)
            }
        }
    }

    // ---------------------------------------------------------------- EDIT HOME'S TOP-SCREEN PREVIEW (PadMap m198, Book b85)
    /** the preview's last send - stamped at its batch's END (EditPreview.BATCH_MS ahead: the taps are spaced), so every other page-3
     *  batch's guard waits out the whole batch */
    private var pvSentAt: Long? = null
    /** the 1532 audit: when a wanted preview was first seen up with no send of ours (renewed RENEW_MS after it: EditPreview.renewDelay) */
    private var pvUpAt: Long? = null
    private var pvSentWant: Int? = null
    private var pvTries = 0
    private val pvAgain = Runnable { lastDpad?.let { previewCheck(it) } }

    /** [EditPreview]: the code Edit Home asks for now (HomeView.editPreviewCode: off unless edit mode is live) vs the add-on's `pv`; sent
     *  out of combat, re-sent every EditPreview.RESEND_MS until `pv` says it (at most EditPreview.TRIES per wish), an older add-on (no
     *  `pv`): nothing; never with another page-3 batch just gone (TapPad's 0.25 s repeat guard). Display only on the add-on's side */
    private fun previewCheck(d: PadMapModel.Dpad) {
        if (sendsGone() || !mirrorCurrent) return
        val want = homeView.editPreviewCode()
        if (pvSentWant != want) { pvSentAt = null; pvUpAt = null; pvTries = 0 }
        val now = SystemClock.elapsedRealtime()
        ui.removeCallbacks(pvAgain)
        if (d.pv == null) return
        if (page3Busy(now, "pv")) { ui.postDelayed(pvAgain, CAST_AFTER_TOP_MS); return }
        when (val a = EditPreview.decide(want, d.pv, homeView.inFight(), (pvSentAt ?: pvUpAt)?.let { now - it })) {
            // (matched: the tries start again; a preview still up is renewed before the add-on's lease ends - RENEW_MS after its send or
            // after it was first seen up, never after the latest check: the 1532 audit)
            EditPreview.Act.Matched -> {
                pvTries = 0
                if (want != EditPreview.OFF) {
                    pvSentWant = want
                    if (pvSentAt == null && pvUpAt == null) pvUpAt = now
                    ui.postDelayed(pvAgain, EditPreview.renewDelay(now, pvSentAt ?: pvUpAt))
                } else { pvSentWant = null; pvUpAt = null }
            }
            EditPreview.Act.Wait -> if (!homeView.inFight()) ui.postDelayed(pvAgain, EditPreview.RESEND_MS)
            is EditPreview.Act.Send -> {
                if (pvTries >= EditPreview.TRIES) return
                pvSentAt = now + EditPreview.BATCH_MS; pvSentWant = want
                // spaced: codes 37-39 tap a cell the prefix just tapped (TapPad's repeat guard)
                val sent = TapBridge.tapsSpaced(this, talentsPad ?: spellsPad, EditPreview.cells(a.code), EditPreview.GAP_MS)
                Log.i(HomeView.TAG, "edit preview: code ${a.code} ${if (sent) "sent" else "not sent"}")
                if (++pvTries < EditPreview.TRIES) ui.postDelayed(pvAgain, EditPreview.BATCH_MS + EditPreview.RESEND_MS + 200L)
            }
        }
    }

    // ---------------------------------------------------------------- m194 THE HOLD TIME TO THE ADD-ON (Book b82, PadMap holdTicks)
    private var holdSentAt: Long? = null
    private var holdSentWant: Int? = null
    private var holdTries = 0
    private val holdAgain = Runnable { lastPadMap?.let { holdTicksCheck(it) } }

    /** Settings > Controller > Hold time (the app's, CastSettings) vs the add-on's `hold.n`: [castCheck]'s rules - out of combat, re-sent
     *  every TopCombatBar.RESEND_MS until `hold.n` says it (HoldCast.SEND_TRIES per wish), an older add-on without it: nothing */
    private fun holdTicksCheck(m: PadMapModel.Map) {
        // the int/1534 review: a host that went sends nothing; parked, nothing either (the park stopped this sender - a late document
        // started it again, its tries spent on taps the park refuses; the first current padmap after the return runs it)
        if (sendsGone() || parked) return
        val want = CastSettings.holdTime.ticks
        if (holdSentWant != want) { holdSentAt = null; holdTries = 0 }
        val now = SystemClock.elapsedRealtime()
        ui.removeCallbacks(holdAgain)
        if (m.holdN == null || m.holdN == want) { if (m.holdN == want) { holdSentAt = null; holdSentWant = null; holdTries = 0 }; return }
        // another page-3 batch just went (the same first cells: TapPad's 0.25 s repeat guard would swallow this batch's first 39)
        if (page3Busy(now, "hold")) { ui.postDelayed(holdAgain, CAST_AFTER_TOP_MS); return }
        val send = HoldCast.ticksToSend(want, m.holdN, m.combat || homeView.inFight(), holdSentAt?.let { now - it }, holdTries)
        if (send == null) { if (holdTries < HoldCast.SEND_TRIES) ui.postDelayed(holdAgain, TopCombatBar.RESEND_MS); return }
        holdSentAt = now; holdSentWant = want
        val sent = padTabTap(PadMapModel.holdTimeCells(send))
        Log.i(HoldCast.TAG, "hold time: $send looks ${if (sent) "sent" else "not sent"}")
        if (++holdTries < HoldCast.SEND_TRIES) ui.postDelayed(holdAgain, TopCombatBar.RESEND_MS + 200L)
    }

    // ---------------------------------------------------------------- the int/1533 review: THE SESSION'S BUMP TO THE ADD-ON (Book b87, PadMap m202)
    private var bumpSentAt: Long? = null
    private var bumpSentWant: Int? = null
    private var bumpTries = 0
    /** round 2: the last padmap's `hold.lk` (a lower one = a new add-on load: the tries start again) */
    private var bumpLk: Int? = null
    private val bumpAgain = Runnable { lastPadMap?.let { holdBumpCheck(it) } }

    /** the launcher's session bump (HoldRelease.bumpSteps: later fires after a SHORT one) vs the add-on's `hold.hb`: [holdTicksCheck]'s
     *  rules (HoldCast.bumpToSend) - so the top screen's ring fills when the launcher lets the press go; an older add-on: nothing.
     *  Round 2 of the int/1533 review: a try counts only when it went (the game live: one refused waits for the next current padmap),
     *  and the tries start again per add-on load and per minute (HoldCast.bumpTriesAgain) - three lost to a loading screen no longer
     *  give up for the session. In a fight the add-on steps its own (PadMap m203) */
    private fun holdBumpCheck(m: PadMapModel.Map) {
        if (sendsGone() || parked) return                                  // the int/1534 review: as holdTicksCheck (gone, or parked)
        val want = HoldCast.release.bumpSteps
        val now = SystemClock.elapsedRealtime()
        if (HoldCast.bumpTriesAgain(bumpSentWant != want, m.holdLooks, bumpLk, bumpSentAt?.let { now - it })) { bumpSentAt = null; bumpTries = 0 }
        if (m.holdLooks != null) bumpLk = m.holdLooks
        ui.removeCallbacks(bumpAgain)
        if (m.holdHb == null || m.holdHb == want) { if (m.holdHb == want) { bumpSentAt = null; bumpSentWant = null; bumpTries = 0 }; return }
        if (page3Busy(now, "bump")) { ui.postDelayed(bumpAgain, CAST_AFTER_TOP_MS); return }
        val send = HoldCast.bumpToSend(want, m.holdHb, m.combat || homeView.inFight(), bumpSentAt?.let { now - it }, bumpTries)
        if (send == null) { if (bumpTries < HoldCast.SEND_TRIES) ui.postDelayed(bumpAgain, TopCombatBar.RESEND_MS); return }
        val sent = padTabTap(PadMapModel.bumpCells(send))
        Log.i(HoldCast.TAG, "hold bump: $send steps ${if (sent) "sent" else "not sent"}")
        if (!sent) return
        bumpSentAt = now; bumpSentWant = want
        if (++bumpTries < HoldCast.SEND_TRIES) ui.postDelayed(bumpAgain, TopCombatBar.RESEND_MS + 200L)
    }

    // ---------------------------------------------------------------- Safety k10 THE STICKY REALM'S ONE-TIME QUESTION (KeyPick)
    // the user, 2026-11-20: when it is ambiguous which saved settings are this character's, "the bottom screen asks ONCE (remember the
    // answer)"; nothing is moved or renamed. The add-on keeps the answer (this character's GUID record); B = later: asked again at the
    // next login (the add-on's login stamp, PadMap m181: a relog or a /reload counts), no key meanwhile. Shown like the other one-time prompts: on Home, out of fights, once the game
    // hands Home the controller (A / B then), else touch first after a few seconds
    private var keyAskOpen = false
    private var keyAskWaitId = 0
    private var keyAskSentAt = 0L
    /** the characters (by name: the question's own, never logged) the player said Later for, and the login they said it in
     *  ([KeyPick.laterMark]: the add-on's login stamp, else the game run); the review, round 2: in a small prefs file, so a rebuilt
     *  bottom screen (tabbing out and back, Swap screens) keeps it within the same login - a stale mark stops matching by itself */
    private val keyAskLater = KeyPick.LaterMarks(
        get = { k -> getSharedPreferences(KeyPick.LATER_PREFS, MODE_PRIVATE).getString(k, null) },
        put = { k, v ->
            val e = getSharedPreferences(KeyPick.LATER_PREFS, MODE_PRIVATE).edit()
            if (v == null) e.remove(k) else e.putString(k, v)
            e.apply()
        })
    private var keyAskDpad: PadMapModel.Dpad? = null
    /** what the open question was drawn from (the review, round 2): another name or list puts it away */
    private var keyAskShown: KeyPick.Shown? = null

    private fun keyAsk(d: PadMapModel.Dpad) {
        // the int/1534 review: a late document on a host that went - its WAIT looked again every 3 s for good (a frozen dead host is never
        // ready), keeping it whole; the next host asks at its own next padmap
        if (sendsGone()) return
        if (!::setupView.isInitialized || !::startView.isInitialized) return
        keyAskDpad = d
        val name = d.name
        val cands = if (name.isNullOrEmpty() || CharKey.of(name, d.realm) != null) emptyList() else d.picks
        val run = LauncherHooks.gameStartSec
        val fight = homeView.inFight()
        val busy = (!keyAskOpen && (setupView.visibility == View.VISIBLE || setupWaiting != null)) || setupBusy || setupLoading ||
            reloadAt != 0L || loginPrompt.isOpen || newSpellAsking != 0 || newSpellBinding != 0 ||
            interactView.visibility == View.VISIBLE || dialogView.visibility == View.VISIBLE || spellsOverlay.visibility == View.VISIBLE
        val ready = room == Room.HOME && !homeView.homeGuestWanted() && capHolder.isEmpty() && !busy &&
            (startView.visibility != View.VISIBLE)
        val later = name != null && !keyAskOpen && keyAskLater.isLater(name, KeyPick.laterMark(d.loginStamp, run))
        val sentAgo = if (keyAskSentAt == 0L) null else SystemClock.elapsedRealtime() - keyAskSentAt
        val changed = keyAskOpen && keyAskShown != name?.let { KeyPick.Shown(it, cands) }
        // the 1515 merge into movable Home: Home's edit mode (open or parked) and the question never both own the controller - the
        // question waits for edit mode to end (HomeView.editBlocked keeps edit mode from opening while the question is up)
        val editing = homeView.editPresent
        when (KeyPick.decide(cands, keyAskOpen, later, sentAgo, ready, fight, changed, editing)) {
            KeyPick.Act.NONE -> return
            KeyPick.Act.WAIT -> { ui.removeCallbacks(keyAskTick); ui.postDelayed(keyAskTick, 3_000L); return }
            KeyPick.Act.CLOSE -> {
                Log.i(HomeView.TAG, "key question: put away (${if (cands.isEmpty()) "the key is known" else if (changed) "the question changed" else if (editing) "Home's edit mode" else "a fight"})")
                keyAskOpen = false; keyAskWaitId++; keyAskShown = null
                setupView.close(); setupPadOff()
                if (cands.isNotEmpty()) { ui.removeCallbacks(keyAskTick); ui.postDelayed(keyAskTick, 3_000L) }
                return
            }
            KeyPick.Act.ASK -> {}
        }
        val who = name ?: return
        keyAskOpen = true
        keyAskShown = KeyPick.Shown(who, cands)
        Log.i(HomeView.TAG, "key question: ask (${cands.size} saved places)")
        val show = {
            setupView.choose(Tr.t(KeyPick.TITLE), KeyPick.options(who, cands), Tr.t(KeyPick.FOOTER), KeyPick.LATER,
                onPick = { i -> keyAnswer(who, KeyPick.pickOf(i, cands)) }, onLater = { keyLater(who) })
        }
        setupWaiting = show
        val wait = ++keyAskWaitId
        if (!setupPadOn()) { setupWaiting = null; show() ; return }
        ui.postDelayed({ if (wait == keyAskWaitId && keyAskOpen && setupWaiting === show) setupShowAnyway("key question: no hold") }, 6_000L)
    }

    private val keyAskTick = Runnable { keyAskDpad?.let { runCatching { keyAsk(it) }.onFailure { e -> Log.w(HomeView.TAG, "key question failed", e) } } }

    /** A: the choice to the add-on (padtab 39, 38, 37, then its code); asked again only if the add-on still asks after a while */
    private fun keyAnswer(who: String, index: Int?) {
        if (!keyAskOpen) return
        keyAskOpen = false; keyAskWaitId++; keyAskShown = null
        val sent = KeyPick.cells(index)?.let { padTabTap(it) } ?: false
        keyAskSentAt = SystemClock.elapsedRealtime()
        Log.i(HomeView.TAG, "key question: ${if (index == null) "a new character" else "saved place $index"} ${if (sent) "sent" else "NOT sent"}")
        setupView.close(); setupPadOff()
        ui.removeCallbacks(keyAskTick); ui.postDelayed(keyAskTick, KeyPick.ANSWER_WAIT_MS + 500L)
        keyAskLater.answered(who)
    }

    /** B: later - no key this game run (nothing per character is written); asked again at the next login */
    private fun keyLater(who: String) {
        if (!keyAskOpen) return
        keyAskOpen = false; keyAskWaitId++; keyAskShown = null
        keyAskLater.said(who, KeyPick.laterMark(keyAskDpad?.loginStamp, LauncherHooks.gameStartSec))
        Log.i(HomeView.TAG, "key question: later (asked again at the next login)")
        setupView.close(); setupPadOff()
    }

    private fun dpadAsk(d: PadMapModel.Dpad) {
        val key = dpadKey(d) ?: return
        if (d.colOn == null || d.colOff == null) return
        val prefs = getSharedPreferences("dpad", MODE_PRIVATE)
        // b139 (the user, 2026-10-07: "I think that I want to have them on by default and then still have the prompt when its able to. for new characters specifically it would be great if we could keep the loading screen during the cutscene"): an unasked character gets the toolbar ON by default and the prompt still comes; the add-on's "want" that OUR default
        // tap set is not an answer while the prompt is owed ("owed_<key>", kept across restarts)
        val owed = prefs.getBoolean("owed_$key", false)
        // issue #136 (the player, 2026-11-11: "Cannot disable DsWoW toolbar from settings"): the decision is DpadChoice's - an explicit
        // choice stays pending (re-sent, the prompt never runs) until the add-on says it; at a run's first word the app's choice wins
        val stored = if (prefs.contains(key)) prefs.getBoolean(key, false) else null
        val pending = prefs.getBoolean("pend_$key", false)
        val run = LauncherHooks.gameStartSec
        val now = SystemClock.elapsedRealtime()
        val act = DpadChoice.decide(d.want, stored, pending, owed, dpadRun[key] != run, homeView.inFight(),
            dpadSentAt[key]?.let { now - it })
        if (act != DpadChoice.Act.Wait && act != DpadChoice.Act.Ask) dpadRun[key] = run
        when (act) {
            DpadChoice.Act.None, DpadChoice.Act.Wait -> return
            DpadChoice.Act.Confirm -> {
                // issue #136 review (2026-11-11): also a pre-update Settings switch's owed flag (DpadChoice.held)
                prefs.edit().remove("pend_$key").remove("owed_$key").apply(); dpadSentAt.remove(key)
                Log.i(HomeView.TAG, "dpad: the game has the choice $stored for $key"); return
            }
            is DpadChoice.Act.Adopt -> { prefs.edit().putBoolean(key, act.want).apply(); Log.i(HomeView.TAG, "dpad: the game's choice ${act.want} kept for $key"); return }
            is DpadChoice.Act.Send -> {
                dpadSentAt[key] = now
                prefs.edit().putBoolean("pend_$key", true).remove("owed_$key").apply()
                Log.i(HomeView.TAG, "dpad: send the choice ${act.on} for $key (${act.why})")
                dpadTap(d, act.on); return
            }
            DpadChoice.Act.Ask -> {}
        }
        if (setupView.visibility == View.VISIBLE || (startView.visibility == View.VISIBLE && !setupLoading) || homeView.inFight() || setupWaiting != null) return
        if (!owed) prefs.edit().putBoolean("owed_$key", true).apply()
        // b133 (the user: "The actual text prompt for the dpad controls needs to be updated"; the user's pick "Pairs, 2 lines"): today's
        // DS WoW toolbar - the plain D-pad left Chat, right Map, up the radial, down the Home bar, in fights too
        val b = arrayListOf(ToolbarMirror.promptLine(d.dirs), "Up: the radial     Down: the Home bar", "Works in fights too")
        Log.i(HomeView.TAG, "dpad: ask $key")
        val show = show@{
            // issue #136: answered meanwhile (the Settings row): no default ON tap, no prompt
            if (!prefs.getBoolean("owed_$key", false)) { Log.i(HomeView.TAG, "dpad prompt: dropped (already chosen for $key)"); setupPadOff(); return@show }
            // b139: ON by default the moment the game takes taps again, then the prompt asks to keep it
            spellsTap(d.colOn)
            setupLoadingDone()
            setupView.ask(CompanionSetup.Prompt("Keep the DS WoW toolbar on your D-pad?", b,
                "No turns it off (your own D-pad). Change it any time in the Controller room (DS tab)."), "Yes", "No",
                onYes = { dpadChoose(d, true, "the prompt's Yes"); setupView.close(); setupPadOff() },
                onNo = { dpadChoose(d, false, "the prompt's No"); setupView.close(); setupPadOff() })
        }
        // b137 (the user's pick "(a) Show once ready": "if I let the cutscene play out then it takes a while"): on Home the prompt WAITS,
        // unseen, while the app asks the game for the controller; it shows the moment the game hands it over (right after the intro
        // cinematic, or at once when it is skipped), A / B working from its first frame. Where Home cannot hold, it shows at once,
        // touch only, as before
        // b138 (the user on b137: "I made a new charactor and did not get the prompt after the cutscene at all"; measured: "waits"
        // logged, NOT ONE hold asked - the waiting prompt was stored only after the first ask, which saw none and stopped): stored
        // FIRST. And it never vanishes: no hold within SETUP_SHOW_ANYWAY_MS (or a refusal) shows it anyway, touch first, A / B when
        // the hold lands
        setupWaiting = show
        val wait = ++setupWaitId
        if (setupPadOn()) {
            Log.i(HomeView.TAG, "dpad prompt: waits for the game's controller")
            // b139: DS Forever's loading screen stays up while the game ignores us (a new character's intro cutscene)
            setupLoading = true
            startView.line = "Loading your character"
            startView.visibility = View.VISIBLE
            ui.postDelayed({ if (wait == setupWaitId) setupShowAnyway("no hold after ${SETUP_SHOW_ANYWAY_MS / 1000} s") }, SETUP_SHOW_ANYWAY_MS)
        } else { setupWaiting = null; show() }
    }

    /** b139: the start screen is up for the waiting D-pad prompt (the first documents do not take it down meanwhile) */
    private var setupLoading = false
    private fun setupLoadingDone() {
        if (!setupLoading) return
        setupLoading = false
        if (reloadAt == 0L) startView.visibility = View.GONE
    }

    /** b137: the D-pad prompt that shows once the game hands Home the controller (null = none waiting) */
    private var setupWaiting: (() -> Unit)? = null
    private var setupWaitId = 0          // b138: a show-anyway timer acts only for the prompt it was set for

    /** b138: the waiting prompt shows now, touch only; the asks go on and A / B arrive with the hold */
    private fun setupShowAnyway(why: String) {
        val w = setupWaiting ?: return
        setupWaiting = null
        Log.i(HomeView.TAG, "dpad prompt: shown without the controller ($why)")
        w()
        setupView.padOn = setupHeld          // the ask loop already running goes on; A / B arrive with the hold
    }

    /**
     * b130 (the user, 2026-10-07: "When loading in on a new charactor can we put button glyphs on the setup prompt? A for yes b for no?"): while the D-pad prompt shows ON HOME with nothing of Home's holding the controller, the app holds the guest "home",
     * so A / B press the prompt's buttons and never reach the game. Anywhere else the prompt stays touch-only (a room holds its own).
     */
    private var setupPad = false
    /** b132 (the user on b131: "The prompt has the glyphs but a and b isn't actually working"; measured: the ONE hold tap went out
     *  1.5 s after a new character's first document and was never answered - the load swallowed it): the hold is asked again every
     *  second until the game answers (SETUP_HOLD_TRIES at most), and the A / B glyphs show only once it holds, so a press never also
     *  reaches the game (A = Jump) */
    private var setupHeld = false
    private var setupTry = 0
    /** issue 649: when the asks began (epoch ms): a game end or a new game since then ends them ([SetupHold]) */
    private var setupAskSince = 0L
    /** true when Home can hold the controller for the prompt and has started asking */
    private fun setupPadOn(): Boolean {
        if (room != Room.HOME || homeView.homeGuestWanted() || capHolder.isNotEmpty()) return false
        setupPad = true; setupHeld = false; setupTry = 0; setupAskSince = System.currentTimeMillis()
        setupView.padOn = false
        setupAskHold()
        return true
    }
    private fun setupAskHold() {
        // int/1534 (found by HostsReleasedTest's fight test: the cast bar question open as the host went): a host that went never asks
        // again - this asks every 2 s for as long as the prompt is open, so a dead host stayed queued whole and tapped the game's guest
        // "home" hold for nobody, for good
        if (ends.ended) return
        if (!setupPad || setupHeld || (setupWaiting == null && setupView.visibility != View.VISIBLE)) return
        // issue 649 (the game closed during the character's load; the asks went on ~90 min, "try 2715", the bottom screen on "Loading
        // your character"): the game gone ends the wait and its loading screen; the asks stop after SetupHold.MAX_TRIES (touch only)
        val inLauncher = LauncherHooks.pkg != null && PlayModes.current != PlayMode.STREAM
        when (SetupHold.next(inLauncher, LauncherHooks.gameUp(), GameLife.endedAt, GameLife.startedAtMs, setupAskSince, setupTry)) {
            SetupHold.Next.GAME_GONE -> { setupGameGone("the game is not running"); return }
            SetupHold.Next.TRIES_SPENT -> {
                Log.i(HomeView.TAG, "dpad prompt: hold asks stopped after $setupTry tries (the prompt stays, touch only)")
                setupShowAnyway("no hold after $setupTry tries")
                return
            }
            SetupHold.Next.ASK -> {}
        }
        // b137: never take the controller from a room the player opened meanwhile (or a module of Home's): skip, ask again later
        if (room != Room.HOME || homeView.homeGuestWanted()) { ui.postDelayed({ setupAskHold() }, 2_000L); return }
        val sent = guestTap(GuestPad.cells(questsPad, "home", hold = true))
        Log.i(HomeView.TAG, "dpad prompt: hold ${if (sent) "asked" else "NOT sent"} (try ${setupTry + 1})")
        // b136 (the user on b135: "The new setup prompt is missing the button glyphs and inputs"; measured: a new character's first
        // load ignored every pad tap for ~85 s, 21:22:55 -> 21:24:19, and the 15 s of asks ran out): asked for as long as the prompt
        // is open - every second for the first SETUP_HOLD_TRIES, then every 2 s
        ui.postDelayed({ setupAskHold() }, if (++setupTry < SETUP_HOLD_TRIES) 1_000L else 2_000L)
    }
    /** the game's answer for the guest "home" while the prompt wants it */
    private fun setupHoldAck(msg: JSONObject) {
        if (!setupPad || msg.optString("op") != "hold") return
        setupHeld = msg.optBoolean("ok") && msg.optString("why") != "pending"
        // b137: the waiting prompt shows now, its A / B live from the first frame; b138: a refusal shows it too (touch first)
        if (setupHeld) setupWaiting?.let { setupWaiting = null; it() }
        else if (newSpellAsking != 0) { newSpellRetry("the game said no: ${msg.optString("why")}"); return }
        else setupShowAnyway("the game said no: ${msg.optString("why")}")
        setupView.padOn = setupHeld
        Log.i(HomeView.TAG, "dpad prompt: ${if (setupHeld) "held - A / B press it" else "hold not given (${msg.optString("why")})"}")
    }
    /**
     * issue 649: the game ended, its screen went or a new game started while the D-pad prompt waited on it: the wait, its show-anyway
     * timer, its asks and its "Loading your character" screen all end (no release tap: there is no game to take it). The prompt is
     * still owed, so the next game in the world asks again.
     */
    private fun setupGameGone(why: String) {
        if (!setupPad && !setupLoading && setupWaiting == null) return
        Log.i(HomeView.TAG, "dpad prompt: wait cleared ($why; ${setupTry} asks)")
        runCatching { DiagLog.event("app", "dpad prompt: wait cleared ($why)") }
        setupWaitId++                                 // the show-anyway timer set for it acts no more
        setupWaiting = null
        setupPad = false; setupHeld = false; setupTry = 0; setupAskSince = 0L
        setupView.padOn = false
        setupLoadingDone()
    }

    private fun setupPadOff() {
        setupWaiting = null
        setupLoadingDone()
        if (!setupPad) return
        setupPad = false; setupHeld = false; setupView.padOn = false
        if (!homeView.homeOwnGuestWanted()) guestTap(GuestPad.cells(questsPad, "home", hold = false))
        Log.i(HomeView.TAG, "dpad prompt: free")
    }

    /** the Settings row: true = the router mode on (cols.on), false = fully off (cols.off); refused in a fight (one red pulse) */
    private fun dpadSet(on: Boolean) {
        val d = lastDpad ?: run { Log.w(HomeView.TAG, "dpad: the Settings switch to $on not kept (no toolbar word from the game yet)"); return }
        dpadChoose(d, on, "the Settings row")
    }

    /**
     * issue #136 (2026-11-11): THE PLAYER'S CHOICE (the Settings row, the prompt's Yes / No): kept, the owed prompt cleared (its default
     * ON tap no longer runs), PENDING until the add-on's padmap says it ([DpadChoice]: re-sent then, and at the next game run), and sent
     * now. A refused tap (the game closed or not taking taps) is logged; the choice is not lost.
     */
    private fun dpadChoose(d: PadMapModel.Dpad, on: Boolean, from: String, tap: Boolean = true) {
        val key = dpadKey(d)
        if (key == null) Log.w(HomeView.TAG, "dpad: $from chose $on but no character is known; sent, not kept")
        else {
            getSharedPreferences("dpad", MODE_PRIVATE).edit().putBoolean(key, on).putBoolean("pend_$key", true).remove("owed_$key").apply()
            dpadSentAt[key] = SystemClock.elapsedRealtime()
            Log.i(HomeView.TAG, "dpad: $from chose $on for $key (kept until the game says it)")
        }
        settings.homeSection.dpadChanged()
        if (tap) dpadTap(d, on)
    }

    /** the toolbar word as the Settings row shows it: the pending choice over the add-on's ([DpadChoice.shown]) */
    private fun dpadShown(d: PadMapModel.Dpad): PadMapModel.Dpad {
        val key = dpadKey(d) ?: return d
        val prefs = getSharedPreferences("dpad", MODE_PRIVATE)
        val w = DpadChoice.shown(d.want, if (prefs.contains(key)) prefs.getBoolean(key, false) else null, prefs.getBoolean("pend_$key", false),
            prefs.getBoolean("owed_$key", false))
        return if (w == d.want) d else d.copy(want = w)
    }

    /** one toolbar tap (Book b15's dpad-on / dpad-off); a refusal is logged (issue #136: it was silent) */
    private fun dpadTap(d: PadMapModel.Dpad, on: Boolean) {
        val col = (if (on) d.colOn else d.colOff) ?: run { Log.w(HomeView.TAG, "dpad: no ${if (on) "dpad-on" else "dpad-off"} cell (an older Spells add-on)"); return }
        TapBridge.tap(this, spellsPad, "spells", col) { why -> Log.w(HomeView.TAG, "dpad: the ${if (on) "on" else "off"} tap did not reach the game ($why); kept, sent again when the game takes it") }
    }

    /** the Controller tab's cells (spells' own rows `talents` 11-39 and `talentn` 36 / 37), in order: picks, then at most ONE action */
    // ---------------------------------------------------------------- feat/dungeon-atlas: THE MAP ROOM BY ITSELF IN A DUNGEON
    private val dungeonAuto = DungeonAutoRoom(Room.MAP)
    private var dungeonAutoShowing = false
    private val dungeonAutoRetry = Runnable { dungeonAutoStep() }

    /** a switch waits while the player is busy: a fight, a text entry (the game's text field, the chat keyboard), a confirm or a
     *  pop-up (the game's dialogs, the pause wheel, a radial, the sign-in prompt) */
    private fun dungeonAutoBlocked(): Boolean =
        (::homeView.isInitialized && homeView.inFight()) || lastBook?.combat == true ||
            (::dialogView.isInitialized && dialogView.showing()) ||
            (::interactKb.isInitialized && interactKb.isShown) || (::targetRadialKb.isInitialized && targetRadialKb.isShown) ||
            (room == Room.CHAT && ::chatView.isInitialized && chatView.ownsStart()) ||
            (::pauseView.isInitialized && pauseView.isOpen) || (::radialView.isInitialized && radialView.isOpen) ||
            (::loginPrompt.isInitialized && loginPrompt.isOpen) || tradOpen()

    private fun dungeonAutoStep() {
        ui.removeCallbacks(dungeonAutoRetry)
        dungeonAuto.step(room, dungeonAutoBlocked())?.let { r ->
            dungeonAutoShowing = true
            try { show(r) } finally { dungeonAutoShowing = false }
        }
        if (dungeonAuto.pending) ui.postDelayed(dungeonAutoRetry, DUNGEON_AUTO_RETRY_MS)
    }

    private fun padTabTap(cells: List<Pair<String, Int>>): Boolean = TapBridge.taps(this, talentsPad ?: spellsPad, cells)

    /**
     * THE WATCH LIST BACK after an unclean end ([QuestWatchKeep]; the user's "Restore silently"): the game's own "watch" action for each
     * quest (Quests' qpick + qact WATCH, the same pair the Quests room's Track sends), one every [WATCH_GAP_MS], never in a fight.
     */
    private fun restoreWatches(back: List<QuestWatchKeep.Q>) {
        Log.i(HomeView.TAG, "quest watch: restoring ${back.size} after an unclean end: ${back.joinToString(",") { it.id.toString() }}")
        fun step(i: Int) {
            if (i >= back.size) { Log.i(HomeView.TAG, "quest watch: restore sent"); return }
            if (homeView.inFight()) { Log.i(HomeView.TAG, "quest watch: a fight: the rest (${back.size - i}) not sent"); return }
            val q = back[i]
            val cells = QuestPad.cells(questsPad, QuestPad.Act.WATCH, q.slot)
            val ok = cells != null && TapBridge.taps(this, questsPad, cells) { why -> Log.i(HomeView.TAG, "quest watch: ${q.id}: tap failed: $why") }
            Log.i(HomeView.TAG, "quest watch: ${q.id} ${if (ok) "sent" else "not sent"}")
            ui.postDelayed({ step(i + 1) }, WATCH_GAP_MS)
        }
        step(0)
    }

    /**
     * A CLEAN EXIT FIRST ([CleanExit]; the user's "Both" ruling after test20): the game's own Exit Game cell (Spells' secure gamemenu
     * row: "/quit", which writes SavedVariables), then wait for the game to go; [done] says whether the old close is still needed.
     */
    // THE GAME'S PIN ON THE ROUTE (b-route-waypoint, the user's pick): RouteWaypoint decides the taps of Map.lua's row "uwp"
    private val routeWp = RouteWaypoint()
    private fun routePinTick() {
        polestarTick()
        // 2026-11-04 (the user: "it happens immidiatly when I track a quest thats exactly the cause", then "No pin at all"): every pin
        // move is up to 21 mouse clicks on the top screen, and each one shows the game's cursor. The app never moves the game's pin;
        // the game's own super-track points at the quest, the bottom screen's map still draws the route
        if (!RouteWaypoint.PIN_ON) return pinState("none: off (the game's pin is never moved: each move is mouse clicks)")
        val pad = questsPad ?: return pinState("none: no quests pad yet")
        if (pad.optJSONObject("rows")?.has(RouteWaypoint.ROW) != true) return pinState("none: the add-on has no \"${RouteWaypoint.ROW}\" row (an older add-on, or the pad's row budget full)")
        val want = mapView.routePin(); pinState(mapView.pinWhy)
        val cols = routeWp.tick(want, SystemClock.elapsedRealtime(), mapView.pinMore, mapView.pinRouting, quest = mapView.gameFocusQuest())
        if (cols.isEmpty()) return
        Log.i("WCMAP", "route pin: tap $cols (${mapView.pinWhy})")
        TapBridge.taps(this, pad, cols.map { RouteWaypoint.ROW to it }) { why -> Log.i("WCMAP", "route pin: tap failed: $why") }
    }

    // why the game's pin is or isn't set, logged once per change (test13: no checkpoint marker on the compass, and no line said why)
    private var pinStateLast = ""
    private var pinStateAt = 0L
    /** the pin's why, logged when it CHANGES (its "N yd ahead" aside: test70 logged it 4-5 times a second while walking) or every 5 s */
    private fun pinState(why: String) {
        val key = why.replace(Regex(""", \d+ yd ahead"""), "")
        val now = SystemClock.elapsedRealtime()
        if (key != pinStateLast || now - pinStateAt >= 5_000L) { pinStateLast = key; pinStateAt = now; Log.i("WCMAP", "route pin: $why") }
    }

    /** hub57: one bound "Polestar: next / previous step" press (Hub's WowCompanionPadPolestarNext / Prev barcmd): the Map room's own
     *  step through the one Polestar menu ([PolestarStepChoice.command]); a refusal on the short line over the room (the pause wheel's).
     *  No room may draw the menu (Home): the host ticks its wait until the answer, so a lost one never keeps the next press waiting */
    private fun polestarStepCommand(next: Boolean) {
        val m = questsView.psMenu
        val say: (String) -> Unit = { line -> if (::pauseView.isInitialized) pauseView.note(line) }
        Log.i("WCMAP", "polestar ${if (next) "next" else "previous"} step: the bound command")
        if (!PolestarStepChoice.command(m, next, say)) return
        ui.removeCallbacks(psStepTick)
        psStepTicks = 0
        ui.postDelayed(psStepTick, PS_STEP_TICK_MS)
    }
    private var psStepTicks = 0

    /**
     * hub58 / PadMap m170 "POLESTAR MENU" ON ANY BUTTON (the user's pick, 2026-11-17): the X route of the Map room and Home's light blue
     * row - in the Map room the menu over the room (on the path choice when one waits); anywhere else the Quests room's Polestar tab
     * (likewise on the waiting path choice). No Polestar (not the tracker, not answering): the short refusal "No Polestar step", over
     * the Map room or on the pause wheel's line (as the step commands say it).
     */
    private fun polestarMenuCommand() {
        val can = questsView.psShows()
        Log.i("WCMAP", "polestar menu: the bound command in ${room.name}${if (can) "" else ": no Polestar"}")
        if (!can) {
            if (room == Room.MAP) worldMapRoom.sayLine(PolestarSkip.NO_STEP_LINE)
            else if (::pauseView.isInitialized) pauseView.note(PolestarSkip.NO_STEP_LINE)
            return
        }
        if (room == Room.MAP) { worldMapRoom.openPolestarMenu(); return }
        questsView.openPolestar(path = mapView.polestarChoose())
        if (room != Room.QUESTS) show(Room.QUESTS)
    }
    private val psStepTick: Runnable = object : Runnable {
        override fun run() {
            if (shell.hostGone()) return
            val m = questsView.psMenu
            m.tick(System.currentTimeMillis(), active = false)
            if (m.busy && ++psStepTicks < PS_STEP_TICKS) ui.postDelayed(this, PS_STEP_TICK_MS)
        }
    }

    /** pk3: when a Skip / Previous was last picked on the pause wheel (uptime ms, 0 none): its answer's refusal goes on the wheel's line */
    private var psWheelAt = 0L

    /** pk1: one Skip ([prev] false) or Previous on Map.lua's "pnav" row (38 then 10 / 11; the one tap worker keeps it apart from
     *  PolestarNav's batches). False = not sent (an older add-on, the game not live) */
    /** the Journal tab's dungeon [k]: its item tooltips asked for on the pause row (Radial pr6: the bank, then the column) */
    private fun journalTipsTap(k: Int): Boolean {
        val pad = questsPad ?: return false
        val (bank, col) = DjTab.tipCols(k) ?: return false
        return TapBridge.tapsSpaced(this, pad, listOf(HomePauseModel.ROW to bank, HomePauseModel.ROW to col), 120L) { why ->
            Log.i("WCMAP", "journal tooltips: tap failed: $why")
        }
    }

    private fun polestarSkipTap(prev: Boolean): Boolean {
        val pad = questsPad ?: return false
        if (pad.optJSONObject("rows")?.has(PolestarNav.ROW) != true) return false
        val cols = PolestarSkip.cols(prev)
        Log.i("WCMAP", "polestar ${if (prev) "previous" else "skip"}: tap $cols")
        return TapBridge.tapsSpaced(this, pad, cols.map { PolestarNav.ROW to it }, 120L) { why -> Log.i("WCMAP", "polestar skip: tap failed: $why") }
    }

    // fix/desk-click-switch (the user, 2026-11-19: Polestar on the PC "is still not on my step"): the guide and step last seen live are
    // kept per character; a stream session's first PC guide is put on them once ([PolestarHandoff]); the player's press ends it
    private val psHandoff = PolestarHandoff()
    private var psHandoffStreaming = false
    private var psHandoffOpened = false
    private fun polestarHandoff(msg: JSONObject) {
        val g = PolestarTab.Guide.parse(msg) ?: return
        val ch = GameUi.character ?: return
        val prefs = getSharedPreferences(PolestarHandoff.PREFS, MODE_PRIVATE)
        val key = PolestarHandoff.key(ch)
        val now = System.currentTimeMillis()
        val streaming = PlayGate.streamingNow()
        if (streaming != psHandoffStreaming) { psHandoffStreaming = streaming; psHandoff.reset(); psHandoffOpened = false }
        val m = questsView.psMenu
        if (streaming && !psHandoff.finished) {
            val saved = PolestarHandoff.Saved.parse(prefs.getString(key, null))
            when (val a = psHandoff.onGuide(g, saved, homeView.inFight())) {
                PolestarHandoff.Act.None -> {}
                PolestarHandoff.Act.Open -> { Log.i("WCMAP", "polestar handoff: the PC is on another guide; its tabs asked"); psHandoffOpened = true; m.open(now, force = true) }
                is PolestarHandoff.Act.Continue -> { Log.i("WCMAP", "polestar handoff: continue tab ${a.tab}"); m.frame(PolestarTab.CONTINUE, a.stamp, listOf(a.tab)) }
                is PolestarHandoff.Act.Look -> { Log.i("WCMAP", "polestar handoff: look at step ${a.step}"); m.frame(PolestarTab.LOOK, a.stamp, PolestarTab.two(a.step)) }
                is PolestarHandoff.Act.Back -> { Log.i("WCMAP", "polestar handoff: back to the live step"); m.frame(PolestarTab.BACK, a.stamp) }
                is PolestarHandoff.Act.Done -> Log.i("WCMAP", a.line)
            }
            // the menu told open only for the hand-off, and no room shows it: told closed again (after the frames in flight)
            if (psHandoff.finished && psHandoffOpened && m.shownIn == null) { psHandoffOpened = false; m.close() }
            if (!psHandoff.finished) return
        }
        // the newest place either side (Local, or the stream once its hand-off is over): what the next stream starts on
        PolestarHandoff.Saved.of(g, now)?.let { s ->
            val old = PolestarHandoff.Saved.parse(prefs.getString(key, null))
            if (old == null || old.gs != s.gs || old.shown != s.shown || old.live != s.live) prefs.edit().putString(key, s.json().toString()).apply()
        }
    }

    // POLESTAR AS THE ROUTER (b-route-polestar): PolestarNav decides the taps of Map.lua's row "pnav" (only while the setting is Polestar;
    // switching away cancels its guidance)
    /** cpin1: what the top-screen compass was told of the custom pin ([CustomPinTell]) */
    private val pinTell = CustomPinTell()
    private fun polestarTick() {
        val pad = questsPad ?: return
        if (pad.optJSONObject("rows")?.has(PolestarNav.ROW) != true) return          // an older add-on: no Polestar bridge
        // pn4 (the user, 2026-11-11): the add-on is told while the light blue Polestar row holds (its compass leads to Polestar's goal);
        // int/1429: the same word is ps4's "row picked" (PadMap m132's starter item on Y): ONE sender, this tick (PolestarPickTell folded in)
        val cols = mapView.polestar.tick(mapView.polestarGoal(), SystemClock.elapsedRealtime(), mapView.polestarHolds())
        if (cols.isEmpty()) {
            // pq1: Polestar's automation, when our choice differs from the one the add-on holds (its own batch: never inside a GO's digits)
            val q = PolestarQol.taps(GameUi.character, SystemClock.elapsedRealtime())
            if (q.isNotEmpty()) {
                Log.i("WCMAP", "polestar automation: tap $q")
                TapBridge.tapsSpaced(this, pad, q.map { PolestarNav.ROW to it }, 120L) { why -> Log.i("WCMAP", "polestar automation: tap failed: $why") }
                return
            }
            // cpin1 (the user, 2026-11-30: "Yes, add it"): the focused custom pin to the top-screen compass (Map.lua WC.cpin), on the
            // same row, its own batch (never inside Polestar's digits); none once when it is cleared, reached or unfocused
            val p = pinTell.tick(CustomPinTell.want(CustomPin.pin, CustomPin.focused), SystemClock.elapsedRealtime())
            if (p.isNotEmpty()) {
                Log.i("WCMAP", "custom pin: compass tap $p")
                TapBridge.tapsSpaced(this, pad, p.map { PolestarNav.ROW to it }, 120L) { why ->
                    if (TapShape.note == null) pinTell.lost()                    // (refused by the screens: every tick would say it again)
                    Log.i("WCMAP", "custom pin: tap failed: $why") }
            }
            return
        }
        Log.i("WCMAP", "polestar: tap $cols")
        // spaced (the user, 2026-11-11: the Polestar path never showed): a cell swallows a second press within 0.25 s, so a target like
        // "1, 34, 1" lost its second digit, the add-on never had all seven and never asked Polestar (RouteWaypoint spaces its digits too)
        TapBridge.tapsSpaced(this, pad, cols.map { PolestarNav.ROW to it }, 120L) { why ->
            // (ps4: the row's word said again; the 1690 review: not when the screens refuse every tap - ten times a second while walking then)
            if (TapShape.note == null) mapView.polestar.lost()
            Log.i("WCMAP", "polestar: tap failed: $why") }
    }

    /**
     * feat/pause-power: CLOSE DS FOREVER from the pause menu's power button ([PausePower.Sequence]): Local = the safe close's clean exit
     * then the app; Streaming = the game's own Exit Game tapped over the stream, Desktop's end_session, then the app
     */
    private val powerOff by lazy {
        PausePower.Sequence(
            streaming = { SetupBridge.endSession != null },
            gameUp = { LauncherHooks.gameUp() },
            cleanExit = { LauncherHooks.cleanExit },
            quitTap = { quitTapOverStream() },
            endSession = { SetupBridge.endSession },
            quitApp = { force ->
                ui.post {
                    val q = LauncherHooks.quitApp
                    if (q == null) Log.i("WCSETUP", "power: no launcher to close (the companion app alone): nothing closes") else q(force)
                }
            },
            log = { Log.i("WCSETUP", it) },
        )
    }

    /** streaming: the game's own Exit Game (Spells' secure gamemenu row) tapped over the stream, as the clean exit taps it locally:
     *  true = asked (Desktop waits for it before closing the window); never in a fight or at the login screen (CleanExit's route) */
    private fun quitTapOverStream(): Boolean {
        val route = CleanExit.route(lastAddonAt, SystemClock.elapsedRealtime(), homeView.inFight(), CleanExit.quitCol(lastGameMenu))
        if (route !is CleanExit.Route.Quit) { Log.i("WCSETUP", "power: no Exit Game tap over the stream (${(route as CleanExit.Route.Force).why})"); return false }
        return TapBridge.tap(this, questsPad, GameMenuModel.ROW, route.col) { r -> Log.i("WCSETUP", "power: Exit Game tap refused ($r)") }
    }

    private fun cleanExit(why: String, done: (Boolean) -> Unit) {
        // every route line is logged AND kept, so the safe close's own "done" line can repeat it (tracking: the WCSETUP lines rolled
        // out of logcat before they were read)
        fun say(line: String) { Log.i("WCSETUP", line); LauncherHooks.lastCleanExit = line }
        val route = CleanExit.route(lastAddonAt, SystemClock.elapsedRealtime(), homeView.inFight(), CleanExit.quitCol(lastGameMenu))
        if (route is CleanExit.Route.Force) { say("clean exit ($why): ${route.why}: the old close"); done(true); return }
        val col = (route as CleanExit.Route.Quit).col
        val sent = TapBridge.tap(this, questsPad, GameMenuModel.ROW, col) { r -> say("clean exit ($why): tap refused ($r)") }
        if (!sent) { say("clean exit ($why): the Exit Game tap was not sent: the old close"); done(true); return }
        say("clean exit ($why): the game's own Exit Game asked (its save is written as it exits)")
        val t0 = SystemClock.elapsedRealtime()
        var retapped = false
        cleanExitWaiting = true; lastCountLogged = ""; gmRefused = null
        var lastStatusS = 0L
        val poll = object : Runnable {
            override fun run() {
                val now = SystemClock.elapsedRealtime()
                val s = (now - t0) / 1000
                if (!LauncherHooks.gameUp()) {
                    cleanExitWaiting = false
                    say("clean exit ($why): the game exited by itself after $s s")
                    QuestWatchKeep.cleanEnd()                                   // its state is written: nothing to restore next time
                    done(false); return
                }
                val acked = gmAckAt >= t0 && gmAckCol == col
                // the game's own QUIT countdown, as Radial r12's "gamemenu" documents count it (null = none showing)
                val gm = lastGameMenu
                val countLeft = if (gm != null && gm.optString("count") == "quit" && gm.has("left")) gm.optInt("left") else null
                // every 5 s, where the wait stands: whether the game still speaks (a paused game goes quiet), the fight flag
                if (s >= lastStatusS + 5) {
                    lastStatusS = s
                    Log.i("WCSETUP", "clean exit ($why): waiting $s s: exit cell ${if (acked) "answered" else "silent"}, countdown " +
                        "${countLeft?.let { "$it s left" } ?: "none seen"}, the game last spoke ${(now - lastAddonAt) / 1000} s ago, " +
                        "fight ${homeView.inFight()}")
                }
                // issue 644 (the owner's pick 2026-12-01, "Cancel the exit"): for DS Forever's own Exit / power Close, the countdown
                // cancelled = the player changed their mind: the exit is called off (LauncherHooks.cleanExitCancelled, then done)
                val cancelled = gmCancelAt >= t0 && CleanExit.cancelEndsExit(why)
                when (val w = CleanExit.waitAfterTap(now - t0, acked, retapped, countLeft, gmRefused, cancelled)) {
                    CleanExit.Wait.Cancelled -> {
                        cleanExitWaiting = false
                        say("clean exit ($why): the player cancelled the game's countdown after $s s: the exit is called off, the game stays")
                        LauncherHooks.cleanExitCancelled = true
                        done(true)
                    }
                    CleanExit.Wait.Retap -> {
                        retapped = true
                        val again = TapBridge.tap(this@CompanionHost, questsPad, GameMenuModel.ROW, col) { }
                        say("clean exit ($why): no answer from the Exit cell after $s s: tapped again (${if (again) "sent" else "not sent"})")
                        ui.postDelayed(this, 500L)
                    }
                    is CleanExit.Wait.GiveUp -> { cleanExitWaiting = false; say("clean exit ($why): still running after $s s: ${w.why}: the old close"); done(true) }
                    CleanExit.Wait.On -> ui.postDelayed(this, 500L)
                }
            }
        }
        ui.postDelayed(poll, 500L)
    }

    companion object {
        /** BottomSync's "never two hosts": the CompanionHosts made and not yet destroyed in this process (the tests read it) */
        @Volatile var live = 0
            private set

        /**
         * a host made by its window ([shell]) on [base]: its onCreate, then (with [start]) its onStart. ONE WHOSE START THROWS PART WAY
         * IS TAKEN DOWN (the leak fix's review, 2026-11-26: a decode's OutOfMemoryError while it is made again right after a memory release
         * on an 8 GB unit; HostsReleasedTest): the window never got it, so nobody ever ended it - everything it had registered stayed in
         * the process' lists for good, firing into a half-made host, one more at every try of the watchdog. Now its abandon runs (the
         * snapshot back for the next try, its stop and destroy) and every registration goes (HostEnds), then the throw goes on to the
         * window as before (openBottom's catch, TopWindow's, the activity's)
         */
        fun made(base: Context, shell: HostShell, saved: Bundle?, start: Boolean = true): CompanionHost {
            val h = CompanionHost(base, shell)
            try { h.onCreate(saved); if (start) h.onStart() } catch (t: Throwable) { h.failedStart(t); throw t }
            return h
        }

        /** the 5 minutes ran out: the report saved by itself on [app] (DiagLog.onEndedByItself). Made HERE, with no host in scope: inside
         *  the host even a `runCatching { }` takes the host as its receiver, and the lambda kept it (HostsReleasedTest) */
        private fun reportAutoSave(app: Context): () -> Unit = {
            Thread({
                try { ReportFlow.autoSave(app) } catch (t: Throwable) { Log.w("WCREPORT", "auto-save failed", t) }
                SetupBridge.loginSaved()
            }, "report-autosave").start()
        }
        /** a message's source, set by [startTail] on everything the stream bridge delivers (the PC's add-ons) */
        const val SRC_KEY = "_dsf_src"
        const val SRC_PC = "pc"
        /** between two restored watches: the add-on's pick serves one action for 2 s, a pair is two taps */
        private const val WATCH_GAP_MS = 700L
        /** the router's "pause" after the app's own Start read is the same press (the doc arrives ~0.1-0.4 s later) */
        const val START_DEDUPE_MS = 800L
        /** Sleep's Log Out: the add-ons' goodbye by now, else Sleep's safe close instead */
        private const val SLEEP_LOGOUT_S = 30L
        /** hub57: a bound Polestar step's wait, ticked by the host (every 0.5 s, at most 10 s: past PolestarTab.WAIT_MS's give-up) */
        const val PS_STEP_TICK_MS = 500L
        const val PS_STEP_TICKS = 20
        const val SWEEP_ACTION = "app.dsforever.companion.KEYSWEEP"
        /** a holder seen with its room hidden this long is freed (the one rule for every room; see freeHidden) */
        private const val HIDDEN_GRACE = 3_000L
        /** combat_nav Step 3: PadOwnerSync's look while a fight lasts (a surface opening or closing needs no hook of its own) */
        private const val PAD_OWNER_TICK_MS = 150L
        /** a room left by the game's own B: its leave taps wait this long for the release (bPressed; the echo lands well within 1 s) */
        private const val B_LEAVE_MS = 1_000L
        private const val DUNGEON_AUTO_RETRY_MS = 500L              // feat/dungeon-atlas: a waiting room switch asks again
        private const val SETUP_SHOW_ANYWAY_MS = 120_000L   // b138: a waiting prompt shows by now at the latest (a new character's intro ran ~85 s)
        private const val SETUP_HOLD_TRIES = 15      // b132: the D-pad prompt's first asks a second apart; b136: then every 2 s while open
        private const val GF_RELEASE_CHECK_MS = 1_000L
        /** after Interact refuses "release npc", this long before another try */
        private const val NPC_BACKOFF = 30_000L
        /** Social's hold unconfirmed this long (the holder the interact documents report is not "social") = sent again */
        /** the Chat room's hold unconfirmed this long = sent again ([chatHold]); a needless second hold is harmless */
        /** the Spellbook's pad row: the addon claims these two columns first (AGENT_LOG "Pad owner -> spells") */

        /** moved to [GameInput]; kept under this name for the rooms that read it */
        val KEYMAP: Map<String, Int> get() = GameInput.KEYMAP
    }
}

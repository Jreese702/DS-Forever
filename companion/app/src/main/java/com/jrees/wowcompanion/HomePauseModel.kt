package com.jrees.wowcompanion

/**
 * THE RADIAL PAUSE MENU'S RULES (the user 2026-10-08, via tracking: "pressing the start button and an animation of all of the home
 * panels sliding out ... opening basically the exact radial controller menu that wow uses, including the extra pages and d pad options
 * for siting/standing and emotes"). The game's own menu is GamepadRadial (Controller UI read it from this client's source:
 * wow-companion-pulse/RADIAL_PAUSE_MENU.md); this is its rebuild on the bottom screen, no Android in it (tools/home_test runs it).
 *
 * THE USER'S ANSWERS (2026-10-08): a Home module that holds Start keeps it (map Filter, chat filter menu); it opens in fights too;
 * the slices we have no room for show GREYED ("coming later"); the Home disc is the hub (red swirl + B); the stick lights a wedge and
 * LETTING IT GO picks (no A), as the game does.
 *
 * SLICES are kept in the KIT's order (0 = up, clockwise: RadialModel.aimOf / UiKit's wheels). The game counts from EAST,
 * counter-clockwise ([fromGame]).
 */
object HomePauseModel {
    /** what a pick does: one of our rooms, a game action through the tap pad, Home's own buff list, one of the GAME'S OWN windows
     *  ([GameWindows]: Collections, Clock, Minimap Settings, Shop), or nothing yet */
    enum class Kind { ROOM, GAME, HOME, WINDOW, LATER }

    /**
     * One slice. [key] = the game's own key (gamepadradial.lua) and the kit's icon name (ricon_<key>); [label] = the English text
     * UI Art drew; [room] for a ROOM (the Room enum's name: Theme.kt is Android, the test runs without it); [cmd] for a GAME action (the tap row's cell name); [confirm] asks first (the PvP flag).
     */
    data class Slice(
        val key: String, val label: String, val kind: Kind,
        val room: String? = null, val cmd: String? = null, val confirm: Boolean = false, val tab: String? = null,
        /** pk1: greyed for now (Previous with nothing to undo): let go on, it says [offLine] and the wheel stays */
        val off: Boolean = false, val offLine: String? = null,
    ) {
        val enabled get() = kind != Kind.LATER && !off
    }

    private fun room(key: String, label: String, r: String, tab: String? = null) = Slice(key, label, Kind.ROOM, room = r, tab = tab)
    private fun later(key: String, label: String) = Slice(key, label, Kind.LATER)
    private fun game(key: String, label: String, cmd: String, confirm: Boolean = false) = Slice(key, label, Kind.GAME, cmd = cmd, confirm = confirm)
    /** feat/wheel-game-windows (the owner's ruling 2026-12-02, issue 651): the game's own window [key] ([GameWindows]) */
    private fun window(key: String, label: String) = Slice(key, label, Kind.WINDOW)

    /** the game's slice [gameIndex] (0 = east, counter-clockwise) -> the kit's slot (0 = up, clockwise) */
    fun fromGame(gameIndex: Int): Int = ((2 - gameIndex) % 8 + 8) % 8

    private fun kitOrder(game: List<Slice?>): List<Slice?> {
        val out = MutableList<Slice?>(8) { null }
        game.forEachIndexed { i, s -> out[fromGame(i)] = s }
        return out
    }

    /** feat/exit-now (the user, 2026-11-24: "an edit button added on the right set to the x button that puts them into the home edit
     *  mode"): the corner's Edit, never a slice - X or a touch folds the wheel, then Edit Home's own entry (CompanionHost.editHome) */
    val EDIT = Slice("edithome", "Edit", Kind.HOME)

    /** single screen mode (the user, 2026-11-25: "The button to shift it needs to be in the pause menu below the edit mode button"; the
     *  pick "Icon on Y"): the corner below Edit, never a slice - Y or a touch folds the wheel, then the host switches One screen / Two
     *  screens (CompanionHost.singleSwitch) */
    val SCREENS = Slice("screens", "Screens", Kind.HOME)

    /** single screen mode's hub (the pick "Straight to the game": the game is Home, Home's page a glance from the wheel): A with nothing
     *  lit, or a tap on the hub, opens Home's page over the game ([Flow.single]); two screens: the hub closes, as always */
    val HOME_GLANCE = Slice("home", "Home", Kind.HOME)

    /** the corner buttons' size and margin as UiKit draws them (UiKit.POWER_SIZE, its POWER_MARGIN), k = min(w / 1240, h / 1080) */
    const val CORNER_SIZE = 117f
    const val CORNER_MARGIN = 16f
    private fun cornerK(l: Float, t: Float, r: Float, b: Float) = minOf((r - l) / 1240f, (b - t) / 1080f)

    /** Edit's box (the top-right corner) in a canvas (left, top, right, bottom): (left, top, right, bottom) */
    fun editBox(l: Float, t: Float, r: Float, b: Float): FloatArray {
        val k = cornerK(l, t, r, b); val sz = CORNER_SIZE * k; val m = CORNER_MARGIN * k
        return floatArrayOf(r - m - sz, t + m, r - m, t + m + sz)
    }

    /** the One screen / Two screens button's box: Edit's moved down by its size and the margin - (1107, 149)-(1224, 266) on the bottom
     *  screen, (1787, 149)-(1904, 266) on single screen mode's 1920 x 1080 wheel */
    fun screensBox(l: Float, t: Float, r: Float, b: Float): FloatArray {
        val e = editBox(l, t, r, b)
        val d = (CORNER_SIZE + CORNER_MARGIN) * cornerK(l, t, r, b)
        return floatArrayOf(e[0], e[1] + d, e[2], e[3] + d)
    }

    /** Y (or a touch) on the button: nothing while it is not [offered] (a one-screen device: it is not drawn); a [refusal] = the wheel's
     *  red line, the wheel stays; else the pick (the wheel folds, then the host switches) */
    fun screensAct(offered: Boolean, refusal: String?): Act = when {
        !offered -> Act.None
        refusal != null -> Act.Refuse(SCREENS.copy(off = true, offLine = refusal))
        else -> Act.Pick(SCREENS)
    }

    /** feat/wheel-game-windows: after a game window's pick the wheel folds onto HOME (from a room: Home first), where B closes the
     *  game's window again ([GameWindows.closeFor]), as B leaves a room; never a slice */
    val WINDOW_HOME = Slice("gamewindow", "Home", Kind.HOME)

    /** feat/legacy-room: the Legacy slice's key (page 1) */
    const val LEGACY_KEY = "legacy"

    /** the Macros room (Spells s10): page 3's slice where Calendar stood, and the Game Menu's own "Macros" entry (HomePauseView) */
    val MACROS = Slice("macros", "Macros", Kind.ROOM, room = "MACROS")

    /** pk1: Polestar's Skip step / Undo skip (pm3: the undo is "Undo skip"; Home picks: MapView.polestarSkip) */
    val PS_SKIP = Slice(PolestarSkip.KEY_SKIP, PolestarSkip.SKIP_WORD, Kind.HOME)
    val PS_PREV = Slice(PolestarSkip.KEY_PREV, PolestarSkip.PREV_WORD, Kind.HOME)
    /** the line under the wheel for Previous with nothing to undo */
    const val NOTHING_LINE = "Nothing to undo"

    /** THE THREE MAIN PAGES, in the game's order per page (E, NE, N, NW, W, SW, S, SE) */
    val PAGES: List<List<Slice?>> = listOf(
        // page 1 (LEFT)
        kitOrder(listOf(
            room("lfd", "Group Finder", "GROUPFINDER"),
            // feat/legacy-room (the user's pick 2026-12-08: "Own room", opened here, greyed with the game's line until unlocked)
            room("legacy", "Legacy", "LEGACY"),
            // feat/shop-slice (the user, 2026-12-08: "make the shop button link to the shop menu on the top screen"): the game's own Shop
            window(GameWindows.STORE, "Shop"),
            room("guild", "Communities", "SOCIAL", tab = "guild"),
            room("social", "Social", "SOCIAL", tab = "friends"),
            Slice("buffs", "View Buffs", Kind.HOME),
            // feat/wheel-game-windows (the owner, 2026-12-02: "Open game windows"): the game's own windows, no longer "Coming later"
            window(GameWindows.TRACKING, "Minimap Settings"),
            // feat/collections-room (the user, 2026-12-08: "We need to develope the collection and legacy talent pages."; their pick
            // "Own room, all tabs"): Collections opens OUR room now; the game's own window is the room's "Game window" button
            room(GameWindows.COLLECTIONS, "Collections", "COLLECTIONS"),
        )),
        // page 2 (CENTRE, the one it opens on)
        kitOrder(listOf(
            room("bags", "Bags", "BAGS"),
            room("professions", "Professions", "PROFESSIONS"),
            room("character", "Character", "CHARACTER"),
            room("talents", "Talents", "TALENTS"),
            room("map", "Quest & Maps", "MAP"),
            room("chat", "Chat", "CHAT"),
            // ONE ESCAPE PRESS (the user 2026-10-09, "Escape opens it"; it replaced Spells' Start arm, which lost a race with the
            // wheel's own hold and needed a second Start): HomePauseView sends the game's Escape key, its own binding opens the menu
            game("menu", "Game Menu", "menu"),
            room("spellbook", "Spellbook", "SPELLBOOK"),
        )),
        // page 3 (RIGHT): three slices, the rest empty (hidden), as in the game; pk1 (the user, 2026-11-12: "we need to make a way to
        // skip a polestar objective"; the pick: the pause wheel too): Skip step (N) and Previous step (NW), shown only while a Polestar
        // step is ([Flow.psSkip]), Previous greyed with nothing to undo ([Flow.psPrev])
        // THE MACROS ROOM TAKES THE CALENDAR'S SLICE as it takes its bar slot (the user, 2026-11-13: "The calender can be moved up to
        // a button on the right side of the map name make it small. Use the room slot for macros."): the Calendar is Home's map-name
        // button now (HomeCalendarButton: by touch, and on the open map module's cursor)
        kitOrder(listOf(
            window(GameWindows.CLOCK, "Clock"),
            MACROS,
            PS_SKIP, PS_PREV,
            game("pvp", "PvP", "pvp", confirm = true),
            // feat/dj-pad (the user, 2026-12-08: "What about dungeon journal?"): the DungeonJournal add-on's own window on the top screen,
            // shown only while that add-on is loaded ([Flow.djHidden])
            window(GameWindows.DJ, "Dungeon Journal"),
            null, null,
        )),
    )

    /** the D-pad buttons the wheel passes to [Flow.dpad] (the reader's slot -> the direction): EVERY direction it acts on (1.0.8-test7:
     *  Left was missing from the view's own list, so its option never fired) */
    val DPAD_OPTIONS: List<Pair<Int, Int>> = listOf(PadInput.SLOT_DPAD_UP to 0, PadInput.SLOT_DPAD_RIGHT to 1, PadInput.SLOT_DPAD_DOWN to 2,
        PadInput.SLOT_DPAD_LEFT to 3)

    /** the Track Pad & Keyboard tool, Home's own (HomeView.openTypeTool), split by the user (2026-10-16: "on the left side it should be
     *  Track Pad, and on the right it should be Keyboard"): D-pad Left opens it on the Track Pad, Right on the Keyboard */
    val TRACKPAD = Slice("trackpad", "Track Pad", Kind.HOME)
    val KEYBOARD = Slice("keyboard", "Keyboard", Kind.HOME)
    /** their words on the context band, left and right of the D-pad */
    const val TRACKPAD_WORD = "Track Pad"
    const val KEYBOARD_WORD = "Keyboard"

    /**
     * D-pad DOWN: Sit / Stand, a one-shot game action like the emotes (the tap row's "sit" cell). IT CLOSES THE WHEEL (the user,
     * 2026-11-16: "pressing the sit button from the pause menu should close the pause menu"): the game's own radial keeps itself open
     * after its D-pad Sit (gamepadradial.lua: a context option, ToggleSit with no CloseRadial), so this is the user's rule over the
     * game's; every other one-shot pick (an emote, PvP, the Game Menu) already closes, as the game's slices do.
     */
    val SIT = game("sit", "Sit / Stand", "sit")

    /** D-pad UP's custom page: eight one-shot emotes (the game's order), header "Emotes" */
    val EMOTES: List<Slice?> = kitOrder(listOf("Dance", "Point", "Wave", "Kneel", "Train", "Chicken", "Angry", "Cheer")
        .map { game("emote", it, "emote_" + it.lowercase()) })

    const val PAGE_COUNT = 3
    /** the game's DEFAULT_PAGE_INDEX 2 (1-based): it always opens on the centre page */
    const val DEFAULT_PAGE = 1
    /** the custom page's index in [Flow.page] */
    const val EMOTE_PAGE = -1

    /** the line under the wheel for a greyed slice (the user's "coming later") */
    const val LATER_LINE = "Coming later"

    /** what the view must do after an input */
    sealed class Act {
        object None : Act()
        object Close : Act()
        /** a slice fired (D-pad Down's [SIT] too): the wheel closes and [slice] runs */
        data class Pick(val slice: Slice) : Act()
        /** a greyed slice was let go on: the wheel stays, its line shows */
        data class Refuse(val slice: Slice) : Act()
    }

    /**
     * THE WHEEL'S STATE: the page (0..2, or [EMOTE_PAGE]), the lit slice, and the stick's pick. The game's rules (gamepadradial.lua):
     * the stick past half lights a slice, falling back under a fifth FIRES it; a right-stick click cancels until the stick is centred
     * again; B on a main page closes, on the custom page goes back to the centre page; LB / RB step the main pages, wrapping; the
     * D-pad options fire on RELEASE (a release with no press seen is ignored).
     */
    class Flow {
        /**
         * THE ONE RADIAL BEHAVIOUR, TWO SETTINGS (the user 2026-10-09: "2 settings per radial. Tap VS hold and A to select vs release
         * select"; one pair for every wheel, defaults Tap + A; HomeSettings.radialTap / radialPickA), the consumables wheel's rules:
         * OPEN [holdOpen]: Tap = Start opens it and it stays (B / Start / the hub close); Hold = letting START go closes it, nothing picked.
         * PICK [pickA]: A = the stick only aims (the aim stays lit), A picks; Release = letting the STICK go picks (the spring-back latch),
         * A does nothing. One pick can never come twice: A never picks under Release, the stick never picks under A.
         */
        var holdOpen = false
        var pickA = false
        /** single screen mode: the hub is Home's glance ([HOME_GLANCE]), not the close */
        var single = false
        /** both at once (the older single setting): Tap + A, or Hold + Release */
        var tap: Boolean
            get() = !holdOpen && pickA
            set(v) { holdOpen = !v; pickA = v }
        var page = DEFAULT_PAGE; private set
        /** the lit slot (kit order), -1 = none */
        var pointed = -1; private set
        /** a stick click cancelled the pick: nothing lights until the stick is back in the middle */
        private var cancelled = false
        /** a stick is pushed at [pointed]; the slice it RESTED on before the current one, and since when (the spring-back latch) */
        private var aiming = false
        private var stable = -1
        private var since = 0L
        /** RELEASE arming (2026-10-09; the consumables wheel's rule): 0 = off (tests); the view sets ARM_MS and [openAt] at each open */
        var armMs = 0L
        var openAt = 0L
        private var sawNeutral = false
        private var aimArmed = true
        /** the D-pad option being held (0 up, 2 down; -1 none): lit while held, fires on release */
        var heldOption = -1; private set

        fun reset() {
            page = DEFAULT_PAGE; pointed = -1; cancelled = false; heldOption = -1; aiming = false; stable = -1; since = 0L
            sawNeutral = false; aimArmed = true
        }

        /** pk1: a Polestar step is shown and can be skipped (else both Polestar slices are hidden); a skip is left to undo (else
         *  Previous is greyed) - set by the view at each open from the Map's state */
        var psSkip = false
        var psPrev = false
        /** feat/wheel-game-windows: a game window's slice greyed now (key -> its line: a fight, an older add-on, the game has none), set
         *  by the view at each open and on each `gwin` document ([GameWindows.offLine]); absent = it can be picked */
        var winOff: Map<String, String> = emptyMap()
        /** feat/legacy-room: the Legacy slice greyed with the game's own line until Legacy is unlocked (LegacyModel.wheelOff); null = live */
        var legacyOff: String? = null
        /** feat/dj-pad: the Dungeon Journal slice hidden (the add-on not loaded: GameWindows.djHidden); set by the view like [winOff] */
        var djHidden = true

        fun slices(): List<Slice?> = if (page == EMOTE_PAGE) EMOTES else PAGES[page].map { s ->
            when (s?.key) {
                PolestarSkip.KEY_SKIP -> s.takeIf { psSkip }
                PolestarSkip.KEY_PREV -> if (!psSkip) null else if (psPrev) s else s.copy(off = true, offLine = NOTHING_LINE)
                LEGACY_KEY -> legacyOff?.let { s.copy(off = true, offLine = it) } ?: s
                GameWindows.DJ -> if (djHidden) null else winOff[s.key]?.let { s.copy(off = true, offLine = it) } ?: s
                else -> if (s?.kind == Kind.WINDOW) winOff[s.key]?.let { s.copy(off = true, offLine = it) } ?: s else s
            }
        }
        fun header(): String = if (page == EMOTE_PAGE) "Emotes" else "Main Menu"

        /** the stick: [x] right +, [y] UP +, -1..1, at [now] (ms; the spring-back latch, as the consumables wheel's) */
        fun vector(x: Double, y: Double, now: Long = 0L): Act {
            val m = kotlin.math.hypot(x, y)
            if (!aiming && m < RadialModel.NEUTRAL) sawNeutral = true
            if (cancelled) { if (m < RadialModel.DEAD_OUT) cancelled = false; return Act.None }
            val s = RadialModel.aimOf(x, y, if (aiming) pointed else -1)
            if (s >= 0) {
                if (!aiming) aimArmed = armMs <= 0L || sawNeutral || now - openAt >= armMs
                // an empty slot (page 3's holes) lights nothing; the last lit slice stays lit until the stick leaves it
                if (slices()[s] != null && (s != pointed || !aiming)) {
                    if (aiming && pointed >= 0 && now - since >= RadialModel.LATCH_MS) stable = pointed
                    pointed = s; since = now
                }
                if (slices()[s] != null) aiming = true
                return Act.None
            }
            if (!aiming) return Act.None
            // back in the middle: the slice the stick RESTED on (not one it swept through springing back)
            aiming = false
            val fired = if (now - since >= RadialModel.LATCH_MS || stable < 0) pointed else stable
            stable = -1
            if (pickA) { pointed = fired; return Act.None }        // A TO SELECT: the aim stays lit for A
            sawNeutral = true
            pointed = -1
            if (!aimArmed) return Act.None                       // RELEASE: an aim begun before the wheel was armed never picks
            val slice = slices().getOrNull(fired) ?: return Act.None
            return if (slice.enabled) Act.Pick(slice) else Act.Refuse(slice)
        }

        /** Start let go after it opened the wheel: HOLD = the wheel closes, nothing picked; TAP = nothing (the wheel stays) */
        fun startReleased(): Act = if (holdOpen) Act.Close else Act.None

        /**
         * A (the user 2026-10-09, "A picks too": as the consumables wheel): the lit slice fires, as letting the stick go does. The
         * stick then lights nothing until it is back in the middle, so its own release cannot pick a second time (PvP's confirm).
         */
        fun a(): Act {
            // single screen mode: A with nothing lit = the hub's own (Home's page as a glance), whatever the pick setting
            if (single && pointed < 0) return Act.Pick(HOME_GLANCE)
            if (!pickA) return Act.None                              // RELEASE TO SELECT: A does nothing
            val slice = slices().getOrNull(pointed) ?: return Act.None
            pointed = -1; cancelled = aiming; aiming = false
            return if (slice.enabled) Act.Pick(slice) else Act.Refuse(slice)
        }

        /** the right stick's click: the pick is dropped */
        fun cancel() { if (pointed >= 0) { pointed = -1; cancelled = true } }

        /** B: back to the centre page from Emotes, else close */
        fun b(): Act {
            if (page == EMOTE_PAGE) { page = DEFAULT_PAGE; pointed = -1; return Act.None }
            return Act.Close
        }

        /** LB (-1) / RB (+1): the main pages, wrapping; nothing on the custom page (its dots hide) */
        fun turn(by: Int): Boolean {
            if (page == EMOTE_PAGE) return false
            page = ((page + by) % PAGE_COUNT + PAGE_COUNT) % PAGE_COUNT
            pointed = -1
            return true
        }

        /** a D-pad direction (0 up, 1 right, 2 down, 3 left) pressed or let go: up Emotes, down Sit / Stand ([SIT]: a pick, the wheel
         *  closes), left the Track Pad, right the Keyboard */
        fun dpad(dir: Int, down: Boolean): Act {
            if (dir !in 0..3) return Act.None
            if (down) { heldOption = dir; return Act.None }
            if (heldOption != dir) return Act.None                      // a release with no press seen
            heldOption = -1
            return when (dir) {
                0 -> { page = EMOTE_PAGE; pointed = -1; Act.None }
                1 -> Act.Pick(KEYBOARD)
                3 -> Act.Pick(TRACKPAD)
                else -> Act.Pick(SIT)
            }
        }

        /** a finger on slot [s] (the kit's hit test): a pick at once; [HUB] closes */
        fun touch(s: Int): Act {
            if (s == HUB) return if (single) Act.Pick(HOME_GLANCE) else Act.Close
            val slice = slices().getOrNull(s) ?: return Act.None
            pointed = s
            return if (slice.enabled) Act.Pick(slice) else Act.Refuse(slice)
        }
    }

    const val HUB = -2

    /** Spells' plain tap row for the game actions (asked 10-08), its columns in this order; the add-on answers `pauseack` */
    const val ROW = "pause"
    val COLS = listOf("sit", "pvp", "emote_dance", "emote_point", "emote_wave", "emote_kneel", "emote_train", "emote_chicken",
        "emote_angry", "emote_cheer", "menu")
    /** how long a line under the gone wheel stays (the Game Menu's Escape could not be sent) */
    const val MENU_ARM_MS = 4_000L
    fun col(cmd: String): Int = COLS.indexOf(cmd)
}

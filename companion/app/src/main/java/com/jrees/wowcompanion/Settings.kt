package com.jrees.wowcompanion

import android.content.Context
import android.content.SharedPreferences

/**
 * User settings, persisted across restarts. One place so every room reads the same values.
 *
 * Zoom levels are stored as YARDS ACROSS THE MAP, not as a zoom factor: the map's zoom factor
 * is relative to the zone (1 = whole zone), so "8x" is ~430 yd in Elwynn and far less in a
 * small zone. Yards mean the same thing in every zone and every building.
 */
object Settings {
    private var prefs: SharedPreferences? = null
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    /** the values the indoor / outdoor steppers move through, yards across the map */
    val ZOOM_STEPS_YD = intArrayOf(20, 30, 40, 60, 80, 120, 160, 250, 400, 600, 1000, 1600)

    fun init(c: Context) {
        if (prefs == null) prefs = c.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        migrate()
        LabDxvk.shipped(c); LabWine.shipped(c)                                          // read once: Settings' Proton row asks with no context
        // issue 56 (12-19): the Video memory cap back on once on the 12 GB Thors ([vramCapOnce]); the RAM is read first (idempotent)
        runCatching {
            if (prefs?.contains(VRAM_ONCE) == false) {
                DeviceTier.init(c)
                vramCapOnce(DeviceTier.totalMb, DeviceTier.isLite(), "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")?.let { l ->
                    android.util.Log.i("WCSET", l)
                    // (review: the first Settings.init after an update is often the WoW Forever screen's, before CompanionHost opens the
                    // diag log - opened here as AppTidy / ScreenSwap do, so the once-only line reaches the report and not logcat alone)
                    runCatching { DiagLog.init(c); DiagLog.event("settings", l) }
                    MemWatch.note(l)
                }
            }
        }
    }

    /** the off-device tests' way in: their own prefs (null = none again, as before any init) */
    internal fun startForTest(p: SharedPreferences?) { prefs = p; migrate() }

    private fun migrate() {
        // the user (test49): "Add another quest tracking option called safepath and apply our current logic set to that, and then make
        // the old vanilla quest tracker the vanilla option" - a saved "vanilla" from before WAS our route logic: it becomes SafePath,
        // once, so nobody silently loses the routes
        prefs?.let { p ->
            // the user, 2026-11-12 (PolestarGuide): a device that ran an earlier DS Forever has the mark below (or a saved choice)
            val existing = p.contains(QT_MIGRATED) || p.contains("questTracking")
            if (!p.contains(QT_MIGRATED)) {
                val e = p.edit()
                if (p.getString("questTracking", null) == "vanilla") e.putString("questTracking", "safepath")
                e.putBoolean(QT_MIGRATED, true).apply()
            }
            dropRetired(p)
            // the user, 2026-11-12: "If anyone used these default them over to the polestar quest tracking" - once, on the first
            // start of this version: SafePath (saved or the default), QuestTrail and Polestar players are on Polestar with no question;
            // Vanilla players and new installs are asked (PolestarGuide.migrate)
            if (!p.contains(QT_POLESTAR)) {
                val e = p.edit()
                val stored = p.getString("questTracking", null)
                val guide = PolestarGuide.migrate(existing, stored, p.getString(GUIDE, null))
                if (guide != null) e.putString(GUIDE, guide)
                // review of 2026-11-12: a QuestTrail player moved to Polestar would run both guides (QuestTrail's own arrow and
                // super-tracking next to Polestar's): QuestTrail goes out to the backup at the next start (ThirdPartyAddons.start
                // takes this mark), never deleted
                if (stored == "questtrail" && guide == PolestarGuide.ON) e.putBoolean(QT_RETIRE, true)
                e.putString("questTracking", PolestarGuide.mode(guide))
                e.putBoolean(QT_POLESTAR, true).apply()
            }
        }
    }

    /** the retired switches' saved values removed (once: nothing is left to remove after); true when one was there */
    fun dropRetired(p: SharedPreferences): Boolean {
        if (!p.contains(RETIRED_SAFEPATH_V2)) return false
        p.edit().remove(RETIRED_SAFEPATH_V2).apply()
        return true
    }
    private const val QT_MIGRATED = "questTrackingSafePath"
    /** the 2026-11-12 move (PolestarGuide.migrate) is done */
    private const val QT_POLESTAR = "questTrackingPolestar1112"
    private const val GUIDE = "polestarGuide"
    /** a QuestTrail player moved to Polestar: QuestTrail goes out once ([takeQuestTrailRetire]) */
    private const val QT_RETIRE = "questTrailRetire1112"
    /** true once, for a QuestTrail player moved to Polestar (the mark is cleared): ThirdPartyAddons moves QuestTrail out */
    fun takeQuestTrailRetire(): Boolean {
        val p = prefs ?: return false
        if (!p.getBoolean(QT_RETIRE, false)) return false
        p.edit().remove(QT_RETIRE).apply()
        return true
    }

    /**
     * THE POLESTAR QUEST GUIDE (the user, 2026-11-12; [PolestarGuide]): "on" / "off", null = not asked yet. Set by the launcher's
     * prompt, Settings > Add-ons > Polestar (the guide's On / Off and Quest tracking; all through [PolestarGuide.set]); the launcher reads the same prefs
     */
    var polestarGuide: String?
        get() = prefs?.getString(GUIDE, null)?.takeIf { it == PolestarGuide.ON || it == PolestarGuide.OFF }
        set(v) {
            val p = prefs ?: return
            val e = p.edit()
            if (v == PolestarGuide.ON || v == PolestarGuide.OFF) e.putString(GUIDE, v) else e.remove(GUIDE)
            e.putString("questTracking", PolestarGuide.mode(v)).apply()       // the old key follows, for anything reading it raw
            changed()
        }

    /** RETIRED 2026-10-02 (the user removed the switch): the map always frames itself. Kept only so old prefs read. */
    var dynamicZoom: Boolean
        get() = prefs?.getBoolean("dynamicZoom", true) ?: true
        set(v) { prefs?.edit()?.putBoolean("dynamicZoom", v)?.apply(); changed() }

    /** RETIRED with dynamic zoom's switch (nothing reads it). */
    var indoorYd: Int
        get() = prefs?.getInt("indoorYd", 60) ?: 60
        set(v) { prefs?.edit()?.putInt("indoorYd", v)?.apply(); changed() }

    /** RETIRED with dynamic zoom's switch (nothing reads it). */
    var outdoorYd: Int
        get() = prefs?.getInt("outdoorYd", 400) ?: 400
        set(v) { prefs?.edit()?.putInt("outdoorYd", v)?.apply(); changed() }

    /** Width in yards of Home's minimap (MapView's compact mode) OUTDOORS. Closer than the Map room. */
    var minimapYd: Int
        get() = prefs?.getInt("minimapYd", 80) ?: 80      // 80 yd: the user's own value (Settings rework, 2026-10-06)
        set(v) { prefs?.edit()?.putInt("minimapYd", v)?.apply(); changed() }

    /**
     * Width in yards of Home's minimap INDOORS (the user, 2026-10-02: "split the minimap default zoom toggle into an indoor and
     * outdoor"). 60 yd until the user sets it (the user, 2026-10-02: "make the default zoom for indoors 60 yards to start").
     */
    var minimapIndoorYd: Int
        get() = prefs?.getInt("minimapIndoorYd", 60) ?: 60
        set(v) { prefs?.edit()?.putInt("minimapIndoorYd", v)?.apply(); changed() }

    /**
     * What opens when the player goes into the chat's message (the user on b121: "I want to have a keyboard vs quick chat default
     * in the settings, so that I can toggle which one I want to appear when clicking into the message"): "quick" | "keys", default "keys".
     * ChatView reads the same prefs key ("settings" / "chatDefaultInput") each time the input opens.
     */
    /**
     * QUEST TRACKING: what the map's dotted line, the arrows and the game's pin follow. "vanilla" = the game's own way; "polestar" = the
     * focused quest's goal through Polestar's walking router. The user, 2026-11-12: "We need to remove safe path and quest trail from
     * the options" - the mode follows the Polestar quest guide's choice ([PolestarGuide.mode]): a stored "safepath" / "questtrail" (an
     * old value arriving, a restored backup) is never read; their code and SafePath's shipped data stay, unreachable.
     */
    var questTracking: String
        get() = if (!ROUTE_MODES_ON) "vanilla" else PolestarGuide.mode(polestarGuide)
        set(v) {
            if (!ROUTE_MODES_ON) return                     // held back for 1.0.9: the stored choice is kept for when they return
            PolestarGuide.set(v == "polestar")              // one choice: the add-on goes in / out with it
        }
    /** ps3 (the user, 2026-11-11): the Polestar row was turned off in the login with this pstep stamp ("b"); any other stamp = picked,
     *  the default at each login. Not keyed by character: a new login has a new stamp anyway */
    var polestarOffBoot: Long
        get() = prefs?.getLong("polestarOffBoot", 0L) ?: 0L
        set(v) { prefs?.edit()?.putLong("polestarOffBoot", v)?.apply() }   // no changed(): nothing else listens for it
    /** issue 650 (the user's ruling 2026-12-02, "Manual track wins"): the player tracked / focused a quest of their own, so Polestar's
     *  focus sync no longer pushes its step, until the player picks the Polestar row again ([PolestarFocusSync.paused]) */
    var polestarSyncPaused: Boolean
        get() = prefs?.getBoolean("polestarSyncPaused", false) ?: false
        set(v) { prefs?.edit()?.putBoolean("polestarSyncPaused", v)?.apply() }   // no changed(): only the sync reads it
    /** the user (1.0.9 release): "Disable the safe path, quest trail and polestar buttons for now" - Vanilla only until this is true */
    const val ROUTE_MODES_ON = true
    /** VANILLA: the game's own way, the line straight at the quest, no route, no pin; POLESTAR: Polestar's walking route. SafePath
     *  and QuestTrail are no longer choices (the user, 2026-11-12) */
    val QUEST_TRACKING = listOf("vanilla", "polestar")
    /** the retired modes (the user, 2026-11-12): never chosen, never read; a stored one became Polestar once ([PolestarGuide.migrate]) */
    val RETIRED_QUEST_TRACKING = listOf("safepath", "questtrail")

    /** "Avoid dangerous areas" (b-danger-layer): how hard the route bends round hostile mobs; High by default (the user's pick) */
    var avoidDanger: String
        get() = prefs?.getString("avoidDanger", "high")?.takeIf { it in AVOID_DANGER } ?: "high"
        set(v) { prefs?.edit()?.putString("avoidDanger", if (v in AVOID_DANGER) v else "high")?.apply(); changed() }
    val AVOID_DANGER = listOf("off", "low", "high")

    /** RETIRED 2026-10-19 (test20; the user: "also change my in game settings to just launch with the new safe path, remove the v1 vs
     *  v2 options"): the "SafePath v2 routing" switch is gone. Quest tracking = SafePath routes on the zone's shipped network
     *  (ShippedRoute) wherever the APK has one; the on-device lattice (SafePathV2, ClimbStep) is dormant behind [SafePathV2.enabled], an
     *  internal flag. A saved "safePathV2" from before is removed on first launch ([dropRetired]), so no stale toggle changes routing. */
    const val RETIRED_SAFEPATH_V2 = "safePathV2"

    /** "World map" (b-seamless-map; the user: "Give an option in settings"): the stitched continent shows every zone revealed ("all",
     *  the default) or only what this character has explored ("explored") */
    var worldMapFog: String
        get() = prefs?.getString("worldMapFog", "all")?.takeIf { it == "all" || it == "explored" } ?: "all"
        set(v) { prefs?.edit()?.putString("worldMapFog", if (v == "explored") "explored" else "all")?.apply(); changed() }

    var chatDefaultInput: String
        // the default is the keyboard (the user's pick, 2026-10-07)
        get() = prefs?.getString("chatDefaultInput", "keys")?.takeIf { it == "quick" || it == "keys" } ?: "keys"
        set(v) { prefs?.edit()?.putString("chatDefaultInput", if (v == "quick") "quick" else "keys")?.apply(); changed() }

    /**
     * INDOOR MAPS IN THE BACKGROUND (board b-interiors-stutter; the user's pick: "a Settings switch to turn background building off").
     * On (the default) = built only while the player stands still and the CPU is cool; Off = no building at all (ready maps still show).
     */
    /** 1.0.17 (the user's pick, "A setting, off by default"): LIGHTER MODE - no background art and no indoor-map bake while the game
     *  runs, on any Thor (the 8 / 12 GB models do this anyway: DeviceTier.lowMemory) */
    var lighterMode: Boolean
        get() = prefs?.getBoolean("lighterMode", false) ?: false
        set(v) { if (v != lighterMode) { prefs?.edit()?.putBoolean("lighterMode", v)?.apply(); changed() } }

    /**
     * TOOLTIP AT THE RETICLE (issue 566; the user's pick 2026-12-09, "Option, default ON"): the game drops its pointer on camera-stick
     * input (GamePadCursorAutoDisableSticks), so a unit's tooltip closed and none showed under the camera. On, the game's own
     * GamePadCursorCentering 1 is written into Config.wtf at the next start (GameConfigWtf.ensure's reticleTooltip): with the controller
     * the pointer sits at the screen's centre, so the unit under the reticle gets its tooltip as in the game's own controller mode. Off,
     * the line goes. Default on, for players who never touched it too; their choice wins. Never GamePadCursorCenteredEmulation (clicks).
     * No add-on writes it.
     */
    var reticleTooltip: Boolean
        get() = prefs?.getBoolean("reticleTooltip", true) ?: true
        set(v) { if (v != reticleTooltip) { prefs?.edit()?.putBoolean("reticleTooltip", v)?.apply(); changed() } }

    /**
     * HOME MAP: FULL DETAIL (the user, 2026-11-17: "turn this into a Thor based toggle"): Home's open map zooms out past its zone onto the
     * Map room's art, down to the whole world. Unset = DeviceTier.homeMapFullDetail (on for the 16 GB Thor Max, off for the smaller
     * Thors and an unknown RAM). Off = today's lighter map (the zone's minimap tiles, no zoom past the zone); the map controls stay.
     */
    var homeMapFull: Boolean
        get() = prefs?.takeIf { it.contains("homeMapFull") }?.getBoolean("homeMapFull", false) ?: DeviceTier.homeMapFullDetail(DeviceTier.totalMb)
        set(v) { prefs?.edit()?.putBoolean("homeMapFull", v)?.apply(); changed() }

    /**
     * HOME MAP: STYLE WHEN ZOOMED OUT (the user, 2026-11-17: "on the high fidelity map, I dont think that I want the transition to the map
     * overlay, it would be really great if we just kept it as high fidelity there or made it an option toggle"): true = Terrain (the
     * default: the minimap's terrain all the way out, TerrainOverview), false = Painted (the Map room's art fades in past the zone).
     * Home's map only; the Map room keeps the game's painted world map.
     */
    var homeMapTerrain: Boolean
        get() = prefs?.getBoolean("homeMapTerrain", true) ?: true
        set(v) { prefs?.edit()?.putBoolean("homeMapTerrain", v)?.apply(); changed() }

    /**
     * LOW-MEMORY GRAPHICS (the user's pick 2026-11-08, "Automatic, with a toggle", after every 1.0.17 crash report was an Android
     * low-memory kill while the game ran): the game's textures at the older, smaller level (Config.wtf at each start: GameConfigWtf's
     * LOW_MEMORY_GRAPHICS). Unset = on for the 8 GB and 12 GB Thors and with Lighter mode (DeviceTier.lowMemory), off otherwise.
     */
    var lowMemGraphics: Boolean
        get() = prefs?.takeIf { it.contains("lowMemGraphics") }?.getBoolean("lowMemGraphics", false)
            ?: (DeviceTier.lowMemGraphicsDefault(DeviceTier.totalMb) || lighterMode)
        set(v) { prefs?.edit()?.putBoolean("lowMemGraphics", v)?.apply(); changed() }

    /**
     * COMPRESS IDLE MEMORY (the user's picks 2026-11-23: the Wine helpers' and DS Forever's own idle memory into the Thor's zram when
     * memory runs low, PageOut; then "Yes, carefully": the game client's COLD memory too, at character select and when memory is
     * critically low in the world, GamePageOut). Unset = on for the 8 GB Thors (DeviceTier.pageOutDefault), off for the 12 / 16 GB.
     * The helpers' and the game's part from the next game start (the preload is added at the launch), ours at once.
     */
    var pageOut: Boolean
        get() = prefs?.takeIf { it.contains("pageOut") }?.getBoolean("pageOut", false) ?: DeviceTier.pageOutDefault()
        set(v) { prefs?.edit()?.putBoolean("pageOut", v)?.apply(); changed() }
    /** the player chose it (the report says "this Thor's default" otherwise) */
    val pageOutSet: Boolean get() = prefs?.contains("pageOut") ?: false

    /** SLEEP (the user's ruling 2026-12-05; Settings > Performance > Sleep, [LidSleep]): what a closed lid does; Standard by default */
    var sleepLevel: LidSleep.Level
        get() = LidSleep.fromSaved(prefs?.getString("sleepLevel", null))
        set(v) { if (v != sleepLevel) { prefs?.edit()?.putString("sleepLevel", v.name)?.apply(); changed() } }
    /** Sleep's Custom level: the rested area's minutes before the logout (0 = at once) and elsewhere's before the safe close */
    var sleepRestMin: Int
        get() = LidSleep.snap(prefs?.getInt("sleepRestMin", LidSleep.CUSTOM_REST_DEFAULT) ?: LidSleep.CUSTOM_REST_DEFAULT, LidSleep.REST_STEPS)
        set(v) { if (v != sleepRestMin) { prefs?.edit()?.putInt("sleepRestMin", LidSleep.snap(v, LidSleep.REST_STEPS))?.apply(); changed() } }
    var sleepElseMin: Int
        get() = LidSleep.snap(prefs?.getInt("sleepElseMin", LidSleep.CUSTOM_ELSE_DEFAULT) ?: LidSleep.CUSTOM_ELSE_DEFAULT, LidSleep.ELSE_STEPS)
        set(v) { if (v != sleepElseMin) { prefs?.edit()?.putInt("sleepElseMin", LidSleep.snap(v, LidSleep.ELSE_STEPS))?.apply(); changed() } }
    /** the timers the saved level gives (null = Off) */
    fun sleepTimers(): LidSleep.Timers? = LidSleep.timers(sleepLevel, sleepRestMin, sleepElseMin)

    /**
     * VIDEO MEMORY CAP (#56 G1, the user's approval 2026-11-19; Settings > Performance > Memory): our container tells the game a
     * smaller video memory, by the Thor's RAM (GameVideoMemory.capMb). Our emulator's config, not a game setting. On by default;
     * Off = the driver's own size, as before. From the next game start; Local play only.
     */
    var vramCap: Boolean
        get() = prefs?.getBoolean("vramCap", true) ?: true
        set(v) { if (v != vramCap) { prefs?.edit()?.putBoolean("vramCap", v)?.apply(); changed() } }

    /**
     * THE VIDEO MEMORY CAP BACK ON, ONCE (issue 56, the owner's ruling 12-19: "Turn it on once"): two of the five 12 GB Thors killed on
     * 1.0.61 had this setting off, so none of 1.0.61's protections (the budget cap, Light 8's DXVK options, the lighter launch after a
     * kill) ran for them. On the 12 GB Thors only - the budget cap's own rule (GameVideoMemory.isThor + twelveGbClass) - a saved Off is
     * switched back On a single time after this update; the mark [VRAM_ONCE] remembers it ran, so a player who turns it off again keeps
     * it off. The 8 / 16 GB Thors and every other device: untouched (marked too, nothing to do there). An unknown RAM ([totalMb] 0):
     * nothing, and no mark (the next start decides). The line to log when it switched the setting on, else null.
     */
    fun vramCapOnce(totalMb: Long, lite: Boolean, deviceName: String?): String? {
        val p = prefs ?: return null
        if (p.contains(VRAM_ONCE) || totalMb <= 0L) return null
        val twelve = GameVideoMemory.isThor(deviceName) && GameVideoMemory.twelveGbClass(totalMb, lite, deviceName)
        val off = p.contains("vramCap") && !p.getBoolean("vramCap", true)
        val e = p.edit()
        if (twelve && off) e.putBoolean("vramCap", true)
        e.putBoolean(VRAM_ONCE, true).apply()
        if (!(twelve && off)) return null
        changed()
        return "Video memory cap: switched back on once after the update (12 GB Thor, $totalMb MB RAM; it was off). Turned off again, it stays off"
    }
    private const val VRAM_ONCE = "vramCapOn1219"

    /**
     * SOUND PATH (the user's pick 2026-12-05, "Lighter sound path"; Settings > Performance > Memory): Standard (the PulseAudio daemon,
     * the default) or Direct (GNAudio straight to AAudio from the game's process: [SoundPath]). From the next game start; Reset settings
     * puts it back to Standard (ResetPlan).
     */
    var soundPath: SoundPath.Choice
        get() = SoundPath.resolve(prefs?.getString(SoundPath.KEY, null))
        set(v) { if (v != soundPath) { prefs?.edit()?.putString(SoundPath.KEY, v.id)?.apply(); changed() } }

    /**
     * GAME ACCOUNT (GitHub #47, 1.0.16 report: "i have more than1 account linked to my battle netaccount and cannot change which one to
     * use"): true = "Ask each time" - before every start GameConfigWtf clears the game's remembered game-account choice in Config.wtf,
     * so the game's own account-select screen comes up and the player picks there with the pad. False (the default) = "Remembered"
     * (shown as "Skip (Blizzard's page)", the user's ruling 2026-11-23): Config.wtf as the game left it (no "!" is written since the
     * 2026-11-20 pick); on Browser login the helper hands the remembered game account ([gameAccountPick]) to the game, which then
     * skips its list (GameAccountHandover). The saved login (login.txt) still shows the list: the game's kiosk login never takes an
     * account. A change of this setting lifts a held hand-over. Account labels are never logged.
     */
    var gameAccountAsk: Boolean
        get() = prefs?.getBoolean("gameAccountAsk", false) ?: false
        set(v) { if (v != gameAccountAsk) { prefs?.edit()?.putBoolean("gameAccountAsk", v)?.apply(); GameAccountHandover.liftHold(); changed() } }

    /**
     * THE LAST-PICKED GAME ACCOUNT (the user's ruling 2026-11-20, A: "Learn the pick automatically ... Store only the account LABEL, in
     * the app's private prefs"): the label the game itself marked in Config.wtf's accountList (WoW1, WoW2 or the account's own name;
     * GameConfigWtf.accountPickIn), learned at a Play before Config.wtf is written when the game wrote that mark anew; and (the user's
     * ruling 2026-11-23) the row the player picked in the game's list on Browser login, learned at the next Browser login from the
     * account folder the game wrote (GameAccountHandover.learn). Never typed by the player. Used only with "Remembered". Never logged,
     * never in a report or diagnostics (write "set" / "unset"); never reset by Reset settings (the sign-in, as [gameAccountAsk]);
     * forgotten with the saved login ([forgetGameAccountPick]). Null = none learned yet.
     */
    var gameAccountPick: String?
        get() = prefs?.getString("gameAccountPick", null)?.let(GameConfigWtf::cleanAccountLabel)
        set(v) {
            val clean = GameConfigWtf.cleanAccountLabel(v)
            if (clean != gameAccountPick) prefs?.edit()?.apply { if (clean == null) remove("gameAccountPick") else putString("gameAccountPick", clean) }?.apply()
        }

    /** the saved login forgotten or changed: the next Battle.net login's game accounts may be others, so the pick is learned again */
    fun forgetGameAccountPick() { gameAccountPick = null; GameAccountHandover.forget() }

    /**
     * THE HAND-OVER'S OWN STATE (the user's ruling 2026-11-23; GameAccountHandover.State as JSON: held, strikes, an unseen outcome, when
     * a Browser-login pick waits to be learned, a hash of the last "!" mark seen). No account name in it. Private prefs; never reset
     * by Reset settings (the sign-in); null = none yet.
     */
    var gameAccountHandover: String?
        get() = prefs?.getString(GameAccountHandover.KEY, null)
        set(v) { if (v != gameAccountHandover) prefs?.edit()?.apply { if (v == null) remove(GameAccountHandover.KEY) else putString(GameAccountHandover.KEY, v) }?.apply() }

    /**
     * SWAP SCREENS (GitHub #232; ScreenSwap): true = the game on the second screen, DS Forever on the main one (display 0). Off by
     * default (the Thor's arrangement). Applies from a start of DS Forever (ScreenSwap.inUse latches it per run). #384: a choice by
     * hand starts the unsettled-start count over (ScreenSwap.FAILS_PREF), so On after a fall-back gets its tries again.
     */
    var swapScreens: Boolean
        get() = prefs?.getBoolean(ScreenSwap.PREF, false) ?: false
        set(v) { if (v != swapScreens) { prefs?.edit()?.putBoolean(ScreenSwap.PREF, v)?.remove(ScreenSwap.FAILS_PREF)?.apply(); changed() } }

    /**
     * SPLIT SCREEN (issue 717, the user's picks 12-18; SplitScreen): true = on a near-square screen (a Fold, unfolded) the game in the
     * top half, DS Forever in the bottom half. Off by default (the floating panel). Applies at the next game start (SplitScreen.begin).
     */
    var splitScreen: Boolean
        get() = prefs?.getBoolean(SplitScreen.PREF, false) ?: false
        set(v) { if (v != splitScreen) { prefs?.edit()?.putBoolean(SplitScreen.PREF, v)?.apply(); changed() } }

    /**
     * VOICE TYPING (the user's pick 2026-11-16: "On the Thor only by default. Online is used only after you pick it once"): This device
     * (the default), Online (the player's pick: here, or the voice sheet's "Use online voice"), Off (no X / mic on any box). App-wide,
     * like Language, not per character.
     */
    var voiceTyping: Voice.Mode
        get() = Voice.Mode.of(prefs?.getString("voiceTyping", null))
        set(v) { if (v != voiceTyping) { prefs?.edit()?.putString("voiceTyping", v.key)?.apply(); changed() } }

    /**
     * VOICE LANGUAGE (issue #477: "let me pick the speech language (Russian), independent of the app language"): what voice typing
     * listens for - "app" (Same as the app, the default), "auto" (Auto-detect) or one of Whisper's language codes ([VoiceLanguage]).
     * App-wide, like Voice typing; Reset settings' (ResetPlan's settings bucket).
     */
    var voiceLanguage: String
        get() = VoiceLanguage.sanitize(prefs?.getString(VoiceLanguage.PREF, null))
        set(v) { val s = VoiceLanguage.sanitize(v); if (s != voiceLanguage) { prefs?.edit()?.putString(VoiceLanguage.PREF, s)?.apply(); changed() } }

    /**
     * AUTOCORRECT (feat/text-input, the user 2026-12-07: "I want to implement auto correct and suggestions as typing options as well"):
     * our keyboard corrects a finished word (Space, a comma, "!", "?", Send): a missing space put back ("higuys" -> "hi guys"), a word
     * Android's spell checker calls a typo, a slip the app's own list knows (Back right after puts the word back);
     * never a slash command, a link or a name (Typing.guarded). App-wide. ON by default (the user's pick, 2026-12-07); Settings >
     * General > Typing turns it off.
     */
    var autocorrect: Boolean
        get() = prefs?.getBoolean(KEY_AUTOCORRECT, AUTOCORRECT_DEFAULT) ?: AUTOCORRECT_DEFAULT
        set(v) { if (v != autocorrect) { prefs?.edit()?.putBoolean(KEY_AUTOCORRECT, v)?.apply(); changed() } }

    /** THE SUGGESTION STRIP over our keyboard's keys (feat/text-input): on by default; off = the keys as before */
    var typingSuggestions: Boolean
        get() = prefs?.getBoolean(KEY_SUGGESTIONS, true) ?: true
        set(v) { if (v != typingSuggestions) { prefs?.edit()?.putBoolean(KEY_SUGGESTIONS, v)?.apply(); changed() } }

    const val KEY_AUTOCORRECT = "autocorrect"
    const val KEY_SUGGESTIONS = "typingSuggestions"
    /** autocorrect for a new player (and after Reset settings): ON, the user's pick 2026-12-07 */
    const val AUTOCORRECT_DEFAULT = true

    /**
     * WINDOWS ID (the user, 2026-11-14: "build it"; the BLZ51914400 wave): which Windows machine identity the game's container shows,
     * from the next game start - "per_install" (the default, 1.0.25's own identity per install) or "original" (v2.3.3's shared prebuilt
     * one). See [WindowsId]; the launcher reads it at each start (MachineIdentityApply).
     */
    var windowsId: String
        get() = WindowsId.sanitize(prefs?.getString(WindowsId.KEY, null))
        set(v) { val s = WindowsId.sanitize(v); if (s != windowsId) { prefs?.edit()?.putString(WindowsId.KEY, s)?.apply(); changed() } }

    /**
     * BROWSER LOGIN (the user, 2026-11-18: upstream v2.4.5's Browser login, opt-in): Off (the default) = the saved login's private
     * login.txt; On = Blizzard's own sign-in page on the bottom screen, no login.txt. From the next game start. See [BrowserLogin]; the
     * launcher reads it at each start (BattleNetBrowserLogin). 2026-11-24: shown as "Battle.net sign-in: Saved login / Blizzard's page",
     * in Settings and on the start screen's Menu (StartMenu.SIGNIN), both this one value.
     */
    var browserLogin: Boolean
        get() = prefs?.getBoolean(BrowserLogin.KEY, false) ?: false
        set(v) { if (v != browserLogin) { prefs?.edit()?.putBoolean(BrowserLogin.KEY, v)?.apply(); changed() } }

    /**
     * GRAPHICS DRIVER (the user, 2026-11-23: an opt-in test driver beside today's default): "recommended" (the default: the driver each
     * GPU profile always used) or a test driver's id ([GraphicsDriver.Choice]); this device's, from the next Play. Reset settings puts it
     * back to Recommended (ResetPlan). The launcher reads it at each start (WoWForeverScreen.withDriverChoice).
     * 1561 (the owner, 2026-12-02: "Default on the Duo now"): nothing picked on the Duo in a test build = DD-Turnip
     * ([GraphicsDriver.resolve]); a pick, Recommended too, is saved and always wins, like the render size's.
     */
    var graphicsDriver: GraphicsDriver.Choice
        get() = GraphicsDriver.resolve(prefs?.getString(GraphicsDriver.KEY, null), GraphicsDriver.duoDefault, graphicsDriverDefaultState,
            watching = GraphicsDriver.launched?.byDefault == true)
        set(v) { if (v != graphicsDriver || !graphicsDriverPicked) { prefs?.edit()?.putString(GraphicsDriver.KEY, v.id)?.apply(); changed() } }

    /** THE NEW PROTON (LabWine; test builds that carry it, Off by default), from the next Play; its starts since the world was last reached */
    var labWine: Boolean
        get() = prefs?.getBoolean(LabWine.KEY, false) ?: false
        set(v) { if (v != labWine) { prefs?.edit()?.putBoolean(LabWine.KEY, v)?.putInt(LabWine.KEY_TRIES, 0)?.apply(); changed() } }
    var labWineTries: Int
        get() = prefs?.getInt(LabWine.KEY_TRIES, 0) ?: 0
        set(v) { prefs?.edit()?.putInt(LabWine.KEY_TRIES, v)?.commit() }

    /** DXVK 3.2.1 (LabDxvk; test builds that carry it, Off by default), from the next Play */
    var labDxvk: Boolean
        get() = prefs?.getBoolean(LabDxvk.KEY, false) ?: false
        set(v) { if (v != labDxvk) { prefs?.edit()?.putBoolean(LabDxvk.KEY, v)?.putInt(LabDxvk.KEY_TRIES, 0)?.apply(); changed() } }
    var labDxvkTries: Int
        get() = prefs?.getInt(LabDxvk.KEY_TRIES, 0) ?: 0
        set(v) { prefs?.edit()?.putInt(LabDxvk.KEY_TRIES, v)?.commit() }

    /** the player picked a graphics driver (else the device's default applies) */
    val graphicsDriverPicked: Boolean get() = prefs?.contains(GraphicsDriver.KEY) == true

    /** the Duo default's record ([GraphicsDriver.KEY_DEFAULT_STATE]: trying / ok / failed; null = never started by default) */
    var graphicsDriverDefaultState: String?
        get() = prefs?.getString(GraphicsDriver.KEY_DEFAULT_STATE, null)
        set(v) { prefs?.edit()?.apply { if (v == null) remove(GraphicsDriver.KEY_DEFAULT_STATE) else putString(GraphicsDriver.KEY_DEFAULT_STATE, v) }?.apply() }

    /**
     * RENDER SIZE (the user's rulings 2026-11-27 on PR 615, based on a pull request by RenaeTheRaven): the lines the game draws at, from
     * the next game start ([RenderSize]: 1080 / 900 / 720). 720 on every device until the player picks; a pick is kept and always wins.
     * Reset settings takes it back to the default (ResetPlan). The launcher reads it at each start (WoWForeverScreen.withRenderSize).
     */
    var renderSize: Int
        get() = RenderSize.chosen(prefs?.takeIf { it.contains(RenderSize.KEY) }?.getInt(RenderSize.KEY, RenderSize.DEFAULT))
        set(v) { if (v in RenderSize.choices() && (v != renderSize || !renderSizePicked)) { prefs?.edit()?.putInt(RenderSize.KEY, v)?.apply(); changed() } }

    /** the player picked a render size (else the default applies) */
    val renderSizePicked: Boolean get() = prefs?.contains(RenderSize.KEY) == true

    /**
     * feat/recommended-settings: Render size and Low-memory graphics AS STORED (null = never picked: the default applies), so the
     * recommended settings' Undo puts back exactly what the player had, a default included
     */
    var renderSizeStored: Int?
        get() = prefs?.takeIf { it.contains(RenderSize.KEY) }?.getInt(RenderSize.KEY, RenderSize.DEFAULT)
        set(v) { prefs?.edit()?.apply { if (v == null) remove(RenderSize.KEY) else putInt(RenderSize.KEY, v) }?.apply(); changed() }
    /**
     * RESAMPLE QUALITY FIDELITYFX (feat/recommended-settings; the user's pick 2026-12-06, "Add the write path"): Use recommended settings
     * asks for the game's ResampleQuality 3 (FidelityFX), its Undo for the value before it back ([GameConfigWtf.Resample]). The ask is
     * written into Config.wtf by the launcher at the next game start (GameConfigWtf.ensure, the game closed), then taken
     * ([resampleTaken]); null = nothing asked. [resampleOurs]: the last start wrote FidelityFX for the recommended settings (its Undo then
     * asks for the restore)
     */
    var resampleAsk: GameConfigWtf.Resample?
        get() = prefs?.getString("resampleAsk", null)?.let { s -> GameConfigWtf.Resample.values().firstOrNull { it.name == s } }
        set(v) { prefs?.edit()?.apply { if (v == null) remove("resampleAsk") else putString("resampleAsk", v.name) }?.apply(); changed() }
    var resampleOurs: Boolean
        get() = prefs?.getBoolean("resampleOurs", false) ?: false
        set(v) { prefs?.edit()?.apply { if (v) putBoolean("resampleOurs", true) else remove("resampleOurs") }?.apply(); changed() }
    /** the launcher: this start's Config.wtf took the ask */
    fun resampleTaken(ask: GameConfigWtf.Resample) {
        prefs?.edit()?.apply {
            remove("resampleAsk")
            if (ask == GameConfigWtf.Resample.FSR) putBoolean("resampleOurs", true) else remove("resampleOurs")
        }?.apply()
        changed()
    }
    var lowMemGraphicsStored: Boolean?
        get() = prefs?.takeIf { it.contains("lowMemGraphics") }?.getBoolean("lowMemGraphics", false)
        set(v) { prefs?.edit()?.apply { if (v == null) remove("lowMemGraphics") else putBoolean("lowMemGraphics", v) }?.apply(); changed() }

    /** the last game start's driver line (the launcher's watch writes it; the report reads it when no game started in this run) */
    var graphicsDriverRan: String?
        get() = prefs?.getString(GraphicsDriver.KEY_RAN, null)
        set(v) { prefs?.edit()?.apply { if (v == null) remove(GraphicsDriver.KEY_RAN) else putString(GraphicsDriver.KEY_RAN, v) }?.apply() }

    /** what the last game start used (the launcher writes it; the report reads it): (mode, time ms, applied ok); null = none yet */
    var windowsIdRan: Triple<String, Long, Boolean>?
        get() = prefs?.takeIf { it.contains(WindowsId.KEY_RAN) }?.let { p ->
            Triple(WindowsId.sanitize(p.getString(WindowsId.KEY_RAN, null)), p.getLong(WindowsId.KEY_RAN_AT, 0L), p.getBoolean(WindowsId.KEY_RAN_OK, true))
        }
        set(v) {
            val e = prefs?.edit() ?: return
            if (v == null) e.remove(WindowsId.KEY_RAN).remove(WindowsId.KEY_RAN_AT).remove(WindowsId.KEY_RAN_OK)
            else e.putString(WindowsId.KEY_RAN, WindowsId.sanitize(v.first)).putLong(WindowsId.KEY_RAN_AT, v.second).putBoolean(WindowsId.KEY_RAN_OK, v.third)
            e.apply()
        }

    /** the character's own picture in the Character room in place of the class emblem ([FigureStep]); off by default (the owner, 2026-12-22) */
    const val KEY_CHARACTER_PICTURE = "characterPicture"
    var characterPicture: Boolean
        get() = prefs?.getBoolean(KEY_CHARACTER_PICTURE, false) ?: false
        set(v) {
            if (v == characterPicture) return
            prefs?.edit()?.putBoolean(KEY_CHARACTER_PICTURE, v)?.apply { if (v) putLong(KEY_CHARACTER_ART, System.currentTimeMillis().coerceAtLeast(1L)) }?.apply(); changed()
        }

    /** when it was last switched on: what lacked files before that is tried again. The gear art that is missing comes from Blizzard's servers
     *  by itself, on Wi-Fi only ([FigureNet]; the owner, 2026-12-23: "Remove the toggle and do it by default"). Never 0 */
    const val KEY_CHARACTER_ART = "characterArtSince"
    val characterArtSince: Long get() = (prefs?.getLong(KEY_CHARACTER_ART, 0L) ?: 0L).coerceAtLeast(1L)

    var indoorBuild: Boolean
        get() = prefs?.getBoolean("indoorBuild", true) ?: true
        set(v) { if (v != indoorBuild) { prefs?.edit()?.putBoolean("indoorBuild", v)?.apply(); changed() } }

    /** the next step from [cur] in direction [dir] (+1 = wider view, -1 = closer) */
    fun stepYd(cur: Int, dir: Int): Int {
        var i = ZOOM_STEPS_YD.indices.minByOrNull { kotlin.math.abs(ZOOM_STEPS_YD[it] - cur) } ?: 0
        i = (i + dir).coerceIn(0, ZOOM_STEPS_YD.size - 1)
        return ZOOM_STEPS_YD[i]
    }

    /** returns the listener's removal (HostEnds: a host takes its own off at its end) */
    fun onChange(l: () -> Unit): () -> Unit { listeners.add(l); return { listeners.remove(l) } }
    private fun changed() { for (l in listeners) l() }
    /** Reset settings (ResetRun) removed saved values: every room reads them again */
    fun resetDone() = changed()
}

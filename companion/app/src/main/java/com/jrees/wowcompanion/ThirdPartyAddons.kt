package com.jrees.wowcompanion

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * THIRD-PARTY ADD-ONS THE PLAYER OPTS INTO (Settings > Add-ons; the user, 1.0.9, on Spoken: "Modules, don't download by default but
 * make an addon section of our settings"; then "For the larger app like spoken I think we need an option here to install it in the
 * first place"). Unlike QuestieDB ([DependencyAddons]: needed, installed by itself), nothing here is downloaded until the player (or,
 * Map's Quest tracking picker, [install]) asks for it, every size is shown first, and every package is PINNED: its release tag, its
 * exact size and its sha256, read on the day it was added (an update is offered, never taken by itself: NEWER VERSIONS below). Never
 * inside the APK: the project's own GitHub releases.
 *
 * THE WAY IN, the same rules as [DependencyAddons]:
 *  - Install (or a module switched on) DOWNLOADS at once, in the background, only on an unmetered network (Wi-Fi; a base add-on the
 *    player said Yes to, on any network, as QuestieDB; a base add-on not asked about yet is fetched ahead on Wi-Fi only) and only with the
 *    room for it (the package + [SPACE_MARGIN] free in the app's private storage); resumed where it stopped (HTTP Range); checked for
 *    its exact size and its pinned sha256; kept in the app's private storage until it is in;
 *  - it is MOVED IN only at a start with the game closed ([applyAtStart], from the launcher's dependency step): unpacked (each entry's
 *    CRC checked, no path outside) into a staging folder beside AddOns, each top-level folder with a .toc in, the old copy of each to
 *    the backup folder first, the zip then freed;
 *  - Uninstall (or a module switched off) moves its folders out to the same backup at that start;
 *  - the backup folder is capped by [AddonBackups] (the user's ruling 2026-11-18: "cap the add-on backups inside the game folders at
 *    the NEWEST 2 PER ADD-ON"; none under a day old, never while the game runs); nothing else is ever deleted.
 *
 * The shape is general (Map's Polestar is the second one): an [Addon] has its [Addon.core] package, its [Module]s (each its own
 * package, switched on alone, only once the core is installed) and its [Option]s (our own settings for it). One registry line each;
 * the Settings room draws every add-on as one block (SettingsView.drawAddon) and the tab test counts its rows.
 *
 * NEWER VERSIONS: A NOTICE AND THE PLAYER'S UPDATE (the user, 2026-11-29: "I want it to have new version notices that can be updated
 * from the apps addons"; the check from PR 628 by divinesitcom). For a package with a [Follow] (its project publishes plain releases on
 * GitHub), [checkUpdates] reads GitHub's release METADATA at most every [CHECK_MS] per repo, on any network, for the installed
 * packages; a newer plain release on the package's own track (GitHub's sha256 digest, a believable size) is only a NOTICE
 * ([notice]; Settings > Add-ons: "A newer version is out: Polestar 0.4.4 (you have 0.4.3.1)"). NOTHING is downloaded until the player
 * presses Update ([takeUpdate]): then it downloads like an Install (its size and GitHub's digest checked), goes through the same checks
 * ([verify]: one that fails is HELD, the version in stays), and goes in at the next start with the game closed, the old version to the
 * backup. It is marked NOT TESTED BY DS FOREVER ([untested]); "Go back to the tested version" ([goBack]) brings the pinned version back
 * at the next start, from its backup when it is still there (else the pin's own download). The PC gets the pins only (PcAddonsWant).
 */
object ThirdPartyAddons {
    /**
     * one package on [Addon.repo]'s releases: its [tag], its [asset], its exact [bytes] and [sha256], the AddOns [folders] it brings
     * (the first one its main folder). [url] set: a host with no release API (CurseForge's file CDN for QuestTrail): that file, our
     * pinned size and hash the only check (the host publishes none), and no newer one is ever looked for (a new version = we test it
     * and bump the pin). [former]: folders an OLDER version of it had and this one has not (Spoken 3.4's SpokenPlayer, Polestar 0.2's
     * language packs): they go to the backup when it moves in, even when this install never recorded them (an app reinstalled, its
     * records gone); only names listed here, never a guess (PR 628 by divinesitcom, 2026-11-27). [kept]: folders an older version
     * brought that now ship on their own (Polestar 0.5's Arcade): never moved to the backup, even when this install's record names
     * them (the owner, 2026-12-15: leave it in place).
     */
    data class Pkg(val tag: String, val asset: String, val bytes: Long, val sha256: String, val folders: List<String>,
                   val url: String? = null, val former: List<String> = emptyList(), val follow: Follow? = null,
                   val kept: List<String> = emptyList()) {
        val mb: Int get() = ((bytes + 999_999) / 1_000_000).toInt()
    }
    /** a GitHub package's newer releases: their tags and their zip's name, each with ONE group, the version */
    data class Follow(val tag: Regex, val asset: Regex)
    data class Module(val id: String, val title: String, val what: String, val pkg: Pkg)
    data class Option(val id: String, private val words: String, val on: String, val off: String, val default: Boolean) {
        /** (a button it names is Back, in the chosen glyphs) */
        val title: String get() = Glyphs.say(words, "b")
    }
    /** a name DS Forever's own add-ons call in an add-on (Map.lua, Hub.lua, Interact.lua, PadMap.lua), found in its Lua before a
     *  version of it goes in ([verify]); [what] names it in the log and the row */
    data class Need(val what: String, val rx: Regex)
    /**
     * [inUse] set: an add-on another setting USES (Add-ons > Polestar's Quest tracking for Polestar; [usedIn] names it). Display only:
     * it is installed from Add-ons like any (the user, test40: "Install from Add-ons"), and kept until its Uninstall. [version] = the
     * pinned release's version. [base] = PART OF THE BASE INSTALL (Polestar, the user 2026-11-12: "including this addon to the base
     * install like questie"): wanted by its own choice ([baseChoice], not Install / Uninstall), downloaded on any network like
     * QuestieDB, fetched ahead while the player has not answered yet, and its zip freed on a No. [renamed]: a module's old id -> its
     * new one (Spoken 3.6: Zones became Places, Books Readables): the player's choice carries over, the old package goes out at the
     * next start. [space]: the add-on's own folder names (a package bringing any other folder never goes in); [needs] / [scan]: the
     * names DS Forever calls in it and the folders of its core package they are looked for in ([verify]). [note]: words its card's
     * band shows in full under its lines, installed or not (Forever Loot Sparkles: the game setting it leaves on, and how to switch it
     * back); null = none (every other add-on: the band's status line is state only). [testOnly]: INSTALLED FOR EVERYONE IN A TEST BUILD
     * ONLY (Forever Smart Graphics, the owner 2026-12-01: "Installed for everyone in the test build: only in your test build, to
     * measure it"): in a build made with the test flag ([testBuild], BuildConfig.TEST_BUILD) its core is wanted until the player's
     * Uninstall, on any network (as a base add-on); in a release build it is never wanted by itself (only a player's own Install keeps
     * it), and its card always shows with its Install (the user, 2026-12-03: "show the card"; SettingsTabs.shown).
     */
    data class Addon(val id: String, val title: String, val what: String, val by: String, val license: String, val repo: String,
                     val version: String, val core: Pkg, val modules: List<Module> = emptyList(), val options: List<Option> = emptyList(),
                     val inUse: (() -> Boolean)? = null, val usedIn: String? = null, val settings: String? = null,
                     val base: Boolean = false, val renamed: Map<String, String> = emptyMap(), val space: Regex? = null,
                     val needs: List<Need> = emptyList(), val scan: List<String> = emptyList(), val note: String? = null,
                     val held: String? = null, val testOnly: Boolean = false) {
        /** the rows' words, as the Settings tabs count them (SettingsTabs.Block.rows) */
        fun rowWords(): List<String> = listOf(title) + modules.map { "$title: ${it.title}" } + options.map { it.title } + listOfNotNull(settings)
        fun pkgs(): List<Pair<String, Pkg>> = listOf("core" to core) + modules.map { it.id to it.pkg }
        /** [held]: the user keeps this add-on on its pin for good (why, in words): GitHub is never asked about newer releases, no
         *  notice or Update shows, and tools/check_addon_pins.py reports a newer one as HELD, never as lines to bump */
        fun follows(p: Pkg): Boolean = held == null && p.follow != null && p.url == null
    }

    /** the [Follow] of a GitHub package: tags "<prefix><version>" and zips "<asset prefix><version><suffix>" (".zip"; Forever Loot
     *  Sparkles' "-forever.zip"); a prerelease's "-beta.1" never matches: only plain numbered versions (PR 628 by divinesitcom) */
    private fun follow(tagPrefix: String, assetPrefix: String, assetSuffix: String = ".zip"): Follow {
        val v = """(\d+(?:\.\d+)*)"""
        return Follow(Regex(Regex.escape(tagPrefix) + v), Regex(Regex.escape(assetPrefix) + v + Regex.escape(assetSuffix)))
    }
    /** "function <owner>.<name>" / "function <owner>:<name>", for each name */
    private fun fns(owner: String, vararg names: String): List<Need> =
        names.map { n -> Need("$owner.$n", Regex("""function\s+${Regex.escape(owner)}[.:]$n\b""")) }
    /** a quoted string of the add-on's own (a message, a frame's name) */
    private fun quoted(vararg words: String): List<Need> = words.map { w -> Need(w, Regex("""["']${Regex.escape(w)}["']""")) }
    /** a plain word of the add-on's own (a setting's key) */
    private fun words(vararg words: String): List<Need> = words.map { w -> Need(w, Regex("""\b${Regex.escape(w)}\b""")) }

    /**
     * SPOKEN (rusty-key/spoken-wow, MIT, by rustykey): quest and NPC dialogue, zone lore, books and boss stories read aloud in AI
     * voices. 3.13.2 and its voice packs' GitHub releases, read on 2026-11-27 (PR 628 by divinesitcom; sizes and digests are GitHub's
     * own, rechecked 2026-11-29; the folders are the zips' own top level). Was 3.4.0: Spoken 3.6 renamed its packs (Zones -> Places,
     * Books -> Readables) and added Bosses; the core lost SpokenPlayer, Spoken_Books and Spoken_Zones ([Pkg.former]). What
     * Interact.lua calls (Spoken:StopAll, SpokenEnv's settings, SpokenWelcomeFrame) is checked in every package before it goes in. The
     * user's rulings: an explicit Install, modules opt-in, its own sound CVar writes ALLOWED, its top-screen windows hidden, the stop
     * rules ours. HELD on 3.13.2 and these packs (the user, 2026-11-30: "The newer versions of spoken use new AI voices and I dont
     * want to use them. Can we keep it on whatever the current version is"): no notice, no Update, no pin bump.
     */
    val SPOKEN = Addon(
        id = "spoken", title = "Spoken", what = "Reads quests, NPCs, zone lore and books aloud in AI voices", by = "rustykey",
        license = "MIT", repo = "rusty-key/spoken-wow", version = "3.13.2",
        core = Pkg("spoken/v3.13.2", "Spoken-3.13.2.zip", 72_638_495L, "d3861be4c71648ed48de56e1bb62e127a3f140f4f7b275fa76c3182e398c4808",
            listOf("Spoken", "SpokenContributions", "Spoken_Bosses", "Spoken_Places", "Spoken_Quests", "Spoken_Readables"),
            former = listOf("SpokenPlayer", "Spoken_Books", "Spoken_Zones"), follow = follow("spoken/v", "Spoken-")),
        modules = listOf(
            Module("quests", "Quests", "Quest text and NPC greetings as you talk to them",
                Pkg("quests-audio/v2.5.0", "SpokenQuestsAudioAll-2.5.0.zip", 1_479_966_451L,
                    "bbe702b71f00f8c3586b6fd1c7d74ba67581449513b558627dfdc9787b0eb790",
                    listOf("SpokenQuestsAudioAlliance", "SpokenQuestsAudioGossip", "SpokenQuestsAudioHorde", "SpokenQuestsAudioShared"),
                    follow = follow("quests-audio/v", "SpokenQuestsAudioAll-"))),
            Module("places", "Places", "Zone and subzone lore on the world map",
                Pkg("places-audio/v2.1.0", "SpokenPlacesAudio-2.1.0.zip", 456_216_109L,
                    "dc61d74619f40d7f91fa2ab8e547046a43dadac82d6095e07dd82ea335196e4b", listOf("SpokenPlacesAudio"),
                    former = listOf("SpokenZonesAudio"), follow = follow("places-audio/v", "SpokenPlacesAudio-"))),
            Module("readables", "Readables", "Books, letters, notes and plaques, page by page",
                Pkg("readables-audio/v2.3.0", "SpokenReadablesAudio-2.3.0.zip", 475_448_118L,
                    "7ef8d681a54b8b36c3096763795d45ec85f086df1135a70668f9fe7695bebbfa", listOf("SpokenReadablesAudio"),
                    former = listOf("SpokenBooksAudio"), follow = follow("readables-audio/v", "SpokenReadablesAudio-"))),
            Module("bosses", "Bosses", "Every dungeon and raid boss and their stories",
                Pkg("bosses-audio/v1.0.0", "SpokenBossesAudio-1.0.0.zip", 157_070_901L,
                    "9d023d923bbf7894d0f92fec025ff99bbfb64cba42b86d1659874f422e1e71d6", listOf("SpokenBossesAudio"),
                    follow = follow("bosses-audio/v", "SpokenBossesAudio-")))),
        options = listOf(
            Option("stopClose", "Stop speech on %s, Decline or close", "A line stops when you leave the NPC.",
                "A line keeps reading after you leave the NPC.", default = true),
            Option("stopAccept", "Stop speech on Accept", "Accepting a quest stops its line.",
                "Accepting a quest lets its line finish.", default = false)),
        renamed = mapOf("zones" to "places", "books" to "readables"),
        space = Regex("""Spoken\w*"""), scan = listOf("Spoken"),
        // Interact.lua's N.spk: Spoken:StopAll, SpokenEnv.Addon.db (profile.Frame.Style / HidePortrait, Minimap.LibDBIcon,
        // global.Welcomed), the SpokenWelcomeFrame
        needs = fns("Spoken", "StopAll") + Need("SpokenEnv", Regex("""\bSpokenEnv\s*=""")) + quoted("SpokenWelcomeFrame") +
            words("HidePortrait", "Welcomed", "LibDBIcon"),
        held = "kept on 3.13.2: newer versions bring new AI voices (the user, 2026-11-30)")

    /**
     * POLESTAR (fitzforge/polestar, GPL-3.0-only; Polestar_Nav's .toc GPL-3.0-or-later; Map's "Quest tracking: Polestar"): walking
     * routes to the quest goals (Shortest Path Forever's router). One package, every folder with a .toc at its top level in (Polestar,
     * Polestar_Nav, the guides, the databases, the languages); the recorder zip is not taken. v0.4.3.1, read 2026-11-27 (PR 628 by
     * divinesitcom; was 0.2.5; 0.3 / 0.4 split its guides, data and languages differently: 0.2's Polestar_Guides_* / Polestar_Names_*
     * are [Pkg.former]; the same file as CurseForge's 0.4.3.1). Every name DS Forever calls in it (Map.lua's Nav API, route, step, skip
     * and tab; Hub.lua's arrow and guide window hooks; the pqol setting keys; the frames Hub hides) is defined in 0.4.3.1 as in 0.2.5
     * (tools/test_polestar_tab.py's pin guard and [POLESTAR_NEEDS]), and is checked in every package before it goes in.
     * v0.4.4.2 since test 1573 (2026-12-03; newer third-party versions go into a test build first): one new folder, Polestar_FreeMode
     * (load on demand; its Core/Data.lua counts it as a required companion beside Polestar_Guides, Polestar_Codex and Polestar_Options);
     * the same saved variables; every name above still defined (the pin guard run on the 0.4.4.2 source).
     * v0.4.5.2 since test 1665 (2026-12-13): four new folders, Polestar_GroundTrail and Polestar_GroupFinder (load on demand; their
     * features are off by default: nav.worldTrail, groupFinder.enabled), Polestar_Language (the Language setting's early copy, one
     * new saved variable PolestarLanguageEarly) and Polestar_trTR (Turkish, load on demand); Core/Data.lua counts the first three as
     * companions. Every name above still defined (the pin guard run on the 0.4.5.2 source). Its one new macro write is its own
     * "PolestarTarget macro" option (qol.targetMacro, off by default); no new CVar or binding writes.
     * v0.5.0.2 since test 1673 (2026-12-15): two folders fewer and none new: Polestar_GroupFinder is folded into Polestar (its own
     * login check names a leftover copy to delete) and Polestar_Arcade now ships on its own (Polestar_ArcadeDB / Polestar_TetrisDB go
     * with it). GroupFinder is [Pkg.former], so an older copy goes to the backup; Arcade is [Pkg.kept], so a copy a player has stays
     * where it is (the owner, 2026-12-15: "Leave it in place"; 0.5 still loads it). The same other saved variables; every name above still
     * defined (the pin guard run on the 0.5.0.2 source); no new CVar, binding or macro writes (sources compared). Its releases now
     * live at Polestar-Guides/polestar (GitHub forwards fitzforge/polestar there).
     * v0.5.0.3 since test 1690 (2026-12-21): the same 25 folders and saved variables, every name above still defined (the pin guard run on
     * the 0.5.0.3 source), no new CVar, binding or macro writes (both packages compared); routes through doorways, lifts and passages.
     * v0.5.1 since test 1701 (2026-12-25): the same 25 folders, saved variables and licences, every name above still defined (the pin
     * guard run on the 0.5.1 source), no new CVar, binding or macro writes (both packages compared); 3D walking maps, a third smaller.
     * BASE INSTALL since 2026-11-12 (the user: "Lets start including this addon to the base install like questie and give a prompt"):
     * [Addon.base], switched by [PolestarGuide] (the launcher's prompt, Settings > Add-ons, Quest tracking). Still downloaded from the
     * project's own release (pinned tag, size and sha256), NEVER inside our APK (GPL-3.0: we do not redistribute it); its licence and
     * notices go in with its folders ([keepNotices]).
     */
    val POLESTAR_NEEDS: List<Need> =
        fns("Engine", "ChooseRoute", "GetGuide", "GetGuideState", "GetLiveStep", "GetProgress", "GetRouteChoice", "GetStepCount",
            "GetStepIndex", "GetStepView", "GetTabs", "GetWaypoint", "Goto", "Next", "PendingRouteChoice", "Prev", "ResetProgress",
            "RouteChoiceFor", "SelectTab", "SetGuide", "Skip", "StartGate", "ToggleGoal", "Unskip") +
        listOf("Get", "GuideMatches", "List", "Suggest", "Suggestions").map { n -> Need("Guides.$n", Regex("""function\s+Guides\.$n\b|Guides\.$n\s*=""")) } +
        fns("ns", "On", "Get", "Set", "CharState", "FactionName") + fns("Compat", "GetPlayerInfo", "MapName") +
        fns("Nav", "GetTarget", "LiveCoords", "GetRouteGeometry") + fns("API", "Navigate", "Cancel", "Active") +
        listOf(Need("Nav.API", Regex("""Nav\.API\s*=""")), Need("Nav API version 1", Regex("""API\s*=\s*\{\s*version\s*=\s*1\s*\}""")),
            Need("Nav.arrow", Regex("""Nav\.arrow\s*=""")), Need("Arrow:OnSettings", Regex("""function\s+Arrow:OnSettings\b""")),
            Need("UI.GuideFrame", Regex("""UI\.GuideFrame\s*=""")), Need("GuideFrame.ApplyPosition", Regex("""function\s+[\w.:]*ApplyPosition\b""")),
            Need("GuideFrame.ApplyScale", Regex("""function\s+[\w.:]*ApplyScale\b"""))) +
        quoted("STEP_CHANGED", "STEP_UPDATED", "GUIDE_CHANGED", "TABS_CHANGED", "ROUTE_CHOICE", "ROUTE_CHOSEN", "GUIDE_COMPLETED",
            "PLAYER_SKIPPED_STEP", "PACKS_CHANGED", "PolestarNavArrow", "PolestarGuideFrame") +
        words("autoAccept", "autoTurnin", "sellJunk", "buyGoals", "autoRepair", "arrowPos")
    val POLESTAR = Addon(
        id = "polestar", title = "Polestar", what = "Walking routes to your quest goals (Shortest Path Forever's router)", by = "fitzforge",
        license = "GPL-3.0-only", repo = "fitzforge/polestar", version = "0.5.1",
        core = Pkg("v0.5.1", "Polestar-0.5.1.zip", 78_527_894L, "b0e25a8f6e8e354f6c16d5fda062148c34aa00df2f7819ff516dd3918150762b",
            listOf("Polestar", "Polestar_Nav", "Polestar_Codex", "Polestar_FreeMode", "Polestar_Guides",
                "Polestar_Guides_Alliance", "Polestar_Guides_Horde", "Polestar_ItemDB", "Polestar_Nav_EK", "Polestar_Nav_Kalimdor",
                "Polestar_Options", "Polestar_QuestDB", "Polestar_Skins", "Polestar_GroundTrail", "Polestar_Language",
                "Polestar_deDE", "Polestar_esES", "Polestar_esMX", "Polestar_frFR", "Polestar_koKR", "Polestar_ptBR", "Polestar_ruRU",
                "Polestar_trTR", "Polestar_zhCN", "Polestar_zhTW"),
            // 0.2.x's guide and name packs per language (0.3 moved them into Polestar_deDE ...); 0.4.5.2's GroupFinder
            former = listOf("deDE", "esES", "esMX", "frFR", "koKR", "ptBR", "ruRU", "zhCN", "zhTW")
                .flatMap { listOf("Polestar_Guides_$it", "Polestar_Names_$it") } + listOf("Polestar_GroupFinder"),
            follow = follow("v", "Polestar-"), kept = listOf("Polestar_Arcade")),
        inUse = { Settings.questTracking == "polestar" }, usedIn = "Add-ons › Polestar › Quest tracking", base = true,
        space = Regex("""Polestar(_\w+)?"""), scan = listOf("Polestar"), needs = POLESTAR_NEEDS)

    /**
     * QUESTTRAIL (Krom, MIT; CurseForge project 1725624; Map's "Quest tracking: QuestTrail", the user: "Download it
     * (Add-ons tab)"): learns where quests are taken, done and handed in; a guidance arrow that plans the route. One folder,
     * QuestTrail (its .toc QuestTrail_Camelot.toc). No GitHub: CurseForge's file CDN, our pinned size and sha256. 3.2.1 (file
     * 9234965, the user: "Update QuestTrail on my Thor"; was 3.1.0, file 9208872): its baked pathfinding grids (Data/NavGrid_*) make
     * it 7.6 MB. An installed older version is updated by the pin alone (installed() compares the tag): downloaded, then in at the
     * next start, the old folder to the backup. In the game it sets the super-tracked quest itself, and its default "hideBlizzard" turns the game's
     * autoQuestWatch / autoQuestProgress CVars off (saving and restoring the player's values): QuestTrail's own behaviour.
     */
    val QUESTTRAIL = Addon(
        id = "questtrail", title = "QuestTrail", what = "Learns where quests are taken and handed in; an arrow that plans your route",
        by = "Krom", license = "MIT", repo = "", version = "3.2.1",
        core = Pkg("3.2.1", "QuestTrail-3.2.1.zip", 7_656_314L, "3e1c72b7a159d2d895d8bee46c059d49c02fe0d54e3098b4abe5342fd98ad8b2",
            listOf("QuestTrail"), url = "https://mediafilez.forgecdn.net/files/9234/965/QuestTrail-3.2.1.zip"),
        // RETIRED AS A QUEST-TRACKING MODE (the user, 2026-11-12: "We need to remove safe path and quest trail from the options"): no
        // longer used by Map, no options mirror (DS Forever no longer reads it). A copy a player installed stays until its Uninstall
        // (its block shows only while it is there: SettingsTabs.shown); it is never offered to a new player
        inUse = null, usedIn = null, settings = null)

    /**
     * MANNERS (Sacha / fpsacha, MIT; CurseForge project 1705364; the user: "add this addon to the default smart Y stack ... one of
     * the optional addon downloads"): buffs back whoever buffed you, and nearby players missing your buff. Its prompt is hidden and
     * Smart Y presses it (PadMap m78): after your own food / water and buffs, with Manners' own pre- and post-click (its ledger and
     * hand-back are its own). Its key binding, its bar macro and its options stay Manners'.
     * m127 (the user, 2026-11-11, Track Humanoids on Y): Manners also reminds you of your OWN buffs and tracking; on Smart Y it is a
     * row of the list (movable, removable) that only ever buffs OTHER players (PadMap's OV.mannersOk). Its own "Tracking: Don't remind
     * me" option is Manners' to set, never ours.
     * FROM ITS OWN GITHUB RELEASES since 2026-11-27 (PR 628 by divinesitcom; its .toc's X-Website, github.com/fpsacha/Manners; GitHub's
     * v1.11.0 digest is our old CurseForge pin's, so the same publisher): v1.12.6. 1.12 brings five optional modules beside Manners
     * (Manners_Achievements, _Combat, _MyBuffs, _Pets, _Services; each .toc Interface 16001 in its _Camelot.toc). What PadMap reads
     * (its MannersPrompt button, armed with a "macro" type and its "macrotext") is checked in every package before it goes in.
     * v1.15.6 since test 1548 (2026-11-30; newer third-party versions go into a test build first): the same five modules, and its
     * source at the tag read for what PadMap leans on (MannersPrompt's macro / macrotext, MannersOptions, MannersAPI's
     * ModuleWelcomeOpen / DismissModuleWelcome and profile.moduleWelcome1125).
     * v1.15.14 since test 1573 (2026-12-03): the same five modules and saved variables, every name above still there; a cast at somebody
     * outside the group is now "/cast [help] <spell>" (PadMap's OV.mannersRead drops the conditional).
     * v1.15.21 since test 1604 (2026-12-06): the same six folders and saved variables (MannersDB; MannersAchievementsDB), every name
     * above still there (its module chooser now opens MannersOptions on its General page, still once per profile under
     * profile.moduleWelcome1125), no new CVar or binding writes; a worn trinket of your own is "/use 13" or "/use 14", a bare /use
     * that Smart Y never takes (OV.mannersOk: your own). Its Manners folder adds Fonts/ (four SIL OFL 1.1 fonts, each licence beside it).
     * v1.15.23 since test 1606 (2026-12-07): the same six folders and saved variables, every name above still there, no new CVar or
     * binding writes; in a fight Manners_Combat's cure button gains a secure spell button per party member who needs the cure (its own
     * option, prompt.cureFightPeople), nothing PadMap reads.
     * v1.15.25 since test 1610 (2026-12-08): the same six folders and saved variables, every name above still there (MannersPrompt,
     * macrotext, MannersOptions, ModuleWelcomeOpen / DismissModuleWelcome, moduleWelcome1125 untouched), no new CVar or binding writes;
     * the cure-in-a-fight person row's line and placement, the thank / companion emote echo counts, an options-window switch fix, and
     * a battleground debug line (the game hides the team's buffs there), nothing PadMap reads.
     * v1.15.26 since test 1665 (2026-12-13): the same six folders and saved variables, every name above still there, no new CVar,
     * binding or macro writes; a fight-button move fix, battleground group buffs, campsite buffs left alone, a "no thanks in a raid"
     * switch (off), Fire / Frost Ward keys of their own; nothing PadMap reads.
     * v1.15.27 since test 1673 (2026-12-15; 1.15.28 is out, not taken: the owner's pick): the same six folders and saved variables,
     * every name above still there, no new CVar, binding or macro writes (sources compared); hunter pets fed / revived / praised from
     * its bar macro, an in-character interval fix, the fishing-lure reminder, /manners in a fight no longer blocked, "skip passers-by
     * above my level" off by default, fight and cure button fixes; nothing PadMap reads.
     * v1.15.28 for the test build after 1.0.60 (2026-12-18; held since 1.0.58, the owner's pick 12-18): the same six folders, 952
     * files and saved variables, every name above still there, no new CVar, binding or macro writes (every such line the same);
     * its own thank-you lines, Shadow Protection kept for yourself, food picked by the smallest stack; nothing PadMap reads. It
     * unpacks to 105 MB (its .tga textures), inside [unpackMax].
     * v1.16.3 since test 1690 (2026-12-21): the same six folders and saved variables, every name above still there (moduleWelcome1125
     * too: no new window at login), no new CVar, binding or macro writes (both packages compared). Its Achievements module now starts
     * switched off for a player who never chose (DefaultState). Its macro text can name a buff's lowest rank for passers-by (its own
     * option, off): "/cast <spell>(Rank 1)", read as before. It unpacks to 107 MB.
     * v1.17.0 since test 1701 (2026-12-25; the owner's pick): the same six folders and saved variables, every name above still there
     * (moduleWelcome1125 too), no new CVar or macro writes. The key a player gave Manners is now lent per action bar page by a secure
     * frame of its own (SetBindingClick): only keys assigned to Manners, as before. It unpacks to 119 MB.
     * v1.17.3 since test 1710 (2026-12-30; the owner's pick): the same six folders and saved variables, every name above still there,
     * no new CVar, binding or macro writes (every such line the same). New icon frames for its looks. It unpacks to 125 MB.
     */
    val MANNERS = Addon(
        id = "manners", title = "Manners", what = "On Smart Y: buffs other players back, and those missing your buff",
        by = "Sacha", license = "MIT", repo = "fpsacha/Manners", version = "1.17.3",
        core = Pkg("v1.17.3", "Manners-v1.17.3.zip", 19_601_747L, "f28ba0075def0f3f08287f080b0683a7ffad9a9db2f056d6aaead2041a4b74ab",
            listOf("Manners", "Manners_Achievements", "Manners_Combat", "Manners_MyBuffs", "Manners_Pets", "Manners_Services"),
            follow = follow("v", "Manners-v")),
        space = Regex("""Manners(_\w+)?"""), scan = listOf("Manners"), needs = quoted("MannersPrompt", "macrotext"))

    /**
     * FOREVER LOOT SPARKLES (svengabr/ForeverLootSparkles, GPL-3.0-or-later; by Sven, "conoar" on CurseForge, project 1729017; the
     * user, 2026-11-30: "Add it, optional and off"): keeps the game's loot sparkle on quest items switched on. At login, and again when
     * a graphics preset resets it, it sets the CVar outlineModeShowLootEffectWhenDisabled to 1 (only that one: 2.0 dropped 1.2 - 1.3.1's
     * soft-target sparkles, which broke self-cast and the interact key, and on its first 2.x login puts back the SoftTarget settings
     * those versions changed, only where they still hold its own values). The game keeps that setting after the add-on is removed: its
     * own options' "Show quest item sparkles" off writes 0 (a restart shows it), or /console outlineModeShowLootEffectWhenDisabled 0 -
     * its card says so ([Addon.note]). DS Forever writes no CVar for it and calls nothing in it (no [Addon.needs]). Its other file,
     * CreatorTooltip.lua, adds a line to its author's own characters' tooltips (no add-on of ours reads GameTooltip's lines or hooks its unit tooltips).
     * Optional and OFF: nothing downloads until the player's Install. v2.1.0 from its own GitHub release (GitHub's size and digest; the
     * zip's one folder, ForeverLootSparkles, its .toc Interface 16001 and X-Curse-Project-ID 1729017); never inside our APK
     * (GPL-3.0: we do not redistribute it; its LICENSE goes in with its folder).
     * v2.2.0 since test 1604 (2026-12-06; newer third-party versions go into a test build first): a French translation only (a new
     * Locales.lua, loaded first, and the .toc's Notes-frFR); the same one folder, the same one CVar and the same 2.x SoftTarget
     * put-back, no new CVar write, nothing about targeting or the interact key.
     * v2.3.0 since test 1701 (2026-12-25): a Russian translation only.
     */
    val SPARKLES = Addon(
        id = "foreverlootsparkles", title = "Loot Sparkles",
        what = "Keeps the loot sparkle on quest items, even after a graphics preset turns it off",
        by = "Sven (conoar)", license = "GPL-3.0-or-later", repo = "svengabr/ForeverLootSparkles", version = "2.3.0",
        core = Pkg("v2.3.0", "ForeverLootSparkles-v2.3.0-forever.zip", 28_689L, "456214d0ae4a70d8a898c3140ba49c321795c09ca0ddc0f53aaf5260587340f9",
            listOf("ForeverLootSparkles"), follow = follow("v", "ForeverLootSparkles-v", "-forever.zip")),
        space = Regex("""ForeverLootSparkles"""), scan = listOf("ForeverLootSparkles"),
        note = "Keeps the loot sparkle on quest items, even after a graphics preset turns it off. It turns on a game setting (loot " +
            "sparkle) that stays on if you remove it. To switch it back: untick it in the game's AddOns options and restart, or type " +
            "/console outlineModeShowLootEffectWhenDisabled 0.")

    /**
     * FOREVER SMART GRAPHICS (racha/forever-smart-graphics, MIT, by HouseLegend; CurseForge project 1812448; the owner, 2026-12-01: "I
     * want to try integrating this addon and seeing how it performs"): graphics settings that adjust themselves per place to a target
     * FPS (profiles, Smart mode, Find my best settings). Pinned at the owner's pick, its plain release v1.1.0 (2026-12-02, "Review and
     * pin 1.1.0"; was the prerelease v1.1.0-beta.3; GitHub's size and digest, rechecked from one download of the pinned zip; the
     * reviews: C:/dsf-work/thirdparty-review/fsg-1.1.0b3/REVIEW.md and fsg-1.1.0/REVIEW.md, the diff against beta.3): one
     * folder, ForeverSmartGraphics (.toc Interface 16001). It writes the game's graphics CVars (hidden engine ones too), the Target FPS
     * switch and, with its FPS cap option, maxFPS / useMaxFPS; RenderScale up to 200 %; nothing in combat. DS Forever calls nothing in it
     * (no [Addon.needs]). INSTALLED BY DEFAULT IN TEST BUILDS ONLY ([Addon.testOnly]: the owner, "only in your test build, to measure
     * it"); a release build offers its card with Install (2026-12-03, "show the card"). ONLY THE FRAME LIMIT (the user, 2026-12-03: "only
     * the frame limit when smart mode is on"; was "It takes over", 12-01): while it is in the game's AddOns and switched on AND its smart
     * mode is on, DS Forever's own frame limit steps aside; Render size and low-memory graphics never do ([SmartGraphics]). Its release
     * track is the plain releases (a newer plain release is a notice; betas are never followed).
     */
    val SMART_GRAPHICS = Addon(
        id = "foreversmartgraphics", title = "Smart Graphics",
        what = "Graphics that adjust themselves to your target FPS, place by place",
        by = "HouseLegend", license = "MIT", repo = "racha/forever-smart-graphics", version = "1.1.1",
        core = Pkg("v1.1.1", "ForeverSmartGraphics-v1.1.1.zip", 223_284L, "bf4394cf607390c0fb35afa887c43a269f90572488d501c4242026346801d505",
            listOf("ForeverSmartGraphics"), follow = follow("v", "ForeverSmartGraphics-v")),
        space = Regex("""ForeverSmartGraphics"""), scan = listOf("ForeverSmartGraphics"), testOnly = true,
        note = "While its smart mode is on it sets the game's frame rate: DS Forever's frame limit steps aside. Render size " +
            "and low-memory graphics stay yours. Type /fsg in the game to open it.")

    /**
     * LEVELSMITH (tsnider92/LevelSmith; all rights reserved, by Pythagorean): a step-by-step 1-300 leveling guide for the eight crafting
     * professions, and its LevelSmith_DSForever bridge, which feeds the Professions room's guide card (its `lsguide` document). One
     * package with both folders, LevelSmith-DSForever-<version>.zip, from its own GitHub releases (GitHub's size and digest); never
     * inside our APK. Optional and OFF until the player's Install. What DS Forever reads from it (the bridge's "lsguide" document type)
     * is checked in every package before it goes in. Its tags are the plain version ("1.4.0").
     */
    val LEVELSMITH = Addon(
        id = "levelsmith", title = "LevelSmith",
        what = "Step-by-step profession leveling, 1 to 300, in the Professions room's Guide tab; track it on Home",
        by = "Pythagorean", license = "All rights reserved", repo = "tsnider92/LevelSmith", version = "1.21.2",
        // 1.13.0 (2026-12-09, ours: the PR pinned 1.4.0): GitHub's size and digest; a TEST build first (the owner's rule).
        // 1.17.0 (2026-12-13, test 1665): the same two folders and LevelSmithDB; every name the Hub's hide uses still there
        // (LevelSmithFrame / Arrow / Welcome, LevelSmithAPI WindowOpen / RegisterCallback / Refresh, LevelSmith_Binding, the
        // LEVELSMITH command, welcomed / newsSeen); no CVar, binding or macro writes
        // 1.17.2 (2026-12-21, test 1690): read in full against 1.17.0: the bridge is the same, no new writes; it stops hooking the game's
        // item tooltip, which had the game refuse a click on a bag item ("LevelSmith has been blocked from an action", eating, drinking)
        // 1.21.2 (2026-12-23, the next test build; with the Guide tab's buttons, add-on p32): read in full, and the zip is its tagged
        // source. The bridge hands DS Forever its keys (WC.professionKeys) and sends the choices and the shopping list. Its old windows
        // are gone from this edition (LevelSmithFrame / Arrow / Welcome: the Hub's hide finds nothing to hide); it has a start card, a
        // trainer arrow and a profession picker of its own on the top screen instead, which nothing here hides. No CVar, binding or
        // macro writes, no secure frames
        core = Pkg("1.21.2", "LevelSmith-DSForever-1.21.2.zip", 152_984L, "b1300cf41da8b59f9c8e63c47d5cab5a73d448c2f69912db38f059db0b175775",
            listOf("LevelSmith", "LevelSmith_DSForever"), follow = follow("", "LevelSmith-DSForever-")),
        space = Regex("""LevelSmith(_DSForever)?"""), scan = listOf("LevelSmith_DSForever"), needs = quoted("lsguide"))

    /** the registry as it ships (the off-device tests put [ALL] back to it) */
    internal val PINNED: List<Addon> = listOf(SPOKEN, POLESTAR, QUESTTRAIL, MANNERS, SPARKLES, SMART_GRAPHICS, LEVELSMITH)
    var ALL: List<Addon> = PINNED
        internal set                                            // the off-device test swaps in its own

    /** "1.5 GB" / "447 MB" */
    fun size(mb: Int): String = if (mb >= 1000) "%.1f GB".format(java.util.Locale.ROOT, mb / 1000.0) else "$mb MB"
    /** free room kept beyond a package, for its download (the private storage) and its unpacking (the game folder) */
    const val SPACE_MARGIN = 200L * 1_000_000
    /** a package small enough to be fetched inside the launcher's start step (Polestar, QuestieDB's size); a bigger one downloads in
     *  the background and goes in at the next start */
    private const val SMALL = 100L * 1_000_000
    private const val DEADLINE_MS = 3 * 60 * 60_000L          // a 1.5 GB pack on a slow line: one download's whole budget

    // ---------------------------------------------------------------- the player's choices (private prefs: nothing is on by default)
    /** where the player's choices live: the app's private prefs; a map in the off-device test */
    interface Store { fun get(k: String, d: Boolean): Boolean; fun put(k: String, v: Boolean) }
    private var prefs: Store? = null
    @Volatile private var app: Context? = null
    fun init(c: Context) {
        ImportedAddons.init(c)                                  // its queued replacements go in at this object's start step
        SmartGraphics.init(c)                                   // Forever Smart Graphics' "in charge" record (Settings > Performance)
        SmartPresets.init(c)                                    // feat/fsg-presets: the Open world / City rows' steps
        if (prefs != null) return
        Settings.init(c)                                        // the base add-ons' choice (PolestarGuide) lives in Settings
        app = c.applicationContext
        if (awake == null) awake = wakeLockOf(c.applicationContext)
        val sp: SharedPreferences = c.applicationContext.getSharedPreferences("addons", Context.MODE_PRIVATE)
        start(object : Store {
            override fun get(k: String, d: Boolean) = sp.getBoolean(k, d)
            override fun put(k: String, v: Boolean) { sp.edit().putBoolean(k, v).apply() }
        }, File(c.applicationContext.filesDir, "dsforever/addons"))
    }
    /** the off-device test's way in: its own choices and folder (no Context) */
    internal fun start(store: Store, folder: File) {
        prefs = store
        dir = folder
        synchronized(live) { live.clear(); noRoom.clear() }
        loadState()
        // test40: Polestar / QuestTrail installed while Map's setting switched them in (no Install of their own then): their Install
        // stands now, so they stay until their Uninstall (once, flagged)
        for (a in ALL) if (!a.base && installed(a, "core") && prefs?.get("${a.id}.migrated", false) != true) {
            prefs?.put("${a.id}.migrated", true); if (!coreWanted(a)) prefs?.put("${a.id}.core", true)
        }
        // review of 2026-11-12: a QuestTrail player moved to Polestar (Settings' one-time move) would run both quest guides: QuestTrail's
        // Install is undone once, so it goes out to the backup at the next start with the game closed (never deleted)
        if (takeQuestTrailRetire()) { prefs?.put("${QUESTTRAIL.id}.migrated", true); prefs?.put("${QUESTTRAIL.id}.core", false) }
        // a renamed module (Spoken 3.6: Zones -> Places, Books -> Readables; PR 628 by divinesitcom): the player's choice carries over;
        // the old package itself goes out at the next start ([applyAtStart]'s orphans)
        for (a in ALL) for ((old, new) in a.renamed) if (prefs?.get("${a.id}.$old", false) == true) {
            prefs?.put("${a.id}.$new", true); prefs?.put("${a.id}.$old", false)
        }
        // anything asked for and not here yet carries on downloading (a 1.5 GB pack outlives the app being closed)
        resume()
    }
    /** Settings' one-time QuestTrail mark ([Settings.takeQuestTrailRetire]); the off-device tests set their own */
    @Volatile internal var takeQuestTrailRetire: () -> Boolean = { Settings.takeQuestTrailRetire() }
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    fun onChange(l: () -> Unit): () -> Unit { listeners.add(l); return { listeners.remove(l) } }   // its removal: HostEnds
    private fun changed() { for (l in listeners) runCatching { l() } }

    /**
     * A BASE ADD-ON'S CHOICE (the user, 2026-11-12; Polestar: [PolestarGuide]): true / false, null = not asked yet. The off-device
     * tests set their own
     */
    @Volatile var baseChoice: (Addon) -> Boolean? = { a -> if (a.id == POLESTAR.id) PolestarGuide.wanted(Settings.polestarGuide) else null }
    /** a base add-on's Install / Uninstall is its choice (Polestar: [PolestarGuide.set]) */
    @Volatile var setBaseChoice: (Addon, Boolean) -> Unit = { a, on -> if (a.id == POLESTAR.id) PolestarGuide.set(on) }

    /**
     * THE TEST BUILD FLAG (the owner, 2026-12-01, Forever Smart Graphics: "only in your test build"): BuildConfig.TEST_BUILD, false
     * unless the APK was built with -PdsfTestBuild=true (tools/build_release.py --test-build). The off-device tests set their own
     */
    @Volatile var testBuild: () -> Boolean = { BuildConfig.TEST_BUILD }
    /** a [Addon.testOnly] add-on in a test build: wanted until the player's Uninstall */
    fun testDefault(a: Addon): Boolean = a.testOnly && runCatching { testBuild() }.getOrDefault(false)

    /** the core is wanted: Install pressed (and not Uninstall since); a base add-on: its choice, and not asked yet = as it is now; a
     *  test-only add-on in a test build: until its Uninstall ([testDefault]) */
    fun coreWanted(a: Addon): Boolean =
        if (a.base) baseChoice(a) ?: present(a, "core") else prefs?.get("${a.id}.core", testDefault(a)) ?: false
    fun setCore(a: Addon, on: Boolean) {
        if (a.base) { setBaseChoice(a, on); return }
        prefs?.put("${a.id}.core", on); if (on) clearFailed(a, "core"); changed(); resume()
    }
    /** a base add-on's choice changed ([PolestarGuide.set]): its download starts (or stops) now, its move waits for the next start */
    fun choiceChanged(a: Addon) { if (coreWanted(a)) clearFailed(a, "core"); changed(); resume() }
    /** a base add-on not asked about yet: its package is fetched ahead (a Yes then goes in at once), never moved in */
    fun prefetch(a: Addon, key: String): Boolean = a.base && key == "core" && baseChoice(a) == null
    /** the package is downloaded: wanted, or fetched ahead */
    private fun fetchWanted(a: Addon, key: String): Boolean = wanted(a, key) || prefetch(a, key)
    /** MAP'S HOOK (its Quest tracking picker): choosing an add-on that is not installed starts its install, as Install here does */
    fun install(a: Addon) { if (!coreWanted(a)) setCore(a, true) }
    /** an installed package goes out at the next start: its Install undone (Uninstall), or its module switched off */
    fun goesOut(a: Addon, key: String): Boolean = present(a, key) && !wanted(a, key)
    /** some version of the package is in the game (the pinned one, or an older one the pin moved on from) */
    fun present(a: Addon, key: String): Boolean = state(a, key).optString("in").isNotEmpty()

    fun moduleOn(a: Addon, m: Module): Boolean = prefs?.get("${a.id}.${m.id}", false) ?: false
    fun setModule(a: Addon, m: Module, on: Boolean) { prefs?.put("${a.id}.${m.id}", on); if (on) clearFailed(a, m.id); changed(); resume() }
    fun option(a: Addon, o: Option): Boolean = prefs?.get("${a.id}.opt.${o.id}", o.default) ?: o.default
    fun setOption(a: Addon, o: Option, on: Boolean) { prefs?.put("${a.id}.opt.${o.id}", on); changed() }

    /** a package is wanted: the core while [coreWanted]; a module while the core is wanted AND it is switched on */
    fun wanted(a: Addon, key: String): Boolean =
        coreWanted(a) && (key == "core" || a.modules.firstOrNull { it.id == key }?.let { moduleOn(a, it) } == true)
    /** a version that counts is in: the pin, or the newer release the player's Update brought in ("taken"); a pressed Update still on
     *  its way, or a way back still waiting, leaves it installed: the add-on stays in use meanwhile */
    fun installed(a: Addon, key: String): Boolean {
        val st = state(a, key)
        val tag = st.optString("in").ifEmpty { return false }
        return tag == pinOf(a, key)?.tag || tag == st.optString("taken").ifEmpty { null }
    }
    /** package [key] has something to bring in: nothing in, or not the version that counts now ([pkgOf]: the pin, or a pressed Update) */
    private fun due(a: Addon, key: String): Boolean = state(a, key).optString("in") != pkgOf(a, key)?.tag
    fun coreInstalled(a: Addon): Boolean = installed(a, "core")
    /** the AddOns folders package [key] of [a] put in (its state's own list: Polestar's guides, databases and names too); empty = none */
    fun folders(a: Addon, key: String): List<String> =
        state(a, key).optJSONArray("folders")?.let { j -> (0 until j.length()).map { j.optString(it) }.filter { it.isNotEmpty() } } ?: emptyList()
    /** the package as this DS Forever version pins it (what DS Forever tested) */
    private fun pinOf(a: Addon, key: String): Pkg? = a.pkgs().firstOrNull { it.first == key }?.second
    /** the package that counts now: the newer release the player pressed Update for ([taken]), else the pin */
    private fun pkgOf(a: Addon, key: String): Pkg? = pinOf(a, key)?.let { taken(a, key) ?: it }
    /** every package of [a] as it counts now */
    private fun pkgsNow(a: Addon): List<Pair<String, Pkg>> = a.pkgs().map { (k, p) -> k to (taken(a, k) ?: p) }

    // ---------------------------------------------------------------- newer versions: the notice, the Update, the way back (2026-11-29)
    /** the version in a tag or a file name: its last run of numbers ("spoken/v3.13.2" -> "3.13.2", "v0.4.3.1" -> "0.4.3.1") */
    internal fun versionOf(tag: String): String = Regex("""\d+(?:\.\d+)*(?:-(?:alpha|beta|rc)\.?\d+)?""").findAll(tag).lastOrNull()?.value ?: tag
    private fun newerThan(tag: String, than: String): Boolean = compareVersions(versionOf(tag), versionOf(than)) > 0
    /**
     * versions in order, a prerelease BELOW its plain version (Forever Smart Graphics' pin v1.1.0-beta.3: the plain 1.1.0 is newer,
     * beta.4 newer than beta.3); plain versions exactly as [DependencyAddons.compare] ("1.10" above "1.2"). Pure
     */
    internal fun compareVersions(a: String, b: String): Int {
        val pre = Regex("""-(alpha|beta|rc)\.?(\d+)$""")
        val pa = pre.find(a); val pb = pre.find(b)
        val base = DependencyAddons.compare(if (pa != null) a.substring(0, pa.range.first) else a, if (pb != null) b.substring(0, pb.range.first) else b)
        if (base != 0) return base
        if (pa == null || pb == null) return (if (pa == null) 1 else 0) - (if (pb == null) 1 else 0)
        val rank = listOf("alpha", "beta", "rc")
        val r = rank.indexOf(pa.groupValues[1]).compareTo(rank.indexOf(pb.groupValues[1]))
        return if (r != 0) r else pa.groupValues[2].toLong().compareTo(pb.groupValues[2].toLong())
    }
    private val SHA = Regex("[0-9a-f]{64}")
    /** a newer release's size is believable: more than nothing, at most [GROW] times the pin's and never past [MAX_PKG] */
    internal fun sane(p: Pkg, size: Long): Boolean = size in 1..minOf(p.bytes * GROW, MAX_PKG)
    const val GROW = 4L
    /** at most every [CHECK_MS] per repo (GitHub's unauthenticated API allows 60 calls an hour; QuestieDB's rhythm) */
    const val CHECK_MS = DependencyAddons.RECHECK_MS

    /** a release record ("tag", "asset", "bytes", "sha256") as a package of [pin]'s own track, or null when it is not one */
    private fun recPkg(pin: Pkg, j: JSONObject?): Pkg? {
        val fo = pin.follow ?: return null
        if (j == null || pin.url != null) return null
        val tag = j.optString("tag"); val asset = j.optString("asset"); val bytes = j.optLong("bytes"); val sha = j.optString("sha256")
        val v = fo.tag.matchEntire(tag)?.groupValues?.get(1) ?: return null
        if (fo.asset.matchEntire(asset)?.groupValues?.get(1) != v || !sha.matches(SHA) || !sane(pin, bytes)) return null
        // its main folder only: the checks ([verify]) want it there; its other folders are its own (within the add-on's space)
        return Pkg(tag, asset, bytes, sha, pin.folders.take(1), former = pin.former, follow = fo, kept = pin.kept)
    }
    @Synchronized private fun stateObj(k: String): JSONObject? {
        val f = dir?.let { File(it, "state.json") }
        if (f != null && f.lastModified() != stateAt) loadState()
        return stateJ.optJSONObject(k)
    }
    @Synchronized private fun putStateJ(k: String, j: JSONObject) { stateJ.put(k, j); saveState() }

    /** the release the player pressed Update for, while it is above the pin (a DS Forever pin that caught up makes it the pin's) */
    private fun taken(a: Addon, key: String): Pkg? {
        val pin = a.pkgs().firstOrNull { it.first == key }?.second ?: return null
        return recPkg(pin, stateObj("${a.id}/$key/take"))?.takeIf { newerThan(it.tag, pin.tag) }
    }
    /** [p] is a release the player's Update took, not package [key]'s pin */
    private fun isTaken(a: Addon, key: String, p: Pkg): Boolean = pinOf(a, key)?.let { it.tag != p.tag } ?: false

    /** THE NOTICE: the newer release GitHub has for installed package [key], above the version in, not held, not pressed yet; null = none */
    fun notice(a: Addon, key: String): Pkg? {
        val pin = pinOf(a, key) ?: return null
        if (a.repo.isEmpty() || !a.follows(pin) || !wanted(a, key) || !installed(a, key)) return null
        val p = recPkg(pin, stateObj("${a.id}/$key/latest")) ?: return null
        val inTag = state(a, key).optString("in")
        if (!newerThan(p.tag, inTag) || heldTag(a, key) == p.tag || taken(a, key)?.tag == p.tag) return null
        return p
    }
    /** the packages of [a] with a notice (its core first) */
    fun notices(a: Addon): List<Pair<String, Pkg>> = a.pkgs().mapNotNull { (k, _) -> notice(a, k)?.let { k to it } }
    /** THE UPDATE PRESS (Settings > Add-ons): every package of [a] with a notice is taken; it downloads now (as an Install: Wi-Fi, or any
     *  network for a base add-on) and goes in at the next start with the game closed. True = something was taken */
    fun takeUpdate(a: Addon): Boolean {
        val ns = notices(a)
        for ((k, p) in ns) {
            putStateJ("${a.id}/$k/take", JSONObject().put("tag", p.tag).put("asset", p.asset).put("bytes", p.bytes).put("sha256", p.sha256)
                .put("at", System.currentTimeMillis()))
            clearFailed(a, k)
            log("add-ons: ${nameOf(a, k)} ${versionOf(p.tag)}: Update pressed (not tested by DS Forever)")
        }
        if (ns.isNotEmpty()) { changed(); resume() }
        return ns.isNotEmpty()
    }
    /** an update the player took is in (not the pin): NOT TESTED BY DS FOREVER */
    fun untested(a: Addon): Boolean = a.pkgs().any { (k, p) -> state(a, k).optString("in").let { it.isNotEmpty() && it != p.tag && it == state(a, k).optString("taken") } }
    /** an Update was pressed (on its way in, or in): the band's way back is offered */
    fun updateTaken(a: Addon): Boolean = a.pkgs().any { (k, _) -> taken(a, k) != null }
    /** package [key] goes back to the pin at the next start: an untested version in, its Update undone */
    private fun goingBack(a: Addon, key: String): Boolean {
        val st = state(a, key); val inTag = st.optString("in")
        return inTag.isNotEmpty() && inTag != pinOf(a, key)?.tag && inTag == st.optString("taken") && taken(a, key) == null
    }
    /**
     * "GO BACK TO THE TESTED VERSION": every Update of [a] undone. Not in yet: its download freed, nothing else changes. In: the pinned
     * version comes back at the next start with the game closed, from the backup the Update left ([restoreAtStart]: no download),
     * else by the pin's own download (its pinned sha256)
     */
    fun goBack(a: Addon) {
        for ((k, pin) in a.pkgs()) {
            val t = taken(a, k) ?: continue
            zipOf(t).let { z -> z.delete(); File(z.path + ".part").let { pt -> pt.delete(); synced(pt).delete() } }
            synchronized(this) { stateJ.remove("${a.id}/$k/take") }
            val st = state(a, k)
            if (st.optString("zip") == t.tag) st.remove("zip")
            st.remove("failed"); st.remove("why")
            putState(a, k, st)
            log("add-ons: ${nameOf(a, k)}: back to the tested version ${versionOf(pin.tag)} (${if (goingBack(a, k)) "at the next start" else "the Update undone"})")
        }
        changed(); resume()
    }
    /** the version in the game (the one in, else the pin's): the band's Version */
    fun versionNow(a: Addon): String = versionOf(state(a, "core").optString("in").ifEmpty { a.core.tag })

    /** the checks' own signature: a hold stands only while the checks are the same ([Addon.needs], [Addon.space], the game's
     *  interface); a DS Forever update that changes them lets a held release be pressed again */
    private fun checkSig(a: Addon): String =
        (a.needs.map { it.rx.pattern } + listOfNotNull(a.space?.pattern) + ImportedAddons.GAME_INTERFACE.toString()).joinToString("\u0001").hashCode().toString()
    private fun heldTag(a: Addon, key: String): String? =
        stateObj("${a.id}/$key/held")?.takeIf { it.optString("sig") == checkSig(a) }?.optString("tag")?.ifEmpty { null }
    /** the release held for package [key] (it failed [verify]) and why, while it is newer than the version in; null = none */
    fun heldNow(a: Addon, key: String): Pair<String, String>? {
        val h = stateObj("${a.id}/$key/held")?.takeIf { it.optString("sig") == checkSig(a) } ?: return null
        val tag = h.optString("tag"); val inTag = state(a, key).optString("in")
        if (tag.isEmpty() || (inTag.isNotEmpty() && !newerThan(tag, inTag))) return null
        return versionOf(tag) to h.optString("why")
    }
    private fun hold(a: Addon, key: String, p: Pkg, why: String) =
        putStateJ("${a.id}/$key/held", JSONObject().put("tag", p.tag).put("why", why).put("sig", checkSig(a)).put("at", System.currentTimeMillis()))

    /**
     * THE VERSION PICK (PR 628 by divinesitcom): among a repo's [rels] (GitHub's releases list), the newest plain release (no draft, no
     * prerelease) on [p]'s own track ([Follow.tag]) above [p]'s version, whose asset is named for that same version ([Follow.asset]),
     * with GitHub's own sha256 digest and a believable size ([sane]); null = none
     */
    internal fun newest(rels: JSONArray, p: Pkg): JSONObject? {
        val fo = p.follow ?: return null
        var best: JSONObject? = null; var bestV = versionOf(p.tag)
        for (i in 0 until rels.length()) {
            val r = rels.optJSONObject(i) ?: continue
            if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
            val tag = r.optString("tag_name")
            val v = fo.tag.matchEntire(tag)?.groupValues?.get(1) ?: continue
            if (compareVersions(v, bestV) <= 0) continue
            val assets = r.optJSONArray("assets") ?: continue
            val asset = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
                .firstOrNull { fo.asset.matchEntire(it.optString("name"))?.groupValues?.get(1) == v } ?: continue
            val sha = asset.optString("digest").removePrefix("sha256:").lowercase()
            if (!sha.matches(SHA) || !sane(p, asset.optLong("size"))) continue
            best = JSONObject().put("tag", tag).put("asset", asset.optString("name")).put("bytes", asset.optLong("size")).put("sha256", sha)
            bestV = v
        }
        return best
    }

    /**
     * THE CHECK (PR 628's, metadata only): for every followed package that is installed and wanted, one call per repo (its newest
     * releases; at most every [CHECK_MS], [force] = now), the pick by [newest], kept as "<id>/<key>/latest" in the state file: a NOTICE,
     * nothing downloaded. Offline or any failure: nothing changes. True = something new to tell.
     */
    internal fun checkUpdates(now: Long = System.currentTimeMillis(), force: Boolean = false): Boolean {
        var found = false
        val byRepo = HashMap<String, JSONArray?>()
        for (a in ALL) {
            if (a.repo.isEmpty() || !coreWanted(a)) continue
            for ((key, pin) in a.pkgs()) {
                if (!a.follows(pin) || !wanted(a, key) || !installed(a, key)) continue
                if (!byRepo.containsKey(a.repo)) {
                    val at = stateObj("check:${a.repo}")?.optLong("at") ?: 0L
                    if (!force && now - at in 0 until CHECK_MS) continue
                    // one call per repo per pass, a failed one too (offline: null, not asked again for the repo's next package)
                    byRepo[a.repo] = runCatching {
                        JSONArray(DependencyAddons.getText("${DependencyAddons.api}/repos/${a.repo}/releases?per_page=100"))
                    }.getOrNull()
                    putStateJ("check:${a.repo}", JSONObject().put("at", now).put("ok", byRepo[a.repo] != null))
                }
                val best = newest(byRepo[a.repo] ?: continue, pin) ?: continue
                if (best.optString("tag") == stateObj("${a.id}/$key/latest")?.optString("tag")) continue
                putStateJ("${a.id}/$key/latest", best.put("seen", now))
                log("add-ons: ${nameOf(a, key)} ${versionOf(best.optString("tag"))} is out on GitHub (a notice; nothing downloaded)")
                found = true
            }
        }
        if (found) changed()
        return found
    }
    /** a check is due: an installed followed package of a wanted add-on's repo was not looked at for [CHECK_MS] */
    private fun checkDue(now: Long): Boolean = ALL.any { a ->
        a.repo.isNotEmpty() && coreWanted(a) && a.pkgs().any { (k, p) -> a.follows(p) && wanted(a, k) && installed(a, k) } &&
            (stateObj("check:${a.repo}")?.optLong("at") ?: 0L).let { at -> now - at !in 0 until CHECK_MS }
    }

    /** "Spoken" / "Spoken Quests" */
    private fun nameOf(a: Addon, key: String) = if (key == "core") a.title else "${a.title} ${a.modules.firstOrNull { it.id == key }?.title ?: key.replaceFirstChar { it.uppercase() }}"

    /**
     * THE BAND'S LINE ON NEWER VERSIONS (Settings > Add-ons; null = none), one at a time: an Update that could not go in, one held, a
     * way back waiting, an untested version in, an Update on its way, the notice. Each a template of Tr's
     */
    fun updateLine(a: Addon): String? {
        if (!coreWanted(a) || !present(a, "core")) return null
        val keys = a.pkgs().map { it.first }.filter { wanted(a, it) }
        for (k in keys) taken(a, k)?.let { t -> if (due(a, k) && failedWhy(a, k) != null) return "Update to ${nameOf(a, k)} ${versionOf(t.tag)} could not go in" }
        if (keys.any { heldNow(a, it) != null }) return "Update held: not compatible yet"
        if (keys.any { goingBack(a, it) }) return "Going back to the tested version at the next start"
        for (k in keys) taken(a, k)?.let { t ->
            return if (due(a, k)) "Update to ${nameOf(a, k)} ${versionOf(t.tag)}: not tested by DS Forever"
                   else "${nameOf(a, k)} ${versionOf(t.tag)} is not tested by DS Forever"
        }
        notices(a).firstOrNull()?.let { (k, p) ->
            return "A newer version is out: ${nameOf(a, k)} ${versionOf(p.tag)} (you have ${versionOf(state(a, k).optString("in"))})"
        }
        return null
    }
    /** the Update's download, every package with a notice: the band's button ("Update (96 MB)") */
    fun updateMb(a: Addon): Int = notices(a).sumOf { it.second.mb }

    // ---------------------------------------------------------------- the checks before a package goes in (PR 628 by divinesitcom)
    /**
     * The most package [p] may unpack to: its zip x1.5 + 50 MB (an audio pack barely compresses), or x[UNPACK_RATIO] for a package of
     * text and uncompressed textures, never past [MAX_PKG]; more is refused as a zip bomb. The first rule alone refused Manners on the
     * Thor (PR 628, 2026-11-28): its .tga textures unpack 5.5x (1.12.6: 16.3 MB -> 89.4 MB).
     */
    internal fun unpackMax(p: Pkg): Long = minOf(maxOf(p.bytes * 3 / 2 + 50_000_000L, p.bytes * UNPACK_RATIO), MAX_PKG)
    const val UNPACK_RATIO = 8L
    const val MAX_PKG = 4_000_000_000L

    /** WoW Forever's interface line: a .toc listing any 160xx (1.60.x: [ImportedAddons.GAME_INTERFACE]'s family) */
    internal fun forForever(iface: List<Int>): Boolean = iface.any { it / 100 == ImportedAddons.GAME_INTERFACE / 100 }
    /** a file of the add-on's code looked through for its [Addon.needs] (a data file past this size is not code) */
    private const val SCAN_MAX = 8L * 1024 * 1024

    /**
     * THE CHECKS BEFORE A PACKAGE GOES IN (PR 628 by divinesitcom, 2026-11-27): the unpacked copy in [staging]: every folder that would
     * go in (one with a .toc) is one of [a]'s own ([Addon.space]: never another add-on's, never ours); its main folder (the first of
     * [Pkg.folders]) is there; no folder whose .toc files name only other games' Interface numbers (a retail or Classic Era build: a
     * .toc with none says nothing either way); and, for its core, every [Addon.needs] is in the Lua / XML of its [Addon.scan] folders.
     * null = it may go in, else why not. Run for EVERY package (a pin too: a wrong zip or flavour is caught before AddOns changes).
     */
    internal fun verify(a: Addon, key: String, p: Pkg, staging: File): String? {
        val folders = staging.listFiles()?.filter { it.isDirectory && DependencyAddons.installedVersion(it) != null } ?: emptyList()
        a.space?.let { sp -> folders.firstOrNull { !sp.matches(it.name) }?.let { return "it brings ${it.name}, not one of ${a.title}'s own folders" } }
        p.folders.firstOrNull()?.let { main -> if (folders.none { it.name == main }) return "it has no $main" }
        for (d in folders) {
            val ifaces = d.listFiles()?.filter { it.isFile && it.name.endsWith(".toc", true) }
                ?.map { runCatching { ImportedAddons.parseToc(it.readText()).iface }.getOrDefault(emptyList()) } ?: emptyList()
            if (ifaces.any { it.isNotEmpty() } && ifaces.none { forForever(it) }) return "${d.name} is made for another game version"
        }
        if (key == "core") missingNeeds(a, staging).firstOrNull()?.let { return "$it is gone" }
        return null
    }

    /** the [Addon.needs] not found in the Lua / XML of [a]'s [Addon.scan] folders under [root] */
    internal fun missingNeeds(a: Addon, root: File): List<String> {
        val left = a.needs.toMutableList()
        if (left.isEmpty()) return emptyList()
        for (d in a.scan.map { File(root, it) }.filter { it.isDirectory }) {
            for (f in d.walkTopDown().filter { it.isFile && it.length() <= SCAN_MAX &&
                    (it.name.endsWith(".lua", true) || it.name.endsWith(".xml", true)) }) {
                if (left.isEmpty()) break
                val t = runCatching { f.readText() }.getOrNull() ?: continue
                left.removeAll { it.rx.containsMatchIn(t) }
            }
        }
        return left.map { it.what }
    }

    /** the keys of [a] the state file still records as in that [a] no longer has (a retired or renamed module: Spoken's Zones, Books) */
    @Synchronized private fun orphans(a: Addon): List<String> {
        val f = dir?.let { File(it, "state.json") }
        if (f != null && f.lastModified() != stateAt) loadState()
        val keys = a.pkgs().map { it.first }.toSet()
        return stateJ.keys().asSequence().filter { it.startsWith("${a.id}/") && it.count { c -> c == '/' } == 1 }
            .map { it.substringAfter('/') }.filter { it !in keys && stateJ.optJSONObject("${a.id}/$it")?.optString("in").orEmpty().isNotEmpty() }
            .toList()
    }

    // ---------------------------------------------------------------- a move that failed (issues #135 #83 #117 #139, 2026-11-11)
    /**
     * A package whose move into AddOns failed at a start is NOT tried again on every Play (#135: the 1.54 GB Spoken Quests pack was
     * unpacked again and failed again under "Preparing your game art..." on each of five Plays). It is recorded against the package's
     * own content ([sig]: tag, size, sha256) and tried again only when the pin changes or from Settings > Add-ons ([retry]: the add-on's
     * Try again, or the module switched off and on).
     */
    internal fun sig(p: Pkg): String = "${p.tag}|${p.bytes}|${p.sha256}"
    /** why package [key] of [a] did not go in at an earlier start, while that is still the pinned content; null = not failed */
    fun failedWhy(a: Addon, key: String): String? {
        val p = pkgOf(a, key) ?: return null
        val st = state(a, key)
        return if (st.optString("failed") == sig(p)) st.optString("why").ifEmpty { "it could not be moved in" } else null
    }
    /** any package of [a] that failed to go in (its row's Try again) */
    fun anyFailed(a: Addon): Boolean = a.pkgs().any { (k, _) -> wanted(a, k) && due(a, k) && failedWhy(a, k) != null }
    /** any package of [a] whose download stopped (no failed move): the band's own Try again */
    fun anyStopped(a: Addon): Boolean = a.pkgs().any { (k, _) -> status(a, k).kind == Kind.FAILED && failedWhy(a, k) == null }
    /** Settings > Add-ons' Try again: every failed package of [a] goes in again at the next start, a stopped download goes on now */
    fun retry(a: Addon) { for ((k, _) in a.pkgs()) clearFailed(a, k); changed(); resume() }
    private fun clearFailed(a: Addon, key: String) {
        val st = state(a, key)
        if (st.has("failed")) { st.remove("failed"); st.remove("why"); putState(a, key, st) }
    }

    // ---------------------------------------------------------------- what each package is doing (for its row)
    enum class Kind { NONE, WAITING_WIFI, NO_SPACE, DOWNLOADING, DOWNLOADED, INSTALLED, REMOVING, FAILED }
    /** [got] / [total]: a running download's bytes so far and its size (the start screen's bar); -1 = not told */
    data class Status(val kind: Kind, val line: String, val pct: Int = -1, val got: Long = -1, val total: Long = -1)

    private val live = HashMap<String, Status>()           // "<addon>/<key>" -> what the worker is doing now
    /** a downloaded package its unpack had no room for at the last start: the game folder and the room it needs there */
    private val noRoom = HashMap<String, Pair<File, Long>>()
    /** the free room in [f]'s volume (the tests set their own) */
    @Volatile internal var freeSpace: (File) -> Long = { it.usableSpace }
    private var dir: File? = null
    private var stateJ = JSONObject()                       // "<addon>/<key>" -> { in: installed tag, folders: [...], zip: verified tag }

    /** the state file's time when it was read: the launcher's step may run in another process; a newer file is read again */
    private var stateAt = 0L
    @Synchronized private fun state(a: Addon, key: String): JSONObject {
        val f = dir?.let { File(it, "state.json") }
        if (f != null && f.lastModified() != stateAt) loadState()
        return stateJ.optJSONObject("${a.id}/$key") ?: JSONObject()
    }
    @Synchronized private fun putState(a: Addon, key: String, j: JSONObject) {
        stateJ.put("${a.id}/$key", j)
        saveState()
    }
    /**
     * THE STATE FILE, DURABLY (fix/addon-install-harden's rule for our own add-ons, 2026-11-29: a cut or garbled state.json loses every
     * record and downloads every package again, Spoken's 1.5 GB too): written beside itself ([io]: flushed and fsynced), read back
     * through a fresh read and compared byte for byte, renamed over the old file, its folder synced. A write that does not read back
     * never replaces the file: the old records stand. (Android gives an app no way past the page cache - no posix_fadvise, no
     * O_DIRECT in android.system.Os - so the read-back is a fresh read after the fsync; the fsync is what makes the bytes stay.)
     */
    @Synchronized private fun saveState() {
        val d = dir ?: return
        val f = File(d, "state.json"); val tmp = File(d, "state.json.new")
        try {
            d.mkdirs()
            val b = stateJ.toString().toByteArray(Charsets.UTF_8)
            val refused = io.write(tmp, b)
            if (!tmp.readBytes().contentEquals(b)) throw IOException("it did not read back as written")
            val moved = runCatching {
                java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING); true
            }.getOrElse { tmp.renameTo(f) }
            if (!moved) throw IOException("it could not replace the old one")
            io.syncDir(d)?.let { log("add-ons: the state folder's sync was refused ($it)") }
            refused?.let { log("add-ons: the state file's sync was refused ($it)") }
            stateAt = f.lastModified()
        } catch (t: Throwable) {
            log("add-ons: the state file was not written (${t.message}): the last one stands")
        } finally { if (tmp.exists()) tmp.delete() }
    }
    /** one record of the state file gone (a retired package's) */
    @Synchronized private fun dropState(k: String) { stateJ.remove(k); saveState() }
    @Synchronized private fun loadState() {
        val f = File(dir ?: return, "state.json")
        stateAt = f.lastModified()
        stateJ = runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject())
    }

    /** the row's word on package [key] of [a] */
    fun status(a: Addon, key: String): Status {
        val p = pkgOf(a, key) ?: return Status(Kind.NONE, "")
        val inst = !due(a, key)                                               // the version that counts now is in
        val want = wanted(a, key)
        // what the worker is doing, while it is wanted and not in yet (an installed package is installed, whatever it did before)
        // another version still in (the pin moved on, a pressed Update, a way back): the row says which
        val older = state(a, key).optString("in").takeIf { it.isNotEmpty() && !inst }
        val ver = versionOf(p.tag)
        val back = older != null && goingBack(a, key)
        val to = if (back) "Back to $ver" else "Update to $ver"
        // the way back from the Update's own backup: nothing to download, it goes in at the next start
        if (back && want && stateObj("${a.id}/$key")?.optJSONObject("prev")?.optString("tag") == p.tag)
            return Status(Kind.DOWNLOADED, "Back to $ver when the game next starts")
        // #135 (2026-11-11): a move that failed waits for the player's Try again; the row says why and where
        if (want && !inst) failedWhy(a, key)?.let { why ->
            return Status(Kind.FAILED, "Could not go in ($why): ${if (key == "core") "Try again" else "Try again on the ${a.title} row"}")
        }
        synchronized(live) { live["${a.id}/$key"] }?.let { if (want && !inst) return if (older != null) it.copy(line = "$to: ${it.line}") else it }
        return when {
            (inst || older != null) && !want -> Status(Kind.REMOVING, "Moves out when the game next starts (kept in a backup)")
            inst && key == "core" && a.inUse != null ->
                if (a.inUse.invoke()) Status(Kind.INSTALLED, "Installed: in use") else Status(Kind.INSTALLED, "Installed, not in use: choose it in ${a.usedIn}")
            inst -> Status(Kind.INSTALLED, "Installed")
            want && state(a, key).optString("zip") == p.tag && zipOf(p).length() == p.bytes -> lackingRoom(a, key)?.let { need ->
                "Needs ${size((need / 1_000_000).toInt())} free on this device".let { Status(Kind.NO_SPACE, if (older != null) "$to: $it" else it) } } ?:
                Status(Kind.DOWNLOADED, if (older != null) "$to downloaded: goes in when the game next starts" else "Downloaded: goes in when the game next starts")
            want && older != null -> Status(Kind.DOWNLOADING, "$to: waiting to download", -1)
            want -> Status(Kind.DOWNLOADING, "Waiting to download", -1)
            else -> Status(Kind.NONE, "${size(p.mb)} download")
        }
    }

    /** the room downloaded package [key] of [a] still lacks in the game folder ([noRoom]), looked at now; null = it can go in */
    private fun lackingRoom(a: Addon, key: String): Long? =
        synchronized(live) { noRoom["${a.id}/$key"] }?.let { (root, need) -> need.takeIf { freeSpace(root) < it } }

    /**
     * THE START SCREEN'S ADD-ONS ROW WHILE A THIRD-PARTY PACKAGE IS ON ITS WAY (the user on test 1545, 2026-11-29: "Why does the screen show
     * addons complete while downloading addons? It should show a progress bar there"; the pins of 1545 - Polestar 0.4.3.1, Spoken 3.13.2
     * and its packs, Manners 1.12.6 - downloaded after the update while the row said "Add-ons" with a tick, which counted only our own
     * WowCompanion set). What is still to come, most pressing first: a download running now (its real bytes, from the worker's own
     * progress), one waiting its turn on the worker, one waiting for Wi-Fi or room, one stopped, one downloaded and going in with the
     * next start (Play's own step moves it in); null = every package wanted is in (or Add-ons has not started yet: nothing runs before
     * [init]). A package fetched ahead (a base add-on not asked about yet) counts only while its download runs. [more] = the others.
     */
    fun getting(): SetupFlow.AddonsGet? {
        if (dir == null) return null
        val all = ArrayList<SetupFlow.AddonsGet>()
        for (a in ALL) for ((key, p) in pkgsNow(a)) {
            val want = wanted(a, key)
            if (!due(a, key) || !(want || prefetch(a, key))) continue
            val st = status(a, key)
            val name = (if (key == "core") a.title else "${a.title} ${a.modules.firstOrNull { it.id == key }?.title ?: key}") + " " + versionOf(p.tag)
            val g = when (st.kind) {
                Kind.DOWNLOADING -> if (st.pct >= 0) SetupFlow.AddonsGet(SetupFlow.AddonsGet.Kind.DOWNLOADING, name,
                    st.got.takeIf { it >= 0 } ?: (p.bytes * st.pct / 100), st.total.takeIf { it > 0 } ?: p.bytes)
                    else if (want) SetupFlow.AddonsGet(SetupFlow.AddonsGet.Kind.QUEUED, name) else null
                Kind.WAITING_WIFI -> if (want) SetupFlow.AddonsGet(SetupFlow.AddonsGet.Kind.WIFI, name) else null
                Kind.NO_SPACE -> if (want) SetupFlow.AddonsGet(SetupFlow.AddonsGet.Kind.SPACE, name) else null
                Kind.FAILED -> if (want) SetupFlow.AddonsGet(SetupFlow.AddonsGet.Kind.FAILED, name) else null
                Kind.DOWNLOADED -> if (want) SetupFlow.AddonsGet(SetupFlow.AddonsGet.Kind.NEXT_START, name) else null
                else -> null
            }
            if (g != null) all += g
        }
        val first = all.minByOrNull { it.kind.ordinal } ?: return null
        return first.copy(more = all.size - 1)
    }

    private fun setLive(a: Addon, key: String, s: Status?) {
        synchronized(live) { if (s == null) live.remove("${a.id}/$key") else live["${a.id}/$key"] = s }
        changed()
    }

    // ---------------------------------------------------------------- the download (background, one at a time)
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "addons-dl").apply { isDaemon = true } }
    private val queued = HashSet<String>()

    /** every wanted package not installed and not downloaded yet goes on the worker (once) */
    /** the off-device renders: never download (their states are set by [previewLive] and the state file) */
    @Volatile internal var noFetch = false
    internal fun previewLive(a: Addon, key: String, s: Status?) = setLive(a, key, s)

    fun resume() {
        if (dir == null || noFetch) return
        // newer versions (2026-11-29): a due look at GitHub's METADATA on the worker; what it finds is a notice only (never queued here)
        if (checkDue(System.currentTimeMillis()) && synchronized(queued) { queued.add("check") }) worker.execute {
            try { runCatching { checkUpdates() } } finally { synchronized(queued) { queued.remove("check") } }
        }
        for (a in ALL) for ((key, p) in pkgsNow(a)) {
            if (!fetchWanted(a, key) || !due(a, key) || state(a, key).optString("zip") == p.tag) continue
            // a way back that the Update's backup brings at the next start: nothing to download
            if (goingBack(a, key) && state(a, key).optJSONObject("prev")?.optString("tag") == p.tag) continue
            val id = "${a.id}/$key"
            val fresh = synchronized(queued) { queued.add(id) }
            if (!fresh) continue
            // an earlier try's word (no Wi-Fi, no room, stopped) is over: it waits its turn again
            if (synchronized(live) { live[id]?.kind } in RETRIED) setLive(a, key, null)
            worker.execute {
                try { if (fetchWanted(a, key)) fetch(a, key, p) }
                finally { synchronized(queued) { queued.remove(id) } }
            }
        }
    }

    private val RETRIED = setOf(Kind.WAITING_WIFI, Kind.NO_SPACE, Kind.FAILED)

    /** the off-device test: one package's download, on this thread */
    internal fun fetchNow(a: Addon, key: String) { pkgOf(a, key)?.let { fetch(a, key, it) } }

    private fun zipOf(p: Pkg): File = File(dir ?: File("."), "dl/${p.asset}")

    /** Wi-Fi (an unmetered network) now; true when nothing can tell (a test, no service) */
    private fun unmetered(): Boolean = runCatching {
        val cm = app?.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }.getOrDefault(true)

    /** the packages being downloaded right now (the worker or the start step): one writer per .part file */
    private val fetching = HashSet<String>()

    /**
     * one package: room, Wi-Fi, the download (resumed), its size and pinned sha256; then it waits for a start with the game closed.
     * ONE AT A TIME PER PACKAGE (review of 2026-11-12: the worker queued by [start] and the start step both wrote the same .part, which
     * then failed its size / sha256 check): a second caller while one runs returns at once (that download carries on, its status
     * shown); a package already downloaded is never downloaded again. false = another caller has it
     */
    private fun fetch(a: Addon, key: String, p: Pkg): Boolean {
        val id = "${a.id}/$key"
        if (!synchronized(fetching) { fetching.add(id) }) return false
        try {
            if (state(a, key).optString("zip") == p.tag && zipOf(p).length() == p.bytes) return true
            fetchOne(a, key, p)
        } finally { synchronized(fetching) { fetching.remove(id) } }
        return true
    }
    /** a download of this package is running now */
    internal fun fetchingNow(a: Addon, key: String): Boolean = synchronized(fetching) { "${a.id}/$key" in fetching }

    private fun fetchOne(a: Addon, key: String, p: Pkg) {
        val zip = zipOf(p)
        val part = File(zip.path + ".part")
        try {
            zip.parentFile?.mkdirs()
            val have = if (part.isFile) part.length() else 0L
            val free = zip.parentFile?.let { freeSpace(it) } ?: Long.MAX_VALUE
            if (free < p.bytes - have + SPACE_MARGIN) {
                setLive(a, key, Status(Kind.NO_SPACE, "Needs ${size(((p.bytes - have + SPACE_MARGIN) / 1_000_000).toInt())} free on this device"))
                return
            }
            // a base add-on the player said Yes to downloads on any network, as QuestieDB does (the user, 2026-11-12: "like questie";
            // 38 MB); fetched AHEAD (not asked yet) only on Wi-Fi (review of 2026-11-12: no mobile data spent before the answer)
            // a test-only add-on in a test build (Forever Smart Graphics, 216 KB) as a base add-on: any network
            if (((!a.base && !testDefault(a)) || prefetch(a, key)) && !unmetered()) { setLive(a, key, Status(Kind.WAITING_WIFI, "Waiting for Wi-Fi to download ${size(p.mb)}")); return }
            setLive(a, key, Status(Kind.DOWNLOADING, "Downloading ${size(p.mb)}", (have * 100 / p.bytes).toInt(), have, p.bytes))
            download(a.repo, p, part) { got ->
                setLive(a, key, Status(Kind.DOWNLOADING, "Downloading: ${size((got / 1_000_000).toInt())} of ${size(p.mb)}",
                    (got * 100 / p.bytes).toInt(), got, p.bytes))
                fetchWanted(a, key)                          // switched off meanwhile: stop (the part is kept)
            } ?: return setLive(a, key, null)
            if (part.length() != p.bytes) throw IOException("the download is incomplete")
            if (DependencyAddons.sha256(part) != p.sha256) { part.delete(); synced(part).delete(); throw IOException("the download's checksum is wrong") }
            synced(part).delete()
            zip.delete()
            if (!part.renameTo(zip)) throw IOException("the download could not be kept")
            putState(a, key, state(a, key).put("zip", p.tag))
            setLive(a, key, null)
        } catch (t: Throwable) {
            setLive(a, key, Status(Kind.FAILED, "Download stopped: ${DependencyAddons.reasonOf(t)}. It carries on when you open Add-ons again."))
        }
    }

    /** the release asset by its pinned tag and name, resumed from [part]'s length; [onProgress] false = stop; null = stopped */
    private fun download(repo: String, p: Pkg, part: File, onProgress: (Long) -> Boolean): Unit? {
        val url = p.url ?: releaseUrl(repo, p)
        var have = resumeFrom(part, p.bytes)
        if (have == 0L) { part.delete(); synced(part).delete() }
        val c = DependencyAddons.connect(url, if (have > 0) have else null)
        return pull(c, p, part, have, onProgress)
    }

    /**
     * #556 ("the install restarts from zero after any close"): a kept part's whole length. The part is synced to the disk every
     * [SYNC_BYTES] and that length written beside it ([synced]); an unclean stop (a power loss, a reboot) can leave the bytes after the
     * last sync zero-filled, so a resume starts there, never at the file's own length. A part without that note (an older app) gives up
     * its last [SYNC_BYTES]. The pinned sha256 still checks the whole file at the end. Pure (the tests).
     */
    internal fun resumeFrom(part: File, total: Long): Long {
        val len = if (part.isFile) part.length() else 0L
        if (len <= 0L || len > total) return 0L
        val note = runCatching { synced(part).readText().trim().toLong() }.getOrNull()
        return (if (note != null) minOf(note, len) else len - SYNC_BYTES).coerceIn(0L, len)
    }
    internal fun synced(part: File) = File(part.path + ".synced")
    internal const val SYNC_BYTES = 32L * 1024 * 1024

    /** the release asset's address, by its pinned tag and name, its size as pinned */
    private fun releaseUrl(repo: String, p: Pkg): String {
        val rel = JSONObject(DependencyAddons.getText("${DependencyAddons.api}/repos/$repo/releases/tags/" +
            java.net.URLEncoder.encode(p.tag, "UTF-8")))
        val asset = (0 until (rel.optJSONArray("assets")?.length() ?: 0)).mapNotNull { rel.optJSONArray("assets")?.optJSONObject(it) }
            .firstOrNull { it.optString("name") == p.asset } ?: throw IOException("no ${p.asset} in ${p.tag}")
        if (asset.optLong("size") != p.bytes) throw IOException("${p.asset} is not the size it was pinned at")
        return asset.optString("browser_download_url")
    }

    private fun pull(c: HttpURLConnection, p: Pkg, part: File, have0: Long, onProgress: (Long) -> Boolean): Unit? {
        var have = have0
        val until = System.currentTimeMillis() + DEADLINE_MS
        try {
            if (have > 0 && c.responseCode != HttpURLConnection.HTTP_PARTIAL) have = 0L        // the host sent it whole: start again
            // #556: the part goes on from [have] exactly (a tail past the last synced length was cut by [resumeFrom])
            java.io.RandomAccessFile(part, "rw").use { o ->
                o.setLength(have); o.seek(have)
                c.inputStream.use { i ->
                    val buf = ByteArray(256 * 1024)
                    var got = have; var told = 0L; var sync = have
                    while (true) {
                        val n = i.read(buf); if (n < 0) break
                        o.write(buf, 0, n); got += n
                        if (got > p.bytes) throw IOException("${p.asset} is bigger than it should be")
                        if (System.currentTimeMillis() > until) throw IOException("the download took too long")
                        // on the disk every [SYNC_BYTES]: the length written down after the sync is whole whatever stops the app
                        if (got - sync >= SYNC_BYTES || got == p.bytes) { sync = got; o.fd.sync(); runCatching { synced(part).writeText(got.toString()) } }
                        if (got - told >= 8_000_000 || got == p.bytes) { told = got; if (!onProgress(got)) return null }
                    }
                }
            }
        } finally { c.disconnect() }
        return Unit
    }

    // ---------------------------------------------------------------- in and out, at a start with the game closed
    /**
     * The launcher's dependency step (the game closed): every wanted package downloaded goes in, a small one not downloaded yet is
     * fetched first (Polestar, as DependencyAddons did), every installed package no longer wanted goes out to the backup. One line.
     * [onStep] = the launcher's status text for each step (#117 #135, 2026-11-11: the whole step showed as "Preparing your game
     * art..."). One run at a time (a second Play while the first is still moving waits for it, then finds the package in).
     */
    fun applyAtStart(flavorRoot: File, fetchSmall: Boolean = true, by: String = "the start step", onStep: (String) -> Unit = {}): String {
        if (dir == null) { log("add-ons ($by): not started (no folder)"); return "" }
        // review of #117 #135 (2026-11-11): the launcher screen's own start step (no status line) can hold the lock for the whole
        // Spoken Quests unpack and move when Play comes right after the art: the waiting Play shows THAT run's step, never a bare
        // "Checking add-ons..." for minutes
        var shown: String? = null
        while (!applyLock.tryLock(200, java.util.concurrent.TimeUnit.MILLISECONDS)) {
            val now = currentStep
            if (now != null && now != shown) { shown = now; onStep(now) }
        }
        try {
            return applyLocked(flavorRoot, fetchSmall, by) { msg -> currentStep = msg; onStep(msg) }
        } finally { currentStep = null; applyLock.unlock() }
    }
    /** one add-on move at a time: the start step, and Settings > Add-ons > Import ([ImportedAddons]) */
    internal val applyLock = java.util.concurrent.locks.ReentrantLock()
    /** the running step's status text ("Installing add-ons: Spoken Quests..."), null between runs: a waiting caller shows it */
    @Volatile internal var currentStep: String? = null

    /** #139 (2026-11-11): the game just ended, its screen not gone yet: up to this long for the game-up state to settle */
    @Volatile internal var settleMs = 5_000L

    private fun applyLocked(flavorRoot: File, fetchSmall: Boolean, by: String, onStep: (String) -> Unit): String {
        val lines = ArrayList<String>()
        // the user's ruling 2026-11-18: the backups capped at the newest 2 per add-on (AddonBackups), before and after this step's moves
        fun capBackups() = runCatching { AddonBackups.cap(flavorRoot) }.onFailure { log("add-ons: backups: ${it.message}") }
        if (DependencyAddons.gameRunning()) {
            val until = System.currentTimeMillis() + settleMs
            while (DependencyAddons.gameRunning() && System.currentTimeMillis() < until) Thread.sleep(100)
        }
        sweepStaging(flavorRoot)
        capBackups()
        // the user, 2026-11-18 ("part of the DS forever startup should be maintaining/updating enabled addons"): an installed package whose
        // folder (or its .toc) was deleted from AddOns is not installed any more: downloaded again (or its kept zip) and moved in below
        repairMissing(flavorRoot)
        // a package this version no longer has (Spoken 3.6's renamed Zones / Books packs; PR 628): out to the backup, its record dropped
        for (a in ALL) for (key in orphans(a)) {
            val name = "${a.title} ${key.replaceFirstChar { it.uppercase() }}"
            try { moveOut(a, key, flavorRoot); dropState("${a.id}/$key"); lines.add("$name (retired) moved to the backup"); log("add-ons: removed retired $name (to the backup)") }
            catch (t: Throwable) { log("add-ons: retired $name not removed: ${t.javaClass.simpleName}: ${t.message}") }
        }
        // "Go back to the tested version" (2026-11-29): the pin back from the backup its Update left, else (no backup) by its download below
        for (a in ALL) for ((key, pin) in a.pkgs()) {
            if (!wanted(a, key) || !goingBack(a, key) || state(a, key).optJSONObject("prev")?.optString("tag") != pin.tag) continue
            val name = if (key == "core") a.title else "${a.title} ${key.replaceFirstChar { it.uppercase() }}"
            if (DependencyAddons.gameRunning()) { lines.add("$name goes back at the next start with the game closed"); continue }
            onStep("Installing add-ons: $name...")
            runCatching { restoreAtStart(a, key, pin, flavorRoot) }
                .onSuccess { lines.add("$name back to the tested version ${versionOf(pin.tag)}"); log("add-ons: $name back to the tested version ${versionOf(pin.tag)} (from the backup)") }
                .onFailure { t ->
                    // its backup gone or not whole: the pin's own download instead (the record's way back dropped)
                    putState(a, key, state(a, key).apply { remove("prev") })
                    log("add-ons: $name: the tested version's backup could not come back (${t.message}): it is downloaded instead")
                }
        }
        for (a in ALL) for ((key, p) in pkgsNow(a)) {
            val name = if (key == "core") a.title else "${a.title} ${key.replaceFirstChar { it.uppercase() }}"
            try {
                val want = wanted(a, key); val inst = !due(a, key)
                if (goesOut(a, key)) {
                    onStep("Removing add-ons: $name...")
                    moveOut(a, key, flavorRoot); lines.add("$name moved to the backup"); log("add-ons: removed $name (to the backup)"); continue
                }
                if (!want && !inst && prefetch(a, key)) {
                    // not asked yet (the launcher's Polestar prompt): fetched ahead by the BACKGROUND worker only (Wi-Fi), never in this
                    // step (review of 2026-11-12: a 38 MB download here held Play, which waits on this step's lock), moved in only on a Yes
                    if (state(a, key).optString("zip") != p.tag) resume()
                    lines.add(if (state(a, key).optString("zip") == p.tag) "$name ready (not in use)" else "$name downloading")
                    continue
                }
                if (!want && a.base && key == "core" && state(a, key).optString("zip").isNotEmpty()) {
                    // a No (the user, 2026-11-12: the prompt's No / the toggle off): the fetched-ahead package's room back
                    zipOf(p).delete(); File(zipOf(p).path + ".part").delete(); synced(File(zipOf(p).path + ".part")).delete(); putState(a, key, state(a, key).apply { remove("zip") })
                    log("add-ons: $name not wanted: its download freed")
                }
                if (!want || inst) continue
                val failed = failedWhy(a, key)
                if (failed != null) {
                    lines.add("$name not installed ($failed): Try again in Settings > Add-ons")
                    log("add-ons: $name not applied: it failed at an earlier start ($failed); not tried again until Settings > Add-ons' Try again or a new version")
                    continue
                }
                // a small one is fetched here, unless the worker is downloading it now (then it goes in when that is done: here at Play,
                // or the next start), never a second writer on the same file
                // a pressed Update never here (the worker's: the version in works meanwhile, Play is not held for it)
                val update = isTaken(a, key, p)
                if (state(a, key).optString("zip") != p.tag && p.bytes <= SMALL && fetchSmall && !fetchingNow(a, key) && !update) {
                    onStep("Downloading add-ons: $name..."); fetch(a, key, p)
                }
                if (state(a, key).optString("zip") != p.tag || zipOf(p).length() != p.bytes) {
                    resume(); lines.add(if (update) "$name ${versionOf(p.tag)} downloading" else "$name downloading")
                    log("add-ons: $name not applied: not downloaded yet (${if (zipOf(p).isFile) "${zipOf(p).length()} of ${p.bytes} bytes" else "nothing yet"})")
                    continue
                }
                if (DependencyAddons.gameRunning()) {
                    lines.add("$name goes in at the next start with the game closed"); log("add-ons: $name not applied: the game is running"); continue
                }
                // issue 648 ("keeps reinstalling at app launch": 1.0.44's new Spoken pins, the 1.5 GB Quests pack cut short by the app's
                // close, resumed each launch): an older version in says "Updating", a big pack "(one time, 1.5 GB)"
                val upd = state(a, key).optString("in").isNotEmpty()
                // #412: a big pack (Spoken Quests: 1.5 GB, ~7 min on a Thor) says how far its unpack is (a line only when it changes)
                var line = installLine(name, 0, upd, p.mb)
                onStep(line)
                moveIn(a, key, p, flavorRoot) { pct -> installLine(name, pct, upd, p.mb).let { if (it != line) { line = it; onStep(it) } } }
                val ver = versionOf(p.tag)
                lines.add("$name $ver installed")
                log("add-ons: applied $name $ver${if (update) " (the player's Update: not tested by DS Forever)" else ""}")
            } catch (t: Held) {
                // a pressed Update that failed the checks: HELD, the version in stays, the press undone, its download's room back; the
                // notice for it goes (a newer release, or a DS Forever with other checks, may be pressed again)
                hold(a, key, p, t.why)
                zipOf(p).delete()
                synchronized(this) { stateJ.remove("${a.id}/$key/take") }
                putState(a, key, state(a, key).apply { remove("zip") })
                lines.add("$name ${versionOf(p.tag)} held (${t.why})")
                log("add-ons: $name ${versionOf(p.tag)} held, not compatible yet: ${t.why}; ${state(a, key).optString("in").ifEmpty { "nothing" }} kept")
                changed()
            } catch (t: Throwable) {
                val why = DependencyAddons.reasonOf(t)
                lines.add("$name skipped ($why)")
                log("add-ons: $name not applied: ${t.javaClass.simpleName}: ${t.message}")
                // a move that failed: not again on every Play (#135); a "later" (the game started, no room) is tried at the next start
                if (t !is Later && wanted(a, key) && due(a, key)) putState(a, key, state(a, key).put("failed", sig(p)).put("why", why))
            }
        }
        // Settings > Add-ons > Import's replacements made while the game ran (the user's pick, 2026-11-16: "New now, replace next
        // start"): this same safe point, the game closed, under this same lock
        runCatching { ImportedAddons.applyQueued(flavorRoot, onStep) }
            .onSuccess { it?.let { l -> lines.add(l) } }
            .onFailure { lines.add("imported add-ons skipped (${DependencyAddons.reasonOf(it)})"); log("add-ons: imported: ${it.message}") }
        capBackups()
        log("add-ons ($by): " + lines.joinToString("; ").ifEmpty { "nothing to do" })
        changed()
        return lines.joinToString("; ")
    }

    /**
     * Each package recorded as in whose folders are not all in AddOns with a .toc (deleted by hand, a cleaner, a game repair) and still
     * wanted: its record goes (nothing in AddOns is touched), so this start downloads it again (a small one here, a big one in the background)
     * and moves it in. One log line per package; the player's own folders are never looked at.
     */
    internal fun repairMissing(flavorRoot: File) {
        val addons = File(flavorRoot, "Interface/AddOns")
        for (a in ALL) for ((key, _) in a.pkgs()) {
            if (!present(a, key) || !wanted(a, key)) continue
            val fs = folders(a, key)
            val gone = fs.filter { DependencyAddons.installedVersion(File(addons, it)) == null }
            if (fs.isEmpty() || gone.isEmpty()) continue
            putState(a, key, JSONObject())
            log("add-ons: ${a.id}-$key: ${gone.joinToString()} missing from AddOns: installed again")
        }
    }

    /** not a failure of the package: it goes in at the next start (the game started meanwhile, not enough room) */
    private class Later(msg: String) : IOException(msg)
    /** a pressed Update that failed [verify]: held, never a failure (the version in stays) */
    private class Held(val why: String) : IOException(why)

    /** the staged copy's mark: written once the unpack is complete, the package's [sig] */
    private const val STAGED = ".dsf-staged"
    /**
     * #556: the mark of an unpack under way, the package's [sig], written before the first file and deleted when [STAGED] is written. A
     * staging copy with it and without [STAGED] is an unpack cut short: the next start goes on with it ([DependencyAddons.unpackResume]
     * keeps each file already there at its size and CRC-32), never from 0.
     */
    internal const val UNPACKING = ".dsf-unpacking"
    internal fun unpackCutShort(staging: File, p: Pkg): Boolean =
        staging.isDirectory && !File(staging, STAGED).exists() && runCatching { File(staging, UNPACKING).readText() }.getOrNull() == sig(p)
    private fun stagingOf(flavorRoot: File, a: Addon, key: String) = File(flavorRoot, "Interface/${DependencyAddons.STAGING}/${a.id}-$key")

    /**
     * #139 (2026-11-11, "addons not moving from staging"): our own staging leftovers go, every start: any of our packages' staging
     * folder that is not a complete copy of a package still wanted, not in and not failed. Only our own names ("<addon>-<key>").
     */
    private fun sweepStaging(flavorRoot: File) {
        for (a in ALL) for ((key, p) in pkgsNow(a)) {
            val st = stagingOf(flavorRoot, a, key)
            if (!st.exists()) continue
            // #556: an unpack cut short (the app closed or killed part-way) is kept too: the next start goes on where it stopped
            val keep = wanted(a, key) && due(a, key) && failedWhy(a, key) == null &&
                (runCatching { File(st, STAGED).readText() }.getOrNull() == sig(p) || unpackCutShort(st, p))
            if (!keep) { st.deleteRecursively(); log("add-ons: cleared the leftover staging copy of ${a.id}-$key") }
        }
        File(flavorRoot, "Interface/${DependencyAddons.STAGING}").delete()            // only when empty
    }

    /** one WCSETUP line (the off-device tests have no android.util.Log: ignored there) */
    private fun log(line: String) { runCatching { android.util.Log.i("WCSETUP", line) } }

    /**
     * #412: the install step's line while a package unpacks ("Installing add-ons: Spoken Quests 42%..."); 0 and 100 say no number.
     * Issue 648: [update] (an older version is in) says "Updating add-ons"; a package of [BIG_MB] or more says it is one time, with its
     * size ("Updating add-ons (one time, 1.5 GB): Spoken Quests 42%...")
     */
    internal fun installLine(name: String, pct: Int, update: Boolean = false, mb: Int = 0): String {
        val verb = (if (update) "Updating add-ons" else "Installing add-ons") + (if (mb >= bigMb) " (one time, ${size(mb)})" else "")
        return if (pct in 1..99) "$verb: $name $pct%..." else "$verb: $name..."
    }
    /** issue 648: a package this big (MB) unpacks for minutes: its line says "one time" and its size, and the CPU is kept on ([awake]) */
    const val BIG_MB = 100
    /** [BIG_MB], the off-device tests' own (their packages are kilobytes) */
    @Volatile internal var bigMb = BIG_MB

    /**
     * #556: the start screen's add-ons line for a step of the BACKGROUND start step (it showed "QuestieDB: checking for the latest"
     * through the whole 7-min unpack, so players closed the app and it began again): a package going in says so with its percent and
     * to keep the app open; null = a step the line does not show
     */
    fun backgroundLine(step: String): String? = if (SetupFlow.addonsMoving(step)) "$step Keep DS Forever open" else null

    /** #556: the Settings > Add-ons row while its package unpacks */
    internal fun installRowLine(pct: Int): String = if (pct in 1..99) "Installing: $pct%. Keep DS Forever open" else "Installing. Keep DS Forever open"

    /** #556 (the tests): each file the unpack wrote, null = not told */
    @Volatile internal var unpackWrote: ((String) -> Unit)? = null

    private fun moveIn(a: Addon, key: String, p: Pkg, flavorRoot: File, progress: ((Int) -> Unit)? = null) {
        val iface = File(flavorRoot, "Interface")
        val addons = File(iface, "AddOns").apply { mkdirs() }
        val staging = stagingOf(flavorRoot, a, key)
        val mark = File(staging, STAGED)
        // #135 (2026-11-11): a complete staged copy of this very package (the game started last time, after the unpack) is used as it
        // is: a 1.54 GB pack is never unpacked twice for the same content
        // (review, 2026-11-11) and still whole: every folder the package brings is there with its .toc
        val staged = runCatching { mark.readText() }.getOrNull() == sig(p) &&
            p.folders.all { DependencyAddons.installedVersion(File(staging, it)) != null }
        // #556: an unpack the app's close cut short goes on where it stopped (what it already wrote needs no room again)
        val resume = !staged && unpackCutShort(staging, p)
        val have = if (resume) runCatching { staging.walkBottomUp().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L) else 0L
        val need = (p.bytes - have).coerceAtLeast(0L) + SPACE_MARGIN
        if (!staged && freeSpace(flavorRoot) < need) {
            synchronized(live) { noRoom["${a.id}/$key"] = flavorRoot to need }          // its row says so ([lackingRoom])
            throw Later("needs ${size((need / 1_000_000).toInt())} free for the game")
        }
        synchronized(live) { noRoom.remove("${a.id}/$key") }
        var keep = false
        // issue 648: the CPU stays on while a big package unpacks (the screen may go off meanwhile); never past [AWAKE_MS]
        val held = !staged && p.mb >= bigMb && awakeOn("${a.id}-$key unpacks, ${size(p.mb)}")
        try {
            if (!staged) {
                if (resume) log("add-ons: ${a.id}-$key: an unpack cut short goes on where it stopped (${have / 1_000_000} MB already there)")
                else {
                    if (staging.exists()) staging.deleteRecursively()             // our own leftover only
                    staging.mkdirs()
                    io.write(File(staging, UNPACKING), sig(p).toByteArray())
                }
                // the Settings row says how far it is (it read "Downloaded: goes in when the game next starts" through the whole unpack)
                setLive(a, key, Status(Kind.DOWNLOADING, installRowLine(0), 0))
                val pct0 = intArrayOf(-1)
                val syncedN = intArrayOf(0)
                val written = DependencyAddons.unpackResume(zipOf(p), staging, "", maxFiles = 40_000, maxBytes = unpackMax(p),
                    progress = { pct ->
                        progress?.invoke(pct)
                        if (pct != pct0[0]) { pct0[0] = pct; setLive(a, key, Status(Kind.DOWNLOADING, installRowLine(pct), pct)) }
                    }, wrote = unpackWrote, fsync = true, synced = { n -> syncedN[0]++; unpackSynced?.invoke(n) })
                if (resume) log("add-ons: ${a.id}-$key: the unpack went on: $written files written now")
                keepNotices(staging)
                log("add-ons: ${a.id}-$key: unpacked, ${syncedN[0]} files synced to the disk")
                io.write(mark, sig(p).toByteArray())                       // synced, after every file is
                File(staging, UNPACKING).delete()                          // after the mark: never a moment with neither
            } else log("add-ons: ${a.id}-$key: the staged copy is complete, not unpacked again")
            val folders = staging.listFiles()?.filter { d -> d.isDirectory && DependencyAddons.installedVersion(d) != null } ?: emptyList()
            require(folders.isNotEmpty()) { "the package has no add-on in it" }
            // PR 628 by divinesitcom: only its own folders, made for WoW Forever, with every name DS Forever calls in it
            verify(a, key, p, staging)?.let { why -> if (isTaken(a, key, p)) throw Held(why) else throw IOException(why) }
            if (DependencyAddons.gameRunning()) { keep = true; throw Later("the game started: at the next start") }
            // (review, 2026-11-11) the mark goes BEFORE the first folder leaves staging: a move cut short (a low-memory kill, #99 #93)
            // leaves an unmarked copy that the next start clears and unpacks again, never a part of it taken as the whole package
            if (mark.exists() && !mark.delete()) throw IOException("the staged copy's mark could not be cleared")
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
            val done = ArrayList<Pair<File, File?>>()                       // each folder in so far, with its old copy's backup
            try {
                for (d in folders) {
                    val target = File(addons, d.name)
                    val old = if (target.exists()) backup(iface, target, stamp) else null
                    done.add(target to old)
                    moveDir(d, target, "the new ${d.name} could not be moved in")
                }
                // the folders' entries on the disk (best effort: a storage may refuse a folder sync), then EVERY FILE READ BACK from
                // AddOns against the zip (its size and CRC-32; PR 628's check read only a .toc, which passes a cut file): one that is not
                // whole, and the old copies come back (ROLLED BACK)
                io.syncDir(addons)
                for ((t, _) in done) io.syncDir(t)
                notWhole(zipOf(p), addons, done.map { it.first.name }.toSet())?.let { throw IOException(it) }
            } catch (t: Throwable) { putBack(done); throw t }
            // the old version's folders this one no longer brings (its record's, and [Pkg.former] for an install with no record: Spoken
            // 3.6 dropped SpokenPlayer, Polestar 0.3 its language packs; PR 628): to the backup as well, or the game would load them
            // beside the new; never anything else. After the new one is in: a failure here costs nothing of it
            val was = state(a, key)
            // a pressed Update replacing the tested pin: where each pin folder went in the backup (the way back: [restoreAtStart])
            val update = isTaken(a, key, p)
            val dirs = JSONObject()
            if (update && was.optString("in") == pinOf(a, key)?.tag) for ((t, old) in done) if (old != null) dirs.put(t.name, old.name)
            val oldFolders = was.optJSONArray("folders")?.let { j -> (0 until j.length()).map { j.optString(it) } } ?: emptyList()
            for (n in (oldFolders + p.former).distinct()) {
                if (n.isEmpty() || folders.any { it.name.equals(n, true) } || p.kept.any { it.equals(n, true) }) continue
                val f = File(addons, n)
                if (f.exists()) runCatching { backup(iface, f, stamp) }.onSuccess { b -> if (update) dirs.put(n, b.name); log("add-ons: ${a.id}-$key: $n (an older version's) moved to the backup") }
                    .onFailure { log("add-ons: ${a.id}-$key: $n (an older version's) not moved to the backup: ${it.message}") }
            }
            val rec = JSONObject().put("in", p.tag).put("folders", JSONArray(folders.map { it.name }))
            if (update) {
                rec.put("taken", p.tag)
                // the way back to the pin: this move's backups when the pin was in, else (an Update over an Update) the one kept before
                val prev = if (was.optString("in") == pinOf(a, key)?.tag) JSONObject().put("tag", was.optString("in"))
                    .put("folders", was.optJSONArray("folders") ?: JSONArray()).put("dirs", dirs) else was.optJSONObject("prev")
                prev?.let { rec.put("prev", it) }
            }
            putState(a, key, rec)
            zipOf(p).delete()                                              // in: the download's room back
        } finally {
            // #139: never a staging copy left behind by a failure (only the complete copy the game's start interrupted is kept)
            if (!keep) staging.deleteRecursively()
            File(iface, DependencyAddons.STAGING).delete()                // only when empty
            setLive(a, key, null)
            if (held) awakeOff("${a.id}-$key")
        }
    }

    /**
     * ISSUE 648: A BIG PACKAGE'S UNPACK KEEPS THE CPU ON (Spoken Quests: 1.5 GB, ~7 min on a Thor; the player's screen went off or the
     * app went to the background part-way, and each launch went on from where it stopped). A PARTIAL wake lock (the CPU only), held
     * only while a package of [BIG_MB] or more unpacks, with a time limit; WAKE_LOCK is already declared (the indoor maps' and the
     * stream's): no new permission. Not reference counted: one release always lets it go. Null = none (the off-device tests set theirs)
     */
    interface Awake { fun on(timeoutMs: Long); fun off() }
    @Volatile internal var awake: Awake? = null
    /** the wake lock's limit: well past the Quests pack's ~7 min, never for good */
    const val AWAKE_MS = 20 * 60_000L
    private fun awakeOn(why: String): Boolean {
        val w = awake ?: return false
        return runCatching { w.on(AWAKE_MS) }.onSuccess { log("add-ons: keep-alive on ($why)") }
            .onFailure { log("add-ons: keep-alive refused ($why): ${it.javaClass.simpleName}: ${it.message}") }.isSuccess
    }
    private fun awakeOff(why: String) { runCatching { awake?.off() }; log("add-ons: keep-alive off ($why)") }
    private fun wakeLockOf(c: Context): Awake? = runCatching {
        val pm = c.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager ?: return null
        val wl = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "DSForever:addon-unpack").apply { setReferenceCounted(false) }
        object : Awake {
            override fun on(timeoutMs: Long) = wl.acquire(timeoutMs)
            override fun off() { if (wl.isHeld) wl.release() }
        }
    }.getOrNull()

    /**
     * ISSUE 648 ("keeps reinstalling at app launch"; the report could not tell a one-time job cut short from a loop): the problem
     * report's line per third-party package wanted or in: the version in, the pin, wanted / due, its download (kept zip, the part's
     * share), its staging copy in [flavorRoot] (complete, cut short with what it wrote, none), a failure's reason and the row's word.
     * The same package due at every report, its staging "none" and its download done, is a loop
     */
    fun reportLines(flavorRoot: File?): List<String> {
        if (dir == null) return listOf("Third-party add-ons: not started")
        val out = ArrayList<String>()
        for (a in ALL) for ((key, p) in pkgsNow(a)) {
            val want = wanted(a, key)
            val st = state(a, key)
            val inTag = st.optString("in")
            if (!want && inTag.isEmpty()) continue
            val due = due(a, key)
            val zip = zipOf(p); val part = File(zip.path + ".part")
            val dl = when {
                !due -> "done"
                st.optString("zip") == p.tag && zip.length() == p.bytes -> "downloaded"
                part.isFile -> "downloading ${(part.length() * 100 / p.bytes.coerceAtLeast(1L)).coerceIn(0L, 100L)}%"
                else -> "not yet"
            }
            val staging = flavorRoot?.let { stagingOf(it, a, key) }
            val staged = when {
                staging == null -> "(no game folder)"
                !staging.isDirectory -> "none"
                runCatching { File(staging, STAGED).readText() }.getOrNull() == sig(p) -> "complete"
                unpackCutShort(staging, p) -> "cut short (${runCatching { staging.walkBottomUp().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L) / 1_000_000} MB written)"
                else -> "another copy"
            }
            out += "Third-party ${nameOf(a, key)}: in ${inTag.ifEmpty { "none" }}, pin ${p.tag} (${size(p.mb)}), " +
                "${if (want) "wanted" else "not wanted"}, ${if (due) "due" else "current"}; download $dl; staging $staged; " +
                "failed ${failedWhy(a, key) ?: "no"}; row: ${status(a, key).line.ifEmpty { "-" }}"
        }
        return out.ifEmpty { listOf("Third-party add-ons: none wanted or in") }
    }

    /**
     * THE WAY BACK FROM ITS BACKUP ("Go back to the tested version", at a start with the game closed): the untested copy's folders to
     * the backup, the pinned version's folders (where the Update's move put them: the record's "prev") back into AddOns, each checked
     * for its .toc; AddOns synced; the record written last. Any failure puts everything back as it was and throws (the caller then
     * takes the pin's download instead).
     */
    private fun restoreAtStart(a: Addon, key: String, pin: Pkg, flavorRoot: File) {
        val iface = File(flavorRoot, "Interface")
        val addons = File(iface, "AddOns")
        val home = File(iface, DependencyAddons.BACKUP)
        val st = state(a, key)
        val prev = st.optJSONObject("prev") ?: throw IOException("no way back recorded")
        val dirs = prev.optJSONObject("dirs") ?: JSONObject()
        val back = dirs.keys().asSequence().toList()
        if (back.isEmpty()) throw IOException("no backup recorded")
        for (n in back) {
            val b = File(home, dirs.optString(n))
            if (b.canonicalFile.parentFile != home.canonicalFile || DependencyAddons.installedVersion(b) == null) throw IOException("the backup of $n is gone")
        }
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        val out = ArrayList<Pair<File, File>>()                           // (AddOns folder, where the untested copy went)
        val inn = ArrayList<Pair<File, File>>()                           // (AddOns folder, the backup it came from)
        try {
            for (n in folders(a, key)) File(addons, n).takeIf { it.exists() }?.let { f -> out.add(f to backup(iface, f, stamp)) }
            for (n in back) {
                val target = File(addons, n)
                target.takeIf { it.exists() }?.let { f -> out.add(f to backup(iface, f, stamp)) }
                val from = File(home, dirs.optString(n))
                moveDir(from, target, "the tested $n could not come back")
                inn.add(target to from)
                if (DependencyAddons.installedVersion(target) == null) throw IOException("the tested $n is not whole")
            }
            io.syncDir(addons)
        } catch (t: Throwable) {
            for ((target, from) in inn.asReversed()) runCatching { moveDir(target, from, "the tested ${target.name} could not go back to the backup") }
            for ((target, b) in out.asReversed()) runCatching { if (!target.exists()) moveDir(b, target, "the untested ${target.name} could not come back") }
            throw t
        }
        putState(a, key, JSONObject().put("in", pin.tag).put("folders", prev.optJSONArray("folders") ?: JSONArray(back)))
    }

    /** the zip's own licence and notice files (LICENSE, COPYING, THIRD_PARTY*, NOTICE*, CREDITS*) */
    internal fun isNotice(name: String): Boolean =
        Regex("""(?i)^(LICEN[CS]E|COPYING|THIRD[_-]?PARTY|NOTICES?|CREDITS)([._-].*)?$""").matches(name)

    /**
     * LICENCE FILES KEPT (the user, 2026-11-12, Polestar in the base install; GPL-3.0): only folders go into AddOns, so the zip's
     * top-level LICENSE / THIRD_PARTY.md (and the like) are copied into every add-on folder of the package that has no file of that name
     * (a folder's own LICENSE stays as it is). Nothing else at the top level is taken.
     */
    internal fun keepNotices(staging: File) {
        val notices = staging.listFiles()?.filter { it.isFile && isNotice(it.name) } ?: return
        if (notices.isEmpty()) return
        for (d in staging.listFiles()?.filter { it.isDirectory && DependencyAddons.installedVersion(it) != null } ?: emptyList())
            for (n in notices) File(d, n.name).let { t -> if (!t.exists()) runCatching { n.copyTo(t) } }
    }

    private fun moveOut(a: Addon, key: String, flavorRoot: File) {
        if (DependencyAddons.gameRunning()) throw Later("the game is running: at the next start")
        val iface = File(flavorRoot, "Interface")
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        val st = state(a, key).optJSONArray("folders") ?: JSONArray()
        for (i in 0 until st.length()) {
            val f = File(iface, "AddOns/${st.optString(i)}")
            if (f.exists()) backup(iface, f, stamp)
        }
        putState(a, key, JSONObject())
        // a module goes out with its core
        if (key == "core") for (m in a.modules) if (present(a, m.id)) moveOut(a, m.id, flavorRoot)
    }

    /**
     * (review of #135 #83, 2026-11-11) a move in that failed part way: every folder this run put in goes and its old copy comes back
     * from the backup, so AddOns ends as it was (the old copy whole, or nothing where there was nothing), never half new. The new
     * copy is still in its download (kept on a failure).
     */
    internal fun putBack(done: List<Pair<File, File?>>) {
        for ((target, old) in done.asReversed()) {
            deleteTree(target)
            if (old != null) runCatching { moveDir(old, target, "the old ${target.name} could not be put back") }
                .onFailure { log("add-ons: ${target.name}: ${it.message}: the old copy stays in the backup (${old.name})") }
        }
        if (done.isNotEmpty()) log("add-ons: the move in failed: ${done.joinToString { it.first.name }} put back as before")
    }

    internal fun backup(iface: File, target: File, stamp: String): File {
        // (review of the import, 2026-11-16) the .toc's Version is the add-on author's text (an imported zip's): only a plain word
        // goes in the name, so "x/../../AddOns/WowCompanion/z" can never send the old copy anywhere but straight into the backup
        val base = "${target.name}-${backupWord(DependencyAddons.installedVersion(target))}-$stamp"
        val home = File(iface, DependencyAddons.BACKUP)
        var b = File(home, base)
        var n = 2
        while (b.exists()) b = File(home, "$base~${n++}")                  // #135: never into an older backup of the same second
        if (b.canonicalFile.parentFile != home.canonicalFile) throw IOException("the old ${target.name} could not be moved to the backup")
        home.mkdirs()
        moveDir(target, b, "the old ${target.name} could not be moved to the backup")
        return b
    }

    /** a version as a backup-name word: letters, digits, '.', '_', '-' only, no "..", at most 40; "unknown" when nothing is left */
    internal fun backupWord(v: String?): String {
        val w = (v ?: "").map { if (it.isLetterOrDigit() && it.code < 128 || it == '.' || it == '_' || it == '-') it else '_' }
            .joinToString("").replace(Regex("""\.{2,}"""), "_").trim('.').take(40)
        return w.ifEmpty { "unknown" }
    }

    /** [f] and everything under it gone; a link is removed itself, never followed (Kotlin's deleteRecursively follows them) */
    internal fun deleteTree(f: File): Boolean {
        val p = f.toPath()
        if (java.nio.file.Files.isSymbolicLink(p)) return f.delete()
        if (f.isDirectory) f.listFiles()?.forEach { deleteTree(it) }
        return f.delete() || !f.exists()
    }

    /**
     * ONE FOLDER MOVED (#135 #83 #139, 2026-11-11). The reports: "the new SpokenQuestsAudioAlliance could not be moved in" (#83), then
     * "the old SpokenQuestsAudioAlliance could not be moved to the backup" (#135), on every Play, while Spoken Zones and Books (one
     * folder each) moved in fine in the same step. The game folder is /storage/emulated/0/WoW Forever, behind Android's FUSE (the media
     * provider), which renames a folder as one update of every file under it in its database and can refuse it as a whole; File.renameTo
     * only says false (no reason was ever logged). So: the folder's own rename first ([renameDir], its reason now logged), else FILE BY
     * FILE (each file's own rename, else a copy checked for its length and the original then deleted), folders made as needed. Both ends
     * are on the same volume: no room is needed beyond one file's copy.
     */
    internal fun moveDir(src: File, dst: File, what: String) {
        val why = (if (dst.exists()) "${dst.name} is already there" else renameDir(src, dst)) ?: return
        log("add-ons: ${src.name}: the folder's rename was refused ($why): moving it file by file")
        try { moveByFiles(src, dst) } catch (t: IOException) { throw IOException("$what (${t.message})", t) }
    }

    /** a folder's own rename: null = done, else the reason (the off-device test makes it fail) */
    @Volatile internal var renameDir: (File, File) -> String? = { s, d ->
        runCatching { java.nio.file.Files.move(s.toPath(), d.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE); null }
            .getOrElse { it.message ?: it.javaClass.simpleName }
    }

    /**
     * File by file, AS ONE STEP (review of #135, 2026-11-11): a failure part way moves every file already moved back where it was
     * and takes away the folders it made, so the folder is whole at [src] again (as a refused rename left it), never split in two.
     */
    private fun moveByFiles(src: File, dst: File) {
        val moved = ArrayList<Pair<File, File>>()                         // (from, to), in order
        val made = ArrayList<File>()                                      // the folders made at dst, parents first
        try { moveFiles(src, dst, moved, made) } catch (t: IOException) {
            val left = undoFiles(moved, made)
            throw IOException(if (left == 0) "${t.message}; put back as it was" else "${t.message}; $left file(s) could not be put back", t)
        }
    }

    private fun moveFiles(src: File, dst: File, moved: MutableList<Pair<File, File>>, made: MutableList<File>) {
        if (!dst.isDirectory) { if (!dst.mkdirs()) throw IOException("${dst.name} could not be made"); made.add(dst) }
        for (c in src.listFiles() ?: throw IOException("${src.name} could not be read")) {
            val t = File(dst, c.name)
            if (c.isDirectory) { moveFiles(c, t, moved, made); continue }
            if (t.exists()) throw IOException("${c.name} is already in ${dst.name}")
            if (fileRename(c, t)) { moved.add(c to t); continue }
            try { copyFileSynced(c, t) } catch (e: Exception) { t.delete(); throw IOException("${c.name} could not be copied (${e.message})", e) }
            if (t.length() != c.length()) { t.delete(); throw IOException("${c.name} could not be copied") }
            if (!c.delete()) { t.delete(); throw IOException("${c.name} could not be removed after its copy") }
            moved.add(c to t)
        }
        if (!src.delete()) throw IOException("${src.name} could not be removed once empty")
    }

    /** the moved files back, last first (each one's rename, else a checked copy); the folders made go once empty. Returns the files left */
    private fun undoFiles(moved: List<Pair<File, File>>, made: List<File>): Int {
        var left = 0
        for ((from, to) in moved.asReversed()) {
            from.parentFile?.mkdirs()
            val back = !from.exists() && (to.renameTo(from) || runCatching {
                to.copyTo(from); if (from.length() == to.length()) to.delete() else { from.delete(); false }
            }.getOrDefault(false))
            if (!back) left++
        }
        for (d in made.asReversed()) d.delete()                           // only when empty
        if (left > 0) log("add-ons: $left file(s) could not be put back")
        return left
    }

    /** the storage the state file and the staged mark are written through (fix/addon-install-harden's; the tests' fake cuts a write) */
    @Volatile internal var io: LauncherSetup.Io = LauncherSetup.RealIo
    /** the tests: each unpacked file synced (its path in the package), each file-by-file copy synced (its name) */
    @Volatile internal var unpackSynced: ((String) -> Unit)? = null
    @Volatile internal var copySynced: ((String) -> Unit)? = null

    /** a file copied for the file-by-file move: flushed and fsynced before its original goes (a storage refusing the sync keeps it) */
    private fun copyFileSynced(c: File, t: File) {
        c.inputStream().use { i -> java.io.FileOutputStream(t).use { o -> i.copyTo(o, 256 * 1024); o.flush(); runCatching { o.fd.sync() } } }
        copySynced?.invoke(c.name)
    }

    /**
     * THE READ-BACK AFTER THE MOVE: every file of the zip under the moved [names] read from [addons] (a fresh read after the syncs) and
     * checked for its size and CRC-32. null = whole, else why not ("the new X is not whole in AddOns (x.lua is cut)")
     */
    internal fun notWhole(zip: File, addons: File, names: Set<String>): String? {
        val buf = ByteArray(256 * 1024)
        java.util.zip.ZipFile(zip).use { z ->
            for (e in z.entries()) {
                if (e.isDirectory) continue
                val n = e.name.replace('\\', '/')
                val top = n.substringBefore('/')
                if (!n.contains('/') || top !in names) continue
                val f = File(addons, n)
                val why = when {
                    !f.isFile -> "${n.substringAfter('/')} is missing"
                    e.size >= 0 && f.length() != e.size -> "${n.substringAfter('/')} is cut"
                    e.crc >= 0 && DependencyAddons.crc32(f, buf) != e.crc -> "${n.substringAfter('/')} did not read back as written"
                    else -> null
                }
                if (why != null) return "the new $top is not whole in AddOns ($why)"
            }
        }
        return null
    }

    /** one file's own rename (the off-device test makes the Nth fail) */
    @Volatile internal var fileRename: (File, File) -> Boolean = { s, d -> s.renameTo(d) }
}

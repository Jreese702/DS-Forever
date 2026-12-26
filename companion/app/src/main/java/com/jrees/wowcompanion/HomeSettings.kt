package com.jrees.wowcompanion

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import org.json.JSONObject

/**
 * HOME'S ONE SETTING (home session): how the controller bars stand on Home out of combat.
 * User, 2026-09-29 15:15: "I want a toggle for the daimond button layout"; 15:27: the switch lives in Settings
 * ("In Settings"), and Home starts with the diamonds ("The diamonds"). Kept in Home's own prefs.
 */
object HomeSettings {
    private var prefs: SharedPreferences? = null
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    fun init(c: Context) {
        if (prefs == null) prefs = c.applicationContext.getSharedPreferences("home", Context.MODE_PRIVATE)
        layoutStore()
    }

    /** the off-device tests: these prefs (null = none, as before any init) */
    internal fun startForTest(p: SharedPreferences?) { prefs = p; HomeLayoutStore.startForTest(p); layoutStore() }

    /** MOVABLE HOME (SPEC section 9): the layout record shares this file; its changes are every Home listener's */
    private var storeHeard = false
    private fun layoutStore() {
        if (HomeLayoutStore.prefs == null || HomeLayoutStore.prefs !== prefs) HomeLayoutStore.prefs = prefs
        if (!storeHeard) { storeHeard = true; HomeLayoutStore.onChange { for (l in listeners.toList()) l() } }
    }
    /** the active layout record (the current character's; SPEC section 9) */
    val layout: HomeLayout get() = HomeLayoutStore.active()

    /**
     * MOVABLE HOME: edit mode's write (1518: each settled change as it is made, and Discard's way back). The record becomes the active
     * one (the store's per-character rules), the old keys written as their facade setters write them (one release's downgrade reads
     * them; castBarChosen keeps its meaning: the bar's key is written only when the bar changed or was chosen before)
     */
    fun saveLayout(l: HomeLayout) {
        val p = prefs ?: return
        val e = p.edit().putString(KEY, l.rest.name).putBoolean(KEY_COMBAT_GROW, l.fight == HomeLayout.FightBand.GROW)
        if (l.card != HomeLayout.CardDock.OFF) e.putBoolean("questOverMap", l.card == HomeLayout.CardDock.ON_MAP)
        if (l.cast != layout.cast || p.contains(KEY_CAST_SIDE)) e.putString(KEY_CAST_SIDE, l.castSide.name).remove(KEY_CAST_STRIP)
        e.apply()
        if (!HomeLayoutStore.set(l)) for (x in listeners.toList()) x()
    }

    /** 1518, Settings' "Reset Home to Classic": THIS character's Home back to Classic ([HomeLayout.classic]: the bar's column and Same
     *  size kept, as Classic always kept them; the room bar's order and the XP track back too), through the store's own rules; the
     *  card's fold and the behaviour settings are left as they are. Only under a WHOLE key: while pending the active record is the
     *  pending view, not the character's own, and the held change would lay nothing on the real record once the key arrives */
    fun resetHomeToClassic() { if (HomeLayoutStore.who != null) saveLayout(layout.classic()) }

    /** the band at rest: a FACADE on the active layout record since movable Home (the old key still written for one release) */
    var rest: HomeRest
        get() = layout.rest
        set(v) {
            if (v == rest) return
            prefs?.edit()?.putString(KEY, v.name)?.apply()
            HomeLayoutStore.update { it.copy(rest = v) }
        }

    /** the radial's way (the user, 2026-10-06: "make the Other radial type ... an option ... under the DS wow toolbar"): true = TAP
     *  (THE DEFAULT since the user's b64 test: "I think this setting should be the default"; tap Up, the wheel stays, aim, A uses, B
     *  closes; the B and A glyphs show), false = HOLD (hold Up, aim, let the stick go; no glyphs) */
    /** the focused quest's card over the small map, MINIMIZED to its title line (the user, b124: "instead of the focused quest going
     *  to the quests tab, I wan it to "Minimize" the focused quest down to see more of the minimap. tapping it again should restore
     *  its full size"); kept across restarts. THREE SIZES since r1556 (the user, 2026-12-02: "I HATE that I cant minimioze the quests
     *  like I used to, give me a 3rd option to make it be able to only show the quest name"; the pick "Tap cycles all 3"): full ->
     *  the name and its one line (ps7's minimized) -> the name only -> full. The old boolean "questMin" still reads (true = the one
     *  line size) and is still written (folded or not) so an older build reads a fold it understands. ONE S / M / L SETTING (2026-12-03):
     *  nothing writes it any more (the card's tap and Edit Home write HomeLayout.cardSize); a page that never chose a size reads it
     *  (QuestCardSize.homeSize: folded = S, full = M) */
    var questSize: QuestCardSize
        get() = QuestCardSize.stored(prefs?.getString(KEY_QUEST_SIZE, null), prefs?.getBoolean(KEY_QUEST_MIN, false) ?: false)
        set(v) {
            if (v == questSize) return
            prefs?.edit()?.putString(KEY_QUEST_SIZE, v.name)?.putBoolean(KEY_QUEST_MIN, v != QuestCardSize.FULL)?.apply()
            for (l in listeners) l()
        }
    const val KEY_QUEST_SIZE = "questSize"
    /** the old fold (b124 - 1555): read once a "questSize" is missing; written alongside for an older build */
    const val KEY_QUEST_MIN = "questMin"

    /**
     * WHERE HOME'S FOCUSED QUEST STANDS (the user 2026-10-09: "I want to have a home screen option to have the focused quest above the
     * minimap or the Chat module"): true = over the minimap (b121, the default: today's), false = at the top of the chat column, the
     * minimap its full height. The card's rules are the same both ways (no focus = no card; a tap minimizes it)
     */
    var questOverMap: Boolean
        get() = layout.card != HomeLayout.CardDock.ABOVE_CHAT        // movable Home: a facade on the record's card dock
        set(v) {
            if (v == questOverMap && layout.card != HomeLayout.CardDock.OFF) return
            prefs?.edit()?.putBoolean("questOverMap", v)?.apply()
            HomeLayoutStore.update { it.copy(card = if (v) HomeLayout.CardDock.ON_MAP else HomeLayout.CardDock.ABOVE_CHAT) }
        }

    var radialTap: Boolean
        get() = prefs?.getBoolean(KEY_RADIAL, true) ?: true
        set(v) {
            if (v == radialTap) return
            prefs?.edit()?.putBoolean(KEY_RADIAL, v)?.apply()
            for (l in listeners) l()
        }

    /**
     * EVERY WHEEL'S PICK (the user 2026-10-09: "Tap VS hold and A to select vs release select"; one pair for all wheels, defaults Tap +
     * A): true = A to select (the stick only aims), false = letting the stick go selects. [radialTap] is the OPEN half (Tap / Hold).
     */
    var radialPickA: Boolean
        get() = prefs?.getBoolean(KEY_PICK, true) ?: true
        set(v) {
            if (v == radialPickA) return
            prefs?.edit()?.putBoolean(KEY_PICK, v)?.apply()
            for (l in listeners) l()
        }

    /**
     * THE PAUSE WHEEL'S OWN PAIR (the user 2026-10-09, revising "one pair for all wheels": "for the wheels open vs held, I dont want that
     * setting to affect the pause menu wheel. I have realized I want them to work differently"; picked "Pause gets its own Pick too",
     * Open defaults Tap): [pauseTap] true = Start opens it and it stays, false = held while Start is held; [pausePickA] true = A picks,
     * false = letting the stick go picks. [radialTap] / [radialPickA] stay the item & spell wheels' pair. App-wide, as those.
     */
    /**
     * f-radial-settings (1.0.9, the user: "better organize each radial setting into categories"): THE SPELL WHEEL'S OWN PAIR, apart from
     * the item wheel's ([radialTap] / [radialPickA], D-pad Up). Until set it follows the item wheel's (they were one pair before).
     */
    var spellTap: Boolean
        get() = prefs?.getBoolean(KEY_SPELL_TAP, radialTap) ?: radialTap
        set(v) {
            if (prefs?.contains(KEY_SPELL_TAP) == true && v == spellTap) return
            prefs?.edit()?.putBoolean(KEY_SPELL_TAP, v)?.apply()
            for (l in listeners) l()
        }
    var spellPickA: Boolean
        get() = prefs?.getBoolean(KEY_SPELL_PICK, radialPickA) ?: radialPickA
        set(v) {
            if (prefs?.contains(KEY_SPELL_PICK) == true && v == spellPickA) return
            prefs?.edit()?.putBoolean(KEY_SPELL_PICK, v)?.apply()
            for (l in listeners) l()
        }

    /**
     * f-radial-settings / b-class-takeover (the user: "add radial settings for the left and right class radials like we have for the other
     * ones"): each class radial's open (Tap = the chord opens it and it stays; Hold = open while the chord is held) and pick (A; Release =
     * letting go picks). Defaults Hold + Release: the game's own way (hold the chord, aim, let go). L = LB + LT, R = RB + RT.
     */
    var classTapL: Boolean
        get() = prefs?.getBoolean("classTapL", false) ?: false
        set(v) { if (v != classTapL) { prefs?.edit()?.putBoolean("classTapL", v)?.apply(); for (l in listeners) l() } }
    var classPickAL: Boolean
        get() = prefs?.getBoolean("classPickAL", false) ?: false
        set(v) { if (v != classPickAL) { prefs?.edit()?.putBoolean("classPickAL", v)?.apply(); for (l in listeners) l() } }
    var classTapR: Boolean
        get() = prefs?.getBoolean("classTapR", false) ?: false
        set(v) { if (v != classTapR) { prefs?.edit()?.putBoolean("classTapR", v)?.apply(); for (l in listeners) l() } }
    var classPickAR: Boolean
        get() = prefs?.getBoolean("classPickAR", false) ?: false
        set(v) { if (v != classPickAR) { prefs?.edit()?.putBoolean("classPickAR", v)?.apply(); for (l in listeners) l() } }

    /**
     * START OVER GAME WINDOWS (the user's pick, 2026-11-13: "Make it a setting toggle defaulted to our wheel"; issue: "the pause radial is
     * appearing on the top and bottom"): false = Our wheel (the default; PadMap m160: Start stays ours over a game window), true = Game's
     * wheel (a game window open with no room holding: Start is the game's own radial, Home's wheel does not open - never both). App-wide;
     * the add-on is told by padtab 39 then 32 / 33 (Book b61) whenever its padmap says otherwise (PauseOverModel).
     */
    var pauseOverGame: Boolean
        get() = prefs?.getBoolean("pauseOverGame", false) ?: false
        set(v) { if (v != pauseOverGame) { prefs?.edit()?.putBoolean("pauseOverGame", v)?.apply(); for (l in listeners) l() } }

    /**
     * SPELL RANK BADGES (the user, 2026-11-20: "I dont personally love the rank icon so put that as a toggle in the settings, off by
     * default"): true = every ranked spell picture wears #471's "R3" chip ([SpellRanks.of]); false (the default) = none anywhere. App-wide,
     * Settings > Bottom screen > Home's "Spell rank badges" tile (BottomTiles.RANK); app-only (the add-on draws no badge, no tag)
     */
    var rankBadges: Boolean
        get() = prefs?.getBoolean(KEY_RANK_BADGES, false) ?: false
        set(v) { if (v != rankBadges) { prefs?.edit()?.putBoolean(KEY_RANK_BADGES, v)?.apply(); for (l in listeners) l() } }
    const val KEY_RANK_BADGES = "rankBadges"

    /** the meter FOLDED to its head line after a fight (a tap on it, its menu's Folded row; the focused quest card's way), kept across
     *  restarts, app-wide as the card's fold */
    var meterMin: Boolean
        get() = prefs?.getBoolean(KEY_METER_MIN, false) ?: false
        set(v) { if (v != meterMin) { prefs?.edit()?.putBoolean(KEY_METER_MIN, v)?.apply(); for (l in listeners) l() } }
    const val KEY_METER_MIN = "meterMin"

    /**
     * B: PET RECALL (the user, 2026-11-18: "I like the pet recall but I think we need to remove the pet smart attack, its obnoxious"; the
     * pick: ON by default for pet classes, a player's saved choice kept; PetRecall): PER CHARACTER ([who] = "Name-Realm",
     * GameUi.character), the row shows only for a pet class; no character known = Off (nothing to tell). A character's SAVED choice is
     * kept as it was made: 2026-11-17's Smart pet ("smartPet.<who>", the same key on), else 2026-11-16's B: pet follow
     * ("petFollowB.<who>"); nothing saved = ON
     */
    fun petRecall(who: String?): Boolean {
        val k = who ?: return false
        val p = prefs ?: return false
        if (p.contains("smartPet.$k")) return p.getBoolean("smartPet.$k", true)
        if (p.contains("petFollowB.$k")) return p.getBoolean("petFollowB.$k", true)
        return true
    }
    fun setPetRecall(who: String?, on: Boolean) {
        val k = who ?: return
        val p = prefs ?: return
        if (p.contains("smartPet.$k") && on == petRecall(k)) return
        p.edit().putBoolean("smartPet.$k", on).apply()                 // always its own key: a choice the user made is kept as made
        for (l in listeners) l()
    }

    /**
     * HOLD TO TALK (the user, 2026-11-16: "a quick chat option for holding that button for quick voice to text to last used text channel";
     * picks: "A toggle, off by default", on release "Show, then A sends" (the default) or "Send straight away"; [HoldTalk]): PER CHARACTER
     * as the DS WoW toolbar it sits under ([who] = "Name-Realm", GameUi.character); no character known = the defaults
     */
    fun holdTalk(who: String?): Boolean = who?.let { prefs?.getBoolean("holdTalk.$it", false) } ?: false
    fun setHoldTalk(who: String?, on: Boolean) {
        val k = who ?: return
        if (on == holdTalk(k)) return
        prefs?.edit()?.putBoolean("holdTalk.$k", on)?.apply()
        for (l in listeners) l()
    }
    /** "On release": false = Show, then A sends (the default); true = Send straight away */
    fun talkSendNow(who: String?): Boolean = who?.let { prefs?.getBoolean("talkSendNow.$it", false) } ?: false
    fun setTalkSendNow(who: String?, on: Boolean) {
        val k = who ?: return
        if (on == talkSendNow(k)) return
        prefs?.edit()?.putBoolean("talkSendNow.$k", on)?.apply()
        for (l in listeners) l()
    }

    var pauseTap: Boolean
        get() = prefs?.getBoolean(KEY_PAUSE_TAP, true) ?: true
        set(v) {
            if (v == pauseTap) return
            prefs?.edit()?.putBoolean(KEY_PAUSE_TAP, v)?.apply()
            for (l in listeners) l()
        }

    var pausePickA: Boolean
        get() = prefs?.getBoolean(KEY_PAUSE_PICK, true) ?: true
        set(v) {
            if (v == pausePickA) return
            prefs?.edit()?.putBoolean(KEY_PAUSE_PICK, v)?.apply()
            for (l in listeners) l()
        }

    /**
     * THE COMBAT LAYOUT'S SIZE (r-combat-anim-off; the user on batch2: "it was meant to be just a toggle to either make it animate bigger or
     * stay the same size"): true = GROW (the default: today's bigger In combat band), false = SAME SIZE (the fight's controls in the
     * rest's place and size: nothing on the page moves).
     */
    var combatGrow: Boolean
        get() = layout.fight == HomeLayout.FightBand.GROW            // movable Home: a facade on the record's "In fights" (D1: Grow)
        set(v) {
            if (v == combatGrow) return
            prefs?.edit()?.putBoolean(KEY_COMBAT_GROW, v)?.apply()
            HomeLayoutStore.update { it.copy(fight = if (v) HomeLayout.FightBand.GROW else HomeLayout.FightBand.SAME) }
        }
    /**
     * MOVABLE HOME PHASE 3, "IN FIGHTS" (SPEC section 11; the user's D1: Grow stays the default, Top screen is OPT-IN, Same size stays): the
     * band GROWs (today's), keeps its rest SAME size, or stays at rest while the controls show on the TOP screen as the add-on's Wings
     * (TopCombatBar; CompanionHost sends the add-on's flag out of combat). The old key keeps Grow / Same size for an older build.
     */
    /** (edit tabs, 2026-11-24: the In combat tab's Combat bars - the record's own field. The older routes' facades change the record as
     *  they always did: a fight tab still a copy of the Out of combat places - Party mode's Combat bars still following In combat's -
     *  follows them; Edit Home's tabs are the ones kept apart: HomeLayout.withTab) */
    /** MORE BARS (issue 653; the user's pick 2026-12-15: the switch in "Edit Home + Settings"): how many More bars this character has on
     *  (0 None, 1, 2) - the record's own value (HomeLayout.moreBars; a bar newly on goes next to bar 1 on the In combat tab:
     *  HomeLayout.withMoreBars). The add-on hears it (page-4 code 15 then 25-27) through [onMoreBars] */
    var moreBars: Int
        get() = layout.moreBars
        set(v) {
            val n = v.coerceIn(0, CastStripModel.MORE_MAX)
            if (n == moreBars) return
            HomeLayoutStore.update { it.withMoreBars(n) }
            onMoreBars?.invoke(n)
        }
    /** the host's hook: the add-on hears a More bars change (CompanionHost sends page-4 code 15 then 25-27) */
    @Volatile var onMoreBars: ((Int) -> Unit)? = null
    /** MORE BARS (resume of 653): the placed More bars Home has no room for on any tab (HomeView.xNoRoomNow; the host wires it) -
     *  Settings' More bars line names them */
    @Volatile var xNoRoom: (() -> Set<Int>)? = null

    var fightBand: HomeLayout.FightBand
        get() = layout.fight
        set(v) {
            if (v == fightBand) return
            prefs?.edit()?.putBoolean(KEY_COMBAT_GROW, v == HomeLayout.FightBand.GROW)?.apply()
            HomeLayoutStore.update { it.copy(fight = v) }
        }
    /** "CAST BAR IN FIGHTS" (the user's ruling 2026-11-23; with In fights = Top screen only): this character's cast bar and swing timer
     *  in a Top-screen fight - across the top of the bottom screen (BOTTOM, the default) or the game's own on the top screen (TOP;
     *  TopCombatBar.castWanted, CompanionHost sends the add-on's flag out of combat). The record's field: per character */
    var fightCast: HomeLayout.FightCast
        get() = layout.fightCast
        set(v) {
            if (v == fightCast) return
            HomeLayoutStore.update { it.copy(fightCast = v) }
        }

    /** p-swing-timer (a player: "would rather turn this off"): the SWING line under the controller in a fight (batch 12: not the cast bar); true = shown (the
     *  default, today's), false = none */
    var swingTimer: Boolean
        get() = prefs?.getBoolean(KEY_SWING, true) ?: true
        set(v) {
            if (v == swingTimer) return
            prefs?.edit()?.putBoolean(KEY_SWING, v)?.apply()
            for (l in listeners) l()
        }

    /** feat/app-wings (the user's pick 2026-12-05 "App draws both"): who draws the top screen's Wings with the controller on top - the
     *  APP (the default: its own layer over the game, the band's pieces and one clock for both halves, TopWings) or the GAME ADD-ON
     *  (ActionBar's Wings, as before). Display only; the add-on's Wings stay the fallback whatever is chosen */
    var wingsBy: WingsHandoff.By
        get() = prefs?.getString(KEY_WINGS_BY, null)?.let { s -> WingsHandoff.By.values().firstOrNull { it.name == s } } ?: WingsHandoff.By.APP
        set(v) {
            if (v == wingsBy) return
            prefs?.edit()?.putString(KEY_WINGS_BY, v.name)?.apply()
            for (l in listeners) l()
        }

    /** GitHub #43 cb3: THE TAP-TO-CAST BAR's place (Settings > Bottom screen > Tap-to-cast bar; the user 2026-11-13: "left right or both
     *  ... or off by default"): OFF, LEFT (under the chat), RIGHT (under the minimap), BOTH. Never chosen: the old Home row's On
     *  ("castStrip" true) reads as LEFT, anything else OFF ([CastStripModel.sideOf]); the first change writes the new key and drops the old */
    var castBarSide: CastStripModel.Side
        get() = HomeLayoutRules.shown(layout).castSide                // movable Home: the record's dock as a screen side
        set(v) {
            if (v == castBarSide && prefs?.contains(KEY_CAST_SIDE) == true) return
            prefs?.edit()?.putString(KEY_CAST_SIDE, v.name)?.remove(KEY_CAST_STRIP)?.apply()
            // an older route's screen side (Turn on = Both) means the dock under that column NOW (chat left or right). EDIT TABS (2026-11-24:
            // the one-time question's Yes and the Controller room's Turn on): the bar at that place on every tab that shows one - a fight
            // tab with its own bar moves there; one with none keeps none unless its Controller room switch says on ("Show tap-to-cast" /
            // "Bar in Party mode", the old keys: Show in combat Off by default - the 11-13 ruling's "hide in combat as the default"; Top
            // screen always keeps it: "Always stay"); Off: off on every tab
            if (!HomeLayoutStore.update { l -> barEverywhere(l, HomeLayout.dockOf(v, l.chatSide, keepTop = l.cast.top)) }) for (l in listeners) l()
        }
    /** movable Home: the bar's dock in words that follow the widgets (Off / Under or Above chat / Under or Above map / Across / Split) */
    var castDock: HomeLayout.CastDock
        get() = layout.cast
        set(v) {
            if (v == castDock && prefs?.contains(KEY_CAST_SIDE) == true) return
            prefs?.edit()?.putString(KEY_CAST_SIDE, layout.copy(cast = v).castSide.name)?.remove(KEY_CAST_STRIP)?.apply()
            if (!HomeLayoutStore.update { it.copy(cast = v) }) for (l in listeners) l()
        }
    /** EDIT TABS (the review): the bar has a place on some tab of this character's Home (Out of combat's, In combat's or Party mode's own).
     *  "The bar is Off" - the Controller room's and the Spells bind box's veil with "Turn on" - means Off on EVERY tab: a bar laid only on
     *  a fight tab (Edit Home's own layouts) is a bar the player fills and uses ([castBarSide] is the Out of combat tab's alone) */
    val castBarOnAnyTab: Boolean get() = HomeTab.values().any { layout.own(it).places.cast != HomeLayout.CastDock.OFF }
    /** THE TAP-TO-CAST BAR IN A FIGHT (the user, 2026-11-13: "there should be a settings toggle to make them Hide/stay in combat"; the
     *  picks: its own section's row, "Hide in combat" by default): HIDE fades the bar out while Home shows a fight, STAY keeps it */
    /** EDIT TABS (2026-11-24, the proposal's decision 5 A: the Controller room's "Show tap-to-cast" stays as a MIRROR): a facade on this
     *  character's In combat tab - STAY = its bar is on (a place of its own), HIDE = Off there. Turning it on puts the bar back where the
     *  Out of combat tab has it (under the chat when that tab has none). The old app-wide key is still written (an older build reads it;
     *  the tabs' migration read it once: HomeTabsMigration) */
    var castBarCombat: CastStripModel.Combat
        get() = if (prefs == null) CastStripModel.Combat.HIDE
            else CastStripModel.combatFor(layout.own(HomeTab.COMBAT).places.cast != HomeLayout.CastDock.OFF)
        set(v) {
            if (v == castBarCombat && prefs?.getString(KEY_CAST_COMBAT, null) == v.name) return
            prefs?.edit()?.putString(KEY_CAST_COMBAT, v.name)?.apply()
            if (!tabBar(HomeTab.COMBAT, v == CastStripModel.Combat.STAY)) for (l in listeners) l()
        }
    /** [l] with its bar at [d] on every tab that shows one ([castBarSide]) */
    private fun barEverywhere(l: HomeLayout, d: HomeLayout.CastDock): HomeLayout {
        if (d == HomeLayout.CastDock.OFF) return l.castEverywhere(d)
        fun on(t: HomeTab): Boolean = l.own(t).places.cast != HomeLayout.CastDock.OFF || (l.cast == HomeLayout.CastDock.OFF && when (t) {
            HomeTab.COMBAT -> CastStripModel.combatOf(prefs?.getString(KEY_CAST_COMBAT, null)) == CastStripModel.Combat.STAY ||
                l.fight == HomeLayout.FightBand.TOP
            HomeTab.PARTY -> prefs?.getBoolean(KEY_CAST_PARTY, true) ?: true
            HomeTab.OUT -> true
        })
        // RULING B (the user's pick 2026-11-25, "Keep my pick here too"): a Party mode bar of its own (set on its tab: partyPicked) stays
        // where it was put - Settings' bar to another place never carries it along (a following one moves with Out of combat's; Off: [castEverywhere])
        fun kept(t: HomeTab): Boolean = t == HomeTab.PARTY && l.partyPicked && l.partyTab?.let { it.cast != HomeLayout.CastDock.OFF } == true
        // (Out of combat first: a fight tab still its copy reads its other places from it - only the bar's place changed there)
        return HomeTab.values().fold(l) { r, t ->
            if (kept(t)) r
            else r.withOwn(t, r.own(t).let { it.copy(places = it.places.copy(cast = if (t == HomeTab.OUT || on(t)) d else HomeLayout.CastDock.OFF)) })
        }
    }
    /** tab [t]'s bar on (at the Out of combat tab's place, else under the chat) or Off, nothing else of any tab changed; true = the
     *  record changed */
    private fun tabBar(t: HomeTab, on: Boolean): Boolean = HomeLayoutStore.update { l ->
        val own = l.own(t)
        val want = if (!on) HomeLayout.CastDock.OFF
            else own.places.cast.takeIf { it != HomeLayout.CastDock.OFF } ?: l.cast.takeIf { it != HomeLayout.CastDock.OFF }
                ?: HomeLayout.CastDock.UNDER_CHAT
        if (own.places.cast == want) l else l.withOwn(t, own.copy(places = own.places.copy(cast = want)))
    }
    /** cb15 BAR IN PARTY MODE (the user, 2026-11-20, the Controller room's Option C): while Party mode is on the tap-to-cast bar shows, in
     *  fights too, whatever [castBarCombat] says (party heals stay reachable), and its Party mode layer is armed; on by default. The
     *  Controller room's Party mode chip writes it; the add-on is told (padtab 39, 38 then 2 / 3) and keeps a copy (castBarPShow) */
    /** EDIT TABS (2026-11-24): the Controller room's "Bar in Party mode" stays as a MIRROR of this character's Party mode tab - on = its
     *  bar has a place, off = Off there (turned on: back where the Out of combat tab has it); the old key still written */
    var castBarPartyShow: Boolean
        get() = prefs == null || layout.own(HomeTab.PARTY).places.cast != HomeLayout.CastDock.OFF
        set(v) {
            if (v == castBarPartyShow && prefs?.contains(KEY_CAST_PARTY) == true && prefs?.getBoolean(KEY_CAST_PARTY, true) == v) return
            prefs?.edit()?.putBoolean(KEY_CAST_PARTY, v)?.apply()
            if (!tabBar(HomeTab.PARTY, v)) for (l in listeners) l()
        }
    /** THE ONE-TIME "TRY THE TAP-TO-CAST BAR?" QUESTION (the user, 2026-11-13: "For this new install, I want it to have a one time pop
     *  up asking people if they want to try the new touch input bar"): true once it was answered (or never owed); app-wide, per
     *  install. [CastBarAsk] decides; the host shows it on Home */
    var castBarAsked: Boolean
        get() = prefs?.getBoolean(KEY_CAST_ASKED, false) ?: false
        set(v) { if (v != castBarAsked) prefs?.edit()?.putBoolean(KEY_CAST_ASKED, v)?.apply() }
    /** cb23 (the user's pick 2026-12-08, "One-time hint"): the tap-to-cast bar's "Hold a skill to edit" note was shown (the first + ever,
     *  Home's bar or the corner's): never again */
    var castEditHinted: Boolean
        get() = prefs?.getBoolean(KEY_CAST_EDIT_HINT, false) ?: false
        set(v) { if (v != castEditHinted) prefs?.edit()?.putBoolean(KEY_CAST_EDIT_HINT, v)?.apply() }
    /** the player has set the bar's side in Settings at least once (or the old Home row's On): their own choice, nothing to ask */
    val castBarChosen: Boolean
        get() = prefs?.let { it.contains(KEY_CAST_SIDE) || it.contains(KEY_CAST_STRIP) } ?: false
    /** THE CLOCK EXTRAS (the user's picks 2026-11-13: "clock extras beside the time/battery on Home, each with its own on/off row in
     *  Bottom > Home"): the Hearthstone, the class teleport (once known), gold, free bag slots; each on by default (true = shown) */
    var clockHearth: Boolean
        get() = prefs?.getBoolean(KEY_CLOCK_HEARTH, true) ?: true
        set(v) { if (v != clockHearth) { prefs?.edit()?.putBoolean(KEY_CLOCK_HEARTH, v)?.apply(); for (l in listeners) l() } }
    var clockTeleport: Boolean
        get() = prefs?.getBoolean(KEY_CLOCK_TELEPORT, true) ?: true
        set(v) { if (v != clockTeleport) { prefs?.edit()?.putBoolean(KEY_CLOCK_TELEPORT, v)?.apply(); for (l in listeners) l() } }
    var clockGold: Boolean
        get() = prefs?.getBoolean(KEY_CLOCK_GOLD, true) ?: true
        set(v) { if (v != clockGold) { prefs?.edit()?.putBoolean(KEY_CLOCK_GOLD, v)?.apply(); for (l in listeners) l() } }
    var clockBags: Boolean
        get() = prefs?.getBoolean(KEY_CLOCK_BAGS, true) ?: true
        set(v) { if (v != clockBags) { prefs?.edit()?.putBoolean(KEY_CLOCK_BAGS, v)?.apply(); for (l in listeners) l() } }
    /** feat/clock-extras-v2 (the user: "there should also be an ammo option"): the equipped ammo's icon + count (shown only with ammo) */
    var clockAmmo: Boolean
        get() = prefs?.getBoolean(KEY_CLOCK_AMMO, true) ?: true
        set(v) { if (v != clockAmmo) { prefs?.edit()?.putBoolean(KEY_CLOCK_AMMO, v)?.apply(); for (l in listeners) l() } }
    /** feat/extras-polish (the user, 2026-11-23: "we should add pet happiness to this and remove it from the top screen HUD"): the pet's
     *  happiness face in the row (shown only while a pet with happiness is out: a hunter's); on by default, as the HUD's face was */
    var clockPet: Boolean
        get() = prefs?.getBoolean(KEY_CLOCK_PET, true) ?: true
        set(v) { if (v != clockPet) { prefs?.edit()?.putBoolean(KEY_CLOCK_PET, v)?.apply(); for (l in listeners) l() } }
    /** issue 762 (a player: the clock, gold and bags "quite small and would be easier on the eyes if enlarged"): Large = the block at rest
     *  takes all the room there is (ClockBand.grow's large); false = Normal, the default, as before */
    var clockLarge: Boolean
        get() = prefs?.getBoolean(KEY_CLOCK_LARGE, false) ?: false
        set(v) { if (v != clockLarge) { prefs?.edit()?.putBoolean(KEY_CLOCK_LARGE, v)?.apply(); for (l in listeners) l() } }

    fun onChange(l: () -> Unit): () -> Unit { listeners.add(l); return { listeners.remove(l) } }   // its removal: HostEnds
    /** a reset (ResetRun) removed saved values: every listener reads them again */
    fun resetDone(layouts: Boolean = false) { HomeLayoutStore.resetDone(layouts); for (l in listeners) l() }

    /** cb2's On / Off Home row (read once for cb3's migration, then removed) */
    private const val KEY_CAST_STRIP = "castStrip"
    private const val KEY_CAST_SIDE = "castBarSide"
    private const val KEY_CAST_COMBAT = "castBarCombat"
    private const val KEY_CAST_ASKED = "castBarAsked"
    private const val KEY_CAST_EDIT_HINT = "castEditHinted"
    private const val KEY_CAST_PARTY = "castBarPartyShow"
    private const val KEY = "rest"
    private const val KEY_CLOCK_HEARTH = "clockHearth"
    private const val KEY_CLOCK_TELEPORT = "clockTeleport"
    private const val KEY_CLOCK_GOLD = "clockGold"
    private const val KEY_CLOCK_BAGS = "clockBags"
    private const val KEY_CLOCK_AMMO = "clockAmmo"
    private const val KEY_CLOCK_PET = "clockPet"
    private const val KEY_CLOCK_LARGE = "clockLarge"
    private const val KEY_COMBAT_GROW = "combatGrow"
    private const val KEY_SWING = "swingTimer"
    private const val KEY_WINGS_BY = "wingsBy"
    private const val KEY_PAUSE_TAP = "pauseTap"
    private const val KEY_PAUSE_PICK = "pausePickA"
    private const val KEY_PICK = "radialPickA"
    private const val KEY_RADIAL = "radialTap"
    private const val KEY_SPELL_TAP = "spellTap"
    private const val KEY_SPELL_PICK = "spellPickA"
}

/**
 * f-class-radial: WHERE THE GAME PUTS THE STANCE / FORM BAR AND THE PET BAR (its Controller settings, GamepadStanceBarOverride /
 * GamepadPossessBarOverride), read only: DS Forever never writes a CVar. The add-on's hud.bars carries the value and the game's own
 * words; Settings > Home shows them with where to change them.
 */
object GameBars {
    var stance: String? = null; private set
    var stanceTitle: String? = null; private set
    var pet: String? = null; private set
    var petTitle: String? = null; private set
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    fun onChange(l: () -> Unit): () -> Unit { listeners.add(l); return { listeners.remove(l) } }   // its removal: HostEnds
    fun note(st: JSONObject?, ps: JSONObject?) {
        fun word(o: JSONObject?) = o?.optString("n", "")?.takeIf { it.isNotEmpty() } ?: o?.optInt("v", 0)?.takeIf { it > 0 }?.let { "Setting $it" }
        fun title(o: JSONObject?) = o?.optString("t", "")?.takeIf { it.isNotEmpty() }
        val a = word(st); val at = title(st); val b = word(ps); val bt = title(ps)
        if (a == stance && at == stanceTitle && b == pet && bt == petTitle) return
        stance = a; stanceTitle = at; pet = b; petTitle = bt
        for (l in listeners) l()
    }
}

/**
 * START ATTACK ON CAST (Spells' PadMap m13; the user 2026-10-01 picked "option 2": harmful spells on the controller also start the
 * attack): the SWITCH lives in Home's Settings section, its meaning in Spells' add-on. The state comes from Spells' padmap (Map.attack;
 * null = an older add-on: no switch shown); one tap on the `spells` row's colOn / colOff turns it (no-action notes, idempotent: the one
 * retry is safe - a tap right after the Settings cursor's A can be lost to the park point). HomeView feeds the map and the pad.
 */
object HomeAttackSwitch {
    var state: PadMapModel.AttackState? = null
        private set
    /** the pad of the latest quests document (HomeView), where the `spells` row's cells are */
    var pad: JSONObject? = null
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun onChange(l: () -> Unit): () -> Unit { listeners.add(l); return { listeners.remove(l) } }   // its removal: HostEnds

    /** every padmap (HomeView.onPadMap): the switch follows the add-on's word */
    fun note(map: PadMapModel.Map) {
        if (map.attack == state) return
        state = map.attack
        for (l in listeners) l()
    }

    /** the user turned it [on] (a touch, or the Settings cursor's A): ONE tap; true = sent */
    fun turn(ctx: Context, on: Boolean): Boolean {
        val sent = tap(ctx, on)
        main.removeCallbacksAndMessages(null)
        if (sent) main.postDelayed({ val s = state; if (s != null && s.on != on && !s.pending) tap(ctx, on) }, RETRY_MS)
        return sent
    }

    private fun tap(ctx: Context, on: Boolean): Boolean {
        val s = state ?: return false
        val col = (if (on) s.colOn else s.colOff) ?: return false
        return TapBridge.tap(ctx, pad, PadMapModel.ROW_SPELLS, col) { }
    }

    private const val RETRY_MS = 450L
}

/**
 * THE LOOT WINDOW ON THE TOP SCREEN (r-loot-on-top, a player's request 2026-10-13): the "Loot window" row of Settings' Game UI section
 * (GameUiSection; it was Home's section until the user's batch4 word: "loot window should be moved to the UI settings"). The CHOICE is
 * the add-on's (WowCompanionInteract: WowCompanionDB.lootTop, kept across updates by SvKeep), so it holds from the login on: the
 * state comes from every interact document (`proof.lootc`: on / off cells and `top`; absent = an older add-on: no row), and a press
 * is one tap on the `iact` row's on / off cell, tried once more if the add-on has not said so a moment later (idempotent).
 */
object HomeLootSwitch {
    data class State(val top: Boolean, val colOn: Int, val colOff: Int)
    var state: State? = null
        private set
    /** the pad of the latest interact document that carried one (else Home's quests pad: the same shared grid) */
    private var pad: JSONObject? = null
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun onChange(l: () -> Unit): () -> Unit { listeners.add(l); return { listeners.remove(l) } }   // its removal: HostEnds

    /** every interact document (CompanionHost): the row follows the add-on's word */
    fun note(msg: JSONObject) {
        msg.optJSONObject("pad")?.let { pad = it }
        val c = msg.optJSONObject("proof")?.optJSONObject("lootc") ?: return
        val s = State(c.optBoolean("top", false), c.optInt("on", -1), c.optInt("off", -1))
        if (s.colOn < 0 || s.colOff < 0 || s == state) return
        state = s
        for (l in listeners) l()
    }

    /** the player picked the TOP screen ([top]) or the bottom: ONE tap; true = sent */
    fun turn(ctx: Context, top: Boolean): Boolean {
        val sent = tap(ctx, top)
        main.removeCallbacksAndMessages(null)
        if (sent) main.postDelayed({ val s = state; if (s != null && s.top != top) tap(ctx, top) }, RETRY_MS)
        return sent
    }

    private fun tap(ctx: Context, top: Boolean): Boolean {
        val s = state ?: return false
        return TapBridge.tap(ctx, pad ?: HomeAttackSwitch.pad, "iact", if (top) s.colOn else s.colOff) { }
    }

    private const val RETRY_MS = 450L
}

/**
 * THE COMPASS BAR ON THE TOP SCREEN (live layer part 1, the user's "compass F", 2026-10-19): the "Compass bar" row of Settings > Top
 * screen (GameUiSection). Like the loot window's switch, the CHOICE is the add-on's (WowCompanion's Trail.lua, WowCompanionDB.compass,
 * kept across updates by SvKeep; default on), so it holds from the login on. The state comes from every interact document
 * (`proof.compc`: on / off cells and `show`; absent = an older add-on set: no row); a press is one tap on the `iact` row's cell, tried
 * once more if the add-on has not said so a moment later (idempotent).
 */
object CompassSwitch {
    data class State(val show: Boolean, val colOn: Int, val colOff: Int, val why: String?,
                     val cam: Boolean? = null, val camOn: Int = -1, val camOff: Int = -1)
    var state: State? = null
        private set
    private var pad: JSONObject? = null
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun onChange(l: () -> Unit): () -> Unit { listeners.add(l); return { listeners.remove(l) } }   // its removal: HostEnds

    /** every interact document (CompanionHost): the row follows the add-on's word */
    fun note(msg: JSONObject) {
        msg.optJSONObject("pad")?.let { pad = it }
        val c = msg.optJSONObject("proof")?.optJSONObject("compc") ?: return
        val s = State(c.optBoolean("show", true), c.optInt("on", -1), c.optInt("off", -1), c.optString("why").ifEmpty { null },
            if (c.has("cam")) c.optBoolean("cam") else null, c.optInt("camOn", -1), c.optInt("camOff", -1))
        if (s.colOn < 0 || s.colOff < 0 || s == state) return
        state = s
        for (l in listeners) l()
    }

    /** the player switched the compass bar [on] or off: ONE tap; true = sent */
    fun turn(ctx: Context, on: Boolean): Boolean {
        val sent = tap(ctx, on)
        main.removeCallbacksAndMessages(null)
        if (sent) main.postDelayed({ val s = state; if (s != null && s.show != on) tap(ctx, on) }, RETRY_MS)
        return sent
    }

    private fun tap(ctx: Context, on: Boolean): Boolean {
        val s = state ?: return false
        return TapBridge.tap(ctx, pad ?: HomeAttackSwitch.pad, "iact", if (on) s.colOn else s.colOff) { }
    }

    /** cp7: "Compass follows the camera" (an experiment; off by default): ONE tap, tried once more like the bar's own switch */
    fun turnCam(ctx: Context, on: Boolean): Boolean {
        val s = state ?: return false
        val col = if (on) s.camOn else s.camOff
        if (col < 0) return false
        val sent = TapBridge.tap(ctx, pad ?: HomeAttackSwitch.pad, "iact", col) { }
        if (sent) main.postDelayed({ val n = state; if (n != null && n.cam != on) TapBridge.tap(ctx, pad ?: HomeAttackSwitch.pad, "iact", col) { } }, RETRY_MS)
        return sent
    }

    private const val RETRY_MS = 450L
}

/**
 * at1 (the user's "Nameplate tint plus bottom map"; ar1's "Aggro rings" switch): Settings > Top screen's "Aggro tint" (default on): the
 * add-on's tint round the nameplates of hostile mobs not yet pulled (Trail.lua's WC.rings). The row follows the add-on's word (proof.ringc.show); one tap, tried once more.
 */
object RingsSwitch {
    data class State(val show: Boolean, val colOn: Int, val colOff: Int)
    var state: State? = null
        private set
    private var pad: JSONObject? = null
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun onChange(l: () -> Unit): () -> Unit { listeners.add(l); return { listeners.remove(l) } }   // its removal: HostEnds

    fun note(msg: JSONObject) {
        msg.optJSONObject("pad")?.let { pad = it }
        val c = msg.optJSONObject("proof")?.optJSONObject("ringc") ?: return
        val s = State(c.optBoolean("show", true), c.optInt("on", -1), c.optInt("off", -1))
        if (s.colOn < 0 || s.colOff < 0 || s == state) return
        state = s
        for (l in listeners) l()
    }

    fun turn(ctx: Context, on: Boolean): Boolean {
        val sent = tap(ctx, on)
        main.removeCallbacksAndMessages(null)
        if (sent) main.postDelayed({ val s = state; if (s != null && s.show != on) tap(ctx, on) }, RETRY_MS)
        return sent
    }

    private fun tap(ctx: Context, on: Boolean): Boolean {
        val s = state ?: return false
        return TapBridge.tap(ctx, pad ?: HomeAttackSwitch.pad, "iact", if (on) s.colOn else s.colOff) { }
    }

    private const val RETRY_MS = 450L
}

/**
 * tt1 (test50, the user: "I need a setting to hide top screen tooltips"): Settings > Top screen's "Hide game tooltips" (default off).
 * The add-on hides the game's tooltips by alpha only (Trail.lua's WC.tips) and says so in every interact document (proof.tipc.hide);
 * the row follows that word. One tap per touch, tried once more if the word does not change, as the compass switch.
 */
object TipsSwitch {
    data class State(val hide: Boolean, val colOn: Int, val colOff: Int)
    var state: State? = null
        private set
    private var pad: JSONObject? = null
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun onChange(l: () -> Unit): () -> Unit { listeners.add(l); return { listeners.remove(l) } }   // its removal: HostEnds

    fun note(msg: JSONObject) {
        msg.optJSONObject("pad")?.let { pad = it }
        val c = msg.optJSONObject("proof")?.optJSONObject("tipc") ?: return
        val s = State(c.optBoolean("hide", false), c.optInt("on", -1), c.optInt("off", -1))
        if (s.colOn < 0 || s.colOff < 0 || s == state) return
        state = s
        for (l in listeners) l()
    }

    /** the player switched hiding [on] or off: ONE tap; true = sent */
    fun turn(ctx: Context, on: Boolean): Boolean {
        val sent = tap(ctx, on)
        main.removeCallbacksAndMessages(null)
        if (sent) main.postDelayed({ val s = state; if (s != null && s.hide != on) tap(ctx, on) }, RETRY_MS)
        return sent
    }

    private fun tap(ctx: Context, on: Boolean): Boolean {
        val s = state ?: return false
        return TapBridge.tap(ctx, pad ?: HomeAttackSwitch.pad, "iact", if (on) s.colOn else s.colOff) { }
    }

    private const val RETRY_MS = 450L
}

/**
 * The Settings room's HOME section: one row, "Controller on Home", with its two choices in view as the game's red buttons
 * (UiKit.choice, the chosen one lit). Stacked under the game-UI section by settingsRoom (GameUiSection.kt). Touches act on
 * RELEASE and only when the finger has not moved (the page scrolls).
 */
class HomeSettingsSection(context: Context,
    /** the six tabs (2026-11-12): the rows this section draws, by their words (null = all); Bottom screen > Home has all but "Start the
     *  attack when a spell is cast", which Controller > Combat helpers' own section draws */
    val only: ((String) -> Boolean)? = null) : View(context) {
    private val pSection by themed { Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 32f; color = Theme.gold } }
    private val pLabel by themed { Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 31f; color = Theme.text } }
    private val pSub by themed { Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 22f; color = Theme.textDim } }
    private val pRow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pBtn = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = android.graphics.Typeface.DEFAULT_BOLD }
    /** every choice in view, in the cursor's order: its box and what it does */
    private val boxes = ArrayList<Pair<RectF, () -> Unit>>()
    private var downX = 0f
    private var downY = 0f

    /**
     * THE DS WOW TOOLBAR (the user, 2026-10-06: the D-pad room bar "was functionally changed", renamed and moved into Home's section):
     * Spells' padmap D-pad state (null = an older add-on: no row) and the switch (MainActivity: Spells' place / remove taps). The CHOICE
     * (`want`) is shown, not the moment (`on` is false whenever a room holds the D-pad)
     */
    var dpadState: () -> PadMapModel.Dpad? = { null }
    var onDpad: (Boolean) -> Unit = {}
    /** the padmap changed: the row may appear or flip */
    fun dpadChanged() { post { requestLayout(); invalidate() } }
    /** hold to talk's character (per character, as the toolbar): GameUi.character; the tests set their own */
    var talkWho: () -> String? = { GameUi.character }

    init {
        // hold to talk's "On release" row comes and goes with its switch: the section's height may change
        context.atHostEnd(HomeSettings.onChange { post { requestLayout(); invalidate() } })
        // the attack switch appears / its words change: the section's height may change too
        context.atHostEnd(HomeAttackSwitch.onChange { post { requestLayout(); invalidate() } })
        context.atHostEnd(GameBars.onChange { post { requestLayout(); invalidate() } })               // f-class-radial: the rows appear / change
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, widthSpec), resolveSize(height().toInt(), heightSpec))
    }

    /** the section's depth: the controller row, the attack row and the toolbar row (each only while its add-on offers it) */
    private fun height(): Float = lay(null)

    override fun onDraw(c: Canvas) {
        UiKit.asTitle(pSection); UiKit.asBody(pLabel); UiKit.asBody(pSub)
        // feat/beautify (themes 8.4): no page ink - the room's RoomGround.settings (the dimmed rock) shows through
        lay(c)
    }

    /** the game's stance / possess bar override rows (read only): hidden for now (test40), their code and the game's values kept */
    private val SHOW_GAME_BARS = false

    /** the rows as last drawn, with their words (the "What it does" panel) */
    private val rowHits = ArrayList<Pair<RectF, String>>()

    /** the row at ([x], [y]) in this view, by its words; null = none */
    fun rowAt(x: Float, y: Float): String? = rowHits.firstOrNull { it.first.contains(x, y) }?.second

    /** draws (or, with no canvas, only measures) the section; returns its depth */
    private fun lay(c: Canvas?): Float {
        boxes.clear()
        if (c != null) rowHits.clear()
        // THE PAGE'S ROW LOOK (the user's signed-off picture, 2026-10-06; Map's emulator check: this section had no row boxes and
        // bigger buttons): a raised row, its label and sub-line on the left, its choices as one compact pair on the right. A row is
        // ROW tall (48 dp) and each choice's touch area spans the whole row, though the button is drawn the page's compact size
        // the six tabs: no title of its own (the room's folding heading names the group); each row only when [only] has it
        drawn = 0; labelsNow.clear()
        var y = TOP
        y = row(c, y, "Controller on Home", listOf("Out of combat. In combat the diamonds always take over."),
            listOf("Thin row", "Diamonds"), HomeRest.values().indexOf(HomeSettings.rest),
            listOf({ HomeSettings.rest = HomeRest.ROW }, { HomeSettings.rest = HomeRest.DIAMONDS }))
        // r-combat-anim-off (the user on batch2): in a fight the controller grows (today's) or keeps its size and place
        // movable Home phase 3: "Top screen" keeps the rest size here and shows the controls on the game screen (D1: opt-in)
        y = row(c, y + GAP, "Combat layout", listOf("In a fight the controller grows, keeps its size, or moves to the top screen."),
            listOf("Grow", "Same size", "Top screen"), HomeLayout.FightBand.values().indexOf(HomeSettings.fightBand),
            listOf({ HomeSettings.fightBand = HomeLayout.FightBand.GROW }, { HomeSettings.fightBand = HomeLayout.FightBand.SAME },
                { HomeSettings.fightBand = HomeLayout.FightBand.TOP }))
        // the user's ruling 2026-11-23: with Top screen, where the cast bar and the swing timer go in the fight (feat/top-castbar, the
        // user 2026-11-24: Top screen = our own bar above the HUD in the takeover, the swing with it; other casts stay on this screen)
        if (HomeSettings.fightBand == HomeLayout.FightBand.TOP)
            y = row(c, y + GAP, "Cast bar in fights", listOf("With the controller on top: the cast bar and swing timer in fights.",
                "Top screen puts both above your HUD. Other casts stay here."),
                listOf("Bottom screen", "Top screen"), HomeLayout.FightCast.values().indexOf(HomeSettings.fightCast),
                listOf({ HomeSettings.fightCast = HomeLayout.FightCast.BOTTOM }, { HomeSettings.fightCast = HomeLayout.FightCast.TOP }))
        // feat/app-wings: with Top screen, who draws the top half (the app's layer, or the add-on's Wings as before)
        if (HomeSettings.fightBand == HomeLayout.FightBand.TOP)
            y = row(c, y + GAP, "Top bar drawn by", listOf("With the controller on top: who draws it on the game screen.",
                "App matches this screen and slides as one. Game add-on is the old look."),
                WingsHandoff.WORDS, WingsHandoff.By.values().indexOf(HomeSettings.wingsBy),
                listOf({ HomeSettings.wingsBy = WingsHandoff.By.APP }, { HomeSettings.wingsBy = WingsHandoff.By.ADDON }))
        // p-swing-timer: the swing line under the controller in a fight (batch 12: the cast bar is not this setting)
        y = row(c, y + GAP, "Swing timer", listOf("The swing line under the controller in a fight. The cast bar stays."),
            listOf("On", "Off"), if (HomeSettings.swingTimer) 0 else 1,
            listOf({ HomeSettings.swingTimer = true }, { HomeSettings.swingTimer = false }))
        // f-class-radial: the game's own stance / pet bar placement, read only (no choices: DS Forever never changes it).
        // HIDDEN (test40, the user: "We need to hide the settings that don't do anything for now: the stance bar override and possess bar
        // override"): not offered; GameBars still reads both (the form bars read the stance one), and SHOW_GAME_BARS brings them back
        if (SHOW_GAME_BARS) GameBars.stance?.let { v ->
            y = row(c, y + GAP, GameBars.stanceTitle ?: "Stance bar", listOf("$v. Change it in the game's Controller settings."),
                emptyList(), -1, null)
        }
        if (SHOW_GAME_BARS) GameBars.pet?.let { v ->
            y = row(c, y + GAP, GameBars.petTitle ?: "Pet bar", listOf("$v. Change it in the game's Controller settings."),
                emptyList(), -1, null)
        }
        // GitHub #43 cb3: the tap-to-cast bar's place, its own group (Settings > Bottom screen > Tap-to-cast bar): Off (the default),
        // Left (under the chat), Right (under the minimap), Both
        val sides = CastStripModel.Side.values()
        y = row(c, y + GAP, "Tap-to-cast bar", listOf("Eight spells, one tap each."),
            sides.map { it.label }, sides.indexOf(HomeSettings.castBarSide), sides.map { sd -> { HomeSettings.castBarSide = sd } })
        // the bar in a fight (the user 2026-11-13: "a settings toggle to make them Hide/stay in combat"): Hide (the default) / Stay
        val modes = CastStripModel.Combat.values()
        y = row(c, y + GAP, "Show in combat", listOf("Off: the bar slides away in a fight."),     // cb14 (D5b)
            modes.map { it.label }, modes.indexOf(HomeSettings.castBarCombat), modes.map { m -> { HomeSettings.castBarCombat = m } })
        // MORE BARS (issue 653; the user's pick 2026-12-15, "Edit Home + Settings"): up to two more bars; place them in Edit Home. Not
        // switchable (acts null) while the add-on has no bars 2 and 3 (the castbar document's xl)
        val xl = CastStripModel.Live.bar?.xl == true
        // (resume of 653: a placed bar Home has no room for is named here - bar 1 has no note of its own outside Edit Home)
        val noRoom = if (xl && HomeSettings.moreBars > 0) HomeSettings.xNoRoom?.invoke().orEmpty() else emptySet()
        y = row(c, y + GAP, HomeWidgetMenus.MORE_BARS_LABEL, listOf(HomeWidgetMenus.moreBarsLine(xl, noRoom)),
            HomeWidgetMenus.MORE_BARS_WORDS, HomeSettings.moreBars,
            if (xl) HomeWidgetMenus.MORE_BARS_WORDS.indices.map { n -> { HomeSettings.moreBars = n } } else null)
        // the focused quest's place (the user 2026-10-09): over the minimap (today's) or at the top of the chat
        y = row(c, y + GAP, "Focused quest", listOf("Where Home shows the quest you focus. Tap it to fold it."),
            // the user 2026-10-09: "Above Chat" first; the default stays Above Minimap
            listOf("Above Chat", "Above Minimap"), if (HomeSettings.questOverMap) 1 else 0,
            listOf({ HomeSettings.questOverMap = false }, { HomeSettings.questOverMap = true }))
        // issue 762: the clock block's size
        y = row(c, y + GAP, "Clock size", listOf("The clock, gold and the row under it."), BottomTiles.CLOCK_SIZE_WORDS, if (HomeSettings.clockLarge) 1 else 0,
            listOf({ HomeSettings.clockLarge = false }, { HomeSettings.clockLarge = true }))
        // THE CLOCK EXTRAS (the user's picks 2026-11-13): one On / Off row each, in the row under the clock on Home (the ZL / ZR spot)
        y = row(c, y + GAP, "Hearthstone", listOf("In the row under the clock."), listOf("On", "Off"), if (HomeSettings.clockHearth) 0 else 1,
            listOf({ HomeSettings.clockHearth = true }, { HomeSettings.clockHearth = false }))
        y = row(c, y + GAP, "Class teleport", listOf("In the row under the clock, once known."), listOf("On", "Off"), if (HomeSettings.clockTeleport) 0 else 1,
            listOf({ HomeSettings.clockTeleport = true }, { HomeSettings.clockTeleport = false }))
        y = row(c, y + GAP, "Gold", listOf("Total gold under the battery."), listOf("On", "Off"), if (HomeSettings.clockGold) 0 else 1,
            listOf({ HomeSettings.clockGold = true }, { HomeSettings.clockGold = false }))
        y = row(c, y + GAP, "Free bag slots", listOf("In the row under the clock."), listOf("On", "Off"), if (HomeSettings.clockBags) 0 else 1,
            listOf({ HomeSettings.clockBags = true }, { HomeSettings.clockBags = false }))
        y = row(c, y + GAP, "Ammo", listOf("In the row under the clock."), listOf("On", "Off"), if (HomeSettings.clockAmmo) 0 else 1,
            listOf({ HomeSettings.clockAmmo = true }, { HomeSettings.clockAmmo = false }))
        y = row(c, y + GAP, "Pet happiness", listOf("In the row under the clock, with a hunter's pet."), listOf("On", "Off"),
            if (HomeSettings.clockPet) 0 else 1, listOf({ HomeSettings.clockPet = true }, { HomeSettings.clockPet = false }))
        // START ATTACK ON CAST (Spells' m13): Off / On, from the add-on's word (null = an older add-on: no row); its notes under it
        HomeAttackSwitch.state?.let { s ->
            y = row(c, y + GAP, "Start the attack when a spell is cast",
                // PAUSED (the add-on's m40; the user 2026-10-13): greyed out, nothing lit, not switchable, "coming back later"
                if (s.paused) listOf("Coming back later.") else listOf("Harmful spells on your controller also start your attack.") + HomeAttackWords.notes(s),
                listOf("Off", "On"), if (s.paused) -1 else if (s.on) 1 else 0,
                if (s.paused) null else listOf({ HomeAttackSwitch.turn(context, false) }, { HomeAttackSwitch.turn(context, true) }))
        }
        // THE DS WOW TOOLBAR (Spells' place / remove; null = an older add-on: no row): Off / On, the CHOICE (want)
        dpadState()?.let { d ->
            val subs = if (d.colOn == null) listOf("Needs the newer Spells add-on")
                else listOf("The plain D-pad opens the map, chat, the bar and the radial.", "Off: your own D-pad slots.")
            y = row(c, y + GAP, "DS WoW toolbar", subs, listOf("Off", "On"), if (d.want == true) 1 else 0,
                if (d.colOn == null) null
                else listOf({ if (d.want == true) onDpad(false) }, { if (d.want != true) onDpad(true) }))
            // HOLD TO TALK (the user, 2026-11-16, HoldTalk): under the toolbar while it is on; "On release" only while it is On
            if (d.want == true && d.colOn != null) {
                val who = talkWho()
                y = row(c, y + GAP, TALK_ROW, listOf(if (HoldTalk.chatArrowRight(d.dirs)) "Hold D-pad Right to talk." else "Hold D-pad Left to talk."), listOf("Off", "On"), if (HomeSettings.holdTalk(who)) 1 else 0,
                    if (who == null) null else listOf({ HomeSettings.setHoldTalk(who, false) }, { HomeSettings.setHoldTalk(who, true) }))
                if (HomeSettings.holdTalk(who)) y = row(c, y + GAP, RELEASE_ROW, listOf("To the last chat you used."),
                    listOf(HoldTalk.SHOW_SENDS, "Send now"), if (HomeSettings.talkSendNow(who)) 1 else 0,
                    listOf({ HomeSettings.setTalkSendNow(who, false) }, { HomeSettings.setTalkSendNow(who, true) }))
            }
            // the radial's way moved to Settings' Controller section: TWO settings for every wheel (Wheels: open / Wheels: pick)
        }
        return if (drawn == 0) 0f else y + 10f
    }

    /** rows drawn by the last [lay] (the first one stands at [TOP], each next one [GAP] below the last) */
    private var drawn = 0

    /** this section has rows to draw now (the room hides a group whose parts have none) */
    fun hasContent(): Boolean = rowLabels().isNotEmpty()

    /** the row labels this section draws now (the room's tests) */
    fun rowLabels(): List<String> { lay(null); return labelsNow.toList() }
    private val labelsNow = ArrayList<String>()

    /** one raised row at [top]: [label], [subs] (one line each), [choices] on the right with [sel] lit; [acts] null = not switchable */
    private fun row(c: Canvas?, top0: Float, label: String, subs: List<String>, choices: List<String>, sel: Int,
                    acts: List<() -> Unit>?): Float {
        if (only?.invoke(label) == false) return if (drawn == 0) TOP else top0 - GAP     // not this section's: no room taken
        // the callers add GAP before every row but the first; the first one DRAWN stands at TOP
        val top = if (drawn == 0) TOP else top0
        drawn++
        labelsNow.add(label)
        val h = maxOf(ROW, 75f + (subs.size - 1) * SUB_H + 21f)
        val box = RectF(16f, top, width - 16f, top + h)
        if (c != null) { pRow.color = Theme.raised; c.drawRoundRect(box, 8f, 8f, pRow); rowHits.add(RectF(box) to label) }
        pBtn.textSize = SEG_TEXT
        var segW = SEG_MIN_W
        for (t in choices) segW = maxOf(segW, pBtn.measureText(t) + SEG_PAD)
        val right = box.right - 16f
        val left = right - segW * choices.size
        for ((k, t) in choices.withIndex()) {
            val hit = RectF(left + k * segW, box.top, left + (k + 1) * segW, box.bottom)
            val cy = box.top + ROW_H_DRAWN / 2f
            if (c != null) UiKit.choice(c, RectF(hit.left + 2f, cy - 40f, hit.right - 2f, cy + 40f), t, k == sel,
                enabled = acts != null, textSize = SEG_TEXT)
            acts?.getOrNull(k)?.let { boxes.add(hit to it) }
        }
        c?.drawText(Tr.t(label), box.left + 22f, box.top + 41f, pLabel)
        for ((i, line) in subs.withIndex()) c?.drawText(Tr.t(fit(pSub, line, left - 20f - (box.left + 22f))), box.left + 22f, box.top + 75f + i * SUB_H, pSub)
        return box.bottom
    }

    /** [s] cut to [maxW] px with an ellipsis, or unchanged when it fits (SettingsView's rule) */
    private fun fit(p: Paint, s: String, maxW: Float): String {
        if (p.measureText(s) <= maxW) return s
        val n = p.breakText(s, true, (maxW - p.measureText("…")).coerceAtLeast(0f), null)
        return s.substring(0, n).trimEnd() + "…"
    }

    /** the controller's targets (Home's Settings cursor, LATER item 5): every choice in view */
    fun focusTargets(): List<RectF> = boxes.map { RectF(it.first) }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y }
            MotionEvent.ACTION_UP -> {
                if (abs(e.x - downX) > SLOP || abs(e.y - downY) > SLOP) return true
                boxes.firstOrNull { it.first.contains(e.x, e.y) }?.let { it.second(); invalidate() }
            }
        }
        return true
    }

    companion object {
        /** hold to talk's rows (HoldTalk; SettingsTabs' Home section lists them) */
        const val TALK_ROW = "Hold to talk"
        const val RELEASE_ROW = "On release"
        private const val TOP = 8f              // the first row's top (the room's folding heading stands above the section)
        private const val ROW = 112f            // a row's height: the 48 dp touch floor (each choice's touch area is the whole row)
        private const val ROW_H_DRAWN = 96f     // where the compact buttons sit: centred as on the page's 96 px rows
        private const val GAP = 10f             // between rows, as on the page
        private const val SUB_H = 28f
        private const val SEG_TEXT = 24f        // the page's segment text (SettingsView)
        private const val SEG_PAD = 36f
        private const val SEG_MIN_W = 120f
        private const val SLOP = 16f
    }
}

/**
 * HOME'S QUEST CARD SIZES (r1556; the user, 2026-12-02: "give me a 3rd option to make it be able to only show the quest name"; the pick
 * "Tap cycles all 3"): [FULL] = every objective, [LINE] = the title row and its one kept line (ps7's minimized, UiKit.keptLine),
 * [NAME] = the title row only. Since the merge into ONE S / M / L setting (2026-12-03) this is the card's LOOK and the old fold's stored
 * value ([stored]: read to migrate a record that never chose a size, [homeSize]); the merge lost the name look, and fix/card-three-looks
 * (2026-12-06) brought the tap's three looks back as each page's own (HomeLayout.cardLook, [homeLook], [tap]), L kept. Pure.
 */
enum class QuestCardSize(val word: String) {
    FULL("Full"), LINE("One line"), NAME("Name");

    /** UiKit.questCard / questCardHeight's collapsed and keepLine for this size at rest */
    val collapsed: Boolean get() = this != FULL
    val keepLine: Boolean get() = this == LINE
    /** the card's tap on Home (fix/card-three-looks): the name -> one line -> all details -> the name */
    val next: QuestCardSize get() = when (this) { NAME -> LINE; LINE -> FULL; FULL -> NAME }

    /**
     * How the card DRAWS in a box [h] tall while it is this size (the box eases between the sizes' heights): [lineH] = the one line
     * size's height, [nameH] = the name size's. A box taller than this size's own height is still shrinking (or the card growing into a
     * bigger size draws that size): the bigger look, its extra lines fading with the room they have (UiKit's lineAlpha), so no half line
     * peeks. At rest each size draws its own look (the name size never its one line: the kit's fade would leave a ghost of it)
     */
    fun look(h: Float, lineH: Float, nameH: Float): QuestCardSize = when (this) {
        FULL -> FULL
        LINE -> if (h <= lineH + 0.5f) LINE else FULL
        NAME -> if (h <= nameH + 0.5f) NAME else if (h <= lineH + 0.5f) LINE else FULL
    }

    companion object {
        /** the stored size: "questSize" when it is a size, else the old fold ([oldMin] true = today's one line size, else full) */
        fun stored(name: String?, oldMin: Boolean): QuestCardSize =
            values().firstOrNull { it.name == name } ?: if (oldMin) LINE else FULL

        /**
         * ONE S / M / L SETTING (the user's pick 2026-12-03: "One S / M / L setting" - Size and the old tap fold merged): the card's size
         * on Home from the page's [set] (HomeLayout.cardSize) and, while it was never chosen (null), the old fold [fold] (this enum, the
         * "questSize" / "questMin" prefs before the merge): folded (one line or the name) = S, full = M. A size once chosen stays
         */
        fun homeSize(set: HomeLayout.ModSize?, fold: QuestCardSize): HomeLayout.ModSize =
            set ?: if (fold == FULL) HomeLayout.ModSize.M else HomeLayout.ModSize.S
        /** the card's look at [size] with no look of its own: S = the name and its next step (the one line), M and L = every objective
         *  (a stored S / M reads as it looked before the three looks came back: [homeLook]) */
        fun shown(size: HomeLayout.ModSize): QuestCardSize = if (size == HomeLayout.ModSize.S) LINE else FULL
        /** the size a [look] is written beside (an older build reads the size alone): the name and the one line S, all details M */
        fun sizeOf(look: QuestCardSize): HomeLayout.ModSize = if (look == FULL) HomeLayout.ModSize.M else HomeLayout.ModSize.S

        /**
         * THE THREE LOOKS ON A TAP (fix/card-three-looks; the user, 2026-12-06: "it should have the 3 settings the no line single line or
         * all details on taps"): the card's look on Home from the page's size [size] (HomeLayout.cardSize), its tapped look [look]
         * (HomeLayout.cardLook) and the old fold [fold] (a page that never chose a size, [homeSize]). L = all details in the bigger type
         * (a tap keeps it). Otherwise the tapped look - while it still fits the size beside it (the name or the one line at S, all details
         * at M: Edit Home's size row moves the size alone, so S from all details is the one line, M is all details, and S again finds a
         * kept name); with no look (every record before this): the size's own ([shown]: a stored S the one line, M all details)
         */
        fun homeLook(size: HomeLayout.ModSize?, look: QuestCardSize?, fold: QuestCardSize): QuestCardSize {
            val z = homeSize(size, fold)
            if (z == HomeLayout.ModSize.L) return FULL
            return look?.takeIf { sizeOf(it) == z } ?: shown(z)
        }
        /** [homeLook] of tab page [page] */
        fun homeLook(page: HomeLayout, fold: QuestCardSize): QuestCardSize = homeLook(page.cardSize, page.cardLook, fold)
        /** L's bigger type over Home's own scale (UiKit.CARD_HOME_SCALE) */
        const val L_TYPE = 1.2f
        /** the card's type scale on Home at [size] */
        fun scale(size: HomeLayout.ModSize): Float = UiKit.CARD_HOME_SCALE * (if (size == HomeLayout.ModSize.L) L_TYPE else 1f)
        /** the card's tap on Home on tab page [page]: the next look ([next]: the name -> one line -> all details -> the name), written as
         *  the page's look and the size beside it ([sizeOf]); at L the page as it is (a picked L is kept: only Edit Home changes it) */
        fun tap(page: HomeLayout, fold: QuestCardSize): HomeLayout {
            if (homeSize(page.cardSize, fold) == HomeLayout.ModSize.L) return page
            val to = homeLook(page, fold).next
            return page.copy(cardSize = sizeOf(to), cardLook = to)
        }
    }
}

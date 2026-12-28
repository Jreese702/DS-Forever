package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/*
 * HOME: THE LOGIC, WITHOUT THE LOOK (home session). The page the bottom screen rests on when no game
 * window is open. The user decided the behaviour on 2026-09-28 (AGENT_LOG, the "Home:" entries); the
 * look comes from UI Art's build spec and lives in HomeView, not here.
 *
 *   REST          the controller bars on top (one thin row, or the diamonds: the user's toggle);
 *                 the left column split EQUALLY between the tracked quests and the chat; the
 *                 minimap fills the right.
 *   FULL SCREEN   a tap on the chat, on the minimap or on the bars opens that module full
 *                 screen, with no bar on top; the HOME button (showing B) goes back (user,
 *                 2026-09-29 15:08). A tap on the quest list outside its rows opens the Quests
 *                 ROOM (user, 09-28 20:35).
 *   AFTER A FIGHT the page comes back at once (user, 20:35: "At once"; HomeCombat's leave delay 0).
 *   COMBAT        entering combat, the bars take over (the row unfolds into the diamonds, the rest
 *                 shrinks to the bottom corners); leaving it, the page comes back as it was.
 *   FOCUS         a disc beside each tracked quest makes it the focused quest: one tap on the tap
 *                 pad's `focus` row (quests session). The disc of the focused quest does nothing.
 *
 * Pure Kotlin + org.json on purpose (no android.*), so tools/home_test runs this very file off the
 * device against the org.json test double. Times are passed in, never read from a clock here.
 */

/** what can open full screen ON Home; the quest list opens the Quests room instead (user, 20:35) */
enum class HomeModule { CHAT, MAP, BARS }

/**
 * How the controller bars stand on Home OUT of combat (user, 2026-09-29 15:15: "I really hate the homescreen layout when not in
 * combat, I want a toggle for the daimond button layout"): ROW = the thin row (the first design), DIAMONDS = the diamonds as in
 * the combat takeover. In combat it is always the takeover.
 */
enum class HomeRest { ROW, DIAMONDS }

/** what the page shows now; HomeView lays itself out from this and animates between two of them */
data class HomeScreen(val rest: HomeRest, val full: HomeModule?, val takeover: Boolean)

/**
 * The states and the taps that move between them. Every tap returns true when the screen changed.
 * The quests and the chat share the left column in an EQUAL split (user, 15:15: "the quests and chat should be an equal
 * split I think instead of expanding"; this replaces the trade of 09-28 18:55), so there is no swap any more.
 */
class HomeFlow {
    var rest = HomeRest.ROW
        private set
    var full: HomeModule? = null
        private set
    var takeover = false
        private set

    val screen get() = HomeScreen(rest, full, takeover)

    /** arriving on Home from another room: nothing open */
    fun land(): Boolean = close()

    /** the strip's HOME disc while Home already shows: back from a full-screen module */
    fun homeDisc(): Boolean = close()

    /** the chat was tapped: it opens full screen. (The quest list opens the Quests ROOM: the view's business.) */
    fun tapChat(): Boolean = open(HomeModule.CHAT)
    fun tapMap(): Boolean = open(HomeModule.MAP)
    fun tapBars(): Boolean = open(HomeModule.BARS)

    /** back from a full-screen module */
    fun close(): Boolean {
        // combat-touch (the user, 2026-11-13: "I JUST WANT TOUCHING IT OR CHAT or any of the rooms and elements TO BEHAVE THAT SAME
        // WAY"): no fight refusal here any more; arriving Home or the disc closes a module in a fight as out of one
        if (full == null) return false
        full = null
        return true
    }

    /** the toggle between the thin row and the diamonds out of combat (a setting; where it lives is the user's to choose) */
    fun setRest(r: HomeRest): Boolean {
        if (r == rest) return false
        rest = r
        return true
    }

    /**
     * The combat takeover on or off, from [HomeCombat.shown]. It covers whatever was on screen and
     * gives it back unchanged, a full-screen module included (one open BEFORE the pull). It no longer freezes the page's taps
     * (combat-touch, 2026-11-13, replacing "the layout is fixed until the fight is over"): a touch on a module first shrinks it
     * as B does ([HomeTouch.open]), and it never comes back over a module the player opened during the fight ([HomeTouch.takeover]).
     */
    fun combat(on: Boolean): Boolean {
        if (on == takeover) return false
        takeover = on
        return true
    }

    private fun open(m: HomeModule): Boolean {
        if (takeover || full != null) return false
        full = m
        return true
    }
}

/**
 * TOUCH IN A FIGHT = TOUCH OUT OF ONE (combat-touch; the user, 2026-11-13: "When in combat sometimes I touch the map to open it and
 * see, but it won't open and I have to press B to get to it. I JUST WANT TOUCHING IT OR CHAT or any of the rooms and elements TO
 * BEHAVE THAT SAME WAY"). Home's module taps were refused while the fight's takeover showed; only B shrank it. Pure.
 */
object HomeTouch {
    /**
     * A touch (or the D-pad's map word) on module [m]: the first touch counts. In the takeover it first makes B's own change
     * ([HomeGrow.minimize], then the takeover off: no taps, nothing secure; the guest hold and PadOwnerSync's ENTER follow from the
     * layout as after B), without B's grace or trigger checks (those guard a FIGHT BUTTON; a finger on the bottom screen never is).
     * A module the takeover was covering shows again. True = something changed.
     * [keepGrow] (In fights = Top screen live: [TopCombatBar.touchKeepsGrow], the review of 11-22 kept by the 11-23 B rule): the grow is
     * NOT minimized - a finger never reaches the add-on's give-back, so its Wings stay on the top screen and the module only covers the
     * page; closed, the takeover comes straight back ([takeover]: the opened-in-fight mark lapses with the module) and the band slides
     * back above the page instead of sitting at its rest box (with a red reminder) under the Wings. (B does minimize: the add-on's own
     * secure B gives the Wings back at the same press.)
     */
    fun open(flow: HomeFlow, grow: HomeGrow, m: HomeModule, now: Long, keepGrow: Boolean = false): Boolean {
        var changed = false
        if (flow.takeover) {
            if (!keepGrow) grow.minimize(now)
            changed = flow.combat(false)
        }
        val opened = when (m) {
            HomeModule.CHAT -> flow.tapChat()
            HomeModule.MAP -> flow.tapMap()
            HomeModule.BARS -> flow.tapBars()
        }
        return opened || changed
    }

    /** whether the takeover should show: the grow's word, never with Party mode on (v17), never over a module opened in the fight */
    fun takeover(growShown: Boolean, partyOn: Boolean, full: HomeModule?, openedInFight: Boolean): Boolean =
        growShown && !partyOn && !(openedInFight && full != null)

    /** the opened-in-a-fight mark: set by a touch's open while fighting, kept while that module is open and the fight runs */
    fun keepOpened(openedInFight: Boolean, full: HomeModule?, fighting: Boolean): Boolean =
        openedInFight && full != null && fighting
}

/**
 * IS THE PLAYER IN COMBAT, for the takeover. Read-only, from documents the app already receives
 * (checked 2026-09-28, AGENT_LOG "Home: read-only check"):
 *   - quests doc `cb`   = UnitAffectingCombat("player"), sent on PLAYER_REGEN_* after a 0.25 s coalesce;
 *   - full doc `actionbar.hudS.c` = InCombatLockdown(), read at least a frame after the event.
 * NEVER `hub.combat` or the legacy `actionbar.combat`: both are read inside PLAYER_REGEN_DISABLED,
 * before the lockdown starts, so they miss the start of a fight for up to 15 s. Never `hudS.aa`
 * (auto-attack).
 *
 * LATEST WINS, not OR: an OR would hold the takeover until the slowest source says false.
 * ONLY CURRENT DOCUMENTS count (InputGate's verdict): at start LogTail replays hours of backlog,
 * and an old `cb = true` in it must not start a takeover.
 * STALE = OUT: every source is re-sent on the 15 s heartbeat, so a takeover with no current word
 * for [staleMs] lapses; the page must never be stuck behind the diamonds because the log stalled.
 * [leaveDelayMs] keeps the takeover up a little after the fight, so it does not bounce between
 * pulls (the user has not ruled on this; 0 = none).
 */
class HomeCombat(
    private val staleMs: Long = 20_000L,
    private val leaveDelayMs: Long = 0L,
) {
    private var raw = false
    private var heardAt = -1L
    private var offAt = -1L

    /** a current or replayed document said [inCombat] at [now] */
    fun note(inCombat: Boolean, current: Boolean, now: Long) {
        if (!current) return
        // the leave delay starts only for a fight that was still SHOWING: after a stale lapse the
        // page is already back, and the game's "over" must not bring the diamonds back for a moment
        if (raw && !inCombat && heardAt >= 0 && now - heardAt < staleMs) offAt = now
        raw = inCombat
        heardAt = now
    }

    /** the takeover should show at [now] */
    fun shown(now: Long): Boolean {
        if (heardAt < 0 || now - heardAt >= staleMs) return false
        if (raw) return true
        return offAt >= 0 && now - offAt < leaveDelayMs
    }

    companion object {
        /** the quests doc's word on combat; null when it says nothing (a secret value is dropped) */
        fun fromQuests(q: JSONObject): Boolean? = if (q.has("cb")) q.optBoolean("cb") else null

        /** a `full` envelope's word, from the controller bars' state part only */
        fun fromFull(msg: JSONObject): Boolean? {
            val s = msg.optJSONObject("actionbar")?.optJSONObject("hudS") ?: return null
            return if (s.has("c")) s.optBoolean("c") else null
        }
    }
}

/**
 * THE BIG CONTROLLER'S TRIGGER. It grows while the player's AUTO-ATTACK runs (user, 2026-09-29 16:46: "based on when I have
 * my start attack going, that way I can press B to make it minimize"): `aa` (the melee Attack, PLAYER_ENTER/LEAVE_COMBAT) or
 * `ar` (an auto-repeat: Auto Shot, Shoot, a wand), the controller bars' state part (cast session); AND while in COMBAT (17:17:
 * "entering combat should also make it expand, as before"): the quests doc's `cb` and the state part's `c`, latest wins.
 * A B press [minimize]s it back to the rest size until a NEW START of either (an auto-attack starting, a fight starting)
 * or until both are over. Minimized while the fight is on, the small controller wears a RED reminder ([red]; 17:17: "pressing
 * B and making it minimize while in Combat, should make the area around the controller have a Red Highlight until exiting
 * combat"). Each word counts only from a current document; quiet for [staleMs] = off.
 */
class HomeGrow(staleMs: Long = 20_000L) {
    private val attack = HomeCombat(staleMs)
    private val fight = HomeCombat(staleMs)
    private var attackWas = false                   // the last word of each, to see a START (false -> true)
    private var fightWas = false
    private var minimized = false
    private var combatOnly = false                  // Combat bars start = Only in combat: the auto-attack's word is no start
    private var attackSaid = false                  // the auto-attack's last word as the game said it, and when
    private var attackAt = -1L
    private var armed = false                       // Top screen live: the router's own switch (the padmap's `fight`, the Wings' word)

    /** a document said the auto-attack is [on] at [now] */
    fun noteAttack(on: Boolean, current: Boolean, now: Long) {
        if (!current) return
        // Only in combat, and IN a fight: the attack starting again after B shrank the controller is the add-on's re-arm (A / X / Y cast
        // the In combat spells again), so it grows back as with When you attack. Out of a fight the word stays no start
        if (combatOnly && on && !attackSaid && fight.shown(now)) minimized = false
        attackSaid = on; attackAt = now
        attackWord(on && !combatOnly, now)
    }

    private fun attackWord(on: Boolean, now: Long) {
        if (on && !attackWas) minimized = false     // an auto-attack STARTS (a new target): the controller grows again
        attackWas = on
        attack.note(on, true, now)
    }

    /**
     * COMBAT BARS START (PadMap m252, issue 757; the owner's pick 2026-12-23: "It covers every bar at once, so the picture always matches
     * what a press casts"): with Only in combat ([only]) the add-on's switch waits for the game's combat, so the auto-attack's word grows
     * nothing here either. A change during a running attack counts at once: the last word (while it is not stale) is taken again.
     * [switched] = the add-on's own switch now (the padmap's `fight`): back to When you attack with an attack the add-on no longer counts,
     * the grow stays down as after a let-go. -> true when the setting changed
     */
    fun noteStart(only: Boolean, switched: Boolean, now: Long): Boolean {
        if (only == combatOnly) return false
        combatOnly = only
        if (attackAt < 0) return true
        attackWord(attackSaid && !only, attackAt)   // (its own time: a stale word stays stale)
        if (!only && attackSaid && !switched) minimize(now)
        return true
    }

    /** a document said the player is in combat ([on]) at [now] */
    fun noteFight(on: Boolean, current: Boolean, now: Long) {
        if (!current) return
        if (on && !fightWas) minimized = false      // a fight STARTS
        fightWas = on
        fight.note(on, current, now)
    }

    private fun on(now: Long) = attack.shown(now) || fight.shown(now) || armed

    /**
     * THE WINGS' OWN START (In fights = Top screen, ActionBar nbar17; the user, 2026-11-23, testing 1523: "It also looks like the top
     * slides out faster than the bottom slides up"): the Wings rise on the router's switch (the padmap's `fight`: a harmful press on a
     * hostile target, PadMap's fightSw), the band only on an auto-attack / auto-repeat / combat word - for a caster that is the cast
     * landing, 1.5-3 s after the Wings were up. With Top screen live (and not Party mode: its fights only) the switch is a THIRD start:
     * on (0 -> 1) the grow shows as at a new start; off (1 -> 0) it no longer holds it (B / the give-back; the fight's own word still
     * does). [on] = live && the switch. -> true when it changed
     */
    fun noteArmed(on: Boolean): Boolean {
        if (on == armed) return false
        if (on) minimized = false                   // a new start (as the router's re-arm)
        armed = on
        return true
    }

    /** B while the big controller shows: shrink it until the next start. False when there was nothing to shrink. */
    fun minimize(now: Long): Boolean {
        if (minimized || !on(now)) return false
        minimized = true
        return true
    }

    /**
     * THE ADD-ON RE-ARMED (In fights = Top screen, the user's 11-23 B rule): after B shrank it mid-fight, the game's router armed its
     * buttons again on a harmful press that started no auto-attack (a caster's next spell: no `aa` start the app could see) - the
     * padmap's `fight` 0 -> 1. The grow shows again as at a new start; false when nothing was minimized
     */
    fun rearm(): Boolean {
        if (!minimized) return false
        minimized = false
        return true
    }

    /** the big controller should show at [now] */
    fun shown(now: Long): Boolean {
        val on = on(now)
        if (!on) minimized = false                  // nothing runs any more: nothing stays minimized
        return on && !minimized
    }

    /** the red reminder around the small controller: B shrank it and the fight is still on */
    fun red(now: Long): Boolean = minimized && fight.shown(now)

    /** the fight word alone (quests cb / hudS.c, current, not stale): B's give-back of A / X / Y is for out of a fight only */
    fun fighting(now: Long): Boolean = fight.shown(now)

    companion object {
        /** a `full` envelope's word on the auto-attack, from the controller bars' state part; null when it says nothing */
        fun fromFull(msg: JSONObject): Boolean? {
            val s = msg.optJSONObject("actionbar")?.optJSONObject("hudS") ?: return null
            if (!s.has("aa") && !s.has("ar")) return null
            return s.optBoolean("aa", false) || s.optBoolean("ar", false)
        }
    }
}

/**
 * B BOUND OUT OF COMBAT, ONE RULE EVERYWHERE (a player's report on 1.0.61: "controller room allows assigning a button to B in combat mode
 * which clashes with exiting combat mode"; the user's pick 2026-12-19 "Quick bugs: 733 + 723 + 725"). With an In combat binding on B the
 * add-on's router KEEPS the bare B whenever its fight switch is on (PadMap m232: a tap casts the binding, a hold - or a double tap, m242 -
 * is Back; the user's ruling, unchanged): in a fight AND out of combat with an attack armed ("wc-pre"). Home's own B only knew the fight
 * half ([HomeFightFace.bRef] also needs the game's `combat`), so out of combat with Home grown every B key-down shrank Home and tapped the
 * give-back cell while the same tap cast B's spell - the tap sometimes left combat mode and sometimes did not. Now Home reads the add-on's
 * keep the same way ([kept]) and, out of a fight, follows the add-on's own give-back / re-arm ([edge]: the padmap's `fight` 1 -> 0 / 0 -> 1)
 * instead of acting on the tap.
 */
object HomeBKeep {
    /**
     * The add-on keeps the bare B now: the router's switch on with nothing given back (the padmap's `fight`), Combat controls on, nothing
     * aside, B carried by the router (in the game's fight always; out of it while the router holds a face - the faces it armed: PadMap's
     * R.bbound, its `face.gbFight`, carries B on the same rule) and B has its In combat binding
     */
    fun kept(map: PadMapModel.Map?): Boolean = map != null && map.fight && map.faceCc != false && map.dpad?.aside == null &&
        (map.combat || map.faceArmed.isNotEmpty()) && PadMapModel.slot(map, 1, HomeFightFace.B_POS)?.fight != null

    /**
     * issue 765, B AFTER A ROOM (the user's pick 2026-12-26 "Short pause"; PadMap m255): B closed a room in a fight at [leftAt]. For
     * [FOLLOW_MS] Home's own B leaves the big controller alone and follows the add-on's switch, which ignores B for 1 s (m257): the picture and
     * the buttons never disagree
     */
    const val FOLLOW_MS = 4_000L
    fun follows(leftAt: Long, now: Long): Boolean = leftAt > 0L && now - leftAt in 0L until FOLLOW_MS

    /** what Home's grow does at a change of the add-on's switch ([was] -> [isNow]) */
    enum class Edge { NONE, MINIMIZE, REARM }

    /**
     * OUT OF A FIGHT only (the game's `combat` false and no current fight word: in a fight Home's B shrinks as it always has), the Grow
     * layout only (Top screen has its own sync, HomeView.topFightSync): the switch off (B's give-back, a hold or a double tap on a bound B,
     * or the add-on letting a stale attack go - PadMap m249) brings the big controller down; the switch on again (m21's re-arm: X or a
     * layer press on a living enemy) brings it back up, as at a new start. Nothing is sent: the app follows the add-on
     * issue 765 (the user's pick 2026-12-26 "Bring them back on a new target"): the way UP counts in a fight too - PadMap m254 re-arms when
     * a living enemy is targeted again, and the big controller comes back with the buttons (nothing to do when B had not shrunk it)
     */
    fun edge(was: Boolean, isNow: Boolean, combat: Boolean, fighting: Boolean, topLive: Boolean): Edge = when {
        topLive || was == isNow -> Edge.NONE
        was -> if (combat || fighting) Edge.NONE else Edge.MINIMIZE
        else -> Edge.REARM
    }

    /**
     * B's key-down on Home: true = Home waits (the add-on keeps B: [kept], or the fight's [HomeFightFace.bRef]) - with B's Back on a hold
     * Home's B acts at the hold's fire point, as the add-on's Back does; false = Home's B now (today's B). [dtOut]: out of a fight with
     * B's Back on a double tap Home does nothing at all on the press - the add-on's give-back edge ([edge]) is Home's word
     */
    fun waits(map: PadMapModel.Map?, triggerHeld: Boolean): Boolean =
        map != null && !triggerHeld && (HomeFightFace.bRef(map) != null || kept(map))

    fun dtOut(map: PadMapModel.Map?): Boolean = map != null && !map.combat && map.bBackDt && kept(map)
}

/**
 * ONE AURA of the player's, as the character session's `auras` document (a1) sends it. A field the game hides (in combat, or
 * under the game's aura lock) arrives as the kernel's SECRET sentinel and is null here: [hidden] then says the name is not
 * known, and Home draws a "?" for it.
 */
data class HomeAura(
    val id: Int,
    val name: String?,
    val icon: Int?,
    val stacks: Int,
    val spellId: Int?,
    /** seconds; 0 = no end */
    val duration: Double,
    /** seconds left when the document was sent; null = no end, or hidden */
    val left: Double?,
    /** Magic / Curse / Disease / Poison (the game colours a debuff's border by it) */
    val dispel: String?,
    val tip: List<String>,
    /** the aura's index for its filter (out of combat only): what a secure cancel would act on */
    val index: Int?,
    /** a weapon enchant (oil, poison, stone), shown first among the buffs */
    val enchant: Boolean = false,
    /** its column on the pad's `aurapick` row (character's a1 doc); null = not removable from here */
    val slot: Int? = null,
    /** AURA SHEET (a10): the game's own isFromPlayerOrPlayerPet - true = yours (or your pet's), false = from someone else, null = not
     *  said (an older add-on, or hidden by the game's aura lock) */
    val mine: Boolean? = null,
    /** AURA SHEET (a10): "food" (Well Fed, eating, drinking) or "flask" (flasks, phials), as the add-on tags it; null = neither */
    val kind: String? = null,
) {
    val hidden get() = name == null && !enchant
}

/** what a Remove press may do: send the PICK tap for [slot], or say why not */
sealed class AuraTap {
    data class Send(val slot: Int) : AuraTap()
    data class Refused(val why: String) : AuraTap()
}

/** what an `auraack` asks of Home: tap the (now armed) cancel cell, show a refusal, or nothing */
sealed class AuraAck {
    object Cancel : AuraAck()
    data class Note(val text: String) : AuraAck()
    object Idle : AuraAck()
}

/**
 * THE PLAYER'S BUFFS AND DEBUFFS for Home's small map (user, 17:30: buffs top-left, debuffs bottom-left, each in a faded
 * button that opens a list over the small map). Latest document wins; a replayed one only fills an empty model. [locked] =
 * the game hides what they are now (combat). Time left counts down from when the document came.
 * IN A FIGHT every aura display is HIDDEN ([fightHidden]; #558 / #476, the user 2026-11-19: "Just remove them during fights"; it
 * replaces 17:49's "The last list before the fight, greyed out"): the character session's a8 document says `hide` (or `combat`), and
 * [shownBuffs] / [shownDebuffs] are empty until a document without it - no frozen list, no estimate, no note. An aura lock outside a
 * fight (an encounter's) still shows the last open lists greyed ([greyed]). REMOVING a buff is out of combat only (17:49).
 */
class HomeAuras(private val staleMs: Long = 40_000L, private val pendingMs: Long = 8_000L) {
    var buffs: List<HomeAura> = emptyList(); private set
    var debuffs: List<HomeAura> = emptyList(); private set
    var locked = false; private set
    /** a fight is on: nothing of the auras is shown (a8 `hide`, or an older add-on's `combat`) */
    var fightHidden = false; private set
    /** the pad (rows `aurapick` / `auracancel`) as the auras doc publishes it */
    var pad: JSONObject? = null; private set
    private var openBuffs: List<HomeAura> = emptyList()      // the last lists seen while NOT locked
    private var openDebuffs: List<HomeAura> = emptyList()
    private var openAt = -1L
    private var heardAt = -1L
    private var pendingId: Int? = null
    private var pendingAt = 0L
    private var picked = false

    /** what the buttons and the list show: nothing in a fight; the live lists, or under an aura lock the last open ones */
    val shownBuffs get() = if (fightHidden) emptyList() else if (locked) openBuffs else buffs
    val shownDebuffs get() = if (fightHidden) emptyList() else if (locked) openDebuffs else debuffs
    /** the shown lists are the old ones from before the lock (never in a fight: nothing is shown then) */
    val greyed get() = locked && !fightHidden

    /** true when something a button or the list shows changed */
    fun update(msg: JSONObject, current: Boolean, now: Long): Boolean {
        if (!current && heardAt >= 0) return false
        val gameNow = msg.optDouble("now", Double.NaN)
        val e = parse(msg.optJSONArray("e"), gameNow, enchant = true)
        val b = e + parse(msg.optJSONArray("b"), gameNow, enchant = false)
        val d = parse(msg.optJSONArray("d"), gameNow, enchant = false)
        val lock = msg.optBoolean("lock", false)
        val fight = msg.optBoolean("hide", false) || msg.optBoolean("combat", false)
        msg.optJSONObject("pad")?.let { pad = it }
        heardAt = now
        if (!lock && !fight) { openBuffs = b; openDebuffs = d; openAt = now }
        // a buff being removed that is gone now: done (a fight's empty lists say nothing about it)
        if (!fight && pendingId != null && b.none { it.id == pendingId }) pendingId = null
        if (b == buffs && d == debuffs && lock == locked && fight == fightHidden) return false
        buffs = b; debuffs = d; locked = lock; fightHidden = fight
        return true
    }

    /**
     * The player pressed Remove on buff [id]. Out of combat only, a buff (never a debuff: the game has no cancel for them; never a
     * weapon enchant), with a published pad and a slot. On Send the caller taps `aurapick` [AuraTap.Send.slot] (no action: it ARMS
     * the cancel cell for 5 s); the cancel tap follows only on the pick's ok ([ack] -> [AuraAck.Cancel]), character's protocol.
     */
    fun remove(id: Int, live: Boolean, now: Long): AuraTap {
        if (!live || heardAt < 0) return AuraTap.Refused("The game is not connected")
        if (locked || fightHidden) return AuraTap.Refused("Out of combat only")
        if (pending(now) != null) return AuraTap.Refused("Still removing the last one")
        val a = buffs.firstOrNull { it.id == id } ?: return AuraTap.Refused("That buff is gone")
        if (a.enchant) return AuraTap.Refused("A weapon enchant cannot be removed here")
        val slot = a.slot ?: return AuraTap.Refused("The game has not published its tap pad")
        val rows = pad?.optJSONObject("rows")
        if (rows == null || !rows.has("aurapick") || !rows.has("auracancel")) return AuraTap.Refused("The game has not published its tap pad")
        pendingId = id; pendingAt = now; picked = false
        return AuraTap.Send(slot)
    }

    /** the buff whose removal is waiting on the game, or null */
    fun pending(now: Long): Int? = pendingId?.takeIf { now - pendingAt < pendingMs }

    /** the send failed on this side (the tap could not be made) */
    fun sendFailed() { pendingId = null; picked = false }

    /** true once when a removal waited too long (the caller says so) */
    fun expire(now: Long): Boolean {
        if (pendingId == null || now - pendingAt < pendingMs) return false
        pendingId = null; picked = false
        return true
    }

    /**
     * The addon's answer (`auraack`, character's a2). The pick's ok -> [AuraAck.Cancel]: tap `auracancel` 0 now (the cell stays
     * armed for `secs`, 5 s). A refusal of either -> its reason. The cancel's ok ends the wait (the next auras doc drops the buff).
     * An answer about another buff, or with nothing waiting, is ignored.
     */
    fun ack(msg: JSONObject, now: Long): AuraAck {
        if (msg.optString("type") != "auraack") return AuraAck.Idle
        val pend = pendingId ?: return AuraAck.Idle
        if (msg.has("id") && msg.optInt("id", -1) != pend) return AuraAck.Idle
        val ok = msg.optBoolean("ok", false)
        val why = msg.optString("why", "").ifEmpty { "The game refused" }
        return when (msg.optString("op")) {
            "pick" -> when {
                !ok -> { pendingId = null; picked = false; AuraAck.Note(why) }
                picked -> AuraAck.Idle                           // a repeated pick answer: the cancel is already on its way
                else -> { picked = true; pendingAt = now; AuraAck.Cancel }
            }
            "cancel" -> { pendingId = null; picked = false; if (ok) AuraAck.Idle else AuraAck.Note(why) }
            else -> AuraAck.Idle
        }
    }

    /** the document is recent enough to draw from */
    fun live(now: Long) = heardAt >= 0 && now - heardAt < staleMs

    /** seconds left of [a] at [now], or null (no end, hidden) */
    fun leftAt(a: HomeAura, now: Long): Double? = a.left?.let { maxOf(0.0, it - (now - heardAt) / 1000.0) }

    private fun parse(arr: JSONArray?, gameNow: Double, enchant: Boolean): List<HomeAura> {
        if (arr == null) return emptyList()
        val out = ArrayList<HomeAura>(arr.length())
        for (k in 0 until arr.length()) {
            val o = arr.optJSONObject(k) ?: continue
            val id = if (enchant) 100_000 + o.optInt("slot", k) else (field(o, "id") as? Number)?.toInt() ?: continue
            val exp = num(field(o, "exp"))
            val tip = o.optJSONArray("tip")?.let { t -> (0 until t.length()).mapNotNull { plain(t.optString(it)) } } ?: emptyList()
            out.add(HomeAura(
                id = id,
                name = plain(field(o, "n")),
                icon = num(field(o, "i"))?.toInt(),
                stacks = num(field(o, "s"))?.toInt() ?: 0,
                spellId = num(field(o, "sp"))?.toInt(),
                duration = num(field(o, "dur")) ?: 0.0,
                left = if (exp != null && !gameNow.isNaN()) maxOf(0.0, exp - gameNow) else null,
                dispel = plain(field(o, "t")),
                tip = tip,
                index = num(field(o, "x"))?.toInt(),
                enchant = enchant,
                slot = num(field(o, "slot"))?.toInt(),
                mine = field(o, "me") as? Boolean,
                kind = plain(field(o, "k")),
            ))
        }
        return out
    }

    private companion object {
        const val SECRET = "\u0001"
        fun plain(v: Any?): String? = (v as? String)?.takeIf { it.isNotEmpty() && it != SECRET }
        fun num(v: Any?): Double? = (v as? Number)?.toDouble()
        /** a field's raw value, or null when absent (has + get: works on Android's org.json and the test double alike) */
        fun field(o: JSONObject, k: String): Any? = if (o.has(k)) o.get(k) else null
    }
}

/** the difficulty colour of a quest, by the game's rule; HomeView maps it to the game's colours */
enum class QuestTier { TRIVIAL, STANDARD, DIFFICULT, VERY_DIFFICULT, IMPOSSIBLE, UNKNOWN }

data class HomeObjective(val text: String, val finished: Boolean)

data class HomeQuest(
    val id: Int,
    val title: String,
    val level: Int?,
    val tier: QuestTier,
    val objectives: List<HomeObjective>,
    val ready: Boolean,
    val failed: Boolean,
    val tracked: Boolean,
    val focused: Boolean,
    val slot: Int?,
) {
    /** the quest's title alone (test27, the user: "the Level number in front of the quests text is confusing, trim that"): the tier's colour keeps the difficulty */
    val heading get() = title

    /**
     * THE PROGRESS LINE (user, 19:30: the minimized quest shows its current objective progress at
     * minimum): the first unfinished objective as the game words it ("4/12 Vile Familiar slain"),
     * "Ready for turn-in" (the game's QUEST_WATCH_QUEST_READY), or "Failed".
     */
    val progress: String
        get() = when {
            failed -> "Failed"
            ready -> "Ready for turn-in"
            else -> objectives.firstOrNull { !it.finished }?.text ?: ""
        }

    /** open objectives after the first, for a "+N" */
    val moreOpen get() = (objectives.count { !it.finished } - 1).coerceAtLeast(0)
}

/** what a tap on a quest's focus disc does */
sealed class FocusTap {
    /** send ONE tap: column [slot] of the pad row `focus` */
    data class Send(val questId: Int, val slot: Int) : FocusTap()
    /** the disc of the quest that is already focused: nothing (user, via the tracking session, ~18:30) */
    object Already : FocusTap()
    /** nothing is sent; [why] is shown for a moment */
    data class Refused(val why: String) : FocusTap()
}

/**
 * THE FOCUS CHECK (fix/focus-latency, test50: quest 92860 was sent twice and never became the game's focus, and nothing said why).
 * After a focus pair goes out, the game's focus is read back from the add-on: its questack ("track": ok, or why not) and the next
 * quests document's `focus`. Not the wanted quest within [HomeQuests.CHECK_MS] (or a refusal) = it did not take: the pair goes again
 * BY QUEST ID, its column looked up afresh in the newest quests list (a stale column is the usual reason), at most
 * [HomeQuests.MAX_TRIES] sends in all. Focusing the same quest twice is harmless, so a retry can never do damage.
 */
sealed class FocusCheck {
    object Idle : FocusCheck()
    /** the game's focus is [questId], [ms] after the first send, at send number [tries] */
    data class Took(val questId: Int, val tries: Int, val ms: Long) : FocusCheck()
    /** send the pair again: column [slot] (from the newest list); retry number [n]; [gameFocus] the game's focus now (null none) */
    data class Retry(val questId: Int, val slot: Int, val n: Int, val gameFocus: Int?, val why: String) : FocusCheck()
    /** no more tries: [why] is the last thing heard (the add-on's answer, or the silence) */
    data class GaveUp(val questId: Int, val tries: Int, val gameFocus: Int?, val why: String) : FocusCheck()
}

/**
 * THE QUESTS PART OF HOME, from the `quests` doc (WowCompanionQuests). The doc is the WHOLE quest
 * log; TRACKED = has "watch" (the game's objective tracker), FOCUSED = "focus" (super-tracking, the
 * single quest with the on-screen waypoint). They are different things (AGENT_LOG 09-27 11:xx).
 * The list keeps the log's order and does not move when the focus changes.
 */
class HomeQuests(private val pendingMs: Long = 8_000L, private val freshMs: Long = 25_000L) {
    var tracked: List<HomeQuest> = emptyList()
        private set
    /** the log's quests the tracker does not show (the map module's Untracked tabs track them) */
    private var untracked: List<HomeQuest> = emptyList()
    /** the quest the strip and the combat takeover show; see [pickShown] */
    var shown: HomeQuest? = null
        private set
    var inCombat = false
        private set
    private var focusId: Int? = null
    /** fix/untrack-unfocus: the focused quest that left the tracker is no focus here ([UntrackFocus]) */
    private val untrackFocus = UntrackFocus()
    private var hasFocusRow = false
    private var pendingId: Int? = null
    private var pendingAt = 0L
    /** what the waiting tap asked for, as the questack names it: "track" (focus) or "unwatch" (untrack) */
    private var pendingOp = "track"
    private var currentAt = -1L
    // the focus check ([FocusCheck]): the quest a focus tap wants, its sends, and what the add-on said
    private var want: Int? = null
    private var wantTries = 0
    private var wantFirstAt = 0L
    private var wantSentAt = 0L
    private var wantWhy: String? = null
    private var wantFailedAt = 0L
    /** the picks a newer pick replaced while they waited: their own ok answer is not the newer one's failure */
    private val older = HashSet<Int>()
    private var docAt = -1L

    /**
     * A quests doc arrived at [now]; [current] is InputGate's verdict (written by the game moments
     * ago). A focus tap uses THIS doc's pad row and column, so it needs a current quests doc of its
     * own: the game-wide live gate can be true on the core's stream while the quests addon is not
     * loaded and the last quests doc is a replayed one, whose row numbers may belong to another
     * room today.
     */
    fun update(q: JSONObject, current: Boolean = false, now: Long = 0L) {
        if (current) { currentAt = now; docAt = now }
        val plv = if (q.has("plv")) q.optInt("plv") else null
        val triv = if (q.has("trivRange")) q.optInt("trivRange") else 5
        val all = ArrayList<HomeQuest>()
        val list = q.optJSONArray("list")
        if (list != null) for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            all.add(parse(o, plv, triv))
        }
        tracked = all.filter { it.tracked }
        untracked = all.filter { !it.tracked }
        val gameFocus = all.firstOrNull { it.focused }?.id ?: (if (q.has("focus")) q.optInt("focus") else null)
        // fix/untrack-unfocus (the user, 2026-11-30: "When untracking a quest it shiuld not remain focused."): a focus whose quest just
        // left the tracker is none (the add-on clears the game's too: Quests.lua q72)
        val kept = untrackFocus.focus(gameFocus ?: 0, tracked.mapTo(HashSet()) { it.id })
        focusId = if (gameFocus != null && gameFocus > 0 && kept == 0) null else gameFocus
        shown = pickShown(all)
        inCombat = q.optBoolean("cb")
        // Quests.lua q5 folded its rows (qpick + qact); QuestPad answers for either pad (quests' QuestPad.kt)
        hasFocusRow = QuestPad.cells(q.optJSONObject("pad"), QuestPad.Act.FOCUS, 0) != null
        // the game did it: a focus that is the focus now, an untrack whose quest left the tracker
        if (pendingId != null && pendingOp == "track" && pendingId == focusId) pendingId = null
        if (pendingId != null && pendingOp == "unwatch" && tracked.none { it.id == pendingId }) pendingId = null
        if (pendingId != null && pendingOp == "watch" && tracked.any { it.id == pendingId }) pendingId = null
        if (pendingId != null && pendingOp == "untrack" && focusId != pendingId) pendingId = null
    }

    /**
     * The focused quest, tracked or not. With no focus, the first tracked quest.
     * OPEN QUESTION for the user (not asked yet): what the strip shows when nothing is focused.
     */
    private fun pickShown(all: List<HomeQuest>): HomeQuest? =
        all.firstOrNull { it.focused && it.id == focusId } ?: all.firstOrNull { it.id == focusId } ?: tracked.firstOrNull()

    /** the app has no word from the game: it must not send; [live] comes from GameInput */
    fun tapDisc(questId: Int, live: Boolean, now: Long): FocusTap {
        // fix/untrack-unfocus (the user, 2026-11-30: "my game is struggling with focusing the quests that I am trying to focus"): the
        // game's focus picked BACK while a newer pick still waits is a pick (it was "already focused" and nothing went: the game ended
        // on the newer one)
        if (questId == focusId && (want == null || want == questId)) return FocusTap.Already
        val q = tracked.firstOrNull { it.id == questId } ?: return FocusTap.Refused("Not in your tracker any more")
        if (!live) return FocusTap.Refused("Waiting for the game")
        if (currentAt < 0 || now - currentAt >= freshMs) return FocusTap.Refused("Waiting for the game's quest list")
        // (no "In combat" here any more: SetSuperTrackedQuestID is an engine call the game allows in a fight - Quests.lua q13, the
        // user's SPEC_COMBAT item 4 - and the refusal held the default push and the Polestar sync back for their 30 s retry)
        // a waiting FOCUS does not hold a newer one back (test50: the app's default focus push, refused by the game, blocked the
        // player's own tap for the whole 8 s wait): the newer choice replaces it. Any other waiting action still does.
        val waiting = pending(now)
        if (waiting != null && (pendingOp != "track" || waiting == questId)) return FocusTap.Refused("Waiting for the game's answer")
        if (!hasFocusRow) return FocusTap.Refused("Focus is not on the tap pad yet")
        val slot = q.slot ?: return FocusTap.Refused("This quest has no tap column")
        pendingId = questId; pendingAt = now; pendingOp = "track"
        want?.let { if (it != questId) older.add(it) }  // its answer may still come: an older pick's, never this one's failure
        older.remove(questId)
        want = questId; wantTries = 1; wantFirstAt = now; wantSentAt = now; wantWhy = null; wantFailedAt = 0L
        return FocusTap.Send(questId, slot)
    }

    /**
     * THE FOCUS CHECK, after a document, an answer or a tick at [now] ([FocusCheck]). Took / GaveUp end the wait; Retry has
     * already counted its send (the caller taps its column; a failed send is [sendFailed]).
     */
    fun check(now: Long): FocusCheck {
        val w = want ?: return FocusCheck.Idle
        if (focusId == w) {
            endWant()
            return FocusCheck.Took(w, wantTries, now - wantFirstAt)
        }
        val refused = wantWhy != null
        if (!refused && now - wantSentAt < CHECK_MS) return FocusCheck.Idle
        // a refusal: the add-on sends a fresh quests list behind it (q48); the retry waits for it (a little), so the column is new
        if (refused && docAt < wantFailedAt && now - wantFailedAt < DOC_WAIT_MS) return FocusCheck.Idle
        val why = wantWhy ?: "no change ${now - wantSentAt} ms after the send"
        if (wantTries >= MAX_TRIES) { endWant(); return FocusCheck.GaveUp(w, wantTries, focusId, why) }
        val q = inLog(w) ?: run { endWant(); return FocusCheck.GaveUp(w, wantTries, focusId, "$why; not in the game's quest list any more") }
        val slot = q.slot ?: run { endWant(); return FocusCheck.GaveUp(w, wantTries, focusId, "$why; no tap column any more") }
        wantTries++; wantSentAt = now; wantWhy = null; wantFailedAt = 0L
        pendingId = w; pendingAt = now; pendingOp = "track"
        return FocusCheck.Retry(w, slot, wantTries - 1, focusId, why)
    }

    /** the quest a focus tap still wants (sent, not confirmed, not given up), or null */
    val wanted: Int? get() = want

    private fun endWant() {
        if (pendingOp == "track" && pendingId == want) pendingId = null
        want = null
        older.clear()
    }

    /** ps3 (the user, 2026-11-11): Polestar's step moved on from quest [id] the sync pushed: its focus check stops retrying it */
    fun cancelWant(id: Int) { if (want == id) endWant() }

    /**
     * UNTRACK from the Map room's quest list (X; map session, the user's quest-list feedback 2026-09-30): the game's objective
     * tracker drops the quest (QuestPad UNWATCH; the quest stays in the log). The same gates as a focus; one tap waits at a time.
     */
    fun tapUntrack(questId: Int, live: Boolean, now: Long): FocusTap {
        val q = tracked.firstOrNull { it.id == questId } ?: return FocusTap.Refused("Not in your tracker any more")
        if (!live) return FocusTap.Refused("Waiting for the game")
        if (currentAt < 0 || now - currentAt >= freshMs) return FocusTap.Refused("Waiting for the game's quest list")
        if (inCombat) return FocusTap.Refused("In combat")
        if (pending(now) != null) return FocusTap.Refused("Waiting for the game's answer")
        val slot = q.slot ?: return FocusTap.Refused("This quest has no tap column")
        pendingId = questId; pendingAt = now; pendingOp = "unwatch"
        return FocusTap.Send(questId, slot)
    }

    /** the quest of the log (tracked or not) with id [questId] */
    fun inLog(questId: Int): HomeQuest? = tracked.firstOrNull { it.id == questId } ?: untracked.firstOrNull { it.id == questId }

    /** how many quests the game's tracker shows now */
    val trackedCount: Int get() = tracked.size

    /**
     * ONE ACTION ON ANY QUEST OF THE LOG (the map module's Untracked rows and their panel, the user 2026-10-16: A track and focus,
     * Share, Abandon): [op] is the questack that answers ("track", "share", "arm"). The same gates as every quest tap.
     */
    fun tapAny(questId: Int, op: String, live: Boolean, now: Long): FocusTap {
        val q = inLog(questId) ?: return FocusTap.Refused("Not in your quest log any more")
        if (!live) return FocusTap.Refused("Waiting for the game")
        if (currentAt < 0 || now - currentAt >= freshMs) return FocusTap.Refused("Waiting for the game's quest list")
        if (inCombat) return FocusTap.Refused("In combat")
        if (pending(now) != null) return FocusTap.Refused("Waiting for the game's answer")
        val slot = q.slot ?: return FocusTap.Refused("This quest has no tap column")
        pendingId = questId; pendingAt = now; pendingOp = op
        return FocusTap.Send(questId, slot)
    }

    /** Abandon's second tap (CONFIRM drops what ARM named, Quests.lua): it answers "abandon" */
    fun tapConfirm(questId: Int, live: Boolean, now: Long): FocusTap {
        if (!live) return FocusTap.Refused("Waiting for the game")
        if (inCombat) return FocusTap.Refused("In combat")
        if (pending(now) != null) return FocusTap.Refused("Waiting for the game's answer")
        pendingId = questId; pendingAt = now; pendingOp = "abandon"
        return FocusTap.Send(questId, 0)
    }

    /**
     * TRACK from the map module's Untracked tabs (A on an untracked quest; the user, 2026-10-16): the game's objective tracker takes
     * the quest (QuestPad WATCH). The same gates as an untrack; one tap waits at a time.
     */
    fun tapWatch(questId: Int, live: Boolean, now: Long): FocusTap {
        if (tracked.any { it.id == questId }) return FocusTap.Already
        val q = untracked.firstOrNull { it.id == questId } ?: return FocusTap.Refused("Not in your quest log any more")
        if (!live) return FocusTap.Refused("Waiting for the game")
        if (currentAt < 0 || now - currentAt >= freshMs) return FocusTap.Refused("Waiting for the game's quest list")
        if (inCombat) return FocusTap.Refused("In combat")
        if (pending(now) != null) return FocusTap.Refused("Waiting for the game's answer")
        val slot = q.slot ?: return FocusTap.Refused("This quest has no tap column")
        pendingId = questId; pendingAt = now; pendingOp = "watch"
        return FocusTap.Send(questId, slot)
    }

    /**
     * UNFOCUS from the Map room (A on the quest that has the focus; Quests.lua q9: it clears the focus only while that quest still
     * has it, replying op "untrack"). The quest must be the focused one now; the same gates; one tap waits at a time.
     */
    fun tapUnfocus(questId: Int, live: Boolean, now: Long): FocusTap {
        if (questId != focusId) return FocusTap.Refused("That quest is not the focused one")
        if (!live) return FocusTap.Refused("Waiting for the game")
        if (currentAt < 0 || now - currentAt >= freshMs) return FocusTap.Refused("Waiting for the game's quest list")
        // (a fight: sent, as the focus - an engine call the game allows; Quests.lua q13)
        if (pending(now) != null) return FocusTap.Refused("Waiting for the game's answer")
        val slot = tracked.firstOrNull { it.id == questId }?.slot ?: return FocusTap.Refused("This quest has no tap column")
        pendingId = questId; pendingAt = now; pendingOp = "untrack"
        return FocusTap.Send(questId, slot)
    }

    /**
     * A `questack`. Only ours: the op of the tap that waits ("track" or "unwatch") for the quest we asked for (the Quests room's
     * acks and our own share the route). Returns null when it was not ours, else the note to show ("" = ok).
     */
    fun ack(msg: JSONObject, now: Long): String? {
        if (msg.optString("op") != pendingOp) return null
        val id = if (msg.has("id")) msg.optInt("id") else null
        // a FOCUS answer feeds the focus check: ok for our quest = it took (the add-on read the game's focus back); anything else is
        // kept as the reason and the check retries (no note yet: only a give-up is shown)
        val w = want
        if (pendingOp == "track" && w != null && pending(now) != null) {
            if (msg.optBoolean("ok") && id == w) { endWant(); return "" }
            if (msg.optBoolean("ok") && id != null && older.remove(id)) return null      // an older pick's answer: keep waiting
            wantWhy = if (msg.optBoolean("ok") && id != null) "the game focused $id instead (a stale column)"
                else msg.optString("why", "").ifEmpty { "refused" } + (if (id != null && id != w) " (for quest $id)" else "")
            wantFailedAt = now
            return null
        }
        // an answer after the wait ran out is nobody's: an id-less one must not land on a newer tap
        if (pending(now) == null || (id != null && id != pendingId)) return null
        pendingId = null
        val failed = when (pendingOp) {
            "unwatch" -> "The game did not untrack it"
            "watch" -> "The game did not track it"
            "share" -> "The game did not share it"
            "arm", "abandon" -> "The game did not abandon it"
            "untrack" -> "The game did not clear the focus"
            else -> "The game did not change the focus"
        }
        return if (msg.optBoolean("ok")) "" else msg.optString("why", "").ifEmpty { failed }
    }

    /** the tap could not be sent (no pad geometry, device busy): nothing is waiting for an answer */
    fun sendFailed() { pendingId = null; want = null; older.clear() }

    /** the quest whose focus tap is waiting for the game's answer, while the wait lasts */
    fun pending(now: Long): Int? = if (pendingId != null && now - pendingAt < pendingMs) pendingId else null

    /** the wait ran out with no answer: true once, so the view can say so ("No answer from the game") */
    fun expire(now: Long): Boolean {
        if (pendingId == null || now - pendingAt < pendingMs) return false
        pendingId = null
        want = null
        older.clear()
        return true
    }

    companion object {
        /** a focus not confirmed this long after its send did not take (the answer and the document come in ~0.5 s: tap ~0.2 s, the
         *  add-on's flush <= 0.2 s, LogTail's 50 ms poll) */
        const val CHECK_MS = 1_500L
        /** after a refusal, how long the retry waits for the fresh quests list the add-on sends behind it */
        const val DOC_WAIT_MS = 1_000L
        /** sends of one focus in all: the first and two retries */
        const val MAX_TRIES = 3

        /** the game's rule (difficultyutil / GetDifficultyColor), as the Quests room already applies it */
        fun tier(level: Int?, plv: Int?, trivRange: Int, trivial: Boolean): QuestTier {
            if (trivial) return QuestTier.TRIVIAL
            if (level == null || plv == null) return QuestTier.UNKNOWN
            val d = level - plv
            return when {
                d >= 5 -> QuestTier.IMPOSSIBLE
                d >= 3 -> QuestTier.VERY_DIFFICULT
                d >= -2 -> QuestTier.DIFFICULT
                -d <= trivRange -> QuestTier.STANDARD
                else -> QuestTier.TRIVIAL
            }
        }

        private fun parse(o: JSONObject, plv: Int?, triv: Int): HomeQuest {
            val lv = if (o.has("lv")) o.optInt("lv") else null
            val objs = ArrayList<HomeObjective>()
            o.optJSONArray("obj")?.let { a ->
                for (k in 0 until a.length()) {
                    val ob = a.optJSONObject(k) ?: continue
                    // a text the addon could not read (secret, threw) arrives as no `t`: the numbers
                    // still do, as the Quests room shows them ("have/need")
                    val t = ob.optString("t", "").ifEmpty {
                        if (ob.has("need")) "${ob.optInt("have")}/${ob.optInt("need")}" else ""
                    }
                    objs.add(HomeObjective(t, ob.optBoolean("f")))
                }
            }
            return HomeQuest(
                id = o.optInt("id"),
                title = o.optString("title", ""),
                level = lv,
                tier = tier(lv, plv, triv, o.optBoolean("trivial")),
                objectives = objs,
                ready = o.optBoolean("ready") || o.optBoolean("done"),
                failed = o.optBoolean("failed"),
                tracked = o.has("watch"),
                focused = o.optBoolean("focus"),
                slot = if (o.has("slot")) o.optInt("slot") else null,
            )
        }
    }
}

/** one chat line, with the KEYS its colour comes from (HomeView maps them; Theme is android-only) */
data class HomeChatLine(
    val ch: String, val who: String, val text: String, val chan: String, val idx: Int,
    val cls: String, val style: String, val out: Boolean, val me: Boolean,
    /** b126 (the user: "the different link colors should also show in the home module"): each link's name and its game colour as
     *  hex ("rrggbb"), in order (Chat.lua chat16's `lc`, the same data the Chat room colours with) */
    val lc: List<Pair<String, String>> = emptyList(),
    /** issue 716: the game's "No player named ..." answer to the player's own whisper (Chat.lua's `bounce`): shows whatever the checklist */
    val bounce: Boolean = false,
    /** issue 754: a Battle.net whisper's friend (Chat.lua's `bn` key), "" = none */
    val bn: String = "",
) {
    /** who the line is with, as the chat tabs keep them */
    val person: String get() = ChatNames.person(who, bn)
}

/**
 * THE CHAT PART OF HOME: its own short tail of the `chat` doc, so Home never reaches into ChatView.
 * Chat.lua re-sends its whole ring (up to 60 lines) with every document and starts the ring again
 * at every /reload with a new session `s`; lines are appended by (s, i) exactly as ChatView does,
 * so a /reload's empty ring does not blank the line Home shows.
 * [counts]: the lines the pane SHOWS (the Chat room's checklist, the user 2026-11-16: "check ... all of the message types that I care
 * about seeing"); [keep] of those are kept, so lines of a type the player has hidden never push shown ones out of the pane.
 */
class HomeChatTail(private val keep: Int = 40, private val counts: (HomeChatLine) -> Boolean = { true }) {
    /** issue 622: this login's lines only (ChatSinceLogin: a logout, a switch or a client restart clears them) */
    private val book = ChatSinceLogin<HomeChatLine>()
    private val lines get() = book.lines
    private var lastS = 0L
    private var lastI = 0
    private var legacyN = -1

    val all: List<HomeChatLine> get() = lines
    val newest: HomeChatLine? get() = lines.lastOrNull()
    fun last(n: Int): List<HomeChatLine> = lines.takeLast(n)

    /** the inner "chat" object; returns true when a line was added */
    fun update(chat: JSONObject): Boolean {
        val a = chat.optJSONArray("lines") ?: return false
        val s = chat.optLong("s", 0L)
        var added = false
        if (s == 0L) {
            // an addon from before line numbers: its document IS the log
            val n = chat.optInt("n", -1)
            if (n == legacyN) return false
            legacyN = n
            book.clear()
            for (k in 0 until a.length()) a.optJSONObject(k)?.let { book.add(0L, line(it)); added = true }
            lastS = 0L; lastI = 0
        } else {
            for (k in 0 until a.length()) {
                val o = a.optJSONObject(k) ?: continue
                val i = o.optInt("i", 0)
                if (s == lastS && i <= lastI) continue      // the ring again: already have it
                lastS = s; lastI = i
                if (book.add(s, line(o))) added = true
            }
        }
        // the oldest go while more than [keep] shown lines are kept; past [keep] x 4 lines in all, the oldest HIDDEN one goes
        var shown = lines.count(counts)
        while (shown > keep) { if (counts(book.removeAt(0))) shown-- }
        while (lines.size > keep * 4) { val k = lines.indexOfFirst { !counts(it) }; book.removeAt(if (k < 0) 0 else k) }
        return added
    }

    /** issue 622: the character now (CharKey's whole key; null = named, its key not known yet). True = the old one's lines went */
    fun character(key: String?): Boolean = book.character(key)

    /** the game's logout ("bye") or a client restart: the lines clear. True = lines went */
    fun loggedOut(): Boolean = book.loggedOut()

    private fun line(o: JSONObject) = HomeChatLine(
        ch = o.optString("ch", "other"),
        // the addon's sentinels are control characters; a name that starts with one is not a name
        who = o.optString("who", "").let { if (it.isNotEmpty() && it[0].code > 3) it else "" },
        text = o.optString("text", ""),
        chan = o.optString("chan", ""),
        idx = o.optInt("idx", 0),
        cls = o.optString("cls", ""),
        style = o.optString("style", ""),
        out = o.optString("dir", "") == "out",
        me = o.optBoolean("me", false),
        lc = o.optJSONArray("lc")?.let { a ->
            (0 until a.length()).mapNotNull { k ->
                a.optJSONObject(k)?.let { l -> l.optString("c").takeIf { it.length == 6 }?.let { l.optString("n") to it } }
            }
        } ?: emptyList(),
        bounce = o.optBoolean("bounce", false),
        bn = o.optString("bn", ""),
    )
}

/**
 * THE HOME DISC'S RED B IN EVERY ROOM (the user 2026-10-02: "when swapping around rooms the B button like flashes like its resetting or
 * something ... they should all just stay red with the b button until I return home"). A room-to-room switch passes through a moment
 * with no holder (one room lets go, the next takes; ~125 ms measured 09:15:38), and the disc used to follow only the capture's `bnext`,
 * so it flashed blue. Now: while ANY room is on screen the disc shows B; on Home it follows Home's own state (bnext, a full-screen
 * module, the buff list) as before.
 */
object HomeDisc {
    fun showsB(inRoom: Boolean, homeSays: Boolean): Boolean = inRoom || homeSays
}

/**
 * B = BACK TO HOME (user, 2026-09-28 23:12: "Pressing be to leave the cursor should take me back to the home by
 * default for everything"). The interact session's shared capture counts every hand-back of the controller in
 * each `interact` document: `rel = { n, by, who }` (absent until the first hand-back since the addon loaded; `n`
 * counts up by one; `by` = "B" | "closed" | "combat" | "mode" | "npc" | "guest"). Home goes to the front on a NEW
 * `n` with `by == "B"`, read from a CURRENT document only, so the heartbeat's re-sent documents and the backlog
 * replayed at app start never throw the player Home. The first current document only sets the baseline; a
 * document without `rel` is a baseline of 0 (so the first B after a /reload counts); a smaller `n` is a reload.
 */
class HomeBack {
    private var seen = -1

    /**
     * A FIGHT LET GO OF A ROOM (user, 2026-10-01 21:2x: "When I go into combat in a room the hom button just changes blue and I get
     * stuck in there. Controller inputs still do my default keybinds but I can't see any of it"): when the capture lets go at a
     * fight's start (`by == "combat"`, the v7 release - the room's hold is not kept), the room would sit on screen while every press is
     * the game's. The capture id it let go (`rel.who`), set by the last [note] for a NEW hand-back by "combat"; null otherwise.
     * MainActivity shows Home when that id is the room on screen: going Home "engages the combat transition" (the user's ruling).
     */
    var combatWho: String? = null
        private set

    /** the capture id a NEW release by "B" named (rel.who), set by the last [note] that returned true; null otherwise */
    var bWho: String? = null
        private set

    /** an `interact` document arrived; true = show Home now (B) */
    fun note(msg: JSONObject, current: Boolean): Boolean {
        combatWho = null
        bWho = null
        if (!current) return false
        val rel = msg.optJSONObject("rel")
        val n = rel?.optInt("n", 0) ?: 0
        val before = seen
        seen = n
        if (before < 0 || n <= before) return false
        if (rel?.optString("by") == "combat") combatWho = rel.optString("who", "").ifEmpty { null }
        if (rel?.optString("by") == "B") bWho = rel.optString("who", "").ifEmpty { null }
        return rel?.optString("by") == "B"
    }

    companion object {
        /**
         * NOT THE PLAYER'S B (Social's touch check 2026-10-02 09:28:48: leaving the room by the Home disc, its release went out as "B"
         * - the free cell's secure click ran on the tap's press, before the room's own-close mark, so the window's close looked like
         * B): a release by "B" naming a room THE APP ITSELF LEFT within [windowMs] is that leave's echo, not the player's B, and must
         * not pull the screen Home from the room the player picked. [left] = the capture ids of the room the app last left, [leftAtMs]
         * when (uptime ms).
         */
        fun isOwnLeave(who: String?, left: Set<String>, leftAtMs: Long, nowMs: Long, windowMs: Long = 1000L): Boolean =
            who != null && who in left && nowMs - leftAtMs in 0..windowMs

        /**
         * a B release of a WHEEL's guest (the user on 1.0.9-test18: "The b animation on the radicals plays and then plays again when its at
         * the bottom of the screen"): B on the item / spell / pause wheel frees "radial" in the game (Quests q17), and the release came back
         * here as "B went Home", so the bar's Home disc played its press AGAIN after the wheel's own close had played. The wheel's close is
         * the one animation: no bar press, no room change ("class" alike)
         */
        fun wheelB(who: String?): Boolean = who == "pad:radial" || who == "pad:class"

        /**
         * b94 (Spells' find, 23:33:56): the capture ids a move from room [was] to room [to] really LEFT. A move between rooms of the SAME
         * id (Spellbook -> Talents, both "spells": Book's "taken" shows the book face, then "page-talents" the Talents room) leaves
         * nothing, so the player's B right after it is not taken for that move's echo
         */
        fun leftOf(was: String, to: String): Set<String> = idsOf(was) - idsOf(to)

        /** the capture ids that hold the controller for room [roomName] (the inverse of [roomsOf]) */
        fun idsOf(roomName: String): Set<String> =
            listOf("bags", "spells", "character", "calendar", "macros", "collections", "professions", "groupfinder", "social", "map",
                "pad:settings", "pad:quests", "pad:map", "pad:chat").filter { roomName in roomsOf(it) }.toSet()

        /** the rooms (Room names) a capture id holds the controller for; empty = no room (Interact's "npc", Home's own, the bar) */
        fun roomsOf(who: String): Set<String> = when (who) {
            "bags" -> setOf("BAGS")
            "spells" -> setOf("SPELLBOOK", "TALENTS", "CONTROLLER", "LEGACY")     // the Controller room is the same guest's page (b17 croom); the 1610 merge: the Legacy room too (Book b104's pg "legacy")
            "character" -> setOf("CHARACTER")
            "calendar" -> setOf("CALENDAR")
            "macros" -> setOf("MACROS")              // Spells s10: the Macros room's own guest
            "collections" -> setOf("COLLECTIONS")    // feat/collections-room: the Collections room's own guest (Character.lua co1)
            "professions" -> setOf("PROFESSIONS")
            "groupfinder" -> setOf("GROUPFINDER")
            "social" -> setOf("SOCIAL")
            "pad:settings" -> setOf("SETTINGS")
            "pad:quests" -> setOf("QUESTS")
            "pad:map" -> setOf("MAP")
            "map" -> setOf("MAP")          // the Map room's own capture hold (Map v2, the game's world map behind it)
            "pad:chat" -> setOf("CHAT")
            else -> emptySet()
        }
    }
}

/**
 * THE B GLYPH ON THE HOME BUTTON (user, 2026-09-29 09:23: "change the little house in the home Icon to be the B button glyph
 * when pressing it would return home"). The interact session's documents say, one press ahead, what B does next: `bnext` =
 * "home" | "back" | absent (absent = nobody holds the controller; the house stays). Interact writes a document at once on a
 * take, a change and a dialog coming or going, so only CURRENT documents count, and a glyph with no word for [staleMs] goes
 * back to the house: a stale B must never promise Home.
 */
class HomeBGlyph(private val staleMs: Long = 20_000L) {
    private var home = false
    private var at = -1L
    private var mutedHolder: String? = null
    private var mutedUntil = 0L

    /** an `interact` document arrived at [now] */
    fun note(msg: JSONObject, current: Boolean, now: Long) {
        if (!current) return
        at = now
        // the room just left is still the holder (the game has not let go yet): its "home" is the B already pressed
        if (mutedHolder != null && now < mutedUntil && msg.optString("holder") == mutedHolder) { home = false; return }
        mutedHolder = null
        home = msg.optString("bnext") == "home"
    }

    /**
     * THE GLYPH GOES WITH THE PRESS (RC3, the user 2026-10-09: the B glyph went "after its already returned home"): a room left for
     * Home drops the B at once; documents still naming that room's [holder] say nothing for [MUTE_MS] (the release follows)
     */
    fun drop(now: Long, holder: String, muteMs: Long = MUTE_MS) {
        home = false
        mutedHolder = holder.takeIf { it.isNotEmpty() }; mutedUntil = now + muteMs
    }

    companion object {
        const val MUTE_MS = 1_500L
        /** test26: a closed wheel's guest (its free waits for the stick, up to RadialModel's STICK_BACK_MS): its late "home" says nothing */
        const val WHEEL_MUTE_MS = 5_000L
    }

    /** the Home button shows B at [now] */
    fun shown(now: Long) = home && at >= 0 && now - at < staleMs
}

/**
 * START ATTACK ON CAST'S PLAIN WORDS under Home's switch (Spells' PadMap m13 AttackState, Spells' wording): a change waiting for the
 * fight to end, and the buttons the add-on had to leave plain, each only when it is not zero.
 */
object HomeAttackWords {
    fun notes(s: PadMapModel.AttackState): List<String> = buildList {
        if (s.pending) add("Changes after the fight.")
        if (s.full > 0) add("${s.full} ${buttons(s.full)} stayed plain: all 30 Character Macros are in use.")
        if (s.user > 0) add("${s.user} ${buttons(s.user)} stayed plain: you have your own macro of that name.")
        if (s.refused > 0) add("The game refused ${s.refused}.")
    }

    private fun buttons(n: Int) = if (n == 1) "button" else "buttons"
}

package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/**
 * The Spellbook's CONTROLLER TAB's data (spells session), from the addon's `padmap` m2 feed (WowCompanionSpells/PadMap.lua).
 *
 * USER RULINGS (2026-09-30, relayed): "Pick a button, then what goes on it", and the game's commands that aren't spells "As small macros the
 * companion makes". Tracking: show clearly that a macro uses one of the user's macro slots; ask before replacing anything.
 *
 * The map: the controller's four sets (no trigger / LT / RT / LT+RT) x eight buttons (D-pad left, up, right, down, then face left, top, right,
 * bottom) on one of the game's three pages, each button holding a spell, an item, a macro or nothing; the base set's four face buttons are the
 * game's FIXED ones (Interact, Inspect, Back, Jump), shown with the game's words and never changed. The commands carry the game's key-binding
 * words; `made` = their macro exists already (it is reused, never made twice).
 */
object PadMapModel {

    /** COMBAT: a button that changes in a fight (the companion's character macro "/cast [combat] X; Y", PadMap m6; the user 2026-10-01) */
    /** m34 [BIND]: the router points the button's key at a game binding (Jump, Interact, Auto Run, Walk / Run): [Slot.key] names it */
    /** m41 [COMMAND]: one of the companion's commands on the button, kept by the router as this character's OVERLAY (no macro, no
     *  binding: the user's no-trace ruling 2026-10-09); [Slot.key] is the command's key */
    enum class Kind { SPELL, ITEM, MACRO, OTHER, NONE, FIXED, COMBAT, BIND, COMMAND }

    /** a spell a combat button names: its id and icon when the game knows the name; [item] (PadMap m32): an ITEM it keeps for outside
     *  fights ("/use [nocombat] item:<id>"), [id] then the item's id */
    /** [kind] (m127): Smart Y's pick's source - food / drink / both / buff / or / manners (a Manners pick shows as Manners'); null elsewhere */
    /** [layer] (PadMap m132, THE FIGHT-ONLY LAYER - the user, 2026-11-11: "Build a fight-only layer"): a combat button's In combat entry
     *  that is a whole-button thing - "command" / "bind" / "item" / "mount" - with [key] (the command's / binding's key, "i:<id>" /
     *  "m:<id>"; no [id], so nothing reads it as a spell); null = a spell */
    /** [ms] / [mt] (PadMap m165; the user, 2026-11-16: "when using show tooltip on a macro it doesn't actually show the GCD when using
     *  it"): a MACRO's what-it-casts-now - the spell's id (its state and cast time by id, as a fight spell's) / the item's id (its
     *  cooldown from the `itemcd` document); never [id], so nothing takes a macro for a spell. [icon] is then the macro's live picture */
    data class Ref(val id: Int?, val name: String, val icon: Int, val item: Boolean = false, val kind: String? = null,
                   val layer: String? = null, val key: String? = null, val ms: Int? = null, val mt: Int? = null,
                   /** feat/button-modes (PadMap m226): a hold entry's own settings (fm / dt / hn / dw), null = none (as before) */
                   val mode: ButtonModes.Mode? = null) {
        val manners: Boolean get() = kind == "manners"
        /** the spell id the button's state goes by: the spell's own, else a macro's spell now (m165) */
        val stateId: Int? get() = id ?: ms
        /** #471: the id when this is a SPELL (the rank badge's): never an item's, a mount's, a macro's, a command's or a binding's */
        val spellId: Int? get() = if (item || (layer != null && layer != "spell") || kind != null) null else id?.takeIf { it > 0 }
    }

    /** [combat] / [otherwise]: a COMBAT button's two spells ([otherwise] null = nothing out of combat); [fight]: the spell a base X / Y / A
     *  (FIXED) casts in a fight (PadMap m7, the user 2026-10-01 "Yes, per button"; no macro: the companion's own secure button) */
    data class Slot(val pos: Int, val storage: Int?, val kind: Kind, val id: Int?, val name: String?, val icon: Int,
                    val combat: Ref? = null, val otherwise: Ref? = null, val fight: Ref? = null,
                    /** m13: the spell is the companion's "DS Attack" macro (start attack on cast): it also starts the attack */
                    val startsAttack: Boolean = false,
                    /** m34: the game binding a [Kind.BIND] button carries ("JUMP", "INTERACTTARGET", ...) */
                    val key: String? = null,
                    /** m43: a [Kind.COMBAT] button whose fight spell is the OVERLAY's (no macro; [otherwise] = what the button holds) */
                    val ov: Boolean = false,
                    /** m150 STICK BUTTONS (GitHub #78): "L3" / "R3" on a stick's place (positions 9 / 10), null on the eight buttons */
                    val stick: String? = null,
                    /** m150: the game took this stick's key back twice: the add-on no longer binds it (the room says so) */
                    val taken: Boolean = false,
                    /** m155 (the user, 2026-11-13: "L3 and R3 should show the wow default options on them by default"): an empty stick's
                     *  GAME binding (the doc's gd / gn / gi: the action, its name, an icon fileID or 0), shown until one of ours is put */
                    val game: Bind? = null,
                    /** m188 SHOW WHAT'S ON TOP (the user's pick 2026-11-23): the game's slot holds the player's OWN macro under our overlay
                     *  (an In combat entry, [Kind.COMBAT] with [ov], or a command, [Kind.COMMAND]); the padmap's `um` */
                    val overMacro: Boolean = false,
                    /** m190 HOLD TO CAST (the user, 2026-11-24: "hold to cast on a button so that we can have 2 spells per button"): the
                     *  place's HOLD spell (the padmap's `h`: a spell by its id, or a whole-button thing by `t` / `key`); null = none */
                    val hold: Ref? = null,
                    /** m190 PER TAB (the user on test 1528: "It should be seperate"): In combat's hold spell (the padmap's `hc`); [hold] is
                     *  Out of combat's */
                    val holdCombat: Ref? = null,
                    /** m230 THE SKILL ALERT (the padmap's `al`): In combat's alert on the press ([alertMain]) and on the hold / double
                     *  tap ([alertAlt]); null = none */
                    val alertMain: SkillAlert.Look? = null, val alertAlt: SkillAlert.Look? = null,
                    /** m240 THE MELEE / RANGE SWAP -> THE IN MELEE ROW (the user, 2026-12-13: "I want you to really think about how
                     *  to integrate this for all classes and build it into our settings and controller menus in an intuitive way", then
                     *  "No wrong this needs to be in combat ONLY"): what the place casts instead while the target is in melee range in a
                     *  fight - In combat's (`xc`); [swap] (`x`, Out of combat's) only from an add-on before in-combat-only, never shown;
                     *  null = none */
                    val swap: Ref? = null, val swapCombat: Ref? = null,
                    /** p76: the In melee spell's own skill alert (the padmap's `al.xm`: its gear's page) */
                    val alertMelee: SkillAlert.Look? = null,
                    /** PadMap m204 / PadTabCtl p64, the 1667 review: a chosen FORM's entry ([formSlot]) - its PLACE may take a hold (the
                     *  add-on's holdOk reads the bar's own slot there, never the form's entry); null = the slot's own kind says ([holdable]) */
                    val placeHold: Boolean? = null) {
        /** m240: the swap of tab [combat] (In combat / Out of combat) */
        fun swapOf(combat: Boolean): Ref? = if (combat) swapCombat else swap
        /** the alert of side [alt] (the Hold row's) */
        fun alertOf(alt: Boolean): SkillAlert.Look? = if (alt) alertAlt else alertMain
        /** the alert of side [side]: 1 the Press skill's, 2 the Hold skill's, 3 the In melee spell's (p76) */
        fun alertOfSide(side: Int): SkillAlert.Look? = when (side) { 2 -> alertAlt; 3 -> alertMelee; else -> alertMain }
        /** the hold spell of tab [combat] (In combat / Out of combat) */
        fun holdOf(combat: Boolean): Ref? = if (combat) holdCombat else hold
    }
    /** m13 START ATTACK ON CAST (the user 2026-10-01): [on]; [n] buttons converted; [full] / [user] / [refused] buttons left plain (no
     *  Character Macro free / a macro of that name is the user's own / the game refused); [pending] waits for the fight to end; [colOn] /
     *  [colOff] the `spells` row's columns Home's Settings room taps (no-action notes, idempotent) */
    data class AttackState(val on: Boolean, val n: Int, val full: Int, val user: Int, val refused: Int, val pending: Boolean,
                           val colOn: Int?, val colOff: Int?,
                           /** m14: the user chose in Settings; false = the default (ON by default, the user 2026-10-01) */
                           val chosen: Boolean = false,
                           /** m40: the add-on keeps the feature paused (no macros until the overlay); the row shows greyed out */
                           val paused: Boolean = false)
    data class PadSet(val set: Int, val slots: List<Slot>)
    data class MacroCount(val n: Int, val max: Int?)
    /** [body]: the macro's one line ("/targetenemy", m3); [macroIndex]: the game's index of its made macro */
    data class Command(val key: String, val name: String, val icon: Int, val made: Boolean, val macroIndex: Int?, val body: String? = null)

    /** m34 a game binding the Extra tab offers (the user's pick A 2026-10-07: "Jump / Interact / Autorun / Walk on any button ... A: Build for plain + ZL") */
    data class Bind(val key: String, val name: String, val icon: Int)

    /** m33 an Extra tab entry that is not a command: a mount (the Mount Journal's) or a bag item, by its id, name and icon (the user's picks 2026-10-07: the ready-made commands, "Any Item from a bag (mount hearthstone etc)") */
    data class Extra(val id: Int, val name: String, val icon: Int)

    /** m55 (f-combat-forms): one of the character's forms / stances in the game's order ([x] its index now, [id] its spell id, [on] the
     *  form now) and a form's OWN In-combat spell on bare-set position [pos] (1-4 the D-pad, 5 / 6 / 8 the faces) */
    /** m57: [bar] = this form's own bar (the game's stance bar slots) has been learned (the player was in it once) */
    data class Form(val x: Int, val id: Int, val name: String, val icon: Int, val on: Boolean, val bar: Boolean = false)
    /** m57: where the game lays the form bar: page [page], set [set] (1 none, 2 LT, 3 RT, 4 LT + RT) */
    data class Stance(val page: Int, val set: Int)
    /** m57: a learned form's own bar, out of combat: its place [pos] holds [icon] ([name]) */
    data class FormBar(val form: Int, val pos: Int, val icon: Int, val name: String?)
    /** m55: a form's own In-combat entry at [pos]; PadMap m204: on set [set] (1 the bare set, 2 LT, 3 RT, 4 LT + RT: the ff entry's `b`) */
    data class FormFight(val form: Int, val pos: Int, val ref: Ref, val set: Int = 1)

    data class Map(
        val version: String,
        val page: Int,
        val pages: Int,
        val combat: Boolean,
        val sets: List<PadSet>,
        val general: MacroCount?,     // the game's "General Macros": the companion's commands are made here
        val character: MacroCount?,
        val commands: List<Command>,
        /** the base face buttons' fight spells (m7): the key the game binds to each one set (position -> "PAD1"), read by the addon;
         *  [facePending] = a reload landed in a fight, set up when it ends */
        val faceKeys: kotlin.collections.Map<Int, String> = emptyMap(),
        val facePending: Boolean = false,
        /** m9: the positions whose key points at the companion's spell button RIGHT NOW (only during a fight, after the game's key setting
         *  was switched and read back), with the layer that took it: "g" the game's gamepad layer, "n" the fallback. Empty out of fights.
         *  Home draws a fight spell on Home's bar only for these (the user: never a spell picture on a button that would jump). */
        val faceArmedLayer: kotlin.collections.Map<Int, String> = emptyMap(),
        /** m11: A / X / Y were given back by Home's B out of a fight (until the next start) */
        val faceGiven: Boolean = false,
        /** m11: the `spells` row's column that gives A / X / Y back (Home taps it when its B shrinks the controller OUT of a fight;
         *  idempotent, refused in a fight); null when the addon has not said it */
        val faceGiveBackCol: Int? = null,
        /** m13: start attack on cast; null when the addon has not said it (an older addon: Home shows no switch) */
        val attack: AttackState? = null,
        /** m16: the game took NONE of the key changes at the last start (MEASURED 2026-10-01 21:16-21:18), or the login probe found
         *  key changes refused: the fight spells cannot work now. The tab says so plainly; cleared by the next switch that takes. */
        val faceRefused: Boolean = false,
        // (m45: m23's class "suggestion" is gone - the user: nothing is ever suggested; an older add-on's face.suggest / cls / sgc are ignored)
        /** m40 S0 (the user's ruling 2026-10-09: no trace in the player's setup): the features that needed macros are PAUSED (commands,
         *  start attack, fight spells beyond X / Y / A) until the overlay */
        val paused: Boolean = false,
        /** m24 / m25: the D-pad room bar (Home's Settings row and prompt, Cast's page); null = an older addon (no row) */
        val dpad: Dpad? = null,
        /** m27 COMBAT CONTROLS (the Controller room's toggle): true on, false off (A / X / Y always the game's, the chosen fight spells
         *  kept); null = an older addon (no toggle). The `spells` row columns that switch it (refused in a fight: tap again after it). */
        val faceCc: Boolean? = null,
        val faceCcColOn: Int? = null,
        val faceCcColOff: Int? = null,
        /** m33 the Extra tab's mounts and bag items, after the commands, in the addon's order (the "extra" pad row counts alike) */
        val binds: List<Bind> = emptyList(),               // m34: after the commands
        /** m150 STICK BUTTONS: L3 / R3 of the bare set and ZL (the document's `sticks`, each with its set) */
        val sticks: List<PadSet> = emptyList(),
        val mounts: List<Extra> = emptyList(),
        val items: List<Extra> = emptyList(),
        /** m49 A / X / Y's FIGHT SWITCH (an attack / auto-repeat running, or combat; the user on test20: the D-pad's In-combat picture
         *  must switch WITH the other combat spells, not at combat): the padmap's `fight`; null = an older add-on (then [combat]) */
        val fightSwitch: Boolean? = null,
        /** m55: the forms (empty: a class without) and every form's own In-combat spells */
        val forms: List<Form> = emptyList(),
        val formFights: List<FormFight> = emptyList(),
        /** m57: the form bar's place (null = the game's "None": no form bar on the controller), the learned forms' own bars */
        val stance: Stance? = null,
        val formBars: List<FormBar> = emptyList(),
        /** m59: the player's Fishing spell while a fishing pole is in the main hand (a bare X fishes / interacts); null = X as it is */
        val fish: Ref? = null,
        /** m61 Smart Y: the bag's food / drink a bare Y would use now (out of combat, nothing targeted); null = Y as it is */
        val smartY: Ref? = null,
        /** m74: the quest item armed on Y for the target now (id, its name, icon); null = none */
        val qitem: Ref? = null,
        /** m62 Smart buffs: the rows, the self-buffs offered, the cell row (Settings' Smart Y section); null = an add-on before m62 */
        val smartBuffs: SmartYModel.Doc? = null,
        /** m37 / m160 START: who has the game's Start now (the padmap's `start`); null = an add-on without it (before m37) */
        val start: StartState? = null,
        /** m160 SMART RANGE IS GONE (the user, 2026-11-13: "Lets scrap the smart ranged attack"): the add-on's one-time clean-up for
         *  this character (the doc's `srx`, counts only: the problem report's line, [SmartRangeGone]); null = no character / older add-on */
        val srGone: SrGone? = null,
        /** m165 B: PET FOLLOW (the padmap's `pf`): the add-on's word from the app, a pet class, a live pet, B carried for it now; null =
         *  an add-on before m165 (no row, nothing told) */
        val petB: PetB? = null,
        /** m177 (PadTabCtl p58): the player's own saved macros (by name, the icon our buttons show), the chooser's Macros grid in the
         *  add-on's order (its touch page counts alike); empty = none or an add-on before m177 */
        val macs: List<Mac> = emptyList(),
        /** m190 HOLD TO CAST: hold spells may be set (m194: always, no probe); null = an add-on before m190 */
        val holdOn: Boolean? = null,
        /** m194: the hold time the add-on's hold clock counts now (2 / 3 / 4 looks: the padmap's `hold.n`); null = an add-on before m194 */
        val holdN: Int? = null,
        /** m194: the looks the add-on's hold clock was given since its load (`hold.lk`; grows while presses are kept: the device check) */
        val holdLooks: Int? = null,
        /** m202: the app's session bump the add-on's fire point holds (`hold.hb`, 0-3 steps of HoldRelease.BUMP_STEP_MS: its ring fills
         *  to the app's own fire point); null = an add-on before m202 (nothing sent) */
        val holdHb: Int? = null,
        /** m240 THE MELEE / RANGE SWAP: this character's In melee spells On ("near": a button's In melee spell is cast while the target
         *  is in melee range, in a fight; "far", an older add-on's At range, is On too) or "off" (none: the room has no row); null = an
         *  add-on before m240 */
        val swapWay: String? = null,
        /** m240: the class's own way round (what Settings' "Class default" means): "near" for Hunter, Mage, Priest, Warlock; "far" for
         *  the rest */
        val swapClassWay: String? = null,
        /** PadMap m242 B'S BACK ON A DOUBLE TAP (the user, 2026-12-14: "I want to be able to change the B buttons back from hold to double
         *  tap as an option"): the padmap's `bd` - [ButtonModes.Mode.dt] = B's Back on a double tap (its binding casts on the press, a
         *  second B inside [ButtonModes.window] goes Back), else a Hold (as before); one choice per character, used by B in fights and in
         *  Party mode; null = a Hold with nothing of its own (or an add-on before m242) */
        val bBack: ButtonModes.Mode? = null,
        /** PadMap m252 COMBAT BARS START (issue 757): the padmap's `face.start` - "attack" (an attack out of combat starts the combat
         *  bars, as ever) or "combat" (they wait for the game's combat), per character; null = an add-on before m252 (no tile) */
        val fightStart: String? = null,
    ) {
        /** m242: B's Back is a double tap */
        val bBackDt: Boolean get() = bBack?.dt == true
        /** m240: the swap may be set (an add-on with it, and its way not Off) */
        val swapOn: Boolean get() = swapWay == "near" || swapWay == "far"
        /** m55: the form the character is in now (null: none / caster) */
        val activeForm: Form? get() = forms.firstOrNull { it.on }
        /** what the D-pad's In-combat picture follows: the faces' switch, or the combat flag from an older add-on */
        val fight: Boolean get() = fightSwitch ?: combat
        val faceArmed: Set<Int> get() = faceArmedLayer.keys
    }

    /** m240 THE MELEE / RANGE SWAP for Settings' tile: the character's [way] round ("near" / "far" / "off"), the class's own
     *  ([classWay]), and whether a fight is on ([combat]: the add-on refuses a change then) */
    data class SwapDoc(val way: String, val classWay: String?, val combat: Boolean)
    fun swapDoc(m: Map?): SwapDoc? = m?.swapWay?.let { SwapDoc(it, m.swapClassWay, m.combat) }

    /** m252 COMBAT BARS START for Settings' tile: [only] = Only in combat, [combat] = a fight is on (the add-on refuses a change then);
     *  null = an add-on before m252: no tile */
    data class StartDoc(val only: Boolean, val combat: Boolean)
    fun startDoc(m: Map?): StartDoc? = m?.fightStart?.let { StartDoc(it == "combat", m.combat) }

    /** m177: one of the player's saved macros: its [name] (how every put names it) and [icon] */
    data class Mac(val name: String, val icon: Int)

    /** m160: the Smart Range clean-up's counts - [macros] our own saved macros deleted, [buttons] buttons that had the box, [kept]
     *  macros with our name but not our exact body (the player's: never touched); [pending] = not run yet this game session;
     *  [held] (m160 review) our own macros kept because the player put them on an action slot (the doc's `h`, absent = 0) */
    data class SrGone(val macros: Int, val buttons: Int, val kept: Int, val pending: Boolean, val held: Int = 0)

    /** m165 / m174 B: PET RECALL: [on] the app's word the add-on holds (this character's B: pet recall), [cls] a pet class (the row is
     *  offered), [pet] a live pet out, [bound] B is the router's for it now, [bfree] with Home free for B (`bf`). (m172's `sp`, the
     *  attack half, is gone: an older add-on's is ignored) */
    data class PetB(val on: Boolean, val cls: Boolean, val pet: Boolean, val bound: Boolean, val bfree: Boolean = false)

    /** p12: an "extra" answer also names what was put: [idx] (1-based in the Extra list), [kind], [what] (a command key or an id), [name] */
    data class Ack(val op: String, val ok: Boolean, val why: String?, val storage: Int?, val idx: Int? = null, val kind: String? = null,
                   val what: String? = null, val name: String? = null)

    private fun extra(o: JSONObject): Extra? {
        val id = o.optInt("id", 0); val n = o.optString("n", "")
        return if (id > 0 && n.isNotEmpty()) Extra(id, n, o.optInt("i", 0)) else null
    }

    private fun objects(a: JSONArray?): List<JSONObject> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }

    private fun intOrNull(o: JSONObject, k: String): Int? = if (o.has(k)) o.optInt(k, 0) else null
    private fun textOrNull(o: JSONObject, k: String): String? = o.optString(k, "").takeIf { it.isNotEmpty() }

    private fun kind(s: String): Kind = when (s) {
        "spell" -> Kind.SPELL; "item" -> Kind.ITEM; "macro" -> Kind.MACRO; "fixed" -> Kind.FIXED; "none" -> Kind.NONE; "combat" -> Kind.COMBAT
        "bind" -> Kind.BIND; "command" -> Kind.COMMAND
        else -> Kind.OTHER
    }

    private fun count(o: JSONObject?): MacroCount? = o?.let { MacroCount(it.optInt("n", 0), intOrNull(it, "max")) }
    private fun ref(o: JSONObject?): Ref? = o?.let { r ->
        textOrNull(r, "n")?.let { Ref(intOrNull(r, "id"), it, r.optInt("i", 0), r.optBoolean("item", false), layer = textOrNull(r, "t"), key = textOrNull(r, "key"),
            ms = intOrNull(r, "ms")?.takeIf { v -> v > 0 }, mt = intOrNull(r, "mt")?.takeIf { v -> v > 0 }, mode = ButtonModes.parse(r)) }
    }

    /** The `padmap` message; null when it is not one. */
    fun parse(msg: JSONObject): Map? {
        if (msg.optString("type") != "padmap") return null
        val m = msg.optJSONObject("m") ?: return null
        val macros = m.optJSONObject("macros")
        return Map(
            version = msg.optString("v", "?"),
            page = m.optInt("page", 1).coerceAtLeast(1),
            pages = m.optInt("pages", 3).coerceAtLeast(1),
            combat = m.optBoolean("combat", false),
            sets = objects(m.optJSONArray("sets")).map { s ->
                PadSet(s.optInt("set", 0), objects(s.optJSONArray("slots")).map { o ->
                    Slot(o.optInt("pos", 0), intOrNull(o, "s"), kind(o.optString("kind", "")), intOrNull(o, "id"), textOrNull(o, "n"), o.optInt("i", 0),
                        ref(o.optJSONObject("c")), ref(o.optJSONObject("o")), ref(o.optJSONObject("cf")), o.optBoolean("sa", false), key = textOrNull(o, "key"),
                        ov = o.optBoolean("ov", false), overMacro = o.optBoolean("um", false), hold = ref(o.optJSONObject("h")), holdCombat = ref(o.optJSONObject("hc")),
                        alertMain = SkillAlert.parseLook(o.optJSONObject("al")?.optJSONObject("m")),
                        alertAlt = SkillAlert.parseLook(o.optJSONObject("al")?.optJSONObject("a")),
                        alertMelee = SkillAlert.parseLook(o.optJSONObject("al")?.optJSONObject("xm")),          // p76
                        swap = ref(o.optJSONObject("x")), swapCombat = ref(o.optJSONObject("xc")))                                 // m240
                })
            },
            general = count(macros?.optJSONObject("general")),
            character = count(macros?.optJSONObject("char")),
            commands = objects(m.optJSONArray("commands")).mapNotNull { o ->
                val key = o.optString("key", "")
                if (key.isEmpty()) null
                else Command(key, o.optString("n", key), o.optInt("i", 0), o.optBoolean("made", false), intOrNull(o, "mi"), textOrNull(o, "b"))
            },
            sticks = objects(m.optJSONArray("sticks")).mapNotNull { o ->
                val p = o.optInt("pos", 0); val st = o.optInt("set", 0)
                if (!isStick(p) || st !in 1..2) null
                else PadSet(st, listOf(Slot(p, null, kind(o.optString("kind", "")), intOrNull(o, "id"), textOrNull(o, "n"), o.optInt("i", 0),
                    key = textOrNull(o, "key"), ov = o.optBoolean("ov", false), stick = textOrNull(o, "stick") ?: stickWord(p), taken = o.optString("st", "") == "taken",
                    game = textOrNull(o, "gd")?.takeIf { o.optString("kind", "") == "none" }
                        ?.let { Bind(it, textOrNull(o, "gn") ?: it, o.optInt("gi", 0)) })))
            }.groupBy { it.set }.map { (st, l) -> PadSet(st, l.flatMap { it.slots }) },
            binds = objects(m.optJSONArray("binds")).mapNotNull { o ->
                o.optString("key", "").takeIf { it.isNotEmpty() }?.let { Bind(it, o.optString("n", it), o.optInt("i", 0)) }
            },
            mounts = objects(m.optJSONArray("mounts")).mapNotNull { o -> extra(o) },
            items = objects(m.optJSONArray("items")).mapNotNull { o -> extra(o) },
            macs = objects(m.optJSONArray("macs")).mapNotNull { o -> textOrNull(o, "n")?.let { Mac(it, o.optInt("i", 0)) } },   // m177
            holdOn = m.optJSONObject("hold")?.optBoolean("on", false),                                                          // m190
            holdN = m.optJSONObject("hold")?.optInt("n", 0)?.takeIf { it in 2..4 },                                              // m194
            holdLooks = m.optJSONObject("hold")?.takeIf { it.has("lk") }?.optInt("lk", 0),                                        // m194
            holdHb = m.optJSONObject("hold")?.takeIf { it.has("hb") }?.optInt("hb", 0)?.coerceIn(0, 3),                           // m202
            swapWay = textOrNull(m, "xw")?.takeIf { it == "near" || it == "far" || it == "off" },                                // m240
            swapClassWay = textOrNull(m, "xcw")?.takeIf { it == "near" || it == "far" },
            bBack = ButtonModes.parse(m.optJSONObject("bd")),                                                                // m242
            fightStart = m.optJSONObject("face")?.let { textOrNull(it, "start") }?.takeIf { it == "attack" || it == "combat" },  // m252
            forms = objects(m.optJSONArray("forms")).mapNotNull { o ->
                val id = o.optInt("id", 0)
                if (id <= 0) null else Form(o.optInt("x", 0), id, o.optString("n", ""), o.optInt("i", 0), o.optBoolean("on", false),
                    o.optBoolean("bar", false))
            },
            stance = m.optJSONObject("stance")?.let { s ->
                val pg = s.optInt("pg", 0); val b = s.optInt("b", 0)
                if (pg in 1..3 && b in 1..4) Stance(pg, b) else null
            },
            formBars = objects(m.optJSONArray("fb")).mapNotNull { o ->
                val f = o.optInt("f", 0); val p = o.optInt("p", 0)
                if (f > 0 && p in 1..8) FormBar(f, p, o.optInt("i", 0), textOrNull(o, "n")) else null
            },
            smartBuffs = SmartYModel.parse(m.optJSONObject("sb")),
            qitem = m.optJSONObject("qitem")?.let { o -> Ref(intOrNull(o, "id"), textOrNull(o, "n") ?: "Quest item", o.optInt("i", 0), item = true) },
            // m127: the pick's kind kept (the verified report: dropped here, a Manners pick looked like Smart Y's own)
            smartY = m.optJSONObject("smarty")?.let { o -> textOrNull(o, "n")?.let { Ref(intOrNull(o, "id"), it, o.optInt("i", 0), item = true, kind = textOrNull(o, "k")) } },
            fish = m.optJSONObject("fish")?.let { o -> textOrNull(o, "n")?.let { Ref(intOrNull(o, "id"), it, o.optInt("i", 0)) } },
            formFights = objects(m.optJSONArray("ff")).mapNotNull { o ->
                val f = o.optInt("f", 0); val p = o.optInt("p", 0); val b = o.optInt("b", 1)
                // PadMap m141 (PadTabCtl p43): a form's fight-layer command / item / mount carries `t` / `key` (no id)
                // PadMap m204: `b` = its set (none = the bare set); B is a place on a trigger set only
                val r = ref(o)
                if (f > 0 && p in 1..8 && b in 1..4 && (b != 1 || p != 7) && r != null) FormFight(f, p, r, b) else null
            },
            srGone = m.optJSONObject("srx")?.let { o ->                // m160: the Smart Range clean-up (counts only)
                SrGone(o.optInt("m", 0).coerceAtLeast(0), o.optInt("b", 0).coerceAtLeast(0), o.optInt("k", 0).coerceAtLeast(0), o.optInt("p", 0) == 1,
                    o.optInt("h", 0).coerceAtLeast(0))
            },
            faceKeys = m.optJSONObject("face")?.optJSONObject("keys")?.let { k ->
                FACES.mapNotNull { p -> k.optString(p.toString(), "").takeIf { it.isNotEmpty() }?.let { p to it } }.toMap()
            } ?: emptyMap(),
            facePending = m.optJSONObject("face")?.optBoolean("pending", false) == true,
            // m49+ always means the switch (`fight` left out = off); before m49 there was none. Review of m165: the number only - a review's
            // letter tag ("m163a") read as no version, and a left-out `fight` (off) then fell back to the bare `combat` flag
            fightSwitch = if (m.has("fight") || (msg.optString("v").removePrefix("m").takeWhile { it.isDigit() }.toIntOrNull() ?: 0) >= 49)
                m.optBoolean("fight", false) else null,
            faceGiven = m.optJSONObject("face")?.optBoolean("given", false) == true,
            faceRefused = m.optJSONObject("face")?.optBoolean("refused", false) == true,
            paused = m.optBoolean("paused", false),
            attack = m.optJSONObject("sa")?.let { a ->
                val cols = a.optJSONObject("cols")
                fun col(k: String) = cols?.let { c -> if (c.has(k)) c.optInt(k, -1).takeIf { it in 0..39 } else null }
                AttackState(a.optBoolean("on", false), a.optInt("n", 0), a.optInt("full", 0), a.optInt("user", 0), a.optInt("refused", 0),
                    a.optBoolean("pending", false), col("on"), col("off"), a.optBoolean("chosen", false),
                    a.optBoolean("paused", false))
            },
            faceGiveBackCol = m.optJSONObject("face")?.let { f -> if (f.has("gb")) f.optInt("gb", -1).takeIf { it in 0..39 } else null },
            faceArmedLayer = m.optJSONObject("face")?.optJSONObject("armed")?.let { a ->
                FACES.mapNotNull { p -> a.optString(p.toString(), "").takeIf { it.isNotEmpty() }?.let { p to it } }.toMap()
            } ?: emptyMap(),
            faceCc = m.optJSONObject("face")?.let { f -> if (f.has("cc")) f.optBoolean("cc", true) else null },
            faceCcColOn = m.optJSONObject("face")?.optJSONObject("ccCols")?.let { c -> if (c.has("on")) c.optInt("on", -1).takeIf { it in 0..39 } else null },
            faceCcColOff = m.optJSONObject("face")?.optJSONObject("ccCols")?.let { c -> if (c.has("off")) c.optInt("off", -1).takeIf { it in 0..39 } else null },
            dpad = m.optJSONObject("dpad")?.let { d ->
                fun sides(k: String) = d.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it in DPAD_SIDES } } ?: emptyList()
                val cols = d.optJSONObject("cols")
                fun col(k: String) = cols?.let { c -> if (c.has(k)) c.optInt(k, -1).takeIf { it in 0..39 } else null }
                val placed = d.optJSONObject("placed")
                val who = d.optJSONObject("who")
                val dirs = d.optJSONObject("d")
                Dpad(d.optBoolean("on", false), DPAD_SIDES.associateWith { placed?.optBoolean(it, false) == true }, sides("skipped"), sides("taken"),
                    if (d.has("want")) d.optBoolean("want", false) else null, col("on"), col("off"),
                    who?.let { textOrNull(it, "n") }, who?.let { textOrNull(it, "r") }?.let { CharKey.realm(it) },
                    dirs = (1..4).mapNotNull { p -> dirs?.let { textOrNull(it, p.toString()) }?.let { p to it } }.toMap(),
                    aside = textOrNull(d, "aside"),
                    undone = sides("undone"),
                    ct = if (d.has("ct")) d.optInt("ct", 0).coerceIn(0, 1) else null,
                    cc = if (d.has("cc")) d.optInt("cc", 0).coerceIn(0, 1) else null,
                    cs = if (d.has("cs")) d.optInt("cs", 1).coerceIn(0, 1) else null,
                    pv = if (d.has("pv")) d.optInt("pv", 0).let { if (it in PadMapModel.P3_PV_OFF + 1..PadMapModel.P3_PV_LAST) it else 0 } else null,
                    ss = if (d.has("ss")) d.optInt("ss", 0).coerceIn(0, 1) else null,
                    wp = wingsPlace(d.optString("wp", "")),
                    mu = if (d.has("mu")) d.optInt("mu", 0) == 1 else null,
                    cn = if (d.has("cn")) d.optInt("cn", 0) == 1 else null,
                    aw = if (d.has("aw")) d.optInt("aw", 0) == 1 else null,
                    gs = if (d.has("gs")) d.optInt("gs", -1) else null,
                    pl = if (d.has("pl")) d.optInt("pl", 0).coerceIn(0, 1) else null,
                    realmSource = who?.let { textOrNull(it, "rs") },
                    realmHint = who?.let { textOrNull(it, "rh") },
                    cls = who?.let { textOrNull(it, "c") },
                    realmReported = who?.let { textOrNull(it, "rr") },
                    nameCands = who?.takeIf { it.has("nc") }?.optInt("nc", -1)?.takeIf { it >= 0 },
                    unclaimed = who?.takeIf { it.has("uc") }?.optInt("uc", -1)?.takeIf { it >= 0 },
                    guidState = who?.let { textOrNull(it, "gs") },
                    // m182 (Safety k12, the review round 2): each candidate keeps its place in the ADD-ON's list ([KeyPick.Cand.pos],
                    // 1-based): the answer names that place, so a candidate the app drops never shifts another onto its row
                    picks = who?.optJSONArray("pk")?.let { a ->
                        (0 until minOf(a.length(), KeyPick.MAX)).mapNotNull { i ->
                            a.optJSONObject(i)?.let { o ->
                                CharKey.realm(textOrNull(o, "r"))?.let { r -> KeyPick.Cand(r, o.optInt("n", 0).coerceAtLeast(0), i + 1) }
                            }
                        }
                    } ?: emptyList(),
                    loginStamp = who?.takeIf { it.has("ls") }?.optLong("ls", -1L)?.takeIf { it > 0L },
                    adopt = who?.optInt("ad", 0) == 1)
            },
            start = m.optJSONObject("start")?.let { st ->
                StartState(textOrNull(st, "key"), textOrNull(st, "bound"), textOrNull(st, "aside"), st.optBoolean("menu", false), textOrNull(st, "why"),
                    textOrNull(st, "over"))
            },
            // m165: B's pet follow (the add-on leaves out every false)
            petB = m.optJSONObject("pf")?.let { o -> PetB(o.optBoolean("on", false), o.optBoolean("cls", false), o.optBoolean("pet", false), o.optBoolean("b", false),
                o.optBoolean("bf", false)) },
        )
    }

    /** THE D-PAD ROOM BAR. m25 (the user 2026-10-02: "I want this to work just like the in combat bar, and have its own group page that is
     *  on the default layer out of combat"; picks "Left / right only", "as long as it can be toggle off"): OUT of combat the BARE D-pad
     *  left / right drive Home's room bar through the companion's router (no slots; a trigger held = the layer's own buttons); in fights
     *  the D-pad is the game's own. [on] the router holds those keys RIGHT NOW (wanted, out of combat, not aside, read back) -- false in
     *  fights: Cast's page shows only while it is true; [want] this character's choice (null = never asked); [colOn] / [colOff] the
     *  `spells` row columns that switch it (refused in a fight with one red pulse: tap again after it); [name] / [realm] the character
     *  (the once-per-character prompt); [dirs] D-pad position -> what it does (1 "left", 3 "right"; a missing position = the game's own);
     *  [aside] "room" / a game window's name while the router steps aside; [undone] what the one-time ZL+ZR cleanup took on this character
     *  ("left" / "up" / "right": the old m24 DS Bar commands); [ct] m179: this character's top-screen combat bar flag (1 on, 0 off,
     *  null = an older add-on without it); [cc] m187: this character's "Cast bar in fights" (1 Top screen, 0 Bottom screen, null = an
     *  older add-on without it); [cs] m190: this character's swing line with our top cast bar (1 on - the default -, 0 off, null = an
     *  older add-on without it or no key; m188's `gsw`, the game's own swing timer, is gone with the 1523 rule on it).
     *  m24's slot fields ([placed] / [skipped] / [taken]) are empty from m25 on. */
    data class Dpad(val on: Boolean, val placed: kotlin.collections.Map<String, Boolean>, val skipped: List<String>, val taken: List<String>,
                    val want: Boolean?, val colOn: Int?, val colOff: Int?, val name: String?, val realm: String?,
                    val dirs: kotlin.collections.Map<Int, String> = emptyMap(), val aside: String? = null,
                    val undone: List<String> = emptyList(), val ct: Int? = null, val cc: Int? = null, val cs: Int? = null,
                    /** PadMap m198: Edit Home's top-screen preview the add-on shows now (EditPreview's code, 0 = none); null = an older add-on */
                    val pv: Int? = null,
                    /** PadMap m199: single screen mode as the add-on has it now (1 on: the Wings and our top cast bar in fights, our top cast bar
                     *  for every cast out of fights - SingleTop; 0 off); null = an older add-on without it */
                    val ss: Int? = null,
                    /** PadMap m210: the Wings' place for single screen mode the add-on holds now (six values 0-39, SingleLayout.wingsWire's
                     *  order); null = an older add-on without it */
                    val wp: List<Int>? = null,
                    /** PadMap m215: the Wings faded out for a menu over the game (single screen mode, [P4_WINGS_FADE]); null = an older add-on */
                    val mu: Boolean? = null,
                    /** PadMap m221: the cooldown numbers as the add-on holds them now ([P4_CD_NUMBERS_ON]); null = an older add-on */
                    val cn: Boolean? = null,
                    /** PadMap m224: the app draws the top screen's Wings (the add-on's lease, [P4_APP_WINGS]); null = an older add-on */
                    val aw: Boolean? = null,
                    /** issue 699: the Button glyphs the add-on draws ([glyphCode]; -1 none sent yet); null = an older add-on */
                    val gs: Int? = null,
                    /** PadMap m250: the ABXY location the add-on holds ([posCode]: 0 Nintendo, 1 Xbox); null = an older add-on */
                    val pl: Int? = null,
                    /** PadMap m178: where the add-on's realm came from ("live" / "kept" / "none"; m180, Safety k10: "guid", "guid-id",
                     *  "sticky", "live", "hint", "picked", "new", "ask", "none"), null from an older add-on. [realm] is the STORED key's */
                    val realmSource: String? = null,
                    /** PadMap m179 (Safety k7): the game's realm hint ("present" / "none", the diagnostic line), null from an older add-on */
                    val realmHint: String? = null,
                    /** PadMap m179: the character's class token (CombatKeep refuses another class's backup), null = not said */
                    val cls: String? = null,
                    /** PadMap m180 (Safety k10): whether the game reported a realm ("reported" / "empty"), the diagnostic line only */
                    val realmReported: String? = null,
                    /** m180: how many realms the name holds settings under / other names' unclaimed records of this class (counts only) */
                    val nameCands: Int? = null, val unclaimed: Int? = null,
                    /** m180: the GUID against its record ("same" / "server-changed" / "id-changed" / "new" / "unknown"), the line only */
                    val guidState: String? = null,
                    /** m180: the one-time question while the key is ambiguous ([KeyPick]); empty = none (or the key is known) */
                    val picks: List<KeyPick.Cand> = emptyList(),
                    /** m181 (Safety k11): the add-on login's stamp (a number, new at every PLAYER_LOGIN, a /reload's too): the key
                     *  question's "Later" lasts until it changes ([KeyPick.laterMark]); null from an older add-on */
                    val loginStamp: Long? = null,
                    /** m182 (Safety k12): the add-on built this key fresh and nobody chose it (no question asked): only then may the app
                     *  put this name's In-combat backup under another realm into it ([CombatKeep.mayAdopt]); false from an older add-on */
                    val adopt: Boolean = false)
    val DPAD_SIDES = listOf("left", "up", "right")

    /** m37 / m160 START (the padmap's `start`): [key] the game's OPENRADIAL key; [bound] "pause" = Start is the router's (Home's wheel, the
     *  game's radial shut), "menu" = armed for the game's own Game Menu for one press, null = NOT the router's (the game's own radial
     *  opens on it); [aside] the router's step-aside ("room" / a game window); [why] m160: why it is not bound ("toolbar", "menu" (the
     *  Game Menu is open), "radial" (the game's radial is open), "guest" (a guest holds it itself), "window" (m161: Game's wheel over a
     *  game window), "combat" / "refused"); null when bound */
    data class StartState(val key: String?, val bound: String?, val aside: String?, val menu: Boolean = false, val why: String? = null,
                          /** m161: the add-on's "Start over game windows": "game" = Game's wheel, null = Our wheel */
                          val over: String? = null)


    /** One fight face's cooldown (PadMap m12 `facecd`; the user 2026-10-01, the game's dark sweep): [dur] seconds long, [left] seconds left
     *  when the addon sent it; [gcd] the global cooldown; [estimated] the length is the companion's (the game hides it in combat: the
     *  tooltip's, or one learned out of combat). */
    data class FaceCd(val dur: Double, val left: Double, val gcd: Boolean, val estimated: Boolean)

    /** The `facecd` message: position (5 X / 6 Y / 8 A) -> its running cooldown; EMPTY = none runs (clear every face). Null when it is
     *  not one. Each message is the whole state: a position not in it has none. */
    fun parseCd(msg: JSONObject): kotlin.collections.Map<Int, FaceCd>? {
        if (msg.optString("type") != "facecd") return null
        val k = msg.optJSONObject("k") ?: return emptyMap()
        return FIGHT_POS.mapNotNull { p ->
            k.optJSONObject(p.toString())?.let { o ->
                val d = o.optDouble("d", 0.0); val l = o.optDouble("l", 0.0)
                if (d > 0 && l > 0 && l <= d + 0.001) p to FaceCd(d, l, o.optBoolean("g", false), o.optBoolean("e", false)) else null
            }
        }.toMap()
    }

    /**
     * m190 HOLD TO CAST: the `holdcd` message - each hold spell's running cooldown by its place ("<layer>:<pos>", layer bare / lt / rt /
     * ltrt) -> the key layer * 8 + position - 1 (Home's band index); EMPTY = none runs. Null when it is not one. The whole state each time.
     */
    fun parseHoldCd(msg: JSONObject): kotlin.collections.Map<Int, FaceCd>? = parsePlaceCds(msg, "k")

    /** PadMap m243 (the user, 2026-12-14: "finish those other things"): the same `holdcd` message's `x` - each place's IN MELEE spell's
     *  own running cooldown (In combat's; a spell, a macro's spell now) by the same keys; EMPTY = none runs (an add-on before m243 too).
     *  Home's face wearing the In melee spell sweeps by it, never by its Press's ([CastView.swapCooldowns]) */
    fun parseSwapCd(msg: JSONObject): kotlin.collections.Map<Int, FaceCd>? = parsePlaceCds(msg, "x")

    private fun parsePlaceCds(msg: JSONObject, field: String): kotlin.collections.Map<Int, FaceCd>? {
        if (msg.optString("type") != "holdcd") return null
        val k = msg.optJSONObject(field) ?: return emptyMap()
        val out = HashMap<Int, FaceCd>()
        for (place in k.keys()) {
            val parts = place.split(':')
            val key = parts.takeIf { it.size == 2 }?.let { HoldCast.keyOf(it[0], it[1].toIntOrNull() ?: 0) } ?: continue
            val o = k.optJSONObject(place) ?: continue
            val d = o.optDouble("d", 0.0); val l = o.optDouble("l", 0.0)
            if (d > 0 && l > 0 && l <= d + 0.001) out[key] = FaceCd(d, l, false, o.optBoolean("e", false))
        }
        return out
    }

    /**
     * ActionBar tcd1 (GitHub issues 602 / 630, "Please make the ZL/ZR actions show cooldowns"): the `trigcd` message - each TRIGGER
     * layer place's running cooldown or GCD ("<layer><pos>", layer lt / rt / lr, position 1-8) -> the band's key layer * 8 + position - 1
     * (lt = 1, rt = 2, lr = 3: [HomeFightFace.cmdKey]'s); EMPTY = none runs. Null when it is not one. The whole state each time.
     * Issue 720 (tcd2): layer n = 0, the BARE layer's own slots (the bare D-pad's with the toolbar off: their time in a fight); its fight
     * spells are `facecd`'s.
     */
    fun parseTrigCd(msg: JSONObject): kotlin.collections.Map<Int, FaceCd>? {
        if (msg.optString("type") != "trigcd") return null
        val k = msg.optJSONObject("k") ?: return emptyMap()
        val out = HashMap<Int, FaceCd>()
        for (place in k.keys()) {
            val li = TRIG_LAYERS.indexOf(place.dropLast(1))
            val pos = place.takeLast(1).toIntOrNull() ?: 0
            if (li < 0 || pos !in 1..8) continue
            val o = k.optJSONObject(place) ?: continue
            val d = o.optDouble("d", 0.0); val l = o.optDouble("l", 0.0)
            if (d > 0 && l > 0 && l <= d + 0.001) out[li * 8 + pos - 1] = FaceCd(d, l, o.optBoolean("g", false), o.optBoolean("e", false))
        }
        return out
    }
    private val TRIG_LAYERS = listOf("n", "lt", "rt", "lr")

    /** m190 (the user, 2026-11-24: "You should only be able to bind a hold on a button that has something already"): the button does
     *  something - its own spell / item / macro / command, an In combat entry, or a base face's game action (PadMap holdOk). m194: never
     *  a game binding there (Bind's "a binding on a button": its chord is the game's own command, the add-on's router never hears that
     *  press, so a hold could never fire) and never B. A chosen form's entry: its place's ([Slot.placeHold], the 1667 review) */
    fun holdable(sl: Slot?): Boolean = sl != null && sl.pos != 7 && (sl.placeHold ?: (sl.kind != Kind.BIND &&
        (sl.kind != Kind.NONE || sl.fight != null || sl.combat != null)))

    /** m190: the hold spell at set (1-4) / position (1-8) of [map] (its slot's `h`), or null */
    fun holdAt(map: Map, set: Int, pos: Int): Ref? = slot(map, set, pos)?.hold

    /** Home's mapping onto the app's clock: the cooldown started (dur - left) before the message ARRIVED ([arrivalMs], elapsedRealtime) */
    fun cdStartMs(cd: FaceCd, arrivalMs: Long): Long = arrivalMs - Math.round((cd.dur - cd.left) * 1000.0)
    fun cdDurMs(cd: FaceCd): Long = Math.round(cd.dur * 1000.0)

    /** The `padack` message; null when it is not one. */
    fun parseAck(msg: JSONObject): Ack? {
        if (msg.optString("type") != "padack") return null
        val op = msg.optString("op", "")
        if (op.isEmpty()) return null
        return Ack(op, msg.optBoolean("ok", false), textOrNull(msg, "why"), intOrNull(msg, "s"), intOrNull(msg, "idx"), textOrNull(msg, "kind"),
            msg.optString("what", "").takeIf { it.isNotEmpty() }, textOrNull(msg, "n"))
    }

    /** The button at a set (1-4) and position (1-8); null off the map. */
    fun slot(map: Map, set: Int, pos: Int): Slot? =
        if (isStick(pos)) map.sticks.firstOrNull { it.set == set }?.slots?.firstOrNull { it.pos == pos } ?: Slot(pos, null, Kind.NONE, null, null, 0, stick = stickWord(pos))
        else map.sets.firstOrNull { it.set == set }?.slots?.firstOrNull { it.pos == pos }

    /** m150 STICK BUTTONS (GitHub #78, PadMap m150 / PadTabCtl p49): L3 = position 9, R3 = 10 (WoW Defaults only); m157 / p52: a spell,
     *  a command, an item or a mount too (the add-on's own button per stick), as well as the game bindings */
    const val POS_L3 = 9
    const val POS_R3 = 10
    val STICKS = listOf(POS_L3, POS_R3)
    fun isStick(pos: Int) = pos == POS_L3 || pos == POS_R3
    fun stickWord(pos: Int) = if (pos == POS_L3) "L3" else "R3"
    /** the game's glyph for a stick press */
    fun stickGlyph(pos: Int) = if (pos == POS_L3) "gen_lstickin" else "gen_rstickin"
    /** a finger's pick of stick [pos]: the one-shot talentn 38 pick, then button code 1 / 2 (PadTabCtl p49 reads them as 9 / 10) */
    fun stickCells(pos: Int): List<Pair<String, Int>> = listOf(ROW_LAYOUT to COL_COMMANDS_FROM_12, ROW to colPos(pos - 8))

    /** The button can be changed: not one of the game's fixed four, and no fight on. */
    fun changeable(map: Map, set: Int, pos: Int): Boolean =
        !map.combat && slot(map, set, pos)?.let { it.kind != Kind.FIXED && it.storage != null } == true

    /** What a put would REPLACE on that button (the Replace box names it); null when the button is empty. */
    fun replaces(map: Map, set: Int, pos: Int): Slot? = slot(map, set, pos)?.takeIf { it.kind != Kind.NONE && it.kind != Kind.FIXED }

    /** a command as the room shows it: the spell radials' wear their radial's own name and icon (RadialMeta installs it) */
    @Volatile var dress: (Command) -> Command = { it }

    fun command(map: Map, key: String): Command? = map.commands.firstOrNull { it.key == key }?.let(dress)

    /** Putting this command makes a NEW macro (one of the user's General Macros; the room says so and asks first). */
    fun needsMacro(map: Map, key: String): Boolean = command(map, key)?.made == false

    /** No General Macro slot is left: a command not made yet cannot be put. */
    fun macrosFull(map: Map): Boolean = map.general?.let { g -> g.max != null && g.n >= g.max } == true

    /** No Character Macro slot is left: a NEW combat button cannot be made (an existing one is still edited). */
    fun charFull(map: Map): Boolean = map.character?.let { c -> c.max != null && c.n >= c.max } == true

    /** The combat view can change this button: a spell, an empty button, or a combat button (an item or another macro: a spell first). */
    fun combatable(slot: Slot?): Boolean = slot != null && (slot.kind == Kind.SPELL || slot.kind == Kind.NONE || slot.kind == Kind.COMBAT)

    /** A base X / Y / A (the game's Interact / Inspect / Jump): the combat view gives it a spell for fights. B (7) stays the game's Back. */
    /** m232: the bare B too - on the In combat tab it takes a binding as X / Y / A do (its hold is Back, locked) */
    fun isFace(slot: Slot?): Boolean = slot != null && slot.kind == Kind.FIXED && (slot.pos in FACES || slot.pos == 7)
    val FACES = setOf(5, 6, 8)
    /** m75: every base position a fight spell is drawn on (the D-pad's In-combat spells and X / Y / A): their cooldowns come in `facecd` */
    val FIGHT_POS = setOf(1, 2, 3, 4, 5, 6, 8)

    /** A face button has a fight spell but the game had no key on it when the addon set it up: it will not cast (the room says so). */
    fun faceUnbound(map: Map, slot: Slot?): Boolean = isFace(slot) && slot!!.pos != 7 && slot.fight != null && !map.facePending && map.faceKeys[slot.pos] == null   // m232: B is the router's

    /** The spells already on a button, which the combat view leaves out of its list (as the addon's rows do). */
    fun onButton(slot: Slot?): Set<Int> = buildSet {
        if (slot == null) return@buildSet
        if (slot.kind == Kind.SPELL) slot.id?.let { add(it) }
        slot.combat?.id?.let { add(it) }
        slot.otherwise?.id?.let { add(it) }
        slot.fight?.id?.let { add(it) }
    }

    /** The macro on a button is one of the companion's commands: that command (its full name and line are shown); null otherwise. */
    fun commandOn(map: Map, slot: Slot): Command? = when {
        slot.kind == Kind.COMMAND -> map.commands.firstOrNull { it.key == slot.key }
            ?: slot.key?.let { Command(it, slot.name ?: it, slot.icon, true, null) }                // m41: the overlay's own words
        slot.kind != Kind.MACRO || slot.id == null -> null
        else -> map.commands.firstOrNull { it.macroIndex == slot.id }
    }?.let(dress)

    // ---------------------------------------------------------------- m41 S1: THE CLEAN-UP (`padclean`)

    /** One button the clean-up changes: [kind] "attack" / "combat" (its spell or item [back] goes on it; none = emptied) or "command"
     *  ([cmd] stays there as the overlay, without its macro); [what] the macro on it now. [page] / [set] / [pos] where it is. */
    data class CleanSlot(val storage: Int, val page: Int, val set: Int, val pos: Int, val kind: String, val what: String?, val back: String?,
                         val cmd: String?,
                         /** m43: an old combat button's fight spell, kept as the overlay */
                         val fight: String? = null)
    /** The clean-up's plan for the character [who] ("Name-Realm"): [n] this character's things (0 = nothing left: no button); the buttons,
     *  and [char] this character's macros of ours that go; [why] "login" / "ask" / "done"; [fight] in a fight; [shared] the account-wide
     *  ones, their own step (m42) */
    data class Clean(val n: Int, val slots: List<CleanSlot>, val char: List<String>, val who: String?, val why: String?, val fight: Boolean,
                     val shared: Shared = Shared(emptyList(), emptyList(), emptyList(), false))
    /** m42 (the user's answer 2026-10-09 "Last, separately"): the shared General DS macros left ([names]), the characters still holding
     *  one ([users]), the characters DS Forever knows but has not checked since that update ([unchecked]); [ok] their own step can run */
    data class Shared(val names: List<String>, val users: List<String>, val unchecked: List<String>, val ok: Boolean)

    /** The `padclean` message (PadMap m41 S1); null when it is not one. */
    fun parseClean(msg: JSONObject): Clean? {
        if (msg.optString("type") != "padclean") return null
        fun names(k: String): List<String> = msg.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() } }
            ?: emptyList()
        val slots = objects(msg.optJSONArray("slots")).mapNotNull { o ->
            val s = intOrNull(o, "s"); val k = textOrNull(o, "kind")
            if (s == null || k == null) null
            else CleanSlot(s, o.optInt("page", 1), o.optInt("set", 1), o.optInt("pos", 1), k, textOrNull(o, "what"), textOrNull(o, "back"), textOrNull(o, "cmd"),
                textOrNull(o, "fight"))
        }
        val char = names("char")
        val sh = msg.optJSONObject("shared")
        fun list(k: String): List<String> = sh?.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() } }
            ?: emptyList()
        val shared = Shared(list("names"), list("users"), list("unchecked"), sh?.optBoolean("ok", false) == true)
        return Clean(msg.optInt("n", slots.size + char.size), slots, char, textOrNull(msg, "who"), textOrNull(msg, "why"), msg.optBoolean("fight", false),
            shared)
    }

    // ---------------------------------------------------------------- the controller half (`padtabctl`, PadTabCtl.lua p2)

    /** The chooser the controller has open: [list] "spells" / "commands", [row] 1-based, [id] what the row is (a spell id as text,
     *  a command key, "clear"); the app finds the row in ITS list by [id]. */
    /** p11: [list] "spells" / "general" / "extra" (an older addon's "commands" is read as "extra"); [tabs] = the cursor on its tab row */
    data class Chooser(val list: String, val row: Int, val id: String?, val tabs: Boolean = false,
                       /** p26 (b-bind-combat-toggle): the chooser puts on the In combat layout (true) or the normal one; null = an older add-on */
                       val fight: Boolean? = null,
                       /** p59 HOLD TO CAST: the chooser puts the button's HOLD spell (Y on a button) */
                       val hold: Boolean = false,
                       /** p75 THE MELEE / RANGE SWAP: the chooser puts the button's SWAP (p76: its In melee row, In combat only) */
                       val swap: Boolean = false)

    /** A box the controller opened: [kind] "replace" / "make" / "clear" / "full"; [what] a spell id as text or a command key;
     *  [thing] "spell" / "command" / "clear". */
    data class Box(val kind: String, val what: String?, val thing: String?)

    data class Ctl(
        val on: Boolean,
        val focus: String,          // "buttons" or "sets"
        val set: Int,               // 1-4, chosen by touch or the set buttons
        val shown: Int,             // the set a press lands in (a held trigger's)
        val pos: Int,               // 1-8
        val page: Int,
        val chooser: Chooser?,
        val box: Box?,
        val swap: Boolean,          // the addon moves among the buttons as Nintendo draws them
        val note: String?,
        val view: String = "normal",  // the TAB (p9): "normal" = WoW Defaults, "ds", "combat" = In combat
        /** p9: the tab row's cursor (1-3), the tab's switch under the cursor (1-based), the set row's cursor (2-4: ZL / ZR / ZL + ZR), the
         *  DS tab's D-pad place (1-4: left / up / right / down) */
        val tcur: Int = 1,
        val sw: Int = 1,
        val scur: Int = 2,
        val dpos: Int = 2,
        /** p9 MOVE: the button picked up (null = nothing carried) */
        val carry: Carry? = null,
        /** p16 THE SPELL RADIAL's tab (the user's picks 2026-10-07: "A: You choose" -- up to 8 per page, 3 pages, filled in the Controller room like buttons): its page on show (1-3) and that page's 8 slices' spell ids (0 = empty), slice 1 up,
         *  clockwise, as Home's wheel */
        val rpage: Int = 1,
        val rad: List<Int> = emptyList(),
        /** p40 SEVERAL SPELL RADIALS (Radial.lua q2; the user's picks 2026-11-08): [rpage] = the radial on show (its slot 1..6, 0 = none),
         *  [rad] its spells in order; the radials that exist ([rslots]), the plates' cursor ([rplate], 1-based over the radials + New), the
         *  settings row ([rrow]: 1 Name, 2 Icon, 3 Opening, 4 Delete), an open Name / Icon box ([rbox] "rname" / "ricon"), the add-on's
         *  last event ([rev], numbered [revn]: "name", "icon", "mode", "key:<PAD...>"), a Delete waiting for its second A ([rdel]) */
        val rslots: List<Int> = emptyList(),
        val rplate: Int = 1,
        val rrow: Int = 1,
        /** feat/button-modes (PadTabCtl p68) -> feat/ctl-skill-gear (p71): the gear under the controller's cursor while the focus is
         *  "modes" (its place in the gears' list), 0 none */
        val mrow: Int = 0,
        /** p76: that gear's own row (the doc's `mg`: 1 the Press row's, 2 the Hold row's, 3 the In melee row's), 0 none / an older add-on */
        val mg: Int = 0,
        /** p74 THE SKILLS: the skill under the controller's cursor while the focus is "skills" (1 Press, 2 Hold, p75 / p76: 3 In melee),
         *  0 none */
        val krow: Int = 0,
        /** p75 / p76: the chosen button has the In melee row (the doc's `xr`: the In combat tab, the character's In melee spells On, not
         *  B, not a stick, not a binding) */
        val xr: Boolean = false,
        /** p71 THE SKILL'S PAGE: open by the controller (focus "sheet"): 1 the Press skill's, 2 the Hold skill's, 3 the In melee spell's
         *  (p76; 0 none), and its row under the cursor (1-based, PadTabPage.sheetRows' order) */
        val sheet: Int = 0,
        val srow: Int = 0,
        val rbox: String? = null,
        val revn: Int = 0,
        val rev: String? = null,
        val rdel: Boolean = false,
        /** p29 (f-combat-forms): the In combat tab's chosen form (its spell id; null = Caster) and the form row's cursor (0 = Caster) */
        val form: Int? = null,
        val fcur: Int? = null,
        /** PARTY MODE's tab (PadTabCtl p37, party_design.md B): the place on the diamonds (the router's 1..8: 1-4 the D-pad's left /
         *  up / right / down, 5 X, 6 Y, 7 B, 8 A), the focus ("tabs" / "sets" / "touch" / "diam" / "right"), the right page's row
         *  (0-based), the layer on show (1 base, 2 ZL, 3 ZR, 4 both), the Touch row's tile (1 Touch, 2 Hold) */
        val ppos: Int = 8,
        val pfocus: String = "diam",
        val pright: Int = 0,
        val pset: Int = 1,
        val ptouch: Int = 1,
        /** p55 CONTROLLER | TAP TO CAST: the view's top tab ("normal" for WoW Defaults > Tap to cast, "combat" for In combat > Tap to
         *  cast), the Show tap-to-cast presses ([cbsn]: the app flips castBarCombat once per count) and the bar-Off "Turn on" presses
         *  ([cbon]), the add-on's copies of Show in combat ([cbShow]) and of the bar Off ([cbOff]) */
        val top: String = "normal",
        val cbsn: Int? = null,
        val cbon: Int? = null,
        val cbShow: Boolean = false,
        val cbOff: Boolean = false,
        /** p56 SITUATIONS FIRST: the "Bar in Party mode" presses ([cbpn]: the app flips castBarPartyShow once per count), the add-on's copy
         *  of it ([cbPShow]); on Party mode's bar ("pbar") the party page's place and layer ([pbarPos] / [pbarSet]) for its left side */
        val cbpn: Int? = null,
        val cbPShow: Boolean = true,
        val pbarPos: Int? = null,
        val pbarSet: Int? = null,
        /** p58: Extra's open categories (the doc's `xo`, "cmd,ds"; CG.CATS keys); null = an add-on before p58 */
        val xo: Set<String>? = null,
        /** the add-on's PadTabCtl version (the doc's `v`, "p67" -> 67); null = not said */
        val cv: Int? = null,
        /** p70: General's FOLDED sections (the doc's `gf`, "prof,mount"; ChooserTabs.GCATS keys); empty = all open */
        val gf: Set<String> = emptySet(),
    ) {
        /** PadTabCtl p67: the chooser has its own Mounts tab (ChooserTabs.mountsTab) */
        val mountsTab: Boolean get() = ChooserTabs.mountsTab(cv)
        /** PadTabCtl p70: General holds Professions and Mounts as folding sections (ChooserTabs.merged) */
        val merged: Boolean get() = ChooserTabs.merged(cv)
        /** p55: the In combat > Tap to cast page (the bar's in-combat layer) */
        val cbFight: Boolean get() = view == "cbfight"
        /** p56: the cursor is on a situation's bar (Out of combat's, In combat's, Party mode's) */
        val onBar: Boolean get() = isBar(view)
    }
    /** the button Move carries: its set (1-4), its place (1-8), its bar page */
    data class Carry(val set: Int, val pos: Int, val page: Int)

    fun parseCtl(msg: JSONObject): Ctl? {
        if (msg.optString("type") != "padtabctl") return null
        val c = msg.optJSONObject("c") ?: return null
        val ch = c.optJSONObject("chooser")
        val bx = c.optJSONObject("box")
        return Ctl(
            on = c.optBoolean("on", false),
            focus = c.optString("focus", "buttons").ifEmpty { "buttons" },
            set = c.optInt("set", 1).coerceIn(1, 4),
            shown = c.optInt("shown", c.optInt("set", 1)).coerceIn(1, 4),
            pos = c.optInt("pos", 1).coerceIn(1, 10),             // m150: 9 / 10 = L3 / R3
            page = c.optInt("page", 1).coerceIn(1, 3),
            chooser = ch?.let { Chooser(it.optString("list", "spells").let { l -> if (l == "commands" || l == "dstool") "extra" else l },   // p58: DS is Extra's
                it.optInt("row", 1).coerceAtLeast(1), textOrNull(it, "id"), it.optBoolean("tabs", false),
                if (it.has("fight")) it.optBoolean("fight", false) else null, hold = it.optBoolean("hold", false),   // p59
                swap = it.optBoolean("swap", false)) },                                                                 // p75
            box = bx?.let { b -> textOrNull(b, "kind")?.let { Box(it, textOrNull(b, "what"), textOrNull(b, "thing")) } },
            swap = c.optString("lay", "swap") != "plain",
            note = textOrNull(c, "note"),
            view = when (c.optString("view", "normal")) { "combat" -> "combat"; "ds" -> "ds"; "radial" -> "radial"; "party" -> "party"; "castbar" -> "castbar"; "cbfight" -> "cbfight"; "pbar" -> "pbar"; "castbar2" -> "castbar2"; "castbar3" -> "castbar3"; else -> "normal" },
            tcur = c.optInt("tcur", 1).coerceIn(1, TABS.size),
            sw = c.optInt("sw", 1).coerceAtLeast(1),
            scur = c.optInt("scur", 2).coerceIn(2, 4),
            dpos = c.optInt("dpos", 2).coerceIn(1, 4),
            carry = c.optJSONObject("carry")?.let { Carry(it.optInt("set", 1).coerceIn(1, 4), it.optInt("pos", 1).coerceIn(1, 8),
                                                         it.optInt("page", 1).coerceIn(1, 6)) },
            rpage = c.optInt("rpage", 1).coerceIn(0, 6),
            rad = c.optJSONArray("rad")?.let { a -> List(minOf(8, a.length())) { i -> a.optInt(i, 0) } } ?: emptyList(),
            form = intOrNull(c, "form")?.takeIf { it > 0 },
            fcur = intOrNull(c, "fcur"),
            ppos = c.optInt("ppos", 8).coerceIn(1, 8),
            pfocus = c.optString("pfocus", "diam").ifEmpty { "diam" },
            pright = c.optInt("pright", 0).coerceAtLeast(0),
            pset = c.optInt("pset", 1).coerceIn(1, 4),
            ptouch = c.optInt("ptouch", 1).coerceIn(1, 2),
            rslots = c.optJSONArray("rslots")?.let { a -> List(a.length()) { i -> a.optInt(i, 0) }.filter { it in 1..6 } } ?: emptyList(),
            rplate = c.optInt("rplate", 1).coerceIn(1, 7),
            rrow = c.optInt("rrow", 1).coerceIn(1, 4),
            mrow = c.optInt("mrow", 0).coerceIn(0, 3),
            mg = c.optInt("mg", 0).coerceIn(0, 3),
            krow = c.optInt("krow", 0).coerceIn(0, 3),
            xr = c.optInt("xr", 0) == 1,
            sheet = c.optInt("sheet", 0).coerceIn(0, 3),
            srow = c.optInt("srow", 0).coerceIn(0, 9),
            rbox = textOrNull(c, "rbox"),
            revn = c.optInt("revn", 0),
            rev = textOrNull(c, "rev"),
            rdel = c.optBoolean("rdel", false),
            top = when (c.optString("top", "")) { "combat" -> "combat"; "radial" -> "radial"; "party" -> "party"; "normal" -> "normal"; else -> topOf(c.optString("view", "normal")) },
            cbsn = intOrNull(c, "cbsn"), cbon = intOrNull(c, "cbon"),
            cbShow = c.optInt("cbs", 0) == 1, cbOff = c.optInt("cboff", 0) == 1,
            cbpn = intOrNull(c, "cbpn"), cbPShow = if (c.has("cbpn")) c.optInt("cbps", 0) == 1 else true,
            pbarPos = c.optJSONObject("pbar")?.optInt("ppos", 8)?.coerceIn(1, 8),
            pbarSet = c.optJSONObject("pbar")?.optInt("pset", 1)?.coerceIn(1, 4),
            xo = if (c.has("xo")) c.optString("xo", "").split(",").filter { it.isNotEmpty() }.toSet()
                 else if ((msg.optString("v").removePrefix("p").takeWhile { it.isDigit() }.toIntOrNull() ?: 0) >= 57) emptySet() else null,
            cv = msg.optString("v").removePrefix("p").takeWhile { it.isDigit() }.toIntOrNull(),
            gf = c.optString("gf", "").split(",").filter { it.isNotEmpty() }.toSet(),
        )
    }

    /** p55: a view's top tab (its situation); p56: a situation's bar view belongs to it ("pbar" = Party mode's) */
    fun topOf(view: String): String = when (view) { "castbar", "castbar2", "castbar3", "ds" -> "normal"; "cbfight" -> "combat"; "pbar" -> "party"; else -> view }
    /** p56: the bar view of situation [top] (null: the Spell radial has none) and its controller view */
    fun barOf(top: String): String? = when (top) { "normal" -> "castbar"; "combat" -> "cbfight"; "party" -> "pbar"; else -> null }
    fun isBar(view: String): Boolean = view == "castbar" || view == "cbfight" || view == "pbar" || view == "castbar2" || view == "castbar3"

    /** A note the addon writes for a TOUCH pick or action (the app's own): the app's open chooser or box stays. Any other note is the
     *  controller's, and the controller wins. */
    fun touchNote(note: String?): Boolean = note == null || note.startsWith("touch-") || note in setOf(
        "layout", "enter", "leave", "put", "cleared", "spell-not-in-book", "stays-back", "fixed", "cb-tab", "cb-show")      // p53: the bar setting; p55: Show in combat

    /**
     * Where button [pos] (1-8) is DRAWN in its diamond: 0 left, 1 up, 2 right, 3 down. The D-pad's 1-4 are left / up / right / down; the face
     * buttons 5-8 (the game's PAD3 / PAD4 / PAD2 / PAD1) are left / top / right / bottom, except on a Nintendo print, where the Cast room's
     * rule (proven on the Thor) swaps them: X (5) on top, Y (6) on the left, B (7) at the bottom, A (8) on the right.
     */
    fun drawnSpot(pos: Int, swap: Boolean): Int = when {
        pos <= 4 -> pos - 1
        pos > 8 -> 3                                                    // m150: L3 / R3 sit low (PadDiamonds places them itself)
        !swap -> pos - 5
        else -> intArrayOf(1, 0, 3, 2)[pos - 5]
    }

    // THE TOUCH CELLS (the pad owner's YES 2026-09-30): the Controller tab's codes ride spells' own `talents` row, column 11 + code;
    // the layout pick is on `talentn` (36 plain, 37 Nintendo). Picks are no-action taps; clear and a command are the ONE game action.
    const val ROW = "talents"
    /** the Spellbook's own row (open 0, close 1, giveback [Map.faceGiveBackCol], the spells' Bind columns) */
    const val ROW_SPELLS = "spells"
    const val ROW_LAYOUT = "talentn"
    fun colSet(set: Int) = 10 + set.coerceIn(1, 4)              // codes 0-3
    fun colPos(pos: Int) = 14 + pos.coerceIn(1, 8)              // codes 4-11
    fun colPage(page: Int) = 22 + page.coerceIn(1, 3)           // codes 12-14
    const val COL_CLEAR = 26                                    // code 15
    fun colCommand(index: Int) = 26 + index.coerceIn(1, 11)     // codes 16-26: the command's place in the list, 1-based
    const val COL_OPENED = 38                                   // code 27: the tab opened by touch
    const val COL_LEFT = 39                                     // code 28: the tab left by touch
    fun colLayout(swap: Boolean) = if (swap) 37 else 36
    /** `talentn` 39: the next spell / clear is for the COMBAT layer (a no-action pick before ONE action, p5) */
    const val COL_COMBAT_LAYER = 39
    /** `talentn` 38: the NEXT command code counts from command 12 (the companion's bar commands; the talents row is full), one-shot */
    const val COL_COMMANDS_FROM_12 = 38

    // p9 THE PADTAB ROW (the pad owner's YES 2026-10-07, Book b22): the Controller room's tabs and Move by touch. Plain; 4 is the ONE
    // game action (refused in a fight with an ack), the rest are no-action picks
    const val ROW_PADTAB = "padtab"
    /** p35: the Home Bar command (Spells' DSHOME): drawn with the bar's own swirl everywhere */
    const val HOME_KEY = "DSHOME"
    /** PadMap m170 (the user's picks, 2026-11-17): "Push to talk (hold)" (Hub hub58's WowCompanionPadTalk, [HoldTalk.ptt]) and "Polestar
     *  menu" (WowCompanionPadPolestarMenu) */
    const val PTT_KEY = "DSPTT"
    const val PS_MENU_KEY = "DSPSMENU"
    /** the kit picture a DS Forever command draws in the app instead of its file icon (null = its file icon): Home Bar the bar's swirl
     *  (p35), push to talk the Chat picture with the hold's microphone ([UiKit.CMD_PTT_ART]), the Polestar menu the Quests room's
     *  picture (the pause wheel's Polestar slices wear it too) */
    fun kitArt(key: String?): String? = when (key) {
        HOME_KEY -> "home_live_base"
        PTT_KEY -> UiKit.CMD_PTT_ART
        PS_MENU_KEY -> "ricon_quests"
        else -> null
    }
    /** 0-2: WoW Defaults, DS, In combat; p16 / b29: 10 = the 4th tab, the spell radial (the pad owner's YES: 11-39 stay refused) */
    fun colTab(tab: Int) = if (tab >= 5) COL_PARTY_TAB else if (tab >= 4) 10 else tab.coerceIn(1, 3) - 1
    /** PARTY MODE (Book b47, PARTY_BUILD.md 2.3): padtab 26 shows the Party mode tab (the app taps partycfg.pad.ptab.tab when it has it) */
    const val COL_PARTY_TAB = 26
    const val COL_CARRY = 3                                     // pick up the chosen button (Move)
    const val COL_PLACE = 4                                     // place / swap onto the chosen button (ONE game action)
    const val COL_CANCEL = 5                                    // put the carried button back (p20: also closes the controller's clean-up box)
    /** m41 S1 (PadTabCtl p19, Book b31): the clean-up's list (a fresh `padclean`, a pick) and its run (ONE action, after the room's box) */
    const val COL_CLEAN_LIST = 11
    const val COL_CLEAN_RUN = 12
    /** m42 (PadTabCtl p21, Book b32): the shared DS macros' run (ONE action, after the room's box) */
    const val COL_CLEAN_SHARED = 13
    /** b41 / p29 (f-combat-forms): the In combat tab's form row by touch: 15 = Caster, 16-25 = the forms in the game's order (a pick) */
    fun colForm(k: Int) = 15 + k.coerceIn(0, 10)
    /** the In combat entry a button's view carries: a base X / Y / A's fight spell, an overlay fight entry; null = none */
    fun fightRef(sl: Slot?): Ref? = when {
        sl == null -> null
        isFace(sl) -> sl.fight
        sl.kind == Kind.COMBAT && sl.ov -> sl.combat
        else -> null
    }

    /**
     * m188 SHOW WHAT'S ON TOP (the tester, 2026-11-23: "couldn't use any macros on LT or RT with a face button"; the user's picks "Show
     * what's on top" and "In combat wins" - the order is kept, only shown): one of our overlays sits over the player's own macro on
     * [sl] - an In combat entry (it casts there in fights) or a command (it runs there, in and out of fights). Null = none (or an older
     * add-on without `um`). The Controller room's line and the mark on Home's and the room's button.
     */
    fun overMacro(sl: Slot?): String? = when {
        sl == null || !sl.overMacro -> null
        sl.kind == Kind.COMBAT && sl.ov -> sl.combat?.name?.let { "In combat: $it casts here in fights, over your macro" }
            ?: "In combat: a spell casts here in fights, over your macro"
        sl.kind == Kind.COMMAND -> "DS Forever's ${sl.name ?: sl.key ?: "command"} runs here, over your macro"
        else -> null
    }
    /** m188: every set's slot (sets 1-4, positions 1-8) with [overMacro], by HomeFightFace.cmdKey (Home's bars, Cast's cell index) */
    fun overMacroKeys(map: Map): Set<Int> = map.sets.filter { it.set in 1..4 }.flatMap { st ->
        st.slots.filter { it.pos in 1..8 && overMacro(it) != null }.map { (st.set - 1) * 8 + (it.pos - 1) }
    }.toSet()

    /** m190 HOLD TO CAST: every place's hold spell on the page shown, by Home's band key (layer * 8 + position - 1; layer 0 none, 1 LT,
     *  2 RT, 3 LT + RT): the corner badge's picture */
    fun holdRefs(map: Map, combat: Boolean = false): kotlin.collections.Map<Int, Ref> = map.sets.filter { it.set in 1..4 }.flatMap { st ->
        // (never B, position 7: the 1532 audit - the add-on never exports one, and the drawing never shows one either)
        st.slots.filter { it.pos in 1..8 && it.pos != 7 && it.holdOf(combat) != null }.map { (st.set - 1) * 8 + (it.pos - 1) to it.holdOf(combat)!! }
    }.toMap()

    /** p75 THE MELEE / RANGE SWAP (PadMap m240): every place's swap on the tab the press takes now ([combat]: In combat's), keyed as
     *  [holdRefs] (layer * 8 + position - 1); never B (the add-on has none there); Home draws them while the add-on's `swap` word is on */
    fun swapRefs(map: Map, combat: Boolean = false): kotlin.collections.Map<Int, Ref> = map.sets.filter { it.set in 1..4 }.flatMap { st ->
        st.slots.filter { it.pos in 1..8 && it.pos != 7 && it.swapOf(combat) != null }.map { (st.set - 1) * 8 + (it.pos - 1) to it.swapOf(combat)!! }
    }.toMap()

    /** m55: form [form]'s own In-combat spell on bare-set position [pos], or null; PadMap m204: on set [set] (every layer has its own) */
    fun formFight(map: Map, form: Int, pos: Int, set: Int = 1): Ref? =
        map.formFights.firstOrNull { it.form == form && it.pos == pos && it.set == set }?.ref

    /** PadMap m204 / PadTabCtl p64: the Controller room's In combat button [p] of set [s] with form [form] chosen - that form's own entry
     *  (empty = the caster's fights there); B on the bare set stays the game's Back (null: the bar's own slot). The 1667 review: its
     *  Press is the form's, and everything the add-on keeps by PLACE (OV.hold.key, whatever the form) is the place's own - its hold
     *  spells with their settings (`h` / `hc`), its skill alerts (`al`: the press's, the hold's, the In melee spell's), its In melee
     *  spell (`xc`) - and whether the place may take a hold (holdOk: the bar's own slot), so the In melee row, the Hold row, their gears,
     *  pages and the choosers' Clear say what the add-on does */
    fun formSlot(map: Map, form: Int, s: Int, p: Int): Slot? {
        if (s == 1 && p == 7) return null
        val r = formFight(map, form, p, s)
        val own = if (r != null) Slot(p, null, Kind.COMBAT, r.id, r.name, r.icon, combat = r, ov = true)
                  else Slot(p, null, Kind.NONE, null, null, 0)
        val place = slot(map, s, p)
        return own.copy(hold = place?.hold, holdCombat = place?.holdCombat, alertMain = place?.alertMain, alertAlt = place?.alertAlt,
            swap = place?.swap, swapCombat = place?.swapCombat, alertMelee = place?.alertMelee, placeHold = holdable(place))
    }

    /** b27 / p13: LB, tapped by the app on the bumper's release (LB is the game's emulated Ctrl on this device: the capture never hears it) */
    const val COL_LB = 9

    /** p12 THE "extra" ROW (the pad owner's YES: plain, 40 columns): Extra entry [index] (0-based) = a REQUIRED page pick first (padtab
     *  6 / 7 / 8 = from 0 / 40 / 80), then the entry's column, in ONE batch */
    const val ROW_EXTRA = "extra"
    fun extraCells(index: Int): List<Pair<String, Int>> = listOf(ROW_PADTAB to 6 + (index / 40).coerceIn(0, 2), ROW_EXTRA to index % 40)
    /** p58 / Book b73 THE THIRD PAGE (padtab 39, 38, 37 then N; the second page's 6-36 are b72's tab touches): no new row */
    private fun page3(code: Int): List<Pair<String, Int>> = listOf(ROW_PADTAB to 39, ROW_PADTAB to 38, ROW_PADTAB to 37, ROW_PADTAB to code)
    /** p58: the player's macro [index] (0-based in [Map.macs]): its page pick (0-3 = from 0 / 40 / 80 / 120), then the "extra" row's column */
    fun macroCells(index: Int): List<Pair<String, Int>> = page3((index / 40).coerceIn(0, 3)) + (ROW_EXTRA to index % 40)
    /** m190 (Book b79): the Controller room's Y Hold spell by touch - the add-on's hold chooser for the button the cursor is on
     *  (PadTabCtl p60 holdOpen), page-3 code 28 (Book b80 on both the 1528b and 1529 merges: 26 on feat/hold-cast, but 26 / 27 are
     *  feat/top-castbar's swing line off / on, P3_SWING_OFF / P3_SWING_ON) */
    const val P3_HOLD = 28
    fun holdCells(): List<Pair<String, Int>> = page3(P3_HOLD)
    /** m194 (Book b82): the hold time, page-3 codes 29 / 30 / 31 = Short / Normal / Long (the add-on's hold clock: 2 / 3 / 4 looks) */
    const val P3_HOLD_SHORT = 29
    const val P3_HOLD_LONG = 31
    fun holdTimeCells(ticks: Int): List<Pair<String, Int>> = page3(P3_HOLD_SHORT + (ticks.coerceIn(2, 4) - 2))
    /** p58: Extra's category [k] (1-based, ChooserTabs.CATS) folded / opened by touch (codes 4-8) */
    fun foldCells(k: Int): List<Pair<String, Int>> = page3(3 + k.coerceIn(1, 5))
    /** movable Home (Book b74; b76 the 1515 merge: off the sticky realm question's 9-19): the DS toolbar's mirror bit for this character,
     *  page-3 codes 20 (off: Left = chat) / 21 (on: Left = map) */
    const val P3_MIRROR_OFF = 20
    const val P3_MIRROR_ON = 21
    /** movable Home phase 3 (Book b75; b76: moved with the mirror): the top-screen combat bar's flag for this character, page-3 codes
     *  22 (off) / 23 (on) */
    const val P3_TOP_OFF = 22
    const val P3_TOP_ON = 23
    /** the user's ruling 2026-11-23 (Book b77, PadMap m187): "Cast bar in fights" for this character with In fights = Top screen, page-3
     *  codes 24 (Bottom screen) / 25 (Top screen: the add-on's own cast bar above the HUD in the takeover, ActionBar nbar18) */
    const val P3_CAST_OFF = 24
    const val P3_CAST_ON = 25
    /** feat/top-castbar (Book b78, PadMap m190): the swing line with our top cast bar for this character, page-3 codes 26 (off) / 27 (on)
     *  - the app's Settings > Home "Swing timer" (TopCombatBar.swingWanted) */
    const val P3_SWING_OFF = 26
    const val P3_SWING_ON = 27
    /** EDIT HOME'S TOP-SCREEN PREVIEW (Book b85, PadMap m198): page-3 codes 32 (none) / 33-35 In combat / 36-39 Party mode
     *  ([EditPreview.code]) - the page's last free codes */
    const val P3_PV_OFF = 32
    const val P3_PV_LAST = 39
    fun previewCells(code: Int): List<Pair<String, Int>> = page3(code.coerceIn(P3_PV_OFF, P3_PV_LAST))
    /** the sticky realm question's codes (Book b74, test build 1515): [KeyPick.NEW_CODE] 9 = "a new character", [KeyPick.FIRST_CODE] 10
     *  .. 19 = the add-on's candidates 1-10 (KeyPick sends them; HomeLayoutStoreTest keeps these two equal to KeyPick's) */
    const val P3_KEY_NEW = 9
    const val P3_KEY_LAST = 19
    /** every page-3 code in use (b73's macro pages 0-3 and Extra's folds 4-8, the key question's 9-19, b76's mirror 20-21 and top bar
     *  22-23): PadTabCodesTest keeps them apart */
    val PAGE3_CODES: kotlin.collections.Map<String, IntRange> = mapOf("macro pages" to 0..3, "extra folds" to 4..8,
        "key question" to P3_KEY_NEW..P3_KEY_LAST,
        "toolbar mirror" to P3_MIRROR_OFF..P3_MIRROR_ON, "top combat bar" to P3_TOP_OFF..P3_TOP_ON,
        "fight cast bar" to P3_CAST_OFF..P3_CAST_ON, "top bar swing" to P3_SWING_OFF..P3_SWING_ON,
        "hold chooser" to P3_HOLD..P3_HOLD,       // m190 / Book b79; b80: code 28, off the swing's 26
        "hold time" to P3_HOLD_SHORT..P3_HOLD_LONG,                                              // m194 / Book b82
        "edit preview" to P3_PV_OFF..P3_PV_LAST)                                                 // m198 / Book b85
    /** SINGLE SCREEN MODE (Book b86, PadMap m199): THE FOURTH PAGE - padtab 39, 38, 0, then N (the second page's 0 is its pick; the third
     *  page's 0-39 are all taken): 0 / 1 = the app's single screen mode off / on ([SingleTop]: in memory only on the add-on's side) */
    const val P4_SINGLE_OFF = 0
    const val P4_SINGLE_ON = 1
    fun page4(code: Int): List<Pair<String, Int>> = listOf(ROW_PADTAB to 39, ROW_PADTAB to 38, ROW_PADTAB to 0, ROW_PADTAB to code)
    /** THE LEGACY ROOM (Book b104, feat/legacy-room; the user, 2026-12-08: "We need to develope the collection and legacy talent pages"):
     *  page-4 code 6, the NEXT padtab column is the Legacy room's op (LegacyModel.opCells). Codes 7-10 are the Collections room's (the user's pick
     *  2026-12-08: "Legacy gives back 4"; COLLECTIONS_LEGACY_PLAN.md section 6: for the Collections room). A swallowed page pick leaves
     *  39, 38, 6 for the SECOND page: the Controller room's chooser tab (nothing outside that room) */
    const val P4_LEGACY = 6
    const val P4_LEGACY_LAST = 6
    /** THE COLLECTIONS ROOM'S DOOR (Book b104, feat/collections-room; the user's ruling on the codes: "Legacy gives back 4"): page-4 code
     *  7 = the room shows (its add-on takes the controller), 8 = it was left; 9-10 kept for that room. No game action. A swallowed page
     *  pick leaves 39, 38, 7 / 8 for the SECOND page: the Controller room's chooser tabs (nothing outside that room) */
    const val P4_COLL_OPEN = 7
    const val P4_COLL_CLOSE = 8
    const val P4_COLL_LAST = 10
    /** Book b96 (feat/wheel-game-windows): the Controller room's chooser tab 6 by touch (ChooserTabs.touchCells: Mounts' tab moved the
     *  sixth past the second page's codes 6-10) */
    const val P4_CHOOSER_TAB6 = 34
    /** COOLDOWN NUMBERS (Book b98, PadMap m221, ActionBar nbar42; the user, 2026-12-05: "We need to add a setting to show cooldown numbers
     *  on both the tap to cast bar and action bar"): page-4 code 35 = off, 36 = on (CastSettings.cdNumbers). In memory only on the
     *  add-on's side, display only; said back in dpadState's `cn`. A swallowed page pick leaves 39, 38, 35 / 36 for the SECOND page:
     *  the Spellbook room's profession / pet tab touches (nothing outside that room) */
    const val P4_CD_NUMBERS_OFF = 35
    const val P4_CD_NUMBERS_ON = 36
    fun cdNumbersCells(on: Boolean): List<Pair<String, Int>> = page4(if (on) P4_CD_NUMBERS_ON else P4_CD_NUMBERS_OFF)
    /** THE APP DRAWS THE TOP WINGS (feat/app-wings: Book b99, PadMap m224, ActionBar nbar45; the user's pick 2026-12-05 "App draws
     *  both"): page-4 code 33 (b94's save, unmapped since b95), the NEXT padtab column 1 = the app's layer draws them (a lease the app
     *  renews, WingsHandoff.RENEW_MS) / 0 = the add-on's Wings as before; said back in dpadState's `aw`. A swallowed page pick leaves
     *  39, 38, 33 for the SECOND page: the Spellbook room's tab touch (nothing outside that room) */
    const val P4_APP_WINGS = 33
    fun appWingsCells(on: Boolean): List<Pair<String, Int>> = page4(P4_APP_WINGS) + (ROW_PADTAB to if (on) 1 else 0)
    /** issue 699 (one screen mode drew Nintendo faces with Xbox chosen): the Button glyphs ride code 33's value as 10 + [glyphCode]
     *  (the add-on keeps it in its own saved table; display only); said back in dpadState's `gs` */
    fun glyphCode(layout: CastSettings.ButtonLayout): Int = when (layout) {
        CastSettings.ButtonLayout.NINTENDO -> 0
        CastSettings.ButtonLayout.XBOX -> 1
        CastSettings.ButtonLayout.PLAYSTATION -> 2
    }
    fun glyphCells(code: Int): List<Pair<String, Int>> = page4(P4_APP_WINGS) + (ROW_PADTAB to 10 + code.coerceIn(0, 2))
    /** THE ABXY LOCATION THE SAME WAY (Book b112, PadMap m250; a player on 1.0.62: "the orientation of the bars gets twisted b/a get
     *  swapped"): it went only when the Controller or Spellbook room was opened by touch ([ROW_LAYOUT] 36 / 37, PadTabPage), so single
     *  screen mode's bars kept the Nintendo positions. Code 33's value 13 + [posCode]; said back in dpadState's `pl`. Where the faces are
     *  drawn and the rooms' cursor walk only, never what a button does */
    fun posCode(location: CastSettings.AbxyLocation): Int = if (location == CastSettings.AbxyLocation.XBOX) 1 else 0
    fun posCells(code: Int): List<Pair<String, Int>> = page4(P4_APP_WINGS) + (ROW_PADTAB to 13 + code.coerceIn(0, 1))

    /** what to do about a word the add-on says it [have]s and the app [want]s: NONE (an older add-on, the same, or enough [tries]),
     *  WAIT (the last batch went [sinceMs] ago, under [resendMs]; or [busy]: another batch under way, the game's input not live), SEND */
    enum class Tell { NONE, WAIT, SEND }
    fun tell(have: Int?, want: Int, tries: Int, maxTries: Int, sinceMs: Long?, resendMs: Long, busy: Boolean): Tell = when {
        have == null || have == want || tries >= maxTries -> Tell.NONE
        busy || (sinceMs != null && sinceMs < resendMs) -> Tell.WAIT
        else -> Tell.SEND
    }
    /** the int/1533 review (Book b87, PadMap m202): the app's session bump after a SHORT fire (HoldRelease.bump, 0-3 steps of 34 ms),
     *  page-4 codes - the add-on's fire point adds it, so the top screen's ring fills when the launcher lets the press go. Round 2
     *  (Book b88): codes 11-14, were 2-5 - a swallowed pick (TapPad's 0.25 s repeat guard took the batch's 0: a column-0 tab touch just
     *  before) leaves 39, 38, code for the SECOND page, whose 2 / 3 turn and save Bar in Party mode; its 11-14 are the Spellbook room's
     *  tab touches (nothing outside that room on its book; never in the Controller room, where column 0 is touched) */
    const val P4_BUMP_0 = 11
    const val P4_BUMP_LAST = 14
    fun bumpCells(steps: Int): List<Pair<String, Int>> = page4(P4_BUMP_0 + steps.coerceIn(0, P4_BUMP_LAST - P4_BUMP_0))
    /** q10 A RADIAL'S CHOSEN ICON (Book b91, Radial q10): page-4 code 15 + radial (16-21), then its file id in six base-16 digits, most
     *  significant first - the 1st / 3rd / 5th on columns 0-15, the 2nd / 4th / 6th on 16-31 (never one column twice in a row: TapPad's
     *  repeat guard). A swallowed page pick leaves 39, 38, 16-21 for the second page: the Spellbook room's tab touches (harmless here) */
    const val P4_RICON_0 = 16
    const val P4_RICON_LAST = 21
    const val RICON_MAX = 0xFFFFFF
    /** radial [slot]'s chosen icon [fid] (0 = cleared) as taps, or null (no such radial, a file id past six digits) */
    fun radialIconCells(slot: Int, fid: Int): List<Pair<String, Int>>? {
        if (slot !in 1..(P4_RICON_LAST - P4_RICON_0 + 1) || fid !in 0..RICON_MAX) return null
        return page4(P4_RICON_0 + slot - 1) + (0 until 6).map { n -> ROW_PADTAB to (((fid shr (4 * (5 - n))) and 15) + if (n % 2 == 0) 0 else 16) }
    }
    /** SINGLE SCREEN MODE'S LAYOUT EDITOR (Book b91, PadMap m210): the Wings' place for single screen mode, page-4 codes 22-27 pick one of
     *  its six values (Home layout's spread / lift / scale, then Combat layout's: SingleLayout.wingsWire) and the NEXT padtab column is the
     *  value (0-39, 20 = the add-on's own place); in memory only on the add-on's side, display only, set out of combat (SingleLayout.wingsCells).
     *  int/1549: 22-27, were 20-25 - fix/radial-icons' 16-21 took 20 / 21 (codes 2-10, 15 and 28-37 stay free) */
    const val P4_WINGS_0 = 22
    const val P4_WINGS_LAST = 27
    /** THE WINGS' FADE (SingleVision; the user's pick 2026-12-01: "When a menu opens the Wings fade out, not lift"; Book b93, PadMap
     *  m215, ActionBar nbar40): page-4 code 28, then the NEXT padtab column - 1 = a menu is up over the game (the Wings fade out over
     *  SingleVision.DIM_MS), 0 = none (they come back). In memory only on the add-on's side, display only, single screen mode only (the
     *  mode's lease ends it too); said back in dpadState's `mu`. A swallowed page pick leaves 39, 38, 28 for the SECOND page: its 28 is
     *  the Spellbook room's tab touch (nothing outside that room) */
    const val P4_WINGS_FADE = 28
    fun wingsFadeCells(faded: Boolean): List<Pair<String, Int>> = page4(P4_WINGS_FADE) + (ROW_PADTAB to if (faded) 1 else 0)
    /** SMART GRAPHICS' MENU (Book b94, Hub hub90; the user, 2026-12-02: "the main one for now is enabling the smart mode, setting a FPS
     *  target and render scale minimum"). Book b95 / Hub hub91 (feat/fsg-presets; the user, the same day: "I want smart graphics to just
     *  have 2 options. Open world / City" with five presets each): page-4 codes 29-32 - 29 smart mode (the NEXT padtab column 0 off / 1
     *  on), 30 / 31 the Open world / City preset (the next FOUR columns: the target fps and the lowest render %, each in two base-16
     *  digits, the first of each pair on 0-15, the second on 16-31, never one column twice in a row: the add-on applies the pair itself
     *  when the place kind changes), 32 Measure this spot (test builds; the next column 0 stop / 1 start, frame generation off / 2 start,
     *  frame generation on). 33 (b94's Save as city profile) is free again. A swallowed page pick leaves 39, 38, 29-32 for the SECOND
     *  page: the Spellbook room's tab touches (nothing outside that room) */
    const val P4_FSG_MODE = 29
    const val P4_FSG_OW = 30
    const val P4_FSG_CITY = 31
    /** fix/fsg-six-steps: Measure this spot is gone - the app sends no 32; Book b96 still routes it to the Hub (hub95 answers "unknown"),
     *  so it stays reserved here until the next Book change frees it */
    const val P4_FSG_MEASURE = 32
    fun fsgModeCells(on: Boolean): List<Pair<String, Int>> = page4(P4_FSG_MODE) + (ROW_PADTAB to if (on) 1 else 0)
    /**
     * feat/city-cpu (Hub hub94; the owner's pick 2026-12-02, "Yes, add it"): "Use the default here" - code 29 with the value 2 (Book
     * b94 hands any value to WC.fsg.cmd("mode", v): no Book change); the Hub sets this place's or this place kind's Smart Graphics
     * profile back to Default through Smart Graphics' own functions. A Hub before hub94 would read the 2 as smart mode Off, so the app
     * sends it only to hub94 or later (SmartGraphicsMenu.useDefaultHere)
     */
    fun fsgDefaultHereCells(): List<Pair<String, Int>> = page4(P4_FSG_MODE) + (ROW_PADTAB to 2)
    /** [code] (30 Open world / 31 City) with its [target] fps and lowest render [floor] % (each 0-255) in four digits; null = no such
     *  code or value */
    fun fsgPresetCells(code: Int, target: Int, floor: Int): List<Pair<String, Int>>? {
        if (code != P4_FSG_OW && code != P4_FSG_CITY || target !in 0..255 || floor !in 0..255) return null
        return page4(code) + listOf(ROW_PADTAB to target / 16, ROW_PADTAB to 16 + target % 16, ROW_PADTAB to floor / 16, ROW_PADTAB to 16 + floor % 16)
    }
    /** both presets in one batch (Open world, then City); null = a value out of range */
    fun fsgPresetsCells(owTarget: Int, owFloor: Int, cityTarget: Int, cityFloor: Int): List<Pair<String, Int>>? {
        val a = fsgPresetCells(P4_FSG_OW, owTarget, owFloor) ?: return null
        val b = fsgPresetCells(P4_FSG_CITY, cityTarget, cityFloor) ?: return null
        return a + b
    }
    /** BUTTON MODES (feat/button-modes: Book b101, PadMap m226; the user, 2026-12-06: "Each of these settings should be on the button
     *  menu on the right in the controller menu for each button"): page-4 code 37, then the NEXT padtab column is the value
     *  ([ButtonModes]: 1 / 2 main on the release / press, 3 / 4 second action Hold / Double tap, 5-9 the hold's looks 2-6, 10-19 the
     *  double tap's window) for the place the Controller room shows; set out of combat, per character (the hold store). A swallowed
     *  page pick leaves 39, 38, 37 for the SECOND page: the Spellbook room's tab touch (nothing outside that room) */
    const val P4_HOLD_MODE = 37
    fun holdModeCells(v: Int): List<Pair<String, Int>> = page4(P4_HOLD_MODE) + (ROW_PADTAB to v)
    /** m230 THE SKILL ALERT (Book b108): code 37, then 20 (the Press skill's) / 21 (the Hold skill's), then the op (PadMap OV.alert.OPS:
     *  0 off, 1 on, 2-5 the style, 6-11 the colour, 12-14 the intensity, 15-17 the speed, 18 ready, 19 a buff missing) */
    fun alertCells(alt: Boolean, op: Int): List<Pair<String, Int>> = alertSideCells(if (alt) 2 else 1, op)
    /** p76 (Book b110): the alert of side [side] - 1 the Press skill's (20), 2 the Hold skill's (21), 3 the In melee spell's (27) - op [op] */
    fun alertSideCells(side: Int, op: Int): List<Pair<String, Int>> =
        page4(P4_HOLD_MODE) + (ROW_PADTAB to (when (side) { 2 -> 21; 3 -> 27; else -> 20 })) + (ROW_PADTAB to op)
    /** p75 THE MELEE / RANGE SWAP (Book b109, PadMap m240): code 37, then 22 = the add-on's swap chooser on the button the room's cursor
     *  is on (the In melee row's Bind chip: the controller walks it as A does; p76: the In combat tab only) */
    const val SWAP_OPEN = 22
    fun swapOpenCells(): List<Pair<String, Int>> = page4(P4_HOLD_MODE) + (ROW_PADTAB to SWAP_OPEN)
    /** m240: code 37, then 23 / 26 = this character's In melee spells On / Off (Settings > Controller > "In melee spells"; Book b110:
     *  [way] "off" Off, anything else On). Out of combat only (the add-on refuses it in a fight: "swapway" not ok) */
    fun swapWayCells(way: String?): List<Pair<String, Int>> = page4(P4_HOLD_MODE) + (ROW_PADTAB to (if (way == "off") 26 else 23))
    /** m252 COMBAT BARS START (Book b114): code 37, then 28 = When you attack / 29 = Only in combat, this character's (Settings >
     *  Controller > Combat helpers). Out of combat only (the add-on refuses it in a fight: "fightstart" not ok) */
    fun fightStartCells(only: Boolean): List<Pair<String, Int>> = page4(P4_HOLD_MODE) + (ROW_PADTAB to (if (only) 29 else 28))
    /** feat/button-modes THE LT / RT PROBE (test builds only; the user's pick 2026-12-07: "Probe it on the Thor first"): Book's
     *  fourth-page code 38 starts PadMap's read-only probe (LtRtProbe: sent by a test build only) */
    const val P4_LTRT_PROBE = 38
    /** p69 A FINGER'S BIND (Book b102; the user, 2026-12-07: "selecting bind, the D pad seems to not move over to the side of the window
     *  to move around the binds selection"): page-4 code 2 opens the add-on's own chooser on the button (or bar slot) the room's cursor
     *  is on, as A does there - so the D-pad walks it, A picks and B backs out (no game action; the room held only) */
    const val P4_CHOOSE = 2
    fun chooseCells(): List<Pair<String, Int>> = page4(P4_CHOOSE)
    /** p70 GENERAL'S SECTIONS BY TOUCH (Book b103; the user, 2026-12-07: "combine the general, professions and mounts into one tab similar
     *  to the other menu"): page-4 codes 3-5 = a finger on the chooser's General section k (1 General, 2 Professions, 3 Mounts:
     *  ChooserTabs.GCATS) folds / opens it in the add-on's chooser too (no game action; the room held only) */
    const val P4_GEN_FOLD0 = 3
    const val P4_GEN_FOLD_LAST = 5
    fun genFoldCells(k: Int): List<Pair<String, Int>> = page4(P4_GEN_FOLD0 + k.coerceIn(1, 3) - 1)
    /** every page-4 code in use: SingleTopTest keeps them apart */
    val PAGE4_CODES: kotlin.collections.Map<String, IntRange> = mapOf("single screen mode" to P4_SINGLE_OFF..P4_SINGLE_ON,
        "hold bump" to P4_BUMP_0..P4_BUMP_LAST, "radial icon" to P4_RICON_0..P4_RICON_LAST,
        "single wings" to P4_WINGS_0..P4_WINGS_LAST, "wings fade" to P4_WINGS_FADE..P4_WINGS_FADE,
        "smart graphics" to P4_FSG_MODE..P4_FSG_MEASURE, "app wings" to P4_APP_WINGS..P4_APP_WINGS,
        "chooser tab 6" to P4_CHOOSER_TAB6..P4_CHOOSER_TAB6, "cooldown numbers" to P4_CD_NUMBERS_OFF..P4_CD_NUMBERS_ON,
        "hold modes" to P4_HOLD_MODE..P4_HOLD_MODE, "ltrt probe" to P4_LTRT_PROBE..P4_LTRT_PROBE,
        "choose" to P4_CHOOSE..P4_CHOOSE, "general's sections" to P4_GEN_FOLD0..P4_GEN_FOLD_LAST,
        "legacy" to P4_LEGACY..P4_LEGACY_LAST, "collections" to P4_COLL_OPEN..P4_COLL_LAST,
        // MORE BARS (issue 653): P2.cbEdit (bar 1's own edits since cb20, bars 2 and 3 since cb24, the More bars count as its first
        // operand 25-27: CastStripModel.MORE_OP0)
        "cast bar edit" to CastStripModel.P4_EDIT..CastStripModel.P4_EDIT,
        "tooltip stick hold" to P4_TIP_HOLD..P4_TIP_HOLD)
    /** THE TOOLTIP'S STICK HOLD (feat/tooltip-scroll: Book b107, Interact i190; the user's pick 2026-12-08: "contextual, hold the camera if
     *  the tooltip calls for it"): page-4 code 39 (free again since b106), then the NEXT padtab column 1 = a room's cut tooltip scrolls by
     *  the right stick, keep it from the camera / 0 = let go ([TipHold]; a lease the app renews every TipHold.RENEW_MS, the add-on lets
     *  go 10 s after the last 1). No binding, no CVar. A swallowed page pick leaves 39, 38, 39 for the SECOND page: nothing there */
    const val P4_TIP_HOLD = 39
    fun tipHoldCells(on: Boolean): List<Pair<String, Int>> = page4(P4_TIP_HOLD) + (ROW_PADTAB to if (on) 1 else 0)
    fun singleCells(on: Boolean): List<Pair<String, Int>> = page4(if (on) P4_SINGLE_ON else P4_SINGLE_OFF)
    /** PadMap m210's `wp` ("20,20,20,20,20,20"): the six values, or null (none, or not six numbers 0-39) */
    fun wingsPlace(s: String?): List<Int>? {
        val parts = s?.split(',')?.map { it.trim().toIntOrNull() } ?: return null
        if (parts.size != 6 || parts.any { it == null || it !in 0..39 }) return null
        return parts.map { it!! }
    }
    fun mirrorCells(on: Boolean): List<Pair<String, Int>> = page3(if (on) P3_MIRROR_ON else P3_MIRROR_OFF)
    fun combatTopCells(on: Boolean): List<Pair<String, Int>> = page3(if (on) P3_TOP_ON else P3_TOP_OFF)
    fun fightCastCells(top: Boolean): List<Pair<String, Int>> = page3(if (top) P3_CAST_ON else P3_CAST_OFF)
    fun fightSwingCells(on: Boolean): List<Pair<String, Int>> = page3(if (on) P3_SWING_ON else P3_SWING_OFF)
    /** the tab's index (1-4) by its name */
    fun tabOf(view: String) = when (view) { "ds" -> 2; "combat" -> 3; "radial" -> 4; "party" -> 5; "castbar" -> 6; "cbfight" -> 7; "pbar" -> 8
        "castbar2" -> 9; "castbar3" -> 10; else -> 1 }
    /** the room's tabs in order (PadTabCtl's TABS; p33: the 5th, Party mode; p53: the 6th, the Cast bar, opened by padtab 39 then 29) */
    val TABS = listOf("normal", "ds", "combat", "radial", "party", "castbar", "cbfight", "pbar",   // p55: the 7th, In combat > Tap to cast; p56: Party mode's bar
        "castbar2", "castbar3")                                                                     // MORE BARS (issue 653): hidden, bar pages of 8

    /** The cells that put command [index] (1-based, the list's order): a pick first for 12 and up, then the ONE action */
    fun commandCells(index: Int): List<Pair<String, Int>> =
        if (index <= 11) listOf(ROW to colCommand(index))
        else listOf(ROW_LAYOUT to COL_COMMANDS_FROM_12, ROW to colCommand(index - 11))
}

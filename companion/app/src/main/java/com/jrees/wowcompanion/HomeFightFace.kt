package com.jrees.wowcompanion

/**
 * Cast's fight face (CastView.fightFace / fightFaceOn, Cast's cast-fightface): the base set's X / Y / A (positions 5 / 6 / 8) -> the icon
 * of the spell each casts in a fight (PadMapModel's Slot.fight; the user 2026-10-01 "Yes, per button", fight-only form "Try the deeper
 * route", PadMap m9). PER POSITION only while that button is ARMED (PadMapModel.Map.faceArmed: during this fight its key was switched and
 * read back pointing at the companion's spell button): the user, never a spell picture on a button that would jump. The HOST sets
 * fightFaceOn (Cast: never a constant): on only once Spells has proven on the device that A casts in a fight ([PROVEN]) AND a face is armed.
 */
object HomeFightFace {
    /** the set whose face buttons are the game's fixed X / Y / B / A (no trigger held) */
    private const val BASE_SET = 1

    /** Spells' device proof that a base A / X / Y casts its fight spell: PROVEN on the Thor 2026-10-01 06:52-06:57 (3 fights, A Lightning
     *  Bolt 9 presses + X Earth Shock 7 reached the companion's buttons, every key restored at fight end, 0 blocked / errors; tracking's
     *  word under the user's delegation). The per-button armed gate still decides each picture */
    const val PROVEN = true

    /** b-combat-bar-states: the base set's game position -> the spell id of its In-combat spell (X / Y / A's fight spell; in a fight the
     *  D-pad's overlay one), for the state the add-on sends by spell id (hudS.fs) */
    fun ids(map: PadMapModel.Map, fight: Boolean = map.fight): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        // PadMap m165: a macro's by the spell it casts now (Ref.stateId: `ms`), as the game's own macro button
        for (pos in PadMapModel.FACES) PadMapModel.slot(map, BASE_SET, pos)?.fight?.stateId?.takeIf { it > 0 }?.let { out[pos] = it }
        bRef(map)?.stateId?.takeIf { it > 0 }?.let { out[B_POS] = it }          // m232: B's binding
        if (fight) for (pos in 1..4) PadMapModel.slot(map, BASE_SET, pos)?.takeIf { it.kind == PadMapModel.Kind.COMBAT && it.ov }
            ?.combat?.stateId?.takeIf { it > 0 }?.let { out[pos] = it }
        // review of m165: a form's own entry is what that button DRAWS ([icons] / [dpadIcons]), so one with no spell (a command, an item,
        // a macro using an item or casting nothing now) takes none of the caster's spell's state or cast time - as [items] reads it
        formOwn(map).forEach { (pos, r) ->
            if (pos in PadMapModel.FACES || fight) { val s = r.stateId?.takeIf { it > 0 }; if (s != null) out[pos] = s else out.remove(pos) }
        }
        return out
    }

    /**
     * PadMap m165 (the user, 2026-11-16: "when using show tooltip on a macro it doesn't actually show the GCD when using it"): the base
     * set's game position -> the ITEM a macro drawn there would use now (Ref.mt, GetMacroItem), for its cooldown from the `itemcd`
     * document ([ItemCd]) - the positions and the order [ids] reads (X / Y / A; the D-pad's in a fight; a form's own over them)
     */
    fun items(map: PadMapModel.Map, fight: Boolean = map.fight): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        for (pos in PadMapModel.FACES) PadMapModel.slot(map, BASE_SET, pos)?.fight?.mt?.takeIf { it > 0 }?.let { out[pos] = it }
        if (fight) for (pos in 1..4) PadMapModel.slot(map, BASE_SET, pos)?.takeIf { it.kind == PadMapModel.Kind.COMBAT && it.ov }
            ?.combat?.mt?.takeIf { it > 0 }?.let { out[pos] = it }
        formOwn(map).forEach { (pos, r) ->
            if (pos in PadMapModel.FACES || fight) { val m = r.mt?.takeIf { it > 0 }; if (m != null) out[pos] = m else out.remove(pos) }
        }
        return out
    }

    /**
     * m55 IN-COMBAT SETS PER FORM (f-combat-forms; the user's pick "1: A set per form"): in a form, the bare set's positions the form has its
     * OWN In-combat spell for (the router casts those there); every other position keeps the caster's (its fallback). Empty out of a form.
     */
    fun formOwn(map: PadMapModel.Map): Map<Int, PadMapModel.Ref> {
        val f = map.activeForm ?: return emptyMap()
        return map.formFights.filter { it.form == f.id && it.set == 1 && it.pos != 7 }.associate { it.pos to it.ref }   // m204: the bare set's
    }

    /** the face positions (5 / 6 / 8): a form's own face spell shows whenever the faces' own do; its D-pad ones only in a fight */
    val FACE_POSITIONS: Set<Int> get() = PadMapModel.FACES.toSet()


    /**
     * Issue 636 (a Druid on 1.0.43: "Bare X: shows the game's default face action instead of Maul"): X / Y / A -> the picture of what the
     * press casts in a fight. A face the caster has a fight spell for is the add-on's switched key ([PadMapModel.Map.faceKeys]): its
     * picture only while ARMED (m9: never a spell picture on a button that would jump), the form's own over the caster's. A face with
     * NONE of the caster's is not switched at all - the router CARRIES its key at the fight's start (PadMap routerBind: "faces without a
     * fight spell") and its snippet casts the form's own text there (m55 "wc-ff-<form>-<pos>") - so a form's own entry shows on it
     * while the router's fight switch holds it ([formFaceCarried]); before, the armed gate alone hid it and the game's Interact / Inspect
     * / Jump showed.
     */
    fun icons(map: PadMapModel.Map): Map<Int, Int> {
        val own = formOwn(map)
        return PadMapModel.FACES.mapNotNull { pos ->
            val r = own[pos]
            when {
                pos in map.faceArmed -> if (r != null) r.icon else PadMapModel.slot(map, BASE_SET, pos)?.fight?.icon
                r != null && pos !in map.faceKeys && formFaceCarried(map) -> r.icon
                else -> null
            }?.takeIf { it != 0 }?.let { pos to it }
        }.toMap() + (bRef(map)?.icon?.takeIf { it != 0 }?.let { mapOf(B_POS to it) } ?: emptyMap())
    }

    /** PadMap m232 B BOUND (the user, 2026-12-09: "I want to add an option to bind B in combat and Party mode, and when something gets
     *  bound to it, back becomes the hold button, and it cannot be changed"): the bare B's game position */
    const val B_POS = 7

    /** m232: the bare B's In combat binding while the router keeps B for it - a fight on the router's switch (nothing given back),
     *  Combat controls on, nothing aside; its tap casts it and its hold is Back. Null = B is today's B */
    fun bRef(map: PadMapModel.Map): PadMapModel.Ref? =
        if (map.fight && map.combat && map.faceCc != false && map.dpad?.aside == null) PadMapModel.slot(map, BASE_SET, B_POS)?.fight else null

    /** issue 636: the router holds the faces it carried at the fight's start and casts a form's own text on them - in the game's fight
     *  (the carry is the fight start's: the attack's own start before it switches only the caster's chosen faces), on the router's switch
     *  (the padmap's `fight`: nothing given back by B), with Combat controls on (m27: no fight text is armed off), the key changes taken
     *  and no game window holding the pad (the Game Menu open at the pull keeps every key the game's) */
    private fun formFaceCarried(map: PadMapModel.Map): Boolean =
        map.fight && map.combat && map.faceCc != false && !map.faceRefused && map.dpad?.aside == null

    /**
     * THE D-PAD'S IN-COMBAT SPELLS (Track C, after test15): IN A FIGHT (the padmap's `combat`), base-set D-pad position 1..4 -> the icon
     * of its In-combat spell (PadMap m43/m44's overlay: a COMBAT slot with `ov`). Out of combat: none (the D-pad is DS Forever's then).
     */
    fun dpadIcons(map: PadMapModel.Map, fight: Boolean = map.fight): Map<Int, Int> = if (!fight) emptyMap() else
        (1..4).mapNotNull { pos ->
            (formOwn(map)[pos]?.icon?.takeIf { it != 0 }
                ?: PadMapModel.slot(map, BASE_SET, pos)?.takeIf { it.kind == PadMapModel.Kind.COMBAT && it.ov }?.combat?.icon?.takeIf { it != 0 })
                ?.let { pos to it }
        }.toMap()

    /** the bare D-pad's Down (game position 4) */
    const val DOWN = 4

    /** bare-set D-pad position [pos]'s In-combat entry as the router takes it in the fight switch (PadMap m44 / m55): a form's own
     *  first, else the caster's overlay one (a COMBAT slot with `ov`); null = none (the position keeps DS Forever's action). Combat
     *  controls off (m27, the padmap's `face.cc` false): none - the router arms no fight text then (routerMacros' combatOn() gate on
     *  `wc-ft` / `wc-ff` / `wc-ffc`), the entries are only kept, so the D-pad keeps DS Forever's action in fights too */
    fun dpadFight(map: PadMapModel.Map, pos: Int): PadMapModel.Ref? = if (map.faceCc == false) null else
        formOwn(map)[pos] ?: PadMapModel.slot(map, BASE_SET, pos)?.takeIf { it.kind == PadMapModel.Kind.COMBAT && it.ov }?.combat

    /**
     * WK-DPAD (the user, 2026-11-16: "using the down ability in combat on the D-pad is flashing the home button again with its arrows as if
     * it was doing the down DS toolbar action and then changing its mind to fix it"): the bare D-pad Down IS Home's room bar right now, so
     * the app's early bar (b98, opened on its own reader's Down before the game's command) may come up. The router's rule (PadMap m29 /
     * m44 / m55; tools/test_fight_layer.py case 10): in the fight switch ([fight]: the padmap's `fight`, nothing given back) a Down with an
     * In-combat entry runs that entry - the bar only when that entry is the Home Bar command itself; with none, or out of the switch, Down
     * is the bar while the DS WoW toolbar is on ([toolbar]) or the Home Bar command is on the bare button (p35). p35 gated only the
     * toolbar; p36 gave In combat's D-pad back its fight spells with the toolbar on, so a fight's Down lit the bar and the game never
     * confirmed it (EARLY_MS later it closed).
     * Issue 614 (1.0.41, the transmog window): [aside] is the padmap's dpad `aside`. While the router stands aside for a GAME WINDOW
     * ("managed" or the window's name; not "room", a room's or the bar's own hold) the D-pad is the game's, its Down walks that window
     * and is never the bar (the early bar came up under it and closed again on every press).
     */
    fun downIsHomeBar(map: PadMapModel.Map?, toolbar: Boolean, fight: Boolean, aside: String? = null): Boolean {
        if (aside != null && aside != "room") return false
        val f = if (fight && map != null) dpadFight(map, DOWN) else null
        if (f != null) return f.layer == "command" && f.key == PadMapModel.HOME_KEY
        return toolbar || map?.let { PadMapModel.slot(it, BASE_SET, DOWN)?.key == PadMapModel.HOME_KEY } == true
    }

    /**
     * THE COMPANION'S COMMANDS ON THE BAR (Track C, the user after test17: the Spell Radial on ZL+ZR + Y worked but "The button was not
     * there"): a command is the router's OVERLAY (PadMap m41, no macro, nothing in the game's slot), so the game's bar shows that slot
     * empty. Every set's command slot -> its icon, keyed [cmdKey] (set 1..4, position 1..8); in and out of fights alike.
     */
    fun commandIcons(map: PadMapModel.Map): Map<Int, Int> =
        map.sets.flatMap { st ->
            // issue 636 (ActionBar nbar35): in a fight in a form, the Stance Bar's layer is the form bar's own slots - the caster's
            // command there does not run (the router's overlay is keyed by the live slot), so the form bar's slot shows, as on top
            if (map.fight && map.faceCc != false && stanceLayer(map, st.set)) return@flatMap emptyList()
            st.slots.filter { it.kind == PadMapModel.Kind.COMMAND && st.set in 1..4 && it.pos in 1..8 }.mapNotNull { sl ->
                // p35: Home Bar draws the bar's swirl ([CastView.HOME_SWIRL]), not its file icon
                (if (sl.key == PadMapModel.HOME_KEY) CastView.HOME_SWIRL
                 else if (sl.key == PadMapModel.PTT_KEY) CastView.KIT_PTT                       // m170: the kit's own pictures
                 else if (sl.key == PadMapModel.PS_MENU_KEY) CastView.KIT_PS_MENU
                 else PadMapModel.commandOn(map, sl)?.icon?.takeIf { it != 0 } ?: sl.icon.takeIf { it != 0 })?.let { cmdKey(st.set, sl.pos) to it }
            }
        }.toMap()

    fun cmdKey(set: Int, pos: Int) = (set - 1) * 8 + (pos - 1)

    /**
     * q9 THE PICKED SPELL ON A RADIAL'S BUTTON (the user: "My spell radials show books instead of the picked spell icon on the action
     * bars and tap to cast"): [commandIcons]' places holding a spell radial's command -> the spell that radial shows now
     * ([RadialMeta.face]: the last cast from its wheel, else its first), keyed [cmdKey]; its state, cooldown and rank badge follow it.
     * The same places as [commandIcons] (a form's Stance Bar layer in a fight has none).
     */
    fun commandSpells(map: PadMapModel.Map): Map<Int, Int> =
        map.sets.flatMap { st ->
            if (map.fight && map.faceCc != false && stanceLayer(map, st.set)) return@flatMap emptyList()
            st.slots.filter { it.kind == PadMapModel.Kind.COMMAND && st.set in 1..4 && it.pos in 1..8 }.mapNotNull { sl ->
                RadialMeta.face(sl.key)?.id?.takeIf { it > 0 }?.let { cmdKey(st.set, sl.pos) to it }
            }
        }.toMap()

    /**
     * THE TRIGGER SETS' IN-COMBAT SPELLS (the user on 1.0.18-test4: "some of my combat skills aren't appearing in combat. Pressing the button
     * still works though. Specifically happening on my left trigger abilities"): IN A FIGHT, an LT / RT / LT+RT button with an In-combat
     * spell (PadMap m43's overlay: a COMBAT slot with `ov`) is cast by the router, so the game's slot under it is what the player keeps
     * there (often empty). [cmdKey] -> (icon, spell id) for each; none out of a fight. The bare set's are [icons] / [dpadIcons].
     * Issue 636: each place's [trigFight] - in a form its own entry first (PadMap m204), as the press casts it
     */
    fun trigFights(map: PadMapModel.Map, fight: Boolean = map.fight): Map<Int, Pair<Int, Int>> = if (!fight) emptyMap() else
        TRIG_SETS.flatMap { set ->
            (1..8).mapNotNull { pos ->
                val r = trigFight(map, set, pos) ?: return@mapNotNull null
                r.icon.takeIf { it != 0 }?.let { cmdKey(set, pos) to (it to (r.stateId ?: 0)) }           // m165: a macro's spell now
            }
        }.toMap()

    private val TRIG_SETS = 2..4

    /**
     * Issue 636 (a Druid on 1.0.43: "ZR+X and ZR+Up: show the Caster spells, or nothing. Pressing them still casts the Bear spells"):
     * what a trigger set's press (ZL 2 / ZR 3 / ZL + ZR 4, position 1..8) casts in a fight, as the router takes it (PadMap m204): the
     * active form's OWN entry for that set's place ("wc-ff-<form>-<set * 10 + pos>"), else the caster's In-combat entry there (a COMBAT
     * slot with `ov`: the live slot's fight text) - except on the set the game's Stance Bar lies over ([stanceLayer]): in a form that
     * layer IS the form bar, whose own slots have no fight text of the caster's, so the press there is the form bar's own button. null =
     * the game's own slot. Before, the caster's alone (trigFights never read a form's own trigger entries).
     */
    fun trigFight(map: PadMapModel.Map, set: Int, pos: Int): PadMapModel.Ref? {
        if (set !in TRIG_SETS || pos !in 1..8) return null
        map.activeForm?.let { f -> PadMapModel.formFight(map, f.id, pos, set)?.let { return it } }
        if (stanceLayer(map, set)) return null
        return PadMapModel.slot(map, set, pos)?.takeIf { it.kind == PadMapModel.Kind.COMBAT && it.ov }?.combat
    }

    /** issue 636: trigger set [set] is the form bar now (the game's Stance Bar setting lays it over that layer: the padmap's `stance`, and
     *  the character is in a form). The bare set's form bar is m53's own case: the bare set's rules (formOwn, then the caster's) */
    fun stanceLayer(map: PadMapModel.Map, set: Int): Boolean = set in TRIG_SETS && map.activeForm != null && map.stance?.set == set

    /**
     * #471 THE RANK BADGES OF THE FIGHT PICTURES: game position 1..8 -> the SPELL id drawn there as a fight thing ([icons] / [dpadIcons]'s
     * positions and order, as [ids]), spells only ([PadMapModel.Ref.spellId]: no macro, item, mount or command), for [SpellRanks.of]
     */
    fun rankIds(map: PadMapModel.Map, fight: Boolean = map.fight): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        for (pos in PadMapModel.FACES) PadMapModel.slot(map, BASE_SET, pos)?.fight?.spellId?.let { out[pos] = it }
        if (fight) for (pos in 1..4) PadMapModel.slot(map, BASE_SET, pos)?.takeIf { it.kind == PadMapModel.Kind.COMBAT && it.ov }
            ?.combat?.spellId?.let { out[pos] = it }
        formOwn(map).forEach { (pos, r) ->
            if (pos in PadMapModel.FACES || fight) { val s = r.spellId; if (s != null) out[pos] = s else out.remove(pos) }
        }
        return out
    }

    /** #471: [trigFights]'s buttons ([cmdKey]) -> the SPELL id drawn there, spells only (as [rankIds]); issue 636: [trigFight]'s */
    fun trigRankIds(map: PadMapModel.Map, fight: Boolean = map.fight): Map<Int, Int> = if (!fight) emptyMap() else
        TRIG_SETS.flatMap { set ->
            (1..8).mapNotNull { pos -> trigFight(map, set, pos)?.takeIf { it.icon != 0 }?.spellId?.let { cmdKey(set, pos) to it } }   // issue 636
        }.toMap()

    /** the pictures may show: proven, and at least one base face is armed with a fight spell (issue 636: or carries a form's own) */
    fun on(map: PadMapModel.Map, proven: Boolean = PROVEN): Boolean = proven && icons(map).isNotEmpty()

    /**
     * B'S GIVE-BACK (the user's pick 2026-10-01: "Out of a fight, B also gives A / X / Y back"): when B has just shrunk the big
     * controller, OUT of a fight, with fight spells on the buttons, Home asks the add-on (Spells' give-back code) to hand A / X / Y
     * back to the game until the next start. In a fight never: the game locks key changes, and B only shrinks.
     */
    fun giveBack(shrank: Boolean, fighting: Boolean, armed: Boolean): Boolean = shrank && !fighting && armed

    /**
     * THE FIGHT FACES' COOLDOWNS (the user 2026-10-01: Earth Shock "does not look like it goes on cooldown"; the pick "The game's dark
     * sweep"): one CURRENT `facecd` message (the WHOLE state, Spells' PadMap m12) arriving at [arrivalMs] (elapsedRealtime) -> for EVERY
     * face X / Y / A the (start, length) Cast's fightCooldown takes; a face not in it gets (0, 0) = cleared.
     */
    fun cooldowns(cds: Map<Int, PadMapModel.FaceCd>, arrivalMs: Long): Map<Int, Pair<Long, Long>> =
        PadMapModel.FIGHT_POS.associateWith { pos ->
            cds[pos]?.let { PadMapModel.cdStartMs(it, arrivalMs) to PadMapModel.cdDurMs(it) } ?: (0L to 0L)
        }
}

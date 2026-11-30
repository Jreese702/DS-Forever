package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE 636 (a Druid on 1.0.43: "Per-form In-combat binds now cast the right spell in combat, on the bare set and the trigger sets. The
 * Home bar icons don't match what's bound in most cases"): in a form, in a fight, every Home button on every layer shows the spell its
 * press casts - the form's own entry first, else the caster's - with that spell's state, cooldown and rank badge (by its id).
 *
 * The source of truth is form-fixtures/issue636_druid.json (tools/dump_form_fight_fixture.py): the REAL add-on's padmap documents in
 * Bear Form in a fight, the caster in a fight and Bear Form out of combat, and what each press casts there (the router's own key-down),
 * set up as the report's steps: Bear Form's bare X = Maul, bare Up = Mangle, ZR + X = Swipe, ZR + Up = Demoralizing Roar; the caster's
 * Y = Wrath, bare Up = Moonfire, ZR + X = Wrath, ZR + A = Moonfire. The stub's icon for a spell is 130000 + its id.
 */
class HomeFightFaceFormLayersTest {
    private val fx = JSONObject(javaClass.classLoader!!.getResourceAsStream("form-fixtures/issue636_druid.json")!!.bufferedReader().readText())
    private fun map(k: String): PadMapModel.Map = PadMapModel.parse(fx.getJSONObject(k).getJSONObject("padmap"))!!
    private fun casts(k: String): Map<Pair<Int, Int>, Int> = fx.getJSONObject(k).getJSONObject("casts").let { c ->
        c.keys().asSequence().associate { key -> key.split(":").let { (s, p) -> (s.toInt() to p.toInt()) } to c.getInt(key) }
    }
    private fun icon(id: Int) = 130000 + id

    /** every press of [k]: what Home draws (icon, the id its state / cooldown follow, the rank badge's id) is the spell it casts */
    private fun everyPictureIsWhatThePressCasts(k: String) {
        val m = map(k)
        val dpad = HomeFightFace.dpadIcons(m)
        val faces = HomeFightFace.icons(m)
        val ids = HomeFightFace.ids(m)
        val ranks = HomeFightFace.rankIds(m)
        val trig = HomeFightFace.trigFights(m)
        val trigRanks = HomeFightFace.trigRankIds(m)
        val wrong = ArrayList<String>()
        for ((sp, cast) in casts(k).toSortedMap(compareBy({ it.first }, { it.second }))) {
            val (set, pos) = sp
            val where = "$k set $set pos $pos (casts ${if (cast == 0) "the game's own button" else cast})"
            if (set == 1) {
                val drawn = if (pos <= 4) dpad[pos] else faces[pos]
                if (drawn != (if (cast > 0) icon(cast) else null)) wrong += "$where: icon $drawn"
                if (cast > 0 && ids[pos] != cast) wrong += "$where: state id ${ids[pos]}"
                if (cast > 0 && ranks[pos] != cast) wrong += "$where: rank id ${ranks[pos]}"
            } else {
                val key = HomeFightFace.cmdKey(set, pos)
                val want = if (cast > 0) icon(cast) to cast else null
                if (trig[key] != want) wrong += "$where: picture ${trig[key]}"
                if (trigRanks[key] != (if (cast > 0) cast else null)) wrong += "$where: rank id ${trigRanks[key]}"
            }
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
        assertTrue("Home shows A / X / Y's fight pictures (the host's switch)", HomeFightFace.on(m) == faces.isNotEmpty())
    }

    @Test fun bearInAFightEveryLayerShowsWhatThePressCasts() = everyPictureIsWhatThePressCasts("bearFight")

    @Test fun theCasterInAFightIsUnchanged() = everyPictureIsWhatThePressCasts("casterFight")

    @Test fun bearsBareXIsMaulAndZrXIsSwipe() {
        val m = map("bearFight")
        assertEquals("the report's bare X: Maul (not the game's Interact)", icon(6807), HomeFightFace.icons(m)[5])
        assertEquals("the report's ZR + X: Swipe (not the caster's Wrath)", icon(779) to 779, HomeFightFace.trigFights(m)[HomeFightFace.cmdKey(3, 5)])
        assertEquals("ZR + Up: Bear Form's own only (the caster has nothing there)", icon(99) to 99,
            HomeFightFace.trigFights(m)[HomeFightFace.cmdKey(3, 2)])
        assertEquals("ZR + A: nothing of Bear Form's own there, the caster's Moonfire (m204)", icon(8921) to 8921,
            HomeFightFace.trigFights(m)[HomeFightFace.cmdKey(3, 8)])
    }

    @Test fun outOfCombatNothingChanges() {
        val m = map("bearRest")
        assertEquals(emptyMap<Int, Int>(), HomeFightFace.icons(m))
        assertEquals(emptyMap<Int, Int>(), HomeFightFace.dpadIcons(m))
        assertEquals(emptyMap<Int, Pair<Int, Int>>(), HomeFightFace.trigFights(m))
        assertEquals(emptyMap<Int, Int>(), HomeFightFace.trigRankIds(m))
    }

    @Test fun givenBackByBTheFormsFacesGoToo() {
        // B's give-back in the fight: the router's switch is off (the padmap's `fight` 0), every press is the game's own again
        val m = map("bearFight").copy(fightSwitch = false, faceArmedLayer = emptyMap())
        assertEquals(emptyMap<Int, Int>(), HomeFightFace.icons(m))
        assertEquals(emptyMap<Int, Pair<Int, Int>>(), HomeFightFace.trigFights(m))
    }

    @Test fun combatControlsOffTheFormsUnarmedFacesStayTheGames() {
        // m27: Combat controls off - the router arms no fight text, so a form's own X casts nothing of ours
        val m = map("bearFight").copy(faceCc = false)
        assertEquals(null, HomeFightFace.icons(m)[5])
    }

    @Test fun theStanceBarsLayerKeepsTheFormBarsOwnSlots() {
        // the game's Stance Bar on ZR (GamepadStanceBarOverride): in a form ZR is the form bar's own slots, so the caster's ZR In-combat
        // spells do not cast there (the router's fallback is the live slot's fight text: none on the form bar) - only the form's own do
        val m = map("bearFight").copy(stance = PadMapModel.Stance(1, 3))
        val t = HomeFightFace.trigFights(m)
        assertEquals(icon(779) to 779, t[HomeFightFace.cmdKey(3, 5)])
        assertEquals(null, t[HomeFightFace.cmdKey(3, 8)])
        // the caster (no form, no stance bar shown) keeps its own there
        assertEquals(icon(8921) to 8921, HomeFightFace.trigFights(map("casterFight").copy(stance = PadMapModel.Stance(1, 3)))[HomeFightFace.cmdKey(3, 8)])
    }

    /** the caster's DS Forever command (Open Map) on ZR + Y (set 3, position 6), as the padmap sends a command slot */
    private fun withMapCommand(m: PadMapModel.Map): PadMapModel.Map = m.copy(sets = m.sets.map { st ->
        if (st.set != 3) st else st.copy(slots = st.slots.map { sl ->
            if (sl.pos != 6) sl else PadMapModel.Slot(6, sl.storage, PadMapModel.Kind.COMMAND, null, "Open Map", 134269, key = "DSMAP")
        })
    })

    @Test fun theStanceBarsLayerDrawsNoCasterCommandInAFight() {
        // ActionBar nbar35 / the router: in a fight in a form, the Stance Bar's layer is the form bar's own slots - the caster's
        // command there does not run, so Home draws the form bar's slot (no command picture), as the top bar does
        val key = HomeFightFace.cmdKey(3, 6)
        val bear = withMapCommand(map("bearFight"))
        assertTrue("no Stance Bar on ZR: the command shows", key in HomeFightFace.commandIcons(bear))
        assertEquals("the Stance Bar on ZR in Bear Form, in a fight: the form bar's slot", null,
            HomeFightFace.commandIcons(bear.copy(stance = PadMapModel.Stance(1, 3)))[key])
        assertTrue("the caster (no form bar shown): the command shows",
            key in HomeFightFace.commandIcons(withMapCommand(map("casterFight")).copy(stance = PadMapModel.Stance(1, 3))))
        assertTrue("out of combat: unchanged (the top bar too)",
            key in HomeFightFace.commandIcons(withMapCommand(map("bearRest")).copy(stance = PadMapModel.Stance(1, 3))))
    }
}

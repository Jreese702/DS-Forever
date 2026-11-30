package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A SPELL RADIAL'S BUTTONS WEAR ITS CHOSEN ICON (Radial.lua q10, PadMap m213, Book b91; the user: "My spell radials show books instead
 * of the picked spell icon on the action bars and tap to cast" - the icon CHOSEN for the radial in the Controller room). The app's
 * halves, off-device: RadialMeta gives each radial's buttons its chosen icon, with the radial's spell wearing that icon (its state,
 * cooldown, rank) or none (the icon alone), else its first spell; Home's command places (HomeFightFace.commandIcons / commandSpells),
 * the commands as the Controller room dresses them (PadMapModel.dress) and the tap-to-cast slots (CastStripModel.radialFaced) follow
 * it; the choice the add-on lacks is told to it (RadialMeta.iconsToTell, PadMapModel.radialIconCells). The book only for an empty
 * radial with no chosen icon.
 */
class RadialIconsTest {
    private val book = 133741
    private val who = "Korvash-Realm"

    @Before fun setUp() {
        PadMapModel.dress = { RadialMeta.dress(it) }
        RadialMeta.who = who
        for (s in 1..6) RadialMeta.setIcon(s, 0)
        RadialMeta.onSpellRadials(list())
    }
    @After fun down() {
        for (s in 1..6) RadialMeta.setIcon(s, 0)
        RadialMeta.onSpellRadials(list()); RadialMeta.who = null; PadMapModel.dress = { it }
    }

    private fun item(id: Int, icon: Int) = JSONObject().put("id", id).put("i", icon).put("n", "s$id")
    private fun radial(u: Int, ic: Int?, vararg items: JSONObject) =
        JSONObject().put("u", u).put("items", JSONArray().apply { items.forEach { put(it) } }).apply { if (ic != null) put("ic", ic) }
    private fun list(vararg r: JSONObject, v: String = "q10") =
        JSONObject().put("type", "sradial").put("v", v).put("r", JSONObject().put("list", JSONArray().apply { r.forEach { put(it) } }))
    private val r1 = radial(1, null, item(403, 136048), item(331, 136052), item(324, 136051))

    /** a padmap: radial 1's command on ZL + Left (set 2, pos 1), radial 2's on the bare Down (set 1, pos 4), the Map command on ZR + Up */
    private fun padmap(): PadMapModel.Map {
        fun cmd(pos: Int, key: String, n: String, i: Int) = JSONObject().put("pos", pos).put("kind", "command").put("key", key).put("n", n)
            .put("i", i).put("ov", true)
        val sets = JSONArray()
            .put(JSONObject().put("set", 1).put("slots", JSONArray().put(cmd(4, "DSSRADIAL2", "Spell Radial 2", book))))
            .put(JSONObject().put("set", 2).put("slots", JSONArray().put(cmd(1, "DSSRADIAL", "Spell Radial", book))))
            .put(JSONObject().put("set", 3).put("slots", JSONArray().put(cmd(2, "DSMAP", "Open Map", 134269))))
        val commands = JSONArray()
            .put(JSONObject().put("key", "DSSRADIAL").put("n", "Spell Radial").put("i", book).put("made", true))
            .put(JSONObject().put("key", "DSSRADIAL2").put("n", "Spell Radial 2").put("i", book).put("made", true))
            .put(JSONObject().put("key", "DSMAP").put("n", "Open Map").put("i", 134269).put("made", true))
        return PadMapModel.parse(JSONObject().put("type", "padmap").put("v", "m213")
            .put("m", JSONObject().put("page", 1).put("sets", sets).put("commands", commands)))!!
    }

    @Test fun theChosenIconWinsWithTheSpellWearingIt() {
        RadialMeta.onSpellRadials(list(r1, radial(2, null, item(8042, 136026))))
        assertEquals("no chosen icon: the first spell", RadialMeta.Pick(403, 136048), RadialMeta.face("DSSRADIAL"))
        RadialMeta.setIcon(1, 136052)
        assertEquals("the chosen icon, with the spell wearing it (its state / cooldown / rank)", RadialMeta.Pick(331, 136052), RadialMeta.face("DSSRADIAL"))
        RadialMeta.setIcon(1, 134400)
        assertEquals("an icon none of its spells wears: the icon alone (id 0: no state)", RadialMeta.Pick(0, 134400), RadialMeta.face("DSSRADIAL"))
        assertEquals("radial 2 keeps its own", RadialMeta.Pick(8042, 136026), RadialMeta.face("DSSRADIAL2"))
        assertNull("any other command has none", RadialMeta.face("DSMAP"))
        RadialMeta.onSpellRadials(list(radial(1, null)))
        assertEquals("an empty radial: its chosen icon still", RadialMeta.Pick(0, 134400), RadialMeta.face("DSSRADIAL"))
        RadialMeta.setIcon(1, 0)
        assertNull("an empty radial, no chosen icon: nothing (the command's own icon)", RadialMeta.face("DSSRADIAL"))
    }

    @Test fun homesCommandPlacesWearTheChosenIcon() {
        val m = padmap()
        val zlLeft = HomeFightFace.cmdKey(2, 1); val down = HomeFightFace.cmdKey(1, 4); val zrUp = HomeFightFace.cmdKey(3, 2)
        assertEquals("before any list: the command's own icon", book, HomeFightFace.commandIcons(m)[zlLeft])
        RadialMeta.onSpellRadials(list(r1, radial(2, null, item(8042, 136026))))
        assertEquals(136048, HomeFightFace.commandIcons(m)[zlLeft]); assertEquals(403, HomeFightFace.commandSpells(m)[zlLeft])
        RadialMeta.setIcon(1, 136052)
        assertEquals(136052, HomeFightFace.commandIcons(m)[zlLeft]); assertEquals(331, HomeFightFace.commandSpells(m)[zlLeft])
        assertEquals(136026, HomeFightFace.commandIcons(m)[down]); assertEquals(8042, HomeFightFace.commandSpells(m)[down])
        assertEquals("another command keeps its icon", 134269, HomeFightFace.commandIcons(m)[zrUp]); assertNull(HomeFightFace.commandSpells(m)[zrUp])
        RadialMeta.setIcon(1, 134400)
        assertEquals(134400, HomeFightFace.commandIcons(m)[zlLeft])
        assertNull("the icon alone: no spell (no state, cooldown or rank)", HomeFightFace.commandSpells(m)[zlLeft])
    }

    @Test fun theControllerRoomsCommandsAreDressedWithIt() {
        val m = padmap()
        RadialMeta.onSpellRadials(list(r1))
        RadialMeta.setIcon(1, 136051)
        assertEquals(136051, PadMapModel.command(m, "DSSRADIAL")!!.icon)
        assertEquals(136051, PadMapModel.commandOn(m, PadMapModel.slot(m, 2, 1)!!)!!.icon)
        assertEquals("a radial with no list and no choice yet: the command's own icon", book, PadMapModel.command(m, "DSSRADIAL2")!!.icon)
    }

    @Test fun theTapToCastSlotWearsItsStateOnlyWithASpell() {
        val bar = CastStripModel.parse(JSONObject("""{"type":"castbar","v":"cb19","n":8,"any":1,"e":[
            {"s":1,"k":"command","key":"DSSRADIAL","n":"Spell Radial","i":$book,"c":0,"ms":403},
            {"s":2,"k":"command","key":"DSMAP","n":"Open Map","i":134269,"c":1}]}"""))!!
        val s1 = bar.slots[0]
        assertEquals("the add-on's `ms` (cb19): the state and rank follow it", 403, s1.stateId); assertEquals(403, s1.rankId)
        RadialMeta.onSpellRadials(list(r1))
        RadialMeta.setIcon(1, 136052)
        val f = CastStripModel.radialFaced(s1)!!
        assertEquals(136052, f.icon); assertEquals(331, f.stateId); assertEquals(331, f.rankId)
        try {
            CastStripModel.States.put(mapOf(331 to CastStripModel.State(0, 0, -1)))
            assertEquals("its shade reads that spell's state (not usable: grey)", HoldCast.Shade.UNUSABLE, CastStripModel.shadeOf(f))
            RadialMeta.setIcon(1, 134400)
            val g = CastStripModel.radialFaced(s1)!!
            assertEquals(134400, g.icon); assertNull("the icon alone: no state", g.stateId); assertNull(g.rankId)
            assertEquals(HoldCast.Shade.NONE, CastStripModel.shadeOf(g))
        } finally { CastStripModel.States.put(emptyMap()) }
        val map = CastStripModel.radialFaced(bar.slots[1])!!
        assertEquals("another command: as it came", 134269, map.icon); assertNull(map.stateId)
    }

    @Test fun theChoiceIsToldToTheAddOnUntilItHoldsIt() {
        RadialMeta.onSpellRadials(list(r1, radial(2, null, item(8042, 136026))))
        assertTrue("nothing chosen: nothing to tell", RadialMeta.iconsToTell().isEmpty())
        RadialMeta.setIcon(1, 136052)
        assertEquals(listOf(1 to 136052), RadialMeta.iconsToTell())
        RadialMeta.onSpellRadials(list(radial(1, 136052, item(403, 136048), item(331, 136052)), radial(2, 136026, item(8042, 136026))))
        assertEquals("radial 2's old icon is cleared (0); radial 1 held", listOf(2 to 0), RadialMeta.iconsToTell())
        RadialMeta.onSpellRadials(list(radial(1, null, item(403, 136048)), v = "q9"))
        assertTrue("an add-on before q10 takes no icon: nothing told", RadialMeta.iconsToTell().isEmpty())
        val prev = RadialMeta.who
        RadialMeta.who = null
        try { assertTrue("no character known: nothing told", RadialMeta.iconsToTell().isEmpty()) } finally { RadialMeta.who = prev }
    }

    @Test fun theIconsTapsArePageFourAndSixAlternatingDigits() {
        val cells = PadMapModel.radialIconCells(1, 136052)!!
        val cols = cells.map { it.second }
        assertTrue(cells.all { it.first == PadMapModel.ROW_PADTAB })
        assertEquals(listOf(39, 38, 0, 16), cols.take(4))
        val digits = cols.drop(4)
        assertEquals(6, digits.size)
        digits.forEachIndexed { n, c -> assertTrue("digit $n on its half", if (n % 2 == 0) c in 0..15 else c in 16..31) }
        assertEquals(136052, digits.foldIndexed(0) { n, v, c -> v * 16 + (c - if (n % 2 == 0) 0 else 16) })
        assertTrue("never one column twice in a row", cols.zipWithNext().none { (a, b) -> a == b })
        assertEquals(listOf(39, 38, 0, 21), PadMapModel.radialIconCells(6, 0)!!.map { it.second }.take(4))
        assertNull(PadMapModel.radialIconCells(7, 1)); assertNull(PadMapModel.radialIconCells(1, 0x1000000))
        val others = PadMapModel.PAGE4_CODES.filterKeys { it != "radial icon" }.values
        assertTrue("its codes are its own", others.none { r -> (16..21).any { it in r } })
    }
}

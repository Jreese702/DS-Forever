package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * A SPELL RADIAL'S BUTTONS WEAR ITS PICKED SPELL (Radial.lua q9, PadMap m210, ActionBar cb19; the user: "My spell radials show books
 * instead of the picked spell icon on the action bars and tap to cast"). The app's halves, off-device: RadialMeta reads each radial's
 * shown spell from the `sradial` list (`p`; an older list without it: the first spell) and takes the app's own wheel cast at once;
 * Home's command places (HomeFightFace.commandIcons / commandSpells), the commands as the Controller room dresses them
 * (PadMapModel.dress) and the tap-to-cast bar's slots (CastStripModel.radialFaced, the `ms` the add-on sends) all follow it - its icon,
 * and the spell id its state, cooldown and rank badge follow. The book (133741) only for a radial with no spell.
 */
class RadialIconsTest {
    private val book = 133741

    @Before fun setUp() {
        PadMapModel.dress = { RadialMeta.dress(it) }
        RadialMeta.onSpellRadials(list())                               // no radial known: nothing shown
    }
    @After fun down() { RadialMeta.onSpellRadials(list()); PadMapModel.dress = { it } }

    private fun item(id: Int, icon: Int) = JSONObject().put("id", id).put("i", icon).put("n", "s$id")
    private fun radial(u: Int, p: Int?, vararg items: JSONObject) =
        JSONObject().put("u", u).put("items", JSONArray().apply { items.forEach { put(it) } }).apply { if (p != null) put("p", p) }
    private fun list(vararg r: JSONObject) =
        JSONObject().put("type", "sradial").put("v", "q9").put("r", JSONObject().put("list", JSONArray().apply { r.forEach { put(it) } }))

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
        return PadMapModel.parse(JSONObject().put("type", "padmap").put("v", "m210")
            .put("m", JSONObject().put("page", 1).put("sets", sets).put("commands", commands)))!!
    }

    @Test fun theListSaysEachRadialsShownSpell() {
        RadialMeta.onSpellRadials(list(radial(1, 331, item(403, 136048), item(331, 136052)), radial(2, null, item(324, 136051))))
        assertEquals(RadialMeta.Pick(331, 136052), RadialMeta.face("DSSRADIAL"))
        assertEquals("an older list (no `p`): the first spell", RadialMeta.Pick(324, 136051), RadialMeta.face("DSSRADIAL2"))
        assertNull("any other command has none", RadialMeta.face("DSMAP"))
        RadialMeta.onSpellRadials(list(radial(1, null)))
        assertNull("an empty radial shows no spell", RadialMeta.face("DSSRADIAL"))
    }

    @Test fun theAppsOwnWheelCastIsThePickAtOnce() {
        RadialMeta.onSpellRadials(list(radial(1, 403, item(403, 136048), item(331, 136052))))
        var told = 0
        val off = RadialMeta.onChange { told++ }
        try {
            RadialMeta.picked(1, 331, 136052)
            assertEquals(RadialMeta.Pick(331, 136052), RadialMeta.face("DSSRADIAL"))
            assertEquals("the listeners (Home, the Controller room, the cast bar) are told once", 1, told)
            RadialMeta.picked(1, 331, 136052)
            assertEquals("the same pick again tells nobody", 1, told)
            RadialMeta.onSpellRadials(list(radial(1, 331, item(403, 136048), item(331, 136052))))
            assertEquals("the add-on's list confirming it tells nobody", 1, told)
        } finally { off() }
    }

    @Test fun homesCommandPlacesWearThePickNotTheBook() {
        val m = padmap()
        val zlLeft = HomeFightFace.cmdKey(2, 1); val down = HomeFightFace.cmdKey(1, 4); val zrUp = HomeFightFace.cmdKey(3, 2)
        assertEquals("before any list: the command's own icon", book, HomeFightFace.commandIcons(m)[zlLeft])
        RadialMeta.onSpellRadials(list(radial(1, 331, item(403, 136048), item(331, 136052)), radial(2, null, item(324, 136051))))
        val icons = HomeFightFace.commandIcons(m)
        val spells = HomeFightFace.commandSpells(m)
        assertEquals(136052, icons[zlLeft]); assertEquals(331, spells[zlLeft])
        assertEquals(136051, icons[down]); assertEquals(324, spells[down])
        assertEquals("another command keeps its icon", 134269, icons[zrUp]); assertNull(spells[zrUp])
        RadialMeta.picked(1, 403, 136048)
        assertEquals(136048, HomeFightFace.commandIcons(m)[zlLeft]); assertEquals(403, HomeFightFace.commandSpells(m)[zlLeft])
    }

    @Test fun theControllerRoomsCommandsAreDressedWithThePick() {
        val m = padmap()
        RadialMeta.onSpellRadials(list(radial(1, 331, item(403, 136048), item(331, 136052))))
        assertEquals(136052, PadMapModel.command(m, "DSSRADIAL")!!.icon)
        val sl = PadMapModel.slot(m, 2, 1)!!
        assertEquals(136052, PadMapModel.commandOn(m, sl)!!.icon)
        assertEquals("a radial with no list yet: the command's own icon", book, PadMapModel.command(m, "DSSRADIAL2")!!.icon)
    }

    @Test fun theTapToCastSlotWearsThePickItsStateAndRank() {
        val bar = CastStripModel.parse(JSONObject("""{"type":"castbar","v":"cb19","n":8,"any":1,"e":[
            {"s":1,"k":"command","key":"DSSRADIAL","n":"Spell Radial","i":$book,"c":0,"ms":403},
            {"s":2,"k":"command","key":"DSMAP","n":"Open Map","i":134269,"c":1}]}"""))!!
        val s1 = bar.slots[0]
        assertEquals("the add-on's `ms` (cb19): the state and rank follow it", 403, s1.stateId); assertEquals(403, s1.rankId)
        RadialMeta.onSpellRadials(list(radial(1, 331, item(403, 136048), item(331, 136052))))
        val f = CastStripModel.radialFaced(s1)!!
        assertEquals(136052, f.icon); assertEquals(331, f.stateId); assertEquals(331, f.rankId)
        try {
            CastStripModel.States.put(mapOf(331 to CastStripModel.State(0, 0, -1)))
            assertEquals("its shade reads the pick's state (not usable: grey)", HoldCast.Shade.UNUSABLE, CastStripModel.shadeOf(f))
            assertEquals("before (no pick known) a command had no shade", HoldCast.Shade.NONE,
                CastStripModel.shadeOf(f.copy(castId = null)))
        } finally { CastStripModel.States.put(emptyMap()) }
        val map = CastStripModel.radialFaced(bar.slots[1])!!
        assertEquals("another command: as it came", 134269, map.icon); assertNull(map.stateId)
        RadialMeta.onSpellRadials(list(radial(1, null)))
        assertEquals("an empty radial: the slot as the add-on sent it", book, CastStripModel.radialFaced(s1)!!.icon)
    }
}

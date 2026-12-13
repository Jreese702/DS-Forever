package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Issue 695 CAST FROM THE SPELLBOOK (a player: portals and teleports from the book, outside of combat): the Cast button's taps, read
 * from the Hunter document the add-on's Lua really sends (pet-fixtures, tools/test_pet_spells.py) with the two columns Book.lua adds to
 * `win` when the core has the cast cell (tools/test_spellbook_cast.py checks the Lua side): the Cast pick, the spell's own two taps, then
 * the cast cell on `tcast`, in that order. No Cast for a pet's spell or a passive, or for an add-on without the cells.
 */
class SpellbookCastTest {
    private fun doc(cast: Boolean): JSONObject {
        val s = javaClass.classLoader!!.getResourceAsStream("pet-fixtures/spells_hunter.json")!!.bufferedReader().use { it.readText() }
        val o = JSONObject(s)
        if (cast) o.getJSONObject("s").getJSONObject("win").put("cast", 6).put("tc", 39)
        return o
    }

    @Test fun castIsThePickThenTheSpellThenTheCell() {
        val b = SpellsModel.parse(doc(cast = true))!!
        val sting = SpellsModel.tabs(b).flatMap { it.entries }.first { it.name == "Serpent Sting" }
        val cells = SpellsModel.castCells(b, sting)!!
        assertEquals("spells" to 6, cells.first())
        assertEquals(SpellsModel.bindCells(b, sting), cells.subList(1, cells.size - 1))
        assertEquals("tcast" to 39, cells.last())
    }

    @Test fun noCastForAPetsSpellOrAPassive() {
        val b = SpellsModel.parse(doc(cast = true))!!
        assertNull("a pet's spell", SpellsModel.castCells(b, b.petItems.first { it.name == "Growl" }))
        assertNull("a passive", SpellsModel.castCells(b, b.petItems.first { it.name == "Great Stamina" }))
    }

    @Test fun noCastWithAnOlderAddOn() {
        val b = SpellsModel.parse(doc(cast = false))!!
        val sting = SpellsModel.tabs(b).flatMap { it.entries }.first { it.name == "Serpent Sting" }
        assertNull(SpellsModel.castCells(b, sting))
    }
}

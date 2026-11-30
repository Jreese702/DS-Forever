package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * HUNTER PET BUFFS, THE PURE PART (the user, 2026-11-30, a hunter: "For hunters don't show the pet name in the party section in the
 * bottom, in the middle between the hunter and the pet put the buffs that are currently in the map"): who gets the strip
 * ([PartyLayout.petBuffs]), the first row's split ([PartyLayout.module] with petBuffs), and the strip's sizing ([PartyLayout.buffStrip]).
 */
class PartyPetBuffsTest {
    private fun mem(u: String, i: Int, c: String, dead: Boolean = false) =
        PartyModel.Member(u, i, if (u == "pet") "Grimfang" else "Me", c, null, "NONE", dead, false, "", 20, null)
    private fun party(cls: String, pet: Boolean, deadPet: Boolean = false, n: Int = 1): PartyModel.Party {
        val m = arrayListOf(mem("player", 0, cls))
        if (pet) m += mem("pet", PartyModel.PET_I, "")
        for (k in 1 until n) m += mem("party$k", k, "WARRIOR")
        return PartyModel.Party("m77", 1, false, null, null, false, n > 1, "bound", m,
            pd = if (deadPet) mem("pet", PartyModel.PET_I, "", dead = true) else null)
    }

    @Test fun aHunterWithAPetOutGetsTheStrip() {
        assertTrue(PartyLayout.petBuffs(party("HUNTER", pet = true), on = true))
        assertTrue(PartyLayout.petBuffs(party("HUNTER", pet = true, n = 4), on = true))      // in a group too
    }

    @Test fun nobodyElseDoes() {
        assertFalse("the switch off", PartyLayout.petBuffs(party("HUNTER", pet = true), on = false))
        assertFalse("a warlock's pet", PartyLayout.petBuffs(party("WARLOCK", pet = true), on = true))
        assertFalse("a hunter with no pet out", PartyLayout.petBuffs(party("HUNTER", pet = false), on = true))
        assertFalse("only the dead pet entry", PartyLayout.petBuffs(party("HUNTER", pet = false, deadPet = true), on = true))
        assertFalse("no party document", PartyLayout.petBuffs(null, on = true))
    }

    @Test fun theFirstRowSplitsYouBuffsPet() {
        for (mode in PartyLayout.Mode.values()) for (n in listOf(2, 4, 6)) {
            val plain = PartyLayout.module(mode, n, pet = true)
            val m = PartyLayout.module(mode, n, pet = true, petBuffs = true)
            assertNotNull(m.buffs); val z = m.buffs!!
            val you = m.cells[0]; val pet = m.cells[1]
            assertEquals("$mode $n: the same plates", plain.cells.size, m.cells.size)
            assertEquals("$mode $n: the same well", plain.well, m.well)
            assertEquals("$mode $n: the rows under it as they were", plain.cells.drop(2), m.cells.drop(2))
            assertEquals(you.t, z.t, 0.01f); assertEquals(you.b, z.b, 0.01f)
            assertEquals(you.r + PartyLayout.GAP, z.l, 0.01f)
            assertEquals(pet.l - PartyLayout.GAP, z.r, 0.01f)
            assertEquals(plain.cells[1].r, pet.r, 0.01f)
            assertEquals(PartyLayout.petCellW(you.h, mode, mode == PartyLayout.Mode.FIGHT_TOP), pet.w, 0.01f)
            assertTrue("$mode $n: the pet's cell is its portrait's (${pet.w})", pet.w < plain.cells[1].w)
            assertTrue("$mode $n: room for the buffs (${z.w})", z.w > 150f)
            assertTrue("$mode $n: you keep the bigger cell", you.w > z.w * 0.9f)
            assertEquals("a touch on the strip is no plate's", -1, PartyLayout.hit(m, z.cx, z.cy))
        }
    }

    @Test fun withoutTheSwitchTheRowIsAsBefore() {
        assertEquals(PartyLayout.module(PartyLayout.Mode.REST, 2, pet = true), PartyLayout.module(PartyLayout.Mode.REST, 2, pet = true, petBuffs = false))
        assertNull(PartyLayout.module(PartyLayout.Mode.REST, 2, pet = true).buffs)
        // no pet: nothing to split
        assertNull(PartyLayout.module(PartyLayout.Mode.REST, 3, pet = false, petBuffs = true).buffs)
    }

    private fun inside(z: PartyLayout.Box, s: PartyLayout.Strip) {
        for (b in s.cells) {
            assertTrue("$b in $z", b.l >= z.l - 0.01f && b.r <= z.r + 0.01f && b.t >= z.t - 0.01f && b.b + s.time <= z.b + 0.01f)
        }
        for (i in s.cells.indices) for (j in i + 1 until s.cells.size) {
            val a = s.cells[i]; val b = s.cells[j]
            assertTrue("no two icons overlap", a.r <= b.l + 0.01f || b.r <= a.l + 0.01f || a.b <= b.t + 0.01f || b.b <= a.t + 0.01f)
        }
    }

    @Test fun theStripFitsItsRoom() {
        val z = PartyLayout.module(PartyLayout.Mode.REST, 2, pet = true, petBuffs = true).buffs!!
        // a few: one line, the map's size or as big as the row allows
        val three = PartyLayout.buffStrip(z, 3)
        assertEquals(1, three.lines); assertEquals(3, three.cells.size); assertEquals(0, three.more)
        assertTrue("readable (${three.icon})", three.icon >= 36f)
        inside(z, three)
        // more: the icons shrink on one line, then two lines
        val six = PartyLayout.buffStrip(z, 6)
        assertEquals(6, six.cells.size); assertEquals(0, six.more); inside(z, six)
        val twelve = PartyLayout.buffStrip(z, 12)
        assertEquals(2, twelve.lines); assertEquals(12, twelve.cells.size); assertEquals(0, twelve.more); inside(z, twelve)
        // too many: the last cell counts the rest
        val forty = PartyLayout.buffStrip(z, 40)
        assertEquals(2, forty.lines); assertTrue(forty.more > 0)
        assertEquals(40, forty.cells.size - 1 + forty.more)
        inside(z, forty)
        // none: nothing
        assertTrue(PartyLayout.buffStrip(z, 0).cells.isEmpty())
    }

    @Test fun aFightsTallerRowsGetBiggerIcons() {
        val rest = PartyLayout.module(PartyLayout.Mode.REST, 2, pet = true, petBuffs = true).buffs!!
        val fight = PartyLayout.module(PartyLayout.Mode.FIGHT_ON, 2, pet = true, petBuffs = true).buffs!!
        assertTrue(PartyLayout.buffStrip(fight, 4).icon > PartyLayout.buffStrip(rest, 4).icon)
        assertTrue(PartyLayout.buffStrip(fight, 4).icon <= PartyLayout.BUFF_MAX)
        inside(fight, PartyLayout.buffStrip(fight, 9))
    }

    @Test fun theTimesReadAsTheMapsDo() {
        assertEquals("45 s", PartyLayout.buffTime(45))
        assertEquals("29 m", PartyLayout.buffTime(29 * 60 + 10))
        assertEquals("1 h", PartyLayout.buffTime(3600))
    }
}

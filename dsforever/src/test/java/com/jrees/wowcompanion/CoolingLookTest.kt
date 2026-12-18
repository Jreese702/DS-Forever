package com.jrees.wowcompanion

import com.jrees.wowcompanion.HoldCast.Shade as S
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE 720 (a warrior: "in most cases vengeance's cooldown doesnt show while the attack actually is on cooldown"): a reactive spell
 * reads not usable for its whole own cooldown; the bars greyed it and laid the dark sweep over the grey, and left its Cooldown numbers
 * out. While a slot's OWN cooldown runs it now shows as a cooling usable spell (CoolingLook), on the tap-to-cast bar, the controller's
 * buttons and the hold badge alike.
 */
class CoolingLookTest {
    private fun kt(name: String): String {
        val roots = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
        return roots.map { File(it, name) }.first { it.isFile }.readText()
    }

    @Test fun anOwnCooldownTakesTheUnusableGreyAway() {
        // Revenge after its use: u=0 (the parry window spent) and cooling: no grey, the sweep shows
        assertEquals(S.NONE, CoolingLook.shade(HoldCast.badgeShade(0, 0, 1), ownCooling = true))
        // not cooling: grey as ever (a reactive spell waiting for its dodge / block / parry)
        assertEquals(S.UNUSABLE, CoolingLook.shade(HoldCast.badgeShade(0, 0, 1), ownCooling = false))
        // the other shades stay: out of range red and not enough power blue say something the sweep does not
        assertEquals(S.RANGE, CoolingLook.shade(HoldCast.badgeShade(1, 0, 0), ownCooling = true))
        assertEquals(S.MANA, CoolingLook.shade(HoldCast.badgeShade(0, 1, 1), ownCooling = true))
        assertEquals(S.NONE, CoolingLook.shade(S.NONE, ownCooling = true))
        assertTrue(CoolingLook.usable(0, ownCooling = true)); assertFalse(CoolingLook.usable(0, ownCooling = false))
        assertTrue(CoolingLook.usable(1, ownCooling = false))
    }

    @Test fun cooldownNumbersShowOnAnUnusableCoolingSlot() {
        assertTrue("an own cooldown, the setting on: its seconds, usable or not", CoolingLook.numbers(ownCooling = true, on = true))
        assertFalse("the setting off (the default): none", CoolingLook.numbers(ownCooling = true, on = false))
        assertFalse("no own cooldown (the GCD's sweep): none", CoolingLook.numbers(ownCooling = false, on = true))
    }

    @Test fun everyBarSharesTheRule() {
        val strip = kt("CastStripView.kt")
        assertTrue("the strip's icon shade", strip.contains("val shade = CoolingLook.shade(stateShade, ownCooling)"))
        assertTrue("the strip's own cooldown: castcd's, never the GCD",
            strip.contains("cds[i]?.let { cd -> !cd.gcd && CastStripModel.sweepLeft(cd, cdAt, now) > 0f } == true"))
        assertFalse("the strip's numbers no longer drop an unusable slot", strip.contains("shade == HoldCast.Shade.UNUSABLE || !CastSettings.cdNumbers"))
        assertTrue("the skill alert still reads the spell's own state", strip.contains("SkillAlert.now(s.stateId ?: 0, stateShade != HoldCast.Shade.UNUSABLE, ownCooling)"))
        val cast = kt("CastView.kt")
        assertTrue(cast.contains("val ownCooling = !empty && ((st != null && st.cd == 1) || fightCd > 0f)"))
        assertTrue(cast.contains("val usable = st == null || CoolingLook.usable(st.u, ownCooling)"))
        assertTrue(cast.contains("CoolingLook.numbers(ownCooling, CastSettings.cdNumbers)"))
        assertFalse(cast.contains("(st == null || st.u == 1) && CastSettings.cdNumbers"))
        assertTrue("the hold badge too", cast.contains("HoldArt.stateFilter(it.u, it.m, it.r, cooling = sw > 0f)"))
        assertTrue(kt("HoldArt.kt").contains("CoolingLook.shade(HoldCast.badgeShade(u, m, r), cooling)"))
    }

    /** the 12-17 run's leftover: the add-on's top bar (ActionBar nbar57) says a grey-under-its-sweep spell; the app's line for the report */
    @Test fun theTopBarsGreyCooldownLine() {
        val d = org.json.JSONObject().put("type", "greycd").put("v", "nbar57").put("id", 6572).put("p", 3).put("r", 1).put("fight", true).put("n", 2)
        assertEquals("top bar: spell 6572 drawn not-usable grey under its own cooldown sweep (button 3, the game's duration, in a fight; 2 this login)",
            CoolingLook.greyCdLine(d))
        d.put("r", 2).put("fight", false)
        assertTrue(CoolingLook.greyCdLine(d)!!.contains("the learned estimate, out of a fight"))
        assertEquals(null, CoolingLook.greyCdLine(org.json.JSONObject().put("type", "greycd")))
        // current only, never replayed; logged for the report
        assertTrue(DocMemory.SKIP.contains("greycd"))
        assertTrue(kt("CompanionHost.kt").contains("\"greycd\" -> if (current) CoolingLook.greyCdLine(msg)?.let { Log.i(\"WCCAST\", it); DiagLog.event(\"cast\", it) }"))
    }
}

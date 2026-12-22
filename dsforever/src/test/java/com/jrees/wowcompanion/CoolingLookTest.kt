package com.jrees.wowcompanion

import com.jrees.wowcompanion.HoldCast.Shade
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE 720, "CAN'T USE IT" AND THE COOLDOWN ARE TWO LAYERS (2026-12-21; a warrior on 1.0.60: "Whenever Revenge/Overpower/Victory rush is on
 * cooldown, it is highlighted (as "conditions met"), with the cooldown running down - even if the conditions aren't actually met"; the
 * owner's pick "A: no colour, half bright"). The game's usable word alone makes the grey, whatever cools; the cooldown is the same dark pie
 * over it, and on the grey its OWN cooldown has a light line on its moving edge too (CoolingLook). The look itself by pixels on every bar:
 * app's CooldownLookShotsTest; the add-on's own top bar: tools/test_grey_cd_look.py.
 */
class CoolingLookTest {
    private val roots = listOf("../companion/app/src/main", "companion/app/src/main")
    private fun src(path: String): String = roots.map { File(it, path) }.first { it.isFile }.readText().replace("\r\n", "\n")
    private fun kt(name: String): String = src("java/com/jrees/wowcompanion/$name")

    /** the logs behind it (a reactive spell pressed, its own 5 s cooldown running): not usable at first, usable again before the 5 s are
     *  over - usable is a fact of its own, so the shade takes no cooldown at all */
    @Test fun theGreyIsTheUsableWordAlone() {
        assertEquals("not usable", Shade.UNUSABLE, HoldCast.badgeShade(0, 0, 1))
        assertEquals("usable again, still cooling: plain", Shade.NONE, HoldCast.badgeShade(1, 0, 1))
        // two at once, as ever: missing power says itself (the game answers "not usable" for it too), range red over it, the grey over both
        assertEquals(Shade.MANA, HoldCast.badgeShade(0, 1, 1))
        assertEquals(Shade.RANGE, HoldCast.badgeShade(0, 1, 0))
        assertEquals(Shade.UNUSABLE, HoldCast.badgeShade(0, 0, 0))
        val cast = kt("CastView.kt")
        assertTrue("the big buttons: the game's answer, no cooldown in it", cast.contains("val usable = st == null || st.u == 1\n"))
        assertTrue("the tap-to-cast bar: the state's shade as it is", kt("CastStripView.kt").contains("pIcon.colorFilter = when (stateShade) {"))
        assertTrue("the hold badge", cast.contains("HoldArt.stateFilter(it.u, it.m, it.r)") && !cast.contains("cooling = sw"))
        assertTrue(kt("HoldArt.kt").contains("fun stateFilter(u: Int, m: Int, r: Int): ColorFilter? = when (HoldCast.badgeShade(u, m, r)) {"))
        for (f in listOf("CastView.kt", "CastStripView.kt", "HoldArt.kt"))
            assertFalse("$f: 1.0.60's rule is gone", Regex("CoolingLook\\.(shade|usable)\\(").containsMatchIn(kt(f)))
    }

    /** the light line and the seconds: its OWN cooldown's, never the global one's; the line on a grey icon only */
    @Test fun theLightEdgeAndTheSeconds() {
        assertTrue("not usable, its own cooldown", CoolingLook.edge(grey = true, own = true))
        assertFalse("not usable, the global cooldown", CoolingLook.edge(grey = true, own = false))
        assertFalse("usable: the pie reads by itself", CoolingLook.edge(grey = false, own = true))
        assertTrue("an own cooldown, the setting on: its seconds, usable or not", CoolingLook.numbers(ownCooling = true, on = true))
        assertFalse("the setting off (the default): none", CoolingLook.numbers(ownCooling = true, on = false))
        assertFalse("the global cooldown: none", CoolingLook.numbers(ownCooling = false, on = true))
    }

    /** the documents say which cooldown is only the global one (`g`); it was parsed and dropped, so every cast lit a spell that can't be used
     *  on the fight buttons and the ZL / ZR layers */
    @Test fun theGlobalCooldownsWordReachesTheButton() {
        val face = PadMapModel.parseCd(JSONObject("""{"type":"facecd","k":{"5":{"d":1.5,"l":1.2,"g":true},"6":{"d":5,"l":4,"e":true}}}"""))!!
        assertTrue(face[5]!!.gcd); assertFalse(face[6]!!.gcd)
        val trig = PadMapModel.parseTrigCd(JSONObject("""{"type":"trigcd","v":"tcd2","k":{"rt1":{"d":1.5,"l":1.2,"g":true},"rt2":{"d":5,"l":4}}}"""))!!
        assertTrue(trig[16]!!.gcd); assertFalse(trig[17]!!.gcd)
        assertTrue("Home hands facecd's on", kt("HomeView.kt").contains("castView.fightCooldown(pos, sd.first, sd.second, gcd = cds[pos]?.gcd == true)"))
        val cast = kt("CastView.kt")
        assertTrue("trigcd's is kept with its place", cast.contains("trigCdGcd[key] = cd.gcd"))
        assertTrue("... and said with the answer the slot is drawn by", cast.contains("trigCdGcd[key]) else fcNone()") && cast.contains("fightCdGcd[src]) else fcNone()"))
        assertTrue("the slot's own cooldown = not that word", cast.contains("own = !fcGcd"))
        assertFalse("nothing guesses it by the length", cast.contains("CdNumbers.GCD_S"))
    }

    /** the bare D-pad's own slots (the DS toolbar off) had no time in a fight, so no pie: `trigcd` has them now as layer n */
    @Test fun theBareLayersOwnSlotsAreInTheDocument() {
        val m = PadMapModel.parseTrigCd(JSONObject("""{"type":"trigcd","v":"tcd2","k":{"n1":{"d":5,"l":3,"e":true},"n4":{"d":1.5,"l":1,"g":true},
            "lt1":{"d":10,"l":4},"lr8":{"d":30,"l":30},"n0":{"d":5,"l":2},"x1":{"d":5,"l":2},"n2":{"d":5,"l":0}}}"""))!!
        assertEquals("layer x 8 + position - 1: n 0, ZL 1, ZL+ZR 3; a bad place or none left: out", setOf(0, 3, 8, 31), m.keys)
        assertTrue(m[3]!!.gcd)
        val ab = src("assets/companion/addons/WowCompanion/ActionBar.lua")
        assertTrue("the add-on sends them", ab.contains("""KEY = { [1] = "n", [2] = "lt", [3] = "rt", [4] = "lr" } }"""))
    }

    /** what 1.0.60 believed ("reads not usable for the whole of its own cooldown") stands nowhere as a fact, and the log line that looked for
     *  "a grey spell under its own sweep" (ActionBar nbar57) is gone with it */
    @Test fun theWrongBeliefAndItsLogLineAreGone() {
        val ab = src("assets/companion/addons/WowCompanion/ActionBar.lua")
        for ((f, t) in mapOf("CastStripView.kt" to kt("CastStripView.kt"), "CastView.kt" to kt("CastView.kt"), "ActionBar.lua" to ab)) {
            assertFalse("$f: not usable all through its cooldown", Regex("reads\\s+not usable all through|for the whole of its").containsMatchIn(t))
            assertFalse(f, t.contains("greyCd"))
        }
        assertFalse(DocMemory.SKIP.contains("greycd"))
        assertFalse(kt("CompanionHost.kt").contains("greycd"))
    }
}

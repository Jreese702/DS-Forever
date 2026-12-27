package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B BOUND OUT OF COMBAT, ONE RULE EVERYWHERE (HomeBKeep; a player's report on 1.0.61: "controller room allows assigning a button to B in
 * combat mode which clashes with exiting combat mode"; the user's pick 2026-12-19 "Quick bugs: 733 + 723 + 725"). Out of combat with an
 * attack armed the add-on keeps a bound B (its tap casts the binding); Home's B used to shrink Home and give A / X / Y back on that same
 * tap. Proves: Home waits on a bound B's tap out of combat (the attack armed) as in a fight; with nothing armed, given back, no binding,
 * Combat controls off or a trigger held it is today's B; with B's Back on a double tap out of a fight Home does nothing on the press;
 * out of a fight Home's grow follows the add-on's give-back (1 -> 0) and re-arm (0 -> 1), never in a fight or on Top screen.
 */
class HomeBKeepTest {
    private fun map(fight: Boolean, combat: Boolean = false, bBound: Boolean = true, armed: Boolean = true, cc: Boolean = true,
                    dt: Boolean = false): PadMapModel.Map {
        val b = if (bBound) ""","cf":{"n":"Victory Rush","id":34428,"i":132342}""" else ""
        val face = """{"cc":$cc${if (armed) ""","armed":{"5":"r"}""" else ""}}"""
        return PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m249","m":{"page":1,"pages":3,"combat":$combat,"fight":$fight,
            "face":$face${if (dt) ""","bd":{"dt":1}""" else ""},
            "sets":[{"set":1,"slots":[{"pos":7,"kind":"fixed"$b},{"pos":5,"kind":"fixed"}]}]}}"""))!!
    }

    @Test fun aBoundBsTapOutOfCombatWithAnAttackArmedIsTheBindingsAlone() {
        val m = map(fight = true, combat = false)
        assertNull("the fight's rule alone (bRef) does not see it: the game is not in combat", HomeFightFace.bRef(m))
        assertTrue("the add-on keeps B: Home sees it", HomeBKeep.kept(m))
        assertTrue("Home waits (no shrink, no give-back tap on the key-down)", HomeBKeep.waits(m, triggerHeld = false))
        assertFalse("B's Back on a hold: Home acts at the hold's fire point, as the add-on's Back", HomeBKeep.dtOut(m))
    }

    @Test fun inAFightAsBefore() {
        val m = map(fight = true, combat = true)
        assertTrue(HomeFightFace.bRef(m) != null)
        assertTrue(HomeBKeep.waits(m, triggerHeld = false))
        assertFalse("in a fight the double tap rule is not Home's edge (unchanged)", HomeBKeep.dtOut(map(fight = true, combat = true, dt = true)))
    }

    @Test fun todaysBWhenTheAddOnDoesNotKeepIt() {
        assertFalse("given back / nothing armed: the switch off", HomeBKeep.waits(map(fight = false), triggerHeld = false))
        assertFalse("no binding on B", HomeBKeep.waits(map(fight = true, bBound = false), triggerHeld = false))
        assertFalse("Combat controls off", HomeBKeep.waits(map(fight = true, cc = false), triggerHeld = false))
        assertFalse("a trigger held: a layer's B", HomeBKeep.waits(map(fight = true), triggerHeld = true))
        assertFalse("out of combat with no face held by the router: B is not carried (the game's Back)",
            HomeBKeep.waits(map(fight = true, armed = false), triggerHeld = false))
        assertFalse("no padmap yet", HomeBKeep.waits(null, triggerHeld = false))
    }

    @Test fun aDoubleTapOutOfAFightIsTheAddOnsEdgeAlone() {
        val m = map(fight = true, dt = true)
        assertTrue(HomeBKeep.waits(m, triggerHeld = false))
        assertTrue("nothing on the press: the add-on's give-back edge brings Home down", HomeBKeep.dtOut(m))
    }

    @Test fun theGrowFollowsTheAddOnsSwitchOutOfAFight() {
        assertEquals(HomeBKeep.Edge.MINIMIZE, HomeBKeep.edge(was = true, isNow = false, combat = false, fighting = false, topLive = false))
        assertEquals(HomeBKeep.Edge.REARM, HomeBKeep.edge(was = false, isNow = true, combat = false, fighting = false, topLive = false))
        assertEquals("no change", HomeBKeep.Edge.NONE, HomeBKeep.edge(true, true, false, false, false))
        assertEquals("the game's fight: Home's B as always", HomeBKeep.Edge.NONE, HomeBKeep.edge(true, false, true, false, false))
        assertEquals("a current fight word", HomeBKeep.Edge.NONE, HomeBKeep.edge(true, false, false, true, false))
        assertEquals("Top screen has its own sync", HomeBKeep.Edge.NONE, HomeBKeep.edge(true, false, false, false, true))
        // issue 765: re-armed IN a fight (an enemy targeted again): back up
        assertEquals("in a fight, up", HomeBKeep.Edge.REARM, HomeBKeep.edge(false, true, true, true, false))
        // B after a room: 4 s of following the add-on, from the leave on
        assertTrue(HomeBKeep.follows(1_000L, 1_000L)); assertTrue(HomeBKeep.follows(1_000L, 4_999L))
        assertFalse(HomeBKeep.follows(1_000L, 5_000L)); assertFalse("never left", HomeBKeep.follows(0L, 10L))
        assertEquals("Top screen's own, up", HomeBKeep.Edge.NONE, HomeBKeep.edge(false, true, true, true, true))
    }

    @Test fun theGrowComesDownAndBackWithTheEdges() {
        val g = HomeGrow()
        val t = 1_000L
        g.noteAttack(on = true, current = true, now = t)
        assertTrue("an attack started out of combat: the controller grows", g.shown(t))
        // the add-on's give-back (a bound B's hold or double tap, or m249's let-go): Home follows - minimize
        assertTrue(g.minimize(t + 500))
        assertFalse(g.shown(t + 500))
        // m21's re-arm on a living enemy: Home grows again
        assertTrue(g.rearm())
        assertTrue(g.shown(t + 900))
    }
}

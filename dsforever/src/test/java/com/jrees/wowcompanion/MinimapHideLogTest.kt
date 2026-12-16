package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Map.lua mh1 (a player, 2026-12-15: the quest area's outline on the top screen with the minimap off): the put-backs in the app's log */
class MinimapHideLogTest {
    private fun doc(s: String) = JSONObject(s)

    @Test fun aShownMinimapSaysShown() {
        assertEquals("minimap hide: shown", MinimapHideLog.line(doc("""{"minimapHidden":false}""")))
    }

    @Test fun theHiddenMinimapSaysEachSetterOutAndInAFight() {
        val l = MinimapHideLog.line(doc("""{"mmk":1,"mmi":1,"mmg":3,"mmv":"mh1","mmf":"MinimapCluster",
            "mmpb":{"k":0,"kc":2,"q":1,"qc":0,"t":0,"tc":0,"a":0,"ac":1}}"""))
        assertEquals("minimap hide mh1: mask 1 icons 1 rings 3/3, put-backs mask 0/2, quest ring 1/0, bonus ring 0/0, dig ring 0/1 (out/in fight)", l)
        assertTrue("no frame or place names", !l.contains("MinimapCluster"))
    }

    @Test fun anOlderAddOnWithNoCountsStillLogs() {
        assertEquals("minimap hide ?: mask 1 icons 0 rings 2/3, put-backs unknown", MinimapHideLog.line(doc("""{"mmk":1,"mmi":0,"mmg":2}""")))
    }

    @Test fun theWatchSaysOnlyChanges() {
        val w = MinimapHideLog.Watch()
        val a = """{"mmk":1,"mmi":1,"mmg":3,"mmv":"mh1","mmpb":{"k":0,"kc":0,"q":0,"qc":0,"t":0,"tc":0,"a":0,"ac":0}}"""
        val b = """{"mmk":1,"mmi":1,"mmg":3,"mmv":"mh1","mmpb":{"k":0,"kc":1,"q":0,"qc":0,"t":0,"tc":0,"a":0,"ac":0}}"""
        assertTrue(w.next(doc(a)) != null)
        assertNull("the same document says nothing", w.next(doc(a)))
        assertTrue("a new put-back is said", w.next(doc(b))!!.contains("mask 0/1"))
        assertNull(w.next(doc(b)))
        assertEquals("minimap hide: shown", w.next(doc("{}")))
        assertNull(w.next(doc("{}")))
    }
}

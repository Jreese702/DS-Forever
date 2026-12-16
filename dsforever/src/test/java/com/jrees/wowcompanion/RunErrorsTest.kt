package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** issue 709: blocked actions, Lua errors and loot-roll lines kept for the whole run, for the problem report. Off-device. */
class RunErrorsTest {
    @Before fun clear() = RunErrors.reset()

    @Test fun noneSaysNone() {
        assertEquals(listOf("Blocked actions and Lua errors this run: none", "Loot rolls this run: none"), RunErrors.reportLines())
    }

    @Test fun luaErrorLineNamesTheAddonAndKeepsItShort() {
        val o = JSONObject().put("msg", "Interface/AddOns/Blizzard_GroupLoot/x.lua:12: bad\nnext").put("addon", "Blizzard_GroupLoot").put("n", 3)
        assertEquals("Blizzard_GroupLoot: Interface/AddOns/Blizzard_GroupLoot/x.lua:12: bad next (3 this load)", RunErrors.luaErrLine(o))
        val long = JSONObject().put("msg", "y".repeat(500)).put("n", 1)
        assertEquals("?: " + "y".repeat(200) + " (1 this load)", RunErrors.luaErrLine(long))
    }

    @Test fun rollLines() {
        assertEquals("roll 61 start", RunErrors.rollLine(JSONObject().put("ev", "start").put("id", 61)))
        assertEquals("roll 61 press greed pad=game: pressed",
            RunErrors.rollLine(JSONObject().put("ev", "press").put("id", 61).put("kind", "greed").put("pad", "game").put("res", "pressed")))
        assertEquals("roll 62 answer need not confirmed asked first",
            RunErrors.rollLine(JSONObject().put("ev", "answer").put("id", 62).put("kind", "need").put("ok", 0).put("asked", 1)))
        assertEquals("roll 62 answer need confirmed", RunErrors.rollLine(JSONObject().put("ev", "answer").put("id", 62).put("kind", "need").put("ok", 1)))
        assertEquals("roll 62 press need pad=pad:bags: already rolled",
            RunErrors.rollLine(JSONObject().put("ev", "press").put("id", 62).put("kind", "need").put("pad", "pad:bags").put("res", "already rolled")))
        assertEquals("roll - dropall", RunErrors.rollLine(JSONObject().put("ev", "dropall")))
    }

    @Test fun theReportKeepsTheWholeRunNewestLast() {
        val t = 1_700_000_000_000L
        RunErrors.block("WowCompanionInteract blocked: RollOnLoot()", t)
        val l = RunErrors.luaErr(JSONObject().put("msg", "x.lua:1: boom").put("addon", "WowCompanion").put("n", 1), t)
        assertEquals("WowCompanion: x.lua:1: boom (1 this load)", l)
        RunErrors.roll(JSONObject().put("ev", "start").put("id", 7), t)
        val r = RunErrors.reportLines()
        assertEquals("Blocked actions and Lua errors this run: 2:", r[0])
        assertTrue(r[1].endsWith(" blocked: WowCompanionInteract blocked: RollOnLoot()"))
        assertTrue(r[2].endsWith(" Lua error: WowCompanion: x.lua:1: boom (1 this load)"))
        assertEquals("Loot rolls this run: 1 lines:", r[3])
        assertTrue(r[4].endsWith(" roll 7 start"))
    }

    @Test fun onlyTheNewestAreKept() {
        for (i in 1..(RunErrors.KEEP + 5)) RunErrors.block("b$i")
        val r = RunErrors.reportLines()
        assertEquals("Blocked actions and Lua errors this run: ${RunErrors.KEEP + 5} (the last ${RunErrors.KEEP}):", r[0])
        assertFalse(r.any { it.endsWith(" b5") })
        assertTrue(r[RunErrors.KEEP].endsWith(" b${RunErrors.KEEP + 5}"))
    }
}

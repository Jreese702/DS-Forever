package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * feat/city-cpu (the owner, 2026-12-02: the Thor runs Stormwind at about 20 fps, the game's main thread at 86 % of the prime core; "Are
 * we able to move our addons off the main core?" and "what about using multi core processing?", then "Sure" to a test-build "DirectX 12
 * (experimental)" switch and a readout of our add-ons' cost):
 * - [AddonCost]: the Hub's "acost" documents -> one "addon cost 30 s" line, test builds only; no profiler -> one line per run.
 */
class CityCpuTest {
    private val M = PerformanceTileModel
    private val notes = ArrayList<String>()

    @After fun restore() {
        AddonCost.testBuild = { ThirdPartyAddons.testBuild() }
        AddonCost.note = { MemWatch.note(it) }
        AddonCost.reset()
    }

    // ---- the add-on cost readout

    private fun doc(tot: Long, fr: Long?, oth: Long, vararg each: Pair<String, Long>) = JSONObject().apply {
        put("type", "acost"); put("v", "hub93"); put("tot", tot); fr?.let { put("fr", it) }; put("oth", oth); put("n", 20)
        put("a", JSONObject().apply { for ((k, v) in each) put(k, v) })
    }

    @Test fun theLineAveragesTheWindowOursFirst() {
        val rs = listOf(
            AddonCost.parse(doc(2400, 48000, 600, "WowCompanionHub" to 600, "WowCompanion" to 500, "Polestar" to 400, "QuestieDB" to 20,
                "Spoken" to 100, "Manners" to 30, "WowCompanionSpells" to 120), 0L)!!,
            AddonCost.parse(doc(2600, 50000, 800, "WowCompanionHub" to 640, "WowCompanion" to 600, "Polestar" to 400, "QuestieDB" to 20,
                "Spoken" to 100, "Manners" to 30), 10_000L)!!)
        assertEquals("addon cost 30 s: total 2.50 ms/frame of 49.0 ms; WowCompanionHub 0.62, WowCompanion 0.55, WowCompanionSpells 0.06, " +
            "Polestar 0.40, QuestieDB 0.02, Spoken 0.10, Manners 0.03, others 0.70 (2 reads)", AddonCost.line(rs, 30_000L))
        // no frame time read: no "of"
        val noFr = AddonCost.parse(doc(1000, null, 1000), 0L)!!
        assertEquals("addon cost 30 s: total 1.00 ms/frame; others 1.00 (1 reads)", AddonCost.line(listOf(noFr), 30_000L))
        assertNull(AddonCost.line(emptyList(), 30_000L))
    }

    @Test fun oneLinePerWindowInATestBuild() {
        AddonCost.testBuild = { true }
        AddonCost.note = { notes += it }
        AddonCost.reset()
        val d = doc(2000, 50000, 500, "WowCompanionHub" to 1000, "Polestar" to 500)
        AddonCost.onDoc(d, 1_000L)
        AddonCost.onDoc(d, 11_000L)
        AddonCost.onDoc(d, 21_000L)
        assertTrue(notes.isEmpty())
        AddonCost.onDoc(d, 31_000L)
        assertEquals(listOf("addon cost 30 s: total 2.00 ms/frame of 50.0 ms; WowCompanionHub 1.00, Polestar 0.50, others 0.50 (4 reads)"), notes)
        assertEquals(notes.last(), AddonCost.last)
        AddonCost.onDoc(d, 41_000L)
        assertEquals(1, notes.size)
    }

    @Test fun aReleaseBuildWritesNothing() {
        AddonCost.testBuild = { false }
        AddonCost.note = { notes += it }
        AddonCost.reset()
        for (t in 0L..100_000L step 10_000L) AddonCost.onDoc(doc(2000, 50000, 500), t)
        AddonCost.onDoc(JSONObject().put("type", "acost").put("na", 1), 0L)
        assertTrue(notes.isEmpty())
    }

    @Test fun noProfilerIsSaidOncePerRun() {
        AddonCost.testBuild = { true }
        AddonCost.note = { notes += it }
        AddonCost.reset()
        val na = JSONObject().put("type", "acost").put("v", "hub93").put("na", 1)
        AddonCost.onDoc(na, 0L); AddonCost.onDoc(na, 10_000L)
        assertEquals(listOf("addon cost: the game has no add-on profiler (C_AddOnProfiler)"), notes)
        AddonCost.reset()
        AddonCost.onDoc(na, 0L)
        assertEquals(2, notes.size)
        assertNull(AddonCost.parse(na, 0L))
        // an empty document (the add-on count failed): "a" is an empty array, read as no add-ons
        val empty = AddonCost.parse(JSONObject("""{"type":"acost","v":"hub93","a":[],"oth":0,"n":0,"tot":0}"""), 0L)!!
        assertTrue(empty.each.isEmpty())
    }

    @Test fun staleReadsAreDropped() {
        AddonCost.testBuild = { true }
        AddonCost.note = { notes += it }
        AddonCost.reset()
        AddonCost.onDoc(doc(9000, 50000, 9000), 0L)               // then a long pause (a loading screen)
        AddonCost.onDoc(doc(1000, 50000, 1000), 60_000L)
        assertEquals(listOf("addon cost 30 s: total 1.00 ms/frame of 50.0 ms; others 1.00 (1 reads)"), notes)
    }

    @Test fun theDocumentIsCurrentOnly() {
        assertTrue("acost" in DocMemory.SKIP)
        assertFalse(DocMemory.keeps("acost"))
    }
}

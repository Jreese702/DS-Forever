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
 * - [GameApi]: -d3d12 only in a test build with the switch on; the Restart line; the "perf start" line;
 * - Settings > Performance: the switch shows in test builds only, in the Frame limit band, with the restart notice;
 * - [AddonCost]: the Hub's "acost" documents -> one "addon cost 30 s" line, test builds only; no profiler -> one line per run.
 */
class CityCpuTest {
    private val M = PerformanceTileModel
    private val notes = ArrayList<String>()

    @After fun restore() {
        GameApi.testBuild = { ThirdPartyAddons.testBuild() }
        GameApi.launched = null
        AddonCost.testBuild = { ThirdPartyAddons.testBuild() }
        AddonCost.note = { MemWatch.note(it) }
        AddonCost.reset()
    }

    // ---- DirectX 12 (experimental): the launch argument

    @Test fun d3d12OnlyInATestBuildWithTheSwitchOn() {
        assertEquals("-d3d12", GameApi.arg(test = true, on = true))
        assertEquals("-d3d11", GameApi.arg(test = true, on = false))
        assertEquals("-d3d11", GameApi.arg(test = false, on = true))      // a release build ignores a stored On
        assertEquals("-d3d11", GameApi.arg(test = false, on = false))
    }

    @Test fun chooseKeepsTheStartsArgument() {
        GameApi.testBuild = { true }
        assertEquals("-d3d12", GameApi.choose(true)); assertEquals("-d3d12", GameApi.launched)
        assertEquals("-d3d11", GameApi.choose(false)); assertEquals("-d3d11", GameApi.launched)
        GameApi.testBuild = { false }
        assertEquals("-d3d11", GameApi.choose(true)); assertEquals("-d3d11", GameApi.launched)
        GameApi.testBuild = { error("no flag") }
        assertFalse(GameApi.shown())
        assertEquals("-d3d11", GameApi.choose(true))
    }

    @Test fun theRestartWaitsOnlyForADifferentApi() {
        assertFalse(GameApi.needsRestart(null, test = true, on = true))      // no game started in this process
        assertTrue(GameApi.needsRestart("-d3d11", test = true, on = true))
        assertTrue(GameApi.needsRestart("-d3d12", test = true, on = false))
        assertFalse(GameApi.needsRestart("-d3d12", test = true, on = true))
        assertFalse(GameApi.needsRestart("-d3d11", test = false, on = true))  // a release build: always -d3d11
    }

    @Test fun thePerfStartLineSaysWhichApi() {
        assertEquals("perf start: graphics API D3D12 (-d3d12, DirectX 12 (experimental) on)", GameApi.startLine("-d3d12", true))
        assertEquals("perf start: graphics API D3D11 (-d3d11, DirectX 12 (experimental) off)", GameApi.startLine("-d3d11", true))
        assertEquals("perf start: graphics API D3D11 (-d3d11)", GameApi.startLine("-d3d11", false))
        assertTrue(GameApi.startLine("-d3d12", true).startsWith("perf start: "))
    }

    // ---- Settings > Performance: the switch's visibility and its restart notice

    @Test fun theSwitchShowsInTestBuildsOnly() {
        // a release build's state: d3d12 null - no line
        val release = PerformanceTileModel.State()
        assertFalse(M.L_D3D12 in M.lines(M.LIMIT, release).map { it.key })
        // a test build: in the Frame limit band after Render size, Off by default, On / Off
        val off = M.lines(M.LIMIT, PerformanceTileModel.State(d3d12 = false))
        assertEquals(listOf(M.L_LIMIT, M.L_RENDER, M.L_D3D12), off.map { it.key })
        val line = off.last()
        assertEquals(GameApi.LABEL, line.label)
        assertEquals("DirectX 12 (experimental)", line.label)
        assertEquals(listOf("On", "Off"), line.words)
        assertEquals(1, line.chosen)
        assertEquals(0, M.lines(M.LIMIT, PerformanceTileModel.State(d3d12 = true)).first { it.key == M.L_D3D12 }.chosen)
        // the frame limit set aside for Smart Graphics' smart mode (2026-12-03) never touches this switch
        val sg = M.lines(M.LIMIT, PerformanceTileModel.State(d3d12 = true, limitAside = true)).first { it.key == M.L_D3D12 }
        assertTrue(sg.off.isEmpty())
        // no other band carries it
        for (id in listOf(M.FG, M.MEM, M.INDOOR)) assertFalse(M.L_D3D12 in M.lines(id, PerformanceTileModel.State(d3d12 = true)).map { it.key })
    }

    @Test fun aChangeWhileTheGameRunsReusesTheRestartNotice() {
        val waits = PerformanceTileModel.State(d3d12 = true, d3d12Waits = true)
        assertEquals(listOf(M.L_LIMIT, M.L_RENDER, M.L_D3D12, M.L_RESTART), M.lines(M.LIMIT, waits).map { it.key })
        assertEquals(GameUiTiles.Badge.SENT, M.badge(M.LIMIT, waits))
        assertEquals("", M.status(M.LIMIT, waits))
        assertNull(M.badge(M.LIMIT, PerformanceTileModel.State(d3d12 = true)))
        assertFalse(M.L_RESTART in M.lines(M.LIMIT, PerformanceTileModel.State(d3d12 = true)).map { it.key })
    }

    @Test fun resetSettingsTurnsItOff() {
        assertTrue(ResetPlan.PREFS.any { it.file == "settings" && it.key == GameApi.KEY && it.kind == ResetPlan.Kind.SETTINGS })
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

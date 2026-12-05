package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * CHINA (MAINLAND), OPT-IN (the user's pick 2026-12-05): one more region, "cn", last in every list; never guessed; its Config.wtf is
 * the portal ONLY (every other line exactly as for any other region); the other regions' entries, portals and guesses as before.
 */
class GameRegionChinaTest {
    private fun folder(config: String?): File {
        val root = Files.createTempDirectory("region-cn").toFile()
        if (config != null) File(root, "_forever_/WTF").apply { mkdirs() }.resolve("Config.wtf").writeText(config)
        return root
    }
    private fun config(root: File) = File(root, "_forever_/WTF/Config.wtf").readLines()

    @Test fun chinaIsTheLastRegionAndTheOthersAreAsBefore() {
        assertEquals(listOf("us", "eu", "kr", "tw", "cn"), GameRegion.ALL.map { it.code })
        assertEquals(listOf("US", "EU", "Korea", "Taiwan", "China (mainland)"), GameRegion.ALL.map { it.label })
        assertEquals(listOf("US", "EU", "Korea", "Taiwan", "China"), GameRegion.ALL.map { it.short })
        assertEquals(listOf("us", "eu", "kr", "kr", "cn"), GameRegion.ALL.map { it.portal })
        assertEquals("cn", GameRegion.portal("cn")); assertEquals("cn", GameRegion.portal("CN"))
        assertTrue(GameRegion.isChina("cn")); assertTrue(GameRegion.isChina("CN"))
        listOf("us", "eu", "kr", "tw", null, "", "china", "zh").forEach { assertFalse("$it", GameRegion.isChina(it)) }
    }

    @Test fun chinaIsNeverGuessed() {
        listOf("CN", "cn", "HK", "MO", "TW", "SG", "").forEach { assertFalse(it, GameRegion.isChina(GameRegion.guess(it))) }
        assertEquals("us", GameRegion.guess("CN"))
        assertEquals("tw", GameRegion.guess("HK"))
    }

    @Test fun chinasConfigWtfIsThePortalAndNothingElse() {
        val us = folder(null).also { GameConfigWtf.ensure(it, WowProduct.LAUNCH, mapOf("Branch" to "us"), "us") }
        val cn = folder(null).also { GameConfigWtf.ensure(it, WowProduct.LAUNCH, mapOf("Branch" to "us"), "cn") }
        assertTrue(config(cn).contains("SET portal \"cn\""))
        assertEquals(config(us).filterNot { it.startsWith("SET portal") }, config(cn).filterNot { it.startsWith("SET portal") })
        assertEquals("cn", GameRegion.portalOf(cn))
        assertEquals("cn", GameRegion.regionOf(cn))
        // a China folder switched to another region, and back
        GameConfigWtf.ensure(cn, WowProduct.LAUNCH, mapOf("Branch" to "cn"), "eu")
        assertTrue(config(cn).contains("SET portal \"eu\""))
        GameConfigWtf.ensure(cn, WowProduct.LAUNCH, mapOf("Branch" to "eu"), "cn")
        assertTrue(config(cn).contains("SET portal \"cn\""))
        // no choice: a China install's own portal stays (it is no dead portal)
        val own = folder("SET portal \"CN\"\n").also { GameConfigWtf.ensure(it, WowProduct.LAUNCH, mapOf("Branch" to "cn"), null) }
        assertTrue(config(own).contains("SET portal \"CN\""))
    }

    @Test fun theRegionNotesNameChina() {
        assertEquals("Region: China (mainland) (this install is US)", GameRegion.note("cn", "us")!!.line())
        assertEquals("Region: US (this install is China (mainland))", GameRegion.note("us", "cn")!!.line())
        assertNull(GameRegion.note("cn", "cn"))
        // the report's line: a China portal on a US install with a US device differs, as any region would
        val line = GameRegion.reportLine("cn", GameRegion.BY_MENU, 0L, "us", "cn", "US") { "" }
        assertTrue(line, line.contains("DIFFERS: the game signs in at cn"))
    }

    @Test fun theMenusListHasChinaLast() {
        val p = RegionPicker()
        assertEquals(listOf("us", "eu", "kr", "tw", "cn"), p.regions)
        p.open("us")
        repeat(4) { p.move(0, 1) }
        assertEquals(RegionPicker.Result.Ask("cn"), p.a())
        p.move(1, 0)
        assertEquals(RegionPicker.Result.Apply("us", "cn"), p.a())
        assertEquals("China (mainland)", StartMenu.label("cn"))
        assertTrue("ids apart from the region rows", StartMenu.GRAPHICS > StartMenu.ROW0 + GameRegion.ALL.size)
    }

    @Test fun nextPendingTreatsChinaAsAnyRegion() {
        assertEquals(GameRegion.Change("us", "cn", ""), GameRegion.nextPending(null, "us", "cn", GameRegion.BY_MENU))
        assertNull(GameRegion.nextPending(GameRegion.Change("us", "cn", ""), "cn", "us", GameRegion.BY_MENU))
    }
}

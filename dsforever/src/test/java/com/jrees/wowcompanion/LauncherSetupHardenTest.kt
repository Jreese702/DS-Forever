package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/**
 * THE ADD-ON INSTALL HARDENED (issues 598 / 626: the game read a PadMap.lua cut at 180224 bytes, and a .toc read as "Incompatible",
 * though the install had verified every byte it wrote; writeBytes then rename, no fsync). Off-device, a fake storage ([Cutting]):
 *  - a file cut or a .toc emptied after a verified install is repaired at the next Play;
 *  - the stamp is written last, through a temp copy, only after every file verified;
 *  - the diag line's form;
 *  - one repair attempt per Play, never a loop.
 */
class LauncherSetupHardenTest {
    private fun md5(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b).joinToString("") { "%02x".format(it) }
    private val files = mapOf("WowCompanion/WowCompanion.toc" to "## Title: DS Forever\n", "WowCompanion/Core.lua" to "-- core v2\n".repeat(400),
                              "WowCompanionHub/WowCompanionHub.toc" to "## Title: Hub\n", "WowCompanionHub/Hub.lua" to "-- hub v2\n")
    private fun want(fs: Map<String, String> = files) = fs.map { (rel, t) -> md5(t.toByteArray()) to rel }
    private fun read(fs: Map<String, String> = files): (String) -> ByteArray = { rel -> fs.getValue(rel).toByteArray() }
    private val tmp = Files.createTempDirectory("harden").toFile()
    private val addons = File(tmp, "_forever_/Interface/AddOns")
    private val state = File(tmp, "private/${LauncherSetup.STATE}")
    private val stamp get() = File(addons, "WowCompanion/.companion_set")

    /** a storage that records every write and every folder sync, and cuts (half) the files named in [cut] */
    private class Cutting(val cut: Set<String> = emptySet()) : LauncherSetup.Io {
        val writes = ArrayList<String>()
        val synced = ArrayList<File>()
        override fun write(f: File, b: ByteArray): String? {
            writes += f.name
            f.writeBytes(if (cut.any { f.name.startsWith(it) }) b.copyOf(b.size / 2) else b)
            return null
        }
        override fun syncDir(d: File): String? { synced += d; return null }
    }

    private fun installed(io: LauncherSetup.Io = Cutting()): LauncherSetup.Outcome =
        LauncherSetup.install(addons, want(), 392, state, 1_000L, io = io, read = read()).also { assertTrue(it.line, it.ok) }

    @Test fun aFileCutAfterAVerifiedInstallIsRepairedAtTheNextPlay() {
        installed()
        val core = File(addons, "WowCompanion/Core.lua")
        core.writeBytes(core.readBytes().copyOf(1000))                         // issue 598: the game read it cut
        val io = Cutting()
        val o = LauncherSetup.install(addons, want(), 392, state, 2_000L, io = io, read = read())
        assertTrue(o.line, o.ok); assertEquals("repair", o.action)
        assertEquals(files.getValue("WowCompanion/Core.lua"), core.readText())
        assertEquals(listOf("Core.lua${LauncherSetup.NEW}", ".companion_set${LauncherSetup.NEW}"), io.writes)   // only the damaged one
        assertTrue(o.check, o.check.startsWith("add-on check: set 392, app set 392, 1 differ, repaired 1"))
        assertEquals("392", stamp.readText().trim())
    }

    @Test fun anEmptiedTocIsRepairedAtTheNextPlay() {
        installed()
        File(addons, "WowCompanionHub/WowCompanionHub.toc").writeText("")       // issue 626: "Incompatible"
        val o = LauncherSetup.install(addons, want(), 392, state, 2_000L, io = Cutting(), read = read())
        assertTrue(o.line, o.ok); assertEquals("repair", o.action)
        assertEquals("## Title: Hub\n", File(addons, "WowCompanionHub/WowCompanionHub.toc").readText())
        assertTrue(o.check, o.check.contains("1 differ, repaired 1"))
        assertTrue(o.check, o.check.contains("WowCompanion 21 \"## Title: DS Forever\"") && o.check.contains("Hub 14 \"## Title: Hub\""))
        // the line is kept for the report (the diagnostics block's own section)
        assertEquals(o.check, JSONObject(state.readText()).optString("check"))
    }

    @Test fun aDamagedStampIsRepairedTooNeverTakenForAnOwnersPush() {
        installed()
        stamp.writeText("")
        File(addons, "WowCompanion/Core.lua").writeText("")
        val o = LauncherSetup.install(addons, want(), 392, state, 2_000L, io = Cutting(), read = read())
        assertTrue(o.line, o.ok); assertEquals("repair", o.action)
        assertEquals("392", stamp.readText().trim())
        assertEquals(files.getValue("WowCompanion/Core.lua"), File(addons, "WowCompanion/Core.lua").readText())
    }

    @Test fun theStampIsWrittenLastThroughATempCopyAfterEveryFileVerified() {
        val io = Cutting()
        installed(io)
        assertEquals(".companion_set${LauncherSetup.NEW}", io.writes.last())
        assertEquals(files.size + 1, io.writes.size)
        assertFalse(File(stamp.path + LauncherSetup.NEW).exists())
        assertTrue(io.synced.map { it.name }.containsAll(listOf("WowCompanion", "WowCompanionHub")))   // the folders synced after the renames
        // a file that does not verify: no stamp at all (fresh), the old stamp kept (update)
        File(tmp, "_forever_").deleteRecursively(); state.delete()
        val bad = Cutting(cut = setOf("Hub.lua"))
        val o = LauncherSetup.install(addons, want(), 392, state, 1_000L, io = bad, read = read())
        assertFalse(o.ok); assertFalse(stamp.exists()); assertFalse(bad.writes.any { it.startsWith(".companion_set") })
        val v1 = files.mapValues { it.value.replace("v2", "v1") }
        assertTrue(LauncherSetup.install(addons, want(v1), 391, state, 2_000L, io = Cutting(), read = read(v1)).ok)
        val up = LauncherSetup.install(addons, want(), 392, state, 3_000L, io = Cutting(cut = setOf("Core.lua")), read = read())
        assertFalse(up.ok); assertEquals("391", stamp.readText().trim())
    }

    @Test fun oneRepairPerPlayNeverALoop() {
        installed()
        File(addons, "WowCompanion/Core.lua").writeText("-- cut")
        for (play in 1..2) {
            val io = Cutting(cut = setOf("Core.lua"))                          // the storage keeps cutting it
            val o = LauncherSetup.install(addons, want(), 392, state, 1_000L + play * 60_000L, io = io, read = read())
            assertFalse(o.line, o.ok); assertEquals("repair", o.action)
            assertEquals("one attempt in play $play", 1, io.writes.count { it.startsWith("Core.lua") })
            assertTrue(o.check, o.check.startsWith("add-on check: set 392, app set 392, 1 differ, repaired 0; repair FAILED"))
            assertNotNull(LauncherSetup.problemOf(JSONObject(state.readText())))
        }
        assertEquals("392", stamp.readText().trim())                          // the set's stamp never touched by a failed repair
    }

    @Test fun anOwnersPushAheadIsStillLeftAlone() {
        installed()
        File(addons, "WowCompanion/Core.lua").writeText("-- pushed ahead")
        stamp.writeText("393\n")                                               // pushed with its own (newer) set
        val o = LauncherSetup.install(addons, want(), 392, state, 2_000L, io = Cutting(), read = read())
        assertTrue(o.ok); assertEquals("none", o.action); assertEquals("-- pushed ahead", File(addons, "WowCompanion/Core.lua").readText())
        assertTrue(o.check, o.check.startsWith("add-on check: set 393, app set 392, 1 differ, repaired 0"))
    }

    @Test fun theDiagLineIsShortAndNamesEveryToc() {
        val tocs = listOf(LauncherSetup.Toc("WowCompanion", 416, "## Interface: 16001"), LauncherSetup.Toc("WowCompanionHub", 0, ""),
            LauncherSetup.Toc("WowCompanionSpells", 401, "## Interface: 16001"), LauncherSetup.Toc("WowCompanionBags", -1, null),
            LauncherSetup.Toc("WowCompanionMap", 12, "﻿## Interface: 11505\r"))
        assertEquals("add-on check: set 437, app set 437, 2 differ, repaired 2; tocs \"## Interface: 16001\": WowCompanion 416, Hub 0 empty, " +
            "Spells 401, Bags missing, Map 12 \"<BOM>## Interface: 11505\"", LauncherSetup.checkLine(437, 437, 2, 2, tocs))
        assertEquals("add-on check: set none, app set 437, 0 differ, repaired 0; repair FAILED (no room); tocs: WowCompanion 9 \"## Title\"",
            LauncherSetup.checkLine(null, 437, 0, 0, listOf(LauncherSetup.Toc("WowCompanion", 9, "## Title")), "repair FAILED (no room)"))
        // a first line is capped: the line stays short
        val long = LauncherSetup.checkLine(1, 1, 0, 0, listOf(LauncherSetup.Toc("WowCompanion", 999, "x".repeat(500))))
        assertTrue(long, long.length < 140)
    }
}

package com.jrees.wowcompanion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * CONFIG.WTF WRITTEN WHOLE OR NOT AT ALL (Tarnn's fork 5d36a1f8): every writer of Config.wtf goes through WowSwitch.replace (a temp
 * file beside it, synced, renamed over it). Only the write method changed: the same bytes as before, line endings kept, no temp left.
 */
class ConfigWtfAtomicTest {
    @get:Rule val tmp = TemporaryFolder()

    /** the bytes the old writer (File.writeText) made for the same lines */
    private fun oldBytes(raw: String): ByteArray {
        val nl = if (raw.contains("\r\n")) "\r\n" else "\n"
        return raw.split(nl).filter { it.isNotEmpty() }.joinToString(nl).toByteArray(Charsets.UTF_8)
    }

    @Test fun launcherSetupsWriteIsTheSameBytesWithNoTempLeft() {
        for (raw in listOf("SET developerLog \"1\"\r\nSET gxApi \"D3D11\"\r\nSET accountName \"Iñigo\"\r\n", "SET gxApi \"D3D11\"\n")) {
            val dir = tmp.newFolder()
            val f = File(dir, "Config.wtf").apply { writeBytes(raw.toByteArray(Charsets.UTF_8)) }
            val line = LauncherSetup.config(f)
            assertTrue(line, line.startsWith("Config.wtf: "))
            val now = f.readBytes()
            val nl = if (raw.contains("\r\n")) "\r\n" else "\n"
            // what was there, unchanged, then only lines added after it
            assertArrayEquals(oldBytes(raw), now.copyOf(oldBytes(raw).size))
            assertTrue("the file's own line ending", String(now, Charsets.UTF_8).endsWith(nl))
            if (nl == "\r\n") assertFalse(String(now, Charsets.UTF_8).replace("\r\n", "").contains("\n"))
            assertEquals("no temp file left", listOf("Config.wtf"), dir.list()!!.sorted())
        }
    }

    @Test fun nothingToSetWritesNothing() {
        val f = File(tmp.newFolder(), "Config.wtf").apply { writeText("SET a \"1\"\n") }
        f.setLastModified(1_000_000L)
        // a second run over its own result adds nothing, so the file is not rewritten
        LauncherSetup.config(f)
        val once = f.readBytes()
        f.setLastModified(1_000_000L)
        assertEquals("Config.wtf: 0 set", LauncherSetup.config(f))
        assertArrayEquals(once, f.readBytes())
        assertEquals(1_000_000L, f.lastModified())
    }

    @Test fun everyWriterOfConfigWtfIsAtomic() {
        // the companion's sources: Config.wtf is written only through WowSwitch.replace (never writeText / writeBytes / a stream)
        val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
            .map { File(it) }.first { it.isDirectory }
        val direct = Regex("""(configWtf|Config\.wtf"\)|\bf)\.(writeText|writeBytes|appendText|outputStream)\(""")
        val bad = listOf("GameConfigWtf.kt", "LauncherSetup.kt").filter { direct.containsMatchIn(File(src, it).readText()) }
        assertEquals(emptyList<String>(), bad)
    }
}

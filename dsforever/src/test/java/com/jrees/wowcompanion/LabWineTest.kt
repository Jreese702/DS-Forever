package com.jrees.wowcompanion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

/**
 * The new Proton (LabWine), off-device: Off = the main container exactly as before; On = its own container; the gate (a release build and
 * an APK without the file never run it) and the way back after starts that never reached the world; the unpack stamp; the pin agreeing with
 * tools/components-lab-wine.sha256; the mouse fix (one instruction, once, another build's file untouched).
 */
class LabWineTest {
    @get:Rule val folder = TemporaryFolder()
    private val W = LabWine

    private fun main(lab: Boolean) =
        W.pick(lab, "wow_forever", "WoW Forever", "proton-11.0-90624-arm64ec-1", "proton-11.0-90624-arm64ec", "proton-11.0-90624-arm64ec.wcp")

    @Test fun offIsTheMainContainerExactlyAsBefore() {
        val p = main(false)
        assertEquals("wow_forever", p.containerId); assertEquals("WoW Forever", p.containerName)
        assertEquals("proton-11.0-90624-arm64ec-1", p.wineVersion); assertEquals("proton-11.0-90624-arm64ec", p.folder); assertFalse(p.lab)
    }

    @Test fun onIsItsOwnContainer() {
        val p = main(true)
        assertEquals("wow_forever_labw", p.containerId); assertTrue("never the player's prefix", p.containerId != "wow_forever")
        assertEquals("proton-11.0-3-arm64ec-1", p.wineVersion); assertEquals("proton-11.0-3-arm64ec", p.folder); assertTrue(p.lab)
        assertTrue(W.isGameContainer("wow_forever", "wow_forever")); assertTrue(W.isGameContainer("wow_forever_labw", "wow_forever"))
        assertFalse(W.isGameContainer("CUSTOM_GAME_1", "wow_forever")); assertFalse(W.isGameContainer(null, "wow_forever"))
    }

    @Test fun wineVersionParsesAsWinlatorsProtonIdentifier() {
        val re = Regex("^(wine|proton|Proton)\\-([0-9\\.]+)(?:\\-([0-9\\.]+))?\\-(x86|x86_64|arm64ec)(?:\\-([0-9]+))?$")
        val m = re.find(W.WINE_VERSION)!!
        assertEquals(listOf("11.0", "3", "arm64ec", "1"), m.groupValues.drop(2))
        assertTrue(re.matches(W.WINE_VERSION.dropLast(2)))
        assertEquals("the folder carries the launcher's \"proton-\" (LabFoldersTest runs its lookup)", W.WINE_VERSION, W.FOLDER + "-1")
    }

    @Test fun theGateAndTheWayBack() {
        assertTrue(W.inApk(arrayOf("proton-11.0-90624-arm64ec.wcp", W.ASSET))); assertFalse(W.inApk(arrayOf("proton-11.0-90624-arm64ec.wcp")))
        assertFalse(W.inApk(null))
        assertTrue(W.runs(offered = true, on = true, tries = 0)); assertTrue(W.runs(true, true, W.MAX_TRIES - 1))
        assertFalse("three starts that never reached the world", W.runs(true, true, W.MAX_TRIES))
        assertFalse("a release build", W.runs(false, true, 0)); assertFalse("off", W.runs(true, false, 0))
        assertTrue(W.showRestart(true, false, launched = false, chosen = true)); assertFalse(W.showRestart(true, false, true, true))
        assertFalse("nothing started", W.showRestart(true, false, null, true)); assertFalse("no game", W.showRestart(false, false, false, true))
    }

    @Test fun anUnpackCountsOnlyWithItsStamp() {
        assertTrue(W.installed(true, true, W.STAMP + "\n"))
        assertFalse("a stopped unpack", W.installed(true, true, null)); assertFalse("another file's", W.installed(true, true, "${W.ASSET} 0000"))
        assertFalse(W.installed(false, true, W.STAMP)); assertFalse(W.installed(true, false, W.STAMP))
    }

    @Test fun thePinAgreesWithTheToolsFile() {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "tools/components-lab-wine.sha256").isFile) dir = dir.parentFile
        val pins = File(dir!!, "tools/components-lab-wine.sha256").readLines().filter { it.isNotBlank() }.map { it.trim() }
        assertEquals(listOf("${W.SHA256} *${W.ASSET}", "${LabDxvk.SHA256} *${LabDxvk.ASSET}"), pins)
        assertEquals("dxvk-${LabDxvk.VERSION}.wcp", LabDxvk.ASSET)
        assertEquals("ours", LabDxvk.version(false, "ours")); assertEquals(LabDxvk.VERSION, LabDxvk.version(true, "ours"))
    }

    private fun driver(size: Long, call: Int) = File(folder.root, W.X11).apply {
        parentFile!!.mkdirs()
        RandomAccessFile(this, "rw").use { it.setLength(size); it.seek(W.X11_AT); it.writeInt(call) }
    }

    @Test fun theMouseFixChangesOneInstructionOnce() {
        val f = driver(W.X11_SIZE, W.SHOW_CURSOR); val before = f.readBytes()
        assertTrue(W.fixMouse(folder.root))
        val after = f.readBytes(); val at = W.X11_AT.toInt()
        assertEquals((at until at + 4).toList(), before.indices.filter { before[it] != after[it] })
        // bl from 0x40558 (0x4000 above its place in the file) to XNoOp's stub at 0x66c80, little endian
        val word = (0..3).fold(0) { w, i -> w or ((after[at + i].toInt() and 0xff) shl (8 * i)) }
        assertEquals(0x94000000.toInt() or ((0x66c80 - 0x40558) shr 2), word)
        assertTrue(W.fixMouse(folder.root)); assertArrayEquals(after, f.readBytes())
    }

    @Test fun anotherDriverStaysAsItIs() {
        for ((size, call) in listOf(W.X11_SIZE + 4 to W.SHOW_CURSOR, W.X11_SIZE to 0x1234)) {
            val f = driver(size, call); val before = f.readBytes()
            assertFalse(W.fixMouse(folder.root)); assertArrayEquals(before, f.readBytes())
        }
        assertFalse("no file", W.fixMouse(File(folder.root, "none")))
    }
}

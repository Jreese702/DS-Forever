package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * DD-TURNIP 1.1.0 AS AN OPT-IN DRIVER (the owner, 2026-12-02: "yes download dd-turnip and add it as an option"; the Retroid Pocket Duo's
 * Adreno 722 closes ~10 s into Stormwind on the phone's own driver, and DroidDeck runs it there on DD-Turnip with TU_DEBUG=sysmem),
 * off-device: listed on Adreno 7xx GPUs only and only when its zip is in the APK, never the default, sysmem on the generic Adreno 7xx
 * profile only, never used on another GPU, its start line and report line name it, and its zip, pin, notices and licence texts agree.
 */
class DdTurnipDriverTest {
    private val root = listOf(File(".."), File(".")).first { File(it, "tools/build_release.py").isFile }
    private fun read(path: String) = File(root, path).readText().replace("\r\n", "\n")
    private val DD = GraphicsDriver.Choice.DD_TURNIP
    private val TEST = GraphicsDriver.Choice.TEST_MESA
    private val REC = GraphicsDriver.Choice.RECOMMENDED
    private val ASSETS = setOf("turnip-wow-scheduler-test.zip", "turnip-test-mesa-26.3.1.zip", "dd-turnip-1.1.0.zip")

    @After fun forget() { GraphicsDriver.forgetForTest(); GraphicsDriver.profileA7xx = false }

    @Test fun itIsListedOnAdreno7xxOnlyAndNeverTheDefault() {
        assertEquals(REC, GraphicsDriver.DEFAULT)
        assertEquals(REC, GraphicsDriver.sanitize(null))
        assertEquals(DD, GraphicsDriver.sanitize("dd-turnip-1.1.0"))
        // an Adreno 7xx (the Duo's 722, the 740 Thors): Recommended, the Mesa test, DD-Turnip
        assertEquals(listOf(REC, TEST, DD), GraphicsDriver.offered(ASSETS, a7xx = true))
        // any other GPU (the Thor Lite's 650, a Mali, an unread renderer): not listed
        assertEquals(listOf(REC, TEST), GraphicsDriver.offered(ASSETS, a7xx = false))
        assertEquals("nothing but DD-Turnip off a 7xx: no row", false,
            GraphicsDriver.rowShown(true, setOf("dd-turnip-1.1.0.zip"), a7xx = false))
        assertTrue(GraphicsDriver.rowShown(true, setOf("dd-turnip-1.1.0.zip"), a7xx = true))
        // not in this APK: not listed
        assertEquals(listOf(REC, TEST), GraphicsDriver.offered(ASSETS - "dd-turnip-1.1.0.zip", a7xx = true))
        // the default for the live flag is "not a 7xx" (the standalone app, before the launcher said)
        assertFalse(GraphicsDriver.profileA7xx)
        assertEquals(listOf(REC, TEST), GraphicsDriver.offered(ASSETS))
        // its segment is lit when chosen
        assertEquals(2, GraphicsDriver.segment(DD, listOf(REC, TEST, DD)))
        assertEquals("not listed: Recommended lit", 0, GraphicsDriver.segment(DD, listOf(REC, TEST)))
        assertEquals("DD-Turnip 1.1.0", GraphicsDriver.words(DD))
    }

    @Test fun theLaunchUsesItOnlyOnAnAdreno7xx() {
        val sys = "System"
        assertEquals(GraphicsDriver.Pick("DD-Turnip-1.1.0-DSF-ICD", ""), GraphicsDriver.pick(DD, sys, takesTests = true, installed = true, a7xx = true))
        val off = GraphicsDriver.pick(DD, "Turnip-WoW-scheduler-test", takesTests = true, installed = false, a7xx = false)
        assertEquals("Turnip-WoW-scheduler-test", off.driver)
        assertTrue(off.note.contains("Adreno 7xx GPUs only"))
        assertEquals("Turnip-V32-RP6sched", GraphicsDriver.pick(DD, "Turnip-V32-RP6sched", false, false, false).driver)
        assertEquals(sys, GraphicsDriver.pick(DD, sys, true, installed = false, a7xx = true).driver)
        // the Mesa test driver is not gated on the GPU (the Thor Lite keeps it)
        assertEquals("Turnip-Test-Mesa-26.3.1", GraphicsDriver.pick(TEST, "Turnip-WoW-scheduler-test", true, true, a7xx = false).driver)
    }

    @Test fun sysmemOnTheGenericAdreno7xxProfileOnly() {
        // the Duo (the generic profile: TU_DEBUG noconform): DroidDeck's sysmem added
        assertEquals("noconform,sysmem", GraphicsDriver.tuDebug(DD, "noconform", generic = true))
        assertEquals("sysmem", GraphicsDriver.tuDebug(DD, "", generic = true))
        assertEquals("not twice", "noconform,sysmem", GraphicsDriver.tuDebug(DD, "noconform,sysmem", generic = true))
        // the 740 Thors: the profile's own, unchanged
        assertEquals("noconform", GraphicsDriver.tuDebug(DD, "noconform", generic = false))
        // the other choices never change it
        assertEquals("noconform", GraphicsDriver.tuDebug(TEST, "noconform", generic = true))
        assertEquals("noconform", GraphicsDriver.tuDebug(REC, "noconform", generic = true))
    }

    @Test fun theStartLineAndTheReportNameItAndItsTuDebug() {
        val at = { _: Long -> "2026-12-02 18:00:00" }
        val l = GraphicsDriver.markLaunched(DD, "DD-Turnip-1.1.0-DSF-ICD", "", 1L, tuDebug = "noconform,sysmem")
        assertEquals("Graphics driver: chosen DD-Turnip 1.1.0 (DroidDeck); requested DD-Turnip-1.1.0-DSF-ICD; TU_DEBUG noconform,sysmem",
            GraphicsDriver.requestLine(l))
        assertEquals("Graphics driver: DD-Turnip 1.1.0 (DroidDeck) chosen; 2026-12-02 18:00:00 requested DD-Turnip-1.1.0-DSF-ICD " +
            "(DD-Turnip 1.1.0 (DroidDeck); TU_DEBUG noconform,sysmem); loaded (still looking)", GraphicsDriver.reportLine(DD, l, null, null, at))
        // loaded: its folder in the game's maps, with its meta's version
        val app = "/data/user/0/app.dsforever.companion/files"
        assertEquals("DD-Turnip-1.1.0-DSF-ICD", GraphicsDriver.driverInMaps(sequenceOf(
            "1-2 r-xp 0 0:0 1 /vendor/lib64/hw/vulkan.adreno.so",
            "3-4 r-xp 0 0:0 2 $app/contents/adrenotools/DD-Turnip-1.1.0-DSF-ICD/libvulkan_freedreno.so")))
        val ok = GraphicsDriver.Loaded("DD-Turnip-1.1.0-DSF-ICD", "DD-Turnip-v1.1.0-dsf-icd", "WowClassic.exe", 12_000L, 3)
        assertEquals("Graphics driver loaded: DD-Turnip-1.1.0-DSF-ICD DD-Turnip-v1.1.0-dsf-icd (in WowClassic.exe, 12 s after Play)", GraphicsDriver.loadedLine(l, ok))
        // the Wrapper fell back to the phone's driver: said plainly
        val fell = GraphicsDriver.Loaded(GraphicsDriver.SYSTEM, null, "WowClassic.exe", 9_000L, 2)
        assertTrue(GraphicsDriver.loadedLine(l, fell).endsWith("; NOT the requested DD-Turnip-1.1.0-DSF-ICD"))
        // a start without TU_DEBUG said keeps the old words
        assertEquals("Graphics driver: chosen Recommended; requested System", GraphicsDriver.requestLine(GraphicsDriver.Launch(REC, "System", "", 1L)))
    }

    @Test fun itsMetaZipPinNoticesAndLicencesAgree() {
        val meta = read("licenses/dd-turnip-1.1.0/meta.json")
        assertTrue("its meta's name is its folder", "\"name\": \"${DD.folder}\"" in meta)
        assertEquals(DD.version, GraphicsDriver.metaVersion(meta))
        assertTrue("\"libraryName\": \"libvulkan_freedreno.so\"" in meta)
        assertTrue("\"minApi\": 29" in meta)
        val pins = read("tools/components-test-drivers.sha256").trim().lines()
        assertTrue("1277587035ce5a2a79d7a8023d9844df832bed129d3715fc4267b29bfcd015e1  ${DD.asset}" in pins)
        assertTrue("\"${DD.asset}\"" in read("tools/build_release.py").lines().first { it.startsWith("TEST_DRIVERS = ") })
        for (f in listOf("RELEASE_NOTICES.md", "app/src/main/assets/notices/RELEASE_NOTICES.md.txt", "THIRD_PARTY_NOTICES",
                "app/src/main/assets/notices/THIRD_PARTY_NOTICES.txt", "SOURCE_PROVENANCE.md")) {
            val t = read(f)
            assertTrue(f, DD.asset!! in t)
            assertTrue(f, "3738919052d479f603dabd79263ae06ae0a8a8af28f20976c44293d2751e7590".take(8) in t)
        }
        // GPL-3.0 and Mesa's texts, DroidDeck's NOTICE, our source record: in the repo and in the app's notices
        for (n in listOf("LICENSE-GPL-3.0.txt", "LICENSE-MIT", "LICENSE-Apache-2.0", "LICENSE-BSL-1.0", "LICENSE-SGI-B-2.0",
                "LICENSE-GPL-2.0-only", "LICENSE-GPL-1.0-or-later", "LICENSE-Linux-Syscall-Note", "mesa-docs-license.rst", "NOTICE",
                "SOURCE.txt", "0001-android-export-vk_icd-entrypoints.diff")) {
            assertTrue(n, File(root, "licenses/dd-turnip-1.1.0/$n").isFile)
            assertEquals(n, read("licenses/dd-turnip-1.1.0/$n"), read("app/src/main/assets/notices/licenses/dd-turnip-1.1.0/$n"))
        }
        assertTrue("the source offer names DroidDeck's source tarball",
            "DD-Turnip-v1.1.0-source.tar.xz" in read("licenses/dd-turnip-1.1.0/SOURCE.txt"))
        // our rebuild: the one local change is the Mesa 26.3.1 test driver's vk_icd export diff, byte for byte
        assertEquals(read("tools/turnip-test/0001-android-export-vk_icd-entrypoints.diff"),
            read("licenses/dd-turnip-1.1.0/0001-android-export-vk_icd-entrypoints.diff"))
        assertTrue("37389190" in read("tools/dd-turnip/build_dd_turnip.sh") && "mkpatch.py" in read("tools/dd-turnip/build_dd_turnip.sh"))
        // the zip itself (git-ignored; present in a build tree): its pin is checked by checkTestDrivers and build_release.py
        val zip = File(root, "app/src/main/assets/bundled_components/${DD.asset}")
        if (zip.isFile) {
            val sha = java.security.MessageDigest.getInstance("SHA-256").digest(zip.readBytes()).joinToString("") { "%02x".format(it) }
            assertEquals("1277587035ce5a2a79d7a8023d9844df832bed129d3715fc4267b29bfcd015e1", sha)
            // the library in it names the three vk_icd* loader entrypoints the Wrapper loads through (its dynamic symbol names)
            val so = java.util.zip.ZipFile(zip).use { z -> z.getInputStream(z.getEntry("libvulkan_freedreno.so")).readBytes() }
            val text = String(so, Charsets.ISO_8859_1)
            for (sym in listOf("vk_icdGetInstanceProcAddr", "vk_icdGetPhysicalDeviceProcAddr", "vk_icdNegotiateLoaderICDInterfaceVersion"))
                assertTrue(sym, "\u0000$sym\u0000" in text)
        }
    }
}

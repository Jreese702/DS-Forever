package app.gamenative.ui.screen.wow

import app.gamenative.ui.screen.wow.GpuProfilePick.Kind
import com.winlator.core.DefaultVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUES 646 / 639 (the owner's ruling 2026-12-01: "Generic Adreno 7xx profile: use the phone's own driver on non-Thor Adreno 7xx; the
 * player tests it"): a Retroid Pocket Duo's Adreno 722 takes the phone's own driver; every Thor, the Ayaneo Pocket DS (Adreno 740) and an
 * unknown GPU keep today's profile, and the profiles' own values are pinned as they were.
 */
class GpuProfilePickTest {
    private val launcher by lazy { File("src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt").readText().replace("\r\n", "\n") }

    @Test fun theThorIsUnchanged() {
        // the Thor (Adreno 740), with or without its maker read
        assertEquals(Kind.ADRENO_740, GpuProfilePick.kind(false, false, "Adreno (TM) 740", "AYN"))
        assertEquals(Kind.ADRENO_740, GpuProfilePick.kind(false, false, "Adreno (TM) 740", ""))
        // the Thor Lite (Adreno 650) and the Adreno 8xx Thors: their flags win before the renderer is looked at
        assertEquals(Kind.THOR_LITE, GpuProfilePick.kind(false, true, "Adreno (TM) 650", "AYN"))
        assertEquals(Kind.ADRENO_8XX, GpuProfilePick.kind(true, false, "Adreno (TM) 830", "AYN"))
        assertEquals(Kind.ADRENO_8XX, GpuProfilePick.kind(true, true, null, null))
        // an AYN device never takes the generic profile, whatever its renderer reads
        assertEquals(Kind.ADRENO_740, GpuProfilePick.kind(false, false, "Adreno (TM) 722", "AYN"))
        assertEquals(Kind.ADRENO_740, GpuProfilePick.kind(false, false, "Adreno (TM) 722", " ayn "))
    }

    @Test fun theRetroidPocketDuosAdreno722TakesThePhonesOwnDriver() {
        // the renderer string from issue 646's report
        assertEquals(Kind.ADRENO_7XX_SYSTEM, GpuProfilePick.kind(false, false, "Adreno (TM) 722", "Moorechip"))
        assertEquals(722, GpuProfilePick.adrenoModel("Adreno (TM) 722"))
        assertEquals("Generic Adreno 7xx (Adreno 722): the phone's own Vulkan driver (untested on this GPU)",
            GpuProfilePick.genericEdition("Adreno (TM) 722"))
        // the other non-740 Adreno 7xx parts too
        for (m in listOf(710, 720, 725, 730, 732, 735, 750)) {
            assertEquals("Adreno $m", Kind.ADRENO_7XX_SYSTEM, GpuProfilePick.kind(false, false, "Adreno (TM) $m", "Retroid"))
        }
        assertTrue(GpuProfilePick.isGeneric7xx("adreno 722", null))
    }

    @Test fun theAyaneoPocketDsIsUnchanged() {
        // issue 642: the Pocket DS has the Thor's Adreno 740 and works on the Thor's profile
        assertEquals(Kind.ADRENO_740, GpuProfilePick.kind(false, false, "Adreno (TM) 740", "AYANEO"))
        assertFalse(GpuProfilePick.isGeneric7xx("Adreno (TM) 740", "AYANEO"))
    }

    @Test fun anUnknownGpuKeepsTodaysDefault() {
        for (r in listOf(null, "", "Mali-G715", "PowerVR", "Adreno (TM) 8 Elite", "Adreno (TM) A12", "Adreno (TM) 6", "Adreno 7")) {
            assertEquals("renderer $r", Kind.ADRENO_740, GpuProfilePick.kind(false, false, r, "Someone"))
        }
        assertNull(GpuProfilePick.adrenoModel("Mali-G715 MC7"))
        assertNull(GpuProfilePick.adrenoModel("Adreno (TM) 7220"))     // four digits: not a model we know
        // an Adreno 6xx that the Lite read missed still is not a 7xx
        assertEquals(Kind.ADRENO_740, GpuProfilePick.kind(false, false, "Adreno (TM) 660", "Someone"))
    }

    @Test fun theProfilesValuesAreAsBeforeAndTheGenericOneAsksTheWrapperForTheSystemDriver() {
        // the three existing profiles, verbatim
        assertTrue("GpuProfile(ADRENO_8XX_DRIVER, \"noconform,sysmem\", \"1280x720\", \"Adreno 8xx\", \"Snapdragon 8 Elite / Adreno 8xx\")" in launcher)
        assertTrue("GpuProfile(DEFAULT_DRIVER, \"noconform\", \"1280x720\", \"Adreno 650\", \"Thor Lite: Snapdragon 865 / Adreno 650 (untested)\")" in launcher)
        assertTrue("GpuProfile(DEFAULT_DRIVER, \"noconform\", \"1920x1080\", \"Adreno 740\", \"Snapdragon 8 Series / Adreno 740\")" in launcher)
        assertTrue("private const val DEFAULT_DRIVER = \"Turnip-WoW-scheduler-test\"" in launcher)
        // the generic one: the Wrapper's own word for the system driver (XServerScreen skips adrenotools for it)
        assertTrue("GpuProfile(SYSTEM_DRIVER, \"noconform\", \"1280x720\", \"Adreno 7xx\", GpuProfilePick.genericEdition(renderer))" in launcher)
        assertTrue("private const val SYSTEM_DRIVER = \"System\"" in launcher)
        assertEquals("System", DefaultVersion.WRAPPER)
        assertEquals(com.jrees.wowcompanion.GraphicsDriver.SYSTEM_REQUEST, DefaultVersion.WRAPPER)
        // the container config still names the profile's driver; a Turnip profile's BCn choice is the one before
        assertTrue("put(\"graphicsDriverConfig\", \"version=\${gpu.driver},adrenotoolsTurnip=1,resourceType=buffer,bcnEmulation=\${gfx.bcn},quality=\${gfx.quality}\")" in launcher)
        // fix/duo-city-memory: the phone's own driver is read (VulkanBcProbe); a Turnip profile's BCn choice is the one before
        assertTrue("G.bcnEmulation(!system && runCatching { GPUInformation.isAdrenoGPU(context) }.getOrDefault(false), system, vk)" in launcher)
        assertTrue("val vk = if (system) VulkanBcProbe.answer() else null" in launcher)
        // the report's GPU line names the profile (its edition) and the driver it recommends
        assertTrue("\"\${gpu.edition}: recommended driver \${gpu.driver}" in launcher)
    }

    // the owner, 2026-12-01 (the Retroid Pocket Duo runs "not great"): the generic profile's performance flags come from the profile pick
    // alone; every other profile (every Thor: "Adreno 740", "Adreno 650", "Adreno 8xx") sets them all false, so its launch is as before
    @Test fun theGenericProfilesPerformanceFlagsAreItsOwnAndTheThorsAreOff() {
        assertTrue("private const val GENERIC_LABEL = \"Adreno 7xx\"" in launcher)
        assertTrue("val generic: Boolean get() = label == GENERIC_LABEL" in launcher)
        // only the generic profile carries that label
        assertEquals(1, Regex("""GpuProfile\([^)]*"Adreno 7xx"""").findAll(launcher).count())
        val detect = launcher.substringAfter("GpuProfile.detect(context).also { p ->").substringBefore("\n        }\n")
        for (flag in listOf("GraphicsDriver.profileGeneric = p.generic", "RenderSize.lowStep = p.generic",
                "FrameGen.genericProfile = p.generic", "PerfDiag.enabled = p.generic")) assertTrue(flag, flag in detect)
        // the test driver row: the Thors' rule as before, plus the generic profile
        assertTrue("GraphicsDriver.profileTakesTests = p.driver == DEFAULT_DRIVER || p.generic" in detect)
        val with = launcher.substringAfter("private fun withDriverChoice(").substringBefore("\n}\n")
        assertTrue("val takes = profile.driver == DEFAULT_DRIVER || profile.generic" in with)
        // the start lines only on the generic profile; the container config is untouched by them
        val prep = launcher.substringAfter("private fun prepareLaunch(").substringBefore("\n}\n")
        assertTrue("if (gpu.generic) perfStart(gpu, gfx)" in prep)
        assertTrue(prep.indexOf("containerConfig(wineRoot, gpu,") < prep.indexOf("perfStart(gpu, gfx)"))
        assertFalse("perfStart" in launcher.substringAfter("private fun containerConfig(").substringBefore("\n}\n"))
    }

    // 2026-12-02 (DD-Turnip, the owner: "add it as an option"): offered on Adreno 7xx GPUs only, by the renderer's model; the launcher
    // never unpacks or uses it on another GPU, and only its own choice on the generic profile changes TU_DEBUG
    @Test fun ddTurnipIsForAdreno7xxOnly() {
        for (r in listOf("Adreno (TM) 722", "Adreno (TM) 740", "adreno 710", "Adreno (TM) 750")) assertTrue(r, GpuProfilePick.isAdreno7xx(r))
        for (r in listOf(null, "", "Adreno (TM) 650", "Adreno (TM) 830", "Mali-G715", "Adreno (TM) 7220", "Adreno 7"))
            assertFalse("$r", GpuProfilePick.isAdreno7xx(r))
        assertTrue("return p.copy(adreno7xx = GpuProfilePick.isAdreno7xx(renderer))" in launcher)
        val detect = launcher.substringAfter("GpuProfile.detect(context).also { p ->").substringBefore("\n        }\n")
        assertTrue("GraphicsDriver.profileA7xx = p.adreno7xx" in detect)
        val with = launcher.substringAfter("private fun withDriverChoice(").substringBefore("\n}\n")
        assertTrue("val fits = !choice.a7xxOnly || profile.adreno7xx" in with)
        assertTrue("choice.folder != null && takes && fits && choice.asset in G.assets && installTestDriver(" in with)
        assertTrue("G.pick(choice, profile.driver, takes, installed, profile.adreno7xx)" in with)
        assertTrue("if (pick.driver == choice.folder) G.tuDebug(choice, profile.tuDebug, profile.generic) else profile.tuDebug" in with)
        assertTrue("G.markLaunched(choice, pick.driver, pick.note, tuDebug = tu, byDefault = byDefault)" in with)
        // Recommended (or a fallback with the profile's own TU_DEBUG) keeps the profile object itself
        assertTrue("(if (pick.driver == profile.driver && tu == profile.tuDebug) profile else profile.copy(driver = pick.driver, tuDebug = tu))" in with)
        // the container's TU_DEBUG is the picked profile's
        assertTrue("TU_DEBUG=\${gpu.tuDebug}" in launcher.substringAfter("private fun containerConfig(").substringBefore("\n}\n"))
    }

    @Test fun theGlesHintNamesTheBcFamilies() {
        assertEquals("hint from GLES: s3tc (BC1-3) no, rgtc (BC4/5) no, bptc (BC6H/7) no (Vulkan's own feature is not read)",
            GlesBcProbe.words("GL_OES_EGL_image GL_KHR_texture_compression_astc_ldr GL_OES_compressed_ETC1_RGB8_texture"))
        assertEquals("hint from GLES: s3tc (BC1-3) yes, rgtc (BC4/5) yes, bptc (BC6H/7) yes (Vulkan's own feature is not read)",
            GlesBcProbe.words(" GL_EXT_texture_compression_s3tc GL_EXT_texture_compression_rgtc GL_EXT_texture_compression_bptc "))
        assertTrue(GlesBcProbe.words("GL_EXT_texture_compression_dxt1").contains("s3tc (BC1-3) yes"))
        assertTrue("no substring match", GlesBcProbe.words("GL_EXT_texture_compression_s3tc_srgb").contains("s3tc (BC1-3) no"))
    }
}

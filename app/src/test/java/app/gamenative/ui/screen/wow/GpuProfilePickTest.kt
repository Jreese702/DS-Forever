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
        assertTrue("put(\"graphicsDriverConfig\", \"version=\${gpu.driver},adrenotoolsTurnip=1,resourceType=buffer,bcnEmulation=\${gfx.bcn},quality=high\")" in launcher)
        assertTrue("G.bcnEmulation(gpu.driver != SYSTEM_DRIVER && runCatching { GPUInformation.isAdrenoGPU(context) }.getOrDefault(false))" in launcher)
        // the report's GPU line names the profile (its edition) and the driver it recommends
        assertTrue("\"\${gpu.edition}: recommended driver \${gpu.driver}" in launcher)
    }
}

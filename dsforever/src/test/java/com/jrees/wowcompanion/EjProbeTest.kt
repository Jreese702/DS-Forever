package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** feat/dungeon-atlas THE ENCOUNTER JOURNAL PROBE (the user's pick, 2026-12-07: "the game's own Encounter Journal if it works"): a test
 *  build only, once a run, as the Map room's Dungeons mode opens */
class EjProbeTest {
    @After fun down() { EjProbe.testBuild = { false }; EjProbe.resetForTest() }

    @Test fun aReleaseBuildNeverSendsIt() {
        EjProbe.resetForTest(); EjProbe.testBuild = { false }
        repeat(3) { assertNull(EjProbe.onAtlasOpened()) }
    }

    @Test fun aTestBuildSendsCode39OnceARun() {
        EjProbe.resetForTest(); EjProbe.testBuild = { true }
        assertEquals(listOf("padtab" to 39, "padtab" to 38, "padtab" to 0, "padtab" to 39), EjProbe.onAtlasOpened())
        assertNull("once a run", EjProbe.onAtlasOpened())
    }

    @Test fun code39IsItsOwn() {
        // the 1610 merge: 6 is the Legacy room's (the user: "Legacy keeps page-4 code 6 only; Collections owns 7-10")
        assertEquals(39, PadMapModel.P4_EJ_PROBE)
        val others = PadMapModel.PAGE4_CODES.filterKeys { it != "ej probe" }.values
        assert(others.none { 39 in it })
    }
}

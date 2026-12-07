package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** feat/button-modes THE LT / RT PROBE (the user's pick, 2026-12-07: "Probe it on the Thor first"): a test build only, once a run */
class LtRtProbeTest {
    @After fun down() { LtRtProbe.testBuild = { false }; LtRtProbe.resetForTest() }

    @Test fun aReleaseBuildNeverSendsIt() {
        LtRtProbe.resetForTest(); LtRtProbe.testBuild = { false }
        repeat(3) { assertNull(LtRtProbe.onRoomClosed()) }
    }

    @Test fun aTestBuildSendsCode38OnceARun() {
        LtRtProbe.resetForTest(); LtRtProbe.testBuild = { true }
        assertEquals(listOf("padtab" to 39, "padtab" to 38, "padtab" to 0, "padtab" to 38), LtRtProbe.onRoomClosed())
        assertNull("once a run", LtRtProbe.onRoomClosed())
    }

    @Test fun code38IsItsOwn() {
        assertEquals(38, PadMapModel.P4_LTRT_PROBE)
        val others = PadMapModel.PAGE4_CODES.filterKeys { it != "ltrt probe" }.values
        assert(others.none { 38 in it })
    }
}

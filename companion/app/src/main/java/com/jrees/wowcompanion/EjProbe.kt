package com.jrees.wowcompanion

/**
 * feat/dungeon-atlas THE ENCOUNTER JOURNAL PROBE (TEST BUILDS ONLY; the user's pick, 2026-12-07: "the game's own Encounter Journal if
 * it works, otherwise our own table"). Once a run, when the Map room's Dungeons mode first opens in a test build ([testBuild]:
 * BuildConfig.TEST_BUILD via ThirdPartyAddons.testBuild), the app sends Book's fourth-page code 39 (6 in the branch; Legacy's since the 1610 merge): Map.lua's read-only probe logs
 * "WCPROBE EJ" lines (which EJ_* functions and C_EncounterJournal exist, GameRulesUtil.EJIsDisabled, the tier's dungeons, and each
 * dungeon entrance's journal instance and encounters). A release build never sends it. Nothing selected, set or written.
 */
object EjProbe {
    @Volatile var testBuild: () -> Boolean = { runCatching { ThirdPartyAddons.testBuild() }.getOrDefault(false) }
    @Volatile private var sent = false

    /** the cells to send as the Dungeons mode opens: the probe once a run in a test build, else none */
    @Synchronized fun onAtlasOpened(): List<Pair<String, Int>>? {
        if (sent || !runCatching { testBuild() }.getOrDefault(false)) return null
        sent = true
        return PadMapModel.page4(PadMapModel.P4_EJ_PROBE)
    }

    /** the tests' reset */
    @Synchronized fun resetForTest() { sent = false }
}

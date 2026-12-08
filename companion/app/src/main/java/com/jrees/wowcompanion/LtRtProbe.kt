package com.jrees.wowcompanion

/**
 * feat/button-modes THE LT / RT PROBE (TEST BUILDS ONLY; the user's ask, 2026-12-07: "I want a controller setting to basically be able
 * to change all and create from modifiers to bindable buttons" - "just lt and rt"; their pick: "Probe it on the Thor first"). Once a run,
 * when the Controller room opens in a test build (fix/ltrt-probe-open; it was the close) ([testBuild]: BuildConfig.TEST_BUILD via ThirdPartyAddons.testBuild), the app sends
 * Book's fourth-page code 38: PadMap's read-only probe logs 60 s of "WCPROBE LTRT" lines (LT / RT alone and together: their bindings,
 * state and events), then clears its non-saving overrides. A release build never sends it. Nothing written: no CVar, saved binding
 * or macro.
 */
object LtRtProbe {
    @Volatile var testBuild: () -> Boolean = { runCatching { ThirdPartyAddons.testBuild() }.getOrDefault(false) }
    @Volatile private var sent = false

    /**
     * the cells to send as the Controller room OPENS (fix/ltrt-probe-open: at the close, as on test 1609, the Spells room had already let
     * go of the pad and the start never reached the add-on): the probe's start once a run in a test build, else none. The send is logged
     * ("WCPROBE app sent"), so one logcat read tells a probe that never started from one that saw no trigger.
     */
    @Synchronized fun onRoomOpened(): List<Pair<String, Int>>? {
        if (sent || !runCatching { testBuild() }.getOrDefault(false)) return null
        sent = true
        runCatching { android.util.Log.i("WCPROBE", "app sent LTRT start (Controller room opened)") }
        return PadMapModel.page4(PadMapModel.P4_LTRT_PROBE)
    }

    /** the tests' reset */
    @Synchronized fun resetForTest() { sent = false }
}

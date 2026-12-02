package com.jrees.wowcompanion

/**
 * SMART MODE ON BY DEFAULT IN TEST BUILDS (the user, 2026-12-02: "turn on smart mode by default in the test build"). In a TEST build only
 * ([testBuild], BuildConfig.TEST_BUILD via ThirdPartyAddons.testBuild), the first time the add-on's "fsg" document (Hub hub90) says
 * Forever Smart Graphics is installed with smart mode OFF while the game is live and out of a fight, the app turns smart mode ON once by
 * the menu's own press (SmartGraphicsMenu.setMode(true): the fourth page's code 29 / on). Smart Graphics' own Smart.SetEnabled does the
 * work; DS Forever writes no CVar for it.
 *
 * ONCE: [KEY_DONE] in the app's "smartgraphics" prefs (SmartGraphics.store) is set when a document says smart mode is on (after our
 * press, or the player's own), so a player who turns it off later keeps it off. One app-wide record: Smart Graphics' settings are
 * account-wide (its .toc: "## SavedVariables: ForeverSmartGraphicsDB", not per character).
 *
 * WAITS: Find my best settings running (cal 1 / 2: SetEnabled refuses it, "busy"), the game not live, a fight: nothing sent, tried again
 * at the next document. A press refused ("busy") or unanswered after [WAIT_MS] is tried again at the next document too.
 * RELEASE BUILDS NEVER do this (nothing read or written).
 */
object SmartGraphicsDefault {
    const val KEY_DONE = "smartDefaultDone"
    /** a press with no "on" back after this long is tried again */
    const val WAIT_MS = 10_000L

    enum class Act { NONE, WAIT, SENT, APPLIED, SEEN_ON }

    /** the test-build flag (a lambda for the off-device tests) */
    @Volatile var testBuild: () -> Boolean = { runCatching { ThirdPartyAddons.testBuild() }.getOrDefault(false) }
    /** where "done" is kept: SmartGraphics' prefs; null for a test's own map */
    @Volatile var store: ThirdPartyAddons.Store? = null
    private fun st(): ThirdPartyAddons.Store? = store ?: SmartGraphics.store
    /** the one line when it applies */
    @Volatile var log: (String) -> Unit = { m -> runCatching { android.util.Log.i(HomeView.TAG, m) } }

    private var sentAt: Long? = null
    private var sentAck: Int? = null

    /**
     * A NEW "fsg" DOCUMENT [d]: [live] the game is live, [fighting] the player is in a fight; [send] the menu's press (true = sent).
     * Returns what was done (the tests)
     */
    @Synchronized
    fun onDoc(d: SmartGraphicsMenu.Doc, live: Boolean, fighting: Boolean, now: Long,
              send: () -> Boolean = { SmartGraphicsMenu.setMode(true) }): Act {
        if (!runCatching { testBuild() }.getOrDefault(false)) return Act.NONE
        val s = st() ?: return Act.NONE
        if (s.get(KEY_DONE, false)) return Act.NONE
        if (!d.installed) return Act.NONE
        if (d.on) {
            s.put(KEY_DONE, true)
            val ours = sentAt != null
            sentAt = null; sentAck = null
            if (ours) log("smart graphics: smart mode turned on by default (test build); the player's later choice stands")
            return if (ours) Act.APPLIED else Act.SEEN_ON
        }
        val at = sentAt
        if (at != null) {
            val a = d.ack
            val refused = a != null && a.op == "mode" && !a.ok && a.n != sentAck
            if (!refused && now - at < WAIT_MS) return Act.WAIT
            sentAt = null; sentAck = null
        }
        // feat/fsg-presets: never while Measure this spot holds smart mode off (the measurement puts it back itself)
        if (d.cal != SmartGraphicsMenu.Cal.NONE || d.measuring > 0 || !live || fighting) return Act.WAIT
        if (!send()) return Act.WAIT
        sentAt = now; sentAck = d.ack?.n
        return Act.SENT
    }

    /** the tests: forget everything */
    fun reset() {
        sentAt = null; sentAck = null; store = null
        testBuild = { runCatching { ThirdPartyAddons.testBuild() }.getOrDefault(false) }
        log = { m -> runCatching { android.util.Log.i(HomeView.TAG, m) } }
    }
}

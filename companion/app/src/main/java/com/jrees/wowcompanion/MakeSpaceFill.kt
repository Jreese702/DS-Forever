package com.jrees.wowcompanion

/**
 * fix/hold-delete-anim MAKE SPACE: FIRE AT THE FILL, TEST BUILDS ONLY (the user on test 1610: "on the deleting Items though it like charges
 * the bar and then it looks like nothing happens and then does it deleting after like a second of nothing"; their pick: "Test fire-at-fill
 * on the Thor"). The add-on (Interact i189) keeps the item delete on the release unless its in-memory switch is on; the switch has ONE
 * way in: the Make Space screen's own "lootfill" cell, and only a TEST build taps it ([testBuild]: BuildConfig.TEST_BUILD via
 * ThirdPartyAddons.testBuild; build_release.py passes -PdsfTestBuild=false unless --test-build). A release build never taps it, so a
 * release never runs it on. The add-on's answer is the screen's `fill: true`; the tap is sent again (at most every [AGAIN_MS]) while a
 * screen still offers the cell (a /reload clears the add-on's switch). The send is logged ("WCPROBE app sent FILL on"), as the add-on's
 * own "WCPROBE FILL" lines are (CompanionHost: wcprobe documents, test builds only). Pure but for the flag.
 */
object MakeSpaceFill {
    @Volatile var testBuild: () -> Boolean = { runCatching { ThirdPartyAddons.testBuild() }.getOrDefault(false) }
    const val AGAIN_MS = 3000L
    const val CMD = "lootfill"

    /** tap the switch's [cell] now? Only in a [test] build, only while the screen offers a cell and says the switch is not [on] yet */
    fun due(test: Boolean, on: Boolean, cell: Int, now: Long, lastAt: Long): Boolean =
        test && !on && cell >= 0 && (lastAt == 0L || now - lastAt >= AGAIN_MS)

    /**
     * fix/bags-hold-delete (Interact i193; the user on test 1636: "I'm trying to hold to delete but I keeps saying the game kept thay item"):
     * the game blocks a delete that is not inside a real press, so the controller's delete runs on A's KEY-UP after the full second, in every
     * build. The button says so once the controller's hold ([ctlHeld]: the add-on's, [padHeld]: the app's own reading) is full; a finger's
     * hold fires at its full second (its tap is the press) and keeps "Hold to delete".
     */
    const val HOLD = "Hold to delete"
    const val LET_GO = "Let go to delete"
    fun label(ctlHeld: Float, padHeld: Float): String = if (ctlHeld >= 1f || padHeld >= 1f) LET_GO else HOLD

    /** the same with this build's own flag */
    fun dueHere(on: Boolean, cell: Int, now: Long, lastAt: Long): Boolean =
        due(runCatching { testBuild() }.getOrDefault(false), on, cell, now, lastAt)
}

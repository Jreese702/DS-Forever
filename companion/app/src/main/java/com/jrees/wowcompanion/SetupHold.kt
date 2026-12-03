package com.jrees.wowcompanion

/**
 * THE FIRST-TIME D-PAD PROMPT'S WAIT ON THE GAME (issue 649, a 1.0.44 report: the game closed while the character loaded; the bottom
 * screen stayed on "Loading your character" and asked the closed game for its controller every 2 s for ~90 min, "hold NOT sent (try
 * 2715)"). The prompt's asks ([CompanionHost.setupAskHold]) stop when the game is gone (its end, its screen gone, a new game started
 * since the asks began) and after [MAX_TRIES] asks (~10 min: the prompt stays, touch only). Pure: SetupHoldTest drives it.
 */
object SetupHold {
    /** the asks a second apart first (CompanionHost's SETUP_HOLD_TRIES = 15), then every 2 s: 300 tries is ~9.75 min */
    const val MAX_TRIES = 300

    enum class Next { ASK, GAME_GONE, TRIES_SPENT }

    /**
     * [inLauncher]: DS Forever's launcher runs the game (LauncherHooks.pkg; the companion app alone cannot see the game's life);
     * [gameUp]: its game screen is up; [endedAt] / [startedAt]: GameLife's last end and start (epoch ms, 0 = none in this process);
     * [askedSince]: when the prompt's asks began (epoch ms); [tries]: the asks so far
     */
    fun next(inLauncher: Boolean, gameUp: Boolean, endedAt: Long, startedAt: Long, askedSince: Long, tries: Int): Next = when {
        inLauncher && !gameUp -> Next.GAME_GONE
        askedSince > 0L && endedAt >= askedSince -> Next.GAME_GONE
        askedSince > 0L && startedAt > askedSince -> Next.GAME_GONE
        tries >= MAX_TRIES -> Next.TRIES_SPENT
        else -> Next.ASK
    }
}

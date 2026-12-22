package com.jrees.wowcompanion

/**
 * WHICH OF DS FOREVER'S WINDOWS ANDROID HAS IN FRONT (issue 56, the user's pick 2026-12-16 "More kill logging (Recommended)": "Log our
 * process's kill priority, focus, swap size, GPU memory every second and the kernel's stall counters, so the next reports settle why
 * Android picks us"). The 12 GB Thors' lmkd records killed DS Forever at adj 50 (only adj 0 survives the vendor's ratchet); on the
 * dual-screen Thor the suspicion is that our process is often not the focused top app. Diagnostics only: the activities report their
 * own focus changes here, MemWatch's 1 s sample reads [letters] (no call into Android).
 *  - w: the launcher's activity (the game's screen, the top display) has its window focus (MainActivity.onWindowFocusChanged);
 *  - r: that activity is Android's TOP RESUMED activity (onTopResumedActivityChanged: the system-wide focused app);
 *  - b: Swap screens' bottom activity (CompanionScreenActivity) is the top resumed one (the game's activity is then not).
 * "-" = none of them: another app (the other screen's launcher, an overlay) holds Android's focus.
 * Issue 56 (2026-12-21): and since when the top is lost ([topLostAt]), so a kill's stamp says for how long.
 */
object WinFocus {
    @Volatile var gameWindow = false
    @Volatile var gameTop = false; private set
    /** the game's activity has not been Android's top one since then (elapsed ms); 0 = it is, or it never was */
    @Volatile var topLostAt = 0L; private set
    @Volatile var bottomTop = false

    /** Android's answer for the game's activity, at [atMs] (elapsed ms); a second "not top" keeps the first one's time */
    fun noteTop(top: Boolean, atMs: Long) {
        if (top) topLostAt = 0L else if (gameTop) topLostAt = atMs
        gameTop = top
    }

    /** the letters for these three (pure; constant strings, no allocation on the 1 s sample) */
    fun letters(window: Boolean, top: Boolean, bottom: Boolean): String = WORDS[(if (window) 1 else 0) or (if (top) 2 else 0) or (if (bottom) 4 else 0)]
    private val WORDS = arrayOf("-", "w", "r", "wr", "b", "wb", "rb", "wrb")

    /** the letters now */
    fun letters(): String = letters(gameWindow, gameTop, bottomTop)
}

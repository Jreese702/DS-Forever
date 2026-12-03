package com.jrees.wowcompanion

/**
 * DIRECTX 12 (EXPERIMENTAL), TEST BUILDS ONLY (feat/city-cpu; the owner, 2026-12-02: the Thor runs Stormwind at about 20 fps at every
 * render scale, frame generation on or off; a thread snapshot showed the game's main thread at 86 % of the prime core and the processor
 * about 56 % busy, so the cap is that one thread. Asked "what about using multi core processing?", the owner said "Sure" to a test-build
 * "DirectX 12 (experimental)" switch: the game's D3D12 renderer can record its draw work on more than one thread; a test says whether it
 * does here).
 *
 * Settings > Performance > Frame limit's band, a test build's line, Off by default ([Settings.d3d12]). On: the game starts with `-d3d12`
 * instead of `-d3d11` - the container's execArgs (WoWForeverScreen.containerConfig) and the browser login's command
 * (BattleNetBrowserLogin.launchCommand). From the next game start: the band's Restart line while the running game was started with the
 * other one. A release build always starts `-d3d11`, whatever the stored value says. One "perf start" line in mem.txt says which.
 *
 * Nothing else of the container changes here: the DXVK wrapper (its dxgi.dll and d3d11.dll) stays as it is. Pure but for [testBuild].
 */
object GameApi {
    const val D3D11 = "-d3d11"
    const val D3D12 = "-d3d12"
    /** Settings' preference key (Reset settings turns it off: ResetPlan) */
    const val KEY = "d3d12"
    /** the band's label (terse; es / fr in the app's i18n) */
    const val LABEL = "DirectX 12 (experimental)"

    /** the test-build flag (BuildConfig.TEST_BUILD via ThirdPartyAddons.testBuild; the off-device tests set their own) */
    @Volatile var testBuild: () -> Boolean = { ThirdPartyAddons.testBuild() }

    /** the switch shows (a test build) */
    fun shown(): Boolean = runCatching { testBuild() }.getOrDefault(false)

    /** the game's API argument: `-d3d12` only in a test build with the switch on */
    fun arg(test: Boolean, on: Boolean): String = if (test && on) D3D12 else D3D11

    /** the argument the running game (the last start) was given; null = no start in this process yet */
    @Volatile var launched: String? = null

    /** this start's argument (read once per start, at the container's config): kept in [launched] */
    fun choose(on: Boolean): String = arg(shown(), on).also { launched = it }

    /** the switch's value now differs from the running game's (the band's Restart line) */
    fun needsRestart(launched: String?, test: Boolean, on: Boolean): Boolean = launched != null && launched != arg(test, on)

    /** the "perf start" line in mem.txt: "perf start: graphics API D3D12 (-d3d12, DirectX 12 (experimental) on)" */
    fun startLine(arg: String, test: Boolean): String = when {
        arg == D3D12 -> "perf start: graphics API D3D12 ($D3D12, $LABEL on)"
        test -> "perf start: graphics API D3D11 ($D3D11, $LABEL off)"
        else -> "perf start: graphics API D3D11 ($D3D11)"
    }
}

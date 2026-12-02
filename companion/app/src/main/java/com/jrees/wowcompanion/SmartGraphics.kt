package com.jrees.wowcompanion

import android.content.Context
import java.io.File

/**
 * "IT TAKES OVER" (the owner, 2026-12-01, on Forever Smart Graphics, [ThirdPartyAddons.SMART_GRAPHICS]: "It takes over: while it's
 * installed, DS Forever's frame cap and render size step aside"). While its folder is in the game's AddOns (a .toc in it) and the
 * game's AddOns.txt files do not switch it off ([PcAddonsWant.enabled]: off only when every file naming it says disabled), DS Forever's
 * own writes of the same things STEP ASIDE, so the two never fight:
 *  - the launcher's frame limit (Settings' Frame limit, the 1529 60 fps and the generic Adreno 7xx 30 fps defaults): the limiter is Off
 *    for that start and the player's own limit is kept aside, back at the first start without it ([FrameGen.asideLimit]);
 *  - the game's own FPS cap DS Forever adds to a Config.wtf that has none (LauncherSetup's useMaxFPS / maxFPS 40): not added;
 *  - Render size (720p by default, 540p on the generic 7xx profile): the GPU profile's own container screen, as before PR 615;
 *  - low-memory graphics (the smaller textures, and the 8 / 12 GB Thors' view distance, particles, spells and shadows in
 *    Config.wtf: GameConfigWtf.ensure's graphicsAside): neither written nor given back while it is in charge; the record of the
 *    player's own values stays for the first start without it.
 * Removed (Uninstall, or by hand) or switched off in the game's AddOns list: every one of them is as before at the next start. A player
 * without it sees no change at all. Decided at each game start from the game folder itself ([atLaunch]); Settings > Performance greys
 * the rows it takes ([inChargeNext]).
 *
 * THE THOR'S MEMORY (noted for the owner, not changed): Smart Graphics may raise RenderScale to 200 % and texture, view distance,
 * shadow and particle settings past the 8 GB lighter values, which can undo the lighter mode's memory savings on an 8 GB Thor.
 */
object SmartGraphics {
    /** the add-on's one folder in Interface/AddOns */
    const val FOLDER = "ForeverSmartGraphics"
    private const val KEY_OFF = "offInGame"

    /** where the last start's "switched off in the game's AddOns list" is kept; a map in the off-device tests */
    @Volatile internal var store: ThirdPartyAddons.Store? = null
    fun init(c: Context) {
        if (store != null) return
        val sp = c.applicationContext.getSharedPreferences("smartgraphics", Context.MODE_PRIVATE)
        store = object : ThirdPartyAddons.Store {
            override fun get(k: String, d: Boolean) = sp.getBoolean(k, d)
            override fun put(k: String, v: Boolean) { sp.edit().putBoolean(k, v).apply() }
        }
    }

    /** THE RULE, pure: in the game's AddOns ([present]) and not switched off there ([enabled] false; null = no AddOns.txt names it =
     *  the game's default, on) */
    fun inCharge(present: Boolean, enabled: Boolean?): Boolean = present && enabled != false

    /** its folder is in [flavorRoot]'s AddOns with a .toc in it */
    fun present(flavorRoot: File): Boolean =
        File(flavorRoot, "Interface/AddOns/$FOLDER").listFiles()?.any { it.isFile && it.name.endsWith(".toc", ignoreCase = true) } == true
    /** on / off in the game's AddOns.txt files; null = none names it */
    fun enabled(flavorRoot: File): Boolean? = runCatching { PcAddonsWant.enabled(flavorRoot, setOf(FOLDER))[FOLDER] }.getOrNull()
    /** in charge in [flavorRoot] now */
    fun read(flavorRoot: File): Boolean = inCharge(present(flavorRoot), enabled(flavorRoot))

    /** this game start's decision ([atLaunch]); null = no game started by this run */
    @Volatile var launched: Boolean? = null

    /** THE GAME START'S DECISION (WoWForeverScreen's prepareLaunch, before the render size, Config.wtf and the frame limit): kept for
     *  the launch's steps and Settings, one log line */
    fun atLaunch(flavorRoot: File): Boolean {
        val p = present(flavorRoot); val e = enabled(flavorRoot)
        val v = inCharge(p, e)
        launched = v
        store?.put(KEY_OFF, p && e == false)
        runCatching {
            android.util.Log.i("WCSETUP", "Smart Graphics: " + when {
                v -> "in charge (installed and on): DS Forever's frame limit, render size and low-memory graphics step aside"
                p -> "installed but switched off in the game's AddOns list: DS Forever's own graphics settings apply"
                else -> "not installed: DS Forever's own graphics settings apply"
            })
        }
        return v
    }

    /**
     * SETTINGS > PERFORMANCE: Smart Graphics will be in charge at the next game start (its rows greyed): the add-on is wanted (its
     * Install, or a test build's default) and the last start did not find it switched off in the game; or the last start found it in
     * charge from a copy Settings > Add-ons did not put in. Pure on its inputs ([nextStart])
     */
    fun inChargeNext(): Boolean {
        val a = ThirdPartyAddons.SMART_GRAPHICS
        return nextStart(runCatching { ThirdPartyAddons.coreWanted(a) }.getOrDefault(false),
            runCatching { ThirdPartyAddons.present(a, "core") }.getOrDefault(false), store?.get(KEY_OFF, false) ?: false, launched)
    }
    internal fun nextStart(wanted: Boolean, managed: Boolean, offInGame: Boolean, launched: Boolean?): Boolean =
        !offInGame && (wanted || (launched == true && !managed))
}

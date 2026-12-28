package com.jrees.wowcompanion

import android.content.Context

/**
 * DXVK 3.2.1 (the owner's pick 2026-12-28, "DXVK 3.2.1 as an option"): an OPT-IN switch beside our DXVK 2.4.1, Off by default, TEST BUILDS
 * ONLY. GameNative's build (its default for new containers since 2026-12-25), system32's d3d11.dll and dxgi.dll alone, repacked by us.
 * They are ARM64X (an ARM64 PE with the ARM64EC side in it), so the game's native ARM64 process loads them, under our Proton as well as
 * the new one ([LabWine]). What it may bring by its notes: fewer hitches while things load (3.2's uploads), better code for tiling GPUs
 * (3.1); its shader builds take longer, so the first minutes may hitch more. NOTHING is measured on an Adreno 740.
 *
 * It needs Vulkan features our driver may not have; then the game has no D3D11 and never reaches the world: [LabWine.MAX_TRIES] such
 * starts in a row switch it off ([begin]), as with the new Proton. Pure but for [begin] and [offered] (LabDxvkTest).
 */
object LabDxvk {
    const val ASSET = "dxvk-3.2.1-gn2-dsf.wcp"
    /** its profile.json's versionName: the folder and the container's DXVK version */
    const val VERSION = "3.2.1-gn2-dsf"
    const val SHA256 = "95ea8d8317bf1a591c9ad0a45ca008903f6f4a0bf3ecf51f419b335609a04dd6"
    const val ROW_ID = "DXVK"
    val SEGMENTS = listOf("Standard", "3.2.1 (test)")
    const val KEY = "labDxvk"
    const val KEY_TRIES = "labDxvkTries"

    fun inApk(names: Array<String>?): Boolean = names?.contains(ASSET) == true
    @Volatile private var shippedMemo: Boolean? = null
    fun shipped(ctx: Context?): Boolean = shippedMemo ?: (ctx?.let { c ->
        runCatching { inApk(c.applicationContext.assets.list("bundled_components")) }.getOrDefault(false).also { shippedMemo = it }
    } ?: false)
    fun offered(ctx: Context?): Boolean = runCatching { LabWine.testBuild() }.getOrDefault(false) && shipped(ctx)

    /** the DXVK this start uses (pure): [main] = our own */
    fun version(lab: Boolean, main: String): String = if (lab) VERSION else main

    /** a game start: whether it uses 3.2.1; counts it as a try until [reached] */
    fun begin(ctx: Context): Boolean {
        val on = Settings.labDxvk; val tries = Settings.labDxvkTries
        val go = LabWine.runs(offered(ctx), on, tries)
        if (go) Settings.labDxvkTries = tries + 1
        else if (on && tries >= LabWine.MAX_TRIES) {
            Settings.labDxvk = false; Settings.labDxvkTries = 0
            DiagLog.event("graphics", "DXVK 3.2.1: $tries starts never reached the world: switched off, our own DXVK again")
        }
        return go
    }
    @Volatile var launched: Boolean? = null
        private set
    fun started(lab: Boolean) { launched = lab }
    fun reached() { if (launched == true) runCatching { Settings.labDxvkTries = 0 } }
    fun line(version: String): String = "DXVK: $version"
}

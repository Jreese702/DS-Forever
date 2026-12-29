package com.jrees.wowcompanion

import android.content.Context
import java.io.File
import java.io.RandomAccessFile

/**
 * THE NEW PROTON (the owner's pick 2026-12-28, "As a test switch": ForeverGo replaced the very Proton we ship, proton-11.0-90624-arm64ec, and
 * measured 10 to 22 % more fps on ONE phone with a Mali GPU; nothing is measured on the Thor's Adreno 740): GameNative's Proton 11.0-3 as
 * an OPT-IN switch beside ours, Off by default, TEST BUILDS ONLY. First built 2026-12-05 for the retired Stutter lab (11.0-2).
 *
 * WHY IT MAY HELP: ours has only kernel ntsync (/dev/ntsync, which the Thor's kernel lacks), so every Windows wait of the game goes
 * through the wineserver process. GameNative's falls back to USERSPACE ntsync (ntsync-android v0.2.0: shared memory + futexes) by itself.
 * github.com/GameNative/proton-wine, release proton-11.0-3-20261226 (commit c5be294).
 *
 * ITS OWN CONTAINER ([CONTAINER_ID]), NEVER THE PLAYER'S PREFIX: the build "Needs a fresh arm64ec container" (its own profile). Off again
 * simply starts the main container, untouched. The game folder (WTF, AddOns) is the same folder either way. The identity
 * (MachineIdentityApply) goes into this prefix too with the same values: the game sees the same machine.
 *
 * THE MOUSE ([fixMouse]): since 11.0-3 Wine's SetCursorPos ends with XFixesShowCursor. Our X server has no XFIXES, so nothing is sent after
 * the pointer's warp and Wine drops every mouse move until its next request: the camera stands still and jumps. One instruction of the
 * unpacked winex11.so is put back to the XNoOp call older builds made there. Found and fixed by ForeverGo (GPL-3.0, commit d8afaca,
 * ProtonMouseFix); the place was checked again in THIS build's file: the same size, the same
 * instruction there, and the call lands on XNoOp's stub.
 *
 * A WAY BACK ([begin]): [MAX_TRIES] starts in a row that never reached the world turn the switch off.
 *
 * Pure but for [shipped], [begin] and [fixMouse] (LabWineTest).
 */
object LabWine {
    /** the asset (app/src/labwine/assets/bundled_components/, test builds only) */
    const val ASSET = "proton-11.0-3-arm64ec.wcp"
    /** its profile.json's versionName: the folder it unpacks into (ContentsManager.getInstallDir: imagefs_shared/proton/<versionName>) */
    const val FOLDER = "proton-11.0-3-arm64ec"
    /** the container's wineVersion: GameNative's entry name for that profile (type "Proton" + versionName + versionCode 1) */
    const val WINE_VERSION = "proton-11.0-3-arm64ec-1"
    const val CONTAINER_ID = "wow_forever_labw"
    const val CONTAINER_NAME = "WoW Forever (new Proton)"

    /** Settings > General > Graphics: the row and its two words */
    const val ROW_ID = "Proton"
    val SEGMENTS = listOf("Standard", "New (test)")
    const val KEY = "labGameNativeWine"
    const val KEY_TRIES = "labGameNativeWineTries"
    const val MAX_TRIES = 3

    /** one start's Wine: the main container's or the new Proton's */
    data class Pick(val containerId: String, val containerName: String, val wineVersion: String, val folder: String, val asset: String, val lab: Boolean)

    /** this start's Wine (pure): [lab] = the new Proton; else the main container's own values exactly as before */
    fun pick(lab: Boolean, mainId: String, mainName: String, mainVersion: String, mainFolder: String, mainAsset: String): Pick =
        if (lab) Pick(CONTAINER_ID, CONTAINER_NAME, WINE_VERSION, FOLDER, ASSET, lab = true)
        else Pick(mainId, mainName, mainVersion, mainFolder, mainAsset, lab = false)

    /** a container the game runs in: the main one or the new Proton's (MachineIdentityApply: the identity goes into both) */
    fun isGameContainer(id: String?, mainId: String): Boolean = id != null && (id == mainId || id == CONTAINER_ID)

    /** the file is in this APK ([names] = assets/bundled_components' list) (pure) */
    fun inApk(names: Array<String>?): Boolean = names?.contains(ASSET) == true

    @Volatile private var shippedMemo: Boolean? = null
    fun shipped(ctx: Context?): Boolean = shippedMemo ?: (ctx?.let { c ->
        runCatching { inApk(c.applicationContext.assets.list("bundled_components")) }.getOrDefault(false).also { shippedMemo = it }
    } ?: false)

    @Volatile var testBuild: () -> Boolean = { ThirdPartyAddons.testBuild() }
    /** the switch is offered: a test build that carries the file */
    fun offered(ctx: Context?): Boolean = runCatching { testBuild() }.getOrDefault(false) && shipped(ctx)

    /** the switch at a game start: on, and not after [MAX_TRIES] starts in a row that never reached the world (pure) */
    fun runs(offered: Boolean, on: Boolean, tries: Int): Boolean = offered && on && tries < MAX_TRIES

    /** a game start: whether it uses the new Proton; counts it as a try until [reached] */
    fun begin(ctx: Context): Boolean {
        val on = Settings.labWine; val tries = Settings.labWineTries
        val go = runs(offered(ctx), on, tries)
        if (go) Settings.labWineTries = tries + 1
        else if (on && tries >= MAX_TRIES) {
            Settings.labWine = false; Settings.labWineTries = 0
            DiagLog.event("graphics", "new Proton: $tries starts never reached the world: switched off, our own Proton again")
        }
        return go
    }

    /** this start could not even make its container: off at once, no second try (the start goes on with our own Proton) */
    fun giveUp(why: String) {
        Settings.labWine = false; Settings.labWineTries = 0
        DiagLog.event("graphics", "new Proton: $why: switched off, our own Proton for this start")
    }

    /** what the running game started with (null = no start in this run) */
    @Volatile var launched: Boolean? = null
        private set
    fun started(p: Pick) { launched = p.lab }
    /** the game reached the world: the tries start again */
    fun reached() { if (launched == true) runCatching { Settings.labWineTries = 0 } }

    fun showRestart(gameUp: Boolean, restarting: Boolean, launched: Boolean?, chosen: Boolean): Boolean =
        gameUp && !restarting && launched != null && launched != chosen

    /** the start's line (the log and the problem report) */
    fun line(p: Pick): String = if (p.lab) "Proton: GameNative 11.0-3 (test; userspace ntsync when there is no /dev/ntsync), container ${p.containerId}, ${p.wineVersion}"
        else "Proton: DS Forever's own (${p.wineVersion}), container ${p.containerId}"

    /** the unpacked folder is complete: its profile and its wine launcher are there, from this very asset ([stampText]) (pure) */
    fun installed(hasProfile: Boolean, hasWine: Boolean, stampText: String?): Boolean =
        hasProfile && hasWine && stampText?.trim() == STAMP

    /** the pinned (trimmed) file's SHA-256 (tools/components-lab-wine.sha256; LabWineTest checks the two agree) */
    const val SHA256 = "100e62abaaa40feea4e29904985ef0249be8d5bdae866aeafd5f0e3afbb9d19f"
    /** the stamp written after a complete unpack: the asset, its pin and the mouse fix's version */
    const val STAMP = "$ASSET $SHA256 mouse1"
    const val STAMP_FILE = ".dsf-lab-asset"

    // ---- the mouse fix (see the head)
    const val X11 = "lib/wine/aarch64-unix/winex11.so"
    const val X11_SIZE = 425_408L
    /** in X11DRV_SetCursorPos: "blr x9" (XFixesShowCursor), the display already in x0, becomes "bl XNoOp@plt" (bytes as in the file) */
    const val X11_AT = 0x3c558L
    const val SHOW_CURSOR = 0x20013fd6
    const val NO_OP = 0xca990094.toInt()

    /** the driver unpacked in [protonDir] has the fix now; another build's file is left alone (false) */
    fun fixMouse(protonDir: File): Boolean = runCatching {
        RandomAccessFile(File(protonDir, X11), "rw").use { f ->
            if (f.length() != X11_SIZE) return@use false
            f.seek(X11_AT)
            val call = f.readInt()
            if (call == SHOW_CURSOR) { f.seek(X11_AT); f.writeInt(NO_OP) }
            call == SHOW_CURSOR || call == NO_OP
        }
    }.getOrDefault(false)
}

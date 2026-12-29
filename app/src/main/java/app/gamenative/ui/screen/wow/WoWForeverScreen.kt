package app.gamenative.ui.screen.wow

import android.content.Context
import android.os.Build
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.gamenative.BuildConfig
import app.gamenative.PluviaApp
import app.gamenative.events.AndroidEvent
import app.gamenative.ui.screen.wow.WowClientDownloader.BUILD_INFO
import com.jrees.wowcompanion.WowProduct
import app.gamenative.ui.theme.WowBackgroundGradient
import app.gamenative.ui.theme.WowBronze
import app.gamenative.ui.theme.WowError
import app.gamenative.ui.theme.WowGold
import app.gamenative.ui.theme.WowMuted
import app.gamenative.ui.theme.WowSubtle
import app.gamenative.utils.AppUpdater
import app.gamenative.utils.StorageUtils
import com.winlator.container.Container
import com.winlator.container.ContainerManager
import com.winlator.contents.ContentProfile
import com.winlator.contents.ContentsManager
import com.winlator.core.FileUtils
import com.winlator.core.GPUInformation
import com.winlator.core.TarCompressorUtils
import com.winlator.xenvironment.ImageFs
import com.winlator.xenvironment.ImageFsInstaller
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.json.JSONObject
import timber.log.Timber
import java.io.File

object WoWLauncherState {
    var shouldAutoLaunch = true
    /** a direct install's one run of the game: the booting splash covers it */
    var seeding by mutableStateOf(false)
}

private const val CONTAINER_ID = "wow_forever"
private const val CONTAINER_NAME = "WoW Forever"
private const val READY_STATUS = "Ready to launch"
// how long the auto-launch waits for the app's own update check before it goes on without its answer
private const val APP_CHECK_WAIT_MS = 5_000L

@Composable
fun WoWForeverScreen(
    onLaunch: (appId: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gpu = remember {
        GpuProfile.detect(context).also { p ->
            // 2026-11-23 (the opt-in test driver): Settings offers the test drivers only on the profiles that take them (the Adreno 740 /
            // 650 Thors: the recommended driver is DEFAULT_DRIVER) and only those whose zip this APK carries
            com.jrees.wowcompanion.GraphicsDriver.profileTakesTests = p.driver == DEFAULT_DRIVER || p.generic
            // the generic Adreno 7xx profile (the owner, 2026-12-01: the Retroid Pocket Duo runs "not great"): the test driver as an
            // opt-in experiment with its warning, a 540p Render size step, the one-time 30 fps default and the perf lines. Every
            // other profile (every Thor) sets all four false: exactly as before
            com.jrees.wowcompanion.GraphicsDriver.profileGeneric = p.generic
            // 2026-12-02 (DD-Turnip, an Adreno 7xx driver): offered only where the renderer names an Adreno 7xx
            com.jrees.wowcompanion.GraphicsDriver.profileA7xx = p.adreno7xx
            com.jrees.wowcompanion.RenderSize.lowStep = p.generic
            com.jrees.wowcompanion.FrameGen.genericProfile = p.generic
            com.jrees.wowcompanion.PerfDiag.enabled = p.generic
            com.jrees.wowcompanion.GraphicsDriver.assets =
                runCatching { context.assets.list("bundled_components")?.toSet() }.getOrNull().orEmpty()
            // 1561 (the owner, 2026-12-02: "Default on the Duo now", after walking into Stormwind on DD-Turnip): the Duo's default
            // driver is DD-Turnip in test builds; a pick always wins; every other device and every release build: unchanged
            com.jrees.wowcompanion.GraphicsDriver.duoDefault = com.jrees.wowcompanion.GraphicsDriver.duoDefaultOn(p.generic, p.adreno7xx,
                com.jrees.wowcompanion.GameVideoMemory.isDuo("${Build.MANUFACTURER} ${Build.MODEL}"),
                runCatching { com.jrees.wowcompanion.ThirdPartyAddons.testBuild() }.getOrDefault(false),
                com.jrees.wowcompanion.GraphicsDriver.assets)
        }
    }
    // the problem report's GPU / driver line (StartupDiag): the profile picked, the GPU as the driver names it, the container's versions
    LaunchedEffect(gpu) {
        val renderer = withContext(Dispatchers.IO) {
            runCatching { "${com.winlator.core.GPUInformation.getRenderer(context)} (${com.winlator.core.GPUInformation.getVersion(context)})" }.getOrDefault("?")
        }
        com.jrees.wowcompanion.LauncherHooks.gpuLine = "${gpu.edition}: recommended driver ${gpu.driver}, TU_DEBUG ${gpu.tuDebug}, screen ${gpu.screenSize}; " +
            "GPU $renderer; DXVK $DXVK_VERSION, Wine $PROTON_VERSION"
    }

    var gamePath by remember { mutableStateOf(GamePath.load(context)) }
    var files by remember { mutableStateOf(GamePath.Status()) }
    var isLaunching by remember { mutableStateOf(false) }
    var launchJob by remember { mutableStateOf<Job?>(null) }
    var statusText by remember { mutableStateOf(READY_STATUS) }
    var isHarvesting by remember {
        mutableStateOf(com.jrees.wowcompanion.ArtHarvest.state is com.jrees.wowcompanion.ArtHarvest.State.Running)
    }
    var artStatusText by remember { mutableStateOf<String?>(null) }
    var artProgress by remember { mutableFloatStateOf(0f) }
    var artReady by remember { mutableStateOf(false) }
    // interiors (Track C): the optional 7th step's own row; it never gates Play
    var interiors by remember { mutableStateOf(com.jrees.wowcompanion.IndoorSchedulerStep.readiness(context)) }
    // the user's pick, 2026-11-16 (#284): the maps' own row on the top screen (true = built, false = still to build, null = no build)
    var mapsReady by remember { mutableStateOf<Boolean?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    // DS FOREVER SETUP ON TWO SCREENS (the user's fresh-install test 2026-10-12, Track C): this top screen shows the checks only;
    // Play and ONE pop-up at a time are on the bottom screen (SetupBridge -> the companion's SetupPanel). The Battle.net login is a
    // bottom pop-up until it is saved or "Play without" is picked; the art builds by itself once the game folder is found.
    var loginSaved by remember { mutableStateOf(com.jrees.wowcompanion.HomeLoginStore.has(context)) }
    var loginSkipped by remember { mutableStateOf(false) }
    var appUpdateLater by remember { mutableStateOf(false) }
    // 1.0.17: the 8 / 12 GB Thors' notice before Play (the remaining art builds only while the game is closed); once a run of the app
    var artNotice by remember { mutableStateOf(false) }
    var artNoticeSeen by remember { mutableStateOf(false) }
    // DS Forever on the SD card / adopted storage (p-sd-card-install): the setup says so first; checked once per screen
    val installedExternal = remember {
        runCatching {
            val ai = context.applicationInfo
            val onDefault = android.os.Build.VERSION.SDK_INT < 26 || ai.storageUuid == android.os.storage.StorageManager.UUID_DEFAULT
            com.jrees.wowcompanion.InstallCheck.external(ai.flags, onDefault, ai.sourceDir.orEmpty(), ai.dataDir.orEmpty())
        }.getOrNull()?.also { Timber.w("DS Forever is installed on $it") } != null
    }
    // an auto-start / restart / after-game-update launch held by the "DS Forever vX is out" pop-up: "Later" lets it go on
    var launchAfterAppChoice by remember { mutableStateOf(false) }
    var addonsInstalled by remember { mutableStateOf(false) }
    /** the add-on install's problem (LauncherSetup.problem: a failed install, or the set removed again and again); null = fine */
    var addonsProblem by remember { mutableStateOf<String?>(null) }
    /** a required-art failure's reason: the bottom's "Try again" (nothing retries by itself after a failure) */
    var artFailed by remember { mutableStateOf<String?>(null) }
    /** issue #571: the game folder has never run (DataStaleness.firstRun, read from the folder at each checkFiles) */
    var neverRun by remember { mutableStateOf(false) }
    /** #577: Repair game files is running ([repairStatus] its line; Play waits), and what the last one did until OK */
    var isRepairing by remember { mutableStateOf(false) }
    var repairStatus by remember { mutableStateOf("") }
    var repairNote by remember { mutableStateOf<String?>(null) }
    /** the dependency add-ons' line (QuestieDB, M4); null = not checked in this launcher run */
    var dependencies by remember { mutableStateOf<String?>(null) }
    /** #556: the background dependency step is running (its steps' lines may update [dependencies] until its result lands) */
    var depsRunning by remember { mutableStateOf(false) }
    /**
     * 1545 (the user: "Why does the screen show addons complete while downloading addons? It should show a progress bar there"): a
     * third-party add-on still on its way (ThirdPartyAddons.getting: the worker's real bytes), for the Add-ons row; null = all in.
     * Read off the main thread at each change the worker says (every 8 MB of a download), and after each step of ours that moves one
     */
    var addonsGet by remember { mutableStateOf<com.jrees.wowcompanion.SetupFlow.AddonsGet?>(null) }
    DisposableEffect(Unit) {
        val off = com.jrees.wowcompanion.ThirdPartyAddons.onChange {
            val g = runCatching { com.jrees.wowcompanion.ThirdPartyAddons.getting() }.getOrNull()
            scope.launch(Dispatchers.Main) { addonsGet = g }
        }
        onDispose { off() }
    }
    var versionStatus by remember { mutableStateOf<WowClientDownloader.VersionCheckResult?>(null) }
    var isCheckingVersion by remember { mutableStateOf(false) }
    // Tarnn's fork d1bbfb04: the last check for a game update could not be made (no answer, or one the app cannot read). Said on the
    // start screen (SetupFlow: Update check failed, Try again / Play anyway), never taken for "up to date"
    var versionCheckFailed by remember { mutableStateOf(false) }
    var isUpdating by remember { mutableStateOf(false) }
    var installStartedAt by remember { mutableStateOf(0L) }
    // 2026-11-24: the indoor maps build on this screen now; never while the game's own files are written (its update, an install, Repair)
    DisposableEffect(Unit) {
        com.jrees.wowcompanion.LauncherHooks.filesBusy = { isUpdating || isRepairing || installStartedAt != 0L }
        onDispose { com.jrees.wowcompanion.LauncherHooks.filesBusy = { false } }
    }
    var artStartedAt by remember { mutableStateOf(0L) }
    /** Update was pressed while an art step or a launch ran: it starts by itself when they end (SetupFlow.updateGate) */
    var updateQueued by remember { mutableStateOf(false) }
    var artRecheckAt by remember { mutableStateOf(0L) }          // the stuck-"Checking" guard (2026-11-07)
    var artRecheckN by remember { mutableStateOf(0) }
    // the art is being built again for the build an update just brought (the Game art row says so until it is ready)
    var artRebuild by remember { mutableStateOf(false) }
    var updateStatusText by remember { mutableStateOf("") }
    // THE REGION'S DOWNLOAD (the user, 2026-11-17): the switch that started the running check / update (from -> to), and its Stop
    var regionSwitch by remember { mutableStateOf<com.jrees.wowcompanion.GameRegion.Change?>(null) }
    val updateStop = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    var stopping by remember { mutableStateOf(false) }
    // DS Forever's self-update (Track C): the startup check's answer; the release when one is newer
    var appCheck by remember { mutableStateOf<com.jrees.wowcompanion.AppUpdate.Check?>(null) }
    val appUpdate = (appCheck as? com.jrees.wowcompanion.AppUpdate.Check.Available)?.release
    var isDownloadingAppUpdate by remember { mutableStateOf(false) }
    var appUpdateProgress by remember { mutableFloatStateOf(0f) }
    var pendingInstallPermission by remember { mutableStateOf(false) }
    var downloadedApk by remember { mutableStateOf<File?>(null) }

    suspend fun fetchAppUpdate() {
        AppUpdater.clearCacheOnce(context)
        appCheck = AppUpdater.check(context)
    }

    fun checkAppUpdate() {
        scope.launch { fetchAppUpdate() }
    }

    fun installOrRequestPermission(apk: File) {
        if (AppUpdater.canInstall(context)) {
            AppUpdater.install(context, apk)
        } else {
            pendingInstallPermission = true
            AppUpdater.openInstallPermissionSettings(context)
        }
    }

    fun performAppUpdate() {
        val target = appUpdate ?: run { android.util.Log.i("WCSETUP", "app update: refused (no update known)"); return }
        if (isDownloadingAppUpdate) { android.util.Log.i("WCSETUP", "app update: refused (already downloading)"); return }
        android.util.Log.i("WCSETUP", "app update: starting v${target.version}")
        // never while the game runs (the same rule as QuestieDB)
        if (com.jrees.wowcompanion.LauncherHooks.gameUp()) { errorMessage = "Close the game first, then update"; return }
        downloadedApk?.takeIf { it.exists() && it.length() == target.size }?.let { apk ->
            installOrRequestPermission(apk)
            return
        }
        isDownloadingAppUpdate = true
        appUpdateProgress = 0f
        errorMessage = null
        scope.launch {
            try {
                val apk = AppUpdater.download(context, target) { progress ->
                    appUpdateProgress = progress
                }
                downloadedApk = apk
                isDownloadingAppUpdate = false
                installOrRequestPermission(apk)
            } catch (e: CancellationException) {
                isDownloadingAppUpdate = false
                throw e
            } catch (e: SecurityException) {
                // not ours (another app, another certificate, not newer): refused and deleted, said plainly
                Timber.e(e, "App update refused")
                errorMessage = "The update was refused: ${e.message}"
                downloadedApk = null
                isDownloadingAppUpdate = false
            } catch (e: java.io.IOException) {
                // a stall / offline keeps the partial file (the user, 2026-11-11: updates on slow links): the next Update resumes it;
                // a bad file (wrong checksum, not an APK) was deleted and says so
                Timber.e(e, "App update download stopped")
                errorMessage = if (e.message == com.jrees.wowcompanion.AppUpdate.BAD_CHECKSUM || e.message?.contains("APK") == true)
                    "The update download failed: ${e.message}" else "The update download stopped (${e.message}). Update resumes it."
                downloadedApk = null
                isDownloadingAppUpdate = false
            } catch (e: Exception) {
                Timber.e(e, "Error downloading app update")
                errorMessage = "The update download failed: ${e.message}"
                downloadedApk = null
                isDownloadingAppUpdate = false
            }
        }
    }

    // the launch switch (switchIfDue, below harvestArt: it uses it); set at every composition before any check runs
    var switchFn: (suspend () -> Boolean)? = null

    suspend fun fetchVersionStatus() {
        switchFn?.invoke()
        isCheckingVersion = true
        versionCheckFailed = false
        // the region the player picked decides the build checked (the user, 2026-11-11: regions fix), else the install's own
        val region = com.jrees.wowcompanion.GameRegion.chosen(context)
        versionStatus = withContext(Dispatchers.IO) { WowClientDownloader.checkVersion(File(gamePath), region) }
        isCheckingVersion = false
        versionCheckFailed = versionStatus == null && File(gamePath, BUILD_INFO).exists()
        if (versionCheckFailed) {
            android.util.Log.i("WCSETUP", "update check: failed (no usable answer from the patch server); said on the start screen")
            com.jrees.wowcompanion.SetupBridge.log?.invoke("update check: failed")
        }
        // the switched-to region is this install's build already: nothing downloads, nothing to stop
        if (versionStatus?.isOutdated == false && !isUpdating) { regionSwitch = null; com.jrees.wowcompanion.GameRegion.settle(context) }
    }

    fun checkVersionStatus() {
        if (!File(gamePath, BUILD_INFO).exists()) return
        scope.launch { fetchVersionStatus() }
    }

    /** the maps' row reads the stamp and the game's build again, off the main thread (ArtHarvest.mapsReady) */
    fun refreshMaps() {
        scope.launch(Dispatchers.IO) {
            val r = runCatching { com.jrees.wowcompanion.ArtHarvest.mapsReady(context) }.getOrNull()
            withContext(Dispatchers.Main) { mapsReady = r }
        }
    }

    fun checkFiles(): Boolean {
        GamePath.save(context, gamePath)
        files = GamePath.status(context, gamePath)
        neverRun = files.hasStorageAccess && runCatching { com.jrees.wowcompanion.DataStaleness.firstRun(File(gamePath)) }.getOrDefault(false)
        artReady = runCatching { com.jrees.wowcompanion.ArtHarvest.beforePlayReady(context) }.getOrDefault(false)
        refreshMaps()
        loginSaved = com.jrees.wowcompanion.HomeLoginStore.has(context)
        addonsInstalled = File(WowClientDownloader.flavorDir(File(gamePath)), "Interface/AddOns/WowCompanion").isDirectory
        // Settings > Add-ons > Import (ImportedAddons): the flavour folder of the game folder checked here
        val root = gamePath
        com.jrees.wowcompanion.LauncherHooks.flavorRoot = { runCatching { WowClientDownloader.flavorDir(File(root)) }.getOrNull()?.takeIf { File(root).isDirectory } }
        addonsProblem = runCatching { com.jrees.wowcompanion.LauncherSetup.problem(context) }.getOrNull()
        if (files.isWrongGame) {
            errorMessage = "Incompatible game (${files.product}). DS Forever needs " +
                WowProduct.values().joinToString(" or ") { "${it.title} (${it.code})" } + "."
        }
        return files.isReady
    }

    fun denyStorageAccess() {
        files = files.copy(hasStorageAccess = false)      // the bottom's "Allow file access" pop-up
    }

    fun resetLaunch() {
        launchJob?.cancel()
        launchJob = null
        isLaunching = false
        statusText = READY_STATUS
    }

    /** issue #571: [seedGame], declared below (launchGame sends a never-run folder to its first run) */
    var seedFn: () -> Unit = {}

    /** [by] = who launches ("play": the bottom's Play / auto-launch, "restart": the restart's own) - the restart's log names it */
    fun launchGame(by: String = "play") {
        val restart = com.jrees.wowcompanion.SetupBridge.restarting
        fun refused(why: String) {
            if (restart) com.jrees.wowcompanion.SetupBridge.log?.invoke("restart: Play by $by refused ($why)")
            if (restart && by == "restart") com.jrees.wowcompanion.SetupBridge.restarting = false
        }
        if (isLaunching || isUpdating || (isHarvesting && !artReady) || files.isWrongGame || isRepairing) {
            refused("launching=$isLaunching updating=$isUpdating harvesting=$isHarvesting wrongGame=${files.isWrongGame} repairing=$isRepairing"); return
        }
        // the "DS Forever vX is out" pop-up waits for Update or Later before any launch (board b-update-blocks-play). The state
        // itself, not the composition's appUpdate val: the auto-launch calls the first composition's launchGame
        if (by != SEED_RUN && appCheck is com.jrees.wowcompanion.AppUpdate.Check.Available && !appUpdateLater) {
            refused("app update pop-up waits for Update or Later")
            launchAfterAppChoice = true
            PluviaApp.events.emit(AndroidEvent.ClearBootingSplash)
            return
        }
        // art not ready: Play waits for it (awaitArtHarvest below starts or joins the harvest and shows its progress) instead of
        // refusing - test55: after the launch switch Play said "Game art is required before Play" and no harvest ran
        if (!artReady) Timber.i("WoWForeverScreen: Play by $by waits for the game art (not ready)")
        if (!files.hasStorageAccess) return                // the bottom asks for it
        // ISSUE #571: a game folder that has never run (whichever path made it) gets its one-time first run here, whatever launched:
        // the art cannot be built before it, and it is built after it (seedGame's RETRY_ART). The sign-in waits for the real Play
        if (by != SEED_RUN && com.jrees.wowcompanion.DataStaleness.firstRun(File(gamePath))) {
            com.jrees.wowcompanion.SetupBridge.log?.invoke("seed: Play by $by on a game folder that has never run: its first run first " +
                "(${com.jrees.wowcompanion.DataStaleness.traces(File(gamePath))})")
            seedFn()
            return
        }
        // 2026-11-11 (review of the issue #108-cluster fix): a new Play = any earlier launch is over; its window must not hold back the
        // art before Play (PlayGate.artMayOpen), or Play would sit at "Preparing your game art..."
        com.jrees.wowcompanion.LauncherHooks.endLaunchWindow()
        isLaunching = true
        // 2026-11-24 (the indoor maps build on this screen while the player waits): Play stops them at once, before its wait for the art
        com.jrees.wowcompanion.LauncherHooks.playPressed()
        errorMessage = null
        statusText = "Preparing components..."

        launchJob = scope.launch {
            try {
                // DS FOREVER'S ART HARVEST (the user 2026-10-09, "Mostly before Play"): the companion's pictures are built from this
                // install's own game files before the game starts (the kit, the icons, the world maps); the rest builds in the background.
                // Required art must still be ready for the active build when Play is pressed.
                if (!com.jrees.wowcompanion.DataStaleness.firstRun(File(gamePath)) &&
                    !awaitArtHarvest(context) { msg -> scope.launch(Dispatchers.Main) { statusText = msg } }) {
                    checkFiles()
                    errorMessage = artStatusText ?: "Game art is required before Play"
                    statusText = "Game art is not ready"
                    isLaunching = false
                    com.jrees.wowcompanion.LauncherHooks.playStopped("game art not ready")
                    PluviaApp.events.emit(AndroidEvent.ClearBootingSplash)
                    return@launch
                }
                // a character picture on its way (the setting on) gets a few seconds before the art must let go; twice for one picture at most
                if (by != SEED_RUN) withContext(Dispatchers.IO) { com.jrees.wowcompanion.ArtHarvest.pictureBeforePlay(context) }?.let { going ->
                    statusText = "Making your character picture..."
                    while (withContext(Dispatchers.IO) { going() }) delay(200)
                }
                // PLAY'S HARD STOP (test build 1489, the user's approval 2026-11-18, #361 / #56): the art before Play is done; from here
                // every art step (the background art, a required icon, the indoor maps) lets go of the game files and waits for the game
                // to close (PlayGate.held until the launch's first step takes over; the launch window and the game screen after it)
                com.jrees.wowcompanion.LauncherHooks.holdForPlay()
                // THE ADD-ONS INSTALLED FROM SETTINGS > ADD-ONS (test45: the restart's own Play went straight to the launch and the
                // downloaded packages never went in; the start step runs once per launcher screen): what is downloaded goes in HERE, right
                // before the game starts, on EVERY launch route (Play, the restart's Play, the auto-launch). Nothing is fetched here, and a
                // failure never stops the launch (WCSETUP "add-ons: applied ..." / "... not applied: ...")
                // Issues #117 #135 #83 (2026-11-11): each step after the art says what it does ("Installing add-ons: Spoken Quests...",
                // "Checking game files..."); before, all of it sat under "Preparing your game art..." for minutes
                statusText = "Checking add-ons..."
                val step: (String) -> Unit = { msg -> scope.launch(Dispatchers.Main) { statusText = msg } }
                withContext(Dispatchers.IO) {
                    runCatching {
                        com.jrees.wowcompanion.ThirdPartyAddons.init(context)
                        com.jrees.wowcompanion.ThirdPartyAddons.applyAtStart(WowClientDownloader.flavorDir(File(gamePath)),
                            fetchSmall = false, by = "launch by $by", onStep = step)
                    }.onFailure { android.util.Log.w("WCSETUP", "add-ons at launch: ${it.message}") }
                    // .build.info's empty CDN Hosts / Servers refilled before EVERY launch (the user, 2026-11-11: updates on slow
                    // links; the client crashes at start without them). Never stops the launch
                    step("Checking game files...")
                    WowClientDownloader.repairBuildInfo(File(gamePath), versionStatus)
                    // #361: the game never starts beside open game files (a step lets go within one file; a stuck one is logged)
                    step("Pausing the game art...")
                    com.jrees.wowcompanion.ArtHarvest.letGoForPlay()
                    // 2026-11-24: the indoor maps were asked at the press; the launch waits at most a second for their game files to close
                    com.jrees.wowcompanion.IndoorSchedulerStep.letGoForPlay()
                }
                com.jrees.wowcompanion.LauncherHooks.launchEvent("preparing the container (${gpu.label}, by $by)")
                val containerId = withContext(Dispatchers.IO) {
                    prepareLaunch(context, File(gamePath), gpu) { msg ->
                        scope.launch(Dispatchers.Main) { statusText = msg }
                    }
                }
                statusText = "Booting into World of Warcraft..."
                com.jrees.wowcompanion.LauncherHooks.launchEvent("booting the game (container $containerId)")
                if (restart) com.jrees.wowcompanion.SetupBridge.log?.invoke("restart: container launching (by $by)")
                onLaunch(containerId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: StorageAccessDeniedException) {
                com.jrees.wowcompanion.LauncherHooks.launchEvent("launch stopped: storage access denied")
                com.jrees.wowcompanion.LauncherHooks.playStopped("storage access denied")
                isLaunching = false
                statusText = READY_STATUS
                denyStorageAccess()
            } catch (e: Exception) {
                refused("launch failed: ${e.message}")
                com.jrees.wowcompanion.LauncherHooks.launchEvent("launch failed: ${e.javaClass.simpleName}: ${e.message}")
                com.jrees.wowcompanion.LauncherHooks.playStopped("launch failed")
                Timber.e(e, "Error launching WoW Forever")
                errorMessage = e.message ?: "Launch failed"
                statusText = "Launch failed"
                isLaunching = false
            }
        }
    }

    LifecycleResumeEffect(gamePath) {
        checkFiles()
        // 2026-11-11 (review of the issue #108-cluster fix): the launcher screen in front again = no launch under way (the game screen
        // went, or never attached); a launch job is cancelled on pause, so none runs here either
        com.jrees.wowcompanion.LauncherHooks.endLaunchWindow()
        isLaunching = false
        statusText = READY_STATUS
        if (versionStatus == null && !WoWLauncherState.shouldAutoLaunch) {
            checkVersionStatus()
        }
        if (appCheck == null && !WoWLauncherState.shouldAutoLaunch) {
            checkAppUpdate()
        }
        if (pendingInstallPermission && AppUpdater.canInstall(context)) {
            pendingInstallPermission = false
            downloadedApk?.takeIf { it.exists() }?.let { AppUpdater.install(context, it) }
        }
        onPauseOrDispose {
            launchJob?.cancel()
            launchJob = null
        }
    }

    DisposableEffect(gamePath) {
        val harvestListener: (com.jrees.wowcompanion.ArtHarvest.State) -> Unit = { state ->
            scope.launch(Dispatchers.Main) {
                when (state) {
                    is com.jrees.wowcompanion.ArtHarvest.State.Running -> {
                        isHarvesting = true
                        if (state.beforePlay) artFailed = null
                        if (state.beforePlay && artReady) refreshMaps()          // a new game build's art: the maps' row looks again
                        if (state.beforePlay) artReady = false else if (!artReady) checkFiles()
                        artProgress = state.fraction
                        val phase = if (state.beforePlay) "Harvesting art" else "Harvesting background art"
                        artStatusText = "$phase: ${(state.fraction * 100).toInt()}%${if (state.what.isBlank()) "" else " - ${state.what}"}"
                    }
                    is com.jrees.wowcompanion.ArtHarvest.State.Ready -> {
                        isHarvesting = false
                        artFailed = null
                        checkFiles()
                        artStatusText = "Game art is ready"
                        artRecheckN++                               // the stuck-"Checking" guard below looks again
                    }
                    is com.jrees.wowcompanion.ArtHarvest.State.Failed -> {
                        isHarvesting = false
                        checkFiles()
                        if (state.beforePlay) {
                            artReady = false
                            artFailed = state.why
                            WoWLauncherState.shouldAutoLaunch = false
                            PluviaApp.events.emit(AndroidEvent.ClearBootingSplash)
                        }
                        val phase = if (state.beforePlay) "Art harvest failed" else "Background art harvest failed"
                        artStatusText = "$phase: ${state.why}"
                    }
                    else -> Unit
                }
            }
        }
        com.jrees.wowcompanion.ArtHarvest.onState(harvestListener)
        harvestListener(com.jrees.wowcompanion.ArtHarvest.state)
        // the maps' row: the world map or Home's map stamped (the art's worker thread; also beside the game on the Thor Max)
        val mapsListener: (String) -> Unit = { id -> if (com.jrees.wowcompanion.ArtHarvest.mapStep(id)) refreshMaps() }
        com.jrees.wowcompanion.ArtHarvest.onStepDone(mapsListener)
        refreshMaps()
        val interiorsListener: () -> Unit = {
            val r = com.jrees.wowcompanion.IndoorSchedulerStep.readiness(context)
            scope.launch(Dispatchers.Main) { interiors = r }
        }
        com.jrees.wowcompanion.IndoorSchedulerStep.onChange(interiorsListener)
        val reset: (Any) -> Unit = { resetLaunch() }
        PluviaApp.events.on<AndroidEvent.ForceCloseApp, Unit>(reset)
        PluviaApp.events.on<AndroidEvent.GuestProgramTerminated, Unit>(reset)
        onDispose {
            com.jrees.wowcompanion.ArtHarvest.offState(harvestListener)
            com.jrees.wowcompanion.ArtHarvest.offStepDone(mapsListener)
            com.jrees.wowcompanion.IndoorSchedulerStep.offChange(interiorsListener)
            PluviaApp.events.off<AndroidEvent.ForceCloseApp, Unit>(reset)
            PluviaApp.events.off<AndroidEvent.GuestProgramTerminated, Unit>(reset)
        }
    }

    var directChosen by remember { mutableStateOf(GamePath.directChosen(context)) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val path = StorageUtils.getPathFromTreeUri(context, uri) ?: return@rememberLauncherForActivityResult
        val root = GamePath.findGameRoot(File(path))
        if (root == null) {
            errorMessage = "No $BUILD_INFO found in $path. Pick the folder that contains $BUILD_INFO and Data/."
            return@rememberLauncherForActivityResult
        }
        errorMessage = null
        gamePath = root.absolutePath
        GamePath.save(context, gamePath)
        directChosen = true
        GamePath.saveDirectChosen(context)
        versionStatus = null
        val ok = checkFiles()
        if (ok) checkVersionStatus()
    }

    val filesMissing = !(files.dataExists && files.buildInfoExists) || !directChosen

    /** the art build, BY ITSELF once the game folder is found (the user's pick "Automatic, no button"); [retry] = the bottom's Try again */
    /**
     * A direct install's one run of the game ([com.jrees.wowcompanion.DataStaleness.firstRun]), covered by the booting splash: closed once
     * its indexes exist, and the art follows. Runs on past this screen, as the restart does. Not done in time: said, with Try again.
     */
    fun seedGame() {
        if (WoWLauncherState.seeding) return
        val root = File(gamePath)
        WoWLauncherState.seeding = true
        com.jrees.wowcompanion.SetupBridge.seeding = true
        com.jrees.wowcompanion.SetupBridge.log?.invoke("seed: starting the game once (${com.jrees.wowcompanion.DataStaleness.traces(root)})")
        // issue #571: a never-run folder with no local indexes from another path (Choose a folder, a copy, an upstream install) is a
        // streamed one, as a direct install's: marked so, the art fetches the build's tables and is not taken for an out-of-date folder
        if (com.jrees.wowcompanion.DataStaleness.adoptStreamed(root)) com.jrees.wowcompanion.SetupBridge.log?.invoke("seed: no local indexes: the folder is marked streamed")
        artFailed = null
        launchGame(by = SEED_RUN)
        CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
            val t0 = System.currentTimeMillis()
            var made = false
            while (!made && System.currentTimeMillis() - t0 < SEED_WAIT_MS) {
                delay(1_000)
                made = withContext(Dispatchers.IO) { com.jrees.wowcompanion.DataStaleness.indexesMade(root) }
            }
            com.jrees.wowcompanion.SetupBridge.log?.invoke("seed: indexes ${if (made) "made" else "not made"} after ${(System.currentTimeMillis() - t0) / 1000} s")
            delay(SEED_SETTLE_MS)                       // the client finishes writing them
            PluviaApp.events.emit(AndroidEvent.ForceCloseApp)
            var clear = 0
            val t1 = System.currentTimeMillis()
            while (clear < 2 && System.currentTimeMillis() - t1 < 30_000) {
                delay(1_000)
                val left = withContext(Dispatchers.IO) { runCatching { app.gamenative.utils.WineProcessSnapshotHelper.readFromProc().size }.getOrDefault(-1) }
                clear = if (left == 0) clear + 1 else 0
            }
            com.jrees.wowcompanion.SetupBridge.seeding = false
            WoWLauncherState.seeding = false
            com.jrees.wowcompanion.SetupBridge.log?.invoke("seed: game closed")
            if (!made) artFailed = "The game could not prepare its files. Try again."
            com.jrees.wowcompanion.SetupBridge.launcherRefresh?.invoke()
            if (made) com.jrees.wowcompanion.SetupBridge.launcherActions?.invoke(com.jrees.wowcompanion.SetupFlow.Action.RETRY_ART)
        }
    }

    seedFn = { seedGame() }

    fun harvestArt(retry: Boolean = false, force: Boolean = false) {
        // [force]: the launch switch's own start (the screen's flags may still be the old build's, or Play's)
        if (!force && (isLaunching || isUpdating || isHarvesting || files.isWrongGame || filesMissing)) return
        // #577 review: never while Repair writes the folder (its own end starts the art again, from a clean open)
        if (isRepairing) { Timber.i("WoWForeverScreen: art waits for the repair"); return }
        // issue #571: file access first, so an unreadable folder is never taken for one that has never run
        if (!files.hasStorageAccess) return
        if (com.jrees.wowcompanion.DataStaleness.firstRun(File(gamePath))) { if (retry || artFailed == null) seedGame(); return }
        if (artFailed != null && !retry) return
        GamePath.save(context, gamePath)
        artFailed = null
        isHarvesting = true
        artProgress = 0f
        scope.launch {
            try {
                withContext(Dispatchers.IO) { com.jrees.wowcompanion.ArtHarvest.start(context) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                isHarvesting = false
                artFailed = e.message ?: "could not open the game files"
            }
        }
    }

    /**
     * THE BETA IS OVER: the folder moves to World of Warcraft: Forever by itself (WowSwitch: the folder runs the beta, the date is
     * past its last day, and wowf's patch server answers). Its progress is the updater's line; a stop part-way goes on at the next
     * start. True = the folder now runs the launch client.
     */
    suspend fun switchIfDue(): Boolean {
        val root = File(gamePath)
        // #577 review: never during Repair (both write the folder); the switch goes at the next start
        if (isUpdating || isLaunching || isRepairing || !files.hasStorageAccess) return false
        if (!withContext(Dispatchers.IO) { runCatching { com.jrees.wowcompanion.WowSwitch.due(root) }.getOrDefault(false) }) return false
        PluviaApp.events.emit(AndroidEvent.ClearBootingSplash)        // minutes of download: the player sees the line, not the splash
        isUpdating = true
        updateStatusText = com.jrees.wowcompanion.WowSwitch.STATUS
        errorMessage = null
        val result = try {
            withContext(Dispatchers.IO) {
                WowClientDownloader.switchToLaunch(root, { msg -> scope.launch(Dispatchers.Main) { updateStatusText = msg } })
            }
        } catch (e: CancellationException) {
            isUpdating = false
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Moving to World of Warcraft: Forever stopped")
            if (e.isPermissionDenied()) denyStorageAccess()
            errorMessage = "Moving to World of Warcraft: Forever stopped (${e.message}). It goes on from there at the next start."
            isUpdating = false
            return false
        }
        isUpdating = false
        return when (result) {
            is WowClientDownloader.Switch.Done -> {
                Timber.i("Moved to World of Warcraft: Forever ${result.version}")
                checkFiles()
                dependencies = null              // QuestieDB again, into _forever_'s add-ons
                // THE NEW BUILD'S ART, for sure (test55: harvestArt's early returns and the start's finished run left none): the old
                // run forgotten and its interiors bake stopped, the screen's art flags reset, the harvest started whatever they said
                withContext(Dispatchers.IO) { com.jrees.wowcompanion.ArtHarvest.restart(context) }
                artReady = false; artFailed = null; isHarvesting = false
                harvestArt(retry = true, force = true)
                true
            }
            is WowClientDownloader.Switch.NoAnswer -> {
                errorMessage = "The beta has closed. DS Forever moves you to World of Warcraft: Forever as soon as Blizzard's servers " +
                    "answer: check the internet connection, then open DS Forever again. Nothing was changed."
                false
            }
            WowClientDownloader.Switch.NotDue -> false
        }
    }

    switchFn = { switchIfDue() }

    // the art starts BY ITSELF as soon as the game folder is usable (and re-checks silently at every start: nothing pending = Ready)
    LaunchedEffect(gamePath, files.dataExists, files.buildInfoExists, files.hasStorageAccess, files.isWrongGame) { harvestArt() }
    // 2026-11-07 (the user: "now its stuck on 'Checking the game art'"): a run said Ready but a before-Play step is still pending -
    // nothing would start it again, so the screen sat. Named in the log, and the check runs again (at most once a minute: never a loop)
    LaunchedEffect(artRecheckN) {
        if (artRecheckN == 0 || artReady || isHarvesting || artFailed != null) return@LaunchedEffect
        if (System.currentTimeMillis() - artRecheckAt < 60_000L) return@LaunchedEffect
        artRecheckAt = System.currentTimeMillis()
        val left = runCatching { com.jrees.wowcompanion.ArtHarvest.pending(context, beforePlay = true).joinToString { it.id } }.getOrDefault("?")
        val line = "art: ready, but before Play still pending: $left; checking again"
        android.util.Log.i("WCSETUP", line); com.jrees.wowcompanion.SetupBridge.log?.invoke(line)   // = setupLog (declared below)
        harvestArt(retry = true)
    }

    // RIGHT AFTER THE ART CHECK: the dependency add-ons (QuestieDB from its own GitHub releases; the user's approval 2026-10-12).
    // Background, once per launcher run; it never blocks Play and says what it did on the top screen
    LaunchedEffect(artReady, files.hasStorageAccess, gamePath) {
        if (!artReady || !files.hasStorageAccess || filesMissing || dependencies != null) return@LaunchedEffect
        dependencies = "QuestieDB: checking for the latest"
        depsRunning = true
        try {
            dependencies = withContext(Dispatchers.IO) {
                runCatching {
                    // Polestar (base install since 2026-11-12, the user: "like questie") follows the player's answer (PolestarGuide,
                    // the companion's own Settings): read it here too
                    com.jrees.wowcompanion.Settings.init(context)
                    // the third-party add-ons (Settings > Add-ons; Polestar, fetched here and moved in on a Yes), applied by the same step
                    com.jrees.wowcompanion.ThirdPartyAddons.init(context)
                    // #556: a package going in (Spoken Quests' 1.5 GB unpack, ~7 min) says how far on the add-ons row meanwhile
                    com.jrees.wowcompanion.DependencyAddons.run(WowClientDownloader.flavorDir(File(gamePath)),
                        File(context.cacheDir, "dsforever"), File(context.filesDir, "dsforever/dependencies.json"),
                        onStep = { step -> com.jrees.wowcompanion.ThirdPartyAddons.backgroundLine(step)?.let { l ->
                            scope.launch(Dispatchers.Main) { if (depsRunning) dependencies = l } } })
                }.getOrElse { "QuestieDB skipped (${it.message})" }
            }.also { depsRunning = false }
        } catch (e: CancellationException) {
            // a key changed mid-check (file access, the folder): free the line so the next run of this effect checks again
            depsRunning = false
            dependencies = null
            throw e
        }
    }

    // 1545: the Add-ons row again after the background step (its init starts the downloads; a package it moved in is in) and a launch
    LaunchedEffect(dependencies, depsRunning, isLaunching) {
        addonsGet = withContext(Dispatchers.IO) { runCatching { com.jrees.wowcompanion.ThirdPartyAddons.getting() }.getOrNull() }
    }

    /** the setup's own log line (WCSETUP), also to the report's log when it is attached */
    fun setupLog(msg: String) {
        android.util.Log.i("WCSETUP", msg)
        com.jrees.wowcompanion.SetupBridge.log?.invoke(msg)
    }

    /**
     * #577 (1.0.37: damaged game files after an unclean stop, every open "CascLib error 1000", no way back but a reinstall): REPAIR, with
     * the game closed. The launcher's part (WowClientDownloader.repairFiles: the build's configs, the client's own files, the CDN
     * indexes), then the game folder's storage checked file by file and each damaged file downloaded again in place (GameRepair). Its
     * result stays on the bottom screen until OK; the art is tried again from a clean open.
     */
    /** [performUpdate], declared below (a repair's end starts the update that waited for it) */
    var updateFn: () -> Unit = {}

    fun performRepair() {
        // never with the game up: the repair writes into the folder the game reads
        val gameUp = com.jrees.wowcompanion.DependencyAddons.gameRunning()
        if (isRepairing || isLaunching || isUpdating || isHarvesting || filesMissing || !files.hasStorageAccess || gameUp) {
            setupLog("repair: refused (busy: launching $isLaunching, updating $isUpdating, art $isHarvesting, game up $gameUp)"); return
        }
        val root = File(gamePath)
        isRepairing = true
        repairStatus = com.jrees.wowcompanion.GameRepair.checkLine(0)
        repairNote = null
        setupLog("repair: starting (${com.jrees.wowcompanion.CascHeal.route(root).name.lowercase()} install, CascLib error ${com.jrees.wowcompanion.GameFiles.damagedErr})")
        scope.launch {
            val status: (String) -> Unit = { msg -> scope.launch(Dispatchers.Main) { if (isRepairing) repairStatus = msg } }
            // #577 review: whatever the repair throws (out of memory on a big folder, ...) is said, and Repair always ends (Play waits
            // for it): never a crash, never a "repairing" left on until the app restarts
            val note = try {
                val (clientFixed, clientWhy, local) = withContext(Dispatchers.IO) {
                    val client = runCatching { WowClientDownloader.repairFiles(root, status) }
                    client.exceptionOrNull()?.let { Timber.w(it, "repair: the game's own files") }
                    val local = runCatching { com.jrees.wowcompanion.GameRepair.run(context, status) }
                    Triple(client.getOrDefault(-1), client.exceptionOrNull()?.message, local)
                }
                local.fold({ com.jrees.wowcompanion.GameRepair.summary(it, clientFixed, clientWhy) },
                    { Timber.e(it, "repair: the game folder's storage"); com.jrees.wowcompanion.GameRepair.couldNotRun(it) })
            } finally {
                isRepairing = false
            }
            setupLog("repair: done: $note")
            repairNote = note
            // the art again, from a clean open: whole, it builds; still damaged, its pop-up (and Repair) comes back under the result.
            // An update that waited for the repair goes first (#577 review): it builds the art again for its build when it is done
            if (updateQueued) updateFn() else harvestArt(retry = true)
        }
    }

    fun performInstall() {
        if (isUpdating || isRepairing) return
        val root = GamePath.installDir()
        if (!StorageUtils.hasStoragePermission(context, root.path)) { StorageUtils.requestManageExternalStoragePermission(context); return }
        val metered = runCatching {
            (context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).isActiveNetworkMetered
        }.getOrDefault(true)
        val refused = com.jrees.wowcompanion.SetupFlow.installRefusal(Environment.getExternalStorageDirectory().usableSpace, metered)
        if (refused != null) { setupLog("install: refused: $refused"); errorMessage = refused; return }
        isUpdating = true
        installStartedAt = System.currentTimeMillis()
        updateStatusText = "Connecting to Blizzard CDN..."
        errorMessage = null
        setupLog("install: starting in ${root.path}")
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    root.mkdirs()
                    WowClientDownloader.install(root, com.jrees.wowcompanion.GameRegion.chosen(context)) { msg ->
                        scope.launch(Dispatchers.Main) { updateStatusText = msg }
                    }
                }
                gamePath = root.absolutePath
                GamePath.save(context, gamePath)
                directChosen = true
                GamePath.saveDirectChosen(context)
                com.jrees.wowcompanion.ArtHarvest.refreshRoot(context)
                installStartedAt = 0L
                versionStatus = null
                if (checkFiles()) checkVersionStatus()
                isUpdating = false
                harvestArt()
                setupLog("install: done")
            } catch (e: Exception) {
                Timber.e(e, "Error installing game")
                installStartedAt = 0L
                // issue 150: the patch check's reason and its tries in the log too (the player's line says what failed in plain words)
                setupLog("install: failed: ${e.javaClass.simpleName}: ${e.message}" + ((e as? WowClientDownloader.PatchServerException)?.let { "; ${it.detail}" } ?: ""))
                if (e.isPermissionDenied()) denyStorageAccess()
                errorMessage = "Install failed: ${e.message}"
                isUpdating = false
            }
        }
    }

    /**
     * A STOP BEFORE ANY FILE MOVED (verifier, 2026-11-17): Stop pressed while the art run was being stopped for the update, or while the
     * update waited in the queue. Nothing was downloaded: the queue emptied, the region before the switch put back, the art started
     * again (the update had stopped it). The stopped build does not start by itself (autoUpdatedFor still holds it)
     */
    fun stopBeforeDownload() {
        val sw = regionSwitch
        regionSwitch = null; updateQueued = false; stopping = false; updateStop.set(false); isUpdating = false; errorMessage = null
        setupLog("update: stopped before the download; nothing changed" + (sw?.let { "; region back to ${it.from ?: "none chosen"}" } ?: ""))
        if (sw != null) com.jrees.wowcompanion.GameRegion.restore(context, sw.from)
        harvestArt(retry = true)
    }

    fun performUpdate() {
        // a Stop pressed before the download began (the art run's stop, the queue) wins: never wiped by the start below
        if (updateStop.get()) { stopBeforeDownload(); return }
        // never silent (the user, 2026-10-28: A on Update did nothing while a background art step ran): go, queue, or say why not
        val gate = com.jrees.wowcompanion.SetupFlow.updateGate(versionStatus != null, isUpdating, isLaunching, isHarvesting, files.hasStorageAccess,
            repairing = isRepairing)
        val line = com.jrees.wowcompanion.SetupFlow.updateGateLine(gate, -1)
        when (gate) {
            com.jrees.wowcompanion.SetupFlow.UpdateGate.GO -> { updateQueued = false; setupLog("update: starting") }
            com.jrees.wowcompanion.SetupFlow.UpdateGate.STOP_ART -> {
                // 2026-11-04: the art is built again for the new build anyway, so the update never waits for it: stopped, then Update
                setupLog("update: stopping the art run first")
                isUpdating = true
                updateStatusText = line
                errorMessage = null
                scope.launch {
                    val stopped = withContext(Dispatchers.IO) { com.jrees.wowcompanion.ArtHarvest.stopForUpdate() }
                    isUpdating = false
                    if (stopped) { isHarvesting = false; artFailed = null; artProgress = 0f }
                    if (updateStop.get()) stopBeforeDownload()       // Stop pressed while the art run ended
                    else if (stopped) performUpdate()
                    else { setupLog("update: the art run is still ending; queued"); updateQueued = true }
                }
                return
            }
            com.jrees.wowcompanion.SetupFlow.UpdateGate.WAIT_LAUNCH, com.jrees.wowcompanion.SetupFlow.UpdateGate.WAIT_REPAIR -> {
                if (!updateQueued) setupLog("update: waiting (${gate.name.lowercase()}): $line")
                updateQueued = true
                return
            }
            com.jrees.wowcompanion.SetupFlow.UpdateGate.BUSY -> { setupLog("update: refused (already updating)"); return }
            else -> { setupLog("update: refused (${gate.name.lowercase()}): $line"); errorMessage = line; return }
        }
        val target = versionStatus ?: return
        isUpdating = true
        stopping = false
        updateStatusText = "Connecting to Blizzard CDN..."
        errorMessage = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    // the screen first (BgThreads, 2026-11-07): the update's downloads and decodes yield to the loading animations
                    com.jrees.wowcompanion.BgThreads.lowered {
                        WowClientDownloader.updateGame(File(gamePath), target, stopped = { updateStop.get() }) { msg ->
                            scope.launch(Dispatchers.Main) { if (!updateStop.get()) updateStatusText = msg }
                        }
                    }
                }
                regionSwitch = null; updateStop.set(false)
                com.jrees.wowcompanion.GameRegion.settle(context)
                checkFiles()
                versionStatus = versionStatus?.copy(isOutdated = false, localVersion = target.remoteVersion)
                isUpdating = false
                // a new game build needs its art built again (it is keyed by the build): start the check now, not at the next app
                // start (13 Oct, 70338 -> 70374: Play stayed on "Game art: checking" until the app was restarted)
                artRebuild = true
                harvestArt(retry = true)
                setupLog("update: done (${target.remoteVersion})")
                // only in Local: in the start-up chooser's route the chooser comes once the checks pass (the user's order, 2026-10-28)
                if (com.jrees.wowcompanion.StartMode.showsLocal(com.jrees.wowcompanion.ModeBridge.route)) launchGame()
            } catch (e: WowClientDownloader.UpdateStopped) {
                // Stop (the user, 2026-11-17): the old install as it was; the region before the switch put back, so the check finds
                // the install's own build again (autoUpdatedFor keeps the stopped build from starting by itself)
                val sw = regionSwitch
                regionSwitch = null; stopping = false; updateStop.set(false); isUpdating = false; errorMessage = null
                setupLog("update: stopped (${target.remoteVersion}); the old install kept" + (sw?.let { "; region back to ${it.from ?: "none chosen"}" } ?: ""))
                if (sw != null) com.jrees.wowcompanion.GameRegion.restore(context, sw.from)
                // the art the update stopped (STOP_ART) starts again, for the install's own build (verifier, 2026-11-17)
                harvestArt(retry = true)
            } catch (e: Exception) {
                regionSwitch = null; stopping = false; updateStop.set(false)
                Timber.e(e, "Error updating game")
                setupLog("update: failed: ${e.message}")
                if (e.isPermissionDenied()) denyStorageAccess()
                errorMessage = "Update failed: ${e.message}"
                isUpdating = false
            }
        }
    }

    updateFn = { performUpdate() }

    // 2026-11-07 (the user: "they cant play without it just start the update and remove the prompt"): an out-of-date game updates by
    // itself, once per new build (a failed one waits for Try again, never a loop)
    var autoUpdatedFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(versionStatus?.isOutdated, versionStatus?.remoteVersion, versionStatus?.remoteBuildConfig) {
        val v = versionStatus ?: return@LaunchedEffect
        // keyed by the build too (regions fix): another region's build can carry the same version name
        val build = "${v.remoteVersion} ${v.remoteBuildConfig}"
        if (!v.isOutdated || autoUpdatedFor == build || isUpdating) return@LaunchedEffect
        autoUpdatedFor = build
        setupLog("update: starting by itself (${v.remoteVersion})")
        performUpdate()
    }

    // A NEW REGION, A NEW CHECK (the user, 2026-11-11: regions fix): regions patch on different days, so the picked region's build is
    // checked at once (and then updated by itself as any new build is); during an update the check waits for its end
    var regionRecheck by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        // a switch made while this screen was gone (the game screen's Menu; verifier, 2026-11-17): its download gets its Stop too
        com.jrees.wowcompanion.GameRegion.pending(context)?.let { sw ->
            setupLog("region: ${sw.to} picked earlier (${sw.by.ifEmpty { "?" }}); its download can be stopped")
            regionSwitch = sw
        }
        val l: (String) -> Unit = { code ->
            // the switch kept on disk (none after a Stop's way back): the FIRST region before it is where Stop goes back to
            val change = com.jrees.wowcompanion.GameRegion.switchFor(context, code)
            scope.launch(Dispatchers.Main) {
                setupLog("region: $code picked; checking its build")
                regionSwitch = change
                // a switch on purpose may start a build that was stopped before (once per build otherwise)
                if (regionSwitch != null) autoUpdatedFor = null
                regionRecheck = true
            }
        }
        com.jrees.wowcompanion.GameRegion.listeners.add(l)
        onDispose { com.jrees.wowcompanion.GameRegion.listeners.remove(l) }
    }
    LaunchedEffect(regionRecheck, isUpdating) {
        if (regionRecheck && !isUpdating) { regionRecheck = false; checkVersionStatus() }
    }

    // the queued Update goes as soon as nothing holds it (an art step's end, a launch's end, a repair's end: #577 review)
    LaunchedEffect(updateQueued, isHarvesting, isLaunching, isRepairing) {
        if (updateQueued && !isHarvesting && !isLaunching && !isRepairing) performUpdate()
    }

    // the auto-launch held back in the chooser's route: it goes when Local is picked (the chooser's card launched at once before, when
    // this screen first came with Local; the same now that the screen is already up)
    var launchOnLocal by remember { mutableStateOf(false) }
    var route by remember { mutableStateOf(com.jrees.wowcompanion.ModeBridge.route) }
    DisposableEffect(Unit) {
        val l: () -> Unit = { route = com.jrees.wowcompanion.ModeBridge.route }
        com.jrees.wowcompanion.ModeBridge.onChange(l)
        onDispose { com.jrees.wowcompanion.ModeBridge.offChange(l) }
    }
    LaunchedEffect(route, launchOnLocal) {
        val picked = com.jrees.wowcompanion.StartMode.showsLocal(route) && com.jrees.wowcompanion.ModeBridge.takePickedLocal()
        if ((launchOnLocal || picked) && com.jrees.wowcompanion.StartMode.showsLocal(route)) {
            launchOnLocal = false
            // a failed update check holds the launch at its prompt (Play anyway launches), never a silent start a build behind
            if (versionStatus?.isOutdated != true && !versionCheckFailed) launchGame()
        }
    }

    LaunchedEffect(gamePath) {
        val ready = checkFiles()
        Timber.i("WoWForeverScreen LaunchedEffect: gamePath=$gamePath, ready=$ready, shouldAutoLaunch=${WoWLauncherState.shouldAutoLaunch}")
        when {
            !ready || !artReady -> {
                WoWLauncherState.shouldAutoLaunch = false
                PluviaApp.events.emit(AndroidEvent.ClearBootingSplash)
                if (ready) {
                    checkVersionStatus()
                    checkAppUpdate()
                }
            }
            !WoWLauncherState.shouldAutoLaunch -> {
                checkVersionStatus()
                checkAppUpdate()
            }
            else -> {
                // the app's update check runs beside the client check; the auto-launch waits for it a few seconds at most (no
                // network = no wait past that). A newer version holds the launch at its pop-up until Update or Later (launchGame)
                val appJob = scope.launch { fetchAppUpdate() }
                fetchVersionStatus()
                withTimeoutOrNull(APP_CHECK_WAIT_MS) { appJob.join() }
                Timber.i("WoWForeverScreen LaunchedEffect: isOutdated=${versionStatus?.isOutdated}")
                WoWLauncherState.shouldAutoLaunch = false
                if (versionStatus?.isOutdated == true || versionCheckFailed) {
                    // out of date: it updates by itself; the check failed: Update check failed, Try again / Play anyway
                    PluviaApp.events.emit(AndroidEvent.ClearBootingSplash)
                } else if (!com.jrees.wowcompanion.StartMode.showsLocal(com.jrees.wowcompanion.ModeBridge.route)) {
                    // the start-up chooser's route (2026-10-28: the checks run before the choice): the launch waits for Local's pick
                    PluviaApp.events.emit(AndroidEvent.ClearBootingSplash)
                    launchOnLocal = true
                } else {
                    launchGame()
                }
            }
        }
    }

    val harvestState = com.jrees.wowcompanion.ArtHarvest.state
    val setupInputs = com.jrees.wowcompanion.SetupFlow.Inputs(
        path = gamePath,
        folderFound = !filesMissing,
        wrongGame = files.isWrongGame,
        product = files.product,
        storage = files.hasStorageAccess,
        loginSaved = loginSaved,
        loginSkipped = loginSkipped,
        firstRun = neverRun && !filesMissing,
        art = when {
            artFailed != null -> com.jrees.wowcompanion.SetupFlow.Art.FAILED
            artReady -> com.jrees.wowcompanion.SetupFlow.Art.READY
            isHarvesting && (harvestState as? com.jrees.wowcompanion.ArtHarvest.State.Running)?.beforePlay == true ->
                com.jrees.wowcompanion.SetupFlow.Art.RUNNING
            else -> com.jrees.wowcompanion.SetupFlow.Art.IDLE
        },
        artPercent = (artProgress * 100).toInt(),
        artRebuild = artRebuild && !artReady,
        progress = run {
            val now = System.currentTimeMillis()
            val running = harvestState as? com.jrees.wowcompanion.ArtHarvest.State.Running
            val artFirst = running?.beforePlay == true && File(gamePath, com.jrees.wowcompanion.DataStaleness.STREAMED).exists()
            if (artFirst && artStartedAt == 0L) artStartedAt = now
            if (!artFirst) artStartedAt = 0L
            when {
                installStartedAt != 0L -> com.jrees.wowcompanion.SetupFlow.times(com.jrees.wowcompanion.SetupFlow.Step.INSTALL, (now - installStartedAt) / 1000.0).let {
                    com.jrees.wowcompanion.SetupFlow.Progress("Installing WoW Forever", updateStatusText, it.first, it.second)
                }
                artFirst -> com.jrees.wowcompanion.SetupFlow.times(com.jrees.wowcompanion.SetupFlow.Step.ART, (now - artStartedAt) / 1000.0, running?.fraction).let {
                    com.jrees.wowcompanion.SetupFlow.Progress("Building game art", running?.what.orEmpty().ifBlank { "Building" }, it.first, it.second)
                }
                else -> null
            }
        },
        installBar = if (installStartedAt != 0L) com.jrees.wowcompanion.SetupFlow.timeBar(com.jrees.wowcompanion.SetupFlow.Step.INSTALL, (System.currentTimeMillis() - installStartedAt) / 1000.0) else null,
        artWhat = (harvestState as? com.jrees.wowcompanion.ArtHarvest.State.Running)?.what.orEmpty(),
        artWhy = artFailed.orEmpty(),
        repairable = artFailed != null && com.jrees.wowcompanion.GameFiles.repairWanted,
        repairNote = repairNote,
        addonsInstalled = addonsInstalled,
        addonsProblem = addonsProblem,
        dependencies = dependencies,
        addonsGet = addonsGet,
        indoor = interiors.label.substringAfter(": "),
        indoorDone = interiors.done,
        client = versionStatus?.let { if (it.isOutdated) "${it.localVersion} (${it.remoteVersion} needed)" else "${it.localVersion} (up to date)" },
        gameOutdated = versionStatus?.takeIf { it.isOutdated }?.remoteVersion,
        updateCheckFailed = versionCheckFailed && !isCheckingVersion,
        appUpdate = appUpdate?.takeIf { !appUpdateLater }?.let { "v${it.version}" },
        appLine = AppUpdater.line(appCheck),
        // the background all-icons step (Track C, test23): ready when its stamp says so, else its count while it runs
        installedExternal = installedExternal,
        artNotice = artNotice,
        // issues #8 / #9: the game folder's Data older than its build (the art's reads say so), on the top screen's checks
        lowSpace = if (!filesMissing && File(gamePath, com.jrees.wowcompanion.DataStaleness.STREAMED).exists())
            com.jrees.wowcompanion.SetupFlow.lowSpaceLine(File(gamePath).usableSpace,
                if (com.jrees.wowcompanion.DirectTest.LOW_SPACE_ALWAYS) Long.MAX_VALUE else com.jrees.wowcompanion.SetupFlow.LOW_SPACE_BYTES) else null,
        staleData = remember { com.jrees.wowcompanion.DataStaleness.init(context); 0 }.let { com.jrees.wowcompanion.DataStaleness.current() },
        iconsLine = com.jrees.wowcompanion.AllIcons.line(com.jrees.wowcompanion.ArtHarvest.state is com.jrees.wowcompanion.ArtHarvest.State.Ready),
        maps = mapsReady,
        updating = isUpdating,
        // while it downloads AND while it waits in the queue (a launch's end, an art run's end): Stop either way (verifier, 2026-11-17)
        regionSwitch = regionSwitch?.let { sw -> com.jrees.wowcompanion.GameRegion.ALL.firstOrNull { it.code == sw.to }?.label }?.takeIf { isUpdating || updateQueued },
        stopping = stopping,
        busy = when {
            isRepairing -> repairStatus
            isUpdating -> updateStatusText
            updateQueued -> com.jrees.wowcompanion.SetupFlow.updateGateLine(
                if (isHarvesting) com.jrees.wowcompanion.SetupFlow.UpdateGate.STOP_ART else com.jrees.wowcompanion.SetupFlow.UpdateGate.WAIT_LAUNCH, -1)
            isDownloadingAppUpdate -> "Downloading the update: ${(appUpdateProgress * 100).toInt()}%"
            isLaunching -> statusText
            else -> null
        },
    )
    SideEffect { com.jrees.wowcompanion.SetupBridge.publish(setupInputs) }

    // the bottom's buttons call into this screen; always the CURRENT composition's functions (filesMissing etc. are per composition)
    val onSetupAction by rememberUpdatedState<(com.jrees.wowcompanion.SetupFlow.Action) -> Unit> { a ->
        when (a) {
            com.jrees.wowcompanion.SetupFlow.Action.CHOOSE_FOLDER -> folderPicker.launch(null)
            com.jrees.wowcompanion.SetupFlow.Action.INSTALL_GAME -> performInstall()
            com.jrees.wowcompanion.SetupFlow.Action.GRANT_STORAGE -> StorageUtils.requestManageExternalStoragePermission(context)
            com.jrees.wowcompanion.SetupFlow.Action.SKIP_LOGIN -> loginSkipped = true
            com.jrees.wowcompanion.SetupFlow.Action.RETRY_ART -> harvestArt(retry = true)
            com.jrees.wowcompanion.SetupFlow.Action.REPAIR_GAME -> performRepair()
            com.jrees.wowcompanion.SetupFlow.Action.REPAIR_OK -> repairNote = null
            com.jrees.wowcompanion.SetupFlow.Action.UPDATE_GAME -> performUpdate()
            com.jrees.wowcompanion.SetupFlow.Action.CHECK_UPDATE_AGAIN -> checkVersionStatus()
            com.jrees.wowcompanion.SetupFlow.Action.STOP_UPDATE -> when (com.jrees.wowcompanion.SetupFlow.stopRoute(regionSwitch != null, isUpdating, updateQueued, stopping)) {
                // queued, nothing running: stopped at once (the queue never starts it afterwards)
                com.jrees.wowcompanion.SetupFlow.StopRoute.NOW -> { setupLog("update: stop pressed (queued)"); stopBeforeDownload() }
                // running (the art run's stop or the download): the flag is read by both, and by performUpdate's start
                com.jrees.wowcompanion.SetupFlow.StopRoute.FLAG -> {
                    setupLog("update: stop pressed")
                    stopping = true; updateStop.set(true); updateStatusText = "Stopping..."
                }
                com.jrees.wowcompanion.SetupFlow.StopRoute.NONE -> Unit
            }
            com.jrees.wowcompanion.SetupFlow.Action.UPDATE_APP -> performAppUpdate()
            com.jrees.wowcompanion.SetupFlow.Action.LATER_APP -> {
                appUpdateLater = true
                if (launchAfterAppChoice) { launchAfterAppChoice = false; launchGame() }
            }
            com.jrees.wowcompanion.SetupFlow.Action.PLAY -> {
                com.jrees.wowcompanion.DeviceTier.init(context)
                // 2026-11-11 (issue #108 cluster): the background art waits for the game to close on EVERY model now (PlayGate),
                // so the notice is for every model too
                // issue #571: a folder that has never run has no art yet: Play goes to its first run (launchGame), never the notice
                if (!neverRun && !artNoticeSeen && com.jrees.wowcompanion.ArtHarvest.backgroundLeft(context)) artNotice = true
                else launchGame()
            }
            com.jrees.wowcompanion.SetupFlow.Action.ART_NOTICE_PLAY -> { artNotice = false; artNoticeSeen = true; launchGame() }
            com.jrees.wowcompanion.SetupFlow.Action.ART_NOTICE_WAIT -> { artNotice = false }
            com.jrees.wowcompanion.SetupFlow.Action.OPEN_APP_SETTINGS -> runCatching {
                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:${context.packageName}")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { Timber.w(it, "app settings") }
            com.jrees.wowcompanion.SetupFlow.Action.RELAUNCH -> launchGame(by = "restart")
            else -> Unit          // the companion's own (the login form, the sign-in pop-ups)
        }
    }
    val onSetupRefresh by rememberUpdatedState { checkFiles() }
    val currentGamePath by rememberUpdatedState { gamePath }
    DisposableEffect(Unit) {
        // "Restart the game to sign in" (M3) is pressed while the game runs, when this screen is gone. TEST4: the top stuck "Starting
        // game" - the old route set shouldAutoLaunch, which this screen consumed the moment it came back, seconds into the old Wine
        // session's teardown (stopEnvironmentComponents), so the new launch raced the old one. Now the restart drives itself: close,
        // WAIT until no Wine process of ours is left (2 s in a row, 30 s max) and this screen is back, then Play; every step logged
        // (WCLOGIN "restart: ..."). Not cleared on dispose (the game screen is up when it is pressed).
        com.jrees.wowcompanion.SetupBridge.restartGame = {
            val log = com.jrees.wowcompanion.SetupBridge.log
            com.jrees.wowcompanion.SetupBridge.restarting = true
            // issue triage 2026-11-11: the old game's signal 9 is ours, not Android's: said so in the report
            com.jrees.wowcompanion.GameLife.closer = "the restart from Settings"
            WoWLauncherState.shouldAutoLaunch = false
            log?.invoke("restart: close requested")
            CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
                // the user's "Both" ruling after test20: past the login screen the game exits by itself first (its own Exit Game:
                // SavedVariables written); at the login screen, in a fight or with no companion: the old close at once
                val gone = kotlinx.coroutines.CompletableDeferred<Boolean>()
                val ce = com.jrees.wowcompanion.LauncherHooks.cleanExit
                if (ce == null) gone.complete(true) else ce("restart") { force -> gone.complete(force) }
                if (gone.await()) PluviaApp.events.emit(AndroidEvent.ForceCloseApp)
                val t0 = System.currentTimeMillis()
                fun secs() = (System.currentTimeMillis() - t0) / 1000
                var clear = 0
                var left = -1
                while (clear < 2 && System.currentTimeMillis() - t0 < 30_000) {
                    delay(1_000)
                    left = withContext(Dispatchers.IO) { runCatching { app.gamenative.utils.WineProcessSnapshotHelper.readFromProc().size }.getOrDefault(-1) }
                    clear = if (left == 0) clear + 1 else 0
                }
                log?.invoke(if (clear >= 2) "restart: old game gone after ${secs()} s" else "restart: old game still running after ${secs()} s ($left processes)")
                while (com.jrees.wowcompanion.SetupBridge.launcherActions == null && System.currentTimeMillis() - t0 < 40_000) delay(250)
                val play = com.jrees.wowcompanion.SetupBridge.launcherActions
                if (play == null) {
                    log?.invoke("restart: failed, the launcher screen did not come back (${secs()} s)")
                    com.jrees.wowcompanion.SetupBridge.restarting = false
                    return@launch
                }
                delay(1_000)                     // the screen's own start checks first
                log?.invoke("restart: launcher back, launching (${secs()} s)")
                play(com.jrees.wowcompanion.SetupFlow.Action.RELAUNCH)
            }
        }
        // the waiting screen's Menu > Exit game, as the restart above: the game's own Exit Game first, the old close when it cannot
        com.jrees.wowcompanion.SetupBridge.exitGame = {
            com.jrees.wowcompanion.GameLife.closer = "Exit game from the menu"     // issue triage 2026-11-11: ours, not Android's
            val close = { CoroutineScope(Dispatchers.Main + SupervisorJob()).launch { PluviaApp.events.emit(AndroidEvent.ForceCloseApp) }; Unit }
            val ce = com.jrees.wowcompanion.LauncherHooks.cleanExit
            if (ce == null) close() else ce("menu") { force -> if (force) close() }
        }
        com.jrees.wowcompanion.SetupBridge.launcherActions = { a -> scope.launch(Dispatchers.Main) { onSetupAction(a) } }
        // the Menu's region card: does that region's build differ from this install's (one small fetch; the card's thread)
        com.jrees.wowcompanion.SetupBridge.regionCheck = { code -> WowClientDownloader.regionNeedsDownload(File(currentGamePath()), code) }
        com.jrees.wowcompanion.SetupBridge.launcherRefresh = { scope.launch(Dispatchers.Main) { onSetupRefresh() } }
        // the pad belongs to the bottom screen's buttons while this screen is up (the top shows checks only)
        // the start-up chooser's panel first while it shows (it is composed over this screen's checks since 2026-10-28), then the
        // setup's buttons: one route (StartKeys), the same the bottom window uses when it holds the focus
        val keys: (AndroidEvent.KeyEvent) -> Boolean = { e -> com.jrees.wowcompanion.StartKeys.route(e.event) }
        val motion: (AndroidEvent.MotionEvent) -> Boolean = { e -> e.event?.let { com.jrees.wowcompanion.StartKeys.motion(it) } == true }
        PluviaApp.events.on<AndroidEvent.KeyEvent, Boolean>(keys)
        PluviaApp.events.on<AndroidEvent.MotionEvent, Boolean>(motion)
        onDispose {
            PluviaApp.events.off<AndroidEvent.KeyEvent, Boolean>(keys)
            PluviaApp.events.off<AndroidEvent.MotionEvent, Boolean>(motion)
            com.jrees.wowcompanion.SetupBridge.launcherActions = null
            com.jrees.wowcompanion.SetupBridge.launcherRefresh = null
            // the game screen's Menu asks too while the game runs (this screen is gone then): the same install, its path kept
            com.jrees.wowcompanion.SetupBridge.regionCheck = WowClientDownloader.keptRegionCheck(currentGamePath())
        }
    }

    // THE TOP SCREEN (the user, 2026-10-28): the loading reveal behind the checks, in one framed box centred on the screen, the game's
    // own look ("formal instead of like AI"); the problem report at the box's foot. The companion draws it (LoadingTopView: the kit,
    // the fonts, the scene shared with the bottom screen); the checks reach it through SetupBridge (published above)
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { com.jrees.wowcompanion.LoadingTopView(it) },
        update = { it.error = errorMessage },
        modifier = Modifier.fillMaxSize(),
    )

}

private const val SEED_RUN = "seed"
private const val SEED_WAIT_MS = 300_000L
private const val SEED_SETTLE_MS = 5_000L

object GamePath {
    private const val PREFS = "wow_forever"
    private const val KEY_GAME_PATH = "game_path"

    private val defaultPath = File(Environment.getExternalStorageDirectory(), "WoW Forever")

    data class Status(
        val exeExists: Boolean = false,
        val dataExists: Boolean = false,
        val buildInfoExists: Boolean = false,
        val product: String = "",
        val hasStorageAccess: Boolean = true,
    ) {
        val isWrongGame get() = buildInfoExists && product.isNotBlank() && WowProduct.forCode(product) == null
        val isReady get() = exeExists && dataExists && buildInfoExists && hasStorageAccess && !isWrongGame
    }

    fun status(context: Context, path: String): Status {
        val root = File(path)
        return Status(
            exeExists = WowClientDownloader.exe(root).exists(),
            dataExists = File(root, "Data").listFiles()?.isNotEmpty() == true,
            buildInfoExists = File(root, BUILD_INFO).isFile,
            product = productOf(root).orEmpty(),
            hasStorageAccess = StorageUtils.hasStoragePermission(context, path),
        )
    }

    fun load(context: Context): String {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_GAME_PATH, null)?.let(::File)
        val usable = listOfNotNull(saved, defaultPath).firstOrNull { WowProduct.forCode(productOf(it)) != null }
        return (usable ?: saved ?: defaultPath).absolutePath
    }

    /** where a direct install goes */
    fun installDir(): File = if (com.jrees.wowcompanion.DirectTest.ON)
        File(Environment.getExternalStorageDirectory(), com.jrees.wowcompanion.DirectTest.FOLDER) else defaultPath

    private const val KEY_DIRECT_CHOSEN = "direct_test_chosen5"
    fun directChosen(context: Context) = !com.jrees.wowcompanion.DirectTest.ON ||
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DIRECT_CHOSEN, false)
    fun saveDirectChosen(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_DIRECT_CHOSEN, true).apply()
    }

    fun save(context: Context, path: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_GAME_PATH, path).apply()
    }

    fun isReady(context: Context, path: String = load(context)): Boolean =
        path.isNotEmpty() && status(context, path).let { it.isReady && WowProduct.forCode(it.product) != null }

    fun findGameRoot(picked: File): File? =
        sequenceOf(picked, picked.parentFile, File(picked, "WoW Forever"), File(picked, "World of Warcraft"))
            .filterNotNull()
            .firstOrNull { File(it, BUILD_INFO).isFile }

    private fun productOf(root: File) = WowClientDownloader.readBuildInfo(File(root, BUILD_INFO))?.get("Product")
}

private class StorageAccessDeniedException(cause: Throwable) : Exception(cause)

private fun Throwable.isPermissionDenied() =
    message?.let { "EPERM" in it || "Operation not permitted" in it } == true

private const val DEFAULT_DRIVER = "Turnip-WoW-scheduler-test"
private const val ADRENO_8XX_DRIVER = "Turnip-V32-RP6sched"
/** the Wrapper's word for the phone's own Vulkan driver (DefaultVersion.WRAPPER): XServerScreen then skips adrenotools */
private const val SYSTEM_DRIVER = "System"
/** the generic Adreno 7xx profile's label (GpuProfile.generic) */
private const val GENERIC_LABEL = "Adreno 7xx"
private const val PROTON_VERSION = "proton-11.0-90624-arm64ec"
private const val DXVK_VERSION = "2.4.1-wow-aarch64-test"

private data class GpuProfile(val driver: String, val tuDebug: String, val screenSize: String, val label: String, val edition: String,
                              val adreno7xx: Boolean = false) {
    /** the generic Adreno 7xx profile (its label: a test driver's copy keeps it) */
    val generic: Boolean get() = label == GENERIC_LABEL

    companion object {
        /**
         * THE PANEL'S SHAPE WINS (PR #256, KillgoreAlpha, measured on a Retroid Pocket Nova: "refused: display 1280x960 does not
         * match the game's 1280x720").
         *
         * Every profile below names a 16:9 size, because every Thor is 16:9. On a 4:3 panel the container is then the wrong
         * SHAPE: letterboxed, and TapBridge.gamePoint refused every tap for it. (Since issue 740, 2026-12-21, a tap here is
         * aimed by the game's own screen, so it goes on any panel; streaming by touch still needs the shapes to match.)
         *
         * So the profile keeps its size whenever that already matches the panel's shape (every Thor, and the add-on in
         * swapped mode), and otherwise takes PluviaApp.getDefaultScreenSize(): the default size for display 0's (DEFAULT_DISPLAY's)
         * shape -- 1280x960 for 4:3 (the Nova), 1280x800 for 16:10, else 16:9 -- read once and cached for the whole process. That
         * is the display TapBridge taps (`input -d 0`), not necessarily "the display the game will be on" (the PR's comment).
         * With Swap screens on a non-Thor the container's shape therefore follows display 0, not the screen the game is moved to.
         * The rule itself: [PanelFit].
         */
        fun detect(context: Context): GpuProfile =
            profileFor(context).let { p ->
                val panel = containerPanel(context)
                val fit = PanelFit.fit(p.screenSize, panel)
                if (fit != p.screenSize) Timber.i("Container screen size %s does not fit the panel: using %s", p.screenSize, fit)
                p.copy(screenSize = fit)
            }

        // issues 646 / 639 (the owner's ruling 2026-12-01): the pick itself is GpuProfilePick (pure, tested); the reads are the same
        // ones as before, evaluated in the same order (8xx, then Lite), plus the renderer's Adreno model for the generic 7xx profile
        private fun profileFor(context: Context): GpuProfile {
            val adreno8xx = isAdreno8xxDevice(context)
            val lite = !adreno8xx && isThorLite(context)
            val renderer = if (adreno8xx || lite) null else runCatching { GPUInformation.getRenderer(context) }.getOrNull()
            val kind = GpuProfilePick.kind(adreno8xx, lite, renderer, Build.MANUFACTURER)
            val p = when (kind) {
                GpuProfilePick.Kind.ADRENO_8XX ->
                    GpuProfile(ADRENO_8XX_DRIVER, "noconform,sysmem", "1280x720", "Adreno 8xx", "Snapdragon 8 Elite / Adreno 8xx")
                // 1.0.17 (the user: "there are 4 different versions of the ayn thor"; pick "Add a Lite profile now"): the Thor Lite's
                // Snapdragon 865 / Adreno 650 got the Adreno 740's 1080p. Turnip drives the a6xx family; 720p, conservative. UNTESTED on a Lite
                GpuProfilePick.Kind.THOR_LITE ->
                    GpuProfile(DEFAULT_DRIVER, "noconform", "1280x720", "Adreno 650", "Thor Lite: Snapdragon 865 / Adreno 650 (untested)")
                // issues 646 / 639: a non-Thor Adreno 7xx other than the 740 (the Retroid Pocket Duo's 722): the phone's own Vulkan
                // driver through the Wrapper (adrenotools skipped: SYSTEM_DRIVER), 720p, conservative. UNTESTED: the player tests it
                GpuProfilePick.Kind.ADRENO_7XX_SYSTEM ->
                    GpuProfile(SYSTEM_DRIVER, "noconform", "1280x720", "Adreno 7xx", GpuProfilePick.genericEdition(renderer))
                GpuProfilePick.Kind.ADRENO_740 ->
                    GpuProfile(DEFAULT_DRIVER, "noconform", "1920x1080", "Adreno 740", "Snapdragon 8 Series / Adreno 740")
            }
            Timber.i("GPU profile: %s (%s; driver %s; renderer %s)", p.label, kind, p.driver, renderer ?: "not read")
            // an Adreno 7xx by the renderer (the 740 Thors, the Duo's 722): DD-Turnip's offer (GraphicsDriver.profileA7xx)
            return p.copy(adreno7xx = GpuProfilePick.isAdreno7xx(renderer))
        }

        private fun isThorLite(context: Context): Boolean =
            runCatching { GPUInformation.isAdreno6xx(context) }.getOrDefault(false) || com.jrees.wowcompanion.DeviceTier.isLite()

        private fun isAdreno8xxDevice(context: Context): Boolean {
            if (GPUInformation.isAdreno8Elite(context)) return true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val soc = Build.SOC_MODEL
                if (soc.contains("SM8750", ignoreCase = true) || soc.contains("SM8850", ignoreCase = true)) return true
            }
            return Build.HARDWARE.contains("sun", ignoreCase = true)
        }
    }
}

private fun prepareLaunch(context: Context, gameRoot: File, detected: GpuProfile, onStatus: (String) -> Unit): String {
    // FOREVER SMART GRAPHICS (the user, 2026-12-03: "the render size should not be affected by the smart graphics at all, only the
    // frame limit when smart mode is on"): in the game's AddOns and switched on, with smart mode on for this start = DS Forever's frame
    // limit steps aside (SmartGraphics.limitAside); Render size and low-memory graphics apply. Decided once, before any of them
    runCatching { com.jrees.wowcompanion.SmartGraphics.atLaunch(WowClientDownloader.flavorDir(gameRoot)) }
        .onFailure {
            com.jrees.wowcompanion.SmartGraphics.launched = false; com.jrees.wowcompanion.SmartGraphics.limitLaunched = false
            com.jrees.wowcompanion.SmartGraphics.lowMemLaunched = false; Timber.w(it, "Smart Graphics: not read")
        }
    val profile = withRenderSize(context, detected)
    installBundledComponents(context, onStatus)
    // 2026-11-23: Settings > General > Graphics driver (Recommended = the profile's own driver, exactly as before; a test driver only
    // on the profiles that take one), logged as REQUESTED; the watch below logs what the game's processes really LOADED
    val (gpu, driverLaunch) = withDriverChoice(context, profile, onStatus)
    // b-dxvk-load-crash: the last run's DXVK log is kept (DXVK truncates it at start: a restart after a crash would erase it)
    runCatching { com.jrees.wowcompanion.DxvkLogs.rotate(com.jrees.wowcompanion.DxvkLogs.dir(context.dataDir)) }
    runCatching { com.jrees.wowcompanion.DxvkLogs.cacheDir(context.dataDir).mkdirs() }       // issue #12: DXVK's state cache

    check(File(gameRoot, BUILD_INFO).exists()) { "Missing $BUILD_INFO in $gameRoot. Copy it from your WoW install." }
    // the beta is over: Play itself moves the folder to the launch client first (when the screen's check could not: it goes on from
    // where the last one stopped). No answer from Blizzard = the folder as it is; a stop part-way is said and Play stops
    try {
        WowClientDownloader.switchToLaunch(gameRoot, onStatus)
    } catch (e: Exception) {
        if (e.isPermissionDenied()) throw StorageAccessDeniedException(e)
        throw IllegalStateException("Moving to World of Warcraft: Forever stopped (${e.message}). Play again to go on.", e)
    }
    // launch support: the client this folder runs (the beta or the launch client, from its .build.info), for every path below
    val choice = WowProduct.choose(gameRoot)
    val product = choice?.product ?: WowProduct.of(gameRoot)
    // bug 2026-11-20: this start's game-account states, logged with the sign-in route once it is known (GameAccountDiag)
    var accountPlay: com.jrees.wowcompanion.GameAccountDiag.Play? = null
    try {
        // 2026-11-07: the player's region (the login prompt's Region row) is the portal the game signs in to
        com.jrees.wowcompanion.DeviceTier.init(context); com.jrees.wowcompanion.Settings.init(context)
        // Low-memory graphics (Settings > System; on by default for the 8 / 12 GB Thors): the smaller textures in Config.wtf
        // Game account (Settings > General, #47): "Ask each time" clears the game's remembered game account so its own picker shows;
        // the log names the keys cleared, never a value (a value is an account name)
        // #305 (the user's pick 2026-11-16: "force the game to fill the top screen at EVERY start"): gxMaximize 1 and gxWindowedResolution
        // the size of the screen the game shows on, at every start
        val screen = gameScreenSize(context)
        Timber.i("Config.wtf: the game's window fills its screen (gxMaximize 1, gxWindowedResolution %s)", screen ?: "1920x1080: size unread")
        // A (the user's ruling 2026-11-20): the game account the game itself marked after the last login, learned BEFORE anything is
        // written (both routes: saved login and Browser login), kept as a label in the app's private settings; never logged.
        // 2026-11-23: only a mark the game wrote ANEW replaces the pick (GameAccountHandover.markIsNew), so a stale one never undoes a
        // pick learned from the game's list on Browser login
        val learned = com.jrees.wowcompanion.GameConfigWtf.accountPickIn(gameRoot, product)
        val pickBefore = com.jrees.wowcompanion.Settings.gameAccountPick
        val markNew = com.jrees.wowcompanion.GameAccountHandover.markIsNew(learned)
        // bug 2026-11-20 (test 1513): the file's account keys as the game left them, before any write (states and counts only)
        val shapeBefore = com.jrees.wowcompanion.GameAccountDiag.shape(com.jrees.wowcompanion.GameAccountDiag.configWtf(gameRoot, product))
        if (learned != null && markNew && learned != pickBefore) com.jrees.wowcompanion.GameAccountHandover.remember(learned)
        val ask = com.jrees.wowcompanion.Settings.gameAccountAsk
        val pick = com.jrees.wowcompanion.Settings.gameAccountPick
        // feat/recommended-settings (the user's pick 2026-12-06, "Add the write path"): Use recommended settings' FidelityFX (the game's
        // ResampleQuality 3) or its Undo, written here with the game closed, then taken
        val resampleAsk = com.jrees.wowcompanion.Settings.resampleAsk
        val accountKeys = com.jrees.wowcompanion.GameConfigWtf.ensure(gameRoot, product, choice?.row,
            com.jrees.wowcompanion.GameRegion.chosen(context), lowMemory = com.jrees.wowcompanion.Settings.lowMemGraphics,
            askAccount = ask, screen = screen,
            // test build 1489 (#56): on the 8 GB Thors Low-memory graphics also lowers view distance, particles, spells and shadows;
            // #56 G2 (the user's approval 2026-11-19): on the 12 GB Pro too (DeviceTier.lowMemCuts)
            // A: NO "!" written any more (the user's pick 2026-11-20 with "Controller picks the row"): the mark only serves a typed login
            // with a saved login name, and a list the game did not write may be what broke logins with BLZ51914400 (the fork's #62).
            // The pick is still LEARNED above from a mark the game wrote itself; Ask each time still clears a marked list
            // Smart Graphics (2026-12-03): low-memory graphics apply as if it were not there (SmartGraphics.lowMemAside: false)
            accountPick = null, graphicsAside = com.jrees.wowcompanion.SmartGraphics.lowMemLaunched == true,
            lowMemory8 = com.jrees.wowcompanion.DeviceTier.lowMemCuts(), resample = resampleAsk,
            // issue 566 (the user's pick 2026-12-09, "Option, default ON"): the unit tooltip under the reticle
            reticleTooltip = com.jrees.wowcompanion.Settings.reticleTooltip)
        if (resampleAsk != null) {
            com.jrees.wowcompanion.Settings.resampleTaken(resampleAsk)
            Timber.i("Config.wtf: resample quality %s (the recommended settings)",
                if (resampleAsk == com.jrees.wowcompanion.GameConfigWtf.Resample.FSR) "FidelityFX (ResampleQuality 3)" else "back as it was (Undo)")
        }
        val learnedState = com.jrees.wowcompanion.GameAccountDiag.learned(learned, pickBefore, markNew)
        val learnedWord = learnedState.word
        accountPlay = com.jrees.wowcompanion.GameAccountDiag.Play(ask, pick != null, learnedState, shapeBefore, !ask && accountKeys.isNotEmpty())
        if (ask) {
            Timber.i("Config.wtf game account: ask each time; cleared %s; pick %s (learned: %s)", accountKeys.joinToString(" ").ifEmpty { "nothing (no remembered choice)" },
                if (pick != null) "set" else "unset", learnedWord)
        } else {
            Timber.i("Config.wtf game account: remembered; pick %s (learned: %s); %s", if (pick != null) "set" else "unset", learnedWord,
                if (accountKeys.isEmpty()) "accountList unchanged" else "accountList marked")
        }
    } catch (e: Exception) {
        if (e.isPermissionDenied()) throw StorageAccessDeniedException(e)
        throw e
    }

    var arm64Exe = product.exe(gameRoot)
    // DS Forever fork: never a credential file; one left by WoW Forever (same game folder) or an old saved login is deleted
    BattleNetSignIn.removeLoginFile(gameRoot)
    BattleNetSignIn.forget(context)
    // DS Forever S5: its add-on set and Config.wtf keys, from its own bundle (the old app's root setup, now in-process)
    onStatus(com.jrees.wowcompanion.LauncherSetup.run(context, File(gameRoot, product.flavorDir)))
    if (!arm64Exe.exists()) {
        try {
            WowClientDownloader.download(gameRoot, com.jrees.wowcompanion.GameRegion.chosen(context), onStatus)
        } catch (e: Exception) {
            if (!product.exe(gameRoot).exists()) throw IllegalStateException("Couldn't download ${product.exeName}: ${e.message}", e)
            Timber.w(e, "Client update check failed, launching the existing ${product.exeName}")
        }
        arm64Exe = product.exe(gameRoot)          // as the download named it on disk
    }

    onStatus("Configuring ${gpu.label} container...")
    val containerManager = ContainerManager(context)
    // DS Forever: the native sign-in (the user's "(a) Private folder"): Wine's G: is a private shadow of the game folder holding this
    // run's login.txt (deleted on the client's read). If the shadow fails, the shared folder WITHOUT a login file (no fallback)
    // Browser login (the user, 2026-11-18: upstream v2.4.5's, opt-in): latched for this start; then the shadow holds NO login.txt and
    // the helper signs the game in with a Battle.net session from Blizzard's own page (BattleNetBrowserLogin, XServerScreen)
    val browser = app.gamenative.ui.screen.wow.auth.BattleNetBrowserLogin.beginRun(context, com.jrees.wowcompanion.SetupBridge.seeding)
    Timber.i("Sign-in this start: %s", if (browser) "browser login (no login.txt)" else "saved login")
    val wineRoot = com.jrees.wowcompanion.NativeLogin.prepare(context, gameRoot, product.flavorDir, browser) ?: gameRoot
    // bug 2026-11-20: the "Game account:" line (logcat, the report's log, login.log, the report); never a label
    accountPlay?.let { play ->
        com.jrees.wowcompanion.GameAccountDiag.record(play, when {
            browser -> com.jrees.wowcompanion.GameAccountDiag.Route.BROWSER
            com.jrees.wowcompanion.NativeLogin.active -> com.jrees.wowcompanion.GameAccountDiag.Route.SAVED_LOGIN
            else -> com.jrees.wowcompanion.GameAccountDiag.Route.OWN_SCREEN
        })
    }
    // fix/duo-vmem-budget (test builds): this session's memory lines in <flavor>/Logs/LastSession/mem.txt (the last one -> mem.prev.txt)
    runCatching { com.jrees.wowcompanion.GameMemLog.newSession(File(gameRoot, product.flavorDir)) }.onFailure { Timber.w(it, "mem.txt: not started") }
    // #56 G1 + G3 (the user's approval 2026-11-19): our container's own video memory cap and BCn mode (GameVideoMemory), never a game CVar
    val gfx = videoMemoryChoice(context, gpu)
    // issue 715: this driver build's own shader cache folder (MESA_SHADER_CACHE_DIR), the old shared one cleared once, a folder a Mesa
    // disk-cache abort marked cleared now (ShaderCache)
    val shaderDir = shaderCacheDir(context, gpu)
    // THE NEW PROTON (LabWine, test builds, Off by default): GameNative's Proton in its OWN container, unpacked from this APK on its first
    // start; it cannot be unpacked, or its last starts never reached the world = this start runs our own Proton and container, as always
    val W = com.jrees.wowcompanion.LabWine
    val lab = W.begin(context) && installLabWine(context, onStatus)
    var wine = W.pick(lab, CONTAINER_ID, CONTAINER_NAME, "$PROTON_VERSION-1", PROTON_VERSION, "$PROTON_VERSION.wcp")
    // DXVK 3.2.1 (LabDxvk, test builds, Off by default): unpacked beside ours on its first start; else ours, as always
    val D = com.jrees.wowcompanion.LabDxvk
    val labDxvk = D.begin(context) && installDxvk(context, D.VERSION, D.ASSET, onStatus)
    D.started(labDxvk)
    val dxvk = D.version(labDxvk, DXVK_VERSION)
    if (D.offered(context)) { Timber.i("%s", D.line(dxvk)); com.jrees.wowcompanion.DiagLog.event("graphics", D.line(dxvk)) }
    fun configFor() = containerConfig(wineRoot, gpu, "G:\\${product.flavorDir}\\${arm64Exe.name}", gfx, shaderDir, wine, dxvk)
    fun makeContainer() {
        val config = configFor()
        val container = containerManager.getContainerById(wine.containerId)
        if (container == null) {
            onStatus(if (wine.lab) "Setting up the new Proton (first start only)..." else "Creating prefix environment (first boot)...")
            containerManager.createContainer(wine.containerId, config)
        } else {
            container.loadData(config)
            container.saveData()
        }
    }
    // the new Proton's container cannot be made (test 1705: every Play failed, and its switch was only in the game): off, and this same
    // start goes on with our own Proton and container
    if (wine.lab) {
        val made = runCatching { makeContainer() }.onFailure { Timber.w(it, "New Proton: its container") }.isSuccess && containerManager.hasContainer(wine.containerId)
        if (!made) { W.giveUp("its container could not be made"); wine = W.pick(false, CONTAINER_ID, CONTAINER_NAME, "$PROTON_VERSION-1", PROTON_VERSION, "$PROTON_VERSION.wcp") }
    }
    if (!wine.lab) makeContainer()
    W.started(wine)
    if (W.offered(context)) { Timber.i("%s", W.line(wine)); com.jrees.wowcompanion.DiagLog.event("graphics", W.line(wine)) }
    check(containerManager.hasContainer(wine.containerId)) { "Container creation failed. Check system storage and logs." }
    // Frame generation (board f-frame-gen): Settings' values with the player's own Lossless.dll; Off = armed false, nothing else
    com.jrees.wowcompanion.FrameGen.init(context)
    containerManager.getContainerById(wine.containerId)?.let { app.gamenative.utils.LsfgVkManager.applyDsForever(it); it.saveData() }
    // which Vulkan driver the game's own processes map (diagnostics only: /proc/<pid>/maps of our uid's processes, a few looks, then none)
    com.jrees.wowcompanion.GraphicsDriver.watch(driverLaunch, context.filesDir, keep = { com.jrees.wowcompanion.Settings.graphicsDriverRan = it },
        forMs = 300_000L, defaultState = { com.jrees.wowcompanion.Settings.graphicsDriverDefaultState = it })
    if (gpu.generic) perfStart(gpu, gfx)
    return wine.containerId
}

/**
 * the generic Adreno 7xx profile's start lines (PerfDiag, the owner 2026-12-01): one line per choice this start made, into WCMEM and
 * mem.log, kept for the problem report. Never called on any other profile.
 */
private fun perfStart(gpu: GpuProfile, gfx: VideoMemoryChoice) = runCatching {
    val S = com.jrees.wowcompanion.Settings
    val tier = com.jrees.wowcompanion.DeviceTier
    // the phone's own driver: Vulkan's own answer (VulkanBcProbe, fix/duo-city-memory), the GLES hint (GlesBcProbe) only when Vulkan
    // could not be read; a Turnip test driver samples BC itself (its BCn mode says "native")
    val bcHint = if (gpu.driver == SYSTEM_DRIVER) (gfx.vk?.let { com.jrees.wowcompanion.GameVideoMemory.vkBcWords(it) } ?: GlesBcProbe.hint())
        else "Turnip exposes it (the test driver: ${gpu.driver})"
    com.jrees.wowcompanion.PerfDiag.start(com.jrees.wowcompanion.PerfDiag.startLines(
        profile = gpu.edition, driver = gpu.driver, bcHint = bcHint, bcn = gfx.bcn,
        renderLines = com.jrees.wowcompanion.RenderSize.launched ?: S.renderSize, renderPicked = S.renderSizePicked, screen = gpu.screenSize,
        fpsLimit = com.jrees.wowcompanion.FrameGen.fpsLimit, light8 = runCatching { tier.light8() }.getOrDefault(false),
        lowMemGraphics = S.lowMemGraphics, lighterSetting = S.lighterMode, pageOut = S.pageOut, totalMb = tier.totalMb))
}.onFailure { Timber.w(it, "perf start lines") }

/**
 * RENDER SIZE (Settings > Performance; the user's rulings 2026-11-27 on PR 615, based on a pull request by RenaeTheRaven): this start's
 * container screen size is the setting's ([com.jrees.wowcompanion.RenderSize]: 720p by default on every device, a player's own pick
 * kept), still fitted to the panel's shape ([PanelFit.renderScreen]). Read at every Play, so a pick applies from the next game start.
 * Nothing of the game's is written for it (Config.wtf's keys are the ones written before: gxMaximize 1, gxWindowedResolution = the
 * panel's size); the X surface follows the screen size (XServerView.fitSurfaceToScreen).
 */
private fun withRenderSize(context: Context, p: GpuProfile): GpuProfile {
    // Forever Smart Graphics never affects it (the user, 2026-12-03: "the render size should not be affected by the smart graphics at
    // all"; SmartGraphics.renderAside): the add-on's own RenderScale works inside this size
    com.jrees.wowcompanion.Settings.init(context)
    val lines = com.jrees.wowcompanion.Settings.renderSize
    val panel = containerPanel(context)
    val screen = PanelFit.renderScreen(lines, panel)
    com.jrees.wowcompanion.RenderSize.launched = lines
    Timber.i("Render size %s (%s): container screen %s (profile %s)", com.jrees.wowcompanion.RenderSize.label(lines),
        if (com.jrees.wowcompanion.Settings.renderSizePicked) "the player's pick" else "the default", screen, p.screenSize)
    return p.copy(screenSize = screen)
}

/**
 * THE LAUNCH'S GRAPHICS DRIVER (the user, 2026-11-23: an opt-in test driver, the default unchanged): Recommended = [profile] as it is
 * (its own driver, the same container config as before); a test choice on a profile that takes one = that driver's folder, unpacked
 * first if needed ([installTestDriver]); a test choice that cannot be used = the recommended driver, with the reason logged.
 */
private fun withDriverChoice(context: Context, profile: GpuProfile, onStatus: (String) -> Unit):
    Pair<GpuProfile, com.jrees.wowcompanion.GraphicsDriver.Launch> {
    val G = com.jrees.wowcompanion.GraphicsDriver
    com.jrees.wowcompanion.Settings.init(context)
    // 1561: a start by default that never confirmed DD-Turnip loaded (the game or the app closed first) counts as failed: the phone's
    // driver from this start on, unless the player picks DD-Turnip
    if (com.jrees.wowcompanion.Settings.graphicsDriverDefaultState == G.DEFAULT_TRYING)
        com.jrees.wowcompanion.Settings.graphicsDriverDefaultState = G.DEFAULT_FAILED
    val choice = com.jrees.wowcompanion.Settings.graphicsDriver
    val byDefault = !com.jrees.wowcompanion.Settings.graphicsDriverPicked && G.duoDefault &&
        choice == com.jrees.wowcompanion.GraphicsDriver.Choice.DD_TURNIP
    // 2026-12-01: the generic Adreno 7xx profile takes the test driver too (an opt-in experiment there: Mesa 26.3.1 lists the 722)
    val takes = profile.driver == DEFAULT_DRIVER || profile.generic
    // 2026-12-02: an Adreno 7xx-only driver (DD-Turnip) is never unpacked or used on another GPU
    val fits = !choice.a7xxOnly || profile.adreno7xx
    val installed = choice.folder != null && takes && fits && choice.asset in G.assets && installTestDriver(context, choice, onStatus)
    val pick = G.pick(choice, profile.driver, takes, installed, profile.adreno7xx)
    // DD-Turnip on the generic Adreno 7xx profile (the Duo): TU_DEBUG gets sysmem, as DroidDeck runs it there; every other start: the profile's
    val tu = if (pick.driver == choice.folder) G.tuDebug(choice, profile.tuDebug, profile.generic) else profile.tuDebug
    val launch = G.markLaunched(choice, pick.driver, pick.note, tuDebug = tu, byDefault = byDefault)
    if (byDefault) com.jrees.wowcompanion.Settings.graphicsDriverDefaultState = G.DEFAULT_TRYING
    Timber.i("%s", G.requestLine(launch))
    return (if (pick.driver == profile.driver && tu == profile.tuDebug) profile else profile.copy(driver = pick.driver, tuDebug = tu)) to launch
}

/**
 * a test driver's folder ready: its meta.json names it and its library is there. Unpacked from its zip when not, into "<folder>.part"
 * first and renamed after the checks, so a stopped unpack never leaves a folder that looks installed (installDriver never unpacks a
 * folder that has its meta.json again). The recommended drivers keep [installDriver], unchanged.
 */
private fun installTestDriver(context: Context, choice: com.jrees.wowcompanion.GraphicsDriver.Choice, onStatus: (String) -> Unit): Boolean {
    val folder = choice.folder ?: return false
    val asset = choice.asset ?: return false
    val root = File(context.filesDir, "contents/adrenotools")
    val dir = File(root, folder)
    fun ready(d: File): Boolean = runCatching {
        val meta = JSONObject(File(d, "meta.json").readText())
        meta.optString("name") == folder && File(d, meta.optString("libraryName").ifEmpty { "-" }).let { it.isFile && it.length() > 0 }
    }.getOrDefault(false)
    if (ready(dir)) return true
    onStatus("Installing the test graphics driver...")
    val part = File(root, "$folder.part")
    part.deleteRecursively(); dir.deleteRecursively()
    part.mkdirs()
    val ok = FileUtils.extractZipFromAssets(context, "bundled_components/$asset", part) && ready(part) && part.renameTo(dir)
    if (!ok) {
        Timber.e("Test graphics driver %s did not unpack from %s", folder, asset)
        part.deleteRecursively()
    }
    return ok && ready(dir)
}

/**
 * #305: the size of the screen the game shows on, landscape ("1920x1080"), from the display's PHYSICAL MODE (stable on the Thor, where
 * getRealSize on display 0 can answer with the bottom screen's: TapBridge.gameDisplay). Display 0 = the Thor's top screen; with Swap
 * screens in use the game's own display (ScreenSwap.gameDisplay, DsForeverScreen's choice). Null = unreadable.
 */
private fun gameScreenSize(context: Context): String? = runCatching {
    val dm = context.getSystemService(android.hardware.display.DisplayManager::class.java) ?: return@runCatching null
    val d = dm.getDisplay(com.jrees.wowcompanion.ScreenSwap.gameDisplay) ?: dm.getDisplay(android.view.Display.DEFAULT_DISPLAY)
    d?.mode?.let { com.jrees.wowcompanion.GameConfigWtf.screenSize(it.physicalWidth, it.physicalHeight) }
}.getOrNull()

/**
 * Issue 595: the panel the container's shape follows (PanelFit.containerPanel): display 0's default size as before, or with Swap
 * screens on a device that is not a Thor the default size for the game's own display (ScreenSwap.gameDisplay, its physical mode)
 */
private fun containerPanel(context: Context): String? {
    val d0 = runCatching { PluviaApp.getDefaultScreenSize() }.getOrNull()
    val id = com.jrees.wowcompanion.ScreenSwap.gameDisplay
    val swapped = if (id == android.view.Display.DEFAULT_DISPLAY) null else runCatching {
        context.getSystemService(android.hardware.display.DisplayManager::class.java)?.getDisplay(id)?.mode
            ?.let { PanelFit.swappedDefaultFor(it.physicalWidth, it.physicalHeight) }
    }.getOrNull()
    val thor = GpuProfilePick.isAyn(Build.MANUFACTURER)
    val panel = PanelFit.containerPanel(d0, swapped, thor)
    if (panel != d0) Timber.i("Container shape: the game's display %d (%s), not display 0's (%s): Swap screens", id, panel, d0)
    return panel
}

/** #56 G1 + G3: this launch's video memory cap and BCn emulation (GameVideoMemory), logged and kept for the WCMEM lines */
private class VideoMemoryChoice(val env: String, val bcn: String, val vk: com.jrees.wowcompanion.GameVideoMemory.VkBc? = null,
                                val quality: String = "high")

private fun videoMemoryChoice(context: Context, gpu: GpuProfile): VideoMemoryChoice {
    val G = com.jrees.wowcompanion.GameVideoMemory
    val tier = com.jrees.wowcompanion.DeviceTier
    val total = tier.totalMb
    val cap = G.capMb(total, runCatching { tier.isLite() }.getOrDefault(false))
    val on = com.jrees.wowcompanion.Settings.vramCap
    // no Adreno read (an unreadable renderer) = the Wrapper's own "auto": BCn emulated only where the driver cannot sample it
    // issues 646 / 639: on the phone's own driver (the generic Adreno 7xx profile) the Wrapper's "auto" (BCn emulated only where that
    // driver cannot sample it); every Turnip profile exactly as before
    // fix/duo-city-memory (the owner 2026-12-02: "on the duo I loaded in to stormwind and the same thing happened. 8 seconds then crash";
    // the Duo's GPU memory 706 -> 1494 MB in about 5 s before its second kill): the phone's own driver is READ now (VulkanBcProbe,
    // the Wrapper's own test), not guessed - "none" when it samples BC, the Wrapper's "auto" when it must emulate; Turnip as before
    val system = gpu.driver == SYSTEM_DRIVER
    val vk = if (system) VulkanBcProbe.answer() else null
    val bcn = G.bcnEmulation(!system && runCatching { GPUInformation.isAdrenoGPU(context) }.getOrDefault(false), system, vk)
    val line = G.line(cap, on, total, bcn)
    Timber.i("Container graphics: %s", line)
    com.jrees.wowcompanion.MemWatch.launchGfx = G.short(cap, on)
    com.jrees.wowcompanion.MemWatch.note("launch: $line")
    // Light 8 (LIGHT8_PLAN.md change 5; the user's answer Q2 2026-11-21): the 8 GB Thors' two DXVK options beside the cap, read live and
    // logged once per launch with the exact DXVK_CONFIG; every other Thor's environment is test build 1516's (G.env(cap, on))
    val test = runCatching { com.jrees.wowcompanion.ThirdPartyAddons.testBuild() }.getOrDefault(false)
    val name = "${Build.MANUFACTURER} ${Build.MODEL}"
    // issue 687 (a 12 GB Thor killed in Thunder Bluff with Android's swap already ~3.5 of 4 GB used before Play): a tight swap at Play
    // brings the 8 GB class's protections for this launch (GameVideoMemory.tightSwap: Light 8's options, the budget cap)
    val (swapT, swapF) = runCatching {
        val mem = File("/proc/meminfo").readLines()
        fun mb(k: String) = mem.firstOrNull { it.startsWith("$k:") }?.split(Regex("\\s+"))?.getOrNull(1)?.toLongOrNull()?.div(1024L) ?: -1L
        mb("SwapTotal") to mb("SwapFree")
    }.getOrDefault(-1L to -1L)
    val swapTight = G.tightSwap(total, swapT, swapF)
    val swapLine = G.swapLine(swapT, swapF, swapTight, on)
    Timber.i("Container graphics: %s", swapLine)
    com.jrees.wowcompanion.MemWatch.note("launch: $swapLine")
    val lite = runCatching { tier.isLite() }.getOrDefault(false)
    // issue 56 (the owner's pick 2026-12-18 "After a memory kill: lighter next launch"): Android's record of a low-memory kill of DS
    // Forever in the last 30 min makes this launch a tight one too (GameVideoMemory.recentLowMemKill), every RAM class, this launch only
    // issue 56 (the owner's pick 2026-12-20 "Kill budget for 8/12 GB"): the same records also say how many kills in the window, so a
    // kill loop steps the budget down once more (GameVideoMemory.killBudgetMb)
    val exits = runCatching {
        if (Build.VERSION.SDK_INT < 30) emptyList() else {
            val am = context.getSystemService(android.app.ActivityManager::class.java)
            am.getHistoricalProcessExitReasons(context.packageName, 0, 10)
                .map { com.jrees.wowcompanion.GameVideoMemory.Exit(it.reason, it.timestamp, it.importance, it.pss) }
        }
    }.getOrDefault(emptyList())
    val killNow = System.currentTimeMillis()
    val killAge = G.recentLowMemKill(exits, killNow)
    val killTight = G.killTight(killAge, total, name)
    val kills = if (killTight) G.recentLowMemKills(exits, killNow) else 0
    val tight = swapTight || killTight
    // issue 56 (the owner's pick 2026-12-18 "12 GB: Light 8 DXVK options"): the 12 GB class gets Light 8's two DXVK options too
    val light8 = runCatching { tier.light8() }.getOrDefault(false) || (tight && on) || G.light8Dxvk12(total, lite, name, on)
    // fix/duo-dxvk-gpl (the owner 2026-12-03 after the Duo's Ironforge kill: "we really need to build a fix for that. its a critical
    // stopper" / "in game settings are probably not going to be a long term fix. you need to get creative and pioneer this"; on 1562 /
    // 1563 its kgsl still climbs 1.37 -> ~2.0 GB at ~20 fps with 50 ms+ hitches): the Retroid Pocket Duo only, test builds, the cap
    // setting on - DXVK's graphics pipeline library off, the state cache kept, in the SAME DXVK_CONFIG (GameVideoMemory.DUO_DXVK)
    val duoDxvk = G.duoDxvk(name, test, on)
    val env = G.env(cap, on, light8, duoDxvk)
    if (light8 || duoDxvk) {
        val l8 = G.dxcfgLine(env, light8)
        Timber.i("Container graphics: %s", l8)
        com.jrees.wowcompanion.MemWatch.note("launch: $l8")
    }
    // fix/duo-vmem-budget (the user's pick 2026-12-02 "Cap the driver's report"): the Wrapper reports a smaller heap and hides
    // VK_EXT_memory_budget, so the game's budget is that size, not the driver's 8-11 GB. Issue 56 (the owner's pick 2026-12-18 "GPU budget
    // cap in releases"): every build now, 2560 MB on the 8 GB Thors, 3072 MB on the 12 GB Thors (the Duo's 1536 stays test-only)
    // issue 56 (the owner's pick 2026-12-20 "Kill budget for 8/12 GB": "Lower the video memory budget after a recent kill so the
    // lighter launch actually does something"): after a recent kill the 8 / 12 GB Thors' budget steps BELOW their own (one kill:
    // 12 GB 2560, 8 GB 2048; two: 12 GB 2048, 8 GB 1792), the cap setting on; the kill line says the budget really used
    val budget = G.budgetAfterKills(G.budgetWithSwap(G.budgetCapMb(total, lite, name, test, on), tight, on, total, lite, name),
        kills, on, total, lite, name)
    G.killLine(killAge, kills, killTight, on, budget, G.budgetWithSwap(G.budgetCapMb(total, lite, name, test, on), swapTight, on, total, lite, name))?.let { k ->
        Timber.i("Container graphics: %s", k)
        com.jrees.wowcompanion.MemWatch.note("launch: $k")
    }
    val budgetLine = G.budgetLine(budget, total, name, test,
        G.budgetWhy(G.budgetClass(total, lite, name, test, on), swapTight && on, killTight && on))
    Timber.i("Container graphics: %s", budgetLine)
    com.jrees.wowcompanion.MemWatch.note("launch: $budgetLine")
    // every choice in the WCMEM lines (issue 56, 12-18): "vcap 3072, vbud 3072, dx8, kill"
    com.jrees.wowcompanion.MemWatch.launchGfx = G.short(cap, on, budget, light8, swapTight, killTight)
    // fix/duo-city-memory: BC emulated on the phone's own driver, 8 GB class, test builds: the emulated textures as 8x8 ASTC (quality low)
    val quality = G.wrapperQuality(system, vk, G.eightGbClass(total, runCatching { tier.isLite() }.getOrDefault(false), name), test)
    if (system) {
        val q = "BCn on the phone's own driver: " + (vk?.let { G.vkBcWords(it) } ?: "Vulkan unreadable") + "; emulation $bcn, " +
            "emulated textures " + (if (quality == "low") "ASTC 8x8 (quality low: 8 GB class, test build)" else "ASTC 4x4 (quality high)")
        Timber.i("Container graphics: %s", q)
        com.jrees.wowcompanion.MemWatch.note("launch: $q")
    }
    return VideoMemoryChoice(G.joinEnv(env, G.budgetEnv(budget)), bcn, vk, quality)
}

/**
 * ISSUE 715 (the user's pick 2026-12-17: "715 shader-cache crash"): the game died 9 s into the world on the default Turnip's own
 * assertion "Mesa cache keys mismatch!" in its shader disk cache, which every driver shared (no MESA_SHADER_CACHE_DIR: the container
 * home's .cache/mesa_shader_cache). Now each driver BUILD has its own folder under <container home>/.cache/dsforever_shader_cache: the
 * driver's folder name plus a hash of its meta.json and library (the phone's own driver: the system's build fingerprint), so a driver
 * change never reads another build's entries. ShaderCache.prepare also clears the old shared folder once and a folder a Mesa disk-cache
 * abort marked at the last game end (GameLife.ended). MESA_SHADER_CACHE_MAX_SIZE (512MB) counts per folder; two folders are kept.
 * Null = the folder could not be made: the game runs with Mesa's default folder, as before.
 */
private fun shaderCacheDir(context: Context, gpu: GpuProfile): String? = runCatching {
    val S = com.jrees.wowcompanion.ShaderCache
    val home = File(ImageFs.find(context).home_path)
    // the container's home is a LINK (imagefs/home/xuser -> xuser-<id>) that ContainerManager.activateContainer deletes and makes again.
    // At the first boot (no container yet) it is not there: making our folder would make home/xuser a real folder, the link could then
    // never be made (File.delete fails on a full folder) and the game would run without its prefix. So no home = Mesa's default this
    // once; the next Play has the link and gets its folder
    if (!home.isDirectory) {
        Timber.i("Container graphics: shader cache: the container's home is not there yet (first boot): Mesa's default folder this time")
        return@runCatching null
    }
    val driverDir = if (gpu.driver == SYSTEM_DRIVER) null else File(context.filesDir, "contents/adrenotools/${gpu.driver}")
    val p = S.prepare(home, S.key(gpu.driver, S.identity(driverDir, Build.FINGERPRINT ?: "unknown")))
    Timber.i("Container graphics: %s", p.line())
    com.jrees.wowcompanion.DiagLog.event("graphics", p.line())
    // the env string splits on spaces: a path with one would break it (the app's own files never have one)
    p.dir.path.takeIf { ' ' !in it }
}.onFailure { Timber.w(it, "Shader cache folder: not made (Mesa's default folder)") }.getOrNull()

private fun containerConfig(gameRoot: File, gpu: GpuProfile, executablePath: String, gfx: VideoMemoryChoice, shaderDir: String?,
                            wine: com.jrees.wowcompanion.LabWine.Pick, dxvk: String): JSONObject {
    val samsungEnv = if (Build.MANUFACTURER.equals("samsung", ignoreCase = true)) " FD_DEV_FEATURES=enable_tp_ubwc_flag_hint=1" else ""
    val envVars = "WRAPPER_MAX_IMAGE_COUNT=0 ZINK_DESCRIPTORS=lazy ZINK_DEBUG=compact,deck_emu MESA_SHADER_CACHE_DISABLE=false MESA_SHADER_CACHE_MAX_SIZE=512MB mesa_glthread=true WINEESYNC=0 MESA_VK_WSI_PRESENT_MODE=mailbox TU_DEBUG=${gpu.tuDebug} VKD3D_SHADER_MODEL=6_0 PULSE_LATENCY_MSEC=144$samsungEnv " +
        // b-dxvk-load-crash: DXVK's own warnings into a private log (the container's vars come after DXVKHelper's "none")
        com.jrees.wowcompanion.DxvkLogs.ENV +
        // issue 715: this driver build's own shader cache folder (shaderCacheDir); none = Mesa's default, as before
        (if (shaderDir != null) " MESA_SHADER_CACHE_DIR=$shaderDir" else "") +
        // #56 G1: DXVK's DXGI memory report capped (DXVK_CONFIG; the container's vars come after DXVKHelper's, so this one counts)
        (if (gfx.env.isNotEmpty()) " " + gfx.env else "")
    return JSONObject().apply {
        put("id", wine.containerId)
        put("name", wine.containerName)
        put("screenSize", gpu.screenSize)
        put("envVars", envVars)
        put("graphicsDriver", "Wrapper")
        put("graphicsDriverVersion", gpu.driver)
        put("graphicsDriverConfig", "version=${gpu.driver},adrenotoolsTurnip=1,resourceType=buffer,bcnEmulation=${gfx.bcn},quality=${gfx.quality}")
        put("displayRenderer", "vulkan")
        put("dxwrapper", "dxvk-$dxvk-1")
        put("dxwrapperConfig", "version=$dxvk-1")
        put("wineVersion", wine.wineVersion)
        put("containerVariant", "bionic")
        // Sound path (the user's pick 2026-12-05, Settings > Performance > Memory): "pulseaudio" (Standard, the default and the driver
        // every container had before) or "gnaudio" (Direct: GNAudio, GameNative PR 2476); written every start so a switch goes both ways
        put("audioDriver", runCatching { com.jrees.wowcompanion.Settings.soundPath }.getOrDefault(com.jrees.wowcompanion.SoundPath.DEFAULT).driver)
        put("fexcoreVersion", "2609-0")
        put("drives", "D:/storage/emulated/0/DownloadE:/data/data/${BuildConfig.APPLICATION_ID}/storageG:${gameRoot.path}")
        put("executablePath", executablePath)
        put("execArgs", "-d3d11")
        put("showFPS", true)
        put("startupSelection", Container.STARTUP_SELECTION_AGGRESSIVE.toInt())
        put("wow64Mode", true)
        // DS Forever: the launcher's overlay (Back) never SIGSTOPs the game. 2026-10-08 22:41: a Back swipe suspended the running
        // online game for 11 s ("manual" policy); 13 s after the SIGCONT a thread froze and the game died (ERROR #109, 20 s freeze)
        put("suspendPolicy", Container.SUSPEND_POLICY_NEVER)
        put("wincomponents", "direct3d=0,directsound=0,directinput8=0,directinput=0,directmusic=0,directshow=0,directplay=0,vcrun2010=0,wmdecoder=0,opengl=0")
    }
}

private fun installBundledComponents(context: Context, onStatus: (String) -> Unit) {
    installDriver(context, DEFAULT_DRIVER, "turnip-wow-scheduler-test.zip", onStatus)
    installDriver(context, ADRENO_8XX_DRIVER, "turnip-V32-RP6sched.zip", onStatus)

    val protonDir = File(ImageFs.getSharedProtonDir(context), PROTON_VERSION)
    if (!File(protonDir, "profile.json").exists() || !File(protonDir, "bin/wine").exists()) {
        onStatus("Extracting Proton 11 ARM64EC (takes ~10s)...")
        check(extractBundledWcp(context, "$PROTON_VERSION.wcp", protonDir)) { "Failed to extract Proton or graphics components." }
        File(protonDir, "bin").listFiles()?.forEach {
            it.setExecutable(true, false)
            it.setReadable(true, false)
        }
    }

    if (!installDxvk(context, DXVK_VERSION, "dxvk-$DXVK_VERSION.wcp", onStatus)) Timber.e("Failed to extract DXVK")

    ImageFsInstaller.ensureBionicLib(context, ImageFs.find(context).rootDir)
    ContentsManager(context).syncContents()
}

/** DXVK [version] from this APK's [asset] into the contents' DXVK folder, once; true when it is there */
private fun installDxvk(context: Context, version: String, asset: String, onStatus: (String) -> Unit): Boolean {
    val dir = File(ContentsManager.getContentTypeDir(context, ContentProfile.ContentType.CONTENT_TYPE_DXVK), version)
    if (File(dir, "profile.json").exists()) return true
    onStatus("Extracting DXVK ARM64...")
    val ok = extractBundledWcp(context, asset, dir) && File(dir, "profile.json").exists()
    if (ok) ContentsManager(context).syncContents()
    return ok
}

/**
 * THE NEW PROTON (LabWine.ASSET, test builds only) unpacked into imagefs_shared/proton/<its versionName>, the same place and the same way
 * as our own Proton ([installBundledComponents]), but into "<folder>.part" first and renamed only after its profile and wine launcher
 * are there, with LabWine's stamp (the pinned file's hash): a stopped unpack never looks installed and a re-pinned file unpacks again.
 * Our own Proton's folder is never touched. False = not usable this start (the caller runs our Proton).
 */
private fun installLabWine(context: Context, onStatus: (String) -> Unit): Boolean {
    val W = com.jrees.wowcompanion.LabWine
    val root = ImageFs.getSharedProtonDir(context)
    val dir = File(root, W.FOLDER)
    fun ready(d: File): Boolean = W.installed(File(d, "profile.json").isFile, File(d, "bin/wine").exists(),
        runCatching { File(d, W.STAMP_FILE).readText() }.getOrNull())
    // test 1705 unpacked it as "11.0-3-arm64ec": ContentsManager names a Proton "proton-<its versionName>" and looks for that folder, so
    // no container could be made ("Container creation failed"); that copy goes (about 300 MB)
    File(root, W.FOLDER.removePrefix("proton-")).takeIf { it.isDirectory }?.deleteRecursively()
    if (ready(dir)) return true
    if (!W.shipped(context)) { Timber.w("New Proton: %s is not in this APK", W.ASSET); return false }
    onStatus("Unpacking the new Proton...")
    val part = File(root, W.FOLDER + ".part")
    part.deleteRecursively(); dir.deleteRecursively()
    part.mkdirs()
    val ok = runCatching {
        extractBundledWcp(context, W.ASSET, part) && File(part, "profile.json").isFile && File(part, "bin/wine").exists() && run {
            File(part, "bin").listFiles()?.forEach { it.setExecutable(true, false); it.setReadable(true, false) }
            check(W.fixMouse(part)) { "its winex11.so is not the one the mouse fix was made for" }
            File(part, W.STAMP_FILE).writeText(W.STAMP)
            part.renameTo(dir)
        }
    }.getOrElse { Timber.w(it, "New Proton: unpack failed"); false }
    if (!ok) part.deleteRecursively()
    val done = ok && ready(dir)
    Timber.i("New Proton: %s", if (done) "unpacked into ${dir.name}" else "NOT unpacked")
    if (done) ContentsManager(context).syncContents()
    return done
}

private fun installDriver(context: Context, driverName: String, assetZip: String, onStatus: (String) -> Unit) {
    val driverDir = File(context.filesDir, "contents/adrenotools/$driverName")
    if (File(driverDir, "meta.json").exists()) return
    onStatus("Installing $driverName driver...")
    driverDir.mkdirs()
    if (!FileUtils.extractZipFromAssets(context, "bundled_components/$assetZip", driverDir)) {
        Timber.e("Error extracting driver $driverName from $assetZip")
    }
}

private fun extractBundledWcp(context: Context, assetName: String, destination: File): Boolean {
    destination.mkdirs()
    return TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, "bundled_components/$assetName", destination)
}

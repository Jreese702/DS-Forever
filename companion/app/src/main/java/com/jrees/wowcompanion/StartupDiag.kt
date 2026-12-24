package com.jrees.wowcompanion

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * THE REPORT'S DIAGNOSTICS (the user, after reports #8-#13 - "game art taking a very long time", "stuck on 68% EPL", "crashing on
 * launch", "dont load", "no update" - held only the player's words: "make the APP start up provide WAY more information so that you
 * can better troubleshoot when these get sent"). One text block, in sections, in every problem report (diagnostics.txt, and the
 * receiver's collapsed "Diagnostics" section): the app and add-on set, the device, the GPU profile and the container's launch, the game
 * folder (.build.info's rows, the product chosen, the exe per flavor, Data's size), storage access, the version checks, the switch, the
 * art harvest step by step, the interiors bake, the start-up stages with their times, the crashes and exits, and the last lines of our
 * own log tags.
 *
 * PRIVACY: everything goes through [sanitize] ([Redact]: logins, e-mails, BattleTags, the known character / realm / guild names, chat,
 * IP addresses, secrets in key=value form) and lines naming the login file or a credential are dropped whole. login.txt is never read.
 * SIZE: each section at most [SECTION_MAX], the block at most [MAX] ([render]).
 */
object StartupDiag {
    const val MAX = 40_000
    const val SECTION_MAX = 9_000
    const val LOG_LINES = 200

    class Section(val title: String, val lines: List<String>)

    /** the diagnostics block's add-on section (issues 598 / 626) */
    const val ADDON_SECTION = "Add-ons (the last Play's check)"

    /**
     * issue #215 (review: the player's "just a background graphic" may describe the screen when the report was made, after Exit game,
     * not the download): what the bottom screen showed the moment the report page opened (CompanionHost, main thread, before it moves
     * to Settings), with the time. Diagnostics only.
     */
    @Volatile var bottomAtReport: Pair<Long, String>? = null

    /** the Start-up screen section's line for [bottomAtReport] */
    fun bottomLine(snap: Pair<Long, String>?): String =
        "Bottom screen when the report page opened: " + (snap?.let { (at, s) -> "${stamp(at)}: $s" } ?: "(not recorded)")

    /** our own log tags for the block's log (the start-up path's): the setup, the art, the sign-in, CASC, the launcher's own */
    val LOG_TAGS = setOf("WCSETUP", "WCLOG", "WCHARVEST", "WCLOGIN", "WCCASC", "WCREPORT", "WCUPDATE", "WCINDOOR", "WCINTERIORS", "WCRUNTIME", "DSFORK", "DSF", "DSForever",
        "WoWForeverScreen", "WowClientDownloader", "AppUpdater", "CrashLogs", "XServerScreen", "ContainerManager")

    /** a whole line that names the login file or a credential: dropped, not just masked */
    private val DROP = Regex("""(?i)login\.txt|\bpassword\b|\bpasswd\b|\bbearer\b|authorization:|x-dsf-key|github_token|refresh_token|access_token""")

    /** the privacy pass for the block: [Redact] (with the known [names]), and credential lines dropped whole */
    /** a removable card's mount (/storage/XXXX-XXXX/...), not the internal /storage/emulated/... (1.0.17: the SD-card reports) */
    fun sdCard(path: String): Boolean = Regex("""^/storage/(?!emulated/|self/)[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}(/|$)""").containsMatchIn(path)

    fun sanitize(text: String, names: Collection<String> = Redact.names()): String {
        val pattern = Redact.namePattern(names)
        return text.lineSequence().filterNot { DROP.containsMatchIn(it) }.joinToString("\n") { Redact.text(it, pattern) }
    }

    /** the block: "=== Title ===" and its lines, each section cut at [SECTION_MAX], the whole at [max] (the log, last, loses first) */
    fun render(sections: List<Section>, max: Int = MAX): String {
        val parts = sections.map { s ->
            val body = s.lines.joinToString("\n").let { if (it.length > SECTION_MAX) it.take(SECTION_MAX) + "\n[section cut]" else it }
            "=== ${s.title} ===\n" + body.ifEmpty { "(nothing)" }
        }
        val all = parts.joinToString("\n\n")
        if (all.length <= max) return all
        // over the cap: the sections in order while they fit, then what is left of the next one, and a note
        val out = StringBuilder()
        for (p in parts) {
            val room = max - out.length - 40
            if (room <= 0) break
            if (p.length + 2 <= room) out.append(p).append("\n\n") else { out.append(p.take(room)).append("\n[cut: the report's limit]"); break }
        }
        return out.toString().trimEnd()
    }

    /** the player's "what's included" line (the report page shows it under the link) */
    const val INCLUDED = "Also included: your device, the game folder's version, the art and start-up progress, and DS Forever's own " +
        "log. No logins, names or chat."

    // ------------------------------------------------------------------ on the device

    /** every section, read now (off the main thread: it lists folders and reads the log); never throws */
    fun collect(ctx: Context, now: Long = System.currentTimeMillis()): List<Section> = listOf(
        sec("App") { app(ctx, now) },
        // issues 598 / 626: the last Play's add-on check (the set, the files that differed and were repaired, each .toc's size and
        // first line), its own section near the top: the log section's last lines can be all WCHARVEST, and the block is cut from the end
        // issue 648: and a line per third-party package (in / due / its download / its staging copy / a failure), so a loop shows
        sec(ADDON_SECTION) { listOf(LauncherSetup.checkReport(ctx), LauncherSetup.reportLine(ctx)) +
            runCatching { ThirdPartyAddons.reportLines(LauncherHooks.flavorRoot()) }
                .getOrElse { listOf("Third-party add-ons: (could not be read: ${it.javaClass.simpleName}: ${it.message})") } },
        sec("Device") { device(ctx) },
        // issue 56 (12-18): the last low-memory kill's key lines and Android's exit list, a small section of their own near the top. In
        // "Crashes and exits" they came after the crash record's 30 memory lines, and 1.0.60's longer lines filled that section's
        // 9 000 characters first: the reports came with the Mem lines cut mid-line or gone, and never the exit list
        sec(MEM_SECTION) { memExits(ctx, now) },
        sec("GPU and container") { container(ctx) },
        sec("Game folder") { gameFolder(ctx) },
        sec("Start-up screen") { startScreen(runCatching { HomeLoginStore.has(ctx) }.getOrNull()) },
        sec("Start-up stages (time since the app started)") { StartupTrace.lines().ifEmpty { listOf("(none recorded in this run)") } },
        sec("Updates") { updates(now) },
        sec("Game art") { art(ctx, now) },
        sec("Character picture") { figure(ctx, now) },
        sec("Interiors") { interiors(ctx) },
        sec("Crashes and exits") { crashes(ctx, now) },
        // issues 580 / 539 (11-23): where the last controller presses went, and what the add-on refused (PressLog)
        sec("Controller (the last presses and refusals)") { PressLog.lines() },
        sec("Log (our start-up tags, newest last)") { log(now) },
    )

    /** the block made now: [collect], [render], [sanitize] */
    fun text(ctx: Context, names: Collection<String> = Redact.names()): String = sanitize(render(collect(ctx)), names)

    private fun sec(title: String, lines: () -> List<String>) =
        Section(title, runCatching(lines).getOrElse { listOf("(could not be read: ${it.javaClass.simpleName}: ${it.message})") })

    /** one line, its own failure said in its place (one unreadable fact never costs its section) */
    private fun line(f: () -> String): String = runCatching(f).getOrElse { "(a line could not be read: ${it.javaClass.simpleName}: ${it.message})" }

    private fun stamp(ms: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))
    private fun ago(ms: Long, now: Long) = if (ms <= 0) "?" else "${stamp(ms)} (${dur(now - ms)} ago)"
    private fun dur(ms: Long): String {
        val s = ms / 1000
        return when { s < 120 -> "$s s"; s < 7200 -> "${s / 60} min"; s < 172_800 -> "${s / 3600} h"; else -> "${s / 86_400} days" }
    }
    private fun mb(b: Long) = "%.0f MB".format(Locale.US, b / 1048576.0)
    private fun gb(b: Long) = "%.1f GB".format(Locale.US, b / 1073741824.0)

    private fun app(ctx: Context, now: Long): List<String> {
        val pkg = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull()
        val code = if (Build.VERSION.SDK_INT >= 28) pkg?.longVersionCode else @Suppress("DEPRECATION") pkg?.versionCode?.toLong()
        val addons = runCatching { ctx.assets.open("companion/manifest.txt").bufferedReader().use { it.readLine() } }.getOrNull() ?: "?"
        val up = SystemClock.elapsedRealtime() - StartupTrace.processStartMs
        return listOf(
            "DS Forever ${pkg?.versionName ?: "?"} ($code), package ${ctx.packageName}",
            "Add-on set: $addons",
            "App running for ${dur(up)}; the device up for ${dur(SystemClock.elapsedRealtime())}",
            "Installed ${ago(pkg?.firstInstallTime ?: 0, now)}; this version since ${ago(pkg?.lastUpdateTime ?: 0, now)}",
            "Report made ${stamp(now)} (${java.util.TimeZone.getDefault().id})",
            // issue 753: how the last game ended, in the first section, so the block's cut from its end never loses it
            line { LastRun.endLine { stamp(it) } },
            line { FileCheckGuard.reportLine(ctx) { stamp(it) } },    // issue 753: whether the workaround is on, and why
            line { NetStall.summary() },                              // issues 582 / 560 (11-23): the stalls' count and the longest
        )
    }

    private fun device(ctx: Context): List<String> {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        fun vol(f: File?): String = runCatching {
            val s = StatFs((f ?: return "?").path)
            "${gb(s.availableBytes)} free of ${gb(s.totalBytes)}"
        }.getOrDefault("?")
        val game = runCatching { GameFiles.gameRoot(ctx) }.getOrNull()
        return listOfNotNull(
            line { "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}, board ${Build.BOARD}, hardware ${Build.HARDWARE})" },
            if (Build.VERSION.SDK_INT >= 31) line { "SoC: ${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" } else null,
            line { "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), security patch ${Build.VERSION.SECURITY_PATCH}, build ${Build.DISPLAY}" },
            line { "ABIs: ${Build.SUPPORTED_ABIS.joinToString()}" },
            line { "RAM: ${mb(mi.availMem)} free of ${mb(mi.totalMem)}${if (mi.lowMemory) " (LOW MEMORY now)" else ""}, low at ${mb(mi.threshold)}" },
            line { "Storage (the app's own): ${vol(ctx.filesDir)}" },
            line { "Storage (the game folder's volume): ${vol(game?.takeIf { it.exists() } ?: game?.parentFile)}" },
            line { "Storage access: all-files ${if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else "n/a (before Android 11)"}" +
                "; the start-up screen says ${SetupBridge.inputs?.storage ?: "?"}" },
        )
    }

    private fun container(ctx: Context): List<String> = listOf(
        "GPU profile: ${LauncherHooks.gpuLine.ifEmpty { "(not picked yet in this run)" }}",
        // 2026-11-23 (the opt-in test driver): the choice, the driver this run's start REQUESTED and the one the game's processes LOADED
        line { Settings.init(ctx); GraphicsDriver.reportLine(Settings.graphicsDriver, GraphicsDriver.launched, GraphicsDriver.loaded,
            Settings.graphicsDriverRan) { stamp(it) } },
        "Launch: ${LauncherHooks.launchState.ifEmpty { "(no launch in this run)" }}",
        "Game screen up: ${LauncherHooks.gameUp()}" + (if (LauncherHooks.gameStartSec > 0) ", since ${stamp(LauncherHooks.gameStartSec * 1000)}" else ""),
        "Last clean exit: ${LauncherHooks.lastCleanExit.ifEmpty { "(none)" }}",
        // issues #132 / #42 / #57: downloading before the login screen, or a login screen that never read login.txt
        "Before the login screen: ${runCatching { NativeLogin.preLoginLine() }.getOrElse { "? (${it.message})" }}",
        // the user, 2026-11-14 ("build it", the BLZ51914400 wave): which Windows identity the game started with (the mode, never a value)
        line { Settings.init(ctx); windowsIdLine() },
        // the user, 2026-11-18 (Browser login, opt-in): the choice and which way this run's start signed in (states only)
        line { Settings.init(ctx); BrowserLogin.reportLine(Settings.browserLogin, BrowserLogin.launched) },
        // 2026-12-05 (Sound path): the choice and the path this run's start used (Standard = PulseAudio, Direct = GNAudio)
        line { Settings.init(ctx); SoundPath.reportLine(Settings.soundPath, SoundPath.launched) },
    ) + PerfDiag.reportLines()      // the generic Adreno 7xx profile only (2026-12-01): this start's choices and its frame lines

    /** the report's Windows ID line: the choice, this run's game start or the last recorded one */
    internal fun windowsIdLine(): String {
        val ran = Settings.windowsIdRan
        return WindowsId.reportLine(Settings.windowsId, WindowsId.launched, WindowsId.launchedAtMs, WindowsId.launchedResult,
            ran?.first, ran?.second ?: 0L, ran?.third) { stamp(it) }
    }

    private fun gameFolder(ctx: Context): List<String> {
        val root = GameFiles.gameRoot(ctx)
        val out = ArrayList<String>()
        out += "Path: ${root.path} (exists ${root.isDirectory}; ${if (sdCard(root.path)) "on an SD card" else "internal storage"})"
        val info = File(root, WowProduct.BUILD_INFO)
        if (!info.isFile) out += ".build.info: missing"
        else {
            val rows = WowProduct.parse(runCatching { info.readText() }.getOrDefault(""))
            out += ".build.info: ${rows.size} rows, ${info.length()} bytes, written ${stamp(info.lastModified())}"
            for (r in rows) out += "  row: product ${r["Product"] ?: "?"}, version ${r["Version"] ?: "?"}, active ${r["Active"] ?: "?"}, " +
                "branch ${r["Branch"] ?: "?"}, build key ${r["Build Key"]?.take(32) ?: "?"}"
        }
        val choice = runCatching { WowProduct.choose(root) }.getOrNull()
        out += "Chosen: ${choice?.product?.let { "${it.name} (${it.code}, ${it.flavorDir})" } ?: "none"}, its row's version ${choice?.row?.get("Version") ?: "?"}"
        out += "Switch to the launch client due: ${runCatching { WowSwitch.due(root) }.getOrDefault(false)} (launch day ${WowProduct.LAUNCH_DAY})"
        for (p in WowProduct.values()) {
            val exe = p.exe(root)
            out += "  ${p.flavorDir}: exe ${exe.name} ${if (exe.isFile) "present (${mb(exe.length())}, ${stamp(exe.lastModified())})" else "missing"}"
        }
        out += "Data: ${dataSize(File(root, "Data"))}"
        // issue #571: has the game run in this folder (its first run, read from the folder itself)?
        out += "Game runs: " + runCatching { DataStaleness.traces(root) }.getOrElse { "? (${it.message})" }
        // issue #57: the keys a copied folder brings (names only)
        out += "Config.wtf: " + runCatching {
            val p = choice?.product ?: WowProduct.of(root)
            GameConfigWtf.reportLine(File(root, "${p.flavorDir}/WTF/Config.wtf").takeIf { it.isFile }?.readText())
        }.getOrElse { "? (${it.message})" }
        // bug 2026-11-20 (test 1513, the account list shown with Remembered): the last Play's game-account states and the file's shape
        // now (what the game left at its exit); states and counts only, never a label
        out += "Game account: " + runCatching {
            val p = choice?.product ?: WowProduct.of(root)
            // 2026-11-23: Browser login's hand-over (GameAccountHandover: lengths, regions and states only)
            GameAccountDiag.reportLine(GameAccountDiag.last, GameAccountDiag.shape(GameAccountDiag.configWtf(root, p)),
                GameAccountDiag.logList, GameAccountHandover.reportWords()) { stamp(it) }
        }.getOrElse { "? (${it.message})" }
        // #56 G2: what the low-memory keys hold now (numbers only), so a report shows whether the game kept them
        out += "Low-memory keys: " + runCatching {
            val p = choice?.product ?: WowProduct.of(root)
            GameConfigWtf.lowMemoryValues(File(root, "${p.flavorDir}/WTF/Config.wtf").takeIf { it.isFile }?.readText())
        }.getOrElse { "? (${it.message})" }
        // the login triage (2026-11-13, #248): the portal the game signs in at beside the choice, the install's branch and the device
        out += runCatching {
            val src = GameRegion.choiceSource(ctx)
            GameRegion.reportLine(GameRegion.chosen(ctx), src?.first, src?.second ?: 0L, choice?.row?.get("Branch"),
                GameRegion.portalOf(root), Locale.getDefault().country) { stamp(it) }
        }.getOrElse { "Region: ? (${it.message})" }
        out += "Active build (GameFiles): ${runCatching { GameFiles.activeBuild(root)?.let { "${it.first} ${it.second}" } }.getOrNull() ?: "none"}"
        out += "Last open problem: ${GameFiles.lastWhy ?: "(none)"}"
        // #577: the last game run that closed as it started, with the guest program's own last lines (proot / box64 / Wine)
        out += "Last quick close: " + (GuestOutput.lastQuickExit?.replace("\n", "\n    ") ?: "(none)")
        out += "Last repair: ${GameRepair.last ?: "(none)"}"
        return out
    }

    /** Data's size and file count (at most 50 000 files walked) */
    private fun dataSize(dir: File): String {
        if (!dir.isDirectory) return "missing"
        var n = 0; var bytes = 0L
        val sub = HashMap<String, Long>()
        for (f in dir.walkTopDown()) {
            if (n >= 50_000) return "${gb(bytes)} in $n+ files (stopped counting)"
            if (f.isFile) { n++; bytes += f.length(); f.relativeTo(dir).path.substringBefore(File.separatorChar).let { sub[it] = (sub[it] ?: 0L) + f.length() } }
        }
        return "${gb(bytes)} in $n files (" + sub.entries.sortedByDescending { it.value }.take(6).joinToString { "${it.key} ${mb(it.value)}" } + ")"
    }

    /**
     * issue 585: the report's "Login saved" is the device's NOW ([now], HomeLoginStore.has at the report), not the start-up screen's
     * last publish ([atStart]: the launcher stops refreshing it while the game runs, so a login saved over the game read "false"); the
     * start-up screen's own value follows when it differs. Pure.
     */
    fun loginSavedWords(atStart: Boolean, now: Boolean?): String = when (now) {
        null, atStart -> "Login saved $atStart"
        else -> "Login saved $now (the start-up screen's last word: $atStart)"
    }

    private fun startScreen(savedNow: Boolean?): List<String> {
        val i = SetupBridge.inputs ?: return listOf("(the start-up screen published nothing in this run)", bottomLine(bottomAtReport))
        return listOf(
            "Folder found ${i.folderFound}, wrong game ${i.wrongGame}, product ${i.product.ifEmpty { "?" }}, storage ${i.storage}",
            "${loginSavedWords(i.loginSaved, savedNow)}, skipped ${i.loginSkipped}, sign-in ${i.signIn}, restart offered ${i.restartOffered}, restarting ${i.restarting}",
            "Art ${i.art} ${i.artPercent}%${if (i.artWhat.isNotBlank()) " (${i.artWhat})" else ""}${if (i.artWhy.isNotBlank()) ", why: ${i.artWhy}" else ""}",
            "Add-ons installed ${i.addonsInstalled}; problem: ${i.addonsProblem ?: "none"}; dependencies: ${i.dependencies ?: "(not checked)"}",
            "Interiors: ${i.indoor ?: "(no step)"}; icons: ${i.iconsLine ?: "?"}; maps: ${when (i.maps) { true -> "ready"; false -> "still to build"; null -> "?" }}",
            "Client: ${i.client ?: "(not checked yet)"}; newer game build: ${i.gameOutdated ?: "none"}; stale data: ${i.staleData ?: "no"}",
            "App: ${i.appLine ?: "?"}; update offered: ${i.appUpdate ?: "none"}",
            "Busy: ${i.busy ?: "no"}; game running ${i.gameRunning}; installed on external storage ${i.installedExternal}",
            // issue 753: not "note: " - the privacy pass hides what follows it (Redact.CHAT)
            "Game closed words: ${i.gameClosed ?: "none"}; saved report: ${i.reportSaved ?: "none"}",
            "The last stage reached: ${StartupTrace.last() ?: "?"}",
            bottomLine(bottomAtReport),
        ) + listOfNotNull(runCatching {
            val started = GameLife.startedAtMs
            bufferedLogNote(if (LauncherHooks.gameUp() && started > 0L) System.currentTimeMillis() - started else 0L, i.signIn,
                HomeLoginWatch.readThisRun, GameLife.worldNow || NativeLogin.pastLogin)
        }.getOrNull())
    }

    /** issue 710: the game up this long with no sign-in result and nothing read from General.log gets [BUFFERED_LOG_NOTE] */
    const val BUFFERED_LOG_AFTER_MS = 60_000L
    const val BUFFERED_LOG_NOTE = "Note: the game's sign-in result had not reached its log yet (the log is buffered)"

    /** issue 710 (a BLZ51914400 report with no sign-in line): [BUFFERED_LOG_NOTE] when the game has been up [BUFFERED_LOG_AFTER_MS] or
     *  more ([upMs]; 0 = not up), the sign-in result is NONE and nothing was read from General.log in this run ([logRead] bytes);
     *  never once the game is past its login ([pastLogin]: in the world, GameLife.worldNow, or NativeLogin.pastLogin) - the sign-in
     *  plainly went through then, whatever the log says. Pure. */
    fun bufferedLogNote(upMs: Long, signIn: SetupFlow.SignIn, logRead: Long, pastLogin: Boolean = false): String? =
        if (!pastLogin && upMs >= BUFFERED_LOG_AFTER_MS && signIn == SetupFlow.SignIn.NONE && logRead <= 0L) BUFFERED_LOG_NOTE else null

    private fun updates(now: Long): List<String> = listOf(
        "App update check: " + (AppUpdate.lastCheck?.let { (c, at) -> "$c at ${ago(at, now)}" } ?: "(not run in this process)"),
        "Top screen's line: ${SetupBridge.inputs?.appLine ?: "?"}",
        "Game version check: ${SetupBridge.inputs?.client ?: "(not checked yet)"}" +
            (SetupBridge.inputs?.gameOutdated?.let { "; newer build $it" } ?: ""),
    )

    private fun art(ctx: Context, now: Long): List<String> {
        val out = ArrayList<String>()
        val st = ArtHarvest.state
        out += "State: " + when (st) {
            is ArtHarvest.State.Running -> "running ${(st.fraction * 100).toInt()}% (${st.what}), before Play ${st.beforePlay}"
            is ArtHarvest.State.Failed -> "FAILED: ${st.why} (before Play ${st.beforePlay})"
            else -> st.javaClass.simpleName
        }
        out += "Current step: ${ArtHarvest.currentStep ?: "(none)"}"
        out += "Last failure: " + (ArtHarvest.lastFailure?.let { (why, at) -> "$why at ${ago(at, now)}" } ?: "(none)")
        val stamp = runCatching { ArtHarvest.stampOf(ctx) }.getOrNull()
        val build = runCatching { GameFiles.activeBuild(GameFiles.gameRoot(ctx))?.second }.getOrNull()
        val pending = runCatching { ArtHarvest.pending(ctx).map { it.id }.toSet() }.getOrDefault(emptySet())
        out += "The folder's build: ${build ?: "none"}"
        for (s in ArtHarvest.STEPS) {
            val o = stamp?.optJSONObject(s.id)
            val done = o?.let { "stamped v${it.optInt("v")} for ${it.optString("build").take(32).let { b -> if (b == build) "this build" else b }} at ${ago(it.optLong("at"), now)}" } ?: "never stamped"
            out += "  ${s.id} v${s.version} (${if (s.beforePlay) "before Play" else "background"}${if (s.detached) ", detached" else ""}): " +
                "${if (build == null) "no build" else if (s.id in pending) "PENDING" else "done"}; $done" + (ArtHarvest.stepLog[s.id]?.let { "; this run: $it" } ?: "")
        }
        // the resume lists (issue #11: a step reopened at another %): how much of each step is kept for this build
        runCatching { File(ArtHarvest.root(ctx), ".resume").listFiles()?.sortedBy { it.name }?.forEach { f ->
            out += "  resume ${f.name}: ${runCatching { f.readLines().size }.getOrDefault(0)} parts, ${ago(f.lastModified(), now)}"
        } }
        return out
    }

    /** why there is a picture or none: the system log that said so is gone within minutes. Never a name */
    private fun figure(ctx: Context, now: Long): List<String> {
        Settings.init(ctx)
        if (!Settings.characterPicture) return listOf("Off")
        val build = GameFiles.activeBuild(GameFiles.gameRoot(ctx))?.second.orEmpty()
        return listOf("On; Wi-Fi ${if (FigureNet.wifi(ctx)) "yes" else "no"}; " +
            "drawing library ${if (FigureNative.available) "here" else "MISSING"}", "The room says: ${FigureSays.line ?: "nothing"}",
            "During play: ${LiveFigure.report(ctx)}", "Kit for it: ${FigureKit.say(FigureStep.kitRoot(ctx), build)}") +
            FigureStore.of(ctx).report(build, Settings.characterArtSince) { ago(it, now) }
    }

    private fun interiors(ctx: Context): List<String> = listOf(
        "Readiness: ${runCatching { IndoorSchedulerStep.readiness(ctx).let { "${it.label} (done ${it.done})" } }.getOrDefault("?")}",
        "Status: ${runCatching { IndoorSchedulerStep.status(ctx)?.toString()?.take(600) }.getOrNull() ?: "(none)"}",
        "Indoor maps in the background: ${runCatching { Settings.init(ctx); Settings.indoorBuild }.getOrDefault("?")}",
        // issue triage 2026-11-14 (the low-memory cluster #236 - #276): the reports could not say whether the game's smaller textures were on
        "Thor model: ${runCatching { DeviceTier.init(ctx); DeviceTier.model() }.getOrDefault("?")}; lighter mode ${runCatching { DeviceTier.lowMemory() }.getOrDefault(false)}; " +
            "low-memory graphics ${runCatching { Settings.init(ctx); if (Settings.lowMemGraphics) "on" else "off" }.getOrDefault("?")}" +
            // Light 8 (LIGHT8_PLAN.md; the user's answer Q1: no switch, the report says it is on): on the 8 GB Thors only, so every other
            // Thor's header is test build 1516's
            light8Header(runCatching { DeviceTier.light8() }.getOrDefault(false)),
    )

    /** the Thor model line's Light 8 part: "; 8 GB light: on" on the 8 GB Thors, nothing elsewhere. Pure */
    fun light8Header(on: Boolean): String = if (on) "; 8 GB light: on" else ""

    /**
     * THE NEWEST CRASH RECORD IN SHORT (issue triage 2026-11-16, the 1.0.32 low-memory cluster #279 - #425: every report's excerpt
     * here ended about 4 minutes before its kill, which read as "the memory watch stopped" - it had not). A record (CrashLogs) is its
     * head, then the killed run's last 72 mem.log lines OLDEST FIRST under [ReportUpload.MEMORY_MARK], then an ANR's or a native
     * crash's trace; the first 30 lines of the file were the head and the OLDEST 21 memory lines. Now: the head, then the NEWEST memory
     * lines up to [max] lines in all, under a heading that says how many of how many; the trace is not read (the record itself is in
     * the report's crashes/ part). A record without a memory part: its first [max] lines, as before. Pure (the tests).
     */
    const val CRASH_LINES = 30
    /** the memory lines a long head always leaves room for */
    private const val CRASH_MIN_MEMORY = 10
    fun crashExcerpt(lines: Sequence<String>, max: Int = CRASH_LINES): List<String> {
        val head = ArrayList<String>()
        val tail = ArrayDeque<String>()
        var total = 0
        var inMemory = false
        var sawTrace = false
        for (l in lines) {
            when {
                inMemory -> {
                    if (l.startsWith("----------")) break                       // the trace's heading: the memory part is over
                    if (l.isBlank()) continue
                    total++; tail.addLast(l); if (tail.size > max) tail.removeFirst()
                }
                l == ReportUpload.MEMORY_MARK -> inMemory = true
                head.size < max -> { head += l; if (l.startsWith("---------- Trace")) sawTrace = true }
                sawTrace -> break                                               // no memory part before the trace: the first lines only
                else -> if (l.startsWith("---------- Trace")) sawTrace = true
            }
        }
        if (!inMemory) return head
        // a head that long (never seen: a record's head is 7 lines) still leaves room for the newest memory lines
        val h = head.dropLastWhile { it.isBlank() }.take((max - 1 - minOf(tail.size, CRASH_MIN_MEMORY)).coerceAtLeast(0))
        val shown = tail.toList().takeLast((max - h.size - 1).coerceAtLeast(0))
        return h + "---------- Memory before the end (mem.log): the last ${shown.size} of $total lines ----------" + shown
    }

    /** the section of the last low-memory kill's key lines and Android's exit list ([memExits]) */
    const val MEM_SECTION = "Low-memory exit (key lines)"

    private fun crashFiles(ctx: Context): List<File> = (ProblemReport.crashDir(ctx).listFiles()?.toList().orEmpty() +
        File(ctx.getExternalFilesDir(null), "crash_logs").listFiles()?.toList().orEmpty())
        .filter { it.isFile && it.name.endsWith(".txt") }.sortedByDescending { it.lastModified() }

    private fun crashes(ctx: Context, now: Long): List<String> {
        val out = ArrayList<String>()
        val files = crashFiles(ctx)
        out += "DS Forever crash files: ${files.size}" + (files.firstOrNull()?.let { ", the newest ${it.name} at ${ago(it.lastModified(), now)}" } ?: "")
        files.firstOrNull()?.let { f -> runCatching { f.bufferedReader().use { r -> crashExcerpt(r.lineSequence()).forEach { out += "  | $it" } } } }
        return out
    }

    /** [MEM_SECTION]: the newest record's memory in short ([memKeyLines]), then the exits Android recorded */
    private fun memExits(ctx: Context, now: Long): List<String> {
        val out = ArrayList<String>()
        // memory work #56 (D5): the newest record's memory in short, the #56 comments' key lines (tools/report-worker trackers.js)
        var stamp: String? = null
        var exitWords: String? = null
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val e = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 6).firstOrNull { it.reason == 3 }
            stamp = e?.let { runCatching { it.processStateSummary }.getOrNull()?.toString(Charsets.UTF_8) }
            // issue 56 (12-16): that exit's own description (lmkd's words: the kill's reason, its adj) into the key lines too. 12-18:
            // the Thors' lmkd gives Android no description (no "Mem exit" in any report), so "-" and the exit's importance and pss
            // 12-21: and how long before it the top was lost, for a look of one second (MemWatch.topBefore)
            exitWords = e?.let { exitLine(it.description, it.importance, it.pss, dash = true)?.plus(MemWatch.topBefore(stamp, it.timestamp)) }
        }
        runCatching { out += memKeyLines(crashFiles(ctx).firstOrNull()?.let { f -> runCatching { f.readText() }.getOrNull() }, stamp, exitWords) }
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val exits = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 6)
            out += "Exits Android recorded (newest first): ${exits.size}"
            for (e in exits) out += "  ${ago(e.timestamp, now)}: ${exitReason(e.reason)} (status ${e.status}, importance ${e.importance}, " +
                "process ${e.processName.substringAfter(ctx.packageName).ifEmpty { "main" }}, pss ${mb(e.pss * 1024)})" +
                (e.description?.let { ": ${it.take(160)}" } ?: "")
        }
        return out
    }

    /**
     * THE KILLED RUN'S MEMORY IN SHORT (memory work #56, D5, the user's yes 2026-11-19): what the #56 comments quote as key lines - the
     * newest low-memory exit's own stamp ([stamp]: MemWatch.stateSummary, carried by Android's exit record; else the record's "State at
     * the end" line), then the record's last 3 memory lines and its last trims, reliefs and keep-top lines (MemWatch.keyLines), each
     * "Mem ...: " and at most 230 characters (the comments cut at 240). [record] = the newest crash record's text, null = none. Pure (the
     * tests).
     */
    fun memKeyLines(record: String?, stamp: String?, exit: String? = null): List<String> {
        val out = ArrayList<String>()
        val st = stamp?.filter { it.code in 32..126 }?.trim()?.takeIf { it.isNotEmpty() }
            ?: record?.lineSequence()?.firstOrNull { it.startsWith("State at the end: ") }?.removePrefix("State at the end: ")?.trim()
        st?.let { out += "Mem stamp: $it" }
        // issue 56 (12-16): the exit record's own description ([exitLine]; else the crash record's "Description: " line). 12-18: an exit
        // with no description ([exitLine]'s "-; importance ..." form) still makes the line, after the crash record's description
        val given = exit?.filter { it.code in 32..126 }?.trim()?.takeIf { it.isNotEmpty() }
        val ex = given?.takeUnless { it.startsWith("-;") }
            ?: record?.lineSequence()?.firstOrNull { it.startsWith("Description: ") }?.removePrefix("Description: ")?.trim()
                ?.takeIf { it.isNotEmpty() && it != "null" }
            ?: given
        ex?.let { out += "Mem exit: $it" }
        val mem = record?.let { ReportUpload.splitMemory(it).second }
        // issue 56 (12-16): the newest sample's "who" and "vm" parts (MemWatch.killLine): our kill priority, focus, the reclaim counters
        mem?.lines()?.filter { it.isNotBlank() }?.asReversed()?.firstNotNullOfOrNull { MemWatch.killLine(it) }?.let { out += "Mem kill: $it" }
        if (mem != null) for (l in MemWatch.keyLines(mem.lines().filter { it.isNotBlank() })) {
            val e = l.length > 9 && MemWatch.isEvent(l.substring(9))
            val o = l.length > 9 && MemWatch.isOwners(l.substring(9))         // #56 (11-23): DS Forever's memory by owner
            out += (if (e) "Mem event: " else if (o) "Mem owners: " else "Mem line: ") + l
        }
        return out.map { it.take(230) }
    }

    /** "lmk (low memory killer): min2x adj 50 ...; importance 125, pss 900 MB" - an exit record's description and place (pure);
     *  null = no description, or "-" for it with [dash] (LastRun.exitNote's diag log line) */
    fun exitLine(description: String?, importance: Int, pssKb: Long, dash: Boolean = false): String? {
        val d = description?.filter { it.code in 32..126 }?.trim()?.takeIf { it.isNotEmpty() } ?: if (dash) "-" else return null
        return "$d; importance $importance, pss ${(pssKb + 512) / 1024} MB"
    }

    private fun exitReason(r: Int): String = when (r) {
        1 -> "EXIT_SELF"; 2 -> "SIGNALED"; 3 -> "LOW_MEMORY"; 4 -> "CRASH"; 5 -> "CRASH_NATIVE"; 6 -> "ANR"; 7 -> "INITIALIZATION_FAILURE"
        8 -> "PERMISSION_CHANGE"; 9 -> "EXCESSIVE_RESOURCE_USAGE"; 10 -> "USER_REQUESTED"; 11 -> "USER_STOPPED"; 12 -> "DEPENDENCY_DIED"
        13 -> "OTHER"; 14 -> "FREEZER"; 15 -> "PACKAGE_STATE_CHANGE"; 16 -> "PACKAGE_UPDATED"; else -> "UNKNOWN($r)"
    }

    /** the last [LOG_LINES] lines of [LOG_TAGS] since the app started (or the last hour) */
    private fun log(now: Long): List<String> {
        val since = now - minOf(SystemClock.elapsedRealtime() - StartupTrace.processStartMs, 3_600_000L)
        return ProblemReport.logcat(since).filter { l -> ProblemReport.tagOf(l)?.let { it in LOG_TAGS } == true }.takeLast(LOG_LINES)
            .ifEmpty { listOf("(no lines)") }
    }
}

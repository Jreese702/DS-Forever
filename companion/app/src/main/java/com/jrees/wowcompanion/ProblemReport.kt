package com.jrees.wowcompanion

import android.content.Context
import android.os.Build
import android.os.Environment
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * "SEND A PROBLEM REPORT" (board f-problem-report; the user's picks). The player says what happened; DS Forever bundles the last
 * [WINDOW_MS] of its own diagnostic log ([DiagLog]) and its own logcat lines ([ourTag]), the newest crash reports, the versions and the
 * device, ALL through [Redact]. It is shown before anything is saved; it is saved only where the player chooses (Documents/DS Forever/
 * reports) and a GitHub issue is only opened in the browser, pre-filled, for them to attach the file. DS Forever uploads nothing.
 */
object ProblemReport {
    const val WINDOW_MS = 15 * 60_000L
    const val REPO = "Jreese702/DS-Forever"
    private const val MAX_DESCRIPTION_IN_URL = 1500
    private const val MAX_CRASHES = 3

    data class Facts(val app: String, val addons: String, val game: String, val device: String, val settings: List<String>)

    /** the report's text parts: (file name in the zip, content), every one redacted */
    data class Report(val name: String, val files: List<Pair<String, String>>) {
        val preview: String get() = files.joinToString("\n\n") { (n, t) -> "===== $n =====\n$t" }
    }

    /**
     * Issue 714 (logs.txt had no WCCHAT line: every tag naming chat is dropped): the ONE chat tag the report keeps - ChatView's refusal
     * line alone (ChatRefusals: codes and numbers, never the text), and even then only a line of exactly that shape ([chatDiagOk]);
     * any other chat tag (WCCHAT itself) stays out.
     */
    const val CHAT_DIAG_TAG = "WCCHATDIAG"

    /** our own logcat tags only (the add-on bridge, the art, the indoor maps, the sign-in steps, the launcher's own); never chat */
    fun ourTag(tag: String): Boolean {
        val t = tag.trim()
        if (t == CHAT_DIAG_TAG) return true                          // issue 714: text-free by construction, its lines checked in build
        if (Regex("(?i)chat|whisper|social|friend").containsMatchIn(t)) return false
        return t.startsWith("WC") || t.startsWith("DSF") || t in setOf("DSFORK", "FrameGen", "LsfgVkManager", "WoWForeverScreen",
            "CrashLogs", "WowClientDownloader", "AppUpdater", "DSForever")
    }

    /** issue 714: the only shape a [CHAT_DIAG_TAG] line may have (ChatRefusals.line after "not sent: "); anything else is dropped */
    private val CHAT_DIAG_LINE = Regex("""not sent: \d{2}:\d{2}:\d{2} [A-Z]{2,8} [a-z_]{1,16} step=[a-z]{1,8} checks=-?\d+ retypes=-?\d+ ms=-?\d+ """ +
        """(stream|local)( desktop| touch)?( heard (none|[a-z0-9_]{1,12} n=-?\d+ len=(yes|no) -?\d+ms before), \d+ this send)?""")

    /** issue 714: a [CHAT_DIAG_TAG] line's message is exactly a refusal line (codes and numbers): kept; any other is never in a report */
    fun chatDiagOk(msg: String): Boolean = CHAT_DIAG_LINE.matches(msg.trim())

    /** the logcat lines a report may hold of [raw]: a [CHAT_DIAG_TAG] line only when [chatDiagOk] (the rest LogSieve decides) */
    fun chatDiagGuard(raw: List<String>): List<String> = raw.filter { line ->
        val l = LogSieve.parse(line) ?: return@filter true
        l.tag != CHAT_DIAG_TAG || chatDiagOk(l.msg)
    }

    // ------------------------------------------------------------------ issue 714: the click route and the recent press results

    /**
     * Issue 714 (every Party send while streaming refused, and the report could not say how the presses reached the PC): the click
     * route in use (Desktop clicks on the PC / touch on the stream / local), whether DeskClicks' link was set (and how often it came and
     * went this run), Desktop's version and caps as its welcome said them, and whether posted presses were seen. Pure.
     */
    fun clickRouteLine(route: DeskClicks.Route, linked: Boolean, sets: Int, drops: Int, changedAt: Long, version: String,
                       caps: List<String>, postSeen: Boolean, unseenSaid: Int, missesNow: Int): String {
        val how = when (route) {
            DeskClicks.Route.DESKTOP -> "Desktop clicks on the PC"
            DeskClicks.Route.STREAM_TOUCH -> "touch on the stream (no Desktop clicks)"
            DeskClicks.Route.LOCAL -> "local (the launcher)"
        }
        val clock = if (changedAt > 0) ", last change ${SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(changedAt))}" else ""
        val desk = if (version.isEmpty() && caps.isEmpty()) "Desktop's version and caps not said"
            else "Desktop ${version.ifEmpty { "?" }}, caps ${caps.joinToString(" ").ifEmpty { "none" }}"
        return "Click route: $how; Desktop click link ${if (linked) "set" else "not set"} (set ${sets}x, dropped ${drops}x this run$clock); " +
            "$desk; posted presses seen: ${if (postSeen) "yes" else "no"}, not landing said ${unseenSaid}x, unseen in a row now $missesNow"
    }

    /** the press-result notes a report keeps (TapBridge.note's lines that say how a press went); the rest (the ring of presses) never */
    private val PRESS_KINDS = listOf("desktop click: batch", "desktop clicks: posted presses", "sent again (", "tap landed off:",
        "tap on a row edge:", "tap calibration", "restore: no answer")
    /** a chat keyboard cell ("chs:13") */
    private val CHAT_CELL = Regex("""(?<![A-Za-z0-9_])(chq|chr|chs|chcmd):(\d+)(?!\d)""")
    /** any pad cell ("pnav:13", "chs:13"): a one-press note naming a letter hides them all (the review: TapCal's "pressed" row can be
     *  any row the game saw the press on, a non-chat one too, and it carries the same column) */
    private val ANY_CELL = Regex("""(?<![A-Za-z0-9_])([A-Za-z][A-Za-z0-9_]*):(\d+)(?!\d)""")
    /** two or more hidden letter cells in a row */
    private val HIDDEN_RUN = Regex("""(?:(?:chq|chr|chs|chcmd):# +)+(?:chq|chr|chs|chcmd):#""")

    /** a chat keyboard cell that TYPES a character (Chat.lua: chq 24-39, chr all, chs but 36 / 39, chcmd 2 / 3 the UTF-8 prefixes) */
    fun letterCell(op: String, col: Int): Boolean = when (op) {
        "chr" -> true
        "chs" -> col != 36 && col != 39
        "chq" -> col >= 24
        "chcmd" -> col == 2 || col == 3
        else -> false
    }

    /**
     * Issue 714: [line] (a tap-log note) as the report may keep it, or null (not a press result). NEVER TYPED TEXT: a letter cell
     * keeps only its row ("chs:#"), a run of them is "<n letters>"; and a note about ONE press that names a letter cell hides every
     * column in it, any row's (TapCal's "tap landed off" names the same column twice, so "pressed chq:13" or "pressed pnav:13" would
     * say the letter: the row the game saw the press on can be any row). Plain
     * printable ASCII, at most 200 characters.
     */
    fun pressNote(line: String): String? {
        val l = line.trim()
        if (PRESS_KINDS.none { l.startsWith(it) }) return null
        val list = l.startsWith("sent again (")
        // a column too long for an Int is no keyboard column: hidden all the same (toIntOrNull: never a throw that loses the lines)
        fun letter(m: MatchResult) = m.groupValues[2].toIntOrNull()?.let { letterCell(m.groupValues[1], it) } ?: true
        val anyLetter = CHAT_CELL.findAll(l).any { letter(it) }
        var out = if (anyLetter && !list) ANY_CELL.replace(l) { m -> "${m.groupValues[1]}:#" }
            else CHAT_CELL.replace(l) { m -> if (letter(m)) "${m.groupValues[1]}:#" else m.value }
        out = HIDDEN_RUN.replace(out) { m -> "<${m.value.count { it == '#' }} letters>" }
        return out.filter { it in ' '..'~' }.take(200)
    }

    /**
     * issue 714: the report's lines for the recent press results ([notes] = TapBridge.recentNotes: "HH:mm:ss note", made text-free
     * when kept); each note goes through [pressNote] once more here, so nothing but a press result can ever reach the report
     */
    fun pressLines(notes: List<String>): List<String> {
        val kept = notes.mapNotNull { n ->
            val clock = n.take(8).takeIf { Regex("""\d{2}:\d{2}:\d{2}""").matches(it) } ?: return@mapNotNull null
            pressNote(n.drop(9))?.let { "  $clock $it" }
        }
        return if (kept.isEmpty()) listOf("Recent press results: none this run")
        else listOf("Recent press results (the last ${kept.size}, oldest first; no text):") + kept
    }

    /** a `logcat -v threadtime` line's tag ("10-14 12:00:00.000  123  456 I WCHARVEST: text"), or null */
    fun tagOf(line: String): String? =
        Regex("""^\S+\s+\S+\s+\d+\s+\d+\s+[VDIWEF]\s+([^:]+?)\s*:""").find(line)?.groupValues?.get(1)

    /** the report from its parts: pure (the tests build one from strings) */
    fun build(now: Long, description: String, facts: Facts, diag: List<String>, logcat: List<String>,
              crashes: List<Pair<String, String>>, recorded: Boolean, names: Collection<String>, dxvk: String = "",
              gameCrashes: List<Pair<String, String>> = emptyList(),
              /** the start-up diagnostics ([StartupDiag]: already sanitized and capped), "" = none */
              startup: String = "",
              /** the memory watch's history (MemWatch: mem.log), "" = none */
              memory: String = "",
              /** the last Test connection (Streaming: [ConnTestNote]; no names, IPs already cut), "" = never run */
              connTest: String = ""): Report {
        val pattern = Redact.namePattern(names)                       // compiled once for the whole report
        val r = { s: String -> Redact.text(s, pattern) }
        val head = buildString {
            appendLine("DS Forever problem report, ${stamp(now)}")
            appendLine()
            appendLine("What happened (the player's words):")
            appendLine(r(description.trim()).ifEmpty { "(not filled in)" })
            appendLine()
            appendLine("DS Forever: ${facts.app}")
            appendLine("Add-ons: ${facts.addons}")
            appendLine("Game: ${r(facts.game)}")
            appendLine("Device: ${facts.device}")
            appendLine("Recorded in detail: ${if (recorded) "yes (Record 5 minutes)" else "no"}")
            if (startup.isNotBlank()) appendLine("Diagnostics: diagnostics.txt (device, game folder, art, start-up stages, our log)")
            if (facts.settings.isNotEmpty()) { appendLine(); appendLine("Settings and state:"); facts.settings.forEach { appendLine("  ${r(it)}") } }
            if (connTest.isNotBlank()) { appendLine(); connTest.lineSequence().forEach { appendLine(r(it)) } }
            appendLine()
            appendLine("Everything here went through DS Forever's privacy pass: logins, BattleTags, character, realm, guild and party names,")
            appendLine("chat text and IP addresses are replaced by <email>, <battletag>, <name>, <text>, <ip>.")
        }
        // issue #9: our lines kept, the expected CascLib / CDN noise summarised, errors / crashes / exits / setup LAST (LogSieve)
        val logs = (diag.joinToString("\n") { "diag  $it" } + "\n" + LogSieve.sieve(chatDiagGuard(logcat))).trim()
            .lineSequence().joinToString("\n") { r(it) }
        val files = ArrayList<Pair<String, String>>()
        files += "report.txt" to head
        if (startup.isNotBlank()) files += "diagnostics.txt" to r(startup)
        files += "logs.txt" to logs.ifEmpty { "(no log lines in the last ${WINDOW_MS / 60_000} minutes)" }
        for ((n, t) in crashes.take(MAX_CRASHES)) files += "crashes/$n" to r(t)
        // the GAME's own crash reports (its Errors folder): their head only (time, command, exception, the first stack lines)
        for ((n, t) in gameCrashes.take(MAX_GAME_CRASHES)) files += "game-crashes/$n" to r(LogSieve.gameCrashHead(t))
        // DXVK's own log, this run's and the previous one's (b-dxvk-load-crash)
        if (dxvk.isNotBlank()) files += "dxvk.txt" to r(dxvk)
        if (memory.isNotBlank()) files += "memory.txt" to memory
        return Report("ds-forever-report-${stamp(now)}", files)
    }

    /** the browser's pre-filled issue: the title, the version and device, the player's words (redacted, shortened), the file to attach */
    fun issueUrl(report: Report, description: String, facts: Facts, savedAs: String?, names: Collection<String>): String {
        val words = Redact.text(description.trim(), names).let { if (it.length > MAX_DESCRIPTION_IN_URL) it.take(MAX_DESCRIPTION_IN_URL) + "…" else it }
        val title = "Problem report: " + (words.lineSequence().firstOrNull()?.take(70)?.ifEmpty { null } ?: "DS Forever ${facts.app}")
        val body = buildString {
            appendLine("**What happened**"); appendLine(words.ifEmpty { "(please describe it)" }); appendLine()
            appendLine("**DS Forever** ${facts.app} · add-ons ${facts.addons} · ${facts.device}"); appendLine()
            appendLine("**Report file**: please attach ${savedAs ?: "${report.name}.zip"} (DS Forever saved it on the device; nothing was uploaded).")
        }
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        return "https://github.com/$REPO/issues/new?title=${enc(title)}&body=${enc(body)}"
    }

    /** what Send report says afterwards: the file, and whether GitHub opened (no browser: where to find the file) */
    fun sentMessage(path: String, browserOpened: Boolean): String =
        if (browserOpened) "Saved: $path\nGitHub's new-issue page is open: attach that file there and submit."
        else "Saved: $path\nNo browser opened: attach that file to an issue at github.com/$REPO/issues, or send it to the developer."

    fun stamp(ms: Long): String = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date(ms))

    // ------------------------------------------------------------------ on the device

    /** where a player finds it: Documents/DS Forever/reports with all-files access, else the app's own folder */
    fun reportsDir(ctx: Context): File = publicOr(ctx, "reports")

    /** the crash reports CrashLogs (the launcher) keeps: the same folder rule */
    fun crashDir(ctx: Context): File = publicOr(ctx, "logs")

    private fun publicOr(ctx: Context, sub: String): File {
        val shared = runCatching {
            if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager())
                File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "DS Forever/$sub")
            else null
        }.getOrNull()
        return shared ?: File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, sub)
    }

    /** the report made now, from this device (off the main thread: it reads the logcat and files) */
    fun collect(ctx: Context, description: String, now: Long = System.currentTimeMillis()): Report {
        DiagLog.init(ctx)
        val crashes = (crashDir(ctx).listFiles()?.toList().orEmpty() +
            File(ctx.getExternalFilesDir(null), "crash_logs").listFiles()?.toList().orEmpty())
            .filter { it.isFile && it.name.endsWith(".txt") && now - it.lastModified() < 7L * 24 * 3600_000 }
            .sortedByDescending { it.lastModified() }.take(MAX_CRASHES)
            .map { it.name to runCatching { it.readText().take(200_000) }.getOrDefault("") }
        return build(now, description, facts(ctx), DiagLog.lines(WINDOW_MS, now), logcat(now - WINDOW_MS), crashes,
            DiagLog.recording(now) || DiagLog.lines(WINDOW_MS, now).any { it.contains("report: recording started") }, Redact.names(),
            runCatching { DxvkLogs.forReport(DxvkLogs.dir(ctx.dataDir)) }.getOrDefault(""), gameCrashes(ctx, now),
            runCatching { StartupDiag.text(ctx) }.getOrElse { "(the diagnostics could not be made: ${it.message})" },
            MemWatch.history(), ConnTestNote.load(ctx))
    }

    /** the game's newest crash reports (the "Crash" .txt files in <game>/<flavor>/Errors, the last 7 days): issue #9 had none of them */
    fun gameCrashes(ctx: Context, now: Long = System.currentTimeMillis()): List<Pair<String, String>> = runCatching {
        val root = GameFiles.gameRoot(ctx)
        (root.listFiles()?.filter { it.isDirectory && it.name.startsWith("_") }.orEmpty())
            .flatMap { File(it, "Errors").listFiles()?.toList().orEmpty() }
            .filter { it.isFile && it.name.contains("Crash") && it.name.endsWith(".txt") && now - it.lastModified() < 7L * 24 * 3600_000 }
            .sortedByDescending { it.lastModified() }.take(MAX_GAME_CRASHES)
            .map { it.name to runCatching { it.bufferedReader().use { r -> r.lineSequence().take(80).joinToString("\n") } }.getOrDefault("") }
    }.getOrDefault(emptyList())

    private const val MAX_GAME_CRASHES = 2

    fun facts(ctx: Context): Facts {
        val pkg = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull()
        val app = "${pkg?.versionName ?: "?"} (${if (Build.VERSION.SDK_INT >= 28) pkg?.longVersionCode else pkg?.versionCode})"
        val addons = runCatching { ctx.assets.open("companion/manifest.txt").bufferedReader().use { it.readLine() } }.getOrNull() ?: "?"
        val game = runCatching {
            val row = GameFiles.buildRow(GameFiles.gameRoot(ctx))
            "${row?.get("Product") ?: "?"} ${row?.get("Version") ?: ""}".trim()
        }.getOrNull() ?: "?"
        val device = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"
        val settings = buildList {
            runCatching { FrameGen.init(ctx); add("Frame generation: ${if (FrameGen.enabled && FrameGen.hasDll()) "on ${FrameGen.multiplier}x" else "off"}${if (FrameGen.hasDll()) "" else " (no DLL)"}") }
            runCatching { Settings.init(ctx); add("Indoor maps in the background: ${if (Settings.indoorBuild) "on" else "off"}") }
            runCatching { add(PageOut.reportLine()) }           // 2026-11-23: idle memory into zram (PageOut)
            runCatching { add(IndoorSchedulerStep.readiness(ctx).label) }
            runCatching { add("SafePath network: ${ShippedNets.line}") }         // the shipped network's word (its "may be out of date")
            runCatching { add("Game art: ${ArtHarvest.state.javaClass.simpleName}" + ((ArtHarvest.state as? ArtHarvest.State.Failed)?.let { " (${it.why})" } ?: "")) }
            add("Game running: ${LauncherHooks.gameUp()}")
            runCatching { add(ScreenSwap.line(Settings.swapScreens)) }   // #232: Swap screens and the display ids chosen
            runCatching { add(SplitScreen.line(Settings.splitScreen)) }   // issue 717: the split, in use or why not
            runCatching { add(SingleScreen.line()) }            // single screen mode (11-25): on / off, why, the controller's trips
            runCatching { add(CastStripModel.reportLine(HomeSettings.layout)) }     // issue 770: where the More bars stand, what the page shows
            runCatching { add(BottomSync.line()) }              // the bottom screen comes straight back (11-25): kept, shown again, rebuilt and why
            runCatching { add(PadDiag.line()) }                 // issues #16 / #84 / #116 / #147: did any press reach DS Forever
            runCatching { add(KeyLag.line()) }                  // 1.0.29 "insane input lag on my face buttons": how late the game got them
            runCatching { add(PadSlow.line()) }                 // the 1.0.29 review: a room's press work on the main thread, named
            TapShape.line()?.let { add(it) }                    // #305: every tap refused because the game's screen is another shape
            runCatching { add(TapBridge.sizesLine(ctx)) }       // issue 740: the screens' sizes, the taps refused for them by reason
            runCatching { add(BlockTally.line()) }              // feat/multi-radial-v2's loot test: the game's blocked / forbidden, counted
            SmartRangeGone.line()?.let { add(it) }               // PadMap m160: what the Smart Range clean-up removed (counts only)
            CastDiag.line()?.let { add(it) }                    // p-bars-grey (1.0.8): what Home's bars decided at their last draw
            runCatching { addAll(ChatRefusals.reportLines()) }  // issue 708: "Chat sends refused", the last 5 (never the text)
            // issue 714: how the presses reach the PC (Desktop clicks / touch on the stream / local) and how the recent ones went
            runCatching { add(clickRouteLine(DeskClicks.route(), DeskClicks.link != null, DeskClicks.linkSets, DeskClicks.linkDrops,
                DeskClicks.linkChangedAt, DeskClicks.desktopVersion, DeskClicks.desktopCaps, DeskClicks.postSeen,
                DeskClicks.unseenSaidTotal, DeskClicks.missesNow)) }
            runCatching { addAll(pressLines(TapBridge.recentNotes())) }
            runCatching { addAll(RunErrors.reportLines()) }     // issue 709: blocked actions, Lua errors and loot rolls, the whole run
        }
        return Facts(app, addons, game, device, settings)
    }

    /**
     * DS Forever's logcat since [sinceMs]: EVERY process of the app (an app reads its own user's lines without a permission), not just
     * this one: a run of DS Forever that crashed and restarted, and its FATAL EXCEPTION, were cut out by --pid (issue #9)
     */
    fun logcat(sinceMs: Long): List<String> = runCatching {
        val since = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date(sinceMs))
        val p = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "threadtime", "-T", since))
        try { p.inputStream.bufferedReader().readLines() } finally { p.destroy() }
    }.getOrDefault(emptyList())

    /** the zip, written whole (temp + rename): the file, or null */
    fun save(ctx: Context, report: Report): File? = runCatching { writeZip(reportsDir(ctx), report) }.getOrNull()

    /** the zip, or the reason it could not be written (the notice says it) */
    fun saveOrWhy(ctx: Context, report: Report): Result<File> = runCatching {
        val dir = reportsDir(ctx)
        writeZip(dir, report).also { check(it.isFile && it.length() > 0) { "nothing was written to ${dir.path}" } }
    }

    fun writeZip(dir: File, report: Report): File {
        dir.mkdirs()
        val out = File(dir, "${report.name}.zip")
        val tmp = File(dir, "${report.name}.zip.part")
        ZipOutputStream(tmp.outputStream().buffered()).use { z ->
            for ((n, t) in report.files) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray(Charsets.UTF_8)); z.closeEntry() }
        }
        if (!tmp.renameTo(out)) { out.delete(); tmp.renameTo(out) }
        return out
    }
}

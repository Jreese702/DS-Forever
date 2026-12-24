package com.jrees.wowcompanion

import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * THE GRAPHICS DRIVER'S SHADER CACHE, ONE FOLDER PER DRIVER BUILD (issue 715, picked for the next test build 2026-12-17: "715 shader-cache
 * crash"). The game died about 9 s after reaching the world, twice at the same spot, with the Turnip driver's own assertion in logcat
 * ("F libc ... disk_cache_os.c ... Mesa cache keys mismatch!"), and DS Forever called it "closed normally (status 0)". The container ran
 * Mesa's shader disk cache (MESA_SHADER_CACHE_DISABLE=false, MAX_SIZE 512MB) with NO folder of its own, so every driver - the default
 * Turnip-WoW-scheduler-test, the Mesa 26.3.1 and DD-Turnip test drivers, a rebuilt default - read and wrote the same
 * <container home>/.cache/mesa_shader_cache. A release Mesa takes an entry whose driver keys do not match as a miss; the default driver
 * is a local test build with its assertions on, so it aborts instead. The verifier's correction: a damaged entry OR one another driver
 * build wrote are both likely, so:
 *
 * - each driver BUILD gets its own folder ([key]: the driver's folder name plus a hash of its meta.json and its library's size and
 *   time, [identity]), passed as MESA_SHADER_CACHE_DIR; a driver change, or the same driver unpacked anew, never reads another build's
 *   entries. MESA_SHADER_CACHE_MAX_SIZE stays 512MB and counts per folder, so at most [KEEP] folders are kept ([prepare] removes the
 *   least recently used ones);
 * - the old shared folder is cleared ONCE, at the first Play after this update ([OLD_CLEARED] marks it done);
 * - a game end that shows a Mesa disk-cache abort ([mesaCacheAbort], in the game's own output or logcat's fatal lines near the end:
 *   [endCrash]) marks the folder that run used ([markClear]); the next Play clears it before the game starts.
 *
 * Rebuilding the driver with its assertions off is out of scope here. Pure but for the files: the off-device tests drive it.
 */
object ShaderCache {
    /** the folders' parent, under the container home's .cache (Mesa adds its own "mesa_shader_cache" inside each one) */
    const val ROOT = "dsforever_shader_cache"
    /** the folders Mesa used before 715 when no MESA_SHADER_CACHE_DIR was set (multi-file, single-file and database caches) */
    val OLD = listOf("mesa_shader_cache", "mesa_shader_cache_sf", "mesa_shader_cache_db")
    /** in [ROOT]: the old shared folders were cleared once */
    const val OLD_CLEARED = ".old-shared-cleared"
    /** in a driver's folder: a game end showed a Mesa disk-cache abort, clear this folder at the next Play */
    const val CLEAR_NEXT = ".clear-next"
    /** the driver folders kept (the one in use and the one before it: switching back to it keeps its compiled shaders) */
    const val KEEP = 2
    /** how far before the game's end a fatal line still counts as the end's cause */
    const val END_WINDOW_MS = 10_000L

    /** the folder the last Play gave the game (null = no Play in this process) */
    @Volatile var current: File? = null
        private set

    // ------------------------------------------------------------------ the folder

    /**
     * a driver build's identity: its meta.json's text and its library's size and time (a rebuilt or newly unpacked driver = a new one);
     * [fallback] when the driver has no folder (the phone's own driver: the system's build fingerprint)
     */
    fun identity(driverDir: File?, fallback: String): String {
        val meta = driverDir?.let { File(it, "meta.json") }?.takeIf { it.isFile } ?: return "system:$fallback"
        val text = runCatching { meta.readText() }.getOrDefault("")
        val lib = runCatching { org.json.JSONObject(text).optString("libraryName") }.getOrNull()
            ?: Regex("\"libraryName\"\\s*:\\s*\"([^\"]*)\"").find(text)?.groupValues?.get(1) ?: ""
        val so = if (lib.isEmpty()) null else File(driverDir, lib).takeIf { it.isFile }
        return "meta:$text|lib:$lib:${so?.length() ?: -1}:${so?.lastModified() ?: -1}"
    }

    /** the folder's name: the driver's name (safe characters, 40 at most) and 12 hex of the identity's SHA-256 */
    fun key(driver: String, identity: String): String {
        val name = driver.replace(Regex("[^A-Za-z0-9._-]"), "_").take(40).ifEmpty { "driver" }
        val h = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
        return name + "-" + h.take(6).joinToString("") { "%02x".format(it) }
    }

    /** what [prepare] did, for the launch's log line */
    data class Prepared(val dir: File, val new: Boolean, val oldCleared: Long?, val clearedAfterAbort: List<String>, val removed: List<String>) {
        fun line(): String = buildString {
            append("shader cache: ${dir.name} (${if (new) "new" else "kept"})")
            if (oldCleared != null) append("; the old shared cache cleared once (${oldCleared / (1024 * 1024)} MB)")
            if (clearedAfterAbort.isNotEmpty()) append("; cleared after the last game's shader cache abort: ${clearedAfterAbort.joinToString()}")
            if (removed.isNotEmpty()) append("; older driver caches removed: ${removed.joinToString()}")
        }
    }

    /**
     * BEFORE A PLAY: [home] = the container's home (HOME of the game's processes), [key] = this start's driver build ([key]). Clears the
     * old shared folders once, clears every driver folder a game end marked ([CLEAR_NEXT]), makes this build's folder (Mesa only makes
     * the last part of the path), marks it used now and keeps the [KEEP] most recently used. Returns the folder for MESA_SHADER_CACHE_DIR.
     */
    fun prepare(home: File, key: String, now: Long = System.currentTimeMillis()): Prepared = synchronized(LOCK) {
        val cache = File(home, ".cache")
        val root = File(cache, ROOT).apply { mkdirs() }
        var oldCleared: Long? = null
        val done = File(root, OLD_CLEARED)
        if (!done.isFile) {
            var bytes = 0L
            for (n in OLD) {
                val d = File(cache, n)
                if (d.exists()) { bytes += sizeOf(d); d.deleteRecursively() }
            }
            runCatching { done.writeText("$now\n") }
            oldCleared = bytes
        }
        val dirs = root.listFiles { f -> f.isDirectory }.orEmpty()
        val cleared = ArrayList<String>()
        for (d in dirs) if (File(d, CLEAR_NEXT).exists()) {
            // emptying a folder stamps it "now": keep its own last-used time, so an older driver's cleared folder never outranks the
            // one used before this Play when the [KEEP] most recent are chosen below
            val used = d.lastModified()
            d.listFiles().orEmpty().forEach { it.deleteRecursively() }
            d.setLastModified(used)
            cleared += d.name
        }
        val dir = File(root, key)
        val new = !dir.isDirectory
        dir.mkdirs()
        dir.setLastModified(now)
        val others = root.listFiles { f -> f.isDirectory && f.name != key }.orEmpty().sortedByDescending { it.lastModified() }
        val removed = others.drop(KEEP - 1).map { it.deleteRecursively(); it.name }
        current = dir
        Prepared(dir, new, oldCleared, cleared, removed)
    }

    /**
     * [prepare] and [clearAll] never run at once (review of the 715 follow-up): a Play pressed while the player's clear deletes waits for
     * it and then makes its folder anew; a clear started while a Play prepares waits, then sees the launch under way and deletes nothing
     */
    private val LOCK = Any()

    /** a game end showed a Mesa disk-cache abort: [dir] (the last Play's folder) is cleared at the next Play. False = nothing to mark */
    fun markClear(dir: File? = current): Boolean =
        dir != null && dir.isDirectory && runCatching { File(dir, CLEAR_NEXT).writeText("${System.currentTimeMillis()}\n"); true }.getOrDefault(false)

    // ------------------------------------------------------------------ the player's clear (Settings > General > Graphics)

    /*
     * ISSUE 715'S FOLLOW-UP (picked 12-18, "Leftover small fixes"): Settings > General > Graphics > Shader cache, a Clear button that
     * deletes the per-driver folders [prepare] made (and Mesa's old shared ones, should any be there again), only while the game is
     * not running, after a second tap within [ClearButton.ARM_MS] (the app's own Tap again, as Reload game UI), with a short word
     * after. The game compiles its shaders again at the next Play (slower loads once). [OLD_CLEARED] stays: the one-time clear is done.
     */
    /** the container's home as the launcher's ImageFs has it (<files>/imagefs/home/xuser, a link to the container's own folder) */
    fun containerHome(filesDir: File): File = File(filesDir, "imagefs/home/xuser")

    /** the row is offered only inside the launcher (it runs the game's container and so its shader cache) */
    fun rowShown(): Boolean = LauncherHooks.pkg != null

    /** what [clearAll] deleted: folders and bytes; [refused] = the game was running or on its way by then, nothing deleted */
    data class Cleared(val folders: Int, val bytes: Long, val refused: Boolean = false) {
        fun line(): String = if (refused) "shader cache: the player's clear refused (the game is running or starting)"
            else "shader cache: cleared by the player ($folders folder${if (folders == 1) "" else "s"}, ${bytes / (1024 * 1024)} MB)"
    }

    /**
     * the game uses its shader cache now or is about to (review of the 715 follow-up): its screen is up ([gameUp]), a restart's game is on
     * its way ([restarting]) or a Play is under way ([playPressAtMs] != 0: LauncherHooks sets it at the press, before [prepare], and
     * clears it when the launch stops or the launcher's screen is back in front)
     */
    fun gameBusy(gameUp: Boolean, restarting: Boolean, playPressAtMs: Long): Boolean = gameUp || restarting || playPressAtMs != 0L

    /**
     * deletes every driver build's folder under [ROOT] and Mesa's old shared folders in [home]'s .cache; never makes a folder. [busy] is
     * asked again here, under the lock [prepare] takes too: a game that started since the press keeps its folder (refused, nothing deleted)
     */
    fun clearAll(home: File, busy: () -> Boolean = { false }): Cleared = synchronized(LOCK) {
        if (busy()) return@synchronized Cleared(0, 0L, refused = true)
        val cache = File(home, ".cache")
        if (!cache.isDirectory) return@synchronized Cleared(0, 0L)
        var n = 0; var bytes = 0L
        val dirs = File(cache, ROOT).listFiles { f -> f.isDirectory }.orEmpty().toList() +
            OLD.map { File(cache, it) }.filter { it.exists() }
        for (d in dirs) { bytes += sizeOf(d); d.deleteRecursively(); n++ }
        Cleared(n, bytes)
    }

    /**
     * the Clear button's own state (pure over the clock: the tests drive it): the first press arms it ("Tap again" for [ARM_MS]), the
     * second clears; never while the game runs ("Close the game first"); the outcome's word for [NOTE_MS]
     */
    class ClearButton {
        enum class Press { ARMED, CLEAR, BLOCKED, BUSY }
        private var armedAt = 0L
        private var noteAt = 0L
        private var note: String? = null
        var busy = false; private set
        fun press(now: Long, gameRunning: Boolean): Press {
            if (busy) return Press.BUSY
            if (gameRunning) { armedAt = 0L; say(BLOCKED, now); return Press.BLOCKED }
            if (armedAt != 0L && now - armedAt < ARM_MS) { armedAt = 0L; note = null; busy = true; return Press.CLEAR }
            armedAt = now; note = null
            return Press.ARMED
        }
        /** the clear ended: [c] what it deleted, null = it failed */
        fun done(now: Long, c: Cleared?) {
            busy = false
            say(when { c == null -> FAILED; c.refused -> BLOCKED; c.folders == 0 -> NOTHING; else -> CLEARED }, now)
        }
        private fun say(w: String, now: Long) { note = w; noteAt = now }
        /** the button's words now */
        fun word(now: Long): String = when {
            busy -> CLEARING
            armedAt != 0L && now - armedAt < ARM_MS -> TAP_AGAIN
            else -> CLEAR
        }
        /** the word beside the button now (null = none) */
        fun note(now: Long): String? = note?.takeIf { now - noteAt < NOTE_MS }
        /** the button is armed now (drawn pressed) */
        fun armed(now: Long): Boolean = !busy && armedAt != 0L && now - armedAt < ARM_MS
    }
    const val ARM_MS = 3_000L
    const val NOTE_MS = 3_000L
    const val ROW_ID = "Shader cache"
    const val CLEAR = "Clear"
    const val TAP_AGAIN = "Tap again"
    const val CLEARING = "Clearing"
    const val CLEARED = "Cleared"
    const val NOTHING = "Nothing to clear"
    const val BLOCKED = "Close the game first"
    const val FAILED = "Couldn't clear"

    private fun sizeOf(f: File): Long = runCatching { f.walkTopDown().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L)

    // ------------------------------------------------------------------ the game's end

    /** Mesa's shader disk cache stopping a process: the keys-mismatch assertion, or any disk_cache assertion / abort */
    fun mesaCacheAbort(line: String): Boolean =
        line.contains("Mesa cache keys mismatch", ignoreCase = true) ||
            (line.contains("disk_cache", ignoreCase = true) && Regex("(?i)assert|abort").containsMatchIn(line))

    /** a crash near the game's end: [shaderCache] = Mesa's disk cache stopped it, [signal] from a "Fatal signal N" line (0 = none seen) */
    data class Crash(val shaderCache: Boolean, val signal: Int, val line: String) {
        /** issue 753: Android's file handle check (bionic's fdsan, a fatal libc line: "fdsan: attempted to close file descriptor ...") */
        val fileCheck: Boolean get() = line.contains("fdsan: ")
    }

    private val FATAL_SIGNAL = Regex("""Fatal signal (\d+)""")

    /**
     * THE END'S CAUSE, FROM ITS LAST LINES: [lines] = the game's own output (GuestOutput, plain lines) and logcat's fatal lines near the
     * end (`logcat -v threadtime`). A logcat line counts when it is a fatal one (level F) from libc or the crash dumper (DEBUG) and not
     * from DS Forever's own process ([myPid]); a plain output line only when it is Mesa's disk-cache abort. Null = no crash seen.
     * Issue 753: Android's file handle check (fdsan) writes one such F libc line and ends the process, often with no "Fatal signal"
     * line after it; it is a crash of its own ([Crash.fileCheck]).
     */
    fun endCrash(lines: List<String>, myPid: Int = -1): Crash? {
        var mesa: String? = null
        var fatal: String? = null
        var signal = 0
        for (raw in lines) {
            val l = LogSieve.parse(raw)
            if (l != null) {
                if (l.level != 'F' || l.tag !in setOf("libc", "DEBUG")) continue
                if (myPid > 0 && l.pid == myPid.toString()) continue
                if (mesaCacheAbort(l.msg)) mesa = mesa ?: raw
                fatal = fatal ?: raw
                FATAL_SIGNAL.find(l.msg)?.let { if (signal == 0) signal = it.groupValues[1].toIntOrNull() ?: 0 }
            } else if (mesaCacheAbort(raw)) {
                mesa = mesa ?: raw
            }
        }
        if (mesa != null) return Crash(true, signal, mesa)
        return fatal?.let { Crash(false, signal, it) }
    }

    /**
     * logcat's fatal lines (libc and the crash dumper, level F) from [END_WINDOW_MS] before [endMs]: the app reads its own uid's lines, and
     * the game's processes run under it (ProblemReport.logcat). Empty when logcat cannot be read
     */
    fun logcatNearEnd(endMs: Long): List<String> = runCatching {
        val since = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date(endMs - END_WINDOW_MS))
        val p = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "threadtime", "-T", since, "libc:F", "DEBUG:F", "*:S"))
        try { p.inputStream.bufferedReader().readLines() } finally { p.destroy() }
    }.getOrDefault(emptyList())
}

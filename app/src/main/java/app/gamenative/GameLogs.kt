package app.gamenative

import android.util.Log
import com.jrees.wowcompanion.GameLife
import com.jrees.wowcompanion.ShaderCache
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import timber.log.Timber

/**
 * KEEP CRASH LOGS (the user, 2026-12-02: "I landed in stormwind and crashed on my thor"; their pick "Keep crash logs"). The game
 * truncates its own logs in `<game>/_forever_/Logs/` when it starts again, so a crash left nothing to read. CrashLogs covers only the
 * app's own exits.
 * - [keepLastSession]: before each game start (the Wine setup thread, before the exe runs), the previous session's `Logs/` *.log files
 *   (0-byte ones skipped; each one's LAST [FILE_CAP] bytes; [TOTAL_CAP] in all) and the newest [ERRORS_KEEP] files of `Errors/` are
 *   copied as-is into `Logs/LastSession/`, which replaces the previous copy (its [EXIT_FILE] stays).
 * - [ended]: when the game process ends, one line in `Logs/LastSession/exit.txt` (the last [EXIT_KEEP] kept): the time, the exit code
 *   or signal, how long it ran and who closed it; and one logcat line (tag DSFORK).
 * Files are copied byte for byte and never read or parsed here. Only `Logs/` and `Errors/` are listed: never WTF/ or login.txt.
 * Any failure is logged and never stops the launch.
 */
object GameLogs {
    const val FILE_CAP = 2L shl 20
    const val TOTAL_CAP = 10L shl 20
    const val ERRORS_KEEP = 3
    const val EXIT_KEEP = 20
    const val DIR = "LastSession"
    const val EXIT_FILE = "exit.txt"
    private const val TAG = "DSFORK"

    @Volatile private var startedAt = 0L
    @Volatile private var lastSession: File? = null

    /** the game's flavor folder (the exe's folder, holding Logs/) from the launch's working folder; null = not a game with Logs/ */
    fun flavorDir(workingDir: File?): File? =
        workingDir?.takeIf { File(it, "Logs").isDirectory || File(it, "Errors").isDirectory }

    /**
     * Before the exe starts: the previous session's logs into Logs/LastSession (see the class). Marks the start for [ended] even when
     * nothing could be copied. Returns the files copied (for the tests).
     */
    fun beforeLaunch(workingDir: File?, now: Long = System.currentTimeMillis()): List<File> {
        startedAt = now
        val flavor = flavorDir(workingDir)
        lastSession = flavor?.let { File(it, "Logs/$DIR") }
        if (flavor == null) return emptyList()
        return runCatching {
            val copied = keepLastSession(flavor)
            Timber.i("game logs: ${copied.size} kept in Logs/$DIR")
            copied
        }.getOrElse {
            Timber.w(it, "game logs: last session not kept")
            emptyList()
        }
    }

    /** the copy itself: the .log files of [flavor]/Logs and the newest of [flavor]/Errors into [flavor]/Logs/LastSession */
    fun keepLastSession(flavor: File, fileCap: Long = FILE_CAP, totalCap: Long = TOTAL_CAP, errorsKeep: Int = ERRORS_KEEP): List<File> {
        val logs = File(flavor, "Logs")
        val out = File(logs, DIR)
        if (!out.isDirectory && !out.mkdirs()) return emptyList()
        // the previous copy goes; the exit lines and the memory lines (GameMemLog.KEEP_NAMES) stay (they span sessions)
        out.listFiles()?.forEach { if (it.name != EXIT_FILE && it.name !in com.jrees.wowcompanion.GameMemLog.KEEP_NAMES) it.deleteRecursively() }
        val copied = ArrayList<File>()
        var left = totalCap
        // the newest first, so the cap drops the stalest
        for (f in candidates(logs, { it.name.endsWith(".log", ignoreCase = true) })) {
            if (left <= 0) break
            val n = minOf(fileCap, left)
            runCatching { copyTail(f, File(out, f.name), n) }.onSuccess { left -= it; copied += File(out, f.name) }
                .onFailure { Timber.w(it, "game logs: ${f.name} not kept") }
        }
        val errors = File(flavor, "Errors")
        val errOut = File(out, "Errors")
        for (f in candidates(errors, { true }).take(errorsKeep)) {
            if (left <= 0) break
            val n = minOf(fileCap, left)
            runCatching { errOut.mkdirs(); copyTail(f, File(errOut, f.name), n) }.onSuccess { left -= it; copied += File(errOut, f.name) }
                .onFailure { Timber.w(it, "game logs: Errors/${f.name} not kept") }
        }
        return copied
    }

    /** [dir]'s plain, non-empty files matching [keep], newest first (no symbolic links, no folders) */
    fun candidates(dir: File, keep: (File) -> Boolean): List<File> =
        (dir.listFiles() ?: emptyArray()).filter {
            it.isFile && it.length() > 0 && keep(it) && !Files.isSymbolicLink(it.toPath())
        }.sortedByDescending { it.lastModified() }

    /** the last [cap] bytes of [src] into [dst], written whole (temp + rename); the bytes copied */
    fun copyTail(src: File, dst: File, cap: Long): Long {
        val tmp = File(dst.parentFile, dst.name + ".part")
        var copied = 0L
        RandomAccessFile(src, "r").use { raf ->
            val len = raf.length()
            val from = if (len > cap) len - cap else 0L
            raf.seek(from)
            tmp.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                while (copied < cap) {
                    val r = raf.read(buf, 0, minOf(buf.size.toLong(), cap - copied).toInt())
                    if (r <= 0) break
                    o.write(buf, 0, r); copied += r
                }
            }
        }
        if (dst.exists()) dst.delete()
        if (!tmp.renameTo(dst)) { tmp.delete(); throw java.io.IOException("cannot write ${dst.name}") }
        dst.setLastModified(src.lastModified())
        return copied
    }

    /**
     * the game process ended with [status] ([closer]: who in DS Forever closed it, null = not us; [crash]: the fatal line GameLife.ended
     * found near the end, null = none - issue 753: a crash can end with status 0). Call on a background thread
     */
    fun ended(status: Int, closer: String?, crash: ShaderCache.Crash? = null, now: Long = System.currentTimeMillis()) {
        val ran = if (startedAt == 0L) -1L else (now - startedAt).coerceAtLeast(0L)
        val line = exitLine(status, closer, ran, now, crash)
        val crashed = if (closer == null && crash != null) " ${GameLife.describe(status, null, crash)}" else ""
        runCatching { Log.i(TAG, "game exit code=${code(status)} ran=${ranText(ran)}$crashed") }
        val dir = lastSession ?: return
        runCatching {
            if (!dir.isDirectory) dir.mkdirs()
            appendRotated(File(dir, EXIT_FILE), line, EXIT_KEEP)
        }.onFailure { Timber.w(it, "game logs: exit not recorded") }
    }

    /** the code in words: "N" or "N (signal S)" (128 + S as a shell reports it, or a negative S) */
    fun code(status: Int): String {
        val sig = when { status in 129..159 -> status - 128; status < 0 -> -status; else -> 0 }
        return if (sig > 0) "$status (signal $sig)" else "$status"
    }

    fun ranText(ms: Long): String = if (ms < 0) "unknown" else "${ms / 60_000}m${(ms / 1000) % 60}s"

    /** one exit.txt line: when, the code, how long it ran, how it was closed */
    fun exitLine(status: Int, closer: String?, ranMs: Long, now: Long, crash: ShaderCache.Crash? = null): String {
        val at = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(now))
        val how = when {
            closer != null -> "closed by DS Forever ($closer)"
            crash != null -> "NOT a normal close: ${GameLife.describe(status, null, crash)}"
            status == 0 -> "normal close"
            else -> "NOT a normal close"
        }
        return "$at code=${code(status)} ran=${ranText(ranMs)} $how"
    }

    /** [line] added to [file], the last [keep] lines kept, written whole (temp + rename) */
    fun appendRotated(file: File, line: String, keep: Int) {
        val old = if (file.isFile) file.readLines().filter { it.isNotBlank() } else emptyList()
        val lines = (old + line).takeLast(keep)
        val tmp = File(file.parentFile, file.name + ".part")
        tmp.writeText(lines.joinToString("\n", postfix = "\n"))
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) { tmp.delete(); throw java.io.IOException("cannot write ${file.name}") }
    }
}

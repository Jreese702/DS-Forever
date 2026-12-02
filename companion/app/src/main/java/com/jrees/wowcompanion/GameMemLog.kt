package com.jrees.wowcompanion

import java.io.File
import java.io.RandomAccessFile

/**
 * THE MEMORY LINES IN THE GAME FOLDER (fix/duo-vmem-budget, 2026-12-02: the Retroid Pocket Duo's logcat keeps only E-level lines, so
 * MemWatch's I-level WCMEM lines were gone after its Stormwind kills). Test builds only: while a game launched by DS Forever runs,
 * `<game>/<flavor>/Logs/LastSession/mem.txt` gets
 *  - one short sample every 5 s (MemWatch's tick, [sampleLine]): the device's available RAM, its free swap, the game's memory, DS
 *    Forever's own PSS and the GPU driver's total (kgsl) when MemWatch has already read it;
 *  - every other line MemWatch keeps in mem.log while it runs: the launch lines (the video memory caps), each pageout, each trim /
 *    low-memory warning from Android, each relief and stall.
 * At each launch ([newSession]) the last session's mem.txt becomes mem.prev.txt. The file is cut back to its newest [CAP_BYTES]
 * (at a line start) once it passes [CAP_BYTES] + [SLACK_BYTES]. Any failure is swallowed: never a launch or a watch stopped.
 *
 * LastSession is also feat/keep-game-logs' folder (GameLogs.keepLastSession replaces its contents before each start, keeping its
 * exit.txt): that copy must keep [KEEP_NAMES] as well, or the crashed session's mem.txt is gone at the next start.
 */
object GameMemLog {
    /** Logs/<DIR> (GameLogs.DIR on feat/keep-game-logs) */
    const val DIR = "LastSession"
    const val FILE = "mem.txt"
    const val PREV = "mem.prev.txt"
    /** the names a replace of Logs/LastSession must leave in place */
    val KEEP_NAMES = setOf(FILE, PREV)
    const val CAP_BYTES = 2L shl 20
    const val SLACK_BYTES = 256L shl 10

    /** the test-build flag (the off-device tests set their own) */
    @Volatile var testBuild: () -> Boolean = { ThirdPartyAddons.testBuild() }
    /** a game launched by DS Forever is booting or running (the launch window or the game screen up) */
    @Volatile var running: () -> Boolean = { LauncherHooks.gameUp() || LauncherHooks.launchAtMs > 0L }

    @Volatile private var file: File? = null

    fun sessionDir(flavor: File): File = File(flavor, "Logs/$DIR")

    /** a launch from [flavor] (the game's `_forever_` folder): the last mem.txt -> mem.prev.txt, a new mem.txt; null = not a test build */
    @Synchronized fun newSession(flavor: File?, now: Long = System.currentTimeMillis()): File? {
        file = null
        if (flavor == null || !runCatching { testBuild() }.getOrDefault(false)) return null
        val dir = sessionDir(flavor)
        if (!dir.isDirectory && !dir.mkdirs()) return null
        rotate(dir)
        val f = File(dir, FILE)
        file = f
        write(f, "session start", now)
        return f
    }

    /** [dir]'s mem.txt becomes mem.prev.txt (the older prev goes) */
    fun rotate(dir: File) {
        val cur = File(dir, FILE)
        if (!cur.isFile) return
        val prev = File(dir, PREV)
        if (prev.exists()) prev.delete()
        if (!cur.renameTo(prev)) cur.delete()
    }

    /** one line (stamped) while a session is on and the game runs */
    fun line(l: String, now: Long = System.currentTimeMillis()) {
        val f = file ?: return
        if (!runCatching { running() }.getOrDefault(false)) return
        synchronized(this) { if (file === f) runCatching { write(f, l, now) } }
    }

    /** the session's file now (tests), null = none */
    fun current(): File? = file

    private fun write(f: File, l: String, now: Long) {
        val stamp = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date(now))
        java.io.FileOutputStream(f, true).use { it.write(("$stamp ${l.replace('\n', ' ')}\n").toByteArray()) }
        if (f.length() > CAP_BYTES + SLACK_BYTES) capTo(f, CAP_BYTES)
    }

    /** [f] cut to its newest [cap] bytes, from the first line start in them (temp + rename). Pure java.io (the tests) */
    fun capTo(f: File, cap: Long) {
        val len = f.length()
        if (len <= cap) return
        val bytes = ByteArray(cap.toInt())
        RandomAccessFile(f, "r").use { it.seek(len - cap); it.readFully(bytes) }
        val nl = bytes.indexOf('\n'.code.toByte())
        val from = if (nl in 0 until bytes.size - 1) nl + 1 else 0
        val tmp = File(f.path + ".part")
        tmp.outputStream().use { it.write(bytes, from, bytes.size - from) }
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    /** the 5 s sample: "mem avail 812 MB, swap free 410/6144 MB, game 3950 MB (13, rss), dsf pss 410 MB, gpu 1880 MB" (-1 = not read) */
    fun sampleLine(availMb: Long, swapFreeMb: Long, swapTotalMb: Long, game: String, pssMb: Long, gpuMb: Long): String = buildString {
        append("mem avail ").append(if (availMb >= 0) "$availMb MB" else "?")
        append(", swap free ").append(if (swapFreeMb >= 0 && swapTotalMb >= 0) "$swapFreeMb/$swapTotalMb MB" else "?")
        append(", ").append(game)
        append(", dsf pss ").append(if (pssMb >= 0) "$pssMb MB" else "?")
        if (gpuMb >= 0) append(", gpu ").append(gpuMb).append(" MB")
    }
}

package com.jrees.wowcompanion

import android.os.Handler
import android.os.HandlerThread
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile

/**
 * Reads the WoW client's own log and reassembles the addon's JSON messages.
 *
 * WHY POLLING AND NOT FileObserver: the file is written by a Wine process under GameNative and
 * now lives in that app's private data directory, which this app can only reach through `su` --
 * inotify is not available across that boundary at all. Polling is cheap here because the addon
 * only writes when something changed, and each poll asks for the size before any bytes.
 *
 * MEASURED FACTS THIS CLASS EXISTS TO HANDLE:
 *  - General.log is block-buffered at ~48 KiB, so data arrives in BURSTS, not a trickle. A
 *    single read can yield tens of thousands of lines; parse off the UI thread.
 *  - The file is TRUNCATED TO ZERO every time the client launches. Detect that (size < offset)
 *    and resync from 0 rather than reading garbage.
 *  - The engine's own [N][Lua] chatter shares the file, hence the WCB1 magic prefix.
 *  - Long payloads are fragmented as part i/n and must be reassembled before parsing.
 *  - The addon's sequence number increments BEFORE each write, so a gap in seq means a line
 *    was refused (a secret leaked into it) -- surface that rather than silently losing state.
 */
class LogTail(
    initialPath: String,
    private val onMessage: (JSONObject) -> Unit,
    private val onStatus: (String) -> Unit,
    /** the logs to follow (LogFollow), the first read first; null = DEFAULT_PATH's pair (GameNative + WoW Forever's usual folder).
     *  The private share passes the ONE log GameLocator found on the device (Home, 2026-10-02: no hard-coded paths there). */
    follow: List<String>? = null,
    /** the bottom screen comes straight back (BottomSync): a rebuilt host's reader goes on from the old one's place when it is still
     *  the same log ([resumeOffset], checked at the first plain read); null = from byte 0 as always */
    resume: Place? = null,
    /** issue 612: a fresh reader (no place to go on from) starts at the log's last [MAX_READ] while this says so - the host's "the game
     *  is closed": the start screen's log is the LAST session's, never read whole again. Asked on this reader's thread; by default
     *  never (from byte 0, as before) */
    private val capBacklog: () -> Boolean = { false },
    /** fix/log-trim A: the plain reader frees what it has read ([LogTrim]: a punched hole, truncation where that is refused); null =
     *  never (the give-back reader: it reads for a moment from an older place than the host's own reader keeps) */
    private val trim: LogTrim.Trimmer? = LogTrim.NATIVE,
    /** where a trim keeps the last part it frees (General.prev.log, the one before as General.prev2.log); null = nothing kept */
    private val keepDir: File? = File(KEEP_DIR),
    /** elapsedRealtime (the off-device tests give their own) */
    private val clock: () -> Long = { android.os.SystemClock.elapsedRealtime() },
) : LogSource {
    /** the log being read: DEFAULT_PATH follows whichever game wrote last (LogFollow); any other path is read as given */
    @Volatile private var path = initialPath
    private val candidates = follow?.takeIf { it.isNotEmpty() }
        ?: if (initialPath == DEFAULT_PATH) listOf(DEFAULT_PATH, WOWFOREVER_PATH) else listOf(initialPath)
    private var followAt = 0L
    // fix/log-trim: made at the first use, so the off-device tests can build a reader and drive its plain read ([pollOnce]) with
    // no Android thread
    private val thread by lazy { HandlerThread("logtail").apply { start() } }
    private val handler by lazy { Handler(thread.looper) }
    private var offset = 0L
    /** the last plain read filled [MAX_READ] (a backlog still to read: [delayAfter]) */
    private var filled = false
    private var carry = ""                       // partial trailing line between reads
    /** #358: the first bytes of a UTF-8 letter the last read cut short (Utf8Cut), joined to the next read before it is decoded */
    private var byteCarry = Utf8Cut.EMPTY
    /** issue #231 (diagnostics only): bytes fed since start, and when the last read brought any */
    @Volatile private var bytesFed = 0L
    @Volatile private var lastFedAt = 0L
    @Volatile private var running = false
    /** no byte read from this log yet: the first plain read decides where it starts ([freshStart]); a follow switch sets it again */
    private var fresh = true
    /** the old reader's place, looked at once by the first plain read ([poll]) */
    private var resumeFrom: Place? = resume
    /** where a new reader would go on from: kept after every [feed] (this thread), read by the host at its end */
    @Volatile private var placeNow: Place? = null

    /** the WCB1 parser (Wcb1Assembler: shared with Streaming's bridge copy of the PC's log) */
    private val docs = Wcb1Assembler(onMessage, onStatus)

    override val kind get() = "local"

    override fun start() {
        running = true
        handler.post(pump)
    }

    override fun stop() {
        running = false
        try { shell?.destroy() } catch (_: Throwable) {}
        shell = null
        handler.removeCallbacksAndMessages(null)
        thread.quitSafely()
    }

    /**
     * THE BOTTOM SCREEN KEPT WHILE AWAY (BottomSync, 2026-11-25: a minimize or a sleep parks the host): no more polls, everything kept
     * - the offset, the partial line, the cut letter, the half-joined documents, the thread. Run on this reader's own thread, after a
     * poll under way (never two pumps).
     */
    override fun pause() {
        handler.post { running = false; handler.removeCallbacks(pump) }
    }

    /** back: the polls go on from the same place - only what the add-on wrote while away is read (never from byte 0) */
    override fun resume() {
        handler.post { if (!running) { running = true; handler.removeCallbacks(pump); handler.post(pump) } }
    }

    override fun place(): Place? = placeNow

    private val pump = object : Runnable {
        override fun run() {
            if (!running) return
            try { follow(); poll() } catch (t: Throwable) { onStatus("tail error: ${t.message}") }
            // smoothness B had it every 20 ms inside the launcher (plain IO there is cheap). TEST BUILD 1529 (the user's pick 2026-11-24,
            // "Lighter add-ons + log" = "Slower log polling, ..."): [POLL_MS] everywhere - 20 wake-ups a second instead of 50 on the
            // big cores beside the game; a document waits 25 ms on average for its read instead of 10 (LogTailPollTest measures it), under
            // the add-on's own 0.2 s flush and the bottom screen's paced 33 ms frame
            // (the 1530 audit: a read that filled MAX_READ is a backlog - a fresh tail on a long log - and the next comes at 1528's 20 ms,
            // so catching up is not 2.5x slower; the steady state stays [POLL_MS])
            if (running) handler.postDelayed(this, delayAfter(filled))
        }
    }

    /**
     * The log now lives inside GameNative's private data directory, which this app cannot open
     * with plain file IO however many permissions it holds -- another app's data dir is not
     * reachable without root. So a path under /data/ is read through `su` instead. Root is
     * already a hard requirement here (input injection needs it), so this adds no new one.
     */
    // The second game, the standalone "WoW Forever" app, keeps its game folder on SHARED storage
    // (/storage/emulated/0/WoW Forever/...). This app can open that with plain IO (All files access), but the root reader stays the
    // first choice there too: it alone carries the backlog cap, the seeking read and the reclaim with its kept copies. Plain IO is
    // the fallback when root reads keep failing (tracking: "keep su as a fallback" - here the other way round, for those reasons).
    // RootPolicy: inside the fork (no root there) shared storage is read with plain IO only; fix/log-trim: that read trims the log too
    // (LogTrim: a hole punched in what was read, truncation where the file system refuses the punch)
    private val needsRoot get() = RootPolicy.allowed && (path.startsWith("/data/") || path.startsWith("/storage/emulated/"))
    private var rootFails = 0
    private var plainSaid = false

    /**
     * Every FOLLOW_MS: the candidates' last-modified times (one line through the same root shell, or plain IO when root reads
     * fail), and a switch to the log written most recently (LogFollow). A switch starts the new log from its end-capped backlog,
     * exactly as a client restart does.
     */
    private fun follow() {
        if (candidates.size < 2) return
        val now = clock()
        if (followAt != 0L && now - followAt < FOLLOW_MS) return
        followAt = now
        val mt = (if (rootFails < ROOT_GIVE_UP) rootMtimes() else null)
            ?: candidates.associateWith { p -> File(p).let { if (it.exists()) it.lastModified() / 1000 else -1L } }
        val next = LogFollow.pick(path, mt)
        if (next == path) return
        path = next
        offset = 0; carry = ""; byteCarry = Utf8Cut.EMPTY; docs.reset(); fresh = true
        reclaimedTo = -1; reclaimAt = 0
        trimReset()
        onStatus("following the game's log: ${if (next == DEFAULT_PATH) "GameNative" else "WoW Forever"}")
        android.util.Log.i("WCLOG", "following $next (mtimes $mt)")
    }

    private fun rootMtimes(): Map<String, Long>? {
        val p = ensureShell() ?: return null
        val d = "$"
        // bounded (Map's review): a stat hung on busy shared storage must not hang this thread, and with it every document
        val probes = candidates.joinToString(":") { "${d}(timeout 1 stat -c %Y '$it' 2>/dev/null || echo -1)" }
        return try {
            p.outputStream.write("echo \"WCMT:$probes\"\n".toByteArray()); p.outputStream.flush()
            val ins = p.inputStream
            val line = StringBuilder()
            while (true) {
                val b = ins.read()
                if (b < 0) { shell = null; return null }
                if (b == '\n'.code) break
                line.append(b.toChar())
            }
            LogFollow.parse(line.toString(), candidates)
        } catch (t: Throwable) { shell = null; null }
    }

    // ---- ONE PERSISTENT ROOT SHELL, not one per poll.
    // Polling used to spawn `su` every 250 ms. That works, but a fork is ~10-20 ms of real work
    // and the cost scales with the refresh rate -- at the 100 ms poll the map now needs, it is
    // ten Magisk grants a second purely to ask "has the file grown?". One long-lived shell
    // costs a single grant for the whole session and makes the poll almost free, which is what
    // lets the poll interval come down at all.
    //
    // --mount-master is NOT optional. Magisk runs su in the CALLING app's mount namespace
    // ("su: use namespace of pid=..."), and Android's app-data isolation blanks out other
    // packages' /data/data there -- from inside this app's namespace /data/data/app.gamenative
    // does not exist at all. su is granted, the stat simply finds nothing, and the room sits on
    // "waiting for the game" forever.
    private var shell: Process? = null

    private fun ensureShell(): Process? {
        val s = shell
        if (s != null && s.isAlive) return s
        if (!RootPolicy.allowed) return null
        return try {
            Runtime.getRuntime().exec(arrayOf("su", "--mount-master")).also { shell = it }
        } catch (t: Throwable) {
            onStatus("root shell failed: ${t.message}"); shell = null; null
        }
    }

    /**
     * size, then exactly the bytes past [from].
     *
     * The shell announces a BYTE COUNT and then emits exactly that many bytes, so the reply is
     * framed and the reader never has to scan for a sentinel inside the payload -- a sentinel
     * could in principle occur in the log text, and `head -c N` also caps the read if the file
     * grew between the stat and the tail.
     * stderr is silenced on every command: anything it printed would land in the middle of the
     * byte stream and corrupt the very fragments this class exists to reassemble.
     *
     * @return (file size, the offset the bytes ACTUALLY start at, the bytes), or null.
     *
     * TWO THINGS THIS HAS TO GET RIGHT, both learned from a 296 MB log that was 94% hole:
     *
     * THE BACKLOG CAP LIVES IN THE SHELL, NOT AFTER THE READ. This used to probe with the
     * current offset first and apply the MAX_READ skip only afterwards -- so a fresh start
     * (offset 0) against a large log asked for the WHOLE file in one ByteArray. Harmless while
     * the log was small at launch; once the reclaim made the apparent size permanent it was a
     * 296 MB allocation, an OutOfMemoryError on every poll, and a dead map. The shell now
     * moves the start forward itself and reports where it actually began.
     *
     * READ BY SEEKING. `tail -c +N` reads THROUGH everything before N, and after a reclaim most
     * of the file is a sparse hole: measured 407 ms per poll, on a poll meant to run every
     * 50 ms. `dd iflag=skip_bytes,count_bytes` seeks, is byte-exact (checked against tail on
     * the live log) and took 44 ms for 50 KB.
     */
    private fun rootRead(from: Long): Triple<Long, Long, ByteArray>? {
        val p = ensureShell() ?: return null
        val d = "$"          // so the shell's own $ never collides with Kotlin's templates
        val script =
            "S=${d}(timeout 1 stat -c %s '$path' 2>/dev/null || echo -1); F=$from; " +
                "if [ ${d}S -gt ${d}F ]; then N=${d}((S-F)); else N=0; fi; " +
                "if [ ${d}N -gt $MAX_READ ]; then F=${d}((S-$MAX_READ)); N=$MAX_READ; fi; " +
                "echo \"WCSZ:${d}S:${d}N:${d}F\"; " +
                // EXACTLY N bytes, always (2026-10-06 20:49, the user: "the companion app Greys out and won't reconnect until I
                // restart the app"): a reclaim empties the file in the background, and when that lands between the stat above and
                // this read, dd stops early, the reader below waited for bytes that never came and the poll thread hung for good.
                // Short output is padded with NULs (feed() drops them; the next poll sees the shrunken size and resyncs)
                "[ ${d}N -gt 0 ] && { dd if='$path' iflag=skip_bytes,count_bytes " +
                "skip=${d}F count=${d}N bs=65536 2>/dev/null; cat /dev/zero 2>/dev/null; } | head -c ${d}N\n"
        // and a watchdog: any read that has not finished in READ_TIMEOUT_MS kills the shell, so the blocked read returns and the
        // next poll opens a fresh one - a hang can no longer outlive a few seconds
        val dog = watchdog.schedule({ try { p.destroy() } catch (_: Throwable) {} }, READ_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
        return try {
            val out = p.outputStream
            out.write(script.toByteArray()); out.flush()
            val ins = p.inputStream

            // header line, read a byte at a time -- it is ~30 bytes and must not over-read
            val hdr = StringBuilder()
            while (true) {
                val b = ins.read()
                if (b < 0) { shell = null; return null }
                if (b == '\n'.code) break
                hdr.append(b.toChar())
            }
            val parts = hdr.toString().trim().removePrefix("WCSZ:").split(':')
            if (parts.size != 3) return null
            val size = parts[0].toLongOrNull() ?: return null
            val n = parts[1].toIntOrNull() ?: return null
            val start = parts[2].toLongOrNull() ?: return null
            if (n <= 0) return Triple(size, start, ByteArray(0))

            val buf = ByteArray(n)
            var got = 0
            while (got < n) {
                val r = ins.read(buf, got, n - got)
                if (r < 0) { shell = null; return null }
                got += r
            }
            Triple(size, start, buf)
        } catch (t: Throwable) {
            shell = null
            onStatus("root read failed: ${t.message}"); null
        } finally {
            dog.cancel(false)
        }
    }

    private val watchdog = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "logtail-dog").apply { isDaemon = true } }

    private fun poll() {
        filled = false                            // (set again only by a plain read that fills MAX_READ)
        // a path plain IO cannot open (another app's /data/data) is root's only; a shared-storage one falls back after ROOT_GIVE_UP
        // failed root reads in a row (su denied or gone), once said in the status line
        if (needsRoot && (rootFails < ROOT_GIVE_UP || path.startsWith("/data/"))) { resumeFrom = null; pollRoot(); return }
        if (needsRoot && !plainSaid) { plainSaid = true; onStatus("root reads failing: reading the log directly") }
        val f = File(path)
        if (!f.exists()) { onStatus("waiting for game"); return }
        val len = f.length()
        // BottomSync: a rebuilt host's reader goes on from the old reader's place - the same log, as long, the same bytes before it
        resumeFrom?.let { p ->
            resumeFrom = null
            val there = if (p.path == path && p.tail.isNotEmpty() && len >= p.offset) runCatching {
                RandomAccessFile(f, "r").use { raf -> raf.seek(p.offset - p.tail.size); ByteArray(p.tail.size).also { raf.readFully(it) } }
            }.getOrNull() else null
            val at = resumeOffset(p, path, len, there)
            // (the review: the half-joined documents go on too - an n-part one split by the place joins here - and the place is
            // this reader's own until it reads more, so a second rebuild before any new byte still goes on from it)
            if (at > 0L) { offset = at; carry = p.carry; byteCarry = p.byteCarry; docs.adopt(p.parts, p.seq); placeNow = p; trimReset() }
            android.util.Log.i("WCLOG", if (at > 0L) "the reader goes on at byte $at (${len - at} bytes to read)" else "the log is not the old reader's: read from the start")
        }
        // issue 612: a fresh reader with no place to go on from, the game closed, starts at the old log's last part (the root reader's
        // own cap): the start screen replayed the whole last session from byte 0 and filled the Java heap. A resumed reader keeps its place
        if (fresh) {
            fresh = false
            if (offset == 0L) {
                val at = freshStart(len, capBacklog())
                if (at > 0L) { offset = at; carry = ""; byteCarry = Utf8Cut.EMPTY; android.util.Log.i("WCLOG", "the game is closed: the old log's last ${len - at} bytes only") }
            }
        }
        if (len < offset) {
            // fix/log-trim A: just after OUR truncation the file reads 0 until the game's next write lands at its own offset (past ours):
            // keep the offset and wait - never a client restart. Anything else is one (the client relaunched: file truncated)
            if (LogTrim.shrunk(len, offset, truncatedAt) == LogTrim.Shrunk.WAIT) return
            offset = 0; carry = ""; byteCarry = Utf8Cut.EMPTY; docs.reset()
            trimReset()
            onStatus(RESTARTED)
        }
        if (truncatedAt >= 0 && len > offset) truncatedAt = -1      // the game wrote again after our truncation: past the hole
        if (len == offset) return
        RandomAccessFile(f, "r").use { raf ->
            raf.seek(offset)
            val buf = ByteArray((len - offset).coerceAtMost(MAX_READ).toInt())
            val n = raf.read(buf)
            if (n <= 0) return
            filled = n.toLong() >= MAX_READ
            offset += n
            // fix/log-trim A: a read that is ALL NULs (the hole a truncation leaves before the game's next write, or a rebuilt reader
            // going through a trimmed log from byte 0) is skipped without decoding a byte; NULs inside a read go in feed()
            if (allNul(buf, n)) { trimRead(n.toLong(), len); return }
            feed(buf, n)
            trimRead(n.toLong(), len)
        }
    }

    // ---- TRIMMING THE LOG WITHOUT ROOT (fix/log-trim A: LogTrim) --------------------------------------------------------------
    /** bytes read since the last trim */
    private var readSinceTrim = 0L
    /** the hole punched so far: [0, punchedTo) of this log is freed */
    private var punchedTo = 0L
    /** the punch works on this log (null = not tried yet, false = refused: the truncation fallback) */
    private var punchWorks: Boolean? = null
    /** neither works here (no library, no write access): this log is never trimmed */
    private var trimDead = false
    /** the offset OUR truncation emptied the log at, until the game wrote past it again; -1 = none */
    private var truncatedAt = -1L
    /** the truncation fallback kept its copy for this turn already (a retry after the game wrote meanwhile copies nothing again) */
    private var keptForTruncate = false

    /** a new log, a restart or another place in it: the trim starts over (what was punched is not known any more) */
    private fun trimReset() {
        readSinceTrim = 0; punchedTo = 0; punchWorks = null; trimDead = false; truncatedAt = -1; keptForTruncate = false
    }

    /** after a plain read of [n] bytes ([len] = the size it saw): a trim when one is due ([LogTrim.due]) */
    private fun trimRead(n: Long, len: Long) {
        val t = trim ?: return
        if (trimDead) return
        readSinceTrim += n
        if (!LogTrim.due(readSinceTrim, docs.pending())) return
        if (punchWorks != false) {
            val r = LogTrim.punchRange(punchedTo, offset)
            if (r == null) { readSinceTrim = 0; return }
            keepFreed(r.first, r.second)
            val rc = runCatching { t.punch(path, r.first, r.second - r.first) }.getOrDefault(LogTrim.ENOSYS)
            when {
                rc == 0 -> {
                    punchWorks = true; punchedTo = r.second; readSinceTrim = 0
                    trimSaid(LogTrim.line("punched", r.first, r.second, len))
                    return
                }
                LogTrim.unsupported(rc) && punchWorks == null && !LogTrim.TRUNCATE_FALLBACK -> {
                    // fix/1047-freeze: never empty the log where the punch is refused (an SD card's exFAT / FAT: the game's next write
                    // zero-fills up to its offset and freezes the top screen for seconds) - this log is not trimmed, as in 1.0.46
                    punchWorks = false; trimDead = true
                    runCatching { android.util.Log.i("WCLOG", "log punch refused here ($rc): the log is not trimmed (no truncation)") }
                    trimSaid("log not trimmed: punch $rc, no truncation")
                    return
                }
                LogTrim.unsupported(rc) && punchWorks == null -> {
                    punchWorks = false
                    runCatching { android.util.Log.i("WCLOG", "log punch refused here ($rc): trimming by truncation") }
                }
                else -> { trimDead = true; trimSaid("log not trimmed: punch $rc"); return }
            }
        }
        // the fallback: empty the file at a line boundary with nothing half-read, read to its very end; the native call checks the size
        // again right before the ftruncate. Not now: the next read tries again (readSinceTrim stays due)
        if (!LogTrim.truncateNow(offset, len, carry.isEmpty() && byteCarry.isEmpty())) return
        if (!keptForTruncate) { keptForTruncate = true; keepFreed((offset - LogTrim.EVERY_BYTES).coerceAtLeast(0L), offset) }
        val rc = runCatching { t.truncateIfSize(path, offset) }.getOrDefault(LogTrim.ENOSYS)
        when (rc) {
            0 -> { truncatedAt = offset; readSinceTrim = 0; keptForTruncate = false; trimSaid(LogTrim.line("emptied", 0L, offset, len)) }
            LogTrim.EAGAIN -> {}                                   // the game wrote meanwhile: the next read
            else -> { trimDead = true; trimSaid("log not trimmed: truncate $rc") }
        }
    }

    private fun trimSaid(l: String) {
        onStatus(l)
    }

    /**
     * KEEP WHAT IS FREED (the root reclaim's rule, tracking's yes 2026-09-30): the last [LogTrim.EVERY_BYTES] of [from, to) go to
     * [keepDir]/General.prev.log first (the one before to General.prev2.log), the add-on's padding lines and the NULs of a hole left
     * out (~a third of the bytes is left). Any failure: nothing kept, the trim goes on.
     */
    private fun keepFreed(from: Long, to: Long) {
        val dir = keepDir ?: return
        runCatching {
            dir.mkdirs()
            val prev = File(dir, "General.prev.log")
            if (prev.exists()) prev.renameTo(File(dir, "General.prev2.log").also { it.delete() })
            val start = maxOf(from, to - LogTrim.EVERY_BYTES)
            RandomAccessFile(File(path), "r").use { raf ->
                java.io.FileOutputStream(prev).buffered(KEEP_BUF).use { out ->
                    raf.seek(start)
                    // whole lines only go through stripPad (a padding line cut by a chunk's edge waits for its end in [b]'s front)
                    val b = ByteArray(KEEP_BUF * 2)
                    var have = 0
                    var at = start; var mid = start > 0
                    fun put(n: Int) { var w = 0; for (i in 0 until n) if (b[i] != 0.toByte()) b[w++] = b[i]; out.write(b, 0, w) }
                    while (at < to) {
                        val n = raf.read(b, have, minOf(KEEP_BUF.toLong(), to - at).toInt())
                        if (n <= 0) break
                        at += n
                        val total = have + n
                        var last = total - 1
                        while (last >= 0 && b[last] != '\n'.code.toByte()) last--
                        if (last < 0) {                               // no line end yet: wait for it, up to one chunk
                            if (total > KEEP_BUF) { put(total); have = 0; mid = true } else have = total
                            continue
                        }
                        val rest = total - (last + 1)
                        val m = stripPad(b, last + 1, midLine = mid)
                        mid = false
                        val tailCopy = b.copyOfRange(last + 1, total)
                        put(m)
                        System.arraycopy(tailCopy, 0, b, 0, rest)
                        have = rest
                    }
                    if (have > 0 && !hasMark(b, 0, have)) put(have)          // the range's last, cut line (not a padding one)
                }
            }
        }
    }

    /** the first [n] bytes of [b] are all NUL (pure) */
    private fun allNul(b: ByteArray, n: Int): Boolean {
        for (i in 0 until n) if (b[i] != 0.toByte()) return false
        return n > 0
    }

    /** fix/log-trim (the off-device tests): one pump's work - the follow check and one read - on the caller's thread */
    internal fun pollOnce() { follow(); poll() }

    // ---- RECLAIMING THE LOG ---------------------------------------------------------------
    // This file grows while the player moves and the client only wipes it at launch, so a long
    // session used to leave a 65 MB log behind and climbing.
    //
    // Truncating it was tried before and abandoned with the note "DO NOT TRUNCATE THIS LOG".
    // That note had the mechanism right and the DIAGNOSIS wrong, and the difference is the
    // whole fix. WoW does not hold this file with O_APPEND -- it keeps its own file offset --
    // so emptying the file leaves that offset alone and the client's next write lands 65 MB in,
    // springing the APPARENT size straight back. The old code then re-fired on apparent size,
    // truncated again, and did that every poll forever.
    //
    // But a sparse file's hole costs no blocks. The apparent size is a lie and always was; the
    // space really is freed. So trigger on BYTES WRITTEN SINCE THE LAST RECLAIM instead of on
    // apparent size, and the loop cannot happen: each reclaim buys another RECLAIM_BYTES of
    // real growth. Allocated space stays bounded, the apparent size drifts upward harmlessly,
    // and the reader just keeps reading past the hole from the offset it already had.
    private var reclaimedTo = 0L      // apparent length at the last reclaim
    private var reclaimAt = 0L        // when, so a real client restart is still distinguishable
    private val RECLAIM_BYTES = 24L * 1024 * 1024

    /** Free the blocks behind us. The client's write offset is untouched, so new data still
     *  lands at `len` and our own offset stays valid -- nothing needs to resync.
     *
     *  KEEP WHAT IS FREED (tracking's yes, 2026-09-30: a reclaim had erased the minutes a bug happened in): first the last
     *  RECLAIM_BYTES of the log go to KEEP_DIR/General.prev.log (the one before to General.prev2.log), NULs of the hole left out,
     *  THEN the file is emptied. All in a background subshell with every output thrown away: this shell's stdout is the framed
     *  byte stream rootRead parses, and a 24 MB copy must not hold up the next read. A few ms of log written between the copy
     *  and the emptying are not kept. */
    private fun reclaim(len: Long) {
        val p = ensureShell() ?: return
        try {
            p.outputStream.write(("( mkdir -p $KEEP_DIR; mv -f $KEEP_DIR/General.prev.log $KEEP_DIR/General.prev2.log; " +
                "tail -c $RECLAIM_BYTES '$path' | tr -d '\\000' > $KEEP_DIR/General.prev.log; : > '$path' ) " +
                "</dev/null >/dev/null 2>&1 &\n").toByteArray())
            p.outputStream.flush()
            reclaimedTo = len
            offset = len
            reclaimAt = android.os.SystemClock.elapsedRealtime()
            onStatus("log reclaimed at ${len / 1024 / 1024} MB")
        } catch (t: Throwable) { shell = null }
    }

    private fun pollRoot() {
        // Probe with the CURRENT offset so a quiet poll transfers nothing at all.
        val (len, start, buf) = rootRead(offset) ?: run { rootFails++; return }
        rootFails = 0
        if (len < 0) { onStatus("waiting for game"); return }
        if (len < offset) {
            // Just after a reclaim the file reads as 0 until the client's next write refills
            // the hole. That is expected and must NOT be mistaken for a relaunch -- resyncing
            // there would throw away the offset that is about to become correct again.
            val since = android.os.SystemClock.elapsedRealtime() - reclaimAt
            if (reclaimAt != 0L && since < 5_000L) return
            offset = 0; carry = ""; byteCarry = Utf8Cut.EMPTY; docs.reset()
            // NOT 0: the next read's apparent size (a sparse ~90 MB right after a reclaim) would reclaim AGAIN at once, and again
            // after every 5 s guard - measured 2026-09-30 20:33-20:35, the log read as 0 bytes for 2.5 min and the app saw nothing.
            // "Unknown": the next read takes the length it sees, and the next reclaim needs RECLAIM_BYTES of real growth
            reclaimedTo = -1; reclaimAt = 0
            onStatus(RESTARTED)
            return                                // next poll re-reads from 0
        }
        reclaimAt = 0
        // the baseline comes from the first length the game has written to again (0 = still the emptied file: keep waiting)
        if (reclaimedTo < 0 && len > 0) reclaimedTo = len
        // The shell skipped a backlog bigger than MAX_READ: resume from where it really began.
        if (start != offset) { offset = start; carry = ""; byteCarry = Utf8Cut.EMPTY }
        if (buf.isEmpty()) return
        offset += buf.size
        feed(buf, buf.size)
        if (reclaimedTo >= 0 && len - reclaimedTo > RECLAIM_BYTES) reclaim(len)
    }

    /** split a freshly read chunk into lines, carrying any partial trailing line forward */
    private fun feed(buf: ByteArray, n: Int) {
        // A read straddling the edge of a reclaimed hole starts with NULs, and a NUL run has no
        // newline, so without this it would glue itself onto the first real line.
        bytesFed += n; lastFedAt = clock()
        // #358: a letter cut by the read's end waits for its other bytes (decoded apart, both halves were U+FFFD: "?")
        val (decoded, keep) = Utf8Cut.join(byteCarry, buf, n)
        byteCarry = keep
        var s = decoded
        if (s.indexOf('\u0000') >= 0) s = s.replace("\u0000", "")       // only a read at a reclaimed hole has NULs
        val text = if (carry.isEmpty()) s else carry + s
        val lines = text.split('\n')
        // the last element is a partial line unless the chunk ended on a newline
        carry = if (text.endsWith("\n")) "" else lines.last()
        for (i in 0 until lines.size - if (carry.isEmpty()) 0 else 1) {
            handleLine(lines[i])
        }
        // BottomSync: the place a new reader would go on from (every document up to it is handed on; its last bytes say it is the same log)
        placeNow = Place(path, offset, carry, byteCarry, buf.copyOfRange((n - TAIL_BYTES).coerceAtLeast(0), n), docs.pendingParts(), docs.seqNow)
    }

    private fun handleLine(raw: String) = docs.line(raw)

    override fun gapCount() = docs.gaps

    /** issue #231: which log, the file as plain IO sees it, and what this reader got from it (AddonSilence.reader) */
    override fun diag(): String {
        val f = File(path)
        val now = clock()
        return AddonSilence.reader(path, runCatching { f.exists() }.getOrDefault(false), runCatching { f.length() }.getOrDefault(0L),
            runCatching { f.lastModified() }.getOrDefault(0L), System.currentTimeMillis(), bytesFed,
            if (lastFedAt > 0) now - lastFedAt else -1L, docs.linesSeen, docs.magicLines, docs.docsOut)
    }

    /**
     * THE READER'S PLACE (BottomSync): [offset] read up to there in [path], with the partial line [carry] and the cut letter [byteCarry]
     * still to finish, and the [tail] bytes before [offset] (a client restart that wrote past it has other bytes there); [parts] the
     * multi-part documents not yet whole there and [seq] the add-on's last sequence number (Wcb1Assembler.pendingParts: the review). Pure
     */
    data class Place(val path: String, val offset: Long, val carry: String, val byteCarry: ByteArray, val tail: ByteArray,
                     val parts: Map<Int, List<String?>> = emptyMap(), val seq: Int = -1)

    companion object {
        const val MAGIC = Wcb1Assembler.MAGIC
        /** the status a truncated log (the client restarted) gives; DocMemory drops the old client's documents on it */
        const val RESTARTED = "client restarted, resyncing"
        /** the bytes before a [Place] kept to know the log again */
        const val TAIL_BYTES = 64

        /**
         * BottomSync, pure: where a new reader of [path] (now [len] bytes, [there] = its bytes just before the old place) starts: the old
         * [saved] place when it is the same log, at least as long, and the same bytes are there; else 0 (from the start, as always)
         */
        /** the plain read buffer's first size (it grows to the read once, at most [MAX_READ]) */
        const val READ_BUF_MIN = 64 * 1024
        /** a trim's kept copy is written through this much at a time */
        private const val KEEP_BUF = 64 * 1024
        private val PAD_MARK = (Wcb1Assembler.MAGIC + "pad|").toByteArray(Charsets.US_ASCII)

        /**
         * pure: the add-on's padding lines (the magic, then "pad|") taken out of [buf]'s first [n] bytes IN PLACE, each with its newline;
         * the new length (fix/log-trim's kept copy only). Only whole lines: one that starts in this read ([midLine] = its first line is
         * not whole) and ends in it. Every other byte stays, in order.
         */
        fun stripPad(buf: ByteArray, n: Int, midLine: Boolean): Int {
            var r = 0
            var w = 0
            var first = midLine
            while (r < n) {
                var e = r
                while (e < n && buf[e] != '\n'.code.toByte()) e++
                val whole = !first && e < n
                val end = if (e < n) e + 1 else n
                if (!(whole && hasMark(buf, r, e))) {
                    if (w != r) System.arraycopy(buf, r, buf, w, end - r)
                    w += end - r
                }
                first = false
                r = end
            }
            return w
        }

        private fun hasMark(b: ByteArray, from: Int, to: Int): Boolean {
            val m = PAD_MARK
            var i = from
            val last = to - m.size
            while (i <= last) {
                if (b[i] == m[0]) {
                    var k = 1
                    while (k < m.size && b[i + k] == m[k]) k++
                    if (k == m.size) return true
                }
                i++
            }
            return false
        }
        /** issue 612, pure: where a fresh reader of a [len]-byte log starts - its last [MAX_READ] when [capBacklog], else byte 0 */
        fun freshStart(len: Long, capBacklog: Boolean): Long = if (capBacklog) (len - MAX_READ).coerceAtLeast(0L) else 0L

        fun resumeOffset(saved: Place?, path: String, len: Long, there: ByteArray?): Long =
            if (saved != null && saved.offset > 0L && saved.path == path && len >= saved.offset && there != null && there.contentEquals(saved.tail)) saved.offset
            else 0L
        /** 100 ms: the addon flushes every 0.15 s, so a slower poll would be the ceiling
         *  rather than the flush. Affordable only because the root shell is persistent. */
        // 50 ms. It was 100 while each read cost 400 ms reading through a sparse hole, so a
        // shorter poll bought nothing. A quiet poll is now one stat (~11 ms) and a flush-sized
        // read ~44 ms, so halving this takes up to 50 ms off the arrow's lag for free.
        const val POLL_MS = 50L
        /** the 1530 audit: the next poll after a read that filled [MAX_READ] (a backlog: 1528's launcher pace, 20 ms), else [POLL_MS] */
        fun delayAfter(filled: Boolean): Long = if (filled) BACKLOG_POLL_MS else POLL_MS
        const val BACKLOG_POLL_MS = 20L
        // 2026-11-07 (the Thor: "Waiting for a blocking GC" every poll, logtail 74 % CPU on the start screen): an 8 MB read made an 8 MB
        // buffer, a 16 MB string and more copies per poll; every GC froze the screen. 1 MB a poll (50 ms polls still read 20 MB/s), and
        // the start's backlog is the log's last 1 MB
        const val MAX_READ = 1L * 1024 * 1024
        /** a root read longer than this is a hang: the shell is killed and re-opened (an 8 MB read takes well under a second) */
        const val READ_TIMEOUT_MS = 3_000L
        // The install lives INSIDE the container's private storage, not on /sdcard. It was moved
        // there because Battle.net's Agent cannot create a TACT container on the FUSE-backed
        // emulated storage -- create_folder fails with error 2123 -- so the game could never be
        // validated and Battle.net would never hand WoW a login token. Internal storage works.
        // Reading this path needs root, which the app already holds for input injection.
        /** where a reclaim keeps the log it frees (two generations), for reading a bug back afterwards */
        const val KEEP_DIR = "/sdcard/WowCompanion/logs"
        /** root reads failing this many polls in a row (50 ms each: 1 s) on a shared-storage path -> plain IO */
        const val ROOT_GIVE_UP = 20
        /** how often the reader checks which game's log was written last */
        const val FOLLOW_MS = 3_000L
        /** the GameNative install's log: THE MAIN GAME, read first at every start */
        const val DEFAULT_PATH =
            "/data/data/app.gamenative/files/imagefs_shared/home/xuser-CUSTOM_GAME_178249507" +
                "/games/WoW-Forever-beta/_classic_beta_/Logs/General.log"
        // 2026-10-02 (the user via tracking: "I dont want to pivot the whole app to it, I would just like to try it with both"): the
        // standalone "WoW Forever" app (app.wowforever) runs the same client build with its game folder on SHARED storage. Its log is
        // the second candidate, read while ITS game is the one writing (LogFollow); GameNative stays the main target.
        const val WOWFOREVER_PATH = GamePaths.OLD_DEFAULT_LOG
    }
}

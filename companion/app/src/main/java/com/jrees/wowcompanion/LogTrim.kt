package com.jrees.wowcompanion

/**
 * THE GAME'S LOG TRIMMED WITHOUT ROOT (fix/log-trim A, the user's yes 2026-12-05). A 70-minute Thor session grew General.log to
 * ~190 MB (~4 MiB a minute, almost all ours: Sink.lua's 48 KiB pad flushes ~124 MB, the document lines ~35 MB). The only shrink was
 * LogTail.reclaim() - the root shell's "keep the last 24 MiB, then empty the file" - and inside the launcher there is no root
 * (RootPolicy.allowed = false), so the plain reader never freed anything: the file, its disk blocks and its page cache only grew.
 *
 * HOW (the plain reader, every [EVERY_BYTES] read, [due]):
 *  1. PUNCH A HOLE in the part already read (fallocate FALLOC_FL_PUNCH_HOLE | FALLOC_FL_KEEP_SIZE, NativeHeap.punchLogNow): the disk
 *     blocks and the page cache of [punchedTo, offset - [KEEP_BEHIND]) go, and NOTHING ELSE CHANGES - the apparent size, every offset,
 *     the game's own write position, the bytes not yet read. It touches only bytes the reader is already past, so it can never lose a
 *     line, and there is nothing for the reader to resync. The last [KEEP_BEHIND] stay whole: a rebuilt host's reader checks the bytes
 *     just before its place (LogTail.Place.tail), a fresh reader's backlog is the log's last 1 MiB, and the give-back reader (no trim of
 *     its own) may be a little behind.
 *  2. Only where the file system refuses the punch ([unsupported]: EOPNOTSUPP / ENOSYS - a FUSE daemon without fallocate), TRUNCATE:
 *     only at a line boundary with nothing half-read, and only when the file is exactly as long as what was read (checked and emptied
 *     in one native call: the size check and the ftruncate microseconds apart, right after a read - the add-on's writes come every
 *     ~0.2 s). WoW keeps its own write offset (no O_APPEND: the root reclaim's measurement), so its next write lands at that offset and
 *     the file reads as a hole of NULs up to it: the reader keeps its offset, waits while the emptied file reads 0 bytes ([shrunk]:
 *     never mistaken for a client restart), and drops the NULs (LogTail.feed). A write landing inside that microsecond window would be
 *     lost; it would show as the add-on's sequence gap. Hence punch first, truncation only as the fallback.
 */
object LogTrim {
    /**
     * THE TRUNCATION FALLBACK IS OFF (fix/1047-freeze, the 1.0.48 hotfix). Players on 1.0.47 with the game folder on an SD card
     * (the five freeze reports, all SD: "top screen freezes for 4 seconds then comes back id say every 1:30") had the punch refused
     * (-95, exFAT / FAT cannot punch a hole), so the reader EMPTIED General.log every 16 MiB. WoW keeps its own write offset, and those
     * file systems have no sparse files: the game's next write past the emptied end makes the kernel zero-fill EVERY byte from 0 up to
     * that offset - tens to hundreds of MB, more after each trim - inside the game's own write on its main thread. The add-on's flush
     * (Sink.lua's pad lines, where the 48 KiB buffer is written) measured it: fmax 14146 ms, then 38930 ms; the game's profiler put
     * WowCompanion at 656790 / 300145 / 207913 us a frame at ~2-minute steps. So where the punch is refused nothing is trimmed (as in
     * 1.0.46: the game empties its log at every launch). The punch itself (ext4 / f2fs) stays: it frees blocks and changes no size.
     */
    const val TRUNCATE_FALLBACK = false

    /** a trim every this many bytes read (the session's ~4 MiB a minute: one every ~4 minutes) */
    const val EVERY_BYTES = 16L * 1024 * 1024
    /** never the last this many bytes before the reader's place */
    const val KEEP_BEHIND = 2L * 1024 * 1024
    /** a punch smaller than this waits for the next turn */
    const val MIN_PUNCH = 1L * 1024 * 1024
    /** the file systems' block: a punch is whole blocks */
    const val BLOCK = 4096L
    /** half-read documents that never complete (a refused part: Wcb1Assembler keeps it) hold a trim back at most this many turns */
    const val HELD_MAX = 4L

    /** -errno answers (Linux arm64) */
    const val EAGAIN = -11
    const val EINVAL = -22
    const val ENOSYS = -38
    const val EOPNOTSUPP = -95

    /** what the reader does about it: the trim's two native calls (NativeHeap's, [NATIVE]); the tests give a fake */
    interface Trimmer {
        /** free [from, from + len) of [path] (punch a hole, the size kept): 0 = done, else -errno */
        fun punch(path: String, from: Long, len: Long): Int
        /** empty [path] if it is exactly [size] bytes long now: 0 = done, [EAGAIN] = it is not (try again later), else -errno */
        fun truncateIfSize(path: String, size: Long): Int
    }

    /** the device's: libdsf-heap.so (without the library: nothing is supported, the reader never trims) */
    val NATIVE: Trimmer = object : Trimmer {
        override fun punch(path: String, from: Long, len: Long): Int =
            NativeHeap.punchLogNow(path, from, len)?.getOrNull(0)?.toInt() ?: ENOSYS
        override fun truncateIfSize(path: String, size: Long): Int =
            NativeHeap.truncateLogNow(path, size)?.getOrNull(0)?.toInt() ?: ENOSYS
    }

    /** a trim is due: [readSince] bytes read since the last one and no document half-joined ([pendingDocs]: its other parts still to
     *  come) - unless documents stayed half-joined for [HELD_MAX] turns (a lost part never completes: Wcb1Assembler keeps it) (pure).
     *  The truncation fallback also waits for a line boundary ([truncateNow]) */
    fun due(readSince: Long, pendingDocs: Int): Boolean =
        readSince >= EVERY_BYTES && (pendingDocs == 0 || readSince >= EVERY_BYTES * HELD_MAX)

    /** the fallback may empty the file now: the read reached the end ([offset] == [len]), on a line boundary with no cut letter
     *  ([lineClean]) (pure; the native call checks the size again right before the ftruncate) */
    fun truncateNow(offset: Long, len: Long, lineClean: Boolean): Boolean = lineClean && offset == len && offset > 0

    /** the hole to punch now: [from, to) whole blocks from [punchedTo] (already freed) up to [KEEP_BEHIND] before [offset]; null = less
     *  than [MIN_PUNCH] to free (pure) */
    fun punchRange(punchedTo: Long, offset: Long): Pair<Long, Long>? {
        val to = ((offset - KEEP_BEHIND) / BLOCK) * BLOCK
        val from = (punchedTo / BLOCK) * BLOCK
        return if (to - from >= MIN_PUNCH) from to to else null
    }

    /** the punch's answer says this file system cannot punch (fall back to truncation) (pure) */
    fun unsupported(rc: Int): Boolean = rc == EOPNOTSUPP || rc == ENOSYS || rc == EINVAL

    enum class Shrunk { WAIT, RESTART }

    /**
     * the log reads shorter ([len]) than the reader's [offset] (pure): right after OUR truncation ([truncatedAt] >= 0: the offset we
     * emptied it at) it reads 0 until the game's next write lands at its own offset, past ours - WAIT, keep the offset; anything else
     * (the client restarted and writes from byte 0 again) - RESTART, as before
     */
    fun shrunk(len: Long, offset: Long, truncatedAt: Long): Shrunk =
        if (truncatedAt >= 0 && len == 0L && offset >= truncatedAt) Shrunk.WAIT else Shrunk.RESTART

    /** the status line / lab words of a trim (pure) */
    fun line(how: String, from: Long, to: Long, len: Long): String =
        "log trimmed ($how): ${mib(to - from)} MB freed below byte ${to}, the log ${mib(len)} MB"

    private fun mib(b: Long) = b / (1024 * 1024)
}

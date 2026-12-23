package com.jrees.wowcompanion

import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * A GAME FILE THAT IS ONLY IN BLIZZARD'S CDN ARCHIVES (1.0.2, 2026-10-13, the Reddit report "atlas table (897470) did not read":
 * a game folder copied before the game updated itself on the device; the game streams the changed files and never stores them).
 * CascLib names such a file as a loose CDN file (data/xx/yy/<encoding key>), but the CDN only serves it inside one of the build's
 * archives: 404 / 403 as a loose file. This finds the archive and the offset in the archive indices (.index: the game's own
 * Data/indices first, else downloaded once into the app's cache) and downloads just that byte range, which is the whole
 * BLTE-encoded file CascLib then reads as the loose file it asked for. Pure JVM (java.io / java.net) so the PC test runs it as is.
 */
object CdnArchives {
    class Hit(val archive: String, val size: Int, val offset: Long)

    /** above this many missing archive indexes, one archive-group index is downloaded instead */
    private const val MAX_INDEX_DOWNLOADS = 64

    private class Index(val block: Int, val offsetBytes: Int, val sizeBytes: Int, val keyBytes: Int, val lastKeys: List<ByteArray>)

    /** parsed index TOCs by file path; an index file never changes (its name is its hash) */
    private val indexes = HashMap<String, Index?>()
    private val lock = Any()

    /** the self-heal dropped the cache (GameFiles, p-casclib-1000): the indexes read from it go too */
    fun forget() = synchronized(lock) { indexes.clear(); cfgs.clear() }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun cdnRel(kind: String, key: String, ext: String = "") = "$kind/${key.substring(0, 2)}/${key.substring(2, 4)}/$key$ext"

    /**
     * The archive and range that hold [ekey] in the build named by [cdnKey] (.build.info's "CDN Key"), or null.
     * [download] fetches one loose CDN file (its path under the CDN path, e.g. "config/ab/cd/<key>") to a local file.
     * [stop] is asked before each archive's own index (some 1500 without the combined one): null then, and the caller asks why.
     * The game's own indexes are searched first (no downloads); then the build's indexes the device lacks, downloaded one by one.
     */
    /**
     * The build's CDN config, read ONCE per game folder and build (issues #10 / #11, 1.0.9: every missing file re-read and re-parsed
     * the config and checked ~1000 index files on the slow shared storage, one stat each, before its download began): the archives,
     * which of their indexes are on the device, the archive-group.
     */
    private class Cfg(val archives: List<String>, val local: List<String>, val group: String?)
    private val cfgs = HashMap<String, Cfg>()
    /** one download of a shared index or config at a time (the art's fetches run in parallel now) */
    private val downloadLock = Any()

    private fun cfg(root: File, cache: File, cdnKey: String, download: (String, File) -> Boolean, log: (String) -> Unit): Cfg? {
        synchronized(lock) { cfgs[root.path + "|" + cdnKey]?.let { return it } }
        val config = File(root, "Data/" + cdnRel("config", cdnKey)).takeIf { it.isFile }
            ?: File(cache, cdnRel("config", cdnKey)).takeIf { f -> synchronized(downloadLock) { f.isFile || run { f.parentFile?.mkdirs(); download(cdnRel("config", cdnKey), f) } } }
            ?: return null.also { log("cdn archives: the build's CDN config $cdnKey is not available") }
        val lines = config.readLines()
        val archives = lines.firstOrNull { it.startsWith("archives =") }
            ?.substringAfter('=')?.trim()?.split(' ')?.filter { Regex("[0-9a-f]{32}").matches(it) }.orEmpty()
        val group = lines.firstOrNull { it.startsWith("archive-group =") }?.substringAfter('=')?.trim()?.takeIf { Regex("[0-9a-f]{32}").matches(it) }
        val onDevice = File(root, "Data/indices").list()?.toHashSet().orEmpty()          // ONE listing instead of a stat per archive
        val c = Cfg(archives, archives.filter { "$it.index" in onDevice }, group)
        synchronized(lock) { cfgs[root.path + "|" + cdnKey] = c }
        return c
    }

    fun locate(root: File, cache: File, cdnKey: String, ekey: ByteArray, download: (String, File) -> Boolean,
               log: (String) -> Unit = {}, stop: () -> Boolean = { false }): Hit? {
        if (!Regex("[0-9a-f]{32}").matches(cdnKey)) return null
        val c = cfg(root, cache, cdnKey, download, log) ?: return null
        val archives = c.archives
        if (archives.isEmpty()) return null.also { log("cdn archives: no archives in the CDN config") }
        fun inGroup(f: File): Hit? {
            val (size, packed) = find(f, ekey) ?: return null
            val which = (packed ushr 32).toInt()                   // a group entry's offset: archive number (2 bytes) + offset (4 bytes)
            return archives.getOrNull(which)?.let { Hit(it, size, packed and 0xffffffffL) }
        }
        // the archive-group index when it is here (ONE lookup), before walking every archive's own index
        c.group?.let { g -> listOf(File(root, "Data/indices/$g.index"), File(cache, "indices/$g.index")).firstOrNull { it.isFile }?.let { f ->
            inGroup(f)?.let { return it }
        } }
        for (a in c.local) { if (stop()) return null; find(File(root, "Data/indices/$a.index"), ekey)?.let { return Hit(a, it.first, it.second) } }
        if (stop()) return null
        val missing = archives - c.local.toSet()
        // many indexes missing (a folder without them): the build's one combined index (archive-group) instead of hundreds
        if (missing.count { !File(cache, "indices/$it.index").isFile } > MAX_INDEX_DOWNLOADS) {
            val group = c.group ?: return null.also { log("cdn archives: no archive-group in the CDN config") }
            val f = File(root, "Data/indices/$group.index").takeIf { it.isFile } ?: File(cache, "indices/$group.index")
            synchronized(downloadLock) {
                if (!f.isFile) { f.parentFile?.mkdirs(); if (!download(cdnRel("data", group, ".index"), f)) return null.also { log("cdn archives: the archive-group index did not download") } }
            }
            return inGroup(f) ?: null.also { log("cdn archives: ${hex(ekey)} is not in the archive-group index") }
        }
        var fetched = 0
        for (a in missing) {
            if (stop()) return null
            val f = File(cache, "indices/$a.index")
            if (!f.isFile) {
                val got = synchronized(downloadLock) { f.isFile || run { f.parentFile?.mkdirs(); download(cdnRel("data", a, ".index"), f).also { if (it) fetched++ } } }
                if (!got) continue
            }
            find(f, ekey)?.let { log("cdn archives: found in $a after $fetched index downloads"); return Hit(a, it.first, it.second) }
        }
        log("cdn archives: ${hex(ekey)} is in none of ${archives.size} archives ($fetched indexes downloaded)")
        return null
    }

    /** (encoded size, offset) of [ekey] in one archive index, or null; reads the footer and TOC once, then one block per lookup */
    private fun find(file: File, ekey: ByteArray): Pair<Int, Long>? {
        val ix = synchronized(lock) { indexes.getOrPut(file.path) { runCatching { toc(file) }.getOrNull() } } ?: return null
        val key = ekey.copyOf(ix.keyBytes)
        var lo = 0; var hi = ix.lastKeys.size                       // the first block whose last key >= key
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (compare(ix.lastKeys[mid], key) < 0) lo = mid + 1 else hi = mid }
        if (lo == ix.lastKeys.size) return null
        val block = ByteArray(ix.block)
        RandomAccessFile(file, "r").use { it.seek(lo.toLong() * ix.block); it.readFully(block) }
        val step = ix.keyBytes + ix.sizeBytes + ix.offsetBytes
        var p = 0
        while (p + step <= block.size) {
            if (block.copyOfRange(p, p + ix.keyBytes).contentEquals(key)) {
                val size = be(block, p + ix.keyBytes, ix.sizeBytes)
                val offset = be(block, p + ix.keyBytes + ix.sizeBytes, ix.offsetBytes)
                if (size <= 0 || size > Int.MAX_VALUE) return null
                return size.toInt() to offset
            }
            p += step
        }
        return null
    }

    /**
     * An archive index's layout: blocks of entries (key, size, offset; big-endian), then the TOC (each block's last key, then each
     * block's hash), then the footer: hash, version, 2 unknown bytes, block size in KiB, offset bytes, size bytes, key bytes,
     * checksum bytes, element count (little-endian), footer hash.
     */
    private fun toc(file: File): Index {
        RandomAccessFile(file, "r").use { f ->
            val len = f.length()
            val probe = ByteArray(1); f.seek(len - 13); f.readFully(probe)             // the checksum size, for 8-byte checksums
            val chk = probe[0].toInt() and 0xff
            require(chk in 1..16) { "${file.name}: not an archive index" }
            val footer = ByteArray(chk + 12 + chk); f.seek(len - footer.size); f.readFully(footer)
            val o = chk + 3
            val blockKb = footer[o].toInt() and 0xff
            val offsetBytes = footer[o + 1].toInt() and 0xff
            val sizeBytes = footer[o + 2].toInt() and 0xff
            val keyBytes = footer[o + 3].toInt() and 0xff
            require((footer[o + 4].toInt() and 0xff) == chk && blockKb > 0 && keyBytes in 1..16 && offsetBytes in 1..8 && sizeBytes in 1..8) {
                "${file.name}: unexpected index footer"
            }
            val block = blockKb * 1024
            val blocks = ((len - footer.size) / (block + keyBytes + chk)).toInt()
            val toc = ByteArray(blocks * keyBytes); f.seek(blocks.toLong() * block); f.readFully(toc)
            return Index(block, offsetBytes, sizeBytes, keyBytes, List(blocks) { toc.copyOfRange(it * keyBytes, (it + 1) * keyBytes) })
        }
    }

    private fun compare(a: ByteArray, b: ByteArray): Int {
        for (i in a.indices) { val d = (a[i].toInt() and 0xff) - (b[i].toInt() and 0xff); if (d != 0) return d }
        return 0
    }

    private fun be(b: ByteArray, at: Int, n: Int): Long { var v = 0L; for (i in 0 until n) v = (v shl 8) or (b[at + i].toLong() and 0xff); return v }

    /** pure (issue #70 pattern, 2026-11-11): a streamed archive range is exactly the asked size and starts with BLTE; else why not */
    internal fun rangeProblem(body: CdnStream.Body, size: Int): String? =
        if (body.size != size.toLong() || !body.head.contentEquals("BLTE".toByteArray())) "a damaged range (${body.size} bytes)" else null

    /**
     * downloads [hit]'s byte range from the first of [hosts] (HTTPS base URLs, CdnHttps.servers) that serves it, to [to] whole or not
     * at all; checks the BLTE header
     */
    fun fetch(hosts: List<String>, cdnPath: String, hit: Hit, to: File, log: (String) -> Unit = {}): Boolean {
        val rel = cdnRel("data", hit.archive)
        // every host, twice (CdnRetry: a player's "worked after a few retries"); the last reason is kept for the art's message
        val why = CdnRetry.run(hosts) { host ->
            val c = URL("$host/${cdnPath.trim('/')}/$rel").openConnection() as HttpURLConnection
            c.connectTimeout = 15_000; c.readTimeout = 60_000
            c.setRequestProperty("Range", "bytes=${hit.offset}-${hit.offset + hit.size - 1}")
            try {
                if (c.responseCode != 206) return@run "HTTP ${c.responseCode}"
                // defensive, the issue #70 pattern (2026-11-11; no crash was seen here): the range streams to the temp file (CdnStream),
                // never one byte array (GameFiles runs PARALLEL = 6 of these at once); one byte past the asked size stops it
                to.parentFile?.mkdirs()
                val tmp = File(to.path + ".part")
                val body = try {
                    c.inputStream.use { i -> tmp.outputStream().buffered().use { o -> CdnStream.copy(i, o, hit.size.toLong()) } }
                } catch (e: Throwable) { tmp.delete(); throw e }
                rangeProblem(body, hit.size)?.let { tmp.delete(); return@run it }
                if (!tmp.renameTo(to)) { to.delete(); if (!tmp.renameTo(to)) { tmp.delete(); return@run "could not save it" } }
                log("cdn archives: fetched ${to.name} (${hit.size} bytes) from archive ${hit.archive} on $host")
                null
            } catch (e: java.io.IOException) {
                CdnHttps.note(host, e)             // a failed certificate: that server skipped for a while
                throw e
            } finally { c.disconnect() }
        }
        if (why != null) { GameFiles.lastFetchWhy = why; log("cdn archives: could not fetch ${to.name} from archive ${hit.archive}: $why") }
        return why == null
    }
}

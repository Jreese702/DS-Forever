package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import java.io.Closeable
import java.io.File

/**
 * THE USER'S OWN GAME FILES, READ-ONLY (the art harvest, 2026-10-09): the launcher's game folder (its "wow_forever" / "game_path" setting,
 * default /storage/emulated/0/WoW Forever, the folder with .build.info and Data) opened through CascLib ([CascNative]). The harvest's steps
 * read by fileDataID or by game path, decode BLP textures ([Blp]) and DB2 tables ([Db2]). Nothing is ever written to the game's folder.
 */
class GameFiles private constructor(private val handle: Long, val root: File, val product: String, val buildKey: String,
                                    private val cache: File) : Closeable {

    /** the whole file by fileDataID, or null ([status] says why: CascNative.UNKNOWN / NOT_PRESENT / ENCRYPTED / OTHER) */
    fun read(fid: Int): ByteArray? { log?.fids?.add(fid); return readAsset("file $fid") { CascNative.read(handle, fid) } }
    /** ArtFingerprint: while an art step runs, every file it reads is recorded here (null = not recording) */
    @Volatile var log: ArtFingerprint.Log? = null
    private val streamed = File(root, DataStaleness.STREAMED).exists()
    /** the whole file by game path, or null */
    fun readName(path: String): ByteArray? { log?.names?.add(path); return readAsset(path) { CascNative.readName(handle, path) } }
    /** 2026-11-24: this handle reads beside the running game now (the indoor maps' Build now): a damaged read is not marked ([readAsset]) */
    @Volatile var besideGame: () -> Boolean = { false }
    @Volatile var status = CascNative.OK
        private set
    @Volatile var lastReadWhy: String? = null
        private set

    /**
     * MEMORY RELIEF 2 REVIEW (2026-11-14; the user's pick "lets go of the game files within one file"): a pack's icon threads now stop
     * mid-pack, and KitBuild.icons waits for the ones in hand at most [KitBuild.POOL_WAIT_S] before the run closes these files. A
     * thread that outlived that wait (a stalled CDN download held the lock past it) then read through a FREED native handle. Set under
     * [accessLock] by [close]; every native call checks it under the same lock, so a read after the close is a plain null, never CascLib
     * on freed memory (and a second close is nothing).
     */
    @Volatile private var closed = false

    /**
     * THE CHARACTER'S PICTURE READS ONLY WHAT IS HERE: the whole file by fileDataID from this device (the game's folder or this app's own
     * cache), or null. Never a download, whatever the network ([read] fetches a missing file by itself). It is also left out of the counts
     * that judge the folder (DataStaleness, [missWindow], the damage marks): most gear art is not on a device, and that is normal.
     */
    fun readLocal(fid: Int): ByteArray? = local("file $fid", fid) { CascNative.read(handle, fid) }
    /** [readLocal] for a table's bytes (the encrypted parts come as zeros; [Db2] skips them) */
    fun readLocalTable(fid: Int): ByteArray? = local("table $fid", fid) { CascNative.readDb2(handle, fid) }

    private fun local(label: String, fid: Int, load: () -> ByteArray?): ByteArray? = synchronized(accessLock) {
        log?.fids?.add(fid)
        lastReadWhy = null
        if (closed) { lastReadWhy = "$label: the game files are closed (the art run let go)"; return@synchronized null }
        CascNative.takeNeed()
        val bytes = load()
        status = CascNative.lastStatus()
        lacked = CascNative.takeNeed()     // the miss leaves a wish for the file behind: taken, or a later read would fetch it
        if (bytes == null) lastReadWhy = "$label: not read from this device (status $status, CascLib error ${CascNative.lastReadError()})"
        bytes
    }

    /** the file CascLib asked for at the last [local] miss */
    private var lacked: String? = null
    /** a file this device lacks: its content key and its encoded key (hex), for [FigureNet]; null = it is here, or this build does not know it */
    fun missingKeys(fid: Int): Pair<String, String>? = synchronized(accessLock) {
        if (readLocal(fid) != null) return@synchronized null
        val encoded = Regex("""data/[0-9a-f]{2}/[0-9a-f]{2}/([0-9a-f]{32})$""").find(lacked.orEmpty())?.groupValues?.get(1) ?: return@synchronized null
        val content = contentKey(fid)?.takeIf { k -> k.size == 16 && k.any { it.toInt() != 0 } } ?: return@synchronized null
        content.joinToString("") { "%02x".format(it.toInt() and 0xff) } to encoded
    }

    /** both keys of many files at once ([CascNative.keys]); null = closed, or a reader library from before this */
    fun keys(fids: IntArray): ByteArray? = synchronized(accessLock) { if (closed) null else try { CascNative.keys(handle, fids) } catch (_: UnsatisfiedLinkError) { null } }

    private fun readAsset(label: String, load: () -> ByteArray?): ByteArray? = synchronized(accessLock) {
        lastReadWhy = null
        if (closed) { lastReadWhy = "$label: the game files are closed (the art run let go)"; return@synchronized null }
        for (attempt in 0..4) {
            CascNative.takeNeed()
            val bytes = load()
            status = CascNative.lastStatus()
            // issues #8 / #9: is this game folder's Data the build's? (the first try: read here = local, a fetch needed = from the CDN)
            if (attempt == 0 && bytes != null) { if (!streamed) DataStaleness.count(root, buildKey, local = true); missWindow.note(false) }
            if (bytes != null) return@synchronized bytes
            val need = CascNative.takeNeed() ?: break
            if (attempt == 0) { if (!streamed) DataStaleness.count(root, buildKey, local = false); missWindow.note(true) }
            if (attempt == 4 || status == CascNative.ENCRYPTED) break
            if (!fetch(root, cache, File(need))) {
                lastReadWhy = "$label: not on this device, and ${KitBuild.FETCH_FAILED} (${File(need).name}: ${lastFetchWhy ?: "no answer"})"
                return@synchronized null
            }
        }
        val error = CascNative.lastReadError()
        // a damaged cached table (p-casclib-1000): the next open of the game files drops the cache first (once per run)
        // 2026-11-24 (the indoor maps built beside the running game, Build now): the game may write its own Data then (a streamed or direct
        // install fills it as it plays), so a damaged read there is not taken for damaged files - no cache drop, no Repair offer
        if (CascHeal.damaged(error)) {
            if (runCatching { besideGame() }.getOrDefault(false)) android.util.Log.w("WCHARVEST", "$label: CascLib error $error beside the running game: not marked as damage")
            else { readSawDamage = true; readDamagedErr = error; android.util.Log.w("WCHARVEST", "$label: CascLib error $error, the cache goes at the next open") }
        }
        lastReadWhy = "$label: " + when (status) {
            CascNative.UNKNOWN -> "not in this game build's index (does the folder match its .build.info?)"
            CascNative.NOT_PRESENT -> "not on this device (is the game folder fully copied or downloaded?)"
            CascNative.ENCRYPTED -> "encrypted"
            else -> "read failed (status $status)"
        } + " (CascLib error $error)"
        null
    }

    /**
     * FETCH MANY MISSING GAME FILES AT ONCE (issues #10 / #11, 1.0.9: after a game update each missing file was fetched one at a time,
     * ~0.2 s of latency each, thousands of them). Of [fids], the ones that are not on the device are found (a cheap failed read names
     * the file CascLib needs), then fetched [PARALLEL] at a time with the same fetch as a read (archives, retries, checks), so the
     * reads that follow find them in the cache. Only while the recent reads show many CDN misses (a complete folder: nothing, no
     * second read). [onProgress] gets (done, total) of the fetches. The number fetched.
     */
    fun prefetch(fids: Collection<Int>, letGo: () -> Boolean = { false }, onProgress: (Int, Int) -> Unit = { _, _ -> }): Int {
        if (!missWindow.worthPrefetching()) return 0
        // MEMORY RELIEF 2 (the user's picks, 2026-11-14: "lets go of the game files within one file (check per file / per download batch,
        // not per pack ...)"): [letGo] (the art run's Job.letGoAsked) is asked before each probe read and each download; once it says
        // so the probe ends and no further download starts (the ones in flight finish), and the caller's next checkpoint stops the run
        val needs = synchronized(accessLock) {
            if (closed) LinkedHashSet()
            else probeNeeds(fids, letGo) { fid -> CascNative.takeNeed(); if (CascNative.read(handle, fid) == null) CascNative.takeNeed() else null }
        }
        if (needs.isEmpty() || letGo()) return 0
        val total = needs.size
        val done = java.util.concurrent.atomic.AtomicInteger()
        // issues #138 / #112 (2026-11-11): [onProgress] is the art run's Job.progress, which throws PausedForGame (and the update's /
        // yield stops) when the game comes up; on a pool thread that killed the app. [inPool] hands it back to this thread instead
        val ok = fetchUntil(needs, minOf(PARALLEL, total), letGo, { n -> runCatching { fetch(root, cache, File(n)) }.getOrDefault(false) }) {
            onProgress(done.incrementAndGet(), total)
        }
        android.util.Log.i("WCHARVEST", "prefetch: $ok of $total missing game files fetched ($PARALLEL at a time)" +
            if (letGo()) "; let go of the rest (the art stops)" else "")
        return ok
    }

    /** Track B (interiors): the file's CASC content key without reading it, or null; digests a building's inputs. */
    fun contentKey(fid: Int): ByteArray? = synchronized(accessLock) { if (closed) null else IndoorGeneratorCasc.contentKey(handle, fid) }
    /** a BLP texture (top mip) as a Bitmap, or null */
    fun blp(fid: Int): Bitmap? = read(fid)?.let { toBitmap(Blp.decode(it)) }
    fun blpName(path: String): Bitmap? = readName(path)?.let { toBitmap(Blp.decode(it)) }
    /** a DB2 table, or null (a layout the reader does not know throws inside and comes back null) */
    fun db2(fid: Int): Db2? = run { log?.fids?.add(fid); readAsset("table $fid") { CascNative.readDb2(handle, fid) } }?.let {
        runCatching { Db2(it, "fid $fid") }.onFailure { error ->
            lastReadWhy = "table $fid: ${error.message ?: error.javaClass.simpleName}"
            android.util.Log.w("WCHARVEST", lastReadWhy, error)
        }.getOrNull()
    }

    /** Keys stay in this storage handle; no key material is persisted, logged, or bundled. */
    fun loadClientKeys(): Int = synchronized(accessLock) {
        val keys = (db2(1302850) ?: error(lastReadWhy ?: "TactKey table unreadable"))
            .byteRecords(0xCBA490FC.toInt(), 16)
        val names = (db2(1302851) ?: error(lastReadWhy ?: "TactKeyLookup table unreadable"))
            .byteRecords(0x4983962C, 8)
        check(keys.isNotEmpty() && names.isNotEmpty()) { "the game's key tables have no readable records" }
        var count = 0
        for ((id, key) in keys) {
            val bytes = names[id] ?: error("game key $id has no lookup record")
            val name = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).long
            check(CascNative.addEncryptionKey(handle, name, key)) { "game key $id could not be registered" }
            count++
        }
        count
    }

    override fun close() { synchronized(accessLock) { if (!closed) { closed = true; CascNative.close(handle) } } }

    companion object {
        // CascLib's cache destination and missing-file request are process globals, not handle-local.
        private val accessLock = Any()
        /** the launcher's game-folder choice (its GamePath): every game path comes from it ([GamePaths]) */
        const val PREFS = "wow_forever"
        const val KEY_GAME_PATH = "game_path"

        /** the launcher's game folder (the same setting its Locate / Change Location writes) */
        fun gameRoot(ctx: Context): File {
            val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_GAME_PATH, null)
            return if (p.isNullOrEmpty()) File(Environment.getExternalStorageDirectory(), "WoW Forever") else File(p)
        }

        /**
         * The .build.info row the game runs, as column -> value, or null: the launcher's own order ([WowProduct.choose], which
         * WowClientDownloader uses too). A folder copied from a PC can hold retail too (one shared Data, retail's row first, both Active,
         * Reddit report 2026-10-13): the first active row would read retail's tables, not the game's. The beta (wow_classic_beta) and
         * the launch client (wowf) are both the game; which one a folder runs is [WowProduct]'s choice.
         */
        fun buildRow(root: File): Map<String, String>? = runCatching { WowProduct.choose(root)?.row }.getOrNull()

        /** the game's build row of .build.info ([buildRow]): (product, build key), or null */
        fun activeBuild(root: File): Pair<String, String>? {
            val row = buildRow(root) ?: return null
            val product = row["Product"]?.takeIf { it.isNotEmpty() } ?: return null
            return product to (row["Build Key"] ?: "")
        }

        /** opens the user's game files, or null with the reason in [lastWhy] */
        fun open(ctx: Context): GameFiles? {
            return synchronized(accessLock) { openLocked(ctx) }
        }

        /** this run dropped the download cache once already (p-casclib-1000: never a loop) */
        @Volatile private var healed = false
        /** a read saw a damaged file (CascLib 1000 / 1002 / 1004): the next open drops the cache first */
        @Volatile internal var readSawDamage = false
        private var lastOpenErr = 0

        /**
         * THE SELF-HEAL (p-casclib-1000): an open that fails on a damaged file, or one after a read that saw one, drops the app's
         * download cache (cacheDir/casc and the archive indexes held in memory) ONCE per run and opens again; still damaged, the
         * message says plainly what to do, with CascLib's reason.
         */
        private fun openLocked(ctx: Context): GameFiles? {
            if (CascHeal.shouldHeal(0, healed, readSawDamage)) heal(ctx, "a read saw a damaged file")
            openOnce(ctx)?.let { return it }
            if (CascHeal.shouldHeal(lastOpenErr, healed)) {
                heal(ctx, "the open failed with CascLib error $lastOpenErr")
                openOnce(ctx)?.let { return it }
            }
            // #577: the words follow how the folder was installed, and the start screen offers Repair ([damagedErr])
            damagedErr = if (CascHeal.damaged(lastOpenErr)) lastOpenErr else 0
            if (damagedErr != 0) lastWhy = CascHeal.damagedMessage(lastOpenErr, CascHeal.route(gameRoot(ctx)))
            return null
        }

        /** #577: the last open failed on damaged game files even after the self-heal (CascLib's error), 0 = not */
        @Volatile var damagedErr = 0
            private set
        /** #577: a read in this process met a damaged game file (CascLib's error; an art step then fails on it), 0 = none since a repair */
        @Volatile var readDamagedErr = 0
            internal set
        /** #577: the start screen offers Repair (an open or a read met damaged game files) */
        val repairWanted: Boolean get() = damagedErr != 0 || readDamagedErr != 0

        /**
         * #577: one game file by its whole encoding key (hex) from the CDN (a loose file, or its range in an archive), into the app's own
         * cache as CascLib's own fetches are; a copy kept there before is fetched again. The file, or null ([lastFetchWhy] says why).
         */
        fun fetchByKey(ctx: Context, ekey: String): File? {
            val root = gameRoot(ctx)
            val cache = File(ctx.cacheDir, "casc").apply { mkdirs() }
            val to = File(cache, "data/${ekey.take(2)}/${ekey.drop(2).take(2)}/$ekey")
            to.delete()
            return if (runCatching { fetch(root, cache, to) }.getOrDefault(false) && to.isFile) to else null
        }

        /**
         * #577: after a repair the next open starts clean: the app's download cache goes (the files fetched for the repair with it) and
         * the self-heal may run again in this process
         */
        fun afterRepair(ctx: Context) = synchronized(accessLock) {
            File(ctx.cacheDir, "casc").deleteRecursively()
            CdnArchives.forget()
            healed = false; readSawDamage = false; damagedErr = 0; readDamagedErr = 0; lastWhy = null
        }

        private fun heal(ctx: Context, why: String) {
            healed = true; readSawDamage = false
            val cache = File(ctx.cacheDir, "casc")
            val bytes = runCatching { cache.walkBottomUp().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L)
            android.util.Log.w("WCHARVEST", "self-heal: $why; dropping the download cache (${bytes / 1024} KB) and opening again")
            cache.deleteRecursively()
            CdnArchives.forget()
        }

        /** the art's line while an open downloads the game's tables (ArtHarvest sets it around its open; b-art-progress) */
        @Volatile var onTables: ((String) -> Unit)? = null
        @Volatile private var tables: TablesProgress.Counter? = null

        /** mobile data (a metered network) now: the progress line says Wi-Fi is better */
        private fun metered(ctx: Context): Boolean = runCatching {
            (ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).isActiveNetworkMetered
        }.getOrDefault(false)

        /** the character picture's own open: only what is on this device. No table is fetched, nothing is healed or judged; null = not today */
        fun openLocal(ctx: Context): GameFiles? = synchronized(accessLock) { openOnce(ctx, fetching = false) }

        private fun openOnce(ctx: Context, fetching: Boolean = true): GameFiles? {
            tables = onTables?.let { emit -> TablesProgress.Counter(metered(ctx), emit) }
            lastOpenErr = 0
            if (!CascNative.available) { lastWhy = "this build has no file reader"; return null }
            val root = gameRoot(ctx)
            val (product, key) = activeBuild(root) ?: run { lastWhy = "no game files found in ${root.path}"; return null }
            // the build's ENCODING / ROOT tables are not kept on the device after the launcher's update (the client fetches them):
            // CascLib downloads them once per build into the app's own cache (h1, 2026-10-09: error 2 without this)
            val cache = File(ctx.cacheDir, "casc").apply { mkdirs() }
            CascNative.setDownloadRoot(cache.path)
            // h2's stage probe (2026-10-09): after the launcher's update the build's DOWNLOAD / INSTALL / VFS tables are only on the CDN,
            // and CascLib's own sockets cannot fetch them on Android. So: CascLib names the file it needs, the phone's HTTPS fetches it
            // into the cache, and the open runs again (a handful of files, once per game build)
            if (fetching && File(root, DataStaleness.STREAMED).exists()) fetchVfs(root, cache, key)
            var h = 0L
            var downloadFailure: String? = null
            for (attempt in 0 until MAX_FETCHES) {
                CascNative.takeNeed()
                h = CascNative.open(root.path, product, localeMask(root))
                if (h != 0L) break
                val need = CascNative.takeNeed() ?: break
                if (!fetching) { downloadFailure = "a game table is not on this device (${File(need).name})"; break }
                if (!fetch(root, cache, File(need))) {
                    downloadFailure = "a game table could not be downloaded (${File(need).name}: ${lastFetchWhy ?: "no answer"})"
                    break
                }
            }
            if (h == 0L) {
                val err = CascNative.lastOpenError()
                lastOpenErr = if (downloadFailure == null) err else 0
                lastWhy = downloadFailure ?: "the game files could not be opened (CascLib error $err${if (err == 2) ": a file it needs is missing" else ""})"
                android.util.Log.w("WCHARVEST", "open ${root.path} $product: error $err")
                return null
            }
            lastWhy = null
            damagedErr = 0
            return GameFiles(h, root, product, key, cache)
        }
        /**
         * THE ROOT'S VFS PARTS OF A DIRECT INSTALL (direct6 on the Thor: "table 996357: not in this game build's index"): CascLib treats
         * them as optional and goes on without them when they are neither in the local storage nor fetched, and the files they name are
         * then unknown. Its open only names one file at a time, so all of them (584 files, 140 MB, 70707) come here, once per build.
         */
        private fun fetchVfs(root: File, cache: File, key: String) {
            val config = File(root, "Data/config/${key.take(2)}/${key.drop(2).take(2)}/$key")
            val missing = runCatching { vfsKeys(config.readText()) }.getOrDefault(emptyList())
                .map { File(cache, "data/${it.take(2)}/${it.drop(2).take(2)}/$it") }.filter { !it.isFile }
            if (missing.isEmpty()) return
            onTables?.invoke("Downloading the game's tables")
            android.util.Log.i("WCHARVEST", "vfs: fetching ${missing.size} files")
            val bad = java.util.concurrent.atomic.AtomicInteger()
            inPool(missing, PARALLEL, "art-vfs", 30) { f -> if (!runCatching { fetch(root, cache, f) }.getOrDefault(false)) bad.incrementAndGet() }
            android.util.Log.i("WCHARVEST", "vfs: done, ${bad.get()} failed")
        }

        /**
         * memory relief 2: the game files [prefetch] must fetch, of [fids] (each once): [need] = the file CascLib asks for to read one,
         * null = it is here. [letGo] is asked before each one: once it says so, what was found so far. Pure (the tests)
         */
        internal fun probeNeeds(fids: Collection<Int>, letGo: () -> Boolean, need: (Int) -> String?): LinkedHashSet<String> {
            val out = LinkedHashSet<String>()
            for (fid in fids.toSet()) {
                if (letGo()) break
                need(fid)?.let { out.add(it) }
            }
            return out
        }

        /**
         * memory relief 2: [fetch] each of [items] on [threads] pool threads ([inPool]); one not started yet is skipped once [letGo] says
         * so (the ones in flight finish). [done] after each fetch (it may throw: back on the calling thread). The number fetched.
         */
        internal fun <T> fetchUntil(items: Collection<T>, threads: Int, letGo: () -> Boolean, fetch: (T) -> Boolean, done: () -> Unit): Int {
            val ok = java.util.concurrent.atomic.AtomicInteger()
            inPool(items, threads, "art-fetch", 10) { n ->
                if (letGo()) return@inPool
                if (fetch(n)) ok.incrementAndGet()
                done()
            }
            return ok.get()
        }

        /**
         * THE ART'S POOLS CARRY THEIR FAILURES HOME (issues #138 / #112, 2026-11-11: "ArtHarvest$PausedForGame" uncaught on art-fetch-N,
         * from Job.progress inside prefetch's onProgress, when the game came up mid-fetch: the whole app died). Runs [task] for each of
         * [items] on [threads] pool threads, waits up to [waitMin] minutes, and rethrows the first throw on the CALLING thread (the art
         * run's worker, where ArtHarvest's pause / yield / update handling catches it). After a throw the items not started yet are skipped;
         * the ones in flight finish (and any later throws are added to the first as suppressed).
         */
        internal fun <T> inPool(items: Collection<T>, threads: Int, name: String, waitMin: Long, task: (T) -> Unit) {
            if (items.isEmpty()) return
            val failed = java.util.concurrent.atomic.AtomicReference<Throwable?>()
            val pool = java.util.concurrent.Executors.newFixedThreadPool(threads.coerceIn(1, items.size), BgThreads.factory(name))
            try {
                for (item in items) pool.execute {
                    if (failed.get() == null) {
                        try { task(item) } catch (t: Throwable) {
                            if (!failed.compareAndSet(null, t)) failed.get()?.takeIf { it !== t }?.let { f -> synchronized(f) { f.addSuppressed(t) } }
                        }
                    }
                }
            } finally {
                pool.shutdown()
                pool.awaitTermination(waitMin, java.util.concurrent.TimeUnit.MINUTES)
            }
            failed.get()?.let { throw it }
        }

        /** the encoding keys of a build config's vfs-root / vfs-N lines (each "content key, encoding key"; the -size lines are not keys) */
        internal fun vfsKeys(config: String): List<String> = config.lineSequence()
            .mapNotNull { Regex("""^vfs-[a-z0-9]+ = (.+)$""").find(it.trim())?.groupValues?.get(1)?.trim()?.split(' ')?.last() }.toList()

        private const val MAX_FETCHES = 40          // the build's DOWNLOAD / INSTALL tables + the root's VFS parts: a handful, once per game build

        /**
         * One file CascLib needs, fetched over HTTPS from the CDN servers the game's own .build.info names (its https "CDN Servers",
         * else "CDN Hosts" over HTTPS: CdnHttps; "CDN Path"):
         * [to] is CascLib's cache path (<cache>/data/xx/yy/<key> or config/…); the same relative path on the CDN. Written whole or not at all.
         */
        private fun fetch(root: File, cache: File, to: File): Boolean {
            val rel = to.path.removePrefix(cache.path).trimStart('/')
            if (rel == to.path || rel.isEmpty()) return false
            val cols = buildRow(root) ?: return false
            // HTTPS base URLs ("https://level3.ssl.blizzard.com"); one whose certificate failed is skipped (CdnHttps)
            val hosts = CdnHttps.usable(CdnHttps.servers(cols["CDN Servers"], cols["CDN Hosts"]))
            val path = cols["CDN Path"].orEmpty().trim('/')
            // a game file (data/xx/yy/<encoding key>) the CDN may keep only inside an archive: find it and fetch its byte range. Once one
            // loose game file has answered 404, the rest go to the archives first (issue #7: the loose try cost about 6 s per file)
            val ekey = Regex("""data/[0-9a-f]{2}/[0-9a-f]{2}/([0-9a-f]{32})""").matchEntire(rel)?.groupValues?.get(1)
                ?: return download(hosts, path, rel, to)
            val archive = {
                val log = { m: String -> android.util.Log.i("WCHARVEST", m); Unit }
                CdnArchives.locate(root, cache, cols["CDN Key"].orEmpty(),
                    ekey.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), { r, f -> download(hosts, path, r, f) }, log)
                    ?.let { CdnArchives.fetch(hosts, path, it, to, log) } ?: false
            }
            val archiveFirst = looseMissing
            if (archiveFirst && archive()) return true
            if (download(hosts, path, rel, to, missingIsFinal = true)) return true
            // 1.0.17 (the player reports #17 / #22 / #23 / #25 / #32: "5 hours and only 54%"): level3.blizzard.com answers a loose file
            // it keeps only inside an archive with 403, not 404 - every file then cost ~7 s (every host, twice) before the archive
            if (lastFetchWhy?.let { looseRefusal(it) } == true) looseMissing = true
            return !archiveFirst && archive()
        }

        /** the art's fetches at once (prefetch): the CDN answers each in ~0.2 s, so a handful in flight hides most of it */
        const val PARALLEL = 6

        /** the last reads' misses (prefetch only pays when many files are missing: a complete folder never pays twice) */
        internal val missWindow = MissWindow()

        /** the CDN's "not here as a loose file" (404, or 403 from level3): final for that file, and the archives first from then on */
        internal fun looseRefusal(why: String): Boolean = why.startsWith("HTTP 404") || why.startsWith("HTTP 403")

        /** a loose game file has answered 404 / 403 (the CDN keeps them inside archives): the next ones try the archives first */
        @Volatile private var looseMissing = false

        /** why the last CDN fetch failed (HTTP 503 from <host>, timed out...): the art's message keeps the real reason */
        @Volatile var lastFetchWhy: String? = null
            internal set

        /**
         * one loose CDN file ([rel] under the CDN path) to [to], whole or not at all; every host, twice (CdnRetry). Issue #41: a network
         * error part-way KEEPS the .part and the next try asks for the rest (CdnResume); rounds go on while they still add bytes, and a
         * part left by an earlier open is resumed too. [to] itself is only ever the whole, checked file.
         */
        private fun download(hosts: List<String>, path: String, rel: String, to: File, missingIsFinal: Boolean = false): Boolean {
            to.parentFile?.mkdirs()
            // its own name: CdnArchives' range fetch of the same file uses <file>.part (truncated there), never this kept part
            val tmp = File(to.path + ".loose.part")
            var size = -1L                 // the whole file's length, once an answer said it
            var round = 0
            var why: String?
            while (true) {
                val before = if (tmp.isFile) tmp.length() else 0L
                why = CdnRetry.run(hosts, final = { missingIsFinal && looseRefusal(it) }) { host ->
                    val have = CdnResume.rangeFor(if (tmp.isFile) tmp.length() else 0L, size)
                    if (have == 0L) tmp.delete()
                    val c = java.net.URL("$host/$path/$rel").openConnection() as java.net.HttpURLConnection
                    c.connectTimeout = 15_000; c.readTimeout = 60_000
                    if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
                    var drop = false               // only an answer that proves the part wrong drops it (CdnResume.dropsPart)
                    try {
                        val from = when (val u = CdnResume.use(c.responseCode, c.getHeaderField("Content-Range"), c.contentLengthLong, have, size)) {
                            is CdnResume.Use.Refuse -> { drop = CdnResume.dropsPart(u.why); return@run u.why }
                            is CdnResume.Use.Append -> { size = u.size; have }
                            is CdnResume.Use.Fresh -> { size = u.size; 0L }
                        }
                        // the big tables (ENCODING, ROOT) say how far they are (b-art-progress)
                        val counter = tables?.takeIf { size >= TablesProgress.MIN_BYTES }
                        counter?.start(size)
                        c.inputStream.use { i -> java.io.RandomAccessFile(tmp, "rw").use { o ->
                            o.setLength(from); o.seek(from)
                            val buf = ByteArray(1 shl 16); var n = from
                            counter?.progress(n)
                            while (true) { val k = i.read(buf); if (k < 0) break; o.write(buf, 0, k); n += k; counter?.progress(n) }
                        } }
                        // whole and the right kind before it is used: a short or damaged answer never lands in the cache (p-casclib-1000)
                        CascHeal.problem(rel, tmp, size)?.let { drop = CdnResume.dropsPart(null, damaged = true); return@run "a damaged download ($it)" }
                        if (!tmp.renameTo(to)) { to.delete(); if (!tmp.renameTo(to)) return@run "could not save it" }
                        android.util.Log.i("WCHARVEST", "fetched $rel (${to.length()} bytes) from $host" + if (from > 0) " (resumed at $from)" else "")
                        counter?.finish()
                        null
                    } catch (e: java.io.IOException) {
                        CdnHttps.note(host, e)     // a failed certificate: that server skipped for a while (Korea's cloudn.co.kr)
                        throw e
                    } finally { c.disconnect(); if (drop) tmp.delete() }
                }
                if (why == null) break
                val grew = (if (tmp.isFile) tmp.length() else 0L) - before
                if (!CdnResume.keepGoing(grew, ++round)) break
                android.util.Log.i("WCHARVEST", "resuming $rel at ${tmp.length()} bytes (round ${round + 1}; the last one stopped: $why)")
            }
            if (why != null) { lastFetchWhy = why; android.util.Log.w("WCHARVEST", "could not fetch $rel: $why" +
                if (tmp.isFile) " (${tmp.length()} bytes kept for the next try)" else "") }
            return why == null
        }

        /** CASC's locale flags (CascLib's CASC_LOCALE_*) */
        private val LOCALES = mapOf("enUS" to 0x2, "koKR" to 0x4, "frFR" to 0x10, "deDE" to 0x20, "zhCN" to 0x40, "esES" to 0x80,
            "zhTW" to 0x100, "enGB" to 0x200, "esMX" to 0x1000, "ruRU" to 0x2000, "ptBR" to 0x4000, "itIT" to 0x8000, "ptPT" to 0x10000)

        /**
         * The install's TEXT locale (Map's trap, 2026-10-09: the map art carries baked-in labels, so it must be the player's own language):
         * .build.info's active Tags ("enUS text?"), else Config.wtf's textLocale, else enUS.
         */
        fun localeMask(root: File): Int {
            val tags = buildRow(root)?.get("Tags").orEmpty()
            Regex("""([a-z]{2}[A-Z]{2}) text\?""").find(tags)?.groupValues?.get(1)?.let { LOCALES[it] }?.let { return it }
            val wtf = runCatching { File(WowProduct.flavorDir(root), "WTF/Config.wtf").readText() }.getOrDefault("")
            Regex("""SET textLocale "([a-zA-Z]{4})"""").find(wtf)?.groupValues?.get(1)?.let { LOCALES[it] }?.let { return it }
            return 0x2
        }

        @Volatile var lastWhy: String? = null
            private set

        fun toBitmap(img: Blp.Image?): Bitmap? = img?.let { Bitmap.createBitmap(it.argb, it.w, it.h, Bitmap.Config.ARGB_8888) }
    }
}

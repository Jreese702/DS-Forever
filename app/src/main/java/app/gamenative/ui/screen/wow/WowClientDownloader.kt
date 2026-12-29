package app.gamenative.ui.screen.wow

import app.gamenative.utils.Net
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.io.DataInputStream
import java.io.InputStream
import com.jrees.wowcompanion.CdnStream
import com.jrees.wowcompanion.GameRegion
import com.jrees.wowcompanion.WowProduct
import com.jrees.wowcompanion.CdnHttps
import com.jrees.wowcompanion.WowSwitch
import java.time.LocalDate
import timber.log.Timber

/**
 * The game client's updater. DS Forever launch support (2026-10-13): the product, its flavor folder, exe and patch URL are no longer
 * the beta's constants but the game folder's own ([WowProduct]: the beta wow_classic_beta or the launch client wowf, from .build.info).
 */
object WowClientDownloader {
    const val BUILD_INFO = WowProduct.BUILD_INFO
    private const val PLATFORM_ARCH = "arm64"
    private const val EXCLUDED_ARCH = "x86_64"
    private const val DEFAULT_CDN_PATH = "tpr/wow"

    /**
     * the region a direct install starts in: the player's pick, else the device's country (the user, 2026-11-11: regions fix - the one
     * country table is GameRegion.guess, no second copy here)
     */
    private fun directBranch(region: String?) = region ?: GameRegion.guess(java.util.Locale.getDefault().country)
    private val DEFAULT_CDN_HOSTS = CdnHttps.DEFAULT_HOSTS

    /**
     * a product's patch servers (versions, cdns), tried in turn: Blizzard's HTTPS version service, us then eu ([WowProduct.patchUrls];
     * upstream v2.3.7 7d0b00d0 moved off the plain-HTTP port 1119). The tests point it at a local server
     */
    @Volatile internal var patchUrlsFor: (WowProduct) -> List<String> = { it.patchUrls }

    /**
     * China (mainland)'s patch servers (GameRegion.isChina: the region checked, else the install's Branch): Battle.net China's version
     * service first ([CdnHttps.CHINA_PATCH_SERVER]), then [patchUrlsFor]. Every other region: [patchUrlsFor] alone, as before
     */
    @Volatile internal var chinaPatchUrlsFor: (WowProduct) -> List<String> = { listOf("${CdnHttps.CHINA_PATCH_SERVER}/${it.code}") + patchUrlsFor(it) }

    /** the patch servers for [product] and the region [region] (null = not known: the usual ones). Pure but for the two settings */
    internal fun patchBases(product: WowProduct, region: String?): List<String> =
        if (GameRegion.isChina(region)) chinaPatchUrlsFor(product) else patchUrlsFor(product)

    /** one patch server for every product (the tests' local server): setting it replaces [patchUrlsFor] */
    internal var patchUrlFor: (WowProduct) -> String
        get() = { patchUrlsFor(it).first() }
        set(value) { patchUrlsFor = { listOf(value(it)) } }

    private val patchHttp by lazy {
        Net.http.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    data class VersionCheckResult(
        val localVersion: String,
        val remoteVersion: String,
        val isOutdated: Boolean,
        val remoteBuildConfig: String = "",
        val remoteCdnConfig: String = "",
        val remoteCdnHosts: List<String> = emptyList(),
        val remoteCdnPath: String = DEFAULT_CDN_PATH,
        /** the client this check was for (its .build.info row is the one [updateGame] rewrites) */
        val product: WowProduct = WowProduct.BETA,
        /** the cdns row's Servers and the versions row's KeyRing (the launch row's columns at the switch) */
        val remoteCdnServers: String? = null,
        val remoteKeyRing: String? = null,
        /** the region whose versions row this is (lowercase): .build.info's Branch / Tags after an update; null = not known */
        val region: String? = null,
    )

    /** the client the game folder [gameRoot] runs ([WowProduct.of]) */
    fun product(gameRoot: File): WowProduct = WowProduct.of(gameRoot)

    /** its flavor folder (Interface, WTF, Logs, the exe) */
    fun flavorDir(gameRoot: File): File = File(gameRoot, product(gameRoot).flavorDir)

    /** its ARM64 exe */
    fun exe(gameRoot: File): File = product(gameRoot).exe(gameRoot)

    /** the row the game runs of the game folder holding [buildInfo] */
    fun readBuildInfo(buildInfo: File): Map<String, String>? =
        runCatching { activeBuild(buildInfo.absoluteFile.parentFile).row }.getOrNull()

    /**
     * [region]: the player's pick (GameRegion.chosen; the user, 2026-11-11: regions fix): the build checked, and then updated, is that
     * region's (regions patch on different days: a US-made install played on EU needs EU's build or its realms are not listed). null =
     * the install's own (.build.info Branch). Adapted from YoruDev-Ryland's WoWForeverywhere ab115f8 / 22a2ab9 (GPL-3.0).
     */
    fun checkVersion(gameRoot: File, region: String? = null): VersionCheckResult? {
        val choice = runCatching { activeBuild(gameRoot) }.getOrElse {
            Timber.w(it, "checkVersion: no readable $BUILD_INFO in $gameRoot")
            return null
        }
        val row = choice.row
        val product = choice.product ?: run {
            Timber.w("checkVersion: wrong product '${row["Product"]}', expected one of ${WowProduct.values().map { it.code }}")
            return null
        }
        val localVersion = row["Version"] ?: run {
            Timber.w("checkVersion: row has no Version")
            return null
        }
        val localBuildKey = row["Build Key"] ?: run {
            Timber.w("checkVersion: row has no Build Key")
            return null
        }

        return remoteCheck(product, row, localVersion, localBuildKey, region)
    }

    /** [product]'s build on its patch server for the install whose .build.info row is [row] and the region [region]; null = no answer */
    private fun remoteCheck(
        product: WowProduct, row: Map<String, String>, localVersion: String, localBuildKey: String, region: String? = null,
    ): VersionCheckResult? = remoteAnswer(product, row, localVersion, localBuildKey, region, patchHttp).result

    /** [remoteCheck]'s result, or why there is none ([PatchWhy]); [http] = the client of this try */
    private fun remoteAnswer(
        product: WowProduct, row: Map<String, String>, localVersion: String, localBuildKey: String, region: String?,
        http: okhttp3.OkHttpClient,
    ): PatchAnswer {
        val fetched = fetchPatchWhy(product, "versions", http, region ?: row["Branch"])
        val versions = fetched.text ?: run {
            Timber.w("checkVersion: the patch server did not answer (${fetched.why?.logWords ?: "?"})")
            return PatchAnswer(null, fetched.why ?: PatchWhy(PatchFail.OTHER))
        }
        val remoteRow = remoteRow(parsePsv(versions), "Region", region, row["Branch"])
            ?: run {
                Timber.w("checkVersion: no remote row in $versions")
                return PatchAnswer(null, PatchWhy(PatchFail.NO_BUILD))
            }
        val remoteVersion = remoteRow["VersionsName"] ?: remoteRow["VersionName"] ?: remoteRow["Version"]
            ?: run {
                Timber.w("checkVersion: no remoteVersion in $remoteRow")
                return PatchAnswer(null, PatchWhy(PatchFail.NO_BUILD))
            }
        val remoteBuildKey = remoteRow["BuildConfig"].orEmpty()

        // the region the row is for (the pick's, else the install's own when the pick has no row: never a hard failure)
        val rowRegion = remoteRow["Region"]?.lowercase()?.takeIf { it.isNotBlank() }
        if (region != null && !region.equals(rowRegion, ignoreCase = true)) {
            Timber.w("checkVersion: no '$region' row; using '${rowRegion ?: "?"}' (the install's ${row["Branch"]})")
        }

        val cdns = fetchPatchWhy(product, "cdns", http, region ?: row["Branch"]).text?.let(::parsePsv).orEmpty()
        val cdnsRow = remoteRow(cdns, "Name", rowRegion, row["Branch"])

        val isOutdated = needsDownload(localVersion, localBuildKey, remoteVersion, remoteBuildKey)
        Timber.i("checkVersion: ${product.code} region=$rowRegion (Branch ${row["Branch"]}) localVersion=$localVersion, " +
            "remoteVersion=$remoteVersion, isOutdated=$isOutdated")
        return PatchAnswer(VersionCheckResult(
            localVersion = localVersion,
            remoteVersion = remoteVersion,
            isOutdated = isOutdated,
            remoteBuildConfig = remoteBuildKey,
            remoteCdnConfig = remoteRow["CDNConfig"].orEmpty(),
            remoteCdnHosts = (cdnsRow?.get("Hosts") ?: row["CDN Hosts"])?.let(::splitHosts) ?: DEFAULT_CDN_HOSTS,
            remoteCdnPath = cdnsRow?.get("Path") ?: row["CDN Path"] ?: DEFAULT_CDN_PATH,
            product = product,
            remoteCdnServers = cdnsRow?.get("Servers"),
            remoteKeyRing = remoteRow["KeyRing"],
            region = rowRegion,
        ), null)
    }

    /** a remote build is another than the install's: its version differs, or its BuildConfig (when the row names one). Pure */
    internal fun needsDownload(localVersion: String, localBuildKey: String, remoteVersion: String, remoteBuildKey: String): Boolean =
        localVersion != remoteVersion || (remoteBuildKey.isNotBlank() && localBuildKey != remoteBuildKey)

    /**
     * THE REGION CARD'S LINE (the user, 2026-11-17: "Switch to EU?" says what happens first): would switching the install whose
     * .build.info row is [local] to the region [target] download another build? [versions] = the patch server's versions rows. The
     * same row the check and the update take ([remoteRow]: the pick, else the install's own Branch). true = a new build downloads,
     * false = this install is that build already, null = no usable row. Pure
     */
    internal fun regionNeedsDownload(local: Map<String, String>, versions: List<Map<String, String>>, target: String): Boolean? {
        val remote = remoteRow(versions, "Region", target, local["Branch"]) ?: return null
        val version = remote["VersionsName"] ?: remote["VersionName"] ?: remote["Version"] ?: return null
        return needsDownload(local["Version"].orEmpty(), local["Build Key"].orEmpty(), version, remote["BuildConfig"].orEmpty())
    }

    /** [regionNeedsDownload] for the game folder [gameRoot] (one small fetch of the patch server's versions); null = not known. Off the main thread */
    fun regionNeedsDownload(gameRoot: File, target: String): Boolean? = runCatching {
        val choice = activeBuild(gameRoot)
        val product = choice.product ?: return null
        val versions = fetchPatch(product, "versions", target) ?: return null
        regionNeedsDownload(choice.row, parsePsv(versions), target)
    }.getOrNull()

    /**
     * THE MENU'S REGION CHECK AFTER THE LAUNCHER IS GONE (WoWForeverScreen's onDispose): the game screen's Menu asks while the game runs,
     * so the check stays set, bound to the install at [path] as it was when the launcher left. [check] for tests.
     */
    internal fun keptRegionCheck(path: String, check: (File, String) -> Boolean? = { r, c -> regionNeedsDownload(r, c) }): (String) -> Boolean? {
        val root = File(path)
        return { code -> check(root, code) }
    }

    /**
     * A STOPPED UPDATE (the user, 2026-11-17: a region switched by mistake started another build's download, with no way out): thrown
     * when [updateGame]'s stop is asked. The old client is untouched (its files are only replaced at the end, all together) and the
     * downloaded parts are deleted; configs and index files already fetched stay (new files beside the old ones, used by nothing yet).
     */
    class UpdateStopped : IOException("The update was stopped")

    /**
     * THE CLIENT'S FILES, STAGED (the user, 2026-11-17): each of [pending] is written beside its file ([temp]) by [write] (which
     * verifies it), [stopped] asked before each one; a stop deletes every temp written and throws [UpdateStopped], the old files
     * untouched. Returns the temp -> file moves, in [pending]'s order (the exe last), for [commit]. Any other failure keeps the temps
     * (a temp already whole is used again by the next try: no second download of the exe on a slow link).
     */
    internal fun <T> stage(pending: List<T>, temp: (T) -> File, dest: (T) -> File, stopped: () -> Boolean, write: (T, File) -> Unit): List<Pair<File, File>> {
        val moves = ArrayList<Pair<File, File>>()
        try {
            for (entry in pending) {
                if (stopped()) throw UpdateStopped()
                val t = temp(entry)
                write(entry, t)
                moves += t to dest(entry)
            }
        } catch (e: UpdateStopped) {
            moves.forEach { it.first.delete() }
            pending.forEach { temp(it).delete() }
            throw e
        }
        return moves
    }

    /** the staged files over the old ones, in order (the exe last: it makes the folder run this client) */
    internal fun commit(moves: List<Pair<File, File>>, wait: (Long) -> Unit = { Thread.sleep(it) }, move: (File, File) -> Unit = WowSwitch::move) =
        moves.forEach { (t, d) -> put(t, d, wait, move) }

    /**
     * ONE STAGED FILE OVER ITS PLACE (issue 773: a first install ended with "...Wow-ARM64.exe.download -> ...Wow-ARM64.exe", yet the exe
     * stood in its place, whole): a move that says it failed is looked at. The staged file gone and its place holding a file of the same
     * size and time = it was moved. The staged file still there = tried again, [MOVE_TRIES] in all. Anything else is the failure it says
     */
    private fun put(t: File, d: File, wait: (Long) -> Unit, move: (File, File) -> Unit) {
        val size = t.length(); val time = t.lastModified()
        for (n in 1..MOVE_TRIES) {
            try { move(t, d); return } catch (e: IOException) {
                Timber.w("commit: try $n of ${d.name}: ${e.javaClass.simpleName}")
                if (!t.exists()) { if (size > 0 && d.length() == size && d.lastModified() == time) return else throw e }
                if (n == MOVE_TRIES) throw e
                wait(300L * n)
            }
        }
    }
    private const val MOVE_TRIES = 3
    /** one install or update of the client at a time: a screen made anew while its first install still ran could start a second one, and
     *  the two shared the staged files' names. The second waits, then finds them in place */
    private val syncLock = Any()

    /** what [switchToLaunch] did */
    sealed class Switch {
        /** nothing to do: the folder does not run the beta, or the beta is not over yet */
        object NotDue : Switch()
        /** the launch client's patch server did not answer (no network, or no wowf build yet): nothing was changed */
        data class NoAnswer(val why: String) : Switch()
        /** the folder now runs the launch client */
        data class Done(val version: String) : Switch()
    }

    private val switchLock = Any()

    /**
     * THE BETA IS OVER: MOVE THIS FOLDER TO THE LAUNCH CLIENT (WowSwitch's trigger and design). When [WowSwitch.due] and wowf/versions
     * answers: the wowf row goes into .build.info beside the beta's, then the wowf client is synced as a game update is ([updateGame]:
     * the configs, the _forever_ files with the exe last, the indices, the row's keys). A failure part-way throws; the folder still runs
     * the beta and the next call goes on from where this one stopped. One move at a time (Play and the screen's check may both ask).
     */
    fun switchToLaunch(gameRoot: File, onStatus: (String) -> Unit, today: LocalDate = LocalDate.now()): Switch = synchronized(switchLock) {
        val choice = runCatching { activeBuild(gameRoot, today) }.getOrNull()          // the same day [WowSwitch.due] reads
        if (!WowSwitch.due(choice, today)) return Switch.NotDue
        val row = choice!!.row
        val status: (String) -> Unit = { onStatus(WowSwitch.line(it)) }
        status("Checking World of Warcraft: Forever's patch server...")
        val target = remoteCheck(WowProduct.LAUNCH, row, row["Version"].orEmpty(), row["Build Key"].orEmpty())
            ?.takeIf { it.remoteBuildConfig.isNotBlank() && it.remoteCdnConfig.isNotBlank() }
            ?: return Switch.NoAnswer("Blizzard's World of Warcraft: Forever patch server did not answer").also {
                Timber.w("switchToLaunch: wowf/versions gave no build; the folder stays as it is")
            }
        Timber.i("switchToLaunch: the beta is over; moving ${row["Version"]} -> wowf ${target.remoteVersion}")
        val buildInfo = File(gameRoot, BUILD_INFO)
        val text = buildInfo.readText()
        // a resumed move whose row is already this build's keeps it as it is
        val rowNow = WowProduct.parse(text).firstOrNull { it["Product"] == WowProduct.LAUNCH.code }
        if (rowNow?.get("Build Key") != target.remoteBuildConfig || rowNow["CDN Key"] != target.remoteCdnConfig || rowNow["Active"] != "1") {
            val remote = WowSwitch.Remote(
                version = target.remoteVersion,
                buildConfig = target.remoteBuildConfig,
                cdnConfig = target.remoteCdnConfig,
                cdnHosts = target.remoteCdnHosts,
                cdnPath = target.remoteCdnPath,
                cdnServers = target.remoteCdnServers,
                keyRing = target.remoteKeyRing,
            )
            WowSwitch.replace(buildInfo, WowSwitch.withLaunchRow(text, remote).toByteArray())
        }
        updateGame(gameRoot, target, onStatus = status)
        check(WowProduct.choose(gameRoot, today)?.product == WowProduct.LAUNCH) { "the World of Warcraft: Forever client is not complete" }
        Switch.Done(target.remoteVersion)
    }

    /**
     * REPAIR .build.info BEFORE PLAY (the user, 2026-11-11: updates on slow links; [WowSwitch.repairCdn]): the running row's empty
     * "CDN Hosts" / "CDN Servers" (a failed CDN lookup on a flaky network; the client crashes at start without them) are filled from,
     * in order: [known] (this screen's last check, when its cdns row answered), the patch server's cdns row now, another row of the
     * same file that has them (the last good values), the built-in hosts. Only those cells change. Never throws; true = repaired.
     */
    fun repairBuildInfo(gameRoot: File, known: VersionCheckResult? = null): Boolean = runCatching {
        val choice = activeBuild(gameRoot)
        val product = choice.product ?: return false
        val row = choice.row
        if (!row["CDN Hosts"].isNullOrBlank() && !row["CDN Servers"].isNullOrBlank()) return false
        val buildInfo = File(gameRoot, BUILD_INFO)
        val text = buildInfo.readText()
        val other = WowProduct.parse(text).firstOrNull { !it["CDN Hosts"].isNullOrBlank() && !it["CDN Servers"].isNullOrBlank() }
        val (hosts, servers, from) = when {
            known != null && known.product == product && known.remoteCdnServers != null ->
                Triple(known.remoteCdnHosts, known.remoteCdnServers, "the last check's cdns")
            else -> runCatching { fetchPatch(product, "cdns", row["Branch"]) }.getOrNull()?.let(::parsePsv)
                ?.let { remoteRow(it, "Name", row["Branch"]) }?.takeIf { !it["Hosts"].isNullOrBlank() }
                ?.let { Triple(splitHosts(it.getValue("Hosts")), it["Servers"], "the patch server's cdns") }
                ?: other?.let { Triple(splitHosts(it.getValue("CDN Hosts")), it["CDN Servers"], "another .build.info row") }
                ?: Triple(DEFAULT_CDN_HOSTS, null, "the built-in hosts")
        }
        // the row's own hosts stay when only Servers is empty (its servers then follow those hosts)
        val useHosts = row["CDN Hosts"]?.takeIf { it.isNotBlank() }?.let(::splitHosts) ?: hosts
        val fixed = WowSwitch.repairCdn(text, product.code, useHosts, servers) ?: return false
        WowSwitch.replace(buildInfo, fixed.toByteArray())
        Timber.i("repairBuildInfo: ${product.code}'s empty CDN Hosts/Servers filled from $from")
        runCatching { android.util.Log.i("WCSETUP", "build info: empty CDN Hosts/Servers filled from $from before Play") }
        true
    }.getOrElse { Timber.w(it, "repairBuildInfo: not repaired"); false }

    /** the patch server's row for the install's region ([key] = its region column; .build.info's Branch), else us's, else the first */
    internal fun remoteRow(rows: List<Map<String, String>>, key: String, region: String?): Map<String, String>? =
        rows.firstOrNull { !region.isNullOrBlank() && it[key].equals(region, ignoreCase = true) } ?: rows.firstOrNull { it[key] == "us" }
            ?: rows.firstOrNull()

    /**
     * the row for the player's pick [picked], else the install's own region [own], else us's, else the first (the user, 2026-11-11:
     * regions fix; a pick with no row falls back rather than failing: the research found a strict hard failure did not hold up)
     */
    internal fun remoteRow(rows: List<Map<String, String>>, key: String, picked: String?, own: String?): Map<String, String>? =
        rows.firstOrNull { !picked.isNullOrBlank() && it[key].equals(picked, ignoreCase = true) } ?: remoteRow(rows, key, own)

    /**
     * A DIRECT INSTALL (the user 2026-11-01: "give them the option after install to use local files or install directly"; jaredgei's
     * v2.3.0): an empty folder gets the client and the indexes, about 250 MB, and the game streams the rest from Blizzard's CDN as it
     * plays and keeps it. .build.info comes last, so a stopped install is simply run again.
     */
    fun install(gameRoot: File, region: String? = null, onStatus: (String) -> Unit) {
        onStatus("Checking the latest build...")
        // [region]: the player's pick (regions fix), else the device's country's region
        val target = installTarget(mapOf("Branch" to directBranch(region)), onStatus)
        listOf("Data/data", "Data/indices", "Data/config").forEach { check(File(gameRoot, it).run { isDirectory || mkdirs() }) { "can't write to $gameRoot" } }
        WowSwitch.replace(File(gameRoot, com.jrees.wowcompanion.DataStaleness.STREAMED), ByteArray(0))
        sync(gameRoot, target, fresh = true, onStatus)
    }

    // ------------------------------------------------------------------------------------------------ issue 150: why, and again

    /** what kept the patch server's answer away, in the player's words ([patchFailText]) */
    internal enum class PatchFail { DNS, CONNECT, TLS, TIMEOUT, HTTP, NO_BUILD, NO_SERVERS, OTHER }

    /** [fail], and the server's HTTP code for [PatchFail.HTTP] */
    internal data class PatchWhy(val fail: PatchFail, val http: Int = 0) {
        /** the setup log's words (no address, no host: the kind and the code) */
        val logWords: String get() = when (fail) {
            PatchFail.DNS -> "the server's name was not found (DNS)"
            PatchFail.CONNECT -> "the connection was refused or blocked"
            PatchFail.TLS -> "the secure connection (TLS) failed"
            PatchFail.TIMEOUT -> "timed out"
            PatchFail.HTTP -> "HTTP $http"
            PatchFail.NO_BUILD -> "no build row in its answer"
            PatchFail.NO_SERVERS -> "no download servers in its cdns answer"
            PatchFail.OTHER -> "the connection failed"
        }
    }

    /** a build check's result, or why there is none */
    internal class PatchAnswer(val result: VersionCheckResult?, val why: PatchWhy?)

    /** the install's patch check came to nothing after [tries] tries: [message] is the player's line, [detail] the setup log's */
    class PatchServerException internal constructor(internal val why: PatchWhy, val tries: Int) : IOException(patchFailText(why)) {
        val detail: String get() = "patch server: ${why.logWords}, $tries ${if (tries == 1) "try" else "tries"}"
    }

    /** the line every reason starts with (the words players and replies already know) */
    const val PATCH_NO_ANSWER = "Blizzard's patch server did not answer"

    /** the player's line for [why]: what failed, then what to try. Pure */
    internal fun patchFailText(why: PatchWhy?): String = PATCH_NO_ANSWER + ": " + when (why?.fail) {
        PatchFail.DNS -> "its name could not be found. Check the Wi-Fi, a VPN or an ad blocker."
        PatchFail.CONNECT -> "the connection was blocked. Try another Wi-Fi, or turn off a VPN."
        PatchFail.TLS -> "the secure connection failed. Check the date and time, or try another Wi-Fi."
        PatchFail.TIMEOUT -> "it took too long. Try again, or try another Wi-Fi."
        PatchFail.HTTP -> "it sent back an error (HTTP ${why.http}). Try again later."
        PatchFail.NO_BUILD -> "it listed no build to install. Try again later."
        PatchFail.NO_SERVERS -> "it listed no download servers. Try again in a moment."
        PatchFail.OTHER, null -> "the connection failed. Try again, or try another Wi-Fi."
    }

    /** a network failure's kind, from the exception or its causes. Pure */
    internal fun patchWhy(e: Throwable): PatchWhy {
        var c: Throwable? = e
        var depth = 0
        while (c != null && depth++ < 8) {
            when (c) {
                is java.net.UnknownHostException -> return PatchWhy(PatchFail.DNS)
                is javax.net.ssl.SSLException, is java.security.cert.CertificateException -> return PatchWhy(PatchFail.TLS)
                is java.net.SocketTimeoutException -> return PatchWhy(PatchFail.TIMEOUT)
                is java.net.ConnectException, is java.net.NoRouteToHostException, is java.net.PortUnreachableException ->
                    return PatchWhy(PatchFail.CONNECT)
            }
            // OkHttp's call timeout is a bare InterruptedIOException("timeout")
            if (c is java.io.InterruptedIOException) return PatchWhy(PatchFail.TIMEOUT)
            c = c.cause
        }
        return PatchWhy(PatchFail.OTHER)
    }

    /** a try worth repeating: a network failure or a server's passing trouble (408, 429, 5xx); not another 4xx or a missing build. Pure */
    internal fun patchRetries(why: PatchWhy?): Boolean = when (why?.fail) {
        PatchFail.HTTP -> why.http == 408 || why.http == 429 || why.http >= 500
        PatchFail.NO_BUILD -> false
        else -> true
    }

    /** the install's tries of the patch check: the first, then two more ([patchBackoffMs] apart) with the longer [patchHttpSlow] */
    const val PATCH_TRIES = 3

    /** the waits before the second and the third try (the tests set them to 0) */
    @Volatile internal var patchBackoffMs: List<Long> = listOf(2_000L, 5_000L)

    /** a weak link's client for the retries: 15 s a call, not 6 */
    private val patchHttpSlow by lazy {
        Net.http.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * the direct install's build ([install]): up to [PATCH_TRIES] tries of the patch check (the status line says which), until one gives
     * a build with both configs. Each try's reason goes to the log; the last one's is the [PatchServerException] the player reads
     */
    internal fun installTarget(row: Map<String, String>, onStatus: (String) -> Unit): VersionCheckResult {
        var why: PatchWhy? = null
        var tries = 0
        for (attempt in 0 until PATCH_TRIES) {
            if (attempt > 0) {
                if (!patchRetries(why)) break
                onStatus("Checking the latest build... (try ${attempt + 1} of $PATCH_TRIES)")
                val wait = patchBackoffMs.getOrElse(attempt - 1) { patchBackoffMs.lastOrNull() ?: 0L }
                if (wait > 0) Thread.sleep(wait)
            }
            tries++
            val a = remoteAnswer(WowProduct.LAUNCH, row, "", "", null, if (attempt == 0) patchHttp else patchHttpSlow)
            val r = a.result
            // Tarnn's fork d1bbfb04: a new install needs the cdns row's download servers too (the game crashes at its start without
            // any, and a new install has no earlier row to take them from): an answer without them is no build to install
            if (r != null && r.remoteBuildConfig.isNotBlank() && r.remoteCdnConfig.isNotBlank() && !r.remoteCdnServers.isNullOrBlank()) {
                if (attempt > 0) Timber.i("install: the patch server answered on try ${attempt + 1}")
                return r
            }
            val w = a.why ?: if (r != null && r.remoteBuildConfig.isNotBlank() && r.remoteCdnConfig.isNotBlank()) PatchWhy(PatchFail.NO_SERVERS)
                else PatchWhy(PatchFail.NO_BUILD)
            why = w
            Timber.w("install: patch check try ${attempt + 1} of $PATCH_TRIES: ${w.logWords}")
        }
        throw PatchServerException(why ?: PatchWhy(PatchFail.OTHER), tries)
    }

    /** [stopped]: asked between files; true = stop ([UpdateStopped]; the old install as it was, nothing of it deleted) */
    fun updateGame(gameRoot: File, target: VersionCheckResult, stopped: () -> Boolean = { false }, onStatus: (String) -> Unit) {
        // Tarnn's fork d1bbfb04: a patch answer without a build is refused here, not by a substring error further down
        check(target.remoteBuildConfig.isNotBlank()) { NO_BUILD_CONFIG }
        sync(gameRoot, target, fresh = false, onStatus, stopped)
    }

    /** an update's refusal when the patch server named no build config */
    const val NO_BUILD_CONFIG = "Blizzard's patch server returned no build"

    private fun sync(gameRoot: File, target: VersionCheckResult, fresh: Boolean, onStatus: (String) -> Unit, stopped: () -> Boolean = { false }) = synchronized(syncLock) {
        if (stopped()) throw UpdateStopped()
        val cdn = Cdn(
            servers = CdnHttps.servers(target.remoteCdnServers?.split(' ').orEmpty(), target.remoteCdnHosts),
            path = target.remoteCdnPath.ifEmpty { DEFAULT_CDN_PATH },
        )
        onStatus("Fetching build ${target.remoteVersion} manifest...")
        val buildConfigRaw = cdn.require("config", target.remoteBuildConfig)
        val cdnConfigRaw = target.remoteCdnConfig.takeIf { it.isNotBlank() }?.let { cdn.require("config", it) }

        saveConfig(gameRoot, target.remoteBuildConfig, buildConfigRaw)
        cdnConfigRaw?.let { saveConfig(gameRoot, target.remoteCdnConfig, it) }

        val buildConfig = parseConfig(String(buildConfigRaw))
        val cdnConfig = cdnConfigRaw?.let { parseConfig(String(it)) }
        // the client's files staged beside the old ones, then the index files (new files, used by nothing yet): a stop in either
        // leaves the old client whole. Only then, all at once, the files moved over and .build.info rewritten (no stop from there)
        val moves = syncClient(
            gameRoot = gameRoot,
            product = target.product,
            cdn = cdn,
            buildConfig = buildConfig,
            archives = lazy { cdnConfig?.let { ArchiveLocator(cdn, gameRoot, it.getValue("archives")) } },
            onStatus = onStatus,
            stopped = stopped,
        )
        try {
            cdnConfig?.let { syncIndices(gameRoot, cdn, it, onStatus, stopped) }
            if (stopped()) throw UpdateStopped()
        } catch (e: UpdateStopped) {
            moves.forEach { it.first.delete() }
            throw e
        }
        commit(moves)

        onStatus("Updating build information...")
        if (fresh) WowSwitch.replace(File(gameRoot, BUILD_INFO), WowSwitch.freshBuildInfo(WowSwitch.Remote(
            version = target.remoteVersion, buildConfig = target.remoteBuildConfig, cdnConfig = target.remoteCdnConfig,
            cdnHosts = target.remoteCdnHosts, cdnPath = target.remoteCdnPath, cdnServers = target.remoteCdnServers,
            keyRing = target.remoteKeyRing), target.region ?: directBranch(null)).toByteArray())
        updateBuildInfo(gameRoot, target, buildConfig)
    }

    fun download(gameRoot: File, region: String? = null, onStatus: (String) -> Unit) {
        val choice = activeBuild(gameRoot)
        val row = choice.row
        val product = checkNotNull(choice.product) {
            "Incompatible game product: ${row["Product"]}. Expected ${WowProduct.values().joinToString(" or ") { it.code }}."
        }
        val latest = checkVersion(gameRoot, region)
        if (latest != null && latest.remoteBuildConfig.isNotBlank()) return updateGame(gameRoot, latest, onStatus = onStatus)

        val cdn = Cdn(servers = CdnHttps.servers(row["CDN Servers"], row.getValue("CDN Hosts")), path = row.getValue("CDN Path"))
        onStatus("Reading build ${row["Version"].orEmpty()} manifest...")
        commit(syncClient(
            gameRoot = gameRoot,
            product = product,
            cdn = cdn,
            buildConfig = parseConfig(String(cdn.require("config", row.getValue("Build Key")))),
            archives = lazy {
                ArchiveLocator(cdn, gameRoot, parseConfig(String(cdn.require("config", row.getValue("CDN Key")))).getValue("archives"))
            },
            onStatus = onStatus,
        ))
    }

    /**
     * REPAIR, THE LAUNCHER'S PART (#577, 1.0.37: damaged game files after an unclean stop, and no way back but a reinstall). For the
     * build the folder RUNS (its .build.info row: never an update), every file DS Forever's own install puts in the folder is checked
     * against its checksum and only a damaged or missing one is downloaded again: the build and CDN configs (their MD5 is their name),
     * the client's own files (their MD5 in the install manifest; staged, then moved over together, the exe last) and the CDN archive
     * indexes in Data/indices (checked by their footer). The same for Install directly's folder and a folder copied from a PC. The
     * number of files downloaded again. [stopped] between files ([UpdateStopped]: nothing of the old install deleted).
     */
    fun repairFiles(gameRoot: File, onStatus: (String) -> Unit, stopped: () -> Boolean = { false }): Int {
        val choice = activeBuild(gameRoot)
        val row = choice.row
        val product = checkNotNull(choice.product) { "Incompatible game product: ${row["Product"]}" }
        val cdn = Cdn(servers = CdnHttps.servers(row["CDN Servers"], row["CDN Hosts"].orEmpty()), path = row["CDN Path"].orEmpty().ifEmpty { DEFAULT_CDN_PATH })
        val buildKey = row["Build Key"].orEmpty()
        val cdnKey = row["CDN Key"].orEmpty()
        var fixed = 0
        onStatus("Checking the game's own files...")
        // the configs: a kept copy that is not its name's is downloaded again
        val configs = listOf(buildKey, cdnKey).filter { Regex("[0-9a-f]{32}").matches(it) }.associateWith { key ->
            val f = File(gameRoot, "Data/config/${key.substring(0, 2)}/${key.substring(2, 4)}/$key")
            val kept = f.takeIf { it.isFile }?.readBytes()?.takeIf { configOk(it, key) }
            kept ?: cdn.require("config", key).also { saveConfig(gameRoot, key, it); fixed++ }
        }
        if (stopped()) throw UpdateStopped()
        val buildConfig = parseConfig(String(configs[buildKey] ?: throw IOException("the game folder names no build config")))
        val cdnConfig = configs[cdnKey]?.let { parseConfig(String(it)) }
        val moves = syncClient(
            gameRoot = gameRoot, product = product, cdn = cdn, buildConfig = buildConfig,
            archives = lazy { cdnConfig?.let { ArchiveLocator(cdn, gameRoot, it.getValue("archives")) } },
            onStatus = onStatus, stopped = stopped,
        )
        commit(moves)
        fixed += moves.size
        cdnConfig?.let { cfg ->
            val dir = File(gameRoot, "Data/indices")
            val required = listOf("archives", "patch-archives").flatMap { cfg[it].orEmpty() } +
                listOf("file-index", "patch-file-index", "archive-group", "patch-archive-group").mapNotNull { cfg[it]?.firstOrNull() }
            // only a folder that keeps the CDN's indexes (Install directly's, a copy that brought them): a missing one is fetched there too
            if (dir.isDirectory) {
                val bad = required.distinct().count { !indexFileOk(File(dir, "$it.index"), it) }
                if (bad > 0) { syncIndices(gameRoot, cdn, cfg, onStatus, stopped); fixed += bad }
            }
        }
        runCatching { android.util.Log.i("WCSETUP", "repair: the game's own files checked; $fixed downloaded again") }
        return fixed
    }

    /** the client's changed files, staged ([stage]): the temp -> file moves for [commit], the exe last; empty = nothing to change */
    private fun syncClient(
        gameRoot: File,
        product: WowProduct,
        cdn: Cdn,
        buildConfig: Map<String, List<String>>,
        archives: Lazy<ArchiveLocator?>,
        onStatus: (String) -> Unit,
        stopped: () -> Boolean = { false },
    ): List<Pair<File, File>> {
        // the install manifest through a file too (issue #70): only its decoded table is held, to be parsed
        val installEncoded = File(gameRoot, "Data/.install.blte")
        val install = try {
            if (!cdn.fetchTo("data", buildConfig.getValue("install")[1], installEncoded)) throw IOException("CDN is missing the install manifest")
            ByteArrayOutputStream().also { out -> installEncoded.inputStream().buffered(CdnStream.BUF).use { blteDecode(it, out) } }.toByteArray()
        } finally {
            installEncoded.delete()
        }
        val files = parseInstall(install).filter { it.isClientBinary() }
        check(files.isNotEmpty()) { "No Windows ARM64 client files in this build" }

        val clientDir = File(gameRoot, product.flavorDir)
        // the exe LAST: it is what makes the folder run this client (WowProduct.choose), so a stop before it leaves the old one running
        val pending = files.filter { md5Hex(File(clientDir, it.relativePath)) != it.ckey }
            .sortedBy { it.relativePath.equals(product.exeName, ignoreCase = true) }
        if (pending.isEmpty()) return emptyList()
        val dest = { e: InstallEntry -> File(clientDir, e.relativePath) }
        val temp = { e: InstallEntry -> dest(e).let { d -> File(d.parentFile, "${d.name}.download") } }

        // the same file in the other client's folder (the beta's DLLs at the switch) is copied, not downloaded
        val copies = pending.mapNotNull { entry ->
            WowProduct.values().filter { it != product }.map { File(gameRoot, "${it.flavorDir}/${entry.relativePath}") }
                .firstOrNull { md5Hex(it) == entry.ckey }?.let { entry to it }
        }
        val copied = HashSet<InstallEntry>()
        val copyMoves = stage(copies, { temp(it.first) }, { dest(it.first) }, stopped) { (entry, from), t ->
            onStatus("Copying ${entry.name} (${copied.size + 1}/${copies.size})...")
            t.parentFile?.mkdirs()
            from.copyTo(t, overwrite = true)
            // a copy that does not match is downloaded instead
            if (md5Hex(t) == entry.ckey) copied += entry else t.delete()
        }.filter { it.first.isFile }
        val downloads = pending.filter { it !in copied }
        if (downloads.isEmpty()) return order(copyMoves, pending, dest)

        try {
            onStatus("Looking up client files...")
            if (stopped()) throw UpdateStopped()
            val ekeys = EncodingLookup(cdn, buildConfig.getValue("encoding")[1]).find(downloads.map { it.ckey }.toSet())
            var n = 0
            val moves = stage(downloads, temp, dest, stopped) { entry, t ->
                onStatus("Downloading ${entry.name} (${++n}/${downloads.size})...")
                // a whole temp from a try that failed later (the index files, a lost link) is this file already
                if (t.isFile && md5Hex(t) == entry.ckey) return@stage
                val ekey = ekeys[entry.ckey] ?: throw IOException("${entry.name} is missing from the encoding table")
                // issue #70 (2026-11-11): the encoded client file (the exe is ~68 MB) streams to a file beside it and is decoded
                // from there, never one byte array (the OOM at ResponseBody.bytes() <- Cdn.fetch <- syncClient, Java heap 507/512 MB)
                val d = dest(entry)
                d.parentFile?.mkdirs()
                val encoded = File(d.parentFile, "${d.name}.blte")
                try {
                    if (!cdn.fetchTo("data", ekey, encoded) && archives.value?.readTo(ekey, encoded) != true) {
                        throw IOException("${entry.name} not found on the CDN")
                    }
                    writeVerified(t, entry, encoded)
                } finally {
                    encoded.delete()
                }
            }
            return order(copyMoves + moves, pending, dest)
        } catch (e: UpdateStopped) {
            copyMoves.forEach { it.first.delete() }
            throw e
        }
    }

    /** [moves] in [pending]'s order (the exe last) */
    private fun order(moves: List<Pair<File, File>>, pending: List<InstallEntry>, dest: (InstallEntry) -> File): List<Pair<File, File>> {
        val rank = pending.withIndex().associate { (i, e) -> dest(e).path to i }
        return moves.sortedBy { rank[it.second.path] ?: Int.MAX_VALUE }
    }

    /** [entry] decoded from [encoded] into [temp], checked against its md5 (a mismatch deletes it); [temp] is moved over later ([commit]) */
    private fun writeVerified(temp: File, entry: InstallEntry, encoded: File) {
        temp.parentFile?.mkdirs()
        val digest = MessageDigest.getInstance("MD5")
        encoded.inputStream().buffered(CdnStream.BUF).use { input ->
            DigestOutputStream(temp.outputStream().buffered(), digest).use { blteDecode(input, it) }
        }
        if (hex(digest.digest(), 0, 16) != entry.ckey) {
            temp.delete()
            throw IOException("Checksum mismatch for ${entry.name}")
        }
    }

    private fun saveConfig(gameRoot: File, key: String, bytes: ByteArray) {
        WowSwitch.replace(File(gameRoot, "Data/config/${key.substring(0, 2)}/${key.substring(2, 4)}/$key"), bytes)
    }

    private fun syncIndices(gameRoot: File, cdn: Cdn, cdnConfig: Map<String, List<String>>, onStatus: (String) -> Unit, stopped: () -> Boolean = { false }) {
        val indicesDir = File(gameRoot, "Data/indices")
        indicesDir.mkdirs()
        val required = listOf("archives", "patch-archives").flatMap { cdnConfig[it].orEmpty() } +
            listOf("file-index", "patch-file-index", "archive-group", "patch-archive-group").mapNotNull { cdnConfig[it]?.firstOrNull() }
        // a kept index that is not its name's (a sign-in page saved by an older build, a cut file) is fetched again
        val missing = required.distinct().filter { !indexFileOk(File(indicesDir, "$it.index"), it) }
        missing.forEachIndexed { index, hash ->
            if (stopped()) throw UpdateStopped()
            onStatus("Syncing index archive (${index + 1}/${missing.size})...")
            cdn.indexTo(hash, File(indicesDir, "$hash.index"))
        }
    }

    private fun updateBuildInfo(gameRoot: File, target: VersionCheckResult, buildConfig: Map<String, List<String>> = emptyMap()) {
        val buildInfo = File(gameRoot, BUILD_INFO)
        if (!buildInfo.isFile) return
        val raw = buildInfo.readText()
        val updated = withBuild(raw, target, buildConfig)
        // whole or not at all, the other rows and the line ending as they were
        if (updated != raw) WowSwitch.replace(buildInfo, updated.toByteArray())
    }

    /**
     * .build.info [raw] with [target]'s build in the active row of its product. When [target] is another region's build (the player's
     * pick, the user 2026-11-11: regions fix) the row's Branch, the region tag in its Tags ("US?" -> "EU?") and its CDN Servers / Hosts
     * become that region's too, so the client downloads that region's build. A blank value never replaces one (an empty CDN Servers
     * crashes the client at start). The other rows and the line ending stay as they were.
     */
    internal fun withBuild(raw: String, target: VersionCheckResult, buildConfig: Map<String, List<String>> = emptyMap()): String {
        val nl = if (raw.contains("\r\n")) "\r\n" else "\n"
        val lines = raw.split(nl).dropLastWhile { it.isEmpty() }
        if (lines.isEmpty()) return raw
        val header = psvHeader(lines.first())
        val productIdx = header.indexOf("Product")
        val activeIdx = header.indexOf("Active")
        val tagsIdx = header.indexOf("Tags")
        val updates = mapOf(
            "Branch" to target.region.orEmpty(),
            "Version" to target.remoteVersion,
            "Build Key" to target.remoteBuildConfig,
            "CDN Key" to target.remoteCdnConfig,
            "CDN Hosts" to target.remoteCdnHosts.joinToString(" "),
            // the cdns row's Servers too (the user, 2026-11-11: updates on slow links): an update no longer leaves an empty one as it was
            "CDN Servers" to target.remoteCdnServers.orEmpty(),
            "CDN Path" to target.remoteCdnPath,
            "Install Key" to buildConfig["install"]?.getOrNull(1).orEmpty(),
            "IM Size" to buildConfig["install-size"]?.getOrNull(1).orEmpty(),
        ).mapNotNull { (column, value) -> header.indexOf(column).takeIf { it >= 0 && value.isNotBlank() }?.to(value) }

        val updated = lines.mapIndexed { idx, line ->
            if (idx == 0 || line.isBlank()) return@mapIndexed line
            val cols = line.split("|").toMutableList()
            val matchesProduct = productIdx < 0 || cols.getOrNull(productIdx) == target.product.code
            val isActive = activeIdx < 0 || cols.getOrNull(activeIdx) == "1"
            if (matchesProduct && isActive) {
                updates.forEach { (i, value) -> if (i in cols.indices) cols[i] = value }
                target.region?.takeIf { it.isNotBlank() }?.let { r -> if (tagsIdx in cols.indices) cols[tagsIdx] = regionTags(cols[tagsIdx], r) }
            }
            cols.joinToString("|")
        }
        if (updated == lines) return raw
        return updated.joinToString(nl) + nl
    }

    /** .build.info Tags with its region tag ("US?", "EU?", "KR?", "TW?", "CN?") made [region]'s; Tags without one stay as they are */
    internal fun regionTags(tags: String, region: String): String =
        Regex("""(?<=^|[ :])(US|EU|KR|TW|CN)\?(?=$|[ :])""").replace(tags, "${region.uppercase(java.util.Locale.ROOT)}?")

    private data class InstallEntry(val name: String, val ckey: String, val tags: Set<String>) {
        val relativePath get() = name.replace('\\', '/')

        fun isClientBinary(): Boolean {
            if ("Windows" !in tags || PLATFORM_ARCH !in tags || EXCLUDED_ARCH in tags) return false
            val lower = name.lowercase()
            return !lower.startsWith("utils\\") || "exceptionhandler" in lower
        }
    }

    /**
     * CDN INTEGRITY (the user, 2026-11-11: updates on slow links; jaredgei PR #54, the HughGrant patch): a hotel sign-in page or a
     * proxy answering "200 OK" is never game data. A Range request needs a 206 with exactly the asked length ([rangedOk]); a config
     * (build config / CDN config) must hash to its own key ([configOk]); an archive index to its name ([indexOk]). A host whose answer
     * fails goes on to the next one, and a network failure is never reported as "missing" (a 403/404 elsewhere no longer hides it).
     */
    internal class Cdn(
        /** HTTPS base URLs, e.g. "https://level3.ssl.blizzard.com" ([CdnHttps.servers]; the tests' local server may be http) */
        val servers: List<String>,
        val path: String,
    ) {
        fun require(kind: String, key: String) =
            fetch(kind, key, verify = if (kind == "config") ({ b -> configOk(b, key) }) else null) ?: throw IOException("CDN is missing $kind/$key")

        /**
         * an archive index ("<hash>.index") streamed to [dest] whole or not at all, checked against its name by its footer (issue #70:
         * an archive-group index is tens of MB); false = missing
         */
        fun indexTo(hash: String, dest: File) = fetchTo("data", "$hash.index", dest, verify = { b -> indexOk(b.tail, hash) })

        /**
         * a small body (a config, the install manifest, an encoding-table range) in memory, streamed into an array of its own length
         * (okio's bytes() held it twice). One above [CdnStream.IN_MEMORY_MAX] is refused: those go to [fetchTo] (issue #70)
         */
        fun fetch(kind: String, key: String, range: LongRange? = null, verify: ((ByteArray) -> Boolean)? = null): ByteArray? =
            each(kind, key, range) { response, host ->
                val body = response.body ?: throw IOException("an empty answer from $host")
                val said = body.contentLength()
                // a range holds what the caller asked for (an encoding-table chunk); a whole body at most IN_MEMORY_MAX
                val cap = range?.let { it.last - it.first + 1 } ?: CdnStream.IN_MEMORY_MAX
                if (said > cap) throw IOException("$kind/$key from $host is $said B: too big to hold in memory")
                val out = ByteArrayOutputStream(if (said > 0) said.toInt() else 8192)
                val got = body.byteStream().use { CdnStream.copy(it, out, cap) }
                bodyProblem(response.code, response.header("Content-Length"), response.header("Content-Range"), range, got)
                    ?.let { throw IOException("$it from $host") }
                val bytes = out.toByteArray()
                if (verify != null && !verify(bytes)) throw IOException("$kind/$key from $host is not that file")
                bytes
            }

        /**
         * ANY BODY TO A FILE (issue #70, 2026-11-11: the Java heap OOM during a game update): the body streams to "<dest>.part"
         * with its length and MD5 counted on the way ([CdnStream]), is checked (8838e9e9's 206 + exact length, then [verify]) and only
         * then renamed over [dest]. true = there; false = missing on every host that answered; a failure throws (a retry, not a skip).
         */
        fun fetchTo(kind: String, key: String, dest: File, range: LongRange? = null, verify: ((CdnStream.Body) -> Boolean)? = null): Boolean =
            each(kind, key, range) { response, host ->
                val body = response.body ?: throw IOException("an empty answer from $host")
                dest.absoluteFile.parentFile?.mkdirs()
                val part = File(dest.absoluteFile.parentFile, "${dest.name}.part")
                try {
                    // never more than it said (or than the range asked): a body that runs on is stopped, not written on
                    val limit = range?.let { it.last - it.first + 1 } ?: body.contentLength().takeIf { it >= 0 } ?: Long.MAX_VALUE
                    val got = body.byteStream().use { input -> part.outputStream().buffered(CdnStream.BUF).use { CdnStream.copy(input, it, limit) } }
                    bodyProblem(response.code, response.header("Content-Length"), response.header("Content-Range"), range, got)
                        ?.let { throw IOException("$it from $host") }
                    if (verify != null && !verify(got)) throw IOException("$kind/$key from $host is not that file")
                    WowSwitch.move(part, dest)
                    true
                } finally {
                    part.delete()
                }
            } ?: false

        /**
         * every host in turn: [take] reads a successful answer (it throws an IOException when the answer fails its checks, and the
         * next host is tried). "missing" (null) only when every host that answered said so: a failed one is a network error to retry
         */
        private fun <T> each(kind: String, key: String, range: LongRange?, take: (okhttp3.Response, String) -> T): T? {
            var failure: IOException? = null
            var refused: IOException? = null
            var missing = false
            // a server whose certificate failed is skipped (upstream v2.3.9 efa6e700: Korea's blizzard.gcdn.cloudn.co.kr); the others
            // mirror it, so it is neither a failure nor a "missing" of its own. Certificate checks themselves stay on
            for (server in CdnHttps.usable(servers)) {
                val request = Request.Builder()
                    .url("$server/$path/$kind/${key.substring(0, 2)}/${key.substring(2, 4)}/$key")
                    .apply { if (range != null) header("Range", "bytes=${range.first}-${range.last}") }
                    .build()
                try {
                    Net.http.newCall(request).execute().use { response ->
                        when {
                            response.isSuccessful -> return take(response, server)
                            response.code == 403 || response.code == 404 -> missing = true
                            else -> failure = IOException("HTTP ${response.code} from $server")
                        }
                    }
                } catch (e: IOException) {
                    if (CdnHttps.note(server, e)) refused = e else failure = e
                }
            }
            if (missing && failure == null) return null
            throw failure ?: refused?.let { IOException("every CDN server failed its certificate check (${it.message})", it) }
                ?: IOException("No CDN servers in $BUILD_INFO")
        }
    }

    /**
     * pure (issue #70, 2026-11-11): 8838e9e9's checks on a streamed body, by its counted length: a Range answer is a 206 of
     * exactly the asked length ([rangedOk]); any body is as long as its Content-Length says. null = fine, else why not
     */
    internal fun bodyProblem(code: Int, contentLength: String?, contentRange: String?, range: LongRange?, body: CdnStream.Body): String? {
        val length = contentLength?.toLongOrNull()
        return when {
            range != null && !rangedOk(code, body.size, range, contentRange) -> "not the asked range (HTTP $code, ${body.size} B)"
            length != null && length != body.size -> "a short answer (${body.size} of $length B)"
            else -> null
        }
    }

    /** pure: a ranged answer is a 206 with exactly [range]'s length (and, when it says, a Content-Range starting at its first byte) */
    internal fun rangedOk(code: Int, size: Long, range: LongRange, contentRange: String? = null): Boolean {
        if (code != 206 || size != range.last - range.first + 1) return false
        val start = contentRange?.let { Regex("""^\s*bytes\s+(\d+)-""").find(it)?.groupValues?.get(1)?.toLongOrNull() }
        return start == null || start == range.first
    }

    /** pure: a CDN config file (build config, CDN config) is named by the MD5 of its bytes */
    internal fun configOk(bytes: ByteArray, key: String): Boolean = hex(MessageDigest.getInstance("MD5").digest(bytes), 0, 16) == key.lowercase()

    /**
     * Pure: an archive index is named by the MD5 of its 28-byte footer (checksum size 8, the byte 13 from the end; checked against
     * all 1,485 .index files of the PC's install, 2026-11-11). Anything else (a sign-in page, a cut file) is not that index.
     */
    internal fun indexOk(bytes: ByteArray, name: String): Boolean =
        bytes.size >= 28 && bytes[bytes.size - 13].toInt() == 8 &&
            hex(MessageDigest.getInstance("MD5").digest(bytes.copyOfRange(bytes.size - 28, bytes.size)), 0, 16) == name.lowercase()

    /** [indexOk] for a file on disk (only its footer is read) */
    private fun indexFileOk(f: File, name: String): Boolean = f.isFile && f.length() >= 28 && runCatching {
        java.io.RandomAccessFile(f, "r").use { r -> ByteArray(28).also { r.seek(f.length() - 28); r.readFully(it) } }.let { indexOk(it, name) }
    }.getOrDefault(false)

    private class EncodingLookup(private val cdn: Cdn, private val ekey: String) {
        private data class Chunk(val encodedOffset: Long, val encodedSize: Int, val decodedOffset: Long, val decodedSize: Int)

        private val chunks: List<Chunk> = parseChunkTable(ByteBuffer.wrap(fetchEncoded(0, 8)).getInt(4))

        private fun parseChunkTable(headerSize: Int): List<Chunk> {
            val header = ByteBuffer.wrap(fetchEncoded(0, headerSize))
            val count = header.getInt(8) and 0xFFFFFF
            var encoded = headerSize.toLong()
            var decoded = 0L
            return (0 until count).map { i ->
                val compressedSize = header.getInt(12 + i * 24)
                val decompressedSize = header.getInt(16 + i * 24)
                Chunk(encoded, compressedSize, decoded, decompressedSize).also {
                    encoded += compressedSize
                    decoded += decompressedSize
                }
            }
        }

        private var cachedChunk: Chunk? = null
        private var cachedData: ByteArray = ByteArray(0)

        private fun read(start: Long, length: Int): ByteArray {
            val out = ByteArray(length)
            var written = 0
            for (chunk in chunks) {
                val chunkEnd = chunk.decodedOffset + chunk.decodedSize
                if (chunkEnd <= start || chunk.decodedOffset >= start + length) continue
                val from = maxOf(start, chunk.decodedOffset) - chunk.decodedOffset
                val count = (minOf(start + length, chunkEnd) - chunk.decodedOffset - from).toInt()
                val mode = fetchEncoded(chunk.encodedOffset, 1)[0].toInt().toChar()
                val bytes = if (mode == 'N') {
                    fetchEncoded(chunk.encodedOffset + 1 + from, count)
                } else {
                    decodedChunk(chunk).copyOfRange(from.toInt(), from.toInt() + count)
                }
                bytes.copyInto(out, written)
                written += count
            }
            return out
        }

        private fun decodedChunk(chunk: Chunk): ByteArray {
            if (cachedChunk != chunk) {
                cachedData = decodeChunk(fetchEncoded(chunk.encodedOffset, chunk.encodedSize))
                cachedChunk = chunk
            }
            return cachedData
        }

        private fun fetchEncoded(offset: Long, size: Int) =
            cdn.fetch("data", ekey, offset until offset + size) ?: throw IOException("Encoding file missing")

        fun find(wanted: Set<String>): Map<String, String> {
            val header = ByteBuffer.wrap(read(0, 22))
            val ckeySize = header.get(3).toInt()
            val ekeySize = header.get(4).toInt()
            val pageSize = (header.getShort(5).toInt() and 0xFFFF) * 1024
            val pageCount = header.getInt(9)
            val especSize = header.getInt(18)
            val indexStart = 22L + especSize
            val indexEntrySize = ckeySize + 16
            val index = read(indexStart, pageCount * indexEntrySize)
            val firstKeys = (0 until pageCount).map { hex(index, it * indexEntrySize, ckeySize) }
            val pagesStart = indexStart + pageCount.toLong() * indexEntrySize

            val found = mutableMapOf<String, String>()
            wanted.groupBy { ckey -> firstKeys.binarySearch(ckey).let { if (it >= 0) it else -it - 2 } }
                .filterKeys { it >= 0 }
                .forEach { (page, ckeys) ->
                    val data = read(pagesStart + page.toLong() * pageSize, pageSize)
                    var pos = 0
                    while (pos + 6 + ckeySize <= data.size && data[pos].toInt() != 0) {
                        val keyCount = data[pos].toInt() and 0xFF
                        val ckey = hex(data, pos + 6, ckeySize)
                        if (ckey in ckeys) found[ckey] = hex(data, pos + 6 + ckeySize, ekeySize)
                        pos += 6 + ckeySize + keyCount * ekeySize
                    }
                }
            return found
        }
    }

    private class ArchiveLocator(private val cdn: Cdn, private val gameRoot: File, private val archives: List<String>) {
        /** [ekey]'s range of the archive that holds it, streamed to [dest] (issue #70); false = in none / missing */
        fun readTo(ekey: String, dest: File): Boolean {
            for (archive in archives) {
                val local = File(gameRoot, "Data/indices/$archive.index")
                val index = if (indexFileOk(local, archive)) {
                    local.readBytes()
                } else {
                    if (!cdn.indexTo(archive, local)) continue
                    local.readBytes()
                }
                val buffer = ByteBuffer.wrap(index)
                for (block in 0 until index.size / 4096 * 4096 step 4096) {
                    var pos = block
                    while (pos <= block + 4096 - 24) {
                        if (hex(index, pos, 16) == ekey) {
                            val size = buffer.getInt(pos + 16).toLong() and 0xFFFFFFFFL
                            val offset = buffer.getInt(pos + 20).toLong() and 0xFFFFFFFFL
                            return cdn.fetchTo("data", archive, dest, offset until offset + size)
                        }
                        pos += 24
                    }
                }
            }
            return false
        }
    }

    /**
     * the patch server's [table] ("versions", "cdns") of [product]: each of [patchUrlsFor] in turn until one answers with it. null =
     * a server answered, none with it; a network failure on every one throws the last failure
     */
    private fun fetchPatch(product: WowProduct, table: String, region: String? = null): String? {
        val f = fetchPatchWhy(product, table, patchHttp, region)
        f.failure?.takeIf { f.text == null && f.why?.fail != PatchFail.HTTP }?.let { throw it }
        return f.text
    }

    /** one patch server's answer: its [text], else [why] there is none and the network [failure] behind it (null = it answered) */
    private class PatchFetch(val text: String?, val why: PatchWhy?, val failure: IOException? = null)

    /**
     * [fetchPatch] that keeps WHY nothing came (issue 150: "Blizzard's patch server did not answer" said nothing of the cause): each of
     * [patchUrlsFor] in turn through [http]; a server's error reply (its HTTP code) wins over a later server's network failure, as before.
     * [region]: China (mainland)'s tables are asked of Battle.net China first ([patchBases])
     */
    private fun fetchPatchWhy(product: WowProduct, table: String, http: okhttp3.OkHttpClient, region: String? = null): PatchFetch {
        var failure: IOException? = null
        var why: PatchWhy? = null
        for (base in patchBases(product, region)) {
            try {
                http.newCall(Request.Builder().url("$base/$table").build()).execute().use { response ->
                    if (response.isSuccessful) response.body?.string()?.let { return PatchFetch(it, null) }
                    Timber.w("patch server $base: HTTP ${response.code}")
                    if (why?.fail != PatchFail.HTTP) why = PatchWhy(PatchFail.HTTP, response.code)
                }
            } catch (e: Exception) {
                // any failure, not only IO (the old callers' runCatching took them all: the start's check must never throw)
                Timber.w("patch server $base: ${e.message}")
                failure = e as? IOException ?: IOException(e.message, e)
                if (why?.fail != PatchFail.HTTP) why = patchWhy(e)
            }
        }
        return PatchFetch(null, why ?: PatchWhy(PatchFail.OTHER), failure)
    }

    /** the row the game runs and its client: [WowProduct.choose], the one order the launcher and the companion share */
    private fun activeBuild(gameRoot: File, today: java.time.LocalDate = java.time.LocalDate.now()): WowProduct.Choice {
        check(File(gameRoot, BUILD_INFO).isFile) { "Missing $BUILD_INFO in $gameRoot" }
        return WowProduct.choose(gameRoot, today) ?: throw IllegalStateException("No build in $BUILD_INFO")
    }

    private fun parsePsv(text: String): List<Map<String, String>> {
        val lines = text.lines().filter { it.isNotBlank() && !it.startsWith("#") }
        val header = psvHeader(lines.firstOrNull() ?: return emptyList())
        return lines.drop(1).map { header.zip(it.split("|")).toMap() }
    }

    private fun psvHeader(line: String) = line.split("|").map { it.substringBefore("!") }

    private fun splitHosts(hosts: String) = hosts.split(" ").filter { it.isNotBlank() }

    private fun parseConfig(text: String): Map<String, List<String>> =
        text.lines().filter { "=" in it && !it.startsWith("#") }.associate { line ->
            line.substringBefore("=").trim() to line.substringAfter("=").trim().split(" ").filter { it.isNotEmpty() }
        }

    private fun parseInstall(data: ByteArray): List<InstallEntry> {
        check(data[0] == 'I'.code.toByte() && data[1] == 'N'.code.toByte()) { "Bad install manifest" }
        val buffer = ByteBuffer.wrap(data)
        val hashSize = data[3].toInt()
        val tagCount = buffer.getShort(4).toInt() and 0xFFFF
        val entryCount = buffer.getInt(6)
        val maskSize = (entryCount + 7) / 8
        var pos = 10

        fun readString(): String {
            val end = (pos until data.size).first { data[it].toInt() == 0 }
            return String(data, pos, end - pos).also { pos = end + 1 }
        }

        val tags = (0 until tagCount).map {
            val name = readString()
            pos += 2
            (name to data.copyOfRange(pos, pos + maskSize)).also { pos += maskSize }
        }
        return (0 until entryCount).map { i ->
            val name = readString()
            val ckey = hex(data, pos, hashSize)
            pos += hashSize + 4
            val entryTags = tags.filter { (_, mask) -> mask[i / 8].toInt() and (0x80 ushr (i % 8)) != 0 }.map { it.first }.toSet()
            InstallEntry(name, ckey, entryTags)
        }
    }


    /**
     * BLTE STREAMED (issue #70, 2026-11-11): [input] (an encoded file on disk, a whole body) decoded to [out] one chunk at a
     * time, a 'Z' chunk through an inflater stream, so a 68 MB client file never sits in the heap. The chunk table's sizes bound each
     * chunk; a cut stream or a truncated zlib chunk is an IOException.
     */
    internal fun blteDecode(input: InputStream, out: OutputStream) {
        val d = DataInputStream(input)
        val magic = ByteArray(4).also { d.readFully(it) }
        check(String(magic) == "BLTE") { "Not BLTE data" }
        val headerSize = d.readInt()
        if (headerSize == 0) {
            decodeChunk(d, out)
            return
        }
        val count = d.readInt() and 0xFFFFFF
        val entry = ByteArray(24)
        val sizes = LongArray(count) { d.readFully(entry); ByteBuffer.wrap(entry).getInt(0).toLong() and 0xFFFFFFFFL }
        // the header as it says (12 + 24 per chunk; anything more is skipped, as the offset-based reader did)
        CdnStream.Limited(d, (headerSize - 12 - 24L * count).coerceAtLeast(0)).drain()
        for (size in sizes) CdnStream.Limited(d, size).also { decodeChunk(it, out) }.drain()
    }

    private fun decodeChunk(chunk: ByteArray): ByteArray =
        ByteArrayOutputStream(chunk.size * 2).also { decodeChunk(chunk.inputStream(), it) }.toByteArray()

    /** one chunk (its mode byte, then its body: the rest of [input]) decoded to [out] */
    private fun decodeChunk(input: InputStream, out: OutputStream) {
        val mode = input.read()
        if (mode < 0) throw IOException("Empty BLTE chunk")
        when (mode.toChar()) {
            'N' -> input.copyTo(out, CdnStream.BUF)
            'Z' -> inflate(input, out)
            'F' -> blteDecode(input, out)
            else -> throw IOException("Unsupported BLTE chunk mode ${mode.toChar()}")
        }
    }

    private fun inflate(input: InputStream, out: OutputStream) {
        val inflater = Inflater()
        try {
            // InflaterInputStream: "Unexpected end of ZLIB input stream" (an EOFException) when the chunk is cut
            val z = InflaterInputStream(input, inflater, CdnStream.BUF)
            val buffer = ByteArray(CdnStream.BUF)
            while (true) {
                val n = z.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
            }
            if (!inflater.finished()) throw IOException("Truncated zlib chunk")
        } finally {
            inflater.end()
        }
    }

    private fun md5Hex(file: File): String? {
        if (!file.isFile) return null
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return hex(digest.digest(), 0, 16)
    }

    private fun hex(data: ByteArray, offset: Int, size: Int): String {
        val chars = CharArray(size * 2)
        for (i in 0 until size) {
            val v = data[offset + i].toInt() and 0xFF
            chars[i * 2] = HEX[v ushr 4]
            chars[i * 2 + 1] = HEX[v and 0xF]
        }
        return String(chars)
    }

    private val HEX = "0123456789abcdef".toCharArray()
}

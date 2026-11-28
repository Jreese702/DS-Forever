package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Settings > Add-ons' way in and out, off-device (1.0.9): a pinned package from a local "GitHub" (its release by tag, its asset with
 * Range), checked for its exact size and pinned sha256, kept until a start with the game closed, its folders moved in (the old copy to
 * the backup), and out again to the backup when uninstalled; nothing is ever deleted from AddOns.
 */
class ThirdPartyAddonsTest {
    private val CRLF = "\r\n"
    private lateinit var server: ServerSocket
    private lateinit var tmp: File
    private val choices = HashMap<String, Boolean>()
    private var apiCalls = 0
    private var served = 0L                                    // the bytes the asset route sent (a resume sends fewer)
    private var zipBytes = ByteArray(0)
    /** more routes of the local "GitHub", looked at first (path prefix -> body): a repo's releases list, a newer release, its zip */
    private val routes = java.util.concurrent.ConcurrentHashMap<String, () -> ByteArray>()

    private fun zipOf(vararg files: Pair<String, String>): ByteArray {
        val bo = ByteArrayOutputStream()
        ZipOutputStream(bo).use { z -> for ((n, t) in files) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
        return bo.toByteArray()
    }
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun addon(bytes: ByteArray, sha256: String = sha(bytes)) = ThirdPartyAddons.Addon(
        id = "t", title = "Test", what = "a test", by = "us", license = "MIT", repo = "o/r", version = "1.0",
        core = ThirdPartyAddons.Pkg("t/v1.0", "Test-1.0.zip", bytes.size.toLong(), sha256, listOf("TestA", "TestB")))

    @Before fun up() {
        tmp = Files.createTempDirectory("addons").toFile()
        zipBytes = zipOf("TestA/TestA.toc" to "## Version: 1.0\n", "TestA/a.lua" to "x=1", "TestB/TestB.toc" to "## Version: 1.0\n",
            "Loose/readme.txt" to "not an add-on")
        // a tiny HTTP/1.0 server (the Android test classpath has no JDK HttpServer): the release by tag, the asset with Range
        server = ServerSocket(0, 8, java.net.InetAddress.getByName("127.0.0.1"))
        val base = { "http://127.0.0.1:${server.localPort}" }
        Thread {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { so ->
                    val rd = so.getInputStream().bufferedReader()
                    val path = rd.readLine()?.split(' ')?.getOrNull(1) ?: return@use
                    var range: Int? = null
                    while (true) { val h = rd.readLine() ?: break; if (h.isEmpty()) break
                        Regex("""(?i)^Range:\s*bytes=(\d+)-""").find(h)?.let { range = it.groupValues[1].toInt() } }
                    if (path.startsWith("/repos/")) apiCalls++
                    val extra = routes.entries.filter { path.startsWith(it.key) }.maxByOrNull { it.key.length }
                    val (code, body) = when {
                        extra != null -> 200 to extra.value()
                        path.startsWith("/repos/o/r/releases/tags/") -> 200 to ("{\"tag_name\":\"t/v1.0\",\"assets\":[{\"name\":\"Test-1.0.zip\"," +
                            "\"size\":${zipBytes.size},\"browser_download_url\":\"${base()}/dl/Test-1.0.zip\"}]}").toByteArray()
                        path.startsWith("/dl/") -> { val f = range ?: 0; served += zipBytes.size - f
                            (if (f > 0) 206 else 200) to zipBytes.copyOfRange(f, zipBytes.size) }
                        else -> 404 to ByteArray(0)
                    }
                    val o = so.getOutputStream()
                    o.write(("HTTP/1.0 $code X" + CRLF + "Content-Length: ${body.size}" + CRLF + "Connection: close" + CRLF + CRLF).toByteArray()); o.write(body); o.flush()
                }
            }
        }.apply { isDaemon = true }.start()
        DependencyAddons.api = base()
        DependencyAddons.gameRunning = { false }
        ThirdPartyAddons.settleMs = 200
        ThirdPartyAddons.renameDir = realRename; ThirdPartyAddons.fileRename = realFileRename
        // the real registry's base add-on (Polestar) is never fetched ahead by these tests' start (its worker would call this server)
        ThirdPartyAddons.baseChoice = { false }
        ThirdPartyAddons.start(object : ThirdPartyAddons.Store {
            override fun get(k: String, d: Boolean) = choices[k] ?: d
            override fun put(k: String, v: Boolean) { choices[k] = v }
        }, File(tmp, "private"))
    }

    @After fun down() {
        server.close(); tmp.deleteRecursively(); DependencyAddons.api = "https://api.github.com"
        ThirdPartyAddons.ALL = listOf(ThirdPartyAddons.SPOKEN, ThirdPartyAddons.POLESTAR, ThirdPartyAddons.QUESTTRAIL, ThirdPartyAddons.MANNERS,
            ThirdPartyAddons.WHATSTRAINING)
        ThirdPartyAddons.renameDir = realRename; ThirdPartyAddons.fileRename = realFileRename; ThirdPartyAddons.settleMs = 5_000L
        ThirdPartyAddons.baseChoice = realBaseChoice; ThirdPartyAddons.setBaseChoice = realSetBaseChoice
        ThirdPartyAddons.noFetch = false
    }
    private val realBaseChoice = ThirdPartyAddons.baseChoice
    private val realSetBaseChoice = ThirdPartyAddons.setBaseChoice

    private val realRename = ThirdPartyAddons.renameDir
    private val realFileRename = ThirdPartyAddons.fileRename

    private val game get() = File(tmp, "_classic_beta_")
    private val addons get() = File(game, "Interface/AddOns")

    /** ANDROID'S REGEX IS STRICTER THAN THE PC'S (2026-11-27: a lone "}" in the Polestar check's pattern passed every JVM test and threw
     *  PatternSyntaxException in ThirdPartyAddons' class init on the Thor - no bottom screen). ICU wants every "}" escaped unless it closes
     *  a {n} / {n,m} count: each add-on's name checks and namespace keep to that */
    @Test fun everyPatternKeepsToAndroidsStricterBraces() {
        val pats = ThirdPartyAddons.ALL.flatMap { a -> a.needs.map { it.rx.pattern } + listOfNotNull(a.space?.pattern) }
        assertTrue(pats.isNotEmpty())
        for (p in pats) {
            val closes = Regex("""(?<!\\)\}""").findAll(p).count()
            val counts = Regex("""(?<!\\)\{\d+(,\d*)?\}""").findAll(p).count()
            assertEquals("a bare } in: $p", counts, closes)
        }
    }

    @Test fun nothingWithoutInstall() {
        val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
        assertFalse(ThirdPartyAddons.coreWanted(a))
        ThirdPartyAddons.applyAtStart(game)
        assertFalse(File(addons, "TestA").exists())
        assertEquals(0L, served)
    }

    @Test fun installThenUninstall() {
        val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
        File(addons, "TestA").mkdirs(); File(addons, "TestA/TestA.toc").writeText("## Version: 0.9\n")    // an old copy
        choices["t.core"] = true
        ThirdPartyAddons.fetchNow(a, "core")
        assertEquals(ThirdPartyAddons.Kind.DOWNLOADED, ThirdPartyAddons.status(a, "core").kind)
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test 1.0 installed"))
        assertEquals("1.0", DependencyAddons.installedVersion(File(addons, "TestA")))
        assertTrue(File(addons, "TestB/TestB.toc").isFile)
        assertFalse("only add-on folders go in", File(addons, "Loose").exists())
        val backup = File(game, "Interface/AddOns-backup-dsforever")
        assertTrue("the old copy is kept", backup.listFiles()!!.any { it.name.startsWith("TestA-0.9-") })
        assertTrue(ThirdPartyAddons.coreInstalled(a))
        assertFalse("the download's room is given back", File(tmp, "private/dl/Test-1.0.zip").exists())
        // Uninstall: out to the backup at the next start, never deleted
        choices["t.core"] = false
        assertEquals(ThirdPartyAddons.Kind.REMOVING, ThirdPartyAddons.status(a, "core").kind)
        Thread.sleep(1100)                                              // a new backup stamp
        ThirdPartyAddons.applyAtStart(game)
        assertFalse(File(addons, "TestA").exists()); assertFalse(File(addons, "TestB").exists())
        assertTrue(backup.listFiles()!!.any { it.name.startsWith("TestA-1.0-") } && backup.listFiles()!!.any { it.name.startsWith("TestB-1.0-") })
        assertFalse(ThirdPartyAddons.coreInstalled(a))
    }

    @Test fun aWrongChecksumNeverGoesIn() {
        val a = addon(zipBytes, sha256 = "0".repeat(64)); ThirdPartyAddons.ALL = listOf(a)
        choices["t.core"] = true
        ThirdPartyAddons.fetchNow(a, "core")
        assertEquals(ThirdPartyAddons.Kind.FAILED, ThirdPartyAddons.status(a, "core").kind)
        assertFalse(File(tmp, "private/dl/Test-1.0.zip").exists())
    }

    @Test fun aStoppedDownloadResumes() {
        val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
        choices["t.core"] = true
        val part = File(tmp, "private/dl/Test-1.0.zip.part"); part.parentFile.mkdirs()
        part.writeBytes(zipBytes.copyOfRange(0, 60))                    // 60 bytes came before it stopped, 40 of them synced (#556)
        ThirdPartyAddons.synced(part).writeText("40")
        ThirdPartyAddons.fetchNow(a, "core")
        assertEquals(zipBytes.size - 40L, served)                       // only the rest was asked for, from the last synced byte
        assertEquals(ThirdPartyAddons.Kind.DOWNLOADED, ThirdPartyAddons.status(a, "core").kind)
        assertFalse("the sync note goes with the part", ThirdPartyAddons.synced(part).exists())
    }

    /** #556: the app closed part-way through the unpack: the next start keeps the staging copy and goes on where it stopped */
    @Test fun anUnpackCutShortGoesOnAtTheNextStart() {
        val a = downloaded()
        val p = a.core
        val st = File(staging, "t-core")
        File(st, "TestA").mkdirs()
        File(st, ThirdPartyAddons.UNPACKING).writeText(ThirdPartyAddons.sig(p))
        File(st, "TestA/TestA.toc").writeText("## Version: 1.0\n")                 // whole (its CRC matches)
        File(st, "TestA/a.lua").writeText("x")                                     // cut short
        val wrote = ArrayList<String>()
        ThirdPartyAddons.unpackWrote = { wrote.add(it) }
        val steps = ArrayList<String>()
        try {
            val line = ThirdPartyAddons.applyAtStart(game) { steps.add(it) }
            assertTrue(line, line.contains("Test 1.0 installed"))
        } finally { ThirdPartyAddons.unpackWrote = null }
        assertFalse("TestA.toc was kept, not written again", "TestA/TestA.toc" in wrote)
        assertTrue(wrote.toString(), "TestA/a.lua" in wrote && "TestB/TestB.toc" in wrote)
        assertEquals("x=1", File(addons, "TestA/a.lua").readText())
        assertTrue(ThirdPartyAddons.coreInstalled(a))
        assertFalse("no staging left behind", staging.exists())
        assertTrue(steps.toString(), steps.any { it.startsWith("Installing add-ons: Test") })
        assertEquals("the row is back to Installed", ThirdPartyAddons.Kind.INSTALLED, ThirdPartyAddons.status(a, "core").kind)
    }

    /** #556: a cut-short copy of ANOTHER pin (or no mark at all) is still cleared and unpacked from 0 */
    @Test fun anUnpackOfAnotherPinStartsAgain() {
        val a = downloaded()
        val st = File(staging, "t-core")
        File(st, "TestA").mkdirs()
        File(st, ThirdPartyAddons.UNPACKING).writeText("t/v0.9|1|00")
        File(st, "TestA/old.lua").writeText("old")
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test 1.0 installed"))
        assertFalse("nothing of the other pin's copy went in", File(addons, "TestA/old.lua").exists())
    }

    @Test fun theGameRunningWaits() {
        val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
        choices["t.core"] = true; ThirdPartyAddons.fetchNow(a, "core")
        DependencyAddons.gameRunning = { true }
        ThirdPartyAddons.applyAtStart(game)
        assertFalse(File(addons, "TestA").exists())
        DependencyAddons.gameRunning = { false }
        ThirdPartyAddons.applyAtStart(game)
        assertTrue(File(addons, "TestA").exists())
    }

    /** test40: the questing ones install from Add-ons too ([ThirdPartyAddons.install], Map's picker); "in use" is display only;
     *  switched away they stay (the user: "Keep it installed"); only their Uninstall takes them out */
    @Test fun usedElsewhereInstallsHereAndStays() {
        var chosen = false
        val a = addon(zipBytes).copy(inUse = { chosen }, usedIn = "Map › Quest tracking")
        ThirdPartyAddons.ALL = listOf(a)
        ThirdPartyAddons.applyAtStart(game)
        assertFalse("choosing it elsewhere installs nothing by itself", File(addons, "TestA").exists())
        ThirdPartyAddons.install(a); ThirdPartyAddons.install(a)          // twice: harmless
        ThirdPartyAddons.fetchNow(a, "core")
        ThirdPartyAddons.applyAtStart(game)
        assertTrue(File(addons, "TestA").exists())
        assertTrue(ThirdPartyAddons.status(a, "core").line.contains("not in use"))
        chosen = true
        assertEquals("Installed: in use", ThirdPartyAddons.status(a, "core").line)
        chosen = false
        ThirdPartyAddons.applyAtStart(game)
        assertTrue("kept installed", File(addons, "TestA").exists())
        ThirdPartyAddons.setCore(a, false)                                 // its Uninstall
        assertEquals(ThirdPartyAddons.Kind.REMOVING, ThirdPartyAddons.status(a, "core").kind)
        ThirdPartyAddons.applyAtStart(game)
        assertFalse(File(addons, "TestA").exists())
    }

    /** QuestTrail 3.1.0 -> 3.2.1 (the user: "Update QuestTrail on my Thor"): a new pin updates an installed older version by itself,
     *  its row saying so; downloaded, in at the next start, the old copy to the backup */
    private fun installedThenRepinned(): ThirdPartyAddons.Addon {
        val base = "http://127.0.0.1:${server.localPort}"
        val a = addon(zipBytes).let { it.copy(core = it.core.copy(url = "$base/dl/Test-1.0.zip")) }
        ThirdPartyAddons.ALL = listOf(a)
        choices["t.core"] = true; ThirdPartyAddons.fetchNow(a, "core"); ThirdPartyAddons.applyAtStart(game)
        assertTrue(ThirdPartyAddons.coreInstalled(a))
        val b = a.copy(version = "1.1", core = a.core.copy(tag = "t/v1.1"))
        ThirdPartyAddons.ALL = listOf(b)
        return b
    }

    @Test fun aNewPinUpdatesTheInstalledVersion() {
        val b = installedThenRepinned()
        assertFalse(ThirdPartyAddons.coreInstalled(b))
        assertFalse("an update never takes it out", ThirdPartyAddons.goesOut(b, "core"))
        assertTrue(ThirdPartyAddons.status(b, "core").line, ThirdPartyAddons.status(b, "core").line.startsWith("Update to 1.1"))
        Thread.sleep(1100)                                              // a new backup stamp
        val line = ThirdPartyAddons.applyAtStart(game)                  // small: fetched in the start step itself
        assertTrue(line, line.contains("Test 1.1 installed"))
        assertTrue(ThirdPartyAddons.coreInstalled(b))
        assertEquals("Installed", ThirdPartyAddons.status(b, "core").line)
        assertTrue(File(game, "Interface/AddOns-backup-dsforever").listFiles()!!.any { it.name.startsWith("TestA-1.0-") })
    }

    @Test fun anOlderVersionStillGoesOutOnUninstall() {
        val b = installedThenRepinned()
        ThirdPartyAddons.setCore(b, false)
        assertEquals(ThirdPartyAddons.Kind.REMOVING, ThirdPartyAddons.status(b, "core").kind)
        ThirdPartyAddons.applyAtStart(game)
        assertFalse(File(addons, "TestA").exists())
    }

    @Test fun aDirectUrlNeedsNoReleaseApi() {
        val base = "http://127.0.0.1:${server.localPort}"
        val a = addon(zipBytes).let { it.copy(core = it.core.copy(url = "$base/dl/Test-1.0.zip")) }
        ThirdPartyAddons.ALL = listOf(a)
        choices["t.core"] = true
        ThirdPartyAddons.fetchNow(a, "core")
        assertEquals(ThirdPartyAddons.Kind.DOWNLOADED, ThirdPartyAddons.status(a, "core").kind)
        assertEquals(0, apiCalls)
    }

    /** the pins (2026-11-27: the latest GitHub releases, each downloaded and its size and sha256 checked against GitHub's own digest) */
    @Test fun spokenAndPolestarArePinned() {
        for (a in ThirdPartyAddons.ALL) for ((_, p) in a.pkgs()) {
            assertTrue(p.asset, p.sha256.matches(Regex("[0-9a-f]{64}")) && p.bytes > 0 && p.folders.isNotEmpty())
            assertTrue(p.asset, p.former.none { it in p.folders })
        }
        assertEquals(1480, ThirdPartyAddons.SPOKEN.modules.first { it.id == "quests" }.pkg.mb)
        assertEquals("spoken/v3.13.2", ThirdPartyAddons.SPOKEN.core.tag)
        assertEquals(listOf("quests", "places", "readables", "bosses"), ThirdPartyAddons.SPOKEN.modules.map { it.id })
        assertTrue(ThirdPartyAddons.SPOKEN.core.former.containsAll(listOf("SpokenPlayer", "Spoken_Books", "Spoken_Zones")))
        assertEquals("v0.4.3.1", ThirdPartyAddons.POLESTAR.core.tag)
        // QuestTrail stays exactly as it was: CurseForge's CDN, its pin, nothing followed
        assertEquals("3.2.1", ThirdPartyAddons.QUESTTRAIL.core.tag)
        assertEquals(7_656_314L, ThirdPartyAddons.QUESTTRAIL.core.bytes)
        assertEquals(null, ThirdPartyAddons.QUESTTRAIL.core.follow)
        // Manners: its own GitHub releases now (fpsacha/Manners), its six folders
        assertEquals("fpsacha/Manners", ThirdPartyAddons.MANNERS.repo)
        assertEquals(null, ThirdPartyAddons.MANNERS.core.url)
        assertEquals("Manners", ThirdPartyAddons.MANNERS.core.folders.first())
        assertEquals(6, ThirdPartyAddons.MANNERS.core.folders.size)
        assertEquals(16_270_902L, ThirdPartyAddons.MANNERS.core.bytes)
        assertEquals(listOf("WhatsTraining"), ThirdPartyAddons.WHATSTRAINING.core.folders)
        assertEquals("fusionpit/WhatsTraining", ThirdPartyAddons.WHATSTRAINING.repo)
        // every GitHub package follows its releases, each on its own track: its pin matches it, a prerelease never does
        for (a in ThirdPartyAddons.ALL.filter { it.repo.isNotEmpty() }) for ((_, p) in a.pkgs()) {
            val fo = p.follow!!
            assertTrue(p.tag, fo.tag.matches(p.tag)); assertTrue(p.asset, fo.asset.matches(p.asset))
            assertFalse("a prerelease never matches", fo.tag.matches(p.tag + "-beta.1"))
            assertTrue(p.asset, a.space == null || p.folders.all { a.space.matches(it) })
        }
        assertFalse("another track of the same repo", ThirdPartyAddons.POLESTAR.core.follow!!.tag.matches("client-v0.1.9"))
        assertFalse(ThirdPartyAddons.SPOKEN.core.follow!!.tag.matches("quests-audio/v2.5.0"))
        assertFalse(ThirdPartyAddons.WHATSTRAINING.core.follow!!.tag.matches("11.4.10-beta1"))
        // the add-ons DS Forever calls into carry what it calls
        assertTrue(ThirdPartyAddons.POLESTAR.needs.size > 40)
        assertTrue(ThirdPartyAddons.SPOKEN.needs.any { it.what == "Spoken.StopAll" })
        assertTrue(ThirdPartyAddons.MANNERS.needs.any { it.what == "MannersPrompt" })
    }

    // ---------------------------------------------------------------- kept up to date from GitHub (2026-11-27)
    private val v = """(\d+(?:\.\d+)*)"""
    private fun following(pin: ByteArray = zipBytes, needs: List<ThirdPartyAddons.Need> = emptyList()) = addon(pin).let {
        it.copy(core = it.core.copy(follow = ThirdPartyAddons.Follow(Regex("t/v$v"), Regex("Test-$v\\.zip"))), space = Regex("""Test\w*"""),
            needs = needs, scan = listOf("TestA"))
    }
    private fun rel(tag: String, asset: String, bytes: ByteArray?, pre: Boolean = false, size: Long? = null, digest: String? = null) =
        JSONObject().put("tag_name", tag).put("prerelease", pre).put("assets", JSONArray().put(JSONObject()
            .put("name", asset).put("size", size ?: bytes?.size?.toLong() ?: 1L).put("digest", digest ?: ("sha256:" + (bytes?.let { sha(it) } ?: "a".repeat(64))))))
    /** the local "GitHub" serves [rels] as o/r's releases, and each newer zip by its tag */
    private fun publish(vararg rels: Pair<JSONObject, ByteArray?>) {
        val base = "http://127.0.0.1:${server.localPort}"
        routes["/repos/o/r/releases?"] = { JSONArray().apply { for ((r, _) in rels) put(r) }.toString().toByteArray() }
        for ((r, b) in rels) {
            b ?: continue
            val tag = r.getString("tag_name"); val name = r.getJSONArray("assets").getJSONObject(0).getString("name")
            routes["/repos/o/r/releases/tags/" + java.net.URLEncoder.encode(tag, "UTF-8")] = {
                JSONObject().put("tag_name", tag).put("assets", JSONArray().put(JSONObject().put("name", name).put("size", b.size)
                    .put("browser_download_url", "$base/dl/$name"))).toString().toByteArray()
            }
            routes["/dl/$name"] = { b }
        }
    }
    /** a [following] add-on, its pin 1.0 installed by the start step */
    private fun installed10(pin: ByteArray = zipBytes, needs: List<ThirdPartyAddons.Need> = emptyList()): ThirdPartyAddons.Addon {
        zipBytes = pin
        val a = following(pin, needs); ThirdPartyAddons.ALL = listOf(a)
        ThirdPartyAddons.noFetch = true                                     // no background worker: the test is the worker
        choices["t.core"] = true; ThirdPartyAddons.fetchNow(a, "core"); ThirdPartyAddons.applyAtStart(game)
        assertTrue(ThirdPartyAddons.coreInstalled(a))
        return a
    }
    private val zip11 get() = zipOf("TestA/TestA.toc" to "## Interface: 16001\n## Version: 1.1\n", "TestA/a.lua" to "function Engine.Go() end",
        "TestC/TestC.toc" to "## Interface: 11509, 16001\n## Version: 1.1\n", "LICENSE" to "MIT")

    /** THE VERSION PICK: the newest plain release on the package's own track, above the pin, its asset named for that version, with
     *  GitHub's digest and a believable size; a prerelease, a draft, another track, a misnamed asset, no digest, a huge file: never */
    @Test fun theVersionPick() {
        val p = following().core
        val rels = JSONArray()
            .put(rel("t/v2.0-beta.1", "Test-2.0-beta.1.zip", null, pre = true))
            .put(rel("t/v1.9", "Test-1.9.zip", null).put("draft", true))
            .put(rel("other/v9.0", "Other-9.0.zip", null))
            .put(rel("t/v1.8", "Test-1.7.zip", null))                                 // its asset another version's
            .put(rel("t/v1.6", "Test-1.6.zip", null, digest = ""))                     // no digest
            .put(rel("t/v1.5", "Test-1.5.zip", null, size = p.bytes * 5))               // past GROW times the pin
            .put(rel("t/v1.2", "Test-1.2.zip", null))
            .put(rel("t/v1.10", "Test-1.10.zip", null))
            .put(rel("t/v1.0", "Test-1.0.zip", zipBytes))
        val best = ThirdPartyAddons.newest(rels, p)!!
        assertEquals("1.10 is above 1.2 (numbers, not text)", "t/v1.10", best.getString("tag"))
        assertEquals("Test-1.10.zip", best.getString("asset"))
        assertEquals("a".repeat(64), best.getString("sha256"))
        assertEquals(null, ThirdPartyAddons.newest(JSONArray().put(rel("t/v1.0", "Test-1.0.zip", zipBytes)), p))
        assertEquals("0.4.3.1", ThirdPartyAddons.versionOf("v0.4.3.1"))
        assertEquals("3.13.2", ThirdPartyAddons.versionOf("spoken/v3.13.2"))
        assertEquals("11.4.11", ThirdPartyAddons.versionOf("11.4.11"))
    }

    /** a newer release: found (at most every 6 h per repo), the version in stays installed and in use meanwhile, downloaded by the
     *  worker (never in the start step), in at the next start; its old folders to the backup; "Updated", then nothing newer */
    @Test fun aNewerReleaseGoesInAtTheNextStart() {
        val a = installed10()
        val z = zip11
        publish(rel("t/v1.1", "Test-1.1.zip", z) to z, rel("t/v1.0", "Test-1.0.zip", zipBytes) to null)
        val calls = apiCalls
        assertTrue("1.1 found", ThirdPartyAddons.checkUpdates(force = true))
        assertEquals("one call for the repo", calls + 1, apiCalls)
        assertFalse("not again within 6 h", ThirdPartyAddons.checkUpdates())
        assertEquals(calls + 1, apiCalls)
        assertTrue("1.0 is still in and counts", ThirdPartyAddons.coreInstalled(a))
        assertTrue(ThirdPartyAddons.updateDue(a, "core"))
        assertEquals(ThirdPartyAddons.Kind.INSTALLED, ThirdPartyAddons.status(a, "core").kind)
        assertEquals("1.0", ThirdPartyAddons.versionNow(a))
        assertEquals("Update to 1.1: waiting", ThirdPartyAddons.updateWord(a))
        // the start step never downloads an update itself (Play is not held for it)
        val first = ThirdPartyAddons.applyAtStart(game)
        assertTrue(first, first.contains("Test 1.1 downloading"))
        assertEquals("1.0", DependencyAddons.installedVersion(File(addons, "TestA")))
        ThirdPartyAddons.fetchNow(a, "core")                                // the worker's download, checked by GitHub's digest
        assertEquals("Update to 1.1: next start", ThirdPartyAddons.updateWord(a))
        assertTrue(ThirdPartyAddons.updateReady(a))
        Thread.sleep(1100)                                                  // a new backup stamp
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test 1.1 installed"))
        assertEquals("1.1", DependencyAddons.installedVersion(File(addons, "TestA")))
        assertTrue(File(addons, "TestC/TestC.toc").isFile)
        assertEquals("the package's licence went in with it", "MIT", File(addons, "TestC/LICENSE").readText())
        assertFalse("a folder 1.1 no longer has goes to the backup", File(addons, "TestB").exists())
        assertTrue(backupDir.listFiles()!!.any { it.name.startsWith("TestB-1.0-") } && backupDir.listFiles()!!.any { it.name.startsWith("TestA-1.0-") })
        assertTrue(ThirdPartyAddons.coreInstalled(a)); assertFalse(ThirdPartyAddons.updateDue(a, "core"))
        assertEquals("1.1", ThirdPartyAddons.versionNow(a))
        assertEquals("Updated", ThirdPartyAddons.updateWord(a))
        // a day on, GitHub asked again: nothing newer, up to date
        val later = System.currentTimeMillis() + ThirdPartyAddons.UPDATED_MS + 1000
        assertFalse("nothing newer now", ThirdPartyAddons.checkUpdates(now = later, force = true))
        assertEquals("Up to date", ThirdPartyAddons.updateWord(a, later))
        assertFalse("its download's room back", File(tmp, "private/dl/Test-1.1.zip").exists())
    }

    /** THE UNPACK LIMIT (the Thor, 2026-11-28): Manners' .tga textures unpack 5.5x, past the old x1.5 + 50 MB alone, so neither its pin
     *  nor its update could go in; an audio pack still fits; a zip that grows tenfold is still refused; nothing past MAX_PKG */
    @Test fun theUnpackLimitFitsTexturesNotBombs() {
        fun pkg(bytes: Long) = ThirdPartyAddons.Pkg("t/v1.0", "Test-1.0.zip", bytes, "a".repeat(64), listOf("TestA"))
        assertTrue("Manners 1.12.6: 16.3 MB unpacks to 89.4 MB", ThirdPartyAddons.unpackMax(pkg(16_270_902)) >= 89_400_000)
        assertTrue("Manners 1.14.0: 17.5 MB unpacks to 93.4 MB", ThirdPartyAddons.unpackMax(pkg(17_465_672)) >= 93_400_000)
        assertTrue("Spoken Quests' 1.54 GB audio", ThirdPartyAddons.unpackMax(pkg(1_540_000_000)) >= 1_540_000_000)
        assertTrue("tenfold is a bomb", ThirdPartyAddons.unpackMax(pkg(17_465_672)) < 17_465_672L * 10)
        assertEquals(ThirdPartyAddons.MAX_PKG, ThirdPartyAddons.unpackMax(pkg(3_000_000_000)))
    }

    /** A NEWER RELEASE THAT CANNOT GO IN NEVER BLOCKS THE PIN (the Thor, 2026-11-28: Manners 1.14.0 failed to unpack on a fresh install
     *  and its failure stood in front of the pin, so nothing went in): with nothing of ours in, the pin goes in first; then the newer
     *  release is an update like any other, tried again at the next start */
    @Test fun aNewerReleaseThatCannotGoInLetsThePinGoInFirst() {
        val a = following(zipBytes); ThirdPartyAddons.ALL = listOf(a)
        ThirdPartyAddons.noFetch = true
        choices["t.core"] = true
        val z = zip11
        publish(rel("t/v1.1", "Test-1.1.zip", z) to z, rel("t/v1.0", "Test-1.0.zip", zipBytes) to null)
        assertTrue("1.1 found before anything is in", ThirdPartyAddons.checkUpdates(force = true))
        ThirdPartyAddons.fetchNow(a, "core")                                // the worker fetches the newest: 1.1
        File(addons, "TestA").mkdirs(); File(addons, "TestA/TestA.toc").writeText("## Version: 0.9\n")
        backupDir.parentFile.mkdirs(); backupDir.writeText("in the way")    // 1.1 cannot go in
        ThirdPartyAddons.renameDir = { _, _ -> "refused" }
        val first = ThirdPartyAddons.applyAtStart(game)
        assertTrue(first, first.contains("Test skipped ("))
        assertFalse("its failure does not stand in front of the pin", ThirdPartyAddons.anyFailed(a))
        assertFalse("nothing of ours in", ThirdPartyAddons.coreInstalled(a))
        // the obstacle gone: the pin is what counts now, fetched and in at the next start
        backupDir.delete(); ThirdPartyAddons.renameDir = realRename
        ThirdPartyAddons.fetchNow(a, "core")
        val second = ThirdPartyAddons.applyAtStart(game)
        assertTrue(second, second.contains("Test 1.0 installed"))
        assertEquals("1.0", DependencyAddons.installedVersion(File(addons, "TestA")))
        assertTrue(ThirdPartyAddons.coreInstalled(a))
        // the pin in: 1.1 is an update again, tried at the next start (in now that nothing is in its way)
        assertTrue(ThirdPartyAddons.updateDue(a, "core"))
        ThirdPartyAddons.fetchNow(a, "core")
        Thread.sleep(1100)                                                  // a new backup stamp
        val third = ThirdPartyAddons.applyAtStart(game)
        assertTrue(third, third.contains("Test 1.1 installed"))
        assertEquals("1.1", DependencyAddons.installedVersion(File(addons, "TestA")))
    }

    /** "Up to date": GitHub asked lately and nothing newer than the version in; a pinned-only add-on says nothing */
    @Test fun upToDateWhenNothingNewer() {
        val a = installed10()
        publish(rel("t/v1.0", "Test-1.0.zip", zipBytes) to null)
        assertFalse(ThirdPartyAddons.checkUpdates(force = true))
        assertEquals("Up to date", ThirdPartyAddons.updateWord(a))
        assertEquals(null, ThirdPartyAddons.updateWord(addon(zipBytes)))
    }

    private fun heldBy(z: ByteArray, needs: List<ThirdPartyAddons.Need> = emptyList(), pin: ByteArray = zipBytes): Pair<ThirdPartyAddons.Addon, String> {
        val a = installed10(pin, needs)
        publish(rel("t/v1.1", "Test-1.1.zip", z) to z)
        assertTrue(ThirdPartyAddons.checkUpdates(force = true))
        ThirdPartyAddons.fetchNow(a, "core")
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test 1.1 held ("))
        // HELD: the version in stays, whole and installed; no failure, no Try again; the download's room back; its row says so
        assertEquals("1.0", DependencyAddons.installedVersion(File(addons, "TestA")))
        assertTrue(ThirdPartyAddons.coreInstalled(a)); assertFalse(ThirdPartyAddons.updateDue(a, "core"))
        assertFalse(ThirdPartyAddons.anyFailed(a))
        assertEquals("Update held: not compatible yet", ThirdPartyAddons.updateWord(a))
        assertFalse(File(tmp, "private/dl/Test-1.1.zip").exists())
        assertFalse("no staging left behind", staging.exists())
        val again = ThirdPartyAddons.applyAtStart(game)
        assertFalse("never tried again: $again", again.contains("1.1"))
        return a to ThirdPartyAddons.heldNow(a, "core")!!.second
    }

    /** a newer release built for another game only (its .toc's Interface Classic Era's): held, never a retail / Classic file by mistake */
    @Test fun aReleaseForAnotherGameIsHeld() {
        val (a, why) = heldBy(zipOf("TestA/TestA.toc" to "## Interface: 11509\n## Version: 1.1\n", "TestA/a.lua" to "x"))
        assertTrue(why, why.contains("another game version"))
        // a newer release that is right goes in: the hold was only for 1.1
        val z = zipOf("TestA/TestA.toc" to "## Interface: 16001\n## Version: 1.2\n", "TestA/a.lua" to "y")
        publish(rel("t/v1.2", "Test-1.2.zip", z) to z)
        assertTrue(ThirdPartyAddons.checkUpdates(force = true))
        ThirdPartyAddons.fetchNow(a, "core")
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test 1.2 installed"))
        assertEquals("1.2", DependencyAddons.installedVersion(File(addons, "TestA")))
    }

    /** the zip holds exactly the add-on's own folders: one bringing another add-on's (ours here) never goes in */
    @Test fun aReleaseBringingAnotherFolderIsHeld() {
        val (_, why) = heldBy(zipOf("TestA/TestA.toc" to "## Version: 1.1\n", "WowCompanion/WowCompanion.toc" to "## Version: 9\n"))
        assertTrue(why, why.contains("WowCompanion"))
        assertFalse(File(addons, "WowCompanion").exists())
    }

    /** DEEP INTEGRATION: a newer release that no longer has a name DS Forever's own add-ons call in it is held ("not compatible yet") */
    @Test fun aReleaseWithoutANeededNameIsHeld() {
        val need = listOf(ThirdPartyAddons.Need("Engine.Go", Regex("""function\s+Engine\.Go\b""")))
        val pin = zipOf("TestA/TestA.toc" to "## Version: 1.0\n", "TestA/Core/e.lua" to "function Engine.Go() end", "TestB/TestB.toc" to "## Version: 1.0\n")
        val (a, why) = heldBy(zipOf("TestA/TestA.toc" to "## Version: 1.1\n", "TestA/Core/e.lua" to "function Engine.Went() end"), need, pin)
        assertEquals("Engine.Go is gone", why)
        assertEquals("1.0", ThirdPartyAddons.versionNow(a))
        // the checks themselves, on a copy as it is unpacked
        val d = File(tmp, "chk"); File(d, "TestA/Core").mkdirs()
        File(d, "TestA/TestA.toc").writeText("## Version: 1\n"); File(d, "TestA/Core/e.lua").writeText("local x\nfunction Engine.Go(a) end")
        assertEquals(null, ThirdPartyAddons.verify(a, "core", a.core, d))
        File(d, "TestA/Core/e.lua").writeText("x = 1")
        assertEquals(listOf("Engine.Go"), ThirdPartyAddons.missingNeeds(a, d))
        assertEquals("a module's package is not looked through for the core's names", null, ThirdPartyAddons.verify(a, "mod", a.core, d))
        File(d, "TestA").renameTo(File(d, "TestZ"))
        assertEquals("it has no TestA", ThirdPartyAddons.verify(a, "mod", a.core, d))
    }

    /** an update that does not come out whole in AddOns is ROLLED BACK: every old copy back, the new one out, Try again on the row */
    @Test fun anUpdateThatDoesNotCheckOutIsRolledBack() {
        val a = installed10()
        val z = zip11
        publish(rel("t/v1.1", "Test-1.1.zip", z) to z)
        ThirdPartyAddons.checkUpdates(force = true); ThirdPartyAddons.fetchNow(a, "core")
        Thread.sleep(1100)
        // TestC arrives without its .toc (a storage that dropped it)
        ThirdPartyAddons.renameDir = { s, d -> val r = realRename(s, d); if (r == null && d.name == "TestC") File(d, "TestC.toc").delete(); r }
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test skipped (the new TestC is not whole in AddOns"))
        assertEquals("the old copy back", "1.0", DependencyAddons.installedVersion(File(addons, "TestA")))
        assertEquals("x=1", File(addons, "TestA/a.lua").readText())
        assertTrue(File(addons, "TestB/TestB.toc").isFile)
        assertFalse(File(addons, "TestC").exists())
        assertTrue("1.0 still counts", ThirdPartyAddons.coreInstalled(a))
        assertTrue(ThirdPartyAddons.anyFailed(a))
        assertEquals("Update to 1.1 could not go in", ThirdPartyAddons.updateWord(a))
        // Try again, the storage fine: in
        ThirdPartyAddons.renameDir = realRename
        ThirdPartyAddons.retry(a)
        val again = ThirdPartyAddons.applyAtStart(game)
        assertTrue(again, again.contains("Test 1.1 installed"))
    }

    /** switched off (Uninstall), nothing is looked for; a CurseForge file (no release API) is never looked up */
    @Test fun onlyWantedGithubPackagesAreLookedFor() {
        val a = installed10()
        choices["t.core"] = false
        val before = apiCalls
        assertFalse(ThirdPartyAddons.checkUpdates(force = true))
        assertEquals(before, apiCalls)
        val base = "http://127.0.0.1:${server.localPort}"
        val cdn = a.copy(repo = "", core = a.core.copy(url = "$base/dl/Test-1.0.zip"))
        ThirdPartyAddons.ALL = listOf(cdn); choices["t.core"] = true
        assertFalse(ThirdPartyAddons.checkUpdates(force = true))
        assertEquals(before, apiCalls)
    }

    /** Spoken 3.6 renamed Zones -> Places: the player's choice carries over, and the old pack goes to the backup at the next start */
    @Test fun aRenamedModuleCarriesTheChoiceAndTheOldPackGoes() {
        val base = "http://127.0.0.1:${server.localPort}"
        ThirdPartyAddons.noFetch = true
        val modOld = ThirdPartyAddons.Module("zones", "Zones", "old", ThirdPartyAddons.Pkg("z1", "Test-1.0.zip", zipBytes.size.toLong(),
            sha(zipBytes), listOf("TestA", "TestB"), url = "$base/dl/Test-1.0.zip"))
        val core = ThirdPartyAddons.Pkg("c1", "Test-1.0.zip", zipBytes.size.toLong(), sha(zipBytes), listOf("TestA"), url = "$base/dl/Test-1.0.zip")
        val v1 = ThirdPartyAddons.Addon("t", "Test", "a test", "us", "MIT", "", "1", core, modules = listOf(modOld))
        ThirdPartyAddons.ALL = listOf(v1)
        choices["t.core"] = true; choices["t.zones"] = true
        ThirdPartyAddons.fetchNow(v1, "core"); ThirdPartyAddons.applyAtStart(game)
        ThirdPartyAddons.fetchNow(v1, "zones"); ThirdPartyAddons.applyAtStart(game)
        assertTrue(ThirdPartyAddons.installed(v1, "zones"))
        val v2 = v1.copy(modules = listOf(modOld.copy(id = "places", title = "Places")), renamed = mapOf("zones" to "places"))
        ThirdPartyAddons.ALL = listOf(v2)
        ThirdPartyAddons.start(object : ThirdPartyAddons.Store {
            override fun get(k: String, d: Boolean) = choices[k] ?: d
            override fun put(k: String, v: Boolean) { choices[k] = v }
        }, File(tmp, "private"))
        assertTrue("the choice carried over", ThirdPartyAddons.moduleOn(v2, v2.modules.first()))
        assertEquals(false, choices["t.zones"])
        Thread.sleep(1100)
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test Zones (retired) moved to the backup"))
        assertTrue(backupDir.listFiles()!!.any { it.name.startsWith("TestB-") })
    }

    /** an older version installed by ANOTHER install (no record here) leaves folders the new one has not; the package's
     *  [ThirdPartyAddons.Pkg.former] names them, and they go to the backup when it moves in; nothing else is touched */
    @Test fun formerFoldersGoEvenWithoutOurRecord() {
        val a = addon(zipBytes).let { it.copy(core = it.core.copy(former = listOf("OldPlayer", "NeverThere"))) }
        ThirdPartyAddons.ALL = listOf(a)
        File(addons, "OldPlayer").mkdirs(); File(addons, "OldPlayer/OldPlayer.toc").writeText("## Version: 0.9\n")
        File(addons, "Unrelated").mkdirs(); File(addons, "Unrelated/Unrelated.toc").writeText("## Version: 1\n")
        choices["t.core"] = true; ThirdPartyAddons.fetchNow(a, "core"); ThirdPartyAddons.applyAtStart(game)
        assertTrue(ThirdPartyAddons.coreInstalled(a))
        assertFalse("a former folder is retired", File(addons, "OldPlayer").exists())
        assertTrue(backupDir.listFiles()!!.any { it.name.startsWith("OldPlayer-") })
        assertTrue("anything not named stays", File(addons, "Unrelated/Unrelated.toc").isFile)
    }

    /**
     * THE REAL PINS against their checks (run with ADDON_PINS="polestar=<unpacked Polestar-0.4.3.1.zip>;spoken=...;manners=...;
     * whatstraining=..." and, for the old pin, polestar_old=<unpacked 0.2.5>): every pin passes its own checks, so a newer release is
     * held only for a real change. Skipped without the variable
     */
    @Test fun theRealPinsPassTheirChecks() {
        val env = System.getenv("ADDON_PINS") ?: return
        val dirs = env.split(';').mapNotNull { e -> e.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to File(it[1]) } }
        assertTrue(env, dirs.isNotEmpty())
        for ((id, d) in dirs) {
            val a = ThirdPartyAddons.ALL.first { it.id == id.removeSuffix("_old") }
            assertTrue(d.path, d.isDirectory)
            val p = if (id.endsWith("_old")) a.core.copy(folders = a.core.folders.take(1)) else a.core
            assertEquals(id, emptyList<String>(), ThirdPartyAddons.missingNeeds(a, d))
            assertEquals(id, null, ThirdPartyAddons.verify(a, "core", p, d))
        }
    }

    // ---------------------------------------------------------------- issues #135 #83 #117 #139 (2026-11-11)
    private val staging get() = File(game, "Interface/AddOns-staging-dsforever")
    private val backupDir get() = File(game, "Interface/AddOns-backup-dsforever")

    private fun downloaded(): ThirdPartyAddons.Addon {
        val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
        choices["t.core"] = true; ThirdPartyAddons.fetchNow(a, "core")
        assertEquals(ThirdPartyAddons.Kind.DOWNLOADED, ThirdPartyAddons.status(a, "core").kind)
        return a
    }

    /** #135 / #83: Android's FUSE refused the SpokenQuestsAudioAlliance folder's rename, both in and to the backup: file by file then */
    @Test fun aRefusedFolderRenameMovesFileByFile() {
        val a = downloaded()
        File(addons, "TestA/sub").mkdirs(); File(addons, "TestA/TestA.toc").writeText("## Version: 0.9\n"); File(addons, "TestA/sub/old.lua").writeText("old")
        var refused = 0
        ThirdPartyAddons.renameDir = { _, _ -> refused++; "Operation not permitted" }
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test 1.0 installed"))
        assertTrue(ThirdPartyAddons.coreInstalled(a))
        assertTrue("the folder rename was tried first", refused >= 3)                 // the backup, TestA, TestB
        assertEquals("1.0", DependencyAddons.installedVersion(File(addons, "TestA")))
        assertEquals("x=1", File(addons, "TestA/a.lua").readText())
        assertFalse("the new copy is whole: nothing of the old one mixed in", File(addons, "TestA/sub").exists())
        val old = backupDir.listFiles()!!.single { it.name.startsWith("TestA-0.9-") }
        assertEquals("old", File(old, "sub/old.lua").readText())                       // the old copy kept whole
        assertFalse("no staging left behind", staging.exists())
    }

    /** #135: a move that failed is recorded for that package's content and NOT tried again on every Play; Try again (Settings) or a
     *  new pin tries it again. The staging copy never stays behind (#139) */
    @Test fun aFailedMoveWaitsForTryAgain() {
        val a = downloaded()
        File(addons, "TestA").mkdirs(); File(addons, "TestA/TestA.toc").writeText("## Version: 0.9\n")
        backupDir.parentFile.mkdirs(); backupDir.writeText("in the way")                 // the backup cannot be made at all
        var tries = 0
        ThirdPartyAddons.renameDir = { _, _ -> tries++; "refused" }
        val first = ThirdPartyAddons.applyAtStart(game)
        assertTrue(first, first.contains("Test skipped (the old TestA could not be moved to the backup"))
        assertFalse("no staging left behind", staging.exists())
        assertEquals("1.0 is not in", "0.9", DependencyAddons.installedVersion(File(addons, "TestA")))
        val st = ThirdPartyAddons.status(a, "core")
        assertEquals(ThirdPartyAddons.Kind.FAILED, st.kind)
        assertTrue(st.line, st.line.startsWith("Could not go in (") && st.line.endsWith("Try again"))
        assertTrue(ThirdPartyAddons.anyFailed(a))
        val t1 = tries
        val second = ThirdPartyAddons.applyAtStart(game)                                  // the next Play
        assertTrue(second, second.contains("Test not installed (") && second.contains("Try again in Settings > Add-ons"))
        assertEquals("not unpacked or moved again", t1, tries)
        assertTrue("the download is kept for the Try again", File(tmp, "private/dl/Test-1.0.zip").isFile)
        // Settings > Add-ons' Try again, the obstacle gone: in at the next start
        backupDir.delete(); ThirdPartyAddons.renameDir = realRename
        ThirdPartyAddons.retry(a)
        assertFalse(ThirdPartyAddons.anyFailed(a))
        assertEquals(ThirdPartyAddons.Kind.DOWNLOADED, ThirdPartyAddons.status(a, "core").kind)
        val third = ThirdPartyAddons.applyAtStart(game)
        assertTrue(third, third.contains("Test 1.0 installed"))
    }

    @Test fun aNewPinOrSwitchingOnTriesAFailedMoveAgain() {
        val a = downloaded()
        File(addons, "TestA").mkdirs(); File(addons, "TestA/TestA.toc").writeText("## Version: 0.9\n")
        backupDir.parentFile.mkdirs(); backupDir.writeText("in the way")
        ThirdPartyAddons.renameDir = { _, _ -> "refused" }
        ThirdPartyAddons.applyAtStart(game)
        assertTrue(ThirdPartyAddons.anyFailed(a))
        val b = a.copy(core = a.core.copy(sha256 = "1".repeat(64)))                       // other content under the same name
        ThirdPartyAddons.ALL = listOf(b)
        assertFalse(ThirdPartyAddons.anyFailed(b))
        // switching it on again (Install / a module) clears it too
        ThirdPartyAddons.ALL = listOf(a)
        assertTrue(ThirdPartyAddons.anyFailed(a))
        ThirdPartyAddons.setCore(a, true)
        assertFalse(ThirdPartyAddons.anyFailed(a))
    }

    /** #135: the game started right after the unpack: the complete staged copy is kept and used at the next start, never unpacked twice */
    @Test fun aCompleteStagedCopyIsNotUnpackedAgain() {
        val a = downloaded()
        var calls = 0
        DependencyAddons.gameRunning = { ++calls >= 3 }               // 1 the settle, 2 before the move, 3 after the unpack: the game started
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test skipped (the game started"))
        assertFalse(ThirdPartyAddons.anyFailed(a))
        assertTrue("the staged copy kept", File(staging, "t-core/TestA/a.lua").isFile)
        File(staging, "t-core/TestA/a.lua").writeText("staged")       // marks the staged copy: an unpack would write x=1 again
        DependencyAddons.gameRunning = { false }
        val next = ThirdPartyAddons.applyAtStart(game)
        assertTrue(next, next.contains("Test 1.0 installed"))
        assertEquals("staged", File(addons, "TestA/a.lua").readText())
        assertFalse(staging.exists())
    }

    /** #139 ("addons not moving from staging"): our own staging leftovers (no complete mark, or not wanted) go at the start */
    @Test fun leftoverStagingIsCleared() {
        val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
        File(staging, "t-core/TestA").mkdirs(); File(staging, "t-core/TestA/a.lua").writeText("half")
        File(staging, "QuestieDB").mkdirs()                                               // not ours here: left alone
        ThirdPartyAddons.applyAtStart(game)
        assertFalse(File(staging, "t-core").exists())
        assertTrue(File(staging, "QuestieDB").exists())
    }

    /** #139: the start step ran 145 ms after "game: ended" while the game screen still said up: it waits for that to settle */
    @Test fun theGameEndingSettlesFirst() {
        downloaded()
        ThirdPartyAddons.settleMs = 3_000
        val until = System.currentTimeMillis() + 400
        DependencyAddons.gameRunning = { System.currentTimeMillis() < until }
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test 1.0 installed"))
    }

    @Test fun theGameIsDownOnceItEndedAfterItsScreenCameUp() {
        assertFalse(DependencyAddons.gameUpNow(up = false, startSec = 100, endedAtMs = 0))
        assertTrue("up, never ended", DependencyAddons.gameUpNow(up = true, startSec = 100, endedAtMs = 0))
        assertFalse("ended after it came up: down, its screen not gone yet", DependencyAddons.gameUpNow(true, 100, 100_500))
        assertTrue("an older end, a new start (a stream after a local run)", DependencyAddons.gameUpNow(true, 200, 100_500))
    }

    /** the start step's status text, one line per step (#117 #135: no more "Preparing your game art..." over all of it) */
    @Test fun eachStepSaysWhatItDoes() {
        downloaded()
        val steps = ArrayList<String>()
        ThirdPartyAddons.applyAtStart(game, onStep = { steps.add(it) })
        // #556: the unpack's percent by the zip's entries (the old pass jumped 0 -> 100 on a small zip): one step, its percents
        assertEquals("Installing add-ons: Test...", steps.first())
        assertEquals("Installing add-ons: Test...", steps.last())
        assertTrue(steps.toString(), steps.all { it.startsWith("Installing add-ons: Test") })
        choices["t.core"] = false
        steps.clear(); ThirdPartyAddons.applyAtStart(game, onStep = { steps.add(it) })
        assertEquals(listOf("Removing add-ons: Test..."), steps)
    }

    // ---------------------------------------------------------------- the review of the #135 fix (2026-11-11)
    private fun oldTestA() {
        File(addons, "TestA/sub").mkdirs(); File(addons, "TestA/TestA.toc").writeText("## Version: 0.9\n")
        File(addons, "TestA/old1.lua").writeText("one"); File(addons, "TestA/sub/old2.lua").writeText("two")
    }
    private fun assertOldTestAWhole() {
        assertEquals("0.9", DependencyAddons.installedVersion(File(addons, "TestA")))
        assertEquals("one", File(addons, "TestA/old1.lua").readText()); assertEquals("two", File(addons, "TestA/sub/old2.lua").readText())
        assertFalse("nothing of the new copy", File(addons, "TestA/a.lua").exists())
        assertFalse("no other folder of the package left in", File(addons, "TestB").exists())
        assertFalse("no half copy in the backup", backupDir.listFiles()?.any { it.name.startsWith("TestA-") && it.walk().any { f -> f.isFile } } ?: false)
    }
    private val sep = File.separator

    /** the new folder's file-by-file move fails on its 2nd file: AddOns gets the WHOLE old copy back, nothing half new */
    @Test fun aMoveInFailingPartWayPutsTheOldCopyBack() {
        val a = downloaded(); oldTestA()
        ThirdPartyAddons.renameDir = { _, _ -> "refused" }
        var n = 0
        ThirdPartyAddons.fileRename = { s, d ->
            if (s.path.contains("t-core${sep}TestA${sep}") && ++n == 2) throw java.io.IOException("refused") else s.renameTo(d)
        }
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test skipped (the new TestA could not be moved in"))
        assertOldTestAWhole()
        assertFalse(ThirdPartyAddons.coreInstalled(a)); assertTrue(ThirdPartyAddons.anyFailed(a))
        assertFalse("no staging left behind", staging.exists())
    }

    /** the old folder's move to the backup fails on its 2nd file: the old copy stays whole in AddOns, the new one not in */
    @Test fun aBackupFailingPartWayLeavesTheOldCopyWhole() {
        val a = downloaded(); oldTestA()
        ThirdPartyAddons.renameDir = { _, _ -> "refused" }
        var n = 0
        ThirdPartyAddons.fileRename = { s, d ->
            if (s.path.contains("AddOns${sep}TestA${sep}") && ++n == 2) throw java.io.IOException("refused") else s.renameTo(d)
        }
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test skipped (the old TestA could not be moved to the backup"))
        assertOldTestAWhole()
        assertFalse(ThirdPartyAddons.coreInstalled(a))
    }

    /** the mark goes before the first folder leaves staging; a marked copy missing a folder (a move cut short) is unpacked again */
    @Test fun aStagedCopyCutShortIsUnpackedAgain() {
        val a = downloaded()
        var calls = 0
        DependencyAddons.gameRunning = { ++calls >= 3 }               // the game started after the unpack: the copy is kept, marked
        ThirdPartyAddons.applyAtStart(game)
        assertTrue(File(staging, "t-core/.dsf-staged").isFile)
        File(staging, "t-core/TestB").deleteRecursively()               // as if TestB had already gone in when the process died
        File(staging, "t-core/TestA/a.lua").writeText("staged")
        DependencyAddons.gameRunning = { false }
        var markDuringMove: Boolean? = null
        ThirdPartyAddons.renameDir = { s, d -> if (markDuringMove == null) markDuringMove = File(staging, "t-core/.dsf-staged").exists(); realRename(s, d) }
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test 1.0 installed"))
        assertEquals("unpacked again", "x=1", File(addons, "TestA/a.lua").readText())
        assertTrue("the whole package in", File(addons, "TestB/TestB.toc").isFile)
        assertEquals("no mark while folders leave staging", false, markDuringMove)
        assertTrue(ThirdPartyAddons.coreInstalled(a))
    }

    /** the launcher's own start step holds the run (no status line): a Play waiting for it shows that run's step */
    @Test fun aWaitingPlayShowsTheRunningStep() {
        downloaded()
        val entered = java.util.concurrent.CountDownLatch(1); val release = java.util.concurrent.CountDownLatch(1)
        ThirdPartyAddons.renameDir = { s, d -> entered.countDown(); release.await(5, java.util.concurrent.TimeUnit.SECONDS); realRename(s, d) }
        val first = Thread { ThirdPartyAddons.applyAtStart(game) }.apply { start() }
        assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
        val steps = java.util.Collections.synchronizedList(ArrayList<String>())
        val second = Thread { ThirdPartyAddons.applyAtStart(game, onStep = { steps.add(it) }) }.apply { start() }
        val until = System.currentTimeMillis() + 3_000
        while (steps.isEmpty() && System.currentTimeMillis() < until) Thread.sleep(20)
        release.countDown(); first.join(5_000); second.join(5_000)
        assertEquals(listOf("Installing add-ons: Test..."), steps.toList())
        assertEquals(null, ThirdPartyAddons.currentStep)
    }

    // ------------------------------------------------------------------ a BASE add-on (Polestar since 2026-11-12, PolestarGuide)
    /** the user, 2026-11-12: "including this addon to the base install like questie and give a prompt asking players": a base add-on
     *  follows its choice (null = not asked yet), its zip carrying the project's own LICENSE / THIRD_PARTY.md at its top level */
    private var choice: Boolean? = null
    private fun baseAddon(): ThirdPartyAddons.Addon {
        zipBytes = zipOf("TestA/TestA.toc" to "## Version: 1.0\n", "TestA/a.lua" to "x=1", "TestA/LICENSE" to "TestA's own",
            "TestB/TestB.toc" to "## Version: 1.0\n", "LICENSE" to "GPL-3.0 text", "THIRD_PARTY.md" to "credits", "README.md" to "no")
        val a = addon(zipBytes).copy(base = true)
        ThirdPartyAddons.ALL = listOf(a)
        ThirdPartyAddons.noFetch = true                                     // no background worker: fetchNow is the worker's download
        ThirdPartyAddons.baseChoice = { choice }
        ThirdPartyAddons.setBaseChoice = { _, on -> choice = on; ThirdPartyAddons.choiceChanged(a) }
        return a
    }

    @Test fun notAskedYetIsFetchedAheadNeverMovedIn() {
        val a = baseAddon(); choice = null
        assertFalse(ThirdPartyAddons.coreWanted(a))
        assertTrue(ThirdPartyAddons.prefetch(a, "core"))
        // review of 2026-11-12: never downloaded inside the start step (it held Play): the background worker fetches it ahead
        val first = ThirdPartyAddons.applyAtStart(game)
        assertTrue(first, first.contains("Test downloading"))
        ThirdPartyAddons.fetchNow(a, "core")                                // the worker's own download
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test ready (not in use)"))
        assertTrue("fetched ahead", served > 0)
        assertFalse("never moved in before the answer", File(addons, "TestA").exists())
        // a Yes: in at the next start, with no second download
        val before = served
        ThirdPartyAddons.setCore(a, true)                                   // the Add-ons word on a base add-on = its choice
        assertEquals(true, choice)
        assertTrue(ThirdPartyAddons.applyAtStart(game, fetchSmall = false).contains("Test 1.0 installed"))
        assertEquals(before, served)
        assertTrue(ThirdPartyAddons.coreInstalled(a))
    }

    @Test fun theLicenceFilesGoInWithTheFolders() {
        val a = baseAddon(); choice = true
        ThirdPartyAddons.applyAtStart(game)
        assertEquals("GPL-3.0 text", File(addons, "TestB/LICENSE").readText())
        assertEquals("credits", File(addons, "TestB/THIRD_PARTY.md").readText())
        assertEquals("credits", File(addons, "TestA/THIRD_PARTY.md").readText())
        assertEquals("a folder's own licence stays", "TestA's own", File(addons, "TestA/LICENSE").readText())
        assertFalse("nothing else at the top level", File(addons, "TestA/README.md").exists() || File(addons, "README.md").exists())
        assertTrue(ThirdPartyAddons.coreInstalled(a))
        for (n in listOf("LICENSE", "LICENSE.txt", "license.md", "COPYING", "THIRD_PARTY.md", "THIRD-PARTY-NOTICES", "NOTICE", "CREDITS.md"))
            assertTrue(n, ThirdPartyAddons.isNotice(n))
        for (n in listOf("README.md", "Polestar.toc", "LICENSEE", "x.lua")) assertFalse(n, ThirdPartyAddons.isNotice(n))
    }

    @Test fun aNoMovesItOutAndFreesTheDownload() {
        val a = baseAddon(); choice = true
        ThirdPartyAddons.applyAtStart(game)
        assertTrue(File(addons, "TestA").exists())
        ThirdPartyAddons.setCore(a, false)
        assertEquals(false, choice)
        assertEquals(ThirdPartyAddons.Kind.REMOVING, ThirdPartyAddons.status(a, "core").kind)
        ThirdPartyAddons.applyAtStart(game)
        assertFalse(File(addons, "TestA").exists()); assertFalse(File(addons, "TestB").exists())
        val backup = File(game, "Interface/AddOns-backup-dsforever")
        assertTrue("kept in the backup, never deleted", backup.listFiles()!!.any { it.name.startsWith("TestA-1.0-") })
        // fetched ahead, then a No: its room back
        File(tmp, "private").deleteRecursively(); choice = null
        ThirdPartyAddons.start(object : ThirdPartyAddons.Store {
            override fun get(k: String, d: Boolean) = choices[k] ?: d
            override fun put(k: String, v: Boolean) { choices[k] = v }
        }, File(tmp, "private"))
        ThirdPartyAddons.fetchNow(a, "core")                                // fetched ahead by the worker
        assertTrue(File(tmp, "private/dl/Test-1.0.zip").isFile)
        choice = false
        ThirdPartyAddons.applyAtStart(game)
        assertFalse("the No frees the download", File(tmp, "private/dl/Test-1.0.zip").exists())
        assertFalse(File(addons, "TestA").exists())
    }

    @Test fun notAskedYetKeepsAnInstalledCopy() {
        val a = baseAddon(); choice = true
        ThirdPartyAddons.applyAtStart(game)
        choice = null                                                       // e.g. a Vanilla player who had installed it from Add-ons
        assertTrue(ThirdPartyAddons.coreWanted(a))
        ThirdPartyAddons.applyAtStart(game)
        assertTrue("never moved out before the answer", File(addons, "TestA").exists())
    }

    /** review of 2026-11-12: the worker and the start step wrote the same .part at once; one writer per package, never twice */
    @Test fun aDownloadedPackageIsNeverFetchedAgain() {
        val a = baseAddon(); choice = true
        ThirdPartyAddons.fetchNow(a, "core")
        val once = served
        assertTrue(once > 0)
        ThirdPartyAddons.fetchNow(a, "core")
        assertTrue(ThirdPartyAddons.applyAtStart(game).contains("Test 1.0 installed"))
        assertEquals("no second download", once, served)
        assertFalse(ThirdPartyAddons.fetchingNow(a, "core"))
    }

    /** review of 2026-11-12: a QuestTrail player moved to Polestar: QuestTrail out to the backup at the next start, never deleted */
    @Test fun aMovedQuestTrailPlayerLosesQuestTrailOnce() {
        val a = addon(zipBytes).copy(id = "questtrail")
        ThirdPartyAddons.ALL = listOf(a)
        ThirdPartyAddons.noFetch = true
        ThirdPartyAddons.setCore(a, true)
        ThirdPartyAddons.fetchNow(a, "core")
        ThirdPartyAddons.applyAtStart(game)
        assertTrue(File(addons, "TestA").exists())
        var mark = true
        ThirdPartyAddons.takeQuestTrailRetire = { val m = mark; mark = false; m }
        try {
            ThirdPartyAddons.start(object : ThirdPartyAddons.Store {
                override fun get(k: String, d: Boolean) = choices[k] ?: d
                override fun put(k: String, v: Boolean) { choices[k] = v }
            }, File(tmp, "private"))
        } finally { ThirdPartyAddons.takeQuestTrailRetire = { Settings.takeQuestTrailRetire() } }
        assertFalse(ThirdPartyAddons.coreWanted(a))
        ThirdPartyAddons.applyAtStart(game)
        assertFalse(File(addons, "TestA").exists())
        assertTrue(File(game, "Interface/AddOns-backup-dsforever").listFiles()!!.any { it.name.startsWith("TestA-1.0-") })
    }

    /** the user, 2026-11-18 ("part of the DS forever startup should be maintaining/updating enabled addons"): a wanted package whose
     *  folder was deleted from AddOns is installed again at the next start; one not wanted is left alone */
    @Test fun aDeletedFolderIsInstalledAgainAtTheNextStart() {
        val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
        choices["t.core"] = true
        ThirdPartyAddons.applyAtStart(game)
        assertTrue(ThirdPartyAddons.coreInstalled(a))
        assertEquals(listOf("TestA", "TestB"), ThirdPartyAddons.folders(a, "core").sorted())
        File(addons, "TestB").deleteRecursively()
        File(addons, "Theirs").mkdirs(); File(addons, "Theirs/Theirs.toc").writeText("## Version: 1\n")
        val again = ThirdPartyAddons.applyAtStart(game)
        assertTrue(again, again.contains("Test 1.0 installed"))
        assertTrue("back in", File(addons, "TestB/TestB.toc").isFile)
        assertTrue("the player's own untouched", File(addons, "Theirs/Theirs.toc").isFile)
        // whole: nothing downloaded again
        val before = served
        ThirdPartyAddons.applyAtStart(game)
        assertEquals(before, served)
        // switched off and deleted: never put back (it moves out to the backup instead)
        choices["t.core"] = false
        File(addons, "TestA").deleteRecursively()
        ThirdPartyAddons.applyAtStart(game)
        assertFalse(File(addons, "TestA").exists())
        assertEquals(before, served)
    }
}

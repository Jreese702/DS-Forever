package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        // the test is the worker (fetchNow): the background one took the same package first now and then, and fetchNow then returns at once
        ThirdPartyAddons.noFetch = true
        ThirdPartyAddons.start(object : ThirdPartyAddons.Store {
            override fun get(k: String, d: Boolean) = choices[k] ?: d
            override fun put(k: String, v: Boolean) { choices[k] = v }
        }, File(tmp, "private"))
    }

    @After fun down() {
        server.close(); tmp.deleteRecursively(); DependencyAddons.api = "https://api.github.com"
        ThirdPartyAddons.ALL = ThirdPartyAddons.PINNED
        ThirdPartyAddons.renameDir = realRename; ThirdPartyAddons.fileRename = realFileRename; ThirdPartyAddons.settleMs = 5_000L
        ThirdPartyAddons.baseChoice = realBaseChoice; ThirdPartyAddons.setBaseChoice = realSetBaseChoice
        ThirdPartyAddons.noFetch = false
        ThirdPartyAddons.freeSpace = { it.usableSpace }
        ThirdPartyAddons.awake = null; ThirdPartyAddons.bigMb = ThirdPartyAddons.BIG_MB
    }
    private val realBaseChoice = ThirdPartyAddons.baseChoice
    private val realSetBaseChoice = ThirdPartyAddons.setBaseChoice

    private val realRename = ThirdPartyAddons.renameDir
    private val realFileRename = ThirdPartyAddons.fileRename

    private val game get() = File(tmp, "_classic_beta_")
    private val addons get() = File(game, "Interface/AddOns")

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

    /** the pins (2026-11-27, PR 628 by divinesitcom: the GitHub releases, each size and sha256 GitHub's own digest, rechecked 11-29) */
    @Test fun spokenAndPolestarArePinned() {
        for (a in ThirdPartyAddons.ALL) for ((_, p) in a.pkgs()) {
            assertTrue(p.asset, p.sha256.matches(Regex("[0-9a-f]{64}")) && p.bytes > 0 && p.folders.isNotEmpty())
            assertTrue(p.asset, p.former.none { it in p.folders })
            assertTrue(p.asset, a.space == null || p.folders.all { a.space.matches(it) })
        }
        assertEquals(1480, ThirdPartyAddons.SPOKEN.modules.first { it.id == "quests" }.pkg.mb)
        assertEquals("spoken/v3.13.2", ThirdPartyAddons.SPOKEN.core.tag)
        assertEquals(listOf("quests", "places", "readables", "bosses"), ThirdPartyAddons.SPOKEN.modules.map { it.id })
        assertTrue(ThirdPartyAddons.SPOKEN.core.former.containsAll(listOf("SpokenPlayer", "Spoken_Books", "Spoken_Zones")))
        assertEquals("v0.5.1", ThirdPartyAddons.POLESTAR.core.tag)
        // QuestTrail stays exactly as it was: CurseForge's CDN, its pin
        assertEquals("3.2.1", ThirdPartyAddons.QUESTTRAIL.core.tag)
        assertEquals(7_656_314L, ThirdPartyAddons.QUESTTRAIL.core.bytes)
        // Manners: its own GitHub releases now (fpsacha/Manners), its six folders
        assertEquals("fpsacha/Manners", ThirdPartyAddons.MANNERS.repo)
        assertEquals(null, ThirdPartyAddons.MANNERS.core.url)
        assertEquals("Manners", ThirdPartyAddons.MANNERS.core.folders.first())
        assertEquals(6, ThirdPartyAddons.MANNERS.core.folders.size)
        assertEquals(19_601_747L, ThirdPartyAddons.MANNERS.core.bytes)
        // the add-ons DS Forever calls into carry what it calls
        assertTrue(ThirdPartyAddons.POLESTAR.needs.size > 40)
        assertTrue(ThirdPartyAddons.SPOKEN.needs.any { it.what == "Spoken.StopAll" })
        assertTrue(ThirdPartyAddons.MANNERS.needs.any { it.what == "MannersPrompt" })
        assertTrue("What's Training is not offered (the user, 2026-11-29: not now)", ThirdPartyAddons.ALL.none { it.id == "whatstraining" })
    }

    /** ANDROID'S REGEX IS STRICTER THAN THE PC'S (PR 628 by divinesitcom, 2026-11-27: a lone "}" in the Polestar check's pattern passed
     *  every JVM test and threw PatternSyntaxException in ThirdPartyAddons' class init on the Thor). ICU wants every "}" escaped unless
     *  it closes a {n} / {n,m} count: each add-on's name checks and namespace keep to that */
    @Test fun everyPatternKeepsToAndroidsStricterBraces() {
        val pats = ThirdPartyAddons.ALL.flatMap { a -> a.needs.map { it.rx.pattern } + listOfNotNull(a.space?.pattern) }
        assertTrue(pats.isNotEmpty())
        for (p in pats) {
            val closes = Regex("""(?<!\\)\}""").findAll(p).count()
            val counts = Regex("""(?<!\\)\{\d+(,\d*)?\}""").findAll(p).count()
            assertEquals("a bare } in: $p", counts, closes)
        }
    }

    /** THE UNPACK LIMIT (PR 628, the Thor 2026-11-28): Manners' .tga textures unpack 5.5x, past the old x1.5 + 50 MB, so its pin could
     *  not go in; an audio pack still fits; a zip that grows tenfold is still refused; nothing past MAX_PKG */
    @Test fun theUnpackLimitFitsTexturesNotBombs() {
        fun pkg(bytes: Long) = ThirdPartyAddons.Pkg("t/v1.0", "Test-1.0.zip", bytes, "a".repeat(64), listOf("TestA"))
        assertTrue("Manners 1.12.6: 16.3 MB unpacks to 89.4 MB", ThirdPartyAddons.unpackMax(pkg(16_270_902)) >= 89_400_000)
        assertTrue("Spoken Quests' 1.48 GB audio", ThirdPartyAddons.unpackMax(pkg(1_480_000_000)) >= 1_480_000_000)
        assertTrue("tenfold is a bomb", ThirdPartyAddons.unpackMax(pkg(17_465_672)) < 17_465_672L * 10)
        assertEquals(ThirdPartyAddons.MAX_PKG, ThirdPartyAddons.unpackMax(pkg(3_000_000_000)))
    }

    // ---------------------------------------------------------------- the checks before a package goes in (PR 628 by divinesitcom)
    /** an add-on with its own folders (Test*), its main folder TestA, and [needs] looked for in TestA */
    private fun checked(pin: ByteArray, needs: List<ThirdPartyAddons.Need> = emptyList()) = addon(pin).copy(
        space = Regex("""Test\w*"""), needs = needs, scan = listOf("TestA"))
    /** [z] as the pin: Install, then the start step refuses it (a failure with Try again; nothing of it in AddOns); its reason */
    private fun refused(z: ByteArray, needs: List<ThirdPartyAddons.Need> = emptyList()): Pair<ThirdPartyAddons.Addon, String> {
        zipBytes = z
        val a = checked(z, needs); ThirdPartyAddons.ALL = listOf(a)
        ThirdPartyAddons.noFetch = true
        choices["t.core"] = true; ThirdPartyAddons.fetchNow(a, "core")
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test skipped ("))
        assertFalse(ThirdPartyAddons.coreInstalled(a))
        assertTrue("Try again on the row", ThirdPartyAddons.anyFailed(a))
        assertFalse("nothing of it moved in", File(addons, "TestA").exists())
        assertFalse("no staging left behind", staging.exists())
        return a to ThirdPartyAddons.failedWhy(a, "core")!!
    }

    /** a package built for another game only (its .toc's Interface Classic Era's): never in */
    @Test fun aPackageForAnotherGameDoesNotGoIn() {
        val (_, why) = refused(zipOf("TestA/TestA.toc" to "## Interface: 11509\n## Version: 1.1\n", "TestA/a.lua" to "x"))
        assertTrue(why, why.contains("another game version"))
        assertTrue(ThirdPartyAddons.forForever(listOf(11509, 16001)))
        assertFalse(ThirdPartyAddons.forForever(listOf(11509, 20506)))
    }

    /** the zip holds only the add-on's own folders: one bringing another add-on's (ours here) never goes in */
    @Test fun aPackageBringingAnotherFolderDoesNotGoIn() {
        val (_, why) = refused(zipOf("TestA/TestA.toc" to "## Version: 1.1\n", "WowCompanion/WowCompanion.toc" to "## Version: 9\n"))
        assertTrue(why, why.contains("WowCompanion"))
        assertFalse(File(addons, "WowCompanion").exists())
    }

    /** DEEP INTEGRATION: a package without a name DS Forever's own add-ons call in it never goes in */
    @Test fun aPackageWithoutANeededNameDoesNotGoIn() {
        val need = listOf(ThirdPartyAddons.Need("Engine.Go", Regex("""function\s+Engine\.Go\b""")))
        val (a, why) = refused(zipOf("TestA/TestA.toc" to "## Version: 1.1\n", "TestA/Core/e.lua" to "function Engine.Went() end"), need)
        assertTrue(why, why.contains("Engine.Go is gone"))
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

    /** a folder an older version brought that now ships on its own ([ThirdPartyAddons.Pkg.kept], Polestar 0.5's Arcade) stays
     *  where it is, even when our record of the older version names it (the owner, 2026-12-15: "Leave it in place") */
    @Test fun keptFoldersStayEvenWhenOurRecordNamesThem() {
        val a = addon(zipBytes).let { it.copy(core = it.core.copy(former = listOf("OldPlayer"), kept = listOf("OwnNow"))) }
        ThirdPartyAddons.ALL = listOf(a)
        File(addons, "OldPlayer").mkdirs(); File(addons, "OldPlayer/OldPlayer.toc").writeText("## Version: 0.9\n")
        File(addons, "OwnNow").mkdirs(); File(addons, "OwnNow/OwnNow.toc").writeText("## Version: 1\n")
        choices["t.core"] = true; ThirdPartyAddons.fetchNow(a, "core"); ThirdPartyAddons.applyAtStart(game)
        assertTrue(ThirdPartyAddons.coreInstalled(a))
        assertFalse("a former folder is retired", File(addons, "OldPlayer").exists())
        assertTrue("a kept folder stays", File(addons, "OwnNow/OwnNow.toc").isFile)
        assertTrue(backupDir.listFiles()!!.none { it.name.startsWith("OwnNow-") })
    }

    /**
     * THE REAL PINS against their checks (PR 628; run with ADDON_PINS="polestar=<unpacked Polestar-0.4.4.2.zip>;spoken=...;manners=..."):
     * every pin passes its own checks. Skipped without the variable (no zip is downloaded by the tests)
     */
    @Test fun theRealPinsPassTheirChecks() {
        val env = System.getenv("ADDON_PINS") ?: return
        val dirs = env.split(';').mapNotNull { e -> e.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to File(it[1]) } }
        assertTrue(env, dirs.isNotEmpty())
        for ((id, d) in dirs) {
            val a = ThirdPartyAddons.ALL.first { it.id == id }
            assertTrue(d.path, d.isDirectory)
            assertEquals(id, emptyList<String>(), ThirdPartyAddons.missingNeeds(a, d))
            assertEquals(id, null, ThirdPartyAddons.verify(a, "core", a.core, d))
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

    /** room for the download but not for its unpack: "No space", never "Next start" for good; in at a later start with room */
    @Test fun aPackageWithNoRoomToUnpackSaysSoAndGoesInLater() {
        val a = downloaded()
        ThirdPartyAddons.freeSpace = { 1000L }
        val first = ThirdPartyAddons.applyAtStart(game)
        assertTrue(first, first.contains("Test skipped ("))
        val st = ThirdPartyAddons.status(a, "core")
        assertEquals(ThirdPartyAddons.Kind.NO_SPACE, st.kind)
        assertEquals("Needs 200 MB free on this device", st.line)
        assertFalse("no failure: nothing to press", ThirdPartyAddons.anyFailed(a) || ThirdPartyAddons.anyStopped(a))
        assertEquals(SetupFlow.AddonsGet.Kind.SPACE, ThirdPartyAddons.getting()!!.kind)
        assertTrue("the download is kept", File(tmp, "private/dl/Test-1.0.zip").isFile)
        // still none at the next start: the same word
        ThirdPartyAddons.applyAtStart(game)
        assertEquals(ThirdPartyAddons.Kind.NO_SPACE, ThirdPartyAddons.status(a, "core").kind)
        // room made: it waits for the start again, and goes in without another download
        ThirdPartyAddons.freeSpace = { Long.MAX_VALUE }
        assertEquals(ThirdPartyAddons.Kind.DOWNLOADED, ThirdPartyAddons.status(a, "core").kind)
        val got = served
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test 1.0 installed"))
        assertEquals(ThirdPartyAddons.Kind.INSTALLED, ThirdPartyAddons.status(a, "core").kind)
        assertEquals(got, served)
    }

    private fun awaitDownloaded(a: ThirdPartyAddons.Addon) {
        val until = System.currentTimeMillis() + 10_000
        while (ThirdPartyAddons.status(a, "core").kind != ThirdPartyAddons.Kind.DOWNLOADED && System.currentTimeMillis() < until) Thread.sleep(20)
        assertEquals(ThirdPartyAddons.Kind.DOWNLOADED, ThirdPartyAddons.status(a, "core").kind)
    }

    /** a download that stopped is tried again from the card (Try again), not only by a new start of the app */
    @Test fun aStoppedDownloadIsTriedAgainFromTheCard() {
        ThirdPartyAddons.noFetch = false                                    // the background worker itself is what this looks at
        val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
        choices["t.core"] = true
        routes["/repos/o/r/releases/tags/"] = { "{}".toByteArray() }                     // no such file there now
        ThirdPartyAddons.fetchNow(a, "core")
        val st = ThirdPartyAddons.status(a, "core")
        assertEquals(ThirdPartyAddons.Kind.FAILED, st.kind)
        assertTrue(st.line, st.line.startsWith("Download stopped: "))
        assertTrue(ThirdPartyAddons.anyStopped(a)); assertFalse("no failed move", ThirdPartyAddons.anyFailed(a))
        routes.clear()
        ThirdPartyAddons.retry(a)
        awaitDownloaded(a)
        assertFalse(ThirdPartyAddons.anyStopped(a))
    }

    /** what opening Settings > Add-ons does ([ThirdPartyAddons.resume]): a download that waited (here for room) carries on */
    @Test fun aWaitingDownloadCarriesOnWhenResumed() {
        ThirdPartyAddons.noFetch = false                                    // the background worker itself is what this looks at
        val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
        choices["t.core"] = true
        ThirdPartyAddons.freeSpace = { 0L }
        ThirdPartyAddons.fetchNow(a, "core")
        assertEquals(ThirdPartyAddons.Kind.NO_SPACE, ThirdPartyAddons.status(a, "core").kind)
        assertFalse("waiting is not stopped", ThirdPartyAddons.anyStopped(a))
        ThirdPartyAddons.freeSpace = { Long.MAX_VALUE }
        ThirdPartyAddons.resume()
        awaitDownloaded(a)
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
        // an unpack would write its files again (the move now reads every file back against the zip, so the staged copy stays whole)
        val wrote = ArrayList<String>(); ThirdPartyAddons.unpackWrote = { wrote += it }
        DependencyAddons.gameRunning = { false }
        val next = try { ThirdPartyAddons.applyAtStart(game) } finally { ThirdPartyAddons.unpackWrote = null }
        assertTrue(next, next.contains("Test 1.0 installed"))
        assertEquals("not unpacked again", emptyList<String>(), wrote)
        assertEquals("x=1", File(addons, "TestA/a.lua").readText())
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

    // ---------------------------------------------------------------- durable writes (fix/addon-install-harden's rule, 2026-11-29)
    /** the storage as the fake sees it: every synced write (its name), every folder synced, and what a write may do instead */
    private class FakeIo(val cut: (File) -> Boolean = { false }) : LauncherSetup.Io {
        val writes = java.util.Collections.synchronizedList(ArrayList<String>())
        val dirs = java.util.Collections.synchronizedList(ArrayList<String>())
        override fun write(f: File, b: ByteArray): String? {
            writes += f.name
            // a cut write: half the bytes reach the file (a power loss before the sync)
            if (cut(f)) { f.writeBytes(b.copyOf(b.size / 2)); return null }
            return LauncherSetup.RealIo.write(f, b)
        }
        override fun syncDir(d: File): String? { dirs += d.name; return null }
    }
    private val realIo = ThirdPartyAddons.io

    /** THE STATE FILE: written beside itself, synced, read back, renamed over the old one, its folder synced; never written in place */
    @Test fun theStateFileIsWrittenSyncedAndRenamed() {
        val io = FakeIo(); ThirdPartyAddons.io = io
        try {
            val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
            choices["t.core"] = true; ThirdPartyAddons.fetchNow(a, "core")
            val line = ThirdPartyAddons.applyAtStart(game)
            assertTrue(line, line.contains("Test 1.0 installed"))
            assertTrue(io.writes.toString(), "state.json.new" in io.writes)
            assertFalse("never written in place", "state.json" in io.writes)
            assertTrue("its folder synced after the rename", "private" in io.dirs)
            assertFalse("no temp copy left", File(tmp, "private/state.json.new").exists())
            assertTrue(org.json.JSONObject(File(tmp, "private/state.json").readText()).getJSONObject("t/core").getString("in") == "t/v1.0")
        } finally { ThirdPartyAddons.io = realIo }
    }

    /** a state write that does not read back as written (cut by the storage) never replaces the state file: the old records stand */
    @Test fun aCutStateWriteLeavesTheOldStateWhole() {
        val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
        choices["t.core"] = true; ThirdPartyAddons.fetchNow(a, "core"); ThirdPartyAddons.applyAtStart(game)
        val before = File(tmp, "private/state.json").readText()
        ThirdPartyAddons.io = FakeIo(cut = { it.name == "state.json.new" })
        try {
            choices["t.core"] = false
            Thread.sleep(1100)
            ThirdPartyAddons.applyAtStart(game)                           // its move out writes the state: cut
            assertEquals("the old state file stands", before, File(tmp, "private/state.json").readText())
            assertFalse(File(tmp, "private/state.json.new").exists())
        } finally { ThirdPartyAddons.io = realIo }
    }

    /** every unpacked file is fsynced BEFORE the first folder is renamed into AddOns; AddOns is synced after; the state comes last */
    @Test fun everyFileIsSyncedBeforeTheMoveAndTheStateLast() {
        val io = FakeIo(); ThirdPartyAddons.io = io
        val synced = java.util.Collections.synchronizedSet(HashSet<String>())
        ThirdPartyAddons.unpackSynced = { n -> synced += n }
        val atRename = ArrayList<Set<String>>()
        ThirdPartyAddons.renameDir = { s, d -> synchronized(synced) { atRename += HashSet(synced) }; realRename(s, d) }
        try {
            val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
            choices["t.core"] = true; ThirdPartyAddons.fetchNow(a, "core")
            val line = ThirdPartyAddons.applyAtStart(game)
            assertTrue(line, line.contains("Test 1.0 installed"))
            val all = setOf("TestA/TestA.toc", "TestA/a.lua", "TestB/TestB.toc")
            assertTrue(synced.toString(), synced.containsAll(all))
            assertTrue("synced before the first rename: $atRename", atRename.isNotEmpty() && atRename.first().containsAll(all))
            assertTrue("AddOns synced after the moves: ${io.dirs}", "AddOns" in io.dirs)
            assertTrue("the staged mark written synced", ".dsf-staged" in io.writes)
            assertEquals("the state written last, once", "state.json.new", io.writes.last())
        } finally { ThirdPartyAddons.io = realIo; ThirdPartyAddons.unpackSynced = null }
    }

    /** THE READ-BACK IS THE CONTENT: a file that is not whole in AddOns after the move (cut, its .toc still there) rolls the move back */
    @Test fun aCutFileAfterTheMoveIsRolledBack() {
        val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
        File(addons, "TestA").mkdirs(); File(addons, "TestA/TestA.toc").writeText("## Version: 0.9\n"); File(addons, "TestA/a.lua").writeText("old")
        // the storage cuts a.lua as it moves in (its .toc whole: the old check, a .toc read, passed it)
        var cut = false
        ThirdPartyAddons.renameDir = { s, d -> val r = realRename(s, d)
            if (r == null && d.name == "TestA" && !cut && s.path.contains("staging")) { cut = true; File(d, "a.lua").writeText("x") }; r }
        choices["t.core"] = true; ThirdPartyAddons.fetchNow(a, "core")
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test skipped (the new TestA is not whole in AddOns"))
        assertEquals("the old copy back", "0.9", DependencyAddons.installedVersion(File(addons, "TestA")))
        assertEquals("old", File(addons, "TestA/a.lua").readText())
        assertFalse(File(addons, "TestB").exists())
        assertFalse(ThirdPartyAddons.coreInstalled(a))
        assertTrue("Try again on the row", ThirdPartyAddons.anyFailed(a))
        // Try again with the storage fine: in, whole
        ThirdPartyAddons.renameDir = realRename
        ThirdPartyAddons.retry(a); ThirdPartyAddons.fetchNow(a, "core")
        Thread.sleep(1100)
        val again = ThirdPartyAddons.applyAtStart(game)
        assertTrue(again, again.contains("Test 1.0 installed"))
        assertEquals("x=1", File(addons, "TestA/a.lua").readText())
    }

    /** the file-by-file move (a refused folder rename on FUSE) copies through a synced write too, checked for its bytes */
    @Test fun theFileByFileMoveIsSynced() {
        val synced = java.util.Collections.synchronizedSet(HashSet<String>())
        ThirdPartyAddons.copySynced = { n -> synced += n }
        ThirdPartyAddons.renameDir = { _, _ -> "refused" }
        ThirdPartyAddons.fileRename = { _, _ -> false }
        try {
            val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
            choices["t.core"] = true; ThirdPartyAddons.fetchNow(a, "core")
            val line = ThirdPartyAddons.applyAtStart(game)
            assertTrue(line, line.contains("Test 1.0 installed"))
            assertTrue(synced.toString(), synced.containsAll(setOf("TestA.toc", "a.lua", "TestB.toc")))
            assertEquals("x=1", File(addons, "TestA/a.lua").readText())
        } finally { ThirdPartyAddons.copySynced = null }
    }

    // ---------------------------------------------------------------- newer versions: a notice, the player's Update, the way back
    // (the user, 2026-11-29: "I want it to have new version notices that can be updated from the apps addons")
    private val v = """(\d+(?:\.\d+)*)"""
    /** an add-on whose package follows its GitHub releases (o/r: tags t/v<version>, zips Test-<version>.zip) */
    private fun following(pin: ByteArray = zipBytes, needs: List<ThirdPartyAddons.Need> = emptyList()) = addon(pin).let {
        it.copy(core = it.core.copy(follow = ThirdPartyAddons.Follow(Regex("t/v$v"), Regex("Test-$v\\.zip"))), space = Regex("""Test\w*"""),
            needs = needs, scan = listOf("TestA"))
    }
    private fun rel(tag: String, asset: String, bytes: ByteArray?, pre: Boolean = false, size: Long? = null, digest: String? = null) =
        JSONObject().put("tag_name", tag).put("prerelease", pre).put("assets", JSONArray().put(JSONObject()
            .put("name", asset).put("size", size ?: bytes?.size?.toLong() ?: 1L).put("digest", digest ?: ("sha256:" + (bytes?.let { sha(it) } ?: "a".repeat(64))))))
    /** the local "GitHub" serves [rels] as o/r's releases list, and each zip by its tag */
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
            routes["/dl/$name"] = { served += b.size; b }
        }
    }
    /** a [following] add-on, its pin 1.0 installed by the start step */
    private fun installed10(needs: List<ThirdPartyAddons.Need> = emptyList()): ThirdPartyAddons.Addon {
        val a = following(zipBytes, needs); ThirdPartyAddons.ALL = listOf(a)
        ThirdPartyAddons.noFetch = true                                     // no background worker: the test is the worker
        choices["t.core"] = true; ThirdPartyAddons.fetchNow(a, "core"); ThirdPartyAddons.applyAtStart(game)
        assertTrue(ThirdPartyAddons.coreInstalled(a))
        return a
    }
    private val zip11 get() = zipOf("TestA/TestA.toc" to "## Interface: 16001\n## Version: 1.1\n", "TestA/a.lua" to "function Engine.Go() end",
        "TestC/TestC.toc" to "## Interface: 11509, 16001\n## Version: 1.1\n", "LICENSE" to "MIT")
    /** 1.0 in, 1.1 published and found by the check (metadata only) */
    private fun noticed(z: ByteArray = zip11, needs: List<ThirdPartyAddons.Need> = emptyList()): ThirdPartyAddons.Addon {
        val a = installed10(needs)
        publish(rel("t/v1.1", "Test-1.1.zip", z) to z, rel("t/v1.0", "Test-1.0.zip", zipBytes) to null)
        assertTrue("1.1 found", ThirdPartyAddons.checkUpdates(force = true))
        return a
    }

    /** THE VERSION PICK (PR 628 by divinesitcom): the newest plain release on the package's own track, above the pin, its asset named
     *  for that version, with GitHub's digest and a believable size; a prerelease, a draft, another track, a misnamed asset, no digest,
     *  a huge file: never */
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
        // the real registry: every GitHub package follows its own track; the pin matches it, a prerelease never does
        for (x in listOf(ThirdPartyAddons.SPOKEN, ThirdPartyAddons.POLESTAR, ThirdPartyAddons.MANNERS, ThirdPartyAddons.SPARKLES)) for ((_, q) in x.pkgs()) {
            val fo = q.follow!!
            assertTrue(q.tag, fo.tag.matches(q.tag)); assertTrue(q.asset, fo.asset.matches(q.asset))
            assertFalse("a prerelease never matches", fo.tag.matches(q.tag + "-beta.1"))
        }
        assertEquals(null, ThirdPartyAddons.QUESTTRAIL.core.follow)
        assertFalse("another track of the same repo", ThirdPartyAddons.POLESTAR.core.follow!!.tag.matches("client-v0.1.9"))
        assertFalse(ThirdPartyAddons.SPOKEN.core.follow!!.tag.matches("quests-audio/v2.5.0"))
    }

    /** A HELD ADD-ON STAYS ON ITS PIN (the user, 2026-11-30, on Spoken: "The newer versions of spoken use new AI voices and I dont want
     *  to use them. Can we keep it on whatever the current version is"): GitHub is never asked, no notice, no Update, even with a
     *  newer release found before the hold */
    @Test fun aHeldAddonStaysOnItsPin() {
        val a = noticed()
        assertEquals("t/v1.1", ThirdPartyAddons.notice(a, "core")?.tag)
        val h = a.copy(held = "kept on 1.0"); ThirdPartyAddons.ALL = listOf(h)
        assertEquals("the earlier find is no notice", null, ThirdPartyAddons.notice(h, "core"))
        assertEquals(null, ThirdPartyAddons.updateLine(h))
        assertFalse("no Update to press", ThirdPartyAddons.takeUpdate(h))
        val calls = apiCalls
        assertFalse(ThirdPartyAddons.checkUpdates(force = true))
        assertEquals("GitHub never asked", calls, apiCalls)
        assertTrue(ThirdPartyAddons.coreInstalled(h))
        // the real registry: Spoken is held, on 3.13.2 and the packs 1.0.44 shipped; the others still follow
        assertTrue(ThirdPartyAddons.SPOKEN.held != null)
        assertEquals("spoken/v3.13.2", ThirdPartyAddons.SPOKEN.core.tag)
        assertTrue(ThirdPartyAddons.SPOKEN.pkgs().none { ThirdPartyAddons.SPOKEN.follows(it.second) })
        assertTrue(ThirdPartyAddons.POLESTAR.follows(ThirdPartyAddons.POLESTAR.core))
    }

    /** A NEWER RELEASE IS A NOTICE ONLY: the check reads GitHub's metadata (one call per repo, at most every 6 h), and NOTHING is
     *  downloaded - not by the worker, not by the start step - until the player presses Update; the version in stays as it is */
    @Test fun aNewerReleaseIsANoticeAndNothingDownloads() {
        val a = installed10()
        val z = zip11
        publish(rel("t/v1.1", "Test-1.1.zip", z) to z, rel("t/v1.0", "Test-1.0.zip", zipBytes) to null)
        val calls = apiCalls
        assertTrue("1.1 found", ThirdPartyAddons.checkUpdates(force = true))
        assertEquals("one call for the repo", calls + 1, apiCalls)
        assertFalse("not again within 6 h", ThirdPartyAddons.checkUpdates())
        assertEquals(calls + 1, apiCalls)
        assertEquals("t/v1.1", ThirdPartyAddons.notice(a, "core")?.tag)
        assertEquals("A newer version is out: Test 1.1 (you have 1.0)", ThirdPartyAddons.updateLine(a))
        assertTrue(ThirdPartyAddons.coreInstalled(a))
        assertEquals(ThirdPartyAddons.Kind.INSTALLED, ThirdPartyAddons.status(a, "core").kind)
        // the background worker runs (resume) and the start step runs: neither takes it
        val before = served
        ThirdPartyAddons.noFetch = false
        ThirdPartyAddons.resume(); Thread.sleep(600)
        ThirdPartyAddons.noFetch = true
        val line = ThirdPartyAddons.applyAtStart(game)
        assertFalse(line, line.contains("1.1"))
        assertEquals("nothing downloaded without a press", before, served)
        assertFalse(File(tmp, "private/dl/Test-1.1.zip").exists() || File(tmp, "private/dl/Test-1.1.zip.part").exists())
        assertEquals("1.0", DependencyAddons.installedVersion(File(addons, "TestA")))
        assertEquals("1.0", ThirdPartyAddons.versionNow(a))
    }

    /** THE PLAYER'S UPDATE: the press downloads it (its size and GitHub's digest checked), the same checks run, it goes in at the next
     *  start with the game closed, the old version to the backup; the row says it is not tested by DS Forever */
    @Test fun updateDownloadsOnThePressAndGoesInAtTheNextStart() {
        val a = noticed()
        assertTrue(ThirdPartyAddons.takeUpdate(a))
        assertEquals(null, ThirdPartyAddons.notice(a, "core"))
        assertTrue("the version in stays in use meanwhile", ThirdPartyAddons.coreInstalled(a))
        assertEquals("Update to Test 1.1: not tested by DS Forever", ThirdPartyAddons.updateLine(a))
        ThirdPartyAddons.fetchNow(a, "core")                                // the worker's download, after the press
        assertEquals(ThirdPartyAddons.Kind.DOWNLOADED, ThirdPartyAddons.status(a, "core").kind)
        DependencyAddons.gameRunning = { true }
        val running = ThirdPartyAddons.applyAtStart(game)
        assertTrue("never with the game up: $running", running.contains("next start with the game closed"))
        assertEquals("1.0", DependencyAddons.installedVersion(File(addons, "TestA")))
        DependencyAddons.gameRunning = { false }
        Thread.sleep(1100)                                                  // a new backup stamp
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test 1.1 installed"))
        assertEquals("1.1", DependencyAddons.installedVersion(File(addons, "TestA")))
        assertTrue(File(addons, "TestC/TestC.toc").isFile)
        assertFalse("a folder 1.1 no longer has goes to the backup", File(addons, "TestB").exists())
        assertTrue("the old version kept", backupDir.listFiles()!!.any { it.name.startsWith("TestA-1.0-") } &&
            backupDir.listFiles()!!.any { it.name.startsWith("TestB-1.0-") })
        assertTrue(ThirdPartyAddons.coreInstalled(a)); assertTrue(ThirdPartyAddons.untested(a))
        assertEquals("1.1", ThirdPartyAddons.versionNow(a))
        assertEquals("Test 1.1 is not tested by DS Forever", ThirdPartyAddons.updateLine(a))
        assertFalse("its download's room back", File(tmp, "private/dl/Test-1.1.zip").exists())
    }

    /** a download that is not what GitHub's digest says never goes in (nor is kept) */
    @Test fun anUpdateWhoseDigestIsWrongNeverGoesIn() {
        val a = installed10()
        val z = zip11
        publish(rel("t/v1.1", "Test-1.1.zip", z, digest = "sha256:" + "0".repeat(64)) to z)
        assertTrue(ThirdPartyAddons.checkUpdates(force = true))
        assertTrue(ThirdPartyAddons.takeUpdate(a))
        ThirdPartyAddons.fetchNow(a, "core")
        assertEquals(ThirdPartyAddons.Kind.FAILED, ThirdPartyAddons.status(a, "core").kind)
        assertFalse(File(tmp, "private/dl/Test-1.1.zip").exists())
        ThirdPartyAddons.applyAtStart(game)
        assertEquals("1.0", DependencyAddons.installedVersion(File(addons, "TestA")))
    }

    /** GO BACK TO THE TESTED VERSION: the pinned version comes back from its backup at the next start (no download), the untested
     *  copy to the backup; the notice stands again */
    @Test fun goBackRestoresTheTestedVersionFromItsBackup() {
        val a = noticed()
        ThirdPartyAddons.takeUpdate(a); ThirdPartyAddons.fetchNow(a, "core")
        Thread.sleep(1100); ThirdPartyAddons.applyAtStart(game)
        assertEquals("1.1", DependencyAddons.installedVersion(File(addons, "TestA")))
        val before = served
        ThirdPartyAddons.goBack(a)
        assertEquals("Going back to the tested version at the next start", ThirdPartyAddons.updateLine(a))
        assertTrue("still installed meanwhile (1.1 works)", ThirdPartyAddons.coreInstalled(a))
        ThirdPartyAddons.noFetch = false; ThirdPartyAddons.resume(); Thread.sleep(600); ThirdPartyAddons.noFetch = true
        Thread.sleep(1100)
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test back to the tested version 1.0"))
        assertEquals("no download: the backup", before, served)
        assertEquals("1.0", DependencyAddons.installedVersion(File(addons, "TestA")))
        assertEquals("x=1", File(addons, "TestA/a.lua").readText())
        assertTrue(File(addons, "TestB/TestB.toc").isFile)
        assertFalse("1.1's own folder to the backup", File(addons, "TestC").exists())
        assertTrue(backupDir.listFiles()!!.any { it.name.startsWith("TestA-1.1-") })
        assertTrue(ThirdPartyAddons.coreInstalled(a)); assertFalse(ThirdPartyAddons.untested(a))
        assertEquals("1.0", ThirdPartyAddons.versionNow(a))
        assertEquals("the notice again", "A newer version is out: Test 1.1 (you have 1.0)", ThirdPartyAddons.updateLine(a))
    }

    /** the backup gone (capped, deleted by hand): the way back downloads the PIN, checked by its pinned sha256 */
    @Test fun goBackWithoutTheBackupTakesThePin() {
        val a = noticed()
        ThirdPartyAddons.takeUpdate(a); ThirdPartyAddons.fetchNow(a, "core")
        Thread.sleep(1100); ThirdPartyAddons.applyAtStart(game)
        backupDir.deleteRecursively()
        ThirdPartyAddons.goBack(a)
        Thread.sleep(1100)
        val line = ThirdPartyAddons.applyAtStart(game)                     // small: fetched in the start step, as an Install
        assertTrue(line, line.contains("Test 1.0 installed"))
        assertEquals("1.0", DependencyAddons.installedVersion(File(addons, "TestA")))
        assertFalse(File(addons, "TestC").exists())
        assertFalse(ThirdPartyAddons.untested(a))
    }

    /** Go back before the update went in: the press is undone, its download freed, nothing in AddOns changes */
    @Test fun goBackBeforeTheUpdateWentInUndoesThePress() {
        val a = noticed()
        ThirdPartyAddons.takeUpdate(a); ThirdPartyAddons.fetchNow(a, "core")
        assertTrue(File(tmp, "private/dl/Test-1.1.zip").exists())
        ThirdPartyAddons.goBack(a)
        assertFalse(File(tmp, "private/dl/Test-1.1.zip").exists())
        assertEquals(ThirdPartyAddons.Kind.INSTALLED, ThirdPartyAddons.status(a, "core").kind)
        val line = ThirdPartyAddons.applyAtStart(game)
        assertFalse(line, line.contains("1.1"))
        assertEquals("1.0", DependencyAddons.installedVersion(File(addons, "TestA")))
    }

    /** an update that fails the checks (a name DS Forever calls is gone) is HELD: the version in stays, no Try again, its row says so,
     *  and the notice for that release goes */
    @Test fun anUpdateFailingItsChecksIsHeld() {
        val need = listOf(ThirdPartyAddons.Need("Engine.Go", Regex("""function\s+Engine\.Go\b""")))
        zipBytes = zipOf("TestA/TestA.toc" to "## Version: 1.0\n", "TestA/e.lua" to "function Engine.Go() end", "TestB/TestB.toc" to "## Version: 1.0\n")
        val a = noticed(zipOf("TestA/TestA.toc" to "## Version: 1.1\n", "TestA/e.lua" to "function Engine.Went() end"), need)
        ThirdPartyAddons.takeUpdate(a); ThirdPartyAddons.fetchNow(a, "core")
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test 1.1 held (Engine.Go is gone)"))
        assertEquals("1.0", DependencyAddons.installedVersion(File(addons, "TestA")))
        assertTrue(ThirdPartyAddons.coreInstalled(a)); assertFalse(ThirdPartyAddons.untested(a))
        assertFalse(ThirdPartyAddons.anyFailed(a))
        assertEquals("Update held: not compatible yet", ThirdPartyAddons.updateLine(a))
        assertEquals(null, ThirdPartyAddons.notice(a, "core"))
        assertFalse(File(tmp, "private/dl/Test-1.1.zip").exists())
        assertFalse("no staging left behind", staging.exists())
        assertFalse("never tried again", ThirdPartyAddons.applyAtStart(game).contains("1.1"))
    }

    /** switched off (Uninstall), nothing is looked for; a CurseForge file (no release API) is never looked up; nothing not in either */
    @Test fun onlyInstalledGithubPackagesAreLookedFor() {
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
        assertEquals(null, ThirdPartyAddons.updateLine(cdn))
    }

    /** THE PC STAYS ON THE TESTED PINS: what the Thor sends Desktop (PcAddonsWant) is the pin, whatever update the player took */
    @Test fun thePcGetsThePinsOnly() {
        val a = noticed()
        ThirdPartyAddons.takeUpdate(a); ThirdPartyAddons.fetchNow(a, "core")
        Thread.sleep(1100); ThirdPartyAddons.applyAtStart(game)
        assertTrue(ThirdPartyAddons.untested(a))
        val row = PcAddonsWant.managed(listOf(a)).getJSONObject(0)
        assertEquals("t/v1.0", row.getString("tag"))
        assertEquals(a.core.sha256, row.getString("sha256"))
        assertEquals(a.core.bytes, row.getLong("bytes"))
    }

    // ---------------------------------------------------------------- Forever Loot Sparkles (the user, 2026-11-30: "Add it, optional and off")
    /** FOREVER LOOT SPARKLES: pinned like Manners (its own GitHub release, GitHub's size and digest), optional, OFF until the player's
     *  Install; GPL-3.0-or-later, by Sven (conoar); 2.0 or newer (1.2 - 1.3.1 broke self-cast and the interact key) */
    @Test fun lootSparklesIsPinnedOptionalAndOff() {
        val a = ThirdPartyAddons.SPARKLES
        assertTrue("in the registry", ThirdPartyAddons.ALL.any { it.id == "foreverlootsparkles" })
        assertEquals("svengabr/ForeverLootSparkles", a.repo)
        assertEquals("2.3.0", a.version)
        assertEquals("v2.3.0", a.core.tag)
        assertEquals("ForeverLootSparkles-v2.3.0-forever.zip", a.core.asset)
        assertEquals(28_689L, a.core.bytes)
        assertEquals("456214d0ae4a70d8a898c3140ba49c321795c09ca0ddc0f53aaf5260587340f9", a.core.sha256)
        assertEquals(listOf("ForeverLootSparkles"), a.core.folders)
        assertEquals(null, a.core.url)
        assertEquals("GPL-3.0-or-later", a.license)
        assertTrue(a.by, a.by.contains("conoar"))
        // 2.0 or newer: 1.2.0 - 1.3.1 had the soft-target sparkles that broke self-cast and the interact key
        val ver = ThirdPartyAddons.versionOf(a.core.tag)!!.split('.').map { it.toInt() }
        assertTrue("pinned at 2.0 or newer: $ver", ver[0] >= 2)
        // optional and off: not a base add-on, used by no setting, nothing wanted until Install
        assertFalse(a.base); assertNull(a.inUse); assertTrue(a.modules.isEmpty()); assertTrue(a.options.isEmpty())
        assertFalse("off by default", ThirdPartyAddons.coreWanted(a))
        assertFalse(ThirdPartyAddons.wanted(a, "core"))
        assertFalse("never fetched ahead", ThirdPartyAddons.prefetch(a, "core"))
        // DS Forever calls nothing in it
        assertTrue(a.needs.isEmpty())
        // its card says what it leaves behind, and how to switch it back
        val note = a.note!!
        assertTrue(note, note.contains("It turns on a game setting (loot sparkle) that stays on if you remove it."))
        assertTrue(note, note.contains("To switch it back: untick it in the game's AddOns options and restart, or type " +
            "/console outlineModeShowLootEffectWhenDisabled 0."))
        // Forever Smart Graphics' card says it is a test add-on in charge of the game's graphics (2026-12-01)
        assertEquals("only Loot Sparkles and Smart Graphics carry a note", listOf(a, ThirdPartyAddons.SMART_GRAPHICS),
            ThirdPartyAddons.ALL.filter { it.note != null })
    }

    /** its release track: tags v<version>, zips ForeverLootSparkles-v<version>-forever.zip (the asset's own suffix); a newer plain
     *  release is a notice like any, a prerelease or another add-on's zip never */
    @Test fun lootSparklesFollowsItsOwnZipNames() {
        val p = ThirdPartyAddons.SPARKLES.core
        val fo = p.follow!!
        assertTrue(fo.tag.matches(p.tag)); assertTrue(fo.asset.matches(p.asset))
        assertFalse("the suffix is part of the name", fo.asset.matches("ForeverLootSparkles-v2.1.0.zip"))
        assertFalse(fo.asset.matches("ForeverLootSparkles_Coloring-v2.1.0-forever.zip"))
        val rels = JSONArray()
            .put(rel("v2.5.0-beta.1", "ForeverLootSparkles-v2.5.0-beta.1-forever.zip", null, pre = true))
            .put(rel("v2.4.0", "ForeverLootSparkles-v2.4.0-forever.zip", null, size = 29_000L))
            .put(rel("v2.3.0", p.asset, null, size = p.bytes, digest = "sha256:" + p.sha256))
            .put(rel("v2.1.0", "ForeverLootSparkles-v2.1.0-forever.zip", null))
        val best = ThirdPartyAddons.newest(rels, p)!!
        assertEquals("v2.4.0", best.getString("tag"))
        assertEquals("ForeverLootSparkles-v2.4.0-forever.zip", best.getString("asset"))
    }

    /** the checks before it goes in: its one folder (a WoW Forever .toc) passes; another add-on's folder (N3zr0k's Coloring companion,
     *  ours) never rides in with it */
    @Test fun lootSparklesChecksItsOwnFolderOnly() {
        val a = ThirdPartyAddons.SPARKLES
        val d = File(tmp, "fls"); File(d, "ForeverLootSparkles").mkdirs()
        File(d, "ForeverLootSparkles/ForeverLootSparkles.toc").writeText("## Interface: 16001\n## Version: v2.1.0\n\nForeverLootSparkles.lua\n")
        File(d, "ForeverLootSparkles/ForeverLootSparkles.lua").writeText("local x = 1\n")
        assertEquals(null, ThirdPartyAddons.verify(a, "core", a.core, d))
        File(d, "ForeverLootSparkles_Coloring").mkdirs()
        File(d, "ForeverLootSparkles_Coloring/ForeverLootSparkles_Coloring.toc").writeText("## Interface: 16001\n## Version: 1\n")
        assertTrue(ThirdPartyAddons.verify(a, "core", a.core, d)!!.contains("ForeverLootSparkles_Coloring"))
        File(d, "ForeverLootSparkles_Coloring").deleteRecursively()
        File(d, "ForeverLootSparkles/ForeverLootSparkles.toc").writeText("## Interface: 11508\n## Version: v2.1.0\n")
        assertTrue("a Classic Era build never goes in", ThirdPartyAddons.verify(a, "core", a.core, d)!!.contains("another game version"))
    }

    // ---------------------------------------------------------------- Forever Smart Graphics (the owner, 2026-12-01: a test add-on)
    /** FOREVER SMART GRAPHICS: pinned at the owner's pick, its plain release v1.1.0 (was the prerelease v1.1.0-beta.3; GitHub's size
     *  and digest, rechecked from one download), MIT by HouseLegend, its own GitHub release; test builds only ([ThirdPartyAddons.Addon.testOnly]); DS Forever calls
     *  nothing in it; never held, it follows its plain releases */
    @Test fun smartGraphicsIsPinnedForTestBuilds() {
        val a = ThirdPartyAddons.SMART_GRAPHICS
        assertTrue("in the registry", ThirdPartyAddons.PINNED.any { it.id == "foreversmartgraphics" })
        assertEquals("racha/forever-smart-graphics", a.repo)
        assertEquals("1.1.1", a.version)
        assertEquals("v1.1.1", a.core.tag)
        assertEquals("ForeverSmartGraphics-v1.1.1.zip", a.core.asset)
        assertEquals(223_284L, a.core.bytes)
        assertEquals("bf4394cf607390c0fb35afa887c43a269f90572488d501c4242026346801d505", a.core.sha256)
        assertEquals(listOf("ForeverSmartGraphics"), a.core.folders)
        assertEquals(null, a.core.url)
        assertEquals("MIT", a.license); assertEquals("HouseLegend", a.by)
        assertTrue(a.testOnly); assertFalse(a.base); assertNull(a.inUse); assertTrue(a.modules.isEmpty()); assertTrue(a.needs.isEmpty())
        assertEquals(null, a.held); assertTrue("it follows its releases", a.follows(a.core))
        assertEquals("the version shown", "1.1.1", ThirdPartyAddons.versionOf(a.core.tag))
        assertTrue("only Smart Graphics is test-only", ThirdPartyAddons.PINNED.filter { it.testOnly } == listOf(a))
        // every other add-on: nothing changed by the test flag
        val was = ThirdPartyAddons.testBuild
        try {
            ThirdPartyAddons.testBuild = { true }
            for (x in ThirdPartyAddons.PINNED.filter { !it.testOnly && !it.base }) assertFalse(x.id, ThirdPartyAddons.coreWanted(x))
            assertTrue(ThirdPartyAddons.coreWanted(a))
        } finally { ThirdPartyAddons.testBuild = was }
    }

    /** a prerelease below its plain version: the plain 1.1.0 is newer than 1.1.0-beta.3, beta.4 newer than beta.3; the app's track is
     *  the plain releases only (a later beta is never a notice); plain versions in order exactly as before. Smart Graphics' pin is the
     *  plain v1.1.0 now: on its own track, nothing above it until a plain 1.1.1 / 1.2.0 */
    @Test fun aPrereleasePinsVersionOrder() {
        val c = ThirdPartyAddons::compareVersions
        assertTrue(c("1.1.0", "1.1.0-beta.3") > 0); assertTrue(c("1.1.0-beta.3", "1.1.0") < 0)
        assertTrue(c("1.1.0-beta.4", "1.1.0-beta.3") > 0); assertTrue(c("1.1.0-rc1", "1.1.0-beta.9") > 0)
        assertTrue(c("1.1.0-beta.3", "1.0.9") > 0); assertEquals(0, c("1.1.0-beta.3", "1.1.0-beta.3"))
        assertTrue(c("1.10", "1.2") > 0); assertEquals(0, c("1.0", "1.0.0")); assertTrue(c("0.4.3.1", "0.4.3") > 0)
        assertEquals("1.1.0-beta.3", ThirdPartyAddons.versionOf("v1.1.0-beta.3"))
        assertEquals("2.5.0", ThirdPartyAddons.versionOf("quests-audio/v2.5.0"))
        val p = ThirdPartyAddons.SMART_GRAPHICS.core
        val fo = p.follow!!
        assertTrue("the pin itself is a plain release, on its track", fo.tag.matches(p.tag))
        assertTrue(fo.tag.matches("v1.2.0")); assertTrue(fo.asset.matches("ForeverSmartGraphics-v1.2.0.zip"))
        val rels = JSONArray()
            .put(rel("v1.2.0-beta.1", "ForeverSmartGraphics-v1.2.0-beta.1.zip", null, pre = true))
            .put(rel("v1.1.0-beta.3", "ForeverSmartGraphics-v1.1.0-beta.3.zip", null, pre = true))
            .put(rel("v1.1.0", p.asset, null, size = p.bytes, digest = "sha256:" + p.sha256))
        val n = ThirdPartyAddons.newest(rels, p)
        assertTrue("no plain release above the pin (a later beta never counts)", n == null || n.getString("tag") == "v1.1.0")
        rels.put(rel("v1.2.0", "ForeverSmartGraphics-v1.2.0.zip", null, size = 221_000L))
        assertEquals("v1.2.0", ThirdPartyAddons.newest(rels, p)!!.getString("tag"))
    }

    /** a beta pin installed, the plain release out: a NOTICE ("A newer version is out: Test 1.0 (you have 1.0-beta.3)"), nothing
     *  downloaded; a later beta alone is no notice */
    @Test fun aPrereleasePinGetsThePlainReleasesNotice() {
        val f = following(zipBytes)
        val a = f.copy(core = f.core.copy(tag = "t/v1.0-beta.3", asset = "Test-1.0-beta.3.zip")); ThirdPartyAddons.ALL = listOf(a)
        ThirdPartyAddons.noFetch = true
        publish(rel("t/v1.0-beta.3", "Test-1.0-beta.3.zip", zipBytes, pre = true) to zipBytes)
        choices["t.core"] = true; ThirdPartyAddons.fetchNow(a, "core"); ThirdPartyAddons.applyAtStart(game)
        assertTrue(ThirdPartyAddons.coreInstalled(a))
        publish(rel("t/v1.0-beta.4", "Test-1.0-beta.4.zip", zip11, pre = true) to zip11,
            rel("t/v1.0-beta.3", "Test-1.0-beta.3.zip", zipBytes, pre = true) to zipBytes)
        assertFalse("a later beta: no notice", ThirdPartyAddons.checkUpdates(force = true))
        assertEquals(null, ThirdPartyAddons.notice(a, "core"))
        publish(rel("t/v1.0", "Test-1.0.zip", zip11) to zip11, rel("t/v1.0-beta.3", "Test-1.0-beta.3.zip", zipBytes, pre = true) to zipBytes)
        assertTrue(ThirdPartyAddons.checkUpdates(force = true))
        assertEquals("t/v1.0", ThirdPartyAddons.notice(a, "core")?.tag)
        assertEquals("A newer version is out: Test 1.0 (you have 1.0-beta.3)", ThirdPartyAddons.updateLine(a))
        assertEquals("1.0-beta.3", ThirdPartyAddons.versionNow(a))
    }

    /** the checks before it goes in: its one folder (a WoW Forever .toc) passes; any other folder never rides in with it */
    @Test fun smartGraphicsChecksItsOwnFolderOnly() {
        val a = ThirdPartyAddons.SMART_GRAPHICS
        val d = File(tmp, "fsg"); File(d, "ForeverSmartGraphics").mkdirs()
        File(d, "ForeverSmartGraphics/ForeverSmartGraphics.toc").writeText("## Interface: 16001\n## Version: v1.1.0\n\nCore.lua\n")
        File(d, "ForeverSmartGraphics/Core.lua").writeText("local addonName, ns = ...\n")
        assertEquals(null, ThirdPartyAddons.verify(a, "core", a.core, d))
        File(d, "ForeverControllerTweaks").mkdirs()
        File(d, "ForeverControllerTweaks/ForeverControllerTweaks.toc").writeText("## Interface: 16001\n## Version: 1.0\n")
        assertTrue(ThirdPartyAddons.verify(a, "core", a.core, d)!!.contains("ForeverControllerTweaks"))
    }

    // ---------------------------------------------------------------- issue 648 ("keeps reinstalling at app launch")

    /** the CPU kept on while a big package unpacks: each on and off, in order */
    private class FakeAwake : ThirdPartyAddons.Awake {
        val calls = ArrayList<String>()
        override fun on(timeoutMs: Long) { calls += "on $timeoutMs" }
        override fun off() { calls += "off" }
    }

    @Test fun anUpdateSaysItIsOneTimeWithItsSize() {
        assertEquals("Installing add-ons: Spoken Quests 42%...", ThirdPartyAddons.installLine("Spoken Quests", 42))
        assertEquals("Updating add-ons: Polestar...", ThirdPartyAddons.installLine("Polestar", 0, update = true, mb = 38))
        assertEquals("Updating add-ons (one time, 1.5 GB): Spoken Quests 53%...",
            ThirdPartyAddons.installLine("Spoken Quests", 53, update = true, mb = 1480))
        assertEquals("Installing add-ons (one time, 1.5 GB): Spoken Quests...",
            ThirdPartyAddons.installLine("Spoken Quests", 100, update = false, mb = 1480))
        // the start screen's line and row: still the add-ons row with its bar (the percent), "Keep DS Forever open" after it
        val l = ThirdPartyAddons.backgroundLine(ThirdPartyAddons.installLine("Spoken Quests", 53, true, 1480))!!
        assertEquals("Updating add-ons (one time, 1.5 GB): Spoken Quests 53%... Keep DS Forever open", l)
        val i = SetupFlow.Inputs(path = "/g", folderFound = true, loginSaved = true, art = SetupFlow.Art.READY, addonsInstalled = true, dependencies = l)
        val row = SetupFlow.checks(i).first { SetupFlow.addonsMoving(it.label) }
        assertEquals(l, row.label)
        assertEquals(SetupFlow.Mark.WAIT, row.mark)
        assertEquals(0.53f, SetupFlow.bar(row, i)!!, 1e-4f)
        assertEquals("one stage in the start-up trace", StartupTrace.busyKey(ThirdPartyAddons.installLine("Spoken Quests", 7, true, 1480)),
            StartupTrace.busyKey(ThirdPartyAddons.installLine("Spoken Quests", 93, true, 1480)))
        assertNull(ThirdPartyAddons.backgroundLine("Removing add-ons: Test..."))
    }

    @Test fun aBigUpdateSaysSoAndKeepsTheCpuOnWhileItUnpacks() {
        val b = installedThenRepinned()
        val awake = FakeAwake(); ThirdPartyAddons.awake = awake; ThirdPartyAddons.bigMb = 1      // the test's package is "big"
        val steps = ArrayList<String>()
        Thread.sleep(1100)                                              // a new backup stamp
        val line = ThirdPartyAddons.applyAtStart(game) { steps.add(it) }
        assertTrue(line, line.contains("Test 1.1 installed"))
        assertTrue(steps.toString(), steps.isNotEmpty() && steps.all { !it.startsWith("Installing add-ons") })
        assertTrue(steps.toString(), steps.any { it.startsWith("Updating add-ons (one time, 1 MB): Test") })
        assertEquals("on for the unpack, off after it", listOf("on ${ThirdPartyAddons.AWAKE_MS}", "off"), awake.calls)
        assertTrue(ThirdPartyAddons.coreInstalled(b))
        // in: nothing more to do, and no keep-alive at the next start
        ThirdPartyAddons.applyAtStart(game)
        assertEquals(2, awake.calls.size)
    }

    @Test fun aSmallPackageNeverHoldsTheCpu() {
        downloaded()
        val awake = FakeAwake(); ThirdPartyAddons.awake = awake
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test 1.0 installed"))
        assertTrue(awake.calls.toString(), awake.calls.isEmpty())
    }

    /** the app closed part-way again: the next start goes on with the kept download and the staged files, the CPU on meanwhile */
    @Test fun aCutShortUnpackGoesOnWithoutDownloadingAgain() {
        val a = downloaded()
        val got = served
        val st = File(staging, "t-core")
        File(st, "TestA").mkdirs()
        File(st, ThirdPartyAddons.UNPACKING).writeText(ThirdPartyAddons.sig(a.core))
        File(st, "TestA/TestA.toc").writeText("## Version: 1.0\n")
        val awake = FakeAwake(); ThirdPartyAddons.awake = awake; ThirdPartyAddons.bigMb = 1
        val report = ThirdPartyAddons.reportLines(game).single()
        assertTrue(report, report.startsWith("Third-party Test: in none, pin t/v1.0") && report.contains("wanted, due") &&
            report.contains("download downloaded") && report.contains("staging cut short") && report.contains("failed no"))
        val line = ThirdPartyAddons.applyAtStart(game)
        assertTrue(line, line.contains("Test 1.0 installed"))
        assertEquals("nothing downloaded again", got, served)
        assertEquals(listOf("on ${ThirdPartyAddons.AWAKE_MS}", "off"), awake.calls)
    }

    @Test fun theReportHasALinePerPackage() {
        val a = addon(zipBytes); ThirdPartyAddons.ALL = listOf(a)
        assertEquals(listOf("Third-party add-ons: none wanted or in"), ThirdPartyAddons.reportLines(game))
        choices["t.core"] = true
        val part = File(tmp, "private/dl/Test-1.0.zip.part"); part.parentFile.mkdirs()
        part.writeBytes(zipBytes.copyOfRange(0, zipBytes.size / 2))
        ThirdPartyAddons.noFetch = true
        val dl = ThirdPartyAddons.reportLines(game).single()
        assertTrue(dl, dl.contains("download downloading ${(zipBytes.size / 2) * 100 / zipBytes.size}%") && dl.contains("staging none"))
        ThirdPartyAddons.noFetch = false
        part.delete()
        ThirdPartyAddons.fetchNow(a, "core"); ThirdPartyAddons.applyAtStart(game)
        val done = ThirdPartyAddons.reportLines(game).single()
        assertTrue(done, done.contains("in t/v1.0, pin t/v1.0") && done.contains("current; download done; staging none; failed no; row: Installed"))
        assertTrue(ThirdPartyAddons.reportLines(null).single().contains("staging (no game folder)"))
    }

    @Test fun theUpdateWordsAreTranslated() {
        val dir = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n").map { File(it) }.first { it.isDirectory }
        val words = listOf(
            ThirdPartyAddons.backgroundLine(ThirdPartyAddons.installLine("Spoken Quests", 42, true, 1480))!!,
            ThirdPartyAddons.backgroundLine(ThirdPartyAddons.installLine("Spoken Quests", 0, false, 1480))!!,
            ThirdPartyAddons.backgroundLine(ThirdPartyAddons.installLine("Polestar", 42, true, 38))!!)
        try {
            for (l in listOf("es", "fr")) {
                val b = File(dir, "$l.json").readBytes()
                assertEquals("$l.json stays CRLF", b.count { it == '\n'.code.toByte() }, Regex("\r\n").findAll(String(b, Charsets.UTF_8)).count())
                Tr.load(l, String(b, Charsets.UTF_8))
                for (w in words) Tr.t(w, l).let { t -> assertTrue("$l: $w -> $t", t != w && t.contains("1.5 GB") == w.contains("1.5 GB")) }
            }
            assertEquals("Actualizando accesorios (una sola vez, 1.5 GB): Spoken Quests 42%... Mantén DS Forever abierto", Tr.t(words[0], "es"))
        } finally { Tr.load("es", "{}"); Tr.load("fr", "{}") }
    }
}

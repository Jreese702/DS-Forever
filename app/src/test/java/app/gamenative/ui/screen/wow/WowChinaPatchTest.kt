package app.gamenative.ui.screen.wow

import com.jrees.wowcompanion.CdnHttps
import com.jrees.wowcompanion.WowProduct
import java.io.File
import java.nio.file.Files
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * CHINA (MAINLAND), OPT-IN (the user's pick 2026-12-05): China's game tables are asked of Battle.net China's version service first
 * (cn.version.battlenet.com.cn, then the usual ones), the "cn" rows give the build and NetEase's CDN, and every other region asks the
 * same servers as before and never China's. Two local servers play Battle.net China's and the global version service; no network.
 */
class WowChinaPatchTest {
    private val head = "Branch!STRING:0|Active!DEC:1|Build Key!HEX:16|CDN Key!HEX:16|Install Key!HEX:16|IM Size!DEC:4|CDN Path!STRING:0|" +
        "CDN Hosts!STRING:0|CDN Servers!STRING:0|Tags!STRING:0|Armadillo!STRING:0|Last Activated!STRING:0|Version!STRING:0|" +
        "KeyRing!HEX:16|Product!STRING:0"
    private fun row(branch: String) = "$branch|1|build|cdn|inst|100|tpr/wow|level3.blizzard.com|https://level3.ssl.blizzard.com/?maxhosts=4|" +
        "Windows arm64 ${branch.uppercase()}? enUS speech?:Windows arm64 ${branch.uppercase()}? enUS text?||2026-11-01T10:00:00Z|1.60.1.70888||wowf"
    private val versions = "Region!STRING:0|BuildConfig!HEX:16|CDNConfig!HEX:16|KeyRing!HEX:16|BuildId!DEC:4|VersionsName!String:0|ProductConfig!HEX:16\n" +
        "## seqn = 1\nus|usbuild|uscdn||71309|1.60.1.71309|p\ncn|cnbuild|cncdn||71309|1.60.1.71309|p\n"
    private val cdns = "Name!STRING:0|Path!STRING:0|Hosts!STRING:0|Servers!STRING:0|ConfigPath!STRING:0\n" +
        "us|tpr/wow|level3.blizzard.com|https://level3.ssl.blizzard.com/?maxhosts=4&fallback=1|tpr/configs/data\n" +
        "cn|tpr/wow|blzdist-wow.necdn.leihuo.netease.com|http://blzdist-wow.necdn.leihuo.netease.com/?maxhosts=6 " +
        "https://blzdist-wow.necdn.leihuo.netease.com/?maxhosts=4&fallback=1|tpr/configs/data\n"

    private lateinit var china: MockWebServer
    private lateinit var global: MockWebServer
    private lateinit var root: File
    private val asked = mutableListOf<String>()
    @Volatile private var chinaDown = false

    private fun server(name: String, down: () -> Boolean) = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(asked) { asked += "$name ${request.path}" }
                if (down()) return MockResponse().setResponseCode(503)
                return when (request.path) {
                    "/v2/products/wowf/versions" -> MockResponse().setBody(versions)
                    "/v2/products/wowf/cdns" -> MockResponse().setBody(cdns)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        start()
    }

    @Before fun setUp() {
        root = Files.createTempDirectory("dsf-cn").toFile()
        china = server("china") { chinaDown }
        global = server("global") { false }
        WowClientDownloader.patchUrlFor = { "http://127.0.0.1:${global.port}/v2/products/${it.code}" }
        WowClientDownloader.chinaPatchUrlsFor = { listOf("http://127.0.0.1:${china.port}/v2/products/${it.code}") + WowClientDownloader.patchUrlsFor(it) }
    }

    @After fun tearDown() {
        WowClientDownloader.patchUrlFor = { it.patchUrl }
        WowClientDownloader.chinaPatchUrlsFor = { listOf("${CdnHttps.CHINA_PATCH_SERVER}/${it.code}") + WowClientDownloader.patchUrlsFor(it) }
        china.shutdown(); global.shutdown()
        root.deleteRecursively()
    }

    @Test fun theBuiltInServersPerRegion() {
        WowClientDownloader.patchUrlsFor = { it.patchUrls }
        WowClientDownloader.chinaPatchUrlsFor = { listOf("${CdnHttps.CHINA_PATCH_SERVER}/${it.code}") + WowClientDownloader.patchUrlsFor(it) }
        val global = listOf("https://us.version.battle.net/v2/products/wowf", "https://eu.version.battle.net/v2/products/wowf")
        for (r in listOf(null, "us", "eu", "kr", "tw", "US")) assertEquals("$r", global, WowClientDownloader.patchBases(WowProduct.LAUNCH, r))
        assertEquals(listOf("https://cn.version.battlenet.com.cn/v2/products/wowf") + global, WowClientDownloader.patchBases(WowProduct.LAUNCH, "cn"))
        assertEquals(listOf("https://cn.version.battlenet.com.cn/v2/products/wowf") + global, WowClientDownloader.patchBases(WowProduct.LAUNCH, "CN"))
    }

    @Test fun chinaAsksBattleNetChinaFirstAndGetsNetEasesCdn() {
        File(root, ".build.info").writeText("$head\n${row("us")}\n")
        val cn = WowClientDownloader.checkVersion(root, "cn")!!
        assertEquals("cn", cn.region)
        assertEquals("cnbuild", cn.remoteBuildConfig)
        assertEquals(listOf("blzdist-wow.necdn.leihuo.netease.com"), cn.remoteCdnHosts)
        assertEquals(listOf("https://blzdist-wow.necdn.leihuo.netease.com"), CdnHttps.servers(cn.remoteCdnServers, cn.remoteCdnHosts.joinToString(" ")))
        assertEquals(listOf("china /v2/products/wowf/versions", "china /v2/products/wowf/cdns"), asked.toList())
    }

    @Test fun aChinaInstallAsksChinaFirstWithNoPick() {
        File(root, ".build.info").writeText("$head\n${row("cn")}\n")
        assertEquals("cn", WowClientDownloader.checkVersion(root)!!.region)
        assertTrue(asked.first().startsWith("china "))
    }

    @Test fun chinaFallsBackToTheGlobalServiceWhenBattleNetChinaDoesNotAnswer() {
        chinaDown = true
        File(root, ".build.info").writeText("$head\n${row("us")}\n")
        val cn = WowClientDownloader.checkVersion(root, "cn")!!
        assertEquals("cnbuild", cn.remoteBuildConfig)
        assertTrue(asked.contains("global /v2/products/wowf/versions"))
    }

    @Test fun everyOtherRegionNeverAsksChina() {
        for (r in listOf("us", "eu", "kr", "tw")) {
            File(root, ".build.info").writeText("$head\n${row(r)}\n")
            WowClientDownloader.checkVersion(root)
            WowClientDownloader.checkVersion(root, "us")
            WowClientDownloader.regionNeedsDownload(root, "eu")
        }
        assertTrue(asked.toString(), asked.isNotEmpty() && asked.none { it.startsWith("china ") })
    }
}

package app.gamenative.ui.screen.wow.auth

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * CHINA (MAINLAND), OPT-IN (the user's pick 2026-12-05; ChinaSignIn), off-device: its exact hosts accepted ONLY while China is the
 * attempt's region and nothing else then; every other region as before (compared with the code as it was) but for "China only" (the
 * user's ruling 2026-12-05: battlenet.com.cn / blizzard.cn are no other region's any more), the ticket callback unchanged, the
 * errors that name a host name nothing else, and the China timeouts / words. Never a network connection or a credential.
 */
class ChinaSignInTest {
    // ---- the corpus every comparison runs over: the hosts of every region, China's, lookalikes and malformed addresses
    private val corpus = listOf(
        "https://eu.battle.net/login/en/?app=wow", "https://us.battle.net/login", "https://BATTLE.NET:443/login", "https://battle.net/",
        "https://account.blizzard.com/login", "https://account.battlenet.com.cn/login/zh/?app=wow", "https://ACCOUNT.battlenet.com.cn/login",
        "https://cn.account.battlenet.com.cn/login", "https://www.battlenet.com.cn/", "https://wow.blizzard.cn/account-link/",
        "https://oauth.g.mkey.163.com/oauth/oauth_page", "https://oauth.g.mkey.163.com/oauth-front/", "https://OAUTH.G.MKEY.163.com/",
        "https://g.mkey.163.com/", "https://x.oauth.g.mkey.163.com/", "https://oauth.g.mkey.163.com.evil.example/",
        "http://oauth.g.mkey.163.com/", "https://oauth.g.mkey.163.com:8443/", "https://mpay-oauth.h5.163.com/",
        "https://reg.163.com/", "https://id.163.com/mail/index.html", "https://dl.reg.163.com/webzj/x", "https://aq.163.com/",
        "https://mail.163.com/", "https://evilreg.163.com/", "https://reg.163.com.evil.example/", "https://x.reg.163.com/",
        "https://reg.126.com/", "https://passport.netease.com/", "https://account.battlenet.com.cn.evil.example/",
        "http://account.battlenet.com.cn/login", "http://reg.163.com/", "https://account.battlenet.com.cn:444/login",
        "https://user@account.battlenet.com.cn/login", "https://account.battlenet.com.cn./login", "https://reg.163.com:8443/",
        "https://battle.net.evil.example/", "https://evilbattle.net/", "https://battle.net@evil.example/", "javascript:alert(1)",
        "file:///storage/emulated/0/login.txt", "intent://login#Intent;end", "neteasemail://login", "http://localhost:0/?ST=CN-abc",
        "https://account.battlenet.com.cn/login\n", "not a url", "",
    )

    // ---- the code as it was before China (BrowserAuthUrl / BgsClient at int/1587), for the byte-for-byte comparison
    private object Before {
        private val navigationDomains = listOf("battle.net", "blizzard.com", "battlenet.com.cn", "blizzard.cn")
        fun isInitialUrl(value: String) = httpsHost(value)?.let { belongsTo(it, "battle.net") } == true
        fun isNavigationUrl(value: String) = httpsHost(value)?.let { host -> navigationDomains.any { belongsTo(host, it) } } == true
        fun isTrustedSignInUrl(url: String): Boolean = try {
            val parsed = URI(url)
            val host = parsed.host?.lowercase(Locale.ROOT)
            parsed.scheme == "https" && parsed.rawUserInfo == null && parsed.port in listOf(-1, 443) &&
                host != null && (host == "battle.net" || host.endsWith(".battle.net")) && parsed.rawFragment == null
        } catch (_: Exception) {
            false
        }
        private fun httpsHost(value: String): String? {
            if (value.length > 16_384 || value.any { it.code <= 32 || it.code >= 127 }) return null
            val uri = try { URI(value).takeUnless { it.isOpaque } } catch (_: Exception) { null } ?: return null
            if (!uri.scheme.equals("https", ignoreCase = true) || uri.rawUserInfo != null || uri.port !in listOf(-1, 443)) return null
            return uri.host?.lowercase(Locale.ROOT)
        }
        private fun belongsTo(host: String, domain: String) = host == domain || host.endsWith(".$domain")
    }

    @Test fun everyOtherRegionIsAsBeforeButChinaOnly() {
        for (u in corpus) {
            assertEquals(u, Before.isInitialUrl(u), BrowserAuthUrl.isInitialUrl(u))
            assertEquals(u, Before.isInitialUrl(u), BrowserAuthUrl.isInitialUrl(u, china = false))
            // "China only": as before, less anything under battlenet.com.cn / blizzard.cn
            val host = BrowserAuthUrl.hostOf(u)
            val china = host != null && listOf("battlenet.com.cn", "blizzard.cn").any { host == it || host.endsWith(".$it") }
            assertEquals(u, Before.isNavigationUrl(u) && !china, BrowserAuthUrl.isNavigationUrl(u))
            assertEquals(u, Before.isNavigationUrl(u) && !china, BrowserAuthUrl.isNavigationUrl(u, china = false))
            assertEquals(u, Before.isTrustedSignInUrl(u), BgsClient.isTrustedSignInUrl(u))
            assertEquals(u, Before.isTrustedSignInUrl(u), BgsClient.isTrustedSignInUrl(u, china = false))
        }
        // the timeouts and the words, as before
        assertEquals(10 * 60_000L, BattleNetBrowserLogin.attemptMs(false))
        assertEquals(15 * 60_000L, BattleNetBrowserLogin.pageMs(false))
        assertEquals(BattleNetBrowserLogin.TIMED_OUT, BattleNetBrowserLogin.timedOut(false))
        assertEquals("Battle.net rejected the sign-in (status 14400).",
            BattleNetBrowserLogin.bgsFailure(false, BgsException("Battle.net rejected the sign-in (status 14400).", 14400)))
        assertEquals("x", BattleNetBrowserLogin.bgsFailure(false, BgsException("x")))
    }

    @Test fun chinaHostsAreRejectedWhenChinaIsNotTheRegion() {
        // US / EU / KR / TW: no China or NetEase page at all (the inherited battlenet.com.cn / blizzard.cn included)
        val chinaOnly = listOf("https://oauth.g.mkey.163.com/oauth/oauth_page", "https://oauth.g.mkey.163.com/oauth-front/",
            "https://account.battlenet.com.cn/login/zh/?app=wow", "https://account.battlenet.com.cn/login/signin/ntes")
        for (u in chinaOnly) {
            assertFalse(u, BrowserAuthUrl.isNavigationUrl(u))
            assertTrue(u, BrowserAuthUrl.isNavigationUrl(u, china = true))
        }
        listOf("https://www.battlenet.com.cn/", "https://wow.blizzard.cn/account-link/", "https://blizzard.cn/", "https://battlenet.com.cn/",
            "https://reg.163.com/", "https://dl.reg.163.com/webzj/x").forEach {
            assertFalse(it, BrowserAuthUrl.isNavigationUrl(it))
            assertFalse(it, BrowserAuthUrl.isInitialUrl(it))
            assertFalse(it, BgsClient.isTrustedSignInUrl(it))
        }
        val challenge = "https://account.battlenet.com.cn/login/zh/?app=wow"
        assertFalse("a China challenge is no other region's", BrowserAuthUrl.isInitialUrl(challenge))
        assertFalse(BgsClient.isTrustedSignInUrl(challenge))
        assertTrue(BrowserAuthUrl.isInitialUrl(challenge, china = true))
        assertTrue(BgsClient.isTrustedSignInUrl(challenge, china = true))
        // Battle.net China's BGS host only for China, and only it for China
        assertThrows(IllegalArgumentException::class.java) { BgsClient(ChinaSignIn.BGS_HOST) }
        assertThrows(IllegalArgumentException::class.java) { BgsClient("us.actual.battle.net", china = true) }
        assertThrows(IllegalArgumentException::class.java) { BgsClient("cn.actual.battlenet.com.cn.evil.example", china = true) }
        BgsClient(ChinaSignIn.BGS_HOST, platform = "WinA", china = true).close()
        BgsClient("eu.actual.battle.net", platform = "WinA").close()
    }

    @Test fun chinaIsExactHostsHttpsOnly() {
        val accepted = setOf("https://account.battlenet.com.cn/login/zh/?app=wow", "https://ACCOUNT.battlenet.com.cn/login")
        for (u in corpus) {
            assertEquals(u, u in accepted, BrowserAuthUrl.isInitialUrl(u, china = true))
            assertEquals(u, u in accepted, BgsClient.isTrustedSignInUrl(u, china = true))
        }
        // the navigation list for China: exactly the listed hosts, nothing else (no battle.net, no subdomain, no lookalike)
        assertEquals(setOf("account.battlenet.com.cn", "oauth.g.mkey.163.com"), ChinaSignIn.PAGE_HOSTS)
        for (u in corpus) {
            val host = BrowserAuthUrl.hostOf(u)
            assertEquals(u, host in ChinaSignIn.PAGE_HOSTS, BrowserAuthUrl.isNavigationUrl(u, china = true))
        }
        assertFalse(BrowserAuthUrl.isNavigationUrl("https://eu.battle.net/login", china = true))
        listOf("https://x.oauth.g.mkey.163.com/", "https://g.mkey.163.com/", "https://oauth.g.mkey.163.com.evil.example/",
            "http://oauth.g.mkey.163.com/", "https://oauth.g.mkey.163.com:8443/", "https://mpay-oauth.h5.163.com/",
            "https://reg.163.com/", "https://mail.163.com/", "https://reg.126.com/", "https://passport.netease.com/").forEach {
            assertFalse(it, BrowserAuthUrl.isNavigationUrl(it, china = true))
        }
        // a China challenge from the global list is refused too: China's attempt takes its own host only
        assertFalse(BrowserAuthUrl.isInitialUrl("https://eu.battle.net/login", china = true))
        assertFalse(BgsClient.isTrustedSignInUrl("https://account.battlenet.com.cn/login#x", china = true))
        // every listed host is a plain lowercase name
        (ChinaSignIn.PAGE_HOSTS + ChinaSignIn.BGS_HOST).forEach { assertTrue(it, it.matches(Regex("[a-z0-9.-]+")) && !it.endsWith(".")) }
    }

    @Test fun theTicketCallbackIsTheSameForChina() {
        // the same http://localhost:0/?ST= contract for every region (BrowserAuthUrl.ticket takes no region)
        assertEquals("CN-ABC-123", BrowserAuthUrl.ticket("http://localhost:0/?ST=CN-ABC-123&flowTrackingId=0f8b")?.decodeToString())
        assertNull(BrowserAuthUrl.ticket("https://account.battlenet.com.cn/?ST=CN-ABC-123"))
        assertNull(BrowserAuthUrl.ticket("http://localhost:0/?ST=CN-1&ST=CN-2"))
        // the callback is never "navigable": it is captured, never requested
        assertFalse(BrowserAuthUrl.isNavigationUrl("http://localhost:0/?ST=CN-ABC-123", china = true))
    }

    @Test fun anUnlistedHostIsNamedWithNothingElseOfItsAddress() {
        val secret = "https://login.example.cn/path/secret-path?ticket=SECRET-TICKET&qr=SECRET-QR#frag"
        val words = ChinaSignIn.unsupportedHost(BrowserAuthUrl.hostOf(secret))
        assertEquals("China (mainland) sign-in tried to open login.example.cn. Cancel and report this address.", words)
        listOf("secret", "SECRET", "ticket", "qr", "frag", "/").forEach { assertFalse(it, words.contains(it)) }
        // not https: nothing of it at all
        assertEquals("China (mainland) sign-in tried to open an unsupported address. Cancel and report this address.",
            ChinaSignIn.unsupportedHost(BrowserAuthUrl.hostOf("http://login.example.cn/?ticket=SECRET")))
    }

    @Test fun aLinkToAnotherAppStaysOnTheChinaPage() {
        listOf("neteasemail://login", "intent://login#Intent;scheme=x;end", "weixin://dl", "alipays://platformapi").forEach {
            assertTrue(it, ChinaSignIn.isAppLink(it))
        }
        listOf("https://oauth.g.mkey.163.com/", "http://localhost:0/?ST=x", "about:blank", "data:text/html,x", "javascript:alert(1)",
            "file:///sdcard/x", "content://x", "blob:https://x", "", "no scheme", "://x").forEach {
            assertFalse(it, ChinaSignIn.isAppLink(it))
        }
    }

    @Test fun chinaGetsItsThirtyMinutesAndItsOwnWords() {
        assertEquals(30 * 60_000L, BattleNetBrowserLogin.pageMs(true))
        assertEquals(35 * 60_000L, BattleNetBrowserLogin.attemptMs(true))
        assertTrue("the page's window ends inside the attempt", BattleNetBrowserLogin.pageMs(true) < BattleNetBrowserLogin.attemptMs(true))
        assertEquals(ChinaSignIn.TIMED_OUT, BattleNetBrowserLogin.timedOut(true))
        assertEquals("Battle.net China rejected the sign-in (status 14400). Check that the account is a China (mainland) one.",
            BattleNetBrowserLogin.bgsFailure(true, BgsException("Battle.net rejected the sign-in (status 14400).", 14400)))
        // 33 ("not this build yet") and a refusal without a status keep their own words
        assertEquals("not yet", BattleNetBrowserLogin.bgsFailure(true, BgsException("not yet", 33)))
        assertEquals("x", BattleNetBrowserLogin.bgsFailure(true, BgsException("x")))
    }

    @Test fun theHelperWaitsLongerThanChinasAttempt() {
        // tools/wow-session-bridge/bridge.c's socket timeout must outlast every attempt (China's 35 minutes)
        val bridge = java.io.File("../tools/wow-session-bridge/bridge.c").takeIf { it.isFile } ?: java.io.File("tools/wow-session-bridge/bridge.c")
        val minutes = Regex("""DWORD timeout = (\d+) \* 60 \* 1000;""").find(bridge.readText())!!.groupValues[1].toLong()
        assertTrue(minutes * 60_000L > BattleNetBrowserLogin.attemptMs(true))
        assertTrue(minutes * 60_000L > BattleNetBrowserLogin.attemptMs(false))
    }

    @Test fun chinaConnectFailureSaysBattleNetChinaWasNotReached() {
        val china = assertThrows(BgsException::class.java) {
            BattleNetBrowserLogin.connect(BgsClient(FailingTransport(), china = true), china = true)
        }
        assertEquals(ChinaSignIn.UNREACHABLE, china.message)
        val other = assertThrows(BgsException::class.java) { BattleNetBrowserLogin.connect(BgsClient(FailingTransport()), china = false) }
        assertFalse(other.message == ChinaSignIn.UNREACHABLE)
    }

    @Test fun chinaAsksForTheSignInPageInChinese() {
        val url = "https://account.battlenet.com.cn/login/zh/?app=wow"
        for (china in listOf(true, false)) {
            val transport = ReplyTransport(connectReply() + challenge(if (china) url else "https://eu.battle.net/login/en/") + logonReply())
            BgsClient(transport, platform = "WinA", china = china).use { client ->
                client.connect()
                client.webChallenge("{\"RGKY\":1}".toByteArray(), 70938)
            }
            val sent = transport.output.toByteArray().toString(Charsets.ISO_8859_1)
            assertEquals(china, sent.contains("zhCN"))
            assertEquals(!china, sent.contains("enUS"))
        }
        // China's client refuses a global challenge address, every other region a China one
        val t = ReplyTransport(connectReply() + challenge("https://eu.battle.net/login/en/") + logonReply())
        BgsClient(t, china = true).use { c ->
            c.connect()
            assertThrows(BgsException::class.java) { c.webChallenge("{\"RGKY\":1}".toByteArray(), 70938) }
        }
        val u = ReplyTransport(connectReply() + challenge(url) + logonReply())
        BgsClient(u).use { c ->
            c.connect()
            assertThrows(BgsException::class.java) { c.webChallenge("{\"RGKY\":1}".toByteArray(), 70938) }
        }
    }

    // ---- helpers (the BGS framing as BgsClientTest writes it)

    private class FailingTransport : BgsTransport {
        override val input = ByteArrayInputStream(ByteArray(0))
        override val output = ByteArrayOutputStream()
        override fun connect() = throw IOException("unreachable")
        override fun setReadTimeout(milliseconds: Int) {}
        override fun close() {}
    }

    private class ReplyTransport(bytes: ByteArray) : BgsTransport {
        override val input = ByteArrayInputStream(bytes)
        override val output = ByteArrayOutputStream()
        override fun connect() {}
        override fun setReadTimeout(milliseconds: Int) {}
        override fun close() {}
    }

    private fun prefix(size: Int) = byteArrayOf((size ushr 8).toByte(), size.toByte())
    private fun frame(header: ByteArray, body: ByteArray): ByteArray {
        val sized = header + BgsProtocol.integer(5, body.size.toLong())
        return prefix(sized.size) + sized + body
    }
    private fun connectReply() = frame(BgsProtocol.integer(1, 254) + BgsProtocol.integer(2, 0) + BgsProtocol.integer(3, 1) +
        BgsProtocol.integer(6, 0) + BgsProtocol.fixed32(11, 0), BgsProtocol.bytes(9, byteArrayOf(8, 7)))
    private fun logonReply() = frame(BgsProtocol.integer(1, 254) + BgsProtocol.integer(2, 0) + BgsProtocol.integer(3, 2) +
        BgsProtocol.integer(6, 0) + BgsProtocol.fixed32(11, 0), byteArrayOf())
    private fun challenge(url: String) = frame(BgsProtocol.integer(1, 0) + BgsProtocol.integer(2, 4) +
        BgsProtocol.fixed32(11, BgsClient.AUTHENTICATION_LISTENER), BgsProtocol.text(2, "web_auth_url") + BgsProtocol.text(3, url))
}

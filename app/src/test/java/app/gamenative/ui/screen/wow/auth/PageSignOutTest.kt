package app.gamenative.ui.screen.wow.auth

import android.app.Application
import android.webkit.CookieManager
import com.jrees.wowcompanion.BattleNetPageSignOut
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * Sign out of Blizzard's page (upstream 52e95c3): its domains are the page's own allow-list (BrowserAuthUrl), and a run expires the
 * sign-in hosts' cookies while another site's stay.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PageSignOutTest {
    @Test fun theSignOutDomainsAreThePagesAllowList() {
        // feat/cn-region (6f7c6d9c3, "China's pages are China's only"): the global page allows battle.net / blizzard.com only; the
        // China domains (battlenet.com.cn, blizzard.cn) are signed out of too, and every host a China page may show is one of them
        val global = BattleNetPageSignOut.BLIZZARD_DOMAINS.filter { !it.endsWith(".cn") }
        assertTrue(global == listOf("battle.net", "blizzard.com"))
        global.forEach { d ->
            assertTrue(d, BrowserAuthUrl.isNavigationUrl("https://$d/login"))
            assertTrue(d, BrowserAuthUrl.isNavigationUrl("https://account.$d/login"))
        }
        BattleNetPageSignOut.BLIZZARD_DOMAINS.filter { it.endsWith(".cn") }.forEach { d ->
            assertFalse("China's only: $d", BrowserAuthUrl.isNavigationUrl("https://account.$d/login"))
        }
        BattleNetPageSignOut.HOSTS.filter { h -> global.any { h == it || h.endsWith(".$it") } }
            .forEach { assertTrue(it, BrowserAuthUrl.isNavigationUrl("https://$it/")) }
        ChinaSignIn.PAGE_HOSTS.forEach { h ->
            assertTrue(h, BrowserAuthUrl.isNavigationUrl("https://$h/", china = true))
            assertTrue("signed out of: $h", BattleNetPageSignOut.isSignInHost(h))
        }
        listOf("github.com", "evilbattle.net", "battle.net.evil.example").forEach { h ->
            assertFalse(BrowserAuthUrl.isNavigationUrl("https://$h/"))
            assertFalse(BattleNetPageSignOut.isSignInHost(h))
        }
    }

    @Test fun theSignInCookiesGoAndAnotherSitesStay() {
        val cm = CookieManager.getInstance()
        cm.setCookie("https://eu.actual.battle.net/", "BA-tassadar=secret; Path=/")
        cm.setCookie("https://account.blizzard.com/", "web.id=1; Path=/")
        cm.setCookie("https://github.com/", "user_session=keep; Path=/")
        // the cookies' part comes back at once (the storage's part follows in the callback, on a device)
        val result: BattleNetPageSignOut.Result? = BattleNetPageSignOut.run()
        ShadowLooper.idleMainLooper()
        assertNotNull(result)
        assertNull(result!!.failed)
        assertTrue(result.line(), result.cookies >= 2)
        // (Robolectric's cookie jar does not apply Domain / Max-Age as Chromium does: the expiry lines are checked in
        // BattleNetPageSignOutTest; here, that a run reaches the sign-in hosts and leaves another site's cookie alone)
        assertTrue(cm.getCookie("https://github.com/").orEmpty().contains("user_session=keep"))
        // counts only: never a cookie's name or value in the log line
        assertFalse(result.line().contains("tassadar") || result.line().contains("secret"))
    }
}

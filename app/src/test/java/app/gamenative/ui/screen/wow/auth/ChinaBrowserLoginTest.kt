package app.gamenative.ui.screen.wow.auth

import android.app.Application
import android.content.Context
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.WebView
import com.jrees.wowcompanion.BrowserLogin
import com.jrees.wowcompanion.GameRegion
import com.jrees.wowcompanion.Settings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * CHINA (MAINLAND), OPT-IN (the user's pick 2026-12-05), off-device: picking China is the only way in (never a guess), it brings
 * browser login with it and the start follows it even with the setting turned off, the BGS host per region (every other region as
 * before), and China's page: its own challenge host only, the camera (any permission) denied, no chrome client elsewhere.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ChinaBrowserLoginTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private fun forgetRegion() = app.getSharedPreferences("dsf_region", Context.MODE_PRIVATE).edit().clear().commit()

    @Before fun reset() {
        BattleNetBrowserLogin.cancel(); Settings.init(app); Settings.browserLogin = false; BrowserLogin.forgetLaunchForTest(); forgetRegion()
    }
    @After fun done() { BattleNetBrowserLogin.cancel(); Settings.browserLogin = false; BrowserLogin.forgetLaunchForTest(); forgetRegion() }

    @Test fun chinaIsAPickNeverAGuess() {
        assertEquals("us", GameRegion.guess("CN"))
        assertFalse(BattleNetBrowserLogin.chinaChosen(app))
        assertFalse(BattleNetBrowserLogin.enabled(app))
        GameRegion.choose(app, "cn", GameRegion.BY_MENU)
        assertTrue(BattleNetBrowserLogin.chinaChosen(app))
        assertTrue("picking China turns browser login on with it", Settings.browserLogin)
        // the player turns the setting off: China still signs in on NetEase's page (its only way in)
        Settings.browserLogin = false
        assertTrue(BattleNetBrowserLogin.enabled(app))
        assertTrue(BattleNetBrowserLogin.beginRun(app, seeding = false))
        assertFalse("never for the seeding run", BattleNetBrowserLogin.beginRun(app, seeding = true))
    }

    @Test fun everyOtherRegionLeavesBrowserLoginAlone() {
        for (code in listOf("us", "eu", "kr", "tw")) {
            Settings.browserLogin = false
            GameRegion.choose(app, code, GameRegion.BY_MENU)
            assertFalse(code, Settings.browserLogin)
            assertFalse(code, BattleNetBrowserLogin.enabled(app))
            assertFalse(code, BattleNetBrowserLogin.beginRun(app, seeding = false))
            Settings.browserLogin = true
            assertTrue(code, BattleNetBrowserLogin.enabled(app))
        }
    }

    @Test fun theBgsHostPerRegion() {
        assertEquals("us.actual.battle.net", BattleNetBrowserLogin.bgsHost("us"))
        assertEquals("eu.actual.battle.net", BattleNetBrowserLogin.bgsHost("eu"))
        assertEquals("kr.actual.battle.net", BattleNetBrowserLogin.bgsHost("kr"))
        assertEquals("Taiwan through Korea, as before (063ce8d7d)", "kr.actual.battle.net", BattleNetBrowserLogin.bgsHost("tw"))
        assertEquals("cn.actual.battlenet.com.cn", BattleNetBrowserLogin.bgsHost("cn"))
        assertEquals("cn.actual.battlenet.com.cn", BattleNetBrowserLogin.bgsHost("CN"))
    }

    @Test fun eachPageTakesOnlyItsRegionsChallenge() {
        fun error(url: String, china: Boolean): String? {
            var e: String? = null
            val page = BattleNetSignInPage(app, url, {}, {}, { e = it }, china)
            ShadowLooper.idleMainLooper()
            page.destroy()
            return e
        }
        val refused = "Battle.net returned an unsupported sign-in address."
        assertEquals(refused, error("https://account.battlenet.com.cn/login/zh/?app=wow", china = false))
        assertEquals(refused, error("https://eu.battle.net/login/en/", china = true))
        assertEquals(refused, error("https://reg.163.com/", china = true))
        assertNull(error("https://account.battlenet.com.cn/login/zh/?app=wow", china = true))
        assertNull(error("https://eu.battle.net/login/en/", china = false))
    }

    @Test fun chinasPageDeniesTheCameraAndEveryOtherPermission() {
        val page = BattleNetSignInPage(app, "https://account.battlenet.com.cn/login/zh/?app=wow", {}, {}, {}, china = true)
        val web = webView(page)
        assertNotNull(web)
        val chrome = web!!.webChromeClient
        assertNotNull(chrome)
        val request = Request(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE, PermissionRequest.RESOURCE_AUDIO_CAPTURE))
        chrome!!.onPermissionRequest(request)
        assertTrue(request.denied)
        assertFalse(request.granted)
        page.destroy()
        // every other region: no chrome client at all, as before (a WebView without one denies every permission)
        val other = BattleNetSignInPage(app, "https://eu.battle.net/login/en/", {}, {}, {})
        assertNull(webView(other)?.webChromeClient)
        other.destroy()
    }

    private class Request(private val wanted: Array<String>) : PermissionRequest() {
        var granted = false
        var denied = false
        override fun getOrigin(): Uri = Uri.parse("https://account.battlenet.com.cn")
        override fun getResources(): Array<String> = wanted
        override fun grant(resources: Array<String>) { granted = true }
        override fun deny() { denied = true }
    }

    private fun webView(v: View): WebView? {
        if (v is WebView) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) webView(v.getChildAt(i))?.let { return it }
        return null
    }
}

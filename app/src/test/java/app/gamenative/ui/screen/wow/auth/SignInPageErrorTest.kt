package app.gamenative.ui.screen.wow.auth

import android.app.Application
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

/**
 * Upstream b14fa18 (v2.4.7, PR 112): the sign-in page's callback (http://localhost:0/?ST=...) reported as a failed main-frame load
 * still signs in, through the same strict ticket check; any other failed load is an error named by its code, never by its URL.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SignInPageErrorTest {
    private val app get() = RuntimeEnvironment.getApplication()

    // ---- the words (pure)

    @Test fun aChromiumErrorNameAndItsCodeAreNamed() {
        assertEquals("The sign-in page could not load (net::ERR_NAME_NOT_RESOLVED, code -2). Check your connection and try again.",
            SignInPageErrors.loadFailed(-2, "net::ERR_NAME_NOT_RESOLVED"))
    }

    @Test fun aDescriptionThatIsNotChromiumsOwnWordIsNeverShown() {
        listOf("http://localhost:0/?ST=SECRET", "net::ERR_X https://eu.battle.net/login?ST=1", "", null, "net::ERR_" + "A".repeat(65))
            .forEach { d ->
                val words = SignInPageErrors.loadFailed(-6, d)
                assertEquals("The sign-in page could not load (code -6). Check your connection and try again.", words)
                assertFalse(words.contains("SECRET") || words.contains("http"))
            }
    }

    @Test fun anHttpErrorIsItsStatus() {
        assertEquals("Battle.net could not complete this sign-in page (HTTP 503). Try again later.", SignInPageErrors.httpFailed(503))
    }

    // ---- the page's handlers

    private class Run(val page: BattleNetSignInPage, val view: WebView) {
        var ticket: ByteArray? = null
        var error: String? = null
    }

    private fun page(): Run {
        lateinit var run: Run
        val page = BattleNetSignInPage(app, "https://eu.battle.net/login/en/?app=wow", { run.ticket = it }, {}, { run.error = it })
        run = Run(page, findWebView(page)!!)
        return run
    }

    private fun findWebView(v: View): WebView? = when (v) {
        is WebView -> v
        is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findWebView(v.getChildAt(it)) }
        else -> null
    }

    private fun mainFrame(url: String): WebResourceRequest = mock {
        on { isForMainFrame } doReturn true
        on { this.url } doReturn Uri.parse(url)
    }

    private fun error(code: Int, description: String): WebResourceError = mock {
        on { errorCode } doReturn code
        on { this.description } doReturn description
    }

    @Test fun theCallbackReportedAsAFailedLoadStillSignsIn() {
        val r = page()
        r.view.webViewClient.onReceivedError(r.view, mainFrame("http://localhost:0/?ST=EU-ABC123&flowTrackingId=x"),
            error(-6, "net::ERR_CONNECTION_REFUSED"))
        assertArrayEquals("EU-ABC123".toByteArray(), r.ticket)
        assertNull(r.error)
        r.page.destroy()
    }

    @Test fun theCallbackReportedAsAnHttpErrorStillSignsIn() {
        val r = page()
        r.view.webViewClient.onReceivedHttpError(r.view, mainFrame("http://localhost:0/?ST=EU-ABC123"),
            WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0))))
        assertArrayEquals("EU-ABC123".toByteArray(), r.ticket)
        assertNull(r.error)
        r.page.destroy()
    }

    @Test fun aLookalikeCallbackIsAnErrorWithoutItsAddress() {
        listOf("http://localhost:0/?ST=A&ST=B", "http://localhost:1/?ST=A", "http://evil.example/?ST=A", "https://localhost:0/?ST=A")
            .forEach { url ->
                val r = page()
                r.view.webViewClient.onReceivedError(r.view, mainFrame(url), error(-2, "net::ERR_NAME_NOT_RESOLVED"))
                assertNull(url, r.ticket)
                assertEquals("The sign-in page could not load (net::ERR_NAME_NOT_RESOLVED, code -2). Check your connection and try again.",
                    r.error)
                assertFalse(r.error!!.contains("ST="))
                r.page.destroy()
            }
    }

    @Test fun aSubframeErrorChangesNothing() {
        val r = page()
        val sub: WebResourceRequest = mock {
            on { isForMainFrame } doReturn false
            on { url } doReturn Uri.parse("http://localhost:0/?ST=EU-ABC123")
        }
        r.view.webViewClient.onReceivedError(r.view, sub, error(-2, "net::ERR_NAME_NOT_RESOLVED"))
        assertNull(r.ticket)
        assertNull(r.error)
        r.page.destroy()
    }

    @Test fun anHttpErrorOnTheSignInPageNamesItsStatus() {
        val r = page()
        r.view.webViewClient.onReceivedHttpError(r.view, mainFrame("https://eu.battle.net/login/en/"),
            WebResourceResponse("text/html", "UTF-8", 502, "Bad Gateway", emptyMap(), ByteArrayInputStream(ByteArray(0))))
        assertNull(r.ticket)
        assertTrue(r.error!!.contains("HTTP 502"))
        r.page.destroy()
    }
}

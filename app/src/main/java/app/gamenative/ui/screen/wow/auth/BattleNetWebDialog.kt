package app.gamenative.ui.screen.wow.auth

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.http.SslError
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shows Battle.net's own page and reads only its final navigation address.
 * The ST redirect contract follows Scuffle's MIT-licensed browser login implementation.
 *
 * Ported from upstream's BattleNetWebDialog (jaredgei/wow-forever-android v2.4.5, Demineo04, GPL-3.0) with its WebView rules unchanged:
 * the host allow-list ([BrowserAuthUrl]), the http://localhost:0/?ST= callback captured and never requested, TLS errors refused,
 * no file/content access, no form data saved, no popups. DS FOREVER: a plain View (not a Compose Dialog), so the same page goes on the
 * Thor's BOTTOM screen (DsForeverScreen.browserPage: its window, its touch and keyboard) or, without a second screen, in the
 * fallback dialog on the game's screen ([BattleNetBrowserLoginHost]). The bar shows the site's origin only (never a path or query).
 * CHINA (MAINLAND), OPT-IN ([china], ChinaSignIn): its exact hosts only, and only on its page, third-party cookies for Battle.net China's hand-over
 * to NetEase, a link to another app stays on the page, and the page's camera / microphone / other permission requests are DENIED in
 * so many words (a CN fork granted the camera; every other region's page has no chrome client, which denies them all the same).
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor") // Battle.net's sign-in page requires JavaScript.
internal class BattleNetSignInPage(
    context: Context,
    url: String,
    private val onTicket: (ByteArray) -> Unit,
    private val onCancel: () -> Unit,
    private val onError: (String) -> Unit,
    private val china: Boolean = false,
) : FrameLayout(context) {
    private val completed = AtomicBoolean(false)
    private val origin = TextView(context)
    private var webView: WebView? = null

    init {
        setBackgroundColor(Color.BLACK)
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        column.addView(bar(context, origin, CANCEL) { cancel() })
        origin.text = BrowserAuthUrl.displayOrigin(url) ?: "Battle.net"
        if (!BrowserAuthUrl.isInitialUrl(url, china)) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (completed.compareAndSet(false, true)) onError("Battle.net returned an unsupported sign-in address.")
            }
        } else {
            val view = WebView(context).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    @Suppress("DEPRECATION")
                    allowFileAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    allowUniversalAccessFromFileURLs = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    setSupportMultipleWindows(false)
                    javaScriptCanOpenWindowsAutomatically = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    @Suppress("DEPRECATION")
                    saveFormData = false
                }
                isFocusable = true
                isFocusableInTouchMode = true
                webViewClient = Client()
                if (china) {
                    // NO CAMERA, NO MICROPHONE (the user, 2026-12-05): no permission request of the page is ever granted
                    webChromeClient = ChinaChrome()
                    // Battle.net China's page hands over to NetEase's sign-in on another site (YipShuKim 99186331)
                    android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                }
                loadUrl(url)
            }
            webView = view
            column.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        addView(column, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /**
     * China's page only: every permission request denied; the page's alert() words go on the top bar (NetEase reports a wrong code
     * that way), its confirm() / prompt() answered Cancel - no dialog window is ever made from the bottom screen's view
     */
    private inner class ChinaChrome : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest) = request.deny()
        override fun onJsAlert(view: WebView, url: String?, message: String?, result: android.webkit.JsResult): Boolean {
            message?.trim()?.takeIf { it.isNotEmpty() }?.let { origin.text = it.take(200) }
            result.confirm()
            return true
        }
        override fun onJsConfirm(view: WebView, url: String?, message: String?, result: android.webkit.JsResult): Boolean {
            result.cancel()
            return true
        }
        override fun onJsPrompt(view: WebView, url: String?, message: String?, defaultValue: String?, result: android.webkit.JsPromptResult): Boolean {
            result.cancel()
            return true
        }
    }

    private inner class Client : WebViewClient() {
        private fun fail(view: WebView, message: String) {
            view.stopLoading()
            if (completed.compareAndSet(false, true)) onError(message)
        }

        /** The error callbacks' ticket hand-over when [address] is the sign-in callback (the same strict check and hand-over as
         *  [navigate]'s). Returns whether it was. */
        private fun takeTicket(view: WebView, address: String): Boolean {
            val ticket = BrowserAuthUrl.ticket(address) ?: return false
            view.stopLoading()
            if (completed.compareAndSet(false, true)) onTicket(ticket) else ticket.fill(0)
            return true
        }

        private fun navigate(view: WebView, address: String): Boolean {
            if (completed.get()) return true
            val ticket = BrowserAuthUrl.ticket(address)
            if (ticket != null) {
                view.stopLoading()
                if (completed.compareAndSet(false, true)) onTicket(ticket) else ticket.fill(0)
                return true
            }
            if (!BrowserAuthUrl.isNavigationUrl(address, china)) {
                // China: a link to another app goes nowhere and the page stays; a host not listed is named (the host only)
                if (china && ChinaSignIn.isAppLink(address)) { origin.text = com.jrees.wowcompanion.Tr.t(ChinaSignIn.APP_LINK); return true }
                fail(view, if (china) ChinaSignIn.unsupportedHost(BrowserAuthUrl.hostOf(address))
                    else "Sign-in tried to open an unsupported address. Cancel and try again.")
                return true
            }
            origin.text = BrowserAuthUrl.displayOrigin(address) ?: "Battle.net"
            return false
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return !request.url.scheme.equals("https", ignoreCase = true)
            return navigate(view, request.url.toString())
        }

        override fun onPageStarted(view: WebView, address: String, favicon: Bitmap?) {
            // Covers navigations for which WebView does not invoke shouldOverrideUrlLoading (e.g. POST).
            navigate(view, address)
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            if (request.isForMainFrame && !BrowserAuthUrl.isNavigationUrl(request.url.toString(), china)) {
                // No network request is made to the localhost callback or another unapproved origin.
                return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
            }
            return null
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            fail(view, "The sign-in page's secure connection could not be verified.")
        }

        // Upstream b14fa18 (v2.4.7, PR 112): Chromium can report the callback (http://localhost:0/?ST=...) as a failed main-frame load
        // instead of handing it to shouldOverrideUrlLoading, so a valid sign-in was lost to the error path. Both error handlers offer
        // the failing address to the same strict ticket check first; only then is it an error, named by its code (never the URL).
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame || completed.get()) return
            if (takeTicket(view, request.url.toString())) return
            fail(view, SignInPageErrors.loadFailed(error.errorCode, error.description))
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
            if (!request.isForMainFrame || completed.get()) return
            if (takeTicket(view, request.url.toString())) return
            fail(view, SignInPageErrors.httpFailed(errorResponse.statusCode))
        }
    }

    /** the player's Cancel (once) */
    fun cancel() {
        if (completed.compareAndSet(false, true)) {
            webView?.stopLoading()
            onCancel()
        }
    }

    /** the page is gone for good: the WebView and everything it loaded */
    fun destroy() {
        completed.set(true)
        webView?.let { v ->
            v.stopLoading()
            v.webViewClient = WebViewClient()
            (v.parent as? ViewGroup)?.removeView(v)
            v.removeAllViews()
            v.destroy()
        }
        webView = null
    }

    companion object {
        const val CANCEL = "Cancel"
        const val CLOSE = "Close"

        /** the page's top bar: [label] (the origin, or the title), one button */
        internal fun bar(context: Context, label: TextView, button: String, onPress: () -> Unit): View {
            val d = context.resources.displayMetrics.density
            return LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.rgb(24, 24, 28))
                setPadding((16 * d).toInt(), (6 * d).toInt(), (8 * d).toInt(), (6 * d).toInt())
                label.setTextColor(Color.WHITE)
                label.textSize = 16f
                label.isSingleLine = true
                addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(Button(context).apply {
                    text = com.jrees.wowcompanion.Tr.t(button)
                    isAllCaps = false
                    // touch only: never takes the focus from the page's fields
                    isFocusable = false
                    setOnClickListener { onPress() }
                })
            }
        }
    }
}

/** Browser login's status on the same screen as its page: waiting, or what stopped it, and one button (Cancel / Close) */
@SuppressLint("ViewConstructor")
internal class BattleNetStatusPage(context: Context, text: String, failed: Boolean, onPress: () -> Unit) : FrameLayout(context) {
    init {
        setBackgroundColor(Color.BLACK)
        val tr = { s: String -> com.jrees.wowcompanion.Tr.t(s) }
        val d = context.resources.displayMetrics.density
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        column.addView(BattleNetSignInPage.bar(context, TextView(context).apply { this.text = tr(BattleNetBrowserLogin.TITLE) },
            if (failed) BattleNetSignInPage.CLOSE else BattleNetSignInPage.CANCEL, onPress))
        column.addView(TextView(context).apply {
            this.text = tr(text)
            setTextColor(Color.WHITE)
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding((24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt())
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(column, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
}

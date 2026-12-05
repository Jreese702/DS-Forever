package app.gamenative.ui.screen.wow.auth

/**
 * CHINA (MAINLAND) BROWSER LOGIN, OPT-IN (the user's pick 2026-12-05, "Build it now"; GameRegion.CHINA). NetEase runs Blizzard's
 * mainland China realms: the game account signs in on Battle.net China's page, which hands over to NetEase's account sign-in, and comes
 * back to the same http://localhost:0/?ST= callback as every other region ([BrowserAuthUrl.ticket], unchanged).
 *
 * Found in the CN forks of WoW Forever for Android (GPL-3.0): YipShuKim/wow-forever-android 99186331 (its CN patch: the BGS host
 * cn.actual.battlenet.com.cn, zhCN for the challenge, a 30-minute sign-in window, third-party cookies for the cross-site hand-over)
 * and Shujianwuyong/wow-forever-android c564e736 / 4e4ad164 / 13b5ef1a (the same BGS host). DS FOREVER differs on purpose:
 *  - EXACT hosts, https only, and ONLY while China is the region ([BrowserAuthUrl] takes `china`); the forks allowed whole domains
 *    (*.battlenet.com.cn, *.blizzard.cn, *.163.com, *.126.com, *.yeah.net, *.netease.com) for every region;
 *  - NO CAMERA: Yip's fork granted the page's camera request for NetEase's scan-to-sign-in. DS Forever has no CAMERA permission and the
 *    page's permission requests are always denied (BattleNetSignInPage); the player signs in with the page's own camera-free ways
 *    (NetEase account and password or a text-message code; a QR code the PAGE shows is scanned by the player's phone, never by this
 *    device). Real-name verification and anti-addiction prompts are NetEase's, on its own pages: they are simply shown;
 *  - a host the page tries that is not listed stops the attempt with that HOST named (never a path or query), so a China tester can
 *    report it; nothing else of an address is ever shown or logged.
 * The hosts below are all a China sign-in may reach in the main frame; the page's own scripts, styles and frames load as for every
 * region (https only).
 */
internal object ChinaSignIn {
    /** Battle.net China's BGS server (port 1119, TLS checked against this name): the CN forks' host; it resolves (checked 2026-12-05) */
    const val BGS_HOST = "cn.actual.battlenet.com.cn"

    /**
     * the sign-in page the BGS challenge may name: Battle.net China's account site, which serves the page with NetEase's "sign in or
     * register" button (fetched 2026-12-05: https://account.battlenet.com.cn/login/zh/?app=wow posts to /login/signin/ntes)
     */
    val CHALLENGE_HOSTS: Set<String> = setOf("account.battlenet.com.cn")

    /**
     * NetEase's OAuth sign-in the page hands over to (the forks allowed all of 163.com, 126.com, yeah.net and netease.com for it). SEEN
     * 2026-12-05 (the user's "Probe once": the page's anonymous NetEase form submitted once, redirects followed, hosts and paths only):
     * account.battlenet.com.cn/login/signin/ntes -> 302 https://oauth.g.mkey.163.com/oauth/oauth_page -> 302 .../oauth-front/ -> 200.
     * That page loads its scripts and NetEase's login component from mpay-oauth.h5.163.com, dl.reg.163.com, urswebzj.nosdn.127.net and
     * webzj.netstatic.net: resources and frames, which load as on every page (https only), never main-frame addresses. After the
     * player signs in NetEase sends the page back to Battle.net China (account.battlenet.com.cn), which ends at the ST callback. Not
     * seen past the sign-in (no China account here): a host missing from this list stops the attempt naming it ([unsupportedHost]).
     */
    val NETEASE_HOSTS: Set<String> = setOf("oauth.g.mkey.163.com")

    /** every host a China sign-in's main frame may show (exact names; the ONLY ones a China page may show) */
    val PAGE_HOSTS: Set<String> = CHALLENGE_HOSTS + NETEASE_HOSTS

    /** Battle.net China's challenge language (Yip's fork; the page is NetEase's Chinese one either way) */
    const val LOCALE = "zhCN"

    /** how long the player has on the page: 30 minutes (Yip 99186331; NetEase's real-name and text-message steps take longer) */
    const val PAGE_WINDOW_MS = 30 * 60_000L

    /** the whole attempt's deadline: Wine's start + the page's window (the helper waits 40: tools/wow-session-bridge/bridge.c) */
    const val ATTEMPT_MS = 35 * 60_000L

    // the words (English keys: the drawing translates; es/fr in the app's word lists)
    const val TIMED_OUT = "China (mainland) sign-in timed out after 30 minutes."
    const val UNREACHABLE = "Could not reach Battle.net China. Check that this connection reaches mainland China's servers."
    /** Battle.net China refused the sign-in with a status (33, "not accepting this build yet", keeps its own words) */
    const val REJECTED = "Battle.net China rejected the sign-in (status %s). Check that the account is a China (mainland) one."
    fun rejected(status: Long): String = REJECTED.replace("%s", status.toString())

    /** the page's top bar while a link to another app (NetEase's own apps: no such app here) was stopped; the page stays */
    const val APP_LINK = "That needs another app. Pick another way to sign in."

    /**
     * a main-frame link to another APP (a scheme of its own: NetEase's "sign in with the app" links, intent:, ...):
     * China's page stays and the link goes nowhere (every other region: such a link stops the attempt, as before). Pure
     */
    fun isAppLink(value: String): Boolean {
        val scheme = value.substringBefore(':', "").lowercase(java.util.Locale.ROOT)
        return scheme.isNotEmpty() && scheme.all { it in 'a'..'z' || it in '0'..'9' || it == '+' || it == '-' || it == '.' } &&
            scheme !in NOT_APPS
    }

    /** schemes that are never another app: the web's own, and the page-local ones (those still stop the attempt, as elsewhere) */
    private val NOT_APPS = setOf("http", "https", "about", "data", "blob", "javascript", "file", "content", "ws", "wss")

    /** the page tried a host not listed: the HOST only (never a path or query); "%s" is the template's value */
    const val UNSUPPORTED_HOST = "China (mainland) sign-in tried to open %s. Cancel and report this address."
    fun unsupportedHost(host: String?): String = UNSUPPORTED_HOST.replace("%s", host ?: "an unsupported address")
}

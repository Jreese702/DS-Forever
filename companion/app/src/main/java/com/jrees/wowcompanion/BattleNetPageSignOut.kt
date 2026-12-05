package com.jrees.wowcompanion

/**
 * SIGN OUT OF BATTLE.NET'S PAGE (upstream WoW Forever for Android 52e95c3, v2.4.6, issues 57 / 100; the user's pick 2026-12-05):
 * with Blizzard's page (browser login), the page's cookies and web storage keep the last account signed in, so the next sign-in goes
 * straight back into it and another account could not be used. This clears what the sign-in page keeps, and ONLY for Blizzard's
 * sign-in domains ([BLIZZARD_DOMAINS], the page's own allow-list: BrowserAuthUrl) and NetEase's China sign-in ([NETEASE_DOMAINS]): each host's cookies are expired by name ([expiries]) and the
 * web storage of those origins only is deleted ([isSignInOrigin]); upstream cleared every cookie and all web storage of the app.
 * (DS Forever's only WebView is that sign-in page; the scope keeps it that way if another ever comes.)
 *
 * Settings > General > Account's "Blizzard's page" row (Sign out) and the start screen Menu's Forget login run it. Nothing of a
 * cookie (its name or value), an account or an address is ever logged: counts only. Pure but for [run].
 */
object BattleNetPageSignOut {
    /** the Settings row (General > Account, while Blizzard's page is the choice): its label, its button and its done word */
    const val ROW_ID = "Blizzard's page"
    const val BUTTON = "Sign out"
    const val DONE = "Signed out"

    /** Blizzard's sign-in domains: the same list as the page's navigation allow-list (BrowserAuthUrl; a test keeps them equal) */
    val BLIZZARD_DOMAINS = listOf("battle.net", "blizzard.com", "battlenet.com.cn", "blizzard.cn")

    /**
     * NetEase's: China's sign-in page (feat/cn-region) signs in through NetEase's account pages (reg / id / dl.reg / aq on 163.com,
     * 126.com, yeah.net, netease.com) with their third-party cookies on for that page, so those keep a China account signed in too
     */
    val NETEASE_DOMAINS = listOf("163.com", "126.com", "yeah.net", "netease.com")

    /** every domain whose cookies and storage the sign-out clears (and no other) */
    val DOMAINS = BLIZZARD_DOMAINS + NETEASE_DOMAINS

    /**
     * the hosts whose cookies are read and expired: a cookie set for a parent domain (Domain=.battle.net) is read from any of them,
     * a host-only one only from its own host, so the sign-in flow's hosts are all listed (the regions' challenge hosts
     * <region>.actual.battle.net, the account and login hosts)
     */
    val HOSTS: List<String> = buildList {
        val regions = listOf("us", "eu", "kr", "tw", "cn")
        addAll(listOf("battle.net", "www.battle.net", "account.battle.net", "oauth.battle.net", "login.battle.net"))
        for (r in regions) { add("$r.battle.net"); add("$r.actual.battle.net"); add("$r.account.battle.net"); add("$r.login.battle.net") }
        addAll(listOf("blizzard.com", "www.blizzard.com", "account.blizzard.com", "login.blizzard.com"))
        for (r in regions) add("$r.account.blizzard.com")
        addAll(listOf("battlenet.com.cn", "www.battlenet.com.cn", "account.battlenet.com.cn", "blizzard.cn", "www.blizzard.cn"))
        // NetEase's account pages (China): each domain, its reg / id / aq hosts and dl.reg
        for (d in NETEASE_DOMAINS) { add(d); add("www.$d"); add("reg.$d"); add("id.$d"); add("aq.$d"); add("dl.reg.$d") }
    }

    /** the paths a cookie may be set for on the sign-in flow: "/" and the login pages' */
    val PATHS = listOf("/", "/login", "/login/")

    /** [host] is one of Blizzard's sign-in domains or under one ("evilbattle.net" and "battle.net.evil.example" are not) */
    fun isSignInHost(host: String): Boolean {
        val h = host.lowercase(java.util.Locale.ROOT).trimEnd('.')
        return h.isNotEmpty() && DOMAINS.any { h == it || h.endsWith(".$it") }
    }

    /** a web storage origin ("https://eu.battle.net", with or without a port) of a sign-in domain */
    fun isSignInOrigin(origin: String): Boolean {
        val uri = runCatching { java.net.URI(origin.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(java.util.Locale.ROOT) ?: return false
        if (scheme != "https" && scheme != "http") return false
        if (uri.rawUserInfo != null) return false
        val host = uri.host ?: return false
        return isSignInHost(host)
    }

    private val TOKEN = Regex("^[!#$%&'*+.^_`|~0-9A-Za-z-]{1,256}$")

    /** the cookie names in CookieManager.getCookie's answer ("a=1; b=2"); a name that is not a plain token is skipped. Pure */
    fun cookieNames(header: String?): List<String> =
        header.orEmpty().split(';').map { it.substringBefore('=').trim() }.filter { TOKEN.matches(it) }.distinct()

    /** [host] and each parent domain down to its sign-in domain ("eu.actual.battle.net" -> itself, actual.battle.net, battle.net) */
    fun domainsFor(host: String): List<String> {
        val h = host.lowercase(java.util.Locale.ROOT)
        val root = DOMAINS.firstOrNull { h == it || h.endsWith(".$it") } ?: return emptyList()
        val out = ArrayList<String>()
        var d = h
        while (true) {
            out += d
            if (d == root) break
            d = d.substringAfter('.')
        }
        return out
    }

    /**
     * the Set-Cookie lines that expire [names] on [host]: each name host-only and for each of [domainsFor] (Domain=), on each of
     * [PATHS], Secure (a page cookie on https; a __Host- cookie takes the host-only line). Empty for a host outside the sign-in
     * domains. Pure
     */
    fun expiries(host: String, names: List<String>): List<String> {
        if (!isSignInHost(host)) return emptyList()
        val domains = domainsFor(host)
        return names.flatMap { n ->
            PATHS.flatMap { p ->
                val base = "$n=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=$p; Secure"
                listOf(base) + domains.map { "$base; Domain=.$it" }
            }
        }
    }

    /**
     * the cookie part of [run] over [get] (CookieManager.getCookie) / [set] (setCookie): every [HOSTS] host's cookie names read on
     * each of [PATHS], expired there ([expiries]), [flush]ed, then read again. Only the sign-in hosts' URLs are ever read or set.
     * Returns (the names expired, the names still there). Pure but for its arguments
     */
    fun expireCookies(get: (String) -> String?, set: (String, String) -> Unit, flush: () -> Unit = {}): Pair<Int, Int> {
        var expired = 0
        for (h in HOSTS) {
            val names = PATHS.flatMap { cookieNames(get("https://$h$it")) }.distinct()
            if (names.isEmpty()) continue
            for (line in expiries(h, names)) set("https://$h/", line)
            expired += names.size
        }
        flush()
        val left = HOSTS.sumOf { h -> cookieNames(get("https://$h/")).size }
        return expired to left
    }

    /** what [run] did (counts only: never a name, a value or an address) */
    data class Result(val cookies: Int, val left: Int, val origins: Int, val failed: String? = null) {
        fun line(): String = failed?.let { "Blizzard's page sign-out: not done ($it)" }
            ?: "Blizzard's page sign-out: $cookies cookies expired, $origins storage origins deleted" + if (left > 0) ", $left left" else ""
    }

    /**
     * Signs out of Blizzard's sign-in page: the sign-in hosts' cookies expired ([expiries]) and flushed, then the web storage of the
     * sign-in origins deleted (asynchronously: [done] with all the counts, on the main thread). Returns the cookies' part at once
     * (its [Result.origins] 0). Main thread (the WebView's own rule).
     */
    fun run(done: ((Result) -> Unit)? = null): Result {
        val cm = try { android.webkit.CookieManager.getInstance() } catch (t: Throwable) {
            val r = Result(0, 0, 0, t.javaClass.simpleName)
            NativeLogin.logEvent("sign-in: ${r.line()}")
            done?.invoke(r)
            return r
        }
        val (expired, left) = expireCookies({ runCatching { cm.getCookie(it) }.getOrNull() }, { u, l -> runCatching { cm.setCookie(u, l) } },
            { runCatching { cm.flush() } })
        fun finish(origins: Int) {
            val r = Result(expired, left, origins)
            NativeLogin.logEvent("sign-in: ${r.line()}")
            done?.invoke(r)
        }
        val storage = try { android.webkit.WebStorage.getInstance() } catch (_: Throwable) { null }
        if (storage == null) { finish(0); return Result(expired, left, 0) }
        try {
            storage.getOrigins { map ->
                var n = 0
                for (o in map?.keys.orEmpty()) {
                    val origin = o as? String ?: continue
                    if (isSignInOrigin(origin)) { runCatching { storage.deleteOrigin(origin) }; n++ }
                }
                finish(n)
            }
        } catch (_: Throwable) {
            finish(0)
        }
        return Result(expired, left, 0)
    }
}

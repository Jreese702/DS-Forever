package app.gamenative.ui.screen.wow.auth

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/** URL boundary for Battle.net's browser challenge. Never include a rejected URL in an error. */
internal object BrowserAuthUrl {
    private const val MAX_URL_LENGTH = 16_384
    private const val MAX_TICKET_LENGTH = 2_048
    // "China only" (the user's ruling 2026-12-05): upstream's battlenet.com.cn and blizzard.cn are gone from every other region's list;
    // only a China attempt shows China's pages, and only its exact hosts (ChinaSignIn.PAGE_HOSTS)
    private val navigationDomains = listOf("battle.net", "blizzard.com")

    /**
     * [china]: China (mainland) is this attempt's region (ChinaSignIn, opt-in): the challenge must be one of its EXACT hosts instead.
     * Every other region: as before, byte for byte.
     */
    fun isInitialUrl(value: String, china: Boolean = false): Boolean =
        if (china) httpsHost(value)?.let { it in ChinaSignIn.CHALLENGE_HOSTS } == true
        else httpsHost(value)?.let { belongsTo(it, "battle.net") } == true

    /** [china]: China (mainland)'s attempt shows its exact page hosts only (ChinaSignIn.PAGE_HOSTS); every other region battle.net / blizzard.com */
    fun isNavigationUrl(value: String, china: Boolean = false): Boolean = httpsHost(value)?.let { host ->
        if (china) host in ChinaSignIn.PAGE_HOSTS else navigationDomains.any { belongsTo(host, it) }
    } == true

    /** an https address's host alone (lowercase), for an error that names it; never the path or query. null = not one */
    fun hostOf(value: String): String? = httpsHost(value)

    /** Only the main-frame callback may call this. Other URLs, including lookalike hosts, return null. */
    fun ticket(value: String): ByteArray? {
        val uri = parse(value) ?: return null
        if (!uri.scheme.equals("http", ignoreCase = true) || !uri.host.equals("localhost", ignoreCase = true) ||
            uri.port != 0 || uri.rawUserInfo != null || uri.rawFragment != null || uri.rawPath !in listOf("", "/")
        ) return null
        val query = uri.rawQuery ?: return null
        // Battle.net adds other parameters after the ticket (http://localhost:0/?ST=...&flowTrackingId=...), so they
        // are allowed and ignored. Exactly one parameter may be named ST, and it must be spelled that way: a second
        // or an encoded ST (%53T) is ambiguous between decoders and is refused, as is the ';' separator.
        if (';' in query) return null
        val named = try {
            query.split('&').filter { URLDecoder.decode(it.substringBefore('='), StandardCharsets.UTF_8.name()) == "ST" }
        } catch (_: IllegalArgumentException) {
            return null
        }
        val parameter = named.singleOrNull()?.takeIf { it.startsWith("ST=") } ?: return null
        val decoded = try {
            URLDecoder.decode(parameter.substring(3), StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (decoded.isEmpty() || decoded.length > MAX_TICKET_LENGTH || decoded.any { it.code !in 33..126 }) return null
        return decoded.toByteArray(StandardCharsets.US_ASCII)
    }

    /** The dialog shows the site's origin only. The path and query can contain sign-in credentials. */
    fun displayOrigin(value: String): String? = httpsHost(value)?.let { "https://$it" }

    private fun httpsHost(value: String): String? {
        val uri = parse(value) ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.rawUserInfo != null || uri.port !in listOf(-1, 443)) return null
        return uri.host?.lowercase(Locale.ROOT)
    }

    private fun belongsTo(host: String, domain: String): Boolean = host == domain || host.endsWith(".$domain")

    private fun parse(value: String): URI? {
        if (value.length > MAX_URL_LENGTH || value.any { it.code <= 32 || it.code >= 127 }) return null
        return try {
            URI(value).takeUnless { it.isOpaque }
        } catch (_: Exception) {
            null
        }
    }
}

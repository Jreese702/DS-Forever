package app.gamenative.ui.screen.wow.auth

/**
 * The sign-in page's error words (upstream b14fa18, v2.4.7): Chromium's error name and code, or the HTTP status, so a report can tell
 * a failed name lookup from a refused connection. Never the URL: the name is kept only when it is Chromium's own "net::ERR_..." word
 * (anything else could carry page or address text), else the code alone. Pure; the words are templates (es / fr in the word lists).
 */
internal object SignInPageErrors {
    private val NET_ERROR = Regex("^net::ERR_[A-Z0-9_]{1,64}$")

    fun loadFailed(code: Int, description: CharSequence?): String {
        val name = description?.toString()?.trim()?.takeIf { NET_ERROR.matches(it) }
        return if (name != null) "The sign-in page could not load ($name, code $code). Check your connection and try again."
        else "The sign-in page could not load (code $code). Check your connection and try again."
    }

    fun httpFailed(status: Int): String =
        "Battle.net could not complete this sign-in page (HTTP ${status.coerceIn(0, 999)}). Try again later."
}

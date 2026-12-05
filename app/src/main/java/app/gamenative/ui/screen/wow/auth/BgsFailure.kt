package app.gamenative.ui.screen.wow.auth

/** The Battle.net connection's failure in plain words (upstream e94fc4a, v2.4.8-rc1): BgsClient's "connection ended" message. */
internal object BgsFailure {
    /**
     * The on-screen words for a Battle.net connection that ended on [error]: which step failed (the name lookup, the connection,
     * TLS, the server closing it), from the exception's class only. Never its message: that can carry server or request text.
     */
    fun connectionEnded(error: Throwable): String =
        "The Battle.net connection ended (${failureKind(error)}). Check your connection and try again."

    /** [error]'s kind in plain words; an unlisted class by its simple name (code, never data), else "connection error" */
    fun failureKind(error: Throwable): String = when (error) {
        is java.net.UnknownHostException -> "server name not found"
        is java.net.SocketTimeoutException -> "timed out"
        is java.net.ConnectException -> "connection refused"
        is java.net.NoRouteToHostException -> "no route to the server"
        is javax.net.ssl.SSLHandshakeException -> "secure connection failed"
        is javax.net.ssl.SSLException -> "secure connection error"
        is java.io.EOFException -> "closed by the server"
        is java.net.SocketException -> "connection lost"
        else -> error.javaClass.simpleName.takeIf { Regex("^[A-Za-z][A-Za-z0-9_]{0,63}$").matches(it) } ?: "connection error"
    }
}

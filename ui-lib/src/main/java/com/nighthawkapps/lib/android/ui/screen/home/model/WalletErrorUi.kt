package com.nighthawkapps.lib.android.ui.screen.home.model

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiWalletError

/**
 * Turns a wallet error into a short line that is safe to show on the home and wallet screens.
 * Hosts, URLs, IPs, endpoint ports, file paths, and stack-trace snippets stay off the UI.
 * The product word lightwalletd in a safe status sentence is not treated as a secret.
 */
internal object WalletErrorUi {
    private const val MAX_DETAIL_CHARS = 160

    private val URL_PATTERN =
        Regex(
            """(?i)\b(?:https?|tcp(?:\+tls)?|grpc|wss?|file)://[^\s]+""",
        )
    private val HOST_PORT_PATTERN =
        Regex(
            """(?i)\b(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,}(?::\d{2,5})?\b""",
        )
    private val HOST_COLON_PORT_PATTERN =
        Regex(
            """(?i)\b(?:localhost|[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?):\d{2,5}\b""",
        )
    private val IPV4_PATTERN =
        Regex("""\b(?:\d{1,3}\.){3}\d{1,3}(?::\d{2,5})?\b""")
    private val IPV6_PATTERN =
        Regex(
            """(?i)(?:\[(?:[0-9a-f]{0,4}:){1,7}[0-9a-f]{0,4}\](?::\d{2,5})?|""" +
                """(?<![0-9a-f:.])(?:[0-9a-f]{0,4}:){2,7}[0-9a-f]{0,4}(?![0-9a-f:.]))""",
        )
    private val STACK_FRAME_PATTERN =
        Regex("""(?m)^\s*at\s+\S+""")
    private val FILE_PATH_PATTERN =
        Regex(
            """(?i)(?:^|[\s"'=(])(?:[a-z]:[\\/][^\s]+|\\\\[^\s]+|/(?:[^/\s"']+/)*[^/\s"']+)""",
        )

    /**
     * User-facing detail for [error]. Never returns [DarkfiWalletError.stackTraceSnippet]
     * and never returns a raw host, URL, IP, endpoint port, or file path.
     * Network failures use [connectionFallback]. File-path failures use [unknownFallback].
     */
    fun userFacingDetail(
        error: DarkfiWalletError,
        connectionFallback: String,
        unknownFallback: String,
    ): String {
        val cause = error.causeMessage()?.trim().orEmpty()
        return when {
            cause.isEmpty() -> {
                unknownFallback
            }

            looksLikeFilePathOnly(cause) -> {
                unknownFallback
            }

            looksSensitive(cause) -> {
                connectionFallback
            }

            else -> {
                cause.take(MAX_DETAIL_CHARS)
            }
        }
    }

    /** True when [text] still names a host, URL, IP, endpoint port, file path, or stack frame. */
    internal fun looksSensitive(text: String): Boolean =
        looksLikeNetwork(text) ||
            STACK_FRAME_PATTERN.containsMatchIn(text) ||
            FILE_PATH_PATTERN.containsMatchIn(text) ||
            text.contains('\n')

    /** Drop URL, host, IP, port, and path tokens from [text] so a leftover phrase can still be shown. */
    internal fun stripNetworkDetail(text: String): String =
        text
            .replace(URL_PATTERN, " ")
            .replace(IPV6_PATTERN, " ")
            .replace(HOST_PORT_PATTERN, " ")
            .replace(HOST_COLON_PORT_PATTERN, " ")
            .replace(IPV4_PATTERN, " ")
            .replace(FILE_PATH_PATTERN, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimEnd('.', ',', ';', ':')

    private fun looksLikeNetwork(text: String): Boolean =
        URL_PATTERN.containsMatchIn(text) ||
            HOST_PORT_PATTERN.containsMatchIn(text) ||
            HOST_COLON_PORT_PATTERN.containsMatchIn(text) ||
            IPV4_PATTERN.containsMatchIn(text) ||
            IPV6_PATTERN.containsMatchIn(text)

    private fun looksLikeFilePathOnly(text: String): Boolean =
        FILE_PATH_PATTERN.containsMatchIn(text) &&
            !looksLikeNetwork(stripFilePaths(text)) &&
            !STACK_FRAME_PATTERN.containsMatchIn(text) &&
            !text.contains('\n')

    private fun stripFilePaths(text: String): String =
        text
            .replace(FILE_PATH_PATTERN, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
}

package com.moodify.app.ui.designsystem

/**
 * Turns whatever an exception said into something a listener can act on.
 *
 * Network and HTTP failures arrive as engineering text ("Unable to resolve host
 * "music.youtube.com": No address associated with hostname"). That is useful in a log and
 * meaningless on a screen, so anything that looks technical is replaced. Messages we wrote
 * ourselves pass through untouched. Call this only on text that came from an exception, never
 * on copy written for the screen.
 */
fun plainError(raw: String?, fallback: String = "Couldn't load this. Check your connection and try again."): String {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return fallback
    val lower = text.lowercase()
    return when {
        OFFLINE_HINTS.any { it in lower } ->
            "You're offline, or the connection is too weak. Check it and try again."
        "timeout" in lower || "timed out" in lower ->
            "That took too long. Try again in a moment."
        HTTP_STATUS.containsMatchIn(text) || "http" in lower || "ssl" in lower || "certificate" in lower ->
            "The music service didn't answer. Try again in a moment."
        looksTechnical(text) -> fallback
        else -> text
    }
}

private val OFFLINE_HINTS = listOf(
    "unable to resolve host", "unknownhost", "no address associated", "failed to connect",
    "network is unreachable", "connection reset", "connection refused", "software caused connection abort",
    "no internet", "unexpected end of stream", "broken pipe",
)

private val HTTP_STATUS = Regex("""\b[45]\d\d\b""")

private fun looksTechnical(text: String): Boolean =
    text.contains("exception", ignoreCase = true) ||
        text.contains("java.") || text.contains("kotlin.") || text.contains("okhttp") ||
        text.contains("errno") || text.contains("::") || text.contains("{") ||
        text.length > 140

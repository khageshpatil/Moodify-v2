package com.moodify.app.data

/**
 * Video titles read like YouTube, not a music app: "Heeriye (Official Video) Jasleen Royal ft Arijit
 * Singh | Dulquer Salmaan", "Kesariya Full Song | Brahmastra", "Arijit Singh - Chaleya (Lyrical)".
 * [cleanSongTitle] keeps the song's name and drops the upload noise.
 *
 * Conservative on purpose: real parts of a song's name stay, such as "(feat. …)",
 * "(From \"Jawan\")", "(Remix)" and "(Unplugged)". If cleaning would leave nothing, the original
 * title is kept.
 */
object TrackTitles {
    /** Words that only ever describe the upload, never the song. */
    private val NOISE = Regex(
        """\b(official|lyrics?|lyrical|full\s+(?:song|video|audio)|video\s+song|audio\s+song|music\s+video|performance\s+video|dance\s+(?:practice|video)|m/?v|visuali[sz]er|hd|4k|hq|1080p|720p)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** A bracketed part: (…), […] or 【…】. */
    private val BRACKETED = Regex("""\s*[(\[【]([^)\]】]*)[)\]】]""")

    /** Noise left at the end without brackets: "Kesariya Full Song", "Raataan Lambiyan Lyrical Video". */
    private val TRAILING_NOISE = Regex(
        """\s+(?:official\s+(?:music\s+|lyric(?:al)?\s+)?(?:video|audio)|full\s+(?:video\s+)?song|full\s+video|lyrical(?:\s+video)?|lyric\s+video|video\s+song|audio\s+song)\s*$""",
        RegexOption.IGNORE_CASE,
    )

    fun clean(title: String, artist: String = ""): String {
        val original = title.trim()
        if (original.isEmpty()) return original
        var text = original

        // "Song (Official Video) Credits | Label | Movie": the part before the first pipe is the song.
        text.split('|', '｜').firstOrNull()?.trim()?.takeIf { it.length >= 2 }?.let { text = it }

        // The first bracket that only describes the upload ends the song's name: what follows it is
        // credits ("Heeriye (Official Video) Jasleen Royal ft Arijit Singh"). Real brackets before it stay.
        BRACKETED.findAll(text).firstOrNull { NOISE.containsMatchIn(it.groupValues[1]) }?.let { noise ->
            text.substring(0, noise.range.first).takeIf { it.isNotBlank() }?.let { text = it }
        }

        text = TRAILING_NOISE.replace(text, "")

        // "Arijit Singh - Chaleya": drop the artist when it leads the title.
        val lead = artist.split(',', '&').firstOrNull()?.trim().orEmpty()
        if (lead.length >= 2) {
            val prefix = Regex("""^${Regex.escape(lead)}\s*[-–—:]\s+""", RegexOption.IGNORE_CASE)
            prefix.find(text)?.let { found -> text.substring(found.range.last + 1).takeIf { it.isNotBlank() }?.let { text = it } }
        }

        text = text.replace(Regex("""\s{2,}"""), " ").trim().trimEnd('-', '–', '—', ':', ',', '|').trim()
        return text.ifBlank { original }
    }
}

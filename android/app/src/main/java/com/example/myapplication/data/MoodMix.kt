package com.moodify.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope

/**
 * Mood mixes that fit the listener (IMPROVEMENT_PLAN 3.5 R4). A mood page used to be one search
 * ("chill vibes"), so everyone got the same list. Now the mood is also searched with the artists
 * you play most and the languages you listen in, and the results are dealt in turn, so two people
 * with different taste get different songs from the same mood.
 */
object MoodMix {
    /** Searches the mix runs, most personal first; [baseQuery] last so it only fills gaps. */
    fun queries(
        baseQuery: String,
        keyword: String,
        topArtists: List<String>,
        languages: List<String>,
        maxArtists: Int = 2,
        maxLanguages: Int = 2,
    ): List<String> {
        val artists = topArtists.map(::primaryArtist).map(String::trim).filter(String::isNotBlank)
            .distinctBy { it.lowercase() }.take(maxArtists)
        val langs = languages.map { it.trim().lowercase() }.filter(String::isNotBlank).distinct().take(maxLanguages)
        return (artists.map { "$it $keyword songs" } + langs.map { "$it $keyword songs" } + baseQuery)
            .distinctBy { it.lowercase() }
    }

    /** One song from each search in turn, no repeats, so no single search takes over the mix. */
    fun interleave(results: List<List<Track>>, limit: Int = 40): List<Track> {
        val seen = HashSet<String>()
        val out = ArrayList<Track>()
        val iterators = results.map { it.iterator() }
        while (out.size < limit && iterators.any { it.hasNext() }) {
            for (iterator in iterators) {
                while (iterator.hasNext()) {
                    val track = iterator.next()
                    if (seen.add(track.id)) { out += track; break }
                }
                if (out.size >= limit) break
            }
        }
        return out
    }

    /** Languages to use when the listener never picked any: the main one for their country. */
    fun defaultLanguages(region: String): List<String> = when (region.uppercase()) {
        "IN" -> listOf("hindi")
        "PK" -> listOf("urdu")
        "BD" -> listOf("bengali")
        "LK" -> listOf("sinhala")
        "NP" -> listOf("nepali")
        else -> emptyList()
    }
}

/** Builds mood mixes from the catalogue, the listener's most-played songs and their languages. */
class MoodMixer(
    private val search: suspend (query: String) -> List<Track>,
    private val mostPlayed: suspend () -> List<Track>,
    private val languages: suspend () -> List<String>,
) {
    suspend fun mix(baseQuery: String, keyword: String, limit: Int = 40): List<Track> {
        // Most-played artists first, counted case-insensitively but searched as they're written.
        val artists = runCatching { mostPlayed() }.getOrDefault(emptyList())
            .map { primaryArtist(it.artist).trim() }
            .filter(String::isNotBlank)
            .groupBy { it.lowercase() }
            .values.sortedByDescending { it.size }
            .map { names -> names.first() }
        val queries = MoodMix.queries(baseQuery, keyword, artists, runCatching { languages() }.getOrDefault(emptyList()))
        val results = supervisorScope {
            queries.map { query ->
                async {
                    runCatching { search(query) }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrDefault(emptyList())
                }
            }.awaitAll()
        }
        if (results.all { it.isEmpty() }) throw IllegalStateException("Couldn't load this mood.")
        return MoodMix.interleave(results, limit)
    }
}

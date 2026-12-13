package com.moodify.app.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/**
 * "Your week in music" (IMPROVEMENT_PLAN 3.5 R5): the last 7 days of plays, compared with the
 * 7 before. Built on this phone from listening history; nothing is sent anywhere unless you
 * share the card.
 */
data class WeeklyRecap(
    /** Estimated from plays × song length, like "Your listening". */
    val minutes: Long,
    val plays: Int,
    /** Different songs played. */
    val songs: Int,
    val topSongs: List<Pair<Track, Int>>,
    val topArtists: List<Pair<String, Int>>,
    /** Days of the 7 with at least one play. */
    val activeDays: Int,
    /** The day you played most, or null with too few plays to say. */
    val busiestDay: DayOfWeek?,
    /** Minutes compared with the week before, as a percentage change; null with no week before. */
    val changePercent: Int?,
) {
    /** Worth showing: a handful of plays, not one song by accident. */
    val isWorthShowing: Boolean get() = plays >= MIN_PLAYS

    companion object {
        const val MIN_PLAYS = 5
        private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
        /** A song with no known length counts as 3 minutes. */
        private const val DEFAULT_SECONDS = 180

        fun build(
            entries: List<Pair<Track, Long>>,
            nowMs: Long,
            zone: ZoneId = ZoneId.systemDefault(),
            topSongCount: Int = 5,
            topArtistCount: Int = 3,
        ): WeeklyRecap {
            val weekStart = nowMs - WEEK_MS
            val thisWeek = entries.filter { (_, at) -> at in weekStart..nowMs }
            val lastWeek = entries.filter { (_, at) -> at in (weekStart - WEEK_MS) until weekStart }
            fun minutesOf(plays: List<Pair<Track, Long>>) =
                plays.sumOf { (track, _) -> (track.durationSeconds.takeIf { it > 0 } ?: DEFAULT_SECONDS).toLong() } / 60

            val minutes = minutesOf(thisWeek)
            val previous = minutesOf(lastWeek)
            val bySong = thisWeek.groupBy { it.first.id }
            val topSongs = bySong.values
                .map { plays -> plays.maxBy { it.second }.first to plays.size }
                .sortedWith(compareByDescending<Pair<Track, Int>> { it.second }.thenBy { it.first.title.lowercase() })
                .take(topSongCount)
            val topArtists = thisWeek
                .map { primaryArtist(it.first.artist).trim() }
                .filter { it.isNotBlank() && !it.equals("Unknown artist", ignoreCase = true) }
                .groupingBy { it }.eachCount()
                .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
                .take(topArtistCount)
                .map { it.key to it.value }
            val days = thisWeek.map { (_, at) -> Instant.ofEpochMilli(at).atZone(zone).toLocalDate() }
            val busiest = days.groupingBy { it }.eachCount().maxByOrNull { it.value }
                ?.takeIf { thisWeek.size >= MIN_PLAYS }?.key?.dayOfWeek
            return WeeklyRecap(
                minutes = minutes,
                plays = thisWeek.size,
                songs = bySong.size,
                topSongs = topSongs,
                topArtists = topArtists,
                activeDays = days.toSet().size,
                busiestDay = busiest,
                changePercent = if (previous > 0) (((minutes - previous) * 100) / previous).toInt() else null,
            )
        }
    }
}

package com.moodify.app.player

import com.moodify.app.data.Track
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeProgressTest {
    @Test
    fun episodesAndLongPlaysResumeButSongsDoNot() {
        assertTrue(EpisodeProgress.isLongForm(Track(id = "e", title = "Ep 12", artist = "Show", album = "Episode", durationSeconds = 600)))
        assertTrue(EpisodeProgress.isLongForm(Track(id = "m", title = "Mix", artist = "DJ", durationSeconds = 45 * 60)))
        assertFalse(EpisodeProgress.isLongForm(Track(id = "s", title = "Song", artist = "A", durationSeconds = 240)))
    }

    @Test
    fun onlyPositionsWorthComingBackTo() {
        val hour = 60 * 60_000L
        assertFalse(EpisodeProgress.worthResuming(10_000, hour)) // barely started
        assertTrue(EpisodeProgress.worthResuming(20 * 60_000L, hour))
        assertFalse(EpisodeProgress.worthResuming(hour - 30_000, hour)) // basically finished
        assertTrue(EpisodeProgress.worthResuming(5 * 60_000L, 0)) // length unknown
    }
}

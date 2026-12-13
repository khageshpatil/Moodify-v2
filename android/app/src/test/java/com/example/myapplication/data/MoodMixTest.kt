package com.moodify.app.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class MoodMixTest {
    private fun t(id: String, artist: String = "a") = Track(id = id, title = id, artist = artist)

    @Test
    fun queriesPutYourArtistsAndLanguagesFirst() {
        assertEquals(
            listOf("Arijit Singh chill songs", "Diljit Dosanjh chill songs", "hindi chill songs", "punjabi chill songs", "chill vibes"),
            MoodMix.queries("chill vibes", "chill", listOf("Arijit Singh, Shilpa Rao", "Diljit Dosanjh", "Arijit Singh", "AP Dhillon"), listOf("Hindi", "punjabi", "tamil")),
        )
        // Nothing known about you: just the mood.
        assertEquals(listOf("chill vibes"), MoodMix.queries("chill vibes", "chill", emptyList(), emptyList()))
    }

    @Test
    fun interleavingTakesTurnsWithoutRepeats() {
        val mixed = MoodMix.interleave(listOf(listOf(t("a1"), t("a2"), t("x")), listOf(t("x"), t("b1")), listOf(t("c1"))), limit = 10)
        assertEquals(listOf("a1", "x", "c1", "a2", "b1"), mixed.map { it.id })
        assertEquals(2, MoodMix.interleave(listOf(listOf(t("a"), t("b"), t("c"))), limit = 2).size)
    }

    @Test
    fun countryGivesAStartingLanguage() {
        assertEquals(listOf("hindi"), MoodMix.defaultLanguages("in"))
        assertEquals(emptyList<String>(), MoodMix.defaultLanguages("US"))
    }

    /** The plan's gate for R4: two people with different taste get different songs from the same mood. */
    @Test
    fun twoListenersGetDifferentMixesForTheSameMood() = runBlocking {
        val catalogue = mapOf(
            "Arijit Singh chill songs" to listOf(t("arijit1"), t("arijit2")),
            "hindi chill songs" to listOf(t("hindi1"), t("hindi2")),
            "Anirudh chill songs" to listOf(t("anirudh1"), t("anirudh2")),
            "tamil chill songs" to listOf(t("tamil1"), t("tamil2")),
            "chill vibes" to listOf(t("generic1"), t("generic2")),
        )
        val search: suspend (String) -> List<Track> = { catalogue[it].orEmpty() }
        val asha = MoodMixer(search, { listOf(t("s1", "Arijit Singh"), t("s2", "Arijit Singh")) }, { listOf("hindi") })
        val ravi = MoodMixer(search, { listOf(t("s3", "Anirudh"), t("s4", "Anirudh")) }, { listOf("tamil") })
        val ashaMix = asha.mix("chill vibes", "chill")
        val raviMix = ravi.mix("chill vibes", "chill")
        assertNotEquals(ashaMix.map { it.id }, raviMix.map { it.id })
        assertEquals(listOf("arijit1", "hindi1", "generic1"), ashaMix.take(3).map { it.id })
        assertEquals(listOf("anirudh1", "tamil1", "generic1"), raviMix.take(3).map { it.id })
    }
}

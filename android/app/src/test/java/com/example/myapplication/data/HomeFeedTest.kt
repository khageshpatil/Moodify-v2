package com.moodify.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFeedTest {
    private fun t(id: String, album: String = "") = Track(id = id, title = id, artist = "a", album = album)

    @Test
    fun friendsNowIsEmptyWhenNobodyIsAround() {
        val result = HomeFeed.friendsNow(
            friends = listOf("A" to "Ananya"),
            listeningNow = mapOf("A" to null),
            sentRecently = listOf(Triple("A", 1_000L, t("old"))),
            nowSeconds = 1_000L + 25 * 60 * 60,
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun friendsNowShowsListeningFriendsFirstThenRecentSenders() {
        val result = HomeFeed.friendsNow(
            friends = listOf("A" to "Ananya", "K" to "Kabir", "R" to "Ravi"),
            listeningNow = mapOf("K" to t("bhide"), "stranger" to t("x")),
            sentRecently = listOf(Triple("A", 900L, t("chaleya")), Triple("K", 950L, t("dup")), Triple("R", 990L, null)),
            nowSeconds = 1_000L,
        )
        assertEquals(listOf("K", "R", "A"), result.map { it.code })
        assertEquals(listOf(true, false, false), result.map { it.listening })
        assertEquals("bhide", result.first().track?.id)
    }
}

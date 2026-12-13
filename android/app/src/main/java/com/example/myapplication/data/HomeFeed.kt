package com.moodify.app.data

/**
 * Home decisions that are rules rather than drawing: when friends show on Home.
 * Pure functions, so the rules are tested without a screen.
 */
object HomeFeed {

    /** A friend worth showing on Home, and the song that makes them worth showing. */
    data class FriendNow(val code: String, val name: String, val track: Track?, val listening: Boolean)

    /**
     * "Friends now" only when someone is around: listening right now, or sent you something in
     * the last [recentSeconds]. Most people have no friends on Moodify yet, and an empty strip
     * would remind them of that every day.
     */
    fun friendsNow(
        friends: List<Pair<String, String>>,
        listeningNow: Map<String, Track?>,
        sentRecently: List<Triple<String, Long, Track?>>,
        nowSeconds: Long,
        recentSeconds: Long = 24 * 60 * 60,
        limit: Int = 8,
    ): List<FriendNow> {
        val names = friends.toMap()
        val listening = listeningNow
            .filter { (code, track) -> code in names && track != null }
            .map { (code, track) -> FriendNow(code, names.getValue(code), track, listening = true) }
        val sent = sentRecently
            .filter { (code, at, _) -> code in names && nowSeconds - at in 0..recentSeconds }
            .sortedByDescending { it.second }
            .map { (code, _, track) -> FriendNow(code, names.getValue(code), track, listening = false) }
        return (listening + sent).distinctBy { it.code }.take(limit)
    }
}

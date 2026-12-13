package com.moodify.app.player

import android.content.Context
import com.moodify.app.data.Track
import java.util.concurrent.ConcurrentHashMap

/**
 * Podcasts (IMPROVEMENT_PLAN 3.5 R5): long episodes pick up where you stopped. Positions are
 * kept on this phone only, for the last [MAX_KEPT] long things you played.
 */
class EpisodeProgress(context: Context) {
    private val prefs by lazy { context.applicationContext.getSharedPreferences("moodify_episode_progress", Context.MODE_PRIVATE) }
    private val positions = ConcurrentHashMap<String, Long>()
    @Volatile private var loaded = false

    /** Reads saved positions; call off the main thread (it touches disk). */
    fun load() {
        if (loaded) return
        prefs.all.forEach { (id, value) -> (value as? Long)?.let { positions[id] = it } }
        loaded = true
    }

    /** Where to start [track]: its saved position when worth resuming, else 0. */
    fun startPosition(track: Track): Long {
        if (!isLongForm(track)) return 0L
        val saved = positions[track.id] ?: return 0L
        return if (worthResuming(saved, track.durationSeconds * 1000L)) saved else 0L
    }

    /** Remembers how far into [track] you are; forgets it once you've (nearly) finished. */
    fun save(track: Track, positionMs: Long, durationMs: Long) {
        if (!isLongForm(track, durationMs)) return
        val editor = prefs.edit()
        if (worthResuming(positionMs, durationMs)) {
            positions[track.id] = positionMs
            editor.putLong(track.id, positionMs)
        } else if (positions.remove(track.id) != null) {
            editor.remove(track.id)
        }
        // Keep only the most recent few.
        if (positions.size > MAX_KEPT) positions.keys.take(positions.size - MAX_KEPT).forEach { positions.remove(it); editor.remove(it) }
        editor.apply()
    }

    companion object {
        /** Podcast episodes, and anything 20 minutes or longer (DJ sets, audiobooks, long mixes). */
        const val LONG_FORM_MS = 20 * 60_000L
        private const val MAX_KEPT = 200
        private const val MIN_LISTENED_MS = 30_000L
        private const val NEAR_END_MS = 60_000L

        fun isLongForm(track: Track, durationMs: Long = track.durationSeconds * 1000L): Boolean =
            track.album.trim().equals("episode", ignoreCase = true) || durationMs >= LONG_FORM_MS

        /** Past the first half-minute and not in the last minute. */
        fun worthResuming(positionMs: Long, durationMs: Long): Boolean =
            positionMs >= MIN_LISTENED_MS && (durationMs <= 0 || positionMs <= durationMs - NEAR_END_MS)
    }
}

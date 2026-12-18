package com.moodify.app.player

import com.moodify.app.data.withCleanTitle
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.gson.Gson
import com.moodify.app.data.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** A song that could not be downloaded, so the app can say so instead of letting it vanish. */
data class DownloadFailure(val track: Track, val noSpace: Boolean)

/** A download that is queued or running, for the Downloads screen. */
data class ActiveDownload(val track: Track, val progress: Int?, val isRunning: Boolean)

/**
 * Downloads one song in the background. Runs under WorkManager so a download
 * keeps going after the listener leaves the screen or the app, waits for a
 * connection, and retries a couple of times on failure.
 */
@UnstableApi
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val track = inputData.getString(KEY_TRACK)
            ?.let { runCatching { Gson().fromJson(it, Track::class.java) }.getOrNull() }
            ?: return Result.failure()
        // Not enough room: say so now instead of failing half way through a file.
        if (applicationContext.filesDir.usableSpace < MIN_FREE_BYTES) {
            reportFailure(track, noSpace = true)
            return Result.failure()
        }
        // The player owns ExoPlayer, which must be created on the main thread.
        val manager = withContext(Dispatchers.Main) { PlaybackManager.getInstance(applicationContext) }
        return try {
            manager.downloadTrack(track) { progress ->
                setProgressAsync(workDataOf(KEY_PROGRESS to progress))
            }
            // Fetch (and cache) the lyrics now, so they work offline too.
            runCatching { com.moodify.app.AppGraph.repository.getLyrics(track) }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (runAttemptCount < MAX_ATTEMPTS) {
                Result.retry()
            } else {
                reportFailure(track, noSpace = applicationContext.filesDir.usableSpace < MIN_FREE_BYTES)
                Result.failure()
            }
        }
    }

    /** In the app: a message with Retry. Out of the app: a quiet notification (if allowed). */
    private fun reportFailure(track: Track, noSpace: Boolean) {
        failures.tryEmit(DownloadFailure(track, noSpace))
        val context = applicationContext
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(android.app.NotificationManager::class.java) ?: return
        if (android.os.Build.VERSION.SDK_INT >= 26 && manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                android.app.NotificationChannel(CHANNEL, "Downloads", android.app.NotificationManager.IMPORTANCE_LOW),
            )
        }
        val open = android.app.PendingIntent.getActivity(
            context, 0, android.content.Intent(context, com.moodify.app.MainActivity::class.java),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = androidx.core.app.NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(com.moodify.app.R.drawable.ic_launcher_foreground)
            .setContentTitle("Couldn't download ${track.title}")
            .setContentText(if (noSpace) "Your phone is almost out of space." else "Open Moodify to try again.")
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { manager.notify(("dl-fail-" + track.id).hashCode(), notification) }
    }

    companion object {
        private const val TAG = "moodify-download"
        private const val TRACK_TAG_PREFIX = "moodify-track:"
        private const val KEY_TRACK = "track"
        private const val KEY_PROGRESS = "progress"
        private const val MAX_ATTEMPTS = 2
        private const val CHANNEL = "moodify_downloads"
        /** A song is 3-10 MB; keep some room for the phone itself. */
        private const val MIN_FREE_BYTES = 100L * 1024 * 1024

        /** Downloads that gave up. The app shows each one once, with Retry. */
        val failures = kotlinx.coroutines.flow.MutableSharedFlow<DownloadFailure>(extraBufferCapacity = 8)

        /** Settings › Download on Wi-Fi only: new downloads wait for an unmetered network. */
        @Volatile
        var wifiOnly: Boolean = false

        /** Queues [tracks] for download; songs already queued are left alone. */
        fun enqueue(context: Context, tracks: List<Track>, wifiOnlyOverride: Boolean = false) {
            val gson = Gson()
            val workManager = WorkManager.getInstance(context)
            tracks.forEach { track ->
                val json = gson.toJson(track.copy(isFavorite = false))
                val request = OneTimeWorkRequestBuilder<DownloadWorker>()
                    .setInputData(workDataOf(KEY_TRACK to json))
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(if (wifiOnly || wifiOnlyOverride) NetworkType.UNMETERED else NetworkType.CONNECTED)
                            .build(),
                    )
                    .addTag(TAG)
                    // The track travels in a tag so the queue survives process death.
                    .addTag(TRACK_TAG_PREFIX + json)
                    .build()
                workManager.enqueueUniqueWork("download-${track.id}", ExistingWorkPolicy.KEEP, request)
            }
        }

        fun cancel(context: Context, trackId: String) {
            WorkManager.getInstance(context).cancelUniqueWork("download-$trackId")
        }

        /** Queued and running downloads, oldest first. */
        fun observeActive(context: Context): Flow<List<ActiveDownload>> {
            val gson = Gson()
            return WorkManager.getInstance(context).getWorkInfosByTagFlow(TAG).map { infos ->
                infos.filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.BLOCKED }
                    .mapNotNull { info ->
                        val json = info.tags.firstOrNull { it.startsWith(TRACK_TAG_PREFIX) }?.removePrefix(TRACK_TAG_PREFIX)
                            ?: return@mapNotNull null
                        val track = runCatching { gson.fromJson(json, Track::class.java).withCleanTitle() }.getOrNull() ?: return@mapNotNull null
                        ActiveDownload(
                            track = track,
                            progress = info.progress.getInt(KEY_PROGRESS, -1).takeIf { it >= 0 },
                            isRunning = info.state == WorkInfo.State.RUNNING,
                        )
                    }
            }
        }
    }
}

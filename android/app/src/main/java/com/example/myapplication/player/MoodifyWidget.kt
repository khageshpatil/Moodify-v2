package com.moodify.app.player

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.util.UnstableApi
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.moodify.app.MainActivity
import com.moodify.app.R
import com.moodify.app.data.ArtworkUrls
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Home-screen widget (IMPROVEMENT_PLAN 3.5 R5): the song playing, with previous, play/pause
 * and next. Built with RemoteViews, so it needs no extra library. The player pushes updates
 * ([MoodifyWidget.follow]); the buttons come back here as broadcasts.
 */
@UnstableApi
class MoodifyWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // A new widget, or the launcher asked: draw what's playing now, without waking the player.
        val state = PlaybackManager.peek()?.state?.value ?: PlaybackState()
        render(context, WidgetModel.of(state), art = null)
        PlaybackManager.peek()?.let { follow(context, it.state) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in setOf(ACTION_TOGGLE, ACTION_NEXT, ACTION_PREVIOUS)) return
        val player = PlaybackManager.getInstance(context.applicationContext)
        follow(context, player.state)
        // After Android ended the app, the last queue comes back a moment after the player is
        // built. Give it that moment before deciding there is nothing to play.
        val pending = goAsync()
        scope.launch {
            try {
                var waited = 0
                while (player.state.value.currentTrack == null && waited < RESTORE_WAIT_MS) {
                    kotlinx.coroutines.delay(100)
                    waited += 100
                }
                if (player.state.value.currentTrack == null) {
                    // Nothing to play yet: open Moodify instead of doing nothing.
                    context.startActivity(openApp(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else {
                    when (action) {
                        ACTION_TOGGLE -> player.togglePlayPause()
                        ACTION_NEXT -> player.playNext()
                        ACTION_PREVIOUS -> player.playPrevious()
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    /** What the widget shows: changes to these redraw it, position ticks don't. */
    private data class WidgetModel(val trackId: String?, val title: String?, val artist: String?, val artUrl: String?, val playing: Boolean) {
        companion object {
            fun of(state: PlaybackState) = WidgetModel(
                state.currentTrack?.id,
                state.currentTrack?.title,
                state.currentTrack?.artist,
                state.currentTrack?.albumArtUrl?.takeIf(String::isNotBlank),
                state.isPlaying,
            )
        }
    }

    companion object {
        private const val ACTION_TOGGLE = "com.moodify.app.widget.TOGGLE"
        private const val ACTION_NEXT = "com.moodify.app.widget.NEXT"
        private const val ACTION_PREVIOUS = "com.moodify.app.widget.PREVIOUS"
        private const val ART_PX = 192
        private const val RESTORE_WAIT_MS = 2_000

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        @Volatile private var following: StateFlow<PlaybackState>? = null
        private var lastArtUrl: String? = null
        private var lastArt: Bitmap? = null

        /** Keeps placed widgets in step with the player, from the first time either exists. Idempotent. */
        fun follow(context: Context, state: StateFlow<PlaybackState>) {
            if (following === state) return
            following = state
            val app = context.applicationContext
            scope.launch {
                state.map(WidgetModel::of).distinctUntilChanged().collect { model ->
                    if (!hasWidgets(app)) return@collect
                    val art = model.artUrl?.let { loadArt(app, it) }
                    render(app, model, art)
                }
            }
        }

        private suspend fun hasWidgets(context: Context): Boolean = withContext(Dispatchers.IO) {
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, MoodifyWidget::class.java)).isNotEmpty()
        }

        private suspend fun loadArt(context: Context, url: String): Bitmap? {
            if (url == lastArtUrl) return lastArt
            val request = ImageRequest.Builder(context)
                .data(ArtworkUrls.sized(url, ART_PX))
                .size(ART_PX)
                .allowHardware(false) // RemoteViews needs a software bitmap
                .build()
            val bitmap = (context.imageLoader.execute(request) as? SuccessResult)?.drawable?.toBitmap(ART_PX, ART_PX)
            lastArtUrl = url
            lastArt = bitmap
            return bitmap
        }

        private fun render(context: Context, model: WidgetModel, art: Bitmap?) {
            val views = RemoteViews(context.packageName, R.layout.widget_player).apply {
                setTextViewText(R.id.widget_title, model.title ?: context.getString(R.string.widget_idle_title))
                setTextViewText(R.id.widget_artist, model.artist ?: context.getString(R.string.widget_idle_subtitle))
                if (art != null) setImageViewBitmap(R.id.widget_art, art) else setImageViewResource(R.id.widget_art, R.drawable.widget_art_placeholder)
                setImageViewResource(R.id.widget_play, if (model.playing) R.drawable.widget_pause else R.drawable.widget_play)
                setContentDescription(R.id.widget_play, context.getString(if (model.playing) R.string.widget_pause else R.string.widget_play))
                setOnClickPendingIntent(R.id.widget_play, broadcast(context, ACTION_TOGGLE))
                setOnClickPendingIntent(R.id.widget_next, broadcast(context, ACTION_NEXT))
                setOnClickPendingIntent(R.id.widget_previous, broadcast(context, ACTION_PREVIOUS))
                setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(context, 0, openApp(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
                )
            }
            val manager = AppWidgetManager.getInstance(context)
            manager.updateAppWidget(ComponentName(context, MoodifyWidget::class.java), views)
        }

        private fun broadcast(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            Intent(context, MoodifyWidget::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun openApp(context: Context) = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}

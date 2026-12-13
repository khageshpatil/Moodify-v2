package com.moodify.app.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.moodify.app.R
import com.moodify.app.data.WeeklyRecap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.TextStyle
import java.util.Locale

/**
 * The weekly recap as a picture to share (IMPROVEMENT_PLAN 3.5 R5): drawn on this phone,
 * saved to the cache and handed to the share sheet. 1080 × 1350, the size feeds and
 * stories crop least.
 */
object RecapCard {
    private const val WIDTH = 1080
    private const val HEIGHT = 1350

    suspend fun share(context: Context, recap: WeeklyRecap) {
        val uri = withContext(Dispatchers.IO) {
            val bitmap = draw(context, recap)
            val dir = File(context.cacheDir, "share").apply { mkdirs() }
            val file = File(dir, "moodify-week.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        }
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, "My week on Moodify 🎧")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Share your week").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun draw(context: Context, recap: WeeklyRecap): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // The app's own colours: violet into coral, like the app icon.
        val background = Paint().apply {
            shader = LinearGradient(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), intArrayOf(0xFF2A1F52.toInt(), 0xFF5B34E8.toInt(), 0xFFF97366.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), background)

        val bold = runCatching { ResourcesCompat.getFont(context, R.font.jakarta_extrabold) }.getOrNull() ?: Typeface.DEFAULT_BOLD
        val regular = runCatching { ResourcesCompat.getFont(context, R.font.jakarta_medium) }.getOrNull() ?: Typeface.DEFAULT
        fun paint(size: Float, face: Typeface, alpha: Int = 255) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            this.alpha = alpha
            textSize = size
            typeface = face
        }
        val left = 96f
        canvas.drawText("MY WEEK ON MOODIFY", left, 170f, paint(40f, bold, 200).apply { letterSpacing = 0.12f })

        val hours = recap.minutes / 60
        val big = if (recap.minutes >= 120) "$hours h ${recap.minutes % 60} min" else "${recap.minutes} min"
        canvas.drawText(big, left, 330f, paint(120f, bold))
        val change = recap.changePercent?.let { if (it >= 0) " · up $it% on last week" else " · down ${-it}% on last week" }.orEmpty()
        canvas.drawText("of music, ${recap.plays} plays$change", left, 400f, paint(40f, regular, 220))

        var y = 540f
        canvas.drawText("Top songs", left, y, paint(44f, bold, 230))
        y += 30f
        recap.topSongs.take(5).forEachIndexed { index, (track, plays) ->
            y += 82f
            canvas.drawText("${index + 1}", left, y, paint(48f, bold, 160))
            canvas.drawText(ellipsize(track.title, 34), left + 80f, y, paint(46f, bold))
            canvas.drawText(ellipsize("${track.artist} · $plays ${if (plays == 1) "play" else "plays"}", 46), left + 80f, y + 46f, paint(32f, regular, 200))
            y += 40f
        }

        recap.topArtists.firstOrNull()?.let { (artist, _) ->
            val box = RectF(left, 1090f, WIDTH - left, 1220f)
            canvas.drawRoundRect(box, 36f, 36f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; alpha = 38 })
            canvas.drawText("Most played artist", left + 40f, 1142f, paint(32f, regular, 210))
            canvas.drawText(ellipsize(artist, 30), left + 40f, 1196f, paint(48f, bold))
        }
        val footer = buildString {
            append("${recap.activeDays} of 7 days")
            recap.busiestDay?.let { append(" · most on ${it.getDisplayName(TextStyle.FULL, Locale.getDefault())}") }
        }
        canvas.drawText(footer, left, 1290f, paint(32f, regular, 200))
        return bitmap
    }

    private fun ellipsize(text: String, max: Int) = if (text.length <= max) text else text.take(max - 1).trimEnd() + "…"
}

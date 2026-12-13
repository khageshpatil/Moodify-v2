package com.moodify.app.ui.social

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moodify.app.data.social.ListeningSession
import com.moodify.app.ui.designsystem.ArtworkImage
import com.moodify.app.ui.theme.Radii
import com.moodify.app.ui.theme.Spacing

/** "42 minutes with Ananya and Kabir · 11 songs". */
fun sessionSummary(session: ListeningSession): String {
    val time = if (session.minutes >= 60) "${session.minutes / 60} h ${session.minutes % 60} min" else "${session.minutes} minutes"
    val people = when (session.people.size) {
        0 -> ""
        1 -> " with ${session.people[0]}"
        2 -> " with ${session.people[0]} and ${session.people[1]}"
        else -> " with ${session.people[0]}, ${session.people[1]} and ${session.people.size - 2} more"
    }
    val songs = if (session.songs.size == 1) "1 song" else "${session.songs.size} songs"
    return "$time$people · $songs"
}

/**
 * When a room or a long Listen along ends (IMPROVEMENT_PLAN 3.5 R3): what you shared, with a
 * way to keep it as a playlist or tell someone about it.
 */
@Composable
fun SessionCard(
    session: ListeningSession,
    onSave: (name: String) -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val defaultName = session.people.firstOrNull()?.let { "With $it" } ?: "Listening session"
    var name by rememberSaveable { mutableStateOf(defaultName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (session.wasRoom) "That was a good room" else "Thanks for listening along") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(sessionSummary(session), style = MaterialTheme.typography.bodyLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    session.songs.take(5).forEach { track ->
                        ArtworkImage(track.albumArtUrl, null, Modifier.size(44.dp), RoundedCornerShape(Radii.sm), track.id)
                    }
                }
                Spacer(Modifier.height(Spacing.xs))
                if (session.songs.isNotEmpty()) {
                    OutlinedTextField(value = name, onValueChange = { name = it.take(60) }, label = { Text("Playlist name") }, singleLine = true)
                }
            }
        },
        confirmButton = {
            if (session.songs.isNotEmpty()) {
                TextButton(onClick = { onSave(name.ifBlank { defaultName }) }) { Text("Save as playlist") }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onShare) { Text("Share") }
                TextButton(onClick = onDismiss) { Text("Done") }
            }
        },
    )
}

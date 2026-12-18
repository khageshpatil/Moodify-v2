package com.moodify.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moodify.app.AppGraph
import com.moodify.app.data.CatalogSection
import com.moodify.app.data.Track
import com.moodify.app.player.EpisodeProgress
import com.moodify.app.ui.designsystem.AuraGlow
import com.moodify.app.ui.designsystem.CatalogShelf
import com.moodify.app.ui.designsystem.EmptyState
import com.moodify.app.ui.designsystem.ErrorState
import com.moodify.app.ui.designsystem.SectionHeader
import com.moodify.app.ui.designsystem.SkeletonShelf
import com.moodify.app.ui.designsystem.TrackRow
import com.moodify.app.ui.theme.Spacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PodcastsUiState(
    /** Episodes you started and didn't finish, newest first. */
    val continueListening: List<Track> = emptyList(),
    /** YouTube Music's podcasts shelves: shows and episodes. */
    val sections: List<CatalogSection> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
)

/**
 * Podcasts (IMPROVEMENT_PLAN 3.5 R5). Moodify used to filter spoken word out everywhere; here it's
 * the point. The shelves are YouTube Music's own Podcasts page (its Home "Podcasts" chip).
 */
class PodcastsViewModel : ViewModel() {
    private val repository = AppGraph.repository
    private val _state = MutableStateFlow(PodcastsUiState())
    val state: StateFlow<PodcastsUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            val started = runCatching { continueListening() }.getOrDefault(emptyList())
            val result = runCatching { podcastShelves() }
            result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            _state.update {
                it.copy(
                    continueListening = started,
                    sections = result.getOrDefault(emptyList()),
                    isLoading = false,
                    error = result.exceptionOrNull()?.let { e -> com.moodify.app.ui.designsystem.plainError(e.message, "Couldn't load podcasts.") },
                )
            }
        }
    }

    private suspend fun podcastShelves(): List<CatalogSection> {
        val home = repository.homeForChip(null)
        val chip = home.chips.orEmpty().firstOrNull { it.title.contains("podcast", ignoreCase = true) }
        if (chip != null) {
            val page = repository.homeForChip(chip.params)
            val shelves = page.sections.filter { it.items.isNotEmpty() }
            if (shelves.isNotEmpty()) return shelves
        }
        // No Podcasts chip in this country: popular shows from search instead.
        return repository.searchCatalog("podcast", "podcast").sections.filter { it.items.isNotEmpty() }
    }

    private suspend fun continueListening(): List<Track> {
        val player = AppGraph.playbackManager
        return player.observeListeningHistory().first()
            .map { it.track }
            .distinctBy { it.id }
            .filter { EpisodeProgress.isLongForm(it) && player.episodeResumeMs(it) > 0 }
            .take(10)
    }
}

@Composable
fun PodcastsScreen(state: PodcastsUiState, bottomPadding: Dp, onBack: () -> Unit, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        AuraGlow(intensity = 0.9f, height = 360.dp)
        LazyColumn(
            contentPadding = PaddingValues(bottom = bottomPadding + Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            item(key = "header") {
                Row(
                    Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = Spacing.xs, vertical = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                    Text("Podcasts", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                }
            }
            if (state.continueListening.isNotEmpty()) {
                item(key = "continueHeader") { SectionHeader(title = "Continue listening") }
                items(state.continueListening, key = { "continue:${it.id}" }) { track ->
                    TrackRow(track = track, queueContext = listOf(track), modifier = Modifier.padding(horizontal = Spacing.gutter - Spacing.sm))
                }
            }
            when {
                state.isLoading && state.sections.isEmpty() -> items(3, key = { "skeleton$it" }) { SkeletonShelf() }
                state.error != null && state.sections.isEmpty() -> item(key = "error") {
                    ErrorState(message = state.error, onRetry = onRetry, title = "Couldn't load podcasts")
                }
                state.sections.isEmpty() -> item(key = "empty") {
                    EmptyState(icon = Icons.Rounded.Podcasts, title = "No podcasts here yet", message = "Search for a show by name instead.")
                }
                else -> items(state.sections, key = { "shelf:${it.id}:${it.title}" }) { section -> CatalogShelf(section) }
            }
        }
    }
}

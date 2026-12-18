package com.moodify.app.ui

import com.moodify.app.data.withCleanTitle
import com.moodify.app.data.isSpokenWord
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.moodify.app.data.MoodifyApiException
import com.moodify.app.data.MusicRepository
import com.moodify.app.data.InnerTubeCatalogClient
import com.moodify.app.data.CatalogLocale
import com.moodify.app.data.CatalogCacheStore
import com.moodify.app.data.SettingsStore
import com.moodify.app.data.AppSettings
import com.moodify.app.data.AudioQuality
import com.moodify.app.data.SearchSuggestions
import com.moodify.app.data.CatalogPage
import com.moodify.app.data.BrowseEndpoint
import com.moodify.app.data.mergeCatalogPages
import com.moodify.app.data.LyricsDocument
import com.moodify.app.data.LyricsParser
import com.moodify.app.data.LyricsSearchResult
import com.moodify.app.data.LocalPlaylist
import com.moodify.app.data.LyricsStore
import com.moodify.app.data.PlaylistStore
import com.moodify.app.data.Track
import com.moodify.app.player.PlaybackManager
import com.moodify.app.player.FavoriteRecord
import com.moodify.app.player.PlaybackPersistence
import com.moodify.app.player.PlaybackState
import com.moodify.app.AppGraph
import com.moodify.app.data.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A snackbar message with an optional action (e.g. Undo). */
data class UiMessage(val text: String, val actionLabel: String? = null, val action: (() -> Unit)? = null)

@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@UnstableApi
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = AppGraph.settingsStore
    private val _appSettings = MutableStateFlow(AppSettings())
    val appSettings: StateFlow<AppSettings> = _appSettings.asStateFlow()
    private val _settingsReady = MutableStateFlow(false)
    /** False until stored settings are read, so the first frame uses the user's real theme. */
    val settingsReady: StateFlow<Boolean> = _settingsReady.asStateFlow()

    init {
        // Assign the value before flipping ready, so ready never races ahead of real settings.
        viewModelScope.launch {
            // Before the first read, so the first catalogue load already uses the right country.
            runCatching { settingsStore.migrateRegionToAutomatic() }
            runCatching {
                settingsStore.migrateShareListeningDefault {
                    // Reading the identity prefs file touches disk; first start only.
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.moodify.app.data.social.IdentityStore(getApplication()).exists()
                    }
                }
            }
            settingsStore.settings.collect { settings ->
                _appSettings.value = settings
                _settingsReady.value = true
            }
        }
    }

    private val repository = AppGraph.repository
    private val persistence = AppGraph.persistence
    private val playlistStore = AppGraph.playlistStore
    private val lyricsStore = AppGraph.lyricsStore

    /** One-shot feedback for the snackbar host (confirmations, errors, undo). */
    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<UiMessage> = _messages.asSharedFlow()

    fun say(text: String, actionLabel: String? = null, action: (() -> Unit)? = null) {
        _messages.tryEmit(UiMessage(text, actionLabel, action))
    }

    /** Downloaded tracks with metadata, refreshed whenever the set of downloads changes. */
    val downloadedTracks: StateFlow<List<Track>> = playbackManagerState()
        .map { it.downloadedTrackIds }
        .distinctUntilChanged()
        .mapLatest { runCatching { AppGraph.playbackManager.downloadedTracks() }.getOrDefault(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private fun playbackManagerState() = AppGraph.playbackManager.state

    // Use the singleton. getInstance(context) ensures it is initialized with
    // an Application context before the ExoPlayer is accessed.
    val playbackManager: PlaybackManager = PlaybackManager.getInstance(application)

    val playbackState: StateFlow<PlaybackState> = playbackManager.state

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchType = MutableStateFlow<String?>(null)
    val searchType: StateFlow<String?> = _searchType.asStateFlow()

    private val _searchResults = MutableStateFlow<List<Track>>(emptyList())
    val searchResults: StateFlow<List<Track>> = _searchResults.asStateFlow()

    private val _searchSuggestions = MutableStateFlow<List<String>>(emptyList())
    val searchSuggestions: StateFlow<List<String>> = _searchSuggestions.asStateFlow()

    private val _searchCatalog = MutableStateFlow<CatalogPage?>(null)
    val searchCatalog: StateFlow<CatalogPage?> = _searchCatalog.asStateFlow()

    /** The filter the current results (or error) were fetched for, so a new chip never shows another chip's results. */
    private val _searchResultsType = MutableStateFlow<String?>(null)
    val searchResultsType: StateFlow<String?> = _searchResultsType.asStateFlow()

    private val _trendingTracks = MutableStateFlow<List<Track>>(emptyList())
    val trendingTracks: StateFlow<List<Track>> = _trendingTracks.asStateFlow()

    private val _exploreCatalog = MutableStateFlow<CatalogPage?>(null)
    val exploreCatalog: StateFlow<CatalogPage?> = _exploreCatalog.asStateFlow()

    private val _homeCatalog = MutableStateFlow<CatalogPage?>(null)
    val homeCatalog: StateFlow<CatalogPage?> = _homeCatalog.asStateFlow()

    private val _chartsCatalog = MutableStateFlow<CatalogPage?>(null)
    val chartsCatalog: StateFlow<CatalogPage?> = _chartsCatalog.asStateFlow()

    private val _moodsCatalog = MutableStateFlow<CatalogPage?>(null)
    val moodsCatalog: StateFlow<CatalogPage?> = _moodsCatalog.asStateFlow()

    private val _openedCatalog = MutableStateFlow<CatalogPage?>(null)
    val openedCatalog: StateFlow<CatalogPage?> = _openedCatalog.asStateFlow()

    private val _openedBrowseEndpoint = MutableStateFlow<BrowseEndpoint?>(null)
    private val _isLoadingBrowseMore = MutableStateFlow(false)
    val isLoadingBrowseMore: StateFlow<Boolean> = _isLoadingBrowseMore.asStateFlow()

    // Favorites are persisted with their track metadata (schema v6), so the
    // Library list survives restarts. The id set is also updated
    // optimistically on toggle so hearts flip instantly.
    private val _favoriteRecords = MutableStateFlow<List<FavoriteRecord>>(emptyList())
    private val _favoriteTrackIds = MutableStateFlow<Set<String>>(emptySet())

    // Metadata for catalog tracks seen this session. Only used to fill in
    // favorites saved before track metadata was persisted.
    private val _knownTracks = MutableStateFlow<Map<String, Track>>(emptyMap())

    val historyTracks: StateFlow<List<Track>> = playbackManager.observeListeningHistory()
        .map { entries -> entries.map { it.track } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val playlists: StateFlow<List<LocalPlaylist>> = playlistStore.observe()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Albums, YouTube playlists and artists saved to the Library, newest first. */
    val savedCollections: StateFlow<List<com.moodify.app.data.CatalogItem>> = AppGraph.savedCollections.observe()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Saves [item] to the Library, or removes it when it's already there (with Undo). */
    fun toggleSaved(item: com.moodify.app.data.CatalogItem) {
        val saved = savedCollections.value.any { it.id == item.id }
        val noun = if (item.type == "artist") "Following" else "Saved to Library"
        viewModelScope.launch {
            if (saved) {
                AppGraph.savedCollections.remove(item.id)
                say(if (item.type == "artist") "Unfollowed ${item.title}" else "Removed from Library", "Undo") { toggleSaved(item) }
            } else {
                AppGraph.savedCollections.save(item)
                say(if (item.type == "artist") "$noun ${item.title}" else noun)
            }
        }
    }

    // ── For you ───────────────────────────────────────────────────────────
    private val recommender = com.moodify.app.data.QuickPicksRecommender(
        com.moodify.app.data.InnerTubeCatalogClient(localeProvider = { AppGraph.catalogLocale }),
    )
    private val _forYouTracks = MutableStateFlow<List<Track>>(emptyList())
    /** Personal discoveries from the radios of the listener's most-played songs. */
    val forYouTracks: StateFlow<List<Track>> = _forYouTracks.asStateFlow()
    private var forYouJob: Job? = null

    fun refreshForYou() {
        forYouJob?.cancel()
        forYouJob = viewModelScope.launch {
            // Seeds are music only: a podcast's radio is more podcasts.
            val mostPlayed = runCatching { playbackManager.mostPlayedTracks(12) }.getOrDefault(emptyList()).filterNot { it.isSpokenWord }
            val seeds = com.moodify.app.data.QuickPicksRecommender.pickSeeds(
                mostPlayed = mostPlayed,
                recent = historyTracks.value.filterNot { it.isSpokenWord },
                liked = favoriteTracks.value.filterNot { it.isSpokenWord },
            )
            launch { loadPersonalShelves() }
            if (seeds.isEmpty()) return@launch
            val known = historyTracks.value.mapTo(HashSet()) { it.id } + _favoriteTrackIds.value
            val picks = runCatching { recommender.load(seeds, known) }.getOrDefault(emptyList())
            if (picks.isNotEmpty()) {
                rememberTracks(picks)
                _forYouTracks.value = picks
            }
        }
    }

    /** Liked songs, most recently liked first. */
    val favoriteTracks: StateFlow<List<Track>> = combine(
        _favoriteRecords,
        _knownTracks,
    ) { records, known ->
        records.mapNotNull { record -> (record.track ?: known[record.trackId])?.withCleanTitle()?.copy(isFavorite = true) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isLoadingCatalog = MutableStateFlow(true)
    val isLoadingCatalog: StateFlow<Boolean> = _isLoadingCatalog.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _isLoadingMore = MutableStateFlow(false)
    val isLoadingMore: StateFlow<Boolean> = _isLoadingMore.asStateFlow()

    /** Search failures only; other surfaces report through their own state. */
    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    /** Set when neither Home nor Explore could be loaded from network or cache. */
    private val _catalogError = MutableStateFlow<String?>(null)
    val catalogError: StateFlow<String?> = _catalogError.asStateFlow()

    /** True while at least one visible shelf is a cached copy because the network failed. */
    private val _catalogIsStale = MutableStateFlow(false)
    val catalogIsStale: StateFlow<Boolean> = _catalogIsStale.asStateFlow()

    /** Whether the phone is online, as Android sees it ("You're offline" is shown only when it isn't). */
    val isOnline: StateFlow<Boolean> = com.moodify.app.data.Connectivity.observe(application)
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.moodify.app.data.Connectivity.isOnline(application))

    init {
        // Back online with shelves that couldn't refresh: refresh them without being asked.
        viewModelScope.launch {
            isOnline.drop(1).filter { it }.collect { if (_catalogIsStale.value) refreshCatalog() }
        }
    }

    private val _isOpeningBrowse = MutableStateFlow(false)
    val isOpeningBrowse: StateFlow<Boolean> = _isOpeningBrowse.asStateFlow()

    /** Failure opening or paging a browse page (album, artist, playlist). */
    private val _browseError = MutableStateFlow<String?>(null)
    val browseError: StateFlow<String?> = _browseError.asStateFlow()

    private val _lyrics = MutableStateFlow<LyricsDocument?>(null)
    val lyrics: StateFlow<LyricsDocument?> = _lyrics.asStateFlow()

    private val _lyricsErrorMessage = MutableStateFlow<String?>(null)
    val lyricsErrorMessage: StateFlow<String?> = _lyricsErrorMessage.asStateFlow()

    private val _isLoadingLyrics = MutableStateFlow(false)
    val isLoadingLyrics: StateFlow<Boolean> = _isLoadingLyrics.asStateFlow()
    private val _lyricsSearchResults = MutableStateFlow<List<LyricsSearchResult>>(emptyList())
    val lyricsSearchResults: StateFlow<List<LyricsSearchResult>> = _lyricsSearchResults.asStateFlow()
    private val _isSearchingLyrics = MutableStateFlow(false)
    val isSearchingLyrics: StateFlow<Boolean> = _isSearchingLyrics.asStateFlow()
    private val _lyricsSearchErrorMessage = MutableStateFlow<String?>(null)
    val lyricsSearchErrorMessage: StateFlow<String?> = _lyricsSearchErrorMessage.asStateFlow()
    private val _isTranslatingLyrics = MutableStateFlow(false)
    val isTranslatingLyrics: StateFlow<Boolean> = _isTranslatingLyrics.asStateFlow()
    private val _lyricsActionErrorMessage = MutableStateFlow<String?>(null)
    val lyricsActionErrorMessage: StateFlow<String?> = _lyricsActionErrorMessage.asStateFlow()
    private val lyricsCache = mutableMapOf<String, LyricsDocument?>()
    private val lyricsSyncUpgradeAttempted = mutableSetOf<String>()
    private var lyricsJob: Job? = null
    private var lyricsSearchJob: Job? = null
    private var lyricsTranslationJob: Job? = null

    init {
        viewModelScope.launch {
            persistence.observeFavorites().collect { records ->
                _favoriteRecords.value = records
                _favoriteTrackIds.value = records.mapTo(mutableSetOf()) { it.trackId }
            }
        }
        // Wait for stored settings so the first fetch/cache read uses the user's locale.
        viewModelScope.launch {
            settingsReady.first { it }
            val settings = appSettings.value
            AppGraph.catalogLocale = CatalogLocale(settings.language, settings.region).normalized()
            loadTrendingTracks()
            loadCatalogSurfaces()
        }

        // Build For-you picks once there is something to base them on.
        viewModelScope.launch {
            historyTracks.first { it.isNotEmpty() }
            refreshForYou()
        }

        viewModelScope.launch {
            // Only real stored settings (after the sharing migration) reach the friends
            // connection, so an existing sharer never briefly shows as offline to friends.
            settingsReady.first { it }
            appSettings.collect { settings ->
                AppGraph.catalogLocale = CatalogLocale(settings.language, settings.region).normalized()
                playbackManager.autoplayEnabled = settings.autoplay
                playbackManager.normalizeVolume = settings.normalizeVolume
                playbackManager.audioQualityMobile = settings.audioQualityMobile
                playbackManager.audioQualityWifi = settings.audioQualityWifi
                playbackManager.pauseHistory = settings.pauseHistory
                playbackManager.setSkipSilence(settings.skipSilence)
                AppGraph.social.setShareListening(settings.sharingAt(System.currentTimeMillis()))
                AppGraph.social.setAllowAlong(settings.allowListenAlong)
                AppGraph.social.setHiddenFrom(settings.hiddenFrom)
                privateEndJob?.cancel()
                val pauseLeft = settings.privateUntilMs - System.currentTimeMillis()
                if (settings.shareListening && pauseLeft > 0) {
                    // "Listen privately for 1 hour" ends by itself.
                    privateEndJob = viewModelScope.launch {
                        kotlinx.coroutines.delay(pauseLeft)
                        settingsStore.setPrivateUntil(0)
                    }
                }
                com.moodify.app.player.DownloadWorker.wifiOnly = settings.downloadOnWifiOnly
                playbackManager.setLocale(settings.language, settings.region)
            }
        }

        viewModelScope.launch {
            playbackState
                .map { it.currentTrack?.id }
                .distinctUntilChanged()
                .collect {
                    lyricsJob?.cancel()
                    lyricsSearchJob?.cancel()
                    lyricsTranslationJob?.cancel()
                    _lyrics.value = null
                    _lyricsErrorMessage.value = null
                    _lyricsActionErrorMessage.value = null
                    _lyricsSearchResults.value = emptyList()
                    _lyricsSearchErrorMessage.value = null
                    _isSearchingLyrics.value = false
                    _isTranslatingLyrics.value = false
                    _isLoadingLyrics.value = false
                }
        }

        // A locale change is a catalog boundary, not a cosmetic preference:
        // reload region-sensitive shelves and let the Room page cache select
        // only entries written for the new language/country.
        viewModelScope.launch {
            settingsReady.first { it }
            appSettings
                .map { it.language to it.region }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    _searchResults.value = emptyList()
                    _searchCatalog.value = null
                    _exploreCatalog.value = null
                    _homeCatalog.value = null
                    _chartsCatalog.value = null
                    _moodsCatalog.value = null
                    _openedCatalog.value = null
                    _openedBrowseEndpoint.value = null
                    _isLoadingBrowseMore.value = false
                    loadTrendingTracks()
                    loadCatalogSurfaces()
                }
        }

        viewModelScope.launch {
            combine(_searchQuery, _searchType) { query, type -> query to type }
                .debounce(400)
                .collectLatest { (query, type) ->
                    if (query.isBlank()) {
                        _searchResults.value = emptyList()
                        _searchCatalog.value = null
                        _isSearching.value = false
                    } else {
                        _isSearching.value = true
                        try {
                            val page = repository.searchCatalog(query, type)
                            _searchCatalog.value = page
                            _searchResultsType.value = type
                            val results = page.sections
                                .flatMap { section -> section.items.mapNotNull { it.track } }
                                .distinctBy { it.id }
                                .take(30)
                            _searchResults.value = results.map { track ->
                                track.copy(isFavorite = _favoriteTrackIds.value.contains(track.id))
                            }
                            rememberTracks(results)
                            _errorMessage.value = null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            _searchResults.value = emptyList()
                            _searchCatalog.value = null
                            _searchResultsType.value = type
                            _errorMessage.value = readableError(e)
                        } finally {
                            _isSearching.value = false
                        }
                    }
                }
        }

        viewModelScope.launch {
            _searchQuery
                .debounce(220)
                .distinctUntilChanged()
                .collectLatest { query ->
                    if (query.isBlank()) {
                        _searchSuggestions.value = emptyList()
                    } else {
                        _searchSuggestions.value = runCatching {
                            repository.searchSuggestions(query)
                        }.getOrDefault(SearchSuggestions()).queries
                    }
                }
        }
    }

    private var catalogJob: Job? = null

    private fun loadCatalogSurfaces() {
        catalogJob?.cancel()
        catalogJob = viewModelScope.launch {
            _isLoadingCatalog.value = true
            _catalogError.value = null
            // Each surface shows its cached page immediately, then refreshes
            // from the network. Network calls are cancellable, so the timeout
            // really bounds how long a slow connection can hold a refresh.
            val surfaces = listOf(
                repository.homeCatalog() to _homeCatalog,
                repository.exploreCatalog() to _exploreCatalog,
                repository.chartsCatalog() to _chartsCatalog,
                repository.moodsAndGenresCatalog() to _moodsCatalog,
            )
            val staleFlags = BooleanArray(surfaces.size)
            val failures = surfaces.mapIndexed { index, (source, target) ->
                async {
                    val outcome = withTimeoutOrNull(CATALOG_SURFACE_TIMEOUT_MS) {
                        runCatching {
                            source.collect { result ->
                                rememberCatalogTracks(result.page)
                                // Do not overwrite a chip-filtered Home with the unfiltered page.
                                if (target === _homeCatalog && _selectedHomeChip.value != null) return@collect
                                // A cached page's paging token belongs to an old YouTube session.
                                target.value = if (result.isStale) result.page.copy(nextCursor = null) else result.page
                                if (target === _homeCatalog) result.page.chips?.takeIf { it.isNotEmpty() }?.let { _homeChips.value = it }
                                staleFlags[index] = result.isStale
                                _catalogIsStale.value = staleFlags.any { it }
                            }
                        }
                    }
                    // A timeout leaves any cached page on screen but counts as stale.
                    if (outcome == null && target.value != null) staleFlags[index] = true
                    outcome?.exceptionOrNull() ?: if (outcome == null && target.value == null) {
                        java.util.concurrent.TimeoutException("Catalog request timed out")
                    } else null
                }
            }.awaitAll()
            _catalogIsStale.value = staleFlags.any { it }
            if (_homeCatalog.value == null && _exploreCatalog.value == null) {
                _catalogError.value = failures.filterNotNull().firstOrNull()
                    ?.let { readableError(it as? Exception ?: Exception(it)) }
                    ?: "Couldn't load music right now."
            }
            _isLoadingCatalog.value = false
        }
    }

    fun refreshCatalog() {
        loadCatalogSurfaces()
        refreshForYou()
    }

    fun openBrowse(endpoint: BrowseEndpoint) {
        val browseId = endpoint.browseId ?: return
        val pageType = endpoint.pageType.orEmpty()
        val surfaceAndTitle = when {
            pageType.contains("ARTIST", ignoreCase = true) -> "artist" to "Artist"
            pageType.contains("ALBUM", ignoreCase = true) || browseId.startsWith("MPRE") -> "album" to "Album"
            pageType.contains("PLAYLIST", ignoreCase = true) || browseId.startsWith("VL") -> "playlist" to "Playlist"
            else -> "browse" to "Browse"
        }
        viewModelScope.launch {
            _isOpeningBrowse.value = true
            _browseError.value = null
            try {
                val page = repository.browseCatalog(
                    browseId = browseId,
                    params = endpoint.params,
                    surface = surfaceAndTitle.first,
                    title = surfaceAndTitle.second,
                )
                rememberCatalogTracks(page)
                _openedBrowseEndpoint.value = endpoint
                _openedCatalog.value = page
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _browseError.value = readableError(e)
            } finally {
                _isOpeningBrowse.value = false
            }
        }
    }

    fun clearBrowseError() {
        _browseError.value = null
    }

    fun closeCatalog() {
        _browseError.value = null
        _openedCatalog.value = null
        _openedBrowseEndpoint.value = null
        _isLoadingBrowseMore.value = false
    }

    fun loadMoreBrowseCatalog() {
        val current = _openedCatalog.value ?: return
        val endpoint = _openedBrowseEndpoint.value ?: return
        val browseId = endpoint.browseId ?: return
        val continuation = current.nextCursor ?: return
        if (_isLoadingBrowseMore.value) return

        viewModelScope.launch {
            _isLoadingBrowseMore.value = true
            try {
                val next = repository.browseCatalog(
                    browseId = browseId,
                    params = endpoint.params,
                    surface = current.surface,
                    title = current.title,
                    continuation = continuation,
                )
                val merged = mergeCatalogPages(current, next)
                _openedCatalog.value = merged
                rememberCatalogTracks(merged)
                _browseError.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _browseError.value = readableError(e)
            } finally {
                _isLoadingBrowseMore.value = false
            }
        }
    }

    private fun loadTrendingTracks() {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val tracks = repository.getTrendingSongs()
                _trendingTracks.value = tracks.map { track ->
                    track.copy(isFavorite = _favoriteTrackIds.value.contains(track.id))
                }
                rememberTracks(tracks)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Trending only seeds Quick picks; a failure must not surface
                // as a search error on another screen.
                _trendingTracks.value = emptyList()
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
        if (query.isBlank()) {
            _errorMessage.value = null
            // A fresh search starts unfiltered.
            _searchType.value = null
        }
    }

    fun onSearchTypeChange(type: String?) {
        _searchType.value = type
    }

    fun applySearchSuggestion(suggestion: String) = submitSearch(suggestion)

    fun setAutoplay(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutoplay(enabled) }
    }

    // ── Back up & restore ─────────────────────────────────────────────────
    /** Writes playlists, likes and saved items to [uri] (a file the user picked). */
    fun exportBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            val backup = com.moodify.app.data.LibraryBackup(
                playlists = playlists.value.map { com.moodify.app.data.LibraryBackup.BackupPlaylist(it.name, it.isPinned, it.tracks) },
                likedSongs = favoriteTracks.value,
                saved = savedCollections.value,
            )
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    getApplication<android.app.Application>().contentResolver.openOutputStream(uri, "wt")!!.use { out ->
                        out.write(backup.toJson().toByteArray(Charsets.UTF_8))
                    }
                }.isSuccess
            }
            say(
                if (ok) "Backed up ${backup.playlists.size} playlists and ${backup.likedSongs.size} liked songs"
                else "Couldn't write the backup file",
            )
        }
    }

    /** Merges a backup into the library: nothing existing is removed or duplicated. */
    fun importBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            val backup = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    getApplication<android.app.Application>().contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull()?.let(com.moodify.app.data.LibraryBackup::fromJson)
            }
            if (backup == null) {
                say("That file isn't a Moodify backup")
                return@launch
            }
            var addedSongs = 0
            backup.playlists.forEach { saved ->
                val existing = playlists.value.firstOrNull { it.name.equals(saved.name, ignoreCase = true) }
                val target = existing ?: playlistStore.create(saved.name)
                val have = existing?.tracks.orEmpty().mapTo(HashSet()) { it.id }
                saved.tracks.filter { it.id !in have }.forEach { track ->
                    playlistStore.addTrack(target.id, track)
                    addedSongs++
                }
                if (saved.isPinned) playlistStore.setPinned(target.id, true)
            }
            val newLikes = backup.likedSongs.filter { it.id !in _favoriteTrackIds.value }
            newLikes.forEach { persistence.setFavorite(it, true) }
            _favoriteTrackIds.update { it + newLikes.map(Track::id) }
            rememberTracks(newLikes)
            val savedIds = savedCollections.value.mapTo(HashSet()) { it.id }
            backup.saved.filter { it.id !in savedIds }.forEach { AppGraph.savedCollections.save(it) }
            say("Restored ${backup.playlists.size} playlists, ${newLikes.size} liked songs and ${backup.saved.size} saved items")
        }
    }

    private val _listeningStats = MutableStateFlow(com.moodify.app.data.ListeningStats())
    val listeningStats: StateFlow<com.moodify.app.data.ListeningStats> = _listeningStats.asStateFlow()

    /** "Your week in music" (IMPROVEMENT_PLAN 3.5 R5), from the last 7 days of history. */
    val weeklyRecap: StateFlow<com.moodify.app.data.WeeklyRecap?> = playbackManager.observeListeningHistory()
        .map { entries -> com.moodify.app.data.WeeklyRecap.build(entries.map { it.track to it.playedAtMs }, System.currentTimeMillis()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun loadListeningStats() {
        viewModelScope.launch {
            val plays = runCatching { playbackManager.playCounts(500) }.getOrDefault(emptyList())
            _listeningStats.value = com.moodify.app.data.ListeningStats.from(plays)
        }
    }

    private var privateEndJob: Job? = null

    fun setAllowListenAlong(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAllowListenAlong(enabled) }
    }

    /** "Listen privately for 1 hour"; [hours] 0 ends it now. */
    fun listenPrivately(hours: Int) {
        viewModelScope.launch {
            settingsStore.setPrivateUntil(if (hours <= 0) 0 else System.currentTimeMillis() + hours * 3_600_000L)
        }
    }

    fun setHiddenFrom(code: String, hidden: Boolean) {
        viewModelScope.launch { settingsStore.setHiddenFrom(code, hidden) }
    }

    fun setShareListening(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setShareListening(enabled) }
    }

    fun setSkipSilence(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setSkipSilence(enabled) }
    }

    fun setAutoDownloadLiked(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutoDownloadLiked(enabled) }
    }

    // ── Links opened from YouTube / YouTube Music ─────────────────────────
    /** Pages a link asked to open; MoodifyApp navigates and then clears it. */
    private val _linkTarget = MutableStateFlow<com.moodify.app.data.SharedLink?>(null)
    val linkTarget: StateFlow<com.moodify.app.data.SharedLink?> = _linkTarget.asStateFlow()

    fun openLink(link: com.moodify.app.data.SharedLink) {
        when (link) {
            is com.moodify.app.data.SharedLink.Song -> viewModelScope.launch {
                val track = runCatching { repository.songDetails(link.videoId) }.getOrNull()
                if (track == null) {
                    say("Couldn't open that link")
                    return@launch
                }
                rememberTracks(listOf(track))
                // Play it and keep going with its radio.
                playbackManager.startRadio(track)
            }
            else -> _linkTarget.value = link
        }
    }

    /** A friend's invite link (moodify://add/CODE) waiting to open the Add dialog. */
    private val _pendingFriendCode = MutableStateFlow<String?>(null)
    val pendingFriendCode: StateFlow<String?> = _pendingFriendCode.asStateFlow()

    fun openFriendInvite(code: String) {
        _pendingFriendCode.value = com.moodify.app.data.social.MoodifyIdentity.normalizeCode(code)
    }

    /** A browser's QR code (moodify://link/CODE?k=KEY) waiting for the Account screen. */
    /** A moodify://chat/CODE link (a message notification): open that conversation. */
    private val _pendingChat = MutableStateFlow<String?>(null)
    val pendingChat: StateFlow<String?> = _pendingChat.asStateFlow()

    fun openChat(code: String) {
        _pendingChat.value = com.moodify.app.data.social.MoodifyIdentity.normalizeCode(code)
    }

    fun consumeChat() {
        _pendingChat.value = null
    }

    /** A moodify://room/ID link that was opened: join that listening room. */
    private val _pendingRoom = MutableStateFlow<String?>(null)
    val pendingRoom: StateFlow<String?> = _pendingRoom.asStateFlow()

    fun openRoomInvite(roomId: String) {
        _pendingRoom.value = roomId.uppercase().takeIf { it.matches(Regex("[0-9A-HJKMNP-TV-Z]{6}")) }
    }

    fun consumeRoomInvite() {
        _pendingRoom.value = null
    }

    /** The listening-room sheet; kept here so it survives onboarding and recreation. */
    private val _roomSheetOpen = MutableStateFlow(false)
    val roomSheetOpen: StateFlow<Boolean> = _roomSheetOpen.asStateFlow()

    fun setRoomSheetOpen(open: Boolean) {
        _roomSheetOpen.value = open
    }

    private val _pendingDeviceLink = MutableStateFlow<Pair<String, String?>?>(null)
    val pendingDeviceLink: StateFlow<Pair<String, String?>?> = _pendingDeviceLink.asStateFlow()

    fun openDeviceLink(code: String, key: String?) {
        _pendingDeviceLink.value = code to key
    }

    fun consumeDeviceLink() {
        _pendingDeviceLink.value = null
    }

    fun consumeFriendInvite() {
        _pendingFriendCode.value = null
    }

    fun consumeLinkTarget() {
        _linkTarget.value = null
    }

    // ── Recently played albums & playlists ────────────────────────────────
    // Read off the main thread: the view model is built in MainActivity.onCreate, and a first
    // SharedPreferences read waits for the file to load from disk.
    private val recentPrefs by lazy { getApplication<android.app.Application>().getSharedPreferences("moodify_recent", android.content.Context.MODE_PRIVATE) }
    private val _recentCollections = MutableStateFlow<List<com.moodify.app.data.CatalogItem>>(emptyList())
    val recentCollections: StateFlow<List<com.moodify.app.data.CatalogItem>> = _recentCollections.asStateFlow()
    init {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val saved = loadRecentCollections()
            // A collection remembered before this load finished stays on top.
            _recentCollections.update { current -> (current + saved).distinctBy { it.id }.take(12) }
        }
    }

    private fun loadRecentCollections(): List<com.moodify.app.data.CatalogItem> = runCatching {
        val json = recentPrefs.getString("collections", null) ?: return emptyList()
        com.google.gson.Gson().fromJson(json, Array<com.moodify.app.data.CatalogItem>::class.java).toList()
    }.getOrDefault(emptyList())

    /** Remembers a collection you started playing (newest first, at most 12). */
    fun rememberCollection(item: com.moodify.app.data.CatalogItem) {
        val updated = (listOf(item) + _recentCollections.value.filterNot { it.id == item.id }).take(12)
        _recentCollections.value = updated
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            recentPrefs.edit().putString("collections", com.google.gson.Gson().toJson(updated)).apply()
        }
    }

    fun setAudioQuality(onMobileData: Boolean, quality: AudioQuality) {
        viewModelScope.launch { settingsStore.setAudioQuality(onMobileData, quality) }
    }

    fun setDownloadOnWifiOnly(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setDownloadOnWifiOnly(enabled) }
    }

    fun setPauseHistory(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setPauseHistory(enabled) }
    }

    // ── Storage (Settings) ────────────────────────────────────────────────
    private val _storage = MutableStateFlow(com.moodify.app.ui.screens.StorageUsage())
    val storage: StateFlow<com.moodify.app.ui.screens.StorageUsage> = _storage.asStateFlow()

    fun refreshStorage() {
        viewModelScope.launch {
            val dao = com.moodify.app.data.MoodifyDatabase.get(getApplication()).moodifyDao()
            _storage.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.moodify.app.ui.screens.StorageUsage(
                    downloadBytes = runCatching { dao.downloadBytes() }.getOrDefault(0L),
                    audioCacheBytes = playbackManager.audioCacheBytes(),
                    lyricsCount = runCatching { dao.lyricsCount() }.getOrDefault(0),
                )
            }
        }
    }

    fun clearAudioCache() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            playbackManager.clearAudioCache()
            refreshStorage()
            say("Song cache cleared")
        }
    }

    fun clearLyricsCache() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.moodify.app.data.MoodifyDatabase.get(getApplication()).moodifyDao().clearLyrics()
            refreshStorage()
            say("Saved lyrics cleared")
        }
    }

    fun clearCatalogCache() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.moodify.app.data.MoodifyDatabase.get(getApplication()).moodifyDao().clearCatalogPages()
            say("Offline catalogue cleared")
        }
    }

    fun setNormalizeVolume(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setNormalizeVolume(enabled) }
    }

    fun completeOnboarding(language: String, region: String, moods: List<String>, musicLanguages: List<String> = emptyList()) {
        viewModelScope.launch {
            settingsStore.completeOnboarding(language, region, moods, musicLanguages)
            // Setup ends in music (IMPROVEMENT_PLAN 3.5 R4): the first mood picked starts playing.
            moods.firstOrNull()?.let(::playMood)
        }
    }

    /** Builds playback's slow first-use parts early, so the first song doesn't wait for them. */
    fun warmUpPlayback() = playbackManager.warmUp()

    /** Plays [moodId]'s personal mix: the mood searched with your top artists and languages. */
    fun playMood(moodId: String) {
        val mood = com.moodify.app.ui.designsystem.MoodOptions.firstOrNull { it.id == moodId } ?: return
        viewModelScope.launch {
            val mix = runCatching { AppGraph.moodMixer.mix(mood.query, mood.keyword) }.getOrNull().orEmpty()
            if (mix.isEmpty()) {
                say("Couldn't load ${mood.label}. Try again from Home.")
                return@launch
            }
            playTrack(mix.first(), mix, source = "${mood.label} mix")
        }
    }

    fun setMusicLanguages(languages: List<String>) {
        viewModelScope.launch { settingsStore.setMusicLanguages(languages) }
    }

    /** Plays [track] and keeps going with its radio mix. */
    fun startRadio(track: Track) {
        playbackManager.startRadio(track)
        say("Starting radio from ${track.title}")
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsStore.setThemeMode(mode) }
    }

    /** Called when the user commits a search (keyboard action or tapping a suggestion/recent). */
    fun submitSearch(query: String) {
        val normalized = query.trim()
        if (normalized.isBlank()) return
        _searchQuery.value = normalized
        viewModelScope.launch { settingsStore.addRecentSearch(normalized) }
    }

    fun removeRecentSearch(query: String) {
        viewModelScope.launch { settingsStore.removeRecentSearch(query) }
    }

    fun clearRecentSearches() {
        viewModelScope.launch { settingsStore.clearRecentSearches() }
    }

    fun setLocale(language: String, region: String) {
        viewModelScope.launch {
            settingsStore.setLocale(language, region)
        }
    }

    fun loadMoreSearchResults() {
        val query = _searchQuery.value.trim()
        val current = _searchCatalog.value
        val cursor = current?.nextCursor
        if (query.isBlank() || cursor.isNullOrBlank() || _isLoadingMore.value) return

        viewModelScope.launch {
            _isLoadingMore.value = true
            try {
                val next = repository.searchCatalog(query, _searchType.value, cursor)
                val merged = mergeCatalogPages(current, next)
                _searchCatalog.value = merged
                val tracks = merged.sections
                    .flatMap { section -> section.items.mapNotNull { it.track } }
                    .distinctBy { it.id }
                _searchResults.value = tracks.map { track ->
                    track.copy(isFavorite = _favoriteTrackIds.value.contains(track.id))
                }
                rememberTracks(tracks)
                _errorMessage.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = readableError(e)
            } finally {
                _isLoadingMore.value = false
            }
        }
    }

    /** The artist page for [name], via an Artists-filtered search; null if none is found. */
    suspend fun findArtistEndpoint(name: String): com.moodify.app.data.BrowseEndpoint? = try {
        repository.searchCatalog(name, "artist").sections
            .flatMap { it.items }
            .firstOrNull { it.type == "artist" && !it.endpoint?.browseId.isNullOrBlank() }
            ?.endpoint
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    fun startIntent(intent: String) {
        _searchType.value = null
        _searchQuery.value = intent.trim()
    }

    val favoriteIds: StateFlow<Set<String>> get() = _favoriteTrackIds

    fun toggleFavorite(track: Track) {
        val makeFavorite = !_favoriteTrackIds.value.contains(track.id)
        _favoriteTrackIds.update { set -> if (makeFavorite) set + track.id else set - track.id }
        val metadata = _knownTracks.value[track.id] ?: track
        viewModelScope.launch { persistence.setFavorite(metadata, makeFavorite) }
        if (makeFavorite && appSettings.value.autoDownloadLiked && track.id !in playbackState.value.downloadedTrackIds) {
            com.moodify.app.player.DownloadWorker.enqueue(getApplication(), listOf(metadata), wifiOnlyOverride = true)
        }
        if (makeFavorite) say("Added to Liked songs", "Undo") { toggleFavorite(metadata) }
        else say("Removed from Liked songs", "Undo") { toggleFavorite(metadata) }
        _trendingTracks.update { list ->
            list.map { if (it.id == track.id) it.copy(isFavorite = !it.isFavorite) else it }
        }
        _searchResults.update { list ->
            list.map { if (it.id == track.id) it.copy(isFavorite = !it.isFavorite) else it }
        }
        _knownTracks.update { known ->
            val existing = known[track.id] ?: track
            known + (track.id to existing.copy(isFavorite = _favoriteTrackIds.value.contains(track.id)))
        }
    }

    fun clearHistory() {
        viewModelScope.launch { playbackManager.clearListeningHistory() }
    }

    /** Creates a playlist and, when [addTrack] is given, saves that track into it. */
    fun createPlaylist(name: String, addTrack: Track? = null) {
        val normalized = name.trim()
        if (normalized.isBlank()) return
        viewModelScope.launch {
            val playlist = playlistStore.create(normalized)
            addTrack?.let { playlistStore.addTrack(playlist.id, it) }
            say(if (addTrack != null) "Saved to $normalized" else "Created $normalized")
        }
    }

    /** Deletes a playlist, offering Undo that restores its name, songs and pin. */
    fun deletePlaylist(id: String) {
        val snapshot = playlists.value.firstOrNull { it.id == id }
        viewModelScope.launch { playlistStore.delete(id) }
        if (snapshot != null) {
            say("Deleted ${snapshot.name}", "Undo") {
                viewModelScope.launch {
                    val restored = playlistStore.create(snapshot.name)
                    snapshot.tracks.forEach { playlistStore.addTrack(restored.id, it) }
                    if (snapshot.isPinned) playlistStore.setPinned(restored.id, true)
                }
            }
        }
    }

    fun renamePlaylist(id: String, name: String) {
        val normalized = name.trim()
        if (normalized.isBlank()) return
        viewModelScope.launch { playlistStore.rename(id, normalized) }
    }

    fun setPlaylistPinned(id: String, isPinned: Boolean) {
        viewModelScope.launch { playlistStore.setPinned(id, isPinned) }
        say(if (isPinned) "Pinned to Home" else "Unpinned from Home")
    }

    fun addToPlaylist(playlistId: String, track: Track) {
        val name = playlists.value.firstOrNull { it.id == playlistId }?.name ?: "playlist"
        viewModelScope.launch { playlistStore.addTrack(playlistId, track) }
        say("Saved to $name")
    }

    fun removeFromPlaylist(playlistId: String, track: Track) {
        viewModelScope.launch { playlistStore.removeTrack(playlistId, track.id) }
        say("Removed from playlist", "Undo") { addToPlaylist(playlistId, track) }
    }

    fun removeFromQueue(index: Int) {
        val track = playbackState.value.queue.getOrNull(index) ?: return
        playbackManager.removeFromQueue(index)
        say("Removed ${track.title}", "Undo") { playbackManager.insertIntoQueue(track, index) }
    }

    /** Saves the whole queue as a new playlist. */
    /** Saves [tracks] as a new playlist called [name] (the listening-session card). */
    fun savePlaylistOf(name: String, tracks: List<Track>) {
        val normalized = name.trim()
        if (tracks.isEmpty() || normalized.isBlank()) return
        viewModelScope.launch {
            val playlist = playlistStore.create(normalized)
            tracks.forEach { playlistStore.addTrack(playlist.id, it) }
            say("Saved ${tracks.size} songs to $normalized")
        }
    }

    fun saveQueueAsPlaylist(name: String) {
        val queue = playbackState.value.queue
        val normalized = name.trim()
        if (queue.isEmpty() || normalized.isBlank()) return
        viewModelScope.launch {
            val playlist = playlistStore.create(normalized)
            queue.forEach { playlistStore.addTrack(playlist.id, it) }
            say("Saved ${queue.size} songs to $normalized")
        }
    }

    /** Queued and running background downloads. */
    val activeDownloads: StateFlow<List<com.moodify.app.player.ActiveDownload>> =
        com.moodify.app.player.DownloadWorker.observeActive(getApplication())
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun downloadTrack(track: Track) {
        if (track.id in playbackState.value.downloadedTrackIds) return
        com.moodify.app.player.DownloadWorker.enqueue(getApplication(), listOf(track))
        say("Downloading ${track.title}")
    }

    /** Downloads every song in [tracks] that is not on the device yet. */
    fun downloadAll(tracks: List<Track>, label: String) {
        val missing = tracks.filterNot { it.id in playbackState.value.downloadedTrackIds }.distinctBy { it.id }
        if (missing.isEmpty()) {
            say("$label is already available offline")
            return
        }
        com.moodify.app.player.DownloadWorker.enqueue(getApplication(), missing)
        say("Downloading ${missing.size} songs from $label")
    }

    fun deleteDownload(track: Track) {
        com.moodify.app.player.DownloadWorker.cancel(getApplication(), track.id)
        playbackManager.deleteDownload(track.id)
        say("Removed download")
    }

    // ── Home: YouTube chips, infinite shelves, personal shelves ─────────────

    private val _homeChips = MutableStateFlow<List<com.moodify.app.data.CatalogChip>>(emptyList())
    val homeChips: StateFlow<List<com.moodify.app.data.CatalogChip>> = _homeChips.asStateFlow()
    private val _selectedHomeChip = MutableStateFlow<com.moodify.app.data.CatalogChip?>(null)
    val selectedHomeChip: StateFlow<com.moodify.app.data.CatalogChip?> = _selectedHomeChip.asStateFlow()
    private val _isLoadingHomeMore = MutableStateFlow(false)
    val isLoadingHomeMore: StateFlow<Boolean> = _isLoadingHomeMore.asStateFlow()
    private var homeChipJob: Job? = null

    /** Reloads Home for one of YouTube's chips; selecting the active chip again clears it. */
    fun selectHomeChip(chip: com.moodify.app.data.CatalogChip?) {
        val target = if (chip != null && chip.params == _selectedHomeChip.value?.params) null else chip
        _selectedHomeChip.value = target
        homeChipJob?.cancel()
        homeChipJob = viewModelScope.launch {
            _isLoadingCatalog.value = true
            try {
                val page = repository.homeForChip(target?.params)
                rememberCatalogTracks(page)
                _homeCatalog.value = page
                page.chips?.takeIf { it.isNotEmpty() }?.let { _homeChips.value = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say("Couldn't load ${target?.title ?: "Home"}", "Retry") { selectHomeChip(target) }
            } finally {
                _isLoadingCatalog.value = false
            }
        }
    }

    /** Appends the next page of Home shelves (YouTube serves Home in pages). */
    fun loadMoreHome() {
        val current = _homeCatalog.value ?: return
        val cursor = current.nextCursor?.takeIf { it.isNotBlank() } ?: return
        if (_isLoadingHomeMore.value) return
        viewModelScope.launch {
            _isLoadingHomeMore.value = true
            try {
                val next = repository.homeContinuation(cursor, current.visitorData)
                rememberCatalogTracks(next)
                // A continuation only adds shelves; keep the chips and title.
                _homeCatalog.value = current.copy(
                    sections = (current.sections + next.sections).distinctBy { "${it.id}:${it.title}" },
                    nextCursor = next.nextCursor,
                    visitorData = current.visitorData,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MoodifyHome", "continuation failed: ${e.message}")
                // Leave the cursor so the next scroll retries.
            } finally {
                _isLoadingHomeMore.value = false
            }
        }
    }

    /** Personal Home shelves built from the listener's own play history. */
    data class PersonalShelves(
        val keepListening: List<Track> = emptyList(),
        val forgotten: List<Track> = emptyList(),
        val becauseArtist: String? = null,
        val becauseTracks: List<Track> = emptyList(),
    )

    private val _personalShelves = MutableStateFlow(PersonalShelves())
    val personalShelves: StateFlow<PersonalShelves> = _personalShelves.asStateFlow()

    private suspend fun loadPersonalShelves() {
        val mostPlayed = runCatching { playbackManager.mostPlayedTracks(40) }.getOrDefault(emptyList()).filterNot { it.isSpokenWord }
        val threeWeeksAgo = System.currentTimeMillis() - 21L * 24 * 60 * 60 * 1000
        val forgotten = runCatching { playbackManager.forgottenTracks(threeWeeksAgo, minPlays = 2, limit = 12) }
            .getOrDefault(emptyList()).filterNot { it.isSpokenWord }
        // The artist the listener plays most (by first-billed name).
        val topArtist = mostPlayed
            .mapNotNull { track -> com.moodify.app.data.QuickPicksRanker.artistKeys(track.artist).firstOrNull()?.let { it to track } }
            .groupBy({ it.first }, { it.second })
            .maxByOrNull { it.value.size }
            ?.takeIf { it.value.size >= 2 }
        var becauseTracks = emptyList<Track>()
        var becauseArtist: String? = null
        if (topArtist != null) {
            val seed = topArtist.value.first()
            val radio = runCatching { repository.upNext(seed.id, "RDAMVM${seed.id}").tracks }.getOrDefault(emptyList())
            becauseTracks = radio.filterNot { candidate ->
                com.moodify.app.data.QuickPicksRanker.artistKeys(candidate.artist).contains(topArtist.key)
            }.take(15)
            becauseArtist = seed.artist.split(",", "&").first().trim()
            rememberTracks(becauseTracks)
        }
        _personalShelves.value = PersonalShelves(
            keepListening = mostPlayed.take(12),
            forgotten = forgotten,
            becauseArtist = becauseArtist.takeIf { becauseTracks.isNotEmpty() },
            becauseTracks = becauseTracks,
        )
    }

    // ── Related music for the playing song ─────────────────────────────────

    data class RelatedState(val trackId: String? = null, val page: CatalogPage? = null, val isLoading: Boolean = false)

    private val _related = MutableStateFlow(RelatedState())
    val related: StateFlow<RelatedState> = _related.asStateFlow()

    /** Loads YouTube Music's "Related" page (similar songs, artists, albums) for [track]. */
    fun loadRelated(track: Track) {
        if (_related.value.trackId == track.id && (_related.value.page != null || _related.value.isLoading)) return
        _related.value = RelatedState(trackId = track.id, isLoading = true)
        viewModelScope.launch {
            val page = runCatching {
                val relatedId = repository.upNext(track.id).relatedBrowseId ?: return@runCatching null
                repository.browseCatalog(browseId = relatedId, surface = "browse", title = "Related")
            }.getOrNull()
            page?.let(::rememberCatalogTracks)
            if (_related.value.trackId == track.id) _related.value = RelatedState(track.id, page, isLoading = false)
        }
    }

    fun setSleepTimer(minutes: Int?) {
        playbackManager.setSleepTimer(minutes)
        say(
            when (minutes) {
                null -> "Sleep timer off"
                0 -> "Pausing at the end of this song"
                else -> "Pausing in $minutes min"
            },
        )
    }

    fun playTrack(track: Track, queue: List<Track>, source: String? = null) {
        playbackManager.playTrack(track, queue, source)
    }

    fun playNext(track: Track) {
        if (playbackState.value.currentTrack == null) {
            playbackManager.playTrack(track, listOf(track))
            return
        }
        playbackManager.addToQueue(track, playNext = true)
        say("Playing next: ${track.title}")
    }

    fun addToQueue(track: Track) {
        if (playbackState.value.currentTrack == null) {
            playbackManager.playTrack(track, listOf(track))
            return
        }
        playbackManager.addToQueue(track, playNext = false)
        say("Added to queue")
    }

    fun loadLyrics(track: Track, forceRefresh: Boolean = false) {
        if (forceRefresh) {
            lyricsCache.remove(track.id)
            lyricsSyncUpgradeAttempted.remove(track.id)
            lyricsJob?.cancel()
        }
        var fallbackDocument = lyricsCache[track.id]
        var upgradeAlreadyReserved = false
        if (lyricsCache.containsKey(track.id)) {
            _lyrics.value = fallbackDocument
            _lyricsErrorMessage.value = null
            _isLoadingLyrics.value = false
            if (fallbackDocument == null || !shouldAutoUpgradeLyrics(fallbackDocument) ||
                !lyricsSyncUpgradeAttempted.add(track.id)
            ) return
            upgradeAlreadyReserved = true
        }

        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            _isLoadingLyrics.value = fallbackDocument == null
            if (fallbackDocument == null) _lyrics.value = null
            _lyricsErrorMessage.value = null
            try {
                if (!forceRefresh && fallbackDocument == null) {
                    fallbackDocument = lyricsStore.read(track.id)
                    fallbackDocument?.let { cached ->
                        lyricsCache[track.id] = cached
                        if (playbackState.value.currentTrack?.id == track.id) {
                            _lyrics.value = cached
                            _isLoadingLyrics.value = false
                        }
                    }
                }

                if (fallbackDocument != null) {
                    if (!shouldAutoUpgradeLyrics(fallbackDocument!!)) return@launch
                    if (!upgradeAlreadyReserved && !lyricsSyncUpgradeAttempted.add(track.id)) return@launch
                } else {
                    // A missing or freshly fetched plain result is checked once
                    // per ViewModel session. The explicit Refresh action resets
                    // this marker and lets the user retry immediately.
                    if (!upgradeAlreadyReserved && !lyricsSyncUpgradeAttempted.add(track.id)) return@launch
                }

                val fetched = repository.getLyrics(track) ?: youTubeMusicLyrics(track)
                // Keep already displayed/cacheable lyrics during provider
                // failures or when no better timed candidate exists.
                val document = if (fetched?.isSynced == true || fallbackDocument == null) {
                    fetched
                } else {
                    fallbackDocument
                }
                lyricsCache[track.id] = document
                document?.let { lyricsStore.write(track.id, it) }
                if (playbackState.value.currentTrack?.id == track.id) {
                    _lyrics.value = document
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (fallbackDocument == null && playbackState.value.currentTrack?.id == track.id) {
                    _lyricsErrorMessage.value = "Lyrics are temporarily unavailable. Try again later."
                }
            } finally {
                if (playbackState.value.currentTrack?.id == track.id) {
                    _isLoadingLyrics.value = false
                }
            }
        }
    }

    /** YouTube Music's own (plain) lyrics, used when no lyrics provider has the song. */
    private suspend fun youTubeMusicLyrics(track: Track): LyricsDocument? = runCatching {
        val lyricsId = repository.upNext(track.id).lyricsBrowseId ?: return@runCatching null
        val text = repository.youTubeLyrics(lyricsId) ?: return@runCatching null
        // YouTube appends a "Source: ..." credit line; keep it out of the lyrics.
        val body = text.lines().filterNot { it.trim().startsWith("Source:", ignoreCase = true) }.joinToString("\n")
        LyricsParser.parse(body, source = "YouTube Music")
    }.getOrNull()

    private fun shouldAutoUpgradeLyrics(document: LyricsDocument): Boolean =
        !document.isSynced &&
            !document.source.contains("selected", ignoreCase = true) &&
            !document.source.contains("edited", ignoreCase = true) &&
            !document.source.contains("translated", ignoreCase = true)

    fun refreshLyrics(track: Track) = loadLyrics(track, forceRefresh = true)

    fun searchLyrics(track: Track, title: String, artist: String) {
        lyricsSearchJob?.cancel()
        lyricsSearchJob = viewModelScope.launch {
            _isSearchingLyrics.value = true
            _lyricsSearchErrorMessage.value = null
            _lyricsSearchResults.value = emptyList()
            try {
                val results = repository.searchLyrics(track, title.trim(), artist.trim())
                _lyricsSearchResults.value = results
                if (results.isEmpty()) _lyricsSearchErrorMessage.value = "No matching lyrics found. Try another title or artist."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _lyricsSearchErrorMessage.value = "Lyrics search is temporarily unavailable. Try again."
            } finally {
                _isSearchingLyrics.value = false
            }
        }
    }

    fun selectLyricsSearchResult(track: Track, result: LyricsSearchResult) {
        val document = result.document.copy(source = "${result.document.source} · selected")
        lyricsCache[track.id] = document
        lyricsSyncUpgradeAttempted.add(track.id)
        lyricsStoreWrite(track.id, document)
        if (playbackState.value.currentTrack?.id == track.id) {
            _lyrics.value = document
            _lyricsErrorMessage.value = null
        }
        _lyricsSearchResults.value = emptyList()
        _lyricsSearchErrorMessage.value = null
    }

    fun saveLyrics(track: Track, rawLyrics: String) {
        val document = LyricsParser.parse(rawLyrics, source = "Edited")
        if (document == null) {
            _lyricsActionErrorMessage.value = "Add lyrics text or timed LRC lines before saving."
            return
        }
        lyricsCache[track.id] = document
        lyricsSyncUpgradeAttempted.add(track.id)
        lyricsStoreWrite(track.id, document)
        if (playbackState.value.currentTrack?.id == track.id) {
            _lyrics.value = document
            _lyricsErrorMessage.value = null
            _lyricsActionErrorMessage.value = null
        }
    }

    fun translateLyrics(track: Track, targetLanguage: String) {
        val original = _lyrics.value ?: return
        lyricsTranslationJob?.cancel()
        lyricsTranslationJob = viewModelScope.launch {
            _isTranslatingLyrics.value = true
            _lyricsActionErrorMessage.value = null
            try {
                val translated = repository.translateLyrics(original, targetLanguage)
                lyricsCache[track.id] = translated
                lyricsStore.write(track.id, translated)
                if (playbackState.value.currentTrack?.id == track.id) _lyrics.value = translated
                settingsStore.setShowLyricsTranslation(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _lyricsActionErrorMessage.value = com.moodify.app.ui.designsystem.plainError(
                    e.message, "Translation is temporarily unavailable. Try again.",
                )
            } finally {
                _isTranslatingLyrics.value = false
            }
        }
    }

    fun setLyricsSyncOffset(offsetMs: Int) {
        viewModelScope.launch { settingsStore.setLyricsSyncOffset(offsetMs) }
    }

    fun setShowLyricsControls(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setShowLyricsControls(enabled) }
    }

    fun setShowLyricsTranslation(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setShowLyricsTranslation(enabled) }
    }

    fun setShowLyricsRomanization(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setShowLyricsRomanization(enabled) }
    }

    private fun lyricsStoreWrite(trackId: String, document: LyricsDocument) {
        viewModelScope.launch { lyricsStore.write(trackId, document) }
    }

    private fun readableError(e: Exception): String = when (e) {
        is MoodifyApiException -> com.moodify.app.ui.designsystem.plainError(e.message, "The music service is unavailable. Try again in a moment.")
        else -> com.moodify.app.ui.designsystem.plainError(e.message, "Couldn't reach the music service. Check your connection and try again.")
    }

    private companion object {
        const val CATALOG_SURFACE_TIMEOUT_MS = 15_000L
    }

    private fun rememberTracks(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        _knownTracks.update { known ->
            known + tracks.associateBy { it.id }.mapValues { (_, track) ->
                track.copy(isFavorite = _favoriteTrackIds.value.contains(track.id))
            }
        }
    }

    private fun rememberCatalogTracks(page: CatalogPage) {
        rememberTracks(
            page.sections.flatMap { section -> section.items.mapNotNull { it.track } } +
                page.actions.mapNotNull { it.track }
        )
    }

    // ViewModel is not responsible for releasing PlaybackManager —
    // it is a singleton tied to the process lifetime.
    override fun onCleared() {
        super.onCleared()
    }
}

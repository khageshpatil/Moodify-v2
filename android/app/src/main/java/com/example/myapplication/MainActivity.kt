package com.moodify.app

import kotlinx.coroutines.flow.collectLatest
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.moodify.app.data.BrowseEndpoint
import com.moodify.app.data.MoodifyLink
import com.moodify.app.data.MoodifyLinks
import com.moodify.app.data.ThemeMode
import com.moodify.app.data.Track
import com.moodify.app.data.isSpokenWord
import com.moodify.app.player.MoodifyPlaybackService
import com.moodify.app.player.PlaybackManager
import com.moodify.app.ui.MainViewModel
import com.moodify.app.ui.components.FullScreenLyricsScreen
import com.moodify.app.ui.designsystem.LocalDownloadedIds
import com.moodify.app.ui.designsystem.LocalFavoriteIds
import com.moodify.app.ui.designsystem.LocalMoodifyActions
import com.moodify.app.ui.designsystem.LocalMoodifyIsDark
import com.moodify.app.ui.designsystem.LocalNowPlaying
import com.moodify.app.ui.designsystem.MoodifyActions
import com.moodify.app.ui.designsystem.NowPlaying
import com.moodify.app.ui.designsystem.musicOnly
import com.moodify.app.ui.navigation.BrowseRoute
import com.moodify.app.ui.navigation.DownloadsRoute
import com.moodify.app.ui.navigation.HistoryRoute
import com.moodify.app.ui.navigation.HomeRoute
import com.moodify.app.ui.navigation.LibraryRoute
import com.moodify.app.ui.navigation.LikedRoute
import com.moodify.app.ui.navigation.PlaylistRoute
import com.moodify.app.ui.navigation.SearchRoute
import com.moodify.app.ui.navigation.SettingsRoute
import com.moodify.app.ui.player.FullPlayer
import com.moodify.app.ui.player.FullPlayerActions
import com.moodify.app.ui.player.MainTab
import com.moodify.app.ui.player.MiniPlayer
import com.moodify.app.ui.player.MiniPlayerHeight
import com.moodify.app.ui.player.MoodifyNavBar
import com.moodify.app.ui.player.NavBarHeight
import com.moodify.app.ui.player.PlayerMoreSheet
import com.moodify.app.ui.player.PlaylistPickerSheet
import com.moodify.app.ui.player.QueueSheet
import com.moodify.app.ui.player.SleepTimerSheet
import com.moodify.app.ui.player.TrackActionsSheet
import com.moodify.app.ui.player.rememberPlayerSheetState
import com.moodify.app.ui.screens.BrowseScreen
import com.moodify.app.ui.screens.BrowseViewModel
import com.moodify.app.ui.screens.HomeScreen
import com.moodify.app.ui.screens.HomeUiState
import com.moodify.app.ui.screens.LibraryScreen
import com.moodify.app.ui.screens.PlaylistScreen
import com.moodify.app.ui.screens.SearchScreen
import com.moodify.app.ui.screens.SearchUiState
import com.moodify.app.ui.screens.SettingsActions
import com.moodify.app.ui.screens.SettingsScreen
import com.moodify.app.ui.screens.TrackCollection
import com.moodify.app.ui.screens.TrackCollectionScreen
import com.moodify.app.ui.theme.MoodifyTheme
import com.moodify.app.ui.theme.Motion
import com.moodify.app.ui.theme.PlayerTheme
import com.moodify.app.ui.theme.Spacing
import com.moodify.app.ui.theme.rememberArtworkColors
import kotlinx.coroutines.launch

@UnstableApi
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Hold the splash until stored settings load, so light-theme users
        // never see a flash of the default dark theme.
        val mainViewModel: MainViewModel by viewModels()
        splash.setKeepOnScreenCondition { !mainViewModel.settingsReady.value }

        val playbackManager = PlaybackManager.getInstance(applicationContext)
        // PlaybackManager calls this when playback begins so the foreground
        // service keeps the process alive when the app is backgrounded.
        playbackManager.serviceStarter = {
            val serviceIntent = Intent(this, MoodifyPlaybackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )

        // Only a fresh launch: a restored activity or one reopened from Recents
        // still carries its original link (e.g. an old room invite).
        val fromHistory = intent?.flags?.and(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (savedInstanceState == null && !fromHistory) handleLink(intent, mainViewModel)

        setContent {
            val viewModel = mainViewModel
            // Nothing is drawn until stored settings are known (the splash covers it). Drawing with the
            // defaults first showed the welcome screens to returning users, then cross-faded to Home
            // while Home's heavy first frame stalled the fade: seconds of onboarding on every cold start.
            val ready by viewModel.settingsReady.collectAsStateWithLifecycle()
            if (!ready) return@setContent
            val settings by viewModel.appSettings.collectAsStateWithLifecycle()
            val playback by viewModel.playbackState.collectAsStateWithLifecycle()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
            val artwork = rememberArtworkColors(playback.currentTrack?.albumArtUrl, darkTheme)
            MoodifyTheme(darkTheme = darkTheme, artwork = artwork) {
                CompositionLocalProvider(LocalMoodifyIsDark provides darkTheme) {
                    androidx.compose.animation.Crossfade(targetState = settings.onboardingDone, label = "onboarding") { done ->
                        if (done) {
                            MoodifyApp(viewModel)
                        } else {
                            // While language and mood are being chosen, get playback ready.
                            androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.warmUpPlayback() }
                            com.moodify.app.ui.screens.OnboardingScreen(onFinish = viewModel::completeOnboarding)
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // The live social connection only runs while Moodify is on screen.
        com.moodify.app.AppGraph.social.setForeground(true)
    }

    override fun onStop() {
        com.moodify.app.AppGraph.social.setForeground(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val mainViewModel: MainViewModel by viewModels()
        handleLink(intent, mainViewModel)
    }

    /** Opens Moodify links (invites, rooms) and YouTube / YouTube Music links (tapped or shared) inside Moodify. */
    private fun handleLink(intent: Intent?, viewModel: MainViewModel) {
        if (intent?.action == Intent.ACTION_VIEW) {
            MoodifyLinks.parse(intent.dataString)?.let { link -> openMoodifyLink(link, viewModel); return }
        }
        val text = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        com.moodify.app.data.SharedLinks.parse(text)?.let(viewModel::openLink)
    }

    private fun openMoodifyLink(link: MoodifyLink, viewModel: MainViewModel) {
        when (link) {
            is MoodifyLink.AddFriend -> {
                viewModel.openFriendInvite(link.code)
                // A link from a friend shouldn't start music by itself (a quiet room, headphones
                // out): offer the song instead.
                link.song?.let { song ->
                    val track = song.toTrack()
                    viewModel.say("A friend shared “${track.title}”", "Play") { viewModel.playTrack(track, listOf(track)) }
                }
            }
            is MoodifyLink.Chat -> viewModel.openChat(link.code)
            is MoodifyLink.LinkDevice -> viewModel.openDeviceLink(link.linkId, link.key)
            is MoodifyLink.Room -> {
                // Room codes are single-use, so a link Android replays later (task
                // relaunch, Recents) is always stale: join from each link once. "Once" means once
                // it worked (recorded when the room connects), so a first try that failed offline
                // can be tapped again.
                val roomId = link.roomId.uppercase()
                val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
                val handled = prefs.getStringSet(KEY_HANDLED_ROOM_LINKS, emptySet()).orEmpty()
                if (roomId in handled) return
                viewModel.openRoomInvite(roomId)
                if (viewModel.pendingRoom.value == null) viewModel.say("That room link doesn't look right.")
            }
        }
    }
}

/** Remembers whether we have already asked for notification permission. */
private const val PREFS = "moodify_ui"
private const val KEY_HANDLED_ROOM_LINKS = "handled_room_links"
private const val KEY_ASKED_NOTIFICATIONS = "asked_notifications"
private const val ARTIST_PAGE_TYPE = "MUSIC_PAGE_TYPE_ARTIST"
private val NON_MUSIC_CHIPS = listOf("Podcast", "Audiobook")

/** "Playing from …" label for a queue started on the screen that's showing now. */
private fun playSourceFor(navController: androidx.navigation.NavController, viewModel: MainViewModel): String? {
    val entry = navController.currentBackStackEntry ?: return null
    val destination = entry.destination
    return when {
        destination.hasRoute(HomeRoute::class) -> "Home"
        destination.hasRoute(SearchRoute::class) ->
            viewModel.searchQuery.value.trim().takeIf(String::isNotBlank)?.let { "Search · $it" } ?: "Search"
        destination.hasRoute(LikedRoute::class) -> "Liked songs"
        destination.hasRoute(DownloadsRoute::class) -> "Downloads"
        destination.hasRoute(HistoryRoute::class) -> "History"
        destination.hasRoute(PlaylistRoute::class) -> {
            val id = entry.toRoute<PlaylistRoute>().id
            viewModel.playlists.value.firstOrNull { it.id == id }?.name
        }
        destination.hasRoute(BrowseRoute::class) -> entry.toRoute<BrowseRoute>().title.takeIf(String::isNotBlank)
        destination.hasRoute(com.moodify.app.ui.navigation.MoodRoute::class) -> {
            val id = entry.toRoute<com.moodify.app.ui.navigation.MoodRoute>().id
            com.moodify.app.ui.designsystem.MoodOptions.firstOrNull { it.id == id }?.let { "${it.label} mood" }
        }
        else -> null
    }
}

@UnstableApi
@Composable
fun MoodifyApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val sheet = rememberPlayerSheetState()
    val snackbar = remember { SnackbarHostState() }
    val manager = viewModel.playbackManager

    val settings by viewModel.appSettings.collectAsStateWithLifecycle()
    val playback by viewModel.playbackState.collectAsStateWithLifecycle()
    val diagnostics by manager.diagnostics.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val favorites by viewModel.favoriteTracks.collectAsStateWithLifecycle()
    val history by viewModel.historyTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val downloads by viewModel.downloadedTracks.collectAsStateWithLifecycle()
    val trending by viewModel.trendingTracks.collectAsStateWithLifecycle()
    val forYou by viewModel.forYouTracks.collectAsStateWithLifecycle()
    val personal by viewModel.personalShelves.collectAsStateWithLifecycle()
    val homeChips by viewModel.homeChips.collectAsStateWithLifecycle()
    val selectedChip by viewModel.selectedHomeChip.collectAsStateWithLifecycle()
    val isLoadingHomeMore by viewModel.isLoadingHomeMore.collectAsStateWithLifecycle()
    val activeDownloads by viewModel.activeDownloads.collectAsStateWithLifecycle()
    val related by viewModel.related.collectAsStateWithLifecycle()
    val homeCatalog by viewModel.homeCatalog.collectAsStateWithLifecycle()
    val chartsCatalog by viewModel.chartsCatalog.collectAsStateWithLifecycle()
    val moodsCatalog by viewModel.moodsCatalog.collectAsStateWithLifecycle()
    val exploreCatalog by viewModel.exploreCatalog.collectAsStateWithLifecycle()
    val isLoadingCatalog by viewModel.isLoadingCatalog.collectAsStateWithLifecycle()
    val catalogStale by viewModel.catalogIsStale.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val catalogError by viewModel.catalogError.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchType by viewModel.searchType.collectAsStateWithLifecycle()
    val searchCatalog by viewModel.searchCatalog.collectAsStateWithLifecycle()
    val searchResultsType by viewModel.searchResultsType.collectAsStateWithLifecycle()
    val previewingId by viewModel.playbackManager.previewTrackId.collectAsStateWithLifecycle()
    val savedCollections by viewModel.savedCollections.collectAsStateWithLifecycle()
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val recentCollections by viewModel.recentCollections.collectAsStateWithLifecycle()
    // Albums, playlists and artists opened from a shared link.
    val linkTarget by viewModel.linkTarget.collectAsStateWithLifecycle()
    LaunchedEffect(linkTarget) {
        val target = linkTarget ?: return@LaunchedEffect
        val route = when (target) {
            is com.moodify.app.data.SharedLink.Playlist -> BrowseRoute("VL" + target.playlistId, null, "MUSIC_PAGE_TYPE_PLAYLIST", "")
            is com.moodify.app.data.SharedLink.Album -> BrowseRoute(target.browseId, null, "MUSIC_PAGE_TYPE_ALBUM", "")
            is com.moodify.app.data.SharedLink.Artist -> BrowseRoute(target.channelId, null, ARTIST_PAGE_TYPE, "")
            is com.moodify.app.data.SharedLink.Song -> null
        }
        viewModel.consumeLinkTarget()
        route?.let { navController.navigate(it) }
    }
    val suggestions by viewModel.searchSuggestions.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.isLoadingMore.collectAsStateWithLifecycle()
    val searchError by viewModel.errorMessage.collectAsStateWithLifecycle()

    // ── Sheets & overlays ──────────────────────────────────────────────────
    var menuTrack by remember { mutableStateOf<Track?>(null) }
    var menuPlaylistId by remember { mutableStateOf<String?>(null) }
    var pickerTrack by remember { mutableStateOf<Track?>(null) }
    // "Send to a friend": a song or a collection waiting for a friend to be picked.
    var sendTrack by remember { mutableStateOf<Track?>(null) }
    var sendCollection by remember { mutableStateOf<com.moodify.app.data.CatalogItem?>(null) }
    var sendPlaylist by remember { mutableStateOf<com.moodify.app.data.LocalPlaylist?>(null) }
    val friendsViewModel: com.moodify.app.ui.social.FriendsViewModel = viewModel()
    val social by friendsViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(friendsViewModel) { friendsViewModel.messages.collect { snackbar.showSnackbar(it) } }
    // "Couldn't play X. Skipped." and other one-off messages from the player. The newest
    // replaces the one showing, so a run of skipped songs doesn't queue up a minute of messages.
    LaunchedEffect(manager) { manager.notices.collectLatest { snackbar.showSnackbar(it) } }
    val pendingFriendCode by viewModel.pendingFriendCode.collectAsStateWithLifecycle()
    val pendingDeviceLinkNav by viewModel.pendingDeviceLink.collectAsStateWithLifecycle()
    LaunchedEffect(pendingDeviceLinkNav) {
        if (pendingDeviceLinkNav != null) navController.navigate(com.moodify.app.ui.navigation.AccountRoute) { launchSingleTop = true }
    }
    val pendingChat by viewModel.pendingChat.collectAsStateWithLifecycle()
    // A message while you're in the app (not in that chat): a banner, not a notification.
    LaunchedEffect(Unit) {
        com.moodify.app.AppGraph.social.inAppMessages.collectLatest { m -> // a newer message replaces the banner
            val result = snackbar.showSnackbar(
                message = "${m.name}: ${m.preview}",
                actionLabel = "Open",
                duration = androidx.compose.material3.SnackbarDuration.Long,
            )
            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                navController.navigate(com.moodify.app.ui.navigation.ChatRoute(m.peer)) { launchSingleTop = true }
            }
        }
    }
    // A download that gave up says so, with a way to try again.
    LaunchedEffect(Unit) {
        com.moodify.app.player.DownloadWorker.failures.collect { failure ->
            val reason = if (failure.noSpace) "Your phone is almost out of space." else "Check your connection."
            val result = snackbar.showSnackbar(
                message = "Couldn't download ${failure.track.title}. $reason",
                actionLabel = if (failure.noSpace) null else "Retry",
                duration = androidx.compose.material3.SnackbarDuration.Long,
            )
            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) viewModel.downloadTrack(failure.track)
        }
    }
    val unreadChats by remember { com.moodify.app.AppGraph.social.unreadTotal() }.collectAsStateWithLifecycle(0)
    // The Friends tab badge counts friend requests too: they're otherwise only a notification.
    val unreadMessages = unreadChats + social.lists.incoming.size
    // A few seconds after the app opens, build the slow first-play parts so the first tap is quick.
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(4_000)
        viewModel.warmUpPlayback()
    }
    // A newer version on GitHub? Asked at most daily; Settings › About checks on demand.
    LaunchedEffect(Unit) { com.moodify.app.AppGraph.updates.check() }
    LaunchedEffect(pendingChat) {
        val code = pendingChat ?: return@LaunchedEffect
        viewModel.consumeChat()
        navController.navigate(com.moodify.app.ui.navigation.ChatRoute(code)) { launchSingleTop = true }
    }
    val conversations by remember { com.moodify.app.AppGraph.social.conversations() }.collectAsStateWithLifecycle(emptyList())
    LaunchedEffect(pendingFriendCode) {
        if (pendingFriendCode != null) navController.navigate(com.moodify.app.ui.navigation.FriendsRoute) { launchSingleTop = true }
    }
    // Listen together (M4)
    val room by friendsViewModel.room.collectAsStateWithLifecycle()
    val lastSession by friendsViewModel.lastSession.collectAsStateWithLifecycle()
    // Reactions from friends you listen along with: shown over the cover for a few seconds.
    val reactions = remember { androidx.compose.runtime.mutableStateListOf<com.moodify.app.data.social.AlongReaction>() }
    LaunchedEffect(friendsViewModel) {
        friendsViewModel.reactions.collect { reaction ->
            reactions += reaction
            launch { kotlinx.coroutines.delay(3_500); reactions.remove(reaction) }
        }
    }
    // Taking over playback ends Listen along; offer to go back.
    LaunchedEffect(friendsViewModel) {
        friendsViewModel.stoppedAlong.collect { (code, name) ->
            val result = snackbar.showSnackbar("Stopped listening along with $name", actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) friendsViewModel.listenAlongAgain(code, name)
        }
    }
    // A room link counts as used only once the room has connected.
    LaunchedEffect(room?.roomId, room?.connected) {
        val joined = room?.takeIf { it.connected && it.roomId.isNotBlank() } ?: return@LaunchedEffect
        val prefs = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        val handled = prefs.getStringSet(KEY_HANDLED_ROOM_LINKS, emptySet()).orEmpty()
        if (joined.roomId !in handled) {
            prefs.edit().putStringSet(KEY_HANDLED_ROOM_LINKS, (handled + joined.roomId).toList().takeLast(50).toSet()).apply()
        }
    }
    val showRoom by viewModel.roomSheetOpen.collectAsStateWithLifecycle()
    val pendingRoom by viewModel.pendingRoom.collectAsStateWithLifecycle()
    LaunchedEffect(pendingRoom) {
        pendingRoom?.let { roomId ->
            if (room?.roomId != roomId) friendsViewModel.joinRoom(roomId)
            viewModel.setRoomSheetOpen(true)
            viewModel.consumeRoomInvite()
        }
    }
    var showQueue by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    // "Similar music" for any song: the player row, the song menu or the queue.
    var relatedTrack by remember { mutableStateOf<Track?>(null) }
    fun showSimilar(track: Track) {
        viewModel.loadRelated(track)
        relatedTrack = track
    }

    // One-tap Send (IMPROVEMENT_PLAN 3.5): friends ordered by your most recent chat.
    val recentPeers by friendsViewModel.recentPeers.collectAsStateWithLifecycle()
    val sendTargets = remember(social.lists.friends, recentPeers) {
        val byCode = social.lists.friends.associateBy { it.code }
        (recentPeers.mapNotNull { byCode[it] } + social.lists.friends).distinctBy { it.code }
    }
    // The player's Send goes straight to someone only once you've chatted with a friend.
    val hasRecentChat = recentPeers.any { code -> social.lists.friends.any { it.code == code } }

    /** A web link that plays [track] and offers to add you: the invite for people with no friends here yet. */
    fun inviteWithSong(code: String, track: Track) {
        val link = com.moodify.app.data.MoodifyLinks.addFriendWithSong(code, com.moodify.app.data.SongRef(track.id, track.title, track.artist))
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Listen to ${track.title} by ${track.artist} with me on Moodify: $link")
        }
        context.startActivity(Intent.createChooser(intent, "Invite a friend"))
    }

    /** Sends [track] to [friend] after a short Undo window; with nobody recent, opens the friend picker. */
    fun quickSend(track: Track, friend: com.moodify.app.data.social.SocialUser?) {
        when {
            friend != null -> {
                val pending = friendsViewModel.sendTrackWithUndo(friend, track)
                scope.launch {
                    val result = snackbar.showSnackbar("Sent to ${friend.displayName}", actionLabel = "Undo", duration = SnackbarDuration.Short)
                    if (result == SnackbarResult.ActionPerformed) {
                        pending.cancel()
                        snackbar.showSnackbar("Not sent")
                    }
                }
            }
            else -> sendTrack = track
        }
    }
    var showLyrics by remember { mutableStateOf(false) }
    var searchFocusKey by rememberSaveable { mutableIntStateOf(0) }
    var selectedTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    // Bumped when the tab you're already on is tapped again: its list scrolls to the top.
    val tabReselects = remember { androidx.compose.runtime.mutableStateMapOf<MainTab, Int>() }

    // ── Notification permission: asked where it means something ──────────
    // Not at the first song (a dialog over music that is just starting). The one thing that needs
    // it is friends' messages and songs, so the question comes once you have a friend, with a
    // line saying why; Friends also shows a row if alerts are off (FriendsKit.AlertsOffRow).
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val hasFriends = social.lists.friends.isNotEmpty()
    LaunchedEffect(hasFriends) {
        if (!hasFriends || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return@LaunchedEffect
        val prefs = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_ASKED_NOTIFICATIONS, false)) return@LaunchedEffect
        prefs.edit().putBoolean(KEY_ASKED_NOTIFICATIONS, true).apply()
        val result = snackbar.showSnackbar(
            message = "Get an alert when a friend sends you a song or a message?",
            actionLabel = "Turn on",
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // ── Snackbar messages from the ViewModel ───────────────────────────────
    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbar.currentSnackbarData?.dismiss()
            launch {
                val result = snackbar.showSnackbar(
                    message = message.text,
                    actionLabel = message.actionLabel,
                    duration = if (message.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) message.action?.invoke()
            }
        }
    }
    val browseError by viewModel.browseError.collectAsState()
    LaunchedEffect(browseError) {
        val message = browseError ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        viewModel.clearBrowseError()
    }

    // ── Navigation helpers ─────────────────────────────────────────────────
    fun selectTab(tab: MainTab) {
        selectedTab = tab
        val route: Any = when (tab) {
            MainTab.HOME -> HomeRoute
            MainTab.SEARCH -> SearchRoute
            MainTab.LIBRARY -> LibraryRoute
            MainTab.FRIENDS -> com.moodify.app.ui.navigation.FriendsRoute
        }
        val alreadyOnRoot = navController.currentDestination?.let { dest ->
            (tab == MainTab.HOME && dest.hasRoute(HomeRoute::class)) ||
                (tab == MainTab.SEARCH && dest.hasRoute(SearchRoute::class)) ||
                (tab == MainTab.LIBRARY && dest.hasRoute(LibraryRoute::class)) ||
                (tab == MainTab.FRIENDS && dest.hasRoute(com.moodify.app.ui.navigation.FriendsRoute::class))
        } == true
        if (alreadyOnRoot) {
            tabReselects[tab] = (tabReselects[tab] ?: 0) + 1
            return
        }
        // Deeper inside the current tab: go back to its first screen.
        if (tab == selectedTab && navController.popBackStack(route, inclusive = false)) return
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    fun collapsePlayer() { scope.launch { sheet.collapse() } }

    val actions = remember(viewModel, navController) {
        MoodifyActions(
            play = { track, queue ->
                viewModel.playTrack(track, queue.ifEmpty { listOf(track) }, playSourceFor(navController, viewModel))
                // Remember albums / playlists you play from, for "Recently played".
                navController.currentBackStackEntry
                    ?.takeIf { it.destination.hasRoute(BrowseRoute::class) }
                    ?.toRoute<BrowseRoute>()
                    ?.let { route ->
                        val kind = com.moodify.app.ui.navigation.BrowseKind.of(route.browseId, route.pageType)
                        if (kind == com.moodify.app.ui.navigation.BrowseKind.ALBUM || kind == com.moodify.app.ui.navigation.BrowseKind.PLAYLIST) {
                            viewModel.rememberCollection(
                                com.moodify.app.data.CatalogItem(
                                    type = kind.name.lowercase(),
                                    id = route.browseId,
                                    title = route.title.ifBlank { kind.label },
                                    artworkUrl = queue.firstOrNull()?.albumArtUrl ?: track.albumArtUrl,
                                    endpoint = BrowseEndpoint(route.browseId, null, route.params, route.pageType),
                                ),
                            )
                        }
                    }
            },
            playNext = viewModel::playNext,
            addToQueue = viewModel::addToQueue,
            toggleFavorite = viewModel::toggleFavorite,
            openTrackMenu = { menuPlaylistId = null; menuTrack = it },
            openBrowse = { endpoint: BrowseEndpoint, title: String ->
                val browseId = endpoint.browseId
                if (!browseId.isNullOrBlank()) {
                    collapsePlayer()
                    navController.navigate(BrowseRoute(browseId, endpoint.params, endpoint.pageType, title))
                }
            },
            searchFor = { query ->
                collapsePlayer()
                selectTab(MainTab.SEARCH)
                if (query.isBlank()) {
                    searchFocusKey++
                } else {
                    viewModel.onSearchTypeChange(null)
                    viewModel.submitSearch(query)
                }
            },
            openTrackMenuInPlaylist = { track, playlistId -> menuPlaylistId = playlistId; menuTrack = track },
            openArtist = { track ->
                collapsePlayer()
                val name = com.moodify.app.data.primaryArtist(track.artist)
                val linked = track.artistId
                if (!linked.isNullOrBlank()) {
                    navController.navigate(BrowseRoute(linked, null, ARTIST_PAGE_TYPE, name))
                } else {
                    scope.launch {
                        val endpoint = viewModel.findArtistEndpoint(name)
                        val browseId = endpoint?.browseId
                        if (browseId != null) {
                            navController.navigate(BrowseRoute(browseId, endpoint.params, endpoint.pageType ?: ARTIST_PAGE_TYPE, name))
                        } else {
                            selectTab(MainTab.SEARCH)
                            viewModel.submitSearch(name)
                        }
                    }
                }
            },
        )
    }

    // Keep the selected tab in sync with Back navigation.
    val backStackEntry by navController.currentBackStackEntryAsState()
    LaunchedEffect(backStackEntry) {
        val destination = backStackEntry?.destination ?: return@LaunchedEffect
        when {
            destination.hasRoute(HomeRoute::class) -> selectedTab = MainTab.HOME
            destination.hasRoute(SearchRoute::class) -> selectedTab = MainTab.SEARCH
            destination.hasRoute(LibraryRoute::class) -> selectedTab = MainTab.LIBRARY
            destination.hasRoute(com.moodify.app.ui.navigation.FriendsRoute::class) -> selectedTab = MainTab.FRIENDS
        }
    }

    BackHandler(enabled = sheet.isExpanded) { collapsePlayer() }
    val onChatRoute = backStackEntry?.destination?.hasRoute(com.moodify.app.ui.navigation.ChatRoute::class) == true

    val hasTrack = playback.currentTrack != null
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Tablets and unfolded foldables (IMPROVEMENT_PLAN 3.5 R5): a rail on the left instead of the bottom bar.
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val chromeHeight = (if (wide) 0.dp else NavBarHeight + Spacing.md) + (if (hasTrack) MiniPlayerHeight + Spacing.sm else 0.dp)
    val bottomPadding = chromeHeight + navInset + Spacing.sm

    val weekRecap by viewModel.weeklyRecap.collectAsStateWithLifecycle()
    val homeState = remember(weekRecap, homeCatalog, history, favorites, trending, forYou, playback.currentTrack, playlists, isLoadingCatalog, catalogStale, isOnline, catalogError, settings.favoriteMoods, personal, homeChips, selectedChip, isLoadingHomeMore, downloads, savedCollections, recentCollections, social.lists, social.presence, social.shared) {
        // The mini-player already shows (and resumes) the current song, so Home
        // has no "now playing" card; just don't deal that song into the picks.
        val playingId = playback.currentTrack?.id
        // Podcasts have their own page; Home is music.
        val musicHistory = history.filterNot { it.isSpokenWord }
        // Taste (from your plays) blended with YouTube's Quick picks for your region.
        val discover = com.moodify.app.data.DiscoverBlend
            .blend(forYou, com.moodify.app.data.DiscoverBlend.regionalPicks(homeCatalog))
            .filterNot { it.id == playingId }
        val friendsByCode = social.lists.friends.associateBy { it.code }
        val friendsNow = com.moodify.app.data.HomeFeed.friendsNow(
            friends = social.lists.friends.map { it.code to it.displayName },
            listeningNow = social.presence
                .filterValues { it.online && it.playing && it.track != null }
                .mapValues { it.value.track },
            sentRecently = social.shared.map { Triple(it.fromCode, it.sentAtSeconds, it.track) },
            nowSeconds = System.currentTimeMillis() / 1000,
        ).mapNotNull { friend ->
            friendsByCode[friend.code]?.let { user -> com.moodify.app.ui.screens.HomeFriend(user, friend.track, friend.listening) }
        }
        HomeUiState(
            sections = homeCatalog?.sections.orEmpty().ifEmpty { exploreCatalog?.sections.orEmpty() },
            // Offline with songs saved: the "Available offline" shelf says what can play, so don't
            // also list songs that can't (and that re-sort as the screen settles).
            quickPicks = discover.ifEmpty {
                (musicHistory + favorites.filterNot { it.isSpokenWord } + trending)
                    .distinctBy { it.id }
                    .filterNot { it.id == playingId }
                    .take(16)
            }.let { picks -> if (!isOnline && downloads.isNotEmpty()) emptyList() else picks },
            quickPicksArePersonal = discover.isNotEmpty(),
            pinnedPlaylists = playlists.filter { it.isPinned && it.tracks.isNotEmpty() },
            isLoading = isLoadingCatalog,
            // Only "offline" when the phone is: a shelf that timed out quietly keeps its saved copy.
            isOffline = !isOnline,
            error = catalogError,
            favoriteMoods = settings.favoriteMoods,
            keepListening = personal.keepListening.filterNot { it.id == playingId },
            forgotten = personal.forgotten,
            becauseArtist = personal.becauseArtist,
            becauseTracks = personal.becauseTracks,
            offlineTracks = downloads,
            // Podcasts and other non-music chips lead to content Moodify filters out.
            // Moods have one home (the mood pills above); keep YouTube's genre chips only.
            chips = homeChips.filterNot { chip ->
                NON_MUSIC_CHIPS.any { chip.title.contains(it, ignoreCase = true) } ||
                    com.moodify.app.ui.designsystem.isMoodTile(chip.title)
            },
            selectedChip = selectedChip,
            saved = savedCollections,
            recent = recentCollections,
            canLoadMore = !homeCatalog?.nextCursor.isNullOrBlank(),
            isLoadingMore = isLoadingHomeMore,
            friendsNow = friendsNow,
            // "Your week in music" sits on Home on Sundays and Mondays, when the week is done.
            weekRecap = weekRecap?.takeIf {
                it.isWorthShowing && java.time.LocalDate.now().dayOfWeek in setOf(java.time.DayOfWeek.SUNDAY, java.time.DayOfWeek.MONDAY)
            },
        )
    }

    CompositionLocalProvider(
        LocalMoodifyActions provides actions,
        LocalNowPlaying provides NowPlaying(playback.currentTrack?.id, playback.isPlaying),
        LocalFavoriteIds provides favoriteIds,
        LocalDownloadedIds provides playback.downloadedTrackIds,
        com.moodify.app.ui.designsystem.LocalAppSnackbar provides snackbar,
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            val screenHeightPx = with(LocalDensity.current) { maxHeight.toPx() }
            sheet.dragRangePx = screenHeightPx

            androidx.compose.animation.SharedTransitionLayout {
            CompositionLocalProvider(com.moodify.app.ui.designsystem.LocalSharedTransitionScope provides this) {
            // With the full player open, everything behind it is hidden from
            // TalkBack so swiping can't wander into the screen underneath.
            val hiddenBehindPlayer = if (sheet.isExpanded) Modifier.clearAndSetSemantics { } else Modifier
            NavHost(
                navController = navController,
                startDestination = HomeRoute,
                // On wide screens: beside the rail, and no wider than reads well.
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = if (wide) com.moodify.app.ui.player.NavRailWidth else 0.dp)
                    .wrapContentWidth(Alignment.CenterHorizontally)
                    .widthIn(max = 960.dp)
                    .then(hiddenBehindPlayer),
                enterTransition = { fadeIn(tween(Motion.MEDIUM)) + slideInHorizontally(tween(Motion.MEDIUM, easing = Motion.EmphasizedDecelerate)) { it / 10 } },
                exitTransition = { fadeOut(tween(Motion.SHORT)) },
                popEnterTransition = { fadeIn(tween(Motion.MEDIUM)) },
                popExitTransition = { fadeOut(tween(Motion.SHORT)) + slideOutHorizontally(tween(Motion.MEDIUM)) { it / 10 } },
            ) {
                screen<HomeRoute>(
                    enterTransition = { fadeIn(tween(Motion.MEDIUM)) },
                    exitTransition = { fadeOut(tween(Motion.SHORT)) },
                ) {
                    HomeScreen(
                        state = homeState,
                        bottomPadding = bottomPadding,
                        onRefresh = viewModel::refreshCatalog,
                        onOpenSearch = { actions.searchFor("") },
                        onOpenSettings = { navController.navigate(SettingsRoute) },
                        onOpenPlaylist = { navController.navigate(PlaylistRoute(it.id)) },
                        onSelectChip = viewModel::selectHomeChip,
                        onLoadMore = viewModel::loadMoreHome,
                        onRefreshDiscover = viewModel::refreshForYou,
                        scrollToTopKey = tabReselects[MainTab.HOME] ?: 0,
                        onPreview = { track -> if (track == null) manager.stopPreview() else manager.startPreview(track) },
                        onOpenMood = { navController.navigate(com.moodify.app.ui.navigation.MoodRoute(it.id)) },
                        previewingId = previewingId,
                        onOpenFriend = { code -> navController.navigate(com.moodify.app.ui.navigation.ChatRoute(code)) { launchSingleTop = true } },
                        onOpenRecap = { navController.navigate(com.moodify.app.ui.navigation.StatsRoute) },
                    )
                }
                screen<SearchRoute>(
                    enterTransition = { fadeIn(tween(Motion.MEDIUM)) },
                    exitTransition = { fadeOut(tween(Motion.SHORT)) },
                ) {
                    SearchScreen(
                        state = SearchUiState(
                            query = searchQuery,
                            type = searchType,
                            isSearching = isSearching,
                            resultSections = searchCatalog?.sections.orEmpty(),
                            resultsType = searchResultsType,
                            suggestions = suggestions,
                            recentSearches = settings.recentSearches,
                            browseSections = moodsCatalog?.sections.orEmpty(),
                            chartSections = chartsCatalog?.sections.orEmpty(),
                            error = searchError,
                            canLoadMore = !searchCatalog?.nextCursor.isNullOrBlank(),
                            isLoadingMore = isLoadingMore,
                        ),
                        bottomPadding = bottomPadding,
                        focusRequestKey = searchFocusKey,
                        onQueryChange = viewModel::onSearchQueryChange,
                        onSubmit = viewModel::submitSearch,
                        onTypeChange = viewModel::onSearchTypeChange,
                        onRemoveRecent = viewModel::removeRecentSearch,
                        onClearRecents = viewModel::clearRecentSearches,
                        onLoadMore = viewModel::loadMoreSearchResults,
                        onRetry = { viewModel.submitSearch(searchQuery) },
                        scrollToTopKey = tabReselects[MainTab.SEARCH] ?: 0,
                        onOpenMood = { navController.navigate(com.moodify.app.ui.navigation.MoodRoute(it.id)) },
                        onOpenPodcasts = { navController.navigate(com.moodify.app.ui.navigation.PodcastsRoute) },
                    )
                }
                screen<com.moodify.app.ui.navigation.FriendsRoute>(
                    enterTransition = { fadeIn(tween(Motion.MEDIUM)) },
                    exitTransition = { fadeOut(tween(Motion.SHORT)) },
                ) {
                    val prefill = pendingFriendCode
                    LaunchedEffect(prefill) { if (prefill != null) viewModel.consumeFriendInvite() }
                    val friendsList = androidx.compose.foundation.lazy.rememberLazyListState()
                    com.moodify.app.ui.designsystem.ScrollToTopEffect(tabReselects[MainTab.FRIENDS] ?: 0, friendsList)
                    com.moodify.app.ui.social.FriendsScreen(
                        state = social,
                        bottomPadding = bottomPadding,
                        onOpenAccount = { navController.navigate(com.moodify.app.ui.navigation.AccountRoute) },
                        onAddFriend = friendsViewModel::addFriend,
                        onAccept = friendsViewModel::accept,
                        onIgnore = friendsViewModel::ignore,
                        onRemove = friendsViewModel::remove,
                        onBlock = friendsViewModel::block,
                        onReport = friendsViewModel::report,
                        onDismissShared = friendsViewModel::dismissShared,
                        onJoinRoom = { roomId -> friendsViewModel.joinRoom(roomId); viewModel.setRoomSheetOpen(true) },
                        onFollow = { friend -> friendsViewModel.followFriend(friend); viewModel.setRoomSheetOpen(true) },
                        onListenTogether = { friend -> friendsViewModel.listenWith(friend); viewModel.setRoomSheetOpen(true) },
                        nowPlayingTitle = playback.currentTrack?.title,
                        onSendNowPlaying = { friend -> playback.currentTrack?.let { friendsViewModel.sendTrack(friend, it) } },
                        onRefresh = friendsViewModel::refresh,
                        conversations = conversations,
                        onOpenChat = { code -> navController.navigate(com.moodify.app.ui.navigation.ChatRoute(code)) },
                        prefillCode = prefill,
                        listState = friendsList,
                        onStartRoom = { friendsViewModel.startRoom(); viewModel.setRoomSheetOpen(true) },
                        hiddenFrom = settings.hiddenFrom,
                        onSetHidden = { friend, hide -> viewModel.setHiddenFrom(friend.code, hide) },
                        onCancelRequest = friendsViewModel::cancelRequest,
                        onLoadBlocked = friendsViewModel::loadBlocked,
                        onUnblock = friendsViewModel::unblock,
                    )
                }
                screen<LibraryRoute>(
                    enterTransition = { fadeIn(tween(Motion.MEDIUM)) },
                    exitTransition = { fadeOut(tween(Motion.SHORT)) },
                ) {
                    LibraryScreen(
                        playlists = playlists,
                        likedCount = favorites.size,
                        downloadCount = downloads.size,
                        historyCount = history.size,
                        bottomPadding = bottomPadding,
                        onOpenLiked = { navController.navigate(LikedRoute) },
                        onOpenDownloads = { navController.navigate(DownloadsRoute) },
                        onOpenHistory = { navController.navigate(HistoryRoute) },
                        onOpenPlaylist = { navController.navigate(PlaylistRoute(it.id)) },
                        onCreatePlaylist = { viewModel.createPlaylist(it) },
                        scrollToTopKey = tabReselects[MainTab.LIBRARY] ?: 0,
                        saved = savedCollections,
                        onOpenSaved = { item ->
                            item.endpoint?.let { endpoint -> actions.openBrowse(endpoint, item.title) }
                        },
                        onOpenSettings = { navController.navigate(SettingsRoute) },
                        onOpenStats = { navController.navigate(com.moodify.app.ui.navigation.StatsRoute) },
                    )
                }
                screen<BrowseRoute> {
                    val browseViewModel: BrowseViewModel = viewModel()
                    val state by browseViewModel.state.collectAsStateWithLifecycle()
                    BrowseScreen(
                        state = state,
                        bottomPadding = bottomPadding,
                        onBack = { navController.popBackStack() },
                        onRetry = browseViewModel::load,
                        onLoadMore = browseViewModel::loadMore,
                        onDownloadAll = { tracks -> viewModel.downloadAll(tracks, state.title.ifBlank { "this collection" }) },
                        isSaved = savedCollections.any { it.id == state.browseId },
                        onToggleSave = viewModel::toggleSaved,
                        onSendToFriend = { sendCollection = it },
                    )
                }
                screen<com.moodify.app.ui.navigation.ChatRoute> {
                    val chatViewModel: com.moodify.app.ui.social.ChatViewModel = viewModel()
                    var chatProfileOpen by remember { mutableStateOf(false) }
                    val chat by chatViewModel.state.collectAsStateWithLifecycle()
                    LaunchedEffect(chatViewModel) { chatViewModel.messages.collect { snackbar.showSnackbar(it) } }
                    // Read while on screen; notifications for it resume when you leave or the app goes away.
                    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                    androidx.compose.runtime.DisposableEffect(lifecycleOwner, chatViewModel) {
                        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                            when (event) {
                                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> chatViewModel.setVisible(true)
                                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> chatViewModel.setVisible(false)
                                else -> Unit
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer); chatViewModel.setVisible(false) }
                    }
                    com.moodify.app.ui.social.ChatScreen(
                        state = chat,
                        nowPlaying = playback.currentTrack,
                        onBack = { navController.popBackStack() },
                        onSend = chatViewModel::send,
                        onShareTrack = chatViewModel::shareTrack,
                        onRetry = chatViewModel::retry,
                        onReact = chatViewModel::react,
                        onJoinRoom = { roomId -> friendsViewModel.joinRoom(roomId); viewModel.setRoomSheetOpen(true) },
                        onSavePlaylist = chatViewModel::savePlaylist,
                        onOpenProfile = { if (chat.friend != null) chatProfileOpen = true },
                        onListenTogether = { chat.friend?.let { friendsViewModel.listenWith(it); viewModel.setRoomSheetOpen(true) } },
                        pickPlaylists = playlists,
                        pickLiked = favorites,
                        pickRecent = history,
                        onSendPlaylist = chatViewModel::sendPlaylist,
                        onReply = chatViewModel::reply,
                        onTyping = chatViewModel::typing,
                    )
                    val friend = chat.friend
                    if (chatProfileOpen && friend != null) {
                        com.moodify.app.ui.social.FriendProfileSheet(
                            user = friend,
                            presence = chat.presence,
                            isFriend = true,
                            nowPlayingTitle = playback.currentTrack?.title,
                            onMessage = { chatProfileOpen = false },
                            onFollow = { chatProfileOpen = false; friendsViewModel.followFriend(friend); viewModel.setRoomSheetOpen(true) },
                            onListenTogether = { chatProfileOpen = false; friendsViewModel.listenWith(friend); viewModel.setRoomSheetOpen(true) },
                            onSendNowPlaying = { chatProfileOpen = false; playback.currentTrack?.let(chatViewModel::shareTrack) },
                            onMore = null,
                            onDismiss = { chatProfileOpen = false },
                        )
                    }
                }
                screen<com.moodify.app.ui.navigation.AccountRoute> {
                    val accountViewModel: com.moodify.app.ui.social.AccountViewModel = viewModel()
                    val account by accountViewModel.state.collectAsStateWithLifecycle()
                    // A scanned browser QR code: trust the key it carries, then compare words.
                    val deviceLink by viewModel.pendingDeviceLink.collectAsStateWithLifecycle()
                    LaunchedEffect(deviceLink, account.loading) {
                        val (linkCode, key) = deviceLink ?: return@LaunchedEffect
                        if (account.loading) return@LaunchedEffect
                        viewModel.consumeDeviceLink()
                        val keyBytes = key?.let {
                            runCatching { android.util.Base64.decode(it, android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP) }.getOrNull()
                        }
                        accountViewModel.prepareLink(linkCode, keyBytes)
                    }
                    com.moodify.app.ui.social.AccountScreen(
                        state = account,
                        bottomPadding = bottomPadding,
                        onBack = { navController.popBackStack() },
                        onCreate = accountViewModel::create,
                        onRestore = accountViewModel::restore,
                        onConfirmBackedUp = accountViewModel::confirmBackedUp,
                        onRevealWords = accountViewModel::revealRecoveryWords,
                        onHideWords = accountViewModel::hideRecoveryWords,
                        onRename = accountViewModel::rename,
                        onRetry = accountViewModel::retryConnect,
                        onDelete = accountViewModel::deleteAccount,
                        onDismissMessages = accountViewModel::dismissMessages,
                        onPrepareLink = { accountViewModel.prepareLink(it) },
                        onConfirmLink = accountViewModel::confirmLink,
                        onCancelLink = accountViewModel::cancelLink,
                        profileSongs = remember(playback.currentTrack, favorites, history) { listOfNotNull(playback.currentTrack) + favorites + history },
                        onSetAvatar = accountViewModel::setAvatar,
                    )
                }
                screen<com.moodify.app.ui.navigation.StatsRoute> {
                    val stats by viewModel.listeningStats.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) { viewModel.loadListeningStats() }
                    val recap by viewModel.weeklyRecap.collectAsStateWithLifecycle()
                    com.moodify.app.ui.screens.StatsScreen(stats = stats, bottomPadding = bottomPadding, onBack = { navController.popBackStack() }, recap = recap)
                }
                screen<com.moodify.app.ui.navigation.PodcastsRoute> {
                    val podcastsViewModel: com.moodify.app.ui.screens.PodcastsViewModel = viewModel()
                    val state by podcastsViewModel.state.collectAsStateWithLifecycle()
                    com.moodify.app.ui.screens.PodcastsScreen(
                        state = state,
                        bottomPadding = bottomPadding,
                        onBack = { navController.popBackStack() },
                        onRetry = podcastsViewModel::load,
                    )
                }
                screen<com.moodify.app.ui.navigation.MoodRoute> {
                    val moodViewModel: com.moodify.app.ui.screens.MoodViewModel = viewModel()
                    val state by moodViewModel.state.collectAsStateWithLifecycle()
                    com.moodify.app.ui.screens.MoodScreen(
                        state = state,
                        bottomPadding = bottomPadding,
                        onBack = { navController.popBackStack() },
                        onRetry = moodViewModel::load,
                    )
                }
                screen<PlaylistRoute> { entry ->
                    val id = entry.toRoute<PlaylistRoute>().id
                    PlaylistScreen(
                        playlist = playlists.firstOrNull { it.id == id },
                        bottomPadding = bottomPadding,
                        onBack = { navController.popBackStack() },
                        onRename = { viewModel.renamePlaylist(id, it) },
                        onTogglePin = {
                            playlists.firstOrNull { it.id == id }?.let { viewModel.setPlaylistPinned(id, !it.isPinned) }
                        },
                        onDelete = {
                            navController.popBackStack()
                            viewModel.deletePlaylist(id)
                        },
                        onDownloadAll = {
                            playlists.firstOrNull { it.id == id }?.let { viewModel.downloadAll(it.tracks, it.name) }
                        },
                        onSend = { sendPlaylist = playlists.firstOrNull { it.id == id } },
                    )
                }
                screen<LikedRoute> {
                    TrackCollectionScreen(TrackCollection.LIKED, favorites, bottomPadding, onBack = { navController.popBackStack() })
                }
                screen<DownloadsRoute> {
                    TrackCollectionScreen(
                        TrackCollection.DOWNLOADS,
                        downloads,
                        bottomPadding,
                        onBack = { navController.popBackStack() },
                        activeDownloads = activeDownloads,
                        onCancelDownload = viewModel::deleteDownload,
                    )
                }
                screen<HistoryRoute> {
                    TrackCollectionScreen(
                        TrackCollection.HISTORY,
                        history,
                        bottomPadding,
                        onBack = { navController.popBackStack() },
                        onClear = viewModel::clearHistory,
                    )
                }
                screen<SettingsRoute> {
                    SettingsScreen(
                        settings = settings,
                        diagnostics = diagnostics,
                        downloadCount = downloads.size,
                        bottomPadding = bottomPadding,
                        actions = SettingsActions(
                            onBack = { navController.popBackStack() },
                            onThemeMode = viewModel::setThemeMode,
                            onLocale = viewModel::setLocale,
                            onShowLyricsControls = viewModel::setShowLyricsControls,
                            onShowLyricsTranslation = viewModel::setShowLyricsTranslation,
                            onShowLyricsRomanization = viewModel::setShowLyricsRomanization,
                            onLyricsOffset = viewModel::setLyricsSyncOffset,
                            onClearRecentSearches = viewModel::clearRecentSearches,
                            onAutoplay = viewModel::setAutoplay,
                            onNormalizeVolume = viewModel::setNormalizeVolume,
                            onAudioQuality = viewModel::setAudioQuality,
                            onSkipSilence = viewModel::setSkipSilence,
                            onAutoDownloadLiked = viewModel::setAutoDownloadLiked,
                            onDownloadOnWifiOnly = viewModel::setDownloadOnWifiOnly,
                            onPauseHistory = viewModel::setPauseHistory,
                            onClearHistory = viewModel::clearHistory,
                            onRefreshStorage = viewModel::refreshStorage,
                            onClearAudioCache = viewModel::clearAudioCache,
                            onClearLyricsCache = viewModel::clearLyricsCache,
                            onClearCatalogCache = viewModel::clearCatalogCache,
                            onExportBackup = viewModel::exportBackup,
                            onImportBackup = viewModel::importBackup,
                            onOpenAccount = { navController.navigate(com.moodify.app.ui.navigation.AccountRoute) },
                            onShareListening = viewModel::setShareListening,
                            onAllowListenAlong = viewModel::setAllowListenAlong,
                            onMusicLanguages = viewModel::setMusicLanguages,
                            onListenPrivately = viewModel::listenPrivately,
                        ),
                        storage = storage,
                    )
                }
            }
            }
            }

            // ── Status-bar scrim so scrolled content never collides with the clock ─
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars.add(WindowInsets(top = 14.dp)))
                    .background(
                        Brush.verticalGradient(
                            0f to MaterialTheme.colorScheme.background.copy(alpha = 0.97f),
                            0.75f to MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
                            1f to Color.Transparent,
                        ),
                    ),
            )

            // ── Bottom chrome: fade-out scrim, mini player, nav pill ──────
            // (Hidden in a conversation, where the composer sits at the bottom.)
            if (wide) com.moodify.app.ui.player.MoodifyNavRail(
                selected = selectedTab,
                onSelect = ::selectTab,
                badges = mapOf(MainTab.FRIENDS to unreadMessages),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .then(if (sheet.isExpanded) Modifier.clearAndSetSemantics { } else Modifier)
                    .graphicsLayer { alpha = 1f - sheet.progress },
            )
            if (!onChatRoute) Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = if (wide) com.moodify.app.ui.player.NavRailWidth else 0.dp)
                    .fillMaxWidth()
                    .then(if (sheet.isExpanded) Modifier.clearAndSetSemantics { } else Modifier)
                    .graphicsLayer {
                        translationY = sheet.progress * (chromeHeight + navInset).toPx()
                        alpha = 1f - sheet.progress
                    },
            ) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.35f to MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
                                1f to MaterialTheme.colorScheme.background,
                            ),
                        ),
                )
                // The gaps around the floating pills are not part of any button, but the screen
                // behind them is: a tap there used to start a song. Claim those taps.
                Box(
                    Modifier
                        .matchParentSize()
                        .padding(top = Spacing.xl)
                        .pointerInput(Unit) { detectTapGestures { } },
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.xl)
                        .navigationBarsPadding()
                        .padding(bottom = Spacing.sm),
                ) {
                    AnimatedVisibility(
                        visible = hasTrack,
                        enter = slideInVertically(Motion.bouncy()) { it } + fadeIn() + scaleIn(initialScale = 0.9f),
                        exit = slideOutVertically { it } + fadeOut() + scaleOut(targetScale = 0.9f),
                    ) {
                        Column {
                            MiniPlayer(
                                state = playback,
                                progress = manager.progress,
                                sheet = sheet,
                                onTogglePlay = manager::togglePlayPause,
                                onNext = manager::playNext,
                                onPrevious = manager::playPrevious,
                                onRetry = manager::retryCurrent,
                                isFavorite = playback.currentTrack?.id in favoriteIds,
                                onToggleFavorite = playback.currentTrack?.let { current -> { viewModel.toggleFavorite(current) } },
                            )
                            if (!wide) Spacer(Modifier.height(Spacing.sm))
                        }
                    }
                    if (!wide) MoodifyNavBar(selected = selectedTab, onSelect = ::selectTab, badges = mapOf(MainTab.FRIENDS to unreadMessages))
                }
            }

            // ── Snackbars float above the chrome ──────────────────────────
            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (sheet.isVisible) navInset + Spacing.xl else bottomPadding)
                    .padding(horizontal = Spacing.md),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = MaterialTheme.shapes.large,
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    actionColor = MaterialTheme.colorScheme.primary,
                )
            }

            // ── Full player, sliding up from the mini player ──────────────
            if (sheet.isVisible && hasTrack) {
                val artworkColors = com.moodify.app.ui.theme.LocalArtworkColors.current
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationY = (1f - sheet.progress) * screenHeightPx
                            alpha = (sheet.progress * 3f).coerceAtMost(1f)
                        },
                ) {
                    PlayerTheme(artworkColors) {
                        FullPlayer(
                            state = playback,
                            progress = manager.progress,
                            sheet = sheet,
                            isFavorite = playback.currentTrack?.id in favoriteIds,
                            sharingWithFriends = settings.sharingAt(System.currentTimeMillis()) && social.myCode != null,
                            onStopSharing = { viewModel.setShareListening(false) },
                            onListenPrivately = { viewModel.listenPrivately(1) },
                            actions = FullPlayerActions(
                                onCollapse = ::collapsePlayer,
                                onTogglePlay = manager::togglePlayPause,
                                onNext = manager::playNext,
                                onPrevious = manager::playPrevious,
                                onSkipTo = { index ->
                                    playback.queue.getOrNull(index)?.let { manager.playTrack(it, playback.queue) }
                                },
                                onSeek = manager::seekTo,
                                onToggleShuffle = manager::toggleShuffle,
                                onToggleRepeat = manager::toggleRepeat,
                                onRetry = manager::retryCurrent,
                                onToggleLike = viewModel::toggleFavorite,
                                onOpenQueue = { showQueue = true },
                                onOpenLyrics = {
                                    playback.currentTrack?.let(viewModel::loadLyrics)
                                    showLyrics = true
                                },
                                onOpenMore = { showMore = true },
                                onOpenSleepTimer = { showSleep = true },
                                onDownload = viewModel::downloadTrack,
                                onOpenArtist = actions.openArtist,
                                onSaveToPlaylist = { pickerTrack = playback.currentTrack },
                                onOpenSimilar = { playback.currentTrack?.let(::showSimilar) },
                                onSend = { playback.currentTrack?.let { track -> quickSend(track, sendTargets.firstOrNull().takeIf { hasRecentChat }) } },
                                onSendMore = { sendTrack = playback.currentTrack },
                            ),
                            sendTarget = sendTargets.firstOrNull().takeIf { hasRecentChat },
                            along = room?.takeIf { it.isFollowing }?.let { r ->
                                com.moodify.app.ui.player.AlongState(
                                    name = r.followingName.orEmpty(),
                                    onAskToJoin = { social.lists.friends.firstOrNull { it.code == r.followingCode }?.let(friendsViewModel::askToJoin) },
                                    onStop = friendsViewModel::leaveRoom,
                                )
                            },
                            listeningAlongToYou = social.lists.friends.filter { social.presence[it.code]?.listeningAlong == true },
                            reactions = reactions,
                            onReact = { emoji ->
                                val targets = room?.takeIf { it.isFollowing }?.followingCode?.let(::listOf)
                                    ?: social.lists.friends.filter { social.presence[it.code]?.listeningAlong == true }.map { it.code }
                                targets.forEach { friendsViewModel.react(it, emoji) }
                                social.myCode?.let { me -> reactions += com.moodify.app.data.social.AlongReaction(me, emoji) }
                            },
                        )
                        if (showQueue) {
                            QueueSheet(
                                state = playback,
                                onDismiss = { showQueue = false },
                                onPlayIndex = { index -> playback.queue.getOrNull(index)?.let { manager.playTrack(it, playback.queue) } },
                                onMove = manager::moveQueueItem,
                                onRemove = viewModel::removeFromQueue,
                                onClear = manager::clearQueue,
                                onSaveAsPlaylist = viewModel::saveQueueAsPlaylist,
                                similar = related.page.takeIf { related.trackId == playback.currentTrack?.id }
                                    ?.sections.orEmpty().flatMap { section -> section.items.mapNotNull { it.track } }
                                    .distinctBy { it.id },
                                onAddSimilar = { track ->
                                    viewModel.addToQueue(track)
                                    scope.launch { snackbar.showSnackbar("Added ${track.title} to the queue") }
                                },
                            )
                            LaunchedEffect(playback.currentTrack?.id) { playback.currentTrack?.let(viewModel::loadRelated) }
                        }
                        if (showMore) {
                            PlayerMoreSheet(
                                state = playback,
                                onDismiss = { showMore = false },
                                onSetSpeed = manager::setPlaybackSpeed,
                                onSetPitch = manager::setPitch,
                                onSaveToPlaylist = { showMore = false; pickerTrack = playback.currentTrack },
                                onMoreByArtist = { playback.currentTrack?.let(actions.openArtist) },
                                onStartRadio = { playback.currentTrack?.let(viewModel::startRadio) },
                                onDownload = { playback.currentTrack?.let(viewModel::downloadTrack) },
                                onOpenSleepTimer = { showSleep = true },
                                roomLabel = room?.let { r -> if (r.isFollowing) "Listening along with ${r.followingName}" else "Listening room · ${r.roomId}" },
                                onListenTogether = { viewModel.setRoomSheetOpen(true) },
                                onOpenEqualizer = {
                                    val eq = Intent(android.media.audiofx.AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
                                        .putExtra(android.media.audiofx.AudioEffect.EXTRA_AUDIO_SESSION, manager.audioSessionId)
                                        .putExtra(android.media.audiofx.AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                                        .putExtra(android.media.audiofx.AudioEffect.EXTRA_CONTENT_TYPE, android.media.audiofx.AudioEffect.CONTENT_TYPE_MUSIC)
                                    val opened = runCatching { context.startActivity(eq) }.isSuccess
                                    if (!opened) scope.launch { snackbar.showSnackbar("This phone has no equaliser app") }
                                },
                            )
                        }
                        if (showSleep) {
                            SleepTimerSheet(state = playback, onDismiss = { showSleep = false }, onSet = viewModel::setSleepTimer)
                        }
                    }
                }
            }
        }

        // ── Global sheets ─────────────────────────────────────────────────
        lastSession?.let { session ->
            com.moodify.app.ui.social.SessionCard(
                session = session,
                onSave = { name -> viewModel.savePlaylistOf(name, session.songs); friendsViewModel.dismissSession() },
                onShare = {
                    val songs = session.songs.take(20).joinToString(separator = "\n") { "${it.title} · ${it.artist}" }
                    val text = com.moodify.app.ui.social.sessionSummary(session) + "\n" + songs
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share"))
                },
                onDismiss = friendsViewModel::dismissSession,
            )
        }
        relatedTrack?.let { track ->
            com.moodify.app.ui.player.RelatedSheet(
                track = track,
                page = related.page.takeIf { related.trackId == track.id },
                isLoading = related.isLoading && related.trackId == track.id,
                onDismiss = { relatedTrack = null },
            )
        }
        if (showRoom) {
            com.moodify.app.ui.social.ListeningRoomSheet(
                room = room,
                friends = social.lists.friends,
                hasIdentity = social.myCode != null,
                actions = com.moodify.app.ui.social.RoomActions(
                    onStart = friendsViewModel::startRoom,
                    onJoin = friendsViewModel::joinRoom,
                    onLeave = { friendsViewModel.leaveRoom(); viewModel.setRoomSheetOpen(false) },
                    onChat = friendsViewModel::roomChat,
                    onInvite = friendsViewModel::inviteToRoom,
                    onMakeDj = friendsViewModel::makeDj,
                    onMakeHost = friendsViewModel::makeHost,
                    onNext = friendsViewModel::roomNext,
                    onQueue = friendsViewModel::queueInRoom,
                    onPassAux = friendsViewModel::setPassAux,
                    onVote = { track -> friendsViewModel.voteSuggestion(track.id) },
                    onGetCode = { viewModel.setRoomSheetOpen(false); navController.navigate(com.moodify.app.ui.navigation.AccountRoute) { launchSingleTop = true } },
                ),
                onDismiss = { viewModel.setRoomSheetOpen(false) },
            )
        }
        menuTrack?.let { track ->
            val playlistId = menuPlaylistId
            TrackActionsSheet(
                track = track,
                isFavorite = track.id in favoriteIds,
                isDownloaded = track.id in playback.downloadedTrackIds,
                onDismiss = { menuTrack = null },
                onPlayNext = { viewModel.playNext(track) },
                onAddToQueue = { viewModel.addToQueue(track) },
                onToggleFavorite = { viewModel.toggleFavorite(track) },
                onSaveToPlaylist = { menuTrack = null; pickerTrack = track },
                onDownload = { viewModel.downloadTrack(track) },
                onRemoveDownload = { viewModel.deleteDownload(track) },
                onMoreByArtist = { actions.openArtist(track) },
                onStartRadio = { viewModel.startRadio(track) },
                onSendToFriend = { sendTrack = track },
                sendTargets = sendTargets,
                onSendTo = { friend -> quickSend(track, friend) },
                onInviteWithSong = social.myCode?.takeIf { social.lists.friends.isEmpty() }?.let { code -> { inviteWithSong(code, track) } },
                onShowSimilar = { showSimilar(track) },
                onOpenAlbum = track.albumId?.takeIf(String::isNotBlank)?.let { albumId ->
                    {
                        collapsePlayer()
                        navController.navigate(BrowseRoute(albumId, null, "MUSIC_PAGE_TYPE_ALBUM", track.album.ifBlank { track.title }))
                    }
                },
                extraActions = { dismiss ->
                    val inRoom = room?.takeIf { !it.isFollowing && it.roomId.isNotBlank() }
                    if (inRoom != null) {
                        androidx.compose.material3.TextButton(
                            onClick = {
                                friendsViewModel.queueInRoom(track)
                                scope.launch { snackbar.showSnackbar(if (inRoom.canAdd) "Added to the room" else "Suggested to the room") }
                                dismiss()
                            },
                            modifier = Modifier.padding(horizontal = Spacing.md),
                        ) {
                            androidx.compose.material3.Text(if (inRoom.canAdd) "Add to the room" else "Suggest to the room")
                        }
                    }
                    if (playlistId != null) {
                        androidx.compose.material3.TextButton(
                            onClick = { viewModel.removeFromPlaylist(playlistId, track); dismiss() },
                            modifier = Modifier.padding(horizontal = Spacing.md),
                        ) {
                            androidx.compose.material3.Text("Remove from this playlist", color = MaterialTheme.colorScheme.error)
                        }
                    }
                },
            )
        }
        if (sendTrack != null || sendCollection != null || sendPlaylist != null) {
            fun sendPicked(friend: com.moodify.app.data.social.SocialUser) {
                sendTrack?.let { friendsViewModel.sendTrack(friend, it) }
                sendCollection?.let { friendsViewModel.sendCollection(friend, it) }
                sendPlaylist?.let { friendsViewModel.sendPlaylist(friend, it.name, it.tracks) }
                sendTrack = null
                sendCollection = null
                sendPlaylist = null
            }
            val songToInvite = sendTrack
            val myCode = social.myCode
            // Opening the picker is a good moment to make sure the friends list is real.
            LaunchedEffect(Unit) { if (!social.friendsLoaded) friendsViewModel.refresh() }
            com.moodify.app.ui.social.SendToFriendSheet(
                title = sendTrack?.title ?: sendCollection?.title ?: sendPlaylist?.name.orEmpty(),
                // Most recent chats first.
                friends = sendTargets,
                hasIdentity = myCode != null,
                loading = social.loading,
                unreachable = social.error != null || !social.friendsLoaded,
                onRetry = friendsViewModel::refresh,
                onPick = ::sendPicked,
                onPickAndChat = { friend ->
                    sendPicked(friend)
                    collapsePlayer()
                    navController.navigate(com.moodify.app.ui.navigation.ChatRoute(friend.code)) { launchSingleTop = true }
                },
                onAddFriend = {
                    sendTrack = null
                    sendCollection = null
                    sendPlaylist = null
                    collapsePlayer()
                    selectTab(MainTab.FRIENDS)
                },
                onInviteWithLink = if (songToInvite != null && myCode != null && social.friendsLoaded && social.error == null) {
                    { sendTrack = null; inviteWithSong(myCode, songToInvite) }
                } else {
                    null
                },
                onGetCode = {
                    sendTrack = null
                    sendCollection = null
                    sendPlaylist = null
                    navController.navigate(com.moodify.app.ui.navigation.AccountRoute)
                },
                onDismiss = { sendTrack = null; sendCollection = null; sendPlaylist = null },
            )
        }
        com.moodify.app.ui.UpdatePrompt(com.moodify.app.AppGraph.updates)
        pickerTrack?.let { track ->
            PlaylistPickerSheet(
                track = track,
                playlists = playlists,
                onDismiss = { pickerTrack = null },
                onSelect = { viewModel.addToPlaylist(it.id, track) },
                onCreate = { viewModel.createPlaylist(it, addTrack = track) },
            )
        }
        if (showLyrics) {
            PlayerTheme(com.moodify.app.ui.theme.LocalArtworkColors.current) {
                LyricsOverlay(viewModel = viewModel, onClose = { showLyrics = false })
            }
        }
    }
}

/** Wraps the existing lyrics experience (sync, search, translate, edit, share). */
@UnstableApi
@Composable
private fun LyricsOverlay(viewModel: MainViewModel, onClose: () -> Unit) {
    val playback by viewModel.playbackState.collectAsStateWithLifecycle()
    val settings by viewModel.appSettings.collectAsStateWithLifecycle()
    val track = playback.currentTrack ?: run { onClose(); return }
    val manager = viewModel.playbackManager
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val lyricsError by viewModel.lyricsErrorMessage.collectAsStateWithLifecycle()
    val actionError by viewModel.lyricsActionErrorMessage.collectAsStateWithLifecycle()
    val loading by viewModel.isLoadingLyrics.collectAsStateWithLifecycle()
    val searching by viewModel.isSearchingLyrics.collectAsStateWithLifecycle()
    val results by viewModel.lyricsSearchResults.collectAsStateWithLifecycle()
    val searchError by viewModel.lyricsSearchErrorMessage.collectAsStateWithLifecycle()
    val translating by viewModel.isTranslatingLyrics.collectAsStateWithLifecycle()
    FullScreenLyricsScreen(
        track = track,
        state = playback,
        progress = manager.progress,
        lyrics = lyrics,
        lyricsErrorMessage = lyricsError,
        actionErrorMessage = actionError,
        isLoading = loading,
        isSearching = searching,
        searchResults = results,
        searchErrorMessage = searchError,
        isTranslating = translating,
        syncOffsetMs = settings.lyricsSyncOffsetMs,
        showControls = settings.showLyricsControls,
        showTranslation = settings.showLyricsTranslation,
        showRomanization = settings.showLyricsRomanization,
        onClose = onClose,
        onPlayPause = manager::togglePlayPause,
        onNext = manager::playNext,
        onPrevious = manager::playPrevious,
        onSeek = manager::seekTo,
        onRefresh = { viewModel.refreshLyrics(track) },
        onSearch = { title, artist -> viewModel.searchLyrics(track, title, artist) },
        onSelectSearchResult = { viewModel.selectLyricsSearchResult(track, it) },
        onSaveLyrics = { viewModel.saveLyrics(track, it) },
        onTranslate = { viewModel.translateLyrics(track, it) },
        onSyncOffsetChange = viewModel::setLyricsSyncOffset,
        onShowControlsChange = viewModel::setShowLyricsControls,
        onShowTranslationChange = viewModel::setShowLyricsTranslation,
        onShowRomanizationChange = viewModel::setShowLyricsRomanization,
    )
}

/** A NavHost destination that exposes its animation scope for shared-element transitions. */
private inline fun <reified T : Any> androidx.navigation.NavGraphBuilder.screen(
    noinline enterTransition: (androidx.compose.animation.AnimatedContentTransitionScope<androidx.navigation.NavBackStackEntry>.() -> EnterTransition?)? = null,
    noinline exitTransition: (androidx.compose.animation.AnimatedContentTransitionScope<androidx.navigation.NavBackStackEntry>.() -> ExitTransition?)? = null,
    noinline content: @Composable androidx.compose.animation.AnimatedContentScope.(androidx.navigation.NavBackStackEntry) -> Unit,
) {
    composable<T>(enterTransition = enterTransition, exitTransition = exitTransition) { entry ->
        CompositionLocalProvider(com.moodify.app.ui.designsystem.LocalNavAnimatedScope provides this) {
            content(entry)
        }
    }
}
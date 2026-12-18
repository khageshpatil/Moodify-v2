package com.moodify.app.ui.social

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.moodify.app.data.social.FriendPresence
import com.moodify.app.data.social.SharedItem
import com.moodify.app.data.social.SocialState
import com.moodify.app.data.social.SocialUser
import com.moodify.app.ui.designsystem.ArtworkImage
import com.moodify.app.ui.designsystem.AuraGlow
import com.moodify.app.ui.designsystem.EmptyState
import com.moodify.app.ui.designsystem.EqualizerBars
import com.moodify.app.ui.designsystem.LocalMoodifyActions
import com.moodify.app.ui.designsystem.SectionHeader
import com.moodify.app.ui.designsystem.placeholderHue
import com.moodify.app.ui.designsystem.pressable
import com.moodify.app.ui.theme.Radii
import com.moodify.app.ui.theme.Spacing

/** The Friends tab: requests, what friends are playing, songs they sent you. */
@Composable
fun FriendsScreen(
    state: SocialState,
    bottomPadding: Dp,
    onOpenAccount: () -> Unit,
    onAddFriend: (code: String, note: String) -> Unit,
    onAccept: (SocialUser) -> Unit,
    onIgnore: (SocialUser) -> Unit,
    onRemove: (SocialUser) -> Unit,
    onBlock: (SocialUser) -> Unit,
    onReport: (SocialUser, String) -> Unit,
    onDismissShared: (Long) -> Unit,
    onRefresh: () -> Unit,
    onJoinRoom: (String) -> Unit = {},
    onFollow: (SocialUser) -> Unit = {},
    conversations: List<com.moodify.app.data.social.ConversationRow> = emptyList(),
    onOpenChat: (String) -> Unit = {},
    onListenTogether: (SocialUser) -> Unit = {},
    nowPlayingTitle: String? = null,
    onSendNowPlaying: (SocialUser) -> Unit = {},
    prefillCode: String? = null,
    listState: LazyListState = rememberLazyListState(),
    onStartRoom: () -> Unit = {},
    /** Friends you hide from (they see you offline). */
    hiddenFrom: List<String> = emptyList(),
    onSetHidden: (SocialUser, Boolean) -> Unit = { _, _ -> },
    /** Takes back a request you sent. */
    onCancelRequest: (SocialUser) -> Unit = {},
    onLoadBlocked: () -> Unit = {},
    onUnblock: (com.moodify.app.data.social.BlockedPerson) -> Unit = {},
) {
    val actions = LocalMoodifyActions.current
    val context = LocalContext.current
    var adding by rememberSaveable { mutableStateOf(prefillCode != null) }
    var menuFor by remember { mutableStateOf<SocialUser?>(null) }
    var profileFor by remember { mutableStateOf<SocialUser?>(null) }
    var showingCode by rememberSaveable { mutableStateOf(false) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var showBlocked by rememberSaveable { mutableStateOf(false) }
    /** The code to put in the Add dialog: from a scan, or from an invite link. */
    var scanned by rememberSaveable { mutableStateOf(prefillCode) }
    // An invite link can arrive while this screen is already showing. MainActivity clears
    // the pending code straight away, so keep a copy and open the dialog with it.
    LaunchedEffect(prefillCode) {
        if (prefillCode != null) {
            scanned = prefillCode
            adding = true
        }
    }
    val scan = {
        scanFriendCode(
            context,
            onCode = { scanned = it; adding = true },
            onError = { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show() },
        )
    }
    LaunchedEffect(state.myCode, state.serverConfigured) { if (state.myCode != null) onRefresh() }
    // Blocked people are only fetched once the friends list itself loaded: no point asking a dead server twice.
    LaunchedEffect(state.friendsLoaded) { if (state.friendsLoaded) onLoadBlocked() }

    val friends = state.lists.friends
    val listening = friends.mapNotNull { friend -> state.presence[friend.code]?.takeIf { it.online && it.playing && it.track != null }?.let { friend to it } }

    Box(Modifier.fillMaxSize()) {
        AuraGlow(intensity = 0.7f, height = 320.dp)
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomPadding + Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item(key = "header") {
                Row(
                    Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(start = Spacing.gutter, end = Spacing.gutter, top = Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Friends", style = MaterialTheme.typography.displaySmall, modifier = Modifier.weight(1f).semantics { heading() })
                    // Once you have a friend, your code moves from a big card to this button.
                    if (state.myCode != null && friends.isNotEmpty()) {
                        IconButton(onClick = { showingCode = true }) { Icon(Icons.Rounded.QrCode2, contentDescription = "Your code") }
                    }
                    if (state.myCode != null) {
                        IconButton(
                            onClick = { adding = true },
                            modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                        ) { Icon(Icons.Rounded.PersonAdd, contentDescription = "Add a friend", tint = MaterialTheme.colorScheme.onPrimary) }
                    }
                }
            }

            if (state.myCode == null) {
                item(key = "setup") { FriendsIntro(onGetCode = onOpenAccount) }
                return@LazyColumn
            }

            item(key = "alertsOff") { AlertsOffRow() }

            // Until the list has come from the server once, an empty list means "don't know yet":
            // never tell someone with friends to "add your first friend".
            if (state.serverConfigured && !state.friendsLoaded) {
                item(key = "unloaded") { FriendsUnavailable(loading = state.loading || state.error == null, onRetry = onRefresh) }
                return@LazyColumn
            }
            if (state.error != null) item(key = "stale") { StaleListNote(onRetry = onRefresh) }

            if (state.lists.incoming.isNotEmpty()) {
                item(key = "requestsHeader") { SmallHeader("Requests · ${state.lists.incoming.size}") }
                items(state.lists.incoming, key = { "in:${it.code}" }) { user ->
                    RequestRow(user, onAccept = { onAccept(user) }, onIgnore = { onIgnore(user) })
                }
            }

            if (friends.isEmpty()) item(key = "mycode") {
                Row(
                    Modifier
                        .padding(horizontal = Spacing.gutter)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radii.lg))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .pressable(pressedScale = 0.98f, onClick = onOpenAccount)
                        .padding(Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AvatarBubble(state.myCode, state.myName, state.myAvatar, 48.dp)
                    Spacer(Modifier.width(Spacing.md))
                    Column(Modifier.weight(1f)) {
                        Text("Your code", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        com.moodify.app.ui.designsystem.FontScaleCap(1.4f) {
                            Text(state.myCode, style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                        }
                        Text(
                            when {
                                !state.serverConfigured -> "Friends go live soon. Your code is saved."
                                state.connected -> "Connected"
                                else -> "Connecting…"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { showingCode = true }) { Icon(Icons.Rounded.QrCode2, contentDescription = "Show your code as a QR") }
                    IconButton(onClick = { shareCode(context, state.myCode) }) { Icon(Icons.Rounded.Share, contentDescription = "Share your code") }
                }
            }

            if (listening.isNotEmpty()) {
                item(key = "listeningHeader") { SmallHeader("Listening now") }
                items(listening, key = { "live:${it.first.code}" }) { (friend, presence) ->
                    ListeningRow(friend, presence, onPlay = { presence.track?.let { actions.play(it, listOf(it)) } }, onFollow = { onFollow(friend) })
                }
            }
            if (friends.isNotEmpty()) {
                item(key = "startRoom") {
                    androidx.compose.material3.OutlinedButton(
                        onClick = onStartRoom,
                        modifier = Modifier.padding(horizontal = Spacing.gutter).fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text("Start a room")
                    }
                }
            }

            // One list: friends you've talked to first (newest chat on top), then the rest.
            val chatsByPeer = conversations.associateBy { it.last.peer }
            val ordered = friends.sortedWith(
                compareByDescending<SocialUser> { chatsByPeer[it.code]?.last?.sentAtMs ?: 0L }.thenBy { it.displayName.lowercase() },
            )
            val sameNames = friends.groupingBy { it.displayName.trim().lowercase() }.eachCount().filterValues { it > 1 }.keys
            val formerChats = conversations.filter { c -> friends.none { it.code == c.last.peer } }

            if (friends.isNotEmpty()) item(key = "friendsHeader") { SmallHeader("Your friends · ${friends.size}") }
            if (friends.isEmpty() && state.lists.outgoing.isEmpty() && state.lists.incoming.isEmpty()) {
                item(key = "noFriends") { AddFirstFriend(onScan = scan, onShowCode = { showingCode = true }) }
            }
            items(ordered, key = { "f:${it.code}" }) { friend ->
                FriendChatRow(
                    user = friend,
                    presence = state.presence[friend.code],
                    chat = chatsByPeer[friend.code],
                    tag = if (friend.displayName.trim().lowercase() in sameNames) codeTag(friend.code) else null,
                    onOpen = { onOpenChat(friend.code) },
                    onProfile = { profileFor = friend },
                )
            }
            // Chats with people who are no longer friends: one quiet row, not a list of "former friends".
            if (formerChats.isNotEmpty()) {
                item(key = "archived") {
                    TextButton(onClick = { showArchived = !showArchived }, modifier = Modifier.padding(horizontal = Spacing.sm)) {
                        Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text("Archived chats · ${formerChats.size}")
                    }
                }
                if (showArchived) {
                    items(formerChats, key = { "old:${it.last.peer}" }) { row ->
                        ConversationRowItem(row, name = "Not friends · ${codeTag(row.last.peer)}", onOpen = { onOpenChat(row.last.peer) })
                    }
                }
            }
            if (state.lists.outgoing.isNotEmpty()) {
                item(key = "outgoingHeader") { SmallHeader("Sent requests · ${state.lists.outgoing.size}") }
                items(state.lists.outgoing, key = { "out:${it.code}" }) { user ->
                    FriendRow(user, presence = null, waiting = true, onOpen = { profileFor = user })
                }
            }
            val blocked = state.blocked.orEmpty()
            if (blocked.isNotEmpty()) {
                item(key = "blocked") {
                    TextButton(onClick = { showBlocked = true }, modifier = Modifier.padding(horizontal = Spacing.sm)) {
                        Text("Blocked people · ${blocked.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (adding) {
        // A different code (a second invite link) starts the dialog afresh.
        key(scanned) {
            AddFriendDialog(
                initialCode = scanned.orEmpty(),
                onScan = { adding = false; scan() },
                onDismiss = { adding = false; scanned = null },
                onAdd = { code, note -> onAddFriend(code, note); adding = false; scanned = null },
            )
        }
    }
    if (showingCode && state.myCode != null) {
        MyCodeSheet(code = state.myCode, name = state.myName, onDismiss = { showingCode = false })
    }
    profileFor?.let { user ->
        val isFriend = friends.any { it.code == user.code }
        FriendProfileSheet(
            user = user,
            presence = state.presence[user.code],
            isFriend = isFriend,
            nowPlayingTitle = nowPlayingTitle,
            onMessage = { profileFor = null; onOpenChat(user.code) },
            onFollow = { profileFor = null; onFollow(user) },
            onListenTogether = { profileFor = null; onListenTogether(user) },
            onSendNowPlaying = { profileFor = null; onSendNowPlaying(user) },
            onMore = { profileFor = null; menuFor = user },
            onDismiss = { profileFor = null },
        )
    }
    val blockedNow = state.blocked.orEmpty()
    // The last person was unblocked: close the dialog, and don't let it reopen by itself later.
    LaunchedEffect(blockedNow.isEmpty()) { if (blockedNow.isEmpty()) showBlocked = false }
    if (showBlocked && blockedNow.isNotEmpty()) {
        BlockedDialog(blockedNow, onUnblock = onUnblock, onDismiss = { showBlocked = false })
    }
    menuFor?.let { user ->
        val pending = state.lists.outgoing.any { it.code == user.code }
        FriendMenu(
            user = user,
            pending = pending,
            hidden = user.code in hiddenFrom,
            onSetHidden = { hide -> onSetHidden(user, hide); menuFor = null },
            onDismiss = { menuFor = null },
            onRemove = { if (pending) onCancelRequest(user) else onRemove(user); menuFor = null },
            onBlock = { onBlock(user); menuFor = null },
            onReport = { reason -> onReport(user, reason); menuFor = null },
            onMessage = null,
        )
    }
}

@Composable
internal fun Avatar(user: SocialUser, size: Dp = 44.dp) = AvatarBubble(user.code, user.displayName, user.avatar, size)

@Composable
private fun RequestRow(user: SocialUser, onAccept: () -> Unit, onIgnore: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.gutter), verticalAlignment = Alignment.CenterVertically) {
        Avatar(user)
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(user.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(user.note?.takeIf(String::isNotBlank), user.code).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        TextButton(onClick = onIgnore) { Text("Ignore") }
        Button(onClick = onAccept) { Text("Accept") }
    }
}

@Composable
private fun SharedRow(item: SharedItem, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val title = if (item.roomId != null) "Listen together" else item.track?.title ?: item.collection?.title.orEmpty()
    val subtitle = when {
        item.roomId != null -> item.track?.let { "${it.title} · room ${item.roomId}" } ?: "Room ${item.roomId}"
        else -> item.track?.artist ?: item.collection?.type?.replaceFirstChar { it.uppercase() }.orEmpty()
    }
    val art = item.track?.albumArtUrl ?: item.collection?.artworkUrl.orEmpty()
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(pressedScale = 0.98f, onClick = onOpen)
            .padding(start = Spacing.gutter, end = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(url = art, contentDescription = null, placeholderKey = title, shape = RoundedCornerShape(Radii.sm), modifier = Modifier.size(52.dp))
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$subtitle · from ${item.fromName} · ${timeAgo(item.sentAtSeconds)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (item.roomId != null) FilledTonalButton(onClick = onOpen) { Text("Join") }
        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun ListeningRow(friend: SocialUser, presence: FriendPresence, onPlay: () -> Unit, onFollow: () -> Unit) {
    // "Listen along" replaces "Follow": your player follows theirs, and they're told.
    val track = presence.track ?: return
    Row(
        Modifier
            .padding(horizontal = Spacing.gutter)
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radii.lg))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .pressable(pressedScale = 0.98f, onClick = onPlay)
            .padding(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(url = track.albumArtUrl, contentDescription = null, placeholderKey = track.id, shape = RoundedCornerShape(Radii.md), modifier = Modifier.size(60.dp))
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EqualizerBars(playing = true, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(Spacing.xs))
                Text(friend.displayName, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1)
            }
            Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (presence.listeningAlong) {
                Text("Listening along with you", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (presence.allowAlong) FilledTonalButton(onClick = onFollow) { Text("Listen along") }
            TextButton(onClick = onPlay) { Text("Play this song") }
        }
    }
}

@Composable
private fun FriendRow(user: SocialUser, presence: FriendPresence?, waiting: Boolean = false, onChat: (() -> Unit)? = null, onOpen: (() -> Unit)? = null) {
    val status = if (waiting) "Request sent · waiting for them" else friendStatus(presence)
    Row(
        Modifier.fillMaxWidth()
            .then(if (onOpen != null) Modifier.pressable(pressedScale = 0.98f, onClick = onOpen) else Modifier)
            .padding(start = Spacing.gutter, end = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Avatar(user)
            if (presence?.online == true) OnlineDot(Modifier.align(Alignment.BottomEnd))
        }
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(user.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onChat != null) IconButton(onClick = onChat) { Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = "Message ${user.displayName}") }
        else IconButton(onClick = { onOpen?.invoke() }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Options for ${user.displayName}") }
    }
}

@Composable
private fun AddFriendDialog(initialCode: String, onScan: () -> Unit, onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var code by rememberSaveable { mutableStateOf(initialCode) }
    var note by rememberSaveable { mutableStateOf("") }
    val valid = com.moodify.app.data.social.MoodifyIdentity.normalizeCode(code) != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a friend") },
        text = {
            Column {
                androidx.compose.material3.OutlinedButton(onClick = onScan, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Spacing.sm))
                    Text("Scan their QR code")
                }
                Text(
                    "or type it",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = Spacing.sm),
                )
                OutlinedTextField(
                    value = code,
                    // A pasted share text ("Add me on Moodify: MOOD-…\nhttps://…") is longer than a code:
                    // pull the code out instead of cutting it off.
                    onValueChange = { typed -> code = if (typed.length > 20) (codeFromScan(typed) ?: typed.take(20)) else typed },
                    label = { Text("Their Moodify code") },
                    placeholder = { Text("MOOD-XXXX-XXXX") },
                    singleLine = true,
                    isError = code.length >= 8 && !valid,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                )
                Spacer(Modifier.height(Spacing.sm))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(60) },
                    label = { Text("Note (optional)") },
                    placeholder = { Text("It's Asha from college") },
                    singleLine = true,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(code, note) }, enabled = valid) { Text("Send request") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FriendMenu(
    user: SocialUser,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
    onBlock: () -> Unit,
    onReport: (String) -> Unit,
    onMessage: (() -> Unit)? = null,
    hidden: Boolean = false,
    onSetHidden: (Boolean) -> Unit = {},
    /** A request you sent, not a friend yet: "Cancel request" instead of "Remove friend". */
    pending: Boolean = false,
) {
    var confirm by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = Spacing.gutter).padding(bottom = Spacing.xl)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(user, 52.dp)
                Spacer(Modifier.width(Spacing.md))
                Column {
                    Text(user.displayName, style = MaterialTheme.typography.titleLarge)
                    Text(user.code, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            onMessage?.let { TextButton(onClick = it, modifier = Modifier.fillMaxWidth()) { Text("Message") } }
            if (!pending) TextButton(onClick = { onSetHidden(!hidden) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (hidden) "Show ${user.displayName} what I play" else "Hide what I play from ${user.displayName}")
            }
            TextButton(onClick = { confirm = "remove" }, modifier = Modifier.fillMaxWidth()) { Text(if (pending) "Cancel request" else "Remove friend") }
            TextButton(onClick = { confirm = "block" }, modifier = Modifier.fillMaxWidth()) { Text("Block", color = MaterialTheme.colorScheme.error) }
            TextButton(onClick = { confirm = "report" }, modifier = Modifier.fillMaxWidth()) { Text("Report", color = MaterialTheme.colorScheme.error) }
        }
    }
    when (confirm) {
        "remove" -> if (pending) {
            Confirm("Cancel your request to ${user.displayName}?", "They won't be told. You can send another later.", "Cancel request", onRemove) { confirm = null }
        } else {
            Confirm("Remove ${user.displayName}?", "You'll stop seeing each other's music.", "Remove", onRemove) { confirm = null }
        }
        "block" -> Confirm("Block ${user.displayName}?", "They won't be able to add you or send you anything, and they won't be told.", "Block", onBlock) { confirm = null }
        "report" -> ReportDialog(onReport = onReport, onDismiss = { confirm = null })
    }
}

@Composable
private fun Confirm(title: String, text: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(action, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ReportDialog(onReport: (String) -> Unit, onDismiss: () -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report") },
        text = {
            OutlinedTextField(value = reason, onValueChange = { reason = it.take(500) }, label = { Text("What happened?") }, minLines = 3)
        },
        confirmButton = { TextButton(onClick = { onReport(reason); onDismiss() }, enabled = reason.isNotBlank()) { Text("Send report") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Pick a friend to send a song or collection to: it arrives in your chat with them. Friends you
 * chatted with most recently come first. Tap a name to send; the chat button sends and opens the
 * chat so you can add a message. A link to share is only offered when you have no friends yet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendToFriendSheet(
    title: String,
    friends: List<SocialUser>,
    hasIdentity: Boolean,
    onPick: (SocialUser) -> Unit,
    onGetCode: () -> Unit,
    onDismiss: () -> Unit,
    onPickAndChat: (SocialUser) -> Unit = onPick,
    /** Friends are still loading from the server. */
    loading: Boolean = false,
    /** The server couldn't be reached, so the (empty) list isn't the real one. */
    unreachable: Boolean = false,
    onRetry: () -> Unit = {},
    onAddFriend: () -> Unit = {},
    /** Shares a link that plays this song and adds you; only for songs, only with no friends yet. */
    onInviteWithLink: (() -> Unit)? = null,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(bottom = Spacing.xl).verticalScroll(rememberScrollState())) {
            Text("Send \"$title\"", style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = Spacing.gutter))
            Text("Goes to your chat with them. End-to-end encrypted: only your friend can see it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Spacing.gutter))
            Spacer(Modifier.height(Spacing.md))
            when {
                !hasIdentity -> EmptyState(icon = Icons.Rounded.Group, title = "Get your Moodify code", message = "Add friends to send them music.", actionLabel = "Get your code", onAction = onGetCode)
                friends.isEmpty() && loading -> Row(
                    Modifier.fillMaxWidth().padding(Spacing.gutter),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(Spacing.md))
                    Text("Loading your friends…", style = MaterialTheme.typography.bodyMedium)
                }
                friends.isEmpty() && unreachable -> EmptyState(
                    icon = Icons.Rounded.Group,
                    title = "Couldn't reach your friends",
                    message = "Check your connection and try again.",
                    actionLabel = "Try again",
                    onAction = onRetry,
                )
                friends.isEmpty() -> Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.gutter), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text("No friends on Moodify yet.", style = MaterialTheme.typography.bodyLarge)
                    FilledTonalButton(onClick = onAddFriend, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text("Add a friend")
                    }
                    onInviteWithLink?.let { invite ->
                        TextButton(onClick = invite, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(Spacing.sm))
                            Text("Share a link to this song instead")
                        }
                    }
                }
                else -> friends.forEach { friend ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pressable(pressedScale = 0.98f) { onPick(friend) }
                            .semantics(mergeDescendants = true) { contentDescription = "Send to ${friend.displayName}" }
                            .padding(start = Spacing.gutter, end = Spacing.sm, top = Spacing.xs, bottom = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(friend)
                        Spacer(Modifier.width(Spacing.md))
                        Text(friend.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onPickAndChat(friend) }) {
                            Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = "Send and open chat with ${friend.displayName}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationRowItem(row: com.moodify.app.data.social.ConversationRow, name: String, onOpen: () -> Unit) {
    val last = row.last
    val preview = messagePreview(last)
    Row(
        Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = onOpen).padding(horizontal = Spacing.gutter, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(SocialUser(code = last.peer, displayName = name, boxPub = ByteArray(0)))
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                preview,
                style = MaterialTheme.typography.bodySmall,
                color = if (row.unread > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(Spacing.sm))
        Column(horizontalAlignment = Alignment.End) {
            Text(timeAgo(last.sentAtMs / 1000), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (row.unread > 0) {
                Text(
                    if (row.unread > 99) "99+" else row.unread.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(top = 2.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}

internal fun timeAgo(epochSeconds: Long): String {
    val minutes = ((System.currentTimeMillis() / 1000 - epochSeconds) / 60).coerceAtLeast(0)
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "${minutes}m ago"
        minutes < 24 * 60 -> "${minutes / 60}h ago"
        else -> "${minutes / (24 * 60)}d ago"
    }
}

/** The last 4 characters of a code, to tell two friends with the same name apart. */
internal fun codeTag(code: String) = code.takeLast(4)

/** What the last message was, in one line. */
internal fun messagePreview(last: com.moodify.app.data.social.ChatMessageEntity): String {
    val parsed = if (last.kind == "text") null else com.moodify.app.data.social.SharePayload.parse(last.body)
    val text = when (last.kind) {
        "text" -> last.body
        "track" -> "🎵 " + (parsed?.track?.title ?: "A song")
        "collection" -> "💿 " + (parsed?.collection?.title ?: "A collection")
        "playlist" -> "📃 " + (parsed?.playlist?.name ?: "A playlist")
        "room" -> "🎧 Listen together"
        else -> "Message"
    }
    return (if (last.fromMe) "You: " else "") + text
}

@Composable
private fun SmallHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = Spacing.gutter, end = Spacing.gutter, top = Spacing.sm).semantics { heading() },
    )
}

/**
 * A friend, and your chat with them in one row: tap to chat, tap the
 * picture for their profile. Unread chats are bold.
 */
@Composable
private fun FriendChatRow(
    user: SocialUser,
    presence: FriendPresence?,
    chat: com.moodify.app.data.social.ConversationRow?,
    tag: String?,
    onOpen: () -> Unit,
    onProfile: () -> Unit,
) {
    val unread = chat?.unread ?: 0
    val listening = presence?.takeIf { it.online && it.playing && it.track != null }
    val subtitle = when {
        chat != null && (unread > 0 || listening == null) -> messagePreview(chat.last)
        else -> friendStatus(presence)
    }
    Row(
        Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = onOpen).padding(horizontal = Spacing.gutter, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.clip(CircleShape).pressable(pressedScale = 0.92f, onClick = onProfile)) {
            Avatar(user)
            if (presence?.online == true) OnlineDot(Modifier.align(Alignment.BottomEnd))
        }
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    user.displayName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (unread > 0) androidx.compose.ui.text.font.FontWeight.Bold else null),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                tag?.let {
                    Text(" · ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(it, style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (listening != null && subtitle.startsWith("Listening")) {
                    EqualizerBars(playing = true, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(Spacing.xs))
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (unread > 0) androidx.compose.ui.text.font.FontWeight.SemiBold else null),
                    color = if (unread > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(Spacing.sm))
        Column(horizontalAlignment = Alignment.End) {
            chat?.let { Text(timeAgo(it.last.sentAtMs / 1000), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (unread > 0) {
                Text(
                    if (unread > 99) "99+" else unread.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(top = 2.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}

/** The list hasn't loaded yet: a spinner, or why not and how to try again. Never an empty list. */
@Composable
private fun FriendsUnavailable(loading: Boolean, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.gutter, vertical = Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally) {
        if (loading) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            Spacer(Modifier.height(Spacing.md))
            Text("Loading your friends…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text("Couldn't reach Moodify", style = MaterialTheme.typography.titleMedium)
            Text(
                "Your friends and chats will show up as soon as you're back online.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(vertical = Spacing.sm),
            )
            FilledTonalButton(onClick = onRetry) { Text("Try again") }
        }
    }
}

/** The list on screen is the last one we got; the server can't be reached right now. */
@Composable
private fun StaleListNote(onRetry: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.gutter)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = Spacing.lg, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Can't reach Moodify right now. This may be out of date.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) { Text("Retry") }
    }
}

@Composable
private fun BlockedDialog(
    blocked: List<com.moodify.app.data.social.BlockedPerson>,
    onUnblock: (com.moodify.app.data.social.BlockedPerson) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Blocked people") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "They can't add you or send you anything, and they aren't told. Unblocking doesn't make you friends again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Spacing.sm))
                blocked.forEach { person ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(person.name ?: "Moodify user", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(person.code, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { onUnblock(person) }) { Text("Unblock") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

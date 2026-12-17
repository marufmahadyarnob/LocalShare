package com.example.ui.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.MarkChatUnread
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.chat.model.ChatConversation
import com.example.chat.model.ConversationType
import com.example.domain.model.ClientSessionInfo
import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.ServerState
import com.example.hotspot.HotspotGuestState
import com.example.hotspot.HotspotHostState
import com.example.p2p.P2pGuestConnectionStatus
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightElevatedSurface
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber

enum class ChatListFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    ARCHIVED("Archived"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatListScreen(
    conversations: List<ChatConversation>,
    activeConversationId: String?,
    typingPeers: Map<String, String>,
    serverState: ServerState,
    networkSnapshot: NetworkSnapshot,
    sessions: List<ClientSessionInfo>,
    hasActiveQr: Boolean,
    isHotspotMode: Boolean = false,
    isHotspotGuest: Boolean = false,
    hotspotHostState: HotspotHostState? = null,
    hotspotGuestState: HotspotGuestState? = null,
    onSwitchToHotspotFiles: () -> Unit = {},
    onStartHotspotSharing: () -> Unit = {},
    onStopHotspotSharing: () -> Unit = {},
    onJoinGroupByCode: (String) -> Unit = {},
    onSelectConversation: (String) -> Unit,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onRestartServer: () -> Unit,
    onOpenQr: () -> Unit,
    onUrlCopied: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCreateGroup: () -> Unit = {},
    onOpenChatControls: () -> Unit = {},
    onTogglePin: (String) -> Unit,
    onToggleMute: (String) -> Unit,
    onToggleArchive: (String) -> Unit,
    onToggleMarkUnread: (String) -> Unit,
    onRenamePeer: (String, String?) -> Unit,
    onDeleteConversation: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboardManager = LocalClipboardManager.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(ChatListFilter.ALL) }
    var renamingConv by remember { mutableStateOf<ChatConversation?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deletingConv by remember { mutableStateOf<ChatConversation?>(null) }
    var showJoinGroupDialog by remember { mutableStateOf(false) }

    val unreadChatsCount = remember(conversations) {
        conversations.count { !it.isArchived && (it.unreadCount > 0 || it.markedUnread) }
    }
    val archivedCount = remember(conversations) {
        conversations.count { it.isArchived }
    }
    val onlinePeers = remember(conversations) {
        conversations.filter { !it.isArchived && it.isOnline }
    }

    val filteredConversations = remember(conversations, searchQuery, selectedFilter) {
        val needle = searchQuery.trim().lowercase()
        conversations.filter { conv ->
            val matchesFilter = when (selectedFilter) {
                ChatListFilter.ALL -> !conv.isArchived
                ChatListFilter.UNREAD -> !conv.isArchived && (conv.unreadCount > 0 || conv.markedUnread)
                ChatListFilter.ARCHIVED -> conv.isArchived
            }
            val matchesSearch = needle.isEmpty() ||
                conv.effectiveTitle.lowercase().contains(needle) ||
                conv.lastMessagePreview.lowercase().contains(needle) ||
                (conv.peerIp?.contains(needle) == true)
            matchesFilter && matchesSearch
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MidnightBackground,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            modifier = Modifier.size(36.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = ElectricBlue.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.35f)),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Forum,
                                    contentDescription = null,
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Chats",
                                style = MaterialTheme.typography.titleLarge,
                                color = PrimaryText,
                            )
                            val subtitle = when {
                                isHotspotMode && isHotspotGuest -> {
                                    val connected = hotspotGuestState?.connectionInfo?.status == P2pGuestConnectionStatus.CONNECTED
                                    if (connected) "Hotspot Guest • Connected" else "Hotspot Guest • Offline"
                                }
                                isHotspotMode -> {
                                    if (hotspotHostState?.isSharingActive == true) "Hotspot Host • Live"
                                    else "Hotspot Host • Offline"
                                }
                                serverState.isActiveOrPrepared -> "LocalShare Wi-Fi Chat"
                                else -> "Server Off"
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = SecondaryText,
                            )
                        }
                    }
                },
                actions = {
                    if (isHotspotMode) {
                        Surface(
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button, onClick = onSwitchToHotspotFiles)
                                .testTag("chat_switch_to_files_button"),
                            shape = RoundedCornerShape(14.dp),
                            color = MidnightSurface,
                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.42f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = "Switch to Files",
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Files",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PrimaryText,
                                )
                            }
                        }
                    } else {
                        val hasDevices = sessions.isNotEmpty()
                        Surface(
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button, onClick = onOpenDevices)
                                .testTag("chat_connected_devices_button"),
                            shape = RoundedCornerShape(14.dp),
                            color = if (hasDevices) SuccessGreen.copy(alpha = 0.14f) else MidnightSurface,
                            border = BorderStroke(
                                1.dp,
                                if (hasDevices) SuccessGreen.copy(alpha = 0.45f) else BorderSlate,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Devices,
                                    contentDescription = "Connected devices (${sessions.size})",
                                    tint = if (hasDevices) SuccessGreen else SecondaryText,
                                    modifier = Modifier.size(16.dp),
                                )
                                AnimatedContent(
                                    targetState = sessions.size,
                                    transitionSpec = {
                                        (slideInVertically { -it / 2 } + fadeIn(tween(180))) togetherWith
                                            (slideOutVertically { it / 2 } + fadeOut(tween(150)))
                                    },
                                    label = "chat_device_count_anim",
                                ) { count ->
                                    Text(
                                        text = "$count",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (count > 0) SuccessGreen else PrimaryText,
                                    )
                                }
                            }
                        }

                        if (serverState.isActiveOrPrepared) {
                            IconButton(
                                onClick = onRestartServer,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("chat_restart_server_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.cd_restart_server),
                                    tint = SecondaryText,
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("chat_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.cd_settings),
                            tint = PrimaryText,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                ),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (isHotspotGuest) showJoinGroupDialog = true else onOpenCreateGroup()
                },
                shape = CircleShape,
                containerColor = ElectricBlue,
                contentColor = MidnightBackground,
                modifier = Modifier.testTag(if (isHotspotGuest) "chat_fab_join_group" else "chat_fab_new_group"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GroupAdd,
                    contentDescription = if (isHotspotGuest) "Join Group" else "New Group",
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(ElectricBlue.copy(alpha = 0.09f), Color.Transparent),
                            center = Offset(size.width * 0.85f, 0f),
                            radius = size.width * 0.8f,
                        ),
                    )
                }
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                if (isHotspotMode) {
                    HotspotChatStatusBanner(
                        isHotspotGuest = isHotspotGuest,
                        hostState = hotspotHostState,
                        guestState = hotspotGuestState,
                        hasActiveQr = hasActiveQr,
                        onStartHostSharing = onStartHotspotSharing,
                        onStopHostSharing = onStopHotspotSharing,
                        onOpenQr = onOpenQr,
                        onCopyPairingUri = {
                            hotspotHostState?.qrPayloadUri?.let { uri ->
                                clipboardManager.setText(AnnotatedString(uri))
                                onUrlCopied()
                            }
                        },
                        onSwitchToFiles = onSwitchToHotspotFiles,
                    )
                } else {
                    ChatServerStatusBanner(
                        serverState = serverState,
                        networkSnapshot = networkSnapshot,
                        hasActiveQr = hasActiveQr,
                        onStartServer = onStartServer,
                        onStopServer = onStopServer,
                        onOpenQr = onOpenQr,
                        onCopyUrl = {
                            serverState.accessUrl?.let { url ->
                                clipboardManager.setText(AnnotatedString(url))
                                onUrlCopied()
                            }
                        },
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isHotspotGuest) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button, onClick = { showJoinGroupDialog = true })
                                .testTag("chat_join_group_button"),
                            shape = RoundedCornerShape(14.dp),
                            color = MidnightSurface,
                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.35f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GroupAdd,
                                    contentDescription = "Join Group",
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = "Join Group",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PrimaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button, onClick = onSwitchToHotspotFiles)
                                .testTag("chat_guest_files_button"),
                            shape = RoundedCornerShape(14.dp),
                            color = MidnightSurface,
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = "Files & Connect",
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = "Files & Connect",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PrimaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button, onClick = onOpenCreateGroup)
                                .testTag("chat_new_group_button"),
                            shape = RoundedCornerShape(14.dp),
                            color = MidnightSurface,
                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.35f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GroupAdd,
                                    contentDescription = "New Group",
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = "New Group",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PrimaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button, onClick = onOpenChatControls)
                                .testTag("chat_controls_button"),
                            shape = RoundedCornerShape(14.dp),
                            color = MidnightSurface,
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = "Chat Controls",
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = "Chat Controls",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PrimaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            item {
                AnimatedVisibility(
                    visible = onlinePeers.isNotEmpty(),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp),
                    ) {
                        items(onlinePeers, key = { "online_${it.id}" }) { peer ->
                            Column(
                                modifier = Modifier
                                    .width(62.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectConversation(peer.id) }
                                    .padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                ChatAvatar(
                                    title = peer.effectiveTitle,
                                    colorIndex = peer.avatarColorIndex,
                                    isOnline = true,
                                    size = 48.dp,
                                    avatarEmoji = peer.avatarEmoji,
                                    isGroup = peer.type == ConversationType.GROUP,
                                )
                                Text(
                                    text = peer.effectiveTitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PrimaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_search_input"),
                    placeholder = { Text("Search chats or IP...", color = SecondaryText) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = SecondaryText,
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = SecondaryText,
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MidnightSurface,
                        unfocusedContainerColor = MidnightSurface,
                        focusedBorderColor = ElectricBlue,
                        unfocusedBorderColor = BorderSlate,
                        focusedTextColor = PrimaryText,
                        unfocusedTextColor = PrimaryText,
                    ),
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChatListFilter.entries.forEach { filter ->
                        val suffix = when (filter) {
                            ChatListFilter.ALL -> ""
                            ChatListFilter.UNREAD -> if (unreadChatsCount > 0) " ($unreadChatsCount)" else ""
                            ChatListFilter.ARCHIVED -> if (archivedCount > 0) " ($archivedCount)" else ""
                        }
                        val selected = selectedFilter == filter
                        FilterChip(
                            selected = selected,
                            onClick = { selectedFilter = filter },
                            modifier = Modifier.testTag("chat_filter_${filter.name.lowercase()}"),
                            label = { Text("${filter.label}$suffix") },
                            shape = RoundedCornerShape(999.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MidnightSurface,
                                labelColor = SecondaryText,
                                selectedContainerColor = ElectricBlue.copy(alpha = 0.18f),
                                selectedLabelColor = ElectricBlue,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = BorderSlate,
                                selectedBorderColor = ElectricBlue,
                            ),
                        )
                    }
                }
            }

            if (filteredConversations.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = MidnightSurface,
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                modifier = Modifier.size(56.dp),
                                shape = CircleShape,
                                color = ElectricBlue.copy(alpha = 0.14f),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Forum,
                                        contentDescription = null,
                                        tint = ElectricBlue,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }
                            Text(
                                text = when {
                                    searchQuery.isNotBlank() -> "No matching conversations"
                                    selectedFilter == ChatListFilter.UNREAD -> "No unread chats"
                                    selectedFilter == ChatListFilter.ARCHIVED -> "No archived chats"
                                    else -> "No conversations yet"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = PrimaryText,
                            )
                            Text(
                                text = when {
                                    isHotspotMode && isHotspotGuest -> {
                                        if (hotspotGuestState?.connectionInfo?.status == P2pGuestConnectionStatus.CONNECTED) {
                                            "Connected to Host! Your direct chat appears automatically, or tap Join Group to enter an invite code."
                                        } else {
                                            "Tap Connect above to pair with a Host hotspot and start chatting over local P2P."
                                        }
                                    }
                                    isHotspotMode -> {
                                        if (hotspotHostState?.isSharingActive == true) {
                                            "Share the Hotspot QR code above. Paired Android Guests appear here as soon as they connect."
                                        } else {
                                            "Start Hotspot sharing above so paired LocalShare Guests can message and share files directly."
                                        }
                                    }
                                    serverState.isActiveOrPrepared -> {
                                        "Share the Wi-Fi access link or QR code above. Browser Guests appear here as soon as they connect."
                                    }
                                    else -> {
                                        "Start the Wi-Fi server above so nearby Guests on the same Wi-Fi network can open LocalShare in their browser."
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = SecondaryText,
                            )
                        }
                    }
                }
            } else {
                items(filteredConversations, key = { it.id }) { conv ->
                    ConversationRow(
                        conversation = conv,
                        isSelected = conv.id == activeConversationId,
                        typingPeerName = typingPeers[conv.id],
                        onClick = { onSelectConversation(conv.id) },
                        onTogglePin = { onTogglePin(conv.id) },
                        onToggleMute = { onToggleMute(conv.id) },
                        onToggleMarkUnread = { onToggleMarkUnread(conv.id) },
                        onRename = {
                            renamingConv = conv
                            renameText = conv.customNickname ?: conv.title
                        },
                        onToggleArchive = { onToggleArchive(conv.id) },
                        onDelete = { deletingConv = conv },
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            item { Spacer(modifier = Modifier.size(84.dp)) }
        }
    }

    val renameTarget = renamingConv
    if (renameTarget != null) {
        AlertDialog(
            onDismissRequest = { renamingConv = null },
            containerColor = MidnightSurface,
            titleContentColor = PrimaryText,
            textContentColor = SecondaryText,
            title = { Text("Rename contact") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { if (it.length <= 36) renameText = it },
                    singleLine = true,
                    label = { Text("Nickname") },
                    placeholder = { Text("Blank = use Guest name") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricBlue,
                        unfocusedBorderColor = BorderSlate,
                        focusedTextColor = PrimaryText,
                        unfocusedTextColor = PrimaryText,
                    ),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenamePeer(renameTarget.id, renameText)
                        renamingConv = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricBlue,
                        contentColor = MidnightBackground,
                    ),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingConv = null }) {
                    Text("Cancel", color = SecondaryText)
                }
            },
        )
    }

    val deleteTarget = deletingConv
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { deletingConv = null },
            containerColor = MidnightSurface,
            titleContentColor = PrimaryText,
            textContentColor = SecondaryText,
            title = { Text("Delete chat?") },
            text = {
                Text("Remove all messages with ${deleteTarget.effectiveTitle} from this device?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteConversation(deleteTarget.id)
                        deletingConv = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ErrorRed,
                        contentColor = MidnightBackground,
                    ),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingConv = null }) {
                    Text("Cancel", color = SecondaryText)
                }
            },
        )
    }

    if (showJoinGroupDialog) {
        JoinGroupCodeDialog(
            onDismiss = { showJoinGroupDialog = false },
            onJoinGroup = { code ->
                showJoinGroupDialog = false
                onJoinGroupByCode(code)
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    conversation: ChatConversation,
    isSelected: Boolean,
    typingPeerName: String?,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleMarkUnread: () -> Unit,
    onRename: () -> Unit,
    onToggleArchive: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { menuExpanded = true },
            )
            .testTag("chat_conversation_row_${conversation.id}"),
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) MidnightElevatedSurface else MidnightSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) ElectricBlue.copy(alpha = 0.5f) else BorderSlate,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ChatAvatar(
                title = conversation.effectiveTitle,
                colorIndex = conversation.avatarColorIndex,
                isOnline = conversation.isOnline,
                size = 54.dp,
                avatarEmoji = conversation.avatarEmoji,
                isGroup = conversation.type == ConversationType.GROUP,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = conversation.effectiveTitle,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = PrimaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (conversation.isPinned) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "Pinned",
                                tint = ElectricBlue,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        if (conversation.isMuted) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = "Muted",
                                tint = SecondaryText,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }

                    val timeStamp = if (conversation.lastMessageAtMs > 0L) {
                        conversation.lastMessageAtMs
                    } else {
                        conversation.lastActiveAtMs
                    }
                    Text(
                        text = formatConversationListTime(timeStamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (conversation.unreadCount > 0) ElectricBlue else SecondaryText,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val subtitleText = when {
                        typingPeerName != null -> "typing..."
                        conversation.draftText.isNotBlank() -> "Draft: ${conversation.draftText}"
                        else -> conversation.lastMessagePreview.ifBlank { "Tap to chat" }
                    }
                    val subtitleColor = when {
                        typingPeerName != null -> ElectricBlue
                        conversation.draftText.isNotBlank() -> WarningAmber
                        else -> SecondaryText
                    }
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    if (conversation.unreadCount > 0) {
                        val badgeBg = if (conversation.isMuted) SecondaryText.copy(alpha = 0.35f) else ElectricBlue
                        val badgeFg = if (conversation.isMuted) PrimaryText else MidnightBackground
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = badgeBg,
                        ) {
                            Text(
                                text = if (conversation.unreadCount > 99) "99+" else "${conversation.unreadCount}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = badgeFg,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    } else if (conversation.markedUnread) {
                        Surface(
                            modifier = Modifier.size(10.dp),
                            shape = CircleShape,
                            color = if (conversation.isMuted) SecondaryText else ElectricBlue,
                        ) {}
                    }
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Conversation options",
                        tint = SecondaryText,
                        modifier = Modifier.size(18.dp),
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = MidnightElevatedSurface,
                ) {
                    DropdownMenuItem(
                        text = { Text(if (conversation.isPinned) "Unpin" else "Pin", color = PrimaryText) },
                        leadingIcon = { Icon(Icons.Rounded.PushPin, null, tint = ElectricBlue) },
                        onClick = {
                            menuExpanded = false
                            onTogglePin()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (conversation.isMuted) "Unmute" else "Mute", color = PrimaryText) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.VolumeOff, null, tint = SecondaryText) },
                        onClick = {
                            menuExpanded = false
                            onToggleMute()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (conversation.markedUnread || conversation.unreadCount > 0) "Mark read" else "Mark unread",
                                color = PrimaryText,
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.MarkChatUnread, null, tint = ElectricBlue) },
                        onClick = {
                            menuExpanded = false
                            onToggleMarkUnread()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Rename", color = PrimaryText) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = ElectricBlue) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (conversation.isArchived) "Unarchive" else "Archive", color = PrimaryText) },
                        leadingIcon = {
                            Icon(
                                if (conversation.isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                null,
                                tint = WarningAmber,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleArchive()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete chat", color = ErrorRed) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = ErrorRed) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

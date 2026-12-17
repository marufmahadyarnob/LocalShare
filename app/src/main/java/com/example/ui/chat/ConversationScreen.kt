package com.example.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.chat.model.ChatAttachment
import com.example.chat.model.ChatConversation
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatMessageType
import com.example.chat.model.ChatParticipant
import com.example.chat.model.ChatPreferences
import com.example.chat.model.ChatStickers
import com.example.chat.model.ConversationType
import com.example.chat.model.ParticipantRole
import com.example.p2p.P2pTransferItem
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ConversationScreen(
    conversation: ChatConversation,
    allConversations: List<ChatConversation>,
    typingPeerName: String?,
    showBackButton: Boolean,
    chatPreferences: ChatPreferences = ChatPreferences(),
    viewerPeerId: String = ChatIds.HOST_PEER_ID,
    isHotspotMode: Boolean = false,
    isHotspotGuest: Boolean = false,
    offlineBannerText: String? = null,
    attachmentTransfers: Map<String, P2pTransferItem> = emptyMap(),
    onCancelAttachmentTransfer: (String) -> Unit = {},
    onRetryAttachmentDownload: (ChatAttachment) -> Unit = {},
    onRetryFailedMessage: (ChatMessage) -> Unit = {},
    observeMessages: (String, Int) -> Flow<List<ChatMessage>>,
    observeParticipants: (String) -> Flow<List<ChatParticipant>> = { flowOf(emptyList()) },
    loadKnownGuestPeers: suspend () -> List<ChatParticipant> = { emptyList() },
    hasOlderMessages: suspend (String, Long) -> Boolean,
    searchMessages: suspend (String, String) -> List<ChatMessage>,
    onBack: () -> Unit,
    onSendMessage: (
        body: String,
        replyToId: String?,
        topicName: String?,
        isSilent: Boolean,
        scheduledForMs: Long?,
        sendWhenOnline: Boolean,
    ) -> Unit,
    onSendSticker: (stickerId: String, replyToId: String?, topicName: String?, isSilent: Boolean) -> Unit,
    onSendMediaUris: (
        uris: List<Uri>,
        caption: String,
        topicName: String?,
        isViewOnce: Boolean,
        replyToId: String?,
        isSilent: Boolean,
        sendWhenOnline: Boolean,
    ) -> Unit,
    onSendVoiceNote: (audioFile: File, durationMs: Long, replyToId: String?, topicName: String?, isSilent: Boolean) -> Unit,
    onEditMessage: (messageId: String, newBody: String) -> Unit,
    onDeleteMessage: (messageId: String, forEveryone: Boolean) -> Unit,
    onTogglePinMessage: (messageId: String, desiredPinned: Boolean?) -> Unit,
    onToggleReaction: (messageId: String, emoji: String) -> Unit,
    onForwardMessages: (messageIds: List<String>, targetConversationId: String) -> Unit,
    onSetAutoDelete: (seconds: Int) -> Unit,
    onMarkViewOnceViewed: (attachmentId: String) -> Unit,
    onOpenOwnedMedia: (localPath: String, mimeType: String, displayName: String) -> Unit,
    onExportOwnedMedia: (localPath: String, destUri: Uri, displayName: String) -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    onMarkRead: () -> Unit,
    onSaveDraft: (String) -> Unit,
    onTogglePin: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleArchive: () -> Unit,
    onRenamePeer: (String?) -> Unit,
    onDeleteConversation: () -> Unit,
    onUpdateGroupInfo: (title: String, description: String, avatarEmoji: String?) -> Unit = { _, _, _ -> },
    onRegenerateInviteCode: () -> Unit = {},
    onAddGroupMembers: (List<String>) -> Unit = {},
    onSetMemberRole: (String, ParticipantRole) -> Unit = { _, _ -> },
    onSetMemberMuted: (String, Boolean) -> Unit = { _, _ -> },
    onRemoveMember: (String, Boolean) -> Unit = { _, _ -> },
    onInviteCodeCopied: () -> Unit = {},
    onMessageCopied: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val isGroup = conversation.type == ConversationType.GROUP

    var messageLimit by remember(conversation.id) { mutableIntStateOf(60) }
    val messagesFlow = remember(conversation.id, messageLimit) {
        observeMessages(conversation.id, messageLimit)
    }
    val messages by messagesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    val participantsFlow = remember(conversation.id, isGroup) {
        if (isGroup) observeParticipants(conversation.id) else flowOf(emptyList())
    }
    val participants by participantsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val activeParticipants = remember(participants) { participants.filter { !it.isBlocked } }

    var selectedTopic by remember(conversation.id) { mutableStateOf<String?>(null) }
    val availableTopics = remember(messages, isGroup) {
        if (!isGroup) emptyList()
        else messages.mapNotNull { it.topicName?.trim()?.takeIf { t -> t.isNotEmpty() } }.distinct()
    }
    val visibleMessages = remember(messages, selectedTopic) {
        val topic = selectedTopic
        if (topic.isNullOrBlank()) messages
        else messages.filter { it.topicName.equals(topic, ignoreCase = true) || it.messageType == ChatMessageType.SYSTEM }
    }

    var hasOlder by remember(conversation.id) { mutableStateOf(false) }
    val oldestTimestamp = messages.firstOrNull()?.createdAtMs
    LaunchedEffect(conversation.id, oldestTimestamp, messages.size) {
        hasOlder = if (oldestTimestamp != null && messages.size >= messageLimit) {
            hasOlderMessages(conversation.id, oldestTimestamp)
        } else {
            false
        }
    }

    var composerText by remember(conversation.id) { mutableStateOf(conversation.draftText) }
    var replyTarget by remember(conversation.id) { mutableStateOf<ChatMessage?>(null) }
    var editingTarget by remember(conversation.id) { mutableStateOf<ChatMessage?>(null) }
    var emojiTrayOpen by remember(conversation.id) { mutableStateOf(false) }

    // Selection & dialogs
    var selectedIds by remember(conversation.id) { mutableStateOf(emptySet<String>()) }
    val selectionMode = selectedIds.isNotEmpty()
    var actionTargetMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }

    // In-chat search
    var searchOpen by remember(conversation.id) { mutableStateOf(false) }
    var searchQuery by remember(conversation.id) { mutableStateOf("") }
    var searchMatches by remember(conversation.id) { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var searchCursor by remember(conversation.id) { mutableIntStateOf(0) }

    // Pinned messages cycle
    val pinnedMessages = remember(messages) { messages.filter { it.isPinned && !it.isDeleted } }
    var pinnedIndex by remember(conversation.id) { mutableIntStateOf(0) }

    // Pickers & media viewers
    var showAttachPickerDialog by remember { mutableStateOf(false) }
    var pendingUploadUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var showSendOptionsDialog by remember { mutableStateOf(false) }
    var forwardIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var showAutoDeleteDialog by remember { mutableStateOf(false) }
    var galleryAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    var videoAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    var viewOnceAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    var pendingSaveAttachment by remember { mutableStateOf<ChatAttachment?>(null) }

    // Top bar dialogs & profile sheet
    var menuExpanded by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember(conversation.id) { mutableStateOf(conversation.customNickname ?: conversation.title) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showProfileSheet by remember(conversation.id) { mutableStateOf(false) }
    var knownGuestPeers by remember { mutableStateOf<List<ChatParticipant>>(emptyList()) }

    val composerFocusRequester = remember(conversation.id) { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val isImeVisible = WindowInsets.isImeVisible

    LaunchedEffect(showProfileSheet) {
        if (showProfileSheet && isGroup) {
            knownGuestPeers = loadKnownGuestPeers()
        }
    }

    // Voice recorder
    val voiceRecorder = remember(conversation.id) { HostVoiceRecorder(context) }
    var isRecordingVoice by remember(conversation.id) { mutableStateOf(false) }
    var recordingElapsedMs by remember(conversation.id) { mutableLongStateOf(0L) }

    LaunchedEffect(isRecordingVoice) {
        if (isRecordingVoice) {
            recordingElapsedMs = 0L
            while (isRecordingVoice) {
                delay(250L)
                recordingElapsedMs += 250L
            }
        }
    }

    DisposableEffect(conversation.id) {
        onDispose {
            voiceRecorder.cancel()
            onTypingChanged(false)
            onSaveDraft(composerText)
        }
    }

    if (showBackButton) {
        BackHandler {
            when {
                selectionMode -> selectedIds = emptySet()
                searchOpen -> {
                    searchOpen = false
                    searchQuery = ""
                }
                emojiTrayOpen -> emojiTrayOpen = false
                else -> onBack()
            }
        }
    }

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10),
        onResult = { uris ->
            if (uris.isNotEmpty()) pendingUploadUris = uris
        },
    )

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) pendingUploadUris = uris
        },
    )

    val saveFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
        onResult = { uri ->
            val att = pendingSaveAttachment
            pendingSaveAttachment = null
            if (uri != null && att != null) {
                onExportOwnedMedia(att.localFilePath, uri, att.fileName)
            }
        },
    )

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                if (voiceRecorder.start()) {
                    isRecordingVoice = true
                } else {
                    Toast.makeText(context, "Unable to start microphone", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(context, "Microphone permission is required for voice notes", Toast.LENGTH_SHORT).show()
            }
        },
    )

    fun startVoiceNoteFlow() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            if (voiceRecorder.start()) {
                isRecordingVoice = true
            } else {
                Toast.makeText(context, "Unable to start microphone", Toast.LENGTH_SHORT).show()
            }
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun jumpToMessage(messageId: String) {
        val idx = visibleMessages.indexOfFirst { it.id == messageId }
        if (idx >= 0) {
            val offset = if (hasOlder) 1 else 0
            coroutineScope.launch {
                listState.animateScrollToItem(idx + offset)
                highlightedMessageId = messageId
                delay(1800L)
                if (highlightedMessageId == messageId) highlightedMessageId = null
            }
        }
    }

    LaunchedEffect(searchQuery, searchOpen, messages.size) {
        if (!searchOpen || searchQuery.isBlank()) {
            searchMatches = emptyList()
            searchCursor = 0
        } else {
            val found = searchMessages(conversation.id, searchQuery)
            searchMatches = found
            searchCursor = 0
            found.firstOrNull()?.let { jumpToMessage(it.id) }
        }
    }

    // Auto-scroll on initial load and new messages near bottom
    val lastMsgId = visibleMessages.lastOrNull()?.id
    var initialScrolled by remember(conversation.id) { mutableStateOf(false) }
    LaunchedEffect(conversation.id, lastMsgId) {
        if (visibleMessages.isEmpty()) return@LaunchedEffect
        val total = visibleMessages.size
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        val nearBottom = !initialScrolled || lastVisible >= total - 3
        if (nearBottom && !searchOpen) {
            listState.scrollToItem(total - 1)
            initialScrolled = true
        }
        onMarkRead()
    }

    LaunchedEffect(composerText, conversation.id) {
        if (composerText.isNotBlank() && editingTarget == null) {
            onTypingChanged(true)
            delay(2_200L)
            onTypingChanged(false)
        } else {
            onTypingChanged(false)
        }
    }

    var wasImeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(isImeVisible) {
        if (isImeVisible && !wasImeVisible) {
            emojiTrayOpen = false
        }
        wasImeVisible = isImeVisible
        if (isImeVisible && visibleMessages.isNotEmpty() && !searchOpen) {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (lastVisible >= visibleMessages.lastIndex - 3) {
                listState.animateScrollToItem(visibleMessages.lastIndex)
            }
        }
    }

    val showScrollToBottom by remember {
        derivedStateOf { messages.isNotEmpty() && listState.canScrollForward }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("conversation_screen"),
        containerColor = MidnightBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { selectedIds = emptySet() }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel selection", tint = PrimaryText)
                        }
                    },
                    title = {
                        Text("${selectedIds.size} selected", color = PrimaryText)
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                val text = messages
                                    .filter { it.id in selectedIds && !it.isDeleted && it.body.isNotBlank() }
                                    .joinToString("\n") { it.body }
                                if (text.isNotBlank()) {
                                    clipboardManager.setText(AnnotatedString(text))
                                    onMessageCopied()
                                }
                                selectedIds = emptySet()
                            },
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy selected", tint = PrimaryText)
                        }
                        IconButton(
                            onClick = {
                                forwardIds = selectedIds.toList()
                                selectedIds = emptySet()
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Forward, contentDescription = "Forward selected", tint = ElectricBlue)
                        }
                        IconButton(
                            onClick = {
                                selectedIds.forEach { onDeleteMessage(it, false) }
                                selectedIds = emptySet()
                            },
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete selected", tint = ErrorRed)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MidnightSurface),
                )
            } else {
                Column {
                    TopAppBar(
                        navigationIcon = {
                            if (showBackButton) {
                                IconButton(
                                    onClick = onBack,
                                    modifier = Modifier.testTag("conversation_back_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = stringResource(R.string.cd_back),
                                        tint = PrimaryText,
                                    )
                                }
                            }
                        },
                        title = {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        keyboardController?.hide()
                                        showProfileSheet = true
                                    }
                                    .padding(vertical = 3.dp, horizontal = 2.dp)
                                    .testTag("conversation_profile_header"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ChatAvatar(
                                    title = conversation.effectiveTitle,
                                    colorIndex = conversation.avatarColorIndex,
                                    isOnline = conversation.isOnline,
                                    size = 40.dp,
                                    avatarEmoji = conversation.avatarEmoji,
                                    isGroup = isGroup,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = conversation.effectiveTitle,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = PrimaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val autoDelTag = if (conversation.autoDeleteSeconds > 0) {
                                        val label = ChatStickers.autoDeletePresets.firstOrNull { it.first == conversation.autoDeleteSeconds }?.second
                                            ?: "${conversation.autoDeleteSeconds}s"
                                        " • ⏱ $label"
                                    } else ""
                                    val subText = when {
                                        typingPeerName != null -> if (isGroup) "$typingPeerName is typing..." else "typing..."
                                        isGroup -> {
                                            val onlineCount = activeParticipants.count { it.isOnline }
                                            "${activeParticipants.size} members" +
                                                (if (onlineCount > 0) " • $onlineCount online" else "") +
                                                autoDelTag
                                        }
                                        conversation.isOnline -> "online$autoDelTag"
                                        conversation.lastActiveAtMs > 0L -> "last seen ${formatConversationListTime(conversation.lastActiveAtMs)}$autoDelTag"
                                        else -> "${conversation.peerIp ?: if (isHotspotMode) "Hotspot Peer" else "Browser Guest"}$autoDelTag"
                                    }
                                    val subColor = when {
                                        typingPeerName != null -> ElectricBlue
                                        conversation.isOnline -> SuccessGreen
                                        else -> SecondaryText
                                    }
                                    Text(
                                        text = subText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = subColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        actions = {
                            if (isGroup) {
                                IconButton(
                                    onClick = {
                                        keyboardController?.hide()
                                        showProfileSheet = true
                                    },
                                    modifier = Modifier.testTag("conversation_group_info_button"),
                                ) {
                                    Icon(Icons.Rounded.Group, contentDescription = "Group info", tint = ElectricBlue)
                                }
                            }
                            IconButton(
                                onClick = {
                                    searchOpen = !searchOpen
                                    if (!searchOpen) searchQuery = ""
                                },
                                modifier = Modifier.testTag("conversation_search_button"),
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = "Search chat", tint = PrimaryText)
                            }
                            Box {
                                IconButton(
                                    onClick = { menuExpanded = true },
                                    modifier = Modifier.testTag("conversation_menu_button"),
                                ) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = "Conversation actions", tint = PrimaryText)
                                }
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false },
                                    containerColor = MidnightElevatedSurface,
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(if (isGroup) "Group info & members" else "View contact info", color = PrimaryText) },
                                        leadingIcon = {
                                            Icon(
                                                if (isGroup) Icons.Rounded.Group else Icons.Rounded.Info,
                                                null,
                                                tint = ElectricBlue,
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            keyboardController?.hide()
                                            showProfileSheet = true
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Disappearing messages", color = PrimaryText) },
                                        leadingIcon = { Icon(Icons.Rounded.AutoDelete, null, tint = ElectricBlue) },
                                        onClick = {
                                            menuExpanded = false
                                            showAutoDeleteDialog = true
                                        },
                                    )
                                    if (!isGroup) {
                                        DropdownMenuItem(
                                            text = { Text("Rename contact", color = PrimaryText) },
                                            leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = ElectricBlue) },
                                            onClick = {
                                                menuExpanded = false
                                                renameInput = conversation.customNickname ?: conversation.title
                                                showRenameDialog = true
                                            },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(if (conversation.isPinned) "Unpin chat" else "Pin chat", color = PrimaryText) },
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
                                        text = { Text(if (conversation.isArchived) "Unarchive" else "Archive", color = PrimaryText) },
                                        leadingIcon = { Icon(Icons.Rounded.Archive, null, tint = WarningAmber) },
                                        onClick = {
                                            menuExpanded = false
                                            onToggleArchive()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (isGroup) "Delete group" else "Delete chat", color = ErrorRed) },
                                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = ErrorRed) },
                                        onClick = {
                                            menuExpanded = false
                                            showDeleteDialog = true
                                        },
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MidnightSurface),
                    )

                    AnimatedVisibility(visible = searchOpen) {
                        Surface(color = MidnightSurface) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    placeholder = { Text("Search messages...", color = SecondaryText) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = ElectricBlue,
                                        unfocusedBorderColor = BorderSlate,
                                        focusedTextColor = PrimaryText,
                                        unfocusedTextColor = PrimaryText,
                                    ),
                                )
                                if (searchMatches.isNotEmpty()) {
                                    Text(
                                        text = "${searchCursor + 1}/${searchMatches.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricBlue,
                                    )
                                    IconButton(
                                        onClick = {
                                            val next = if (searchCursor - 1 < 0) searchMatches.lastIndex else searchCursor - 1
                                            searchCursor = next
                                            jumpToMessage(searchMatches[next].id)
                                        },
                                    ) {
                                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match", tint = PrimaryText)
                                    }
                                    IconButton(
                                        onClick = {
                                            val next = (searchCursor + 1) % searchMatches.size
                                            searchCursor = next
                                            jumpToMessage(searchMatches[next].id)
                                        },
                                    ) {
                                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match", tint = PrimaryText)
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        searchOpen = false
                                        searchQuery = ""
                                    },
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Close search", tint = SecondaryText)
                                }
                            }
                        }
                    }

                    if (pinnedMessages.isNotEmpty()) {
                        val activePin = pinnedMessages[pinnedIndex.coerceIn(0, pinnedMessages.lastIndex)]
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    jumpToMessage(activePin.id)
                                    if (pinnedMessages.size > 1) {
                                        pinnedIndex = (pinnedIndex + 1) % pinnedMessages.size
                                    }
                                },
                            color = MidnightElevatedSurface,
                            border = BorderStroke(0.5.dp, BorderSlate),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.PushPin, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (pinnedMessages.size > 1) "Pinned (${pinnedIndex.coerceIn(0, pinnedMessages.lastIndex) + 1}/${pinnedMessages.size})" else "Pinned message",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = ElectricBlue,
                                    )
                                    Text(
                                        text = activePin.body.ifBlank { activePin.primaryAttachment?.fileName ?: "Attachment" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PrimaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = { onTogglePinMessage(activePin.id, false) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Unpin", tint = SecondaryText, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    if (isGroup && availableTopics.isNotEmpty()) {
                        Surface(
                            color = MidnightSurface,
                            border = BorderStroke(0.5.dp, BorderSlate),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = selectedTopic == null,
                                    onClick = { selectedTopic = null },
                                    label = { Text("All topics") },
                                    shape = RoundedCornerShape(999.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MidnightBackground,
                                        labelColor = SecondaryText,
                                        selectedContainerColor = ElectricBlue.copy(alpha = 0.18f),
                                        selectedLabelColor = ElectricBlue,
                                    ),
                                )
                                availableTopics.forEach { topic ->
                                    val active = selectedTopic.equals(topic, ignoreCase = true)
                                    FilterChip(
                                        selected = active,
                                        onClick = { selectedTopic = if (active) null else topic },
                                        label = { Text("#$topic") },
                                        shape = RoundedCornerShape(999.dp),
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = MidnightBackground,
                                            labelColor = SecondaryText,
                                            selectedContainerColor = ElectricBlue.copy(alpha = 0.18f),
                                            selectedLabelColor = ElectricBlue,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            Surface(
                color = MidnightBackground,
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AnimatedVisibility(
                        visible = emojiTrayOpen,
                        enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                        exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
                    ) {
                        ChatEmojiStickerTray(
                            onPickEmoji = { emoji -> composerText += emoji },
                            onPickSticker = { stickerId ->
                                onSendSticker(stickerId, replyTarget?.id, selectedTopic, false)
                                replyTarget = null
                            },
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        ChatMessageComposer(
                            text = composerText,
                            onTextChange = { composerText = it },
                            onSend = {
                                val trimmed = composerText.trim()
                                if (trimmed.isNotEmpty()) {
                                    val editing = editingTarget
                                    if (editing != null) {
                                        onEditMessage(editing.id, trimmed)
                                        editingTarget = null
                                        composerText = ""
                                    } else {
                                        onSendMessage(trimmed, replyTarget?.id, selectedTopic, false, null, false)
                                        replyTarget = null
                                        composerText = ""
                                        onSaveDraft("")
                                        onTypingChanged(false)
                                    }
                                }
                            },
                            onOpenAttachments = {
                                keyboardController?.hide()
                                emojiTrayOpen = false
                                showAttachPickerDialog = true
                            },
                            onToggleEmojiTray = {
                                if (emojiTrayOpen) {
                                    emojiTrayOpen = false
                                    composerFocusRequester.requestFocus()
                                    keyboardController?.show()
                                } else {
                                    keyboardController?.hide()
                                    emojiTrayOpen = true
                                }
                            },
                            onOpenSendOptions = { showSendOptionsDialog = true },
                            onStartVoiceRecord = { startVoiceNoteFlow() },
                            onStopAndSendVoice = {
                                isRecordingVoice = false
                                val res = voiceRecorder.stopAndReturn()
                                if (res != null) {
                                    onSendVoiceNote(res.first, res.second, replyTarget?.id, selectedTopic, false)
                                    replyTarget = null
                                } else {
                                    Toast.makeText(context, "Voice note too short", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onCancelVoiceRecord = {
                                isRecordingVoice = false
                                voiceRecorder.cancel()
                            },
                            isRecordingVoice = isRecordingVoice,
                            recordingElapsedMs = recordingElapsedMs,
                            replySenderName = replyTarget?.senderName,
                            replyPreviewText = replyTarget?.let {
                                it.body.ifBlank { it.primaryAttachment?.fileName ?: it.messageType.name }
                            },
                            editingBodyPreview = editingTarget?.body,
                            onCancelReplyOrEdit = {
                                if (editingTarget != null) composerText = ""
                                editingTarget = null
                                replyTarget = null
                            },
                            isEmojiTrayOpen = emojiTrayOpen,
                            showSendOptions = !isHotspotGuest,
                            focusRequester = composerFocusRequester,
                            onInputFocusChanged = { focused ->
                                if (focused && emojiTrayOpen) emojiTrayOpen = false
                            },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(chatWallpaperBrush(chatPreferences.wallpaper))
                .padding(innerPadding),
        ) {
            AnimatedVisibility(visible = !offlineBannerText.isNullOrBlank()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("conversation_offline_banner"),
                    color = WarningAmber.copy(alpha = 0.14f),
                    border = BorderStroke(0.5.dp, WarningAmber.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = WarningAmber,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = offlineBannerText.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = PrimaryText,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                if (visibleMessages.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            modifier = Modifier.padding(24.dp),
                            shape = RoundedCornerShape(20.dp),
                            color = MidnightSurface,
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ChatAvatar(
                                    title = conversation.effectiveTitle,
                                    colorIndex = conversation.avatarColorIndex,
                                    isOnline = conversation.isOnline,
                                    size = 56.dp,
                                    avatarEmoji = conversation.avatarEmoji,
                                    isGroup = isGroup,
                                )
                                Text(
                                    text = conversation.effectiveTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = PrimaryText,
                                )
                                Text(
                                    text = if (isGroup && !conversation.inviteCode.isNullOrBlank()) {
                                        if (isHotspotMode) {
                                            "Share invite code ${conversation.inviteCode} so Hotspot peers can join this group."
                                        } else {
                                            "Share invite code ${conversation.inviteCode} so Wi-Fi Guests can join this group."
                                        }
                                    } else if (isHotspotMode) {
                                        "Send a message, photo, video, voice note, or file directly over Hotspot."
                                    } else {
                                        "Send a message, photo, video, voice note, or file over Wi-Fi."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SecondaryText,
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (hasOlder) {
                            item(key = "load_older_header") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    OutlinedButton(
                                        onClick = { messageLimit += 50 },
                                        shape = RoundedCornerShape(999.dp),
                                        border = BorderStroke(1.dp, BorderSlate),
                                    ) {
                                        Text("Load older messages", color = ElectricBlue)
                                    }
                                }
                            }
                        }

                        itemsIndexed(visibleMessages, key = { _, msg -> msg.id }) { index, msg ->
                            val prev = visibleMessages.getOrNull(index - 1)
                            val showDateHeader = prev == null || !isSameCalendarDay(prev.createdAtMs, msg.createdAtMs)
                            val next = visibleMessages.getOrNull(index + 1)
                            val sameSenderAsNext = next != null &&
                                next.senderId == msg.senderId &&
                                next.messageType != ChatMessageType.SYSTEM &&
                                msg.messageType != ChatMessageType.SYSTEM

                            if (showDateHeader) {
                                DateSeparatorChip(timestampMs = msg.createdAtMs)
                            }

                            val transfer = msg.primaryAttachment?.id?.let { attachmentTransfers[it] }
                                ?: attachmentTransfers[msg.clientMsgId]

                            MessageBubbleRow(
                                message = msg,
                                isGroupedWithNext = sameSenderAsNext,
                                isHighlighted = highlightedMessageId == msg.id,
                                isSelected = msg.id in selectedIds,
                                selectionMode = selectionMode,
                                searchHighlight = if (searchOpen) searchQuery else "",
                                showSenderName = isGroup,
                                chatPreferences = chatPreferences,
                                viewerPeerId = viewerPeerId,
                                attachmentTransfer = transfer,
                                onCancelAttachmentTransfer = onCancelAttachmentTransfer,
                                onRetryAttachmentDownload = onRetryAttachmentDownload,
                                onRetryFailedMessage = onRetryFailedMessage,
                                onTapTopic = { topic -> if (isGroup) selectedTopic = topic },
                                onQuickReply = {
                                    editingTarget = null
                                    replyTarget = msg
                                    emojiTrayOpen = false
                                    composerFocusRequester.requestFocus()
                                    keyboardController?.show()
                                },
                                onToggleSelect = {
                                    selectedIds = if (msg.id in selectedIds) selectedIds - msg.id else selectedIds + msg.id
                                },
                                onOpenActions = { actionTargetMessage = msg },
                                onJumpToReply = { replyId -> jumpToMessage(replyId) },
                                onToggleReaction = { emoji -> onToggleReaction(msg.id, emoji) },
                                onOpenPhoto = { att ->
                                    if (att.localFilePath.isBlank()) onRetryAttachmentDownload(att)
                                    else galleryAttachment = att
                                },
                                onOpenVideo = { att ->
                                    if (att.localFilePath.isBlank()) onRetryAttachmentDownload(att)
                                    else videoAttachment = att
                                },
                                onOpenViewOnce = { att ->
                                    if (att.localFilePath.isBlank()) onRetryAttachmentDownload(att)
                                    else viewOnceAttachment = att
                                },
                                onOpenDocument = { att ->
                                    if (att.localFilePath.isBlank()) onRetryAttachmentDownload(att)
                                    else onOpenOwnedMedia(att.localFilePath, att.mimeType, att.fileName)
                                },
                                onSaveAttachment = { att ->
                                    if (att.localFilePath.isBlank()) {
                                        onRetryAttachmentDownload(att)
                                    } else {
                                        pendingSaveAttachment = att
                                        saveFileLauncher.launch(att.fileName)
                                    }
                                },
                            )
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = showScrollToBottom,
                    enter = scaleIn(spring(stiffness = Spring.StiffnessMedium)) + fadeIn(),
                    exit = scaleOut(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 12.dp),
                ) {
                    Surface(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape),
                        shape = CircleShape,
                        color = MidnightElevatedSurface,
                        border = BorderStroke(1.dp, BorderSlate),
                        shadowElevation = 4.dp,
                        onClick = {
                            coroutineScope.launch {
                                if (visibleMessages.isNotEmpty()) {
                                    listState.animateScrollToItem(visibleMessages.size - 1)
                                }
                            }
                        },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Scroll to latest", tint = ElectricBlue)
                        }
                    }
                }
            }
        }
    }

    actionTargetMessage?.let { target ->
        MessageActionSheetDialog(
            message = target,
            viewerPeerId = viewerPeerId,
            onDismiss = { actionTargetMessage = null },
            onReact = { emoji -> onToggleReaction(target.id, emoji) },
            onReply = {
                editingTarget = null
                replyTarget = target
                emojiTrayOpen = false
                composerFocusRequester.requestFocus()
                keyboardController?.show()
            },
            onEdit = {
                replyTarget = null
                editingTarget = target
                composerText = target.body
                emojiTrayOpen = false
                composerFocusRequester.requestFocus()
                keyboardController?.show()
            },
            onCopy = {
                clipboardManager.setText(AnnotatedString(target.body))
                onMessageCopied()
            },
            onTogglePin = { onTogglePinMessage(target.id, !target.isPinned) },
            onForward = { forwardIds = listOf(target.id) },
            onEnterSelectMode = { selectedIds = selectedIds + target.id },
            onSaveAttachment = { att ->
                pendingSaveAttachment = att
                saveFileLauncher.launch(att.fileName)
            },
            onDeleteForSelf = { onDeleteMessage(target.id, false) },
            onDeleteForEveryone = { onDeleteMessage(target.id, true) },
        )
    }

    if (showAttachPickerDialog) {
        TelegramAttachBottomSheet(
            hasDraftText = composerText.isNotBlank(),
            autoDeleteSeconds = conversation.autoDeleteSeconds,
            isHotspotMode = isHotspotMode,
            isHotspotGuest = isHotspotGuest,
            onDismiss = { showAttachPickerDialog = false },
            onPickMedia = {
                mediaPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                )
            },
            onPickFiles = {
                documentPickerLauncher.launch(arrayOf("*/*"))
            },
            onStartVoiceNote = { startVoiceNoteFlow() },
            onOpenStickers = {
                keyboardController?.hide()
                emojiTrayOpen = true
            },
            onOpenScheduleOptions = { showSendOptionsDialog = true },
            onOpenAutoDelete = { showAutoDeleteDialog = true },
        )
    }

    if (pendingUploadUris.isNotEmpty()) {
        ChatMediaPreSendDialog(
            uris = pendingUploadUris,
            isGroup = isGroup,
            initialTopic = selectedTopic,
            onDismiss = { pendingUploadUris = emptyList() },
            onConfirmSend = { caption, topicName, isViewOnce, isSilent, sendWhenOnline ->
                val uris = pendingUploadUris
                pendingUploadUris = emptyList()
                onSendMediaUris(uris, caption, topicName, isViewOnce, replyTarget?.id, isSilent, sendWhenOnline)
                replyTarget = null
            },
        )
    }

    if (showSendOptionsDialog) {
        ChatSendOptionsDialog(
            hasDraftText = composerText.isNotBlank(),
            isGroup = isGroup,
            initialTopic = selectedTopic,
            onDismiss = { showSendOptionsDialog = false },
            onSendWithTopic = { topicName ->
                showSendOptionsDialog = false
                val trimmed = composerText.trim()
                if (trimmed.isNotEmpty()) {
                    onSendMessage(trimmed, replyTarget?.id, topicName, false, null, false)
                    replyTarget = null
                    composerText = ""
                    onSaveDraft("")
                }
            },
            onSendSilent = { topicName ->
                showSendOptionsDialog = false
                val trimmed = composerText.trim()
                if (trimmed.isNotEmpty()) {
                    onSendMessage(trimmed, replyTarget?.id, topicName, true, null, false)
                    replyTarget = null
                    composerText = ""
                    onSaveDraft("")
                }
            },
            onSendWhenOnline = { topicName ->
                showSendOptionsDialog = false
                val trimmed = composerText.trim()
                if (trimmed.isNotEmpty()) {
                    onSendMessage(trimmed, replyTarget?.id, topicName, false, null, true)
                    replyTarget = null
                    composerText = ""
                    onSaveDraft("")
                }
            },
            onScheduleAt = { targetMs, topicName ->
                showSendOptionsDialog = false
                val trimmed = composerText.trim()
                if (trimmed.isNotEmpty()) {
                    onSendMessage(trimmed, replyTarget?.id, topicName, false, targetMs, false)
                    replyTarget = null
                    composerText = ""
                    onSaveDraft("")
                }
            },
        )
    }

    if (forwardIds.isNotEmpty()) {
        ChatForwardDialog(
            conversations = allConversations,
            onDismiss = { forwardIds = emptyList() },
            onSelectConversation = { targetConvId ->
                val ids = forwardIds
                forwardIds = emptyList()
                onForwardMessages(ids, targetConvId)
            },
        )
    }

    if (showAutoDeleteDialog) {
        ChatAutoDeleteDialog(
            currentSeconds = conversation.autoDeleteSeconds,
            onDismiss = { showAutoDeleteDialog = false },
            onSelectSeconds = { seconds ->
                showAutoDeleteDialog = false
                onSetAutoDelete(seconds)
            },
        )
    }

    galleryAttachment?.let { current ->
        val allPhotos = remember(messages) {
            messages.filter { !it.isDeleted && (it.messageType == ChatMessageType.IMAGE || it.messageType == ChatMessageType.GIF) }
                .mapNotNull { it.primaryAttachment }
                .filter { !it.isViewOnce }
        }
        val list = if (allPhotos.any { it.id == current.id }) allPhotos else listOf(current)
        val idx = list.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
        ChatPhotoGalleryDialog(
            attachments = list,
            initialIndex = idx,
            onDismiss = { galleryAttachment = null },
            onSaveAttachment = { att ->
                pendingSaveAttachment = att
                saveFileLauncher.launch(att.fileName)
            },
        )
    }

    videoAttachment?.let { att ->
        ChatVideoPlayerDialog(
            attachment = att,
            onDismiss = { videoAttachment = null },
            onOpenExternal = { onOpenOwnedMedia(att.localFilePath, att.mimeType, att.fileName) },
            onSave = {
                pendingSaveAttachment = att
                saveFileLauncher.launch(att.fileName)
            },
        )
    }

    viewOnceAttachment?.let { att ->
        ChatViewOnceDialog(
            attachment = att,
            onCloseAndExpire = {
                viewOnceAttachment = null
                onMarkViewOnceViewed(att.id)
            },
        )
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = MidnightSurface,
            titleContentColor = PrimaryText,
            textContentColor = SecondaryText,
            title = { Text("Rename contact") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { if (it.length <= 36) renameInput = it },
                    singleLine = true,
                    label = { Text("Nickname") },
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
                        onRenamePeer(renameInput)
                        showRenameDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = MidnightBackground),
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel", color = SecondaryText) }
            },
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = MidnightSurface,
            titleContentColor = PrimaryText,
            textContentColor = SecondaryText,
            title = { Text(if (isGroup) "Delete group?" else "Delete chat?") },
            text = { Text("Permanently remove all messages in this chat from this device?") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        onDeleteConversation()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = MidnightBackground),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel", color = SecondaryText) }
            },
        )
    }

    if (showProfileSheet) {
        TelegramConversationProfileSheet(
            conversation = conversation,
            messages = messages,
            participants = activeParticipants,
            knownGuests = knownGuestPeers,
            availableTopics = availableTopics,
            viewerPeerId = viewerPeerId,
            isHotspotMode = isHotspotMode,
            isHotspotGuest = isHotspotGuest,
            onDismiss = { showProfileSheet = false },
            onOpenSearch = { searchOpen = true },
            onToggleMute = onToggleMute,
            onTogglePin = onTogglePin,
            onToggleArchive = onToggleArchive,
            onOpenAutoDelete = { showAutoDeleteDialog = true },
            onRenamePeer = onRenamePeer,
            onCopyInviteCode = onInviteCodeCopied,
            onRegenerateInviteCode = onRegenerateInviteCode,
            onUpdateGroupInfo = onUpdateGroupInfo,
            onAddMembers = onAddGroupMembers,
            onSetMemberRole = onSetMemberRole,
            onSetMemberMuted = onSetMemberMuted,
            onRemoveMember = onRemoveMember,
            onFilterTopic = { topic -> selectedTopic = topic },
            onOpenPhoto = { att ->
                if (att.localFilePath.isBlank()) onRetryAttachmentDownload(att)
                else galleryAttachment = att
            },
            onOpenVideo = { att ->
                if (att.localFilePath.isBlank()) onRetryAttachmentDownload(att)
                else videoAttachment = att
            },
            onOpenDocument = { att ->
                if (att.localFilePath.isBlank()) onRetryAttachmentDownload(att)
                else onOpenOwnedMedia(att.localFilePath, att.mimeType, att.fileName)
            },
            onSaveAttachment = { att ->
                if (att.localFilePath.isBlank()) {
                    onRetryAttachmentDownload(att)
                } else {
                    pendingSaveAttachment = att
                    saveFileLauncher.launch(att.fileName)
                }
            },
            onJumpToMessage = { msgId -> jumpToMessage(msgId) },
            onDeleteConversation = onDeleteConversation,
            onInfoCopied = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() },
        )
    }
}

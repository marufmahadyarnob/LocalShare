package com.example.ui.chat

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import com.example.chat.model.ChatAttachment
import com.example.chat.model.ChatConversation
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatParticipant
import com.example.chat.model.ChatPreferences
import com.example.chat.model.ParticipantRole
import com.example.domain.model.ClientSessionInfo
import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.ServerState
import com.example.hotspot.HotspotGuestState
import com.example.hotspot.HotspotHostState
import com.example.p2p.P2pGuestConnectionStatus
import com.example.p2p.P2pTransferItem
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.io.File

@Composable
fun ChatDashboardScreen(
    conversations: List<ChatConversation>,
    activeConversationId: String?,
    typingPeers: Map<String, String>,
    chatPreferences: ChatPreferences = ChatPreferences(),
    serverState: ServerState,
    networkSnapshot: NetworkSnapshot,
    qrBitmap: ImageBitmap?,
    sessions: List<ClientSessionInfo>,
    viewerPeerId: String = ChatIds.HOST_PEER_ID,
    isHotspotMode: Boolean = false,
    isHotspotGuest: Boolean = false,
    hotspotHostState: HotspotHostState? = null,
    hotspotGuestState: HotspotGuestState? = null,
    attachmentTransfers: Map<String, P2pTransferItem> = emptyMap(),
    onSwitchToHotspotFiles: () -> Unit = {},
    onStartHotspotSharing: () -> Unit = {},
    onStopHotspotSharing: () -> Unit = {},
    onJoinGroupByCode: (String) -> Unit = {},
    onCancelAttachmentTransfer: (String) -> Unit = {},
    onRetryAttachmentDownload: (String, ChatAttachment) -> Unit = { _, _ -> },
    onRetryFailedMessage: (ChatMessage) -> Unit = {},
    observeMessages: (String, Int) -> Flow<List<ChatMessage>>,
    observeParticipants: (String) -> Flow<List<ChatParticipant>> = { flowOf(emptyList()) },
    loadKnownGuestPeers: suspend () -> List<ChatParticipant> = { emptyList() },
    hasOlderMessages: suspend (String, Long) -> Boolean,
    searchMessages: suspend (String, String) -> List<ChatMessage>,
    onSelectConversation: (String?) -> Unit,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onRestartServer: () -> Unit,
    onOpenQrFullscreen: () -> Unit,
    onUrlCopied: () -> Unit,
    onMessageCopied: () -> Unit,
    onInviteCodeCopied: () -> Unit = {},
    onOpenDevices: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCreateGroup: () -> Unit = {},
    onOpenChatControls: () -> Unit = {},
    onSendMessage: (
        conversationId: String,
        body: String,
        replyToId: String?,
        topicName: String?,
        isSilent: Boolean,
        scheduledForMs: Long?,
        sendWhenOnline: Boolean,
    ) -> Unit,
    onSendSticker: (conversationId: String, stickerId: String, replyToId: String?, topicName: String?, isSilent: Boolean) -> Unit,
    onSendMediaUris: (
        conversationId: String,
        uris: List<Uri>,
        caption: String,
        topicName: String?,
        isViewOnce: Boolean,
        replyToId: String?,
        isSilent: Boolean,
        sendWhenOnline: Boolean,
    ) -> Unit,
    onSendVoiceNote: (conversationId: String, audioFile: File, durationMs: Long, replyToId: String?, topicName: String?, isSilent: Boolean) -> Unit,
    onEditMessage: (messageId: String, newBody: String) -> Unit,
    onDeleteMessage: (messageId: String, forEveryone: Boolean) -> Unit,
    onTogglePinMessage: (messageId: String, desiredPinned: Boolean?) -> Unit,
    onToggleReaction: (messageId: String, emoji: String) -> Unit,
    onForwardMessages: (messageIds: List<String>, targetConversationId: String) -> Unit,
    onSetAutoDelete: (conversationId: String, seconds: Int) -> Unit,
    onMarkViewOnceViewed: (attachmentId: String) -> Unit,
    onOpenOwnedMedia: (localPath: String, mimeType: String, displayName: String) -> Unit,
    onExportOwnedMedia: (localPath: String, destUri: Uri, displayName: String) -> Unit,
    onTypingChanged: (String, Boolean) -> Unit,
    onMarkRead: (String) -> Unit,
    onSaveDraft: (String, String) -> Unit,
    onTogglePin: (String) -> Unit,
    onToggleMute: (String) -> Unit,
    onToggleArchive: (String) -> Unit,
    onToggleMarkUnread: (String) -> Unit,
    onRenamePeer: (String, String?) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onUpdateGroupInfo: (conversationId: String, title: String, description: String, avatarEmoji: String?) -> Unit = { _, _, _, _ -> },
    onRegenerateInviteCode: (conversationId: String) -> Unit = {},
    onAddGroupMembers: (conversationId: String, peerIds: List<String>) -> Unit = { _, _ -> },
    onSetMemberRole: (conversationId: String, targetPeerId: String, role: ParticipantRole) -> Unit = { _, _, _ -> },
    onSetMemberMuted: (conversationId: String, targetPeerId: String, muted: Boolean) -> Unit = { _, _, _ -> },
    onRemoveMember: (conversationId: String, targetPeerId: String, blockRejoin: Boolean) -> Unit = { _, _, _ -> },
) {
    val activeConversation = remember(conversations, activeConversationId) {
        conversations.firstOrNull { it.id == activeConversationId }
    }
    val hasActiveQr = if (isHotspotMode) {
        !hotspotHostState?.qrPayloadUri.isNullOrBlank() && qrBitmap != null
    } else {
        !serverState.qrPayload.isNullOrBlank() && qrBitmap != null
    }
    val offlineBannerText = when {
        isHotspotMode && isHotspotGuest &&
            hotspotGuestState?.connectionInfo?.status != P2pGuestConnectionStatus.CONNECTED ->
            "Host is offline — messages queued here will send automatically once reconnected."
        isHotspotMode && !isHotspotGuest && hotspotHostState?.isSharingActive != true ->
            "Hotspot sharing is stopped — start sharing to deliver new messages."
        else -> null
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightBackground),
    ) {
        val isTwoColumn = maxWidth >= 840.dp

        if (isTwoColumn) {
            Row(modifier = Modifier.fillMaxSize()) {
                ChatListScreen(
                    conversations = conversations,
                    activeConversationId = activeConversation?.id,
                    typingPeers = typingPeers,
                    serverState = serverState,
                    networkSnapshot = networkSnapshot,
                    sessions = sessions,
                    hasActiveQr = hasActiveQr,
                    isHotspotMode = isHotspotMode,
                    isHotspotGuest = isHotspotGuest,
                    hotspotHostState = hotspotHostState,
                    hotspotGuestState = hotspotGuestState,
                    onSwitchToHotspotFiles = onSwitchToHotspotFiles,
                    onStartHotspotSharing = onStartHotspotSharing,
                    onStopHotspotSharing = onStopHotspotSharing,
                    onJoinGroupByCode = onJoinGroupByCode,
                    onSelectConversation = { onSelectConversation(it) },
                    onStartServer = onStartServer,
                    onStopServer = onStopServer,
                    onRestartServer = onRestartServer,
                    onOpenQr = onOpenQrFullscreen,
                    onUrlCopied = onUrlCopied,
                    onOpenDevices = onOpenDevices,
                    onOpenSettings = onOpenSettings,
                    onOpenCreateGroup = onOpenCreateGroup,
                    onOpenChatControls = onOpenChatControls,
                    onTogglePin = onTogglePin,
                    onToggleMute = onToggleMute,
                    onToggleArchive = onToggleArchive,
                    onToggleMarkUnread = onToggleMarkUnread,
                    onRenamePeer = onRenamePeer,
                    onDeleteConversation = onDeleteConversation,
                    modifier = Modifier
                        .width(370.dp)
                        .fillMaxHeight(),
                )

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(BorderSlate),
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    if (activeConversation != null) {
                        ConversationScreen(
                            conversation = activeConversation,
                            allConversations = conversations,
                            typingPeerName = typingPeers[activeConversation.id],
                            showBackButton = false,
                            chatPreferences = chatPreferences,
                            viewerPeerId = viewerPeerId,
                            isHotspotMode = isHotspotMode,
                            isHotspotGuest = isHotspotGuest,
                            offlineBannerText = offlineBannerText,
                            attachmentTransfers = attachmentTransfers,
                            onCancelAttachmentTransfer = onCancelAttachmentTransfer,
                            onRetryAttachmentDownload = { att ->
                                onRetryAttachmentDownload(activeConversation.id, att)
                            },
                            onRetryFailedMessage = onRetryFailedMessage,
                            observeMessages = observeMessages,
                            observeParticipants = observeParticipants,
                            loadKnownGuestPeers = loadKnownGuestPeers,
                            hasOlderMessages = hasOlderMessages,
                            searchMessages = searchMessages,
                            onBack = { onSelectConversation(null) },
                            onSendMessage = { body, replyId, topic, silent, sched, online ->
                                onSendMessage(activeConversation.id, body, replyId, topic, silent, sched, online)
                            },
                            onSendSticker = { stickerId, replyId, topic, silent ->
                                onSendSticker(activeConversation.id, stickerId, replyId, topic, silent)
                            },
                            onSendMediaUris = { uris, caption, topic, viewOnce, replyId, silent, online ->
                                onSendMediaUris(activeConversation.id, uris, caption, topic, viewOnce, replyId, silent, online)
                            },
                            onSendVoiceNote = { file, dur, replyId, topic, silent ->
                                onSendVoiceNote(activeConversation.id, file, dur, replyId, topic, silent)
                            },
                            onEditMessage = onEditMessage,
                            onDeleteMessage = onDeleteMessage,
                            onTogglePinMessage = onTogglePinMessage,
                            onToggleReaction = onToggleReaction,
                            onForwardMessages = onForwardMessages,
                            onSetAutoDelete = { sec -> onSetAutoDelete(activeConversation.id, sec) },
                            onMarkViewOnceViewed = onMarkViewOnceViewed,
                            onOpenOwnedMedia = onOpenOwnedMedia,
                            onExportOwnedMedia = onExportOwnedMedia,
                            onTypingChanged = { typing -> onTypingChanged(activeConversation.id, typing) },
                            onMarkRead = { onMarkRead(activeConversation.id) },
                            onSaveDraft = { draft -> onSaveDraft(activeConversation.id, draft) },
                            onTogglePin = { onTogglePin(activeConversation.id) },
                            onToggleMute = { onToggleMute(activeConversation.id) },
                            onToggleArchive = { onToggleArchive(activeConversation.id) },
                            onRenamePeer = { nick -> onRenamePeer(activeConversation.id, nick) },
                            onDeleteConversation = { onDeleteConversation(activeConversation.id) },
                            onUpdateGroupInfo = { title, desc, emoji ->
                                onUpdateGroupInfo(activeConversation.id, title, desc, emoji)
                            },
                            onRegenerateInviteCode = { onRegenerateInviteCode(activeConversation.id) },
                            onAddGroupMembers = { peers -> onAddGroupMembers(activeConversation.id, peers) },
                            onSetMemberRole = { target, role -> onSetMemberRole(activeConversation.id, target, role) },
                            onSetMemberMuted = { target, muted -> onSetMemberMuted(activeConversation.id, target, muted) },
                            onRemoveMember = { target, block -> onRemoveMember(activeConversation.id, target, block) },
                            onInviteCodeCopied = onInviteCodeCopied,
                            onMessageCopied = onMessageCopied,
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MidnightSurface,
                                border = BorderStroke(1.dp, BorderSlate),
                            ) {
                                Column(
                                    modifier = Modifier.padding(28.dp),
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
                                        text = "Select a conversation",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = PrimaryText,
                                    )
                                    Text(
                                        text = if (isHotspotMode) {
                                            "Pick a Hotspot peer chat or Group on the left to message directly."
                                        } else {
                                            "Pick a Guest chat or Group on the left to message in real time over Wi-Fi."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SecondaryText,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            AnimatedContent(
                targetState = activeConversation,
                transitionSpec = {
                    if (targetState != null) {
                        (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 3 } + fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { -it / 6 } + fadeOut(tween(160)))
                    } else {
                        (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 4 } + fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 3 } + fadeOut(tween(160)))
                    }
                },
                label = "chat_mobile_nav",
            ) { conv ->
                if (conv == null) {
                    ChatListScreen(
                        conversations = conversations,
                        activeConversationId = null,
                        typingPeers = typingPeers,
                        serverState = serverState,
                        networkSnapshot = networkSnapshot,
                        sessions = sessions,
                        hasActiveQr = hasActiveQr,
                        isHotspotMode = isHotspotMode,
                        isHotspotGuest = isHotspotGuest,
                        hotspotHostState = hotspotHostState,
                        hotspotGuestState = hotspotGuestState,
                        onSwitchToHotspotFiles = onSwitchToHotspotFiles,
                        onStartHotspotSharing = onStartHotspotSharing,
                        onStopHotspotSharing = onStopHotspotSharing,
                        onJoinGroupByCode = onJoinGroupByCode,
                        onSelectConversation = { onSelectConversation(it) },
                        onStartServer = onStartServer,
                        onStopServer = onStopServer,
                        onRestartServer = onRestartServer,
                        onOpenQr = onOpenQrFullscreen,
                        onUrlCopied = onUrlCopied,
                        onOpenDevices = onOpenDevices,
                        onOpenSettings = onOpenSettings,
                        onOpenCreateGroup = onOpenCreateGroup,
                        onOpenChatControls = onOpenChatControls,
                        onTogglePin = onTogglePin,
                        onToggleMute = onToggleMute,
                        onToggleArchive = onToggleArchive,
                        onToggleMarkUnread = onToggleMarkUnread,
                        onRenamePeer = onRenamePeer,
                        onDeleteConversation = onDeleteConversation,
                    )
                } else {
                    ConversationScreen(
                        conversation = conv,
                        allConversations = conversations,
                        typingPeerName = typingPeers[conv.id],
                        showBackButton = true,
                        chatPreferences = chatPreferences,
                        viewerPeerId = viewerPeerId,
                        isHotspotMode = isHotspotMode,
                        isHotspotGuest = isHotspotGuest,
                        offlineBannerText = offlineBannerText,
                        attachmentTransfers = attachmentTransfers,
                        onCancelAttachmentTransfer = onCancelAttachmentTransfer,
                        onRetryAttachmentDownload = { att ->
                            onRetryAttachmentDownload(conv.id, att)
                        },
                        onRetryFailedMessage = onRetryFailedMessage,
                        observeMessages = observeMessages,
                        observeParticipants = observeParticipants,
                        loadKnownGuestPeers = loadKnownGuestPeers,
                        hasOlderMessages = hasOlderMessages,
                        searchMessages = searchMessages,
                        onBack = { onSelectConversation(null) },
                        onSendMessage = { body, replyId, topic, silent, sched, online ->
                            onSendMessage(conv.id, body, replyId, topic, silent, sched, online)
                        },
                        onSendSticker = { stickerId, replyId, topic, silent ->
                            onSendSticker(conv.id, stickerId, replyId, topic, silent)
                        },
                        onSendMediaUris = { uris, caption, topic, viewOnce, replyId, silent, online ->
                            onSendMediaUris(conv.id, uris, caption, topic, viewOnce, replyId, silent, online)
                        },
                        onSendVoiceNote = { file, dur, replyId, topic, silent ->
                            onSendVoiceNote(conv.id, file, dur, replyId, topic, silent)
                        },
                        onEditMessage = onEditMessage,
                        onDeleteMessage = onDeleteMessage,
                        onTogglePinMessage = onTogglePinMessage,
                        onToggleReaction = onToggleReaction,
                        onForwardMessages = onForwardMessages,
                        onSetAutoDelete = { sec -> onSetAutoDelete(conv.id, sec) },
                        onMarkViewOnceViewed = onMarkViewOnceViewed,
                        onOpenOwnedMedia = onOpenOwnedMedia,
                        onExportOwnedMedia = onExportOwnedMedia,
                        onTypingChanged = { typing -> onTypingChanged(conv.id, typing) },
                        onMarkRead = { onMarkRead(conv.id) },
                        onSaveDraft = { draft -> onSaveDraft(conv.id, draft) },
                        onTogglePin = { onTogglePin(conv.id) },
                        onToggleMute = { onToggleMute(conv.id) },
                        onToggleArchive = { onToggleArchive(conv.id) },
                        onRenamePeer = { nick -> onRenamePeer(conv.id, nick) },
                        onDeleteConversation = { onDeleteConversation(conv.id) },
                        onUpdateGroupInfo = { title, desc, emoji ->
                            onUpdateGroupInfo(conv.id, title, desc, emoji)
                        },
                        onRegenerateInviteCode = { onRegenerateInviteCode(conv.id) },
                        onAddGroupMembers = { peers -> onAddGroupMembers(conv.id, peers) },
                        onSetMemberRole = { target, role -> onSetMemberRole(conv.id, target, role) },
                        onSetMemberMuted = { target, muted -> onSetMemberMuted(conv.id, target, muted) },
                        onRemoveMember = { target, block -> onRemoveMember(conv.id, target, block) },
                        onInviteCodeCopied = onInviteCodeCopied,
                        onMessageCopied = onMessageCopied,
                    )
                }
            }
        }
    }
}


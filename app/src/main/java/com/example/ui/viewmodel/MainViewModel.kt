package com.example.ui.viewmodel

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.LocalShareApplication
import com.example.chat.model.ChatAttachment
import com.example.chat.model.ChatConversation
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatMessageType
import com.example.chat.model.ChatParticipant
import com.example.chat.model.ChatPreferences
import com.example.chat.model.ChatStickers
import com.example.chat.model.ParticipantRole
import com.example.chat.model.SenderRole
import com.example.chat.storage.ChatMediaStorage
import com.example.domain.model.AppSettings
import com.example.domain.model.ClientSessionInfo
import com.example.domain.model.ConnectionMode
import com.example.domain.model.FileOrigin
import com.example.domain.model.HotspotRole
import com.example.domain.model.InterfaceMode
import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.PendingUploadItem
import com.example.domain.model.ServerState
import com.example.domain.model.SharedFileItem
import com.example.domain.model.SharedTextItem
import com.example.domain.model.TextSender
import com.example.domain.model.TransferRecord
import com.example.hotspot.HotspotDiagnosticsSnapshot
import com.example.hotspot.HotspotGuestState
import com.example.hotspot.HotspotHostState
import com.example.p2p.P2pGuestConnectionStatus
import com.example.p2p.P2pRemoteFileItem
import com.example.p2p.P2pTransferItem
import com.example.qr.QrManager
import com.example.security.SecurityValidator
import kotlinx.coroutines.Dispatchers
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LocalShareApplication
    private val serverManager = app.serverManager
    private val networkManager = app.networkManager
    private val sessionManager = app.sessionManager
    private val fileManager = app.fileManager
    private val textShareRepository = app.textShareRepository
    private val transferManager = app.transferManager
    private val settingsRepository = app.settingsRepository
    private val chatManager = app.chatManager
    private val hotspotSessionManager = app.hotspotSessionManager

    val serverState: StateFlow<ServerState> = serverManager.serverState
    val networkState: StateFlow<NetworkSnapshot> = networkManager.networkState
    val hotspotHostState: StateFlow<HotspotHostState> = hotspotSessionManager.hostState
    val hotspotGuestState: StateFlow<HotspotGuestState> = hotspotSessionManager.guestState
    val hotspotDiagnostics: StateFlow<HotspotDiagnosticsSnapshot> = hotspotSessionManager.diagnostics
    val hotspotTransfers: StateFlow<List<P2pTransferItem>> = hotspotSessionManager.p2pTransfers
    val hotspotRemoteFiles: StateFlow<List<P2pRemoteFileItem>> = hotspotSessionManager.remoteHostFiles
    val files: StateFlow<List<SharedFileItem>> = fileManager.files
    val pendingUploads: StateFlow<List<PendingUploadItem>> = fileManager.pendingUploads
    val texts: StateFlow<List<SharedTextItem>> = textShareRepository.texts
    val transfers: StateFlow<List<TransferRecord>> = transferManager.transfers
    val sessions: StateFlow<List<ClientSessionInfo>> = sessionManager.activeSessions
    val blockedIps: StateFlow<List<String>> = sessionManager.blockedIpsFlow
    val deviceNames: StateFlow<Map<String, String>> = sessionManager.deviceNamesFlow

    val chatConversations: StateFlow<List<ChatConversation>> = chatManager.conversations
    val activeChatConversationId: StateFlow<String?> = chatManager.activeHostConversationId
    val chatTypingPeers: StateFlow<Map<String, String>> = chatManager.typingPeers
    val chatPreferences: StateFlow<ChatPreferences> = chatManager.preferences
    val wsConnectedCount: StateFlow<Int> = chatManager.wsConnectedCount

    private val guestChatManager = hotspotSessionManager.guestChatManager
    val hotspotGuestPeerId: String = hotspotSessionManager.localGuestPeerId
    val hotspotGuestConversations: StateFlow<List<ChatConversation>> =
        guestChatManager?.conversations ?: MutableStateFlow<List<ChatConversation>>(emptyList()).asStateFlow()
    val hotspotGuestActiveConversationId: StateFlow<String?> =
        guestChatManager?.activeConversationId ?: MutableStateFlow<String?>(null).asStateFlow()
    val hotspotGuestTypingPeers: StateFlow<Map<String, String>> =
        guestChatManager?.typingPeers ?: MutableStateFlow<Map<String, String>>(emptyMap()).asStateFlow()

    val hotspotChatAttachmentTransfers: StateFlow<Map<String, P2pTransferItem>> =
        hotspotSessionManager.p2pTransfers
            .map { list ->
                val ordered = list.sortedByDescending { it.startedAtMs }
                val map = LinkedHashMap<String, P2pTransferItem>()
                for (item in ordered) {
                    item.chatAttachmentId?.takeIf { it.isNotBlank() }?.let { attId ->
                        map.putIfAbsent(attId, item)
                    }
                    item.chatClientMsgId?.takeIf { it.isNotBlank() }?.let { clientId ->
                        map.putIfAbsent(clientId, item)
                    }
                }
                map
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyMap(),
            )

    val settings: StateFlow<AppSettings> = settingsRepository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings(),
    )

    private val _qrBitmap = MutableStateFlow<ImageBitmap?>(null)
    val qrBitmap: StateFlow<ImageBitmap?> = _qrBitmap.asStateFlow()

    private val _hotspotQrBitmap = MutableStateFlow<ImageBitmap?>(null)
    val hotspotQrBitmap: StateFlow<ImageBitmap?> = _hotspotQrBitmap.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    init {
        serverManager.initialize()
        viewModelScope.launch {
            serverState.collectLatest { state ->
                val payload = state.qrPayload
                _qrBitmap.value = if (!payload.isNullOrBlank()) {
                    QrManager.generateQrBitmap(payload, sizePx = 640)
                } else {
                    null
                }
            }
        }
        viewModelScope.launch {
            hotspotHostState.collectLatest { state ->
                val payload = state.qrPayloadUri
                _hotspotQrBitmap.value = if (!payload.isNullOrBlank()) {
                    QrManager.generateQrBitmap(payload, sizePx = 640)
                } else {
                    null
                }
            }
        }
    }

    fun startServer() = serverManager.startServer()

    fun stopServer() = serverManager.stopServer()

    fun restartServer() = serverManager.restartServer()

    fun clearServerError() = serverManager.clearError()

    fun refreshNetwork() {
        networkManager.updateSnapshot()
    }

    // ---- Chat actions ----

    fun observeMessages(conversationId: String, limit: Int): Flow<List<ChatMessage>> {
        return chatManager.observeMessages(conversationId, limit)
    }

    suspend fun hasOlderMessages(conversationId: String, oldestCreatedAtMs: Long): Boolean {
        return chatManager.getMessagesPage(conversationId, oldestCreatedAtMs, 1).isNotEmpty()
    }

    fun setActiveChatConversation(conversationId: String?) {
        chatManager.setHostActiveConversation(conversationId)
    }

    fun setHostAppForeground(isForeground: Boolean) {
        chatManager.setHostAppForeground(isForeground)
        guestChatManager?.setAppForeground(isForeground)
    }

    fun observeParticipants(conversationId: String): Flow<List<ChatParticipant>> {
        return chatManager.observeParticipants(conversationId)
    }

    suspend fun loadKnownGuestPeers(): List<ChatParticipant> {
        return chatManager.getKnownGuestPeers()
    }

    fun sendHostChatMessage(
        conversationId: String,
        body: String,
        messageType: ChatMessageType = ChatMessageType.TEXT,
        replyToMessageId: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
        scheduledForMs: Long? = null,
        sendWhenOnline: Boolean = false,
    ) {
        if (body.isBlank()) return
        viewModelScope.launch {
            val saved = chatManager.sendHostTextMessage(
                conversationId = conversationId,
                rawBody = body,
                messageType = messageType,
                replyToMessageId = replyToMessageId,
                topicName = topicName,
                isSilent = isSilent,
                scheduledForMs = scheduledForMs,
                sendWhenOnline = sendWhenOnline,
            )
            if (saved == null) {
                _toastEvents.tryEmit("Unable to send message")
            } else if (scheduledForMs != null && scheduledForMs > System.currentTimeMillis()) {
                _toastEvents.tryEmit("Message scheduled")
            } else if (saved.sendWhenOnline) {
                _toastEvents.tryEmit("Queued to send when online")
            }
        }
    }

    fun sendHostSticker(
        conversationId: String,
        stickerId: String,
        replyToMessageId: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
    ) {
        val sticker = ChatStickers.findById(stickerId) ?: return
        sendHostChatMessage(
            conversationId = conversationId,
            body = sticker.id,
            messageType = ChatMessageType.STICKER,
            replyToMessageId = replyToMessageId,
            topicName = topicName,
            isSilent = isSilent,
        )
    }

    fun sendHostChatMediaUris(
        conversationId: String,
        uris: List<Uri>,
        caption: String = "",
        isViewOnce: Boolean = false,
        replyToMessageId: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
        sendWhenOnline: Boolean = false,
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val maxBytes = settings.value.maxUploadBytes
            var sentCount = 0
            for ((index, uri) in uris.withIndex()) {
                val imported = withContext(Dispatchers.IO) {
                    app.chatMediaStorage.importFromUri(
                        contentResolver = app.contentResolver,
                        uri = uri,
                        maxBytes = maxBytes,
                        fallbackName = "attachment_${index + 1}",
                    )
                }
                if (imported == null) {
                    _toastEvents.tryEmit("Skipped file exceeding limit or storage")
                    continue
                }
                val msgType = when {
                    imported.displayName.endsWith(".gif", ignoreCase = true) || imported.mimeType == "image/gif" -> ChatMessageType.GIF
                    imported.mimeType.startsWith("image/") -> ChatMessageType.IMAGE
                    imported.mimeType.startsWith("video/") -> ChatMessageType.VIDEO
                    imported.mimeType.startsWith("audio/") -> ChatMessageType.AUDIO
                    else -> ChatMessageType.FILE
                }
                val itemCaption = if (index == 0) caption else ""
                val allowViewOnce = isViewOnce && (msgType == ChatMessageType.IMAGE || msgType == ChatMessageType.VIDEO || msgType == ChatMessageType.GIF)
                val saved = chatManager.sendHostAttachmentMessage(
                    conversationId = conversationId,
                    importedFile = imported,
                    messageType = msgType,
                    caption = itemCaption,
                    durationMs = 0L,
                    isViewOnce = allowViewOnce,
                    replyToMessageId = if (index == 0) replyToMessageId else null,
                    topicName = topicName,
                    isSilent = isSilent,
                    sendWhenOnline = sendWhenOnline,
                )
                if (saved != null) sentCount++ else imported.file.delete()
            }
            if (sentCount > 0 && sendWhenOnline) {
                _toastEvents.tryEmit("Queued $sentCount attachment${if (sentCount == 1) "" else "s"} for when online")
            }
        }
    }

    fun sendHostVoiceNote(
        conversationId: String,
        audioFile: File,
        durationMs: Long,
        replyToMessageId: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
        sendWhenOnline: Boolean = false,
    ) {
        viewModelScope.launch {
            if (!audioFile.exists() || audioFile.length() <= 0L) {
                runCatching { audioFile.delete() }
                _toastEvents.tryEmit("Voice recording was empty")
                return@launch
            }
            val committed = withContext(Dispatchers.IO) {
                val file = app.chatMediaStorage.commitTempFile(
                    audioFile,
                    "voice_${System.currentTimeMillis()}.m4a",
                )
                ChatMediaStorage.ImportedUriFile(
                    file = file,
                    displayName = file.name,
                    mimeType = "audio/mp4",
                    sizeBytes = file.length(),
                )
            }
            val saved = chatManager.sendHostAttachmentMessage(
                conversationId = conversationId,
                importedFile = committed,
                messageType = ChatMessageType.VOICE,
                caption = "",
                durationMs = durationMs.coerceAtLeast(0L),
                isViewOnce = false,
                replyToMessageId = replyToMessageId,
                topicName = topicName,
                isSilent = isSilent,
                sendWhenOnline = sendWhenOnline,
            )
            if (saved == null) {
                committed.file.delete()
                _toastEvents.tryEmit("Unable to send voice note")
            }
        }
    }

    fun editHostMessage(messageId: String, newBody: String) {
        viewModelScope.launch {
            val updated = chatManager.editMessage(messageId, ChatIds.HOST_PEER_ID, newBody)
            if (updated == null) {
                _toastEvents.tryEmit("Unable to edit message")
            }
        }
    }

    fun deleteHostMessage(messageId: String, forEveryone: Boolean) {
        viewModelScope.launch {
            val updated = if (forEveryone) {
                chatManager.deleteMessageForEveryone(messageId, ChatIds.HOST_PEER_ID)
            } else {
                chatManager.deleteMessageForSelf(messageId, ChatIds.HOST_PEER_ID)
            }
            if (updated == null) {
                _toastEvents.tryEmit("Unable to delete message")
            }
        }
    }

    fun toggleHostPinMessage(messageId: String, desiredPinned: Boolean? = null) {
        viewModelScope.launch {
            val updated = chatManager.togglePinMessage(messageId, desiredPinned)
            if (updated != null) {
                _toastEvents.tryEmit(if (updated.isPinned) "Message pinned" else "Message unpinned")
            }
        }
    }

    fun toggleHostReaction(messageId: String, emoji: String) {
        viewModelScope.launch {
            val hostName = settings.value.deviceName.ifBlank { "Host" }
            chatManager.toggleReaction(messageId, ChatIds.HOST_PEER_ID, hostName, emoji)
        }
    }

    fun forwardHostMessages(messageIds: List<String>, targetConversationId: String) {
        if (messageIds.isEmpty()) return
        viewModelScope.launch {
            val hostName = settings.value.deviceName.ifBlank { "Host" }
            val forwarded = chatManager.forwardMessages(
                sourceMessageIds = messageIds,
                targetConversationId = targetConversationId,
                senderId = ChatIds.HOST_PEER_ID,
                senderName = hostName,
                senderRole = SenderRole.HOST,
            )
            _toastEvents.tryEmit(
                if (forwarded.isNotEmpty()) "Forwarded ${forwarded.size} message${if (forwarded.size == 1) "" else "s"}"
                else "Nothing forwarded",
            )
        }
    }

    fun setChatAutoDelete(conversationId: String, seconds: Int) {
        viewModelScope.launch {
            val updated = chatManager.setConversationAutoDelete(conversationId, seconds)
            if (updated != null) {
                val label = ChatStickers.autoDeletePresets.firstOrNull { it.first == seconds }?.second ?: "${seconds}s"
                _toastEvents.tryEmit(if (seconds <= 0) "Disappearing messages off" else "Auto-delete set to $label")
            }
        }
    }

    fun markViewOnceViewedByHost(attachmentId: String) {
        viewModelScope.launch {
            chatManager.markAttachmentViewOnceViewed(attachmentId, ChatIds.HOST_PEER_ID)
        }
    }

    suspend fun searchChatMessages(conversationId: String, query: String): List<ChatMessage> {
        return chatManager.searchMessages(conversationId, query, ChatIds.HOST_PEER_ID)
    }

    suspend fun loadPinnedMessages(conversationId: String): List<ChatMessage> {
        return chatManager.getPinnedMessages(conversationId, ChatIds.HOST_PEER_ID)
    }

    fun openOwnedMediaFile(localPath: String, mimeType: String, displayName: String) {
        if (!app.chatMediaStorage.isOwnedMediaFile(localPath)) {
            _toastEvents.tryEmit("Media file unavailable")
            return
        }
        val file = File(localPath)
        val uri = runCatching {
            FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        }.getOrNull() ?: run {
            _toastEvents.tryEmit("Unable to open $displayName")
            return
        }
        val safeMime = mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: SecurityValidator.inferSafeMimeType(file.name)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, safeMime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            app.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val ok = runCatching {
                app.startActivity(Intent.createChooser(fallback, displayName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            if (!ok) _toastEvents.tryEmit("No app found to open $displayName")
        } catch (_: Exception) {
            _toastEvents.tryEmit("Unable to open $displayName")
        }
    }

    fun exportOwnedMediaToUri(localPath: String, destinationUri: Uri, displayName: String) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                if (!app.chatMediaStorage.isOwnedMediaFile(localPath)) return@withContext false
                runCatching {
                    File(localPath).inputStream().use { input ->
                        app.contentResolver.openOutputStream(destinationUri)?.use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                            true
                        } ?: false
                    }
                }.getOrDefault(false)
            }
            _toastEvents.tryEmit(if (ok) "Saved $displayName" else "Failed to save $displayName")
        }
    }

    fun setHostChatTyping(conversationId: String, isTyping: Boolean) {
        chatManager.onHostTyping(conversationId, isTyping)
    }

    fun markChatRead(conversationId: String) {
        viewModelScope.launch {
            chatManager.markConversationReadByHost(conversationId)
        }
    }

    fun togglePinChat(conversationId: String) {
        viewModelScope.launch {
            val updated = chatManager.togglePinConversation(conversationId)
            if (updated != null) {
                _toastEvents.tryEmit(if (updated.isPinned) "Chat pinned" else "Chat unpinned")
            }
        }
    }

    fun toggleArchiveChat(conversationId: String) {
        viewModelScope.launch {
            val updated = chatManager.toggleArchiveConversation(conversationId)
            if (updated != null) {
                _toastEvents.tryEmit(if (updated.isArchived) "Chat archived" else "Chat unarchived")
            }
        }
    }

    fun toggleMuteChat(conversationId: String) {
        viewModelScope.launch {
            val updated = chatManager.toggleMuteConversation(conversationId)
            if (updated != null) {
                _toastEvents.tryEmit(if (updated.isMuted) "Notifications muted" else "Notifications unmuted")
            }
        }
    }

    fun toggleMarkUnreadChat(conversationId: String) {
        viewModelScope.launch {
            chatManager.toggleMarkUnread(conversationId)
        }
    }

    fun renameChatPeer(conversationId: String, nickname: String?) {
        viewModelScope.launch {
            val updated = chatManager.renameConversationPeer(conversationId, nickname)
            if (updated != null) {
                _toastEvents.tryEmit(
                    if (nickname.isNullOrBlank()) "Nickname reset" else "Renamed to ${updated.effectiveTitle}",
                )
            }
        }
    }

    fun saveChatDraft(conversationId: String, draft: String) {
        viewModelScope.launch {
            chatManager.updateDraft(conversationId, draft)
        }
    }

    fun deleteChatConversation(conversationId: String) {
        viewModelScope.launch {
            chatManager.deleteConversation(conversationId)
            _toastEvents.tryEmit("Conversation deleted")
        }
    }

    fun createChatGroup(
        title: String,
        description: String,
        avatarEmoji: String?,
        memberPeerIds: List<String>,
        onCreated: (ChatConversation) -> Unit = {},
    ) {
        viewModelScope.launch {
            val conv = chatManager.createGroup(title, description, avatarEmoji, memberPeerIds)
            _toastEvents.tryEmit("Group \"${conv.effectiveTitle}\" created")
            onCreated(conv)
        }
    }

    fun addGroupMembers(conversationId: String, peerIds: List<String>) {
        if (peerIds.isEmpty()) return
        viewModelScope.launch {
            val updated = chatManager.addGroupMembers(conversationId, peerIds)
            if (updated != null) {
                _toastEvents.tryEmit("Members added")
            }
        }
    }

    fun updateGroupInfo(
        conversationId: String,
        title: String,
        description: String,
        avatarEmoji: String?,
    ) {
        viewModelScope.launch {
            val updated = chatManager.updateGroupInfo(
                conversationId = conversationId,
                actorId = ChatIds.HOST_PEER_ID,
                actorName = chatManager.effectiveHostName(),
                title = title,
                description = description,
                avatarEmoji = avatarEmoji,
            )
            if (updated != null) {
                _toastEvents.tryEmit("Group updated")
            }
        }
    }

    fun regenerateGroupInviteCode(conversationId: String) {
        viewModelScope.launch {
            val updated = chatManager.regenerateGroupInviteCode(conversationId, ChatIds.HOST_PEER_ID)
            if (updated != null) {
                _toastEvents.tryEmit("New invite code: ${updated.inviteCode}")
            }
        }
    }

    fun setGroupMemberRole(conversationId: String, targetPeerId: String, role: ParticipantRole) {
        viewModelScope.launch {
            val updated = chatManager.setGroupMemberRole(conversationId, targetPeerId, role)
            if (updated != null) {
                _toastEvents.tryEmit(
                    if (role == ParticipantRole.ADMIN) "Promoted to Admin" else "Changed role to Member",
                )
            }
        }
    }

    fun setGroupMemberMuted(conversationId: String, targetPeerId: String, muted: Boolean) {
        viewModelScope.launch {
            val updated = chatManager.setGroupMemberMuted(
                conversationId = conversationId,
                actorId = ChatIds.HOST_PEER_ID,
                actorName = chatManager.effectiveHostName(),
                targetPeerId = targetPeerId,
                muted = muted,
            )
            if (updated != null) {
                _toastEvents.tryEmit(if (muted) "Member muted" else "Member unmuted")
            }
        }
    }

    fun removeGroupMember(conversationId: String, targetPeerId: String, blockRejoin: Boolean) {
        viewModelScope.launch {
            val updated = chatManager.removeGroupMember(
                conversationId = conversationId,
                actorId = ChatIds.HOST_PEER_ID,
                actorName = chatManager.effectiveHostName(),
                targetPeerId = targetPeerId,
                blockRejoin = blockRejoin,
                leftVoluntarily = false,
            )
            if (updated != null) {
                _toastEvents.tryEmit(if (blockRejoin) "Member removed & blocked" else "Member removed")
            }
        }
    }

    fun updateChatPreferences(transform: (ChatPreferences) -> ChatPreferences) {
        viewModelScope.launch {
            chatManager.updatePreferences(transform)
        }
    }

    fun broadcastChatAnnouncement(body: String) {
        viewModelScope.launch {
            val count = chatManager.broadcastAnnouncement(body)
            _toastEvents.tryEmit(
                if (count > 0) "Announcement sent to $count chat${if (count == 1) "" else "s"}"
                else "No active chats to broadcast to",
            )
        }
    }

    fun clearAllChatHistory() {
        viewModelScope.launch {
            chatManager.clearAllHistory()
            _toastEvents.tryEmit("All chat history cleared")
        }
    }

    // ---- Hotspot Guest Chat actions ----

    fun observeGuestMessages(conversationId: String, limit: Int): Flow<List<ChatMessage>> {
        return guestChatManager?.observeMessages(conversationId, limit)
            ?: chatManager.observeMessages(conversationId, limit, hotspotGuestPeerId)
    }

    suspend fun hasOlderGuestMessages(conversationId: String, oldestCreatedAtMs: Long): Boolean {
        return chatManager.getMessagesPage(conversationId, oldestCreatedAtMs, 1, hotspotGuestPeerId).isNotEmpty()
    }

    suspend fun searchGuestChatMessages(conversationId: String, query: String): List<ChatMessage> {
        return guestChatManager?.searchMessages(conversationId, query)
            ?: chatManager.searchMessages(conversationId, query, hotspotGuestPeerId)
    }

    fun setActiveGuestChatConversation(conversationId: String?) {
        guestChatManager?.setActiveConversation(conversationId)
    }

    fun sendGuestChatMessage(
        conversationId: String,
        body: String,
        messageType: ChatMessageType = ChatMessageType.TEXT,
        replyToMessageId: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
    ) {
        val mgr = guestChatManager ?: return
        if (body.isBlank()) return
        viewModelScope.launch {
            val saved = mgr.sendTextMessage(
                conversationId = conversationId,
                rawBody = body,
                messageType = messageType,
                replyToMessageId = replyToMessageId,
                topicName = topicName,
                isSilent = isSilent,
            )
            if (saved == null) {
                _toastEvents.tryEmit("Unable to send message")
            } else if (!mgr.isHostConnected.value) {
                _toastEvents.tryEmit("Saved offline — will send when Host reconnects")
            }
        }
    }

    fun sendGuestSticker(
        conversationId: String,
        stickerId: String,
        replyToMessageId: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
    ) {
        val sticker = ChatStickers.findById(stickerId) ?: return
        sendGuestChatMessage(
            conversationId = conversationId,
            body = sticker.id,
            messageType = ChatMessageType.STICKER,
            replyToMessageId = replyToMessageId,
            topicName = topicName,
            isSilent = isSilent,
        )
    }

    fun sendGuestChatMediaUris(
        conversationId: String,
        uris: List<Uri>,
        caption: String = "",
        isViewOnce: Boolean = false,
        replyToMessageId: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
    ) {
        val mgr = guestChatManager ?: return
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val maxBytes = settings.value.maxUploadBytes
            var queuedCount = 0
            for ((index, uri) in uris.withIndex()) {
                val imported = withContext(Dispatchers.IO) {
                    app.chatMediaStorage.importFromUri(
                        contentResolver = app.contentResolver,
                        uri = uri,
                        maxBytes = maxBytes,
                        fallbackName = "attachment_${index + 1}",
                    )
                }
                if (imported == null) {
                    _toastEvents.tryEmit("Skipped file exceeding limit or storage")
                    continue
                }
                val msgType = when {
                    imported.displayName.endsWith(".gif", ignoreCase = true) || imported.mimeType == "image/gif" -> ChatMessageType.GIF
                    imported.mimeType.startsWith("image/") -> ChatMessageType.IMAGE
                    imported.mimeType.startsWith("video/") -> ChatMessageType.VIDEO
                    imported.mimeType.startsWith("audio/") -> ChatMessageType.AUDIO
                    else -> ChatMessageType.FILE
                }
                val itemCaption = if (index == 0) caption else ""
                val allowViewOnce = isViewOnce && (msgType == ChatMessageType.IMAGE || msgType == ChatMessageType.VIDEO || msgType == ChatMessageType.GIF)
                val saved = mgr.sendAttachmentMessage(
                    conversationId = conversationId,
                    importedFile = imported,
                    messageType = msgType,
                    caption = itemCaption,
                    durationMs = 0L,
                    isViewOnce = allowViewOnce,
                    replyToMessageId = if (index == 0) replyToMessageId else null,
                    topicName = topicName,
                    isSilent = isSilent,
                )
                if (saved != null) queuedCount++ else imported.file.delete()
            }
            if (queuedCount > 0 && !mgr.isHostConnected.value) {
                _toastEvents.tryEmit("Media queued offline — will upload when Host reconnects")
            }
        }
    }

    fun sendGuestVoiceNote(
        conversationId: String,
        audioFile: File,
        durationMs: Long,
        replyToMessageId: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
    ) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch {
            if (!audioFile.exists() || audioFile.length() <= 0L) {
                runCatching { audioFile.delete() }
                _toastEvents.tryEmit("Voice recording was empty")
                return@launch
            }
            val committed = withContext(Dispatchers.IO) {
                val file = app.chatMediaStorage.commitTempFile(
                    audioFile,
                    "voice_${System.currentTimeMillis()}.m4a",
                )
                ChatMediaStorage.ImportedUriFile(
                    file = file,
                    displayName = file.name,
                    mimeType = "audio/mp4",
                    sizeBytes = file.length(),
                )
            }
            val saved = mgr.sendAttachmentMessage(
                conversationId = conversationId,
                importedFile = committed,
                messageType = ChatMessageType.VOICE,
                caption = "",
                durationMs = durationMs.coerceAtLeast(0L),
                isViewOnce = false,
                replyToMessageId = replyToMessageId,
                topicName = topicName,
                isSilent = isSilent,
            )
            if (saved == null) {
                committed.file.delete()
                _toastEvents.tryEmit("Unable to send voice note")
            }
        }
    }

    fun retryFailedGuestMessage(message: ChatMessage) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch {
            val ok = mgr.retryFailedMessage(message)
            if (!ok) {
                _toastEvents.tryEmit("Connect to the Host first to resend")
            }
        }
    }

    fun retryGuestAttachmentDownload(conversationId: String, attachment: ChatAttachment) {
        val mgr = guestChatManager ?: return
        val ok = mgr.retryAttachmentDownload(conversationId, attachment)
        if (!ok) {
            _toastEvents.tryEmit("Connect to the Host first to download attachment")
        }
    }

    fun cancelHotspotChatTransfer(transferId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            hotspotSessionManager.cancelTransfer(transferId)
        }
    }

    fun editGuestMessage(messageId: String, newBody: String) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch {
            val updated = mgr.editMessage(messageId, newBody)
            if (updated == null) _toastEvents.tryEmit("Unable to edit message")
        }
    }

    fun deleteGuestMessage(messageId: String, forEveryone: Boolean) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch {
            val updated = if (forEveryone) {
                mgr.deleteMessageForEveryone(messageId)
            } else {
                mgr.deleteMessageForSelf(messageId)
            }
            if (updated == null) _toastEvents.tryEmit("Unable to delete message")
        }
    }

    fun toggleGuestPinMessage(messageId: String, desiredPinned: Boolean? = null) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch {
            val updated = mgr.togglePinMessage(messageId, desiredPinned)
            if (updated != null) {
                _toastEvents.tryEmit(if (updated.isPinned) "Message pinned" else "Message unpinned")
            }
        }
    }

    fun toggleGuestReaction(messageId: String, emoji: String) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch {
            mgr.toggleReaction(messageId, emoji)
        }
    }

    fun forwardGuestMessages(messageIds: List<String>, targetConversationId: String) {
        val mgr = guestChatManager ?: return
        if (messageIds.isEmpty()) return
        val ok = mgr.forwardMessages(messageIds, targetConversationId)
        _toastEvents.tryEmit(if (ok) "Forwarded ${messageIds.size} message${if (messageIds.size == 1) "" else "s"}" else "Connect to Host to forward")
    }

    fun setGuestChatAutoDelete(conversationId: String, seconds: Int) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch {
            val updated = mgr.setConversationAutoDelete(conversationId, seconds)
            if (updated != null) {
                val label = ChatStickers.autoDeletePresets.firstOrNull { it.first == seconds }?.second ?: "${seconds}s"
                _toastEvents.tryEmit(if (seconds <= 0) "Disappearing messages off" else "Auto-delete set to $label")
            }
        }
    }

    fun markViewOnceViewedByGuest(attachmentId: String) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch {
            mgr.markAttachmentViewOnceViewed(attachmentId)
        }
    }

    fun setGuestChatTyping(conversationId: String, isTyping: Boolean) {
        guestChatManager?.sendTyping(conversationId, isTyping)
    }

    fun markGuestChatRead(conversationId: String) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch { mgr.markConversationRead(conversationId) }
    }

    fun saveGuestChatDraft(conversationId: String, draft: String) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch { mgr.updateDraft(conversationId, draft) }
    }

    fun togglePinGuestChat(conversationId: String) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch {
            val updated = mgr.togglePinConversation(conversationId)
            if (updated != null) _toastEvents.tryEmit(if (updated.isPinned) "Chat pinned" else "Chat unpinned")
        }
    }

    fun toggleArchiveGuestChat(conversationId: String) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch {
            val updated = mgr.toggleArchiveConversation(conversationId)
            if (updated != null) _toastEvents.tryEmit(if (updated.isArchived) "Chat archived" else "Chat unarchived")
        }
    }

    fun toggleMuteGuestChat(conversationId: String) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch {
            val updated = mgr.toggleMuteConversation(conversationId)
            if (updated != null) _toastEvents.tryEmit(if (updated.isMuted) "Notifications muted" else "Notifications unmuted")
        }
    }

    fun toggleMarkUnreadGuestChat(conversationId: String) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch { mgr.toggleMarkUnread(conversationId) }
    }

    fun renameGuestChatPeer(conversationId: String, nickname: String?) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch {
            val updated = mgr.renameConversationPeer(conversationId, nickname)
            if (updated != null) {
                _toastEvents.tryEmit(
                    if (nickname.isNullOrBlank()) "Nickname reset" else "Renamed to ${updated.effectiveTitle}",
                )
            }
        }
    }

    fun deleteGuestChatConversation(conversationId: String) {
        val mgr = guestChatManager ?: return
        viewModelScope.launch {
            mgr.deleteConversation(conversationId)
            _toastEvents.tryEmit("Conversation deleted")
        }
    }

    fun joinHotspotGroupByCode(inviteCode: String) {
        val mgr = guestChatManager ?: return
        val clean = inviteCode.trim()
        if (clean.isEmpty()) {
            _toastEvents.tryEmit("Enter a valid group invite code")
            return
        }
        val ok = mgr.joinGroupByInviteCode(clean)
        _toastEvents.tryEmit(
            if (ok) "Joining group with code $clean..." else "Connect to the Host first to join a group",
        )
    }

    // ---- File Sharing actions ----

    fun addHostFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val count = fileManager.addHostSafUris(uris)
            if (count > 0) {
                _toastEvents.tryEmit("Added $count file${if (count == 1) "" else "s"}")
            } else {
                _toastEvents.tryEmit("No new files added")
            }
        }
    }

    fun exportReceivedFile(item: SharedFileItem, destinationUri: Uri) {
        viewModelScope.launch {
            val ok = fileManager.exportFileToUri(item, destinationUri)
            _toastEvents.tryEmit(if (ok) "Saved ${item.displayName}" else "Failed to save file")
        }
    }

    fun openFile(item: SharedFileItem) {
        val opened = fileManager.openFile(item)
        if (!opened) {
            _toastEvents.tryEmit("Unable to open ${item.displayName}")
        }
    }

    fun shareFile(item: SharedFileItem) {
        val shared = fileManager.shareFiles(listOf(item))
        if (!shared) {
            _toastEvents.tryEmit("Unable to share ${item.displayName}")
        }
    }

    fun shareFiles(items: List<SharedFileItem>) {
        if (items.isEmpty()) return
        val shared = fileManager.shareFiles(items)
        if (!shared) {
            _toastEvents.tryEmit("Unable to share selected files")
        }
    }

    fun renameFile(id: String, newName: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { fileManager.renameFile(id, newName) }
            if (updated != null) {
                _toastEvents.tryEmit("Renamed to ${updated.displayName}")
            } else {
                _toastEvents.tryEmit("Unable to rename file")
            }
        }
    }

    fun deleteFile(id: String) {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { fileManager.deleteFile(id) }
            if (removed) {
                _toastEvents.tryEmit("Removed file")
            }
        }
    }

    fun deleteFiles(ids: Set<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) { fileManager.deleteFiles(ids) }
            if (deleted > 0) {
                _toastEvents.tryEmit("Deleted $deleted file${if (deleted == 1) "" else "s"}")
            }
        }
    }

    fun handleIncomingShare(uris: List<Uri>, sharedText: String?) {
        val networkReady = networkState.value.isReadyForLan
        val isWifiMode = settings.value.connectionMode == ConnectionMode.WIFI_BROWSER
        if (uris.isNotEmpty()) {
            viewModelScope.launch {
                val count = fileManager.addHostSafUris(uris)
                if (count > 0) {
                    _toastEvents.tryEmit("Added $count shared file${if (count == 1) "" else "s"}")
                }
                if (isWifiMode && networkState.value.isReadyForLan && !serverState.value.isActiveOrPrepared) {
                    serverManager.startServer()
                }
            }
        } else if (!sharedText.isNullOrBlank()) {
            sendHostText(sharedText)
            if (isWifiMode && networkReady && !serverState.value.isActiveOrPrepared) {
                serverManager.startServer()
            }
        }
    }

    fun exportAllFiles(treeUri: Uri, originFilter: FileOrigin? = null) {
        viewModelScope.launch {
            val saved = fileManager.exportAllFilesToTree(treeUri, originFilter)
            _toastEvents.tryEmit(
                if (saved > 0) "Saved $saved file${if (saved == 1) "" else "s"}"
                else "No files saved",
            )
        }
    }

    fun deleteAllFiles(originFilter: FileOrigin? = null) {
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                fileManager.deleteAllUnpinnedUnarchived(originFilter)
            }
            _toastEvents.tryEmit(
                if (deleted > 0) "Deleted $deleted file${if (deleted == 1) "" else "s"} (pinned & archived kept)"
                else "No unpinned files to delete",
            )
        }
    }

    fun renameDevice(ip: String, name: String) {
        sessionManager.renameDevice(ip, name)
        _toastEvents.tryEmit(if (name.trim().isEmpty()) "Device name reset" else "Device renamed")
    }

    fun disconnectDevice(ip: String) {
        val count = sessionManager.disconnectDevice(ip)
        chatManager.onDeviceDisconnectedOrBlocked(ip)
        if (count > 0) {
            _toastEvents.tryEmit("Disconnected $ip")
        }
    }

    fun blockDeviceIp(ip: String) {
        sessionManager.blockIp(ip)
        chatManager.onDeviceDisconnectedOrBlocked(ip)
        _toastEvents.tryEmit("Blocked $ip")
    }

    fun unblockDeviceIp(ip: String) {
        sessionManager.unblockIp(ip)
        _toastEvents.tryEmit("Unblocked $ip")
    }

    fun togglePinFile(id: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { fileManager.togglePinFile(id) }
            if (updated != null) {
                _toastEvents.tryEmit(if (updated.isPinned) "Pinned ${updated.displayName}" else "Unpinned")
            }
        }
    }

    fun toggleArchiveFile(id: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { fileManager.toggleArchiveFile(id) }
            if (updated != null) {
                _toastEvents.tryEmit(if (updated.isArchived) "Archived ${updated.displayName}" else "Restored from archive")
            }
        }
    }

    fun approvePendingUpload(id: String) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { fileManager.approvePendingUpload(id) }
            _toastEvents.tryEmit(
                if (saved != null) "Approved ${saved.displayName}" else "Pending upload unavailable",
            )
        }
    }

    fun rejectPendingUpload(id: String) {
        viewModelScope.launch {
            val rejected = withContext(Dispatchers.IO) { fileManager.rejectPendingUpload(id) }
            if (rejected) {
                _toastEvents.tryEmit("Declined upload")
            }
        }
    }

    fun cancelTransfer(id: String) {
        transferManager.cancelTransfer(id)
    }

    fun clearFinishedTransfers() {
        transferManager.clearFinished()
    }

    fun sendHostText(content: String) {
        if (content.isBlank()) {
            _toastEvents.tryEmit("Enter text to share")
            return
        }
        if (content.length > com.example.storage.TextShareRepository.MAX_TEXT_LENGTH) {
            _toastEvents.tryEmit("Text exceeds ${com.example.storage.TextShareRepository.MAX_TEXT_LENGTH} character limit")
            return
        }
        val added = textShareRepository.addText(content, TextSender.HOST, settings.value.deviceName)
        if (added != null) {
            _toastEvents.tryEmit("Text shared")
        } else {
            _toastEvents.tryEmit("Unable to share text")
        }
    }

    fun togglePinText(id: String) {
        val updated = textShareRepository.togglePinText(id)
        if (updated != null) {
            _toastEvents.tryEmit(if (updated.isPinned) "Pinned text" else "Unpinned text")
        }
    }

    fun toggleArchiveText(id: String) {
        val updated = textShareRepository.toggleArchiveText(id)
        if (updated != null) {
            _toastEvents.tryEmit(if (updated.isArchived) "Archived text" else "Restored text")
        }
    }

    fun deleteText(id: String) {
        textShareRepository.deleteText(id)
    }

    fun deleteTexts(ids: Set<String>) {
        if (ids.isEmpty()) return
        val deleted = textShareRepository.deleteTexts(ids)
        if (deleted > 0) {
            _toastEvents.tryEmit("Deleted $deleted text${if (deleted == 1) "" else "s"}")
        }
    }

    fun deleteAllTexts() {
        val deleted = textShareRepository.deleteAllUnpinnedUnarchived()
        _toastEvents.tryEmit(
            if (deleted > 0) "Deleted $deleted text${if (deleted == 1) "" else "s"} (pinned & archived kept)"
            else "No unpinned texts to delete",
        )
    }

    fun shareTextExternal(content: String) {
        if (content.isBlank()) return
        val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, content)
        }
        val chooser = android.content.Intent.createChooser(sendIntent, "Share text").apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = runCatching {
            app.startActivity(chooser)
            true
        }.getOrDefault(false)
        if (!ok) {
            _toastEvents.tryEmit("Unable to share text")
        }
    }

    fun exportTextToUri(item: SharedTextItem, destinationUri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openOutputStream(destinationUri)?.use { out ->
                        out.write(item.content.toByteArray(Charsets.UTF_8))
                    } != null
                }.getOrDefault(false)
            }
            _toastEvents.tryEmit(if (ok) "Saved text file" else "Save failed")
        }
    }

    fun updateInterfaceMode(mode: InterfaceMode) {
        viewModelScope.launch {
            settingsRepository.updateInterfaceMode(mode)
            _toastEvents.tryEmit(
                if (mode == InterfaceMode.CHAT) "Switched to Chat Mode" else "Switched to File Sharing Mode",
            )
        }
    }

    fun updateConnectionMode(mode: ConnectionMode) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (mode == ConnectionMode.HOTSPOT_P2P) {
                    serverManager.stopServer()
                } else {
                    hotspotSessionManager.shutdownAll()
                }
            }
            settingsRepository.updateConnectionMode(mode)
            _toastEvents.tryEmit(
                if (mode == ConnectionMode.HOTSPOT_P2P) "Switched to Hotspot P2P Mode"
                else "Switched to Wi-Fi Mode",
            )
        }
    }

    fun updateHotspotRole(role: HotspotRole) {
        viewModelScope.launch {
            settingsRepository.updateHotspotRole(role)
        }
    }

    fun refreshHotspotDiagnostics() {
        viewModelScope.launch(Dispatchers.IO) {
            hotspotSessionManager.refreshNetworkDiagnostics()
        }
    }

    fun hotspotSettingsIntents(): List<android.content.Intent> =
        hotspotSessionManager.buildOpenHotspotSettingsIntents()

    fun wifiSettingsIntent(): android.content.Intent =
        hotspotSessionManager.buildOpenWifiSettingsIntent()

    fun startHotspotHostSharing() {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                hotspotSessionManager.startHostSharing()
            }
            if (!result.isSharingActive) {
                _toastEvents.tryEmit(result.statusMessage)
            }
        }
    }

    fun stopHotspotHostSharing() {
        viewModelScope.launch(Dispatchers.IO) {
            hotspotSessionManager.stopHostSharing()
        }
    }

    fun disconnectHotspotPeer(ip: String) {
        viewModelScope.launch(Dispatchers.IO) {
            hotspotSessionManager.disconnectPeerByIp(ip)
        }
        _toastEvents.tryEmit("Disconnected $ip")
    }

    fun blockHotspotPeer(ip: String) {
        viewModelScope.launch(Dispatchers.IO) {
            hotspotSessionManager.blockPeerIp(ip)
        }
        _toastEvents.tryEmit("Blocked $ip")
    }

    fun startHotspotGuestScanning() {
        viewModelScope.launch(Dispatchers.IO) {
            hotspotSessionManager.startGuestScanning()
        }
    }

    fun stopHotspotGuestScanning() {
        viewModelScope.launch(Dispatchers.IO) {
            hotspotSessionManager.stopGuestScanning()
        }
    }

    fun connectHotspotGuestQr(rawQr: String) {
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                hotspotSessionManager.connectGuestWithQr(rawQr)
            }
            if (info.status == P2pGuestConnectionStatus.CONNECTED) {
                _toastEvents.tryEmit("Connected to ${info.hostName ?: info.hostIp}")
            } else {
                _toastEvents.tryEmit(info.errorMessage ?: "QR pairing failed")
            }
        }
    }

    fun connectHotspotGuestManual(hostIp: String, port: Int, pairingToken: String?) {
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                hotspotSessionManager.connectGuestManual(hostIp, port, pairingToken)
            }
            if (info.status == P2pGuestConnectionStatus.CONNECTED) {
                _toastEvents.tryEmit("Connected to ${info.hostName ?: info.hostIp}")
            } else {
                _toastEvents.tryEmit(info.errorMessage ?: "Connection failed")
            }
        }
    }

    fun disconnectHotspotGuest() {
        viewModelScope.launch(Dispatchers.IO) {
            hotspotSessionManager.disconnectGuest()
        }
    }

    fun refreshHotspotRemoteFiles() {
        viewModelScope.launch(Dispatchers.IO) {
            hotspotSessionManager.refreshRemoteHostFiles()
        }
    }

    fun sendHotspotGuestFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val queued = withContext(Dispatchers.IO) {
                hotspotSessionManager.sendGuestUris(uris)
            }
            if (queued.isNotEmpty()) {
                _toastEvents.tryEmit("Queued ${queued.size} file${if (queued.size == 1) "" else "s"} to send")
            } else {
                _toastEvents.tryEmit("Unable to read selected files")
            }
        }
    }

    fun downloadHotspotRemoteFiles(files: List<P2pRemoteFileItem>) {
        if (files.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val queued = hotspotSessionManager.downloadRemoteFiles(files)
            if (queued.isNotEmpty()) {
                _toastEvents.tryEmit("Downloading ${queued.size} file${if (queued.size == 1) "" else "s"}")
            }
        }
    }

    fun pauseHotspotTransfer(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            hotspotSessionManager.pauseTransfer(id)
        }
    }

    fun resumeHotspotTransfer(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            hotspotSessionManager.resumeTransfer(id)
        }
    }

    fun retryHotspotTransfer(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            hotspotSessionManager.retryTransfer(id)
        }
    }

    fun cancelHotspotTransfer(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            hotspotSessionManager.cancelTransfer(id)
        }
    }

    fun clearFinishedHotspotTransfers() {
        hotspotSessionManager.clearFinishedTransfers()
    }

    fun updatePort(port: Int) {
        viewModelScope.launch {
            settingsRepository.updatePort(port)
            _toastEvents.tryEmit("Port saved ($port)")
        }
    }

    fun updateDeviceName(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            settingsRepository.updateDeviceName(clean)
            _toastEvents.tryEmit("Device name saved")
        }
    }

    fun updateMaxUploadMb(mb: Int) {
        viewModelScope.launch { settingsRepository.updateMaxUploadMb(mb) }
    }

    fun updateRequireUploadApproval(requireApproval: Boolean) {
        viewModelScope.launch { settingsRepository.updateRequireUploadApproval(requireApproval) }
    }

    fun updateRequireSessionToken(requireToken: Boolean) {
        viewModelScope.launch { settingsRepository.updateRequireSessionToken(requireToken) }
    }

    fun updateCustomSessionToken(token: String) {
        viewModelScope.launch {
            settingsRepository.updateCustomSessionToken(token)
            val clean = token.trim().filter { !it.isWhitespace() }
            _toastEvents.tryEmit(
                if (clean.isEmpty()) "Using random session token" else "Custom session token saved",
            )
        }
    }

    fun updateSessionTimeout(minutes: Int) {
        viewModelScope.launch { settingsRepository.updateSessionTimeoutMinutes(minutes) }
    }

    fun updateKeepScreenAwake(keepAwake: Boolean) {
        viewModelScope.launch { settingsRepository.updateKeepScreenAwake(keepAwake) }
    }

    fun clearTemporaryFiles() {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) { fileManager.cleanupTempFiles() }
            _toastEvents.tryEmit(
                if (count > 0) "Cleared $count temporary file${if (count == 1) "" else "s"}"
                else "No temporary files to clear",
            )
        }
    }
}

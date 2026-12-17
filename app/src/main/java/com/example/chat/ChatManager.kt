package com.example.chat

import com.example.chat.model.ChatAttachment
import com.example.chat.model.ChatConversation
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatMessageStatus
import com.example.chat.model.ChatMessageType
import com.example.chat.model.ChatParticipant
import com.example.chat.model.ChatPreferences
import com.example.chat.model.ChatReaction
import com.example.chat.model.ConversationType
import com.example.chat.model.ParticipantRole
import com.example.chat.model.SenderRole
import com.example.chat.storage.ChatMediaStorage
import com.example.chat.transport.ChatPeerEndpoint
import com.example.chat.transport.ChatPeerTransport
import com.example.chat.ws.LocalChatWebSocketServer
import com.example.domain.model.AppSettings
import com.example.domain.model.InterfaceMode
import com.example.p2p.P2pChatProtocol
import com.example.security.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class ChatManager(
    private val repository: ChatRepository,
    private val sessionManager: SessionManager,
    private val settingsProvider: () -> AppSettings,
    private val notificationHelper: ChatNotificationHelper? = null,
    private val excludedLocalGuestPeerId: String? = null,
) : LocalChatWebSocketServer.WebSocketEventsListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var webSocketServer: LocalChatWebSocketServer? = null

    @Volatile
    private var p2pHostTransport: ChatPeerTransport? = null

    @Volatile
    private var isHostAppForeground: Boolean = false

    val conversations: StateFlow<List<ChatConversation>> = repository.observeConversationsForViewer(
        viewerPeerId = ChatIds.HOST_PEER_ID,
        excludedLocalGuestPeerId = excludedLocalGuestPeerId,
    ).stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList(),
    )

    val preferences: StateFlow<ChatPreferences> = repository.observePreferences()
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = ChatPreferences(),
        )

    private val _activeHostConversationId = MutableStateFlow<String?>(null)
    val activeHostConversationId: StateFlow<String?> = _activeHostConversationId.asStateFlow()

    private val _typingPeers = MutableStateFlow<Map<String, String>>(emptyMap())
    val typingPeers: StateFlow<Map<String, String>> = _typingPeers.asStateFlow()

    private val _wsConnectedCount = MutableStateFlow(0)
    val wsConnectedCount: StateFlow<Int> = _wsConnectedCount.asStateFlow()

    private val _p2pConnectedCount = MutableStateFlow(0)
    val p2pConnectedCount: StateFlow<Int> = _p2pConnectedCount.asStateFlow()

    private val typingExpiryJobs = ConcurrentHashMap<String, Job>()

    private fun allTransports(): List<ChatPeerTransport> {
        return listOfNotNull(webSocketServer, p2pHostTransport)
    }

    fun setHostAppForeground(foreground: Boolean) {
        isHostAppForeground = foreground
        if (foreground) {
            _activeHostConversationId.value?.let { convId ->
                notificationHelper?.cancelConversationNotification(convId)
            }
        }
    }

    fun effectiveHostName(): String {
        val nick = preferences.value.hostNickname.trim()
        if (nick.isNotEmpty()) return nick
        return settingsProvider().deviceName.ifBlank { "Host" }
    }

    suspend fun updatePreferences(transform: (ChatPreferences) -> ChatPreferences): ChatPreferences {
        return repository.updatePreferences(transform)
    }

    fun attachWebSocketServer(server: LocalChatWebSocketServer?) {
        webSocketServer = server
        _wsConnectedCount.value = server?.connectedCount ?: 0
        if (server == null) {
            _typingPeers.value = emptyMap()
            if (p2pHostTransport == null) {
                scope.launch {
                    repository.markAllGuestsOffline()
                }
            }
        }
    }

    fun attachP2pHostTransport(transport: ChatPeerTransport?) {
        p2pHostTransport = transport
        _p2pConnectedCount.value = transport?.activePeerIds()?.size ?: 0
        if (transport == null && webSocketServer == null) {
            _typingPeers.value = emptyMap()
            scope.launch {
                repository.markAllGuestsOffline()
            }
        }
    }

    fun refreshP2pConnectedCount() {
        _p2pConnectedCount.value = p2pHostTransport?.activePeerIds()?.size ?: 0
    }

    fun observeMessages(
        conversationId: String,
        limit: Int,
        viewerPeerId: String = ChatIds.HOST_PEER_ID,
    ): Flow<List<ChatMessage>> {
        return repository.observeRecentMessages(conversationId, limit, viewerPeerId)
    }

    suspend fun getMessagesPage(
        conversationId: String,
        beforeCreatedAtMs: Long?,
        limit: Int,
        viewerPeerId: String? = null,
    ): List<ChatMessage> {
        return repository.getMessagesPage(conversationId, beforeCreatedAtMs, limit, viewerPeerId)
    }

    suspend fun searchMessages(
        conversationId: String,
        query: String,
        viewerPeerId: String = ChatIds.HOST_PEER_ID,
    ): List<ChatMessage> {
        return repository.searchMessages(conversationId, query, viewerPeerId)
    }

    suspend fun getPinnedMessages(
        conversationId: String,
        viewerPeerId: String = ChatIds.HOST_PEER_ID,
    ): List<ChatMessage> {
        return repository.getPinnedMessages(conversationId, viewerPeerId)
    }

    suspend fun getConversationsForGuest(peerId: String): List<ChatConversation> {
        return repository.getConversationsForGuest(peerId)
    }

    suspend fun canPeerAccessConversation(conversationId: String, peerId: String): Boolean {
        return repository.canPeerAccessConversation(conversationId, peerId)
    }

    suspend fun canPeerAccessMessage(messageId: String, peerId: String): Boolean {
        val msg = repository.getMessageById(messageId) ?: return false
        return repository.canPeerAccessConversation(msg.conversationId, peerId)
    }

    fun observeParticipants(conversationId: String): Flow<List<ChatParticipant>> {
        return repository.observeParticipants(conversationId)
    }

    suspend fun getParticipants(conversationId: String): List<ChatParticipant> {
        return repository.getParticipants(conversationId)
    }

    suspend fun getKnownGuestPeers(): List<ChatParticipant> {
        return repository.getKnownGuestPeers()
    }

    suspend fun getParticipantRole(conversationId: String, peerId: String): ParticipantRole? {
        return repository.getParticipantRole(conversationId, peerId)
    }

    suspend fun isPeerMuted(conversationId: String, peerId: String): Boolean {
        return repository.isPeerMutedInConversation(conversationId, peerId)
    }

    suspend fun registerOrResolveGuestSession(
        peerIdRaw: String?,
        guestNameRaw: String?,
        clientIp: String,
    ): ChatConversation {
        val peerId = ChatIds.sanitizePeerId(peerIdRaw).ifBlank {
            "g_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        }
        val deviceHint = sessionManager.activeSessions.value
            .firstOrNull { it.clientIp == clientIp }
            ?.displayName
            ?: "Guest ($clientIp)"
        val guestName = ChatIds.sanitizeGuestName(guestNameRaw, fallback = deviceHint)
        return repository.ensureDirectConversationForGuest(
            peerId = peerId,
            guestName = guestName,
            clientIp = clientIp,
            hostName = effectiveHostName(),
        )
    }

    fun setHostActiveConversation(conversationId: String?) {
        _activeHostConversationId.value = conversationId
        if (!conversationId.isNullOrBlank()) {
            notificationHelper?.cancelConversationNotification(conversationId)
            scope.launch {
                markConversationReadByHost(conversationId)
            }
        }
    }

    suspend fun sendHostTextMessage(
        conversationId: String,
        rawBody: String,
        messageType: ChatMessageType = ChatMessageType.TEXT,
        replyToMessageId: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
        scheduledForMs: Long? = null,
        sendWhenOnline: Boolean = false,
    ): ChatMessage? {
        val conv = repository.getConversation(conversationId) ?: return null
        val hostName = effectiveHostName()
        val now = System.currentTimeMillis()
        val peerOnline = repository.isConversationPeerOnline(conversationId, ChatIds.HOST_PEER_ID)
        val effectiveSendWhenOnline = sendWhenOnline && !peerOnline && (scheduledForMs == null || scheduledForMs <= now)

        val result = repository.saveIncomingOrOutgoingTextMessage(
            conversationId = conversationId,
            clientMsgId = UUID.randomUUID().toString(),
            senderId = ChatIds.HOST_PEER_ID,
            senderName = hostName,
            senderRole = SenderRole.HOST,
            rawBody = rawBody,
            isHostViewingConversation = true,
            messageType = messageType,
            replyToMessageId = replyToMessageId,
            topicName = topicName,
            isSilent = isSilent,
            scheduledForMs = scheduledForMs,
            sendWhenOnline = effectiveSendWhenOnline,
            nowMs = now,
        ) ?: return null

        if (result.message.status != ChatMessageStatus.SCHEDULED) {
            pushMessageNew(conv.id, result.message, excludeConnectionId = null)
        }
        return result.message
    }

    suspend fun sendHostAttachmentMessage(
        conversationId: String,
        importedFile: ChatMediaStorage.ImportedUriFile,
        messageType: ChatMessageType,
        caption: String = "",
        durationMs: Long = 0L,
        isViewOnce: Boolean = false,
        replyToMessageId: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
        sendWhenOnline: Boolean = false,
    ): ChatMessage? {
        val conv = repository.getConversation(conversationId) ?: return null
        val hostName = effectiveHostName()
        val peerOnline = repository.isConversationPeerOnline(conversationId, ChatIds.HOST_PEER_ID)
        val effectiveSendWhenOnline = sendWhenOnline && !peerOnline
        val result = repository.saveMediaAttachmentMessage(
            conversationId = conversationId,
            clientMsgId = UUID.randomUUID().toString(),
            senderId = ChatIds.HOST_PEER_ID,
            senderName = hostName,
            senderRole = SenderRole.HOST,
            messageType = messageType,
            fileName = importedFile.displayName,
            mimeType = importedFile.mimeType,
            sizeBytes = importedFile.sizeBytes,
            localFilePath = importedFile.file.absolutePath,
            caption = caption,
            durationMs = durationMs,
            isViewOnce = isViewOnce,
            replyToMessageId = replyToMessageId,
            topicName = topicName,
            isSilent = isSilent,
            sendWhenOnline = effectiveSendWhenOnline,
            isHostViewingConversation = true,
        ) ?: return null

        if (result.message.status != ChatMessageStatus.SCHEDULED) {
            pushMessageNew(conv.id, result.message, excludeConnectionId = null)
        }
        return result.message
    }

    suspend fun createUploadedMediaMessage(
        conversationId: String,
        clientMsgId: String,
        senderPeerId: String,
        senderName: String,
        messageType: ChatMessageType,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        localFilePath: String,
        caption: String,
        durationMs: Long,
        isViewOnce: Boolean,
        replyToMessageId: String?,
        topicName: String?,
        isSilent: Boolean,
    ): ChatMessage? {
        val isHostViewing = _activeHostConversationId.value == conversationId
        val result = repository.saveMediaAttachmentMessage(
            conversationId = conversationId,
            clientMsgId = clientMsgId,
            senderId = senderPeerId,
            senderName = senderName,
            senderRole = SenderRole.GUEST,
            messageType = messageType,
            fileName = fileName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            localFilePath = localFilePath,
            caption = caption,
            durationMs = durationMs,
            isViewOnce = isViewOnce,
            replyToMessageId = replyToMessageId,
            topicName = topicName,
            isSilent = isSilent,
            sendWhenOnline = false,
            isHostViewingConversation = isHostViewing,
        ) ?: return null

        if (!result.isDuplicate) {
            pushMessageNew(conversationId, result.message, excludeConnectionId = null)
            if (isHostViewing && isHostAppForeground) {
                markConversationReadByHost(conversationId)
            } else {
                notifyHostIfNeeded(conversationId, result.message)
            }
        }
        return result.message
    }

    suspend fun getAttachmentIfAuthorized(attachmentId: String, viewerPeerId: String): ChatAttachment? {
        val att = repository.getAttachmentById(attachmentId) ?: return null
        if (!repository.canPeerAccessConversation(att.conversationId, viewerPeerId)) return null
        return att
    }

    suspend fun markAttachmentViewOnceViewed(attachmentId: String, viewerPeerId: String): ChatAttachment? {
        val att = getAttachmentIfAuthorized(attachmentId, viewerPeerId) ?: return null
        val updated = repository.markAttachmentViewOnceViewed(att.id) ?: return null
        pushToConversationPeers(
            att.conversationId,
            JSONObject()
                .put("type", "attachment_viewed")
                .put("conversationId", att.conversationId)
                .put("messageId", updated.messageId)
                .put("attachmentId", updated.id),
            excludeConnectionId = null,
        )
        return updated
    }

    suspend fun editMessage(messageId: String, actorId: String, newBody: String): ChatMessage? {
        val updated = repository.editMessage(messageId, actorId, newBody) ?: return null
        pushToConversationPeers(
            updated.conversationId,
            JSONObject()
                .put("type", "message_edited")
                .put("conversationId", updated.conversationId)
                .put("message", messageToJson(updated)),
            excludeConnectionId = null,
        )
        return updated
    }

    suspend fun deleteMessageForSelf(messageId: String, actorId: String): ChatMessage? {
        val updated = repository.deleteMessageForSelf(messageId, actorId) ?: return null
        if (actorId != ChatIds.HOST_PEER_ID) {
            val payload = JSONObject()
                .put("type", "message_hidden")
                .put("conversationId", updated.conversationId)
                .put("messageId", updated.id)
            allTransports().forEach { it.sendToPeer(actorId, payload) }
        }
        return updated
    }

    suspend fun deleteMessageForEveryone(messageId: String, actorId: String): ChatMessage? {
        val updated = repository.deleteMessageForEveryone(messageId, actorId) ?: return null
        pushToConversationPeers(
            updated.conversationId,
            JSONObject()
                .put("type", "message_deleted")
                .put("conversationId", updated.conversationId)
                .put("messageId", updated.id)
                .put("message", messageToJson(updated)),
            excludeConnectionId = null,
        )
        return updated
    }

    suspend fun togglePinMessage(messageId: String, desiredPinned: Boolean? = null): ChatMessage? {
        val updated = repository.togglePinMessage(messageId, desiredPinned) ?: return null
        pushToConversationPeers(
            updated.conversationId,
            JSONObject()
                .put("type", "message_pinned")
                .put("conversationId", updated.conversationId)
                .put("messageId", updated.id)
                .put("isPinned", updated.isPinned)
                .put("message", messageToJson(updated)),
            excludeConnectionId = null,
        )
        return updated
    }

    suspend fun toggleReaction(
        messageId: String,
        actorId: String,
        actorName: String,
        emoji: String,
    ): ChatMessage? {
        val updated = repository.toggleReaction(messageId, actorId, actorName, emoji) ?: return null
        pushToConversationPeers(
            updated.conversationId,
            JSONObject()
                .put("type", "message_reactions")
                .put("conversationId", updated.conversationId)
                .put("messageId", updated.id)
                .put("reactions", reactionsToJson(updated.reactions)),
            excludeConnectionId = null,
        )
        return updated
    }

    suspend fun forwardMessages(
        sourceMessageIds: List<String>,
        targetConversationId: String,
        senderId: String,
        senderName: String,
        senderRole: SenderRole,
    ): List<ChatMessage> {
        val isHostViewing = senderRole != SenderRole.HOST && _activeHostConversationId.value == targetConversationId
        val forwarded = repository.forwardMessages(
            sourceMessageIds = sourceMessageIds,
            targetConversationId = targetConversationId,
            senderId = senderId,
            senderName = senderName,
            senderRole = senderRole,
            isHostViewingTarget = isHostViewing,
        )
        forwarded.forEach { msg ->
            pushMessageNew(targetConversationId, msg, excludeConnectionId = null)
        }
        return forwarded
    }

    suspend fun setConversationAutoDelete(conversationId: String, seconds: Int): ChatConversation? {
        val updated = repository.setConversationAutoDelete(conversationId, seconds) ?: return null
        pushConversationUpdated(updated)
        return updated
    }

    suspend fun createGroup(
        title: String,
        description: String,
        avatarEmoji: String?,
        memberPeerIds: List<String>,
    ): ChatConversation {
        val hostName = effectiveHostName()
        val result = repository.createGroupConversation(
            titleRaw = title,
            descriptionRaw = description,
            avatarEmojiRaw = avatarEmoji,
            hostName = hostName,
            memberPeerIds = memberPeerIds,
        )
        val transports = allTransports()
        if (transports.isNotEmpty()) {
            val participants = repository.getParticipants(result.conversation.id)
            val pJson = participantsToJson(participants)
            for (member in participants) {
                if (member.peerId == ChatIds.HOST_PEER_ID) continue
                val payload = JSONObject()
                    .put("type", "conversation_created")
                    .put("conversation", conversationToJson(result.conversation, hostName = hostName, viewerPeerId = member.peerId))
                    .put("participants", pJson)
                transports.forEach { it.sendToPeer(member.peerId, payload) }
            }
            result.systemMessage?.let { sys ->
                pushMessageNew(result.conversation.id, sys, excludeConnectionId = null)
            }
        }
        return result.conversation
    }

    suspend fun joinGroupByInviteCode(
        inviteCode: String,
        peerId: String,
        guestName: String,
        clientIp: String?,
    ): ChatConversation? {
        val result = repository.joinGroupByInviteCode(inviteCode, peerId, guestName, clientIp) ?: return null
        val hostName = effectiveHostName()
        val participants = repository.getParticipants(result.conversation.id)
        val createdPayload = JSONObject()
            .put("type", "conversation_created")
            .put("conversation", conversationToJson(result.conversation, hostName = hostName, viewerPeerId = peerId))
            .put("participants", participantsToJson(participants))
        allTransports().forEach { it.sendToPeer(peerId, createdPayload) }
        pushGroupParticipantsUpdated(result.conversation, participants)
        result.systemMessage?.let { sys ->
            pushMessageNew(result.conversation.id, sys, excludeConnectionId = null)
        }
        return result.conversation
    }

    suspend fun addGroupMembers(conversationId: String, peerIds: List<String>): ChatConversation? {
        val hostName = effectiveHostName()
        val result = repository.addMembersToGroup(conversationId, peerIds, hostName) ?: return null
        val participants = repository.getParticipants(conversationId)
        val transports = allTransports()
        if (transports.isNotEmpty()) {
            val pJson = participantsToJson(participants)
            for (rawId in peerIds) {
                val pId = ChatIds.sanitizePeerId(rawId)
                if (pId.isEmpty()) continue
                val payload = JSONObject()
                    .put("type", "conversation_created")
                    .put("conversation", conversationToJson(result.conversation, hostName = hostName, viewerPeerId = pId))
                    .put("participants", pJson)
                transports.forEach { it.sendToPeer(pId, payload) }
            }
            pushGroupParticipantsUpdated(result.conversation, participants)
            result.systemMessage?.let { sys ->
                pushMessageNew(conversationId, sys, excludeConnectionId = null)
            }
        }
        return result.conversation
    }

    suspend fun updateGroupInfo(
        conversationId: String,
        actorId: String,
        actorName: String,
        title: String,
        description: String,
        avatarEmoji: String?,
    ): ChatConversation? {
        val role = repository.getParticipantRole(conversationId, actorId)
        if (role != ParticipantRole.HOST && role != ParticipantRole.ADMIN) return null
        val result = repository.updateGroupDetails(conversationId, title, description, avatarEmoji, actorName) ?: return null
        pushConversationUpdated(result.conversation)
        result.systemMessage?.let { sys ->
            pushMessageNew(conversationId, sys, excludeConnectionId = null)
        }
        return result.conversation
    }

    suspend fun regenerateGroupInviteCode(conversationId: String, actorId: String): ChatConversation? {
        val role = repository.getParticipantRole(conversationId, actorId)
        if (role != ParticipantRole.HOST && role != ParticipantRole.ADMIN) return null
        val updated = repository.regenerateGroupInviteCode(conversationId) ?: return null
        pushConversationUpdated(updated)
        return updated
    }

    suspend fun setGroupMemberRole(
        conversationId: String,
        targetPeerId: String,
        role: ParticipantRole,
    ): ChatConversation? {
        val result = repository.setGroupMemberRole(conversationId, targetPeerId, role, effectiveHostName()) ?: return null
        val participants = repository.getParticipants(conversationId)
        pushGroupParticipantsUpdated(result.conversation, participants)
        result.systemMessage?.let { sys ->
            pushMessageNew(conversationId, sys, excludeConnectionId = null)
        }
        return result.conversation
    }

    suspend fun setGroupMemberMuted(
        conversationId: String,
        actorId: String,
        actorName: String,
        targetPeerId: String,
        muted: Boolean,
    ): ChatConversation? {
        val actorRole = repository.getParticipantRole(conversationId, actorId)
        if (actorRole != ParticipantRole.HOST && actorRole != ParticipantRole.ADMIN) return null
        if (targetPeerId == ChatIds.HOST_PEER_ID || targetPeerId == actorId) return null
        val result = repository.setGroupMemberMuted(conversationId, targetPeerId, muted, actorName) ?: return null
        val participants = repository.getParticipants(conversationId)
        pushGroupParticipantsUpdated(result.conversation, participants)
        result.systemMessage?.let { sys ->
            pushMessageNew(conversationId, sys, excludeConnectionId = null)
        }
        return result.conversation
    }

    suspend fun removeGroupMember(
        conversationId: String,
        actorId: String,
        actorName: String,
        targetPeerId: String,
        blockRejoin: Boolean = false,
        leftVoluntarily: Boolean = false,
    ): ChatConversation? {
        if (targetPeerId == ChatIds.HOST_PEER_ID) return null
        val isSelfLeave = leftVoluntarily && actorId == targetPeerId
        if (!isSelfLeave) {
            val actorRole = repository.getParticipantRole(conversationId, actorId)
            if (actorRole != ParticipantRole.HOST && actorRole != ParticipantRole.ADMIN) return null
            if (actorRole == ParticipantRole.ADMIN && repository.getParticipantRole(conversationId, targetPeerId) == ParticipantRole.ADMIN) {
                return null
            }
        }
        val result = repository.removeGroupMember(
            conversationId = conversationId,
            targetPeerId = targetPeerId,
            blockRejoin = blockRejoin && !isSelfLeave,
            actorName = actorName,
            leftVoluntarily = isSelfLeave,
        ) ?: return null

        val removedPayload = JSONObject()
            .put("type", "group_removed")
            .put("conversationId", conversationId)
            .put("left", isSelfLeave)
            .put("blocked", blockRejoin && !isSelfLeave)
        allTransports().forEach { it.sendToPeer(targetPeerId, removedPayload) }
        val participants = repository.getParticipants(conversationId)
        pushGroupParticipantsUpdated(result.conversation, participants)
        result.systemMessage?.let { sys ->
            pushMessageNew(conversationId, sys, excludeConnectionId = null)
        }
        return result.conversation
    }

    suspend fun broadcastAnnouncement(rawBody: String): Int {
        val clean = rawBody.trim()
        if (clean.isEmpty()) return 0
        val active = conversations.value.filter { !it.isArchived }
        var count = 0
        for (conv in active) {
            val sent = sendHostTextMessage(
                conversationId = conv.id,
                rawBody = "📢 **Announcement:** $clean",
            )
            if (sent != null) count++
        }
        return count
    }

    suspend fun clearAllHistory() {
        _activeHostConversationId.value = null
        notificationHelper?.cancelAll()
        repository.clearAllHistory()
    }

    suspend fun markConversationReadByHost(conversationId: String) {
        notificationHelper?.cancelConversationNotification(conversationId)
        val readAt = System.currentTimeMillis()
        val markedIds = repository.markConversationReadByReader(
            conversationId = conversationId,
            readerId = ChatIds.HOST_PEER_ID,
            upToCreatedAtMs = readAt,
            readAtMs = readAt,
        )
        if (markedIds.isNotEmpty()) {
            val payload = JSONObject()
                .put("type", "message_status")
                .put("conversationId", conversationId)
                .put("status", "READ")
                .put("messageIds", JSONArray(markedIds))
                .put("timestampMs", readAt)
            pushToConversationPeers(conversationId, payload, excludeConnectionId = null)
        }
    }

    suspend fun markConversationReadByGuest(conversationId: String, guestPeerId: String, upToMs: Long = System.currentTimeMillis()) {
        val cleanPeerId = ChatIds.sanitizePeerId(guestPeerId)
        if (cleanPeerId.isEmpty()) return
        if (!repository.canPeerAccessConversation(conversationId, cleanPeerId)) return
        val readAt = System.currentTimeMillis()
        val markedIds = repository.markConversationReadByReader(
            conversationId = conversationId,
            readerId = cleanPeerId,
            upToCreatedAtMs = upToMs,
            readAtMs = readAt,
        )
        if (markedIds.isNotEmpty()) {
            val payload = JSONObject()
                .put("type", "message_status")
                .put("conversationId", conversationId)
                .put("status", "READ")
                .put("messageIds", JSONArray(markedIds))
                .put("timestampMs", readAt)
            pushToConversationPeers(conversationId, payload, excludeConnectionId = null)
        }
    }

    fun onHostTyping(conversationId: String, isTyping: Boolean) {
        val hostName = effectiveHostName()
        scope.launch {
            val payload = JSONObject()
                .put("type", "typing")
                .put("conversationId", conversationId)
                .put("peerId", ChatIds.HOST_PEER_ID)
                .put("peerName", hostName)
                .put("isTyping", isTyping)
            pushToConversationPeers(conversationId, payload, excludeConnectionId = null)
        }
    }

    fun onInterfaceModeChanged(mode: InterfaceMode) {
        val payload = JSONObject()
            .put("type", "mode_changed")
            .put("interfaceMode", mode.name)
        allTransports().forEach { it.broadcast(payload) }
    }

    fun onDeviceDisconnectedOrBlocked(clientIp: String) {
        allTransports().forEach { it.disconnectIp(clientIp, "Session ended by host") }
        _wsConnectedCount.value = webSocketServer?.connectedCount ?: 0
        refreshP2pConnectedCount()
    }

    suspend fun togglePinConversation(conversationId: String): ChatConversation? {
        return repository.togglePinConversation(conversationId)
    }

    suspend fun toggleArchiveConversation(conversationId: String): ChatConversation? {
        return repository.toggleArchiveConversation(conversationId)
    }

    suspend fun toggleMuteConversation(conversationId: String): ChatConversation? {
        return repository.toggleMuteConversation(conversationId)
    }

    suspend fun toggleMarkUnread(conversationId: String): ChatConversation? {
        return repository.toggleMarkUnread(conversationId)
    }

    suspend fun renameConversationPeer(conversationId: String, nickname: String?): ChatConversation? {
        return repository.setCustomNickname(conversationId, nickname)
    }

    suspend fun deleteConversation(conversationId: String) {
        if (_activeHostConversationId.value == conversationId) {
            _activeHostConversationId.value = null
        }
        repository.deleteConversation(conversationId)
    }

    suspend fun updateGuestProfile(peerId: String, guestName: String): ChatConversation? {
        return repository.updateGuestProfile(peerId, guestName)
    }

    suspend fun updateDraft(conversationId: String, draftText: String) {
        repository.updateDraft(conversationId, draftText)
    }

    fun onMaintenanceTick() {
        repository.cleanupTempMedia()
        _wsConnectedCount.value = webSocketServer?.connectedCount ?: 0
        scope.launch {
            val now = System.currentTimeMillis()
            val dispatched = repository.dispatchDueScheduledMessages(
                nowMs = now,
                isHostViewingConversation = { convId -> _activeHostConversationId.value == convId && isHostAppForeground },
            )
            for (msg in dispatched) {
                pushMessageNew(msg.conversationId, msg, excludeConnectionId = null)
                if (msg.senderRole == SenderRole.GUEST) {
                    if (_activeHostConversationId.value == msg.conversationId && isHostAppForeground) {
                        markConversationReadByHost(msg.conversationId)
                    } else {
                        notifyHostIfNeeded(msg.conversationId, msg)
                    }
                }
            }

            val expired = repository.purgeExpiredMessages(now)
            for ((convId, msgId) in expired) {
                pushToConversationPeers(
                    convId,
                    JSONObject()
                        .put("type", "message_expired")
                        .put("conversationId", convId)
                        .put("messageId", msgId),
                    excludeConnectionId = null,
                )
            }
        }
    }

    private suspend fun notifyHostIfNeeded(conversationId: String, message: ChatMessage) {
        if (message.senderRole != SenderRole.GUEST) return
        val helper = notificationHelper ?: return
        val conv = repository.getConversation(conversationId) ?: return
        helper.notifyIncomingMessage(
            conversation = conv,
            message = message,
            preferences = preferences.value,
            isHostViewingConversation = _activeHostConversationId.value == conversationId,
            isAppForeground = isHostAppForeground,
        )
    }

    override fun onClientConnected(connection: LocalChatWebSocketServer.ClientConnection) {
        _wsConnectedCount.value = webSocketServer?.connectedCount ?: 0
    }

    override fun onClientDisconnected(connection: LocalChatWebSocketServer.ClientConnection) {
        _wsConnectedCount.value = webSocketServer?.connectedCount ?: 0
        onEndpointDisconnected(connection)
    }

    fun onExternalEndpointConnected(endpoint: ChatPeerEndpoint) {
        refreshP2pConnectedCount()
        val authPeerId = endpoint.authenticatedPeerId ?: endpoint.peerId ?: return
        val name = endpoint.displayName ?: "Guest (${endpoint.clientIp})"
        scope.launch {
            registerOrResolveGuestSession(authPeerId, name, endpoint.clientIp)
        }
    }

    fun onExternalEndpointDisconnected(endpoint: ChatPeerEndpoint) {
        refreshP2pConnectedCount()
        onEndpointDisconnected(endpoint)
    }

    private fun onEndpointDisconnected(endpoint: ChatPeerEndpoint) {
        val peerId = endpoint.authenticatedPeerId ?: endpoint.peerId ?: return
        val stillConnected = allTransports().any { peerId in it.activePeerIds() }
        if (!stillConnected) {
            scope.launch {
                val now = System.currentTimeMillis()
                repository.markPeerPresence(peerId, isOnline = false, clientIp = endpoint.clientIp, nowMs = now)
                val notice = JSONObject()
                    .put("type", "presence_update")
                    .put("peerId", peerId)
                    .put("isOnline", false)
                    .put("lastActiveAtMs", now)
                allTransports().forEach { it.broadcast(notice) }
            }
        }
    }

    override fun onClientTextFrame(connection: LocalChatWebSocketServer.ClientConnection, text: String) {
        val json = runCatching { JSONObject(text) }.getOrNull()
        if (json == null) {
            connection.sendJson(JSONObject().put("type", "error").put("message", "Invalid JSON payload"))
            return
        }
        processIncomingFrame(connection, json)
    }

    fun handleExternalEndpointFrame(endpoint: ChatPeerEndpoint, json: JSONObject) {
        processIncomingFrame(endpoint, json)
    }

    private fun processIncomingFrame(endpoint: ChatPeerEndpoint, json: JSONObject) {
        val type = json.optString("type").trim()
        scope.launch {
            when (type) {
                "ping" -> {
                    endpoint.sendJson(
                        JSONObject()
                            .put("type", "pong")
                            .put("ts", json.optLong("ts", 0L))
                            .put("serverTimeMs", System.currentTimeMillis()),
                    )
                }

                "hello" -> handleHello(endpoint, json)
                P2pChatProtocol.TYPE_CHAT_SYNC_REQ -> handleChatSyncReq(endpoint, json)
                "send_message" -> handleGuestSendMessage(endpoint, json)
                "edit_message" -> handleEditMessage(endpoint, json)
                "delete_message" -> handleDeleteMessage(endpoint, json)
                "toggle_reaction" -> handleToggleReaction(endpoint, json)
                "pin_message" -> handlePinMessage(endpoint, json)
                "forward_messages" -> handleForwardMessages(endpoint, json)
                "set_auto_delete" -> handleSetAutoDelete(endpoint, json)
                "ack_delivered" -> handleAckDelivered(endpoint, json)
                "ack_read" -> handleAckRead(endpoint, json)
                "typing" -> handleGuestTyping(endpoint, json)
                "update_profile" -> handleUpdateProfile(endpoint, json)
                "attachment_viewed" -> {
                    val peerId = endpoint.authenticatedPeerId ?: endpoint.peerId ?: return@launch
                    val attId = json.optString("attachmentId").trim()
                    if (attId.isNotEmpty()) {
                        markAttachmentViewOnceViewed(attId, peerId)
                    }
                }
                "join_group" -> {
                    val peerId = endpoint.authenticatedPeerId ?: endpoint.peerId ?: return@launch
                    val inviteCode = json.optString("inviteCode").trim()
                    if (inviteCode.isNotEmpty()) {
                        val joined = joinGroupByInviteCode(
                            inviteCode = inviteCode,
                            peerId = peerId,
                            guestName = endpoint.displayName ?: "Guest",
                            clientIp = endpoint.clientIp,
                        )
                        endpoint.sendJson(
                            JSONObject()
                                .put("type", "join_group_result")
                                .put("ok", joined != null)
                                .put("conversationId", joined?.id ?: "")
                                .put("inviteCode", inviteCode),
                        )
                    }
                }
                else -> endpoint.sendJson(
                    JSONObject().put("type", "error").put("message", "Unsupported frame type: $type"),
                )
            }
        }
    }

    private suspend fun handleHello(
        connection: ChatPeerEndpoint,
        json: JSONObject,
    ) {
        val settings = settingsProvider()
        val lockedPeerId = connection.authenticatedPeerId?.let { ChatIds.sanitizePeerId(it) }?.takeIf { it.isNotEmpty() }
        val peerId = lockedPeerId ?: ChatIds.sanitizePeerId(json.optString("guestId")).ifBlank {
            "g_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        }
        val fallbackName = connection.displayName?.takeIf { it.isNotBlank() }
            ?: sessionManager.activeSessions.value
                .firstOrNull { it.clientIp == connection.clientIp }
                ?.displayName
            ?: "Guest (${connection.clientIp})"
        val guestName = ChatIds.sanitizeGuestName(json.optString("guestName"), fallback = fallbackName)

        if (lockedPeerId == null) {
            connection.peerId = peerId
        }
        connection.displayName = guestName

        val hostName = effectiveHostName()
        val conv = repository.ensureDirectConversationForGuest(
            peerId = peerId,
            guestName = guestName,
            clientIp = connection.clientIp,
            hostName = hostName,
        )
        val guestConversations = repository.getConversationsForGuest(peerId, hostIsOnline = true)

        connection.sendJson(
            JSONObject()
                .put("type", "welcome")
                .put("peerId", peerId)
                .put("guestName", guestName)
                .put("hostName", hostName)
                .put("interfaceMode", settings.interfaceMode.name)
                .put("primaryConversationId", conv.id)
                .put("serverTimeMs", System.currentTimeMillis())
                .put("conversations", JSONArray().apply {
                    guestConversations.forEach { put(conversationToJson(it, hostName = hostName, viewerPeerId = peerId)) }
                }),
        )

        val presencePayload = JSONObject()
            .put("type", "presence_update")
            .put("peerId", peerId)
            .put("guestName", guestName)
            .put("isOnline", true)
            .put("lastActiveAtMs", System.currentTimeMillis())
        allTransports().forEach { transport ->
            transport.broadcast(presencePayload, excludeConnectionId = connection.connectionId)
        }

        // Dispatch any Host messages queued as "send when online"
        val now = System.currentTimeMillis()
        for (c in guestConversations) {
            val queued = repository.dispatchSendWhenOnlineMessages(
                conversationId = c.id,
                nowMs = now,
                isHostViewingConversation = _activeHostConversationId.value == c.id,
            )
            for (msg in queued) {
                pushMessageNew(c.id, msg, excludeConnectionId = null)
            }
        }
    }

    private suspend fun handleChatSyncReq(
        connection: ChatPeerEndpoint,
        json: JSONObject,
    ) {
        val peerId = (connection.authenticatedPeerId ?: connection.peerId)
            ?.let { ChatIds.sanitizePeerId(it) }
            ?.takeIf { it.isNotEmpty() }
            ?: run {
                connection.sendJson(JSONObject().put("type", "error").put("message", "Send hello first"))
                return
            }

        val hostName = effectiveHostName()
        val guestConversations = repository.getConversationsForGuest(peerId, hostIsOnline = true)
        val sinceObj = json.optJSONObject("sinceByConversation")
        val limitPerConv = json.optInt("limitPerConversation", 200).coerceIn(10, 500)

        val conversationsArr = JSONArray()
        val participantsObj = JSONObject()
        val allMessages = mutableListOf<JSONObject>()

        for (conv in guestConversations) {
            if (!repository.canPeerAccessConversation(conv.id, peerId)) continue
            conversationsArr.put(conversationToJson(conv, hostName = hostName, viewerPeerId = peerId))
            val parts = repository.getParticipants(conv.id)
            participantsObj.put(conv.id, participantsToJson(parts))
            val sinceMs = sinceObj?.optLong(conv.id, 0L)?.coerceAtLeast(0L) ?: 0L
            val deltaMsgs = repository.getMessagesAfterForPeer(
                conversationId = conv.id,
                afterCreatedAtMs = sinceMs,
                viewerPeerId = peerId,
                limit = limitPerConv,
            )
            deltaMsgs.forEach { msg -> allMessages.add(messageToJson(msg)) }
        }

        val chunks = if (allMessages.isEmpty()) {
            listOf(emptyList<JSONObject>())
        } else {
            allMessages.chunked(P2pChatProtocol.MAX_SYNC_BATCH_MESSAGES)
        }
        chunks.forEachIndexed { idx, batch ->
            val msgArr = JSONArray()
            batch.forEach { msgArr.put(it) }
            val resp = P2pChatProtocol.buildSyncResponseChunk(
                conversations = if (idx == 0) conversationsArr else JSONArray(),
                participantsByConversation = if (idx == 0) participantsObj else JSONObject(),
                messages = msgArr,
                hostName = hostName,
                isFinal = idx == chunks.lastIndex,
                batchIndex = idx,
            )
            connection.sendJson(resp)
        }
    }

    private suspend fun handleGuestSendMessage(
        connection: ChatPeerEndpoint,
        json: JSONObject,
    ) {
        val peerId = (connection.authenticatedPeerId ?: connection.peerId) ?: run {
            connection.sendJson(JSONObject().put("type", "error").put("message", "Send hello first"))
            return
        }
        val convId = json.optString("conversationId").trim().ifBlank { ChatIds.directConversationId(peerId) }
        if (!repository.canPeerAccessConversation(convId, peerId)) {
            val clientMsgId = json.optString("clientMsgId").trim()
            if (clientMsgId.isNotEmpty()) {
                connection.sendJson(
                    JSONObject()
                        .put("type", "message_ack")
                        .put("conversationId", convId)
                        .put("clientMsgId", clientMsgId)
                        .put("status", "FAILED")
                        .put("error", "Unauthorized conversation"),
                )
            } else {
                connection.sendJson(JSONObject().put("type", "error").put("message", "Unauthorized conversation"))
            }
            return
        }

        val clientMsgId = json.optString("clientMsgId").trim()
        if (repository.isPeerMutedInConversation(convId, peerId)) {
            connection.sendJson(
                JSONObject()
                    .put("type", "message_ack")
                    .put("conversationId", convId)
                    .put("clientMsgId", clientMsgId)
                    .put("status", "FAILED")
                    .put("error", "You are muted in this group"),
            )
            return
        }

        val body = json.optString("body")
        val typeStr = json.optString("messageType", "TEXT").uppercase()
        val msgType = if (typeStr == ChatMessageType.STICKER.name) ChatMessageType.STICKER else ChatMessageType.TEXT
        val replyToMessageId = json.optString("replyToMessageId").trim().takeIf { it.isNotEmpty() }
        val topicName = json.optString("topicName").trim().takeIf { it.isNotEmpty() }
        val isSilent = json.optBoolean("isSilent", false)
        val rawScheduled = json.optLong("scheduledForMs", 0L).takeIf { it > System.currentTimeMillis() }
        val sendWhenOnline = json.optBoolean("sendWhenOnline", false)
        val guestName = connection.displayName ?: "Guest"
        val isHostViewing = _activeHostConversationId.value == convId

        val saved = repository.saveIncomingOrOutgoingTextMessage(
            conversationId = convId,
            clientMsgId = clientMsgId,
            senderId = peerId,
            senderName = guestName,
            senderRole = SenderRole.GUEST,
            rawBody = body,
            isHostViewingConversation = isHostViewing && isHostAppForeground,
            messageType = msgType,
            replyToMessageId = replyToMessageId,
            topicName = topicName,
            isSilent = isSilent,
            scheduledForMs = rawScheduled,
            sendWhenOnline = sendWhenOnline,
        )
        if (saved == null) {
            connection.sendJson(
                JSONObject()
                    .put("type", "message_ack")
                    .put("conversationId", convId)
                    .put("clientMsgId", clientMsgId)
                    .put("status", "FAILED")
                    .put("error", "Message cannot be empty or over limit"),
            )
            return
        }

        connection.sendJson(
            JSONObject()
                .put("type", "message_ack")
                .put("conversationId", convId)
                .put("clientMsgId", saved.message.clientMsgId)
                .put("messageId", saved.message.id)
                .put("status", saved.message.status.name)
                .put("createdAtMs", saved.message.createdAtMs)
                .put("expiresAtMs", saved.message.expiresAtMs ?: 0L),
        )

        if (!saved.isDuplicate && saved.message.status != ChatMessageStatus.SCHEDULED) {
            pushMessageNew(convId, saved.message, excludeConnectionId = connection.connectionId)
            if (isHostViewing && isHostAppForeground) {
                markConversationReadByHost(convId)
            } else {
                notifyHostIfNeeded(convId, saved.message)
            }
        }
    }

    private suspend fun handleEditMessage(
        connection: ChatPeerEndpoint,
        json: JSONObject,
    ) {
        val peerId = connection.authenticatedPeerId ?: connection.peerId ?: return
        val messageId = json.optString("messageId").trim()
        val body = json.optString("body")
        if (messageId.isBlank()) return
        val existing = repository.getMessageById(messageId) ?: return
        if (!repository.canPeerAccessConversation(existing.conversationId, peerId)) return
        editMessage(messageId, peerId, body)
    }

    private suspend fun handleDeleteMessage(
        connection: ChatPeerEndpoint,
        json: JSONObject,
    ) {
        val peerId = connection.authenticatedPeerId ?: connection.peerId ?: return
        val messageId = json.optString("messageId").trim()
        val mode = json.optString("mode", "self").lowercase()
        if (messageId.isBlank()) return
        val existing = repository.getMessageById(messageId) ?: return
        if (!repository.canPeerAccessConversation(existing.conversationId, peerId)) return
        if (mode == "everyone") {
            deleteMessageForEveryone(messageId, peerId)
        } else {
            deleteMessageForSelf(messageId, peerId)
        }
    }

    private suspend fun handleToggleReaction(
        connection: ChatPeerEndpoint,
        json: JSONObject,
    ) {
        val peerId = connection.authenticatedPeerId ?: connection.peerId ?: return
        val messageId = json.optString("messageId").trim()
        val emoji = json.optString("emoji").trim()
        if (messageId.isBlank() || emoji.isBlank()) return
        val existing = repository.getMessageById(messageId) ?: return
        if (!repository.canPeerAccessConversation(existing.conversationId, peerId)) return
        toggleReaction(messageId, peerId, connection.displayName ?: "Guest", emoji)
    }

    private suspend fun handlePinMessage(
        connection: ChatPeerEndpoint,
        json: JSONObject,
    ) {
        val peerId = connection.authenticatedPeerId ?: connection.peerId ?: return
        val messageId = json.optString("messageId").trim()
        if (messageId.isBlank()) return
        val existing = repository.getMessageById(messageId) ?: return
        if (!repository.canPeerAccessConversation(existing.conversationId, peerId)) return
        val desired = if (json.has("isPinned")) json.optBoolean("isPinned") else null
        togglePinMessage(messageId, desired)
    }

    private suspend fun handleForwardMessages(
        connection: ChatPeerEndpoint,
        json: JSONObject,
    ) {
        val peerId = connection.authenticatedPeerId ?: connection.peerId ?: return
        val targetConvId = json.optString("targetConversationId").trim()
        if (targetConvId.isBlank() || !repository.canPeerAccessConversation(targetConvId, peerId)) return
        if (repository.isPeerMutedInConversation(targetConvId, peerId)) return
        val arr = json.optJSONArray("messageIds") ?: return
        val ids = buildList {
            for (i in 0 until arr.length()) {
                val id = arr.optString(i).trim()
                if (id.isNotEmpty()) {
                    val m = repository.getMessageById(id)
                    if (m != null && repository.canPeerAccessConversation(m.conversationId, peerId)) {
                        add(id)
                    }
                }
            }
        }
        if (ids.isEmpty()) return
        forwardMessages(
            sourceMessageIds = ids,
            targetConversationId = targetConvId,
            senderId = peerId,
            senderName = connection.displayName ?: "Guest",
            senderRole = SenderRole.GUEST,
        )
    }

    private suspend fun handleSetAutoDelete(
        connection: ChatPeerEndpoint,
        json: JSONObject,
    ) {
        val peerId = connection.authenticatedPeerId ?: connection.peerId ?: return
        val convId = json.optString("conversationId").trim()
        if (convId.isBlank() || !repository.canPeerAccessConversation(convId, peerId)) return
        val seconds = json.optInt("autoDeleteSeconds", 0).coerceAtLeast(0)
        setConversationAutoDelete(convId, seconds)
    }

    private suspend fun handleAckDelivered(
        connection: ChatPeerEndpoint,
        json: JSONObject,
    ) {
        val peerId = connection.authenticatedPeerId ?: connection.peerId ?: return
        val convId = json.optString("conversationId").trim()
        if (convId.isBlank() || !repository.canPeerAccessConversation(convId, peerId)) return
        val arr = json.optJSONArray("messageIds") ?: return
        val ids = buildList {
            for (i in 0 until arr.length()) {
                val id = arr.optString(i).trim()
                if (id.isNotEmpty()) add(id)
            }
        }
        if (ids.isEmpty()) return
        val now = System.currentTimeMillis()
        val updated = repository.markMessagesDelivered(convId, ids, now)
        if (updated.isNotEmpty()) {
            pushToConversationPeers(
                convId,
                JSONObject()
                    .put("type", "message_status")
                    .put("conversationId", convId)
                    .put("status", "DELIVERED")
                    .put("messageIds", JSONArray(updated))
                    .put("timestampMs", now),
                excludeConnectionId = connection.connectionId,
            )
        }
    }

    private suspend fun handleAckRead(
        connection: ChatPeerEndpoint,
        json: JSONObject,
    ) {
        val peerId = connection.authenticatedPeerId ?: connection.peerId ?: return
        val convId = json.optString("conversationId").trim()
        if (convId.isBlank() || !repository.canPeerAccessConversation(convId, peerId)) return
        val upToMs = json.optLong("upToCreatedAtMs", System.currentTimeMillis())
        markConversationReadByGuest(convId, peerId, upToMs)
    }

    private suspend fun handleGuestTyping(
        connection: ChatPeerEndpoint,
        json: JSONObject,
    ) {
        val peerId = connection.authenticatedPeerId ?: connection.peerId ?: return
        val convId = json.optString("conversationId").trim()
        if (convId.isBlank() || !repository.canPeerAccessConversation(convId, peerId)) return
        val isTyping = json.optBoolean("isTyping", false)
        val peerName = connection.displayName ?: "Guest"

        typingExpiryJobs.remove(convId)?.cancel()
        if (isTyping) {
            _typingPeers.value = _typingPeers.value + (convId to peerName)
            typingExpiryJobs[convId] = scope.launch {
                delay(4000L)
                _typingPeers.value = _typingPeers.value - convId
            }
        } else {
            _typingPeers.value = _typingPeers.value - convId
        }

        pushToConversationPeers(
            convId,
            JSONObject()
                .put("type", "typing")
                .put("conversationId", convId)
                .put("peerId", peerId)
                .put("peerName", peerName)
                .put("isTyping", isTyping),
            excludeConnectionId = connection.connectionId,
        )
    }

    private suspend fun handleUpdateProfile(
        connection: ChatPeerEndpoint,
        json: JSONObject,
    ) {
        val peerId = connection.authenticatedPeerId ?: connection.peerId ?: return
        val guestName = ChatIds.sanitizeGuestName(json.optString("guestName"), fallback = connection.displayName ?: "Guest")
        connection.displayName = guestName
        val updated = repository.updateGuestProfile(peerId, guestName)
        connection.sendJson(
            JSONObject()
                .put("type", "profile_updated")
                .put("peerId", peerId)
                .put("guestName", guestName)
                .put("conversationId", updated?.id ?: ChatIds.directConversationId(peerId)),
        )
    }

    private suspend fun pushMessageNew(
        conversationId: String,
        message: ChatMessage,
        excludeConnectionId: String?,
    ) {
        val payload = JSONObject()
            .put("type", "message_new")
            .put("conversationId", conversationId)
            .put("message", messageToJson(message))
        pushToConversationPeers(conversationId, payload, excludeConnectionId = excludeConnectionId)
    }

    private suspend fun pushToConversationPeers(
        conversationId: String,
        payload: JSONObject,
        excludeConnectionId: String?,
    ) {
        val transports = allTransports()
        if (transports.isEmpty()) return
        val peerIds = repository.getConversationPeerIds(conversationId)
        for (peerId in peerIds) {
            if (peerId == ChatIds.HOST_PEER_ID) continue
            transports.forEach { it.sendToPeer(peerId, payload, excludeConnectionId = excludeConnectionId) }
        }
    }

    private suspend fun pushConversationUpdated(conv: ChatConversation) {
        val transports = allTransports()
        if (transports.isEmpty()) return
        val hostName = effectiveHostName()
        val peerIds = repository.getConversationPeerIds(conv.id)
        for (peerId in peerIds) {
            if (peerId == ChatIds.HOST_PEER_ID) continue
            val payload = JSONObject()
                .put("type", "conversation_updated")
                .put("conversation", conversationToJson(conv, hostName = hostName, viewerPeerId = peerId))
            transports.forEach { it.sendToPeer(peerId, payload) }
        }
    }

    private suspend fun pushGroupParticipantsUpdated(
        conv: ChatConversation,
        participants: List<ChatParticipant>,
    ) {
        val transports = allTransports()
        if (transports.isEmpty()) return
        val hostName = effectiveHostName()
        val pJson = participantsToJson(participants)
        for (p in participants) {
            if (p.peerId == ChatIds.HOST_PEER_ID || p.isBlocked) continue
            val payload = JSONObject()
                .put("type", "group_participants_updated")
                .put("conversationId", conv.id)
                .put("conversation", conversationToJson(conv, hostName = hostName, viewerPeerId = p.peerId))
                .put("participants", pJson)
            transports.forEach { it.sendToPeer(p.peerId, payload) }
        }
    }

    fun participantsToJson(participants: List<ChatParticipant>): JSONArray {
        return JSONArray().apply {
            participants.filter { !it.isBlocked }.forEach { p ->
                put(
                    JSONObject()
                        .put("peerId", p.peerId)
                        .put("displayName", p.displayName)
                        .put("role", p.role.name)
                        .put("avatarColorIndex", p.avatarColorIndex)
                        .put("isOnline", p.isOnline)
                        .put("isMuted", p.isMuted)
                        .put("lastActiveAtMs", p.lastActiveAtMs),
                )
            }
        }
    }

    fun conversationToJson(
        conv: ChatConversation,
        hostName: String,
        viewerPeerId: String?,
    ): JSONObject {
        val displayTitle = if (
            conv.type == ConversationType.DIRECT &&
            viewerPeerId != null &&
            viewerPeerId != ChatIds.HOST_PEER_ID &&
            conv.peerId == viewerPeerId
        ) {
            hostName.ifBlank { "Host" }
        } else {
            conv.effectiveTitle
        }
        return JSONObject()
            .put("id", conv.id)
            .put("type", conv.type.name)
            .put("title", displayTitle)
            .put("peerId", conv.peerId ?: "")
            .put("avatarColorIndex", conv.avatarColorIndex)
            .put("avatarEmoji", conv.avatarEmoji ?: "")
            .put("description", conv.description)
            .put("inviteCode", conv.inviteCode ?: "")
            .put("lastMessagePreview", conv.lastMessagePreview)
            .put("lastMessageAtMs", conv.lastMessageAtMs)
            .put("unreadCount", conv.unreadCount)
            .put("markedUnread", conv.markedUnread)
            .put("isPinned", conv.isPinned)
            .put("isArchived", conv.isArchived)
            .put("isMuted", conv.isMuted)
            .put("isOnline", conv.isOnline)
            .put("lastActiveAtMs", conv.lastActiveAtMs)
            .put("autoDeleteSeconds", conv.autoDeleteSeconds)
    }

    fun messageToJson(msg: ChatMessage): JSONObject {
        val atts = JSONArray().apply {
            msg.attachments.forEach { att ->
                put(
                    JSONObject()
                        .put("id", att.id)
                        .put("messageId", att.messageId)
                        .put("fileName", att.fileName)
                        .put("mimeType", att.mimeType)
                        .put("sizeBytes", att.sizeBytes)
                        .put("durationMs", att.durationMs)
                        .put("caption", att.caption)
                        .put("isViewOnce", att.isViewOnce)
                        .put("viewedByPeer", att.viewedByPeer)
                        .put("url", "/api/chat/attachments/${att.id}"),
                )
            }
        }
        return JSONObject()
            .put("id", msg.id)
            .put("clientMsgId", msg.clientMsgId)
            .put("conversationId", msg.conversationId)
            .put("senderId", msg.senderId)
            .put("senderName", msg.senderName)
            .put("senderRole", msg.senderRole.name)
            .put("messageType", msg.messageType.name)
            .put("body", msg.body)
            .put("status", msg.status.name)
            .put("replyToMessageId", msg.replyToMessageId ?: "")
            .put("replyPreviewText", msg.replyPreviewText ?: "")
            .put("replySenderName", msg.replySenderName ?: "")
            .put("forwardedFromName", msg.forwardedFromName ?: "")
            .put("topicName", msg.topicName ?: "")
            .put("createdAtMs", msg.createdAtMs)
            .put("deliveredAtMs", msg.deliveredAtMs ?: 0L)
            .put("readAtMs", msg.readAtMs ?: 0L)
            .put("editedAtMs", msg.editedAtMs ?: 0L)
            .put("scheduledForMs", msg.scheduledForMs ?: 0L)
            .put("expiresAtMs", msg.expiresAtMs ?: 0L)
            .put("isEdited", msg.isEdited)
            .put("isDeleted", msg.isDeleted)
            .put("isPinned", msg.isPinned)
            .put("isSilent", msg.isSilent)
            .put("sendWhenOnline", msg.sendWhenOnline)
            .put("reactions", reactionsToJson(msg.reactions))
            .put("attachments", atts)
    }

    private fun reactionsToJson(reactions: List<ChatReaction>): JSONArray {
        return JSONArray().apply {
            reactions.forEach { rx ->
                put(
                    JSONObject()
                        .put("id", rx.id)
                        .put("actorId", rx.actorId)
                        .put("actorName", rx.actorName)
                        .put("emoji", rx.emoji)
                        .put("createdAtMs", rx.createdAtMs),
                )
            }
        }
    }
}

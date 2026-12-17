package com.example.chat

import com.example.chat.model.ChatAttachment
import com.example.chat.model.ChatConversation
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatMessageStatus
import com.example.chat.model.ChatMessageType
import com.example.chat.model.ChatParticipant
import com.example.chat.model.ChatPreferences
import com.example.chat.model.SenderRole
import com.example.chat.storage.ChatMediaStorage
import com.example.domain.model.AppSettings
import com.example.p2p.P2pChatProtocol
import com.example.p2p.P2pGuestClient
import com.example.p2p.P2pGuestConnectionStatus
import com.example.p2p.P2pGuestTransferManager
import com.example.p2p.P2pProtocol
import com.example.p2p.P2pTransferItem
import com.example.p2p.P2pTransferTracker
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class P2pGuestChatManager(
    val localGuestPeerId: String,
    private val repository: ChatRepository,
    private val mediaStorage: ChatMediaStorage,
    private val guestClient: P2pGuestClient,
    private val guestTransferManager: P2pGuestTransferManager,
    transferTracker: P2pTransferTracker,
    private val settingsProvider: () -> AppSettings,
    private val preferencesProvider: () -> ChatPreferences,
    private val notificationHelper: ChatNotificationHelper? = null,
) : P2pGuestTransferManager.ChatMediaTransferCallbacks {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var isAppForeground: Boolean = false

    @Volatile
    private var wasConnected: Boolean = false

    val conversations: StateFlow<List<ChatConversation>> = repository.observeConversationsForViewer(
        viewerPeerId = localGuestPeerId,
        excludedLocalGuestPeerId = null,
    ).stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList(),
    )

    val attachmentTransfers: StateFlow<Map<String, P2pTransferItem>> = transferTracker.transfers
        .map { list ->
            val map = LinkedHashMap<String, P2pTransferItem>()
            for (item in list) {
                item.chatAttachmentId?.takeIf { it.isNotBlank() }?.let { attId ->
                    map.putIfAbsent(attId, item)
                }
                item.chatClientMsgId?.takeIf { it.isNotBlank() }?.let { clientId ->
                    map.putIfAbsent(clientId, item)
                }
            }
            map
        }.stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = emptyMap(),
        )

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _typingPeers = MutableStateFlow<Map<String, String>>(emptyMap())
    val typingPeers: StateFlow<Map<String, String>> = _typingPeers.asStateFlow()

    private val _hostName = MutableStateFlow("Host")
    val hostName: StateFlow<String> = _hostName.asStateFlow()

    private val _isHostConnected = MutableStateFlow(false)
    val isHostConnected: StateFlow<Boolean> = _isHostConnected.asStateFlow()

    private val typingExpiryJobs = ConcurrentHashMap<String, Job>()

    init {
        guestTransferManager.configureChatMedia(mediaStorage, this)
        scope.launch {
            guestClient.connectionInfo.collect { info ->
                val connected = info.status == P2pGuestConnectionStatus.CONNECTED
                _isHostConnected.value = connected
                if (connected && !wasConnected) {
                    wasConnected = true
                    info.hostName?.takeIf { it.isNotBlank() }?.let { _hostName.value = it }
                    sendHello()
                } else if (!connected && wasConnected) {
                    wasConnected = false
                    _typingPeers.value = emptyMap()
                    typingExpiryJobs.values.forEach { it.cancel() }
                    typingExpiryJobs.clear()
                    repository.setHostPresenceForPeer(localGuestPeerId, isOnline = false)
                }
            }
        }
    }

    fun setAppForeground(foreground: Boolean) {
        isAppForeground = foreground
        if (foreground) {
            _activeConversationId.value?.let { convId ->
                notificationHelper?.cancelConversationNotification(convId)
            }
        }
    }

    fun setActiveConversation(conversationId: String?) {
        _activeConversationId.value = conversationId
        if (!conversationId.isNullOrBlank()) {
            notificationHelper?.cancelConversationNotification(conversationId)
            scope.launch {
                markConversationRead(conversationId)
            }
        }
    }

    fun observeMessages(conversationId: String, limit: Int): Flow<List<ChatMessage>> {
        return repository.observeRecentMessages(
            conversationId = conversationId,
            limit = limit,
            viewerPeerId = localGuestPeerId,
        )
    }

    suspend fun searchMessages(conversationId: String, query: String): List<ChatMessage> {
        return repository.searchMessages(conversationId, query, viewerPeerId = localGuestPeerId)
    }

    suspend fun getPinnedMessages(conversationId: String): List<ChatMessage> {
        return repository.getPinnedMessages(conversationId, viewerPeerId = localGuestPeerId)
    }

    fun observeParticipants(conversationId: String): Flow<List<ChatParticipant>> {
        return repository.observeParticipants(conversationId)
    }

    fun handleControlFrame(type: String, payload: JSONObject) {
        if (type != P2pProtocol.TYPE_CHAT_ENVELOPE) return
        val envelope = P2pChatProtocol.unwrapEnvelope(payload) ?: return
        val msgType = envelope.optString("type", "").trim()
        scope.launch {
            when (msgType) {
                "welcome" -> handleWelcome(envelope)
                P2pChatProtocol.TYPE_CHAT_SYNC_RESP -> handleSyncResponse(envelope)
                "conversation_created", "conversation_updated" -> handleConversationUpsert(envelope)
                "group_participants_updated" -> handleGroupParticipantsUpdated(envelope)
                "group_removed" -> handleGroupRemoved(envelope)
                "message_new" -> handleMessageNew(envelope)
                "message_ack" -> handleMessageAck(envelope)
                "message_edited" -> handleMessageEdited(envelope)
                "message_deleted" -> handleMessageDeleted(envelope)
                "message_hidden" -> handleMessageHidden(envelope)
                "message_pinned" -> handleMessagePinned(envelope)
                "message_reactions" -> handleMessageReactions(envelope)
                "message_status" -> handleMessageStatus(envelope)
                "message_expired" -> handleMessageExpired(envelope)
                "attachment_viewed" -> handleAttachmentViewed(envelope)
                "typing" -> handleTyping(envelope)
                "presence_update" -> handlePresenceUpdate(envelope)
                "profile_updated" -> handleProfileUpdated(envelope)
            }
        }
    }

    private fun sendEnvelope(envelope: JSONObject): Boolean {
        return guestClient.sendControlFrame(
            P2pProtocol.TYPE_CHAT_ENVELOPE,
            P2pChatProtocol.wrapEnvelope(envelope),
        )
    }

    private fun effectiveGuestName(): String {
        return settingsProvider().deviceName.ifBlank { AppSettings.defaultDeviceName() }
    }

    private fun sendHello() {
        sendEnvelope(
            JSONObject()
                .put("type", "hello")
                .put("guestId", localGuestPeerId)
                .put("guestName", effectiveGuestName()),
        )
    }

    private suspend fun handleWelcome(envelope: JSONObject) {
        val hName = envelope.optString("hostName", "").trim().ifBlank { "Host" }
        _hostName.value = hName
        val hostIp = guestClient.connectionInfo.value.hostIp
        val parsedConvs = P2pChatProtocol.parseConversations(envelope.optJSONArray("conversations"), hostIp)
        if (parsedConvs.isNotEmpty()) {
            repository.upsertSyncedConversations(parsedConvs, emptyMap())
        }
        repository.updateHostDisplayNameInGuestChats(localGuestPeerId, hName)
        repository.setHostPresenceForPeer(localGuestPeerId, isOnline = true)

        val watermarks = repository.getSyncWatermarkMap(localGuestPeerId)
        sendEnvelope(P2pChatProtocol.buildSyncRequest(watermarks))
    }

    private suspend fun handleSyncResponse(envelope: JSONObject) {
        val hName = envelope.optString("hostName", "").trim()
        if (hName.isNotEmpty()) {
            _hostName.value = hName
        }
        val hostIp = guestClient.connectionInfo.value.hostIp
        val parsedConvs = P2pChatProtocol.parseConversations(envelope.optJSONArray("conversations"), hostIp)
        val participantsMap = P2pChatProtocol.parseParticipantsMap(envelope.optJSONObject("participantsByConversation"))
        if (parsedConvs.isNotEmpty() || participantsMap.isNotEmpty()) {
            repository.upsertSyncedConversations(parsedConvs, participantsMap)
        }
        if (hName.isNotEmpty()) {
            repository.updateHostDisplayNameInGuestChats(localGuestPeerId, hName)
        }
        repository.setHostPresenceForPeer(localGuestPeerId, isOnline = true)

        val parsedMsgs = P2pChatProtocol.parseMessages(envelope.optJSONArray("messages"))
        val deliveredByConv = LinkedHashMap<String, MutableList<String>>()
        val unreadActiveConvs = LinkedHashSet<String>()

        for (msg in parsedMsgs) {
            val isViewing = isViewingConversation(msg.conversationId)
            val saved = repository.upsertSyncedRemoteMessage(
                message = msg,
                localViewerPeerId = localGuestPeerId,
                isViewingConversation = isViewing,
                incrementUnreadIfNew = true,
            ) ?: continue

            if (msg.senderId != localGuestPeerId && msg.senderRole != SenderRole.SYSTEM) {
                if (msg.status == ChatMessageStatus.SENT) {
                    deliveredByConv.getOrPut(msg.conversationId) { mutableListOf() }.add(msg.id)
                }
                if (isViewing) {
                    unreadActiveConvs.add(msg.conversationId)
                } else if (saved.isNewMessage) {
                    notifyGuestIfNeeded(saved.message)
                }
            }
            maybeAutoDownloadAttachments(saved.message)
        }

        deliveredByConv.forEach { (convId, ids) ->
            sendEnvelope(
                JSONObject()
                    .put("type", "ack_delivered")
                    .put("conversationId", convId)
                    .put("messageIds", JSONArray(ids)),
            )
        }
        unreadActiveConvs.forEach { convId ->
            markConversationRead(convId)
        }

        if (envelope.optBoolean("isFinal", true)) {
            flushPendingOutgoingMessages()
        }
    }

    private suspend fun handleConversationUpsert(envelope: JSONObject) {
        val convObj = envelope.optJSONObject("conversation") ?: return
        val hostIp = guestClient.connectionInfo.value.hostIp
        val conv = P2pChatProtocol.parseConversation(convObj, hostIp) ?: return
        val parts = P2pChatProtocol.parseParticipants(conv.id, envelope.optJSONArray("participants"))
        val map = if (parts.isNotEmpty()) mapOf(conv.id to parts) else emptyMap()
        repository.upsertSyncedConversations(listOf(conv), map)
    }

    private suspend fun handleGroupParticipantsUpdated(envelope: JSONObject) {
        val convId = envelope.optString("conversationId", "").trim()
        val hostIp = guestClient.connectionInfo.value.hostIp
        val conv = envelope.optJSONObject("conversation")?.let { P2pChatProtocol.parseConversation(it, hostIp) }
        val targetId = conv?.id ?: convId
        if (targetId.isBlank()) return
        val parts = P2pChatProtocol.parseParticipants(targetId, envelope.optJSONArray("participants"))
        if (conv != null) {
            repository.upsertSyncedConversations(listOf(conv), mapOf(targetId to parts))
        } else if (parts.isNotEmpty()) {
            repository.applyRemoteGroupParticipants(targetId, parts)
        }
    }

    private suspend fun handleGroupRemoved(envelope: JSONObject) {
        val convId = envelope.optString("conversationId", "").trim()
        if (convId.isBlank()) return
        if (_activeConversationId.value == convId) {
            _activeConversationId.value = null
        }
        notificationHelper?.cancelConversationNotification(convId)
        repository.deleteConversation(convId)
    }

    private suspend fun handleMessageNew(envelope: JSONObject) {
        val msgObj = envelope.optJSONObject("message") ?: return
        val msg = P2pChatProtocol.parseMessage(msgObj) ?: return
        val isViewing = isViewingConversation(msg.conversationId)
        val saved = repository.upsertSyncedRemoteMessage(
            message = msg,
            localViewerPeerId = localGuestPeerId,
            isViewingConversation = isViewing,
            incrementUnreadIfNew = true,
        ) ?: return

        if (msg.senderId != localGuestPeerId && msg.senderRole != SenderRole.SYSTEM) {
            sendEnvelope(
                JSONObject()
                    .put("type", "ack_delivered")
                    .put("conversationId", msg.conversationId)
                    .put("messageIds", JSONArray(listOf(msg.id))),
            )
            if (isViewing) {
                markConversationRead(msg.conversationId)
            } else if (saved.isNewMessage) {
                notifyGuestIfNeeded(saved.message)
            }
        }
        maybeAutoDownloadAttachments(saved.message)
    }

    private suspend fun handleMessageAck(envelope: JSONObject) {
        val convId = envelope.optString("conversationId", "").trim()
        val clientMsgId = envelope.optString("clientMsgId", "").trim()
        val statusStr = envelope.optString("status", "SENT").uppercase()
        val status = ChatMessageStatus.entries.firstOrNull { it.name == statusStr } ?: ChatMessageStatus.SENT
        if (clientMsgId.isEmpty()) return

        if (status == ChatMessageStatus.FAILED) {
            if (convId.isNotEmpty()) {
                val msg = repository.getMessagesPage(convId, null, 40, localGuestPeerId)
                    .firstOrNull { it.clientMsgId == clientMsgId }
                if (msg != null) {
                    repository.setMessageStatus(msg.id, ChatMessageStatus.FAILED)
                }
            }
            return
        }

        val serverMsgId = envelope.optString("messageId", "").trim()
        val createdAtMs = envelope.optLong("createdAtMs", System.currentTimeMillis())
        val expiresAtMs = envelope.optLong("expiresAtMs", 0L).takeIf { it > 0L }
        if (convId.isNotEmpty() && serverMsgId.isNotEmpty()) {
            repository.reconcileClientMessage(
                conversationId = convId,
                clientMsgId = clientMsgId,
                serverMsgId = serverMsgId,
                status = status,
                createdAtMs = createdAtMs,
                expiresAtMs = expiresAtMs,
            )
        }
    }

    private suspend fun handleMessageEdited(envelope: JSONObject) {
        val msgObj = envelope.optJSONObject("message") ?: return
        val msg = P2pChatProtocol.parseMessage(msgObj) ?: return
        repository.applyRemoteMessageEdited(msg.id, msg.body, msg.editedAtMs ?: System.currentTimeMillis())
    }

    private suspend fun handleMessageDeleted(envelope: JSONObject) {
        val messageId = envelope.optString("messageId", "").trim()
            .ifEmpty { envelope.optJSONObject("message")?.optString("id", "")?.trim().orEmpty() }
        if (messageId.isNotEmpty()) {
            repository.applyRemoteMessageDeletedForEveryone(messageId)
        }
    }

    private suspend fun handleMessageHidden(envelope: JSONObject) {
        val messageId = envelope.optString("messageId", "").trim()
        if (messageId.isNotEmpty()) {
            repository.applyRemoteMessageHidden(messageId, localGuestPeerId)
        }
    }

    private suspend fun handleMessagePinned(envelope: JSONObject) {
        val messageId = envelope.optString("messageId", "").trim()
        val isPinned = envelope.optBoolean("isPinned", false)
        if (messageId.isNotEmpty()) {
            repository.applyRemoteMessagePinned(messageId, isPinned)
        }
    }

    private suspend fun handleMessageReactions(envelope: JSONObject) {
        val convId = envelope.optString("conversationId", "").trim()
        val messageId = envelope.optString("messageId", "").trim()
        if (convId.isEmpty() || messageId.isEmpty()) return
        val reactions = P2pChatProtocol.parseReactions(messageId, envelope.optJSONArray("reactions"))
        repository.applyRemoteReactions(messageId, convId, reactions)
    }

    private suspend fun handleMessageStatus(envelope: JSONObject) {
        val convId = envelope.optString("conversationId", "").trim()
        val statusStr = envelope.optString("status", "").uppercase()
        val status = ChatMessageStatus.entries.firstOrNull { it.name == statusStr } ?: return
        val ts = envelope.optLong("timestampMs", System.currentTimeMillis())
        val arr = envelope.optJSONArray("messageIds") ?: return
        val ids = buildList {
            for (i in 0 until arr.length()) {
                val id = arr.optString(i).trim()
                if (id.isNotEmpty()) add(id)
            }
        }
        if (convId.isNotEmpty() && ids.isNotEmpty()) {
            repository.applyRemoteMessageStatus(convId, status, ids, ts)
        }
    }

    private suspend fun handleMessageExpired(envelope: JSONObject) {
        val messageId = envelope.optString("messageId", "").trim()
        if (messageId.isNotEmpty()) {
            repository.applyRemoteMessageExpired(messageId)
        }
    }

    private suspend fun handleAttachmentViewed(envelope: JSONObject) {
        val attachmentId = envelope.optString("attachmentId", "").trim()
        if (attachmentId.isNotEmpty()) {
            repository.applyRemoteAttachmentViewed(attachmentId)
        }
    }

    private fun handleTyping(envelope: JSONObject) {
        val convId = envelope.optString("conversationId", "").trim()
        val peerId = envelope.optString("peerId", "").trim()
        if (convId.isEmpty() || peerId == localGuestPeerId) return
        val peerName = envelope.optString("peerName", "").trim().ifBlank { _hostName.value }
        val isTyping = envelope.optBoolean("isTyping", false)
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
    }

    private suspend fun handlePresenceUpdate(envelope: JSONObject) {
        val peerId = envelope.optString("peerId", "").trim()
        val isOnline = envelope.optBoolean("isOnline", false)
        val ts = envelope.optLong("lastActiveAtMs", System.currentTimeMillis())
        if (peerId.isNotEmpty()) {
            repository.markPeerPresence(peerId, isOnline = isOnline, nowMs = ts)
        }
    }

    private suspend fun handleProfileUpdated(envelope: JSONObject) {
        val peerId = envelope.optString("peerId", "").trim()
        val guestName = envelope.optString("guestName", "").trim()
        if (peerId.isNotEmpty() && guestName.isNotEmpty()) {
            repository.updateGuestProfile(peerId, guestName)
        }
    }

    private suspend fun flushPendingOutgoingMessages() {
        if (!_isHostConnected.value) return
        val pending = repository.getUnsentOutgoingMessagesForSender(localGuestPeerId)
        for (msg in pending) {
            if (!_isHostConnected.value) break
            val att = msg.primaryAttachment
            if (att != null && att.localFilePath.isNotBlank() && File(att.localFilePath).isFile) {
                repository.setMessageStatus(msg.id, ChatMessageStatus.SENDING)
                guestTransferManager.enqueueChatMediaUpload(
                    conversationId = msg.conversationId,
                    clientMsgId = msg.clientMsgId,
                    localAttachmentId = att.id,
                    messageTypeName = msg.messageType.name,
                    fileName = att.fileName,
                    mimeType = att.mimeType,
                    sizeBytes = att.sizeBytes,
                    sourceLocalFile = File(att.localFilePath),
                    caption = att.caption,
                    durationMs = att.durationMs,
                    isViewOnce = att.isViewOnce,
                    replyToMessageId = msg.replyToMessageId,
                    topicName = msg.topicName,
                    isSilent = msg.isSilent,
                )
            } else if (msg.body.isNotBlank()) {
                repository.setMessageStatus(msg.id, ChatMessageStatus.SENDING)
                val sent = sendTextEnvelope(
                    conversationId = msg.conversationId,
                    clientMsgId = msg.clientMsgId,
                    body = msg.body,
                    messageType = msg.messageType,
                    replyToMessageId = msg.replyToMessageId,
                    topicName = msg.topicName,
                    isSilent = msg.isSilent,
                )
                if (!sent) {
                    repository.setMessageStatus(msg.id, ChatMessageStatus.FAILED)
                }
            }
        }
    }

    private fun maybeAutoDownloadAttachments(msg: ChatMessage) {
        if (msg.isDeleted || !_isHostConnected.value) return
        for (att in msg.attachments) {
            if (att.isViewOnce && att.viewedByPeer) continue
            val local = att.localFilePath.takeIf { it.isNotBlank() }?.let { File(it) }
            if (local == null || !local.exists()) {
                guestTransferManager.enqueueChatMediaDownload(
                    conversationId = msg.conversationId,
                    attachmentId = att.id,
                    fileName = att.fileName,
                    mimeType = att.mimeType,
                    sizeBytes = att.sizeBytes,
                )
            }
        }
    }

    private fun isViewingConversation(conversationId: String): Boolean {
        return isAppForeground && _activeConversationId.value == conversationId
    }

    private suspend fun notifyGuestIfNeeded(message: ChatMessage) {
        if (message.senderId == localGuestPeerId || message.senderRole == SenderRole.SYSTEM) return
        val helper = notificationHelper ?: return
        val conv = repository.getConversation(message.conversationId, viewerPeerId = localGuestPeerId) ?: return
        helper.notifyIncomingMessage(
            conversation = conv,
            message = message,
            preferences = preferencesProvider(),
            isHostViewingConversation = _activeConversationId.value == message.conversationId,
            isAppForeground = isAppForeground,
        )
    }

    // -------------------------------------------------------------------------
    // Public Chat Actions for Guest UI
    // -------------------------------------------------------------------------

    suspend fun sendTextMessage(
        conversationId: String,
        rawBody: String,
        messageType: ChatMessageType = ChatMessageType.TEXT,
        replyToMessageId: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
    ): ChatMessage? {
        val clientMsgId = UUID.randomUUID().toString()
        val connected = _isHostConnected.value
        val optimistic = repository.createGuestOptimisticTextMessage(
            conversationId = conversationId,
            clientMsgId = clientMsgId,
            senderId = localGuestPeerId,
            senderName = effectiveGuestName(),
            rawBody = rawBody,
            messageType = messageType,
            replyToMessageId = replyToMessageId,
            topicName = topicName,
            isSilent = isSilent,
            status = if (connected) ChatMessageStatus.SENDING else ChatMessageStatus.FAILED,
        ) ?: return null

        if (connected) {
            val ok = sendTextEnvelope(
                conversationId = conversationId,
                clientMsgId = clientMsgId,
                body = optimistic.body,
                messageType = messageType,
                replyToMessageId = replyToMessageId,
                topicName = topicName,
                isSilent = isSilent,
            )
            if (!ok) {
                repository.setMessageStatus(optimistic.id, ChatMessageStatus.FAILED)
            }
        }
        return optimistic
    }

    private fun sendTextEnvelope(
        conversationId: String,
        clientMsgId: String,
        body: String,
        messageType: ChatMessageType,
        replyToMessageId: String?,
        topicName: String?,
        isSilent: Boolean,
    ): Boolean {
        val payload = JSONObject()
            .put("type", "send_message")
            .put("conversationId", conversationId)
            .put("clientMsgId", clientMsgId)
            .put("body", body)
            .put("messageType", messageType.name)
            .put("isSilent", isSilent)
        if (!replyToMessageId.isNullOrBlank()) payload.put("replyToMessageId", replyToMessageId)
        if (!topicName.isNullOrBlank()) payload.put("topicName", topicName)
        return sendEnvelope(payload)
    }

    suspend fun sendAttachmentMessage(
        conversationId: String,
        importedFile: ChatMediaStorage.ImportedUriFile,
        messageType: ChatMessageType,
        caption: String = "",
        durationMs: Long = 0L,
        isViewOnce: Boolean = false,
        replyToMessageId: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
    ): ChatMessage? {
        val clientMsgId = UUID.randomUUID().toString()
        val localAttId = "local_att_${UUID.randomUUID()}"
        val connected = _isHostConnected.value
        val optimistic = repository.createGuestOptimisticMediaMessage(
            conversationId = conversationId,
            clientMsgId = clientMsgId,
            attachmentId = localAttId,
            senderId = localGuestPeerId,
            senderName = effectiveGuestName(),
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
            status = if (connected) ChatMessageStatus.SENDING else ChatMessageStatus.FAILED,
        ) ?: return null

        if (connected) {
            guestTransferManager.enqueueChatMediaUpload(
                conversationId = conversationId,
                clientMsgId = clientMsgId,
                localAttachmentId = localAttId,
                messageTypeName = messageType.name,
                fileName = importedFile.displayName,
                mimeType = importedFile.mimeType,
                sizeBytes = importedFile.sizeBytes,
                sourceLocalFile = importedFile.file,
                caption = caption,
                durationMs = durationMs,
                isViewOnce = isViewOnce,
                replyToMessageId = replyToMessageId,
                topicName = topicName,
                isSilent = isSilent,
            )
        }
        return optimistic
    }

    suspend fun retryFailedMessage(message: ChatMessage): Boolean {
        if (!_isHostConnected.value) return false
        val att = message.primaryAttachment
        if (att != null && att.localFilePath.isNotBlank() && File(att.localFilePath).isFile) {
            repository.setMessageStatus(message.id, ChatMessageStatus.SENDING)
            guestTransferManager.enqueueChatMediaUpload(
                conversationId = message.conversationId,
                clientMsgId = message.clientMsgId,
                localAttachmentId = att.id,
                messageTypeName = message.messageType.name,
                fileName = att.fileName,
                mimeType = att.mimeType,
                sizeBytes = att.sizeBytes,
                sourceLocalFile = File(att.localFilePath),
                caption = att.caption,
                durationMs = att.durationMs,
                isViewOnce = att.isViewOnce,
                replyToMessageId = message.replyToMessageId,
                topicName = message.topicName,
                isSilent = message.isSilent,
            )
            return true
        }
        if (message.body.isNotBlank()) {
            repository.setMessageStatus(message.id, ChatMessageStatus.SENDING)
            val ok = sendTextEnvelope(
                conversationId = message.conversationId,
                clientMsgId = message.clientMsgId,
                body = message.body,
                messageType = message.messageType,
                replyToMessageId = message.replyToMessageId,
                topicName = message.topicName,
                isSilent = message.isSilent,
            )
            if (!ok) {
                repository.setMessageStatus(message.id, ChatMessageStatus.FAILED)
            }
            return ok
        }
        return false
    }

    fun retryAttachmentDownload(conversationId: String, attachment: ChatAttachment): Boolean {
        if (!_isHostConnected.value) return false
        val existingTransfer = attachmentTransfers.value[attachment.id]
        if (existingTransfer != null && (existingTransfer.canResume || existingTransfer.canRetry)) {
            return if (existingTransfer.canResume) {
                guestTransferManager.resumeTransfer(existingTransfer.id)
            } else {
                guestTransferManager.retryTransfer(existingTransfer.id)
            }
        }
        guestTransferManager.enqueueChatMediaDownload(
            conversationId = conversationId,
            attachmentId = attachment.id,
            fileName = attachment.fileName,
            mimeType = attachment.mimeType,
            sizeBytes = attachment.sizeBytes,
        )
        return true
    }

    fun cancelAttachmentTransfer(transferId: String): Boolean {
        return guestTransferManager.cancelTransfer(transferId)
    }

    suspend fun markConversationRead(conversationId: String) {
        notificationHelper?.cancelConversationNotification(conversationId)
        val readAt = System.currentTimeMillis()
        val markedIds = repository.markConversationReadByReader(
            conversationId = conversationId,
            readerId = localGuestPeerId,
            upToCreatedAtMs = readAt,
            readAtMs = readAt,
            clearLocalUnread = true,
        )
        if (markedIds.isNotEmpty()) {
            sendEnvelope(
                JSONObject()
                    .put("type", "ack_read")
                    .put("conversationId", conversationId)
                    .put("upToCreatedAtMs", readAt),
            )
        }
    }

    fun sendTyping(conversationId: String, isTyping: Boolean) {
        sendEnvelope(
            JSONObject()
                .put("type", "typing")
                .put("conversationId", conversationId)
                .put("isTyping", isTyping),
        )
    }

    suspend fun editMessage(messageId: String, newBody: String): ChatMessage? {
        val updated = repository.editMessage(messageId, localGuestPeerId, newBody) ?: return null
        sendEnvelope(
            JSONObject()
                .put("type", "edit_message")
                .put("messageId", messageId)
                .put("body", updated.body),
        )
        return updated
    }

    suspend fun deleteMessageForSelf(messageId: String): ChatMessage? {
        val updated = repository.deleteMessageForSelf(messageId, localGuestPeerId) ?: return null
        sendEnvelope(
            JSONObject()
                .put("type", "delete_message")
                .put("messageId", messageId)
                .put("mode", "self"),
        )
        return updated
    }

    suspend fun deleteMessageForEveryone(messageId: String): ChatMessage? {
        val existing = repository.getMessageById(messageId) ?: return null
        if (existing.senderId != localGuestPeerId) return null
        val updated = repository.deleteMessageForEveryone(messageId, localGuestPeerId) ?: return null
        sendEnvelope(
            JSONObject()
                .put("type", "delete_message")
                .put("messageId", messageId)
                .put("mode", "everyone"),
        )
        return updated
    }

    suspend fun toggleReaction(messageId: String, emoji: String): ChatMessage? {
        val updated = repository.toggleReaction(messageId, localGuestPeerId, effectiveGuestName(), emoji) ?: return null
        sendEnvelope(
            JSONObject()
                .put("type", "toggle_reaction")
                .put("messageId", messageId)
                .put("emoji", emoji),
        )
        return updated
    }

    suspend fun togglePinMessage(messageId: String, desiredPinned: Boolean? = null): ChatMessage? {
        val updated = repository.togglePinMessage(messageId, desiredPinned) ?: return null
        sendEnvelope(
            JSONObject()
                .put("type", "pin_message")
                .put("messageId", messageId)
                .put("isPinned", updated.isPinned),
        )
        return updated
    }

    fun forwardMessages(sourceMessageIds: List<String>, targetConversationId: String): Boolean {
        if (sourceMessageIds.isEmpty() || !_isHostConnected.value) return false
        return sendEnvelope(
            JSONObject()
                .put("type", "forward_messages")
                .put("targetConversationId", targetConversationId)
                .put("messageIds", JSONArray(sourceMessageIds)),
        )
    }

    suspend fun setConversationAutoDelete(conversationId: String, seconds: Int): ChatConversation? {
        val updated = repository.setConversationAutoDelete(conversationId, seconds)
        sendEnvelope(
            JSONObject()
                .put("type", "set_auto_delete")
                .put("conversationId", conversationId)
                .put("autoDeleteSeconds", seconds.coerceAtLeast(0)),
        )
        return updated
    }

    suspend fun markAttachmentViewOnceViewed(attachmentId: String): ChatAttachment? {
        val att = repository.getAttachmentById(attachmentId) ?: return null
        val updated = repository.markAttachmentViewOnceViewed(attachmentId) ?: return null
        sendEnvelope(
            JSONObject()
                .put("type", "attachment_viewed")
                .put("conversationId", att.conversationId)
                .put("messageId", updated.messageId)
                .put("attachmentId", updated.id),
        )
        return updated
    }

    fun updateOwnProfile(guestName: String): Boolean {
        if (!_isHostConnected.value) return false
        return sendEnvelope(
            JSONObject()
                .put("type", "update_profile")
                .put("guestName", guestName),
        )
    }

    fun joinGroupByInviteCode(inviteCode: String): Boolean {
        val clean = inviteCode.trim()
        if (clean.isEmpty() || !_isHostConnected.value) return false
        return sendEnvelope(
            JSONObject()
                .put("type", "join_group")
                .put("inviteCode", clean),
        )
    }

    suspend fun togglePinConversation(conversationId: String) = repository.togglePinConversation(conversationId)
    suspend fun toggleArchiveConversation(conversationId: String) = repository.toggleArchiveConversation(conversationId)
    suspend fun toggleMuteConversation(conversationId: String) = repository.toggleMuteConversation(conversationId)
    suspend fun toggleMarkUnread(conversationId: String) = repository.toggleMarkUnread(conversationId)
    suspend fun renameConversationPeer(conversationId: String, nickname: String?) = repository.setCustomNickname(conversationId, nickname)
    suspend fun updateDraft(conversationId: String, draftText: String) = repository.updateDraft(conversationId, draftText)

    suspend fun deleteConversation(conversationId: String) {
        if (_activeConversationId.value == conversationId) {
            _activeConversationId.value = null
        }
        repository.deleteConversation(conversationId)
    }

    // -------------------------------------------------------------------------
    // P2pGuestTransferManager.ChatMediaTransferCallbacks
    // -------------------------------------------------------------------------

    override fun onChatMediaUploadSucceeded(
        clientMsgId: String,
        conversationId: String,
        messageId: String,
        attachmentId: String,
        createdAtMs: Long,
        expiresAtMs: Long?,
        sha256: String,
    ) {
        scope.launch {
            if (messageId.isNotBlank() && attachmentId.isNotBlank()) {
                repository.reconcileMediaUpload(
                    conversationId = conversationId,
                    clientMsgId = clientMsgId,
                    serverMsgId = messageId,
                    serverAttachmentId = attachmentId,
                    status = ChatMessageStatus.SENT,
                    createdAtMs = createdAtMs,
                    expiresAtMs = expiresAtMs,
                )
            }
        }
    }

    override fun onChatMediaDownloadSucceeded(
        attachmentId: String,
        localFilePath: String,
        sha256: String,
    ) {
        scope.launch {
            repository.updateAttachmentLocalPath(attachmentId, localFilePath)
        }
    }

    override fun onChatMediaTransferFailed(
        item: P2pTransferItem,
        cancelled: Boolean,
        errorMessage: String?,
    ) {
        val convId = item.chatConversationId ?: return
        val clientMsgId = item.chatClientMsgId
        if (item.direction == com.example.p2p.P2pTransferDirection.SEND && !clientMsgId.isNullOrBlank()) {
            scope.launch {
                val msg = repository.getMessagesPage(convId, null, 50, localGuestPeerId)
                    .firstOrNull { it.clientMsgId == clientMsgId }
                if (msg != null) {
                    repository.setMessageStatus(msg.id, ChatMessageStatus.FAILED)
                }
            }
        }
    }
}

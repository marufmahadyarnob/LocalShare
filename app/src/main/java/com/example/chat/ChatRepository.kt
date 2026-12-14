package com.example.chat

import com.example.chat.data.ChatAttachmentEntity
import com.example.chat.data.ChatConversationEntity
import com.example.chat.data.ChatDao
import com.example.chat.data.ChatMessageEntity
import com.example.chat.data.ChatParticipantEntity
import com.example.chat.data.ChatReactionEntity
import com.example.chat.data.ChatSettingsEntity
import com.example.chat.model.ChatAttachment
import com.example.chat.model.ChatBubbleStyle
import com.example.chat.model.ChatConversation
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatMessageStatus
import com.example.chat.model.ChatMessageType
import com.example.chat.model.ChatParticipant
import com.example.chat.model.ChatPreferences
import com.example.chat.model.ChatReaction
import com.example.chat.model.ChatStickers
import com.example.chat.model.ChatWallpaper
import com.example.chat.model.ConversationType
import com.example.chat.model.ParticipantRole
import com.example.chat.model.SenderRole
import com.example.chat.storage.ChatMediaStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

class ChatRepository(
    private val dao: ChatDao,
    private val mediaStorage: ChatMediaStorage,
) {
    companion object {
        const val DEFAULT_PAGE_SIZE = 40
        const val MAX_MESSAGE_LENGTH = 10_000
    }

    fun observeConversations(): Flow<List<ChatConversation>> {
        return combine(
            dao.observeConversations(),
            dao.observeAllParticipants(),
        ) { conversations, participants ->
            val guestParticipantsByConv = participants
                .filter { it.peerId != ChatIds.HOST_PEER_ID }
                .groupBy { it.conversationId }

            conversations.map { entity ->
                val peers = guestParticipantsByConv[entity.id].orEmpty()
                val online = peers.any { it.isOnline }
                val lastActive = peers.maxOfOrNull { it.lastActiveAtMs } ?: entity.updatedAtMs
                entity.toDomain(isOnline = online, lastActiveAtMs = lastActive)
            }
        }.flowOn(Dispatchers.IO)
    }

    fun observeRecentMessages(
        conversationId: String,
        limit: Int = DEFAULT_PAGE_SIZE,
        viewerPeerId: String = ChatIds.HOST_PEER_ID,
    ): Flow<List<ChatMessage>> {
        return combine(
            dao.observeRecentMessages(conversationId, limit.coerceIn(10, 500)),
            dao.observeReactionsForConversation(conversationId),
            dao.observeAttachmentsForConversation(conversationId),
        ) { messages, reactions, attachments ->
            val rxByMsg = reactions.groupBy { it.messageId }
            val attByMsg = attachments.groupBy { it.messageId }
            messages.map { entity ->
                entity.toDomain(
                    reactions = rxByMsg[entity.id].orEmpty().map { it.toDomain() },
                    attachments = attByMsg[entity.id].orEmpty().map { it.toDomain() },
                )
            }.filter { msg ->
                !msg.isHiddenFor(viewerPeerId) &&
                    (msg.status != ChatMessageStatus.SCHEDULED || msg.senderId == viewerPeerId)
            }
        }.flowOn(Dispatchers.IO)
    }

    private suspend fun hydrateMessages(
        conversationId: String,
        entities: List<ChatMessageEntity>,
    ): List<ChatMessage> {
        if (entities.isEmpty()) return emptyList()
        val ids = entities.map { it.id }
        val reactions = mutableListOf<ChatReactionEntity>()
        val attachments = mutableListOf<ChatAttachmentEntity>()
        for (chunk in ids.chunked(80)) {
            reactions.addAll(dao.getReactionsForMessages(conversationId, chunk))
            attachments.addAll(dao.getAttachmentsForMessages(conversationId, chunk))
        }
        val rxByMsg = reactions.groupBy { it.messageId }
        val attByMsg = attachments.groupBy { it.messageId }
        return entities.map { entity ->
            entity.toDomain(
                reactions = rxByMsg[entity.id].orEmpty().map { it.toDomain() },
                attachments = attByMsg[entity.id].orEmpty().map { it.toDomain() },
            )
        }
    }

    suspend fun getMessagesPage(
        conversationId: String,
        beforeCreatedAtMs: Long? = null,
        limit: Int = DEFAULT_PAGE_SIZE,
        viewerPeerId: String? = null,
    ): List<ChatMessage> = withContext(Dispatchers.IO) {
        val safeLimit = limit.coerceIn(1, 200)
        val entities = if (beforeCreatedAtMs != null && beforeCreatedAtMs > 0L) {
            dao.getMessagesBefore(conversationId, beforeCreatedAtMs, safeLimit)
        } else {
            dao.getLatestMessages(conversationId, safeLimit)
        }
        val hydrated = hydrateMessages(conversationId, entities)
        if (viewerPeerId.isNullOrBlank()) {
            hydrated
        } else {
            hydrated.filter { msg ->
                !msg.isHiddenFor(viewerPeerId) &&
                    (msg.status != ChatMessageStatus.SCHEDULED || msg.senderId == viewerPeerId)
            }
        }
    }

    suspend fun searchMessages(
        conversationId: String,
        rawQuery: String,
        viewerPeerId: String = ChatIds.HOST_PEER_ID,
        limit: Int = 80,
    ): List<ChatMessage> = withContext(Dispatchers.IO) {
        val clean = rawQuery.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val escaped = clean
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        val entities = dao.searchMessagesInConversation(conversationId, escaped, limit.coerceIn(1, 120))
        hydrateMessages(conversationId, entities).filter { msg ->
            !msg.isHiddenFor(viewerPeerId) &&
                (msg.status != ChatMessageStatus.SCHEDULED || msg.senderId == viewerPeerId)
        }
    }

    suspend fun getPinnedMessages(
        conversationId: String,
        viewerPeerId: String = ChatIds.HOST_PEER_ID,
    ): List<ChatMessage> = withContext(Dispatchers.IO) {
        val entities = dao.getPinnedMessages(conversationId)
        hydrateMessages(conversationId, entities).filter { msg ->
            !msg.isHiddenFor(viewerPeerId) &&
                (msg.status != ChatMessageStatus.SCHEDULED || msg.senderId == viewerPeerId)
        }
    }

    suspend fun getConversation(conversationId: String): ChatConversation? = withContext(Dispatchers.IO) {
        val conv = dao.getConversationById(conversationId) ?: return@withContext null
        val peers = dao.getParticipantsForConversation(conversationId).filter { it.peerId != ChatIds.HOST_PEER_ID }
        conv.toDomain(
            isOnline = peers.any { it.isOnline },
            lastActiveAtMs = peers.maxOfOrNull { it.lastActiveAtMs } ?: conv.updatedAtMs,
        )
    }

    suspend fun getConversationsForGuest(peerId: String): List<ChatConversation> = withContext(Dispatchers.IO) {
        val cleanPeerId = ChatIds.sanitizePeerId(peerId)
        if (cleanPeerId.isEmpty()) return@withContext emptyList()
        val entities = dao.getConversationsForPeer(cleanPeerId)
        entities.map { conv ->
            val peers = dao.getParticipantsForConversation(conv.id)
            val online = if (conv.type == ConversationType.DIRECT.name) {
                true
            } else {
                peers.any { it.isOnline && it.peerId != cleanPeerId }
            }
            conv.toDomain(
                isOnline = online,
                lastActiveAtMs = peers.maxOfOrNull { it.lastActiveAtMs } ?: conv.updatedAtMs,
            )
        }
    }

    fun observePreferences(): Flow<ChatPreferences> {
        return dao.observeSettings(ChatIds.GLOBAL_SETTINGS_KEY).map { entity ->
            entity?.toDomain() ?: ChatPreferences()
        }.flowOn(Dispatchers.IO)
    }

    suspend fun getPreferences(): ChatPreferences = withContext(Dispatchers.IO) {
        dao.getSettings(ChatIds.GLOBAL_SETTINGS_KEY)?.toDomain() ?: ChatPreferences()
    }

    suspend fun updatePreferences(transform: (ChatPreferences) -> ChatPreferences): ChatPreferences =
        withContext(Dispatchers.IO) {
            val current = dao.getSettings(ChatIds.GLOBAL_SETTINGS_KEY)?.toDomain() ?: ChatPreferences()
            val updated = transform(current)
            val clamped = updated.copy(
                wallpaperId = ChatWallpaper.fromId(updated.wallpaperId).id,
                bubbleStyle = ChatBubbleStyle.fromId(updated.bubbleStyle).id,
                fontScale = updated.fontScale.coerceIn(0.8f, 1.4f),
                hostNickname = updated.hostNickname.trim().take(32),
                hostAvatarEmoji = updated.hostAvatarEmoji?.trim()?.take(8)?.takeIf { it.isNotEmpty() },
            )
            dao.upsertSettings(clamped.toEntity())
            clamped
        }

    fun observeParticipants(conversationId: String): Flow<List<ChatParticipant>> {
        return dao.observeParticipantsForConversation(conversationId).map { list ->
            list.map { it.toDomain() }
                .sortedWith(
                    compareBy<ChatParticipant> {
                        when (it.role) {
                            ParticipantRole.HOST -> 0
                            ParticipantRole.ADMIN -> 1
                            ParticipantRole.MEMBER -> 2
                        }
                    }.thenByDescending { it.isOnline }.thenBy { it.displayName.lowercase() },
                )
        }.flowOn(Dispatchers.IO)
    }

    suspend fun getParticipants(conversationId: String): List<ChatParticipant> = withContext(Dispatchers.IO) {
        dao.getParticipantsForConversation(conversationId)
            .map { it.toDomain() }
            .sortedWith(
                compareBy<ChatParticipant> {
                    when (it.role) {
                        ParticipantRole.HOST -> 0
                        ParticipantRole.ADMIN -> 1
                        ParticipantRole.MEMBER -> 2
                    }
                }.thenByDescending { it.isOnline }.thenBy { it.displayName.lowercase() },
            )
    }

    suspend fun getKnownGuestPeers(): List<ChatParticipant> = withContext(Dispatchers.IO) {
        dao.getAllGuestParticipantsOrdered()
            .distinctBy { it.peerId }
            .map { it.toDomain() }
    }

    suspend fun canPeerAccessConversation(conversationId: String, peerId: String): Boolean = withContext(Dispatchers.IO) {
        val cleanPeerId = ChatIds.sanitizePeerId(peerId)
        if (cleanPeerId == ChatIds.HOST_PEER_ID) return@withContext true
        if (cleanPeerId.isEmpty()) return@withContext false
        val conv = dao.getConversationById(conversationId) ?: return@withContext false
        if (conv.type == ConversationType.DIRECT.name && conv.peerId == cleanPeerId) return@withContext true
        dao.getParticipantsForConversation(conversationId).any { it.peerId == cleanPeerId && !it.isBlocked }
    }

    suspend fun isPeerMutedInConversation(conversationId: String, peerId: String): Boolean =
        withContext(Dispatchers.IO) {
            val cleanPeerId = ChatIds.sanitizePeerId(peerId)
            if (cleanPeerId == ChatIds.HOST_PEER_ID || cleanPeerId.isEmpty()) return@withContext false
            dao.getParticipant(conversationId, cleanPeerId)?.isMuted == true
        }

    suspend fun getParticipantRole(conversationId: String, peerId: String): ParticipantRole? =
        withContext(Dispatchers.IO) {
            val cleanPeerId = ChatIds.sanitizePeerId(peerId)
            if (cleanPeerId == ChatIds.HOST_PEER_ID) return@withContext ParticipantRole.HOST
            val entity = dao.getParticipant(conversationId, cleanPeerId) ?: return@withContext null
            if (entity.isBlocked) return@withContext null
            ParticipantRole.entries.firstOrNull { it.name == entity.role } ?: ParticipantRole.MEMBER
        }

    suspend fun getConversationPeerIds(conversationId: String): List<String> = withContext(Dispatchers.IO) {
        dao.getParticipantsForConversation(conversationId)
            .filter { !it.isBlocked }
            .map { it.peerId }
            .distinct()
    }

    suspend fun isConversationPeerOnline(conversationId: String, excludingPeerId: String): Boolean =
        withContext(Dispatchers.IO) {
            dao.getParticipantsForConversation(conversationId)
                .any { it.peerId != excludingPeerId && !it.isBlocked && it.isOnline }
        }

    data class GroupActionResult(
        val conversation: ChatConversation,
        val systemMessage: ChatMessage? = null,
    )

    suspend fun createGroupConversation(
        titleRaw: String,
        descriptionRaw: String = "",
        avatarEmojiRaw: String? = null,
        hostName: String,
        memberPeerIds: List<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
    ): GroupActionResult = withContext(Dispatchers.IO) {
        val safeTitle = titleRaw.replace("\u0000", "").trim().take(48).ifBlank { "Local Group" }
        val safeDesc = descriptionRaw.replace("\u0000", "").trim().take(240)
        val safeEmoji = avatarEmojiRaw?.trim()?.take(8)?.takeIf { it.isNotEmpty() }
        val convId = ChatIds.groupConversationId(UUID.randomUUID().toString().replace("-", "").take(12))
        var inviteCode = ChatIds.generateInviteCode()
        while (dao.getConversationByInviteCode(inviteCode) != null) {
            inviteCode = ChatIds.generateInviteCode()
        }

        val entity = ChatConversationEntity(
            id = convId,
            type = ConversationType.GROUP.name,
            title = safeTitle,
            peerId = null,
            peerIp = null,
            avatarColorIndex = ChatIds.avatarColorIndexFor(convId),
            avatarEmoji = safeEmoji,
            description = safeDesc,
            inviteCode = inviteCode,
            lastMessagePreview = "Group created",
            lastMessageAtMs = nowMs,
            createdAtMs = nowMs,
            updatedAtMs = nowMs,
        )
        dao.upsertConversation(entity)

        dao.upsertParticipant(
            ChatParticipantEntity(
                id = "$convId:${ChatIds.HOST_PEER_ID}",
                conversationId = convId,
                peerId = ChatIds.HOST_PEER_ID,
                displayName = hostName.ifBlank { "Host" },
                role = ParticipantRole.HOST.name,
                avatarColorIndex = 0,
                isOnline = true,
                lastActiveAtMs = nowMs,
                joinedAtMs = nowMs,
            ),
        )

        val knownById = dao.getAllGuestParticipantsOrdered().associateBy { it.peerId }
        for (rawId in memberPeerIds.distinct()) {
            val peerId = ChatIds.sanitizePeerId(rawId)
            if (peerId.isEmpty() || peerId == ChatIds.HOST_PEER_ID) continue
            val known = knownById[peerId]
            dao.upsertParticipant(
                ChatParticipantEntity(
                    id = "$convId:$peerId",
                    conversationId = convId,
                    peerId = peerId,
                    displayName = known?.displayName ?: "Guest",
                    clientIp = known?.clientIp,
                    role = ParticipantRole.MEMBER.name,
                    avatarColorIndex = ChatIds.avatarColorIndexFor(peerId),
                    isOnline = known?.isOnline == true,
                    lastActiveAtMs = known?.lastActiveAtMs ?: nowMs,
                    joinedAtMs = nowMs,
                ),
            )
        }

        val sysMsg = insertSystemMessage(
            conversationId = convId,
            text = "${hostName.ifBlank { "Host" }} created group \"$safeTitle\"",
            nowMs = nowMs,
        )
        GroupActionResult(getConversation(convId)!!, sysMsg)
    }

    suspend fun joinGroupByInviteCode(
        inviteCodeRaw: String,
        peerIdRaw: String,
        guestNameRaw: String,
        clientIp: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): GroupActionResult? = withContext(Dispatchers.IO) {
        val code = inviteCodeRaw.trim().uppercase()
        val peerId = ChatIds.sanitizePeerId(peerIdRaw)
        if (code.isEmpty() || peerId.isEmpty() || peerId == ChatIds.HOST_PEER_ID) return@withContext null
        val conv = dao.getConversationByInviteCode(code) ?: return@withContext null
        if (conv.type != ConversationType.GROUP.name) return@withContext null

        val existingPart = dao.getParticipant(conv.id, peerId)
        if (existingPart?.isBlocked == true) return@withContext null

        val safeName = ChatIds.sanitizeGuestName(guestNameRaw, fallback = existingPart?.displayName ?: "Guest")
        if (existingPart == null) {
            dao.upsertParticipant(
                ChatParticipantEntity(
                    id = "${conv.id}:$peerId",
                    conversationId = conv.id,
                    peerId = peerId,
                    displayName = safeName,
                    clientIp = clientIp,
                    role = ParticipantRole.MEMBER.name,
                    avatarColorIndex = ChatIds.avatarColorIndexFor(peerId),
                    isOnline = true,
                    lastActiveAtMs = nowMs,
                    joinedAtMs = nowMs,
                ),
            )
            val sys = insertSystemMessage(conv.id, "$safeName joined the group", nowMs)
            return@withContext GroupActionResult(getConversation(conv.id)!!, sys)
        }
        dao.updatePeerPresence(peerId, isOnline = true, lastActiveAtMs = nowMs, clientIp = clientIp)
        GroupActionResult(getConversation(conv.id)!!, null)
    }

    suspend fun addMembersToGroup(
        conversationId: String,
        peerIds: List<String>,
        actorName: String,
        nowMs: Long = System.currentTimeMillis(),
    ): GroupActionResult? = withContext(Dispatchers.IO) {
        val conv = dao.getConversationById(conversationId) ?: return@withContext null
        if (conv.type != ConversationType.GROUP.name) return@withContext null
        val knownById = dao.getAllGuestParticipantsOrdered().associateBy { it.peerId }
        val addedNames = mutableListOf<String>()

        for (raw in peerIds.distinct()) {
            val peerId = ChatIds.sanitizePeerId(raw)
            if (peerId.isEmpty() || peerId == ChatIds.HOST_PEER_ID) continue
            val existing = dao.getParticipant(conversationId, peerId)
            if (existing != null && !existing.isBlocked) continue
            val known = knownById[peerId]
            val name = existing?.displayName ?: known?.displayName ?: "Guest"
            dao.upsertParticipant(
                ChatParticipantEntity(
                    id = "$conversationId:$peerId",
                    conversationId = conversationId,
                    peerId = peerId,
                    displayName = name,
                    clientIp = existing?.clientIp ?: known?.clientIp,
                    role = ParticipantRole.MEMBER.name,
                    avatarColorIndex = ChatIds.avatarColorIndexFor(peerId),
                    isOnline = known?.isOnline == true,
                    lastActiveAtMs = known?.lastActiveAtMs ?: nowMs,
                    isBlocked = false,
                    joinedAtMs = nowMs,
                ),
            )
            addedNames.add(name)
        }
        val sys = if (addedNames.isNotEmpty()) {
            insertSystemMessage(conversationId, "$actorName added ${addedNames.joinToString(", ")}", nowMs)
        } else null
        GroupActionResult(getConversation(conversationId)!!, sys)
    }

    suspend fun updateGroupDetails(
        conversationId: String,
        titleRaw: String,
        descriptionRaw: String,
        avatarEmojiRaw: String?,
        actorName: String,
        nowMs: Long = System.currentTimeMillis(),
    ): GroupActionResult? = withContext(Dispatchers.IO) {
        val conv = dao.getConversationById(conversationId) ?: return@withContext null
        if (conv.type != ConversationType.GROUP.name) return@withContext null
        val safeTitle = titleRaw.replace("\u0000", "").trim().take(48).ifBlank { conv.title }
        val safeDesc = descriptionRaw.replace("\u0000", "").trim().take(240)
        val safeEmoji = avatarEmojiRaw?.trim()?.take(8)?.takeIf { it.isNotEmpty() }
        dao.updateGroupMetadata(conversationId, safeTitle, safeDesc, safeEmoji, nowMs)
        val sys = if (safeTitle != conv.title) {
            insertSystemMessage(conversationId, "$actorName renamed the group to \"$safeTitle\"", nowMs)
        } else null
        GroupActionResult(getConversation(conversationId)!!, sys)
    }

    suspend fun regenerateGroupInviteCode(conversationId: String): ChatConversation? =
        withContext(Dispatchers.IO) {
            val conv = dao.getConversationById(conversationId) ?: return@withContext null
            if (conv.type != ConversationType.GROUP.name) return@withContext null
            var code = ChatIds.generateInviteCode()
            while (dao.getConversationByInviteCode(code) != null) {
                code = ChatIds.generateInviteCode()
            }
            dao.updateGroupInviteCode(conversationId, code, System.currentTimeMillis())
            getConversation(conversationId)
        }

    suspend fun setGroupMemberRole(
        conversationId: String,
        targetPeerId: String,
        role: ParticipantRole,
        actorName: String,
        nowMs: Long = System.currentTimeMillis(),
    ): GroupActionResult? = withContext(Dispatchers.IO) {
        if (targetPeerId == ChatIds.HOST_PEER_ID || role == ParticipantRole.HOST) return@withContext null
        val conv = dao.getConversationById(conversationId) ?: return@withContext null
        if (conv.type != ConversationType.GROUP.name) return@withContext null
        val target = dao.getParticipant(conversationId, targetPeerId) ?: return@withContext null
        dao.setParticipantRole(conversationId, targetPeerId, role.name)
        val sys = insertSystemMessage(
            conversationId,
            if (role == ParticipantRole.ADMIN) "$actorName made ${target.displayName} an admin"
            else "$actorName changed ${target.displayName} to member",
            nowMs,
        )
        GroupActionResult(getConversation(conversationId)!!, sys)
    }

    suspend fun setGroupMemberMuted(
        conversationId: String,
        targetPeerId: String,
        muted: Boolean,
        actorName: String,
        nowMs: Long = System.currentTimeMillis(),
    ): GroupActionResult? = withContext(Dispatchers.IO) {
        if (targetPeerId == ChatIds.HOST_PEER_ID) return@withContext null
        val conv = dao.getConversationById(conversationId) ?: return@withContext null
        if (conv.type != ConversationType.GROUP.name) return@withContext null
        val target = dao.getParticipant(conversationId, targetPeerId) ?: return@withContext null
        dao.setParticipantMuted(conversationId, targetPeerId, muted)
        val sys = insertSystemMessage(
            conversationId,
            if (muted) "$actorName muted ${target.displayName}" else "$actorName unmuted ${target.displayName}",
            nowMs,
        )
        GroupActionResult(getConversation(conversationId)!!, sys)
    }

    suspend fun removeGroupMember(
        conversationId: String,
        targetPeerId: String,
        blockRejoin: Boolean,
        actorName: String,
        leftVoluntarily: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): GroupActionResult? = withContext(Dispatchers.IO) {
        if (targetPeerId == ChatIds.HOST_PEER_ID) return@withContext null
        val conv = dao.getConversationById(conversationId) ?: return@withContext null
        if (conv.type != ConversationType.GROUP.name) return@withContext null
        val target = dao.getParticipant(conversationId, targetPeerId) ?: return@withContext null
        if (blockRejoin) {
            dao.setParticipantBlocked(conversationId, targetPeerId, true)
        } else {
            dao.deleteParticipant(conversationId, targetPeerId)
        }
        val text = when {
            leftVoluntarily -> "${target.displayName} left the group"
            blockRejoin -> "$actorName removed & blocked ${target.displayName}"
            else -> "$actorName removed ${target.displayName}"
        }
        val sys = insertSystemMessage(conversationId, text, nowMs)
        GroupActionResult(getConversation(conversationId)!!, sys)
    }

    private suspend fun insertSystemMessage(
        conversationId: String,
        text: String,
        nowMs: Long,
    ): ChatMessage? {
        val msgId = UUID.randomUUID().toString()
        val entity = ChatMessageEntity(
            id = msgId,
            clientMsgId = UUID.randomUUID().toString(),
            conversationId = conversationId,
            senderId = "system",
            senderName = "System",
            senderRole = SenderRole.SYSTEM.name,
            messageType = ChatMessageType.SYSTEM.name,
            body = text.take(240),
            status = ChatMessageStatus.READ.name,
            createdAtMs = nowMs,
        )
        val inserted = dao.insertMessageAndUpdateConversation(
            message = entity,
            preview = text.take(90),
            incrementUnread = false,
            updateLastMessage = true,
        )
        return if (inserted) entity.toDomain() else null
    }

    suspend fun ensureDirectConversationForGuest(
        peerId: String,
        guestName: String,
        clientIp: String?,
        hostName: String,
        nowMs: Long = System.currentTimeMillis(),
    ): ChatConversation = withContext(Dispatchers.IO) {
        val cleanPeerId = ChatIds.sanitizePeerId(peerId)
        require(cleanPeerId.isNotEmpty()) { "Invalid guest peerId" }
        val safeName = ChatIds.sanitizeGuestName(guestName)
        val convId = ChatIds.directConversationId(cleanPeerId)
        val existing = dao.getConversationById(convId)

        if (existing == null) {
            val entity = ChatConversationEntity(
                id = convId,
                type = ConversationType.DIRECT.name,
                title = safeName,
                peerId = cleanPeerId,
                peerIp = clientIp,
                avatarColorIndex = ChatIds.avatarColorIndexFor(cleanPeerId),
                lastMessagePreview = "Connected on local Wi-Fi",
                lastMessageAtMs = 0L,
                createdAtMs = nowMs,
                updatedAtMs = nowMs,
            )
            dao.upsertConversation(entity)
        } else {
            dao.updateConversationPeerIdentity(convId, safeName, clientIp, nowMs)
        }

        dao.upsertParticipant(
            ChatParticipantEntity(
                id = "$convId:${ChatIds.HOST_PEER_ID}",
                conversationId = convId,
                peerId = ChatIds.HOST_PEER_ID,
                displayName = hostName.ifBlank { "Host" },
                role = ParticipantRole.HOST.name,
                avatarColorIndex = 0,
                isOnline = true,
                lastActiveAtMs = nowMs,
                joinedAtMs = existing?.createdAtMs ?: nowMs,
            ),
        )
        dao.upsertParticipant(
            ChatParticipantEntity(
                id = "$convId:$cleanPeerId",
                conversationId = convId,
                peerId = cleanPeerId,
                displayName = safeName,
                clientIp = clientIp,
                role = ParticipantRole.MEMBER.name,
                avatarColorIndex = ChatIds.avatarColorIndexFor(cleanPeerId),
                isOnline = true,
                lastActiveAtMs = nowMs,
                joinedAtMs = existing?.createdAtMs ?: nowMs,
            ),
        )

        getConversation(convId)!!
    }

    suspend fun markPeerPresence(
        peerId: String,
        isOnline: Boolean,
        clientIp: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ) = withContext(Dispatchers.IO) {
        val cleanPeerId = ChatIds.sanitizePeerId(peerId)
        if (cleanPeerId.isEmpty()) return@withContext
        dao.updatePeerPresence(cleanPeerId, isOnline, nowMs, clientIp)
    }

    suspend fun markAllGuestsOffline() = withContext(Dispatchers.IO) {
        dao.markAllGuestsOffline()
    }

    suspend fun updateGuestProfile(
        peerId: String,
        guestName: String,
        nowMs: Long = System.currentTimeMillis(),
    ): ChatConversation? = withContext(Dispatchers.IO) {
        val cleanPeerId = ChatIds.sanitizePeerId(peerId)
        if (cleanPeerId.isEmpty()) return@withContext null
        val safeName = ChatIds.sanitizeGuestName(guestName)
        dao.updatePeerDisplayName(cleanPeerId, safeName, nowMs)
        val convId = ChatIds.directConversationId(cleanPeerId)
        val existing = dao.getConversationById(convId) ?: return@withContext null
        dao.updateConversationPeerIdentity(convId, safeName, existing.peerIp, nowMs)
        getConversation(convId)
    }

    data class SavedMessageResult(
        val message: ChatMessage,
        val isDuplicate: Boolean,
    )

    suspend fun saveIncomingOrOutgoingTextMessage(
        conversationId: String,
        clientMsgId: String,
        senderId: String,
        senderName: String,
        senderRole: SenderRole,
        rawBody: String,
        isHostViewingConversation: Boolean,
        messageType: ChatMessageType = ChatMessageType.TEXT,
        replyToMessageId: String? = null,
        forwardedFromName: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
        scheduledForMs: Long? = null,
        sendWhenOnline: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): SavedMessageResult? = withContext(Dispatchers.IO) {
        val cleanBody = rawBody
            .replace("\u0000", "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        if (cleanBody.isBlank() || cleanBody.length > MAX_MESSAGE_LENGTH) return@withContext null

        val conv = dao.getConversationById(conversationId) ?: return@withContext null
        val safeClientMsgId = clientMsgId.trim().take(80).ifBlank { UUID.randomUUID().toString() }
        val existing = dao.findMessageByClientId(conversationId, safeClientMsgId)
        if (existing != null) {
            return@withContext SavedMessageResult(
                hydrateMessages(conversationId, listOf(existing)).first(),
                isDuplicate = true,
            )
        }

        val replyTarget = replyToMessageId?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { dao.getMessageById(it) }
            ?.takeIf { it.conversationId == conversationId && !it.isDeleted }

        val replyPreview = replyTarget?.let { target ->
            buildMessagePreview(
                messageType = ChatMessageType.entries.firstOrNull { t -> t.name == target.messageType }
                    ?: ChatMessageType.TEXT,
                body = target.body,
                attachmentName = dao.getAttachmentsForMessage(target.id).firstOrNull()?.fileName,
            ).take(120)
        }

        val isScheduled = (scheduledForMs != null && scheduledForMs > nowMs) || sendWhenOnline
        val effectiveStatus = if (isScheduled) ChatMessageStatus.SCHEDULED else ChatMessageStatus.SENT
        val expiresAt = if (!isScheduled && conv.autoDeleteSeconds > 0) {
            nowMs + conv.autoDeleteSeconds * 1000L
        } else null
        val cleanTopic = topicName?.replace("\u0000", "")?.trim()?.take(24)?.takeIf { it.isNotEmpty() }

        val messageId = UUID.randomUUID().toString()
        val entity = ChatMessageEntity(
            id = messageId,
            clientMsgId = safeClientMsgId,
            conversationId = conversationId,
            senderId = senderId,
            senderName = senderName.trim().take(48).ifBlank { "User" },
            senderRole = senderRole.name,
            messageType = messageType.name,
            body = cleanBody,
            status = effectiveStatus.name,
            replyToMessageId = replyTarget?.id,
            replyPreviewText = replyPreview,
            replySenderName = replyTarget?.senderName,
            forwardedFromName = forwardedFromName?.trim()?.take(48)?.takeIf { it.isNotEmpty() },
            topicName = cleanTopic,
            isSilent = isSilent,
            scheduledForMs = scheduledForMs?.takeIf { it > nowMs },
            sendWhenOnline = sendWhenOnline,
            expiresAtMs = expiresAt,
            createdAtMs = nowMs,
        )

        val preview = buildMessagePreview(messageType, cleanBody, null)
        val incrementUnread = !isScheduled && senderRole != SenderRole.HOST && !isHostViewingConversation
        val inserted = dao.insertMessageAndUpdateConversation(
            message = entity,
            preview = preview,
            incrementUnread = incrementUnread,
            updateLastMessage = !isScheduled,
        )
        if (!inserted) {
            val raced = dao.findMessageByClientId(conversationId, safeClientMsgId)
            return@withContext raced?.let {
                SavedMessageResult(hydrateMessages(conversationId, listOf(it)).first(), isDuplicate = true)
            }
        }
        SavedMessageResult(entity.toDomain(), isDuplicate = false)
    }

    suspend fun saveMediaAttachmentMessage(
        conversationId: String,
        clientMsgId: String,
        senderId: String,
        senderName: String,
        senderRole: SenderRole,
        messageType: ChatMessageType,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        localFilePath: String,
        caption: String = "",
        durationMs: Long = 0L,
        isViewOnce: Boolean = false,
        replyToMessageId: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
        sendWhenOnline: Boolean = false,
        isHostViewingConversation: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): SavedMessageResult? = withContext(Dispatchers.IO) {
        val conv = dao.getConversationById(conversationId) ?: return@withContext null
        val safeClientMsgId = clientMsgId.trim().take(80).ifBlank { UUID.randomUUID().toString() }
        val existing = dao.findMessageByClientId(conversationId, safeClientMsgId)
        if (existing != null) {
            return@withContext SavedMessageResult(
                hydrateMessages(conversationId, listOf(existing)).first(),
                isDuplicate = true,
            )
        }

        val replyTarget = replyToMessageId?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { dao.getMessageById(it) }
            ?.takeIf { it.conversationId == conversationId && !it.isDeleted }
        val replyPreview = replyTarget?.let { target ->
            buildMessagePreview(
                messageType = ChatMessageType.entries.firstOrNull { t -> t.name == target.messageType }
                    ?: ChatMessageType.TEXT,
                body = target.body,
                attachmentName = dao.getAttachmentsForMessage(target.id).firstOrNull()?.fileName,
            ).take(120)
        }

        val effectiveStatus = if (sendWhenOnline) ChatMessageStatus.SCHEDULED else ChatMessageStatus.SENT
        val expiresAt = if (!sendWhenOnline && conv.autoDeleteSeconds > 0) {
            nowMs + conv.autoDeleteSeconds * 1000L
        } else null
        val cleanTopic = topicName?.replace("\u0000", "")?.trim()?.take(24)?.takeIf { it.isNotEmpty() }

        val cleanCaption = caption.replace("\u0000", "").trim().take(1500)
        val messageId = UUID.randomUUID().toString()
        val attachmentId = UUID.randomUUID().toString()

        val msgEntity = ChatMessageEntity(
            id = messageId,
            clientMsgId = safeClientMsgId,
            conversationId = conversationId,
            senderId = senderId,
            senderName = senderName.trim().take(48).ifBlank { "User" },
            senderRole = senderRole.name,
            messageType = messageType.name,
            body = cleanCaption,
            status = effectiveStatus.name,
            replyToMessageId = replyTarget?.id,
            replyPreviewText = replyPreview,
            replySenderName = replyTarget?.senderName,
            topicName = cleanTopic,
            isSilent = isSilent,
            sendWhenOnline = sendWhenOnline,
            expiresAtMs = expiresAt,
            createdAtMs = nowMs,
        )

        val attEntity = ChatAttachmentEntity(
            id = attachmentId,
            messageId = messageId,
            conversationId = conversationId,
            fileName = fileName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            localFilePath = localFilePath,
            durationMs = durationMs.coerceAtLeast(0L),
            caption = cleanCaption,
            isViewOnce = isViewOnce,
            viewedByPeer = false,
            createdAtMs = nowMs,
        )

        val preview = buildMessagePreview(messageType, cleanCaption, fileName)
        val incrementUnread = !sendWhenOnline && senderRole != SenderRole.HOST && !isHostViewingConversation
        val inserted = dao.insertMediaMessageTransaction(
            message = msgEntity,
            attachment = attEntity,
            preview = preview,
            incrementUnread = incrementUnread,
            updateLastMessage = !sendWhenOnline,
        )
        if (!inserted) {
            val raced = dao.findMessageByClientId(conversationId, safeClientMsgId)
            return@withContext raced?.let {
                SavedMessageResult(hydrateMessages(conversationId, listOf(it)).first(), isDuplicate = true)
            }
        }
        SavedMessageResult(
            msgEntity.toDomain(attachments = listOf(attEntity.toDomain())),
            isDuplicate = false,
        )
    }

    suspend fun getAttachmentById(attachmentId: String): ChatAttachment? = withContext(Dispatchers.IO) {
        dao.getAttachmentById(attachmentId)?.toDomain()
    }

    suspend fun markAttachmentViewOnceViewed(attachmentId: String): ChatAttachment? = withContext(Dispatchers.IO) {
        val att = dao.getAttachmentById(attachmentId) ?: return@withContext null
        if (!att.isViewOnce) return@withContext att.toDomain()
        if (!att.viewedByPeer) {
            dao.markAttachmentViewedByPeer(attachmentId)
            mediaStorage.deleteOwnedFiles(listOf(att.localFilePath))
        }
        dao.getAttachmentById(attachmentId)?.toDomain()
    }

    suspend fun editMessage(
        messageId: String,
        actorId: String,
        newBodyRaw: String,
        nowMs: Long = System.currentTimeMillis(),
    ): ChatMessage? = withContext(Dispatchers.IO) {
        val entity = dao.getMessageById(messageId) ?: return@withContext null
        if (entity.isDeleted || entity.senderId != actorId) return@withContext null
        if (entity.messageType == ChatMessageType.STICKER.name) return@withContext null
        val clean = newBodyRaw
            .replace("\u0000", "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
        if (clean.isBlank() || clean.length > MAX_MESSAGE_LENGTH) return@withContext null

        dao.updateMessageEdited(messageId, clean, nowMs)
        val latest = dao.getMostRecentMessage(entity.conversationId)
        if (latest?.id == messageId) {
            dao.updateConversationPreviewOnly(
                conversationId = entity.conversationId,
                preview = clean.lineSequence().firstOrNull()?.trim().orEmpty().take(90),
                updatedAtMs = nowMs,
            )
        }
        getMessageById(messageId)
    }

    suspend fun deleteMessageForSelf(messageId: String, actorId: String): ChatMessage? = withContext(Dispatchers.IO) {
        val entity = dao.getMessageById(messageId) ?: return@withContext null
        val hidden = ChatIds.parseHiddenPeerIds(entity.hiddenForPeerIds) + actorId
        dao.updateMessageHiddenForPeers(messageId, ChatIds.encodeHiddenPeerIds(hidden))
        getMessageById(messageId)
    }

    suspend fun deleteMessageForEveryone(messageId: String, actorId: String): ChatMessage? =
        withContext(Dispatchers.IO) {
            val entity = dao.getMessageById(messageId) ?: return@withContext null
            if (actorId != ChatIds.HOST_PEER_ID && entity.senderId != actorId) return@withContext null
            val paths = dao.deleteMessageCascadeForEveryone(messageId)
            mediaStorage.deleteOwnedFiles(paths)

            val latest = dao.getMostRecentMessage(entity.conversationId)
            if (latest?.id == messageId) {
                dao.updateConversationPreviewOnly(
                    conversationId = entity.conversationId,
                    preview = "Message deleted",
                    updatedAtMs = System.currentTimeMillis(),
                )
            }
            getMessageById(messageId)
        }

    suspend fun togglePinMessage(
        messageId: String,
        desiredPinned: Boolean? = null,
    ): ChatMessage? = withContext(Dispatchers.IO) {
        val entity = dao.getMessageById(messageId) ?: return@withContext null
        if (entity.isDeleted) return@withContext null
        val next = desiredPinned ?: !entity.isPinned
        dao.setMessagePinned(messageId, next)
        getMessageById(messageId)
    }

    suspend fun toggleReaction(
        messageId: String,
        actorId: String,
        actorName: String,
        rawEmoji: String,
        nowMs: Long = System.currentTimeMillis(),
    ): ChatMessage? = withContext(Dispatchers.IO) {
        val entity = dao.getMessageById(messageId) ?: return@withContext null
        if (entity.isDeleted) return@withContext null
        val emoji = rawEmoji.trim().take(16)
        if (emoji.isEmpty()) return@withContext null

        val rxId = "$messageId:$actorId:$emoji"
        val existing = dao.getReactionById(rxId)
        if (existing != null) {
            dao.deleteReactionById(rxId)
        } else {
            dao.upsertReaction(
                ChatReactionEntity(
                    id = rxId,
                    messageId = messageId,
                    conversationId = entity.conversationId,
                    actorId = actorId,
                    actorName = actorName.trim().take(36).ifBlank { "User" },
                    emoji = emoji,
                    createdAtMs = nowMs,
                ),
            )
        }
        getMessageById(messageId)
    }

    suspend fun forwardMessages(
        sourceMessageIds: List<String>,
        targetConversationId: String,
        senderId: String,
        senderName: String,
        senderRole: SenderRole,
        isHostViewingTarget: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): List<ChatMessage> = withContext(Dispatchers.IO) {
        val targetConv = dao.getConversationById(targetConversationId) ?: return@withContext emptyList()
        val forwarded = mutableListOf<ChatMessage>()
        var offset = 0L

        for (srcId in sourceMessageIds.distinct()) {
            val src = getMessageById(srcId) ?: continue
            if (src.isDeleted) continue
            val ts = nowMs + offset++
            val att = src.primaryAttachment
            val originLabel = src.forwardedFromName ?: src.senderName

            if (att != null && mediaStorage.isOwnedMediaFile(att.localFilePath) && !att.isViewOnce) {
                val copiedFile = mediaStorage.copyOwnedFile(att.localFilePath, att.fileName)
                if (copiedFile != null) {
                    val msgId = UUID.randomUUID().toString()
                    val newAttId = UUID.randomUUID().toString()
                    val expiresAt = if (targetConv.autoDeleteSeconds > 0) ts + targetConv.autoDeleteSeconds * 1000L else null
                    val msgEntity = ChatMessageEntity(
                        id = msgId,
                        clientMsgId = UUID.randomUUID().toString(),
                        conversationId = targetConversationId,
                        senderId = senderId,
                        senderName = senderName,
                        senderRole = senderRole.name,
                        messageType = src.messageType.name,
                        body = src.body,
                        status = ChatMessageStatus.SENT.name,
                        forwardedFromName = originLabel,
                        expiresAtMs = expiresAt,
                        createdAtMs = ts,
                    )
                    val attEntity = ChatAttachmentEntity(
                        id = newAttId,
                        messageId = msgId,
                        conversationId = targetConversationId,
                        fileName = att.fileName,
                        mimeType = att.mimeType,
                        sizeBytes = copiedFile.length(),
                        localFilePath = copiedFile.absolutePath,
                        durationMs = att.durationMs,
                        caption = att.caption,
                        isViewOnce = false,
                        viewedByPeer = false,
                        createdAtMs = ts,
                    )
                    val preview = buildMessagePreview(src.messageType, src.body, att.fileName)
                    val incUnread = senderRole != SenderRole.HOST && !isHostViewingTarget
                    if (dao.insertMediaMessageTransaction(msgEntity, attEntity, preview, incUnread)) {
                        forwarded.add(msgEntity.toDomain(attachments = listOf(attEntity.toDomain())))
                    } else {
                        copiedFile.delete()
                    }
                    continue
                }
            }

            if (src.body.isNotBlank()) {
                val saved = saveIncomingOrOutgoingTextMessage(
                    conversationId = targetConversationId,
                    clientMsgId = UUID.randomUUID().toString(),
                    senderId = senderId,
                    senderName = senderName,
                    senderRole = senderRole,
                    rawBody = src.body,
                    isHostViewingConversation = isHostViewingTarget,
                    messageType = src.messageType,
                    forwardedFromName = originLabel,
                    nowMs = ts,
                )
                if (saved != null) forwarded.add(saved.message)
            }
        }
        forwarded
    }

    suspend fun setConversationAutoDelete(conversationId: String, seconds: Int): ChatConversation? =
        withContext(Dispatchers.IO) {
            val safeSeconds = seconds.coerceAtLeast(0)
            dao.setConversationAutoDeleteSeconds(conversationId, safeSeconds, System.currentTimeMillis())
            getConversation(conversationId)
        }

    suspend fun dispatchDueScheduledMessages(
        nowMs: Long = System.currentTimeMillis(),
        isHostViewingConversation: (String) -> Boolean = { false },
    ): List<ChatMessage> = withContext(Dispatchers.IO) {
        val due = dao.getDueScheduledMessages(nowMs)
        if (due.isEmpty()) return@withContext emptyList()
        dispatchMessageEntities(due, nowMs, isHostViewingConversation)
    }

    suspend fun dispatchSendWhenOnlineMessages(
        conversationId: String,
        nowMs: Long = System.currentTimeMillis(),
        isHostViewingConversation: Boolean = false,
    ): List<ChatMessage> = withContext(Dispatchers.IO) {
        val queued = dao.getSendWhenOnlineMessagesForConversation(conversationId)
        if (queued.isEmpty()) return@withContext emptyList()
        dispatchMessageEntities(queued, nowMs) { isHostViewingConversation }
    }

    private suspend fun dispatchMessageEntities(
        entities: List<ChatMessageEntity>,
        nowMs: Long,
        isHostViewingConversation: (String) -> Boolean,
    ): List<ChatMessage> {
        val dispatched = mutableListOf<ChatMessage>()
        for (entity in entities) {
            val conv = dao.getConversationById(entity.conversationId) ?: continue
            val expiresAt = if (conv.autoDeleteSeconds > 0) nowMs + conv.autoDeleteSeconds * 1000L else null
            dao.markScheduledOrQueuedMessageDispatched(
                messageId = entity.id,
                status = ChatMessageStatus.SENT.name,
                createdAtMs = nowMs,
                expiresAtMs = expiresAt,
            )
            val atts = dao.getAttachmentsForMessage(entity.id)
            val mType = ChatMessageType.entries.firstOrNull { it.name == entity.messageType } ?: ChatMessageType.TEXT
            val preview = buildMessagePreview(mType, entity.body, atts.firstOrNull()?.fileName)
            val incUnread = entity.senderRole != SenderRole.HOST.name && !isHostViewingConversation(conv.id)
            dao.updateConversationLastMessage(
                conversationId = conv.id,
                messageId = entity.id,
                preview = preview,
                createdAtMs = nowMs,
                unreadDelta = if (incUnread) 1 else 0,
            )
            getMessageById(entity.id)?.let { dispatched.add(it) }
        }
        return dispatched
    }

    suspend fun purgeExpiredMessages(nowMs: Long = System.currentTimeMillis()): List<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            val expired = dao.getExpiredMessages(nowMs)
            if (expired.isEmpty()) return@withContext emptyList()
            val removed = mutableListOf<Pair<String, String>>()
            val affectedConversations = HashSet<String>()
            for (entity in expired) {
                val paths = dao.hardDeleteMessageCascade(entity.id)
                mediaStorage.deleteOwnedFiles(paths)
                removed.add(entity.conversationId to entity.id)
                affectedConversations.add(entity.conversationId)
            }
            for (convId in affectedConversations) {
                val latest = dao.getMostRecentMessage(convId)
                val preview = if (latest == null) {
                    "Messages disappeared"
                } else {
                    val mType = ChatMessageType.entries.firstOrNull { it.name == latest.messageType }
                        ?: ChatMessageType.TEXT
                    buildMessagePreview(mType, latest.body, dao.getAttachmentsForMessage(latest.id).firstOrNull()?.fileName)
                }
                dao.updateConversationPreviewOnly(convId, preview, nowMs)
            }
            removed
        }

    suspend fun markMessagesDelivered(
        conversationId: String,
        messageIds: List<String>,
        deliveredAtMs: Long = System.currentTimeMillis(),
    ): List<String> = withContext(Dispatchers.IO) {
        if (messageIds.isEmpty()) return@withContext emptyList()
        val changedIds = mutableListOf<String>()
        for (chunk in messageIds.distinct().chunked(50)) {
            val updated = dao.markMessagesDelivered(conversationId, chunk, deliveredAtMs)
            if (updated > 0) {
                changedIds.addAll(chunk)
            }
        }
        changedIds
    }

    suspend fun markConversationReadByReader(
        conversationId: String,
        readerId: String,
        upToCreatedAtMs: Long = Long.MAX_VALUE,
        readAtMs: Long = System.currentTimeMillis(),
    ): List<String> = withContext(Dispatchers.IO) {
        val idsToMark = dao.getUnreadIncomingMessageIds(conversationId, readerId, upToCreatedAtMs)
        if (idsToMark.isNotEmpty()) {
            dao.markIncomingMessagesRead(conversationId, readerId, upToCreatedAtMs, readAtMs)
        }
        if (readerId == ChatIds.HOST_PEER_ID) {
            dao.clearConversationUnread(conversationId)
        }
        idsToMark
    }

    suspend fun togglePinConversation(conversationId: String): ChatConversation? = withContext(Dispatchers.IO) {
        val current = dao.getConversationById(conversationId) ?: return@withContext null
        val target = if (current.isArchived) true else !current.isPinned
        val now = System.currentTimeMillis()
        if (current.isArchived) {
            dao.setConversationArchived(conversationId, archived = false, nowMs = now)
        }
        dao.setConversationPinned(conversationId, pinned = target, nowMs = now)
        getConversation(conversationId)
    }

    suspend fun toggleArchiveConversation(conversationId: String): ChatConversation? = withContext(Dispatchers.IO) {
        val current = dao.getConversationById(conversationId) ?: return@withContext null
        dao.setConversationArchived(conversationId, archived = !current.isArchived, nowMs = System.currentTimeMillis())
        getConversation(conversationId)
    }

    suspend fun toggleMuteConversation(conversationId: String): ChatConversation? = withContext(Dispatchers.IO) {
        val current = dao.getConversationById(conversationId) ?: return@withContext null
        dao.setConversationMuted(conversationId, muted = !current.isMuted, nowMs = System.currentTimeMillis())
        getConversation(conversationId)
    }

    suspend fun toggleMarkUnread(conversationId: String): ChatConversation? = withContext(Dispatchers.IO) {
        val current = dao.getConversationById(conversationId) ?: return@withContext null
        val next = !(current.markedUnread || current.unreadCount > 0)
        if (!next) {
            dao.clearConversationUnread(conversationId)
        } else {
            dao.setConversationMarkedUnread(conversationId, markedUnread = true, nowMs = System.currentTimeMillis())
        }
        getConversation(conversationId)
    }

    suspend fun setCustomNickname(conversationId: String, nickname: String?): ChatConversation? =
        withContext(Dispatchers.IO) {
            val clean = nickname?.trim()?.take(36)?.takeIf { it.isNotEmpty() }
            dao.setConversationCustomNickname(conversationId, clean, System.currentTimeMillis())
            getConversation(conversationId)
        }

    suspend fun updateDraft(conversationId: String, draftText: String) = withContext(Dispatchers.IO) {
        dao.updateConversationDraft(conversationId, draftText.take(2000))
    }

    suspend fun deleteConversation(conversationId: String) = withContext(Dispatchers.IO) {
        val paths = dao.deleteConversationCascade(conversationId)
        mediaStorage.deleteOwnedFiles(paths)
    }

    suspend fun clearAllHistory() = withContext(Dispatchers.IO) {
        val paths = dao.clearAllChatHistoryCascade()
        mediaStorage.deleteOwnedFiles(paths)
        mediaStorage.cleanupTempFiles()
    }

    fun cleanupTempMedia(): Int = mediaStorage.cleanupTempFiles()

    suspend fun getMessageById(messageId: String): ChatMessage? = withContext(Dispatchers.IO) {
        val entity = dao.getMessageById(messageId) ?: return@withContext null
        val reactions = dao.getReactionsForMessage(messageId).map { it.toDomain() }
        val attachments = dao.getAttachmentsForMessage(messageId).map { it.toDomain() }
        entity.toDomain(reactions = reactions, attachments = attachments)
    }

    fun buildMessagePreview(
        messageType: ChatMessageType,
        body: String,
        attachmentName: String?,
    ): String {
        val firstLine = body.lineSequence().firstOrNull()?.trim().orEmpty()
        return when (messageType) {
            ChatMessageType.IMAGE -> if (firstLine.isNotEmpty()) "📷 $firstLine" else "📷 Photo"
            ChatMessageType.VIDEO -> if (firstLine.isNotEmpty()) "🎥 $firstLine" else "🎥 Video"
            ChatMessageType.VOICE -> "🎤 Voice message"
            ChatMessageType.AUDIO -> "🎵 ${attachmentName ?: "Audio"}"
            ChatMessageType.FILE -> "📎 ${attachmentName ?: "File"}"
            ChatMessageType.GIF -> "🖼️ GIF"
            ChatMessageType.STICKER -> {
                val stk = ChatStickers.findById(body.trim())
                if (stk != null) "${stk.emoji} Sticker" else "✨ Sticker"
            }
            else -> firstLine.ifBlank { attachmentName ?: "Message" }
        }.take(90)
    }
}

private fun ChatConversationEntity.toDomain(
    isOnline: Boolean = false,
    lastActiveAtMs: Long = updatedAtMs,
): ChatConversation = ChatConversation(
    id = id,
    type = ConversationType.entries.firstOrNull { it.name == type } ?: ConversationType.DIRECT,
    title = title,
    peerId = peerId,
    peerIp = peerIp,
    avatarColorIndex = avatarColorIndex,
    avatarEmoji = avatarEmoji,
    customNickname = customNickname,
    description = description,
    lastMessageId = lastMessageId,
    lastMessagePreview = lastMessagePreview,
    lastMessageAtMs = lastMessageAtMs,
    unreadCount = unreadCount,
    markedUnread = markedUnread,
    isPinned = isPinned,
    isArchived = isArchived,
    isMuted = isMuted,
    isOnline = isOnline,
    lastActiveAtMs = lastActiveAtMs,
    autoDeleteSeconds = autoDeleteSeconds,
    inviteCode = inviteCode,
    draftText = draftText,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
)

private fun ChatMessageEntity.toDomain(
    reactions: List<ChatReaction> = emptyList(),
    attachments: List<ChatAttachment> = emptyList(),
): ChatMessage = ChatMessage(
    id = id,
    clientMsgId = clientMsgId,
    conversationId = conversationId,
    senderId = senderId,
    senderName = senderName,
    senderRole = SenderRole.entries.firstOrNull { it.name == senderRole } ?: SenderRole.GUEST,
    messageType = ChatMessageType.entries.firstOrNull { it.name == messageType } ?: ChatMessageType.TEXT,
    body = body,
    status = ChatMessageStatus.entries.firstOrNull { it.name == status } ?: ChatMessageStatus.SENT,
    replyToMessageId = replyToMessageId,
    replyPreviewText = replyPreviewText,
    replySenderName = replySenderName,
    forwardedFromName = forwardedFromName,
    topicName = topicName,
    isEdited = isEdited,
    editedAtMs = editedAtMs,
    isDeleted = isDeleted,
    isPinned = isPinned,
    isSilent = isSilent,
    scheduledForMs = scheduledForMs,
    expiresAtMs = expiresAtMs,
    createdAtMs = createdAtMs,
    deliveredAtMs = deliveredAtMs,
    readAtMs = readAtMs,
    hiddenForPeerIds = ChatIds.parseHiddenPeerIds(hiddenForPeerIds),
    sendWhenOnline = sendWhenOnline,
    reactions = reactions,
    attachments = attachments,
)

private fun ChatReactionEntity.toDomain(): ChatReaction = ChatReaction(
    id = id,
    messageId = messageId,
    actorId = actorId,
    actorName = actorName,
    emoji = emoji,
    createdAtMs = createdAtMs,
)

private fun ChatAttachmentEntity.toDomain(): ChatAttachment = ChatAttachment(
    id = id,
    messageId = messageId,
    conversationId = conversationId,
    fileName = fileName,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    localFilePath = localFilePath,
    thumbnailPath = thumbnailPath,
    durationMs = durationMs,
    width = width,
    height = height,
    caption = caption,
    isViewOnce = isViewOnce,
    viewedByPeer = viewedByPeer,
    createdAtMs = createdAtMs,
)

private fun ChatParticipantEntity.toDomain(): ChatParticipant = ChatParticipant(
    id = id,
    conversationId = conversationId,
    peerId = peerId,
    displayName = displayName,
    clientIp = clientIp,
    role = ParticipantRole.entries.firstOrNull { it.name == role } ?: ParticipantRole.MEMBER,
    avatarColorIndex = avatarColorIndex,
    isOnline = isOnline,
    lastActiveAtMs = lastActiveAtMs,
    isMuted = isMuted,
    isBlocked = isBlocked,
    joinedAtMs = joinedAtMs,
)

private fun ChatSettingsEntity.toDomain(): ChatPreferences = ChatPreferences(
    wallpaperId = wallpaperId,
    bubbleStyle = bubbleStyle,
    fontScale = fontScale,
    hostNickname = hostNickname,
    hostAvatarEmoji = hostAvatarEmoji,
    notificationsEnabled = notificationsEnabled,
    soundEnabled = soundEnabled,
    vibrationEnabled = vibrationEnabled,
)

private fun ChatPreferences.toEntity(): ChatSettingsEntity = ChatSettingsEntity(
    key = ChatIds.GLOBAL_SETTINGS_KEY,
    wallpaperId = wallpaperId,
    bubbleStyle = bubbleStyle,
    fontScale = fontScale,
    hostNickname = hostNickname,
    hostAvatarEmoji = hostAvatarEmoji,
    notificationsEnabled = notificationsEnabled,
    soundEnabled = soundEnabled,
    vibrationEnabled = vibrationEnabled,
)

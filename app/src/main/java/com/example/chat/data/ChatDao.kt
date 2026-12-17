package com.example.chat.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {

    @Query(
        """
        SELECT * FROM conversations
        ORDER BY isPinned DESC, lastMessageAtMs DESC, updatedAtMs DESC
        """,
    )
    fun observeConversations(): Flow<List<ChatConversationEntity>>

    @Query(
        """
        SELECT * FROM conversations
        WHERE peerId = :peerId
           OR id IN (
               SELECT conversationId FROM participants
               WHERE peerId = :peerId AND isBlocked = 0
           )
        ORDER BY isPinned DESC, lastMessageAtMs DESC, updatedAtMs DESC
        """,
    )
    suspend fun getConversationsForPeer(peerId: String): List<ChatConversationEntity>

    @Query(
        """
        SELECT * FROM conversations
        WHERE peerId = :peerId
           OR id IN (
               SELECT conversationId FROM participants
               WHERE peerId = :peerId AND isBlocked = 0
           )
        ORDER BY isPinned DESC, lastMessageAtMs DESC, updatedAtMs DESC
        """,
    )
    fun observeConversationsForPeer(peerId: String): Flow<List<ChatConversationEntity>>

    @Query("SELECT * FROM conversations WHERE inviteCode = :inviteCode LIMIT 1")
    suspend fun getConversationByInviteCode(inviteCode: String): ChatConversationEntity?

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getConversationById(id: String): ChatConversationEntity?

    @Query("SELECT * FROM conversations")
    suspend fun getAllConversations(): List<ChatConversationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: ChatConversationEntity)

    @Query("UPDATE conversations SET isPinned = :pinned, updatedAtMs = :nowMs WHERE id = :id")
    suspend fun setConversationPinned(id: String, pinned: Boolean, nowMs: Long)

    @Query("UPDATE conversations SET isArchived = :archived, isPinned = CASE WHEN :archived = 1 THEN 0 ELSE isPinned END, updatedAtMs = :nowMs WHERE id = :id")
    suspend fun setConversationArchived(id: String, archived: Boolean, nowMs: Long)

    @Query("UPDATE conversations SET isMuted = :muted, updatedAtMs = :nowMs WHERE id = :id")
    suspend fun setConversationMuted(id: String, muted: Boolean, nowMs: Long)

    @Query("UPDATE conversations SET markedUnread = :markedUnread, updatedAtMs = :nowMs WHERE id = :id")
    suspend fun setConversationMarkedUnread(id: String, markedUnread: Boolean, nowMs: Long)

    @Query("UPDATE conversations SET customNickname = :nickname, updatedAtMs = :nowMs WHERE id = :id")
    suspend fun setConversationCustomNickname(id: String, nickname: String?, nowMs: Long)

    @Query("UPDATE conversations SET autoDeleteSeconds = :seconds, updatedAtMs = :nowMs WHERE id = :id")
    suspend fun setConversationAutoDeleteSeconds(id: String, seconds: Int, nowMs: Long)

    @Query("UPDATE conversations SET title = :title, peerIp = :peerIp, updatedAtMs = :nowMs WHERE id = :id")
    suspend fun updateConversationPeerIdentity(id: String, title: String, peerIp: String?, nowMs: Long)

    @Query("UPDATE conversations SET title = :title, description = :description, avatarEmoji = :avatarEmoji, updatedAtMs = :nowMs WHERE id = :id")
    suspend fun updateGroupMetadata(id: String, title: String, description: String, avatarEmoji: String?, nowMs: Long)

    @Query("UPDATE conversations SET inviteCode = :inviteCode, updatedAtMs = :nowMs WHERE id = :id")
    suspend fun updateGroupInviteCode(id: String, inviteCode: String, nowMs: Long)

    @Query("UPDATE conversations SET draftText = :draftText WHERE id = :id")
    suspend fun updateConversationDraft(id: String, draftText: String)

    @Query("UPDATE conversations SET unreadCount = 0, markedUnread = 0 WHERE id = :id")
    suspend fun clearConversationUnread(id: String)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: String)

    @Query("DELETE FROM conversations")
    suspend fun deleteAllConversations()

    @Query("SELECT * FROM participants")
    fun observeAllParticipants(): Flow<List<ChatParticipantEntity>>

    @Query("SELECT * FROM participants WHERE conversationId = :conversationId")
    fun observeParticipantsForConversation(conversationId: String): Flow<List<ChatParticipantEntity>>

    @Query("SELECT * FROM participants WHERE conversationId = :conversationId")
    suspend fun getParticipantsForConversation(conversationId: String): List<ChatParticipantEntity>

    @Query("SELECT * FROM participants WHERE peerId = :peerId LIMIT 1")
    suspend fun findAnyParticipantByPeerId(peerId: String): ChatParticipantEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertParticipant(participant: ChatParticipantEntity)

    @Query("UPDATE participants SET isOnline = :isOnline, lastActiveAtMs = :lastActiveAtMs, clientIp = COALESCE(:clientIp, clientIp) WHERE peerId = :peerId")
    suspend fun updatePeerPresence(peerId: String, isOnline: Boolean, lastActiveAtMs: Long, clientIp: String?)

    @Query("UPDATE participants SET isOnline = :isOnline, lastActiveAtMs = :lastActiveAtMs WHERE peerId = 'host' AND conversationId IN (:conversationIds)")
    suspend fun updateHostPresenceInConversations(conversationIds: List<String>, isOnline: Boolean, lastActiveAtMs: Long)

    @Query("UPDATE participants SET displayName = :displayName, lastActiveAtMs = :nowMs WHERE peerId = :peerId")
    suspend fun updatePeerDisplayName(peerId: String, displayName: String, nowMs: Long)

    @Query("UPDATE participants SET isOnline = 0 WHERE peerId != 'host'")
    suspend fun markAllGuestsOffline()

    @Query("SELECT * FROM participants WHERE conversationId = :conversationId AND peerId = :peerId LIMIT 1")
    suspend fun getParticipant(conversationId: String, peerId: String): ChatParticipantEntity?

    @Query("SELECT * FROM participants WHERE peerId != 'host' ORDER BY lastActiveAtMs DESC")
    suspend fun getAllGuestParticipantsOrdered(): List<ChatParticipantEntity>

    @Query("UPDATE participants SET role = :role WHERE conversationId = :conversationId AND peerId = :peerId")
    suspend fun setParticipantRole(conversationId: String, peerId: String, role: String)

    @Query("UPDATE participants SET isMuted = :muted WHERE conversationId = :conversationId AND peerId = :peerId")
    suspend fun setParticipantMuted(conversationId: String, peerId: String, muted: Boolean)

    @Query("UPDATE participants SET isBlocked = :blocked WHERE conversationId = :conversationId AND peerId = :peerId")
    suspend fun setParticipantBlocked(conversationId: String, peerId: String, blocked: Boolean)

    @Query("DELETE FROM participants WHERE conversationId = :conversationId AND peerId = :peerId")
    suspend fun deleteParticipant(conversationId: String, peerId: String)

    @Query("DELETE FROM participants WHERE conversationId = :conversationId")
    suspend fun deleteParticipantsForConversation(conversationId: String)

    @Query("DELETE FROM participants")
    suspend fun deleteAllParticipants()

    @Query(
        """
        SELECT * FROM (
            SELECT * FROM messages
            WHERE conversationId = :conversationId
            ORDER BY createdAtMs DESC
            LIMIT :limit
        )
        ORDER BY createdAtMs ASC
        """,
    )
    fun observeRecentMessages(conversationId: String, limit: Int): Flow<List<ChatMessageEntity>>

    @Query(
        """
        SELECT * FROM messages
        WHERE conversationId = :conversationId AND isPinned = 1 AND isDeleted = 0
        ORDER BY createdAtMs DESC
        """,
    )
    suspend fun getPinnedMessages(conversationId: String): List<ChatMessageEntity>

    @Query(
        """
        SELECT DISTINCT m.* FROM messages m
        LEFT JOIN attachments a ON a.messageId = m.id
        WHERE m.conversationId = :conversationId
          AND m.isDeleted = 0
          AND (
            m.body LIKE '%' || :query || '%' ESCAPE '\'
            OR m.senderName LIKE '%' || :query || '%' ESCAPE '\'
            OR a.fileName LIKE '%' || :query || '%' ESCAPE '\'
            OR a.caption LIKE '%' || :query || '%' ESCAPE '\'
          )
        ORDER BY m.createdAtMs DESC
        LIMIT :limit
        """,
    )
    suspend fun searchMessagesInConversation(
        conversationId: String,
        query: String,
        limit: Int = 80,
    ): List<ChatMessageEntity>

    @Query(
        """
        SELECT * FROM (
            SELECT * FROM messages
            WHERE conversationId = :conversationId AND createdAtMs < :beforeCreatedAtMs
            ORDER BY createdAtMs DESC
            LIMIT :limit
        )
        ORDER BY createdAtMs ASC
        """,
    )
    suspend fun getMessagesBefore(
        conversationId: String,
        beforeCreatedAtMs: Long,
        limit: Int,
    ): List<ChatMessageEntity>

    @Query(
        """
        SELECT * FROM (
            SELECT * FROM messages
            WHERE conversationId = :conversationId
            ORDER BY createdAtMs DESC
            LIMIT :limit
        )
        ORDER BY createdAtMs ASC
        """,
    )
    suspend fun getLatestMessages(conversationId: String, limit: Int): List<ChatMessageEntity>

    @Query(
        """
        SELECT * FROM messages
        WHERE conversationId = :conversationId
          AND createdAtMs > :afterCreatedAtMs
        ORDER BY createdAtMs ASC
        LIMIT :limit
        """,
    )
    suspend fun getMessagesAfter(
        conversationId: String,
        afterCreatedAtMs: Long,
        limit: Int = 200,
    ): List<ChatMessageEntity>

    @Query(
        """
        SELECT * FROM messages
        WHERE senderId = :senderId
          AND status IN ('SENDING', 'FAILED')
        ORDER BY createdAtMs ASC
        """,
    )
    suspend fun getUnsentOutgoingMessages(senderId: String): List<ChatMessageEntity>

    @Query("SELECT COALESCE(MAX(createdAtMs), 0) FROM messages WHERE conversationId = :conversationId AND status NOT IN ('SENDING', 'FAILED', 'SCHEDULED')")
    suspend fun getLastSyncedTimestamp(conversationId: String): Long

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAtMs DESC LIMIT 1")
    suspend fun getMostRecentMessage(conversationId: String): ChatMessageEntity?

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId AND clientMsgId = :clientMsgId LIMIT 1")
    suspend fun findMessageByClientId(conversationId: String, clientMsgId: String): ChatMessageEntity?

    @Query("SELECT * FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessageById(messageId: String): ChatMessageEntity?

    @Query("SELECT * FROM messages WHERE status = 'SCHEDULED' AND scheduledForMs IS NOT NULL AND scheduledForMs <= :nowMs ORDER BY scheduledForMs ASC")
    suspend fun getDueScheduledMessages(nowMs: Long): List<ChatMessageEntity>

    @Query("SELECT * FROM messages WHERE status = 'SCHEDULED' AND sendWhenOnline = 1 AND conversationId = :conversationId ORDER BY createdAtMs ASC")
    suspend fun getSendWhenOnlineMessagesForConversation(conversationId: String): List<ChatMessageEntity>

    @Query("SELECT * FROM messages WHERE expiresAtMs IS NOT NULL AND expiresAtMs <= :nowMs")
    suspend fun getExpiredMessages(nowMs: Long): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessageIgnore(message: ChatMessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: ChatMessageEntity)

    @Update
    suspend fun updateMessage(message: ChatMessageEntity)

    @Query("UPDATE messages SET body = :body, isEdited = 1, editedAtMs = :editedAtMs WHERE id = :messageId")
    suspend fun updateMessageEdited(messageId: String, body: String, editedAtMs: Long)

    @Query("UPDATE messages SET status = :status WHERE id = :messageId")
    suspend fun setMessageStatus(messageId: String, status: String)

    @Query("UPDATE messages SET hiddenForPeerIds = :hiddenIds WHERE id = :messageId")
    suspend fun updateMessageHiddenForPeers(messageId: String, hiddenIds: String)

    @Query("UPDATE messages SET isDeleted = 1, isPinned = 0, body = 'Message deleted' WHERE id = :messageId")
    suspend fun markMessageDeletedForEveryone(messageId: String)

    @Query("UPDATE messages SET isPinned = :pinned WHERE id = :messageId")
    suspend fun setMessagePinned(messageId: String, pinned: Boolean)

    @Query("UPDATE messages SET status = :status, createdAtMs = :createdAtMs, scheduledForMs = NULL, sendWhenOnline = 0, expiresAtMs = :expiresAtMs WHERE id = :messageId")
    suspend fun markScheduledOrQueuedMessageDispatched(
        messageId: String,
        status: String,
        createdAtMs: Long,
        expiresAtMs: Long?,
    )

    @Query("DELETE FROM messages WHERE id = :messageId")
    suspend fun deleteMessageById(messageId: String)

    @Query(
        """
        UPDATE messages
        SET status = 'DELIVERED', deliveredAtMs = COALESCE(deliveredAtMs, :deliveredAtMs)
        WHERE conversationId = :conversationId
          AND id IN (:messageIds)
          AND status IN ('SENDING', 'SENT')
        """,
    )
    suspend fun markMessagesDelivered(
        conversationId: String,
        messageIds: List<String>,
        deliveredAtMs: Long,
    ): Int

    @Query(
        """
        UPDATE messages
        SET status = 'READ',
            deliveredAtMs = COALESCE(deliveredAtMs, :readAtMs),
            readAtMs = COALESCE(readAtMs, :readAtMs)
        WHERE conversationId = :conversationId
          AND id IN (:messageIds)
          AND status IN ('SENDING', 'SENT', 'DELIVERED')
        """,
    )
    suspend fun markSpecificMessagesRead(
        conversationId: String,
        messageIds: List<String>,
        readAtMs: Long,
    ): Int

    @Query(
        """
        UPDATE messages
        SET status = 'READ',
            deliveredAtMs = COALESCE(deliveredAtMs, :readAtMs),
            readAtMs = COALESCE(readAtMs, :readAtMs)
        WHERE conversationId = :conversationId
          AND senderId != :readerId
          AND createdAtMs <= :upToCreatedAtMs
          AND status IN ('SENT', 'DELIVERED')
        """,
    )
    suspend fun markIncomingMessagesRead(
        conversationId: String,
        readerId: String,
        upToCreatedAtMs: Long,
        readAtMs: Long,
    ): Int

    @Query(
        """
        SELECT id FROM messages
        WHERE conversationId = :conversationId
          AND senderId != :readerId
          AND createdAtMs <= :upToCreatedAtMs
          AND status IN ('SENT', 'DELIVERED')
        """,
    )
    suspend fun getUnreadIncomingMessageIds(
        conversationId: String,
        readerId: String,
        upToCreatedAtMs: Long,
    ): List<String>

    @Query("SELECT * FROM reactions WHERE conversationId = :conversationId")
    fun observeReactionsForConversation(conversationId: String): Flow<List<ChatReactionEntity>>

    @Query("SELECT * FROM reactions WHERE messageId = :messageId ORDER BY createdAtMs ASC")
    suspend fun getReactionsForMessage(messageId: String): List<ChatReactionEntity>

    @Query("SELECT * FROM reactions WHERE conversationId = :conversationId AND messageId IN (:messageIds)")
    suspend fun getReactionsForMessages(conversationId: String, messageIds: List<String>): List<ChatReactionEntity>

    @Query("SELECT * FROM reactions WHERE id = :id LIMIT 1")
    suspend fun getReactionById(id: String): ChatReactionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReaction(reaction: ChatReactionEntity)

    @Query("DELETE FROM reactions WHERE id = :id")
    suspend fun deleteReactionById(id: String)

    @Query("DELETE FROM reactions WHERE messageId = :messageId")
    suspend fun deleteReactionsForMessage(messageId: String)

    @Transaction
    suspend fun replaceReactionsForMessage(messageId: String, reactions: List<ChatReactionEntity>) {
        deleteReactionsForMessage(messageId)
        reactions.forEach { upsertReaction(it) }
    }

    @Query("SELECT * FROM attachments WHERE conversationId = :conversationId")
    fun observeAttachmentsForConversation(conversationId: String): Flow<List<ChatAttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE id = :attachmentId LIMIT 1")
    suspend fun getAttachmentById(attachmentId: String): ChatAttachmentEntity?

    @Query("SELECT * FROM attachments WHERE messageId = :messageId")
    suspend fun getAttachmentsForMessage(messageId: String): List<ChatAttachmentEntity>

    @Query("SELECT * FROM attachments WHERE conversationId = :conversationId AND messageId IN (:messageIds)")
    suspend fun getAttachmentsForMessages(conversationId: String, messageIds: List<String>): List<ChatAttachmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttachment(attachment: ChatAttachmentEntity)

    @Query("UPDATE attachments SET localFilePath = :localFilePath WHERE id = :attachmentId")
    suspend fun updateAttachmentLocalPath(attachmentId: String, localFilePath: String)

    @Query("UPDATE attachments SET viewedByPeer = 1 WHERE id = :attachmentId")
    suspend fun markAttachmentViewedByPeer(attachmentId: String)

    @Query("UPDATE attachments SET messageId = :newMessageId WHERE messageId = :oldMessageId")
    suspend fun reassignAttachmentsMessageId(oldMessageId: String, newMessageId: String)

    @Query("UPDATE reactions SET messageId = :newMessageId WHERE messageId = :oldMessageId")
    suspend fun reassignReactionsMessageId(oldMessageId: String, newMessageId: String)

    @Transaction
    suspend fun reconcileClientMessageWithServer(
        conversationId: String,
        clientMsgId: String,
        serverMsgId: String,
        status: String,
        createdAtMs: Long,
        expiresAtMs: Long?,
    ) {
        val existing = findMessageByClientId(conversationId, clientMsgId) ?: return
        if (existing.id == serverMsgId) {
            updateMessage(
                existing.copy(
                    status = status,
                    createdAtMs = createdAtMs,
                    expiresAtMs = expiresAtMs,
                    scheduledForMs = null,
                    sendWhenOnline = false,
                ),
            )
            return
        }
        val replacement = existing.copy(
            id = serverMsgId,
            status = status,
            createdAtMs = createdAtMs,
            expiresAtMs = expiresAtMs,
            scheduledForMs = null,
            sendWhenOnline = false,
        )
        upsertMessage(replacement)
        reassignAttachmentsMessageId(existing.id, serverMsgId)
        reassignReactionsMessageId(existing.id, serverMsgId)
        deleteMessageById(existing.id)
    }

    @Transaction
    suspend fun reconcileMediaUploadWithServer(
        conversationId: String,
        clientMsgId: String,
        serverMsgId: String,
        serverAttachmentId: String,
        status: String,
        createdAtMs: Long,
        expiresAtMs: Long?,
    ) {
        reconcileClientMessageWithServer(
            conversationId = conversationId,
            clientMsgId = clientMsgId,
            serverMsgId = serverMsgId,
            status = status,
            createdAtMs = createdAtMs,
            expiresAtMs = expiresAtMs,
        )
        val localAtts = getAttachmentsForMessage(serverMsgId)
        val first = localAtts.firstOrNull()
        if (first != null && first.id != serverAttachmentId) {
            deleteAttachmentsForMessage(serverMsgId)
            insertAttachment(first.copy(id = serverAttachmentId, messageId = serverMsgId))
        }
    }

    @Query("SELECT localFilePath FROM attachments WHERE messageId = :messageId")
    suspend fun getAttachmentPathsForMessage(messageId: String): List<String>

    @Query("SELECT localFilePath FROM attachments WHERE conversationId = :conversationId")
    suspend fun getAttachmentPathsForConversation(conversationId: String): List<String>

    @Query("SELECT localFilePath FROM attachments")
    suspend fun getAllAttachmentPaths(): List<String>

    @Query("DELETE FROM attachments WHERE messageId = :messageId")
    suspend fun deleteAttachmentsForMessage(messageId: String)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteMessagesForConversation(conversationId: String)

    @Query("DELETE FROM reactions WHERE conversationId = :conversationId")
    suspend fun deleteReactionsForConversation(conversationId: String)

    @Query("DELETE FROM attachments WHERE conversationId = :conversationId")
    suspend fun deleteAttachmentsForConversation(conversationId: String)

    @Query("DELETE FROM messages")
    suspend fun deleteAllMessages()

    @Query("DELETE FROM reactions")
    suspend fun deleteAllReactions()

    @Query("DELETE FROM attachments")
    suspend fun deleteAllAttachments()

    @Query(
        """
        UPDATE conversations
        SET lastMessageId = :messageId,
            lastMessagePreview = :preview,
            lastMessageAtMs = :createdAtMs,
            unreadCount = unreadCount + :unreadDelta,
            updatedAtMs = :createdAtMs
        WHERE id = :conversationId
        """,
    )
    suspend fun updateConversationLastMessage(
        conversationId: String,
        messageId: String,
        preview: String,
        createdAtMs: Long,
        unreadDelta: Int,
    )

    @Query(
        """
        UPDATE conversations
        SET lastMessagePreview = :preview,
            updatedAtMs = :updatedAtMs
        WHERE id = :conversationId
        """,
    )
    suspend fun updateConversationPreviewOnly(
        conversationId: String,
        preview: String,
        updatedAtMs: Long,
    )

    @Transaction
    suspend fun insertMessageAndUpdateConversation(
        message: ChatMessageEntity,
        preview: String,
        incrementUnread: Boolean,
        updateLastMessage: Boolean = true,
    ): Boolean {
        val rowId = insertMessageIgnore(message)
        if (rowId == -1L) return false
        if (updateLastMessage) {
            updateConversationLastMessage(
                conversationId = message.conversationId,
                messageId = message.id,
                preview = preview,
                createdAtMs = message.createdAtMs,
                unreadDelta = if (incrementUnread) 1 else 0,
            )
        }
        return true
    }

    @Transaction
    suspend fun insertMediaMessageTransaction(
        message: ChatMessageEntity,
        attachment: ChatAttachmentEntity,
        preview: String,
        incrementUnread: Boolean,
        updateLastMessage: Boolean = true,
    ): Boolean {
        val inserted = insertMessageAndUpdateConversation(
            message = message,
            preview = preview,
            incrementUnread = incrementUnread,
            updateLastMessage = updateLastMessage,
        )
        if (!inserted) return false
        insertAttachment(attachment)
        return true
    }

    @Transaction
    suspend fun deleteMessageCascadeForEveryone(messageId: String): List<String> {
        val paths = getAttachmentPathsForMessage(messageId)
        deleteAttachmentsForMessage(messageId)
        deleteReactionsForMessage(messageId)
        markMessageDeletedForEveryone(messageId)
        return paths
    }

    @Transaction
    suspend fun hardDeleteMessageCascade(messageId: String): List<String> {
        val paths = getAttachmentPathsForMessage(messageId)
        deleteAttachmentsForMessage(messageId)
        deleteReactionsForMessage(messageId)
        deleteMessageById(messageId)
        return paths
    }

    @Transaction
    suspend fun deleteConversationCascade(conversationId: String): List<String> {
        val paths = getAttachmentPathsForConversation(conversationId)
        deleteAttachmentsForConversation(conversationId)
        deleteReactionsForConversation(conversationId)
        deleteMessagesForConversation(conversationId)
        deleteParticipantsForConversation(conversationId)
        deleteConversation(conversationId)
        return paths
    }

    @Transaction
    suspend fun clearAllChatHistoryCascade(): List<String> {
        val paths = getAllAttachmentPaths()
        deleteAllAttachments()
        deleteAllReactions()
        deleteAllMessages()
        deleteAllParticipants()
        deleteAllConversations()
        return paths
    }

    @Query("SELECT * FROM chat_preferences WHERE `key` = :key LIMIT 1")
    suspend fun getSettings(key: String): ChatSettingsEntity?

    @Query("SELECT * FROM chat_preferences WHERE `key` = :key LIMIT 1")
    fun observeSettings(key: String): Flow<ChatSettingsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: ChatSettingsEntity)
}

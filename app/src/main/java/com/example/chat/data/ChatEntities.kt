package com.example.chat.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "conversations",
    indices = [
        Index(value = ["lastMessageAtMs"]),
        Index(value = ["isArchived", "isPinned", "lastMessageAtMs"]),
        Index(value = ["peerId"]),
    ],
)
data class ChatConversationEntity(
    @PrimaryKey val id: String,
    val type: String,
    val title: String,
    val peerId: String?,
    val peerIp: String?,
    val avatarColorIndex: Int,
    val avatarEmoji: String? = null,
    val customNickname: String? = null,
    val description: String = "",
    val lastMessageId: String? = null,
    val lastMessagePreview: String = "",
    val lastMessageAtMs: Long = 0L,
    val unreadCount: Int = 0,
    val markedUnread: Boolean = false,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isMuted: Boolean = false,
    val autoDeleteSeconds: Int = 0,
    val inviteCode: String? = null,
    val draftText: String = "",
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

@Entity(
    tableName = "participants",
    indices = [
        Index(value = ["conversationId"]),
        Index(value = ["peerId"]),
    ],
)
data class ChatParticipantEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val peerId: String,
    val displayName: String,
    val clientIp: String? = null,
    val role: String = "MEMBER",
    val avatarColorIndex: Int = 0,
    val isOnline: Boolean = false,
    val lastActiveAtMs: Long = 0L,
    val isMuted: Boolean = false,
    val isBlocked: Boolean = false,
    val joinedAtMs: Long,
)

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["conversationId", "createdAtMs"]),
        Index(value = ["conversationId", "clientMsgId"], unique = true),
    ],
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val clientMsgId: String,
    val conversationId: String,
    val senderId: String,
    val senderName: String,
    val senderRole: String,
    val messageType: String,
    val body: String,
    val status: String,
    val replyToMessageId: String? = null,
    val replyPreviewText: String? = null,
    val replySenderName: String? = null,
    val forwardedFromName: String? = null,
    val topicName: String? = null,
    val isEdited: Boolean = false,
    val editedAtMs: Long? = null,
    val isDeleted: Boolean = false,
    val isPinned: Boolean = false,
    val isSilent: Boolean = false,
    val scheduledForMs: Long? = null,
    val expiresAtMs: Long? = null,
    val createdAtMs: Long,
    val deliveredAtMs: Long? = null,
    val readAtMs: Long? = null,
    val hiddenForPeerIds: String = "",
    val sendWhenOnline: Boolean = false,
)

@Entity(
    tableName = "reactions",
    indices = [
        Index(value = ["messageId"]),
        Index(value = ["conversationId"]),
    ],
)
data class ChatReactionEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val conversationId: String,
    val actorId: String,
    val actorName: String,
    val emoji: String,
    val createdAtMs: Long,
)

@Entity(
    tableName = "attachments",
    indices = [
        Index(value = ["messageId"]),
        Index(value = ["conversationId"]),
    ],
)
data class ChatAttachmentEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val conversationId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localFilePath: String,
    val thumbnailPath: String? = null,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val caption: String = "",
    val isViewOnce: Boolean = false,
    val viewedByPeer: Boolean = false,
    val createdAtMs: Long,
)

@Entity(tableName = "chat_preferences")
data class ChatSettingsEntity(
    @PrimaryKey val key: String,
    val wallpaperId: String = "midnight",
    val bubbleStyle: String = "modern",
    val fontScale: Float = 1.0f,
    val hostNickname: String = "",
    val hostAvatarEmoji: String? = null,
    val notificationsEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
)

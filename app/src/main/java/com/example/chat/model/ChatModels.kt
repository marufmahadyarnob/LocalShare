package com.example.chat.model

enum class ConversationType {
    DIRECT,
    GROUP,
}

enum class ParticipantRole {
    HOST,
    ADMIN,
    MEMBER,
}

enum class SenderRole {
    HOST,
    GUEST,
    SYSTEM,
}

enum class ChatMessageType {
    TEXT,
    IMAGE,
    VIDEO,
    AUDIO,
    VOICE,
    FILE,
    STICKER,
    GIF,
    POLL,
    SYSTEM,
}

enum class ChatMessageStatus {
    SENDING,
    SENT,
    DELIVERED,
    READ,
    FAILED,
    SCHEDULED,
}

data class ChatAttachment(
    val id: String,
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
    val createdAtMs: Long = 0L,
)

data class ChatReaction(
    val id: String,
    val messageId: String,
    val actorId: String,
    val actorName: String,
    val emoji: String,
    val createdAtMs: Long,
)

data class ChatMessage(
    val id: String,
    val clientMsgId: String,
    val conversationId: String,
    val senderId: String,
    val senderName: String,
    val senderRole: SenderRole,
    val messageType: ChatMessageType = ChatMessageType.TEXT,
    val body: String,
    val status: ChatMessageStatus = ChatMessageStatus.SENT,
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
    val hiddenForPeerIds: Set<String> = emptySet(),
    val sendWhenOnline: Boolean = false,
    val reactions: List<ChatReaction> = emptyList(),
    val attachments: List<ChatAttachment> = emptyList(),
) {
    fun isHiddenFor(viewerPeerId: String): Boolean {
        return viewerPeerId.isNotBlank() && hiddenForPeerIds.contains(viewerPeerId)
    }

    val primaryAttachment: ChatAttachment?
        get() = attachments.firstOrNull()
}

data class ChatParticipant(
    val id: String,
    val conversationId: String,
    val peerId: String,
    val displayName: String,
    val clientIp: String? = null,
    val role: ParticipantRole = ParticipantRole.MEMBER,
    val avatarColorIndex: Int = 0,
    val isOnline: Boolean = false,
    val lastActiveAtMs: Long = 0L,
    val isTyping: Boolean = false,
    val isMuted: Boolean = false,
    val isBlocked: Boolean = false,
    val joinedAtMs: Long = 0L,
)

data class ChatConversation(
    val id: String,
    val type: ConversationType = ConversationType.DIRECT,
    val title: String,
    val peerId: String? = null,
    val peerIp: String? = null,
    val avatarColorIndex: Int = 0,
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
    val isOnline: Boolean = false,
    val lastActiveAtMs: Long = 0L,
    val autoDeleteSeconds: Int = 0,
    val inviteCode: String? = null,
    val draftText: String = "",
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
) {
    val effectiveTitle: String
        get() = customNickname?.takeIf { it.isNotBlank() } ?: title
}

data class LocalSticker(
    val id: String,
    val emoji: String,
    val label: String,
    val accentHex: Long,
)

object ChatStickers {
    val catalog: List<LocalSticker> = listOf(
        LocalSticker("stk_wave", "👋", "Hello!", 0xFF3B82F6),
        LocalSticker("stk_heart", "❤️", "Love it", 0xFFEC4899),
        LocalSticker("stk_fire", "🔥", "Awesome", 0xFFF59E0B),
        LocalSticker("stk_laugh", "😂", "Haha", 0xFF10B981),
        LocalSticker("stk_thumbs", "👍", "Agreed", 0xFF06B6D4),
        LocalSticker("stk_party", "🎉", "Congrats!", 0xFF8B5CF6),
        LocalSticker("stk_rocket", "🚀", "Let's go!", 0xFF60A5FA),
        LocalSticker("stk_coffee", "☕", "Break time", 0xFFD97706),
        LocalSticker("stk_hundred", "💯", "100%", 0xFFEF4444),
        LocalSticker("stk_sparkles", "✨", "Nice!", 0xFF34D399),
    )

    val quickReactions: List<String> = listOf("❤️", "👍", "😂", "😮", "😢", "🔥", "🎉", "👏")

    val autoDeletePresets: List<Pair<Int, String>> = listOf(
        0 to "Off",
        300 to "5 minutes",
        3600 to "1 hour",
        86400 to "24 hours",
        604800 to "7 days",
    )

    fun findById(id: String?): LocalSticker? = catalog.firstOrNull { it.id == id }
}

object ChatIds {
    const val HOST_PEER_ID = "host"
    const val GLOBAL_SETTINGS_KEY = "global"

    fun sanitizePeerId(raw: String?): String {
        val clean = raw.orEmpty()
            .trim()
            .replace(Regex("[^A-Za-z0-9_-]"), "")
            .take(48)
        return if (clean.isBlank()) "" else clean
    }

    fun directConversationId(peerId: String): String {
        val clean = sanitizePeerId(peerId)
        require(clean.isNotEmpty()) { "Invalid peerId" }
        return "dm_$clean"
    }

    fun sanitizeGuestName(raw: String?, fallback: String = "Guest"): String {
        val clean = raw.orEmpty()
            .replace("\u0000", "")
            .replace(Regex("[\\p{Cntrl}]"), " ")
            .trim()
            .take(36)
        return clean.ifBlank { fallback }
    }

    fun avatarColorIndexFor(seed: String): Int {
        return (seed.hashCode() and 0x7FFFFFFF) % 6
    }

    fun parseHiddenPeerIds(raw: String): Set<String> {
        if (raw.isBlank()) return emptySet()
        return raw.split(',').mapNotNull { it.trim().takeIf(String::isNotEmpty) }.toSet()
    }

    fun encodeHiddenPeerIds(ids: Set<String>): String {
        return ids.filter { it.isNotBlank() }.distinct().joinToString(",")
    }

    fun groupConversationId(seed: String): String {
        val clean = sanitizePeerId(seed).take(24)
        return "grp_${clean.ifBlank { java.util.UUID.randomUUID().toString().replace("-", "").take(12) }}"
    }

    fun generateInviteCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val random = java.security.SecureRandom()
        return buildString(6) {
            repeat(6) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
    }
}

enum class ChatWallpaper(val id: String, val label: String) {
    MIDNIGHT("midnight", "Midnight"),
    OCEAN("ocean", "Deep Ocean"),
    AURORA("aurora", "Aurora"),
    PLUM("plum", "Velvet Plum"),
    SLATE("slate", "Carbon Slate"),
    ;

    companion object {
        fun fromId(id: String?): ChatWallpaper =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: MIDNIGHT
    }
}

enum class ChatBubbleStyle(val id: String, val label: String) {
    MODERN("modern", "Modern"),
    CLASSIC("classic", "Classic"),
    MINIMAL("minimal", "Minimal"),
    ;

    companion object {
        fun fromId(id: String?): ChatBubbleStyle =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: MODERN
    }
}

data class ChatPreferences(
    val wallpaperId: String = ChatWallpaper.MIDNIGHT.id,
    val bubbleStyle: String = ChatBubbleStyle.MODERN.id,
    val fontScale: Float = 1.0f,
    val hostNickname: String = "",
    val hostAvatarEmoji: String? = null,
    val notificationsEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
) {
    val wallpaper: ChatWallpaper
        get() = ChatWallpaper.fromId(wallpaperId)

    val style: ChatBubbleStyle
        get() = ChatBubbleStyle.fromId(bubbleStyle)
}



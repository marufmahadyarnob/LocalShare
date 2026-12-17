package com.example.p2p

import com.example.chat.model.ChatAttachment
import com.example.chat.model.ChatConversation
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatMessageStatus
import com.example.chat.model.ChatMessageType
import com.example.chat.model.ChatParticipant
import com.example.chat.model.ChatReaction
import com.example.chat.model.ConversationType
import com.example.chat.model.ParticipantRole
import com.example.chat.model.SenderRole
import com.example.security.SecurityValidator
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Encodes, wraps, and validates Chat protocol JSON envelopes carried inside
 * [P2pProtocol.TYPE_CHAT_ENVELOPE] control frames.
 */
object P2pChatProtocol {

    const val TYPE_CHAT_SYNC_REQ = "chat_sync_req"
    const val TYPE_CHAT_SYNC_RESP = "chat_sync_resp"
    const val MAX_SYNC_BATCH_MESSAGES = 40

    fun wrapEnvelope(envelope: JSONObject): JSONObject {
        return JSONObject().put("envelope", envelope)
    }

    fun unwrapEnvelope(frame: JSONObject): JSONObject? {
        return frame.optJSONObject("envelope")
    }

    fun buildSyncRequest(
        sinceByConversation: Map<String, Long>,
        limitPerConversation: Int = 200,
    ): JSONObject {
        val mapObj = JSONObject()
        sinceByConversation.forEach { (convId, ts) ->
            val cleanId = convId.trim()
            if (cleanId.isNotEmpty() && ts > 0L) {
                mapObj.put(cleanId, ts)
            }
        }
        return JSONObject()
            .put("type", TYPE_CHAT_SYNC_REQ)
            .put("sinceByConversation", mapObj)
            .put("limitPerConversation", limitPerConversation.coerceIn(10, 500))
    }

    fun buildSyncResponseChunk(
        conversations: JSONArray,
        participantsByConversation: JSONObject,
        messages: JSONArray,
        hostName: String,
        isFinal: Boolean,
        batchIndex: Int,
    ): JSONObject {
        return JSONObject()
            .put("type", TYPE_CHAT_SYNC_RESP)
            .put("hostName", hostName)
            .put("conversations", conversations)
            .put("participantsByConversation", participantsByConversation)
            .put("messages", messages)
            .put("isFinal", isFinal)
            .put("batchIndex", batchIndex)
            .put("serverTimeMs", System.currentTimeMillis())
    }

    fun parseConversation(obj: JSONObject, fallbackIp: String? = null): ChatConversation? {
        val id = obj.optString("id", "").trim()
        if (id.isEmpty() || id.length > 96) return null
        val type = ConversationType.entries.firstOrNull {
            it.name.equals(obj.optString("type", "DIRECT"), ignoreCase = true)
        } ?: ConversationType.DIRECT
        val title = ChatIds.sanitizeGuestName(obj.optString("title", ""), fallback = "Chat")
        val peerId = obj.optString("peerId", "").trim().takeIf { it.isNotEmpty() }
            ?.let { ChatIds.sanitizePeerId(it) }
            ?.takeIf { it.isNotEmpty() }
        val now = System.currentTimeMillis()
        val lastAt = obj.optLong("lastMessageAtMs", 0L).coerceAtLeast(0L)
        val lastActive = obj.optLong("lastActiveAtMs", lastAt).coerceAtLeast(0L)
        return ChatConversation(
            id = id,
            type = type,
            title = title,
            peerId = peerId,
            peerIp = fallbackIp,
            avatarColorIndex = obj.optInt("avatarColorIndex", ChatIds.avatarColorIndexFor(id)),
            avatarEmoji = obj.optString("avatarEmoji", "").trim().take(8).takeIf { it.isNotEmpty() },
            description = obj.optString("description", "").replace("\u0000", "").trim().take(240),
            lastMessagePreview = obj.optString("lastMessagePreview", "").trim().take(90),
            lastMessageAtMs = lastAt,
            unreadCount = 0,
            markedUnread = false,
            isPinned = false,
            isArchived = false,
            isMuted = false,
            isOnline = obj.optBoolean("isOnline", false),
            lastActiveAtMs = lastActive,
            autoDeleteSeconds = obj.optInt("autoDeleteSeconds", 0).coerceAtLeast(0),
            inviteCode = obj.optString("inviteCode", "").trim().take(12).takeIf { it.isNotEmpty() },
            createdAtMs = lastAt.takeIf { it > 0L } ?: now,
            updatedAtMs = maxOf(lastAt, lastActive).takeIf { it > 0L } ?: now,
        )
    }

    fun parseConversations(arr: JSONArray?, fallbackIp: String? = null): List<ChatConversation> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseConversation(obj, fallbackIp)?.let { add(it) }
            }
        }
    }

    fun parseParticipant(conversationId: String, obj: JSONObject): ChatParticipant? {
        val rawPeerId = obj.optString("peerId", "").trim()
        val peerId = if (rawPeerId == ChatIds.HOST_PEER_ID) ChatIds.HOST_PEER_ID else ChatIds.sanitizePeerId(rawPeerId)
        if (peerId.isEmpty()) return null
        val displayName = ChatIds.sanitizeGuestName(obj.optString("displayName", ""), fallback = if (peerId == ChatIds.HOST_PEER_ID) "Host" else "Guest")
        val role = ParticipantRole.entries.firstOrNull {
            it.name.equals(obj.optString("role", "MEMBER"), ignoreCase = true)
        } ?: ParticipantRole.MEMBER
        return ChatParticipant(
            id = "$conversationId:$peerId",
            conversationId = conversationId,
            peerId = peerId,
            displayName = displayName,
            role = role,
            avatarColorIndex = obj.optInt("avatarColorIndex", ChatIds.avatarColorIndexFor(peerId)),
            isOnline = obj.optBoolean("isOnline", false),
            lastActiveAtMs = obj.optLong("lastActiveAtMs", 0L).coerceAtLeast(0L),
            isMuted = obj.optBoolean("isMuted", false),
            isBlocked = false,
            joinedAtMs = obj.optLong("lastActiveAtMs", System.currentTimeMillis()),
        )
    }

    fun parseParticipants(conversationId: String, arr: JSONArray?): List<ChatParticipant> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseParticipant(conversationId, obj)?.let { add(it) }
            }
        }
    }

    fun parseParticipantsMap(obj: JSONObject?): Map<String, List<ChatParticipant>> {
        if (obj == null) return emptyMap()
        val map = LinkedHashMap<String, List<ChatParticipant>>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val convId = keys.next()
            val arr = obj.optJSONArray(convId)
            val list = parseParticipants(convId, arr)
            if (list.isNotEmpty()) {
                map[convId] = list
            }
        }
        return map
    }

    fun parseReaction(messageId: String, obj: JSONObject): ChatReaction? {
        val actorId = obj.optString("actorId", "").trim()
        val emoji = obj.optString("emoji", "").trim().take(16)
        if (actorId.isEmpty() || emoji.isEmpty()) return null
        return ChatReaction(
            id = obj.optString("id", "").trim().ifEmpty { "$messageId:$actorId:$emoji" },
            messageId = messageId,
            actorId = actorId,
            actorName = ChatIds.sanitizeGuestName(obj.optString("actorName", ""), fallback = "User"),
            emoji = emoji,
            createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
        )
    }

    fun parseReactions(messageId: String, arr: JSONArray?): List<ChatReaction> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseReaction(messageId, obj)?.let { add(it) }
            }
        }
    }

    fun parseAttachment(conversationId: String, messageId: String, createdAtMs: Long, obj: JSONObject): ChatAttachment? {
        val id = obj.optString("id", "").trim()
        if (id.isEmpty() || id.length > 96) return null
        val rawName = obj.optString("fileName", "attachment").trim()
        val fileName = SecurityValidator.sanitizeFilename(rawName)
        val mimeType = obj.optString("mimeType", "application/octet-stream")
            .trim()
            .take(96)
            .ifBlank { "application/octet-stream" }
        val sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L)
        return ChatAttachment(
            id = id,
            messageId = messageId,
            conversationId = conversationId,
            fileName = fileName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            localFilePath = "",
            durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
            caption = obj.optString("caption", "").replace("\u0000", "").trim().take(1500),
            isViewOnce = obj.optBoolean("isViewOnce", false),
            viewedByPeer = obj.optBoolean("viewedByPeer", false),
            createdAtMs = createdAtMs,
        )
    }

    fun parseMessage(obj: JSONObject): ChatMessage? {
        val id = obj.optString("id", "").trim()
        val convId = obj.optString("conversationId", "").trim()
        if (id.isEmpty() || convId.isEmpty() || id.length > 96 || convId.length > 96) return null

        val clientMsgId = obj.optString("clientMsgId", "").trim().take(80).ifEmpty { UUID.randomUUID().toString() }
        val rawSenderId = obj.optString("senderId", "").trim()
        val senderId = when (rawSenderId) {
            ChatIds.HOST_PEER_ID, "system" -> rawSenderId
            else -> ChatIds.sanitizePeerId(rawSenderId).ifEmpty { return null }
        }
        val senderRole = SenderRole.entries.firstOrNull {
            it.name.equals(obj.optString("senderRole", "GUEST"), ignoreCase = true)
        } ?: SenderRole.GUEST
        val msgType = ChatMessageType.entries.firstOrNull {
            it.name.equals(obj.optString("messageType", "TEXT"), ignoreCase = true)
        } ?: ChatMessageType.TEXT
        val status = ChatMessageStatus.entries.firstOrNull {
            it.name.equals(obj.optString("status", "SENT"), ignoreCase = true)
        } ?: ChatMessageStatus.SENT

        val createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()).coerceAtLeast(0L)
        val attsArr = obj.optJSONArray("attachments")
        val attachments = buildList {
            if (attsArr != null) {
                for (i in 0 until attsArr.length()) {
                    val attObj = attsArr.optJSONObject(i) ?: continue
                    parseAttachment(convId, id, createdAtMs, attObj)?.let { add(it) }
                }
            }
        }
        val reactions = parseReactions(id, obj.optJSONArray("reactions"))

        return ChatMessage(
            id = id,
            clientMsgId = clientMsgId,
            conversationId = convId,
            senderId = senderId,
            senderName = ChatIds.sanitizeGuestName(obj.optString("senderName", ""), fallback = "User"),
            senderRole = senderRole,
            messageType = msgType,
            body = obj.optString("body", "").replace("\u0000", ""),
            status = status,
            replyToMessageId = obj.optString("replyToMessageId", "").trim().takeIf { it.isNotEmpty() },
            replyPreviewText = obj.optString("replyPreviewText", "").trim().takeIf { it.isNotEmpty() },
            replySenderName = obj.optString("replySenderName", "").trim().takeIf { it.isNotEmpty() },
            forwardedFromName = obj.optString("forwardedFromName", "").trim().takeIf { it.isNotEmpty() },
            topicName = obj.optString("topicName", "").trim().takeIf { it.isNotEmpty() },
            isEdited = obj.optBoolean("isEdited", false),
            editedAtMs = obj.optLong("editedAtMs", 0L).takeIf { it > 0L },
            isDeleted = obj.optBoolean("isDeleted", false),
            isPinned = obj.optBoolean("isPinned", false),
            isSilent = obj.optBoolean("isSilent", false),
            scheduledForMs = obj.optLong("scheduledForMs", 0L).takeIf { it > 0L },
            expiresAtMs = obj.optLong("expiresAtMs", 0L).takeIf { it > 0L },
            createdAtMs = createdAtMs,
            deliveredAtMs = obj.optLong("deliveredAtMs", 0L).takeIf { it > 0L },
            readAtMs = obj.optLong("readAtMs", 0L).takeIf { it > 0L },
            sendWhenOnline = obj.optBoolean("sendWhenOnline", false),
            reactions = reactions,
            attachments = attachments,
        )
    }

    fun parseMessages(arr: JSONArray?): List<ChatMessage> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseMessage(obj)?.let { add(it) }
            }
        }
    }
}

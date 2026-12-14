package com.example.chat

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.chat.model.ChatConversation
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatMessageType
import com.example.chat.model.ChatPreferences
import com.example.chat.model.ConversationType

class ChatNotificationHelper(private val context: Context) {

    companion object {
        const val CHANNEL_MESSAGES_ALERT = "localshare_chat_messages"
        const val CHANNEL_MESSAGES_SILENT = "localshare_chat_silent"
        const val EXTRA_CHAT_CONVERSATION_ID = "extra_chat_conversation_id"
    }

    private var channelsCreated = false

    fun ensureChannels() {
        if (channelsCreated) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val alertChannel = NotificationChannel(
            CHANNEL_MESSAGES_ALERT,
            "Chat Messages",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Incoming messages on LocalShare Chat"
            enableVibration(true)
            setShowBadge(true)
        }
        val silentChannel = NotificationChannel(
            CHANNEL_MESSAGES_SILENT,
            "Silent Chat Messages",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Silent or muted alerts for LocalShare Chat"
            enableVibration(false)
            setSound(null, null)
            setShowBadge(true)
        }
        manager.createNotificationChannel(alertChannel)
        manager.createNotificationChannel(silentChannel)
        channelsCreated = true
    }

    fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun notifyIncomingMessage(
        conversation: ChatConversation,
        message: ChatMessage,
        preferences: ChatPreferences,
        isHostViewingConversation: Boolean,
        isAppForeground: Boolean,
    ) {
        if (!preferences.notificationsEnabled) return
        if (conversation.isMuted || conversation.isArchived) return
        if (isHostViewingConversation && isAppForeground) return
        if (!hasNotificationPermission()) return

        ensureChannels()

        val useSilentChannel = message.isSilent || !preferences.soundEnabled
        val channelId = if (useSilentChannel) CHANNEL_MESSAGES_SILENT else CHANNEL_MESSAGES_ALERT

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CHAT_CONVERSATION_ID, conversation.id)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            conversation.id.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val preview = when (message.messageType) {
            ChatMessageType.IMAGE -> "📷 Photo" + if (message.body.isNotBlank()) ": ${message.body}" else ""
            ChatMessageType.VIDEO -> "🎥 Video" + if (message.body.isNotBlank()) ": ${message.body}" else ""
            ChatMessageType.VOICE -> "🎤 Voice message"
            ChatMessageType.AUDIO -> "🎵 Audio"
            ChatMessageType.FILE -> "📎 ${message.primaryAttachment?.fileName ?: "File"}"
            ChatMessageType.GIF -> "🖼️ GIF"
            ChatMessageType.STICKER -> "✨ Sticker"
            else -> message.body
        }.take(160)

        val title = if (conversation.type == ConversationType.GROUP) {
            "${conversation.effectiveTitle} • ${message.senderName}"
        } else {
            conversation.effectiveTitle
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_localshare)
            .setContentTitle(title)
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(if (useSilentChannel) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (message.isSilent || !preferences.soundEnabled) {
            builder.setSilent(true)
        }
        if (!preferences.vibrationEnabled || message.isSilent) {
            builder.setVibrate(longArrayOf(0L))
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationIdFor(conversation.id), builder.build())
        }
    }

    fun cancelConversationNotification(conversationId: String) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(notificationIdFor(conversationId))
        }
    }

    fun cancelAll() {
        runCatching {
            NotificationManagerCompat.from(context).cancelAll()
        }
    }

    private fun notificationIdFor(conversationId: String): Int {
        return 2000 + (conversationId.hashCode() and 0x7FFF)
    }
}

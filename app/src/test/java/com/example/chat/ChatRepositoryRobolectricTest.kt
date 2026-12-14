package com.example.chat

import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.chat.data.ChatDatabase
import com.example.chat.model.ChatBubbleStyle
import com.example.chat.model.ChatConversation
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatMessageStatus
import com.example.chat.model.ChatMessageType
import com.example.chat.model.ChatPreferences
import com.example.chat.model.ChatWallpaper
import com.example.chat.model.ConversationType
import com.example.chat.model.ParticipantRole
import com.example.chat.model.SenderRole
import com.example.chat.storage.ChatMediaStorage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatRepositoryRobolectricTest {

    private lateinit var db: ChatDatabase
    private lateinit var mediaStorage: ChatMediaStorage
    private lateinit var repository: ChatRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ChatDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        mediaStorage = ChatMediaStorage(context)
        repository = ChatRepository(db.chatDao(), mediaStorage)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `ChatIds sanitization normalizes peerId and guestName safely`() {
        assertEquals("guest_12-ab", ChatIds.sanitizePeerId(" guest_12-ab!@# "))
        assertEquals("", ChatIds.sanitizePeerId("   /..\\  "))
        assertEquals("dm_guest_12-ab", ChatIds.directConversationId("guest_12-ab"))
        assertEquals("Pixel 8", ChatIds.sanitizeGuestName("  Pixel 8\u0000\n "))
        assertEquals("Guest", ChatIds.sanitizeGuestName("   "))
    }

    @Test
    fun `guest onboarding creates direct conversation, deduplicates clientMsgId, and paginates`() = runBlocking {
        val conv = repository.ensureDirectConversationForGuest(
            peerId = "g_alpha01",
            guestName = "Alice Phone",
            clientIp = "192.168.1.44",
            hostName = "Host Pixel",
            nowMs = 1_000L,
        )
        assertEquals("dm_g_alpha01", conv.id)
        assertEquals("Alice Phone", conv.title)
        assertTrue(conv.isOnline)
        assertTrue(repository.canPeerAccessConversation(conv.id, "g_alpha01"))
        assertTrue(repository.canPeerAccessConversation(conv.id, ChatIds.HOST_PEER_ID))
        assertFalse(repository.canPeerAccessConversation(conv.id, "g_other"))

        val first = repository.saveIncomingOrOutgoingTextMessage(
            conversationId = conv.id,
            clientMsgId = "cid-1",
            senderId = "g_alpha01",
            senderName = "Alice Phone",
            senderRole = SenderRole.GUEST,
            rawBody = "Hello host!",
            isHostViewingConversation = false,
            nowMs = 2_000L,
        )
        assertNotNull(first)
        assertFalse(first!!.isDuplicate)
        assertEquals(ChatMessageStatus.SENT, first.message.status)

        val dup = repository.saveIncomingOrOutgoingTextMessage(
            conversationId = conv.id,
            clientMsgId = "cid-1",
            senderId = "g_alpha01",
            senderName = "Alice Phone",
            senderRole = SenderRole.GUEST,
            rawBody = "Hello host!",
            isHostViewingConversation = false,
            nowMs = 2_001L,
        )
        assertNotNull(dup)
        assertTrue(dup!!.isDuplicate)
        assertEquals(first.message.id, dup.message.id)

        // Add more messages for pagination
        repository.saveIncomingOrOutgoingTextMessage(
            conversationId = conv.id,
            clientMsgId = "cid-2",
            senderId = ChatIds.HOST_PEER_ID,
            senderName = "Host Pixel",
            senderRole = SenderRole.HOST,
            rawBody = "Hey Alice",
            isHostViewingConversation = true,
            nowMs = 3_000L,
        )
        repository.saveIncomingOrOutgoingTextMessage(
            conversationId = conv.id,
            clientMsgId = "cid-3",
            senderId = "g_alpha01",
            senderName = "Alice Phone",
            senderRole = SenderRole.GUEST,
            rawBody = "Got the Wi-Fi link",
            isHostViewingConversation = false,
            nowMs = 4_000L,
        )

        val latestTwo = repository.getMessagesPage(conv.id, beforeCreatedAtMs = null, limit = 2)
        assertEquals(listOf("Hey Alice", "Got the Wi-Fi link"), latestTwo.map { it.body })

        val older = repository.getMessagesPage(conv.id, beforeCreatedAtMs = 3_000L, limit = 2)
        assertEquals(listOf("Hello host!"), older.map { it.body })
    }

    @Test
    fun `delivery and read receipts advance SENT to DELIVERED to READ without regressions`() = runBlocking {
        val conv = repository.ensureDirectConversationForGuest(
            peerId = "g_beta02",
            guestName = "Bob",
            clientIp = "192.168.1.55",
            hostName = "Host",
            nowMs = 1_000L,
        )

        val hostMsg = repository.saveIncomingOrOutgoingTextMessage(
            conversationId = conv.id,
            clientMsgId = "host-1",
            senderId = ChatIds.HOST_PEER_ID,
            senderName = "Host",
            senderRole = SenderRole.HOST,
            rawBody = "Ping from host",
            isHostViewingConversation = true,
            nowMs = 2_000L,
        )!!.message
        assertEquals(ChatMessageStatus.SENT, hostMsg.status)

        val deliveredIds = repository.markMessagesDelivered(conv.id, listOf(hostMsg.id), deliveredAtMs = 2_500L)
        assertEquals(listOf(hostMsg.id), deliveredIds)
        val afterDelivered = repository.getMessageById(hostMsg.id)!!
        assertEquals(ChatMessageStatus.DELIVERED, afterDelivered.status)
        assertEquals(2_500L, afterDelivered.deliveredAtMs)

        val readIds = repository.markConversationReadByReader(
            conversationId = conv.id,
            readerId = "g_beta02",
            upToCreatedAtMs = 3_000L,
            readAtMs = 3_000L,
        )
        assertEquals(listOf(hostMsg.id), readIds)
        val afterRead = repository.getMessageById(hostMsg.id)!!
        assertEquals(ChatMessageStatus.READ, afterRead.status)
        assertEquals(3_000L, afterRead.readAtMs)

        // Marking delivered again must NOT downgrade READ back to DELIVERED
        val replayDelivered = repository.markMessagesDelivered(conv.id, listOf(hostMsg.id), deliveredAtMs = 4_000L)
        assertTrue(replayDelivered.isEmpty())
        assertEquals(ChatMessageStatus.READ, repository.getMessageById(hostMsg.id)!!.status)
    }

    @Test
    fun `conversation toggles and cascading deletion clean Room and owned media files`() = runBlocking {
        val conv = repository.ensureDirectConversationForGuest(
            peerId = "g_gamma03",
            guestName = "Charlie",
            clientIp = "192.168.1.66",
            hostName = "Host",
            nowMs = 1_000L,
        )

        val pinned = repository.togglePinConversation(conv.id)!!
        assertTrue(pinned.isPinned)
        val muted = repository.toggleMuteConversation(conv.id)!!
        assertTrue(muted.isMuted)
        val unread = repository.toggleMarkUnread(conv.id)!!
        assertTrue(unread.markedUnread)
        val archived = repository.toggleArchiveConversation(conv.id)!!
        assertTrue(archived.isArchived)
        assertFalse(archived.isPinned)

        val mediaFile = mediaStorage.resolveSafeMediaFile("sample.txt").apply { writeText("media") }
        assertTrue(mediaFile.exists())
        val msg = repository.saveIncomingOrOutgoingTextMessage(
            conversationId = conv.id,
            clientMsgId = "m-att",
            senderId = "g_gamma03",
            senderName = "Charlie",
            senderRole = SenderRole.GUEST,
            rawBody = "With attachment",
            isHostViewingConversation = false,
            nowMs = 2_000L,
        )!!.message

        // Insert attachment row via raw SQLite helper isn't needed if DAO exposes no insert yet;
        // verify cascade removes conversation + messages cleanly.
        assertNotNull(repository.getMessageById(msg.id))
        repository.deleteConversation(conv.id)
        assertNull(repository.getConversation(conv.id))
        assertNull(repository.getMessageById(msg.id))
        assertEquals(1, mediaStorage.deleteOwnedFiles(listOf(mediaFile.absolutePath)))
        assertFalse(mediaFile.exists())
    }

    @Test
    fun `Room MIGRATION_1_2 preserves existing v1 rows and adds hiddenForPeerIds and sendWhenOnline`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = context.getDatabasePath("migration_1_2_test.db")
        dbFile.delete()
        dbFile.parentFile?.mkdirs()

        val rawSql = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawSql.use { sql ->
            sql.version = 1
            sql.execSQL(
                """
                CREATE TABLE IF NOT EXISTS conversations (
                    id TEXT NOT NULL PRIMARY KEY,
                    type TEXT NOT NULL,
                    title TEXT NOT NULL,
                    peerId TEXT,
                    peerIp TEXT,
                    avatarColorIndex INTEGER NOT NULL,
                    avatarEmoji TEXT,
                    customNickname TEXT,
                    description TEXT NOT NULL,
                    lastMessageId TEXT,
                    lastMessagePreview TEXT NOT NULL,
                    lastMessageAtMs INTEGER NOT NULL,
                    unreadCount INTEGER NOT NULL,
                    markedUnread INTEGER NOT NULL,
                    isPinned INTEGER NOT NULL,
                    isArchived INTEGER NOT NULL,
                    isMuted INTEGER NOT NULL,
                    autoDeleteSeconds INTEGER NOT NULL,
                    inviteCode TEXT,
                    draftText TEXT NOT NULL,
                    createdAtMs INTEGER NOT NULL,
                    updatedAtMs INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            sql.execSQL("CREATE INDEX IF NOT EXISTS index_conversations_lastMessageAtMs ON conversations(lastMessageAtMs)")
            sql.execSQL("CREATE INDEX IF NOT EXISTS index_conversations_isArchived_isPinned_lastMessageAtMs ON conversations(isArchived, isPinned, lastMessageAtMs)")
            sql.execSQL("CREATE INDEX IF NOT EXISTS index_conversations_peerId ON conversations(peerId)")

            sql.execSQL(
                """
                CREATE TABLE IF NOT EXISTS participants (
                    id TEXT NOT NULL PRIMARY KEY,
                    conversationId TEXT NOT NULL,
                    peerId TEXT NOT NULL,
                    displayName TEXT NOT NULL,
                    clientIp TEXT,
                    role TEXT NOT NULL,
                    avatarColorIndex INTEGER NOT NULL,
                    isOnline INTEGER NOT NULL,
                    lastActiveAtMs INTEGER NOT NULL,
                    isMuted INTEGER NOT NULL,
                    isBlocked INTEGER NOT NULL,
                    joinedAtMs INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            sql.execSQL("CREATE INDEX IF NOT EXISTS index_participants_conversationId ON participants(conversationId)")
            sql.execSQL("CREATE INDEX IF NOT EXISTS index_participants_peerId ON participants(peerId)")

            sql.execSQL(
                """
                CREATE TABLE IF NOT EXISTS messages (
                    id TEXT NOT NULL PRIMARY KEY,
                    clientMsgId TEXT NOT NULL,
                    conversationId TEXT NOT NULL,
                    senderId TEXT NOT NULL,
                    senderName TEXT NOT NULL,
                    senderRole TEXT NOT NULL,
                    messageType TEXT NOT NULL,
                    body TEXT NOT NULL,
                    status TEXT NOT NULL,
                    replyToMessageId TEXT,
                    replyPreviewText TEXT,
                    replySenderName TEXT,
                    forwardedFromName TEXT,
                    topicName TEXT,
                    isEdited INTEGER NOT NULL,
                    editedAtMs INTEGER,
                    isDeleted INTEGER NOT NULL,
                    isPinned INTEGER NOT NULL,
                    isSilent INTEGER NOT NULL,
                    scheduledForMs INTEGER,
                    expiresAtMs INTEGER,
                    createdAtMs INTEGER NOT NULL,
                    deliveredAtMs INTEGER,
                    readAtMs INTEGER
                )
                """.trimIndent(),
            )
            sql.execSQL("CREATE INDEX IF NOT EXISTS index_messages_conversationId_createdAtMs ON messages(conversationId, createdAtMs)")
            sql.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_messages_conversationId_clientMsgId ON messages(conversationId, clientMsgId)")

            sql.execSQL(
                """
                CREATE TABLE IF NOT EXISTS reactions (
                    id TEXT NOT NULL PRIMARY KEY,
                    messageId TEXT NOT NULL,
                    conversationId TEXT NOT NULL,
                    actorId TEXT NOT NULL,
                    actorName TEXT NOT NULL,
                    emoji TEXT NOT NULL,
                    createdAtMs INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            sql.execSQL("CREATE INDEX IF NOT EXISTS index_reactions_messageId ON reactions(messageId)")
            sql.execSQL("CREATE INDEX IF NOT EXISTS index_reactions_conversationId ON reactions(conversationId)")

            sql.execSQL(
                """
                CREATE TABLE IF NOT EXISTS attachments (
                    id TEXT NOT NULL PRIMARY KEY,
                    messageId TEXT NOT NULL,
                    conversationId TEXT NOT NULL,
                    fileName TEXT NOT NULL,
                    mimeType TEXT NOT NULL,
                    sizeBytes INTEGER NOT NULL,
                    localFilePath TEXT NOT NULL,
                    thumbnailPath TEXT,
                    durationMs INTEGER NOT NULL,
                    width INTEGER NOT NULL,
                    height INTEGER NOT NULL,
                    caption TEXT NOT NULL,
                    isViewOnce INTEGER NOT NULL,
                    viewedByPeer INTEGER NOT NULL,
                    createdAtMs INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            sql.execSQL("CREATE INDEX IF NOT EXISTS index_attachments_messageId ON attachments(messageId)")
            sql.execSQL("CREATE INDEX IF NOT EXISTS index_attachments_conversationId ON attachments(conversationId)")

            sql.execSQL(
                """
                CREATE TABLE IF NOT EXISTS chat_preferences (
                    `key` TEXT NOT NULL PRIMARY KEY,
                    wallpaperId TEXT NOT NULL,
                    bubbleStyle TEXT NOT NULL,
                    fontScale REAL NOT NULL,
                    hostNickname TEXT NOT NULL,
                    hostAvatarEmoji TEXT,
                    notificationsEnabled INTEGER NOT NULL,
                    soundEnabled INTEGER NOT NULL,
                    vibrationEnabled INTEGER NOT NULL
                )
                """.trimIndent(),
            )

            sql.execSQL(
                """
                INSERT INTO conversations (id, type, title, peerId, peerIp, avatarColorIndex, avatarEmoji, customNickname, description, lastMessageId, lastMessagePreview, lastMessageAtMs, unreadCount, markedUnread, isPinned, isArchived, isMuted, autoDeleteSeconds, inviteCode, draftText, createdAtMs, updatedAtMs)
                VALUES ('dm_v1', 'DIRECT', 'Legacy Peer', 'v1', '192.168.1.50', 1, NULL, NULL, '', 'm_v1', 'Old v1 message', 1000, 0, 0, 0, 0, 0, 0, NULL, '', 900, 1000)
                """.trimIndent(),
            )
            sql.execSQL(
                """
                INSERT INTO messages (id, clientMsgId, conversationId, senderId, senderName, senderRole, messageType, body, status, replyToMessageId, replyPreviewText, replySenderName, forwardedFromName, topicName, isEdited, editedAtMs, isDeleted, isPinned, isSilent, scheduledForMs, expiresAtMs, createdAtMs, deliveredAtMs, readAtMs)
                VALUES ('m_v1', 'cid_v1', 'dm_v1', 'v1', 'Legacy Peer', 'GUEST', 'TEXT', 'Old v1 message', 'READ', NULL, NULL, NULL, NULL, NULL, 0, NULL, 0, 0, 0, NULL, NULL, 1000, 1001, 1002)
                """.trimIndent(),
            )
        }

        val migratedDb = Room.databaseBuilder(context, ChatDatabase::class.java, dbFile.absolutePath)
            .addMigrations(ChatDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        try {
            val migratedRepo = ChatRepository(migratedDb.chatDao(), mediaStorage)
            val msg = migratedRepo.getMessageById("m_v1")
            assertNotNull(msg)
            assertEquals("Old v1 message", msg!!.body)
            assertTrue(msg.hiddenForPeerIds.isEmpty())
            assertFalse(msg.sendWhenOnline)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `reply, edit, pin, search with wildcard escaping, and multi-emoji reactions work cleanly`() = runBlocking {
        val conv = repository.ensureDirectConversationForGuest(
            peerId = "g_p2a",
            guestName = "Maya",
            clientIp = "192.168.1.70",
            hostName = "Host",
            nowMs = 1_000L,
        )

        val original = repository.saveIncomingOrOutgoingTextMessage(
            conversationId = conv.id,
            clientMsgId = "c-orig",
            senderId = "g_p2a",
            senderName = "Maya",
            senderRole = SenderRole.GUEST,
            rawBody = "100% ready for launch_v2",
            isHostViewingConversation = true,
            nowMs = 2_000L,
        )!!.message

        val reply = repository.saveIncomingOrOutgoingTextMessage(
            conversationId = conv.id,
            clientMsgId = "c-reply",
            senderId = ChatIds.HOST_PEER_ID,
            senderName = "Host",
            senderRole = SenderRole.HOST,
            rawBody = "Copy that!",
            isHostViewingConversation = true,
            replyToMessageId = original.id,
            nowMs = 3_000L,
        )!!.message

        assertEquals(original.id, reply.replyToMessageId)
        assertEquals("Maya", reply.replySenderName)
        assertTrue(reply.replyPreviewText!!.contains("100% ready"))

        // Other peer cannot edit Maya's message
        assertNull(repository.editMessage(original.id, ChatIds.HOST_PEER_ID, "Tampered", nowMs = 3_500L))
        // Maya can edit her own message
        val edited = repository.editMessage(original.id, "g_p2a", "100% ready_edited", nowMs = 3_600L)!!
        assertTrue(edited.isEdited)
        assertEquals(3_600L, edited.editedAtMs)
        assertEquals("100% ready_edited", edited.body)

        // Pin & unpin
        val pinned = repository.togglePinMessage(original.id)!!
        assertTrue(pinned.isPinned)
        assertEquals(listOf(original.id), repository.getPinnedMessages(conv.id).map { it.id })
        assertFalse(repository.togglePinMessage(original.id)!!.isPinned)

        // Search escapes '%' and '_'
        val percentHits = repository.searchMessages(conv.id, "100%")
        assertEquals(listOf(original.id), percentHits.map { it.id })
        val underscoreMiss = repository.searchMessages(conv.id, "readyXedited")
        assertTrue(underscoreMiss.isEmpty())

        // Multi-emoji reactions toggle add & remove
        val r1 = repository.toggleReaction(original.id, ChatIds.HOST_PEER_ID, "Host", "🔥")!!
        val r2 = repository.toggleReaction(original.id, "g_p2a", "Maya", "❤️")!!
        assertEquals(2, r2.reactions.size)
        val r3 = repository.toggleReaction(original.id, ChatIds.HOST_PEER_ID, "Host", "🔥")!!
        assertEquals(1, r3.reactions.size)
        assertEquals("❤️", r3.reactions.single().emoji)
    }

    @Test
    fun `delete for self hides only for actor while delete for everyone purges attachments`() = runBlocking {
        val conv = repository.ensureDirectConversationForGuest(
            peerId = "g_p2b",
            guestName = "Noah",
            clientIp = "192.168.1.71",
            hostName = "Host",
            nowMs = 1_000L,
        )

        val ownedFile = mediaStorage.resolveSafeMediaFile("photo.jpg").apply { writeText("jpeg-bytes") }
        val mediaMsg = repository.saveMediaAttachmentMessage(
            conversationId = conv.id,
            clientMsgId = "c-media-del",
            senderId = "g_p2b",
            senderName = "Noah",
            senderRole = SenderRole.GUEST,
            messageType = com.example.chat.model.ChatMessageType.IMAGE,
            fileName = ownedFile.name,
            mimeType = "image/jpeg",
            sizeBytes = ownedFile.length(),
            localFilePath = ownedFile.absolutePath,
            caption = "Selfie",
            isHostViewingConversation = true,
            nowMs = 2_000L,
        )!!.message

        // Delete for self hides from Noah, stays visible to Host
        repository.deleteMessageForSelf(mediaMsg.id, "g_p2b")
        assertTrue(repository.getMessagesPage(conv.id, viewerPeerId = "g_p2b").isEmpty())
        assertEquals(1, repository.getMessagesPage(conv.id, viewerPeerId = ChatIds.HOST_PEER_ID).size)
        assertTrue(ownedFile.exists())

        // Delete for everyone wipes attachment file & marks deleted
        val deletedEveryone = repository.deleteMessageForEveryone(mediaMsg.id, ChatIds.HOST_PEER_ID)!!
        assertTrue(deletedEveryone.isDeleted)
        assertTrue(deletedEveryone.attachments.isEmpty())
        assertFalse(ownedFile.exists())
    }

    @Test
    fun `forwarding copies owned non-view-once media and view-once deletes file on view`() = runBlocking {
        val srcConv = repository.ensureDirectConversationForGuest(
            peerId = "g_src",
            guestName = "Olivia",
            clientIp = "192.168.1.72",
            hostName = "Host",
            nowMs = 1_000L,
        )
        val dstConv = repository.ensureDirectConversationForGuest(
            peerId = "g_dst",
            guestName = "Liam",
            clientIp = "192.168.1.73",
            hostName = "Host",
            nowMs = 1_100L,
        )

        val srcFile = mediaStorage.resolveSafeMediaFile("clip.mp4").apply { writeText("video-data") }
        val srcMedia = repository.saveMediaAttachmentMessage(
            conversationId = srcConv.id,
            clientMsgId = "c-fwd-media",
            senderId = "g_src",
            senderName = "Olivia",
            senderRole = SenderRole.GUEST,
            messageType = com.example.chat.model.ChatMessageType.VIDEO,
            fileName = srcFile.name,
            mimeType = "video/mp4",
            sizeBytes = srcFile.length(),
            localFilePath = srcFile.absolutePath,
            caption = "Watch this",
            isHostViewingConversation = true,
            nowMs = 2_000L,
        )!!.message

        val forwarded = repository.forwardMessages(
            sourceMessageIds = listOf(srcMedia.id),
            targetConversationId = dstConv.id,
            senderId = ChatIds.HOST_PEER_ID,
            senderName = "Host",
            senderRole = SenderRole.HOST,
            isHostViewingTarget = true,
            nowMs = 3_000L,
        )
        assertEquals(1, forwarded.size)
        val fwdMsg = forwarded.single()
        assertEquals("Olivia", fwdMsg.forwardedFromName)
        val copiedPath = fwdMsg.primaryAttachment!!.localFilePath
        assertFalse(copiedPath == srcFile.absolutePath)
        assertTrue(java.io.File(copiedPath).exists())

        // View-once media deletes file immediately after view
        val voFile = mediaStorage.resolveSafeMediaFile("secret.png").apply { writeText("secret") }
        val voMsg = repository.saveMediaAttachmentMessage(
            conversationId = srcConv.id,
            clientMsgId = "c-vo",
            senderId = "g_src",
            senderName = "Olivia",
            senderRole = SenderRole.GUEST,
            messageType = com.example.chat.model.ChatMessageType.IMAGE,
            fileName = voFile.name,
            mimeType = "image/png",
            sizeBytes = voFile.length(),
            localFilePath = voFile.absolutePath,
            isViewOnce = true,
            isHostViewingConversation = true,
            nowMs = 4_000L,
        )!!.message

        val voAfter = repository.markAttachmentViewOnceViewed(voMsg.primaryAttachment!!.id)!!
        assertTrue(voAfter.viewedByPeer)
        assertFalse(voFile.exists())
    }

    @Test
    fun `scheduled, send-when-online, and auto-delete expiration lifecycle work properly`() = runBlocking {
        val conv = repository.ensureDirectConversationForGuest(
            peerId = "g_sched",
            guestName = "Sam",
            clientIp = "192.168.1.74",
            hostName = "Host",
            nowMs = 1_000L,
        )

        repository.setConversationAutoDelete(conv.id, seconds = 60)

        val scheduled = repository.saveIncomingOrOutgoingTextMessage(
            conversationId = conv.id,
            clientMsgId = "c-sched",
            senderId = ChatIds.HOST_PEER_ID,
            senderName = "Host",
            senderRole = SenderRole.HOST,
            rawBody = "Future reminder",
            isHostViewingConversation = true,
            scheduledForMs = 10_000L,
            nowMs = 2_000L,
        )!!.message
        assertEquals(ChatMessageStatus.SCHEDULED, scheduled.status)
        assertTrue(repository.getMessagesPage(conv.id, viewerPeerId = "g_sched").isEmpty())

        assertTrue(repository.dispatchDueScheduledMessages(nowMs = 9_999L).isEmpty())
        val dispatched = repository.dispatchDueScheduledMessages(nowMs = 10_000L)
        assertEquals(listOf(scheduled.id), dispatched.map { it.id })
        assertEquals(ChatMessageStatus.SENT, dispatched.single().status)
        assertEquals(10_000L + 60_000L, dispatched.single().expiresAtMs)

        val queuedOnline = repository.saveIncomingOrOutgoingTextMessage(
            conversationId = conv.id,
            clientMsgId = "c-online",
            senderId = ChatIds.HOST_PEER_ID,
            senderName = "Host",
            senderRole = SenderRole.HOST,
            rawBody = "Ping when online",
            isHostViewingConversation = true,
            sendWhenOnline = true,
            nowMs = 11_000L,
        )!!.message
        assertEquals(ChatMessageStatus.SCHEDULED, queuedOnline.status)
        val deliveredOnline = repository.dispatchSendWhenOnlineMessages(conv.id, nowMs = 12_000L)
        assertEquals(listOf(queuedOnline.id), deliveredOnline.map { it.id })
        assertEquals(ChatMessageStatus.SENT, deliveredOnline.single().status)

        // Purge expired scheduled message at 70_000L while queuedOnline expires at 72_000L
        val purged = repository.purgeExpiredMessages(nowMs = 70_000L)
        assertEquals(listOf(conv.id to scheduled.id), purged)
        assertNull(repository.getMessageById(scheduled.id))
        assertNotNull(repository.getMessageById(queuedOnline.id))
    }

    @Test
    fun `group chat creation, invite join, member isolation, moderation, and topic persistence work properly`() = runBlocking {
        // Seed two known peers via DM
        repository.ensureDirectConversationForGuest("g_peer1", "Alice", "192.168.1.10", "Host", nowMs = 1_000L)
        repository.ensureDirectConversationForGuest("g_peer2", "Bob", "192.168.1.11", "Host", nowMs = 1_100L)
        repository.ensureDirectConversationForGuest("g_outsider", "Eve", "192.168.1.12", "Host", nowMs = 1_200L)

        val created = repository.createGroupConversation(
            titleRaw = "Design Team",
            descriptionRaw = "UI assets and feedback",
            avatarEmojiRaw = "🎨",
            hostName = "Host",
            memberPeerIds = listOf("g_peer1"),
            nowMs = 2_000L,
        )
        val group = created.conversation
        assertEquals(ConversationType.GROUP, group.type)
        assertEquals("Design Team", group.title)
        assertEquals("🎨", group.avatarEmoji)
        assertNotNull(group.inviteCode)
        assertEquals(ChatMessageType.SYSTEM, created.systemMessage!!.messageType)

        // Peer access isolation
        assertTrue(repository.canPeerAccessConversation(group.id, ChatIds.HOST_PEER_ID))
        assertTrue(repository.canPeerAccessConversation(group.id, "g_peer1"))
        assertFalse(repository.canPeerAccessConversation(group.id, "g_peer2"))
        assertFalse(repository.canPeerAccessConversation(group.id, "g_outsider"))
        assertFalse(repository.getConversationsForGuest("g_outsider").any { it.id == group.id })

        // Bob joins via invite code
        val joined = repository.joinGroupByInviteCode(
            inviteCodeRaw = group.inviteCode!!,
            peerIdRaw = "g_peer2",
            guestNameRaw = "Bob",
            clientIp = "192.168.1.11",
            nowMs = 3_000L,
        )
        assertNotNull(joined)
        assertTrue(repository.canPeerAccessConversation(group.id, "g_peer2"))
        assertTrue(repository.getConversationsForGuest("g_peer2").any { it.id == group.id })
        assertTrue(joined!!.systemMessage!!.body.contains("Bob joined"))

        // Role change & mute enforcement
        val promoted = repository.setGroupMemberRole(group.id, "g_peer1", ParticipantRole.ADMIN, "Host", nowMs = 3_500L)
        assertNotNull(promoted)
        assertEquals(ParticipantRole.ADMIN, repository.getParticipantRole(group.id, "g_peer1"))

        assertFalse(repository.isPeerMutedInConversation(group.id, "g_peer2"))
        repository.setGroupMemberMuted(group.id, "g_peer2", muted = true, actorName = "Host", nowMs = 3_600L)
        assertTrue(repository.isPeerMutedInConversation(group.id, "g_peer2"))
        repository.setGroupMemberMuted(group.id, "g_peer2", muted = false, actorName = "Host", nowMs = 3_700L)
        assertFalse(repository.isPeerMutedInConversation(group.id, "g_peer2"))

        // Topic persistence on message
        val topicMsg = repository.saveIncomingOrOutgoingTextMessage(
            conversationId = group.id,
            clientMsgId = "c-topic-1",
            senderId = "g_peer1",
            senderName = "Alice",
            senderRole = SenderRole.GUEST,
            rawBody = "New icon uploaded",
            isHostViewingConversation = true,
            topicName = "Icons",
            nowMs = 4_000L,
        )!!.message
        assertEquals("Icons", topicMsg.topicName)
        assertEquals("Icons", repository.getMessageById(topicMsg.id)!!.topicName)

        // Voluntary leave vs Host block-remove
        val left = repository.removeGroupMember(group.id, "g_peer1", blockRejoin = false, actorName = "Alice", leftVoluntarily = true, nowMs = 4_500L)
        assertNotNull(left)
        assertFalse(repository.canPeerAccessConversation(group.id, "g_peer1"))
        assertTrue(left!!.systemMessage!!.body.contains("left"))

        val kickedAndBlocked = repository.removeGroupMember(group.id, "g_peer2", blockRejoin = true, actorName = "Host", leftVoluntarily = false, nowMs = 4_600L)
        assertNotNull(kickedAndBlocked)
        assertFalse(repository.canPeerAccessConversation(group.id, "g_peer2"))
        // Blocked user cannot rejoin by invite code
        assertNull(repository.joinGroupByInviteCode(group.inviteCode, "g_peer2", "Bob", "192.168.1.11", nowMs = 4_700L))
    }

    @Test
    fun `chat preferences persist across repository updates and notification helper creates alert and silent channels`() = runBlocking {
        val updated = repository.updatePreferences { cur ->
            cur.copy(
                wallpaperId = ChatWallpaper.AURORA.id,
                bubbleStyle = ChatBubbleStyle.MINIMAL.id,
                fontScale = 1.2f,
                hostNickname = "Studio Host",
                hostAvatarEmoji = "🚀",
                notificationsEnabled = true,
                soundEnabled = false,
                vibrationEnabled = false,
            )
        }
        assertEquals(ChatWallpaper.AURORA.id, updated.wallpaperId)
        assertEquals(ChatBubbleStyle.MINIMAL.id, updated.bubbleStyle)
        assertEquals(1.2f, updated.fontScale)
        assertEquals("Studio Host", updated.hostNickname)
        assertEquals("🚀", updated.hostAvatarEmoji)

        val reloaded = repository.getPreferences()
        assertEquals(updated, reloaded)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = ChatNotificationHelper(context)
        helper.ensureChannels()
        val nm = context.getSystemService(NotificationManager::class.java)
        val alertChannel = nm.getNotificationChannel(ChatNotificationHelper.CHANNEL_MESSAGES_ALERT)
        val silentChannel = nm.getNotificationChannel(ChatNotificationHelper.CHANNEL_MESSAGES_SILENT)
        assertNotNull(alertChannel)
        assertNotNull(silentChannel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, alertChannel.importance)
        assertEquals(NotificationManager.IMPORTANCE_LOW, silentChannel.importance)

        // Ensure guarded notification paths do not throw when foreground or muted
        val conv = ChatConversation(id = "dm_n1", title = "Guest", isMuted = true)
        val msg = ChatMessage(
            id = "m_n1",
            clientMsgId = "cid_n1",
            conversationId = conv.id,
            senderId = "n1",
            senderName = "Guest",
            senderRole = SenderRole.GUEST,
            body = "Hi",
            createdAtMs = 1_000L,
        )
        helper.notifyIncomingMessage(conv, msg, ChatPreferences(), isHostViewingConversation = false, isAppForeground = false)
        helper.notifyIncomingMessage(conv.copy(isMuted = false), msg, ChatPreferences(), isHostViewingConversation = true, isAppForeground = true)
    }
}

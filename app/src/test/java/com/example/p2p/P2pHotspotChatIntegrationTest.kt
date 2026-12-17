package com.example.p2p

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.chat.ChatManager
import com.example.chat.ChatRepository
import com.example.chat.P2pGuestChatManager
import com.example.chat.data.ChatDatabase
import com.example.chat.model.ChatAttachment
import com.example.chat.model.ChatConversation
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatMessageStatus
import com.example.chat.model.ChatMessageType
import com.example.chat.model.ChatPreferences
import com.example.chat.model.ConversationType
import com.example.chat.storage.ChatMediaStorage
import com.example.domain.model.AppSettings
import com.example.hotspot.HotspotIdentityStore
import com.example.security.SessionManager
import com.example.storage.FileManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.util.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class P2pHotspotChatIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class IsolatedDirContext(
        base: Context,
        private val customFilesDir: File,
        private val customCacheDir: File,
    ) : ContextWrapper(base) {
        override fun getFilesDir(): File = customFilesDir.apply { mkdirs() }
        override fun getCacheDir(): File = customCacheDir.apply { mkdirs() }
    }

    private data class ChatHarness(
        val hostCtx: Context,
        val guestCtx: Context,
        val hostDb: ChatDatabase,
        val guestDb: ChatDatabase,
        val hostMediaStorage: ChatMediaStorage,
        val guestMediaStorage: ChatMediaStorage,
        val hostRepo: ChatRepository,
        val guestRepo: ChatRepository,
        val hostChatManager: ChatManager,
        val guestChatManager: P2pGuestChatManager,
        val hostChatBridge: P2pChatHostBridge,
        val pairingManager: P2pPairingManager,
        val hostServer: P2pHostServer,
        val hostHandler: P2pHostTransferHandler,
        val guestClient: P2pGuestClient,
        val guestTransferManager: P2pGuestTransferManager,
        val guestTracker: P2pTransferTracker,
        val guestPeerId: String,
        val port: Int,
        val pairingToken: String,
    ) {
        fun close() {
            runCatching { guestTransferManager.shutdown() }
            runCatching { guestClient.disconnect() }
            runCatching { hostChatBridge.onHostStopped() }
            runCatching { hostHandler.shutdown() }
            runCatching { hostServer.stop() }
            runCatching { hostDb.close() }
            runCatching { guestDb.close() }
        }
    }

    private fun createHarness(
        guestPeerId: String = "g_test_peer_01",
        excludedLocalGuestPeerId: String? = "g_host_self_local",
        maxUploadMb: Int = 512,
    ): ChatHarness {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val hostCtx = IsolatedDirContext(base, tempFolder.newFolder("host_files"), tempFolder.newFolder("host_cache"))
        val guestCtx = IsolatedDirContext(base, tempFolder.newFolder("guest_files"), tempFolder.newFolder("guest_cache"))

        val hostDb = Room.inMemoryDatabaseBuilder(hostCtx, ChatDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val guestDb = Room.inMemoryDatabaseBuilder(guestCtx, ChatDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val hostMediaStorage = ChatMediaStorage(hostCtx)
        val guestMediaStorage = ChatMediaStorage(guestCtx)
        val hostRepo = ChatRepository(hostDb.chatDao(), hostMediaStorage)
        val guestRepo = ChatRepository(guestDb.chatDao(), guestMediaStorage)

        val hostFiles = FileManager(hostCtx)
        val guestFiles = FileManager(guestCtx)
        val sessionManager = SessionManager()
        val hostSettings = AppSettings(deviceName = "HostPixel", maxUploadMb = maxUploadMb)
        val guestSettings = AppSettings(deviceName = "GuestGalaxy", maxUploadMb = maxUploadMb)

        val hostChatManager = ChatManager(
            repository = hostRepo,
            sessionManager = sessionManager,
            settingsProvider = { hostSettings },
            notificationHelper = null,
            excludedLocalGuestPeerId = excludedLocalGuestPeerId,
        )

        val pairingManager = P2pPairingManager()
        val (pairingToken, _) = pairingManager.rotatePairingSession(timeoutMinutes = 30)
        val hostTracker = P2pTransferTracker()
        val guestTracker = P2pTransferTracker()

        val mediaBridge = object : P2pHostTransferHandler.ChatMediaBridge {
            override fun canPeerAccessConversation(conversationId: String, peerId: String): Boolean = runBlocking {
                hostChatManager.canPeerAccessConversation(conversationId, peerId)
            }

            override fun isPeerMutedInConversation(conversationId: String, peerId: String): Boolean = runBlocking {
                hostChatManager.isPeerMuted(conversationId, peerId)
            }

            override fun getAuthorizedAttachment(attachmentId: String, peerId: String): ChatAttachment? = runBlocking {
                hostChatManager.getAttachmentIfAuthorized(attachmentId, peerId)
            }

            override fun onChatMediaUploaded(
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
            ): ChatMessage? = runBlocking {
                hostChatManager.createUploadedMediaMessage(
                    conversationId = conversationId,
                    clientMsgId = clientMsgId,
                    senderPeerId = senderPeerId,
                    senderName = senderName,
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
                )
            }
        }

        lateinit var hostServer: P2pHostServer
        lateinit var hostChatBridge: P2pChatHostBridge
        val hostHandler = P2pHostTransferHandler(
            pairingManager = pairingManager,
            fileManager = hostFiles,
            tracker = hostTracker,
            settingsProvider = { hostSettings },
            sendCancelToPeer = { sessTok, tid ->
                hostServer.sendToPeer(sessTok, P2pProtocol.TYPE_TRANSFER_CANCEL, JSONObject().put("transferId", tid))
            },
            chatMediaStorage = hostMediaStorage,
            chatMediaBridge = mediaBridge,
        )

        hostServer = P2pHostServer(
            pairingManager = pairingManager,
            hostNameProvider = { hostSettings.deviceName },
            maxUploadBytesProvider = { hostSettings.maxUploadBytes },
            onControlFrame = { session, type, payload, writer ->
                hostHandler.handleControlFrame(session, type, payload, writer)
                hostChatBridge.onControlFrame(session, type, payload)
            },
            onBinaryStreamAccepted = { sock, input, output, remoteIp ->
                hostHandler.handleBinaryStream(sock, input, output, remoteIp)
            },
            onPeerConnected = { session ->
                hostChatBridge.onPeerConnected(session)
            },
            onPeerDisconnected = { session ->
                hostChatBridge.onPeerDisconnected(session)
            },
        )
        hostChatBridge = P2pChatHostBridge(hostServer, hostChatManager)

        lateinit var guestTransferManager: P2pGuestTransferManager
        lateinit var guestChatManager: P2pGuestChatManager
        val guestClient = P2pGuestClient(
            guestId = guestPeerId,
            guestNameProvider = { guestSettings.deviceName },
            onControlFrame = { type, payload ->
                guestTransferManager.handleControlFrame(type, payload)
                guestChatManager.handleControlFrame(type, payload)
            },
        )
        guestTransferManager = P2pGuestTransferManager(
            context = guestCtx,
            guestClient = guestClient,
            fileManager = guestFiles,
            tracker = guestTracker,
        )
        guestChatManager = P2pGuestChatManager(
            localGuestPeerId = guestPeerId,
            repository = guestRepo,
            mediaStorage = guestMediaStorage,
            guestClient = guestClient,
            guestTransferManager = guestTransferManager,
            transferTracker = guestTracker,
            settingsProvider = { guestSettings },
            preferencesProvider = { ChatPreferences() },
            notificationHelper = null,
        )

        val port = hostServer.start(desiredPort = 0)
        val conn = guestClient.connect("127.0.0.1", port, pairingToken = pairingToken)
        assertEquals(P2pGuestConnectionStatus.CONNECTED, conn.status)

        return ChatHarness(
            hostCtx = hostCtx,
            guestCtx = guestCtx,
            hostDb = hostDb,
            guestDb = guestDb,
            hostMediaStorage = hostMediaStorage,
            guestMediaStorage = guestMediaStorage,
            hostRepo = hostRepo,
            guestRepo = guestRepo,
            hostChatManager = hostChatManager,
            guestChatManager = guestChatManager,
            hostChatBridge = hostChatBridge,
            pairingManager = pairingManager,
            hostServer = hostServer,
            hostHandler = hostHandler,
            guestClient = guestClient,
            guestTransferManager = guestTransferManager,
            guestTracker = guestTracker,
            guestPeerId = guestPeerId,
            port = port,
            pairingToken = pairingToken,
        )
    }

    private fun awaitCondition(timeoutMs: Long = 10_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(40)
        }
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    private fun guestConversations(harness: ChatHarness): List<ChatConversation> = runBlocking {
        harness.guestRepo.observeConversationsForViewer(harness.guestPeerId, null).first()
    }

    private fun createOwnedMediaFile(
        storage: ChatMediaStorage,
        name: String,
        sizeBytes: Int,
        seed: Long = 101L,
    ): Pair<ChatMediaStorage.ImportedUriFile, ByteArray> {
        val bytes = ByteArray(sizeBytes)
        Random(seed).nextBytes(bytes)
        val dst = storage.resolveSafeMediaFile(name)
        dst.writeBytes(bytes)
        return ChatMediaStorage.ImportedUriFile(
            file = dst,
            displayName = dst.name,
            mimeType = "application/octet-stream",
            sizeBytes = bytes.size.toLong(),
        ) to bytes
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Test
    fun `persistent guest identity and full host guest messaging lifecycle`() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val identityStoreA = HotspotIdentityStore(base)
        val identityStoreB = HotspotIdentityStore(base)
        val stableId = identityStoreA.getOrCreateGuestPeerId()
        assertEquals(stableId, identityStoreB.getOrCreateGuestPeerId())

        val harness = createHarness(guestPeerId = "g_lifecycle_01", excludedLocalGuestPeerId = "g_local_self")
        try {
            // Host shouldn't list a local-guest-self conversation when excluded
            runBlocking<Unit> {
                harness.hostRepo.ensureDirectConversationForGuest("g_local_self", "Self Guest", "127.0.0.1", "HostPixel")
            }

            // Wait for Guest welcome & direct conversation creation
            awaitCondition {
                guestConversations(harness).any { it.type == ConversationType.DIRECT }
            }

            val hostConvs = runBlocking {
                harness.hostRepo.observeConversationsForViewer(ChatIds.HOST_PEER_ID, "g_local_self").first()
            }
            assertFalse(hostConvs.any { it.peerId == "g_local_self" })
            val directConv = hostConvs.first { it.peerId == harness.guestPeerId }

            // Host sends text message -> Guest receives & ack_delivered triggers DELIVERED
            val hostMsg = runBlocking {
                harness.hostChatManager.sendHostTextMessage(directConv.id, "Hello Guest over Hotspot!")
            }
            assertNotNull(hostMsg)
            val sentHostMsg = hostMsg!!

            awaitCondition {
                runBlocking {
                    val guestMsgs = harness.guestRepo.getMessagesPage(directConv.id, null, 20, harness.guestPeerId)
                    guestMsgs.any { it.id == sentHostMsg.id && it.body == "Hello Guest over Hotspot!" }
                }
            }

            // Guest opens conversation in foreground -> marks READ & propagates read receipt back to Host
            harness.guestChatManager.setAppForeground(true)
            harness.guestChatManager.setActiveConversation(directConv.id)
            awaitCondition {
                runBlocking {
                    harness.hostRepo.getMessageById(sentHostMsg.id)?.status == ChatMessageStatus.READ
                }
            }

            // Guest replies to Host's message
            val guestReply = runBlocking {
                harness.guestChatManager.sendTextMessage(
                    conversationId = directConv.id,
                    rawBody = "Reply from Guest",
                    replyToMessageId = sentHostMsg.id,
                )
            }
            assertNotNull(guestReply)
            val sentGuestReply = guestReply!!

            awaitCondition {
                runBlocking {
                    val synced = harness.guestRepo.getMessageById(sentGuestReply.id)
                    val hostMsgs = harness.hostRepo.getMessagesPage(directConv.id, null, 20, ChatIds.HOST_PEER_ID)
                    synced?.status != ChatMessageStatus.SENDING &&
                        hostMsgs.any { it.clientMsgId == sentGuestReply.clientMsgId && it.replyToMessageId == sentHostMsg.id }
                }
            }

            val serverReplyMsg = runBlocking {
                harness.hostRepo.getMessagesPage(directConv.id, null, 20, ChatIds.HOST_PEER_ID)
                    .first { it.clientMsgId == sentGuestReply.clientMsgId }
            }

            // Guest edits message -> Host sees edited text
            runBlocking {
                harness.guestChatManager.editMessage(serverReplyMsg.id, "Reply from Guest (edited)")
            }
            awaitCondition {
                runBlocking {
                    val onHost = harness.hostRepo.getMessageById(serverReplyMsg.id)
                    onHost?.isEdited == true && onHost.body == "Reply from Guest (edited)"
                }
            }

            // Guest reacts and pins -> Host receives both
            runBlocking {
                harness.guestChatManager.toggleReaction(serverReplyMsg.id, "❤️")
                harness.guestChatManager.togglePinMessage(serverReplyMsg.id, desiredPinned = true)
            }
            awaitCondition {
                runBlocking {
                    val onHost = harness.hostRepo.getMessageById(serverReplyMsg.id)
                    onHost?.isPinned == true && onHost.reactions.any { it.emoji == "❤️" && it.actorId == harness.guestPeerId }
                }
            }

            // Typing indicators propagate both ways
            harness.guestChatManager.sendTyping(directConv.id, true)
            awaitCondition {
                harness.hostChatManager.typingPeers.value[directConv.id] != null
            }
            harness.hostChatManager.onHostTyping(directConv.id, true)
            awaitCondition {
                harness.guestChatManager.typingPeers.value[directConv.id] != null
            }

            // Host deletes its message for everyone -> Guest sees isDeleted = true
            runBlocking {
                harness.hostChatManager.deleteMessageForEveryone(sentHostMsg.id, ChatIds.HOST_PEER_ID)
            }
            awaitCondition {
                runBlocking {
                    harness.guestRepo.getMessageById(sentHostMsg.id)?.isDeleted == true
                }
            }
        } finally {
            harness.close()
        }
    }

    @Test
    fun `offline queue reconnect delta sync without duplicates`() {
        val harness = createHarness(guestPeerId = "g_sync_01")
        try {
            awaitCondition {
                guestConversations(harness).any { it.type == ConversationType.DIRECT }
            }
            val directConv = guestConversations(harness).first()

            // Disconnect Guest cleanly
            harness.guestClient.disconnect()
            awaitCondition {
                !harness.guestChatManager.isHostConnected.value
            }

            // Queue two messages on Guest while offline, and send one message on Host while Guest is disconnected
            val offlineGuestMsg1 = runBlocking {
                harness.guestChatManager.sendTextMessage(directConv.id, "Offline guest message #1")
            }!!
            val offlineGuestMsg2 = runBlocking {
                harness.guestChatManager.sendTextMessage(directConv.id, "Offline guest message #2")
            }!!
            assertEquals(ChatMessageStatus.FAILED, offlineGuestMsg1.status)
            assertEquals(ChatMessageStatus.FAILED, offlineGuestMsg2.status)

            val missedHostMsg = runBlocking {
                harness.hostChatManager.sendHostTextMessage(directConv.id, "Missed host message while disconnected")
            }!!

            // Reconnect with the exact same persistent guestPeerId
            val reconnected = harness.guestClient.connect("127.0.0.1", harness.port, harness.pairingToken)
            assertEquals(P2pGuestConnectionStatus.CONNECTED, reconnected.status)

            // Verify Host receives both flushed Guest messages and Guest receives the missed Host message without duplicates
            awaitCondition {
                runBlocking {
                    val hostMsgs = harness.hostRepo.getMessagesPage(directConv.id, null, 50, ChatIds.HOST_PEER_ID)
                    val guestMsgs = harness.guestRepo.getMessagesPage(directConv.id, null, 50, harness.guestPeerId)
                    val guest1OnHost = hostMsgs.count { it.clientMsgId == offlineGuestMsg1.clientMsgId }
                    val guest2OnHost = hostMsgs.count { it.clientMsgId == offlineGuestMsg2.clientMsgId }
                    val hostMsgOnGuest = guestMsgs.count { it.id == missedHostMsg.id }
                    val guest1Reconciled = guestMsgs.count {
                        it.clientMsgId == offlineGuestMsg1.clientMsgId && it.status != ChatMessageStatus.FAILED
                    }
                    guest1OnHost == 1 && guest2OnHost == 1 && hostMsgOnGuest == 1 && guest1Reconciled == 1
                }
            }
        } finally {
            harness.close()
        }
    }

    @Test
    fun `concurrent binary chat media upload and download with sha256 verification`() {
        val harness = createHarness(guestPeerId = "g_media_01")
        try {
            awaitCondition {
                guestConversations(harness).any { it.type == ConversationType.DIRECT }
            }
            val directConv = guestConversations(harness).first()

            // 1. Host sends 180 KB attachment -> Guest auto-downloads via OP_CHAT_MEDIA_DOWNLOAD & verifies SHA-256
            val (hostImported, hostBytes) = createOwnedMediaFile(
                storage = harness.hostMediaStorage,
                name = "host_photo.bin",
                sizeBytes = 180 * 1024,
                seed = 777L,
            )
            val hostMediaMsg = runBlocking {
                harness.hostChatManager.sendHostAttachmentMessage(
                    conversationId = directConv.id,
                    importedFile = hostImported,
                    messageType = ChatMessageType.FILE,
                    caption = "Check this binary",
                )
            }!!

            awaitCondition {
                runBlocking {
                    val guestMsg = harness.guestRepo.getMessageById(hostMediaMsg.id)
                    val path = guestMsg?.primaryAttachment?.localFilePath
                    !path.isNullOrBlank() && File(path).exists() && File(path).length() == hostBytes.size.toLong()
                }
            }
            val guestDownloadedFile = runBlocking {
                File(harness.guestRepo.getMessageById(hostMediaMsg.id)!!.primaryAttachment!!.localFilePath)
            }
            assertArrayEquals(hostBytes, guestDownloadedFile.readBytes())
            assertEquals(sha256Hex(hostImported.file), sha256Hex(guestDownloadedFile))

            // 2. Guest uploads 180 KB attachment -> Host receives via OP_CHAT_MEDIA_UPLOAD & verifies SHA-256
            val (guestImported, _) = createOwnedMediaFile(
                storage = harness.guestMediaStorage,
                name = "guest_clip.bin",
                sizeBytes = 180 * 1024,
                seed = 888L,
            )
            val guestMediaMsg = runBlocking {
                harness.guestChatManager.sendAttachmentMessage(
                    conversationId = directConv.id,
                    importedFile = guestImported,
                    messageType = ChatMessageType.FILE,
                    caption = "Guest binary upload",
                )
            }!!

            awaitCondition {
                runBlocking {
                    val hostMsgs = harness.hostRepo.getMessagesPage(directConv.id, null, 30, ChatIds.HOST_PEER_ID)
                    val received = hostMsgs.firstOrNull { it.clientMsgId == guestMediaMsg.clientMsgId }
                    val path = received?.primaryAttachment?.localFilePath
                    val guestSide = harness.guestRepo.getMessagesPage(directConv.id, null, 30, harness.guestPeerId)
                        .firstOrNull { it.clientMsgId == guestMediaMsg.clientMsgId }
                    !path.isNullOrBlank() && File(path).exists() &&
                        guestSide != null && guestSide.status != ChatMessageStatus.SENDING
                }
            }

            val hostReceivedAtt = runBlocking {
                harness.hostRepo.getMessagesPage(directConv.id, null, 30, ChatIds.HOST_PEER_ID)
                    .first { it.clientMsgId == guestMediaMsg.clientMsgId }
                    .primaryAttachment!!
            }
            assertEquals(sha256Hex(guestImported.file), sha256Hex(File(hostReceivedAtt.localFilePath)))
            assertEquals(
                P2pTransferStatus.COMPLETED,
                harness.guestTracker.transfers.value.first { it.chatClientMsgId == guestMediaMsg.clientMsgId }.status,
            )
        } finally {
            harness.close()
        }
    }

    @Test
    fun `group invite join and security enforcement against muted or unauthorized peers`() {
        val harness = createHarness(guestPeerId = "g_sec_01")
        try {
            awaitCondition {
                guestConversations(harness).any { it.type == ConversationType.DIRECT }
            }
            val directConv = guestConversations(harness).first()

            // Host creates a group with an invite code & Guest joins via joinGroupByInviteCode
            val group = runBlocking {
                harness.hostChatManager.createGroup(
                    title = "Field Crew",
                    description = "Hotspot group",
                    avatarEmoji = "🚀",
                    memberPeerIds = emptyList(),
                )
            }
            val inviteCode = group.inviteCode!!
            assertTrue(harness.guestChatManager.joinGroupByInviteCode(inviteCode))

            awaitCondition {
                guestConversations(harness).any { it.id == group.id }
            }

            // Host mutes Guest in the group -> Guest's subsequent group message must be rejected by Host
            runBlocking {
                harness.hostChatManager.setGroupMemberMuted(
                    conversationId = group.id,
                    actorId = ChatIds.HOST_PEER_ID,
                    actorName = "HostPixel",
                    targetPeerId = harness.guestPeerId,
                    muted = true,
                )
            }

            val blockedMsg = runBlocking {
                harness.guestChatManager.sendTextMessage(group.id, "Muted user attempting to post")
            }!!
            awaitCondition {
                runBlocking {
                    harness.guestRepo.getMessagesPage(group.id, null, 20, harness.guestPeerId)
                        .firstOrNull { it.clientMsgId == blockedMsg.clientMsgId }
                        ?.status == ChatMessageStatus.FAILED
                }
            }
            val onHostGroupMsgs = runBlocking {
                harness.hostRepo.getMessagesPage(group.id, null, 20, ChatIds.HOST_PEER_ID)
            }
            assertFalse(onHostGroupMsgs.any { it.clientMsgId == blockedMsg.clientMsgId })

            // Spoofed senderId in raw P2P envelope cannot impersonate Host or another peer
            assertTrue(
                harness.guestClient.sendControlFrame(
                    P2pProtocol.TYPE_CHAT_ENVELOPE,
                    P2pChatProtocol.wrapEnvelope(
                        JSONObject()
                            .put("type", "send_message")
                            .put("conversationId", directConv.id)
                            .put("clientMsgId", "spoof-id-99")
                            .put("senderId", ChatIds.HOST_PEER_ID)
                            .put("body", "Impersonated text"),
                    ),
                ),
            )
            awaitCondition {
                runBlocking {
                    harness.hostRepo.getMessagesPage(directConv.id, null, 30, ChatIds.HOST_PEER_ID)
                        .any { it.clientMsgId == "spoof-id-99" }
                }
            }
            val spoofedStored = runBlocking {
                harness.hostRepo.getMessagesPage(directConv.id, null, 30, ChatIds.HOST_PEER_ID)
                    .first { it.clientMsgId == "spoof-id-99" }
            }
            // Sender must be locked to the authenticated session peerId, never the forged senderId
            assertEquals(harness.guestPeerId, spoofedStored.senderId)

            // Host creates a private group NOT including guest -> Host uploads attachment there -> Guest binary download must be denied
            val privateGroup = runBlocking {
                harness.hostChatManager.createGroup(
                    title = "Private Host Only",
                    description = "Restricted",
                    avatarEmoji = "🔒",
                    memberPeerIds = emptyList(),
                )
            }
            val (secretFile, _) = createOwnedMediaFile(harness.hostMediaStorage, "secret.bin", 8192, seed = 999L)
            val secretMsg = runBlocking {
                harness.hostChatManager.sendHostAttachmentMessage(
                    conversationId = privateGroup.id,
                    importedFile = secretFile,
                    messageType = ChatMessageType.FILE,
                )
            }!!
            val secretAttId = secretMsg.primaryAttachment!!.id

            // Open an authenticated binary stream as Guest and request unauthorized secretAttId -> Host must refuse with ok = false
            val sessionToken = harness.pairingManager.peers.value.first { it.peerId == harness.guestPeerId }.sessionToken
            val (sock, input, output) = harness.guestClient.openBinaryStreamSocket()
            val ack = sock.use {
                val reqHeader = JSONObject()
                    .put("op", P2pStreamCodec.OP_CHAT_MEDIA_DOWNLOAD)
                    .put("sessionToken", sessionToken)
                    .put("attachmentId", secretAttId)
                    .put("transferId", "unauth-dl-1")
                    .put("offsetBytes", 0L)
                P2pProtocol.writeControlFrame(output, P2pStreamCodec.TYPE_STREAM_HEADER, reqHeader)
                P2pProtocol.readControlFrame(input)
            }
            assertNotNull(ack)
            assertFalse(ack!!.optBoolean("ok", true))
        } finally {
            harness.close()
        }
    }
}

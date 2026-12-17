package com.example.ui

import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.chat.model.ChatAttachment
import com.example.chat.model.ChatConversation
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatMessageStatus
import com.example.chat.model.ChatMessageType
import com.example.chat.model.ConversationType
import com.example.chat.model.SenderRole
import com.example.domain.model.AppSettings
import com.example.domain.model.ConnectionMode
import com.example.domain.model.HotspotRole
import com.example.domain.model.InterfaceMode
import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.ServerState
import com.example.hotspot.HotspotDiagnosticsSnapshot
import com.example.hotspot.HotspotGuestState
import com.example.hotspot.HotspotHostState
import com.example.p2p.P2pGuestConnectionInfo
import com.example.p2p.P2pGuestConnectionStatus
import com.example.p2p.P2pTransferDirection
import com.example.p2p.P2pTransferItem
import com.example.p2p.P2pTransferStatus
import com.example.ui.chat.ChatListScreen
import com.example.ui.chat.ConversationScreen
import com.example.ui.screens.HotspotDashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.LocalShareTheme
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HotspotChatUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `hotspot dashboard chat button displays unread badge and triggers callback`() {
        var openedChat = false
        composeRule.setContent {
            LocalShareTheme {
                HotspotDashboardScreen(
                    settings = AppSettings(connectionMode = ConnectionMode.HOTSPOT_P2P, hotspotRole = HotspotRole.HOST),
                    hostState = HotspotHostState(),
                    guestState = HotspotGuestState(),
                    diagnostics = HotspotDiagnosticsSnapshot(),
                    qrBitmap = null,
                    files = emptyList(),
                    pendingUploadsCount = 0,
                    transfers = emptyList(),
                    remoteHostFiles = emptyList(),
                    hotspotSettingsIntents = listOf(Intent()),
                    wifiSettingsIntent = Intent(),
                    onSelectRole = {},
                    onStartHostSharing = {},
                    onStopHostSharing = {},
                    onDisconnectPeer = {},
                    onBlockPeer = {},
                    onAddHostFiles = {},
                    onStartGuestScanning = {},
                    onStopGuestScanning = {},
                    onConnectGuestQr = {},
                    onConnectGuestManual = { _, _, _ -> },
                    onDisconnectGuest = {},
                    onRefreshRemoteFiles = {},
                    onSendGuestFiles = {},
                    onDownloadRemoteFiles = {},
                    onPauseTransfer = {},
                    onResumeTransfer = {},
                    onRetryTransfer = {},
                    onCancelTransfer = {},
                    onClearFinishedTransfers = {},
                    onRefreshDiagnostics = {},
                    onOpenQrFullscreen = {},
                    onOpenSendScreen = {},
                    onOpenReceiveScreen = {},
                    onOpenFile = {},
                    onOpenSettings = {},
                    chatUnreadCount = 4,
                    onOpenHotspotChat = { openedChat = true },
                )
            }
        }

        composeRule.onNodeWithTag("hotspot_open_chat_button").assertIsDisplayed()
        composeRule.onNodeWithText("4", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("hotspot_open_chat_button").performClick()
        assertTrue(openedChat)
    }

    @Test
    fun `chat list screen adapts for hotspot host and guest roles and submits join group code`() {
        var isGuest by mutableStateOf(false)
        var joinedCode = ""
        var switchedToFiles = false

        val hostState = HotspotHostState(
            isSharingActive = true,
            selectedHostIp = "192.168.43.1",
            boundPort = 9091,
        )
        val guestState = HotspotGuestState(
            connectionInfo = P2pGuestConnectionInfo(
                status = P2pGuestConnectionStatus.CONNECTED,
                hostIp = "192.168.43.1",
                hostPort = 9091,
                hostName = "HostPhone",
            ),
        )

        composeRule.setContent {
            LocalShareTheme {
                ChatListScreen(
                    conversations = emptyList(),
                    activeConversationId = null,
                    typingPeers = emptyMap(),
                    serverState = ServerState(),
                    networkSnapshot = NetworkSnapshot(),
                    sessions = emptyList(),
                    hasActiveQr = false,
                    isHotspotMode = true,
                    isHotspotGuest = isGuest,
                    hotspotHostState = hostState,
                    hotspotGuestState = guestState,
                    onSwitchToHotspotFiles = { switchedToFiles = true },
                    onJoinGroupByCode = { code -> joinedCode = code },
                    onSelectConversation = {},
                    onStartServer = {},
                    onStopServer = {},
                    onRestartServer = {},
                    onOpenQr = {},
                    onUrlCopied = {},
                    onOpenDevices = {},
                    onOpenSettings = {},
                    onTogglePin = {},
                    onToggleMute = {},
                    onToggleArchive = {},
                    onToggleMarkUnread = {},
                    onRenamePeer = { _, _ -> },
                    onDeleteConversation = {},
                )
            }
        }

        // Host mode verifies Host banner and controls
        composeRule.onNodeWithTag("hotspot_chat_host_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_switch_to_files_button").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_new_group_button").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_controls_button").assertIsDisplayed()

        // Switch to Guest role -> Host-only buttons disappear, Join Group dialog works
        isGuest = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hotspot_chat_guest_banner").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("chat_controls_button").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("chat_new_group_button").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("chat_join_group_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("join_group_code_input").performTextInput("CREW42")
        composeRule.onNodeWithTag("confirm_join_group_button").performClick()
        composeRule.waitForIdle()
        assertEquals("CREW42", joinedCode)

        composeRule.onNodeWithTag("chat_switch_to_files_button").performClick()
        assertTrue(switchedToFiles)
    }

    @Test
    fun `conversation screen renders guest alignment offline banner attachment transfer cancel and hides host send options`() {
        var isGuest by mutableStateOf(true)
        var cancelledTransferId = ""

        val conv = ChatConversation(
            id = "direct_g_guest1",
            type = ConversationType.DIRECT,
            title = "HostDevice",
            peerId = "g_guest1",
            isOnline = false,
        )
        val guestAttachment = ChatAttachment(
            id = "att_1",
            messageId = "m_guest_1",
            conversationId = conv.id,
            fileName = "archive.zip",
            mimeType = "application/zip",
            sizeBytes = 2_000_000L,
            localFilePath = "",
        )
        val messages = listOf(
            ChatMessage(
                id = "m_host_1",
                clientMsgId = "c_host_1",
                conversationId = conv.id,
                senderId = ChatIds.HOST_PEER_ID,
                senderName = "HostDevice",
                senderRole = SenderRole.HOST,
                body = "Incoming host message",
                createdAtMs = 1_000L,
            ),
            ChatMessage(
                id = "m_guest_1",
                clientMsgId = "c_guest_1",
                conversationId = conv.id,
                senderId = "g_guest1",
                senderName = "MyGuest",
                senderRole = SenderRole.GUEST,
                messageType = ChatMessageType.FILE,
                body = "",
                status = ChatMessageStatus.SENDING,
                createdAtMs = 2_000L,
                attachments = listOf(guestAttachment),
            ),
        )
        val transfer = P2pTransferItem(
            id = "tx_att_1",
            fileName = "archive.zip",
            mimeType = "application/zip",
            direction = P2pTransferDirection.SEND,
            status = P2pTransferStatus.TRANSFERRING,
            bytesTransferred = 900_000L,
            totalBytes = 2_000_000L,
            peerIp = "192.168.43.1",
            peerName = "HostDevice",
            chatConversationId = conv.id,
            chatClientMsgId = "c_guest_1",
            chatAttachmentId = "att_1",
        )

        composeRule.setContent {
            LocalShareTheme {
                ConversationScreen(
                    conversation = conv,
                    allConversations = listOf(conv),
                    typingPeerName = null,
                    showBackButton = true,
                    viewerPeerId = if (isGuest) "g_guest1" else ChatIds.HOST_PEER_ID,
                    isHotspotMode = true,
                    isHotspotGuest = isGuest,
                    offlineBannerText = "Host offline — queued until reconnect",
                    attachmentTransfers = mapOf("att_1" to transfer),
                    onCancelAttachmentTransfer = { cancelledTransferId = it },
                    observeMessages = { _, _ -> flowOf(messages) },
                    hasOlderMessages = { _, _ -> false },
                    searchMessages = { _, _ -> emptyList() },
                    onBack = {},
                    onSendMessage = { _, _, _, _, _, _ -> },
                    onSendSticker = { _, _, _, _ -> },
                    onSendMediaUris = { _, _, _, _, _, _, _ -> },
                    onSendVoiceNote = { _, _, _, _, _ -> },
                    onEditMessage = { _, _ -> },
                    onDeleteMessage = { _, _ -> },
                    onTogglePinMessage = { _, _ -> },
                    onToggleReaction = { _, _ -> },
                    onForwardMessages = { _, _ -> },
                    onSetAutoDelete = {},
                    onMarkViewOnceViewed = {},
                    onOpenOwnedMedia = { _, _, _ -> },
                    onExportOwnedMedia = { _, _, _ -> },
                    onTypingChanged = {},
                    onMarkRead = {},
                    onSaveDraft = {},
                    onTogglePin = {},
                    onToggleMute = {},
                    onToggleArchive = {},
                    onRenamePeer = {},
                    onDeleteConversation = {},
                    onMessageCopied = {},
                )
            }
        }

        composeRule.onNodeWithTag("conversation_offline_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_bubble_m_host_1").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_bubble_m_guest_1").assertIsDisplayed()
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex))
            .performScrollToNode(hasTestTag("chat_cancel_transfer_att_1"))
        composeRule.onNodeWithTag("chat_attachment_transfer_att_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("chat_cancel_transfer_att_1").performClick()
        assertEquals("tx_att_1", cancelledTransferId)

        // Type message text so canSend=true; Guest must still hide Host-only schedule/send-options menu
        composeRule.onNodeWithTag("chat_composer_input").performTextInput("Hello")
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("chat_send_options_button").fetchSemanticsNodes().size)

        // When Host views the same screen, send-options button becomes available
        isGuest = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_send_options_button").assertIsDisplayed()
    }

    @Test
    fun `settings screen shows interface mode in hotspot mode and hides chat controls for guest`() {
        var settingsState by mutableStateOf(
            AppSettings(
                connectionMode = ConnectionMode.HOTSPOT_P2P,
                hotspotRole = HotspotRole.HOST,
                interfaceMode = InterfaceMode.CHAT,
            ),
        )

        composeRule.setContent {
            LocalShareTheme {
                SettingsScreen(
                    settings = settingsState,
                    onUpdateConnectionMode = { settingsState = settingsState.copy(connectionMode = it) },
                    onUpdateHotspotRole = { settingsState = settingsState.copy(hotspotRole = it) },
                    onUpdateInterfaceMode = { settingsState = settingsState.copy(interfaceMode = it) },
                    onUpdatePort = {},
                    onUpdateDeviceName = {},
                    onUpdateMaxUploadMb = {},
                    onUpdateRequireUploadApproval = {},
                    onUpdateRequireSessionToken = {},
                    onUpdateCustomSessionToken = {},
                    onUpdateSessionTimeout = {},
                    onUpdateKeepScreenAwake = {},
                    onClearTemporaryFiles = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex))
            .performScrollToNode(hasTestTag("interface_mode_chat_chip"))
        composeRule.onNodeWithTag("interface_mode_file_sharing_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("interface_mode_chat_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_open_chat_controls_button").assertIsDisplayed()

        // Switch role to Guest -> Chat Mode chip remains clickable, Host-only Chat Controls card hides
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex))
            .performScrollToNode(hasTestTag("settings_hotspot_role_guest"))
        composeRule.onNodeWithTag("settings_hotspot_role_guest").performClick()
        composeRule.waitForIdle()
        assertEquals(HotspotRole.GUEST, settingsState.hotspotRole)
        assertEquals(0, composeRule.onAllNodesWithTag("settings_open_chat_controls_button").fetchSemanticsNodes().size)
    }
}

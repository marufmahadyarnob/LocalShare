package com.example.ui

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.domain.model.AppSettings
import com.example.domain.model.ConnectionMode
import com.example.domain.model.HotspotRole
import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.ServerState
import com.example.hotspot.ApStateHint
import com.example.hotspot.CandidateIpEvaluation
import com.example.hotspot.HotspotDiagnosticsSnapshot
import com.example.hotspot.HotspotErrorCode
import com.example.hotspot.HotspotGuestState
import com.example.hotspot.HotspotHostState
import com.example.hotspot.HotspotInterfaceClass
import com.example.hotspot.HotspotNetworkSnapshot
import com.example.hotspot.HotspotSelectionResult
import com.example.hotspot.InterfaceEvaluation
import com.example.hotspot.InterfaceIpv4Entry
import com.example.hotspot.InterfaceUpState
import com.example.p2p.P2pGuestConnectionInfo
import com.example.p2p.P2pGuestConnectionStatus
import com.example.p2p.P2pRemoteFileItem
import com.example.p2p.P2pTransferDirection
import com.example.p2p.P2pTransferItem
import com.example.p2p.P2pTransferStatus
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.HotspotDashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.LocalShareTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HotspotUiIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `settings connection mode switches between wifi and hotspot and toggles role`() {
        var settingsState by mutableStateOf(
            AppSettings(connectionMode = ConnectionMode.WIFI_BROWSER, hotspotRole = HotspotRole.HOST),
        )

        composeRule.setContent {
            LocalShareTheme {
                SettingsScreen(
                    settings = settingsState,
                    onUpdateConnectionMode = { mode -> settingsState = settingsState.copy(connectionMode = mode) },
                    onUpdateHotspotRole = { role -> settingsState = settingsState.copy(hotspotRole = role) },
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

        composeRule.onNodeWithTag("connection_mode_wifi_tile").assertIsDisplayed()
        composeRule.onNodeWithTag("connection_mode_hotspot_tile").performClick()
        composeRule.waitForIdle()
        assertEquals(ConnectionMode.HOTSPOT_P2P, settingsState.connectionMode)

        composeRule.onNodeWithTag("settings_hotspot_role_guest").performClick()
        composeRule.waitForIdle()
        assertEquals(HotspotRole.GUEST, settingsState.hotspotRole)
    }

    @Test
    fun `hotspot host dashboard shows pairing qr, endpoint, and expandable diagnostics`() {
        val sampleDiagnostics = HotspotDiagnosticsSnapshot(
            network = HotspotNetworkSnapshot(
                apStateHint = ApStateHint.ENABLED,
                activeTetherHints = listOf("ap0"),
                selection = HotspotSelectionResult(
                    selectedIpv4 = "192.168.43.1",
                    selectedInterfaceName = "ap0",
                    hotspotInterfaceDetected = true,
                    interfaceEvaluations = listOf(
                        InterfaceEvaluation(
                            name = "ap0",
                            upState = InterfaceUpState.UP,
                            classification = HotspotInterfaceClass.HOTSPOT_AP,
                            isTetherHinted = true,
                            ipv4Addresses = listOf(InterfaceIpv4Entry("192.168.43.1", 24)),
                            ipv6Addresses = emptyList(),
                            excluded = false,
                        ),
                    ),
                    candidateEvaluations = listOf(
                        CandidateIpEvaluation(
                            interfaceName = "ap0",
                            ipAddress = "192.168.43.1",
                            prefixLength = 24,
                            classification = HotspotInterfaceClass.HOTSPOT_AP,
                            score = 1000,
                            accepted = true,
                            reason = "Selected hotspot AP interface",
                        ),
                    ),
                    errorCode = HotspotErrorCode.NONE,
                    statusDetail = "Hotspot interface ready",
                ),
            ),
            serverBindingStatus = "Listening (0.0.0.0:8989)",
            boundAddress = "0.0.0.0",
            servicePort = 8989,
            discoveryStatus = "Advertising UDP+NSD",
        )
        var stopCalled = false

        composeRule.setContent {
            LocalShareTheme {
                HotspotDashboardScreen(
                    settings = AppSettings(
                        connectionMode = ConnectionMode.HOTSPOT_P2P,
                        hotspotRole = HotspotRole.HOST,
                        deviceName = "Pixel Host",
                    ),
                    hostState = HotspotHostState(
                        isSharingActive = true,
                        isHotspotEnabled = true,
                        hotspotInterfaceDetected = true,
                        selectedHostIp = "192.168.43.1",
                        selectedInterfaceName = "ap0",
                        boundPort = 8989,
                        qrPayloadUri = "localshare://p2p?v=1&ip=192.168.43.1&port=8989&id=host1&name=Pixel&tok=ABCDEFGH1234&exp=999999",
                        pairingToken = "ABCDEFGH1234",
                        statusMessage = "Sharing natively on 192.168.43.1:8989",
                    ),
                    guestState = HotspotGuestState(),
                    diagnostics = sampleDiagnostics,
                    qrBitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).asImageBitmap(),
                    files = emptyList(),
                    pendingUploadsCount = 0,
                    transfers = emptyList(),
                    remoteHostFiles = emptyList(),
                    hotspotSettingsIntents = listOf(Intent("android.settings.WIFI_AP_SETTINGS")),
                    wifiSettingsIntent = Intent("android.settings.WIFI_SETTINGS"),
                    onSelectRole = {},
                    onStartHostSharing = {},
                    onStopHostSharing = { stopCalled = true },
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
                )
            }
        }

        composeRule.onNodeWithTag("hotspot_host_endpoint_text").assertIsDisplayed()
        composeRule.onNodeWithTag("hotspot_stop_sharing_button").performClick()
        assertTrue(stopCalled)
        composeRule.onNodeWithTag("hotspot_host_list")
            .performScrollToNode(hasTestTag("hotspot_host_qr_preview"))
        composeRule.onNodeWithTag("hotspot_host_qr_preview").assertIsDisplayed()

        composeRule.onNodeWithTag("hotspot_host_list")
            .performScrollToNode(hasTestTag("hotspot_diagnostics_toggle"))
        composeRule.onNodeWithTag("hotspot_diagnostics_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hotspot_copy_diagnostics_button").assertExists()
    }

    @Test
    fun `hotspot guest dashboard supports gateway auto-fill, remote download, and transfer pause`() {
        var manualIp = ""
        var manualPort = 0
        var manualToken: String? = null
        var pausedTransferId: String? = null
        var downloadedIds: List<String> = emptyList()

        var guestState by mutableStateOf(
            HotspotGuestState(
                connectionInfo = P2pGuestConnectionInfo(status = P2pGuestConnectionStatus.DISCONNECTED),
                isWifiStaConnected = true,
                wifiStaIp = "192.168.43.120",
                suggestedHostGatewayIp = "192.168.43.1",
            ),
        )
        var remoteFiles by mutableStateOf<List<P2pRemoteFileItem>>(emptyList())

        composeRule.setContent {
            LocalShareTheme {
                HotspotDashboardScreen(
                    settings = AppSettings(
                        connectionMode = ConnectionMode.HOTSPOT_P2P,
                        hotspotRole = HotspotRole.GUEST,
                    ),
                    hostState = HotspotHostState(),
                    guestState = guestState,
                    diagnostics = HotspotDiagnosticsSnapshot(),
                    qrBitmap = null,
                    files = emptyList(),
                    pendingUploadsCount = 0,
                    transfers = listOf(
                        P2pTransferItem(
                            id = "tx_1",
                            fileName = "archive.zip",
                            mimeType = "application/zip",
                            direction = P2pTransferDirection.RECEIVE,
                            status = P2pTransferStatus.TRANSFERRING,
                            bytesTransferred = 512L,
                            totalBytes = 1024L,
                            speedBytesPerSec = 256L,
                            etaSeconds = 2L,
                            peerIp = "192.168.43.1",
                            peerName = "Host",
                        ),
                    ),
                    remoteHostFiles = remoteFiles,
                    hotspotSettingsIntents = emptyList(),
                    wifiSettingsIntent = Intent("android.settings.WIFI_SETTINGS"),
                    onSelectRole = {},
                    onStartHostSharing = {},
                    onStopHostSharing = {},
                    onDisconnectPeer = {},
                    onBlockPeer = {},
                    onAddHostFiles = {},
                    onStartGuestScanning = {},
                    onStopGuestScanning = {},
                    onConnectGuestQr = {},
                    onConnectGuestManual = { ip, port, tok ->
                        manualIp = ip
                        manualPort = port
                        manualToken = tok
                    },
                    onDisconnectGuest = {},
                    onRefreshRemoteFiles = {},
                    onSendGuestFiles = {},
                    onDownloadRemoteFiles = { items -> downloadedIds = items.map { it.fileId } },
                    onPauseTransfer = { pausedTransferId = it },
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
                )
            }
        }

        composeRule.onNodeWithTag("hotspot_guest_list")
            .performScrollToNode(hasTestTag("hotspot_manual_connect_toggle"))
        composeRule.onNodeWithTag("hotspot_manual_connect_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hotspot_guest_list")
            .performScrollToNode(hasTestTag("hotspot_manual_connect_submit"))

        composeRule.onNodeWithTag("hotspot_use_gateway_chip").performClick()
        composeRule.onNodeWithTag("hotspot_manual_token_input").performTextInput("TOKEN123456")
        composeRule.onNodeWithTag("hotspot_manual_connect_submit").performClick()

        assertEquals("192.168.43.1", manualIp)
        assertEquals(8989, manualPort)
        assertEquals("TOKEN123456", manualToken)

        // Transition Guest state to Connected and verify remote file download + transfer pause
        guestState = HotspotGuestState(
            connectionInfo = P2pGuestConnectionInfo(
                status = P2pGuestConnectionStatus.CONNECTED,
                hostIp = "192.168.43.1",
                hostPort = 8989,
                hostName = "Pixel Host",
            ),
        )
        remoteFiles = listOf(
            P2pRemoteFileItem(
                fileId = "file_42",
                displayName = "photo.jpg",
                sizeBytes = 2048L,
                mimeType = "image/jpeg",
                addedAtMs = 1L,
            ),
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hotspot_guest_list")
            .performScrollToNode(hasTestTag("download_remote_file_file_42"))
        composeRule.onNodeWithTag("download_remote_file_file_42").performClick()
        assertEquals(listOf("file_42"), downloadedIds)

        composeRule.onNodeWithTag("hotspot_guest_list")
            .performScrollToNode(hasTestTag("p2p_pause_tx_1"))
        composeRule.onNodeWithTag("p2p_pause_tx_1").performClick()
        assertEquals("tx_1", pausedTransferId)
    }

    @Test
    fun `wifi mode home screen stays preserved and does not render hotspot ui`() {
        composeRule.setContent {
            LocalShareTheme {
                HomeScreen(
                    serverState = ServerState(),
                    networkSnapshot = NetworkSnapshot(),
                    qrBitmap = null,
                    files = emptyList(),
                    texts = emptyList(),
                    pendingUploads = emptyList(),
                    transfers = emptyList(),
                    sessions = emptyList(),
                    onStartServer = {},
                    onStopServer = {},
                    onRestartServer = {},
                    onDismissError = {},
                    onCancelTransfer = {},
                    onClearFinishedTransfers = {},
                    onOpenFile = {},
                    onShareFile = {},
                    onShareMarkedFiles = {},
                    onExportFile = { _, _ -> },
                    onExportAllFiles = {},
                    onDeleteAllFiles = {},
                    onDeleteMarkedFiles = {},
                    onTogglePinFile = {},
                    onToggleArchiveFile = {},
                    onRenameFile = { _, _ -> },
                    onDeleteFile = {},
                    onApprovePending = {},
                    onRejectPending = {},
                    onTogglePinText = {},
                    onToggleArchiveText = {},
                    onDeleteText = {},
                    onTextCopied = {},
                    onOpenDevices = {},
                    onOpenSendScreen = {},
                    onOpenReceiveScreen = {},
                    onOpenQrFullscreen = {},
                    onOpenSettings = {},
                    onUrlCopied = {},
                )
            }
        }

        composeRule.onNodeWithText("LocalShare").assertIsDisplayed()
        composeRule.onNodeWithTag("hotspot_role_host_tab").assertDoesNotExist()
    }
}

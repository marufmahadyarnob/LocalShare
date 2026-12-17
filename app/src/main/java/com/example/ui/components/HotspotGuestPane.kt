package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.FileOrigin
import com.example.domain.model.SharedFileItem
import com.example.hotspot.HotspotDiagnosticsSnapshot
import com.example.hotspot.HotspotGuestState
import com.example.p2p.P2pGuestConnectionStatus
import com.example.p2p.P2pProtocol
import com.example.p2p.P2pRemoteFileItem
import com.example.p2p.P2pTransferItem
import com.example.security.SecurityValidator
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber

@Composable
fun HotspotGuestPane(
    guestState: HotspotGuestState,
    diagnostics: HotspotDiagnosticsSnapshot,
    remoteFiles: List<P2pRemoteFileItem>,
    receivedFiles: List<SharedFileItem>,
    transfers: List<P2pTransferItem>,
    onOpenWifiSettings: () -> Unit,
    onStartScanning: () -> Unit,
    onStopScanning: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onConnectManual: (String, Int, String?) -> Unit,
    onDisconnect: () -> Unit,
    onRefreshRemoteFiles: () -> Unit,
    onSendFilesToHost: () -> Unit,
    onDownloadRemoteFiles: (List<P2pRemoteFileItem>) -> Unit,
    onOpenReceiveScreen: () -> Unit,
    onOpenFile: (SharedFileItem) -> Unit,
    onPauseTransfer: (String) -> Unit,
    onResumeTransfer: (String) -> Unit,
    onRetryTransfer: (String) -> Unit,
    onCancelTransfer: (String) -> Unit,
    onClearFinishedTransfers: () -> Unit,
    onRefreshNetwork: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val connInfo = guestState.connectionInfo
    val isConnected = connInfo.status == P2pGuestConnectionStatus.CONNECTED
    val isConnecting = connInfo.status == P2pGuestConnectionStatus.CONNECTING

    var hostIpInput by rememberSaveable { mutableStateOf("") }
    var portInput by rememberSaveable { mutableStateOf(P2pProtocol.DEFAULT_TCP_PORT.toString()) }
    var tokenInput by rememberSaveable { mutableStateOf("") }
    var showManualCard by rememberSaveable { mutableStateOf(false) }

    val parsedPort = portInput.toIntOrNull()
    val isManualValid = SecurityValidator.isLocalNetworkIp(hostIpInput.trim()) &&
        parsedPort != null &&
        SecurityValidator.isValidPort(parsedPort) &&
        tokenInput.trim().length >= 8

    val accent = when (connInfo.status) {
        P2pGuestConnectionStatus.CONNECTED -> SuccessGreen
        P2pGuestConnectionStatus.CONNECTING -> WarningAmber
        P2pGuestConnectionStatus.ERROR -> ErrorRed
        P2pGuestConnectionStatus.DISCONNECTED -> if (guestState.isWifiStaConnected) ElectricBlue else SecondaryText
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("hotspot_guest_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Guest Connection Header Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MidnightSurface,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.36f)),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                modifier = Modifier.size(40.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = accent.copy(alpha = 0.16f),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.PhoneAndroid,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = if (isConnected) connInfo.hostName ?: "Connected Host" else "Connect to Host",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = PrimaryText,
                                )
                                Text(
                                    text = when (connInfo.status) {
                                        P2pGuestConnectionStatus.CONNECTED -> "${connInfo.hostIp}:${connInfo.hostPort}"
                                        P2pGuestConnectionStatus.CONNECTING -> "Pairing with Host..."
                                        P2pGuestConnectionStatus.ERROR -> "Connection Failed"
                                        P2pGuestConnectionStatus.DISCONNECTED -> if (guestState.isWifiStaConnected) {
                                            "Hotspot Wi-Fi Ready (${guestState.wifiStaIp})"
                                        } else {
                                            "Join Host Hotspot Wi-Fi"
                                        }
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accent,
                                )
                            }
                        }

                        IconButton(
                            onClick = onRefreshNetwork,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("hotspot_guest_refresh_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.cd_refresh_diagnostics),
                                tint = ElectricBlue,
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MidnightBackground,
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Text(
                            text = guestState.statusMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (connInfo.status == P2pGuestConnectionStatus.ERROR) ErrorRed else PrimaryText,
                            modifier = Modifier.padding(12.dp),
                        )
                    }

                    if (!isConnected) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = onOpenQrScanner,
                                enabled = !isConnecting,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("hotspot_guest_scan_qr_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ElectricBlue,
                                    contentColor = MidnightBackground,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QrCodeScanner,
                                    contentDescription = stringResource(R.string.cd_scan_qr),
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scan QR", fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = onOpenWifiSettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("hotspot_guest_wifi_settings_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, BorderSlate),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryText),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Wifi,
                                    contentDescription = stringResource(R.string.cd_wifi_settings),
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Wi-Fi Settings", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = onSendFilesToHost,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("hotspot_guest_send_files_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SuccessGreen,
                                    contentColor = MidnightBackground,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AddCircleOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Send Files", fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = onDisconnect,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("hotspot_guest_disconnect_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.55f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LinkOff,
                                    contentDescription = "Disconnect from Host",
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Disconnect")
                            }
                        }
                    }
                }
            }
        }

        // 2. Discovery & Manual Connect while disconnected
        if (!isConnected) {
            item {
                HotspotNearbyHostsCard(
                    guestState = guestState,
                    onStartScanning = onStartScanning,
                    onStopScanning = onStopScanning,
                    onSelectHost = { host ->
                        hostIpInput = host.ipAddress
                        portInput = host.port.toString()
                        showManualCard = true
                    },
                )
            }

            item {
                HotspotManualConnectCard(
                    expanded = showManualCard,
                    onToggleExpanded = { showManualCard = !showManualCard },
                    suggestedGatewayIp = guestState.suggestedHostGatewayIp,
                    hostIpInput = hostIpInput,
                    onHostIpChange = { hostIpInput = it },
                    portInput = portInput,
                    onPortChange = { portInput = it.filter { ch -> ch.isDigit() }.take(5) },
                    tokenInput = tokenInput,
                    onTokenChange = { tokenInput = it },
                    isSubmitEnabled = isManualValid && !isConnecting,
                    onSubmit = {
                        parsedPort?.takeIf { isManualValid }?.let { validPort ->
                            onConnectManual(hostIpInput.trim(), validPort, tokenInput.trim())
                        }
                    },
                )
            }
        }

        // 3. Available Files from Host when connected
        if (isConnected) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MidnightSurface,
                    border = BorderStroke(1.dp, BorderSlate),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Available from Host (${remoteFiles.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = PrimaryText,
                            )
                            Row {
                                if (remoteFiles.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = { onDownloadRemoteFiles(remoteFiles) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("hotspot_guest_download_all_button"),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f)),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CloudDownload,
                                            contentDescription = null,
                                            tint = ElectricBlue,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Get All", color = ElectricBlue)
                                    }
                                }
                                IconButton(
                                    onClick = onRefreshRemoteFiles,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("hotspot_guest_refresh_files_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Refresh host files",
                                        tint = ElectricBlue,
                                    )
                                }
                            }
                        }

                        if (remoteFiles.isEmpty()) {
                            Text(
                                text = "The Host hasn't shared any files yet. You can still send files to the Host above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SecondaryText,
                            )
                        } else {
                            remoteFiles.forEach { file ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("remote_host_file_${file.fileId}"),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MidnightBackground,
                                    border = BorderStroke(1.dp, BorderSlate),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = file.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = PrimaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = formatBytes(file.sizeBytes),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SecondaryText,
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDownloadRemoteFiles(listOf(file)) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("download_remote_file_${file.fileId}"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Download,
                                                contentDescription = "Download ${file.displayName}",
                                                tint = ElectricBlue,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Received Files Quick Access
        val clientReceived = receivedFiles.filter { it.origin == FileOrigin.CLIENT_UPLOADED }
        if (clientReceived.isNotEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MidnightSurface,
                    border = BorderStroke(1.dp, BorderSlate),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Saved Files (${clientReceived.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = PrimaryText,
                            )
                            OutlinedButton(
                                onClick = onOpenReceiveScreen,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("hotspot_guest_open_saved_button"),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, BorderSlate),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = SuccessGreen,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Manage", color = PrimaryText)
                            }
                        }
                        clientReceived.take(3).forEach { saved ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onOpenFile(saved) },
                                shape = RoundedCornerShape(12.dp),
                                color = MidnightBackground,
                                border = BorderStroke(1.dp, BorderSlate),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = saved.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = PrimaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = formatBytes(saved.sizeBytes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SecondaryText,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Transfer Activity Queue
        item {
            HotspotTransferQueueSection(
                transfers = transfers,
                onPause = onPauseTransfer,
                onResume = onResumeTransfer,
                onRetry = onRetryTransfer,
                onCancel = onCancelTransfer,
                onClearFinished = onClearFinishedTransfers,
            )
        }

        // 6. Collapsible Network Diagnostics
        item {
            HotspotDiagnosticsCard(
                diagnostics = diagnostics,
                onRefresh = onRefreshNetwork,
                onCopyDiagnostics = onCopyDiagnostics,
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.ZoomOutMap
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.SharedFileItem
import com.example.hotspot.HotspotDiagnosticsSnapshot
import com.example.hotspot.HotspotErrorCode
import com.example.hotspot.HotspotHostState
import com.example.p2p.P2pPeerSession
import com.example.p2p.P2pTransferItem
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightElevatedSurface
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber

@Composable
fun HotspotHostPane(
    hostState: HotspotHostState,
    diagnostics: HotspotDiagnosticsSnapshot,
    qrBitmap: ImageBitmap?,
    deviceName: String,
    hostSharedFiles: List<SharedFileItem>,
    receivedFiles: List<SharedFileItem>,
    pendingUploadsCount: Int,
    transfers: List<P2pTransferItem>,
    onStartSharing: () -> Unit,
    onStopSharing: () -> Unit,
    onOpenHotspotSettings: () -> Unit,
    onRefreshNetwork: () -> Unit,
    onOpenQrFullscreen: () -> Unit,
    onCopyPairingUri: (String) -> Unit,
    onCopyToken: (String) -> Unit,
    onAddFilesToShare: () -> Unit,
    onOpenSendScreen: () -> Unit,
    onOpenReceiveScreen: () -> Unit,
    onDisconnectPeer: (String) -> Unit,
    onBlockPeer: (String) -> Unit,
    onPauseTransfer: (String) -> Unit,
    onResumeTransfer: (String) -> Unit,
    onRetryTransfer: (String) -> Unit,
    onCancelTransfer: (String) -> Unit,
    onClearFinishedTransfers: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val needsHotspotSetup = !hostState.isSharingActive &&
        (!hostState.isHotspotEnabled || hostState.selectedHostIp == null ||
            hostState.errorCode == HotspotErrorCode.HOTSPOT_NOT_ENABLED ||
            hostState.errorCode == HotspotErrorCode.HOST_IP_UNAVAILABLE)

    val statusColor = when {
        hostState.isSharingActive -> SuccessGreen
        hostState.selectedHostIp != null -> ElectricBlue
        hostState.isHotspotEnabled -> WarningAmber
        else -> SecondaryText
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("hotspot_host_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Host Hotspot Status & Start/Stop Control Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MidnightSurface,
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.36f)),
            ) {
                Column(
                    modifier = Modifier
                        .drawBehind {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(statusColor.copy(alpha = 0.12f), Color.Transparent),
                                    center = Offset(size.width * 0.2f, 0f),
                                    radius = size.width * 0.8f,
                                ),
                            )
                        }
                        .padding(16.dp),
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
                                color = statusColor.copy(alpha = 0.16f),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.CellTower,
                                        contentDescription = null,
                                        tint = statusColor,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = deviceName,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = PrimaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = when {
                                        hostState.isSharingActive -> "Native P2P Active"
                                        hostState.selectedHostIp != null -> "Hotspot Ready"
                                        hostState.isHotspotEnabled -> "Detecting Hotspot IP"
                                        else -> "Hotspot Inactive"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = statusColor,
                                )
                            }
                        }
                        IconButton(
                            onClick = onRefreshNetwork,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("hotspot_host_refresh_button"),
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
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = hostState.statusMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (hostState.errorCode != HotspotErrorCode.NONE) WarningAmber else PrimaryText,
                            )
                            if (hostState.selectedHostIp != null) {
                                val portLabel = hostState.boundPort?.let { ":$it" }.orEmpty()
                                val ifaceLabel = hostState.selectedInterfaceName?.let { " • $it" }.orEmpty()
                                Text(
                                    text = "${hostState.selectedHostIp}$portLabel$ifaceLabel",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                    color = ElectricBlue,
                                    modifier = Modifier.testTag("hotspot_host_endpoint_text"),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (needsHotspotSetup) {
                            OutlinedButton(
                                onClick = onOpenHotspotSettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("hotspot_open_settings_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.6f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricBlue),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SettingsApplications,
                                    contentDescription = stringResource(R.string.cd_hotspot_settings),
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Hotspot Settings", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        if (hostState.isSharingActive) {
                            Button(
                                onClick = onStopSharing,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("hotspot_stop_sharing_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ErrorRed.copy(alpha = 0.20f),
                                    contentColor = ErrorRed,
                                ),
                                border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.55f)),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Stop Sharing", fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Button(
                                onClick = onStartSharing,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("hotspot_start_sharing_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SuccessGreen,
                                    contentColor = MidnightBackground,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Start Sharing", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        // 2. Pairing QR Card when Host is actively sharing on verified Hotspot IP
        item {
            AnimatedVisibility(visible = hostState.isSharingActive && hostState.selectedHostIp != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MidnightSurface,
                    border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.34f)),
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
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QrCode2,
                                    contentDescription = null,
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "Guest Pairing Code",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = PrimaryText,
                                )
                            }
                            IconButton(
                                onClick = onOpenQrFullscreen,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("hotspot_host_qr_expand_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ZoomOutMap,
                                    contentDescription = stringResource(R.string.cd_fullscreen_qr),
                                    tint = ElectricBlue,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(116.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White)
                                    .clickable(onClick = onOpenQrFullscreen)
                                    .padding(8.dp)
                                    .testTag("hotspot_host_qr_preview"),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (qrBitmap != null) {
                                    Image(
                                        bitmap = qrBitmap,
                                        contentDescription = stringResource(R.string.cd_qr_code),
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Fit,
                                        filterQuality = FilterQuality.None,
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Host Endpoint",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SecondaryText,
                                )
                                Text(
                                    text = "${hostState.selectedHostIp}:${hostState.boundPort ?: 8989}",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                    color = PrimaryText,
                                )
                                hostState.pairingToken?.let { token ->
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onCopyToken(token) }
                                            .testTag("hotspot_copy_token_chip"),
                                        shape = RoundedCornerShape(10.dp),
                                        color = MidnightBackground,
                                        border = BorderStroke(1.dp, BorderSlate),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = "Token: $token",
                                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                                color = SuccessGreen,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.ContentCopy,
                                                contentDescription = "Copy pairing token",
                                                tint = SecondaryText,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                }
                                OutlinedButton(
                                    onClick = { hostState.qrPayloadUri?.let(onCopyPairingUri) },
                                    enabled = !hostState.qrPayloadUri.isNullOrBlank(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("hotspot_copy_qr_uri_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f)),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = null,
                                        tint = ElectricBlue,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Copy Pairing Link", color = ElectricBlue, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Share & Receive Files Quick Actions Card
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
                    Text(
                        text = "Files & Sharing",
                        style = MaterialTheme.typography.titleMedium,
                        color = PrimaryText,
                    )
                    Button(
                        onClick = onAddFilesToShare,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("hotspot_host_add_files_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricBlue,
                            contentColor = MidnightBackground,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Select Files to Share with Guests", fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onOpenSendScreen,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("hotspot_host_manage_shared_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, BorderSlate),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryText),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderShared,
                                contentDescription = null,
                                tint = ElectricBlue,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Shared (${hostSharedFiles.size})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onOpenReceiveScreen,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("hotspot_host_received_files_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (pendingUploadsCount > 0) WarningAmber.copy(alpha = 0.65f) else BorderSlate,
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryText),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Inbox,
                                contentDescription = null,
                                tint = if (pendingUploadsCount > 0) WarningAmber else SuccessGreen,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            val label = if (pendingUploadsCount > 0) {
                                "Inbox (${receivedFiles.size}+$pendingUploadsCount)"
                            } else {
                                "Received (${receivedFiles.size})"
                            }
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // 4. Connected Guests Card
        item {
            ConnectedGuestsCard(
                peers = hostState.connectedPeers,
                onDisconnectPeer = onDisconnectPeer,
                onBlockPeer = onBlockPeer,
            )
        }

        // 5. Bidirectional P2P Transfer Activity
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

@Composable
private fun ConnectedGuestsCard(
    peers: List<P2pPeerSession>,
    onDisconnectPeer: (String) -> Unit,
    onBlockPeer: (String) -> Unit,
) {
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.size(34.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = SuccessGreen.copy(alpha = 0.14f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Devices,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = "Connected Guests (${peers.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = PrimaryText,
                    )
                    Text(
                        text = if (peers.isEmpty()) "Waiting for LocalShare Guest devices" else "Paired native Android peers",
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                    )
                }
            }

            if (peers.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MidnightBackground,
                    border = BorderStroke(1.dp, BorderSlate),
                ) {
                    Text(
                        text = "No Guest devices connected yet. Guests can connect via QR scan, UDP discovery, or manual IP entry.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            } else {
                peers.forEach { peer ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hotspot_peer_${peer.peerId}"),
                        shape = RoundedCornerShape(14.dp),
                        color = MidnightBackground,
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (peer.isOnline) SuccessGreen else WarningAmber),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = peer.peerName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = PrimaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${peer.remoteIp} • ${if (peer.isOnline) "Online" else "Idle"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SecondaryText,
                                )
                            }
                            IconButton(
                                onClick = { onDisconnectPeer(peer.remoteIp) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("hotspot_disconnect_peer_${peer.peerId}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LinkOff,
                                    contentDescription = "Disconnect ${peer.peerName}",
                                    tint = WarningAmber,
                                )
                            }
                            IconButton(
                                onClick = { onBlockPeer(peer.remoteIp) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("hotspot_block_peer_${peer.peerId}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Block,
                                    contentDescription = "Block ${peer.peerName}",
                                    tint = ErrorRed,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

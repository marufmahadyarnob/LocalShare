package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.domain.model.AppSettings
import com.example.domain.model.FileOrigin
import com.example.domain.model.HotspotRole
import com.example.domain.model.SharedFileItem
import com.example.hotspot.HotspotDiagnosticsSnapshot
import com.example.hotspot.HotspotGuestState
import com.example.hotspot.HotspotHostState
import com.example.p2p.P2pRemoteFileItem
import com.example.p2p.P2pTransferItem
import com.example.ui.components.HotspotGuestPane
import com.example.ui.components.HotspotHostPane
import com.example.ui.components.HotspotQrScannerDialog
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HotspotDashboardScreen(
    settings: AppSettings,
    hostState: HotspotHostState,
    guestState: HotspotGuestState,
    diagnostics: HotspotDiagnosticsSnapshot,
    qrBitmap: ImageBitmap?,
    files: List<SharedFileItem>,
    pendingUploadsCount: Int,
    transfers: List<P2pTransferItem>,
    remoteHostFiles: List<P2pRemoteFileItem>,
    hotspotSettingsIntents: List<Intent>,
    wifiSettingsIntent: Intent,
    onSelectRole: (HotspotRole) -> Unit,
    onStartHostSharing: () -> Unit,
    onStopHostSharing: () -> Unit,
    onDisconnectPeer: (String) -> Unit,
    onBlockPeer: (String) -> Unit,
    onAddHostFiles: (List<Uri>) -> Unit,
    onStartGuestScanning: () -> Unit,
    onStopGuestScanning: () -> Unit,
    onConnectGuestQr: (String) -> Unit,
    onConnectGuestManual: (String, Int, String?) -> Unit,
    onDisconnectGuest: () -> Unit,
    onRefreshRemoteFiles: () -> Unit,
    onSendGuestFiles: (List<Uri>) -> Unit,
    onDownloadRemoteFiles: (List<P2pRemoteFileItem>) -> Unit,
    onPauseTransfer: (String) -> Unit,
    onResumeTransfer: (String) -> Unit,
    onRetryTransfer: (String) -> Unit,
    onCancelTransfer: (String) -> Unit,
    onClearFinishedTransfers: () -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onOpenQrFullscreen: () -> Unit,
    onOpenSendScreen: () -> Unit,
    onOpenReceiveScreen: () -> Unit,
    onOpenFile: (SharedFileItem) -> Unit,
    onOpenSettings: () -> Unit,
    chatUnreadCount: Int = 0,
    onOpenHotspotChat: () -> Unit = {},
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var showQrScanner by remember { mutableStateOf(false) }
    var scannerHasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        scannerHasCameraPerm = granted
        showQrScanner = true
    }

    val hostFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAddHostFiles(uris)
        }
    }

    val guestFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            onSendGuestFiles(uris)
        }
    }

    val hostSharedFiles = remember(files) { files.filter { it.origin == FileOrigin.HOST_SHARED } }
    val receivedFiles = remember(files) { files.filter { it.origin == FileOrigin.CLIENT_UPLOADED } }

    val openHotspotSettings: () -> Unit = {
        var launched = false
        for (intent in hotspotSettingsIntents) {
            if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) {
                launched = true
                break
            }
        }
        if (!launched) {
            Toast.makeText(context, "Open system Mobile Hotspot settings manually", Toast.LENGTH_SHORT).show()
        }
    }

    val openWifiSettings: () -> Unit = {
        val ok = runCatching { context.startActivity(wifiSettingsIntent); true }.getOrDefault(false)
        if (!ok) {
            Toast.makeText(context, "Open system Wi-Fi settings manually", Toast.LENGTH_SHORT).show()
        }
    }

    val copyDiagnostics: () -> Unit = {
        clipboard.setText(AnnotatedString(diagnostics.formatShareableReport()))
        Toast.makeText(context, "Diagnostics copied to clipboard", Toast.LENGTH_SHORT).show()
    }

    Scaffold(
        containerColor = MidnightBackground,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            modifier = Modifier.size(34.dp),
                            shape = RoundedCornerShape(11.dp),
                            color = SuccessGreen.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.34f)),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiTethering,
                                    contentDescription = null,
                                    tint = SuccessGreen,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "LocalShare",
                                style = MaterialTheme.typography.titleLarge,
                                color = PrimaryText,
                            )
                            Text(
                                text = "Hotspot P2P Mode",
                                style = MaterialTheme.typography.labelSmall,
                                color = SuccessGreen,
                            )
                        }
                    }
                },
                actions = {
                    Surface(
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button, onClick = onOpenHotspotChat)
                            .testTag("hotspot_open_chat_button"),
                        shape = RoundedCornerShape(14.dp),
                        color = MidnightSurface,
                        border = BorderStroke(
                            1.dp,
                            if (chatUnreadCount > 0) ElectricBlue.copy(alpha = 0.55f) else BorderSlate,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forum,
                                contentDescription = "Open Hotspot Chat",
                                tint = ElectricBlue,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Chat",
                                style = MaterialTheme.typography.labelLarge,
                                color = PrimaryText,
                            )
                            if (chatUnreadCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = ElectricBlue,
                                ) {
                                    Text(
                                        text = if (chatUnreadCount > 99) "99+" else "$chatUnreadCount",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MidnightBackground,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("hotspot_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.cd_settings),
                            tint = PrimaryText,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = PrimaryText,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(SuccessGreen.copy(alpha = 0.08f), Color.Transparent),
                            center = Offset(size.width * 0.8f, 0f),
                            radius = size.width * 0.78f,
                        ),
                    )
                }
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
            ) {
                HotspotRoleSegmentedBar(
                    selectedRole = settings.hotspotRole,
                    onSelectRole = onSelectRole,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )

                Spacer(modifier = Modifier.height(4.dp))

                AnimatedContent(
                    targetState = settings.hotspotRole,
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(160)) },
                    label = "hotspot_role_switch",
                ) { role ->
                    when (role) {
                        HotspotRole.HOST -> HotspotHostPane(
                            hostState = hostState,
                            diagnostics = diagnostics,
                            qrBitmap = qrBitmap,
                            deviceName = settings.deviceName.ifBlank { AppSettings.defaultDeviceName() },
                            hostSharedFiles = hostSharedFiles,
                            receivedFiles = receivedFiles,
                            pendingUploadsCount = pendingUploadsCount,
                            transfers = transfers,
                            onStartSharing = onStartHostSharing,
                            onStopSharing = onStopHostSharing,
                            onOpenHotspotSettings = openHotspotSettings,
                            onRefreshNetwork = onRefreshDiagnostics,
                            onOpenQrFullscreen = onOpenQrFullscreen,
                            onCopyPairingUri = { uri ->
                                clipboard.setText(AnnotatedString(uri))
                                Toast.makeText(context, "Pairing link copied", Toast.LENGTH_SHORT).show()
                            },
                            onCopyToken = { tok ->
                                clipboard.setText(AnnotatedString(tok))
                                Toast.makeText(context, "Pairing token copied", Toast.LENGTH_SHORT).show()
                            },
                            onAddFilesToShare = { hostFilePickerLauncher.launch(arrayOf("*/*")) },
                            onOpenSendScreen = onOpenSendScreen,
                            onOpenReceiveScreen = onOpenReceiveScreen,
                            onDisconnectPeer = onDisconnectPeer,
                            onBlockPeer = onBlockPeer,
                            onPauseTransfer = onPauseTransfer,
                            onResumeTransfer = onResumeTransfer,
                            onRetryTransfer = onRetryTransfer,
                            onCancelTransfer = onCancelTransfer,
                            onClearFinishedTransfers = onClearFinishedTransfers,
                            onCopyDiagnostics = copyDiagnostics,
                        )

                        HotspotRole.GUEST -> HotspotGuestPane(
                            guestState = guestState,
                            diagnostics = diagnostics,
                            remoteFiles = remoteHostFiles,
                            receivedFiles = receivedFiles,
                            transfers = transfers,
                            onOpenWifiSettings = openWifiSettings,
                            onStartScanning = onStartGuestScanning,
                            onStopScanning = onStopGuestScanning,
                            onOpenQrScanner = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    scannerHasCameraPerm = true
                                    showQrScanner = true
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            onConnectManual = onConnectGuestManual,
                            onDisconnect = onDisconnectGuest,
                            onRefreshRemoteFiles = onRefreshRemoteFiles,
                            onSendFilesToHost = { guestFilePickerLauncher.launch(arrayOf("*/*")) },
                            onDownloadRemoteFiles = onDownloadRemoteFiles,
                            onOpenReceiveScreen = onOpenReceiveScreen,
                            onOpenFile = onOpenFile,
                            onPauseTransfer = onPauseTransfer,
                            onResumeTransfer = onResumeTransfer,
                            onRetryTransfer = onRetryTransfer,
                            onCancelTransfer = onCancelTransfer,
                            onClearFinishedTransfers = onClearFinishedTransfers,
                            onRefreshNetwork = onRefreshDiagnostics,
                            onCopyDiagnostics = copyDiagnostics,
                        )
                    }
                }
            }
        }
    }

    if (showQrScanner) {
        HotspotQrScannerDialog(
            hasCameraPermission = scannerHasCameraPerm,
            onQrDetected = { rawQr ->
                showQrScanner = false
                onConnectGuestQr(rawQr)
            },
            onDismiss = { showQrScanner = false },
        )
    }
}

@Composable
private fun HotspotRoleSegmentedBar(
    selectedRole: HotspotRole,
    onSelectRole: (HotspotRole) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            HotspotRoleTab(
                selected = selectedRole == HotspotRole.HOST,
                label = "Host (Share)",
                icon = Icons.Rounded.CellTower,
                accent = SuccessGreen,
                tag = "hotspot_role_host_tab",
                onClick = { onSelectRole(HotspotRole.HOST) },
                modifier = Modifier.weight(1f),
            )
            HotspotRoleTab(
                selected = selectedRole == HotspotRole.GUEST,
                label = "Guest (Connect)",
                icon = Icons.Rounded.PhoneAndroid,
                accent = ElectricBlue,
                tag = "hotspot_role_guest_tab",
                onClick = { onSelectRole(HotspotRole.GUEST) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HotspotRoleTab(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.5f)) else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accent else SecondaryText,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (selected) PrimaryText else SecondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

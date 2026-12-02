package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ClientSessionInfo
import com.example.domain.model.FileOrigin
import com.example.domain.model.NetworkMode
import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.PendingUploadItem
import com.example.domain.model.ServerState
import com.example.domain.model.ServerStatus
import com.example.domain.model.SharedFileItem
import com.example.domain.model.SharedTextItem
import com.example.domain.model.TransferRecord
import com.example.domain.model.WifiConnectionStatus
import com.example.network.HotspotDetectionStatus
import com.example.network.HotspotNetworkState
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.HomeRecentSection
import com.example.ui.components.TransferProgressSection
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
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    serverState: ServerState,
    networkSnapshot: NetworkSnapshot,
    qrBitmap: ImageBitmap?,
    networkMode: NetworkMode = NetworkMode.WIFI,
    hotspotState: HotspotNetworkState = HotspotNetworkState(),
    hotspotSharingUrl: String? = null,
    hotspotQrBitmap: ImageBitmap? = null,
    onRefreshHotspot: () -> Unit = {},
    files: List<SharedFileItem>,
    texts: List<SharedTextItem>,
    pendingUploads: List<PendingUploadItem>,
    transfers: List<TransferRecord>,
    sessions: List<ClientSessionInfo>,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onRestartServer: () -> Unit,
    onDismissError: () -> Unit,
    onCancelTransfer: (String) -> Unit,
    onClearFinishedTransfers: () -> Unit,
    onOpenFile: (SharedFileItem) -> Unit,
    onShareFile: (SharedFileItem) -> Unit,
    onShareMarkedFiles: (List<SharedFileItem>) -> Unit,
    onExportFile: (SharedFileItem, android.net.Uri) -> Unit,
    onExportAllFiles: (android.net.Uri) -> Unit,
    onDeleteAllFiles: () -> Unit,
    onDeleteMarkedFiles: (Set<String>) -> Unit,
    onTogglePinFile: (String) -> Unit,
    onToggleArchiveFile: (String) -> Unit,
    onRenameFile: (String, String) -> Unit,
    onDeleteFile: (String) -> Unit,
    onApprovePending: (String) -> Unit,
    onRejectPending: (String) -> Unit,
    onTogglePinText: (String) -> Unit,
    onToggleArchiveText: (String) -> Unit,
    onDeleteText: (String) -> Unit,
    onTextCopied: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenSendScreen: () -> Unit,
    onOpenReceiveScreen: () -> Unit,
    onOpenQrFullscreen: () -> Unit,
    onOpenSettings: () -> Unit,
    onUrlCopied: () -> Unit,
) {
    val clipboardManager = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val sendCount = remember(files) { files.count { it.origin == FileOrigin.HOST_SHARED && !it.isArchived } }
    val receiveCount = remember(files, texts) {
        files.count { it.origin == FileOrigin.CLIENT_UPLOADED && !it.isArchived } +
            texts.count { !it.isArchived }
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
                            modifier = Modifier.size(36.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = ElectricBlue.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.35f)),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Lan,
                                    contentDescription = null,
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "LocalShare",
                                style = MaterialTheme.typography.titleLarge,
                                color = PrimaryText,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Crafted By ",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SecondaryText,
                                )
                                Text(
                                    text = "Maruf",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        textDecoration = TextDecoration.Underline,
                                    ),
                                    color = ElectricBlue,
                                    modifier = Modifier
                                        .clickable(role = Role.Button) {
                                            runCatching { uriHandler.openUri("https://mma.pro.bd/") }
                                        }
                                        .padding(horizontal = 2.dp, vertical = 1.dp)
                                        .testTag("crafted_by_maruf_link"),
                                )
                            }
                        }
                    }
                },
                actions = {
                    val hasDevices = sessions.isNotEmpty()
                    val deviceBadgeBg by animateColorAsState(
                        targetValue = if (hasDevices) SuccessGreen.copy(alpha = 0.14f) else MidnightSurface,
                        animationSpec = tween(220),
                        label = "device_badge_bg",
                    )
                    val deviceBadgeBorder by animateColorAsState(
                        targetValue = if (hasDevices) SuccessGreen.copy(alpha = 0.45f) else BorderSlate,
                        animationSpec = tween(220),
                        label = "device_badge_border",
                    )
                    Surface(
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button, onClick = onOpenDevices)
                            .testTag("connected_devices_button"),
                        shape = RoundedCornerShape(14.dp),
                        color = deviceBadgeBg,
                        border = BorderStroke(
                            width = 1.dp,
                            color = deviceBadgeBorder,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Devices,
                                contentDescription = "Connected devices (${sessions.size})",
                                tint = if (hasDevices) SuccessGreen else SecondaryText,
                                modifier = Modifier.size(16.dp),
                            )
                            AnimatedContent(
                                targetState = sessions.size,
                                transitionSpec = {
                                    (slideInVertically { -it / 2 } + fadeIn(tween(180))) togetherWith
                                        (slideOutVertically { it / 2 } + fadeOut(tween(150)))
                                },
                                label = "device_count_anim",
                            ) { count ->
                                Text(
                                    text = "$count",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (count > 0) SuccessGreen else PrimaryText,
                                )
                            }
                        }
                    }

                    if (serverState.isActiveOrPrepared) {
                        IconButton(
                            onClick = onRestartServer,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("restart_server_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.cd_restart_server),
                                tint = SecondaryText,
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_button"),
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
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ElectricBlue.copy(alpha = 0.10f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.85f, 0f),
                            radius = size.width * 0.8f,
                        ),
                    )
                }
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    val isHotspotMode = networkMode == NetworkMode.HOTSPOT
                    val useRunningHotspotServer = isHotspotMode &&
                        serverState.isActiveOrPrepared &&
                        !serverState.accessUrl.isNullOrBlank()
                    val activeAccessUrl = when {
                        !isHotspotMode || useRunningHotspotServer -> serverState.accessUrl
                        else -> hotspotSharingUrl
                    }
                    val activeHasQr = when {
                        !isHotspotMode || useRunningHotspotServer ->
                            !serverState.qrPayload.isNullOrBlank() && qrBitmap != null
                        else -> !hotspotSharingUrl.isNullOrBlank() && hotspotQrBitmap != null
                    }
                    CompactServerControlBar(
                        serverState = serverState,
                        networkSnapshot = networkSnapshot,
                        networkMode = networkMode,
                        hotspotState = hotspotState,
                        activeAccessUrl = activeAccessUrl,
                        hasActiveQr = activeHasQr,
                        onStart = onStartServer,
                        onStop = onStopServer,
                        onRefreshHotspot = onRefreshHotspot,
                        onOpenQr = onOpenQrFullscreen,
                        onCopyUrl = {
                            activeAccessUrl?.let { url ->
                                clipboardManager.setText(AnnotatedString(url))
                                onUrlCopied()
                            }
                        },
                        onDismissError = onDismissError,
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PrimaryTransferButton(
                            modifier = Modifier
                                .weight(1f)
                                .testTag("send_files_button"),
                            icon = Icons.Rounded.UploadFile,
                            title = "Send",
                            badge = if (sendCount > 0) "$sendCount" else null,
                            accent = ElectricBlue,
                            onClick = onOpenSendScreen,
                        )
                        PrimaryTransferButton(
                            modifier = Modifier
                                .weight(1f)
                                .testTag("receive_files_button"),
                            icon = Icons.Rounded.Download,
                            title = "Receive",
                            badge = if (receiveCount > 0) "$receiveCount" else null,
                            accent = SuccessGreen,
                            onClick = onOpenReceiveScreen,
                        )
                    }
                }

                item {
                    AnimatedVisibility(
                        visible = transfers.isNotEmpty(),
                        enter = expandVertically(tween(220)) + fadeIn(tween(220)),
                        exit = shrinkVertically(tween(180)) + fadeOut(tween(160)),
                    ) {
                        TransferProgressSection(
                            transfers = transfers,
                            onCancelTransfer = onCancelTransfer,
                            onClearFinished = onClearFinishedTransfers,
                        )
                    }
                }

                item {
                    HomeRecentSection(
                        files = files,
                        texts = texts,
                        pendingUploads = pendingUploads,
                        onOpenFile = onOpenFile,
                        onShareFile = onShareFile,
                        onShareMarkedFiles = onShareMarkedFiles,
                        onExportFile = onExportFile,
                        onExportAllFiles = onExportAllFiles,
                        onDeleteAllFiles = onDeleteAllFiles,
                        onDeleteMarkedFiles = onDeleteMarkedFiles,
                        onTogglePinFile = onTogglePinFile,
                        onToggleArchiveFile = onToggleArchiveFile,
                        onRenameFile = onRenameFile,
                        onDeleteFile = onDeleteFile,
                        onApprovePending = onApprovePending,
                        onRejectPending = onRejectPending,
                        onTogglePinText = onTogglePinText,
                        onToggleArchiveText = onToggleArchiveText,
                        onDeleteText = onDeleteText,
                        onTextCopied = onTextCopied,
                        onOpenAllReceive = onOpenReceiveScreen,
                    )
                }

                item { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }
    }
}

@Composable
private fun CompactServerControlBar(
    serverState: ServerState,
    networkSnapshot: NetworkSnapshot,
    networkMode: NetworkMode,
    hotspotState: HotspotNetworkState,
    activeAccessUrl: String?,
    hasActiveQr: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRefreshHotspot: () -> Unit,
    onOpenQr: () -> Unit,
    onCopyUrl: () -> Unit,
    onDismissError: () -> Unit,
) {
    val context = LocalContext.current
    val isHotspotMode = networkMode == NetworkMode.HOTSPOT
    val isRunning = serverState.isActiveOrPrepared
    val isStarting = serverState.status == ServerStatus.STARTING || serverState.isLoading
    val hasUrl = !activeAccessUrl.isNullOrBlank()

    var recentlyCopied by remember { mutableStateOf(false) }
    LaunchedEffect(recentlyCopied) {
        if (recentlyCopied) {
            delay(1600L)
            recentlyCopied = false
        }
    }

    val buttonColor by animateColorAsState(
        targetValue = when {
            isRunning -> SuccessGreen
            isStarting -> WarningAmber
            else -> ErrorRed
        },
        label = "power_btn_color",
    )

    val statusDescription = when (serverState.status) {
        ServerStatus.RUNNING, ServerStatus.READY -> "Server On"
        ServerStatus.STARTING -> "Starting Server"
        ServerStatus.STOPPED, ServerStatus.ERROR -> "Server Off"
    }

    val urlDisplayText = if (isHotspotMode) {
        when {
            hasUrl -> activeAccessUrl!!
            hotspotState.status == HotspotDetectionStatus.STARTING -> "Waiting for Hotspot IP..."
            hotspotState.status == HotspotDetectionStatus.IP_UNAVAILABLE -> "Hotspot IP not detected"
            hotspotState.status == HotspotDetectionStatus.AIRPLANE_MODE -> "Airplane mode enabled"
            hotspotState.status == HotspotDetectionStatus.ERROR -> "Hotspot detection failed"
            else -> "Enable Mobile Hotspot to share"
        }
    } else {
        when {
            hasUrl -> activeAccessUrl!!
            isStarting -> "Starting server..."
            networkSnapshot.status == WifiConnectionStatus.AIRPLANE_MODE -> "Airplane mode enabled"
            !networkSnapshot.isReadyForLan -> "Connect to Wi-Fi to share"
            else -> "http://${networkSnapshot.ipv4Address}:${serverState.port}/"
        }
    }

    val cardBorderColor by animateColorAsState(
        targetValue = when {
            isRunning -> SuccessGreen.copy(alpha = 0.44f)
            isHotspotMode && hotspotState.isReadyForHotspot -> ElectricBlue.copy(alpha = 0.44f)
            else -> BorderSlate
        },
        animationSpec = tween(250),
        label = "server_card_border",
    )

    val pulseTransition = rememberInfiniteTransition(label = "server_power_pulse")
    val pulseProgress by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_progress",
    )

    val powerInteraction = remember { MutableInteractionSource() }
    val powerPressed by powerInteraction.collectIsPressedAsState()
    val powerScale by animateFloatAsState(
        targetValue = if (powerPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "power_press_scale",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .semantics { stateDescription = statusDescription }
            .testTag("server_status_card"),
        shape = RoundedCornerShape(22.dp),
        color = MidnightSurface,
        border = BorderStroke(
            width = 1.dp,
            color = cardBorderColor,
        ),
    ) {
        Column(
            modifier = Modifier
                .drawBehind {
                    val glowTint = when {
                        isRunning -> SuccessGreen.copy(alpha = 0.09f)
                        isHotspotMode && hotspotState.isReadyForHotspot -> ElectricBlue.copy(alpha = 0.08f)
                        else -> Color.Transparent
                    }
                    if (glowTint != Color.Transparent) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(glowTint, Color.Transparent),
                                center = Offset(36.dp.toPx(), 36.dp.toPx()),
                                radius = size.width * 0.55f,
                            ),
                        )
                    }
                }
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(54.dp),
                ) {
                    if (isRunning) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .graphicsLayer {
                                    val ringScale = 1f + pulseProgress * 0.24f
                                    scaleX = ringScale
                                    scaleY = ringScale
                                    alpha = (1f - pulseProgress) * 0.42f
                                }
                                .drawBehind {
                                    drawCircle(
                                        color = SuccessGreen,
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
                                    )
                                },
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .size(50.dp)
                            .graphicsLayer {
                                scaleX = powerScale
                                scaleY = powerScale
                            }
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = powerInteraction,
                                indication = androidx.compose.material3.ripple(),
                                enabled = !isStarting,
                                role = Role.Button,
                                onClick = if (isRunning) onStop else onStart,
                            )
                            .testTag(if (isRunning) "stop_server_button" else "start_server_button"),
                        shape = CircleShape,
                        color = buttonColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.5.dp, buttonColor),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isStarting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.5.dp,
                                    color = WarningAmber,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = if (isRunning) "Stop server" else "Start server",
                                    tint = buttonColor,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    }
                }

                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = MidnightBackground,
                    border = BorderStroke(1.dp, BorderSlate),
                ) {
                    Text(
                        text = urlDisplayText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (hasUrl) ElectricBlue else SecondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 13.dp)
                            .testTag("access_url_text"),
                    )
                }

                Surface(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = hasActiveQr, role = Role.Button, onClick = onOpenQr)
                        .testTag("qr_fullscreen_button"),
                    shape = RoundedCornerShape(14.dp),
                    color = MidnightElevatedSurface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (hasActiveQr) ElectricBlue.copy(alpha = 0.45f) else BorderSlate,
                    ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.QrCode2,
                            contentDescription = stringResource(R.string.cd_qr_code),
                            tint = if (hasActiveQr) ElectricBlue else SecondaryText.copy(alpha = 0.4f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(
                            enabled = hasUrl,
                            role = Role.Button,
                            onClick = {
                                recentlyCopied = true
                                onCopyUrl()
                            },
                        )
                        .testTag("copy_url_button"),
                    shape = RoundedCornerShape(14.dp),
                    color = if (recentlyCopied) SuccessGreen.copy(alpha = 0.16f) else MidnightElevatedSurface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = when {
                            recentlyCopied -> SuccessGreen
                            hasUrl -> ElectricBlue.copy(alpha = 0.45f)
                            else -> BorderSlate
                        },
                    ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = recentlyCopied,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "copy_url_icon",
                        ) { copied ->
                            Icon(
                                imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.cd_copy_url),
                                tint = when {
                                    copied -> SuccessGreen
                                    hasUrl -> ElectricBlue
                                    else -> SecondaryText.copy(alpha = 0.4f)
                                },
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isHotspotMode && !hotspotState.isReadyForHotspot,
                enter = expandVertically(tween(200)) + fadeIn(tween(200)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(160)),
            ) {
                HotspotCompactStatusRow(
                    hotspotState = hotspotState,
                    onOpenHotspotSettings = { openSystemHotspotSettings(context) },
                    onRefreshHotspot = onRefreshHotspot,
                )
            }

            AnimatedVisibility(visible = !serverState.portFallbackNotice.isNullOrBlank()) {
                Text(
                    text = serverState.portFallbackNotice.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = WarningAmber,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            AnimatedVisibility(visible = !serverState.errorMessage.isNullOrBlank()) {
                ErrorBannerCard(
                    message = serverState.errorMessage.orEmpty(),
                    onRetry = onStart,
                    onDismiss = onDismissError,
                )
            }
        }
    }
}

@Composable
private fun HotspotCompactStatusRow(
    hotspotState: HotspotNetworkState,
    onOpenHotspotSettings: () -> Unit,
    onRefreshHotspot: () -> Unit,
) {
    val (statusText, statusColor) = when (hotspotState.status) {
        HotspotDetectionStatus.INACTIVE -> "Hotspot is not active" to SecondaryText
        HotspotDetectionStatus.STARTING -> "Starting Hotspot..." to WarningAmber
        HotspotDetectionStatus.IP_UNAVAILABLE -> if (hotspotState.isInterfaceDetected) {
            "Waiting for Hotspot IP..." to WarningAmber
        } else {
            "Hotspot IP not detected" to ErrorRed
        }
        HotspotDetectionStatus.AIRPLANE_MODE -> "Airplane mode enabled" to ErrorRed
        HotspotDetectionStatus.ERROR -> "Hotspot detection error" to ErrorRed
        HotspotDetectionStatus.DETECTED -> return
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hotspot_details_panel"),
        shape = RoundedCornerShape(14.dp),
        color = MidnightBackground,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = statusColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .testTag("hotspot_detection_status_text"),
            )
            IconButton(
                onClick = onRefreshHotspot,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("retry_hotspot_detection_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Refresh Hotspot",
                    tint = ElectricBlue,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = onOpenHotspotSettings,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("open_hotspot_settings_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WifiTethering,
                    contentDescription = "Hotspot Settings",
                    tint = PrimaryText,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

internal fun openSystemHotspotSettings(context: Context) {
    val candidates = listOf(
        Intent(Settings.ACTION_WIRELESS_SETTINGS),
        Intent(Settings.ACTION_WIFI_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    )
    for (intent in candidates) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val started = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (started) break
    }
}

@Composable
private fun PrimaryTransferButton(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    title: String,
    badge: String?,
    accent: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "transfer_btn_scale",
    )

    Surface(
        modifier = modifier
            .height(124.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(22.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick,
            ),
        shape = RoundedCornerShape(22.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.13f), Color.Transparent),
                            center = Offset(size.width * 0.18f, size.height * 0.2f),
                            radius = size.width * 0.85f,
                        ),
                    )
                }
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.size(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = accent.copy(alpha = 0.16f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                AnimatedVisibility(
                    visible = badge != null,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(140)),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MidnightElevatedSurface,
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Text(
                            text = badge.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = PrimaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

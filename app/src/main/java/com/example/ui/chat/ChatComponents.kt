package com.example.ui.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SentimentSatisfiedAlt
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.chat.model.ChatMessageStatus
import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.ServerState
import com.example.domain.model.ServerStatus
import com.example.domain.model.WifiConnectionStatus
import com.example.hotspot.HotspotGuestState
import com.example.hotspot.HotspotHostState
import com.example.p2p.P2pGuestConnectionStatus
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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val AvatarGradients = listOf(
    Color(0xFF3B82F6) to Color(0xFF2563EB),
    Color(0xFF10B981) to Color(0xFF059669),
    Color(0xFF8B5CF6) to Color(0xFF7C3AED),
    Color(0xFFF59E0B) to Color(0xFFD97706),
    Color(0xFFEC4899) to Color(0xFFDB2777),
    Color(0xFF06B6D4) to Color(0xFF0891B2),
)

@Composable
fun ChatAvatar(
    title: String,
    colorIndex: Int,
    isOnline: Boolean,
    size: Dp = 48.dp,
    avatarEmoji: String? = null,
    isGroup: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val pair = AvatarGradients[colorIndex.mod(AvatarGradients.size)]
    val cleanEmoji = avatarEmoji?.trim()?.takeIf { it.isNotEmpty() }
    val initials = remember(title, cleanEmoji) {
        if (cleanEmoji != null) {
            cleanEmoji
        } else {
            val parts = title.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            when {
                parts.isEmpty() -> "?"
                parts.size == 1 -> parts[0].take(2).uppercase()
                else -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
            }
        }
    }
    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(pair.first, pair.second))),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initials,
                style = if (cleanEmoji != null) {
                    MaterialTheme.typography.titleMedium
                } else {
                    MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                },
                color = Color.White,
                maxLines = 1,
            )
        }
        if (isOnline) {
            val dotSize = (size.value * 0.27f).coerceIn(11f, 18f).dp
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(SuccessGreen)
                    .border(2.dp, MidnightBackground, CircleShape),
            )
        } else if (isGroup) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(MidnightElevatedSurface)
                    .border(1.5.dp, MidnightBackground, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "👥",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
fun MessageStatusIcon(
    status: ChatMessageStatus,
    modifier: Modifier = Modifier,
) {
    val (icon, tint, desc) = when (status) {
        ChatMessageStatus.SENDING -> Triple(Icons.Rounded.Schedule, SecondaryText, "Sending")
        ChatMessageStatus.SCHEDULED -> Triple(Icons.Rounded.Schedule, ElectricBlue, "Scheduled")
        ChatMessageStatus.SENT -> Triple(Icons.Rounded.Done, SecondaryText, "Sent")
        ChatMessageStatus.DELIVERED -> Triple(Icons.Rounded.DoneAll, SecondaryText, "Delivered")
        ChatMessageStatus.READ -> Triple(Icons.Rounded.DoneAll, ElectricBlue, "Read")
        ChatMessageStatus.FAILED -> Triple(Icons.Rounded.ErrorOutline, ErrorRed, "Failed")
    }
    Icon(
        imageVector = icon,
        contentDescription = desc,
        tint = tint,
        modifier = modifier.size(15.dp),
    )
}

@Composable
fun DateSeparatorChip(
    timestampMs: Long,
    modifier: Modifier = Modifier,
) {
    val label = remember(timestampMs / 60_000L) { formatChatDateLabel(timestampMs) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MidnightElevatedSurface.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, BorderSlate),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = SecondaryText,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun ChatServerStatusBanner(
    serverState: ServerState,
    networkSnapshot: NetworkSnapshot,
    hasActiveQr: Boolean,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onOpenQr: () -> Unit,
    onCopyUrl: () -> Unit,
) {
    val isRunning = serverState.isActiveOrPrepared
    val isStarting = serverState.status == ServerStatus.STARTING || serverState.isLoading
    val url = serverState.accessUrl
    val hasUrl = !url.isNullOrBlank()

    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600L)
            copied = false
        }
    }

    val buttonColor by animateColorAsState(
        targetValue = when {
            isRunning -> SuccessGreen
            isStarting -> WarningAmber
            else -> ErrorRed
        },
        label = "chat_srv_btn_color",
    )

    val statusText = when {
        hasUrl -> url.orEmpty()
        isStarting -> "Starting Wi-Fi server..."
        networkSnapshot.status == WifiConnectionStatus.AIRPLANE_MODE -> "Airplane mode active"
        !networkSnapshot.isReadyForLan -> "Connect to Wi-Fi to chat with Guests"
        else -> "Server off — tap power to allow browser Guests"
    }

    val pulse = rememberInfiniteTransition(label = "chat_srv_pulse")
    val pulseVal by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "chat_pulse_val",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("chat_server_banner"),
        shape = RoundedCornerShape(18.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, if (isRunning) SuccessGreen.copy(alpha = 0.36f) else BorderSlate),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(44.dp),
                ) {
                    if (isRunning) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .graphicsLayer {
                                    val sc = 1f + pulseVal * 0.22f
                                    scaleX = sc
                                    scaleY = sc
                                    alpha = (1f - pulseVal) * 0.38f
                                }
                                .border(1.5.dp, SuccessGreen, CircleShape),
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(
                                enabled = !isStarting,
                                role = Role.Button,
                                onClick = if (isRunning) onStopServer else onStartServer,
                            )
                            .testTag(if (isRunning) "chat_stop_server_button" else "chat_start_server_button"),
                        shape = CircleShape,
                        color = buttonColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.2.dp, buttonColor),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isStarting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = WarningAmber,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = if (isRunning) "Stop server" else "Start server",
                                    tint = buttonColor,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isRunning && serverState.wsPort != null -> "Live • Chat Ready"
                            isRunning -> "HTTP Running • Chat Socket Pending"
                            isStarting -> "Starting..."
                            else -> "Chat Server Offline"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isRunning) SuccessGreen else PrimaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasUrl) ElectricBlue else SecondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("chat_access_url_text"),
                    )
                }

                Surface(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = hasActiveQr, role = Role.Button, onClick = onOpenQr)
                        .testTag("chat_qr_button"),
                    shape = RoundedCornerShape(12.dp),
                    color = MidnightElevatedSurface,
                    border = BorderStroke(1.dp, if (hasActiveQr) ElectricBlue.copy(alpha = 0.45f) else BorderSlate),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.QrCode2,
                            contentDescription = "Show QR Code",
                            tint = if (hasActiveQr) ElectricBlue else SecondaryText.copy(alpha = 0.4f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            enabled = hasUrl,
                            role = Role.Button,
                            onClick = {
                                copied = true
                                onCopyUrl()
                            },
                        )
                        .testTag("chat_copy_url_button"),
                    shape = RoundedCornerShape(12.dp),
                    color = if (copied) SuccessGreen.copy(alpha = 0.16f) else MidnightElevatedSurface,
                    border = BorderStroke(1.dp, if (copied) SuccessGreen else BorderSlate),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = copied,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "chat_copy_icon",
                        ) { isCopied ->
                            Icon(
                                imageVector = if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = "Copy access link",
                                tint = if (isCopied) SuccessGreen else if (hasUrl) ElectricBlue else SecondaryText.copy(alpha = 0.4f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = !serverState.errorMessage.isNullOrBlank()) {
                Text(
                    text = serverState.errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = ErrorRed,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
fun HotspotChatStatusBanner(
    isHotspotGuest: Boolean,
    hostState: HotspotHostState?,
    guestState: HotspotGuestState?,
    hasActiveQr: Boolean,
    onStartHostSharing: () -> Unit,
    onStopHostSharing: () -> Unit,
    onOpenQr: () -> Unit,
    onCopyPairingUri: () -> Unit,
    onSwitchToFiles: () -> Unit,
) {
    if (isHotspotGuest) {
        val info = guestState?.connectionInfo
        val status = info?.status ?: P2pGuestConnectionStatus.DISCONNECTED
        val isConnected = status == P2pGuestConnectionStatus.CONNECTED
        val isConnecting = status == P2pGuestConnectionStatus.CONNECTING

        val accent = when {
            isConnected -> SuccessGreen
            isConnecting -> WarningAmber
            else -> ElectricBlue
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("hotspot_chat_guest_banner"),
            shape = RoundedCornerShape(18.dp),
            color = MidnightSurface,
            border = BorderStroke(1.dp, if (isConnected) SuccessGreen.copy(alpha = 0.36f) else BorderSlate),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.size(40.dp),
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.16f),
                    border = BorderStroke(1.2.dp, accent),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isConnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = WarningAmber,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.WifiTethering,
                                contentDescription = if (isConnected) "Connected to Host" else "Not connected to Host",
                                tint = accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isConnected -> "Connected • ${info?.hostName ?: "Host"}"
                            isConnecting -> "Connecting to Host..."
                            else -> "Hotspot Host Disconnected"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isConnected) SuccessGreen else PrimaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            isConnected && !info?.hostIp.isNullOrBlank() -> "${info?.hostIp}:${info?.hostPort}"
                            isConnecting -> "Verifying secure pairing session..."
                            else -> guestState?.statusMessage ?: "Connect to the Host hotspot to chat and sync"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isConnected) ElectricBlue else SecondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Surface(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = onSwitchToFiles)
                        .testTag("hotspot_chat_guest_connect_button"),
                    shape = RoundedCornerShape(12.dp),
                    color = if (isConnected) MidnightElevatedSurface else ElectricBlue.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, if (isConnected) BorderSlate else ElectricBlue.copy(alpha = 0.5f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = if (isConnected) Icons.Rounded.Link else Icons.Rounded.QrCode2,
                            contentDescription = if (isConnected) "Open Files" else "Connect to Host",
                            tint = if (isConnected) PrimaryText else ElectricBlue,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (isConnected) "Files" else "Connect",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isConnected) PrimaryText else ElectricBlue,
                        )
                    }
                }
            }
        }
        return
    }

    val isSharing = hostState?.isSharingActive == true
    val uriText = hostState?.qrPayloadUri
    val hasUri = !uriText.isNullOrBlank()
    val hostIp = hostState?.selectedHostIp
    val hostPort = hostState?.boundPort

    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600L)
            copied = false
        }
    }

    val btnColor by animateColorAsState(
        targetValue = if (isSharing) SuccessGreen else ErrorRed,
        label = "hotspot_chat_host_btn_color",
    )

    val pulse = rememberInfiniteTransition(label = "hotspot_chat_pulse")
    val pulseVal by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "hotspot_chat_pulse_val",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hotspot_chat_host_banner"),
        shape = RoundedCornerShape(18.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, if (isSharing) SuccessGreen.copy(alpha = 0.36f) else BorderSlate),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(48.dp),
            ) {
                if (isSharing) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .graphicsLayer {
                                val sc = 1f + pulseVal * 0.22f
                                scaleX = sc
                                scaleY = sc
                                alpha = (1f - pulseVal) * 0.38f
                            }
                            .border(1.5.dp, SuccessGreen, CircleShape),
                    )
                }
                Surface(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = if (isSharing) onStopHostSharing else onStartHostSharing,
                        )
                        .testTag("hotspot_chat_host_power_button"),
                    shape = CircleShape,
                    color = btnColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.2.dp, btnColor),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = if (isSharing) "Stop hotspot sharing" else "Start hotspot sharing",
                            tint = btnColor,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                val peerCount = hostState?.connectedPeers?.size ?: 0
                Text(
                    text = if (isSharing) {
                        if (peerCount > 0) "Hotspot Chat Live • $peerCount peer${if (peerCount == 1) "" else "s"}"
                        else "Hotspot Chat Ready"
                    } else {
                        "Hotspot P2P Chat Offline"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSharing) SuccessGreen else PrimaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        isSharing && !hostIp.isNullOrBlank() && hostPort != null -> "$hostIp:$hostPort • Tap QR to pair"
                        else -> hostState?.statusMessage ?: "Enable Mobile Hotspot and tap power"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isSharing && !hostIp.isNullOrBlank()) ElectricBlue else SecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = hasActiveQr, role = Role.Button, onClick = onOpenQr)
                    .testTag("hotspot_chat_qr_button"),
                shape = RoundedCornerShape(12.dp),
                color = MidnightElevatedSurface,
                border = BorderStroke(1.dp, if (hasActiveQr) ElectricBlue.copy(alpha = 0.45f) else BorderSlate),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.QrCode2,
                        contentDescription = "Show pairing QR code",
                        tint = if (hasActiveQr) ElectricBlue else SecondaryText.copy(alpha = 0.4f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        enabled = hasUri,
                        role = Role.Button,
                        onClick = {
                            copied = true
                            onCopyPairingUri()
                        },
                    )
                    .testTag("hotspot_chat_copy_link_button"),
                shape = RoundedCornerShape(12.dp),
                color = if (copied) SuccessGreen.copy(alpha = 0.16f) else MidnightElevatedSurface,
                border = BorderStroke(1.dp, if (copied) SuccessGreen else BorderSlate),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AnimatedContent(
                        targetState = copied,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "hotspot_chat_copy_icon",
                    ) { isCopied ->
                        Icon(
                            imageVector = if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = "Copy pairing link",
                            tint = if (isCopied) SuccessGreen else if (hasUri) ElectricBlue else SecondaryText.copy(alpha = 0.4f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ChatMessageComposer(
    text: String,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onOpenAttachments: () -> Unit = {},
    onToggleEmojiTray: () -> Unit = {},
    onOpenSendOptions: () -> Unit = {},
    onStartVoiceRecord: () -> Unit = {},
    onStopAndSendVoice: () -> Unit = {},
    onCancelVoiceRecord: () -> Unit = {},
    isRecordingVoice: Boolean = false,
    recordingElapsedMs: Long = 0L,
    replySenderName: String? = null,
    replyPreviewText: String? = null,
    editingBodyPreview: String? = null,
    onCancelReplyOrEdit: () -> Unit = {},
    isEmojiTrayOpen: Boolean = false,
    showSendOptions: Boolean = true,
    focusRequester: FocusRequester = remember { FocusRequester() },
    onInputFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val canSend = text.trim().isNotEmpty()
    val isEditing = editingBodyPreview != null
    val keyboardController = LocalSoftwareKeyboardController.current
    var isInputFocused by remember { mutableStateOf(false) }

    val recPulse = rememberInfiniteTransition(label = "voice_rec_pulse")
    val recDotAlpha by recPulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "voice_dot_alpha",
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AnimatedVisibility(
            visible = replySenderName != null || isEditing,
            enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MidnightElevatedSurface,
                border = BorderStroke(1.dp, BorderSlate),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(32.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(ElectricBlue),
                    )
                    Icon(
                        imageVector = if (isEditing) Icons.Rounded.Edit else Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = null,
                        tint = ElectricBlue,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isEditing) "Edit Message" else "Reply to ${replySenderName.orEmpty()}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = ElectricBlue,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (isEditing) editingBodyPreview.orEmpty() else replyPreviewText.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = SecondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .focusProperties { canFocus = false }
                            .clickable(role = Role.Button, onClick = onCancelReplyOrEdit),
                        shape = CircleShape,
                        color = MidnightSurface,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancel reply or edit",
                                tint = SecondaryText,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        if (isRecordingVoice) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MidnightSurface,
                border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(26.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .graphicsLayer { alpha = recDotAlpha }
                            .clip(CircleShape)
                            .background(ErrorRed),
                    )
                    Text(
                        text = formatAudioDuration(recordingElapsedMs),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = PrimaryText,
                    )
                    Text(
                        text = "Recording voice...",
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .focusProperties { canFocus = false }
                            .clickable(role = Role.Button, onClick = onCancelVoiceRecord)
                            .testTag("chat_voice_cancel"),
                        shape = RoundedCornerShape(999.dp),
                        color = MidnightElevatedSurface,
                    ) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = ErrorRed,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .focusProperties { canFocus = false }
                            .clickable(role = Role.Button, onClick = onStopAndSendVoice)
                            .testTag("chat_voice_send"),
                        shape = CircleShape,
                        color = ElectricBlue,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send voice note",
                                tint = MidnightBackground,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    color = MidnightSurface,
                    border = BorderStroke(
                        1.dp,
                        if (isInputFocused) ElectricBlue.copy(alpha = 0.45f) else BorderSlate,
                    ),
                    shape = RoundedCornerShape(24.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Surface(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .focusProperties { canFocus = false }
                                .clickable(role = Role.Button, onClick = onToggleEmojiTray)
                                .testTag("chat_emoji_button"),
                            shape = CircleShape,
                            color = if (isEmojiTrayOpen) ElectricBlue.copy(alpha = 0.16f) else Color.Transparent,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isEmojiTrayOpen) Icons.Rounded.Keyboard else Icons.Rounded.SentimentSatisfiedAlt,
                                    contentDescription = if (isEmojiTrayOpen) "Show keyboard" else "Stickers and emojis",
                                    tint = if (isEmojiTrayOpen) ElectricBlue else SecondaryText,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }

                        key("composer_input") {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 40.dp, max = 140.dp)
                                    .padding(vertical = 9.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (text.isEmpty()) {
                                    Text(
                                        text = if (isEditing) "Edit message..." else "Message",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = SecondaryText,
                                    )
                                }
                                BasicTextField(
                                    value = text,
                                    onValueChange = { if (it.length <= 10_000) onTextChange(it) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester)
                                        .onFocusChanged { state ->
                                            isInputFocused = state.isFocused
                                            onInputFocusChanged(state.isFocused)
                                        }
                                        .testTag("chat_composer_input"),
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = PrimaryText),
                                    cursorBrush = SolidColor(ElectricBlue),
                                    maxLines = 6,
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.Sentences,
                                        imeAction = ImeAction.Default,
                                    ),
                                    keyboardActions = KeyboardActions.Default,
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = showSendOptions && canSend && !isEditing,
                            enter = fadeIn() + expandHorizontally(),
                            exit = fadeOut() + shrinkHorizontally(),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .focusProperties { canFocus = false }
                                    .clickable(role = Role.Button, onClick = onOpenSendOptions)
                                    .testTag("chat_send_options_button"),
                                shape = CircleShape,
                                color = Color.Transparent,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Schedule,
                                        contentDescription = "Delivery options",
                                        tint = SecondaryText,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = !isEditing,
                            enter = fadeIn() + expandHorizontally(),
                            exit = fadeOut() + shrinkHorizontally(),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .focusProperties { canFocus = false }
                                    .clickable(role = Role.Button, onClick = onOpenAttachments)
                                    .testTag("chat_attach_button"),
                                shape = CircleShape,
                                color = Color.Transparent,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.AttachFile,
                                        contentDescription = "Attach media or file",
                                        tint = SecondaryText,
                                        modifier = Modifier
                                            .size(21.dp)
                                            .graphicsLayer { rotationZ = -40f },
                                    )
                                }
                            }
                        }
                    }
                }

                // Morphing Telegram Send / Mic FAB (never steals focus from text field)
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = canSend || isEditing,
                        transitionSpec = {
                            (scaleIn(spring(stiffness = Spring.StiffnessMedium)) + fadeIn(tween(140))) togetherWith
                                (scaleOut(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(tween(110)))
                        },
                        label = "composer_send_mic_morph",
                    ) { showSend ->
                        if (showSend) {
                            Surface(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .focusProperties { canFocus = false }
                                    .clickable(
                                        enabled = canSend,
                                        role = Role.Button,
                                        onClick = {
                                            val hadFocus = isInputFocused
                                            onSend()
                                            if (hadFocus) {
                                                focusRequester.requestFocus()
                                                keyboardController?.show()
                                            }
                                        },
                                    )
                                    .testTag("chat_send_button"),
                                shape = CircleShape,
                                color = if (canSend) ElectricBlue else MidnightElevatedSurface,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isEditing) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = if (isEditing) "Save edit" else "Send message",
                                        tint = if (canSend) MidnightBackground else SecondaryText.copy(alpha = 0.45f),
                                        modifier = Modifier.size(21.dp),
                                    )
                                }
                            }
                        } else {
                            Surface(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .focusProperties { canFocus = false }
                                    .clickable(role = Role.Button, onClick = onStartVoiceRecord)
                                    .testTag("chat_voice_record_button"),
                                shape = CircleShape,
                                color = MidnightSurface,
                                border = BorderStroke(1.dp, BorderSlate),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = "Record voice note",
                                        tint = ElectricBlue,
                                        modifier = Modifier.size(22.dp),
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


fun formatChatTimestamp(ms: Long): String {
    if (ms <= 0L) return ""
    val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    return fmt.format(Date(ms))
}

fun formatConversationListTime(ms: Long): String {
    if (ms <= 0L) return ""
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = ms }
    val sameDay = now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    if (sameDay) {
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
    }
    now.add(Calendar.DAY_OF_YEAR, -1)
    val yesterday = now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    if (yesterday) return "Yesterday"
    return SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(ms))
}

fun formatChatDateLabel(ms: Long): String {
    if (ms <= 0L) return ""
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = ms }
    val sameDay = now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    if (sameDay) return "Today"
    now.add(Calendar.DAY_OF_YEAR, -1)
    val yesterday = now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    if (yesterday) return "Yesterday"
    return SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(ms))
}

fun isSameCalendarDay(aMs: Long, bMs: Long): Boolean {
    val calA = Calendar.getInstance().apply { timeInMillis = aMs }
    val calB = Calendar.getInstance().apply { timeInMillis = bMs }
    return calA.get(Calendar.YEAR) == calB.get(Calendar.YEAR) &&
        calA.get(Calendar.DAY_OF_YEAR) == calB.get(Calendar.DAY_OF_YEAR)
}

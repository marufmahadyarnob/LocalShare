package com.example.ui.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneDisabled
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.chat.model.ChatBubbleStyle
import com.example.chat.model.ChatPreferences
import com.example.chat.model.ChatWallpaper
import com.example.domain.model.ServerState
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

private val HostEmojiPresets = listOf("😊", "😎", "🚀", "💻", "🎧", "🌟", "📱", "⚡")

fun chatWallpaperBrush(wallpaper: ChatWallpaper): Brush {
    return when (wallpaper) {
        ChatWallpaper.MIDNIGHT -> Brush.verticalGradient(listOf(MidnightBackground, MidnightBackground))
        ChatWallpaper.OCEAN -> Brush.verticalGradient(listOf(Color(0xFF081426), Color(0xFF0E223D), Color(0xFF091628)))
        ChatWallpaper.AURORA -> Brush.verticalGradient(listOf(Color(0xFF0A1922), Color(0xFF0E2930), Color(0xFF13203A)))
        ChatWallpaper.PLUM -> Brush.verticalGradient(listOf(Color(0xFF170E24), Color(0xFF231336), Color(0xFF120C1C)))
        ChatWallpaper.SLATE -> Brush.verticalGradient(listOf(Color(0xFF101318), Color(0xFF191E26), Color(0xFF0F1216)))
    }
}

fun chatBubbleCornerShape(
    style: ChatBubbleStyle,
    isOutgoing: Boolean,
    isGroupedWithNext: Boolean,
): RoundedCornerShape {
    val large = when (style) {
        ChatBubbleStyle.MODERN -> 18.dp
        ChatBubbleStyle.CLASSIC -> 12.dp
        ChatBubbleStyle.MINIMAL -> 8.dp
    }
    val tail = when (style) {
        ChatBubbleStyle.MODERN -> if (isGroupedWithNext) 18.dp else 5.dp
        ChatBubbleStyle.CLASSIC -> if (isGroupedWithNext) 12.dp else 3.dp
        ChatBubbleStyle.MINIMAL -> 8.dp
    }
    return if (isOutgoing) {
        RoundedCornerShape(topStart = large, topEnd = large, bottomStart = large, bottomEnd = tail)
    } else {
        RoundedCornerShape(topStart = large, topEnd = large, bottomStart = tail, bottomEnd = large)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatControlPanelScreen(
    preferences: ChatPreferences,
    defaultDeviceName: String,
    serverState: ServerState,
    wsConnectedCount: Int,
    conversationCount: Int,
    activeGroupCount: Int,
    onUpdatePreferences: ((ChatPreferences) -> ChatPreferences) -> Unit,
    onBroadcastAnnouncement: (String) -> Unit,
    onOpenCreateGroup: () -> Unit,
    onClearAllHistory: () -> Unit,
    onBack: () -> Unit,
) {
    var nicknameInput by remember(preferences.hostNickname) { mutableStateOf(preferences.hostNickname) }
    var broadcastInput by remember { mutableStateOf("") }
    var confirmClearDialog by remember { mutableStateOf(false) }

    val effectiveHostName = preferences.hostNickname.ifBlank { defaultDeviceName }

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
                            color = ElectricBlue.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.32f)),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Text("Chat Control Panel", style = MaterialTheme.typography.titleLarge)
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("chat_controls_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = PrimaryText,
                    navigationIconContentColor = PrimaryText,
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
                            colors = listOf(ElectricBlue.copy(alpha = 0.09f), Color.Transparent),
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
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    ControlPanelCard(
                        icon = Icons.Rounded.Forum,
                        title = "Live Chat Overview",
                        subtitle = "Active WebSocket peers, direct chats, and LAN groups",
                        accent = ElectricBlue,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            StatBox(
                                label = "Socket Peers",
                                count = wsConnectedCount,
                                valueColor = if (wsConnectedCount > 0) SuccessGreen else SecondaryText,
                                modifier = Modifier.weight(1f),
                            )
                            StatBox(
                                label = "Chats",
                                count = conversationCount,
                                valueColor = ElectricBlue,
                                modifier = Modifier.weight(1f),
                            )
                            StatBox(
                                label = "Groups",
                                count = activeGroupCount,
                                valueColor = WarningAmber,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Button(
                            onClick = onOpenCreateGroup,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("control_panel_new_group_button"),
                            shape = RoundedCornerShape(15.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = MidnightBackground),
                        ) {
                            Icon(Icons.Rounded.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Create New Group")
                        }
                    }
                }

                item {
                    ControlPanelCard(
                        icon = Icons.Rounded.Badge,
                        title = "Host Chat Identity",
                        subtitle = "How guests see you across direct chats and groups",
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MidnightElevatedSurface,
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                ChatAvatar(
                                    title = effectiveHostName,
                                    colorIndex = 0,
                                    isOnline = true,
                                    size = 44.dp,
                                    avatarEmoji = preferences.hostAvatarEmoji,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = effectiveHostName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = PrimaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Host • Visible to connected LAN browsers",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SecondaryText,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = nicknameInput,
                                onValueChange = { if (it.length <= 32) nicknameInput = it },
                                modifier = Modifier.weight(1f),
                                label = { Text("Chat nickname") },
                                placeholder = { Text("Blank = $defaultDeviceName") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ElectricBlue,
                                    unfocusedBorderColor = BorderSlate,
                                    focusedContainerColor = MidnightBackground,
                                    unfocusedContainerColor = MidnightBackground,
                                    focusedTextColor = PrimaryText,
                                    unfocusedTextColor = PrimaryText,
                                ),
                            )
                            Button(
                                onClick = {
                                    onUpdatePreferences { it.copy(hostNickname = nicknameInput.trim()) }
                                },
                                enabled = nicknameInput.trim() != preferences.hostNickname,
                                modifier = Modifier.height(52.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = MidnightBackground),
                            ) {
                                Text("Save")
                            }
                        }

                        Text("Avatar badge", style = MaterialTheme.typography.labelMedium, color = SecondaryText)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onUpdatePreferences { it.copy(hostAvatarEmoji = null) } },
                                shape = RoundedCornerShape(999.dp),
                                color = if (preferences.hostAvatarEmoji == null) ElectricBlue.copy(alpha = 0.2f) else MidnightBackground,
                                border = BorderStroke(1.dp, if (preferences.hostAvatarEmoji == null) ElectricBlue else BorderSlate),
                            ) {
                                Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                    Text("Initials", style = MaterialTheme.typography.labelMedium, color = PrimaryText)
                                }
                            }
                            HostEmojiPresets.forEach { emoji ->
                                val selected = preferences.hostAvatarEmoji == emoji
                                Surface(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .clickable { onUpdatePreferences { it.copy(hostAvatarEmoji = emoji) } },
                                    shape = CircleShape,
                                    color = if (selected) ElectricBlue.copy(alpha = 0.22f) else MidnightBackground,
                                    border = BorderStroke(1.dp, if (selected) ElectricBlue else BorderSlate),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(emoji, style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    ControlPanelCard(
                        icon = Icons.Rounded.Campaign,
                        title = "Broadcast Announcement",
                        subtitle = "Send a notice to every active (non-archived) chat at once",
                        accent = WarningAmber,
                    ) {
                        OutlinedTextField(
                            value = broadcastInput,
                            onValueChange = { if (it.length <= 500) broadcastInput = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("broadcast_announcement_input"),
                            label = { Text("Announcement text") },
                            maxLines = 3,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricBlue,
                                unfocusedBorderColor = BorderSlate,
                                focusedContainerColor = MidnightBackground,
                                unfocusedContainerColor = MidnightBackground,
                                focusedTextColor = PrimaryText,
                                unfocusedTextColor = PrimaryText,
                            ),
                        )
                        Button(
                            onClick = {
                                val text = broadcastInput.trim()
                                if (text.isNotEmpty()) {
                                    onBroadcastAnnouncement(text)
                                    broadcastInput = ""
                                }
                            },
                            enabled = broadcastInput.trim().isNotEmpty() && conversationCount > 0,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("send_broadcast_button"),
                            shape = RoundedCornerShape(15.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = MidnightBackground),
                        ) {
                            Icon(Icons.Rounded.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Send Announcement")
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                    }
                }

                item {
                    ControlPanelCard(
                        icon = Icons.Rounded.Palette,
                        title = "Chat Appearance",
                        subtitle = "Theme wallpaper, bubble corners & message text size",
                    ) {
                        Text("Wallpaper", style = MaterialTheme.typography.labelMedium, color = SecondaryText)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ChatWallpaper.entries.forEach { wp ->
                                WallpaperSwatchCard(
                                    wallpaper = wp,
                                    selected = preferences.wallpaper == wp,
                                    onClick = { onUpdatePreferences { it.copy(wallpaperId = wp.id) } },
                                )
                            }
                        }

                        Text("Bubble style", style = MaterialTheme.typography.labelMedium, color = SecondaryText)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChatBubbleStyle.entries.forEach { st ->
                                val selected = preferences.style == st
                                FilterChip(
                                    selected = selected,
                                    onClick = { onUpdatePreferences { it.copy(bubbleStyle = st.id) } },
                                    label = { Text(st.label) },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MidnightBackground,
                                        labelColor = SecondaryText,
                                        selectedContainerColor = ElectricBlue.copy(alpha = 0.18f),
                                        selectedLabelColor = ElectricBlue,
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = BorderSlate,
                                        selectedBorderColor = ElectricBlue,
                                    ),
                                )
                            }
                        }

                        Text("Message text size", style = MaterialTheme.typography.labelMedium, color = SecondaryText)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                0.85f to "Compact",
                                1.0f to "Default",
                                1.15f to "Large",
                                1.30f to "XL",
                            ).forEach { (scale, label) ->
                                val selected = kotlin.math.abs(preferences.fontScale - scale) < 0.03f
                                FilterChip(
                                    selected = selected,
                                    onClick = { onUpdatePreferences { it.copy(fontScale = scale) } },
                                    label = { Text(label) },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MidnightBackground,
                                        labelColor = SecondaryText,
                                        selectedContainerColor = ElectricBlue.copy(alpha = 0.18f),
                                        selectedLabelColor = ElectricBlue,
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = BorderSlate,
                                        selectedBorderColor = ElectricBlue,
                                    ),
                                )
                            }
                        }

                        // Live Telegram-style preview box
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(chatWallpaperBrush(preferences.wallpaper))
                                    .padding(14.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        shape = chatBubbleCornerShape(preferences.style, isOutgoing = false, isGroupedWithNext = false),
                                        color = MidnightElevatedSurface,
                                        border = BorderStroke(1.dp, BorderSlate.copy(alpha = 0.85f)),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.Bottom,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = "Hey! Connected on Wi-Fi 👋",
                                                fontSize = (15f * preferences.fontScale).sp,
                                                color = PrimaryText,
                                            )
                                            Text(
                                                text = "10:42",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SecondaryText,
                                            )
                                        }
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        Surface(
                                            shape = chatBubbleCornerShape(preferences.style, isOutgoing = true, isGroupedWithNext = false),
                                            color = Color(0xFF1A3A63),
                                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.45f)),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.Bottom,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = "Looking crisp ✨",
                                                    fontSize = (15f * preferences.fontScale).sp,
                                                    color = PrimaryText,
                                                )
                                                Text(
                                                    text = "10:43",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = SecondaryText,
                                                )
                                                Icon(
                                                    imageVector = Icons.Rounded.DoneAll,
                                                    contentDescription = null,
                                                    tint = ElectricBlue,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    ControlPanelCard(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Message Notifications",
                        subtitle = "Android system alerts for incoming messages",
                    ) {
                        PrefToggleRow(
                            icon = Icons.Rounded.NotificationsActive,
                            label = "Enable chat notifications",
                            subtitle = "Show banner alerts when app is in background",
                            checked = preferences.notificationsEnabled,
                            tag = "pref_notifications_enabled",
                            onCheckedChange = { v -> onUpdatePreferences { it.copy(notificationsEnabled = v) } },
                        )
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.6f))
                        PrefToggleRow(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            label = "Notification sound",
                            subtitle = "Play default alert tone for new messages",
                            checked = preferences.soundEnabled,
                            enabled = preferences.notificationsEnabled,
                            tag = "pref_sound_enabled",
                            onCheckedChange = { v -> onUpdatePreferences { it.copy(soundEnabled = v) } },
                        )
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.6f))
                        PrefToggleRow(
                            icon = Icons.Rounded.Vibration,
                            label = "Vibration",
                            subtitle = "Haptic pulse on new direct & group alerts",
                            checked = preferences.vibrationEnabled,
                            enabled = preferences.notificationsEnabled,
                            tag = "pref_vibration_enabled",
                            onCheckedChange = { v -> onUpdatePreferences { it.copy(vibrationEnabled = v) } },
                        )
                    }
                }

                item {
                    ControlPanelCard(
                        icon = if (serverState.wsPort != null) Icons.Rounded.Info else Icons.Rounded.PhoneDisabled,
                        title = "Local Wi-Fi Calling Readiness",
                        accent = WarningAmber,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = WarningAmber.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.35f)),
                        ) {
                            Text(
                                text = if (serverState.wsPort != null) {
                                    "Signaling Socket Active (ws:// port ${serverState.wsPort})"
                                } else {
                                    "Signaling Socket Offline"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = WarningAmber,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                        Text(
                            text = "Live two-way WebRTC voice/video calls are intentionally omitted here because mobile browsers block navigator.mediaDevices.getUserMedia() and WebRTC media capture on plain LAN HTTP/WS origins without a trusted HTTPS/WSS certificate, and LocalShare does not bundle native libwebrtc binaries. Recorded voice messages over local HTTP continue to work reliably.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SecondaryText,
                        )
                    }
                }

                item {
                    ControlPanelCard(
                        icon = Icons.Rounded.DeleteSweep,
                        title = "Maintenance",
                        subtitle = "Permanently remove chat conversations and saved voice/media clips",
                        accent = ErrorRed,
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(15.dp))
                                .clickable(role = Role.Button) { confirmClearDialog = true }
                                .testTag("clear_all_chat_history_button"),
                            shape = RoundedCornerShape(15.dp),
                            color = ErrorRed.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.45f)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Clear All Chat History",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = ErrorRed,
                                )
                            }
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }
    }

    if (confirmClearDialog) {
        AlertDialog(
            onDismissRequest = { confirmClearDialog = false },
            containerColor = MidnightSurface,
            titleContentColor = PrimaryText,
            textContentColor = SecondaryText,
            title = { Text("Clear all chat history?") },
            text = { Text("This deletes all direct conversations, groups, messages, and locally stored chat media files on this device.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearDialog = false
                        onClearAllHistory()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = MidnightBackground),
                ) { Text("Clear All") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearDialog = false }) { Text("Cancel", color = SecondaryText) }
            },
        )
    }
}

@Composable
private fun ControlPanelCard(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    accent: Color = ElectricBlue,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = RoundedCornerShape(11.dp),
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = PrimaryText)
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = SecondaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            content()
        }
    }
}

@Composable
private fun WallpaperSwatchCard(
    wallpaper: ChatWallpaper,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val borderColor by animateColorAsState(
        targetValue = if (selected) ElectricBlue else BorderSlate,
        animationSpec = tween(180),
        label = "wp_border",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.dp else 1.dp,
        animationSpec = tween(160),
        label = "wp_bw",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            modifier = Modifier
                .size(width = 76.dp, height = 96.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.RadioButton, onClick = onClick),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(borderWidth, borderColor),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(chatWallpaperBrush(wallpaper))
                    .padding(8.dp),
            ) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 40.dp, height = 10.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MidnightElevatedSurface),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.End)
                            .size(width = 36.dp, height = 10.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF1A3A63)),
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = ElectricBlue,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(16.dp),
                    )
                }
            }
        }
        Text(
            text = wallpaper.label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) ElectricBlue else SecondaryText,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun StatBox(
    label: String,
    count: Int,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MidnightElevatedSurface,
        border = BorderStroke(
            1.dp,
            if (count > 0) valueColor.copy(alpha = 0.32f) else BorderSlate,
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            AnimatedContent(
                targetState = count,
                transitionSpec = {
                    (slideInVertically { -it / 2 } + fadeIn(tween(180))) togetherWith
                        (slideOutVertically { it / 2 } + fadeOut(tween(140)))
                },
                label = "stat_box_anim",
            ) { value ->
                Text(
                    text = "$value",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = valueColor,
                )
            }
            Text(label, style = MaterialTheme.typography.labelSmall, color = SecondaryText)
        }
    }
}

@Composable
private fun PrefToggleRow(
    icon: ImageVector,
    label: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    tag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(34.dp),
            shape = RoundedCornerShape(10.dp),
            color = if (enabled && checked) ElectricBlue.copy(alpha = 0.14f) else MidnightBackground,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled && checked) ElectricBlue else SecondaryText,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) PrimaryText else SecondaryText,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = SecondaryText.copy(alpha = if (enabled) 1f else 0.6f),
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = MidnightBackground,
                checkedTrackColor = ElectricBlue,
                uncheckedThumbColor = SecondaryText,
                uncheckedTrackColor = MidnightBackground,
                uncheckedBorderColor = BorderSlate,
            ),
        )
    }
}

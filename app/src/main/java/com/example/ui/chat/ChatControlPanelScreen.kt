package com.example.ui.chat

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
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneDisabled
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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

    Scaffold(
        containerColor = MidnightBackground,
        topBar = {
            TopAppBar(
                title = { Text("Chat Control Panel", style = MaterialTheme.typography.titleLarge) },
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
                    containerColor = MidnightBackground,
                    titleContentColor = PrimaryText,
                    navigationIconContentColor = PrimaryText,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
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
                    ControlPanelCard(title = "Live Chat Overview") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            StatBox("Socket Peers", "$wsConnectedCount", if (wsConnectedCount > 0) SuccessGreen else SecondaryText, Modifier.weight(1f))
                            StatBox("Chats", "$conversationCount", ElectricBlue, Modifier.weight(1f))
                            StatBox("Groups", "$activeGroupCount", WarningAmber, Modifier.weight(1f))
                        }
                        Button(
                            onClick = onOpenCreateGroup,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("control_panel_new_group_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = MidnightBackground),
                        ) {
                            Icon(Icons.Rounded.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Create New Group")
                        }
                    }
                }

                item {
                    ControlPanelCard(title = "Host Chat Identity") {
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
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onUpdatePreferences { it.copy(hostAvatarEmoji = null) } },
                                shape = RoundedCornerShape(999.dp),
                                color = if (preferences.hostAvatarEmoji == null) ElectricBlue.copy(alpha = 0.2f) else MidnightBackground,
                                border = BorderStroke(1.dp, if (preferences.hostAvatarEmoji == null) ElectricBlue else BorderSlate),
                            ) {
                                Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                    Text("Initials", style = MaterialTheme.typography.labelMedium, color = PrimaryText)
                                }
                            }
                            HostEmojiPresets.forEach { emoji ->
                                val selected = preferences.hostAvatarEmoji == emoji
                                Surface(
                                    modifier = Modifier
                                        .size(38.dp)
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
                    ControlPanelCard(title = "Broadcast Announcement") {
                        Text(
                            text = "Send a notice to every active (non-archived) conversation at once.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SecondaryText,
                        )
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
                            shape = RoundedCornerShape(14.dp),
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
                    ControlPanelCard(title = "Chat Appearance") {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Palette, null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
                            Text("Wallpaper", style = MaterialTheme.typography.labelMedium, color = SecondaryText)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChatWallpaper.entries.forEach { wp ->
                                val selected = preferences.wallpaper == wp
                                FilterChip(
                                    selected = selected,
                                    onClick = { onUpdatePreferences { it.copy(wallpaperId = wp.id) } },
                                    label = { Text(wp.label) },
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

                        // Live preview box
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(chatWallpaperBrush(preferences.wallpaper))
                                .padding(12.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(
                                    shape = chatBubbleCornerShape(preferences.style, isOutgoing = false, isGroupedWithNext = false),
                                    color = MidnightSurface,
                                    border = BorderStroke(1.dp, BorderSlate),
                                ) {
                                    Text(
                                        text = "Hey! Connected on Wi-Fi 👋",
                                        fontSize = (15f * preferences.fontScale).sp,
                                        color = PrimaryText,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    Surface(
                                        shape = chatBubbleCornerShape(preferences.style, isOutgoing = true, isGroupedWithNext = false),
                                        color = ElectricBlue.copy(alpha = 0.20f),
                                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.42f)),
                                    ) {
                                        Text(
                                            text = "Preview bubble style",
                                            fontSize = (15f * preferences.fontScale).sp,
                                            color = PrimaryText,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    ControlPanelCard(title = "Message Notifications") {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.NotificationsActive, null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
                            Text("Android System Alerts", style = MaterialTheme.typography.labelMedium, color = SecondaryText)
                        }
                        PrefToggleRow(
                            label = "Enable chat notifications",
                            checked = preferences.notificationsEnabled,
                            tag = "pref_notifications_enabled",
                            onCheckedChange = { v -> onUpdatePreferences { it.copy(notificationsEnabled = v) } },
                        )
                        PrefToggleRow(
                            label = "Notification sound",
                            checked = preferences.soundEnabled,
                            enabled = preferences.notificationsEnabled,
                            tag = "pref_sound_enabled",
                            onCheckedChange = { v -> onUpdatePreferences { it.copy(soundEnabled = v) } },
                        )
                        PrefToggleRow(
                            label = "Vibration",
                            checked = preferences.vibrationEnabled,
                            enabled = preferences.notificationsEnabled,
                            tag = "pref_vibration_enabled",
                            onCheckedChange = { v -> onUpdatePreferences { it.copy(vibrationEnabled = v) } },
                        )
                    }
                }

                item {
                    ControlPanelCard(title = "Local Wi-Fi Calling Readiness") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (serverState.wsPort != null) Icons.Rounded.Info else Icons.Rounded.PhoneDisabled,
                                contentDescription = null,
                                tint = WarningAmber,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (serverState.wsPort != null) {
                                    "Signaling Socket Active (ws:// port ${serverState.wsPort})"
                                } else {
                                    "Signaling Socket Offline"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = WarningAmber,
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
                    ControlPanelCard(title = "Maintenance") {
                        OutlinedButton(
                            onClick = { confirmClearDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("clear_all_chat_history_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.55f)),
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Clear All Chat History", color = ErrorRed)
                        }
                    }
                }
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
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = PrimaryText)
            content()
        }
    }
}

@Composable
private fun StatBox(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MidnightElevatedSurface,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = valueColor)
            Text(label, style = MaterialTheme.typography.labelSmall, color = SecondaryText)
        }
    }
}

@Composable
private fun PrefToggleRow(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    tag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) PrimaryText else SecondaryText,
        )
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

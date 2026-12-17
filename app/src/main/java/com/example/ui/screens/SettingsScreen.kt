package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LockPerson
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.domain.model.AppSettings
import com.example.domain.model.ConnectionMode
import com.example.domain.model.HotspotRole
import com.example.domain.model.InterfaceMode
import com.example.security.SecurityValidator
import com.example.ui.components.ConnectionModeSettingsCard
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onUpdateConnectionMode: (ConnectionMode) -> Unit = {},
    onUpdateHotspotRole: (HotspotRole) -> Unit = {},
    onUpdateInterfaceMode: (InterfaceMode) -> Unit = {},
    onUpdatePort: (Int) -> Unit,
    onUpdateDeviceName: (String) -> Unit,
    onUpdateMaxUploadMb: (Int) -> Unit,
    onUpdateRequireUploadApproval: (Boolean) -> Unit,
    onUpdateRequireSessionToken: (Boolean) -> Unit,
    onUpdateCustomSessionToken: (String) -> Unit,
    onUpdateSessionTimeout: (Int) -> Unit,
    onUpdateKeepScreenAwake: (Boolean) -> Unit,
    onClearTemporaryFiles: () -> Unit,
    onOpenChatControls: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var portInput by remember(settings.port) { mutableStateOf(settings.port.toString()) }
    val parsedPort = portInput.toIntOrNull()
    val isPortValid = parsedPort != null && SecurityValidator.isValidPort(parsedPort)

    var deviceNameInput by remember(settings.deviceName) { mutableStateOf(settings.deviceName) }
    val isDeviceNameValid = deviceNameInput.trim().isNotEmpty()

    var customTokenInput by remember(settings.customSessionToken) {
        mutableStateOf(settings.customSessionToken)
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
                        Text("Settings", style = MaterialTheme.typography.titleLarge)
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button"),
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
                    ConnectionModeSettingsCard(
                        connectionMode = settings.connectionMode,
                        hotspotRole = settings.hotspotRole,
                        onSelectConnectionMode = onUpdateConnectionMode,
                        onSelectHotspotRole = onUpdateHotspotRole,
                    )
                }

                item {
                    val isHotspot = settings.connectionMode == ConnectionMode.HOTSPOT_P2P
                    val isHotspotGuest = isHotspot && settings.hotspotRole == HotspotRole.GUEST
                    SettingsCard(
                        icon = Icons.Rounded.Tune,
                        title = "Interface Mode",
                        subtitle = when {
                            isHotspot && settings.interfaceMode == InterfaceMode.CHAT ->
                                "Native peer-to-peer Hotspot messaging active"
                            isHotspot ->
                                "Direct app-to-app Hotspot file sharing"
                            settings.interfaceMode == InterfaceMode.CHAT ->
                                "Real-time Telegram-style Wi-Fi messaging active"
                            else ->
                                "Local file sharing, ZIP archives & text snippets"
                        },
                        highlightAccent = ElectricBlue,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            InterfaceModeTile(
                                selected = settings.interfaceMode == InterfaceMode.FILE_SHARING,
                                title = "File Sharing",
                                caption = if (isHotspot) "Direct P2P files" else "Files, media & notes",
                                icon = Icons.Rounded.FolderOpen,
                                accent = ElectricBlue,
                                tag = "interface_mode_file_sharing_chip",
                                onClick = { onUpdateInterfaceMode(InterfaceMode.FILE_SHARING) },
                                modifier = Modifier.weight(1f),
                            )
                            InterfaceModeTile(
                                selected = settings.interfaceMode == InterfaceMode.CHAT,
                                title = "Chat Mode",
                                caption = if (isHotspot) "Direct P2P, groups & media" else "Direct, groups & voice",
                                icon = Icons.Rounded.Forum,
                                accent = SuccessGreen,
                                tag = "interface_mode_chat_chip",
                                onClick = { onUpdateInterfaceMode(InterfaceMode.CHAT) },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        AnimatedVisibility(
                            visible = settings.interfaceMode == InterfaceMode.CHAT && !isHotspotGuest,
                            enter = expandVertically(tween(220)) + fadeIn(tween(200)),
                            exit = shrinkVertically(tween(180)) + fadeOut(tween(150)),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(15.dp))
                                    .clickable(role = Role.Button, onClick = onOpenChatControls)
                                    .testTag("settings_open_chat_controls_button"),
                                shape = RoundedCornerShape(15.dp),
                                color = ElectricBlue.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.36f)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = null,
                                            tint = ElectricBlue,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Column {
                                            Text(
                                                text = "Open Chat Control Panel",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = ElectricBlue,
                                            )
                                            Text(
                                                text = "Wallpapers, bubbles, identity & broadcast",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = SecondaryText,
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = ElectricBlue,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    SettingsCard(
                        icon = Icons.Rounded.Router,
                        title = "Device & Port",
                        subtitle = "Host identity and HTTP server port on your Wi-Fi",
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = deviceNameInput,
                                onValueChange = { if (it.length <= 32) deviceNameInput = it },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_device_name_input"),
                                label = { Text("Device name") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Devices,
                                        contentDescription = null,
                                        tint = SecondaryText,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                singleLine = true,
                                isError = !isDeviceNameValid,
                                shape = RoundedCornerShape(16.dp),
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
                                onClick = { onUpdateDeviceName(deviceNameInput) },
                                enabled = isDeviceNameValid && deviceNameInput.trim() != settings.deviceName,
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("settings_save_device_name_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ElectricBlue,
                                    contentColor = MidnightBackground,
                                ),
                            ) {
                                Text("Save")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = portInput,
                                onValueChange = { value ->
                                    if (value.length <= 5 && value.all { it.isDigit() }) {
                                        portInput = value
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_port_input"),
                                label = { Text("Port (1024–65535)") },
                                singleLine = true,
                                isError = !isPortValid,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(16.dp),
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
                                    if (parsedPort != null && isPortValid) {
                                        onUpdatePort(parsedPort)
                                    }
                                },
                                enabled = isPortValid && parsedPort != settings.port,
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("settings_apply_port_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ElectricBlue,
                                    contentColor = MidnightBackground,
                                ),
                            ) {
                                Text("Apply")
                            }
                        }
                        if (!isPortValid) {
                            Text(
                                text = "Choose a port between 1024 and 65535",
                                style = MaterialTheme.typography.bodySmall,
                                color = ErrorRed,
                            )
                        }
                    }
                }

                item {
                    SettingsCard(
                        icon = Icons.Rounded.CloudUpload,
                        title = "Upload Size Limit",
                        subtitle = "Maximum size per browser upload",
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(100, 256, 512, 1024, 2048).forEach { mb ->
                                val label = if (mb >= 1024) "${mb / 1024} GB" else "$mb MB"
                                SelectChip(
                                    selected = settings.maxUploadMb == mb,
                                    label = label,
                                    onClick = { onUpdateMaxUploadMb(mb) },
                                )
                            }
                        }
                    }
                }

                item {
                    SettingsCard(
                        icon = Icons.Rounded.Timer,
                        title = "Session Timeout",
                        subtitle = "Idle expiry duration for browser guest sessions",
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(15, 30, 60, 240, 720).forEach { mins ->
                                val label = if (mins >= 60) "${mins / 60}h" else "${mins}m"
                                SelectChip(
                                    selected = settings.sessionTimeoutMinutes == mins,
                                    label = label,
                                    onClick = { onUpdateSessionTimeout(mins) },
                                )
                            }
                        }
                    }
                }

                item {
                    SettingsCard(
                        icon = Icons.Rounded.Security,
                        title = "Security & Preferences",
                        subtitle = "Access guardrails and device behavior",
                    ) {
                        ToggleRow(
                            icon = Icons.Rounded.Key,
                            label = "Require session token",
                            subtitle = "Guests must enter a token or scan QR to connect",
                            checked = settings.requireSessionToken,
                            tag = "toggle_require_session_token",
                            onCheckedChange = onUpdateRequireSessionToken,
                        )
                        AnimatedVisibility(
                            visible = settings.requireSessionToken,
                            enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                            exit = shrinkVertically(tween(160)) + fadeOut(tween(140)),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MidnightElevatedSurface,
                                border = BorderStroke(1.dp, BorderSlate),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OutlinedTextField(
                                        value = customTokenInput,
                                        onValueChange = { value ->
                                            val clean = value.filter { !it.isWhitespace() }.take(64)
                                            customTokenInput = clean
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_custom_token_input"),
                                        label = { Text("Custom token (optional)") },
                                        placeholder = { Text("Blank = random token") },
                                        singleLine = true,
                                        trailingIcon = {
                                            if (customTokenInput.isNotEmpty()) {
                                                IconButton(
                                                    onClick = {
                                                        customTokenInput = ""
                                                        onUpdateCustomSessionToken("")
                                                    },
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Close,
                                                        contentDescription = "Use random token",
                                                        tint = SecondaryText,
                                                    )
                                                }
                                            }
                                        },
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
                                        onClick = { onUpdateCustomSessionToken(customTokenInput) },
                                        enabled = customTokenInput.trim() != settings.customSessionToken,
                                        modifier = Modifier
                                            .height(52.dp)
                                            .testTag("settings_save_custom_token_button"),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ElectricBlue,
                                            contentColor = MidnightBackground,
                                        ),
                                    ) {
                                        Text("Apply")
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.6f))

                        ToggleRow(
                            icon = Icons.Rounded.VerifiedUser,
                            label = "Upload approval",
                            subtitle = "Prompt before accepting files sent by guests",
                            checked = settings.requireUploadApproval,
                            tag = "toggle_upload_approval",
                            onCheckedChange = onUpdateRequireUploadApproval,
                        )

                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.6f))

                        ToggleRow(
                            icon = Icons.Rounded.BrightnessHigh,
                            label = "Keep screen awake",
                            subtitle = "Prevent sleep while hosting active sessions",
                            checked = settings.keepScreenAwake,
                            tag = "toggle_keep_screen_awake",
                            onCheckedChange = onUpdateKeepScreenAwake,
                        )
                    }
                }

                item {
                    SettingsCard(
                        icon = Icons.Rounded.Storage,
                        title = "Storage",
                        subtitle = "Manage cached previews and temporary staging files",
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(role = Role.Button, onClick = onClearTemporaryFiles)
                                .testTag("clear_temp_files_button"),
                            shape = RoundedCornerShape(16.dp),
                            color = MidnightElevatedSurface,
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Surface(
                                        modifier = Modifier.size(36.dp),
                                        shape = RoundedCornerShape(11.dp),
                                        color = ElectricBlue.copy(alpha = 0.14f),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.CleaningServices,
                                                contentDescription = null,
                                                tint = ElectricBlue,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = "Clear temporary files",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = PrimaryText,
                                        )
                                        Text(
                                            text = "Free staging space safely without deleting saved items",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SecondaryText,
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = SecondaryText,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(role = Role.Button, onClick = onOpenAbout)
                            .testTag("settings_about_card"),
                        shape = RoundedCornerShape(22.dp),
                        color = MidnightSurface,
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CardHeaderRow(
                                icon = Icons.Rounded.Info,
                                title = "About",
                                accent = ElectricBlue,
                            )
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MidnightElevatedSurface,
                                border = BorderStroke(1.dp, BorderSlate),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "LocalShare",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = PrimaryText,
                                        )
                                        Text(
                                            text = "Guide, permissions, terms & policy",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SecondaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = ElectricBlue.copy(alpha = 0.14f),
                                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.35f)),
                                        ) {
                                            Text(
                                                text = "v${BuildConfig.VERSION_NAME}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ElectricBlue,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = "Open About",
                                            tint = SecondaryText,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    SettingsCard(
                        icon = Icons.Rounded.SupportAgent,
                        title = "Contact & Feedback",
                        subtitle = "Suggestions, bug reports, or direct developer support",
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ContactPillButton(
                                label = "WhatsApp",
                                icon = Icons.AutoMirrored.Rounded.Chat,
                                accent = SuccessGreen,
                                tag = "contact_whatsapp_button",
                                onClick = { openExternalUrl(context, DeveloperContact.WHATSAPP_URL) },
                                modifier = Modifier.weight(1f),
                            )
                            ContactPillButton(
                                label = "Email",
                                icon = Icons.Rounded.Email,
                                accent = ElectricBlue,
                                tag = "contact_email_button",
                                onClick = { openContactEmail(context) },
                                modifier = Modifier.weight(1f),
                            )
                            ContactPillButton(
                                label = "Web",
                                icon = Icons.Rounded.Language,
                                accent = ElectricBlue,
                                tag = "contact_web_button",
                                onClick = { openExternalUrl(context, DeveloperContact.CONTACT_URL) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }
    }
}

@Composable
private fun CardHeaderRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    accent: Color = ElectricBlue,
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = PrimaryText,
                modifier = Modifier.semantics { heading() },
            )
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
}

@Composable
private fun SettingsCard(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    highlightAccent: Color? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MidnightSurface,
        border = BorderStroke(
            width = 1.dp,
            color = highlightAccent?.copy(alpha = 0.32f) ?: BorderSlate,
        ),
    ) {
        Column(
            modifier = Modifier
                .drawBehind {
                    if (highlightAccent != null) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(highlightAccent.copy(alpha = 0.10f), Color.Transparent),
                                center = Offset(size.width * 0.15f, 0f),
                                radius = size.width * 0.7f,
                            ),
                        )
                    }
                }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CardHeaderRow(
                icon = icon,
                title = title,
                subtitle = subtitle,
                accent = highlightAccent ?: ElectricBlue,
            )
            content()
        }
    }
}

@Composable
private fun InterfaceModeTile(
    selected: Boolean,
    title: String,
    caption: String,
    icon: ImageVector,
    accent: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "mode_tile_scale",
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.14f) else MidnightBackground,
        animationSpec = tween(200),
        label = "mode_tile_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accent else BorderSlate,
        animationSpec = tween(200),
        label = "mode_tile_border",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 1.5.dp else 1.dp,
        animationSpec = tween(180),
        label = "mode_tile_bw",
    )

    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.RadioButton,
                onClick = onClick,
            )
            .testTag(tag),
        shape = RoundedCornerShape(18.dp),
        color = bgColor,
        border = BorderStroke(borderWidth, borderColor),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = RoundedCornerShape(11.dp),
                    color = if (selected) accent.copy(alpha = 0.22f) else MidnightElevatedSurface,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (selected) accent else SecondaryText,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (selected) PrimaryText else SecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = SecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SelectChip(
    selected: Boolean,
    label: String,
    icon: ImageVector? = null,
    tag: String? = null,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = if (tag != null) Modifier.testTag(tag) else Modifier,
        leadingIcon = icon?.let {
            {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        label = { Text(label) },
        shape = RoundedCornerShape(14.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MidnightBackground,
            labelColor = SecondaryText,
            iconColor = SecondaryText,
            selectedContainerColor = ElectricBlue.copy(alpha = 0.18f),
            selectedLabelColor = ElectricBlue,
            selectedLeadingIconColor = ElectricBlue,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = BorderSlate,
            selectedBorderColor = ElectricBlue,
        ),
    )
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    label: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(34.dp),
            shape = RoundedCornerShape(10.dp),
            color = if (checked) ElectricBlue.copy(alpha = 0.14f) else MidnightBackground,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (checked) ElectricBlue else SecondaryText,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = PrimaryText,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = SecondaryText,
            )
        }
        Switch(
            checked = checked,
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

@Composable
private fun ContactPillButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.11f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.36f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = PrimaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

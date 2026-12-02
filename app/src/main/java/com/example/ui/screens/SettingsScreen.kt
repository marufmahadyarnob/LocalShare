package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.domain.model.AppSettings
import com.example.domain.model.NetworkMode
import com.example.domain.model.ServerState
import com.example.network.HotspotDetectionStatus
import com.example.network.HotspotNetworkState
import com.example.security.SecurityValidator
import com.example.ui.components.HotspotDiagnosticsSection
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
    hotspotState: HotspotNetworkState = HotspotNetworkState(),
    serverState: ServerState = ServerState(),
    onUpdateNetworkMode: (NetworkMode) -> Unit = {},
    onRefreshHotspot: () -> Unit = {},
    onUpdatePort: (Int) -> Unit,
    onUpdateDeviceName: (String) -> Unit,
    onUpdateMaxUploadMb: (Int) -> Unit,
    onUpdateRequireUploadApproval: (Boolean) -> Unit,
    onUpdateRequireSessionToken: (Boolean) -> Unit,
    onUpdateCustomSessionToken: (String) -> Unit,
    onUpdateSessionTimeout: (Int) -> Unit,
    onUpdateKeepScreenAwake: (Boolean) -> Unit,
    onClearTemporaryFiles: () -> Unit,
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
                title = { Text("Settings", style = MaterialTheme.typography.titleLarge) },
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
                    SettingsCard(title = "Network Mode") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SelectChip(
                                selected = settings.networkMode == NetworkMode.WIFI,
                                label = "Wi-Fi Mode",
                                icon = Icons.Rounded.Wifi,
                                tag = "network_mode_wifi_chip",
                                onClick = { onUpdateNetworkMode(NetworkMode.WIFI) },
                            )
                            SelectChip(
                                selected = settings.networkMode == NetworkMode.HOTSPOT,
                                label = "Hotspot Mode",
                                icon = Icons.Rounded.WifiTethering,
                                tag = "network_mode_hotspot_chip",
                                onClick = { onUpdateNetworkMode(NetworkMode.HOTSPOT) },
                            )
                        }
                        if (settings.networkMode == NetworkMode.WIFI) {
                            Text(
                                text = "Uses your connected Wi-Fi network (default).",
                                style = MaterialTheme.typography.bodySmall,
                                color = SecondaryText,
                            )
                        }
                        AnimatedVisibility(visible = settings.networkMode == NetworkMode.HOTSPOT) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_hotspot_panel"),
                                shape = RoundedCornerShape(14.dp),
                                color = MidnightBackground,
                                border = BorderStroke(1.dp, BorderSlate),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (hotspotState.isReadyForHotspot && hotspotState.ipv4Address != null) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "Detected IP: ${hotspotState.ipv4Address}",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = SuccessGreen,
                                            )
                                            if (!hotspotState.interfaceName.isNullOrBlank()) {
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = MidnightElevatedSurface,
                                                    border = BorderStroke(1.dp, BorderSlate),
                                                ) {
                                                    Text(
                                                        text = hotspotState.interfaceName,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = SecondaryText,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = hotspotState.statusReason,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = when (hotspotState.status) {
                                                HotspotDetectionStatus.STARTING -> WarningAmber
                                                HotspotDetectionStatus.IP_UNAVAILABLE,
                                                HotspotDetectionStatus.AIRPLANE_MODE,
                                                HotspotDetectionStatus.ERROR,
                                                -> ErrorRed
                                                else -> PrimaryText
                                            },
                                        )
                                    }
                                    Text(
                                        text = "Turn on Android Mobile Hotspot manually in system settings. Devices connected to your Hotspot can open LocalShare directly in their browser.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SecondaryText,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        OutlinedButton(
                                            onClick = { openSystemHotspotSettings(context) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("settings_open_hotspot_button"),
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, BorderSlate),
                                        ) {
                                            Text(
                                                text = "Hotspot Settings",
                                                color = PrimaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        TextButton(
                                            onClick = onRefreshHotspot,
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("settings_refresh_hotspot_button"),
                                        ) {
                                            Text("Refresh", color = ElectricBlue)
                                        }
                                    }
                                    HotspotDiagnosticsSection(
                                        hotspotState = hotspotState,
                                        serverState = serverState,
                                        configuredPort = settings.port,
                                        onRefreshHotspot = onRefreshHotspot,
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    SettingsCard(title = "Device & Port") {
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
                                singleLine = true,
                                isError = !isDeviceNameValid,
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ElectricBlue,
                                    unfocusedBorderColor = BorderSlate,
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
                                    focusedTextColor = PrimaryText,
                                    unfocusedTextColor = PrimaryText,
                                ),
                            )

                            Button(
                                onClick = {
                                    if (isPortValid && parsedPort != null) {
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
                    SettingsCard(title = "Upload Size Limit") {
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
                    SettingsCard(title = "Session Timeout") {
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
                    SettingsCard(title = "Preferences") {
                        ToggleRow(
                            label = "Require session token",
                            checked = settings.requireSessionToken,
                            tag = "toggle_require_session_token",
                            onCheckedChange = onUpdateRequireSessionToken,
                        )
                        AnimatedVisibility(visible = settings.requireSessionToken) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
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
                                    shape = RoundedCornerShape(16.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = ElectricBlue,
                                        unfocusedBorderColor = BorderSlate,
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
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricBlue,
                                        contentColor = MidnightBackground,
                                    ),
                                ) {
                                    Text("Apply")
                                }
                            }
                        }
                        ToggleRow(
                            label = "Upload approval",
                            checked = settings.requireUploadApproval,
                            tag = "toggle_upload_approval",
                            onCheckedChange = onUpdateRequireUploadApproval,
                        )
                        ToggleRow(
                            label = "Keep screen awake",
                            checked = settings.keepScreenAwake,
                            tag = "toggle_keep_screen_awake",
                            onCheckedChange = onUpdateKeepScreenAwake,
                        )
                    }
                }

                item {
                    SettingsCard(title = "Storage") {
                        OutlinedButton(
                            onClick = onClearTemporaryFiles,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("clear_temp_files_button"),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Icon(
                                Icons.Rounded.CleaningServices,
                                contentDescription = null,
                                tint = ElectricBlue,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Clear temporary files", color = PrimaryText)
                        }
                    }
                }

                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(role = Role.Button, onClick = onOpenAbout)
                            .testTag("settings_about_card"),
                        shape = RoundedCornerShape(20.dp),
                        color = MidnightSurface,
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "About",
                                style = MaterialTheme.typography.titleMedium,
                                color = PrimaryText,
                                modifier = Modifier.semantics { heading() },
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = ElectricBlue,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Column {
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
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MidnightElevatedSurface,
                                        border = BorderStroke(1.dp, BorderSlate),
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

                item {
                    SettingsCard(title = "Contact & Feedback") {
                        Text(
                            text = "Suggestions, feedback, or support",
                            style = MaterialTheme.typography.bodySmall,
                            color = SecondaryText,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { openExternalUrl(context, DeveloperContact.WHATSAPP_URL) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("contact_whatsapp_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.45f)),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Chat,
                                    contentDescription = null,
                                    tint = SuccessGreen,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = "WhatsApp",
                                    color = PrimaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = { openContactEmail(context) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("contact_email_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.45f)),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Email,
                                    contentDescription = null,
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = "Email",
                                    color = PrimaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = { openExternalUrl(context, DeveloperContact.CONTACT_URL) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("contact_web_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, BorderSlate),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Language,
                                    contentDescription = null,
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = "Web",
                                    color = PrimaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = PrimaryText,
                modifier = Modifier.semantics { heading() },
            )
            content()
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
        shape = RoundedCornerShape(16.dp),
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
    label: String,
    checked: Boolean,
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
            style = MaterialTheme.typography.bodyLarge,
            color = PrimaryText,
        )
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

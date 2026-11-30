package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.domain.model.AppSettings
import com.example.security.SecurityValidator
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightElevatedSurface
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onUpdatePort: (Int) -> Unit,
    onUpdateDeviceName: (String) -> Unit,
    onUpdateMaxUploadMb: (Int) -> Unit,
    onUpdateRequireUploadApproval: (Boolean) -> Unit,
    onUpdateRequireSessionToken: (Boolean) -> Unit,
    onUpdateCustomSessionToken: (String) -> Unit,
    onUpdateSessionTimeout: (Int) -> Unit,
    onUpdateKeepScreenAwake: (Boolean) -> Unit,
    onClearTemporaryFiles: () -> Unit,
    onBack: () -> Unit,
) {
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
                    SettingsCard(title = "About") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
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
                                        text = "Offline Local Wi-Fi Transfer",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SecondaryText,
                                    )
                                }
                            }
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
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        shape = RoundedCornerShape(16.dp),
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

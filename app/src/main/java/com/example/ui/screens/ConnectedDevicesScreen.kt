package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ClientSessionInfo
import com.example.ui.components.EmptyStateCard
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectedDevicesScreen(
    sessions: List<ClientSessionInfo>,
    blockedIps: List<String>,
    deviceNames: Map<String, String>,
    onRenameDevice: (String, String) -> Unit,
    onDisconnectDevice: (String) -> Unit,
    onBlockIp: (String) -> Unit,
    onUnblockIp: (String) -> Unit,
    onBack: () -> Unit,
) {
    var renamingTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var renameInput by remember { mutableStateOf("") }

    Scaffold(
        containerColor = MidnightBackground,
        topBar = {
            TopAppBar(
                title = {
                    AnimatedContent(
                        targetState = sessions.size,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "devices_title_count",
                    ) { count ->
                        Text(
                            text = "Connected Devices ($count)",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("devices_back_button"),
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
                            colors = listOf(SuccessGreen.copy(alpha = 0.08f), Color.Transparent),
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
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        text = "Active Clients",
                        style = MaterialTheme.typography.titleMedium,
                        color = PrimaryText,
                        modifier = Modifier.semantics { heading() },
                    )
                }

                if (sessions.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.Devices,
                            title = "No connected devices",
                            subtitle = "Devices connected on the same Wi-Fi via browser will appear here.",
                        )
                    }
                } else {
                    items(sessions, key = { "${it.clientIp}_${it.sessionIdMasked}" }) { session ->
                        ConnectedDeviceDetailCard(
                            session = session,
                            modifier = Modifier.animateItem(),
                            onRename = {
                                renamingTarget = session.clientIp to session.displayName
                                renameInput = if (session.isCustomNamed) session.displayName else ""
                            },
                            onDisconnect = { onDisconnectDevice(session.clientIp) },
                            onBlock = { onBlockIp(session.clientIp) },
                        )
                    }
                }

                if (blockedIps.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(
                            text = "Blocked Devices (${blockedIps.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = ErrorRed,
                            modifier = Modifier.semantics { heading() },
                        )
                    }

                    items(blockedIps, key = { it }) { ip ->
                        BlockedIpCard(
                            ip = ip,
                            customName = deviceNames[ip],
                            modifier = Modifier.animateItem(),
                            onUnblock = { onUnblockIp(ip) },
                        )
                    }
                }
            }
        }
    }

    val target = renamingTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { renamingTarget = null },
            containerColor = MidnightSurface,
            titleContentColor = PrimaryText,
            textContentColor = SecondaryText,
            title = { Text("Rename device") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = target.first,
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                    )
                    OutlinedTextField(
                        value = renameInput,
                        onValueChange = { if (it.length <= 32) renameInput = it },
                        singleLine = true,
                        label = { Text("Device name") },
                        placeholder = { Text("Leave empty for default") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rename_device_input"),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricBlue,
                            unfocusedBorderColor = BorderSlate,
                            focusedTextColor = PrimaryText,
                            unfocusedTextColor = PrimaryText,
                        ),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameDevice(target.first, renameInput)
                        renamingTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricBlue,
                        contentColor = MidnightBackground,
                    ),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingTarget = null }) {
                    Text("Cancel", color = SecondaryText)
                }
            },
        )
    }
}

@Composable
private fun ConnectedDeviceDetailCard(
    session: ClientSessionInfo,
    onRename: () -> Unit,
    onDisconnect: () -> Unit,
    onBlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val deviceIcon = when {
        session.deviceHint.contains("Android", ignoreCase = true) ||
            session.deviceHint.contains("iOS", ignoreCase = true) -> Icons.Rounded.PhoneAndroid
        else -> Icons.Rounded.LaptopMac
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("device_detail_card"),
        shape = RoundedCornerShape(20.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.28f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(modifier = Modifier.size(44.dp)) {
                Surface(
                    modifier = Modifier.size(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = SuccessGreen.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.30f)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = deviceIcon,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(11.dp)
                        .clip(CircleShape)
                        .background(SuccessGreen)
                        .border(1.5.dp, MidnightSurface, CircleShape),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = PrimaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = if (session.isCustomNamed) {
                    "${session.clientIp} • ${session.deviceHint} • ${session.requestCount} req"
                } else {
                    "${session.clientIp} • ${session.sessionIdMasked} • ${session.requestCount} req"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = onRename,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("rename_device_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Rename device",
                    tint = ElectricBlue,
                )
            }

            IconButton(
                onClick = onDisconnect,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("disconnect_device_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.LinkOff,
                    contentDescription = "Disconnect device",
                    tint = WarningAmber,
                )
            }

            IconButton(
                onClick = onBlock,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("block_device_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Block,
                    contentDescription = "Block device",
                    tint = ErrorRed,
                )
            }
        }
    }
}

@Composable
private fun BlockedIpCard(
    ip: String,
    customName: String?,
    onUnblock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("blocked_device_card"),
        shape = RoundedCornerShape(20.dp),
        color = MidnightElevatedSurface,
        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                modifier = Modifier.size(38.dp),
                shape = RoundedCornerShape(12.dp),
                color = ErrorRed.copy(alpha = 0.14f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Block,
                        contentDescription = null,
                        tint = ErrorRed,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = customName ?: ip,
                    style = MaterialTheme.typography.titleSmall,
                    color = PrimaryText,
                )
                if (customName != null) {
                    Text(
                        text = ip,
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                    )
                }
            }
            TextButton(
                onClick = onUnblock,
                modifier = Modifier.testTag("unblock_device_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircleOutline,
                    contentDescription = null,
                    tint = SuccessGreen,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.size(4.dp))
                Text("Unblock", color = SuccessGreen)
            }
        }
    }
}

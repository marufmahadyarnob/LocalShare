package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.hotspot.HotspotGuestState
import com.example.p2p.P2pProtocol
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen

@Composable
fun HotspotNearbyHostsCard(
    guestState: HotspotGuestState,
    onStartScanning: () -> Unit,
    onStopScanning: () -> Unit,
    onSelectHost: (P2pProtocol.DiscoveredHost) -> Unit,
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Radar,
                        contentDescription = null,
                        tint = ElectricBlue,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "Nearby Hosts (${guestState.discoveredHosts.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = PrimaryText,
                        )
                        Text(
                            text = guestState.discoveryStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = SecondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                OutlinedButton(
                    onClick = { if (guestState.isScanning) onStopScanning() else onStartScanning() },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("hotspot_guest_scan_hosts_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WifiFind,
                        contentDescription = null,
                        tint = ElectricBlue,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (guestState.isScanning) "Stop Scan" else "Find Hosts", color = ElectricBlue)
                }
            }

            if (guestState.discoveredHosts.isEmpty()) {
                Text(
                    text = "Tap Find Hosts to listen for UDP/mDNS beacons on the hotspot, or use QR / Manual Connect below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText,
                )
            } else {
                guestState.discoveredHosts.forEach { host ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectHost(host) }
                            .testTag("discovered_host_${host.hostId}"),
                        shape = RoundedCornerShape(14.dp),
                        color = MidnightBackground,
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.3f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Devices,
                                contentDescription = null,
                                tint = SuccessGreen,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = host.deviceName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = PrimaryText,
                                )
                                Text(
                                    text = "${host.ipAddress}:${host.port} • ${host.source}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = ElectricBlue,
                                )
                            }
                            Text(
                                text = "Select",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricBlue,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HotspotManualConnectCard(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    suggestedGatewayIp: String?,
    hostIpInput: String,
    onHostIpChange: (String) -> Unit,
    portInput: String,
    onPortChange: (String) -> Unit,
    tokenInput: String,
    onTokenChange: (String) -> Unit,
    isSubmitEnabled: Boolean,
    onSubmit: () -> Unit,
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
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleExpanded)
                    .padding(vertical = 4.dp)
                    .testTag("hotspot_manual_connect_toggle"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Manual Connect (IP, Port & Token)",
                    style = MaterialTheme.typography.titleMedium,
                    color = PrimaryText,
                )
                Text(
                    text = if (expanded) "Hide" else "Show",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricBlue,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!suggestedGatewayIp.isNullOrBlank()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip(
                                onClick = { onHostIpChange(suggestedGatewayIp) },
                                label = { Text("Use Gateway $suggestedGatewayIp") },
                                modifier = Modifier.testTag("hotspot_use_gateway_chip"),
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = ElectricBlue.copy(alpha = 0.14f),
                                    labelColor = ElectricBlue,
                                ),
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = hostIpInput,
                            onValueChange = onHostIpChange,
                            modifier = Modifier
                                .weight(0.64f)
                                .testTag("hotspot_manual_ip_input"),
                            label = { Text("Host IP") },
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
                        OutlinedTextField(
                            value = portInput,
                            onValueChange = onPortChange,
                            modifier = Modifier
                                .weight(0.36f)
                                .testTag("hotspot_manual_port_input"),
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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
                    }

                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = onTokenChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hotspot_manual_token_input"),
                        label = { Text("Pairing Token (shown on Host)") },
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
                        onClick = onSubmit,
                        enabled = isSubmitEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("hotspot_manual_connect_submit"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SuccessGreen,
                            contentColor = MidnightBackground,
                        ),
                    ) {
                        Text("Connect & Pair", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

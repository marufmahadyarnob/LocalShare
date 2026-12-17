package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.hotspot.HotspotDiagnosticsSnapshot
import com.example.hotspot.HotspotErrorCode
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber

@Composable
fun HotspotDiagnosticsCard(
    diagnostics: HotspotDiagnosticsSnapshot,
    onRefresh: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val network = diagnostics.network
    val hasError = diagnostics.lastErrorCode != HotspotErrorCode.NONE ||
        (network.selectedHostIp == null && network.selection.errorCode != HotspotErrorCode.NONE)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(vertical = 4.dp)
                    .testTag("hotspot_diagnostics_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = RoundedCornerShape(11.dp),
                    color = (if (hasError) WarningAmber else ElectricBlue).copy(alpha = 0.14f),
                    border = BorderStroke(
                        1.dp,
                        (if (hasError) WarningAmber else ElectricBlue).copy(alpha = 0.30f),
                    ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.BugReport,
                            contentDescription = null,
                            tint = if (hasError) WarningAmber else ElectricBlue,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.network_diagnostics_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = PrimaryText,
                    )
                    Text(
                        text = buildString {
                            append("AP: ${network.apStateHint.name}")
                            append(" • ")
                            append(network.selectedHostIp?.let { "$it (${network.selectedInterfaceName})" }
                                ?: network.selection.errorCode.label)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("hotspot_refresh_diagnostics_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.cd_refresh_diagnostics),
                        tint = ElectricBlue,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse diagnostics" else "Expand diagnostics",
                    tint = SecondaryText,
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(color = BorderSlate)

                    DiagnosticKeyValue("Hotspot AP State", "${network.apStateHint.name} (enabled=${network.isHotspotEnabled})")
                    DiagnosticKeyValue(
                        "Tether Hints",
                        network.activeTetherHints.ifEmpty { listOf("none") }.joinToString(", "),
                    )
                    DiagnosticKeyValue(
                        "Wi-Fi STA",
                        if (network.wifiStaConnected) {
                            "Connected • IP=${network.wifiStaIpv4 ?: "-"} • GW=${network.wifiStaGatewayIpv4 ?: "-"}"
                        } else {
                            "Enabled=${network.wifiStaEnabled} (disconnected)"
                        },
                    )
                    DiagnosticKeyValue(
                        "Selected Host IP",
                        network.selectedHostIp?.let { "$it on ${network.selectedInterfaceName ?: "-"}" }
                            ?: "None (${network.selection.errorCode.label})",
                        valueColor = if (network.selectedHostIp != null) SuccessGreen else WarningAmber,
                    )
                    DiagnosticKeyValue(
                        "Server Binding",
                        "${diagnostics.serverBindingStatus} • Port=${diagnostics.servicePort ?: "-"}",
                    )
                    DiagnosticKeyValue("Discovery", diagnostics.discoveryStatus)
                    DiagnosticKeyValue("Pairing Status", diagnostics.pairingStatus)
                    DiagnosticKeyValue("Guest Connection", diagnostics.guestConnectionStatus)
                    if (diagnostics.lastErrorCode != HotspotErrorCode.NONE || !diagnostics.lastErrorMessage.isNullOrBlank()) {
                        DiagnosticKeyValue(
                            "Last Error",
                            "${diagnostics.lastErrorCode.label}${diagnostics.lastErrorMessage?.let { ": $it" }.orEmpty()}",
                            valueColor = ErrorRed,
                        )
                    }

                    Text(
                        text = "Detected Network Interfaces (${network.selection.interfaceEvaluations.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = PrimaryText,
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MidnightBackground,
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (network.selection.interfaceEvaluations.isEmpty()) {
                                Text(
                                    text = "No network interfaces observed",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SecondaryText,
                                )
                            } else {
                                network.selection.interfaceEvaluations.forEach { eval ->
                                    val v4 = eval.ipv4Addresses.joinToString(", ") { "${it.address}/${it.prefixLength}" }
                                    val v6 = eval.ipv6Addresses.joinToString(", ")
                                    Text(
                                        text = buildString {
                                            append("${eval.name} [${eval.upState}] • ${eval.classification.label}")
                                            if (eval.isTetherHinted) append(" (tether-hint)")
                                            if (v4.isNotEmpty()) append("\n  IPv4: $v4")
                                            if (v6.isNotEmpty()) append("\n  IPv6: $v6")
                                            if (eval.excluded) append("\n  Excluded: ${eval.exclusionReason ?: "filtered"}")
                                        },
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = if (eval.excluded) SecondaryText else PrimaryText,
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = "Candidate IPv4 Evaluations (${network.selection.candidateEvaluations.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = PrimaryText,
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MidnightBackground,
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (network.selection.candidateEvaluations.isEmpty()) {
                                Text(
                                    text = "No private IPv4 candidates found",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SecondaryText,
                                )
                            } else {
                                network.selection.candidateEvaluations.forEach { cand ->
                                    val tag = if (cand.accepted) "ACCEPTED" else "REJECTED"
                                    Text(
                                        text = "${cand.ipAddress}/${cand.prefixLength} (${cand.interfaceName}, ${cand.classification.label}) -> $tag: ${cand.reason}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = if (cand.accepted) SuccessGreen else SecondaryText,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    OutlinedButton(
                        onClick = onCopyDiagnostics,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("hotspot_copy_diagnostics_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricBlue),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.cd_copy_diagnostics),
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.copy_diagnostics),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticKeyValue(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = PrimaryText,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = SecondaryText,
            modifier = Modifier.weight(0.42f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = valueColor,
            modifier = Modifier.weight(0.58f),
        )
    }
}

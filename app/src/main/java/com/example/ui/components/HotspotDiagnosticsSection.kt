package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.ServerState
import com.example.network.HotspotNetworkState
import com.example.network.InterfaceUpState
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightElevatedSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import kotlinx.coroutines.delay

@Composable
fun HotspotDiagnosticsSection(
    hotspotState: HotspotNetworkState,
    serverState: ServerState,
    configuredPort: Int,
    onRefreshHotspot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var expanded by remember { mutableStateOf(false) }
    var copiedRecently by remember { mutableStateOf(false) }

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(1800L)
            copiedRecently = false
        }
    }

    val serverBindingSummary = remember(serverState, configuredPort) {
        if (serverState.isActiveOrPrepared) {
            val urlPart = serverState.accessUrl?.let { " | URL: $it" }.orEmpty()
            "0.0.0.0:${serverState.port} (Wildcard, ${serverState.status})$urlPart"
        } else {
            "Not bound (${serverState.status}, Configured port: $configuredPort)"
        }
    }

    val report = hotspotState.diagnosticReport

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("hotspot_network_diagnostics_card"),
        shape = RoundedCornerShape(14.dp),
        color = MidnightElevatedSurface,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .testTag("hotspot_network_diagnostics_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.BugReport,
                    contentDescription = null,
                    tint = ElectricBlue,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Network Diagnostics",
                        style = MaterialTheme.typography.titleSmall,
                        color = PrimaryText,
                    )
                    Text(
                        text = if (expanded) {
                            "Tap to collapse network & interface report"
                        } else {
                            "Inspect interfaces, IPv4/IPv6, LinkProperties & exclusions"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse Network Diagnostics" else "Expand Network Diagnostics",
                    tint = SecondaryText,
                    modifier = Modifier.size(22.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                        .testTag("hotspot_network_diagnostics_content"),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(color = BorderSlate)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                val text = report?.formatShareableReport(serverBindingSummary)
                                    ?: buildFallbackReport(hotspotState, serverBindingSummary)
                                clipboardManager.setText(AnnotatedString(text))
                                copiedRecently = true
                                Toast.makeText(context, "Network diagnostics copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("copy_hotspot_diagnostics_button"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (copiedRecently) SuccessGreen else ElectricBlue.copy(alpha = 0.5f),
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                        ) {
                            Icon(
                                imageVector = if (copiedRecently) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                tint = if (copiedRecently) SuccessGreen else ElectricBlue,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = if (copiedRecently) "Copied Diagnostics" else "Copy Diagnostics",
                                color = if (copiedRecently) SuccessGreen else PrimaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = onRefreshHotspot,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("diagnostics_refresh_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh Diagnostics",
                                tint = ElectricBlue,
                            )
                        }
                    }

                    DiagnosticBlock(title = "Detection & Server Binding") {
                        DiagLine("Hotspot Status", "${hotspotState.status} — ${hotspotState.statusReason}")
                        DiagLine("Wi-Fi AP Hint", "${hotspotState.wifiApStateHint}")
                        DiagLine(
                            "Stages",
                            "enabled=${hotspotState.isHotspotEnabled}, interface=${hotspotState.isInterfaceDetected}, ipv4=${hotspotState.isIpv4Detected}",
                        )
                        DiagLine(
                            "System Context",
                            "Wi-Fi STA=${report?.isWifiStaEnabled ?: "unknown"}, Airplane=${report?.isAirplaneModeOn ?: false}, TetherHints=${report?.tetherHintInterfaces?.ifEmpty { setOf("none") }?.joinToString(", ") ?: "none"}",
                        )
                        DiagLine("Server Binding", serverBindingSummary)
                        DiagLine(
                            "Final Selected IP",
                            if (!hotspotState.ipv4Address.isNullOrBlank()) {
                                "${hotspotState.ipv4Address} on ${hotspotState.interfaceName ?: "?"} (${hotspotState.confidence ?: "?"})"
                            } else {
                                "None"
                            },
                            valueColor = if (!hotspotState.ipv4Address.isNullOrBlank()) SuccessGreen else WarningAmber,
                        )
                        val failureSummary = report?.failureSummary
                        if (!failureSummary.isNullOrBlank()) {
                            DiagLine("Failure Reason", failureSummary, valueColor = ErrorRed)
                        }
                        val enumerationError = report?.enumerationError
                        if (!enumerationError.isNullOrBlank()) {
                            DiagLine("Enumeration Error", enumerationError, valueColor = ErrorRed)
                        }
                    }

                    if (report != null) {
                        DiagnosticBlock(title = "Detected Network Interfaces (${report.interfaces.size})") {
                            if (report.interfaces.isEmpty()) {
                                Text(
                                    text = "No interfaces returned by NetworkInterface or ConnectivityManager.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ErrorRed,
                                )
                            } else {
                                report.interfaces.forEach { iface ->
                                    val stateColor = when (iface.upState) {
                                        InterfaceUpState.UP -> SuccessGreen
                                        InterfaceUpState.DOWN -> SecondaryText
                                        InterfaceUpState.UNKNOWN -> WarningAmber
                                    }
                                    val flags = buildList {
                                        add(iface.upState.name)
                                        if (iface.isLoopback) add("loopback")
                                        if (iface.isVirtual) add("virtual")
                                        if (iface.isPointToPoint) add("p2p")
                                    }.joinToString(" • ")

                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        color = MidnightBackground,
                                        border = BorderStroke(1.dp, BorderSlate.copy(alpha = 0.7f)),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = iface.name,
                                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                                                    color = PrimaryText,
                                                )
                                                Text(
                                                    text = flags,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = stateColor,
                                                )
                                            }
                                            DiagMonoLine("Class", iface.classification)
                                            DiagMonoLine(
                                                "IPv4",
                                                iface.ipv4Addresses.ifEmpty { listOf("none") }.joinToString(", "),
                                            )
                                            DiagMonoLine(
                                                "IPv6",
                                                iface.ipv6Addresses.ifEmpty { listOf("none") }.joinToString(", "),
                                            )
                                            if (iface.excluded) {
                                                DiagMonoLine(
                                                    "Excluded",
                                                    iface.exclusionReason ?: "Excluded",
                                                    valueColor = ErrorRed,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        DiagnosticBlock(title = "LinkProperties (${report.linkProperties.size})") {
                            if (report.linkProperties.isEmpty()) {
                                Text(
                                    text = "No active ConnectivityManager Network LinkProperties.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SecondaryText,
                                )
                            } else {
                                report.linkProperties.forEach { lp ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        color = MidnightBackground,
                                        border = BorderStroke(1.dp, BorderSlate.copy(alpha = 0.7f)),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Text(
                                                text = "${lp.interfaceName} [${lp.transports.joinToString("+")}]",
                                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                                color = ElectricBlue,
                                            )
                                            DiagMonoLine(
                                                "IPv4",
                                                lp.ipv4Addresses.ifEmpty { listOf("none") }.joinToString(", "),
                                            )
                                            DiagMonoLine(
                                                "IPv6",
                                                lp.ipv6Addresses.ifEmpty { listOf("none") }.joinToString(", "),
                                            )
                                            if (lp.routes.isNotEmpty()) {
                                                DiagMonoLine("Routes", lp.routes.joinToString("; "))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        DiagnosticBlock(title = "Excluded Interfaces (${report.excludedInterfaces.size})") {
                            if (report.excludedInterfaces.isEmpty()) {
                                Text(
                                    text = "None excluded.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SecondaryText,
                                )
                            } else {
                                report.excludedInterfaces.forEach { iface ->
                                    DiagMonoLine(
                                        iface.name,
                                        iface.exclusionReason ?: "Excluded",
                                        valueColor = SecondaryText,
                                    )
                                }
                            }
                        }

                        DiagnosticBlock(title = "Candidate IPv4 Decisions (${report.candidateDecisions.size})") {
                            if (report.candidateDecisions.isEmpty()) {
                                Text(
                                    text = "No IPv4 addresses observed on any interface.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = WarningAmber,
                                )
                            } else {
                                report.candidateDecisions.forEach { cand ->
                                    val prefix = cand.prefixLength?.let { "/$it" }.orEmpty()
                                    val verdict = when {
                                        cand.selected -> "SELECTED"
                                        cand.accepted -> "ACCEPTED"
                                        else -> "REJECTED"
                                    }
                                    val verdictColor = when {
                                        cand.selected -> SuccessGreen
                                        cand.accepted -> ElectricBlue
                                        else -> ErrorRed
                                    }
                                    DiagMonoLine(
                                        "${cand.ipv4Address}$prefix (${cand.interfaceName})",
                                        "$verdict — ${cand.reason}",
                                        valueColor = verdictColor,
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = hotspotState.diagnosticSummary ?: "Tap Refresh to capture network diagnostics.",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = SecondaryText,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticBlock(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = ElectricBlue,
        )
        content()
    }
}

@Composable
private fun DiagLine(
    label: String,
    value: String,
    valueColor: Color = PrimaryText,
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = SecondaryText,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = valueColor,
        )
    }
}

@Composable
private fun DiagMonoLine(
    label: String,
    value: String,
    valueColor: Color = PrimaryText,
) {
    Text(
        text = "$label: $value",
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        color = valueColor,
    )
}

private fun buildFallbackReport(
    state: HotspotNetworkState,
    serverBindingSummary: String,
): String = buildString {
    appendLine("=== LocalShare Hotspot Network Diagnostics ===")
    appendLine("Detection Status: ${state.status}")
    appendLine("Status Reason: ${state.statusReason}")
    appendLine("Wi-Fi AP Hint: ${state.wifiApStateHint}")
    appendLine("Server Binding: $serverBindingSummary")
    if (!state.diagnosticSummary.isNullOrBlank()) {
        appendLine("Summary: ${state.diagnosticSummary}")
    }
}.trimEnd()

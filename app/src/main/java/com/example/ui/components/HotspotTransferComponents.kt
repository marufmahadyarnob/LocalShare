package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.p2p.P2pTransferDirection
import com.example.p2p.P2pTransferItem
import com.example.p2p.P2pTransferStatus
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

@Composable
fun HotspotTransferQueueSection(
    transfers: List<P2pTransferItem>,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
    onClearFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasFinished = transfers.any {
        it.status == P2pTransferStatus.COMPLETED ||
            it.status == P2pTransferStatus.FAILED ||
            it.status == P2pTransferStatus.CANCELLED
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(34.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = ElectricBlue.copy(alpha = 0.14f),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SwapVert,
                                contentDescription = null,
                                tint = ElectricBlue,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Transfer Activity",
                            style = MaterialTheme.typography.titleMedium,
                            color = PrimaryText,
                        )
                        Text(
                            text = if (transfers.isEmpty()) "No active or recent P2P transfers" else "${transfers.size} item(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = SecondaryText,
                        )
                    }
                }
                if (hasFinished) {
                    TextButton(
                        onClick = onClearFinished,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("hotspot_clear_transfers_button"),
                    ) {
                        Text("Clear", color = ElectricBlue)
                    }
                }
            }

            if (transfers.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MidnightBackground,
                    border = BorderStroke(1.dp, BorderSlate),
                ) {
                    Text(
                        text = "Files sent or received over Hotspot Mode appear here with speed, pause/resume, and SHA-256 verification.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            } else {
                transfers.forEach { item ->
                    P2pTransferItemCard(
                        item = item,
                        onPause = { onPause(item.id) },
                        onResume = { onResume(item.id) },
                        onRetry = { onRetry(item.id) },
                        onCancel = { onCancel(item.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun P2pTransferItemCard(
    item: P2pTransferItem,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    val directionAccent = if (item.direction == P2pTransferDirection.SEND) ElectricBlue else SuccessGreen
    val statusColor = when (item.status) {
        P2pTransferStatus.COMPLETED -> SuccessGreen
        P2pTransferStatus.FAILED -> ErrorRed
        P2pTransferStatus.CANCELLED -> SecondaryText
        P2pTransferStatus.PAUSED -> WarningAmber
        P2pTransferStatus.VERIFYING_HASH -> ElectricBlue
        P2pTransferStatus.TRANSFERRING -> directionAccent
        P2pTransferStatus.QUEUED -> SecondaryText
    }
    val statusLabel = when (item.status) {
        P2pTransferStatus.QUEUED -> "Queued"
        P2pTransferStatus.TRANSFERRING -> "Transferring"
        P2pTransferStatus.PAUSED -> "Paused"
        P2pTransferStatus.VERIFYING_HASH -> "Verifying SHA-256"
        P2pTransferStatus.COMPLETED -> if (item.integrityVerified) "Verified" else "Completed"
        P2pTransferStatus.FAILED -> "Failed"
        P2pTransferStatus.CANCELLED -> "Cancelled"
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("p2p_transfer_card_${item.id}"),
        shape = RoundedCornerShape(16.dp),
        color = MidnightBackground,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = directionAccent.copy(alpha = 0.14f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (item.direction == P2pTransferDirection.SEND) {
                                Icons.Rounded.ArrowUpward
                            } else {
                                Icons.Rounded.ArrowDownward
                            },
                            contentDescription = item.direction.name,
                            tint = directionAccent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = PrimaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${item.peerName} (${item.peerIp})",
                        style = MaterialTheme.typography.labelSmall,
                        color = SecondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusColor.copy(alpha = 0.14f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (item.integrityVerified && item.status == P2pTransferStatus.COMPLETED) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = "SHA-256 verified",
                                tint = SuccessGreen,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                        )
                    }
                }
            }

            if (item.status == P2pTransferStatus.TRANSFERRING ||
                item.status == P2pTransferStatus.PAUSED ||
                item.status == P2pTransferStatus.VERIFYING_HASH ||
                item.status == P2pTransferStatus.QUEUED
            ) {
                LinearProgressIndicator(
                    progress = { item.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = statusColor,
                    trackColor = MidnightElevatedSurface,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val metrics = buildString {
                        append("${formatBytes(item.bytesTransferred)} / ${formatBytes(item.totalBytes)}")
                        if (item.status == P2pTransferStatus.TRANSFERRING && item.speedBytesPerSec > 0L) {
                            append(" • ${formatSpeed(item.speedBytesPerSec)}")
                        }
                        item.etaSeconds?.takeIf { item.status == P2pTransferStatus.TRANSFERRING && it >= 0L }?.let { eta ->
                            append(" • ETA ${formatEta(eta)}")
                        }
                    }
                    Text(
                        text = metrics,
                        style = MaterialTheme.typography.labelSmall,
                        color = SecondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!item.errorMessage.isNullOrBlank()) {
                        Text(
                            text = item.errorMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = ErrorRed,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.canPause) {
                        IconButton(
                            onClick = onPause,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("p2p_pause_${item.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = "Pause transfer",
                                tint = WarningAmber,
                            )
                        }
                    }
                    if (item.canResume) {
                        IconButton(
                            onClick = onResume,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("p2p_resume_${item.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Resume transfer",
                                tint = SuccessGreen,
                            )
                        }
                    }
                    if (item.canRetry) {
                        IconButton(
                            onClick = onRetry,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("p2p_retry_${item.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Retry transfer",
                                tint = ElectricBlue,
                            )
                        }
                    }
                    if (item.canCancel) {
                        IconButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("p2p_cancel_${item.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cancel,
                                contentDescription = "Cancel transfer",
                                tint = ErrorRed,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatEta(seconds: Long): String {
    if (seconds < 60L) return "${seconds}s"
    val mins = seconds / 60L
    val rem = seconds % 60L
    return if (mins < 60L) "${mins}m ${rem}s" else "${mins / 60L}h ${mins % 60L}m"
}

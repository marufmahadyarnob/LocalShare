package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.TransferDirection
import com.example.domain.model.TransferRecord
import com.example.domain.model.TransferStatus
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MidnightElevatedSurface
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen

@Composable
fun TransferProgressSection(
    transfers: List<TransferRecord>,
    onCancelTransfer: (String) -> Unit,
    onClearFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("transfers_section_card"),
        shape = RoundedCornerShape(20.dp),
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
                        imageVector = Icons.Rounded.SwapVert,
                        contentDescription = null,
                        tint = ElectricBlue,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Transfers",
                        style = MaterialTheme.typography.titleMedium,
                        color = PrimaryText,
                        modifier = Modifier.semantics { heading() },
                    )
                }

                if (transfers.any { it.status != TransferStatus.IN_PROGRESS }) {
                    TextButton(
                        onClick = onClearFinished,
                        modifier = Modifier.testTag("clear_transfers_button"),
                    ) {
                        Text("Clear", color = ElectricBlue)
                    }
                }
            }

            if (transfers.isEmpty()) {
                Text(
                    text = "No active transfers",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SecondaryText,
                )
            } else {
                transfers.take(4).forEach { record ->
                    TransferProgressCard(
                        transfer = record,
                        onCancel = { onCancelTransfer(record.id) },
                    )
                }
            }
        }
    }
}

@Composable
fun TransferProgressCard(
    transfer: TransferRecord,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("transfer_progress_card"),
        shape = RoundedCornerShape(16.dp),
        color = MidnightElevatedSurface,
        border = BorderStroke(1.dp, BorderSlate),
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
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (transfer.direction == TransferDirection.UPLOAD) {
                            Icons.Rounded.ArrowUpward
                        } else {
                            Icons.Rounded.ArrowDownward
                        },
                        contentDescription = transfer.direction.name,
                        tint = ElectricBlue,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = transfer.fileName,
                            style = MaterialTheme.typography.titleSmall,
                            color = PrimaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val speed = formatSpeed(transfer.speedBytesPerSec)
                        val subtitle = when (transfer.status) {
                            TransferStatus.IN_PROGRESS ->
                                "${formatBytes(transfer.bytesTransferred)} / ${formatBytes(transfer.totalBytes)}" +
                                    if (speed.isNotEmpty()) " • $speed" else ""
                            TransferStatus.COMPLETED -> "Completed • ${formatBytes(transfer.bytesTransferred)}"
                            TransferStatus.CANCELLED -> "Cancelled"
                            TransferStatus.FAILED -> transfer.errorMessage ?: "Failed"
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = SecondaryText,
                        )
                    }
                }

                AnimatedVisibility(visible = transfer.status == TransferStatus.IN_PROGRESS) {
                    IconButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("cancel_transfer_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cancel transfer",
                            tint = ErrorRed,
                        )
                    }
                }
            }

            val targetColor = when (transfer.status) {
                TransferStatus.COMPLETED -> SuccessGreen
                TransferStatus.FAILED, TransferStatus.CANCELLED -> ErrorRed
                TransferStatus.IN_PROGRESS -> ElectricBlue
            }
            val barColor by animateColorAsState(
                targetValue = targetColor,
                animationSpec = tween(220),
                label = "transfer_bar_color",
            )
            val animatedProgress by animateFloatAsState(
                targetValue = transfer.progressFraction.coerceIn(0f, 1f),
                animationSpec = tween(180),
                label = "transfer_progress_anim",
            )

            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = barColor,
                trackColor = MidnightSurface,
            )
        }
    }
}

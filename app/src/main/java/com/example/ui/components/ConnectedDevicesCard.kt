package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.domain.model.ClientSessionInfo
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightElevatedSurface
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen

@Composable
fun ConnectedDevicesCard(
    sessions: List<ClientSessionInfo>,
    isHotspot: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("connected_devices_card"),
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
                        imageVector = Icons.Rounded.Devices,
                        contentDescription = null,
                        tint = ElectricBlue,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Connected Devices",
                        style = MaterialTheme.typography.titleMedium,
                        color = PrimaryText,
                        modifier = Modifier.semantics { heading() },
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MidnightElevatedSurface,
                    border = BorderStroke(1.dp, BorderSlate),
                ) {
                    Text(
                        text = "${sessions.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (sessions.isNotEmpty()) SuccessGreen else SecondaryText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            if (sessions.isEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = SecondaryText.copy(alpha = 0.65f),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (isHotspot) {
                            "No connected browsers • Hotspot LAN ready"
                        } else {
                            "No connected browsers"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = SecondaryText,
                    )
                }
            } else {
                sessions.take(5).forEach { session ->
                    ConnectedDeviceRow(session = session)
                }
            }
        }
    }
}

@Composable
private fun ConnectedDeviceRow(session: ClientSessionInfo) {
    val deviceIcon = when {
        session.deviceHint.contains("Android", ignoreCase = true) ||
            session.deviceHint.contains("iOS", ignoreCase = true) -> Icons.Rounded.PhoneAndroid
        else -> Icons.Rounded.LaptopMac
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("connected_device_row"),
        shape = RoundedCornerShape(14.dp),
        color = MidnightElevatedSurface,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = deviceIcon,
                    contentDescription = null,
                    tint = ElectricBlue,
                    modifier = Modifier.size(18.dp),
                )
                Column {
                    Text(
                        text = session.deviceHint,
                        style = MaterialTheme.typography.titleSmall,
                        color = PrimaryText,
                    )
                    Text(
                        text = "${session.clientIp} • ${session.sessionIdMasked}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SecondaryText,
                    )
                }
            }
            Text(
                text = "${session.requestCount} req",
                style = MaterialTheme.typography.labelSmall,
                color = SuccessGreen,
            )
        }
    }
}

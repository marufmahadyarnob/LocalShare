package com.example.ui.components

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.ConnectionMode
import com.example.domain.model.HotspotRole
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightElevatedSurface
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen

@Composable
fun ConnectionModeSettingsCard(
    connectionMode: ConnectionMode,
    hotspotRole: HotspotRole,
    onSelectConnectionMode: (ConnectionMode) -> Unit,
    onSelectHotspotRole: (HotspotRole) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = if (connectionMode == ConnectionMode.HOTSPOT_P2P) SuccessGreen else ElectricBlue
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.34f)),
    ) {
        Column(
            modifier = Modifier
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.11f), Color.Transparent),
                            center = Offset(size.width * 0.15f, 0f),
                            radius = size.width * 0.72f,
                        ),
                    )
                }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = RoundedCornerShape(11.dp),
                    color = accent.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.32f)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (connectionMode == ConnectionMode.HOTSPOT_P2P) {
                                Icons.Rounded.WifiTethering
                            } else {
                                Icons.Rounded.Wifi
                            },
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Connection Mode",
                        style = MaterialTheme.typography.titleMedium,
                        color = PrimaryText,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = if (connectionMode == ConnectionMode.HOTSPOT_P2P) {
                            "Direct Android App-to-App over Mobile Hotspot"
                        } else {
                            "Same Wi-Fi browser sharing & real-time WebSocket Chat"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ConnectionModeTile(
                    selected = connectionMode == ConnectionMode.WIFI_BROWSER,
                    title = "Wi-Fi Mode",
                    caption = "Browser & Chat",
                    icon = Icons.Rounded.Wifi,
                    accent = ElectricBlue,
                    tag = "connection_mode_wifi_tile",
                    onClick = { onSelectConnectionMode(ConnectionMode.WIFI_BROWSER) },
                    modifier = Modifier.weight(1f),
                )
                ConnectionModeTile(
                    selected = connectionMode == ConnectionMode.HOTSPOT_P2P,
                    title = "Hotspot Mode",
                    caption = "Native App-to-App",
                    icon = Icons.Rounded.WifiTethering,
                    accent = SuccessGreen,
                    tag = "connection_mode_hotspot_tile",
                    onClick = { onSelectConnectionMode(ConnectionMode.HOTSPOT_P2P) },
                    modifier = Modifier.weight(1f),
                )
            }

            AnimatedVisibility(
                visible = connectionMode == ConnectionMode.HOTSPOT_P2P,
                enter = expandVertically(tween(220)) + fadeIn(tween(200)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(150)),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Default Hotspot Role",
                        style = MaterialTheme.typography.labelLarge,
                        color = PrimaryText,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = hotspotRole == HotspotRole.HOST,
                            onClick = { onSelectHotspotRole(HotspotRole.HOST) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("settings_hotspot_role_host"),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.CellTower,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            label = {
                                Text(
                                    text = "Host (Share)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MidnightBackground,
                                labelColor = SecondaryText,
                                iconColor = SecondaryText,
                                selectedContainerColor = SuccessGreen.copy(alpha = 0.16f),
                                selectedLabelColor = SuccessGreen,
                                selectedLeadingIconColor = SuccessGreen,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = hotspotRole == HotspotRole.HOST,
                                borderColor = BorderSlate,
                                selectedBorderColor = SuccessGreen,
                            ),
                        )
                        FilterChip(
                            selected = hotspotRole == HotspotRole.GUEST,
                            onClick = { onSelectHotspotRole(HotspotRole.GUEST) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("settings_hotspot_role_guest"),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.PhoneAndroid,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            label = {
                                Text(
                                    text = "Guest (Connect)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MidnightBackground,
                                labelColor = SecondaryText,
                                iconColor = SecondaryText,
                                selectedContainerColor = ElectricBlue.copy(alpha = 0.16f),
                                selectedLabelColor = ElectricBlue,
                                selectedLeadingIconColor = ElectricBlue,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = hotspotRole == HotspotRole.GUEST,
                                borderColor = BorderSlate,
                                selectedBorderColor = ElectricBlue,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionModeTile(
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
        label = "conn_tile_scale",
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.14f) else MidnightBackground,
        animationSpec = tween(200),
        label = "conn_tile_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accent else BorderSlate,
        animationSpec = tween(200),
        label = "conn_tile_border",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 1.5.dp else 1.dp,
        animationSpec = tween(180),
        label = "conn_tile_bw",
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
                indication = ripple(),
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

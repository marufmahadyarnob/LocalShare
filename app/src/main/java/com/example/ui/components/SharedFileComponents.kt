package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.FileOrigin
import com.example.domain.model.SharedFileItem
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
fun SharedFileCard(
    item: SharedFileItem,
    isMarked: Boolean,
    inSelectionMode: Boolean,
    cardTag: String,
    onCardClick: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onToggleMark: () -> Unit,
    onRename: () -> Unit,
    onSave: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isReceived = item.origin == FileOrigin.CLIENT_UPLOADED
    val baseTint = if (isReceived) SuccessGreen else ElectricBlue

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "file_card_scale",
    )
    val cardColor by animateColorAsState(
        targetValue = if (isMarked) MidnightElevatedSurface else MidnightSurface,
        animationSpec = tween(180),
        label = "file_card_color",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isMarked -> ElectricBlue
            item.isPinned -> ElectricBlue.copy(alpha = 0.55f)
            else -> BorderSlate
        },
        animationSpec = tween(180),
        label = "file_card_border",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isMarked) 1.5.dp else 1.dp,
        animationSpec = tween(160),
        label = "file_card_border_width",
    )
    val iconContainerColor by animateColorAsState(
        targetValue = if (isMarked) ElectricBlue.copy(alpha = 0.22f) else baseTint.copy(alpha = 0.14f),
        animationSpec = tween(180),
        label = "file_icon_bg",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onCardClick,
            )
            .testTag(cardTag),
        shape = RoundedCornerShape(18.dp),
        color = cardColor,
        border = BorderStroke(
            width = borderWidth,
            color = borderColor,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(12.dp),
                color = iconContainerColor,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    val badgeMode = when {
                        isMarked -> 2
                        inSelectionMode -> 1
                        else -> 0
                    }
                    AnimatedContent(
                        targetState = badgeMode,
                        transitionSpec = {
                            (scaleIn(initialScale = 0.78f, animationSpec = tween(160)) + fadeIn(tween(160))) togetherWith
                                (scaleOut(targetScale = 0.78f, animationSpec = tween(120)) + fadeOut(tween(120)))
                        },
                        label = "file_badge_anim",
                    ) { mode ->
                        Icon(
                            imageVector = when (mode) {
                                2 -> Icons.Rounded.CheckCircle
                                1 -> Icons.Rounded.RadioButtonUnchecked
                                else -> fileIconForMime(item.mimeType)
                            },
                            contentDescription = if (mode == 2) "Marked" else null,
                            tint = if (mode == 2) ElectricBlue else baseTint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (item.isPinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "Pinned",
                            tint = ElectricBlue,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = PrimaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val originTag = if (isReceived) "Received" else "Sent"
                val subtitle = buildString {
                    append(formatBytes(item.sizeBytes))
                    append(" • ")
                    append(originTag)
                    if (item.isArchived) append(" • Archived")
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
                onClick = onShare,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("share_file_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = "Share file",
                    tint = ElectricBlue,
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("delete_file_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete file",
                    tint = SecondaryText,
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("more_file_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More options",
                        tint = PrimaryText,
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(MidnightElevatedSurface),
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (isMarked) "Unmark" else "Mark",
                                color = PrimaryText,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isMarked) Icons.Rounded.CheckCircle else Icons.Rounded.CheckCircleOutline,
                                contentDescription = null,
                                tint = ElectricBlue,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleMark()
                        },
                        modifier = Modifier.testTag("menu_mark_file"),
                    )

                    if (!item.isArchived) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (item.isPinned) "Unpin" else "Pin",
                                    color = PrimaryText,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (item.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                                    contentDescription = null,
                                    tint = if (item.isPinned) ElectricBlue else SecondaryText,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onTogglePin()
                            },
                            modifier = Modifier.testTag("menu_pin_file"),
                        )
                    }

                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (item.isArchived) "Unarchive" else "Archive",
                                color = PrimaryText,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (item.isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                contentDescription = null,
                                tint = if (item.isArchived) WarningAmber else SecondaryText,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleArchive()
                        },
                        modifier = Modifier.testTag("menu_archive_file"),
                    )

                    DropdownMenuItem(
                        text = { Text(text = "Rename", color = PrimaryText) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                tint = SecondaryText,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                        modifier = Modifier.testTag("menu_rename_file"),
                    )

                    if (onSave != null) {
                        DropdownMenuItem(
                            text = { Text(text = "Save to device", color = PrimaryText) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    tint = SuccessGreen,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onSave()
                            },
                            modifier = Modifier.testTag("menu_save_file"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RenameFileDialog(
    item: SharedFileItem,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var input by remember(item.id) { mutableStateOf(item.displayName) }
    val trimmed = input.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightSurface,
        titleContentColor = PrimaryText,
        textContentColor = SecondaryText,
        title = { Text("Rename file") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { if (it.length <= 160) input = it },
                singleLine = true,
                label = { Text("File name") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename_file_input"),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricBlue,
                    unfocusedBorderColor = BorderSlate,
                    focusedTextColor = PrimaryText,
                    unfocusedTextColor = PrimaryText,
                ),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(trimmed) },
                enabled = trimmed.isNotEmpty() && trimmed != item.displayName,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricBlue,
                    contentColor = MidnightBackground,
                ),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SecondaryText)
            }
        },
    )
}

@Composable
fun DeleteMarkedFilesDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightSurface,
        titleContentColor = PrimaryText,
        textContentColor = SecondaryText,
        title = { Text("Delete $count marked ${if (count == 1) "file" else "files"}?") },
        text = { Text("The selected files will be permanently removed from LocalShare.") },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ErrorRed,
                    contentColor = MidnightElevatedSurface,
                ),
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SecondaryText)
            }
        },
    )
}

private fun fileIconForMime(mimeType: String): ImageVector {
    return when {
        mimeType.startsWith("image/") -> Icons.Rounded.Image
        mimeType.startsWith("video/") -> Icons.Rounded.VideoFile
        mimeType.startsWith("audio/") -> Icons.Rounded.AudioFile
        mimeType.startsWith("text/") || mimeType == "application/pdf" || mimeType.contains("json") ->
            Icons.Rounded.Description
        else -> Icons.Rounded.InsertDriveFile
    }
}

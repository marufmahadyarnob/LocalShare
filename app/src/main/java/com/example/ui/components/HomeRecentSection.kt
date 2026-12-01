package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.FileOrigin
import com.example.domain.model.PendingUploadItem
import com.example.domain.model.SharedFileItem
import com.example.domain.model.SharedTextItem
import com.example.domain.model.TextSender
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MidnightElevatedSurface
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber

private enum class HomeRecentFilter {
    ALL,
    RECEIVED,
    SENT,
    TEXT,
}

private sealed interface RecentEntry {
    val sortTimeMs: Long
    val sortPinned: Boolean

    data class FileEntry(val item: SharedFileItem) : RecentEntry {
        override val sortTimeMs: Long get() = item.addedAtMs
        override val sortPinned: Boolean get() = item.isPinned
    }

    data class TextEntry(val item: SharedTextItem) : RecentEntry {
        override val sortTimeMs: Long get() = item.createdAtMs
        override val sortPinned: Boolean get() = item.isPinned
    }
}

@Composable
fun HomeRecentSection(
    files: List<SharedFileItem>,
    texts: List<SharedTextItem>,
    pendingUploads: List<PendingUploadItem>,
    onOpenFile: (SharedFileItem) -> Unit,
    onShareFile: (SharedFileItem) -> Unit,
    onShareMarkedFiles: (List<SharedFileItem>) -> Unit,
    onExportFile: (SharedFileItem, Uri) -> Unit,
    onExportAllFiles: (Uri) -> Unit,
    onDeleteAllFiles: () -> Unit,
    onDeleteMarkedFiles: (Set<String>) -> Unit,
    onTogglePinFile: (String) -> Unit,
    onToggleArchiveFile: (String) -> Unit,
    onRenameFile: (String, String) -> Unit,
    onDeleteFile: (String) -> Unit,
    onApprovePending: (String) -> Unit,
    onRejectPending: (String) -> Unit,
    onTogglePinText: (String) -> Unit,
    onToggleArchiveText: (String) -> Unit,
    onDeleteText: (String) -> Unit,
    onTextCopied: () -> Unit,
    onOpenAllReceive: () -> Unit,
) {
    var filter by remember { mutableStateOf(HomeRecentFilter.ALL) }
    var pendingExportItem by remember { mutableStateOf<SharedFileItem?>(null) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }
    var showDeleteMarkedConfirm by remember { mutableStateOf(false) }
    var renamingFile by remember { mutableStateOf<SharedFileItem?>(null) }
    var markedFileIds by remember { mutableStateOf(emptySet<String>()) }
    val clipboardManager = LocalClipboardManager.current

    LaunchedEffect(files) {
        val validIds = files.mapTo(HashSet()) { it.id }
        val pruned = markedFileIds.filterTo(HashSet()) { it in validIds }
        if (pruned.size != markedFileIds.size) {
            markedFileIds = pruned
        }
    }

    BackHandler(enabled = markedFileIds.isNotEmpty()) {
        markedFileIds = emptySet()
    }

    fun toggleMark(id: String) {
        markedFileIds = if (id in markedFileIds) markedFileIds - id else markedFileIds + id
    }

    val saveFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
        onResult = { uri ->
            val target = pendingExportItem
            pendingExportItem = null
            if (uri != null && target != null) {
                onExportFile(target, uri)
            }
        },
    )

    val saveAllTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { uri ->
            if (uri != null) {
                onExportAllFiles(uri)
            }
        },
    )

    val activeFiles = remember(files) { files.filter { !it.isArchived } }
    val activeTexts = remember(texts) { texts.filter { !it.isArchived } }
    val hasDeletableFiles = remember(activeFiles) { activeFiles.any { !it.isPinned } }

    val entries = remember(activeFiles, activeTexts, filter) {
        val list: List<RecentEntry> = when (filter) {
            HomeRecentFilter.ALL ->
                activeFiles.map { RecentEntry.FileEntry(it) } +
                    activeTexts.map { RecentEntry.TextEntry(it) }
            HomeRecentFilter.RECEIVED ->
                activeFiles.filter { it.origin == FileOrigin.CLIENT_UPLOADED }
                    .map { RecentEntry.FileEntry(it) }
            HomeRecentFilter.SENT ->
                activeFiles.filter { it.origin == FileOrigin.HOST_SHARED }
                    .map { RecentEntry.FileEntry(it) }
            HomeRecentFilter.TEXT ->
                activeTexts.map { RecentEntry.TextEntry(it) }
        }
        list.sortedWith(
            compareByDescending<RecentEntry> { it.sortPinned }
                .thenByDescending { it.sortTimeMs }
        ).take(20)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("home_recent_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AnimatedVisibility(
            visible = pendingUploads.isNotEmpty(),
            enter = expandVertically(tween(200)) + fadeIn(tween(200)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(160)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Pending Approval (${pendingUploads.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = WarningAmber,
                    modifier = Modifier.semantics { heading() },
                )
                pendingUploads.forEach { pending ->
                    HomePendingUploadCard(
                        item = pending,
                        onApprove = { onApprovePending(pending.id) },
                        onReject = { onRejectPending(pending.id) },
                    )
                }
            }
        }

        AnimatedContent(
            targetState = markedFileIds.isNotEmpty(),
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "home_recent_header_mode",
        ) { inSelection ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (inSelection) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            onClick = { markedFileIds = emptySet() },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("home_clear_marks_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear selection",
                                tint = PrimaryText,
                            )
                        }
                        Text(
                            text = "${markedFileIds.size} marked",
                            style = MaterialTheme.typography.titleMedium,
                            color = ElectricBlue,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val selected = activeFiles.filter { it.id in markedFileIds }
                                onShareMarkedFiles(selected)
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("home_share_marked_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Share marked files",
                                tint = ElectricBlue,
                            )
                        }
                        IconButton(
                            onClick = { showDeleteMarkedConfirm = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("home_delete_marked_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete marked files",
                                tint = ErrorRed,
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Recent",
                        style = MaterialTheme.typography.titleMedium,
                        color = PrimaryText,
                        modifier = Modifier.semantics { heading() },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { saveAllTreeLauncher.launch(null) },
                            enabled = activeFiles.isNotEmpty(),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("home_download_all_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DownloadForOffline,
                                contentDescription = "Download all files",
                                tint = if (activeFiles.isNotEmpty()) SuccessGreen else SecondaryText.copy(alpha = 0.4f),
                            )
                        }
                        IconButton(
                            onClick = { showDeleteAllConfirm = true },
                            enabled = hasDeletableFiles,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("home_delete_all_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Delete all unpinned files",
                                tint = if (hasDeletableFiles) ErrorRed else SecondaryText.copy(alpha = 0.4f),
                            )
                        }
                        TextButton(
                            onClick = onOpenAllReceive,
                            modifier = Modifier.testTag("home_recent_view_all_button"),
                        ) {
                            Text("View all", color = ElectricBlue)
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RecentFilterChip(
                selected = filter == HomeRecentFilter.ALL,
                label = "All (${activeFiles.size + activeTexts.size})",
                onClick = { filter = HomeRecentFilter.ALL },
            )
            RecentFilterChip(
                selected = filter == HomeRecentFilter.RECEIVED,
                label = "Received (${activeFiles.count { it.origin == FileOrigin.CLIENT_UPLOADED }})",
                onClick = { filter = HomeRecentFilter.RECEIVED },
            )
            RecentFilterChip(
                selected = filter == HomeRecentFilter.SENT,
                label = "Sent (${activeFiles.count { it.origin == FileOrigin.HOST_SHARED }})",
                onClick = { filter = HomeRecentFilter.SENT },
            )
            RecentFilterChip(
                selected = filter == HomeRecentFilter.TEXT,
                label = "Text (${activeTexts.size})",
                onClick = { filter = HomeRecentFilter.TEXT },
            )
        }

        if (entries.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Rounded.FolderOpen,
                title = "No recent files or text",
            )
        } else {
            entries.forEach { entry ->
                when (entry) {
                    is RecentEntry.FileEntry -> {
                        val fileItem = entry.item
                        SharedFileCard(
                            item = fileItem,
                            isMarked = fileItem.id in markedFileIds,
                            inSelectionMode = markedFileIds.isNotEmpty(),
                            cardTag = "home_recent_file_card",
                            onCardClick = {
                                if (markedFileIds.isNotEmpty()) {
                                    toggleMark(fileItem.id)
                                } else {
                                    onOpenFile(fileItem)
                                }
                            },
                            onShare = { onShareFile(fileItem) },
                            onDelete = { onDeleteFile(fileItem.id) },
                            onTogglePin = { onTogglePinFile(fileItem.id) },
                            onToggleArchive = { onToggleArchiveFile(fileItem.id) },
                            onToggleMark = { toggleMark(fileItem.id) },
                            onRename = { renamingFile = fileItem },
                            onSave = if (fileItem.origin == FileOrigin.CLIENT_UPLOADED) {
                                {
                                    pendingExportItem = fileItem
                                    saveFileLauncher.launch(fileItem.displayName)
                                }
                            } else null,
                        )
                    }
                    is RecentEntry.TextEntry -> {
                        HomeRecentTextCard(
                            item = entry.item,
                            onCopy = {
                                clipboardManager.setText(AnnotatedString(entry.item.content))
                                onTextCopied()
                            },
                            onTogglePin = { onTogglePinText(entry.item.id) },
                            onToggleArchive = { onToggleArchiveText(entry.item.id) },
                            onDelete = { onDeleteText(entry.item.id) },
                        )
                    }
                }
            }
        }
    }

    if (showDeleteAllConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAllConfirm = false },
            containerColor = MidnightSurface,
            titleContentColor = PrimaryText,
            textContentColor = SecondaryText,
            title = { Text("Delete all files?") },
            text = { Text("Unpinned and unarchived files will be deleted. Pinned and archived files will be kept.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllConfirm = false
                        onDeleteAllFiles()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ErrorRed,
                        contentColor = MidnightElevatedSurface,
                    ),
                ) {
                    Text("Delete All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllConfirm = false }) {
                    Text("Cancel", color = SecondaryText)
                }
            },
        )
    }
    if (showDeleteMarkedConfirm && markedFileIds.isNotEmpty()) {
        DeleteMarkedFilesDialog(
            count = markedFileIds.size,
            onDismiss = { showDeleteMarkedConfirm = false },
            onConfirm = {
                val ids = markedFileIds
                showDeleteMarkedConfirm = false
                markedFileIds = emptySet()
                onDeleteMarkedFiles(ids)
            },
        )
    }

    val renameTarget = renamingFile
    if (renameTarget != null) {
        RenameFileDialog(
            item = renameTarget,
            onDismiss = { renamingFile = null },
            onConfirm = { newName ->
                renamingFile = null
                onRenameFile(renameTarget.id, newName)
            },
        )
    }
}

@Composable
private fun RecentFilterChip(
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
            containerColor = MidnightSurface,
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
private fun HomeRecentTextCard(
    item: SharedTextItem,
    onCopy: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    val isClient = item.sender == TextSender.CLIENT
    val accent = if (isClient) SuccessGreen else ElectricBlue
    val borderColor by animateColorAsState(
        targetValue = if (item.isPinned) ElectricBlue.copy(alpha = 0.55f) else BorderSlate,
        animationSpec = tween(180),
        label = "recent_text_border",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_recent_text_card"),
        shape = RoundedCornerShape(18.dp),
        color = MidnightSurface,
        border = BorderStroke(
            width = 1.dp,
            color = borderColor,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.14f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Chat,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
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
                        text = item.content.replace('\n', ' '),
                        style = MaterialTheme.typography.titleSmall,
                        color = PrimaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "${if (isClient) "Received text" else "Sent text"} • ${item.senderLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = onCopy,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy text",
                    tint = ElectricBlue,
                )
            }

            IconButton(
                onClick = onTogglePin,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = if (item.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                    contentDescription = if (item.isPinned) "Unpin text" else "Pin text",
                    tint = if (item.isPinned) ElectricBlue else SecondaryText,
                )
            }

            IconButton(
                onClick = onToggleArchive,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Archive,
                    contentDescription = "Archive text",
                    tint = SecondaryText,
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete text",
                    tint = SecondaryText,
                )
            }
        }
    }
}

@Composable
private fun HomePendingUploadCard(
    item: PendingUploadItem,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_pending_upload_card"),
        shape = RoundedCornerShape(18.dp),
        color = MidnightElevatedSurface,
        border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(12.dp),
                color = WarningAmber.copy(alpha = 0.14f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.HourglassTop,
                        contentDescription = null,
                        tint = WarningAmber,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = PrimaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${formatBytes(item.sizeBytes)} • ${item.clientIp}",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText,
                )
            }

            IconButton(
                onClick = onReject,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Decline upload",
                    tint = ErrorRed,
                )
            }

            IconButton(
                onClick = onApprove,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Approve upload",
                    tint = SuccessGreen,
                )
            }
        }
    }
}

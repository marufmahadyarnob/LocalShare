package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.FileOrigin
import com.example.domain.model.PendingUploadItem
import com.example.domain.model.SharedFileItem
import com.example.domain.model.TransferRecord
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.TransferProgressCard
import com.example.ui.components.formatBytes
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

enum class FilesFilter {
    ALL,
    HOST,
    RECEIVED,
    PINNED,
    ARCHIVED,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    files: List<SharedFileItem>,
    pendingUploads: List<PendingUploadItem> = emptyList(),
    transfers: List<TransferRecord>,
    initialFilter: FilesFilter,
    screenTitle: String = "Send",
    onAddFiles: (List<Uri>) -> Unit,
    onOpenFile: (SharedFileItem) -> Unit = {},
    onExportFile: (SharedFileItem, Uri) -> Unit,
    onExportAllFiles: (Uri, FileOrigin?) -> Unit = { _, _ -> },
    onDeleteAllFiles: (FileOrigin?) -> Unit = {},
    onTogglePinFile: (String) -> Unit = {},
    onToggleArchiveFile: (String) -> Unit = {},
    onDeleteFile: (String) -> Unit,
    onApprovePending: (String) -> Unit = {},
    onRejectPending: (String) -> Unit = {},
    onOpenTextShare: (() -> Unit)? = null,
    onCancelTransfer: (String) -> Unit,
    onClearTransfers: () -> Unit,
    onBack: () -> Unit,
) {
    var filter by remember(initialFilter) { mutableStateOf(initialFilter) }
    var searchQuery by remember { mutableStateOf("") }
    var pendingExportItem by remember { mutableStateOf<SharedFileItem?>(null) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }

    val safDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris -> if (uris.isNotEmpty()) onAddFiles(uris) },
    )

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
        onResult = { uris -> if (uris.isNotEmpty()) onAddFiles(uris) },
    )

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
        onResult = { uri ->
            val target = pendingExportItem
            pendingExportItem = null
            if (uri != null && target != null) {
                onExportFile(target, uri)
            }
        },
    )

    val bulkOriginFilter = when (filter) {
        FilesFilter.HOST -> FileOrigin.HOST_SHARED
        FilesFilter.RECEIVED -> FileOrigin.CLIENT_UPLOADED
        else -> null
    }

    val saveAllTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { uri ->
            if (uri != null) {
                onExportAllFiles(uri, bulkOriginFilter)
            }
        },
    )

    val filteredFiles = remember(files, filter, searchQuery) {
        files.filter { item ->
            val matchesFilter = when (filter) {
                FilesFilter.ALL -> !item.isArchived
                FilesFilter.HOST -> item.origin == FileOrigin.HOST_SHARED && !item.isArchived
                FilesFilter.RECEIVED -> item.origin == FileOrigin.CLIENT_UPLOADED && !item.isArchived
                FilesFilter.PINNED -> item.isPinned && !item.isArchived
                FilesFilter.ARCHIVED -> item.isArchived
            }
            val matchesSearch = searchQuery.isBlank() ||
                item.displayName.contains(searchQuery.trim(), ignoreCase = true)
            matchesFilter && matchesSearch
        }
    }

    Scaffold(
        containerColor = MidnightBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = screenTitle,
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("files_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
                    }
                },
                actions = {
                    val scopeFiles = remember(files, bulkOriginFilter) {
                        files.filter { item ->
                            !item.isArchived && (bulkOriginFilter == null || item.origin == bulkOriginFilter)
                        }
                    }
                    val hasExportable = scopeFiles.isNotEmpty()
                    val hasDeletable = scopeFiles.any { !it.isPinned }

                    IconButton(
                        onClick = { saveAllTreeLauncher.launch(null) },
                        enabled = hasExportable,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("files_download_all_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadForOffline,
                            contentDescription = "Download all files",
                            tint = if (hasExportable) SuccessGreen else SecondaryText.copy(alpha = 0.4f),
                        )
                    }
                    IconButton(
                        onClick = { showDeleteAllConfirm = true },
                        enabled = hasDeletable,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("files_delete_all_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Delete all unpinned files",
                            tint = if (hasDeletable) ErrorRed else SecondaryText.copy(alpha = 0.4f),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MidnightBackground,
                    titleContentColor = PrimaryText,
                    navigationIconContentColor = PrimaryText,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { safDocumentLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("files_pick_documents_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricBlue,
                                contentColor = MidnightBackground,
                            ),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Files")
                        }

                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("files_pick_media_button"),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Media")
                        }

                        if (onOpenTextShare != null) {
                            OutlinedButton(
                                onClick = onOpenTextShare,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("share_text_button"),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, BorderSlate),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("Text")
                            }
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("files_search_input"),
                        placeholder = { Text("Search files", color = SecondaryText) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = SecondaryText)
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricBlue,
                            unfocusedBorderColor = BorderSlate,
                            focusedContainerColor = MidnightSurface,
                            unfocusedContainerColor = MidnightSurface,
                            focusedTextColor = PrimaryText,
                            unfocusedTextColor = PrimaryText,
                        ),
                    )
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChipItem(
                            selected = filter == FilesFilter.HOST,
                            label = "Shared",
                            tag = "filter_host_chip",
                            onClick = { filter = FilesFilter.HOST },
                        )
                        FilterChipItem(
                            selected = filter == FilesFilter.PINNED,
                            label = "Pinned",
                            tag = "filter_pinned_chip",
                            onClick = { filter = FilesFilter.PINNED },
                        )
                        FilterChipItem(
                            selected = filter == FilesFilter.ARCHIVED,
                            label = "Archived",
                            tag = "filter_archived_chip",
                            onClick = { filter = FilesFilter.ARCHIVED },
                        )
                        FilterChipItem(
                            selected = filter == FilesFilter.ALL,
                            label = "All",
                            tag = "filter_all_chip",
                            onClick = { filter = FilesFilter.ALL },
                        )
                    }
                }

                if (pendingUploads.isNotEmpty()) {
                    item {
                        Text(
                            text = "Pending Approval (${pendingUploads.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = WarningAmber,
                        )
                    }

                    items(pendingUploads, key = { it.id }) { pending ->
                        PendingApprovalCard(
                            item = pending,
                            onApprove = { onApprovePending(pending.id) },
                            onReject = { onRejectPending(pending.id) },
                        )
                    }
                }

                if (transfers.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Transfers",
                                style = MaterialTheme.typography.titleMedium,
                                color = PrimaryText,
                            )
                            TextButton(onClick = onClearTransfers) {
                                Text("Clear finished", color = ElectricBlue)
                            }
                        }
                    }

                    items(transfers, key = { it.id }) { transfer ->
                        TransferProgressCard(
                            transfer = transfer,
                            onCancel = { onCancelTransfer(transfer.id) },
                        )
                    }
                }

                if (filteredFiles.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.FolderOpen,
                            title = "No files here yet",
                        )
                    }
                } else {
                    items(filteredFiles, key = { it.id }) { item ->
                        FileRowCard(
                            item = item,
                            onOpen = { onOpenFile(item) },
                            onSave = {
                                pendingExportItem = item
                                createDocumentLauncher.launch(item.displayName)
                            },
                            onTogglePin = { onTogglePinFile(item.id) },
                            onToggleArchive = { onToggleArchiveFile(item.id) },
                            onDelete = { onDeleteFile(item.id) },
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
                        onDeleteAllFiles(bulkOriginFilter)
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
}

@Composable
private fun FilterChipItem(
    selected: Boolean,
    label: String,
    tag: String,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = Modifier.testTag(tag),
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
private fun FileRowCard(
    item: SharedFileItem,
    onOpen: () -> Unit,
    onSave: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .testTag("file_item_card"),
        shape = RoundedCornerShape(18.dp),
        color = MidnightSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isPinned) ElectricBlue.copy(alpha = 0.55f) else BorderSlate,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                modifier = Modifier.size(42.dp),
                shape = RoundedCornerShape(14.dp),
                color = ElectricBlue.copy(alpha = 0.14f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = iconForMime(item.mimeType),
                        contentDescription = null,
                        tint = ElectricBlue,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (item.isPinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "Pinned",
                            tint = ElectricBlue,
                            modifier = Modifier.size(14.dp),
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
                val originTag = if (item.origin == FileOrigin.HOST_SHARED) "Shared" else "Received"
                Text(
                    text = "${formatBytes(item.sizeBytes)} • $originTag" + if (item.isArchived) " • Archived" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText,
                )
            }

            if (!item.isArchived) {
                IconButton(
                    onClick = onTogglePin,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("pin_file_button"),
                ) {
                    Icon(
                        imageVector = if (item.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                        contentDescription = if (item.isPinned) "Unpin" else "Pin",
                        tint = if (item.isPinned) ElectricBlue else SecondaryText,
                    )
                }
            }

            IconButton(
                onClick = onToggleArchive,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("archive_file_button"),
            ) {
                Icon(
                    imageVector = if (item.isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                    contentDescription = if (item.isArchived) "Unarchive" else "Archive",
                    tint = if (item.isArchived) WarningAmber else SecondaryText,
                )
            }

            if (item.origin == FileOrigin.CLIENT_UPLOADED) {
                IconButton(
                    onClick = onSave,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("save_received_file_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Save to device",
                        tint = ElectricBlue,
                    )
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("delete_file_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Remove file",
                    tint = SecondaryText,
                )
            }
        }
    }
}

@Composable
private fun PendingApprovalCard(
    item: PendingUploadItem,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pending_upload_card"),
        shape = RoundedCornerShape(18.dp),
        color = MidnightElevatedSurface,
        border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                modifier = Modifier.size(42.dp),
                shape = RoundedCornerShape(14.dp),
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
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("reject_pending_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Decline upload",
                    tint = ErrorRed,
                )
            }

            IconButton(
                onClick = onApprove,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("approve_pending_button"),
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

private fun iconForMime(mimeType: String): ImageVector {
    return when {
        mimeType.startsWith("image/") -> Icons.Rounded.Image
        mimeType.startsWith("video/") -> Icons.Rounded.VideoFile
        mimeType.startsWith("audio/") -> Icons.Rounded.AudioFile
        mimeType.startsWith("text/") || mimeType == "application/pdf" || mimeType.contains("json") ->
            Icons.Rounded.Description
        else -> Icons.Rounded.InsertDriveFile
    }
}

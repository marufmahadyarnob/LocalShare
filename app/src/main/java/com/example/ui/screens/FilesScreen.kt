package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.FileOrigin
import com.example.domain.model.PendingUploadItem
import com.example.domain.model.SharedFileItem
import com.example.domain.model.TransferRecord
import com.example.ui.components.DeleteMarkedFilesDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.RenameFileDialog
import com.example.ui.components.SharedFileCard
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
    onShareFile: (SharedFileItem) -> Unit = {},
    onShareMarkedFiles: (List<SharedFileItem>) -> Unit = {},
    onExportFile: (SharedFileItem, Uri) -> Unit,
    onExportAllFiles: (Uri, FileOrigin?) -> Unit = { _, _ -> },
    onDeleteAllFiles: (FileOrigin?) -> Unit = {},
    onDeleteMarkedFiles: (Set<String>) -> Unit = {},
    onTogglePinFile: (String) -> Unit = {},
    onToggleArchiveFile: (String) -> Unit = {},
    onRenameFile: (String, String) -> Unit = { _, _ -> },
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
    var showDeleteMarkedConfirm by remember { mutableStateOf(false) }
    var renamingFile by remember { mutableStateOf<SharedFileItem?>(null) }
    var markedFileIds by remember { mutableStateOf(emptySet<String>()) }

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
                        text = if (markedFileIds.isNotEmpty()) "${markedFileIds.size} marked" else screenTitle,
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    if (markedFileIds.isNotEmpty()) {
                        IconButton(
                            onClick = { markedFileIds = emptySet() },
                            modifier = Modifier.testTag("files_clear_marks_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear selection",
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("files_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                            )
                        }
                    }
                },
                actions = {
                    if (markedFileIds.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                val selected = files.filter { it.id in markedFileIds }
                                onShareMarkedFiles(selected)
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("files_share_marked_button"),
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
                                .testTag("files_delete_marked_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete marked files",
                                tint = ErrorRed,
                            )
                        }
                    } else {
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
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = PrimaryText,
                    navigationIconContentColor = PrimaryText,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(ElectricBlue.copy(alpha = 0.09f), Color.Transparent),
                            center = Offset(size.width * 0.85f, 0f),
                            radius = size.width * 0.8f,
                        ),
                    )
                }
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
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MidnightSurface,
                                contentColor = PrimaryText,
                            ),
                            border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.42f)),
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(18.dp))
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
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = MidnightSurface,
                                    contentColor = PrimaryText,
                                ),
                                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.42f)),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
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
                            modifier = Modifier.animateItem(),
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
                        SharedFileCard(
                            item = item,
                            isMarked = item.id in markedFileIds,
                            inSelectionMode = markedFileIds.isNotEmpty(),
                            cardTag = "file_item_card",
                            modifier = Modifier.animateItem(),
                            onCardClick = {
                                if (markedFileIds.isNotEmpty()) {
                                    toggleMark(item.id)
                                } else {
                                    onOpenFile(item)
                                }
                            },
                            onShare = { onShareFile(item) },
                            onDelete = { onDeleteFile(item.id) },
                            onTogglePin = { onTogglePinFile(item.id) },
                            onToggleArchive = { onToggleArchiveFile(item.id) },
                            onToggleMark = { toggleMark(item.id) },
                            onRename = { renamingFile = item },
                            onSave = if (item.origin == FileOrigin.CLIENT_UPLOADED) {
                                {
                                    pendingExportItem = item
                                    createDocumentLauncher.launch(item.displayName)
                                }
                            } else null,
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

package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.FileOrigin
import com.example.domain.model.PendingUploadItem
import com.example.domain.model.SharedFileItem
import com.example.domain.model.SharedTextItem
import com.example.domain.model.TextSender
import com.example.domain.model.TransferRecord
import com.example.storage.TextShareRepository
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

enum class ReceiveSection {
    FILES,
    TEXT,
}

enum class ReceiveBucket {
    INBOX,
    PINNED,
    ARCHIVED,
    ALL,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiveScreen(
    files: List<SharedFileItem>,
    texts: List<SharedTextItem>,
    pendingUploads: List<PendingUploadItem>,
    transfers: List<TransferRecord>,
    onOpenFile: (SharedFileItem) -> Unit = {},
    onExportFile: (SharedFileItem, Uri) -> Unit,
    onExportAllFiles: (Uri, FileOrigin?) -> Unit = { _, _ -> },
    onDeleteAllFiles: (FileOrigin?) -> Unit = {},
    onTogglePinFile: (String) -> Unit,
    onToggleArchiveFile: (String) -> Unit,
    onDeleteFile: (String) -> Unit,
    onApprovePending: (String) -> Unit,
    onRejectPending: (String) -> Unit,
    onSendText: (String) -> Unit,
    onTogglePinText: (String) -> Unit,
    onToggleArchiveText: (String) -> Unit,
    onDeleteText: (String) -> Unit,
    onExportText: (SharedTextItem, Uri) -> Unit,
    onCopiedToast: () -> Unit,
    onCancelTransfer: (String) -> Unit,
    onClearTransfers: () -> Unit,
    onBack: () -> Unit,
) {
    var activeSection by remember { mutableStateOf(ReceiveSection.FILES) }
    var fileBucket by remember { mutableStateOf(ReceiveBucket.INBOX) }
    var textBucket by remember { mutableStateOf(ReceiveBucket.INBOX) }
    var searchQuery by remember { mutableStateOf("") }
    var draftText by remember { mutableStateOf("") }
    var pendingExportFile by remember { mutableStateOf<SharedFileItem?>(null) }
    var pendingExportText by remember { mutableStateOf<SharedTextItem?>(null) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }

    val clipboardManager = LocalClipboardManager.current

    val saveFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
        onResult = { uri ->
            val target = pendingExportFile
            pendingExportFile = null
            if (uri != null && target != null) {
                onExportFile(target, uri)
            }
        },
    )

    val saveTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
        onResult = { uri ->
            val target = pendingExportText
            pendingExportText = null
            if (uri != null && target != null) {
                onExportText(target, uri)
            }
        },
    )

    val bulkOriginFilter = if (fileBucket == ReceiveBucket.ALL) null else FileOrigin.CLIENT_UPLOADED

    val saveAllTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { uri ->
            if (uri != null) {
                onExportAllFiles(uri, bulkOriginFilter)
            }
        },
    )

    val receivedFiles = remember(files) {
        files.filter { it.origin == FileOrigin.CLIENT_UPLOADED }
    }
    val activeReceivedCount = remember(receivedFiles) {
        receivedFiles.count { !it.isArchived }
    }
    val pinnedFileCount = remember(files) {
        files.count { it.isPinned && !it.isArchived }
    }
    val archivedFileCount = remember(files) {
        files.count { it.isArchived }
    }

    val filteredFiles = remember(files, receivedFiles, fileBucket, searchQuery) {
        val base = when (fileBucket) {
            ReceiveBucket.INBOX -> receivedFiles.filter { !it.isArchived }
            ReceiveBucket.PINNED -> files.filter { it.isPinned && !it.isArchived }
            ReceiveBucket.ARCHIVED -> files.filter { it.isArchived }
            ReceiveBucket.ALL -> files.filter { !it.isArchived }
        }
        val needle = searchQuery.trim()
        if (needle.isEmpty()) base else base.filter { it.displayName.contains(needle, ignoreCase = true) }
    }

    val activeTextCount = remember(texts) { texts.count { !it.isArchived } }
    val pinnedTextCount = remember(texts) { texts.count { it.isPinned && !it.isArchived } }
    val archivedTextCount = remember(texts) { texts.count { it.isArchived } }

    val filteredTexts = remember(texts, textBucket, searchQuery) {
        val base = when (textBucket) {
            ReceiveBucket.INBOX, ReceiveBucket.ALL -> texts.filter { !it.isArchived }
            ReceiveBucket.PINNED -> texts.filter { it.isPinned && !it.isArchived }
            ReceiveBucket.ARCHIVED -> texts.filter { it.isArchived }
        }
        val needle = searchQuery.trim()
        if (needle.isEmpty()) base else base.filter { it.content.contains(needle, ignoreCase = true) }
    }

    Scaffold(
        containerColor = MidnightBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Receive",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("receive_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
                    }
                },
                actions = {
                    if (activeSection == ReceiveSection.FILES) {
                        val scopeFiles = remember(files, receivedFiles, fileBucket) {
                            if (fileBucket == ReceiveBucket.ALL) {
                                files.filter { !it.isArchived }
                            } else {
                                receivedFiles.filter { !it.isArchived }
                            }
                        }
                        val hasExportable = scopeFiles.isNotEmpty()
                        val hasDeletable = scopeFiles.any { !it.isPinned }

                        IconButton(
                            onClick = { saveAllTreeLauncher.launch(null) },
                            enabled = hasExportable,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("receive_download_all_button"),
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
                                .testTag("receive_delete_all_button"),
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
                    containerColor = MidnightBackground,
                    titleContentColor = PrimaryText,
                    navigationIconContentColor = PrimaryText,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TabRow(
                selectedTabIndex = activeSection.ordinal,
                modifier = Modifier.widthIn(max = 760.dp),
                containerColor = MidnightBackground,
                contentColor = ElectricBlue,
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[activeSection.ordinal]),
                        color = if (activeSection == ReceiveSection.FILES) SuccessGreen else ElectricBlue,
                    )
                },
                divider = {},
            ) {
                Tab(
                    selected = activeSection == ReceiveSection.FILES,
                    onClick = { activeSection = ReceiveSection.FILES },
                    modifier = Modifier.testTag("receive_tab_files"),
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Files ($activeReceivedCount)")
                        }
                    },
                    selectedContentColor = SuccessGreen,
                    unselectedContentColor = SecondaryText,
                )
                Tab(
                    selected = activeSection == ReceiveSection.TEXT,
                    onClick = { activeSection = ReceiveSection.TEXT },
                    modifier = Modifier.testTag("receive_tab_text"),
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Text ($activeTextCount)")
                        }
                    },
                    selectedContentColor = ElectricBlue,
                    unselectedContentColor = SecondaryText,
                )
            }

            Box(
                modifier = Modifier.fillMaxSize(),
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
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("receive_search_input"),
                            placeholder = {
                                Text(
                                    text = if (activeSection == ReceiveSection.FILES) "Search received files" else "Search shared text",
                                    color = SecondaryText,
                                )
                            },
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

                    if (activeSection == ReceiveSection.FILES) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                BucketChip(
                                    selected = fileBucket == ReceiveBucket.INBOX,
                                    label = "Received ($activeReceivedCount)",
                                    tag = "receive_filter_inbox",
                                    onClick = { fileBucket = ReceiveBucket.INBOX },
                                )
                                BucketChip(
                                    selected = fileBucket == ReceiveBucket.PINNED,
                                    label = "Pinned ($pinnedFileCount)",
                                    tag = "receive_filter_pinned",
                                    onClick = { fileBucket = ReceiveBucket.PINNED },
                                )
                                BucketChip(
                                    selected = fileBucket == ReceiveBucket.ARCHIVED,
                                    label = "Archived ($archivedFileCount)",
                                    tag = "receive_filter_archived",
                                    onClick = { fileBucket = ReceiveBucket.ARCHIVED },
                                )
                                BucketChip(
                                    selected = fileBucket == ReceiveBucket.ALL,
                                    label = "All",
                                    tag = "receive_filter_all",
                                    onClick = { fileBucket = ReceiveBucket.ALL },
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
                                ReceivePendingCard(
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
                                val emptyLabel = when (fileBucket) {
                                    ReceiveBucket.PINNED -> "No pinned files"
                                    ReceiveBucket.ARCHIVED -> "No archived files"
                                    else -> "No received files yet"
                                }
                                EmptyStateCard(
                                    icon = Icons.Rounded.FolderOpen,
                                    title = emptyLabel,
                                )
                            }
                        } else {
                            items(filteredFiles, key = { it.id }) { item ->
                                ReceiveFileCard(
                                    item = item,
                                    onOpen = { onOpenFile(item) },
                                    onSave = {
                                        pendingExportFile = item
                                        saveFileLauncher.launch(item.displayName)
                                    },
                                    onTogglePin = { onTogglePinFile(item.id) },
                                    onToggleArchive = { onToggleArchiveFile(item.id) },
                                    onDelete = { onDeleteFile(item.id) },
                                )
                            }
                        }
                    } else {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                BucketChip(
                                    selected = textBucket == ReceiveBucket.INBOX,
                                    label = "Active ($activeTextCount)",
                                    tag = "receive_text_filter_active",
                                    onClick = { textBucket = ReceiveBucket.INBOX },
                                )
                                BucketChip(
                                    selected = textBucket == ReceiveBucket.PINNED,
                                    label = "Pinned ($pinnedTextCount)",
                                    tag = "receive_text_filter_pinned",
                                    onClick = { textBucket = ReceiveBucket.PINNED },
                                )
                                BucketChip(
                                    selected = textBucket == ReceiveBucket.ARCHIVED,
                                    label = "Archived ($archivedTextCount)",
                                    tag = "receive_text_filter_archived",
                                    onClick = { textBucket = ReceiveBucket.ARCHIVED },
                                )
                            }
                        }

                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                color = MidnightSurface,
                                border = BorderStroke(1.dp, BorderSlate),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedTextField(
                                        value = draftText,
                                        onValueChange = { draftText = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("receive_text_compose_input"),
                                        placeholder = { Text("Share text, link, or code...", color = SecondaryText) },
                                        minLines = 2,
                                        maxLines = 5,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = ElectricBlue,
                                            unfocusedBorderColor = BorderSlate,
                                            focusedContainerColor = MidnightBackground,
                                            unfocusedContainerColor = MidnightBackground,
                                            focusedTextColor = PrimaryText,
                                            unfocusedTextColor = PrimaryText,
                                        ),
                                    )
                                    val overLimit = draftText.length > TextShareRepository.MAX_TEXT_LENGTH
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${draftText.length} / ${TextShareRepository.MAX_TEXT_LENGTH}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (overLimit) ErrorRed else SecondaryText,
                                        )
                                        Button(
                                            onClick = {
                                                if (draftText.isNotBlank() && !overLimit) {
                                                    onSendText(draftText)
                                                    draftText = ""
                                                } else if (overLimit) {
                                                    onSendText(draftText)
                                                }
                                            },
                                            enabled = draftText.isNotBlank(),
                                            modifier = Modifier
                                                .height(44.dp)
                                                .testTag("receive_send_text_button"),
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (overLimit) ErrorRed else ElectricBlue,
                                                contentColor = MidnightBackground,
                                            ),
                                        ) {
                                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.size(6.dp))
                                            Text("Send")
                                        }
                                    }
                                }
                            }
                        }

                        if (filteredTexts.isEmpty()) {
                            item {
                                val emptyLabel = when (textBucket) {
                                    ReceiveBucket.PINNED -> "No pinned text"
                                    ReceiveBucket.ARCHIVED -> "No archived text"
                                    else -> "No shared text yet"
                                }
                                EmptyStateCard(
                                    icon = Icons.Rounded.ChatBubbleOutline,
                                    title = emptyLabel,
                                )
                            }
                        } else {
                            items(filteredTexts, key = { it.id }) { item ->
                                ReceiveTextCard(
                                    item = item,
                                    onCopy = {
                                        clipboardManager.setText(AnnotatedString(item.content))
                                        onCopiedToast()
                                    },
                                    onSaveTxt = {
                                        pendingExportText = item
                                        saveTxtLauncher.launch("localshare-text.txt")
                                    },
                                    onTogglePin = { onTogglePinText(item.id) },
                                    onToggleArchive = { onToggleArchiveText(item.id) },
                                    onDelete = { onDeleteText(item.id) },
                                )
                            }
                        }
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
private fun BucketChip(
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
private fun ReceiveFileCard(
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
            .testTag("receive_file_card"),
        shape = RoundedCornerShape(18.dp),
        color = MidnightSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isPinned) ElectricBlue.copy(alpha = 0.55f) else BorderSlate,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.size(42.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = ElectricBlue.copy(alpha = 0.14f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = receiveIconForMime(item.mimeType),
                            contentDescription = null,
                            tint = ElectricBlue,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                    val tag = buildString {
                        append(formatBytes(item.sizeBytes))
                        append(" • ")
                        append(if (item.origin == FileOrigin.HOST_SHARED) "Host" else "Received")
                        if (item.isArchived) append(" • Archived")
                    }
                    Text(
                        text = tag,
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!item.isArchived) {
                    IconButton(
                        onClick = onTogglePin,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("pin_file_button"),
                    ) {
                        Icon(
                            imageVector = if (item.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (item.isPinned) "Unpin file" else "Pin file",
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
                        contentDescription = if (item.isArchived) "Unarchive file" else "Archive file",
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
                            tint = SuccessGreen,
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
}

@Composable
private fun ReceiveTextCard(
    item: SharedTextItem,
    onCopy: () -> Unit,
    onSaveTxt: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember(item.id) { mutableStateOf(false) }
    val isLongText = item.content.length > 600 || item.content.count { it == '\n' } > 10

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("receive_text_card"),
        shape = RoundedCornerShape(18.dp),
        color = MidnightSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isPinned) ElectricBlue.copy(alpha = 0.55f) else BorderSlate,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SelectionContainer {
                Text(
                    text = item.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = PrimaryText,
                    maxLines = if (expanded || !isLongText) Int.MAX_VALUE else 8,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isLongText) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.align(Alignment.Start),
                ) {
                    Text(
                        text = if (expanded) "Show less" else "Show all (${item.content.length} chars)",
                        color = ElectricBlue,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (item.isPinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "Pinned",
                            tint = ElectricBlue,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    val badgeColor = if (item.sender == TextSender.HOST) ElectricBlue else SuccessGreen
                    Text(
                        text = item.senderLabel + if (item.isArchived) " • Archived" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = badgeColor,
                    )
                }
                Row {
                    if (!item.isArchived) {
                        IconButton(
                            onClick = onTogglePin,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("pin_text_button"),
                        ) {
                            Icon(
                                imageVector = if (item.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                                contentDescription = if (item.isPinned) "Unpin text" else "Pin text",
                                tint = if (item.isPinned) ElectricBlue else SecondaryText,
                            )
                        }
                    }
                    IconButton(
                        onClick = onToggleArchive,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("archive_text_button"),
                    ) {
                        Icon(
                            imageVector = if (item.isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                            contentDescription = if (item.isArchived) "Unarchive text" else "Archive text",
                            tint = if (item.isArchived) WarningAmber else SecondaryText,
                        )
                    }
                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("copy_text_item_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy text",
                            tint = ElectricBlue,
                        )
                    }
                    IconButton(
                        onClick = onSaveTxt,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("save_text_item_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Download TXT",
                            tint = SecondaryText,
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("delete_text_item_button"),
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
    }
}

@Composable
private fun ReceivePendingCard(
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

private fun receiveIconForMime(mimeType: String): ImageVector {
    return when {
        mimeType.startsWith("image/") -> Icons.Rounded.Image
        mimeType.startsWith("video/") -> Icons.Rounded.VideoFile
        mimeType.startsWith("audio/") -> Icons.Rounded.AudioFile
        mimeType.startsWith("text/") || mimeType == "application/pdf" || mimeType.contains("json") ->
            Icons.Rounded.Description
        else -> Icons.Rounded.InsertDriveFile
    }
}

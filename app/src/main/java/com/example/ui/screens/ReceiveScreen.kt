package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Unarchive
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
    onShareFile: (SharedFileItem) -> Unit = {},
    onShareMarkedFiles: (List<SharedFileItem>) -> Unit = {},
    onExportFile: (SharedFileItem, Uri) -> Unit,
    onExportAllFiles: (Uri, FileOrigin?) -> Unit = { _, _ -> },
    onDeleteAllFiles: (FileOrigin?) -> Unit = {},
    onDeleteMarkedFiles: (Set<String>) -> Unit = {},
    onTogglePinFile: (String) -> Unit,
    onToggleArchiveFile: (String) -> Unit,
    onRenameFile: (String, String) -> Unit = { _, _ -> },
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

    val isMarkingFiles = activeSection == ReceiveSection.FILES && markedFileIds.isNotEmpty()
    BackHandler(enabled = isMarkingFiles) {
        markedFileIds = emptySet()
    }

    fun toggleMark(id: String) {
        markedFileIds = if (id in markedFileIds) markedFileIds - id else markedFileIds + id
    }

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
                        text = if (isMarkingFiles) "${markedFileIds.size} marked" else "Receive",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    if (isMarkingFiles) {
                        IconButton(
                            onClick = { markedFileIds = emptySet() },
                            modifier = Modifier.testTag("receive_clear_marks_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear selection",
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("receive_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                            )
                        }
                    }
                },
                actions = {
                    if (activeSection == ReceiveSection.FILES) {
                        if (markedFileIds.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    val selected = files.filter { it.id in markedFileIds }
                                    onShareMarkedFiles(selected)
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("receive_share_marked_button"),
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
                                    .testTag("receive_delete_marked_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete marked files",
                                    tint = ErrorRed,
                                )
                            }
                        } else {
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(SuccessGreen.copy(alpha = 0.08f), Color.Transparent),
                            center = Offset(size.width * 0.85f, 0f),
                            radius = size.width * 0.8f,
                        ),
                    )
                }
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TabRow(
                selectedTabIndex = activeSection.ordinal,
                modifier = Modifier.widthIn(max = 760.dp),
                containerColor = Color.Transparent,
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
                                    modifier = Modifier.animateItem(),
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
                                SharedFileCard(
                                    item = item,
                                    isMarked = item.id in markedFileIds,
                                    inSelectionMode = markedFileIds.isNotEmpty(),
                                    cardTag = "receive_file_card",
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
                                            pendingExportFile = item
                                            saveFileLauncher.launch(item.displayName)
                                        }
                                    } else null,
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
        shape = RoundedCornerShape(20.dp),
        color = MidnightSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isPinned) ElectricBlue.copy(alpha = 0.55f) else BorderSlate,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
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
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = badgeColor.copy(alpha = 0.13f),
                    ) {
                        Text(
                            text = item.senderLabel + if (item.isArchived) " • Archived" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                }
                Text(
                    text = "${item.content.length} chars",
                    style = MaterialTheme.typography.labelSmall,
                    color = SecondaryText,
                )
            }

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

            HorizontalDivider(color = BorderSlate.copy(alpha = 0.45f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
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

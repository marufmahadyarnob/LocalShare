package com.example.ui.screens

import android.net.Uri
import android.util.Patterns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.SharedTextItem
import com.example.domain.model.TextSender
import com.example.storage.TextShareRepository
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.formatTime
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

private enum class TextShareFilter {
    ACTIVE,
    SENT,
    RECEIVED,
    PINNED,
    ARCHIVED,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextShareScreen(
    texts: List<SharedTextItem>,
    onSendText: (String) -> Unit,
    onTogglePinText: (String) -> Unit = {},
    onToggleArchiveText: (String) -> Unit = {},
    onDeleteText: (String) -> Unit,
    onDeleteMarkedTexts: (Set<String>) -> Unit = {},
    onDeleteAllTexts: () -> Unit = {},
    onShareText: (String) -> Unit = {},
    onExportText: (SharedTextItem, Uri) -> Unit,
    onCopiedToast: () -> Unit,
    onBack: () -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(TextShareFilter.ACTIVE) }
    var markedTextIds by remember { mutableStateOf(emptySet<String>()) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }
    var showDeleteMarkedConfirm by remember { mutableStateOf(false) }
    var pendingSaveItem by remember { mutableStateOf<SharedTextItem?>(null) }
    val clipboardManager = LocalClipboardManager.current

    LaunchedEffect(texts) {
        val validIds = texts.mapTo(HashSet()) { it.id }
        val pruned = markedTextIds.filterTo(HashSet()) { it in validIds }
        if (pruned.size != markedTextIds.size) {
            markedTextIds = pruned
        }
    }

    BackHandler(enabled = markedTextIds.isNotEmpty()) {
        markedTextIds = emptySet()
    }

    fun toggleMark(id: String) {
        markedTextIds = if (id in markedTextIds) markedTextIds - id else markedTextIds + id
    }

    val saveTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
        onResult = { uri ->
            val target = pendingSaveItem
            pendingSaveItem = null
            if (uri != null && target != null) {
                onExportText(target, uri)
            }
        },
    )

    val activeTexts = remember(texts) { texts.filter { !it.isArchived } }
    val sentCount = remember(activeTexts) { activeTexts.count { it.sender == TextSender.HOST } }
    val receivedCount = remember(activeTexts) { activeTexts.count { it.sender == TextSender.CLIENT } }
    val pinnedCount = remember(activeTexts) { activeTexts.count { it.isPinned } }
    val archivedCount = remember(texts) { texts.count { it.isArchived } }
    val hasDeletableTexts = remember(activeTexts) { activeTexts.any { !it.isPinned } }

    val filteredTexts = remember(texts, filter, searchQuery) {
        val base = when (filter) {
            TextShareFilter.ACTIVE -> texts.filter { !it.isArchived }
            TextShareFilter.SENT -> texts.filter { it.sender == TextSender.HOST && !it.isArchived }
            TextShareFilter.RECEIVED -> texts.filter { it.sender == TextSender.CLIENT && !it.isArchived }
            TextShareFilter.PINNED -> texts.filter { it.isPinned && !it.isArchived }
            TextShareFilter.ARCHIVED -> texts.filter { it.isArchived }
        }
        val needle = searchQuery.trim()
        if (needle.isEmpty()) {
            base
        } else {
            base.filter {
                it.content.contains(needle, ignoreCase = true) ||
                    it.senderLabel.contains(needle, ignoreCase = true)
            }
        }
    }

    Scaffold(
        containerColor = MidnightBackground,
        topBar = {
            TopAppBar(
                title = {
                    AnimatedContent(
                        targetState = markedTextIds.isNotEmpty(),
                        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(130)) },
                        label = "text_topbar_title",
                    ) { isMarking ->
                        Text(
                            text = if (isMarking) "${markedTextIds.size} marked" else "Text Share",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                },
                navigationIcon = {
                    if (markedTextIds.isNotEmpty()) {
                        IconButton(
                            onClick = { markedTextIds = emptySet() },
                            modifier = Modifier.testTag("text_clear_marks_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear selection",
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("text_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                            )
                        }
                    }
                },
                actions = {
                    if (markedTextIds.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                val combined = texts
                                    .filter { it.id in markedTextIds }
                                    .joinToString("\n\n") { it.content }
                                if (combined.isNotEmpty()) {
                                    clipboardManager.setText(AnnotatedString(combined))
                                    onCopiedToast()
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("text_copy_marked_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy marked texts",
                                tint = ElectricBlue,
                            )
                        }
                        IconButton(
                            onClick = {
                                val combined = texts
                                    .filter { it.id in markedTextIds }
                                    .joinToString("\n\n") { it.content }
                                if (combined.isNotEmpty()) {
                                    onShareText(combined)
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("text_share_marked_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Share marked texts",
                                tint = ElectricBlue,
                            )
                        }
                        IconButton(
                            onClick = { showDeleteMarkedConfirm = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("text_delete_marked_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete marked texts",
                                tint = ErrorRed,
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { showDeleteAllConfirm = true },
                            enabled = hasDeletableTexts,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("text_delete_all_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Delete all unpinned texts",
                                tint = if (hasDeletableTexts) ErrorRed else SecondaryText.copy(alpha = 0.4f),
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
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(),
                        shape = RoundedCornerShape(22.dp),
                        color = MidnightSurface,
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.28f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Compose Snippet",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = PrimaryText,
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = ElectricBlue.copy(alpha = 0.12f),
                                ) {
                                    Text(
                                        text = "Syncs on LAN",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricBlue,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = draft,
                                onValueChange = { draft = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("text_share_input"),
                                placeholder = { Text("Type or paste text, link, or code...", color = SecondaryText) },
                                trailingIcon = if (draft.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { draft = "" }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Clear input",
                                                tint = SecondaryText,
                                            )
                                        }
                                    }
                                } else null,
                                minLines = 3,
                                maxLines = 6,
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ElectricBlue,
                                    unfocusedBorderColor = BorderSlate,
                                    focusedContainerColor = MidnightBackground,
                                    unfocusedContainerColor = MidnightBackground,
                                    focusedTextColor = PrimaryText,
                                    unfocusedTextColor = PrimaryText,
                                ),
                            )

                            val overLimit = draft.length > TextShareRepository.MAX_TEXT_LENGTH
                            val counterColor = when {
                                overLimit -> ErrorRed
                                draft.length > (TextShareRepository.MAX_TEXT_LENGTH * 0.9).toInt() -> WarningAmber
                                else -> SecondaryText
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
                                    TextButton(
                                        onClick = {
                                            val clip = clipboardManager.getText()?.text
                                            if (!clip.isNullOrBlank()) {
                                                draft = if (draft.isBlank()) clip else "$draft\n$clip"
                                            }
                                        },
                                        modifier = Modifier.testTag("paste_text_button"),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentPaste,
                                            contentDescription = null,
                                            tint = ElectricBlue,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.size(5.dp))
                                        Text("Paste", color = ElectricBlue)
                                    }
                                    Text(
                                        text = "${draft.length} / ${TextShareRepository.MAX_TEXT_LENGTH}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = counterColor,
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (draft.isNotBlank() && !overLimit) {
                                            onSendText(draft)
                                            draft = ""
                                        } else if (overLimit) {
                                            onSendText(draft)
                                        }
                                    },
                                    enabled = draft.isNotBlank(),
                                    modifier = Modifier
                                        .height(46.dp)
                                        .testTag("send_text_button"),
                                    shape = RoundedCornerShape(15.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (overLimit) ErrorRed else ElectricBlue,
                                        contentColor = MidnightBackground,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Send")
                                }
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
                            .testTag("text_search_input"),
                        placeholder = { Text("Search shared text", color = SecondaryText) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = SecondaryText)
                        },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                        tint = SecondaryText,
                                    )
                                }
                            }
                        } else null,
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
                        TextFilterChip(
                            selected = filter == TextShareFilter.ACTIVE,
                            label = "Active (${activeTexts.size})",
                            tag = "text_filter_active",
                            onClick = { filter = TextShareFilter.ACTIVE },
                        )
                        TextFilterChip(
                            selected = filter == TextShareFilter.SENT,
                            label = "Sent ($sentCount)",
                            tag = "text_filter_sent",
                            onClick = { filter = TextShareFilter.SENT },
                        )
                        TextFilterChip(
                            selected = filter == TextShareFilter.RECEIVED,
                            label = "Received ($receivedCount)",
                            tag = "text_filter_received",
                            onClick = { filter = TextShareFilter.RECEIVED },
                        )
                        TextFilterChip(
                            selected = filter == TextShareFilter.PINNED,
                            label = "Pinned ($pinnedCount)",
                            tag = "text_filter_pinned",
                            onClick = { filter = TextShareFilter.PINNED },
                        )
                        TextFilterChip(
                            selected = filter == TextShareFilter.ARCHIVED,
                            label = "Archived ($archivedCount)",
                            tag = "text_filter_archived",
                            onClick = { filter = TextShareFilter.ARCHIVED },
                        )
                    }
                }

                if (filteredTexts.isEmpty()) {
                    item {
                        val emptyTitle = when {
                            searchQuery.isNotBlank() -> "No matching text"
                            filter == TextShareFilter.SENT -> "No sent text yet"
                            filter == TextShareFilter.RECEIVED -> "No received text yet"
                            filter == TextShareFilter.PINNED -> "No pinned text"
                            filter == TextShareFilter.ARCHIVED -> "No archived text"
                            else -> "No shared text yet"
                        }
                        EmptyStateCard(
                            icon = Icons.Rounded.ChatBubbleOutline,
                            title = emptyTitle,
                        )
                    }
                } else {
                    items(filteredTexts, key = { it.id }) { item ->
                        TextShareCard(
                            item = item,
                            isMarked = item.id in markedTextIds,
                            inSelectionMode = markedTextIds.isNotEmpty(),
                            modifier = Modifier.animateItem(),
                            onToggleMark = { toggleMark(item.id) },
                            onCopy = {
                                clipboardManager.setText(AnnotatedString(item.content))
                                onCopiedToast()
                            },
                            onSaveTxt = {
                                pendingSaveItem = item
                                saveTxtLauncher.launch("localshare-text.txt")
                            },
                            onShare = { onShareText(item.content) },
                            onEditInCompose = { draft = item.content },
                            onTogglePin = { onTogglePinText(item.id) },
                            onToggleArchive = { onToggleArchiveText(item.id) },
                            onDelete = { onDeleteText(item.id) },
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
            title = { Text("Delete all texts?") },
            text = { Text("Unpinned and unarchived texts will be deleted. Pinned and archived texts will be kept.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllConfirm = false
                        onDeleteAllTexts()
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

    if (showDeleteMarkedConfirm && markedTextIds.isNotEmpty()) {
        val count = markedTextIds.size
        AlertDialog(
            onDismissRequest = { showDeleteMarkedConfirm = false },
            containerColor = MidnightSurface,
            titleContentColor = PrimaryText,
            textContentColor = SecondaryText,
            title = { Text("Delete $count marked ${if (count == 1) "text" else "texts"}?") },
            text = { Text("The selected text snippets will be permanently removed.") },
            confirmButton = {
                Button(
                    onClick = {
                        val ids = markedTextIds
                        showDeleteMarkedConfirm = false
                        markedTextIds = emptySet()
                        onDeleteMarkedTexts(ids)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ErrorRed,
                        contentColor = MidnightElevatedSurface,
                    ),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteMarkedConfirm = false }) {
                    Text("Cancel", color = SecondaryText)
                }
            },
        )
    }
}

@Composable
private fun TextFilterChip(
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
private fun TextShareCard(
    item: SharedTextItem,
    isMarked: Boolean,
    inSelectionMode: Boolean,
    modifier: Modifier = Modifier,
    onToggleMark: () -> Unit,
    onCopy: () -> Unit,
    onSaveTxt: () -> Unit,
    onShare: () -> Unit,
    onEditInCompose: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember(item.id) { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    val isLongText = item.content.length > 600 || item.content.count { it == '\n' } > 10
    val annotatedContent = remember(item.content) { buildLinkifiedText(item.content) }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (inSelectionMode && isPressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "text_card_scale",
    )
    val cardColor by animateColorAsState(
        targetValue = if (isMarked) MidnightElevatedSurface else MidnightSurface,
        animationSpec = tween(180),
        label = "text_card_color",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isMarked -> ElectricBlue
            item.isPinned -> ElectricBlue.copy(alpha = 0.55f)
            else -> BorderSlate
        },
        animationSpec = tween(180),
        label = "text_card_border",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isMarked) 1.5.dp else 1.dp,
        animationSpec = tween(160),
        label = "text_card_border_width",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(
                if (inSelectionMode) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = androidx.compose.material3.ripple(),
                        role = Role.Button,
                        onClick = onToggleMark,
                    )
                } else Modifier
            )
            .animateContentSize()
            .testTag("text_item_card"),
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        border = BorderStroke(
            width = borderWidth,
            color = borderColor,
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
                val badgeColor = if (item.sender == TextSender.HOST) ElectricBlue else SuccessGreen
                val timeLabel = remember(item.createdAtMs) { formatTime(item.createdAtMs) }
                val metaText = buildString {
                    append(item.senderLabel)
                    if (timeLabel.isNotEmpty()) append(" • $timeLabel")
                    if (item.isArchived) append(" • Archived")
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (inSelectionMode) {
                        Icon(
                            imageVector = if (isMarked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = if (isMarked) "Marked" else "Unmarked",
                            tint = if (isMarked) ElectricBlue else SecondaryText,
                            modifier = Modifier.size(16.dp),
                        )
                    } else if (item.isPinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "Pinned",
                            tint = ElectricBlue,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = badgeColor.copy(alpha = 0.13f),
                    ) {
                        Text(
                            text = metaText,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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

            if (inSelectionMode) {
                Text(
                    text = annotatedContent,
                    style = MaterialTheme.typography.bodyLarge,
                    color = PrimaryText,
                    maxLines = if (expanded || !isLongText) Int.MAX_VALUE else 8,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                SelectionContainer {
                    Text(
                        text = annotatedContent,
                        style = MaterialTheme.typography.bodyLarge,
                        color = PrimaryText,
                        maxLines = if (expanded || !isLongText) Int.MAX_VALUE else 8,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (isLongText) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.align(Alignment.Start),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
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
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("more_text_item_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More text options",
                            tint = PrimaryText,
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = Modifier.background(MidnightElevatedSurface),
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (isMarked) "Unmark" else "Mark", color = PrimaryText) },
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
                            modifier = Modifier.testTag("menu_mark_text"),
                        )
                        DropdownMenuItem(
                            text = { Text("Share externally", color = PrimaryText) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = null,
                                    tint = ElectricBlue,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            },
                            modifier = Modifier.testTag("menu_share_text"),
                        )
                        DropdownMenuItem(
                            text = { Text("Edit & resend", color = PrimaryText) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.EditNote,
                                    contentDescription = null,
                                    tint = SecondaryText,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onEditInCompose()
                            },
                            modifier = Modifier.testTag("menu_edit_text"),
                        )
                    }
                }
            }
        }
    }
}

private fun buildLinkifiedText(text: String): AnnotatedString {
    val matcher = Patterns.WEB_URL.matcher(text)
    if (!matcher.find()) {
        return AnnotatedString(text)
    }
    matcher.reset()
    return buildAnnotatedString {
        var lastIndex = 0
        while (matcher.find()) {
            val start = matcher.start()
            val end = matcher.end()
            val rawUrl = text.substring(start, end)
            if (rawUrl.startsWith("http://", ignoreCase = true) ||
                rawUrl.startsWith("https://", ignoreCase = true)
            ) {
                if (start > lastIndex) {
                    append(text.substring(lastIndex, start))
                }
                withLink(
                    LinkAnnotation.Url(
                        url = rawUrl,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = ElectricBlue,
                                textDecoration = TextDecoration.Underline,
                            ),
                        ),
                    )
                ) {
                    append(rawUrl)
                }
                lastIndex = end
            }
        }
        if (lastIndex < text.length) {
            append(text.substring(lastIndex))
        }
    }
}

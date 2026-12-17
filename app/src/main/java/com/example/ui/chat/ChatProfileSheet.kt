package com.example.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayCircleFilled
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.chat.model.ChatAttachment
import com.example.chat.model.ChatConversation
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatMessageType
import com.example.chat.model.ChatParticipant
import com.example.chat.model.ChatStickers
import com.example.chat.model.ConversationType
import com.example.chat.model.ParticipantRole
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

private val ProfileGroupEmojis = listOf("👥", "🚀", "🎮", "📸", "💼", "🎵", "🎓", "🔥", "💬", "🏠")
private val UrlExtractRegex = Regex("""https?://[^\s<>"'`]+""")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelegramAttachBottomSheet(
    hasDraftText: Boolean,
    autoDeleteSeconds: Int,
    isHotspotMode: Boolean = false,
    isHotspotGuest: Boolean = false,
    onDismiss: () -> Unit,
    onPickMedia: () -> Unit,
    onPickFiles: () -> Unit,
    onStartVoiceNote: () -> Unit,
    onOpenStickers: () -> Unit,
    onOpenScheduleOptions: () -> Unit,
    onOpenAutoDelete: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val autoDeleteLabel = ChatStickers.autoDeletePresets
        .firstOrNull { it.first == autoDeleteSeconds }?.second ?: "${autoDeleteSeconds}s"
    val badgeAccent = if (isHotspotMode) SuccessGreen else ElectricBlue

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MidnightSurface,
        contentColor = PrimaryText,
        dragHandle = { BottomSheetDefaults.DragHandle(color = BorderSlate) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp)
                .testTag("telegram_attach_sheet"),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Share to Chat",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PrimaryText,
                    )
                    Text(
                        text = if (isHotspotMode) {
                            "Direct Hotspot P2P transfer • Original quality"
                        } else {
                            "Direct Wi-Fi transfer • Original quality"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = SecondaryText,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeAccent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, badgeAccent.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = if (isHotspotMode) Icons.Rounded.WifiTethering else Icons.Rounded.Wifi,
                            contentDescription = null,
                            tint = badgeAccent,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = if (isHotspotMode) "P2P" else "LAN",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = badgeAccent,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                AttachCircleTile(
                    icon = Icons.Rounded.PhotoLibrary,
                    label = "Gallery",
                    gradient = listOf(Color(0xFF38BDF8), Color(0xFF2563EB)),
                    testTag = "attach_sheet_gallery",
                    onClick = {
                        onDismiss()
                        onPickMedia()
                    },
                    modifier = Modifier.weight(1f),
                )
                AttachCircleTile(
                    icon = Icons.AutoMirrored.Rounded.InsertDriveFile,
                    label = "File",
                    gradient = listOf(Color(0xFFA78BFA), Color(0xFF7C3AED)),
                    testTag = "attach_sheet_file",
                    onClick = {
                        onDismiss()
                        onPickFiles()
                    },
                    modifier = Modifier.weight(1f),
                )
                AttachCircleTile(
                    icon = Icons.Rounded.Mic,
                    label = "Voice",
                    gradient = listOf(Color(0xFFFB7185), Color(0xFFE11D48)),
                    testTag = "attach_sheet_voice",
                    onClick = {
                        onDismiss()
                        onStartVoiceNote()
                    },
                    modifier = Modifier.weight(1f),
                )
                AttachCircleTile(
                    icon = Icons.Rounded.EmojiEmotions,
                    label = "Stickers",
                    gradient = listOf(Color(0xFFFBBF24), Color(0xFFD97706)),
                    testTag = "attach_sheet_stickers",
                    onClick = {
                        onDismiss()
                        onOpenStickers()
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MidnightElevatedSurface,
                border = BorderStroke(1.dp, BorderSlate),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (!isHotspotGuest) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = hasDraftText, role = Role.Button) {
                                    onDismiss()
                                    onOpenScheduleOptions()
                                }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = if (hasDraftText) ElectricBlue else SecondaryText.copy(alpha = 0.55f),
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Schedule or send silently",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = if (hasDraftText) PrimaryText else SecondaryText,
                                )
                                Text(
                                    text = if (hasDraftText) "Send your typed message quietly or at a set time" else "Type a message first to schedule delivery",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SecondaryText,
                                )
                            }
                        }
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.65f))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) {
                                onDismiss()
                                onOpenAutoDelete()
                            }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoDelete,
                            contentDescription = null,
                            tint = WarningAmber,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Disappearing messages",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = PrimaryText,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = autoDeleteLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (autoDeleteSeconds > 0) WarningAmber else SecondaryText,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachCircleTile(
    icon: ImageVector,
    label: String,
    gradient: List<Color>,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(gradient)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(26.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = PrimaryText,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

private enum class ProfileMediaTab(val label: String) {
    MEMBERS("Members"),
    MEDIA("Media"),
    FILES("Files"),
    VOICE("Voice"),
    LINKS("Links"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelegramConversationProfileSheet(
    conversation: ChatConversation,
    messages: List<ChatMessage>,
    participants: List<ChatParticipant>,
    knownGuests: List<ChatParticipant>,
    availableTopics: List<String>,
    viewerPeerId: String = ChatIds.HOST_PEER_ID,
    isHotspotMode: Boolean = false,
    isHotspotGuest: Boolean = false,
    onDismiss: () -> Unit,
    onOpenSearch: () -> Unit,
    onToggleMute: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onOpenAutoDelete: () -> Unit,
    onRenamePeer: (String?) -> Unit,
    onCopyInviteCode: () -> Unit,
    onRegenerateInviteCode: () -> Unit,
    onUpdateGroupInfo: (title: String, description: String, avatarEmoji: String?) -> Unit,
    onAddMembers: (List<String>) -> Unit,
    onSetMemberRole: (targetPeerId: String, role: ParticipantRole) -> Unit,
    onSetMemberMuted: (targetPeerId: String, muted: Boolean) -> Unit,
    onRemoveMember: (targetPeerId: String, blockRejoin: Boolean) -> Unit,
    onFilterTopic: (String) -> Unit,
    onOpenPhoto: (ChatAttachment) -> Unit,
    onOpenVideo: (ChatAttachment) -> Unit,
    onOpenDocument: (ChatAttachment) -> Unit,
    onSaveAttachment: (ChatAttachment) -> Unit,
    onJumpToMessage: (String) -> Unit,
    onDeleteConversation: () -> Unit,
    onInfoCopied: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    val isGroup = conversation.type == ConversationType.GROUP
    val canManageMembers = !isHotspotGuest

    val activeMembers = remember(participants) { participants.filter { !it.isBlocked } }
    val existingIds = remember(activeMembers) { activeMembers.map { it.peerId }.toSet() }
    val addableGuests = remember(knownGuests, existingIds) {
        knownGuests.filter { it.peerId !in existingIds }.distinctBy { it.peerId }
    }

    val mediaMessages = remember(messages) {
        messages.filter {
            !it.isDeleted &&
                (it.messageType == ChatMessageType.IMAGE || it.messageType == ChatMessageType.GIF || it.messageType == ChatMessageType.VIDEO) &&
                it.primaryAttachment?.isViewOnce != true
        }.asReversed()
    }
    val fileMessages = remember(messages) {
        messages.filter { !it.isDeleted && it.messageType == ChatMessageType.FILE && it.primaryAttachment != null }.asReversed()
    }
    val voiceMessages = remember(messages) {
        messages.filter {
            !it.isDeleted && (it.messageType == ChatMessageType.VOICE || it.messageType == ChatMessageType.AUDIO) && it.primaryAttachment != null
        }.asReversed()
    }
    val sharedLinks = remember(messages) {
        messages.filter { !it.isDeleted && it.body.isNotBlank() }
            .asReversed()
            .flatMap { msg ->
                UrlExtractRegex.findAll(msg.body).map { match ->
                    Triple(match.value.trimEnd('.', ',', ';', ':', '!', '?', ')'), msg.id, msg.createdAtMs)
                }.toList()
            }
            .distinctBy { it.first }
    }

    val tabs = remember(isGroup) {
        if (isGroup) {
            listOf(
                ProfileMediaTab.MEMBERS,
                ProfileMediaTab.MEDIA,
                ProfileMediaTab.FILES,
                ProfileMediaTab.VOICE,
                ProfileMediaTab.LINKS,
            )
        } else {
            listOf(
                ProfileMediaTab.MEDIA,
                ProfileMediaTab.FILES,
                ProfileMediaTab.VOICE,
                ProfileMediaTab.LINKS,
            )
        }
    }
    var selectedTab by remember(conversation.id, isGroup) {
        mutableStateOf(if (isGroup) ProfileMediaTab.MEMBERS else ProfileMediaTab.MEDIA)
    }

    var editingGroup by remember(conversation.id) { mutableStateOf(false) }
    var editTitle by remember(conversation.id, conversation.title) { mutableStateOf(conversation.title) }
    var editDesc by remember(conversation.id, conversation.description) { mutableStateOf(conversation.description) }
    var editEmoji by remember(conversation.id, conversation.avatarEmoji) { mutableStateOf(conversation.avatarEmoji ?: "👥") }
    var showAddMembers by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember(conversation.id, conversation.customNickname, conversation.title) {
        mutableStateOf(conversation.customNickname ?: conversation.title)
    }
    var confirmDelete by remember { mutableStateOf(false) }

    val autoDeleteLabel = ChatStickers.autoDeletePresets
        .firstOrNull { it.first == conversation.autoDeleteSeconds }?.second ?: "${conversation.autoDeleteSeconds}s"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MidnightBackground,
        contentColor = PrimaryText,
        dragHandle = { BottomSheetDefaults.DragHandle(color = BorderSlate) },
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .testTag("telegram_profile_sheet"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top bar inside profile
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close profile", tint = PrimaryText)
                    }
                    Text(
                        text = if (isGroup) "Group Info" else "Contact Info",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PrimaryText,
                    )
                    if (!isGroup || canManageMembers) {
                        IconButton(
                            onClick = {
                                if (isGroup) {
                                    editingGroup = !editingGroup
                                } else {
                                    renameInput = conversation.customNickname ?: conversation.title
                                    showRenameDialog = true
                                }
                            },
                            modifier = Modifier.testTag("profile_edit_button"),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = ElectricBlue)
                        }
                    } else {
                        Spacer(modifier = Modifier.size(48.dp))
                    }
                }
            }

            // Hero Avatar + Name + Live Status + 4 Quick Telegram Actions
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(94.dp)
                            .clip(CircleShape)
                            .border(
                                width = 2.dp,
                                brush = Brush.linearGradient(
                                    if (conversation.isOnline) listOf(SuccessGreen, ElectricBlue)
                                    else listOf(ElectricBlue.copy(alpha = 0.55f), BorderSlate),
                                ),
                                shape = CircleShape,
                            )
                            .padding(4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ChatAvatar(
                            title = conversation.effectiveTitle,
                            colorIndex = conversation.avatarColorIndex,
                            isOnline = conversation.isOnline,
                            size = 84.dp,
                            avatarEmoji = conversation.avatarEmoji,
                            isGroup = isGroup,
                        )
                    }

                    Text(
                        text = conversation.effectiveTitle,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = PrimaryText,
                        textAlign = TextAlign.Center,
                    )

                    val statusText = when {
                        isGroup -> {
                            val onlineCount = activeMembers.count { it.isOnline }
                            "${activeMembers.size} member${if (activeMembers.size == 1) "" else "s"}" +
                                if (onlineCount > 0) " • $onlineCount online" else ""
                        }
                        conversation.isOnline -> "online"
                        conversation.lastActiveAtMs > 0L -> "last seen ${formatConversationListTime(conversation.lastActiveAtMs)}"
                        isHotspotMode -> "Hotspot P2P peer"
                        else -> "local Wi-Fi guest"
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (conversation.isOnline) SuccessGreen else SecondaryText,
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ProfileQuickActionButton(
                            icon = if (conversation.isMuted) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                            label = if (conversation.isMuted) "Unmute" else "Mute",
                            active = conversation.isMuted,
                            onClick = onToggleMute,
                            modifier = Modifier.weight(1f),
                        )
                        ProfileQuickActionButton(
                            icon = Icons.Rounded.Search,
                            label = "Search",
                            active = false,
                            onClick = {
                                onDismiss()
                                onOpenSearch()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        ProfileQuickActionButton(
                            icon = Icons.Rounded.AutoDelete,
                            label = if (conversation.autoDeleteSeconds > 0) autoDeleteLabel else "Timer",
                            active = conversation.autoDeleteSeconds > 0,
                            onClick = onOpenAutoDelete,
                            modifier = Modifier.weight(1f),
                        )
                        ProfileQuickActionButton(
                            icon = Icons.Rounded.PushPin,
                            label = if (conversation.isPinned) "Unpin" else "Pin",
                            active = conversation.isPinned,
                            onClick = onTogglePin,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Group inline editor
            if (isGroup && canManageMembers) {
                item {
                    AnimatedVisibility(
                        visible = editingGroup,
                        enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                        exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MidnightSurface,
                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.45f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Edit Group Profile",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = ElectricBlue,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    ProfileGroupEmojis.forEach { emoji ->
                                        val selected = editEmoji == emoji
                                        Surface(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .clickable { editEmoji = emoji },
                                            shape = CircleShape,
                                            color = if (selected) ElectricBlue.copy(alpha = 0.22f) else MidnightElevatedSurface,
                                            border = BorderStroke(1.dp, if (selected) ElectricBlue else BorderSlate),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) { Text(emoji) }
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = editTitle,
                                    onValueChange = { if (it.length <= 40) editTitle = it },
                                    label = { Text("Group name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = ElectricBlue,
                                        unfocusedBorderColor = BorderSlate,
                                        focusedTextColor = PrimaryText,
                                        unfocusedTextColor = PrimaryText,
                                    ),
                                )
                                OutlinedTextField(
                                    value = editDesc,
                                    onValueChange = { if (it.length <= 160) editDesc = it },
                                    label = { Text("Description") },
                                    maxLines = 2,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = ElectricBlue,
                                        unfocusedBorderColor = BorderSlate,
                                        focusedTextColor = PrimaryText,
                                        unfocusedTextColor = PrimaryText,
                                    ),
                                )
                                Button(
                                    onClick = {
                                        onUpdateGroupInfo(editTitle, editDesc, editEmoji)
                                        editingGroup = false
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = MidnightBackground),
                                ) {
                                    Text("Save Changes")
                                }
                            }
                        }
                    }
                }
            }

            // Info section card (Telegram style)
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MidnightSurface,
                    border = BorderStroke(1.dp, BorderSlate),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Info",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = ElectricBlue,
                            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                        )

                        if (isGroup) {
                            if (conversation.description.isNotBlank()) {
                                ProfileInfoRow(
                                    primary = conversation.description,
                                    secondary = "Description",
                                    onClick = {
                                        clipboard.setText(AnnotatedString(conversation.description))
                                        onInfoCopied("Description copied")
                                    },
                                )
                                HorizontalDivider(color = BorderSlate.copy(alpha = 0.5f))
                            }
                            conversation.inviteCode?.takeIf { it.isNotBlank() }?.let { code ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = code,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = ElectricBlue,
                                        )
                                        Text(
                                            text = if (isHotspotMode) {
                                                "Invite Code (share so Hotspot peers can join)"
                                            } else {
                                                "Invite Code (share so Wi-Fi guests can join)"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SecondaryText,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(code))
                                            onCopyInviteCode()
                                        },
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy invite code", tint = ElectricBlue)
                                    }
                                    if (canManageMembers) {
                                        IconButton(onClick = onRegenerateInviteCode) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = "Regenerate invite code", tint = SecondaryText)
                                        }
                                    }
                                }
                            }
                            if (availableTopics.isNotEmpty()) {
                                HorizontalDivider(color = BorderSlate.copy(alpha = 0.5f))
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text("Topics in this group", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        availableTopics.forEach { topic ->
                                            Surface(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .clickable {
                                                        onDismiss()
                                                        onFilterTopic(topic)
                                                    },
                                                shape = RoundedCornerShape(999.dp),
                                                color = ElectricBlue.copy(alpha = 0.14f),
                                                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.35f)),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                ) {
                                                    Icon(Icons.Rounded.Tag, null, tint = ElectricBlue, modifier = Modifier.size(13.dp))
                                                    Text(topic, style = MaterialTheme.typography.labelSmall, color = ElectricBlue)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            val ipDisplay = conversation.peerIp?.takeIf { it.isNotBlank() }
                                ?: if (isHotspotMode) "Hotspot Peer" else "Local Browser Guest"
                            ProfileInfoRow(
                                primary = ipDisplay,
                                secondary = if (isHotspotMode) {
                                    "Hotspot P2P IP Address (tap to copy)"
                                } else {
                                    "Local Wi-Fi IP Address (tap to copy)"
                                },
                                onClick = {
                                    clipboard.setText(AnnotatedString(ipDisplay))
                                    onInfoCopied("IP address copied")
                                },
                            )
                            HorizontalDivider(color = BorderSlate.copy(alpha = 0.5f))
                            val handle = "@${conversation.peerId ?: "guest"}"
                            ProfileInfoRow(
                                primary = handle,
                                secondary = "Device ID",
                                onClick = {
                                    clipboard.setText(AnnotatedString(handle))
                                    onInfoCopied("Device ID copied")
                                },
                            )
                            if (!conversation.customNickname.isNullOrBlank()) {
                                HorizontalDivider(color = BorderSlate.copy(alpha = 0.5f))
                                ProfileInfoRow(
                                    primary = conversation.title,
                                    secondary = "Original Guest Name",
                                    onClick = {
                                        renameInput = conversation.customNickname
                                        showRenameDialog = true
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Settings card (Notifications, Auto-Delete, Archive, Delete)
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MidnightSurface,
                    border = BorderStroke(1.dp, BorderSlate),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleMute() }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = ElectricBlue,
                                modifier = Modifier.size(21.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Notifications", style = MaterialTheme.typography.bodyMedium, color = PrimaryText)
                                Text(
                                    text = if (conversation.isMuted) "Muted" else "On",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SecondaryText,
                                )
                            }
                            Switch(
                                checked = !conversation.isMuted,
                                onCheckedChange = { onToggleMute() },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MidnightBackground,
                                    checkedTrackColor = ElectricBlue,
                                ),
                            )
                        }
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.5f))
                        ProfileSettingsRow(
                            icon = Icons.Rounded.AutoDelete,
                            label = "Disappearing messages",
                            trailingValue = autoDeleteLabel,
                            tint = WarningAmber,
                            onClick = onOpenAutoDelete,
                        )
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.5f))
                        ProfileSettingsRow(
                            icon = if (conversation.isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                            label = if (conversation.isArchived) "Unarchive chat" else "Archive chat",
                            trailingValue = null,
                            tint = SecondaryText,
                            onClick = onToggleArchive,
                        )
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.5f))
                        ProfileSettingsRow(
                            icon = Icons.Rounded.DeleteOutline,
                            label = if (isGroup) "Delete group" else "Delete chat",
                            trailingValue = null,
                            tint = ErrorRed,
                            labelColor = ErrorRed,
                            onClick = { confirmDelete = true },
                        )
                    }
                }
            }

            // Telegram Shared Media / Files / Voice / Links / Members Tabs
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tabs.forEach { tab ->
                        val count = when (tab) {
                            ProfileMediaTab.MEMBERS -> activeMembers.size
                            ProfileMediaTab.MEDIA -> mediaMessages.size
                            ProfileMediaTab.FILES -> fileMessages.size
                            ProfileMediaTab.VOICE -> voiceMessages.size
                            ProfileMediaTab.LINKS -> sharedLinks.size
                        }
                        val selected = selectedTab == tab
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(role = Role.Tab) { selectedTab = tab },
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) ElectricBlue else MidnightSurface,
                            border = BorderStroke(1.dp, if (selected) ElectricBlue else BorderSlate),
                        ) {
                            Text(
                                text = "${tab.label} ($count)",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) MidnightBackground else PrimaryText,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            when (selectedTab) {
                ProfileMediaTab.MEMBERS -> {
                    if (canManageMembers && addableGuests.isNotEmpty()) {
                        item {
                            OutlinedButton(
                                onClick = { showAddMembers = !showAddMembers },
                                modifier = Modifier.fillMaxWidth(),
                                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.PersonAdd, null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (showAddMembers) "Hide Add Members" else "Add Members (${addableGuests.size})",
                                    color = ElectricBlue,
                                )
                            }
                        }
                    }
                    if (canManageMembers && showAddMembers && addableGuests.isNotEmpty()) {
                        items(addableGuests, key = { "add_${it.peerId}" }) { guest ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onAddMembers(listOf(guest.peerId))
                                        showAddMembers = false
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = MidnightSurface,
                                border = BorderStroke(1.dp, BorderSlate),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(guest.displayName, style = MaterialTheme.typography.bodyMedium, color = PrimaryText)
                                    Text("Add", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = ElectricBlue)
                                }
                            }
                        }
                    }
                    items(activeMembers, key = { "member_${it.id}" }) { member ->
                        ProfileGroupMemberRow(
                            member = member,
                            canManageMembers = canManageMembers,
                            viewerPeerId = viewerPeerId,
                            onPromoteToggle = {
                                val nextRole = if (member.role == ParticipantRole.ADMIN) {
                                    ParticipantRole.MEMBER
                                } else {
                                    ParticipantRole.ADMIN
                                }
                                onSetMemberRole(member.peerId, nextRole)
                            },
                            onMuteToggle = { onSetMemberMuted(member.peerId, !member.isMuted) },
                            onRemove = { onRemoveMember(member.peerId, false) },
                            onBlock = { onRemoveMember(member.peerId, true) },
                        )
                    }
                }

                ProfileMediaTab.MEDIA -> {
                    if (mediaMessages.isEmpty()) {
                        item {
                            ProfileEmptyTabPlaceholder("No photos or videos shared in this chat yet.")
                        }
                    } else {
                        val rows = mediaMessages.chunked(3)
                        items(rows, key = { row -> row.joinToString("_") { it.id } }) { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                rowItems.forEach { msg ->
                                    val att = msg.primaryAttachment
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MidnightSurface)
                                            .border(1.dp, BorderSlate, RoundedCornerShape(12.dp))
                                            .clickable(enabled = att != null) {
                                                att?.let {
                                                    if (msg.messageType == ChatMessageType.VIDEO) onOpenVideo(it)
                                                    else onOpenPhoto(it)
                                                }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (att != null) {
                                            if (msg.messageType == ChatMessageType.VIDEO) {
                                                val thumb = rememberVideoThumbnailBitmap(att.localFilePath)
                                                if (thumb != null) {
                                                    Image(
                                                        bitmap = thumb,
                                                        contentDescription = att.fileName,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayCircleFilled,
                                                    contentDescription = "Play video",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(32.dp),
                                                )
                                            } else {
                                                val bmp = rememberSampledImageBitmap(att.localFilePath, maxDimensionPx = 360)
                                                if (bmp != null) {
                                                    Image(
                                                        bitmap = bmp,
                                                        contentDescription = att.fileName,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                repeat(3 - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                ProfileMediaTab.FILES -> {
                    if (fileMessages.isEmpty()) {
                        item { ProfileEmptyTabPlaceholder("No files or documents shared in this chat yet.") }
                    } else {
                        items(fileMessages, key = { "file_${it.id}" }) { msg ->
                            val att = msg.primaryAttachment ?: return@items
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onOpenDocument(att) },
                                shape = RoundedCornerShape(14.dp),
                                color = MidnightSurface,
                                border = BorderStroke(1.dp, BorderSlate),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Surface(
                                        modifier = Modifier.size(40.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        color = ElectricBlue.copy(alpha = 0.14f),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.Description, null, tint = ElectricBlue, modifier = Modifier.size(22.dp))
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = att.fileName,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = PrimaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${formatProfileBytes(att.sizeBytes)} • ${formatConversationListTime(msg.createdAtMs)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SecondaryText,
                                        )
                                    }
                                    IconButton(onClick = { onSaveAttachment(att) }) {
                                        Icon(Icons.Rounded.Download, contentDescription = "Save file", tint = ElectricBlue)
                                    }
                                }
                            }
                        }
                    }
                }

                ProfileMediaTab.VOICE -> {
                    if (voiceMessages.isEmpty()) {
                        item { ProfileEmptyTabPlaceholder("No voice notes or audio clips in this chat yet.") }
                    } else {
                        items(voiceMessages, key = { "voice_${it.id}" }) { msg ->
                            val att = msg.primaryAttachment ?: return@items
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        onDismiss()
                                        onJumpToMessage(msg.id)
                                    },
                                shape = RoundedCornerShape(14.dp),
                                color = MidnightSurface,
                                border = BorderStroke(1.dp, BorderSlate),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Surface(
                                        modifier = Modifier.size(40.dp),
                                        shape = CircleShape,
                                        color = ElectricBlue.copy(alpha = 0.14f),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.GraphicEq, null, tint = ElectricBlue, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (msg.messageType == ChatMessageType.VOICE) "Voice message" else att.fileName,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = PrimaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${formatAudioDuration(att.durationMs)} • ${msg.senderName} • ${formatConversationListTime(msg.createdAtMs)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SecondaryText,
                                        )
                                    }
                                    Text("Jump", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
                                }
                            }
                        }
                    }
                }

                ProfileMediaTab.LINKS -> {
                    if (sharedLinks.isEmpty()) {
                        item { ProfileEmptyTabPlaceholder("No web links shared in this chat yet.") }
                    } else {
                        items(sharedLinks, key = { "link_${it.first}" }) { (url, msgId, createdAtMs) ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        onDismiss()
                                        onJumpToMessage(msgId)
                                    },
                                shape = RoundedCornerShape(14.dp),
                                color = MidnightSurface,
                                border = BorderStroke(1.dp, BorderSlate),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Surface(
                                        modifier = Modifier.size(38.dp),
                                        shape = CircleShape,
                                        color = ElectricBlue.copy(alpha = 0.14f),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.Link, null, tint = ElectricBlue, modifier = Modifier.size(19.dp))
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = url,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                            color = ElectricBlue,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = formatConversationListTime(createdAtMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SecondaryText,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(url))
                                            onInfoCopied("Link copied")
                                        },
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy link", tint = SecondaryText)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog && !isGroup) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = MidnightSurface,
            titleContentColor = PrimaryText,
            textContentColor = SecondaryText,
            title = { Text("Rename contact") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { if (it.length <= 36) renameInput = it },
                    singleLine = true,
                    label = { Text("Nickname") },
                    modifier = Modifier.fillMaxWidth(),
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
                    onClick = {
                        onRenamePeer(renameInput)
                        showRenameDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = MidnightBackground),
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel", color = SecondaryText) }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = MidnightSurface,
            titleContentColor = PrimaryText,
            textContentColor = SecondaryText,
            title = { Text(if (isGroup) "Delete group?" else "Delete chat?") },
            text = { Text("Permanently remove all messages in \"${conversation.effectiveTitle}\" from this device?") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        onDismiss()
                        onDeleteConversation()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = MidnightBackground),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = SecondaryText) }
            },
        )
    }
}

@Composable
private fun ProfileQuickActionButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (active) ElectricBlue.copy(alpha = 0.16f) else MidnightSurface,
        border = BorderStroke(1.dp, if (active) ElectricBlue.copy(alpha = 0.5f) else BorderSlate),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) ElectricBlue else PrimaryText,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) ElectricBlue else SecondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ProfileInfoRow(
    primary: String,
    secondary: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(text = primary, style = MaterialTheme.typography.bodyMedium, color = PrimaryText)
        Text(text = secondary, style = MaterialTheme.typography.labelSmall, color = SecondaryText)
    }
}

@Composable
private fun ProfileSettingsRow(
    icon: ImageVector,
    label: String,
    trailingValue: String?,
    tint: Color,
    labelColor: Color = PrimaryText,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = labelColor,
            modifier = Modifier.weight(1f),
        )
        if (!trailingValue.isNullOrBlank()) {
            Text(
                text = trailingValue,
                style = MaterialTheme.typography.labelMedium,
                color = SecondaryText,
            )
        }
    }
}

@Composable
private fun ProfileEmptyTabPlaceholder(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = SecondaryText,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 22.dp, horizontal = 16.dp),
        )
    }
}

@Composable
private fun ProfileGroupMemberRow(
    member: ChatParticipant,
    canManageMembers: Boolean,
    viewerPeerId: String,
    onPromoteToggle: () -> Unit,
    onMuteToggle: () -> Unit,
    onRemove: () -> Unit,
    onBlock: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val isHost = member.peerId == ChatIds.HOST_PEER_ID || member.role == ParticipantRole.HOST

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ChatAvatar(
                title = member.displayName,
                colorIndex = member.avatarColorIndex,
                isOnline = member.isOnline || isHost,
                size = 38.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (member.peerId == viewerPeerId) "${member.displayName} (You)" else member.displayName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = PrimaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val roleColor = when (member.role) {
                        ParticipantRole.HOST -> ElectricBlue
                        ParticipantRole.ADMIN -> SuccessGreen
                        ParticipantRole.MEMBER -> SecondaryText
                    }
                    Text(text = member.role.name, style = MaterialTheme.typography.labelSmall, color = roleColor)
                    if (member.isMuted) {
                        Text(text = "• Muted", style = MaterialTheme.typography.labelSmall, color = WarningAmber)
                    }
                }
            }
            if (canManageMembers && !isHost && member.peerId != viewerPeerId) {
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Member actions", tint = SecondaryText)
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = MidnightElevatedSurface,
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (member.role == ParticipantRole.ADMIN) "Demote to Member" else "Make Admin",
                                    color = PrimaryText,
                                )
                            },
                            leadingIcon = { Icon(Icons.Rounded.AdminPanelSettings, null, tint = ElectricBlue) },
                            onClick = {
                                menuOpen = false
                                onPromoteToggle()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(if (member.isMuted) "Unmute" else "Mute in group", color = PrimaryText) },
                            leadingIcon = {
                                Icon(
                                    if (member.isMuted) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                                    null,
                                    tint = WarningAmber,
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onMuteToggle()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Remove from group", color = ErrorRed) },
                            leadingIcon = { Icon(Icons.Rounded.PersonRemove, null, tint = ErrorRed) },
                            onClick = {
                                menuOpen = false
                                onRemove()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Remove & Block", color = ErrorRed) },
                            leadingIcon = { Icon(Icons.Rounded.Block, null, tint = ErrorRed) },
                            onClick = {
                                menuOpen = false
                                onBlock()
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun formatProfileBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format("%.1f MB", mb)
    return String.format("%.2f GB", mb / 1024.0)
}

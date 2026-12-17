package com.example.ui.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PlayCircleFilled
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chat.model.ChatAttachment
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatMessageStatus
import com.example.chat.model.ChatMessageType
import com.example.chat.model.ChatPreferences
import com.example.chat.model.ChatStickers
import com.example.p2p.P2pTransferDirection
import com.example.p2p.P2pTransferItem
import com.example.p2p.P2pTransferStatus
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MidnightElevatedSurface
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val TelegramOutgoingBubbleColor = Color(0xFF1A3A63)

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun MessageBubbleRow(
    message: ChatMessage,
    isGroupedWithNext: Boolean,
    isHighlighted: Boolean,
    isSelected: Boolean,
    selectionMode: Boolean,
    searchHighlight: String,
    showSenderName: Boolean = false,
    chatPreferences: ChatPreferences = ChatPreferences(),
    viewerPeerId: String = ChatIds.HOST_PEER_ID,
    attachmentTransfer: P2pTransferItem? = null,
    onCancelAttachmentTransfer: (String) -> Unit = {},
    onRetryAttachmentDownload: (ChatAttachment) -> Unit = {},
    onRetryFailedMessage: (ChatMessage) -> Unit = {},
    onTapTopic: ((String) -> Unit)? = null,
    onQuickReply: (() -> Unit)? = null,
    onToggleSelect: () -> Unit,
    onOpenActions: () -> Unit,
    onJumpToReply: (String) -> Unit,
    onToggleReaction: (String) -> Unit,
    onOpenPhoto: (ChatAttachment) -> Unit,
    onOpenVideo: (ChatAttachment) -> Unit,
    onOpenViewOnce: (ChatAttachment) -> Unit,
    onOpenDocument: (ChatAttachment) -> Unit,
    onSaveAttachment: (ChatAttachment) -> Unit,
) {
    if (message.messageType == ChatMessageType.SYSTEM) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp, horizontal = 12.dp)
                .testTag("chat_system_msg_${message.id}"),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MidnightElevatedSurface.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, BorderSlate),
            ) {
                Text(
                    text = message.body,
                    style = MaterialTheme.typography.labelSmall,
                    color = SecondaryText,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
        return
    }

    val isOutgoing = message.senderId == viewerPeerId
    val highlightColor by animateColorAsState(
        targetValue = when {
            isSelected -> ElectricBlue.copy(alpha = 0.20f)
            isHighlighted -> WarningAmber.copy(alpha = 0.22f)
            else -> Color.Transparent
        },
        label = "msg_row_highlight",
    )

    val bubbleShape = chatBubbleCornerShape(
        style = chatPreferences.style,
        isOutgoing = isOutgoing,
        isGroupedWithNext = isGroupedWithNext,
    )

    val groupedReactions = message.reactions
        .groupBy { it.emoji }
        .entries
        .map { (emoji, list) ->
            Triple(emoji, list.size, list.any { it.actorId == viewerPeerId })
        }

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val swipeOffsetPx = remember(message.id) { Animatable(0f) }
    val replyTriggerPx = with(density) { 52.dp.toPx() }
    val maxSwipePx = with(density) { 74.dp.toPx() }
    var triggeredHaptic by remember(message.id) { mutableStateOf(false) }

    val canSwipeReply = !selectionMode && !message.isDeleted && onQuickReply != null
    val swipeFraction = (abs(swipeOffsetPx.value) / replyTriggerPx).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (canSwipeReply) {
                    Modifier.pointerInput(message.id, selectionMode, message.isDeleted) {
                        detectHorizontalDragGestures(
                            onDragStart = { triggeredHaptic = false },
                            onHorizontalDrag = { _, dragAmount ->
                                val next = (swipeOffsetPx.value + dragAmount).coerceIn(-maxSwipePx, 0f)
                                scope.launch { swipeOffsetPx.snapTo(next) }
                                if (!triggeredHaptic && abs(next) >= replyTriggerPx) {
                                    triggeredHaptic = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            },
                            onDragEnd = {
                                val fireReply = abs(swipeOffsetPx.value) >= replyTriggerPx
                                scope.launch {
                                    swipeOffsetPx.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                                }
                                if (fireReply) onQuickReply.invoke()
                            },
                            onDragCancel = {
                                scope.launch {
                                    swipeOffsetPx.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                                }
                            },
                        )
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        if (swipeFraction > 0.05f) {
            Surface(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp)
                    .size(34.dp)
                    .graphicsLayer {
                        alpha = swipeFraction
                        val scale = 0.65f + (0.35f * swipeFraction)
                        scaleX = scale
                        scaleY = scale
                    },
                shape = CircleShape,
                color = if (swipeFraction >= 1f) ElectricBlue else MidnightElevatedSurface,
                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = null,
                        tint = if (swipeFraction >= 1f) MidnightSurface else ElectricBlue,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(swipeOffsetPx.value.roundToInt(), 0) }
                .background(highlightColor, RoundedCornerShape(14.dp))
                .padding(
                    start = 2.dp,
                    end = 2.dp,
                    bottom = if (isGroupedWithNext) 2.dp else 6.dp,
                ),
            horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (isOutgoing) Arrangement.End else Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectionMode) {
                    Icon(
                        imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = if (isSelected) "Selected" else "Not selected",
                        tint = if (isSelected) ElectricBlue else SecondaryText,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(22.dp)
                            .clickable { onToggleSelect() },
                    )
                }

                if (message.messageType == ChatMessageType.STICKER && !message.isDeleted) {
                    val sticker = ChatStickers.findById(message.body)
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .combinedClickable(
                                onClick = { if (selectionMode) onToggleSelect() else onOpenActions() },
                                onLongClick = onOpenActions,
                            ),
                        shape = RoundedCornerShape(20.dp),
                        color = if (sticker != null) Color(sticker.accentHex).copy(alpha = 0.14f) else MidnightSurface,
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = sticker?.emoji ?: message.body,
                                style = MaterialTheme.typography.displaySmall,
                            )
                            if (sticker != null) {
                                Text(sticker.label, style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                            }
                            BubbleFooterMeta(message = message, isOutgoing = isOutgoing)
                        }
                    }
                } else {
                    Surface(
                        modifier = Modifier
                            .widthIn(max = 315.dp)
                            .clip(bubbleShape)
                            .combinedClickable(
                                onClick = { if (selectionMode) onToggleSelect() else onOpenActions() },
                                onLongClick = onOpenActions,
                            )
                            .testTag("chat_bubble_${message.id}"),
                        shape = bubbleShape,
                        color = if (message.isDeleted) {
                            MidnightSurface.copy(alpha = 0.65f)
                        } else if (isOutgoing) {
                            TelegramOutgoingBubbleColor
                        } else {
                            MidnightSurface
                        },
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (message.isDeleted) BorderSlate else if (isOutgoing) ElectricBlue.copy(alpha = 0.34f) else BorderSlate,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (showSenderName && !isOutgoing && !message.isDeleted) {
                                Text(
                                    text = message.senderName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = ElectricBlue,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            if (!message.isDeleted && !message.topicName.isNullOrBlank()) {
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .then(
                                            if (onTapTopic != null) {
                                                Modifier.clickable { onTapTopic(message.topicName) }
                                            } else {
                                                Modifier
                                            },
                                        ),
                                    shape = RoundedCornerShape(999.dp),
                                    color = ElectricBlue.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.35f)),
                                ) {
                                    Text(
                                        text = "#${message.topicName}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = ElectricBlue,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }

                            if (!message.isDeleted && !message.forwardedFromName.isNullOrBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Forward,
                                        contentDescription = null,
                                        tint = ElectricBlue,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = "Forwarded from ${message.forwardedFromName}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontStyle = FontStyle.Italic),
                                        color = ElectricBlue,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            if (!message.isDeleted && !message.replyToMessageId.isNullOrBlank()) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(9.dp))
                                        .clickable { onJumpToReply(message.replyToMessageId) },
                                    shape = RoundedCornerShape(9.dp),
                                    color = MidnightElevatedSurface.copy(alpha = 0.72f),
                                ) {
                                    Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .fillMaxHeight()
                                                .background(ElectricBlue),
                                        )
                                        Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)) {
                                            Text(
                                                text = message.replySenderName ?: "Message",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = ElectricBlue,
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = message.replyPreviewText ?: "Original message",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = SecondaryText,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }

                            if (message.isDeleted) {
                                Text(
                                    text = "This message was deleted",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                                    color = SecondaryText,
                                )
                            } else {
                                val att = message.primaryAttachment
                                if (att != null) {
                                    BubbleAttachmentContent(
                                        message = message,
                                        attachment = att,
                                        isOutgoing = isOutgoing,
                                        transfer = attachmentTransfer,
                                        onCancelTransfer = onCancelAttachmentTransfer,
                                        onRetryDownload = onRetryAttachmentDownload,
                                        onRetryMessage = { onRetryFailedMessage(message) },
                                        onOpenPhoto = onOpenPhoto,
                                        onOpenVideo = onOpenVideo,
                                        onOpenViewOnce = onOpenViewOnce,
                                        onOpenDocument = onOpenDocument,
                                        onSaveAttachment = onSaveAttachment,
                                    )
                                }

                                if (message.body.isNotBlank()) {
                                    val annotated = ChatMarkdownParser.buildAnnotatedString(
                                        input = message.body,
                                        highlightQuery = searchHighlight,
                                    )
                                    Text(
                                        text = annotated,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontSize = (15f * chatPreferences.fontScale).sp,
                                            lineHeight = (21f * chatPreferences.fontScale).sp,
                                        ),
                                        color = PrimaryText,
                                    )
                                }

                                if (isOutgoing && message.status == ChatMessageStatus.FAILED) {
                                    Surface(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(role = Role.Button) { onRetryFailedMessage(message) }
                                            .testTag("chat_retry_msg_${message.id}"),
                                        shape = RoundedCornerShape(10.dp),
                                        color = ErrorRed.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.45f)),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = "Retry sending",
                                                tint = ErrorRed,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Text(
                                                text = "Not sent • Tap to retry",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = ErrorRed,
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.align(Alignment.End),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BubbleFooterMeta(message = message, isOutgoing = isOutgoing)
                            }
                        }
                    }
                }
            }

            if (!message.isDeleted && groupedReactions.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    groupedReactions.forEach { (emoji, count, mine) ->
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(role = Role.Button) { onToggleReaction(emoji) },
                            shape = RoundedCornerShape(999.dp),
                            color = if (mine) ElectricBlue.copy(alpha = 0.20f) else MidnightElevatedSurface,
                            border = BorderStroke(1.dp, if (mine) ElectricBlue else BorderSlate),
                        ) {
                            Text(
                                text = if (count > 1) "$emoji $count" else emoji,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (mine) ElectricBlue else PrimaryText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BubbleAttachmentContent(
    message: ChatMessage,
    attachment: ChatAttachment,
    isOutgoing: Boolean,
    transfer: P2pTransferItem? = null,
    onCancelTransfer: (String) -> Unit = {},
    onRetryDownload: (ChatAttachment) -> Unit = {},
    onRetryMessage: () -> Unit = {},
    onOpenPhoto: (ChatAttachment) -> Unit,
    onOpenVideo: (ChatAttachment) -> Unit,
    onOpenViewOnce: (ChatAttachment) -> Unit,
    onOpenDocument: (ChatAttachment) -> Unit,
    onSaveAttachment: (ChatAttachment) -> Unit,
) {
    val isActiveTransfer = transfer != null && (
        transfer.status == P2pTransferStatus.QUEUED ||
            transfer.status == P2pTransferStatus.TRANSFERRING ||
            transfer.status == P2pTransferStatus.VERIFYING_HASH ||
            transfer.status == P2pTransferStatus.PAUSED
        )
    val isMissingIncomingFile = !isOutgoing && attachment.localFilePath.isBlank()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (attachment.isViewOnce) {
            val canOpenIncoming = !isOutgoing && !attachment.viewedByPeer && !isMissingIncomingFile
            val canDownloadViewOnce = isMissingIncomingFile && !attachment.viewedByPeer && !isActiveTransfer
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = canOpenIncoming || canDownloadViewOnce) {
                        if (canDownloadViewOnce) onRetryDownload(attachment) else onOpenViewOnce(attachment)
                    },
                shape = RoundedCornerShape(12.dp),
                color = MidnightElevatedSurface,
                border = BorderStroke(1.dp, if (canOpenIncoming || canDownloadViewOnce) WarningAmber else BorderSlate),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (attachment.viewedByPeer) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = null,
                        tint = if (canOpenIncoming || canDownloadViewOnce) WarningAmber else SecondaryText,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                attachment.viewedByPeer -> "Opened view-once media"
                                isOutgoing -> "View-once ${if (message.messageType == ChatMessageType.VIDEO) "video" else "photo"} sent"
                                canDownloadViewOnce -> "Tap to download view-once media"
                                else -> "Tap to view once"
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = if (canOpenIncoming || canDownloadViewOnce) WarningAmber else SecondaryText,
                        )
                        Text(
                            text = if (attachment.viewedByPeer) "Expired" else formatBytesCompact(attachment.sizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = SecondaryText,
                        )
                    }
                }
            }
        } else if (isMissingIncomingFile && !(message.messageType == ChatMessageType.VOICE || message.messageType == ChatMessageType.AUDIO)) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !isActiveTransfer) { onRetryDownload(attachment) }
                    .testTag("chat_download_attachment_${attachment.id}"),
                shape = RoundedCornerShape(12.dp),
                color = MidnightElevatedSurface,
                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.4f)),
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Download attachment",
                        tint = ElectricBlue,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = attachment.fileName,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = PrimaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (isActiveTransfer) {
                                "Downloading • ${formatBytesCompact(attachment.sizeBytes)}"
                            } else {
                                "Tap to download • ${formatBytesCompact(attachment.sizeBytes)}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricBlue,
                        )
                    }
                }
            }
        } else {
            when (message.messageType) {
                ChatMessageType.IMAGE, ChatMessageType.GIF -> {
                    val bitmap = rememberSampledImageBitmap(attachment.localFilePath, maxDimensionPx = 680)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MidnightElevatedSurface)
                            .clickable { onOpenPhoto(attachment) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = attachment.fileName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(attachment.fileName, style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                        }
                        if (message.messageType == ChatMessageType.GIF) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(8.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = Color.Black.copy(alpha = 0.65f),
                            ) {
                                Text(
                                    "GIF",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }

                ChatMessageType.VIDEO -> {
                    val thumb = rememberVideoThumbnailBitmap(attachment.localFilePath)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(185.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MidnightElevatedSurface)
                            .clickable { onOpenVideo(attachment) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (thumb != null) {
                            Image(
                                bitmap = thumb,
                                contentDescription = attachment.fileName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.62f),
                            modifier = Modifier.size(52.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayCircleFilled,
                                    contentDescription = "Play video",
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp),
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.68f),
                        ) {
                            Text(
                                text = "${attachment.fileName} • ${formatBytesCompact(attachment.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }

                ChatMessageType.VOICE, ChatMessageType.AUDIO -> {
                    if (isMissingIncomingFile) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !isActiveTransfer) { onRetryDownload(attachment) },
                            shape = RoundedCornerShape(12.dp),
                            color = MidnightElevatedSurface,
                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.4f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = "Download audio", tint = ElectricBlue, modifier = Modifier.size(20.dp))
                                Text(
                                    text = if (isActiveTransfer) "Downloading audio..." else "Tap to download audio (${formatBytesCompact(attachment.sizeBytes)})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ElectricBlue,
                                )
                            }
                        }
                    } else {
                        ChatVoicePlayerBubble(
                            localFilePath = attachment.localFilePath,
                            fallbackDurationMs = attachment.durationMs,
                            label = if (message.messageType == ChatMessageType.VOICE) "Voice message" else attachment.fileName,
                            isOutgoing = isOutgoing,
                        )
                    }
                }

                else -> {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenDocument(attachment) },
                        shape = RoundedCornerShape(12.dp),
                        color = MidnightElevatedSurface,
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                tint = ElectricBlue,
                                modifier = Modifier.size(28.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = attachment.fileName,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = PrimaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = formatBytesCompact(attachment.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SecondaryText,
                                )
                            }
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickable { onSaveAttachment(attachment) },
                                shape = CircleShape,
                                color = MidnightSurface,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Download, contentDescription = "Save file", tint = ElectricBlue, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (transfer != null && transfer.status != P2pTransferStatus.COMPLETED) {
            val pct = (transfer.progressFraction * 100f).roundToInt().coerceIn(0, 100)
            val statusColor = when (transfer.status) {
                P2pTransferStatus.FAILED, P2pTransferStatus.CANCELLED -> ErrorRed
                P2pTransferStatus.VERIFYING_HASH -> SuccessGreen
                P2pTransferStatus.PAUSED -> WarningAmber
                else -> ElectricBlue
            }
            val label = when (transfer.status) {
                P2pTransferStatus.QUEUED -> "Queued..."
                P2pTransferStatus.TRANSFERRING -> if (transfer.direction == P2pTransferDirection.SEND) "Sending $pct%" else "Downloading $pct%"
                P2pTransferStatus.VERIFYING_HASH -> "Verifying integrity..."
                P2pTransferStatus.PAUSED -> "Paused ($pct%)"
                P2pTransferStatus.FAILED -> transfer.errorMessage ?: "Transfer failed"
                P2pTransferStatus.CANCELLED -> "Transfer cancelled"
                P2pTransferStatus.COMPLETED -> "Completed"
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("chat_attachment_transfer_${attachment.id}"),
                shape = RoundedCornerShape(10.dp),
                color = MidnightElevatedSurface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.42f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = statusColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isActiveTransfer) {
                            LinearProgressIndicator(
                                progress = { transfer.progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = statusColor,
                                trackColor = MidnightSurface,
                            )
                        }
                    }
                    if (transfer.canCancel) {
                        IconButton(
                            onClick = { onCancelTransfer(transfer.id) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("chat_cancel_transfer_${attachment.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancel transfer",
                                tint = ErrorRed,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else if (transfer.canRetry) {
                        IconButton(
                            onClick = {
                                if (isOutgoing) onRetryMessage() else onRetryDownload(attachment)
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("chat_retry_transfer_${attachment.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Retry transfer",
                                tint = ElectricBlue,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BubbleFooterMeta(
    message: ChatMessage,
    isOutgoing: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (message.isPinned) {
            Icon(Icons.Rounded.PushPin, contentDescription = "Pinned", tint = ElectricBlue, modifier = Modifier.size(12.dp))
        }
        if (message.isSilent) {
            Icon(Icons.Rounded.NotificationsOff, contentDescription = "Silent", tint = SecondaryText, modifier = Modifier.size(12.dp))
        }
        if (message.expiresAtMs != null) {
            Icon(Icons.Rounded.AutoDelete, contentDescription = "Disappearing", tint = WarningAmber, modifier = Modifier.size(12.dp))
        }
        if (message.status == ChatMessageStatus.SCHEDULED) {
            Text(
                text = if (message.sendWhenOnline) "When online" else "Scheduled ${formatChatTimestamp(message.scheduledForMs ?: message.createdAtMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricBlue,
            )
        } else {
            if (message.isEdited && !message.isDeleted) {
                Text("edited", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
            }
            Text(
                text = formatChatTimestamp(message.createdAtMs),
                style = MaterialTheme.typography.labelSmall,
                color = SecondaryText,
            )
        }
        if (isOutgoing) {
            MessageStatusIcon(status = message.status)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageActionSheetDialog(
    message: ChatMessage,
    viewerPeerId: String = ChatIds.HOST_PEER_ID,
    onDismiss: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onTogglePin: () -> Unit,
    onForward: () -> Unit,
    onEnterSelectMode: () -> Unit,
    onSaveAttachment: (ChatAttachment) -> Unit,
    onDeleteForSelf: () -> Unit,
    onDeleteForEveryone: () -> Unit,
) {
    val isMine = message.senderId == viewerPeerId
    val canEdit = isMine && !message.isDeleted && message.messageType == ChatMessageType.TEXT && message.attachments.isEmpty()
    val savableAtt = message.primaryAttachment?.takeIf { !message.isDeleted && !it.isViewOnce && it.localFilePath.isNotBlank() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!message.isDeleted) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MidnightElevatedSurface,
                    border = BorderStroke(1.dp, BorderSlate),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ChatStickers.quickReactions.forEach { emoji ->
                            val reacted = message.reactions.any { it.actorId == viewerPeerId && it.emoji == emoji }
                            Surface(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        onReact(emoji)
                                        onDismiss()
                                    },
                                shape = CircleShape,
                                color = if (reacted) ElectricBlue.copy(alpha = 0.25f) else MidnightSurface,
                                border = BorderStroke(1.dp, if (reacted) ElectricBlue else BorderSlate),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(emoji, style = MaterialTheme.typography.titleLarge)
                                }
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "Deleted message",
                    style = MaterialTheme.typography.titleMedium,
                    color = PrimaryText,
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MidnightElevatedSurface,
                border = BorderStroke(1.dp, BorderSlate),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    if (!message.isDeleted) {
                        ActionSheetRow(Icons.AutoMirrored.Rounded.Reply, "Reply", ElectricBlue) {
                            onDismiss(); onReply()
                        }
                        if (canEdit) {
                            ActionSheetRow(Icons.Rounded.Edit, "Edit", ElectricBlue) {
                                onDismiss(); onEdit()
                            }
                        }
                        if (message.body.isNotBlank() && message.messageType != ChatMessageType.STICKER) {
                            ActionSheetRow(Icons.Rounded.ContentCopy, "Copy text", PrimaryText) {
                                onDismiss(); onCopy()
                            }
                        }
                        ActionSheetRow(
                            Icons.Rounded.PushPin,
                            if (message.isPinned) "Unpin message" else "Pin message",
                            ElectricBlue,
                        ) {
                            onDismiss(); onTogglePin()
                        }
                        ActionSheetRow(Icons.AutoMirrored.Rounded.Forward, "Forward", PrimaryText) {
                            onDismiss(); onForward()
                        }
                        ActionSheetRow(Icons.Rounded.CheckCircle, "Select messages", PrimaryText) {
                            onDismiss(); onEnterSelectMode()
                        }
                        if (savableAtt != null) {
                            ActionSheetRow(Icons.Rounded.Download, "Save ${savableAtt.fileName}", ElectricBlue) {
                                onDismiss(); onSaveAttachment(savableAtt)
                            }
                        }
                        HorizontalDivider(color = BorderSlate.copy(alpha = 0.7f), modifier = Modifier.padding(vertical = 4.dp))
                    }
                    ActionSheetRow(Icons.Rounded.DeleteOutline, "Delete for me", ErrorRed) {
                        onDismiss(); onDeleteForSelf()
                    }
                    if (isMine && !message.isDeleted) {
                        ActionSheetRow(Icons.Rounded.DeleteOutline, "Delete for everyone", ErrorRed) {
                            onDismiss(); onDeleteForEveryone()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionSheetRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (tint == ErrorRed) ErrorRed else PrimaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatBytesCompact(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format("%.1f MB", mb)
    return String.format("%.2f GB", mb / 1024.0)
}

package com.example.ui.chat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.chat.model.ChatAttachment
import com.example.chat.model.ChatConversation
import com.example.chat.model.ChatStickers
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightElevatedSurface
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.WarningAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

private val CommonEmojis = listOf(
    "😀", "😂", "🥰", "😍", "😎", "🤩", "🤔", "😮",
    "😢", "😭", "😡", "🙏", "👍", "👎", "👏", "🙌",
    "❤️", "💔", "🔥", "✨", "🎉", "💯", "🚀", "☕",
    "🎧", "📸", "🎬", "📁", "🔒", "⏱️", "📍", "✅",
)

@Composable
fun rememberSampledImageBitmap(
    localFilePath: String,
    maxDimensionPx: Int = 720,
): ImageBitmap? {
    val state by produceState<ImageBitmap?>(initialValue = null, localFilePath, maxDimensionPx) {
        value = withContext(Dispatchers.IO) {
            decodeSampledBitmap(localFilePath, maxDimensionPx)?.asImageBitmap()
        }
    }
    return state
}

@Composable
fun rememberVideoThumbnailBitmap(localFilePath: String): ImageBitmap? {
    val state by produceState<ImageBitmap?>(initialValue = null, localFilePath) {
        value = withContext(Dispatchers.IO) {
            val file = File(localFilePath)
            if (!file.exists()) return@withContext null
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.asImageBitmap()
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
    }
    return state
}

private fun decodeSampledBitmap(path: String, reqMaxPx: Int): Bitmap? {
    val file = File(path)
    if (!file.exists() || !file.isFile) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        var inSampleSize = 1
        while ((w / inSampleSize) > reqMaxPx || (h / inSampleSize) > reqMaxPx) {
            inSampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    } catch (_: Exception) {
        null
    }
}

@Composable
fun ChatPhotoGalleryDialog(
    attachments: List<ChatAttachment>,
    initialIndex: Int,
    onDismiss: () -> Unit,
    onSaveAttachment: (ChatAttachment) -> Unit,
) {
    if (attachments.isEmpty()) return
    var currentIndex by remember(attachments, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, attachments.lastIndex))
    }
    val current = attachments[currentIndex]
    val bitmap = rememberSampledImageBitmap(current.localFilePath, maxDimensionPx = 1920)
    var scale by remember(current.id) { mutableFloatStateOf(1f) }
    var offset by remember(current.id) { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(current.id) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4.5f)
                            scale = newScale
                            offset = if (newScale > 1.02f) offset + pan else Offset.Zero
                        }
                    }
                    .pointerInput(current.id) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.1f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.4f
                                }
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = current.fileName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            },
                    )
                } else {
                    Text("Unable to load image", color = SecondaryText)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close viewer", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = current.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (attachments.size > 1) {
                        Text(
                            text = "${currentIndex + 1} of ${attachments.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SecondaryText,
                        )
                    }
                }
                IconButton(onClick = { onSaveAttachment(current) }) {
                    Icon(Icons.Rounded.Download, contentDescription = "Save image", tint = ElectricBlue)
                }
            }

            if (attachments.size > 1) {
                if (currentIndex > 0) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 10.dp)
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { currentIndex -= 1 },
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = CircleShape,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous", tint = Color.White)
                        }
                    }
                }
                if (currentIndex < attachments.lastIndex) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 10.dp)
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { currentIndex += 1 },
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = CircleShape,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next", tint = Color.White)
                        }
                    }
                }
            }

            if (current.caption.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Color.Black.copy(alpha = 0.68f))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = current.caption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
fun ChatViewOnceDialog(
    attachment: ChatAttachment,
    onCloseAndExpire: () -> Unit,
) {
    val isVideo = attachment.mimeType.startsWith("video/")
    val bitmap = if (!isVideo) rememberSampledImageBitmap(attachment.localFilePath, maxDimensionPx = 1920) else null

    Dialog(
        onDismissRequest = onCloseAndExpire,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                if (isVideo) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                val controller = MediaController(ctx)
                                controller.setAnchorView(this)
                                setMediaController(controller)
                                setVideoPath(attachment.localFilePath)
                                start()
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = "View once media",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text("View-once media expired", color = SecondaryText)
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                color = Color.Black.copy(alpha = 0.7f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Visibility, contentDescription = null, tint = WarningAmber)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("View-once media", style = MaterialTheme.typography.titleSmall, color = Color.White)
                        Text(
                            "Deletes automatically when you close this screen",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarningAmber,
                        )
                    }
                    IconButton(onClick = onCloseAndExpire) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close and delete", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
fun ChatVideoPlayerDialog(
    attachment: ChatAttachment,
    onDismiss: () -> Unit,
    onOpenExternal: () -> Unit,
    onSave: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        val controller = MediaController(ctx)
                        controller.setAnchorView(this)
                        setMediaController(controller)
                        setVideoPath(attachment.localFilePath)
                        setOnPreparedListener { mp ->
                            mp.isLooping = false
                            start()
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .align(Alignment.Center),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close video", tint = Color.White)
                }
                Text(
                    text = attachment.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onSave) {
                    Icon(Icons.Rounded.Download, contentDescription = "Save video", tint = ElectricBlue)
                }
                IconButton(onClick = onOpenExternal) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open externally", tint = Color.White)
                }
            }
        }
    }
}

@Composable
fun ChatEmojiStickerTray(
    onPickEmoji: (String) -> Unit,
    onPickSticker: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by remember { mutableIntStateOf(0) }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp)
            .testTag("chat_emoji_sticker_tray"),
        color = MidnightSurface,
        border = BorderStroke(1.dp, BorderSlate),
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            TabRow(
                selectedTabIndex = tab,
                containerColor = MidnightSurface,
                contentColor = ElectricBlue,
            ) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Stickers") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Emojis") })
            }
            if (tab == 0) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(ChatStickers.catalog, key = { it.id }) { sticker ->
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onPickSticker(sticker.id) },
                            shape = RoundedCornerShape(14.dp),
                            color = Color(sticker.accentHex).copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color(sticker.accentHex).copy(alpha = 0.35f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(sticker.emoji, style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    sticker.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PrimaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(8),
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(CommonEmojis) { emoji ->
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onPickEmoji(emoji) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(emoji, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChatMediaPreSendDialog(
    uris: List<Uri>,
    isGroup: Boolean = false,
    initialTopic: String? = null,
    onDismiss: () -> Unit,
    onConfirmSend: (caption: String, topicName: String?, isViewOnce: Boolean, isSilent: Boolean, sendWhenOnline: Boolean) -> Unit,
) {
    var caption by remember { mutableStateOf("") }
    var topicInput by remember(initialTopic) { mutableStateOf(initialTopic.orEmpty()) }
    var isViewOnce by remember { mutableStateOf(false) }
    var isSilent by remember { mutableStateOf(false) }
    var sendWhenOnline by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightSurface,
        titleContentColor = PrimaryText,
        textContentColor = SecondaryText,
        title = { Text("Send ${uris.size} attachment${if (uris.size == 1) "" else "s"}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = caption,
                    onValueChange = { if (it.length <= 1500) caption = it },
                    label = { Text("Caption (optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricBlue,
                        unfocusedBorderColor = BorderSlate,
                        focusedTextColor = PrimaryText,
                        unfocusedTextColor = PrimaryText,
                    ),
                )
                if (isGroup) {
                    OutlinedTextField(
                        value = topicInput,
                        onValueChange = { if (it.length <= 24) topicInput = it.replace("\n", "") },
                        label = { Text("Topic tag (optional)") },
                        placeholder = { Text("e.g. Photos, Notes") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricBlue,
                            unfocusedBorderColor = BorderSlate,
                            focusedTextColor = PrimaryText,
                            unfocusedTextColor = PrimaryText,
                        ),
                    )
                }
                OptionCheckRow("View once (photos & videos)", isViewOnce) { isViewOnce = it }
                OptionCheckRow("Send silently", isSilent) { isSilent = it }
                OptionCheckRow("Send when Guest is online", sendWhenOnline) { sendWhenOnline = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val topic = topicInput.trim().takeIf { it.isNotEmpty() }
                    onConfirmSend(caption, topic, isViewOnce, isSilent, sendWhenOnline)
                },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = MidnightBackground),
            ) {
                Text("Send")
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
private fun OptionCheckRow(
    label: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onToggle(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onToggle,
            colors = CheckboxDefaults.colors(checkedColor = ElectricBlue),
        )
        Text(label, style = MaterialTheme.typography.bodyMedium, color = PrimaryText)
    }
}

@Composable
fun ChatSendOptionsDialog(
    hasDraftText: Boolean,
    isGroup: Boolean = false,
    initialTopic: String? = null,
    onDismiss: () -> Unit,
    onSendWithTopic: (String?) -> Unit = {},
    onSendSilent: (String?) -> Unit,
    onSendWhenOnline: (String?) -> Unit,
    onScheduleAt: (Long, String?) -> Unit,
) {
    var topicInput by remember(initialTopic) { mutableStateOf(initialTopic.orEmpty()) }
    val cleanTopic = topicInput.trim().takeIf { it.isNotEmpty() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightSurface,
        titleContentColor = PrimaryText,
        textContentColor = SecondaryText,
        title = { Text("Delivery & topic options") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isGroup) {
                    OutlinedTextField(
                        value = topicInput,
                        onValueChange = { if (it.length <= 24) topicInput = it.replace("\n", "") },
                        label = { Text("Topic tag (optional)") },
                        placeholder = { Text("e.g. Updates, Questions") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricBlue,
                            unfocusedBorderColor = BorderSlate,
                            focusedTextColor = PrimaryText,
                            unfocusedTextColor = PrimaryText,
                        ),
                    )
                }
                if (!hasDraftText) {
                    Text("Type a message first to schedule or send silently.", style = MaterialTheme.typography.bodySmall)
                } else {
                    if (isGroup && cleanTopic != null) {
                        Button(
                            onClick = { onSendWithTopic(cleanTopic) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = MidnightBackground),
                        ) {
                            Text("Send now in #$cleanTopic")
                        }
                    }
                    OutlinedButton(
                        onClick = { onSendSilent(cleanTopic) },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Icon(Icons.Rounded.NotificationsOff, null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Send silently", color = PrimaryText)
                    }
                    OutlinedButton(
                        onClick = { onSendWhenOnline(cleanTopic) },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Icon(Icons.Rounded.Wifi, null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Send when Guest comes online", color = PrimaryText)
                    }
                    Text("Schedule for later", style = MaterialTheme.typography.labelMedium, color = SecondaryText)
                    val presets = listOf(
                        "In 5 minutes" to System.currentTimeMillis() + 5 * 60_000L,
                        "In 15 minutes" to System.currentTimeMillis() + 15 * 60_000L,
                        "In 1 hour" to System.currentTimeMillis() + 60 * 60_000L,
                        "Tomorrow 9:00 AM" to nextNineAmMs(),
                    )
                    presets.forEach { (label, targetMs) ->
                        OutlinedButton(
                            onClick = { onScheduleAt(targetMs, cleanTopic) },
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Icon(Icons.Rounded.Schedule, null, tint = WarningAmber, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(label, color = PrimaryText)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = SecondaryText)
            }
        },
    )
}

@Composable
fun ChatForwardDialog(
    conversations: List<ChatConversation>,
    onDismiss: () -> Unit,
    onSelectConversation: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightSurface,
        titleContentColor = PrimaryText,
        textContentColor = SecondaryText,
        title = { Text("Forward to...") },
        text = {
            if (conversations.isEmpty()) {
                Text("No conversations available.")
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(conversations, key = { it.id }) { conv ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectConversation(conv.id) },
                            shape = RoundedCornerShape(14.dp),
                            color = MidnightElevatedSurface,
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ChatAvatar(
                                    title = conv.effectiveTitle,
                                    colorIndex = conv.avatarColorIndex,
                                    isOnline = conv.isOnline,
                                    size = 38.dp,
                                )
                                Text(
                                    text = conv.effectiveTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = PrimaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = SecondaryText) }
        },
    )
}

@Composable
fun ChatAutoDeleteDialog(
    currentSeconds: Int,
    onDismiss: () -> Unit,
    onSelectSeconds: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightSurface,
        titleContentColor = PrimaryText,
        textContentColor = SecondaryText,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoDelete, null, tint = ElectricBlue)
                Text("Disappearing messages")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "New messages in this chat automatically expire after the selected time.",
                    style = MaterialTheme.typography.bodySmall,
                )
                ChatStickers.autoDeletePresets.forEach { (seconds, label) ->
                    val selected = seconds == currentSeconds
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) { onSelectSeconds(seconds) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) ElectricBlue.copy(alpha = 0.16f) else MidnightElevatedSurface,
                        border = BorderStroke(1.dp, if (selected) ElectricBlue else BorderSlate),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            ),
                            color = if (selected) ElectricBlue else PrimaryText,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = SecondaryText) }
        },
    )
}

private fun nextNineAmMs(): Long {
    val cal = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 9)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return cal.timeInMillis
}

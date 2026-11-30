package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.SharedTextItem
import com.example.domain.model.TextSender
import com.example.storage.TextShareRepository
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextShareScreen(
    texts: List<SharedTextItem>,
    onSendText: (String) -> Unit,
    onDeleteText: (String) -> Unit,
    onExportText: (SharedTextItem, Uri) -> Unit,
    onCopiedToast: () -> Unit,
    onBack: () -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    var pendingSaveItem by remember { mutableStateOf<SharedTextItem?>(null) }
    val clipboardManager = LocalClipboardManager.current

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

    Scaffold(
        containerColor = MidnightBackground,
        topBar = {
            TopAppBar(
                title = { Text("Text Share", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("text_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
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
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MidnightSurface,
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = draft,
                                onValueChange = { draft = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("text_share_input"),
                                placeholder = { Text("Type or paste text to share", color = SecondaryText) },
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
                                Text(
                                    text = "${draft.length} / ${TextShareRepository.MAX_TEXT_LENGTH}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = counterColor,
                                )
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
                                        .height(48.dp)
                                        .testTag("send_text_button"),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (overLimit) ErrorRed else ElectricBlue,
                                        contentColor = MidnightBackground,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Send")
                                }
                            }
                        }
                    }
                }

                if (texts.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MidnightSurface,
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChatBubbleOutline,
                                    contentDescription = null,
                                    tint = SecondaryText,
                                    modifier = Modifier.size(34.dp),
                                )
                                Text(
                                    text = "No shared text yet",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = PrimaryText,
                                )
                            }
                        }
                    }
                } else {
                    items(texts, key = { it.id }) { item ->
                        var expanded by remember(item.id) { mutableStateOf(false) }
                        val isLongText = item.content.length > 600 || item.content.count { it == '\n' } > 10
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("text_item_card"),
                            shape = RoundedCornerShape(18.dp),
                            color = MidnightSurface,
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = item.content,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = PrimaryText,
                                        maxLines = if (expanded || !isLongText) Int.MAX_VALUE else 10,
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
                                    val badgeColor = if (item.sender == TextSender.HOST) ElectricBlue else SuccessGreen
                                    Text(
                                        text = item.senderLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = badgeColor,
                                    )
                                    Row {
                                        IconButton(
                                            onClick = {
                                                clipboardManager.setText(AnnotatedString(item.content))
                                                onCopiedToast()
                                            },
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
                                            onClick = {
                                                pendingSaveItem = item
                                                saveTxtLauncher.launch("localshare-text.txt")
                                            },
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
                                            onClick = { onDeleteText(item.id) },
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
                }
            }
        }
    }
}

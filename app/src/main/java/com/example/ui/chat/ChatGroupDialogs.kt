package com.example.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.chat.model.ChatConversation
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatParticipant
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

private val GroupAvatarEmojis = listOf("👥", "🚀", "🎮", "📸", "💼", "🎵", "🎓", "🔥", "💬", "🏠")

@Composable
fun CreateGroupDialog(
    knownGuests: List<ChatParticipant>,
    onDismiss: () -> Unit,
    onCreateGroup: (title: String, description: String, avatarEmoji: String?, memberPeerIds: List<String>) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selectedEmoji by remember { mutableStateOf("👥") }
    var selectedMemberIds by remember { mutableStateOf(emptySet<String>()) }

    val uniqueGuests = remember(knownGuests) {
        knownGuests.distinctBy { it.peerId }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightSurface,
        titleContentColor = PrimaryText,
        textContentColor = SecondaryText,
        title = { Text("Create Group Chat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GroupAvatarEmojis.forEach { emoji ->
                        val active = selectedEmoji == emoji
                        Surface(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { selectedEmoji = emoji },
                            shape = CircleShape,
                            color = if (active) ElectricBlue.copy(alpha = 0.22f) else MidnightElevatedSurface,
                            border = BorderStroke(1.dp, if (active) ElectricBlue else BorderSlate),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(emoji, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 40) title = it },
                    singleLine = true,
                    label = { Text("Group name") },
                    placeholder = { Text("e.g., Study Room, Team Alpha") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_group_title_input"),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricBlue,
                        unfocusedBorderColor = BorderSlate,
                        focusedTextColor = PrimaryText,
                        unfocusedTextColor = PrimaryText,
                    ),
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { if (it.length <= 160) description = it },
                    maxLines = 2,
                    label = { Text("Description (optional)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_group_desc_input"),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricBlue,
                        unfocusedBorderColor = BorderSlate,
                        focusedTextColor = PrimaryText,
                        unfocusedTextColor = PrimaryText,
                    ),
                )

                Text(
                    text = if (uniqueGuests.isEmpty()) {
                        "No Guests connected yet — they can still join with the group's invite code."
                    } else {
                        "Add Guests (${selectedMemberIds.size} selected)"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = SecondaryText,
                )

                if (uniqueGuests.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(uniqueGuests, key = { it.peerId }) { guest ->
                            val checked = guest.peerId in selectedMemberIds
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        selectedMemberIds = if (checked) {
                                            selectedMemberIds - guest.peerId
                                        } else {
                                            selectedMemberIds + guest.peerId
                                        }
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = if (checked) ElectricBlue.copy(alpha = 0.14f) else MidnightElevatedSurface,
                                border = BorderStroke(1.dp, if (checked) ElectricBlue else BorderSlate),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            selectedMemberIds = if (isChecked) {
                                                selectedMemberIds + guest.peerId
                                            } else {
                                                selectedMemberIds - guest.peerId
                                            }
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = ElectricBlue),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = guest.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = PrimaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (guest.isOnline) "Online" else (guest.clientIp ?: "Known Guest"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (guest.isOnline) SuccessGreen else SecondaryText,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanTitle = title.trim().ifBlank { "Local Group" }
                    onCreateGroup(cleanTitle, description.trim(), selectedEmoji, selectedMemberIds.toList())
                },
                modifier = Modifier.testTag("confirm_create_group_button"),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = MidnightBackground),
            ) {
                Text("Create")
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
fun GroupInfoDialog(
    conversation: ChatConversation,
    participants: List<ChatParticipant>,
    knownGuests: List<ChatParticipant>,
    onDismiss: () -> Unit,
    onCopyInviteCode: (String) -> Unit,
    onRegenerateInviteCode: () -> Unit,
    onUpdateGroupInfo: (title: String, description: String, avatarEmoji: String?) -> Unit,
    onAddMembers: (List<String>) -> Unit,
    onSetMemberRole: (targetPeerId: String, role: ParticipantRole) -> Unit,
    onSetMemberMuted: (targetPeerId: String, muted: Boolean) -> Unit,
    onRemoveMember: (targetPeerId: String, blockRejoin: Boolean) -> Unit,
    onDeleteGroup: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var editing by remember(conversation.id) { mutableStateOf(false) }
    var editTitle by remember(conversation.id, conversation.title) { mutableStateOf(conversation.title) }
    var editDesc by remember(conversation.id, conversation.description) { mutableStateOf(conversation.description) }
    var editEmoji by remember(conversation.id, conversation.avatarEmoji) {
        mutableStateOf(conversation.avatarEmoji ?: "👥")
    }
    var showAddMembers by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val activeMembers = remember(participants) { participants.filter { !it.isBlocked } }
    val existingIds = remember(activeMembers) { activeMembers.map { it.peerId }.toSet() }
    val addableGuests = remember(knownGuests, existingIds) {
        knownGuests.filter { it.peerId !in existingIds }.distinctBy { it.peerId }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightSurface,
        titleContentColor = PrimaryText,
        textContentColor = SecondaryText,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ChatAvatar(
                    title = conversation.effectiveTitle,
                    colorIndex = conversation.avatarColorIndex,
                    isOnline = false,
                    size = 42.dp,
                    avatarEmoji = conversation.avatarEmoji,
                    isGroup = true,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = conversation.effectiveTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = PrimaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${activeMembers.size} member${if (activeMembers.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                    )
                }
                IconButton(onClick = { editing = !editing }) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit group", tint = ElectricBlue)
                }
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (conversation.description.isNotBlank() && !editing) {
                    item {
                        Text(
                            text = conversation.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = PrimaryText,
                        )
                    }
                }

                item {
                    AnimatedVisibility(visible = editing) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                GroupAvatarEmojis.forEach { emoji ->
                                    val selected = editEmoji == emoji
                                    Surface(
                                        modifier = Modifier
                                            .size(34.dp)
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
                                label = { Text("Group title") },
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
                                    editing = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = MidnightBackground),
                            ) {
                                Text("Save Group Info")
                            }
                        }
                    }
                }

                conversation.inviteCode?.takeIf { it.isNotBlank() }?.let { code ->
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MidnightElevatedSurface,
                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.4f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Invite Code", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                                    Text(
                                        text = code,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = ElectricBlue,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(code))
                                        onCopyInviteCode(code)
                                    },
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy code", tint = ElectricBlue)
                                }
                                IconButton(onClick = onRegenerateInviteCode) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Regenerate code", tint = SecondaryText)
                                }
                            }
                        }
                    }
                }

                if (addableGuests.isNotEmpty()) {
                    item {
                        OutlinedButton(
                            onClick = { showAddMembers = !showAddMembers },
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Icon(Icons.Rounded.PersonAdd, null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (showAddMembers) "Hide Add Members" else "Add Members (${addableGuests.size})", color = PrimaryText)
                        }
                    }
                }

                if (showAddMembers && addableGuests.isNotEmpty()) {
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
                            color = MidnightElevatedSurface,
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(guest.displayName, style = MaterialTheme.typography.bodyMedium, color = PrimaryText)
                                Text("Add", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
                            }
                        }
                    }
                }

                item {
                    HorizontalDivider(color = BorderSlate)
                    Spacer(Modifier.size(4.dp))
                    Text("Participants", style = MaterialTheme.typography.labelLarge, color = PrimaryText)
                }

                items(activeMembers, key = { it.id }) { member ->
                    GroupMemberRow(
                        member = member,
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

                item {
                    Spacer(Modifier.size(4.dp))
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.55f)),
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, null, tint = ErrorRed, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Delete Group", color = ErrorRed)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = SecondaryText) }
        },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = MidnightSurface,
            titleContentColor = PrimaryText,
            textContentColor = SecondaryText,
            title = { Text("Delete group?") },
            text = { Text("All messages in \"${conversation.effectiveTitle}\" will be deleted from this device.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        onDeleteGroup()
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
private fun GroupMemberRow(
    member: ChatParticipant,
    onPromoteToggle: () -> Unit,
    onMuteToggle: () -> Unit,
    onRemove: () -> Unit,
    onBlock: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val isHost = member.peerId == ChatIds.HOST_PEER_ID || member.role == ParticipantRole.HOST

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MidnightElevatedSurface,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (member.isOnline || isHost) SuccessGreen else SecondaryText.copy(alpha = 0.45f)),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = member.displayName,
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
                    Text(
                        text = member.role.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = roleColor,
                    )
                    if (member.isMuted) {
                        Text(
                            text = "• Muted",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarningAmber,
                        )
                    }
                }
            }
            if (!isHost) {
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(34.dp)) {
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

@Composable
fun JoinGroupCodeDialog(
    onDismiss: () -> Unit,
    onJoinGroup: (String) -> Unit,
) {
    var code by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightSurface,
        titleContentColor = PrimaryText,
        textContentColor = SecondaryText,
        title = { Text("Join Group by Invite Code") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Ask the Hotspot Host for the 6-character group invite code.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText,
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { input ->
                        code = input.uppercase().filter { it.isLetterOrDigit() || it == '-' }.take(12)
                    },
                    singleLine = true,
                    label = { Text("Invite Code") },
                    placeholder = { Text("e.g., A1B2C3") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("join_group_code_input"),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricBlue,
                        unfocusedBorderColor = BorderSlate,
                        focusedTextColor = PrimaryText,
                        unfocusedTextColor = PrimaryText,
                    ),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onJoinGroup(code.trim()) },
                enabled = code.trim().length >= 3,
                modifier = Modifier.testTag("confirm_join_group_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricBlue,
                    contentColor = MidnightBackground,
                ),
            ) {
                Text("Join")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SecondaryText)
            }
        },
    )
}


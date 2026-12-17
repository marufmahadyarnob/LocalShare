package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.chat.ChatNotificationHelper
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatParticipant
import com.example.chat.model.ConversationType
import com.example.domain.model.ConnectionMode
import com.example.domain.model.HotspotRole
import com.example.domain.model.InterfaceMode
import com.example.ui.chat.ChatControlPanelScreen
import com.example.ui.chat.ChatDashboardScreen
import com.example.ui.chat.CreateGroupDialog
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.ConnectedDevicesScreen
import com.example.ui.screens.FilesFilter
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.HotspotDashboardScreen
import com.example.ui.screens.QrFullscreenDialog
import com.example.ui.screens.ReceiveScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TextShareScreen
import com.example.ui.theme.LocalShareTheme
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private object Routes {
    const val HOME = "home"
    const val SEND = "send"
    const val RECEIVE = "receive"
    const val TEXT = "text"
    const val SETTINGS = "settings"
    const val DEVICES = "devices"
    const val ABOUT = "about"
    const val CHAT_CONTROLS = "chat_controls"
}

private data class SharePayload(
    val uris: List<Uri>,
    val text: String?,
)

class MainActivity : ComponentActivity() {

    private val _incomingShare = MutableStateFlow<SharePayload?>(null)
    private val _deepLinkConversationId = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            captureShareIntent(intent)
            captureChatDeepLink(intent)
        }
        setContent {
            LocalShareTheme {
                LocalShareRoot(
                    incomingShareFlow = _incomingShare.asStateFlow(),
                    onConsumeIncomingShare = { _incomingShare.value = null },
                    deepLinkConversationFlow = _deepLinkConversationId.asStateFlow(),
                    onConsumeDeepLinkConversation = { _deepLinkConversationId.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureShareIntent(intent)
        captureChatDeepLink(intent)
    }

    private fun captureShareIntent(intent: Intent?) {
        val payload = extractSharePayload(intent) ?: return
        _incomingShare.value = payload
    }

    private fun captureChatDeepLink(intent: Intent?) {
        val convId = intent?.getStringExtra(ChatNotificationHelper.EXTRA_CHAT_CONVERSATION_ID)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return
        _deepLinkConversationId.value = convId
    }

    private fun extractSharePayload(intent: Intent?): SharePayload? {
        if (intent == null) return null
        val action = intent.action ?: return null
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return null

        val uris = LinkedHashSet<Uri>()
        if (action == Intent.ACTION_SEND) {
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let {
                uris.add(it)
            }
        } else {
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.forEach {
                uris.add(it)
            }
        }
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).uri?.let { uris.add(it) }
            }
        }
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
        if (uris.isEmpty() && text == null) return null
        return SharePayload(uris = uris.toList(), text = text)
    }
}

@Composable
private fun LocalShareRoot(
    incomingShareFlow: StateFlow<SharePayload?>,
    onConsumeIncomingShare: () -> Unit,
    deepLinkConversationFlow: StateFlow<String?>,
    onConsumeDeepLinkConversation: () -> Unit,
    viewModel: MainViewModel = viewModel(),
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboardManager = LocalClipboardManager.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val serverState by viewModel.serverState.collectAsStateWithLifecycle()
    val networkState by viewModel.networkState.collectAsStateWithLifecycle()
    val qrBitmap by viewModel.qrBitmap.collectAsStateWithLifecycle()
    val files by viewModel.files.collectAsStateWithLifecycle()
    val pendingUploads by viewModel.pendingUploads.collectAsStateWithLifecycle()
    val texts by viewModel.texts.collectAsStateWithLifecycle()
    val transfers by viewModel.transfers.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val blockedIps by viewModel.blockedIps.collectAsStateWithLifecycle()
    val deviceNames by viewModel.deviceNames.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val chatConversations by viewModel.chatConversations.collectAsStateWithLifecycle()
    val activeChatConversationId by viewModel.activeChatConversationId.collectAsStateWithLifecycle()
    val chatTypingPeers by viewModel.chatTypingPeers.collectAsStateWithLifecycle()
    val chatPreferences by viewModel.chatPreferences.collectAsStateWithLifecycle()
    val wsConnectedCount by viewModel.wsConnectedCount.collectAsStateWithLifecycle()

    val hotspotHostState by viewModel.hotspotHostState.collectAsStateWithLifecycle()
    val hotspotGuestState by viewModel.hotspotGuestState.collectAsStateWithLifecycle()
    val hotspotDiagnostics by viewModel.hotspotDiagnostics.collectAsStateWithLifecycle()
    val hotspotTransfers by viewModel.hotspotTransfers.collectAsStateWithLifecycle()
    val hotspotRemoteFiles by viewModel.hotspotRemoteFiles.collectAsStateWithLifecycle()
    val hotspotQrBitmap by viewModel.hotspotQrBitmap.collectAsStateWithLifecycle()
    val hotspotGuestConversations by viewModel.hotspotGuestConversations.collectAsStateWithLifecycle()
    val hotspotGuestActiveConversationId by viewModel.hotspotGuestActiveConversationId.collectAsStateWithLifecycle()
    val hotspotGuestTypingPeers by viewModel.hotspotGuestTypingPeers.collectAsStateWithLifecycle()
    val hotspotChatAttachmentTransfers by viewModel.hotspotChatAttachmentTransfers.collectAsStateWithLifecycle()

    var showQrFullscreen by remember { mutableStateOf(false) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var knownGuestPeers by remember { mutableStateOf<List<ChatParticipant>>(emptyList()) }

    LaunchedEffect(showCreateGroupDialog) {
        if (showCreateGroupDialog) {
            knownGuestPeers = viewModel.loadKnownGuestPeers()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setHostAppForeground(true)
                Lifecycle.Event.ON_PAUSE -> viewModel.setHostAppForeground(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setHostAppForeground(false)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (!granted) {
                Toast.makeText(
                    context,
                    "Notification permission denied; background server status hidden",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        },
    )

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    DisposableEffect(activity, settings.keepScreenAwake) {
        if (settings.keepScreenAwake) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(currentRoute, settings.interfaceMode, settings.connectionMode, settings.hotspotRole) {
        val inChatMode = currentRoute == Routes.HOME && settings.interfaceMode == InterfaceMode.CHAT
        val inHotspotGuestChat = inChatMode &&
            settings.connectionMode == ConnectionMode.HOTSPOT_P2P &&
            settings.hotspotRole == HotspotRole.GUEST
        if (!inChatMode || inHotspotGuestChat) {
            viewModel.setActiveChatConversation(null)
        }
        if (!inHotspotGuestChat) {
            viewModel.setActiveGuestChatConversation(null)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.toastEvents.collect { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    val incomingShare by incomingShareFlow.collectAsStateWithLifecycle()
    LaunchedEffect(incomingShare) {
        val payload = incomingShare ?: return@LaunchedEffect
        viewModel.handleIncomingShare(payload.uris, payload.text)
        onConsumeIncomingShare()
    }

    val deepLinkConvId by deepLinkConversationFlow.collectAsStateWithLifecycle()
    LaunchedEffect(deepLinkConvId) {
        val convId = deepLinkConvId ?: return@LaunchedEffect
        if (settings.interfaceMode != InterfaceMode.CHAT) {
            viewModel.updateInterfaceMode(InterfaceMode.CHAT)
        }
        navController.popBackStack(Routes.HOME, inclusive = false)
        if (settings.connectionMode == ConnectionMode.HOTSPOT_P2P && settings.hotspotRole == HotspotRole.GUEST) {
            viewModel.setActiveGuestChatConversation(convId)
        } else {
            viewModel.setActiveChatConversation(convId)
        }
        onConsumeDeepLinkConversation()
    }

    NavHost(
        navController = navController,
        startDestination = Routes.HOME,
        enterTransition = {
            slideInHorizontally(
                initialOffsetX = { fullWidth -> (fullWidth * 0.14f).toInt() },
                animationSpec = tween(240, easing = FastOutSlowInEasing),
            ) + fadeIn(animationSpec = tween(220))
        },
        exitTransition = {
            slideOutHorizontally(
                targetOffsetX = { fullWidth -> -(fullWidth * 0.08f).toInt() },
                animationSpec = tween(220, easing = FastOutSlowInEasing),
            ) + fadeOut(animationSpec = tween(180))
        },
        popEnterTransition = {
            slideInHorizontally(
                initialOffsetX = { fullWidth -> -(fullWidth * 0.10f).toInt() },
                animationSpec = tween(240, easing = FastOutSlowInEasing),
            ) + fadeIn(animationSpec = tween(220))
        },
        popExitTransition = {
            slideOutHorizontally(
                targetOffsetX = { fullWidth -> (fullWidth * 0.16f).toInt() },
                animationSpec = tween(220, easing = FastOutSlowInEasing),
            ) + fadeOut(animationSpec = tween(180))
        },
    ) {
        composable(Routes.HOME) {
            if (settings.connectionMode == ConnectionMode.HOTSPOT_P2P) {
                AnimatedContent(
                    targetState = settings.interfaceMode,
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                    label = "hotspot_interface_mode_switch",
                ) { mode ->
                    when (mode) {
                        InterfaceMode.FILE_SHARING -> {
                            val roleConvs = if (settings.hotspotRole == HotspotRole.GUEST) {
                                hotspotGuestConversations
                            } else {
                                chatConversations
                            }
                            val unreadChatCount = remember(roleConvs) {
                                roleConvs.filter { !it.isArchived }.sumOf { it.unreadCount }
                            }
                            HotspotDashboardScreen(
                                settings = settings,
                                hostState = hotspotHostState,
                                guestState = hotspotGuestState,
                                diagnostics = hotspotDiagnostics,
                                qrBitmap = hotspotQrBitmap,
                                files = files,
                                pendingUploadsCount = pendingUploads.size,
                                transfers = hotspotTransfers,
                                remoteHostFiles = hotspotRemoteFiles,
                                hotspotSettingsIntents = remember { viewModel.hotspotSettingsIntents() },
                                wifiSettingsIntent = remember { viewModel.wifiSettingsIntent() },
                                onSelectRole = viewModel::updateHotspotRole,
                                onStartHostSharing = viewModel::startHotspotHostSharing,
                                onStopHostSharing = viewModel::stopHotspotHostSharing,
                                onDisconnectPeer = viewModel::disconnectHotspotPeer,
                                onBlockPeer = viewModel::blockHotspotPeer,
                                onAddHostFiles = viewModel::addHostFiles,
                                onStartGuestScanning = viewModel::startHotspotGuestScanning,
                                onStopGuestScanning = viewModel::stopHotspotGuestScanning,
                                onConnectGuestQr = viewModel::connectHotspotGuestQr,
                                onConnectGuestManual = viewModel::connectHotspotGuestManual,
                                onDisconnectGuest = viewModel::disconnectHotspotGuest,
                                onRefreshRemoteFiles = viewModel::refreshHotspotRemoteFiles,
                                onSendGuestFiles = viewModel::sendHotspotGuestFiles,
                                onDownloadRemoteFiles = viewModel::downloadHotspotRemoteFiles,
                                onPauseTransfer = viewModel::pauseHotspotTransfer,
                                onResumeTransfer = viewModel::resumeHotspotTransfer,
                                onRetryTransfer = viewModel::retryHotspotTransfer,
                                onCancelTransfer = viewModel::cancelHotspotTransfer,
                                onClearFinishedTransfers = viewModel::clearFinishedHotspotTransfers,
                                onRefreshDiagnostics = viewModel::refreshHotspotDiagnostics,
                                onOpenQrFullscreen = { showQrFullscreen = true },
                                onOpenSendScreen = { navController.navigate(Routes.SEND) },
                                onOpenReceiveScreen = { navController.navigate(Routes.RECEIVE) },
                                onOpenFile = viewModel::openFile,
                                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                chatUnreadCount = unreadChatCount,
                                onOpenHotspotChat = { viewModel.updateInterfaceMode(InterfaceMode.CHAT) },
                            )
                        }

                        InterfaceMode.CHAT -> {
                            val isGuestRole = settings.hotspotRole == HotspotRole.GUEST
                            if (isGuestRole) {
                                ChatDashboardScreen(
                                    conversations = hotspotGuestConversations,
                                    activeConversationId = hotspotGuestActiveConversationId,
                                    typingPeers = hotspotGuestTypingPeers,
                                    chatPreferences = chatPreferences,
                                    serverState = serverState,
                                    networkSnapshot = networkState,
                                    qrBitmap = hotspotQrBitmap,
                                    sessions = sessions,
                                    viewerPeerId = viewModel.hotspotGuestPeerId,
                                    isHotspotMode = true,
                                    isHotspotGuest = true,
                                    hotspotHostState = hotspotHostState,
                                    hotspotGuestState = hotspotGuestState,
                                    attachmentTransfers = hotspotChatAttachmentTransfers,
                                    onSwitchToHotspotFiles = {
                                        viewModel.updateInterfaceMode(InterfaceMode.FILE_SHARING)
                                    },
                                    onJoinGroupByCode = viewModel::joinHotspotGroupByCode,
                                    onCancelAttachmentTransfer = viewModel::cancelHotspotChatTransfer,
                                    onRetryAttachmentDownload = viewModel::retryGuestAttachmentDownload,
                                    onRetryFailedMessage = viewModel::retryFailedGuestMessage,
                                    observeMessages = viewModel::observeGuestMessages,
                                    observeParticipants = viewModel::observeParticipants,
                                    hasOlderMessages = viewModel::hasOlderGuestMessages,
                                    searchMessages = viewModel::searchGuestChatMessages,
                                    onSelectConversation = viewModel::setActiveGuestChatConversation,
                                    onStartServer = viewModel::startServer,
                                    onStopServer = viewModel::stopServer,
                                    onRestartServer = viewModel::restartServer,
                                    onOpenQrFullscreen = { showQrFullscreen = true },
                                    onUrlCopied = {
                                        Toast.makeText(context, "Pairing link copied", Toast.LENGTH_SHORT).show()
                                    },
                                    onMessageCopied = {
                                        Toast.makeText(context, "Message copied", Toast.LENGTH_SHORT).show()
                                    },
                                    onInviteCodeCopied = {
                                        Toast.makeText(context, "Invite code copied", Toast.LENGTH_SHORT).show()
                                    },
                                    onOpenDevices = { navController.navigate(Routes.DEVICES) },
                                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                    onSendMessage = { convId, body, replyId, topic, silent, _, _ ->
                                        viewModel.sendGuestChatMessage(
                                            conversationId = convId,
                                            body = body,
                                            replyToMessageId = replyId,
                                            topicName = topic,
                                            isSilent = silent,
                                        )
                                    },
                                    onSendSticker = { convId, stickerId, replyId, topic, silent ->
                                        viewModel.sendGuestSticker(convId, stickerId, replyId, topic, silent)
                                    },
                                    onSendMediaUris = { convId, uris, caption, topic, viewOnce, replyId, silent, _ ->
                                        viewModel.sendGuestChatMediaUris(
                                            conversationId = convId,
                                            uris = uris,
                                            caption = caption,
                                            isViewOnce = viewOnce,
                                            replyToMessageId = replyId,
                                            topicName = topic,
                                            isSilent = silent,
                                        )
                                    },
                                    onSendVoiceNote = { convId, file, dur, replyId, topic, silent ->
                                        viewModel.sendGuestVoiceNote(convId, file, dur, replyId, topic, silent)
                                    },
                                    onEditMessage = viewModel::editGuestMessage,
                                    onDeleteMessage = viewModel::deleteGuestMessage,
                                    onTogglePinMessage = viewModel::toggleGuestPinMessage,
                                    onToggleReaction = viewModel::toggleGuestReaction,
                                    onForwardMessages = viewModel::forwardGuestMessages,
                                    onSetAutoDelete = viewModel::setGuestChatAutoDelete,
                                    onMarkViewOnceViewed = viewModel::markViewOnceViewedByGuest,
                                    onOpenOwnedMedia = viewModel::openOwnedMediaFile,
                                    onExportOwnedMedia = viewModel::exportOwnedMediaToUri,
                                    onTypingChanged = viewModel::setGuestChatTyping,
                                    onMarkRead = viewModel::markGuestChatRead,
                                    onSaveDraft = viewModel::saveGuestChatDraft,
                                    onTogglePin = viewModel::togglePinGuestChat,
                                    onToggleMute = viewModel::toggleMuteGuestChat,
                                    onToggleArchive = viewModel::toggleArchiveGuestChat,
                                    onToggleMarkUnread = viewModel::toggleMarkUnreadGuestChat,
                                    onRenamePeer = viewModel::renameGuestChatPeer,
                                    onDeleteConversation = viewModel::deleteGuestChatConversation,
                                )
                            } else {
                                ChatDashboardScreen(
                                    conversations = chatConversations,
                                    activeConversationId = activeChatConversationId,
                                    typingPeers = chatTypingPeers,
                                    chatPreferences = chatPreferences,
                                    serverState = serverState,
                                    networkSnapshot = networkState,
                                    qrBitmap = hotspotQrBitmap,
                                    sessions = sessions,
                                    viewerPeerId = ChatIds.HOST_PEER_ID,
                                    isHotspotMode = true,
                                    isHotspotGuest = false,
                                    hotspotHostState = hotspotHostState,
                                    hotspotGuestState = hotspotGuestState,
                                    attachmentTransfers = hotspotChatAttachmentTransfers,
                                    onSwitchToHotspotFiles = {
                                        viewModel.updateInterfaceMode(InterfaceMode.FILE_SHARING)
                                    },
                                    onStartHotspotSharing = viewModel::startHotspotHostSharing,
                                    onStopHotspotSharing = viewModel::stopHotspotHostSharing,
                                    onCancelAttachmentTransfer = viewModel::cancelHotspotChatTransfer,
                                    observeMessages = viewModel::observeMessages,
                                    observeParticipants = viewModel::observeParticipants,
                                    loadKnownGuestPeers = viewModel::loadKnownGuestPeers,
                                    hasOlderMessages = viewModel::hasOlderMessages,
                                    searchMessages = viewModel::searchChatMessages,
                                    onSelectConversation = viewModel::setActiveChatConversation,
                                    onStartServer = viewModel::startServer,
                                    onStopServer = viewModel::stopServer,
                                    onRestartServer = viewModel::restartServer,
                                    onOpenQrFullscreen = { showQrFullscreen = true },
                                    onUrlCopied = {
                                        Toast.makeText(context, "Pairing link copied", Toast.LENGTH_SHORT).show()
                                    },
                                    onMessageCopied = {
                                        Toast.makeText(context, "Message copied", Toast.LENGTH_SHORT).show()
                                    },
                                    onInviteCodeCopied = {
                                        Toast.makeText(context, "Invite code copied", Toast.LENGTH_SHORT).show()
                                    },
                                    onOpenDevices = { navController.navigate(Routes.DEVICES) },
                                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                    onOpenCreateGroup = { showCreateGroupDialog = true },
                                    onOpenChatControls = { navController.navigate(Routes.CHAT_CONTROLS) },
                                    onSendMessage = { convId, body, replyId, topic, silent, sched, online ->
                                        viewModel.sendHostChatMessage(
                                            conversationId = convId,
                                            body = body,
                                            replyToMessageId = replyId,
                                            topicName = topic,
                                            isSilent = silent,
                                            scheduledForMs = sched,
                                            sendWhenOnline = online,
                                        )
                                    },
                                    onSendSticker = { convId, stickerId, replyId, topic, silent ->
                                        viewModel.sendHostSticker(convId, stickerId, replyId, topic, silent)
                                    },
                                    onSendMediaUris = { convId, uris, caption, topic, viewOnce, replyId, silent, online ->
                                        viewModel.sendHostChatMediaUris(convId, uris, caption, viewOnce, replyId, topic, silent, online)
                                    },
                                    onSendVoiceNote = { convId, file, dur, replyId, topic, silent ->
                                        viewModel.sendHostVoiceNote(convId, file, dur, replyId, topic, silent)
                                    },
                                    onEditMessage = viewModel::editHostMessage,
                                    onDeleteMessage = viewModel::deleteHostMessage,
                                    onTogglePinMessage = viewModel::toggleHostPinMessage,
                                    onToggleReaction = viewModel::toggleHostReaction,
                                    onForwardMessages = viewModel::forwardHostMessages,
                                    onSetAutoDelete = viewModel::setChatAutoDelete,
                                    onMarkViewOnceViewed = viewModel::markViewOnceViewedByHost,
                                    onOpenOwnedMedia = viewModel::openOwnedMediaFile,
                                    onExportOwnedMedia = viewModel::exportOwnedMediaToUri,
                                    onTypingChanged = viewModel::setHostChatTyping,
                                    onMarkRead = viewModel::markChatRead,
                                    onSaveDraft = viewModel::saveChatDraft,
                                    onTogglePin = viewModel::togglePinChat,
                                    onToggleMute = viewModel::toggleMuteChat,
                                    onToggleArchive = viewModel::toggleArchiveChat,
                                    onToggleMarkUnread = viewModel::toggleMarkUnreadChat,
                                    onRenamePeer = viewModel::renameChatPeer,
                                    onDeleteConversation = viewModel::deleteChatConversation,
                                    onUpdateGroupInfo = viewModel::updateGroupInfo,
                                    onRegenerateInviteCode = viewModel::regenerateGroupInviteCode,
                                    onAddGroupMembers = viewModel::addGroupMembers,
                                    onSetMemberRole = viewModel::setGroupMemberRole,
                                    onSetMemberMuted = viewModel::setGroupMemberMuted,
                                    onRemoveMember = viewModel::removeGroupMember,
                                )
                            }
                        }
                    }
                }
            } else {
                AnimatedContent(
                    targetState = settings.interfaceMode,
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                    label = "home_interface_mode_switch",
                ) { mode ->
                    when (mode) {
                        InterfaceMode.FILE_SHARING -> HomeScreen(
                        serverState = serverState,
                        networkSnapshot = networkState,
                        qrBitmap = qrBitmap,
                        files = files,
                        texts = texts,
                        pendingUploads = pendingUploads,
                        transfers = transfers,
                        sessions = sessions,
                        onStartServer = viewModel::startServer,
                        onStopServer = viewModel::stopServer,
                        onRestartServer = viewModel::restartServer,
                        onDismissError = viewModel::clearServerError,
                        onCancelTransfer = viewModel::cancelTransfer,
                        onClearFinishedTransfers = viewModel::clearFinishedTransfers,
                        onOpenFile = viewModel::openFile,
                        onShareFile = viewModel::shareFile,
                        onShareMarkedFiles = viewModel::shareFiles,
                        onExportFile = viewModel::exportReceivedFile,
                        onExportAllFiles = { uri -> viewModel.exportAllFiles(uri) },
                        onDeleteAllFiles = { viewModel.deleteAllFiles() },
                        onDeleteMarkedFiles = viewModel::deleteFiles,
                        onTogglePinFile = viewModel::togglePinFile,
                        onToggleArchiveFile = viewModel::toggleArchiveFile,
                        onRenameFile = viewModel::renameFile,
                        onDeleteFile = viewModel::deleteFile,
                        onApprovePending = viewModel::approvePendingUpload,
                        onRejectPending = viewModel::rejectPendingUpload,
                        onTogglePinText = viewModel::togglePinText,
                        onToggleArchiveText = viewModel::toggleArchiveText,
                        onDeleteText = viewModel::deleteText,
                        onTextCopied = {
                            Toast.makeText(context, "Copied text", Toast.LENGTH_SHORT).show()
                        },
                        onOpenDevices = { navController.navigate(Routes.DEVICES) },
                        onOpenSendScreen = { navController.navigate(Routes.SEND) },
                        onOpenReceiveScreen = { navController.navigate(Routes.RECEIVE) },
                        onOpenQrFullscreen = { showQrFullscreen = true },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        onUrlCopied = {
                            Toast.makeText(context, "Access URL copied", Toast.LENGTH_SHORT).show()
                        },
                    )

                    InterfaceMode.CHAT -> ChatDashboardScreen(
                        conversations = chatConversations,
                        activeConversationId = activeChatConversationId,
                        typingPeers = chatTypingPeers,
                        chatPreferences = chatPreferences,
                        serverState = serverState,
                        networkSnapshot = networkState,
                        qrBitmap = qrBitmap,
                        sessions = sessions,
                        observeMessages = viewModel::observeMessages,
                        observeParticipants = viewModel::observeParticipants,
                        loadKnownGuestPeers = viewModel::loadKnownGuestPeers,
                        hasOlderMessages = viewModel::hasOlderMessages,
                        searchMessages = viewModel::searchChatMessages,
                        onSelectConversation = viewModel::setActiveChatConversation,
                        onStartServer = viewModel::startServer,
                        onStopServer = viewModel::stopServer,
                        onRestartServer = viewModel::restartServer,
                        onOpenQrFullscreen = { showQrFullscreen = true },
                        onUrlCopied = {
                            Toast.makeText(context, "Access URL copied", Toast.LENGTH_SHORT).show()
                        },
                        onMessageCopied = {
                            Toast.makeText(context, "Message copied", Toast.LENGTH_SHORT).show()
                        },
                        onInviteCodeCopied = {
                            Toast.makeText(context, "Invite code copied", Toast.LENGTH_SHORT).show()
                        },
                        onOpenDevices = { navController.navigate(Routes.DEVICES) },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        onOpenCreateGroup = { showCreateGroupDialog = true },
                        onOpenChatControls = { navController.navigate(Routes.CHAT_CONTROLS) },
                        onSendMessage = { convId, body, replyId, topic, silent, sched, online ->
                            viewModel.sendHostChatMessage(
                                conversationId = convId,
                                body = body,
                                replyToMessageId = replyId,
                                topicName = topic,
                                isSilent = silent,
                                scheduledForMs = sched,
                                sendWhenOnline = online,
                            )
                        },
                        onSendSticker = { convId, stickerId, replyId, topic, silent ->
                            viewModel.sendHostSticker(convId, stickerId, replyId, topic, silent)
                        },
                        onSendMediaUris = { convId, uris, caption, topic, viewOnce, replyId, silent, online ->
                            viewModel.sendHostChatMediaUris(convId, uris, caption, viewOnce, replyId, topic, silent, online)
                        },
                        onSendVoiceNote = { convId, file, dur, replyId, topic, silent ->
                            viewModel.sendHostVoiceNote(convId, file, dur, replyId, topic, silent)
                        },
                        onEditMessage = viewModel::editHostMessage,
                        onDeleteMessage = viewModel::deleteHostMessage,
                        onTogglePinMessage = viewModel::toggleHostPinMessage,
                        onToggleReaction = viewModel::toggleHostReaction,
                        onForwardMessages = viewModel::forwardHostMessages,
                        onSetAutoDelete = viewModel::setChatAutoDelete,
                        onMarkViewOnceViewed = viewModel::markViewOnceViewedByHost,
                        onOpenOwnedMedia = viewModel::openOwnedMediaFile,
                        onExportOwnedMedia = viewModel::exportOwnedMediaToUri,
                        onTypingChanged = viewModel::setHostChatTyping,
                        onMarkRead = viewModel::markChatRead,
                        onSaveDraft = viewModel::saveChatDraft,
                        onTogglePin = viewModel::togglePinChat,
                        onToggleMute = viewModel::toggleMuteChat,
                        onToggleArchive = viewModel::toggleArchiveChat,
                        onToggleMarkUnread = viewModel::toggleMarkUnreadChat,
                        onRenamePeer = viewModel::renameChatPeer,
                        onDeleteConversation = viewModel::deleteChatConversation,
                        onUpdateGroupInfo = viewModel::updateGroupInfo,
                        onRegenerateInviteCode = viewModel::regenerateGroupInviteCode,
                        onAddGroupMembers = viewModel::addGroupMembers,
                        onSetMemberRole = viewModel::setGroupMemberRole,
                        onSetMemberMuted = viewModel::setGroupMemberMuted,
                        onRemoveMember = viewModel::removeGroupMember,
                    )
                }
            }
            }
        }

        composable(Routes.SEND) {
            FilesScreen(
                files = files,
                pendingUploads = pendingUploads,
                transfers = transfers,
                initialFilter = FilesFilter.HOST,
                screenTitle = "Send",
                onAddFiles = viewModel::addHostFiles,
                onOpenFile = viewModel::openFile,
                onShareFile = viewModel::shareFile,
                onShareMarkedFiles = viewModel::shareFiles,
                onExportFile = viewModel::exportReceivedFile,
                onExportAllFiles = viewModel::exportAllFiles,
                onDeleteAllFiles = viewModel::deleteAllFiles,
                onDeleteMarkedFiles = viewModel::deleteFiles,
                onTogglePinFile = viewModel::togglePinFile,
                onToggleArchiveFile = viewModel::toggleArchiveFile,
                onRenameFile = viewModel::renameFile,
                onDeleteFile = viewModel::deleteFile,
                onApprovePending = viewModel::approvePendingUpload,
                onRejectPending = viewModel::rejectPendingUpload,
                onOpenTextShare = { navController.navigate(Routes.TEXT) },
                onCancelTransfer = viewModel::cancelTransfer,
                onClearTransfers = viewModel::clearFinishedTransfers,
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.RECEIVE) {
            ReceiveScreen(
                files = files,
                texts = texts,
                pendingUploads = pendingUploads,
                transfers = transfers,
                onOpenFile = viewModel::openFile,
                onShareFile = viewModel::shareFile,
                onShareMarkedFiles = viewModel::shareFiles,
                onExportFile = viewModel::exportReceivedFile,
                onExportAllFiles = viewModel::exportAllFiles,
                onDeleteAllFiles = viewModel::deleteAllFiles,
                onDeleteMarkedFiles = viewModel::deleteFiles,
                onTogglePinFile = viewModel::togglePinFile,
                onToggleArchiveFile = viewModel::toggleArchiveFile,
                onRenameFile = viewModel::renameFile,
                onDeleteFile = viewModel::deleteFile,
                onApprovePending = viewModel::approvePendingUpload,
                onRejectPending = viewModel::rejectPendingUpload,
                onSendText = viewModel::sendHostText,
                onTogglePinText = viewModel::togglePinText,
                onToggleArchiveText = viewModel::toggleArchiveText,
                onDeleteText = viewModel::deleteText,
                onExportText = viewModel::exportTextToUri,
                onCopiedToast = {
                    Toast.makeText(context, "Copied text", Toast.LENGTH_SHORT).show()
                },
                onCancelTransfer = viewModel::cancelTransfer,
                onClearTransfers = viewModel::clearFinishedTransfers,
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.TEXT) {
            TextShareScreen(
                texts = texts,
                onSendText = viewModel::sendHostText,
                onTogglePinText = viewModel::togglePinText,
                onToggleArchiveText = viewModel::toggleArchiveText,
                onDeleteText = viewModel::deleteText,
                onDeleteMarkedTexts = viewModel::deleteTexts,
                onDeleteAllTexts = viewModel::deleteAllTexts,
                onShareText = viewModel::shareTextExternal,
                onExportText = viewModel::exportTextToUri,
                onCopiedToast = {
                    Toast.makeText(context, "Copied text", Toast.LENGTH_SHORT).show()
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                settings = settings,
                onUpdateConnectionMode = viewModel::updateConnectionMode,
                onUpdateHotspotRole = viewModel::updateHotspotRole,
                onUpdateInterfaceMode = viewModel::updateInterfaceMode,
                onUpdatePort = viewModel::updatePort,
                onUpdateDeviceName = viewModel::updateDeviceName,
                onUpdateMaxUploadMb = viewModel::updateMaxUploadMb,
                onUpdateRequireUploadApproval = viewModel::updateRequireUploadApproval,
                onUpdateRequireSessionToken = viewModel::updateRequireSessionToken,
                onUpdateCustomSessionToken = viewModel::updateCustomSessionToken,
                onUpdateSessionTimeout = viewModel::updateSessionTimeout,
                onUpdateKeepScreenAwake = viewModel::updateKeepScreenAwake,
                onClearTemporaryFiles = viewModel::clearTemporaryFiles,
                onOpenChatControls = { navController.navigate(Routes.CHAT_CONTROLS) },
                onOpenAbout = { navController.navigate(Routes.ABOUT) },
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.CHAT_CONTROLS) {
            ChatControlPanelScreen(
                preferences = chatPreferences,
                defaultDeviceName = settings.deviceName.ifBlank { "Host" },
                serverState = serverState,
                wsConnectedCount = wsConnectedCount,
                conversationCount = chatConversations.count { !it.isArchived },
                activeGroupCount = chatConversations.count { it.type == ConversationType.GROUP && !it.isArchived },
                onUpdatePreferences = viewModel::updateChatPreferences,
                onBroadcastAnnouncement = viewModel::broadcastChatAnnouncement,
                onOpenCreateGroup = { showCreateGroupDialog = true },
                onClearAllHistory = viewModel::clearAllChatHistory,
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.ABOUT) {
            AboutScreen(
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.DEVICES) {
            ConnectedDevicesScreen(
                sessions = sessions,
                blockedIps = blockedIps,
                deviceNames = deviceNames,
                onRenameDevice = viewModel::renameDevice,
                onDisconnectDevice = viewModel::disconnectDevice,
                onBlockIp = viewModel::blockDeviceIp,
                onUnblockIp = viewModel::unblockDeviceIp,
                onBack = { navController.popBackStack() },
            )
        }
    }

    if (showCreateGroupDialog) {
        CreateGroupDialog(
            knownGuests = knownGuestPeers,
            onDismiss = { showCreateGroupDialog = false },
            onCreateGroup = { title, description, emoji, members ->
                showCreateGroupDialog = false
                viewModel.createChatGroup(title, description, emoji, members) { created ->
                    navController.popBackStack(Routes.HOME, inclusive = false)
                    viewModel.setActiveChatConversation(created.id)
                }
            },
        )
    }

    if (showQrFullscreen) {
        val isHotspot = settings.connectionMode == ConnectionMode.HOTSPOT_P2P
        val activeQrBitmap = if (isHotspot) hotspotQrBitmap else qrBitmap
        val activeQrData = if (isHotspot) hotspotHostState.qrPayloadUri else serverState.qrPayload
        QrFullscreenDialog(
            qrBitmap = activeQrBitmap,
            qrData = activeQrData,
            onCopyUrl = {
                val toCopy = if (isHotspot) hotspotHostState.qrPayloadUri else serverState.accessUrl
                toCopy?.let { value ->
                    clipboardManager.setText(AnnotatedString(value))
                    Toast.makeText(
                        context,
                        if (isHotspot) "Pairing link copied" else "Access URL copied",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onDismiss = { showQrFullscreen = false },
        )
    }
}

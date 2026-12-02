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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.navigation.compose.rememberNavController
import com.example.domain.model.NetworkMode
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.ConnectedDevicesScreen
import com.example.ui.screens.FilesFilter
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.HomeScreen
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
}

private data class SharePayload(
    val uris: List<Uri>,
    val text: String?,
)

class MainActivity : ComponentActivity() {

    private val _incomingShare = MutableStateFlow<SharePayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            captureShareIntent(intent)
        }
        setContent {
            LocalShareTheme {
                LocalShareRoot(
                    incomingShareFlow = _incomingShare.asStateFlow(),
                    onConsumeIncomingShare = { _incomingShare.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureShareIntent(intent)
    }

    private fun captureShareIntent(intent: Intent?) {
        val payload = extractSharePayload(intent) ?: return
        _incomingShare.value = payload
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
    viewModel: MainViewModel = viewModel(),
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val clipboardManager = LocalClipboardManager.current
    val navController = rememberNavController()

    val serverState by viewModel.serverState.collectAsStateWithLifecycle()
    val networkState by viewModel.networkState.collectAsStateWithLifecycle()
    val hotspotState by viewModel.hotspotState.collectAsStateWithLifecycle()
    val hotspotSharingUrl by viewModel.hotspotSharingUrl.collectAsStateWithLifecycle()
    val qrBitmap by viewModel.qrBitmap.collectAsStateWithLifecycle()
    val hotspotQrBitmap by viewModel.hotspotQrBitmap.collectAsStateWithLifecycle()
    val files by viewModel.files.collectAsStateWithLifecycle()
    val pendingUploads by viewModel.pendingUploads.collectAsStateWithLifecycle()
    val texts by viewModel.texts.collectAsStateWithLifecycle()
    val transfers by viewModel.transfers.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val blockedIps by viewModel.blockedIps.collectAsStateWithLifecycle()
    val deviceNames by viewModel.deviceNames.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var showQrFullscreen by remember { mutableStateOf(false) }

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

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, settings.networkMode) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && settings.networkMode == NetworkMode.HOTSPOT) {
                viewModel.refreshHotspotDetection()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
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
            HomeScreen(
                serverState = serverState,
                networkSnapshot = networkState,
                qrBitmap = qrBitmap,
                networkMode = settings.networkMode,
                hotspotState = hotspotState,
                hotspotSharingUrl = hotspotSharingUrl,
                hotspotQrBitmap = hotspotQrBitmap,
                onRefreshHotspot = viewModel::refreshHotspotDetection,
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
                hotspotState = hotspotState,
                serverState = serverState,
                onUpdateNetworkMode = viewModel::updateNetworkMode,
                onRefreshHotspot = viewModel::refreshHotspotDetection,
                onUpdatePort = viewModel::updatePort,
                onUpdateDeviceName = viewModel::updateDeviceName,
                onUpdateMaxUploadMb = viewModel::updateMaxUploadMb,
                onUpdateRequireUploadApproval = viewModel::updateRequireUploadApproval,
                onUpdateRequireSessionToken = viewModel::updateRequireSessionToken,
                onUpdateCustomSessionToken = viewModel::updateCustomSessionToken,
                onUpdateSessionTimeout = viewModel::updateSessionTimeout,
                onUpdateKeepScreenAwake = viewModel::updateKeepScreenAwake,
                onClearTemporaryFiles = viewModel::clearTemporaryFiles,
                onOpenAbout = { navController.navigate(Routes.ABOUT) },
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
                isHotspot = settings.networkMode == NetworkMode.HOTSPOT || networkState.isHotspotOrPrivate,
                onRenameDevice = viewModel::renameDevice,
                onDisconnectDevice = viewModel::disconnectDevice,
                onBlockIp = viewModel::blockDeviceIp,
                onUnblockIp = viewModel::unblockDeviceIp,
                onBack = { navController.popBackStack() },
            )
        }
    }

    if (showQrFullscreen) {
        val isHotspotMode = settings.networkMode == NetworkMode.HOTSPOT
        val useRunningHotspotServer = isHotspotMode &&
            serverState.isActiveOrPrepared &&
            !serverState.accessUrl.isNullOrBlank()
        val activeQrBitmap = if (!isHotspotMode || useRunningHotspotServer) qrBitmap else hotspotQrBitmap
        val activeQrData = if (!isHotspotMode || useRunningHotspotServer) serverState.qrPayload else hotspotSharingUrl
        val activeCopyUrl = if (!isHotspotMode || useRunningHotspotServer) serverState.accessUrl else hotspotSharingUrl
        QrFullscreenDialog(
            qrBitmap = activeQrBitmap,
            qrData = activeQrData,
            onCopyUrl = {
                activeCopyUrl?.let { url ->
                    clipboardManager.setText(AnnotatedString(url))
                    Toast.makeText(context, "Access URL copied", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showQrFullscreen = false },
        )
    }
}

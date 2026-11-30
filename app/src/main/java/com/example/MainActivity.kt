package com.example

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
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

private object Routes {
    const val HOME = "home"
    const val SEND = "send"
    const val RECEIVE = "receive"
    const val TEXT = "text"
    const val SETTINGS = "settings"
    const val DEVICES = "devices"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LocalShareTheme {
                LocalShareRoot()
            }
        }
    }
}

@Composable
private fun LocalShareRoot(
    viewModel: MainViewModel = viewModel(),
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val clipboardManager = LocalClipboardManager.current
    val navController = rememberNavController()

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

    LaunchedEffect(Unit) {
        viewModel.toastEvents.collect { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.HOME,
        enterTransition = { fadeIn(animationSpec = tween(180)) },
        exitTransition = { fadeOut(animationSpec = tween(150)) },
    ) {
        composable(Routes.HOME) {
            HomeScreen(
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
                onExportFile = viewModel::exportReceivedFile,
                onExportAllFiles = { uri -> viewModel.exportAllFiles(uri) },
                onDeleteAllFiles = { viewModel.deleteAllFiles() },
                onTogglePinFile = viewModel::togglePinFile,
                onToggleArchiveFile = viewModel::toggleArchiveFile,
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
                onExportFile = viewModel::exportReceivedFile,
                onExportAllFiles = viewModel::exportAllFiles,
                onDeleteAllFiles = viewModel::deleteAllFiles,
                onTogglePinFile = viewModel::togglePinFile,
                onToggleArchiveFile = viewModel::toggleArchiveFile,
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
                onExportFile = viewModel::exportReceivedFile,
                onExportAllFiles = viewModel::exportAllFiles,
                onDeleteAllFiles = viewModel::deleteAllFiles,
                onTogglePinFile = viewModel::togglePinFile,
                onToggleArchiveFile = viewModel::toggleArchiveFile,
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
                onDeleteText = viewModel::deleteText,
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
                onUpdatePort = viewModel::updatePort,
                onUpdateDeviceName = viewModel::updateDeviceName,
                onUpdateMaxUploadMb = viewModel::updateMaxUploadMb,
                onUpdateRequireUploadApproval = viewModel::updateRequireUploadApproval,
                onUpdateRequireSessionToken = viewModel::updateRequireSessionToken,
                onUpdateCustomSessionToken = viewModel::updateCustomSessionToken,
                onUpdateSessionTimeout = viewModel::updateSessionTimeout,
                onUpdateKeepScreenAwake = viewModel::updateKeepScreenAwake,
                onClearTemporaryFiles = viewModel::clearTemporaryFiles,
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.DEVICES) {
            ConnectedDevicesScreen(
                sessions = sessions,
                blockedIps = blockedIps,
                deviceNames = deviceNames,
                isHotspot = networkState.isHotspotOrPrivate,
                onRenameDevice = viewModel::renameDevice,
                onDisconnectDevice = viewModel::disconnectDevice,
                onBlockIp = viewModel::blockDeviceIp,
                onUnblockIp = viewModel::unblockDeviceIp,
                onBack = { navController.popBackStack() },
            )
        }
    }

    if (showQrFullscreen) {
        QrFullscreenDialog(
            qrBitmap = qrBitmap,
            qrData = serverState.qrPayload,
            onCopyUrl = {
                serverState.accessUrl?.let { url ->
                    clipboardManager.setText(AnnotatedString(url))
                    Toast.makeText(context, "Access URL copied", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showQrFullscreen = false },
        )
    }
}

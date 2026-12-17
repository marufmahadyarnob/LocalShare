package com.example.ui.components

import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.p2p.P2pProtocol
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun HotspotQrScannerDialog(
    hasCameraPermission: Boolean = true,
    onQrDetected: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnDetected by rememberUpdatedState(onQrDetected)

    var pasteInput by remember { mutableStateOf("") }
    var invalidHint by remember { mutableStateOf<String?>(null) }
    var cameraError by remember(hasCameraPermission) {
        mutableStateOf(
            if (hasCameraPermission) null else "Camera permission not granted",
        )
    }
    val previewView = remember { PreviewView(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val alreadyHandled = remember { AtomicBoolean(false) }

    val qrReader = remember {
        MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                    DecodeHintType.TRY_HARDER to true,
                ),
            )
        }
    }

    DisposableEffect(lifecycleOwner, hasCameraPermission) {
        if (!hasCameraPermission) {
            return@DisposableEffect onDispose {
                analysisExecutor.shutdownNow()
            }
        }
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var boundProvider: ProcessCameraProvider? = null

        providerFuture.addListener(
            {
                runCatching {
                    val provider = providerFuture.get()
                    boundProvider = provider
                    val preview = Preview.Builder().build().apply {
                        surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setTargetResolution(Size(960, 720))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()

                    analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                        try {
                            if (alreadyHandled.get()) return@setAnalyzer
                            val plane = imageProxy.planes.firstOrNull() ?: return@setAnalyzer
                            val width = imageProxy.width
                            val height = imageProxy.height
                            if (width <= 0 || height <= 0) return@setAnalyzer

                            val buffer = plane.buffer
                            val rowStride = plane.rowStride
                            val packed = ByteArray(width * height)
                            val rowData = ByteArray(rowStride)
                            for (row in 0 until height) {
                                val remaining = buffer.remaining()
                                if (remaining <= 0) break
                                val toRead = minOf(rowStride, remaining)
                                buffer.get(rowData, 0, toRead)
                                System.arraycopy(rowData, 0, packed, row * width, minOf(width, toRead))
                            }

                            val source = PlanarYUVLuminanceSource(
                                packed,
                                width,
                                height,
                                0,
                                0,
                                width,
                                height,
                                false,
                            )
                            val bitmap = BinaryBitmap(HybridBinarizer(source))
                            val text = runCatching { qrReader.decodeWithState(bitmap).text }
                                .getOrNull()
                                ?.trim()
                            qrReader.reset()

                            if (!text.isNullOrBlank()) {
                                val parsed = P2pProtocol.PairingQrPayload.parse(text)
                                if (parsed != null && alreadyHandled.compareAndSet(false, true)) {
                                    ContextCompat.getMainExecutor(context).execute {
                                        latestOnDetected(text)
                                    }
                                }
                            }
                        } finally {
                            imageProxy.close()
                        }
                    }

                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                }.onFailure { err ->
                    cameraError = err.message ?: "Camera unavailable"
                }
            },
            ContextCompat.getMainExecutor(context),
        )

        onDispose {
            runCatching { boundProvider?.unbindAll() }
            analysisExecutor.shutdownNow()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            shape = RoundedCornerShape(24.dp),
            color = MidnightSurface,
            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.34f)),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            tint = ElectricBlue,
                        )
                        Text(
                            text = "Scan Host QR Code",
                            style = MaterialTheme.typography.titleLarge,
                            color = PrimaryText,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("qr_scanner_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close scanner",
                            tint = SecondaryText,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MidnightBackground)
                        .border(1.5.dp, ElectricBlue.copy(alpha = 0.5f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (cameraError == null) {
                        AndroidView(
                            factory = { previewView },
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .size(190.dp)
                                .border(2.dp, SuccessGreen.copy(alpha = 0.85f), RoundedCornerShape(18.dp)),
                        )
                    } else {
                        Text(
                            text = "Camera preview unavailable ($cameraError).\nPaste the Host pairing link below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = WarningAmber,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }

                Text(
                    text = "Or paste Host pairing link",
                    style = MaterialTheme.typography.labelMedium,
                    color = SecondaryText,
                )

                OutlinedTextField(
                    value = pasteInput,
                    onValueChange = {
                        pasteInput = it
                        invalidHint = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_scanner_paste_input"),
                    placeholder = { Text("localshare://p2p?...") },
                    singleLine = true,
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

                if (invalidHint != null) {
                    Text(
                        text = invalidHint.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = WarningAmber,
                    )
                }

                Button(
                    onClick = {
                        val trimmed = pasteInput.trim()
                        if (P2pProtocol.PairingQrPayload.parse(trimmed) != null) {
                            onQrDetected(trimmed)
                        } else {
                            invalidHint = "Enter a valid LocalShare pairing QR link"
                        }
                    },
                    enabled = pasteInput.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("qr_scanner_paste_connect_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricBlue,
                        contentColor = MidnightBackground,
                    ),
                ) {
                    Text("Pair with Pasted Link", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

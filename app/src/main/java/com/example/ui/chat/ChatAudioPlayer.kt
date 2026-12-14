package com.example.ui.chat

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightBackground
import com.example.ui.theme.MidnightElevatedSurface
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryText
import kotlinx.coroutines.delay
import java.io.File
import java.util.UUID

class HostVoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    fun start(): Boolean {
        releaseInternal()
        val tmpDir = File(context.cacheDir, "chat_tmp").apply { mkdirs() }
        val file = File(tmpDir, "voice_${UUID.randomUUID()}.m4a")
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        return try {
            rec.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96_000)
                setAudioSamplingRate(44_100)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = rec
            outputFile = file
            startedAtMs = System.currentTimeMillis()
            true
        } catch (_: Exception) {
            runCatching { rec.release() }
            runCatching { file.delete() }
            recorder = null
            outputFile = null
            false
        }
    }

    fun stopAndReturn(): Pair<File, Long>? {
        val rec = recorder ?: return null
        val file = outputFile
        val duration = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
        recorder = null
        outputFile = null
        return try {
            rec.stop()
            rec.release()
            if (file != null && file.exists() && file.length() > 0L) file to duration else {
                runCatching { file?.delete() }
                null
            }
        } catch (_: Exception) {
            runCatching { rec.release() }
            runCatching { file?.delete() }
            null
        }
    }

    fun cancel() {
        val file = outputFile
        releaseInternal()
        runCatching { file?.delete() }
    }

    private fun releaseInternal() {
        recorder?.let { rec ->
            runCatching { rec.stop() }
            runCatching { rec.release() }
        }
        recorder = null
        outputFile = null
    }
}

@Composable
fun ChatVoicePlayerBubble(
    localFilePath: String,
    fallbackDurationMs: Long,
    label: String,
    isOutgoing: Boolean,
    modifier: Modifier = Modifier,
) {
    var isPlaying by remember(localFilePath) { mutableStateOf(false) }
    var speed by remember(localFilePath) { mutableFloatStateOf(1f) }
    var positionMs by remember(localFilePath) { mutableIntStateOf(0) }
    var durationMs by remember(localFilePath) { mutableIntStateOf(fallbackDurationMs.toInt().coerceAtLeast(0)) }
    var loadError by remember(localFilePath) { mutableStateOf(false) }

    val mediaPlayer = remember(localFilePath) {
        MediaPlayer()
    }

    DisposableEffect(localFilePath) {
        onDispose {
            runCatching {
                if (mediaPlayer.isPlaying) mediaPlayer.stop()
                mediaPlayer.release()
            }
        }
    }

    var prepared by remember(localFilePath) { mutableStateOf(false) }

    LaunchedEffect(isPlaying, localFilePath) {
        while (isPlaying) {
            runCatching {
                if (mediaPlayer.isPlaying) {
                    positionMs = mediaPlayer.currentPosition
                    if (mediaPlayer.duration > 0) durationMs = mediaPlayer.duration
                } else {
                    isPlaying = false
                }
            }.onFailure { isPlaying = false }
            delay(150L)
        }
    }

    fun ensurePreparedAndPlay() {
        val file = File(localFilePath)
        if (!file.exists()) {
            loadError = true
            return
        }
        try {
            if (!prepared) {
                mediaPlayer.reset()
                mediaPlayer.setDataSource(file.absolutePath)
                mediaPlayer.prepare()
                mediaPlayer.setOnCompletionListener {
                    isPlaying = false
                    positionMs = 0
                }
                if (mediaPlayer.duration > 0) durationMs = mediaPlayer.duration
                prepared = true
            }
            runCatching {
                mediaPlayer.playbackParams = mediaPlayer.playbackParams.setSpeed(speed)
            }
            mediaPlayer.start()
            isPlaying = true
            loadError = false
        } catch (_: Exception) {
            loadError = true
            isPlaying = false
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button) {
                    if (isPlaying) {
                        runCatching { mediaPlayer.pause() }
                        isPlaying = false
                    } else {
                        ensurePreparedAndPlay()
                    }
                }
                .testTag("voice_play_toggle"),
            shape = CircleShape,
            color = if (isOutgoing) ElectricBlue else MidnightElevatedSurface,
            border = BorderStroke(1.dp, if (isOutgoing) ElectricBlue else BorderSlate),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause audio" else "Play audio",
                    tint = if (isOutgoing) MidnightBackground else ElectricBlue,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = ElectricBlue,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (loadError) "Audio unavailable" else label,
                    style = MaterialTheme.typography.labelMedium,
                    color = PrimaryText,
                    maxLines = 1,
                )
            }
            val progress = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp)),
                color = ElectricBlue,
                trackColor = BorderSlate,
            )
            Text(
                text = if (isPlaying || positionMs > 0) {
                    "${formatAudioDuration(positionMs.toLong())} / ${formatAudioDuration(durationMs.toLong())}"
                } else {
                    formatAudioDuration(durationMs.toLong())
                },
                style = MaterialTheme.typography.labelSmall,
                color = SecondaryText,
            )
        }

        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(role = Role.Button) {
                    val next = when {
                        speed < 1.25f -> 1.5f
                        speed < 1.75f -> 2f
                        else -> 1f
                    }
                    speed = next
                    if (prepared) {
                        runCatching {
                            mediaPlayer.playbackParams = mediaPlayer.playbackParams.setSpeed(next)
                        }
                    }
                }
                .testTag("voice_speed_toggle"),
            shape = RoundedCornerShape(999.dp),
            color = MidnightElevatedSurface,
            border = BorderStroke(1.dp, BorderSlate),
        ) {
            val speedText = when {
                speed >= 1.9f -> "2x"
                speed >= 1.4f -> "1.5x"
                else -> "1x"
            }
            Text(
                text = speedText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = ElectricBlue,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            )
        }
    }
}

fun formatAudioDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format("%d:%02d", mins, secs)
}

package com.example.transfer

import com.example.domain.model.TransferDirection
import com.example.domain.model.TransferRecord
import com.example.domain.model.TransferStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.Closeable
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class TransferManager {

    class TransferControl(
        val id: String,
        val cancelled: AtomicBoolean = AtomicBoolean(false),
        @Volatile var activeStream: Closeable? = null,
        @Volatile var lastUiEmitMs: Long = 0L,
        @Volatile var lastActivityMs: Long = 0L,
        @Volatile var lastSpeedSampleMs: Long = 0L,
        @Volatile var lastSpeedSampleBytes: Long = 0L,
        @Volatile var lastSpeedBps: Long = 0L,
    ) {
        fun cancel() {
            cancelled.set(true)
            runCatching { activeStream?.close() }
        }
    }

    private val records = ConcurrentHashMap<String, TransferRecord>()
    private val controls = ConcurrentHashMap<String, TransferControl>()

    private val _transfers = MutableStateFlow<List<TransferRecord>>(emptyList())
    val transfers: StateFlow<List<TransferRecord>> = _transfers.asStateFlow()

    fun startTransfer(
        fileName: String,
        direction: TransferDirection,
        totalBytes: Long,
        clientIp: String,
        requestedId: String? = null,
    ): TransferControl {
        val id = requestedId?.takeIf { it.isNotBlank() && it.length <= 64 } ?: UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val control = TransferControl(
            id = id,
            lastUiEmitMs = now,
            lastActivityMs = now,
            lastSpeedSampleMs = now,
        )
        controls[id] = control
        records[id] = TransferRecord(
            id = id,
            fileName = fileName,
            direction = direction,
            status = TransferStatus.IN_PROGRESS,
            bytesTransferred = 0L,
            totalBytes = totalBytes.coerceAtLeast(0L),
            speedBytesPerSec = 0L,
            clientIp = clientIp,
            startedAtMs = now,
        )
        emitSorted()
        return control
    }

    fun updateProgress(
        id: String,
        bytesTransferred: Long,
        totalBytes: Long? = null,
    ) {
        val current = records[id] ?: return
        if (current.status != TransferStatus.IN_PROGRESS) return
        val now = System.currentTimeMillis()
        val control = controls[id]
        control?.lastActivityMs = now
        val speed = if (control != null) {
            val windowMs = now - control.lastSpeedSampleMs
            if (windowMs >= 350L) {
                val deltaBytes = (bytesTransferred - control.lastSpeedSampleBytes).coerceAtLeast(0L)
                val instantBps = (deltaBytes * 1000L) / windowMs
                control.lastSpeedSampleMs = now
                control.lastSpeedSampleBytes = bytesTransferred
                control.lastSpeedBps = if (control.lastSpeedBps > 0L) {
                    ((control.lastSpeedBps * 3L) + (instantBps * 7L)) / 10L
                } else {
                    instantBps
                }
                control.lastSpeedBps
            } else if (control.lastSpeedBps > 0L) {
                control.lastSpeedBps
            } else {
                val elapsedMs = (now - current.startedAtMs).coerceAtLeast(1L)
                (bytesTransferred * 1000L) / elapsedMs
            }
        } else {
            val elapsedMs = (now - current.startedAtMs).coerceAtLeast(1L)
            (bytesTransferred * 1000L) / elapsedMs
        }

        val updated = current.copy(
            bytesTransferred = bytesTransferred,
            totalBytes = totalBytes ?: current.totalBytes,
            speedBytesPerSec = speed,
        )
        records[id] = updated

        if (control == null || now - control.lastUiEmitMs >= 120L) {
            control?.lastUiEmitMs = now
            emitSorted()
        }
    }

    fun completeTransfer(id: String, finalBytes: Long) {
        val current = records[id] ?: return
        val now = System.currentTimeMillis()
        val elapsedMs = (now - current.startedAtMs).coerceAtLeast(1L)
        val avgSpeed = (finalBytes * 1000L) / elapsedMs
        records[id] = current.copy(
            status = TransferStatus.COMPLETED,
            bytesTransferred = finalBytes,
            totalBytes = if (current.totalBytes > 0L) current.totalBytes else finalBytes,
            speedBytesPerSec = avgSpeed,
        )
        controls.remove(id)
        emitSorted()
    }

    fun failTransfer(id: String, message: String) {
        val current = records[id] ?: return
        if (current.status == TransferStatus.CANCELLED) {
            controls.remove(id)
            return
        }
        records[id] = current.copy(
            status = TransferStatus.FAILED,
            errorMessage = message,
        )
        controls.remove(id)
        emitSorted()
    }

    fun cancelTransfer(id: String): Boolean {
        val control = controls.remove(id)
        control?.cancel()
        val current = records[id] ?: return false
        if (current.status == TransferStatus.IN_PROGRESS) {
            records[id] = current.copy(
                status = TransferStatus.CANCELLED,
                errorMessage = "Cancelled",
            )
            emitSorted()
            return true
        }
        return false
    }

    fun cancelAllActive() {
        controls.keys.toList().forEach { cancelTransfer(it) }
    }

    fun failStaleTransfers(maxIdleMs: Long = 120_000L, nowMs: Long = System.currentTimeMillis()): Int {
        var expired = 0
        for (control in controls.values.toList()) {
            if (nowMs - control.lastActivityMs > maxIdleMs) {
                control.cancel()
                failTransfer(control.id, "Transfer timed out")
                expired++
            }
        }
        return expired
    }

    fun clearFinished() {
        val finishedIds = records.values
            .filter { it.status != TransferStatus.IN_PROGRESS }
            .map { it.id }
        finishedIds.forEach { records.remove(it) }
        emitSorted()
    }

    private fun emitSorted() {
        _transfers.value = records.values
            .sortedByDescending { it.startedAtMs }
            .take(50)
    }
}

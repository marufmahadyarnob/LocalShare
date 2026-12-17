package com.example.p2p

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class P2pTransferTracker {

    class TransferJobControl(
        val id: String,
        val paused: AtomicBoolean = AtomicBoolean(false),
        val cancelled: AtomicBoolean = AtomicBoolean(false),
    ) {
        private val closeables = ConcurrentHashMap.newKeySet<Closeable>()

        @Volatile
        var lastUiEmitMs: Long = 0L

        @Volatile
        var lastSpeedSampleMs: Long = System.currentTimeMillis()

        @Volatile
        var lastSpeedSampleBytes: Long = 0L

        @Volatile
        var lastSpeedBps: Long = 0L

        fun registerCloseable(c: Closeable) {
            if (paused.get() || cancelled.get()) {
                runCatching { c.close() }
                return
            }
            closeables.add(c)
        }

        fun unregisterCloseable(c: Closeable) {
            closeables.remove(c)
        }

        fun closeAllActive() {
            val list = closeables.toList()
            closeables.clear()
            list.forEach { runCatching { it.close() } }
        }
    }

    private val itemsMap = ConcurrentHashMap<String, P2pTransferItem>()
    private val controls = ConcurrentHashMap<String, TransferJobControl>()
    private val executionLocks = ConcurrentHashMap<String, Any>()

    private val _transfers = MutableStateFlow<List<P2pTransferItem>>(emptyList())
    val transfers: StateFlow<List<P2pTransferItem>> = _transfers.asStateFlow()

    fun executionLockFor(id: String): Any = executionLocks.computeIfAbsent(id) { Any() }

    @Synchronized
    fun upsert(item: P2pTransferItem): P2pTransferItem {
        itemsMap[item.id] = item
        emitNow()
        return item
    }

    fun get(id: String): P2pTransferItem? = itemsMap[id]

    fun getControl(id: String): TransferJobControl? = controls[id]

    @Synchronized
    fun createOrResetControl(id: String, initialBytes: Long = 0L): TransferJobControl {
        controls.remove(id)?.closeAllActive()
        val now = System.currentTimeMillis()
        val ctrl = TransferJobControl(id).apply {
            lastUiEmitMs = now
            lastSpeedSampleMs = now
            lastSpeedSampleBytes = initialBytes
        }
        controls[id] = ctrl
        return ctrl
    }

    @Synchronized
    fun tryStartQueuedJob(id: String): TransferJobControl? {
        val current = itemsMap[id] ?: return null
        if (current.status != P2pTransferStatus.QUEUED) return null
        val ctrl = createOrResetControl(id, current.bytesTransferred)
        itemsMap[id] = current.copy(
            status = P2pTransferStatus.TRANSFERRING,
            updatedAtMs = System.currentTimeMillis(),
        )
        emitNow()
        return ctrl
    }

    @Synchronized
    fun requestPause(id: String): Boolean {
        val current = itemsMap[id] ?: return false
        if (!current.canPause) return false
        val ctrl = controls[id]
        ctrl?.paused?.set(true)
        ctrl?.closeAllActive()
        itemsMap[id] = current.copy(
            status = P2pTransferStatus.PAUSED,
            speedBytesPerSec = 0L,
            etaSeconds = null,
            errorMessage = "Paused",
            updatedAtMs = System.currentTimeMillis(),
        )
        emitNow()
        return true
    }

    @Synchronized
    fun requestResume(id: String): Boolean {
        val current = itemsMap[id] ?: return false
        if (!current.canResume) return false
        controls.remove(id)?.closeAllActive()
        itemsMap[id] = current.copy(
            status = P2pTransferStatus.QUEUED,
            speedBytesPerSec = 0L,
            etaSeconds = null,
            errorMessage = null,
            updatedAtMs = System.currentTimeMillis(),
        )
        emitNow()
        return true
    }

    @Synchronized
    fun requestRetry(id: String): Boolean {
        val current = itemsMap[id] ?: return false
        if (!current.canRetry) return false
        controls.remove(id)?.closeAllActive()
        itemsMap[id] = current.copy(
            status = P2pTransferStatus.QUEUED,
            speedBytesPerSec = 0L,
            etaSeconds = null,
            errorMessage = null,
            updatedAtMs = System.currentTimeMillis(),
        )
        emitNow()
        return true
    }

    @Synchronized
    fun requestCancel(id: String, reason: String = "Cancelled"): P2pTransferItem? {
        val current = itemsMap[id] ?: return null
        if (!current.canCancel) return null
        val ctrl = controls[id]
        ctrl?.cancelled?.set(true)
        ctrl?.closeAllActive()
        val updated = current.copy(
            status = P2pTransferStatus.CANCELLED,
            speedBytesPerSec = 0L,
            etaSeconds = null,
            errorMessage = reason,
            updatedAtMs = System.currentTimeMillis(),
        )
        itemsMap[id] = updated
        emitNow()
        return updated
    }

    @Synchronized
    fun releaseControl(id: String, expected: TransferJobControl? = null) {
        val current = controls[id] ?: return
        if (expected == null || current === expected) {
            controls.remove(id)
            current.closeAllActive()
        }
    }

    @Synchronized
    fun updateProgress(
        id: String,
        bytesTransferred: Long,
        totalBytes: Long? = null,
    ) {
        val current = itemsMap[id] ?: return
        if (current.status != P2pTransferStatus.TRANSFERRING) return

        val now = System.currentTimeMillis()
        val ctrl = controls[id]
        if (ctrl != null && (ctrl.cancelled.get() || ctrl.paused.get())) return

        val resolvedTotal = totalBytes ?: current.totalBytes
        val speedBps = computeSmoothedSpeed(ctrl, current.startedAtMs, bytesTransferred, now)
        val remaining = (resolvedTotal - bytesTransferred).coerceAtLeast(0L)
        val etaSec = when {
            remaining <= 0L -> 0L
            speedBps > 0L -> (remaining / speedBps).coerceAtLeast(1L)
            else -> null
        }

        itemsMap[id] = current.copy(
            bytesTransferred = bytesTransferred.coerceAtLeast(0L),
            totalBytes = resolvedTotal,
            speedBytesPerSec = speedBps,
            etaSeconds = etaSec,
            updatedAtMs = now,
        )

        if (ctrl == null || now - ctrl.lastUiEmitMs >= 110L) {
            ctrl?.lastUiEmitMs = now
            emitNow()
        }
    }

    @Synchronized
    fun updateStatusForControl(
        id: String,
        expected: TransferJobControl,
        status: P2pTransferStatus,
        bytesTransferred: Long? = null,
        sha256Hex: String? = null,
        integrityVerified: Boolean? = null,
        errorMessage: String? = null,
        partialTempPath: String? = null,
        savedLocalPath: String? = null,
        clearSpeed: Boolean = false,
    ): P2pTransferItem? {
        if (controls[id] !== expected) return itemsMap[id]
        return updateStatus(
            id = id,
            status = status,
            bytesTransferred = bytesTransferred,
            sha256Hex = sha256Hex,
            integrityVerified = integrityVerified,
            errorMessage = errorMessage,
            partialTempPath = partialTempPath,
            savedLocalPath = savedLocalPath,
            clearSpeed = clearSpeed,
        )
    }

    @Synchronized
    fun updateStatus(
        id: String,
        status: P2pTransferStatus,
        bytesTransferred: Long? = null,
        sha256Hex: String? = null,
        integrityVerified: Boolean? = null,
        errorMessage: String? = null,
        partialTempPath: String? = null,
        savedLocalPath: String? = null,
        clearSpeed: Boolean = false,
    ): P2pTransferItem? {
        val current = itemsMap[id] ?: return null
        // Never allow an in-flight worker completion/failure to overwrite an explicit CANCELLED state
        if (current.status == P2pTransferStatus.CANCELLED && status != P2pTransferStatus.QUEUED) {
            return current
        }
        val now = System.currentTimeMillis()
        val updated = current.copy(
            status = status,
            bytesTransferred = bytesTransferred ?: current.bytesTransferred,
            speedBytesPerSec = if (clearSpeed) 0L else current.speedBytesPerSec,
            etaSeconds = if (clearSpeed) null else current.etaSeconds,
            sha256Hex = sha256Hex ?: current.sha256Hex,
            integrityVerified = integrityVerified ?: current.integrityVerified,
            errorMessage = errorMessage,
            partialTempPath = partialTempPath ?: current.partialTempPath,
            savedLocalPath = savedLocalPath ?: current.savedLocalPath,
            updatedAtMs = now,
        )
        itemsMap[id] = updated
        emitNow()
        return updated
    }

    @Synchronized
    fun clearFinished(): Int {
        val toRemove = itemsMap.values
            .filter {
                it.status == P2pTransferStatus.COMPLETED ||
                    it.status == P2pTransferStatus.FAILED ||
                    it.status == P2pTransferStatus.CANCELLED
            }
            .map { it.id }
        toRemove.forEach {
            itemsMap.remove(it)
            releaseControl(it)
        }
        emitNow()
        return toRemove.size
    }

    @Synchronized
    fun cancelAllActive(): List<String> {
        val ids = itemsMap.values
            .filter { it.canCancel }
            .map { it.id }
        ids.forEach { requestCancel(it, "Cancelled") }
        return ids
    }

    @Synchronized
    fun clearAll() {
        controls.keys.toList().forEach { releaseControl(it) }
        itemsMap.clear()
        emitNow()
    }

    private fun computeSmoothedSpeed(
        ctrl: TransferJobControl?,
        startedAtMs: Long,
        bytesTransferred: Long,
        now: Long,
    ): Long {
        if (ctrl != null) {
            val windowMs = now - ctrl.lastSpeedSampleMs
            if (windowMs >= 300L) {
                val delta = (bytesTransferred - ctrl.lastSpeedSampleBytes).coerceAtLeast(0L)
                val instant = (delta * 1000L) / windowMs
                ctrl.lastSpeedSampleMs = now
                ctrl.lastSpeedSampleBytes = bytesTransferred
                ctrl.lastSpeedBps = if (ctrl.lastSpeedBps > 0L) {
                    ((ctrl.lastSpeedBps * 3L) + (instant * 7L)) / 10L
                } else {
                    instant
                }
                return ctrl.lastSpeedBps
            }
            if (ctrl.lastSpeedBps > 0L) return ctrl.lastSpeedBps
        }
        val elapsed = (now - startedAtMs).coerceAtLeast(1L)
        return (bytesTransferred * 1000L) / elapsed
    }

    private fun emitNow() {
        _transfers.value = itemsMap.values
            .sortedByDescending { it.startedAtMs }
            .take(80)
    }
}

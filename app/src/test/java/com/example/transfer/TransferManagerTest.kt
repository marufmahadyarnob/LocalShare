package com.example.transfer

import com.example.domain.model.TransferDirection
import com.example.domain.model.TransferStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferManagerTest {

    @Test
    fun `transfer progress, completion, and cancellation update state accurately`() {
        val manager = TransferManager()
        val ctrl = manager.startTransfer(
            fileName = "archive.zip",
            direction = TransferDirection.UPLOAD,
            totalBytes = 1000L,
            clientIp = "192.168.1.50",
        )

        manager.updateProgress(ctrl.id, 500L, 1000L)
        manager.completeTransfer(ctrl.id, 1000L)
        val done = manager.transfers.value.first { it.id == ctrl.id }
        assertEquals(TransferStatus.COMPLETED, done.status)
        assertEquals(1f, done.progressFraction, 0.001f)

        val ctrl2 = manager.startTransfer(
            fileName = "movie.mp4",
            direction = TransferDirection.DOWNLOAD,
            totalBytes = 5000L,
            clientIp = "192.168.1.51",
            requestedId = "custom-dl-42",
        )
        assertEquals("custom-dl-42", ctrl2.id)
        assertTrue(manager.cancelTransfer(ctrl2.id))
        assertTrue(ctrl2.cancelled.get())
        val cancelled = manager.transfers.value.first { it.id == ctrl2.id }
        assertEquals(TransferStatus.CANCELLED, cancelled.status)

        val ctrl3 = manager.startTransfer(
            fileName = "broken.bin",
            direction = TransferDirection.UPLOAD,
            totalBytes = 2000L,
            clientIp = "192.168.1.52",
        )
        manager.failTransfer(ctrl3.id, "Upload interrupted")
        val failed = manager.transfers.value.first { it.id == ctrl3.id }
        assertEquals(TransferStatus.FAILED, failed.status)
        assertEquals("Upload interrupted", failed.errorMessage)

        val activeCtrl = manager.startTransfer(
            fileName = "live.zip",
            direction = TransferDirection.DOWNLOAD,
            totalBytes = 9000L,
            clientIp = "192.168.1.53",
        )
        manager.clearFinished()
        assertEquals(listOf(activeCtrl.id), manager.transfers.value.map { it.id })

        manager.cancelAllActive()
        assertTrue(activeCtrl.cancelled.get())
        assertEquals(TransferStatus.CANCELLED, manager.transfers.value.first().status)
    }

    @Test
    fun `failStaleTransfers fails idle transfers while preserving active ones`() {
        val manager = TransferManager()
        val staleCtrl = manager.startTransfer(
            fileName = "stalled.iso",
            direction = TransferDirection.UPLOAD,
            totalBytes = 10_000L,
            clientIp = "192.168.1.60",
        )
        val freshCtrl = manager.startTransfer(
            fileName = "active.iso",
            direction = TransferDirection.DOWNLOAD,
            totalBytes = 10_000L,
            clientIp = "192.168.1.61",
        )

        val now = System.currentTimeMillis()
        staleCtrl.lastActivityMs = now - 200_000L
        freshCtrl.lastActivityMs = now - 1_000L

        val reaped = manager.failStaleTransfers(maxIdleMs = 120_000L, nowMs = now)
        assertEquals(1, reaped)
        assertTrue(staleCtrl.cancelled.get())
        assertEquals(TransferStatus.FAILED, manager.transfers.value.first { it.id == staleCtrl.id }.status)
        assertEquals(TransferStatus.IN_PROGRESS, manager.transfers.value.first { it.id == freshCtrl.id }.status)
    }
}

package com.example.p2p

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import com.example.domain.model.AppSettings
import com.example.storage.FileManager
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class P2pTransferEngineIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class IsolatedDirContext(
        base: Context,
        private val customFilesDir: File,
        private val customCacheDir: File,
    ) : ContextWrapper(base) {
        override fun getFilesDir(): File = customFilesDir.apply { mkdirs() }
        override fun getCacheDir(): File = customCacheDir.apply { mkdirs() }
    }

    private data class TestHarness(
        val hostFiles: FileManager,
        val guestFiles: FileManager,
        val pairingManager: P2pPairingManager,
        val trackerHost: P2pTransferTracker,
        val trackerGuest: P2pTransferTracker,
        val hostHandler: P2pHostTransferHandler,
        val hostServer: P2pHostServer,
        val guestClient: P2pGuestClient,
        val guestManager: P2pGuestTransferManager,
        val port: Int,
        val pairingToken: String,
    ) {
        fun close() {
            guestManager.shutdown()
            guestClient.disconnect()
            hostHandler.shutdown()
            hostServer.stop()
        }
    }

    private fun createHarness(maxUploadMb: Int = 512): TestHarness {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val hostCtx = IsolatedDirContext(base, tempFolder.newFolder("host_files"), tempFolder.newFolder("host_cache"))
        val guestCtx = IsolatedDirContext(base, tempFolder.newFolder("guest_files"), tempFolder.newFolder("guest_cache"))

        val hostFiles = FileManager(hostCtx)
        val guestFiles = FileManager(guestCtx)
        val pairingManager = P2pPairingManager()
        val (pairingToken, _) = pairingManager.rotatePairingSession(timeoutMinutes = 30)

        val trackerHost = P2pTransferTracker()
        val trackerGuest = P2pTransferTracker()
        val settings = AppSettings(maxUploadMb = maxUploadMb, requireUploadApproval = false)

        lateinit var hostServer: P2pHostServer
        val hostHandler = P2pHostTransferHandler(
            pairingManager = pairingManager,
            fileManager = hostFiles,
            tracker = trackerHost,
            settingsProvider = { settings },
            sendCancelToPeer = { sessTok, tid ->
                hostServer.sendToPeer(sessTok, P2pProtocol.TYPE_TRANSFER_CANCEL, JSONObject().put("transferId", tid))
            },
        )
        lateinit var guestManager: P2pGuestTransferManager

        hostServer = P2pHostServer(
            pairingManager = pairingManager,
            hostNameProvider = { "TestHost" },
            maxUploadBytesProvider = { settings.maxUploadBytes },
            onControlFrame = { session, type, payload, writer ->
                hostHandler.handleControlFrame(session, type, payload, writer)
            },
            onBinaryStreamAccepted = { sock, input, output, remoteIp ->
                hostHandler.handleBinaryStream(sock, input, output, remoteIp)
            },
        )

        val guestClient = P2pGuestClient(
            guestId = "guest-test-01",
            guestNameProvider = { "TestGuest" },
            onControlFrame = { type, payload ->
                guestManager.handleControlFrame(type, payload)
            },
        )
        guestManager = P2pGuestTransferManager(
            context = guestCtx,
            guestClient = guestClient,
            fileManager = guestFiles,
            tracker = trackerGuest,
        )

        val port = hostServer.start(desiredPort = 0)
        val conn = guestClient.connect("127.0.0.1", port, pairingToken = pairingToken)
        assertEquals(P2pGuestConnectionStatus.CONNECTED, conn.status)

        return TestHarness(
            hostFiles = hostFiles,
            guestFiles = guestFiles,
            pairingManager = pairingManager,
            trackerHost = trackerHost,
            trackerGuest = trackerGuest,
            hostHandler = hostHandler,
            hostServer = hostServer,
            guestClient = guestClient,
            guestManager = guestManager,
            port = port,
            pairingToken = pairingToken,
        )
    }

    private fun writeRandomFile(name: String, sizeBytes: Int, seed: Long = 42L): File {
        val f = tempFolder.newFile(name)
        val rng = Random(seed)
        val buf = ByteArray(minOf(sizeBytes, 64 * 1024).coerceAtLeast(1))
        var remaining = sizeBytes
        f.outputStream().use { out ->
            while (remaining > 0) {
                rng.nextBytes(buf)
                val chunk = minOf(remaining, buf.size)
                out.write(buf, 0, chunk)
                remaining -= chunk
            }
        }
        return f
    }

    private fun awaitCondition(timeoutMs: Long = 10_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(25L)
        }
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    @Test
    fun `bidirectional streaming upload and download verify SHA-256 and handle zero-byte and sanitized filenames`() {
        val harness = createHarness()
        try {
            val binarySrc = writeRandomFile("large_payload.bin", 1_200_000, seed = 1001L)
            val emptySrc = writeRandomFile("empty_doc.txt", 0, seed = 1L)
            val traversalSrc = writeRandomFile("evil_payload.txt", 4096, seed = 77L)

            val expectedBinarySha = P2pStreamCodec.sha256Hex(binarySrc)
            val expectedEmptySha = P2pStreamCodec.sha256Hex(emptySrc)

            val queued = harness.guestManager.enqueueSendSources(
                listOf(
                    P2pTransferSource("large_payload.bin", binarySrc.length(), "application/octet-stream", localFile = binarySrc),
                    P2pTransferSource("empty_doc.txt", emptySrc.length(), "text/plain", localFile = emptySrc),
                    P2pTransferSource("../../etc/passwd\u0000.sh", traversalSrc.length(), "text/plain", localFile = traversalSrc),
                ),
            )
            assertEquals(3, queued.size)

            awaitCondition {
                queued.all { item ->
                    harness.trackerGuest.get(item.id)?.status == P2pTransferStatus.COMPLETED
                }
            }

            queued.forEach { item ->
                val done = harness.trackerGuest.get(item.id)!!
                assertTrue(done.integrityVerified)
            }

            val hostStored = harness.hostFiles.files.value
            assertEquals(3, hostStored.size)

            val storedBinary = hostStored.first { it.displayName == "large_payload.bin" }
            assertEquals(expectedBinarySha, P2pStreamCodec.sha256Hex(File(storedBinary.localFilePath!!)))

            val storedEmpty = hostStored.first { it.displayName == "empty_doc.txt" }
            assertEquals(0L, storedEmpty.sizeBytes)
            assertEquals(expectedEmptySha, P2pStreamCodec.sha256Hex(File(storedEmpty.localFilePath!!)))

            // Path traversal filename strictly confined to uploadsDir
            val sanitizedItem = hostStored.first { it.displayName.contains("passwd") }
            assertFalse(sanitizedItem.displayName.contains(".."))
            assertFalse(sanitizedItem.displayName.contains("/"))
            val canonicalSaved = File(sanitizedItem.localFilePath!!).canonicalFile
            assertTrue(canonicalSaved.toPath().startsWith(harness.hostFiles.uploadsDir.canonicalFile.toPath()))

            // Now test Guest requesting Host file list and downloading back to Guest storage
            assertTrue(harness.guestManager.requestHostFileList())
            awaitCondition { harness.guestManager.remoteHostFiles.value.size == 3 }

            val remoteToDownload = harness.guestManager.remoteHostFiles.value.first { it.displayName == "large_payload.bin" }
            val dlItems = harness.guestManager.enqueueDownloads(listOf(remoteToDownload))
            assertEquals(1, dlItems.size)
            val dlId = dlItems.first().id

            awaitCondition {
                harness.trackerGuest.get(dlId)?.status == P2pTransferStatus.COMPLETED
            }
            val finishedDl = harness.trackerGuest.get(dlId)!!
            assertTrue(finishedDl.integrityVerified)
            assertEquals(expectedBinarySha, finishedDl.sha256Hex)
            assertNotNull(finishedDl.savedLocalPath)
            assertEquals(expectedBinarySha, P2pStreamCodec.sha256Hex(File(finishedDl.savedLocalPath!!)))
        } finally {
            harness.close()
        }
    }

    @Test
    fun `pause and resume transfer completes without corruption and cancel removes incomplete transfer`() {
        val harness = createHarness()
        try {
            // 1. Seed a 3 MB file on Host so Guest can download, pause, resume, and verify SHA-256
            val seedFile = writeRandomFile("host_seed.bin", 3 * 1024 * 1024, seed = 999L)
            val expectedSha = P2pStreamCodec.sha256Hex(seedFile)
            harness.hostFiles.commitUploadedFile(seedFile, "host_seed.bin")

            assertTrue(harness.guestManager.requestHostFileList())
            awaitCondition { harness.guestManager.remoteHostFiles.value.any { it.displayName == "host_seed.bin" } }

            val remote = harness.guestManager.remoteHostFiles.value.first { it.displayName == "host_seed.bin" }
            val dlId = harness.guestManager.enqueueDownloads(listOf(remote)).first().id

            // Pause immediately once started/queued or during transfer, then resume and verify integrity
            awaitCondition {
                val st = harness.trackerGuest.get(dlId)?.status
                st == P2pTransferStatus.TRANSFERRING || st == P2pTransferStatus.COMPLETED
            }
            if (harness.trackerGuest.get(dlId)?.status == P2pTransferStatus.TRANSFERRING) {
                assertTrue(harness.guestManager.pauseTransfer(dlId))
                awaitCondition { harness.trackerGuest.get(dlId)?.status == P2pTransferStatus.PAUSED }
                assertTrue(harness.guestManager.resumeTransfer(dlId))
            }

            awaitCondition(timeoutMs = 15_000L) {
                harness.trackerGuest.get(dlId)?.status == P2pTransferStatus.COMPLETED
            }
            val finalDl = harness.trackerGuest.get(dlId)!!
            assertTrue(finalDl.integrityVerified)
            assertEquals(expectedSha, finalDl.sha256Hex)
            assertEquals(expectedSha, P2pStreamCodec.sha256Hex(File(finalDl.savedLocalPath!!)))

            // 2. Test cancel upload cleans up and does not commit file on Host
            val cancelSrc = writeRandomFile("cancel_me.bin", 2 * 1024 * 1024, seed = 55L)
            val sendId = harness.guestManager.enqueueSendSources(
                listOf(P2pTransferSource("cancel_me.bin", cancelSrc.length(), "application/octet-stream", localFile = cancelSrc)),
            ).first().id
            assertTrue(harness.guestManager.cancelTransfer(sendId))
            awaitCondition { harness.trackerGuest.get(sendId)?.status == P2pTransferStatus.CANCELLED }
            assertFalse(harness.hostFiles.files.value.any { it.displayName == "cancel_me.bin" })
        } finally {
            harness.close()
        }
    }

    @Test
    fun `unauthorized binary stream and oversized upload are rejected by Host`() {
        val harness = createHarness(maxUploadMb = 10)
        try {
            // 1. Forged session token rejected cleanly
            Socket().use { sock ->
                sock.connect(InetSocketAddress("127.0.0.1", harness.port), 3_000)
                val input = DataInputStream(BufferedInputStream(sock.getInputStream()))
                val output = DataOutputStream(BufferedOutputStream(sock.getOutputStream()))
                output.writeInt(P2pProtocol.STREAM_MAGIC)
                output.flush()
                P2pProtocol.writeControlFrame(
                    output,
                    P2pStreamCodec.TYPE_STREAM_HEADER,
                    JSONObject()
                        .put("op", P2pStreamCodec.OP_UPLOAD)
                        .put("sessionToken", "forged-session-token")
                        .put("transferId", "unauth-1")
                        .put("fileName", "hack.txt")
                        .put("totalBytes", 128L),
                )
                val ack = P2pProtocol.readControlFrame(input)
                assertNotNull(ack)
                assertFalse(ack!!.optBoolean("ok", true))
                assertTrue(ack.optString("error").contains("Unauthorized", ignoreCase = true))
            }

            // 2. Oversized upload (> 10 MB) fails cleanly without writing to Host
            val hugeLatch = CountDownLatch(1)
            val bogusBigSrc = P2pTransferSource(
                displayName = "too_big.bin",
                sizeBytes = 50L * 1024L * 1024L,
                mimeType = "application/octet-stream",
                localFile = writeRandomFile("small_stub.bin", 64, seed = 3L),
            )
            val item = harness.guestManager.enqueueSendSources(listOf(bogusBigSrc)).first()
            awaitCondition {
                val st = harness.trackerGuest.get(item.id)?.status
                if (st == P2pTransferStatus.FAILED) hugeLatch.countDown()
                st == P2pTransferStatus.FAILED
            }
            assertTrue(hugeLatch.await(1, TimeUnit.SECONDS))
            assertTrue(harness.trackerGuest.get(item.id)!!.errorMessage!!.contains("limit", ignoreCase = true))
        } finally {
            harness.close()
        }
    }
}

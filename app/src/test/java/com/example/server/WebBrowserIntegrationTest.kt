package com.example.server

import com.example.domain.model.TextSender
import com.example.domain.model.TransferDirection
import com.example.domain.model.TransferStatus
import com.example.security.SecurityValidator
import com.example.security.SessionManager
import com.example.storage.TextShareRepository
import com.example.transfer.TransferManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WebBrowserIntegrationTest {

    private fun resolveWebAsset(fileName: String): File {
        val candidates = listOf(
            File("src/main/assets/web/$fileName"),
            File("app/src/main/assets/web/$fileName"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate web asset $fileName from ${File(".").absolutePath}")
    }

    @Test
    fun `web browser assets use relative paths and contain no hardcoded host IPs`() {
        val indexHtml = resolveWebAsset("index.html").readText()
        val appJs = resolveWebAsset("app.js").readText()
        val chatJs = resolveWebAsset("chat.js").readText()
        val stylesCss = resolveWebAsset("styles.css").readText()

        for (content in listOf(indexHtml, appJs, chatJs, stylesCss)) {
            assertFalse(content.contains("192.168."))
            assertFalse(content.contains("127.0.0.1"))
            assertFalse(content.contains("localhost", ignoreCase = true))
        }

        assertTrue(indexHtml.contains("href=\"/styles.css\""))
        assertTrue(indexHtml.contains("src=\"/app.js\""))
        assertTrue(indexHtml.contains("src=\"/chat.js\""))
        assertTrue(indexHtml.contains("href=\"/favicon.svg\""))
        assertTrue(indexHtml.contains("id=\"file-sharing-root\""))
        assertTrue(indexHtml.contains("id=\"chat-root\""))
        assertTrue(indexHtml.contains("id=\"chat-thread-search-bar\""))
        assertTrue(indexHtml.contains("id=\"chat-upload-modal\""))
        assertTrue(indexHtml.contains("id=\"chat-media-modal\""))
        assertTrue(indexHtml.contains("id=\"chat-join-group-btn\""))
        assertTrue(indexHtml.contains("id=\"chat-join-group-modal\""))
        assertTrue(indexHtml.contains("id=\"chat-group-modal\""))
        assertTrue(indexHtml.contains("id=\"chat-thread-group-btn\""))
        assertTrue(indexHtml.contains("id=\"chat-topic-bar\""))
        assertTrue(indexHtml.contains("id=\"chat-muted-banner\""))
        assertTrue(chatJs.contains("/api/chat/bootstrap"))
        assertTrue(chatJs.contains("/api/chat/conversations/"))
        assertTrue(chatJs.contains("/api/chat/groups/join"))
        assertTrue(chatJs.contains("/participants"))
        assertTrue(chatJs.contains("/leave"))
        assertTrue(chatJs.contains("X-Topic-Name"))
        assertTrue(chatJs.contains("/api/chat/stickers"))
        assertTrue(chatJs.contains("/upload"))
        assertTrue(chatJs.contains("/view-once"))
        assertTrue(chatJs.contains("renderChatMarkdown"))
        assertTrue(chatJs.contains("playbackRate"))
        assertFalse(chatJs.contains(".innerHTML"))
        assertFalse(chatJs.contains("innerHTML="))
        assertTrue(stylesCss.contains(".chat-action-card"))
        assertTrue(stylesCss.contains(".chat-media-body"))
        assertTrue(stylesCss.contains(".chat-topic-bar"))
        assertTrue(stylesCss.contains(".chat-group-card"))

        assertTrue(appJs.contains("params.get(\"t\")"))
        assertTrue(appJs.contains("\"/api/session\""))
        assertTrue(appJs.contains("\"/api/auth/session\""))
        assertTrue(appJs.contains("\"/api/files/upload\""))
        assertTrue(appJs.contains("\"/api/files/archive\""))
        assertTrue(appJs.contains("\"/api/files/delete-all\""))
        assertTrue(appJs.contains("\"/api/text\""))
        assertTrue(appJs.contains("\"/api/transfers"))

        assertTrue(appJs.contains("STREAM_DOWNLOAD_LIMIT_BYTES"))
        assertTrue(appJs.contains("TEXT_PREVIEW_MAX_BYTES"))
        assertTrue(appJs.contains("Range: `bytes=0-\${TEXT_PREVIEW_MAX_BYTES - 1}`"))
        assertTrue(appJs.contains("xhr.send(file)"))
    }

    @Test
    fun `origin header validation allows local host origins and blocks cross-site requests`() {
        assertTrue(
            LocalShareHttpServer.isAllowedOriginHeaders(
                secFetchSite = "same-origin",
                originHeader = "http://192.168.1.10:8080",
                hostHeader = "192.168.1.10:8080",
                listeningPort = 8080,
            ),
        )
        assertTrue(
            LocalShareHttpServer.isAllowedOriginHeaders(
                secFetchSite = "same-origin",
                originHeader = "http://[fd00::1]:8080",
                hostHeader = "[fd00::1]:8080",
                listeningPort = 8080,
            ),
        )
        assertTrue(
            LocalShareHttpServer.isAllowedOriginHeaders(
                secFetchSite = "none",
                originHeader = null,
                hostHeader = "192.168.1.10:8080",
                listeningPort = 8080,
            ),
        )

        assertFalse(
            LocalShareHttpServer.isAllowedOriginHeaders(
                secFetchSite = "cross-site",
                originHeader = "http://192.168.1.10:8080",
                hostHeader = "192.168.1.10:8080",
                listeningPort = 8080,
            ),
        )
        assertFalse(
            LocalShareHttpServer.isAllowedOriginHeaders(
                secFetchSite = "same-site",
                originHeader = "null",
                hostHeader = "192.168.1.10:8080",
                listeningPort = 8080,
            ),
        )
        assertFalse(
            LocalShareHttpServer.isAllowedOriginHeaders(
                secFetchSite = "same-origin",
                originHeader = "http://192.168.1.99:8080",
                hostHeader = "192.168.1.10:8080",
                listeningPort = 8080,
            ),
        )
    }

    @Test
    fun `parseByteRange handles 512 KB text previews and 4 GB video seeks accurately`() {
        val tenMb = 10L * 1024L * 1024L
        val previewRange = LocalShareHttpServer.parseByteRange("bytes=0-524287", tenMb)
        assertTrue(previewRange.isPartial)
        assertEquals(0L, previewRange.start)
        assertEquals(524_287L, previewRange.end)

        val fourGb = 4L * 1024L * 1024L * 1024L
        val highOffset = 3L * 1024L * 1024L * 1024L
        val videoSeek = LocalShareHttpServer.parseByteRange("bytes=$highOffset-${highOffset + 1_048_575L}", fourGb)
        assertTrue(videoSeek.isPartial)
        assertEquals(highOffset, videoSeek.start)
        assertEquals(highOffset + 1_048_575L, videoSeek.end)

        val full = LocalShareHttpServer.parseByteRange(null, fourGb)
        assertFalse(full.isPartial)
        assertEquals(0L, full.start)
        assertEquals(fourGb - 1L, full.end)
    }

    @Test
    fun `Wi-Fi URL, browser sessions, text sharing, blocking, and retry lifecycle integrate end to end`() {
        val sessionManager = SessionManager()
        val masterToken = sessionManager.rotateMasterToken(timeoutMinutes = 30)

        assertEquals(
            "http://192.168.1.10:8080/",
            ServerEndpointResolver.buildPublicAccessUrl("192.168.1.10", 8080, null, requireSessionToken = false),
        )
        assertEquals(
            "http://192.168.1.10:8080/?t=$masterToken",
            ServerEndpointResolver.buildPublicAccessUrl("192.168.1.10", 8080, masterToken, requireSessionToken = true),
        )

        assertTrue(SecurityValidator.isLocalNetworkIp("192.168.1.18"))
        val client1Token = sessionManager.authenticateOrCreateSession(
            presentedToken = masterToken,
            clientIp = "::FFFF:192.168.1.18",
            userAgent = "Mozilla/5.0 (Linux; Android 14) Chrome/125.0 Safari/537.36",
            nowMs = 1_000_000L,
        )
        assertNotNull(client1Token)
        assertNotEquals(masterToken, client1Token)
        assertTrue(
            sessionManager.validateSessionToken(
                token = client1Token,
                clientIp = "192.168.1.18",
                nowMs = 1_005_000L,
            ),
        )

        val client2Token = sessionManager.openOrResolveLocalSession(
            existingToken = null,
            clientIp = "192.168.1.25",
            userAgent = "Mozilla/5.0 (iPhone) Safari/605.1",
            nowMs = 1_006_000L,
        )
        assertTrue(client2Token.isNotBlank())
        assertEquals(2, sessionManager.activeSessions.value.size)

        sessionManager.blockIp("::FFFF:192.168.1.18")
        assertTrue(sessionManager.isIpBlocked("192.168.1.18"))
        assertFalse(sessionManager.validateSessionToken(client1Token, "192.168.1.18", nowMs = 1_007_000L))

        val textRepo = TextShareRepository()
        val msg = textRepo.addText("Wi-Fi text check", TextSender.CLIENT, "Web (192.168.1.25)")
        assertNotNull(msg)
        assertEquals(1, textRepo.texts.value.size)

        val transferManager = TransferManager()
        val attempt1 = transferManager.startTransfer(
            fileName = "backup.zip",
            direction = TransferDirection.UPLOAD,
            totalBytes = 1_000_000_000L,
            clientIp = "192.168.1.25",
            requestedId = "tr-1",
        )
        transferManager.updateProgress(attempt1.id, 250_000_000L, 1_000_000_000L)
        assertTrue(transferManager.cancelTransfer(attempt1.id))
        assertEquals(TransferStatus.CANCELLED, transferManager.transfers.value.first { it.id == "tr-1" }.status)

        val attempt2 = transferManager.startTransfer(
            fileName = "backup.zip",
            direction = TransferDirection.UPLOAD,
            totalBytes = 1_000_000_000L,
            clientIp = "192.168.1.25",
            requestedId = "tr-2",
        )
        transferManager.updateProgress(attempt2.id, 1_000_000_000L, 1_000_000_000L)
        transferManager.completeTransfer(attempt2.id, 1_000_000_000L)
        assertNull(transferManager.transfers.value.firstOrNull { it.id == "tr-2" })
    }
}

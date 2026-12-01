package com.example.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SecurityValidatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `isLocalNetworkIp allows private LAN and loopback and rejects public IPs`() {
        assertTrue(SecurityValidator.isLocalNetworkIp("192.168.1.42"))
        assertTrue(SecurityValidator.isLocalNetworkIp("10.0.0.15"))
        assertTrue(SecurityValidator.isLocalNetworkIp("172.16.4.8"))
        assertTrue(SecurityValidator.isLocalNetworkIp("127.0.0.1"))
        assertTrue(SecurityValidator.isLocalNetworkIp("::ffff:192.168.0.102"))

        assertFalse(SecurityValidator.isLocalNetworkIp("8.8.8.8"))
        assertFalse(SecurityValidator.isLocalNetworkIp("1.1.1.1"))
        assertFalse(SecurityValidator.isLocalNetworkIp("172.32.0.1"))
        assertFalse(SecurityValidator.isLocalNetworkIp(""))
        assertFalse(SecurityValidator.isLocalNetworkIp(null))
    }

    @Test
    fun `isLocalNetworkIp allows Android Hotspot client subnets and blocks public IPv6`() {
        assertTrue(SecurityValidator.isLocalNetworkIp("192.168.43.15"))
        assertTrue(SecurityValidator.isLocalNetworkIp("192.168.137.22"))
        assertTrue(SecurityValidator.isLocalNetworkIp("172.20.10.4"))
        assertTrue(SecurityValidator.isLocalNetworkIp("10.42.0.55"))
        assertTrue(SecurityValidator.isLocalNetworkIp("::FFFF:192.168.43.15"))
        assertTrue(SecurityValidator.isLocalNetworkIp("fd12:3456:789a::1"))

        assertFalse(SecurityValidator.isLocalNetworkIp("2001:4860:4860::8888"))
    }

    @Test
    fun `sanitizeFilename strips path traversal and unsafe characters`() {
        assertEquals("secret.txt", SecurityValidator.sanitizeFilename("../../etc/secret.txt"))
        assertEquals("payload.bin", SecurityValidator.sanitizeFilename("..\\..\\Windows\\payload.bin"))
        assertEquals("hidden", SecurityValidator.sanitizeFilename("...hidden"))
        assertTrue(SecurityValidator.sanitizeFilename("..").startsWith("shared_file_"))
    }

    @Test
    fun `resolveUniqueFile prevents collisions safely inside base dir`() {
        val base = tempFolder.newFolder("uploads")
        val first = SecurityValidator.resolveUniqueFile(base, "report.pdf")
        assertEquals("report.pdf", first.name)
        first.writeText("one")

        val second = SecurityValidator.resolveUniqueFile(base, "report.pdf")
        assertEquals("report (1).pdf", second.name)
        assertTrue(second.canonicalPath.startsWith(base.canonicalPath + File.separator))
    }

    @Test
    fun `inferSafeMimeType never executes html or svg inline`() {
        assertEquals("application/octet-stream", SecurityValidator.inferSafeMimeType("exploit.html"))
        assertEquals("application/octet-stream", SecurityValidator.inferSafeMimeType("vector.svg"))
        assertEquals("image/png", SecurityValidator.inferSafeMimeType("photo.png"))
        assertEquals("application/zip", SecurityValidator.inferSafeMimeType("bundle.zip"))
        assertEquals("application/pdf", SecurityValidator.inferSafeMimeType("manual.pdf"))
        assertFalse(SecurityValidator.isPreviewableExtension("exploit.html"))
        assertTrue(SecurityValidator.isPreviewableExtension("photo.png"))
        assertTrue(SecurityValidator.isPreviewableExtension("manual.pdf"))
        assertEquals("application/octet-stream", SecurityValidator.inferSafeMimeType("data.unknownext"))
        assertFalse(SecurityValidator.isPreviewableExtension("data.unknownext"))
    }

    @Test
    fun `sanitizeFilename preserves Bengali and Unicode filenames safely`() {
        assertEquals("বাংলা_রিপোর্ট.pdf", SecurityValidator.sanitizeFilename("বাংলা_রিপোর্ট.pdf"))
        assertEquals("তথ্য ও ছবি 🚀.png", SecurityValidator.sanitizeFilename("../../তথ্য ও ছবি 🚀.png"))
        val overlong = "অ".repeat(220) + ".txt"
        val sanitized = SecurityValidator.sanitizeFilename(overlong)
        assertTrue(sanitized.length <= 180)
        assertTrue(sanitized.endsWith(".txt"))
    }

    @Test
    fun `rate limiter throttles bursts and recovers after window`() {
        val limiter = SlidingWindowRateLimiter(maxRequestsPerWindow = 3, windowMillis = 1000L)
        assertTrue(limiter.allow("192.168.1.10", 1000L))
        assertTrue(limiter.allow("192.168.1.10", 1100L))
        assertTrue(limiter.allow("192.168.1.10", 1200L))
        assertFalse(limiter.allow("192.168.1.10", 1300L))
        assertTrue(limiter.allow("192.168.1.10", 2100L))
    }
}

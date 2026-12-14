package com.example.chat.ws

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

class WebSocketFrameCodecTest {

    private fun buildClientMaskedFrame(
        opcode: Int,
        payload: ByteArray,
        fin: Boolean = true,
        maskKey: ByteArray = byteArrayOf(0x37, 0xFA.toByte(), 0x21, 0x3D),
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write((if (fin) 0x80 else 0x00) or (opcode and 0x0F))
        val len = payload.size
        when {
            len <= 125 -> out.write(0x80 or len)
            len <= 65535 -> {
                out.write(0x80 or 126)
                out.write((len ushr 8) and 0xFF)
                out.write(len and 0xFF)
            }
            else -> {
                out.write(0x80 or 127)
                val len64 = len.toLong()
                for (shift in 56 downTo 0 step 8) {
                    out.write(((len64 ushr shift) and 0xFFL).toInt())
                }
            }
        }
        out.write(maskKey)
        for (i in payload.indices) {
            out.write((payload[i].toInt() xor maskKey[i % 4].toInt()) and 0xFF)
        }
        return out.toByteArray()
    }

    @Test
    fun `computeAcceptKey matches RFC 6455 test vector`() {
        val accept = WebSocketFrameCodec.computeAcceptKey("dGhlIHNhbXBsZSBub25jZQ==")
        assertEquals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", accept)
    }

    @Test
    fun `readFrame decodes masked client short text frame`() {
        val raw = buildClientMaskedFrame(
            opcode = WebSocketFrameCodec.OPCODE_TEXT,
            payload = """{"type":"ping","ts":42}""".toByteArray(Charsets.UTF_8),
        )
        val frame = WebSocketFrameCodec.readFrame(ByteArrayInputStream(raw), requireMasked = true)
        assertNotNull(frame)
        assertTrue(frame!!.fin)
        assertTrue(frame.masked)
        assertEquals(WebSocketFrameCodec.OPCODE_TEXT, frame.opcode)
        assertEquals("""{"type":"ping","ts":42}""", String(frame.payload, Charsets.UTF_8))
    }

    @Test
    fun `readFrame decodes 16-bit extended payload over 125 bytes`() {
        val longText = "LocalShare-Chat-".repeat(40) // 640 bytes
        val raw = buildClientMaskedFrame(
            opcode = WebSocketFrameCodec.OPCODE_TEXT,
            payload = longText.toByteArray(Charsets.UTF_8),
        )
        val frame = WebSocketFrameCodec.readFrame(ByteArrayInputStream(raw), requireMasked = true)
        assertNotNull(frame)
        assertEquals(longText, String(frame!!.payload, Charsets.UTF_8))
    }

    @Test
    fun `readFrame rejects unmasked frame when requireMasked is true`() {
        val serverBytes = ByteArrayOutputStream().apply {
            WebSocketFrameCodec.writeTextFrame(this, "unmasked")
        }.toByteArray()

        try {
            WebSocketFrameCodec.readFrame(ByteArrayInputStream(serverBytes), requireMasked = true)
            fail("Expected IOException for unmasked client frame")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().contains("masked", ignoreCase = true))
        }
    }

    @Test
    fun `readFrame rejects payload larger than MAX_FRAME_PAYLOAD_BYTES`() {
        val oversized = WebSocketFrameCodec.MAX_FRAME_PAYLOAD_BYTES + 1
        val out = ByteArrayOutputStream().apply {
            write(0x81) // FIN + TEXT
            write(0x80 or 127)
            val len64 = oversized.toLong()
            for (shift in 56 downTo 0 step 8) {
                write(((len64 ushr shift) and 0xFFL).toInt())
            }
        }
        try {
            WebSocketFrameCodec.readFrame(ByteArrayInputStream(out.toByteArray()), requireMasked = true)
            fail("Expected IOException for oversized frame")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().contains("exceeds"))
        }
    }

    @Test
    fun `server write helpers encode valid text, ping, pong, and close frames`() {
        val buf = ByteArrayOutputStream()
        WebSocketFrameCodec.writeTextFrame(buf, "hello")
        WebSocketFrameCodec.writePingFrame(buf, byteArrayOf(7, 8))
        WebSocketFrameCodec.writePongFrame(buf, byteArrayOf(7, 8))
        WebSocketFrameCodec.writeCloseFrame(buf, 1000, "bye")

        val input = ByteArrayInputStream(buf.toByteArray())
        val f1 = WebSocketFrameCodec.readFrame(input, requireMasked = false)!!
        assertEquals(WebSocketFrameCodec.OPCODE_TEXT, f1.opcode)
        assertEquals("hello", String(f1.payload, Charsets.UTF_8))

        val f2 = WebSocketFrameCodec.readFrame(input, requireMasked = false)!!
        assertEquals(WebSocketFrameCodec.OPCODE_PING, f2.opcode)
        assertArrayEquals(byteArrayOf(7, 8), f2.payload)

        val f3 = WebSocketFrameCodec.readFrame(input, requireMasked = false)!!
        assertEquals(WebSocketFrameCodec.OPCODE_PONG, f3.opcode)
        assertArrayEquals(byteArrayOf(7, 8), f3.payload)

        val f4 = WebSocketFrameCodec.readFrame(input, requireMasked = false)!!
        assertEquals(WebSocketFrameCodec.OPCODE_CLOSE, f4.opcode)
        val closeCode = ((f4.payload[0].toInt() and 0xFF) shl 8) or (f4.payload[1].toInt() and 0xFF)
        assertEquals(1000, closeCode)
        assertEquals("bye", String(f4.payload, 2, f4.payload.size - 2, Charsets.UTF_8))
    }

    @Test
    fun `readHttpUpgradeRequest parses path, query params, and lowercase headers`() {
        val rawRequest = (
            "GET /ws?t=tok%20123&peer=guest_1 HTTP/1.1\r\n" +
                "Host: 192.168.1.10:8081\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n" +
                "Sec-WebSocket-Version: 13\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)

        val req = WebSocketFrameCodec.readHttpUpgradeRequest(ByteArrayInputStream(rawRequest))
        assertNotNull(req)
        assertEquals("GET", req!!.method)
        assertEquals("/ws", req.path)
        assertEquals("tok 123", req.queryParams["t"])
        assertEquals("guest_1", req.queryParams["peer"])
        assertEquals("websocket", req.headers["upgrade"])
        assertEquals("dGhlIHNhbXBsZSBub25jZQ==", req.headers["sec-websocket-key"])
    }
}

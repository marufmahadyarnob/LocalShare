package com.example.chat.ws

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Base64

object WebSocketFrameCodec {

    private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    const val MAX_HTTP_HEADER_BYTES = 16 * 1024
    const val MAX_FRAME_PAYLOAD_BYTES = 256 * 1024

    const val OPCODE_CONTINUATION = 0x0
    const val OPCODE_TEXT = 0x1
    const val OPCODE_BINARY = 0x2
    const val OPCODE_CLOSE = 0x8
    const val OPCODE_PING = 0x9
    const val OPCODE_PONG = 0xA

    data class HttpUpgradeRequest(
        val method: String,
        val target: String,
        val path: String,
        val queryParams: Map<String, String>,
        val headers: Map<String, String>,
    )

    data class WsFrame(
        val fin: Boolean,
        val opcode: Int,
        val masked: Boolean,
        val payload: ByteArray,
    )

    fun computeAcceptKey(secWebSocketKey: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest((secWebSocketKey.trim() + WS_GUID).toByteArray(Charsets.US_ASCII))
        return Base64.getEncoder().encodeToString(digest)
    }

    fun readHttpUpgradeRequest(input: InputStream): HttpUpgradeRequest? {
        val raw = ByteArrayOutputStream()
        var state = 0
        while (raw.size() < MAX_HTTP_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            raw.write(b)
            when (b) {
                '\r'.code -> state = if (state == 0 || state == 2) state + 1 else 1
                '\n'.code -> {
                    state = if (state == 1 || state == 3) state + 1 else 0
                    if (state == 4) break
                }
                else -> state = 0
            }
        }
        val text = raw.toString(Charsets.UTF_8.name())
        val lines = text.split("\r\n")
        val requestLine = lines.firstOrNull()?.trim().orEmpty()
        if (requestLine.isEmpty()) return null

        val parts = requestLine.split(' ')
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        val target = parts[1]
        val qIdx = target.indexOf('?')
        val path = if (qIdx >= 0) target.substring(0, qIdx) else target
        val query = if (qIdx >= 0 && qIdx + 1 < target.length) target.substring(qIdx + 1) else ""
        val queryParams = parseQuery(query)

        val headers = LinkedHashMap<String, String>()
        for (i in 1 until lines.size) {
            val line = lines[i]
            if (line.isBlank()) continue
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val key = line.substring(0, colon).trim().lowercase()
            val value = line.substring(colon + 1).trim()
            headers[key] = value
        }
        return HttpUpgradeRequest(
            method = method,
            target = target,
            path = path,
            queryParams = queryParams,
            headers = headers,
        )
    }

    fun parseQuery(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            val rawKey = if (idx >= 0) pair.substring(0, idx) else pair
            val rawVal = if (idx >= 0 && idx + 1 < pair.length) pair.substring(idx + 1) else ""
            val k = runCatching { java.net.URLDecoder.decode(rawKey, "UTF-8") }.getOrDefault(rawKey)
            val v = runCatching { java.net.URLDecoder.decode(rawVal, "UTF-8") }.getOrDefault(rawVal)
            if (k.isNotBlank()) map[k] = v
        }
        return map
    }

    fun readFrame(input: InputStream, requireMasked: Boolean = true): WsFrame? {
        val b0 = input.read()
        if (b0 == -1) return null
        val b1 = input.read()
        if (b1 == -1) throw EOFException("Truncated WebSocket frame header")

        val fin = (b0 and 0x80) != 0
        val rsv = (b0 and 0x70)
        if (rsv != 0) throw IOException("Unsupported RSV bits")
        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        if (requireMasked && !masked) {
            throw IOException("Client WebSocket frames must be masked")
        }

        var payloadLen = (b1 and 0x7F).toLong()
        if (payloadLen == 126L) {
            val lenBytes = readExact(input, 2)
            payloadLen = ((lenBytes[0].toInt() and 0xFF) shl 8 or (lenBytes[1].toInt() and 0xFF)).toLong()
        } else if (payloadLen == 127L) {
            val lenBytes = readExact(input, 8)
            var len = 0L
            for (i in 0 until 8) {
                len = (len shl 8) or (lenBytes[i].toLong() and 0xFFL)
            }
            if (len < 0) throw IOException("Negative 64-bit frame length")
            payloadLen = len
        }

        if (payloadLen > MAX_FRAME_PAYLOAD_BYTES) {
            throw IOException("WebSocket frame exceeds $MAX_FRAME_PAYLOAD_BYTES bytes")
        }

        val maskKey = if (masked) readExact(input, 4) else null
        val payload = readExact(input, payloadLen.toInt())
        if (maskKey != null) {
            for (i in payload.indices) {
                payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
            }
        }
        return WsFrame(
            fin = fin,
            opcode = opcode,
            masked = masked,
            payload = payload,
        )
    }

    fun writeServerFrame(output: OutputStream, opcode: Int, payload: ByteArray) {
        val len = payload.size
        val header = ByteArrayOutputStream(10)
        header.write(0x80 or (opcode and 0x0F))
        when {
            len <= 125 -> header.write(len)
            len <= 65535 -> {
                header.write(126)
                header.write((len ushr 8) and 0xFF)
                header.write(len and 0xFF)
            }
            else -> {
                header.write(127)
                val len64 = len.toLong()
                for (shift in 56 downTo 0 step 8) {
                    header.write(((len64 ushr shift) and 0xFFL).toInt())
                }
            }
        }
        output.write(header.toByteArray())
        if (len > 0) {
            output.write(payload)
        }
        output.flush()
    }

    fun writeTextFrame(output: OutputStream, text: String) {
        writeServerFrame(output, OPCODE_TEXT, text.toByteArray(Charsets.UTF_8))
    }

    fun writePongFrame(output: OutputStream, payload: ByteArray) {
        val bounded = if (payload.size <= 125) payload else payload.copyOf(125)
        writeServerFrame(output, OPCODE_PONG, bounded)
    }

    fun writePingFrame(output: OutputStream, payload: ByteArray = byteArrayOf(1)) {
        val bounded = if (payload.size <= 125) payload else payload.copyOf(125)
        writeServerFrame(output, OPCODE_PING, bounded)
    }

    fun writeCloseFrame(output: OutputStream, code: Int = 1000, reason: String = "") {
        val reasonBytes = reason.toByteArray(Charsets.UTF_8)
        val trimmed = if (reasonBytes.size <= 123) reasonBytes else reasonBytes.copyOf(123)
        val buf = ByteArray(2 + trimmed.size)
        buf[0] = ((code ushr 8) and 0xFF).toByte()
        buf[1] = (code and 0xFF).toByte()
        System.arraycopy(trimmed, 0, buf, 2, trimmed.size)
        writeServerFrame(output, OPCODE_CLOSE, buf)
    }

    private fun readExact(input: InputStream, count: Int): ByteArray {
        if (count == 0) return ByteArray(0)
        val out = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val n = input.read(out, offset, count - offset)
            if (n < 0) throw EOFException("Unexpected EOF reading WebSocket frame")
            offset += n
        }
        return out
    }
}

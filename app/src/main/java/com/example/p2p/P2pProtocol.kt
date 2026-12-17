package com.example.p2p

import com.example.hotspot.HotspotErrorCode
import com.example.security.SecurityValidator
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder

object P2pProtocol {

    const val PROTOCOL_ID = "LOCALSHARE_P2P"
    const val PROTOCOL_VERSION = 1
    const val DEFAULT_TCP_PORT = 8989
    const val DISCOVERY_UDP_PORT = 8990
    const val NSD_SERVICE_TYPE = "_localsharep2p._tcp."
    const val MAX_CONTROL_FRAME_BYTES = 256 * 1024
    const val MAX_DISCOVERY_PACKET_BYTES = 1024

    // Frame message types
    const val TYPE_PAIR_HELLO = "PAIR_HELLO"
    const val TYPE_PAIR_RESULT = "PAIR_RESULT"
    const val TYPE_PING = "PING"
    const val TYPE_PONG = "PONG"
    const val TYPE_DISCONNECT = "DISCONNECT"
    const val TYPE_FILE_LIST_REQ = "FILE_LIST_REQ"
    const val TYPE_FILE_LIST_RESP = "FILE_LIST_RESP"
    const val TYPE_FILE_OFFER = "FILE_OFFER"
    const val TYPE_FILE_ACCEPT = "FILE_ACCEPT"
    const val TYPE_FILE_REJECT = "FILE_REJECT"
    const val TYPE_TRANSFER_CANCEL = "TRANSFER_CANCEL"
    const val TYPE_TRANSFER_STATUS = "TRANSFER_STATUS"
    const val TYPE_CHAT_ENVELOPE = "CHAT_ENVELOPE"

    // Dedicated binary stream magic header for transfer data sockets (used in Part 2)
    const val STREAM_MAGIC = 0x4C535032 // "LSP2"

    data class PairingQrPayload(
        val hostIp: String,
        val port: Int,
        val hostId: String,
        val hostName: String,
        val pairingToken: String,
        val expiresAtMs: Long,
    ) {
        fun toUriString(): String {
            val encodedName = URLEncoder.encode(hostName.ifBlank { "LocalShare Host" }, "UTF-8")
            val encodedId = URLEncoder.encode(hostId, "UTF-8")
            val encodedToken = URLEncoder.encode(pairingToken, "UTF-8")
            return "localshare://p2p?v=$PROTOCOL_VERSION&ip=$hostIp&port=$port&id=$encodedId&name=$encodedName&tok=$encodedToken&exp=$expiresAtMs"
        }

        companion object {
            fun parse(raw: String?): PairingQrPayload? {
                if (raw.isNullOrBlank()) return null
                val trimmed = raw.trim()
                if (trimmed.startsWith("localshare://p2p", ignoreCase = true)) {
                    return parseUri(trimmed)
                }
                if (trimmed.startsWith("{")) {
                    return parseJson(trimmed)
                }
                return null
            }

            private fun parseUri(uriStr: String): PairingQrPayload? {
                val query = uriStr.substringAfter('?', "")
                if (query.isBlank()) return null
                val params = HashMap<String, String>()
                for (pair in query.split('&')) {
                    val idx = pair.indexOf('=')
                    if (idx <= 0) continue
                    val key = pair.substring(0, idx)
                    val value = runCatching {
                        URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                    }.getOrDefault(pair.substring(idx + 1))
                    params[key] = value
                }
                val ip = params["ip"]?.trim().orEmpty()
                val port = params["port"]?.toIntOrNull() ?: return null
                val hostId = params["id"]?.trim().orEmpty()
                val hostName = params["name"]?.trim().orEmpty().ifBlank { "LocalShare Host" }
                val token = params["tok"]?.trim().orEmpty()
                val exp = params["exp"]?.toLongOrNull() ?: 0L
                return validatedOrNull(ip, port, hostId, hostName, token, exp)
            }

            private fun parseJson(jsonStr: String): PairingQrPayload? {
                val obj = runCatching { JSONObject(jsonStr) }.getOrNull() ?: return null
                val proto = obj.optString("proto", PROTOCOL_ID)
                if (proto != PROTOCOL_ID) return null
                val ip = obj.optString("ip", "").trim()
                val port = obj.optInt("port", -1)
                val hostId = obj.optString("id", "").trim()
                val hostName = obj.optString("name", "").trim().ifBlank { "LocalShare Host" }
                val token = obj.optString("tok", "").trim()
                val exp = obj.optLong("exp", 0L)
                return validatedOrNull(ip, port, hostId, hostName, token, exp)
            }

            private fun validatedOrNull(
                ip: String,
                port: Int,
                hostId: String,
                hostName: String,
                token: String,
                exp: Long,
            ): PairingQrPayload? {
                if (!SecurityValidator.isLocalNetworkIp(ip)) return null
                if (!SecurityValidator.isValidPort(port)) return null
                if (hostId.isBlank() || token.length < 8) return null
                return PairingQrPayload(
                    hostIp = ip,
                    port = port,
                    hostId = hostId.take(64),
                    hostName = hostName.take(40),
                    pairingToken = token.take(128),
                    expiresAtMs = exp,
                )
            }
        }
    }

    /**
     * Minimal discovery beacon payload. Intentionally excludes pairing or session tokens.
     */
    data class DiscoveryBeacon(
        val protocolId: String = PROTOCOL_ID,
        val protocolVersion: Int = PROTOCOL_VERSION,
        val hostId: String,
        val deviceName: String,
        val servicePort: Int,
        val beaconId: String,
        val hostIpHint: String? = null,
    ) {
        fun encodeBytes(): ByteArray {
            val obj = JSONObject()
                .put("proto", protocolId)
                .put("ver", protocolVersion)
                .put("hostId", hostId.take(64))
                .put("name", deviceName.ifBlank { "LocalShare Host" }.take(40))
                .put("port", servicePort)
                .put("beacon", beaconId.take(32))
            if (!hostIpHint.isNullOrBlank() && SecurityValidator.isLocalNetworkIp(hostIpHint)) {
                obj.put("ip", hostIpHint)
            }
            return obj.toString().toByteArray(Charsets.UTF_8)
        }

        companion object {
            fun parseBytes(data: ByteArray, length: Int): DiscoveryBeacon? {
                if (length <= 2 || length > MAX_DISCOVERY_PACKET_BYTES) return null
                val raw = String(data, 0, length, Charsets.UTF_8)
                val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
                val proto = obj.optString("proto", "")
                val ver = obj.optInt("ver", -1)
                if (proto != PROTOCOL_ID || ver != PROTOCOL_VERSION) return null
                // Never accept sensitive token fields in discovery broadcasts
                if (obj.has("tok") || obj.has("pairingToken") || obj.has("sessionToken")) {
                    return null
                }
                val hostId = obj.optString("hostId", "").trim()
                val name = obj.optString("name", "").trim().ifBlank { "LocalShare Host" }
                val port = obj.optInt("port", -1)
                val beacon = obj.optString("beacon", "").trim()
                val ipHint = obj.optString("ip", "").trim().takeIf {
                    it.isNotEmpty() && SecurityValidator.isLocalNetworkIp(it)
                }
                if (hostId.isBlank() || !SecurityValidator.isValidPort(port) || beacon.isBlank()) {
                    return null
                }
                return DiscoveryBeacon(
                    protocolId = proto,
                    protocolVersion = ver,
                    hostId = hostId.take(64),
                    deviceName = name.take(40),
                    servicePort = port,
                    beaconId = beacon.take(32),
                    hostIpHint = ipHint,
                )
            }
        }
    }

    data class DiscoveredHost(
        val hostId: String,
        val deviceName: String,
        val ipAddress: String,
        val port: Int,
        val source: String,
        val lastSeenAtMs: Long,
    )

    @Throws(IOException::class)
    fun writeControlFrame(output: DataOutputStream, type: String, payload: JSONObject = JSONObject()) {
        val frame = JSONObject(payload.toString())
            .put("proto", PROTOCOL_ID)
            .put("ver", PROTOCOL_VERSION)
            .put("type", type)
            .put("ts", System.currentTimeMillis())
        val bytes = frame.toString().toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_CONTROL_FRAME_BYTES) {
            throw IOException("Control frame exceeds max size (${bytes.size} bytes)")
        }
        synchronized(output) {
            output.writeInt(bytes.size)
            output.write(bytes)
            output.flush()
        }
    }

    @Throws(IOException::class)
    fun readControlFrame(input: DataInputStream): JSONObject? {
        val len = try {
            input.readInt()
        } catch (_: EOFException) {
            return null
        }
        if (len <= 0 || len > MAX_CONTROL_FRAME_BYTES) {
            throw IOException("Invalid control frame size: $len")
        }
        val buf = ByteArray(len)
        input.readFully(buf)
        val obj = runCatching { JSONObject(String(buf, Charsets.UTF_8)) }.getOrNull()
            ?: throw IOException("Malformed control frame JSON")
        if (obj.optString("proto") != PROTOCOL_ID) {
            throw IOException("Unsupported protocol: ${obj.optString("proto")}")
        }
        return obj
    }

    fun buildPairHello(
        guestId: String,
        guestName: String,
        pairingToken: String? = null,
        sessionToken: String? = null,
    ): JSONObject = JSONObject()
        .put("guestId", guestId.take(64))
        .put("guestName", guestName.ifBlank { "Guest" }.take(40))
        .apply {
            if (!pairingToken.isNullOrBlank()) put("pairingToken", pairingToken)
            if (!sessionToken.isNullOrBlank()) put("sessionToken", sessionToken)
        }

    fun buildPairResult(
        accepted: Boolean,
        errorCode: HotspotErrorCode,
        reason: String,
        hostId: String,
        hostName: String,
        sessionToken: String? = null,
        expiresAtMs: Long = 0L,
        maxUploadBytes: Long = 0L,
    ): JSONObject = JSONObject()
        .put("accepted", accepted)
        .put("errorCode", errorCode.label)
        .put("reason", reason)
        .put("hostId", hostId)
        .put("hostName", hostName)
        .apply {
            if (!sessionToken.isNullOrBlank()) put("sessionToken", sessionToken)
            if (expiresAtMs > 0L) put("expiresAtMs", expiresAtMs)
            if (maxUploadBytes > 0L) put("maxUploadBytes", maxUploadBytes)
        }
}

package com.example.chat.transport

import org.json.JSONObject

/**
 * Transport-agnostic authenticated peer connection used by [com.example.chat.ChatManager].
 * Implemented by both Wi-Fi WebSocket connections and Hotspot P2P TCP sessions.
 */
interface ChatPeerEndpoint {
    val connectionId: String
    val clientIp: String
    var peerId: String?
    var displayName: String?

    /**
     * When non-null, binds this endpoint strictly to an authenticated session peer ID
     * (used by Hotspot P2P where the identity was verified during pairing) so frames
     * cannot spoof another peer's ID.
     */
    val authenticatedPeerId: String?
        get() = null

    fun sendJson(payload: JSONObject): Boolean
}

interface ChatPeerTransport {
    fun activePeerIds(): Set<String>
    fun sendToPeer(
        peerId: String,
        payload: JSONObject,
        excludeConnectionId: String? = null,
    ): Int

    fun broadcast(payload: JSONObject, excludeConnectionId: String? = null)
    fun disconnectIp(rawIp: String, reason: String = "Disconnected by host")
}

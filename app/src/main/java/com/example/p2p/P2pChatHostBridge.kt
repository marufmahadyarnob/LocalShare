package com.example.p2p

import com.example.chat.ChatManager
import com.example.chat.transport.ChatPeerEndpoint
import com.example.chat.transport.ChatPeerTransport
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Bridges Host-side [P2pHostServer] authenticated peer sessions and [ChatManager]
 * over the shared Hotspot P2P control channel ([P2pProtocol.TYPE_CHAT_ENVELOPE]).
 */
class P2pChatHostBridge(
    private val hostServer: P2pHostServer,
    private val chatManager: ChatManager,
) : ChatPeerTransport {

    private class P2pHostEndpoint(
        val session: P2pPeerSession,
        private val hostServer: P2pHostServer,
    ) : ChatPeerEndpoint {
        override val connectionId: String = "p2p_${session.sessionToken}"
        override val clientIp: String = session.remoteIp
        override val authenticatedPeerId: String = session.peerId

        override var peerId: String?
            get() = session.peerId
            set(_) {
                // Intentionally locked to the authenticated pairing session peerId.
            }

        @Volatile
        override var displayName: String? = session.peerName

        override fun sendJson(payload: JSONObject): Boolean {
            val wrapped = P2pChatProtocol.wrapEnvelope(payload)
            return hostServer.sendToPeer(
                session.sessionToken,
                P2pProtocol.TYPE_CHAT_ENVELOPE,
                wrapped,
            )
        }
    }

    private val endpoints = ConcurrentHashMap<String, P2pHostEndpoint>()

    init {
        chatManager.attachP2pHostTransport(this)
    }

    fun onPeerConnected(session: P2pPeerSession) {
        val endpoint = P2pHostEndpoint(session, hostServer)
        endpoints[session.sessionToken] = endpoint
        chatManager.onExternalEndpointConnected(endpoint)
    }

    fun onControlFrame(
        session: P2pPeerSession,
        type: String,
        payload: JSONObject,
    ) {
        if (type != P2pProtocol.TYPE_CHAT_ENVELOPE) return
        val envelope = P2pChatProtocol.unwrapEnvelope(payload) ?: return
        val endpoint = endpoints.computeIfAbsent(session.sessionToken) {
            P2pHostEndpoint(session, hostServer)
        }
        chatManager.handleExternalEndpointFrame(endpoint, envelope)
    }

    fun onPeerDisconnected(session: P2pPeerSession) {
        val endpoint = endpoints.remove(session.sessionToken)
            ?: P2pHostEndpoint(session, hostServer)
        chatManager.onExternalEndpointDisconnected(endpoint)
    }

    fun onHostStopped() {
        val snapshot = endpoints.values.toList()
        endpoints.clear()
        snapshot.forEach { endpoint ->
            chatManager.onExternalEndpointDisconnected(endpoint)
        }
        chatManager.refreshP2pConnectedCount()
    }

    override fun activePeerIds(): Set<String> {
        return endpoints.values.map { it.session.peerId }.toSet()
    }

    override fun sendToPeer(
        peerId: String,
        payload: JSONObject,
        excludeConnectionId: String?,
    ): Int {
        var sent = 0
        for (ep in endpoints.values) {
            if (ep.session.peerId == peerId && ep.connectionId != excludeConnectionId) {
                if (ep.sendJson(payload)) {
                    sent++
                }
            }
        }
        return sent
    }

    override fun broadcast(payload: JSONObject, excludeConnectionId: String?) {
        for (ep in endpoints.values) {
            if (ep.connectionId != excludeConnectionId) {
                ep.sendJson(payload)
            }
        }
    }

    override fun disconnectIp(rawIp: String, reason: String) {
        hostServer.disconnectPeerByIp(rawIp)
    }
}

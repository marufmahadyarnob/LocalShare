package com.example.hotspot

import android.content.Context
import com.example.chat.model.ChatIds
import java.util.UUID

/**
 * Persists a stable native Hotspot P2P guest identity across app restarts so
 * reconnecting guests resume the exact same direct/group chat conversations.
 */
class HotspotIdentityStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    fun getOrCreateGuestPeerId(): String {
        val existing = prefs.getString(KEY_GUEST_PEER_ID, null)
            ?.let { ChatIds.sanitizePeerId(it) }
            ?.takeIf { it.isNotEmpty() }
        if (existing != null) return existing

        val generated = "g_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        prefs.edit().putString(KEY_GUEST_PEER_ID, generated).apply()
        return generated
    }

    companion object {
        private const val PREFS_NAME = "localshare_identity"
        private const val KEY_GUEST_PEER_ID = "hotspot_guest_peer_id"
    }
}

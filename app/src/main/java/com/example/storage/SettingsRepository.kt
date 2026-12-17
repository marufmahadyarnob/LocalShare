package com.example.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppSettings
import com.example.domain.model.ConnectionMode
import com.example.domain.model.HotspotRole
import com.example.domain.model.InterfaceMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "localshare_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val PORT = intPreferencesKey("server_port")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val MAX_UPLOAD_MB = intPreferencesKey("max_upload_mb")
        val REQUIRE_UPLOAD_APPROVAL = booleanPreferencesKey("require_upload_approval")
        val REQUIRE_SESSION_TOKEN = booleanPreferencesKey("require_session_token")
        val CUSTOM_SESSION_TOKEN = stringPreferencesKey("custom_session_token")
        val SESSION_TIMEOUT_MIN = intPreferencesKey("session_timeout_minutes")
        val KEEP_SCREEN_AWAKE = booleanPreferencesKey("keep_screen_awake")
        val INTERFACE_MODE = stringPreferencesKey("interface_mode")
        val CONNECTION_MODE = stringPreferencesKey("connection_mode")
        val HOTSPOT_ROLE = stringPreferencesKey("hotspot_role")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val rawMode = prefs[Keys.INTERFACE_MODE]
        val mode = InterfaceMode.entries.firstOrNull { it.name == rawMode } ?: InterfaceMode.FILE_SHARING
        val rawConnMode = prefs[Keys.CONNECTION_MODE]
        val connMode = ConnectionMode.entries.firstOrNull { it.name == rawConnMode } ?: ConnectionMode.WIFI_BROWSER
        val rawRole = prefs[Keys.HOTSPOT_ROLE]
        val role = HotspotRole.entries.firstOrNull { it.name == rawRole } ?: HotspotRole.HOST
        AppSettings(
            port = (prefs[Keys.PORT] ?: 8080).coerceIn(1024, 65535),
            deviceName = prefs[Keys.DEVICE_NAME]?.takeIf { it.isNotBlank() }
                ?: AppSettings.defaultDeviceName(),
            maxUploadMb = (prefs[Keys.MAX_UPLOAD_MB] ?: 512).coerceIn(10, 4096),
            requireUploadApproval = prefs[Keys.REQUIRE_UPLOAD_APPROVAL] ?: false,
            requireSessionToken = prefs[Keys.REQUIRE_SESSION_TOKEN] ?: false,
            customSessionToken = prefs[Keys.CUSTOM_SESSION_TOKEN]?.trim().orEmpty(),
            sessionTimeoutMinutes = (prefs[Keys.SESSION_TIMEOUT_MIN] ?: 60).coerceIn(5, 720),
            keepScreenAwake = prefs[Keys.KEEP_SCREEN_AWAKE] ?: false,
            interfaceMode = mode,
            connectionMode = connMode,
            hotspotRole = role,
        )
    }

    suspend fun updatePort(port: Int) {
        context.dataStore.edit { it[Keys.PORT] = port.coerceIn(1024, 65535) }
    }

    suspend fun updateDeviceName(name: String) {
        val clean = name.trim().take(32)
        if (clean.isNotEmpty()) {
            context.dataStore.edit { it[Keys.DEVICE_NAME] = clean }
        }
    }

    suspend fun updateMaxUploadMb(maxMb: Int) {
        context.dataStore.edit { it[Keys.MAX_UPLOAD_MB] = maxMb.coerceIn(10, 4096) }
    }

    suspend fun updateRequireUploadApproval(requireApproval: Boolean) {
        context.dataStore.edit { it[Keys.REQUIRE_UPLOAD_APPROVAL] = requireApproval }
    }

    suspend fun updateRequireSessionToken(requireToken: Boolean) {
        context.dataStore.edit { it[Keys.REQUIRE_SESSION_TOKEN] = requireToken }
    }

    suspend fun updateCustomSessionToken(token: String) {
        val clean = token.trim().filter { !it.isWhitespace() }.take(64)
        context.dataStore.edit { it[Keys.CUSTOM_SESSION_TOKEN] = clean }
    }

    suspend fun updateSessionTimeoutMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.SESSION_TIMEOUT_MIN] = minutes.coerceIn(5, 720) }
    }

    suspend fun updateKeepScreenAwake(keepAwake: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SCREEN_AWAKE] = keepAwake }
    }

    suspend fun updateInterfaceMode(mode: InterfaceMode) {
        context.dataStore.edit { it[Keys.INTERFACE_MODE] = mode.name }
    }

    suspend fun updateConnectionMode(mode: ConnectionMode) {
        context.dataStore.edit { it[Keys.CONNECTION_MODE] = mode.name }
    }

    suspend fun updateHotspotRole(role: HotspotRole) {
        context.dataStore.edit { it[Keys.HOTSPOT_ROLE] = role.name }
    }
}

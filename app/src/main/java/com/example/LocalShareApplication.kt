package com.example

import android.app.Application
import com.example.chat.ChatManager
import com.example.chat.ChatNotificationHelper
import com.example.chat.ChatRepository
import com.example.chat.data.ChatDatabase
import com.example.chat.storage.ChatMediaStorage
import com.example.domain.model.AppSettings
import com.example.hotspot.HotspotSessionManager
import com.example.network.NetworkManager
import com.example.security.SessionManager
import com.example.server.ServerManager
import com.example.storage.FileManager
import com.example.storage.SettingsRepository
import com.example.storage.TextShareRepository
import com.example.transfer.TransferManager
import java.util.concurrent.atomic.AtomicReference

class LocalShareApplication : Application() {

    lateinit var networkManager: NetworkManager
        private set
    lateinit var sessionManager: SessionManager
        private set
    lateinit var fileManager: FileManager
        private set
    lateinit var textShareRepository: TextShareRepository
        private set
    lateinit var transferManager: TransferManager
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var chatDatabase: ChatDatabase
        private set
    lateinit var chatMediaStorage: ChatMediaStorage
        private set
    lateinit var chatRepository: ChatRepository
        private set
    lateinit var chatNotificationHelper: ChatNotificationHelper
        private set
    lateinit var chatManager: ChatManager
        private set
    lateinit var hotspotSessionManager: HotspotSessionManager
        private set
    lateinit var serverManager: ServerManager
        private set

    private val latestSettingsRef = AtomicReference(AppSettings())

    override fun onCreate() {
        super.onCreate()
        networkManager = NetworkManager(this)
        sessionManager = SessionManager()
        fileManager = FileManager(this)
        textShareRepository = TextShareRepository()
        transferManager = TransferManager()
        settingsRepository = SettingsRepository(this)
        chatDatabase = ChatDatabase.getInstance(this)
        chatMediaStorage = ChatMediaStorage(this)
        chatRepository = ChatRepository(
            dao = chatDatabase.chatDao(),
            mediaStorage = chatMediaStorage,
        )
        val guestIdentityPeerId = com.example.hotspot.HotspotIdentityStore(this).getOrCreateGuestPeerId()
        chatNotificationHelper = ChatNotificationHelper(this)
        chatManager = ChatManager(
            repository = chatRepository,
            sessionManager = sessionManager,
            settingsProvider = { latestSettingsRef.get() },
            notificationHelper = chatNotificationHelper,
            excludedLocalGuestPeerId = guestIdentityPeerId,
        )
        hotspotSessionManager = HotspotSessionManager(
            context = this,
            fileManager = fileManager,
            chatManager = chatManager,
            chatRepository = chatRepository,
            chatMediaStorage = chatMediaStorage,
            chatNotificationHelper = chatNotificationHelper,
        )
        serverManager = ServerManager(
            context = this,
            networkManager = networkManager,
            sessionManager = sessionManager,
            fileManager = fileManager,
            textShareRepository = textShareRepository,
            transferManager = transferManager,
            settingsRepository = settingsRepository,
            chatManager = chatManager,
            chatMediaStorage = chatMediaStorage,
            onSettingsSnapshot = { settings ->
                latestSettingsRef.set(settings)
                hotspotSessionManager.updateSettings(settings)
            },
        )
    }
}

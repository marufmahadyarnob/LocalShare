package com.example

import android.app.Application
import com.example.network.HotspotNetworkDetector
import com.example.network.NetworkManager
import com.example.security.SessionManager
import com.example.server.ServerManager
import com.example.storage.FileManager
import com.example.storage.SettingsRepository
import com.example.storage.TextShareRepository
import com.example.transfer.TransferManager

class LocalShareApplication : Application() {

    lateinit var networkManager: NetworkManager
        private set
    lateinit var hotspotNetworkDetector: HotspotNetworkDetector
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
    lateinit var serverManager: ServerManager
        private set

    override fun onCreate() {
        super.onCreate()
        networkManager = NetworkManager(this)
        hotspotNetworkDetector = HotspotNetworkDetector(this)
        sessionManager = SessionManager()
        fileManager = FileManager(this)
        textShareRepository = TextShareRepository()
        transferManager = TransferManager()
        settingsRepository = SettingsRepository(this)
        serverManager = ServerManager(
            context = this,
            networkManager = networkManager,
            hotspotNetworkDetector = hotspotNetworkDetector,
            sessionManager = sessionManager,
            fileManager = fileManager,
            textShareRepository = textShareRepository,
            transferManager = transferManager,
            settingsRepository = settingsRepository,
        )
    }
}

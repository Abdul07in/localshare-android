package com.example.di

import android.content.Context
import com.example.data.db.LocalShareDatabase
import com.example.data.files.FileRepository
import com.example.data.settings.SettingsStore
import com.example.network.NetworkMonitor
import com.example.server.LocalShareController

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val database = LocalShareDatabase.getInstance(appContext)
    val settingsStore = SettingsStore(appContext)
    val fileRepository = FileRepository(
        context = appContext,
        sharedFileDao = database.sharedFileDao(),
        transferDao = database.transferDao(),
    )
    val networkMonitor = NetworkMonitor(appContext)
    val controller = LocalShareController(
        context = appContext,
        settingsStore = settingsStore,
        fileRepository = fileRepository,
        networkMonitor = networkMonitor,
    )
}

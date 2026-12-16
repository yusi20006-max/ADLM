package com.yousef.dlmanager

import android.app.Application
import com.yousef.dlmanager.data.*
import com.yousef.dlmanager.engine.DownloadEngine
import com.yousef.dlmanager.engine.HttpFactory
import com.yousef.dlmanager.engine.NetworkMonitor
import com.yousef.dlmanager.engine.ProxySettings
import com.yousef.dlmanager.engine.QueueManager
import com.yousef.dlmanager.engine.QueueScheduler
import com.yousef.dlmanager.engine.WebProxy
import com.yousef.dlmanager.engine.toProxy
import com.yousef.dlmanager.service.NotificationHelper
import com.yousef.dlmanager.storage.Storage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class App : Application() {
    val db by lazy { AppDatabase.get(this) }
    val engine by lazy { DownloadEngine(this, db.dao()) }
    val network by lazy { NetworkMonitor(this) }
    val queues by lazy { QueueManager(this) }
    val wifiOnly by lazy {
        dataStore.data.map { it[SettingsKeys.WIFI_ONLY] ?: false }.distinctUntilChanged()
    }
    @Volatile var proxy = ProxySettings()
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun applyProxy(p: ProxySettings) {
        proxy = p
        HttpFactory.installSocksAuth(p)
        engine.client = HttpFactory.build(p)
        WebProxy.apply(p)
    }

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannels(this)

        engine.onCompleted = { id ->
            val dao = db.dao()
            val d = dao.get(id)
            if (d != null) {
                try {
                    if (d.savePath.startsWith("content://")) {
                        Storage.markComplete(this, d.savePath)
                    } else {
                        val tree = dataStore.data.first()[SettingsKeys.TREE_URI]
                        dao.updateSavePath(id, Storage.finalize(this, d, tree))
                    }
                    dao.insertLog(LogEntity(downloadId = id, message = "فایل ذخیره شد"))
                } catch (e: Exception) {
                    dao.insertLog(LogEntity(downloadId = id, message = "خطا در ذخیره فایل: ${e.message}"))
                }
            }
        }

        appScope.launch {
            db.dao().resetStale()
            val prefs = dataStore.data.first()
            engine.speedLimitBps = prefs[SettingsKeys.SPEED_LIMIT] ?: 0L
            applyProxy(prefs.toProxy())
            queues.start()
            QueueScheduler.reschedule(this@App, db.dao().queues())
        }
    }
}

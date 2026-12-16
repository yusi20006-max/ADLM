package com.yousef.dlmanager.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yousef.dlmanager.App
import com.yousef.dlmanager.data.DownloadEntity
import com.yousef.dlmanager.data.Status
import com.yousef.dlmanager.engine.Progress
import com.yousef.dlmanager.storage.Storage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine

class DownloadService : Service() {

    companion object {
        const val ACTION_START = "dl.START"
        const val ACTION_PAUSE = "dl.PAUSE"
        const val ACTION_CANCEL = "dl.CANCEL"
        const val ACTION_PAUSE_ALL = "dl.PAUSE_ALL"
        const val EXTRA_ID = "id"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var app: App
    private lateinit var nm: NotificationManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var stopJob: Job? = null
    private val shown = mutableMapOf<Long, Int>()

    override fun onCreate() {
        super.onCreate()
        app = application as App
        nm = getSystemService(NotificationManager::class.java)

        ServiceCompat.startForeground(
            this, NotificationHelper.SUMMARY_ID,
            NotificationHelper.summary(this, 0, 0),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dlmanager:download")
            .apply { setReferenceCounted(false); acquire(6 * 60 * 60 * 1000L) }

        scope.launch {
            combine(app.db.dao().observeAll(), app.engine.progress) { list, prog -> list to prog }
                .collect { (list, prog) -> render(list, prog) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getLongExtra(EXTRA_ID, -1L) ?: -1L
        when (intent?.action) {
            ACTION_START -> scope.launch {
                app.db.dao().updateStatus(id, Status.DOWNLOADING)
                app.engine.start(id)
            }
            ACTION_PAUSE -> app.engine.pause(id)
            ACTION_CANCEL -> {
                app.engine.cancel(id)
                nm.cancel(NotificationHelper.notifId(id))
                shown.remove(id)
            }
            ACTION_PAUSE_ALL -> app.engine.pauseAll()
        }
        return START_NOT_STICKY
    }

    private fun render(list: List<DownloadEntity>, prog: Map<Long, Progress>) {
        val ids = list.map { it.id }.toSet()
        (shown.keys - ids).toList().forEach { nm.cancel(NotificationHelper.notifId(it)); shown.remove(it) }

        var active = 0
        var speed = 0L
        for (d in list) {
            if (d.status == Status.DOWNLOADING) {
                active++
                speed += prog[d.id]?.speedBps ?: 0L
                nm.notify(NotificationHelper.notifId(d.id), NotificationHelper.forDownload(this, d, prog[d.id]))
                shown[d.id] = d.status
            } else {
                val prev = shown[d.id]
                if (prev != null && prev != d.status) {
                    nm.notify(NotificationHelper.notifId(d.id), NotificationHelper.forDownload(this, d, null))
                    shown[d.id] = d.status
                }
            }
        }
        nm.notify(NotificationHelper.SUMMARY_ID, NotificationHelper.summary(this, active, speed))

        if (active > 0) {
            stopJob?.cancel(); stopJob = null
        } else if (stopJob == null) {
            stopJob = scope.launch {
                delay(2500)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    /** اندروید ۱۵: سرویس dataSync بعد از ۶ ساعت متوقف می‌شود */
    override fun onTimeout(startId: Int, fgsType: Int) {
        app.engine.pauseAll()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

object DownloadController {
    fun send(ctx: Context, action: String, id: Long = -1L) {
        ContextCompat.startForegroundService(
            ctx, Intent(ctx, DownloadService::class.java).setAction(action).putExtra(DownloadService.EXTRA_ID, id)
        )
    }

    suspend fun enqueue(
        app: App, url: String, threads: Int = 8,
        queueId: Long = 1, headers: String? = null, fileName: String? = null
    ): Long {
        val name = fileName?.takeIf { it.isNotBlank() } ?: Storage.fileNameFor(url)
        val temp = Storage.tempFile(app, name)
        val id = app.db.dao().insert(
            DownloadEntity(
                url = url, fileName = name, savePath = temp.absolutePath,
                threads = threads, queueId = queueId, headers = headers
            )
        )
        app.queues.kick()
        return id
    }
}

package com.yousef.dlmanager.engine

import com.yousef.dlmanager.App
import com.yousef.dlmanager.data.*
import com.yousef.dlmanager.service.DownloadController
import com.yousef.dlmanager.service.DownloadService
import com.yousef.dlmanager.service.QueueNotifications
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap

class QueueManager(private val app: App) {
    private val dao = app.db.dao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private val manual = ConcurrentHashMap.newKeySet<Long>()
    private val busy = mutableSetOf<Long>()
    private val completedAtBusy = mutableMapOf<Long, Int>()
    private val kicks = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    @Volatile private var cooldownUntil = 0L
    private var lastOnline = true

    val closeApp = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private data class Snap(
        val downloads: List<DownloadEntity>,
        val queues: List<QueueEntity>,
        val net: NetworkMonitor.Net,
        val wifiOnly: Boolean
    )

    fun start() {
        scope.launch {
            val ticker = merge(flow { while (true) { emit(Unit); delay(30_000) } }, kicks)
            combine(dao.observeAll(), dao.observeQueues(), app.network.state, app.wifiOnly, ticker) { d, q, n, w, _ ->
                Snap(d, q, n, w)
            }.collect { apply(it.downloads, it.queues, it.net, it.wifiOnly) }
        }
    }

    fun kick() {
        cooldownUntil = 0L
        kicks.tryEmit(Unit)
    }

    /** شروع دستی؛ از سقف هم‌زمانی و پنجره زمانی صف معاف است (جز قانون Wi-Fi/اینترنت) */
    fun manualStart(id: Long) {
        manual += id
        scope.launch { begin(id) }
    }

    /** برای WorkManager وقتی پردازه از قبل زنده نبوده */
    suspend fun runOnce() {
        apply(dao.allDownloads(), dao.queues(), app.network.state.value, app.wifiOnly.first())
    }

    private suspend fun begin(id: Long): Boolean = try {
        dao.updateStatus(id, Status.DOWNLOADING)
        DownloadController.send(app, DownloadService.ACTION_START, id)
        true
    } catch (e: Exception) {
        dao.updateStatus(id, Status.QUEUED)
        cooldownUntil = System.currentTimeMillis() + 5 * 60_000L
        QueueNotifications.blocked(app)
        false
    }

    private suspend fun apply(
        list: List<DownloadEntity>,
        queues: List<QueueEntity>,
        net: NetworkMonitor.Net,
        wifiOnly: Boolean
    ) {
        lock.withLock {
            val now = LocalTime.now()
            val minute = now.hour * 60 + now.minute
            val blocked = !net.online || (wifiOnly && !net.wifi)

            manual.retainAll(
                list.filter { it.status != Status.COMPLETED && it.status != Status.FAILED }.map { it.id }.toSet()
            )

            if (net.online && !lastOnline) {
                list.filter { d ->
                    d.status == Status.FAILED &&
                        d.error?.let { "اتصال اینترنت" in it || "زمان اتصال" in it } == true
                }.forEach { dao.updateStatus(it.id, Status.QUEUED) }
            }
            lastOnline = net.online

            for (q in queues) {
                val items = list.filter { it.queueId == q.id }
                val running = items.filter { it.status == Status.DOWNLOADING }

                if (blocked) {
                    running.forEach { manual.remove(it.id); app.engine.requeue(it.id) }
                } else if (!q.isOpen(minute)) {
                    running.filter { it.id !in manual }.forEach { app.engine.requeue(it.id) }
                } else if (System.currentTimeMillis() >= cooldownUntil) {
                    var slots = q.maxConcurrent - running.size
                    for (d in items.filter { it.status == Status.QUEUED }.sortedBy { it.createdAt }) {
                        if (slots <= 0) break
                        if (!begin(d.id)) break
                        slots--
                    }
                }

                val pending = items.any { it.status == Status.DOWNLOADING || it.status == Status.QUEUED }
                val completed = items.count { it.status == Status.COMPLETED }
                if (pending) {
                    if (busy.add(q.id)) completedAtBusy[q.id] = completed
                } else if (busy.remove(q.id) && completed > (completedAtBusy[q.id] ?: 0)) {
                    queueFinished(q)
                }
            }
        }
    }

    private fun queueFinished(q: QueueEntity) {
        when (q.postAction) {
            PostAction.CLOSE_APP -> closeApp.tryEmit(Unit)
            PostAction.WIFI_OFF -> QueueNotifications.wifiOff(app)
        }
    }
}

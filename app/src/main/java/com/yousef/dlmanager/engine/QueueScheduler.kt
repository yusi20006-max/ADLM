package com.yousef.dlmanager.engine

import android.content.Context
import androidx.work.*
import com.yousef.dlmanager.App
import com.yousef.dlmanager.data.QueueEntity
import java.time.LocalTime
import java.util.concurrent.TimeUnit

object QueueScheduler {
    private const val NAME = "queue-tick"

    /** WorkManager را برای نزدیک‌ترین ساعت شروع/پایان یکی از صف‌ها تنظیم می‌کند */
    fun reschedule(ctx: Context, queues: List<QueueEntity>) {
        val wm = WorkManager.getInstance(ctx)
        val marks = queues.filter { it.scheduled }.flatMap { listOf(it.startMinute, it.endMinute) }
        if (marks.isEmpty()) {
            wm.cancelUniqueWork(NAME)
            return
        }
        val now = LocalTime.now()
        val cur = now.hour * 60 + now.minute
        val deltaMin = marks.minOf { m -> ((m - cur + 1440) % 1440).let { if (it == 0) 1440 else it } }
        val delaySec = (deltaMin * 60L - now.second + 5).coerceAtLeast(5)
        wm.enqueueUniqueWork(
            NAME, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<TickWorker>().setInitialDelay(delaySec, TimeUnit.SECONDS).build()
        )
    }
}

class TickWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as App
        app.queues.runOnce()
        QueueScheduler.reschedule(app, app.db.dao().queues())
        return Result.success()
    }
}

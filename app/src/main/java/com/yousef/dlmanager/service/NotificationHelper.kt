package com.yousef.dlmanager.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.yousef.dlmanager.MainActivity
import com.yousef.dlmanager.data.DownloadEntity
import com.yousef.dlmanager.data.Status
import com.yousef.dlmanager.engine.Progress
import com.yousef.dlmanager.storage.Storage
import com.yousef.dlmanager.util.*

object NotificationHelper {
    const val CH_PROGRESS = "progress"
    const val CH_DONE = "done"
    const val SUMMARY_ID = 1

    fun notifId(id: Long) = (1000 + id).toInt()

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_PROGRESS, "پیشرفت دانلود", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_DONE, "پایان دانلود", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun action(ctx: Context, act: String, id: Long, label: String, icon: Int): NotificationCompat.Action {
        val i = Intent(ctx, DownloadService::class.java).setAction(act).putExtra(DownloadService.EXTRA_ID, id)
        val pi = PendingIntent.getForegroundService(
            ctx, (act.hashCode() * 31 + id).toInt(), i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Action(icon, label, pi)
    }

    private fun openFile(ctx: Context, d: DownloadEntity): PendingIntent {
        if (!d.savePath.startsWith("content://")) return openApp(ctx)
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(d.savePath), Storage.mimeOf(d.fileName))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(ctx, notifId(d.id), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun forDownload(ctx: Context, d: DownloadEntity, p: Progress?): Notification {
        val total = d.totalBytes
        val done = p?.downloaded ?: d.downloadedBytes
        val pct = if (total > 0) (done * 100 / total).toInt() else 0
        val b = NotificationCompat.Builder(ctx, if (d.status == Status.DOWNLOADING || d.status == Status.PAUSED) CH_PROGRESS else CH_DONE)
            .setContentTitle(d.fileName)
            .setContentIntent(openApp(ctx))
            .setOnlyAlertOnce(true)

        when (d.status) {
            Status.DOWNLOADING -> {
                val speed = p?.speedBps ?: 0L
                val text = buildString {
                    if (total > 0) append("$pct٪".toFa())
                    if (speed > 0) append(" • ").append(formatSpeed(speed))
                    if (speed > 0 && total > 0) append(" • ").append(formatEta((total - done) / speed))
                }.ifBlank { "در حال اتصال…" }
                b.setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentText(text)
                    .setProgress(100, pct, total <= 0)
                    .setOngoing(true)
                    .addAction(action(ctx, DownloadService.ACTION_PAUSE, d.id, "توقف", android.R.drawable.ic_media_pause))
                    .addAction(action(ctx, DownloadService.ACTION_CANCEL, d.id, "لغو", android.R.drawable.ic_menu_close_clear_cancel))
            }
            Status.PAUSED -> {
                b.setSmallIcon(android.R.drawable.ic_media_pause)
                    .setContentText("متوقف شد • ${formatBytes(done)}")
                    .setProgress(100, pct, false)
                    .addAction(action(ctx, DownloadService.ACTION_START, d.id, "ادامه", android.R.drawable.ic_media_play))
                    .addAction(action(ctx, DownloadService.ACTION_CANCEL, d.id, "لغو", android.R.drawable.ic_menu_close_clear_cancel))
            }
            Status.COMPLETED -> {
                b.setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentText("دانلود کامل شد • ${formatBytes(total)}")
                    .setContentIntent(openFile(ctx, d))
                    .setAutoCancel(true)
            }
            else -> {
                b.setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentText(d.error ?: "دانلود ناموفق بود")
                    .addAction(action(ctx, DownloadService.ACTION_START, d.id, "تلاش مجدد", android.R.drawable.ic_menu_rotate))
                    .setAutoCancel(true)
            }
        }
        return b.build()
    }

    fun summary(ctx: Context, active: Int, speed: Long): Notification =
        NotificationCompat.Builder(ctx, CH_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("مدیریت دانلود")
            .setContentText("$active دانلود فعال • ${formatSpeed(speed)}".toFa())
            .setContentIntent(openApp(ctx))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(action(ctx, DownloadService.ACTION_PAUSE_ALL, -1, "توقف همه", android.R.drawable.ic_media_pause))
            .build()
}

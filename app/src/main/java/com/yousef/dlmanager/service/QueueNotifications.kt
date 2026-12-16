package com.yousef.dlmanager.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.yousef.dlmanager.MainActivity

object QueueNotifications {
    private fun post(ctx: Context, id: Int, title: String, text: String, pi: PendingIntent) {
        val n = NotificationCompat.Builder(ctx, NotificationHelper.CH_DONE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    private fun flags() = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    /** از اندروید ۱۰ به بعد برنامه‌ها اجازه خاموش کردن وای‌فای را ندارند؛ فقط پنل تنظیمات باز می‌شود */
    fun wifiOff(ctx: Context) {
        val pi = PendingIntent.getActivity(
            ctx, 77,
            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            flags()
        )
        post(ctx, 90, "صف دانلود تمام شد", "برای خاموش کردن وای‌فای اینجا را لمس کن", pi)
    }

    /** وقتی اندروید اجازه شروع سرویس از پس‌زمینه را نمی‌دهد */
    fun blocked(ctx: Context) {
        val pi = PendingIntent.getActivity(ctx, 78, Intent(ctx, MainActivity::class.java), flags())
        post(ctx, 91, "صف زمان‌بندی‌شده آماده است", "برای شروع دانلودها برنامه را باز کن", pi)
    }
}

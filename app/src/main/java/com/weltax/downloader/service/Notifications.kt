package com.weltax.downloader.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.weltax.downloader.MainActivity
import com.weltax.downloader.R
import com.weltax.downloader.data.SavedFile

object Notifications {
    private const val CHANNEL_PROGRESS = "progress"
    private const val CHANNEL_RESULT = "result"
    const val ID_PROGRESS = 1001
    const val ID_RESULT = 1002

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, "변환 진행 상황", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_RESULT, "변환 결과", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    fun progress(
        ctx: Context,
        title: String,
        text: String,
        percent: Int,
        indeterminate: Boolean,
        cancelable: Boolean,
    ): Notification {
        val builder = NotificationCompat.Builder(ctx, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp(ctx))
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(100, percent.coerceIn(0, 100), indeterminate)
        if (cancelable) builder.addAction(0, "취소", cancelIntent(ctx))
        return builder.build()
    }

    fun result(ctx: Context, title: String, text: String, saved: SavedFile?): Notification {
        val content = if (saved != null) openFile(ctx, saved) else openApp(ctx)
        return NotificationCompat.Builder(ctx, CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(content)
            .setAutoCancel(true)
            .build()
    }

    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    private fun openApp(ctx: Context): PendingIntent =
        PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            FLAGS,
        )

    private fun openFile(ctx: Context, saved: SavedFile): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(saved.uri), saved.format.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(ctx, 1, intent, FLAGS)
    }

    private fun cancelIntent(ctx: Context): PendingIntent =
        PendingIntent.getService(
            ctx, 2,
            Intent(ctx, DownloadService::class.java).setAction(DownloadService.ACTION_CANCEL),
            FLAGS,
        )
}

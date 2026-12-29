package com.mohityadav.mohitmusic

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mohityadav.mohitmusic.data.ChannelEntity
import kotlinx.coroutines.CancellationException

/** Checks locally saved channels for a new latest video. No YouTube account is involved. */
class ChannelRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        refreshChannels(applicationContext as MohitApp)
        return Result.success()
    }
}

/** Returns the number of channels that could not be refreshed. */
suspend fun refreshChannels(app: MohitApp): Int {
    var failures = 0
    app.library.allChannels().forEach { channel ->
        try {
            val latest = app.youtube.channel(channel.url).tracks.firstOrNull()
            val isNew = app.library.updateChannelLatest(channel, latest)
            if (isNew && channel.notify && app.settings.current().notifications) {
                notifyUpdate(app, channel, latest!!.title)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failures++
        }
    }
    return failures
}

private fun notifyUpdate(context: Context, channel: ChannelEntity, title: String) {
    if (Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return
    val open = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )
    val notification = Notification.Builder(context, MohitApp.CHANNEL_UPDATES)
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setContentTitle("New from ${channel.name}")
        .setContentText(title)
        .setContentIntent(open)
        .setAutoCancel(true)
        .build()
    context.getSystemService(NotificationManager::class.java).notify(channel.url.hashCode(), notification)
}

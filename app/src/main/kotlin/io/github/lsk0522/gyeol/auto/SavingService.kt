package io.github.lsk0522.gyeol.auto

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import io.github.lsk0522.gyeol.GyeolApp
import io.github.lsk0522.gyeol.MainActivity
import io.github.lsk0522.gyeol.R
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch

/** Tells Android and the user that photos are being saved, so the app is not stopped in the middle. */
class SavingService : Service() {
    private val scope = MainScope()
    private var isWatching = false
    private var lastStart = 0
    private val saver get() = (application as GyeolApp).batchSaver

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.batch_channel))
                .build(),
        )
        showSaving(NOTIFICATION, notification(saver.progress.value))
        lastStart = startId
        if (!isWatching) {
            isWatching = true
            scope.launch { watch() }
        }
        return START_NOT_STICKY
    }

    private suspend fun watch() {
        val manager = getSystemService<NotificationManager>()
        saver.progress
            .distinctUntilChangedBy { it?.let { now -> Triple(now.done, now.total, now.isFinished) } }
            .takeWhile { it != null && !it.isFinished }
            .collect { manager?.notify(NOTIFICATION, notification(it)) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        val end = saver.progress.value
        // Someone who is looking at the app sees it there.
        if (end != null && !end.wasStopped && !(application as GyeolApp).isOnScreen) {
            manager?.notify(NOTIFICATION, notification(end))
        }
        isWatching = false
        // Does nothing when more photos came in the meantime. Those are then watched from the start.
        stopSelf(lastStart)
    }

    private fun notification(progress: BatchProgress?): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).setAction(MainActivity.SHOW_SAVING)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_silk_mono)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        return if (progress != null && progress.isFinished) {
            val saved = resources.getQuantityString(R.plurals.batch_saved, progress.saved, progress.saved)
            builder.setContentTitle(saved).setAutoCancel(true)
                .setContentText(
                    if (progress.failed == 0) getString(R.string.batch_saved_note)
                    else resources.getQuantityString(R.plurals.batch_failed, progress.failed, progress.failed),
                )
                .build()
        } else {
            val total = progress?.total ?: 0
            val now = minOf((progress?.done ?: 0) + 1, total)
            builder.setContentTitle(getString(R.string.batch_saving, total, now))
                .setProgress(total, progress?.done ?: 0, false)
                .setOngoing(true)
                .build()
        }
    }

    /** Android 15 and later end this after some hours. What has been saved by then stays. */
    override fun onTimeout(startId: Int, fgsType: Int) = saver.stop()

    override fun onDestroy() = scope.cancel()

    companion object {
        private const val CHANNEL = "saving"
        private const val NOTIFICATION = 1

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, SavingService::class.java))
            } catch (e: IllegalStateException) {
                // Saving still goes on, only without the promise that Android leaves the app alone.
                Log.w("Gyeol", "Android did not allow saving in the background", e)
            }
        }
    }
}

/** Keeps the app going while files are saved. Which kind of work this is has to match the manifest. */
internal fun Service.showSaving(id: Int, notification: Notification) = when {
    // ServiceCompat does not know this kind yet and would leave it out, which Android does not accept.
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM ->
        startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
        startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    else -> startForeground(id, notification)
}

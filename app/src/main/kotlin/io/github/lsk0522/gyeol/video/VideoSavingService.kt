package io.github.lsk0522.gyeol.video

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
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
import io.github.lsk0522.gyeol.auto.showSaving
import kotlin.math.roundToInt
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch

/** Tells Android and the user that a video is being saved, so the app is not stopped in the middle. */
class VideoSavingService : Service() {
    private val scope = MainScope()
    private var isWatching = false
    private var lastStart = 0
    private var wakeLock: PowerManager.WakeLock? = null
    private val saver get() = (application as GyeolApp).videoSaver

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android wants to see the notification even when there is nothing left to do.
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.video_channel))
                .build(),
        )
        showSaving(NOTIFICATION, notification(saver.now.value))
        lastStart = startId
        if (intent?.action == STOP) saver.stop()
        if (!isWatching) {
            isWatching = true
            scope.launch { watch() }
        }
        return START_NOT_STICKY
    }

    private suspend fun watch() {
        val manager = getSystemService<NotificationManager>()
        // Without this the phone falls asleep in the middle once its screen is dark.
        val lock = getSystemService<PowerManager>()?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gyeol:video")
        wakeLock = lock
        lock?.acquire(LONGEST)
        saver.now
            .distinctUntilChangedBy { if (it is VideoSaving.Working) percent(it) else it }
            .takeWhile { it is VideoSaving.Working }
            .collect { manager?.notify(NOTIFICATION, notification(it)) }
        rest()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        val end = saver.now.value
        val wasStopped = end is VideoSaving.Ended && end.problem == null
        // Someone who is looking at the app sees it there.
        if (end != null && !wasStopped && !(application as GyeolApp).isOnScreen) {
            manager?.notify(NOTIFICATION, notification(end))
        }
        isWatching = false
        // Does nothing when another video was started in the meantime.
        stopSelf(lastStart)
    }

    private fun rest() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun percent(saving: VideoSaving.Working) = (saving.progress * 100).roundToInt()

    private fun notification(saving: VideoSaving?): Notification {
        val open = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java).setAction(MainActivity.SHOW_VIDEO_SAVING)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_silk_mono)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        return when (saving) {
            is VideoSaving.Done -> builder.setAutoCancel(true)
                .setContentTitle(getString(if (saving.job.shares) R.string.video_ready else R.string.video_saved))
                .setContentText(getString(R.string.video_open_note))
            is VideoSaving.Ended -> builder.setAutoCancel(true)
                .setContentTitle(getString(R.string.video_failed))
                .setContentText(getString(R.string.video_open_note))
            is VideoSaving.Working, null -> {
                val percent = (saving as VideoSaving.Working?)?.let(::percent) ?: 0
                val stop = PendingIntent.getService(
                    this, 2, Intent(this, VideoSavingService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE,
                )
                builder.setContentTitle(getString(R.string.video_saving_percent, percent))
                    .setProgress(100, percent, false)
                    .setOngoing(true)
                    .addAction(0, getString(R.string.batch_stop), stop)
            }
        }.build()
    }

    /** Android 15 and later end this after some hours. */
    override fun onTimeout(startId: Int, fgsType: Int) = saver.stop()

    override fun onDestroy() {
        rest()
        scope.cancel()
    }

    companion object {
        private const val CHANNEL = "saving-video"
        private const val NOTIFICATION = 2
        private const val STOP = "io.github.lsk0522.gyeol.STOP_VIDEO"

        /** Longer than any video that fits on a phone takes. */
        private const val LONGEST = 6 * 60 * 60 * 1000L

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, VideoSavingService::class.java))
            } catch (e: IllegalStateException) {
                // Saving still goes on, only without the promise that Android leaves the app alone.
                Log.w("Gyeol", "Android did not allow saving in the background", e)
            }
        }
    }
}

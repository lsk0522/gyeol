package io.github.lsk0522.gyeol.auto

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.core.content.getSystemService
import io.github.lsk0522.gyeol.GyeolApp
import io.github.lsk0522.gyeol.MainActivity
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.auto.Choice
import io.github.lsk0522.gyeol.core.auto.Measures
import io.github.lsk0522.gyeol.core.auto.PhotoLog
import io.github.lsk0522.gyeol.core.auto.TakenPhoto
import io.github.lsk0522.gyeol.edit.GlException
import io.github.lsk0522.gyeol.edit.SaveException
import io.github.lsk0522.gyeol.library.openToEdit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Corrects photos from the camera by itself, also while the app is closed.
 *
 * Android decides when, which is usually some seconds after the photo was taken. The original always stays.
 */
class NewPhotos(
    private val context: Context,
    private val tools: AutoTools,
    private val settings: StateFlow<AppSettings?>,
) {
    private val memory = context.getSharedPreferences("new_photos", Context.MODE_PRIVATE)
    private val oneAtATime = Mutex()
    private val scheduler get() = context.getSystemService<JobScheduler>()

    /** Starts or stops, whichever the settings say. Photos from before the switch was turned on are left alone. */
    suspend fun follow() {
        val isOn = settings.filterNotNull().first().auto.correctsNew
        if (!isOn) {
            JOBS.forEach { scheduler?.cancel(it) }
            memory.edit { clear() }
            return
        }
        oneAtATime.withLock {
            if (log() == null) keep(PhotoLog((photos(after = 0) ?: return).maxOfOrNull { it.id } ?: 0))
        }
        if (scheduler?.allPendingJobs.orEmpty().none { it.id in JOBS }) watch(JOBS.first())
    }

    /** Android tells about a change only once, so this has to be asked for again each time. */
    internal fun watch(job: Int) {
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val builder = JobInfo.Builder(job, ComponentName(context, NewPhotoService::class.java))
            .addTriggerContentUri(JobInfo.TriggerContentUri(images, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
            .setTriggerContentUpdateDelay(SETTLES)
            .setTriggerContentMaxDelay(LONGEST_WAIT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) builder.setRequiresBatteryNotLow(true)
        scheduler?.schedule(builder.build())
    }

    /** Corrects what is new, and says so. Stopping in the middle loses nothing. */
    suspend fun correct() = oneAtATime.withLock {
        val now = settings.filterNotNull().first()
        var log = log()
        if (!now.auto.correctsNew || log == null) return@withLock
        var saved = 0
        val found = photos(after = log.base) ?: return@withLock
        for (photo in log.fresh(found)) {
            if (correct(photo, now)) saved++
            log = log!!.with(photo.id)
            keep(log)
        }
        keep(log!!.shortened(found, System.currentTimeMillis() / 1000))
        if (saved > 0) tell(saved)
    }

    private suspend fun correct(photo: TakenPhoto, now: AppSettings): Boolean {
        val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, photo.id)
        val small = tools.editor.resolver.openToEdit(uri, Measures.EDGE) ?: return false
        val facts = tools.reader.read(uri, small, now.auto.usesAi)
        val plan = facts.plan(Choice(style = now.auto.style.takeIf { now.auto.appliesAtOnce }), now.auto)
        return try {
            tools.save(SaveJob(uri, plan.edits), now.saveOptions) {}
            true
        } catch (e: SaveException) {
            Log.w("Gyeol", "Could not save the new photo $uri", e)
            false
        } catch (e: GlException) {
            Log.w("Gyeol", "Could not draw the new photo $uri", e)
            false
        }
    }

    /** Null when the gallery cannot be read. */
    private suspend fun photos(after: Long): List<TakenPhoto>? = withContext(Dispatchers.IO) {
        // Newer Androids have a column for the folder only, but every one of them has this.
        val columns = arrayOf("_id", "_data", "date_added", "mime_type")
        try {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, columns, "_id > ?", arrayOf("$after"), "_id",
            )?.use { rows ->
                buildList {
                    while (rows.moveToNext()) {
                        add(TakenPhoto(rows.getLong(0), rows.getString(1).orEmpty(), rows.getLong(2), rows.getString(3).orEmpty()))
                    }
                }
            }
        } catch (e: SecurityException) {
            Log.w("Gyeol", "Not allowed to look for new photos", e)
            null
        }
    }

    private fun log(): PhotoLog? = memory.getString(LOG, null)?.let(PhotoLog::decode)

    private fun keep(log: PhotoLog) = memory.edit { putString(LOG, log.encode()) }

    private fun tell(count: Int) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(context.getString(R.string.auto_new))
                .build(),
        )
        val open = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_silk_mono)
            .setContentTitle(context.resources.getQuantityString(R.plurals.auto_new_done, count, count))
            .setContentText(context.getString(R.string.batch_saved_note))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setSilent(true)
            .build()
        try {
            manager.notify(NOTIFICATION, note)
        } catch (e: SecurityException) {
            Log.i("Gyeol", "The user does not want notifications", e)
        }
    }

    companion object {
        /** Two that take turns: asking again for the one that is running would stop it. */
        internal val JOBS = listOf(11, 12)
        private const val SETTLES = 3_000L
        private const val LONGEST_WAIT = 60_000L
        private const val CHANNEL = "new_photos"
        private const val NOTIFICATION = 2
        private const val LOG = "log"
    }
}

/** What Android starts when something in the gallery changes. */
class NewPhotoService : JobService() {
    private val scope: CoroutineScope = MainScope()
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val photos = (application as GyeolApp).newPhotos
        // Asked for first, so nothing that comes in the meantime is missed.
        photos.watch(NewPhotos.JOBS.first { it != params.jobId })
        work = scope.launch {
            photos.correct()
            photos.follow()
            jobFinished(params, false)
        }
        return true
    }

    /** The other job is waiting already and goes on with what is left. */
    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return false
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}

/** Android forgets what it was asked to watch when the phone or the app starts anew. */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext as GyeolApp
        val pending = goAsync()
        app.scope.launch {
            try {
                app.newPhotos.follow()
            } finally {
                pending.finish()
            }
        }
    }
}

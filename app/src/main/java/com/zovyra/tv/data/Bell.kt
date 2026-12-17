package com.zovyra.tv.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.zovyra.tv.MainActivity
import com.zovyra.tv.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * A series someone asked to be told about.
 *
 * The bell is only ever offered on a series still running (see [Releasing]), and
 * the thing that gets delivered is an episode the source did not have last time
 * it was read. The last episode seen is stored here, so the same episode is
 * never announced twice, and a series that stops gaining episodes simply stops
 * saying anything.
 */
object Bell {

    private const val PREFS = "zovyra-bell"
    private const val KEY = "watched"
    private const val CHANNEL = "new-episode"

    data class Watched(
        val id: String,
        val title: String,
        val source: String,
        val pageUrl: String,
        val number: Int,
        val publishedAt: Long
    )

    fun watched(context: Context): List<Watched> =
        prefs(context).getString(KEY, "").orEmpty()
            .split('\n')
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val f = line.split('\t')
                if (f.size < 6) return@mapNotNull null
                Watched(
                    id = f[0],
                    title = f[1],
                    source = f[2],
                    pageUrl = f[3],
                    number = f[4].toIntOrNull() ?: 0,
                    publishedAt = f[5].toLongOrNull() ?: 0L
                )
            }

    fun isOn(context: Context, id: String): Boolean = watched(context).any { it.id == id }

    /** Turns the bell on for a series, remembering the newest episode it has now. */
    fun watch(context: Context, work: Work, episodes: List<EpisodeRef>) {
        val newest = episodes.maxByOrNull { it.number } ?: return
        val next = watched(context).filter { it.id != work.id } + Watched(
            id = work.id,
            title = work.title,
            source = newest.source,
            pageUrl = work.pageUrl,
            number = newest.number,
            publishedAt = newest.publishedAt
        )
        save(context, next)
        schedule(context)
    }

    fun unwatch(context: Context, id: String) {
        save(context, watched(context).filter { it.id != id })
    }

    private fun save(context: Context, list: List<Watched>) {
        prefs(context).edit().putString(
            KEY,
            list.joinToString("\n") { w ->
                listOf(w.id, w.title, w.source, w.pageUrl, w.number.toString(), w.publishedAt.toString())
                    .joinToString("\t")
            }
        ).apply()
    }

    /**
     * The notification manager, asked for the way Android 5 understands. The
     * typed lookup is Android 6 and later, and this app runs on 5 too.
     */
    private fun managerOf(context: Context): NotificationManager? =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = managerOf(context) ?: return
        if (manager.getNotificationChannel(CHANNEL) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "حلقات جديدة", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "حلقة جديدة نزلت لمسلسل متابع"
            }
        )
    }

    /** One episode, said once. */
    fun announce(context: Context, title: String, number: Int) {
        ensureChannel(context)
        val manager = managerOf(context) ?: return
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText("الحلقة " + number + " نزلت")
            .setAutoCancel(true)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .build()
        manager.notify((title + number).hashCode(), notification)
    }

    /**
     * The check itself, runnable on demand: read every watched series, say
     * something about the ones that gained an episode, and remember what was
     * seen. Returns how many were announced.
     */
    suspend fun checkNow(context: Context): Int {
        var announced = 0
        for (w in watched(context)) {
            val work = Work(id = w.id, title = w.title, kind = Work.Kind.SERIES, pageUrl = w.pageUrl)
            val episodes = Catalog.episodesOf(w.source, work)
            val newest = episodes.maxByOrNull { it.number } ?: continue
            if (newest.number > w.number) {
                announce(context, w.title, newest.number)
                announced++
            }
            if (newest.number != w.number || newest.publishedAt != w.publishedAt) {
                watch(context, work, episodes)
            }
        }
        return announced
    }

    /**
     * CI only: follow a series as if the last episode seen was one older than
     * the newest, so the next check has a genuinely new episode to find.
     */
    fun watchBehind(context: Context, work: Work, episodes: List<EpisodeRef>) {
        val newest = episodes.maxByOrNull { it.number } ?: return
        val next = watched(context).filter { it.id != work.id } + Watched(
            id = work.id,
            title = work.title,
            source = newest.source,
            pageUrl = work.pageUrl,
            number = (newest.number - 1).coerceAtLeast(0),
            publishedAt = newest.publishedAt
        )
        save(context, next)
    }

    /** How many notifications this app has standing right now. */
    fun activeCount(context: Context): Int {
        val manager = managerOf(context) ?: return -1
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            manager.activeNotifications.size else -1
    }

    /** The periodic look, so an episode lands without the app being open. */
    fun schedule(context: Context) {
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
            ?: return
        if (watched(context).isEmpty()) {
            scheduler.cancel(EpisodeJobService.JOB_ID)
            return
        }
        if (scheduler.getPendingJob(EpisodeJobService.JOB_ID) != null) return
        val job = JobInfo.Builder(
            EpisodeJobService.JOB_ID,
            ComponentName(context, EpisodeJobService::class.java)
        )
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(6L * 60L * 60L * 1000L)
            .build()
        runCatching { scheduler.schedule(job) }
    }
}

/**
 * Asks each watched series for its episodes and announces the ones that are
 * newer than the last one seen. Nothing is said about a series whose newest
 * episode is the one already known, so a quiet week stays quiet.
 */
class EpisodeJobService : JobService() {

    companion object {
        const val JOB_ID = 4711
    }

    override fun onStartJob(params: JobParameters?): Boolean {
        val context = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            Bell.checkNow(context)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = true
}

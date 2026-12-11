package com.gituploader.app.util

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import com.gituploader.app.MainActivity
import com.gituploader.app.data.GitHubApiClient
import com.gituploader.app.data.TokenStore
import kotlinx.coroutines.runBlocking
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private fun isoNow(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())

/** Polls GitHub notifications every ~15 minutes (even when the app is closed) and posts system notifications. */
class NotifyJobService : JobService() {
    @Volatile private var worker: Thread? = null

    override fun onStartJob(params: JobParameters): Boolean {
        worker = Thread {
            try { check() } catch (_: Exception) { } finally { jobFinished(params, false) }
        }.also { it.start() }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        worker?.interrupt()
        return true
    }

    private fun check() {
        val token = TokenStore(this).getToken() ?: return
        val prefs = getSharedPreferences("notify_state", Context.MODE_PRIVATE)
        val last = prefs.getString("last", "") ?: ""
        val items = runBlocking { GitHubApiClient().listNotifications(token) }
        val fresh = items.filter { it.unread && (it.updatedAt ?: "") > last }
        if (fresh.isEmpty()) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "GitHub activity", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        for (n in fresh.take(5)) {
            @Suppress("DEPRECATION")
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
            b.setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(n.repository.fullName)
                .setContentText(n.subject.title + " • " + n.reason.replace('_', ' '))
                .setContentIntent(open)
                .setAutoCancel(true)
            try { nm.notify(n.id.hashCode(), b.build()) } catch (_: SecurityException) { }
        }
        prefs.edit().putString("last", fresh.maxOf { it.updatedAt ?: "" }).apply()
    }

    companion object { const val CHANNEL = "github_activity" }
}

object NotifyScheduler {
    private const val JOB_ID = 4201

    fun schedule(ctx: Context) {
        val prefs = ctx.getSharedPreferences("notify_state", Context.MODE_PRIVATE)
        if (prefs.getString("last", "").isNullOrEmpty()) prefs.edit().putString("last", isoNow()).apply() // do not flood on enabling
        val info = JobInfo.Builder(JOB_ID, ComponentName(ctx, NotifyJobService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(15 * 60 * 1000L)
            .setPersisted(true)
            .build()
        ctx.getSystemService(JobScheduler::class.java)?.schedule(info)
    }

    fun cancel(ctx: Context) {
        ctx.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
    }
}

/** Home-screen widget: your most recently active repositories and their last commit. Reads a small cache the app keeps. */
object WidgetCache {
    fun save(ctx: Context, lines: List<String>) {
        val e = ctx.getSharedPreferences("widget_cache", Context.MODE_PRIVATE).edit()
        for (i in 0 until 3) e.putString("l$i", lines.getOrNull(i).orEmpty())
        e.apply()
        GitWidgetProvider.refreshAll(ctx)
    }

    fun load(ctx: Context): List<String> {
        val p = ctx.getSharedPreferences("widget_cache", Context.MODE_PRIVATE)
        return (0 until 3).map { p.getString("l$it", "") ?: "" }
    }
}

class GitWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) manager.updateAppWidget(id, build(context))
    }

    companion object {
        private fun idOf(ctx: Context, name: String, type: String) = ctx.resources.getIdentifier(name, type, ctx.packageName)

        fun build(ctx: Context): RemoteViews {
            val rv = RemoteViews(ctx.packageName, idOf(ctx, "widget_repos", "layout"))
            val lines = WidgetCache.load(ctx)
            val empty = lines.all { it.isBlank() }
            rv.setTextViewText(idOf(ctx, "w_l1", "id"), if (empty) "Open GitUploader to load your repositories." else lines[0])
            rv.setTextViewText(idOf(ctx, "w_l2", "id"), lines[1])
            rv.setTextViewText(idOf(ctx, "w_l3", "id"), lines[2])
            val open = PendingIntent.getActivity(
                ctx, 1, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            rv.setOnClickPendingIntent(idOf(ctx, "w_root", "id"), open)
            return rv
        }

        fun refreshAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, GitWidgetProvider::class.java))
            if (ids.isNotEmpty()) mgr.updateAppWidget(ids, build(ctx))
        }
    }
}

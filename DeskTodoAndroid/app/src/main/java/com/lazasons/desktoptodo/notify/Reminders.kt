package com.lazasons.desktoptodo.notify

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.lazasons.desktoptodo.MainActivity
import com.lazasons.desktoptodo.R
import com.lazasons.desktoptodo.data.Repo
import com.lazasons.desktoptodo.domain.Logic
import com.lazasons.desktoptodo.domain.hm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private const val CHANNEL = "due"
private const val SUMMARY_ID = 1001
private const val PREFS = "desk_todo"

object Notifier {
    fun ensureChannel(context: Context) {
        val mgr = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL, "到期提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "任务到期与今天摘要"
        }
        mgr.createNotificationChannel(channel)
    }

    fun showSummary(context: Context, pending: Int, overdue: Int, next: String?) {
        if (!enabled(context) || !context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) return
        val text = buildString {
            append("今天 $pending 项待办")
            if (overdue > 0) append(" · $overdue 项逾期")
            if (!next.isNullOrBlank()) append("\n接下来 · $next")
        }
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_check)
            .setContentTitle("桌面待办")
            .setContentText(if (overdue > 0) "今天 $pending 项待办 · $overdue 项逾期" else "今天 $pending 项待办")
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(false)
            .setSilent(!sound(context))
            .build()
        context.getSystemService(NotificationManager::class.java).notify(SUMMARY_ID, notification)
    }

    fun showDue(context: Context, id: Int, title: String, whenText: String) {
        if (!enabled(context)) return
        val open = PendingIntent.getActivity(
            context, id, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_check)
            .setContentTitle(title)
            .setContentText("已到 $whenText")
            .setContentIntent(open)
            .setAutoCancel(true)
            .setSilent(!sound(context))
            .build()
        context.getSystemService(NotificationManager::class.java).notify(id, notification)
    }

    fun cancelSummary(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(SUMMARY_ID)
    }

    private fun enabled(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("notify", true)
    private fun sound(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("sound", false)
}

object ReminderScheduler {
    suspend fun refresh(context: Context) {
        val repo = Repo.get(context)
        val (tasks, _, _) = repo.snapshot()
        val now = System.currentTimeMillis()
        val today = tasks.filter { Logic.inView(it, "today", now) }
        val pending = today.filter { !it.done }
        val overdue = pending.count { Logic.isOverdue(it, now) }
        val next = Logic.sortTasks(pending).firstOrNull()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("notify", true)) {
            Notifier.showSummary(
                context,
                pending.size,
                overdue,
                next?.let { "${it.title} · ${hm(it.dueAt ?: now)}" },
            )
        } else {
            Notifier.cancelSummary(context)
        }
        val alarm = context.getSystemService(AlarmManager::class.java)
        val old = prefs.getStringSet("alarms", emptySet()).orEmpty()
        old.forEach { key ->
            alarm.cancel(dueIntent(context, key.toIntOrNull() ?: return@forEach, "", ""))
        }
        if (!prefs.getBoolean("notify", true)) {
            prefs.edit().putStringSet("alarms", emptySet()).apply()
            return
        }
        val upcoming = tasks.filter { !it.done && it.dueAt != null && it.dueAt > now }.sortedBy { it.dueAt }.take(12)
        val ids = mutableSetOf<String>()
        upcoming.forEach { task ->
            val request = task.id.hashCode()
            val whenText = hm(task.dueAt!!)
            val pi = dueIntent(context, request, task.title, whenText)
            val at = task.dueAt
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarm.canScheduleExactAlarms()) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
            ids += request.toString()
        }
        prefs.edit().putStringSet("alarms", ids).apply()
    }

    private fun dueIntent(context: Context, request: Int, title: String, whenText: String): PendingIntent {
        val intent = Intent(context, DueReceiver::class.java)
            .putExtra("nid", request)
            .putExtra("title", title)
            .putExtra("when", whenText)
        return PendingIntent.getBroadcast(
            context, request, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

class DueReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("title").orEmpty()
        val whenText = intent.getStringExtra("when").orEmpty()
        val id = intent.getIntExtra("nid", 0)
        if (title.isNotBlank()) Notifier.showDue(context, id, title, whenText)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { ReminderScheduler.refresh(context) }
            pending.finish()
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { ReminderScheduler.refresh(context) }
            pending.finish()
        }
    }
}

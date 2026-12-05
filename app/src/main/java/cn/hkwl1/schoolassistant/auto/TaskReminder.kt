package cn.hkwl1.schoolassistant.auto

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import cn.hkwl1.schoolassistant.MainActivity
import cn.hkwl1.schoolassistant.model.TaskItem
import cn.hkwl1.schoolassistant.model.TaskStore
import cn.hkwl1.schoolassistant.model.ScheduleStore
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 作业截止提醒：截止前 30 分钟发一条本地通知。
 * 纯本机，不联网；不依赖服务端推送。
 */
object TaskReminder {

    private const val CHANNEL_ID = "cp_task"
    private const val EXTRA_ID = "task_id"
    private const val KEY_LEAD = "taskLeadMinutes"

    /** 提前多少分钟提醒，默认 30 */
    fun leadMinutes(ctx: Context): Long =
        ctx.getSharedPreferences(ScheduleStore.PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_LEAD, 30).toLong()

    fun setLeadMinutes(ctx: Context, minutes: Int) {
        ctx.getSharedPreferences(ScheduleStore.PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_LEAD, minutes).apply()
    }

    val FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "作业提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "作业截止前的本地提醒"
                }
            )
        }
    }

    fun dueOf(task: TaskItem): LocalDateTime? =
        runCatching { LocalDateTime.parse(task.due, FMT) }.getOrNull()

    private fun pending(ctx: Context, id: Long): PendingIntent {
        val i = Intent(ctx, TaskAlarmReceiver::class.java).putExtra(EXTRA_ID, id)
        return PendingIntent.getBroadcast(
            ctx,
            (id % Int.MAX_VALUE.toLong()).toInt(),
            i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun schedule(ctx: Context, task: TaskItem) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pending(ctx, task.id)
        am.cancel(pi)
        if (task.done) return

        val due = dueOf(task) ?: return
        val lead = leadMinutes(ctx)
        if (lead <= 0) return
        val now = System.currentTimeMillis()
        val dueMs = due.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (dueMs <= now) return

        val leadMs = due.minusMinutes(lead).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val triggerAt = if (leadMs > now) leadMs else now + 5_000L

        runCatching {
            if (QuietController.canExactAlarm(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }
    }

    fun scheduleAll(ctx: Context) {
        TaskStore(ctx).pending().forEach { schedule(ctx, it) }
    }

    fun notifyNow(ctx: Context, task: TaskItem) {
        ensureChannel(ctx)
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val intent = Intent(ctx, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            ctx,
            (task.id % Int.MAX_VALUE.toLong()).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("作业快到期 · ${task.subject.ifBlank { "作业" }}")
            .setContentText(task.content.ifBlank { "截止 ${task.due}" })
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(task.content.ifBlank { "截止 ${task.due}" })
            )
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify((task.id % Int.MAX_VALUE.toLong()).toInt(), n)
    }
}

class TaskAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("task_id", 0L)
        if (id == 0L) return
        val task = TaskStore(context).load().firstOrNull { it.id == id } ?: return
        if (!task.done) TaskReminder.notifyNow(context, task)
    }
}

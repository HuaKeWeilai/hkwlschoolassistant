package cn.hkwl1.schoolassistant.auto

import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import cn.hkwl1.schoolassistant.model.Schedule
import cn.hkwl1.schoolassistant.model.ScheduleStore
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 课表驱动的勿扰控制：上课自动静音，下课自动还原。
 * 只使用系统标准的“勿扰访问权限”，不依赖无障碍服务。
 */
object QuietController {

    private const val REQ_BOUNDARY = 1001
    private const val KEY_PREV = "prevFilter"
    private const val KEY_SAVED = "prevSaved"

    fun notificationManager(ctx: Context): NotificationManager =
        ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun dndGranted(ctx: Context): Boolean = notificationManager(ctx).isNotificationPolicyAccessGranted

    fun canExactAlarm(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return am.canScheduleExactAlarms()
    }

    /** 通知权限的“勿扰”授权只能跳系统设置，无法运行时弹窗 */
    fun openDndSettings(ctx: Context) {
        val i = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        if (ctx !is Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }

    /** 精确闹钟：Android 12+ 可直接弹窗授权 */
    fun requestExactAlarm(activity: Activity) {
        if (Build.VERSION.SDK_INT < 31) return
        val i = Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.parse("package:" + activity.packageName)
        )
        activity.startActivity(i)
    }

    fun setFilter(ctx: Context, filter: Int): Boolean {
        val nm = notificationManager(ctx)
        if (!nm.isNotificationPolicyAccessGranted) return false
        return runCatching {
            nm.setInterruptionFilter(filter)
            true
        }.getOrDefault(false)
    }

    /** quiet=true 进入静音（mode 决定多严格）；quiet=false 还原到进入前的状态 */
    fun apply(ctx: Context, quiet: Boolean, mode: Int = NotificationManager.INTERRUPTION_FILTER_NONE) {
        val sp = ctx.getSharedPreferences(ScheduleStore.PREFS, Context.MODE_PRIVATE)
        if (!dndGranted(ctx)) return

        if (quiet) {
            if (!sp.getBoolean(KEY_SAVED, false)) {
                val prev = notificationManager(ctx).currentInterruptionFilter
                sp.edit().putInt(KEY_PREV, prev).putBoolean(KEY_SAVED, true).apply()
            }
            setFilter(ctx, mode)
        } else {
            if (sp.getBoolean(KEY_SAVED, false)) {
                val prev = sp.getInt(KEY_PREV, NotificationManager.INTERRUPTION_FILTER_ALL)
                setFilter(ctx, prev)
                sp.edit().putBoolean(KEY_SAVED, false).apply()
            }
        }
    }

    private fun boundaryIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, BoundaryReceiver::class.java)
        return PendingIntent.getBroadcast(
            ctx,
            REQ_BOUNDARY,
            i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun scheduleNext(ctx: Context) {
        val schedule = ScheduleStore(ctx).load()
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = boundaryIntent(ctx)
        am.cancel(pi)
        if (!schedule.autoQuiet) return

        val next = schedule.nextBoundary(LocalDateTime.now()) ?: return
        val triggerAt = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        runCatching {
            if (canExactAlarm(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }.onFailure {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    fun tick(ctx: Context) {
        val schedule: Schedule = ScheduleStore(ctx).load()
        if (!schedule.autoQuiet) {
            apply(ctx, false)
            return
        }
        apply(ctx, schedule.isQuietAt(LocalDateTime.now()), schedule.quietFilter())
        scheduleNext(ctx)
    }
}

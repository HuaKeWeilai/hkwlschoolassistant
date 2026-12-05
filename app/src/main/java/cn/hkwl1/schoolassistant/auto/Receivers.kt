package cn.hkwl1.schoolassistant.auto

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 课表边界闹钟触发：切换到该有的状态，并排下一个 */
class BoundaryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        QuietController.tick(context)
    }
}

/** 开机 / 更新 / 改时间后重排闹钟（否则重启后自动化全失效） */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        QuietController.scheduleNext(context)
        TaskReminder.scheduleAll(context)
    }
}

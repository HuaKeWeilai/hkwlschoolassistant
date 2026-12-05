package cn.hkwl1.schoolassistant.util

import android.content.Context
import cn.hkwl1.schoolassistant.BuildConfig
import cn.hkwl1.schoolassistant.model.ScheduleStore

/**
 * 分享方式（运行时可选，装好后能在设置里随时改）：
 *   0 = 离线分享码 CP1:…，不联网
 *   1 = 短编号 + 短链接，需要服务端（见 server/）
 *
 * 首次安装的默认值来自编译参数 -PshareMode，之后以用户的选择为准。
 */
object SharePref {

    const val OFFLINE = 0
    const val SERVER = 1

    private const val KEY = "shareMode"

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(ScheduleStore.PREFS, Context.MODE_PRIVATE)

    fun defaultMode(): Int =
        if (BuildConfig.SHARE_MODE.equals("server", true)) SERVER else OFFLINE

    fun mode(ctx: Context): Int = sp(ctx).getInt(KEY, defaultMode()).coerceIn(OFFLINE, SERVER)

    fun setMode(ctx: Context, mode: Int) {
        sp(ctx).edit().putInt(KEY, mode.coerceIn(OFFLINE, SERVER)).apply()
    }

    fun isServer(ctx: Context): Boolean = mode(ctx) == SERVER
}

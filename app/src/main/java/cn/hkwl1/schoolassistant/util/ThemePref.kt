package cn.hkwl1.schoolassistant.util

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/**
 * 深浅色模式：0 跟随系统 / 1 浅色 / 2 深色。
 * 只存一个整数，切换时交给 AppCompatDelegate 处理重建。
 */
object ThemePref {

    private const val PREFS = "classpilot"
    private const val KEY = "themeMode"

    const val FOLLOW = 0
    const val LIGHT = 1
    const val DARK = 2

    fun get(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, FOLLOW).coerceIn(0, 2)

    fun set(ctx: Context, mode: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, mode).apply()
    }

    fun nightModeOf(mode: Int): Int = when (mode) {
        LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
        DARK -> AppCompatDelegate.MODE_NIGHT_YES
        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    }

    fun label(mode: Int): String = when (mode) {
        LIGHT -> "浅色"
        DARK -> "深色"
        else -> "跟随系统"
    }

    @Volatile
    private var applied: Int = -1

    /** 已经应用过的模式不再重复设置，避免 onCreate 里反复触发重建 */
    fun apply(ctx: Context) {
        val mode = get(ctx)
        if (applied == mode) return
        applied = mode
        AppCompatDelegate.setDefaultNightMode(nightModeOf(mode))
    }

    fun applyNow(ctx: Context, mode: Int) {
        set(ctx, mode)
        applied = mode
        AppCompatDelegate.setDefaultNightMode(nightModeOf(mode))
    }
}

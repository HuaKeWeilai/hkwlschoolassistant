package cn.hkwl1.schoolassistant.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import cn.hkwl1.schoolassistant.auto.QuietController

object Perms {

    fun notif(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun exact(ctx: Context): Boolean = QuietController.canExactAlarm(ctx)

    fun dnd(ctx: Context): Boolean = QuietController.dndGranted(ctx)

    fun battery(ctx: Context): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }

    fun allGranted(ctx: Context): Boolean = notif(ctx) && exact(ctx) && dnd(ctx) && battery(ctx)
}

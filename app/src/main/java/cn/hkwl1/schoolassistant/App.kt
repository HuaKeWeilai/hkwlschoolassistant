package cn.hkwl1.schoolassistant

import android.app.Application
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * 兜底：崩溃时把堆栈写到 filesDir/last_crash.txt，
 * 下次打开首页会弹出来，方便自己在手机上定位问题（也方便发给别人）。
 */
class App : Application() {

    override fun onCreate() {
        super.onCreate()
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                val text = sw.toString()
                // 两处都写：私有目录给 App 自己读，外部目录方便用文件管理器取
                runCatching { File(filesDir, CRASH_FILE).writeText(text) }
                runCatching {
                    getExternalFilesDir(null)?.let { File(it, CRASH_FILE).writeText(text) }
                }
            }
            prev?.uncaughtException(t, e)
        }
    }

    companion object {
        const val CRASH_FILE = "last_crash.txt"
    }
}

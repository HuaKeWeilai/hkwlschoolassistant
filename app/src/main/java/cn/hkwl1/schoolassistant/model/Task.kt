package cn.hkwl1.schoolassistant.model

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** 一条作业：due 用 "yyyy-MM-dd HH:mm" 存，纯字符串，无需时区折腾 */
data class TaskItem(
    val id: Long = 0L,
    val subject: String = "",
    val content: String = "",
    val due: String = "",
    val done: Boolean = false
)

class TaskStore(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences(ScheduleStore.PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun load(): List<TaskItem> {
        val raw = sp.getString(KEY_TASKS, null) ?: return emptyList()
        return runCatching {
            val type = object : TypeToken<List<TaskItem>>() {}.type
            gson.fromJson<List<TaskItem>>(raw, type) ?: emptyList()
        }.getOrDefault(emptyList())
    }

    fun save(items: List<TaskItem>) {
        sp.edit().putString(KEY_TASKS, gson.toJson(items)).apply()
    }

    fun add(item: TaskItem): TaskItem {
        val withId = if (item.id == 0L) item.copy(id = System.currentTimeMillis()) else item
        save(load() + withId)
        return withId
    }

    fun toggle(id: Long): TaskItem? {
        val items = load()
        val target = items.firstOrNull { it.id == id } ?: return null
        val updated = target.copy(done = !target.done)
        save(items.map { if (it.id == id) updated else it })
        return updated
    }

    fun remove(id: Long) {
        save(load().filterNot { it.id == id })
    }

    fun pending(): List<TaskItem> = load().filter { !it.done }

    companion object {
        private const val KEY_TASKS = "tasks"
    }
}

package cn.hkwl1.schoolassistant.model

import android.content.Context
import com.google.gson.Gson
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.WeekFields
import java.util.Locale

/** 一节的时间段，start/end 用 HH:mm */
data class Period(
    val label: String = "第1节",
    val start: String = "07:50",
    val end: String = "08:35"
)

/** 一条课：day 1=周一…7=周日；period 从 1 开始；week 0=每周 1=单周 2=双周 */
data class Lesson(
    val day: Int = 1,
    val period: Int = 1,
    val name: String = "",
    val week: Int = 0
)

data class Schedule(
    val periods: List<Period> = listOf(
        Period("第1节", "07:50", "08:35"),
        Period("第2节", "08:45", "09:30"),
        Period("第3节", "09:40", "10:25"),
        Period("第4节", "10:35", "11:20"),
        Period("第5节", "14:00", "14:45"),
        Period("第6节", "14:55", "15:40"),
        Period("第7节", "15:50", "16:35"),
        Period("第8节", "16:45", "17:30"),
        Period("晚1", "18:40", "19:25"),
        Period("晚2", "19:35", "20:20")
    ),
    val lessons: List<Lesson> = emptyList(),
    val autoQuiet: Boolean = true,
    val leadSeconds: Int = 60,
    /** 3=完全静音 4=只留闹钟 2=允许优先联系（见 NotificationManager.INTERRUPTION_FILTER_*） */
    val quietMode: Int = 3
) {

    fun periodAt(t: LocalTime): Period? = periods.firstOrNull {
        val st = runCatching { LocalTime.parse(it.start) }.getOrNull() ?: return@firstOrNull false
        val en = runCatching { LocalTime.parse(it.end) }.getOrNull() ?: return@firstOrNull false
        !t.isBefore(st) && t.isBefore(en)
    }

    fun periodIndexAt(t: LocalTime): Int = periods.indexOfFirst {
        val st = runCatching { LocalTime.parse(it.start) }.getOrNull() ?: return@indexOfFirst false
        val en = runCatching { LocalTime.parse(it.end) }.getOrNull() ?: return@indexOfFirst false
        !t.isBefore(st) && t.isBefore(en)
    }

    fun nextPeriod(t: LocalTime): Period? = periods.firstOrNull {
        val st = runCatching { LocalTime.parse(it.start) }.getOrNull() ?: return@firstOrNull false
        st.isAfter(t)
    }

    /** 0 表示旧数据没存过，兜底成完全静音 */
    fun quietFilter(): Int = if (quietMode == 0) 3 else quietMode

    fun isOddWeek(date: LocalDate): Boolean =
        date.get(WeekFields.of(Locale.CHINA).weekOfWeekBasedYear()) % 2 == 1

    fun lessonOf(date: LocalDate, periodIndex1Based: Int): Lesson? {
        val dow = date.dayOfWeek.value
        val odd = isOddWeek(date)
        return lessons.firstOrNull {
            it.day == dow && it.period == periodIndex1Based &&
                (it.week == 0 || (it.week == 1 && odd) || (it.week == 2 && !odd))
        }
    }

    fun lessonsOf(date: LocalDate): List<Lesson> {
        val dow = date.dayOfWeek.value
        val odd = isOddWeek(date)
        return lessons.filter {
            it.day == dow && (it.week == 0 || (it.week == 1 && odd) || (it.week == 2 && !odd))
        }
    }

    fun sameCourse(a: Lesson, b: Lesson): Boolean = a.copy(week = 0) == b.copy(week = 0)

    /** 只有当天确实有课，才按节次静音（周末/放假不误伤） */
    fun isQuietAt(now: LocalDateTime): Boolean {
        if (lessonsOf(now.toLocalDate()).isEmpty()) return false
        return periodIndexAt(now.toLocalTime()) >= 0
    }

    fun nextBoundary(from: LocalDateTime): LocalDateTime? {
        var best: LocalDateTime? = null
        for (d in 0..8) {
            val date = from.toLocalDate().plusDays(d.toLong())
            for (p in periods) {
                val st = runCatching { LocalDateTime.of(date, LocalTime.parse(p.start)) }.getOrNull()
                val en = runCatching { LocalDateTime.of(date, LocalTime.parse(p.end)) }.getOrNull()
                val stLead = st?.minusSeconds(leadSeconds.toLong())
                if (stLead != null && stLead.isAfter(from)) {
                    if (best == null || stLead.isBefore(best)) best = stLead
                }
                if (en != null && en.isAfter(from)) {
                    if (best == null || en.isBefore(best)) best = en
                }
            }
        }
        return best
    }

    companion object {
        val WEEK_NAMES = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
    }
}

class ScheduleStore(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun load(): Schedule {
        val raw = sp.getString(KEY_SCHEDULE, null)
        if (raw.isNullOrBlank()) return Schedule()
        return runCatching { gson.fromJson(raw, Schedule::class.java) }.getOrNull() ?: Schedule()
    }

    fun save(schedule: Schedule) {
        sp.edit().putString(KEY_SCHEDULE, gson.toJson(schedule)).apply()
    }

    fun setLessonByDay(day: Int, periodIndex1Based: Int, name: String, week: Int) {
        val s = load()
        val filtered = s.lessons.filterNot { it.day == day && it.period == periodIndex1Based && it.week == week }
        val added = if (name.isBlank()) filtered else filtered + Lesson(day, periodIndex1Based, name.trim(), week)
        save(s.copy(lessons = added))
    }

    fun importJson(json: String): Boolean = runCatching {
        val parsed = gson.fromJson(json, Schedule::class.java)
        if (parsed == null) {
            false
        } else {
            save(parsed)
            true
        }
    }.getOrDefault(false)

    fun dayOfWeekLabel(day: Int): String = Schedule.WEEK_NAMES[(day - 1).coerceIn(0, 6)]

    companion object {
        const val PREFS = "classpilot"
        private const val KEY_SCHEDULE = "schedule"
    }
}

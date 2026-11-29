package cn.hkwl.classpilot

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import cn.hkwl.classpilot.auto.QuietController
import cn.hkwl.classpilot.auto.TaskReminder
import cn.hkwl.classpilot.model.Period
import cn.hkwl.classpilot.model.Schedule
import cn.hkwl.classpilot.model.ScheduleStore
import cn.hkwl.classpilot.model.TaskItem
import cn.hkwl.classpilot.model.TaskStore
import cn.hkwl.classpilot.util.Perms
import cn.hkwl.classpilot.util.Qr
import cn.hkwl.classpilot.util.ThemePref
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.gson.Gson
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * HKWL 校园助手 · 1.1.0
 * 四页：今日 / 课表 / 作业 / 设置。全部代码绘制界面，无 XML 布局、无联网。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private lateinit var body: LinearLayout
    private lateinit var scroll: ScrollView

    private var tab = 0

    private val HM = java.time.format.DateTimeFormatter.ofPattern("HH:mm")

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            if (tab == 0 && scroll.scrollY < 80) renderBody()
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemePref.apply(this)
        super.onCreate(savedInstanceState)
        store = ScheduleStore(this)
        setContentView(buildRoot())
        renderBody()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Perms.notif(this)) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 200)
        }
        QuietController.scheduleNext(this)
        TaskReminder.ensureChannel(this)
        TaskReminder.scheduleAll(this)
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        renderBody()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        rebuild()
    }

    // ------------------------------------------------------------------ 骨架

    private fun rebuild() {
        setContentView(buildRoot())
        renderBody()
    }

    private fun buildRoot(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(c(R.color.cp_bg))
            setPadding(dp(18), dp(8), dp(18), 0)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(14))
        }
        val titleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleBox.addView(tv("HKWL 校园助手", 21f, c(R.color.cp_text_primary), true))
        titleBox.addView(
            tv("课表驱动 · 上课自动静音", 11f, c(R.color.cp_text_muted)).apply { setPadding(0, dp(2), 0, 0) }
        )
        header.addView(titleBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(statusPill())
        root.addView(header)

        root.addView(buildTabs())

        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, dp(30))
        }
        scroll = ScrollView(this).apply { isFillViewport = false }
        scroll.addView(body)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        return root
    }

    private fun statusPill(): TextView {
        val s = store.load()
        val now = LocalDateTime.now()
        val on = s.autoQuiet && QuietController.dndGranted(this) && s.isQuietAt(now)
        return tv(
            if (on) "静音中" else "待命",
            11f,
            if (on) c(R.color.cp_accent_text) else c(R.color.cp_text_secondary),
            true
        ).apply {
            background = round(if (on) R.color.cp_accent_soft else R.color.cp_surface_alt, 11)
            setPadding(dp(11), dp(5), dp(11), dp(5))
        }
    }

    private fun buildTabs(): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = round(R.color.cp_surface_alt, 15)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val names = arrayOf("今日", "课表", "作业", "设置")
        for (i in names.indices) {
            val sel = i == tab
            val item = tv(
                names[i],
                13f,
                if (sel) c(R.color.cp_accent_text) else c(R.color.cp_text_secondary),
                sel
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(10))
                if (sel) background = round(R.color.cp_surface, 11)
                setOnClickListener {
                    if (tab != i) {
                        tab = i
                        rebuild()
                    }
                }
            }
            wrap.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        return wrap
    }

    private fun renderBody() {
        if (!::body.isInitialized) return
        body.removeAllViews()
        when (tab) {
            0 -> renderToday()
            1 -> renderTable()
            2 -> renderTasks()
            else -> renderSettings()
        }
    }

    // ------------------------------------------------------------------ 今日

    private fun renderToday() {
        val s = store.load()
        val now = LocalDateTime.now()
        val date = now.toLocalDate()
        val idx = s.periodIndexAt(now.toLocalTime())
        val lessons = s.lessonsOf(date)

        body.addView(
            tv(
                "${date.monthValue}月${date.dayOfMonth}日 · ${Schedule.WEEK_NAMES[date.dayOfWeek.value - 1]} · " +
                    if (s.isOddWeek(date)) "单周" else "双周",
                12f,
                c(R.color.cp_text_muted)
            )
        )

        body.addView(heroCard(s, now), lpMatch(10))

        val stats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        stats.addView(statCard("${lessons.size}", "今日课程", false), weightLp(0))
        stats.addView(statCard("${TaskStore(this).pending().size}", "待办作业", false), weightLp(8))
        val quietOn = s.autoQuiet && QuietController.dndGranted(this)
        stats.addView(statCard(if (quietOn) "开" else "关", "自动静音", quietOn), weightLp(8))
        body.addView(stats, lpMatch(12))

        section("今日课程")
        if (s.periods.isEmpty()) {
            body.addView(emptyBox("还没有节次，去设置页加一节"), lpMatch(6))
            return
        }
        for (i in s.periods.indices) {
            val p = s.periods[i]
            val lesson = s.lessonOf(date, i + 1)
            body.addView(lessonRow(p, lesson?.name ?: "", i == idx), lpMatch(8))
        }
    }

    private fun heroCard(s: Schedule, now: LocalDateTime): View {
        val date = now.toLocalDate()
        val idx = s.periodIndexAt(now.toLocalTime())
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = gradient(c(R.color.cp_hero_start), c(R.color.cp_hero_end), 22)
            setPadding(dp(20), dp(18), dp(20), dp(18))
        }

        if (idx >= 0) {
            val p = s.periods[idx]
            val lesson = s.lessonOf(date, idx + 1)
            card.addView(heroPill("正在上课"))
            card.addView(heroTitle(lesson?.name?.ifBlank { "自习" } ?: "自习"))
            card.addView(heroSub("${p.start} – ${p.end} · ${p.label}"))
            progressInto(card, p, now, date)
            val left = runCatching {
                Duration.between(now, LocalDateTime.of(date, LocalTime.parse(p.end))).toMinutes()
            }.getOrDefault(0L)
            card.addView(heroFoot("还剩 ${left.coerceAtLeast(0)} 分钟下课"))
            return card
        }

        val lessons = s.lessonsOf(date)
        val np = s.nextPeriod(now.toLocalTime())
        if (lessons.isNotEmpty() && np != null) {
            val npIdx = s.periods.indexOf(np) + 1
            val lesson = s.lessonOf(date, npIdx)
            card.addView(heroPill("下一节"))
            card.addView(heroTitle(lesson?.name?.ifBlank { "空闲" } ?: "空闲"))
            card.addView(heroSub("${np.start} 开始 · ${np.label}"))
            val left = runCatching {
                Duration.between(now, LocalDateTime.of(date, LocalTime.parse(np.start))).toMinutes()
            }.getOrDefault(0L)
            card.addView(heroFoot("还有 ${left.coerceAtLeast(0)} 分钟"))
            return card
        }

        if (lessons.isEmpty()) {
            card.addView(heroPill("今日无课"))
            card.addView(heroTitle("轻松一天"))
            card.addView(heroSub("今天没有排课，顺手看一眼作业页"))
            card.addView(heroFoot("静音不会误触发"))
            return card
        }

        card.addView(heroPill("今日已结束"))
        card.addView(heroTitle("课都上完了"))
        card.addView(heroSub("${lessons.size} 节课结束，系统静音已还原"))
        card.addView(heroFoot("明天见"))
        return card
    }

    private fun heroPill(text: String): TextView =
        tv(text, 11f, Color.WHITE, true).apply {
            background = roundColor(Color.argb(52, 255, 255, 255), 9)
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }

    private fun heroTitle(text: String): TextView =
        tv(text, 27f, Color.WHITE, true).apply { setPadding(0, dp(12), 0, 0) }

    private fun heroSub(text: String): TextView =
        tv(text, 12f, Color.argb(190, 255, 255, 255)).apply { setPadding(0, dp(5), 0, 0) }

    private fun heroFoot(text: String): TextView =
        tv(text, 12f, Color.argb(220, 255, 255, 255), true).apply { setPadding(0, dp(10), 0, 0) }

    private fun progressInto(card: LinearLayout, p: Period, now: LocalDateTime, date: LocalDate) {
        val start = runCatching { LocalDateTime.of(date, LocalTime.parse(p.start)) }.getOrNull() ?: return
        val end = runCatching { LocalDateTime.of(date, LocalTime.parse(p.end)) }.getOrNull() ?: return
        val total = Duration.between(start, end).toMillis().coerceAtLeast(1L)
        val done = Duration.between(start, now).toMillis().coerceIn(0L, total)
        val pct = ((done * 100) / total).toInt()

        val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = pct
            progressTintList = ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = ColorStateList.valueOf(Color.argb(56, 255, 255, 255))
        }
        card.addView(
            pb,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4))
                .apply { topMargin = dp(14) }
        )
    }

    private fun statCard(value: String, label: String, accent: Boolean): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(R.color.cp_surface, 16)
            setPadding(dp(14), dp(13), dp(14), dp(13))
        }
        box.addView(
            tv(value, 19f, c(if (accent) R.color.cp_accent_text else R.color.cp_text_primary), true)
        )
        box.addView(tv(label, 11f, c(R.color.cp_text_muted)).apply { setPadding(0, dp(3), 0, 0) })
        return box
    }

    private fun lessonRow(p: Period, name: String, current: Boolean): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = round(if (current) R.color.cp_accent_soft else R.color.cp_surface, 15)
            setPadding(dp(14), dp(13), dp(14), dp(13))
        }
        if (current) {
            row.addView(
                View(this).apply { setBackgroundColor(c(R.color.cp_accent)) },
                LinearLayout.LayoutParams(dp(3), dp(18)).apply { rightMargin = dp(10) }
            )
        }
        row.addView(tv("${p.start}–${p.end}", 11f, c(R.color.cp_text_muted)).apply { width = dp(92) })
        row.addView(
            tv(
                name.ifBlank { "未排课" },
                15f,
                when {
                    current -> c(R.color.cp_accent_text)
                    name.isBlank() -> c(R.color.cp_text_muted)
                    else -> c(R.color.cp_text_primary)
                },
                current
            ),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (current) {
            row.addView(
                tv("进行中", 10f, c(R.color.cp_accent_text), true).apply {
                    background = round(R.color.cp_surface, 8)
                    setPadding(dp(8), dp(3), dp(8), dp(3))
                }
            )
        }
        return row
    }

    // ------------------------------------------------------------------ 课表

    private fun renderTable() {
        val s = store.load()
        body.addView(tv("点任意一节修改，内容留空即删除", 12f, c(R.color.cp_text_muted)))

        for (day in 1..7) {
            val count = s.lessons.count { it.day == day && it.week == 0 }
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(
                tv(Schedule.WEEK_NAMES[day - 1], 14f, c(R.color.cp_text_primary), true),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            head.addView(tv("$count 节", 11f, c(R.color.cp_text_muted)))
            body.addView(head, lpMatch(18))

            for (i in s.periods.indices) {
                val p = s.periods[i]
                val lesson = s.lessons.firstOrNull { it.day == day && it.period == i + 1 && it.week == 0 }
                body.addView(tableRow(p, lesson?.name ?: "", day, i + 1), lpMatch(6))
            }
        }
    }

    private fun tableRow(p: Period, name: String, day: Int, periodIndex: Int): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = round(R.color.cp_surface, 15)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setOnClickListener { editLesson(day, periodIndex) }
        }
        row.addView(tv("${p.label}  ${p.start}", 11f, c(R.color.cp_text_muted)).apply { width = dp(106) })
        row.addView(
            tv(
                name.ifBlank { "＋ 添加" },
                14f,
                if (name.isBlank()) c(R.color.cp_text_muted) else c(R.color.cp_text_primary)
            ),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(tv("›", 15f, c(R.color.cp_text_muted)))
        return row
    }

    private fun editLesson(day: Int, periodIndex: Int) {
        val s = store.load()
        val existing = s.lessons.firstOrNull { it.day == day && it.period == periodIndex && it.week == 0 }
        val input = EditText(this).apply {
            setText(existing?.name ?: "")
            hint = "如：数学"
            setSingleLine()
        }
        AlertDialog.Builder(this)
            .setTitle("${Schedule.WEEK_NAMES[day - 1]} · 第 $periodIndex 节")
            .setView(input)
            .setPositiveButton("保存") { _, _ ->
                store.setLessonByDay(day, periodIndex, input.text.toString(), 0)
                QuietController.scheduleNext(this)
                rebuild()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ------------------------------------------------------------------ 作业

    private fun renderTasks() {
        val taskStore = TaskStore(this)
        val items = taskStore.load().sortedWith(compareBy({ it.done }, { it.due }))
        val pending = items.count { !it.done }
        val expired = items.count { !it.done && isExpired(it) }

        body.addView(
            tv(
                "未完成 $pending 项" + if (expired > 0) " · 已过期 $expired 项" else "",
                16f,
                c(R.color.cp_text_primary),
                true
            )
        )

        if (items.isEmpty()) {
            body.addView(emptyBox("还没有作业。点下面按钮记一条，截止前会提醒你"), lpMatch(10))
        }

        for (t in items) {
            body.addView(taskCard(t, taskStore), lpMatch(8))
        }

        body.addView(
            primaryButton("＋ 添加作业") { addTaskDialog() },
            lpMatch(18)
        )
    }

    private fun taskCard(t: TaskItem, taskStore: TaskStore): View {
        val overdue = !t.done && isExpired(t)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = round(R.color.cp_surface, 16)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setOnClickListener {
                val updated = taskStore.toggle(t.id)
                if (updated != null) TaskReminder.schedule(this@MainActivity, updated)
                renderBody()
            }
            setOnLongClickListener {
                confirmDeleteTask(t)
                true
            }
        }

        val mark = tv(if (t.done) "✓" else "", 13f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = if (t.done) {
                roundColor(c(R.color.cp_success), 30)
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(2), c(R.color.cp_accent))
                }
            }
        }
        card.addView(
            mark,
            LinearLayout.LayoutParams(dp(24), dp(24)).apply {
                rightMargin = dp(12)
                gravity = Gravity.CENTER_VERTICAL
            }
        )

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            tv(
                t.subject.ifBlank { "作业" },
                15f,
                if (t.done) c(R.color.cp_text_muted) else c(R.color.cp_text_primary),
                true
            ),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        top.addView(taskPill(t, overdue))
        col.addView(top)

        if (t.content.isNotBlank()) {
            col.addView(
                tv(t.content, 12f, c(R.color.cp_text_secondary)).apply { setPadding(0, dp(4), 0, 0) }
            )
        }
        col.addView(
            tv("截止 ${t.due}", 11f, c(R.color.cp_text_muted)).apply { setPadding(0, dp(5), 0, 0) }
        )
        card.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return card
    }

    private fun taskPill(t: TaskItem, overdue: Boolean): TextView {
        val text = when {
            t.done -> "已完成"
            overdue -> "已过期"
            else -> "剩 " + remainText(t)
        }
        val fg = when {
            t.done -> c(R.color.cp_text_muted)
            overdue -> c(R.color.cp_danger)
            else -> c(R.color.cp_accent_text)
        }
        return tv(text, 10f, fg, true).apply {
            background = round(R.color.cp_surface_alt, 8)
            setPadding(dp(8), dp(3), dp(8), dp(3))
        }
    }

    private fun isExpired(t: TaskItem): Boolean {
        val due = TaskReminder.dueOf(t) ?: return false
        return due.isBefore(LocalDateTime.now())
    }

    private fun remainText(t: TaskItem): String {
        val due = TaskReminder.dueOf(t) ?: return "—"
        val mins = Duration.between(LocalDateTime.now(), due).toMinutes()
        return when {
            mins >= 1440 -> "${mins / 1440} 天"
            mins >= 60 -> "${mins / 60} 小时"
            else -> "$mins 分钟"
        }
    }

    private fun addTaskDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val subject = EditText(this).apply { hint = "科目，如 数学" }
        val content = EditText(this).apply { hint = "内容，如 练习册 P32-35" }
        box.addView(subject)
        box.addView(content)

        var due = LocalDateTime.now().plusDays(1).withHour(20).withMinute(0).withSecond(0).withNano(0)
        val dueView = tv("截止：${due.format(TaskReminder.FMT)}（点这里改）", 13f, c(R.color.cp_accent_text)).apply {
            setPadding(0, dp(12), 0, dp(4))
        }
        dueView.setOnClickListener {
            pickDateTime(due) { picked ->
                due = picked
                dueView.text = "截止：${picked.format(TaskReminder.FMT)}"
            }
        }
        box.addView(dueView)

        AlertDialog.Builder(this)
            .setTitle("新作业")
            .setView(box)
            .setPositiveButton("保存") { _, _ ->
                val sub = subject.text.toString().trim()
                val desc = content.text.toString().trim()
                if (sub.isBlank() && desc.isBlank()) return@setPositiveButton
                val item = TaskStore(this).add(
                    TaskItem(
                        subject = sub.ifBlank { "作业" },
                        content = desc,
                        due = due.format(TaskReminder.FMT)
                    )
                )
                TaskReminder.schedule(this, item)
                renderBody()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun pickDateTime(init: LocalDateTime, onPick: (LocalDateTime) -> Unit) {
        DatePickerDialog(
            this,
            { _, year, month, day ->
                val date = LocalDate.of(year, month + 1, day)
                TimePickerDialog(
                    this,
                    { _, hour, minute -> onPick(LocalDateTime.of(date, LocalTime.of(hour, minute))) },
                    init.hour,
                    init.minute,
                    true
                ).show()
            },
            init.year,
            init.monthValue - 1,
            init.dayOfMonth
        ).show()
    }

    private fun confirmDeleteTask(t: TaskItem) {
        AlertDialog.Builder(this)
            .setMessage("删除「${t.subject.ifBlank { "作业" }}」？")
            .setPositiveButton("删除") { _, _ ->
                TaskStore(this).remove(t.id)
                renderBody()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ------------------------------------------------------------------ 设置

    private fun renderSettings() {
        val s = store.load()

        section("外观")
        body.addView(
            settingsCard(
                listOf(
                    SettingRow("深浅模式", ThemePref.label(ThemePref.get(this))) { pickTheme() }
                )
            ),
            lpMatch(8)
        )

        section("权限 · 四项缺一不可")
        body.addView(
            settingsCard(
                listOf(
                    SettingRow("通知权限", if (Perms.notif(this)) "已开启" else "去开启") { requestNotif() },
                    SettingRow("精确闹钟", if (Perms.exact(this)) "已开启" else "去开启") {
                        QuietController.requestExactAlarm(this)
                    },
                    SettingRow("勿扰访问", if (Perms.dnd(this)) "已开启" else "去开启") {
                        QuietController.openDndSettings(this)
                    },
                    SettingRow("电池不受限", if (Perms.battery(this)) "已开启" else "去开启") { requestBattery() }
                )
            ),
            lpMatch(8)
        )

        section("自动化")
        body.addView(
            switchCard(
                "上课自动静音",
                "按课表进入 / 退出系统勿扰",
                s.autoQuiet
            ) { checked ->
                store.save(store.load().copy(autoQuiet = checked))
                QuietController.scheduleNext(this)
                Toast.makeText(
                    this,
                    if (checked) "已开启，将按课表自动切换" else "已关闭自动化",
                    Toast.LENGTH_SHORT
                ).show()
                rebuild()
            },
            lpMatch(8)
        )

        section("静音参数")
        body.addView(
            settingsCard(
                listOf(
                    SettingRow("提前多久静音", "提前 ${s.leadSeconds} 秒") { pickLeadSeconds() },
                    SettingRow("静音级别", modeLabel(s.quietFilter())) { pickQuietMode() },
                    SettingRow("作业提醒提前", "${TaskReminder.leadMinutes(this)} 分钟") { pickTaskLead() }
                )
            ),
            lpMatch(8)
        )

        section("节次时间")
        val periodRows = s.periods.mapIndexed { i, p ->
            SettingRow(p.label, "${p.start} - ${p.end}") { editPeriod(i) }
        }
        body.addView(settingsCard(periodRows), lpMatch(8))

        section("课表")
        body.addView(
            settingsCard(
                listOf(
                    SettingRow("导出分享码", "生成二维码") { showQr() },
                    SettingRow("导入课表", "粘贴分享码") { importDialog() },
                    SettingRow("恢复默认节次", "课程保留") {
                        AlertDialog.Builder(this)
                            .setMessage("节次时间恢复为默认，已填的课程会保留。")
                            .setPositiveButton("确定") { _, _ ->
                                val cur = store.load()
                                store.save(cur.copy(periods = Schedule().periods))
                                QuietController.scheduleNext(this)
                                rebuild()
                            }
                            .setNegativeButton("取消", null)
                            .show()
                    }
                )
            ),
            lpMatch(8)
        )

        body.addView(
            tv("HKWL 校园助手 1.1.0 · 纯本地运行，不联网", 11f, c(R.color.cp_text_muted)).apply {
                gravity = Gravity.CENTER
            },
            lpMatch(26)
        )
    }

    private fun pickTheme() {
        val old = ThemePref.get(this)
        pickChoice(
            "深浅模式",
            listOf("跟随系统" to ThemePref.FOLLOW, "浅色" to ThemePref.LIGHT, "深色" to ThemePref.DARK),
            old
        ) { v ->
            ThemePref.applyNow(this, v)
            if (v == old) rebuild()
        }
    }

    private fun modeLabel(mode: Int): String = when (mode) {
        2 -> "允许优先联系"
        4 -> "只留闹钟"
        else -> "完全静音"
    }

    private fun pickChoice(
        title: String,
        options: List<Pair<String, Int>>,
        current: Int,
        onPick: (Int) -> Unit
    ) {
        val labels: Array<CharSequence> = options.map { it.first as CharSequence }.toTypedArray()
        val index = options.indexOfFirst { it.second == current }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(labels, index) { dialog, which ->
                val v = options[which].second
                dialog.dismiss()
                onPick(v)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun pickLeadSeconds() {
        pickChoice(
            "上课前多久进入静音",
            listOf("准点（0 秒）" to 0, "提前 30 秒" to 30, "提前 1 分钟" to 60, "提前 2 分钟" to 120),
            store.load().leadSeconds
        ) { v ->
            store.save(store.load().copy(leadSeconds = v))
            QuietController.scheduleNext(this)
            rebuild()
        }
    }

    private fun pickQuietMode() {
        pickChoice(
            "静音级别",
            listOf(
                "完全静音（闹钟也不响）" to 3,
                "只留闹钟" to 4,
                "允许优先联系（家人电话能响）" to 2
            ),
            store.load().quietFilter()
        ) { v ->
            store.save(store.load().copy(quietMode = v))
            rebuild()
        }
    }

    private fun pickTaskLead() {
        pickChoice(
            "作业提前多久提醒",
            listOf("不提醒" to 0, "提前 5 分钟" to 5, "提前 10 分钟" to 10, "提前 30 分钟" to 30, "提前 1 小时" to 60),
            TaskReminder.leadMinutes(this).toInt()
        ) { v ->
            TaskReminder.setLeadMinutes(this, v)
            TaskReminder.scheduleAll(this)
            rebuild()
        }
    }

    private fun editPeriod(index: Int) {
        val s = store.load()
        val p = s.periods[index]
        val start = runCatching { LocalTime.parse(p.start) }.getOrDefault(LocalTime.of(8, 0))
        val end = runCatching { LocalTime.parse(p.end) }.getOrDefault(LocalTime.of(8, 45))

        TimePickerDialog(this, { _, h1, m1 ->
            val newStart = LocalTime.of(h1, m1)
            TimePickerDialog(this, { _, h2, m2 ->
                val newEnd = LocalTime.of(h2, m2)
                if (newEnd.isAfter(newStart)) {
                    val periods = s.periods.toMutableList()
                    periods[index] = p.copy(start = newStart.format(HM), end = newEnd.format(HM))
                    store.save(s.copy(periods = periods))
                    QuietController.scheduleNext(this)
                    rebuild()
                } else {
                    Toast.makeText(this, "结束要晚于开始", Toast.LENGTH_SHORT).show()
                }
            }, end.hour, end.minute, true).show()
        }, start.hour, start.minute, true).show()
    }

    private fun requestNotif() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, "该版本无需单独授权通知", Toast.LENGTH_SHORT).show()
            return
        }
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "通知权限已开启", Toast.LENGTH_SHORT).show()
            return
        }
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 200)
    }

    private fun requestBattery() {
        val i = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:$packageName")
        )
        runCatching { startActivity(i) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }

    private fun showQr() {
        val code = Qr.pack(Gson().toJson(store.load()))
        val bmp = Qr.bitmap(code, 720)
        val iv = ImageView(this).apply {
            setImageBitmap(bmp)
            adjustViewBounds = true
        }
        AlertDialog.Builder(this)
            .setTitle("课表分享码")
            .setMessage("同学装同款后扫码导入，也可复制文本发群里。纯本地，不经过服务器。")
            .setView(iv)
            .setNeutralButton("复制文本") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("HKWL Campus", code))
                Toast.makeText(this, "已复制", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("关闭", null)
            .show()
    }

    private fun importDialog() {
        val input = EditText(this).apply {
            hint = "粘贴 CP1: 开头的分享码"
            minLines = 3
        }
        AlertDialog.Builder(this)
            .setTitle("导入课表")
            .setView(input)
            .setPositiveButton("导入") { _, _ ->
                val raw = input.text.toString()
                val json = Qr.unpack(raw) ?: raw
                if (store.importJson(json)) {
                    QuietController.scheduleNext(this)
                    rebuild()
                    Toast.makeText(this, "导入成功", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "分享码无效", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ------------------------------------------------------------------ 组件

    private data class SettingRow(
        val title: String,
        val value: String = "",
        val action: () -> Unit
    )

    private fun settingsCard(rows: List<SettingRow>): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(R.color.cp_surface, 18)
            setPadding(dp(2), dp(4), dp(2), dp(4))
        }
        rows.forEachIndexed { i, r ->
            if (i > 0) card.addView(divider())
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
                setOnClickListener { r.action() }
            }
            row.addView(
                tv(r.title, 14f, c(R.color.cp_text_primary)),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            if (r.value.isNotBlank()) {
                row.addView(tv(r.value, 12f, c(R.color.cp_accent_text)))
                row.addView(tv("  ›", 13f, c(R.color.cp_text_muted)))
            }
            card.addView(row)
        }
        return card
    }

    private fun switchCard(
        title: String,
        sub: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = round(R.color.cp_surface, 18)
            setPadding(dp(16), dp(12), dp(10), dp(12))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tv(title, 14f, c(R.color.cp_text_primary)))
        col.addView(tv(sub, 11f, c(R.color.cp_text_muted)).apply { setPadding(0, dp(3), 0, 0) })
        card.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val sw = SwitchMaterial(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }
        card.addView(sw)
        return card
    }

    private fun divider(): View = View(this).apply {
        setBackgroundColor(c(R.color.cp_divider))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
            .apply { leftMargin = dp(16); rightMargin = dp(16) }
    }

    private fun emptyBox(text: String): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = round(R.color.cp_surface, 18)
            setPadding(dp(20), dp(34), dp(20), dp(34))
        }
        box.addView(tv("◌", 22f, c(R.color.cp_accent), false))
        box.addView(
            tv(text, 12f, c(R.color.cp_text_muted)).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, 0)
            }
        )
        return box
    }

    private fun section(text: String) {
        body.addView(
            tv(text, 12f, c(R.color.cp_text_muted), true).apply { letterSpacing = 0.06f },
            lpMatch(20)
        )
    }

    private fun primaryButton(text: String, action: () -> Unit): View =
        tv(text, 15f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = roundColor(c(R.color.cp_accent), 15)
            setPadding(0, dp(14), 0, dp(14))
            setOnClickListener { action() }
        }

    private fun tv(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.create(typeface, Typeface.BOLD)
            includeFontPadding = false
        }

    private fun c(id: Int): Int = ContextCompat.getColor(this, id)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun round(colorId: Int, radius: Int): GradientDrawable =
        roundColor(c(colorId), radius)

    private fun roundColor(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun gradient(start: Int, end: Int, radius: Int): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(start, end)).apply {
            cornerRadius = dp(radius).toFloat()
        }

    private fun lpMatch(top: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(top) }

    private fun weightLp(left: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(left)
        }
}

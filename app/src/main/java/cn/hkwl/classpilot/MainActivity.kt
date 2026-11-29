package cn.hkwl.classpilot

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import cn.hkwl.classpilot.auto.QuietController
import cn.hkwl.classpilot.auto.TaskReminder
import cn.hkwl.classpilot.model.Schedule
import cn.hkwl.classpilot.model.ScheduleStore
import cn.hkwl.classpilot.model.TaskItem
import cn.hkwl.classpilot.model.TaskStore
import cn.hkwl.classpilot.util.Perms
import cn.hkwl.classpilot.util.Qr
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.gson.Gson
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class MainActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private lateinit var body: LinearLayout
    private var tab = 0

    private val HM = java.time.format.DateTimeFormatter.ofPattern("HH:mm")

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            if (tab == 0) renderBody()
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = ScheduleStore(this)
        buildUi()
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
        renderBody()
    }

    // ---------------- UI 骨架 ----------------

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(22), dp(16), dp(10))
        }

        root.addView(textView("ClassPilot 课铃", 22f, "#12408C", true))
        root.addView(textView("课表驱动手机 · 上课自动静音", 13f, "#888888"))

        val tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(6))
        }
        val names = arrayOf("今日", "课表", "作业", "设置")
        for (i in names.indices) {
            val b = Button(this).apply {
                text = names[i]
                textSize = 14f
                setOnClickListener {
                    tab = i
                    renderBody()
                }
            }
            tabBar.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(tabBar)

        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(20))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = false
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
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

    // ---------------- 今日 ----------------

    private fun renderToday() {
        val s = store.load()
        val now = LocalDateTime.now()
        val date = now.toLocalDate()

        addText("${date.monthValue} 月 ${date.dayOfMonth} 日 · ${Schedule.WEEK_NAMES[date.dayOfWeek.value - 1]} · " +
            if (s.isOddWeek(date)) "单周" else "双周", 13f, "#888888")

        val idx = s.periodIndexAt(now.toLocalTime())
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded("#E8F3FF", 14)
        }

        if (idx >= 0) {
            val p = s.periods[idx]
            val lesson = s.lessonOf(date, idx + 1)
            val mins = runCatching {
                Duration.between(now, LocalDateTime.of(date, LocalTime.parse(p.end))).toMinutes()
            }.getOrDefault(0L)
            card.addText("正在上 · ${p.label}", 13f, "#3BA5F5")
            card.addText(lesson?.name?.ifBlank { "未命名" } ?: "自习", 24f, "#12408C", true)
            card.addText("还有 $mins 分钟下课（${p.end}）", 13f, "#666666")
        } else {
            val np = s.nextPeriod(now.toLocalTime())
            if (np != null) {
                val npIdx = s.periods.indexOf(np) + 1
                val lesson = s.lessonOf(date, npIdx)
                val mins = runCatching {
                    Duration.between(now, LocalDateTime.of(date, LocalTime.parse(np.start))).toMinutes()
                }.getOrDefault(0L)
                card.addText("下一节 · ${np.label}", 13f, "#3BA5F5")
                card.addText(lesson?.name?.ifBlank { "未命名" } ?: "空闲", 24f, "#12408C", true)
                card.addText("还有 $mins 分钟上课（${np.start} 开始）", 13f, "#666666")
            } else {
                card.addText("今天的课都上完了", 20f, "#12408C", true)
                card.addText("明天见，记得到设置页备份课表", 13f, "#666666")
            }
        }
        body.addView(
            card,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) }
        )

        addText("今日课程", 15f, "#12408C", true)

        for (i in s.periods.indices) {
            val p = s.periods[i]
            val lesson = s.lessonOf(date, i + 1)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = rounded(if (i == idx) "#E8F3FF" else "#F8FAFC", 10)
            }
            val time = textView("${p.start}-${p.end}", 12f, "#999999")
            time.width = dp(110)
            row.addView(time)
            row.addView(
                textView(lesson?.name?.ifBlank { "—" } ?: "—", 14f, if (i == idx) "#12408C" else "#333333")
            )
            body.addView(
                row,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(6) }
            )
        }
    }

    // ---------------- 课表 ----------------

    private fun renderTable() {
        val s = store.load()
        for (day in 1..7) {
            addText(Schedule.WEEK_NAMES[day - 1], 16f, "#12408C", true)
            for (i in s.periods.indices) {
                val p = s.periods[i]
                val lesson = s.lessons.firstOrNull { it.day == day && it.period == i + 1 && it.week == 0 }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(dp(12), dp(9), dp(12), dp(9))
                    background = rounded("#F8FAFC", 10)
                    setOnClickListener { editLesson(day, i + 1) }
                }
                val time = textView("${p.label}  ${p.start}", 12f, "#999999")
                time.width = dp(120)
                row.addView(time)
                row.addView(textView(lesson?.name?.ifBlank { "＋ 添加" } ?: "＋ 添加", 14f, "#333333"))
                body.addView(
                    row,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { topMargin = dp(4) }
                )
            }
        }
        addText("点任意一行可修改，内容清空即为删除", 12f, "#999999")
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
                renderBody()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------------- 作业 ----------------

    private fun renderTasks() {
        val taskStore = TaskStore(this)
        val items = taskStore.load().sortedWith(compareBy({ it.done }, { it.due }))
        val pendingCount = items.count { !it.done }
        val expiredCount = items.count { !it.done && isExpired(it) }

        val extra = if (expiredCount > 0) " · 已过期 $expiredCount 项" else ""
        addText("未完成 $pendingCount 项$extra", 16f, "#12408C", true)

        if (items.isEmpty()) {
            addText("还没有作业。点下面「＋ 添加作业」记一条，截止前 30 分钟会提醒你。", 13f, "#999999")
        }

        for (t in items) {
            val overdue = !t.done && isExpired(t)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = rounded(
                    when {
                        t.done -> "#F2F4F7"
                        overdue -> "#FFF1F0"
                        else -> "#F8FAFC"
                    }, 10
                )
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

            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            head.addView(
                textView(
                    "${if (t.done) "✓ " else ""}${t.subject.ifBlank { "作业" }}",
                    15f,
                    if (t.done) "#9AA0A6" else "#12408C",
                    true
                ),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            head.addView(
                textView(
                    when {
                        t.done -> "已完成"
                        overdue -> "已过期"
                        else -> "剩 " + remainText(t)
                    },
                    12f,
                    when {
                        t.done -> "#9AA0A6"
                        overdue -> "#D9534F"
                        else -> "#22A06B"
                    }
                )
            )
            row.addView(head)

            if (t.content.isNotBlank()) {
                row.addView(textView(t.content, 13f, if (t.done) "#9AA0A6" else "#444444"))
            }
            row.addView(textView("截止 ${t.due}", 12f, "#999999"))

            body.addView(
                row,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(8) }
            )
        }

        addText("点一下切换完成，长按删除", 12f, "#999999")
        addButton("＋ 添加作业") { addTaskDialog() }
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
        val dueView = textView("截止：${due.format(TaskReminder.FMT)}（点这里改）", 14f, "#3BA5F5")
        dueView.setPadding(0, dp(12), 0, dp(4))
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
                    { _, hour, minute ->
                        onPick(LocalDateTime.of(date, LocalTime.of(hour, minute)))
                    },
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

    // ---------------- 设置 ----------------

    private fun renderSettings() {
        val s = store.load()

        addText("权限 · 4 项缺一不可", 16f, "#12408C", true)
        permRow("通知权限", Perms.notif(this)) { requestNotif() }
        permRow("精确闹钟", Perms.exact(this)) { QuietController.requestExactAlarm(this) }
        permRow("勿扰访问", Perms.dnd(this)) { QuietController.openDndSettings(this) }
        permRow("电池不受限", Perms.battery(this)) { requestBattery() }

        addText("自动化", 16f, "#12408C", true)
        val sw = SwitchMaterial(this).apply {
            text = "上课自动静音 / 下课自动还原"
            isChecked = s.autoQuiet
            setOnCheckedChangeListener { _, checked ->
                store.save(store.load().copy(autoQuiet = checked))
                QuietController.scheduleNext(this@MainActivity)
                Toast.makeText(
                    this@MainActivity,
                    if (checked) "已开启，将按课表自动切换" else "已关闭自动化",
                    Toast.LENGTH_SHORT
                ).show()
                renderBody()
            }
        }
        body.addView(
            sw,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(10) }
        )
        addText("关闭后仅作课表查看，不改动系统静音状态", 12f, "#999999")

        addText("静音参数", 16f, "#12408C", true)
        paramRow("提前多久静音", "提前 ${s.leadSeconds} 秒") { pickLeadSeconds() }
        paramRow("静音级别", modeLabel(s.quietFilter())) { pickQuietMode() }
        paramRow("作业提醒提前", "${TaskReminder.leadMinutes(this)} 分钟") { pickTaskLead() }

        addText("节次时间", 16f, "#12408C", true)
        for (i in s.periods.indices) {
            val p = s.periods[i]
            paramRow(p.label, "${p.start} - ${p.end}") { editPeriod(i) }
        }

        addText("课表", 16f, "#12408C", true)
        addButton("导出课表二维码（离线分享）") { showQr() }
        addButton("导入课表（粘贴分享码）") { importDialog() }
        addButton("恢复默认节次时间") {
            AlertDialog.Builder(this)
                .setMessage("节次时间恢复为默认，已填的课程会保留。")
                .setPositiveButton("确定") { _, _ ->
                    val cur = store.load()
                    store.save(cur.copy(periods = Schedule().periods))
                    QuietController.scheduleNext(this)
                    renderBody()
                }
                .setNegativeButton("取消", null)
                .show()
        }

        addText("ClassPilot 1.0 · 本地运行，不联网", 12f, "#999999", false)
    }

    private fun paramRow(name: String, value: String, action: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded("#F8FAFC", 10)
            setOnClickListener { action() }
        }
        row.addView(
            textView(name, 14f, "#333333"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(textView("$value  ›", 13f, "#3BA5F5"))
        body.addView(
            row,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) }
        )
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
            listOf(
                "准点（0 秒）" to 0,
                "提前 30 秒" to 30,
                "提前 1 分钟" to 60,
                "提前 2 分钟" to 120
            ),
            store.load().leadSeconds
        ) { v ->
            store.save(store.load().copy(leadSeconds = v))
            QuietController.scheduleNext(this)
            renderBody()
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
            renderBody()
        }
    }

    private fun pickTaskLead() {
        pickChoice(
            "作业提前多久提醒",
            listOf(
                "不提醒" to 0,
                "提前 5 分钟" to 5,
                "提前 10 分钟" to 10,
                "提前 30 分钟" to 30,
                "提前 1 小时" to 60
            ),
            TaskReminder.leadMinutes(this).toInt()
        ) { v ->
            TaskReminder.setLeadMinutes(this, v)
            TaskReminder.scheduleAll(this)
            renderBody()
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
                    renderBody()
                } else {
                    Toast.makeText(this, "结束要晚于开始", Toast.LENGTH_SHORT).show()
                }
            }, end.hour, end.minute, true).show()
        }, start.hour, start.minute, true).show()
    }

    private fun permRow(name: String, granted: Boolean, action: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(if (granted) "#EAF9F0" else "#FFF4F4", 10)
            setOnClickListener { action() }
        }
        row.addView(
            textView(name, 14f, "#333333"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(textView(if (granted) "✓ 已授权" else "去开启 →", 14f, if (granted) "#22A06B" else "#D9534F"))
        body.addView(
            row,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) }
        )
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
            .setMessage("同学装同款 App 后可扫码导入；也可复制文本发群里。纯本地，不经过服务器。")
            .setView(iv)
            .setNeutralButton("复制文本") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("ClassPilot", code))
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
                    renderBody()
                    Toast.makeText(this, "导入成功", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "分享码无效", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------------- 小工具 ----------------

    private fun addText(text: String, size: Float, color: String, bold: Boolean = false): TextView {
        val tv = textView(text, size, color, bold)
        body.addView(
            tv,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) }
        )
        return tv
    }

    private fun addButton(text: String, action: () -> Unit) {
        val b = Button(this).apply {
            this.text = text
            textSize = 14f
            setOnClickListener { action() }
        }
        body.addView(
            b,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) }
        )
    }

    private fun LinearLayout.addText(text: String, size: Float, color: String, bold: Boolean = false) {
        addView(textView(text, size, color, bold))
    }

    private fun textView(text: String, size: Float, color: String, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(Color.parseColor(color))
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(2))
        }

    private fun rounded(color: String, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(Color.parseColor(color))
            cornerRadius = dp(radius).toFloat()
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt() + 0
}

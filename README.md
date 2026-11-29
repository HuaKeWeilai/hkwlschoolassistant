# ClassPilot 课铃

> 课表不只是拿来看的 —— 它应该能管你的手机。

一个**完全离线、无账号、无后端**的校园课表工具。装到手机上，按你的课表自动在**上课开始时静音、下课时还原**（系统勿扰模式），并支持用**二维码离线交换课表**。

面向住校生、教室管得严、又被各种"校园 App 要注册要联网"烦透了的场景。

---

## 为什么做这个

| 现有方案 | 问题 |
| --- | --- |
| 课表类 App（超级课程表等） | 要登录、要联网、要读教务系统，本质还是"展示信息" |
| 自动化类 App（Tasker / MacroDroid） | 能做，但要自己写规则，普通学生根本不会 |
| 手机自带"专注模式" | 只能手动开，不认课表 |

中间这一层——**"课表 → 系统勿扰自动化"**——一直没人做。因为没有厂商愿意去啃各家的权限差异，而开源项目正好可以把它干成公共品。

ClassPilot 就是补这个空位：**你的课表是规则，手机是执行器。**

---

## 已实现（1.0）

- 课表：周一至周日，每天最多 10 节（含晚自习），节次时间可改
- 单双周：数据层支持（`week` 0=每周 / 1=单周 / 2=双周）；1.0 的编辑界面只填"每周"那一套，单双周切换 UI 放 1.1
- **自动静音**：每节课开始前 60 秒进入系统勿扰（完全静音），下课时还原为进入前的状态
- **作业本**：科目 + 内容 + 截止时间，截止前提醒（提前量可调）；过期标红，点一下勾完成
- **参数全部可在设置里改**：提前几秒静音（0/30/60/120）、静音级别（完全静音 / 只留闹钟 / 允许优先联系）、每一节的上下课时间、作业提醒提前量（不提醒 / 5 / 10 / 30 / 60 分钟）
- 今日页：现在上第几节、下一节几点、还剩多少分钟
- **课表分享码**：整张课表打包成 `CP1:xxxx` 文本 → 二维码，同学扫码/粘贴即可导入，全程不联网
- 全部数据存在本机 SharedPreferences，**不申请 INTERNET 权限**

## 权限只有 4 项，都能一键直达

| 权限 | 用途 | 申请方式 |
| --- | --- | --- |
| 通知 | Android 13+ 发本地通知（作业到期提醒） | 标准运行时弹窗 |
| 精确闹钟 | 保证"提前 60 秒"准点 | `ACTION_REQUEST_SCHEDULE_EXACT_ALARM` 弹窗（Android 12+） |
| 勿扰访问 | 允许程序切静音 | 跳系统"勿扰访问"设置页（系统不提供运行时弹窗） |
| 电池不受限 | 防止后台被杀 | `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 弹窗 |

设置页会实时显示 4 项授权状态，未授权直接点那一行就能跳过去。

---

## 怎么跑起来

1. 装 [Android Studio](https://developer.android.com/studio)（自带 JDK 17 和 SDK）
2. `File → Open`，选本目录
3. 等 Gradle Sync 完成（首次会下载 Gradle 8.7 和依赖）
4. 手机开 USB 调试，点 Run

> 命令行 `./gradlew assembleDebug` 需要 wrapper jar，首次请用 Android Studio 的 Run 按钮，它不需要 jar。

要求：Android 8.0（API 26）及以上。

## 不装 Android Studio，云端直接出 APK

仓库已内置 `.github/workflows/build.yml`。推一次代码（或在 Actions 页点 Run workflow），GitHub 自动用 JDK 17 + Gradle 8.7 编译，产物在 **Actions → 该次运行 → Artifacts → ClassPilot-debug**，下载解压就是 `app-debug.apk`，可以直接装手机。

只想要 APK、不想碰 Gradle 的话，这条路最省事。

> 网页上传注意：`.github` 和 `.gitignore` 都以点开头，GitHub 的 "Upload files" 会把它们当隐藏文件拒掉。解决办法是仓库首页 → **Add file → Create new file** → 文件名填 `.github/workflows/build.yml`，粘贴内容后提交。

## 目录结构

```
app/src/main/java/cn/hkwl/classpilot/
├── MainActivity.kt              今日 / 课表 / 设置 三个页面（纯代码布局，无 XML）
├── model/Schedule.kt            课表模型 + 节次计算 + 单双周 + 本地存储
├── model/Task.kt                作业模型 + 本地存储
├── auto/QuietController.kt      勿扰开关、精确闹钟排程、状态还原
├── auto/TaskReminder.kt         作业截止前 30 分钟的本地通知
├── auto/Receivers.kt            课表边界闹钟 / 作业闹钟 / 开机重排
└── util/                        权限检测（Perms）、分享码与二维码（Qr）
```

设计上刻意不用 Room、不用 ViewModel、不用 Compose，全部是系统 API + 一个 Gson。**一个人、一台旧电脑，也能改得动。**

---

## 分享码格式

```
CP1:<Base64(UTF-8 JSON)>
```

JSON 就是 `Schedule` 的序列化结果，和本地存储同一份结构。想自己写个生成器，随便造：

```json
{
  "periods": [{"label":"第1节","start":"07:50","end":"08:35"}],
  "lessons": [{"day":1,"period":1,"name":"语文","week":0}],
  "autoQuiet": true,
  "leadSeconds": 60
}
```

`day` 1–7 = 周一至周日；`week` 0=每周 1=单周 2=双周。

## Fork 成你自己学校的版本

1. Fork 本仓库
2. 改 `Schedule.kt` 里 `Schedule()` 的默认 `periods`，换成你们学校作息
3. 改 `strings.xml` 的 `app_name` 和 `applicationId`
4. 想预置课表，就在 `ScheduleStore.load()` 的空数据分支里塞一份默认 `lessons`

---

## 已知限制

- 国产 ROM（小米 / OPPO / vivo / 荣耀）可能额外需要"自启动""后台弹出""省电策略"三项手动放行，App 内会提示，但没法全部自动化
- 勿扰状态下，家人来电仍可设置放行（系统"允许的优先联系"）
- 1.0 不含扫码功能，导入靠粘贴文本；扫码在 1.1 加（`zxing-android-embedded`）
- 目前不支持节假日 / 临时放假跳过

## Roadmap

- [ ] 扫码导入（CameraX + ZXing）
- [ ] 节假日 / 调休日历
- [ ] 作业支持"按周重复"与科目筛选
- [ ] 桌面小组件：下一节课直接显示在桌面
- [ ] 支持"晚自习免打扰 + 亮度降低"组合

## 协议

MIT。随便用、随便改、随便商用，保留版权声明即可。

由 [HuaKeWeilai (HKWL)](https://www.hkwl1.cn) 维护。

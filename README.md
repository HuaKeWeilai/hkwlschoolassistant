# HKWL 校园助手（HKWL School Assistant）

课表驱动的校园工具，**本地优先**：课表、作业、静音规则都在手机里，不登录、不要账号，断网也照常用。

联网只出现在两件可选的事上——把课表分享给同学、用别人的编号导入课表。不点这两个按钮，App 一个请求都不会发。

> 一句话：把课表变成规则，让手机按课表自动开关勿扰，并帮你记住作业截止时间。

## 这个项目补的是哪块空白

市面上两类工具各缺一半：

- **课表类**（超级课程表之类）只负责「展示信息」，要账号、要联网，不会去动系统设置。
- **自动化类**（Tasker / MacroDroid）能改系统状态，但规则要自己写，还要啃权限，普通学生不会配。

中间那层「**课表 → 系统勿扰**」几乎没人做，因为要处理国产 ROM 的权限差异，脏活累活。本项目就做这一层，并且完全开源。

## 功能

四个页面，核心功能都在本地：

| 页面 | 做什么 |
|---|---|
| 今日 | 当前在上的课、倒计时、进度条、静音状态 |
| 课表 | 七天 × 十节的表，按天切换，点任意一格修改课程 |
| 作业 | 记作业、一键勾完成、截止前本地提醒 |
| 设置 | 权限、自动化开关、静音参数、节次时间、课表分享 |

**自动化**：上课前 N 秒自动进入勿扰，下课自动还原到进入前的状态；周末没课不会误触发；重启手机、改系统时间后自动重排闹钟。

**作业提醒**：截止前 N 分钟发一条本地通知（默认 30 分钟，可设 0/5/10/30/60）。作业勾完自动取消闹钟。

**课表分享**：两种方案任选。默认的离线方案把课表压成一段 `CP1:…` 分享码，可生成二维码或直接复制给同学，全程不联网；切换到服务器方案后，点一次得到 8 位编号和 `https://school.hkwl1.cn/campus/<编号>` 的短链接，浏览器扫开就能看。见[两种分享方案](#两种分享方案)。

## 两种分享方案

同一份代码、**同一个安装包**，设置页「分享方式」里随时切换。导入侧两种都认，不用管对方用的是哪一种。

编译参数 `-PshareMode` 只决定**首次安装时的默认值**，装好之后以用户在设置里的选择为准。

| | 方案一 · 离线分享码（**默认**） | 方案二 · 短编号短链接 |
|---|---|---|
| 联网 | 不需要，纯本地 | 需要一台服务器 |
| 分享出去的东西 | `CP1:` 开头的一长串 Base64，可转二维码 | 8 位编号 + `https://school.hkwl1.cn/campus/<编号>` |
| 同学怎么导入 | 装同款 → 扫码或粘贴那段码 | 浏览器扫开就能看；装同款的扫码或输编号 |
| 代价 | 码很长，没装 App 的人看不了 | 要部署 `server/`，要维护域名与证书 |
| 适合 | 两个人私下换课表 | 全班、整年级互相看 |

编译参数：

```bash
gradle assembleDebug                        # 默认值 = 离线
gradle assembleDebug -PshareMode=server     # 默认值 = 短编号
```

服务地址只能编译期定，默认 `https://school.hkwl1.cn/campus`：

```bash
gradle assembleDebug -PshareBase=https://你的域名/前缀
```

## 1.2.4 更新

- 提供 release 构建：`android:debuggable` 原生为 false，不用再拆包去关调试
- release 用 debug 签名，装的时候不需要额外配置，也不影响后续换签名
- 启动流程加了兜底：初始化崩了不闪退，直接把异常堆栈铺在屏幕上，方便截图反馈
- 描述改成「本地优先」，并新增「联网边界」表，把哪些联网、哪些不联网写清楚

## 1.2.3 更新

- 包名从 `cn.hkwl.classpilot` 切到 `cn.hkwl1.schoolassistant`，源码 / R / dex / manifest 全部对齐，不必再拆包改包名
- 崩溃堆栈改为同时写私有目录和外部目录（`Android/data/<包名>/files/last_crash.txt`），用文件管理器就能取
- APK 交付名改为 `HKWL-SchoolAssistant-<版本号>.apk`

## 1.2.2 更新

- **一个安装包搞定两种分享方式**：设置页新增「分享方式」，离线 / 短链接随时切，不用再出两个 APK
- 组件名全部改成绝对类名（`cn.hkwl1.schoolassistant.MainActivity`），用 apktool 改包名后不再一启动就闪退
- 加了崩溃兜底：崩了会把堆栈写到 `filesDir/last_crash.txt`，下次打开首页弹窗显示，方便自己排查
- 导入侧行为不变：扫到 `CP1:` 就本地解，扫到链接/编号就走网络

## 1.2.1 更新

- 分享拆成两套方案，用 `-PshareMode` 切换；源码默认走离线，不依赖任何服务器
- 短码服务路径统一挪到 `/campus/`，只接管这个前缀，与同域已有站点共存
- 导入统一成一个入口：扫到的内容自动判断是离线分享码还是短编号，用户不用自己选
- 离线方案遇到课表过大、二维码装不下时不再抛异常，改为提示「复制分享码」
- 服务端支持 `PATH_PREFIX`，部署到任何子路径都能跑

## 1.2.0 更新

- 底部导航：四个入口从顶部搬到屏幕底部，单手就能切页，符合大众习惯
- 课表页改为「按天看」：顶部 7 个横向日期胶囊，点哪天看哪天，不再一屏塞满整周
- 分享码弃用长 Base64：改成 8 位短编号 + 短链接，二维码扫开在浏览器里直接预览
- 新增扫码导入：CameraX + ZXing，App 内直接扫同学的二维码
- 新增手动输码导入，导入时只覆盖课表，静音参数、作业、设置一律不动
- 新增 INTERNET / CAMERA 两个权限，均为按需使用：不点分享、不点扫码就不联网不开摄像头

## 1.1.0 更新

- 界面重做：渐变主卡、分段式标签栏、卡片列表、状态胶囊、进度条
- 新增深浅色模式：跟随系统 / 浅色 / 深色，三档可选，全部颜色走资源，切换即时生效
- 应用更名：ClassPilot 课铃 → **HKWL 校园助手**
- 包名保持 `cn.hkwl1.schoolassistant` 不变，已装 1.0 的手机可直接覆盖升级、数据保留

## 权限

四项，缺一项自动化就会静默失效：

| 权限 | 用途 | 怎么给 |
|---|---|---|
| 通知 | 作业提醒 | 首次启动弹窗 |
| 精确闹钟 | 准点触发静音 | 跳系统页（Android 12+） |
| 勿扰访问 | 改系统静音状态 | 跳系统页，**必须手动开** |
| 电池不受限 | 防止后台被冻结 | 弹窗申请 |

可选两项，只在你主动用相关功能时才生效：

| 权限 | 用途 | 怎么给 |
|---|---|---|
| 相机 | 扫同学的课表二维码 | 点「扫码导入」时弹窗 |
| 网络 | 分享课表 / 拉取别人的课表 | 无需授权，Android 默认放行 |

说明：勿扰访问（DND）从 Android 6.0 起就没有运行时授权弹窗，只能跳 `ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS`，这是系统限制，不是偷懒。

## 安装

直接装 `app-debug.apk`（Android 8.0 及以上）。首次打开会请求通知权限，然后去设置页把四项权限点一遍。

## 构建

**方式一：Android Studio**

导入本目录，Sync，点 Run。工程用 AGP 8.5.2 / Kotlin 1.9.24 / Gradle 8.7 / JDK 17，compileSdk 34。

**方式二：命令行**

仓库里没有 `gradlew` 和 `gradle-wrapper.jar`（Android Studio 走 Tooling API 不需要它们），所以命令行要用系统 Gradle：

```bash
gradle assembleDebug                        # 方案一，离线（默认）
gradle assembleDebug -PshareMode=server     # 方案二，短编号
```

需要环境里已有 Gradle 8.7 左右、JDK 17、Android SDK 34。

**方式三：GitHub Actions 云打包**

推送到 `main` 或手动触发 `.github/workflows/build.yml`，跑完在 Actions 页面下载 `HKWL-SchoolAssistant-1.2.1-offline-debug` 或 `HKWL-SchoolAssistant-1.2.1-server-debug`，解压即 APK。工作流会把两个方案各打一份，不用在本机装任何东西。

## 目录结构

```
app/src/main/java/cn/hkwl/classpilot/
├── MainActivity.kt          四页界面 + 底部导航，全部代码绘制
├── model/
│   ├── Schedule.kt          课表数据、时段判断、边界计算
│   └── Task.kt              作业数据与存取
├── auto/
│   ├── QuietController.kt   勿扰开关、闹钟排程
│   ├── TaskReminder.kt      作业通知与闹钟
│   └── Receivers.kt         边界/开机/改时广播
├── share/
│   ├── ShareApi.kt          短编号上传与拉取（HttpURLConnection）
│   └── ScanActivity.kt      相机扫码（CameraX + ZXing）
└── util/
    ├── Perms.kt             权限检查
    ├── Qr.kt                二维码生成
    └── ThemePref.kt         深浅色模式

app/src/main/res/
├── values/                  浅色语义色、主题、文案
├── values-night/            深色语义色
└── drawable/                矢量图标（品牌三色、四个导航图标）

server/                      课表分享用的零依赖 Node 服务，可选自建
```

## 设计取舍

- **不用 Room / Compose / ViewModel**：一个人、一台旧电脑也能改得动，降低编译失败概率。
- **本地优先，联网是可选项**：课表、作业、静音执行都不依赖服务器；联网只发生在分享 / 导入这类显式动作上，失败也不影响其他功能。
- **云端方案做成开关，不做成默认**：短编号好用，但要有人维护服务器和域名。开源项目不该默认绑一个作者的域名，所以默认离线，服务器方案留给愿意自己部署的人。
- **界面用代码画**：少一层 XML，改样式只改一处 Kotlin 文件。
- **颜色全部走资源**：深色模式靠 `values-night` 覆盖，不在代码里写死色值。

## 联网边界

| 场景 | 联网 | 说明 |
|---|---|---|
| 看课表、改课表、记作业、自动静音 | 否 | 数据存在 SharedPreferences，断网照常 |
| 分享课表（离线模式） | 否 | 生成 `CP1:` 长码，纯本地 |
| 分享课表（短链接模式） | 是 | 上传一次课表，换回 8 位编号 |
| 扫码 / 输编号导入 | 是 | 凭编号去服务器取课表 |
| 作业提醒 | 否 | AlarmManager + 本地通知，不推送 |

以后新增的功能会尽量往「本地能做完」的方向走。确实需要联网的（查天气、看校园公告这类），一律做成单独开关、默认关闭；关掉之后它就是个纯本地工具。

## 分享协议（方案二）

服务端实现见 [`server/`](server/)，默认挂在 `https://school.hkwl1.cn/campus/`，只接管这个前缀，同域其他站点不受影响（`PATH_PREFIX` 可改）。

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/campus/api/timetable` | body 是课表 JSON，返回 `{"code":"xxxxxxxx","url":"https://school.hkwl1.cn/campus/xxxxxxxx"}` |
| GET | `/campus/api/timetable/{code}` | 返回课表 JSON，不存在则 404 |
| GET | `/campus/{code}` | 浏览器预览页，HTML |

编号是 8 位 Base62（`abcdefghijkmnpqrstuvwxyz` + `ABCDEFGHJKLMNPQRSTUVWXYZ` + `23456789`，剔除了 0/O/1/l/I），区分大小写，存储为 `<DATA_DIR>/<code>.json`。

服务地址来自 `BuildConfig.SHARE_BASE`，编译时用 `-PshareBase` 覆盖；服务端的 `BASE_URL` / `PREFIX` 要跟它对齐，否则返回的链接和 App 拼的对不上。

方案一（离线）不涉及任何接口，格式是 `CP1:` + Base64(UTF-8 JSON 的 Schedule 对象)，无签名、无校验。

两种方案都有同一个问题：**课表内容不加密，拿到码/编号的人都能看**，别把带私人备注的课表往外发。

## 包名与签名

默认包名就是 `cn.hkwl1.schoolassistant`，源码、R 类、dex、manifest 四者一致，不需要二次改包名，直接换签名就能装。

**改签名的正确做法**：只换签名、不动结构。

```bash
apksigner sign --ks key.jks --v1-signing-enabled true \
  --v2-signing-enabled true --v3-signing-enabled true app.apk
```

v1 到 v4 的实际分工：

| 方案 | 是否进 APK | 说明 |
|---|---|---|
| v1（JAR） | 进 | 兼容老系统，Android 11+ 单独 v1 装不上 |
| v2 | 进 | Android 7.0 起的主力，必须签 |
| v3 | 进 | 密钥轮换支持，签上没坏处 |
| v4 | **不进** | 只额外生成一个 `.idsig` 文件，供增量安装用，普通安装用不到 |

所以「v1 到 v4 全签」落到命令上是前三项打开、v4 顺手开也行，`.idsig` 那个文件可以不管。

**如果你确实要改包名**：光改 manifest 的 `package` 不行，dex 里的类还在旧包名下。manifest 里所有组件都写成绝对类名（`cn.hkwl1.schoolassistant.MainActivity` 这样）正是为了让「只改 package」不至于一启动就 ClassNotFoundException；但真要换包名，最干净的是改源码的 `applicationId` 和 `namespace` 重编，而不是拆包改。

## 已知限制

- 系统「强行停止」会冻结所有闹钟，需要重新打开 App 一次，这是 Android 机制
- 国产 ROM（MIUI / EMUI / ColorOS）可能额外需要「自启动」「后台运行」授权
- 上课静音期间，作业提醒同样会被勿扰拦下，这是预期行为
- 单双周字段已支持数据层，编辑界面留到下一版

## Roadmap

**纯本地，优先做**

- [x] 扫码导入（CameraX + ZXing）
- [ ] 单双周编辑界面
- [ ] 节假日 / 调休，按校历自动跳过
- [ ] 作业按周重复、按科目筛选
- [ ] 桌面小组件：下一节课倒计时
- [ ] 教室、考试安排手动录入与提醒
- [ ] 晚自习 / 周末补课的自定义时段
- [ ] 英文 README

**可选联网，默认关闭**

- [ ] 校园公告 / 通知拉取
- [ ] 按上学时间的天气与穿衣提醒
- [ ] 课表云端备份与多设备同步

## 许可

MIT，见 [LICENSE](LICENSE)。

Copyright (c) 2026 HuaKeWeilai (HKWL)


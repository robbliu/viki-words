# 测试设备登记

## 1. Xiaomi 14 Ultra（家长的手机，当前主测试机）

| 项 | 值 | 采集方式 |
|---|---|---|
| 型号 | `24031PN0DC`（Xiaomi 14 Ultra, aurorapro） | `getprop ro.product.model` |
| 品牌 | Xiaomi | `getprop ro.product.brand` |
| 系统 | HyperOS **3.0.308.0.WNACNXM** | `getprop ro.mi.os.version.incremental` |
| Android | **16**（API **36**） | `getprop ro.build.version.release/sdk` |
| 分辨率 | 物理 1440×3200，当前 override 1080×2400 | `wm size` |
| 密度 | 物理 560，override **420** | `wm density` |
| ABI | arm64-v8a | — |

连接方式：无线调试 `192.168.31.78:38513`（端口会变，重启后需重新配对）。

```powershell
$adb = "C:\Users\robb\AppData\Local\Android\Sdk\platform-tools\adb.exe"
& $adb connect 192.168.31.78:<port>
& $adb devices -l
```

## 2. Xiaomi Pad 5 Pro（孩子实际使用）

| 项 | 值 |
|---|---|
| 系统 | 澎湃 OS 1（Android 13/14 一档） |
| 状态 | 待接入采集 |

## 3. 本机（ROBB-MACBOOK-WI）

| 项 | 值 |
|---|---|
| CPU | Intel i7-9750H，6C/12T |
| 内存 | 15.9 GB |
| C 盘可用 | 36.3 GB |
| Android SDK | `%LOCALAPPDATA%\Android\Sdk`，platform 仅 `android-34`、build-tools `34.0.0`、含 `platform-tools`(adb) |
| JDK / git | **均未安装**（本地编译前需补 JDK 21 + git） |

## 4. 已知拦截点（2026-11-27 实测）

| 现象 | 原因 | 处置 |
|---|---|---|
| `adb install` 成功，但启动被弹「未经家长验证，已禁止启动」 | 手机开启**未成年人模式**，第三方应用需家长验证后才能启动 | 家长在「设置 → 特色功能 → 未成年人模式」或通知里点击验证放行该应用 |

这条对项目是实打实的风险：孩子平板将来同样会开未成年人模式，**我们的 App 也会被拦**。必须在交付前确认两件事：一是安装与启动的放行方式，二是未成年人模式下是否限制联网、后台与自启动（会直接影响上报成功率和补传）。

## 5. 真机渲染验证（2026-11-27，Xiaomi 14 Ultra）

用官方 AnkiDroid 2.25.3 + `BJ-1A.apkg`（5 notes）在 Android 16 / API 36 上实测，验证模板在真实 WebView 的渲染，而不是只看桌面 Chromium 预览。

| 项 | 结论 |
|---|---|
| 导入路径 | `file://` + VIEW intent 被拒（提示「这不是一个有效的 apkg 文件」）；**SAF 选择器（更多选项 → 导入 → 牌组包(.apkg) → 浏览 → 内部存储 → AnkiDroid）可行**，导入后 5 条全部「已添加」 |
| 正面（认词） | 词头/音标/词性/底部提示与书本编号正常；夜间模式正确 |
| 背面（释义） | 释义卡、例句块（左侧强调条）、音节、四档调度按钮配色均正确 |
| 集合库位置 | `/sdcard/AnkiDroid/collection.anki2`；`pm clear` 不会清它，重置集合须 `adb shell rm -f /sdcard/AnkiDroid/collection.anki2*` |

真机上暴露并已修的两个模板 bug（桌面预览看不出来）：

1. **无音频时留下一个空的蓝色药丸**。原模板 `<div class="vw-audio">{{AudioUK}}{{AudioUS}}</div>` 无条件渲染，CSS 给了 `min-height:48px/min-width:96px`，没有音频时就剩一个空壳。改为 `{{#AudioUK}}`/`{{#AudioUS}}` 条件包裹 + `.vw-audios` flex 容器（空白文本节点不生成 flex item，不会留占位），并加「英/美」角标区分两个音源。
2. **夜间模式图片区是一块刺眼白板**。`.vw-media` 的浅底 `#F0F1F5` 与 `.vw-media--empty` 的浅色渐变没有夜间覆盖，认词面顶部一大块白。已补 `.nightMode` 分支：`#1B1E25` 与深色渐变，水印色降到 `rgba(140,175,255,.26)`。

遗留（不影响可用性，M3 用 Compose 重做）：正面内容整体偏上、底部操作区固定在最下面，2400px 长屏中部会留出较大空白；浅色模式下卡片与页面底几乎同色，缺少立体分层。

## 6. 守护 App 上报通道核实（2026-11-28，已纠正一次误判）

> 结论先行：**Receiver 在包里，通道可用**。我第一次的"未检出"是核查方法错了，不是环境问题。教训记在下面，避免重复。

| 项目 | 事实 |
|---|---|
| 包内组件 | `aapt dump xmltree` 显示 manifest 含 `com.family.screenlock.WordReportReceiver`，`exported=true`（因此**无 intent-filter**，只能显式调用） |
| 实机版本 | 2026-11-28 已升级到 `versionName=1.15.95`、`versionCode=192`（`minSdk=26`、`targetSdk=33`），带回执 |
| 接收日志 | 落盘日志有成功记录：`I/WordReport: session s-20261128-0001 type=study ... new=12 ... sec=1180`；`... type=quiz ... new=0 ... sec=1560` |

### 6.1 我踩的三个坑（正确做法）

| 我曾用的方法 | 为什么错 | 正确做法 |
|---|---|---|
| `logcat | grep WordReport` | 守护端用 `Slog.i/w`，**只写文件不进 logcat** | `adb shell run-as com.family.screenlock grep WordReport files/logs/app-YYYY-MM-DD.log` |
| `dumpsys package` 组件表搜 Receiver | 无 intent-filter 的显式组件**不进 Resolver Table** | `aapt dump xmltree <apk> AndroidManifest.xml`（或 Android Studio 的 APK Analyzer） |
| `am broadcast ...` 探测 accepted | shell 广播无包名、无同签名 → 被拒，日志 `rejected word report from=unknown`；`result=0` 只表示"发出去了" | 用真实包名 + 同签名 APK 发；验收只看 `cfg.word_daily` 与落盘日志 |

### 6.2 联调验收命令（替换掉旧的 logcat 口径）

```bash
adb shell run-as com.family.screenlock grep WordReport files/logs/app-2026-11-28.log
adb shell run-as com.family.screenlock cat shared_prefs/cfg.xml | grep word_daily
```

`cfg.xml` 里 `newCards / reviewed / correct / wrong / durationSec` 应等于当天各 session 之和，且 `v=2`、`sessions`、`quizSessions` 存在。

### 6.3 回执六分支实测（2026-11-28 01:09–01:10，14 Ultra）

用 `tools/ack-probe`（独立小 APK，守护 release keystore 签名）发有序广播实测，全部符合文档：

| 用例 | 实测 | 说明 |
|---|---|---|
| 正常 study | `resultCode=0` | extras `day=2026-11-28`、`today_duration_sec=360`、`session_id` |
| 重复同 `session_id` | `resultCode=1` | 计数不变（仍 360），按成功处理 |
| `session_id=""` | `resultCode=2 / bad_session_id` | 拒绝分支 extras **不带** `session_id` |
| 非 JSON payload | `resultCode=2 / bad_payload` | 同上 |
| 有 ComponentName、去掉 `setPackage` | `resultCode=2 / unauthorized` | 证明同签名校验依赖包名，不能只给组件 |
| `quiz` | `resultCode=0` | `new_count` 被置 0，`today_duration_sec` 涨到 480 |

三个必须记住的事实：

1. **`today_duration_sec` 是 `Int`**，用 `getLong()` 读会静默拿到默认值（不是崩溃），客户端一律 `getInt()`。
2. 回执延迟 **60–140 ms**，10 s 超时阈值足够宽松，不会误判。
3. 拒绝分支日志里的 `from=<包名>` **不等于真实发送方**：`bad_session_id` 那条打的是 `from=com.family.screenlock`，而发送方是 `com.robb.vikiprobe`。排障时不要用这个字段判断是谁发的，看 `session <id>` 行。

落盘累计与日志一致：两次探针（各 1 study + 1 quiz）后 `newCards=10 reviewed=32 correct=48 wrong=8 durationSec=480 sessions=4 quizSessions=2 quizSec=240`。

### 6.3.1 权限模型复测（2026-11-28 01:41–01:42，守护 1.15.97 / 194）

守护端改 `signature` 级 permission 后，探针升级到 v2（manifest 加 `<uses-permission ...WORD_REPORT>`、新增 T7），七条用例结果：

| 用例 | 实测 | 与旧版差异 |
|---|---|---|
| 正常 study | `0`，extras `day`/`session_id`/`today_duration_sec=120` | 一致 |
| 重复 `session_id` | `1`，计数不变 | 一致 |
| `session_id=""` | `2 / bad_session_id` | 一致 |
| 非 JSON | `2 / bad_payload` | 一致 |
| 只组件、不 `setPackage` | **`0` 接受** | 旧版是 `2 / unauthorized`——包名已不参与判定 |
| `quiz` | `0`，`new_count` 置 0，秒数涨到 360 | 一致 |
| 只 `setPackage`、不给 ComponentName | **`0` 但 extras 为空，守护端零日志** | 新增用例，暴露"0 不等于接受"的陷阱 |

无权限变体（同 dex、换 manifest 不声明该权限、包名 `com.robb.vikiprobe3`）：七条全部 `0` + `<no-extra>`，对应 `run=` 的守护端日志条数 **0** → permission 是真门禁。

落盘日志改为 `via=signature`（不再有 `from=`），拒绝行为 `W/WordReport: invalid session payload via=signature reason=...`。

**残留**：探针在 `cfg.word_daily`/`word_seen` 留下 3 条 session / 360 s。守护端 `cloud_bound=true`，直接改 `shared_prefs/cfg.xml` 会在启动后被云端状态回写（实测改完重启即还原），故未强清；如需干净数字从家长面板侧处理。

### 6.4 Viki Words 上报链路真机闭环（2026-11-28，0.9 包 / 14 Ultra）

守护 1.15.97 已具备 signature 级 permission，Viki Words（`com.robb.vikiwords.debug`）manifest 声明该 uses-permission 后，`dumpsys package` 显示 `WORD_REPORT: granted=true`——同签名即自动授予，**不需要先装 Viki Words 再装守护端**，安装顺序不影响。

复习一张 `hello`（新卡、评分「良好」）后 logcat：

```
VikiWordReport: session begin … sessionType=study
VikiWordReport: session end reason=back answers=1
VikiWordReport: accepted today_sec=390
```

`today_sec=390` 含此前探针残留的 360 s，说明守护端 `word_daily` 跨 App 累计口径正确，Viki Words 读回的也是同一 `today_duration_sec`。

据此确认三件事：①`setComponent` + `setPackage` 必须同时给；②判定接受只认 `resultCode==0` 且 extras 有 `day`；③日上限从 `viki_daily_limit_min` 读（默认 30，0=不限），只封顶 `duration_ms`，不影响孩子继续做题。

**待验证**（需下一次真机）：到点提示「今天目标完成啦」每日只弹一次；`viki_block_when_done` 打开后的拦截尚未做 UI，暂只有 pref 读取。

## 7. 环境与权限备忘
- VM 环境无 `adb`/无 Windows 路径，拉包与装机必须在 `ROBB-MACBOOK-WI` 侧执行；VM 只做代码与 CI。
- GitHub PAT 有效期 30 天（2026-12 前到期），到期后 `gh run` 相关命令全部失效，CI 仍需在网页端触发。

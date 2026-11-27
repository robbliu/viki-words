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

## 6. 守护 App 上报通道探测（2026-11-28）

目的：确认 `screen-lock-app/docs/word-report-api.md` 所述 v2 广播通道在本机是否可用。

| 检查项 | 命令 | 结果 |
|---|---|---|
| 守护 App 是否存在 | `adb shell pm list packages \| grep screenlock` | `com.family.screenlock` 已安装 |
| 版本 | `adb shell dumpsys package com.family.screenlock \| grep -E "versionName\|versionCode"` | `versionName=1.15.94`、`versionCode=191`、`minSdk=26`、`targetSdk=33` |
| Receiver 是否声明 | `dumpsys package` 组件表里搜 `WordReport` | **未找到**：Receiver 表只有 `ProfileInstallReceiver`、`AdminReceiver`、`BootReceiver`、`Widget*`、`MediaListenerService`、`GuardAccessibilityService` |
| 显式广播探测 | `am broadcast -a com.family.screenlock.REPORT_WORD -n com.family.screenlock/.WordReportReceiver --es payload '{"session_id":"probe-1"}'` | 返回 `Broadcast completed: result=0`，但 `logcat` 无任何 `WordReport` 标签输出（Receiver 不存在时应如此） |

结论：**当前安装的是不含 `WordReportReceiver` 的构建**，文档标注的 `v1.15.94+` 与实机版本号虽然一致但不代表该构建已包含该组件。需装含 Receiver 的新构建（建议先在本机用 `dumpsys package` 确认组件存在，再动客户端代码）。在此之前，广播会被静默丢弃，客户端也无从感知（`sendBroadcast` 无回执）。

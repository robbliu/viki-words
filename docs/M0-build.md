# M0 编译验证指南（已核源码，2026-11-27）

> 目标：在本机编译出可安装的 debug APK，装到小米 14 Ultra 上跑通一次复习。
> 本文所有版本号均取自实际仓库 `ankidroid/Anki-Android` main 分支（已 sparse clone 到 `anki-src/` 核对）。

## 0. 一个需要修正的前置认知

**编译不需要 GitHub Packages 令牌。** 后端 AAR 走的是 **Maven Central** 公共仓库：

| 项 | 实际值 | 出处 |
|---|---|---|
| 后端依赖 | `io.github.david-allison:anki-backend-android` = `0.1.77-anki26.09.4` | `gradle/libs.versions.toml` |
| 解析方式 | 默认用版本目录里的发布包；`local.properties` 里 `local_backend=true` 才改用同级目录 `Anki-Android-Backend/` 的本地构建产物 | `buildSrc/.../BackendDependencies.kt` |
| Gradle | 9.8.0（wrapper 自带） | `gradle/wrapper/gradle-wrapper.properties` |
| AGP / Kotlin | 9.4.1 / 2.4.20 | `gradle/libs.versions.toml` |
| JDK | **21**（toolchain，走 foojay 自动拉取） | `gradle/gradle-daemon-jvm.properties` |
| SDK | compileSdk **37**（minor 1）、minSdk **24**、targetSdk **36** | `gradle/libs.versions.toml` |
| 应用模块 | `:AnkiDroid`，applicationId `com.ichi2.anki` | `settings.gradle.kts`、`AnkiDroid/build.gradle.kts` |

版本组合是当前 main 分支的状态，之后上游可能再升；如果编译报版本相关错误，先看 `gradle/libs.versions.toml` 的当前值，不要照抄本文。

## 1. 环境需求

| 组件 | 要求 | 本机现状（2026-11-27） |
|---|---|---|
| JDK | 21（Gradle 自身运行用；toolchain 会自动下载编译用 JDK） | ❌ 只有 JDK 11 |
| Android SDK | cmdline-tools + `platforms;android-37` + `build-tools`（AGP 9 会自动选）+ `platform-tools`（含 adb） | ❌ 未安装 |
| 磁盘 | 预留 12 GB（SDK + Gradle 缓存 + 构建产物） | 待确认 |
| 内存 | Gradle 堆 3 GB（`org.gradle.jvmargs=-Xmx3072M`） | 待确认 |

## 2. 步骤

### 2.1 装 JDK 21

```bash
sudo apt-get update && sudo apt-get install -y openjdk-21-jdk
java -version          # 期望 21.x
```

### 2.2 装 Android SDK（命令行，不用 Android Studio）

```bash
mkdir -p ~/android-sdk/cmdline-tools && cd ~/android-sdk/cmdline-tools
curl -O https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip
unzip commandlinetools-linux-13114758_latest.zip && mv cmdline-tools latest
export ANDROID_HOME=~/android-sdk
export PATH=$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH
sdkmanager --licenses            # 全部 y
sdkmanager "platform-tools" "platforms;android-37" "build-tools;37.0.0"
```

`sdkmanager` 的 zip 文件名会随版本变，最新包列表见 <https://developer.android.com/studio#command-line-tools-only>。装不到 37 时 `sdkmanager --list | grep platforms` 看实际可用版本。

### 2.3 配置 local.properties

```bash
cd <repo 根>
printf 'sdk.dir=%s\n' "$HOME/android-sdk" > local.properties
```

`local.properties` 必须进 `.gitignore`（仓库默认已忽略），不要提交。

### 2.4 编译

```bash
./gradlew :AnkiDroid:assembleDebug --no-daemon
# 产物：AnkiDroid/build/outputs/apk/debug/AnkiDroid-debug.apk
```

首次跑会下载 Gradle 9.8 + 全部依赖，10–40 分钟正常。若配置缓存报错，先加 `--no-configuration-cache` 排除干扰，再单独复现。

### 2.5 安装与自检

关键点：**debug 变体带 `applicationIdSuffix = ".debug"`，applicationId 是 `com.ichi2.anki.debug`，可以和官方 AnkiDroid 共存，不需要卸载官方版。**

```bash
adb devices                                   # 确认设备在线
adb install -r AnkiDroid/build/outputs/apk/debug/AnkiDroid-debug.apk
adb shell am start -n com.ichi2.anki.debug/com.ichi2.anki.IntentHandler
```

澎湃 OS 侧载可能被"纯净模式/安全检测"拦截，需要：设置 → 应用设置 → 应用管理 → 关闭纯净模式；允许 USB 安装。

自检清单（每项必过，截图或 logcat 留证）：

| # | 检查项 | 通过标准 |
|---|---|---|
| 1 | 冷启动 | 3 s 内进主界面，无崩溃 |
| 2 | 新建牌组 | 建 1 个牌组成功，列表可见 |
| 3 | 导入 apkg | 导入后卡片数正确 |
| 4 | 复习 10 张 | 四键可点，调度时间正常递增 |
| 5 | 切后台再回 | 复习进度不丢，不重进首屏 |
| 6 | 旋转屏幕 | 竖屏 ↔ 横屏不崩，输入框内容保留 |
| 7 | TTS 发音 | 点发音有声音 |
| 8 | 熄屏中复习 | 会话正确中断，无脏数据 |
| 9 | 数据库 | `adb shell ls /data/data/com.ichi2.anki.debug/files` 能看到 collection |
| 10 | 崩溃扫描 | `adb logcat -d | grep -E "FATAL|AndroidRuntime"` 为空 |

日志：

```bash
adb logcat -c && adb logcat -s AnkiDroid:* AndroidRuntime:E
```

## 3. 常见失败与处置

| 现象 | 原因 | 处置 |
|---|---|---|
| `SDK location not found` | 缺 `local.properties` | 按 2.3 写 |
| `Failed to install ... platform 37` | SDK 未装或未接受许可 | `sdkmanager --licenses`，装 platforms;android-37 |
| `Unsupported class file major version` / AGP 需 JDK17+ | Gradle 跑在 JDK 11 上 | 切 JDK 21（`JAVA_HOME` 或 `org.gradle.java.home`） |
| 下载依赖卡住 | 国内网络 | 给 `settings.gradle.kts` 临时加阿里云 Maven 镜像（只本地改，不进版本库） |
| `Configuration cache` 相关报错 | AGP 9 + 配置缓存 | `--no-configuration-cache` |
| 安装报 `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | 与已装同包名应用签名冲突 | 确认装的是 `.debug` 变体；若装 release 变体需先卸载官方版 |
| 澎湃 OS 拦截安装 | 纯净模式 | 设置里关闭后重试 |

## 4. 完成后交回什么

1. `AnkiDroid-debug.apk` 的绝对路径。
2. 自检 10 项的截图（至少 1/4/5/6 四项）。
3. `adb shell getprop ro.product.model`、`ro.mi.os.version.incremental`、`ro.build.version.sdk` 三条输出，写进 `docs/DEVICES.md`。
4. 真机测完还原设备：关掉调试方向锁，旋转设置回自动。

## 5. 本机环境现状

实测当前执行环境：JDK 11、无 Android SDK、无 adb、**2 核 / 3 GB 内存 / 9.7 GB 可用磁盘**。Gradle 自身就要 3 GB 堆，本地编译 AnkiDroid 这种体量的工程大概率 OOM，不建议在本机硬跑。

## 6. 推荐路径：GitHub Actions 云编译

已在 `anki-overlay/.github/workflows/build-debug.yml` 备好 workflow（ubuntu-latest 4C/16G）：

1. fork `ankidroid/Anki-Android` 到自己的 GitHub（robbliu）。
2. 把 workflow 文件放到 fork 的 `.github/workflows/build-debug.yml`，push。
3. Actions 跑完在 artifact 里下 `ankidroid-debug-<sha>.apk`。
4. `adb install -r` 装到 14 Ultra。

好处：不占本机磁盘和内存，编译环境对齐官方（JDK 21 + SDK 37），以后每次改代码 push 即出包，比本地搭环境省事。workflow 里已带 Gradle 缓存、失败报告上传和平台缺失兜底。

本机只留 adb（轻量）用于装机与 logcat：

```bash
sudo apt-get install -y android-tools-adb
```

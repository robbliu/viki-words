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

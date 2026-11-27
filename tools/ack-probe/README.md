# 回执探针（ack-probe）

不依赖 Viki Words 主工程，用一个 13 KB 级的小 APK 直接模拟"会话结束上报"，用来验守护 App（`com.family.screenlock`）的 v2 广播通道与回执。**签名必须用守护 App 的 release keystore**，否则同签名鉴权拿不到权限、广播根本到不了 `onReceive`。

当前为 **v2（七条用例）**，对应守护 **1.15.97 / versionCode 194** 的 `signature` 级 permission 鉴权模型。

## 构建（Windows，需 JDK 21 + build-tools 34）

```powershell
$jdk = "C:\Program Files\JetBrains\IntelliJ IDEA Community Edition 2025.2.6.2\jbr"
$bt  = "$env:LOCALAPPDATA\Android\Sdk\build-tools\34.0.0"
$aj  = "$env:LOCALAPPDATA\Android\Sdk\platforms\android-34\android.jar"
$ks  = "C:\Users\robb\WorkBuddy\2026-10-31-22-59-37\screen-lock-app\app\keystore\screen-lock-release.jks"
$out = ".\build"

& "$jdk\bin\javac.exe" -source 8 -target 8 -bootclasspath $aj -nowarn -d "$out\classes" .\src\com\robb\vikiprobe\MainActivity.java
& "$bt\d8.bat" --debug --min-api 26 --lib $aj --output "$out\dex" (Get-ChildItem "$out\classes\com\robb\vikiprobe" -Filter *.class).FullName
& "$bt\aapt2.exe" link -o "$out\base.apk" --manifest .\AndroidManifest.xml -I $aj --min-sdk-version 26 --target-sdk-version 33
# 把 classes.dex 塞进 apk（.NET ZipArchive Update 模式）
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[System.IO.Compression.ZipFile]::Open("$out\base.apk",'Update')
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,"$out\dex\classes.dex","classes.dex",[System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
$zip.Dispose()
& "$bt\zipalign.exe" -f 4 "$out\base.apk" "$out\aligned.apk"
& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:ScreenLock2026 --key-pass pass:ScreenLock2026 --ks-key-alias screenlock --out "$out\probe-signed.apk" "$out\aligned.apk"
& "$bt\apksigner.bat" verify --print-certs "$out\probe-signed.apk"
```

指纹应为 `3da8fd77c2080ba038ade16d4ba03a362558c0d35b06b1e322af0abb9f25b495`。

## 跑

```powershell
adb install -r .\build\probe-signed.apk          # 覆盖安装，包名不变
adb logcat -c
adb shell am start -n com.robb.vikiprobe/.MainActivity
adb logcat -d -s VikiAck:*
```

全部用例约 10 s 跑完（T7 走 10 s 超时才会继续）。

## 七条分支期望（1.15.97 实测口径）

| 用例 | 构造 | 期望 `resultCode` | 期望 `resultData` | 备注 |
|---|---|---|---|---|
| T1_valid | 正常 study session | 0 | null | extras 含 `day`/`session_id`/`today_duration_sec` |
| T2_duplicate | 原样再发一次同 `session_id` | 1 | null | 按成功处理，计数不变 |
| T3_empty_sid | `session_id=""` | 2 | `bad_session_id` | extras 只回 `day`+秒数 |
| T4_bad_payload | payload 非 JSON | 2 | `bad_payload` | 同上 |
| T5_component_only | 只 `setComponent`、不 `setPackage` | **0** | null | 1.15.97 起权限放行即接受，包名不再参与判定 |
| T6_quiz | `session_type=quiz` | 0 | null | `new_count` 被置 0，`quizSessions` +1 |
| T7_package_only | 只 `setPackage`、不 `setComponent` | 0 | null | **陷阱：resultCode=0 但 extras 为空，实际被静默丢弃** |

## 实测记录一：守护 1.15.95 / 192（v1 六分支，同签名靠包名校验）

```
T1_valid      => resultCode=0 resultData=null extras={day=2026-11-28(String) today_duration_sec=360(Integer) session_id=...}
T2_duplicate  => resultCode=1 resultData=null extras={day=... today_duration_sec=360(Integer) session_id=...}
T3_empty_sid  => resultCode=2 resultData=bad_session_id extras={day=... today_duration_sec=360(Integer)}
T4_bad_payload=> resultCode=2 resultData=bad_payload     extras={day=... today_duration_sec=360(Integer)}
T5_no_package => resultCode=2 resultData=unauthorized    extras={day=... today_duration_sec=360(Integer) session_id=...}
T6_quiz       => resultCode=0 resultData=null extras={day=... today_duration_sec=480(Integer) session_id=...}
```

## 实测记录二：守护 1.15.97 / 194（v2 七分支，signature permission）

```
T1_valid        => resultCode=0 resultData=null extras={day=2026-11-28(String) today_duration_sec=120(Integer) session_id=...}
T2_duplicate    => resultCode=1 resultData=null extras={day=... today_duration_sec=120(Integer) session_id=...}
T3_empty_sid    => resultCode=2 resultData=bad_session_id extras={day=... today_duration_sec=120(Integer)}
T4_bad_payload  => resultCode=2 resultData=bad_payload     extras={day=... today_duration_sec=120(Integer)}
T5_component_only => resultCode=0 resultData=null extras={day=... today_duration_sec=240(Integer) session_id=...}
T6_quiz         => resultCode=0 resultData=null extras={day=... today_duration_sec=360(Integer) session_id=...}
T7_package_only => resultCode=0 resultData=null extras={<no-extra>}
```

落盘日志（`files/logs/app-2026-11-28.log`）只出现 T1/T5/T6 三条 `session ...` 与 T2 `duplicate`、T3/T4 `invalid session payload via=signature`；T7 完全无记录。当日快照 `sessions=3 quizSessions=1 durationSec=360`，与预期一致。

## 四条必须记住的结论

1. **`resultCode=0` 不等于被接受**。没有权限、或没给 `ComponentName` 时，系统在"无人接收"的情况下同样把 `resultCode` 留在初始值 0，且 extras 为空。判定接受必须是 **`resultCode==0` 且 extras 里拿到 `day`（及接受的会话才有 `session_id`）**；只凭 0 就 `markAccepted()` 会把整批丢事件当成成功。
2. **`ComponentName` 是硬要求，`setPackage` 是可选**。1.15.95 时同签名校验依赖包名，去包名回 `unauthorized`；1.15.97 改 permission 后去包名照样 `accepted`。但去掉 `ComponentName`（只留 `setPackage`+action）从来就匹配不到——Receiver 没有 intent-filter。
3. **权限不足是静默失败**。同签名但 manifest 未声明 `<uses-permission android:name="com.family.screenlock.permission.WORD_REPORT"/>` 的包，广播进不了 `onReceive`，无守护端日志、无异常，只有发送端看到 0 + 空 extras（见下方无权限变体实测）。
4. **`today_duration_sec` 是 `Int`**，用 `getLong()` 读不报错、只静默拿默认值；必须 `getInt()`。

## 无权限变体（验证权限确实生效）

同一份 dex，换一个不声明 `uses-permission` 的 manifest（包名 `com.robb.vikiprobe3`，activity 用全限定类名 `com.robb.vikiprobe.MainActivity`），仍用守护 release keystore 签名安装。实测：七条用例全部 `resultCode=0` + `<no-extra>`，守护端文件日志对应该 `run=` 的 `session` 记录数为 **0**。结论：permission 是真门禁，签名只是拿到权限的门票。

## 已知残留

测试会在守护端 `cfg.word_daily` / `cfg.word_seen` 留下探针 session 与秒数。守护端 `cloud_bound=true` 时会把这两个键从云端状态回写，直接改 `shared_prefs/cfg.xml` **不生效**（重写后启动即被还原），需要从家长面板侧清除，或接受这点小污染。

# 回执探针（ack-probe）

不依赖 Viki Words 主工程，用一个 15 KB 级的小 APK 直接模拟"会话结束上报"，用来验守护 App（`com.family.screenlock`）的 v2 广播通道与回执。**签名必须用守护 App 的 release keystore**，否则同签名校验直接回 `unauthorized`。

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
adb install -r .\build\probe-signed.apk
adb logcat -c
adb shell am start -n com.robb.vikiprobe/.MainActivity
adb logcat -d -s VikiAck:*
```

## 六条分支期望

| 用例 | 构造 | 期望 `resultCode` | 期望 `resultData` |
|---|---|---|---|
| T1_valid | 正常 study session | 0 | null |
| T2_duplicate | 原样再发一次同 `session_id` | 1 | null（按成功） |
| T3_empty_sid | `session_id=""` | 2 | `bad_session_id` |
| T4_bad_payload | payload 非 JSON | 2 | `bad_payload` |
| T5_no_package | 设了 ComponentName 但去掉 `setPackage` | 2 | `unauthorized`（同签名校验要看包名） |
| T6_quiz | `session_type=quiz` | 0 | null，`new_count` 被置 0 |

## 实测记录（2026-11-28，14 Ultra，守护 1.15.95 / versionCode 192）

```
T1_valid      => resultCode=0 resultData=null extras={day=2026-11-28(String) today_duration_sec=360(Integer) session_id=...}
T2_duplicate  => resultCode=1 resultData=null extras={day=... today_duration_sec=360(Integer) session_id=...}
T3_empty_sid  => resultCode=2 resultData=bad_session_id extras={day=... today_duration_sec=360(Integer)}
T4_bad_payload=> resultCode=2 resultData=bad_payload     extras={day=... today_duration_sec=360(Integer)}
T5_no_package => resultCode=2 resultData=unauthorized    extras={day=... today_duration_sec=360(Integer) session_id=...}
T6_quiz       => resultCode=0 resultData=null extras={day=... today_duration_sec=480(Integer) session_id=...}
```

要点：`today_duration_sec` 是 **Int**，用 `getLong()` 读会静默拿不到值（返回默认），必须 `getInt()`。回执延迟 60–140 ms。

落盘快照与日志对得上：两条 study + 两条 quiz 后 `newCards=10 reviewed=32 correct=48 wrong=8 durationSec=480 sessions=4 quizSessions=2 quizSec=240`。

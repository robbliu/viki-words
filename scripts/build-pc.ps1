# Viki Words —— Windows 本机编译脚本（GitHub 只做备份，不再跑 CI）
#
# 用法（PowerShell）：
#   .\scripts\build-pc.ps1
#   .\scripts\build-pc.ps1 -Abi arm64-v8a -Out C:\Users\robb\viki-build\out
#
# 前置（本机已就位，路径可改）：
#   JDK 21 (Temurin)    传 JAVA_HOME，Gradle 自身运行用
#   JBR 21 (JetBrains)  Gradle toolchain 要求 vendor=JETBRAINS，见 gradle/gradle-daemon-jvm.properties
#                       已在 %USERPROFILE%\.gradle\gradle.properties 里用
#                       org.gradle.java.installations.paths 指过去，并关闭 auto-download
#   Android SDK         platforms;android-37.1 + build-tools;36.0.0
#   MinGit              Gradle 配置阶段会调用 git（版本号计算），必须进 PATH
#   keystore            守护端 release keystore，debug 包同签名才能拿到 WORD_REPORT 权限

param(
    [string]$Abi = "arm64-v8a",
    [string]$Out = "C:\Users\robb\viki-build\out",
    # 出包后只保留最近几个 APK，其余物理删除（用户口径：留最近 3 个）
    [int]$KeepApks = 3,
    [string]$JdkHome = "C:\Users\robb\opt\jdk-21.0.13.1+2",
    [string]$SdkHome = "C:\Users\robb\AppData\Local\Android\Sdk",
    [string]$GitHome = "C:\Users\robb\opt\mingit\cmd",
    [string]$GradleBat = "C:\Users\robb\opt\gradle-9.8.0\bin\gradle.bat",
    [string]$Keystore = "C:\Users\robb\viki-build\screen-lock-release.jks",
    # —— 音频闸门（fail-closed，见 docs/viki/docs/音频闸门_SPEC.md）——
    [string]$GatePython = "C:\Users\robb\viki-build\asrvenv\Scripts\python.exe",
    # 默认全跑：静态三层 + 整词听写 + 黄金集回归。缓存命中时增量重听，通常秒级。
    [string]$GateLevels = "L0,L1,L2,L3,L4",
    # 上次整词听写文本；配合 --incremental 只重听「音频比缓存新」的词条
    [string]$GateFromCache = "$env:TEMP\viki_gate_asr\l2_words_us.jsonl",
    [switch]$SkipGate
)

$ErrorActionPreference = "Stop"

$env:JAVA_HOME = $JdkHome
$env:ANDROID_HOME = $SdkHome
$env:PATH = "$GitHome;$env:PATH"

# 同签名：不注入则 debug 包用 AGP 默认 debug keystore，守护端会静默丢弃上报
if (Test-Path $Keystore) {
    $env:VIKI_KEYSTOREPATH = $Keystore
    $env:VIKI_STOREPWD = "ScreenLock2026"
    $env:VIKI_KEYPWD = "ScreenLock2026"
    $env:VIKI_KEYALIAS = "screenlock"
} else {
    Write-Warning "未找到 keystore $Keystore —— 产物将用 debug 默认签名，WORD_REPORT 权限不会授予"
}

$repo = Split-Path $PSScriptRoot -Parent

# 音频闸门：出包前必过，退出码 0 才继续，非 0 中止打包。
# - 默认 L0~L4 全跑。整词听写靠 -GateFromCache + --incremental 增量：只重听「音频文件
#   比缓存新」的词（新增词、重生成的词），其余复用，通常秒级到几分钟。
# - 缓存被删/首次跑会全量听写（约 40 分钟）；想强制全量就传 -GateFromCache ""。
# - 基线只在"确认全过"后用 `gate.py --update-golden` 刷，不许拿它消红。
if (-not $SkipGate) {
    $gate = Join-Path $repo "docs\viki\tools\audio_gate\gate.py"
    if (-not (Test-Path $gate)) {
        throw "缺音频闸门脚本：$gate（闸门不是可选项，确认仓库完整；确需跳过用 -SkipGate）"
    }
    if (-not (Test-Path $GatePython)) {
        throw "闸门 Python 不存在：$GatePython（L0 需 mutagen/imageio-ffmpeg，L3 需 faster-whisper；确需跳过用 -SkipGate）"
    }
    $gateOut = Join-Path $repo "docs\viki\tools\audio_gate\gate_out"
    Write-Host "[gate] 音频闸门 levels=$GateLevels ..." -ForegroundColor Cyan
    $gateArgs = @("--root", $repo, "--levels", $GateLevels, "--out", $gateOut)
    if ($GateFromCache) {
        if (-not (Test-Path $GateFromCache)) {
            throw "整词听写缓存不存在：$GateFromCache（要重新听写就把 -GateFromCache 传空字符串）"
        }
        $gateArgs += @("--from-cache", $GateFromCache, "--incremental")
    }
    & $GatePython $gate @gateArgs
    if ($LASTEXITCODE -ne 0) {
        throw "音频闸门未通过（退出码 $LASTEXITCODE），中止打包。报告：$gateOut\gate_report.md"
    }
}

# —— 字体守门：UI_SPEC §4 硬约束（页面禁写字号字面值 / 只允许 400·700·800 / 旧 token 已删）——
# 纯 stdlib、毫秒级，所以不跟 -SkipGate 联动：它永远跑。
$lint = Join-Path $repo "docs\viki\tools\font_lint\font_lint.py"
if (-not (Test-Path $lint)) { throw "缺字体守门脚本：$lint" }
$lintPy = if (Test-Path $GatePython) { $GatePython } else { "python" }
Write-Host "[font] 字体阶梯守门 ..." -ForegroundColor Cyan
& $lintPy $lint --root $repo
if ($LASTEXITCODE -ne 0) { throw "字体守门未通过（见上方行号；口径 docs/viki/docs/UI_SPEC.md §4）" }

# —— UI 结构守门（批 4-2 三条，纯 stdlib）——
#   1) 按钮高度写死成非令牌数字（如 height = 52.dp）；只允许 56 / 64 / 76
#   2) 手拼「主 + 次」两枚按钮的 Row；应走 VikiPracticeActionBar
#   3) 中文文案里挂 › 文字链（「去看看 ›」）；状态要写状态词
$uilint = Join-Path $repo "docs\viki\tools\ui_lint\ui_lint.py"
if (-not (Test-Path $uilint)) { throw "缺 UI 结构守门脚本：$uilint" }
Write-Host "[ui] 结构守门 ..." -ForegroundColor Cyan
& $lintPy $uilint --root $repo
if ($LASTEXITCODE -ne 0) { throw "UI 结构守门未通过（见上方行号；口径 docs/viki/docs/UI_SPEC.md §6.2 / §6.2.1 / §10）" }

Push-Location $repo
try {
    & $GradleBat :AnkiDroid:assembleFullDebug "-PabiFilter=$Abi" --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Gradle 退出码 $LASTEXITCODE" }
} finally {
    Pop-Location
}

$apk = Join-Path $repo "AnkiDroid\build\outputs\apk\full\debug\AnkiDroid-full-$Abi-debug.apk"
if (-not (Test-Path $apk)) { throw "未找到 APK: $apk" }

New-Item -ItemType Directory -Force -Path $Out | Out-Null
$dest = Join-Path $Out ("viki-{0}-debug-{1}.apk" -f (Get-Date -Format "MMdd-HHmm"), $Abi)
Copy-Item $apk $dest -Force

& "$SdkHome\build-tools\36.0.0\apksigner.bat" verify --print-certs $dest | Select-String "SHA-256"
& "$SdkHome\build-tools\36.0.0\aapt2.exe" dump badging $dest | Select-String "package: name|application-label:"

Get-Item $dest | Select-Object FullName, @{n = "MB"; e = { [math]::Round($_.Length / 1MB, 1) } }

# —— APK 留存策略：只留最近 $KeepApks 个 debug 包，更旧的直接物理删除（不进回收站）——
# 一个 330MB，攒十几个就吃掉 3GB+；C 盘常年告急，所以默认只留 3 个。
$apks = Get-ChildItem -LiteralPath $Out -File -Filter "viki-*-debug-*.apk" |
        Sort-Object LastWriteTime -Descending
$stale = $apks | Select-Object -Skip $KeepApks
if ($stale) {
    $freedMb = 0
    foreach ($a in $stale) {
        try {
            $mb = $a.Length / 1MB
            [System.IO.File]::Delete($a.FullName)
            $freedMb += $mb
            Write-Host ("[clean] 删除旧包 {0}（{1:N0} MB）" -f $a.Name, $mb) -ForegroundColor DarkGray
        } catch {
            Write-Warning ("[clean] 删不掉 {0}：{1}" -f $a.Name, $_.Exception.Message)
        }
    }
    Write-Host ("[clean] 已清理 {0} 个旧包，释放 {1:N0} MB；当前保留 {2} 个" -f $stale.Count, $freedMb, $KeepApks) -ForegroundColor Cyan
} else {
    Write-Host ("[clean] 保留 {0} 个，无需清理" -f $apks.Count) -ForegroundColor DarkGray
}

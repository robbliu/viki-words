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
    [string]$JdkHome = "C:\Users\robb\opt\jdk-21.0.13.1+2",
    [string]$SdkHome = "C:\Users\robb\AppData\Local\Android\Sdk",
    [string]$GitHome = "C:\Users\robb\opt\mingit\cmd",
    [string]$GradleBat = "C:\Users\robb\opt\gradle-9.8.0\bin\gradle.bat",
    [string]$Keystore = "C:\Users\robb\viki-build\screen-lock-release.jks",
    # —— 音频闸门（fail-closed，见 docs/viki/docs/音频闸门_SPEC.md）——
    [string]$GatePython = "C:\Users\robb\viki-build\asrvenv\Scripts\python.exe",
    [string]$GateLevels = "L0,L1,L2",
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

# 音频闸门：出包前必过。默认跑静态三层（L0 资产 / L1 音素 / L2 词典覆盖，1~2 分钟）；
# 整词听写要 1 小时上下，大改/换音色那轮用 -GateLevels "L0,L1,L2,L3,L4" 全跑，
# 全过后再 `gate.py --update-golden` 刷基线。退出码 0 才继续，非 0 中止打包。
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
    & $GatePython $gate --root $repo --levels $GateLevels --out $gateOut
    if ($LASTEXITCODE -ne 0) {
        throw "音频闸门未通过（退出码 $LASTEXITCODE），中止打包。报告：$gateOut\gate_report.md"
    }
}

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

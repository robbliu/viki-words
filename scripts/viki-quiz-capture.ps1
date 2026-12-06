<#
  Viki Words：小测交互真机取证（1206 版）
  用法（PC 上）：
    pwsh -NoProfile -File .\scripts\viki-quiz-capture.ps1 -Apk C:\Users\robb\viki-build\out\viki-xxxx.apk
  步骤：连 adb → 装包 → 起 App → 之后每按一次回车截一张，按 q 结束。
  产物：C:\Users\robb\viki-build\cmp\r9\NN-hhmmss.png + 同名 .xml（控件树）+ run.log
#>
param(
    [Parameter(Mandatory = $true)][string]$Apk,
    [string]$Serial = "192.168.31.85:41241",
    [string]$Adb = "C:\Users\robb\WorkBuddy\2026-10-30-00-08-27\adb-tools\platform-tools\adb.exe",
    [string]$OutDir = "C:\Users\robb\viki-build\cmp\r9"
)

$ErrorActionPreference = "Stop"
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$log = Join-Path $OutDir "run.log"
function Say($m) { $line = "[{0}] {1}" -f (Get-Date -f "HH:mm:ss"), $m; Write-Host $line; Add-Content -Path $log -Value $line }

Say "adb connect $Serial"
& $Adb connect $Serial | Out-Null
$state = (& $Adb -s $Serial get-state) 2>&1
Say "state=$state"
# 锁屏时截不到题面：先确认已解锁
$keyguard = (& $Adb -s $Serial shell dumpsys window policy | Select-String "isKeyguardShowing").ToString()
Say $keyguard
if ($keyguard -match "true") {
    Say "设备还锁着，先解锁再回来按回车"
    Read-Host | Out-Null
}

Say "install $Apk"
& $Adb -s $Serial install -r -d "$Apk" | Tee-Object -Append -FilePath $log

Say "launch"
& $Adb -s $Serial shell am force-stop com.robb.vikiwords.debug | Out-Null
& $Adb -s $Serial shell am start -W -n com.robb.vikiwords.debug/com.ichi2.anki.viki.VikiHomeActivity | Out-Null
Start-Sleep -Seconds 2
# 收起可能挡住题面的通知栏
& $Adb -s $Serial shell cmd statusbar collapse | Out-Null

Say "进入小测，把每一态摆好后按回车截图；输入 q 回车结束"
$n = 0
while ($true) {
    $k = Read-Host "回车截图 / q 结束"
    if ($k -eq "q") { break }
    $n++
    $stamp = Get-Date -f "HHmmss"
    $name = "{0:d2}-{1}" -f $n, $stamp
    $remote = "/sdcard/$name.png"
    & $Adb -s $Serial shell screencap -p $remote | Out-Null
    & $Adb -s $Serial pull $remote (Join-Path $OutDir "$name.png") | Out-Null
    & $Adb -s $Serial shell rm $remote | Out-Null
    (& $Adb -s $Serial shell uiautomator dump /sdcard/ui.xml) | Out-Null
    & $Adb -s $Serial pull /sdcard/ui.xml (Join-Path $OutDir "$name.xml") | Out-Null
    Say "saved $name"
}
Say "done, $n 张"

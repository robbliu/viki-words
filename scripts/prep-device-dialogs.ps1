# 准备真机对比环境：切浅色主题 + 让一枚徽章回到「未告知」状态，好触发新徽章弹层
param(
    [string]$Serial = "192.168.31.84:35671",
    [string]$Adb = "C:\Users\robb\WorkBuddy\2026-10-30-00-08-27\adb-tools\platform-tools\adb.exe",
    [string]$Package = "com.robb.vikiwords.debug",
    [string]$Prefs = "shared_prefs/com.robb.vikiwords.debug_preferences.xml"
)
$ErrorActionPreference = "Stop"
$local = "C:\Users\robb\viki-build\prefs-work.xml"

& $Adb -s $Serial shell am force-stop $Package | Out-Null
Start-Sleep -Milliseconds 800
(& $Adb -s $Serial shell "run-as $Package cat $Prefs") | Set-Content -LiteralPath $local -Encoding UTF8

$t = Get-Content -LiteralPath $local -Raw
if ($t -notmatch 'name="appTheme"') {
    $t = $t.Replace('<map>', "<map>`n    <string name=`"appTheme`">1</string>")
}
$t = $t -replace '\s*<string>days1</string>', ''
Set-Content -LiteralPath $local -Value $t -Encoding UTF8 -NoNewline

& $Adb -s $Serial push $local /data/local/tmp/prefs-work.xml | Out-Null
& $Adb -s $Serial shell "run-as $Package cp /data/local/tmp/prefs-work.xml $Prefs" | Out-Null
& $Adb -s $Serial shell "run-as $Package chmod 660 $Prefs" | Out-Null

($t -split "`n" | Select-String -Pattern 'appTheme|viki_badges|days1|streak1' -Context 0,2) | ForEach-Object { $_.Line }
Write-Output 'prefs patched'

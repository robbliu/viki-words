# 通用：按文案点击真机节点（找不到就报出来，不做盲点）
param(
    [Parameter(Mandatory = $true)][string]$Text,
    [string]$Serial = "192.168.31.84:35671",
    [string]$Adb = "C:\Users\robb\WorkBuddy\2026-10-30-00-08-27\adb-tools\platform-tools\adb.exe",
    [int]$Index = 0
)
$ErrorActionPreference = "Stop"
& $Adb -s $Serial shell rm -f /sdcard/u.xml | Out-Null
& $Adb -s $Serial shell uiautomator dump /sdcard/u.xml | Out-Null
Start-Sleep -Milliseconds 400
$xml = (& $Adb -s $Serial shell cat /sdcard/u.xml) -join "`n"
$nodes = [regex]::Matches($xml, 'text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')
$hits = @()
foreach ($m in $nodes) {
    if ($m.Groups[1].Value -like "*$Text*") {
        $hits += [pscustomobject]@{
            Text = $m.Groups[1].Value
            X = [int](([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2)
            Y = [int](([int]$m.Groups[3].Value + [int]$m.Groups[5].Value) / 2)
        }
    }
}
if ($hits.Count -eq 0) { Write-Output "NOTFOUND $Text"; exit 2 }
$h = $hits[[Math]::Min($Index, $hits.Count - 1)]
& $Adb -s $Serial shell input tap $h.X $h.Y | Out-Null
Write-Output "TAP '$($h.Text)' at $($h.X),$($h.Y)"

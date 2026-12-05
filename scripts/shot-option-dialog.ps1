# 抓 15 单选弹层真机图：设置页 -> 点「每天学几个新词」
param(
    [string]$Serial = "192.168.31.84:35671",
    [string]$Out = "C:\Users\robb\viki\screens\design-diff\dialog-option.png",
    [string]$Adb = "C:\Users\robb\WorkBuddy\2026-10-30-00-08-27\adb-tools\platform-tools\adb.exe",
    [string]$Package = "com.robb.vikiwords.debug",
    [string]$Activity = "com.robb.vikiwords.debug/com.ichi2.anki.viki.VikiHomeActivity"
)
$ErrorActionPreference = "Stop"
function Adb { param([string[]]$ArgList) return ((& $Adb -s $script:Dev @ArgList 2>&1) -join "`n") }
$script:Dev = $Serial

function Get-Nodes {
    Adb @("shell", "rm", "-f", "/sdcard/ui.xml") | Out-Null
    Adb @("shell", "uiautomator", "dump", "/sdcard/ui.xml") | Out-Null
    Start-Sleep -Milliseconds 500
    $tmp = "C:\Users\robb\viki\screens\design-diff\ui-tmp.xml"
    Adb @("pull", "/sdcard/ui.xml", $tmp) | Out-Null
    $doc = New-Object System.Xml.XmlDocument
    $doc.Load($tmp)
    $out = @()
    foreach ($n in $doc.SelectNodes("//node")) {
        if ($n.bounds -match "\[(\-?\d+),(\-?\d+)\]\[(\-?\d+),(\-?\d+)\]") {
            $out += [pscustomobject]@{
                Text = [string]$n.text; Desc = [string]$n.'content-desc'; Cls = [string]$n.class
                X1 = [int]$Matches[1]; Y1 = [int]$Matches[2]; X2 = [int]$Matches[3]; Y2 = [int]$Matches[4]
            }
        }
    }
    return $out
}

function Tap-Text {
    param([string]$Find, [int]$Wait = 1300)
    $nodes = Get-Nodes
    $hit = @($nodes | Where-Object { ($_.Text -like "*$Find*") -or ($_.Desc -like "*$Find*") }) | Select-Object -First 1
    if (-not $hit) { Write-Host "没找到 $Find"; return $false }
    Adb @("shell", "input", "tap", "$([int](($hit.X1 + $hit.X2) / 2))", "$([int](($hit.Y1 + $hit.Y2) / 2))") | Out-Null
    Start-Sleep -Milliseconds $Wait
    return $true
}

Adb @("shell", "am", "force-stop", $Package) | Out-Null
Start-Sleep -Milliseconds 600
Adb @("shell", "input", "keyevent", "224") | Out-Null
Adb @("shell", "wm", "dismiss-keyguard") | Out-Null
Adb @("shell", "am", "start", "-W", "-n", $Activity) | Out-Null
Start-Sleep -Seconds 5

# 底部第 4 个 tab = 设置
Adb @("shell", "input", "tap", "945", "2250") | Out-Null
Start-Sleep -Milliseconds 1600

$ok = Tap-Text "一组取几个词" 1600
if (-not $ok) { throw "设置页没找到「每天学几个新词」" }

Adb @("shell", "screencap", "-p", "/sdcard/_opt.png") | Out-Null
Adb @("pull", "/sdcard/_opt.png", $Out) | Out-Null
Write-Output "saved $Out $((Get-Item $Out).Length)"


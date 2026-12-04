# 设计稿对照截图（design-shots）—— 2026-12-05
#
# 用途：把设计稿对应的每个页面/弹层在真机上截一遍，存到 $OutDir，
#       再由 design-compare.ps1 合成「设计稿 vs 真机」对比图。
#
# 用法：pwsh -File scripts/design-shots.ps1 -Serial 192.168.31.84:32987
#       pwsh -File scripts/design-shots.ps1 -Serial <ip:port> -Only home,quiz

param(
    [string]$Serial = "",
    [string]$OutDir = "C:\Users\robb\viki\screens\design-diff",
    [string]$Adb = "C:\Users\robb\WorkBuddy\2026-10-30-00-08-27\adb-tools\platform-tools\adb.exe",
    [string]$Package = "com.robb.vikiwords.debug",
    [string]$Activity = "com.robb.vikiwords.debug/com.ichi2.anki.viki.VikiHomeActivity",
    [string]$Only = ""
)

$ErrorActionPreference = "Stop"
if (-not (Test-Path $Adb)) { throw "找不到 adb：$Adb" }
if (-not (Test-Path $OutDir)) { New-Item -ItemType Directory -Path $OutDir | Out-Null }

function Adb { param([string[]]$ArgList) return ((& $Adb -s $script:Dev @ArgList 2>&1) -join "`n") }

if ([string]::IsNullOrWhiteSpace($Serial)) {
    $line = (& $Adb devices | Select-String "device$" | Select-Object -First 1)
    if (-not $line) { throw "没有在线设备" }
    $script:Dev = ($line -split "\s+")[0]
} else { $script:Dev = $Serial }

$script:log = New-Object System.Collections.Generic.List[string]
$script:steps = @{}

function Get-Nodes {
    Adb @("shell", "rm", "-f", "/sdcard/ui.xml") | Out-Null
    Adb @("shell", "uiautomator", "dump", "/sdcard/ui.xml") | Out-Null
    Start-Sleep -Milliseconds 500
    $tmp = Join-Path $OutDir "ui.xml"
    Adb @("pull", "/sdcard/ui.xml", $tmp) | Out-Null
    if (-not (Test-Path $tmp)) { return @() }
    $doc = New-Object System.Xml.XmlDocument
    $doc.Load($tmp)
    $out = @()
    foreach ($n in $doc.SelectNodes("//node")) {
        $b = $n.bounds
        if ($b -and $b -match "\[(\-?\d+),(\-?\d+)\]\[(\-?\d+),(\-?\d+)\]") {
            $out += [pscustomobject]@{
                Text = [string]$n.text; Desc = [string]$n.'content-desc'; Cls = [string]$n.class
                Click = ([string]$n.clickable -eq "true")
                X1 = [int]$Matches[1]; Y1 = [int]$Matches[2]; X2 = [int]$Matches[3]; Y2 = [int]$Matches[4]
            }
        }
    }
    return $out
}

function Tap-Text {
    param([string]$Find, [int]$Index = 0, [int]$Wait = 1200)
    $nodes = Get-Nodes
    $hits = @($nodes | Where-Object { ($_.Text -like "*$Find*") -or ($_.Desc -like "*$Find*") })
    if ($hits.Count -eq 0) { return $false }
    $n = $hits[[math]::Min($Index, $hits.Count - 1)]
    $x = [int](($n.X1 + $n.X2) / 2); $y = [int](($n.Y1 + $n.Y2) / 2)
    Adb @("shell", "input", "tap", "$x", "$y") | Out-Null
    Start-Sleep -Milliseconds $Wait
    return $true
}

function Tap-Xy { param([int]$X, [int]$Y, [int]$Wait = 900) Adb @("shell", "input", "tap", "$X", "$Y") | Out-Null; Start-Sleep -Milliseconds $Wait; return $true }

function Swipe-Up { param([int]$Times = 1) for ($i = 0; $i -lt $Times; $i++) { Adb @("shell", "input", "swipe", "540", "1700", "540", "900", "350") | Out-Null; Start-Sleep -Milliseconds 700 } }

function Shot {
    param([string]$Name)
    if ($Only -ne "" -and ($Only -split ",") -notcontains $Name) { return }
    Start-Sleep -Milliseconds 700
    $p = Join-Path $OutDir ("$Name.png")
    # exec-out 的二进制过 PowerShell 管道会被按字符串解码，必须落盘再 pull
    Adb @("shell", "screencap", "-p", "/sdcard/_shot.png") | Out-Null
    Adb @("pull", "/sdcard/_shot.png", $p) | Out-Null
    $ok = (Test-Path $p) -and ((Get-Item $p).Length -gt 10000)
    $script:log.Add(("{0}`t{1}" -f $Name, $(if ($ok) { "ok" } else { "FAIL" })))
    Write-Host "$Name -> $(if ($ok) { 'ok' } else { 'FAIL' })"
}

function Restart-App {
    Adb @("shell", "am", "force-stop", $Package) | Out-Null
    Start-Sleep -Milliseconds 600
    Adb @("shell", "am", "start", "-W", "-n", $Activity) | Out-Null
    Start-Sleep -Seconds 6
}

# ---------- 开始 ----------
Adb @("shell", "input", "keyevent", "224") | Out-Null
Adb @("shell", "wm", "dismiss-keyguard") | Out-Null
Restart-App

Shot "home"

# 词书页（底部导航「词书」）
if (Tap-Xy 405 2250 1600) {
    Shot "library"
    # 搜索空态：点搜索框输入乱码
    $nodes = Get-Nodes
    $box = @($nodes | Where-Object { $_.Cls -like "*EditText*" }) | Select-Object -First 1
    if ($box) {
        Tap-Xy ([int](($box.X1 + $box.X2) / 2)) ([int](($box.Y1 + $box.Y2) / 2)) 800
        Adb @("shell", "input", "text", "zzqq") | Out-Null
        Start-Sleep -Milliseconds 1500
        Shot "search-empty"
        Adb @("shell", "input", "keyevent", "4") | Out-Null
        Start-Sleep -Milliseconds 500
        $c = Get-Nodes
        $clr = @($c | Where-Object { $_.Desc -like "*清除*" -or $_.Text -like "*×*" }) | Select-Object -First 1
        if ($clr) { Tap-Xy ([int](($clr.X1 + $clr.X2) / 2)) ([int](($clr.Y1 + $clr.Y2) / 2)) 700 }
        Adb @("shell", "input", "keyevent", "4") | Out-Null
        Start-Sleep -Milliseconds 600
    }
} else { $script:log.Add("library`tNAV_FAIL") }

# 错题本
if (Tap-Xy 280 790 1600) { Shot "wrongbook"; Adb @("shell", "input", "keyevent", "4") | Out-Null; Start-Sleep -Milliseconds 900 }
else { $script:log.Add("wrongbook`tNAV_FAIL") }

# 我的词本
if (Tap-Xy 790 790 1600) {
    Shot "favorites"
    # 点第一本进词表详情
    $nodes = Get-Nodes
    $book = @($nodes | Where-Object { $_.Click -and $_.Text -and $_.Text -notmatch "词书|返回|首页|报告|设置" }) | Select-Object -Skip 2 -First 1
    if ($book) {
        Tap-Xy ([int](($book.X1 + $book.X2) / 2)) ([int](($book.Y1 + $book.Y2) / 2)) 1800
        Shot "bookdetail"
        Adb @("shell", "input", "keyevent", "4") | Out-Null; Start-Sleep -Milliseconds 800
    }
    Adb @("shell", "input", "keyevent", "4") | Out-Null; Start-Sleep -Milliseconds 800
} else { $script:log.Add("favorites`tNAV_FAIL") }

# 报告页
if (Tap-Xy 675 2250 1600) {
    Shot "report"
    Tap-Text "徽章" 0 1500
    Shot "badges"
    Adb @("shell", "input", "keyevent", "4") | Out-Null; Start-Sleep -Milliseconds 800
} else { $script:log.Add("report`tNAV_FAIL") }

# 设置页
if (Tap-Xy 945 2250 1600) {
    Shot "settings"
    Swipe-Up 1
    Shot "settings-2"
    Swipe-Up 1
    Shot "settings-3"
    Adb @("shell", "input", "keyevent", "4") | Out-Null; Start-Sleep -Milliseconds 600
} else { $script:log.Add("settings`tNAV_FAIL") }

# 首页 → 开始学习 → 正面 / 背面 / 音节
Restart-App
if (Tap-Text "开始学习" 0 2600) {
    Shot "learn-front"
    Tap-Text "看释义" 0 1500
    Shot "learn-back"
    # 点一个音节块（听音节）
    $nodes = Get-Nodes
    $chip = @($nodes | Where-Object { $_.Text -match "^[a-z]{1,4}$" }) | Select-Object -First 1
    if ($chip) { Tap-Xy ([int](($chip.X1 + $chip.X2) / 2)) ([int](($chip.Y1 + $chip.Y2) / 2)) 1200 }
    # 退出确认弹窗
    Tap-Text "退出" 0 900
    Shot "dialog-exit"
    Tap-Text "接着学" 0 800
} else { $script:log.Add("learn-front`tNAV_FAIL") }

# 小测选型页
Restart-App
if (Tap-Text "随手练一练" 0 2200) {
    Shot "quiz-chooser"
    # 我的词本 ▾ 弹层
    if (Tap-Text "我的词本" 0 900) { Shot "sheet-book"; Adb @("shell", "input", "keyevent", "4") | Out-Null; Start-Sleep -Milliseconds 700 }
    # 开考 → 第一题（题型随记忆，多截两题）
    if (Tap-Text "开始小测" 0 3000) {
        Shot "quiz-q1"
    }
} else { $script:log.Add("quiz-chooser`tNAV_FAIL") }

Adb @("shell", "am", "force-stop", $Package) | Out-Null
Adb @("shell", "am", "start", "-W", "-n", $Activity) | Out-Null

$script:log | Set-Content -Path (Join-Path $OutDir "shots.log") -Encoding UTF8
Write-Host ("完成，{0} 张；日志 {1}" -f $script:log.Count, (Join-Path $OutDir "shots.log"))



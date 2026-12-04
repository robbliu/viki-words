# 设计稿对照截图 v2（带前台/页面校验，失败自动重试）—— 2026-12-05
#
# 上一版问题：某些页（错题本/收藏/报告/徽章）截到的是桌面或屏幕守护，
# 因为返回键按多了会退出 App，后续点击全打在桌面上。本版每页都：
#   1) 冷启动 App  2) 依次点击  3) dump 校验期望文案  4) 校验通过才截图
# 每页最多重试 3 次。
#
# 用法：pwsh -File scripts/design-shots.ps1 -Serial 192.168.31.84:32987
#       pwsh -File scripts/design-shots.ps1 -Serial <ip:port> -Only report,badges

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

function Get-Nodes {
    Adb @("shell", "rm", "-f", "/sdcard/ui.xml") | Out-Null
    Adb @("shell", "uiautomator", "dump", "/sdcard/ui.xml") | Out-Null
    Start-Sleep -Milliseconds 450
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
                X1 = [int]$Matches[1]; Y1 = [int]$Matches[2]; X2 = [int]$Matches[3]; Y2 = [int]$Matches[4]
            }
        }
    }
    return $out
}

function Page-Has {
    param([string]$Needle)
    $nodes = Get-Nodes
    $all = ($nodes | ForEach-Object { "$($_.Text)|$($_.Desc)" }) -join "`n"
    return ($all -like "*$Needle*")
}

function Tap-Text {
    param([string]$Find, [int]$Wait = 1300)
    $nodes = Get-Nodes
    $hit = @($nodes | Where-Object { ($_.Text -like "*$Find*") -or ($_.Desc -like "*$Find*") }) | Select-Object -First 1
    if (-not $hit) { return $false }
    Adb @("shell", "input", "tap", "$([int](($hit.X1 + $hit.X2) / 2))", "$([int](($hit.Y1 + $hit.Y2) / 2))") | Out-Null
    Start-Sleep -Milliseconds $Wait
    return $true
}

function Tap-Xy { param([int]$X, [int]$Y, [int]$Wait = 1200) Adb @("shell", "input", "tap", "$X", "$Y") | Out-Null; Start-Sleep -Milliseconds $Wait }

function Shot-Save {
    param([string]$Name)
    $p = Join-Path $OutDir ("$Name.png")
    Adb @("shell", "screencap", "-p", "/sdcard/_shot.png") | Out-Null
    Adb @("pull", "/sdcard/_shot.png", $p) | Out-Null
    return ((Test-Path $p) -and ((Get-Item $p).Length -gt 20000))
}

function Start-Fresh {
    Adb @("shell", "am", "force-stop", $Package) | Out-Null
    Start-Sleep -Milliseconds 500
    Adb @("shell", "input", "keyevent", "224") | Out-Null
    Adb @("shell", "wm", "dismiss-keyguard") | Out-Null
    Adb @("shell", "am", "start", "-W", "-n", $Activity) | Out-Null
    Start-Sleep -Seconds 5
    $top = Adb @("shell", "dumpsys", "activity", "activities")
    return ($top -match "topResumedActivity=.*$([regex]::Escape($Package))")
}

$pages = @(
    @{ n = "home";          expect = "今日目标";   nav = { } },
    @{ n = "library";       expect = "在学";       nav = { Tap-Xy 405 2250 1800 } },
    @{ n = "search-empty";  expect = "没找到";     nav = {
            Tap-Xy 405 2250 1600
            Tap-Xy 340 455 700
            Adb @("shell", "input", "text", "xyz") | Out-Null
            Start-Sleep -Milliseconds 1800
            Adb @("shell", "input", "keyevent", "111") | Out-Null
            Start-Sleep -Milliseconds 900
        } },
    @{ n = "wrongbook";     expect = "毕业";       nav = { Tap-Xy 405 2250 1600; Tap-Xy 280 790 1800 } },
    @{ n = "favorites";     expect = "我的收藏";   nav = { Tap-Xy 405 2250 1600; Tap-Xy 790 790 1800 } },
    @{ n = "bookdetail";    expect = "全书";       nav = { Tap-Xy 405 2250 1600; Tap-Xy 350 1125 2000 } },
    @{ n = "report";        expect = "学习记录";   nav = { Tap-Xy 675 2250 1600 } },
    @{ n = "badges";        expect = "坚持";       nav = { Tap-Xy 675 2250 1600; Adb @("shell", "input", "swipe", "540", "1800", "540", "700", "300") | Out-Null; Start-Sleep -Milliseconds 900; Tap-Text "成就徽章" 1600 } },
    @{ n = "settings";      expect = "每天学习时长"; nav = { Tap-Xy 945 2250 1600 } },
    @{ n = "settings-2";    expect = "题目难度";   nav = { Tap-Xy 945 2250 1400; Adb @("shell", "input", "swipe", "540", "1800", "540", "900", "350") | Out-Null; Start-Sleep -Milliseconds 900 } },
    @{ n = "settings-3";    expect = "关于";       nav = { Tap-Xy 945 2250 1400; Adb @("shell", "input", "swipe", "540", "1800", "540", "900", "350") | Out-Null; Start-Sleep -Milliseconds 700; Adb @("shell", "input", "swipe", "540", "1800", "540", "900", "350") | Out-Null; Start-Sleep -Milliseconds 900 } },
    @{ n = "learn-front";   expect = "看释义";     nav = { Tap-Text "开始学习" 3000 } },
    @{ n = "learn-back";    expect = "记住了";     nav = { Tap-Text "开始学习" 3000; Tap-Text "看释义" 1800 } },
    @{ n = "dialog-exit";   expect = "要走了";     nav = { Tap-Text "开始学习" 3000; Tap-Xy 95 200 1400 } },
    @{ n = "quiz-chooser";  expect = "选题型";     nav = { Tap-Text "随手练一练" 2500 } },
    @{ n = "sheet-book";    expect = "选一本词本"; nav = { Tap-Text "随手练一练" 2500; Tap-Xy 900 470 1300 } },
    @{ n = "quiz-q1";       expect = "答";         nav = { Tap-Text "随手练一练" 2500; Tap-Text "开始小测" 3200 } }
)

$log = New-Object System.Collections.Generic.List[string]
foreach ($p in $pages) {
    if ($Only -ne "" -and (($Only -split ",").Trim() -notcontains $p.n)) { continue }
    $done = $false
    for ($attempt = 1; $attempt -le 3 -and -not $done; $attempt++) {
        if (-not (Start-Fresh)) { Start-Sleep -Seconds 3; continue }
        & $p.nav
        Start-Sleep -Milliseconds 800
        if (Page-Has $p.expect) {
            if (Shot-Save $p.n) { $done = $true; Write-Host "$($p.n) ok (attempt $attempt)"; break }
        }
        Write-Host "$($p.n) 第 $attempt 次未通过（期望「$($p.expect)」）"
        Start-Sleep -Milliseconds 800
    }
    $log.Add(("{0}`t{1}" -f $p.n, $(if ($done) { "ok" } else { "FAIL" })))
}

Adb @("shell", "am", "force-stop", $Package) | Out-Null
Start-Sleep -Milliseconds 500
Adb @("shell", "am", "start", "-W", "-n", $Activity) | Out-Null

$log | Set-Content -Path (Join-Path $OutDir "shots.log") -Encoding UTF8
Write-Host "---"
$log | ForEach-Object { Write-Host $_ }

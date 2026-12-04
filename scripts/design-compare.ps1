# 设计稿 vs 真机 对比图合成 —— 2026-12-05
# 左：设计稿（v15 稿，1080x2400）  右：真机截图（design-shots.ps1 采）
# 输出 C:\Users\robb\viki\screens\design-diff\compare\NN-名字.png
param(
    [string]$ShotDir = "C:\Users\robb\viki\screens\design-diff",
    [string]$DesignDir = "C:\Users\robb\viki\anki-fork\docs\viki\design\mockups",
    [string]$OutDir = "C:\Users\robb\viki\screens\design-diff\compare",
    [int]$ContentH = 1180,
    [int]$DesignW = 520
)
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing
if (-not (Test-Path $OutDir)) { New-Item -ItemType Directory -Path $OutDir | Out-Null }

# name, designFile, cropRect(x,y,w,h) 或 $null=整图, note
$pairs = @(
    @{ n = "01-home";          f = "ref-01-home.png";        r = $null;                          t = "首页（v15 无首页稿，用 01 概念稿对照）" },
    @{ n = "02-books";         f = "v15-books.png";          r = $null;                          t = "词书（北京版/百词斩分组）" },
    @{ n = "03-search-empty";  f = "v15-search-empty.png";   r = $null;                          t = "词书 · 搜索无结果" },
    @{ n = "04-wrongbook";     f = "v15-wrongbook.png";      r = $null;                          t = "错题本" },
    @{ n = "05-favorites";     f = "v15-favorites.png";      r = $null;                          t = "我的收藏（我的词本）" },
    @{ n = "06-bookdetail";    f = "v15-bookdetail.png";     r = $null;                          t = "词表详情（一本词书的词表）" },
    @{ n = "07-report";        f = "v15-report.png";         r = $null;                          t = "学习记录 / 报告" },
    @{ n = "08-badges";        f = "v15-badges.png";         r = $null;                          t = "成就徽章" },
    @{ n = "09-settings";      f = "v15-settings.png";       r = $null;                          t = "设置" },
    @{ n = "10-learn-front";   f = "v15-learn-a.png";        r = $null;                          t = "学习卡 · 正面（认词）" },
    @{ n = "11-learn-back";    f = "v15-learn-b.png";        r = $null;                          t = "学习卡 · 背面（释义/例句）" },
    @{ n = "12-quiz-chooser";  f = "v15-quiz.png";           r = $null;                          t = "小测 · 选题型" },
    @{ n = "13-sheet-book";    f = "v15-popups.png";         r = @(552, 1212, 552, 1212);        t = "弹层 · 选一本词本" },
    @{ n = "14-dialog-exit";   f = "v15-popups.png";         r = @(552, 0, 552, 1212);           t = "弹层 · 还没学完要走吗" },
    @{ n = "15-sheet-option";  f = "v15-popups.png";         r = @(0, 0, 552, 1212);             t = "弹层 · 设置项选择（每天学几个新词）" },
    @{ n = "16-dialog-badge";  f = "v15-popups.png";         r = @(0, 1212, 552, 1212);          t = "弹层 · 新徽章点亮" }
)

$shotMap = @{
    "01-home"         = "home"
    "02-books"        = "library"
    "03-search-empty" = "search-empty"
    "04-wrongbook"    = "wrongbook"
    "05-favorites"    = "favorites"
    "06-bookdetail"   = "bookdetail"
    "07-report"       = "report"
    "08-badges"       = "badges"
    "09-settings"     = "settings"
    "10-learn-front"  = "learn-front"
    "11-learn-back"   = "learn-back"
    "12-quiz-chooser" = "quiz-chooser"
    "13-sheet-book"   = "sheet-book"
    "14-dialog-exit"  = "dialog-exit"
}

function Draw-Pair {
    param($item)
    $shotName = $shotMap[$item.n]
    if (-not $shotName) { $shotName = $item.n }
    if ($item.n -eq "06-bookdetail") { $shotName = "bookdetail" }
    $shotPath = Join-Path $ShotDir ("{0}.png" -f $shotName)
    $designPath = Join-Path $DesignDir $item.f
    if (-not (Test-Path $designPath)) { Write-Host "$($item.n): 设计稿缺失 $($item.f)"; return }
    $hasShot = Test-Path $shotPath

    $src = [System.Drawing.Image]::FromFile($designPath)
    $crop = $null
    if ($item.r) {
        $r = $item.r
        $crop = New-Object System.Drawing.Bitmap $r[2], $r[3]
        $g0 = [System.Drawing.Graphics]::FromImage($crop)
        $g0.DrawImage($src, (New-Object System.Drawing.Rectangle 0, 0, $r[2], $r[3]), (New-Object System.Drawing.Rectangle $r[0], $r[1], $r[2], $r[3]), [System.Drawing.GraphicsUnit]::Pixel)
        $g0.Dispose()
        $src.Dispose()
        $designImg = $crop
    } else { $designImg = $src }

    $shotImg = if ($hasShot) { [System.Drawing.Image]::FromFile($shotPath) } else { $null }

    $dh = $ContentH
    $dw = [int]($designImg.Width * $dh / $designImg.Height)
    $sh = $ContentH
    $sw = if ($shotImg) { [int]($shotImg.Width * $sh / $shotImg.Height) } else { $dw }

    $padX = 24; $headerH = 74; $gap = 18
    $W = $dw + $gap + $sw + $padX * 2
    $H = $headerH + $dh + 70

    $bmp = New-Object System.Drawing.Bitmap $W, $H
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = 'HighQuality'
    $g.InterpolationMode = 'HighQualityBicubic'
    $g.Clear([System.Drawing.Color]::FromArgb(250, 246, 240))

    $fTitle = New-Object System.Drawing.Font("Microsoft YaHei", 17, [System.Drawing.FontStyle]::Bold)
    $fTag = New-Object System.Drawing.Font("Microsoft YaHei", 12.5)
    $fBold = New-Object System.Drawing.Font("Microsoft YaHei", 13, [System.Drawing.FontStyle]::Bold)
    $brText = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(58, 44, 32))
    $brSub = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(140, 124, 108))
    $brOrange = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(232, 106, 42))
    $brGray = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(150, 150, 150))

    $g.DrawString($item.t, $fTitle, $brText, [single]$padX, [single]10)
    $g.DrawString("设计稿 v15", $fBold, $brOrange, [single]$padX, [single]46)
    $g.DrawString("真机 2026-12-05", $fBold, $brGray, [single]($padX + $dw + $gap), [single]46)

    $g.DrawImage($designImg, $padX, $headerH, $dw, $dh)
    if ($shotImg) {
        $g.DrawImage($shotImg, ($padX + $dw + $gap), $headerH, $sw, $sh)
    } else {
        $g.DrawString("（此页未采到真机图）", $fTag, $brSub, [single]($padX + $dw + $gap + 20), [single]($headerH + 40))
    }

    $g.DrawString("左＝设计稿　右＝真机（同一台 1080×2400，暗色主题）", $fTag, $brSub, [single]$padX, [single]($headerH + $dh + 16))
    $g.Dispose()

    $out = Join-Path $OutDir ("{0}.png" -f $item.n)
    $bmp.Save($out, [System.Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose(); $designImg.Dispose(); if ($shotImg) { $shotImg.Dispose() }
    Write-Host ("{0} -> {1}x{2}" -f $item.n, $W, $H)
}

foreach ($p in $pairs) { Draw-Pair $p }
Write-Host "完成：$OutDir"


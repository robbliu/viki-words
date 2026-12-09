param(
    [string]$Out = "C:\Users\robb\viki-build\shot1209\audit\词性徽标统一_前后对比_1210.png"
)
Add-Type -AssemblyName System.Drawing

$audit = "C:\Users\robb\viki-build\shot1209\audit"
$items = @(
    @{ File = "q9.png";        Num = "1"; Title = "改前：拼写题题面"; Note = "「动词 加入，成为……的一员；参加」纯文本，词性跟释义糊在一起" },
    @{ File = "s2_q.png";      Num = "2"; Title = "改后：拼写题题面"; Note = "词性是浅黄小色块，正文只剩释义（through / 介词）" },
    @{ File = "r8_choice2.png"; Num = "3"; Title = "改后：选择题四个选项"; Note = "每个选项都带色块；一词多性出现两个色块（动词 名词）" },
    @{ File = "r2_card.png";   Num = "4"; Title = "基准：学习卡背面"; Note = "色块 + 正文就是照卡片这套样式统一的" }
)

$panelW = 430
$imgH = 2400
$imgW = 1080
$panelH = [int]($panelW * $imgH / $imgW)
$capH = 118
$topH = 96
$gap = 26
$pad = 34

$totalW = $pad * 2 + $panelW * $items.Count + $gap * ($items.Count - 1)
$totalH = $topH + $panelH + $capH + 150

$bmp = New-Object System.Drawing.Bitmap $totalW, $totalH
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode = 'AntiAlias'
$g.InterpolationMode = 'HighQualityBicubic'
$g.TextRenderingHint = 'ClearTypeGridFit'
$bg = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(250, 246, 240))
$g.FillRectangle($bg, 0, 0, $totalW, $totalH)

$fontTitle = New-Object System.Drawing.Font "Microsoft YaHei", 20, ([System.Drawing.FontStyle]::Bold)
$fontCap = New-Object System.Drawing.Font "Microsoft YaHei", 12, ([System.Drawing.FontStyle]::Bold)
$fontNote = New-Object System.Drawing.Font "Microsoft YaHei", 10.5
$fontFoot = New-Object System.Drawing.Font "Microsoft YaHei", 11
$brushDark = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(58, 42, 30))
$brushSub = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(110, 92, 78))
$brushOrange = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(247, 128, 62))

$g.DrawString("词性中文化统一：题目/选项补上卡片那套浅黄词性色块", $fontTitle, $brushDark, $pad, 28)

$penBorder = New-Object System.Drawing.Pen ([System.Drawing.Color]::FromArgb(224, 210, 196)), 2
$x = $pad
foreach ($it in $items) {
    $img = [System.Drawing.Image]::FromFile((Join-Path $audit $it.File))
    $g.DrawImage($img, $x, $topH, $panelW, $panelH)
    $g.DrawRectangle($penBorder, $x, $topH, $panelW - 1, $panelH - 1)

    # 编号圈
    $bx = $x + 14
    $by = $topH + 14
    $bw = 44
    $g.FillEllipse($brushOrange, $bx, $by, $bw, $bw)
    $fontNum = New-Object System.Drawing.Font "Microsoft YaHei", 15, ([System.Drawing.FontStyle]::Bold)
    $sz = $g.MeasureString($it.Num, $fontNum)
    $g.DrawString($it.Num, $fontNum, [System.Drawing.Brushes]::White, $bx + ($bw - $sz.Width) / 2, $by + ($bw - $sz.Height) / 2)

    $cy = $topH + $panelH + 12
    $g.DrawString("$($it.Num)  $($it.Title)", $fontCap, $brushDark, $x, $cy)
    $rect = New-Object System.Drawing.RectangleF $x, ($cy + 26), ($panelW - 6), 80
    $g.DrawString($it.Note, $fontNote, $brushSub, $rect)

    $img.Dispose()
    $x += $panelW + $gap
}

$fy = $topH + $panelH + $capH + 14
$g.DrawLine($penBorder, $pad, $fy, ($totalW - $pad), $fy)
$lines = @(
    "· 真机截图：1080×2400，包 viki-1210-0034-debug（Android 真机 192.168.31.94，非模拟器）",
    "· 改前那屏是这一版的上一包（viki-1210-0010），同一台机、同一个词（join），只差这一处样式",
    "· 词性来源不再依赖 pos 字段：join/bank/through 这类数据把 v  ./n. 写进了释义，按中文词性从释义里切",
    "· 一词多词性（farm 名词+动词、through 介词、south 形容词+名词）会出多个色块，正文按「；」串回去"
)
$yy = $fy + 12
foreach ($l in $lines) {
    $g.DrawString($l, $fontFoot, $brushSub, $pad, $yy)
    $yy += 28
}

$g.Dispose()
$bmp.Save($Out, [System.Drawing.Imaging.ImageFormat]::Png)
$bmp.Dispose()
"已写入 $Out"

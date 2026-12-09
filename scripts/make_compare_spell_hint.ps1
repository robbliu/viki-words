param(
    [string]$Out = "C:\Users\robb\viki-build\shot1209\audit\拼写首字母提示_前后对比_1210.png"
)
Add-Type -AssemblyName System.Drawing

$audit = "C:\Users\robb\viki-build\shot1209\audit"
$items = @(
    @{ File = "r3_spell_experience.png"; Num = "1"; Title = "改前：输入格预填首字母"; Note = "第 1 格灰字「e」是系统给的，只让敲 9 个字母（0/9）；首字母不用自己写" },
    @{ File = "s1.png";                 Num = "2"; Title = "改后：同词、格子全空";   Note = "experience 十格全空、0/10；题面仍留「首字母 e · 10 个字母 · 4 个音节」" },
    @{ File = "p1.png";                 Num = "3"; Title = "改后：换一个词同样空";   Note = "south 五格全空、0/5；提示只在题面文字里，格内不预填" }
)

$panelW = 430
$imgW = 1080
$imgH = 2400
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

$fontTitle = New-Object System.Drawing.Font "Microsoft YaHei", 19, ([System.Drawing.FontStyle]::Bold)
$fontCap = New-Object System.Drawing.Font "Microsoft YaHei", 12, ([System.Drawing.FontStyle]::Bold)
$fontNote = New-Object System.Drawing.Font "Microsoft YaHei", 10.5
$fontFoot = New-Object System.Drawing.Font "Microsoft YaHei", 11
$brushDark = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(58, 42, 30))
$brushSub = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(110, 92, 78))
$brushOrange = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(247, 128, 62))

$g.DrawString("拼写题：首字母只提示在题面，输入格不再预填", $fontTitle, $brushDark, $pad, 28)

$penBorder = New-Object System.Drawing.Pen ([System.Drawing.Color]::FromArgb(224, 210, 196)), 2
$x = $pad
foreach ($it in $items) {
    $img = [System.Drawing.Image]::FromFile((Join-Path $audit $it.File))
    $g.DrawImage($img, $x, $topH, $panelW, $panelH)
    $g.DrawRectangle($penBorder, $x, $topH, $panelW - 1, $panelH - 1)

    $bx = $x + 14
    $by = $topH + 14
    $bw = 44
    $g.FillEllipse($brushOrange, $bx, $by, $bw, $bw)
    $fontNum = New-Object System.Drawing.Font "Microsoft YaHei", 15, ([System.Drawing.FontStyle]::Bold)
    $sz = $g.MeasureString($it.Num, $fontNum)
    $g.DrawString($it.Num, $fontNum, [System.Drawing.Brushes]::White, $bx + ($bw - $sz.Width) / 2, $by + ($bw - $sz.Height) / 2)

    $cy = $topH + $panelH + 12
    $g.DrawString("$($it.Num)  $($it.Title)", $fontCap, $brushDark, $x, $cy)
    $rect = New-Object System.Drawing.RectangleF $x, ($cy + 26), ($panelW - 6), 90
    $g.DrawString($it.Note, $fontNote, $brushSub, $rect)

    $img.Dispose()
    $x += $panelW + $gap
}

$fy = $topH + $panelH + $capH + 14
$g.DrawLine($penBorder, $pad, $fy, ($totalW - $pad), $fy)
$lines = @(
    "· 全部真机截图：1080×2400，包 viki-1210-0142-debug（Android 真机，非模拟器）",
    "· 第 1 栏是旧包（1210-0118 之前）同词实录；第 2、3 栏是新包现拍",
    "· 判对口径仍是整词比对：首字母不再抵扣，用户必须从第 1 个字母敲到最后一个",
    "· 听写（听音写单词）沿用同一套字母格，行为一致；拼写/听写题面的词性徽标仍保留（无候选集可排除）"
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

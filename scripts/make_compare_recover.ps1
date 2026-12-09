param(
    [string]$Out = "C:\Users\robb\viki-build\shot1209\audit\找回页答案泄漏_前后对比_1210.png"
)
Add-Type -AssemblyName System.Drawing

$audit = "C:\Users\robb\viki-build\shot1209\audit"
$items = @(
    @{ File = "s17_recover.png";     Num = "1"; Title = "改前：一进找回页"; Note = "三格已填满 aaa——刚设完密码写的答案被明文带回，点提交直接过" },
    @{ File = "s18_recover_empty.png"; Num = "2"; Title = "改后：一进找回页"; Note = "三格全空，必须重新作答" },
    @{ File = "s19_wrong.png";      Num = "3"; Title = "改后：乱答提交"; Note = "红字「答案不对，再想想」，不放行" },
    @{ File = "s20_recovered.png";  Num = "4"; Title = "改后：答对→重设完成"; Note = "答对 aaa 才进重设密码，两遍一致后回 HUB「新密码已生效」" }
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

$g.DrawString("家长密码「找回密码」：进屏不再回填上一步的密保答案", $fontTitle, $brushDark, $pad, 28)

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
    $rect = New-Object System.Drawing.RectangleF $x, ($cy + 26), ($panelW - 6), 80
    $g.DrawString($it.Note, $fontNote, $brushSub, $rect)

    $img.Dispose()
    $x += $panelW + $gap
}

$fy = $topH + $panelH + $capH + 14
$g.DrawLine($penBorder, $pad, $fy, ($totalW - $pad), $fy)
$lines = @(
    "· 真机截图：1080×2400，包 viki-1210-0054-debug（Android 真机 192.168.31.94，非模拟器）",
    "· 第 1 栏是同机上一包（0034）进入找回页的实录，属真实缺陷证据，不是摆拍",
    "· 根因：answers 是整屏共享状态，restart(RECOVER_QA) 没清空；已在 restart() 里重置为空串",
    "· 完整链路已跑通：空 → 乱答报错 → 答对 aaa → 重设 1234 两遍 → 新密码已生效；1234 复验仍可解锁"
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

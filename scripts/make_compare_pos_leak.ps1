param(
    [string]$Out = "C:\Users\robb\viki-build\shot1209\audit\选项词性泄漏与长释义断行_前后对比_1210.png"
)
Add-Type -AssemblyName System.Drawing

$audit = "C:\Users\robb\viki-build\shot1209\audit"
$items = @(
    @{ File = "r8_choice2.png";     Num = "1"; Title = "改前：英→中题面"; Note = "单词下面挂「动词」徽标，四个选项都是中文释义——名词义的选项一眼就能排掉" },
    @{ File = "g1.png";             Num = "2"; Title = "改后：英→中题面"; Note = "题面只剩单词 + 「选出正确的中文意思」，词性不再露；选项徽标上移，through 长释义两行完整" },
    @{ File = "h2_reveal.png";      Num = "3"; Title = "改后：长释义选项"; Note = "「（一次）经历，感受，体验」单行放下，不再断成「感 / 受」" },
    @{ File = "i2_cnen_reveal.png"; Num = "4"; Title = "其他题型：看中文选英文"; Note = "题面中文保留词性徽标（选项是英文单词、不带词性标注），布局未受影响" }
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

$fontTitle = New-Object System.Drawing.Font "Microsoft YaHei", 19, ([System.Drawing.FontStyle]::Bold)
$fontCap = New-Object System.Drawing.Font "Microsoft YaHei", 12, ([System.Drawing.FontStyle]::Bold)
$fontNote = New-Object System.Drawing.Font "Microsoft YaHei", 10.5
$fontFoot = New-Object System.Drawing.Font "Microsoft YaHei", 11
$brushDark = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(58, 42, 30))
$brushSub = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(110, 92, 78))
$brushOrange = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(247, 128, 62))

$g.DrawString("英→中选择题不再露词性；长释义选项不再断在词中间", $fontTitle, $brushDark, $pad, 28)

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
    "· 全部真机截图：1080×2400，包 viki-1210-0118-debug（Android 真机 192.168.31.94，非模拟器）",
    "· 第 1 栏是上一包（1210-0054）的实录，同一台机；其余三栏是 0118 包现拍",
    "· 查过的题型：听音辨义（题面只有喇叭，答后才出单词）、看图选词、例句填空、拼写/听写/乱序/音节（无候选集）",
    "· 看中文选英文保留词性：选项是英文单词、不带词性标注，不存在用徽标排除选项的路径"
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

param(
    [string]$Repo = 'C:\Users\robb\viki\anki-fork',
    [int]$ScreenW = 411,      # 1080px @420dpi → 411dp
    [int]$Edge = 20,          # dims.screenEdge
    [int]$CardPadH = 17,      # dims.cardPaddingH
    [string]$Out = 'C:\Users\robb\viki-build\out\text_fit_report.txt'
)
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

# ---------------------------------------------------------------- 字宽模型
# CJK/全角 = 1.0em；ASCII 大写字与数字 ≈ 0.56；小写 ≈ 0.52；空格 0.3
function Get-EmWidth([string]$s) {
    if ([string]::IsNullOrEmpty($s)) { return 0.0 }
    # 模板插值按 2 个数字宽估算，避免把 ${...} 的源码当正文
    $s = [regex]::Replace($s, '\$\{[^}]*\}', '88')
    $w = 0.0
    foreach ($ch in $s.ToCharArray()) {
        $c = [int]$ch
        if ($c -ge 0x4E00 -and $c -le 0x9FFF) { $w += 1.0 }
        elseif ($c -ge 0x3000 -and $c -le 0x303F) { $w += 1.0 }
        elseif ($c -ge 0xFF00 -and $c -le 0xFFEF) { $w += 1.0 }
        elseif ($ch -eq ' ') { $w += 0.30 }
        elseif ($c -ge 0x30 -and $c -le 0x39) { $w += 0.56 }
        elseif ($c -ge 0x41 -and $c -le 0x5A) { $w += 0.62 }
        elseif ($c -ge 0x61 -and $c -le 0x7A) { $w += 0.52 }
        else { $w += 0.40 }
    }
    return $w
}

# ---------------------------------------------------------------- 字符串表
$strings = @{}
$valuesDir = Join-Path $Repo 'AnkiDroid\src\main\res\values'
Get-ChildItem -LiteralPath $valuesDir -Filter 'viki_*.xml' | ForEach-Object {
    $doc = [xml](Get-Content -LiteralPath $_.FullName -Raw -Encoding UTF8)
    foreach ($node in $doc.resources.string) {
        if ($node.name) { $strings[$node.name] = $node.InnerText }
    }
}

function Resolve-Literal([string]$raw) {
    # 支持：字面量 / ctx.getString(R.string.x) / stringResource(R.string.x) / R.string.x
    $t = $raw.Trim()
    $m = [regex]::Match($t, 'R\.string\.([A-Za-z0-9_]+)')
    if ($m.Success -and $t -notmatch '^\s*"') {
        $k = $m.Groups[1].Value
        if ($strings.ContainsKey($k)) { return @{ text = $strings[$k]; from = "R.string.$k" } }
        return @{ text = $null; from = "R.string.$k" }
    }
    if ($t -match '^\s*"((?:[^"\\]|\\.)*)"\s*$') {
        return @{ text = $Matches[1]; from = 'literal' }
    }
    return @{ text = $null; from = 'dynamic' }
}

# 从块文本里取参数右侧表达式（支持同行多参数、跨行、以及 ctx.getString(R.string.x)）
function Get-Param([string[]]$lines, [int]$from, [int]$to, [string]$name) {
    $block = ($lines[$from..$to] -join "`n")
    $m = [regex]::Match($block, "(?<![\w.])$name\s*=\s*(""[^""]*""|(?:ctx\.)?getString\(R\.string\.[A-Za-z0-9_]+\)|stringResource\(R\.string\.[A-Za-z0-9_]+\)|R\.string\.[A-Za-z0-9_]+)")
    if (-not $m.Success) { return $null }
    $before = $block.Substring(0, $m.Index)
    $lineNo = $from + (($before -split "`n").Count - 1) + 1
    return @{ value = $m.Groups[1].Value; line = $lineNo }
}

# ---------------------------------------------------------------- 扫描
$files = Get-ChildItem -LiteralPath (Join-Path $Repo 'AnkiDroid\src\main\java\com\ichi2\anki\viki') -Recurse -Filter '*.kt'

$rows = New-Object System.Collections.ArrayList   # 设置行（精确槽位）
$ones = New-Object System.Collections.ArrayList   # 其它单行文本（粗算）

foreach ($f in $files) {
    $lines = Get-Content -LiteralPath $f.FullName -Encoding UTF8
    $rel = $f.FullName.Substring($Repo.Length + 1)

    # --- A. RowSpec / SettingRow 结构：title + summary + value
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -notmatch 'RowSpec\(') { continue }
        $depth = 0; $end = $i
        for ($j = $i; $j -lt [Math]::Min($i + 60, $lines.Count); $j++) {
            $depth += ([regex]::Matches($lines[$j], '\(')).Count
            $depth -= ([regex]::Matches($lines[$j], '\)')).Count
            if ($depth -le 0) { $end = $j; break }
        }
        $t = Get-Param $lines $i $end 'title'
        $s = Get-Param $lines $i $end 'summary'
        $v = Get-Param $lines $i $end 'value'
        if ($null -eq $t) { continue }
        $isSwitch = ([regex]::Match($lines[$i..$end] -join "`n", 'switchChecked\s*=')).Success
        $tr = Resolve-Literal $t.value
        $sr = if ($s) { Resolve-Literal $s.value } else { $null }
        $vr = if ($v) { Resolve-Literal $v.value } else { $null }
        if ($null -eq $tr.text -and ($null -eq $sr -or $null -eq $sr.text)) { continue }
        [void]$rows.Add([pscustomobject]@{
            file = $rel; line = $t.line
            title = $tr.text; titleRaw = $t.value
            summary = if ($sr) { $sr.text } else { $null }; summaryRaw = if ($s) { $s.value } else { $null }
            value = if ($vr) { $vr.text } else { $null }; valueRaw = if ($v) { $v.value } else { $null }
            isSwitch = $isSwitch
        })
    }

    # --- B. 其它带 maxLines = 1 的 Text 块
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -notmatch '\bText\(') { continue }
        $depth = 0; $end = $i
        for ($j = $i; $j -lt [Math]::Min($i + 30, $lines.Count); $j++) {
            $depth += ([regex]::Matches($lines[$j], '\(')).Count
            $depth -= ([regex]::Matches($lines[$j], '\)')).Count
            if ($depth -le 0) { $end = $j; break }
        }
        $block = $lines[$i..$end] -join "`n"
        if ($block -notmatch 'maxLines\s*=\s*1') { continue }
        # 块内第一个字符串字面量
        $lit = [regex]::Match($block, '"((?:[^"\\]|\\.)*)"')
        if (-not $lit.Success) { continue }
        $txt = $lit.Groups[1].Value
        if ($txt -match '\$\{') { continue }   # 动态拼接，静态算不准
        if ($txt -match '^[A-Za-z0-9_\.\-\s]*$' -and $txt.Length -lt 2) { continue }
        $fsp = 15.0
        $fm = [regex]::Match($block, 'fontSize\s*=\s*([\d\.]+)\.sp')
        if ($fm.Success) { $fsp = [double]$fm.Groups[1].Value }
        [void]$ones.Add([pscustomobject]@{ file = $rel; line = $i + 1; text = $txt; fontSp = $fsp })
    }
}

# ---------------------------------------------------------------- 判定
$cardW = $ScreenW - 2 * $Edge - 2 * $CardPadH          # 337dp：卡内可用宽
$chevW = 24.0                                            # chevron 20 + 4 间距
$switchW = 60.0                                          # Switch 52 + 8 间距
$gapW = 8.0

$results = New-Object System.Collections.ArrayList
foreach ($r in $rows) {
    $vEm = if ($r.value) { Get-EmWidth $r.value } else { 0 }
    # 值列按 13.5sp 算宽；开关行右侧是 Switch（无 chevron），其余行是值 + chevron
    if ($r.isSwitch) {
        $titleCol = $cardW - $switchW
    } else {
        $vDp = if ($r.value) { $vEm * 13.5 + $gapW } else { 0 }
        $titleCol = $cardW - $vDp - $chevW
    }
    foreach ($pair in @(@{ kind = '说明'; text = $r.summary; sp = 11.8 }, @{ kind = '标题'; text = $r.title; sp = 15.5 })) {
        if (-not $pair.text) { continue }
        $em = Get-EmWidth $pair.text
        $need = $em * $pair.sp
        $ratio = if ($titleCol -gt 0) { $need / $titleCol } else { 9 }
        [void]$results.Add([pscustomobject]@{
            file = $r.file; line = $r.line; kind = "设置行/$($pair.kind)"; text = $pair.text
            needDp = [math]::Round($need, 1); avail = [math]::Round($titleCol, 1); ratio = $ratio
        })
    }
}

$rowFullW = $ScreenW - 2 * $Edge                        # 371dp：整行粗算
foreach ($o in $ones) {
    $em = Get-EmWidth $o.text
    $need = $em * $o.fontSp
    [void]$results.Add([pscustomobject]@{
        file = $o.file; line = $o.line; kind = '单行文本(粗算)'; text = $o.text
        needDp = [math]::Round($need, 1); avail = $rowFullW; ratio = ($need / $rowFullW)
    })
}

# ---------------------------------------------------------------- 输出
$truncated = $results | Where-Object { $_.ratio -gt 1.0 } | Sort-Object ratio -Descending
$tight = $results | Where-Object { $_.ratio -le 1.0 -and $_.ratio -ge 0.9 } | Sort-Object ratio -Descending
$okCount = ($results | Where-Object { $_.ratio -lt 0.9 }).Count

$sb = New-Object System.Text.StringBuilder
function Line($s) { [void]$sb.AppendLine($s) }

Line "Viki 文案宽度体检  $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"
Line "屏幕 $ScreenW dp（1080px @420dpi）；卡内可用 $cardW dp；字宽模型：CJK=1em, 数字 0.56em, 中文标点 1em"
Line "共检查 $($results.Count) 条（设置行精确槽位 $($rows.Count) 行）"
Line ''
Line "== 会截断（>100% 可用宽）  $($truncated.Count) 条 =="
foreach ($r in $truncated) {
    Line ("  [{0:N0}%] {1}:{2}  {3}  「{4}」 需 {5}dp / 可用 {6}dp" -f ($r.ratio * 100), $r.file, $r.line, $r.kind, $r.text, $r.needDp, $r.avail)
}
Line ''
Line "== 临界（90–100%，改字就会溢出）  $($tight.Count) 条 =="
foreach ($r in $tight) {
    Line ("  [{0:N0}%] {1}:{2}  {3}  「{4}」 需 {5}dp / 可用 {6}dp" -f ($r.ratio * 100), $r.file, $r.line, $r.kind, $r.text, $r.needDp, $r.avail)
}
Line ''
Line "其余 $okCount 条正常（<90%）。"
Line ''
Line "注：'单行文本(粗算)' 只按整行宽 $rowFullW dp 估，右侧还有图标/按钮的行实际更窄，因此它们只做粗筛；设置行是精确槽位。"
Line '注：动态拼接（例如 "${n} 个词"）无法静态求长，未计入。'

$sb.ToString() | Set-Content -LiteralPath $Out -Encoding UTF8
Write-Output "report: $Out"
Write-Output "checked=$($results.Count) truncated=$($truncated.Count) tight=$($tight.Count)"
$truncated | ForEach-Object { Write-Output ("  [{0:N0}%] {1}:{2} 「{3}」" -f ($_.ratio * 100), $_.file.Split('\')[-1], $_.line, $_.text) }

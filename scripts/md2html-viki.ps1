param(
    [string]$Inputs,
    [string]$Out
)
# 极简 Markdown -> HTML（只覆盖本仓库文档用到的语法：标题/表格/列表/引用/粗体/行内代码/段落）
function Convert-Inline([string]$s) {
    $s = [System.Net.WebUtility]::HtmlEncode($s)
    $s = [regex]::Replace($s, '`([^`]+)`', '<code>$1</code>')
    $s = [regex]::Replace($s, '\*\*([^*]+)\*\*', '<strong>$1</strong>')
    return $s
}

$sb = New-Object System.Text.StringBuilder
$toc = New-Object System.Collections.ArrayList
$h1count = 0

foreach ($file in ($Inputs -split ";")) {
    $lines = Get-Content -LiteralPath $file -Encoding UTF8
    $i = 0
    $inTable = $false
    $listType = $null
    while ($i -lt $lines.Count) {
        $line = $lines[$i]
        $trim = $line.Trim()

        if ($trim -eq '') {
            if ($inTable) { [void]$sb.AppendLine('</table>'); $inTable = $false }
            if ($listType) { [void]$sb.AppendLine("</$listType>"); $listType = $null }
            $i++; continue
        }

        if ($trim -match '^\|(.+)\|$') {
            if ($listType) { [void]$sb.AppendLine("</$listType>"); $listType = $null }
            $cells = ($trim.Trim('|') -split '\|') | ForEach-Object { $_.Trim() }
            $isSep = ($cells | Where-Object { $_ -notmatch '^:?-{2,}:?$' }).Count -eq 0
            if (-not $inTable) {
                [void]$sb.AppendLine('<table>')
                [void]$sb.AppendLine('<thead><tr>' + (($cells | ForEach-Object { '<th>' + (Convert-Inline $_) + '</th>' }) -join '') + '</tr></thead><tbody>')
                $inTable = $true
            } elseif (-not $isSep) {
                [void]$sb.AppendLine('<tr>' + (($cells | ForEach-Object { '<td>' + (Convert-Inline $_) + '</td>' }) -join '') + '</tr>')
            }
            $i++; continue
        } elseif ($inTable) {
            [void]$sb.AppendLine('</tbody></table>'); $inTable = $false
        }

        if ($trim -match '^(#{1,4})\s+(.*)$') {
            if ($listType) { [void]$sb.AppendLine("</$listType>"); $listType = $null }
            $lvl = $Matches[1].Length
            if ($lvl -eq 1) {
                $h1count++
                $slug = if ($h1count -eq 1) { 'sec-diff' } else { 'sec-backup' }
                [void]$sb.AppendLine("<section class='doc'><h1 id='$slug'>" + (Convert-Inline $Matches[2]) + '</h1>')
            } elseif ($lvl -eq 2) {
                $id = 'p' + $toc.Count
                [void]$toc.Add([pscustomobject]@{ id = $id; text = $Matches[2] })
                [void]$sb.AppendLine("<h2 id='$id'>" + (Convert-Inline $Matches[2]) + '</h2>')
            } else {
                [void]$sb.AppendLine('<h3>' + (Convert-Inline $Matches[2]) + '</h3>')
            }
            $i++; continue
        }

        if ($trim -match '^[-*]\s+(.*)$') {
            if ($listType -ne 'ul') {
                if ($listType) { [void]$sb.AppendLine("</$listType>") }
                [void]$sb.AppendLine('<ul>'); $listType = 'ul'
            }
            [void]$sb.AppendLine('<li>' + (Convert-Inline $Matches[1]) + '</li>')
            $i++; continue
        }

        if ($trim -match '^\d+[.)]\s+(.*)$') {
            if ($listType -ne 'ol') {
                if ($listType) { [void]$sb.AppendLine("</$listType>") }
                [void]$sb.AppendLine('<ol>'); $listType = 'ol'
            }
            [void]$sb.AppendLine('<li>' + (Convert-Inline $Matches[1]) + '</li>')
            $i++; continue
        }

        if ($trim -match '^>\s?(.*)$') {
            if ($listType) { [void]$sb.AppendLine("</$listType>"); $listType = $null }
            [void]$sb.AppendLine('<blockquote>' + (Convert-Inline $Matches[1]) + '</blockquote>')
            $i++; continue
        }

        if ($listType) { [void]$sb.AppendLine("</$listType>"); $listType = $null }
        [void]$sb.AppendLine('<p>' + (Convert-Inline $trim) + '</p>')
        $i++
    }
    if ($inTable) { [void]$sb.AppendLine('</tbody></table>') }
    if ($listType) { [void]$sb.AppendLine("</$listType>") }
    [void]$sb.AppendLine('</section>')
}

$navLinks = (($toc | ForEach-Object { "<a href='#" + $_.id + "'>" + [System.Net.WebUtility]::HtmlEncode($_.text) + '</a>' }) -join '' )
$body = $sb.ToString()

$html = @"
<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<title>Viki Words · 设计稿差异清单与备份设计</title>
<style>
:root{--bg:#141110;--card:#1e1a18;--line:#2e2823;--text:#f4efe9;--dim:#a99f95;--brand:#ff8a4c;--brand-dim:#3a2418}
*{box-sizing:border-box}
body{margin:0;background:var(--bg);color:var(--text);font-family:"PingFang SC","Microsoft YaHei",system-ui,-apple-system,"Noto Sans SC",sans-serif;line-height:1.75;-webkit-text-size-adjust:100%}
header{position:sticky;top:0;z-index:9;background:rgba(20,17,16,.94);backdrop-filter:blur(12px);border-bottom:1px solid var(--line);padding:14px 18px}
header h1{margin:0;font-size:17px;font-weight:600;letter-spacing:.5px}
header p{margin:4px 0 0;font-size:12px;color:var(--dim)}
nav{display:flex;gap:8px;padding:10px 18px 0;overflow-x:auto;position:sticky;top:64px;z-index:8;background:rgba(20,17,16,.94);backdrop-filter:blur(12px);border-bottom:1px solid var(--line);padding-bottom:10px}
nav a{flex:0 0 auto;padding:6px 12px;border-radius:999px;border:1px solid var(--line);color:var(--dim);text-decoration:none;font-size:13px}
nav a:active{background:var(--brand-dim);color:var(--brand);border-color:var(--brand)}
nav.toc{top:112px;border-bottom:1px solid var(--line);font-size:12.5px}
nav.toc a{padding:5px 10px;border-color:transparent;background:rgba(255,255,255,.03)}
nav a.doc-tab{font-weight:600;color:var(--text)}
main{max-width:880px;margin:0 auto;padding:18px 18px 60px}
section.doc{margin-bottom:44px}
h1{font-size:22px;margin:8px 0 6px}
h2{font-size:18px;margin:30px 0 10px;padding-left:10px;border-left:3px solid var(--brand)}
h3{font-size:15px;margin:20px 0 6px;color:var(--brand)}
p{margin:10px 0;font-size:15px}
ul,ol{margin:10px 0;padding-left:22px;font-size:15px}
li{margin:6px 0}
code{background:var(--brand-dim);color:#ffb98d;padding:1px 5px;border-radius:5px;font-size:13px;font-family:ui-monospace,Consolas,monospace}
blockquote{margin:10px 0;padding:8px 14px;border-left:3px solid var(--line);color:var(--dim);font-size:14px;background:var(--card)}
table{width:100%;border-collapse:collapse;margin:14px 0;font-size:13.5px;display:block;overflow-x:auto;white-space:normal}
thead tr{background:var(--card)}
th,td{border:1px solid var(--line);padding:8px 10px;text-align:left;vertical-align:top}
th{color:var(--brand);font-weight:600;white-space:nowrap}
tbody tr:nth-child(even){background:rgba(255,255,255,.015)}
strong{color:#fff}
a{color:var(--brand)}
@media (max-width:520px){h1{font-size:20px}h2{font-size:16.5px}table{font-size:12.5px}}
</style>
</head>
<body>
<header>
  <h1>Viki Words · 设计稿差异清单 + 备份设计</h1>
  <p>2026-12-05 · 依据 v15 设计稿真机逐页对照</p>
</header>
<nav>
  <a href="#sec-diff" class="doc-tab">差异清单</a>
  <a href="#sec-backup" class="doc-tab">备份设计</a>
</nav>
<nav class="toc">
$navLinks
</nav>
<main>
$body
</main>
</body>
</html>
"@

$dir = Split-Path -Parent $Out
if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
Set-Content -LiteralPath $Out -Value $html -Encoding UTF8
Write-Output "written: $Out"




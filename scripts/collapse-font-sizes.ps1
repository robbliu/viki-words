# 字号收敛（F4）：把没有对应令牌的字面字号并到最近的既有档位
# 只改 `fontSize = X.sp`，不碰 letterSpacing / lineHeight / size()
# 用法：.\scripts\collapse-font-sizes.ps1 -DryRun
param([switch]$DryRun)

$ErrorActionPreference = 'Stop'
$root = Join-Path $PSScriptRoot '..\AnkiDroid\src\main\java\com\ichi2\anki\viki'
$files = Get-ChildItem -Path $root -Recurse -Filter *.kt |
    # 令牌定义文件本身要保留各档字面值，不参与收敛
    Where-Object { $_.Name -ne 'VikiTheme.kt' }

# 目标档位：全部来自 VikiTheme.VikiType 的既有令牌 + UI_SPEC 第 4 节 9 档
$map = [ordered]@{
    '11'   = '12'; '11.2' = '12'; '11.5' = '12'; '11.8' = '12'; '12.2' = '12'
    '13'   = '13.5'
    '14'   = '13.5'; '14.5' = '13.5'
    '15.5' = '16'; '16.5' = '16'
    '18'   = '19'
    '21'   = '20'
    '26'   = '24'
    '27'   = '28'
    '32'   = '30'; '34' = '30'
    '44'   = '40'
}

$rows = @()
foreach ($f in $files) {
    $text = Get-Content -LiteralPath $f.FullName -Raw -Encoding utf8
    $orig = $text
    foreach ($k in $map.Keys) {
        $to = $map[$k]
        $pattern = "(fontSize\s*=\s*)$([regex]::Escape($k))\.sp\b"
        $matches = [regex]::Matches($text, $pattern)
        foreach ($m in $matches) {
            $line = ($text.Substring(0, $m.Index) -split "`n").Count
            $rows += [pscustomobject]@{
                File = $f.Name; Line = $line; From = "$k.sp"; To = "$to.sp"
            }
        }
        $text = [regex]::Replace($text, $pattern, "`${1}$to.sp")
    }
    if (-not $DryRun -and $text -ne $orig) {
        [System.IO.File]::WriteAllText($f.FullName, $text, (New-Object System.Text.UTF8Encoding($false)))
    }
}

$rows | Sort-Object File, Line | Format-Table -AutoSize | Out-String -Width 120
"{0}改写 {1} 处，涉及 {2} 个文件" -f $(if ($DryRun) { '[dry-run] ' } else { '' }), $rows.Count, ($rows | Select-Object -ExpandProperty File -Unique).Count

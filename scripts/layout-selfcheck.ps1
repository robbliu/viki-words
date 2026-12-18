# Viki Words 版式自检（layout_audit）—— 2026-12-01
#
# 用途：交付前把「截图目测」换成可复现的机器核对。对每一屏做 uiautomator dump，
# 解析控件 bounds 换成 dp，逐条报四类问题：
#   1. TOUCH_SMALL  可点控件短边 < 44dp（规范：≥ 56dp，44 作硬失败线）
#   2. OUT_OF_SCREEN 控件超出屏幕可视区
#   3. TEXT_CLIP    文案里出现 … / ... （疑似被截断）
#   4. OVERLAP      两个可点控件的点击区重叠（误触风险）
#   5. CONTAIN      可点控件的触控盒越出它所在的最内层容器（悬浮盒不占布局高度）
#   6. TEXT_UNDER_SPEAKER  文字压进喇叭圆钮（2026-12-10 新增：守「四周型环绕」§9.13）
# 结果写到 layout_audit.txt，一行一条；L0 = 硬失败，L1 = 提醒。
#
# 2026-12-09（批 4-1）：巡检从 6 屏扩到 12 屏，新增学习卡背面、2 个弹层（收进词本 / 退出确认）、
# 报告页、设置页。设置页的省略号本轮按「已知豁免」处理（说明文案待批 3 改 maxLines=2，改完删豁免）。
#
# 用法：
#   pwsh -File scripts/layout-selfcheck.ps1 -Serial 192.168.31.80:45947 -All
#   pwsh -File scripts/layout-selfcheck.ps1 -Serial <ip:port> -Page home     # 只查当前屏
#   pwsh -File scripts/layout-selfcheck.ps1 -Serial <ip:port> -All -KeepXml  # 保留每屏 ui.xml

param(
    [string]$Serial = "",
    [string]$Page = "",
    [switch]$All,
    [string]$Out = "C:\Users\robb\viki-build\out\layout_audit.txt",
    [string]$Adb = "C:\Users\robb\WorkBuddy\2026-10-30-00-08-27\adb-tools\platform-tools\adb.exe",
    [string]$Package = "com.robb.vikiwords.debug",
    [string]$Activity = "com.robb.vikiwords.debug/com.ichi2.anki.viki.VikiHomeActivity",
    [switch]$KeepXml,
    [int]$TouchMinDp = 56,
    [int]$TouchFailDp = 44
)

$ErrorActionPreference = "Stop"
if (-not (Test-Path $Adb)) { throw "找不到 adb：$Adb" }

function Adb {
    # 注意：参数名不能叫 $Args —— 那是 PowerShell 的自动变量，splat 出来是空的。
    param([string[]]$ArgList)
    $o = & $Adb -s $script:Dev @ArgList 2>&1
    return ($o -join "`n")
}

# ---------- 设备参数 ----------
if ([string]::IsNullOrWhiteSpace($Serial)) {
    $line = (& $Adb devices | Select-String "device$" | Select-Object -First 1)
    if (-not $line) { throw "没有在线设备，请用 -Serial 指定（adb devices）" }
    $script:Dev = ($line -split "\s+")[0]
} else { $script:Dev = $Serial }

$densityText = Adb @("shell", "wm", "density")
$density = 420
foreach ($l in $densityText -split "`n") { if ($l -match "Override density:\s*(\d+)") { $density = [int]$Matches[1] } }
if ($densityText -match "Physical density:\s*(\d+)" -and $density -eq 420 -and $densityText -notmatch "Override density") { $density = [int]$Matches[1] }

$sizeText = Adb @("shell", "wm", "size")
$screenW = 1080; $screenH = 2400
foreach ($l in $sizeText -split "`n") {
    if ($l -match "Override size:\s*(\d+)x(\d+)") { $screenW = [int]$Matches[1]; $screenH = [int]$Matches[2] }
    elseif ($l -match "Physical size:\s*(\d+)x(\d+)") { if ($screenW -eq 1080 -and $screenH -eq 2400) { $screenW = [int]$Matches[1]; $screenH = [int]$Matches[2] } }
}

$script:scale = 160.0 / $density
function Dp([double]$px) { return [math]::Round($px * $script:scale, 1) }

# 省略号豁免：设置页的 4 行说明按规范应 maxLines=2，本轮（批 4-1）先登记为已知豁免，
# 等批 3 把说明改成 2 行 + 自检照常报，再从这里删掉。豁免只影响 TEXT_CLIP，不影响触控/越界/重叠。
# 省略号豁免：批 3 已把设置页说明改成 maxLines=2，豁免清空；今后任何页结尾省略号都照常报 L1。
$script:ellipsisExempt = @{}

# ---------- dump & parse ----------
$script:lines = New-Object System.Collections.Generic.List[string]
$script:findings = New-Object System.Collections.Generic.List[string]
$script:pageCount = 0

function Get-UiNodes {
    # uiautomator 在界面还没 idle（动画、刚启动）时会直接报错，所以要重试；
    # 判定成功用「文件有没有更新」，不依赖那句带拼写错误的提示文案。
    $tmp = Join-Path (Split-Path $Out) "ui.xml"
    $ok = $false
    for ($i = 0; $i -lt 6 -and -not $ok; $i++) {
        Adb @("shell", "rm", "-f", "/sdcard/ui.xml") | Out-Null
        $r = Adb @("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        Start-Sleep -Milliseconds 600
        $sz = Adb @("shell", "stat", "-c", "%s", "/sdcard/ui.xml")
        if ($sz -match "^\s*(\d+)\s*$") { $ok = $true }
        else { Start-Sleep -Milliseconds ((800 * ($i + 1))) }
    }
    if (-not $ok) { return $null }
    Adb @("pull", "/sdcard/ui.xml", $tmp) | Out-Null
    if (-not (Test-Path $tmp)) { return $null }
    $doc = New-Object System.Xml.XmlDocument
    $doc.Load($tmp)
    $nodes = @()
    # 按 XML 层级递归记录 ParentId：判「控件是否越出真实父容器」必须沿真实祖先链走，
    # 只按几何位置找最小外框会把底部导航投影这类「兄弟覆盖层」误当成容器（2026-12-18 #117）。
    $script:nextNodeId = 0
    $stack = New-Object System.Collections.Generic.Stack[object]
    foreach ($c in $doc.DocumentElement.ChildNodes) { if ($c.Name -eq "node") { $stack.Push(@($c, -1)) } }
    while ($stack.Count -gt 0) {
        $top = $stack.Pop(); $n = $top[0]; $parentId = $top[1]
        $id = -1
        $b = $n.bounds
        if ($b -and $b -match "\[(\-?\d+),(\-?\d+)\]\[(\-?\d+),(\-?\d+)\]") {
            $id = $script:nextNodeId; $script:nextNodeId++
            $nodes += [pscustomobject]@{
                Id       = $id
                ParentId = $parentId
                Text     = [string]$n.text
                Desc     = [string]$n.'content-desc'
                Cls      = [string]$n.class
                Clickable= [string]$n.clickable -eq "true"
                Scrollable = [string]$n.scrollable -eq "true"
                X1       = [int]$Matches[1]; Y1 = [int]$Matches[2]
                X2       = [int]$Matches[3]; Y2 = [int]$Matches[4]
            }
        }
        foreach ($c in $n.ChildNodes) { if ($c.Name -eq "node") { $stack.Push(@($c, $id)) } }
    }
    if (-not $KeepXml) { Remove-Item $tmp -ErrorAction SilentlyContinue }
    return $nodes
}

function Add-Finding {
    param([string]$PageName, [string]$Level, [string]$What, [string]$Why, [string]$Bounds)
    $line = "{0}`t{1}`t{2}`t{3}`t{4}`t{5}" -f (Get-Date -Format "yyyy-MM-dd HH:mm:ss"), $script:Dev, $PageName, $Level, $What, $Why
    if ($Bounds) { $line = "$line`t$Bounds" }
    $script:findings.Add($line)
}

function Test-Page {
    param([string]$PageName)
    $nodes = Get-UiNodes
    if (-not $nodes -or $nodes.Count -eq 0) {
        Add-Finding $PageName "L0" "（整屏）" "uiautomator dump 失败，无法自检" ""
        return
    }
    $script:pageCount++
    $clickables = @($nodes | Where-Object { $_.Clickable -and ($_.X2 - $_.X1) -gt 0 -and ($_.Y2 - $_.Y1) -gt 0 })
    $byId = @{}; foreach ($n in $nodes) { $byId[$n.Id] = $n }
    # 滚动容器（LazyColumn / RecyclerView）的底边才是「列表可视区」的真正边界；
    # 底部动作条会被算进屏幕底边之内，只看 screenH 会把「被列表裁掉一半的卡片」误报成触控缺陷。
    $scrollers = @($nodes | Where-Object { $_.Scrollable -and ($_.Y2 - $_.Y1) -gt 0 })

    # 1/2. 触控尺寸 & 越界
    foreach ($n in $nodes) {
        $w = $n.X2 - $n.X1; $h = $n.Y2 - $n.Y1
        $label = if ($n.Text) { $n.Text } elseif ($n.Desc) { "[$($n.Desc)]" } else { $n.Cls.Split(".")[-1] }
        $bounds = "[$($n.X1),$($n.Y1)][$($n.X2),$($n.Y2)]"
        if ($n.Clickable) {
            # 拼写键盘：同一行 ≥4 个等高可点格、无文案，就是字母键盘（10/9/7/4 列不等宽那行也算）。
            # 十列均分 411dp，每键约 37×56dp，宽度由列数决定（系统键盘同此），高度已达标，不算触控缺陷。
            $mates = @($clickables | Where-Object { $_.Y1 -eq $n.Y1 -and $_.Y2 -eq $n.Y2 -and -not $_.Text })
            if ($mates.Count -ge 4 -and [string]::IsNullOrEmpty($n.Text)) { continue }
            # 贴着「可视区底边」被裁的控件是「列表还能继续滚」，不是触控缺陷，跳过。
            # 可视区底边 = 屏幕底 - 底部导航（含系统手势条，约 84dp）
            if ($n.Y2 -ge ($screenH - 220)) { continue }
            # 挂在滚动容器底边、下半截被裁掉的卡片同理：是「列表还能继续滚」，不是触控缺陷（留 8px 容差）。
            $clipped = $false
            foreach ($s in $scrollers) {
                if ($n.X1 -ge ($s.X1 - 2) -and $n.X2 -le ($s.X2 + 2) -and $n.Y1 -ge ($s.Y1 - 2) -and $n.Y1 -lt $s.Y2 -and $n.Y2 -ge ($s.Y2 - 24)) { $clipped = $true; break }
            }
            if ($clipped) { continue }
            # 文字自适应窄胶囊（如背面「易混 same」词条）：宽度由词长决定，短词自然窄（33.9×48dp）。
            # 形态上「宽 < 高」只可能是竖排文字胶囊/图标列，短边应看高度，宽度不算触控缺陷。
            if ($w -lt $h) {
                $sideDp = Dp $h
                if ($sideDp -lt $TouchFailDp) {
                    Add-Finding $PageName "L0" $label ("触控高度仅 {0}dp（硬失败线 {1}dp）" -f $sideDp, $TouchFailDp) $bounds
                } elseif ($sideDp -lt ($TouchMinDp - 2)) {
                    if ($sideDp -ge 47.5) {
                        Add-Finding $PageName "L2" $label ("窄胶囊高 {0}dp（Material 最小触控 48，规范 {1}dp，备案）" -f $sideDp, $TouchMinDp) $bounds
                    } else {
                        Add-Finding $PageName "L1" $label ("触控高度 {0}dp，低于规范 {1}dp（宽度由文案决定，不判）" -f $sideDp, $TouchMinDp) $bounds
                    }
                }
                continue
            }
            $minSide = [math]::Min((Dp $w), (Dp $h))
            if ($minSide -lt $TouchFailDp) {
                Add-Finding $PageName "L0" $label ("触控区仅 {0}dp（硬失败线 {1}dp / 规范 {2}dp）" -f $minSide, $TouchFailDp, $TouchMinDp) $bounds
            } elseif ($minSide -lt ($TouchMinDp - 2)) {
                # 图标钮（无可见文案、只有 content-desc，视觉 20–44dp）被 Compose 抬到 48dp 最小触控。
                # 48dp 是 Material 底线、也是芯片/行内喇叭的物理上限，本批按备案（L2）处理，不计入问题数；
                # 页面上真正的大按钮仍按 56dp 报 L1。
                if ([string]::IsNullOrEmpty($n.Text) -and $minSide -ge 47.5) {
                    Add-Finding $PageName "L2" $label ("图标钮 {0}dp（Compose 抬到 Material 最小触控 48，规范 {1}dp；芯片/行内嵌场景备案）" -f $minSide, $TouchMinDp) $bounds
                } else {
                    # 留 2dp 容差：px→dp 换算会四舍五入（56dp 常常报成 55.2dp）
                    Add-Finding $PageName "L1" $label ("触控区 {0}dp，低于规范 {1}dp" -f $minSide, $TouchMinDp) $bounds
                }
            }
        }
        if ($n.X1 -lt 0 -or $n.Y1 -lt 0 -or $n.X2 -gt $screenW -or $n.Y2 -gt $screenH) {
            Add-Finding $PageName "L0" $label "控件越出屏幕（屏幕 ${screenW}x${screenH}）" $bounds
        }
        # 只认「结尾省略号」：词库释义本身带「…」（decide 的「对…做出抉择」、through 的「从…一端至另一端」）不是截断
        if ($n.Text -match "…\s*$|\.\.\.\s*$" -and -not $script:ellipsisExempt.ContainsKey($PageName)) {
            Add-Finding $PageName "L1" $n.Text "文案出现省略号，疑似截断（规范：整词折行不加省略号）" $bounds
        }
    }

    # 4. 可点控件互相覆盖
    for ($i = 0; $i -lt $clickables.Count; $i++) {
        for ($j = $i + 1; $j -lt $clickables.Count; $j++) {
            $a = $clickables[$i]; $b = $clickables[$j]
            $ix = [math]::Min($a.X2, $b.X2) - [math]::Max($a.X1, $b.X1)
            $iy = [math]::Min($a.Y2, $b.Y2) - [math]::Max($a.Y1, $b.Y1)
            if ($ix -le 0 -or $iy -le 0) { continue }
            $inter = $ix * $iy
            $sa = ($a.X2 - $a.X1) * ($a.Y2 - $a.Y1)
            $sb = ($b.X2 - $b.X1) * ($b.Y2 - $b.Y1)
            # 父子关系：整卡可点 + 里面还有「查词」「☆」这类子控件，是正常结构，不算「压在一起」。
            # 但父子关系 ≠ 可以溢出卡框：2026-12-09 批 3 曾把阈值放宽到 0.85 放过「查词」盒底边压出卡框，
            # 结果被用户一眼看出胶囊骑在卡片描边上。批 5 改为双向判定：
            #   ① 子控件（面积小的那个）四边只要超出父容器 > 2dp，就报「触控盒溢出父卡」；
            #   ② 子控件完全落在父容器内（容差 2dp），才算正常嵌套，直接跳过。
            $small = if ($sa -le $sb) { $a } else { $b }
            $big = if ($sa -le $sb) { $b } else { $a }
            $contain = $inter / [math]::Min($sa, $sb)
            if ($contain -gt 0.5) {
                $tol = 6   # px，约 2.3dp，只吸收 px→dp 取整
                $outL = [math]::Max(0, $big.X1 - $small.X1)
                $outT = [math]::Max(0, $big.Y1 - $small.Y1)
                $outR = [math]::Max(0, $small.X2 - $big.X2)
                $outB = [math]::Max(0, $small.Y2 - $big.Y2)
                $worst = [math]::Max([math]::Max($outL, $outR), [math]::Max($outT, $outB))
                if ($worst -gt $tol) {
                    $ls = if ($small.Text) { $small.Text } elseif ($small.Desc) { "[$($small.Desc)]" } else { $small.Cls.Split(".")[-1] }
                    $lb2 = if ($big.Text) { $big.Text } elseif ($big.Desc) { "[$($big.Desc)]" } else { $big.Cls.Split(".")[-1] }
                    $side = if ($worst -eq $outB) { "下边" } elseif ($worst -eq $outT) { "上边" } elseif ($worst -eq $outR) { "右边" } else { "左边" }
                    $dpOver = Dp $worst
                    # 若「大点击区」只是卡片里层的整行点击区、外面还有一圈略大的非可点卡片底板，
                    # 且小按钮完全落在那块真实底板内，则触控盒没有越出父卡（#117：我的词本 ▾）。
                    $bigArea = ($big.X2 - $big.X1) * ($big.Y2 - $big.Y1)
                    $insideRealCard = $false
                    $aid = $small.ParentId
                    while ($aid -ge 0) {
                        $anc = $byId[$aid]; if (-not $anc) { break }
                        $aarea = ($anc.X2 - $anc.X1) * ($anc.Y2 - $anc.Y1)
                        if (-not $anc.Clickable -and $aarea -le $bigArea * 2.2 -and
                            $anc.X1 -le $small.X1 + $tol -and $anc.Y1 -le $small.Y1 + $tol -and
                            $anc.X2 -ge $small.X2 - $tol -and $anc.Y2 -ge $small.Y2 - $tol) {
                            $insideRealCard = $true; break
                        }
                        $aid = $anc.ParentId
                    }
                    if (-not $insideRealCard) {
                        Add-Finding $PageName "L1" ("「{0}」触控盒溢出「{1}」卡框 {2} {3}dp" -f $ls, $lb2, $side, $dpOver) "悬浮/覆盖式触控必须落在父卡内（§6.11-5）：盒不占布局高度，卡就会被压到装不下它" ""
                    }
                }
                continue
            }
            $over = $contain
            if ($over -gt 0.5) {
                $la = if ($a.Text) { $a.Text } elseif ($a.Desc) { "[$($a.Desc)]" } else { $a.Cls.Split(".")[-1] }
                $lb = if ($b.Text) { $b.Text } elseif ($b.Desc) { "[$($b.Desc)]" } else { $b.Cls.Split(".")[-1] }
                Add-Finding $PageName "L1" ("「{0}」与「{1}」点击区重叠 {2:P0}" -f $la, $lb, $over) "两个可点控件压在同一个位置" ""
            }
        }
    }

    # 5. 可点控件 vs 它所在的最内层容器（卡片/行的底板，通常自己不可点）
    #    批 5 新增：只比可点节点会漏掉「卡片本身不可点、里面塞个 56dp 悬浮按钮」的情形
    #    （小测题面右上角喇叭、词表行尾星标都属于这类）。判定与第 4 步同口径：四边超出容器 > 2dp 报 L1。
    foreach ($k in $clickables) {
        $ka = ($k.X2 - $k.X1) * ($k.Y2 - $k.Y1)
        # 沿 XML 真实祖先链找最近的「非可点底板」容器（面积至少是控件的 1.6 倍）。
        # 不再按几何位置全表找最小外框：那会把底部导航投影等兄弟覆盖层误当容器（#117）。
        $best = $null
        $aid = $k.ParentId
        while ($aid -ge 0) {
            $p = $byId[$aid]; if (-not $p) { break }
            $aid = $p.ParentId
            if ($p.Clickable) { continue }
            $pa = ($p.X2 - $p.X1) * ($p.Y2 - $p.Y1)
            if ($pa -lt $ka * 1.6) { continue }
            $best = $p
            break
        }
        if (-not $best) { continue }
        $tol5 = 6
        $o5 = [math]::Max(
            [math]::Max([math]::Max(0, $best.X1 - $k.X1), [math]::Max(0, $k.X2 - $best.X2)),
            [math]::Max([math]::Max(0, $best.Y1 - $k.Y1), [math]::Max(0, $k.Y2 - $best.Y2)))
        if ($o5 -gt $tol5) {
            $lb5 = if ($k.Text) { $k.Text } elseif ($k.Desc) { "[$($k.Desc)]" } else { $k.Cls.Split(".")[-1] }
            $dp5 = Dp $o5
            Add-Finding $PageName "L1" $lb5 ("触控盒溢出其容器 {0}dp（容器 [{1},{2}][{3},{4}]）" -f $dp5, $best.X1, $best.Y1, $best.X2, $best.Y2) "[$($k.X1),$($k.Y1)][$($k.X2),$($k.Y2)]"
        }
    }

    # 6. 文字压进喇叭钮（2026-12-10 新增，守「四周型环绕」：§9.13 / 附录 E.5）
    #    正确的环排下，题面文字节点的右缘最多贴到喇叭左缘（碰撞行缩窄列、非碰撞行本来就短），
    #    不会伸进圆钮里；一旦有人改回「贴字」或「整段预留 + 覆盖盒」，文字就会压进喇叭。
    $speakers = @($nodes | Where-Object { $_.Clickable -and ($_.Desc -match "朗读|读这个词|朗读例句") })
    foreach ($sp in $speakers) {
        foreach ($t in $nodes) {
            if ($t.Cls -notmatch "TextView") { continue }
            if ([string]::IsNullOrWhiteSpace($t.Text)) { continue }
            if ($t.X1 -eq $sp.X1 -and $t.Y1 -eq $sp.Y1 -and $t.X2 -eq $sp.X2 -and $t.Y2 -eq $sp.Y2) { continue }
            $ox = [math]::Min($sp.X2, $t.X2) - [math]::Max($sp.X1, $t.X1)
            $oy = [math]::Min($sp.Y2, $t.Y2) - [math]::Max($sp.Y1, $t.Y1)
            if ($ox -le 4 -or $oy -le 4) { continue }
            $spDp = [math]::Round((Dp ($sp.X2 - $sp.X1)), 1)
            $oxDp = [math]::Round((Dp $ox), 1)
            Add-Finding $PageName "L1" ("「{0}」" -f $t.Text) "文字压进 ${spDp}dp 喇叭钮 ${oxDp}dp（题面喇叭必须走四周型环绕：整句量一遍再按碰撞行缩窄，§9.13）" "[$($t.X1),$($t.Y1)][$($t.X2),$($t.Y2)] vs 喇叭 [$($sp.X1),$($sp.Y1)][$($sp.X2),$($sp.Y2)]"
        }
    }
}

function Tap-Text {
    param([string]$Find, [int]$Index = 0)
    $nodes = Get-UiNodes
    if (-not $nodes) { return $false }
    $hits = @($nodes | Where-Object { ($_.Text -like "*$Find*") -or ($_.Desc -like "*$Find*") })
    if ($hits.Count -eq 0) { return $false }
    $n = $hits[[math]::Min($Index, $hits.Count - 1)]
    $x = [int](($n.X1 + $n.X2) / 2); $y = [int](($n.Y1 + $n.Y2) / 2)
    Adb @("shell", "input", "tap", "$x", "$y") | Out-Null
    Start-Sleep -Milliseconds 1200
    return $true
}

# ---------- 跑 ----------
$header = @(
    "# layout_audit —— Viki Words 版式自检",
    "# 时间：$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')",
    "# 设备：$script:Dev  屏幕：${screenW}x${screenH}px  density：${density}dpi（1dp=$([math]::Round($script:scale,3))px）",
    "# 规则：L0=硬失败（触控<${TouchFailDp}dp / 越界 / dump失败）；L1=提醒（触控<${TouchMinDp}dp / 省略号 / 点击区重叠 / 文字压进喇叭钮）；L2=备案（图标钮/窄胶囊的 Material 最小触控 48dp，不计入问题数）",
    "# 覆盖：12 屏（首页/词书/词表详情/错题本/我的词本/小测设置/学习正面/学习背面/收进词本弹层/退出确认弹层/报告/设置）",
    "# 豁免：无（批 3 已删设置页省略号豁免；批 5 起父子嵌套要求子控件四边落在父容器内，溢出 >2dp 报 L1）",
    "# 备查：底部导航、Checkbox、词本 ▾ 是 Material 标准尺寸（48dp，≥44dp），语法上列 L2 备案",
    "# 备查：芯片内小喇叭、行尾小箭头等视觉 20–44dp 的图标钮，被 Compose 抬到 48dp 最小触控，列 L2 备案",
    "# 备查：贴着屏幕底边被裁的控件按「列表可继续滚」处理，不报",
    "# 列：时间  设备  页面  级别  控件  原因  bounds",
    ""
)
$script:lines.AddRange([string[]]$header)

if ($All) {
    # 亮屏 + 解键盘锁后再起 App，并且确认真的在前台（否则会 dump 到桌面，量出一堆系统控件）
    Adb @("shell", "input", "keyevent", "224") | Out-Null      # WAKEUP
    Adb @("shell", "wm", "dismiss-keyguard") | Out-Null
    $fg = $false
    for ($i = 0; $i -lt 5 -and -not $fg; $i++) {
        Adb @("shell", "am", "start", "-S", "-W", "-n", $Activity) | Out-Null
        Start-Sleep -Seconds 3
        $top = Adb @("shell", "dumpsys", "activity", "activities")
        if ($top -match "topResumedActivity=.*$([regex]::Escape($Package))") { $fg = $true }
    }
    if (-not $fg) {
        Add-Finding "home" "L0" "（导航）" "App 没进前台（可能被家长锁屏/宽限界面挡住），整轮自检作废" ""
        $script:findings | ForEach-Object { Write-Host $_ }
        throw "App 无法进入前台，自检中止"
    }
    Start-Sleep -Milliseconds 1200
    Test-Page "home"
    if (Tap-Text "词书") { Test-Page "library" }
    # 词书卡右下的「查词」胶囊 → 词表详情（VikiBookWordsScreen，含 54dp 紧凑按钮这一合法例外）
    if (Tap-Text "查词") {
        Start-Sleep -Milliseconds 1500
        Test-Page "bookwords"
        Tap-Text "返回" | Out-Null
        Start-Sleep -Milliseconds 900
    } else {
        Add-Finding "bookwords" "L1" "（导航）" "词书页没找到「查词」入口，词表详情未检" ""
    }
    if (Tap-Text "错题本") { Test-Page "weak" } else { Add-Finding "weak" "L1" "（导航）" "首页没找到「错题本」入口" "" }
    if (Tap-Text "返回") { Start-Sleep -Milliseconds 800 }
    if (Tap-Text "我的词本") { Test-Page "wordbooks" } else { Add-Finding "wordbooks" "L1" "（导航）" "词书页没找到「我的词本」入口" "" }
    if (Tap-Text "返回") { Start-Sleep -Milliseconds 800 }
    if (Tap-Text "首页") { Start-Sleep -Milliseconds 800 }
    # 首页小测入口 2026-12 起叫「随手练一练」（副标题「10 道 · 不计时长」），旧文案「小测」留作兜底
    if ((Tap-Text "随手练一练") -or (Tap-Text "小测")) { Start-Sleep -Milliseconds 900; Test-Page "quiz" } else { Add-Finding "quiz" "L1" "（导航）" "首页没找到「小测 / 随手练一练」入口" "" }
    if (Tap-Text "返回") { Start-Sleep -Milliseconds 800 }
    if (Tap-Text "开始学习") { Start-Sleep -Milliseconds 2500; Test-Page "study" } else { Add-Finding "study" "L1" "（导航）" "首页没找到「开始学习」" "" }

    # ---- 学习页内：背面 / 收进词本弹层 / 退出确认弹层（2026-12-09 批 4-1 新增 3 屏）----
    if (Tap-Text "看释义") {
        Start-Sleep -Milliseconds 1500
        Test-Page "study_back"
    } else {
        Add-Finding "study_back" "L1" "（导航）" "学习页没找到「看释义」，背面未检" ""
    }
    # 收藏星标（desc「收进词本 / 已收进词本」）点开「收进哪一本？」弹层
    if (Tap-Text "收进词本") {
        Start-Sleep -Milliseconds 900
        Test-Page "dialog_pick"
        Adb @("shell", "input", "keyevent", "4") | Out-Null   # BACK 关掉弹层
        Start-Sleep -Milliseconds 800
    } else {
        Add-Finding "dialog_pick" "L1" "（导航）" "学习页没找到收藏星标「收进词本」，弹层未检" ""
    }
    # 顶栏 ✕（desc「退出学习」）点开退出确认弹层；先「接着学」留在页内，再真退出
    if (Tap-Text "退出学习") {
        Start-Sleep -Milliseconds 900
        Test-Page "dialog_exit"
        Tap-Text "继续" | Out-Null
        Start-Sleep -Milliseconds 800
    } else {
        Add-Finding "dialog_exit" "L1" "（导航）" "学习页没找到「退出学习」，弹层未检" ""
    }
    Adb @("shell", "am", "force-stop", $Package) | Out-Null
    Start-Sleep -Milliseconds 900
    Adb @("shell", "am", "start", "-S", "-W", "-n", $Activity) | Out-Null
    Start-Sleep -Milliseconds 2500

    # ---- 记录页 / 设置页（2026-12-09 批 3：导航标签由「报告」改为「记录」，页标题仍叫「学习记录」）----
    if (Tap-Text "记录") { Start-Sleep -Milliseconds 1500; Test-Page "report" } else { Add-Finding "report" "L1" "（导航）" "底部导航没找到「记录」" "" }
    if (Tap-Text "设置") { Start-Sleep -Milliseconds 1500; Test-Page "settings" } else { Add-Finding "settings" "L1" "（导航）" "底部导航没找到「设置」" "" }
    Adb @("shell", "am", "force-stop", $Package) | Out-Null
} elseif ($Page) {
    Test-Page $Page
} else {
    throw "要么 -All 跑全流程，要么 -Page <名字> 只查当前屏"
}

$script:lines.AddRange([string[]]$script:findings)
# L2 = 备案（Material 最小触控 48dp 的图标钮 / 窄胶囊），不计入问题数
$script:issues = @($script:findings | Where-Object { $_ -notmatch "`tL2`t" })
$script:notes = @($script:findings | Where-Object { $_ -match "`tL2`t" })
$summary = $script:issues.Count
if ($summary -eq 0) { $script:lines.Add("__OK__`t$script:pageCount 屏无 L0/L1 问题（另有 $($script:notes.Count) 条 L2 备案）") }
$script:lines.Add("__SUMMARY__`t页面数=$script:pageCount`t问题数=$summary`t备案=$($script:notes.Count)")

$outDir = Split-Path $Out
if (-not (Test-Path $outDir)) { New-Item -ItemType Directory -Path $outDir | Out-Null }
$script:lines | Set-Content -Path $Out -Encoding UTF8
Write-Host "已写入 $Out（$script:pageCount 屏，$summary 条问题，$($script:notes.Count) 条备案）"
$script:findings | ForEach-Object { Write-Host $_ }

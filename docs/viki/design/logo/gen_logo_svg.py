# -*- coding: utf-8 -*-
"""生成 v3.0 扁平 logo（B7：透明底 + 字标 + 对称波浪线 + 小星闪光）的矢量 SVG。
字标路径复用 v2 矢量稿（viki-logo-v2-legacy.svg），按 760x320 画布等比映射；
新版仅保留字标层，波浪线/星/闪光均为矢量重绘；背景透明，不绘卡底。"""
import math, os, re, xml.etree.ElementTree as ET
HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "viki-logo-v2-legacy.svg")
DST = os.path.join(HERE, "viki-logo.svg")
W, H = 760, 320
SX, SY = W / 580.0, H / 240.0

def subpaths(d):
    return re.findall(r'M[^M]*', d)

def bbox(s):
    nums = [float(x) for x in re.findall(r'-?\d+\.?\d*', s)]
    xs, ys = nums[0::2], nums[1::2]
    return min(xs), min(ys), max(xs), max(ys)

def transform(s):
    out = []
    def repl(m):
        out.append(m.group(0))
        return m.group(0)
    # 仅含 M/L/Z 的绝对坐标路径：成对缩放数值
    toks = re.split(r'([MLZmlz])', s)
    res = []
    for tok in toks:
        if not tok: continue
        if tok in 'MLZmlz':
            res.append(tok)
        else:
            nums = [float(x) for x in re.findall(r'-?\d+\.?\d*', tok)]
            pts = []
            for i in range(0, len(nums), 2):
                pts.append(f"{nums[i]*SX:.2f},{nums[i+1]*SY:.2f}")
            res.append(" ".join(pts))
    return "".join(res)

root = ET.parse(SRC).getroot()
layers = list(root)
def pick(idx, keep):
    res = []
    for sp in subpaths(layers[idx].attrib["d"]):
        if keep(bbox(sp)):
            res.append(transform(sp))
    return "".join(res)

def in_word(b):
    x0, y0, x1, y1 = b
    return x0 >= 44 and x1 <= 520 and y0 >= 74 and y1 <= 176

dark = pick(2, in_word)       # 字标深色轮廓/阴影
brown = pick(3, in_word)      # Words 棕填充
orange = pick(4, lambda b: True)   # Viki 橙
orange_l = pick(5, in_word)   # Viki 浅橙/高光

# 波浪线：与字标 x 63..673 对称（左右各留 7px），3 个完整波，振幅 5.2
wx0, wx1, amp, cy, periods = 70.0, 666.0, 5.2, 242.0, 3.0
pts = []
N = 180
for i in range(N + 1):
    x = wx0 + (wx1 - wx0) * i / N
    y = cy + amp * math.sin(i / N * 2 * math.pi * periods)
    pts.append(f"{x:.2f},{y:.2f}")
wave_d = "M" + " L".join(pts)

def star_points(cx, cy, R, r, rot_deg=0.0):
    out = []
    for i in range(10):
        ang = math.radians(-90 + rot_deg + i * 36)
        rr = R if i % 2 == 0 else r
        out.append(f"{cx + math.cos(ang)*rr:.2f},{cy + math.sin(ang)*rr:.2f}")
    return " ".join(out)

def sparkle(cx, cy, R, inner=0.26):
    return star_points(cx, cy, R, R * inner, 0)

svg = []
svg.append(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" width="{W}" height="{H}">')
svg.append('  <title>Viki Words v3.0 扁平 Logo（B7：透明底 + 对称波浪线 + 小星闪光）</title>')
svg.append('  <!-- 背景透明，不绘奶油卡底。字标路径源自 v2 矢量稿，波浪/星/闪光为矢量重绘。 -->')
# 2026-12-20 用户定稿：横向渐变 8 版里的第 3 个「横向渐变 · 整行」：Viki 左→右 #F0562A→#FF8A45，Words 左→右 #F7944A→#FFC078，高光层白色 32% 透明
svg.append('  <defs>')
svg.append('    <linearGradient id="gViki" gradientUnits="userSpaceOnUse" x1="60" y1="140" x2="310" y2="140">')
svg.append('      <stop offset="0" stop-color="#F0562A"/><stop offset="1" stop-color="#FF8A45"/>')
svg.append('    </linearGradient>')
svg.append('    <linearGradient id="gWords" gradientUnits="userSpaceOnUse" x1="330" y1="170" x2="700" y2="170">')
svg.append('      <stop offset="0" stop-color="#F7944A"/><stop offset="1" stop-color="#FFC078"/>')
svg.append('    </linearGradient>')
svg.append('  </defs>')
svg.append(f'  <path fill="#4A3025" fill-rule="evenodd" d="{dark}"/>')
svg.append(f'  <path fill="url(#gWords)" fill-rule="evenodd" d="{brown}"/>')
svg.append(f'  <path fill="url(#gViki)" fill-rule="evenodd" d="{orange}"/>')
svg.append(f'  <path fill="#FFFFFF" fill-opacity="0.32" fill-rule="evenodd" d="{orange_l}"/>')
svg.append(f'  <path d="{wave_d}" fill="none" stroke="#FFB25C" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"/>')
svg.append('  <circle cx="70" cy="242" r="2.5" fill="#FFB25C"/>')
svg.append('  <circle cx="666" cy="242" r="2.5" fill="#FFB25C"/>')
svg.append(f'  <polygon points="{star_points(650,126,17.2,8.4,-6)}" fill="#F7C948" stroke="#8A5F45" stroke-width="3.2" stroke-linejoin="round"/>')
svg.append(f'  <polygon points="{sparkle(704,126,10)}" fill="#F7C948"/>')
svg.append(f'  <polygon points="{sparkle(723,195,8)}" fill="#FFB25C"/>')
svg.append('  <circle cx="690" cy="207" r="3" fill="#FF7A3C"/>')
svg.append('</svg>')
open(DST, "w", encoding="utf-8").write("\n".join(svg) + "\n")
print("wrote", DST, os.path.getsize(DST), "bytes")

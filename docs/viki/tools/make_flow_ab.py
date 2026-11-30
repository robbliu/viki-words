from PIL import Image, ImageDraw, ImageFont

CREAM = (255, 246, 238)
ORANGE = (254, 138, 60)
ORANGE_SOFT = (255, 224, 205)
DARK = (61, 45, 38)
GRAY = (120, 105, 96)
WHITE = (255, 255, 255)
BLUE = (74, 111, 165)
BLUE_SOFT = (223, 232, 245)
GREEN = (72, 145, 100)

FONT_PATH = "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
BOLD_PATH = "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"


def f(size, bold=False):
    return ImageFont.truetype(BOLD_PATH if bold else FONT_PATH, size, index=2)


W, H = 1740, 1150
img = Image.new("RGB", (W, H), CREAM)
d = ImageDraw.Draw(img)


def box(xy, text, fill=WHITE, outline=(222, 206, 194), tc=DARK, size=22, bold=False, radius=14, pad=14):
    x0, y0, x1, y1 = xy
    d.rounded_rectangle([x0, y0, x1, y1], radius=radius, fill=fill, outline=outline, width=2)
    lines = text.split("\n")
    fnt = f(size, bold)
    heights = [d.textbbox((0, 0), ln, font=fnt)[3] - d.textbbox((0, 0), ln, font=fnt)[1] for ln in lines]
    total = sum(heights) + (len(lines) - 1) * 8
    ty = y0 + ((y1 - y0) - total) / 2
    for ln, hh in zip(lines, heights):
        tw = d.textlength(ln, font=fnt)
        d.text((x0 + ((x1 - x0) - tw) / 2, ty), ln, font=fnt, fill=tc)
        ty += hh + 8


def diamond(cx, cy, hw, hh, text, fill=ORANGE_SOFT, outline=ORANGE, tc=DARK, size=18):
    d.polygon([(cx, cy - hh), (cx + hw, cy), (cx, cy + hh), (cx - hw, cy)], fill=fill, outline=outline, width=2)
    fnt = f(size)
    lines = text.split("\n")
    th = 22 * len(lines)
    ty = cy - th / 2
    for ln in lines:
        tw = d.textlength(ln, font=fnt)
        d.text((cx - tw / 2, ty), ln, font=fnt, fill=tc)
        ty += 22


def arrow(x0, y0, x1, y1, color=ORANGE, width=4, label=None, lsize=16, lcolor=GRAY, off=(0, -26)):
    d.line([x0, y0, x1, y1], fill=color, width=width)
    ang = 16
    if abs(x1 - x0) >= abs(y1 - y0):
        sign = 1 if x1 > x0 else -1
        d.polygon([(x1, y1 - ang // 2), (x1 + sign * 16, y1), (x1, y1 + ang // 2)], fill=color)
    else:
        sign = 1 if y1 > y0 else -1
        d.polygon([(x1 - ang // 2, y1), (x1, y1 + sign * 16), (x1 + ang // 2, y1)], fill=color)
    if label:
        fnt = f(lsize)
        tw = d.textlength(label, font=fnt)
        d.text((x1 - tw / 2 + off[0], y1 + off[1]), label, font=fnt, fill=lcolor)


# 标题
d.text((70, 46), "点分册之后发生什么：A 与 B 的流程对比", font=f(44, True), fill=DARK)
d.text((70, 112), "同一入口「词库 → 点一年级上」，差别在后面的三跳还是一跳，以及退出时落在哪", font=f(22), fill=GRAY)

# ============ A 泳道 ============
ay0, ay1 = 190, 560
d.rounded_rectangle([60, ay0, W - 60, ay1], radius=22, fill=(255, 251, 246), outline=(232, 216, 202), width=2)
d.text((84, ay0 + 16), "A · 现在的实现", font=f(26, True), fill=ORANGE)
d.text((300, ay0 + 22), "3 次点击 · 退出落在牌组列表", font=f(19), fill=GRAY)

yA = ay0 + 120
box((92, yA - 46, 392, yA + 46), "词库页 · 分册卡\n点「一年级上」", size=21)
arrow(392, yA, 470, yA)
box((470, yA - 46, 780, yA + 46), "DeckPicker\n全量牌组树（含系统默认）", fill=WHITE, size=20)
arrow(780, yA, 858, yA)
box((858, yA - 46, 1128, yA + 46), "再点「一年级上」行\n才算选牌组", size=21)
arrow(1128, yA, 1206, yA)
box((1206, yA - 46, 1470, yA + 46), "Reviewer\n开始出卡", fill=(240, 248, 242), outline=(196, 220, 202), size=21)

# A 的退出回路
yx = yA + 88
d.line([1338, yA + 46, 1338, yx], fill=BLUE, width=3)
d.line([1338, yx, 585, yx], fill=BLUE, width=3)
d.line([585, yx, 585, yA + 46], fill=BLUE, width=3)
d.polygon([(585, yA + 46), (578, yA + 62), (592, yA + 62)], fill=BLUE)
d.text((700, yx + 8), "学完 / 按返回：回到牌组列表，不是词库", font=f(19), fill=BLUE)

d.text((92, ay1 - 46), "代价：牌组树把「系统默认 / Viki Words / 北京版…」全摊开；孩子多看一层，多一次点击，退出还落在另一个页面。",
       font=f(20), fill=GRAY)

# ============ B 泳道 ============
by0, by1 = 610, 1060
d.rounded_rectangle([60, by0, W - 60, by1], radius=22, fill=(250, 252, 255), outline=(206, 218, 236), width=2)
d.text((84, by0 + 16), "B · 建议改法", font=f(26, True), fill=BLUE)
d.text((84, by0 + 54), "1 次点击 · 退出回到词库 · 匹配不到才退回 A", font=f(19), fill=GRAY)

yB = by0 + 170
box((92, yB - 48, 392, yB + 48), "词库页 · 分册卡\n点「一年级上」", size=21)
arrow(392, yB, 452, yB)
diamond(612, yB, 152, 62, "按册标题能唯一\n匹配到 deck？", size=18)
d.text((790, yB - 52), "是", font=f(19, True), fill=GREEN)
arrow(766, yB, 836, yB, color=GREEN)
box((836, yB - 48, 1140, yB + 48), "Reviewer 直接开卡\n（就是这一册）", fill=(240, 248, 242), outline=(196, 220, 202), size=21)
d.text((836, yB + 62), "学完 / 按返回 → 直接回词库，进度条当场刷新", font=f(19), fill=BLUE)

d.text((640, yB + 74), "否", font=f(19, True), fill=ORANGE)
arrow(612, yB + 62, 612, yB + 128, color=ORANGE)
box((432, yB + 128, 792, yB + 220), "退回 A：打开 DeckPicker\n（同册多牌组 / 被重命名 / 还没导入）", size=19)

d.text((92, by1 - 52), "代价：要按「版本名 + 册标题」算 deck id（现在集合里是「Viki Words·北京版·一年级上」），", font=f(20), fill=GRAY)
d.text((92, by1 - 26), "　　　多牌组或重命名必须能兜底；右上角保留常驻「牌组列表」入口当逃生口。", font=f(20), fill=GRAY)

img.save("/home/user/Doubao/chats/38457007487606786/preview/flow-ab.png")
print("ok", img.size)

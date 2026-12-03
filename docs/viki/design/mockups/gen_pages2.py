# -*- coding: utf-8 -*-
from gen_lib import page, backbar

def group(title, rows):
    inner = ''
    for i, (label, value) in enumerate(rows):
        last = (i == len(rows) - 1)
        border = '' if last else 'border-bottom:.12rem solid #F4E6D9;'
        inner += f'''<div class="row" style="align-items:center;height:5.7rem;{border}">
<div style="font-size:1.55rem;font-weight:700;color:#4A3428">{label}</div>
<div style="flex:1"></div>
<div style="font-size:1.35rem;color:#9A8676">{value}</div>
<svg style="width:2rem;height:2rem;color:#C9B4A2;margin-left:.5rem"><use href="#i-chev"/></svg></div>'''
    return f'''<div class="col" style="gap:.8rem">
<div style="font-size:1.4rem;font-weight:800;color:#A08573;letter-spacing:.04rem">{title}</div>
<div class="card" style="padding:.2rem 1.7rem">{inner}</div></div>'''

# ---------------- 4. 小测设置 ----------------
types = [("g-copy", "选择题", "看词选意思"), ("g-speaker", "听音辨义", "听音选意思"),
         ("g-image", "看图选词", "看图选单词"), ("g-pencil", "例句填空", "补上缺的词"),
         ("g-leaf", "看中文选词", "中文找英文"), ("g-clock", "听写", "听音写单词"),
         ("g-grid", "拼写", "按中文拼"), ("g-shuffle", "乱序拼词", "字母重排"),
         ("g-syllable", "音节拼词", "按音节拼")]
cells = ''
for i, (ic, nm, desc) in enumerate(types):
    on = i < 3
    if on:
        style = 'background:#FFF6EE;border-color:#FFC79E;box-shadow:0 .5rem 0 #FBC49B'
        icol = '#E0631F'
    else:
        style = ''
        icol = '#A08573'
    cells += f'''<div class="card" style="{style};display:flex;flex-direction:column;align-items:center;justify-content:center;gap:.55rem">
<svg style="width:3.6rem;height:3.6rem;color:{icol}"><use href="#{ic}"/></svg>
<div style="font-size:1.6rem;font-weight:800;color:#4A3428">{nm}</div>
<div style="font-size:1.15rem;color:#B49B87">{desc}</div></div>'''

body = backbar("小测") + f'''
<div class="pad"><div class="sub">只练习，不计入学习时长，也不改复习安排</div></div>
<div class="pad" style="margin-top:1rem"><div class="card" style="padding:.7rem;display:flex;gap:.6rem">
  <div class="btn" style="flex:1;height:4.8rem;font-size:1.45rem">当前计划</div>
  <div style="flex:1;height:4.8rem;display:flex;align-items:center;justify-content:center;font-size:1.45rem;font-weight:700;color:#8A6A55">全部已学</div>
  <div style="flex:1;height:4.8rem;display:flex;align-items:center;justify-content:center;font-size:1.45rem;font-weight:700;color:#8A6A55">错题本 8</div>
  <div style="flex:1;height:4.8rem;display:flex;align-items:center;justify-content:center;gap:.3rem;font-size:1.45rem;font-weight:700;color:#8A6A55">我的词本<svg style="width:1.6rem;height:1.6rem"><use href="#i-chev"/></svg></div>
</div></div>
<div class="pad" style="margin-top:1rem"><div class="card" style="background:#FFF6EE;border-color:#F9DCC4;padding:1.5rem 1.7rem">
  <div class="row" style="align-items:baseline;gap:.5rem"><span style="font-size:2rem;font-weight:800;color:#4A3428">共 320 个词</span><span style="font-size:1.35rem;color:#8A6A55">可以练，一次 10 道题</span></div>
  <div style="font-size:1.2rem;color:#B49B87;margin-top:.4rem">抽到哪题算哪题，答对不涨星、答错会进错题本</div>
</div></div>
<div class="pad" style="margin-top:1.6rem"><div class="row" style="justify-content:space-between;align-items:baseline">
  <div class="sect">选题型</div><div style="font-size:1.3rem;color:#9A8676">已选 3 种</div></div></div>
<div class="pad" style="margin-top:1rem;flex:1;display:flex;min-height:0">
  <div style="display:grid;grid-template-columns:repeat(3,1fr);grid-template-rows:repeat(3,1fr);gap:1.1rem;width:100%;height:100%">{cells}</div>
</div>
<div class="pad" style="padding:1.2rem 2rem 2.2rem">
  <div style="font-size:1.25rem;color:#B49B87;text-align:center;margin-bottom:1rem">3 种题型混着出，约 4 分钟</div>
  <div class="btn" style="height:7.4rem;font-size:2.4rem;letter-spacing:.06rem">开始小测</div>
</div>'''
page("v15-quiz", "小测设置", body, active=None)

# ---------------- 5. 报告 ----------------
bars = [("一", 0), ("二", 12), ("三", 20), ("四", 8), ("五", 18), ("六", 16), ("日", 0)]
mx = 20
bars_html = ''
for i, (d, v) in enumerate(bars):
    today = (d == "五")
    hpx = max(v / mx * 12, .7)
    color = 'linear-gradient(180deg,#FF9558,#FF7A3C)' if v > 0 else '#EFE2D4'
    lab = f'<div style="font-size:1.25rem;font-weight:800;color:#E0631F;margin-bottom:.4rem">{v}</div>' if v > 0 else '<div style="height:2.3rem"></div>'
    bars_html += f'''<div style="flex:1;display:flex;flex-direction:column;align-items:center;justify-content:flex-end">
{lab}<div style="width:2.8rem;height:{hpx:.2f}rem;border-radius:.9rem;background:{color}"></div>
<div style="font-size:1.3rem;font-weight:{'800' if today else '400'};color:{'#E0631F' if today else '#9A8676'};margin-top:.7rem">{d}</div></div>'''

body = f'''
<div class="pad" style="padding-top:.6rem"><div class="row" style="justify-content:space-between;align-items:center">
  <div class="h1">学习记录</div>
  <div class="pill"><svg style="width:2rem;height:2rem;color:#8A6A55"><use href="#i-back"/></svg>今天 · 12月4日<svg style="width:2rem;height:2rem;color:#C9B4A2"><use href="#i-chev"/></svg></div>
</div>
<div style="margin-top:.6rem;font-size:1.35rem;color:#9C8271">可看最近 14 天（含今天）</div></div>

<div class="pad" style="margin-top:1.3rem"><div class="card" style="padding:2.2rem 1.8rem;display:flex;flex-direction:column;gap:1.1rem">
  <div class="row" style="align-items:center;gap:1.9rem">
    <div style="width:14.6rem;height:14.6rem;flex:none;border-radius:99rem;background:conic-gradient(#FF7A3C 0 86%,#F6E3D4 86% 100%);display:flex;align-items:center;justify-content:center">
      <div style="width:78%;height:78%;border-radius:99rem;background:#fff;display:flex;flex-direction:column;align-items:center;justify-content:center">
        <div style="font-size:3.4rem;font-weight:800;color:#E0631F;line-height:1">86<span style="font-size:1.5rem">%</span></div>
        <div style="font-size:1.05rem;color:#B49B87;margin-top:.3rem">正确率</div>
      </div>
    </div>
    <div class="col" style="flex:1;gap:.2rem">
      <div class="row" style="justify-content:space-between;align-items:baseline;padding:.55rem 0"><span style="font-size:1.35rem;color:#8A6A55">学习时长</span><span style="font-size:2.1rem;font-weight:800;color:#4A3428">18<span style="font-size:1.3rem;font-weight:700;color:#9A8676"> 分钟</span></span></div>
      <div class="row" style="justify-content:space-between;align-items:baseline;padding:.55rem 0;border-top:.12rem solid #F4E6D9"><span style="font-size:1.35rem;color:#8A6A55">新学单词</span><span style="font-size:2.1rem;font-weight:800;color:#3F8F4C">12<span style="font-size:1.3rem;font-weight:700;color:#9A8676"> 个</span></span></div>
      <div class="row" style="justify-content:space-between;align-items:baseline;padding:.55rem 0;border-top:.12rem solid #F4E6D9"><span style="font-size:1.35rem;color:#8A6A55">复习单词</span><span style="font-size:2.1rem;font-weight:800;color:#A8741F">26<span style="font-size:1.3rem;font-weight:700;color:#9A8676"> 个</span></span></div>
    </div>
  </div>
  <div style="display:grid;grid-template-columns:repeat(4,1fr);gap:.6rem;border-top:.12rem solid #F4E6D9;padding-top:1rem">
    <div class="col" style="gap:.2rem"><span style="font-size:1.12rem;color:#A08573">学了 5 组</span><span style="font-size:1.4rem;font-weight:800;color:#4A3428">35 张卡</span></div>
    <div class="col" style="gap:.2rem"><span style="font-size:1.12rem;color:#A08573">平均每张</span><span style="font-size:1.4rem;font-weight:800;color:#4A3428">31 秒</span></div>
    <div class="col" style="gap:.2rem"><span style="font-size:1.12rem;color:#A08573">答错进本</span><span style="font-size:1.4rem;font-weight:800;color:#D94848">5 个</span></div>
    <div class="col" style="gap:.2rem"><span style="font-size:1.12rem;color:#A08573">新点亮</span><span style="font-size:1.4rem;font-weight:800;color:#E0631F">1 枚</span></div>
  </div>
</div></div>

<div class="pad" style="margin-top:.9rem"><div class="card" style="background:#FFEDED;border-color:#F8CFCF;padding:1.4rem 1.7rem;display:flex;align-items:center;gap:1.2rem">
  <span style="width:4.6rem;height:4.6rem;flex:none;border-radius:99rem;background:#fff;border:.12rem solid #F6C9C9;display:flex;align-items:center;justify-content:center;color:#D94848"><svg width="2.9rem" height="2.9rem" viewBox="0 0 32 32"><use href="#g-wrong"/></svg></span>
  <div class="col" style="gap:.15rem;flex:1"><div style="font-size:1.6rem;font-weight:800;color:#B23434">错题本</div><div style="font-size:1.2rem;color:#C07272">8 个词还在排队</div></div>
  <div class="row" style="align-items:center;gap:.2rem;font-size:1.4rem;font-weight:800;color:#D94848">去看看<svg style="width:2rem;height:2rem"><use href="#i-chev"/></svg></div>
</div></div>

<div class="pad" style="margin-top:1rem"><div class="card" style="padding:1.7rem 1.6rem 1rem">
  <div class="row" style="justify-content:space-between;align-items:baseline"><div style="font-size:1.8rem;font-weight:800;color:#4A3428">本周学习时长</div><div style="font-size:1.25rem;color:#9A8676">共 74 分钟</div></div>
  <div style="display:flex;align-items:flex-end;gap:.4rem;height:16.4rem;margin-top:1.4rem">{bars_html}</div>
</div></div>

<div class="pad" style="margin-top:1rem"><div class="card" style="padding:1.4rem 1.7rem;display:flex;align-items:center;gap:1.2rem">
  <span style="width:4.8rem;height:4.8rem;flex:none;border-radius:99rem;background:linear-gradient(180deg,#FF9558,#FF7A3C);box-shadow:0 .35rem 0 #E0631F;display:flex;align-items:center;justify-content:center;color:#fff"><svg width="2.9rem" height="2.9rem" viewBox="0 0 32 32"><use href="#g-badge"/></svg></span>
  <div class="col" style="gap:.15rem;flex:1"><div style="font-size:1.55rem;font-weight:800;color:#4A3428">成就徽章 · 已点亮 1 / 21</div><div style="font-size:1.2rem;color:#B49B87">下一枚：连续打卡 7 天（2 / 7）</div></div>
  <svg style="width:2rem;height:2rem;color:#C9B4A2"><use href="#i-chev"/></svg>
</div></div>
<div class="pad" style="margin-top:1.2rem;font-size:1.25rem;color:#B49B87;text-align:center;line-height:1.6">每天 0 点重新统计；只算真的在学的时长，卡放着不动不计</div>'''
page("v15-report", "报告", body, active=2)

# ---------------- 6. 成就徽章 ----------------
def badge(name, cond, prog, level, lit=False):
    if lit:
        circ = 'background:linear-gradient(180deg,#FF9558,#FF7A3C);color:#fff;box-shadow:0 .35rem 0 #E0631F'
        right = '<span style="height:2.9rem;display:flex;align-items:center;padding:0 1rem;border-radius:99rem;background:#FFEFE0;border:.12rem solid #F7D3B8;color:#E0631F;font-size:1.15rem;font-weight:800">已点亮</span>'
        card_style = 'border-color:#FFC79E;box-shadow:0 .5rem 0 #FBC49B'
        bar = '#FF7A3C'
    else:
        circ = 'background:#F4EDE5;color:#C0AC9B'
        right = f'<span style="font-size:1.25rem;font-weight:800;color:#B49B87">{prog}</span>'
        card_style = ''
        bar = '#F0C09A'
    w = prog.split('/')[0].strip() if not lit else '100'
    tot = prog.split('/')[1].strip() if not lit else '100'
    pct = int(float(w) / float(tot) * 100) if tot else 0
    return f'''<div class="card" style="{card_style};padding:1.3rem 1.5rem;display:flex;align-items:center;gap:1.3rem">
  <div style="width:5.6rem;height:5.6rem;flex:none;border-radius:99rem;{circ};display:flex;align-items:center;justify-content:center"><svg width="3rem" height="3rem" viewBox="0 0 32 32"><use href="#g-badge"/></svg></div>
  <div class="col" style="flex:1;gap:.35rem">
    <div class="row" style="align-items:center;gap:.6rem"><span style="font-size:.1rem;display:none"></span><span style="font-size:1.7rem;font-weight:800;color:#4A3428">{name}</span><span style="font-size:1.2rem;font-weight:800;color:#C9B4A2;letter-spacing:.08rem">{level}</span></div>
    <div style="font-size:1.2rem;color:#9A8676">{cond}</div>
    <div style="height:.9rem;border-radius:99rem;background:#F6E3D4;overflow:hidden;margin-top:.15rem"><div style="width:{pct}%;height:100%;border-radius:99rem;background:{bar}"></div></div>
  </div>
  {right}</div>'''

body = backbar("成就徽章") + f'''
<div class="pad"><div class="sub">七个维度各三档 · 已点亮 1 / 21（点亮的永久保留）</div></div>
<div class="pad" style="margin-top:1.5rem"><div class="row" style="justify-content:space-between;align-items:baseline"><div class="sect">坚持</div><div style="font-size:1.2rem;color:#9A8676">1 / 3</div></div></div>
<div class="pad" style="margin-top:.9rem"><div class="col" style="gap:.9rem">
{badge("连续打卡 3 天", "连着 3 天都来学", "3 / 3", "I", True)}
{badge("连续打卡 7 天", "连着 7 天都来学，今天已第 2 天", "2 / 7", "II")}
{badge("连续打卡 30 天", "连着 30 天不断", "2 / 30", "III")}
</div></div>
<div class="pad" style="margin-top:1.5rem"><div class="row" style="justify-content:space-between;align-items:baseline"><div class="sect">准确</div><div style="font-size:1.2rem;color:#9A8676">0 / 3</div></div></div>
<div class="pad" style="margin-top:.9rem"><div class="col" style="gap:.9rem">
{badge("答对 50 题", "累计答对 50 题", "18 / 50", "I")}
{badge("答对 200 题", "累计答对 200 题", "18 / 200", "II")}
</div></div>
<div class="pad" style="margin-top:1.5rem"><div class="row" style="justify-content:space-between;align-items:baseline"><div class="sect">速度</div><div style="font-size:1.2rem;color:#9A8676">0 / 3</div></div></div>
<div class="pad" style="margin-top:.9rem"><div class="card" style="padding:1.3rem 1.5rem;display:flex;align-items:center;gap:1.3rem;opacity:.55">
  <div style="width:5.6rem;height:5.6rem;flex:none;border-radius:99rem;background:#F4EDE5;color:#C0AC9B;display:flex;align-items:center;justify-content:center"><svg width="3rem" height="3rem" viewBox="0 0 32 32"><use href="#g-badge"/></svg></div>
  <div style="font-size:1.6rem;font-weight:800;color:#4A3428">3 分钟学完一组</div></div></div>'''
page("v15-badges", "成就徽章", body, active=None)

# ---------------- 7. 设置 ----------------
body = f'''
<div class="pad" style="padding-top:.6rem"><div class="h1">Viki 设置</div>
<div style="margin-top:.6rem;font-size:1.35rem;color:#9C8271">改完立刻生效，孩子的词不会丢</div></div>
<div class="pad" style="margin-top:1.4rem;display:flex;flex-direction:column;gap:1.5rem;flex:1;min-height:0">
{group("学习量", [("每天学习时长", "20 分钟"), ("复习节奏", "标准"), ("每天学几个新词", "20 个"), ("一组取几个词", "7 个"), ("学完一组就锁屏", "关")])}
{group("题型与难度", [("小测一次几题", "10 道"), ("选择题几个选项", "4 个"), ("错题毕业次数", "3 次"), ("题目难度", "入门")])}
{group("声音与显示", [("自动发音", "开"), ("发音口音", "英式"), ("播放速度", "1.0×")])}
</div>'''
page("v15-settings", "设置", body, active=3)
print('part2 done')

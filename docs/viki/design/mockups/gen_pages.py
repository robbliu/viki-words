# -*- coding: utf-8 -*-
from gen_lib import page, backbar, SB

STAR = '<svg style="width:2.6rem;height:2.6rem;color:#D9C4B2;flex:none"><use href="#i-star"/></svg>'
STAR_ON = '<svg style="width:2.6rem;height:2.6rem;color:#FF8A3D;flex:none"><use href="#i-star"/></svg>'

def searchbox(ph):
    return f'''<div class="pad" style="margin-top:1rem"><div class="card" style="height:5.8rem;border-radius:1.8rem;display:flex;align-items:center;gap:1rem;padding:0 1.6rem">
<svg style="width:2.6rem;height:2.6rem;color:#B49B87;flex:none"><use href="#g-search"/></svg>
<div style="font-size:1.6rem;color:#B49B87">{ph}</div></div></div>'''

def vrow(word, ipa, definition, right=STAR, extra=''):
    return f'''<div class="vrow"><div class="col" style="flex:1">
<div class="row" style="align-items:baseline;gap:.8rem"><span class="word">{word}</span><span class="ipa">{ipa}</span></div>
<div class="def">{definition}</div>{extra}</div>{right}</div>'''

# ---------------- 1. 词书详情 ----------------
words = [
    ("experience", "/ɪkˈspɪəriəns/", "n. （一次）经历，感受，体验", STAR_ON),
    ("decide", "/dɪˈsaɪd/", "v. 对…做出抉择，决定，下决心", STAR),
    ("courage", "/ˈkʌrɪdʒ/", "n. 勇气，胆量", STAR),
    ("journey", "/ˈdʒɜːni/", "n. 旅行，行程；历程", STAR),
    ("memory", "/ˈmeməri/", "n. 记忆，回忆；记忆力", STAR),
    ("promise", "/ˈprɒmɪs/", "v. 承诺，保证；n. 诺言", STAR),
    ("improve", "/ɪmˈpruːv/", "v. 改进，改善，提高", STAR),
]
rows = ''.join(vrow(*w) for w in words)
body = backbar("小升初衔接词 800") + f'''
<div class="pad"><div class="sub">800 个词 · 已学 1 个</div></div>
{searchbox("只在这本里搜")}
<div class="pad" style="margin-top:1rem"><div class="row" style="gap:1rem">
  <div class="card" style="flex:1;height:6.4rem;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:.1rem">
    <div style="font-size:1.7rem;font-weight:800;color:#4A3428">全书 800 个词</div>
    <div style="font-size:1.15rem;color:#B49B87">点词看释义</div>
  </div>
  <div class="btn" style="flex:1;height:6.4rem;font-size:1.9rem">练这本 800 个</div>
</div></div>
<div class="pad" style="margin-top:1rem;flex:1;display:flex;min-height:0">
  <div class="card listcard" style="width:100%">{rows}</div>
</div>'''
page("v15-bookdetail", "词书详情", body, active=None)

# ---------------- 2. 我的收藏 ----------------
fav = [
    ("courage", "/ˈkʌrɪdʒ/", "n. 勇气，胆量", "小升初衔接词"),
    ("journey", "/ˈdʒɜːni/", "n. 旅行，行程；历程", "2026 蝶变小学词汇"),
    ("promise", "/ˈprɒmɪs/", "v. 承诺，保证；n. 诺言", "北京版 八年级下册"),
    ("improve", "/ɪmˈpruːv/", "v. 改进，改善，提高", "小升初衔接词"),
    ("memory", "/ˈmeməri/", "n. 记忆，回忆；记忆力", "小升初衔接词"),
]
favrows = ''
for w, i, d, src in fav:
    favrows += f'''<div class="vrow"><div class="col" style="flex:1">
<div class="row" style="align-items:baseline;gap:.8rem"><span class="word">{w}</span><span class="ipa">{i}</span></div>
<div class="def">{d}</div>
<div style="margin-top:.5rem"><span style="height:2.6rem;display:inline-flex;align-items:center;padding:0 .9rem;border-radius:.8rem;background:#EAF3FF;border:.12rem solid #CFE2F8;color:#2F6FB5;font-size:1.15rem;font-weight:700">{src}</span></div>
</div><div class="iconbtn" style="width:3.8rem;height:3.8rem"><svg style="width:2rem;height:2rem"><use href="#i-x"/></svg></div></div>'''

body = backbar("我的收藏") + f'''
<div class="pad"><div class="sub">自己收的词，和错题本分开管</div></div>
<div class="pad" style="margin-top:1rem"><div class="row" style="align-items:center;gap:.9rem">
  <div class="pill" style="background:#EAF3FF;border-color:#CFE2F8;color:#22548B">已选 3 个</div>
  <div style="flex:1"></div>
  <div class="pill" style="height:4rem;color:#8A6A55">全不选</div>
  <div class="pill" style="height:4rem;color:#8A6A55">粘贴导入</div>
  <div class="pill" style="height:4rem;color:#8A6A55">移出选中</div>
</div>
<div style="margin-top:.8rem;font-size:1.22rem;color:#B49B87;line-height:1.5">粘贴导入：一行一个词，支持「单词 空格 中文」，导入后自动查音标与释义</div>
</div>
<div class="pad" style="margin-top:1rem;flex:1;display:flex;min-height:0">
  <div class="card listcard" style="width:100%">{favrows}</div>
</div>
<div class="pad" style="padding:1.2rem 2rem 2.2rem"><div class="row" style="gap:1rem">
  <div class="btn" style="flex:1.5;height:7.2rem;font-size:2.1rem">练这 3 个</div>
  <div class="btn2" style="flex:1;height:7.2rem;font-size:1.65rem">选择题型再练</div>
</div></div>'''
page("v15-favorites", "我的收藏", body, active=None)

# ---------------- 3. 错题本 ----------------
wrong = [
    ("decide", "/dɪˈsaɪd/", "v. 对…做出抉择，决定，下决心", "还差 1 次"),
    ("courage", "/ˈkʌrɪdʒ/", "n. 勇气，胆量", "还差 2 次"),
    ("improve", "/ɪmˈpruːv/", "v. 改进，改善，提高", "还差 2 次"),
    ("journey", "/ˈdʒɜːni/", "n. 旅行，行程；历程", "还差 3 次"),
    ("promise", "/ˈprɒmɪs/", "v. 承诺，保证；n. 诺言", "还差 3 次"),
    ("memory", "/ˈmeməri/", "n. 记忆，回忆；记忆力", "还差 3 次"),
    ("borrow", "/ˈbɒrəʊ/", "v. 借入，借用", "还差 3 次"),
    ("weather", "/ˈweðə/", "n. 天气，气象", "还差 3 次"),
]
wrows = ''
for w, i, d, left in wrong:
    wrows += f'''<div class="vrow"><div class="col" style="flex:1">
<div class="row" style="align-items:baseline;gap:.8rem"><span class="word">{w}</span><span class="ipa">{i}</span></div>
<div class="def">{d}</div></div>
<span style="height:2.9rem;display:flex;align-items:center;padding:0 1rem;border-radius:99rem;background:#FFEDED;border:.12rem solid #F8CFCF;color:#D94848;font-size:1.2rem;font-weight:800;white-space:nowrap">{left}</span></div>'''

body = backbar("错题本") + f'''
<div class="pad"><div class="sub">做错的词会自动进来，连着答对 3 次就毕业</div></div>
<div class="pad" style="margin-top:1rem"><div class="card" style="background:#FFEDED;border-color:#F8CFCF;padding:1.6rem 1.2rem;display:flex">
  <div class="col" style="flex:1;align-items:center;gap:.2rem"><div style="font-size:2.6rem;font-weight:800;color:#B23434">8</div><div style="font-size:1.2rem;color:#C07272">待复习</div></div>
  <div style="width:.12rem;background:#F3C3C3"></div>
  <div class="col" style="flex:1;align-items:center;gap:.2rem"><div style="font-size:2.6rem;font-weight:800;color:#B23434">12</div><div style="font-size:1.2rem;color:#C07272">已毕业</div></div>
  <div style="width:.12rem;background:#F3C3C3"></div>
  <div class="col" style="flex:1;align-items:center;gap:.2rem"><div style="font-size:2.6rem;font-weight:800;color:#B23434">5</div><div style="font-size:1.2rem;color:#C07272">本周新进</div></div>
</div></div>
<div class="pad" style="margin-top:1rem;flex:1;display:flex;min-height:0">
  <div class="card listcard" style="width:100%">{wrows}</div>
</div>
<div class="pad" style="padding:1.2rem 2rem 2.2rem"><div class="btn" style="height:7.4rem;font-size:2.4rem;letter-spacing:.06rem">练这 8 个</div></div>'''
page("v15-wrongbook", "错题本", body, active=None)
print('part1 done')

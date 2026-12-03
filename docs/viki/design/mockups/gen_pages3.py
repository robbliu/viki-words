# -*- coding: utf-8 -*-
from gen_lib import page, backbar, popup

# ---------------- 8. 弹层：单选 ----------------
opts = ['10 个', '15 个', '20 个', '25 个', '30 个']
rows = ''
for i, o in enumerate(opts):
    on = (o == '20 个')
    radio = ('<span style="width:2.8rem;height:2.8rem;flex:none;border-radius:99rem;border:.32rem solid #FF7A3C;display:flex;align-items:center;justify-content:center"><span style="width:1.3rem;height:1.3rem;border-radius:99rem;background:#FF7A3C"></span></span>'
             if on else '<span style="width:2.8rem;height:2.8rem;flex:none;border-radius:99rem;border:.24rem solid #E2D0C0"></span>')
    style = 'background:#FFF6EE;border:.16rem solid #FFC79E;border-radius:1.6rem;' if on else 'border-bottom:.12rem solid #F4E6D9;'
    lc = '#E0631F' if on else '#4A3428'
    rows += f'''<div class="row" style="align-items:center;gap:1.2rem;height:6.2rem;padding:0 1.2rem;{style}">{radio}
<div style="font-size:1.7rem;font-weight:{'800' if on else '700'};color:{lc}">{o}</div>
<div style="flex:1"></div>{'<span style="font-size:1.2rem;color:#E0631F;font-weight:700">现在用的</span>' if on else ''}</div>'''

layer = f'''<div class="card" style="position:absolute;top:50%;left:50%;transform:translate(-50%,-50%);width:31.5rem;border-radius:2.8rem;padding:2.2rem 2.2rem 2rem;box-shadow:0 .8rem 0 #E9CBB0,0 2rem 4rem rgba(80,50,30,.22)">
<div style="font-size:2.3rem;font-weight:800;color:#4A3428;letter-spacing:-.02rem">每天学几个新词</div>
<div style="font-size:1.3rem;color:#9A8676;margin-top:.5rem">按这个数，每天从勾选的词书里取新词</div>
<div class="col" style="margin-top:1.2rem">{rows}</div>
<div class="row" style="gap:1rem;margin-top:1.6rem">
  <div class="btn2" style="flex:1;height:6.4rem;font-size:1.9rem">取消</div>
  <div class="btn" style="flex:1.4;height:6.4rem;font-size:2rem">确定</div>
</div></div>'''
popup("v15-sheet-option", "单选弹层", layer, "v15-settings")

# ---------------- 9. 弹层：退出学习 ----------------
layer = '''<div class="card" style="position:absolute;top:50%;left:50%;transform:translate(-50%,-50%);width:29rem;border-radius:2.8rem;padding:2.6rem 2.4rem 2.2rem;box-shadow:0 .8rem 0 #E9CBB0,0 2rem 4rem rgba(80,50,30,.22)">
<div style="font-size:2.3rem;font-weight:800;color:#4A3428;letter-spacing:-.02rem">还没学完，要走吗？</div>
<div style="font-size:1.4rem;color:#8A6A55;margin-top:.8rem;line-height:1.5">这一组 7 个词，你已经学了 3 个。<br>学过的都记着，下次接着来。</div>
<div class="col" style="gap:1rem;margin-top:2rem">
  <div class="btn" style="height:6.8rem;font-size:2.1rem">接着学</div>
  <div class="btn2" style="height:6.8rem;font-size:2.1rem">退出</div>
</div></div>'''
popup("v15-dialog-exit", "退出确认", layer, "v15-learn-a")

# ---------------- 10. 弹层：新徽章 ----------------
layer = '''<div class="card" style="position:absolute;top:50%;left:50%;transform:translate(-50%,-50%);width:25rem;border-radius:2.8rem;padding:2.8rem 2.2rem 2.2rem;display:flex;flex-direction:column;align-items:center;box-shadow:0 .8rem 0 #E9CBB0,0 2rem 4rem rgba(80,50,30,.22)">
<div style="font-size:1.3rem;font-weight:800;color:#E0631F;letter-spacing:.2rem">新徽章</div>
<div style="width:11rem;height:11rem;border-radius:99rem;margin-top:1.4rem;background:linear-gradient(180deg,#FF9558,#FF7A3C);box-shadow:0 .6rem 0 #E0631F,0 1.2rem 2rem rgba(224,99,31,.3);display:flex;align-items:center;justify-content:center;color:#fff"><svg width="5.8rem" height="5.8rem" viewBox="0 0 32 32"><use href="#g-badge"/></svg></div>
<div style="font-size:2.4rem;font-weight:800;color:#4A3428;margin-top:1.6rem">连续打卡 7 天</div>
<div style="font-size:1.35rem;color:#9A8676;margin-top:.6rem;text-align:center;line-height:1.5">连着 7 天都来学，今天达成。<br>点亮的徽章会一直留着。</div>
<div class="btn" style="width:100%;height:6.8rem;font-size:2.1rem;margin-top:2rem">收下</div></div>'''
popup("v15-dialog-badge", "新徽章", layer, "v15-report")

# ---------------- 11. 弹层：选一本词本 ----------------
books = [("我的收藏", "1 个词", "#2F6FB5", "#EAF3FF", "#CFE2F8", False),
         ("小升初衔接词 800", "800 个词 · 当前在用", "#E0631F", "#FFEFE0", "#F7D3B8", True),
         ("2026 蝶变小学词汇", "1630 个词", "#8A6A55", "#F6F1EA", "#E6DACC", False)]
brows = ''
for nm, sub, c, b, bd, cur in books:
    brows += f'''<div class="row" style="align-items:center;gap:1.2rem;height:7.4rem;border-bottom:.12rem solid #F4E6D9">
<span style="width:4.6rem;height:4.6rem;flex:none;border-radius:1.2rem;background:{b};border:.12rem solid {bd};display:flex;align-items:center;justify-content:center;color:{c}"><svg width="2.6rem" height="2.6rem" viewBox="0 0 24 24"><use href="#i-book"/></svg></span>
<div class="col" style="flex:1;gap:.15rem"><div style="font-size:1.6rem;font-weight:800;color:#4A3428">{nm}</div><div style="font-size:1.2rem;color:#9A8676">{sub}</div></div>
{'<svg style="width:2.2rem;height:2.2rem;color:#E0631F"><use href="#i-check"/></svg>' if cur else ''}</div>'''

layer = f'''<div style="position:absolute;left:0;right:0;bottom:0;background:#FFFBF4;border-radius:3.2rem 3.2rem 0 0;padding:2rem 2rem 2.6rem;box-shadow:0 -1rem 3rem rgba(80,50,30,.18)">
<div class="row" style="align-items:center"><div style="font-size:2.2rem;font-weight:800;color:#4A3428">选一本词本</div><div style="flex:1"></div><div class="iconbtn"><svg style="width:2.2rem;height:2.2rem"><use href="#i-x"/></svg></div></div>
<div class="card" style="height:5.4rem;border-radius:1.8rem;display:flex;align-items:center;gap:.9rem;padding:0 1.4rem;margin-top:1.2rem">
<svg style="width:2.4rem;height:2.4rem;color:#B49B87"><use href="#g-search"/></svg><div style="font-size:1.5rem;color:#B49B87">搜词本名</div></div>
<div class="col" style="margin-top:.6rem">{brows}</div>
<div class="row" style="gap:1rem;margin-top:1.6rem">
  <div class="btn2" style="flex:1;height:6.4rem;font-size:1.8rem">管理我的词本</div>
  <div class="btn2" style="flex:1;height:6.4rem;font-size:1.9rem;color:#E0631F">关闭</div>
</div></div>'''
popup("v15-sheet-book", "选词本", layer, "v15-books")

# ---------------- 12. 搜索空态 ----------------
sug = [("borrow", "/ˈbɒrəʊ/", "v. 借入，借用"), ("yellow", "/ˈjeləʊ/", "adj. 黄色的  n. 黄色"), ("low", "/ləʊ/", "adj. 低的，矮的")]
srows = ''
for w, i, d in sug:
    srows += f'''<div class="row" style="align-items:center;gap:1.2rem;height:7rem;border-bottom:.12rem solid #F4E6D9">
<div class="col" style="flex:1;gap:.15rem"><div class="row" style="align-items:baseline;gap:.7rem"><span style="font-size:1.75rem;font-weight:800;color:#4A3428">{w}</span><span style="font-size:1.15rem;color:#B49B87">{i}</span></div><div style="font-size:1.35rem;color:#8A6A55">{d}</div></div>
<svg style="width:2.4rem;height:2.4rem;color:#D9C4B2"><use href="#i-chev"/></svg></div>'''

body = f'''
<div class="pad" style="padding-top:.6rem"><div class="row" style="justify-content:space-between;align-items:center">
  <div class="h1">词书</div>
  <div class="pill"><svg style="width:2.2rem;height:2.2rem;color:#FF7A3C"><use href="#i-book"/></svg>在学 2 本</div></div>
<div style="margin-top:.6rem;font-size:1.35rem;color:#9C8271">新词只从勾选的词书出，复习会带上以前学过的</div></div>
<div class="pad" style="margin-top:1.2rem"><div class="card" style="height:5.8rem;border-radius:1.8rem;border-color:#FFC79E;display:flex;align-items:center;gap:1rem;padding:0 1.6rem">
  <svg style="width:2.6rem;height:2.6rem;color:#B49B87;flex:none"><use href="#g-search"/></svg>
  <div style="font-size:1.6rem;color:#4A3428;flex:1">xyz</div>
  <div class="iconbtn" style="width:3.6rem;height:3.6rem;border:none;box-shadow:none;background:#F6EFE7"><svg style="width:2rem;height:2rem"><use href="#i-x"/></svg></div>
</div></div>
<div class="pad" style="margin-top:2.4rem;display:flex;flex-direction:column;align-items:center">
  <div style="width:12rem;height:12rem;border-radius:99rem;background:#FFF0E2;border:.18rem solid #F9DCC4;display:flex;align-items:center;justify-content:center;color:#E8A87C"><svg style="width:6rem;height:6rem"><use href="#g-search"/></svg></div>
  <div style="font-size:2rem;font-weight:800;color:#4A3428;margin-top:1.6rem">没找到「xyz」</div>
  <div style="font-size:1.35rem;color:#9A8676;margin-top:.6rem">换个词试试，或者只搜中文</div>
  <div class="pill" style="margin-top:1.4rem;height:4.6rem;color:#E0631F;border-color:#F7D3B8;background:#FFF6EE">清空搜索</div>
</div>
<div class="pad" style="margin-top:2.4rem"><div class="row" style="justify-content:space-between;align-items:baseline"><div style="font-size:1.5rem;font-weight:800;color:#8A6A55">可能是这几个</div><div style="font-size:1.2rem;color:#B49B87">按拼写接近</div></div>
<div class="card" style="margin-top:.9rem;padding:0 1.7rem">{srows}</div></div>'''
page("v15-search-empty", "搜索空态", body, active=1)
print('part3 done')

# -*- coding: utf-8 -*-
from gen_tablet import *

# ---------- 单选设置 ----------
opts = [('10 分钟', '轻一点，适合刚开始', False), ('15 分钟', '', False), ('20 分钟', '现在用的', True),
        ('25 分钟', '', False), ('30 分钟', '多学一点', False)]
rows = ''
for label, note, on in opts:
    if on:
        rows += f'''<div class="row" style="align-items:center;gap:1.4rem;padding:1.15rem 1.3rem;border-radius:1.4rem;background:#FFF3E6;border:.12rem solid #F7D3B8">
  <span style="width:2.8rem;height:2.8rem;border-radius:99rem;background:#FF7A3C;display:flex;align-items:center;justify-content:center;color:#fff;flex:none"><svg style="width:1.7rem;height:1.7rem" viewBox="0 0 24 24"><use href="#i-check"/></svg></span>
  <span style="font-size:1.7rem;font-weight:800;color:#B4551B;flex:1">{label}</span>
  <span class="micro" style="color:#C2611F">{note}</span>
</div>'''
    else:
        rows += f'''<div class="row" style="align-items:center;gap:1.4rem;padding:1.15rem 1.3rem;border-radius:1.4rem">
  <span style="width:2.8rem;height:2.8rem;border-radius:99rem;border:.16rem solid #E6DACC;background:#fff;flex:none"></span>
  <span style="font-size:1.7rem;color:#4A3428;font-weight:600;flex:1">{label}</span>
  <span class="micro">{note}</span>
</div>'''
layer = f'''<div class="card dlg" style="width:52rem;padding:2.2rem 2.4rem 2.4rem;display:flex;flex-direction:column;gap:.6rem">
  <div class="sect" style="font-size:2.4rem">每天学习时长</div>
  <div class="small" style="margin-bottom:.8rem">改完立刻生效，今天的目标就按新的算</div>
  <div class="col" style="gap:.5rem">{rows}</div>
  <div class="btn" style="height:6.4rem;font-size:2rem;margin-top:1.4rem">知道了</div>
</div>'''
popup('t15-sheet-option', 'v15-tablet 单选设置', layer, 't15-settings')


# ---------- 退出确认 ----------
layer = f'''<div class="card dlg" style="width:40rem;padding:2.4rem 2.4rem 2.2rem;display:flex;flex-direction:column;align-items:center;gap:.9rem;text-align:center">
  <span style="width:6.4rem;height:6.4rem;border-radius:99rem;background:#FFF3E6;border:.12rem solid #F7D3B8;display:flex;align-items:center;justify-content:center;color:#E0631F"><svg class="ic34"><use href="#g-clock"/></svg></span>
  <div style="font-size:2.4rem;font-weight:800;color:#4A3428">还没学完，要走吗？</div>
  <div class="small" style="line-height:1.6">这一组 7 个词，你已经学了 3 个。<br>学过的都记着，下次接着来。</div>
  <div class="row" style="gap:1.2rem;width:100%;margin-top:1.2rem">
    <div class="btn2" style="flex:1;height:6.4rem;font-size:2rem">接着学</div>
    <div class="btn" style="flex:1;height:6.4rem;font-size:2rem">退出</div>
  </div>
</div>'''
popup('t15-dialog-exit', 'v15-tablet 退出确认', layer, 't15-learn-b')


# ---------- 新徽章 ----------
layer = f'''<div class="card dlg" style="width:44rem;padding:2.6rem 2.4rem 2.2rem;display:flex;flex-direction:column;align-items:center;gap:.7rem;text-align:center">
  <div class="small" style="color:#E0631F;font-weight:800;letter-spacing:.2rem">新徽章</div>
  <div style="width:12rem;height:12rem;border-radius:99rem;background:linear-gradient(180deg,#FFB37C,#FF7A3C);box-shadow:0 .8rem 0 #E0631F,0 1.4rem 2.4rem rgba(224,99,31,.28);display:flex;align-items:center;justify-content:center;color:#fff;margin:.6rem 0"><svg style="width:6rem;height:6rem"><use href="#g-badge"/></svg></div>
  <div style="font-size:2.6rem;font-weight:800;color:#4A3428">连续打卡 7 天</div>
  <div class="small" style="line-height:1.6">连着 7 天都来学，今天达成。<br>点亮的徽章会一直留着。</div>
  <div style="width:100%;height:1rem;border-radius:99rem;background:#F6E3D4;overflow:hidden;margin-top:.6rem"><div style="width:29%;height:100%;border-radius:99rem;background:linear-gradient(90deg,#FF9558,#FF7A3C)"></div></div>
  <div class="btn" style="width:100%;height:6.4rem;font-size:2rem;margin-top:1.2rem">收下</div>
</div>'''
popup('t15-dialog-badge', 'v15-tablet 新徽章', layer, 't15-report')


# ---------- 选词本（贴底，交互同竖屏） ----------
rows = f'''<div class="row" style="align-items:center;gap:1.6rem;height:7.4rem;border-bottom:.12rem solid #F4E6D9">
  <span style="width:4.6rem;height:4.6rem;flex:none;border-radius:1.2rem;background:#EAF3FF;border:.12rem solid #CFE2F8;display:flex;align-items:center;justify-content:center;color:#2F6FB5"><svg class="ic26"><use href="#g-fav"/></svg></span>
  <div class="col" style="flex:1;gap:.15rem"><div style="font-size:1.7rem;font-weight:800;color:#4A3428">我的收藏</div><div class="micro">1 个词</div></div>
</div>
<div class="row" style="align-items:center;gap:1.6rem;height:7.4rem;border-bottom:.12rem solid #F4E6D9">
  <span style="width:4.6rem;height:4.6rem;flex:none;border-radius:1.2rem;background:#FFEFE0;border:.12rem solid #F7D3B8;display:flex;align-items:center;justify-content:center;color:#E0631F"><svg class="ic26"><use href="#i-book"/></svg></span>
  <div class="col" style="flex:1;gap:.15rem"><div style="font-size:1.7rem;font-weight:800;color:#4A3428">小升初衔接词 800</div><div class="micro">800 个词 · 当前在用</div></div>
  <svg class="ic22" style="color:#E0631F"><use href="#i-check"/></svg>
</div>
<div class="row" style="align-items:center;gap:1.6rem;height:7.4rem;border-bottom:.12rem solid #F4E6D9">
  <span style="width:4.6rem;height:4.6rem;flex:none;border-radius:1.2rem;background:#F4F0EA;border:.12rem solid #E6DACC;display:flex;align-items:center;justify-content:center;color:#8A6A55"><svg class="ic26"><use href="#i-book"/></svg></span>
  <div class="col" style="flex:1;gap:.15rem"><div style="font-size:1.7rem;font-weight:800;color:#4A3428">2026 蝶变小学词汇</div><div class="micro">1630 个词</div></div>
</div>'''
layer = f'''<div class="sheet">
  <div style="width:112rem;margin:0 auto;padding:2rem 0 2.6rem">
    <div class="row" style="align-items:center">
      <div style="font-size:2.2rem;font-weight:800;color:#4A3428">选一本词本</div>
      <div style="flex:1"></div>
      <div class="iconbtn"><svg class="ic22"><use href="#i-x"/></svg></div>
    </div>
    <div class="searchbar" style="height:5.4rem;border-radius:1.8rem;margin-top:1.2rem"><svg class="ic26" style="color:#B49B87"><use href="#g-search"/></svg><span style="font-size:1.5rem">搜词本名</span></div>
    <div class="col" style="margin-top:.6rem">{rows}</div>
    <div class="row" style="gap:1rem;margin-top:1.6rem">
      <div class="btn2" style="flex:1;height:6.4rem;font-size:2rem">管理我的词本</div>
      <div class="btn2" style="flex:1;height:6.4rem;font-size:2rem;color:#E0631F">关闭</div>
    </div>
  </div>
</div>'''
popup('t15-sheet-book', 'v15-tablet 选词本', layer, 't15-books')

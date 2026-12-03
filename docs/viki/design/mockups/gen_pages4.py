# -*- coding: utf-8 -*-
from gen_lib import page

def topbar(progress, idx, tag, tagstyle, hint, starred=True):
    stamp = ('<svg style="width:2.4rem;height:2.4rem;color:#FF8A3D"><use href="#i-star"/></svg>' if starred
             else '<svg style="width:2.4rem;height:2.4rem;color:#C9B4A2"><use href="#i-star"/></svg>')
    fill = ('background:#FFEFE0;border-color:#F7D3B8;color:#A8741F' if tagstyle == 'yellow'
            else '')
    return f'''<div class="pad" style="padding-top:.6rem">
<div class="row" style="align-items:center;gap:1.4rem">
  <div class="iconbtn" style="width:5rem;height:5rem"><svg style="width:2.6rem;height:2.6rem"><use href="#i-x"/></svg></div>
  <div style="flex:1;height:1.2rem;border-radius:99rem;background:#F8DCC6;overflow:hidden"><div style="width:{progress}%;height:100%;border-radius:99rem;background:linear-gradient(90deg,#FF9558,#FF7A3C)"></div></div>
  <div style="font-size:1.6rem;font-weight:800;color:#8A6A55;white-space:nowrap">{idx}</div>
</div>
<div class="row" style="align-items:center;gap:.9rem;margin-top:1.4rem">
  <div class="tag" style="{fill}">{tag}</div>
  <div style="font-size:1.3rem;color:#A08573">{hint}</div>
  <div style="flex:1"></div>
  <div class="iconbtn" style="width:4.6rem;height:4.6rem">{stamp}</div>
</div></div>'''

# ---------------- 13. 听音辨义 ----------------
opts = ["对…做出抉择，决定，下决心", "非常棒的；不可思议的", "投票，表决", "饼干"]
orow = ''
for i, o in enumerate(opts):
    orow += f'''<div class="card" style="flex:1;display:flex;align-items:center;gap:1.2rem;padding:0 1.5rem;border-radius:2rem">
<span style="width:3.4rem;height:3.4rem;flex:none;border-radius:99rem;background:#F6EFE7;display:flex;align-items:center;justify-content:center;font-size:1.5rem;font-weight:800;color:#B49B87">{i+1}</span>
<div style="font-size:1.9rem;font-weight:700;color:#4A3428;line-height:1.3">{o}</div></div>'''

body = topbar(28, '2 / 7', '复习', 'yellow', '先听，再选意思') + f'''
<div class="pad" style="margin-top:1.2rem;flex:1;display:flex;flex-direction:column;gap:1rem;min-height:0">
  <div class="card" style="border-radius:3.2rem;padding:2.6rem 2rem 2.2rem;display:flex;flex-direction:column;align-items:center">
    <div style="font-size:1.35rem;color:#A08573">听一听，选出它的意思</div>
    <div style="width:9.6rem;height:9.6rem;border-radius:99rem;margin-top:1.6rem;background:linear-gradient(180deg,#FF9558,#FF7A3C);box-shadow:0 .6rem 0 #E0631F,0 1.2rem 2rem rgba(224,99,31,.22);display:flex;align-items:center;justify-content:center;color:#fff"><svg style="width:4.8rem;height:4.8rem"><use href="#g-speaker"/></svg></div>
    <div style="font-size:1.3rem;color:#B49B87;margin-top:1.6rem">点喇叭再听一遍，听完再选</div>
  </div>
  <div style="flex:1;display:flex;flex-direction:column;gap:1rem;min-height:0">{orow}</div>
</div>
<div class="pad" style="padding:1.4rem 2rem 2.2rem">
  <div class="btn2" style="height:7.4rem;font-size:2.1rem">再听一遍</div>
</div>'''
page("v15-learn-listen", "学习-听音辨义", body, active=None)

# ---------------- 14. 音节拼词 ----------------
syll = ["ence", "ri", "ex", "pe"]
blocks = ''
for s in syll:
    blocks += f'''<span style="height:4.8rem;display:flex;align-items:center;padding:0 1.5rem;border-radius:1.2rem;background:#FFF0DB;border:.14rem solid #F6DCB4;box-shadow:0 .4rem 0 #F0DBBE;font-size:2.1rem;font-weight:700;color:#8A5C13">{s}</span>'''

slots = ''
for i, s in enumerate(["ex", "", "", ""]):
    if s:
        slots += f'''<span style="width:7.4rem;height:5.8rem;border-radius:1.2rem;background:#FFF0DB;border:.14rem solid #F6DCB4;display:flex;align-items:center;justify-content:center;font-size:2.1rem;font-weight:700;color:#8A5C13">{s}</span>'''
    else:
        slots += '''<span style="width:7.4rem;height:5.8rem;border-radius:1.2rem;border:.2rem dashed #D9C4B2;background:#FFFDF8"></span>'''

body = topbar(14, '1 / 7', '新词', '', '先看一遍卡，再检查') + f'''
<div class="pad" style="margin-top:1.2rem;flex:1;display:flex">
  <div class="card" style="flex:1;border-radius:3.2rem;padding:3rem 2.6rem 2.6rem;display:flex;flex-direction:column;align-items:center">
    <div style="flex:1;display:flex;flex-direction:column;align-items:center;justify-content:center;width:100%">
    <div style="font-size:1.4rem;color:#A08573">把音节排成单词</div>
    <div style="font-size:2.4rem;font-weight:800;color:#4A3428;margin-top:1.6rem;text-align:center;line-height:1.35">（一次）经历，感受，体验</div>
    <div style="font-size:1.4rem;color:#B49B87;margin-top:.6rem">n. 可数</div>
    <div class="row" style="gap:1rem;margin-top:3rem">{slots}</div>
    <div style="font-size:1.2rem;color:#C9B4A2;margin-top:1.1rem">4 个音节 · 放错了再点一次可以退回来</div>
    <div style="width:100%;height:0;border-top:.18rem dashed #EFDCC8;margin:3.4rem 0 2.6rem"></div>
    <div style="font-size:1.25rem;color:#B49B87">点下面的音节，按顺序放进去</div>
    <div class="row" style="gap:1rem;margin-top:1.8rem;flex-wrap:wrap;justify-content:center">{blocks}</div>
    <div class="row" style="align-items:center;gap:1rem;margin-top:2.6rem">
      <span style="width:5.6rem;height:5.6rem;border-radius:99rem;background:#FFF0DB;border:.16rem solid #F6DCB4;box-shadow:0 .4rem 0 #F0DBBE;display:flex;align-items:center;justify-content:center;color:#A8741F"><svg style="width:2.8rem;height:2.8rem"><use href="#g-speaker"/></svg></span>
      <span style="font-size:1.35rem;font-weight:800;color:#A8741F">听一听整个词</span>
    </div>
    </div>
    <div style="font-size:1.25rem;color:#C9B4A2;margin-bottom:.8rem">拼好点下面「检查」</div>
  </div>
</div>
<div class="pad" style="padding:1.4rem 2rem 2.2rem"><div class="row" style="gap:1rem">
  <div class="btn2" style="flex:1;height:7.4rem;font-size:1.9rem">清空</div>
  <div class="btn" style="flex:2;height:7.4rem;font-size:2.4rem;letter-spacing:.06rem">检查</div>
</div></div>'''
page("v15-learn-syllable", "学习-音节拼词", body, active=None)
print('part4 done')

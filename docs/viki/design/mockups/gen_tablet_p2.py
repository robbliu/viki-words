# -*- coding: utf-8 -*-
from gen_tablet import *

SPK = '<svg class="ic26"><use href="#g-speaker"/></svg>'


def learnbar(idx='1 / 7', tag='新词', tagcls='background:#EAF7EA;border:.12rem solid #CFE7C8;color:#3F8F4C',
             hint='先看一遍卡，再检查', pct=14, starred=False):
    return f'''<div class="row" style="align-items:center;gap:1.6rem;height:5.4rem;flex:none">
  <div class="iconbtn" style="width:4.6rem;height:4.6rem"><svg class="ic24" style="width:2.4rem;height:2.4rem"><use href="#i-x"/></svg></div>
  <div style="width:20rem;height:1rem;border-radius:99rem;background:#F6E3D4;overflow:hidden"><div style="width:{pct}%;height:100%;border-radius:99rem;background:linear-gradient(90deg,#FF9558,#FF7A3C)"></div></div>
  <span style="font-size:1.55rem;font-weight:800;color:#4A3428">{idx}</span>
  <span style="height:3rem;padding:0 1.1rem;border-radius:99rem;{tagcls};font-size:1.2rem;font-weight:800;display:flex;align-items:center">{tag}</span>
  <div style="flex:1"></div>
  <span class="small">{hint}</span>
  <div class="iconbtn" style="width:4.4rem;height:4.4rem;{'color:#E8A83C;' if starred else ''}"><svg class="ic26"><use href="#i-star"/></svg></div>
</div>'''


def side_progress(done=1, total=7, rest='12'):
    return f'''<div class="card" style="padding:1.7rem 1.9rem;display:flex;flex-direction:column;gap:1rem;flex:none">
  <div class="row" style="justify-content:space-between;align-items:baseline"><div class="sect">这一组</div><div class="small">{done} / {total}</div></div>
  <div style="height:1rem;border-radius:99rem;background:#F6E3D4;overflow:hidden"><div style="width:{int(done/total*100)}%;height:100%;border-radius:99rem;background:linear-gradient(90deg,#FF9558,#FF7A3C)"></div></div>
  <div class="row" style="justify-content:space-between"><span class="small">还剩 {total-done} 张</span><span class="small">今天还剩 {rest} 分钟</span></div>
</div>'''


# ---------------- 学习页 · 正面 ----------------
def learn_a():
    body = f'''
<div class="col" style="flex:1;gap:1.6rem;min-height:0">
  {learnbar(starred=True)}
  <div class="row" style="gap:2rem;flex:1;min-height:0">
    <div class="card" style="flex:1.5;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:1.5rem;padding:3rem">
      <div style="font-size:7rem;font-weight:800;color:#4A3428;letter-spacing:-.2rem;line-height:1">experience</div>
      <div style="font-size:1.7rem;color:#B49B87">英 /ɪkˈspɪəriəns/</div>
      <div class="row" style="gap:1rem;margin-top:.6rem">
        <span style="padding:.9rem 1.5rem;border-radius:1.4rem;background:#FFF3E6;border:.14rem dashed #F7D3B8;font-size:2.4rem;font-weight:800;color:#C2611F">ex</span>
        <span style="padding:.9rem 1.5rem;border-radius:1.4rem;background:#FFF3E6;border:.14rem dashed #F7D3B8;font-size:2.4rem;font-weight:800;color:#C2611F">pe</span>
        <span style="padding:.9rem 1.5rem;border-radius:1.4rem;background:#FFF3E6;border:.14rem dashed #F7D3B8;font-size:2.4rem;font-weight:800;color:#C2611F">ri</span>
        <span style="padding:.9rem 1.5rem;border-radius:1.4rem;background:#FFF3E6;border:.14rem dashed #F7D3B8;font-size:2.4rem;font-weight:800;color:#C2611F">ence</span>
      </div>
      <div class="btn2" style="height:5.4rem;padding:0 2.4rem;font-size:1.7rem;gap:.9rem;margin-top:1rem">{SPK}听一听</div>
    </div>
    <div class="colR" style="flex:1;gap:1.4rem">
      {side_progress()}
      <div class="card" style="flex:1;background:#FFF3E6;border-color:#F9E0C8;padding:1.9rem 2rem;display:flex;flex-direction:column;gap:.9rem">
        <div class="row" style="align-items:center;gap:.8rem;color:#E0631F"><svg class="ic26"><use href="#g-leaf"/></svg><span style="font-size:1.55rem;font-weight:800;color:#B4551B">新词怎么记</span></div>
        <div class="col" style="flex:1;justify-content:center;align-items:center;gap:1.6rem">
          <div style="font-size:2.2rem;font-weight:800;color:#8A6A55;line-height:1.7;text-align:center">先自己想一下意思，再翻面</div>
          <div class="row" style="gap:.6rem;align-items:center;justify-content:center;flex-wrap:wrap">
            <span style="height:3rem;padding:0 1.1rem;border-radius:99rem;background:#fff;border:.12rem solid #F7D3B8;font-size:1.2rem;color:#B4551B;font-weight:700;display:flex;align-items:center">4 个音节</span>
            <span style="height:3rem;padding:0 1.1rem;border-radius:99rem;background:#fff;border:.12rem solid #F7D3B8;font-size:1.2rem;color:#B4551B;font-weight:700;display:flex;align-items:center">名词 / 动词</span>
            <span style="height:3rem;padding:0 1.1rem;border-radius:99rem;background:#fff;border:.12rem solid #F7D3B8;font-size:1.2rem;color:#B4551B;font-weight:700;display:flex;align-items:center">重音在第 2 音节</span>
          </div>
        </div>
      </div>
      <div class="btn" style="height:7.2rem;font-size:2.3rem;flex:none">看释义</div>
    </div>
  </div>
</div>'''
    page('t15-learn-a', 'v15-tablet 学习-正面', body, immersive=True)


# ---------------- 学习页 · 背面 ----------------
def learn_b():
    ex = [('It was a wonderful <b style="color:#C2611F">experience</b> for the kids.', '对孩子们来说，这是一次很棒的经历。'),
          ('She has years of <b style="color:#C2611F">experience</b> in teaching.', '她有好几年的教学经验。'),
          ('We learned a lot from this <b style="color:#C2611F">experience</b>.', '我们从这次经历中学到了很多。')]
    exs = ''
    for en, cn in ex:
        exs += f'''<div style="padding:1.1rem 0;border-bottom:.12rem solid #F7E3D2">
  <div class="row" style="align-items:flex-start;gap:1.2rem">
    <div class="col" style="flex:1;gap:.35rem">
      <div style="font-size:1.75rem;color:#4A3428;line-height:1.45;font-weight:600">{en}</div>
      <div class="small" style="color:#9A8676">{cn}</div>
    </div>
    <div class="iconbtn" style="width:3.8rem;height:3.8rem;color:#E0631F;border-color:#F7D3B8">{SPK}</div>
  </div>
</div>'''
    body = f'''
<div class="col" style="flex:1;gap:1.6rem;min-height:0">
  {learnbar(starred=True)}
  <div class="row" style="gap:2rem;flex:1;min-height:0">
    <div class="card" style="flex:1.05;position:relative;padding:3rem;display:flex;flex-direction:column;gap:1.6rem">
      <div class="iconbtn" style="position:absolute;top:2.4rem;right:2.4rem;width:5rem;height:5rem;color:#E0631F;border-color:#F7D3B8"><svg class="ic30"><use href="#g-speaker"/></svg></div>
      <div class="col" style="gap:.6rem">
        <div style="font-size:5.6rem;font-weight:800;color:#4A3428;letter-spacing:-.16rem;line-height:1.05">experience</div>
        <div style="font-size:1.7rem;color:#B49B87">英 /ɪkˈspɪəriəns/</div>
      </div>
      <div style="height:.12rem;background:#F4E6D9"></div>
      <div class="col" style="gap:1.5rem">
        <div class="row" style="gap:1.2rem;align-items:flex-start">
          <span style="height:3rem;padding:0 1rem;border-radius:.8rem;background:#FFF3E6;border:.12rem solid #F7D3B8;color:#C2611F;font-size:1.35rem;font-weight:800;display:flex;align-items:center;flex:none">n.</span>
          <span style="font-size:2.1rem;color:#4A3428;line-height:1.45">（一次）经历，感受，体验</span>
        </div>
        <div class="row" style="gap:1.2rem;align-items:flex-start">
          <span style="height:3rem;padding:0 1rem;border-radius:.8rem;background:#FFF3E6;border:.12rem solid #F7D3B8;color:#C2611F;font-size:1.35rem;font-weight:800;display:flex;align-items:center;flex:none">v.</span>
          <span style="font-size:2.1rem;color:#4A3428;line-height:1.45">经历，体验；感受</span>
        </div>
      </div>
      <div class="row" style="gap:.8rem">
        <span style="padding:.6rem 1.1rem;border-radius:1.1rem;background:#FFF3E6;border:.12rem solid #F7D3B8;font-size:1.9rem;font-weight:800;color:#C2611F">ex</span>
        <span style="padding:.6rem 1.1rem;border-radius:1.1rem;background:#FFF3E6;border:.12rem solid #F7D3B8;font-size:1.9rem;font-weight:800;color:#C2611F">pe</span>
        <span style="padding:.6rem 1.1rem;border-radius:1.1rem;background:#FFF3E6;border:.12rem solid #F7D3B8;font-size:1.9rem;font-weight:800;color:#C2611F">ri</span>
        <span style="padding:.6rem 1.1rem;border-radius:1.1rem;background:#FFF3E6;border:.12rem solid #F7D3B8;font-size:1.9rem;font-weight:800;color:#C2611F">ence</span>
      </div>
      <div style="height:.12rem;background:#F4E6D9"></div>
      <div class="col" style="gap:.55rem">
        <div class="row" style="gap:.8rem"><span class="micro" style="width:5.4rem;flex:none">词形</span><span class="small">复数 experiences · 过去式 experienced</span></div>
        <div class="row" style="gap:.8rem"><span class="micro" style="width:5.4rem;flex:none">常搭配</span><span class="small">experience in … · work experience</span></div>
        <div class="row" style="gap:.8rem"><span class="micro" style="width:5.4rem;flex:none">易混</span><span class="small">experiment 实验 · expensive 昂贵的</span></div>
      </div>
      <div style="flex:1"></div>
      <div class="micro" style="line-height:1.55">来源 小升初衔接词 800 · 第 12 个</div>
    </div>

    <div class="card" style="flex:1.35;padding:2rem 2.2rem;display:flex;flex-direction:column;min-height:0">
      <div class="row" style="justify-content:space-between;align-items:baseline;flex:none">
        <div class="sect">例句</div>
        <div class="small">3 条 · 上下滑动</div>
      </div>
      <div class="small" style="margin-top:.3rem;flex:none">点小喇叭读整句</div>
      <div class="col" style="flex:1;min-height:0;overflow:hidden;margin-top:.6rem">{exs}</div>
    </div>
  </div>
  <div class="row" style="align-items:center;justify-content:flex-end;gap:2rem;flex:none">
    <span class="small">记住了就点下面按钮，进下一张</span>
    <div class="btn" style="width:34rem;height:7.2rem;font-size:2.3rem">记住了，下一个</div>
  </div>
</div>'''
    page('t15-learn-b', 'v15-tablet 学习-背面', body, immersive=True)


# ---------------- 学习页 · 选择题 ----------------
def learn_c():
    opts = [('1', '对…做出抉择，决定，下决心；选定', True), ('2', '非常棒的；不可思议的', False),
            ('3', '投票，表决', False), ('4', '饼干', False)]
    g = ''
    for n, t, ok in opts:
        if ok:
            g += f'''<div class="card" style="padding:1.5rem 1.7rem;display:flex;align-items:center;gap:1.4rem;border-color:#CFE7C8;background:#EAF7EA;box-shadow:0 .4rem 0 #CFE7C8">
  <span style="width:3.4rem;height:3.4rem;border-radius:99rem;background:#3F8F4C;color:#fff;font-size:1.5rem;font-weight:800;display:flex;align-items:center;justify-content:center;flex:none">{n}</span>
  <span style="font-size:1.75rem;color:#357A40;font-weight:700;line-height:1.4">{t}</span>
  <div style="flex:1"></div>
  <span style="color:#3F8F4C;flex:none"><svg class="ic26"><use href="#i-check"/></svg></span>
</div>'''
        else:
            g += f'''<div class="card" style="padding:1.5rem 1.7rem;display:flex;align-items:center;gap:1.4rem">
  <span style="width:3.4rem;height:3.4rem;border-radius:99rem;background:#FFF3E6;border:.12rem solid #F7D3B8;color:#B4551B;font-size:1.5rem;font-weight:800;display:flex;align-items:center;justify-content:center;flex:none">{n}</span>
  <span style="font-size:1.75rem;color:#4A3428;line-height:1.4">{t}</span>
</div>'''
    body = f'''
<div class="col" style="flex:1;gap:1.6rem;min-height:0">
  {learnbar(starred=True)}
  <div class="row" style="gap:2rem;flex:1;min-height:0">
    <div class="card" style="flex:1.6;padding:2.6rem 3rem;display:flex;flex-direction:column;gap:1.4rem">
      <div class="small">选出正确的中文意思</div>
      <div class="row" style="align-items:baseline;gap:1.2rem">
        <span style="font-size:4.4rem;font-weight:800;color:#4A3428;letter-spacing:-.12rem">decide</span>
        <span style="font-size:1.6rem;color:#B49B87">/dɪˈsaɪd/</span>
      </div>
      <div style="display:grid;grid-template-columns:1fr 1fr;grid-template-rows:repeat(2,9.6rem);gap:1.4rem;margin-top:1rem;flex:1;align-content:center">{{G}}</div>
    </div>

    <div class="colR" style="flex:1;gap:1.4rem">
      <div class="card" style="flex:none;background:#EAF7EA;border-color:#CFE7C8;padding:1.8rem 2rem;display:flex;align-items:center;gap:1.4rem">
        <span style="width:4.6rem;height:4.6rem;border-radius:99rem;background:#fff;border:.12rem solid #CFE7C8;display:flex;align-items:center;justify-content:center;color:#3F8F4C;flex:none"><svg class="ic26" viewBox="0 0 24 24"><use href="#i-check"/></svg></span>
        <div class="col" style="gap:.2rem"><div style="font-size:1.9rem;font-weight:800;color:#357A40">答对啦</div><div class="micro" style="color:#5C8060">这是第 1 次答对</div></div>
      </div>
      {side_progress()}
      <div class="card" style="flex:1;padding:1.9rem 2rem;display:flex;flex-direction:column;gap:.8rem">
        <div class="sect">这个词</div>
        <div class="small" style="line-height:1.7">decide 常跟 to do 一起用：decide to go。选错的话，它会进错题本，之后还会再考。</div>
        <div style="height:.12rem;background:#F4E6D9;margin:.2rem 0"></div>
        <div class="col" style="gap:.45rem">
          <div class="micro" style="color:#9A8676">例句</div>
          <div class="small" style="line-height:1.5">We decided to walk home. 我们决定走回家。</div>
          <div class="small" style="line-height:1.5">She can't decide yet. 她还定不下来。</div>
        </div>
        <div style="flex:1"></div>
        <div class="row" style="gap:.6rem;flex-wrap:wrap">
          <span style="height:2.8rem;padding:0 1rem;border-radius:99rem;background:#FFF3E6;border:.12rem solid #F7D3B8;font-size:1.15rem;font-weight:700;color:#B4551B;display:flex;align-items:center">例句 2 条</span>
          <span style="height:2.8rem;padding:0 1rem;border-radius:99rem;background:#FFF3E6;border:.12rem solid #F7D3B8;font-size:1.15rem;font-weight:700;color:#B4551B;display:flex;align-items:center">下次复习 12/6</span>
        </div>
      </div>
      <div class="btn" style="height:7.2rem;font-size:2.3rem;flex:none">下一题</div>
    </div>
  </div>
</div>'''.replace('{G}', g)
    page('t15-learn-c', 'v15-tablet 学习-选择题', body, immersive=True)


# ---------------- 学习页 · 听音辨义 ----------------
def learn_listen():
    opts = [('1', '对…做出抉择，决定，下决心'), ('2', '非常棒的；不可思议的'),
            ('3', '投票，表决'), ('4', '饼干')]
    g = ''
    for n, t in opts:
        g += f'''<div class="card" style="padding:1.35rem 1.7rem;display:flex;align-items:center;gap:1.4rem">
  <span style="width:3.2rem;height:3.2rem;border-radius:99rem;background:#FFF3E6;border:.12rem solid #F7D3B8;color:#B4551B;font-size:1.45rem;font-weight:800;display:flex;align-items:center;justify-content:center;flex:none">{n}</span>
  <span style="font-size:1.7rem;color:#4A3428;line-height:1.4">{t}</span>
</div>'''
    body = f'''
<div class="col" style="flex:1;gap:1.6rem;min-height:0">
  {learnbar(idx='2 / 7', tag='复习', tagcls='background:#FFF0DB;border:.12rem solid #F6DCB4;color:#A8741F', hint='先听，再选意思', pct=28)}
  <div class="row" style="gap:2rem;flex:1;min-height:0">
    <div class="card" style="flex:1.25;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:1.8rem;padding:3rem">
      <div style="font-size:2rem;font-weight:800;color:#4A3428">听一听，选出它的意思</div>
      <div style="width:16rem;height:16rem;border-radius:99rem;background:linear-gradient(180deg,#FF9558,#FF7A3C);box-shadow:0 1rem 0 #E0631F,0 1.6rem 2.4rem rgba(224,99,31,.28);display:flex;align-items:center;justify-content:center;color:#fff">
        <svg style="width:7rem;height:7rem"><use href="#g-speaker"/></svg>
      </div>
      <div class="small">点喇叭再听一遍，听完再选</div>
      <div class="btn2" style="height:5.4rem;padding:0 2.4rem;font-size:1.7rem;gap:.9rem;margin-top:.6rem">{SPK}再听一遍</div>
    </div>

    <div class="colR" style="flex:1;gap:1.2rem">
      <div style="display:grid;grid-template-rows:repeat(4,11.2rem);gap:1.3rem;flex:1;min-height:0;align-content:center">{g}</div>
      {side_progress(done=2, rest='11')}
    </div>
  </div>
</div>'''
    page('t15-learn-listen', 'v15-tablet 学习-听音辨义', body, immersive=True)


# ---------------- 学习页 · 音节拼词 ----------------
def learn_syllable():
    slots = ''.join(f'''<div style="width:9.4rem;height:8.4rem;border-radius:1.6rem;border:.16rem dashed #F7D3B8;background:#FFF8EC;display:flex;align-items:center;justify-content:center;font-size:2.6rem;font-weight:800;color:#4A3428">{s}</div>'''
                    for s in ['ex', '', '', ''])
    pool = ''.join(f'''<div class="card" style="height:6.4rem;padding:0 1.9rem;display:flex;align-items:center;justify-content:center;font-size:2.2rem;font-weight:800;color:#4A3428;box-shadow:0 .35rem 0 #F7E3D2">{s}</div>'''
                   for s in ['ence', 'ri', 'ex', 'pe'])
    body = f'''
<div class="col" style="flex:1;gap:1.6rem;min-height:0">
  {learnbar(starred=True)}
  <div class="row" style="gap:2rem;flex:1;min-height:0">
    <div class="card" style="flex:1.5;padding:2.6rem 3rem;display:flex;flex-direction:column;gap:1.2rem">
      <div class="small">把音节排成单词</div>
      <div class="row" style="align-items:baseline;gap:1rem">
        <span style="font-size:2.1rem;color:#4A3428">（一次）经历，感受，体验</span>
        <span class="micro">n. 可数</span>
      </div>
      <div style="flex:1"></div>
      <div class="col" style="gap:1rem">
        <div class="row" style="gap:1.2rem">{slots}</div>
        <div class="row" style="justify-content:space-between;align-items:center">
          <span class="micro">4 个音节 · 放错了再点一次可以退回来</span>
          <span style="font-size:1.3rem;color:#B49B87">点下面的音节，按顺序放进去</span>
        </div>
        <div style="height:.12rem;background:#F4E6D9;margin:.4rem 0"></div>
        <div class="row" style="gap:1.2rem">{pool}</div>
        <div class="row" style="gap:1.2rem;margin-top:.4rem">
          <div class="btn2" style="height:5.4rem;padding:0 2.2rem;font-size:1.7rem;gap:.9rem">{SPK}听一听整个词</div>
          <div style="flex:1"></div>
          <div class="pill" style="height:4.4rem"><span style="color:#E0631F;font-weight:800">1</span> / 4 已放</div>
        </div>
      </div>
      <div style="flex:1"></div>
      <div class="micro">拼好点下面「检查」</div>
    </div>

    <div class="colR" style="flex:1;gap:1.4rem">
      <div class="card" style="flex:none;background:#FFF3E6;border-color:#F9E0C8;padding:1.8rem 2rem;display:flex;flex-direction:column;gap:.8rem">
        <div class="row" style="align-items:center;gap:.8rem;color:#E0631F"><svg class="ic26"><use href="#g-syllable"/></svg><span style="font-size:1.55rem;font-weight:800;color:#B4551B">按读音拆</span></div>
        <div class="small" style="line-height:1.7;color:#8A6A55">先听一遍整个词，按听到的拍子一个个点。放错了点那个音节就能退回去。</div>
      </div>
      {side_progress()}
      <div style="flex:1"></div>
    </div>
  </div>
  <div class="row" style="gap:1.4rem;align-items:center;justify-content:flex-end;flex:none">
    <div class="btn2" style="width:22rem;height:7.2rem;font-size:2.1rem">清空</div>
    <div class="btn" style="width:40rem;height:7.2rem;font-size:2.3rem">检查</div>
  </div>
</div>'''
    page('t15-learn-syllable', 'v15-tablet 学习-音节拼词', body, immersive=True)


# ---------------- 报告 ----------------
def report():
    bars = [('一', 12, 62), ('二', 20, 100), ('三', 8, 40), ('四', 18, 90), ('五', 16, 80), ('六', 0, 0), ('日', 0, 0)]
    bs = ''
    for d, v, h in bars:
        today = (d == '四')
        col = '#FF8A50' if today else ('#FFDCC4' if v else '#EFE2D4')
        bd = 'border:.1rem solid #E0631F;box-shadow:0 .3rem 0 #E0631F' if today else ('border:.1rem solid #F8CBAE' if v else '')
        bs += f'''<div class="col" style="align-items:center;flex:1;gap:.5rem;height:100%;justify-content:flex-end">
  <span style="font-size:1.25rem;color:{'#E0631F' if today else '#9A8676'};font-weight:800">{v or ''}</span>
  <div style="width:3.6rem;height:{max(h,4)*0.9}%;border-radius:1rem;background:{col};{bd}"></div>
  <span style="font-size:1.3rem;color:{'#E0631F' if today else '#9A8676'};font-weight:{800 if today else 400}">{d}</span>
</div>'''
    L = f'''
<div class="row" style="justify-content:space-between;align-items:flex-end">
  <div class="col" style="gap:.5rem"><div class="h1">学习记录</div><div class="sub">可看最近 14 天（含今天）</div></div>
  <div class="pill" style="gap:.9rem"><span>今天 · 12月4日</span><svg class="ic20" style="width:1.8rem;height:1.8rem"><use href="#i-chev"/></svg></div>
</div>

<div class="card" style="margin-top:1.8rem;padding:2.2rem 2.4rem;display:flex;align-items:center;gap:3rem;flex:none">
  <div style="position:relative;width:17rem;height:17rem;flex:none">
    <div style="position:absolute;inset:0;border-radius:50%;background:conic-gradient(#FF7A3C 0 86%,#FAD9C2 86% 100%)"></div>
    <div style="position:absolute;inset:1.6rem;border-radius:50%;background:#fff"></div>
    <div style="position:absolute;inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center;line-height:1.1">
      <span style="font-size:4.4rem;font-weight:800;color:#4A3428;letter-spacing:-.1rem">86<span style="font-size:1.8rem">%</span></span>
      <span class="micro" style="margin-top:.3rem">正确率</span>
    </div>
  </div>
  <div class="col" style="flex:1;gap:1.2rem">
    <div class="row" style="justify-content:space-between;align-items:baseline"><span class="small">学习时长</span><span style="font-size:2rem;font-weight:800;color:#4A3428">18 <span class="small">分钟</span></span></div>
    <div class="row" style="justify-content:space-between;align-items:baseline"><span class="small">新学单词</span><span style="font-size:2rem;font-weight:800;color:#357A40">12 <span class="small" style="color:#5C8060">个</span></span></div>
    <div class="row" style="justify-content:space-between;align-items:baseline"><span class="small">复习单词</span><span style="font-size:2rem;font-weight:800;color:#A8741F">26 <span class="small" style="color:#8A6A2A">个</span></span></div>
    <div style="display:grid;grid-template-columns:repeat(4,1fr);gap:.6rem;border-top:.12rem solid #F4E6D9;padding-top:.9rem;margin-top:.2rem">
      <div class="col" style="gap:.2rem"><span class="micro">学了 5 组</span><span style="font-size:1.5rem;font-weight:800;color:#4A3428">35 张卡</span></div>
      <div class="col" style="gap:.2rem"><span class="micro">平均每张</span><span style="font-size:1.5rem;font-weight:800;color:#4A3428">31 秒</span></div>
      <div class="col" style="gap:.2rem"><span class="micro">答错进本</span><span style="font-size:1.5rem;font-weight:800;color:#D94848">5 个</span></div>
      <div class="col" style="gap:.2rem"><span class="micro">新点亮</span><span style="font-size:1.5rem;font-weight:800;color:#E0631F">1 枚</span></div>
    </div>
  </div>
</div>

<div class="card" style="margin-top:1.4rem;background:#FFEDED;border-color:#F8CFCF;padding:1.6rem 2rem;display:flex;align-items:center;gap:1.4rem;flex:none">
  <span style="width:4.6rem;height:4.6rem;flex:none;border-radius:99rem;background:#fff;border:.12rem solid #F6C9C9;display:flex;align-items:center;justify-content:center;color:#D94848"><svg class="ic26"><use href="#g-wrong"/></svg></span>
  <div class="col" style="flex:1;gap:.15rem"><div style="font-size:1.6rem;font-weight:800;color:#B23434">错题本</div><div class="micro" style="color:#C07272">8 个词还在排队</div></div>
  <span style="font-size:1.4rem;font-weight:800;color:#B23434">去看看</span>
  <svg class="ic22" style="color:#C07272"><use href="#i-chev"/></svg>
</div>

<div class="card" style="margin-top:1.4rem;flex:1;padding:1.9rem 2rem;display:flex;flex-direction:column;gap:1rem">
  <div class="row" style="justify-content:space-between;align-items:baseline">
    <div class="sect">成就徽章</div><div class="small">已点亮 1 / 21</div>
  </div>
  <div class="row" style="gap:1.6rem;align-items:center">
    <div style="width:9rem;height:9rem;border-radius:99rem;background:linear-gradient(180deg,#FFB37C,#FF7A3C);box-shadow:0 .5rem 0 #E0631F;display:flex;align-items:center;justify-content:center;color:#fff;flex:none"><svg style="width:4.8rem;height:4.8rem" viewBox="0 0 32 32"><use href="#g-badge"/></svg></div>
    <div class="col" style="flex:1;gap:.4rem">
      <div style="font-size:1.8rem;font-weight:800;color:#4A3428">下一枚：连续打卡 7 天（2 / 7）</div>
      <div class="micro">中间断一天就从头算，今天已经第 2 天</div>
      <div style="height:1rem;border-radius:99rem;background:#F6E3D4;overflow:hidden;margin-top:.3rem"><div style="width:29%;height:100%;border-radius:99rem;background:linear-gradient(90deg,#FF9558,#FF7A3C)"></div></div>
    </div>
  </div>
  <div style="flex:1"></div>
  <div class="btn2" style="height:5.4rem;font-size:1.7rem;flex:none">看全部徽章</div>
</div>
'''
    R = f'''
<div class="card" style="flex:1.15;padding:1.9rem 2rem;display:flex;flex-direction:column">
  <div class="row" style="justify-content:space-between;align-items:baseline">
    <div class="sect">本周学习时长</div><div class="small">共 74 分钟</div>
  </div>
  <div class="row" style="justify-content:space-between;align-items:flex-end;margin-top:1.2rem;height:47rem;gap:.6rem">{bs}</div>
  <div style="height:.12rem;background:#F4E6D9;margin-top:1.2rem"></div>
  <div class="row" style="justify-content:space-between;align-items:baseline;margin-top:1rem">
    <span class="small">每天学满 20 分钟算达标</span>
    <span style="font-size:1.5rem;font-weight:800;color:#E0631F">这周达标 4 天</span>
  </div>
  <div style="flex:1"></div>
  <div class="micro" style="line-height:1.6">每天 0 点重新统计；只算真的在学的时长，卡放着不动不计</div>
</div>

'''
    page('t15-report', 'v15-tablet 报告', f'<div class="colL">{L}</div><div class="colR">{R}</div>', active=2)


# ---------------- 成就徽章 ----------------
def badges():
    dims = [('坚持', '1 / 3', [('连续打卡 3 天', 'I', '连着 3 天都来学', '已点亮', 1),
                               ('连续打卡 7 天', 'II', '连着 7 天都来学，今天已第 2 天', '2 / 7', 0),
                               ('连续打卡 30 天', 'III', '连着 30 天不断', '2 / 30', 0)]),
            ('准确', '0 / 3', [('答对 50 题', 'I', '累计答对 50 题', '18 / 50', 0),
                              ('答对 200 题', 'II', '累计答对 200 题', '18 / 200', 0),
                              ('答对 500 题', 'III', '累计答对 500 题', '18 / 500', 0)]),
            ('速度', '0 / 3', [('3 分钟学完一组', 'I', '一组 7 个词 3 分钟内学完', '最快 4:12', 0),
                              ('2 分钟学完一组', 'II', '一组 7 个词 2 分钟内学完', '—', 0),
                              ('1 分钟学完一组', 'III', '一组 7 个词 1 分钟内学完', '—', 0)]),
            ('词汇量', '0 / 3', [('学满 100 词', 'I', '累计学过 100 个词', '68 / 100', 0),
                                ('学满 500 词', 'II', '累计学过 500 个词', '68 / 500', 0),
                                ('学满 2000 词', 'III', '累计学过 2000 个词', '68 / 2000', 0)]),
            ('出勤', '0 / 3', [('一周来 5 天', 'I', '一周里有 5 天学过', '3 / 5', 0),
                              ('一个月来 20 天', 'II', '一个月里有 20 天学过', '9 / 20', 0),
                              ('一季来 60 天', 'III', '三个月里有 60 天学过', '21 / 60', 0)]),
            ('错题', '0 / 3', [('毕业 10 个错词', 'I', '错题本里毕业 10 个', '12 / 10', 0),
                              ('毕业 100 个错词', 'II', '错题本里毕业 100 个', '12 / 100', 0),
                              ('毕业 500 个错词', 'III', '错题本里毕业 500 个', '12 / 500', 0)]),
            ('小测', '0 / 3', [('小测满分 1 次', 'I', '一次 10 道全对', '9 / 10', 0),
                              ('小测满分 10 次', 'II', '累计 10 次满分', '0 / 10', 0),
                              ('连对 100 题', 'III', '连着答对 100 道', '14 / 100', 0)])]
    cards = ''
    for name, prog, tiers in dims:
        trs = ''
        for t, rn, d, p, lit in tiers:
            if lit:
                trs += f'''<div style="border-radius:1.4rem;padding:.9rem 1.1rem;background:#FFF3E6;border:.12rem solid #F7D3B8">
  <div class="row" style="align-items:center;gap:.8rem">
    <span style="width:2.6rem;height:2.6rem;border-radius:99rem;background:#FF7A3C;color:#fff;font-size:1.2rem;font-weight:800;display:flex;align-items:center;justify-content:center;flex:none">{rn}</span>
    <span style="font-size:1.35rem;font-weight:800;color:#B4551B;flex:1">{t}</span><span style="font-size:1.15rem;font-weight:800;color:#E0631F">已点亮</span>
  </div>
  <div class="micro" style="margin-top:.3rem;margin-left:3.4rem;line-height:1.4;color:#B4551B">{d}</div>
</div>'''
            else:
                trs += f'''<div style="border-radius:1.4rem;padding:.9rem 1.1rem;background:#FFF6EE;border:.12rem solid #F4E6D9">
  <div class="row" style="align-items:center;gap:.8rem">
    <span style="width:2.6rem;height:2.6rem;border-radius:99rem;background:#fff;border:.12rem solid #E6DACC;color:#B49B87;font-size:1.2rem;font-weight:800;display:flex;align-items:center;justify-content:center;flex:none">{rn}</span>
    <span style="font-size:1.35rem;font-weight:700;color:#6B5546;flex:1">{t}</span><span style="font-size:1.15rem;color:#A08573">{p}</span>
  </div>
  <div class="micro" style="margin-top:.3rem;margin-left:3.4rem;line-height:1.4">{d}</div>
</div>'''
        cards += f'''<div class="card" style="padding:1.5rem 1.6rem;display:flex;flex-direction:column;gap:.8rem">
  <div class="row" style="justify-content:space-between;align-items:baseline"><span style="font-size:1.8rem;font-weight:800;color:#4A3428">{name}</span><span class="micro">{prog}</span></div>
  <div class="col" style="gap:.7rem">{trs}</div>
</div>'''
    nextcard = '''<div class="card" style="padding:1.5rem 1.6rem;display:flex;flex-direction:column;gap:.8rem;background:#FFF3E6;border-color:#F7D3B8">
  <div class="row" style="justify-content:space-between;align-items:baseline"><span style="font-size:1.8rem;font-weight:800;color:#B4551B">下一枚</span><span class="micro" style="color:#C2611F">2 / 7</span></div>
  <div class="row" style="gap:1rem;align-items:center;margin-top:.2rem">
    <span style="width:5.4rem;height:5.4rem;border-radius:99rem;background:#fff;border:.12rem dashed #F7D3B8;display:flex;align-items:center;justify-content:center;color:#F0C09A;flex:none"><svg class="ic30"><use href="#g-badge"/></svg></span>
    <div class="col" style="gap:.2rem"><span style="font-size:1.45rem;font-weight:800;color:#B4551B">连续打卡 7 天</span><span class="micro">再坚持 5 天</span></div>
  </div>
  <div style="height:1rem;border-radius:99rem;background:#fff;overflow:hidden"><div style="width:29%;height:100%;border-radius:99rem;background:linear-gradient(90deg,#FF9558,#FF7A3C)"></div></div>
  <div class="micro" style="line-height:1.5">中间断一天就从头算，今天已经第 2 天</div>
  <div style="flex:1"></div>
  <div class="micro" style="border-top:.12rem solid #F7E3D2;padding-top:.8rem">点亮的徽章永久保留，不会掉</div>
</div>'''

    body = f'''
<div class="col" style="flex:1;gap:1.4rem;min-height:0">
  <div class="row" style="justify-content:space-between;align-items:flex-end;flex:none">
    <div class="col" style="gap:.5rem"><div class="h1">成就徽章</div><div class="sub">七个维度各三档 · 已点亮 1 / 21（点亮的永久保留）</div></div>
  </div>
  <div style="display:grid;grid-template-columns:repeat(4,1fr);gap:1.2rem;flex:1;align-content:start;overflow:hidden">{cards}{nextcard}</div>
</div>'''
    page('t15-badges', 'v15-tablet 成就徽章', body, active=2)


# ---------------- 设置 ----------------
def settings():
    def grp(title, items, extra=''):
        rows = ''
        for k, v in items:
            rows += f'''<div class="row" style="align-items:center;justify-content:space-between;padding:1.15rem 0;border-bottom:.12rem solid #F4E6D9">
  <span style="font-size:1.6rem;color:#4A3428;font-weight:600">{k}</span>
  <div class="row" style="align-items:center;gap:.6rem"><span style="font-size:1.6rem;font-weight:800;color:#E0631F">{v}</span><svg class="ic22" style="color:#C9B4A2"><use href="#i-chev"/></svg></div>
</div>'''
        return f'''<div class="card" style="padding:1.5rem 1.9rem;display:flex;flex-direction:column">
  <div class="sect" style="margin-bottom:.4rem">{title}</div>
  {rows}{extra}
</div>'''

    g1 = grp('学习量', [('每天学习时长', '20 分钟'), ('复习节奏', '标准'), ('每天学几个新词', '20 个'),
                      ('一组取几个词', '7 个'), ('学完一组就锁屏', '关')])
    g2 = grp('题型与难度', [('小测一次几题', '10 道'), ('选择题几个选项', '4 个'),
                        ('错题毕业次数', '3 次'), ('题目难度', '入门')])
    g3 = grp('声音与显示', [('自动发音', '开'), ('发音口音', '英式'), ('播放速度', '1.0×')])
    g4 = grp('词库导入', [('导入词书', '选文件'), ('导入我的收藏', '粘贴')],
             extra='<div class="micro" style="margin-top:.9rem;line-height:1.55">支持 .txt / .csv，一行一个词，导入后自动查音标与释义</div>')
    g5 = f'''<div class="card" style="padding:1.5rem 1.9rem;display:flex;flex-direction:column">
  <div class="sect" style="margin-bottom:.6rem">这台设备</div>
  <div class="row" style="justify-content:space-between;padding:.55rem 0"><span class="small">词库</span><span class="small" style="color:#4A3428;font-weight:700">2 本 · 2430 个词</span></div>
  <div class="row" style="justify-content:space-between;padding:.55rem 0"><span class="small">发音</span><span class="small" style="color:#4A3428;font-weight:700">英式 · 1.0×</span></div>
  <div class="row" style="justify-content:space-between;padding:.55rem 0"><span class="small">上次备份</span><span class="small" style="color:#4A3428;font-weight:700">12月2日</span></div>
  <div class="row" style="justify-content:space-between;padding:.55rem 0"><span class="small">版本</span><span class="small" style="color:#4A3428;font-weight:700">v1.8.2</span></div>
  <div style="flex:1"></div>
  <div class="micro" style="border-top:.12rem solid #F4E6D9;padding-top:.9rem;line-height:1.5">今日已学 12 / 20 · 正在学第 2 组</div>
</div>'''
    g6 = f'''<div class="card" style="background:#FFF3E6;border-color:#F9E0C8;padding:1.6rem 1.9rem;display:flex;flex-direction:column;gap:.8rem">
  <div class="row" style="align-items:center;gap:.8rem;color:#E0631F"><svg class="ic26"><use href="#g-lock"/></svg><span style="font-size:1.55rem;font-weight:800;color:#B4551B">家长密码</span></div>
  <div class="micro" style="line-height:1.6">只拦「学习量」这一组，其它孩子可以自己改</div>
  <div style="height:.12rem;background:#F7E3D2;margin:.4rem 0"></div>
  <div class="micro" style="line-height:1.6;color:#8A6A55">学习时长决定首页那个圈走多快，改小了当天就按新目标算。目标改小，今天没学完的部分不补到明天。</div>
  <div style="flex:1"></div>
  <div class="micro" style="line-height:1.5;color:#9A8676">想改回去？点开任意一项选回默认值就行，不用重置。</div>
</div>'''

    body = f'''<div class="col" style="flex:1;gap:1.6rem;min-height:0;justify-content:space-between">
  <div class="col" style="gap:.5rem;flex:none"><div class="h1">Viki 设置</div><div class="sub">改完立刻生效，孩子的词不会丢</div></div>
  <div style="display:grid;grid-template-columns:repeat(3,1fr);gap:1.6rem;flex:none;align-items:start">{g1}{g2}{g3}</div>
  <div style="display:grid;grid-template-columns:repeat(3,1fr);gap:1.6rem;flex:none;min-height:0">{g4}{g5}{g6}</div>
</div>'''
    page('t15-settings', 'v15-tablet 设置', body, active=3)


# ---------------- 搜索空态 ----------------
def search():
    near = [('experience', '/ɪkˈspɪəriəns/', 'n. 经历，体验', '小升初衔接词'),
            ('experiment', '/ɪkˈsperɪmənt/', 'n. 实验，试验', '北京版 九年级全一册'),
            ('expensive', '/ɪkˈspensɪv/', 'adj. 昂贵的', '2026 蝶变小学词汇')]
    rows = ''.join(f'''<div class="card" style="padding:1.2rem 1.6rem;display:flex;align-items:center;gap:1.2rem">
  <div class="col" style="flex:1;gap:.2rem">
    <div class="row" style="align-items:baseline;gap:.8rem"><span style="font-size:1.8rem;font-weight:800;color:#4A3428">{w}</span><span class="ipa">{ipa}</span></div>
    <div class="def">{d}</div>
  </div>
  <span style="height:2.7rem;padding:0 .9rem;border-radius:99rem;background:#EAF3FF;border:.12rem solid #CFE2F8;color:#2F6FB5;font-size:1.1rem;font-weight:800;display:flex;align-items:center;white-space:nowrap">{src}</span>
  <svg class="ic22" style="color:#C9B4A2"><use href="#i-chev"/></svg>
</div>''' for w, ipa, d, src in near)
    L = f'''
<div class="searchbar" style="margin-top:.6rem">
  <svg class="ic26" style="color:#B49B87"><use href="#g-search"/></svg>
  <span style="flex:1;font-size:1.7rem;color:#4A3428;font-weight:600">experence</span>
  <div class="iconbtn" style="width:3.6rem;height:3.6rem;box-shadow:none;border:none;background:#F6EADF"><svg class="ic20" style="width:2rem;height:2rem"><use href="#i-x"/></svg></div>
</div>
<div class="col" style="flex:1;align-items:center;justify-content:center;gap:1.4rem">
  <div style="width:16rem;height:16rem;border-radius:99rem;background:#FFF3E6;border:.16rem dashed #F7D3B8;display:flex;align-items:center;justify-content:center;color:#F0C09A">
    <svg style="width:8rem;height:8rem"><use href="#g-search"/></svg>
  </div>
  <div style="font-size:2.6rem;font-weight:800;color:#4A3428">没找到「experence」</div>
  <div class="small">是不是拼错了？试试少打一个字母，或者换个说法</div>
  <div class="btn2" style="height:5.4rem;padding:0 2.2rem;font-size:1.7rem;margin-top:.6rem">换个词再搜</div>
</div>
'''
    R = f'''
<div class="row" style="justify-content:space-between;align-items:baseline"><div class="sect">可能是这几个</div><div class="small">3 个</div></div>
<div class="col" style="gap:1rem;margin-top:1.2rem">{rows}</div>
<div class="card" style="margin-top:1.4rem;flex:1;background:#FFF3E6;border-color:#F9E0C8;padding:1.7rem 1.9rem;display:flex;flex-direction:column;gap:.7rem">
  <div class="row" style="align-items:center;gap:.7rem;color:#E0631F"><svg class="ic26"><use href="#g-leaf"/></svg><span style="font-size:1.5rem;font-weight:800;color:#B4551B">搜不到怎么办</span></div>
  <div class="small" style="line-height:1.7;color:#8A6A55">只搜得到已经在词库里的词。想学新词，去词书里加一本，或者从「我的收藏」粘贴导入。</div>
  <div style="height:.12rem;background:#F7E3D2;margin:.3rem 0"></div>
  <div class="col" style="gap:.55rem">
    <div class="row" style="gap:.6rem"><span class="micro" style="color:#B4551B;font-weight:700">少打一个字母</span><span class="micro">experence → experience</span></div>
    <div class="row" style="gap:.6rem"><span class="micro" style="color:#B4551B;font-weight:700">相近的词</span><span class="micro">experiment · expensive</span></div>
    <div class="row" style="gap:.6rem"><span class="micro" style="color:#B4551B;font-weight:700">用中文搜</span><span class="micro">直接打「经历」「实验」</span></div>
  </div>
  <div style="flex:1"></div>
  <div class="btn2" style="height:5.4rem;font-size:1.7rem;flex:none">带我去粘贴导入</div>
</div>
'''
    page('t15-search-empty', 'v15-tablet 搜索空态', f'<div class="colL">{L}</div><div class="colR">{R}</div>', active=1)


learn_a()
learn_b()
learn_c()
learn_listen()
learn_syllable()
report()
badges()
settings()
search()

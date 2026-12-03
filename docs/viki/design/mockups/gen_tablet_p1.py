# -*- coding: utf-8 -*-
from gen_tablet import *

# ---------------- 词书 ----------------
def books():
    L = f'''
<div class="row" style="justify-content:space-between;align-items:center">
  <div class="h1">词书</div>
  <div class="pill"><svg class="ic22" style="color:#FF7A3C"><use href="#i-book"/></svg>在学 2 本</div>
</div>
<div class="sub" style="margin-top:.6rem">新词只从勾选的词书出，复习会带上以前学过的</div>

<div class="searchbar" style="margin-top:1.8rem"><svg class="ic26" style="color:#B49B87"><use href="#g-search"/></svg><span>搜单词或中文释义</span></div>

<div class="row" style="gap:1rem;margin-top:1.4rem">
  <div style="flex:1;height:4.6rem;border-radius:99rem;background:linear-gradient(180deg,#FF9558,#FF7A3C);box-shadow:0 .45rem 0 #E0631F;color:#fff;font-size:1.55rem;font-weight:800;display:flex;align-items:center;justify-content:center">小学</div>
  <div style="flex:1;height:4.6rem;border-radius:99rem;background:#fff;border:.18rem solid #F6D8C0;color:#8A6A55;font-size:1.55rem;font-weight:700;display:flex;align-items:center;justify-content:center">初中</div>
  <div style="flex:1;height:4.6rem;border-radius:99rem;background:#fff;border:.18rem solid #F6D8C0;color:#8A6A55;font-size:1.55rem;font-weight:700;display:flex;align-items:center;justify-content:center">高中</div>
  <div style="flex:1;height:4.6rem;border-radius:99rem;background:#fff;border:.18rem solid #F6D8C0;color:#8A6A55;font-size:1.55rem;font-weight:700;display:flex;align-items:center;justify-content:center">大学</div>
</div>

<div class="row" style="justify-content:space-between;align-items:baseline;margin-top:2.2rem"><div class="sect">百词斩词书</div><div class="small">2 册</div></div>
<div style="margin-top:1.2rem">{bookcard('小升初衔接词 800', '当前', True, '800 个词 · 已学 1 个', 12, '再点一下取消勾选', True, True)}</div>
<div style="margin-top:1.2rem">{bookcard('2026 蝶变小学词汇', '在学', False, '1630 个词 · 已学 1 个', 6, '点一下加入计划', False)}</div>

<div class="row" style="justify-content:space-between;align-items:baseline;margin-top:2.2rem"><div class="sect">北京版</div><div class="small">12 册</div></div>
<div style="margin-top:1.2rem">{bookcard('北京版 一年级上册', '未选', False, '96 个词 · 已学 0 个', 0, '点一下加入计划', False)}</div>
<div style="margin-top:1.2rem">{bookcard('北京版 二年级上册', '未选', False, '112 个词 · 已学 0 个', 0, '点一下加入计划', False)}</div>
'''
    R = f'''
<div class="card" style="background:#FFEDED;border-color:#F8CFCF;padding:1.6rem 1.9rem;display:flex;align-items:center;gap:1.4rem;flex:none">
  <span style="width:5rem;height:5rem;flex:none;border-radius:99rem;background:#fff;border:.12rem solid #F6C9C9;display:flex;align-items:center;justify-content:center;color:#D94848"><svg class="ic30"><use href="#g-wrong"/></svg></span>
  <div class="col" style="flex:1;gap:.2rem">
    <div style="font-size:1.75rem;font-weight:800;color:#B23434">错题本</div>
    <div class="micro" style="color:#C07272">2 个词等着练</div>
  </div>
  <svg class="ic22" style="color:#C07272"><use href="#i-chev"/></svg>
</div>

<div class="card" style="background:#EAF3FF;border-color:#CFE2F8;padding:1.6rem 1.9rem;display:flex;align-items:center;gap:1.4rem;flex:none">
  <span style="width:5rem;height:5rem;flex:none;border-radius:99rem;background:#fff;border:.12rem solid #D6E6FA;display:flex;align-items:center;justify-content:center;color:#2F6FB5"><svg class="ic30"><use href="#g-fav"/></svg></span>
  <div class="col" style="flex:1;gap:.2rem">
    <div style="font-size:1.75rem;font-weight:800;color:#22548B">我的收藏</div>
    <div class="micro" style="color:#5B87B8">1 个词</div>
  </div>
  <svg class="ic22" style="color:#5B87B8"><use href="#i-chev"/></svg>
</div>

<div class="card" style="flex:1;padding:1.9rem 2rem;display:flex;flex-direction:column">
  <div class="row" style="justify-content:space-between;align-items:baseline">
    <div class="sect">当前计划</div>
    <div class="small">2 本在学</div>
  </div>
  <div class="small" style="margin-top:.5rem">今天的新词按顺序从这两本里出</div>

  <div class="col" style="gap:1.1rem;margin-top:1.6rem">
    <div class="col" style="gap:.6rem">
      <div class="row" style="justify-content:space-between;align-items:baseline">
        <span style="font-size:1.55rem;font-weight:800;color:#4A3428">小升初衔接词 800</span>
        <span class="micro">1 / 800</span>
      </div>
      <div style="height:.9rem;border-radius:99rem;background:#F6E3D4"><div style="width:12%;height:100%;border-radius:99rem;background:linear-gradient(90deg,#FF9558,#FF7A3C)"></div></div>
    </div>
    <div class="col" style="gap:.6rem">
      <div class="row" style="justify-content:space-between;align-items:baseline">
        <span style="font-size:1.55rem;font-weight:800;color:#4A3428">2026 蝶变小学词汇</span>
        <span class="micro">1 / 1630</span>
      </div>
      <div style="height:.9rem;border-radius:99rem;background:#F6E3D4"><div style="width:6%;height:100%;border-radius:99rem;background:#F0C09A"></div></div>
    </div>
  </div>

  <div style="height:.12rem;background:#F4E6D9;margin:1.5rem 0"></div>
  <div class="col" style="gap:.9rem">
    <div class="row" style="justify-content:space-between;align-items:center">
      <span class="small">今天的新词</span><span style="font-size:1.5rem;font-weight:800;color:#357A40">8 个</span>
    </div>
    <div class="row" style="justify-content:space-between;align-items:center">
      <span class="small">今天要复习</span><span style="font-size:1.5rem;font-weight:800;color:#A8741F">14 个</span>
    </div>
    <div class="row" style="justify-content:space-between;align-items:center">
      <span class="small">今日目标</span><span style="font-size:1.5rem;font-weight:800;color:#4A3428">20 分钟</span>
    </div>
  </div>

  <div style="flex:1"></div>
  <div style="border:.12rem dashed #F6D8C0;border-radius:1.4rem;padding:1.2rem 1.4rem;background:#FFF6EE;margin-bottom:1.3rem">
    <div class="micro" style="line-height:1.6;color:#8A6A55">想先停一本书？取消勾选就行，已经学过的词不会丢，复习照常。</div>
  </div>
  <div style="border-top:.12rem solid #F4E6D9;padding-top:1.3rem" class="col">
    <div class="row" style="align-items:baseline;justify-content:space-between">
      <span class="small">已学单词</span>
      <span style="font-size:3rem;font-weight:800;color:#4A3428;line-height:1">2<span style="font-size:1.5rem;color:#8A6A55"> 个</span></span>
    </div>
    <div class="micro" style="margin-top:.6rem;line-height:1.5">勾选只决定「新词从哪出」，取消勾选不会删掉已学记录</div>
  </div>
</div>
'''
    page('t15-books', 'v15-tablet 词书', f'<div class="colL">{L}</div><div class="colR">{R}</div>', active=1)


# ---------------- 词书详情 ----------------
def bookdetail():
    rows = ''.join(wrow(w, ipa, d, star()) for w, ipa, d in [
        ('experience', '/ɪkˈspɪəriəns/', 'n. （一次）经历，感受，体验'),
        ('decide', '/dɪˈsaɪd/', 'v. 对…做出抉择，决定，下决心'),
        ('courage', '/ˈkʌrɪdʒ/', 'n. 勇气，胆量'),
        ('journey', '/ˈdʒɜːni/', 'n. 旅行，行程；历程'),
        ('memory', '/ˈmeməri/', 'n. 记忆，回忆；记忆力'),
        ('promise', '/ˈprɒmɪs/', 'v. 承诺，保证；n. 诺言'),
        ('improve', '/ɪmˈpruːv/', 'v. 改进，改善，提高'),
        ('borrow', '/ˈbɒrəʊ/', 'v. 借入，借用'),
    ])
    L = f'''
{backbar('小升初衔接词 800', '<div class="pill"><span style="color:#E0631F">800</span> 个词 · 已学 1 个</div>')}
<div class="searchbar" style="margin-top:1rem"><svg class="ic26" style="color:#B49B87"><use href="#g-search"/></svg><span>只在这本里搜</span></div>
<div class="card listcard" style="margin-top:1.4rem;flex:1;padding:0 1.9rem;overflow:hidden">
  {rows}
</div>
'''
    R = f'''
<div class="card" style="padding:1.9rem 2rem;display:flex;flex-direction:column;flex:none">
  <div class="row" style="gap:1.4rem;align-items:center">
    <div style="width:6.4rem;height:8.4rem;border-radius:1.2rem;background:linear-gradient(160deg,#FFB37C,#FF7A3C);flex:none;box-shadow:0 .35rem 0 #E0631F;display:flex;align-items:center;justify-content:center;color:#fff"><svg class="ic30"><use href="#i-book"/></svg></div>
    <div class="col" style="gap:.5rem;min-width:0">
      <div style="font-size:1.85rem;font-weight:800;color:#4A3428;line-height:1.25">小升初衔接词 800</div>
      <div class="micro">百词斩词书 · 小学</div>
      <div style="display:inline-flex;align-items:center;gap:.5rem;background:#FFEFE0;border:.12rem solid #F7D3B8;border-radius:99rem;padding:0 1rem;height:2.8rem;font-size:1.15rem;font-weight:800;color:#E0631F;align-self:flex-start">当前在用</div>
    </div>
  </div>
  <div style="margin-top:1.6rem">
    <div class="row" style="justify-content:space-between;align-items:baseline"><span class="small">已学进度</span><span style="font-size:1.4rem;font-weight:800;color:#E0631F">1 / 800</span></div>
    <div style="height:1rem;border-radius:99rem;background:#F6E3D4;overflow:hidden;margin-top:.6rem"><div style="width:12%;height:100%;border-radius:99rem;background:linear-gradient(90deg,#FF9558,#FF7A3C)"></div></div>
  </div>
</div>

<div class="row" style="gap:1.2rem;flex:none">
  <div class="card" style="flex:1;padding:1.5rem 1.7rem;display:flex;flex-direction:column;gap:.3rem">
    <span style="font-size:2.6rem;font-weight:800;color:#4A3428;line-height:1">800</span>
    <span class="small">全书 800 个词</span>
    <span class="micro">点词看释义</span>
  </div>
  <div class="card" style="flex:1;background:#EAF7EA;border-color:#CFE7C8;padding:1.5rem 1.7rem;display:flex;flex-direction:column;gap:.3rem">
    <span style="font-size:2.6rem;font-weight:800;color:#357A40;line-height:1">800</span>
    <span class="small" style="color:#5C8060">练这本 800 个</span>
    <span class="micro" style="color:#6E9270">练完不改复习安排</span>
  </div>
</div>

<div class="card" style="flex:1;background:#FFF3E6;border-color:#F9E0C8;padding:1.8rem 2rem;display:flex;flex-direction:column;gap:.8rem">
  <div class="row" style="align-items:center;gap:.8rem;color:#E0631F"><svg class="ic26"><use href="#g-leaf"/></svg><span style="font-size:1.6rem;font-weight:800;color:#B4551B">这本书怎么用</span></div>
  <div class="small" style="line-height:1.66;color:#8A6A55">新词按书里顺序往下走，学到哪记到哪；点右侧 ☆ 把词收进「我的收藏」，不影响学习计划。</div>
  <div class="small" style="line-height:1.66;color:#8A6A55">800 个词里已经学过的 1 个会自动跳到复习队列，不用再当新词学一遍。</div>
  <div style="flex:1"></div>
  <div style="height:.12rem;background:#F7E3D2;margin:.4rem 0"></div>
  <div class="row" style="justify-content:space-between;align-items:center">
    <span class="small">这本书的错题</span><span style="font-size:1.4rem;font-weight:800;color:#D94848">2 个</span>
  </div>
  <div class="row" style="justify-content:space-between;align-items:center">
    <span class="small">这本书的收藏</span><span style="font-size:1.4rem;font-weight:800;color:#2F6FB5">3 个</span>
  </div>
  <div class="row" style="justify-content:space-between;align-items:center">
    <span class="small">最近一次学</span><span style="font-size:1.4rem;font-weight:800;color:#4A3428">昨天 19:20</span>
  </div>
</div>
'''
    page('t15-bookdetail', 'v15-tablet 词书详情', f'<div class="colL">{L}</div><div class="colR">{R}</div>', active=1)


# ---------------- 我的收藏 ----------------
def favorites():
    favs = [('courage', '/ˈkʌrɪdʒ/', 'n. 勇气，胆量', '小升初衔接词'),
            ('journey', '/ˈdʒɜːni/', 'n. 旅行，行程；历程', '2026 蝶变小学词汇'),
            ('promise', '/ˈprɒmɪs/', 'v. 承诺，保证；n. 诺言', '北京版 八年级下册'),
            ('improve', '/ɪmˈpruːv/', 'v. 改进，改善，提高', '小升初衔接词'),
            ('memory', '/ˈmeməri/', 'n. 记忆，回忆；记忆力', '小升初衔接词'),
            ('borrow', '/ˈbɒrəʊ/', 'v. 借入，借用', '北京版 八年级下册'),
            ('weather', '/ˈweðə/', 'n. 天气，气象', '2026 蝶变小学词汇'),
            ('decide', '/dɪˈsaɪd/', 'v. 对…做出抉择，决定，下决心', '小升初衔接词')]
    rows = ''
    for w, ipa, d, src in favs:
        right = f'''<div class="row" style="align-items:center;gap:1.2rem">
  <span style="height:2.8rem;padding:0 1rem;border-radius:99rem;background:#EAF3FF;border:.12rem solid #CFE2F8;color:#2F6FB5;font-size:1.15rem;font-weight:800;display:flex;align-items:center;white-space:nowrap">{src}</span>
  <div style="color:#C9B4A2"><svg class="ic22"><use href="#i-x"/></svg></div>
</div>'''
        rows += wrow(w, ipa, d, right)
    L = f'''
{backbar('我的收藏')}
<div class="sub" style="margin-top:.4rem">自己收的词，和错题本分开管</div>
<div class="row" style="gap:.9rem;margin-top:1.6rem;align-items:center">
  <div class="pill"><span style="color:#2F6FB5">已选 3 个</span></div>
  <div style="flex:1"></div>
  <div class="btn2" style="height:3.8rem;padding:0 1.5rem;font-size:1.35rem;border-radius:99rem">全不选</div>
  <div class="btn2" style="height:3.8rem;padding:0 1.5rem;font-size:1.35rem;border-radius:99rem;gap:.6rem"><svg class="ic22"><use href="#g-import"/></svg>粘贴导入</div>
  <div class="btn2" style="height:3.8rem;padding:0 1.5rem;font-size:1.35rem;border-radius:99rem">移出选中</div>
</div>
<div class="card listcard" style="margin-top:1.4rem;flex:1;padding:0 1.9rem;overflow:hidden">{rows}</div>
'''
    R = f'''
<div class="card" style="padding:1.9rem 2rem;display:flex;flex-direction:column;gap:1.2rem;flex:none">
  <div class="row" style="justify-content:space-between;align-items:baseline"><div class="sect">收藏夹</div><div class="small">共 8 个</div></div>
  <div class="row" style="align-items:baseline;gap:.5rem"><span style="font-size:1.9rem;font-weight:800;color:#4A7BA8">已选</span><span style="font-size:5.4rem;font-weight:800;color:#2F6FB5;line-height:1;letter-spacing:-.14rem">3</span><span style="font-size:1.9rem;font-weight:800;color:#4A7BA8">个</span></div>
  <div class="micro" style="line-height:1.55">勾上想练的词，一次最多练 20 个；收进来的词不进入每日新词计划。</div>
</div>

<div class="card" style="padding:1.7rem 1.9rem;display:flex;flex-direction:column;gap:.9rem;flex:1">
  <div class="row" style="align-items:center;gap:.8rem;color:#2F6FB5"><svg class="ic26"><use href="#g-import"/></svg><span style="font-size:1.55rem;font-weight:800;color:#22548B">粘贴导入</span></div>
  <div class="micro" style="line-height:1.55">一行一个词，支持「单词 空格 中文」，导入后自动查音标与释义。</div>
  <div style="border:.12rem dashed #CFE2F8;border-radius:1.2rem;padding:1.1rem 1.4rem;background:#EAF3FF;flex:1">
    <div style="font-family:monospace;font-size:1.25rem;color:#5B87B8;line-height:1.6">courage 勇气<br>journey 旅行<br>promise 承诺</div>
  </div>
</div>

<div class="col" style="gap:1rem;flex:none">
  <div class="btn" style="height:7.2rem;font-size:2.3rem">练这 3 个</div>
  <div class="btn2" style="height:6rem;font-size:1.8rem">选择题型再练</div>
  <div class="micro" style="text-align:center">收藏里的词练完不计入学习时长</div>
</div>
'''
    page('t15-favorites', 'v15-tablet 我的收藏', f'<div class="colL">{L}</div><div class="colR">{R}</div>', active=1)


# ---------------- 错题本 ----------------
def wrongbook():
    items = [('decide', '/dɪˈsaɪd/', 'v. 对…做出抉择，决定，下决心', 1),
             ('courage', '/ˈkʌrɪdʒ/', 'n. 勇气，胆量', 2),
             ('improve', '/ɪmˈpruːv/', 'v. 改进，改善，提高', 2),
             ('journey', '/ˈdʒɜːni/', 'n. 旅行，行程；历程', 3),
             ('promise', '/ˈprɒmɪs/', 'v. 承诺，保证；n. 诺言', 3),
             ('memory', '/ˈmeməri/', 'n. 记忆，回忆；记忆力', 3),
             ('borrow', '/ˈbɒrəʊ/', 'v. 借入，借用', 3),
             ('weather', '/ˈweðə/', 'n. 天气，气象', 3)]
    rows = ''
    for w, ipa, d, left in items:
        done = 3 - left
        dots = ''.join(f'<span style="width:.9rem;height:.9rem;border-radius:99rem;background:{"#3F8F4C" if i < done else "#F4E6D9"};display:block"></span>' for i in range(3))
        right = f'''<div class="row" style="align-items:center;gap:1.1rem">
  <div class="row" style="gap:.4rem;align-items:center">{dots}</div>
  <span style="font-size:1.25rem;color:#B23434;font-weight:700;white-space:nowrap">还差 {left} 次</span>
</div>'''
        rows += wrow(w, ipa, d, right)
    L = f'''
{backbar('错题本')}
<div class="sub" style="margin-top:.4rem">做错的词会自动进来，连着答对 3 次就毕业</div>
<div class="card listcard" style="margin-top:1.8rem;flex:1;padding:0 1.9rem;overflow:hidden">{rows}</div>
'''
    R = f'''
<div class="card" style="padding:1.8rem 2rem;display:flex;flex-direction:column;gap:1.3rem;flex:none">
  <div class="sect">错题本的状态</div>
  <div class="row" style="gap:1rem">
    <div class="col" style="flex:1;gap:.2rem"><span style="font-size:3.6rem;font-weight:800;color:#B23434;line-height:1;letter-spacing:-.1rem">8</span><span class="micro">待复习</span></div>
    <div class="col" style="flex:1;gap:.2rem"><span style="font-size:3.6rem;font-weight:800;color:#3F8F4C;line-height:1;letter-spacing:-.1rem">12</span><span class="micro">已毕业</span></div>
    <div class="col" style="flex:1;gap:.2rem"><span style="font-size:3.6rem;font-weight:800;color:#A8741F;line-height:1;letter-spacing:-.1rem">5</span><span class="micro">本周新进</span></div>
  </div>
</div>

<div class="card" style="background:#FFF3E6;border-color:#F9E0C8;padding:1.8rem 2rem;display:flex;flex-direction:column;gap:.9rem;flex:none">
  <div class="row" style="align-items:center;gap:.8rem;color:#E0631F"><svg class="ic26"><use href="#g-clock"/></svg><span style="font-size:1.55rem;font-weight:800;color:#B4551B">怎么算毕业</span></div>
  <div class="small" style="line-height:1.66;color:#8A6A55">同一个词连着答对 3 次就毕业，毕业后不再排进错题复习；中间答错一次，计数从头开始。</div>
  <div class="small" style="line-height:1.66;color:#8A6A55">毕业次数可以在设置里改（现在是 3 次）。</div>
  <div class="row" style="gap:.5rem;align-items:center;margin-top:.2rem">
    <span style="width:1rem;height:1rem;border-radius:99rem;background:#3F8F4C"></span><span class="micro">已连对 1 次</span>
    <span style="width:1rem;height:1rem;border-radius:99rem;background:#CFE7C8;margin-left:1.2rem"></span><span class="micro">2 次</span>
    <span style="width:1rem;height:1rem;border-radius:99rem;background:#F4E6D9;margin-left:1.2rem"></span><span class="micro">没连上</span>
  </div>
</div>

<div class="card" style="flex:1;padding:1.7rem 2rem;display:flex;flex-direction:column;min-height:0">
  <div class="row" style="justify-content:space-between;align-items:baseline">
    <div class="sect">本周新进</div><div class="small">5 个</div>
  </div>
  <div class="col" style="margin-top:.8rem">
    <div class="row" style="justify-content:space-between;align-items:center;padding:.62rem 0;border-bottom:.12rem solid #F4E6D9"><span style="font-size:1.5rem;font-weight:700;color:#4A3428">decide</span><span class="micro">还差 1 次</span></div>
    <div class="row" style="justify-content:space-between;align-items:center;padding:.62rem 0;border-bottom:.12rem solid #F4E6D9"><span style="font-size:1.5rem;font-weight:700;color:#4A3428">courage</span><span class="micro">还差 2 次</span></div>
    <div class="row" style="justify-content:space-between;align-items:center;padding:.62rem 0;border-bottom:.12rem solid #F4E6D9"><span style="font-size:1.5rem;font-weight:700;color:#4A3428">improve</span><span class="micro">还差 2 次</span></div>
    <div class="row" style="justify-content:space-between;align-items:center;padding:.62rem 0;border-bottom:.12rem solid #F4E6D9"><span style="font-size:1.5rem;font-weight:700;color:#4A3428">journey</span><span class="micro">还差 3 次</span></div>
    <div class="row" style="justify-content:space-between;align-items:center;padding:.62rem 0"><span style="font-size:1.5rem;font-weight:700;color:#4A3428">borrow</span><span class="micro">还差 3 次</span></div>
  </div>
  <div style="flex:1"></div>
  <div class="micro" style="line-height:1.55;border-top:.12rem solid #F4E6D9;padding-top:1rem">点「练这 8 个」只练错题，不影响今天的新词计划</div>
</div>

<div class="btn" style="height:7.2rem;font-size:2.3rem;flex:none">练这 8 个</div>
'''
    page('t15-wrongbook', 'v15-tablet 错题本', f'<div class="colL">{L}</div><div class="colR">{R}</div>', active=1)


# ---------------- 小测设置 ----------------
def quiz():
    types = [('g-choice', '选择题', '看词选意思', 1), ('g-speaker', '听音辨义', '听音选意思', 1),
             ('g-image', '看图选词', '看图选单词', 0), ('g-fill', '例句填空', '补上缺的词', 0),
             ('g-leaf', '看中文选词', '中文找英文', 0), ('g-pencil', '听写', '听音写单词', 0),
             ('g-write', '拼写', '按中文拼', 1), ('g-order', '乱序拼词', '字母重排', 0),
             ('g-syllable', '音节拼词', '按音节拼', 0)]
    grid = ''
    for icon, name, desc, on in types:
        if on:
            grid += f'''<div class="card" style="padding:1.3rem 1.4rem;border-color:#FFC79E;box-shadow:0 .4rem 0 #FBC49B;background:#FFF6EE;display:flex;flex-direction:column;gap:.5rem;position:relative;justify-content:center">
  <div style="position:absolute;top:1.1rem;right:1.1rem;width:2.4rem;height:2.4rem;border-radius:99rem;background:#FF7A3C;display:flex;align-items:center;justify-content:center;color:#fff"><svg style="width:1.5rem;height:1.5rem" viewBox="0 0 24 24"><use href="#i-check"/></svg></div>
  <span style="color:#E0631F"><svg class="ic30"><use href="#{icon}"/></svg></span>
  <div style="font-size:1.45rem;font-weight:800;color:#4A3428">{name}</div>
  <div class="micro">{desc}</div>
</div>'''
        else:
            grid += f'''<div class="card" style="padding:1.3rem 1.4rem;display:flex;flex-direction:column;gap:.5rem;justify-content:center">
  <span style="color:#B49B87"><svg class="ic30"><use href="#{icon}"/></svg></span>
  <div style="font-size:1.45rem;font-weight:800;color:#4A3428">{name}</div>
  <div class="micro">{desc}</div>
</div>'''
    L = f'''
<div class="row" style="align-items:flex-end;justify-content:space-between">
  <div class="col" style="gap:.6rem">
    <div class="h1">小测</div>
    <div class="sub">只练习，不计入学习时长，也不改复习安排</div>
  </div>
</div>

<div class="row" style="gap:.9rem;margin-top:2rem">
  <div style="flex:1;height:4.8rem;border-radius:99rem;background:linear-gradient(180deg,#FF9558,#FF7A3C);box-shadow:0 .45rem 0 #E0631F;color:#fff;font-size:1.5rem;font-weight:800;display:flex;align-items:center;justify-content:center">当前计划</div>
  <div style="flex:1;height:4.8rem;border-radius:99rem;background:#fff;border:.18rem solid #F6D8C0;color:#8A6A55;font-size:1.5rem;font-weight:700;display:flex;align-items:center;justify-content:center">全部已学</div>
  <div style="flex:1;height:4.8rem;border-radius:99rem;background:#FFEDED;border:.18rem solid #F8CFCF;color:#B23434;font-size:1.5rem;font-weight:700;display:flex;align-items:center;justify-content:center;gap:.5rem">错题本<span style="background:#fff;border-radius:99rem;padding:0 .6rem;font-size:1.2rem">8</span></div>
  <div style="flex:1;height:4.8rem;border-radius:99rem;background:#fff;border:.18rem solid #F6D8C0;color:#8A6A55;font-size:1.5rem;font-weight:700;display:flex;align-items:center;justify-content:center;gap:.4rem">我的词本<svg class="ic20" style="width:1.8rem;height:1.8rem"><use href="#i-chev"/></svg></div>
</div>

<div class="card" style="margin-top:1.6rem;padding:1.9rem 2rem;display:flex;flex-direction:column;gap:.8rem;flex:1">
  <div class="row" style="align-items:baseline;gap:.6rem"><span style="font-size:1.6rem;font-weight:800;color:#8A6A55">共</span><span style="font-size:3.4rem;font-weight:800;color:#4A3428;line-height:1;letter-spacing:-.08rem">320</span><span style="font-size:1.6rem;font-weight:800;color:#8A6A55">个词</span></div>
  <div class="small">可以练，一次 10 道题</div>
  <div style="height:.12rem;background:#F4E6D9;margin:.6rem 0"></div>
  <div class="row" style="gap:.9rem;align-items:flex-start"><span style="width:.8rem;height:.8rem;border-radius:99rem;background:#D8CFF8;flex:none;margin-top:.55rem"></span><span class="small" style="line-height:1.55">抽到哪题算哪题，答对不涨星、答错会进错题本</span></div>
  <div class="col" style="margin:1.6rem 0 0">
    <div style="border:.12rem dashed #F6D8C0;border-radius:1.4rem;padding:1.2rem 1.5rem;background:#FFF8EC;display:flex;flex-direction:column;gap:.9rem">
      <div class="micro">抽词范围</div>
      <div class="col" style="gap:.4rem">
        <div class="row" style="justify-content:space-between;align-items:baseline"><span class="small" style="color:#4A3428">小升初衔接词 800</span><span class="micro">已学 1 / 800</span></div>
        <div style="height:.8rem;border-radius:99rem;background:#F6E3D4;overflow:hidden"><div style="width:12%;height:100%;border-radius:99rem;background:linear-gradient(90deg,#FF9558,#FF7A3C)"></div></div>
      </div>
      <div class="col" style="gap:.4rem">
        <div class="row" style="justify-content:space-between;align-items:baseline"><span class="small" style="color:#4A3428">2026 蝶变小学词汇</span><span class="micro">已学 1 / 1630</span></div>
        <div style="height:.8rem;border-radius:99rem;background:#F6E3D4;overflow:hidden"><div style="width:6%;height:100%;border-radius:99rem;background:#F0C09A"></div></div>
      </div>
      <div class="micro">两本都勾着，抽词按顺序从这两本里取</div>
    </div>
  </div>
  <div style="flex:1"></div>
  <div class="row" style="gap:1rem">
    <div class="card" style="flex:1;background:#FFF8EC;border-color:#F6E0CB;padding:1.1rem 1.3rem;box-shadow:none">
      <div class="micro">覆盖进度</div>
      <div style="font-size:1.5rem;font-weight:800;color:#4A3428;margin-top:.2rem">已学 268 / 320</div>
    </div>
    <div class="card" style="flex:1;background:#FFF8EC;border-color:#F6E0CB;padding:1.1rem 1.3rem;box-shadow:none">
      <div class="micro">上次小测</div>
      <div style="font-size:1.5rem;font-weight:800;color:#4A3428;margin-top:.2rem">9 / 10 正确</div>
    </div>
  </div>
</div>
'''
    R = f'''
<div class="row" style="justify-content:space-between;align-items:baseline;flex:none">
  <div class="sect">选题型</div>
  <div class="small">已选 3 种</div>
</div>
<div style="display:grid;grid-template-columns:repeat(3,1fr);grid-template-rows:repeat(3,1fr);gap:1rem;margin-top:1.2rem;flex:1">{grid}</div>

<div class="card" style="flex:none;background:#FFF3E6;border-color:#F9E0C8;padding:1.5rem 1.8rem;display:flex;flex-direction:column;gap:.4rem">
  <div style="font-size:1.5rem;font-weight:800;color:#B4551B">3 种题型混着出，约 4 分钟</div>
  <div class="micro" style="color:#8A6A55">再选一种，大概多 1 分钟</div>
</div>
<div class="btn" style="flex:none;height:7.2rem;font-size:2.3rem">开始小测</div>
'''
    page('t15-quiz', 'v15-tablet 小测', f'<div class="colL">{L}</div><div class="colR">{R}</div>', active=None)


books()
bookdetail()
favorites()
wrongbook()
quiz()

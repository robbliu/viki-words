# -*- coding: utf-8 -*-
"""v15 平板横版（2560x1600，html 20px，1rem=20px = 128rem x 80rem）公共库 + 第一/二批页面"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_lib import SYMBOLS as _BASE

EXTRA = '''<svg style="display:none">
<symbol id="i-flame" viewBox="0 0 24 24"><path d="M12 21.2c4 0 6.6-2.5 6.6-6 0-2.5-1.3-4.3-2.7-5.9-.6 1.1-1.3 1.8-2.2 2.2.2-2.7-.9-5.4-3.4-7.4.1 2.7-1.4 4-2.6 5.6-.9 1.2-1.8 2.7-1.8 4.6 0 4.4 2.7 6.9 6.1 6.9z" fill="currentColor"/><path d="M12 18.3c1.4 0 2.3-.9 2.3-2.1 0-1-.6-1.6-1.1-2.2-.4.5-.8.7-1.2.9 0-1-.5-1.7-1.2-2.4.1 1-.9 1.5-1.2 2.5-.2.4-.3.8-.3 1.2 0 1.2 1.1 2.1 2.7 2.1z" fill="#fff"/></symbol>
<symbol id="g-sprout" viewBox="0 0 32 32">
  <path d="M16 27V15" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/>
  <path d="M16 16c0-5.6 3.4-9 9.4-9.4C25.4 12.4 22 16 16 16z" fill="currentColor" fill-opacity=".22" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round"/>
  <path d="M16 19.5c0-4.6-2.9-7.4-7.9-7.7C8.1 16 11 19.5 16 19.5z" fill="currentColor" fill-opacity=".22" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round"/>
  <path d="M11.4 27h9.2" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/>
</symbol>
<symbol id="g-hourglass" viewBox="0 0 32 32">
  <path d="M9 4h14M9 28h14" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/>
  <path d="M10.4 4.6v3.1c0 3.2 5.6 5.4 5.6 8.3 0 2.9-5.6 5.1-5.6 8.3v3.1" fill="none" stroke="currentColor" stroke-width="2.3" stroke-linejoin="round" stroke-linecap="round"/>
  <path d="M21.6 4.6v3.1c0 3.2-5.6 5.4-5.6 8.3 0 2.9 5.6 5.1 5.6 8.3v3.1" fill="none" stroke="currentColor" stroke-width="2.3" stroke-linejoin="round" stroke-linecap="round"/>
  <path d="M13.1 9.6h5.8c-.8 1.9-2.1 3-2.9 3.7-.8-.7-2.1-1.8-2.9-3.7z" fill="currentColor" fill-opacity=".30"/>
  <path d="M13.1 22.4h5.8c-.8-1.9-2.1-3-2.9-3.7-.8.7-2.1 1.8-2.9 3.7z" fill="currentColor" fill-opacity=".22"/>
  <circle cx="16" cy="19.4" r="1.05" fill="currentColor"/>
</symbol>
<symbol id="g-lock" viewBox="0 0 32 32"><rect x="7" y="14" width="18" height="13" rx="3" fill="currentColor" fill-opacity=".14" stroke="currentColor" stroke-width="2.2"/><path d="M11 14v-3.4a5 5 0 0 1 10 0V14" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/><circle cx="16" cy="20.4" r="1.9" fill="currentColor"/></symbol>
<symbol id="g-choice" viewBox="0 0 32 32"><path d="M4.6 8.6h4.2M4.6 16h4.2M4.6 23.4h4.2" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/><path d="M12.6 8.6h14.8M12.6 16h14.8M12.6 23.4h14.8" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" opacity=".55"/><circle cx="24.6" cy="8.6" r="2.6" fill="currentColor"/></symbol>
<symbol id="g-fill" viewBox="0 0 32 32"><rect x="4.6" y="6" width="22.8" height="20" rx="3.2" fill="currentColor" fill-opacity=".10" stroke="currentColor" stroke-width="2.2"/><path d="M9 12.4h9" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/><path d="M9 19.6h14" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" opacity=".5"/><path d="M20.4 11v2.8" stroke="currentColor" stroke-width="3.2" stroke-linecap="round"/></symbol>
<symbol id="g-order" viewBox="0 0 32 32"><rect x="4.4" y="9" width="6.4" height="6.4" rx="1.8" fill="currentColor" fill-opacity=".2" stroke="currentColor" stroke-width="2"/><rect x="12.8" y="16.6" width="6.4" height="6.4" rx="1.8" fill="none" stroke="currentColor" stroke-width="2"/><rect x="21.2" y="9" width="6.4" height="6.4" rx="1.8" fill="none" stroke="currentColor" stroke-width="2"/><path d="M9 20.4l3 2.6M23 16.6l-2.6-2.6" stroke="currentColor" stroke-width="2" stroke-linecap="round" opacity=".6"/></symbol>
<symbol id="g-write" viewBox="0 0 32 32"><path d="M5 24.4h22" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" opacity=".5"/><path d="M7.4 20.6l1-4.4L20 4.8a1.9 1.9 0 0 1 2.7 0l.9.9a1.9 1.9 0 0 1 0 2.7L11.8 19.8z" fill="currentColor" fill-opacity=".16" stroke="currentColor" stroke-width="2.1" stroke-linejoin="round"/><path d="M18.6 7.4l3.4 3.4" stroke="currentColor" stroke-width="2.1" stroke-linecap="round"/></symbol>
<symbol id="g-import" viewBox="0 0 32 32"><path d="M16 5v13" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/><path d="M10.6 13.4 16 18.8l5.4-5.4" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/><path d="M6 21.4v3.2A2.4 2.4 0 0 0 8.4 27h15.2a2.4 2.4 0 0 0 2.4-2.4v-3.2" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/></symbol>
</svg>'''

SYMBOLS = _BASE + EXTRA

SB = '<div class="statusbar"><span>09:12</span><span>5G · 92%</span></div>'

CSS = '''
html{font-size:20px}
*{box-sizing:border-box}
body{margin:0;width:2560px;height:1600px;font-family:"Noto Sans CJK SC","Microsoft YaHei",sans-serif;background:#EFE4D5}
.screen{width:2560px;height:1600px;background:#FFF8EC;position:relative;overflow:hidden}
.withrail .statusbar{padding-left:11.6rem}
.statusbar{height:2.4rem;display:flex;align-items:center;justify-content:space-between;padding:0 3.2rem;font-size:1.2rem;color:#7C6A58}
.row{display:flex}.col{display:flex;flex-direction:column}
.card{background:#fff;border:.18rem solid #F6D8C0;border-radius:2.4rem;box-shadow:0 .5rem 0 #F7E3D2,0 .8rem 1.6rem rgba(200,140,90,.10)}
.btn{background:linear-gradient(180deg,#FF9558,#FF7A3C);color:#fff;border-radius:99rem;display:flex;align-items:center;justify-content:center;font-weight:800;box-shadow:0 .55rem 0 #E0631F,0 .9rem 1.4rem rgba(224,99,31,.22)}
.btn2{background:#fff;border:.18rem solid #F6D8C0;border-radius:99rem;display:flex;align-items:center;justify-content:center;font-weight:800;color:#8A6A55;box-shadow:0 .55rem 0 #F0DBC6}
.h1{font-size:4.2rem;font-weight:800;color:#4A3428;line-height:1.08;letter-spacing:-.05rem}
.sect{font-size:2.1rem;font-weight:800;color:#4A3428;letter-spacing:-.02rem}
.sub{font-size:1.4rem;color:#9C8271;line-height:1.5}
.small{font-size:1.3rem;color:#9A8676}
.micro{font-size:1.2rem;color:#A08573}
.pill{display:flex;align-items:center;gap:.6rem;background:#fff;border:.18rem solid #F6D8C0;border-radius:99rem;height:4.4rem;padding:0 1.4rem;font-size:1.35rem;font-weight:700;color:#4A3428;white-space:nowrap}
.ic22{width:2.2rem;height:2.2rem}.ic26{width:2.6rem;height:2.6rem}.ic30{width:3rem;height:3rem}.ic34{width:3.4rem;height:3.4rem}
.iconbtn{width:4.4rem;height:4.4rem;border-radius:99rem;background:#fff;border:.18rem solid #F6D8C0;box-shadow:0 .3rem 0 #F7E3D2;display:flex;align-items:center;justify-content:center;color:#8A6A55;flex:none}
.searchbar{height:5.6rem;border-radius:1.8rem;background:#fff;border:.16rem solid #F6D8C0;box-shadow:0 .45rem 0 #F7E3D2,0 .7rem 1.4rem rgba(200,140,90,.10);display:flex;align-items:center;gap:1.2rem;padding:0 1.8rem;font-size:1.6rem;color:#B49B87}
.vrow{display:flex;align-items:center;gap:1.4rem;padding:1.05rem 0;border-bottom:.12rem solid #F4E6D9}
.vrow:last-child{border-bottom:none}
.word{font-size:2.2rem;font-weight:800;color:#4A3428;letter-spacing:-.02rem}
.ipa{font-size:1.3rem;color:#B49B87}
.def{font-size:1.55rem;color:#8A6A55;margin-top:.2rem;line-height:1.4}
.rail{position:absolute;left:0;top:0;bottom:0;width:9rem;background:#fff;border-right:.16rem solid #F6D8C0;display:flex;flex-direction:column;align-items:center;padding-top:4.4rem;gap:2.2rem}
.rail .item{display:flex;flex-direction:column;align-items:center;gap:.5rem;font-size:1.15rem;color:#9A8676}
.rail .item.on{color:#FF7A3C;font-weight:800}
.main{position:absolute;left:9rem;right:0;top:2.4rem;bottom:0;padding:2.2rem 3.2rem 2.6rem;display:flex;gap:2rem}
.main.full{left:0}
.colL{flex:1.45;display:flex;flex-direction:column;min-width:0;overflow:hidden}
.colR{flex:1;display:flex;flex-direction:column;gap:1.4rem;min-width:0}
.overlay{position:absolute;inset:0;background:rgba(58,38,24,.46);display:flex;align-items:center;justify-content:center}
.bg{position:absolute;inset:0}
.bg{overflow:hidden}
.bg .wrap{position:absolute;inset:0;filter:blur(.12rem)}
.overlay>.dlg{position:absolute;top:50%;left:50%;transform:translate(-50%,-50%);margin:0}
.sheet{position:absolute;left:0;right:0;bottom:0;margin:0;background:#FFFBF4;border-top:.18rem solid #F6D8C0;border-radius:3.2rem 3.2rem 0 0;padding-bottom:2.2rem;box-shadow:0 -1rem 3rem rgba(80,50,30,.18)}
'''

RAIL_ITEMS = [("home", "首页"), ("book", "词书"), ("chart", "报告"), ("gear", "设置")]


def rail(active=0):
    h = '<div class="rail">'
    for i, (k, label) in enumerate(RAIL_ITEMS):
        cls = "item on" if i == active else "item"
        h += f'<div class="{cls}"><svg style="width:2.4rem;height:2.4rem"><use href="#i-{k}"/></svg><span>{label}</span></div>'
    return h + '</div>'


def page(name, title, body, active=None, immersive=False):
    doc = f'''<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><title>{title}</title>
<style>{CSS}</style></head>
<body><div class="screen{' withrail' if not immersive else ''}">
{SYMBOLS}
{SB}
{'' if immersive else rail(-1 if active is None else active)}
<div class="main{' full' if immersive else ''}">
{body}
</div>
</div></body></html>'''
    open(f'{name}.html', 'w', encoding='utf-8').write(doc)
    print('ok', name)


def popup(name, title, layer, bg_name, sheet=False):
    h = open(f'{bg_name}.html', encoding='utf-8').read()
    i = h.index('<div class="main')
    j = h.index('</div>\n</div></body>')
    bg = h[i:j] + '</div>'
    doc = f'''<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><title>{title}</title>
<style>{CSS}</style></head>
<body><div class="screen withrail">
{SYMBOLS}
<div class="bg"><div class="wrap">{SB}{bg}</div></div>
<div class="overlay">
{layer}
</div>
</div></body></html>'''
    open(f'{name}.html', 'w', encoding='utf-8').write(doc)
    print('ok', name)


def backbar(t, extra=''):
    return f'''<div class="row" style="align-items:center;gap:1.4rem;height:5.4rem">
  <div class="iconbtn"><svg class="ic22"><use href="#i-back"/></svg></div>
  <div style="font-size:2.8rem;font-weight:800;color:#4A3428;letter-spacing:-.02rem">{t}</div>
  <div style="flex:1"></div>{extra}
</div>'''


def bookcard(title, tag, tag_on, meta, pct, hint, hint_on=True, hl=False):
    bar = 'linear-gradient(90deg,#FF9558,#FF7A3C)' if tag_on else '#F0C09A'
    tagstyle = ('background:#FFEFE0;border:.12rem solid #F7D3B8;color:#E0631F' if tag_on
                else 'background:#F4F0EA;border:.12rem solid #E6DACC;color:#9A8676')
    card_extra = 'border-color:#FFC79E;box-shadow:0 .45rem 0 #FBC49B,0 .8rem 1.6rem rgba(224,99,31,.14);' if hl else ''
    return f'''<div class="card" style="padding:1.4rem 1.8rem;{card_extra}">
  <div class="row" style="align-items:flex-start;gap:1.4rem">
    <div style="width:1rem;height:6.4rem;border-radius:99rem;background:{bar if tag_on else '#EFE2D4'};flex:none;margin-top:.3rem"></div>
    <div class="col" style="flex:1;gap:.5rem">
      <div class="row" style="align-items:center;gap:1rem">
        <div style="font-size:2.15rem;font-weight:800;color:#4A3428;letter-spacing:-.02rem">{title}</div>
        <div style="{tagstyle};height:2.9rem;padding:0 1rem;border-radius:99rem;font-size:1.15rem;font-weight:800;display:flex;align-items:center">{tag}</div>
      </div>
      <div class="small" style="color:#9A8676">{meta}</div>
      <div style="height:1rem;border-radius:99rem;background:#F6E3D4;overflow:hidden;margin-top:.2rem">
        <div style="width:{pct}%;height:100%;border-radius:99rem;background:{bar}"></div>
      </div>
      <div class="row" style="justify-content:space-between;align-items:center;margin-top:.4rem">
        <div style="font-size:1.25rem;color:{'#E0631F' if hint_on else '#A08573'};font-weight:700">{hint}</div>
        <div class="row" style="align-items:center;gap:.3rem;font-size:1.4rem;font-weight:800;color:{'#E0631F' if hint_on else '#B49B87'}">查词<svg class="ic22"><use href="#i-chev"/></svg></div>
      </div>
    </div>
  </div>
</div>'''


def wrow(w, ipa, dfn, right):
    return f'''<div class="vrow">
  <div class="col" style="flex:1;min-width:0">
    <div class="row" style="align-items:baseline;gap:.8rem"><span class="word">{w}</span><span class="ipa">{ipa}</span></div>
    <div class="def">{dfn}</div>
  </div>
  <div style="flex:none">{right}</div>
</div>'''


def star():
    return '<div style="color:#C9B4A2"><svg class="ic26" viewBox="0 0 24 24"><use href="#i-star"/></svg></div>'

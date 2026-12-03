# -*- coding: utf-8 -*-
"""生成 v15 其余页面/弹层 HTML（统一规范，1rem=10dp，1080x2400）"""
import os

SB = '<div class="statusbar"><span>09:12</span><span>5G · 92%</span></div>'

CSS = '''
html{font-size:27.5px}
*{box-sizing:border-box}
body{margin:0;width:1080px;height:2400px;font-family:"Noto Sans CJK SC","Microsoft YaHei",sans-serif;background:#EFE4D5}
.screen{width:1080px;height:2400px;background:#FFF8EC;position:relative;overflow:hidden}
.statusbar{height:2.6rem;display:flex;align-items:center;justify-content:space-between;padding:0 2rem;font-size:1.4rem;color:#7C6A58}
.pad{padding:0 2rem}
.row{display:flex}
.col{display:flex;flex-direction:column}
.card{background:#fff;border:.18rem solid #F6D8C0;border-radius:2.4rem;box-shadow:0 .5rem 0 #F7E3D2,0 .8rem 1.6rem rgba(200,140,90,.10)}
.btn{background:linear-gradient(180deg,#FF9558,#FF7A3C);color:#fff;border-radius:99rem;display:flex;align-items:center;justify-content:center;font-weight:800;box-shadow:0 .55rem 0 #E0631F,0 .9rem 1.4rem rgba(224,99,31,.22)}
.btn2{background:#fff;border:.16rem solid #F6D8C0;border-radius:99rem;display:flex;align-items:center;justify-content:center;font-weight:800;color:#8A6A55;box-shadow:0 .55rem 0 #F0DBC6}
.h1{font-size:4rem;font-weight:800;color:#4A3428;line-height:1.1;letter-spacing:-.04rem}
.pill{display:flex;align-items:center;gap:.5rem;background:#fff;border:.16rem solid #F6D8C0;border-radius:99rem;height:4.4rem;padding:0 1.4rem;font-size:1.35rem;font-weight:700;color:#4A3428;white-space:nowrap}
.iconbtn{width:4.6rem;height:4.6rem;border-radius:99rem;background:#fff;border:.16rem solid #F6D8C0;box-shadow:0 .3rem 0 #F7E3D2;display:flex;align-items:center;justify-content:center;color:#8A6A55;flex:none}
.tag{height:3rem;padding:0 1rem;border-radius:99rem;background:#FFEFE0;border:.12rem solid #F7D3B8;color:#E0631F;font-size:1.2rem;font-weight:800;display:flex;align-items:center;white-space:nowrap}
#content{position:absolute;left:0;right:0;top:2.6rem;bottom:7.6rem;display:flex;flex-direction:column}
#content.full{bottom:0}
.nav{position:absolute;left:0;right:0;bottom:0;height:7.6rem;background:#fff;border-top:.18rem solid #F6D8C0;display:flex;align-items:center;justify-content:space-around;padding:.2rem 1rem 0}
.navitem{display:flex;flex-direction:column;align-items:center;gap:.5rem;font-size:1.5rem;color:#9A8676;width:11rem}
.navitem.on{color:#FF7A3C;font-weight:800}
.backbar{display:flex;align-items:center;gap:1.2rem;height:6rem}
.backbar .t{font-size:2.2rem;font-weight:800;color:#4A3428;letter-spacing:-.02rem}
.sub{font-size:1.35rem;color:#9C8271;line-height:1.5}
.sect{font-size:2rem;font-weight:800;color:#4A3428}
.listcard{flex:1;overflow:hidden;padding:0 1.7rem}
.vrow{display:flex;align-items:center;gap:1.2rem;padding:1.35rem 0;border-bottom:.12rem solid #F4E6D9}
.vrow:last-child{border-bottom:none}
.word{font-size:2rem;font-weight:800;color:#4A3428;letter-spacing:-.02rem}
.ipa{font-size:1.25rem;color:#B49B87}
.def{font-size:1.4rem;color:#8A6A55;margin-top:.25rem;line-height:1.45}
.overlay{position:absolute;inset:0;background:rgba(58,38,24,.46);display:flex;align-items:center;justify-content:center}
.bg{position:absolute;inset:0}
.bg .wrap{filter:blur(.1rem)}
.overlay>.card{position:absolute;top:50%;left:50%;transform:translate(-50%,-50%);margin:0}
'''

SYMBOLS = '''<svg style="display:none">
<symbol id="i-home" viewBox="0 0 24 24"><path d="M4 11 12 4l8 7v8a1 1 0 0 1-1 1h-4v-5h-6v5H5a1 1 0 0 1-1-1z" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linejoin="round"/></symbol>
<symbol id="i-book" viewBox="0 0 24 24"><path d="M4 5.5A2 2 0 0 1 6 4h5v15H6A2 2 0 0 0 4 21zM20 5.5A2 2 0 0 0 18 4h-5v15h5A2 2 0 0 1 20 21z" fill="none" stroke="currentColor" stroke-width="1.7"/></symbol>
<symbol id="i-chart" viewBox="0 0 24 24"><path d="M4 20V10M10 20V6M16 20v-7M22 20H2" fill="none" stroke="currentColor" stroke-width="1.7"/></symbol>
<symbol id="i-gear" viewBox="0 0 24 24"><circle cx="12" cy="12" r="3.2" fill="none" stroke="currentColor" stroke-width="1.7"/><path d="M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M18.4 5.6l-2.1 2.1M7.7 16.3L5.6 18.4" stroke="currentColor" stroke-width="1.7"/></symbol>
<symbol id="i-back" viewBox="0 0 24 24"><path d="M15 5l-7 7 7 7" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/></symbol>
<symbol id="i-chev" viewBox="0 0 24 24"><path d="M9 5l7 7-7 7" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/></symbol>
<symbol id="i-star" viewBox="0 0 24 24"><path d="M12 3.5l2.6 5.6 6.1.7-4.6 4.1 1.3 6-5.4-3.1-5.4 3.1 1.3-6-4.6-4.1 6.1-.7z" fill="none" stroke="currentColor" stroke-width="1.8"/></symbol>
<symbol id="i-x" viewBox="0 0 24 24"><path d="M7 7l10 10M17 7L7 17" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/></symbol>
<symbol id="i-check" viewBox="0 0 24 24"><path d="M5 12.8l4.6 4.4L19 6.6" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/></symbol>
<symbol id="g-search" viewBox="0 0 32 32"><circle cx="14" cy="14" r="8.4" fill="none" stroke="currentColor" stroke-width="2.6"/><path d="M20.4 20.4 27 27" stroke="currentColor" stroke-width="2.8" stroke-linecap="round"/></symbol>
<symbol id="g-wrong" viewBox="0 0 32 32"><path d="M7 6.4A1.6 1.6 0 0 1 8.6 4.8h14.8a1.6 1.6 0 0 1 1.6 1.6v18.4a1.6 1.6 0 0 1-1.6 1.6H8.6A1.6 1.6 0 0 1 7 24.8z" fill="currentColor" fill-opacity=".16" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round"/><path d="M7 10.4h5.4M7 14.6h5.4M7 18.8h5.4" stroke="currentColor" stroke-width="2" stroke-linecap="round" opacity=".55"/><path d="M17.6 11.2l5.4 5.4M23 11.2l-5.4 5.4" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"/></symbol>
<symbol id="g-fav" viewBox="0 0 32 32"><path d="M6.4 5.6A1.6 1.6 0 0 1 8 4h16a1.6 1.6 0 0 1 1.6 1.6v22.2L16 22.2l-9.6 5.6z" fill="currentColor" fill-opacity=".14" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round"/><path d="M16 8.6l1.9 3.9 4.3.6-3.1 3 .7 4.3-3.8-2-3.8 2 .7-4.3-3.1-3 4.3-.6z" fill="currentColor"/></symbol>
<symbol id="g-speaker" viewBox="0 0 32 32"><path d="M6 12.6h4.2L16 7.4v17.2l-5.8-5.2H6z" fill="currentColor" fill-opacity=".2" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round"/><path d="M20 11.6c1.9 1.2 3 3 3 4.9s-1.1 3.7-3 4.9" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/><path d="M23.4 8.2c3 2 4.6 4.9 4.6 8.3s-1.6 6.3-4.6 8.3" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/></symbol>
<symbol id="g-badge" viewBox="0 0 32 32"><circle cx="16" cy="13" r="8" fill="currentColor" fill-opacity=".16" stroke="currentColor" stroke-width="2.2"/><path d="M11.4 19.6L9 28l7-3.6L23 28l-2.4-8.4" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round"/><path d="M16 8.8l1.5 3.1 3.4.5-2.5 2.4.6 3.4-3-1.6-3 1.6.6-3.4-2.5-2.4 3.4-.5z" fill="currentColor"/></symbol>
<symbol id="g-clock" viewBox="0 0 32 32"><circle cx="16" cy="16" r="11" fill="currentColor" fill-opacity=".12" stroke="currentColor" stroke-width="2.4"/><path d="M16 9.5V16l4.4 2.6" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/></symbol>
<symbol id="g-pencil" viewBox="0 0 32 32"><path d="M6 26l1.2-5.2L21.4 6.6a2.2 2.2 0 0 1 3.1 0l1 1a2.2 2.2 0 0 1 0 3.1L11.2 24.8z" fill="currentColor" fill-opacity=".14" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round"/><path d="M19 9l4 4M6 26l5.2-1.2" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/></symbol>
<symbol id="g-copy" viewBox="0 0 32 32"><rect x="8" y="8" width="16" height="18" rx="2.6" fill="currentColor" fill-opacity=".12" stroke="currentColor" stroke-width="2.2"/><path d="M12 8V6.4A1.4 1.4 0 0 1 13.4 5H24a1.4 1.4 0 0 1 1.4 1.4V21" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/></symbol>
<symbol id="g-minus" viewBox="0 0 32 32"><circle cx="16" cy="16" r="10.5" fill="none" stroke="currentColor" stroke-width="2.2"/><path d="M11 16h10" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/></symbol>
<symbol id="g-chart" viewBox="0 0 32 32"><path d="M6 26V14M13 26V8M20 26v-8M27 26V11" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"/></symbol>
<symbol id="g-sun" viewBox="0 0 32 32"><circle cx="16" cy="16" r="6" fill="currentColor" fill-opacity=".18" stroke="currentColor" stroke-width="2.2"/><path d="M16 4v3M16 25v3M4 16h3M25 16h3M7.5 7.5l2.1 2.1M22.4 22.4l2.1 2.1M24.5 7.5l-2.1 2.1M9.6 22.4l-2.1 2.1" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/></symbol>
<symbol id="g-image" viewBox="0 0 32 32"><rect x="5" y="7" width="22" height="18" rx="3.2" fill="currentColor" fill-opacity=".14" stroke="currentColor" stroke-width="2.2"/><circle cx="12" cy="13.4" r="2.2" fill="currentColor"/><path d="M7.6 22.4l6-6.2 4.4 4.4 3.2-3 3.6 4.8" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/></symbol>
<symbol id="g-grid" viewBox="0 0 32 32"><rect x="5.6" y="6" width="8.6" height="8.6" rx="2.2" fill="currentColor" fill-opacity=".16" stroke="currentColor" stroke-width="2.2"/><rect x="17.8" y="6" width="8.6" height="8.6" rx="2.2" fill="none" stroke="currentColor" stroke-width="2.2"/><rect x="5.6" y="17.4" width="8.6" height="8.6" rx="2.2" fill="none" stroke="currentColor" stroke-width="2.2"/><rect x="17.8" y="17.4" width="8.6" height="8.6" rx="2.2" fill="currentColor" fill-opacity=".16" stroke="currentColor" stroke-width="2.2"/></symbol>
<symbol id="g-shuffle" viewBox="0 0 32 32"><rect x="5" y="6" width="9" height="9" rx="2.4" fill="currentColor" fill-opacity=".16" stroke="currentColor" stroke-width="2.2"/><rect x="18" y="6" width="9" height="9" rx="2.4" fill="none" stroke="currentColor" stroke-width="2.2"/><rect x="5" y="18" width="9" height="9" rx="2.4" fill="none" stroke="currentColor" stroke-width="2.2"/><rect x="18" y="18" width="9" height="9" rx="2.4" fill="currentColor" fill-opacity=".16" stroke="currentColor" stroke-width="2.2"/></symbol>
<symbol id="g-syllable" viewBox="0 0 32 32"><rect x="5" y="7" width="11" height="5" rx="2.2" fill="currentColor" fill-opacity=".2" stroke="currentColor" stroke-width="2"/><rect x="18" y="7" width="9" height="5" rx="2.2" fill="none" stroke="currentColor" stroke-width="2"/><rect x="5" y="14" width="6" height="5" rx="2.2" fill="none" stroke="currentColor" stroke-width="2"/><rect x="13" y="14" width="14" height="5" rx="2.2" fill="currentColor" fill-opacity=".2" stroke="currentColor" stroke-width="2"/><rect x="5" y="21" width="8" height="5" rx="2.2" fill="none" stroke="currentColor" stroke-width="2"/><rect x="15" y="21" width="12" height="5" rx="2.2" fill="none" stroke="currentColor" stroke-width="2"/></symbol>
<symbol id="g-leaf" viewBox="0 0 32 32"><path d="M25 6C15 6 7 11 7 20c0 3 2 5 5 5 9 0 13-8 13-19z" fill="currentColor" fill-opacity=".16" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round"/><path d="M8 27C11 20 16 15 23 11" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/></symbol>
</svg>'''

NAV_ITEMS = [("home", "首页"), ("book", "词书"), ("chart", "报告"), ("gear", "设置")]


def nav(active=1):
    h = '<div class="nav">'
    for i, (k, label) in enumerate(NAV_ITEMS):
        cls = "navitem on" if i == active else "navitem"
        h += f'<div class="{cls}"><svg style="width:2.6rem;height:2.6rem"><use href="#i-{k}"/></svg><span>{label}</span></div>'
    return h + '</div>'


def page(name, title, body, active=None, full=True):
    h = f'''<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><title>v15 {title}</title>
<style>{CSS}</style></head>
<body><div class="screen">
{SYMBOLS}
{SB}
<div id="content" class="{'full' if full else ''}">
{body}
</div>
{nav(active) if active is not None else ''}
</div></body></html>'''
    open(f'{name}.html', 'w', encoding='utf-8').write(h)
    print('ok', name)


def backbar(t):
    return f'''<div class="pad backbar"><div class="iconbtn"><svg style="width:2.4rem;height:2.4rem"><use href="#i-back"/></svg></div><div class="t">{t}</div></div>'''


def popup(name, title, layer, bg_name):
    h = open(f'{bg_name}.html', encoding='utf-8').read()
    i = h.index('<div id="content"')
    j = h.index('<div class="nav">') if '<div class="nav">' in h else h.index('</div></body>')
    bg = h[i:j] + '</div>'
    doc = f'''<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><title>v15 {title}</title>
<style>{CSS}</style></head>
<body><div class="screen">
{SYMBOLS}
<div class="bg"><div class="wrap">{SB}{bg}</div></div>
<div class="overlay">
{layer}
</div>
</div></body></html>'''
    open(f'{name}.html', 'w', encoding='utf-8').write(doc)
    print('ok', name)

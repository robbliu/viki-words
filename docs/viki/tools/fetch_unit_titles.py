import re, json, pathlib, urllib.request
UA={"User-Agent":"Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/120 Safari/537.36"}
SLUG={"BJ-1A":"yishang","BJ-1B":"yixia","BJ-2A":"ershang","BJ-2B":"erxia","BJ-3A":"sanshang","BJ-3B":"sanxia",
      "BJ-4A":"sishang","BJ-4B":"sixia","BJ-5A":"wushang","BJ-5B":"wuxia","BJ-6A":"liushang"}
out={}
for code,slug in SLUG.items():
    titles=[]
    for i in range(1,10):
        url=f"https://yyld.51jiaoxi.com/{slug}/bjb_danyuan{i:02d}.html"
        try:
            page=urllib.request.urlopen(urllib.request.Request(url,headers=UA),timeout=15).read().decode('utf-8','ignore')
        except Exception:
            break
        m=re.search(r"北京版[^\"<>]*?Unit\s+[A-Za-z ]+?[^\"<\n]*课文朗读音频",page)
        if not m: break
        t=re.sub(r"课文朗读音频","",m.group(0)).replace(f"北京版","").strip()
        titles.append(t)
    out[code]=titles
pathlib.Path('wordbank/raw/unit_titles.json').write_text(json.dumps(out,ensure_ascii=False,indent=1),encoding='utf-8')
for k,v in out.items(): print(k, len(v), v)

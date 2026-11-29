"""给北京版词表补音节（Syllable 字段）。

策略：pyphen(en_US) 断字做基线；人工校对表覆盖小学词表里 pyphen 明显错的词
（如 ruler→ru-ler、tiger→ti-ger、rainy→rain-y）。短语按空格/连字符拆 token 后各自断字。
输出：wordbank/_syllables_bj.json（原词 → 音节）+ dist/BJ-音节表.csv（按册）。
"""
import csv, json, re, sys
from pathlib import Path
import pyphen

ROOT = Path(__file__).resolve().parent.parent
DIC = pyphen.Pyphen(lang='en_US')

# 人工校订（pyphen 只会“断行”，不少小学词断错或不断）
MANUAL = {
    'ruler': 'ru-ler', 'eraser': 'e-ras-er', 'tiger': 'ti-ger', 'sweater': 'sweat-er',
    'rainy': 'rain-y', 'windy': 'wind-y', 'cloudy': 'cloud-y', 'snowy': 'snow-y',
    'healthy': 'health-y', 'heavy': 'heav-y', 'lucky': 'luck-y', 'study': 'stud-y',
    'eighty': 'eight-y', 'thirsty': 'thirs-ty', 'April': 'A-pril', 'evening': 'eve-ning',
    'eleven': 'e-lev-en', 'cousin': 'cous-in', 'singer': 'sing-er', 'trousers': 'trou-sers',
    'colour': 'col-our', 'favourite': 'fav-our-ite', 'opera': 'op-er-a', 'dessert': 'des-sert',
    'fifty': 'fif-ty', 'again': 'a-gain', 'tired': 'tir-ed', 'kitchen': 'kit-chen',
    'email': 'e-mail', 'helper': 'help-er', 'poster': 'post-er', 'Paris': 'Par-is',
    'Italy': 'It-a-ly', 'Venice': 'Ven-ice', 'British': 'Brit-ish', 'medal': 'med-al',
    'Olympics': 'O-lym-pics', 'method': 'meth-od', 'medicine': 'med-i-cine',
    'minute': 'min-ute', 'farmer': 'farm-er', 'palace': 'pal-ace', 'stranger': 'stran-ger',
    'banana': 'ba-na-na', 'bananas': 'ba-na-nas', 'orange': 'or-ange', 'oranges': 'or-an-ges',
    'flowers': 'flow-ers', 'flower': 'flow-er', 'watermelon': 'wa-ter-mel-on',
    'noodles': 'noo-dles', 'apples': 'ap-ples', 'birthday': 'birth-day',
    'Excuse': 'Ex-cuse', 'because': 'be-cause', 'beautiful': 'beau-ti-ful',
    'comfortable': 'com-fort-able', 'scientist': 'sci-en-tist', 'stomachache': 'stom-ach-ache',
    'chopsticks': 'chop-sticks', 'butterfly': 'but-ter-fly', 'ice-skating': 'ice-skat-ing',
    'classroom': 'class-room', 'schoolbag': 'school-bag', 'grandma': 'grand-ma',
    'grandpa': 'grand-pa', 'pencil': 'pen-cil', 'family': 'fam-i-ly', 'mother': 'moth-er',
    'father': 'fa-ther', 'sister': 'sis-ter', 'brother': 'broth-er', 'seven': 'sev-en',
    'panda': 'pan-da', 'rabbit': 'rab-bit', 'elephant': 'ele-phant', 'monkey': 'mon-key',
    'Monday': 'Mon-day', 'Tuesday': 'Tues-day', 'Wednesday': 'Wednes-day',
    'Thursday': 'Thurs-day', 'Friday': 'Fri-day', 'Saturday': 'Sat-ur-day', 'Sunday': 'Sun-day',
    'summer': 'sum-mer', 'winter': 'win-ter', 'autumn': 'au-tumn', 'sunny': 'sun-ny',
    'January': 'Jan-u-ary', 'February': 'Feb-ru-ary', 'July': 'Ju-ly', 'August': 'Au-gust',
    'September': 'Sep-tem-ber', 'October': 'Oc-to-ber', 'November': 'No-vem-ber',
    'December': 'De-cem-ber', 'about': 'a-bout', 'around': 'a-round', 'aloud': 'a-loud',
    'afraid': 'a-fraid', 'today': 'to-day', 'tonight': 'to-night', 'weekend': 'week-end',
    'football': 'foot-ball', 'basketball': 'bas-ket-ball', 'ping-pong': 'ping-pong',
    'jiaozi': 'jiao-zi', 'Naadam': 'Na-dam', 'Pigsy': 'Pig-sy', 'Lingling': 'Ling-ling',
    'Great': 'Great', 'Wall': 'Wall', 'China': 'Chi-na', 'Chinese': 'Chi-nese',
    'English': 'Eng-lish', 'Festival': 'Fes-ti-val', 'Happy': 'Hap-py',
    'forty': 'for-ty', 'twenty': 'twen-ty', 'thirty': 'thir-ty', 'sixty': 'six-ty',
    'seventy': 'sev-en-ty', 'ninety': 'nine-ty', 'hundred': 'hun-dred',
    'thousand': 'thou-sand', 'morning': 'morn-ing', 'afternoon': 'af-ter-noon',
    'homework': 'home-work', 'playground': 'play-ground', 'classmate': 'class-mate',
    'grandmother': 'grand-moth-er', 'grandfather': 'grand-fa-ther', 'holiday': 'hol-i-day',
    'library': 'li-brary', 'vegetable': 'veg-e-ta-ble', 'restaurant': 'res-tau-rant',
    'cinema': 'cin-e-ma', 'museum': 'mu-se-um', 'hospital': 'hos-pi-tal',
    'supermarket': 'su-per-mar-ket', 'dictionary': 'dic-tion-ary', 'umbrella': 'um-brel-la',
}

SENTENCE_WORD_LIMIT = 3  # 超过 3 个词的句子不做音节


def syllabify_token(tok: str) -> str:
    core = re.sub(r"[^A-Za-z']", '', tok)
    if not core:
        return tok
    if core in MANUAL:
        split = MANUAL[core]
    else:
        split = DIC.inserted(core) or core
    start = tok.find(core)
    return tok[:start] + split + tok[start + len(core):]


def syllabify(word: str) -> str:
    if len(word.split()) > SENTENCE_WORD_LIMIT:
        return ''
    if word in MANUAL:
        return MANUAL[word]
    parts = re.split(r'([ \-])', word)
    return ''.join(p if p in (' ', '-', '') else syllabify_token(p) for p in parts)


def main() -> int:
    rows = list(csv.DictReader(open(ROOT / 'dist/BJ-全册词表.csv', encoding='utf-8-sig')))
    out = {}
    for r in rows:
        w = r['单词'].strip()
        if w not in out:
            out[w] = syllabify(w)
    (ROOT / 'wordbank/_syllables_bj.json').write_text(
        json.dumps(out, ensure_ascii=False, indent=1), encoding='utf-8')
    with open(ROOT / 'dist/BJ-音节表.csv', 'w', encoding='utf-8-sig', newline='') as f:
        wr = csv.writer(f)
        wr.writerow(['册', '单词', '音节', '来源'])
        for r in rows:
            w = r['单词'].strip()
            src = 'manual' if (w in MANUAL or w.split()[0] in MANUAL) else 'pyphen'
            wr.writerow([r['册'], w, out[w], src])
    filled = sum(1 for v in out.values() if v)
    print(f'words={len(out)} filled={filled} empty={len(out)-filled}')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())

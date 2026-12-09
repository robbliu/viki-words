"""更严格的英语音节切分：双元音算一个核，边界按合法 onset 簇决定。

- 双元音 aɪ / eɪ / ɔɪ / aʊ / oʊ / ɪə 不再被劈成两个音节；
- 辅音簇不再整簇塞给后一个音节，而是取最长合法英语 onset，其余留作前音节 coda
  （mpɹ -> m|pɹ，nv -> n|v，ɹg -> ɹ|g，tʃ -> |tʃ）；
- 重音符号留在音节里，不改音节边界。
"""
BASE_VOWELS = set("aeiouyæɑɒɔəɜɛɪʊʌɐɞɘɵɤɨʉɯᵻɚɝ")
MODIFIERS = set("ːˑ̃ʰʷ")
GLIDES = set("ɪʊiu")
STRESS = set("ˈˌ")

# 合法性判定用 ASCII 归一
NORM = {"ɹ": "r", "ɡ": "g", "ɾ": "r", "tʃ": "#", "dʒ": "$", "ʃ": "S", "ʒ": "Z",
        "θ": "T", "ð": "D", "ŋ": "N", "ɦ": "h", "ʲ": "j"}

ONSET1 = set("bcdfghjklmnpqrstvwxyzSZT DN#$".replace(" ", ""))
ONSET2 = set("""bl br cl cr dr fl fr gl gr pl pr tr T S#
shr chr thr spr str skr spl skl skw squ
pj kj bj mj fj vj hj sp st sk sm sn sl sw tw kw""".split())
ONSET3 = set("spr str skr spl skl skw".split())


def _norm(cons):
    s = "".join(cons)
    for k, v in NORM.items():
        s = s.replace(k, v)
    return s


def _legal(cons):
    s = _norm(cons)
    if len(s) == 1:
        return s in ONSET1
    if len(s) == 2:
        return s in ONSET2
    if len(s) == 3:
        return s in ONSET3
    return False


def to_units(ph):
    units = []
    stress = ""
    i = 0
    while i < len(ph):
        c = ph[i]
        if c in STRESS:
            stress += c
            i += 1
            continue
        if c in BASE_VOWELS:
            k = i + 1
            while k < len(ph) and ph[k] in MODIFIERS:
                k += 1
            while k < len(ph) and ph[k] in GLIDES:
                k += 1
                while k < len(ph) and ph[k] in MODIFIERS:
                    k += 1
            units.append(("V", stress, ph[i:k]))
            stress = ""
            i = k
            continue
        if ph[i:i + 2] in ("tʃ", "dʒ"):
            units.append(("C", ph[i:i + 2]))
            stress = ""
            i += 2
            continue
        units.append(("C", c))
        stress = ""
        i += 1
    if stress:
        units.append(("C", stress))
    return units


def split_syllables(ph):
    units = to_units(ph)
    vidx = [n for n, u in enumerate(units) if u[0] == "V"]
    if len(vidx) <= 1:
        return [ph]
    starts = [0]
    for a, b in zip(vidx, vidx[1:]):
        cons = [u[1] for u in units[a + 1:b] if u[0] == "C"]
        cons = [c for c in cons if c not in STRESS]
        n = len(cons)
        onset = 0
        for take in range(n, 0, -1):
            if _legal(cons[n - take:]):
                onset = take
                break
        starts.append(b - onset)
    bounds = starts + [len(units)]
    # 词尾弱音节（-ən / -əl / -ə）把它的单个 onset 辅音回给前一个音节
    if len(bounds) > 2:
        tail = "".join((u[1] + u[2]) if u[0] == "V" else u[1] for u in units[bounds[-2]:bounds[-1]])
        core = tail.replace("ˈ", "").replace("ˌ", "")
        if len(core) == 3 and core[0] in "lmnr" and core[1:] in ("ən", "əl", "ə", "ᵻn"):
            bounds[-2] += 1
    out = []
    for s, e in zip(bounds, bounds[1:]):
        seg = "".join((u[1] + u[2]) if u[0] == "V" else u[1] for u in units[s:e])
        seg = seg.replace("ɾ", "t")
        out.append(seg)
    return out

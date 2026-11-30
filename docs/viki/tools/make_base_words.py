#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成基础词库 base_words.json（Viki Words「我的词卡::基础词库」内置数据）。

口径：
- 只收小学阶段高频、具象或高频功能词；抽象词不进基础库。
- 每词带主题（作为 Unit 字段），供选词与「看图选词」按主题抽题。
- 音标人工整理（英式为主，`source=manual`），音节用 pyphen 机器切分并标 `machine`，
  上线前由人工抽检 20% 校对。缺音标的留空，不猜测。
"""

import json
import os
import pyphen

DIC = pyphen.Pyphen(lang="en_GB")

W = "n."
V = "v."
A = "adj."
NUM = "num."

# 已配图的词：运行时扫描 assets/base/images/ 下的 webp，避免手写清单和文件不同步
_HERE = os.path.dirname(os.path.abspath(__file__))
_IMG_DIR = os.path.join(_HERE, "..", "anki-fork/AnkiDroid/src/main/assets/base/images")
IMAGE_READY = {
    os.path.splitext(f)[0]
    for f in os.listdir(_IMG_DIR)
    if f.endswith(".webp")
} if os.path.isdir(_IMG_DIR) else set()

THEMES = {
    "身体": [
        ("body", W, "身体", "ˈbɒdi"),
        ("head", W, "头", "hed"),
        ("hair", W, "头发", "heə"),
        ("eye", W, "眼睛", "aɪ"),
        ("ear", W, "耳朵", "ɪə"),
        ("nose", W, "鼻子", "nəʊz"),
        ("mouth", W, "嘴", "maʊθ"),
        ("face", W, "脸", "feɪs"),
        ("neck", W, "脖子", "nek"),
        ("hand", W, "手", "hænd"),
        ("arm", W, "手臂", "ɑːm"),
        ("leg", W, "腿", "leɡ"),
        ("foot", W, "脚", "fʊt"),
        ("finger", W, "手指", "ˈfɪŋɡə"),
        ("tooth", W, "牙齿", "tuːθ"),
    ],
    "家庭": [
        ("father", W, "父亲；爸爸", "ˈfɑːðə"),
        ("mother", W, "母亲；妈妈", "ˈmʌðə"),
        ("parents", W, "父母", "ˈpeərənts"),
        ("brother", W, "兄弟；哥哥；弟弟", "ˈbrʌðə"),
        ("sister", W, "姐妹；姐姐；妹妹", "ˈsɪstə"),
        ("grandpa", W, "爷爷；外公", "ˈɡrænpɑː"),
        ("grandma", W, "奶奶；外婆", "ˈɡrænmɑː"),
        ("uncle", W, "叔叔；舅舅", "ˈʌŋkl"),
        ("aunt", W, "阿姨；姑姑", "ɑːnt"),
        ("cousin", W, "堂（表）兄弟姐妹", "ˈkʌzn"),
        ("baby", W, "婴儿", "ˈbeɪbi"),
        ("family", W, "家庭", "ˈfæməli"),
    ],
    "颜色": [
        ("red", A, "红色的", "red"),
        ("yellow", A, "黄色的", "ˈjeləʊ"),
        ("blue", A, "蓝色的", "bluː"),
        ("green", A, "绿色的", "ɡriːn"),
        ("black", A, "黑色的", "blæk"),
        ("white", A, "白色的", "waɪt"),
        ("orange", A, "橙色的；橙子", "ˈɒrɪndʒ"),
        ("pink", A, "粉色的", "pɪŋk"),
        ("brown", A, "棕色的", "braʊn"),
        ("purple", A, "紫色的", "ˈpɜːpl"),
        ("grey", A, "灰色的", "ɡreɪ"),
    ],
    "数字": [
        ("one", NUM, "一", "wʌn"),
        ("two", NUM, "二", "tuː"),
        ("three", NUM, "三", "θriː"),
        ("four", NUM, "四", "fɔː"),
        ("five", NUM, "五", "faɪv"),
        ("six", NUM, "六", "sɪks"),
        ("seven", NUM, "七", "ˈsevn"),
        ("eight", NUM, "八", "eɪt"),
        ("nine", NUM, "九", "naɪn"),
        ("ten", NUM, "十", "ten"),
        ("eleven", NUM, "十一", "ɪˈlevn"),
        ("twelve", NUM, "十二", "twelv"),
        ("twenty", NUM, "二十", "ˈtwenti"),
        ("hundred", NUM, "一百", "ˈhʌndrəd"),
    ],
    "动物": [
        ("cat", W, "猫", "kæt"),
        ("dog", W, "狗", "dɒɡ"),
        ("bird", W, "鸟", "bɜːd"),
        ("fish", W, "鱼", "fɪʃ"),
        ("duck", W, "鸭子", "dʌk"),
        ("pig", W, "猪", "pɪɡ"),
        ("cow", W, "奶牛", "kaʊ"),
        ("horse", W, "马", "hɔːs"),
        ("sheep", W, "羊", "ʃiːp"),
        ("rabbit", W, "兔子", "ˈræbɪt"),
        ("monkey", W, "猴子", "ˈmʌŋki"),
        ("tiger", W, "老虎", "ˈtaɪɡə"),
        ("panda", W, "熊猫", "ˈpændə"),
        ("lion", W, "狮子", "ˈlaɪən"),
        ("elephant", W, "大象", "ˈelɪfənt"),
        ("mouse", W, "老鼠", "maʊs"),
    ],
    "食物": [
        ("rice", W, "米饭；大米", "raɪs"),
        ("bread", W, "面包", "bred"),
        ("milk", W, "牛奶", "mɪlk"),
        ("egg", W, "鸡蛋", "eɡ"),
        ("cake", W, "蛋糕", "keɪk"),
        ("apple", W, "苹果", "ˈæpl"),
        ("banana", W, "香蕉", "bəˈnɑːnə"),
        ("water", W, "水", "ˈwɔːtə"),
        ("juice", W, "果汁", "dʒuːs"),
        ("meat", W, "肉", "miːt"),
        ("candy", W, "糖果", "ˈkændi"),
        ("noodles", W, "面条", "ˈnuːdlz"),
        ("soup", W, "汤", "suːp"),
        ("tea", W, "茶", "tiː"),
    ],
    "学校": [
        ("school", W, "学校", "skuːl"),
        ("classroom", W, "教室", "ˈklɑːsruːm"),
        ("teacher", W, "老师", "ˈtiːtʃə"),
        ("student", W, "学生", "ˈstjuːdnt"),
        ("book", W, "书", "bʊk"),
        ("pen", W, "钢笔；笔", "pen"),
        ("pencil", W, "铅笔", "ˈpensl"),
        ("ruler", W, "尺子", "ˈruːlə"),
        ("eraser", W, "橡皮", "ɪˈreɪzə"),
        ("bag", W, "包；书包", "bæɡ"),
        ("desk", W, "书桌", "desk"),
        ("chair", W, "椅子", "tʃeə"),
        ("blackboard", W, "黑板", "ˈblækbɔːd"),
    ],
    "动作": [
        ("run", V, "跑", "rʌn"),
        ("jump", V, "跳", "dʒʌmp"),
        ("walk", V, "走；散步", "wɔːk"),
        ("swim", V, "游泳", "swɪm"),
        ("sing", V, "唱歌", "sɪŋ"),
        ("dance", V, "跳舞", "dɑːns"),
        ("read", V, "读；阅读", "riːd"),
        ("write", V, "写", "raɪt"),
        ("draw", V, "画", "drɔː"),
        ("play", V, "玩；打（球）", "pleɪ"),
        ("eat", V, "吃", "iːt"),
        ("drink", V, "喝", "drɪŋk"),
        ("sleep", V, "睡觉", "sliːp"),
        ("open", V, "打开", "ˈəʊpən"),
        ("close", V, "关上；关闭", "kləʊz"),
        ("sit", V, "坐", "sɪt"),
        ("stand", V, "站", "stænd"),
    ],
    "天气": [
        ("sun", W, "太阳", "sʌn"),
        ("rain", W, "雨", "reɪn"),
        ("snow", W, "雪", "snəʊ"),
        ("wind", W, "风", "wɪnd"),
        ("cloud", W, "云", "klaʊd"),
        ("hot", A, "热的", "hɒt"),
        ("cold", A, "冷的", "kəʊld"),
        ("warm", A, "暖和的", "wɔːm"),
        ("windy", A, "有风的", "ˈwɪndi"),
        ("sunny", A, "晴朗的", "ˈsʌni"),
    ],
    "时间": [
        ("morning", W, "早晨；上午", "ˈmɔːnɪŋ"),
        ("afternoon", W, "下午", "ˌɑːftəˈnuːn"),
        ("evening", W, "傍晚；晚上", "ˈiːvnɪŋ"),
        ("night", W, "夜晚", "naɪt"),
        ("today", W, "今天", "təˈdeɪ"),
        ("tomorrow", W, "明天", "təˈmɒrəʊ"),
        ("yesterday", W, "昨天", "ˈjestədeɪ"),
        ("Monday", W, "星期一", "ˈmʌndeɪ"),
        ("Tuesday", W, "星期二", "ˈtjuːzdeɪ"),
        ("Wednesday", W, "星期三", "ˈwenzdeɪ"),
        ("Thursday", W, "星期四", "ˈθɜːzdeɪ"),
        ("Friday", W, "星期五", "ˈfraɪdeɪ"),
        ("Saturday", W, "星期六", "ˈsætədeɪ"),
        ("Sunday", W, "星期日", "ˈsʌndeɪ"),
        ("week", W, "星期；周", "wiːk"),
        ("month", W, "月", "mʌnθ"),
        ("year", W, "年", "jɪə"),
    ],
    "地点": [
        ("home", W, "家", "həʊm"),
        ("park", W, "公园", "pɑːk"),
        ("zoo", W, "动物园", "zuː"),
        ("shop", W, "商店", "ʃɒp"),
        ("hospital", W, "医院", "ˈhɒspɪtl"),
        ("library", W, "图书馆", "ˈlaɪbrəri"),
        ("playground", W, "操场", "ˈpleɪɡraʊnd"),
        ("cinema", W, "电影院", "ˈsɪnəmə"),
        ("station", W, "车站", "ˈsteɪʃn"),
    ],
    "交通": [
        ("bus", W, "公共汽车", "bʌs"),
        ("car", W, "小汽车", "kɑː"),
        ("bike", W, "自行车", "baɪk"),
        ("train", W, "火车", "treɪn"),
        ("plane", W, "飞机", "pleɪn"),
        ("ship", W, "轮船", "ʃɪp"),
        ("taxi", W, "出租车", "ˈtæksi"),
    ],
}


# pyphen 在短词/复合词上不切分（受每侧至少 2 字母规则限制），这里人工补
MANUAL_SYLLABLES = {
    "body": "bo-dy",
    "grandpa": "grand-pa",
    "grandma": "grand-ma",
    "uncle": "un-cle",
    "baby": "ba-by",
    "purple": "pur-ple",
    "twenty": "twen-ty",
    "panda": "pan-da",
    "apple": "ap-ple",
    "classroom": "class-room",
    "eraser": "e-ras-er",
    "ruler": "ru-ler",
    "open": "o-pen",
    "today": "to-day",
    "monday": "Mon-day",
    "thursday": "Thurs-day",
    "sunday": "Sun-day",
    "cinema": "ci-ne-ma",
    "taxi": "ta-xi",
}


def syllabify(word: str) -> tuple[str, str]:
    """返回 (音节, 来源)。pyphen 切分用 '-'; 短期/复合词走人工表。"""
    key = word.lower()
    if key in MANUAL_SYLLABLES:
        return MANUAL_SYLLABLES[key], "manual"
    if not word or len(word) < 3:
        return word, "machine"
    out = DIC.inserted(word.lower()).replace("·", "-")
    return out, "machine"


def main() -> None:
    seen = {}
    items = []
    for theme, words in THEMES.items():
        for word, pos, cn, ipa in words:
            key = word.lower()
            if key in seen:
                raise SystemExit(f"duplicate word: {word} ({theme} / {seen[key]})")
            seen[key] = theme
            items.append(
                {
                    "word": word,
                    "pos": pos,
                    "cn": cn,
                    "ipa": ipa,
                    "ipa_source": "manual",
                    "syllable": syllabify(word)[0],
                    "syllable_source": syllabify(word)[1],
                    "theme": theme,
                    "image": (f"base/images/{word.lower()}.webp"
                              if word.lower() in IMAGE_READY else ""),
                    "audio_us": "",
                    "audio_uk": "",
                }
            )

    data = {
        "schema_version": "1.0",
        "kind": "base_words",
        "book_code": "BASE",
        "generated": "2026-11-29",
        "note": "小学高频基础词，按主题分组；音标人工整理待抽检，音节由 pyphen 机器切分",
        "count": len(items),
        "themes": list(THEMES.keys()),
        "items": items,
    }

    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out = os.path.join(root, "anki-fork/AnkiDroid/src/main/assets/base_words.json")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with open(out, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print(f"written {out}  count={len(items)}  themes={len(THEMES)}")


if __name__ == "__main__":
    main()

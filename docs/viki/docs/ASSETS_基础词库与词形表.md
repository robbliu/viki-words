# 基础词库与词形变化表（云端先行产物）

> 对应设计稿 `FEATURE_SPEC_词卡与错题本.md` §7（基础词库）、§8.2（T9 词形变化）。
> 本轮不依赖 PC，先在云主机把纯数据做出来；PC 端只需接入读取与导入逻辑。

## 1. 产出了什么

| 文件 | 位置 | 体量 | 用途 |
|---|---|---|---|
| `base_words.json` | `anki-fork/AnkiDroid/src/main/assets/base_words.json` | 155 词 / 12 主题 | 内置基础词库，`BookCode=BASE`，供「我的词卡」从基础库选词 |
| `word_forms.json` | `anki-fork/AnkiDroid/src/main/assets/word_forms.json` | 164 条 / 6 类 | 题型 T9「词形变化」的答案 + 干扰项 |
| 生成脚本 | `tools/make_base_words.py`、`tools/make_word_forms.py` | — | 可重跑，改动只改脚本里的数据表 |
| 人工校对表 | `docs/assets/基础词库_155词.csv`、`docs/assets/词形变化_164条.csv` | — | 给老师/家长抽查用 |

## 2. base_words.json 口径

- **选词范围**：小学阶段高频、具象或高频功能词，12 个主题：身体 15、家庭 12、颜色 11、数字 14、动物 16、食物 14、学校 13、动作 17、天气 10、时间 17、地点 9、交通 7。
- **字段**：`word / pos / cn / ipa / ipa_source / syllable / syllable_source / theme / image / audio_us / audio_uk`。
- **音标**：人工整理（英式为主），`ipa_source=manual`，155 词全部有值，上线前建议抽检 20%。
- **音节**：`pyphen 0.18.1` 机器切分（`machine`，136 词）+ 19 个人工修正（`manual`，如 `class-room`、`ap-ple`、`e-ras-er`、`Mon-day`）。pyphen 对短词有「每侧至少 2 字母」限制，`body/classroom/apple` 这类必须人工补，脚本里已做 `MANUAL_SYLLABLES` 表。
- **图片：155/155 全部完成**，落点 `AnkiDroid/src/main/assets/base/images/<word>.webp`，统一 512×512、平均 13 KB、合计 1.93 MB。字段 `image` 由脚本自动扫描该目录生成，不写死清单。
- **插图风格**：暖橙主调 #FF8A3D、扁平矢量、圆角造型、主体居中约 70%、纯浅米白底 #FFF8F0、仅脚下柔和椭圆阴影、无边框。人物统一"圆头简笔 + 橙色衣装"；动作词每词换主体（人/鸭/兔/猴），画法不变；颜色词用单一纯色物料（红蝴蝶结、黄柠檬、蓝气球、绿豌豆荚、黑礼帽、白棉花糖、橙橙子、粉花、棕巧克力、紫茄子、灰毛线球）。
- **例外（用户确认）**：数字卡写阿拉伯数字（卡通粗圆体 + 同数量圆点）；星期/今天/明天/昨天/月/年卡写中文（如"周一""今天"），不出现英文缩写。
- **audio 仍留空**：`audio/<word>_us.mp3` 后续批量补。

## 3. word_forms.json 口径

- 6 类：名词复数 33、第三人称单数 14、动词过去式 59、-ing 19、比较级 27、最高级 12。
- 每条一个正确答案，配 3 个干扰项；干扰项优先「孩子真会写成的样子」：
  1. 过度规则化：`childs / goed / runned / gooder`
  2. 拼写近似错：`begining / writting / happiest→happyest`
  3. 少写变形：`leaf`（该写 `leaves`）、`good`（该写 `better`）
- 校验：脚本内断言「答案不在干扰项里、三条互不重复」，164 条全通过。
- 与 T9 的关系：App 出题时取 `prompt` 作题干，`answer` 判对，`distractors` 直接当选项（选项顺序运行时打乱）；**答案判对后仍要走 T9 的输出型计数**（方案 A：全对才计 1 次）。

## 4. 客户端接入（PC 侧 TODO，云端不碰 Kotlin）

```kotlin
// Assets 读取（PC 端 VikiBaseWords.kt 建议实现）
val json = context.assets.open("base_words.json").bufferedReader().use { it.readText() }

// 首启导入：一次性，pref 置位 viki_base_loaded
// deck: "Viki 我的词卡::基础词库"
// note: BookCode = "BASE", Unit = theme, tag = "viki_base 基础库"
// 关键约束：BOOK=BASE 的卡不进每日新词（VikiPlan 组新卡时排除 BookCode=BASE）
```

- 导入时机：首启或用户首次进「我的词卡 → 基础库」时懒加载；重复进入不重复建卡（按 `word + BookCode` 去重）。
- `word_forms.json` 不需要导入成卡片，运行时按需读，缓存到内存即可（164 条，体积 < 20 KB）。
- 建议在 `VikiPlan` 组新卡时加过滤：`-tag:viki_base` 或 `-bookcode:BASE`（注意后端只支持 2 个 searchTerm，别再加第三个条件，用 tag 排除最稳）。

## 5. 还没做的

1. **重画待办**：`neck`（脖子）构图偏怪、像半身局部；`park`/`playground`/`zoo` 场景背景偏满。
2. **音频**：批量 TTS 未做。
3. **IPA 抽检**：155 条人工音标需老师/家长过一遍，尤其 `aunt /ɑːnt/`、`tomato`、`orange` 的英美差异。
4. **词形表扩充**：当前 164 条覆盖教材高频；若要覆盖全部 1452 词，需从词表反查词性再批量生成，建议等 T9 上线后按错题数据补。

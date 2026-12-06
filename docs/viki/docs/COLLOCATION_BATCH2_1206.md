# 常搭配与易混 · 第二批（BJ-2A / BJ-2B）

日期：2026-12-06　｜　范围：北京版二年级上（26 词）+ 二年级下（36 词）= **62 词**，覆盖率 100%

## 一、交付内容

| 书 | 单词数 | 已写 | 缺 |
|---|---|---|---|
| BJ-2A（2 年级上） | 26 | 26 | 0 |
| BJ-2B（2 年级下） | 36 | 36 | 0 |

- 内容源：`docs/viki/docs/collocation_bj2a2b.json`（人工手写，一行一条 `英文::中文`）
- 落地：`apply_collocation.py --write` 写进 `docs/viki/wordbank/BJ-2A.json` / `BJ-2B.json` 的 `collocation` / `confusable`，`build_apkg.py` 透传到 note 第 15/16 字段
- 校验：0 问题（条数 1–3、`英文::中文`、英文必含原词、英文 ≤32 字符、中文 ≤22 字符、仅字母/空格/撇号/逗号/句点/问号/感叹号/连字符）

## 二、跳过的不写（词组，不做三字段）

2A：`get up` / `go home` / `go shopping` / `go to bed` / `play ping-pong` / `play football` / `play basketball` / `jump rope` / `run fast` / `jump high`
2B：`green leaves` / `red leaves` / `happy birthday` / `birthday cake` / `thank you` / `Excuse me.` / `Here you are.` / `You're welcome.`

## 三、写作口径（沿用第一批，下一批照做）

1. **常搭配**必须是教材级短句/短语，二年级孩子读得懂；每题 1–3 条，优先「动作/时间/固定搭配」各一条。
2. **易混只挑真的会混的**：拼写差一两个字母（Tuesday/Thursday、June/July、card/car）、读音一样（write/right、bear/pear、monkey/money、hat/cat）、同类反义（hot/cold、warm/cool）。
3. **复数词带单数对照顺手教单复数**：`trees → tree::单数，一棵树（trees 是许多棵）`，`flowers → flower`。
4. **天气词三件套**：`rain / rainy`、`sun / sunny`、`wind / windy`、`cloud / cloudy`、`snow / snowy` 一律用「名词 vs 形容词」对照，别写长得像的无关词。
5. **月份只做 -ber 家族与 J 开头两组的互相辨认**，不硬编「April/May」之外的超纲内容；日期写法避开阿拉伯数字（校验只允许字母，`January 1st` 会报错，改 `the first of January`）。
6. 易混条目允许出现少量超纲词（每册 3–5 个），须语境能猜到。

## 四、欠账 / 待办

- 3 个字段要重新打 apkg 才进包（`build_apkg.py`），需 PC 上线后出包验证卡背三行排版。
- 昆明/西城等其它版本词书尚未做，排期见 `WORD_FORMS_PLAN.md`。
- 词形侧已按「多词性全部显示」定稿，口径写进 `UI_SPEC.md` A.5 第 7 条。

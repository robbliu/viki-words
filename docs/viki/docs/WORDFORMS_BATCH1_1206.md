# 词形 / 常搭配 / 易混：第一批执行记录（2026-12-06）

## 一、当前进度

| 字段 | note 位置 | 覆盖 | 说明 |
| --- | --- | --- | --- |
| 词形 | 14 | 781 / 1254 条 | 剩下的单词属于「本来就没有变位」，不是漏做（见第二节） |
| 常搭配 | 15 | 55 词条 / 54 个单词 | 本次第一批：BJ-1A 23 + BJ-1B 32，fish 两册各一条 |
| 易混 | 16 | 55 词条 / 54 个单词 | 与常搭配同批，人工手写 |

条目总数含词组（如 `pencil box`、`Nice to meet you`），词组不做三字段——词形、搭配、易混都是针对"一个词"的设计。

## 二、词形：做完了，但修掉了一批错

原始脚本按 `pos` + 规则 + 不规则表批量生成，写了 785 条。这次通读发现规则会被词性标注带偏，修了 8 条：

1. **数字词被当成名词**：`nine` 被标成 `n.`，生成了「复数 nines」。现在脚本里有 `NUMERALS` 名单，one–twenty 一律不出变位（影响到 29 条）。
2. **运动 / 学科被复数化**：`tennis → tennises`、`gymnastics → gymnasticses`。已并入不可数名词表。
3. **名词性更强的形容词被比较级化**：`twin → twinner`。已并入不可比较表（只剩「复数 twins」）。
4. **不可数名词被复数化**：`fun` 曾出「复数 funs」。同样是不可数表。

反过来说，有三类看着像错、其实是对的，没有动：`red → redder`、`early → earlier`、`interesting → more interesting`。

**剩余无词形条目的分布**（脚本每次都会重算，可直接复核）：

| 原因 | 条数 |
| --- | --- |
| 词性无变位（prep./int./conj./pron./det.） | 223 |
| 词组 | 171 |
| 专有名词 | 91 |
| 数字词 | 29 |
| 词表已收单数、这条是复数形式（boys / eyes） | 15 |
| 本身即复数或成对词（clothes / trousers） | 11 |

**待人工的 30 个多词性词**已导出 `docs/viki/docs/form_multi_pos_review.csv`。这批是"名动同形"的风险点：脚本取并集，逻辑上不会错，但要不要在卡片上都显示，得你定。

## 三、常搭配 / 易混：第一批 55 个词条（54 个不同单词）

口径严格按 `WORD_FORMS_PLAN.md`：一行一条 `英文::中文`，每词 1–3 条，必须是小学能懂的教材级短语。

抽样通读（这 6 条可以直接看效果）：

- `school` — go to school::去上学 / after school::放学后 / at school::在学校；易混 classroom、class
- `fish`（一年级上，鱼）— a big fish / two fish；易混 fishes（不同种类的鱼）
- `fish`（一年级下，鱼肉）— fish and rice / some fish；易混 a fish（做菜吃时不可数）
- `pears` — three pears / sweet pears；易混 pair（同音）
- `rice` — a bowl of rice / rice and vegetables；易混 a bowl of rice（不可数，不能说 a rice）
- `orange` — an orange bag / orange juice；易混 an orange（同形的水果）

几条刻意的处理：

- 复数词（boys / girls / ears / eyes / apples / pears / bananas / oranges / eggs / noodles / grapes）的「易混」统一写单数对照，顺便教"单数 vs 复数"。
- 同音词只挑小学真会混的：`two/too`、`four/for`、`eight/ate`、`pears/pair`。像 `one/won` 这种超纲的不放。
- 不可数名词（rice / bread / fish 作食材）不硬编搭配数量词，改成「a bowl of / a piece of」示范用法。

## 四、工具

```bash
python3 tools/viki_wordforms/apply_collocation.py --check   # 校验 + 覆盖报告
python3 tools/viki_wordforms/apply_collocation.py --write   # 通过后写进 wordbank json
```

校验项：条数 1–3、`::` 分隔、中文非空、英文 ≤32 字符且必须含原词（允许加 s/es/ing/ed/'s）、中文 ≤22 字符。本次 0 问题。

数据源：`docs/viki/docs/collocation_bj1a1b.json`（人工写的原始文件，改内容改这里，再 `--write`）。
落地：`docs/viki/wordbank/BJ-1A.json`、`BJ-1B.json` 的 `collocation` / `confusable` 键。

## 五、下一批怎么排

按册推，每批一册。各册单词量：

| 册 | 单词 | 状态 |
| --- | --- | --- |
| BJ-1A | 23 | 已完成 |
| BJ-1B | 32 | 已完成 |
| BJ-2A | 26 | 待做 |
| BJ-2B | 36 | 待做 |
| BJ-3A | 155 | 待做（量大，需分单元） |
| BJ-3B | 139 | 待做 |
| BJ-4A | 128 | 待做 |
| BJ-4B | 117 | 待做 |
| BJ-5A | 152 | 待做 |
| BJ-5B | 118 | 待做 |
| BJ-6A | 115 | 待做 |
| BS-7A | 244 | 待做 |

建议顺序：先把 2A / 2B（62 词）做完，让一到二年级能连贯用；3 年级起每册 100+，按单元切、一周一批。

## 六、风险

- **还没上真机**：`常搭配` / `易混` 在 `VikiStudyScreen` 已有渲染分支（分段标题 + `parseVikiPhrases`），但字段要重新打 apkg 才进包，PC 上线才能验。
- **超纲**：搭配里出现的词（sharpen、visit、bunch）不一定在本册词表内，孩子可能不认识；这类我控制在一册 3–5 个，且都是图片/语境能猜出的。
- **多词性 30 词**还等你拍板要不要都显示。

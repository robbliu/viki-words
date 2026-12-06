# 常搭配 / 易混 第四批（收尾）：BJ-4A、4B、5A、5B、6A

日期：2026-12-06 · 提交人：robb

## 一句结论
词库「词形 / 常搭配 / 易混」三字段**全库写完**：11 册共 1041 个单词 100% 有常搭配与易混，校验 0 问题。仅 BJ-6B 按「这本书还没出版」留空。

## 本批覆盖

| 册 | 词数 | 词组跳过 | 已写 | 校验问题 |
|---|---|---|---|---|
| BJ-4A | 128 | 6 | 128 | 0 |
| BJ-4B | 117 | 9 | 117 | 0 |
| BJ-5A | 152 | 17 | 152 | 0 |
| BJ-5B | 118 | 36 | 118 | 0 |
| BJ-6A | 115 | 33 | 115 | 0 |
| 合计 | 630 | 101 | 630 | 0 |

全库累计：1A 23 / 1B 32 / 2A 26 / 2B 36 / 3A 155 / 3B 139 / 4A 128 / 4B 117 / 5A 152 / 5B 118 / 6A 115 = **1041**。

## 口径（沿用前三批，本批新增几条）
- 常搭配 1–3 条、必含原词（允许 s/es/ing/ed/'s），`英文::中文`，英文 ≤32 字符、中文 ≤22 字符；只允许字母、空格、撇号、逗号、句点、问号、感叹号、连字符。
- 词组（living room、take out、high-speed train、the Summer Palace 等）按既定规则**不做三字段**，跳过不算缺，共 101 条。
- 本批新增的处理方式：
  - **缩写**：`MS`、`UK`、`UN`、`PE`、`VR`、`WHO`、`p.m.`、`a.m.` 都写了，其中带点号的 p.m./a.m. 在校验器里补了「去点/尾点」变体匹配（`tools/viki_wordforms/apply_collocation.py` 的 `variants()`），否则永远匹配不上。
  - **语法型易混**：单复数、不可数（advice / knowledge / environment / news / rubbish）、过去式同形（put / hit / set / spread）、冠词（play chess 不加 the、Ms 与 Mr、UK 前加 the）。
  - **同音同形**（their/there、its/it's、white/write、right/write、pair/pear、sun/son）统一写成「A::中文（B 是什么）」的形式。
  - **节日/地名**按「哪国首都、属于哪个国家、什么节日」给易混，不做词源解释。

## 数据源与产物
- 内容源：`docs/viki/docs/collocation_bj4a.json`、`collocation_bj4b.json`、`collocation_bj5a.json`、`collocation_bj5b.json`、`collocation_bj6a.json`
- 回填：`docs/viki/wordbank/BJ-{4A,4B,5A,5B,6A}.json` 的 `collocation` / `confusable` 字段
- 校验/写入：`COLLOC_SRC=<内容源> python3 tools/viki_wordforms/apply_collocation.py --check | --write`
- 工具改动：`variants()` 增加 `w.replace(".","")` 与 `w.rstrip(".")`，用于 p.m./a.m. 这类带点缩写。

## 还没做的（依赖 PC / 真机）
1. 用 `docs/viki/tools/build_apkg.py` 重新打 apkg，让三字段进包。
2. 卡背三行（词形 / 常搭配 / 易混）排版从未在任何真机上验证过，需真机看溢出与行距。

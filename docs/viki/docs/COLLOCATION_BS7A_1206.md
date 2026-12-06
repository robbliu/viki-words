# 初中（北师大版 7 年级上）常搭配 / 易混补充

日期：2026-12-06 · 提交人：robb

## 结论
初中此前**一册都没补**。全库唯一有词表的初中册是 **BS-7A**（北师大版七年级上，274 条，其中 244 个单词、30 个词组），本次把 244 个单词的 `collocation` / `confusable` 全部写完，校验 0 问题。

## 覆盖

| 单元 | 单词（不含词组） | 已写 |
|---|---|---|
| U1 | 59 | 59 |
| U2 | 58 | 58 |
| U3 | 52 | 52 |
| U4 | 75 | 75 |
| 合计 | 244 | 244 |

词组 30 条按规则跳过（lots of、play chess、be good at、look forward to、washing machine、post office、be interested in、the Olympic Games 等），不算缺。

## 口径
- 与小学 11 册一致：1–3 条常搭配、必含原词、`英文::中文`、英文 ≤32 字符、中文 ≤22 字符。
- 初中加了几类专门处理：
  - **名词性物主代词** hers / mine / yours / ours / theirs 统一写「… is hers」句式和「a friend of hers」，易混统一指向形容词性物主代词（her/my/your/our/their 后面不接名词）。
  - **不可数名词** furniture / equipment / information 明确写「不可数，不加 s」。
  - **英式拼写** practise / practice、neighbourhood、bookshop、colour 类；`practice` 易混写「英式动词是 practise」。
  - **一册里既有英美差异又有专名**：UK / USA / USA 前加 the、Glasgow 在 Scotland、Florida/Ohio 是州不是国家、Africa 是洲不是国家。
  - **时间缩写** a.m. / p.m. 沿用上一批的变体匹配（已在校验器里支持）。
- 词表里 `ICT`、`e-pal`、`after-school`、`ice-skate` 这类带连字符/缩写的词条，key 用小写、内容里保留原大写写法。

## 依赖 PC / 真机
1. BS-7A 的音频、配图仍是既有资产，本次只动三字段文本。
2. 需要 `build_apkg.py` 重打包含 BS-7A 的包，卡背三行排版同样要真机核。

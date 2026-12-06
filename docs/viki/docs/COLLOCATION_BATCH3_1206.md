# 常搭配与易混 · 第三批（BJ-3A / BJ-3B）

日期：2026-12-06　｜　范围：北京版三年级上（155 词）+ 三年级下（139 词）= **294 词**，覆盖 100%

## 一、交付

| 书 | 单词数 | 已写 | 缺 |
|---|---|---|---|
| BJ-3A（3 年级上） | 155 | 155 | 0 |
| BJ-3B（3 年级下） | 139 | 139 | 0 |

- 内容源：`docs/viki/docs/collocation_bj3a.json`、`collocation_bj3b.json`
- 落地：`apply_collocation.py --write` → `wordbank/BJ-3A.json` / `BJ-3B.json` 的 `collocation` / `confusable`
- 校验：0 问题（含英文必含原词、长度上限、字符集）

## 二、本批新增口径（承接一、二批）

1. **功能词也写**：`what / this / the / and / to / in / on` 这类词不写“搭配”等于空着，一律给最常用的两个组合（`what colour`、`in the box`、`half past six`）。
2. **数字词按“易混数字”配对**：`thirteen/thirty`、`fourteen/forty`、`fifteen/fifty`、`twelve/twenty`，比塞同音词有用。
3. **月份/星期只做相邻与拼写相近的对照**（Tuesday/Thursday、Wednesday/Tuesday、Saturday/Sunday），不跨类乱配。
4. **衣服类配对按“穿法/形状”**：`shirt/skirt`、`sock/socks`、`trousers/shorts`（都成对出现，单只说一条腿）。
5. **天气词保持“名词 vs 形容词”**：rain/rainy、snow/snowy、wind/windy、cloud/cloudy，与 2B 一致。
6. 校验器不许数字与等号：`SWIM 的过去式 swam`、`a piece of cake` 这类说明必须写成 `swam::swim 的过去式`；`BJ-3B leaf` 的搭配里不能只出现 `leaves`，改成 `a leaf and two leaves`。

## 三、进度（全库 1041 个单词）

| 已覆盖 | 待做 |
|---|---|
| 1A 23、1B 32、2A 26、2B 36、3A 155、3B 139 = **411** | 4A 128、4B 117、5A 152、5B 118、6A 115 = **630**；6B 词表未出版，空着 |

## 四、待办

- 4A / 4B → 5A / 5B → 6A，按册往下推，每册一次 `--check` + `--write`。
- 全库三字段齐了之后，PC 上重打 apkg 才能进包看卡背排版。

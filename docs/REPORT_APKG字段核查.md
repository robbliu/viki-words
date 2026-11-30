# apkg 字段与媒体核查报告

> 日期：2026-11-29　范围：`dist/*.apkg`（12 册 + 全库包）　校验方式：解包读 `collection.anki2`，逐字段统计 + 媒体引用完整性比对

## 1. 结论

`apkg` 现在**自包含**：音频、图片都内嵌在包里，导入后即有声有图，不依赖 assets。共 12 个牌组 / 1452 条 note / 2654 个媒体文件（2504 个音频 + 150 张图）。

| 包 | 词条 | 媒体 | 体积 |
|---|---|---|---|
| BJ-1A | 28 | 73 | 1.7 MB |
| BJ-1B | 38 | 100 | 2.2 MB |
| BJ-2A | 36 | 94 | 2.2 MB |
| BJ-2B | 44 | 95 | 2.1 MB |
| BJ-3A | 157 | 373 | 7.7 MB |
| BJ-3B | 144 | 328 | 7.1 MB |
| BJ-4A | 134 | 284 | 5.9 MB |
| BJ-4B | 126 | 263 | 5.6 MB |
| BJ-5A | 169 | 346 | 7.4 MB |
| BJ-5B | 154 | 315 | 6.9 MB |
| BJ-6A | 148 | 300 | 6.8 MB |
| BJ-6B | 0 | 0 | 0.05 MB（新版未出版，留空） |
| BS-7A | 274 | 555 | 12.1 MB |
| **全库** | **1452** | **2654** | **65.6 MB** |

## 2. note 字段（12 个）

`Word / IPA / POS / CN / ExampleEn / ExampleCn / Image / AudioUK / AudioUS / Syllable / BookCode / Unit`

| 字段 | 修复前 | 现在 | 说明 |
|---|---|---|---|
| Word / IPA / POS / CN | 1452 | 1452 | 齐 |
| **ExampleEn / ExampleCn** | 1452 | 1452 | **例句早就 100% 齐**（人工手写小学级句），不是缺口 |
| **Image** | 0 | 222（唯一 150 张） | 只有基础库 155 词有图；教材专有词暂无图 |
| **AudioUK** | 274 | 1452 | 全部内嵌 `<slug>-uk.mp3` |
| **AudioUS** | 274 | 1452 | 全部内嵌 `<slug>-us.mp3` |
| **Syllable** | 1165 | 1409 | 补齐 244 词；43 条短语**故意留空**（整句不切） |
| BookCode / Unit | 1452 | 1452 | 齐 |

## 3. 这次修掉的三个隐患

1. **音频引用是断的**：旧包只写 `[sound:xxx.mp3]`，但 `media` 是空的（`{}`），导入后点了不出声。现在媒体真内嵌、引用 0 缺失。
2. **美音/英音同名覆盖**：两套都叫 `good_morning.mp3`，打包会互相覆盖，两个字段都播同一个音。改名 `-uk` / `-us` 后两套独立（同名冲突 0）。
3. **旧 BS-7A 音频不合标准**：原 274 条是 48 kbps / 22.05 kHz，与 96 kbps / 24 kHz 标准不符，已全套重刷。

## 4. 校验数据

- 音频引用 2904 处、唯一 2504 个文件、缺失 0
- 图片引用 222 处、唯一 150 张、缺失 0
- 抽样 `ffprobe`：`mp3 / 24000 Hz / 单声道 / 96000 bps`，与标准一致
- note 总数 1452 与 `manifest.json` 词条数一致；guid 由 `book.code + word.id` 派生，重复导入不丢进度

## 5. 仍然缺的（需要拍板）

| 缺口 | 现状 | 建议 |
|---|---|---|
| **教材专有词配图** | 1230 条无图（如 `calligraphy`、`hybrid rice`） | 按册分批生成，先做低年级（1–2 册约 146 词） |
| **美式音标字段** | 词库有 `ipa_us`，但 note 模型只有 `IPA`（英式） | 要显示美音音标就得加字段/改模板，属 PC 侧改动 |
| **词形变化表** | `word_forms.json` 164 条，apkg 无对应字段 | T9 拼写题的干扰项，建议留在 assets 而非 apkg |
| **全库包 65.6 MB** | 音频全嵌 | 若发分发版，可做「基础包 + 按册下载包」 |

## 6. 补充：1–2 年级配图完成（2026-11-29 15:30）

按「教材专有词分批补图」的第一批已落地，**BJ-1A / 1B / 2A / 2B 四册 146 条全部有图（100%）**，新生成 76 张。

| 指标 | 数值 |
|---|---|
| note Image 字段 | 301/1452（唯一 196 张） |
| apkg 媒体 | 2700 个（2504 音频 + 196 图） |
| 全库包 | 69.5 MB（BJ-1A 1.9 MB、BJ-2B 2.9 MB） |
| 图/音引用缺失 | 0 / 0 |

仍无图的 1116 条分布：BJ-3A 93、BJ-3B 92、BJ-4A 113、BJ-4B 105、BJ-5A 161、BJ-5B 145、BJ-6A 143、BS-7A 264。

已按图片规范处理的细节：
- 月份卡（`january`–`december`）写中文「一月」…「十二月」，不带英文缩写；
- 星期/周末卡只写中文；
- 人物卡一律用姐弟参考图（女孩短发齐刘、不戴眼镜；男孩短寸头），动作卡按 6.2 规范标注；
- 单张生成后逐条核对，返工了 6 张（`good_morning` 误带文字、`nice_to_meet_you`/`here_you_are`/`happy_birthday` 误加眼镜、`eyes` 框型像眼镜、`cloudy` 误画成风景）。

## 7. 补充：3 年级配图完成（2026-11-30 01:40）

三年级两册补图收口，**BJ-3A 157/157、BJ-3B 144/144（100%）**，本轮新落盘 185 张。

| 指标 | 数值 |
|---|---|
| note Image 字段 | 533/1452（唯一 404 张图文件） |
| apkg 媒体 | 3437 个（2904 音频 + 533 图） |
| 全库包 | 75 MB（BJ-3A 11 MB、BJ-3B 11 MB） |
| 图/音引用缺失 | 0 / 0 |

仍无图 919 条：BJ-4A 113、BJ-4B 101、BJ-5A 160、BJ-5B 145、BJ-6A 142、BS-7A 258（BS-7A 已复用 16 张）。

本轮处置记录：
- 前几轮已生成但只存在于 CDN 的 173 张，按「名称→slug」人工对照表批量下载、512×512 转 webp q82 落盘，未再耗生成额度；
- 仅剩 12 张（`nice` `me` `sport` `pool` `very` `hungry` `thirsty` `piece` `favourite` `chicken` `lovely` `healthy`）现生成，`thirsty` 首版偏写实，按「扁平矢量、纯色平涂」重做一次；
- 修复 `tools/enrich_wordbank_media.py` 取图路径 bug：原来用 `word.lower()+".webp"`，短语（`Good morning`）永远匹配不到，改为优先按 slug 取图，四册短语补齐 45 条；
- 全库 apkg 与 12 个单册包全部重打，图字段 533 条、媒体引用缺失 0。

## 8. 补充：美式音标字段上线（2026-11-30 03:10）

note 模型由 12 字段扩到 **13** 字段，新增 `IPAUS`（追加在末尾，不打乱原有索引）。

| 项 | 结果 |
|---|---|
| 字段顺序 | Word / IPA / POS / CN / ExampleEn / ExampleCn / Image / AudioUK / AudioUS / Syllable / BookCode / Unit / **IPAUS** |
| `ipa_us` 覆盖 | 1452 / 1452（原 1154，补 298） |
| 补齐来源 | 有道 usphone 242 条；短语按词拼装 54 条（标注 `composed`）；CMU 兜底 2 条 |
| 卡片显示 | 背面 IPA 行后追加「美 /.../」标签，`IPAUS` 为空时不显示 |
| apkg | 全库 76.2 MB，12 单册包同步重打，媒体 3437，引用缺失 0 |

复用规则（写进 `tools/fill_ipa_us.py`）：
1. 单词查有道 `usphone`，与既有 1055 条同源，保证风格一致（`/skuːl/` 而非 CMU 的 `skul`）；
2. 短语拆词，优先取同库已有单词的美音，再查有道，最后 CMU，用空格连接并保留词序；
3. 全部失败留空并写入 `docs/wordbank/ipa_us_fill.log`，不编造。

**升级注意**：模型字段数变化，旧设备上已有 deck 若直接增量导入可能出现字段错位，建议删除旧 deck 后重新导入新版 apkg。

## 9. 真机验收（2026-11-30）+ 一个新发现的打包 bug

**9.1 打包 bug：apkg 内媒体同名重复 → 导入端丢图**

- 现象：全库 apkg（76.2 MB / 3437 media）导入小米 14 Ultra 后，`collection.media` 只有 2504 个 mp3、**0 张图片**，卡片图片框空白。
- 根因：`tools/build_apkg_all.py` 把各册 `wordbank/media/<CODE>/` 里的媒体按路径全部塞进 `media_files`。同一个词跨册重复（如 `school` 同时在 BASE 与 BJ-1A），生成 3437 条媒体中 **522 条文件名重复**（3437 → 唯一 2915）。AnkiDroid 解析 media 映射时遇到重名条目直接丢弃，图片全灭。
- 修复：`build_apkg_all.py` 与 `build_apkg.py` 均改为按文件名去重（保留首次出现）。重打后：全库 1452 note / **2915 media**（2504 mp3 + 411 jpg）/ 64.7 MB，媒体名唯一。
- 教训：**apkg 媒体必须按文件名全局唯一**；词跨册复用图片时，文件名即 key，不能按册各存一份。

**9.2 真机验收结果（xiaomi 24031PN0DC / Android 16 / com.robb.vikiwords.debug 2.26.0alpha16）**

| 检查项 | 结果 |
|---|---|
| 导入 | 全库新版 apkg 一次导入，1452 note / 2915 media 全部落地 |
| 13 字段模型 | `Viki Words Basic` 含 `IPAUS`，编辑器可见 Word…IPAUS 全字段 |
| 美式音标显示 | 背面 IPA 行右侧出现「美 /wʌt/」标签，与英音对照（what: /wɒt/ vs /wʌt/）✓ |
| 图片显示 | 正面图框正常渲染；`arm` 卡为橙色圆角框圈出手臂、`what` 卡为卡通手指标注 ✓ |
| 音频 | 英/美两个播放按钮均在，`[sound:]` 指向已落盘 mp3 ✓ |
| 字段一致性 | 无错位，无空行插入 |

**9.3 设备状态还原**：临时 apkg、截图已从 `/sdcard` 删除；App 以普通方式冷启动解除调试态；旋转、输入法未改动。

---

## 10. 题型矩阵与错题本的真机验收（2026-11-30 09:2x，192.168.31.78:45687）

装机包：`viki-1130-0940-debug-arm64-v8a.apk`（130.7 MB，Screen Lock 签名 `3da8fd77…`），包名 `com.robb.vikiwords.debug`，覆盖安装成功（同签名）。

| 检查项 | 结果 |
|---|---|
| 学习会话·看卡 | 「开始学习」进会话，1/7 进度；fish 卡：词 / 英 /fɪʃ/ 美 /fɪʃ/ / 🔊 / 「新词」标 → 「看释义」翻出 `n. 鱼`、鱼图、`The fish is in the water. / 鱼在水里。` ✓ |
| 学习会话·组内检测 | 一组 7 词看完自动进检测：`fish → 4 个中文`，选错柔红标出正确项并提示「正确答案是：鱼」；进度 1/7 ✓ |
| 学习会话·结果页 | 「看了 7 个词，检测通过 2 个，错了 5 个」/「错的已进错题本」列表 /「今天还剩 27 张」/「再来一组」✓ |
| 调度写回 | 检测通过按 Good、没通过按 Again；出一组后首页「新词 20→17、复习 11→10」，剩余与结果页一致 ✓ |
| 错题本·列表 | 胶囊「错题本 · N 词」→ 页内 6 词（去重后），每行 单词+词性+中文+两格进度+「差 N 次」✓（见 10.1 修复项） |
| 拼一拼 | 6 词池里只出纯字母词（4 题）；school 首字母 s／6 字母提示，键盘拼对 → 「写对啦」→ 点「下一题」后进度 差2→差1 ✓ |
| 「只练这几个（选题型）」 | 进选型页显示「共 6 个词可以练，一次 10 题」，范围切换已隐藏 ✓ |
| T3 看中文选词 | 题面「兄弟 / n.」+ 4 个英文选项（fish / jiaozi / school / brother，长度差 ≤6）；答对→「答对啦 brother · 兄弟」✓ |
| 认出 ✓ | T3 答对并点「下一题」后，错题本对应词出现绿色「认出 ✓」徽标 ✓ |
| T7 听写 | 只给大喇叭 + 提示「点喇叭，把听到的单词写出来」，无中文/首字母/字母数；键盘输入错 → 「再试一次，正确是 fish」✓ |
| 拼写 T6 | 题面「饺子 / n. / 听一听 / 首字母 j · 6 个字母」，自绘键盘拼对 → 写对啦 ✓ |

**10.1 本轮真机暴露并已修掉的问题**

1. **错题本词性/释义字段错位**：`entries()` 把 flds[3] 当词性、flds[2] 当释义，真机上表现为词旁显示「文具盒」、下一行显示「n.」。字段序实为 `Word / IPA / POS / CN`，已改成 pos=f[2]、cn=f[3]（学习会话原本就是对的，所以只有错题本露馅）。
2. **同词多册重复**：一个词在多册各有一张 note 时，错题本会把 fish / school / brother 重复列出（10 行只有 6 个词）。列表与计数改为按小写词去重，留最早到期的那张；胶囊与页内数字同时变 6。
3. **长词条把词性挤成竖排**：整句词条（`Hi My name is Lingling.`）没有宽度约束，词性「phr.」被挤成一列「p/h/r/.」。单词改 `maxLines=1` + 省略号，词性保持一行。
4. **组内检测干扰项太随机**：fish 的选项出现「国际象棋 / 体育馆；健身房」。按规格 §8.2 改成 同册同词性 → 同册 → 同词性 → 全库 的优先级取 3 个。
5. **学习会话接入无释义词条**：整句/无中文的 note 出不了 4 个选项，这类卡现在在学习会话里跳过（复习卡仍会照常出现）。

**10.2 补验（09:5x，同一设备）**

| 检查项 | 结果 |
|---|---|
| 首页「新词」格 | 进会话标题「先啃新词」，首张 `ears` 带「新词」标 ✓（NEW_FIRST 生效） |
| 首页「复习」格 | 进会话标题「先把到期的复习清掉」，首张 `boys` 为复习卡 ✓（REVIEW_FIRST 生效） |
| 词库页胶囊 | 「错题本 · 6 词」✓ |
| 报告页错题本卡片 | 「6 词等着拼一拼」/「6 词 →」✓，与胶囊、页内行数一致 |
| 报告页今日数据 | 修前恒为 0% / 0 / 0（见 10.2.1），修后 正确率 16% / 新学 7 / 复习 5 ✓ |

**10.2.1 新发现并修掉：报告页「今日」指标恒为 0**

- 现象：报告页正确率 0%、新学单词 0、复习单词 0，但同一页「本周学习时长」当天柱子有 7 分钟；库里 `revlog` 当天确有 12 行（7 条 type=0、5 条 type=4）。
- 根因：`libanki` 的 `Scheduler.dayCutoff` 语义是**明天 4 点的边界**（`timingToday().nextDayAt`），核心代码里也是拿 `dayCutoff - 10 * SECONDS_PER_DAY` 反推历史。`VikiStats` 直接把它当「今天起点」用，`id > dayCutoff*1000` 就把今天所有作答全挡在外面；周柱图与连续打卡因为用 `(dayCutoff - id)/DAY_MS` 的索引偏移，恰好没暴露。
- 修法：`todayStartMs = (sched.dayCutoff - DAY_SEC) * 1000L`（commit `c599e72da8`）。重编 `viki-1130-1003` 装机复验：正确率 16%（2/12）、新学 7、复习 5，与 revlog 对得上。
- 修正后的口径问题：答错时 `VikiWeak.markRecognizedWrong → dueNow → sched.setDueDate(SetDueDateDays("0"))` 会额外写一条 `type=4`（manual，`ease=0`）流水，正确率按「ease>1 / 全部行」会被这条流水稀释（7 词对 2 个显示 16%）。
- 修法：统计查询加 `and type <> 4`（commit `c5ce6c2ca7`）。`type` 是作答前卡片类型（0 新卡 / 1 学习 / 2 复习 / 3 重学），4 只表示「手动改到期」，不是一次作答。复验：2/7 → 28%，完成一组后 5/14 → 35%。

**10.2.2 已修：首页「今天还剩多少」回弹，与结果页对不上**

- 现象：答完一组后首页「新词 17 · 复习 10」，再点一次「新词/复习」后变 20/15，而结果页明明写着「还剩 27 张」。库里 revlog、卡片队列都没丢数据。
- 根因两个叠在一起：

  1. 首页与结果页的数字来自 `sched.counts()`，而学习队列是筛牌组「Viki Words::今日学习」。筛牌组每次 `addOrUpdateFilteredDeck` 都按 `limit` 重新收卡，剩下的 1429 张新卡永远能把每日上限收满 20，所以每重建一次「新词」就回到 20。`prepareStudyDeck` 原本在每次「开始学习/新词/复习」点击时都重建，于是 17→20。
  2. 筛牌组本身不吃「今天已学多少新卡」的账，重建后 20 就是 20，和真实日配额脱钩。

- 修法（commit `c5ce6c2ca7`）：
  - `VikiPlan.prepareStudyDeck` 加「配方指纹」`日期|计划册|new上限|rev上限`，指纹没变就只 `decks.select`，不重建（`VikiPlan.prefs` 记 `viki_study_deck_sig`）。
  - `VikiStats.dueNew` 与 `VikiStudy.remaining(ctx)` 都改成 `min(counts.new, newPerDay - 今天已答新卡数)`，其中「今天已答新卡数」= 今天 `revlog` 里 `type=0` 的行数（一行一次新卡作答）。
- 复验（`viki-1130-1030`，装机）：一组学习后首页「新词 20/复习 15」→ 连点两次「新词」不再重建（logcat 只有一条「筛牌组已重建」），数字稳定；再学一组后首页「21 张（新词 6 · 复习 15）」与结果页「今天还剩 21 张」完全一致。
- 附带发现（未修）：报告页「学习时长 0 分钟」而同一页「本周学习时长」今天柱有 14 分钟。`WordReport.todayUsedSec` 只统计**走 WordReport 会话**的时长，Viki 学习会话没有 start/end 埋点，所以恒为 0；周柱用的是 `revlog.time`（每次作答记 60 秒的估算）。两者口径要统一，待定方案（接 WordReport 会话埋点，或今日时长也直接用 revlog）。

**10.2.3 已修：学习时长口径统一（真值，不再估算）**

- 根因：`WordReport.todayUsedSec` 只在 WordReport 会话结束时累加，Viki 学习会话从来没调 `begin/onAnswer/end`，所以报告页「学习时长」恒 0；周柱用 `revlog.time`（每次作答固定记 60 秒）估算，于是今天柱子 14 分钟、学习时长 0 分钟。
- 不采用「今日时长也取 revlog」的做法：那样每日 30 分钟限额和家长「到点锁定」会按假时间触发（快答 30 张 = 记 30 分钟），是拿正确性换表面一致。
- 修法（commit `50a3ffbbb2`）：
  1. `VikiStudyScreen` 进入时 `WordReport.begin(ctx, "study")`，每题检测 `onAnswer(ctx, isNew, isCorrect)`，「退出学习/回首页」和 `DisposableEffect` 兜底都走 `WordReport.end`（end 幂等）。计时按答题间隔累加、空闲超过 2 分钟只计 2 分钟，含看卡时间。
  2. `WordReport.buildPayload` 除今天的 `day_sec` 外，再按日落一份 `daysec_<yyyy-MM-dd>`，只保留最近 45 天。
  3. `VikiStats` 画周柱时优先读 `WordReport.usedSecOn(ctx, day)`，没有记录的旧日子才回落 `revlog.time` 估算。
- 复验（`viki-1130-1044`）：学一组（7 张看卡 + 1 题答对）退出 → 首页「已学 2 分钟」、目标环 2/30、首页「20 张卡：新词 5 · 复习 15」；报告页「学习时长 2 分钟」，本周柱今天 2、其余 0，两个数字同源同值；`viki_word_report.xml` 里 `day_sec=127`、`daysec_2026-11-30=127`。logcat `VikiWordReport: session begin type=study` → `end reason=back answers=1` → `accepted`。
- 附带观察（未改）：守护端回执里的 `today_sec=412`（约 6.9 分钟）与本地 127 秒不一致，当前只存成 `last_today_sec`，不覆盖 `day_sec`。是否以守护端口径为准需再定。

**10.3 仍未能验的**

- 跨天毕业（第二次输出型拼对要隔天，需要明天再拼一次 school）。
- 学习会话里词组（`pencil box`）的检测选项质量。

**10.4 设备状态还原**：`/data/local/tmp/t` 已清、`wm size` 覆写未动、旋转与输入法未改动，App 正常退出到桌面。

**10.2.4 已修：学习/复习检测阶段必崩（嵌套滚动）＋ 设置页长值挤字**

- 现象：`viki-1130-1133` 装机后进「复习」走完看卡、切到检测阶段必弹 AnkiDroid 错误报告框。`logcat -b crash` 为 `java.lang.IllegalStateException: Vertically scrollable component was measured with an infinity maximum height constraints`。
- 根因：`VikiStudyScreen` 外层是 `Column(Modifier.fillMaxSize().verticalScroll(...))`，而复用的 `QuizRunner` 自己也带 `Column(fillMaxSize().verticalScroll(rememberScrollState()))`，Compose 不允许嵌套两个同向滚动容器。
- 修法：`QuizRunner` 新增 `scrollable: Boolean = true`；`scrollable = false` 时该列只 `fillMaxWidth()` 不加 `verticalScroll`。学习会话调用处传 `false`（独立「小测」页面仍传默认 `true`）。
- 附带修：检测阶段 `QuizRunner` 自带「退出学习」按钮，外层又渲染了一个，出现两个同名按钮 —— 外层按 `phase != QUIZ` 条件跳过。
- 附带修：设置页 `ValueRow` 值文本超过 10 字（如复习节奏「常规：忘了 1 分钟、10 分钟各回来一次，第二天再复习」）会把标题挤成竖排一列字（「复/习/节/奏」），改为超过 10 字换到标题下一行。
- 复验（`viki-1130-1159`，真机 192.168.31.78:45687）：新词组 7 张看卡 → 检测 7 题，进度 `1/7 → 7/7`；答对显示绿色「答对啦」，答错显示「再试一次，正确答案已标绿」；走完出「这一组过完啦｜看了 7 个词，检测通过 3 个，错了 4 个｜错的已进错题本 cook · Tuesday · car · walk｜今天还剩 19 张」；全程无 crash buffer 记录，退出按钮只剩一个。
- 仍待验：复习（非新词）路径的检测阶段、词组（`pencil box`）在检测里的选项形态。

**10.2.5 已修：发音可控（音色/速度/音效语义）＋ 退出钮收口 ＋ 答错反馈定稿**

- TTS 引擎实测（先说清，免得以后又猜）：`settings get secure tts_default_synth` = `com.baidu.duersdk.opensdk`（百度，未被 App 使用）；代码 bind 顺序是 `com.xiaomi.mibrain.speech` → `com.google.android.tts` → 系统默认，实机日志 `bind engine=com.xiaomi.mibrain.speech`、`ready engine=com.xiaomi.mibrain.speech locale=en_US`。即**实际出声的小米小爱 TTS**（Google TTS 未安装）。内置 mp3 优先，命中就不进 TTS。
- 音色（commit `bf65f999ee`）：新增 `viki_voice_accent`（`us`/`uk`，默认 `us`）。`playBundled()` 按音色取 `manifest.json` 里 `us`/`uk` 对应版本，缺一版自动用另一版；TTS 的 locale 顺序随音色走（uk → en-GB 优先）。设置新增「发音音色」。复验日志 `play bundled 'brother' <- audio/uk/brother.mp3 x0.5` / `audio/us/...`。
- 音效语义反转（本轮关键定义）：开关（`viki_sound_enabled`）**只管「进题自动读」**；用户主动点喇叭一律走 `speak(force = true)`，无视开关。所有手动喇叭（听一听、大喇叭、读整句、音节喇叭）都已改 `force = true`；LISTEN/DICTATION 进题自动读仍 `force = false`，且音效关时这两种题型照旧从检测池剔除。复验：`viki_sound_enabled=false` 下手点 🔊 仍 `play bundled 'brother'`。
- 播放速度：新增 `viki_speech_rate`，11 档 ×0.5–×1.5（步进 0.1，默认 ×1.0）。内置 mp3 在 `prepare()` 后 `playbackParams.speed = rate`；TTS 每次 `setSpeechRate(rate)`。设置新增「播放速度」，弹窗 11 行可滚动。
- 退出钮：撤掉底部整宽「退出学习/退出小测」，改成顶栏左侧灰字小钮 `VikiQuitChip`（40dp 可点高、18dp 圆角），文案**统一为「退出」**（commit `612b58c6da`）。学习与检测两处共用一个，不再出现两个同名按钮。
- 答错反馈定稿（同 `612b58c6da`）：三种样式对比后选「不写字、正确项绿底+✓、选错项红底+✗」，不再出现「再试一次」也不要求重选；A（「正确答案已标绿」文字版）与 C（左侧色条版）已删除，临时设置项 `viki_feedback_style` 连同字符串一起移除（残留旧 pref 不再读取）。
- 复验（`viki-1130-1448`，真机 192.168.31.78:45687）：设置页只剩「发音音色 美音 / 播放速度 ×1.0」两行，无「答错提示样式」；小测题 Thursday 选「星期三」→ ①红底+✗、③绿底+✓、无提示文字、只出「下一题」；顶栏显示「× 退出 1/10」，点它回首页正常。
- 设备状态还原：音效开、音色美音、速度 ×1.0、`/data/local/tmp/t` 已清、旋转未动（user_rotation=0）、回桌面。

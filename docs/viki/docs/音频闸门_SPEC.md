# 音频闸门 SPEC（fail-closed）

> 状态：v2，2026-12-08。L0/L1/L2 全库跑通（L2 命中清零）；L3 整词听写全库跑通（fail 0、suspect 26 进 warn）；L4 基线已建立；L3 句子级全量待跑；L5 待实现。阈值口径与《SOP》已统一，见 §6。
> 目标：把「听出来再修」换成「生成即校验」。任何音频资产、模型、词典、切分、例句的变更，**过不了闸门就不许进包**。

## 1. 为什么要有闸门

历史事故的共同点不是「模型不行」，而是**失败是静默的**：不抛异常、不写日志、界面照常出声，只有人耳在课上听出来才发现。

| 事故 | 静默点 | 当时的发现方式 | 现在由哪层拦 |
|---|---|---|---|
| `club` → "clubby"（56 词） | 音色级、逐词偶发的模型缺陷，文本和切分都正常 | 孩子听出来 | **L3**（词尾增生） |
| `photographer` 丢 `g` | ASCII `g` 不在音素 token 表，被直接吞掉 | 对比谱图才定位 | **L1**（音素字符白名单） |
| 句子中间丢词（`She wants to become a doctor.` → `She to become a doctor.`） | 整句合成先查词典，**查不到直接跳过、不回落 espeak**，时长只短几十毫秒 | 人耳当成"读太快" | **L2**（词典覆盖，纯静态可算） |
| apkg 跨册媒体同名，522 条图片全灭 | 打包端按路径塞媒体，重名被导入端丢弃 | 孩子打开发现没图 | 打包清单（另有闸门，不在本 SPEC） |

人耳是最后一道防线，但不能是唯一一道。闸门的作用是把缺陷**前移到出包之前**，并让"漏检"变成有记录、要签字的事。

## 2. 六层

| 层 | 名称 | 判据 | 依赖 | 跑一次 |
|---|---|---|---|---|
| **L0** | 资产完整性 | 必填字段齐；`audio_us/audio_uk` 文件存在；24000 Hz 单声道；时长超限即失败，**短语时长低于下限也记 warn**；`syllable` 去连字符后与 `word` 一致；**App 播放的 `audio/<lang>/<slug>.mp3` 与词库 `media/<code>/audio/<slug>-<lang>.mp3` 必须字节一致（2026-12-08 整库统一为 media 裁静音版后，此判据已恢复为 fail）**；**Kokoro OOV 自查：每个词按 extra→us→gb 查表拿音素串，逐 token 对 `tokens.txt`，任何 token 不在表里即 fail（2026-12-08 新增 `checks_oov.py`）**；`lexicon-extra.txt` 里音素字段粘连成单 token 的条目也判 fail；两个音频字段皆空 = 运行时 TTS 词条，豁免音频检查 | ffprobe（缺则回落 mutagen 读 mp3 头） | 全量 ~5 分钟（`--probe N` 可抽查） |
| **L1** | 音素字符 | 音素串字符必须在白名单内（禁 ASCII `g` / `'` / `:`）；音标展示字段同类问题记 warn；不得把展示音标直接喂合成 | 无 | 秒级 |
| **L2** | 词典覆盖（丢词闸门） | 库里所有朗读文本逐词查 `lexicon-extra → us → gb`，查不到就是运行时必然丢词；分 `oov` / `inflection_missing` / `bad_morphology` | 三份词典（Git LFS，需 `git lfs pull`） | 10 秒 |
| **L3** | 听写 | 整词 mp3 全量 ASR：`drop`（一个字没听到）/`trailing`（多读音节，club→"clubby"）即失败；`suspect`（对不上但说不清，如 cat→"Kate"、bear→"There"）记 warn 不拦包，详见 §4 末。整句现场合成再听写：丢词即失败，多词/换词记 warn | faster-whisper + ffmpeg（句子级另需 sherpa-onnx + 模型） | 首次全量 ~40 分钟（单进程）；之后 `--from-cache --incremental` 只重听新增/重录音频，通常秒级 |
| **L4** | 黄金集回归 | `golden.json` 30 条逐条与 `golden_baseline.json` 比对，任何一条从 ok 变坏即失败 | 同 L3 | 分钟级 |
| **L5** | 运行时变异检测（待实现） | 合成结果「时长 / 字符数」比偏离基线区间 → 判疑似丢词，自动重合成一次并记日志 | App 内 | 实时 |

### L0 时长与运行时 TTS 口径

- 时长（与《SOP》第 24 / 191 / 229 行同一口径）：整词 soft 2.2s / hard 2.8s；短语与整句词条（`word` 含空格）soft 3.5s / hard 4.5s；音节片段（`audio/syl`）≤ 1.4s。超 soft 记 warn，超 hard 记 fail。
- 依据：1178 条 BJ 美音整词实测 min 1.70 / p50 1.94 / p90 2.21 / p95 2.28 / p99 2.74 / max 3.84；旧 SOP 的「≤1.5s」是 speed 1.0 + 无 trim 时代的遗留，现状 100% 超标，不能作为判据。
- **短语时长下限（2026-12-08 新增）**：`word` 含空格（多词短语）的整词音频，总时长 < 1.1s 记 warn `audio_too_short`。依据：三词短语在 -15% 语速下最短也 1.3s 以上；低于 1.1s 基本只剩两个词，典型如 `be interested in` 曾被生成成 0.98s（`in` 没进音频）。
- **双套音频必须同字节（2026-12-08 新增，当日完成统一）**：同一个词在仓库里有两份 mp3——App 实际播放的 `AnkiDroid/src/main/assets/audio/<lang>/<slug>.mp3`，和打 apkg 用的 `docs/viki/wordbank/media/<code>/audio/<slug>-<lang>.mp3`。历史上这俩各生成各的：media 是 Edge TTS 未裁静音的原始版（多数比 assets 长 1.4–1.5s 尾部静音），assets 是后续裁过静音的版本，中间还出现过 Kokoro 重合成。2026-12-08 实测 2904 条引用里 2900 条时长差 ≥0.2s、仅 1 个词完全一致。**后果是闸门审的（media）和用户听的（assets）是两条不同的音频**，`be interested in` 的 in 缺失就是这么漏掉的。规则：两份必须同源同字节，L0 逐条比 md5。
  方向定案（2026-12-08）：ASR 对照证明 **media 侧明显更准**——同一批词 he/book/fish/call 在 media 读对，assets 侧却成片读错（he→"Here"、film→"Filmment"、book→"Boogie"、call→"Callie"）。所以统一方向是 `media → assets`（不是「以 App 播的为准」）：`tools/unify_audio.py` 逐词取 media 源、裁首尾静音、压 96k/24k/单声道，写回 assets 并覆盖 media 源，两侧字节一致后再把本判据恢复为 **fail**。
- **Kokoro OOV 自查（2026-12-08 新增，代码化）**：`checks_oov.py` 按 Kokoro 的加载顺序（`lexicon-extra → us → gb`，先命中先用）把「词 → 音素串」走一遍，再逐 token 对 `tokens.txt`。任何 token 不在表里＝合成时整词被静默跳过（音频照常生成、大小正常），直接 fail。同时扫 `lexicon-extra.txt` 里音素字段没有空格的长串（如 `Lingling lˈɪŋɡəlɪŋ`，Kokoro 眼里是**一个** token，同样必 OOV），一并判 fail；本次已把 196 条粘连条目按 `tokens.txt` 最长匹配重新加空格修好。
- **音标口径以词库为唯一权威（2026-12-08 新增）**：卡面音标（`viki_library.json` 的 `ipa`）与 note 的 `ipa/ipa_us`、以及整词音频必须是同一个读音。历史上 `sync_library.py` 明确"不动 ipa"，资产沿用词典口径（美音），而词库/note 早就按教材改过（英音为主），于是 `wind` 卡面显示 `/wɪnd/, /waɪnd/` 双音位、音频却只读「风」。规则：① `sync_library.py` 现按 `e["ipa"] = w["ipa"] or w["ipa_us"]` 回灌，任何改过音标的词条必须重跑一次同步脚本再出包（一次实测改写 1210 条）；② 一个词形只给**一个**音位，先按"本词表要教的义项"定，其余读音降级写入「易混」并注明"本词表音频只读 X"（`a.m.`→`/ˌeɪ ˈem/`、`wind`→`/wɪnd/`）；③ 卡面、note、音频三者不一致时，音标永远跟随词库，不许反过来改词库迁就资产。
- **词表可发音的边界（实测）**：`tools/build_audio.py` 的 `slugify` 把大小写拉到小写，`assets/audio/<lang>/<slug>.mp3` 因此是**大小写合一的键空间**——`who`（三年级，pron. 谁，/huː/）与 `WHO`（六年级，世界卫生组织，字母 W-H-O）会撞同一份文件，`manifest.json` 的 `items` 里也只剩一条 `who`。这就是「三年级 who 被读成 W-H-O」的根因。修法：撞名词单独给 slug（`who` → `who_abbr`），manifest 用**原词大小写**做键（`who` / `WHO` 各一条），Kotlin 侧先精确匹配、再忽略大小写兜底，无需改代码。以后新增缩写词条要按同一套路检查。
- **运行时 TTS 词条**：`audio_us` 与 `audio_uk` **同时为空**的整词/短语（当前 BS-7B/8A/8B/9A 共 1468 词），App 走 VikiSpeaker 现场合成、本就不存在 mp3。L0 不审其音频，只在 `meta.runtime_tts` 记 note；可读性由 L2（词典覆盖）与 L3（句子级听写）兜住。**只空一边仍判 fail**（漏生成的半成品）。要复现旧口径加 `--strict-audio`。

### L1 白名单口径

- 允许：IPA 全字符集（`ɡ ʃ ʒ θ ð ŋ ɪ ʊ ə ɛ ɜ ʌ ɑ ɒ ɔ æ ɹ ɚ ʔ ɾ` 等）、`ˈ ˌ`、`ː`、`-`、空格、标点、拼写型音标字母。
- 禁止：ASCII `g`（应为 `ɡ`）、ASCII `:`（应为 `ː`）、`'` / `’`（应为 `ˈ` 或删除）。
- 理由：这些字符查不到 token 时**不报错、直接吞掉**，是「丢音」的唯一已知根因。
- 注意：`_syllables_bj.json` 存的是**拼写分段**（`Good morn-ing`），ASCII 字母正常，不能当音素审——L1 只审 `*sylmap*.jsonl` / `*phoneme*.json` 这类真音素文件。

### L2 三类命中

| 类 | 例子 | 性质 |
|---|---|---|
| `oov` | `Lingling`、`Zhang`、`satellites` | 词根本身不在词典 → 朗读必丢 |
| `inflection_missing` | `basketballs`、`schoolbags`、`histories` | 词根在、变形不在 → 朗读会丢（`lexicon-extra` 能补） |
| `bad_morphology` | `coulds`、`coulded`、`shoulding`、`informations` | 词形字段批量套规则生成了英语里不存在的形态 → **内容本身错**，要改数据不是补词典 |

## 3. 触发矩阵

| 变更 | L0 | L1 | L2 | L3 词 | L3 句 | L4 |
|---|---|---|---|---|---|---|
| 新增/修改词条、例句 | ✅ | ✅ | ✅ | 新增词全量 | 相关句子全量 | ✅ |
| 改词形/常搭配/易混字段 | ✅ | ✅ | ✅ | — | 涉及句子 | — |
| 改音标 `ipa/ipa_us` | — | ✅ | — | — | — | — |
| 换音色 / 换模型版本 | ✅ | ✅ | ✅ | 全量 | 全量 | ✅ |
| 换词典 / 改 `lexicon-extra` | ✅ | ✅ | ✅ | — | 全量 | ✅ |
| 改音节切分逻辑 | ✅ | ✅ | — | 全量 | — | ✅ |
| 普通 UI 改动 | — | — | — | — | — | — |

**出包前最后一道**：`gate.py --levels all` 退出码 0（或存在已登记豁免）。`build-pc.ps1` 打包前调用同一入口，非 0 直接中止。

## 4. 用法

```bash
cd docs/viki/tools/audio_gate
python3 gate.py --probe 60                 # 日常：L0 抽查 + L1 + L2，不到 1 分钟
python3 gate.py                            # L0 全量 + L1 + L2
python3 gate.py --levels L3 --mode words --lang uk --limit 200
python3 gate.py --levels all --kokoro-dir <kokoro资产目录>
python3 gate.py --update-golden            # 全过之后才允许刷新 L4 基线
```

产物 `gate_out/gate_report.md` + `gate_result.json`。退出码：`0` 全过 / `1` 有层失败 / `2` 有层 skip（缺依赖，按 fail-closed 视为未通关）。

## 5. 失败处理纪律
1. **不许"先合并后修"**：失败时改数据或改规则二选一，不许绕过。
2. **运行时 TTS 词条不许借豁免逃审**：音频字段空 ⇒ 该词读音唯一来源是现场合成，所以它的词头必须过 L2（词典可读）、例句必须过 L3 句子级；两项任一缺失即视为未覆盖。
3. **L3 的 `trailing`/`drop` 一律当缺陷**，按《SOP》音色纪律逐个试音色并复核；全音色都不干净 → 回滚原音，写进 `4.1 个案定稿`。
4. **豁免必须留痕**：`waivers.json` 登记 `{项, 层, 理由, 登记人, 到期日}`，报告单列「已豁免 N 项」。口头豁免无效。
5. **L4 基线只在全过之后刷新**：`--update-golden` 是"承认现状"，不是"消除失败"。
6. **官方 TTS 词典只读**（`lexicon-us-en.txt` / `lexicon-gb-en.txt`），补丁只写 `lexicon-extra.txt`——它是上游产物且走 Git LFS，改了既会随模型升级蒸发、也无法评审；extra 加载顺序在最前，先命中先生效。`bad_morphology`（`coulds`、`informations`）不许靠补词典过关，那是数据错。
7. **`suspect` 不是缺陷证据**：弱模型（base.en）对**孤立短词**的噪声极大——`four` 听成 "4"、`write` 听成 "Right"、`your` 听成 "You're"。所以整词判定先做证据归一层（数字/序数、英美拼写、缩写、字母名、冠词、所有格 `'s`、拆合词），再按**词典音标**判同音（音标取自 `lexicon-*.txt`，没有手写同音表），剩下仍对不上的才记 `suspect`，进 warn 清单人工过耳。2026-12-08 全库实测：1452 条 → ok 1426 / suspect 26 / fail 0。
8. **出包闸门默认 L0~L4 全跑，靠增量听写撑住时间**：`build-pc.ps1` 的 `-GateLevels` 默认 `"L0,L1,L2,L3,L4"`，`-GateFromCache` 指向整词听写缓存并带 `--incremental`。增量判据是**音频字节数**而不是 mtime——`git reset` / 重新勾出会整体刷新 mtime，用它判断等于每次全量。缓存里每条记 `file` + `size`，size 变了或出现词表里没有的新词才重听，其余复用；跑完把带 size 的结果回写缓存。实测：无变更时全四层 33 秒（L0/L1/L2 占绝大部分）、0 条重听；改坏一条 size 后只重听那 1 条。
9. **合成器的 OOV 必须 fatal，不许静默跳过（2026-12-08 实证）**：Kokoro/`sherpa-onnx` 在 lexicon 里查不到某个 token 时只打一行 `OOV word skipped: 'xxx'`，音频照常写出、文件大小正常——整段短语少一个词也发现不了。实测把 `be interested in` 的音素串 `biː ˈɪntɹɛstᵻd ˈɪn` 喂进去，`ˈɪn`（带主重音符号的写法不在 lexicon 键里）被跳过，合成只剩 "be interested"，0.98s。因此：① 合成前用 lexicon 自查每个空格分隔的 token，查不到直接报错；② 合成后做「输入词数 ↔ 输出语音段数」校验；③ 不允许把"文件生成成功"当作"合成成功"。
10. **审的必须是播的**：L0 的 md5 一致性检查是这条纪律的落地——闸门历史上只审 `media/`，而 App 播 `assets/audio/`，等于审了一份用户永远听不到的音频。任何新加的音频检查，先确认它读的是 App 实际加载的那份路径。
11. **改判定不许重跑 ASR**：`gate.py --from-cache <l2_words_us.jsonl>` 复用上次听写文本、只按新口径重判，用来校准判据；真实出包仍走全量听写。
12. **OOV 自查必须跑在闸门里，不许只在文档里（2026-12-08）**：`checks_oov.py` 已挂到 L0，包含「词→音素 token 全链路」与「extra 粘连 lint」两条 fail。纪律 9 的三步就此具备可执行版本；新增/修改 `lexicon-extra.txt` 后必须先过这条，再谈合成。
13. **slug 是大小写合一的键空间，撞名必须先查（2026-12-08）**：`assets/audio/<lang>/<slug>.mp3` 由 `slugify(word)` 生成，`who` 与 `WHO` 必然撞同一文件（历史上 WHO 的字母版覆盖了 who 的单词版，三年级「谁」被读成 W-H-O）。新增词条时先跑一次 slug 撞名检查（同 slug、不同词形/词义/读音才算撞），撞了就单独给 slug（如 `who_abbr`）并在 `manifest.json` 里用**原词大小写**建档；L0 的 `audio_pair_drift` 会兜住「改了一侧忘另一侧」。
14. **音标改完必须回灌卡面并真机校验（2026-12-08）**：改 `wordbank` 的 `ipa/ipa_us` 只改了 note 和 apkg，`viki_library.json`（搜索/只读卡）不会自动跟随。流程固定为：改词库 → `sync_library.py`（现在回灌 ipa）→ 出包装机 → 在词书页搜该词打开卡面，确认音标行只剩一个音位。`a.m.`、`wind` 是首批按此闭环修好的词条。
15. **导入/更新音频后必须核验设备上的媒体字节（2026-12-08）**：AnkiDroid 导入 apkg 时对**同名已存在的媒体直接跳过**，词条字段换新了、声音还是旧的（实测 4612 个媒体里 788 个是 12-06 的旧音频）。所以"导入成功"不等于"音频更新"：`adb shell "cd /sdcard/AnkiDroid/collection.media && md5sum *"` 与 apkg 内 `media` 映射逐条比，不一致就 `adb push` 覆盖，必须做到 mismatch 0 才能交付。

## 6. 首次全量标定（2026-12-07，云端 L0/L1/L2）

**L0**：1452 词条（13 册）。阈值按实测重定标——整词 soft 2.2s / hard 2.8s，短语 soft 3.5s / hard 4.5s。**2026-12-08 已修规范**：SOP 三处「整词 ≤1.5s」全部改为与闸门同口径；1.5s 是 speed 1.0／无 trim 时代的遗留，现资产实测（1178 条 BJ 美音整词）min 1.70 / p50 1.94 / p90 2.21 / p95 2.28 / p99 2.74 / max 3.84，**100% 超 1.5s、10 条超 2.8s**，说明该阈值不可能达到。音节片段 ≤1.4s 保留（5805 文件中抽 400 条：p50 0.77 / p95 0.96 / max 1.18，从未触碰）。

- 唯一硬失败：`Naadam` 的 `syllable = "Na-dam"`（去连字符 `Nadam` ≠ `Naadam`，少一个 a）——**2026-12-08 已定为分段笔误，改为 `Naa-dam`**。

**L1**：音标展示字段 15 处含禁用字符（`girls /gərlz/`、`go home /goʊ hoʊm/`、`Excuse me /ɪk'skjʊs mi/`、`kung fu /,kʌŋ'fu:/` 等）。只展示不进合成 → warn，但列待清理（谁拿它合成就会复现丢音）。

**L2**：34272 个词、10174 行文本，命中 **77 个不可读词**：

- `oov` 19（`Lingling`、`Zhang`、`satellites`…）
- `inflection_missing` 47（`basketballs`、`schoolbags`、`histories`…，`lexicon-extra` 可补）
- `bad_morphology` 11（`coulds/coulded/coulding`、`shoulds/shoulded`、`houseworks`、`informations`——词形字段批量套规则造的假形态，要改数据）

高危例句 752 句（专名 478、撇号 200、连字符 65、全大写缩写 51、数字 21、其他 6），必须进 L3 全量 + 黄金集，不许抽样。

## 7. 未完成

- **L3 句子级**：脚本就绪，需 PC 上 sherpa-onnx + Kokoro 资产；首次跑要用黄金集校准 ASR 对连读句的容忍阈值。
- **L4 基线**：`golden_baseline.json` 未建立，首次全过后 `--update-golden` 生成入库。
- **L5**：App 侧变异检测未实现，需 PC 编译 + 真机标定正常区间。
- ~~**L0 阈值与 SOP 不一致**~~：**已收敛（2026-12-08）**，统一为闸门常量——整词 soft 2.2 / hard 2.8、短语 soft 3.5 / hard 4.5、音节 1.4；SOP 第 24 / 191 / 229 行三处同步改完。

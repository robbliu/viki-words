# 音频音色说明（AUDIO VOICE NOTES）

> 一句话：**"有些词不是 af_heart"是修补痕迹，不是事故。禁止把全库音频一键统一成任何单一音色。**
> 最后更新：2026-12-06（UK 全库审计同步进行中，结果见 `audit_asr.py` 产物）

## 0. 先看这张表

| 项 | 事实 |
|---|---|
| 美音整词音频 | 3617 条（`audio/us/*.mp3`） |
| 其中不是 af_heart 的 | **46 条**（af_bella 33 / af_sarah 11 / af_nova 1 起底，逐词再挑过） |
| 音色不同的原因 | 修复 af_heart 的「词尾增生 /i/」缺陷，不是误操作 |
| 落地提交 | `c6ac62ca`（104 文件 = 46 整词 mp3 + 58 音节切片） |
| `manifest.json` 的 `voices.us` | 写的是 `af_heart`，**与实际不符**（仅元数据不实，不影响出声、不影响播放路径） |
| UK | 音色 `bf_emma`；2026-12-06 起做全库 ASR 审计 |

## 1. 缺陷长什么样

`af_heart` 在某些词上会把词尾读出多余的一个 /i/：`club` 被念成 "clubbie"、"Cluby"。

| 检查项 | 结果 |
|---|---|
| 文件是否存在 / manifest 是否命中 | 都正常，不会回退系统 TTS |
| 波形与频谱 | 0.32–0.47s 多一段带谐波、F2≈2800Hz 的元音（正常 `club` 只有 0.32s） |
| 机器听写 | 修复前 `us/club.mp3` → "Clubbie."；`uk/club.mp3` → "club"（正常） |
| 换音色实验 | af_bella / af_sarah / af_nova / bm_emma 全部干净 |
| 加标点 / 加塞音符号 / 改语速 | 全部无效 |

结论：**音色级、逐词偶发**的缺陷，与文本、标点、切分无关。全库 3617 条里命中 56 条，只能靠逐条听写发现，没有可用的规则预测（`lab` `job` `bag` `cat` 都正常）。

## 2. 46 个已换音色的词（勿当异常）

```
according_to after boat butter camp cd certain clerk click club cooker cup
damage east elder encourage farmer fog help hen hold_on_to in_front_of jump
keep krill marker maybe partner pepper printer proper push quick see seek
send talk tape the thought truck trucker tv villager water west
```

这 46 个词的音节切片（58 个文件）已用同一音色重新生成，保证「整词」与「音节段」音色一致——这条是硬要求，混同一个词内部出现音色跳变才是真问题。

## 3. 11 个保留原音的词（已知不完美，勿再折腾）

`look for`（各音色都念成 look for it / us）、`favour`（→ favourite）、`he`（→ here / hear）、`trip`、`refer`、`cheap`、`CD`（旧版 → CDA）、`thanks to`、`OK`、`by`、`flu`。

后四个属同音词（okay / bye / flue），听写差异不代表缺陷。其余是 ASR 在短词上的固有混淆或全音色都不干净，已判定"回滚原音优于换一个更差的"。

另有 697 条「其它不一致」（`theatre`→Theater、`policeman`→Police men、`kg`→K-G-A），属 ASR 误听或口音差，未做处理。

## 4. 为什么不能"统一刷成单一音色"

| 方案 | 后果 |
|---|---|
| 统一回 af_heart | 45 个已修好的词立刻复发 "clubby" 一类尾音，等于把已知缺陷装回去 |
| 统一成 af_bella 一类 | 要把 3571 条本来正常、且已经过听写的音频全部重造，再逐条重验一遍；重造还会连带碰音节切分对齐的风险（一个词 = 1 整词 + N 切片） |
| 现状（按词混用） | 同一个词内部音色一致，词与词之间不同——背单词场景不存在词间对比听，听不出差别 |

**净收益为负，所以：任何"把 us 全库刷成 af_heart / af_bella"的操作都不许做。** 需要统一感的话，只在"新增词库"这一层统一，不动存量。

## 5. manifest 该怎么修

`manifest.json` 里 `voices: {us: af_heart, uk: bf_emma}` 是生成批次的总标签，不逐条记录实际音色。修法二选一：

1. 给这 46 条 item 加 `"voice": "af_bella"` 之类字段（要还原逐词映射表，价值不大，暂不做）；
2. **本文件即为权威说明**，`manifest.voices` 视为"主音色"，遇到疑问以本文件为准。（当前采用此方案）

## 6. 怎么复核（新增词库 / 怀疑某个词时）

脚本 `audit_asr.py`（faster-whisper `base.en` int8，逐条听写后与文件名比对）：

```bash
python3 audit_asr.py --lang us --limit 20    # 抽样
python3 audit_asr.py --lang uk --workers 2   # 全库（2 核云机约 1.5~2 分钟 100 条）
```

输出 `audit_<lang>.jsonl`（逐条，断点续跑）与 `audit_<lang>.csv`（按 verdict 排序）。verdict：

- `exact` 完全一致
- `inflection` 单复数/时态差异，可接受
- **`trailing` 词后多出音节 → 就是本文件说的缺陷，要修**
- `other` 其它不一致，人工抽查

**灵敏度已验证**：把 `c6ac62ca^` 版本的 `us/club.mp3` 拉出来听写 → "Clubbie."（trailing `bie`）；当前版本 → "Club."（exact）。所以 `trailing` 为空不等于漏，但也别拿 tiny 模型跑（`base.en` 是下限）。

## 7. 相关文档

- 流程入口：`docs/viki/docs/SOP_词库补充与扩充.md` 第 7 步音频 + 交付前校验清单（已加入 ASR 听写这一步）
- 资产与哈希：`docs/viki/TTS_SETUP.md`
- 修复提交：`c6ac62ca`（音频）、本节配套文档提交见 `git log docs/viki/docs/AUDIO_VOICE_NOTES.md`

## 8. 整句朗读（Kokoro 内置引擎）的词典坑

2026-12-07 排查「She wants to become a doctor. 听不到 wants」，结论是**合成阶段整词被丢**，不是播放、不是语速。

- sherpa-onnx 的 Kokoro 分词**只认词典**：查不到的词会直接 `OOV word skipped` 跳过，
  **不会回落 espeak-ng 拼读**（`data_dir` 里那份 espeak-ng-data 在这条链路上没起到兜底作用）。
- `lexicon-us-en.txt` 缺变形词：`wants` / `wanted` / `oranges` 都查不到，只有 `lexicon-gb-en.txt` 收录。
  所以**必须美音在前、英音兜底**（lexicon 里用逗号分隔多个文件，按顺序查）。
- 两份都缺的词（全库 7599 个词里有 1350 个：`TV`、`Cities`、`Baicizhan`、音节切块 `Af`/`Ame` 等）
  用 `tools/tts/make_lexicon_extra.py`（misaki，Kokoro 官方 G2P）生成 `lexicon-extra.txt` 打进 assets，
  加载顺序 `extra → us → gb`。
- 自检方法：抓设备实际合成的 PCM（debug 包把每次合成落到 `files/tts/last_sentence.wav`），
  再跑一次 ASR；**别只靠人耳判断"少了某个词"**，也别只看时长——丢词前后时长只差几十毫秒。
- 加词库后要重跑：`make_lexicon_extra.py` → 重出包。App 侧是增量补文件，不会整包重解压。
## 9. 词尾 /θ/ 被压得太低（2026-12-10）

用户报「south 的 th 太轻」，量化后确认是**音色级、成类**的缺陷，不是播放问题。

| 项 | 事实 |
|---|---|
| 度量口径 | 词尾摩擦段 RMS / 元音峰值 RMS（dB），摩擦段按「元音后 zcr>0.22 且 rms>0.8% 峰值」取 |
| `us/south.mp3`（改前） | **-38.8dB**，只剩 10ms 可见，4–8kHz 几乎空白 → 听着像 "sou" |
| `uk/south.mp3` | -29dB（英音明显好一些） |
| 全库 -th 结尾美音 46 条 | 中位约 -25dB；**17 条低于 -31dB**（见下） |
| 参照 | 同库词末 /s/ 约 -10dB；自然英语词末 /θ/ 约 -20~-25dB |

低于 -31dB 的 17 个词（越低越听不见）：

```
south(-41) mouth(-40) earth(-39) with(-39) worth(-39) north(-38) health(-38)
both(-38) month(-38) ninth(-37) fifteenth(-37) growth(-36) seventieth(-35)
sixtieth(-34) eighth(-33) strength(-31) twentieth(-30)
```

四条多词短语也有同样问题（未处理，留待批量时一起）：`go_well_with` `deal_with` `to_begin_with` `catch_up_with`。

**修法**（`tools/tts/fix_wordfinal_theta.py`，用 kokoro venv 跑）：

1. 重新合成（af_heart / phonemize en-us / speed 1.0，音节切片 0.92）——注意**重新合成本身就比旧资产好 12dB**（旧资产可能是更早批次），south 从 -38.8 直接到 -26.8；
2. 对「元音结束后的摩擦尾段」做平滑增益（30ms 渐入 / 20ms 渐出，最多 +12dB），把 θ 抬到 -20dB 左右；
3. 落盘 64k/24k/mono，同步 `docs/viki/wordbank/media/*/audio/<slug>-us.mp3`（闸门 L0 的 `audio_pair_drift` 会拦）。

**south 本次结果**：`us/south.mp3` θ 从 -38.8dB / 10ms → **-22.1dB / 80ms**，时长 0.683s（<1.5s 闸门），音节切片 `syl/south_0.mp3` 同步重做（0.747s / -21.6dB）。对比图见 `C:\Users\robb\viki-build\south_fix\theta_compare.png`。

**为什么不做成全库自动扫一遍就批量刷**：θ 太轻是「按词偶发」（bath -18 / cloth -17 / truth -21 都正常），批量重合成会把本来正常的 1000+ 条一起动了；正确姿势是先扫出低于阈值的那批，再逐条重合成 + 补强，和 §2 的「按词混用音色」同一原则。

### 9.1 批量修（2026-12-10，用户拍板「批量修」）

17 个词 + 4 条短语一次性重做，入口仍是 `tools/tts/fix_wordfinal_theta.py`（新增 `--batch`，逗号分隔，一个词里的空格不会被拆开）：

```
...\kokoro\venv\Scripts\python.exe tools\tts\fix_wordfinal_theta.py --batch --out . ^
  --word "south,mouth,...,seventieth,sixtieth,eighth,strength,twentieth,go well with,deal with,to begin with,catch up with"
```

批量时踩到的三个坑，已写进脚本：

1. **增益只许抬不许压**。原版 `gain = target/cur` 在合成出来本来就够响（≥ target）的词上会变成衰减，mouth 从 -21dB 被压成更闷的尾音；现在 `gain = max(1.0, ...)`。
2. **音节分片不能整组重建**。分片是「一个音节一条」合成出来的，重合成会把重音标记一起换掉（`sˈɛvəntˌiəθ` → 切片 `sˈɛ / vən / tˌi / əθ`），seventieth 的 `_0/_1` 因此变声。现在**只重建含 θ/ð 的那个分片**，其余原样保留。
3. **重合成是确定性的**。同一音素、同一音色、同一 speed 出来的字节完全一致，所以「修完看 git status」能直接当验收：没变化的分片/整词，说明它本来就不缺血。

`tools/tts/syllabify.py` 一并收进仓库（脚本要用它算分片，原来只存在于 viki-build 的临时目录）。

结果（尾段 4–8kHz 高频能量，dBFS；旧=git HEAD，新=工作区）：

| 词 | 旧 | 新 | 词 | 旧 | 新 |
|---|---|---|---|---|---|
| south | -9.0 | -8.6 | fifteenth | -34.0 | -10.2 |
| mouth | -34.0 | 0.0 | growth | -22.2 | 4.0 |
| earth | -26.1 | 1.6 | seventieth | -22.1 | -22.1 |
| with | -21.6 | 1.0 | sixtieth | -22.8 | -20.0 |
| worth | -21.1 | 0.3 | eighth | -27.7 | -17.9 |
| north | -21.8 | 2.2 | strength | -16.3 | -14.2 |
| health | -30.5 | 2.6 | twentieth | -11.2 | -8.6 |
| both | -27.4 | 0.1 | 四条短语 | -17.6~-22.6 | -16.6~-20.9 |
| month | -26.7 | 0.2 | ninth | -32.9 | -2.2 |

绝对 dBFS 只用来横向比（同一次导出、同样的 64k/24k 编码）；听感以真机为准，south 已被用户确认「听起来还可以」。

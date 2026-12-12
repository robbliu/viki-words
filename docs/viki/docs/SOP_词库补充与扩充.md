# SOP：词库补充与扩充（Viki Words）

> 适用场景：新增课本册次、给现有词条补音标/音节/例句/图片/音频、把云端的词包推到客户端。
> 原则：**先核对口径，再补字段；能量化就量化；不猜、不批量糊。**

## 0. 素材标准（定版，禁止分叉）

新增词一律沿用这一套参数，不再讨论、不改口径；**不得出现新旧两套并存的素材**。

**图片**
- 512×512 webp，quality 82（单张 10–15 KB，155 张合计约 1.9 MB）
- 暖橙主色 #FF8A3D、底色 #FFF8F0、扁平矢量、圆角、主体居中 70%、无边框、无文字（数字/星期类例外见 6.2）
- 人物一律套用 6.1 的四张真人参考（小女孩 / 小男孩 / 成年男子 / 成年女子），同角色全库同一张脸

**音频（2026-12 起：Kokoro 引擎，定版）**
- 引擎：`kokoro-onnx 0.6.1` + `kokoro-v1.0.onnx`（82M，opset 20）+ `voices-v1.0.bin`，模型与音色都在 `C:\Users\robb\opt\kokoro\`
- 必须在独立 venv 里跑：`C:\Users\robb\opt\kokoro\venv\Scripts\python.exe`（`onnxruntime 1.19.2`）。主环境 ORT 1.16.3 只支持到 opset 19，加载不了这个模型
- 音色：美音 `af_heart`、英音 `bf_emma`（英音必须传 `lang="en-gb"` 重新音素化）
- 一律 `is_phonemes=True` 直接喂 IPA，**不经过 G2P 猜读音**（这是 `ni` 被读成「N-I」的根因）
- 参数：整词 speed 1.0；音节片段 speed 0.92；`trim=True`（模型自带首尾裁切，不再跑外部裁静音脚本）
- **mp3 64 kbps、单声道、24 kHz**（`-b:a 64k -ac 1 -ar 24000`）
- 落点：整词 `assets/audio/{us,uk}/<slug>.mp3`；音节 `assets/audio/syl/<slug>_<i>.mp3`
- 音节键是**「词 + 序号」**，不是片段字符串：同一个拼写片段在不同词里读音不同（`re` 在 `record` / `rent`），旧的片段键方案必然串音
- 验收（与闸门 L0 同一口径，2026-12-08 定稿）：整词 soft 2.2s / hard 2.8s，短语与整句词条（`word` 含空格）soft 3.5s / hard 4.5s，超 soft 记 warn、超 hard 记 fail；音节片段 ≤ 1.4s（实测 p50 0.77s、max 1.18s，从未触碰，保留）；每条 `ffprobe` 校验 `24000,1,64000`
- 成本：整词约 6–12 KB、音节片段约 5–8 KB，全库合计约 65 MB

**校验口径**
- 只要有一批素材的参数与本标准不符，**整体按本标准重刷**，不做局部兼容。
- 同一 slug 的多词（大小写/标点差异，如 `May`/`may`）共用同一文件，属正常，不需要单独生成。
- 校验结果记录在 `docs/audio_progress.log` 与交付说明里（文件数、异常数）。

## 0.1 角色分工

| 环境 | 职责 |
|---|---|
| 云主机（Linux） | 纯数据产物：词表解析、音标/音节补丁、例句、图片批量生成与压缩、TTS 音频、校验脚本。**不改 Kotlin**（云端仓库落后于 PC，改现有文件必冲突） |
| PC（Windows） | 唯一构建源：读 assets、导入逻辑、UI、出包、真机自检、git push |

规则：PC 离线时云端把数据做完；PC 在线且效率更高就切 PC；只能在 PC 做的等 PC；**最终代码必须同步到 PC 并 push GitHub 做备份**。

## 1. 数据源与目录

| 内容 | 路径 |
|---|---|
| 词表（18 册声明 / 12 册有词） | `anki-fork/AnkiDroid/src/main/res/raw/viki_library.json`（字段 `w/c/p/b/u`） |
| 教材词包 schema | `docs/wordbank/schema.json`（`book.code` 形如 `BJ-1A`） |
| 打包好的 apkg | `dist/*.apkg`、`dist/VikiWords-全库.apkg` |
| 基础词库 | `AnkiDroid/src/main/assets/base_words.json`（155 词） |
| 词形变化表 | `AnkiDroid/src/main/assets/word_forms.json`（164 条） |
| 基础词图片 | `AnkiDroid/src/main/assets/base/images/<word>.webp` |
| 词条音频 | `AnkiDroid/src/main/assets/audio/{us,uk}/<slug>.mp3` + `audio/manifest.json` |
| 生成脚本 | `tools/make_base_words.py`、`make_word_forms.py`、`fill_syllables.py`、`fill_ipa_bj.py`、`fill_examples.py`、`build_apkg_all.py`、`build_audio.py`、`trim_audio_silence.py`（裁静音） |  

## 2. 标准流程（八步）

## 2.1 词条字段写入规范（写 note 之前必读）

一个 note 的 `flds` 固定 **16 个字段**，用 `\x1f` 分隔。以下顺序已用真实 note 核对（`become`，id 1796143395761）：

| 序号 | 字段 | 示例 / 规则 |
|---|---|---|
| 0 | 单词 | `become`；短语原样 `turn off` |
| 1 | 音标 | `/bɪˈkʌm/`，带斜杠，英式为主 |
| 2 | 空 | 历史占位，保持空 |
| 3 | 词性 + 释义 | `v.变成，开始变得，成为`；多个义项**换行**分条，每条以词性缩写开头 |
| 4 | 例句英文 | 一行一句，用 `\n` 分行 |
| 5 | 例句中文 | **行数必须与英文字段完全相等**，逐行对应 |
| 6 | 图片 | 文件名 `513.webp`（只挂第一条例句） |
| 7 | 空 | — |
| 8 | 空 | — |
| 9 | 音节拼写 | `be-come`（用 `-` 按拼写分段；短语留空） |
| 10 | 收录标签 | `XSC-LINK-800` 这类词书码 |
| 11 | 单元 | 无单元写 `0`，不猜 |
| 12 | 空 | — |
| 13 | 词形 | 一行一条：`becomes::第三人称单数` |
| 14 | 常搭配 | 一行一条：`become a teacher::成为老师` |
| 15 | 易混 | 一行一条：`get::变得（口语，后面常接形容词）` |

**硬规则**

1. **词性缩写只允许这 14 个**：`n.` `v.` `vt.` `vi.` `adj.` `adv.` `prep.` `conj.` `pron.` `num.` `art.` `int.` `aux.` `phr.`（界面 `VikiComponents.POS_CN` 只映射这些）。新词要用 `modal.` `abbr.` 这类新缩写，**必须同时改 `POS_CN`**，否则卡片上直接裸露英文，甚至不显示药丸。
2. **例句最多 3 条**：`parseVikiExamples` 按 `\n` 切分、一一配对后截断到 3 条，第 4 条起静默丢弃。
3. **中英行数不等 = 错位**：中文少一行时后面会整体错配（第 2 条中文贴到第 1 条），中文多一行则被丢。
4. **只有首条例句有图位**：图片字段只服务第 1 条，第 2、3 条写图也不会显示。
5. **三字段（词形 / 常搭配 / 易混）一律 `英文::中文`，多条用换行**，不要用 ` / ` 或 `、` 拼在一行。
6. **例句里的目标词高亮是程序按变形自动匹配的**（`vikiHighlight` 自动认 -s/-ed/-ing/-er/-est/-ly），**正文里不要手写加粗或括号标注**。
7. **界面「收录于《七年级下》」不等于字段 10 的标签**（`XSC-LINK-800` 也会显示成某册）：新册上线后必须在真机打开只读卡核对**册名 + 单元**，不要只信数据文件。

## 2.2 出包与真机自检（改完词库必做，PC 是唯一构建源）

1. 出包：`cd C:\Users\robb\viki\anki-fork` → `.\scripts\build-pc.ps1`（脚本自己设 JDK21 / Android SDK / MinGit / keystore，产物落 `C:\Users\robb\viki-build\out\viki-<MMdd-HHmm>-debug-arm64-v8a.apk`，末尾会用 `apksigner` / `aapt2` 打印签名与包名）。约 2–4 分钟。
2. 改 Kotlin 后遇到莫名的编译错误，先删 Kotlin 增量缓存再跑：`Remove-Item -Recurse -Force .\AnkiDroid\build\kotlin\compileFullDebugKotlin\cacheable`。
   **注意**：直接敲 `.\gradlew --stop` 会因为没设 `JAVA_HOME` 报错（构建脚本里才会设），要停守护进程就自己先 `$env:JAVA_HOME="C:\Users\robb\opt\jdk-21.0.13.1+2"`。
3. 装机：`adb -s <设备> install -r <apk>`；debug 包名是 `com.robb.vikiwords.debug`（启动 `am start -W -n com.robb.vikiwords.debug/com.ichi2.anki.viki.VikiHomeActivity`）。
4. 真机自检顺序（按顺序看，一条不过就停）：
   - 词书页：新册出现在对应学段，册名 / 词数 / 单元对得上；空册显示「这个词书还没录词」而不是空白。
   - 只读卡：词性显示中文、三字段（词形 / 常搭配 / 易混）各有小喇叭、例句条数正确、**只有第一条带图**；**音标行只有一个音位且与音频读音一致**（卡面音标来自 `viki_library.json`，改过 `ipa` 必须先跑 `sync_library.py` 再出包）。
   - 例句喇叭：走第 8 步的 dump + ASR 校验。
   - 学习卡背：与只读卡同源（同组件），抽查 1 个词确认没有两套样式。
   - 导入过 apkg 的机器：`md5sum` 比 `collection.media` 与 apkg 内媒体，确认旧音频没被"同名跳过"留在机器上。
5. 设备取证：音频必须 `adb exec-out run-as com.robb.vikiwords.debug cat files/tts/last_sentence.wav > x.wav`（`exec-out`，**别用 PowerShell `>`**）；截图 `screencap -p` + `pull`。
6. 收尾：PC 工作区 `git add` → `git -c user.name=robb -c user.email=robbliu@gmail.com commit --no-verify` → `git push origin main`（`--no-verify` 是因为 ktlint pre-commit 在没设 `JAVA_HOME` 时会失败）。

### 第 1 步：核对词数口径（**强制**）
- 先算清「这册/这本词书到底多少词」，与教材目录或词书页数比对，误差超过 2% 先查清原因再往下做。
- 常见坑：`BJ-6B.apkg` 是空包（0 条），`viki_library.json` 却声明了 18 册。新册缺失时**留空不造假**，等源数据到位再补。
- 输出：`册次 / 词条数 / 去重后数 / 与源差异说明`。

### 第 2 步：单元归属
- 单元能对上教材目录就直接用；**对不上就不切**，留空并在 `unit_source` 标 `inferred`，绝不平均分配。
- 一句话：宁可没有单元，也不要错的单元。

### 第 3 步：音标
- 必填，英式为主，人工整理，`ipa_source=manual`。
- 多音节词重点核对重音位置；`aunt /ɑːnt/`、`orange`、`tomato` 这类英美差异单独列出待抽查。

### 第 4 步：音节
- `pyphen(en_GB)` 机器切分 + 人工表修正，字段 `syllable/syllable_source`。
- **pyphen 的「每侧至少 2 字母」限制会让短词不切**：`body/classroom/apple/hobby/pretty/funny/carry/around/forest` 必须人工补（脚本里 `MANUAL_SYLLABLES`）。
- 短语（含空格）**不切音节**，标 `skipped`，按整句朗读更自然。

### 第 5 步：例句
- **必须人工手写小学级简单句，禁用模板批量生成**（`I have a apple` 这种机器句子一律不合格）。
- 每词一英一中，句子只用该年级已学词汇 + 该词本身，长度控制在 5–8 词。
- 存量例句已 100% 覆盖（1452/1452），新增词沿用同一口径。

### 第 6 步：图片

#### 6.1 人物形象对照表（**固定，不得自创**）

卡片里出现人物时，一律套用下表这四张真人参考图，保证全库是"同一家人"：

| 角色 | 参考照片 | 特征锚点 | 对应词条 |
|---|---|---|---|
| 小女孩 | 姐弟合影（三张任选，注意第三张戴眼镜——**卡片里不戴**） | 齐刘短发、圆脸、十岁左右 | girl / sister / 学生里的女生 / 走·写·喝·站·跳舞等动作主体 |
| 小男孩 | 同上 | 短寸头、圆脸、八岁左右 | boy / brother / kid / children / student / 跑·读·画·玩·吃·睡·坐·身体·头·脖子等 |
| 成年男子 | 夫妻照（路上白 T 恤、影楼礼服两张） | 黑短发、圆脸、酒窝 | father / dad / uncle / parents（其一） |
| 成年女子 | 同上 | 长黑发、笑容温柔 | mother / mom / aunt / parents（其一） |

- `parents`、`family` 这类复数/家庭词：**必须同时用齐两个大人 + 两个小孩**，不要自己另画四个人。
- `uncle / aunt` 沿用同一对成年男女的脸，靠**服装区分**（叔叔：深橙衬衣 + 卡其长裤 + 手提包；阿姨：深橙披肩 + 半身），不要换成陌生人。
- 做成卡通形象时**保留发型、脸型、年龄感**即可，不追求写实肖像；同一角色在所有卡片里必须高度一致。
- 重绘前先确认旧图是否已用过照片：本项目 2026-11-29 已把 20 张儿童卡 + 6 张家庭卡全部按上述参考重做，后续新增词直接参照，不要再从零想人设。

#### 6.2 身体部位类卡片的标注规范（**强制**）
器官单独拎出来画，孩子认不出「这是什么部位」，所以**必须让部位被指着或被框住**，按下面的优先顺序：

1. **卡通手手指**（最自然）：`neck` 用侧身像 + 一只卡通小手手指向脖子。
2. **橙色圆头箭头**（手指不到时）：`eye`、`nose`、`finger` 用箭头指向目标部位。
3. **橙色圆角框 / 椭圆圈 / 长框**（有范围时）：`head`（框住下巴以上）、`hair`（框只包头发）、`face`（椭圆圈只包脸）、`ear`（侧脸 + 小方框圈耳朵）、`mouth` / `tooth`（小方框圈嘴/牙齿）、`hand`（方框圈手掌）、`arm` / `leg`（细长框包整条肢体）、`foot`（抬起脚 + 小框圈光脚）、`body`（竖长框圈躯干）。
4. 标注物统一：**橙色描边 + 白色内描边**，不加任何文字。

配套约定：
- 凡卡片里出现人物，一律用 6.1 表里的小男孩 / 小女孩作参考（部位卡默认用**小男孩**，保证 15 张身体卡是同一个孩子）。
- 光脚卡（`foot`）不穿鞋袜，否则「脚」被鞋遮住；`leg` 的框要包到鞋子，`arm` 的框要包到掌心。
- 2026-11-29 已按此规范重做全部 15 张身体卡，见 `docs/assets/图卡总览_身体部位.png`。

#### 6.3 画风参数
- 风格：暖橙 #FF8A3D、扁平矢量、圆角、主体居中 70%、米白底 #FFF8F0、无边框、**除特殊说明外无任何文字**。
- 人物统一「圆头简笔 + 橙色系衣装」，肤色为**正常浅米色**——模型很容易把脸部整块涂成橙色，提示词里要显式写「正常浅米色肤色，不要整个脸涂成橙色」。
- 动作词每词换主体、画法不变；颜色词用单一纯色物料（红蝴蝶结、蓝气球、橙橙子、紫茄子）。
- 例外（已确认）：数字卡写卡通阿拉伯数字 + 同数量圆点；星期/今天/明天/昨天/月/年卡写中文，**不出现英文缩写**。
- 产出：512×512 webp，quality 82，单张约 11–15 KB；脚本自动扫描目录回填 `image` 字段，禁手写清单。
- 质量红线：部位特写必须**指向明确**（`neck` 要加箭头）；易混概念必须能一眼区分（`morning` 明亮放射光 vs `evening` 灰调晚霞）。

### 第 7 步：音频（Kokoro 音素合成，**固定四道工序**）

1. **音素化**：`Kokoro.tokenizer.phonemize()` 出 IPA（美音默认、英音传 `lang="en-gb"`），再做归一化 `tʃ→ʧ`、`dʒ→ʤ`、`ɾ→t`。**禁止**直接把 `ni / ty / ter` 这种字母串丢给 TTS。
2. **切音节 = 按「词库拼写分段」切，不是按音系规则切**（`bcz\syl_align.py` 的 `split_by_spelling(word, phonemes, chunks)`）
   - 分段来源：库里 `syl` 字段的拼写段（`experience` → `ex|pe|ri|ence`）。段数必须与拼写段数一致，音系规则（最长合法 onset）会切出段数不符的结果，已废弃。
   - 算法：①按分段各自切字母（二合字母 `th/ea/oo/...` **绝不跨段**）②`bcz\syl_grapheme.py` 的 LTS 表 + DP 把「整词字母」对齐到「整词音素」③字母边界换算成音素切点，约束：不切在重音符号后、不劈开两个非央元音，越界就就近吸附 ④末段片段层把 `ɾ→t`、`ʔ→t`。
   - **禁止**拿片段单独跑 G2P（`ty` 会被当独立词读成 `taɪ`、`ni` 读成 `naɪ`）；必须整词音素化后按对齐结果切。
   - 为什么要把 `ɾ→t`：Kokoro 会把词内间元音的 /t/ 闪音化成 `ɾ`（`ty`=ɾi、`ter`=ɾɚ），整词连读没问题，孤立片段听起来像 "dy"，必须归一化；整词音频不做此处理。
   - 黄金样例（改动切分逻辑后必须逐字对得上）：`experience=ɛks|pˈiə|ɹɪ|əns`、`university=jˌuː|nɪ|vˈɜː|sᵻ|ti`、`theatre=θˈi|ətɚ`、`watermelon=wˈɔː|tɚ|mˌɛl|ən`、`computer=kəm|pjˈuːt|ɚ`、`emergency=ɪ|mˈɜː|ʤənsi`。
   - **切分六条硬规则（2026-12-03 定稿，新增词本一律照此执行，不得临场自创）**：
     - **A｜无元音段必须并**：段内没有元音核（`comfortable` 的 `fort`=`ft`、`typically` 的 `cal`=`k`、`photographer` 的 `ph`=`f`）不能单独成段，并入前段；落在词首则并入后段。
     - **B｜`ð` 归后段**：仅当段尾是 `ð` 且后段以弱元音（`ə/ɚ/ɪ/ᵻ`）开头，把 `ð` 移到后段（`to-geth-er → to-ge-ther`、`moth-er → mo-ther`）。**`v/z/ʒ` 不进这条**——会把 `puzzle` 切成 `pu-zzle`、`moving` 切成 `mo-ving`，是改坏不是改好。
     - **C｜无核段补 `ə`**：分段字母不能动时（`temperature` 的 `pe`、`basically` 的 `cal`），在**音素层**补一个 `ə`（`p`→`pə`、`k`→`kə`），字母分段保持原样。这是唯一被允许的「段内含元音」补丁。
     - **D｜合并到 1 段即无胶囊**：按 A/B 合并后只剩 1 段时，库里 `syl` 置空、并从 `manifest.wordSyllables` 摘除该词；界面因 `splitSyllableChunks` 拿不到 `-` 而不渲染胶囊 —— 即「**无音节就不显示胶囊**」，绝不留点了没音的胶囊。
     - **E｜禁止全量按音系规则重切**：`daughter→dau-ghter`、`policeman→po-li-ceman`、`housework→hou-sework` 这类会切进二合字母/跨静音字母。胶囊是「看字母读」的载体，**字母块完整性优先于好听的音系边界**；只做 A/B/C 三条定向修，不做全库重切。
     - **F｜段内次重音 `ˌ` 一律删**：`information` 的 `ˌɪn`、`volleyball` 的 `bˌɔːl`、`dictionary` 的 `nˌɛɹi` 这类，孤立成段会被读成"一个字里两个重音"，尾巴听起来像多出一个音。生成片段前把 `ˌ` 删掉、**保留 `ˈ`**，分段与字母块不动。2026-12-03 已对全库 176 词执行（`sylmap_fix.jsonl` 里 `note=strip secondary stress`），新词一律生成时就删，不要等事后修。
3. **合成**：逐音节 `create(syl_ipa, voice, speed=0.92, is_phonemes=True, trim=True)`；整词 `create(word_ipa, voice, speed=1.0)`；ffmpeg 转 64k/24k/mono。
   - 产物 `audio/syl/<slug>_<i>.mp3`，并写进 `manifest.json` 的 `wordSyllables[词小写] = ["audio/syl/<slug>_0.mp3", ...]`
   - 含空格（短语）或全大写（缩写）的词只做整词，不做音节段
   - **界面显示规则（强制）**：音节胶囊只在「`manifest.wordSyllables` 里真有这个词的音频」且「音频条数 == 库里的拼写段数」时才渲染。缺音频的词（短语、缩写 `UN/LED/ICT/BDS`、单音节 `I`）整行不显示，**不许出现点了没声音的胶囊**；拼写练习里的分块喇叭同理，缺音频就只留字母格、不画喇叭。
4. **校验（fail-closed，过不了不许合并、不许出包）**：
   - **先跑 `python bcz\audit_syl.py`**（用 kokoro 的 venv），五条全库断言：段数 == 拼写段数；各段音素拼起来逐字符等于整词音素串（仅允许 `ɾ→t`/`ʔ→t` 归一化）；无空段；片段里不得残留 `ɾ`/`ʔ`；各段字母拼起来等于整词字母。外加 10 词黄金回归。**退出码非 0 就停，修完再往下**，报告落 `bcz\audit_syl.json`。
   - 生成脚本 `kk_batch.py` 会因文件占用（`PermissionError`）漏词，合并后必须核对 `bad` 列表；漏的词用 `bcz\kk_fix.py <word...>` 补，补完 `sylmap_fix.jsonl` 会被 `kk_merge2.py` 一起读入。
   - `manifest.wordSyllables` 的每个路径都在文件系统里存在；`ls audio/syl | wc -l` = 数组条目总数
   - `ls audio/us | wc -l` 与 `ls audio/uk | wc -l` 一致，覆盖所有词条
   - 抽 5 条整词、5 条音节 `ffprobe`：`24000 Hz, mono, 64 kb/s`
   - 时长：整词 soft 2.2s / hard 2.8s、短语与整句 soft 3.5s / hard 4.5s、音节 ≤ 1.4s（与 `checks_static.py` 常量一致）；超 soft 的列清单人工看，超 hard 的直接 fail
   - **听检**：随机抽 10 个多音节词，逐段听音节，确认没有「字母串读音」和段首多余爆破音
   - **整词 ASR 听写（强制，2026-12-06 起）**：新增词**全量**跑、全库**里程碑/大改后**全量跑——
     `python3 audit_asr.py --lang us`（再 `--lang uk`），verdict 为 `trailing` 的一律当缺陷处理，不许放过。
     理由：`af_heart` 存在**音色级、逐词偶发**的「词尾增生 /i/」缺陷（`club`→"clubby"），文本、标点、切分都正常，只有听写能发现；历史上 3617 条里命中 56 条。`other` 人工抽查，`inflection` 放过。
   - **修法与音色纪律**：出现 `trailing` 时按 `af_heart → af_bella → af_sarah → af_nova → …` 逐个试合成，**每次立刻 ASR 复核**，只接受完全一致或单复数差异；全音色都不干净 → **回滚原音**，不硬改。换音色的词，其音节切片必须用**同一音色**重生成（否则一个词内部音色跳变）。**禁止把全库刷成单一音色**（详见 `AUDIO_VOICE_NOTES.md`）。

- 批量脚本：`bcz\kk_batch.py <shard> <N>`（多进程分片、按文件断点续跑、每片输出 `sylmap_<shard>.jsonl`）；单调试用 `bcz\kk_gen.py`（支持 `KK_SYL`/`KK_WORD`/`KK_TAG` 环境变量）。
- App 侧衔接：`VikiSpeech` 用 `wordSyllables` 查「词 + 序号」，`SYLLABLE_GAP_MS = 90`，按每段 `MediaPlayer.duration` 排下一段，不依赖 completion 回调。
- 工具链：`ffmpeg` 用 `C:\Users\robb\opt\ffmpeg\ffmpeg.exe`。

### 第 7.1 步：词尾摩擦音（θ / ð）太轻——判定与批量重修（2026-12-10 定稿）

用户嘴上说的「th 太轻 / th 没了」（`south` 首次报障）属于**音色级缺陷**，不是播放问题。纯听感报障一律**先量化再动手**，禁止凭感觉把全库重刷一遍。

1. **量化口径**：取「元音结束后的摩擦尾段」（10ms 帧，最后一帧 rms ≥ 25% 峰值之后，直到 rms 掉到 0.5% 峰值），算 `摩擦段 RMS / 元音峰值 RMS`（dB）。尾段 4–8kHz 的高频能量也可以直观看（θ 的能量就集中在这一带）。
2. **阈值**：同库词末 /s/ ≈ -10dB，自然英语词末 θ ≈ -20~-25dB。**低于 -31dB 判缺陷**（表现为只剩 10ms 可见、频谱 4–8k 空白）；-20~-31dB 只登记不重修。
3. **修法**（`tools/tts/fix_wordfinal_theta.py`，用 kokoro venv 跑）：
   - 重新合成（`af_heart` / `phonemize en-us` / 整词 speed 1.0 / 音节分片 0.92 / `is_phonemes=True, trim=True`）。**重新合成本身就能好 12dB**（旧资产是更早批次），θ 先回来一大截；
   - 再对摩擦尾段做平滑增益（30ms 渐入 / 20ms 渐出，最多 +12dB），把 θ 抬到 **-20dB 左右**——听得见，又不会糊成 /s/；
   - 落盘 64k/24k/mono，同时覆盖 `assets/audio/us/<slug>.mp3` 与 `docs/viki/wordbank/media/*/audio/<slug>-us.mp3`（L0 `audio_pair_drift` 逐条比 md5）。
   - 批量入口：`--batch --word "south,mouth,...,go well with,deal with"`（逗号分隔，短语里的空格不会被拆开）。
4. **三条纪律**（批量时都踩过）：
   - **增益只抬不压**：`gain = max(1.0, target/cur)`。写成纯 `target/cur` 时，合成出来本来就够响的词会被衰减成更闷的尾音（`mouth` 实测被压）。
   - **音节分片只重建含 θ/ð 的那一条**：分片是「一个音节一条」单独合成的，整组重做会顺带换掉重音标记（`sˈɛvəntˌiəθ` → `sˈɛ / vən / tˌi / əθ`），`seventieth_0/_1` 因此变声。其余分片原样保留。
   - **重合成是确定性的**：同一音素 + 同一音色 + 同一 speed 出来的字节完全一致。所以改完看 `git status` 就是验收——没变化的整词/分片说明它本来不缺血，别硬改。
5. **验收**：`scripts/build-pc.ps1` 的音频闸门（L0–L4）通过；整词时长 ≤1.5s（短语 ≤3.5s）；真机抽 3 条点读，人耳确认 θ 清楚、不发成 /s/。
6. **已修清单（2026-12-10，用户拍板「批量修」）**：17 词 `south mouth earth with worth north health both month ninth fifteenth growth seventieth sixtieth eighth strength twentieth` + 4 条短语 `go well with / deal with / to begin with / catch up with`。数值与频谱对照见 `AUDIO_VOICE_NOTES.md` §9 / §9.1。
7. **不做的**：不按音系规则全库扫一遍批量刷——θ 过轻是按词偶发（`bath -18 / cloth -17.8 / truth -20.8` 本来就正常），只修低于阈值的这一批，与 §4「严禁把全库刷成单一音色」同一条纪律。

### 第 8 步：整句朗读词典补丁（**新增或改词后强制，2026-12-07 起**）

App 里「例句 / 常搭配 / 词形」的朗读是**设备端实时合成**（sherpa-onnx + Kokoro int8），走词典分词，**不是**第 7 步那套预生成 mp3。这条链路查不到的词会**直接跳过、不回落 espeak-ng**，表现就是句子读出来少一个词（`She wants to become a doctor.` 听成 `She to become a doctor.`），而且时长只短几十毫秒，人耳极易当成"读太快"。

1. 抽新词库的英文文本（**口径固定为四个字段，缺一个就等于漏抽**）：
   按 `\x1f` 和换行拆开 → 丢掉含中文的行 → 按 `[\s\-—–/]+` 切块 → 取 `[A-Za-z][A-Za-z']*` 去重（音节字段的 `be-come` 必须拆成 `be` / `come`，否则会把 `Af-ri-ca` 这种拼接串当词）。
   - 必抽字段：`ExampleEn`、`Form`（词形）、`Collocation`（常搭配）、`Confusable`（易混）。
   - 2026-12-07 教训：补丁词典 `lexicon-extra.txt` 第一次只按"当时的词库"抽，之后词形/常搭配/易混三批字段才补齐，导致 `basketballs`、`schoolbags`、`histories`、`shoulds` 等 47 个变形没进词典、朗读时被静默跳过。**词形字段每补一批，就必须重抽一次语料、重跑一次补丁。**
2. 生成补丁词典（用装好 `misaki[en]` 的 venv）：
   `python tools/tts/make_lexicon_extra.py --model-dir <kokoro-int8-multi-lang-v1_0> --corpus-words <words.txt> --out AnkiDroid/src/main/assets/tts/kokoro/lexicon-extra.txt`
   - 脚本自动跳过 us / gb 两份官方词典已收录的词，只写两份都没有的；**键一律小写**（官方词典全是小写，查询前也会转小写，写大写等于没写）。
   - 有词因音素符号不在 `tokens.txt` 里被 skip 时脚本会打印，逐条人工看：改词条或明确接受"这个词不读"，**不许装没看见**。
   - 生成后核对条数只增不减（原始基线 1349 条），掉条数说明语料抽漏了。
3. **官方词典只读（硬规则）**：`lexicon-us-en.txt` / `lexicon-gb-en.txt` 一律不许修改，所有补丁只写 `lexicon-extra.txt`。理由：①它们是 Kokoro 上游产物，换模型/升级词典会整份替换，改的行无声蒸发；②两份都走 Git LFS，改完 commit 只是指针对象，`git diff` 看不出来，无法评审与回溯；③extra 加载排在最前，**先命中即先生效**，写 extra 等同覆盖官方词条，还留痕、可重生成。
   - 历史做法留档（可复用）：`wants / wanted / oranges` 是靠**同时挂 us+gb 两份**解决的（`lexicon-us-en.txt` 缺、`lexicon-gb-en.txt` 收了，见 `VikiKokoro.kt:82` 注释）；两份都没有的 `TV / Cities / Baicizhan / Af / Ame` 等 1350 个词，才用 misaki 算音素进 extra（提交 `904a2ce4`）。
4. **假形态不许靠词典救**：`coulds / coulded / coulding / shoulds / shoulded / houseworks / informations` 这类是词形字段批量套规则造出来的、英语里不存在的形态。给它们补音素等于教孩子错词，**必须改词形数据**（情态动词、不可数名词不加 `-s/-ed/-ing`）。闸门 L2 把它们单列为 `bad_morphology`，就是为了和"缺词典"区分开。
5. 出包后真机抽验：挑新增词里**最难读的 3 条**（缩写 `TV`/`CBD`、专有名词 `Baicizhan`、变形词 `wants`）点例句喇叭，然后
   `adb exec-out run-as com.robb.vikiwords.debug cat files/tts/last_sentence.wav > x.wav`（**必须 `exec-out`**，用 PowerShell `>` 重定向会把二进制写坏），再 ASR 听写；同时 `adb logcat -d | Select-String "OOV"` **必须为空**。
6. App 侧加载顺序固定 `lexicon-extra.txt → lexicon-us-en.txt → lexicon-gb-en.txt`（美音在前、英音兜底）。老版本已解压的目录只增量补 `lexicon-extra.txt`，不整包重解压 165MB。
7. **静态预检（不用等真机，改完必跑）**：`python3 docs/viki/tools/audio_gate/gate.py --levels L2` —— 把词库全部朗读文本逐词查三份词典，`oov` / `inflection_missing` / `bad_morphology` 全为 0 才算这一步过了。这一步能算出"运行时一定会丢的词"，比真机抽查靠谱得多；真机抽查只验证"补进去的词确实读得出来"。

## 3. 交付前校验清单

0. **音频闸门（强制，fail-closed）**：`python3 docs/viki/tools/audio_gate/gate.py`（日常 `--probe 60` 抽查，出包前全量）。L0/L1/L2 退出码必须为 0；L3 听写与 L4 黄金集在 PC 上跑全量。判据、触发矩阵、豁免登记见 `音频闸门_SPEC.md`。**闸门不过不许出包，口头豁免无效。**
1. `base_words.json` 的 `count` 与 `items` 实际数一致。
2. 每个词 `ipa / syllable / image / audio` 四字段覆盖率打印出来，缺的列清单。
3. 图片：`ls assets/base/images/*.webp | wc -l` 与「有多少词有 image 值」一致；抽查 10 张无文字、无边框。
4. 音频：**先 `audit_syl.py` 退出码为 0**（全库切分断言 + 10 词黄金回归），再核 `ls audio/us | wc -l` 与 `ls audio/uk | wc -l` 一致；抽 3 条 `ffprobe` 确认 64 kbps 单声道 24 kHz；音节按 `manifest.wordSyllables` 逐条核对文件存在，总数与 `audio/syl` 文件数一致；整词 soft 2.2s / hard 2.8s、短语与整句词条 soft 3.5s / hard 4.5s、音节 ≤1.4s（与闸门 L0 常量一致，2026-12-08 统一口径，见 `音频闸门_SPEC.md` §6）。
4.1 整词听写：`audit_asr.py` 跑完，`trailing` 为 0（新增词全量；全库每轮大改后全量），`other` 已人工过一遍。
5. 词形表：答案不在干扰项里、三条干扰项互不重复。
5.1 音节胶囊：抽查 3 个短语/缩写词（如 `go to school`、`UN`、`LED`）确认界面上**不出现**音节胶囊；再抽 2 个多音节词确认胶囊数与音频数一致；再抽 1 个合并成单段的词（如 `button`、`drive`）确认**不显示胶囊**且整词仍能读。

6. 整句朗读：新增/改动的词跑过第 8 步；真机抽查 ≥3 条陷阱例句（缩写 / 专有名词 / 变形词），`files/tts/last_sentence.wav` 的 ASR 听写完整，`logcat` 无 `OOV word skipped`。
7. 字段规范：新词条按 2.1 的 16 字段落库（抽查 3 条打印 `flds` 下标）；词性缩写全部在 `POS_CN` 里；例句中英行数相等且 ≤3 条；三字段是 `英文::中文` 换行写法；真机核对「收录于」册名与单元。

## 4. 已知坑（踩过一次就别再踩）

- **词尾 θ/ð 补强只能抬不能压**：`gain = target/cur` 在「合成出来本来就 ≥ target」的词上会衰减，`mouth` 就被压得更闷；改成 `max(1.0, ...)`。另：音节分片**只重建含 θ/ð 的那一条**，整组重建会换掉重音标记导致变声（`seventieth_0/_1` 实证）。详见第 7.1 步。
- **官方 TTS 词典只读**：`lexicon-us-en.txt` / `lexicon-gb-en.txt` 不许改（上游产物 + Git LFS 看不出 diff），补丁一律进 `lexicon-extra.txt`（加载顺序最前，先命中先生效）。
- **补丁词典语料会过期**：`lexicon-extra.txt` 是按"生成那一刻的词库"抽的。词形/常搭配/易混字段每补一批，必须重抽语料重跑 `make_lexicon_extra.py`，并用 `gate.py --levels L2` 验零。2026-12-07 就是因为漏了这一步，47 个变形在朗读里被静默吞掉。
- **本机「删除」一律进回收站**：`os.remove`、`shutil.rmtree`、`Remove-Item` 实测都走回收站（不是删掉即消失）。所以合并音频**禁止 `rmtree` + `copytree` 整目录**——`us/uk/syl` 全量重拷一次就是 13,039 个文件进回收站，跑几轮就能堆出十几万文件、2 GB+。合并只走增量同步（`bcz\kk_sync.py`，`kk_merge2.py` 已改为只拷差异），删旧分片用 `os.remove` 且只删确定要删的那几个。
- 词库里 `syl` 字段来自百词斩的**词典断行**音节（按构词），不是语音音节：`fort`/`cal`/`ph` 这类无元音段就是这样来的。用它切音频必须过 A/B/C 三条规则，否则必然出现「字母串读音」。
- 段内残留次重音 `ˌ`（`ship=ʃˌɪp`、`ball=bˌɔːl`）会产生怪尾音；生成音节片段前一律把 `ˌ` 删掉（保留 `ˈ`）。这条已升级为硬规则 F，全库 176 词已执行，不要再按"个案"处理。
- **手写音素必须用 IPA 字符，不能用 ASCII 近似**：`ɡ` 是 U+0261，写成 ASCII `g`（U+0067）Kokoro 词表里查不到，会**静默吞掉这个音**（`photographer` 的 `tˈɑːg` 听不出 g，谱重心与无 g 完全相同）。同样别写 ASCII `:`（要 `ː`）、别用 `'` 代替 `ˈ`。校验办法：改完音素先看 `len(整词音素串)`，再抽该段听/看时长——被吞的音不会让片段变长。
- 音节片段里出现「听起来像别的音」的，先排查字符层面再怀疑模型：漏字（见上一条）、多出本不属于该段的弱元音（词首段多一个 `ə/ɪ` 会读成"一"）、浊擦音段尾清化（`ð` 在段尾读成 `θ`，规则 B 治的就是这个）。
- **「有些词音色不一样」不是 bug**：46 条美音整词用的是 af_bella/af_sarah/af_nova，因为它们修好了 `af_heart` 的词尾增生 /i/ 缺陷（`club`→"clubby"）。**严禁为了"统一"把全库刷成单一音色**——回 af_heart 会让 45 个词复发，换 af_bella 要把 3571 条正常音频重造重验。`manifest.voices` 只是批次标签，不逐条记录实际音色，疑问一律查 `AUDIO_VOICE_NOTES.md`。
- **音频缺陷只能靠听写发现**：文本正常、切分正常、加点标点改点语速全部无效，频谱上就是词尾多一段元音。新增词不跑 `audit_asr.py` 就等于没验；别用 tiny 模型跑（`base.en` 是下限，`trailing` 判空不代表没问题）。
- **例句的中英是两个独立字段，靠行号配对**：中文少写/多写一行不会报错，只会静默错位；改例句后必须 `flds.split("\x1f")[4].count("\n") == [5].count("\n")`。
- **例句第 2、3 条不配图**（`VikiExampleCard` 只在首条渲染图位），别白做图。
- **例句里出现大写缩写 / 专有名词 / 不常见变形**（`TV`、`CBD`、`Baicizhan`、`Doraemon`）会牵动设备端整句朗读的词典，必须走第 8 步，否则句子读出来少词。
- **词性写错缩写不会报错**：`modal.` `abbr.` `num`（丢点）这类界面直接裸露或整行被当词性，加新缩写先改 `POS_CN` 再落库。
- **整句朗读丢词 ≠ 播放故障**：Kokoro 分词只认词典，缺词是**整词消失**，时长只短几十毫秒（`wants` 的 /s/ 只有 88ms、响度约元音的 1/5），别靠人耳也别只看时长——一律抓 `files/tts/last_sentence.wav` 过 ASR 定性。2026-12-07 已补 `lexicon-extra.txt`（全库 1350 词，`904a2ce45b`）；新增词库必须重跑 `tools/tts/make_lexicon_extra.py`，否则新词重演丢词。
- 用「把两个音素串拼起来」想修复连读是无效的：`is_phonemes=True` 下合并 = 两段拼接减停顿，模型不会重排韵律；只能按 A/B/C 改分段或改音素。
- 按能量谷从整词音频里找音节边界不可靠（`together` 会吞掉开头、`photographer` 末尾带爆破尾音），整词切片方案已废弃。
- prepareStudyDeck 的 searchTerm **最多 2 个**，第三个会被静默忽略。
- `db.query(sql, arrayOf(...))` 会抛 `SqlValue`，一律改内联字面量。
- 只 pull `collection.anki2` 会漏 `-wal`，必须两个一起拉，或先 `wal_checkpoint(truncate)`。
- 设备无 `sqlite3`，诊断要在 PC/云端 pull 下来用 Python 读。
- 图片生成模型容易把「米白底」画成场景背景，提示词要写死「背景完全留白，不画天空/云/树/地面」。
- 中文提示词里要出文字必须用中文引号“”标注，否则可能漏字或错字；生成后必须逐张核对文本。

- **云端克隆不能直接 `git add` 后提交**：仓库 2.2 万+ 文件，在云主机/新机器上 `git clone` 的 checkout 阶段可能失败（报 `Clone succeeded, but checkout failed`），此时**整个索引都被标成 deleted**，接着 `git add <一个文件>` 再 commit，就会把两万多条「删除」一起提交（2026-12-07 实际发生过）。正确做法：提交前先看 `git diff --cached --stat`，只有你要的那 1 个文件才 commit；已经提交错了就 `git reset --soft HEAD~1` → `git read-tree HEAD` → 重新只 add 那一个文件。
- **云主机只有仓库读权限**：`GITHUB_TOKEN` 是空的，`git push` 一律 `could not read Username` / `Invalid username or token`。所以云端只用来读代码和跑复现；**文档与代码的提交必须在 PC 上做**。万一只在云端改好了，用 `git format-patch -1 <commit> --stdout > x.patch` 导出，回 PC `git am --3way x.patch` 落地，别手抄内容。
- **单靠 ASR 判「词尾增生」会误判成灾（2026-12-07 实测）**：`base.en` 对**孤立短词**有强语言先验，会把干净音频硬听成短语——`box`→"Boxy"、`cook`→"Cookie"、`frog`→"Frogate"、`thank`→"Thank you."，连切到只剩 0.26s 的 `θæŋ` 它照样输出 "Thank you."。所以 `trailing` 判 defect 前必须补一步**声学核对**：看词尾那一段（`bcz\uk15_fix.py` 的 `tail_ratio` + 逐 100ms 帧的自相关峰值 `ac` 与谱重心 `cen`），只有「rms 高 **且** ac>0.5 **且** cen 低」才算真多读了一个浊音；纯噪声尾（/s/ /ks/ 的摩擦，ac<0.3、cen>2500）是幻觉，不要改。最终定稿仍以人耳为准。
- **音素串里的 `a` 与 `æ` 不是同一个音，短词上差别很大**：`phonemize` 输出的 `a` 在 Kokoro 里偏长偏拖，手写短词音素时改用 `æ` 能明显收干净——`hand` 用 `hˈand` 读 "Handing./Hand it."（0.60–0.90s），改 `hˈænd` 得 "Hand."（0.62s，尾能量比 0.01）；`thank` 用 `θˈaŋk` 0.79s、改 `θˈæŋk` 0.53s。另：音素串末尾加 `.`（`phdot` 模式）也能让短词收尾更干净，但加了点会拉长 0.2–0.3s，两位数的取舍要听。**注意 `æ` 只对短词/闭音节有效，长词音素串不要盲改**（`phonemize` 的 `a` 在 `-ate`/`-al` 里是正常的）。

- **Kokoro 会静默跳过带重音符号的单词 token，整段短语少一个词也照常出文件（2026-12-08 实证）**：`be interested in` 的音素串是 `biː ˈɪntɹɛstᵻd ˈɪn`，其中 `ˈɪn` 这种「主重音 + 单词」的写法不在 Kokoro lexicon 的键里，合成日志只打一行 `OOV word skipped: 'ˈɪn'`，输出音频照常写出，结果只剩 "be interested"（0.98s，ASR 听成 "The Interested In"）。同一音素串的未裁版（media 2.47s）是完整的，说明**这个残次品是重合成阶段产生的，不是裁剪切掉的**（把 2.47s 版过一遍 `trim_audio_silence` 的滤波得到 1.32s，in 完好）。规矩：① 合成前用 lexicon 自查每个空格分隔 token，查不到直接报错；② 合成后校验「输入词数 ↔ 输出语音段数」；③ 不许把"文件生成成功"当"合成成功"。
- **整词音频在仓库里有两套，必须同字节（2026-12-08 扫描）**：App 播 `AnkiDroid/src/main/assets/audio/<lang>/<slug>.mp3`，打 apkg 用 `docs/viki/wordbank/media/<code>/audio/<slug>-<lang>.mp3`。历史上两者各生成各的：media 是未裁静音的 Edge TTS 原始版（普遍比 assets 长 1.4–1.5s 静音），assets 是裁过静音的版本，中间还夹着 Kokoro 重合成。全库 2904 条引用里 2900 条时长差 ≥0.2s、只有 1 个词完全一致。**闸门一直只审 media，而用户听的是 assets**，`be interested in` 的 in 缺失就是这么漏掉的。改动任一侧后另一侧必须同源覆盖，L0 会逐条比 md5。
- **`assets/audio` 的 slug 是大小写合一的，缩写会撞掉单词（2026-12-08 实证）**：`slugify` 把小写拉平，三年级 `who`（pron. 谁，/huː/）和六年级 `WHO`（n. 世界卫生组织，字母 W-H-O）落到同一个 `who.mp3`，后生成的字母版把单词版覆盖了——用户听到的"who 读成三个字母"就是这个，不是模型读不准。修法：撞名词单独给 slug（`who` / `who_abbr`），`manifest.json` 的 `items` 用**原词大小写**各建一条（Kotlin 先精确匹配、再忽略大小写兜底），media 侧同步改成 `who_abbr-<lang>.mp3` 并更新该词条的 `audio_us/audio_uk`。新增缩写词条前，先跑一次「同 slug 不同词形/词义」撞名检查。
- **`lexicon-extra.txt` 的音素字段必须用空格分开**：写成一坨（`Lingling lˈɪŋɡəlɪŋ`）时 Kokoro 会把它当成**一个** token，查不到就整词丢掉。2026-12-08 用 `tokens.txt` 最长匹配给 196 条粘连条目补了空格，`checks_oov.py` 的 `lexicon_lint` 已把这类写法设成 fail。

### 4.1 个案定稿（音频已听检通过，**勿回退**）

| 词 | 分段 | 各段音素 | 定稿原因 |
|---|---|---|---|
| orange | `or-ange` | `ˈɔɹ \| ɪnʒ` | 原段尾不是"吃"的音，改后段尾音正确 |
| photographer | `pho-tog-rapher` | `fə \| tɑːɡə \| ɹəfɚ` | 第二段 g 丢失（ASCII `g` 所致），改 IPA `ɡ` |
| separate | `sep-arate` | `sep \| ɹət` | 第一段多出"一"的音，去掉多余弱元音 |
| other | `o-ther` | `ʌ \| ðɚ` | 第一段原为长音，改短促 `ʌ` |
| be interested in | 整句短语 | Edge TTS `en-US-AriaNeural` rate -20% + 逗号断句 `be, interested, in.` | 旧音（Kokoro 重合成）丢了尾词 in、0.98s；改为三词分段念，2.23s，人工试听确认 in 清楚（用户 2026-12-08 选定 B 版）。头一版 1.39s 完整但"短、轻"，未采用 |

这四个词改动只落在 `audio_kk2\sylmap_fix.jsonl`（`note=four-word pick`），重跑 `kk_merge2.py` 时会覆盖生效；改音素前先对照本表，别把定稿又改回去。

## 5. 版本与记录

- 每次词库变更在 `docs/wordbank/CHANGELOG.md` 记一行：日期 / 册次 / 新增或修改词条数 / 字段 / 执行环境。
- 词包 JSON 带 `schema_version`，图片与音频以文件存在为准（不写死清单）。
- 音节音频变更记录：2026-12-03 定向修正 52 词（A 类 38 / B 类 14，规则见第 7 步第 2 条 A–E）；同日 4 词个案定稿（见 4.1）；同日全库 176 词删除段内次重音 `ˌ`（规则 F，只改音素、分段不动，176 段重合成）；`audit_syl.py` 全过，包 `viki-1203-1157`。
- 2026-12-06：新增第 7 步「整词 ASR 听写」强制校验 + 音色纪律（`audit_asr.py`）；美音 46 词因词尾增生 /i/ 换音色（`c6ac62ca`），11 词回滚原音；音色权威说明见 `AUDIO_VOICE_NOTES.md`；同日启动 UK 全库听写审计。
- 2026-12-07：整句朗读词典修复——`lexicon-us-en.txt` 缺 `wants/wanted/oranges` 等变形（只有英音词典收录），改为「美音+英音兜底」；两份都缺的 1350 个词用 misaki 生成 `lexicon-extra.txt` 打进 assets（`5fc6764711` / `904a2ce45b` / 文档 `e25ec38f1a`）。真机 `She wants to become a doctor.`、`We can watch TV at my house.` 抓实际 PCM 过 ASR 均完整，包 `viki-1207-0228`。本 SOP 新增第 8 步与清单第 6 条。 
 - 2026-12-07（同日补）：新增 2.1「词条字段写入规范」——16 字段顺序、词性缩写白名单、例句 ≤3 条且中英行数必须相等、首条才配图、三字段 `英文::中文` 换行写法、「收录于」册名需真机核对；交付清单加第 7 条，已知坑补 4 条。
- 2026-12-07（同日再补）：新增 2.2「出包与真机自检」——构建脚本参数、Kotlin 缓存清理、`JAVA_HOME` 坑、装机与自检顺序、设备取音频必须 `exec-out`、commit/push 约定。
- 2026-12-07（同日三补）：已知坑补 2 条——云端克隆 checkout 失败会把整个索引标成 deleted（git add 单个文件就会提交两万多条删除）、云主机无 push 权限（文档必须在 PC 上提交，或云端用 format-patch 导出、PC 上 am --3way 落地）。
- 2026-12-07（同日四补）：UK 15 词尾音重修完成——`bcz\uk15_fix.py` 重建 15 个整词 + 5 个音节并写回 assets，旧文件备份在 `bcz\uk15_out\backup`；关键发现：音素 `a→æ` 能收干净短词（`hand` 由 "Handing" 变 "Hand." 0.62s）、孤立短词 ASR 有强先验会误报（切到 0.26s 仍听成 "Thank you."）。已知坑补 2 条（ASR 判据需配合声学核对、`a` vs `æ`）。
- 2026-12-08：**整词音频双套分裂专项**。人工试听 22 条 suspect，发现 `be interested in` 尾部 in 无发音；定位为 Kokoro 重合成时 `ˈɪn` 被判 OOV 静默跳过（0.98s），而闸门只审 media 未裁版，用户听的 assets 从未被审。修复：改用 Edge TTS 分段念（2.23s）并同步 assets + 两册 media 三处；全库扫描确认两套音频普遍不同源（2904 条引用 2900 条时长差 ≥0.2s）；SPEC 新增 L0「短语时长下限」与「双套音频同字节」两条判据，SOP 补两条已知坑。
- 2026-12-08（同日二补）：**统一方向定案 + 代码化**。ASR 对照证明 media 侧更准（he/book/fish/call 只有 media 读对），方向定为 `media → assets`；新增 `tools/unify_audio.py` 一次处理 2501 对（每条 media 裁首尾静音、96k/24k/单声道，写回两侧同字节），此后 L0 的 `audio_pair_drift` 恢复 fail。同日把 OOV 从纪律文字变成代码：新增 `audio_gate/checks_oov.py`（词→音素 token 全链路 fail + `lexicon-extra` 粘连 lint fail），挂进 L0；顺手修好 `Lingling` 等 196 条粘连音素。另修 `who`/`WHO` 撞名：三年级 `who` 用 `h ˈ u` 单独合成（不改官方词典，改走 extra 替身词条 `qwho`）、六年级 `WHO` 用 `W H O` 念字母，manifest 按原词大小写建档。

- **孤儿音频：`unify_audio.py` 只遍历「有 media 路径的词条」，assets 里多出来的 slug 没人管（2026-12-08 实证）**：`assets/audio/{us,uk}/wound.mp3` 在所有词库里都找不到对应词条（词库里只有 `wounded`，`wound` 只出现在 `confusable` 文本里），所以统一脚本遍历不到它，它一直留着重合成年代的坏音（ASR 两个语种都是 "Will and"，时长 uk 0.72s / us 0.84s 还各不一样）。重新用 Kokoro 按词典音素 `wound w ˈ u n d` 合成，两语种都是 0.77s、ASR "Wound"，已覆盖。规矩：新增任何「只在 confusable / collocation 里被提到」的 slug 都不算数；L0 的 `audio_orphan_file` 判据会扫 `assets/audio/<lang>/*.mp3`，slug 不在 manifest 任何一条上就 fail，`LEGACY_ORPHANS`（当前只有 `wound`）只记 note。
- **apkg 导入不会覆盖设备上已有的同名媒体（2026-12-08 实证）**：全库包导入后 4612 个媒体里有 788 个与包里字节不同，全是 12-06 那批旧音频占着名字，AnkiDroid 导入时按「同名已存在」跳过，词条字段换了、声音还是旧的（`a_m-us.mp3` 仍是 22797 字节的旧版）。规矩：真机更新整词音频后必须另行核验媒体字节——`adb shell "cd /sdcard/AnkiDroid/collection.media && md5sum *"` 与 apkg 内 `media` 映射逐个比，不一致就 `adb push` 覆盖，直到 mismatch 0。
- **一个词形只能有一份音频，多音义必须在词库层定口径（早前两轮已发现，本次拍板）**：App 按**词形**查 manifest，`a.m.` 两条（北京版 5 上 `abbr. /æm; əm/` 读 am、北师大版 7 上 `adv. /ˌeɪ ˈem/` 读 A-M）和 `wind` 两条（5 下只有 `/wɪnd/ 风`、7 下词条挂 `/wɪnd/, /waɪnd/`）都只能共用一份。2026-12-08 拍板：`a.m.` 统一读字母 A-M（两册 `ipa/ipa_us` 都改成 `/ˌeɪ ˈem/`），`wind` 正音位只留 `/wɪnd/`，`/waɪnd/`（缠绕、蜿蜒）挪进「易混」字段并注明本词表音频只读「风」。要让同一词形按义项出两套音频，必须把 manifest 从「词形索引」改成「词条 ID 索引」，属架构级改动，单独立项。

- 2026-12-08（同日三补）：**多音词口径收敛 + 孤儿音频补齐**。`a.m.` 两册口径统一为字母读 `/ˌeɪ ˈem/`（原北京版标 `/æm; əm/` 与唯一一份音频不符）；`wind` 正音位统一 `/wɪnd/`，`/waɪnd/` 降级写进「易混」并注明音频只读「风」；`wound.mp3` 这条孤儿按词典音素重合成替换（旧音 ASR "Will and"）；L0 新增 `audio_orphan_file` 判据（assets 音频必须被 manifest 引用）+ `LEGACY_ORPHANS` 白名单；`sync_library.py` 回灌搜索资产，`build_apkg_all.py` 重打 16 册 2920 词全库 apkg。
- 2026-12-08（同日四补）：**全库 apkg 真机导入跑通 + 媒体覆盖核验**。`vikiwords-all.apkg` 推到 `/sdcard/Download/viki/` 走 App「从 Download/viki 导入」，16 册全部落地（小学 tab 北京版 12 册、初中 tab 北师大版 6 册，`五年级上 169 词 · 已学 2` 等旧进度跟随），`who`/`WHO`/`a.m.`/`wind` 词条均已是新口径。发现并修掉导入不覆盖同名媒体的问题（788 个旧音频被 `adb push` 覆盖，复核 mismatch 0）。已知坑新增本条。
- 2026-12-08（同日五补）：**卡面音标与词库对齐**。`sync_library.py` 增加 ipa 回灌（此前设计上「不动 ipa」，导致 `wind` 卡面还显示 `/wɪnd/, /waɪnd/` 双音位、与只读「风」的音频不符）；本次改写 1210 条（多为词库英音 vs 资产美音差异），`a.m.`/`wind` 卡面均为单音位。出包 `viki-1208-1245`。

- 2026-12-12：**数字口径对齐 + 补录孤儿词 `chopsticks`**。
  - 三个数别再混用：`records` 页的「全库共 N 个词」= 库里 notes 的首字段（小写去重）词数，由 `VikiMasteryBadge.kt` 的 `loadMasteryCounts()` 现算；apkg 里的「条」= 笔记数（一个词出现在 5 册就有 5 条）；`viki_library.json` 的 `entries` = 词条行数（含跨册共用的重复词条）。三者不同源、不要求相等。
  - 补录前实测：notes 8136 / 去重词 3625 / 词条 3748（其中不同词形 3626）。差的 1 个是 `chopsticks`（entry 3519）：它没挂进任何册的 `entries`、也不在 `base_words.json`，所以从没进过包。全库这类"孤儿词条"共 31 条，其余 30 条都因同名词在别的册里有条目而侥幸进包。
  - 处置：按用户拍板补进**蝶变小学（XSC-DIEBIAN-PRI）**，`total` 1630→1631、`entries` 末尾追加 3519、`units` 末尾追加 **-1**（该册课次按目录 0..31 编排，查不到它的课次，按「归属不确定就不切、标推断来源」的规矩标"未分单元"）；`VikiBookWordsScreen.unitLabel()` 增负数分支显示"未分单元"，不硬塞某一单元。
  - 顺带修 `chopsticks` 原例句：原 `st` 三行里前两句完全相同（`I can use chopsticks.` 出现两次），改为手写三条不重复：`I can use chopsticks.` / `My sister eats noodles with chopsticks.` / `These chopsticks are new.`，中文同步。
  - 素材：配图 `wordbank/genimg/chopsticks.webp`（640px、q82、扁平卡通、白底无字，一碗面+一双筷子）；音频用 Kokoro 补 `assets/audio/{us,uk}/chopsticks.mp3` + `syl/chopsticks_{0,1}.mp3`（整词 1.0 / 音节 0.92，64k 单声道 24kHz，整词 uk 0.92s、us 0.90s），`manifest.json` 的 `items` 与 `wordSyllables` 同步。
  - 结果：包 20 册 / **8137 条** / media 3574 / 缺图 0 / 例句<3 条 0 / 断链 0；设备端直接 insert 该笔记+卡片（不重导整包），复核 notes 8137 / cards 8137 / 去重词 3626 / 蝶变小学 1631。
  - 已知遗留：另 30 条孤儿词条的册归属仍需逐条核对；`chopsticks` 原始出处其实是北京版四年级上第 4 单元（`wordbank/BJ-4A.json`），本次按用户指定只挂蝶变小学，未重复挂 BJ-4A。
  - 补录当天踩到两个坑，都已在代码/数据里修掉，后续补词照抄：
    1. **`units` 里写 -1 会把整本书的单元号平移一位**。`unitBaseOfBook()` 原来取 `units.min()`，加了负数后 min 变 -1 → base 判成 1 → 真实的第 1 单元（units=0，53 词）被标成「未分单元」，第 31 单元之后还少一档。已改为 `units.filter { it >= 0 }.min()` 判基准，并把负数课次排到 chip 列表末尾。真机复核：全部 1631 / 第 1 单元 · 53 / 第 2 单元 · 69 …，「未分单元 · 1」在末尾。
    2. **详情页配图读的是词库 JSON 的 `img` 字段，不是 note 的图片字段**。`VikiBookWordsScreen` 的详情页取 `entry.image`（= JSON `img`）解码 `collection.media/<name>`；只把图放进 `wordbank/genimg`、note 字段写了文件名，包和卡背都对，但详情页仍然空着。补词必须同时写 `img` 字段（`"img": "<文件名>.webp"`），否则包内 media 有图、页面上看不到。
    3. 配图主体要看词本身：`chopsticks` 第一版画的是「一碗面 + 筷子」，用户反馈「面条太抢眼、筷子不够大」，改为「一双筷子几乎占满画面对角线 + 右下角一只小白碗」才通过。规矩：**中文释义比英文词更重要**，图要直给这个词，别用搭配场景的配角抢主体。
4. **全库 `img` 字段不能靠"猜文件名"批量改**。想一次性修好详情页无图，第一步必须以设备端 `collection.media` 实际文件清单为真值（`adb shell ls /sdcard/AnkiDroid/collection.media > device_media.txt`），第二步只对"当前 `img` 在设备上不存在"的词做替换，候选优先级：note 第 7 字段写过的真实文件名 → 词名精确同名（含大小写/扩展名变体）。**不要**用模糊/前缀匹配（会把 `skiing` 对到 `ski.webp` 这类完全不同的词），也不要丢掉现有可用值。本次按此口径修 **158 个词**（原 `img` 为空 123 个 + `img` 指向设备上不存在的旧名 35 个），改完逐条校验"设备有 + 包内有"双在位，`build_apkg_unified` 复核缺图 0，重打 APK 真机确认 `VR` 详情页出图。同日按此口径补了 16 张：14 个真正无图的词（boys/girls/jiaozi/eggs/noodles/grapes/apples/bananas/oranges/pears/trees/flowers/ears/eyes）+ 纠正 `goods`（原挂 `good.jpg`）、`skiing`（原挂 `ski.webp`），画风统一"扁平卡通、纯白底、无字、主体占七成、640px webp q82"，落 `wordbank/genimg/`，同步改 JSON `img` 与设备端 note 第 7 字段、`collection.media.db` 索引。


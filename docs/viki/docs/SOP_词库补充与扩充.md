# SOP：词库补充与扩充（Viki Words）

> 适用场景：新增课本册次、给现有词条补音标/音节/例句/图片/音频、把云端的词包推到客户端。
> 原则：**先核对口径，再补字段；能量化就量化；不猜、不批量糊。**

## 0. 素材标准（定版，禁止分叉）

新增词一律沿用这一套参数，不再讨论、不改口径；**不得出现新旧两套并存的素材**。

**图片**
- 512×512 webp，quality 82（单张 10–15 KB，155 张合计约 1.9 MB）
- 暖橙主色 #FF8A3D、底色 #FFF8F0、扁平矢量、圆角、主体居中 70%、无边框、无文字（数字/星期类例外见 6.2）
- 人物一律套用 6.1 的四张真人参考（小女孩 / 小男孩 / 成年男子 / 成年女子），同角色全库同一张脸

**音频**
- 双口音两套：美音 `en-US-AriaNeural`、英音 `en-GB-SoniaNeural`，语速 `-15%`
- **mp3 96 kbps、单声道、24 kHz**（ffmpeg `-b:a 96k -ac 1 -ar 24000` 转码）
- 落点 `assets/audio/{us,uk}/<slug>.mp3`，slug = 词条小写、非字母数字转下划线
- **TTS 直出必须裁静音**：首留 30ms、尾留 40ms（`docs/viki/tools/trim_audio_silence.py`，阈值 -45dB）
- 验收：单词（单条词，不含短语/专名）≤ 1.5s、音节片段 ≤ 1.4s；超出的先看是不是短语，再决定重裁
- 单条约 20 KB，全库 1257 词×2 ≈ 55 MB；每条必须用 `ffprobe` 校验 `24000,1,96000`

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

## 2. 标准流程（七步）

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

### 第 7 步：音频（整词语音 + 音节片段 + 裁静音，**固定四道工序**）

1. **整词读音**：edge-tts 生成 `audio/{us,uk}/<slug>.mp3`（`tools/build_audio.py` / `gen_audio.py`），语速 `-15%`，双口音各一套，断点续传、失败重试 3 次。
2. **音节片段**：按库里的 `syl` 字段（连字符拆分，拼回要与单词全等）生成 `audio/syl/<slug>.mp3`，`gen_syl_audio.py`；**只生成新增片段**，靠 `manifest.json` 的 `syllables` 表判重；缺任何一个片段，App 会整条回落系统 TTS，所以必须 100% 覆盖。
3. **裁静音**：TTS 直出会自带 0.5–1.0s 尾部静音，单音节片段尤其明显，逐音节跟读会拖着走。统一跑
   `python docs/viki/tools/trim_audio_silence.py <目录> --jobs 8`（首 30ms / 尾 40ms 余量，-45dB 阈值），
   就地覆盖前先 `--backup` 留底；输出 JSON 里的 `trimmed / skipped / seconds_before / seconds_after` 记进交付说明。
4. **校验**：`ffprobe` 抽 3 条确认 `24000 Hz, mono, 96 kb/s`；再核对
   - 单词音频：`ls audio/us | wc -l` 与 `ls audio/uk | wc -l` 一致，词条覆盖 100%
   - 音节片段：`manifest.json` 的 `syllables` 条数 = `ls audio/syl | wc -l`，无缺失文件
   - 时长：单词 ≤ 1.5s、音节片段 ≤ 1.4s（短语/专名按实际长度），超标的列清单重裁

- App 默认两套口音都带，**设置里可切换口音**。
- 成本参考：单词单条约 20 KB、音节片段约 8 KB；全库音频合计约 60 MB，注意安装包体积。
- 工具链：本机 `ffmpeg` 用 `C:\Users\robb\opt\ffmpeg\ffmpeg.exe`（pip `imageio-ffmpeg` 的静态包即可，无需装完整版）；脚本按 PATH → 该路径 → `imageio_ffmpeg` 依次找。

## 3. 交付前校验清单

1. `base_words.json` 的 `count` 与 `items` 实际数一致。
2. 每个词 `ipa / syllable / image / audio` 四字段覆盖率打印出来，缺的列清单。
3. 图片：`ls assets/base/images/*.webp | wc -l` 与「有多少词有 image 值」一致；抽查 10 张无文字、无边框。
4. 音频：`ls audio/us | wc -l` 与 `ls audio/uk | wc -l` 一致；随便抽 3 条 `ffprobe` 确认 96 kbps 单声道；音节片段 `manifest.syllables` 与 `audio/syl` 文件数一致；单词 ≤1.5s、片段 ≤1.4s（超标说明没裁静音）。
5. 词形表：答案不在干扰项里、三条干扰项互不重复。
6. 打包装 `/`（force）后，按前一条记录的真机自检流程跑一遍，再交付。

## 4. 已知坑（踩过一次就别再踩）

- `prepareStudyDeck` 的 searchTerm **最多 2 个**，第三个会被静默忽略。
- `db.query(sql, arrayOf(...))` 会抛 `SqlValue`，一律改内联字面量。
- 只 pull `collection.anki2` 会漏 `-wal`，必须两个一起拉，或先 `wal_checkpoint(truncate)`。
- 设备无 `sqlite3`，诊断要在 PC/云端 pull 下来用 Python 读。
- 图片生成模型容易把「米白底」画成场景背景，提示词要写死「背景完全留白，不画天空/云/树/地面」。
- 中文提示词里要出文字必须用中文引号“”标注，否则可能漏字或错字；生成后必须逐张核对文本。

## 5. 版本与记录

- 每次词库变更在 `docs/wordbank/CHANGELOG.md` 记一行：日期 / 册次 / 新增或修改词条数 / 字段 / 执行环境。
- 词包 JSON 带 `schema_version`，图片与音频以文件存在为准（不写死清单）。
